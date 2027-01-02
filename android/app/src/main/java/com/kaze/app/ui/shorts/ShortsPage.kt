package com.kaze.app.ui.shorts

import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import com.kaze.app.ui.isRoomy
import com.kaze.app.ui.saved.words
import com.kaze.app.ui.saved.sign
import com.kaze.app.ui.saved.Saving
import com.kaze.app.play.Step
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Account
import com.kaze.app.data.Side
import com.kaze.app.engine.Video
import com.kaze.app.engine.Watch
import com.kaze.app.play.Now
import com.kaze.app.play.Play
import com.kaze.app.play.Playing
import com.kaze.app.ui.*
import com.kaze.app.ui.shell.*
import com.kaze.app.ui.tube.Cut
import com.kaze.app.ui.tube.Still
import com.kaze.app.ui.watch.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** One Short to a screen; a swipe up goes to the next. */
@Composable
fun ShortsPage(pad: PaddingValues) {
    val who by Account.who.collectAsState()
    remember(who) { ShortsHeld.check() }
    key(ShortsHeld.run) { Shorts(pad) }
}

private fun isOurs(now: Now) = now.item?.short == true && now.queue.isNotEmpty() && now.queue.first().id == ShortsHeld.all.firstOrNull()?.id

@Composable
private fun Shorts(pad: PaddingValues) {
    val all = ShortsHeld.all
    val now by Play.now.collectAsState()
    val scope = rememberCoroutineScope()
    // One page more than there are, which waits or says what went wrong.
    val pager = rememberPagerState(ShortsHeld.at) { all.size + 1 }
    Leaving()
    // As soon as the finger lets go it is known where the page will land, so the Short starts while the page still moves.
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    var aim by remember { mutableIntStateOf(ShortsHeld.at) }
    // The aim jumps back and forth for a moment when the finger leaves the glass.
    LaunchedEffect(pager) { snapshotFlow { if (dragged) -1 else pager.targetPage }.collectLatest { if (it >= 0) { delay(32); aim = it } } }
    LaunchedEffect(aim, all.size > aim) {
        val at = aim
        ShortsHeld.at = at
        ShortsHeld.prepare()
        if (at !in all.indices) return@LaunchedEffect
        if (Play.lineUp(all)) Play.show(at) else Play.shorts(all.toList(), at)
    }
    // One after another, so a quick swipe does not cut off a load.
    LaunchedEffect(pager) { snapshotFlow { aim }.collect { ShortsHeld.at = it; ShortsHeld.fill() } }
    // Next, pressed in the notification or the small window.
    LaunchedEffect(now.index) { if (isOurs(now) && now.index != aim && !pager.isScrollInProgress) pager.animateScrollToPage(now.index) }
    VerticalPager(pager, Modifier.fillMaxSize().background(Color.Black), beyondViewportPageCount = 1, flingBehavior = PagerDefaults.flingBehavior(pager, snapPositionalThreshold = 0.18f)) { at ->
        val v = all.getOrNull(at)
        if (v != null) OneShort(v, at == aim, now, pad)
        else Box(Modifier.fillMaxSize(), Alignment.Center) {
            if (ShortsHeld.trouble.isEmpty()) Waiting() else Notice("Shorts did not load", ShortsHeld.trouble, "Try again") { scope.launch { ShortsHeld.fill() } }
        }
    }
}

/** A Short stops when another page opens. When the app is left, [com.kaze.app.play.Pip] pauses it. */
@Composable
private fun Leaving() = DisposableEffect(Unit) { onDispose { if (Nav.side != Side.Tube || Nav.here != Spot.Shorts) Play.closeShort(); Drawer.close() } }

@Composable
private fun OneShort(v: Video, here: Boolean, now: Now, pad: PaddingValues) {
    /** What was seen last, so a Short that slides away does not turn into its still. */
    var last by remember { mutableStateOf<ImageBitmap?>(null) }
    val mine = here && now.item?.id == v.id
    val held = remember(v.id) { Pages.of(v.id) }
    LaunchedEffect(held) { held.load() }
    val item = remember(v) { Playing(Side.Tube, v.id, v.title, v.by, v.still, v.byId, short = true) }
    val tell = { Drawer.open { held.watch?.let { AboutPanel(it, it.video.title.ifEmpty { v.title }, Drawer::close) } } }
    val talk = { Drawer.open { held.talk?.let { TalkPanel(it, Drawer::close) } } }
    val hold = remember { Hold() }
    val quiet by animateFloatAsState(if (hold.fast || hold.seeking) 0f else 1f, label = "quiet")
    // On a wide screen a Short keeps its shape: filling it would cut off half of the picture.
    Box(Modifier.fillMaxSize().padding(end = rightHalf()).wrapContentWidth().widthIn(max = shortWidth()).fillMaxSize().clipToBounds()) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            // The whole screen, also behind the bar: a taller screen cuts a little off the sides.
            TallStill(v)
            last?.let { if (!here) Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            if (mine) Picture(now, RANK_PAGE, Modifier.fillMaxSize(), fill = true, onLast = { last = it }) { TallStill(v) }
        }
        Liked(item, held.watch, now, mine, hold)
        Box(Modifier.graphicsLayer { alpha = quiet }.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.45f).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)))))
        Row(Modifier.align(Alignment.BottomCenter).graphicsLayer { alpha = quiet }.fillMaxWidth().padding(pad).padding(start = 14.dp, end = 8.dp, bottom = 12.dp), Arrangement.spacedBy(10.dp), Alignment.Bottom) {
            CompositionLocalProvider(LocalBleeds provides here) {
                About(v, held.watch, now.trouble.takeIf { mine }.orEmpty(), Modifier.weight(1f), tell)
                Buttons(item, held, tell, talk)
            }
        }
        if (mine) Line(now, hold, Modifier.align(Alignment.BottomCenter).padding(pad))
        if (hold.fast) FastSign(Modifier.align(Alignment.TopCenter))
    }
}

