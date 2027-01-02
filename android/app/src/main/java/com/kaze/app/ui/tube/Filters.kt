package com.kaze.app.ui.tube

import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kaze.app.ui.*
import com.kaze.app.ui.shell.Drawer
import com.kaze.app.ui.watch.Panel
import java.io.ByteArrayOutputStream

/** One choice of YouTube's own filters: [field] and [value] are its numbers for it. */
internal enum class Pick(val label: String, val field: Int, val value: Int) {
    Videos("Videos", 2, 1), Shorts("Shorts", 2, 9), Channels("Channels", 2, 2), Playlists("Playlists", 2, 3),
    Brief("Under 3 minutes", 3, 4), Middling("3 - 20 minutes", 3, 5), Long("Over 20 minutes", 3, 2),
    Today("Today", 1, 2), Week("This week", 1, 3), Month("This month", 1, 4), Year("This year", 1, 5),
    Live("Live", 8, 1), Sharp("4K", 14, 1), High("HD", 4, 1), Words("Subtitles/CC", 5, 1), Free("Creative Commons", 6, 1),
    Round("360°", 15, 1), Half("VR180", 26, 1), Deep("3D", 7, 1), Bright("HDR", 25, 1),
}

private val kinds = listOf(Pick.Videos, Pick.Shorts, Pick.Channels, Pick.Playlists)
private val lengths = listOf(Pick.Brief, Pick.Middling, Pick.Long)
private val dates = listOf(Pick.Today, Pick.Week, Pick.Month, Pick.Year)
private val features = listOf(Pick.Live, Pick.Sharp, Pick.High, Pick.Words, Pick.Free, Pick.Round, Pick.Half, Pick.Deep, Pick.Bright)
private val bare = setOf(Pick.Channels, Pick.Playlists)

@Immutable
internal data class Filters(val picks: Set<Pick> = emptySet(), val popular: Boolean = false) {
    /** The filters the way YouTube takes them with a search: a small protobuf message in base64. */
    val params: String by lazy {
        val inner = ByteArrayOutputStream()
        picks.sortedBy { it.field }.forEach { inner.number(it.field shl 3); inner.number(it.value) }
        val out = ByteArrayOutputStream()
        if (popular) { out.number(1 shl 3); out.number(3) }
        if (inner.size() > 0) { out.number((2 shl 3) or 2); out.number(inner.size()); inner.writeTo(out) }
        Base64.encodeToString(out.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP).replace("=", "%3D")
    }

    /** Features go together; of every other group only one can be on. */
    fun press(pick: Pick) = copy(picks = if (pick in picks) picks - pick else picks.filter { it.field != pick.field }.toSet() + pick)

    /** YouTube has no answer for some pairs, such as channels from today. */
    fun allows(pick: Pick): Boolean {
        if (pick in picks) return true
        val rest = picks.filter { it.field != pick.field }
        return when {
            pick in bare -> rest.isEmpty()
            pick == Pick.Shorts -> rest.none { it in lengths }
            else -> rest.none { it in bare || (it == Pick.Shorts && pick in lengths) }
        }
    }

    companion object {
        private val held = mutableStateMapOf<String, Filters>()
        fun of(query: String) = held[query] ?: Filters()
        fun keep(query: String, filters: Filters) { if (filters == Filters()) held.remove(query) else held[query] = filters }
        fun forget(query: String) { held.remove(query) }
    }
}

private fun ByteArrayOutputStream.number(n: Int) {
    var left = n
    while (left > 127) { write((left and 127) or 128); left = left ushr 7 }
    write(left)
}

/** Opens the filters of a search. A red dot says that some are on. */
@Composable
internal fun FilterButton(query: String) {
    val on = Filters.of(query) != Filters()
    Box {
        Tap(Icons.Rounded.Tune, if (on) "Filters, some are on" else "Filters", size = 20.dp) { Drawer.open { FilterPanel(query) } }
        if (on) Box(Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 10.dp).size(8.dp).background(Ink.Bright, CircleShape))
    }
}

@Composable
private fun FilterPanel(query: String) {
    var now by remember { mutableStateOf(Filters.of(query)) }
    Panel("Search filters", Drawer::close) { room ->
        Column(Modifier.fillMaxSize().padding(bottom = room.calculateBottomPadding())) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = room.calculateTopPadding(), bottom = 12.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(18.dp)) {
                Group("Sort by") {
                    Choice("Relevance", !now.popular) { now = now.copy(popular = false) }
                    Choice("Popularity", now.popular) { now = now.copy(popular = true) }
                }
                for ((name, all) in listOf("Type" to kinds, "Duration" to lengths, "Upload date" to dates, "Features" to features)) Group(name) {
                    for (pick in all) Choice(pick.label, pick in now.picks, now.allows(pick)) { now = now.press(pick) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp)) {
                Wide("Reset", false, Modifier.weight(1f)) { now = Filters() }
                Wide("Apply", true, Modifier.weight(1f)) { Filters.keep(query, now); Drawer.close() }
            }
        }
    }
}

@Composable
private fun Group(name: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        Text(name, Modifier.semantics { heading() }, style = Type.Head)
        FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun Choice(label: String, on: Boolean, can: Boolean = true, onPress: () -> Unit) {
    Box(Modifier.alpha(if (can) 1f else 0.35f).height(38.dp).clip(RoundedCornerShape(10.dp)).background(if (on) Ink.Text else Ink.Chip).selectable(on, can, Role.Checkbox, onClick = onPress).padding(horizontal = 14.dp), Alignment.Center) {
        Text(label, style = Type.Label, color = if (on) Ink.Back else Ink.Text, maxLines = 1)
    }
}

@Composable
private fun Wide(label: String, strong: Boolean, modifier: Modifier, onPress: () -> Unit) {
    Box(modifier.press(onPress = onPress).height(48.dp).clip(RoundedCornerShape(14.dp)).background(if (strong) Ink.Blood else Ink.Chip), Alignment.Center) { Text(label, style = Type.Label) }
}
