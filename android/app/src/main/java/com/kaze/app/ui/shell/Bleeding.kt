package com.kaze.app.ui.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Settings
import com.kaze.app.data.Side
import com.kaze.app.ui.Ink
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.math.roundToInt

private const val BLEED = 3400f
private const val REST = 3800L
private const val GROW = 1200

/** The blood of one pane. It moves for a moment, then rests without drawing. */
@Stable
class Bleeding internal constructor(internal val seed: Float) {
    internal val time = mutableFloatStateOf(0f)
    internal val grown = Animatable(1f)
}

/** [moves] is false for what is out of sight. [fresh] lets the blood run in from nothing at first. */
@Composable
fun rememberBleeding(seed: Float, moves: Boolean = true, fresh: Boolean = false): Bleeding {
    val blood = remember { Bleeding(seed) }
    val on = moves && LocalBleeds.current && Settings.bloodEffects.value
    LaunchedEffect(Unit) { if (fresh && Settings.bloodEffects.value) { blood.grown.snapTo(0f); blood.grown.animateTo(1f, tween(GROW, 180, LinearEasing)) } }
    LaunchedEffect(on) {
        blood.time.floatValue = 0f
        if (!on) return@LaunchedEffect
        delay((1500 * chance(3, seed)).toLong())
        while (true) {
            val from = withFrameMillis { it }
            while (blood.time.floatValue < BLEED) withFrameMillis { blood.time.floatValue = min((it - from).toFloat(), BLEED) }
            blood.time.floatValue = 0f
            delay(REST)
        }
    }
    return blood
}

/** False for what is out of sight, so that its blood rests. */
val LocalBleeds = compositionLocalOf { true }

/** Thick blood that covers the whole place and melts over its lower edge, [long] at most, like ice cream. It pours in from above. */
fun Modifier.meltOver(blood: Bleeding, cell: Dp, long: Dp): Modifier = drawWithCache {
    val art = Melt(blood)
    onDrawBehind {
        val low = size.height * soft(min(1f, blood.grown.value * 1.7f))
        art.begin()
        art.fill.run { moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width, low) }
        art.edge(this, 0f, size.width, cell.toPx(), long.toPx()) { low }
        art.fill.close()
        art.draw(this, 0f, size.height + long.toPx())
    }
}

/** A plate in the style of the YouTube mark, with its runs swelling and dripping. [wet] (0..1) is how much blood hangs from it. */
internal fun DrawScope.drawPlate(mark: MarkShape, blood: Bleeding, wet: Float = 1f) {
    drawRuns(mark, blood, wet)
    drawPath(mark.face, Ink.Blood)
    drawPath(mark.hem, Gore, wet)
}

internal fun DrawScope.drawRuns(mark: MarkShape, blood: Bleeding, wet: Float) {
    mark.runs.rewind()
    mark.lanes(0.8f * wet) { x, edge, long, half, i -> dripping(mark.runs, x, edge, edge + long, half, blood.time.floatValue, 1300f * chance(i, blood.seed)) }
    drawPath(mark.runs, Ink.Blood)
}

/** One run that swells once in each bleeding, starting at [begin], and lets a drop go. */
internal fun DrawScope.dripping(into: Path, x: Float, from: Float, to: Float, half: Float, time: Float, begin: Float) {
    hang(into, x, from, from + (to - from) * (0.75f + 0.35f * swell(time, begin)), half)
    drop(into, x, to, half * 0.8f, part(time, begin + 750f, begin + 1900f))
}

private class Melt(private val blood: Bleeding) {
    val fill = Path()
    private val shine = Path()
    private val drops = Path()

    fun begin() { fill.rewind(); shine.rewind(); drops.rewind() }

    fun draw(on: DrawScope, top: Float, bottom: Float) = with(on) {
        val colour = Brush.verticalGradient(listOf(Ink.Bright, Ink.Blood, THICK), top, bottom)
        drawPath(fill, colour)
        drawPath(drops, Ink.Blood)
        drawPath(shine, Color.White, 0.38f)
    }

    /** From right to left: round drips of many lengths with soft hollows between them. [low] is where the edge lies. */
    fun edge(on: DrawScope, left: Float, right: Float, cell: Float, long: Float, low: (Float) -> Float) {
        val count = ((right - left) / cell).roundToInt().coerceAtLeast(2)
        val each = (right - left) / count
        var x = right
        for (i in count - 1 downTo 0) {
            val seed = blood.seed + 30f
            val half = each * (0.25f + 0.13f * chance(i, seed))
            val middle = left + (i + 0.5f + 0.2f * (chance(i, seed + 1f) - 0.5f)) * each
            hollow(x, middle + half, low)
            x = middle - half
            drip(on, i, middle, half, long, low)
        }
        hollow(x, left, low)
    }

    private fun hollow(from: Float, to: Float, low: (Float) -> Float) {
        val gap = (from - to).coerceAtLeast(0f)
        fill.cubicTo(from - gap * 0.08f, low(from) - gap * 0.6f, to + gap * 0.08f, low(to) - gap * 0.6f, to, low(to))
    }

    private fun drip(on: DrawScope, i: Int, middle: Float, half: Float, long: Float, low: (Float) -> Float) {
        val seed = blood.seed + 40f
        val begin = begin(i, seed)
        val much = chance(i, seed + 2f)
        val grown = soft(part(blood.grown.value, 0.35f + 0.3f * chance(i, seed + 3f), 1f))
        val reach = long * (0.12f + 0.88f * much * much) * grown * (0.8f + 0.2f * swell(blood.time.floatValue, begin))
        val turn = low(middle) + reach
        fill.lineTo(middle + half, turn)
        fill.cubicTo(middle + half, turn + half * 1.333f, middle - half, turn + half * 1.333f, middle - half, turn)
        fill.lineTo(middle - half, low(middle - half))
        if (reach > half) hang(shine, middle - half * 0.42f, low(middle) - half * 0.3f, turn + half * 0.1f, half * 0.17f)
        if (i % 4 == 1) with(on) { drop(drops, middle, turn + half, half * 0.5f, part(blood.time.floatValue, begin + 750f, begin + 1900f)) }
    }
}

private val THICK = Color(0xFFB20A22)

private fun DrawScope.drop(into: Path, x: Float, from: Float, half: Float, fall: Float) {
    if (fall <= 0f || fall >= 1f) return
    val y = from + fall * fall * 30.dp.toPx()
    val r = half * (1f - soft(part(fall, 0.55f, 1f)))
    hang(into, x, y - r * (2f + 4f * fall), y + r, r)
}

private fun begin(i: Int, seed: Float) = 1300f * chance(i, seed + 7f)
private fun swell(time: Float, begin: Float) = soft(part(time, begin, begin + 900f)) * (1f - soft(part(time, begin + 950f, begin + 2000f)))
