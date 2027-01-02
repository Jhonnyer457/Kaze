package com.kaze.app.ui.watch

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.OrientationEventListener
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** Full screen: by its button, by a swipe up, or by turning the phone on its side. */
@Stable
internal class Cinema {
    var full by mutableStateOf(false); private set
    /** Full because the phone was turned, so turning it back ends it. */
    internal var turned by mutableStateOf(false)
    /** Left full screen with the phone still on its side: stay upright until it is held upright. */
    internal var held by mutableStateOf(false)
    internal var sideways = false

    fun enter() { held = false; turned = false; full = true }
    fun leave() { held = sideways; turned = false; full = false }
    /** Unfolded: what was full stays full, and how the small screen was held no longer matters. */
    internal fun unfold() { sideways = false; held = false; turned = false }
    internal fun turn(toSide: Boolean) {
        sideways = toSide
        if (toSide && !full && !held) { full = true; turned = true } else if (!toSide && full && turned) { full = false; turned = false }
    }
}

/** Which way round the app wants the screen. */
internal object Turning { var wanted by mutableIntStateOf(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) }

/** Asks the phone for it, and again after each fold: Android 16 drops what is asked while a folding phone is open. */
@Composable
internal fun KeepTurned() {
    val activity = LocalActivity.current ?: return
    val open = LocalConfiguration.current.smallestScreenWidthDp >= 600
    LaunchedEffect(Turning.wanted, open) {
        // The activity believes the dropped wish was granted and does not pass the same one on twice.
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER
        activity.requestedOrientation = Turning.wanted
    }
}

@Composable
internal fun rememberCinema(wide: Boolean): Cinema {
    val cinema = remember { Cinema() }
    val activity = LocalActivity.current ?: return cinema
    val look = LocalConfiguration.current
    val open = look.smallestScreenWidthDp >= 600
    val phone = !open && !activity.isInMultiWindowMode
    val onSide = phone && look.orientation == Configuration.ORIENTATION_LANDSCAPE
    val before = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

    LaunchedEffect(onSide, open) { if (open) cinema.unfold() else cinema.turn(onSide) }
    LaunchedEffect(cinema.full, cinema.turned, cinema.held, wide, phone) {
        Turning.wanted = when {
            // An open folding phone is nearly square: turning it would gain nothing.
            !phone || cinema.full && cinema.turned -> before
            cinema.full && wide -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            cinema.full || cinema.held -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else -> before
        }
    }
    DisposableEffect(Unit) { onDispose { Turning.wanted = before } }
    if (cinema.held) ReleaseWhenUpright(cinema)
    if (cinema.full) HiddenBars(activity)
    return cinema
}

@Composable
private fun ReleaseWhenUpright(cinema: Cinema) {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        val sensor = object : OrientationEventListener(context) {
            override fun onOrientationChanged(degrees: Int) { if (degrees in 0..25 || degrees in 335..359) cinema.held = false }
        }
        sensor.enable()
        onDispose { sensor.disable() }
    }
}

@Composable
private fun HiddenBars(activity: Activity) {
    DisposableEffect(activity) {
        val window = activity.window
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars.show(WindowInsetsCompat.Type.systemBars()) }
    }
}
