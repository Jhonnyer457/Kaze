package com.kaze.app.ui.tube

import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaze.app.engine.Video
import com.kaze.app.engine.VideoKind
import com.kaze.app.engine.isAddress
import com.kaze.app.play.Play
import com.kaze.app.ui.*
import com.kaze.app.ui.shorts.ShortsHeld
import coil3.compose.AsyncImage

fun open(v: Video) {
    when (v.kind) {
        VideoKind.Channel -> Nav.go(Spot.Channel(v.id, v.title))
        VideoKind.List -> Nav.go(Spot.VideoList(v.id, v.title))
        VideoKind.Short if Nav.SHORTS -> { ShortsHeld.begin(v); Nav.go(Spot.Shorts) }
        else -> { Play.video(v); Nav.playerOpen = true }
    }
}

fun openChannel(v: Video) = Nav.go(Spot.Channel(v.byId, v.by))

fun factsOf(vararg parts: String): String = parts.filter { it.isNotEmpty() }.joinToString(" • ")

internal enum class Cut { Wide, Small, Tall }

/** Pictures to try in turn: the sharp ones are missing for some videos. */
private fun pictures(v: Video, cut: Cut): List<String> {
    val id = v.art.ifEmpty { if (v.plays) v.id else "" }
    if (id.isEmpty() || id.isAddress) return listOf(id).filter { it.isNotEmpty() }
    val names = when (cut) {
        Cut.Wide -> listOf("hq720", "hqdefault")
        Cut.Small -> listOf("hqdefault")
        Cut.Tall -> listOf("oardefault", "hq720", "hqdefault")
    }
    return names.map { "https://i.ytimg.com/vi/$id/$it.jpg" }
}

@Composable
internal fun Still(v: Video, cut: Cut, modifier: Modifier, shape: Shape) {
    val urls = remember(v.id, v.art, cut) { pictures(v, cut) }
    var at by remember(urls) { mutableIntStateOf(0) }
    Box(modifier.clip(shape).background(Ink.Raised), Alignment.Center) {
        if (urls.isEmpty()) Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, null, Modifier.size(32.dp), Ink.Faint)
        else AsyncImage(urls[at], null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, onError = { if (at < urls.lastIndex) at++ })
        when {
            v.live -> Badge("LIVE", Ink.Blood, Modifier.align(Alignment.BottomEnd))
            v.length.isNotEmpty() -> Badge(v.length, Color(0xCC000000), Modifier.align(Alignment.BottomEnd))
            v.kind == VideoKind.List && urls.isNotEmpty() -> Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, null, Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color(0xCC000000), RoundedCornerShape(4.dp)).padding(3.dp).size(18.dp), Color.White)
        }
    }
}

@Composable
private fun Badge(text: String, back: Color, modifier: Modifier) {
    Text(text, modifier.padding(6.dp).background(back, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 2.dp), style = Type.Tiny, color = Color.White, maxLines = 1)
}

/** The picture at the head of a playlist page. */
@Composable
fun CoverStill(v: Video, modifier: Modifier) = Still(v.copy(length = "", live = false), Cut.Wide, modifier, RoundedCornerShape(12.dp))

@Composable
fun MenuDots(v: Video, onMenu: (Video) -> Unit) = Tap(Icons.Rounded.MoreVert, "More for ${v.title}", size = 20.dp, tint = Ink.Dim) { onMenu(v) }

