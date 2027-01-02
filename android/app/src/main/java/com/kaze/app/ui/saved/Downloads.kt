package com.kaze.app.ui.saved

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Side
import com.kaze.app.play.Pack
import com.kaze.app.play.Play
import com.kaze.app.play.Saved
import com.kaze.app.play.Saves
import com.kaze.app.play.Step
import com.kaze.app.ui.*
import com.kaze.app.ui.music.SongRow
import com.kaze.app.ui.music.playAll
import com.kaze.app.ui.music.playingId
import com.kaze.app.ui.music.songMenu
import com.kaze.app.ui.tube.SmallRow
import com.kaze.app.ui.tube.WithMenu
import com.kaze.app.ui.tube.BackRow

/** What is kept on this phone: videos on the YouTube side, songs on the Music side. Playlists first, then what was downloaded by itself. */
@Composable
fun DownloadsPage(pad: PaddingValues) {
    val every by Saves.all.collectAsState()
    val lists by Saves.packs.collectAsState()
    val side = Nav.side
    val mine = remember(every, side) { every.filter { it.side == side } }
    val packs = remember(lists, side) { lists.filter { it.side == side } }
    val held = remember(packs) { packs.flatMapTo(HashSet()) { it.holds } }
    val single = remember(mine, held) { mine.filter { it.own || it.id !in held } }
    val done = remember(mine) { mine.filter { it.step == Step.Done } }
    Column(Modifier.fillMaxSize()) {
        Text("Descargas", Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp).semantics { heading() }, style = Type.Huge)
        Items(single, pad, inOrder = false) {
            if (mine.isEmpty()) item("empty") { if (side == Side.Tube) Notice("No downloaded videos yet", "Press Download under a video or on a playlist. Downloads play without internet.") else Notice("No downloaded songs yet", "Press Download on a playlist, or in the menu of a song. Downloads play without internet.") }
            else item("head") { Head(if (side == Side.Tube) Icons.Rounded.VideoLibrary else Icons.Rounded.MusicNote, if (side == Side.Tube) "Videos" else "Canciones", factsOf(done), mine.size - done.size, done.isNotEmpty()) { playSaved(done, 0) } }
            if (packs.isNotEmpty()) item("lists") { Title("Listas") }
            items(packs, { "list ${it.id}" }, { "list" }) { p -> PackRow(p, remember(p, mine) { p.among(mine) }) }
            if (packs.isNotEmpty() && single.isNotEmpty()) item("singles") { Title(if (side == Side.Tube) "Single videos" else "Single songs") }
        }
    }
}

/** A downloaded playlist, played and shown from this phone alone. */
@Composable
fun SavedListPage(id: String, pad: PaddingValues) {
    val every by Saves.all.collectAsState()
    val lists by Saves.packs.collectAsState()
    val side = Nav.side
    val pack = lists.firstOrNull { it.side == side && it.id == id }
    val all = remember(every, pack) { pack?.among(every).orEmpty() }
    val done = remember(all) { all.filter { it.step == Step.Done } }
    // Its last song was removed, or all of it.
    LaunchedEffect(pack == null) { if (pack == null && Nav.here == Spot.SavedList(id)) Nav.back() }
    Column(Modifier.fillMaxSize()) {
        BackRow(pack?.title.orEmpty())
        Items(all, pad, inOrder = true) { if (pack != null) item("head") { PackHead(pack, all, done) } }
    }
}

private fun playSaved(done: List<Saved>, at: Int, mixed: Boolean = false) {
    if (done.isEmpty()) return
    val some = if (mixed) done.shuffled() else done
    if (some[0].side == Side.Tube) { Play.videos(some.map { it.clip }, at); Nav.playerOpen = true } else playAll(some.map { it.track }, at)
}

private val Saved.clip get() = video.copy(facts = factsOfSaved(this), length = if (durationMs > 0) clock(durationMs) else "")

