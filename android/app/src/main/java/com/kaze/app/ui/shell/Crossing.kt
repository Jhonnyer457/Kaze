package com.kaze.app.ui.shell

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
private const val FIRST_DRAIN_AT = 760f
private const val FIRST_LONG = 1100f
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
                Kind.First -> firstSplash(scene, run.age)
                Kind.Cross -> crossing(scene, run.age)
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
    val pour = Sheet(size, dp, 3.1f)
    val drain = Sheet(size, dp, 7.5f)
    val blood = Brush.verticalGradient(listOf(Ink.Blood, Color(0xFF930B20), Dark), 0f, size.height)
    val splat = Path().apply { splat(this, mid.x, mid.y, mark.wide * 0.8f, 4.2f); for (i in 0 until 4) clotRun(this, i) }
    val stains = Path().apply { for (i in 0 until 7) stain(this, i) }
    val moving = Path()

    /** The dark stain behind the mark also runs. */
    private fun clotRun(p: Path, i: Int) {
        val r = mark.wide * 0.8f
        hang(p, mid.x + r * (-0.42f + 0.27f * i), mid.y + r * 0.35f, mid.y + r * (0.95f + 0.6f * chance(i, 2.9f)), r * (0.035f + 0.035f * chance(i, 6.7f)), 2f)
    }

    private fun stain(p: Path, i: Int) {
        val x = size.width * (i + 0.15f + 0.7f * chance(i, 1.4f)) / 7f
        val y = size.height * (0.12f + ((i * 0.618f + 0.3f) % 1f) * 0.7f)
        val r = (7f + 15f * chance(i, 8.8f)) * dp
        splat(p, x, y, r, i + 11f)
        hang(p, x, y, y + r * (1.8f + 2.6f * chance(i, 2.9f)), r * 0.2f)
    }
}

/** A splash seen from above: a body with uneven lobes and a few loose drops. Clockwise, like [hang]. */
private fun splat(p: Path, x: Float, y: Float, r: Float, seed: Float) {
    val (points, fingers) = 72 to 13
    val turn = 2 * PI.toFloat()
    // Worked out once: this runs in the first frame of a crossing, which must not be late.
    val at = FloatArray(fingers) { turn * (it + 0.7f * chance(it, seed)) / fingers }
    val thick = FloatArray(fingers) { 0.12f + 0.12f * chance(it, seed + 2f) }
    val high = FloatArray(fingers) { 0.3f * chance(it, seed + 1f) * chance(it, seed + 6f) }
    fun reach(angle: Float): Float {
        var far = 0.7f + 0.04f * sin(angle * 3 + seed)
        for (j in 0 until fingers) {
            val off = angle - at[j]
            val d = (off - turn * kotlin.math.round(off / turn)) / thick[j]
            far += exp(-d * d) * high[j]
        }
        return far * r
    }
    val rim = FloatArray(points) { reach(turn * it / points) }
    fun px(k: Int) = x + cos(turn * k / points) * rim[k % points]
    fun py(k: Int) = y + sin(turn * k / points) * rim[k % points]
    p.moveTo((px(0) + px(1)) / 2, (py(0) + py(1)) / 2)
    for (k in 1..points) p.quadraticTo(px(k), py(k), (px(k) + px(k + 1)) / 2, (py(k) + py(k + 1)) / 2)
    p.close()
    for (j in 0 until fingers step 2) {
        val angle = at[j]
        val far = r * (1.06f + 0.34f * chance(j, seed + 3f))
        p.addOval(Rect(Offset(x + cos(angle) * far, y + sin(angle) * far), r * (0.025f + 0.05f * chance(j, seed + 4f))), Path.Direction.Clockwise)
    }
}

