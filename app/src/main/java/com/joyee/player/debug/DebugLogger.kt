package com.joyee.player.debug

import android.util.Log
import com.joyee.player.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DebugLogEntry(
    val timestamp: String,
    val level: String,
    val tag: String,
    val message: String
) {
    fun formatLine(): String = "[$timestamp] $level/$tag: $message"
}

object DebugLogger {
    private const val MAX_ENTRIES = 300
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val lock = Any()
    private val buffer = ArrayDeque<DebugLogEntry>(MAX_ENTRIES)

    private val _logs = MutableStateFlow<List<DebugLogEntry>>(emptyList())
    val logs: StateFlow<List<DebugLogEntry>> = _logs.asStateFlow()

    val isEnabled: Boolean
        get() = BuildConfig.ENABLE_DEBUG_CONSOLE

    fun d(tag: String, message: String) {
        if (!BuildConfig.ENABLE_DEBUG_CONSOLE) return
        Log.d("Joyee/$tag", message)
        append("D", tag, message)
    }

    fun i(tag: String, message: String) {
        if (!BuildConfig.ENABLE_DEBUG_CONSOLE) return
        Log.i("Joyee/$tag", message)
        append("I", tag, message)
    }

    fun w(tag: String, message: String) {
        if (!BuildConfig.ENABLE_DEBUG_CONSOLE) return
        Log.w("Joyee/$tag", message)
        append("W", tag, message)
    }

    fun e(tag: String, message: String, tr: Throwable? = null) {
        if (!BuildConfig.ENABLE_DEBUG_CONSOLE) return
        val full = if (tr != null) "$message (${tr.javaClass.simpleName}: ${tr.message})" else message
        Log.e("Joyee/$tag", full, tr)
        append("E", tag, full)
    }

    fun clear() {
        if (!BuildConfig.ENABLE_DEBUG_CONSOLE) return
        synchronized(lock) {
            buffer.clear()
            _logs.value = emptyList()
        }
    }

    fun dumpText(): String = _logs.value.joinToString("\n") { it.formatLine() }

    private fun append(level: String, tag: String, message: String) {
        synchronized(lock) {
            val ts = timeFormat.format(Date())
            if (buffer.size >= MAX_ENTRIES) {
                buffer.removeFirst()
            }
            buffer.addLast(DebugLogEntry(ts, level, tag, message))
            _logs.value = buffer.toList()
        }
    }
}
