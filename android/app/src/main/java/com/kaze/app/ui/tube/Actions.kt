package com.kaze.app.ui.tube

import com.kaze.app.ui.saved.words
import com.kaze.app.ui.saved.sign
import com.kaze.app.ui.saved.Saving
import com.kaze.app.ui.press
import com.kaze.app.ui.shell.FollowPlate
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.ui.draw.alpha
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Keep
import com.kaze.app.data.YouTube
import com.kaze.app.engine.Video
import com.kaze.app.ui.Ink
import com.kaze.app.ui.Type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/** Likes and subscriptions finish even when the page that asked is gone. */
private val doing = MainScope()

private fun tell(context: Context, text: String) = Toast.makeText(context.applicationContext, text, Toast.LENGTH_SHORT).show()

/** Shows [now] at once, asks YouTube, and goes back to [before] if that fails. */
private fun attempt(context: Context, now: () -> Unit, before: () -> Unit, after: () -> Unit = {}, ask: suspend () -> Unit) {
    now()
    doing.launch {
        try { ask() } catch (e: CancellationException) { throw e } catch (e: Exception) { before(); tell(context, words(e)) } finally { after() }
    }
}

/** Channels whose subscribe request is on its way. */
private val asking = mutableStateListOf<String>()

/** Subscribe or Subscribed. Left out while a member's subscriptions are not known. */
@Composable
fun FollowButton(channel: Video, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val follows by Keep.follows.collectAsState()
    val guide = if (isMember()) rememberGuide() else null
    if (guide != null && !guide.done) return
    val on = if (guide != null) guide.items.any { it.key == channel.key } else follows.any { it.id == channel.id }
    val press = {
        if (guide == null) Keep.follow(channel, !on)
        else {
            asking += channel.id
            attempt(context, { if (on) guide.drop(channel) else guide.put(channel) }, { if (on) guide.put(channel) else guide.drop(channel) }, { asking -= channel.id }) {
                YouTube.follow(channel.id, !on)
                Feeds.forget("subscriptions")
            }
        }
    }
    val busy = channel.id in asking
    Box(modifier.press(sink = 0.98f) { if (!busy) press() }) { FollowPlate(on, channel.id, 4f, 46.dp, Modifier.fillMaxWidth()) }
}

/** Gives [content] a way to open the three-dot menu of a video. One sheet serves the whole page. */
@Composable
fun WithMenu(content: @Composable (onMenu: (Video) -> Unit) -> Unit) {
    var picked by remember { mutableStateOf<Video?>(null) }
    val onMenu = remember { { v: Video -> picked = v } }
    content(onMenu)
    picked?.let { VideoMenu(it) { picked = null } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoMenu(v: Video, onClose: () -> Unit) {
    val context = LocalContext.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun then(act: () -> Unit) { act(); scope.launch { sheet.hide() }.invokeOnCompletion { onClose() } }
    val liked by Keep.likedVideos.collectAsState()
    val mine = if (isMember()) rememberList("LL") else null
    // A Short may stand in the liked list as a plain video, so use the item that is there.
    val there = (mine?.items ?: liked).firstOrNull { it.id == v.id }
    val on = there != null
    val item = there ?: v
    ModalBottomSheet(onClose, sheetState = sheet, containerColor = Ink.Raised) {
        Column(Modifier.padding(bottom = 12.dp)) {
            MenuLine(if (on) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, if (on) "Unlike" else "Me gusta") {
                then {
                    if (mine == null) Keep.likeVideo(v, !on)
                    else attempt(context, { if (on) mine.drop(item) else mine.put(item) }, { if (on) mine.put(item) else mine.drop(item) }) { YouTube.rate(v.id, !on) }
                }
            }
            if (v.byId.isNotEmpty()) MenuLine(Icons.Outlined.AccountCircle, "Go to channel") { onClose(); openChannel(v) }
            if (!v.live) Saving(v) { saved, press -> MenuLine(saved.sign(), saved.words(), onPress = press) }
            MenuLine(Icons.Outlined.Share, "Compartir") { then { share(context, v) } }
        }
    }
}

private fun share(context: Context, v: Video) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "https://youtu.be/${v.id}")
    context.startActivity(Intent.createChooser(send, null))
}

/** An icon and words over the full width, in menus and on the You page. */
@Composable
fun MenuLine(icon: ImageVector, text: String, note: String = "", onPress: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onPress).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(24.dp), Ink.Text)
        Column(Modifier.weight(1f)) {
            Text(text, style = Type.Body, maxLines = 2)
            if (note.isNotEmpty()) Text(note, style = Type.Small, maxLines = 1)
        }
    }
}

/** Pull down to load [feed] again. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Refreshing(feed: Feed, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pull = rememberPullToRefreshState()
    PullToRefreshBox(
        feed.refreshing,
        { scope.launch { feed.refresh(); if (feed.trouble.isNotEmpty() && feed.items.isNotEmpty()) tell(context, feed.trouble) } },
        modifier, pull,
        indicator = { PullToRefreshDefaults.Indicator(pull, feed.refreshing, Modifier.align(Alignment.TopCenter), containerColor = Ink.Raised, color = Ink.Bright) },
        content = content,
    )
}
