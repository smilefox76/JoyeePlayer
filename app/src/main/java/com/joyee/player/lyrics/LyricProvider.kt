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

object VirtualLyricProvider {
    private val poemLines = listOf(
        "东风夜放花千树，更吹落、星如雨。",
        "宝马雕车香满路。",
        "凤箫声动，玉壶光转，一夜鱼龙舞。",
        "蛾儿雪柳黄金缕，笑语盈盈暗香去。",
        "众里寻他千百度；",
        "蓦然回首，那人却在、灯火阑珊处。"
    )

    fun createLyrics(durationMs: Long): List<LyricLine> {
        if (durationMs <= 0L) return emptyList()

        val weights = poemLines.map { line -> line.count { !it.isWhitespace() } }
        val totalWeight = weights.sum()
        var elapsedWeight = 0
        return poemLines.mapIndexed { index, line ->
            val timestampMs = (durationMs.toDouble() * elapsedWeight / totalWeight).toLong()
            elapsedWeight += weights[index]
            LyricLine(timestampMs = timestampMs, text = line)
        }
    }
}
