package com.kaze.app.ui.watch

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val MOST = 6f

/** How large the picture is drawn: in its own shape, filling the stage, or freely with two fingers. */
@Stable
internal class Zoom(private val scope: CoroutineScope) {
    var scale by mutableFloatStateOf(1f); private set
    var shift by mutableStateOf(Offset.Zero); private set
    var filled by mutableStateOf(false); private set
    /** Said for a moment while it changes. */
    var words by mutableStateOf("")
    val size get() = room
    private var room by mutableStateOf(IntSize(1, 1))
    private var aspect by mutableFloatStateOf(16f / 9f)
    private var began = 1f
    private var moving: Job? = null

    /** The scale that leaves no edge free. */
    val fill: Float get() { val a = room.width.toFloat() / room.height; return max(a / aspect, aspect / a) }
    val canFill get() = fill > 1.03f
    /** One finger moves the picture instead of doing what it does on a whole one. */
    val free get() = !filled && scale > 1.01f

    fun fit(size: IntSize, shape: Float) {
        if (size.width <= 0 || size.height <= 0 || (size == room && shape == aspect)) return
        room = size; aspect = shape.coerceIn(0.2f, 5f)
        moving?.cancel()
        if (filled) { scale = fill; shift = Offset.Zero } else shift = kept(shift, scale)
    }

    fun begin() { moving?.cancel(); began = scale; filled = false }

    fun pinch(by: Float, middle: Offset, pan: Offset) {
        val to = (scale * by).coerceIn(0.9f, MOST)
        // What lies under the fingers stays there.
        val from = middle - Offset(room.width / 2f, room.height / 2f)
        shift = kept((shift - from) * (to / scale) + from + pan, to)
        scale = to
        words = if (to < 1.02f) "Original" else "${(to * 10).roundToInt() / 10f}x"
    }

    fun pan(by: Offset) { shift = kept(shift + by, scale) }

    fun end() {
        val near = canFill && scale < fill * 1.12f
        when {
            near && scale > began && scale > 1.03f -> fillUp()
            near && scale > fill * 0.97f -> fillUp()
            near || scale < 1.08f -> whole()
        }
    }

    fun toggle() { moving?.cancel(); if (filled) whole() else fillUp() }

    /** Another video, or another way to hold the phone. A filled screen stays filled. */
    fun another() { if (!filled) { moving?.cancel(); scale = 1f; shift = Offset.Zero } }
    fun reset() { moving?.cancel(); filled = false; scale = 1f; shift = Offset.Zero }

    private fun fillUp() { words = "Zoomed to fill"; filled = true; go(fill) }
    private fun whole() { words = "Original"; filled = false; go(1f) }

    private fun go(to: Float) {
        val (from, at) = scale to shift
        moving = scope.launch { animate(0f, 1f, animationSpec = tween(240, easing = FastOutSlowInEasing)) { q, _ -> scale = from + (to - from) * q; shift = lerp(at, Offset.Zero, q) } }
    }

    private fun kept(to: Offset, at: Float): Offset {
        val wide = min(room.width.toFloat(), room.height * aspect)
        val x = max(0f, (wide * at - room.width) / 2)
        val y = max(0f, (wide / aspect * at - room.height) / 2)
        return Offset(to.x.coerceIn(-x, x), to.y.coerceIn(-y, y))
    }
}

internal fun Modifier.zoomed(zoom: Zoom) = graphicsLayer { scaleX = zoom.scale; scaleY = zoom.scale; translationX = zoom.shift.x; translationY = zoom.shift.y }
