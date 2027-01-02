package com.kaze.app.ui.shell

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaze.app.ui.*
import com.kaze.app.ui.shorts.ShortsOff
import com.kaze.app.ui.shorts.ShortsOn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** How tall the bar is, and how far it floats above the bottom of the screen. */
val BAR_TALL = 56.dp
val BAR_LIFT = 10.dp
internal val BAR_EDGE = 6.dp
internal val BAR_SIGN = 20.dp

private class TabLook(val label: String, val on: ImageVector, val off: ImageVector)

private fun look(tab: Spot) = when (tab) {
    Spot.Subscriptions -> TabLook("Subscriptions", Icons.Filled.Subscriptions, Icons.Outlined.Subscriptions)
    Spot.Shorts -> TabLook("Shorts", ShortsOn, ShortsOff)
    Spot.Downloads -> TabLook("Downloads", Icons.Filled.DownloadForOffline, Icons.Outlined.DownloadForOffline)
    Spot.MusicExplore -> TabLook("Explore", Icons.Filled.Explore, Icons.Outlined.Explore)
    Spot.MusicLibrary -> TabLook("Library", Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic)
    else -> TabLook("Home", Icons.Filled.Home, Icons.Outlined.Home)
}

/** The floating bar: this side's pages, then the profile, all the same size. */
@Composable
fun FloatBar(modifier: Modifier = Modifier) {
    val tabs = Nav.tabs
    BoxWithConstraints(modifier.widthIn(max = 460.dp).fillMaxWidth().height(BAR_TALL)) {
        val edge = BAR_EDGE / maxWidth
        val each = (1f - edge * 2) / (tabs.size + 1)
        Spacer(Modifier.matchParentSize().pane(20.dp, shade = 14.dp))
        key(Nav.side) {
            val at = tabs.indexOf(Nav.tab).coerceAtLeast(0)
            val place = remember { Animatable(at.toFloat()) }
            BarBlood({ edge + (place.value + 0.5f) * each }, each, at, Modifier.matchParentSize())
            Row(Modifier.fillMaxSize().padding(horizontal = BAR_EDGE), verticalAlignment = Alignment.CenterVertically) {
                Tabs(tabs, at, place, Modifier.weight(tabs.size.toFloat()))
                AccountButton(Modifier.weight(1f))
            }
        }
    }
}

/** A tap opens a page; sliding a finger along the tabs carries the highlight with it. */
@Composable
private fun Tabs(tabs: List<Spot>, at: Int, place: Animatable<Float, AnimationVector1D>, modifier: Modifier) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var wide by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(at) { place.animateTo(at.toFloat(), spring(0.78f, 380f)) }
    val slide = rememberDraggableState { by -> scope.launch { place.snapTo((place.value + by / wide).coerceIn(0f, tabs.lastIndex.toFloat())) } }
    Row(
        modifier.fillMaxHeight().padding(vertical = 6.dp).selectableGroup()
            .draggable(slide, Orientation.Horizontal, onDragStopped = {
                val to = place.value.roundToInt()
                if (to == at) place.animateTo(at.toFloat(), spring(0.78f, 380f)) else { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); Nav.open(tabs[to]) }
            })
            .onSizeChanged { wide = it.width.toFloat() / tabs.size },
    ) {
        for ((i, tab) in tabs.withIndex()) key(tab) {
            val look = look(tab)
            BarItem(look.label, i == at, Modifier.weight(1f).selectable(i == at, null, null, role = Role.Tab) { Nav.open(tab) }) { ink -> Icon(if (i == at) look.on else look.off, null, Modifier.size(BAR_SIGN), ink) }
        }
    }
}

/** A sign with its name under it. */
@Composable
internal fun BarItem(label: String, on: Boolean, modifier: Modifier, sign: @Composable (Color) -> Unit) {
    val ink = if (on) Color.White else Ink.Text.copy(alpha = 0.72f)
    Column(modifier.fillMaxHeight(), Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        sign(ink)
        // Five names on a narrow phone: the longest gets smaller rather than cut.
        Text(label, Modifier.padding(horizontal = 5.dp), style = Type.Tiny.copy(lineHeight = 12.sp), color = ink, maxLines = 1, autoSize = TextAutoSize.StepBased(8.sp, 10.sp, 0.25.sp))
    }
}
