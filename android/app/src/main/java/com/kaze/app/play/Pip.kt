package com.kaze.app.play

import android.app.KeyguardManager
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.PowerManager
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import com.kaze.app.R
import com.kaze.app.data.Settings
import com.kaze.app.data.Side
import com.kaze.app.ui.Nav
import com.kaze.app.ui.Spot
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * The small window, and what happens to a video when the app is left. Music is never touched.
 * "sound only" below means: with Settings.videoInBackground the picture goes and the sound stays, without it the video pauses.
 *
 *   What the person does      What Android calls                       What we do
 *   Home, window on           onPause, window(true)                    nothing, the activity stays started
 *   Home, window off          onPause, onStop                          sound only
 *   Screen off in the app     onPause, onStop                          sound only
 *   Screen off in the window  onStop (screen not interactive)          sound only; the window is back with onStart
 *   X on the window           onStop (screen on), window(false)        pause
 *   Headphones in the window  our action, onStop, window(false)        sound goes on whatever the setting
 *   Expand the window         window(false), onResume                  open the watch page
 *   Back in the app           onStart                                  picture on again, if it was us who turned it off
 *   Any way out of a Short    onPause, onStop                          pause, whatever the settings; it goes on with onResume
 *
 * onStop and window(false) can come in either order when the window goes, so [inWindow] is only put down by onResume
 * (expanded) or by the onStop that handled the closing.
 */
class Pip(private val activity: ComponentActivity) {
    /** Read by the screen: true draws only the picture. */
    var small by mutableStateOf(activity.isInPictureInPictureMode); private set

    private data class Look(val shrink: Boolean = false, val going: Boolean = false, val next: Boolean = false, val aspect: Int = 178)

    /** Outlives the activity, which Android may throw away in the background. */
    private object Left {
        var tookPicture = false
        var byHeadphones = false
        var short = false
    }

    private val able = activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    private var look = Look()
    private var held = false
    private var inWindow = small

