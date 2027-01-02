package com.kaze.app.ui.now

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kaze.app.play.Now
import com.kaze.app.play.Play
import com.kaze.app.play.Sound
import kotlinx.coroutines.CoroutineScope
import kotlin.math.exp

/** Runs [block] while the app is in front, and again whenever one of [keys] changes. */
@Composable
internal fun WhileSeen(vararg keys: Any?, block: suspend CoroutineScope.() -> Unit) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, *keys) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED, block) }
}

/** Calls [step] with the seconds since the last frame until it answers false. */
internal suspend fun frames(step: (Float) -> Boolean) {
    var last = 0L
    var on = true
    while (on) withFrameNanos { now ->
        on = step(if (last == 0L) 1 / 60f else (now - last) / 1e9f)
        last = now
    }
}

/** A record on a motor: takes a moment to reach 33 1/3 turns a minute and to run out. */
@Stable
internal class Spin {
    /** Degrees. Read it only while drawing. */
    var angle by mutableFloatStateOf(0f); private set
    private var speed = 0f

    fun step(seconds: Float, on: Boolean): Boolean {
        val dt = seconds.coerceIn(0f, 0.05f)
        speed += ((if (on) 200f else 0f) - speed) * (1 - exp(-dt * if (on) 2.6f else 1.7f))
        if (!on && speed < 0.5f) speed = 0f
        if (speed > 0f) angle = (angle + speed * dt) % 360f
        return on || speed > 0f
    }
}

/** Everything that moves on the disc page, moved on once per frame. */
@Stable
internal class Stage {
    val sand = Sand()
    val spin = Spin()
    /** 0 resting beside the record, 1 on it. */
    var arm by mutableFloatStateOf(0f); private set
    /** How far the song has come, 0..1. */
    var along by mutableFloatStateOf(0f); private set
    /** Goes up when the sand has moved. */
    var sandMoved by mutableIntStateOf(0); private set

    private var usual = 1 / 60f
    private var seen = 0

    fun step(seconds: Float, now: Now, waves: Boolean, radius: Float): Boolean {
        val dt = seconds.coerceIn(0f, 0.05f)
        var busy = spin.step(dt, now.playing)
        val to = if (now.playing) 1f else 0f
        if (arm != to) { arm += (to - arm) * (1 - exp(-dt * 4.5f)); if (kotlin.math.abs(arm - to) < 0.002f) arm = to else busy = true }
        if (now.durationMs > 0) {
            val at = (Play.positionMs.toFloat() / now.durationMs).coerceIn(0f, 1f)
            along += (at - along) * (1 - exp(-dt * 5f))
        }
        if (waves && radius > 0f) {
            val beat = Sound.now()
            if (sand.step(dt, beat.bands, beat.kick, now.playing, radius)) busy = true
            sandMoved++
            watchSpeed(seconds)
        }
        return busy
    }

    /** Takes grains away while frames keep coming late, and slowly brings them back when they are in time. */
    private fun watchSpeed(seconds: Float) {
        usual += (seconds.coerceAtMost(0.1f) - usual) * 0.05f
        if (++seen > 90 && usual > 0.023f) { sand.lighten(); seen = 0 }
        if (seen > 600 && usual < 0.0185f) { sand.thicken(); seen = 0 }
    }
}