/** Rows of downloads under [top]. What is on its way stands in its place when [inOrder], else before the rest. */
@Composable
private fun Items(all: List<Saved>, pad: PaddingValues, inOrder: Boolean, top: LazyListScope.() -> Unit) = WithMenu { onMenu ->
    val menu = songMenu()
    val playing by playingId()
    val done = remember(all) { all.filter { it.step == Step.Done } }
    val rows = remember(all) { if (inOrder) all else all.filter { it.step != Step.Done } + done }
    val shown = remember(done) { done.withIndex().associate { (i, s) -> s.key to i } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
        top()
        items(rows, { it.key }, { if (it.step == Step.Done) "${it.side}" else "coming" }) { s ->
            val at = shown[s.key]
            if (at == null) Coming(s, if (s.side == Side.Tube) 96.dp else 48.dp, if (s.side == Side.Tube) 54.dp else 48.dp)
            else if (s.side == Side.Tube) SmallRow(remember(s) { s.clip }, onMenu, onOpen = { playSaved(done, at) })
            else SongRow(remember(s) { s.track }, menu, current = s.id == playing) { playSaved(done, at) }
        }
    }
}

/** "12 songs • 45 min • 130 MB" */
private fun factsOf(all: List<Saved>, count: Boolean = true): String {
    val n = all.size
    val many = if (all.firstOrNull()?.side == Side.Music) (if (n == 1) "1 song" else "$n songs") else if (n == 1) "1 video" else "$n videos"
    val size = all.sumOf { if (it.step == Step.Done) it.size else 0L }
    return listOf(if (count) many else "", lasts(all.sumOf { it.durationMs }), if (size > 0) sizeOf(size) else "").filter { it.isNotEmpty() }.joinToString(" • ")
}

@Composable
private fun Title(text: String) = Text(text, Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp).semantics { heading() }, style = Type.Title)

