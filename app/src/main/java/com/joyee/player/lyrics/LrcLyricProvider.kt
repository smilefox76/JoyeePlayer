package com.joyee.player.lyrics

import com.joyee.player.debug.DebugLogger
import com.joyee.player.model.TrackItem
import com.joyee.player.nativebridge.AudioDecoderBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

class LrcLyricProvider : LyricProvider {
    private val timeTagRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val metadataTagRegex = Regex("""^\[[a-zA-Z]+:.*]$""")

    companion object {
        private const val MAX_LRC_BYTES = 2L * 1024L * 1024L
    }

    override suspend fun loadLyrics(track: TrackItem): List<LyricLine> = withContext(Dispatchers.IO) {
        // 1. External .lrc file in same folder (exact or case-insensitive match)
        val audioFile = track.file
        val parent = audioFile.parentFile
        if (parent != null && parent.isDirectory) {
            val baseName = audioFile.nameWithoutExtension
            val candidates = listOf(
                File(parent, "$baseName.lrc"),
                File(parent, "$baseName.LRC"),
                File(parent, "${track.title}.lrc")
            ).distinctBy { it.absolutePath }

            val lrcFile = candidates.firstOrNull { it.exists() && it.isFile }
                ?: parent.listFiles()?.firstOrNull { f ->
                    f.isFile && f.extension.equals("lrc", ignoreCase = true) &&
                        (f.nameWithoutExtension.equals(baseName, ignoreCase = true) ||
                            f.nameWithoutExtension.equals(track.title, ignoreCase = true))
                }

            if (lrcFile != null && lrcFile.length() in 1L..MAX_LRC_BYTES) {
                val bytes = runCatching { lrcFile.readBytes() }.getOrNull()
                if (bytes != null && bytes.isNotEmpty()) {
                    val parsed = parseLyrics(decodeText(bytes))
                    if (parsed.isNotEmpty()) {
                        DebugLogger.d("Lyrics", "Loaded ${parsed.size} lines from file '${lrcFile.name}'")
                        return@withContext parsed
                    }
                }
            }
        }

        // 2. Fallback to embedded lyrics tags via FFmpeg (ID3 USLT, FLAC LYRICS, M4A ©lyr, APE LYRICS)
        val embeddedBytes = AudioDecoderBridge.extractLyrics(track.filePath)
        if (embeddedBytes != null && embeddedBytes.isNotEmpty()) {
            val parsed = parseLyrics(decodeText(embeddedBytes))
            if (parsed.isNotEmpty()) {
                DebugLogger.d("Lyrics", "Loaded ${parsed.size} embedded lyric lines from '${audioFile.name}'")
                return@withContext parsed
            }
        }

        emptyList()
    }

    private fun parseLyrics(content: String): List<LyricLine> {
        val synced = mutableListOf<LyricLine>()
        val plain = mutableListOf<LyricLine>()

        for (rawLine in content.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            val matches = timeTagRegex.findAll(trimmed).toList()
            if (matches.isNotEmpty()) {
                val text = trimmed.replace(timeTagRegex, "").trim()
                if (text.isEmpty()) continue
                for (m in matches) {
                    val min = m.groupValues[1].toLongOrNull() ?: continue
                    val sec = m.groupValues[2].toLongOrNull() ?: continue
                    val fracRaw = m.groupValues[3]
                    val msFrac = when (fracRaw.length) {
                        0 -> 0L
                        1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                        2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                        else -> fracRaw.take(3).toLongOrNull() ?: 0L
                    }
                    val ts = (min * 60L + sec) * 1000L + msFrac
                    synced += LyricLine(timestampMs = ts, text = text)
                }
            } else if (!metadataTagRegex.matches(trimmed)) {
                plain += LyricLine(timestampMs = -1L, text = trimmed)
            }
        }

        return if (synced.isNotEmpty()) synced.sortedBy { it.timestampMs } else plain
    }

    private fun decodeText(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            return decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            val gb = runCatching { Charset.forName("GB18030") }.getOrDefault(Charsets.UTF_8)
            return String(bytes, gb)
        }
    }
}
