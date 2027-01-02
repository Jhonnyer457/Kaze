package com.kaze.app.ui.saved

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Settings
import com.kaze.app.data.Side
import com.kaze.app.engine.Film
import com.kaze.app.engine.Track
import com.kaze.app.engine.Trouble
import com.kaze.app.engine.Video
import com.kaze.app.play.Reels
import com.kaze.app.play.Saved
import com.kaze.app.play.Saves
import com.kaze.app.play.Step
import com.kaze.app.ui.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What is kept of one video or song, without following every other download. */
@Composable
internal fun rememberSaved(side: Side, id: String): Saved? =
    remember(side, id) { Saves.all.map { all -> all.firstOrNull { it.side == side && it.id == id } }.distinctUntilChanged() }.collectAsState(Saves.find(side, id)).value

internal fun Saved?.words(): String = when (this?.step) {
    null -> "Descargar"
    Step.Waiting -> "Waiting"
    Step.Loading -> "${(part * 100).toInt()}%"
    Step.Done -> "Descargado"
    Step.Failed -> "Try again"
}

internal fun Saved?.sign(): ImageVector = when (this?.step) {
    null -> Icons.Rounded.Download
    Step.Waiting, Step.Loading -> Icons.Rounded.Downloading
    Step.Done -> Icons.Rounded.DownloadDone
    Step.Failed -> Icons.Rounded.Refresh
}

internal fun sizeOf(bytes: Long): String = if (bytes >= 1_000_000_000) "%.1f GB".format(bytes / 1e9) else if (bytes >= 1_000_000) "${bytes / 1_000_000} MB" else "${(bytes / 1000).coerceAtLeast(1)} KB"

internal fun tell(context: Context, text: String) = Toast.makeText(context.applicationContext, text, Toast.LENGTH_SHORT).show()

/** Songs need no choice: they come in the best sound there is. */
internal fun saveSongs(context: Context, some: List<Track>) {
    val n = Saves.songs(some)
    tell(context, when { n == 0 -> "Already in your downloads"; some.size == 1 -> "Descargando"; n == 1 -> "Downloading 1 song"; else -> "Downloading $n songs" })
}

/** Gives [content] a press that downloads the video, or shows what can be done with a download that is there. */
@Composable
internal fun Saving(v: Video, content: @Composable (saved: Saved?, press: () -> Unit) -> Unit) {
    val saved = rememberSaved(Side.Tube, v.id)
    var open by remember(v.id) { mutableStateOf(false) }
    content(saved) { if (saved?.step == Step.Failed) Saves.again(saved) else open = true }
    if (open) SaveSheet(v) { open = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SaveSheet(v: Video, onGone: () -> Unit) {
    val context = LocalContext.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // As it was when the sheet opened, so it does not change its face while it leaves.
    val saved = remember { Saves.find(Side.Tube, v.id) }
    fun then(act: () -> Unit) { act(); scope.launch { sheet.hide() }.invokeOnCompletion { onGone() } }
    ModalBottomSheet(onGone, sheetState = sheet, containerColor = Ink.Raised, contentColor = Ink.Text) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            Text(if (saved == null) "Descargar" else saved.title, Modifier.padding(horizontal = 24.dp), style = Type.Title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (saved != null) SavedLines(saved, ::then) else Sizes(v) { h -> then { Saves.video(v, h); tell(context, "Downloading in ${h}p") } }
        }
    }
}

@Composable
private fun SavedLines(saved: Saved, then: (() -> Unit) -> Unit) {
    val done = saved.step == Step.Done
    if (done) Text(factsOfSaved(saved), Modifier.padding(horizontal = 24.dp, vertical = 4.dp), style = Type.Small)
    Line(Icons.Rounded.Delete, if (done) "Remove from this phone" else "Cancel the download") { then { Saves.drop(saved) } }
}

internal fun factsOfSaved(s: Saved) = listOf(if (s.height > 0) "${s.height}p" else "", if (s.size > 0) sizeOf(s.size) else "").filter { it.isNotEmpty() }.joinToString(" • ")

/** The heights YouTube has. The one that is set for playing is marked. */
@Composable
private fun Sizes(v: Video, onPick: (Int) -> Unit) {
    var film by remember { mutableStateOf<Film?>(null) }
    var trouble by remember { mutableStateOf("") }
    var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(tries) {
        trouble = ""
        try { film = withContext(Dispatchers.IO) { Reels.film(v.id) } } catch (e: CancellationException) { throw e } catch (e: Exception) { trouble = (e as? Trouble)?.message ?: "Something went wrong" }
    }
    val found = film
    when {
        trouble.isNotEmpty() -> Notice(trouble, action = "Try again") { tries++ }
        found == null -> Waiting()
        found.live.isNotEmpty() -> Notice("Live streams cannot be downloaded", "When the stream is over, it can be.")
        found.ended -> Notice("This stream has only just ended", "It can be downloaded once YouTube has put it together.")
        else -> {
            val all = found.heights.distinct().sortedDescending()
            val usual = all.firstOrNull { it <= Settings.tallest.value } ?: all.lastOrNull()
            Text("${sizeOf(Saves.room)} free on this phone", Modifier.padding(horizontal = 24.dp, vertical = 4.dp), style = Type.Small)
            all.forEach { h -> Line(Icons.Rounded.Download, "${h}p", if (h == usual) "Your usual quality" else if (h >= 1440) "Very large" else "") { onPick(h) } }
        }
    }
}

@Composable
internal fun Line(icon: ImageVector, label: String, note: String = "", onPress: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onPress).heightIn(min = 52.dp).padding(horizontal = 24.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically,
) {
    Icon(icon, null, Modifier.size(24.dp), Ink.Text)
    Text(label, Modifier.weight(1f), style = Type.Body)
    if (note.isNotEmpty()) Text(note, style = Type.Small)
}
