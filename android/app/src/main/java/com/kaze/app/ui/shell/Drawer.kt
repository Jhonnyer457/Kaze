package com.kaze.app.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.kaze.app.ui.Ink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

val DRAWER_ROUND = 26.dp

/** A sheet over the whole app, also over the floating bar. */
@Stable
object Drawer {
    internal var content by mutableStateOf<(@Composable () -> Unit)?>(null)
    fun open(content: @Composable () -> Unit) { this.content = content }
    fun close() { content = null }
}

/** True for what lies in a drawer. */
val LocalDrawer = compositionLocalOf { false }

@Composable
fun BoxScope.DrawerHost() {
    val open = Drawer.content
    // Still shown while it slides away.
    var last by remember { mutableStateOf(open) }
    if (open != null) last = open
    AnimatedVisibility(open != null, Modifier.matchParentSize(), fadeIn(tween(220)), fadeOut(tween(200))) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).pointerInput(Unit) { detectTapGestures { Drawer.close() } })
    }
    AnimatedVisibility(open != null, Modifier.align(Alignment.BottomCenter), slideInVertically(tween(300)) { it }, slideOutVertically(tween(240)) { it }) {
        val scope = rememberCoroutineScope()
        val pull = remember { Pull(scope) }
        Box(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().fillMaxHeight(0.72f).onSizeChanged { pull.tall = it.height }.offset { IntOffset(0, pull.at.value.roundToInt()) }
                .nestedScroll(pull).draggable(rememberDraggableState { pull.by(it) }, Orientation.Vertical, onDragStopped = { pull.end(it) })
                .clip(RoundedCornerShape(topStart = DRAWER_ROUND, topEnd = DRAWER_ROUND)),
        ) {
            CompositionLocalProvider(LocalDrawer provides true) { last?.invoke() }
        }
    }
}

/** Follows the finger down, also when a list inside is already at its top. */
private class Pull(private val scope: CoroutineScope) : NestedScrollConnection {
    val at = Animatable(0f)
    var tall = 1

    fun by(y: Float) { val to = (at.value + y).coerceAtLeast(0f); scope.launch { at.snapTo(to) } }

    suspend fun end(speed: Float) {
        if (at.value > tall * 0.25f || (at.value > 0f && speed > 1400f)) Drawer.close() else at.animateTo(0f, spring(1f, 500f))
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (at.value <= 0f || available.y >= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
        val used = maxOf(available.y, -at.value)
        by(used)
        return Offset(0f, used)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
        by(available.y)
        return Offset(0f, available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (at.value <= 0f) return Velocity.Zero
        end(available.y)
        return available
    }
}
