package com.joyee.player.ui

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.TrendingFlat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.joyee.player.BuildConfig
import com.joyee.player.data.FavoriteFolder
import com.joyee.player.data.FolderSortOrder
import com.joyee.player.data.FontScaleOption
import com.joyee.player.data.JoyeeDatabaseHelper
import com.joyee.player.data.PlaylistMeta
import com.joyee.player.data.PlaylistRepository
import com.joyee.player.data.PreferencesStore
import com.joyee.player.debug.DebugLogger
import com.joyee.player.lyrics.LrcLyricProvider
import com.joyee.player.lyrics.LyricLine
import com.joyee.player.model.TrackItem
import com.joyee.player.player.PlayMode
import com.joyee.player.player.PlaybackStateHolder
import com.joyee.player.player.PlaybackUiState
import com.joyee.player.player.PlayerControllerManager
import com.joyee.player.player.SleepTimerManager
import com.joyee.player.storage.AudioFileScanner
import com.joyee.player.storage.FolderBrowseResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JoyeePlayerApp(
    hasStoragePermission: Boolean,
    onRequestStoragePermission: () -> Unit,
    controllerManager: PlayerControllerManager,
    repository: PlaylistRepository,
    preferences: PreferencesStore,
    onExitApp: () -> Unit
) {
    val playbackState by PlaybackStateHolder.state.collectAsState()
    val sleepTimerState by SleepTimerManager.state.collectAsState()
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })

    var currentDir by remember {
        val saved = preferences.lastDirPath?.let { File(it) }
        val initial = if (saved != null && saved.exists() && saved.isDirectory && saved.canRead()) {
            saved
        } else {
            AudioFileScanner.defaultRootDir()
        }
        mutableStateOf(initial)
    }
    var browseResult by remember {
        mutableStateOf(
            FolderBrowseResult(
                currentDir = currentDir,
                directories = emptyList(),
                cueFiles = emptyList(),
                audioTracks = emptyList()
            )
        )
    }
    var favoriteFolders by remember { mutableStateOf<List<FavoriteFolder>>(emptyList()) }
    var isCurrentDirFavorite by remember { mutableStateOf(false) }
    var sortOrder by remember { mutableStateOf(preferences.folderSortOrder) }
    var fontScaleOption by remember { mutableStateOf(preferences.fontScaleOption) }

    var showFavoritesDialog by remember { mutableStateOf(false) }
    var showDebugDialog by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showSearchDialog by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showHelpDialog by remember { mutableStateOf(false) }
    var showFontScaleDialog by remember { mutableStateOf(false) }
    var folderActionTrack by remember { mutableStateOf<TrackItem?>(null) }
    var activeCueFile by remember { mutableStateOf<File?>(null) }
    var propertyTrack by remember { mutableStateOf<TrackItem?>(null) }
    var dirProbeJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    fun reloadDirectory(target: File, order: FolderSortOrder = sortOrder) {
        currentDir = target
        preferences.lastDirPath = target.absolutePath
        dirProbeJob?.cancel()
        dirProbeJob = scope.launch {
            val raw = AudioFileScanner.listDirectory(target, order)
            val enrichedFromCache = withContext(Dispatchers.IO) {
                repository.enrichTracksFromCache(raw.audioTracks)
            }
            browseResult = raw.copy(audioTracks = enrichedFromCache)
            isCurrentDirFavorite = withContext(Dispatchers.IO) {
                repository.isFavoriteFolder(target.absolutePath)
            }
            DebugLogger.d(
                "Scanner",
                "Dir '${target.name}' (${order.name}): ${raw.directories.size} dirs, ${enrichedFromCache.size} tracks"
            )
            AudioFileScanner.probeTracksInBatches(
                tracks = enrichedFromCache,
                repository = repository,
                batchSize = 6
            ) { updatedMap ->
                if (currentDir.absolutePath == target.absolutePath) {
                    browseResult = browseResult.copy(
                        audioTracks = browseResult.audioTracks.map { item ->
                            updatedMap[item.filePath] ?: item
                        }
                    )
                }
            }
        }
    }

    fun reloadFavorites() {
        scope.launch {
            favoriteFolders = withContext(Dispatchers.IO) { repository.getFavoriteFolders() }
            isCurrentDirFavorite = withContext(Dispatchers.IO) {
                repository.isFavoriteFolder(currentDir.absolutePath)
            }
        }
    }

    LaunchedEffect(hasStoragePermission) {
        if (hasStoragePermission) {
            reloadDirectory(currentDir)
            reloadFavorites()
        }
    }

    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity, fontScaleOption) {
        Density(
            density = baseDensity.density,
            fontScale = baseDensity.fontScale * fontScaleOption.scale
        )
    }

    CompositionLocalProvider(LocalDensity provides scaledDensity) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column(
                        modifier = Modifier.clickable {
                            currentDir.parentFile?.let { parent ->
                                if (parent.canRead()) reloadDirectory(parent)
                            }
                        }
                    ) {
                        Text(
                            text = "JoyeePlayer",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = currentDir.absolutePath,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showSearchDialog = true }) {
                        Icon(Icons.Default.Search, contentDescription = "本地搜索")
                    }

                    IconButton(onClick = {
                        val playingFile = playbackState.currentTrack?.file
                        val parent = playingFile?.parentFile
                        if (parent != null && parent.exists()) {
                            reloadDirectory(parent)
                            scope.launch { pagerState.animateScrollToPage(0) }
                        }
                    }) {
                        Icon(Icons.Default.MyLocation, contentDescription = "定位当前播放曲目")
                    }

                    IconButton(onClick = { showSleepTimerDialog = true }) {
                        Icon(
                            imageVector = Icons.Default.Bedtime,
                            contentDescription = "睡眠定时",
                            tint = if (sleepTimerState.active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (BuildConfig.ENABLE_DEBUG_CONSOLE) {
                        IconButton(onClick = { showDebugDialog = true }) {
                            Icon(Icons.Default.BugReport, contentDescription = "打开 Debug 日志")
                        }
                    }

                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "更多")
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("刷新当前目录") },
                                onClick = {
                                    showOverflowMenu = false
                                    reloadDirectory(currentDir)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("返回默认音乐目录") },
                                onClick = {
                                    showOverflowMenu = false
                                    reloadDirectory(AudioFileScanner.defaultRootDir())
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("字体大小（${fontScaleOption.label}）") },
                                onClick = {
                                    showOverflowMenu = false
                                    showFontScaleDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("使用帮助") },
                                onClick = {
                                    showOverflowMenu = false
                                    showHelpDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("彻底退出播放器") },
                                onClick = {
                                    showOverflowMenu = false
                                    onExitApp()
                                }
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            PersistentPlayerBottomBar(
                state = playbackState,
                onSeekTo = { controllerManager.seekTo(it) },
                onSeekBy = { controllerManager.seekBy(it) },
                onCyclePlayMode = { controllerManager.cyclePlayMode() },
                onPrevious = { controllerManager.previous() },
                onTogglePlayPause = {
                    if (!controllerManager.togglePlayPause()) {
                        if (browseResult.audioTracks.isNotEmpty()) {
                            controllerManager.playTracks(browseResult.audioTracks, 0)
                        }
                    }
                },
                onNext = { controllerManager.next() },
                onOpenFavorites = {
                    reloadFavorites()
                    showFavoritesDialog = true
                },
                onOpenNowPlaying = {
                    scope.launch { pagerState.animateScrollToPage(2) }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val tabTitles = listOf("文件夹", "播放队列 (${playbackState.queue.size})", "正在播放")
            TabRow(selectedTabIndex = pagerState.currentPage) {
                tabTitles.forEachIndexed { index, title ->
                    Tab(
                        selected = pagerState.currentPage == index,
                        onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                        text = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f)
            ) { page ->
                when (page) {
                    0 -> FolderBrowserTab(
                        hasStoragePermission = hasStoragePermission,
                        onRequestStoragePermission = onRequestStoragePermission,
                        browseResult = browseResult,
                        sortOrder = sortOrder,
                        isFavorite = isCurrentDirFavorite,
                        currentPlayingPath = playbackState.currentTrack?.filePath,
                        onGoUp = {
                            currentDir.parentFile?.let { parent ->
                                if (parent.canRead()) reloadDirectory(parent)
                            }
                        },
                        onCycleSortOrder = {
                            val entries = FolderSortOrder.entries
                            val next = entries[(sortOrder.ordinal + 1) % entries.size]
                            sortOrder = next
                            preferences.folderSortOrder = next
                            reloadDirectory(currentDir, next)
                        },
                        onRefresh = { reloadDirectory(currentDir) },
                        onToggleFavorite = {
                            scope.launch {
                                val added = withContext(Dispatchers.IO) {
                                    repository.toggleFavoriteFolder(currentDir)
                                }
                                isCurrentDirFavorite = added
                                reloadFavorites()
                                DebugLogger.i("Favorites", "${if (added) "Added" else "Removed"}: ${currentDir.absolutePath}")
                            }
                        },
                        onOpenDir = { dir -> reloadDirectory(dir) },
                        onOpenCue = { cue -> activeCueFile = cue },
                        onPlayTrack = { tracks, index ->
                            controllerManager.playTracks(tracks, index)
                        },
                        onTrackLongClick = { track ->
                            folderActionTrack = track
                        }
                    )

                    1 -> PlaylistTab(
                        activeQueue = playbackState.queue,
                        currentQueueIndex = playbackState.currentIndex,
                        repository = repository,
                        onJumpQueueIndex = { controllerManager.jumpToQueueIndex(it) },
                        onRemoveQueueIndex = { controllerManager.removeFromQueue(it) },
                        onMoveQueueItem = { from, to -> controllerManager.moveQueueItem(from, to) },
                        onPlayTracks = { tracks, idx -> controllerManager.playTracks(tracks, idx) },
                        onAppendTracksToQueue = { tracks -> controllerManager.appendToQueue(tracks, deduplicate = true) },
                        onLocateSource = { track ->
                            val parent = track.file.parentFile
                            if (parent != null && parent.exists()) {
                                reloadDirectory(parent)
                                scope.launch { pagerState.animateScrollToPage(0) }
                            }
                        },
                        onShowProperties = { track -> propertyTrack = track }
                    )

                    2 -> NowPlayingTab(
                        state = playbackState,
                        onSeekTo = { controllerManager.seekTo(it) },
                        onShowProperties = { track -> propertyTrack = track }
                    )
                }
            }
        }
    }

    if (showFavoritesDialog) {
        FavoriteFoldersDialog(
            folders = favoriteFolders,
            onSelect = { folder ->
                showFavoritesDialog = false
                reloadDirectory(File(folder.path))
                scope.launch { pagerState.animateScrollToPage(0) }
            },
            onRemove = { folder ->
                scope.launch {
                    withContext(Dispatchers.IO) { repository.removeFavoriteFolder(folder.path) }
                    reloadFavorites()
                }
            },
            onDismiss = { showFavoritesDialog = false }
        )
    }

    if (BuildConfig.ENABLE_DEBUG_CONSOLE && showDebugDialog) {
        DebugConsoleDialog(onDismiss = { showDebugDialog = false })
    }

    activeCueFile?.let { cue ->
        CueSheetDialog(
            cueFile = cue,
            onPlayTracks = { tracks, idx -> controllerManager.playTracks(tracks, idx) },
            onDismiss = { activeCueFile = null }
        )
    }

    if (showSearchDialog) {
        SearchDialog(
            searchRootDir = currentDir,
            onPlayResults = { tracks, idx -> controllerManager.playTracks(tracks, idx) },
            onAppendResults = { tracks -> controllerManager.appendToQueue(tracks, deduplicate = true) },
            onDismiss = { showSearchDialog = false }
        )
    }

    if (showSleepTimerDialog) {
        SleepTimerDialog(
            onDismiss = { showSleepTimerDialog = false }
        )
    }

    if (showFontScaleDialog) {
        FontScaleDialog(
            current = fontScaleOption,
            onSelect = { selected ->
                fontScaleOption = selected
                preferences.fontScaleOption = selected
                showFontScaleDialog = false
            },
            onDismiss = { showFontScaleDialog = false }
        )
    }

    if (showHelpDialog) {
        HelpDialog(onDismiss = { showHelpDialog = false })
    }

    folderActionTrack?.let { tr ->
        FolderTrackActionDialog(
            track = tr,
            repository = repository,
            onAppendToQueue = {
                controllerManager.appendToQueue(listOf(tr), deduplicate = true)
            },
            onShowProperties = {
                folderActionTrack = null
                propertyTrack = tr
            },
            onDismiss = { folderActionTrack = null }
        )
    }

    propertyTrack?.let { tr ->
        TrackPropertiesDialog(
            track = tr,
            onDismiss = { propertyTrack = null }
        )
    }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderBrowserTab(
    hasStoragePermission: Boolean,
    onRequestStoragePermission: () -> Unit,
    browseResult: FolderBrowseResult,
    sortOrder: FolderSortOrder,
    isFavorite: Boolean,
    currentPlayingPath: String?,
    onGoUp: () -> Unit,
    onCycleSortOrder: () -> Unit,
    onRefresh: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenDir: (File) -> Unit,
    onOpenCue: (File) -> Unit,
    onPlayTrack: (List<TrackItem>, Int) -> Unit,
    onTrackLongClick: (TrackItem) -> Unit
) {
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

    Column(modifier = Modifier.fillMaxSize()) {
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
            IconButton(onClick = onRefresh) {
                Icon(Icons.Default.Refresh, contentDescription = "刷新")
            }
        }
        HorizontalDivider()

        if (browseResult.error != null) {
            Text(
                text = browseResult.error,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(16.dp)
            )
        } else if (browseResult.directories.isEmpty() && browseResult.cueFiles.isEmpty() && browseResult.audioTracks.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "当前目录没有子文件夹或支持的音频文件",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(browseResult.directories, key = { it.absolutePath }) { dir ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenDir(dir) }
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
                            .clickable { onOpenCue(cue) }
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.surface
                            )
                            .combinedClickable(
                                onClick = { onPlayTrack(browseResult.audioTracks, index) },
                                onLongClick = { onTrackLongClick(track) }
                            )
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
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
    }
}

@Composable
private fun NowPlayingTab(
    state: PlaybackUiState,
    onSeekTo: (Long) -> Unit,
    onShowProperties: (TrackItem) -> Unit
) {
    val track = state.currentTrack
    val lyricProvider = remember { LrcLyricProvider() }
    var artwork by remember(track?.filePath) { mutableStateOf<Bitmap?>(null) }
    var lyrics by remember(track?.id) { mutableStateOf<List<LyricLine>>(emptyList()) }

    LaunchedEffect(track?.id) {
        artwork = if (track != null) AudioFileScanner.loadArtwork(track) else null
        lyrics = if (track != null) lyricProvider.loadLyrics(track) else emptyList()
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
            val bmp = artwork
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "专辑封面（点击查看曲目属性）",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.Default.Album,
                        contentDescription = null,
                        modifier = Modifier.size(88.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                }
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
            if (kotlin.math.abs(delta) > 2f) {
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
        if (lyrics.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "暂无歌词",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center
                )
            }
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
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
                                androidx.compose.ui.graphics.Color.Transparent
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

@Composable
private fun PersistentPlayerBottomBar(
    state: PlaybackUiState,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onCyclePlayMode: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenNowPlaying: () -> Unit
) {
    val positionMs by PlaybackStateHolder.positionMs.collectAsState()

    var dragging by remember { mutableStateOf(false) }
    var dragPosMs by remember { mutableFloatStateOf(0f) }

    val durationMs = state.durationMs.coerceAtLeast(0L)
    val displayPosMs = if (dragging) dragPosMs.toLong() else positionMs
    val progress = if (durationMs > 0L) {
        (displayPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Surface(
        color = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 12.dp)
        ) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatTimeMs(displayPosMs),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clickable { onSeekBy(-5000L) }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
                SlimSeekBar(
                    progress = progress,
                    enabled = durationMs > 0L,
                    isDragging = dragging,
                    onScrub = { frac ->
                        dragging = true
                        dragPosMs = frac * durationMs.toFloat()
                    },
                    onScrubEnd = { frac ->
                        dragging = false
                        onSeekTo((frac * durationMs.toFloat()).toLong())
                    },
                    onScrubCancel = {
                        dragging = false
                    },
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                )
                Text(
                    text = formatTimeMs(durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clickable { onSeekBy(5000L) }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }

            state.currentTrack?.let { track ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpenNowPlaying() }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TrackThumbnail(
                        track = track,
                        isCurrent = true,
                        size = 38.dp
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.displayName,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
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
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onCyclePlayMode) {
                    val icon = when (state.playMode) {
                        PlayMode.NORMAL -> Icons.Default.TrendingFlat
                        PlayMode.LOOP_ALL -> Icons.Default.Repeat
                        PlayMode.REPEAT_ONE -> Icons.Default.RepeatOne
                        PlayMode.SHUFFLE -> Icons.Default.Shuffle
                    }
                    Icon(icon, contentDescription = state.playMode.label)
                }

                IconButton(onClick = onPrevious) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "上一曲", modifier = Modifier.size(28.dp))
                }

                FilledIconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier.size(46.dp)
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (state.isPlaying) "暂停" else "播放",
                        modifier = Modifier.size(26.dp)
                    )
                }

                IconButton(onClick = onNext) {
                    Icon(Icons.Default.SkipNext, contentDescription = "下一曲", modifier = Modifier.size(28.dp))
                }

                IconButton(onClick = onOpenFavorites) {
                    Icon(Icons.Default.Star, contentDescription = "收藏夹")
                }
            }
        }
    }
}

