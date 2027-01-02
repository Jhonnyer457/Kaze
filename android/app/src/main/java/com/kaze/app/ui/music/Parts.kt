package com.kaze.app.ui.music

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Side
import com.kaze.app.engine.Card
import com.kaze.app.engine.Track
import com.kaze.app.play.Now
import com.kaze.app.play.Play
import com.kaze.app.ui.*
import com.kaze.app.ui.shell.LocalTop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Pixels to ask for when a cover is drawn [dp] wide: sharp enough on dense screens, and no larger. */
internal fun px(dp: Int): Int = (dp * 2.6f).toInt()

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.pressOrHold(says: String? = null, onHold: (() -> Unit)?, onPress: () -> Unit): Modifier {
    val touch = remember { MutableInteractionSource() }
    val down by touch.collectIsPressedAsState()
    val at by animateFloatAsState(if (down) 0.97f else 1f, label = "press")
    return scale(at).combinedClickable(touch, null, onClickLabel = says, role = Role.Button, onLongClickLabel = if (onHold == null) null else "More", onLongClick = onHold, onClick = onPress)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SongRow(track: Track, menu: (Track) -> Unit, modifier: Modifier = Modifier, current: Boolean = false, onPress: () -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).combinedClickable(role = Role.Button, onLongClickLabel = "More", onLongClick = { menu(track) }, onClick = onPress).padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp), Alignment.Center) {
            Art(track.coverAt(px(48)), Modifier.fillMaxSize(), RoundedCornerShape(6.dp))
            if (current) Box(Modifier.fillMaxSize().background(Color(0x99000000), RoundedCornerShape(6.dp)), Alignment.Center) { Bars() }
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(track.title, style = Type.Label, color = if (current) Ink.Bright else Ink.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val facts = listOf(track.artist, if (track.durationMs > 0) clock(track.durationMs) else "").filter { it.isNotEmpty() }.joinToString(" • ")
            if (facts.isNotEmpty()) Text(facts, style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Tap(Icons.Rounded.MoreVert, "More for ${track.title}", size = 20.dp, tint = Ink.Dim) { menu(track) }
    }
}

@Composable
internal fun CardRow(card: Card, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().heightIn(min = 68.dp).press("Open") { Nav.go(Spot.Mix(card)) }.padding(horizontal = 16.dp, vertical = 4.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        CardArt(card, 56)
        Column(Modifier.weight(1f)) {
            Text(card.title, style = Type.Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (card.by.isNotEmpty()) Text(card.by, style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun CardArt(card: Card, dp: Int) = Art(card.coverAt(px(dp)), Modifier.size(dp.dp), if (card.isArtist) CircleShape else RoundedCornerShape(8.dp))

@Composable
internal fun CardTile(card: Card) = Tile(card.title, card.by, card.isArtist, null, { Nav.go(Spot.Mix(card)) }) { CardArt(card, 150) }

@Composable
internal fun SongTile(track: Track, menu: (Track) -> Unit) = Tile(track.title, track.artist, false, { menu(track) }, { playOne(track) }) { Art(track.coverAt(px(150)), Modifier.size(150.dp)) }

@Composable
private fun Tile(title: String, by: String, round: Boolean, onHold: (() -> Unit)?, onPress: () -> Unit, art: @Composable () -> Unit) {
    val align = if (round) TextAlign.Center else TextAlign.Start
    Column(Modifier.width(150.dp).pressOrHold(null, onHold, onPress)) {
        art()
        Text(title, Modifier.fillMaxWidth().padding(top = 8.dp), style = Type.Label, textAlign = align, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (by.isNotEmpty()) Text(by, Modifier.fillMaxWidth().padding(top = 2.dp), style = Type.Small, textAlign = align, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** [note] stands small above the title, [action] at the end of the line. */
@Composable
internal fun ShelfHead(title: String, note: String = "", action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 12.dp, top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (note.isNotEmpty()) Text(note, style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (title.isNotEmpty()) Text(title, Modifier.semantics { heading() }, style = Type.Title, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        action()
    }
}

@Composable
internal fun BackRow(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onPress = onBack)
        Text(title, Modifier.padding(start = 4.dp).semantics { heading() }, style = Type.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The song in the player, without following every other change there. */
@Composable
internal fun playingId(): State<String> = remember { Play.now.map(::songId).distinctUntilChanged() }.collectAsState(songId(Play.now.value))

private fun songId(now: Now): String = now.item?.takeIf { it.side == Side.Music }?.id.orEmpty()

/** Marks the current song. Still while paused or while the player covers the page. */
@Composable
private fun Bars() {
    val on by remember { Play.now.map { it.playing }.distinctUntilChanged() }.collectAsState(Play.now.value.playing)
    val size = Modifier.size(20.dp).semantics { contentDescription = "Current song" }
    if (on && !Nav.playerOpen) MovingBars(size) else Canvas(size) { repeat(3) { bar(it, 0.35f) } }
}

@Composable
private fun MovingBars(modifier: Modifier) {
    val forever = rememberInfiniteTransition(label = "bars")
    val heights = listOf(430, 340, 520).map { forever.animateFloat(0.25f, 1f, infiniteRepeatable(tween(it, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bar") }
    Canvas(modifier) { heights.forEachIndexed { i, h -> bar(i, h.value) } }
}

private fun DrawScope.bar(i: Int, tall: Float) {
    val wide = size.width / 5
    val h = size.height * tall
    drawRoundRect(Ink.Bright, Offset(i * wide * 2, size.height - h), Size(wide, h), CornerRadius(wide / 2))
}

/** A dark red light behind the top of a list. It moves away with the list as a layer, so nothing is drawn again. */
@Composable
internal fun Glow(state: LazyListState) {
    val heights = remember(state) { HashMap<Int, Int>() }
    fun scrolled(): Float {
        state.layoutInfo.visibleItemsInfo.forEach { heights[it.index] = it.size }
        var all = state.firstVisibleItemScrollOffset
        for (i in 0 until state.firstVisibleItemIndex) all += heights[i] ?: return Float.MAX_VALUE
        return all.toFloat()
    }
    val top = LocalTop.current
    Spacer(
        // Starts at the top of the screen, so it also shines through the bar.
        Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).offset(y = -top).height(340.dp + top).graphicsLayer {
            val gone = scrolled()
            alpha = if (gone < size.height) 1f else 0f
            translationY = -gone.coerceAtMost(size.height)
        }.background(Brush.verticalGradient(listOf(Ink.Dried.copy(alpha = 0.85f), Ink.Dried.copy(alpha = 0.32f), Color.Transparent))),
    )
}
