package com.joyee.player.lyrics

import com.joyee.player.debug.DebugLogger
import com.joyee.player.model.TrackItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

class LrcLyricProvider : LyricProvider {
    private val timeTagRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

    override suspend fun loadLyrics(track: TrackItem): List<LyricLine> = withContext(Dispatchers.IO) {
        val audioFile = track.file
        val parent = audioFile.parentFile ?: return@withContext emptyList()
        val baseName = audioFile.nameWithoutExtension

        val candidates = listOf(
            File(parent, "$baseName.lrc"),
            File(parent, "$baseName.LRC"),
            File(parent, "${track.title}.lrc")
        ).distinctBy { it.absolutePath }

        val lrcFile = candidates.firstOrNull { it.exists() && it.isFile } ?: return@withContext emptyList()
        val bytes = runCatching { lrcFile.readBytes() }.getOrNull() ?: return@withContext emptyList()
        val content = decodeText(bytes)

        val lines = mutableListOf<LyricLine>()
        for (rawLine in content.lineSequence()) {
            val matches = timeTagRegex.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val text = rawLine.replace(timeTagRegex, "").trim()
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
                lines += LyricLine(timestampMs = ts, text = text)
            }
        }
        val sorted = lines.sortedBy { it.timestampMs }
        DebugLogger.d("Lyrics", "Loaded ${sorted.size} lines from '${lrcFile.name}'")
        sorted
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
