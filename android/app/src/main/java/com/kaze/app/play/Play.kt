package com.kaze.app.play

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.kaze.app.data.Keep
import com.kaze.app.data.Settings
import com.kaze.app.data.Side
import com.kaze.app.data.YouTube
import com.kaze.app.engine.Track
import com.kaze.app.engine.Trouble
import com.kaze.app.engine.Video
import com.kaze.app.engine.VideoKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch

/** The thing in the player, a song or a video. */
data class Playing(val side: Side, val id: String, val title: String, val by: String, val art: String, val byId: String = "", val album: String = "", val durationMs: Long = 0, val short: Boolean = false) {
    val track get() = Track(id, title, by, album, durationMs, art)
    val video get() = Video(id, if (short) VideoKind.Short else VideoKind.Video, title = title, by = by, byId = byId)
}

data class Now(
    val item: Playing? = null, val queue: List<Playing> = emptyList(), val index: Int = 0,
    val playing: Boolean = false, val waiting: Boolean = false, val durationMs: Long = 0,
    val shuffle: Boolean = false, val repeat: Int = Player.REPEAT_MODE_OFF, val speed: Float = 1f,
    val aspect: Float = 16f / 9f, val pictureOff: Boolean = false, val live: Boolean = false, val trouble: String = "",
)

/** All playback goes through here. Call from the main thread. Each side keeps its own queue and place; only one side plays. */
object Play {
    private class Session(val items: List<Playing>, val index: Int, val atMs: Long, val speed: Float, val shuffle: Boolean, val repeat: Int)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val nowIs = MutableStateFlow(Now())
    val now: StateFlow<Now> = nowIs
    private val controllerNow = MutableStateFlow<MediaController?>(null)
    /** The Media3 player, for a video surface. */
    val player: StateFlow<Player?> = controllerNow
    private val kept = mutableMapOf<Side, Session>()
    private var follow: Job? = null
    private var connecting: Job? = null
    /** A press that came before the player was ready; done once it is. */
    private var waiting: (() -> Unit)? = null
    /** False once the app is left. */
    @Volatile var inSight = true

