package com.kaze.app.ui.shell

import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.kaze.app.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaze.app.data.Account
import com.kaze.app.data.Side
import com.kaze.app.data.Who
import com.kaze.app.engine.Profile
import com.kaze.app.ui.*
import com.kaze.app.ui.music.searchAgain
import com.kaze.app.ui.tube.FilterButton
import com.kaze.app.ui.tube.searchTubeAgain

/** How tall the top bar is, below the status bar. */
val BAR_TOP = 56.dp

/** How far a page starts below the top of the screen. */
val LocalTop = compositionLocalOf { 0.dp }

/** The mark and the name on the left; search and the switcher on the right. */
@Composable
fun TopBar(modifier: Modifier = Modifier) {
    val edges = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    Row(modifier.windowInsetsPadding(edges).height(BAR_TOP).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        val here = Nav.here
        when (here) {
            is Spot.TubeFound -> Asked(here.query, Modifier.weight(1f), { searchTubeAgain(here.query) }) { FilterButton(here.query) }
            is Spot.MusicFound -> Asked(here.query, Modifier.weight(1f), { searchAgain(here.query) })
            else -> {
                Box(Modifier.weight(1f)) { Name(Modifier) }
                Tap(Icons.Filled.Search, "Buscar", Modifier.padding(end = 4.dp)) { Nav.go(Spot.Search) }
            }
        }
        SideSwitch()
    }
}

/** Above results only the mark stays of the name, and the words searched for take its place. */
@Composable
private fun Asked(query: String, modifier: Modifier, onChange: () -> Unit, end: (@Composable () -> Unit)? = null) {
    Row(modifier.padding(end = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Box(Modifier.heightIn(min = 48.dp).press("Go to home") { Nav.open(Nav.tabs.first()) }, Alignment.Center) { Image(painterResource(R.drawable.kaze_mark), null, Modifier.size(26.dp)) }
        Row(Modifier.weight(1f).height(40.dp).clip(CircleShape).background(Ink.Chip).clickable(onClickLabel = "Change the search", role = Role.Button, onClick = onChange).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Search, null, Modifier.size(19.dp), Ink.Dim)
            Text(query, Modifier.weight(1f).padding(start = 8.dp, end = if (end == null) 14.dp else 0.dp), style = Type.Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            end?.invoke()
        }
    }
}

@Composable
private fun Name(modifier: Modifier) {
    val home = if (Nav.side == Side.Tube) Spot.TubeHome else Spot.MusicHome
    Row(modifier.height(48.dp).press("Go to home") { Nav.open(home) }, Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
        Image(painterResource(R.drawable.kaze_mark), null, Modifier.size(26.dp).spinOnCross())
        // The name gives way first when the screen is narrow or the text is large.
        BasicText("Kaze", style = TextStyle(fontFamily = Type.Gothic, color = Ink.Text), maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(10.sp, 24.sp, 0.5.sp))
    }
}

/** The member, once there is a name or a picture to show. */
@Composable
internal fun me(): Profile? {
    val who by Account.who.collectAsState()
    return (who as? Who.Member)?.profile?.takeIf { it.name.isNotEmpty() || it.photo.isNotEmpty() }
}
