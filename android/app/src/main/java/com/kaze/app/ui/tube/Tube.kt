package com.kaze.app.ui.tube

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Account
import com.kaze.app.data.Keep
import com.kaze.app.data.YouTube
import com.kaze.app.engine.Video
import com.kaze.app.engine.VideoFeed
import com.kaze.app.engine.VideoKind
import com.kaze.app.ui.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private val chips = listOf("Todo", "Música", "Videojuegos", "Noticias", "Deportes", "Technology", "Ciencia", "Comedia", "Cocina", "Travel", "Podcasts", "Películas")
/** What a guest's home is mixed from; a few are drawn each time. */
private val topics = listOf("music", "gaming", "news", "sports", "technology", "science", "comedy", "cooking", "travel")

@Composable
fun TubeHome(pad: PaddingValues) {
    var chip by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        ChipRow(chips, chip) { chip = it }
        key(chip) { HomeFeed(chips[chip], pad) }
    }
}

@Composable
fun ChipRow(names: List<String>, on: Int, onPick: (Int) -> Unit) {
    LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(names, { _, name -> name }) { at, name -> Chip(name, at == on) { onPick(at) } }
    }
}

@Composable
private fun HomeFeed(chip: String, pad: PaddingValues) {
    val feed = rememberFeed("home $chip", fix = { v, _ -> v.takeIf { chip == "Todo" || it.plays } }) { give ->
        when {
            chip != "Todo" -> give(YouTube.videos(chip.lowercase(), YouTube.THIS_WEEK), null)
            Account.signedIn -> {
                val page = YouTube.page("FEwhat_to_watch").second
                // YouTube has no picks for an account that keeps no history.
                if (page.items.isEmpty()) mixed(give) else give(page, null)
            }
            else -> mixed(give)
        }
    }
    FeedPage(feed, pad, "No videos here right now", toTop = true)
}

/** Loads all sources at once and gives them in pairs, so the top of the page is there early. */
private suspend fun mixed(give: Give) = coroutineScope {
    var last: Exception? = null
    var any = false
    suspend fun tried(ask: suspend () -> VideoFeed): VideoFeed? = try { ask() } catch (e: CancellationException) { throw e } catch (e: Exception) { last = e; null }
    val seeds = Keep.watched.value.take(2).map { v -> async { tried { YouTube.watch(v.id).ahead } } }
    val finds = topics.shuffled().take(4).map { t -> async { tried { YouTube.videos(t, YouTube.THIS_WEEK) } } }
    for (pair in weave(listOf(seeds, finds)).chunked(2)) {
        val pages = pair.awaitAll().filterNotNull()
        if (pages.isEmpty()) continue
        any = true
        give(VideoFeed(weave(pages.map { p -> p.items.filter { it.plays } })), null)
        pages.forEach { give(VideoFeed(next = it.next), null) }
    }
    if (!any) last?.let { throw it }
}

/** A refreshable feed of big cards. */
@Composable
fun FeedPage(feed: Feed, pad: PaddingValues, empty: String, note: String = "", toTop: Boolean = false, grid: Boolean = false, above: (@Composable () -> Unit)? = null) {
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val (shorts, rows) = remember(feed.items) { feed.items.partition { it.kind == VideoKind.Short } }
    val across = if (grid) across(190.dp, 2, 6) else across(400.dp).let { if (it == 1 && across(300.dp) > 1) 2 else it }
    val lines = remember(rows, shorts, across, grid) { if (grid) shorts.chunked(across) else feedLines(rows, shorts.isNotEmpty(), across) }
    KeepPlace(state, across, lines, if (above != null) 1 else 0)
    if (toTop) ToTop(state)
    MoreNearEnd(state, feed)
    WithMenu { onMenu ->
        Refreshing(feed, Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), state, pad) {
                if (above != null) item("above", "above") { above() }
                if (grid) shortsGrid(lines, across, onMenu) else feedCards(lines, across, shorts, onMenu)
                feedEnd(feed, empty, note, { scope.launch { feed.again() } }, { scope.launch { feed.more() } })
            }
        }
    }
}

@Composable
fun Subscriptions(pad: PaddingValues) {
    if (isMember()) {
        val guide = rememberGuide()
        val feed = rememberFeed("subscriptions") { give -> give(YouTube.page("FEsubscriptions").second, null) }
        val channels = remember(guide.items) { guide.items.filter { it.kind == VideoKind.Channel } }
        FeedPage(feed, pad, "No new videos", "New videos from your subscriptions show here.", true) { Faces(channels) }
        return
    }
    val follows by Keep.follows.collectAsState()
    if (follows.isEmpty()) {
        Notice("No subscriptions yet", "Open a channel and press Subscribe to keep it on this phone, or sign in to see the channels you follow on YouTube.", "Iniciar sesión", Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(pad)) { Nav.go(Spot.SignIn) }
        return
    }
    val asked = follows.take(8)
    val feed = rememberFeed("subscriptions " + asked.joinToString(" ") { it.id }) { give -> give(VideoFeed(newest(asked)), null) }
    FeedPage(feed, pad, "No videos yet", "The channels you follow have no videos to show.", true) { Faces(follows) }
}

private suspend fun newest(channels: List<Video>): List<Video> = coroutineScope {
    var last: Exception? = null
    val pages = channels.map { c ->
        async {
            try {
                val (head, page) = YouTube.page(c.id, YouTube.VIDEOS_TAB)
                page.items.filter { it.plays }.map { it.copy(by = it.by.ifEmpty { c.title }, byId = it.byId.ifEmpty { c.id }, face = it.face.ifEmpty { head.face.ifEmpty { c.face } }) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { last = e; null }
        }
    }.awaitAll().filterNotNull()
    if (pages.isEmpty()) last?.let { throw it }
    weave(pages)
}

@Composable
private fun Faces(channels: List<Video>) {
    if (channels.isEmpty()) return
    LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)) {
        items(channels, { it.id }) {
            Column(Modifier.width(76.dp).press { open(it) }.padding(horizontal = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                Face(it.face, it.title, 56.dp)
                Text(it.title, style = Type.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
}
