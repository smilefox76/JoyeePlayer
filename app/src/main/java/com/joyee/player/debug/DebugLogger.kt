package com.joyee.player.debug

import android.content.Context
import android.util.Log
import com.joyee.player.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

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
    private const val MAX_SESSION_LOG_BYTES = 64 * 1024L
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val lock = Any()
    private val buffer = ArrayDeque<DebugLogEntry>(MAX_ENTRIES)
    private val ioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "JoyeeDebugLogIO").apply { isDaemon = true }
    }

    @Volatile
    private var initialized = false
    private var crashFile: File? = null
    private var sessionLogFile: File? = null

    private val _logs = MutableStateFlow<List<DebugLogEntry>>(emptyList())
    val logs: StateFlow<List<DebugLogEntry>> = _logs.asStateFlow()

    val isEnabled: Boolean
        get() = BuildConfig.ENABLE_DEBUG_CONSOLE

    fun init(context: Context) {
        if (!BuildConfig.ENABLE_DEBUG_CONSOLE) return
        synchronized(lock) {
            if (initialized) return
            initialized = true

            val dir = context.applicationContext.filesDir
            val cFile = File(dir, "last_crash.txt")
            val sFile = File(dir, "current_session.log")
            crashFile = cFile
            sessionLogFile = sFile

            if (cFile.exists()) {
                val crashText = runCatching { cFile.readText() }.getOrNull().orEmpty().trim()
                runCatching { cFile.delete() }
                if (crashText.isNotEmpty()) {
                    crashText.lineSequence().take(40).forEach { line ->
                        pushEntryLocked("PREV", "E", "PrevCrash", line)
                    }
                }
            }

            if (sFile.exists()) {
                val prevLines = runCatching { sFile.readLines() }.getOrNull().orEmpty()
                if (prevLines.isNotEmpty()) {
                    pushEntryLocked("PREV", "W", "PrevSession", "--- 上次退出前的最后日志 ---")
                    prevLines.takeLast(25).forEach { line ->
                        pushEntryLocked("PREV", "W", "PrevSession", line)
                    }
                }
                runCatching { sFile.writeText("") }
            }

            _logs.value = buffer.toList()

            val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching {
                    val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
                    val report = buildString {
                        appendLine("Time: $ts")
                        appendLine("Thread: ${thread.name}")
                        appendLine("Exception: ${throwable.javaClass.name}: ${throwable.message}")
                        appendLine(throwable.stackTraceToString())
                    }
                    cFile.writeText(report)
                }
                prevHandler?.uncaughtException(thread, throwable)
            }
        }
    }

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
        val sFile: File?
        synchronized(lock) {
            buffer.clear()
            _logs.value = emptyList()
            sFile = sessionLogFile
        }
        if (sFile != null) {
            ioExecutor.execute { runCatching { sFile.writeText("") } }
        }
    }

    fun heapSummary(): String {
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
        val maxMb = rt.maxMemory() / (1024L * 1024L)
        return "heap=${usedMb}MB/${maxMb}MB"
    }

    fun dumpText(): String = _logs.value.joinToString("\n") { it.formatLine() }

    private fun pushEntryLocked(ts: String, level: String, tag: String, message: String) {
        if (buffer.size >= MAX_ENTRIES) {
            buffer.removeFirst()
        }
        buffer.addLast(DebugLogEntry(ts, level, tag, message))
    }

    private fun append(level: String, tag: String, message: String) {
        val entry: DebugLogEntry
        val sFile: File?
        synchronized(lock) {
            val ts = timeFormat.format(Date())
            entry = DebugLogEntry(ts, level, tag, message)
            if (buffer.size >= MAX_ENTRIES) {
                buffer.removeFirst()
            }
            buffer.addLast(entry)
            _logs.value = buffer.toList()
            sFile = sessionLogFile
        }

        if (sFile != null && (level != "D" || tag == "FFmpeg" || tag == "Player" || tag == "Service")) {
            val line = entry.formatLine() + "\n"
            ioExecutor.execute {
                runCatching {
                    if (sFile.length() > MAX_SESSION_LOG_BYTES) {
                        sFile.writeText("")
                    }
                    sFile.appendText(line)
                }
            }
        }
    }
}
