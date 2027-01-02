package com.kaze.app.ui.now

import android.graphics.Paint
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaze.app.play.Now
import com.kaze.app.play.Play
import com.kaze.app.play.Playing
import com.kaze.app.ui.Art
import com.kaze.app.ui.Ink
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.hypot

/** How much of the record's width the cover fills. */
private const val LABEL = 0.62f

/** How much the record grows on a hard bass beat. */
private const val PULSE = 0.022f

private data class Slot(val index: Int, val item: Playing)

/** The record with its arm and the sand around it. The sand draws past the bounds on purpose. */
@Composable
internal fun Disc(now: Now, item: Playing, size: Dp, stage: Stage, tint: State<Color>, waves: Boolean) {
    val pull = rememberPull()
    val enough = with(LocalDensity.current) { size.toPx() } * 0.28f
    val swipe = Modifier.draggable(
        rememberDraggableState { pull.by(it) }, Orientation.Horizontal,
        onDragStopped = { speed ->
            val far = pull.far
            if (far < -enough || speed < -1400f) Play.next() else if (far > enough || speed > 1400f) toPrevious(now)
            pull.back()
        },
    )
    Box(Modifier.size(size).then(swipe), Alignment.Center) {
        if (waves) SandField(stage, tint)
        AnimatedContent(
            Slot(now.index, item), Modifier.graphicsLayer { translationX = pull.far }, contentKey = { it.item.id }, contentAlignment = Alignment.Center, label = "record",
            transitionSpec = {
                val way = if (targetState.index < initialState.index) -1 else 1
                val glide = spring<androidx.compose.ui.unit.IntOffset>(Spring.DampingRatioNoBouncy, 170f)
                slideInHorizontally(glide) { (it * 1.8f * way).toInt() } togetherWith slideOutHorizontally(glide) { (-it * 1.8f * way).toInt() } using SizeTransform(clip = false)
            },
        ) { Box(Modifier.graphicsLayer { stage.sandMoved; val s = 1f + stage.sand.thump * PULSE; scaleX = s; scaleY = s }) { Record(it.item, size, stage.spin) } }
        Arm(stage)
    }
}

/** A swipe always means the song before; the button first goes back to the start, like other players. */
internal fun toPrevious(now: Now) { if (!now.shuffle && now.index > 0) Play.jump(now.index - 1) else Play.previous() }

@Composable
private fun Record(item: Playing, size: Dp, spin: Spin) {
    Box(Modifier.size(size).drawBehind { shadow() }, Alignment.Center) {
        // Kept as one picture on the graphics chip; only its angle changes from frame to frame.
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = spin.angle; compositingStrategy = CompositingStrategy.Offscreen }.vinyl(), Alignment.Center) {
            Art(item.art, Modifier.size(size * LABEL).border(1.dp, Color.Black.copy(alpha = 0.6f), CircleShape), CircleShape, ContentScale.Crop)
        }
        Canvas(Modifier.fillMaxSize()) { spindle() }
        Box(Modifier.fillMaxSize().sheen())
    }
}

private fun DrawScope.shadow() {
    val r = size.width / 2 * 1.14f
    val at = center + Offset(0f, size.width * 0.03f)
    drawCircle(Brush.radialGradient(0.84f to Color.Black.copy(alpha = 0.75f), 1f to Color.Transparent, center = at, radius = r), r, at)
}

