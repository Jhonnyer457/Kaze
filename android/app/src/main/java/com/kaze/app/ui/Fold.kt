package com.kaze.app.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowLayoutInfo
import com.kaze.app.engine.Video
import com.kaze.app.ui.tube.key
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Where a phone held half open bends, in pixels of the window. [flat]: from left to right, so it stands like a small laptop; otherwise it opens like a book. */
data class Crease(val flat: Boolean, val from: Int, val to: Int)

/** Null on a phone that does not fold, and on one that is fully open or closed. */
val LocalCrease = compositionLocalOf<Crease?> { null }

@Composable
fun rememberCrease(): Crease? {
    val activity = LocalActivity.current ?: return null
    val told = remember(activity) { WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).map { it.crease() }.distinctUntilChanged() }
    return told.collectAsState(null).value
}

private fun WindowLayoutInfo.crease(): Crease? {
    val fold = displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull { it.state == FoldingFeature.State.HALF_OPENED } ?: return null
    val at = fold.bounds
    return if (fold.orientation == FoldingFeature.Orientation.HORIZONTAL) Crease(true, at.top, at.bottom) else Crease(false, at.left, at.right)
}

@Composable
fun windowSize(): DpSize {
    val size = LocalWindowInfo.current.containerSize
    return with(LocalDensity.current) { DpSize(size.width.toDp(), size.height.toDp()) }
}

/** Room for two things side by side: an open folding phone or a tablet, but not a phone on its side. */
fun isRoomy(wide: Dp, tall: Dp) = wide >= 600.dp && tall >= 480.dp

/** How many things at least [each] wide stand side by side; [narrow] of them where there is no such room. */
@Composable
fun across(each: Dp, narrow: Int = 1, most: Int = 4): Int {
    val size = windowSize()
    return if (isRoomy(size.width, size.height)) (size.width / each).toInt().coerceIn(narrow, most) else narrow
}

/** Keeps the same video at the top when unfolding changes how many stand in a line. [before]: how many items come ahead of [lines]. */
@Composable
fun KeepPlace(state: LazyListState, across: Int, lines: List<List<Video>>, before: Int) {
    val was = remember { intArrayOf(across) }
    SideEffect {
        if (was[0] == across) return@SideEffect
        was[0] = across
        if (state.firstVisibleItemIndex < before) return@SideEffect
        val seen = state.layoutInfo.visibleItemsInfo.map { it.key }.toSet()
        val line = lines.indexOfFirst { line -> line.any { it.key in seen } }
        if (line >= 0) state.requestScrollToItem(line + before)
    }
}