/** The first cover with the edges of more behind it, or four covers of an own mix of songs. */
@Composable
private fun PackArt(all: List<Saved>, wide: Dp, tall: Dp) {
    val arts = remember(all.map { it.key }, all.count { it.step == Step.Done }) { all.distinctBy { it.art }.take(4).map { it.cover } }
    val music = all.firstOrNull()?.side == Side.Music
    Column(Modifier.width(wide), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
        Spacer(Modifier.fillMaxWidth(0.80f).height(3.dp).background(Ink.Line, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
        Spacer(Modifier.fillMaxWidth(0.90f).height(3.dp).background(Ink.Dried, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
        Box(Modifier.size(wide, tall).clip(RoundedCornerShape(8.dp)).background(Ink.Chip)) {
            if (music && arts.size == 4) Column { for (two in arts.chunked(2)) Row { for (a in two) Art(a, Modifier.size(wide / 2, tall / 2), RectangleShape) } }
            else arts.firstOrNull()?.let { Art(it, Modifier.fillMaxSize(), RectangleShape) }
        }
    }
}

@Composable
private fun PackRow(p: Pack, all: List<Saved>) {
    val done = all.count { it.step == Step.Done }
    Row(Modifier.fillMaxWidth().press("Open") { Nav.go(Spot.SavedList(p.id)) }.padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        if (p.side == Side.Tube) PackArt(all, 128.dp, 72.dp) else PackArt(all, 64.dp, 64.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Text(p.title, style = Type.Label, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(factsOf(all), style = Type.Small, maxLines = 2)
            if (done < all.size) Along(all, done)
        }
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(24.dp), Ink.Dim)
    }
}

/** How much of a list has arrived. */
@Composable
private fun Along(all: List<Saved>, done: Int) {
    val failed = all.count { it.step == Step.Failed }
    RedLine(all.sumOf { if (it.step == Step.Done) 1.0 else it.part.toDouble() }.toFloat() / all.size)
    Text("$done of ${all.size} ready" + if (failed > 0) " • $failed did not load" else "", style = Type.Small, color = if (failed > 0) Ink.Bright else Ink.Dim)
}

@Composable
private fun PackHead(p: Pack, all: List<Saved>, done: List<Saved>) {
    var asks by remember { mutableStateOf(false) }
    val failed = all.filter { it.step == Step.Failed }
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (p.side == Side.Tube) PackArt(all, 160.dp, 90.dp) else PackArt(all, 120.dp, 120.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
                Text(p.title, style = Type.Title, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (p.by.isNotEmpty()) Text(p.by, style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(factsOf(all), style = Type.Small)
            }
        }
        if (done.size < all.size) Column(verticalArrangement = Arrangement.spacedBy(5.dp)) { Along(all, done.size) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button({ playSaved(done, 0) }, Modifier.weight(1f), done.isNotEmpty(), colors = ButtonDefaults.buttonColors(Ink.Text, Ink.Back)) { Text("Reproducir todo", style = Type.Label, color = LocalContentColor.current, maxLines = 1) }
            Button({ playSaved(done, 0, mixed = true) }, Modifier.weight(1f), done.isNotEmpty(), colors = ButtonDefaults.buttonColors(Ink.Chip, Ink.Text)) { Text("Aleatorio", style = Type.Label, color = LocalContentColor.current, maxLines = 1) }
            if (failed.isNotEmpty()) Tap(Icons.Rounded.Refresh, "Try again what did not load") { Saves.againAll(failed) }
            Tap(Icons.Rounded.Delete, "Remove this playlist from the phone", tint = Ink.Dim) { asks = true }
        }
    }
    if (asks) AlertDialog(
        { asks = false }, { TextButton({ asks = false; Saves.dropPack(p) }) { Text("Quitar", style = Type.Label, color = Ink.Bright) } },
        dismissButton = { TextButton({ asks = false }) { Text("Keep", style = Type.Label) } }, containerColor = Ink.Raised,
        title = { Text("Remove this playlist?", style = Type.Title) },
        text = { Text("Its downloads leave this phone. What you also downloaded by itself or in another playlist stays.", style = Type.Body) },
    )
}

@Composable
private fun Head(icon: ImageVector, title: String, facts: String, coming: Int, done: Boolean, onPlay: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).background(Brush.linearGradient(listOf(Ink.Dried, Ink.Raised)), RoundedCornerShape(16.dp)).padding(16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).background(Ink.Blood, RoundedCornerShape(12.dp)), Alignment.Center) { Icon(icon, null, Modifier.size(28.dp), Color.White) }
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.Title)
            Text(listOf(facts.takeIf { done }.orEmpty(), if (coming > 0) "$coming on the way" else "").filter { it.isNotEmpty() }.joinToString(" • "), style = Type.Small)
        }
        if (done) Box(Modifier.size(48.dp).press("Reproducir todo", 0.92f, onPlay).background(Color.White, CircleShape), Alignment.Center) { Icon(Icons.Rounded.PlayArrow, "Reproducir todo", Modifier.size(30.dp), Color.Black) }
    }
}

@Composable
private fun RedLine(to: Float) {
    val part by animateFloatAsState(to, label = "part")
    Spacer(Modifier.fillMaxWidth().height(3.dp).drawBehind {
        drawRoundRect(Ink.Line, cornerRadius = CornerRadius(size.height))
        drawRoundRect(Ink.Blood, size = Size(size.width * part, size.height), cornerRadius = CornerRadius(size.height))
    })
}

/** A download on its way, with a red line for how far it is. */
@Composable
private fun Coming(s: Saved, wide: Dp, tall: Dp) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 16.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Art(s.art, Modifier.size(wide, tall))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp), Arrangement.spacedBy(5.dp)) {
            Text(s.title, style = Type.Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (s.step == Step.Failed) Text(s.trouble.ifEmpty { "This did not load" }, style = Type.Small, color = Ink.Bright, maxLines = 2)
            else {
                RedLine(s.part)
                Text(if (s.step == Step.Waiting) "Waiting" else if (s.size == 0L) "Starting" else "${sizeOf(s.got)} of ${sizeOf(s.size)}", style = Type.Small)
            }
        }
        if (s.step == Step.Failed) Tap(Icons.Rounded.Refresh, "Try again") { Saves.again(s) }
        Tap(Icons.Rounded.Close, "Cancel the download of ${s.title}", tint = Ink.Dim) { Saves.drop(s) }
    }
}
