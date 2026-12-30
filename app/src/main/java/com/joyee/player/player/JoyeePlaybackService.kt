package com.joyee.player.player

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.joyee.player.MainActivity
import com.joyee.player.debug.DebugLogger
import com.joyee.player.effects.AudioEffectController
import com.joyee.player.effects.NoOpAudioEffectController

@OptIn(UnstableApi::class)
class JoyeePlaybackService : MediaSessionService() {

    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private val audioEffectController: AudioEffectController = NoOpAudioEffectController()

    override fun onCreate() {
        super.onCreate()
        DebugLogger.i("Service", "JoyeePlaybackService onCreate")

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val mediaSourceFactory = DefaultMediaSourceFactory(this, FfmpegExtractorsFactory())

        val exoPlayer = ExoPlayer.Builder(
            this,
            DefaultRenderersFactory(this),
            mediaSourceFactory
        )
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setMaxSeekToPreviousPositionMs(3000L)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        exoPlayer.repeatMode = Player.REPEAT_MODE_ALL

        exoPlayer.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioSessionIdChanged(
                eventTime: AnalyticsListener.EventTime,
                audioSessionId: Int
            ) {
                audioEffectController.onAudioSessionIdChanged(audioSessionId)
            }
        })

        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                DebugLogger.d("Player", "isPlaying=$isPlaying")
                PlaybackStateHolder.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val label = when (playbackState) {
                    Player.STATE_IDLE -> "IDLE"
                    Player.STATE_BUFFERING -> "BUFFERING"
                    Player.STATE_READY -> "READY"
                    Player.STATE_ENDED -> "ENDED"
                    else -> playbackState.toString()
                }
                DebugLogger.d("Player", "state=$label, dur=${exoPlayer.duration}ms")
                PlaybackStateHolder.update {
                    it.copy(
                        durationMs = exoPlayer.duration.coerceAtLeast(0L),
                        currentIndex = exoPlayer.currentMediaItemIndex
                    )
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val idx = exoPlayer.currentMediaItemIndex
                val title = mediaItem?.mediaMetadata?.title ?: mediaItem?.mediaId ?: "none"
                DebugLogger.i("Player", "Track transition -> #$idx '$title' (reason=$reason)")
                PlaybackStateHolder.update { st ->
                    val track = st.queue.getOrNull(idx)
                    st.copy(
                        currentIndex = idx,
                        durationMs = exoPlayer.duration.coerceAtLeast(0L),
                        activeCodecSummary = track?.formatSpecSummary().orEmpty(),
                        lastError = null
                    )
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val msg = "${error.errorCodeName}: ${error.cause?.message ?: error.message}"
                DebugLogger.e("Player", "Playback error: $msg", error)
                PlaybackStateHolder.update { it.copy(lastError = msg) }
            }
        })

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val sessionCallback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                    .add(SessionCommand(ACTION_EXIT, Bundle.EMPTY))
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(commands)
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                if (customCommand.customAction == ACTION_EXIT) {
                    DebugLogger.i("Service", "Received ACTION_EXIT, stopping playback service")
                    exoPlayer.stop()
                    exoPlayer.clearMediaItems()
                    PlaybackStateHolder.reset()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                return super.onCustomCommand(session, controller, customCommand, args)
            }
        }

        player = exoPlayer
        SleepTimerManager.attachService(this) {
            exoPlayer.pause()
        }
        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(openAppIntent)
            .setCallback(sessionCallback)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        DebugLogger.i("Service", "JoyeePlaybackService onDestroy")
        SleepTimerManager.detachService()
        audioEffectController.release()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        player = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_EXIT = "com.joyee.player.ACTION_EXIT"
    }
}
