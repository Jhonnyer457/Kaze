package com.kaze.app.ui.shell

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Side
import com.kaze.app.ui.Ink
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/** Blood that has started to dry: the hem along the upper edge of a mark. */
internal val Gore = Color(0xFF7A0A1C)
private const val LANES = 3

@Composable
fun TubeMark(tall: Dp, modifier: Modifier = Modifier, wet: Float = 0.7f, drips: Boolean = false) = SideMark(Side.Tube, tall, modifier, wet, drips)

@Composable
fun MusicMark(tall: Dp, modifier: Modifier = Modifier, wet: Float = 0.7f, drips: Boolean = false) = SideMark(Side.Music, tall, modifier, wet, drips)

/**
 * The mark of [side], [tall] high. [wet] (0..1) is how much blood hangs from it; the blood is drawn below the layout size.
 * [drips] lets it fall slowly, which redraws every frame: only for places shown for a short while.
 */
@Composable
fun SideMark(side: Side, tall: Dp, modifier: Modifier = Modifier, wet: Float = 0.7f, drips: Boolean = false) {
    val time = remember { mutableFloatStateOf(STILL) }
    LaunchedEffect(drips) {
        time.floatValue = STILL
        if (drips) { val from = withFrameMillis { it }; while (true) withFrameMillis { time.floatValue = (it - from).toFloat() } }
    }
    Spacer(modifier.size(if (side == Side.Tube) tall * WIDER else tall, tall).drawWithCache {
        val mark = MarkShape(side, size.height, fine = tall >= 20.dp)
        onDrawBehind { drawMark(mark, 0f, 0f, wet, time.floatValue) }
    })
}

private const val WIDER = 10f / 7f
internal const val STILL = -1f

/** The outlines of one mark at one size, built once; only the hanging blood is rebuilt when it moves. */
internal class MarkShape(side: Side, val tall: Float, private val fine: Boolean, width: Float = 0f) {
    private val tube = side == Side.Tube
    private val seed = if (tube) 2f else 6f
    /** Another [width] makes a plate in the style of the mark. */
    val wide = if (width > 0f) width else if (tube) tall * WIDER else tall
    private val count = if (width > 0f) (LANES * wide / (tall * WIDER)).roundToInt().coerceAtLeast(LANES) else LANES
    private val round = if (tube) tall * 0.28f else tall * 0.5f
    val face = Path().apply { addRoundRect(RoundRect(0f, 0f, wide, tall, CornerRadius(round))) }
    val sign = Path().apply { fillType = PathFillType.EvenOdd; if (!tube) ring(this); play(this, tall * if (tube) 0.21f else 0.14f) }
    val hem = Path().apply { if (fine) dryHem(this) }
    val runs = Path()

    private fun ring(p: Path) {
        val mid = Offset(wide / 2, tall / 2)
        p.addOval(Rect(mid, tall * 0.36f))
        p.addOval(Rect(mid, tall * 0.305f))
    }

    /** A play triangle with soft corners, [r] from its middle to its top. */
    private fun play(p: Path, r: Float) {
        val (l, t, b) = Triple(wide / 2 - r * 0.72f, tall / 2 - r * 1.12f, tall / 2 + r * 1.12f)
        val nose = wide / 2 + r * 1.18f
        val soft = 0.14f
        fun mix(a: Float, z: Float) = a + (z - a) * soft
        val mid = tall / 2
        p.moveTo(l, mix(t, b))
        p.quadraticTo(l, t, mix(l, nose), mix(t, mid))
        p.lineTo(mix(nose, l), mix(mid, t))
        p.quadraticTo(nose, mid, mix(nose, l), mix(mid, b))
        p.lineTo(mix(l, nose), mix(b, mid))
        p.quadraticTo(l, b, l, mix(b, t))
        p.close()
    }

    /** How far the rounded corner lies below the flat edge at [x]. */
    private fun corner(x: Float): Float {
        val d = max(round - x, x - (wide - round))
        return if (d <= 0f) 0f else round - sqrt(max(round * round - d * d, 0f))
    }

