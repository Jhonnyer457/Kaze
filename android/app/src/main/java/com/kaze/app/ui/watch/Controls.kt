package com.kaze.app.ui.watch

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import com.kaze.app.data.Settings
import kotlin.math.roundToInt
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.kaze.app.play.Now
import com.kaze.app.play.Play
import com.kaze.app.ui.*

/** The buttons over the picture. [stir] is told of every press, so they stay a little longer. [extras] lie under the line in full screen. */
@Composable
internal fun Controls(now: Now, place: Place, captions: Captions, full: Boolean, zoom: Zoom, acts: StageActs, stir: () -> Unit, onScrub: (Boolean) -> Unit, extras: @Composable () -> Unit) {
    val safe = if (full) Modifier.windowInsetsPadding(WindowInsets.displayCutout).padding(horizontal = 12.dp) else Modifier
    Box(Modifier.fillMaxSize().background(SHADE), Alignment.Center) {
        // In the middle of the picture, also where the camera takes room on one side.
        if (now.trouble.isEmpty()) Middle(now, full, stir, Modifier)
    }
    Box(Modifier.fillMaxSize().then(safe)) {
        TopRow(now, captions, full, acts, stir, Modifier.align(Alignment.TopCenter))
        if (now.trouble.isEmpty()) Bottom(now, place, full, zoom, acts, stir, onScrub, Modifier.align(Alignment.BottomCenter), extras)
    }
}

/** Dark where the buttons are, lighter over the middle of the picture. */
private val SHADE = Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.62f), 0.35f to Color.Black.copy(alpha = 0.3f), 0.6f to Color.Black.copy(alpha = 0.3f), 1f to Color.Black.copy(alpha = 0.72f))
private val DISC = Color.Black.copy(alpha = 0.42f)

@Composable
private fun TopRow(now: Now, captions: Captions, full: Boolean, acts: StageActs, stir: () -> Unit, modifier: Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Tap(Icons.Rounded.KeyboardArrowDown, if (full) "Leave full screen" else "Shrink the video", size = 32.dp, tint = Color.White, onPress = if (full) acts.full else acts.collapse)
        if (full) Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(now.item?.title.orEmpty(), style = Type.Head, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(now.item?.by.orEmpty(), style = Type.Small, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else Spacer(Modifier.weight(1f))
        AutoplaySwitch(stir)
        val on = captions.chosen != null
        Tap(if (on) Icons.Rounded.ClosedCaption else Icons.Outlined.ClosedCaption, if (on) "Turn captions off" else "Turn captions on", tint = if (on) Ink.Bright else Color.White) { stir(); acts.captions() }
        Tap(Icons.Outlined.Settings, "Video settings", tint = Color.White, onPress = acts.gear)
    }
}

/** A small track whose knob shows play when another video follows, and pause when not. */
@Composable
private fun AutoplaySwitch(stir: () -> Unit) {
    val on by Settings.autoplay.flow.collectAsState()
    val at by animateFloatAsState(if (on) 1f else 0f, spring(0.7f, 500f), label = "autoplay")
    Box(Modifier.size(52.dp, 48.dp).semantics { contentDescription = "Reproducción automática" }.toggleable(on, role = Role.Switch) { stir(); Settings.autoplay.set(it) }, Alignment.Center) {
        Box(Modifier.size(34.dp, 14.dp).background(Color.White.copy(alpha = 0.35f), CircleShape))
        Box(Modifier.offset { IntOffset(((at - 0.5f) * 16.dp.toPx()).roundToInt(), 0) }.size(20.dp).background(if (on) Color.White else Color(0xFFB9B2B3), CircleShape), Alignment.Center) {
            Icon(if (on) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, null, Modifier.size(14.dp), Color.Black)
        }
    }
}

/** A white sign on a dark disc. */
@Composable
private fun Disc(icon: ImageVector, says: String, wide: Dp, sign: Dp, on: Boolean = true, onPress: () -> Unit) {
    Box(Modifier.size(maxOf(wide, 48.dp)).alpha(if (on) 1f else 0.35f).then(if (on) Modifier.press(says, 0.88f, onPress) else Modifier), Alignment.Center) {
        Box(Modifier.size(wide).background(DISC, CircleShape), Alignment.Center) {
            AnimatedContent(icon, transitionSpec = { scaleIn(tween(160), 0.6f) + fadeIn(tween(160)) togetherWith scaleOut(tween(120), 0.6f) + fadeOut(tween(120)) }, label = "sign") { Icon(it, says, Modifier.size(sign), Color.White) }
        }
    }
}

@Composable
private fun Middle(now: Now, full: Boolean, stir: () -> Unit, modifier: Modifier) {
    val (big, small) = if (full) 72.dp to 52.dp else 60.dp to 44.dp
    Row(modifier, Arrangement.spacedBy(if (full) 56.dp else 32.dp), Alignment.CenterVertically) {
        Disc(Icons.Rounded.SkipPrevious, "Anterior", small, 28.dp) { stir(); Play.previous() }
        // While loading, the stage draws its spinner in this place.
        if (now.waiting) Spacer(Modifier.size(big)) else {
            val ended = Play.player.value?.playbackState == Player.STATE_ENDED
            val (icon, says) = if (now.playing) Icons.Rounded.Pause to "Pausar" else if (ended) Icons.Rounded.Replay to "Play again" else Icons.Rounded.PlayArrow to "Reproducir"
            Disc(icon, says, big, if (full) 46.dp else 40.dp) { stir(); Play.toggle() }
        }
        Disc(Icons.Rounded.SkipNext, "Siguiente", small, 28.dp, on = now.index < now.queue.lastIndex) { stir(); Play.next() }
    }
}

@Composable
private fun Bottom(now: Now, place: Place, full: Boolean, zoom: Zoom, acts: StageActs, stir: () -> Unit, onScrub: (Boolean) -> Unit, modifier: Modifier, extras: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = if (full) 2.dp else 12.dp, end = if (full) 0.dp else 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (now.live) LiveSign(place, stir) else if (now.durationMs > 0) Times(place, now.durationMs)
            Spacer(Modifier.weight(1f))
            if (full && zoom.canFill) Disc(if (zoom.filled) Icons.Rounded.ZoomInMap else Icons.Rounded.ZoomOutMap, if (zoom.filled) "Show the whole picture" else "Fill the screen", 36.dp, 20.dp) { stir(); zoom.toggle() }
            Disc(if (full) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, if (full) "Leave full screen" else "Full screen", 36.dp, 24.dp, onPress = acts.full)
        }
        if (now.durationMs > 0) SeekBar(place, now.durationMs, if (full) 14.dp else 1.5.dp, onScrub, Modifier.fillMaxWidth().height(if (full) 30.dp else 26.dp))
        if (full) extras()
    }
}