@Composable
private fun TallStill(v: Video) = Still(v.copy(length = "", live = false), Cut.Tall, Modifier.fillMaxSize(), RectangleShape)

/** What a finger is doing to the Short in sight. */
@Stable
private class Hold {
    var fast by mutableStateOf(false)
    var seeking by mutableStateOf(false)
}

/** A tap stops and starts, two taps like, holding plays at twice the speed. */
@Composable
private fun Liked(item: Playing, watch: Watch?, now: Now, mine: Boolean, hold: Hold) {
    if (watch == null) return Touch(now, mine, hold) {}
    Liking(item, watch) { on, press -> Touch(now, mine, hold) { if (!on) press() } }
}

@Composable
private fun Touch(now: Now, mine: Boolean, hold: Hold, onTwice: () -> Unit) {
    val view = LocalView.current
    val twice by rememberUpdatedState(onTwice)
    var stopped by remember { mutableStateOf(false) }
    if (!mine || now.playing) stopped = false
    val touch = if (!mine) Modifier else Modifier.pointerInput(Unit) {
        var before = 1f
        detectTapGestures(
            onDoubleTap = { twice() },
            onLongPress = {
                if (!Play.now.value.playing) return@detectTapGestures
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                before = Play.now.value.speed
                hold.fast = true
                Play.speed(2f)
            },
            // Also runs when the page goes away under the finger.
            onPress = { try { tryAwaitRelease() } finally { if (hold.fast) { hold.fast = false; Play.speed(before) } } },
        ) { stopped = Play.now.value.playing; Play.toggle() }
    }
    Box(Modifier.fillMaxSize().then(touch).semantics { onClick(if (now.playing) "Pausar" else "Reproducir") { Play.toggle(); true } }, Alignment.Center) {
        AnimatedVisibility(mine && !now.playing && !now.waiting && now.trouble.isEmpty() && stopped && !hold.seeking, enter = fadeIn() + scaleIn(initialScale = 1.4f), exit = fadeOut()) {
            Box(Modifier.size(76.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape), Alignment.Center) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(46.dp), Color.White) }
        }
        if (mine && now.waiting) CircularProgressIndicator(Modifier.size(38.dp), Color.White, 3.dp)
    }
}

@Composable
private fun FastSign(modifier: Modifier) {
    Row(modifier.statusBarsPadding().padding(top = BAR_TOP + 8.dp).pane(18.dp).padding(horizontal = 14.dp, vertical = 7.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Text("2x", style = Type.Label, color = Color.White)
        Icon(Icons.Rounded.FastForward, null, Modifier.size(18.dp), Color.White)
    }
}

private val shade = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 8f)
private fun TextStyle.onPicture() = copy(color = Color.White, shadow = shade)