private fun Modifier.vinyl() = drawWithCache {
    val r = size.width / 2
    val body = Brush.radialGradient(0f to Color(0xFF1B1819), 0.7f to Color(0xFF100E0F), 0.97f to Color(0xFF0B0A0A), 1f to Color(0xFF1A1718))
    val fine = Stroke((r * 0.0035f).coerceAtLeast(0.8f))
    val gap = Stroke(r * 0.012f)
    val rim = Stroke(r * 0.010f)
    onDrawBehind {
        drawCircle(body, r - 1f)
        val from = r * (LABEL + 0.035f)
        val to = r * 0.965f
        val rings = 44
        for (i in 0..rings) {
            val at = from + (to - from) * i / rings
            drawCircle(Color.White.copy(alpha = if (i % 3 == 0) 0.085f else 0.04f), at, style = fine)
        }
        // The quiet bands between songs.
        for (at in floatArrayOf(0.74f, 0.845f, 0.92f)) drawCircle(Color.Black.copy(alpha = 0.55f), r * at, style = gap)
        drawCircle(Color.White.copy(alpha = 0.16f), r * 0.988f, style = rim)
        // A few worn arcs, so the turning shows on the black too.
        for (i in 0 until 5) {
            val at = r * (0.70f + i * 0.055f)
            drawArc(Color.White.copy(alpha = 0.07f), i * 77f, 26f + i * 5f, false, center - Offset(at, at), Size(at * 2, at * 2), style = gap)
        }
    }
}

private fun DrawScope.spindle() {
    val r = size.width / 2
    drawCircle(Color.Black.copy(alpha = 0.45f), r * 0.052f)
    drawCircle(Color(0xFFBDB4B4), r * 0.034f)
    drawCircle(Color(0xFF0A0809), r * 0.020f)
}

/** The room's light on the grooves. It stays where it is while the record turns below. */
private fun Modifier.sheen() = drawWithCache {
    val r = size.width / 2
    val none = Color.Transparent
    val soft = Color.White.copy(alpha = 0.20f)
    val faint = Color.White.copy(alpha = 0.10f)
    val light = Brush.sweepGradient(0f to none, 0.05f to none, 0.12f to faint, 0.19f to none, 0.54f to none, 0.625f to soft, 0.71f to none, 0.80f to none, 0.86f to faint.copy(alpha = 0.05f), 0.92f to none, 1f to none)
    val wide = Stroke(r * (0.975f - LABEL - 0.01f))
    val gloss = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.10f), none), Offset(r * 0.4f, r * 0.4f), Offset(r * 1.2f, r * 1.3f))
    val edge = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.30f), none, Color.White.copy(alpha = 0.06f)))
    onDrawBehind {
        drawCircle(light, r * (0.975f + LABEL + 0.01f) / 2, style = wide)
        drawCircle(gloss, r * LABEL)
        drawCircle(edge, r - 1.5f, style = Stroke(1.5f))
    }
}

private const val PIVOT_X = 1.12f
private const val PIVOT_Y = -0.92f
private const val LENGTH = 1.30f

/** Where the arm points, in degrees, to have the needle [r] disc radiuses from the middle. */
private fun armAngle(r: Float): Float {
    val far = hypot(PIVOT_X, PIVOT_Y)
    val open = acos(((far * far + LENGTH * LENGTH - r * r) / (2 * far * LENGTH)).coerceIn(-1f, 1f))
    return ((atan2(-PIVOT_Y, -PIVOT_X) - open) * 180 / PI).toFloat()
}

private val ASIDE = armAngle(1.27f)
private val FIRST = armAngle(0.955f)
private val LAST = armAngle(0.69f)

/** The tonearm: rests at the right, swings onto the record to play and creeps inward with the song. */
@Composable
private fun Arm(stage: Stage) {
    Spacer(Modifier.fillMaxSize().graphicsLayer {}.drawWithCache {
        val r = size.width / 2
        val pivot = Offset(r, size.height / 2) + Offset(PIVOT_X * r, PIVOT_Y * r)
        // Made once: the arm is drawn again on every frame.
        val knob = Brush.radialGradient(listOf(Color(0xFFEDE6E6), Color(0xFF6E6365)), pivot - Offset(r * 0.02f, r * 0.02f), r * 0.08f)
        val ring = Stroke(r * 0.010f)
        onDrawBehind {
            val angle = ASIDE + (FIRST + (LAST - FIRST) * stage.along - ASIDE) * stage.arm
            // Lifted, the arm is nearer the light and its shadow falls farther away.
            val lift = r * (0.022f + 0.05f * (1 - stage.arm))
            translate(lift * 0.6f, lift) { rotate(angle, pivot) { armShape(pivot, r, Color.Black.copy(alpha = 0.40f)) } }
            drawCircle(Color(0xFF151112), r * 0.135f, pivot)
            drawCircle(Color.White.copy(alpha = 0.14f), r * 0.135f, pivot, style = ring)
            rotate(angle, pivot) { armShape(pivot, r, null) }
            drawCircle(knob, r * 0.068f, pivot)
            drawCircle(Color(0xFF231C1E), r * 0.024f, pivot)
        }
    })
}

