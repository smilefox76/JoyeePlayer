package com.joyee.player.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.joyee.player.BuildConfig
import androidx.compose.ui.res.stringResource
import com.joyee.player.R
import com.joyee.player.data.FavoriteFolder
import com.joyee.player.data.FontScaleOption
import com.joyee.player.data.JoyeeDatabaseHelper
import com.joyee.player.data.PlaylistMeta
import com.joyee.player.data.PlaylistRepository
import com.joyee.player.model.TrackItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun FavoriteFoldersDialog(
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
fun FontScaleDialog(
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
                            text = "${stringResource(option.labelRes)}（${option.scale}x）",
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
fun HelpDialog(onDismiss: () -> Unit) {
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
                    body = "• 文件夹：直接按目录找歌；点击顶部路径可返回上级，点目录树图标可递归展开子目录全部歌曲（自动展开 CUE 分轨并隐藏整轨原文件、过滤 <256KB 小文件，最多 8 层），长按歌曲或点多选图标可批量勾选加入歌单/播放队列（只选一首时可点「属性」），点星标收藏常用目录；普通模式下点 .cue 文件可展开分轨并手动切换编码。\n" +
                        "• 播放列表：管理当前播放队列和自定义歌单；支持「全部 / 按歌手 / 按专辑」切换，长按歌曲或点多选（自定义歌单在 ⋮ 菜单中）可批量加入歌单或移除，分组视图下可整组勾选，切换分组不丢勾选，点击曲目右侧 ⋮ 可调整顺序、转到源文件夹或查看属性。\n" +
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

internal fun queueAppendMessage(added: Int, requested: Int): String = when {
    added < 0 -> "播放器尚未就绪，请稍后再试"
    added == 0 -> "所选曲目均已在播放队列中"
    added < requested -> "已添加 $added 首到播放队列，跳过 ${requested - added} 首重复曲目"
    else -> "已添加 $added 首到播放队列"
}

@Composable
fun BatchAddToPlaylistDialog(
    tracks: List<TrackItem>,
    repository: PlaylistRepository,
    excludePlaylistId: Long? = null,
    showQueueOption: Boolean = false,
    onAppendToQueue: (() -> Unit)? = null,
    onCompleted: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var customPlaylists by remember { mutableStateOf<List<PlaylistMeta>>(emptyList()) }
    var creatingPlaylist by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    LaunchedEffect(tracks, excludePlaylistId) {
        customPlaylists = withContext(Dispatchers.IO) {
            repository.getAllPlaylists()
                .filter { it.id != JoyeeDatabaseHelper.DEFAULT_QUEUE_PLAYLIST_ID && it.id != excludePlaylistId }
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
                    text = if (tracks.size == 1) tracks.first().displayName else "已选 ${tracks.size} 首歌曲",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (showQueueOption && onAppendToQueue != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
                            .clickable {
                                onAppendToQueue()
                                Toast.makeText(context, "已添加 ${tracks.size} 首到当前播放队列", Toast.LENGTH_SHORT).show()
                                onCompleted()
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
                }

                if (customPlaylists.isNotEmpty()) {
                    if (showQueueOption && onAppendToQueue != null) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                    }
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
                                                repository.appendTracks(pl.id, tracks, deduplicate = true)
                                            }
                                            val msg = if (added > 0) {
                                                "已添加 $added 首到「${pl.name}」"
                                            } else {
                                                "所选曲目均已在「${pl.name}」中"
                                            }
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                            onCompleted()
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
                                            repository.appendTracks(id, tracks, deduplicate = true)
                                        }
                                        id
                                    }
                                    val msg = if (newId > 0L) {
                                        "已新建歌单「$name」并加入 ${tracks.size} 首"
                                    } else {
                                        "创建失败，歌单名可能已存在"
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    if (newId > 0L) onCompleted()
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
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
