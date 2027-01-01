package com.joyee.player.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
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
import com.joyee.player.data.AppLanguage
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
        title = { Text(stringResource(R.string.favorite_folders)) },
        text = {
            if (folders.isEmpty()) {
                Text(stringResource(R.string.no_favorite_folders))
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
                                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.favorite_remove))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        }
    )
}

@Composable
fun AppSettingsDialog(
    currentLanguage: AppLanguage,
    currentFontScale: FontScaleOption,
    onLanguageSelect: (AppLanguage) -> Unit,
    onFontScaleSelect: (FontScaleOption) -> Unit,
    onDismiss: () -> Unit
) {
    var languageMenuExpanded by remember { mutableStateOf(false) }
    var fontScaleMenuExpanded by remember { mutableStateOf(false) }
    val languageLabel = when (currentLanguage) {
        AppLanguage.SYSTEM -> stringResource(R.string.language_system)
        AppLanguage.ENGLISH -> stringResource(R.string.language_english)
        AppLanguage.CHINESE -> stringResource(R.string.language_chinese)
    }
    val fontScaleLabel = stringResource(currentFontScale.labelRes)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(R.string.language),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Box {
                    OutlinedButton(
                        onClick = { languageMenuExpanded = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(languageLabel, modifier = Modifier.weight(1f))
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(
                        expanded = languageMenuExpanded,
                        onDismissRequest = { languageMenuExpanded = false }
                    ) {
                        AppLanguage.entries.forEach { language ->
                            val label = when (language) {
                                AppLanguage.SYSTEM -> stringResource(R.string.language_system)
                                AppLanguage.ENGLISH -> stringResource(R.string.language_english)
                                AppLanguage.CHINESE -> stringResource(R.string.language_chinese)
                            }
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    languageMenuExpanded = false
                                    onLanguageSelect(language)
                                }
                            )
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

                Text(
                    text = stringResource(R.string.font_size_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Box {
                    OutlinedButton(
                        onClick = { fontScaleMenuExpanded = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "$fontScaleLabel (${currentFontScale.scale}x)",
                            modifier = Modifier.weight(1f)
                        )
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(
                        expanded = fontScaleMenuExpanded,
                        onDismissRequest = { fontScaleMenuExpanded = false }
                    ) {
                        FontScaleOption.entries.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Text("${stringResource(option.labelRes)} (${option.scale}x)")
                                },
                                onClick = {
                                    fontScaleMenuExpanded = false
                                    onFontScaleSelect(option)
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        }
    )
}

@Composable
fun HelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(stringResource(R.string.help_title), style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "JoyeePlayer v${BuildConfig.VERSION_NAME} · ${stringResource(R.string.help_tagline)}",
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
                    title = stringResource(R.string.help_core_title),
                    body = stringResource(R.string.help_core_body)
                )
                HelpSection(
                    title = stringResource(R.string.help_screens_title),
                    body = stringResource(R.string.help_screens_body)
                )
                HelpSection(
                    title = stringResource(R.string.help_shortcuts_title),
                    body = stringResource(R.string.help_shortcuts_body)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.help_got_it)) }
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

internal fun queueAppendMessage(context: android.content.Context, added: Int, requested: Int): String = when {
    added < 0 -> context.getString(R.string.toast_player_not_ready)
    added == 0 -> context.getString(R.string.toast_tracks_already_queued)
    added < requested -> context.getString(R.string.toast_tracks_added_skipped, added, requested - added)
    else -> context.getString(R.string.toast_tracks_added_queue, added)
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
                    text = stringResource(R.string.add_to_playlist),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (tracks.size == 1) tracks.first().displayName
                    else stringResource(R.string.selected_tracks, tracks.size),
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
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.toast_added_tracks_to_queue, tracks.size),
                                    Toast.LENGTH_SHORT
                                ).show()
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
                            text = stringResource(R.string.current_play_queue),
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
                                                context.getString(R.string.toast_added_to_playlist, added, pl.name)
                                            } else {
                                                context.getString(R.string.toast_already_in_playlist, pl.name)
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
                                    text = stringResource(R.string.track_count, pl.trackCount),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                if (creatingPlaylist) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        OutlinedTextField(
                            value = newPlaylistName,
                            onValueChange = { newPlaylistName = it },
                            label = { Text(stringResource(R.string.new_playlist_name)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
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
                                            context.getString(R.string.toast_created_playlist, name, tracks.size)
                                        } else {
                                            context.getString(R.string.toast_create_playlist_failed)
                                        }
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        if (newId > 0L) onCompleted()
                                    }
                                }
                            ) {
                                Text(stringResource(R.string.create))
                            }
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
                            text = stringResource(R.string.new_playlist_and_add),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}
