package com.joyee.player.effects

import com.joyee.player.debug.DebugLogger

/**
 * Reserved extension point for v2.0 Equalizer / BassBoost / Virtualizer
 * attached via ExoPlayer audioSessionId (v1.0 reserved interface #4).
 */
interface AudioEffectController {
    val audioSessionId: Int
    fun onAudioSessionIdChanged(sessionId: Int)
    fun release()
}

class NoOpAudioEffectController : AudioEffectController {
    override var audioSessionId: Int = 0
        private set

    override fun onAudioSessionIdChanged(sessionId: Int) {
        audioSessionId = sessionId
        DebugLogger.d("AudioFx", "Saved audioSessionId=$sessionId (v2.0 hook ready)")
    }

    override fun release() {
        audioSessionId = 0
    }
}
