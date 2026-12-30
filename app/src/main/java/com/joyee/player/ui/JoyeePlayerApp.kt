package com.joyee.player.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.joyee.player.BuildConfig
import com.joyee.player.data.FavoriteFolder
import com.joyee.player.data.PlaylistRepository
import com.joyee.player.data.PreferencesStore
import com.joyee.player.debug.DebugLogger
import com.joyee.player.model.TrackItem
import com.joyee.player.player.PlayMode
import com.joyee.player.player.PlaybackStateHolder
import com.joyee.player.player.PlaybackUiState
import com.joyee.player.player.PlayerControllerManager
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
        mutableStateOf(FolderBrowseResult(currentDir, emptyList(), emptyList()))
    }
    var favoriteFolders by remember { mutableStateOf<List<FavoriteFolder>>(emptyList()) }
    var isCurrentDirFavorite by remember { mutableStateOf(false) }

    var showFavoritesDialog by remember { mutableStateOf(false) }
    var showDebugDialog by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var activeCueFile by remember { mutableStateOf<File?>(null) }
    var propertyTrack by remember { mutableStateOf<TrackItem?>(null) }

    fun reloadDirectory(target: File) {
        currentDir = target
        preferences.lastDirPath = target.absolutePath
        scope.launch {
            browseResult = AudioFileScanner.listDirectory(target)
            isCurrentDirFavorite = withContext(Dispatchers.IO) {
                repository.isFavoriteFolder(target.absolutePath)
            }
            DebugLogger.d(
                "Scanner",
                "Dir '${target.name}': ${browseResult.directories.size} dirs, ${browseResult.audioTracks.size} tracks"
            )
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

                    if (BuildConfig.DEBUG) {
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
                onOpenDebug = { showDebugDialog = true },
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
                        isFavorite = isCurrentDirFavorite,
                        currentPlayingPath = playbackState.currentTrack?.filePath,
                        onGoUp = {
                            currentDir.parentFile?.let { parent ->
                                if (parent.canRead()) reloadDirectory(parent)
                            }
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
                        }
                    )

                    1 -> QueueTab(
                        queue = playbackState.queue,
                        currentIndex = playbackState.currentIndex,
                        onSelectIndex = { controllerManager.jumpToQueueIndex(it) },
                        onRemoveIndex = { controllerManager.removeFromQueue(it) }
                    )

                    2 -> NowPlayingTab(
                        state = playbackState,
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

    if (BuildConfig.DEBUG && showDebugDialog) {
        DebugConsoleDialog(onDismiss = { showDebugDialog = false })
    }

    activeCueFile?.let { cue ->
        CueSheetDialog(
            cueFile = cue,
            onPlayTracks = { tracks, idx -> controllerManager.playTracks(tracks, idx) },
            onDismiss = { activeCueFile = null }
        )
    }

    propertyTrack?.let { tr ->
        TrackPropertiesDialog(
            track = tr,
            onDismiss = { propertyTrack = null }
        )
    }
}

@Composable
private fun FolderBrowserTab(
    hasStoragePermission: Boolean,
    onRequestStoragePermission: () -> Unit,
    browseResult: FolderBrowseResult,
    isFavorite: Boolean,
    currentPlayingPath: String?,
    onGoUp: () -> Unit,
    onRefresh: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenDir: (File) -> Unit,
    onOpenCue: (File) -> Unit,
    onPlayTrack: (List<TrackItem>, Int) -> Unit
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
                            .clickable { onPlayTrack(browseResult.audioTracks, index) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.AudioFile,
                            contentDescription = null,
                            tint = if (isCurrent) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = track.extensionUpper,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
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
private fun QueueTab(
    queue: List<TrackItem>,
    currentIndex: Int,
    onSelectIndex: (Int) -> Unit,
    onRemoveIndex: (Int) -> Unit
) {
    if (queue.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "播放队列为空，请在文件夹中点选歌曲",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        itemsIndexed(queue, key = { idx, item -> "${idx}_${item.filePath}" }) { index, track ->
            val isCurrent = index == currentIndex
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.surface
                    )
                    .clickable { onSelectIndex(index) }
                    .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${index + 1}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(28.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title.ifBlank { track.displayName },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                        color = if (isCurrent) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = buildString {
                        if (track.artist.isNotBlank()) append(track.artist)
                        if (track.album.isNotBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append(track.album)
                        }
                        if (isEmpty()) append(track.file.name)
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { onRemoveIndex(index) }) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "从队列移除",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp)
        }
    }
}

@Composable
private fun NowPlayingTab(
    state: PlaybackUiState,
    onShowProperties: (TrackItem) -> Unit
) {
    val track = state.currentTrack
    var artwork by remember(track?.filePath) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(track?.filePath) {
        artwork = if (track != null) AudioFileScanner.loadArtwork(track) else null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.72f)
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp)),
            color = MaterialTheme.colorScheme.surfaceVariant,
            tonalElevation = 2.dp
        ) {
            val bmp = artwork
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "专辑封面",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.Default.Album,
                        contentDescription = null,
                        modifier = Modifier.size(96.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                }
            }
        }

        Text(
            text = track?.title?.ifBlank { track.displayName } ?: "未在播放",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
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
                overflow = TextOverflow.Ellipsis
            )
        }

        if (state.activeCodecSummary.isNotBlank() || track != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (state.activeCodecSummary.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = state.activeCodecSummary,
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
                if (track != null) {
                    IconButton(onClick = { onShowProperties(track) }) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "查看曲目属性",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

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
private fun PersistentPlayerBottomBar(
    state: PlaybackUiState,
    onOpenDebug: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onCyclePlayMode: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onOpenFavorites: () -> Unit
) {
    val positionMs by PlaybackStateHolder.positionMs.collectAsState()
    val debugLogs by DebugLogger.logs.collectAsState()
    val latestDebugLine = if (BuildConfig.DEBUG) debugLogs.lastOrNull()?.formatLine() else null

    var dragging by remember { mutableStateOf(false) }
    var dragPosMs by remember { mutableFloatStateOf(0f) }

    val durationMs = state.durationMs.coerceAtLeast(0L)
    val displayPosMs = if (dragging) dragPosMs.toLong() else positionMs

    Surface(tonalElevation = 4.dp, shadowElevation = 6.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            if (latestDebugLine != null) {
                Text(
                    text = "DBG: $latestDebugLine",
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenDebug() }
                        .padding(bottom = 2.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatTimeMs(displayPosMs),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .clickable { onSeekBy(-5000L) }
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                )
                Slider(
                    value = if (durationMs > 0) displayPosMs.toFloat().coerceIn(0f, durationMs.toFloat()) else 0f,
                    onValueChange = {
                        dragging = true
                        dragPosMs = it
                    },
                    onValueChangeFinished = {
                        dragging = false
                        onSeekTo(dragPosMs.toLong())
                    },
                    valueRange = 0f..(durationMs.coerceAtLeast(1L).toFloat()),
                    enabled = durationMs > 0,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = formatTimeMs(durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .clickable { onSeekBy(5000L) }
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                )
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
                    Icon(Icons.Default.SkipPrevious, contentDescription = "上一曲", modifier = Modifier.size(30.dp))
                }

                FilledIconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (state.isPlaying) "暂停" else "播放",
                        modifier = Modifier.size(30.dp)
                    )
                }

                IconButton(onClick = onNext) {
                    Icon(Icons.Default.SkipNext, contentDescription = "下一曲", modifier = Modifier.size(30.dp))
                }

                IconButton(onClick = onOpenFavorites) {
                    Icon(Icons.Default.Star, contentDescription = "收藏夹")
                }
            }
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

private fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", min, sec)
}
