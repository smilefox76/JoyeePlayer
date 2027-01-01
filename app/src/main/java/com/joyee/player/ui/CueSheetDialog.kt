package com.joyee.player.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.joyee.player.cue.CueParseResult
import com.joyee.player.cue.CueParseError
import com.joyee.player.cue.CueParser
import com.joyee.player.R
import com.joyee.player.model.TrackItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun CueSheetDialog(
    cueFile: File,
    onPlayTracks: (List<TrackItem>, Int) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedCharset by remember(cueFile) { mutableStateOf("AUTO") }
    var parseResult by remember(cueFile) { mutableStateOf<CueParseResult?>(null) }

    LaunchedEffect(cueFile, selectedCharset) {
        parseResult = withContext(Dispatchers.IO) {
            CueParser.parse(cueFile, selectedCharset)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = parseResult?.albumTitle?.ifBlank { cueFile.nameWithoutExtension }
                        ?: cueFile.nameWithoutExtension,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Bold
                )
                val sub = buildString {
                    parseResult?.albumPerformer?.takeIf { it.isNotBlank() }?.let { append(it).append(" · ") }
                    append(stringResource(R.string.cue_charset, parseResult?.charsetName ?: selectedCharset))
                }
                Text(
                    text = sub,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CueParser.supportedCharsets.forEach { cs ->
                        FilterChip(
                            selected = selectedCharset == cs,
                            onClick = { selectedCharset = cs },
                            label = { Text(cs) }
                        )
                    }
                }

                val res = parseResult
                if (res == null) {
                    Text(stringResource(R.string.cue_loading))
                } else if (res.error != null) {
                    val error = res.error
                    val message = when (error.type) {
                        CueParseError.Type.FILE_MISSING -> stringResource(R.string.cue_error_missing)
                        CueParseError.Type.FILE_TOO_LARGE -> stringResource(R.string.cue_error_too_large)
                        CueParseError.Type.READ_FAILED ->
                            stringResource(R.string.cue_error_read_failed, error.detail.orEmpty())
                        CueParseError.Type.NO_TRACKS -> stringResource(R.string.cue_error_no_tracks)
                        CueParseError.Type.DUPLICATE_TRACK_NUMBERS ->
                            stringResource(R.string.cue_error_duplicate_tracks)
                        CueParseError.Type.AUDIO_FILE_NOT_FOUND ->
                            stringResource(R.string.cue_error_audio_missing, error.detail.orEmpty())
                    }
                    Text(message, color = MaterialTheme.colorScheme.error)
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                    ) {
                        itemsIndexed(res.tracks, key = { _, t -> t.id }) { idx, track ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onPlayTracks(res.tracks, idx)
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
                                if (track.artist.isNotBlank()) {
                                    Text(
                                        text = track.artist,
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
        },
        confirmButton = {
            val tracks = parseResult?.tracks.orEmpty()
            if (tracks.isNotEmpty()) {
                TextButton(onClick = {
                    onPlayTracks(tracks, 0)
                    onDismiss()
                }) {
                    Text(stringResource(R.string.cue_play_full))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        }
    )
}
