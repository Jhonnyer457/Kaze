package com.kaze.app.ui.now

import com.kaze.app.ui.saved.words
import com.kaze.app.ui.saved.sign
import com.kaze.app.ui.saved.saveSongs
import com.kaze.app.ui.saved.rememberSaved
import com.kaze.app.play.Step
import com.kaze.app.play.Saves
import com.kaze.app.data.Side
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.MarqueeAnimationMode
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.kaze.app.play.Now
import com.kaze.app.play.Play
import com.kaze.app.play.Playing
import com.kaze.app.ui.*
import kotlinx.coroutines.delay

/** The row above the disc. */
@Composable
internal fun TopRow(now: Now, item: Playing, onDown: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Tap(Icons.Rounded.KeyboardArrowDown, "Close the player", size = 30.dp, onPress = onDown)
        Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (item.album.isNotEmpty()) {
                Text("Playing from", style = Type.Tiny, maxLines = 1)
                Text(item.album, style = Type.Label, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
        More(now, item)
    }
}

private enum class Menu { Main, Sleep, Speed }
private val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
private fun times(x: Float) = (if (x == x.toInt().toFloat()) x.toInt().toString() else x.toString()) + "x"

@Composable
private fun More(now: Now, item: Playing) {
    var open by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf(Menu.Main) }
    val context = LocalContext.current
    fun done(what: () -> Unit) { open = false; what() }
    Box {
        Tap(Icons.Rounded.MoreVert, "Más") { page = Menu.Main; open = true }
        DropdownMenu(open, { open = false }, Modifier.widthIn(min = 210.dp), containerColor = Ink.Chip) {
            when (page) {
                Menu.Main -> {
                    val liked = Likes.has(item.id)
                    Choice(if (liked) "Remove like" else "Me gusta", if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder) { done { Likes.set(context, item.track, !liked) } }
                    val saved = rememberSaved(Side.Music, item.id)
                    Choice(if (saved?.step == Step.Done) "Remove download" else saved.words(), saved.sign()) { if (saved == null) done { saveSongs(context, listOf(item.track)) } else if (saved.step == Step.Failed) done { Saves.again(saved) } else if (saved.step == Step.Done) done { Saves.drop(saved) } }
                    Choice("Compartir", Icons.Rounded.Share) { done { share(context, item.id) } }
                    Choice("Temporizador", Icons.Rounded.Bedtime, Sleep.set) { page = Menu.Sleep }
                    Choice("Velocidad", Icons.Rounded.Speed, times(now.speed)) { page = Menu.Speed }
                }
                Menu.Sleep -> {
                    for (m in listOf(15, 30, 60)) Choice("$m minutes") { done { Sleep.after(m) } }
                    Choice("End of song") { done { Sleep.atEnd() } }
                    if (Sleep.set.isNotEmpty()) Choice("Turn off", note = Sleep.set) { done { Sleep.off() } }
                }
                Menu.Speed -> for (x in speeds) Choice(times(x), if (x == now.speed) Icons.Rounded.Check else null) { done { Play.speed(x) } }
            }
        }
    }
}

@Composable
private fun Choice(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, note: String = "", onPress: () -> Unit) {
    DropdownMenuItem(
        { Text(label, style = Type.Label) }, onPress,
        leadingIcon = icon?.let { { Icon(it, null, tint = Ink.Text) } }, trailingIcon = if (note.isEmpty()) null else { { Text(note, style = Type.Small) } },
    )
}

/** Title, artist, heart, seek bar and buttons. */
@Composable
internal fun Controls(now: Now, item: Playing) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        if (now.trouble.isNotEmpty()) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(now.trouble, Modifier.weight(1f), Ink.Bright, style = Type.Label, maxLines = 2, overflow = TextOverflow.Ellipsis)
            TextButton({ Play.toggle() }, Modifier.heightIn(min = 48.dp)) { Text("Try again", style = Type.Label) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                // Two rounds, then it rests, so a paused page uses no frames.
                key(item.id) { Text(item.title, Modifier.basicMarquee(iterations = 2, animationMode = MarqueeAnimationMode.Immediately, repeatDelayMillis = 2500, initialDelayMillis = 2500), style = Type.Huge, maxLines = 1) }
                if (item.by.isNotEmpty()) Text(item.by, style = Type.Head, color = Ink.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Heart(item)
        }
        SeekBar(now, item.id)
        Buttons(now)
    }
}

@Composable
private fun Heart(item: Playing) {
    val context = LocalContext.current
    val liked = Likes.has(item.id)
    val tint by animateColorAsState(if (liked) Ink.Bright else Ink.Text, label = "heart")
    Tap(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (liked) "Remove like" else "Me gusta", Modifier.padding(start = 8.dp), 26.dp, tint) { Likes.set(context, item.track, !liked) }
}

