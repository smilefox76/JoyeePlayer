package com.joyee.player.data

import android.content.ContentValues
import android.content.Context
import com.joyee.player.model.TrackItem
import java.io.File

data class FavoriteFolder(
    val path: String,
    val displayName: String,
    val createdAt: Long
)

data class PlaylistMeta(
    val id: Long,
    val name: String,
    val trackCount: Int
)

class PlaylistRepository(context: Context) {
    private val dbHelper = JoyeeDatabaseHelper(context.applicationContext)

    fun getAllPlaylists(): List<PlaylistMeta> {
        val db = dbHelper.readableDatabase
        val result = mutableListOf<PlaylistMeta>()
        val sql = """
            SELECT p.id, p.name, COUNT(t.id) AS cnt
            FROM playlists p
            LEFT JOIN playlist_tracks t ON p.id = t.playlist_id
            GROUP BY p.id
            ORDER BY CASE WHEN p.id = 0 THEN 0 ELSE 1 END, p.created_at ASC
        """.trimIndent()
        db.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                result += PlaylistMeta(
                    id = c.getLong(0),
                    name = c.getString(1),
                    trackCount = c.getInt(2)
                )
            }
        }
        return result
    }

    fun createPlaylist(name: String): Long {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return -1L
        val db = dbHelper.writableDatabase
        val cv = ContentValues().apply {
            put("name", trimmed)
            put("created_at", System.currentTimeMillis())
        }
        return db.insert("playlists", null, cv)
    }

    fun renamePlaylist(playlistId: Long, newName: String): Boolean {
        if (playlistId == JoyeeDatabaseHelper.DEFAULT_QUEUE_PLAYLIST_ID) return false
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return false
        val db = dbHelper.writableDatabase
        val cv = ContentValues().apply { put("name", trimmed) }
        return runCatching {
            db.update("playlists", cv, "id = ?", arrayOf(playlistId.toString())) > 0
        }.getOrDefault(false)
    }

    fun deletePlaylist(playlistId: Long) {
        if (playlistId == JoyeeDatabaseHelper.DEFAULT_QUEUE_PLAYLIST_ID) return
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.delete("playlist_tracks", "playlist_id = ?", arrayOf(playlistId.toString()))
            db.delete("playlists", "id = ?", arrayOf(playlistId.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun appendTracks(playlistId: Long, tracks: List<TrackItem>, deduplicate: Boolean = true): Int {
        if (tracks.isEmpty()) return 0
        val existing = getTracks(playlistId)
        val existingIds = if (deduplicate) existing.mapTo(HashSet()) { it.id } else emptySet()
        val toAdd = if (deduplicate) tracks.filter { it.id !in existingIds } else tracks
        if (toAdd.isEmpty()) return 0
        replaceTracks(playlistId, existing + toAdd)
        return toAdd.size
    }

    fun removeTrackAt(playlistId: Long, index: Int): List<TrackItem> {
        val list = getTracks(playlistId).toMutableList()
        if (index in list.indices) {
            list.removeAt(index)
            replaceTracks(playlistId, list)
        }
        return list
    }

    fun removeTracksAt(playlistId: Long, indices: Set<Int>): List<TrackItem> {
        if (indices.isEmpty()) return getTracks(playlistId)
        val filtered = getTracks(playlistId).filterIndexed { idx, _ -> idx !in indices }
        replaceTracks(playlistId, filtered)
        return filtered
    }

    fun moveTrack(playlistId: Long, fromIndex: Int, toIndex: Int): List<TrackItem> {
        val list = getTracks(playlistId).toMutableList()
        if (fromIndex in list.indices && toIndex in list.indices && fromIndex != toIndex) {
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            replaceTracks(playlistId, list)
        }
        return list
    }

    fun replaceTracks(playlistId: Long, tracks: List<TrackItem>) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.delete("playlist_tracks", "playlist_id = ?", arrayOf(playlistId.toString()))
            val now = System.currentTimeMillis()
            tracks.forEachIndexed { index, track ->
                val cv = ContentValues().apply {
                    put("playlist_id", playlistId)
                    put("sort_order", index)
                    put("track_id", track.id)
                    put("file_path", track.filePath)
                    put("display_name", track.displayName)
                    put("title", track.title)
                    put("artist", track.artist)
                    put("album", track.album)
                    put("duration_ms", track.durationMs)
                    put("start_ms", track.startMs)
                    put("end_ms", track.endMs)
                    put("cue_encoding", track.cueEncoding)
                    put("added_at", now)
                }
                db.insert("playlist_tracks", null, cv)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getTracks(playlistId: Long): List<TrackItem> {
        val db = dbHelper.readableDatabase
        val result = mutableListOf<TrackItem>()
        db.query(
            "playlist_tracks",
            null,
            "playlist_id = ?",
            arrayOf(playlistId.toString()),
            null,
            null,
            "sort_order ASC"
        ).use { c ->
            val iTrackId = c.getColumnIndexOrThrow("track_id")
            val iPath = c.getColumnIndexOrThrow("file_path")
            val iName = c.getColumnIndexOrThrow("display_name")
            val iTitle = c.getColumnIndexOrThrow("title")
            val iArtist = c.getColumnIndexOrThrow("artist")
            val iAlbum = c.getColumnIndexOrThrow("album")
            val iDur = c.getColumnIndexOrThrow("duration_ms")
            val iStart = c.getColumnIndexOrThrow("start_ms")
            val iEnd = c.getColumnIndexOrThrow("end_ms")
            val iEnc = c.getColumnIndexOrThrow("cue_encoding")

            while (c.moveToNext()) {
                result += TrackItem(
                    id = c.getString(iTrackId),
                    filePath = c.getString(iPath),
                    displayName = c.getString(iName),
                    title = c.getString(iTitle),
                    artist = c.getString(iArtist),
                    album = c.getString(iAlbum),
                    durationMs = c.getLong(iDur),
                    startMs = c.getLong(iStart),
                    endMs = c.getLong(iEnd),
                    cueEncoding = if (c.isNull(iEnc)) null else c.getString(iEnc)
                )
            }
        }
        return result
    }

    fun getFavoriteFolders(): List<FavoriteFolder> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<FavoriteFolder>()
        db.query(
            "favorite_folders",
            null,
            null,
            null,
            null,
            null,
            "created_at DESC"
        ).use { c ->
            val iPath = c.getColumnIndexOrThrow("path")
            val iName = c.getColumnIndexOrThrow("display_name")
            val iCreated = c.getColumnIndexOrThrow("created_at")
            while (c.moveToNext()) {
                list += FavoriteFolder(
                    path = c.getString(iPath),
                    displayName = c.getString(iName),
                    createdAt = c.getLong(iCreated)
                )
            }
        }
        return list
    }

    fun addFavoriteFolder(dir: File): Boolean {
        val db = dbHelper.writableDatabase
        val cv = ContentValues().apply {
            put("path", dir.absolutePath)
            put("display_name", dir.name.ifBlank { dir.absolutePath })
            put("created_at", System.currentTimeMillis())
        }
        return db.insertWithOnConflict(
            "favorite_folders",
            null,
            cv,
            android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE
        ) != -1L
    }

    fun removeFavoriteFolder(path: String) {
        val db = dbHelper.writableDatabase
        db.delete("favorite_folders", "path = ?", arrayOf(path))
    }

    fun isFavoriteFolder(path: String): Boolean {
        val db = dbHelper.readableDatabase
        db.rawQuery("SELECT 1 FROM favorite_folders WHERE path = ? LIMIT 1", arrayOf(path)).use {
            return it.moveToFirst()
        }
    }

    fun toggleFavoriteFolder(dir: File): Boolean {
        return if (isFavoriteFolder(dir.absolutePath)) {
            removeFavoriteFolder(dir.absolutePath)
            false
        } else {
            addFavoriteFolder(dir)
            true
        }
    }

    private data class CachedTrackMeta(
        val lastModified: Long,
        val fileSize: Long,
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
        val codecName: String,
        val sampleRate: Int,
        val channels: Int,
        val bitsPerSample: Int,
        val bitRate: Long
    )

    fun enrichTracksFromCache(tracks: List<TrackItem>): List<TrackItem> {
        if (tracks.isEmpty()) return tracks
        val db = dbHelper.readableDatabase
        val uniquePaths = tracks.map { it.filePath }.distinct()
        val cacheMap = HashMap<String, CachedTrackMeta>(uniquePaths.size)

        for (chunk in uniquePaths.chunked(200)) {
            val placeholders = chunk.joinToString(",") { "?" }
            db.rawQuery(
                """
                SELECT file_path, last_modified, file_size, title, artist, album,
                       duration_ms, codec_name, sample_rate, channels, bits_per_sample, bit_rate
                FROM track_metadata_cache
                WHERE file_path IN ($placeholders)
                """.trimIndent(),
                chunk.toTypedArray()
            ).use { c ->
                while (c.moveToNext()) {
                    cacheMap[c.getString(0)] = CachedTrackMeta(
                        lastModified = c.getLong(1),
                        fileSize = c.getLong(2),
                        title = c.getString(3),
                        artist = c.getString(4),
                        album = c.getString(5),
                        durationMs = c.getLong(6),
                        codecName = c.getString(7),
                        sampleRate = c.getInt(8),
                        channels = c.getInt(9),
                        bitsPerSample = c.getInt(10),
                        bitRate = c.getLong(11)
                    )
                }
            }
        }

        return tracks.map { track ->
            val cached = cacheMap[track.filePath] ?: return@map track
            val f = File(track.filePath)
            val currentMod = runCatching { f.lastModified() }.getOrDefault(0L)
            if (currentMod != 0L && cached.lastModified != currentMod) {
                return@map track
            }
            if (track.isCueTrack) {
                track.copy(
                    codecName = cached.codecName.ifBlank { track.codecName },
                    sampleRate = if (cached.sampleRate > 0) cached.sampleRate else track.sampleRate,
                    channels = if (cached.channels > 0) cached.channels else track.channels,
                    bitsPerSample = if (cached.bitsPerSample > 0) cached.bitsPerSample else track.bitsPerSample,
                    bitRate = if (cached.bitRate > 0L) cached.bitRate else track.bitRate,
                    fileSizeBytes = if (track.fileSizeBytes > 0L) track.fileSizeBytes else cached.fileSize,
                    metadataLoaded = true
                )
            } else {
                track.copy(
                    title = cached.title.ifBlank { track.title },
                    artist = cached.artist.ifBlank { track.artist },
                    album = cached.album.ifBlank { track.album },
                    durationMs = if (cached.durationMs > 0L) cached.durationMs else track.durationMs,
                    codecName = cached.codecName.ifBlank { track.codecName },
                    sampleRate = if (cached.sampleRate > 0) cached.sampleRate else track.sampleRate,
                    channels = if (cached.channels > 0) cached.channels else track.channels,
                    bitsPerSample = if (cached.bitsPerSample > 0) cached.bitsPerSample else track.bitsPerSample,
                    bitRate = if (cached.bitRate > 0L) cached.bitRate else track.bitRate,
                    fileSizeBytes = if (track.fileSizeBytes > 0L) track.fileSizeBytes else cached.fileSize,
                    metadataLoaded = true
                )
            }
        }
    }

    fun saveMetadataBatchToCache(tracks: List<TrackItem>) {
        if (tracks.isEmpty()) return
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            for (track in tracks) {
                val f = File(track.filePath)
                val lastMod = runCatching { f.lastModified() }.getOrDefault(0L)
                val size = if (track.fileSizeBytes > 0L) track.fileSizeBytes else runCatching { f.length() }.getOrDefault(0L)
                val cv = ContentValues().apply {
                    put("file_path", track.filePath)
                    put("last_modified", lastMod)
                    put("file_size", size)
                    put("title", if (track.isCueTrack) "" else track.title)
                    put("artist", if (track.isCueTrack) "" else track.artist)
                    put("album", if (track.isCueTrack) "" else track.album)
                    put("duration_ms", if (track.isCueTrack) 0L else track.durationMs)
                    put("codec_name", track.codecName)
                    put("sample_rate", track.sampleRate)
                    put("channels", track.channels)
                    put("bits_per_sample", track.bitsPerSample)
                    put("bit_rate", track.bitRate)
                }
                db.insertWithOnConflict(
                    "track_metadata_cache",
                    null,
                    cv,
                    android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun updatePlaylistTrackMetadata(tracks: List<TrackItem>) {
        val nonCue = tracks.filter { !it.isCueTrack && it.metadataLoaded }
        if (nonCue.isEmpty()) return
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            for (track in nonCue) {
                val cv = ContentValues().apply {
                    put("title", track.title)
                    put("artist", track.artist)
                    put("album", track.album)
                    if (track.durationMs > 0L) put("duration_ms", track.durationMs)
                }
                db.update(
                    "playlist_tracks",
                    cv,
                    "file_path = ? AND start_ms = 0 AND end_ms = -9223372036854775808",
                    arrayOf(track.filePath)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
