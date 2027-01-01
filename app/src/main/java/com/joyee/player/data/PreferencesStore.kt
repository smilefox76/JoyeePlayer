package com.joyee.player.data

import android.content.Context
import androidx.annotation.StringRes
import com.joyee.player.R
import com.joyee.player.player.PlayMode

enum class FolderSortOrder(@StringRes val labelRes: Int) {
    NAME_ASC(R.string.sort_name_asc),
    NAME_DESC(R.string.sort_name_desc),
    MODIFIED_DESC(R.string.sort_modified_desc)
}

enum class FontScaleOption(@StringRes val labelRes: Int, val scale: Float) {
    SMALL(R.string.font_small, 0.9f),
    STANDARD(R.string.font_standard, 1.0f),
    LARGE(R.string.font_large, 1.1f),
    EXTRA_LARGE(R.string.font_extra_large, 1.2f)
}

enum class AppLanguage(val code: String) {
    SYSTEM("system"),
    ENGLISH("en"),
    CHINESE("zh");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code == code } ?: SYSTEM
    }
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

    var appLanguage: AppLanguage
        get() = AppLanguage.fromCode(prefs.getString(KEY_APP_LANGUAGE, AppLanguage.SYSTEM.code))
        set(value) {
            prefs.edit().putString(KEY_APP_LANGUAGE, value.code).apply()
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
        private const val KEY_APP_LANGUAGE = "app_language"
    }
}