/** A sheet of blood that falls in lanes: some run ahead as drips, the brim between them follows. */
private class Sheet(private val size: Size, dp: Float, private val seed: Float) {
    private val points = 56
    val lanes = (size.width / (30f * dp)).toInt().coerceIn(8, 26)
    val x = FloatArray(lanes) { (it + 0.5f + (chance(it, seed + 3f) - 0.5f) * 0.6f) * size.width / lanes }
    val wide = FloatArray(lanes) { size.width / lanes * (0.34f + 0.46f * chance(it, seed)) }
    private val lag = FloatArray(lanes) { chance(it, seed + 9f) * 0.45f }
    private val pull = FloatArray((points + 1) * lanes) { val i = it % lanes; val d = (across(it / lanes) - x[i]) / wide[i]; exp(-d * d * 1.6f) }
    private val edge = FloatArray(points + 1)
    val tip = FloatArray(lanes)
    private val spare = size.height * 0.05f + 40f * dp
    var brim = 0f; private set

    private fun across(k: Int) = size.width * k / points

    private fun fallen(t: Float, lag: Float): Float {
        val q = (t * 1.65f - lag * 0.65f).coerceIn(0f, 1f)
        return q * q * (1.9f - 0.9f * q) * (size.height + spare * 2) - spare
    }

    private fun shape(t: Float, brimLag: Float, laneLag: Float, way: Float) {
        brim = fallen(t, brimLag)
        for (i in 0 until lanes) {
            // Runs are only so long: endless ones look like bars.
            val longest = size.height * (0.1f + 0.24f * chance(i, seed + 6f))
            tip[i] = fallen(t, laneLag + lag[i]).coerceIn(brim - longest, brim + longest)
        }
        val sway = 4f * t * (1f - t) * size.height * 0.05f
        for (k in 0..points) {
            val base = brim + sin(k.toFloat() / points * 8.2f + seed) * sway
            var bulge = 0f
            for (i in 0 until lanes) bulge += pull[k * lanes + i] * ((tip[i] - base) * way * 0.5f).coerceIn(0f, wide[i] * 0.8f)
            edge[k] = base + bulge * way
        }
    }

    private fun near(i: Int) = edge[(x[i] / size.width * points).toInt().coerceIn(0, points)]

    /** Blood from above the screen down to a wet, dripping edge. */
    fun pour(p: Path, t: Float) {
        shape(t, 0.5f, 0f, 1f)
        p.rewind()
        p.moveTo(-spare, -spare * 2)
        p.lineTo(size.width + spare, -spare * 2)
        p.lineTo(size.width + spare, edge[points])
        p.lineTo(size.width, edge[points])
        for (k in points downTo 1) p.quadraticTo(across(k), edge[k], (across(k) + across(k - 1)) / 2, (edge[k] + edge[k - 1]) / 2)
        p.lineTo(-spare, edge[0])
        p.close()
        for (i in 0 until lanes) near(i).let { if (tip[i] > it) hang(p, x[i], it - wide[i] * 0.5f, tip[i], wide[i] * 0.42f, 1.5f) }
    }

    /** What is left of the sheet while it drains: strands trail above the brim. */
    fun drain(p: Path, t: Float, runs: Boolean = true) {
        shape(t, 0.3f, 0.5f, -1f)
        p.rewind()
        p.moveTo(-spare, edge[0])
        p.lineTo(0f, edge[0])
        for (k in 0 until points) p.quadraticTo(across(k), edge[k], (across(k) + across(k + 1)) / 2, (edge[k] + edge[k + 1]) / 2)
        p.lineTo(size.width + spare, edge[points])
        p.lineTo(size.width + spare, size.height + spare * 2)
        p.lineTo(-spare, size.height + spare * 2)
        p.close()
        if (runs) for (i in 0 until lanes) near(i).let { if (tip[i] < it) hang(p, x[i], it + wide[i] * 0.4f, tip[i], wide[i] * 0.3f, 2f) }
    }
}

