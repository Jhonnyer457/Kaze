package com.kaze.app.ui

import com.kaze.app.ui.shell.riseOnCross
import com.kaze.app.ui.saved.DownloadsPage
import com.kaze.app.ui.saved.SavedListPage
import com.kaze.app.ui.shorts.ShortsHeld
import androidx.compose.ui.platform.LocalContext
import android.net.ConnectivityManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Side
import com.kaze.app.play.Play
import com.kaze.app.ui.music.*
import com.kaze.app.ui.now.*
import com.kaze.app.ui.settings.*
import com.kaze.app.ui.shell.*
import com.kaze.app.ui.shorts.ShortsPage
import com.kaze.app.ui.tube.*
import com.kaze.app.ui.watch.*
import com.kaze.app.update.UpdateHost
import kotlinx.coroutines.delay
import kotlin.math.abs

/** The whole app. In [small] (picture-in-picture) only the picture is drawn. */
@Composable
fun Shell(small: Boolean) = BloodTheme {
    val held = rememberSaveableStateHolder()
    ForgetClosed(held)
    val context = LocalContext.current
    // Once the first page has settled, so Shorts open at once later. Costs little, and only the list on a paid connection.
    LaunchedEffect(Unit) { delay(2500); ShortsHeld.warm(!context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered) }
    KeepTurned()
    if (small) BarePicture(Modifier.fillMaxSize()) else CompositionLocalProvider(LocalCrease provides rememberCrease()) { Whole(held) }
}

/** Drops the scroll place of pages that were closed; the tabs keep theirs. */
@Composable
private fun ForgetClosed(held: SaveableStateHolder) {
    val seen = remember { mutableSetOf<Pair<Side, Spot>>() }
    val open = Nav.open
    LaunchedEffect(open) {
        seen += open
        delay(400)
        val gone = seen.filter { it !in open && it.second !in Nav.tubeTabs && it.second !in Nav.musicTabs }
        gone.forEach { held.removeState("${it.first} ${it.second}") }
        seen -= gone.toSet()
    }
}

/** Where a page lies, to know which way it slides in: along the bar, or deeper. */
private data class Place(val side: Side, val spot: Spot, val tab: Int, val depth: Int)

private fun slide(from: Place, to: Place): ContentTransform {
    // The blood covers a change of side.
    if (from.side != to.side) return EnterTransition.None togetherWith ExitTransition.None
    val pace = tween<IntOffset>(320, easing = FastOutSlowInEasing)
    if (from.tab != to.tab) {
        val way = if (to.tab > from.tab) 1 else -1
        return slideInHorizontally(pace) { it * way } togetherWith slideOutHorizontally(pace) { -it * way }
    }
    return if (to.depth >= from.depth) slideInHorizontally(pace) { it } togetherWith slideOutHorizontally(pace) { -it / 4 }
    else (slideInHorizontally(pace) { -it / 4 } togetherWith slideOutHorizontally(pace) { it }).apply { targetContentZIndex = -1f }
}

@Composable
private fun Whole(held: SaveableStateHolder) {
    val now by Play.now.collectAsState()
    val mini = now.item?.let { it.side == Nav.side && !it.short } == true
    val top = BAR_TOP + WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues().calculateTopPadding()
    BackHandler(Nav.playerOpen || Nav.stack.size > 1 || Nav.tab != Nav.tabs.first()) { Nav.back() }
    val bare = Nav.here == Spot.Search || Nav.here == Spot.SignIn
    val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
    val under = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // Lists scroll behind the bar and end above it.
    val pad = PaddingValues(bottom = under + BAR_LIFT + BAR_TALL + 16.dp + if (!mini) 0.dp else if (Nav.side == Side.Tube) 72.dp else MUSIC_MINI + MINI_GAP)
    Box(Modifier.fillMaxSize().background(Ink.Back)) {
        Box(Modifier.fillMaxSize()) {
            val place = Place(Nav.side, Nav.here, Nav.tabs.indexOf(Nav.tab), Nav.stack.size)
            AnimatedContent(place, Modifier.fillMaxSize().windowInsetsPadding(sides).clipToBounds().swipePages().riseOnCross(), { slide(initialState, targetState) }, label = "page", contentKey = { it.side to it.spot }) { at ->
                held.SaveableStateProvider("${at.side} ${at.spot}") { Box(Modifier.fillMaxSize().background(Ink.Back).padding(top = if (at.spot.isWhole) 0.dp else top)) { CompositionLocalProvider(LocalTop provides top) { Page(at.spot, pad, if (at.spot.isText) Modifier.fillMaxSize().wrapContentWidth().widthIn(max = 720.dp) else Modifier) } } }
            }
            // Pages end below the bar and show their own colour through it. Shorts fill the screen, so there it only lies over them.
            if (!bare) TopBar(Modifier.fillMaxWidth().then(if (Nav.here == Spot.Shorts) Modifier.background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent))) else Modifier))
        }
        // Opened like a book, the bar stays on the right half and off the crease.
        val aside = LocalCrease.current?.takeIf { !it.flat }?.let { with(LocalDensity.current) { it.to.toDp() } } ?: 0.dp
        if (!bare) com.kaze.app.ui.shell.Ambient()
        AnimatedVisibility(!bare, Modifier.align(Alignment.BottomCenter).padding(start = aside), slideInVertically(tween(280)) { it }, slideOutVertically(tween(200)) { it }) { Floating(mini, under) }
        DrawerHost()
        // Apart from the pages, which move and fade in layers: a web view may crash Android there.
        if (Nav.here == Spot.SignIn) Box(Modifier.fillMaxSize().background(Ink.Back).windowInsetsPadding(sides)) { SignInScreen() }
        AnimatedVisibility(Nav.playerOpen && mini, Modifier.align(Alignment.BottomCenter), slideInVertically(tween(320)) { it }, slideOutVertically(tween(260)) { it }) {
            if (Nav.side == Side.Tube) WatchPage() else NowPage()
        }
        Crossing()
        UpdateHost(quiet = Nav.playerOpen || Nav.here == Spot.Shorts || Nav.here == Spot.SignIn)
    }
}

