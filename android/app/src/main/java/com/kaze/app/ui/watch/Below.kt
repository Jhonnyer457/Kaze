package com.kaze.app.ui.watch

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.BoxWithConstraints
import com.kaze.app.ui.shell.shimmer
import com.kaze.app.ui.shell.miniLeaves
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyListScope
import com.kaze.app.play.Step
import com.kaze.app.data.Side
import com.kaze.app.ui.saved.rememberSaved
import com.kaze.app.engine.OFFLINE
import com.kaze.app.ui.saved.words
import com.kaze.app.ui.saved.sign
import com.kaze.app.ui.saved.Saving
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaze.app.data.*
import com.kaze.app.engine.*
import com.kaze.app.play.Now
import com.kaze.app.play.Play
import com.kaze.app.play.Playing
import com.kaze.app.ui.*
import com.kaze.app.ui.shell.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What the page opens from its list. */
internal class BelowActs(val about: () -> Unit, val talk: () -> Unit, val speed: () -> Unit)

/** Everything under the picture. [scope] outlives the rows that ask it to load. */
@Composable
internal fun Below(item: Playing, now: Now, held: WatchHeld, list: LazyListState, scope: CoroutineScope, acts: BelowActs, modifier: Modifier = Modifier, withAhead: Boolean = true) {
    val watch = held.watch
    BoxWithConstraints(modifier.fillMaxSize()) {
        // En pantallas bajas el bloque se desplaza con la lista para no taparla.
        val pinned = maxHeight > 420.dp
        val meta: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().graphicsLayer().background(Ink.Back).padding(bottom = 6.dp)) {
                TitleBlock(item, watch!!, acts.about)
                if (watch.video.by.isNotEmpty()) ChannelRow(watch)
                Actions(item, watch, now, acts.speed)
                held.talk?.let { TalkCard(it, acts.talk) }
            }
        }
        Column(Modifier.fillMaxSize()) {
            if (watch != null && pinned) meta()
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, WindowInsets.navigationBars.asPaddingValues()) {
        if (watch == null) {
            item("title", "title") { TitleBlock(item, watch, acts.about) }
            item("load", "load") { if (OFFLINE in held.trouble && rememberSaved(Side.Tube, item.id)?.step == Step.Done) Notice("Playing from your downloads", "Comments and suggestions come back with the internet.", "Try again") { scope.launch { held.load() } }
                else if (held.trouble.isNotEmpty()) Notice(held.trouble, action = "Try again") { scope.launch { held.load() } } else Waiting() }
            return@LazyColumn
        }
        if (!pinned) item("meta", "meta") { meta() }
        if (withAhead) aheadItems(held, scope) { NextCard(it) }
            }
        }
    }
}

/** What comes next, in a column of its own. */
@Composable
internal fun Ahead(held: WatchHeld, list: LazyListState, scope: CoroutineScope) {
    LazyColumn(Modifier.fillMaxSize(), list, WindowInsets.navigationBars.asPaddingValues()) { if (held.watch != null) aheadItems(held, scope) { NextRow(it) } }
}

private fun LazyListScope.aheadItems(held: WatchHeld, scope: CoroutineScope, look: @Composable (Video) -> Unit) {
    item("next head", "next head") { NextHead() }
    items(held.ahead, { "ahead ${it.id}" }, { "ahead" }) { look(it) }
    if (held.next.isNotEmpty()) item("next more", "load") {
        LaunchedEffect(held.next) { held.more() }
        if (held.aheadTrouble.isNotEmpty()) Notice(held.aheadTrouble, action = "Try again") { scope.launch { held.more() } } else Waiting()
    } else if (held.ahead.isEmpty()) item("next none", "load") { Notice("YouTube suggested nothing here") }
}

