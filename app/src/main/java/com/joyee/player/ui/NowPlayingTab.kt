package com.joyee.player.ui

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.joyee.player.R
import com.joyee.player.lyrics.LrcLyricProvider
import com.joyee.player.lyrics.LyricLine
import com.joyee.player.lyrics.VirtualLyricProvider
import com.joyee.player.lyrics.VirtualLyricPoem
import com.joyee.player.model.TrackItem
import com.joyee.player.player.PlaybackStateHolder
import com.joyee.player.player.PlaybackUiState
import com.joyee.player.storage.AudioFileScanner
import kotlinx.coroutines.delay
import kotlin.math.abs

private data class LyricLoadState(
    val isLoading: Boolean,
    val lyrics: List<LyricLine> = emptyList(),
    val isVirtual: Boolean = false,
    val showLoadingHint: Boolean = false
)

private data class ArtworkLoadState(
    val isLoading: Boolean,
    val bitmap: Bitmap? = null
)

@Composable
fun NowPlayingTab(
    state: PlaybackUiState,
    onSeekTo: (Long) -> Unit,
    onShowProperties: (TrackItem) -> Unit
) {
    val track = state.currentTrack
    val lyricProvider = remember { LrcLyricProvider() }
    val virtualPoem = remember(track?.id) { VirtualLyricProvider.randomPoem() }
    var artworkState by remember(track?.filePath) {
        mutableStateOf(ArtworkLoadState(isLoading = track != null))
    }
    var lyricLoadState by remember(track?.id) {
        mutableStateOf(LyricLoadState(isLoading = track != null))
    }
    val durationMs = maxOf(state.durationMs, track?.durationMs ?: 0L)
    val lyrics = remember(lyricLoadState, virtualPoem, durationMs) {
        if (lyricLoadState.isVirtual) {
            VirtualLyricProvider.createLyrics(virtualPoem, durationMs)
        } else {
            lyricLoadState.lyrics
        }
    }

    LaunchedEffect(track?.filePath) {
        val bitmap = if (track != null) AudioFileScanner.loadArtwork(track) else null
        artworkState = ArtworkLoadState(isLoading = false, bitmap = bitmap)
    }

    LaunchedEffect(track?.id) {
        val loadedLyrics = if (track != null) {
            lyricProvider.loadLyrics(track)
        } else {
            emptyList()
        }
        lyricLoadState = LyricLoadState(
            isLoading = false,
            lyrics = loadedLyrics,
            isVirtual = track != null && loadedLyrics.isEmpty()
        )
    }

    LaunchedEffect(track?.id, lyricLoadState.isLoading) {
        if (lyricLoadState.isLoading) {
            delay(500L)
            if (lyricLoadState.isLoading) {
                lyricLoadState = lyricLoadState.copy(showLoadingHint = true)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            modifier = Modifier
                .size(210.dp)
                .clip(RoundedCornerShape(14.dp))
                .then(
                    if (track != null) Modifier.clickable { onShowProperties(track) }
                    else Modifier
                ),
            color = MaterialTheme.colorScheme.surfaceVariant,
            tonalElevation = 2.dp
        ) {
            val bmp = artworkState.bitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "专辑封面（点击查看曲目属性）",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (artworkState.isLoading) {
                Box(modifier = Modifier.fillMaxSize())
            } else if (track == null) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.Default.Album,
                        contentDescription = null,
                        modifier = Modifier.size(88.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                }
            } else {
                Image(
                    painter = painterResource(R.drawable.default_fireworks_cover),
                    contentDescription = "绚烂烟火默认封面",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Text(
            text = track?.title?.ifBlank { track.displayName } ?: "未在播放",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .basicMarquee(iterations = Int.MAX_VALUE)
        )

        val artistAlbum = listOfNotNull(
            track?.artist?.takeIf { it.isNotBlank() },
            track?.album?.takeIf { it.isNotBlank() }
        ).joinToString(" · ")
        if (artistAlbum.isNotBlank()) {
            Text(
                text = artistAlbum,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }

        SyncedLyricBox(
            lyrics = lyrics,
            isLoading = lyricLoadState.isLoading,
            showLoadingHint = lyricLoadState.showLoadingHint,
            isVirtualLyrics = lyricLoadState.isVirtual,
            virtualPoem = virtualPoem,
            onSeekTo = onSeekTo,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )

        if (state.lastError != null) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.errorContainer
            ) {
                Text(
                    text = "播放异常: ${state.lastError}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
    }
}

@Composable
private fun SyncedLyricBox(
    lyrics: List<LyricLine>,
    isLoading: Boolean,
    showLoadingHint: Boolean,
    isVirtualLyrics: Boolean,
    virtualPoem: VirtualLyricPoem,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val positionMs by PlaybackStateHolder.positionMs.collectAsState()
    val listState = rememberLazyListState()
    val isSynced = remember(lyrics) { lyrics.any { it.timestampMs >= 0L } }
    val activeIndex = remember(lyrics, positionMs, isSynced) {
        if (!isSynced) -1 else lyrics.indexOfLast { it.timestampMs <= positionMs }
    }

    LaunchedEffect(activeIndex, isSynced) {
        if (!isSynced || activeIndex < 0 || lyrics.isEmpty()) return@LaunchedEffect
        if (listState.isScrollInProgress) return@LaunchedEffect
        val layoutInfo = listState.layoutInfo
        val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
        val targetItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIndex }
        if (targetItem != null) {
            val itemCenter = targetItem.offset + targetItem.size / 2
            val delta = (itemCenter - viewportCenter).toFloat()
            if (abs(delta) > 2f) {
                listState.animateScrollBy(
                    value = delta,
                    animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing)
                )
            }
        } else {
            listState.animateScrollToItem(
                index = activeIndex,
                scrollOffset = -(viewportCenter - 40).coerceAtLeast(0)
            )
        }
    }

    Surface(
        modifier = modifier.clip(RoundedCornerShape(12.dp)),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    ) {
        if (lyrics.isEmpty() && !isVirtualLyrics) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                if (!isLoading || showLoadingHint) {
                    Text(
                        text = if (isLoading) "正在查找歌词…" else "暂无歌词",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (isVirtualLyrics) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "暂时没有这首歌的歌词",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "让我们来看看${virtualPoem.author}《${virtualPoem.title}》的词。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    if (lyrics.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "正在获取歌曲时长…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    } else {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            val verticalPad = if (isSynced) {
                                (maxHeight / 2 - 22.dp).coerceAtLeast(16.dp)
                            } else {
                                10.dp
                            }
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = verticalPad),
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                itemsIndexed(lyrics, key = { idx, line -> "${idx}_${line.timestampMs}" }) { idx, line ->
                                    val active = isSynced && idx == activeIndex
                                    val textColor by animateColorAsState(
                                        targetValue = when {
                                            active -> MaterialTheme.colorScheme.primary
                                            !isSynced -> MaterialTheme.colorScheme.onSurface
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                        },
                                        animationSpec = tween(durationMillis = 280),
                                        label = "lyricTextColor"
                                    )
                                    val bgColor by animateColorAsState(
                                        targetValue = if (active) {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                        } else {
                                            Color.Transparent
                                        },
                                        animationSpec = tween(durationMillis = 280),
                                        label = "lyricBgColor"
                                    )
                                    Text(
                                        text = line.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                        color = textColor,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(bgColor)
                                            .then(
                                                if (line.timestampMs >= 0L) {
                                                    Modifier.clickable { onSeekTo(line.timestampMs) }
                                                } else {
                                                    Modifier
                                                }
                                            )
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
