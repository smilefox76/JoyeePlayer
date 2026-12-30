package com.joyee.player.data

import android.content.Context
import com.joyee.player.player.PlayMode

enum class FolderSortOrder(val label: String) {
    NAME_ASC("名称 A→Z"),
    NAME_DESC("名称 Z→A"),
    MODIFIED_DESC("修改时间 新→旧")
}

enum class FontScaleOption(val label: String, val scale: Float) {
    SMALL("小", 0.9f),
    STANDARD("标准", 1.0f),
    LARGE("大", 1.1f),
    EXTRA_LARGE("超大", 1.2f)
}

class PreferencesStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "joyee_player_prefs",
        Context.MODE_PRIVATE
    )

    var lastDirPath: String?
        get() = prefs.getString(KEY_LAST_DIR, null)
        set(value) {
            prefs.edit().putString(KEY_LAST_DIR, value).apply()
        }

    var lastTrackIndex: Int
        get() = prefs.getInt(KEY_LAST_TRACK_INDEX, 0)
        set(value) {
            prefs.edit().putInt(KEY_LAST_TRACK_INDEX, value).apply()
        }

    var lastPositionMs: Long
        get() = prefs.getLong(KEY_LAST_POSITION_MS, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_POSITION_MS, value).apply()
        }

    var playMode: PlayMode
        get() {
            val raw = prefs.getString(KEY_PLAY_MODE, PlayMode.LOOP_ALL.name)
            return runCatching { PlayMode.valueOf(raw ?: PlayMode.LOOP_ALL.name) }
                .getOrDefault(PlayMode.LOOP_ALL)
        }
        set(value) {
            prefs.edit().putString(KEY_PLAY_MODE, value.name).apply()
        }

    var folderSortOrder: FolderSortOrder
        get() {
            val raw = prefs.getString(KEY_FOLDER_SORT, FolderSortOrder.NAME_ASC.name)
            return runCatching { FolderSortOrder.valueOf(raw ?: FolderSortOrder.NAME_ASC.name) }
                .getOrDefault(FolderSortOrder.NAME_ASC)
        }
        set(value) {
            prefs.edit().putString(KEY_FOLDER_SORT, value.name).apply()
        }

    var fontScaleOption: FontScaleOption
        get() {
            val raw = prefs.getString(KEY_FONT_SCALE, FontScaleOption.STANDARD.name)
            return runCatching { FontScaleOption.valueOf(raw ?: FontScaleOption.STANDARD.name) }
                .getOrDefault(FontScaleOption.STANDARD)
        }
        set(value) {
            prefs.edit().putString(KEY_FONT_SCALE, value.name).apply()
        }

    fun savePlaybackResume(index: Int, positionMs: Long) {
        prefs.edit()
            .putInt(KEY_LAST_TRACK_INDEX, index.coerceAtLeast(0))
            .putLong(KEY_LAST_POSITION_MS, positionMs.coerceAtLeast(0L))
            .apply()
    }

    companion object {
        private const val KEY_LAST_DIR = "last_dir_path"
        private const val KEY_LAST_TRACK_INDEX = "last_track_index"
        private const val KEY_LAST_POSITION_MS = "last_position_ms"
        private const val KEY_PLAY_MODE = "play_mode"
        private const val KEY_FOLDER_SORT = "folder_sort_order"
        private const val KEY_FONT_SCALE = "font_scale_option"
    }
}
