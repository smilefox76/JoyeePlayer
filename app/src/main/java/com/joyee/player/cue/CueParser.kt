package com.joyee.player.cue

import androidx.media3.common.C
import com.joyee.player.debug.DebugLogger
import com.joyee.player.model.TrackItem
import com.joyee.player.storage.AudioFileScanner
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

data class CueParseResult(
    val cueFile: File,
    val charsetName: String,
    val albumTitle: String,
    val albumPerformer: String,
    val tracks: List<TrackItem>,
    val error: CueParseError? = null
)

data class CueParseError(
    val type: Type,
    val detail: String? = null
) {
    enum class Type {
        FILE_MISSING,
        FILE_TOO_LARGE,
        READ_FAILED,
        NO_TRACKS,
        DUPLICATE_TRACK_NUMBERS,
        AUDIO_FILE_NOT_FOUND
    }
}

object CueParser {
    private const val MAX_CUE_BYTES = 2L * 1024L * 1024L
    val supportedCharsets = listOf("AUTO", "UTF-8", "GB18030", "Big5", "Shift_JIS", "UTF-16")

    fun parse(
        cueFile: File,
        forcedCharset: String = "AUTO",
        resolveForScan: ((String) -> File?)? = null
    ): CueParseResult {
        if (!cueFile.exists() || !cueFile.isFile) {
            return CueParseResult(cueFile, forcedCharset, "", "", emptyList(), CueParseError(CueParseError.Type.FILE_MISSING))
        }
        if (cueFile.length() > MAX_CUE_BYTES) {
            return CueParseResult(cueFile, forcedCharset, "", "", emptyList(), CueParseError(CueParseError.Type.FILE_TOO_LARGE))
        }
        val rawBytes = runCatching { cueFile.readBytes() }.getOrElse {
            return CueParseResult(cueFile, forcedCharset, "", "", emptyList(), CueParseError(CueParseError.Type.READ_FAILED, it.message))
        }
        val (text, detectedCharset) = decodeBytes(rawBytes, forcedCharset)
        return parseText(cueFile, text, detectedCharset, resolveForScan)
    }

