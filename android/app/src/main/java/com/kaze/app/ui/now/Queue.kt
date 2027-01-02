package com.kaze.app.ui.now

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.kaze.app.play.Now
import com.kaze.app.play.Play
import com.kaze.app.play.Playing
import com.kaze.app.ui.*
import kotlin.math.abs

/** A song in the queue. The same song can be there twice, so the key counts them. */
@Immutable
private data class QueueRow(val key: String, val item: Playing)

private fun rowsOf(queue: List<Playing>): List<QueueRow> {
    val times = HashMap<String, Int>()
    return queue.map { val n = times.merge(it.id, 1, Int::plus); QueueRow("${it.id}#$n", it) }
}

/** Shows the player's queue, and while a song is carried, the order it would get. */
@Stable
private class QueueOrder(val list: LazyListState, first: List<QueueRow>) {
    private var real = first
    var rows by mutableStateOf(first); private set
    var held by mutableStateOf(""); private set
    var lift by mutableFloatStateOf(0f); private set

    fun take(fresh: List<QueueRow>) { real = fresh; if (held.isEmpty()) rows = fresh }
    fun placeOf(key: String) = real.indexOfFirst { it.key == key }
    val last get() = real.lastIndex

    fun lift(key: String) { held = key; lift = 0f }

    fun carry(by: Float) {
        lift += by
        val seen = list.layoutInfo
        val me = seen.visibleItemsInfo.firstOrNull { it.key == held } ?: return
        val middle = me.offset + lift + me.size / 2f
        val edge = me.size * 0.6f
        if (middle < seen.viewportStartOffset + edge) lift += list.dispatchRawDelta(-edge / 4) else if (middle > seen.viewportEndOffset - edge) lift += list.dispatchRawDelta(edge / 4)
        val other = seen.visibleItemsInfo.firstOrNull { it.key != held && middle >= it.offset && middle < it.offset + it.size } ?: return
        val from = rows.indexOfFirst { it.key == held }
        val to = rows.indexOfFirst { it.key == other.key }
        if (from < 0 || to < 0) return
        // The list holds on to its first song; without this it would run along with it.
        if (from == list.firstVisibleItemIndex || to == list.firstVisibleItemIndex) list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        rows = rows.toMutableList().apply { add(to, removeAt(from)) }
        lift += me.offset - if (to > from) other.offset + other.size - me.size else other.offset
    }

    fun drop() {
        val key = held
        val from = placeOf(key)
        val to = rows.indexOfFirst { it.key == key }.coerceAtMost(real.lastIndex)
        held = ""; lift = 0f
        if (from >= 0 && to >= 0 && from != to) Play.move(from, to) else rows = real
    }
}

@Composable
internal fun QueuePart(now: Now) {
    val fresh = remember(now.queue) { rowsOf(now.queue) }
    val list = rememberLazyListState((now.index - 1).coerceAtLeast(0))
    val order = remember { QueueOrder(list, fresh) }
    LaunchedEffect(fresh) { order.take(fresh) }
    val current = fresh.getOrNull(now.index)?.key
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
        items(order.rows, { it.key }, { "song" }) { row ->
            val held = order.held == row.key
            val place = if (held) Modifier.zIndex(1f).graphicsLayer { translationY = order.lift } else Modifier.animateItem()
            QueueLine(row, row.key == current, now.playing, held, order, place)
        }
    }
}

@Composable
private fun QueueLine(row: QueueRow, current: Boolean, playing: Boolean, held: Boolean, order: QueueOrder, modifier: Modifier) {
    val x = rememberPull()
    var wide by remember { mutableFloatStateOf(1f) }
    fun remove() { val at = order.placeOf(row.key); if (at >= 0) Play.remove(at) }
    fun shift(by: Int): Boolean { val at = order.placeOf(row.key); if (at < 0 || at + by !in 0..order.last) return false; Play.move(at, at + by); return true }
    val swipe = Modifier.draggable(rememberDraggableState { x.by(it) }, Orientation.Horizontal, onDragStopped = { speed ->
        if (abs(x.far) > wide * 0.35f || (abs(speed) > 1800f && speed * x.far > 0)) x.to(if (x.far > 0) wide else -wide, ::remove) else x.back()
    })
    // When a song that is in the queue twice is removed, the other one takes over this key and must be seen.
    LaunchedEffect(order.rows) { if (abs(x.far) >= wide * 0.99f) x.reset() }
    val actions = Modifier.semantics {
        if (current) stateDescription = "Current song"
        customActions = listOf(CustomAccessibilityAction("Remove from queue") { remove(); true }, CustomAccessibilityAction("Move up") { shift(-1) }, CustomAccessibilityAction("Move down") { shift(1) })
    }
    val back = if (held) Ink.Chip else if (current) Color(0xFF2A1519) else Ink.Raised
    Box(modifier.fillMaxWidth().onSizeChanged { wide = it.width.toFloat() }.drawBehind { if (x.far != 0f) drawRect(Ink.Dried) }.then(swipe)) {
        Icon(Icons.Rounded.Delete, null, Modifier.align(Alignment.CenterStart).padding(start = 20.dp).graphicsLayer { alpha = if (x.far > 0f) 1f else 0f }, Ink.Text)
        Icon(Icons.Rounded.Delete, null, Modifier.align(Alignment.CenterEnd).padding(end = 20.dp).graphicsLayer { alpha = if (x.far < 0f) 1f else 0f }, Ink.Text)
        Row(
            Modifier.fillMaxWidth().graphicsLayer { translationX = x.far }.background(back).clickable(onClickLabel = "Reproducir") { order.placeOf(row.key).let { if (it >= 0) Play.jump(it) } }.then(actions).heightIn(min = 64.dp).padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Art(row.item.track.coverAt(120), Modifier.size(44.dp), RoundedCornerShape(5.dp))
                if (current) Box(Modifier.size(44.dp).background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(5.dp)), Alignment.Center) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, Modifier.size(20.dp), if (playing) Ink.Bright else Ink.Text)
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(row.item.title, style = Type.Label, color = if (current) Ink.Bright else Ink.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val facts = listOf(row.item.by, if (row.item.durationMs > 0) clock(row.item.durationMs) else "").filter { it.isNotEmpty() }.joinToString(" · ")
                if (facts.isNotEmpty()) Text(facts, style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Handle(row.key, order)
        }
    }
}

@Composable
private fun Handle(key: String, order: QueueOrder) {
    Box(Modifier.size(52.dp, 56.dp).pointerInput(key) {
        detectVerticalDragGestures({ order.lift(key) }, { order.drop() }, { order.drop() }) { change, by -> change.consume(); order.carry(by) }
    }, Alignment.Center) { Icon(Icons.Rounded.DragHandle, "Drag to reorder", tint = Ink.Faint) }
}
