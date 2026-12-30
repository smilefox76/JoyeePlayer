package com.joyee.player.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.joyee.player.data.JoyeeDatabaseHelper
import com.joyee.player.data.PlaylistRepository
import com.joyee.player.debug.DebugLogger
import com.joyee.player.model.TrackItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

class PlayerControllerManager(
    context: Context,
    private val repository: PlaylistRepository
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var progressJob: Job? = null

    fun connect() {
        if (controllerFuture != null) return
        val token = SessionToken(appContext, ComponentName(appContext, JoyeePlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future

        scope.launch {
            runCatching { future.await() }
                .onSuccess { mc ->
                    controller = mc
                    DebugLogger.i("Controller", "Connected to JoyeePlaybackService")
                    syncModeFromController(mc)
                    startProgressPolling()
                }
                .onFailure { err ->
                    DebugLogger.e("Controller", "Failed to connect MediaController", err)
                }
        }
    }

    fun playTracks(tracks: List<TrackItem>, startIndex: Int) {
        val mc = controller
        if (mc == null) {
            DebugLogger.w("Controller", "MediaController not ready yet")
            return
        }
        if (tracks.isEmpty()) return

        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        val mediaItems = tracks.map { track ->
            val metadata = MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artist.ifBlank { null })
                .setAlbumTitle(track.album.ifBlank { null })
                .build()
            MediaItem.Builder()
                .setMediaId(track.id)
                .setUri(Uri.fromFile(File(track.filePath)))
                .setMediaMetadata(metadata)
                .build()
        }

        PlaybackStateHolder.update {
            it.copy(
                queue = tracks,
                currentIndex = safeIndex,
                positionMs = 0L,
                durationMs = 0L,
                activeCodecSummary = tracks[safeIndex].formatSpecSummary(),
                lastError = null
            )
        }

        mc.setMediaItems(mediaItems, safeIndex, 0L)
        mc.prepare()
        mc.play()

        DebugLogger.i("Controller", "Queued ${tracks.size} tracks, starting #$safeIndex '${tracks[safeIndex].displayName}'")

        scope.launch(Dispatchers.IO) {
            runCatching {
                repository.replaceTracks(JoyeeDatabaseHelper.DEFAULT_QUEUE_PLAYLIST_ID, tracks)
            }.onFailure { err ->
                DebugLogger.w("DB", "Failed to persist default queue: ${err.message}")
            }
        }
    }

    fun jumpToQueueIndex(index: Int) {
        val mc = controller ?: return
        if (index in 0 until mc.mediaItemCount) {
            mc.seekToDefaultPosition(index)
            mc.play()
        }
    }

    fun removeFromQueue(index: Int) {
        val mc = controller ?: return
        if (index !in 0 until mc.mediaItemCount) return
        mc.removeMediaItem(index)
        PlaybackStateHolder.update { st ->
            val mutable = st.queue.toMutableList()
            if (index in mutable.indices) {
                mutable.removeAt(index)
            }
            st.copy(
                queue = mutable,
                currentIndex = mc.currentMediaItemIndex
            )
        }
        val updated = PlaybackStateHolder.state.value.queue
        scope.launch(Dispatchers.IO) {
            runCatching { repository.replaceTracks(JoyeeDatabaseHelper.DEFAULT_QUEUE_PLAYLIST_ID, updated) }
        }
    }

    fun togglePlayPause() {
        val mc = controller ?: return
        if (mc.isPlaying) mc.pause() else mc.play()
    }

    fun previous() {
        controller?.seekToPrevious()
    }

    fun next() {
        controller?.seekToNext()
    }

    fun seekTo(positionMs: Long) {
        val mc = controller ?: return
        val dur = mc.duration.coerceAtLeast(0L)
        val clamped = if (dur > 0) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
        mc.seekTo(clamped)
        PlaybackStateHolder.update { it.copy(positionMs = clamped) }
    }

    fun seekBy(deltaMs: Long) {
        val mc = controller ?: return
        seekTo(mc.currentPosition + deltaMs)
    }

    fun cyclePlayMode() {
        val mc = controller ?: return
        val nextMode = PlaybackStateHolder.state.value.playMode.next()
        applyPlayMode(mc, nextMode)
        PlaybackStateHolder.update { it.copy(playMode = nextMode) }
        DebugLogger.i("Controller", "PlayMode -> ${nextMode.label}")
    }

    fun exitPlayback() {
        val mc = controller ?: return
        mc.sendCustomCommand(SessionCommand(JoyeePlaybackService.ACTION_EXIT, Bundle.EMPTY), Bundle.EMPTY)
    }

    fun release() {
        progressJob?.cancel()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
        scope.cancel()
    }

    private fun applyPlayMode(mc: MediaController, mode: PlayMode) {
        when (mode) {
            PlayMode.NORMAL -> {
                mc.shuffleModeEnabled = false
                mc.repeatMode = Player.REPEAT_MODE_OFF
            }
            PlayMode.LOOP_ALL -> {
                mc.shuffleModeEnabled = false
                mc.repeatMode = Player.REPEAT_MODE_ALL
            }
            PlayMode.REPEAT_ONE -> {
                mc.shuffleModeEnabled = false
                mc.repeatMode = Player.REPEAT_MODE_ONE
            }
            PlayMode.SHUFFLE -> {
                mc.shuffleModeEnabled = true
                mc.repeatMode = Player.REPEAT_MODE_ALL
            }
        }
    }

    private fun syncModeFromController(mc: MediaController) {
        val mode = when {
            mc.shuffleModeEnabled -> PlayMode.SHUFFLE
            mc.repeatMode == Player.REPEAT_MODE_ONE -> PlayMode.REPEAT_ONE
            mc.repeatMode == Player.REPEAT_MODE_OFF -> PlayMode.NORMAL
            else -> PlayMode.LOOP_ALL
        }
        PlaybackStateHolder.update {
            it.copy(
                playMode = mode,
                isPlaying = mc.isPlaying,
                positionMs = mc.currentPosition.coerceAtLeast(0L),
                durationMs = mc.duration.coerceAtLeast(0L)
            )
        }
    }

    private fun startProgressPolling() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val mc = controller
                if (mc != null && mc.mediaItemCount > 0) {
                    val pos = mc.currentPosition.coerceAtLeast(0L)
                    val dur = mc.duration.coerceAtLeast(0L)
                    PlaybackStateHolder.update { st ->
                        if (st.positionMs != pos || st.durationMs != dur) {
                            st.copy(positionMs = pos, durationMs = dur)
                        } else {
                            st
                        }
                    }
                }
                delay(250L)
            }
        }
    }
}