/** Red while the picture is what is on now; grey further back, where a tap returns to it. */
@Composable
private fun LiveSign(place: Place, stir: () -> Unit) {
    val late by remember { derivedStateOf { place.at; Play.behindMs > LATE_MS } }
    Row(Modifier.heightIn(min = 40.dp).press(if (late) "Go to what is on now" else "En vivo") { stir(); if (late) Play.toLive() }.wrapContentHeight().background(DISC, CircleShape).padding(horizontal = 11.dp, vertical = 5.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(if (late) Color.White.copy(alpha = 0.6f) else Ink.Bright, CircleShape))
        Text("LIVE", style = Type.Small.copy(fontWeight = FontWeight.SemiBold), color = Color.White.copy(alpha = if (late) 0.75f else 1f))
        if (late) Text("-${clock(Play.behindMs)}", style = Type.Small, color = Color.White.copy(alpha = 0.75f))
    }
}

/** A player stays some pieces behind on its own. */
private const val LATE_MS = 40_000L

@Composable
private fun Times(place: Place, durationMs: Long) {
    val s by remember { derivedStateOf { place.at / 1000 } }
    Row(Modifier.background(DISC, CircleShape).padding(horizontal = 11.dp, vertical = 5.dp)) {
        Text(clock(s * 1000), style = Type.Small.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
        Text(" / ${clock(durationMs)}", style = Type.Small, color = Color.White.copy(alpha = 0.75f))
    }
}

/** A thin red line, [low] above the end of its touch area; upright it lies on the edge of the picture. Dragging shows the time above the finger and seeks on letting go. */
@Composable
private fun SeekBar(place: Place, durationMs: Long, low: Dp, onScrub: (Boolean) -> Unit, modifier: Modifier) {
    var scrub by remember { mutableFloatStateOf(-1f) }
    val latest by rememberUpdatedState(durationMs)
    DisposableEffect(Unit) { onDispose { onScrub(false) } }
    val seconds by remember { derivedStateOf { place.at / 1000 } }
    fun goTo(ms: Long) { Play.seek(ms); place.at = ms }
    Box(modifier) {
        Canvas(
            // At its start the knob lies where a swipe would mean Back.
            Modifier.fillMaxSize().systemGestureExclusion()
                .semantics {
                    contentDescription = "Place in the video"
                    stateDescription = clock(seconds * 1000)
                    progressBarRangeInfo = ProgressBarRangeInfo((seconds * 1000f / latest.coerceAtLeast(1)).coerceIn(0f, 1f), 0f..1f)
                    setProgress { goTo((it.coerceIn(0f, 1f) * latest).toLong()); true }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        fun part(x: Float) = (x / size.width).coerceIn(0f, 1f)
                        scrub = part(down.position.x)
                        onScrub(true)
                        var done = false
                        try {
                            done = horizontalDrag(down.id) { scrub = part(it.position.x); it.consume() }
                        } finally {
                            if (done) goTo((scrub * latest).toLong())
                            scrub = -1f
                            onScrub(false)
                        }
                    }
                },
        ) {
            val whole = durationMs.coerceAtLeast(1).toFloat()
            line(if (scrub >= 0) scrub else place.at / whole, place.loaded / whole, scrub >= 0, low.toPx())
        }
        if (scrub >= 0) {
            Text(
                clock((scrub * durationMs).toLong()),
                Modifier.layout { m, c ->
                    val p = m.measure(Constraints(maxWidth = c.maxWidth))
                    layout(0, 0) { p.place((scrub * c.maxWidth - p.width / 2).toInt().coerceIn(0, (c.maxWidth - p.width).coerceAtLeast(0)), -p.height) }
                }.background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
                style = Type.Label, color = Color.White, maxLines = 1,
            )
        }
    }
}

private fun DrawScope.line(played: Float, loaded: Float, held: Boolean, low: Float) {
    val thick = (if (held) 5.dp else 3.dp).toPx()
    val y = size.height - low
    fun bar(part: Float, color: Color) = drawRoundRect(color, Offset(0f, y - thick / 2), Size(size.width * part.coerceIn(0f, 1f), thick), CornerRadius(thick / 2))
    bar(1f, Color.White.copy(alpha = 0.25f))
    bar(loaded, Color.White.copy(alpha = 0.35f))
    bar(played, Ink.Blood)
    drawCircle(Ink.Blood, (if (held) 8.dp else 6.dp).toPx(), Offset(size.width * played.coerceIn(0f, 1f), y))
}
