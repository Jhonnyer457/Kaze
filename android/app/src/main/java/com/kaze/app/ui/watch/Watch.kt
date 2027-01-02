package com.kaze.app.ui.watch

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.kaze.app.data.Account
import com.kaze.app.data.Settings
import com.kaze.app.data.Side
import com.kaze.app.play.Now
import com.kaze.app.play.Play
import com.kaze.app.play.Playing
import com.kaze.app.ui.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun WatchPage() {
    val now by Play.now.collectAsState()
    val item = lastVideo(now)
    if (item == null) Box(Modifier.fillMaxSize().background(Ink.Back)) else WatchOf(item, now)
}

/** The video in the player, or the one just closed while the page still slides away. */
@Composable
private fun lastVideo(now: Now): Playing? {
    val last = remember { arrayOfNulls<Playing>(1) }
    now.item?.takeIf { it.side == Side.Tube }?.let { last[0] = it }
    return last[0]
}

private enum class Opened { About, Talk }

@Composable
private fun WatchOf(item: Playing, now: Now) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val who by Account.who.collectAsState()
    val held = remember(item.id, who) { Pages.of(item.id) }
    val captions = remember(item.id) { Captions(item.id) }
    val list = remember(item.id) { LazyListState() }
    var opened by remember(item.id) { mutableStateOf<Opened?>(null) }
    var gear by remember { mutableStateOf<GearPage?>(null) }
    val place = rememberPlace(true, 250)
    val cinema = rememberCinema(now.aspect > 1f)
    val ahead = remember(item.id) { LazyListState() }
    val crease = LocalCrease.current
    /** Standing like a small laptop, the picture keeps to the upper half even in full screen, unless asked to cover [whole]. */
    val stands by rememberUpdatedState(crease?.flat == true)
    var whole by remember { mutableStateOf(false) }
    LaunchedEffect(stands) { whole = false }
    val full = cinema.full && (!stands || whole)
    val pull = rememberPull()

    Loading(held, captions)
    BackHandler(full) { cinema.leave() }

    val acts = remember(captions) {
        StageActs(
            collapse = { Nav.playerOpen = false },
            full = { if (!cinema.full) { whole = stands; cinema.enter() } else if (stands && !whole) whole = true else cinema.leave() },
            gear = { gear = GearPage.All },
            captions = { scope.launch { if (captions.chosen != null) captions.choose(null) else { captions.turnOn(); if (captions.chosen == null && captions.trouble.isNotEmpty()) tell(context, captions.trouble) } } },
            pull = pull::by, pullEnd = { pull.settle(scope, it) },
        )
    }
    val below = remember(item.id) { BelowActs({ opened = Opened.About }, { opened = Opened.Talk }, { gear = GearPage.Speed }) }

    // The empty pointer input keeps touches from reaching the app behind the page.
    BoxWithConstraints(Modifier.fillMaxSize().offset { IntOffset(0, pull.at.roundToInt()) }.background(if (full) Color.Black else Ink.Back).pointerInput(Unit) {}) {
        SideEffect { pull.height = constraints.maxHeight.toFloat() }
        val top = if (full) 0.dp else WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val cut = with(LocalDensity.current) { watchCut(maxWidth, maxHeight, top, now.aspect, crease?.let { Bend(it.flat, it.from.toDp(), it.to.toDp()) }) }
        if (!full) Spacer(Modifier.fillMaxWidth().height(top).background(Color.Black))
        // One place for every layout, so that the picture never stops when the phone is folded.
        Stage(now, place, captions, full, acts, Modifier.zIndex(1f).padding(top = top).size(if (full) maxWidth else cut.wide, if (full) maxHeight else cut.tall).then(if (full) Modifier else Modifier.padding(horizontal = 8.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp)))) { FullActions(item, held.watch, now, below.speed) }
        if (!full) {
            Box(Modifier.padding(top = cut.under).width(cut.left).fillMaxHeight()) {
                Below(item, now, held, list, scope, below, withAhead = !cut.two)
                if (!cut.two) Panels(opened, item, held) { opened = null }
            }
            if (cut.two) Box(Modifier.padding(start = cut.right, top = if (cut.beside) top else cut.under).fillMaxSize()) {
                Ahead(held, ahead, scope)
                Panels(opened, item, held) { opened = null }
            }
        }
        Gear(gear, now, captions, scope) { gear = it }
    }
}

private class Bend(val flat: Boolean, val from: Dp, val to: Dp)

/** How the page is shared out: the picture is [wide] by [tall], what belongs to it starts at [under], and with [two] columns what comes next starts at [right], [beside] the picture or below it. */
private class Cut(val wide: Dp, val tall: Dp, val under: Dp, val two: Boolean, val beside: Boolean, val left: Dp, val right: Dp)

private fun watchCut(width: Dp, height: Dp, top: Dp, aspect: Float, bend: Bend?): Cut {
    val two = isRoomy(width, height)
    val stands = bend?.flat == true
    val book = bend?.takeIf { !it.flat && two }
    val beside = two && !stands && (book != null || width > height * 1.1f)
    val left = when { !two -> width; book != null -> book.from; beside -> width * 0.62f; else -> width * 0.54f }
    val wide = if (beside) left else width
    val tall = if (stands) bend.from - top else pictureHeight(wide, height - top, aspect)
    return Cut(wide, tall, if (stands) bend.to else top + tall, two, beside, left, book?.to ?: left)
}

