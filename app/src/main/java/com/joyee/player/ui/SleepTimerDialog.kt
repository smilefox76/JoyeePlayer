package com.joyee.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.joyee.player.R
import com.joyee.player.player.SleepTimerManager
import com.joyee.player.player.SleepTimerMode
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SleepTimerDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val state by SleepTimerManager.state.collectAsState()
    var selectedMode by remember { mutableStateOf(state.mode) }
    var customMinutesText by remember { mutableStateOf("45") }
    val presets = listOf(15, 30, 60, 90, 120)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("睡眠定时", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.active) {
                    val statusText = if (state.waitingForScreenOff) {
                        "已就绪：息屏后倒计时 ${state.configuredMinutes} 分钟暂停播放"
                    } else {
                        val m = state.remainingSeconds / 60L
                        val s = state.remainingSeconds % 60L
                        String.format(Locale.US, "倒计时中：%02d:%02d 后暂停播放", m, s)
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SleepTimerMode.entries.forEach { mode ->
                        FilterChip(
                            selected = selectedMode == mode,
                            onClick = { selectedMode = mode },
                            label = { Text(stringResource(mode.labelRes)) }
                        )
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { min ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                SleepTimerManager.start(context, min, selectedMode)
                                onDismiss()
                            },
                            label = { Text("${min} 分钟") }
                        )
                    }
                }

                OutlinedTextField(
                    value = customMinutesText,
                    onValueChange = { s -> customMinutesText = s.filter { it.isDigit() }.take(3) },
                    label = { Text("自定义分钟 (1~600)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val mins = customMinutesText.toIntOrNull()
                    if (mins != null && mins > 0) {
                        SleepTimerManager.start(context, mins, selectedMode)
                        onDismiss()
                    }
                }
            ) {
                Text("启动自定义")
            }
        },
        dismissButton = {
            Row {
                if (state.active) {
                    TextButton(onClick = {
                        SleepTimerManager.cancel()
                        onDismiss()
                    }) { Text("取消定时") }
                }
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        }
    )
}