@Composable
private fun SlimSeekBar(
    progress: Float,
    enabled: Boolean,
    isDragging: Boolean,
    onScrub: (Float) -> Unit,
    onScrubEnd: (Float) -> Unit,
    onScrubCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
    val disabledColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnScrub by rememberUpdatedState(onScrub)
    val currentOnScrubEnd by rememberUpdatedState(onScrubEnd)
    val currentOnScrubCancel by rememberUpdatedState(onScrubCancel)
    var lastDragFrac by remember { mutableFloatStateOf(progress) }

    Canvas(
        modifier = modifier
            .height(22.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    if (!currentEnabled || size.width <= 0) return@detectTapGestures
                    val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    currentOnScrubEnd(frac)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        if (!currentEnabled || size.width <= 0) return@detectHorizontalDragGestures
                        val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        lastDragFrac = frac
                        currentOnScrub(frac)
                    },
                    onHorizontalDrag = { change, _ ->
                        if (!currentEnabled || size.width <= 0) return@detectHorizontalDragGestures
                        change.consume()
                        val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        lastDragFrac = frac
                        currentOnScrub(frac)
                    },
                    onDragEnd = {
                        if (!currentEnabled) return@detectHorizontalDragGestures
                        currentOnScrubEnd(lastDragFrac)
                    },
                    onDragCancel = {
                        if (!currentEnabled) return@detectHorizontalDragGestures
                        currentOnScrubCancel()
                    }
                )
            }
    ) {
        val centerY = size.height / 2f
        val trackStroke = 2.5.dp.toPx()
        val thumbRadius = if (isDragging) 6.dp.toPx() else 4.5.dp.toPx()
        val startX = thumbRadius
        val endX = (size.width - thumbRadius).coerceAtLeast(startX)
        val span = (endX - startX).coerceAtLeast(0f)
        val thumbX = startX + span * progress.coerceIn(0f, 1f)

        drawLine(
            color = if (enabled) inactiveColor else disabledColor,
            start = Offset(startX, centerY),
            end = Offset(endX, centerY),
            strokeWidth = trackStroke,
            cap = StrokeCap.Round
        )

        if (enabled && thumbX > startX) {
            drawLine(
                color = activeColor,
                start = Offset(startX, centerY),
                end = Offset(thumbX, centerY),
                strokeWidth = trackStroke,
                cap = StrokeCap.Round
            )
        }

        if (enabled) {
            if (isDragging) {
                drawCircle(
                    color = activeColor.copy(alpha = 0.22f),
                    radius = thumbRadius + 4.dp.toPx(),
                    center = Offset(thumbX, centerY)
                )
            }
            drawCircle(
                color = activeColor,
                radius = thumbRadius,
                center = Offset(thumbX, centerY)
            )
        }
    }
}

