package com.joyee.player.nativebridge

data class NativeStreamInfo(
    val sampleRate: Int,
    val channels: Int,
    val durationUs: Long,
    val bitRate: Long,
    val bitsPerSample: Int,
    val codecName: String,
    val title: String,
    val artist: String,
    val album: String
)

object AudioDecoderBridge {
    private val loadResult: Result<Unit> = runCatching {
        System.loadLibrary("joyee_audio")
    }

    val isLoaded: Boolean
        get() = loadResult.isSuccess

    fun getEngineSummary(): String {
        val err = loadResult.exceptionOrNull()
        if (err != null) {
            return "Native library load failed: ${err.message}"
        }
        return runCatching { nativeGetEngineSummary() }
            .getOrElse { "JNI call failed: ${it.message}" }
    }

    fun getLastError(): String {
        if (!isLoaded) return "Native library not loaded"
        return runCatching { nativeGetLastError() }.getOrDefault("")
    }

    fun getSessionError(handle: Long): String {
        if (!isLoaded) return "Native library not loaded"
        if (handle == 0L) return getLastError()
        return runCatching { nativeGetSessionError(handle) }.getOrDefault("")
    }

    fun open(path: String): Long {
        if (!isLoaded) return 0L
        return nativeOpen(path)
    }

    fun getStreamInfo(handle: Long): NativeStreamInfo {
        val nums = nativeGetStreamInfo(handle)
        val meta = nativeGetMetadata(handle)
        return NativeStreamInfo(
            sampleRate = nums.getOrElse(0) { 44100L }.toInt(),
            channels = nums.getOrElse(1) { 2L }.toInt(),
            durationUs = nums.getOrElse(2) { 0L },
            bitRate = nums.getOrElse(3) { 0L },
            bitsPerSample = nums.getOrElse(4) { 16L }.toInt(),
            codecName = meta.getOrElse(0) { "" },
            title = meta.getOrElse(1) { "" },
            artist = meta.getOrElse(2) { "" },
            album = meta.getOrElse(3) { "" }
        )
    }

    fun readPcm(handle: Long, outBuffer: ByteArray, outPtsUs: LongArray): Int {
        return nativeReadPcm(handle, outBuffer, outPtsUs)
    }

    fun seek(handle: Long, timeUs: Long): Int {
        return nativeSeek(handle, timeUs)
    }

    fun close(handle: Long) {
        if (handle != 0L) {
            nativeClose(handle)
        }
    }

    fun extractArtwork(path: String): ByteArray? {
        if (!isLoaded) return null
        return runCatching { nativeExtractArtwork(path) }.getOrNull()
    }

    fun extractLyrics(path: String): ByteArray? {
        if (!isLoaded) return null
        return runCatching { nativeExtractLyrics(path) }.getOrNull()
    }

    fun probeStreamInfo(path: String): NativeStreamInfo? {
        if (!isLoaded) return null
        val handle = nativeOpen(path)
        if (handle == 0L) return null
        return try {
            getStreamInfo(handle)
        } finally {
            nativeClose(handle)
        }
    }

    private external fun nativeGetEngineSummary(): String
    private external fun nativeGetLastError(): String
    private external fun nativeGetSessionError(handle: Long): String
    private external fun nativeOpen(path: String): Long
    private external fun nativeGetStreamInfo(handle: Long): LongArray
    private external fun nativeGetMetadata(handle: Long): Array<String>
    private external fun nativeReadPcm(handle: Long, outBuffer: ByteArray, outPtsUs: LongArray): Int
    private external fun nativeSeek(handle: Long, timeUs: Long): Int
    private external fun nativeClose(handle: Long)
    private external fun nativeExtractArtwork(path: String): ByteArray?
    private external fun nativeExtractLyrics(path: String): ByteArray?
}