    private fun decodeBytes(bytes: ByteArray, forcedCharset: String): Pair<String, String> {
        if (forcedCharset != "AUTO") {
            val cs = runCatching { Charset.forName(forcedCharset) }.getOrDefault(Charsets.UTF_8)
            return String(bytes, cs) to cs.name()
        }
        // Check BOM
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8) to "UTF-8"
        }
        if (bytes.size >= 2) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 0xFF && b1 == 0xFE) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE) to "UTF-16LE"
            }
            if (b0 == 0xFE && b1 == 0xFF) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE) to "UTF-16BE"
            }
        }
        // Strict UTF-8 validation
        try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val decoded = decoder.decode(ByteBuffer.wrap(bytes)).toString()
            return decoded to "UTF-8"
        } catch (_: CharacterCodingException) {
            // Fallback to GB18030 (most common for Chinese lossless CUE files)
        }
        val gb = runCatching { Charset.forName("GB18030") }.getOrDefault(Charsets.UTF_8)
        return String(bytes, gb) to gb.name()
    }

    private data class RawTrack(
        val number: Int,
        var title: String = "",
        var performer: String = "",
        var index01Ms: Long = -1L,
        var fileRef: String = ""
    )

    private fun parseText(
        cueFile: File,
        content: String,
        charsetName: String,
        resolveForScan: ((String) -> File?)?
    ): CueParseResult {
        var albumTitle = ""
        var albumPerformer = ""
        var currentFileRef = ""
        val rawTracks = mutableListOf<RawTrack>()
        var currentTrack: RawTrack? = null

        val lines = content.lineSequence()
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("REM ", ignoreCase = true)) continue

            when {
                line.startsWith("FILE ", ignoreCase = true) -> {
                    currentFileRef = extractQuotedOrFirstArg(line.substring(5).trim())
                }
                line.startsWith("TRACK ", ignoreCase = true) -> {
                    val parts = line.split(Regex("\\s+"))
                    val num = parts.getOrNull(1)?.toIntOrNull() ?: (rawTracks.size + 1)
                    val track = RawTrack(number = num, fileRef = currentFileRef)
                    rawTracks += track
                    currentTrack = track
                }
                line.startsWith("TITLE ", ignoreCase = true) -> {
                    val value = extractQuotedOrRest(line.substring(6).trim())
                    if (currentTrack == null) {
                        albumTitle = value
                    } else {
                        currentTrack.title = value
                    }
                }
                line.startsWith("PERFORMER ", ignoreCase = true) -> {
                    val value = extractQuotedOrRest(line.substring(10).trim())
                    if (currentTrack == null) {
                        albumPerformer = value
                    } else {
                        currentTrack.performer = value
                    }
                }
                line.startsWith("INDEX 01", ignoreCase = true) -> {
                    val timeToken = line.substring(8).trim().split(Regex("\\s+")).firstOrNull()
                    val ms = parseCueTimestampMs(timeToken)
                    if (ms >= 0 && currentTrack != null) {
                        currentTrack.index01Ms = ms
                    }
                }
                line.startsWith("INDEX 00", ignoreCase = true) -> {
                    // Fallback if INDEX 01 is missing
                    val timeToken = line.substring(8).trim().split(Regex("\\s+")).firstOrNull()
                    val ms = parseCueTimestampMs(timeToken)
                    if (ms >= 0 && currentTrack != null && currentTrack.index01Ms < 0) {
                        currentTrack.index01Ms = ms
                    }
                }
            }
        }

        if (rawTracks.isEmpty()) {
            return CueParseResult(
                cueFile,
                charsetName,
                albumTitle,
                albumPerformer,
                emptyList(),
                CueParseError(CueParseError.Type.NO_TRACKS)
            )
        }

        if (resolveForScan != null && rawTracks.distinctBy { it.number }.size != rawTracks.size) {
            return CueParseResult(
                cueFile,
                charsetName,
                albumTitle,
                albumPerformer,
                emptyList(),
                CueParseError(CueParseError.Type.DUPLICATE_TRACK_NUMBERS)
            )
        }

        val parentDir = cueFile.parentFile ?: File("/")
        val resolvedFiles = mutableMapOf<String, File?>()
        val fileSizes = mutableMapOf<String, Long>()

        val resultTracks = mutableListOf<TrackItem>()
        for (i in rawTracks.indices) {
            val rt = rawTracks[i]
            val audioFile = resolvedFiles.getOrPut(rt.fileRef) {
                if (resolveForScan != null) resolveForScan(rt.fileRef)
                else resolveAudioFile(parentDir, cueFile, rt.fileRef)
            } ?: continue
            val audioSize = fileSizes.getOrPut(audioFile.absolutePath) {
                runCatching { audioFile.length() }.getOrDefault(0L)
            }

            val startMs = rt.index01Ms.coerceAtLeast(0L)
            val nextTrack = rawTracks.getOrNull(i + 1)
            val endMs = if (nextTrack != null && nextTrack.fileRef == rt.fileRef && nextTrack.index01Ms > startMs) {
                nextTrack.index01Ms
            } else {
                C.TIME_END_OF_SOURCE
            }
            val durationMs = if (endMs != C.TIME_END_OF_SOURCE) (endMs - startMs).coerceAtLeast(0L) else 0L
            val trackTitle = rt.title.ifBlank { "Track %02d".format(rt.number) }
            val trackArtist = rt.performer.ifBlank { albumPerformer }
            val display = "%02d. %s".format(rt.number, trackTitle)

            resultTracks += TrackItem(
                id = "${cueFile.absolutePath}#track${rt.number}",
                filePath = audioFile.absolutePath,
                displayName = display,
                title = trackTitle,
                artist = trackArtist,
                album = albumTitle.ifBlank { cueFile.nameWithoutExtension },
                durationMs = durationMs,
                startMs = startMs,
                endMs = endMs,
                cueEncoding = charsetName,
                fileSizeBytes = audioSize
            )
        }

        if (resultTracks.isEmpty()) {
            return CueParseResult(
                cueFile,
                charsetName,
                albumTitle,
                albumPerformer,
                emptyList(),
                CueParseError(CueParseError.Type.AUDIO_FILE_NOT_FOUND, currentFileRef)
            )
        }

        DebugLogger.i(
            "CUE",
            "Parsed '${cueFile.name}' ($charsetName): ${resultTracks.size} tracks -> '${resultTracks.first().file.name}'"
        )
        return CueParseResult(cueFile, charsetName, albumTitle, albumPerformer, resultTracks)
    }

    private fun resolveAudioFile(
        parentDir: File,
        cueFile: File,
        fileRef: String
    ): File? {
        val candidates by lazy {
            parentDir.listFiles().orEmpty().filter { AudioFileScanner.isSupportedAudio(it) }
        }
        if (fileRef.isNotBlank()) {
            val exact = File(parentDir, fileRef)
            if (exact.exists() && exact.isFile && AudioFileScanner.isSupportedAudio(exact)) return exact

            // Same stem, different lossless extension (common when .wav in CUE was compressed to .ape/.flac)
            val stem = fileRef.substringBeforeLast('.')
            candidates.firstOrNull { it.nameWithoutExtension.equals(stem, ignoreCase = true) }?.let { return it }
        }

        // Match cue file's own stem
        candidates.firstOrNull {
            it.nameWithoutExtension.equals(cueFile.nameWithoutExtension, ignoreCase = true)
        }?.let { return it }

        // If only one audio file exists in folder, use it
        if (candidates.size == 1) return candidates.first()

        return candidates.maxByOrNull { it.length() }
    }

    private fun extractQuotedOrFirstArg(s: String): String {
        val firstQuote = s.indexOf('"')
        if (firstQuote >= 0) {
            val secondQuote = s.indexOf('"', firstQuote + 1)
            if (secondQuote > firstQuote) {
                return s.substring(firstQuote + 1, secondQuote)
            }
        }
        return s.split(Regex("\\s+")).firstOrNull().orEmpty()
    }

    private fun extractQuotedOrRest(s: String): String {
        return s.trim().removeSurrounding("\"")
    }

    private fun parseCueTimestampMs(token: String?): Long {
        if (token.isNullOrBlank()) return -1L
        val parts = token.split(':')
        if (parts.size != 3) return -1L
        val min = parts[0].toLongOrNull() ?: return -1L
        val sec = parts[1].toLongOrNull() ?: return -1L
        val frames = parts[2].toLongOrNull() ?: return -1L
        return ((min * 60L + sec) * 1000L) + (frames * 1000L / 75L)
    }
}
