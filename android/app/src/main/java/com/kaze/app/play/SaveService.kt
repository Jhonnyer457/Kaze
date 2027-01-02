package com.kaze.app.play

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import com.kaze.app.MainActivity
import com.kaze.app.R
import com.kaze.app.data.Side
import com.kaze.app.engine.Stream
import com.kaze.app.engine.Trouble
import kotlinx.coroutines.*
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Loads what waits in [Saves], one after another, also with the app closed. */
class SaveService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var work: Job? = null
    private var last = 0
    private val notes by lazy { getSystemService(NotificationManager::class.java) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        notes.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        last = startId
        val first = note("Downloading", 0f)
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTE, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(NOTE, first)
        } catch (e: IllegalStateException) { stopSelf(); return START_NOT_STICKY }
        if (work?.isActive != true) work = scope.launch { try { run() } finally { stopForeground(STOP_FOREGROUND_REMOVE); if (!stopSelfResult(last)) Saves.begin() } }
        return START_NOT_STICKY
    }

    /** Android allows this kind of work some hours a day; the rest goes on the next time the app is opened. */
    override fun onTimeout(startId: Int, type: Int) { work?.cancel(); stopSelf() }

    override fun onDestroy() {
        scope.cancel()
        Saves.all.value.filter { it.step == Step.Loading }.forEach { s -> Saves.change(s.key) { it.copy(step = Step.Waiting) } }
        super.onDestroy()
    }

    private suspend fun run() {
        while (true) {
            // The list has the newest first, and the oldest wish comes first.
            val s = Saves.all.value.lastOrNull { it.step == Step.Waiting } ?: return
            Saves.change(s.key) { it.copy(step = Step.Loading, trouble = "") }
            val load = scope.launch { load(s) }
            val watch = scope.launch {
                while (true) {
                    val at = Saves.all.value.firstOrNull { it.key == s.key }
                    if (at == null) { load.cancel(); return@launch }
                    notes.notify(NOTE, note(s.title, at.part))
                    delay(700)
                }
            }
            load.join(); watch.cancel()
            Saves.keep()
        }
    }

    private suspend fun load(s: Saved) {
        for (tried in 0..TRIES) {
            try {
                withContext(Dispatchers.IO) { fetch(s, tried > 0) }
                Saves.change(s.key) { it.copy(step = Step.Done, got = it.size) }
                return
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                val why = when (e) { is Trouble -> e.message.orEmpty(); is NoRoom -> "Not enough room on this phone"; else -> "The connection was lost" }
                if (tried == TRIES || e is NoRoom) return Saves.change(s.key) { it.copy(step = Step.Failed, trouble = why) }
                delay(2_000L * (tried + 1))
            }
        }
    }

    private class NoRoom : IOException()
    private class Part(val stream: Stream, val file: File) { val size = Uri.parse(stream.url).getQueryParameter("clen")?.toLongOrNull() ?: throw Trouble("This cannot be downloaded") }

    private suspend fun fetch(s: Saved, careful: Boolean) = coroutineScope {
        val film = if (s.side == Side.Tube) Reels.fresh(s.id, s.tallest, careful) else null
        if (film?.live?.isNotEmpty() == true) throw Trouble("Live streams cannot be downloaded")
        if (film?.ended == true) throw Trouble("This stream has only just ended. Try again later")
        val parts = if (film != null) listOf(Part(film.picture, Saves.file(s, "picture")), Part(film.sound, Saves.file(s, "heard"))) else listOf(Part(Reels.freshSound(s.id, careful), Saves.file(s, "sound")))
        val name = parts.joinToString { p -> Uri.parse(p.stream.url).run { getQueryParameter("itag") + ":" + p.size + ":" + getQueryParameter("lmt") } }
        val before = Saves.all.value.firstOrNull { it.key == s.key } ?: return@coroutineScope
        if (before.streams != name) parts.forEach { it.file.delete() }
        val size = parts.sumOf { it.size }
        val got = java.util.concurrent.atomic.AtomicLong(parts.sumOf { it.file.length() })
        if (Saves.room < size - got.get() + SPARE) throw NoRoom()
        Saves.change(s.key) { it.copy(size = size, got = got.get(), streams = name, height = film?.run { minOf(width, height) } ?: 0, durationMs = if (it.durationMs > 0) it.durationMs else parts[0].stream.durationMs) }
        Saves.keep()
        launch { runCatching { art(before) } }
        val loads = parts.map { p -> async { pull(p) { n -> got.addAndGet(n.toLong()) } } }
        val tell = launch { while (true) { delay(300); Saves.change(s.key) { it.copy(got = got.get()) } } }
        loads.awaitAll()
        tell.cancel()
    }

    /** In pieces: YouTube slows down whoever asks for a whole file at once. */
    private suspend fun pull(p: Part, onBytes: (Int) -> Unit) = FileOutputStream(p.file, true).use { out ->
        val room = ByteArray(64 shl 10)
        var at = p.file.length()
        while (at < p.size) {
            val http = open(p.stream.url)
            http.setRequestProperty("User-Agent", p.stream.userAgent)
            http.setRequestProperty("Range", "bytes=$at-${minOf(at + PIECE, p.size) - 1}")
            if (http.responseCode != 206) { http.disconnect(); throw IOException("answer ${http.responseCode}") }
            http.inputStream.use { from ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = from.read(room)
                    if (n < 0) break
                    out.write(room, 0, n); at += n; onBytes(n)
                }
            }
        }
        if (at != p.size) { p.file.delete(); throw IOException("wrong length") }
    }

    private fun art(s: Saved) {
        val file = Saves.file(s, "art")
        if (file.exists() || !s.art.startsWith("http")) return
        val bytes = listOf(s.art, s.art.replace("hq720", "hqdefault")).distinct().firstNotNullOfOrNull { url -> runCatching { open(url).inputStream.use { it.readBytes() } }.getOrNull() } ?: return
        val fresh = File(file.path + ".new")
        fresh.writeBytes(bytes)
        fresh.renameTo(file)
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 10_000; readTimeout = 15_000 }

    private fun note(title: String, part: Float): Notification {
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val left = Saves.all.value.count { it.step == Step.Waiting }
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notification).setContentTitle(title.ifEmpty { "Downloading" })
            .setContentText("${(part * 100).toInt()}%" + if (left > 0) " • $left more waiting" else "").setProgress(100, (part * 100).toInt(), part == 0f)
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open).build()
    }

    private companion object {
        const val CHANNEL = "downloads"
        const val NOTE = 77
        const val TRIES = 3
        const val PIECE = 8L shl 20
        /** Room that stays free for everything else on the phone. */
        const val SPARE = 200L shl 20
    }
}