private fun DrawScope.crossing(s: Scene, age: Float) {
    val drain = part(age, DRAIN_AT, DRAINED)
    if (drain > 0f) drawPath(s.stains, Ink.Blood, 0.85f * (1f - soft(part(age, DRAINED - 100f, CROSS_LONG))))
    if (drain >= 1f) return
    if (age < POUR) pourSheet(s, age / POUR) else if (drain > 0f) drainSheet(s, drain) else drawRect(s.blood)
    streaks(s, age, if (age < POUR) s.pour.brim else size.height, if (drain > 0f) s.drain.brim else 0f)
    if (age > LOGO_AT) emblem(s, age, drain)
}

private fun DrawScope.pourSheet(s: Scene, t: Float) {
    s.pour.pour(s.moving, t)
    // The same shape a little lower in a brighter red leaves a lit lip along the whole wet edge.
    translate(top = 3f * s.dp) { drawPath(s.moving, Ink.Bright) }
    drawPath(s.moving, s.blood)
    val sheet = s.pour
    for (i in 0 until sheet.lanes) {
        val w = sheet.wide[i]
        val x = sheet.x[i] - w * 0.14f
        val y = sheet.tip[i]
        if (y > sheet.brim + w) drawLine(Shine, Offset(x, y - w * 0.95f), Offset(x, y - w * 0.4f), w * 0.09f, StrokeCap.Round, alpha = 0.75f)
    }
}

private fun DrawScope.drainSheet(s: Scene, t: Float) {
    s.drain.drain(s.moving, t)
    translate(top = -3f * s.dp) { drawPath(s.moving, Ink.Bright) }
    drawPath(s.moving, s.blood)
}

/** Light running down inside the sheet, so it stays liquid while it covers the screen. */
private fun DrawScope.streaks(s: Scene, age: Float, floor: Float, roof: Float) {
    val sheet = s.pour
    for (i in 0 until sheet.lanes step 2) {
        val at = (age * (0.0005f + 0.0004f * chance(i, 1.7f)) + chance(i, 5f)) % 1f
        val low = min(at * size.height * 1.25f, floor - sheet.wide[i])
        val high = max(low - size.height * 0.14f, roof + sheet.wide[i])
        if (low - high < 12f * s.dp) continue
        val thick = sheet.wide[i] * 0.3f
        drawLine(Ink.Bright, Offset(sheet.x[i], high), Offset(sheet.x[i], low), thick, StrokeCap.Round, alpha = 0.2f)
    }
}

/** The new side's mark lands in the blood, throws it aside, and later sinks with it. */
private fun DrawScope.emblem(s: Scene, age: Float, drain: Float) {
    val seen = part(age, LOGO_AT, LOGO_AT + 70f) * (1f - soft(part(drain, 0.05f, 0.42f)))
    if (seen <= 0f) return
    translate(top = drain * drain * size.height * 0.3f) {
        val land = landing(part(age, LOGO_AT, LOGO_AT + 260f))
        scale(0.55f + 0.45f * land, s.mid) {
            drawPath(s.splat, Clot, seen)
            drawMark(s.mark, s.left, s.top, soft(part(age, LOGO_AT + 80f, DRAIN_AT)), alpha = seen)
        }
        thrown(s.mid, age - LOGO_AT, 620f, s.mark.tall * 2.3f, 3.4f * s.dp, 18, seen)
    }
}

/** Goes a little past its place and settles. */
private fun landing(q: Float): Float { val p = q - 1f; return 1f + 2.4f * p * p * p + 1.4f * p * p }

