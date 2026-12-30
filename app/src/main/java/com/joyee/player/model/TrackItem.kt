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
    val bitRate: Long = 0L
) {
    val file: File
        get() = File(filePath)

    val parentPath: String
        get() = filePath.substringBeforeLast('/', "")

    val extensionUpper: String = displayName.substringAfterLast('.', "").uppercase(java.util.Locale.US)

    val isCueTrack: Boolean
        get() = startMs > 0L || endMs != C.TIME_END_OF_SOURCE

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

    companion object {
        fun fromFile(file: File): TrackItem {
            val path = file.absolutePath
            val name = file.name
            return TrackItem(
                id = path,
                filePath = path,
                displayName = name,
                title = name.substringBeforeLast('.')
            )
        }
    }
}
