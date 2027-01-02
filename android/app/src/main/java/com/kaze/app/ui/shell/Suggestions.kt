package com.kaze.app.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Suggest
import com.kaze.app.ui.*
import kotlinx.coroutines.delay

/** A short rest between two keys is enough to ask; quicker typing asks once. */
private const val REST = 110L

/** Suggestions for [typed]. The last ones stay until new ones are there, so the list does not blink. */
@Composable
internal fun rememberSuggestions(typed: String): List<String> {
    var all by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(typed) {
        if (typed.isEmpty()) { all = emptyList(); return@LaunchedEffect }
        Suggest.held(typed)?.let { all = it; return@LaunchedEffect }
        delay(REST)
        Suggest.of(typed)?.let { all = it }
    }
    return all
}

/** All recent searches while nothing is typed, else the few that fit. */
internal fun recentFor(typed: String, recent: List<String>) = if (typed.isEmpty()) recent else recent.filter { it.contains(typed, true) }.take(3)

internal fun LazyListScope.suggestions(typed: String, ideas: List<String>, but: List<String>, onSearch: (String) -> Unit, onFill: (String) -> Unit) {
    if (typed.isEmpty()) return
    val fresh = ideas.distinct().filter { idea -> but.none { it.equals(idea, true) } }
    items(fresh, { "idea $it" }, { "idea" }) { Idea(it, typed, { onSearch(it) }) { onFill(it) } }
}

/** A tap searches; the arrow only takes the words into the field to go on typing. */
@Composable
private fun Idea(text: String, typed: String, onPress: () -> Unit, onFill: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onPress).heightIn(min = 52.dp).padding(start = 16.dp, end = 4.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Icon(Icons.Rounded.Search, null, Modifier.size(22.dp), Ink.Dim)
        val shown = remember(text, typed) {
            val same = if (text.startsWith(typed, true)) typed.length else 0
            buildAnnotatedString { append(text.take(same)); withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(text.drop(same)) } }
        }
        Text(shown, Modifier.weight(1f), style = Type.Body, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Tap(Icons.Rounded.NorthWest, "Put $text into the search", size = 18.dp, tint = Ink.Faint, onPress = onFill)
    }
}
