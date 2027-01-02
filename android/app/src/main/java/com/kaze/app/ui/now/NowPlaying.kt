package com.kaze.app.ui.now

import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.kaze.app.data.Settings
import com.kaze.app.data.Side
import com.kaze.app.play.Now
import com.kaze.app.play.Play
import com.kaze.app.play.Playing
import com.kaze.app.play.Sound
import com.kaze.app.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The player as it was with its last song, so a page sliding away never goes blank. */
@Composable
private fun lastMusic(): Now? {
    val now by Play.now.collectAsState()
    val last = remember { arrayOfNulls<Now>(1) }
    if (now.item?.side == Side.Music) last[0] = now
    return last[0]
}

/** The disc page. */
@Composable
fun NowPage() {
    val now = lastMusic() ?: return
    val item = now.item ?: return
    val tint = coverTint(item.track)
    val sheet = remember { SheetPlace() }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    sheet.top = WindowInsets.statusBars.getTop(density).toFloat()
    // Where there is room the queue and the words stand beside the disc, and need no sheet.
    val two = windowSize().let { isRoomy(it.width, it.height) }
    LaunchedEffect(two) { if (two && sheet.tab != null) sheet.close() }

    val pull = rememberPull()
    // The page was opened again before it had slid away.
    LaunchedEffect(Nav.playerOpen) { if (Nav.playerOpen && pull.far > 0f) pull.back() }
    val drag = Modifier.draggable(
        rememberDraggableState { pull.by(it) }, Orientation.Vertical,
        onDragStopped = { speed ->
            val far = with(density) { pull.far.toDp() }
            if (far > 150.dp || (far > 24.dp && speed > 1400f)) Nav.playerOpen = false // The page slides on from where the finger left it.
            else {
                if (!two && (far < (-56).dp || (far < (-16).dp && speed < -1400f))) scope.launch { sheet.open(SheetTab.Next) }
                pull.back()
            }
        },
    )
    Box(Modifier.fillMaxSize().onSizeChanged { sheet.resize(it.height.toFloat()) }) {
        Box(Modifier.fillMaxSize().graphicsLayer { translationY = pull.far.coerceAtLeast(0f) }.then(drag).drawBehind { backdrop(tint.value) }) {
            Whole(now, item, tint, sheet) { tab, whole -> scope.launch { sheet.open(tab, whole) } }
        }
        if (sheet.tab != null) NowSheet(now, item, sheet)
    }
    BackHandler(sheet.tab != null) { scope.launch { sheet.close() } }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.backdrop(tint: Color) {
    drawRect(Ink.Back)
    drawRect(Brush.verticalGradient(0f to lerp(Ink.Back, tint, 0.26f), 0.45f to lerp(Ink.Back, tint, 0.12f), 0.85f to Ink.Back))
}

@Composable
private fun Whole(now: Now, item: Playing, tint: State<Color>, sheet: SheetPlace, onTab: (SheetTab, Boolean) -> Unit) {
    val stage = rememberStage(now, sheet)
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        val high = maxHeight
        val whole = maxWidth
        val two = windowSize().let { isRoomy(it.width, it.height) }
        val crease = LocalCrease.current
        val edges = WindowInsets.safeDrawing
        val density = LocalDensity.current
        if (crease?.flat == true) Column(Modifier.fillMaxSize()) {
            // Standing like a small laptop: the disc on the upper half, what the fingers need on the lower.
            Column(Modifier.fillMaxWidth().height(with(density) { (crease.from - edges.getTop(density)).coerceAtLeast(0).toDp() })) {
                Box(Modifier.zIndex(1f)) { TopRow(now, item) { Nav.playerOpen = false } }
                Turntable(now, item, stage, tint, Modifier.weight(1f).fillMaxWidth()) { w, h -> minOf(w * 0.62f, h * 0.86f) }
            }
            Spacer(Modifier.height(with(density) { (crease.to - crease.from).toDp() }))
            Row(Modifier.weight(1f).zIndex(1f)) {
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), Arrangement.Center) {
                    Controls(now, item)
                    if (!two) Tabs { onTab(it, true) }
                }
                if (two) SidePart(now, item, Modifier.weight(1f))
            }
        } else if (two) Row(Modifier.fillMaxSize()) {
            val left = if (crease != null) with(density) { (crease.from - edges.getLeft(density, LocalLayoutDirection.current)).toDp() } else whole * 0.52f
            val gap = if (crease != null) with(density) { (crease.to - crease.from).toDp() } else 0.dp
            Column(Modifier.width(left).fillMaxHeight()) {
                Box(Modifier.zIndex(1f)) { TopRow(now, item) { Nav.playerOpen = false } }
                Turntable(now, item, stage, tint, Modifier.weight(1f).fillMaxWidth()) { w, h -> minOf(w * 0.62f, h * 0.86f) }
                Box(Modifier.zIndex(1f)) { Controls(now, item) }
                Spacer(Modifier.height(20.dp))
            }
            SidePart(now, item, Modifier.padding(start = gap).weight(1f).zIndex(1f))
        } else if (maxWidth > maxHeight) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Turntable(now, item, stage, tint, Modifier.weight(1f).fillMaxHeight()) { w, h -> minOf(w * 0.62f, h * 0.70f) }
            Column(Modifier.weight(1f).heightIn(max = high).verticalScroll(rememberScrollState()).zIndex(1f)) {
                TopRow(now, item) { Nav.playerOpen = false }
                Controls(now, item)
                Tabs { onTab(it, true) }
            }
        } else Column(Modifier.fillMaxSize()) {
            Box(Modifier.zIndex(1f)) { TopRow(now, item) { Nav.playerOpen = false } }
            Turntable(now, item, stage, tint, Modifier.weight(1f).fillMaxWidth()) { w, h -> minOf(w * 0.62f, h * 0.86f) }
            Box(Modifier.zIndex(1f)) { Controls(now, item) }
            Spacer(Modifier.height(if (high > 640.dp) 20.dp else 2.dp))
            Tabs { onTab(it, false) }
        }
    }
}

