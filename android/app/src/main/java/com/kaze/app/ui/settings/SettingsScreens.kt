package com.kaze.app.ui.settings

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.kaze.app.BuildConfig
import com.kaze.app.data.Account
import com.kaze.app.data.Keep
import com.kaze.app.data.Setting
import com.kaze.app.data.Settings
import com.kaze.app.data.Who
import com.kaze.app.play.Play
import com.kaze.app.ui.*
import com.kaze.app.update.Stage
import com.kaze.app.update.Updates
import com.kaze.app.update.updateOpen
import coil3.SingletonImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Asking { SignOut, ClearHistory, Quality, Licences }

@Composable
fun SettingsScreen(pad: PaddingValues) {
    var asking by remember { mutableStateOf<Asking?>(null) }
    val context = LocalContext.current
    val canShrink = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") { Nav.back() }
            Text("Ajustes", Modifier.padding(start = 8.dp).semantics { heading() }, style = Type.Title)
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item("account", "section") { Section("Cuenta"); AccountRows { asking = Asking.SignOut } }
            item("playback", "section") {
                Section("Reproducción")
                if (canShrink) {
                    SwitchRow("Picture-in-picture", "Shrink the video into a small window when you leave the app", Settings.pip)
                    PipRefused()
                }
                SwitchRow("Play videos in the background", "Keep the sound going when you leave the app or turn the screen off", Settings.videoInBackground)
                SwitchRow("Reproducción automática", "Go on with another video when one ends", Settings.autoplay)
                val tallest by Settings.tallest.flow.collectAsState()
                PlainRow("Video quality", "Up to ${tallest}p") { asking = Asking.Quality }
            }
            item("look", "section") {
                Section("Apariencia")
                SwitchRow("Efecto de hojas", "Hojas al cambiar entre video y música", Settings.bloodEffects)
                SwitchRow("Sand waves", "Grains around the disc that move with the music", Settings.waves)
                SwitchRow("Open on Music", "Start the app on the music side", Settings.startOnMusic)
            }
            item("privacy", "section") { Section("Privacidad"); HistoryRow { asking = Asking.ClearHistory }; PictureCacheRow() }
            item("about", "section") {
                Section("Acerca de")
                PlainRow("Version", BuildConfig.VERSION_NAME)
                UpdateRow()
                PlainRow("Unofficial app", "Kaze is not made by, affiliated with or endorsed by YouTube or Google")
                PlainRow("Credits", "Based on BloodyTube by harshabuddala and on Bloodym by Gustavo Quadri")
                PlainRow("Licences", "Fonts and libraries used here") { asking = Asking.Licences }
            }
        }
    }
    val close = { asking = null }
    when (asking) {
        Asking.SignOut -> Confirm("Sign out?", "Your subscriptions, playlists and likes stay in your Google account.", "Cerrar sesión", close) { Account.signOut() }
        Asking.ClearHistory -> Confirm("Clear history on this phone?", "This cannot be undone. History in your Google account is not changed.", "Borrar", close) { Keep.clearHistory() }
        Asking.Quality -> QualitySheet(close)
        Asking.Licences -> LicencesSheet(close)
        null -> {}
    }
}

// Account

@Composable
private fun AccountRows(onSignOut: () -> Unit) {
    val who by Account.who.collectAsState()
    when (val w = who) {
        Who.Guest -> PlainRow("Iniciar sesión con Google", "See your subscriptions, playlists and likes") { Nav.go(Spot.SignIn) }
        is Who.Member -> {
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 20.dp, vertical = 10.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                Face(w.profile.photo, w.profile.name, 44.dp)
                Column(Modifier.weight(1f)) {
                    Text(w.profile.name.ifEmpty { "Signed in with Google" }, style = Type.Head, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (w.profile.handle.isNotEmpty()) Text(w.profile.handle, style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            PlainRow("Cerrar sesión", onPress = onSignOut)
        }
    }
}

// Playback

/** Shown only when the system does not allow the small window for this app. */
@Composable
private fun PipRefused() {
    val context = LocalContext.current
    var refused by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        refused = !pipAllowed(context)
        onPauseOrDispose {}
    }
    if (!refused) return
    Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
        Text("Your phone does not allow picture-in-picture for Kaze.", style = Type.Body, color = Ink.Bright)
        TextButton({ openPipSettings(context) }, Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(0.dp)) { Text("Open phone settings", style = Type.Label) }
    }
}

@Suppress("DEPRECATION")
private fun pipAllowed(context: Context): Boolean {
    val ops = context.getSystemService(AppOpsManager::class.java)
    val op = AppOpsManager.OPSTR_PICTURE_IN_PICTURE
    val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(op, Process.myUid(), context.packageName) else ops.checkOpNoThrow(op, Process.myUid(), context.packageName)
    return mode == AppOpsManager.MODE_ALLOWED || mode == AppOpsManager.MODE_DEFAULT
}

private fun openPipSettings(context: Context) {
    val app = Uri.parse("package:" + context.packageName)
    runCatching { context.startActivity(Intent("android.settings.PICTURE_IN_PICTURE_SETTINGS", app)) }
        .recoverCatching { context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QualitySheet(onClose: () -> Unit) {
    val tallest by Settings.tallest.flow.collectAsState()
    ModalBottomSheet(onClose, containerColor = Ink.Raised) {
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            item("title", "title") { SheetTitle("Video quality", "The best picture to ask for. Higher uses more data.") }
            items(listOf(2160, 1440, 1080, 720, 480, 360), { it }, { "height" }) { height ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(height == tallest, role = Role.RadioButton) { if (height != tallest) Play.quality(height); onClose() }.padding(horizontal = 20.dp),
                    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
                ) {
                    RadioButton(height == tallest, null)
                    Text("${height}p", style = Type.Head)
                }
            }
        }
    }
}

// Privacy

@Composable
private fun HistoryRow(onClear: () -> Unit) {
    val watched by Keep.watched.collectAsState()
    val heard by Keep.heard.collectAsState()
    val parts = listOfNotNull(count(watched.size, "video"), count(heard.size, "song"))
    if (parts.isEmpty()) PlainRow("History on this phone", "Nothing here") else PlainRow("Clear history on this phone", parts.joinToString(" and "), onPress = onClear)
}

private fun count(n: Int, what: String) = if (n == 0) null else "$n $what" + if (n == 1) "" else "s"

@Composable
private fun PictureCacheRow() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var bytes by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) { bytes = pictureBytes(context) }
    PlainRow("Clear picture cache", bytes?.let { "Using " + Formatter.formatShortFileSize(context, it) }.orEmpty()) {
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { SingletonImageLoader.get(context).run { memoryCache?.clear(); diskCache?.clear() } } }
            bytes = pictureBytes(context)
        }
    }
}

