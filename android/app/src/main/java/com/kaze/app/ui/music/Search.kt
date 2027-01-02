package com.kaze.app.ui.music

import android.content.Context
import androidx.activity.compose.LocalActivity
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaze.app.ui.*
import com.kaze.app.ui.shell.*
import org.json.JSONArray

/** The last searches on the music side, newest first. */
private object Searches {
    private const val MOST = 12
    /** What stands in the field. Kept here to outlive a turn of the phone, and set by a page of results before it opens the search. */
    var draft = ""

    private fun prefs(context: Context) = context.getSharedPreferences("searches", Context.MODE_PRIVATE)
    fun read(context: Context): List<String> = runCatching { JSONArray(prefs(context).getString("music", "[]")).let { a -> List(a.length()) { a.getString(it) } } }.getOrDefault(emptyList())
    fun add(context: Context, text: String) = write(context, (listOf(text) + read(context).filter { !it.equals(text, true) }).take(MOST))
    fun remove(context: Context, text: String) = write(context, read(context) - text)
    private fun write(context: Context, all: List<String>): List<String> { prefs(context).edit().putString("music", JSONArray(all).toString()).apply(); return all }
}

/** Opens the search page with [query] in the field. */
internal fun searchAgain(query: String) { Searches.draft = query; Nav.go(Spot.Search) }

@Composable
fun MusicSearch() {
    val context = LocalContext.current
    val keys = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    val activity = LocalActivity.current
    var text by remember { mutableStateOf(TextFieldValue(Searches.draft, TextRange(Searches.draft.length))) }
    var recent by remember { mutableStateOf(Searches.read(context)) }
    fun type(to: TextFieldValue) { text = to; Searches.draft = to.text }
    LaunchedEffect(Unit) { focus.requestFocus(); keys?.show() }
    DisposableEffect(Unit) { onDispose { if (activity?.isChangingConfigurations != true) Searches.draft = "" } }
    fun search(raw: String) {
        val query = raw.trim()
        if (query.isEmpty()) return
        Searches.add(context, query); keys?.hide()
        val found = Spot.MusicFound(query)
        // The same words again: go back to those results instead of stacking them twice.
        if (Nav.stack.dropLast(1).lastOrNull() == found) Nav.back() else Nav.instead(found)
    }

    val typed = text.text.trim()
    val ideas = rememberSuggestions(typed)
    val shown = remember(recent, typed) { recentFor(typed, recent) }
    Column(Modifier.fillMaxSize().background(Ink.Back).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") { keys?.hide(); Nav.back() }
            Field(text, ::type, Modifier.weight(1f).focusRequester(focus)) { search(text.text) }
            if (text.text.isEmpty()) Spacer(Modifier.width(12.dp)) else Tap(Icons.Rounded.Close, "Borrar") { type(TextFieldValue()); focus.requestFocus(); keys?.show() }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(shown, { it }, { "recent" }) { Recent(it, { search(it) }) { recent = Searches.remove(context, it) } }
            suggestions(typed, ideas, shown, ::search) { type(TextFieldValue(it, TextRange(it.length))) }
        }
    }
}

@Composable
private fun Field(text: TextFieldValue, onText: (TextFieldValue) -> Unit, modifier: Modifier, onSearch: () -> Unit) {
    BasicTextField(
        text, onText, modifier.semantics { contentDescription = "Buscar canciones, álbumes, artistas" }, textStyle = Type.Head, singleLine = true, cursorBrush = SolidColor(Ink.Bright),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { onSearch() }),
    ) { field ->
        Box(Modifier.heightIn(min = 48.dp).background(Ink.Chip, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp), Alignment.CenterStart) {
            if (text.text.isEmpty()) Text("Buscar canciones, álbumes, artistas", style = Type.Body, color = Ink.Faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            field()
        }
    }
}

@Composable
private fun Recent(text: String, onPress: () -> Unit, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onPress).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.History, null, Modifier.size(22.dp), Ink.Dim)
        Text(text, Modifier.weight(1f).padding(horizontal = 16.dp), style = Type.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Tap(Icons.Rounded.Close, "Remove $text", size = 20.dp, tint = Ink.Dim, onPress = onRemove)
    }
}
