package com.helldante.app.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.helldante.app.data.PlayEvent
import com.helldante.app.data.SavedQueue
import com.helldante.app.data.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.content.ContentUris

/**
 * Thin, state-backed wrapper around a Media3 MediaController.
 * The queue is always the real play order; shuffle physically reorders the upcoming items,
 * so "play next", the mini-player pager and the queue sheet always agree with what plays.
 */
class PlayerController(
    private val ctx: Context,
    private val scope: CoroutineScope,
    private val resolve: (String) -> Song?,
) {
    private var mc: MediaController? = null

    var connected by mutableStateOf(false); private set
    var isPlaying by mutableStateOf(false); private set
    var wantsPlay by mutableStateOf(false); private set
    var currentKey by mutableStateOf<String?>(null); private set
    var queueKeys by mutableStateOf<List<String>>(emptyList()); private set
    var queueIndex by mutableIntStateOf(-1); private set
    var positionMs by mutableLongStateOf(0L); private set
    var durationMs by mutableLongStateOf(0L); private set
    var shuffle by mutableStateOf(false); private set
    var repeat by mutableIntStateOf(Player.REPEAT_MODE_OFF); private set
    var speed by mutableStateOf(1f); private set

    var onConnected: (() -> Unit)? = null
    var onStarted: ((String) -> Unit)? = null
    var onCounted: ((String) -> Unit)? = null
    var onMessage: ((String) -> Unit)? = null
    var onListenSeconds: (() -> Unit)? = null
    var onSnapshot: ((SavedQueue) -> Unit)? = null
    var onSession: ((PlayEvent) -> Unit)? = null

    private var origIndex: Map<String, Int> = emptyMap()
    private var countedKey: String? = null
    private var errorStreak = 0
    private var sessionKey: String? = null
    private var sessionDur = 0L
    private var listenAcc = 0L

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            this@PlayerController.isPlaying = isPlaying
            mc?.let { positionMs = it.currentPosition }
            snapshot()
        }
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { wantsPlay = playWhenReady }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val c = mc ?: return
            flushSession(reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
            currentKey = mediaItem?.mediaId
            queueIndex = c.currentMediaItemIndex
            countedKey = null
            positionMs = 0
            durationMs = Math.max(0L, c.duration.takeIf { it > 0 } ?: resolve(mediaItem?.mediaId ?: "")?.durationMs ?: 0L)
            sessionKey = mediaItem?.mediaId
            sessionDur = durationMs
            listenAcc = 0L
            mediaItem?.mediaId?.let { onStarted?.invoke(it) }
            errorStreak = 0
            snapshot()
        }
        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) { syncQueue() }
        override fun onPlaybackStateChanged(state: Int) {
            val c = mc ?: return
            if (c.duration > 0) durationMs = c.duration
            wantsPlay = c.playWhenReady
        }
        override fun onRepeatModeChanged(repeatMode: Int) { repeat = repeatMode }
        override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) { speed = playbackParameters.speed }
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int
        ) { positionMs = newPosition.positionMs }
        override fun onPlayerError(error: PlaybackException) {
            val c = mc ?: return
            val title = currentKey?.let(resolve)?.title ?: "this file"
            onMessage?.invoke("Can't play $title")
            errorStreak++
            if (errorStreak < 4 && c.hasNextMediaItem()) { c.seekToNextMediaItem(); c.prepare(); c.play() }
        }
    }

    fun connect() {
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val f = MediaController.Builder(ctx, token).buildAsync()
        f.addListener({
            try {
                val c = f.get()
                mc = c
                c.addListener(listener)
                wantsPlay = c.playWhenReady; isPlaying = c.isPlaying
                repeat = c.repeatMode; speed = c.playbackParameters.speed
                currentKey = c.currentMediaItem?.mediaId
                queueIndex = c.currentMediaItemIndex
                positionMs = c.currentPosition
                durationMs = c.duration.takeIf { it > 0 } ?: 0L
                sessionKey = currentKey; sessionDur = durationMs; listenAcc = 0L
                syncQueue()
                connected = true
                startTicker()
                onConnected?.invoke()
            } catch (_: Exception) {}
        }, ContextCompat.getMainExecutor(ctx))
    }

    private fun startTicker() {
        scope.launch {
            var tick = 0
            var lastTick = SystemClock.elapsedRealtime()
            while (true) {
                val nowTick = SystemClock.elapsedRealtime()
                val dt = nowTick - lastTick
                lastTick = nowTick
                val c = mc
                if (c != null && isPlaying) {
                    if (dt in 1L..1500L) listenAcc += dt
                    positionMs = c.currentPosition
                    if (c.duration > 0) durationMs = c.duration
                    val k = currentKey
                    if (k != null && k != countedKey && positionMs >= Math.min(30_000L, durationMs / 2)) {
                        countedKey = k; onCounted?.invoke(k)
                    }
                    tick++
                    if (tick % 20 == 0) onListenSeconds?.invoke()   // every ~5 s
                    if (tick % 60 == 0) snapshot()
                    delay(250)
                } else delay(600)
            }
        }
    }

    /** Closes the current listening session and reports it. Sessions shorter than 1.5 s are ignored. */
    private fun flushSession(natural: Boolean) {
        val k = sessionKey ?: return
        val listened = listenAcc
        val dur = sessionDur
        sessionKey = null
        listenAcc = 0L
        if (listened < 1500L) return
        val done = natural || (dur > 0L && listened >= dur * 85L / 100L)
        onSession?.invoke(PlayEvent(System.currentTimeMillis(), k, listened, dur, done))
    }

    private fun syncQueue() {
        val c = mc ?: return
        queueKeys = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }
        queueIndex = c.currentMediaItemIndex
    }

    fun snapshot() {
        val c = mc ?: return
        if (c.mediaItemCount == 0) return
        onSnapshot?.invoke(SavedQueue(queueKeys, c.currentMediaItemIndex, c.currentPosition))
    }

    private fun item(s: Song): MediaItem = MediaItem.Builder()
        .setMediaId(s.key)
        .setUri(s.uri)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(s.title).setArtist(s.artist).setAlbumTitle(s.album)
                .setArtworkUri(ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), s.albumId))
                .build()
        ).build()

    fun play(list: List<Song>, start: Int, shuffled: Boolean = shuffle) {
        val c = mc ?: return
        if (list.isEmpty()) return
        val st = start.coerceIn(0, list.lastIndex)
        origIndex = list.withIndex().associate { it.value.key to it.index }
        val ordered = if (shuffled) listOf(list[st]) + list.filterIndexed { i, _ -> i != st }.shuffled() else list
        c.setMediaItems(ordered.map(::item), if (shuffled) 0 else st, 0L)
        shuffle = shuffled
        c.setPlaybackSpeed(speed)
        c.prepare(); c.play()
    }

    fun shuffleAll(list: List<Song>) { if (list.isNotEmpty()) play(list, (0..list.lastIndex).random(), true) }

    /** Restore a saved queue paused, without starting playback. */
    fun restore(keys: List<String>, index: Int, pos: Long) {
        val c = mc ?: return
        if (c.mediaItemCount > 0) return
        val songs = keys.mapNotNull(resolve)
        if (songs.isEmpty()) return
        val currentKey = keys.getOrNull(index)
        val idx = songs.indexOfFirst { it.key == currentKey }.takeIf { it >= 0 } ?: 0
        c.setMediaItems(songs.map(::item), idx, pos)
        c.prepare()
    }

    fun toggleShuffle() {
        val c = mc ?: return
        shuffle = !shuffle
        val idx = c.currentMediaItemIndex; val n = c.mediaItemCount
        if (idx + 1 < n) {
            val up = (idx + 1 until n).map { c.getMediaItemAt(it) }
            val newUp = if (shuffle) up.shuffled() else up.sortedBy { origIndex[it.mediaId] ?: Int.MAX_VALUE }
            c.removeMediaItems(idx + 1, n)
            c.addMediaItems(newUp)
        }
    }

    fun playNext(songs: List<Song>) {
        val c = mc ?: return
        if (c.mediaItemCount == 0) { play(songs, 0, false); return }
        c.addMediaItems(c.currentMediaItemIndex + 1, songs.map(::item))
    }

    fun enqueue(songs: List<Song>) {
        val c = mc ?: return
        if (c.mediaItemCount == 0) { play(songs, 0, false); return }
        c.addMediaItems(songs.map(::item))
    }

    fun removeAt(i: Int) { mc?.removeMediaItem(i) }
    fun clearUpcoming() { mc?.let { if (it.currentMediaItemIndex + 1 < it.mediaItemCount) it.removeMediaItems(it.currentMediaItemIndex + 1, it.mediaItemCount) } }
    fun skipTo(i: Int) { mc?.let { if (i in 0 until it.mediaItemCount) { it.seekTo(i, 0L); it.play() } } }

    fun toggle() {
        val c = mc ?: return
        if (c.playWhenReady && c.playbackState != Player.STATE_ENDED) c.pause()
        else { if (c.playbackState == Player.STATE_ENDED) c.seekTo(0); c.play() }
    }
    fun pause() { mc?.pause() }
    fun next() { mc?.seekToNextMediaItem() }
    fun prev() { mc?.let { if (it.currentPosition > 3000 || !it.hasPreviousMediaItem()) it.seekTo(0) else it.seekToPreviousMediaItem() } }
    fun seekTo(ms: Long) { mc?.let { it.seekTo(ms.coerceIn(0, Math.max(0L, durationMs))); positionMs = ms } }
    fun seekBy(delta: Long) { mc?.let { seekTo(it.currentPosition + delta) } }
    fun cycleRepeat() {
        val c = mc ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }
    fun setSpeed(s: Float) { mc?.setPlaybackSpeed(s); speed = s }
    fun stop() { mc?.let { it.pause(); it.seekTo(0) } }
    fun release() { mc?.release(); mc = null }
}
