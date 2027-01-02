package com.kaze.app.ui.tube

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Keep
import com.kaze.app.data.YouTube
import com.kaze.app.engine.Head
import com.kaze.app.engine.Tab
import com.kaze.app.engine.Video
import com.kaze.app.engine.VideoKind
import com.kaze.app.play.Play
import com.kaze.app.ui.*
import kotlinx.coroutines.launch

@Composable
fun ChannelPage(id: String, name: String, pad: PaddingValues) {
    var params by rememberSaveable(id) { mutableStateOf(YouTube.VIDEOS_TAB) }
    // A channel's own page does not repeat its name on every video, but the player needs it.
    // Held apart from [params]: the kept list may load later, when another tab is open.
    val asked = params
    val feed = rememberFeed("channel $id $asked", fix = { v, head -> if (v.kind == VideoKind.Channel) v else v.copy(by = v.by.ifEmpty { head?.name.orEmpty().ifEmpty { name } }, byId = v.byId.ifEmpty { id }, face = v.face.ifEmpty { head?.face.orEmpty() }) }) { give ->
        val (head, page) = YouTube.page(id, asked)
        give(page, head)
    }
    // Stays while another tab loads.
    var head by remember(id) { mutableStateOf(feed.head) }
    LaunchedEffect(feed.head) { feed.head?.let { head = it } }
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val onlyShorts = feed.items.isNotEmpty() && feed.items.all { it.kind == VideoKind.Short }
    val across = if (onlyShorts) across(170.dp, 3, 6) else across(340.dp, most = 3)
    val lines = remember(feed.items, across) { feed.items.chunked(across) }
    KeepPlace(state, across, lines, (feed.head ?: head).let { if (it == null) 0 else if (it.tabs.isEmpty()) 1 else 2 })
    MoreNearEnd(state, feed)
    WithMenu { onMenu ->
        Column(Modifier.fillMaxSize()) {
            BackRow(head?.name.orEmpty().ifEmpty { name })
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state, pad) {
                // Together with the first videos: added later, it would stay out of sight above them.
                (feed.head ?: head)?.let { top ->
                    item("head") { ChannelHead(id, top, name) }
                    if (top.tabs.isNotEmpty()) stickyHeader("tabs") { Tabs(top.tabs, params) { params = it } }
                }
                if (onlyShorts) shortsGrid(lines, across, onMenu) else smallRows(lines, across, onMenu, showBy = false)
                feedEnd(feed, "Nothing here yet", "", { scope.launch { feed.again() } }, { scope.launch { feed.more() } })
            }
        }
    }
}

