package com.joyee.player.player

import androidx.annotation.StringRes
import com.joyee.player.R
import com.joyee.player.model.TrackItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class PlayMode(@StringRes val labelRes: Int) {
    NORMAL(R.string.play_mode_normal),
    LOOP_ALL(R.string.play_mode_loop_all),
    REPEAT_ONE(R.string.play_mode_repeat_one),
    SHUFFLE(R.string.play_mode_shuffle);

    fun next(): PlayMode {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

data class PlaybackUiState(
    val queue: List<TrackItem> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val durationMs: Long = 0L,
    val playMode: PlayMode = PlayMode.LOOP_ALL,
    val activeCodecSummary: String = "",
    val lastError: String? = null
) {
    val currentTrack: TrackItem?
        get() = queue.getOrNull(currentIndex)
}

/**
 * Global reactive playback state bus shared across MainActivity,
 * v1.5 sleep timer, and v2.0 lockscreen/widgets (v1.0 reserved interface #3).
 * High-frequency position updates are isolated in [positionMs] so list UIs
 * do not recompose every 250ms.
 */
object PlaybackStateHolder {
    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    fun update(transform: (PlaybackUiState) -> PlaybackUiState) {
        _state.update(transform)
    }

    fun updatePosition(posMs: Long) {
        val safe = posMs.coerceAtLeast(0L)
        if (_positionMs.value != safe) {
            _positionMs.value = safe
        }
    }

    fun reset() {
        _state.value = PlaybackUiState()
        _positionMs.value = 0L
    }
}
