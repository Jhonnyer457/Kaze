package com.kaze.app.ui.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaze.app.data.YouTube
import com.kaze.app.engine.Card
import com.kaze.app.engine.Pick
import com.kaze.app.engine.Track
import com.kaze.app.ui.*

private enum class Part { All, Songs, Artists, Albums, Playlists }

@Stable
private class Finds(val songs: Feed<Track>, val artists: Feed<Card>, val albums: Feed<Card>, val playlists: Feed<Card>) {
    val all = listOf(songs, artists, albums, playlists)
    fun cards(part: Part) = when (part) { Part.Artists -> artists; Part.Albums -> albums; else -> playlists }
}

@Composable
fun MusicFound(query: String, pad: PaddingValues) {
    var part by rememberSaveable { mutableStateOf(Part.All) }
    fun wants(p: Part) = part == Part.All || part == p
    val songs = held("songs $query", wants(Part.Songs)) { Feed(Track::id) { Page(YouTube.songs(query)) } }
    val artists = cardFeed(query, "artists", wants(Part.Artists))
    val albums = cardFeed(query, "albums", wants(Part.Albums))
    val playlists = cardFeed(query, "playlists", wants(Part.Playlists))
    val finds = remember(songs, artists, albums, playlists) { Finds(songs, artists, albums, playlists) }
    val menu = songMenu()

    Column(Modifier.fillMaxSize()) {
        LazyRow(Modifier.padding(vertical = 8.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Part.entries, { it.name }) { Chip(it.name, it == part) { part = it } }
        }
        key(part) {
            if (part == Part.All) Everything(query, finds, pad, menu) { part = it } else OnePart(query, part, finds, pad, menu)
        }
    }
}

@Composable
private fun OnePart(query: String, part: Part, finds: Finds, pad: PaddingValues, menu: (Track) -> Unit) {
    val playing by playingId()
    LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(), pad) {
        if (part == Part.Songs) {
            firstPage(finds.songs, "No songs for “$query”")
            songs(finds.songs.items, playing, menu)
        } else {
            val feed = finds.cards(part)
            firstPage(feed, "No ${part.name.lowercase()} for “$query”")
            items(feed.items, { it.id }, { "card" }) { CardRow(it) }
        }
    }
}

private fun LazyListScope.songs(all: List<Track>, playing: String, menu: (Track) -> Unit) =
    items(all, { "song ${it.id}" }, { "song" }) { SongRow(it, menu, current = it.id == playing) { playOne(it) } }

/** An artist or album named exactly like the search wins, else the first song. */
private fun best(query: String, finds: Finds): Pick? {
    val named = (finds.artists.items.take(3) + finds.albums.items.take(3)).firstOrNull { it.title.equals(query.trim(), true) }
    return (named ?: finds.artists.items.firstOrNull().takeIf { finds.songs.items.isEmpty() })?.let { Pick.Of(it) } ?: finds.songs.items.firstOrNull()?.let { Pick.Song(it) }
}

@Composable
private fun Everything(query: String, finds: Finds, pad: PaddingValues, menu: (Track) -> Unit, onPart: (Part) -> Unit) {
    val playing by playingId()
    val ready = finds.songs.done && finds.artists.done && finds.albums.done
    val top = if (ready) best(query, finds) else null
    val topSong = (top as? Pick.Song)?.track?.id
    val topCard = (top as? Pick.Of)?.card?.id
    LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(), pad) {
        val failed = finds.all.all { it.trouble.isNotEmpty() }
        if (failed) { item("trouble", "notice") { Notice("The search did not work", finds.songs.trouble, "Try again") { finds.all.forEach { it.load(true) } } }; return@LazyColumn }
        if (finds.all.all { it.empty }) { item("empty", "notice") { Notice("Nothing found for “$query”", "Check the spelling or try other words.") }; return@LazyColumn }
        // Always present, so the list stays at its top while sections come in one by one.
        item("top", "top") { if (top != null) TopResult(top, menu) else if (!ready) Waiting() }
        val songs = finds.songs.items.filter { it.id != topSong }.take(4)
        val artists = finds.artists.items.filter { it.id != topCard }.take(3)
        part(Part.Songs, finds.songs, onPart, songs.isEmpty()) { songs(songs, playing, menu) }
        part(Part.Artists, finds.artists, onPart, artists.isEmpty()) { items(artists, { "artist ${it.id}" }, { "card" }) { CardRow(it) } }
        part(Part.Albums, finds.albums, onPart) { item("albums", "tiles") { CardTiles(finds.albums.items.take(12)) } }
        part(Part.Playlists, finds.playlists, onPart) { item("playlists", "tiles") { CardTiles(finds.playlists.items.take(12)) } }
    }
}

private fun LazyListScope.part(part: Part, feed: Feed<*>, onPart: (Part) -> Unit, bare: Boolean = feed.items.isEmpty(), content: LazyListScope.() -> Unit) {
    if (feed.trouble.isNotEmpty()) return item("trouble $part", "line") { TroubleLine("${part.name} did not load. ${feed.trouble}") { feed.load(true) } }
    if (bare) return
    item("head $part", "head") { ShelfHead(part.name) { TextButton({ onPart(part) }) { Text("Ver todo", style = Type.Label, color = Ink.Dim) } } }
    content()
}

@Composable
private fun TopResult(pick: Pick, menu: (Track) -> Unit) {
    val song = (pick as? Pick.Song)?.track
    val card = (pick as? Pick.Of)?.card
    val art = song?.coverAt(px(84)) ?: card?.coverAt(px(84)).orEmpty()
    Column {
        ShelfHead("Top result")
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).press(if (song != null) "Reproducir" else "Open") { if (song != null) playOne(song) else if (card != null) Nav.go(Spot.Mix(card)) }
                .clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(Ink.Dried, Ink.Raised))).padding(start = 14.dp, top = 14.dp, bottom = 14.dp, end = 6.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            Box(Modifier.size(84.dp), Alignment.Center) {
                Art(art, Modifier.fillMaxSize(), if (card?.isArtist == true) CircleShape else RoundedCornerShape(8.dp))
                if (song != null) Icon(Icons.Rounded.PlayArrow, null, Modifier.size(40.dp).background(Ink.Blood, CircleShape).padding(6.dp), Ink.Text)
            }
            Column(Modifier.weight(1f)) {
                Text(song?.title ?: card?.title.orEmpty(), style = Type.Title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val by = song?.artist ?: card?.by.orEmpty()
                if (by.isNotEmpty()) Text(by, Modifier.padding(top = 2.dp), style = Type.Body, color = Ink.Dim, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (song != null) Tap(Icons.Rounded.MoreVert, "More for ${song.title}", tint = Ink.Dim) { menu(song) }
        }
    }
}
