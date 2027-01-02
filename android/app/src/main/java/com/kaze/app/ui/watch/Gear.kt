package com.kaze.app.ui.watch

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.kaze.app.data.Settings
import com.kaze.app.engine.Film
import com.kaze.app.play.Now
import com.kaze.app.play.Play
import com.kaze.app.play.Reels
import com.kaze.app.ui.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal enum class GearPage { All, Quality, Speed, Captions }

private val SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
private fun speedName(x: Float) = if (x == 1f) "Normal" else "${x.toString().removeSuffix(".0")}x"

/** The settings behind the gear, on a low sheet drawn inside the page so full screen stays full. [scope] outlives the sheet. */
@Composable
internal fun Gear(page: GearPage?, now: Now, captions: Captions, scope: CoroutineScope, onPage: (GearPage?) -> Unit) {
    var last by remember { mutableStateOf(GearPage.All) }
    if (page != null) SideEffect { last = page }
    val shut = { onPage(null) }
    if (page != null) BackHandler { onPage(if (page == GearPage.All) null else GearPage.All) }
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(page != null, Modifier.matchParentSize(), fadeIn(tween(180)), fadeOut(tween(160))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close settings", onClick = shut))
        }
        AnimatedVisibility(page != null, Modifier.align(Alignment.BottomCenter), slideInVertically(tween(260)) { it }, slideOutVertically(tween(200)) { it }) {
            Column(
                Modifier.widthIn(max = 460.dp).fillMaxWidth().clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)).background(Ink.Raised).pointerInput(Unit) {}
                    .navigationBarsPadding().padding(bottom = 10.dp),
            ) {
                Box(Modifier.fillMaxWidth().height(32.dp).pullToClose(shut), Alignment.Center) { Box(Modifier.size(36.dp, 4.dp).clip(CircleShape).background(Ink.Faint)) }
                Column(Modifier.verticalScroll(rememberScrollState())) { when (page ?: last) {
                    GearPage.All -> AllPage(now, captions, onPage)
                    GearPage.Quality -> QualityPage(now, onPage)
                    GearPage.Speed -> SpeedPage(now, onPage)
                    GearPage.Captions -> CaptionsPage(captions, scope, onPage)
                } }
            }
        }
    }
}

/** Closes on a drag down; for a handle or a title row, not for what scrolls. */
@Composable
internal fun Modifier.pullToClose(onClose: () -> Unit): Modifier {
    var gone by remember { mutableFloatStateOf(0f) }
    val far = with(LocalDensity.current) { 64.dp.toPx() }
    return draggable(rememberDraggableState { gone += it }, Orientation.Vertical, onDragStarted = { gone = 0f }, onDragStopped = { speed -> if (gone > far || (gone > 0 && speed > 1200)) onClose() })
}

/** The height that plays; a live stream picks among those up to the chosen one. */
private fun tall(film: Film) = if (film.live.isEmpty()) minOf(film.width, film.height) else film.heights.filter { it <= Settings.tallest.value }.maxOrNull() ?: film.heights.min()

@Composable
private fun AllPage(now: Now, captions: Captions, onPage: (GearPage) -> Unit) {
    val film = now.item?.let { Reels.filmNow(it.id) }
    if (film != null && film.heights.isNotEmpty() && !now.pictureOff) Entry(Icons.Rounded.HighQuality, "Calidad", "${tall(film)}p") { onPage(GearPage.Quality) }
    Entry(Icons.Rounded.Speed, "Velocidad", speedName(now.speed)) { onPage(GearPage.Speed) }
    Entry(Icons.Rounded.ClosedCaption, "Subtítulos", captions.chosen?.name ?: "Off") { onPage(GearPage.Captions) }
    val loops = now.repeat == Player.REPEAT_MODE_ONE
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(loops, role = Role.Switch) { Play.repeat(if (it) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF) }.padding(horizontal = 20.dp),
        Arrangement.spacedBy(18.dp), Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Repeat, null, tint = Ink.Text)
        Text("Loop this video", Modifier.weight(1f), style = Type.Body)
        Switch(loops, null)
    }
}

@Composable
private fun QualityPage(now: Now, onPage: (GearPage?) -> Unit) {
    Heading("Calidad", onPage)
    val film = now.item?.let { Reels.filmNow(it.id) } ?: return Waiting()
    val current = tall(film)
    film.heights.distinct().sortedDescending().forEach { h -> Choice("${h}p", h == current) { if (h != current) Play.quality(h); onPage(null) } }
}

@Composable
private fun SpeedPage(now: Now, onPage: (GearPage?) -> Unit) {
    Heading("Velocidad", onPage)
    SPEEDS.forEach { x -> Choice(speedName(x), x == now.speed) { Play.speed(x); onPage(null) } }
}

@Composable
private fun CaptionsPage(captions: Captions, scope: CoroutineScope, onPage: (GearPage?) -> Unit) {
    Heading("Subtítulos", onPage)
    LaunchedEffect(captions) { captions.find() }
    val tracks = captions.tracks
    when {
        tracks == null && captions.trouble.isNotEmpty() -> Notice(captions.trouble, action = "Try again") { scope.launch { captions.find() } }
        tracks == null -> Waiting()
        tracks.isEmpty() -> Notice("This video has no captions")
        else -> {
            Choice("Off", captions.chosen == null) { scope.launch { captions.choose(null) }; onPage(null) }
            tracks.forEach { t -> Choice(t.name.ifEmpty { t.lang }, captions.chosen == t) { scope.launch { captions.choose(t) }; onPage(null) } }
        }
    }
}

@Composable
private fun Heading(name: String, onPage: (GearPage?) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Back to settings") { onPage(GearPage.All) }
        Text(name, Modifier.padding(start = 6.dp), style = Type.Head)
    }
}

@Composable
private fun Entry(icon: ImageVector, name: String, value: String, onPress: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onPress).padding(horizontal = 20.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
        Icon(icon, null, tint = Ink.Text)
        Text(name, Modifier.weight(1f), style = Type.Body)
        Text(value, Modifier.widthIn(max = 180.dp), style = Type.Body, color = Ink.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), Ink.Faint)
    }
}

@Composable
private fun Choice(name: String, on: Boolean, onPress: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(on, role = Role.RadioButton, onClick = onPress).padding(horizontal = 20.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
        if (on) Icon(Icons.Rounded.Check, null, tint = Ink.Bright) else Spacer(Modifier.size(24.dp))
        Text(name, style = Type.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
