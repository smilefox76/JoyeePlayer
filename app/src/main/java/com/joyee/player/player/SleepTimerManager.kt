package com.joyee.player.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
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

enum class SleepTimerMode(val label: String) {
    IMMEDIATE("立即倒计时"),
    AFTER_SCREEN_OFF("息屏后开始计时")
}

data class SleepTimerState(
    val active: Boolean = false,
    val mode: SleepTimerMode = SleepTimerMode.IMMEDIATE,
    val configuredMinutes: Int = 30,
    val remainingSeconds: Long = 0L,
    val waitingForScreenOff: Boolean = false
)

class SleepTimerManager(
    context: Context,
    private val onTimerExpired: () -> Unit
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var countdownJob: Job? = null
    private var screenReceiverRegistered = false

    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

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

    fun start(minutes: Int, mode: SleepTimerMode) {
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

    fun release() {
        cancel()
        if (screenReceiverRegistered) {
            runCatching { appContext.unregisterReceiver(screenReceiver) }
            screenReceiverRegistered = false
        }
        scope.cancel()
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
                onTimerExpired()
            }
        }
    }

    private fun registerScreenReceiverIfNeeded() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            appContext.registerReceiver(screenReceiver, filter)
        }
        screenReceiverRegistered = true
    }
}
