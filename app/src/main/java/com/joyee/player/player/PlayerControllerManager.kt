package com.joyee.player.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.joyee.player.data.JoyeeDatabaseHelper
import com.joyee.player.data.PlaylistRepository
import com.joyee.player.data.PreferencesStore
import com.joyee.player.debug.DebugLogger
import com.joyee.player.model.TrackItem
import com.joyee.player.storage.AudioFileScanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class PlayerControllerManager(
    context: Context,
    private val repository: PlaylistRepository,
    private val preferences: PreferencesStore
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    @OptIn(ExperimentalCoroutinesApi::class)
    private val persistDispatcher = Dispatchers.IO.limitedParallelism(1)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var progressJob: Job? = null
    private var queueEnrichJob: Job? = null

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
                    if (mc.mediaItemCount == 0) {
                        restoreLastSession(mc)
                    } else {
                        syncModeFromController(mc)
                    }
                    startProgressPolling()
                }
                .onFailure { err ->
                    DebugLogger.e("Controller", "Failed to connect MediaController", err)
                }
        }
    }

    private suspend fun restoreLastSession(mc: MediaController) {
        val savedMode = preferences.playMode
        applyPlayMode(mc, savedMode)
        PlaybackStateHolder.update { it.copy(playMode = savedMode) }

        val savedTracks = withContext(Dispatchers.IO) {
            runCatching { repository.getTracks(JoyeeDatabaseHelper.DEFAULT_QUEUE_PLAYLIST_ID) }
                .getOrDefault(emptyList())
                .filter { File(it.filePath).exists() }
                .let { repository.enrichTracksFromCache(it) }
        }
        if (savedTracks.isEmpty()) return

        val safeIndex = preferences.lastTrackIndex.coerceIn(0, savedTracks.lastIndex)
        val resumePosMs = preferences.lastPositionMs.coerceAtLeast(0L)
        val mediaItems = savedTracks.map { buildMediaItem(it) }

        PlaybackStateHolder.update {
            it.copy(
                queue = savedTracks,
                currentIndex = safeIndex,
                durationMs = savedTracks[safeIndex].durationMs,
                activeCodecSummary = savedTracks[safeIndex].formatSpecSummary(),
                lastError = null
            )
        }
        PlaybackStateHolder.updatePosition(resumePosMs)

        mc.setMediaItems(mediaItems, safeIndex, resumePosMs)
        mc.prepare()
        DebugLogger.i(
            "Controller",
            "Restored ${savedTracks.size} tracks, index #$safeIndex @ ${resumePosMs}ms"
        )
        scheduleQueueMetadataEnrichment(savedTracks)
    }

    fun playTracks(tracks: List<TrackItem>, startIndex: Int) {
        val mc = controller
        if (mc == null) {
            DebugLogger.w("Controller", "MediaController not ready yet")
            return
        }
        if (tracks.isEmpty()) return

        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        val mediaItems = tracks.map { buildMediaItem(it) }

        PlaybackStateHolder.update {
            it.copy(
                queue = tracks,
                currentIndex = safeIndex,
                durationMs = tracks[safeIndex].durationMs,
                activeCodecSummary = tracks[safeIndex].formatSpecSummary(),
                lastError = null
            )
        }
        PlaybackStateHolder.updatePosition(0L)

        mc.setMediaItems(mediaItems, safeIndex, 0L)
        mc.prepare()
        mc.play()
        preferences.savePlaybackResume(safeIndex, 0L)

        DebugLogger.i("Controller", "Queued ${tracks.size} tracks, starting #$safeIndex '${tracks[safeIndex].displayName}'")

        persistDefaultQueue(tracks)
        scheduleQueueMetadataEnrichment(tracks)
    }

    /** Returns the number of tracks actually added, or -1 if the controller is not connected yet. */
    fun appendToQueue(tracks: List<TrackItem>, deduplicate: Boolean = true): Int {
        val mc = controller ?: return -1
        if (tracks.isEmpty()) return 0
        val existing = PlaybackStateHolder.state.value.queue
        val existingIds = if (deduplicate) existing.mapTo(HashSet()) { it.id } else emptySet()
        val toAdd = if (deduplicate) tracks.filter { it.id !in existingIds } else tracks
        if (toAdd.isEmpty()) return 0

        val updated = existing + toAdd
        toAdd.forEach { mc.addMediaItem(buildMediaItem(it)) }
        if (existing.isEmpty()) {
            mc.prepare()
        }
        PlaybackStateHolder.update { st ->
            st.copy(
                queue = updated,
                currentIndex = if (st.currentIndex < 0) 0 else st.currentIndex
            )
        }
        persistDefaultQueue(updated)
        scheduleQueueMetadataEnrichment(updated)
        DebugLogger.i("Controller", "Appended ${toAdd.size} tracks to queue")
        return toAdd.size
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
                currentIndex = if (mutable.isEmpty()) -1 else mc.currentMediaItemIndex
            )
        }
        persistDefaultQueue(PlaybackStateHolder.state.value.queue)
    }

    fun removeFromQueueIndices(indices: Set<Int>) {
        val mc = controller ?: return
        val validDesc = indices.filter { it in 0 until mc.mediaItemCount }.sortedDescending()
        if (validDesc.isEmpty()) return
        for (idx in validDesc) {
            mc.removeMediaItem(idx)
        }
        val removedSet = validDesc.toSet()
        PlaybackStateHolder.update { st ->
            val remaining = st.queue.filterIndexed { idx, _ -> idx !in removedSet }
            st.copy(
                queue = remaining,
                currentIndex = if (remaining.isEmpty()) -1 else mc.currentMediaItemIndex
            )
        }
        persistDefaultQueue(PlaybackStateHolder.state.value.queue)
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val mc = controller ?: return
        val currentQueue = PlaybackStateHolder.state.value.queue
        if (fromIndex !in currentQueue.indices || toIndex !in currentQueue.indices || fromIndex == toIndex) return
        mc.moveMediaItem(fromIndex, toIndex)
        val mutable = currentQueue.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        PlaybackStateHolder.update { st ->
            st.copy(queue = mutable, currentIndex = mc.currentMediaItemIndex)
        }
        persistDefaultQueue(mutable)
    }

    fun togglePlayPause(): Boolean {
        val mc = controller ?: return false
        if (mc.mediaItemCount == 0) return false
        if (mc.isPlaying) {
            mc.pause()
            preferences.savePlaybackResume(mc.currentMediaItemIndex, mc.currentPosition)
        } else {
            mc.play()
        }
        return true
    }

    fun pause() {
        val mc = controller ?: return
        if (mc.isPlaying) {
            mc.pause()
            preferences.savePlaybackResume(mc.currentMediaItemIndex, mc.currentPosition)
        }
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
        PlaybackStateHolder.updatePosition(clamped)
        preferences.savePlaybackResume(mc.currentMediaItemIndex, clamped)
    }

    fun seekBy(deltaMs: Long) {
        val mc = controller ?: return
        seekTo(mc.currentPosition + deltaMs)
    }

    fun cyclePlayMode() {
        val mc = controller ?: return
        val nextMode = PlaybackStateHolder.state.value.playMode.next()
        applyPlayMode(mc, nextMode)
        preferences.playMode = nextMode
        PlaybackStateHolder.update { it.copy(playMode = nextMode) }
        DebugLogger.i("Controller", "PlayMode -> ${nextMode.label}")
    }

    fun exitPlayback() {
        val mc = controller ?: return
        if (mc.mediaItemCount > 0) {
            preferences.savePlaybackResume(mc.currentMediaItemIndex, mc.currentPosition)
        }
        mc.sendCustomCommand(SessionCommand(JoyeePlaybackService.ACTION_EXIT, Bundle.EMPTY), Bundle.EMPTY)
    }

    fun release() {
        controller?.let { mc ->
            if (mc.mediaItemCount > 0) {
                preferences.savePlaybackResume(mc.currentMediaItemIndex, mc.currentPosition)
            }
        }
        progressJob?.cancel()
        queueEnrichJob?.cancel()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
        scope.cancel()
    }

    private fun scheduleQueueMetadataEnrichment(tracks: List<TrackItem>) {
        if (tracks.none { !it.metadataLoaded }) return
        queueEnrichJob?.cancel()
        queueEnrichJob = scope.launch {
            val fromCache = withContext(Dispatchers.IO) {
                repository.enrichTracksFromCache(tracks)
            }
            val cacheByPath = fromCache.filter { it.metadataLoaded }.associateBy { it.filePath }
            if (cacheByPath.isNotEmpty()) {
                applyEnrichedTracksToQueue(cacheByPath)
            }

            AudioFileScanner.probeTracksInBatches(
                tracks = fromCache,
                repository = repository,
                batchSize = 8,
                updatePlaylists = true
            ) { updatedMap ->
                applyEnrichedTracksToQueue(updatedMap)
            }
        }
    }

    private fun applyEnrichedTracksToQueue(updatedByPath: Map<String, TrackItem>) {
        if (updatedByPath.isEmpty()) return
        PlaybackStateHolder.update { st ->
            var changed = false
            val newQueue = st.queue.map { existing ->
                val src = updatedByPath[existing.filePath] ?: return@map existing
                if (existing.metadataLoaded) return@map existing
                changed = true
                if (existing.isCueTrack) {
                    existing.copy(
                        codecName = src.codecName.ifBlank { existing.codecName },
                        sampleRate = if (src.sampleRate > 0) src.sampleRate else existing.sampleRate,
                        channels = if (src.channels > 0) src.channels else existing.channels,
                        bitsPerSample = if (src.bitsPerSample > 0) src.bitsPerSample else existing.bitsPerSample,
                        bitRate = if (src.bitRate > 0L) src.bitRate else existing.bitRate,
                        metadataLoaded = true
                    )
                } else {
                    existing.copy(
                        title = src.title.ifBlank { existing.title },
                        artist = src.artist.ifBlank { existing.artist },
                        album = src.album.ifBlank { existing.album },
                        durationMs = if (src.durationMs > 0L) src.durationMs else existing.durationMs,
                        codecName = src.codecName.ifBlank { existing.codecName },
                        sampleRate = if (src.sampleRate > 0) src.sampleRate else existing.sampleRate,
                        channels = if (src.channels > 0) src.channels else existing.channels,
                        bitsPerSample = if (src.bitsPerSample > 0) src.bitsPerSample else existing.bitsPerSample,
                        bitRate = if (src.bitRate > 0L) src.bitRate else existing.bitRate,
                        metadataLoaded = true
                    )
                }
            }
            if (!changed) st else st.copy(queue = newQueue)
        }
    }

    private fun buildMediaItem(track: TrackItem): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title.ifBlank { track.displayName })
            .setArtist(track.artist.ifBlank { null })
            .setAlbumTitle(track.album.ifBlank { null })
            .build()
        val builder = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(Uri.fromFile(File(track.filePath)))
            .setMediaMetadata(metadata)
        if (track.isCueTrack) {
            val clipBuilder = MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(track.startMs.coerceAtLeast(0L))
            if (track.endMs != C.TIME_END_OF_SOURCE && track.endMs > track.startMs) {
                clipBuilder.setEndPositionMs(track.endMs)
            }
            builder.setClippingConfiguration(clipBuilder.build())
        }
        return builder.build()
    }

    private fun persistDefaultQueue(tracks: List<TrackItem>) {
        val snapshot = tracks.toList()
        scope.launch(persistDispatcher) {
            runCatching {
                repository.replaceTracks(JoyeeDatabaseHelper.DEFAULT_QUEUE_PLAYLIST_ID, snapshot)
            }.onFailure { err ->
                DebugLogger.w("DB", "Failed to persist default queue: ${err.message}")
            }
        }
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
                durationMs = mc.duration.coerceAtLeast(0L),
                currentIndex = mc.currentMediaItemIndex
            )
        }
        PlaybackStateHolder.updatePosition(mc.currentPosition)
    }

    private fun startProgressPolling() {
        progressJob?.cancel()
        progressJob = scope.launch {
            var tick = 0
            while (isActive) {
                val mc = controller
                if (mc != null && mc.mediaItemCount > 0) {
                    val pos = mc.currentPosition.coerceAtLeast(0L)
                    val dur = mc.duration.coerceAtLeast(0L)
                    PlaybackStateHolder.updatePosition(pos)
                    if (dur > 0 && PlaybackStateHolder.state.value.durationMs != dur) {
                        PlaybackStateHolder.update { it.copy(durationMs = dur) }
                    }
                    tick++
                    if (mc.isPlaying && tick % 12 == 0) {
                        preferences.savePlaybackResume(mc.currentMediaItemIndex, pos)
                    }
                }
                delay(250L)
            }
        }
    }
}
