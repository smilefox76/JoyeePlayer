package com.joyee.player.nativebridge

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

    private external fun nativeGetEngineSummary(): String
}