/** The card of the home feed: from edge to edge, or with [round] corners where several stand side by side. */
@Composable
fun BigCard(v: Video, onMenu: (Video) -> Unit, modifier: Modifier = Modifier.fillMaxWidth(), round: Boolean = false) {
    Column(modifier.press { open(v) }.padding(bottom = 12.dp)) {
        Still(v, Cut.Wide, Modifier.fillMaxWidth().padding(horizontal = if (round) 0.dp else 10.dp).aspectRatio(16f / 9f), RoundedCornerShape(16.dp))
        Row(Modifier.padding(start = 6.dp, top = 6.dp)) {
            if (v.by.isNotEmpty()) {
                val touch = if (v.byId.isEmpty()) Modifier else Modifier.clip(CircleShape).clickable(onClickLabel = "Go to ${v.by}", role = Role.Button) { openChannel(v) }.semantics { contentDescription = v.by }
                Box(touch.size(48.dp), Alignment.Center) { Face(v.face, v.by, 36.dp) }
            }
            Column(Modifier.weight(1f).padding(start = 6.dp, top = 5.dp), Arrangement.spacedBy(3.dp)) {
                Text(v.title, style = Type.Head.copy(fontWeight = FontWeight.Medium), maxLines = 2, overflow = TextOverflow.Ellipsis)
                val facts = factsOf(v.by, v.facts)
                if (facts.isNotEmpty()) Text(facts, style = Type.Small, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (v.plays) MenuDots(v, onMenu) else Spacer(Modifier.width(16.dp))
        }
    }
}

/** Picture left, words right: playlists, history and channel pages. */
@Composable
fun SmallRow(v: Video, onMenu: (Video) -> Unit, showBy: Boolean = true, onOpen: () -> Unit = { open(v) }) {
    Row(Modifier.fillMaxWidth().press(onPress = onOpen).padding(start = 16.dp, top = 6.dp, bottom = 6.dp)) {
        Still(v, Cut.Small, Modifier.width(160.dp).aspectRatio(16f / 9f), RoundedCornerShape(10.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp, top = 2.dp), Arrangement.spacedBy(3.dp)) {
            Text(v.title, style = Type.Label, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (showBy && v.by.isNotEmpty()) Text(v.by, style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (v.facts.isNotEmpty()) Text(v.facts, style = Type.Small, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (v.plays) MenuDots(v, onMenu) else Spacer(Modifier.width(16.dp))
    }
}

/** A small card for a sideways row. */
@Composable
fun SmallCard(v: Video, onMenu: (Video) -> Unit) {
    Column(Modifier.width(156.dp).press { open(v) }) {
        Still(v, Cut.Small, Modifier.fillMaxWidth().aspectRatio(16f / 9f), RoundedCornerShape(10.dp))
        Row {
            Column(Modifier.weight(1f).padding(top = 7.dp), Arrangement.spacedBy(2.dp)) {
                Text(v.title, style = Type.Label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (v.by.isNotEmpty()) Text(v.by, style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (v.plays) MenuDots(v, onMenu)
        }
    }
}

@Composable
fun ChannelRow(v: Video) {
    Row(Modifier.fillMaxWidth().press { open(v) }.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Box(Modifier.width(112.dp), Alignment.Center) { Face(v.face, v.title, 84.dp) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Text(v.title, style = Type.Head, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (v.facts.isNotEmpty()) Text(v.facts, style = Type.Small, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A tall card for a Short. */
@Composable
fun ShortCard(v: Video, onMenu: (Video) -> Unit, modifier: Modifier) {
    Box(modifier.aspectRatio(9f / 16f).press { open(v) }) {
        Still(v, Cut.Tall, Modifier.fillMaxSize(), RoundedCornerShape(12.dp))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)).background(Shade).padding(start = 10.dp, end = 10.dp, top = 28.dp, bottom = 10.dp), Arrangement.spacedBy(2.dp)) {
            Text(v.title, style = Type.Label, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (v.facts.isNotEmpty()) Text(v.facts, style = Type.Tiny, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.align(Alignment.TopEnd)) { Tap(Icons.Rounded.MoreVert, "More for ${v.title}", size = 20.dp, tint = Color.White) { onMenu(v) } }
    }
}

private val Shade = Brush.verticalGradient(listOf(Color.Transparent, Color(0xD9000000)))

@Composable
private fun ShortsShelf(shorts: List<Video>, onMenu: (Video) -> Unit) {
    Column(Modifier.padding(top = 4.dp, bottom = 20.dp)) {
        Text("Shorts", Modifier.padding(horizontal = 16.dp, vertical = 10.dp).semantics { heading() }, style = Type.Title)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shorts, { it.id }, { "short" }) { ShortCard(it, onMenu, Modifier.width(158.dp)) }
        }
    }
}

/** Shorts side by side, for a page of nothing else. */
fun LazyListScope.shortsGrid(lines: List<List<Video>>, across: Int, onMenu: (Video) -> Unit) = items(lines, { it.first().key }, { "shorts" }) { line ->
    Side(line, across, 12.dp, 8.dp, Modifier.padding(vertical = 4.dp)) { v, each -> ShortCard(v, onMenu, each) }
}

/** One line of a list with several things [across]; places left over at the end stay empty. */
@Composable
private fun Side(line: List<Video>, across: Int, edge: Dp, gap: Dp, modifier: Modifier = Modifier, look: @Composable (Video, Modifier) -> Unit) {
    Row(modifier.fillMaxWidth().padding(horizontal = edge), Arrangement.spacedBy(gap)) {
        for (v in line) key(v.key) { look(v, Modifier.weight(1f)) }
        repeat(across - line.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** Small rows, several [across] where there is room. */
fun LazyListScope.smallRows(lines: List<List<Video>>, across: Int, onMenu: (Video) -> Unit, showBy: Boolean = true) = items(lines, { it.first().key }, { it.first().kind }) { line ->
    if (across == 1) SmallRow(line.first(), onMenu, showBy) else Side(line, across, 0.dp, 0.dp) { v, each -> Box(each) { SmallRow(v, onMenu, showBy) } }
}

/** A feed in lines of [across] cards. Channels and lists have a line to themselves. An empty line, after about four cards, is where the [shorts] go. */
internal fun feedLines(rows: List<Video>, shorts: Boolean, across: Int): List<List<Video>> {
    val lines = ArrayList<List<Video>>()
    var open = ArrayList<Video>()
    for (v in rows) {
        if (v.kind == VideoKind.Channel || v.kind == VideoKind.List) { lines += listOf(v); continue }
        open += v
        if (open.size == across) { lines += open; open = ArrayList() }
    }
    if (open.isNotEmpty()) lines += open
    if (shorts) lines.add(maxOf(4 / across, 1).coerceAtMost(lines.size), emptyList())
    return lines
}

/** A feed as cards, with its Shorts gathered in one shelf. */
internal fun LazyListScope.feedCards(lines: List<List<Video>>, across: Int, shorts: List<Video>, onMenu: (Video) -> Unit) = items(lines, { it.firstOrNull()?.key ?: "shorts" }, { it.firstOrNull()?.kind ?: "shelf" }) { line ->
    val first = line.firstOrNull()
    when {
        first == null -> ShortsShelf(shorts, onMenu)
        first.kind == VideoKind.Channel -> ChannelRow(first)
        first.kind == VideoKind.List -> SmallRow(first, onMenu)
        across == 1 -> BigCard(first, onMenu)
        else -> Side(line, across, 14.dp, 14.dp) { v, each -> BigCard(v, onMenu, each, round = true) }
    }
}

/** What stands below a feed: waiting, a problem, or that there is nothing. */
fun LazyListScope.feedEnd(feed: Feed, empty: String, note: String = "", onStart: () -> Unit, onMore: () -> Unit) {
    when {
        feed.trouble.isNotEmpty() && (feed.items.isEmpty() || !feed.done) -> item("trouble", "notice") { Notice("This did not load", feed.trouble, "Try again", onAction = onStart) }
        !feed.done -> item(if (feed.items.isEmpty()) "first wait" else "waiting", "waiting") { Waiting() }
        feed.items.isEmpty() -> item("empty", "notice") { Notice(empty, note) }
        feed.moreTrouble.isNotEmpty() -> item("more trouble", "notice") { Notice("The rest did not load", feed.moreTrouble, "Try again", onAction = onMore) }
        feed.canMore -> item("waiting", "waiting") { Waiting() }
    }
}

/** A back arrow and a title, for pages below the top bar. */
@Composable
fun BackRow(title: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") { Nav.back() }
        Text(title, Modifier.weight(1f).padding(end = 12.dp), style = Type.Head, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