    fun connect(context: Context) {
        if (controllerNow.value?.isConnected == true || connecting?.isActive == true) return
        val app = context.applicationContext
        connecting = scope.launch {
            val c = try {
                MediaController.Builder(app, SessionToken(app, ComponentName(app, PlayerService::class.java)))
                    .setListener(object : MediaController.Listener { override fun onDisconnected(controller: MediaController) { controllerNow.value = null; nowIs.value = Now() } })
                    .buildAsync().await()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { return@launch }
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = look(player)
                override fun onMediaItemTransition(item: MediaItem?, reason: Int) { item?.let { remember(it.playing()); topUp(c) } }
                override fun onPlayerError(error: PlaybackException) = look(c)
            })
            controllerNow.value = c
            picture(C.TRACK_TYPE_VIDEO !in c.trackSelectionParameters.disabledTrackTypes)
            look(c)
            waiting?.let { waiting = null; it() }
        }
    }

    private fun remember(p: Playing) { if (nowIs.value.playing || controllerNow.value?.playWhenReady == true) { if (p.side == Side.Music) Keep.heardSong(p.track.copy(cover = Saves.find(Side.Music, p.id)?.art ?: p.art)) else if (p.title.isNotEmpty()) Keep.sawVideo(p.video) } }

    private fun look(p: Player) {
        val queue = List(p.mediaItemCount) { p.getMediaItemAt(it).playing() }
        val size: VideoSize = p.videoSize
        nowIs.value = Now(
            queue.getOrNull(p.currentMediaItemIndex), queue, p.currentMediaItemIndex, p.isPlaying,
            p.playWhenReady && p.playbackState == Player.STATE_BUFFERING, lengthOf(p) ?: queue.getOrNull(p.currentMediaItemIndex)?.durationMs ?: 0,
            p.shuffleModeEnabled, p.repeatMode, p.playbackParameters.speed,
            if (size.width > 0 && size.height > 0) size.width * size.pixelWidthHeightRatio / size.height else nowIs.value.aspect,
            C.TRACK_TYPE_VIDEO in p.trackSelectionParameters.disabledTrackTypes, p.isCurrentMediaItemLive, p.playerError?.let { why(it) }.orEmpty(),
        )
    }

    /** 0 for a live stream that keeps only its last moments: there is nothing to wind back to. */
    private fun lengthOf(p: Player) = p.duration.takeIf { it != C.TIME_UNSET }?.let { if (p.isCurrentMediaItemLive && it < 120_000) 0 else it }

    private fun why(e: PlaybackException): String {
        var c: Throwable? = e
        while (c != null) { if (c is Trouble) return c.message.orEmpty(); c = c.cause }
        return if (e.errorCode in 2000..2999) "No connection to YouTube" else "This would not play"
    }

    val positionMs: Long get() = controllerNow.value?.currentPosition ?: 0
    /** How far a live stream is behind what is on now. */
    val behindMs: Long get() = controllerNow.value?.run { if (isCurrentMediaItemLive && duration != C.TIME_UNSET) duration - currentPosition else 0 } ?: 0
    /** Back to what is on now. */
    fun toLive() { controllerNow.value?.run { seekToDefaultPosition(); resume(this) } }
    val bufferedMs: Long get() = controllerNow.value?.bufferedPosition ?: 0

    fun songs(all: List<Track>, start: Int = 0) {
        if (start in all.indices) load(all.map { it.asPlaying() }, start)
    }

    /** One song, then songs like it. */
    fun song(t: Track) = songs(listOf(t))

    /** Near the end of the songs, goes on with songs like the last one. */
    private fun topUp(c: Player) {
        val last = c.mediaItemCount - 1
        if (last < 0 || c.currentMediaItemIndex < last || c.repeatMode != Player.REPEAT_MODE_OFF || !Settings.autoplay.value) return
        val p = c.getMediaItemAt(last).playing()
        if (p.side == Side.Music) keepGoing(p.track)
    }

    private fun keepGoing(t: Track) {
        follow?.cancel()
        follow = scope.launch {
            val more = try { YouTube.radio(t.id) } catch (e: CancellationException) { throw e } catch (e: Exception) { return@launch }
            val have = nowIs.value.queue
            if (have.lastOrNull()?.id == t.id) add(more.filter { x -> have.none { it.id == x.id } }.map { it.asPlaying() })
        }
    }

    fun video(v: Video, atMs: Long = 0) = load(listOf(v.asPlaying()), 0, atMs)
    fun videos(all: List<Video>, start: Int) = load(all.map { it.asPlaying() }, start)
    /** Shorts go round until the next one is asked for. */
    fun shorts(all: List<Video>, start: Int) = load(all.map { it.asPlaying().copy(short = true) }, start)
    /** Makes the player's queue the same as [all] by adding what it lacks at the end. False when it holds something else. */
    fun lineUp(all: List<Video>): Boolean {
        val c = controllerNow.value ?: return false
        val n = c.mediaItemCount
        if (n == 0 || n > all.size || c.currentMediaItem?.playing()?.short != true) return false
        if ((0 until n).any { c.getMediaItemAt(it).playing().id != all[it].id }) return false
        if (n < all.size) c.addMediaItems(all.drop(n).map { it.asPlaying().copy(short = true).item() })
        return true
    }
    /** Asked of the player itself, because [now] follows a moment later. */
    fun closeShort() { if (controllerNow.value?.currentMediaItem?.playing()?.short == true) close() }
    /** What autoplay goes on with, added when the current video is the last one. */
    fun ahead(id: String, next: List<Video>) {
        val c = controllerNow.value ?: return
        val n = nowIs.value
        if (n.item?.id != id || n.index != n.queue.lastIndex || !Settings.autoplay.value) return
        c.addMediaItems(next.filter { it.id != id }.take(12).map { it.asPlaying().item() })
    }

    private fun Video.asPlaying() = Playing(Side.Tube, id, title, by, still, byId)

    private fun load(all: List<Playing>, start: Int, atMs: Long = 0) {
        val c = controllerNow.value ?: run { waiting = { load(all, start, atMs) }; return }
        follow?.cancel()
        picture(true)
        if (all[start].short) c.repeatMode = Player.REPEAT_MODE_ONE else if (nowIs.value.item?.short == true || c.currentMediaItem?.playing()?.short == true) c.repeatMode = Player.REPEAT_MODE_OFF
        c.setMediaItems(all.map { it.item() }, start, atMs)
        c.prepare(); c.play()
    }

    private fun add(more: List<Playing>) { controllerNow.value?.addMediaItems(more.map { it.item() }) }
    fun addNext(t: Track) { controllerNow.value?.run { addMediaItem(if (mediaItemCount == 0) 0 else currentMediaItemIndex + 1, t.asPlaying().item()) } }
    fun addLast(t: Track) = add(listOf(t.asPlaying()))
    private fun Track.asPlaying() = Playing(Side.Music, id, title, artist, coverAt(720), album = album, durationMs = durationMs)

    fun toggle() { controllerNow.value?.run { if (playWhenReady && playbackState != Player.STATE_ENDED && playerError == null) pause() else resume(this) } }
    fun pause() { controllerNow.value?.pause() }
    private fun resume(c: Player) {
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
        if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition()
        c.play()
    }
    fun next() { controllerNow.value?.run { seekToNextMediaItem(); resume(this) } }
    fun previous() { controllerNow.value?.run { seekToPrevious(); resume(this) } }
    fun jump(index: Int) { controllerNow.value?.run { seekTo(index, 0); resume(this) } }
    /** Plays the one at [index] and leaves it alone if it is already the one. Asks the player itself, because [now] follows a moment later. */
    fun show(index: Int) { controllerNow.value?.run { if (currentMediaItemIndex != index) seekTo(index, 0); resume(this) } }
    fun remove(index: Int) { controllerNow.value?.removeMediaItem(index) }
    fun move(from: Int, to: Int) { controllerNow.value?.moveMediaItem(from, to) }
    fun seek(ms: Long) { controllerNow.value?.seekTo(ms.coerceAtLeast(0)) }
    fun skip(ms: Long) = seek((positionMs + ms).coerceAtMost(nowIs.value.durationMs))
    fun speed(x: Float) { controllerNow.value?.setPlaybackSpeed(x) }
    fun shuffle(on: Boolean) { controllerNow.value?.shuffleModeEnabled = on }
    fun repeat(mode: Int) { controllerNow.value?.repeatMode = mode }
    fun close() { controllerNow.value?.run { if (currentMediaItem?.playing()?.short == true) repeatMode = Player.REPEAT_MODE_OFF; stop(); clearMediaItems() } }

    /** False keeps a video's sound and stops loading its picture. */
    fun picture(on: Boolean) {
        val c = controllerNow.value ?: return
        c.trackSelectionParameters = c.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !on).setMaxVideoSize(Int.MAX_VALUE, Settings.tallest.value).build()
    }

    /** Sets the tallest picture and carries on from the same place. */
    fun quality(tallest: Int) {
        Settings.tallest.set(tallest)
        // A live stream holds all its sizes at once.
        if (nowIs.value.live) return picture(!nowIs.value.pictureOff)
        kept[Side.Tube]?.items?.forEach { Reels.forget(it.id) }
        val c = controllerNow.value ?: return
        val n = nowIs.value
        if (n.item?.side != Side.Tube) return
        n.queue.forEach { Reels.forget(it.id) }
        val at = c.currentPosition; val was = c.playWhenReady
        picture(!n.pictureOff)
        c.setMediaItems(n.queue.map { it.item() }, n.index, at)
        c.prepare(); c.playWhenReady = was
    }

    /** Puts away one side's queue and brings back the other's, paused at its place. */
    fun swap(to: Side) {
        val c = controllerNow.value ?: return
        val n = nowIs.value
        if (n.item?.side == to) return
        n.item?.let { kept[it.side] = Session(n.queue, n.index, c.currentPosition, n.speed, n.shuffle, n.repeat) }
        follow?.cancel(); c.pause(); c.stop(); c.clearMediaItems()
        val old = kept.remove(to)
        c.setPlaybackSpeed(old?.speed ?: 1f); c.shuffleModeEnabled = old?.shuffle ?: false; c.repeatMode = old?.repeat ?: Player.REPEAT_MODE_OFF
        if (old != null) { picture(true); c.setMediaItems(old.items.map { p -> p.item() }, old.index, old.atMs) }
    }

    private fun Playing.item(): MediaItem {
        val more = Bundle().apply { putString("by_id", byId); putLong("ms", durationMs); putBoolean("short", short) }
        val about = MediaMetadata.Builder().setTitle(title).setArtist(by).setAlbumTitle(album).setArtworkUri(Uri.parse(art)).setExtras(more)
            .setMediaType(if (side == Side.Music) MediaMetadata.MEDIA_TYPE_MUSIC else MediaMetadata.MEDIA_TYPE_VIDEO).build()
        return MediaItem.Builder().setMediaId((if (side == Side.Music) "song:" else "video:") + id).setMediaMetadata(about).build()
    }

    private fun MediaItem.playing() = Playing(
        if (mediaId.startsWith("song:")) Side.Music else Side.Tube, mediaId.substringAfter(':'), mediaMetadata.title?.toString().orEmpty(), mediaMetadata.artist?.toString().orEmpty(),
        mediaMetadata.artworkUri?.toString().orEmpty(), mediaMetadata.extras?.getString("by_id").orEmpty(), mediaMetadata.albumTitle?.toString().orEmpty(), mediaMetadata.extras?.getLong("ms") ?: 0, mediaMetadata.extras?.getBoolean("short") == true,
    )
}
