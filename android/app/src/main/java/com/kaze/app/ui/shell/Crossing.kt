package com.kaze.app.ui.shell

import androidx.compose.ui.graphics.drawscope.Stroke
import android.animation.ValueAnimator
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import com.kaze.app.data.Settings
import com.kaze.app.data.Side
import com.kaze.app.ui.Ink
import com.kaze.app.ui.Nav
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// All times in milliseconds. Change these to make the effect quicker or slower.
private const val POUR = 220f
private const val LOGO_AT = 165f
internal const val DRAIN_AT = 560f
private const val DRAINED = 860f
private const val CROSS_LONG = 980f
private const val FILL_AT = 120f
private const val FILLED = 520f
private const val FIRST_DRAIN_AT = 1450f
private const val FIRST_LONG = 2100f
private const val CALM_IN = 50f
private const val CALM_LONG = 150f
/** Once the screen is covered, a late frame moves the blood by no more than this, so work on the new page never makes it jump. */
private const val LONGEST_STEP = 34f

private val Dark = Color(0xFF4A0410)
private val Clot = Color(0xFF240308)
private val Shine = Color(0xFFFFB3BD)

private enum class Kind { First, Cross, Calm }

/** Kept outside the screen: coming back from picture-in-picture must not play the splash again. */
private object Curtain {
    var first by mutableStateOf(true)
    var seen by mutableIntStateOf(0)
    fun played(turn: Int) { first = false; seen = turn }
}

private class Run(val kind: Kind, val opening: Boolean) {
    // Starts where the first runs already show, so there is blood from the first frame of the new side.
    var age by mutableFloatStateOf(if (kind == Kind.Cross) 45f else 0f)
    var covered by mutableStateOf(kind == Kind.First)
    val long = when (kind) { Kind.First -> FIRST_LONG; Kind.Cross -> CROSS_LONG; Kind.Calm -> CALM_LONG }

    fun step(ms: Float) {
        // Covering the page keeps real time, however slow the frames are.
        age = if (kind == Kind.Cross && age < POUR) (age + ms).coerceAtMost(POUR) else age + ms.coerceAtMost(LONGEST_STEP)
        covered = when (kind) { Kind.First -> age < FIRST_DRAIN_AT; Kind.Cross -> age in POUR..DRAIN_AT; Kind.Calm -> false }
    }
}

/** Drawn over everything: the first splash, then the blood crossing on every change of Nav.crossings. Nothing exists in between. */
@Composable
fun Crossing() {
    val turn = Nav.crossings
    if (!Curtain.first && turn == Curtain.seen) return
    val run = remember(turn) {
        val opening = Curtain.first && turn == Curtain.seen
        val calm = !Settings.bloodEffects.value || !ValueAnimator.areAnimatorsEnabled()
        Run(if (calm) Kind.Calm else if (opening) Kind.First else Kind.Cross, opening)
    }
    LaunchedEffect(turn) {
        try {
            var last = withFrameNanos { it }
            while (run.age < run.long) withFrameNanos { run.step((it - last) / 1e6f); last = it; if (run.age >= if (run.kind == Kind.Calm) CALM_IN else POUR) Nav.arrive() }
        } finally { Nav.arrive(); Curtain.played(turn) }
    }
    val side = Nav.heading
    Spacer(Modifier.fillMaxSize().drawWithCache {
        val scene = Scene(size, density, side)
        onDrawBehind {
            when (run.kind) {
                Kind.First -> splash(run.age)
                Kind.Cross -> breeze(run.age)
                Kind.Calm -> calmFade(scene, run.age, run.opening)
            }
        }
    })
    Shield(run)
}

/** Holds back touches while nothing of the page can be seen. */
@Composable
private fun Shield(run: Run) {
    if (run.covered) Box(Modifier.fillMaxSize().pointerInput(Unit) {
        awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
    })
}

/** Everything that depends only on the size of the screen, made once before the first frame. */
private class Scene(val size: Size, val dp: Float, side: Side) {
    val mid = Offset(size.width / 2, size.height / 2)
    val mark = MarkShape(side, min((if (side == Side.Tube) 84f else 104f) * dp, size.minDimension * 0.34f), fine = true)
    val left = mid.x - mark.wide / 2
    val top = mid.y - mark.tall / 2
    val moving = Path()
}