@Composable
private fun FavoriteFoldersDialog(
    folders: List<FavoriteFolder>,
    onSelect: (FavoriteFolder) -> Unit,
    onRemove: (FavoriteFolder) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("收藏的文件夹") },
        text = {
            if (folders.isEmpty()) {
                Text("暂无收藏目录。在文件夹页面点击右上角星标即可收藏。")
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(folders, key = { it.path }) { folder ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(folder) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(folder.displayName, fontWeight = FontWeight.Medium)
                                Text(
                                    folder.path,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onRemove(folder) }) {
                                Icon(Icons.Default.Delete, contentDescription = "移除收藏")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

@Composable
private fun FolderTrackActionDialog(
    track: TrackItem,
    repository: PlaylistRepository,
    onAppendToQueue: () -> Unit,
    onShowProperties: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var customPlaylists by remember { mutableStateOf<List<PlaylistMeta>>(emptyList()) }
    var creatingPlaylist by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    LaunchedEffect(track.filePath) {
        customPlaylists = withContext(Dispatchers.IO) {
            repository.getAllPlaylists()
                .filter { it.id != JoyeeDatabaseHelper.DEFAULT_QUEUE_PLAYLIST_ID }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = "添加到播放列表",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = track.displayName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
                        .clickable {
                            onAppendToQueue()
                            Toast.makeText(context, "已添加到当前播放队列", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "当前播放队列",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (customPlaylists.isNotEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                    ) {
                        items(customPlaylists, key = { it.id }) { pl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        scope.launch {
                                            val added = withContext(Dispatchers.IO) {
                                                repository.appendTracks(pl.id, listOf(track), deduplicate = true)
                                            }
                                            val msg = if (added > 0) {
                                                "已添加到「${pl.name}」"
                                            } else {
                                                "该曲目已在「${pl.name}」中"
                                            }
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                            onDismiss()
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlaylistAdd,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = pl.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${pl.trackCount} 首",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                if (creatingPlaylist) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newPlaylistName,
                            onValueChange = { newPlaylistName = it },
                            label = { Text("新歌单名称") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                val name = newPlaylistName.trim()
                                if (name.isEmpty()) return@TextButton
                                scope.launch {
                                    val newId = withContext(Dispatchers.IO) {
                                        val id = repository.createPlaylist(name)
                                        if (id > 0L) {
                                            repository.appendTracks(id, listOf(track), deduplicate = true)
                                        }
                                        id
                                    }
                                    val msg = if (newId > 0L) {
                                        "已新建歌单「$name」并加入曲目"
                                    } else {
                                        "创建失败，歌单名可能已存在"
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    if (newId > 0L) onDismiss()
                                }
                            }
                        ) {
                            Text("创建")
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { creatingPlaylist = true }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "新建歌单并加入",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onShowProperties) { Text("查看属性") }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun FontScaleDialog(
    current: FontScaleOption,
    onSelect: (FontScaleOption) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("字体大小") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FontScaleOption.entries.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelect(option) }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = option == current,
                            onClick = { onSelect(option) }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${option.label}（${option.scale}x）",
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

@Composable
private fun HelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("使用帮助", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "JoyeePlayer v${BuildConfig.VERSION_NAME} · 纯离线无损播放器",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HelpSection(
                    title = "核心特点",
                    body = "纯本地播放、绝不申请联网权限；支持 APE / FLAC / WAV / AIFF / ALAC / WV / TTA / DSD / MP3 / M4A / OGG 等格式，并支持蓝牙线控与锁屏封面。"
                )
                HelpSection(
                    title = "三大界面（左右滑动或点顶部标签切换）",
                    body = "• 文件夹：直接按目录找歌；点击顶部路径可返回上级，长按歌曲可添加到播放队列或自定义歌单，点星标收藏常用目录，点排序按钮切换排序；点 .cue 文件可展开分轨播放并切换编码。\n" +
                        "• 播放列表：管理当前播放队列和自定义歌单；支持「全部 / 按歌手 / 按专辑」切换，点击曲目右侧 ⋮ 可调整顺序、加入歌单、转到源文件夹或查看属性。\n" +
                        "• 正在播放：上方显示专辑封面（点击封面可查看采样率、位深、码率等属性），下方自动滚动外挂 .lrc 或音频内嵌歌词，点击带时间轴的歌词行可直接跳转。"
                )
                HelpSection(
                    title = "顶部与底部快捷操作",
                    body = "• 底部播放栏：支持进度拖动、-5s / +5s 微调、循环/随机模式切换，以及右侧快捷打开收藏文件夹。\n" +
                        "• 顶部工具栏：支持当前目录递归搜索与睡眠定时（支持立即倒计时和锁屏后倒计时）。\n" +
                        "• 彻底退出：在 ⋮ 菜单中点击「彻底退出播放器」可停止后台服务并清除通知栏。"
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("知道了") }
        }
    )
}

@Composable
private fun HelpSection(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

private fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", min, sec)
}
