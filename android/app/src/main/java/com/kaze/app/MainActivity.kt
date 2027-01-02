package com.kaze.app

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import com.kaze.app.data.Account
import com.kaze.app.play.Pip
import com.kaze.app.play.Play
import com.kaze.app.play.Saves
import com.kaze.app.ui.Nav
import com.kaze.app.update.Updates
import com.kaze.app.ui.Shell
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var pip: Pip
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { pip.hold(false) }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        // The app is always dark, whatever the phone's theme, so the bars need light icons.
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        if (!started) {
            started = true
            Nav.start()
            lifecycleScope.launch { Account.refresh() }
        }
        Play.connect(this)
        pip = Pip(this).also { it.onCreate() }
        askForNotifications()
        setContent { Shell(small = pip.small) }
    }

    override fun onStart() { super.onStart(); Play.connect(this); Saves.begin(); Updates.onStart(); pip.onStart() }
    override fun onResume() { super.onResume(); pip.onResume() }
    override fun onStop() { super.onStop(); pip.onStop() }
    override fun onDestroy() { pip.onDestroy(); super.onDestroy() }
    override fun onUserLeaveHint() { super.onUserLeaveHint(); pip.onUserLeaveHint() }
    override fun onPictureInPictureModeChanged(on: Boolean, config: Configuration) { super.onPictureInPictureModeChanged(on, config); pip.onWindow(on) }

    /** Once, when something first plays: that is when the player notification starts to matter. */
    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val asked = getPreferences(MODE_PRIVATE)
        if (asked.getBoolean(ASKED, false)) return
        lifecycleScope.launch {
            Play.now.first { it.playing }
            lifecycle.withResumed {
                asked.edit().putBoolean(ASKED, true).apply()
                pip.hold(true)
                notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private companion object {
        const val ASKED = "asked_for_notifications"
        /** Per process, not per activity: the activity can be made anew while the sound and the open pages live on. */
        var started = false
    }
}
