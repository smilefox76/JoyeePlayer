package com.joyee.player.player

import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.TrackOutput
import com.joyee.player.debug.DebugLogger
import com.joyee.player.nativebridge.AudioDecoderBridge
import java.io.IOException

@OptIn(UnstableApi::class)
class FfmpegExtractorsFactory : ExtractorsFactory {
    private val defaultFactory = DefaultExtractorsFactory()

    override fun createExtractors(): Array<Extractor> = defaultFactory.createExtractors()

    override fun createExtractors(
        uri: Uri,
        responseHeaders: MutableMap<String, MutableList<String>>
    ): Array<Extractor> {
        val path = uri.path
        if (uri.scheme == "file" && !path.isNullOrBlank()) {
            DebugLogger.d("Extractor", "Routing local file to FFmpeg: ${path.substringAfterLast('/')}")
            return arrayOf(FfmpegAudioExtractor(path))
        }
        return defaultFactory.createExtractors(uri, responseHeaders)
    }
}

@OptIn(UnstableApi::class)
class FfmpegAudioExtractor(
    private val filePath: String
) : Extractor {

    private var extractorOutput: ExtractorOutput? = null
    private var trackOutput: TrackOutput? = null
    private var nativeHandle: Long = 0L
    private var initialized: Boolean = false
    private var pendingSeekUs: Long = -1L
    private var streamDurationUs: Long = 0L
    private var lastPtsUs: Long = 0L
    private var totalBytesRead: Long = 0L
    private var loggedFirstChunk: Boolean = false

    private val pcmBuffer = ByteArray(PCM_CHUNK_BYTES)
    private val parsableBuffer = ParsableByteArray(pcmBuffer)
    private val ptsHolder = LongArray(1)

    override fun sniff(input: ExtractorInput): Boolean = true

    override fun init(output: ExtractorOutput) {
        extractorOutput = output
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (!initialized) {
            openAndConfigure()
        }

        val handle = nativeHandle
        if (handle == 0L) {
            return Extractor.RESULT_END_OF_INPUT
        }

        val bytesRead = AudioDecoderBridge.readPcm(handle, pcmBuffer, ptsHolder)
        if (bytesRead <= 0) {
            val detail = AudioDecoderBridge.getLastError()
            val fileName = filePath.substringAfterLast('/')
            val premature = streamDurationUs > 0L && lastPtsUs < (streamDurationUs - 2_000_000L)
            val msg = "EOF '$fileName' at ${lastPtsUs / 1000}ms / ${streamDurationUs / 1000}ms | bytes=$totalBytesRead | $detail"
            if (premature) {
                DebugLogger.w("FFmpeg", "Premature $msg")
            } else {
                DebugLogger.i("FFmpeg", msg)
            }
            return Extractor.RESULT_END_OF_INPUT
        }

        lastPtsUs = ptsHolder[0]
        totalBytesRead += bytesRead
        if (!loggedFirstChunk) {
            loggedFirstChunk = true
            DebugLogger.d(
                "FFmpeg",
                "First PCM '${filePath.substringAfterLast('/')}' | pts=${lastPtsUs / 1000}ms | chunk=${bytesRead}B"
            )
        }

        // Advance ExtractorInput slightly so ProgressiveMediaPeriod periodically checks
        // LoadControl backpressure instead of decoding an entire 75-min lossless album into RAM.
        val inputLen = input.length
        if (inputLen > 0L && input.position + INPUT_ADVANCE_STEP_BYTES < inputLen) {
            runCatching { input.skip(INPUT_ADVANCE_STEP_BYTES) }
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

    override fun seek(position: Long, timeUs: Long) {
        if (nativeHandle == 0L) {
            pendingSeekUs = timeUs
            return
        }
        val t0 = SystemClock.elapsedRealtime()
        val ret = AudioDecoderBridge.seek(nativeHandle, timeUs)
        val cost = SystemClock.elapsedRealtime() - t0
        if (ret < 0) {
            DebugLogger.w("FFmpeg", "Seek to ${timeUs / 1000}ms failed (${cost}ms): ${AudioDecoderBridge.getLastError()}")
        } else {
            DebugLogger.d("FFmpeg", "Seek to ${timeUs / 1000}ms ok (${cost}ms)")
        }
    }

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
        totalBytesRead = 0L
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
            "Opened '${filePath.substringAfterLast('/')}' in ${cost}ms | $specText | dur=${info.durationUs / 1000}ms"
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
                // Keep byte position at 0L so FileDataSource never throws out-of-range;
                // FfmpegAudioExtractor.seek() seeks directly by timeUs via av_seek_frame.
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
        private const val INPUT_ADVANCE_STEP_BYTES = 512
    }
}
