package com.joyee.player.player

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.BundledExtractorsAdapter
import androidx.media3.exoplayer.source.ClippingMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaExtractor
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.TrackOutput
import com.joyee.player.debug.DebugLogger
import com.joyee.player.nativebridge.AudioDecoderBridge
import java.io.IOException

@OptIn(UnstableApi::class)
object PlayerMediaSourceFactory {

    private const val CONTINUE_LOADING_CHECK_INTERVAL_BYTES = 64 * 1024
    private const val TARGET_BUFFER_BYTES = 8 * 1024 * 1024

    fun createLoadControl(): LoadControl {
        return DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 30_000,
                /* bufferForPlaybackMs = */ 1_000,
                /* bufferForPlaybackAfterRebufferMs = */ 2_000
            )
            .setTargetBufferBytes(TARGET_BUFFER_BYTES)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
    }

    fun create(context: Context): MediaSource.Factory {
        val appContext = context.applicationContext
        val fallbackDataSourceFactory = DefaultDataSource.Factory(appContext)
        val localFfmpegFactory = ProgressiveMediaSource.Factory(
            DataSource.Factory { FfmpegPlaceholderDataSource() },
            ProgressiveMediaExtractor.Factory { FfmpegProgressiveMediaExtractor() }
        ).setContinueLoadingCheckIntervalBytes(CONTINUE_LOADING_CHECK_INTERVAL_BYTES)

        val fallbackProgressiveFactory = ProgressiveMediaSource.Factory(
            fallbackDataSourceFactory,
            ProgressiveMediaExtractor.Factory { BundledExtractorsAdapter(DefaultExtractorsFactory()) }
        )

        return object : MediaSource.Factory {
            override fun setDrmSessionManagerProvider(
                drmSessionManagerProvider: DrmSessionManagerProvider
            ): MediaSource.Factory = this

            override fun setLoadErrorHandlingPolicy(
                loadErrorHandlingPolicy: LoadErrorHandlingPolicy
            ): MediaSource.Factory {
                localFfmpegFactory.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
                fallbackProgressiveFactory.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
                return this
            }

            override fun getSupportedTypes(): IntArray = intArrayOf(C.CONTENT_TYPE_OTHER)

            override fun createMediaSource(mediaItem: MediaItem): MediaSource {
                val uri = mediaItem.localConfiguration?.uri
                val useFfmpeg = uri?.scheme == "file" && !uri.path.isNullOrBlank()
                val baseSource = if (useFfmpeg) {
                    localFfmpegFactory.createMediaSource(mediaItem)
                } else {
                    fallbackProgressiveFactory.createMediaSource(mediaItem)
                }
                val clip = mediaItem.clippingConfiguration
                if (clip.startPositionMs == 0L && clip.endPositionMs == C.TIME_END_OF_SOURCE) {
                    return baseSource
                }
                val startUs = Util.msToUs(clip.startPositionMs)
                val endUs = if (clip.endPositionMs == C.TIME_END_OF_SOURCE) {
                    C.TIME_END_OF_SOURCE
                } else {
                    Util.msToUs(clip.endPositionMs)
                }
                return ClippingMediaSource(
                    baseSource,
                    startUs,
                    endUs,
                    /* enableInitialDiscontinuity = */ !clip.startsAtKeyFrame,
                    /* allowDynamicClippingUpdates = */ false,
                    /* relativeToDefaultPosition = */ clip.relativeToDefaultPosition
                )
            }
        }
    }
}

/**
 * No-op DataSource for local file:// URIs decoded directly by FFmpeg in native code.
 * Avoids redundant Java file I/O and prevents FileDataSource POSITION_OUT_OF_RANGE errors
 * when ProgressiveMediaExtractor reports virtual PCM byte progress for backpressure.
 */
@OptIn(UnstableApi::class)
private class FfmpegPlaceholderDataSource : BaseDataSource(/* isNetwork = */ false) {
    private var currentUri: Uri? = null