/** 16:9 like YouTube, taller for tall videos, but never more than 60% of the page. */
private fun pictureHeight(width: Dp, height: Dp, aspect: Float): Dp = maxOf(width / aspect.coerceIn(0.2f, 5f), width * 9 / 16).coerceAtMost(height * 0.6f)

@Composable
private fun Loading(held: WatchHeld, captions: Captions) {
    LaunchedEffect(held) { held.load() }
    LaunchedEffect(captions) { captions.carryOver() }
    val autoplay by Settings.autoplay.flow.collectAsState()
    val ready = held.watch != null
    LaunchedEffect(held, ready, autoplay) { if (!autoplay) Onward.drop() else if (ready) Onward.offer(held.id, held.ahead.toList()) }
}

@Composable
private fun Panels(opened: Opened?, item: Playing, held: WatchHeld, onClose: () -> Unit) {
    // Remembered so there is something to draw while it slides away.
    var last by remember { mutableStateOf(Opened.About) }
    if (opened != null) SideEffect { last = opened }
    AnimatedVisibility(opened != null, Modifier.fillMaxSize(), slideInVertically(tween(260)) { it }, slideOutVertically(tween(220)) { it }) {
        when (opened ?: last) {
            Opened.About -> held.watch?.let { AboutPanel(it, it.video.title.ifEmpty { item.title }, onClose) }
            Opened.Talk -> held.talk?.let { TalkPanel(it, onClose) }
        }
    }
}

/** The page following the finger down to the mini player. */
@Stable
private class Pull(private val flingPx: Float) {
    var at by mutableFloatStateOf(0f); private set
    var height = 1f

    private var settling: Job? = null

    /** A new touch stops the way back that the last one started. */
    fun by(y: Float) { settling?.cancel(); at = (at + y).coerceAtLeast(0f) }
    fun settle(scope: CoroutineScope, speed: Float) { settling?.cancel(); settling = scope.launch { end(speed) } }
    fun back(scope: CoroutineScope) { settling?.cancel(); settling = scope.launch { animate(at, 0f) { v, _ -> at = v.coerceAtLeast(0f) } } }
    private suspend fun end(speed: Float) {
        if (at > height * 0.22f || (at > 0 && speed > flingPx)) { Nav.playerOpen = false; return }
        animate(at, 0f, speed.coerceAtMost(0f)) { v, _ -> at = v.coerceAtLeast(0f) }
    }
}

@Composable
private fun rememberPull(): Pull {
    val fling = with(LocalDensity.current) { 700.dp.toPx() }
    val pull = remember { Pull(fling) }
    // Opened again before it had slid away.
    LaunchedEffect(Nav.playerOpen) { if (Nav.playerOpen && pull.at > 0f) pull.back(this) }
    return pull
}

@Composable
fun TubeMini(modifier: Modifier = Modifier) {
    val now by Play.now.collectAsState()
    val item = now.item?.takeIf { it.side == Side.Tube } ?: return
    val scope = rememberCoroutineScope()
    val place = rememberPlace(!Nav.playerOpen, 500)
    val far = with(LocalDensity.current) { 28.dp.toPx() }
    var drag by remember { mutableFloatStateOf(0f) }
    var settling by remember { mutableStateOf<Job?>(null) }
    val slide = rememberDraggableState { settling?.cancel(); drag += it }
    // Autoplay can be switched off in the settings, where the watch page is not open to notice.
    val autoplay by Settings.autoplay.flow.collectAsState()
    LaunchedEffect(autoplay, Nav.playerOpen) { if (!autoplay && !Nav.playerOpen) Onward.drop() }
    Row(
        modifier.offset { IntOffset(0, drag.coerceAtLeast(0f).roundToInt()) }.heightIn(min = 64.dp)
            .drawWithContent { drawContent(); redLine(place, now.durationMs) }
            .draggable(slide, Orientation.Vertical, onDragStopped = { speed ->
                when {
                    drag > far || (drag > 0 && speed > 1500) -> Play.close()
                    else -> { if (drag < -far) Nav.playerOpen = true; settling = scope.launch { animate(drag, 0f) { v, _ -> drag = v } } }
                }
            })
            .clickable(onClickLabel = "Open the video", role = Role.Button) { Nav.playerOpen = true },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Picture(now, RANK_MINI, Modifier.size(114.dp, 64.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp), Arrangement.spacedBy(1.dp)) {
            Text(item.title, style = Type.Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (now.trouble.isNotEmpty()) Text(now.trouble, style = Type.Small, color = Ink.Bright, maxLines = 1, overflow = TextOverflow.Ellipsis)
            else if (item.by.isNotEmpty()) Text(item.by, style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (now.waiting) Box(Modifier.size(48.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), Ink.Text, 2.dp) }
        else Tap(if (now.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (now.playing) "Pausar" else "Reproducir", size = 28.dp) { Play.toggle() }
        Tap(Icons.Rounded.Close, "Close the video") { Play.close() }
    }
}

internal fun DrawScope.redLine(place: Place, durationMs: Long) {
    if (durationMs <= 0) return
    val thick = 2.dp.toPx()
    val y = size.height - thick
    drawRect(Color.White.copy(alpha = 0.22f), Offset(0f, y), Size(size.width, thick))
    drawRect(Ink.Blood, Offset(0f, y), Size(size.width * (place.at.toFloat() / durationMs).coerceIn(0f, 1f), thick))
}

/** Only the moving picture, for the picture-in-picture window. */
@Composable
fun BarePicture(modifier: Modifier = Modifier) {
    val now by Play.now.collectAsState()
    Picture(now, RANK_BARE, modifier)
}