@Composable
private fun SeekBar(now: Now, id: String) {
    val at = remember(id) { mutableLongStateOf(Play.positionMs) }
    // Where the finger is, 0..1; below zero while nobody holds the bar.
    val held = remember(id) { mutableFloatStateOf(-1f) }
    val length by rememberUpdatedState(now.durationMs)
    WhileSeen(id, now.playing) { while (true) { at.longValue = Play.positionMs; delay(if (now.playing) 200 else 500) } }
    fun part() = if (held.floatValue >= 0f) held.floatValue else if (length > 0) (at.longValue.toFloat() / length).coerceIn(0f, 1f) else 0f
    fun go(to: Float) { val ms = (to.coerceIn(0f, 1f) * length).toLong(); Play.seek(ms); at.longValue = ms; held.floatValue = -1f }

    var width by remember { mutableFloatStateOf(1f) }
    val canSeek = now.durationMs > 0
    val drag = rememberDraggableState { if (held.floatValue >= 0f) held.floatValue = (held.floatValue + it / width).coerceIn(0f, 1f) }
    Canvas(
        Modifier.fillMaxWidth().height(48.dp).onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .semantics {
                contentDescription = "Place in the song"
                progressBarRangeInfo = ProgressBarRangeInfo(part(), 0f..1f)
                stateDescription = "${clock((part() * length).toLong())} of ${clock(length)}"
                setProgress { go(it); true }
            }
            .pointerInput(id, canSeek) { if (canSeek) detectTapGestures { go(it.x / size.width) } }
            .draggable(drag, Orientation.Horizontal, canSeek, onDragStarted = { held.floatValue = (it.x / width).coerceIn(0f, 1f) }, onDragStopped = { if (held.floatValue >= 0f) go(held.floatValue) }),
    ) {
        val y = center.y
        val x = size.width * part()
        val holding = held.floatValue >= 0f
        val thick = (if (holding) 5.dp else 3.dp).toPx()
        drawLine(Color.White.copy(alpha = 0.18f), Offset(0f, y), Offset(size.width, y), thick, StrokeCap.Round)
        if (length > 0) drawLine(Color.White.copy(alpha = 0.16f), Offset(0f, y), Offset(size.width * (Play.bufferedMs.toFloat() / length).coerceIn(0f, 1f), y), thick, StrokeCap.Round)
        drawLine(Ink.Text, Offset(0f, y), Offset(x, y), thick, StrokeCap.Round)
        drawCircle(Ink.Text, (if (holding) 8.dp else 5.5.dp).toPx(), Offset(x, y))
    }
    Row(Modifier.fillMaxWidth().offset(y = (-10).dp), Arrangement.SpaceBetween) {
        val second by remember(id) { derivedStateOf { (if (held.floatValue >= 0f) (held.floatValue * length).toLong() else at.longValue) / 1000 } }
        Text(clock(second * 1000), style = Type.Small)
        if (canSeek) Text(clock(now.durationMs), style = Type.Small)
    }
}

@Composable
private fun Buttons(now: Now) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Tap(Icons.Rounded.Shuffle, if (now.shuffle) "Shuffle is on" else "Shuffle is off", tint = if (now.shuffle) Ink.Bright else Ink.Dim) { Play.shuffle(!now.shuffle) }
        Tap(Icons.Rounded.SkipPrevious, "Previous song", size = 38.dp) { Play.previous() }
        PlayCircle(now, 72.dp)
        Tap(Icons.Rounded.SkipNext, "Next song", size = 38.dp) { Play.next() }
        val one = now.repeat == Player.REPEAT_MODE_ONE
        val says = when (now.repeat) { Player.REPEAT_MODE_OFF -> "Repeat is off"; Player.REPEAT_MODE_ALL -> "Repeating the queue"; else -> "Repeating this song" }
        Tap(if (one) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, says, tint = if (now.repeat == Player.REPEAT_MODE_OFF) Ink.Dim else Ink.Bright) {
            Play.repeat(when (now.repeat) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF })
        }
    }
}

@Composable
private fun PlayCircle(now: Now, size: Dp) {
    Box(Modifier.press(sink = 0.93f) { Play.toggle() }.size(size).clip(CircleShape).background(Color.White).semantics { contentDescription = if (now.playing || now.waiting) "Pausar" else "Reproducir" }, Alignment.Center) {
        if (now.waiting) CircularProgressIndicator(Modifier.size(size * 0.45f), Ink.Back, 3.dp)
        else Icon(if (now.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, Modifier.size(size * 0.56f), Ink.Back)
    }
}

/** Play or pause without the circle, for narrow bars. */
@Composable
internal fun PlaySmall(now: Now) {
    if (now.waiting) Box(Modifier.size(48.dp).press("Pausar") { Play.toggle() }.semantics { contentDescription = "Loading" }, Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), Ink.Text, 2.dp) }
    else Tap(if (now.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (now.playing) "Pausar" else "Reproducir", size = 30.dp) { Play.toggle() }
}