@Composable
private fun TitleBlock(item: Playing, watch: Watch?, onAbout: () -> Unit) {
    val open = if (watch == null) Modifier else Modifier.clickable(onClickLabel = "Show the description", role = Role.Button, onClick = onAbout)
    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp).clip(RoundedCornerShape(14.dp)).background(Color(0x9E22130D)).border(1.dp, Color(0x3DFF915A), RoundedCornerShape(14.dp)).miniLeaves().then(open).padding(12.dp), Arrangement.spacedBy(5.dp)) {
        Text(watch?.video?.title.orEmpty().ifEmpty { item.title }, style = Type.Title.copy(fontSize = Type.Head.fontSize * 1.12f, lineHeight = Type.Head.lineHeight * 1.12f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (watch != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(listOf(watch.views, watch.`when`).filter { it.isNotEmpty() }.joinToString(" • "), Modifier.weight(1f, false), style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("  ...más", style = Type.Small, color = Ink.Text)
        }
    }
}

@Composable
private fun ChannelRow(watch: Watch) {
    val v = watch.video
    val open = if (v.byId.isEmpty()) Modifier else Modifier.clickable(onClickLabel = "Open the channel", role = Role.Button) { Nav.go(Spot.Channel(v.byId, v.by)) }
    Row(Modifier.fillMaxWidth().padding(end = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Row(Modifier.weight(1f).then(open).heightIn(min = 52.dp).padding(start = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Face(v.face, v.by, 36.dp)
            Text(v.by, Modifier.weight(1f, false), style = Type.Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (watch.fans.isNotEmpty()) Text(watch.fans.substringBefore(" subscriber"), style = Type.Small, maxLines = 1)
        }
        if (v.byId.isNotEmpty()) FollowButton(watch)
    }
}

@Composable
internal fun FollowButton(watch: Watch) {
    val who by Account.who.collectAsState()
    val guest = who is Who.Guest
    val kept by Keep.follows.collectAsState()
    val v = watch.video
    LaunchedEffect(guest) { if (!guest) Follows.load() }
    // Signed in, YouTube has to say first whether this channel is followed.
    val on = if (guest) kept.any { it.id == v.byId } else (Follows.ids ?: return).contains(v.byId)
    val context = LocalContext.current.applicationContext
    val press = {
        if (guest) Keep.follow(Video(v.byId, VideoKind.Channel, title = v.by, face = v.face, facts = watch.fans), !on)
        else {
            Follows.mark(v.byId, !on)
            afterwards.launch { attempt({ Follows.mark(v.byId, on); tell(context, it) }) { YouTube.follow(v.byId, !on) } }
            Unit
        }
    }
    Box(Modifier.heightIn(min = 48.dp).press(sink = 0.95f, onPress = press), Alignment.Center) { Box(if (on) Modifier else Modifier.clip(RoundedCornerShape(50)).shimmer()) { FollowPlate(on, v.byId, 2f, 36.dp) } }
}

@Composable
private fun LikeButton(item: Playing, watch: Watch) = Liking(item, watch) { on, press ->
    Bubble(watch.likes.takeIf { hasNumber(it) } ?: if (on) "Liked" else "Me gusta", if (on) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, on, says = if (on) "Liked" else "Not liked", onPress = press)
}

@Composable
private fun Actions(item: Playing, watch: Watch, now: Now, onSpeed: () -> Unit) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp), Arrangement.spacedBy(8.dp)) {
        LikeButton(item, watch)
        if (!now.live) Saving(item.video.copy(title = watch.video.title.ifEmpty { item.title }, by = watch.video.by.ifEmpty { item.by }, byId = watch.video.byId.ifEmpty { item.byId })) { saved, press -> Bubble(saved.words(), saved.sign(), saved != null, onPress = press) }
        Bubble("Compartir", Icons.Rounded.Share) { share(context, item) }
        Bubble("Solo audio", Icons.Rounded.Headphones, now.pictureOff, if (now.pictureOff) Ink.Blood else Ink.Chip) { Play.picture(now.pictureOff) }
        Bubble(if (now.speed == 1f) "Velocidad" else "${now.speed.toString().removeSuffix(".0")}x", Icons.Rounded.Speed, onPress = onSpeed)
    }
}

/** What can be done with the video in full screen, under its line. */
@Composable
internal fun FullActions(item: Playing, watch: Watch?, now: Now, onSpeed: () -> Unit) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (watch != null) Liking(item, watch) { on, press -> Clear(watch.likes.takeIf { hasNumber(it) } ?: "Me gusta", if (on) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, if (on) Ink.Bright else Color.White, press) }
        Clear("Compartir", Icons.Rounded.Share) { share(context, item) }
        Clear(if (now.speed == 1f) "Velocidad" else "${now.speed.toString().removeSuffix(".0")}x", Icons.Rounded.Speed, onPress = onSpeed)
    }
}

@Composable
private fun Clear(label: String, icon: ImageVector, tint: Color = Color.White, onPress: () -> Unit) {
    Row(Modifier.heightIn(min = 48.dp).press(sink = 0.95f, onPress = onPress).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(21.dp), tint)
        Text(label, style = Type.Label, color = Color.White, maxLines = 1)
    }
}

@Composable
internal fun Liking(item: Playing, watch: Watch, look: @Composable (on: Boolean, press: () -> Unit) -> Unit) {
    val liked by Keep.likedVideos.collectAsState()
    val on = liked.any { it.id == item.id }
    val context = LocalContext.current.applicationContext
    val video = item.video.copy(title = watch.video.title.ifEmpty { item.title }, by = watch.video.by.ifEmpty { item.by }, byId = watch.video.byId.ifEmpty { item.byId }, face = watch.video.face, facts = listOf(watch.views, watch.`when`).filter { it.isNotEmpty() }.joinToString(" • "))
    look(on) {
        Keep.likeVideo(video, !on)
        if (Account.signedIn) afterwards.launch { attempt({ Keep.likeVideo(video, on); tell(context, it) }) { YouTube.rate(item.id, !on) } }
    }
}

