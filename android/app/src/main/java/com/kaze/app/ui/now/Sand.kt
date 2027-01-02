package com.kaze.app.ui.now

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Sand hovering around the disc. Plain Kotlin: no Android, no allocation after creation.
 * All lengths are in disc radiuses, so one field fits any screen. Call [step] once per frame, then draw
 * the first [used] numbers (x, y, x, y ...) of every array in [points]; a bucket is size * LIGHTS + light.
 *
 * To change the look: RINGS and REACH set the field, the *_HEIGHT values the waves, THUMP_HEIGHT the leap on a beat, STIFF how much grains lag.
 */
class Sand(private val most: Int = 4200, seed: Int = 33) {
    val points = Array(SIZES * LIGHTS) { FloatArray(most * 2) }
    val used = IntArray(SIZES * LIGHTS)

    /** How many grains move and are drawn. */
    var grains = most; private set

    private val homeX = FloatArray(most)
    private val homeY = FloatArray(most)
    private val outX = FloatArray(most)
    private val outY = FloatArray(most)
    private val x = FloatArray(most)
    private val y = FloatArray(most)
    private val speedX = FloatArray(most)
    private val speedY = FloatArray(most)
    private val spoke = IntArray(most)
    private val ring = IntArray(most)
    private val swellAt = FloatArray(most)
    private val waveAt = FloatArray(most)
    private val crossAt = FloatArray(most)
    private val glintAt = FloatArray(most)
    private val driftAt = FloatArray(most)
    private val driftAt2 = FloatArray(most)
    private val tone = FloatArray(most)
    private val kind = IntArray(most)

    private val bands = FloatArray(BANDS)
    private val around = FloatArray(SPOKES)
    private val spare = FloatArray(SPOKES)
    private val push = FloatArray(PUSHES)
    private val rippleAt = FloatArray(RIPPLES)
    private val ripplePower = FloatArray(RIPPLES)
    private var nextRipple = 0
    private var usualKick = 0f
    /** The bass beat of this moment, 0..1: up at once, gone in a third of a second. */
    var thump = 0f; private set
    private val leap = FloatArray(PUSHES)
    private var sinceKick = 1f
    private var alive = 0f

    // Where each wave is in its turn, counted in steps of the sine table.
    private var swellNow = 0f
    private var waveNow = 0f
    private var crossNow = 0f
    private var glintNow = 0f
    private var driftNow = 0f
    private var driftNow2 = 0f

    init {
        val dice = Random(seed)
        val gap = (REACH - EDGE) / RINGS
        for (i in 0 until most) {
            // Dense beside the disc, nothing left at the outer edge.
            val along = 1f - (1f - dice.nextFloat()).pow(1f / 2.7f)
            val r = EDGE + (((along * RINGS).toInt() + 0.5f) + (dice.nextFloat() - dice.nextFloat()) * 0.45f) * gap
            val a = dice.nextFloat() * TURN
            outX[i] = sin(a); outY[i] = cos(a)
            homeX[i] = outX[i] * r; homeY[i] = outY[i] * r
            spoke[i] = (a / TURN * SPOKES).toInt() and (SPOKES - 1)
            ring[i] = ((r - 1f) / (REACH - 1f) * PUSHES).toInt().coerceIn(0, PUSHES - 1)
            // Whole numbers of waves around the disc, so there is no seam.
            swellAt[i] = table(r * TURN / 0.66f + 2 * a)
            waveAt[i] = table(r * TURN / 0.36f + 3 * a)
            crossAt[i] = table(r * TURN / 0.52f + 9 * TURN - 5 * a + TURN)
            glintAt[i] = dice.nextFloat() * TABLE
            driftAt[i] = table(20f + homeX[i] * 3.1f + homeY[i] * 1.9f)
            driftAt2[i] = table(20f - homeX[i] * 1.7f + homeY[i] * 2.7f)
            val luck = dice.nextFloat()
            kind[i] = if (luck < 0.55f) 0 else if (luck < 0.90f) 1 else 2
            tone[i] = 0.10f + dice.nextFloat().pow(2.2f) * 0.62f + (1f - along) * 0.16f - along * 0.14f
        }
    }

    /** Fewer grains when the phone cannot keep up. They lie in random order, so the field thins evenly. */
    fun lighten() { grains = (grains * 0.85f).toInt().coerceAtLeast(minOf(LEAST, most)) }

    /** More of them again once frames come in time. */
    fun thicken() { grains = (grains * 1.1f).toInt().coerceAtMost(most) }