/** Drawn pointing right from [pivot]. With [flat] it is only a shadow. */
private fun DrawScope.armShape(pivot: Offset, r: Float, flat: Color?) {
    val tip = pivot + Offset(LENGTH * r, 0f)
    val neck = tip - Offset(r * 0.17f, 0f)
    drawLine(flat ?: Color(0xFF4A4143), pivot - Offset(r * 0.24f, 0f), pivot - Offset(r * 0.12f, 0f), r * 0.105f, StrokeCap.Round)
    drawLine(flat ?: Color(0xFFA79C9E), pivot, neck, r * 0.034f, StrokeCap.Round)
    if (flat == null) drawLine(Color(0xFFF6F0F0), pivot - Offset(0f, r * 0.006f), neck - Offset(0f, r * 0.006f), r * 0.010f, StrokeCap.Round)
    drawLine(flat ?: Color(0xFF2A2224), neck, tip, r * 0.082f, StrokeCap.Round)
    if (flat == null) drawLine(Ink.Blood, tip - Offset(r * 0.03f, 0f), tip, r * 0.040f, StrokeCap.Round)
}

@Composable
private fun SandField(stage: Stage, tint: State<Color>) {
    val brushes = remember { GrainPaints() }
    Canvas(Modifier.fillMaxSize().graphicsLayer {}) {
        stage.sandMoved
        brushes.mix(tint.value, density)
        val sand = stage.sand
        translate(center.x, center.y) {
            drawIntoCanvas {
                val canvas = it.nativeCanvas
                for (b in sand.points.indices) if (sand.used[b] > 0) canvas.drawPoints(sand.points[b], 0, sand.used[b], brushes.all[b])
            }
        }
    }
}

/** One paint for each size and light of grain, mixed again only when the cover's colour moves. */
private class GrainPaints {
    val all = Array(Sand.SIZES * Sand.LIGHTS) { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND } }
    private var mixed = Color.Unspecified
    private var at = 0f

    fun mix(tint: Color, density: Float) {
        if (tint == mixed && density == at) return
        mixed = tint; at = density
        for (b in all.indices) {
            all[b].strokeWidth = Sand.WIDTHS[b / Sand.LIGHTS] * density
            all[b].color = lerp(TONES[b % Sand.LIGHTS], tint, HINT[b % Sand.LIGHTS]).toArgb()
        }
    }

    private companion object {
        val TONES = arrayOf(Color(0xFF5E0E1C), Color(0xFFBE142E), Color(0xFFFF4D5E), Color(0xFFF2D6C0))
        /** How much each tone takes from the cover. */
        val HINT = floatArrayOf(0.22f, 0.26f, 0.20f, 0.12f)
    }
}

/** The small record in the mini player. */
@Composable
internal fun SmallDisc(art: String, spin: Spin, size: Dp) {
    Box(Modifier.size(size).graphicsLayer { rotationZ = spin.angle; compositingStrategy = CompositingStrategy.Offscreen }.vinyl(), Alignment.Center) {
        Art(art, Modifier.size(size * 0.7f), CircleShape)
        Box(Modifier.size(size * 0.09f).background(Ink.Back, CircleShape))
    }
}
