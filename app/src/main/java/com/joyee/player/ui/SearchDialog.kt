package com.joyee.player.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.joyee.player.model.TrackItem
import com.joyee.player.storage.AudioFileScanner
import kotlinx.coroutines.delay
import java.io.File

@Composable
fun SearchDialog(
    searchRootDir: File,
    onPlayResults: (List<TrackItem>, Int) -> Unit,
    onAppendResults: (List<TrackItem>) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<TrackItem>>(emptyList()) }

    LaunchedEffect(query, searchRootDir) {
        if (query.trim().isEmpty()) {
            results = emptyList()
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(250L)
        results = AudioFileScanner.searchRecursive(searchRootDir, query)
        searching = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("本地搜索 (${searchRootDir.name})") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("输入歌名或文件名关键词") }
                )

                if (searching) {
                    Text("正在扫描子目录...", style = MaterialTheme.typography.bodySmall)
                } else if (query.isNotBlank() && results.isEmpty()) {
                    Text("未找到匹配的音频文件", style = MaterialTheme.typography.bodySmall)
                } else if (results.isNotEmpty()) {
                    Text(
                        text = "找到 ${results.size} 首歌曲（点击播放）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp)
                    ) {
                        itemsIndexed(results, key = { _, item -> item.filePath }) { idx, track ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onPlayResults(results, idx)
                                        onDismiss()
                                    }
                                    .padding(vertical = 8.dp)
                            ) {
                                Text(
                                    text = track.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = track.parentPath.substringAfterLast('/'),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            HorizontalDivider(thickness = 0.5.dp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (results.isNotEmpty()) {
                TextButton(onClick = {
                    onAppendResults(results)
                    onDismiss()
                }) {
                    Text("全部追加到队列")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}
