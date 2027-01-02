package com.kaze.app.ui.music

import com.kaze.app.play.Step
import com.kaze.app.play.Saves
import com.kaze.app.data.Side
import androidx.compose.material.icons.rounded.Download
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Account
import com.kaze.app.data.Keep
import com.kaze.app.data.Who
import com.kaze.app.data.YouTube
import com.kaze.app.engine.Card
import com.kaze.app.engine.Track
import com.kaze.app.ui.*

private enum class Kind { Playlists, Songs, Artists, Albums }

private val Card.kind get() = when { isArtist -> Kind.Artists; id.startsWith("MPRE") || id.startsWith("OLAK") -> Kind.Albums; else -> Kind.Playlists }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicLibrary(pad: PaddingValues) {
    val who by Account.who.collectAsState()
    val member = who is Who.Member
    // LM is the liked songs, which have their own row here.
    val feed = held("library", member) { Feed(Card::id) { Page(YouTube.library().filter { it.id != "LM" }) } }
    val state = rememberLazyListState()
    OnTabAgain { state.animateScrollToItem(0) }
    if (member) PullToRefreshBox(feed.busy && feed.loaded, { feed.load(true) }, Modifier.fillMaxSize()) { Shelves(feed, state, pad) }
    else Shelves(null, state, pad)
}

/** [feed] is null for a guest. */
@Composable
private fun Shelves(feed: Feed<Card>?, state: LazyListState, pad: PaddingValues) {
    val heard by Keep.heard.collectAsState()
    val liked by Keep.likedSongs.collectAsState()
    var picked by rememberSaveable { mutableStateOf<Kind?>(null) }
    val cards = feed?.items.orEmpty()
    val hasLiked = feed != null || liked.isNotEmpty()
    val kinds = remember(cards, hasLiked, heard.isEmpty()) { Kind.entries.filter { k -> cards.any { it.kind == k } || k == Kind.Songs && (hasLiked || heard.isNotEmpty()) } }
    val on = picked.takeIf { it in kinds }
    val shown = remember(cards, on) { if (on == null) cards else cards.filter { it.kind == on } }
    val recent = when (on) { null -> heard.take(10); Kind.Songs -> heard; else -> emptyList() }
    val playing by playingId()
    val menu = songMenu()

    LazyColumn(Modifier.fillMaxSize(), state, pad) {
        item("title", "title") { Text("Biblioteca", Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp).semantics { heading() }, style = Type.Huge) }
        if (kinds.size > 1) item("kinds", "kinds") {
            LazyRow(Modifier.padding(vertical = 6.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(kinds, { it.name }) { Chip(it.name, it == on) { picked = if (it == on) null else it } }
            }
        }
        if (feed == null) item("invite", "invite") { Invite() }
        if (hasLiked && (on == null || on == Kind.Songs)) item("liked", "liked") { LikedRow(if (feed == null) counted(liked) else "") }
        if (on == null || on == Kind.Songs) item("downloads", "liked") { DownloadsRow() }
        if (feed != null && on != Kind.Songs) when {
            feed.trouble.isNotEmpty() -> item("trouble", "line") { TroubleLine("Your library did not load. ${feed.trouble}") { feed.load(true) } }
            !feed.loaded -> item("first wait", "waiting") { Waiting() }
        }
        items(shown, { "card ${it.id}" }, { "card" }) { CardRow(it) }
        if (recent.isNotEmpty()) item("recent", "head") { ShelfHead("Recently played") }
        items(recent, { "song ${it.id}" }, { "song" }) { SongRow(it, menu, current = it.id == playing) { playOne(it) } }
        item("settings", "settings") { SettingsRow() }
    }
}

/** How many songs, and how long they last together. */
internal fun timed(songs: List<Track>, more: Boolean = false): String {
    val time = com.kaze.app.ui.lasts(songs.sumOf { it.durationMs })
    if (songs.isEmpty()) return ""
    return if (more) "${songs.size}+ songs" + if (time.isEmpty()) "" else " • $time so far" else counted(songs) + if (time.isEmpty()) "" else " • $time"
}

internal fun counted(songs: List<Track>) = when (songs.size) { 0 -> ""; 1 -> "1 song"; else -> "${songs.size} songs" }

@Composable
private fun Invite() {
    Column(Modifier.fillMaxWidth().padding(16.dp).background(Brush.linearGradient(listOf(Ink.Dried, Ink.Raised)), RoundedCornerShape(14.dp)).padding(18.dp)) {
        Text("Bring your own music", style = Type.Head)
        Text("Sign in to see your playlists, albums, artists and liked songs. Until then, songs you like and play are kept on this phone.", Modifier.padding(top = 4.dp, bottom = 12.dp), style = Type.Body, color = Ink.Dim)
        Button({ Nav.go(Spot.SignIn) }, Modifier.heightIn(min = 48.dp)) { Text("Iniciar sesión", style = Type.Label) }
    }
}

@Composable
internal fun LikedArt(size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).background(Brush.linearGradient(listOf(Ink.Blood, Ink.Dried)), RoundedCornerShape(8.dp)), Alignment.Center) { Icon(Icons.Rounded.Favorite, null, Modifier.size(size * 0.42f), Ink.Text) }
}

@Composable
private fun LikedRow(note: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).press("Open") { Nav.go(Spot.LikedSongs) }.padding(horizontal = 16.dp, vertical = 4.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        LikedArt(56.dp)
        Column {
            Text("Canciones que te gustan", style = Type.Label)
            if (note.isNotEmpty()) Text(note, style = Type.Small)
        }
    }
}

@Composable
private fun DownloadsRow() {
    val all by Saves.all.collectAsState()
    val n = all.count { it.side == Side.Music && it.step == Step.Done }
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).press("Open") { Nav.open(Spot.Downloads) }.padding(horizontal = 16.dp, vertical = 4.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).background(Brush.linearGradient(listOf(Ink.Dried, Ink.Raised)), RoundedCornerShape(8.dp)), Alignment.Center) { Icon(Icons.Rounded.Download, null, Modifier.size(26.dp), Ink.Text) }
        Column {
            Text("Descargas", style = Type.Label)
            Text(if (n == 0) "Songs to play without internet" else if (n == 1) "1 song" else "$n songs", style = Type.Small)
        }
    }
}

@Composable
private fun SettingsRow() {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 56.dp).press("Open") { Nav.go(Spot.SettingsPage) }.padding(horizontal = 16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.width(56.dp), Alignment.Center) { Icon(Icons.Rounded.Settings, null, Modifier.size(24.dp), Ink.Dim) }
        Text("Ajustes", style = Type.Label)
    }
}
