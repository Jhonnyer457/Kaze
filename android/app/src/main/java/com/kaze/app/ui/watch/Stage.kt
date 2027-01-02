package com.kaze.app.ui.watch

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animate
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.kaze.app.play.Now
import com.kaze.app.play.Play
import com.kaze.app.ui.Ink
import com.kaze.app.ui.Type
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the page does when the picture is dragged or its buttons are pressed. */
internal class StageActs(
    val collapse: () -> Unit, val full: () -> Unit, val gear: () -> Unit, val captions: () -> Unit,
    val pull: (Float) -> Unit, val pullEnd: (Float) -> Unit,
)

private const val SKIP_S = 10
private const val HIDE_MS = 3000L

/** Double taps on one side that follow each other add up. */
private data class Burst(val side: Int, val seconds: Int, val at: Offset)

/** The picture with everything that lies over it. */
@Composable
internal fun Stage(now: Now, place: Place, captions: Captions, full: Boolean, acts: StageActs, modifier: Modifier = Modifier, extras: @Composable () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val edge = with(LocalDensity.current) { 40.dp.toPx() }
    val zoom = remember { Zoom(scope) }
    val s = remember { StageState(scope, zoom) }
    s.full = full; s.acts = acts; s.edge = edge
    s.buzz = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }

    AutoHide(s, now)
    LaunchedEffect(s.burst) { if (s.burst != null) { delay(750); s.burst = null } }

    LaunchedEffect(full) { if (!full) zoom.reset() else zoom.another() }
    LaunchedEffect(now.item?.id) { zoom.another() }
    LaunchedEffect(zoom.words) { if (zoom.words.isNotEmpty()) { delay(900); zoom.words = "" } }

    val controls = s.shown || now.trouble.isNotEmpty()
    Box(
        modifier.background(Color.Black).onSizeChanged { zoom.fit(it, now.aspect) }.pointerInput(s) { watchTouches(s) }
            .semantics { contentDescription = "Video"; onClick("Show or hide the controls") { s.toggle(); true } },
        Alignment.Center,
    ) {
        SideEffect { zoom.fit(zoom.size, now.aspect) }
        Box(Modifier.fillMaxSize().clipToBounds()) { Picture(now, RANK_PAGE, Modifier.fillMaxSize().graphicsLayer { val k = 1f - s.lift * 0.3f; scaleX = k; scaleY = k; translationY = s.lift.coerceAtLeast(0f) * size.height * 0.5f }.zoomed(zoom)) }
        if (now.pictureOff) SoundOnly(controls)
        s.burst?.let { SkipWave(it) }
        if (now.trouble.isEmpty()) CueLines(captions, place, full, Modifier.align(Alignment.BottomCenter).padding(horizontal = 24.dp).padding(bottom = if (!controls) 14.dp else if (full) 150.dp else 74.dp))
        AnimatedVisibility(controls, Modifier.matchParentSize(), fadeIn(tween(140)), fadeOut(tween(200))) {
            Controls(now, place, captions, full, zoom, acts, { s.stir++ }, { s.scrubbing = it }, extras)
        }
        if (!controls && !full && now.durationMs > 0) Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp).drawBehind { redLine(place, now.durationMs) })
        if (now.waiting && now.trouble.isEmpty()) CircularProgressIndicator(Modifier.size(46.dp), Color.White, 3.dp)
        if (now.trouble.isNotEmpty()) StageTrouble(now.trouble)
        if (s.fast) Pill2x(Modifier.align(Alignment.TopCenter).padding(top = 14.dp))
        if (zoom.words.isNotEmpty()) Said(zoom.words, Modifier.align(Alignment.TopCenter).padding(top = if (controls) 60.dp else 14.dp))
    }
}

@Composable
private fun AutoHide(s: StageState, now: Now) {
    val patience = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(HIDE_MS, containsIcons = true, containsControls = true) ?: HIDE_MS
    LaunchedEffect(s.shown, s.stir, s.scrubbing, now.playing) { if (s.shown && now.playing && !s.scrubbing) { delay(patience); s.shown = false } }
    // Paused or at the end: bring the controls back, unless it is only the gap between two videos.
    LaunchedEffect(now.playing, now.waiting) { if (!now.playing && !now.waiting) { delay(500); s.shown = true } }
}

@Stable
private class StageState(private val scope: CoroutineScope, private val zoom: Zoom) : Touches {
    var shown by mutableStateOf(false)
    var stir by mutableIntStateOf(0)
    var scrubbing by mutableStateOf(false)
    var burst by mutableStateOf<Burst?>(null)
    var fast by mutableStateOf(false); private set
    /** How far a swipe towards or out of full screen has come: up is below zero. The picture follows it. */
    var lift by mutableFloatStateOf(0f); private set
    private var landing: Job? = null
    var full = false
    var edge = 0f
    lateinit var acts: StageActs
    var buzz: () -> Unit = {}

    private var lastTapMs = 0L
    private var lastSide = 0
    private var pending: Job? = null
    private var speedBefore = 1f
    private var height = 1
    private var dragged = 0f
    private var ignored = false

