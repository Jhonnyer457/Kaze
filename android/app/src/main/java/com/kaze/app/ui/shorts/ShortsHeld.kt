package com.kaze.app.ui.shorts

import androidx.compose.runtime.*
import com.kaze.app.data.Account
import com.kaze.app.data.YouTube
import com.kaze.app.engine.Video
import com.kaze.app.engine.VideoKind
import com.kaze.app.play.Heads
import com.kaze.app.play.Play
import com.kaze.app.ui.watch.Pages
import com.kaze.app.ui.watch.attempt
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The Shorts seen and those lined up. It outlives the page, so coming back finds the same one. The player's queue is always [all]. */
@Stable
object ShortsHeld {
    private const val AHEAD = 4
    val all = mutableStateListOf<Video>()
    var at by mutableIntStateOf(0)
    var trouble by mutableStateOf(""); private set
    /** Goes up when the list starts over, so the page does too. */
    var run by mutableIntStateOf(0); private set
    /** Found, but not yet handed to the player. */
    private val found = ArrayDeque<Video>()
    private val seen = HashSet<String>()
    private var next = ""
    private val lock = Mutex()
    private var owner = ""

    private fun clear() { all.clear(); found.clear(); seen.clear(); at = 0; next = ""; trouble = ""; owner = Account.cookie; run++ }

    /** Starts with [v] and goes on with what YouTube suggests. */
    fun begin(v: Video) { clear(); seen += v.id; all += v }

    /** Starts over if the list belongs to another account. */
    fun check() { if (owner != Account.cookie) clear() }

    /** Keeps a few ready after the one in sight. The player loads the next one while this one plays. */
    suspend fun fill() = lock.withLock { fillNow() }

    private suspend fun fillNow() {
        trouble = ""
        val mine = run
        while (all.size <= at + AHEAD) {
            if (found.isEmpty() && !ask()) return
            // Looked up side by side, handed on in their order.
            val some = List(minOf(found.size, at + AHEAD + 1 - all.size)) { found.removeFirst() }
            coroutineScope {
                for (v in some.map { async { named(it) } }) {
                    val whole = v.await()
                    if (mine != run) return@coroutineScope
                    all += whole
                    Play.lineUp(all)
                    prepare()
                }
            }
            if (mine != run) return
        }
    }

    /** Fetches the beginnings of the one in sight and the next ones. */
    fun prepare() = Heads.want((at..at + 2).mapNotNull { all.getOrNull(it)?.id })

    /** Finds the first few before the page is opened. [whole] also fetches their beginnings. */
    suspend fun warm(whole: Boolean) {
        check()
        if (all.isNotEmpty()) return
        lock.withLock { if (all.isEmpty()) fillNow() }
        if (whole) prepare() else Heads.clear()
    }

    private suspend fun ask(): Boolean {
        val mine = run
        val got = attempt({ trouble = it }) { YouTube.shorts(next) } ?: return false
        if (mine != run) return false
        found += got.items.filter { seen.add(it.id) }
        // YouTube starts over when it runs out.
        val stuck = got.next == next && got.items.isEmpty()
        next = got.next
        if (stuck) trouble = "YouTube has no more Shorts now"
        return !stuck
    }

    /** YouTube names only the first few of each answer; the rest are looked up before they are lined up. */
    private suspend fun named(v: Video): Video {
        if (v.title.isNotEmpty()) return v
        val held = Pages.of(v.id)
        held.load()
        val w = held.watch?.video ?: return v
        return v.copy(kind = VideoKind.Short, title = w.title, by = w.by, byId = w.byId, face = w.face)
    }
}
