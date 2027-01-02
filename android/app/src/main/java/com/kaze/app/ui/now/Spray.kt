package com.kaze.app.ui.now

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.kaze.app.play.Sound
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Grains that rise out of the small player with the song: low notes on the left, high ones on the right.
 * Nothing is made anew once it runs. MOST sets how many there are, REACH how high the loudest leap.
 */
@Stable
internal class Spray(seed: Int = 7) {
    private val x = FloatArray(MOST)
    private val life = FloatArray(MOST)
    private val pace = FloatArray(MOST)
    private val sway = FloatArray(MOST)
    private val high = FloatArray(MOST)
    private val kind = IntArray(MOST)
    private val bands = FloatArray(Sound.BANDS)
    private val dice = Random(seed)
    private var time = 0f
    private var beat = 0f
    private var usual = 0f
    /** 0 while the song rests, 1 while it plays. */
    private var alive = 0f
    /** Goes up with every step, for the drawing to follow. */
    var moved by mutableIntStateOf(0); private set

    val points = Array(TONES * SIZES) { FloatArray(MOST * 2) }
    val used = IntArray(TONES * SIZES)

    init {
        for (i in 0 until MOST) {
            x[i] = dice.nextFloat(); life[i] = dice.nextFloat(); pace[i] = 0.35f + dice.nextFloat() * 0.75f
            sway[i] = dice.nextFloat() * TURN; high[i] = 0.35f + dice.nextFloat() * 0.65f; kind[i] = if (dice.nextFloat() < 0.7f) 0 else 1
        }
    }

    /** False once all grains have sunk. */
    fun step(seconds: Float, heard: FloatArray, kick: Float, playing: Boolean): Boolean {
        val dt = seconds.coerceIn(0.001f, 0.05f)
        time += dt
        alive += ((if (playing) 1f else 0f) - alive) * ease(dt, if (playing) 3f else 2.2f)
        for (b in bands.indices) { val to = heard.getOrElse(b) { 0f }; bands[b] += (to - bands[b]) * ease(dt, if (to > bands[b]) 24f else 5f) }
        val jump = kick - usual
        usual += jump * ease(dt, 4f)
        beat = maxOf(beat * exp(-dt * 5f), (jump * 1.7f).coerceIn(0f, 1f))
        for (i in 0 until MOST) {
            life[i] += dt * pace[i] * (0.7f + beat * 0.9f)
            if (life[i] >= 1f) { life[i] -= 1f; x[i] = dice.nextFloat() }
        }
        moved++
        return playing || alive > 0.01f
    }

    /** Lays the grains out over a player of [wide] by [tall]; they may leap [over] its upper edge. */
    fun lay(wide: Float, tall: Float, over: Float) {
        used.fill(0)
        if (alive < 0.01f) return
        for (i in 0 until MOST) {
            val at = x[i] * (Sound.BANDS - 1)
            val b = at.toInt().coerceAtMost(Sound.BANDS - 2)
            val loud = bands[b] + (bands[b + 1] - bands[b]) * (at - b)
            // Squared, so that the loud notes stand out as peaks.
            val top = (0.10f + loud * loud * 1.5f + beat * 0.30f).coerceAtMost(1f) * high[i] * alive * (tall + over)
            val t = life[i]
            val rise = 1f - (1f - t) * (1f - t)
            val lit = (1f - t) * alive * (0.55f + loud)
            // Dim behind the words, which start after the disc.
            val tone = if (lit > 0.62f && x[i] !in 0.12f..0.66f) 2 else if (lit > 0.28f) 1 else 0
            val into = tone * SIZES + kind[i]
            val n = used[into]
            points[into][n] = (EDGE + x[i] * (1f - 2 * EDGE)) * wide + sin(time * 1.6f + sway[i] + t * 4f) * tall * 0.07f
            points[into][n + 1] = tall - rise * top
            used[into] = n + 2
        }
    }

    private fun ease(dt: Float, rate: Float) = 1f - exp(-dt * rate)

    companion object {
        const val TONES = 3
        const val SIZES = 2
        private const val MOST = 300
        /** Kept free of grains at both ends, where the player is round. */
        private const val EDGE = 0.035f
        private const val TURN = (2 * PI).toFloat()
    }
}

private val REACH = 16.dp
private val tones = arrayOf(Color(0x59801022), Color(0x99D0152F), Color(0xE6FF6A72))
private val widths = floatArrayOf(1.6f, 2.6f)

@Composable
internal fun SprayField(spray: Spray, modifier: Modifier) {
    val paints = remember { Array(Spray.TONES * Spray.SIZES) { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = tones[it / Spray.SIZES].toArgb() } } }
    Canvas(modifier) {
        spray.moved
        for (i in paints.indices) paints[i].strokeWidth = widths[i % Spray.SIZES] * density
        spray.lay(size.width, size.height, REACH.toPx())
        drawIntoCanvas { for (i in paints.indices) if (spray.used[i] > 0) it.nativeCanvas.drawPoints(spray.points[i], 0, spray.used[i], paints[i]) }
    }
}
