package com.kaze.app.ui.music

import com.kaze.app.data.Side
import com.kaze.app.play.Pack
import com.kaze.app.ui.saved.SavingList
import com.kaze.app.ui.saved.saveSongList
import com.kaze.app.ui.saved.tell
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Account
import com.kaze.app.data.Keep
import com.kaze.app.data.Who
import com.kaze.app.data.YouTube
import com.kaze.app.engine.Card
import com.kaze.app.engine.Songs
import com.kaze.app.engine.Track
import com.kaze.app.ui.*
import coil3.compose.AsyncImage
import coil3.request.ImageRequest

/** What a list still lacks: nothing, pages on their way, or pages that load only when scrolled to. */
private enum class Rest { None, Coming, Later }
private fun Feed<*>.after(ends: Boolean) = if (next.isEmpty()) Rest.None else if (ends && moreTrouble.isEmpty() && items.size < 2000) Rest.Coming else Rest.Later

@Composable
fun MixPage(card: Card, pad: PaddingValues) {
    // Songs of an album come without a cover of their own.
    fun Songs.page() = Page(tracks.map { if (it.cover.isEmpty()) it.copy(cover = card.cover) else it }, next)
    val feed = held("mix ${card.id}") { Feed(after = { YouTube.moreMix(it).page() }) { YouTube.mix(card.id).page() } }
    // All of it, for the whole time and the download. A radio never ends.
    val ends = !card.id.removePrefix("VL").let { it.startsWith("RD") && !it.startsWith("RDCLAK") }
    LaunchedEffect(feed, feed.loaded) { if (ends && feed.loaded) feed.rest() }
    val pack = Pack(Side.Music, card.id, card.title, card.by, emptyList())
    val more = feed.after(ends)
    SongsPage(card.title, feed.items, feed, "No songs here", "", pad) { if (card.isArtist) ArtistHead(card, feed.items, pack, more) else MixHead(card, feed.items, pack, more) }
}

@Composable
fun LikedSongs(pad: PaddingValues) {
    val who by Account.who.collectAsState()
    val member = who is Who.Member
    val kept by Keep.likedSongs.collectAsState()
    val feed = if (member) held("likes") { Feed(Track::id, { YouTube.likes(it).run { Page(tracks, next) } }) { YouTube.likes().run { Page(tracks, next) } } } else null
    LaunchedEffect(feed, feed?.loaded) { if (feed?.loaded == true) feed.rest() }
    val songs = feed?.items ?: kept
    SongsPage("Canciones que te gustan", songs, feed, "No liked songs yet", "Open the menu of a song and choose Like.", pad) {
        Head("Canciones que te gustan", "", songs, Pack(Side.Music, "liked", "Canciones que te gustan", "", emptyList()), feed?.after(true) ?: Rest.None, { Spacer(Modifier.fillMaxSize().background(Ink.Dried)) }) { LikedArt(200.dp) }
    }
}

/** A header and its songs. The title moves into the top row once the header is scrolled away. [feed] is null for songs kept on the phone. */
@Composable
private fun SongsPage(title: String, songs: List<Track>, feed: Feed<Track>?, nothing: String, note: String, pad: PaddingValues, head: @Composable () -> Unit) {
    val state = rememberLazyListState()
    val playing by playingId()
    val menu = songMenu()
    if (feed != null) Endless(state, feed)
    Box(Modifier.fillMaxSize().clipToBounds()) {
        LazyColumn(Modifier.fillMaxSize(), state, pad) {
            item("head", "head") { head() }
            if (feed != null) firstPage(feed, nothing, note) else if (songs.isEmpty()) item("empty", "notice") { Notice(nothing, note) }
            itemsIndexed(songs, { i, it -> "$i ${it.id}" }, { _, _ -> "song" }) { i, song -> SongRow(song, menu, current = song.id == playing) { playAll(songs, i) } }
            if (feed != null) morePages(feed)
        }
        FoldedTitle(title) { if (state.firstVisibleItemIndex > 0) Float.MAX_VALUE else state.firstVisibleItemScrollOffset.toFloat() }
    }
}

