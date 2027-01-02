package com.kaze.app.ui.tube

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaze.app.data.YouTube
import com.kaze.app.ui.*
import com.kaze.app.ui.shell.*
import org.json.JSONArray

/** Recent searches, newest first, kept on this phone. */
private class Searches(context: Context) {
    private val prefs = context.getSharedPreferences("searches", Context.MODE_PRIVATE)
    var all by mutableStateOf(read()); private set

    private fun read(): List<String> = runCatching { JSONArray(prefs.getString("tube", "[]")).let { a -> List(a.length()) { a.getString(it) } } }.getOrDefault(emptyList())
    private fun keep(these: List<String>) { all = these; prefs.edit().putString("tube", JSONArray(these).toString()).apply() }
    fun add(text: String) = keep((listOf(text) + all.filter { !it.equals(text, true) }).take(12))
    fun remove(text: String) = keep(all - text)
}

/** The words to start the search page with, when it is opened from its results. */
private var draft = ""

/** Opens the search page with [query] in the field. */
internal fun searchTubeAgain(query: String) { draft = query; Nav.go(Spot.Search) }

@Composable
fun TubeSearch() {
    val context = LocalContext.current
    val recent = remember { Searches(context) }
    var field by remember { mutableStateOf(TextFieldValue(draft, TextRange(draft.length)).also { draft = "" }) }
    fun submit(text: String) {
        val query = text.trim()
        if (query.isEmpty()) return
        recent.add(query)
        Filters.forget(query)
        val found = Spot.TubeFound(query)
        // The same words again: go back to those results instead of stacking them twice.
        if (Nav.stack.dropLast(1).lastOrNull() == found) Nav.back() else Nav.instead(found)
    }
    val typed = field.text.trim()
    val ideas = rememberSuggestions(typed)
    val shown = remember(recent.all, typed) { recentFor(typed, recent.all) }
    Column(Modifier.fillMaxSize().background(Ink.Back).windowInsetsPadding(WindowInsets.safeDrawing)) {
        SearchField(field, { field = it }) { submit(field.text) }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(shown, { it }) { text ->
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { submit(text) }.heightIn(min = 52.dp).padding(start = 16.dp, end = 4.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    Icon(Icons.Rounded.History, null, Modifier.size(22.dp), Ink.Dim)
                    Text(text, Modifier.weight(1f), style = Type.Body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Tap(Icons.Rounded.Close, "Remove $text from recent searches", size = 18.dp, tint = Ink.Faint) { recent.remove(text) }
                }
            }
            suggestions(typed, ideas, shown, ::submit) { field = TextFieldValue(it, TextRange(it.length)) }
        }
    }
}

private val Pill = RoundedCornerShape(24.dp)

@Composable
private fun SearchField(field: TextFieldValue, onChange: (TextFieldValue) -> Unit, onSubmit: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") { Nav.back() }
        Row(Modifier.weight(1f).clip(Pill).background(Ink.Chip).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                field, onChange, Modifier.weight(1f).padding(start = 16.dp, top = 12.dp, bottom = 12.dp).focusRequester(focus).semantics { contentDescription = "Buscar en YouTube" },
                textStyle = Type.Head.copy(fontWeight = Type.Body.fontWeight), singleLine = true, cursorBrush = SolidColor(Ink.Bright),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                decorationBox = { inner -> Box { if (field.text.isEmpty()) Text("Buscar en YouTube", style = Type.Head.copy(fontWeight = Type.Body.fontWeight), color = Ink.Faint, maxLines = 1); inner() } },
            )
            if (field.text.isEmpty()) Spacer(Modifier.width(16.dp))
            else Tap(Icons.Rounded.Close, "Borrar", size = 20.dp, tint = Ink.Dim) { onChange(TextFieldValue()) }
        }
    }
}

@Composable
fun TubeFound(query: String, pad: PaddingValues) {
    val filters = Filters.of(query)
    val params = filters.params
    key(params) {
        val feed = rememberFeed("found $params $query") { give -> give(YouTube.videos(query, params), null) }
        FeedPage(feed, pad, "Nothing found", if (params.isEmpty()) "Try other words." else "Try other words or fewer filters.", grid = Pick.Shorts in filters.picks)
    }
}