@Composable
private fun ChannelHead(id: String, head: Head, name: String) {
    val called = head.name.ifEmpty { name }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
        if (head.banner.isNotEmpty()) Art(head.banner, Modifier.fillMaxWidth().aspectRatio(6.2f), RoundedCornerShape(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Face(head.face, called, 76.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Text(called, style = Type.Huge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (head.facts.isNotEmpty()) Text(head.facts, style = Type.Small, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        if (head.about.isNotBlank()) About(head.about)
        FollowButton(Video(id, VideoKind.Channel, called, face = head.face), Modifier.padding(bottom = 16.dp).widthIn(max = 460.dp).fillMaxWidth())
    }
}

@Composable
private fun About(text: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    Text(
        text.trim(), Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "Ver menos" else "Ver todo", role = Role.Button) { open = !open }.animateContentSize().padding(vertical = 4.dp),
        style = Type.Body, color = Ink.Dim, maxLines = if (open) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun Tabs(tabs: List<Tab>, on: String, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Ink.Back)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            for (tab in tabs) {
                // The first load asks with our own params for Videos, so its tab goes by name.
                val params = if (tab.name == "Videos") YouTube.VIDEOS_TAB else tab.params
                Column(Modifier.weight(1f).selectable(params == on, role = Role.Tab) { onPick(params) }.heightIn(min = 48.dp), Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
                    Text(tab.name, Modifier.padding(top = 15.dp, bottom = 12.dp), style = Type.Label, color = if (params == on) Ink.Text else Ink.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    Box(Modifier.width(44.dp).height(3.dp).background(if (params == on) Ink.Blood else Ink.Back, RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)))
                }
            }
        }
        HorizontalDivider(color = Ink.Line)
    }
}

@Composable
fun VideoListPage(id: String, name: String, pad: PaddingValues) {
    val guest = !isMember()
    when {
        guest && id == "FEhistory" -> { val all by Keep.watched.collectAsState(); KeptList(name, all, "Videos you watch show here", pad) }
        guest && id == "LL" -> { val all by Keep.likedVideos.collectAsState(); KeptList(name, all, "Videos you like show here", pad, "LL") }
        else -> LoadedList(id, rememberList(id), name, pad)
    }
}

/** A list that lives on this phone. */
@Composable
private fun KeptList(name: String, all: List<Video>, empty: String, pad: PaddingValues, id: String = "") = WithMenu { onMenu ->
    val across = across(340.dp, most = 3)
    val state = rememberLazyListState()
    val lines = remember(all, across) { all.chunked(across) }
    KeepPlace(state, across, lines, 1)
    Column(Modifier.fillMaxSize()) {
        BackRow(name)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state, pad) {
            if (all.isEmpty()) item("empty") { Notice(empty) }
            else {
                item("head") { ListHead(id, name, all, false, false) }
                smallRows(lines, across, onMenu)
            }
        }
    }
}

@Composable
private fun LoadedList(id: String, feed: Feed, name: String, pad: PaddingValues) {
    val title = name.ifEmpty { feed.head?.name.orEmpty() }
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val across = across(340.dp, most = 3)
    val lines = remember(feed.items, across) { feed.items.chunked(across) }
    KeepPlace(state, across, lines, 1)
    MoreNearEnd(state, feed)
    // All of it, for the whole time and the download. A mix and the history never end.
    val ends = id != "FEhistory" && !id.startsWith("RD")
    LaunchedEffect(feed, feed.done) { if (ends && feed.done) feed.rest() }
    WithMenu { onMenu ->
        Column(Modifier.fillMaxSize()) {
            BackRow(title)
            Refreshing(feed, Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(Modifier.fillMaxSize(), state, pad) {
                    if (feed.items.isNotEmpty()) item("head") { ListHead(if (id == "FEhistory") "" else id, title, feed.items, feed.canMore, ends && feed.canMore && feed.moreTrouble.isEmpty() && feed.items.size < 2000) }
                    smallRows(lines, across, onMenu)
                    feedEnd(feed, "No videos here", "", { scope.launch { feed.again() } }, { scope.launch { feed.more() } })
                }
            }
        }
    }
}

@Composable
private fun ListHead(id: String, title: String, all: List<Video>, more: Boolean, wait: Boolean) {
    val videos = remember(all) { all.filter { it.plays } }
    val cover: @Composable (Modifier) -> Unit = { at -> videos.firstOrNull()?.let { CoverStill(it, at.aspectRatio(16f / 9f)) } }
    val words: @Composable () -> Unit = { ListWords(id, title, videos, more, wait) }
    if (across(300.dp) == 1) Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), Arrangement.spacedBy(12.dp)) { cover(Modifier.fillMaxWidth()); words() }
    else Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
        cover(Modifier.weight(1f))
        Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) { words() }
    }
}

/** The name of a list, how long it lasts, and what can be done with all of it. */
@Composable
private fun ListWords(id: String, title: String, videos: List<Video>, more: Boolean, wait: Boolean) {
    fun play(these: List<Video>) { Play.videos(these, 0); Nav.playerOpen = true }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = Type.Huge, maxLines = 3, overflow = TextOverflow.Ellipsis)
            val time = lasts(remember(videos) { videos.sumOf { it.lastsMs } })
            Text(listOf(videosIn(videos.size, more), if (more && time.isNotEmpty()) "$time so far" else time).filter { it.isNotEmpty() }.joinToString(" • "), style = Type.Small)
        }
        if (videos.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ play(videos) }, Modifier.weight(1f), colors = ButtonDefaults.buttonColors(Ink.Text, Ink.Back)) { ListAction(Icons.Rounded.PlayArrow, "Reproducir todo") }
            Button({ play(videos.shuffled()) }, Modifier.weight(1f), colors = ButtonDefaults.buttonColors(Ink.Chip, Ink.Text)) { ListAction(Icons.Rounded.Shuffle, "Aleatorio") }
        }
        if (videos.isNotEmpty() && id.isNotEmpty()) com.kaze.app.ui.saved.SaveListButton(id, title, videos, wait)
}

@Composable
private fun ListAction(icon: ImageVector, text: String) {
    Icon(icon, null, Modifier.size(20.dp))
    Spacer(Modifier.width(8.dp))
    Text(text, style = Type.Label, color = LocalContentColor.current, maxLines = 1)
}
