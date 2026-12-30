package com.joyee.player.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Environment
import android.util.LruCache
import com.joyee.player.data.FolderSortOrder
import com.joyee.player.model.TrackItem
import com.joyee.player.nativebridge.AudioDecoderBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class FolderBrowseResult(
    val currentDir: File,
    val directories: List<File>,
    val cueFiles: List<File> = emptyList(),
    val audioTracks: List<TrackItem>,
    val error: String? = null
)

object AudioFileScanner {
    val supportedExtensions: Set<String> = setOf(
        "ape", "flac", "wav", "aiff", "aif", "alac", "wv", "tta",
        "dsf", "dff", "wma", "dts", "mpc", "mp3", "m4a", "aac", "ogg", "opus"
    )

    private val coverFileNames = listOf(
        "cover.jpg", "cover.jpeg", "cover.png",
        "folder.jpg", "folder.jpeg", "folder.png",
        "front.jpg", "front.jpeg", "front.png"
    )

    private val artworkCache = LruCache<String, Bitmap>(16)

    fun defaultRootDir(): File {
        val ext = Environment.getExternalStorageDirectory()
        val music = File(ext, "Music")
        return if (music.exists() && music.isDirectory && music.canRead()) music else ext
    }

    fun isSupportedAudio(file: File): Boolean {
        if (!file.isFile) return false
        return file.extension.lowercase() in supportedExtensions
    }

    fun isCueFile(file: File): Boolean {
        return file.isFile && file.extension.equals("cue", ignoreCase = true)
    }

    suspend fun listDirectory(
        dir: File,
        sortOrder: FolderSortOrder = FolderSortOrder.NAME_ASC
    ): FolderBrowseResult = withContext(Dispatchers.IO) {
        if (!dir.exists() || !dir.isDirectory) {
            return@withContext FolderBrowseResult(dir, emptyList(), emptyList(), emptyList(), "目录不存在: ${dir.absolutePath}")
        }
        val children = dir.listFiles()
            ?: return@withContext FolderBrowseResult(dir, emptyList(), emptyList(), emptyList(), "无法读取目录（请确认已授予文件访问权限）")

        val dirComparator: Comparator<File> = when (sortOrder) {
            FolderSortOrder.NAME_ASC -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            FolderSortOrder.NAME_DESC -> compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.name }
            FolderSortOrder.MODIFIED_DESC -> compareByDescending<File> { it.lastModified() }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        }

        val dirs = children
            .filter { it.isDirectory && !it.name.startsWith(".") }
            .sortedWith(dirComparator)

        val cues = children
            .filter { isCueFile(it) }
            .sortedWith(dirComparator)

        val tracks = children
            .filter { isSupportedAudio(it) }
            .sortedWith(dirComparator)
            .map { TrackItem.fromFile(it) }

        FolderBrowseResult(dir, dirs, cues, tracks)
    }

    suspend fun searchRecursive(
        rootDir: File,
        query: String,
        maxResults: Int = 200
    ): List<TrackItem> = withContext(Dispatchers.IO) {
        val needle = query.trim()
        if (needle.isEmpty() || !rootDir.exists() || !rootDir.isDirectory) return@withContext emptyList()
        val results = mutableListOf<TrackItem>()
        val queue = ArrayDeque<File>()
        queue.add(rootDir)

        while (queue.isNotEmpty() && results.size < maxResults) {
            val dir = queue.removeFirst()
            val files = dir.listFiles() ?: continue
            for (f in files) {
                if (results.size >= maxResults) break
                if (f.isDirectory && !f.name.startsWith(".")) {
                    queue.add(f)
                } else if (isSupportedAudio(f) && f.name.contains(needle, ignoreCase = true)) {
                    results += TrackItem.fromFile(f)
                }
            }
        }
        results.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayName })
    }

    suspend fun loadArtwork(track: TrackItem): Bitmap? = withContext(Dispatchers.IO) {
        artworkCache.get(track.filePath)?.let { return@withContext it }

        // 1. Try embedded artwork via FFmpeg
        val embedded = AudioDecoderBridge.extractArtwork(track.filePath)
        if (embedded != null && embedded.isNotEmpty()) {
            decodeScaledBitmap(embedded)?.let { bmp ->
                artworkCache.put(track.filePath, bmp)
                return@withContext bmp
            }
        }

        // 2. Fallback to folder cover image
        val parent = track.file.parentFile ?: return@withContext null
        val files = parent.listFiles() ?: return@withContext null
        val cover = files.firstOrNull { f ->
            f.isFile && f.name.lowercase() in coverFileNames
        }
        if (cover != null) {
            val bytes = runCatching { cover.readBytes() }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                decodeScaledBitmap(bytes)?.let { bmp ->
                    artworkCache.put(track.filePath, bmp)
                    return@withContext bmp
                }
            }
        }
        null
    }

    private fun decodeScaledBitmap(bytes: ByteArray, maxDim: Int = 800): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        var sample = 1
        while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) }.getOrNull()
    }
}
