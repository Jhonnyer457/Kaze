package com.kaze.app.ui.music

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaze.app.engine.Card
import com.kaze.app.engine.Mood
import com.kaze.app.ui.*

@Composable
fun MusicExplore(pad: PaddingValues) {
    var key by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    val state = rememberLazyListState()
    OnTabAgain { if (key.isEmpty()) state.animateScrollToItem(0) else key = "" }
    if (key.isEmpty()) return Tiles(state, pad) { key = it.key; name = it.name }
    // The open player goes first on back.
    BackHandler(!Nav.playerOpen) { key = "" }
    ShelfList(homeFeed(key), rememberLazyListState(), pad, songMenu()) { item("back", "back") { BackRow(name) { key = "" } } }
}

@Composable
private fun Tiles(state: LazyListState, pad: PaddingValues, onMood: (Mood) -> Unit) {
    val home = homeFeed("")
    val hits = cardFeed("top hits", "playlists")
    val fresh = cardFeed("new releases", "albums")
    val across = across(200.dp, 2)
    val rows = remember(home.moods, across) { home.moods.chunked(across) }
    LazyColumn(Modifier.fillMaxSize(), state, pad) {
        item("search", "search") { SearchLook("Buscar canciones, álbumes, artistas") }
        if (rows.isNotEmpty()) item("moods head", "head") { ShelfHead("Moods") }
        else if (home.trouble.isNotEmpty()) item("moods trouble", "line") { TroubleLine("Moods did not load. ${home.trouble}") { home.load(true) } }
        else if (!home.loaded) item("moods waiting", "waiting") { Waiting() }
        itemsIndexed(rows, { i, it -> "$i ${it[0].name}" }, { _, _ -> "moods" }) { _, row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
                row.forEach { MoodTile(it, Modifier.weight(1f)) { onMood(it) } }
                repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        cards("Top hits", "Charts and new", hits)
        cards("New releases", "Charts and new", fresh)
    }
}

private fun LazyListScope.cards(title: String, note: String, feed: Feed<Card>) {
    if (feed.empty) return
    item(title, "cards") {
        Column {
            ShelfHead(title, note)
            when {
                feed.items.isNotEmpty() -> CardTiles(feed.items)
                feed.trouble.isNotEmpty() -> TroubleLine(feed.trouble) { feed.load(true) }
                else -> Waiting()
            }
        }
    }
}

/** Looks like the search field and opens the search page. */
@Composable
internal fun SearchLook(text: String, modifier: Modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color: Color = Ink.Dim, onPress: () -> Unit = { Nav.go(Spot.Search) }) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).press("Buscar", onPress = onPress).clip(RoundedCornerShape(12.dp)).background(Ink.Chip).padding(horizontal = 14.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, Modifier.size(22.dp), Ink.Dim)
        Text(text, style = Type.Body, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val bloods = listOf(0xFF7A1424, 0xFF5B2333, 0xFF6B3322, 0xFF4B1D3F, 0xFF842B2B, 0xFF54301F, 0xFF3F1F35, 0xFF8A3A2E, 0xFF611C3A, 0xFF4A2A2A).map { Color(it) }

@Composable
private fun MoodTile(mood: Mood, modifier: Modifier, onPress: () -> Unit) {
    // From the name, so a mood keeps its colour when YouTube changes the order.
    val color = bloods[mood.name.hashCode().mod(bloods.size)]
    val paint = remember(color) { Brush.linearGradient(listOf(color, color.copy(red = color.red * 0.55f, green = color.green * 0.55f, blue = color.blue * 0.55f))) }
    Box(modifier.fillMaxHeight().heightIn(min = 60.dp).press(onPress = onPress).clip(RoundedCornerShape(10.dp)).background(paint).padding(horizontal = 14.dp, vertical = 10.dp), Alignment.CenterStart) {
        Text(mood.name, style = Type.Head, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
