package com.joyee.player.model

import androidx.media3.common.C
import java.io.File

/**
 * Unified track model shared across folder browsing, playback queue, playlists,
 * and external/embedded CUE tracks (v1.0 reserved interface #1).
 */
data class TrackItem(
    val id: String,
    val filePath: String,
    val displayName: String,
    val title: String = displayName.substringBeforeLast('.'),
    val artist: String = "",
    val album: String = "",
    val durationMs: Long = 0L,
    val startMs: Long = 0L,
    val endMs: Long = C.TIME_END_OF_SOURCE,
    val cueEncoding: String? = null,
    val codecName: String = "",
    val sampleRate: Int = 0,
    val channels: Int = 0,
    val bitsPerSample: Int = 0,
    val bitRate: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val metadataLoaded: Boolean = false
) {
    val file: File
        get() = File(filePath)

    val parentPath: String
        get() = filePath.substringBeforeLast('/', "")

    val extensionUpper: String = displayName.substringAfterLast('.', "").uppercase(java.util.Locale.US)

    val isCueTrack: Boolean
        get() = startMs > 0L || endMs != C.TIME_END_OF_SOURCE

    fun isSamePlaybackTarget(other: TrackItem): Boolean {
        if (id == other.id) return true
        return filePath == other.filePath && startMs == other.startMs && endMs == other.endMs
    }

    fun formatSpecSummary(): String {
        val parts = mutableListOf<String>()
        if (codecName.isNotBlank()) parts += codecName.uppercase()
        if (sampleRate > 0) {
            val khz = if (sampleRate % 1000 == 0) {
                "${sampleRate / 1000} kHz"
            } else {
                String.format(java.util.Locale.US, "%.1f kHz", sampleRate / 1000.0)
            }
            parts += khz
        }
        if (bitsPerSample > 0) parts += "${bitsPerSample}-bit"
        if (bitRate > 0) parts += "${bitRate / 1000} kbps"
        return parts.joinToString(" · ")
    }

    fun formatTechnicalSpecs(): String {
        val parts = mutableListOf<String>()
        if (sampleRate > 0) {
            val khz = if (sampleRate % 1000 == 0) {
                "${sampleRate / 1000}kHz"
            } else {
                String.format(java.util.Locale.US, "%.1fkHz", sampleRate / 1000.0)
            }
            parts += if (bitsPerSample > 0) "$khz/${bitsPerSample}bit" else khz
        }
        if (bitRate > 0) parts += "${bitRate / 1000}kbps"
        return parts.joinToString(" · ")
    }

    fun formatCompactSubtitle(): String {
        val parts = mutableListOf<String>()
        if (artist.isNotBlank()) parts += artist
        if (album.isNotBlank()) parts += album
        if (parts.isNotEmpty()) return parts.joinToString(" · ")
        if (fileSizeBytes > 0L) return formatFileSize(fileSizeBytes)
        return extensionUpper
    }

    fun formatListSubtitle(): String {
        val parts = mutableListOf<String>()
        if (artist.isNotBlank()) parts += artist
        if (album.isNotBlank()) parts += album
        val specs = formatTechnicalSpecs()
        if (specs.isNotBlank()) parts += specs
        if (parts.isNotEmpty()) return parts.joinToString(" · ")
        if (fileSizeBytes > 0L) return formatFileSize(fileSizeBytes)
        return extensionUpper
    }

    fun applyStreamInfo(info: com.joyee.player.nativebridge.NativeStreamInfo): TrackItem {
        val durMs = if (info.durationUs > 0L) info.durationUs / 1000L else durationMs
        return if (isCueTrack) {
            copy(
                codecName = info.codecName.ifBlank { codecName },
                sampleRate = if (info.sampleRate > 0) info.sampleRate else sampleRate,
                channels = if (info.channels > 0) info.channels else channels,
                bitsPerSample = if (info.bitsPerSample > 0) info.bitsPerSample else bitsPerSample,
                bitRate = if (info.bitRate > 0L) info.bitRate else bitRate,
                metadataLoaded = true
            )
        } else {
            copy(
                title = info.title.ifBlank { title },
                artist = info.artist.ifBlank { artist },
                album = info.album.ifBlank { album },
                durationMs = durMs,
                codecName = info.codecName.ifBlank { codecName },
                sampleRate = if (info.sampleRate > 0) info.sampleRate else sampleRate,
                channels = if (info.channels > 0) info.channels else channels,
                bitsPerSample = if (info.bitsPerSample > 0) info.bitsPerSample else bitsPerSample,
                bitRate = if (info.bitRate > 0L) info.bitRate else bitRate,
                metadataLoaded = true
            )
        }
    }

    fun mergeProbedMetadata(probed: TrackItem): TrackItem {
        return if (isCueTrack || cueEncoding != null) {
            copy(
                codecName = probed.codecName.ifBlank { codecName },
                sampleRate = if (probed.sampleRate > 0) probed.sampleRate else sampleRate,
                channels = if (probed.channels > 0) probed.channels else channels,
                bitsPerSample = if (probed.bitsPerSample > 0) probed.bitsPerSample else bitsPerSample,
                bitRate = if (probed.bitRate > 0L) probed.bitRate else bitRate,
                fileSizeBytes = if (fileSizeBytes > 0L) fileSizeBytes else probed.fileSizeBytes,
                metadataLoaded = true
            )
        } else {
            val fromNonCue = !probed.isCueTrack && probed.cueEncoding == null
            copy(
                title = if (fromNonCue && probed.title.isNotBlank()) probed.title else title,
                artist = if (fromNonCue && probed.artist.isNotBlank()) probed.artist else artist,
                album = if (fromNonCue && probed.album.isNotBlank()) probed.album else album,
                durationMs = if (fromNonCue && probed.durationMs > 0L) probed.durationMs else durationMs,
                codecName = probed.codecName.ifBlank { codecName },
                sampleRate = if (probed.sampleRate > 0) probed.sampleRate else sampleRate,
                channels = if (probed.channels > 0) probed.channels else channels,
                bitsPerSample = if (probed.bitsPerSample > 0) probed.bitsPerSample else bitsPerSample,
                bitRate = if (probed.bitRate > 0L) probed.bitRate else bitRate,
                fileSizeBytes = if (fileSizeBytes > 0L) fileSizeBytes else probed.fileSizeBytes,
                metadataLoaded = true
            )
        }
    }

    companion object {
        fun fromFile(file: File, knownSizeBytes: Long = -1L): TrackItem {
            val path = file.absolutePath
            val name = file.name
            val size = if (knownSizeBytes >= 0L) knownSizeBytes else runCatching { file.length() }.getOrDefault(0L)
            return TrackItem(
                id = path,
                filePath = path,
                displayName = name,
                title = name.substringBeforeLast('.'),
                fileSizeBytes = size
            )
        }

        private fun formatFileSize(bytes: Long): String {
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1.0) {
                String.format(java.util.Locale.US, "%.1f MB", mb)
            } else {
                String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
            }
        }
    }
}