@Composable
private fun About(v: Video, watch: Watch?, trouble: String, modifier: Modifier, onMore: () -> Unit) {
    val by = v.by.ifEmpty { watch?.video?.by.orEmpty() }
    val byId = v.byId.ifEmpty { watch?.video?.byId.orEmpty() }
    Column(modifier.padding(bottom = 10.dp), Arrangement.spacedBy(6.dp)) {
        if (trouble.isNotEmpty()) Text(trouble, style = Type.Label.onPicture())
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val open = if (byId.isEmpty()) Modifier else Modifier.clickable(onClickLabel = "Open the channel", role = Role.Button) { Nav.go(Spot.Channel(byId, by)) }
            Row(open.weight(1f, false).heightIn(min = 48.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                Face(watch?.video?.face.orEmpty().ifEmpty { v.face }, by, 34.dp)
                Text(by, style = Type.Label.onPicture(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (watch != null && watch.video.byId.isNotEmpty()) FollowButton(watch)
        }
        Column(Modifier.fillMaxWidth().clickable(null, null, watch != null, "Read the description", Role.Button, onMore), Arrangement.spacedBy(3.dp)) {
            Text(v.title.ifEmpty { watch?.video?.title.orEmpty() }, style = Type.Body.onPicture(), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (watch != null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val told = watch.video.about.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.takeIf { it != watch.video.title }
                val facts = listOf(watch.views, watch.`when`).filter { it.isNotEmpty() }.joinToString(" • ")
                Text(told ?: facts, Modifier.weight(1f, false), style = Type.Small.onPicture(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("...more", style = Type.Small.onPicture().copy(fontWeight = FontWeight.SemiBold))
            }
        }
    }
}

@Composable
private fun Buttons(item: Playing, held: WatchHeld, onTell: () -> Unit, onTalk: () -> Unit) {
    val context = LocalContext.current
    val watch = held.watch
    Column(Modifier.width(66.dp).padding(bottom = 10.dp), Arrangement.spacedBy(11.dp), Alignment.CenterHorizontally) {
        if (watch != null) {
            Liking(item, watch) { on, press -> SideButton(if (on) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, watch.likes.takeIf { hasNumber(it) } ?: "Me gusta", if (on) Ink.Bright else Color.White, press) }
            SideButton(Icons.AutoMirrored.Rounded.Notes, "Descripción", onPress = onTell)
            if (held.talk != null) SideButton(Icons.AutoMirrored.Rounded.Comment, "Comentarios", onPress = onTalk)
        }
        if (watch != null) Saving(item.video.copy(title = item.title.ifEmpty { watch.video.title }, by = item.by.ifEmpty { watch.video.by }, byId = item.byId.ifEmpty { watch.video.byId })) { saved, press -> SideButton(saved.sign(), saved.words(), if (saved?.step == Step.Done) Ink.Bright else Color.White, press) }
        SideButton(Icons.Rounded.Share, "Compartir") { share(context, item) }
    }
}

@Composable
private fun SideButton(icon: ImageVector, label: String, tint: Color = Color.White, onPress: () -> Unit) {
    Column(Modifier.widthIn(min = 56.dp).heightIn(min = 52.dp).press(sink = 0.9f, onPress = onPress), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(46.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape), Alignment.Center) { Icon(icon, null, Modifier.size(24.dp), tint) }
        Text(label, style = Type.Tiny.onPicture(), maxLines = 1, softWrap = false)
    }
}

/** How far the Short is. A finger on it moves the Short to another place. */
@Composable
private fun Line(now: Now, hold: Hold, modifier: Modifier) {
    val place = rememberPlace(now.playing, 250)
    val length by rememberUpdatedState(now.durationMs)
    var to by remember { mutableFloatStateOf(0f) }
    val thick by animateDpAsState(if (hold.seeking) 6.dp else 2.dp, label = "line")
    DisposableEffect(Unit) { onDispose { hold.seeking = false } }
    fun part() = if (hold.seeking) to else if (length > 0) (place.at.toFloat() / length).coerceIn(0f, 1f) else 0f
    fun land() { if (length > 0) Play.seek((to * length).toLong()); place.at = (to * length).toLong(); hold.seeking = false }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (hold.seeking) Text("${clock((to * length).toLong())} / ${clock(length)}", Modifier.padding(bottom = 6.dp), style = Type.Title.onPicture())
        Box(
            Modifier.fillMaxWidth().height(28.dp)
                .semantics {
                    contentDescription = "Place in the Short"
                    progressBarRangeInfo = ProgressBarRangeInfo(part(), 0f..1f)
                    setProgress { to = it.coerceIn(0f, 1f); land(); true }
                }
                .pointerInput(Unit) {
                    val edge = 14.dp.toPx()
                    fun at(x: Float) = ((x - edge) / (size.width - edge * 2)).coerceIn(0f, 1f)
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        to = at(down.position.x)
                        hold.seeking = true
                        val done = horizontalDrag(down.id) { to = at(it.position.x); it.consume() }
                        if (done) land() else hold.seeking = false
                    }
                }
                .drawBehind {
                    val edge = 14.dp.toPx()
                    val wide = size.width - edge * 2
                    val tall = thick.toPx()
                    val top = size.height - 5.dp.toPx() - tall / 2
                    val round = CornerRadius(tall / 2)
                    drawRoundRect(Color.White.copy(alpha = 0.28f), Offset(edge, top), Size(wide, tall), round)
                    drawRoundRect(Ink.Blood, Offset(edge, top), Size(wide * part(), tall), round)
                    drawCircle(Ink.Blood, if (hold.seeking) 8.dp.toPx() else 3.5.dp.toPx(), Offset(edge + wide * part(), top + tall / 2))
                },
        )
    }
}

/** How wide a Short may be: on an open folding phone as wide as its shape asks, elsewhere the whole screen. */
@Composable
private fun shortWidth(): Dp = windowSize().let { if (isRoomy(it.width, it.height)) it.height * 0.565f else Dp.Unspecified }

/** The half right of the crease on a phone opened like a book, which a Short leaves free; otherwise nothing. */
@Composable
private fun rightHalf(): Dp {
    val crease = LocalCrease.current?.takeIf { !it.flat } ?: return 0.dp
    return with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.width - crease.from).coerceAtLeast(0).toDp() }
}
