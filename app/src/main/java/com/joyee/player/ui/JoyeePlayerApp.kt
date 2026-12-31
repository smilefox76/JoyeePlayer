package com.joyee.player.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.joyee.player.BuildConfig
import com.joyee.player.R
import com.joyee.player.data.AppLanguage
import com.joyee.player.data.FavoriteFolder
import com.joyee.player.data.FolderSortOrder
import com.joyee.player.data.PlaylistRepository
import com.joyee.player.data.PreferencesStore
import com.joyee.player.debug.DebugLogger
import com.joyee.player.model.TrackItem
import com.joyee.player.player.PlaybackStateHolder
import com.joyee.player.player.PlayerControllerManager
import com.joyee.player.player.SleepTimerManager
import com.joyee.player.storage.AudioFileScanner
import com.joyee.player.storage.FolderBrowseResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JoyeePlayerApp(
    hasStoragePermission: Boolean,
    onRequestStoragePermission: () -> Unit,
    controllerManager: PlayerControllerManager,
    repository: PlaylistRepository,
    preferences: PreferencesStore,
    onLanguageChanged: (AppLanguage) -> Unit,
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
    var appLanguage by remember { mutableStateOf(preferences.appLanguage) }
    var recursiveFolderMode by remember { mutableStateOf(false) }

    var showFavoritesDialog by remember { mutableStateOf(false) }
    var showDebugDialog by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var folderLocateNonce by remember { mutableIntStateOf(0) }
    var queueLocateNonce by remember { mutableIntStateOf(0) }
    // Kept here because pager pages are disposed off-screen and would replay old locate requests.
    var folderLocateHandled by remember { mutableIntStateOf(0) }
    var queueLocateHandled by remember { mutableIntStateOf(0) }
    var folderSelecting by remember { mutableStateOf(false) }
    var queueSelecting by remember { mutableStateOf(false) }
    var showSearchDialog by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showHelpDialog by remember { mutableStateOf(false) }
    var showFontScaleDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var activeCueFile by remember { mutableStateOf<File?>(null) }
    var propertyTrack by remember { mutableStateOf<TrackItem?>(null) }
    var dirProbeJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    fun reloadDirectory(
        target: File,
        order: FolderSortOrder = sortOrder,
        recursive: Boolean = recursiveFolderMode
    ) {
        currentDir = target
        recursiveFolderMode = recursive
        preferences.lastDirPath = target.absolutePath
        dirProbeJob?.cancel()
        if (recursive) {
            val keepOldTracks = browseResult.currentDir.absolutePath == target.absolutePath && browseResult.isRecursive
            browseResult = browseResult.copy(
                currentDir = target,
                directories = emptyList(),
                cueFiles = emptyList(),
                audioTracks = if (keepOldTracks) browseResult.audioTracks else emptyList(),
                isRecursive = true,
                isScanning = true,
                error = null
            )
        } else if (browseResult.isRecursive || browseResult.isScanning) {
            browseResult = browseResult.copy(
                currentDir = target,
                audioTracks = emptyList(),
                isRecursive = false,
                isScanning = false,
                recursiveCapped = false,
                skippedSmallFiles = 0,
                error = null
            )
        }
        dirProbeJob = scope.launch {
            val raw = if (recursive) {
                AudioFileScanner.listRecursive(target, order)
            } else {
                AudioFileScanner.listDirectory(target, order)
            }
            val enrichedFromCache = withContext(Dispatchers.IO) {
                repository.enrichTracksFromCache(raw.audioTracks)
            }
            if (currentDir.absolutePath != target.absolutePath || recursiveFolderMode != recursive) {
                return@launch
            }
            browseResult = raw.copy(audioTracks = enrichedFromCache, isScanning = false)
            isCurrentDirFavorite = withContext(Dispatchers.IO) {
                repository.isFavoriteFolder(target.absolutePath)
            }
            DebugLogger.d(
                "Scanner",
                "Dir '${target.name}' (${order.name}, recursive=$recursive): ${raw.directories.size} dirs, ${enrichedFromCache.size} tracks"
            )
            val probeCandidates = if (recursive) {
                enrichedFromCache
                    .filter { !it.metadataLoaded }
                    .take(AudioFileScanner.MAX_EAGER_PROBE)
            } else {
                enrichedFromCache
            }
            AudioFileScanner.probeTracksInBatches(
                tracks = probeCandidates,
                repository = repository,
                batchSize = if (recursive) 10 else 6
            ) { updatedMap ->
                if (currentDir.absolutePath == target.absolutePath && recursiveFolderMode == recursive) {
                    browseResult = browseResult.copy(
                        audioTracks = browseResult.audioTracks.map { item ->
                            val probed = updatedMap[item.filePath] ?: return@map item
                            item.mergeProbedMetadata(probed)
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
                                if (parent.canRead()) reloadDirectory(parent, recursive = false)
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
                        Icon(Icons.Default.Search, contentDescription = stringResource(R.string.search_local))
                    }

                    if (sleepTimerState.active) {
                        val badgeText = when {
                            sleepTimerState.waitingForScreenOff -> stringResource(R.string.sleep_timer_screen_off)
                            sleepTimerState.remainingSeconds >= 60L ->
                                "${(sleepTimerState.remainingSeconds + 59L) / 60L}m"
                            else -> "${sleepTimerState.remainingSeconds.coerceAtLeast(1L)}s"
                        }
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .clickable { showSleepTimerDialog = true }
                                .padding(horizontal = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Bedtime,
                                        contentDescription = stringResource(R.string.sleep_timer_active),
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = badgeText,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    } else {
                        IconButton(onClick = { showSleepTimerDialog = true }) {
                            Icon(
                                imageVector = Icons.Default.Bedtime,
                                contentDescription = stringResource(R.string.sleep_timer),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (BuildConfig.ENABLE_DEBUG_CONSOLE) {
                        IconButton(onClick = { showDebugDialog = true }) {
                            Icon(Icons.Default.BugReport, contentDescription = stringResource(R.string.debug_open))
                        }
                    }

                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.more))
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            val currentTrack = playbackState.currentTrack
                            val canLocateInCurrentTab = when (pagerState.currentPage) {
                                0 -> currentTrack?.file?.parentFile?.exists() == true
                                1 -> currentTrack != null &&
                                    playbackState.currentIndex in playbackState.queue.indices
                                else -> false
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.go_to_current_track)) },
                                enabled = canLocateInCurrentTab,
                                onClick = {
                                    showOverflowMenu = false
                                    when (pagerState.currentPage) {
                                        0 -> {
                                            val inCurrentList = currentTrack != null && browseResult.audioTracks.any { t ->
                                                t.isSamePlaybackTarget(currentTrack) ||
                                                    (!browseResult.isRecursive && !t.isCueTrack && t.filePath == currentTrack.filePath)
                                            }
                                            if (inCurrentList) {
                                                folderLocateNonce++
                                            } else {
                                                val parent = currentTrack?.file?.parentFile
                                                if (parent != null && parent.exists()) {
                                                    reloadDirectory(parent, recursive = false)
                                                    folderLocateNonce++
                                                }
                                            }
                                        }
                                        1 -> queueLocateNonce++
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.refresh_current_directory)) },
                                onClick = {
                                    showOverflowMenu = false
                                    reloadDirectory(currentDir)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.font_size, stringResource(fontScaleOption.labelRes))) },
                                onClick = {
                                    showOverflowMenu = false
                                    showFontScaleDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.help)) },
                                onClick = {
                                    showOverflowMenu = false
                                    showHelpDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.language)) },
                                onClick = {
                                    showOverflowMenu = false
                                    showLanguageDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.exit_app)) },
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
            val tabTitles = listOf(
                stringResource(R.string.tab_folders),
                stringResource(R.string.tab_play_queue, playbackState.queue.size),
                stringResource(R.string.tab_now_playing)
            )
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
                userScrollEnabled = !folderSelecting && !queueSelecting,
                modifier = Modifier.weight(1f)
            ) { page ->
                when (page) {
                    0 -> FolderBrowserTab(
                        hasStoragePermission = hasStoragePermission,
                        onRequestStoragePermission = onRequestStoragePermission,
                        browseResult = browseResult,
                        sortOrder = sortOrder,
                        isFavorite = isCurrentDirFavorite,
                        currentTrack = playbackState.currentTrack,
                        repository = repository,
                        locateRequestNonce = folderLocateNonce,
                        lastHandledLocateNonce = folderLocateHandled,
                        onLocateHandled = { folderLocateHandled = it },
                        onSelectionModeChange = { folderSelecting = it },
                        onGoUp = {
                            currentDir.parentFile?.let { parent ->
                                if (parent.canRead()) reloadDirectory(parent, recursive = false)
                            }
                        },
                        onToggleRecursive = {
                            reloadDirectory(currentDir, sortOrder, recursive = !recursiveFolderMode)
                        },
                        onCycleSortOrder = {
                            val entries = FolderSortOrder.entries
                            val next = entries[(sortOrder.ordinal + 1) % entries.size]
                            sortOrder = next
                            preferences.folderSortOrder = next
                            reloadDirectory(currentDir, next, recursive = recursiveFolderMode)
                        },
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
                        onOpenDir = { dir -> reloadDirectory(dir, recursive = false) },
                        onOpenCue = { cue -> activeCueFile = cue },
                        onPlayTrack = { tracks, index ->
                            controllerManager.playTracks(tracks, index)
                        },
                        onAppendToQueue = { tracks ->
                            controllerManager.appendToQueue(tracks, deduplicate = true)
                        },
                        onShowProperties = { track -> propertyTrack = track }
                    )

                    1 -> PlaylistTab(
                        activeQueue = playbackState.queue,
                        currentQueueIndex = playbackState.currentIndex,
                        locateRequestNonce = queueLocateNonce,
                        lastHandledLocateNonce = queueLocateHandled,
                        onLocateHandled = { queueLocateHandled = it },
                        onSelectionModeChange = { queueSelecting = it },
                        repository = repository,
                        onJumpQueueIndex = { controllerManager.jumpToQueueIndex(it) },
                        onRemoveQueueIndex = { controllerManager.removeFromQueue(it) },
                        onRemoveQueueIndices = { controllerManager.removeFromQueueIndices(it) },
                        onMoveQueueItem = { from, to -> controllerManager.moveQueueItem(from, to) },
                        onPlayTracks = { tracks, idx -> controllerManager.playTracks(tracks, idx) },
                        onAppendTracksToQueue = { tracks -> controllerManager.appendToQueue(tracks, deduplicate = true) },
                        onLocateSource = { track ->
                            val parent = track.file.parentFile
                            if (parent != null && parent.exists()) {
                                reloadDirectory(parent, recursive = false)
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
                reloadDirectory(File(folder.path), recursive = false)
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

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            title = { Text(stringResource(R.string.language)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AppLanguage.entries.forEach { language ->
                        val label = when (language) {
                            AppLanguage.SYSTEM -> stringResource(R.string.language_system)
                            AppLanguage.ENGLISH -> stringResource(R.string.language_english)
                            AppLanguage.CHINESE -> stringResource(R.string.language_chinese)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    appLanguage = language
                                    showLanguageDialog = false
                                    onLanguageChanged(language)
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = appLanguage == language,
                                onClick = {
                                    appLanguage = language
                                    showLanguageDialog = false
                                    onLanguageChanged(language)
                                }
                            )
                            Text(label, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { showLanguageDialog = false }) {
                    Text(stringResource(R.string.close))
                }
            }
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