    /** Moves everything on by [seconds] and lays out the points for a disc of [radius] pixels. False once it has come to rest. */
    fun step(seconds: Float, heard: FloatArray, kick: Float, playing: Boolean, radius: Float): Boolean {
        val dt = if (seconds > 0.001f) minOf(seconds, 0.05f) else 0.001f
        alive += ((if (playing) 1f else 0f) - alive) * ease(dt, if (playing) 3f else 1.3f)
        listen(dt, heard)
        ripple(dt, clean(kick))
        val low = (bands[0] + bands[1] + bands[2] + bands[3] + bands[4]) / 5f
        val high = (bands[22] + bands[24] + bands[26] + bands[28]) / 4f
        turn(dt, low)
        val fastest = move(dt, low * low, high, radius)
        return playing || alive > 0.004f || fastest > 0.002f
    }

    private fun listen(dt: Float, heard: FloatArray) {
        val rise = ease(dt, 32f)
        val fall = ease(dt, 5.5f)
        for (b in 0 until BANDS) {
            val to = if (b < heard.size) clean(heard[b]) else 0f
            bands[b] += (to - bands[b]) * (if (to > bands[b]) rise else fall)
        }
        // Low notes at the bottom, high ones at the top, the same on both sides.
        for (s in 0 until SPOKES) {
            val half = if (s <= SPOKES / 2) s else SPOKES - s
            val at = half * (BANDS - 1f) / (SPOKES / 2)
            val b = at.toInt().coerceAtMost(BANDS - 2)
            val f = at - b
            val v = bands[b] + (bands[b + 1] - bands[b]) * f * f * (3 - 2 * f)
            spare[s] = v * v * 1.25f
        }
        for (s in 0 until SPOKES) around[s] = (spare[(s - 3) and LAST] + 2 * spare[(s - 1) and LAST] + 2 * spare[s] + 2 * spare[(s + 1) and LAST] + spare[(s + 3) and LAST]) / 8f
    }

    /** A sudden low beat sends a ring outward through the grains. */
    private fun ripple(dt: Float, kick: Float) {
        val jump = kick - usualKick
        usualKick += jump * ease(dt, 4f)
        sinceKick += dt
        thump *= exp(-dt * 7f)
        if (thump < 0.002f) thump = 0f
        if (jump > 0.10f && sinceKick > 0.24f) {
            rippleAt[nextRipple] = 0.94f
            val power = (0.30f + jump * 1.1f).coerceAtMost(1f)
            ripplePower[nextRipple] = power
            thump = maxOf(thump, power)
            nextRipple = (nextRipple + 1) % RIPPLES
            sinceKick = 0f
        }
        // The grains beside the disc leap the farthest, like those on a loudspeaker.
        for (p in 0 until PUSHES) { val near = 1f - p / PUSHES.toFloat(); push[p] = 0f; leap[p] = thump * near * near }
        for (n in 0 until RIPPLES) {
            if (ripplePower[n] <= 0f) continue
            rippleAt[n] += dt * 1.15f
            val left = 1f - (rippleAt[n] - 1f) / (REACH - 1f)
            if (left <= 0f) { ripplePower[n] = 0f; continue }
            for (p in 0 until PUSHES) {
                val d = (1f + (p + 0.5f) / PUSHES * (REACH - 1f) - rippleAt[n]) / 0.15f
                if (d > -1f && d < 1f) push[p] += (1 - d * d) * (1 - d * d) * ripplePower[n] * minOf(left * 1.4f, 1f)
            }
        }
    }

    private fun turn(dt: Float, low: Float) {
        val t = dt * alive * TABLE
        swellNow = wrap(swellNow - t * (0.22f + low * 0.10f))
        waveNow = wrap(waveNow - t * 0.52f)
        crossNow = wrap(crossNow + t * 0.31f)
        glintNow = wrap(glintNow + t * 1.7f)
        driftNow = wrap(driftNow + t * 0.11f)
        driftNow2 = wrap(driftNow2 - t * 0.083f)
    }

