package com.joyee.player

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.joyee.player.nativebridge.AudioDecoderBridge

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colors) {
                Phase0CheckScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Phase0CheckScreen() {
    val context = LocalContext.current
    val declaredPermissions = remember(context) {
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.GET_PERMISSIONS
            )
        }
        pkgInfo.requestedPermissions?.toList().orEmpty()
    }
    val hasInternetPermission = declaredPermissions.contains(Manifest.permission.INTERNET)
    val engineSummary = remember { AudioDecoderBridge.getEngineSummary() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("JoyeePlayer · Phase 0") }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StatusCard(
                title = "1. 构建与环境信息",
                body = buildString {
                    appendLine("包名: ${context.packageName}")
                    appendLine("版本: ${BuildConfig.VERSION_NAME}")
                    appendLine("targetSdk: ${context.applicationInfo.targetSdkVersion}")
                    append("设备 Android API: ${Build.VERSION.SDK_INT} (${Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"})")
                }
            )

            StatusCard(
                title = "2. 纯离线权限自检",
                body = buildString {
                    appendLine(
                        if (!hasInternetPermission) {
                            "状态: 通过 — 未声明 INTERNET 权限"
                        } else {
                            "状态: 异常 — 检测到 INTERNET 权限"
                        }
                    )
                    appendLine("已声明权限 (${declaredPermissions.size}):")
                    declaredPermissions.forEach { perm ->
                        appendLine("• ${perm.substringAfterLast('.')}")
                    }
                }.trimEnd()
            )

            StatusCard(
                title = "3. FFmpeg 纯音频原生引擎自检",
                body = buildString {
                    appendLine(
                        if (AudioDecoderBridge.isLoaded) {
                            "libjoyee_audio.so: 加载成功"
                        } else {
                            "libjoyee_audio.so: 加载失败"
                        }
                    )
                    append(engineSummary)
                },
                monospace = true
            )
        }
    }
}

@Composable
private fun StatusCard(
    title: String,
    body: String,
    monospace: Boolean = false
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default
            )
        }
    }
}