@Composable
private fun Turntable(now: Now, item: Playing, stage: PlacedStage, tint: State<Color>, modifier: Modifier, size: (Dp, Dp) -> Dp) {
    val waves by Settings.waves.flow.collectAsState()
    BoxWithConstraints(modifier, Alignment.Center) {
        val wide = size(maxWidth, maxHeight)
        // Too little room for a disc worth looking at, for example with very large text.
        if (wide < 72.dp) return@BoxWithConstraints
        val radius = with(LocalDensity.current) { wide.toPx() / 2 }
        SideEffect { stage.radius = radius }
        Disc(now, item, wide, stage.stage, tint, waves)
    }
}

private class PlacedStage { val stage = Stage(); var radius by mutableFloatStateOf(0f) }

/** Moves the disc and the sand while they can be seen, and lets go of the frames once all is still. */
@Composable
private fun rememberStage(now: Now, sheet: SheetPlace): PlacedStage {
    val placed = remember { PlacedStage() }
    val waves by Settings.waves.flow.collectAsState()
    val latest by rememberUpdatedState(now)
    val covered by remember { derivedStateOf { sheet.tab != null && sheet.y <= sheet.top + 1f } }
    val listens = waves && !covered
    LifecycleResumeEffect(listens) {
        Sound.watch(placed, listens)
        onPauseOrDispose { Sound.watch(placed, false) }
    }
    WhileSeen(now.playing, waves, covered, placed.radius) {
        if (!covered) frames { placed.stage.step(it, latest, waves, placed.radius) }
    }
    return placed
}

@Composable
private fun Tabs(onTab: (SheetTab) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        for (tab in SheetTab.entries) Box(Modifier.weight(1f).heightIn(min = 52.dp).clickable(role = Role.Tab) { onTab(tab) }, Alignment.Center) {
            Text(tab.label, style = Type.Label, color = Ink.Dim, maxLines = 1)
        }
    }
}

/** How tall the small player is. */
val MUSIC_MINI = 50.dp

