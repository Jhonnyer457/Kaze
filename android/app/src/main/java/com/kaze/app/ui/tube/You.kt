package com.kaze.app.ui.tube

import com.kaze.app.play.Step
import com.kaze.app.play.Saves
import com.kaze.app.data.Side
import androidx.compose.material.icons.rounded.Download
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Account
import com.kaze.app.data.Keep
import com.kaze.app.data.Who
import com.kaze.app.engine.Profile
import com.kaze.app.engine.Video
import com.kaze.app.engine.VideoKind
import com.kaze.app.ui.*
import kotlinx.coroutines.launch

private const val MINUTE = 60_000L

@Composable
fun TubeYou(pad: PaddingValues) {
    val who by Account.who.collectAsState()
    val state = rememberLazyListState()
    WithMenu { onMenu ->
        LazyColumn(Modifier.fillMaxSize(), state, pad) {
            item("back") { BackRow("History and playlists") }
            item("who") { (who as? Who.Member)?.let { Myself(it.profile) } ?: Stranger() }
            item("history") { if (who is Who.Member) MemberHistory(onMenu) else GuestHistory(onMenu) }
            item("downloads") { DownloadsLine() }
            item("lists") { if (who is Who.Member) MemberLists() else GuestLists() }
            item("settings") {
                Column {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Ink.Line)
                    MenuLine(Icons.Outlined.Settings, "Ajustes") { Nav.go(Spot.SettingsPage) }
                }
            }
        }
    }
}

@Composable
private fun Myself(me: Profile) {
    Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        if (me.name.isEmpty() && me.photo.isEmpty()) Icon(Icons.Rounded.AccountCircle, null, Modifier.size(72.dp), Ink.Faint) else Face(me.photo, me.name, 72.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Text(me.name.ifEmpty { "Signed in" }, style = Type.Huge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (me.handle.isNotEmpty()) Text(me.handle, style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Stranger() {
    Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Text("Make it yours", style = Type.Huge)
        Text("Sign in with Google to see your subscriptions, playlists and history here.", style = Type.Body, color = Ink.Dim)
        Button({ Nav.go(Spot.SignIn) }) { Text("Iniciar sesión", style = Type.Label) }
    }
}

@Composable
private fun Title(text: String, onAll: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).semantics { heading() }, style = Type.Title)
        if (onAll != null) TextButton(onAll) { Text("View all", style = Type.Label, color = Ink.Bright) }
    }
}

@Composable
private fun MemberHistory(onMenu: (Video) -> Unit) {
    val feed = rememberList("FEhistory", staleMs = MINUTE)
    val scope = rememberCoroutineScope()
    HistoryRow(feed.items, onMenu) {
        when {
            feed.trouble.isNotEmpty() -> Notice("Your history did not load", feed.trouble, "Try again") { scope.launch { feed.again() } }
            !feed.done -> Waiting()
            else -> Quiet("Videos you watch show here.")
        }
    }
}

@Composable
private fun GuestHistory(onMenu: (Video) -> Unit) {
    val watched by Keep.watched.collectAsState()
    HistoryRow(watched, onMenu) { Quiet("Videos you watch show here. They stay on this phone.") }
}

@Composable
private fun HistoryRow(all: List<Video>, onMenu: (Video) -> Unit, empty: @Composable () -> Unit) {
    val some = remember(all) { all.filter { it.plays }.take(20) }
    Column(Modifier.padding(top = 8.dp)) {
        Title("Historial", if (some.isEmpty()) null else ({ Nav.go(Spot.VideoList("FEhistory", "Historial")) }))
        if (some.isEmpty()) empty()
        else LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(some, { it.key }) { SmallCard(it, onMenu) }
        }
    }
}

@Composable
private fun Quiet(text: String) = Text(text, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = Type.Body, color = Ink.Dim)

@Composable
private fun MemberLists() {
    val guide = rememberGuide()
    val scope = rememberCoroutineScope()
    // The guide may name these two itself, in the account's language.
    val own = remember(guide.items) { guide.items.filter { it.kind == VideoKind.List && it.id != "WL" && it.id != "LL" } }
    Column(Modifier.padding(top = 16.dp)) {
        Title("Listas")
        MenuLine(Icons.Outlined.WatchLater, "Watch later") { Nav.go(Spot.VideoList("WL", "Watch later")) }
        LikedLine()
        own.forEach { list -> MenuLine(Icons.AutoMirrored.Rounded.PlaylistPlay, list.title) { open(list) } }
        if (guide.trouble.isNotEmpty() && !guide.done) Notice("Your playlists did not load", guide.trouble, "Try again") { scope.launch { guide.start() } }
        else if (!guide.done) Waiting()
    }
}

@Composable
private fun GuestLists() {
    val liked by Keep.likedVideos.collectAsState()
    Column(Modifier.padding(top = 16.dp)) {
        Title("Listas")
        LikedLine(videosIn(liked.size))
    }
}

@Composable
private fun DownloadsLine() {
    val all by Saves.all.collectAsState()
    Column(Modifier.padding(top = 16.dp)) { MenuLine(Icons.Rounded.Download, "Descargas", videosIn(all.count { it.side == Side.Tube && it.step == Step.Done })) { Nav.open(Spot.Downloads) } }
}

@Composable
private fun LikedLine(note: String = "") = MenuLine(Icons.Outlined.ThumbUp, "Videos que te gustan", note) { Nav.go(Spot.VideoList("LL", "Videos que te gustan")) }

/** "12 videos"; [more] when the list goes on past those loaded. */
fun videosIn(n: Int, more: Boolean = false): String = when { more -> "$n+ videos"; n == 1 -> "1 video"; n == 0 -> "No videos yet"; else -> "$n videos" }
