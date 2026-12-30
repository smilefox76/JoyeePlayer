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

class PlaylistRepository(context: Context) {
    private val dbHelper = JoyeeDatabaseHelper(context.applicationContext)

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
}
