package com.kaze.app.ui.music

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Keep
import com.kaze.app.engine.Mood
import com.kaze.app.engine.Pick
import com.kaze.app.engine.Shape
import com.kaze.app.engine.Shelf
import com.kaze.app.ui.Chip

@Composable
fun MusicHome(pad: PaddingValues) {
    var mood by rememberSaveable { mutableStateOf("") }
    val home = homeFeed("")
    val shown = if (mood.isEmpty()) home else homeFeed(mood)
    val state = rememberLazyListState()
    val menu = songMenu()
    val heard by Keep.heard.collectAsState()
    val again = remember(heard) { Shelf("Volver a escuchar", "", Shape.Cards, heard.take(20).map { Pick.Song(it) }) }
    OnTabAgain { state.animateScrollToItem(0) }
    ShelfList(shown, state, pad, menu) {
        item("moods", "moods") { Moods(home.moods, mood) { mood = if (mood == it) "" else it } }
        if (mood.isEmpty() && heard.isNotEmpty()) item("again", Shape.Cards) { ShelfView(again, menu) }
    }
}

/** Always one item tall, so the list keeps its place when the moods arrive. */
@Composable
private fun Moods(moods: List<Mood>, on: String, onPick: (String) -> Unit) {
    LazyRow(Modifier.fillMaxWidth().padding(top = 8.dp).height(40.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(moods, { i, it -> "$i ${it.name}" }) { _, it -> Chip(it.name, it.key == on) { onPick(it.key) } }
    }
}