    private fun dryHem(p: Path) {
        val steps = 28
        p.moveTo(0f, corner(0f))
        for (k in 1..steps) (wide * k / steps).let { p.lineTo(it, corner(it)) }
        for (k in steps downTo 0) {
            val x = wide * k / steps
            val near = (minOf(x, wide - x) / (tall * 0.2f)).coerceIn(0f, 1f)
            p.lineTo(x, corner(x) + near * tall * (0.045f + 0.035f * sin(x / tall * 9f + seed)))
        }
        p.close()
        hang(p, wide * 0.17f, corner(wide * 0.17f) + tall * 0.02f, tall * 0.36f, tall * 0.035f)
        hang(p, wide * 0.8f, corner(wide * 0.8f) + tall * 0.02f, tall * 0.27f, tall * 0.03f)
    }

    fun bleed(wet: Float, time: Float) {
        runs.rewind()
        if (wet <= 0f) return
        lanes(wet) { x, edge, long, half, i -> if (time < 0f) hang(runs, x, edge, edge + long + tall * 0.05f, half) else fall(i, x, edge, long, half, time) }
    }

    /** Where the runs hang, how long and how thick each is. */
    fun lanes(wet: Float = 0.8f, each: (x: Float, edge: Float, long: Float, half: Float, i: Int) -> Unit) {
        for (i in 0 until count) {
            val inset = if (tube) round * 0.55f else round * 0.3f
            val room = wide - inset * 2
            val x = inset + (i + 0.2f + 0.6f * chance(i, seed)) * room / count
            val edge = tall - corner(x) - tall * 0.05f
            val half = tall * (0.045f + 0.03f * chance(i, seed + 1f))
            val long = tall * (0.16f + 0.3f * chance(i, seed + 5f)) * wet
            each(x, edge, long, half, i)
        }
    }

    /** One run swells, lets a drop go, and draws back. */
    private fun fall(i: Int, x: Float, edge: Float, long: Float, half: Float, time: Float) {
        val turn = 2700f + 3300f * chance(i, seed + 4f)
        val u = ((time + 6000f * chance(i, seed + 7f)) % turn) / turn
        val grown = long * (0.35f + 0.65f * soft(part(u, 0f, 0.5f)) * (1f - soft(part(u, 0.52f, 0.8f))))
        hang(runs, x, edge, edge + grown + tall * 0.05f, half)
        val q = part(u, 0.52f, 0.86f)
        if (q <= 0f || q >= 1f) return
        val y = edge + long + q * q * tall * 0.9f
        val size = half * (1f - soft(part(q, 0.5f, 1f)))
        hang(runs, x, y - size * (2f + 5f * q), y + size, size)
    }
}

internal fun DrawScope.drawMark(m: MarkShape, left: Float, top: Float, wet: Float, time: Float = STILL, alpha: Float = 1f, face: Color = Ink.Blood, sign: Color = Color.White) = translate(left, top) {
    m.bleed(wet, time)
    drawPath(m.runs, face, alpha)
    drawPath(m.face, face, alpha)
    if (wet > 0f) drawPath(m.hem, Gore, alpha)
    drawPath(m.sign, sign, alpha)
}

/**
 * Adds one run of blood from [from] to its round tip at [to], thick at the root and with a bead at the end. Works downwards and
 * upwards; [flare] widens the root where it leaves a sheet. Always clockwise, so runs and sheets in one path join instead of cutting holes.
 */
internal fun hang(p: Path, x: Float, from: Float, to: Float, half: Float, flare: Float = 1f) {
    val way = sign(to - from)
    if (way == 0f || half <= 0f) return
    val s = way * half
    val neck = s * 0.58f
    val bead = s * 0.84f
    val turn = to - bead
    val bend = (to - from) * 0.35f
    p.moveTo(x - s * flare, from)
    p.lineTo(x + s * flare, from)
    p.cubicTo(x + neck, from + bend, x + neck, turn - bend, x + bead, turn)
    p.cubicTo(x + bead, turn + bead * 1.333f, x - bead, turn + bead * 1.333f, x - bead, turn)
    p.cubicTo(x - neck, turn - bend, x - neck, from + bend, x - s * flare, from)
    p.close()
}

/** The same "random" number (0..1) every time for the same thing. */
internal fun chance(i: Int, seed: Float): Float { val n = sin(i * 12.9898f + seed * 78.233f) * 437.585f; return n - floor(n) }
internal fun part(at: Float, from: Float, to: Float) = ((at - from) / (to - from)).coerceIn(0f, 1f)
internal fun soft(q: Float) = q * q * (3f - 2f * q)
