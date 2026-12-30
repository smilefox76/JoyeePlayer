package com.joyee.player.player

import com.joyee.player.model.TrackItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class PlayMode(val label: String) {
    NORMAL("顺序播放"),
    LOOP_ALL("列表循环"),
    REPEAT_ONE("单曲循环"),
    SHUFFLE("随机播放");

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
