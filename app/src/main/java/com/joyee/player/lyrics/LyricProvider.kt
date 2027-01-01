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
    private const val MAX_LINE_INTERVAL_MS = 8_000L
    private val poems = listOf(
        VirtualLyricPoem(
            author = "辛弃疾",
            title = "青玉案·元夕",
            text = "东风夜放花千树，更吹落、星如雨。宝马雕车香满路。" +
                "凤箫声动，玉壶光转，一夜鱼龙舞。" +
                "蛾儿雪柳黄金缕，笑语盈盈暗香去。众里寻他千百度；" +
                "蓦然回首，那人却在、灯火阑珊处。"
        ),
        VirtualLyricPoem(
            author = "苏轼",
            title = "水调歌头·明月几时有",
            text = "明月几时有？把酒问青天。不知天上宫阙，今夕是何年。" +
                "我欲乘风归去，又恐琼楼玉宇，高处不胜寒。起舞弄清影，何似在人间。" +
                "转朱阁，低绮户，照无眠。不应有恨，何事长向别时圆？" +
                "人有悲欢离合，月有阴晴圆缺，此事古难全。但愿人长久，千里共婵娟。"
        ),
        VirtualLyricPoem(
            author = "李清照",
            title = "声声慢·寻寻觅觅",
            text = "寻寻觅觅，冷冷清清，凄凄惨惨戚戚。乍暖还寒时候，最难将息。" +
                "三杯两盏淡酒，怎敌他、晚来风急？雁过也，正伤心，却是旧时相识。" +
                "满地黄花堆积，憔悴损，如今有谁堪摘？守着窗儿，独自怎生得黑？" +
                "梧桐更兼细雨，到黄昏、点点滴滴。这次第，怎一个愁字了得！"
        )
    )

    fun randomPoem(): VirtualLyricPoem = poems.random()

    fun createLyrics(poem: VirtualLyricPoem, durationMs: Long): List<LyricLine> {
        if (durationMs <= 0L) return emptyList()

        val phrases = poem.text.split(Regex("(?<=[，。；、！？])")).filter { it.isNotBlank() }
        if (phrases.isEmpty()) return emptyList()
        val intervalsNeeded = (durationMs - 1L) / MAX_LINE_INTERVAL_MS + 1L
        val lineCount = maxOf(phrases.size.toLong(), intervalsNeeded).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return List(lineCount) { index ->
            val timestampMs = durationMs / lineCount * index + durationMs % lineCount * index / lineCount
            LyricLine(timestampMs = timestampMs, text = phrases[index % phrases.size])
        }
    }
}

data class VirtualLyricPoem(
    val author: String,
    val title: String,
    val text: String
)
