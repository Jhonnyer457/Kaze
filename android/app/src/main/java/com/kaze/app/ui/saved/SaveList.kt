package com.kaze.app.ui.saved

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Settings
import com.kaze.app.data.Side
import com.kaze.app.engine.Track
import com.kaze.app.engine.Video
import com.kaze.app.play.Pack
import com.kaze.app.play.Saved
import com.kaze.app.play.Saves
import com.kaze.app.play.Step
import com.kaze.app.ui.*
import com.kaze.app.ui.tube.videosIn
import kotlinx.coroutines.launch

/** How far a playlist is on its way to this phone. */
@Immutable
internal class ListState(val sign: ImageVector, val says: String, val whole: Boolean = false)

/** What is on the phone of [p], in the order of the playlist. */
internal fun Pack.among(all: List<Saved>): List<Saved> {
    val wanted = holds.toHashSet()
    val here = all.filter { it.side == side && it.id in wanted }.associateBy { it.id }
    return holds.mapNotNull { here[it] }
}

/** Gives [content] a press that downloads a list, tries again what failed, or opens it among the downloads. */
@Composable
internal fun SavingList(side: Side, id: String, ids: Set<String>, save: () -> Unit, content: @Composable (ListState, () -> Unit) -> Unit) {
    val packs by Saves.packs.collectAsState()
    val all by Saves.all.collectAsState()
    val pack = packs.firstOrNull { it.side == side && it.id == id }
    val here = remember(pack, all) { pack?.among(all).orEmpty() }
    val fresh = if (pack == null) 0 else ids.count { it !in pack.holds }
    val done = here.count { it.step == Step.Done }
    val failed = here.filter { it.step == Step.Failed }
    when {
        pack == null -> content(ListState(Icons.Rounded.Download, "Download all"), save)
        here.any { it.step == Step.Waiting || it.step == Step.Loading } -> content(ListState(Icons.Rounded.Downloading, "Downloading, $done of ${here.size} ready")) { Nav.go(Spot.SavedList(id)) }
        failed.isNotEmpty() -> content(ListState(Icons.Rounded.Refresh, "Try again, ${failed.size} did not load")) { Saves.againAll(failed) }
        fresh > 0 -> content(ListState(Icons.Rounded.Download, "Download $fresh new"), save)
        else -> content(ListState(Icons.Rounded.DownloadDone, "Descargado", true)) { Nav.go(Spot.SavedList(id)) }
    }
}

internal fun saveSongList(context: Context, p: Pack, songs: List<Track>) {
    val n = Saves.songPack(p.id, p.title, p.by, songs)
    tell(context, if (n == 0) "Already in your downloads" else if (n == 1) "Downloading 1 song" else "Downloading $n songs")
}

/** The button under the head of a video playlist. [wait] while the list itself is still being read. */
@Composable
internal fun SaveListButton(id: String, title: String, videos: List<Video>, wait: Boolean) {
    var open by remember(id) { mutableStateOf(false) }
    val some = remember(videos) { videos.filter { !it.live } }
    SavingList(Side.Tube, id, remember(some) { some.mapTo(HashSet()) { it.id } }, { open = true }) { state, press ->
        Button(press, Modifier.fillMaxWidth(), !wait && some.isNotEmpty(), colors = ButtonDefaults.buttonColors(Ink.Chip, if (state.whole) Ink.Bright else Ink.Text, Ink.Chip, Ink.Dim)) {
            Icon(state.sign, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (wait) "Reading the whole playlist" else state.says, style = Type.Label, color = LocalContentColor.current, maxLines = 1)
        }
    }
    if (open) ListSheet(id, title, some) { open = false }
}

/** Megabits a second YouTube's picture and sound take together, roughly. */
private val sizes = listOf(1080 to 1.9f, 720 to 1.05f, 480 to 0.5f, 360 to 0.3f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListSheet(id: String, title: String, videos: List<Video>, onGone: () -> Unit) {
    val context = LocalContext.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val new = remember { videos.filter { Saves.find(Side.Tube, it.id) == null } }
    val seconds = new.sumOf { it.lastsMs } / 1000
    val usual = sizes.firstOrNull { it.first <= Settings.tallest.value }?.first ?: 360
    ModalBottomSheet(onGone, sheetState = sheet, containerColor = Ink.Raised, contentColor = Ink.Text) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            Text("Download ${videosIn(new.size)}", Modifier.padding(horizontal = 24.dp), style = Type.Title)
            Text("${sizeOf(Saves.room)} free on this phone", Modifier.padding(horizontal = 24.dp, vertical = 4.dp), style = Type.Small)
            for ((h, rate) in sizes) {
                val about = if (seconds > 0) "about ${sizeOf((seconds * rate * 125_000).toLong())}" else ""
                Line(Icons.Rounded.Download, "${h}p" + if (h == usual) " (your usual)" else "", about) {
                    Saves.videoPack(id, title, "", videos, h)
                    tell(context, "Downloading ${videosIn(new.size)}")
                    scope.launch { sheet.hide() }.invokeOnCompletion { onGone() }
                }
            }
        }
    }
}