/** Drops thrown out from [from] that fall and shrink. [reach] is how far they get in a second. */
internal fun DrawScope.thrown(from: Offset, age: Float, life: Float, reach: Float, bead: Float, count: Int, alpha: Float = 1f) {
    val q = age / life
    if (q <= 0f || q >= 1f) return
    val t = age / 1000f
    for (k in 0 until count) {
        val angle = (k + chance(k, 2.3f)) / count * 2f * PI.toFloat()
        val speed = reach * (0.7f + 1.4f * chance(k, 3.3f))
        val vx = cos(angle) * speed
        val vy = sin(angle) * speed - reach * 0.5f
        val fall = reach * 3f
        val at = Offset(from.x + vx * t, from.y + vy * t + fall * t * t / 2)
        val r = bead * (1f - q * 0.7f) * (0.6f + 0.8f * chance(k, 4.3f))
        drawLine(Ink.Bright, Offset(at.x - vx * 0.03f, at.y - (vy + fall * t) * 0.03f), at, r * 0.9f, StrokeCap.Round, alpha = alpha * (1f - q * q))
        drawCircle(Ink.Bright, r, at, alpha * (1f - q * q))
    }
}

/** Black, blood runs down and fills the shape of the mark, then all of it drains away. */
private fun DrawScope.firstSplash(s: Scene, age: Float) {
    val drain = part(age, FIRST_DRAIN_AT, FIRST_LONG)
    if (drain >= 1f) return
    if (drain > 0f) {
        s.drain.drain(s.moving, drain)
        drawPath(s.moving, Ink.Blood)
        s.drain.drain(s.moving, drain, runs = false)
        translate(top = 18f * s.dp) { drawPath(s.moving, Ink.Deep) }
    } else drawRect(Ink.Deep)
    if (age < FILLED) streams(s, age)
    val seen = 1f - soft(part(drain, 0.05f, 0.42f))
    if (seen <= 0f) return
    translate(top = drain * drain * size.height * 0.3f) {
        if (age >= FILLED) return@translate drawMark(s.mark, s.left, s.top, soft(part(age, FILLED - 40f, FIRST_DRAIN_AT)), alpha = seen)
        fillFront(s, soft(part(age, FILL_AT, FILLED)))
        clipPath(s.moving) { drawMark(s.mark, s.left, s.top, 0f) }
    }
}

private fun DrawScope.streams(s: Scene, age: Float) {
    s.moving.rewind()
    for (i in 0 until 3) {
        val late = 60f * chance(i, 3.9f)
        val head = part(age, late, FILL_AT + late)
        val tail = part(age, 250f + late, FILLED - 60f + late)
        // Ends inside the mark, where the filled part hides the tip.
        val end = s.top + s.mark.tall * 0.12f
        val from = -20f * s.dp + tail * tail * (end + 20f * s.dp)
        val to = -10f * s.dp + head * head * (end + 10f * s.dp)
        if (to > from) hang(s.moving, s.left + s.mark.wide * (0.26f + 0.25f * i), from, to, (2.5f + 3f * chance(i, 6.1f)) * s.dp)
    }
    drawPath(s.moving, Ink.Blood)
}

/** The part of the mark that blood has reached: a wavy edge that runs ahead in places. */
private fun fillFront(s: Scene, q: Float) {
    val tall = s.mark.tall
    val far = tall * 0.4f
    s.moving.rewind()
    s.moving.moveTo(s.left - tall, s.top - tall)
    s.moving.lineTo(s.left + s.mark.wide + tall, s.top - tall)
    for (k in 24 downTo 0) {
        val x = s.left + s.mark.wide * k / 24f
        val ahead = 0.5f + 0.3f * sin(k * 0.52f + 1f) + 0.2f * sin(k * 0.95f + 4f)
        s.moving.lineTo(if (k == 24) x + tall else if (k == 0) x - tall else x, s.top - far + q * (tall + far) + ahead * far * 4f * q * (1f - q))
    }
    s.moving.close()
}

/** For people who turned the effects or all animations off. */
private fun DrawScope.calmFade(s: Scene, age: Float, opening: Boolean) {
    val seen = (if (opening) 1f else part(age, 0f, CALM_IN)) * (1f - part(age, CALM_IN, CALM_LONG))
    drawRect(Ink.Back, alpha = seen)
    drawMark(s.mark, s.left, s.top, 0f, alpha = seen)
}
