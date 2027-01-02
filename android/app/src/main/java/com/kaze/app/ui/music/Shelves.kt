package com.kaze.app.ui.music

import androidx.compose.ui.unit.Density
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaze.app.engine.*
import com.kaze.app.ui.*

/** Shelves as YouTube orders them, with [top] above, endless and pulled down to refresh. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShelfList(feed: Feed<Shelf>, state: LazyListState, pad: PaddingValues, menu: (Track) -> Unit, top: LazyListScope.() -> Unit) {
    Endless(state, feed)
    Glow(state)
    PullToRefreshBox(feed.busy && feed.loaded, { feed.load(true) }, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state, pad) {
            top()
            firstPage(feed, "Nothing here yet", "Pull down to look again.")
            itemsIndexed(feed.items, { i, it -> "shelf $i ${it.title}" }, { _, it -> it.shape }) { _, shelf -> ShelfView(shelf, menu) }
            morePages(feed)
        }
    }
}

@Composable
internal fun ShelfView(shelf: Shelf, menu: (Track) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        when (shelf.shape) {
            Shape.Songs -> SongColumns(shelf, menu)
            Shape.Dial -> { ShelfHead(shelf.title, shelf.note); Dial(shelf.picks, menu) }
            Shape.Cards -> { ShelfHead(shelf.title, shelf.note); Tiles(shelf.picks, menu) }
        }
    }
}

/** So many columns in sight at once. */
private class Beside(private val many: Int) : PageSize {
    override fun Density.calculateMainAxisPageSize(availableSpace: Int, pageSpacing: Int) = (availableSpace - pageSpacing * (many - 1)) / many
    override fun equals(other: Any?) = other is Beside && other.many == many
    override fun hashCode() = many
}

/** Four songs to a column; a swipe settles on the next column. */
@Composable
private fun SongColumns(shelf: Shelf, menu: (Track) -> Unit) {
    val songs = remember(shelf) { shelf.picks.filterIsInstance<Pick.Song>().map { it.track } }
    val columns = remember(shelf) { shelf.picks.chunked(4) }
    val playing by playingId()
    ShelfHead(shelf.title, shelf.note) { if (songs.size > 1) PlayAll { playAll(songs) } }
    val across = across(300.dp, most = 3)
    HorizontalPager(rememberPagerState { columns.size }, pageSize = Beside(across), contentPadding = PaddingValues(end = if (columns.size > 1) 40.dp else 0.dp), verticalAlignment = Alignment.Top) { at ->
        Column {
            columns[at].forEach { pick ->
                when (pick) {
                    is Pick.Song -> SongRow(pick.track, menu, current = pick.track.id == playing) { playOne(pick.track) }
                    is Pick.Of -> CardRow(pick.card)
                }
            }
        }
    }
}

@Composable
private fun PlayAll(onPress: () -> Unit) {
    Box(Modifier.heightIn(min = 48.dp).press(onPress = onPress), Alignment.Center) {
        Text("Reproducir todo", Modifier.border(1.dp, Ink.Line, CircleShape).padding(horizontal = 14.dp, vertical = 8.dp), style = Type.Label)
    }
}

@Composable
private fun Tiles(picks: List<Pick>, menu: (Track) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        itemsIndexed(picks, { i, it -> "$i ${it.id}" }, { _, _ -> "tile" }) { _, pick ->
            when (pick) {
                is Pick.Song -> SongTile(pick.track, menu)
                is Pick.Of -> CardTile(pick.card)
            }
        }
    }
}

private val Pick.id get() = when (this) { is Pick.Song -> track.id; is Pick.Of -> card.id }

@Composable
internal fun CardTiles(cards: List<Card>) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(cards, { it.id }, { "tile" }) { CardTile(it) }
    }
}

/** The speed dial: three by three covers to a page, six by three where there is room. */
@Composable
private fun Dial(picks: List<Pick>, menu: (Track) -> Unit) {
    val across = if (across(300.dp) == 1) 3 else 6
    val pages = remember(picks, across) { picks.chunked(across * 3) }
    val state = rememberPagerState { pages.size }
    HorizontalPager(state, contentPadding = PaddingValues(horizontal = 16.dp), pageSpacing = 16.dp, verticalAlignment = Alignment.Top) { at ->
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            pages[at].chunked(across).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { DialKey(it, menu, Modifier.weight(1f)) }
                    repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    if (pages.size > 1) Dots(state)
}

private val shade = Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xE6000000))

@Composable
private fun DialKey(pick: Pick, menu: (Track) -> Unit, modifier: Modifier) {
    val song = (pick as? Pick.Song)?.track
    val card = (pick as? Pick.Of)?.card
    val hold: (() -> Unit)? = if (song != null) ({ menu(song) }) else null
    Box(modifier.aspectRatio(1f).pressOrHold(null, hold) { if (song != null) playOne(song) else if (card != null) Nav.go(Spot.Mix(card)) }) {
        Art(song?.coverAt(px(116)) ?: card?.coverAt(px(116)).orEmpty(), Modifier.fillMaxSize(), RoundedCornerShape(6.dp))
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)).background(shade))
        Text(song?.title ?: card?.title.orEmpty(), Modifier.align(Alignment.BottomStart).padding(8.dp), style = Type.Small, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Dots(state: PagerState) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
        repeat(state.pageCount) { i -> Spacer(Modifier.size(6.dp).drawBehind { drawCircle(if (state.currentPage == i) Ink.Text else Ink.Line) }) }
    }
}
