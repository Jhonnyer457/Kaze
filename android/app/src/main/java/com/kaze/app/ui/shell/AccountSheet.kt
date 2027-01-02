package com.kaze.app.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Account
import com.kaze.app.data.Side
import com.kaze.app.data.Who
import com.kaze.app.engine.Profile
import com.kaze.app.ui.*
import kotlinx.coroutines.launch

@Composable
internal fun AccountButton(modifier: Modifier) {
    val me = me()
    val who by Account.who.collectAsState()
    var open by remember { mutableStateOf(false) }
    // Right after signing in the account has no name yet; ask for it once.
    LaunchedEffect(who) { if (who == Who.Member(Profile())) Account.refresh() }
    BarItem("Tú", false, modifier.clickable(null, null, onClickLabel = "Open your account", role = Role.Button) { open = true }) { ink ->
        if (me != null) Face(me.photo, me.name, BAR_SIGN) else Icon(Icons.Outlined.AccountCircle, null, Modifier.size(BAR_SIGN), ink)
    }
    if (open) AccountSheet(who) { open = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountSheet(who: Who, onGone: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun leave(then: () -> Unit) { scope.launch { sheet.hide() }.invokeOnCompletion { onGone(); then() } }
    ModalBottomSheet(onGone, sheetState = sheet, containerColor = Ink.Raised, contentColor = Ink.Text) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            if (who is Who.Member) {
                Member(who.profile)
                Yours { leave { Nav.go(Spot.TubeYou) } }
                Line(Icons.Outlined.Settings, "Ajustes") { leave { Nav.go(Spot.SettingsPage) } }
                SignOut { leave { Account.signOut() } }
            } else {
                Guest()
                Line(Icons.AutoMirrored.Outlined.Login, "Iniciar sesión con Google") { leave { Nav.go(Spot.SignIn) } }
                Yours { leave { Nav.go(Spot.TubeYou) } }
                Line(Icons.Outlined.Settings, "Ajustes") { leave { Nav.go(Spot.SettingsPage) } }
            }
        }
    }
}

@Composable
private fun Member(p: Profile) = Row(Modifier.fillMaxWidth().padding(20.dp, 4.dp, 20.dp, 16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    if (p.name.isNotEmpty() || p.photo.isNotEmpty()) Face(p.photo, p.name, 56.dp)
    Column(Modifier.weight(1f)) {
        Text(p.name.ifEmpty { "Signed in" }, style = Type.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (p.handle.isNotEmpty()) Text(p.handle, style = Type.Body, color = Ink.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Guest() = Row(Modifier.fillMaxWidth().padding(24.dp, 4.dp, 20.dp, 20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    SideMark(Nav.side, 32.dp, drips = true)
    Column(Modifier.weight(1f)) {
        Text("You are not signed in", style = Type.Head)
        Text("Sign in to see your subscriptions, playlists and liked songs.", style = Type.Body, color = Ink.Dim)
    }
}

/** History, playlists and liked videos. The music side has its Library for this. */
@Composable
private fun Yours(onPress: () -> Unit) { if (Nav.side == Side.Tube) Line(Icons.Outlined.VideoLibrary, "History and playlists", onPress) }

@Composable
private fun SignOut(onSure: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    if (!asking) return Line(Icons.AutoMirrored.Outlined.Logout, "Cerrar sesión") { asking = true }
    Column(Modifier.fillMaxWidth().padding(24.dp, 12.dp)) {
        Text("Sign out of your Google account?", style = Type.Head)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextButton({ asking = false }, Modifier.heightIn(min = 48.dp)) { Text("Cancelar", style = Type.Label) }
            Button(onSure, Modifier.heightIn(min = 48.dp)) { Text("Cerrar sesión", style = Type.Label) }
        }
    }
}

@Composable
private fun Line(icon: ImageVector, label: String, onPress: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onPress).heightIn(min = 52.dp).padding(horizontal = 24.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically,
) {
    Icon(icon, null, Modifier.size(24.dp), Ink.Text)
    Text(label, style = Type.Body, maxLines = 2, overflow = TextOverflow.Ellipsis)
}
