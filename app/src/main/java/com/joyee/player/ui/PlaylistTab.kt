package com.joyee.player.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.joyee.player.data.JoyeeDatabaseHelper
import com.joyee.player.data.PlaylistMeta
import com.joyee.player.data.PlaylistRepository
import com.joyee.player.model.TrackItem
import com.joyee.player.storage.AudioFileScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class PlaylistGroupMode(val label: String) {
    FLAT("全部"),
    BY_ARTIST("按歌手"),
    BY_ALBUM("按专辑")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlaylistTab(
    activeQueue: List<TrackItem>,
    currentQueueIndex: Int,
    locateRequestNonce: Int,
    lastHandledLocateNonce: Int,
    onLocateHandled: (Int) -> Unit,
    onSelectionModeChange: (Boolean) -> Unit,
    repository: PlaylistRepository,
    onJumpQueueIndex: (Int) -> Unit,
    onRemoveQueueIndex: (Int) -> Unit,
    onRemoveQueueIndices: (Set<Int>) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onPlayTracks: (List<TrackItem>, Int) -> Unit,
    onAppendTracksToQueue: (List<TrackItem>) -> Int,
    onLocateSource: (TrackItem) -> Unit,
    onShowProperties: (TrackItem) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val flatListState = rememberLazyListState()
    var playlists by remember { mutableStateOf<List<PlaylistMeta>>(emptyList()) }
    var selectedPlaylistId by remember { mutableLongStateOf(JoyeeDatabaseHelper.DEFAULT_QUEUE_PLAYLIST_ID) }
    var customTracks by remember { mutableStateOf<List<TrackItem>>(emptyList()) }
    var groupMode by remember { mutableStateOf(PlaylistGroupMode.FLAT) }
    var expandedGroups by remember { mutableStateOf<Set<String>>(emptySet()) }

    var selectionMode by remember { mutableStateOf(false) }
    var selectedIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var showBatchPlaylistDialog by remember { mutableStateOf(false) }
    var showBatchRemoveConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(selectedPlaylistId) {
        selectionMode = false
        selectedIndices = emptySet()
    }

    DisposableEffect(selectionMode) {
        onSelectionModeChange(selectionMode)
        onDispose { onSelectionModeChange(false) }
    }

    BackHandler(enabled = selectionMode) {
        selectionMode = false
        selectedIndices = emptySet()
    }

    LaunchedEffect(locateRequestNonce) {
        if (locateRequestNonce <= lastHandledLocateNonce) return@LaunchedEffect
        onLocateHandled(locateRequestNonce)
        selectedPlaylistId = JoyeeDatabaseHelper.DEFAULT_QUEUE_PLAYLIST_ID
        groupMode = PlaylistGroupMode.FLAT
        if (currentQueueIndex in activeQueue.indices) {
            val layoutInfo = flatListState.layoutInfo
            val viewportHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
            val itemHeight = layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 140
            val centerOffset = -((viewportHeight - itemHeight) / 2).coerceAtLeast(0)
            flatListState.animateScrollToItem(currentQueueIndex, scrollOffset = centerOffset)
        }
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<PlaylistMeta?>(null) }
    var addToPlaylistTrack by remember { mutableStateOf<TrackItem?>(null) }

    fun refreshPlaylists() {
        scope.launch {
            val all = withContext(Dispatchers.IO) { repository.getAllPlaylists() }
            playlists = all
            if (all.none { it.id == selectedPlaylistId }) {
                selectedPlaylistId = JoyeeDatabaseHelper.DEFAULT_QUEUE_PLAYLIST_ID
            }
            if (selectedPlaylistId != JoyeeDatabaseHelper.DEFAULT_QUEUE_PLAYLIST_ID) {
                customTracks = withContext(Dispatchers.IO) {
                    repository.enrichTracksFromCache(repository.getTracks(selectedPlaylistId))
                }
            }
        }
    }

    LaunchedEffect(Unit) { refreshPlaylists() }
    LaunchedEffect(selectedPlaylistId) {
        val targetPlaylistId = selectedPlaylistId
        if (targetPlaylistId != JoyeeDatabaseHelper.DEFAULT_QUEUE_PLAYLIST_ID) {
            val loaded = withContext(Dispatchers.IO) {
                repository.enrichTracksFromCache(repository.getTracks(targetPlaylistId))
            }
            if (selectedPlaylistId != targetPlaylistId) return@LaunchedEffect
            customTracks = loaded
            AudioFileScanner.probeTracksInBatches(
                tracks = loaded,
                repository = repository,
                batchSize = 8,
                updatePlaylists = true
            ) { updatedMap ->
                if (selectedPlaylistId != targetPlaylistId) return@probeTracksInBatches
                customTracks = customTracks.map { item ->
                    val src = updatedMap[item.filePath] ?: return@map item
                    if (item.isCueTrack) {
                        item.copy(
                            codecName = src.codecName.ifBlank { item.codecName },
                            sampleRate = if (src.sampleRate > 0) src.sampleRate else item.sampleRate,
                            channels = if (src.channels > 0) src.channels else item.channels,
                            bitsPerSample = if (src.bitsPerSample > 0) src.bitsPerSample else item.bitsPerSample,
                            bitRate = if (src.bitRate > 0L) src.bitRate else item.bitRate,
                            metadataLoaded = true
                        )
                    } else {
                        src.copy(id = item.id)
                    }
                }
            }
        }
    }

    val isDefaultQueue = selectedPlaylistId == JoyeeDatabaseHelper.DEFAULT_QUEUE_PLAYLIST_ID
    val displayTracks = if (isDefaultQueue) activeQueue else customTracks
    val selectedMeta = playlists.firstOrNull { it.id == selectedPlaylistId }

    // Selection is index-based, so it is only valid while the track order stays the same.
    val displayTrackIds = remember(displayTracks) { displayTracks.map { it.id } }
    LaunchedEffect(displayTrackIds) {
        selectedIndices = emptySet()
        showBatchPlaylistDialog = false
        showBatchRemoveConfirm = false
        if (displayTrackIds.isEmpty()) selectionMode = false
    }

    fun removeSelected(indices: Set<Int>) {
        val count = indices.size
        selectionMode = false
        selectedIndices = emptySet()
        if (isDefaultQueue) {
            onRemoveQueueIndices(indices)
            Toast.makeText(context, "已从播放队列移除 $count 首", Toast.LENGTH_SHORT).show()
        } else {
            val playlistId = selectedPlaylistId
            scope.launch {
                val remaining = withContext(Dispatchers.IO) {
                    repository.removeTracksAt(playlistId, indices)
                }
                if (selectedPlaylistId == playlistId) customTracks = remaining
                refreshPlaylists()
                Toast.makeText(context, "已从歌单移除 $count 首", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Playlist switcher bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            playlists.forEach { pl ->
                val count = if (pl.id == JoyeeDatabaseHelper.DEFAULT_QUEUE_PLAYLIST_ID) activeQueue.size else pl.trackCount
                FilterChip(
                    selected = pl.id == selectedPlaylistId,
                    onClick = { selectedPlaylistId = pl.id },
                    label = { Text("${pl.name} ($count)") }
                )
            }
            FilterChip(
                selected = false,
                onClick = { showCreateDialog = true },
                label = { Text("新建") },
                leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
        }

        // Multi-select bar, followed by the always-visible grouping & playlist action bar
        val validSelectedIndices = selectedIndices.filter { it in displayTracks.indices }.toSet()
        val selectedTracks = remember(displayTracks, validSelectedIndices) {
            displayTracks.filterIndexed { idx, _ -> idx in validSelectedIndices }
        }
        val allSelected = displayTracks.isNotEmpty() && validSelectedIndices.size == displayTracks.size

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
                        selectedIndices = emptySet()
                    }
                ) {
                    Icon(Icons.Default.Close, contentDescription = "退出多选")
                }
                Text(
                    text = "已选 ${validSelectedIndices.size} / ${displayTracks.size} 首",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = {
                        selectedIndices = if (allSelected) {
                            emptySet()
                        } else {
                            displayTracks.indices.toSet()
                        }
                    }
                ) {
                    Text(if (allSelected) "取消全选" else "全选")
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PlaylistGroupMode.entries.forEach { mode ->
                    FilterChip(
                        selected = groupMode == mode,
                        onClick = { groupMode = mode },
                        label = { Text(mode.label) }
                    )
                }
            }
            if (!selectionMode && isDefaultQueue && displayTracks.isNotEmpty()) {
                IconButton(
                    onClick = {
                        selectionMode = true
                        selectedIndices = emptySet()
                    }
                ) {
                    Icon(Icons.Default.Checklist, contentDescription = "多选曲目")
                }
            }
            if (!selectionMode && !isDefaultQueue && selectedMeta != null) {
                if (displayTracks.isNotEmpty()) {
                    IconButton(onClick = { onPlayTracks(displayTracks, 0) }) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "播放此列表")
                    }
                }
                var plMenu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { plMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "列表管理")
                    }
                    DropdownMenu(expanded = plMenu, onDismissRequest = { plMenu = false }) {
                        if (displayTracks.isNotEmpty()) {
                            DropdownMenuItem(
                                text = { Text("多选曲目") },
                                onClick = {
                                    plMenu = false
                                    selectionMode = true
                                    selectedIndices = emptySet()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("追加到当前播放队列") },
                                onClick = {
                                    plMenu = false
                                    onAppendTracksToQueue(displayTracks)
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("重命名列表") },
                            onClick = {
                                plMenu = false
                                renameTarget = selectedMeta
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("删除此列表") },
                            onClick = {
                                plMenu = false
                                scope.launch {
                                    withContext(Dispatchers.IO) { repository.deletePlaylist(selectedMeta.id) }
                                    selectedPlaylistId = JoyeeDatabaseHelper.DEFAULT_QUEUE_PLAYLIST_ID
                                    refreshPlaylists()
                                }
                            }
                        )
                    }
                }
            }
        }
        HorizontalDivider()

        if (displayTracks.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (isDefaultQueue) "播放队列为空，请在文件夹中点选歌曲" else "该播放列表暂无曲目",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else if (groupMode == PlaylistGroupMode.FLAT) {
            LazyColumn(
                state = flatListState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                itemsIndexed(displayTracks, key = { idx, item -> "${selectedPlaylistId}_${idx}_${item.id}" }) { index, track ->
                    val isCurrent = isDefaultQueue && index == currentQueueIndex
                    val isSelected = selectionMode && index in validSelectedIndices
                    val toggleSelection = {
                        selectedIndices = if (index in validSelectedIndices) {
                            validSelectedIndices - index
                        } else {
                            validSelectedIndices + index
                        }
                    }
                    TrackListItemRow(
                        index = index,
                        total = displayTracks.size,
                        track = track,
                        isCurrent = isCurrent,
                        selectionMode = selectionMode,
                        isSelected = isSelected,
                        onClick = {
                            if (selectionMode) {
                                toggleSelection()
                            } else if (isDefaultQueue) {
                                onJumpQueueIndex(index)
                            } else {
                                onPlayTracks(displayTracks, index)
                            }
                        },
                        onLongClick = {
                            if (!selectionMode) {
                                selectionMode = true
                                selectedIndices = setOf(index)
                            } else {
                                toggleSelection()
                            }
                        },
                        onMoveUp = {
                            if (index > 0) {
                                if (isDefaultQueue) onMoveQueueItem(index, index - 1)
                                else scope.launch {
                                    customTracks = withContext(Dispatchers.IO) {
                                        repository.moveTrack(selectedPlaylistId, index, index - 1)
                                    }
                                }
                            }
                        },
                        onMoveDown = {
                            if (index < displayTracks.lastIndex) {
                                if (isDefaultQueue) onMoveQueueItem(index, index + 1)
                                else scope.launch {
                                    customTracks = withContext(Dispatchers.IO) {
                                        repository.moveTrack(selectedPlaylistId, index, index + 1)
                                    }
                                }
                            }
                        },
                        onAddToPlaylist = { addToPlaylistTrack = track },
                        onLocateSource = { onLocateSource(track) },
                        onShowProperties = { onShowProperties(track) },
                        onRemove = {
                            if (isDefaultQueue) onRemoveQueueIndex(index)
                            else scope.launch {
                                customTracks = withContext(Dispatchers.IO) {
                                    repository.removeTrackAt(selectedPlaylistId, index)
                                }
                                refreshPlaylists()
                            }
                        }
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                }
            }
        } else {
            val grouped = remember(displayTracks, groupMode) {
                val map = linkedMapOf<String, MutableList<IndexedValue<TrackItem>>>()
                for (entry in displayTracks.withIndex()) {
                    val tr = entry.value
                    val key = when (groupMode) {
                        PlaylistGroupMode.BY_ARTIST -> tr.artist.ifBlank { "未知歌手" }
                        PlaylistGroupMode.BY_ALBUM -> tr.album.ifBlank { "未知专辑" }
                        PlaylistGroupMode.FLAT -> ""
                    }
                    map.getOrPut(key) { mutableListOf() }.add(entry)
                }
                map.entries.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.key })
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                grouped.forEach { (groupName, groupTracks) ->
                    val isExpanded = groupName in expandedGroups
                    val selectedInGroup = if (selectionMode) {
                        groupTracks.count { it.index in validSelectedIndices }
                    } else {
                        0
                    }
                    item(key = "hdr_${groupMode.name}_$groupName") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                .clickable {
                                    expandedGroups = if (isExpanded) expandedGroups - groupName else expandedGroups + groupName
                                }
                                .padding(
                                    start = if (selectionMode) 4.dp else 16.dp,
                                    end = 16.dp,
                                    top = if (selectionMode) 0.dp else 10.dp,
                                    bottom = if (selectionMode) 0.dp else 10.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (selectionMode) {
                                TriStateCheckbox(
                                    state = when (selectedInGroup) {
                                        0 -> ToggleableState.Off
                                        groupTracks.size -> ToggleableState.On
                                        else -> ToggleableState.Indeterminate
                                    },
                                    onClick = {
                                        val groupIndices = groupTracks.map { it.index }.toSet()
                                        selectedIndices = if (selectedInGroup == groupTracks.size) {
                                            validSelectedIndices - groupIndices
                                        } else {
                                            validSelectedIndices + groupIndices
                                        }
                                    }
                                )
                            }
                            Icon(
                                imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null
                            )
                            Spacer(Modifier.width(8.dp))
                            Row(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = groupName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f, fill = false),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (selectedInGroup > 0) {
                                        " ($selectedInGroup/${groupTracks.size})"
                                    } else {
                                        " (${groupTracks.size})"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                            if (!selectionMode) {
                                IconButton(
                                    onClick = { onPlayTracks(groupTracks.map { it.value }, 0) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = "播放该分组")
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp)
                    }
                    if (isExpanded) {
                        itemsIndexed(groupTracks, key = { idx, t -> "grp_${groupName}_${idx}_${t.value.id}" }) { idx, entry ->
                            val track = entry.value
                            val isSelected = selectionMode && entry.index in validSelectedIndices
                            val toggleSelection = {
                                selectedIndices = if (entry.index in validSelectedIndices) {
                                    validSelectedIndices - entry.index
                                } else {
                                    validSelectedIndices + entry.index
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                                        else MaterialTheme.colorScheme.surface
                                    )
                                    .combinedClickable(
                                        onClick = {
                                            if (selectionMode) {
                                                toggleSelection()
                                            } else {
                                                onPlayTracks(groupTracks.map { it.value }, idx)
                                            }
                                        },
                                        onLongClick = {
                                            if (selectionMode) {
                                                toggleSelection()
                                            } else {
                                                selectionMode = true
                                                selectedIndices = setOf(entry.index)
                                            }
                                        }
                                    )
                                    .padding(
                                        start = if (selectionMode) 12.dp else 24.dp,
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
                                TrackThumbnail(track = track, isCurrent = false, size = 38.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = track.title.ifBlank { track.displayName },
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = track.formatCompactSubtitle(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            HorizontalDivider(thickness = 0.5.dp)
                        }
                    }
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
                    if (!isDefaultQueue) {
                        TextButton(
                            onClick = {
                                val added = onAppendTracksToQueue(selectedTracks)
                                Toast.makeText(
                                    context,
                                    queueAppendMessage(added, selectedTracks.size),
                                    Toast.LENGTH_SHORT
                                ).show()
                                if (added >= 0) {
                                    selectionMode = false
                                    selectedIndices = emptySet()
                                }
                            },
                            enabled = hasSelection
                        ) {
                            Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("加入队列")
                        }
                    }
                    TextButton(
                        onClick = {
                            if (validSelectedIndices.size > 1) {
                                showBatchRemoveConfirm = true
                            } else {
                                removeSelected(validSelectedIndices)
                            }
                        },
                        enabled = hasSelection
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("批量移除")
                    }
                }
            }
        }
    }

    if (showBatchPlaylistDialog) {
        val batchTracks = displayTracks.filterIndexed { idx, _ -> idx in selectedIndices }
        if (batchTracks.isNotEmpty()) {
            BatchAddToPlaylistDialog(
                tracks = batchTracks,
                repository = repository,
                excludePlaylistId = if (isDefaultQueue) null else selectedPlaylistId,
                showQueueOption = false,
                onCompleted = {
                    showBatchPlaylistDialog = false
                    selectionMode = false
                    selectedIndices = emptySet()
                    refreshPlaylists()
                },
                onDismiss = { showBatchPlaylistDialog = false }
            )
        }
    }

    if (showBatchRemoveConfirm) {
        val removeIndices = selectedIndices.filter { it in displayTracks.indices }.toSet()
        val listName = if (isDefaultQueue) "播放队列" else "歌单「${selectedMeta?.name.orEmpty()}」"
        AlertDialog(
            onDismissRequest = { showBatchRemoveConfirm = false },
            title = { Text("移除 ${removeIndices.size} 首曲目？") },
            text = { Text("将从${listName}中移除所选曲目，不会删除音频文件。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBatchRemoveConfirm = false
                        removeSelected(removeIndices)
                    },
                    enabled = removeIndices.isNotEmpty()
                ) { Text("移除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showBatchRemoveConfirm = false }) { Text("取消") }
            }
        )
    }

    if (showCreateDialog) {
        PlaylistNameDialog(
            title = "新建播放列表",
            initialName = "",
            onConfirm = { name ->
                showCreateDialog = false
                scope.launch {
                    val newId = withContext(Dispatchers.IO) { repository.createPlaylist(name) }
                    if (newId > 0) selectedPlaylistId = newId
                    refreshPlaylists()
                }
            },
            onDismiss = { showCreateDialog = false }
        )
    }

    renameTarget?.let { meta ->
        PlaylistNameDialog(
            title = "重命名播放列表",
            initialName = meta.name,
            onConfirm = { newName ->
                renameTarget = null
                scope.launch {
                    withContext(Dispatchers.IO) { repository.renamePlaylist(meta.id, newName) }
                    refreshPlaylists()
                }
            },
            onDismiss = { renameTarget = null }
        )
    }

    addToPlaylistTrack?.let { tr ->
        val customPlaylists = playlists.filter { it.id != JoyeeDatabaseHelper.DEFAULT_QUEUE_PLAYLIST_ID }
        AlertDialog(
            onDismissRequest = { addToPlaylistTrack = null },
            title = { Text("添加到播放列表") },
            text = {
                if (customPlaylists.isEmpty()) {
                    Text("还没有自定义播放列表，请先点击顶部「+ 新建」。")
                } else {
                    Column {
                        customPlaylists.forEach { pl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        addToPlaylistTrack = null
                                        scope.launch {
                                            withContext(Dispatchers.IO) {
                                                repository.appendTracks(pl.id, listOf(tr), deduplicate = true)
                                            }
                                            refreshPlaylists()
                                        }
                                    }
                                    .padding(vertical = 10.dp)
                            ) {
                                Text("${pl.name} (${pl.trackCount})", style = MaterialTheme.typography.bodyMedium)
                            }
                            HorizontalDivider(thickness = 0.5.dp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { addToPlaylistTrack = null }) { Text("关闭") }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackListItemRow(
    index: Int,
    total: Int,
    track: TrackItem,
    isCurrent: Boolean,
    selectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onLocateSource: () -> Unit,
    onShowProperties: () -> Unit,
    onRemove: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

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
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(
                start = if (selectionMode) 4.dp else 16.dp,
                end = if (selectionMode) 16.dp else 4.dp,
                top = 8.dp,
                bottom = 8.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selectionMode) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onClick() }
            )
        } else {
            Text(
                text = "${index + 1}",
                style = MaterialTheme.typography.labelMedium,
                color = if (isCurrent) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(26.dp)
            )
        }
        TrackThumbnail(track = track, isCurrent = isCurrent, size = 42.dp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title.ifBlank { track.displayName },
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
        if (!selectionMode) {
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "更多操作")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    if (index > 0) {
                        DropdownMenuItem(
                            text = { Text("上移") },
                            leadingIcon = { Icon(Icons.Default.ArrowUpward, contentDescription = null) },
                            onClick = { menuExpanded = false; onMoveUp() }
                        )
                    }
                    if (index < total - 1) {
                        DropdownMenuItem(
                            text = { Text("下移") },
                            leadingIcon = { Icon(Icons.Default.ArrowDownward, contentDescription = null) },
                            onClick = { menuExpanded = false; onMoveDown() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("添加到播放列表") },
                        onClick = { menuExpanded = false; onAddToPlaylist() }
                    )
                    DropdownMenuItem(
                        text = { Text("转到源文件夹") },
                        onClick = { menuExpanded = false; onLocateSource() }
                    )
                    DropdownMenuItem(
                        text = { Text("查看属性") },
                        onClick = { menuExpanded = false; onShowProperties() }
                    )
                    DropdownMenuItem(
                        text = { Text("移除") },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                        onClick = { menuExpanded = false; onRemove() }
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistNameDialog(
    title: String,
    initialName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text("列表名称") }
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (text.isNotBlank()) onConfirm(text.trim()) },
                enabled = text.isNotBlank()
            ) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
