package com.kaze.app.ui.watch

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaze.app.engine.Remark
import com.kaze.app.engine.Watch
import com.kaze.app.play.Play
import com.kaze.app.ui.*
import com.kaze.app.ui.shell.*
import kotlinx.coroutines.launch

/** How far the blood of the head may hang down. */
private val MELT = 32.dp

/** A page that covers what lies below the picture, so the video stays in sight. */
@Composable
internal fun Panel(title: String, onClose: () -> Unit, content: @Composable (room: PaddingValues) -> Unit) {
    BackHandler(onBack = onClose)
    val drawer = LocalDrawer.current
    val head = if (drawer) 68.dp else 56.dp
    val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(Color(0xF5100906)).border(1.dp, Color(0x57FF915A), RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).pointerInput(Unit) {}) {
        content(PaddingValues(top = head + MELT, bottom = foot))
        // The text scrolls away under this blood.
        Column(Modifier.fillMaxWidth().height(head).background(Brush.verticalGradient(listOf(Color(0xFF3A1B0D), Color(0xFF100906)))).then(if (drawer) Modifier else Modifier.pullToClose(onClose))) {
            if (drawer) Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 9.dp).size(36.dp, 4.dp).background(Color.White.copy(alpha = 0.6f), CircleShape))
            Row(Modifier.fillMaxWidth().weight(1f).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = Type.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Tap(Icons.Rounded.Close, "Cerrar", onPress = onClose)
            }
        }
    }
}

@Composable
internal fun AboutPanel(watch: Watch, title: String, onClose: () -> Unit) = Panel("Descripción", onClose) { room ->
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(room).padding(16.dp), Arrangement.spacedBy(14.dp)) {
        Text(title, style = Type.Title)
        val facts = listOfNotNull(watch.likes.takeIf { hasNumber(it) }?.let { "$it likes" }, watch.views.ifEmpty { null }, watch.`when`.ifEmpty { null })
        if (facts.isNotEmpty()) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0x0DFFFFFF)).padding(12.dp)) {
            facts.forEach { Text(it, Modifier.weight(1f), style = Type.Label, textAlign = TextAlign.Center) }
        }
        if (watch.video.about.isNotBlank()) Text(linked(watch.video.about), Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0x0AFFFFFF)).padding(14.dp), style = Type.Body) else Text("Sin descripción", style = Type.Body, color = Ink.Dim)
    }
}

internal fun hasNumber(text: String) = text.any { it.isDigit() }

@Composable
internal fun TalkPanel(talk: TalkHeld, onClose: () -> Unit) = Panel("Comentarios", onClose) { room ->
    val opened = remember(talk) { mutableStateMapOf<String, Boolean>() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = room) {
        if (talk.orders.size > 1) item("orders", "orders") {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp)) {
                talk.orders.forEach { o -> Chip(o.name, o.on) { if (!o.on) talk.order(o) } }
            }
        }
        talk.remarks.forEach { r ->
            val open = opened[r.id] == true
            item("remark ${r.id}", "remark") { RemarkRow(r, open) { opened[r.id] = !open } }
            if (open) {
                val under = talk.repliesTo(r)
                itemsIndexed(under.remarks, { _, x -> "reply ${r.id} ${x.id}" }, { _, _ -> "remark" }) { _, x -> RemarkRow(x, false, Modifier.padding(start = 44.dp), small = true) }
                if (under.next.isNotEmpty()) item("more ${r.id}", "more") { MoreRemarks(under, asButton = under.remarks.isNotEmpty()) }
            }
        }
        if (talk.next.isNotEmpty()) item(if (talk.remarks.isEmpty()) "first" else "more", "more") { MoreRemarks(talk) }
        else if (talk.remarks.isEmpty()) item("none", "none") { Notice("Aún no hay comentarios") }
    }
}

/** Loads the next page when it comes into sight, or, [asButton], when pressed. */
@Composable
private fun MoreRemarks(talk: TalkHeld, asButton: Boolean = false) {
    val scope = rememberCoroutineScope()
    var busy by remember(talk.next) { mutableStateOf(false) }
    if (!asButton) LaunchedEffect(talk, talk.next) { talk.more() }
    when {
        talk.trouble.isNotEmpty() -> Notice(talk.trouble, action = "Try again") { scope.launch { talk.more() } }
        asButton && !busy -> Text("Ver más respuestas", Modifier.fillMaxWidth().clickable(role = Role.Button) { busy = true; scope.launch { try { talk.more() } finally { busy = false } } }.padding(start = 60.dp, top = 15.dp, bottom = 15.dp), style = Type.Label, color = Ink.Bright)
        else -> Waiting()
    }
}