private suspend fun pictureBytes(context: Context): Long? = withContext(Dispatchers.IO) { runCatching { SingletonImageLoader.get(context).diskCache?.size }.getOrNull() }

// About

@Composable
private fun UpdateRow() {
    if (BuildConfig.FEED.isBlank()) return
    val u by Updates.now.collectAsState()
    var looked by remember { mutableStateOf(false) }
    val r = u.release
    if (r != null) PlainRow("Update to ${r.name}", u.trouble.ifEmpty { if (u.stage == Stage.Loading) "Downloading, ${(u.part * 100).toInt()}%" else "See what is new and install it" }) { updateOpen = true }
    else PlainRow("Look for updates", u.trouble.ifEmpty { if (looked && u.stage == Stage.Newest) "You have the newest version" else "New versions are also found on their own" }) { looked = true; Updates.check() }
}

private const val APACHE = "https://www.apache.org/licenses/LICENSE-2.0"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LicencesSheet(onClose: () -> Unit) {
    val context = LocalContext.current
    val web = LocalUriHandler.current
    val texts by produceState(emptyList<Pair<String, String>>()) { value = withContext(Dispatchers.IO) { runCatching { licences(context) }.getOrDefault(emptyList()) } }
    ModalBottomSheet(onClose, containerColor = Ink.Raised) {
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item("libraries", "title") {
                SheetTitle("Licences", "AndroidX (with Jetpack Compose), Media3 and Coil are used under the Apache License 2.0.")
                TextButton({ runCatching { web.openUri(APACHE) } }, Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp)) { Text("Read the Apache License 2.0", style = Type.Label) }
            }
            items(texts, { it.first }, { "licence" }) { (name, text) ->
                Text(name, Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp).semantics { heading() }, style = Type.Head)
                Text(text, Modifier.padding(horizontal = 20.dp), style = Type.Small)
            }
        }
    }
}

private fun licences(context: Context) = context.assets.list("licenses").orEmpty().sorted().map { file ->
    file.removeSuffix(".txt").replace("-OFL", " (SIL Open Font License)") to context.assets.open("licenses/$file").bufferedReader().use { it.readText() }
}

// Pieces

@Composable
private fun Section(name: String) = Text(name, Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 6.dp).semantics { heading() }, style = Type.Label, color = Ink.Bright)

@Composable
private fun RowWords(title: String, note: String, modifier: Modifier = Modifier) {
    Column(modifier, Arrangement.spacedBy(2.dp)) {
        Text(title, style = Type.Head)
        if (note.isNotEmpty()) Text(note, style = Type.Body, color = Ink.Dim)
    }
}

/** A line of the page; it can be pressed only when [onPress] is given. */
@Composable
private fun PlainRow(title: String, note: String = "", onPress: (() -> Unit)? = null) {
    val touch = if (onPress != null) Modifier.clickable(role = Role.Button, onClick = onPress) else Modifier
    Box(Modifier.fillMaxWidth().then(touch).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 10.dp), Alignment.CenterStart) { RowWords(title, note) }
}

@Composable
private fun SwitchRow(title: String, note: String, setting: Setting<Boolean>) {
    val on by setting.flow.collectAsState()
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = setting::set).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 10.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        RowWords(title, note, Modifier.weight(1f))
        Switch(on, null, colors = SwitchDefaults.colors(checkedTrackColor = Ink.Blood, uncheckedTrackColor = Ink.Chip, uncheckedThumbColor = Ink.Dim, uncheckedBorderColor = Ink.Faint))
    }
}

@Composable
private fun SheetTitle(title: String, note: String) = Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp), Arrangement.spacedBy(4.dp)) {
    Text(title, Modifier.semantics { heading() }, style = Type.Title)
    Text(note, style = Type.Body, color = Ink.Dim)
}

@Composable
private fun Confirm(title: String, note: String, action: String, onClose: () -> Unit, onYes: () -> Unit) = AlertDialog(
    onDismissRequest = onClose, containerColor = Ink.Raised,
    title = { Text(title, style = Type.Title) }, text = { Text(note, style = Type.Body, color = Ink.Dim) },
    confirmButton = { TextButton({ onYes(); onClose() }) { Text(action, style = Type.Label, color = Ink.Bright) } },
    dismissButton = { TextButton(onClose) { Text("Cancelar", style = Type.Label) } },
)