/** The slim player that lies on the bar, with grains that dance to the song. */
@Composable
fun MusicMini(modifier: Modifier = Modifier) {
    val now = lastMusic() ?: return
    val item = now.item ?: return
    val spin = remember { Spin() }
    val spray = remember { Spray() }
    val waves by Settings.waves.flow.collectAsState()
    val seen = !Nav.playerOpen
    val latest by rememberUpdatedState(now)
    LifecycleResumeEffect(seen && waves) {
        Sound.watch(spray, seen && waves)
        onPauseOrDispose { Sound.watch(spray, false) }
    }
    WhileSeen(now.playing, seen, waves) {
        if (seen) frames { dt ->
            val turns = spin.step(dt, latest.playing)
            val dances = waves && Sound.now().let { spray.step(dt, it.bands, it.kick, latest.playing) }
            turns || dances
        }
    }
    Box(modifier) {
        // Apart from the player, so that the grains may leap over its edge.
        if (waves) SprayField(spray, Modifier.matchParentSize())
        MiniRow(now, item, spin, seen)
    }
}

@Composable
private fun MiniRow(now: Now, item: Playing, spin: Spin, seen: Boolean) {
    val x = rememberPull()
    val y = rememberPull()
    val density = LocalDensity.current
    val latest by rememberUpdatedState(now)
    val aside = Modifier.draggable(rememberDraggableState { x.by(it) }, Orientation.Horizontal, onDragStopped = { speed ->
        val far = with(density) { x.far.toDp() }
        if (far < (-72).dp || (far < (-16).dp && speed < -1400f)) Play.next() else if (far > 72.dp || (far > 16.dp && speed > 1400f)) toPrevious(latest)
        x.back()
    })
    val down = Modifier.draggable(rememberDraggableState { y.by(it) }, Orientation.Vertical, onDragStopped = { speed ->
        val far = with(density) { y.far.toDp() }
        if (far > 28.dp || (far > 10.dp && speed > 1200f)) Play.close()
        else if (far < (-24).dp || (far < (-8).dp && speed < -1200f)) Nav.playerOpen = true
        y.back()
    })
    Box(Modifier.fillMaxWidth().heightIn(min = MUSIC_MINI).clip(RoundedCornerShape(MINI_ROUND)).then(aside).then(down).clickable(onClickLabel = "Open the player") { Nav.playerOpen = true }) {
        Row(Modifier.fillMaxWidth().heightIn(min = MUSIC_MINI).graphicsLayer { translationY = y.far.coerceIn(0f, size.height) }.padding(start = 7.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            // Only the song moves with a sideways swipe; the buttons stay.
            Row(Modifier.weight(1f).graphicsLayer { translationX = x.far * 0.6f; alpha = 1f - (kotlin.math.abs(x.far) / size.width).coerceIn(0f, 0.8f) }, verticalAlignment = Alignment.CenterVertically) {
                SmallDisc(item.art, spin, 36.dp)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(item.title, style = Type.Label.copy(fontSize = 13.sp, lineHeight = 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val under = now.trouble.ifEmpty { item.by }
                    if (under.isNotEmpty()) Text(under, style = Type.Tiny, color = if (now.trouble.isEmpty()) Ink.Dim else Ink.Bright, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            PlaySmall(now)
            Tap(Icons.Rounded.SkipNext, "Next song", size = 26.dp) { Play.next() }
        }
        ThinLine(now, item.id, seen, Modifier.align(Alignment.BottomCenter))
    }
}

private val MINI_ROUND = 18.dp

@Composable
private fun ThinLine(now: Now, id: String, seen: Boolean, modifier: Modifier) {
    val at = remember(id) { mutableLongStateOf(Play.positionMs) }
    WhileSeen(id, now.playing, seen) { while (seen) { at.longValue = Play.positionMs; if (!now.playing) break; delay(500) } }
    val length = now.durationMs
    Spacer(modifier.fillMaxWidth().height(2.dp).drawWithContent {
        drawRect(Ink.Line)
        if (length > 0) drawRect(Ink.Bright, Offset.Zero, Size(size.width * (at.longValue.toFloat() / length).coerceIn(0f, 1f), size.height))
    })
}
