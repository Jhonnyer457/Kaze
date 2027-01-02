package com.kaze.app.ui.now

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.kaze.app.play.Now
import com.kaze.app.play.Playing
import com.kaze.app.ui.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class SheetTab(val label: String) { Next("UP NEXT"), Lyrics("LYRICS") }

/** Where the sheet is: closed, over the lower part, or up to the status bar. */
@Stable
internal class SheetPlace {
    var tab by mutableStateOf<SheetTab?>(null)
    /** Distance of its upper edge from the top of the page, in pixels. */
    var y by mutableFloatStateOf(0f); private set
    var top by mutableFloatStateOf(0f)
    private var full = 0f
    private val half get() = full * 0.40f
    private var moving: Job? = null

    fun resize(height: Float) { if (full > 0f && tab != null) y = (y / full * height).coerceAtLeast(top); full = height }

    suspend fun open(on: SheetTab, whole: Boolean = false) {
        if (tab == null) y = full
        tab = on
        moveTo(if (whole) top else half, 0f)
    }

    suspend fun close() = moveTo(full, 0f)

    fun drag(by: Float): Float {
        moving?.cancel()
        val was = y
        y = (y + by).coerceIn(top, maxOf(full, top))
        return y - was
    }

    /** Goes to the nearest stop, or to the next one in the direction of a fast finger. */
    suspend fun release(speed: Float) {
        val stops = listOf(top, half, full)
        val to = when {
            speed > 1200f -> stops.firstOrNull { it > y + 1f } ?: full
            speed < -1200f -> stops.lastOrNull { it < y - 1f } ?: top
            else -> stops.minBy { abs(it - y) }
        }
        moveTo(to, speed)
    }

    private suspend fun moveTo(to: Float, speed: Float) {
        moving?.cancel()
        moving = currentCoroutineContext().job
        animate(y, to, speed, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)) { v, _ -> y = v.coerceIn(top, maxOf(full, top)) }
        if (to >= full) tab = null
    }

    val resting get() = y <= top + 0.5f
}

/** Pulls the sheet up before its list scrolls, and down once the list is at its start. */
private class SheetScroll(private val place: SheetPlace, private val scope: CoroutineScope) : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput && available.y < 0 && !place.resting) Offset(0f, place.drag(available.y)) else Offset.Zero

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput && available.y > 0) Offset(0f, place.drag(available.y)) else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (place.resting) return Velocity.Zero
        // In its own job, so touching the list again stops the sheet and not the list.
        scope.launch { place.release(available.y) }
        return available
    }
}

@Composable
internal fun NowSheet(now: Now, item: Playing, place: SheetPlace) {
    val scope = rememberCoroutineScope()
    val scroll = remember(place) { SheetScroll(place, scope) }
    val drag = Modifier.draggable(rememberDraggableState { place.drag(it) }, Orientation.Vertical, onDragStopped = { speed -> scope.launch { place.release(speed) } })
    val top = with(LocalDensity.current) { place.top.toDp() }
    val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
    Column(
        Modifier.fillMaxWidth().fillMaxHeight().padding(bottom = top).offset { IntOffset(0, place.y.roundToInt()) }
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(Ink.Raised).pointerInput(Unit) {}.windowInsetsPadding(sides),
    ) {
        Column(Modifier.fillMaxWidth().then(drag)) {
            Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 9.dp).size(34.dp, 4.dp).background(Ink.Faint, CircleShape))
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Art(item.art, Modifier.size(40.dp), RoundedCornerShape(6.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(item.title, style = Type.Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (item.by.isNotEmpty()) Text(item.by, style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                PlaySmall(now)
                Tap(Icons.Rounded.KeyboardArrowDown, "Cerrar") { scope.launch { place.close() } }
            }
            Row(Modifier.fillMaxWidth()) { for (tab in SheetTab.entries) SheetTabButton(tab, tab == place.tab, Modifier.weight(1f)) { place.tab = tab } }
        }
        Box(Modifier.weight(1f).fillMaxWidth().nestedScroll(scroll)) {
            if (place.tab == SheetTab.Lyrics) LyricsPart(now, item) else QueuePart(now)
        }
    }
}

/** The queue and the words, standing beside the disc. */
@Composable
internal fun SidePart(now: Now, item: Playing, modifier: Modifier) {
    var tab by rememberSaveable { mutableStateOf(SheetTab.Next) }
    Column(modifier.fillMaxHeight().padding(12.dp).clip(RoundedCornerShape(20.dp)).background(Ink.Raised)) {
        Row(Modifier.fillMaxWidth()) { for (each in SheetTab.entries) SheetTabButton(each, each == tab, Modifier.weight(1f)) { tab = each } }
        Box(Modifier.weight(1f).fillMaxWidth()) { if (tab == SheetTab.Lyrics) LyricsPart(now, item) else QueuePart(now) }
    }
}

@Composable
private fun SheetTabButton(tab: SheetTab, on: Boolean, modifier: Modifier, onPress: () -> Unit) {
    val line = Modifier.drawBehind { val h = 2.dp.toPx(); drawRect(if (on) Ink.Bright else Ink.Line, Offset(0f, size.height - h), Size(size.width, h)) }
    Box(modifier.heightIn(min = 48.dp).semantics { selected = on }.clickable(role = Role.Tab, onClick = onPress).then(line), Alignment.Center) {
        Text(tab.label, style = Type.Label, color = if (on) Ink.Text else Ink.Dim, maxLines = 1)
    }
}