@Composable
private fun RemarkRow(r: Remark, open: Boolean, modifier: Modifier = Modifier, small: Boolean = false, onReplies: () -> Unit = {}) {
    var whole by remember(r.id) { mutableStateOf(false) }
    var long by remember(r.id) { mutableStateOf(false) }
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp), Arrangement.spacedBy(12.dp)) {
        Face(r.face, r.by.removePrefix("@"), if (small) 24.dp else 32.dp)
        Column(Modifier.weight(1f)) {
            if (r.pinned.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PushPin, null, Modifier.size(13.dp), Ink.Faint)
                Text(r.pinned, Modifier.padding(start = 4.dp), style = Type.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(listOf(r.by, r.`when`).filter { it.isNotEmpty() }.joinToString(" • "), style = Type.Small, color = if (r.maker) Ink.Bright else Ink.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(linked(r.text), Modifier.padding(top = 3.dp), style = Type.Body, maxLines = if (whole) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis, onTextLayout = { if (it.hasVisualOverflow) long = true })
            if (long) Words(if (whole) "Ver menos" else "Read more", Ink.Dim) { whole = !whole }
            Row(Modifier.heightIn(min = 30.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                if (hasNumber(r.likes)) {
                    Icon(Icons.Outlined.ThumbUp, "Likes", Modifier.size(14.dp), Ink.Dim)
                    Text(r.likes, style = Type.Small)
                }
                if (r.loved) Icon(Icons.Rounded.Favorite, "Liked by the channel", Modifier.padding(start = 8.dp).size(14.dp), Ink.Blood)
            }
            if (r.thread.isNotEmpty()) Words(if (open) "Ocultar respuestas" else repliesName(r.replies), Ink.Bright, onReplies)
        }
    }
}

private fun repliesName(count: String) = when { !hasNumber(count) -> "Ver respuestas"; count == "1" -> "1 reply"; count.any { it.isLetter() && it.isLowerCase() } -> count; else -> "$count replies" }

@Composable
private fun Words(text: String, color: Color, onPress: () -> Unit) {
    Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onPress).padding(end = 16.dp), Alignment.CenterStart) { Text(text, style = Type.Label, color = color) }
}

private val address = Regex("https?://\\S+")
private val moment = Regex("(?<![\\d:.])(?:\\d{1,2}:)?\\d{1,2}:\\d{2}(?![\\d:])")

/** Text with web addresses that open and times that seek. */
@Composable
internal fun linked(text: String): AnnotatedString {
    val context = LocalContext.current
    return remember(text) { link(text, context) }
}

private fun link(text: String, context: Context): AnnotatedString = buildAnnotatedString {
    append(text)
    val look = TextLinkStyles(SpanStyle(color = Ink.Bright))
    val taken = address.findAll(text).map { it.range }.toList()
    for (at in taken) {
        val shown = text.substring(at).trimEnd('.', ',', ')', ']', ';', ':', '!', '?', '"', '\'')
        // YouTube shortens long addresses in this text, and a shortened one leads nowhere.
        if (text.substring(at).let { it.endsWith("...") || it.endsWith("…") }) continue
        addLink(LinkAnnotation.Clickable("web", look) { openWeb(context, shown) }, at.first, at.first + shown.length)
    }
    for (m in moment.findAll(text)) {
        if (taken.any { m.range.first in it }) continue
        val ms = m.value.split(':').fold(0L) { sum, part -> sum * 60 + part.toLong() } * 1000
        addLink(LinkAnnotation.Clickable("time", look) { if (ms <= Play.now.value.durationMs) Play.seek(ms) }, m.range.first, m.range.last + 1)
    }
}

private fun openWeb(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)) }.onFailure { tell(context, "Nothing on this phone opens that link") }
}

internal fun tell(context: Context, words: String) = Toast.makeText(context, words, Toast.LENGTH_SHORT).show()
