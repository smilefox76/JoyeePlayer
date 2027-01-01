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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.AccountTree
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
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.joyee.player.R
import com.joyee.player.data.FolderSortOrder
import com.joyee.player.data.PlaylistRepository
import com.joyee.player.model.TrackItem
import com.joyee.player.storage.FolderBrowseResult
import com.joyee.player.storage.FolderBrowseError
import java.io.File

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun FolderBrowserTab(
    hasStoragePermission: Boolean,
    onRequestStoragePermission: () -> Unit,
    browseResult: FolderBrowseResult,
    sortOrder: FolderSortOrder,
    isFavorite: Boolean,
    currentTrack: TrackItem?,
    repository: PlaylistRepository,
    locateRequestNonce: Int,
    lastHandledLocateNonce: Int,
    onLocateHandled: (Int) -> Unit,
    onSelectionModeChange: (Boolean) -> Unit,
    onGoUp: () -> Unit,
    onToggleRecursive: () -> Unit,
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
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showBatchPlaylistDialog by remember { mutableStateOf(false) }

    fun isTrackCurrent(track: TrackItem): Boolean {
        val cur = currentTrack ?: return false
        if (track.isSamePlaybackTarget(cur)) return true
        return !browseResult.isRecursive && !track.isCueTrack && track.filePath == cur.filePath
    }

    LaunchedEffect(browseResult.currentDir.absolutePath, browseResult.isRecursive) {
        selectionMode = false
        selectedIds = emptySet()
        if (locateRequestNonce <= lastHandledLocateNonce) {
            listState.scrollToItem(0)
        }
    }

    LaunchedEffect(locateRequestNonce, browseResult, currentTrack?.id, currentTrack?.filePath) {
        if (locateRequestNonce <= lastHandledLocateNonce || currentTrack == null || browseResult.isScanning) {
            return@LaunchedEffect
        }
        val audioIndex = browseResult.audioTracks.indexOfFirst { isTrackCurrent(it) }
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

    BackHandler(enabled = selectionMode || browseResult.isRecursive) {
        if (selectionMode) {
            selectionMode = false
            selectedIds = emptySet()
        } else {
            onToggleRecursive()
        }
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
                        text = stringResource(R.string.folder_permission_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.folder_permission_body),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                    Button(onClick = onRequestStoragePermission) {
                        Text(stringResource(R.string.folder_grant_access))
                    }
                }
            }
        }
        return
    }

    val selectedTracks = remember(browseResult.audioTracks, selectedIds) {
        browseResult.audioTracks.filter { it.id in selectedIds }
    }
    val allSelected = browseResult.audioTracks.isNotEmpty() &&
        selectedTracks.size == browseResult.audioTracks.size
    val rootPrefix = remember(browseResult.currentDir.absolutePath) {
        browseResult.currentDir.absolutePath.trimEnd('/', '\\') + File.separator
    }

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
                        selectedIds = emptySet()
                    }
                ) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.selection_exit))
                }
                Text(
                    text = stringResource(R.string.selection_count, selectedTracks.size, browseResult.audioTracks.size),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (selectedTracks.size == 1) {
                    TextButton(onClick = { onShowProperties(selectedTracks.first()) }) {
                        Text(stringResource(R.string.properties))
                    }
                }
                TextButton(
                    onClick = {
                        selectedIds = if (allSelected) {
                            emptySet()
                        } else {
                            browseResult.audioTracks.map { it.id }.toSet()
                        }
                    }
                ) {
                    Text(stringResource(if (allSelected) R.string.clear_selection_short else R.string.select_all_short))
                }
            }
        } else {
            val statusSummary = when {
                browseResult.isScanning -> stringResource(R.string.selection_recursive_scanning)
                browseResult.isRecursive -> listOfNotNull(
                    stringResource(R.string.selection_recursive, browseResult.audioTracks.size),
                    if (browseResult.recursiveCapped) stringResource(R.string.selection_recursive_capped) else null,
                    if (browseResult.skippedSmallFiles > 0) {
                        stringResource(R.string.selection_skipped_small, browseResult.skippedSmallFiles)
                    } else null
                ).joinToString(" · ")
                else -> stringResource(
                    R.string.selection_summary,
                    browseResult.directories.size,
                    browseResult.audioTracks.size
                )
            }
            val canToggleRecursive = browseResult.isRecursive ||
                browseResult.isScanning ||
                browseResult.directories.isNotEmpty() ||
                browseResult.cueFiles.isNotEmpty() ||
                browseResult.audioTracks.isNotEmpty()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onGoUp) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back_to_parent))
                }
                Text(
                    text = statusSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (browseResult.isRecursive) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (browseResult.isRecursive) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onToggleRecursive,
                    enabled = canToggleRecursive
                ) {
                    if (browseResult.isRecursive) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountTree,
                                contentDescription = stringResource(R.string.exit_recursive),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(6.dp)
                            )
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Default.AccountTree,
                            contentDescription = stringResource(R.string.recursive_all_music)
                        )
                    }
                }
                IconButton(
                    onClick = {
                        selectionMode = true
                        selectedIds = emptySet()
                    },
                    enabled = !browseResult.isScanning && browseResult.audioTracks.isNotEmpty()
                ) {
                    Icon(Icons.Default.Checklist, contentDescription = stringResource(R.string.multiselect_tracks))
                }
                IconButton(onClick = onCycleSortOrder) {
                    Icon(
                        Icons.Default.SortByAlpha,
                        contentDescription = stringResource(R.string.sort_by, stringResource(sortOrder.labelRes))
                    )
                }
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = stringResource(R.string.favorite_current_directory),
                        tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        HorizontalDivider()

        if (browseResult.error != null) {
            Text(
                text = when (browseResult.error) {
                    FolderBrowseError.DIRECTORY_MISSING ->
                        stringResource(R.string.folder_error_missing, browseResult.errorPath.orEmpty())
                    FolderBrowseError.DIRECTORY_UNREADABLE ->
                        stringResource(R.string.folder_error_unreadable)
                    null -> ""
                },
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .weight(1f)
                    .padding(16.dp)
            )
        } else if (browseResult.isScanning && browseResult.audioTracks.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
                    Text(
                        text = stringResource(R.string.folder_recursive_scanning),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else if (browseResult.directories.isEmpty() && browseResult.cueFiles.isEmpty() && browseResult.audioTracks.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                val emptyText = if (browseResult.isRecursive) {
                    val noTracks = stringResource(R.string.folder_recursive_empty)
                    if (browseResult.skippedSmallFiles > 0) {
                        "$noTracks\n${stringResource(R.string.folder_filtered_small_files, browseResult.skippedSmallFiles)}"
                    } else {
                        noTracks
                    }
                } else {
                    stringResource(R.string.folder_empty)
                }
                Text(
                    text = emptyText,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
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
                                text = stringResource(R.string.cue_album_expand),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp)
                }

                itemsIndexed(browseResult.audioTracks, key = { _, item -> item.id }) { index, track ->
                    val isCurrent = isTrackCurrent(track)
                    val isSelected = selectionMode && track.id in selectedIds
                    val toggleSelection = {
                        selectedIds = if (track.id in selectedIds) {
                            selectedIds - track.id
                        } else {
                            selectedIds + track.id
                        }
                    }
                    val parentAbs = track.file.parent ?: ""
                    val relDir = if (browseResult.isRecursive && parentAbs.startsWith(rootPrefix)) {
                        parentAbs.removePrefix(rootPrefix).replace('\\', '/')
                    } else {
                        ""
                    }
                    val baseSubtitle = if (isCurrent) track.formatListSubtitle() else track.formatCompactSubtitle()
                    val rowSubtitle = buildString {
                        if (relDir.isNotEmpty()) {
                            append(relDir)
                            append(" · ")
                        }
                        if (track.isCueTrack) {
                            append("CUE · ")
                        }
                        append(baseSubtitle)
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
                                        selectedIds = setOf(track.id)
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
                                text = rowSubtitle,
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
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalArrangement = Arrangement.Center
                ) {
                    TextButton(
                        onClick = { showBatchPlaylistDialog = true },
                        enabled = hasSelection
                    ) {
                        Icon(Icons.Default.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.folder_add_to_playlist), maxLines = 1)
                    }
                    TextButton(
                        onClick = {
                            val added = onAppendToQueue(selectedTracks)
                            Toast.makeText(
                                context,
                                queueAppendMessage(context, added, selectedTracks.size),
                                Toast.LENGTH_SHORT
                            ).show()
                            if (added >= 0) {
                                selectionMode = false
                                selectedIds = emptySet()
                            }
                        },
                        enabled = hasSelection
                    ) {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.folder_add_to_queue), maxLines = 1)
                    }
                    TextButton(
                        onClick = {
                            onPlayTrack(selectedTracks, 0)
                            selectionMode = false
                            selectedIds = emptySet()
                        },
                        enabled = hasSelection
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.folder_play_now), maxLines = 1)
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
                selectedIds = emptySet()
            },
            onDismiss = { showBatchPlaylistDialog = false }
        )
    }
}