    override fun open(dataSpec: DataSpec): Long {
        currentUri = dataSpec.uri
        transferInitializing(dataSpec)
        transferStarted(dataSpec)
        return C.LENGTH_UNSET.toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = C.RESULT_END_OF_INPUT

    override fun getUri(): Uri? = currentUri

    override fun close() {
        if (currentUri != null) {
            currentUri = null
            transferEnded()
        }
    }
}

/**
 * Direct Media3 ProgressiveMediaExtractor backed by native FFmpeg.
 * Reports actual decoded PCM bytes via getCurrentInputPosition() so ProgressiveMediaPeriod
 * reliably enforces DefaultLoadControl backpressure without extra file I/O.
 */
@OptIn(UnstableApi::class)
class FfmpegProgressiveMediaExtractor : ProgressiveMediaExtractor {

    private var filePath: String = ""
    private var extractorOutput: ExtractorOutput? = null
    private var trackOutput: TrackOutput? = null
    private var nativeHandle: Long = 0L
    private var initialized: Boolean = false
    private var pendingSeekUs: Long = -1L
    private var streamDurationUs: Long = 0L
    private var lastPtsUs: Long = 0L
    private var totalPcmBytesRead: Long = 0L
    private var virtualInputPosition: Long = 0L
    private var loggedFirstChunk: Boolean = false

    private val pcmBuffer = ByteArray(PCM_CHUNK_BYTES)
    private val parsableBuffer = ParsableByteArray(pcmBuffer)
    private val ptsHolder = LongArray(1)

    override fun init(
        dataReader: DataReader,
        uri: Uri,
        responseHeaders: Map<String, List<String>>,
        position: Long,
        length: Long,
        output: ExtractorOutput
    ) {
        val path = uri.path
        if (path.isNullOrBlank()) {
            throw IOException("Invalid local audio URI: $uri")
        }
        extractorOutput = output
        virtualInputPosition = position.coerceAtLeast(0L)
        if (!initialized || filePath != path) {
            release()
            filePath = path
            openAndConfigure()
        }
    }

    override fun read(positionHolder: PositionHolder): Int {
        val handle = nativeHandle
        if (handle == 0L) {
            return Extractor.RESULT_END_OF_INPUT
        }

        val bytesRead = AudioDecoderBridge.readPcm(handle, pcmBuffer, ptsHolder)
        if (bytesRead <= 0) {
            val detail = AudioDecoderBridge.getSessionError(handle)
            val fileName = filePath.substringAfterLast('/')
            val premature = streamDurationUs > 0L && lastPtsUs < (streamDurationUs - 2_000_000L)
            val msg = "EOF '$fileName' at ${lastPtsUs / 1000}ms / ${streamDurationUs / 1000}ms | pcm=${totalPcmBytesRead / 1024}KB | ${DebugLogger.heapSummary()} | $detail"
            if (premature) {
                DebugLogger.w("FFmpeg", "Premature $msg")
            } else {
                DebugLogger.i("FFmpeg", msg)
            }
            return Extractor.RESULT_END_OF_INPUT
        }

        lastPtsUs = ptsHolder[0]
        totalPcmBytesRead += bytesRead
        virtualInputPosition += bytesRead
        if (!loggedFirstChunk) {
            loggedFirstChunk = true
            DebugLogger.d(
                "FFmpeg",
                "First PCM '${filePath.substringAfterLast('/')}' | pts=${lastPtsUs / 1000}ms | ${DebugLogger.heapSummary()}"
            )
        }

        parsableBuffer.reset(pcmBuffer, bytesRead)
        val out = trackOutput ?: return Extractor.RESULT_END_OF_INPUT
        out.sampleData(parsableBuffer, bytesRead)
        out.sampleMetadata(
            ptsHolder[0],
            C.BUFFER_FLAG_KEY_FRAME,
            bytesRead,
            0,
            null
        )
        return Extractor.RESULT_CONTINUE
    }

    override fun getCurrentInputPosition(): Long = virtualInputPosition

    override fun seek(position: Long, seekTimeUs: Long) {
        virtualInputPosition = position.coerceAtLeast(0L)
        if (nativeHandle == 0L) {
            pendingSeekUs = seekTimeUs
            return
        }
        val t0 = SystemClock.elapsedRealtime()
        val ret = AudioDecoderBridge.seek(nativeHandle, seekTimeUs)
        val cost = SystemClock.elapsedRealtime() - t0
        if (ret < 0) {
            DebugLogger.w(
                "FFmpeg",
                "Seek to ${seekTimeUs / 1000}ms failed (${cost}ms): ${AudioDecoderBridge.getSessionError(nativeHandle)}"
            )
        } else {
            DebugLogger.d("FFmpeg", "Seek to ${seekTimeUs / 1000}ms ok (${cost}ms)")
        }
    }

