package com.kaze.app.update

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.kaze.app.ui.Ink
import com.kaze.app.ui.Type

/** Opened from the settings. */
var updateOpen by mutableStateOf(false)

/** Shows itself once for each new version, when that is ready to install. */
@Composable
fun UpdateHost(quiet: Boolean) {
    val u by Updates.now.collectAsState()
    val r = u.release
    LaunchedEffect(u.stage, r, quiet) { if (!quiet && r != null && u.stage == Stage.Ready && u.trouble.isEmpty() && Updates.isWanted(r)) updateOpen = true }
    if (updateOpen && r != null) UpdateSheet(u, r) { Updates.later(); updateOpen = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UpdateSheet(u: Update, r: Release, onLater: () -> Unit) {
    ModalBottomSheet(onLater, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Ink.Raised, contentColor = Ink.Text) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 20.dp), Arrangement.spacedBy(10.dp)) {
            Text("Kaze ${r.name} is here", style = Type.Title)
            Text("Your sign-in, downloads and settings stay as they are.", style = Type.Body, color = Ink.Dim)
            for (note in r.notes) Row(Modifier.padding(top = 2.dp), Arrangement.spacedBy(12.dp)) {
                Box(Modifier.padding(top = 8.dp).size(6.dp).background(Ink.Blood, CircleShape))
                Text(note, style = Type.Body)
            }
            if (u.stage == Stage.Loading) LinearProgressIndicator({ u.part }, Modifier.fillMaxWidth().padding(top = 8.dp), Ink.Blood, Ink.Line)
            if (u.trouble.isNotEmpty()) Text(u.trouble, style = Type.Label, color = Ink.Bright)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                TextButton(onLater, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Later", style = Type.Label) }
                val busy = u.stage == Stage.Installing || u.stage == Stage.Loading
                Button({ Updates.update() }, Modifier.weight(1f).heightIn(min = 48.dp), enabled = !busy, colors = ButtonDefaults.buttonColors(Ink.Blood, Color.White)) {
                    Text(if (u.stage == Stage.Installing) "Installing" else if (u.stage == Stage.Loading) "Descargando" else "Update", style = Type.Label)
                }
            }
        }
    }
}
