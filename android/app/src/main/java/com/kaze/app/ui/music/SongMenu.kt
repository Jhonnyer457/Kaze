package com.kaze.app.ui.music

import com.kaze.app.ui.saved.sign
import com.kaze.app.ui.saved.saveSongs
import com.kaze.app.ui.saved.rememberSaved
import com.kaze.app.play.Step
import com.kaze.app.play.Saves
import com.kaze.app.data.Side
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Account
import com.kaze.app.data.Keep
import com.kaze.app.data.YouTube
import com.kaze.app.engine.Track
import com.kaze.app.play.Play
import com.kaze.app.ui.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Place once in a page; call the result with a song to open its menu. */
@Composable
internal fun songMenu(): (Track) -> Unit {
    val chosen = remember { mutableStateOf<Track?>(null) }
    chosen.value?.let { SongMenu(it) { chosen.value = null } }
    return remember { { chosen.value = it } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SongMenu(track: Track, onClosed: () -> Unit) {
    val context = LocalContext.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val kept by Keep.likedSongs.collectAsState()
    val liked = kept.any { it.id == track.id } || Held.likes?.items.orEmpty().any { it.id == track.id }
    fun pick(act: () -> Unit) { act(); scope.launch { sheet.hide() }.invokeOnCompletion { onClosed() } }

    ModalBottomSheet(onClosed, sheetState = sheet, containerColor = Ink.Raised, contentColor = Ink.Text) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            Row(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Art(track.coverAt(px(56)), Modifier.size(56.dp))
                Column(Modifier.weight(1f)) {
                    Text(track.title, style = Type.Head, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (track.artist.isNotEmpty()) Text(track.artist, style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            HorizontalDivider(color = Ink.Line)
            Choice(Icons.AutoMirrored.Rounded.PlaylistPlay, "Reproducir a continuación") { pick { Play.addNext(track); say(context, "Plays next") } }
            Choice(Icons.AutoMirrored.Rounded.QueueMusic, "Añadir a la cola") { pick { Play.addLast(track); say(context, "Added to queue") } }
            Choice(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (liked) "Unlike" else "Me gusta", if (liked) Ink.Bright else Ink.Text) { pick { like(context.applicationContext, track, !liked) } }
            val saved = rememberSaved(Side.Music, track.id)
            Choice(saved.sign(), when (saved?.step) { null -> "Descargar"; Step.Done -> "Remove download"; Step.Failed -> "Try the download again"; else -> "Cancel the download" }) {
                pick { if (saved == null) saveSongs(context, listOf(track)) else if (saved.step == Step.Failed) Saves.again(saved) else Saves.drop(saved) }
            }
            Choice(Icons.Rounded.Radio, "Start radio") { pick { playOne(track) } }
            Choice(Icons.Rounded.Share, "Compartir") { pick { share(context, track) } }
        }
    }
}

@Composable
private fun Choice(icon: ImageVector, label: String, tint: Color = Ink.Text, onPress: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onPress).padding(horizontal = 22.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(24.dp), tint)
        Text(label, style = Type.Label)
    }
}

/** One song, followed by songs like it. */
internal fun playOne(track: Track) { Play.song(track); Nav.playerOpen = true }
internal fun playAll(tracks: List<Track>, from: Int = 0) { if (tracks.isNotEmpty()) { Play.songs(tracks, from); Nav.playerOpen = true } }

private fun say(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

/** Shows at once, and is taken back if YouTube does not accept it. */
private fun like(app: Context, track: Track, on: Boolean) {
    mark(track, on)
    if (!Account.signedIn) return
    work.launch {
        try { YouTube.rate(track.id, on) } catch (e: CancellationException) { throw e } catch (e: Exception) { mark(track, !on); say(app, words(e)) }
    }
}

private fun mark(track: Track, on: Boolean) {
    Keep.likeSong(track, on)
    Held.likes?.takeIf { it.loaded }?.edit { all -> all.filter { it.id != track.id }.let { if (on) listOf(track) + it else it } }
}

private fun share(context: Context, track: Track) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, track.title).putExtra(Intent.EXTRA_TEXT, "https://music.youtube.com/watch?v=${track.id}")
    context.startActivity(Intent.createChooser(send, null))
}