/** Hojas que salen despedidas desde [from]. */
internal fun DrawScope.thrown(from: Offset, age: Float, life: Float, reach: Float, bead: Float, count: Int, alpha: Float = 1f) {
    val q = age / life
    if (q <= 0f || q >= 1f) return
    val t = age / 1000f
    val p = Path()
    for (k in 0 until count) {
        val a = (k + chance(k, 2.3f)) / count * 2f * PI.toFloat()
        val v = reach * (0.7f + chance(k, 3.3f))
        p.rewind()
        leaf(p, from.x + cos(a) * v * t, from.y + (sin(a) - 0.5f) * v * t + reach * 1.5f * t * t, bead * 2.4f, a + q * 6f)
        drawPath(p, AUTUMN[k % 3], alpha * (1f - q * q))
    }
}

internal val AUTUMN = listOf(Color(0xFFE0452F), Color(0xFFF28C28), Color(0xFFF2B632))

/** Lluvia de hojas sobre toda la zona; [time] en milisegundos. */
internal fun DrawScope.leafFall(p: Path, time: Float, count: Int, big: Float, alpha: Float) {
    for (i in 0 until count) {
        val at = (chance(i, 5f) + time * (0.0005f + 0.0005f * chance(i, 1.7f))) % 1f
        val x = size.width * chance(i, 3f) + sin(time * 0.004f + i) * big * 2f
        p.rewind()
        leaf(p, x, at * (size.height + big * 4f) - big * 2f, big * (0.6f + chance(i, 8f)), time * 0.003f + i)
        drawPath(p, AUTUMN[i % 3], alpha)
    }
}

/** Apertura: resplandor, anillo que se expande, hoja flotando y el nombre. */
private fun DrawScope.splash(age: Float) {
    val seen = 1f - soft(part(age, FIRST_DRAIN_AT, FIRST_LONG))
    val d = density
    val mid = Offset(size.width / 2, size.height / 2)
    drawRect(Brush.radialGradient(listOf(Color(0xFF3D1608), Color(0xFF120704), Color(0xFF070302)), mid, size.height * 0.6f), alpha = seen)
    val ring = part(age, 0f, 1600f)
    drawCircle(Color(0xFFFF7B3A), 70f * d * (0.6f + 1.3f * ring), mid, seen * 0.4f * sin(PI.toFloat() * ring), Stroke(1.5f * d))
    val pop = soft(part(age, 0f, 900f))
    val bob = sin(age / 2200f * 2f * PI.toFloat())
    val shown = pop * seen
    emoji("🍁", mid.x, mid.y - (30f + 4f * bob) * d + (1f - pop) * 10f * d, 56f * d * (0.82f + 0.18f * pop), bob * 6f, shown)
    emoji("Kaze", mid.x, mid.y + (40f + (1f - pop) * 10f) * d, 34f * d, 0f, shown)
}

/** Cambio entre videos y música: fundido corto y una brisa de cinco hojas. */
private fun DrawScope.breeze(age: Float) {
    drawRect(Ink.Back, alpha = soft(part(age, 0f, POUR)) * (1f - soft(part(age, DRAIN_AT, CROSS_LONG))))
    val d = density
    for (i in 0 until 5) {
        val q = part(age, i * 50f, i * 50f + 750f)
        if (q <= 0f || q >= 1f) continue
        val e = 1f - (1f - q) * (1f - q) * (1f - q)
        val x = size.width * (0.2f + 0.6f * chance(i, 1.3f)) + (-20f + 130f * e) * d
        val y = size.height * (0.15f + 0.55f * chance(i, 4.1f)) + (20f - 110f * e) * d
        emoji(if (i % 2 == 0) "🍁" else "🍂", x, y, 24f * d * (0.7f + 0.4f * e), 140f * e, 0.85f * minOf(q / 0.3f, (1f - q) / 0.7f))
    }
}

/** For people who turned the effects or all animations off. */
private fun DrawScope.calmFade(s: Scene, age: Float, opening: Boolean) {
    val seen = (if (opening) 1f else part(age, 0f, CALM_IN)) * (1f - part(age, CALM_IN, CALM_LONG))
    drawRect(Ink.Back, alpha = seen)
    drawMark(s.mark, s.left, s.top, 0f, alpha = seen)
}