    override fun disableSeekingOnMp3Streams() = Unit

    override fun release() {
        if (nativeHandle != 0L) {
            AudioDecoderBridge.close(nativeHandle)
            nativeHandle = 0L
            DebugLogger.d("FFmpeg", "Closed decoder: ${filePath.substringAfterLast('/')}")
        }
        initialized = false
    }

    private fun openAndConfigure() {
        val t0 = SystemClock.elapsedRealtime()
        val handle = AudioDecoderBridge.open(filePath)
        val cost = SystemClock.elapsedRealtime() - t0
        if (handle == 0L) {
            val err = AudioDecoderBridge.getLastError()
            DebugLogger.e("FFmpeg", "Open failed (${cost}ms): $err")
            throw IOException("FFmpeg failed to open $filePath: $err")
        }

        nativeHandle = handle
        initialized = true
        val info = AudioDecoderBridge.getStreamInfo(handle)
        streamDurationUs = info.durationUs
        lastPtsUs = 0L
        totalPcmBytesRead = 0L
        loggedFirstChunk = false

        val specText = buildString {
            append(info.codecName.uppercase())
            append(" · ")
            append(String.format(java.util.Locale.US, "%.1f kHz", info.sampleRate / 1000.0))
            append(" · ${info.channels}ch")
            if (info.bitsPerSample > 0) append(" · ${info.bitsPerSample}-bit")
            if (info.bitRate > 0) append(" · ${info.bitRate / 1000} kbps")
        }
        DebugLogger.i(
            "FFmpeg",
            "Opened '${filePath.substringAfterLast('/')}' in ${cost}ms | $specText | dur=${info.durationUs / 1000}ms | ${DebugLogger.heapSummary()}"
        )

        PlaybackStateHolder.update { st ->
            val updatedQueue = st.queue.map { item ->
                if (item.filePath == filePath) {
                    if (item.isCueTrack) {
                        val cueDurationMs = if (item.endMs == C.TIME_END_OF_SOURCE && info.durationUs > 0) {
                            (info.durationUs / 1000L - item.startMs).coerceAtLeast(0L)
                        } else {
                            item.durationMs
                        }
                        item.copy(
                            durationMs = cueDurationMs,
                            codecName = info.codecName,
                            sampleRate = info.sampleRate,
                            channels = info.channels,
                            bitsPerSample = info.bitsPerSample,
                            bitRate = info.bitRate
                        )
                    } else {
                        item.copy(
                            title = info.title.ifBlank { item.title },
                            artist = info.artist.ifBlank { item.artist },
                            album = info.album.ifBlank { item.album },
                            durationMs = if (info.durationUs > 0) info.durationUs / 1000 else item.durationMs,
                            codecName = info.codecName,
                            sampleRate = info.sampleRate,
                            channels = info.channels,
                            bitsPerSample = info.bitsPerSample,
                            bitRate = info.bitRate
                        )
                    }
                } else {
                    item
                }
            }
            val currentMatches = st.currentTrack?.filePath == filePath
            st.copy(
                queue = updatedQueue,
                activeCodecSummary = if (currentMatches) specText else st.activeCodecSummary
            )
        }

        val output = extractorOutput ?: throw IOException("ExtractorOutput is null")
        val track = output.track(0, C.TRACK_TYPE_AUDIO)
        trackOutput = track

        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setChannelCount(info.channels)
            .setSampleRate(info.sampleRate)
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .build()
        track.format(format)

        val durationUs = if (info.durationUs > 0) info.durationUs else C.TIME_UNSET
        output.seekMap(object : SeekMap {
            override fun isSeekable(): Boolean = durationUs != C.TIME_UNSET && durationUs > 0

            override fun getDurationUs(): Long = durationUs

            override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
                val clamped = if (durationUs > 0) timeUs.coerceIn(0L, durationUs) else 0L
                return SeekMap.SeekPoints(SeekPoint(clamped, 0L))
            }
        })
        output.endTracks()

        if (pendingSeekUs > 0L) {
            AudioDecoderBridge.seek(handle, pendingSeekUs)
            pendingSeekUs = -1L
        }
    }

    companion object {
        private const val PCM_CHUNK_BYTES = 32 * 1024
    }
}