internal fun share(context: Context, item: Playing) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, item.title).putExtra(Intent.EXTRA_TEXT, "https://youtu.be/${item.id}")
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

/** A pill button, 36dp to look at and 48dp to touch. */
@Composable
private fun Bubble(label: String, icon: ImageVector?, on: Boolean = false, back: Color = Ink.Chip, says: String = "", onPress: () -> Unit) {
    val state = if (says.isEmpty()) Modifier else Modifier.semantics { stateDescription = says }
    Box(Modifier.heightIn(min = 48.dp).then(state).press(sink = 0.95f, onPress = onPress), Alignment.Center) {
        Row(Modifier.heightIn(min = 36.dp).clip(CircleShape).background(back).padding(horizontal = 14.dp, vertical = 6.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
            if (icon != null) Icon(icon, null, Modifier.size(19.dp), if (on && back == Ink.Chip) Ink.Bright else Ink.Text)
            Text(label, style = Type.Label, maxLines = 1)
        }
    }
}

@Composable
private fun TalkCard(talk: TalkHeld, onOpen: () -> Unit) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(talk, talk.next) { if (talk.remarks.isEmpty()) talk.more() }
    val first = talk.remarks.firstOrNull()
    val failed = first == null && talk.trouble.isNotEmpty()
    val press = { if (failed) { scope.launch { talk.more() }; Unit } else onOpen() }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp).clip(RoundedCornerShape(12.dp)).background(Ink.Raised)
            .clickable(onClickLabel = if (failed) "Try again" else "Ver todos los comentarios", role = Role.Button, onClick = press).padding(14.dp),
        Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Text("Comentarios", style = Type.Label)
            Text(talk.count.substringBefore(' ').takeIf { hasNumber(it) }.orEmpty(), Modifier.weight(1f), style = Type.Small)
            if (!failed) Icon(Icons.Rounded.UnfoldMore, null, Modifier.size(18.dp), Ink.Dim)
        }
        when {
            first != null -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Face(first.face, first.by.removePrefix("@"), 24.dp)
                Text(first.text, style = Type.Small, color = Ink.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            failed -> { Text(talk.trouble, style = Type.Small); Text("Try again", style = Type.Label, color = Ink.Bright) }
            talk.next.isEmpty() -> Text("Aún no hay comentarios", style = Type.Small)
            else -> Text("Cargando comentarios", style = Type.Small)
        }
    }
}

@Composable
private fun NextHead() {
    val on by Settings.autoplay.flow.collectAsState()
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("A continuación", Modifier.weight(1f), style = Type.Head)
        Row(Modifier.heightIn(min = 48.dp).toggleable(on, role = Role.Switch) { Settings.autoplay.set(it) }, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Text("Reproducción automática", style = Type.Label, color = Ink.Dim)
            Switch(on, null)
        }
    }
}

@Composable
private fun NextStill(v: Video, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape, edge: androidx.compose.ui.unit.Dp) {
    Box(modifier.aspectRatio(16f / 9f)) {
        Art(v.still, Modifier.fillMaxSize(), shape)
        val badge = if (v.live) "En vivo" else v.length
        if (badge.isNotEmpty()) Text(
            badge, Modifier.align(Alignment.BottomEnd).padding(edge).background(if (v.live) Ink.Blood else Color.Black.copy(alpha = 0.8f), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
            style = Type.Tiny, color = Color.White,
        )
    }
}

/** Picture left, words right, for the narrow column. */
@Composable
private fun NextRow(v: Video) {
    Row(Modifier.fillMaxWidth().press("Reproducir") { Play.video(v) }.padding(horizontal = 14.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp)) {
        NextStill(v, Modifier.weight(0.44f), RoundedCornerShape(10.dp), 5.dp)
        Column(Modifier.weight(0.56f).padding(top = 2.dp), Arrangement.spacedBy(3.dp)) {
            Text(v.title, style = Type.Label, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (v.by.isNotEmpty()) Text(v.by, style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (v.facts.isNotEmpty()) Text(v.facts, style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun NextCard(v: Video) {
    Column(Modifier.fillMaxWidth().press("Reproducir") { Play.video(v) }.padding(bottom = 16.dp)) {
        NextStill(v, Modifier.fillMaxWidth().padding(horizontal = 10.dp), RoundedCornerShape(16.dp), 8.dp)
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 11.dp), Arrangement.spacedBy(12.dp)) {
            if (v.face.isNotEmpty()) Face(v.face, v.by, 36.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                Text(v.title, style = Type.Label.copy(fontSize = Type.Head.fontSize, lineHeight = Type.Head.lineHeight), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOf(v.by, v.facts).filter { it.isNotEmpty() }.joinToString(" • "), style = Type.Small, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
