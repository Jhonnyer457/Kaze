package com.kaze.app.ui.watch

import android.graphics.Rect
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.kaze.app.play.Now
import com.kaze.app.play.Pip
import com.kaze.app.play.Play
import com.kaze.app.ui.Art
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Which view the video is drawn on. The highest [Claim.rank] wins, then the newest; when it leaves, the one below gets the video back. */
private object Screens {
    private class Claim(val player: Player, val view: View, val rank: Int)
    private val claims = ArrayList<Claim>()

    fun take(player: Player, view: View, rank: Int) {
        val claim = Claim(player, view, rank)
        claims.add(claims.indexOfLast { it.rank <= rank } + 1, claim)
        if (claims.last() === claim) show(claim)
    }

    fun leave(view: View) {
        val at = claims.indexOfLast { it.view === view }
        if (at < 0) return
        val wasShown = at == claims.lastIndex
        val gone = claims.removeAt(at)
        if (!wasShown) return
        when (val v = gone.view) { is SurfaceView -> gone.player.clearVideoSurfaceView(v); is TextureView -> gone.player.clearVideoTextureView(v) }
        claims.lastOrNull()?.let { show(it) }
    }

    private fun show(c: Claim) { when (val v = c.view) { is SurfaceView -> c.player.setVideoSurfaceView(v); is TextureView -> c.player.setVideoTextureView(v) } }
}

internal const val RANK_MINI = 0
internal const val RANK_PAGE = 1
internal const val RANK_BARE = 2

/** The video on black in its own shape, or with [fill] cut to the whole place when it is about as tall, with its still on top until there is something to see. */
@Composable
internal fun Picture(now: Now, rank: Int, modifier: Modifier = Modifier, fill: Boolean = false, onLast: ((ImageBitmap) -> Unit)? = null, cover: (@Composable () -> Unit)? = null) {
    val player by Play.player.collectAsState()
    val context = LocalContext.current
    val view = remember { if (rank == RANK_MINI || fill) TextureView(context) else SurfaceView(context) }
    val hidden = isCovered(player, now)
    val covered = rememberUpdatedState(hidden)
    DisposableEffect(player, view) {
        player?.let { Screens.take(it, view, rank) }
        onDispose {
            if (onLast != null && view is TextureView && view.isAvailable && !covered.value && view.width > 0) runCatching { view.getBitmap(view.width / 2, view.height / 2) }.getOrNull()?.let { onLast(it.asImageBitmap()) }
            Screens.leave(view)
        }
    }
    Box(modifier.background(if (cover == null) Color.Black else Color.Transparent), Alignment.Center) {
        AndroidView({ view }, (if (fill && now.aspect < 0.7f) Modifier.filling(now.aspect) else Modifier.aspectRatio(now.aspect.coerceIn(0.2f, 5f))).onGloballyPositioned { if (rank != RANK_BARE) Pip.frame = it.boundsInWindow().run { Rect(left.toInt(), top.toInt(), right.toInt(), bottom.toInt()) } }) { it.keepScreenOn = (now.playing || now.waiting) && !now.pictureOff }
        if (hidden || now.pictureOff) if (cover != null) cover() else now.item?.let { Art(it.art, Modifier.fillMaxSize().background(Color.Black), RectangleShape, ContentScale.Fit) }
    }
}

/** As large as it must be to leave no edge free. */
private fun Modifier.filling(aspect: Float) = layout { it, room ->
    val wide = maxOf(room.maxWidth, (room.maxHeight * aspect).roundToInt())
    val placed = it.measure(Constraints.fixed(wide, maxOf(room.maxHeight, (wide / aspect).roundToInt())))
    layout(room.maxWidth, room.maxHeight) { placed.place((room.maxWidth - placed.width) / 2, (room.maxHeight - placed.height) / 2) }
}

/** True until the first frame of the current video is on the screen. */
@Composable
private fun isCovered(player: Player?, now: Now): Boolean {
    var covered by remember(player) { mutableStateOf(true) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() { covered = false }
            override fun onMediaItemTransition(item: MediaItem?, reason: Int) { if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) covered = true }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    // The first frame may have been told before this listened, so a playing video uncovers itself anyway.
    LaunchedEffect(now.playing, now.item?.id, player, now.pictureOff) {
        if (now.pictureOff) covered = true else if (now.playing) { delay(if (covered) 1500 else 500); covered = false }
    }
    return covered
}

/** Where playback is. Read it in draw or in a tiny leaf only: it changes several times a second. */
@Stable
internal class Place {
    var at by mutableLongStateOf(0L)
    var loaded by mutableLongStateOf(0L)
    fun look() { at = Play.positionMs; loaded = Play.bufferedMs }
}

/** Follows the position while [on] and the app is in sight. */
@Composable
internal fun rememberPlace(on: Boolean, oftenMs: Long): Place {
    val place = remember { Place() }
    val life = LocalLifecycleOwner.current
    LaunchedEffect(on, life) {
        if (on) life.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { place.look(); delay(oftenMs) } }
    }
    return place
}