/** [scrolled] is read while drawing, so scrolling composes nothing. */
@Composable
private fun FoldedTitle(title: String, scrolled: () -> Float) {
    Box(Modifier.fillMaxWidth().height(56.dp)) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = ((scrolled() - 260.dp.toPx()) / 60.dp.toPx()).coerceIn(0f, 1f) }.background(Ink.Back).clearAndSetSemantics {}, Alignment.CenterStart) {
            Text(title, Modifier.padding(start = 56.dp, end = 16.dp), style = Type.Head, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás", Modifier.align(Alignment.CenterStart).padding(start = 4.dp)) { Nav.back() }
    }
}

@Composable
private fun MixHead(card: Card, songs: List<Track>, pack: Pack, more: Rest) {
    val cover = card.cover.ifEmpty { songs.firstOrNull()?.cover.orEmpty() }
    val own = remember(cover) { Card(card.id, cover = cover) }
    Head(card.title, card.by, songs, pack, more, { SoftCopy(own.coverAt(64)) }) { Art(own.coverAt(px(260)), Modifier.size(260.dp), RoundedCornerShape(10.dp)) }
}

/** Decoded tiny and stretched: soft on every phone, almost free, and smoothed further where the system can blur. */
@Composable
private fun SoftCopy(url: String) {
    val context = LocalContext.current
    val tiny = remember(url) { ImageRequest.Builder(context).data(url).size(64).build() }
    AsyncImage(tiny, null, Modifier.fillMaxSize().blur(36.dp), contentScale = ContentScale.Crop)
}

private val fade = Brush.verticalGradient(listOf(Color(0x59000000), Color(0x99000000), Ink.Back))

@Composable
private fun Head(title: String, by: String, songs: List<Track>, pack: Pack, more: Rest, behind: @Composable () -> Unit, art: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().clipToBounds()) {
        Box(Modifier.matchParentSize()) { behind() }
        Spacer(Modifier.matchParentSize().background(fade))
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 40.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            art()
            Text(title, Modifier.padding(top = 18.dp).semantics { heading() }, style = Type.Huge, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (by.isNotEmpty()) Text(by, Modifier.padding(top = 4.dp), style = Type.Body, color = Ink.Dim, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(timed(songs, more != Rest.None), Modifier.padding(top = 4.dp), style = Type.Small)
            PlayButtons(songs, pack, more)
        }
    }
}

@Composable
private fun ArtistHead(card: Card, songs: List<Track>, pack: Pack, more: Rest) {
    Column {
        Box(Modifier.fillMaxWidth().height(340.dp)) {
            Art(card.coverAt(px(390)), Modifier.fillMaxSize(), RoundedCornerShape(0.dp))
            Spacer(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x66000000), 0.4f to Color.Transparent, 1f to Ink.Back)))
            Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(card.title, Modifier.semantics { heading() }, style = Type.Huge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (card.by.isNotEmpty()) Text(card.by, style = Type.Body, color = Ink.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.fillMaxWidth(), Alignment.Center) { PlayButtons(songs, pack, more) }
    }
}

/** Keeps its height while the songs load, so they do not push the page down. */
@Composable
private fun PlayButtons(songs: List<Track>, pack: Pack, more: Rest) {
    Row(Modifier.height(92.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
        if (songs.isEmpty()) return@Row
        val context = LocalContext.current
        SavingList(Side.Music, pack.id, remember(songs) { songs.mapTo(HashSet()) { it.id } }, { if (more == Rest.Coming) tell(context, "Still reading the list") else saveSongList(context, pack, songs) }) { state, press ->
            Round(state.sign, state.says, 52.dp, Color(0x33FFFFFF), if (state.whole) Ink.Bright else Color.White, press)
        }
        Round(Icons.Rounded.PlayArrow, "Reproducir", 68.dp, Ink.Blood) { playAll(songs) }
        Round(Icons.Rounded.Shuffle, "Aleatorio", 52.dp, Color(0x33FFFFFF)) { playAll(songs.shuffled()) }
    }
}

@Composable
private fun Round(icon: ImageVector, says: String, size: Dp, color: Color, ink: Color = Color.White, onPress: () -> Unit) {
    Box(Modifier.size(size).press(sink = 0.93f, onPress = onPress).background(color, CircleShape).semantics { contentDescription = says }, Alignment.Center) { Icon(icon, null, Modifier.size(size * 0.5f), ink) }
}
