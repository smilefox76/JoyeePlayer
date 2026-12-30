package com.joyee.player.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Standard SQLite schema pre-structured for v1.0 queue + favorites
 * and v1.5 multi-playlists + artist/album categorization (v1.0 reserved interface #2).
 */
class JoyeeDatabaseHelper(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE playlists (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL UNIQUE,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        // Reserved playlist id=0 for the active playback queue
        db.execSQL(
            "INSERT INTO playlists (id, name, created_at) VALUES (0, '播放队列', ${System.currentTimeMillis()})"
        )

        db.execSQL(
            """
            CREATE TABLE playlist_tracks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                playlist_id INTEGER NOT NULL,
                sort_order INTEGER NOT NULL,
                track_id TEXT NOT NULL,
                file_path TEXT NOT NULL,
                display_name TEXT NOT NULL,
                title TEXT NOT NULL,
                artist TEXT NOT NULL DEFAULT '',
                album TEXT NOT NULL DEFAULT '',
                duration_ms INTEGER NOT NULL DEFAULT 0,
                start_ms INTEGER NOT NULL DEFAULT 0,
                end_ms INTEGER NOT NULL DEFAULT -9223372036854775808,
                cue_encoding TEXT,
                added_at INTEGER NOT NULL,
                FOREIGN KEY(playlist_id) REFERENCES playlists(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_pt_playlist_order ON playlist_tracks(playlist_id, sort_order)")
        db.execSQL("CREATE INDEX idx_pt_artist ON playlist_tracks(playlist_id, artist)")
        db.execSQL("CREATE INDEX idx_pt_album ON playlist_tracks(playlist_id, album)")

        db.execSQL(
            """
            CREATE TABLE favorite_folders (
                path TEXT PRIMARY KEY,
                display_name TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        createMetadataCacheTable(db)
    }

    private fun createMetadataCacheTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS track_metadata_cache (
                file_path TEXT PRIMARY KEY,
                last_modified INTEGER NOT NULL,
                file_size INTEGER NOT NULL DEFAULT 0,
                title TEXT NOT NULL DEFAULT '',
                artist TEXT NOT NULL DEFAULT '',
                album TEXT NOT NULL DEFAULT '',
                duration_ms INTEGER NOT NULL DEFAULT 0,
                codec_name TEXT NOT NULL DEFAULT '',
                sample_rate INTEGER NOT NULL DEFAULT 0,
                channels INTEGER NOT NULL DEFAULT 0,
                bits_per_sample INTEGER NOT NULL DEFAULT 0,
                bit_rate INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
        db.enableWriteAheadLogging()
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createMetadataCacheTable(db)
        }
    }

    companion object {
        private const val DB_NAME = "joyee_player.db"
        private const val DB_VERSION = 2
        const val DEFAULT_QUEUE_PLAYLIST_ID = 0L
    }
}