    private fun move(dt: Float, low: Float, high: Float, radius: Float): Float {
        used.fill(0)
        var fastest = 0f
        // Springs solved for the end of the frame: they cannot overshoot into noise at any frame length.
        val k0 = STIFF * 1.7f; val k1 = STIFF; val k2 = STIFF * 0.6f
        val c0 = 1.5f * sqrt(k0); val c1 = 1.5f * sqrt(k1); val c2 = 1.5f * sqrt(k2)
        val swellHeight = SWELL_HEIGHT * (0.12f + 1.1f * low)
        val glintHeight = GLINT_HEIGHT * (0.10f * alive + high * 1.6f)
        for (i in 0 until grains) {
            val loud = around[spoke[i]]
            val waveHeight = WAVE_HEIGHT * (0.22f + loud)
            val s = (swellAt[i] + swellNow).toInt()
            val w = (waveAt[i] + waveNow).toInt()
            val c = (crossAt[i] + crossNow).toInt()
            val g = (glintAt[i] + glintNow).toInt()
            val swell = SINE[s and MASK]
            val wave = SINE[w and MASK] * 0.80f + SINE[c and MASK] * 0.34f
            val shove = push[ring[i]]
            val hit = leap[ring[i]]
            val glint = SINE[g and MASK] * glintHeight * (0.3f + loud)
            // Out from the disc and along it, a quarter turn apart: grains circle like water under a wave.
            val out = swell * swellHeight * (0.55f + loud * 0.6f) + wave * waveHeight * (1f + hit * 0.5f) + shove * PUSH_HEIGHT + hit * THUMP_HEIGHT * (0.5f + loud) + glint
            val along = SINE[(s + QUARTER) and MASK] * swellHeight * 0.45f + SINE[(w + QUARTER) and MASK] * waveHeight * 0.5f + SINE[(g + QUARTER) and MASK] * glintHeight * 0.5f
            // Two crossing flows without sources or sinks, so quiet sand floats and never piles up.
            val d1 = SINE[(driftAt[i] + driftNow).toInt() and MASK] * DRIFT
            val d2 = SINE[(driftAt2[i] + driftNow2).toInt() and MASK] * DRIFT
            val toX = outX[i] * out + outY[i] * along + d1 * 0.52f + d2 * 0.85f
            val toY = outY[i] * out - outX[i] * along - d1 * 0.85f + d2 * 0.53f
            val size = kind[i]
            val k = if (size == 0) k0 else if (size == 1) k1 else k2
            val damp = if (size == 0) c0 else if (size == 1) c1 else c2
            val hold = 1f / (1f + dt * damp + dt * dt * k)
            val sx = (speedX[i] + dt * k * (toX - x[i])) * hold
            val sy = (speedY[i] + dt * k * (toY - y[i])) * hold
            speedX[i] = sx; speedY[i] = sy
            x[i] += sx * dt; y[i] += sy * dt
            val fast = abs(sx) + abs(sy)
            if (fast > fastest) fastest = fast

            // Crests catch the light, troughs fall into the dark.
            val lit = tone[i] + (wave * (0.10f + loud * 0.62f) + swell * low * 0.30f) + shove * 0.34f + hit * 0.22f + loud * 0.10f
            val light = if (lit < 0.22f) 0 else if (lit < 0.46f) 1 else if (lit < 0.74f) 2 else 3
            val bucket = size * LIGHTS + light
            val at = used[bucket]
            val into = points[bucket]
            into[at] = (homeX[i] + x[i]) * radius
            into[at + 1] = (homeY[i] + y[i]) * radius
            used[bucket] = at + 2
        }
        return fastest
    }

    private fun wrap(v: Float): Float = if (v < 0f) v + TABLE else if (v >= TABLE) v - TABLE else v
    private fun ease(dt: Float, rate: Float): Float = 1f - exp(-dt * rate)
    /** Not a number and out of range both become something safe. */
    private fun clean(v: Float): Float = if (v > 0f) minOf(v, 1f) else 0f
    private fun table(angle: Float): Float = (angle / TURN * TABLE).mod(TABLE.toFloat())

    companion object {
        const val SIZES = 3
        const val LIGHTS = 4
        /** Grain widths in dp, one for each size. */
        val WIDTHS = floatArrayOf(1.0f, 1.5f, 2.2f)

        private const val RINGS = 34
        private const val EDGE = 1.0f
        private const val REACH = 2.3f
        private const val LEAST = 2000
        private const val SWELL_HEIGHT = 0.100f
        private const val WAVE_HEIGHT = 0.088f
        private const val GLINT_HEIGHT = 0.016f
        private const val PUSH_HEIGHT = 0.085f
        private const val THUMP_HEIGHT = 0.080f
        private const val DRIFT = 0.016f
        private const val STIFF = 130f

        private const val BANDS = 32
        private const val SPOKES = 256
        private const val LAST = SPOKES - 1
        private const val PUSHES = 128
        private const val RIPPLES = 5
        private const val TABLE = 1024
        private const val MASK = TABLE - 1
        private const val QUARTER = TABLE / 4
        private const val TURN = (2 * PI).toFloat()
        private val SINE = FloatArray(TABLE) { sin(it * 2 * PI / TABLE).toFloat() }
    }
}