    private val presses = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                HEADPHONES -> soundOnly()
                TOGGLE -> Play.toggle()
                NEXT -> Play.next()
            }
        }
    }

    fun onCreate() {
        if (!able) return
        val filter = IntentFilter().apply { addAction(HEADPHONES); addAction(TOGGLE); addAction(NEXT) }
        ContextCompat.registerReceiver(activity, presses, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(Play.now, snapshotFlow { videoShows() }, Settings.pip.flow, ::lookOf).distinctUntilChanged().collect { look = it; tell() }
            }
        }
    }

    fun onDestroy() { if (able) activity.unregisterReceiver(presses) }

    /** While a system question covers the app, leaving is not meant. */
    fun hold(on: Boolean) { held = on; tell() }

    /** Android 9 to 11 have to be asked; later ones shrink by themselves. */
    fun onUserLeaveHint() {
        // At once: onStop may come a second later.
        if (!held && Play.now.value.item?.short == true) return leaveShort()
        if (Build.VERSION.SDK_INT >= 31 || !able || held || !look.shrink) return
        runCatching { activity.enterPictureInPictureMode(params()) }
    }

    fun onWindow(on: Boolean) {
        small = on
        if (on) { inWindow = true; return }
        if (activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) expanded()
    }

    fun onStart() {
        Play.inSight = true
        Left.byHeadphones = false
        givePictureBack()
    }

    private fun leaveShort() {
        if (Play.player.value?.playWhenReady == true) Left.short = true
        Play.pause()
    }

    private fun backToShort() {
        if (Left.short && Play.now.value.item?.short == true && Play.player.value?.playWhenReady == false) Play.toggle()
        Left.short = false
    }

    fun onResume() { backToShort(); if (!small) expanded() }

    /** Only a window made big again reaches onResume; one that was closed stops instead. */
    private fun expanded() {
        if (!inWindow) return
        inWindow = false
        if (Play.now.value.item?.side == Side.Tube) { if (Nav.here != Spot.Shorts) Nav.playerOpen = true; givePictureBack() }
    }

    fun onStop() {
        if (activity.isChangingConfigurations) return
        Play.inSight = false
        val asleep = asleep()
        val closed = inWindow && !asleep && !Left.byHeadphones
        if (!asleep) inWindow = false
        if (Play.now.value.item?.side != Side.Tube) return
        if (Play.now.value.item?.short == true) return leaveShort()
        if (closed || !(Settings.videoInBackground.value || Left.byHeadphones)) Play.pause()
        takePicture()
    }

    /** The X cannot be pressed with the screen off or locked. */
    private fun asleep() = !activity.getSystemService(PowerManager::class.java).isInteractive || activity.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun soundOnly() {
        if (!inWindow) return
        Left.byHeadphones = true
        takePicture()
        if (Play.player.value?.playWhenReady == false) Play.toggle()
        // A window is sent away like any task; if Android refuses, closing the activity does it. The service keeps playing.
        if (!activity.moveTaskToBack(false)) activity.finish()
    }

    private fun takePicture() {
        // Asked of the player itself, because Play.now follows a moment later.
        val parameters = Play.player.value?.trackSelectionParameters ?: return
        if (C.TRACK_TYPE_VIDEO in parameters.disabledTrackTypes) return
        Left.tookPicture = true
        Play.picture(false)
    }

    private fun givePictureBack() {
        if (!Left.tookPicture) return
        Left.tookPicture = false
        Play.picture(true)
    }

    /** The watch page, or the mini player, which the search and sign-in pages do not have. */
    private fun videoShows() = Nav.side == Side.Tube && (Nav.playerOpen || (Nav.here != Spot.Search && Nav.here != Spot.SignIn))

    private fun lookOf(now: Now, shows: Boolean, wanted: Boolean): Look {
        val going = now.playing || now.waiting
        val video = now.item?.side == Side.Tube && !now.item.short && !now.pictureOff
        return Look(wanted && shows && video && going, going, now.index < now.queue.lastIndex, hundredths(now.aspect))
    }

    /** Android refuses windows beyond 2.39 to 1, either way up. */
    private fun hundredths(aspect: Float) = if (aspect.isFinite() && aspect > 0f) (aspect * 100).toInt().coerceIn(42, 239) else 178

    private fun tell() { if (able) runCatching { activity.setPictureInPictureParams(params()) } }

    private fun params(): PictureInPictureParams {
        val most = activity.maxNumPictureInPictureActions
        val about = PictureInPictureParams.Builder().setAspectRatio(Rational(look.aspect, 100)).setActions(actions().take(most))
        frame?.let { about.setSourceRectHint(it) }
        if (Build.VERSION.SDK_INT >= 31) about.setAutoEnterEnabled(look.shrink && !held).setSeamlessResizeEnabled(true)
        return about.build()
    }

    /** Headphones first, so they stay where there is room for fewer. */
    private fun actions() = listOfNotNull(
        action(1, HEADPHONES, R.drawable.pip_headphones, "Sound only"),
        if (look.going) action(2, TOGGLE, R.drawable.pip_pause, "Pause") else action(2, TOGGLE, R.drawable.pip_play, "Play"),
        if (look.next) action(3, NEXT, R.drawable.pip_next, "Next") else null,
    )

    private fun action(code: Int, what: String, icon: Int, says: String): RemoteAction {
        val press = PendingIntent.getBroadcast(activity, code, Intent(what).setPackage(activity.packageName), PendingIntent.FLAG_IMMUTABLE)
        return RemoteAction(Icon.createWithResource(activity, icon), says, says, press)
    }

    companion object {
        /** Where the picture is on the screen, so the window can grow out of it. */
        var frame: android.graphics.Rect? = null
        private const val HEADPHONES = "com.kaze.app.pip.HEADPHONES"
        private const val TOGGLE = "com.kaze.app.pip.TOGGLE"
        private const val NEXT = "com.kaze.app.pip.NEXT"
    }
}
