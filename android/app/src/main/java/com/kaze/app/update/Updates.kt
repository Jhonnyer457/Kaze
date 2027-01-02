package com.kaze.app.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.kaze.app.BuildConfig
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** A newer version of the app. */
data class Release(val code: Int, val name: String, val size: Long, val sha256: String, val notes: List<String>)

enum class Stage { Unknown, Newest, Found, Loading, Ready, Installing }

data class Update(val stage: Stage = Stage.Unknown, val release: Release? = null, val part: Float = 0f, val trouble: String = "")

/** Looks for a newer version, fetches it and hands it to Android, which installs it only when it is signed with the same key. */
object Updates {
    private const val DONE = "com.kaze.app.INSTALLED"
    private const val EVERY_MS = 6 * 3_600_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val nowIs = MutableStateFlow(Update())
    val now: StateFlow<Update> = nowIs
    private lateinit var app: Context
    private var work: Job? = null
    private var checkedMs = 0L
    /** Pressed Update, but Android had to be asked first whether this app may install. */
    private var asked = false
    private val folder get() = File(app.cacheDir, "update")
    private val prefs get() = app.getSharedPreferences("update", Context.MODE_PRIVATE)
    private fun file(r: Release) = File(folder, "${r.code}.apk")

    fun open(context: Context) {
        app = context.applicationContext
        ContextCompat.registerReceiver(app, Answers, IntentFilter(DONE), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    /** When the app comes into sight. */
    fun onStart() {
        if (asked) { asked = false; if (app.packageManager.canRequestPackageInstalls()) install() }
        if (System.currentTimeMillis() - checkedMs > EVERY_MS) check()
    }

    /** The version the person does not want to hear about now. It stays in the settings. */
    fun later() { nowIs.value.release?.let { prefs.edit().putInt("later", it.code).apply() } }
    fun isWanted(r: Release) = prefs.getInt("later", 0) != r.code

    fun check() {
        if (BuildConfig.FEED.isBlank()) return
        if (work?.isActive == true || nowIs.value.stage == Stage.Installing) return
        work = scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { newest() }
                checkedMs = System.currentTimeMillis()
                if (r == null || r.code <= BuildConfig.VERSION_CODE) {
                    nowIs.value = Update(Stage.Newest)
                    withContext(Dispatchers.IO) { folder.deleteRecursively() }
                    return@launch
                }
                nowIs.value = Update(Stage.Found, r)
                if (!app.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered) load(r)
            } catch (e: CancellationException) { throw e } catch (e: Exception) { nowIs.value = nowIs.value.copy(trouble = "Could not look for updates") }
        }
    }

    /** Fetches it if that is still to be done, then installs it. */
    fun update() {
        val u = nowIs.value
        val r = u.release ?: return
        if (u.stage == Stage.Ready) return install()
        val before = work
        work = scope.launch { before?.join(); if (nowIs.value.stage != Stage.Ready) load(r); if (nowIs.value.stage == Stage.Ready) install() }
    }

    /** Null when nothing has been released yet. */
    private fun newest(): Release? {
        val http = ask("${BuildConfig.FEED}/latest/download/latest.json")
        if (http.responseCode == 404) return null
        if (http.responseCode != 200) throw IOException("answer ${http.responseCode}")
        val o = JSONObject(http.inputStream.use { it.readBytes().decodeToString() })
        val notes = o.optJSONArray("notes")
        return Release(o.getInt("code"), o.getString("name"), o.getLong("size"), o.getString("sha256"), List(notes?.length() ?: 0) { notes!!.getString(it) })
    }

    private suspend fun load(r: Release) {
        nowIs.value = Update(Stage.Loading, r)
        try {
            withContext(Dispatchers.IO) { fetch(r) }
            nowIs.value = Update(Stage.Ready, r)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { nowIs.value = Update(Stage.Found, r, trouble = "The update did not load") }
    }

    private suspend fun fetch(r: Release) {
        val to = file(r)
        if (to.exists() && sum(to) == r.sha256) return
        folder.deleteRecursively(); folder.mkdirs()
        val http = ask("${BuildConfig.FEED}/download/v${r.name}/Kaze.apk")
        if (http.responseCode != 200) throw IOException("answer ${http.responseCode}")
        val fresh = File(folder, "new")
        http.inputStream.use { from ->
            fresh.outputStream().use { out ->
                val room = ByteArray(64 shl 10)
                var got = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = from.read(room)
                    if (n < 0) break
                    out.write(room, 0, n); got += n
                    nowIs.value = Update(Stage.Loading, r, (got.toFloat() / r.size).coerceIn(0f, 1f))
                }
            }
        }
        if (sum(fresh) != r.sha256) { fresh.delete(); throw IOException("not the file that was announced") }
        if (!fresh.renameTo(to)) throw IOException("not saved")
    }

    private fun sum(file: File): String {
        val sha = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { from -> val room = ByteArray(64 shl 10); while (true) { val n = from.read(room); if (n < 0) break; sha.update(room, 0, n) } }
        return sha.digest().joinToString("") { "%02x".format(it) }
    }

    private fun ask(url: String) = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 10_000; readTimeout = 20_000; useCaches = false }

    private fun install() {
        val r = nowIs.value.release ?: return
        if (!app.packageManager.canRequestPackageInstalls()) {
            asked = true
            runCatching { app.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + app.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return
        }
        nowIs.value = Update(Stage.Installing, r)
        scope.launch { try { withContext(Dispatchers.IO) { hand(file(r)) } } catch (e: CancellationException) { throw e } catch (e: Exception) { nowIs.value = Update(Stage.Found, r, trouble = "The update could not be installed") } }
    }

    private fun hand(apk: File) {
        val installer = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName); setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { s ->
            s.openWrite("app", 0, apk.length()).use { out -> apk.inputStream().use { it.copyTo(out) }; s.fsync(out) }
            // Android writes its answer into this intent, so it must be changeable.
            val back = PendingIntent.getBroadcast(app, id, Intent(DONE).setPackage(app.packageName), PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            s.commit(back.intentSender)
        }
    }

    /** What Android says about the installation. After a success the app has been replaced and nothing arrives here. */
    private object Answers : BroadcastReceiver() {
        @Suppress("DEPRECATION")
        override fun onReceive(context: Context, intent: Intent) {
            val r = nowIs.value.release
            when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.let { app.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                PackageInstaller.STATUS_SUCCESS -> Unit
                PackageInstaller.STATUS_FAILURE_ABORTED -> nowIs.value = Update(Stage.Ready, r)
                PackageInstaller.STATUS_FAILURE_STORAGE -> nowIs.value = Update(Stage.Ready, r, trouble = "Not enough room on this phone")
                else -> nowIs.value = Update(Stage.Ready, r, trouble = "Android refused the update")
            }
        }
    }
}
