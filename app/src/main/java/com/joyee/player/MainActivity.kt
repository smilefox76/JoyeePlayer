package com.joyee.player

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.content.Context
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.joyee.player.data.PlaylistRepository
import com.joyee.player.data.PreferencesStore
import com.joyee.player.data.AppLanguage
import com.joyee.player.debug.DebugLogger
import com.joyee.player.nativebridge.AudioDecoderBridge
import com.joyee.player.player.PlayerControllerManager
import com.joyee.player.player.SleepTimerManager
import com.joyee.player.ui.JoyeePlayerApp

class MainActivity : ComponentActivity() {

    private lateinit var repository: PlaylistRepository
    private lateinit var preferences: PreferencesStore
    private lateinit var controllerManager: PlayerControllerManager
    private val hasStoragePermissionState = mutableStateOf(false)

    override fun attachBaseContext(newBase: Context) {
        val language = PreferencesStore(newBase).appLanguage
        val locale = when (language) {
            AppLanguage.ENGLISH -> java.util.Locale.ENGLISH
            AppLanguage.CHINESE -> java.util.Locale.SIMPLIFIED_CHINESE
            AppLanguage.SYSTEM -> java.util.Locale.getDefault()
        }
        val config = Configuration(newBase.resources.configuration)
        config.setLocale(locale)
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    private val legacyPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshPermissions()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DebugLogger.init(applicationContext)

        DebugLogger.i(
            "App",
            "MainActivity onCreate | v${BuildConfig.VERSION_NAME} | API ${Build.VERSION.SDK_INT} | nativeLoaded=${AudioDecoderBridge.isLoaded}"
        )

        repository = PlaylistRepository(applicationContext)
        preferences = PreferencesStore(applicationContext)
        controllerManager = PlayerControllerManager(applicationContext, repository, preferences)
        controllerManager.connect()

        refreshPermissions()
        requestNotificationPermissionIfNeeded()

        setContent {
            val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colors) {
                JoyeePlayerApp(
                    hasStoragePermission = hasStoragePermissionState.value,
                    onRequestStoragePermission = { requestStoragePermission() },
                    controllerManager = controllerManager,
                    repository = repository,
                    preferences = preferences,
                    onLanguageChanged = { language ->
                        preferences.appLanguage = language
                        recreate()
                    },
                    onExitApp = {
                        SleepTimerManager.cancel()
                        controllerManager.exitPlayback()
                        finish()
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissions()
    }

    override fun onDestroy() {
        controllerManager.release()
        super.onDestroy()
    }

    private fun refreshPermissions() {
        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
        hasStoragePermissionState.value = granted
        DebugLogger.d("Perm", "Storage permission granted=$granted")
    }

    private fun requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:$packageName")
            )
            runCatching { startActivity(intent) }.onFailure {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            legacyPermissionsLauncher.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE))
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                legacyPermissionsLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
        }
    }
}