private val Spot.isWhole get() = this == Spot.Search || this == Spot.SignIn || this == Spot.Shorts

/** Lines of words, which are hard to read across a wide screen. */
private val Spot.isText get() = when (this) {
    Spot.Search, Spot.SettingsPage, Spot.Downloads, Spot.MusicLibrary, is Spot.MusicFound -> true
    else -> false
}

private val MINI_GAP = 6.dp

/** The mini player and the bar, over a shade that keeps them apart from the page. */
@Composable
private fun Floating(mini: Boolean, under: Dp) {
    Column(
        Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Ink.Back.copy(alpha = 0.7f))))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(start = 14.dp, end = 14.dp, top = 16.dp, bottom = under + BAR_LIFT),
        Arrangement.spacedBy(if (Nav.side == Side.Tube) 8.dp else MINI_GAP), Alignment.CenterHorizontally,
    ) {
        val card = Modifier.widthIn(max = 460.dp).fillMaxWidth()
        if (mini) { if (Nav.side == Side.Tube) TubeMini(card.pane(22.dp, shade = 14.dp).clip(RoundedCornerShape(22.dp))) else MusicMini(card.pane(18.dp, shade = 14.dp)) }
        FloatBar()
    }
}

/** A sideways swipe on a page goes to the one beside it. Rows that scroll sideways keep their own swipes. */
@Composable
private fun Modifier.swipePages(): Modifier {
    val far = with(LocalDensity.current) { 64.dp.toPx() }
    val gone = remember { floatArrayOf(0f) }
    return draggable(rememberDraggableState { gone[0] += it }, Orientation.Horizontal, onDragStarted = { gone[0] = 0f }, onDragStopped = { speed ->
        val to = gone[0] + speed * 0.08f
        if (abs(to) > far) Nav.beside(if (to < 0) 1 else -1)
    })
}

@Composable
private fun Page(spot: Spot, pad: PaddingValues, modifier: Modifier) = Box(modifier) {
    when (spot) {
        Spot.TubeHome -> TubeHome(pad)
        Spot.Shorts -> ShortsPage(pad)
        Spot.Subscriptions -> Subscriptions(pad)
        Spot.TubeYou -> TubeYou(pad)
        is Spot.TubeFound -> TubeFound(spot.query, pad)
        is Spot.Channel -> ChannelPage(spot.id, spot.name, pad)
        is Spot.VideoList -> VideoListPage(spot.id, spot.name, pad)
        Spot.MusicHome -> MusicHome(pad)
        Spot.MusicExplore -> MusicExplore(pad)
        Spot.MusicLibrary -> MusicLibrary(pad)
        is Spot.MusicFound -> MusicFound(spot.query, pad)
        is Spot.Mix -> MixPage(spot.card, pad)
        Spot.LikedSongs -> LikedSongs(pad)
        Spot.Search -> if (Nav.side == Side.Tube) TubeSearch() else MusicSearch()
        Spot.Downloads -> DownloadsPage(pad)
        is Spot.SavedList -> SavedListPage(spot.id, pad)
        Spot.SettingsPage -> SettingsScreen(pad)
        Spot.SignIn -> Unit
    }
}
