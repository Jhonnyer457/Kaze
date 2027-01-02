package com.kaze.app.play

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What the speakers play right now, measured from the player's own samples.
 * A screen that draws waves calls [watch] with true while visible, then [now] once per frame.
 */
object Sound {
    const val BANDS = 32
    /** Each band is 0..1, low notes first. [level] is overall loudness, [kick] how hard the bass hits, both 0..1. */
    class Beat(val atUs: Long, val bands: FloatArray, val level: Float, val kick: Float)

    private const val HELD = 256
    private val ring = arrayOfNulls<Beat>(HELD)
    @Volatile private var put = 0
    @Volatile private var clockUs = Long.MIN_VALUE
    @Volatile private var clockNs = 0L
    @Volatile var playing = false; internal set
    @Volatile internal var watched = false; private set
    private val silence = Beat(0, FloatArray(BANDS), 0f, 0f)

    private val watchers = HashSet<Any>()
    /** The sound is only taken apart while someone [who] draws it wants it. */
    @Synchronized fun watch(who: Any, on: Boolean) { if (on) watchers += who else watchers -= who; watched = watchers.isNotEmpty() }

    fun now(): Beat {
        if (!playing || clockUs == Long.MIN_VALUE) return silence
        val t = clockUs + (System.nanoTime() - clockNs) / 1000
        var best: Beat? = null
        for (b in ring) if (b != null && b.atUs <= t && (best == null || b.atUs > best.atUs)) best = b
        return best?.takeIf { t - it.atUs < 200_000 } ?: silence
    }

    internal fun tick(us: Long) { clockUs = us; clockNs = System.nanoTime() }
    internal fun add(b: Beat) { ring[put % HELD] = b; put++ }
    internal fun clear() { ring.fill(null); clockUs = Long.MIN_VALUE }
}

@UnstableApi
internal class ListeningSink(sink: AudioSink) : ForwardingAudioSink(sink) {
    private var rate = 0
    private var channels = 0
    private var plain = false
    private var lastUs = Long.MIN_VALUE
    private val window = FloatArray(N)
    private var filled = 0
    private val shape = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / (N - 1))).toFloat() }
    private val re = FloatArray(N)
    private val im = FloatArray(N)
    /** The strongest bass of the last seconds, which a beat is measured against. */
    private var deepest = 0f

    override fun configure(config: AudioSink.AudioSinkConfig) {
        rate = config.format.sampleRate; channels = config.format.channelCount; plain = config.format.pcmEncoding == C.ENCODING_PCM_16BIT
        super.configure(config)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        if (Sound.watched && plain && channels > 0 && presentationTimeUs != lastUs) { lastUs = presentationTimeUs; listen(buffer, presentationTimeUs) }
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long = super.getCurrentPositionUs(sourceEnded).also { if (it != AudioSink.CURRENT_POSITION_NOT_SET) Sound.tick(it) }
    override fun flush() { Sound.clear(); filled = 0; deepest = 0f; lastUs = Long.MIN_VALUE; super.flush() }

    private fun listen(buffer: ByteBuffer, atUs: Long) {
        val s = buffer.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer()
        val frames = s.remaining() / channels
        for (f in 0 until frames) {
            var sum = 0f
            for (c in 0 until channels) sum += s.get(f * channels + c)
            window[filled++] = sum / channels / 32768f
            if (filled == N) {
                Sound.add(measure(atUs + (f - N / 2) * 1_000_000L / rate))
                window.copyInto(window, 0, HOP, N); filled = N - HOP
            }
        }
    }

    private fun measure(atUs: Long): Sound.Beat {
        var power = 0f
        for (i in 0 until N) { re[i] = window[i] * shape[i]; im[i] = 0f; power += window[i] * window[i] }
        fft()
        val bands = FloatArray(Sound.BANDS)
        for (b in 0 until Sound.BANDS) {
            val lo = (edge(b) * N / rate).toInt().coerceIn(1, N / 2 - 1)
            val hi = (edge(b + 1) * N / rate).toInt().coerceIn(lo + 1, N / 2)
            var top = 0f
            for (k in lo until hi) top = maxOf(top, sqrt(re[k] * re[k] + im[k] * im[k]))
            val db = 20f * ln(top / (N / 4) + 1e-6f) / LN10
            bands[b] = ((db + 62f + b * 0.55f) / 56f).coerceIn(0f, 1f)
        }
        val level = (sqrt(power / N) * 3.2f).coerceIn(0f, 1f)
        return Sound.Beat(atUs, bands, level, bass(level))
    }

    /** Bass and drums below 170 Hz as they are, not in decibels, which make a soft and a hard beat look alike. Louder music hits harder. */
    private fun bass(level: Float): Float {
        var sum = 0f
        for (k in 1..(170 * N / rate).coerceAtLeast(2)) sum += re[k] * re[k] + im[k] * im[k]
        val deep = sqrt(sum) / (N / 4)
        deepest = maxOf(deep, deepest * 0.997f, 0.02f)
        return (deep / deepest * (0.35f + 0.65f * level)).coerceIn(0f, 1f)
    }

    private fun edge(b: Int): Float = 40f * (14_000f / 40f).pow(b / Sound.BANDS.toFloat())

    private fun fft() {
        var j = 0
        for (i in 1 until N) {
            var bit = N shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j or bit
            if (i < j) { val a = re[i]; re[i] = re[j]; re[j] = a; val c = im[i]; im[i] = im[j]; im[j] = c }
        }
        var len = 2
        while (len <= N) {
            val step = N / len
            for (i in 0 until N step len) for (k in 0 until len / 2) {
                val wr = COS[k * step]; val wi = SIN[k * step]
                val a = i + k; val b = a + len / 2
                val xr = re[b] * wr - im[b] * wi; val xi = re[b] * wi + im[b] * wr
                re[b] = re[a] - xr; im[b] = im[a] - xi; re[a] += xr; im[a] += xi
            }
            len = len shl 1
        }
    }

    private companion object {
        const val N = 1024
        const val HOP = 640
        const val LN10 = 2.3025851f
        val COS = FloatArray(N / 2) { cos(-2 * PI * it / N).toFloat() }
        val SIN = FloatArray(N / 2) { sin(-2 * PI * it / N).toFloat() }
    }
}
