package com.joyee.player.storage

import android.content.Context
import android.graphics.Canvas
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Environment
import android.util.LruCache
import com.joyee.player.R
import com.joyee.player.cue.CueParser
import com.joyee.player.data.FolderSortOrder
import com.joyee.player.data.PlaylistRepository
import com.joyee.player.model.TrackItem
import com.joyee.player.nativebridge.AudioDecoderBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class FolderBrowseResult(
    val currentDir: File,
    val directories: List<File>,
    val cueFiles: List<File> = emptyList(),
    val audioTracks: List<TrackItem>,
    val isRecursive: Boolean = false,
    val isScanning: Boolean = false,
    val recursiveCapped: Boolean = false,
    val skippedSmallFiles: Int = 0,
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

    private const val MAX_ARTWORK_CACHE_KB = 12 * 1024
    private const val MAX_THUMB_CACHE_KB = 6 * 1024
    private const val MAX_NOTIF_CACHE_KB = 2 * 1024
    private const val MAX_COVER_FILE_BYTES = 32L * 1024L * 1024L

    const val MAX_RECURSIVE_DEPTH = 8
    const val MAX_RECURSIVE_TRACKS = 5000
    const val MIN_RECURSIVE_AUDIO_BYTES = 256L * 1024L
    const val MAX_EAGER_PROBE = 120

    private val ignoredRecursiveDirNames = setOf(
        "\$recycle.bin",
        "system volume information",
        "lost.dir",
        "thumbnails"
    )

    private val artworkCache = object : LruCache<String, Bitmap>(MAX_ARTWORK_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.allocationByteCount / 1024).coerceAtLeast(1)
    }
    private val thumbCache = object : LruCache<String, Bitmap>(MAX_THUMB_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.allocationByteCount / 1024).coerceAtLeast(1)
    }
    private val notifArtworkCache = object : LruCache<String, ByteArray>(MAX_NOTIF_CACHE_KB) {
        override fun sizeOf(key: String, value: ByteArray): Int = (value.size / 1024).coerceAtLeast(1)
    }
    private val folderCoverCache = ConcurrentHashMap<String, String>()
    private val noThumbPaths: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    @OptIn(ExperimentalCoroutinesApi::class)
    private val thumbDispatcher = Dispatchers.IO.limitedParallelism(2)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val probeDispatcher = Dispatchers.IO.limitedParallelism(2)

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
            return@withContext FolderBrowseResult(
                currentDir = dir,
                directories = emptyList(),
                cueFiles = emptyList(),
                audioTracks = emptyList(),
                error = "目录不存在: ${dir.absolutePath}"
            )
        }
        val children = dir.listFiles()
            ?: return@withContext FolderBrowseResult(
                currentDir = dir,
                directories = emptyList(),
                cueFiles = emptyList(),
                audioTracks = emptyList(),
                error = "无法读取目录（请确认已授予文件访问权限）"
            )

        val dirComparator = fileComparator(sortOrder)

        val dirs = children
            .filter { it.isDirectory && !it.name.startsWith(".") }
            .sortedWith(dirComparator)

        val cues = children
            .filter { !it.name.startsWith(".") && isCueFile(it) }
            .sortedWith(dirComparator)

        val tracks = children
            .filter { !it.name.startsWith(".") && isSupportedAudio(it) }
            .sortedWith(dirComparator)
            .map { TrackItem.fromFile(it) }

        FolderBrowseResult(dir, dirs, cues, tracks)
    }

    private fun fileComparator(sortOrder: FolderSortOrder): Comparator<File> = when (sortOrder) {
        FolderSortOrder.NAME_ASC -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        FolderSortOrder.NAME_DESC -> compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.name }
        FolderSortOrder.MODIFIED_DESC -> compareByDescending<File> { it.lastModified() }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
    }

    private fun shouldSkipRecursiveDir(dir: File): Boolean {
        val name = dir.name
        if (name.startsWith(".")) return true
        if (name.lowercase(Locale.US) in ignoredRecursiveDirNames) return true
        if (name.equals("Android", ignoreCase = true)) {
            if (File(dir, "data").isDirectory || File(dir, "obb").isDirectory) return true
        }
        return false
    }

    private data class FolderTrackBlock(
        val relPath: String,
        val latestModified: Long,
        val tracks: List<TrackItem>
    )

    suspend fun listRecursive(
        rootDir: File,
        sortOrder: FolderSortOrder = FolderSortOrder.NAME_ASC
    ): FolderBrowseResult = withContext(Dispatchers.IO) {
        if (!rootDir.exists() || !rootDir.isDirectory) {
            return@withContext FolderBrowseResult(
                currentDir = rootDir,
                directories = emptyList(),
                cueFiles = emptyList(),
                audioTracks = emptyList(),
                isRecursive = true,
                error = "目录不存在: ${rootDir.absolutePath}"
            )
        }
        val rootChildren = rootDir.listFiles()
            ?: return@withContext FolderBrowseResult(
                currentDir = rootDir,
                directories = emptyList(),
                cueFiles = emptyList(),
                audioTracks = emptyList(),
                isRecursive = true,
                error = "无法读取目录（请确认已授予文件访问权限）"
            )

        val rootPrefix = rootDir.absolutePath.trimEnd('/', '\\') + File.separator
        val stack = ArrayDeque<Pair<File, Int>>()
        stack.addLast(rootDir to 0)
        val visitedCanonical = HashSet<String>()
        val blocks = mutableListOf<FolderTrackBlock>()
        val fileOrder = fileComparator(sortOrder)
        val standaloneComparator = Comparator<File> { a, b ->
            ensureActive()
            fileOrder.compare(a, b)
        }

        var totalTracks = 0
        var capped = false
        var skippedSmall = 0

        while (stack.isNotEmpty() && !capped) {
            currentCoroutineContext().ensureActive()
            val (dir, depth) = stack.removeLast()
            val canonical = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            if (!visitedCanonical.add(canonical)) continue

            val children = if (dir === rootDir) rootChildren else (dir.listFiles() ?: continue)

            val subDirs = mutableListOf<File>()
            val cues = mutableListOf<File>()
            val audioFiles = mutableListOf<File>()
            for (child in children) {
                ensureActive()
                if (child.name.startsWith(".")) continue
                when {
                    child.isDirectory -> if (depth < MAX_RECURSIVE_DEPTH && !shouldSkipRecursiveDir(child)) {
                        subDirs += child
                    }
                    isCueFile(child) -> cues += child
                    isSupportedAudio(child) -> audioFiles += child
                }
            }
            subDirs.sortWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.name })
            for (sub in subDirs) {
                ensureActive()
                stack.addLast(sub to (depth + 1))
            }
            if (audioFiles.isEmpty()) continue

            // Prefer UTF-named CUE sheets first when a folder contains both GBK and UTF-8 CUEs
            cues.sortWith(
                compareBy<File> { if (it.name.contains("utf", ignoreCase = true)) 0 else 1 }
                    .then(standaloneComparator)
            )
            audioFiles.sortWith(standaloneComparator)
            val byStem: Map<String, List<File>> = if (cues.isEmpty()) emptyMap() else audioFiles.groupBy {
                ensureActive()
                it.nameWithoutExtension.lowercase(Locale.ROOT)
            }

            val claimedImagePaths = HashSet<String>()
            val smallCheckedPaths = HashSet<String>()
            val multiFileCueMeta = HashMap<String, TrackItem>()
            val folderItems = mutableListOf<Pair<Long, List<TrackItem>>>()

            for (cue in cues) {
                ensureActive()
                val parsed = CueParser.parse(cue) { ref ->
                    ensureActive()
                    val matches = byStem[ref.substringBeforeLast('.').lowercase(Locale.ROOT)].orEmpty()
                    matches.firstOrNull { it.name == ref }
                        ?: matches.singleOrNull { it.name.equals(ref, ignoreCase = true) }
                        ?: matches.singleOrNull()
                }
                if (parsed.error != null || parsed.tracks.isEmpty()) continue

                val splitsImage = parsed.tracks.any { it.isCueTrack }
                if (splitsImage) {
                    val validTracks = mutableListOf<TrackItem>()
                    for (t in parsed.tracks) {
                        ensureActive()
                        if (t.filePath in claimedImagePaths) continue
                        if (t.fileSizeBytes < MIN_RECURSIVE_AUDIO_BYTES) {
                            if (smallCheckedPaths.add(t.filePath)) skippedSmall++
                            continue
                        }
                        validTracks += t
                    }
                    if (validTracks.isNotEmpty()) {
                        validTracks.forEach { claimedImagePaths.add(it.filePath) }
                        val mtime = validTracks.distinctBy { it.filePath }.maxOfOrNull {
                            ensureActive()
                            runCatching { File(it.filePath).lastModified() }.getOrDefault(0L)
                        } ?: cue.lastModified()
                        folderItems += mtime to validTracks
                    }
                } else {
                    for (t in parsed.tracks) {
                        ensureActive()
                        multiFileCueMeta.putIfAbsent(t.filePath, t)
                    }
                }
            }

            for (f in audioFiles) {
                ensureActive()
                val path = f.absolutePath
                if (path in claimedImagePaths) continue
                val size = runCatching { f.length() }.getOrDefault(0L)
                if (size < MIN_RECURSIVE_AUDIO_BYTES) {
                    if (smallCheckedPaths.add(path)) skippedSmall++
                    continue
                }
                var item = TrackItem.fromFile(f, knownSizeBytes = size)
                multiFileCueMeta[path]?.let { cueMeta ->
                    item = item.copy(
                        title = cueMeta.title.ifBlank { item.title },
                        artist = cueMeta.artist,
                        album = cueMeta.album
                    )
                }
                folderItems += f.lastModified() to listOf(item)
            }

            if (folderItems.isEmpty()) continue

            val orderedUnits = if (sortOrder == FolderSortOrder.MODIFIED_DESC) {
                folderItems.sortedByDescending { it.first }
            } else {
                folderItems
            }

            val folderTracks = mutableListOf<TrackItem>()
            for ((_, unitTracks) in orderedUnits) {
                ensureActive()
                for (tr in unitTracks) {
                    if (totalTracks >= MAX_RECURSIVE_TRACKS) {
                        capped = true
                        break
                    }
                    folderTracks += tr
                    totalTracks++
                }
                if (capped) break
            }

            if (folderTracks.isNotEmpty()) {
                val abs = dir.absolutePath
                val relPath = if (abs.startsWith(rootPrefix)) {
                    abs.removePrefix(rootPrefix).replace('\\', '/')
                } else {
                    ""
                }
                val latestMod = folderItems.maxOfOrNull { it.first } ?: 0L
                blocks += FolderTrackBlock(relPath, latestMod, folderTracks)
            }
        }

        val sortedBlocks = when (sortOrder) {
            FolderSortOrder.NAME_ASC -> blocks.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.relPath })
            FolderSortOrder.NAME_DESC -> blocks.sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.relPath })
            FolderSortOrder.MODIFIED_DESC -> blocks.sortedWith(
                compareByDescending<FolderTrackBlock> { it.latestModified }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.relPath }
            )
        }

        FolderBrowseResult(
            currentDir = rootDir,
            directories = emptyList(),
            cueFiles = emptyList(),
            audioTracks = sortedBlocks.flatMap { it.tracks },
            isRecursive = true,
            recursiveCapped = capped,
            skippedSmallFiles = skippedSmall
        )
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

    fun getCachedThumbnail(track: TrackItem): Bitmap? {
        thumbCache.get(track.filePath)?.let { return it }
        val coverPath = folderCoverCache[track.parentPath]
        if (!coverPath.isNullOrEmpty()) {
            thumbCache.get("dir:$coverPath")?.let { return it }
        }
        return null
    }

    suspend fun loadThumbnail(track: TrackItem, targetPx: Int = 112): Bitmap? = withContext(thumbDispatcher) {
        thumbCache.get(track.filePath)?.let { return@withContext it }
        if (track.filePath in noThumbPaths) return@withContext null

        // 1. Try embedded artwork via FFmpeg
        val embedded = AudioDecoderBridge.extractArtwork(track.filePath)
        if (embedded != null && embedded.isNotEmpty()) {
            decodeScaledBitmap(embedded, maxDim = targetPx)?.let { bmp ->
                thumbCache.put(track.filePath, bmp)
                return@withContext bmp
            }
        }

        // 2. Fallback to shared folder cover image (decoded once per album folder)
        val coverPath = findFolderCoverPath(track.file.parentFile)
        if (coverPath.isNotEmpty()) {
            val dirKey = "dir:$coverPath"
            thumbCache.get(dirKey)?.let { cached ->
                thumbCache.put(track.filePath, cached)
                return@withContext cached
            }
            decodeScaledBitmapFile(coverPath, maxDim = targetPx)?.let { bmp ->
                thumbCache.put(dirKey, bmp)
                thumbCache.put(track.filePath, bmp)
                return@withContext bmp
            }
        }

        if (noThumbPaths.size > 512) noThumbPaths.clear()
        noThumbPaths.add(track.filePath)
        null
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
        val coverPath = findFolderCoverPath(track.file.parentFile)
        if (coverPath.isNotEmpty()) {
            decodeScaledBitmapFile(coverPath)?.let { bmp ->
                artworkCache.put(track.filePath, bmp)
                return@withContext bmp
            }
        }
        null
    }

    suspend fun loadNotificationArtworkBytes(
        context: Context,
        track: TrackItem,
        maxDim: Int = 512
    ): ByteArray? =
        withContext(Dispatchers.IO) {
            notifArtworkCache.get(track.filePath)?.let { return@withContext it }
            val artwork = loadArtwork(track)
            val bmp = artwork ?: createDefaultNotificationArtwork(context, maxDim)
                ?: return@withContext null
            val scaled = if (bmp.width > maxDim || bmp.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / bmp.width, maxDim.toFloat() / bmp.height)
                Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * ratio).toInt().coerceAtLeast(1),
                    (bmp.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                bmp
            }
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, baos)
            if (scaled !== bmp) scaled.recycle()
            if (artwork == null) bmp.recycle()
            val bytes = baos.toByteArray()
            if (bytes.isNotEmpty()) {
                notifArtworkCache.put(track.filePath, bytes)
                bytes
            } else {
                null
            }
        }

    private fun createDefaultNotificationArtwork(context: Context, maxDim: Int): Bitmap? {
        val drawable = context.getDrawable(R.drawable.default_fireworks_cover) ?: return null
        val size = maxDim.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        return bitmap
    }

    suspend fun probeTracksInBatches(
        tracks: List<TrackItem>,
        repository: PlaylistRepository,
        batchSize: Int = 6,
        updatePlaylists: Boolean = false,
        onBatchUpdated: (Map<String, TrackItem>) -> Unit
    ) = withContext(probeDispatcher) {
        val pendingByPath = linkedMapOf<String, TrackItem>()
        for (t in tracks) {
            if (!t.metadataLoaded) {
                val existing = pendingByPath[t.filePath]
                if (existing == null || (existing.isCueTrack && !t.isCueTrack)) {
                    pendingByPath[t.filePath] = t
                }
            }
        }
        if (pendingByPath.isEmpty()) return@withContext

        val batchList = mutableListOf<TrackItem>()
        val batchMap = linkedMapOf<String, TrackItem>()

        for ((path, sampleTrack) in pendingByPath) {
            if (!currentCoroutineContext().isActive) break
            val info = AudioDecoderBridge.probeStreamInfo(path)
            val enriched = if (info != null) {
                sampleTrack.applyStreamInfo(info)
            } else {
                sampleTrack.copy(metadataLoaded = true)
            }
            batchList += enriched
            batchMap[path] = enriched

            if (batchList.size >= batchSize) {
                repository.saveMetadataBatchToCache(batchList)
                if (updatePlaylists) repository.updatePlaylistTrackMetadata(batchList)
                val snapshot = HashMap(batchMap)
                withContext(Dispatchers.Main) { onBatchUpdated(snapshot) }
                batchList.clear()
                batchMap.clear()
            }
        }

        if (batchList.isNotEmpty() && currentCoroutineContext().isActive) {
            repository.saveMetadataBatchToCache(batchList)
            if (updatePlaylists) repository.updatePlaylistTrackMetadata(batchList)
            val snapshot = HashMap(batchMap)
            withContext(Dispatchers.Main) { onBatchUpdated(snapshot) }
        }
    }

    private fun findFolderCoverPath(parent: File?): String {
        if (parent == null) return ""
        val key = parent.absolutePath
        folderCoverCache[key]?.let { return it }
        val files = parent.listFiles() ?: return ""
        val cover = files.firstOrNull { f ->
            f.isFile && f.name.lowercase() in coverFileNames
        }
        val resolved = cover?.absolutePath ?: ""
        folderCoverCache[key] = resolved
        return resolved
    }

    private fun decodeScaledBitmap(bytes: ByteArray, maxDim: Int = 800): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        var sample = 1
        while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) }.getOrNull()
    }

    private fun decodeScaledBitmapFile(path: String, maxDim: Int = 800): Bitmap? {
        val file = File(path)
        if (!file.isFile || file.length() !in 1L..MAX_COVER_FILE_BYTES) return null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        var sample = 1
        while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return runCatching { BitmapFactory.decodeFile(path, decodeOpts) }.getOrNull()
    }
}
