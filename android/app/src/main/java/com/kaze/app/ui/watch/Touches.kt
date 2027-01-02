package com.kaze.app.ui.watch

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs

/** What the fingers can do on the picture. */
internal interface Touches {
    fun tap(at: Offset, size: IntSize, timeMs: Long)
    /** Return false to let the hold pass. */
    fun hold(): Boolean
    fun letGo()
    fun dragStart(at: Offset, size: IntSize)
    fun drag(byY: Float)
    fun dragEnd(speedY: Float)
    fun pinchStart()
    fun pinch(by: Float, middle: Offset, pan: Offset)
    fun pinchEnd()
    /** True while one finger moves the picture itself. */
    val loose: Boolean
    fun move(by: Offset)
}

private enum class Meant { Tap, Drag, Pinch, Move, Nothing }

internal suspend fun PointerInputScope.watchTouches(to: Touches) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    // The finger is on a button or the line: only a second one means the picture.
    if (down.isConsumed) { if (secondFinger()) followPinch(to); return@awaitEachGesture }
    val meant = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { whatIsMeant(down, to.loose) }
    when (meant) {
        Meant.Tap -> to.tap(down.position, size, down.uptimeMillis)
        Meant.Drag -> followDrag(down, to)
        Meant.Pinch -> followPinch(to)
        Meant.Move -> followMove(to)
        Meant.Nothing -> Unit
        null -> if (to.hold()) try { waitForUp() } finally { to.letGo() }
    }
}

private suspend fun AwaitPointerEventScope.secondFinger(): Boolean {
    while (true) { val down = awaitPointerEvent().changes.count { it.pressed }; if (down > 1) return true; if (down == 0) return false }
}

private suspend fun AwaitPointerEventScope.whatIsMeant(down: PointerInputChange, loose: Boolean): Meant {
    while (true) {
        val all = awaitPointerEvent().changes
        if (all.count { it.pressed } > 1) return Meant.Pinch
        val c = all.firstOrNull { it.id == down.id } ?: return Meant.Nothing
        if (c.isConsumed) return Meant.Nothing
        if (!c.pressed) { c.consume(); return Meant.Tap }
        val gone = c.position - down.position
        if (loose && gone.getDistance() > viewConfiguration.touchSlop) { c.consume(); return Meant.Move }
        if (abs(gone.y) > viewConfiguration.touchSlop && abs(gone.y) > abs(gone.x)) { c.consume(); return Meant.Drag }
        if (abs(gone.x) > viewConfiguration.touchSlop) return Meant.Nothing
    }
}

private suspend fun AwaitPointerEventScope.followDrag(down: PointerInputChange, to: Touches) {
    val speed = VelocityTracker()
    var total = 0f
    to.dragStart(down.position, size)
    try {
        // Moves are added up because the page itself travels with the finger.
        verticalDrag(down.id) { c -> val by = c.positionChange().y; total += by; speed.addPosition(c.uptimeMillis, Offset(0f, total)); to.drag(by); c.consume() }
    } finally {
        to.dragEnd(speed.calculateVelocity().y)
    }
}

private suspend fun AwaitPointerEventScope.followPinch(to: Touches) {
    to.pinchStart()
    try {
        while (true) {
            // Before the buttons get it, so that a finger on one of them does not press it.
            val e = awaitPointerEvent(PointerEventPass.Initial)
            // Lifting one finger ends it, so that the other does not drag anything.
            if (e.changes.count { it.pressed } < 2) { e.changes.forEach { it.consume() }; break }
            to.pinch(e.calculateZoom(), e.calculateCentroid(), e.calculatePan())
            e.changes.forEach { it.consume() }
        }
    } finally {
        to.pinchEnd()
    }
    if (currentEvent.changes.any { it.pressed }) waitForUp()
}

private suspend fun AwaitPointerEventScope.followMove(to: Touches) {
    while (true) {
        val e = awaitPointerEvent()
        if (e.changes.count { it.pressed } > 1) return followPinch(to)
        val c = e.changes.firstOrNull { it.pressed } ?: return
        to.move(c.positionChange())
        c.consume()
    }
}

private suspend fun AwaitPointerEventScope.waitForUp() {
    do { val e = awaitPointerEvent(PointerEventPass.Initial); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed })
}
