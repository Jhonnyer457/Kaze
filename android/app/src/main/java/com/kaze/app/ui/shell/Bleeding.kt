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
    val p = Path()
    onDrawBehind {
        drawRect(Color(0xFF2A160C))
        leafFall(p, blood.time.floatValue, 12, 8.dp.toPx(), 0.75f * blood.grown.value)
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
    }

private fun swell(time: Float, begin: Float) = soft(part(time, begin, begin + 900f)) * (1f - soft(part(time, begin + 950f, begin + 2000f)))
