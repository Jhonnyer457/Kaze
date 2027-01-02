package com.kaze.app.ui.now

import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaze.app.data.YouTube
import com.kaze.app.engine.Lyrics
import com.kaze.app.engine.Trouble
import com.kaze.app.play.Now
import com.kaze.app.play.Play
import com.kaze.app.play.Playing
import com.kaze.app.ui.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private val kept = LruCache<String, Lyrics>(24)

private sealed interface Words {
    data object Loading : Words
    data class Here(val lyrics: Lyrics) : Words
    data class Failed(val why: String) : Words
}

@Composable
internal fun LyricsPart(now: Now, item: Playing) {
    var tries by remember { mutableIntStateOf(0) }
    var words by remember(item.id) { mutableStateOf(kept[item.id]?.let { Words.Here(it) } ?: Words.Loading) }
    LaunchedEffect(item.id, tries) {
        if (words is Words.Here) return@LaunchedEffect
        words = Words.Loading
        words = try { Words.Here(YouTube.lyrics(item.id).also { kept.put(item.id, it) }) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { Words.Failed((e as? Trouble)?.message.orEmpty()) }
    }
    when (val w = words) {
        Words.Loading -> Waiting()
        // The list lets the sheet be dragged from these too.
        is Words.Failed -> LazyColumn(Modifier.fillMaxSize()) { item { Notice("No lyrics to show", w.why, "Try again") { tries++ } } }
        is Words.Here -> when {
            w.lyrics.lines.isNotEmpty() -> key(item.id) { Timed(now, w.lyrics) }
            w.lyrics.text.isNotBlank() -> Plain(w.lyrics)
            else -> LazyColumn(Modifier.fillMaxSize()) { item { Notice("No lyrics for this song") } }
        }
    }
}

private val big = Type.Title.copy(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold)

/** Lines that light up with the song. A press plays from that line. */
@Composable
private fun Timed(now: Now, lyrics: Lyrics) {
    val lines = lyrics.lines
    fun lineAt(ms: Long) = lines.indexOfLast { it.atMs <= ms + 150 }
    val list = rememberLazyListState(lineAt(Play.positionMs).coerceAtLeast(0))
    val at = remember { mutableIntStateOf(lineAt(Play.positionMs)) }
    WhileSeen(now.playing) { while (true) { at.intValue = lineAt(Play.positionMs); delay(if (now.playing) 100 else 500) } }

    // After a scroll by hand it waits before it follows the song again.
    val dragged by list.interactionSource.collectIsDraggedAsState()
    var free by remember { mutableStateOf(false) }
    LaunchedEffect(dragged) { if (dragged) free = true else if (free) { delay(3000); free = false } }
    val above = with(LocalDensity.current) { 72.dp.roundToPx() }
    LaunchedEffect(at.intValue, free) { if (!free && at.intValue >= 0) list.animateScrollToItem(at.intValue, -above) }

    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(top = 20.dp, bottom = 240.dp)) {
        itemsIndexed(lines, { i, _ -> i }, { _, _ -> "line" }) { i, line ->
            val state by remember(i) { derivedStateOf { i.compareTo(at.intValue) } }
            if (line.text.isBlank()) Spacer(Modifier.height(22.dp))
            else {
                val color = animateColorAsState(if (state == 0) Ink.Text else if (state < 0) Ink.Faint else Ink.Dim.copy(alpha = 0.55f), tween(260), label = "line")
                Text(line.text, Modifier.fillMaxWidth().clickable(onClickLabel = "Play from here") { Play.seek(line.atMs); at.intValue = i; free = false }.heightIn(min = 48.dp).padding(horizontal = 22.dp, vertical = 9.dp), style = big, color = color.value)
            }
        }
        if (lyrics.source.isNotBlank()) item("source") { Source(lyrics.source) }
    }
}

@Composable
private fun Plain(lyrics: Lyrics) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 20.dp, bottom = 96.dp)) {
        item("words") { Text(lyrics.text, Modifier.padding(horizontal = 22.dp), style = Type.Head.copy(fontWeight = FontWeight.Medium, lineHeight = 28.sp)) }
        if (lyrics.source.isNotBlank()) item("source") { Source(lyrics.source) }
    }
}

@Composable
private fun Source(name: String) = Text(name, Modifier.padding(horizontal = 22.dp, vertical = 18.dp), style = Type.Small)
