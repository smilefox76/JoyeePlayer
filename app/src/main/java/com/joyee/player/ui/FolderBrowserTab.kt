package com.joyee.player.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.joyee.player.data.FolderSortOrder
import com.joyee.player.data.PlaylistRepository
import com.joyee.player.model.TrackItem
import com.joyee.player.storage.FolderBrowseResult
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderBrowserTab(
    hasStoragePermission: Boolean,
    onRequestStoragePermission: () -> Unit,
    browseResult: FolderBrowseResult,
    sortOrder: FolderSortOrder,
    isFavorite: Boolean,
    currentPlayingPath: String?,
    repository: PlaylistRepository,
    locateRequestNonce: Int,
    lastHandledLocateNonce: Int,
    onLocateHandled: (Int) -> Unit,
    onSelectionModeChange: (Boolean) -> Unit,
    onGoUp: () -> Unit,
    onCycleSortOrder: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenDir: (File) -> Unit,
    onOpenCue: (File) -> Unit,
    onPlayTrack: (List<TrackItem>, Int) -> Unit,
    onAppendToQueue: (List<TrackItem>) -> Int,
    onShowProperties: (TrackItem) -> Unit
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()

    var selectionMode by remember { mutableStateOf(false) }
    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showBatchPlaylistDialog by remember { mutableStateOf(false) }

    LaunchedEffect(browseResult.currentDir.absolutePath) {
        selectionMode = false
        selectedPaths = emptySet()
    }

    LaunchedEffect(locateRequestNonce, browseResult, currentPlayingPath) {
        if (locateRequestNonce <= lastHandledLocateNonce || currentPlayingPath == null) return@LaunchedEffect
        val audioIndex = browseResult.audioTracks.indexOfFirst { it.filePath == currentPlayingPath }
        if (audioIndex >= 0) {
            onLocateHandled(locateRequestNonce)
            val targetItemIndex = browseResult.directories.size + browseResult.cueFiles.size + audioIndex
            val layoutInfo = listState.layoutInfo
            val viewportHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
            val itemHeight = layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 140
            val centerOffset = -((viewportHeight - itemHeight) / 2).coerceAtLeast(0)
            listState.animateScrollToItem(targetItemIndex, scrollOffset = centerOffset)
        }
    }

    DisposableEffect(selectionMode) {
        onSelectionModeChange(selectionMode)
        onDispose { onSelectionModeChange(false) }
    }

    BackHandler(enabled = selectionMode) {
        selectionMode = false
        selectedPaths = emptySet()
    }

    if (!hasStoragePermission) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "需要本地存储访问权限",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "为了自由浏览并播放任意文件夹中的 APE / FLAC / WAV / DSD 等无损音频，请授予「所有文件访问权限」。应用完全离线，无联网权限。",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                    Button(onClick = onRequestStoragePermission) {
                        Text("去授权")
                    }
                }
            }
        }
        return
    }

    val selectedTracks = remember(browseResult.audioTracks, selectedPaths) {
        browseResult.audioTracks.filter { it.filePath in selectedPaths }
    }
    val allSelected = browseResult.audioTracks.isNotEmpty() &&
        selectedTracks.size == browseResult.audioTracks.size

    Column(modifier = Modifier.fillMaxSize()) {
        if (selectionMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        selectionMode = false
                        selectedPaths = emptySet()
                    }
                ) {
                    Icon(Icons.Default.Close, contentDescription = "退出多选")
                }
                Text(
                    text = "已选 ${selectedTracks.size} / ${browseResult.audioTracks.size} 首",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (selectedTracks.size == 1) {
                    TextButton(onClick = { onShowProperties(selectedTracks.first()) }) {
                        Text("属性")
                    }
                }
                TextButton(
                    onClick = {
                        selectedPaths = if (allSelected) {
                            emptySet()
                        } else {
                            browseResult.audioTracks.map { it.filePath }.toSet()
                        }
                    }
                ) {
                    Text(if (allSelected) "取消全选" else "全选")
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onGoUp) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回上级")
                }
                Text(
                    text = "${browseResult.directories.size} 个文件夹 · ${browseResult.audioTracks.size} 首歌曲",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        if (browseResult.audioTracks.isNotEmpty()) {
                            onPlayTrack(browseResult.audioTracks, 0)
                        }
                    },
                    enabled = browseResult.audioTracks.isNotEmpty()
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "播放当前目录全部歌曲")
                }
                IconButton(
                    onClick = {
                        selectionMode = true
                        selectedPaths = emptySet()
                    },
                    enabled = browseResult.audioTracks.isNotEmpty()
                ) {
                    Icon(Icons.Default.Checklist, contentDescription = "多选歌曲")
                }
                IconButton(onClick = onCycleSortOrder) {
                    Icon(Icons.Default.SortByAlpha, contentDescription = "排序: ${sortOrder.label}")
                }
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = "收藏当前目录",
                        tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        HorizontalDivider()

        if (browseResult.error != null) {
            Text(
                text = browseResult.error,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .weight(1f)
                    .padding(16.dp)
            )
        } else if (browseResult.directories.isEmpty() && browseResult.cueFiles.isEmpty() && browseResult.audioTracks.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "当前目录没有子文件夹或支持的音频文件",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                items(browseResult.directories, key = { it.absolutePath }) { dir ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(if (selectionMode) 0.4f else 1f)
                            .clickable(enabled = !selectionMode) { onOpenDir(dir) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = dir.name,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    HorizontalDivider(thickness = 0.5.dp)
                }

                items(browseResult.cueFiles, key = { "cue_${it.absolutePath}" }) { cue ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(if (selectionMode) 0.4f else 1f)
                            .clickable(enabled = !selectionMode) { onOpenCue(cue) }
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.LibraryMusic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = cue.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "CUE 分轨专辑 · 点击展开播放",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp)
                }

                itemsIndexed(browseResult.audioTracks, key = { _, item -> item.filePath }) { index, track ->
                    val isCurrent = track.filePath == currentPlayingPath
                    val isSelected = selectionMode && track.filePath in selectedPaths
                    val toggleSelection = {
                        selectedPaths = if (track.filePath in selectedPaths) {
                            selectedPaths - track.filePath
                        } else {
                            selectedPaths + track.filePath
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                when {
                                    isSelected -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                                    isCurrent -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    else -> MaterialTheme.colorScheme.surface
                                }
                            )
                            .combinedClickable(
                                onClick = {
                                    if (selectionMode) {
                                        toggleSelection()
                                    } else {
                                        onPlayTrack(browseResult.audioTracks, index)
                                    }
                                },
                                onLongClick = {
                                    if (!selectionMode) {
                                        selectionMode = true
                                        selectedPaths = setOf(track.filePath)
                                    } else {
                                        toggleSelection()
                                    }
                                }
                            )
                            .padding(
                                start = if (selectionMode) 4.dp else 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = 8.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (selectionMode) {
                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = { toggleSelection() }
                            )
                        }
                        TrackThumbnail(track = track, isCurrent = isCurrent)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = if (isCurrent) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (isCurrent) track.formatListSubtitle() else track.formatCompactSubtitle(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = if (isCurrent) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier
                            )
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp)
                }
            }
        }

        if (selectionMode) {
            val hasSelection = selectedTracks.isNotEmpty()
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                tonalElevation = 3.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { showBatchPlaylistDialog = true },
                        enabled = hasSelection
                    ) {
                        Icon(Icons.Default.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("加入歌单")
                    }
                    TextButton(
                        onClick = {
                            val added = onAppendToQueue(selectedTracks)
                            Toast.makeText(
                                context,
                                queueAppendMessage(added, selectedTracks.size),
                                Toast.LENGTH_SHORT
                            ).show()
                            if (added >= 0) {
                                selectionMode = false
                                selectedPaths = emptySet()
                            }
                        },
                        enabled = hasSelection
                    ) {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("加入队列")
                    }
                    TextButton(
                        onClick = {
                            onPlayTrack(selectedTracks, 0)
                            selectionMode = false
                            selectedPaths = emptySet()
                        },
                        enabled = hasSelection
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("立即播放")
                    }
                }
            }
        }
    }

    if (showBatchPlaylistDialog && selectedTracks.isNotEmpty()) {
        BatchAddToPlaylistDialog(
            tracks = selectedTracks,
            repository = repository,
            showQueueOption = false,
            onCompleted = {
                showBatchPlaylistDialog = false
                selectionMode = false
                selectedPaths = emptySet()
            },
            onDismiss = { showBatchPlaylistDialog = false }
        )
    }
}