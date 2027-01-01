package com.joyee.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import com.joyee.player.R
import com.joyee.player.model.TrackItem
import com.joyee.player.nativebridge.AudioDecoderBridge
import com.joyee.player.nativebridge.NativeStreamInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@Composable
fun TrackPropertiesDialog(
    track: TrackItem,
    onDismiss: () -> Unit
) {
    var probed by remember(track.filePath) { mutableStateOf<NativeStreamInfo?>(null) }
    var loading by remember(track.filePath) { mutableStateOf(true) }

    LaunchedEffect(track.filePath) {
        loading = true
        probed = withContext(Dispatchers.IO) {
            AudioDecoderBridge.probeStreamInfo(track.filePath)
        }
        loading = false
    }

    val file = File(track.filePath)
    val sizeMb = if (file.exists()) String.format(Locale.US, "%.2f MB", file.length() / (1024.0 * 1024.0))
    else stringResource(R.string.unknown_value)
    val unknownValue = stringResource(R.string.unknown_value)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.track_properties), fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PropRow(stringResource(R.string.track_title_label), track.title.ifBlank { probed?.title.orEmpty().ifBlank { track.displayName } })
                PropRow(stringResource(R.string.track_artist_label), track.artist.ifBlank { probed?.artist.orEmpty().ifBlank { unknownValue } })
                PropRow(stringResource(R.string.track_album_label), track.album.ifBlank { probed?.album.orEmpty().ifBlank { unknownValue } })
                PropRow(stringResource(R.string.track_filename_label), file.name)
                PropRow(stringResource(R.string.track_size_label), sizeMb)
                if (loading) {
                    Text(stringResource(R.string.track_properties_loading), style = MaterialTheme.typography.bodySmall)
                } else if (probed != null) {
                    val info = probed!!
                    PropRow(stringResource(R.string.track_codec_label), info.codecName.uppercase(Locale.US))
                    PropRow(stringResource(R.string.track_sample_rate_label), "${info.sampleRate} Hz")
                    PropRow(stringResource(R.string.track_channels_label), "${info.channels} ch")
                    if (info.bitsPerSample > 0) PropRow(stringResource(R.string.track_bit_depth_label), "${info.bitsPerSample}-bit")
                    if (info.bitRate > 0) PropRow(stringResource(R.string.track_bitrate_label), "${info.bitRate / 1000} kbps")
                    val durMs = if (track.durationMs > 0) track.durationMs else info.durationUs / 1000L
                    if (durMs > 0) PropRow(stringResource(R.string.track_duration_label), formatPropDuration(durMs))
                }
                if (track.isCueTrack) {
                    val endStr = if (track.endMs == C.TIME_END_OF_SOURCE) stringResource(R.string.track_end) else formatPropDuration(track.endMs)
                    PropRow(stringResource(R.string.track_cue_range_label), "${formatPropDuration(track.startMs)} → $endStr")
                    track.cueEncoding?.let { PropRow(stringResource(R.string.track_cue_encoding_label), it) }
                }
                PropRow(stringResource(R.string.track_full_path_label), track.filePath, monospace = true)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        }
    )
}

@Composable
private fun PropRow(label: String, value: String, monospace: Boolean = false) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default
        )
    }
}

private fun formatPropDuration(ms: Long): String {
    val sec = (ms / 1000L).coerceAtLeast(0L)
    return String.format(Locale.US, "%02d:%02d", sec / 60L, sec % 60L)
}