    fun toggle() { shown = !shown }

    override fun tap(at: Offset, size: IntSize, timeMs: Long) {
        val side = if (Play.now.value.durationMs <= 0) 0 else if (at.x < size.width * 0.35f) -1 else if (at.x > size.width * 0.65f) 1 else 0
        val again = side != 0 && (burst?.side == side || (side == lastSide && timeMs - lastTapMs < 300))
        pending?.cancel()
        lastTapMs = timeMs; lastSide = side
        when {
            again -> skip(side, at)
            side == 0 -> toggle()
            else -> pending = scope.launch { delay(260); toggle() }
        }
    }

    private fun skip(side: Int, at: Offset) {
        shown = false
        burst = Burst(side, (burst?.takeIf { it.side == side }?.seconds ?: 0) + SKIP_S, at)
        Play.skip(side * SKIP_S * 1000L)
    }

    override fun hold(): Boolean {
        val now = Play.now.value
        if (!now.playing) return false
        speedBefore = now.speed
        shown = false; fast = true
        buzz()
        Play.speed(2f)
        return true
    }

    override fun pinchStart() { pending?.cancel(); shown = false; zoom.begin() }
    override fun pinch(by: Float, middle: Offset, pan: Offset) = zoom.pinch(by, middle, pan)
    override fun pinchEnd() = zoom.end()
    override val loose get() = zoom.free
    override fun move(by: Offset) = zoom.pan(by)

    override fun letGo() { fast = false; Play.speed(speedBefore) }

    override fun dragStart(at: Offset, size: IntSize) {
        dragged = 0f
        height = size.height.coerceAtLeast(1)
        // The top edge belongs to the notification shade.
        ignored = full && (at.y < edge || at.y > size.height - edge)
        if (!ignored) { landing?.cancel(); if (full) shown = false }
    }

    override fun drag(byY: Float) {
        if (ignored) return
        dragged += byY
        if (!full) acts.pull(byY)
        // Only the way that leads somewhere: down out of full screen, up into it.
        lift = (dragged / height).let { if (full) it.coerceIn(0f, 1f) else it.coerceIn(-1f, 0f) }
    }

    override fun dragEnd(speedY: Float) {
        if (ignored) return
        landing = scope.launch { animate(lift, 0f, animationSpec = tween(200)) { v, _ -> lift = v } }
        val far = if (full) dragged else -dragged
        val fast = if (full) speedY else -speedY
        if (!full) acts.pullEnd(speedY)
        if (far > edge * 1.5f || (far > edge / 2 && fast > edge * 15)) acts.full()
    }
}

@Composable
private fun BoxScope.SkipWave(b: Burst) {
    val wave = remember(b.side) { Animatable(0f) }
    LaunchedEffect(b) { wave.snapTo(0f); wave.animateTo(1f, tween(420)) }
    val shape = remember(b.side) {
        GenericShape { size, _ ->
            val bow = size.width * 0.22f
            if (b.side < 0) { lineTo(size.width - bow, 0f); quadraticTo(size.width + bow, size.height / 2, size.width - bow, size.height); lineTo(0f, size.height) }
            else { moveTo(size.width, 0f); lineTo(bow, 0f); quadraticTo(-bow, size.height / 2, bow, size.height); lineTo(size.width, size.height) }
            close()
        }
    }
    Box(Modifier.matchParentSize()) {
        Column(
            Modifier.align(if (b.side < 0) Alignment.CenterStart else Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.38f).clip(shape).drawBehind {
                drawRect(Color.White.copy(alpha = 0.10f))
                val x = if (b.side < 0) b.at.x else b.at.x - size.width / 0.38f * 0.62f
                drawCircle(Color.White.copy(alpha = 0.18f * (1f - wave.value)), size.height * wave.value, Offset(x, b.at.y))
            },
            Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
        ) {
            Icon(if (b.side < 0) Icons.Rounded.FastRewind else Icons.Rounded.FastForward, null, Modifier.size(30.dp), Color.White)
            Text("${b.seconds} seconds", style = Type.Label, color = Color.White)
        }
    }
}

@Composable
private fun SoundOnly(controls: Boolean) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f)), Alignment.Center) {
        if (!controls) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Headphones, null, Modifier.size(40.dp), Color.White)
            Text("Playing sound only", style = Type.Label, color = Color.White)
        }
    }
}

@Composable
private fun StageTrouble(words: String) {
    Column(Modifier.padding(horizontal = 56.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Text(words, style = Type.Label, color = Color.White, textAlign = TextAlign.Center, maxLines = 3)
        Button({ Play.toggle() }) { Text("Try again", style = Type.Label) }
    }
}

@Composable
private fun Said(words: String, modifier: Modifier) = Text(words, modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 6.dp), style = Type.Label, color = Color.White)

@Composable
private fun Pill2x(modifier: Modifier) {
    Row(modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 6.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Text("2x", style = Type.Label, color = Color.White)
        Icon(Icons.Rounded.FastForward, null, Modifier.size(18.dp), Color.White)
    }
}
