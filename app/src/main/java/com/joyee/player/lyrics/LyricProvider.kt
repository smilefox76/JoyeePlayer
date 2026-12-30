package com.joyee.player.lyrics

import com.joyee.player.model.TrackItem

data class LyricLine(
    val timestampMs: Long,
    val text: String
)

/**
 * Reserved extension point for v1.5 local .lrc / embedded lyric loading
 * and v2.0 lockscreen lyrics (v1.0 reserved interface #5).
 */
interface LyricProvider {
    suspend fun loadLyrics(track: TrackItem): List<LyricLine>
}

class NoOpLyricProvider : LyricProvider {
    override suspend fun loadLyrics(track: TrackItem): List<LyricLine> = emptyList()
}
