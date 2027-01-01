package com.joyee.player.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.annotation.StringRes
import com.joyee.player.R
import com.joyee.player.debug.DebugLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class SleepTimerMode(@StringRes val labelRes: Int) {
    IMMEDIATE(R.string.sleep_timer_immediate),
    AFTER_SCREEN_OFF(R.string.sleep_timer_screen_off_option)
}

data class SleepTimerState(
    val active: Boolean = false,
    val mode: SleepTimerMode = SleepTimerMode.IMMEDIATE,
    val configuredMinutes: Int = 30,
    val remainingSeconds: Long = 0L,
    val waitingForScreenOff: Boolean = false
)

object SleepTimerManager {
    private var appContext: Context? = null
    private var pauseAction: (() -> Unit)? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var countdownJob: Job? = null
    private var screenReceiverRegistered = false

    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    fun attachService(context: Context, onTimerExpired: () -> Unit) {
        appContext = context.applicationContext
        pauseAction = onTimerExpired
    }

    fun detachService() {
        cancel()
        pauseAction = null
        val ctx = appContext
        if (screenReceiverRegistered && ctx != null) {
            runCatching { ctx.unregisterReceiver(screenReceiver) }
            screenReceiverRegistered = false
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val st = _state.value
            if (!st.active || st.mode != SleepTimerMode.AFTER_SCREEN_OFF) return
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    DebugLogger.i("SleepTimer", "Screen OFF detected, starting ${st.configuredMinutes}m countdown")
                    startCountdown(st.configuredMinutes * 60L, st.mode, st.configuredMinutes)
                }
                Intent.ACTION_SCREEN_ON -> {
                    DebugLogger.d("SleepTimer", "Screen ON detected, pausing screen-off countdown")
                    countdownJob?.cancel()
                    _state.value = st.copy(
                        waitingForScreenOff = true,
                        remainingSeconds = st.configuredMinutes * 60L
                    )
                }
            }
        }
    }

    fun start(context: Context, minutes: Int, mode: SleepTimerMode) {
        if (appContext == null) {
            appContext = context.applicationContext
        }
        val safeMinutes = minutes.coerceIn(1, 600)
        cancel()
        registerScreenReceiverIfNeeded()
        when (mode) {
            SleepTimerMode.IMMEDIATE -> {
                DebugLogger.i("SleepTimer", "Started immediate timer: ${safeMinutes}m")
                startCountdown(safeMinutes * 60L, mode, safeMinutes)
            }
            SleepTimerMode.AFTER_SCREEN_OFF -> {
                DebugLogger.i("SleepTimer", "Armed screen-off timer: ${safeMinutes}m")
                _state.value = SleepTimerState(
                    active = true,
                    mode = mode,
                    configuredMinutes = safeMinutes,
                    remainingSeconds = safeMinutes * 60L,
                    waitingForScreenOff = true
                )
            }
        }
    }

    fun cancel() {
        countdownJob?.cancel()
        countdownJob = null
        _state.value = SleepTimerState()
    }

    private fun startCountdown(totalSeconds: Long, mode: SleepTimerMode, configuredMinutes: Int) {
        countdownJob?.cancel()
        _state.value = SleepTimerState(
            active = true,
            mode = mode,
            configuredMinutes = configuredMinutes,
            remainingSeconds = totalSeconds,
            waitingForScreenOff = false
        )
        countdownJob = scope.launch {
            var left = totalSeconds
            while (isActive && left > 0L) {
                delay(1000L)
                left--
                _state.value = _state.value.copy(remainingSeconds = left)
            }
            if (isActive && left <= 0L) {
                DebugLogger.i("SleepTimer", "Timer expired -> pausing playback")
                _state.value = SleepTimerState()
                pauseAction?.invoke()
            }
        }
    }

    private fun registerScreenReceiverIfNeeded() {
        val ctx = appContext ?: return
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ctx.registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            ctx.registerReceiver(screenReceiver, filter)
        }
        screenReceiverRegistered = true
    }
}
