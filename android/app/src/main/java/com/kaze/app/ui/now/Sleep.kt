package com.kaze.app.ui.now

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kaze.app.play.Play
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** Pauses the music later. Goes on with the page closed. */
internal object Sleep {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    /** When it pauses, in words; empty while off. */
    var set by mutableStateOf(""); private set

    fun off() { job?.cancel(); set = "" }

    fun after(minutes: Int) = start("At " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(System.currentTimeMillis() + minutes * 60_000L))) { delay(minutes * 60_000L) }

    /** Stops just before the end, because the next song starts without a gap. */
    fun atEnd() = start("End of song") {
        while (true) {
            val now = Play.now.value
            if (now.item == null) return@start
            val left = ((now.durationMs - Play.positionMs) / now.speed.coerceAtLeast(0.1f)).toLong()
            if (now.playing && now.durationMs > 0 && left <= 300) return@start
            delay(if (now.playing && now.durationMs > 0) (left - 200).coerceIn(50, 1000) else 1000)
        }
    }

    private fun start(words: String, wait: suspend () -> Unit) {
        job?.cancel()
        set = words
        job = scope.launch { wait(); Play.pause(); set = "" }
    }
}
