package com.kaze.app.ui.watch

import androidx.compose.runtime.*
import com.kaze.app.data.Account
import com.kaze.app.data.Settings
import com.kaze.app.data.YouTube
import com.kaze.app.engine.*
import com.kaze.app.play.Play
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** For likes and subscriptions, which must reach YouTube even when the page closes or shrinks into the small window at once. */
internal val afterwards = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

/** Runs one request; a failure becomes words fit to show and null. */
internal suspend fun <T> attempt(onTrouble: (String) -> Unit, ask: suspend () -> T): T? = try {
    ask()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    onTrouble((e as? Trouble)?.message?.takeIf { it.isNotBlank() } ?: "Something went wrong")
    null
}

/** The last few watch pages, so going back to one does not load it again. */
internal object Pages {
    private const val MOST = 12
    private val kept = object : LinkedHashMap<String, WatchHeld>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, WatchHeld>) = size > MOST
    }

    fun of(id: String): WatchHeld = kept.getOrPut("$id ${Account.cookie.hashCode()}") { WatchHeld(id) }
}

@Stable
internal class WatchHeld(val id: String) {
    var watch by mutableStateOf<Watch?>(null); private set
    var trouble by mutableStateOf(""); private set
    val ahead = mutableStateListOf<Video>()
    var next by mutableStateOf(""); private set
    var aheadTrouble by mutableStateOf(""); private set
    /** Null when the video has no comments to show. */
    var talk: TalkHeld? = null; private set

    suspend fun load() {
        if (watch != null) return
        trouble = ""
        var got = attempt({ trouble = it }) { YouTube.watch(id) } ?: return
        if (got.talk.isEmpty()) attempt({}) { YouTube.watch(id) }?.takeIf { it.talk.isNotEmpty() }?.let { got = it }
        if (watch != null) return
        take(got.ahead)
        talk = got.talk.takeIf { it.isNotEmpty() }?.let { TalkHeld(it) }
        watch = got
    }

    suspend fun more() {
        val asked = next.ifEmpty { return }
        aheadTrouble = ""
        val got = attempt({ aheadTrouble = it }) { YouTube.moreVideos(asked) } ?: return
        if (next == asked) { take(got); if (next == asked) next = "" }
    }

    private fun take(feed: VideoFeed) {
        val seen = ahead.mapTo(HashSet()) { it.id }.apply { add(id) }
        ahead += feed.items.filter { (it.kind == VideoKind.Video || it.kind == VideoKind.Short) && it.id.isNotEmpty() && seen.add(it.id) }
        next = feed.next
    }
}

/** A run of comments, or of the replies under one, loaded page by page from [next]. */
@Stable
internal class TalkHeld(token: String) {
    val remarks = mutableStateListOf<Remark>()
    var next by mutableStateOf(token); private set
    var count by mutableStateOf(""); private set
    var orders by mutableStateOf(emptyList<TalkOrder>()); private set
    var trouble by mutableStateOf(""); private set
    private val threads = HashMap<String, TalkHeld>()
    private var busyWith = ""

    fun repliesTo(r: Remark) = threads.getOrPut(r.id) { TalkHeld(r.thread) }

    suspend fun more() {
        val asked = next
        if (asked.isEmpty() || busyWith == asked) return
        busyWith = asked
        trouble = ""
        try {
            val got = attempt({ if (next == asked) trouble = it }) { YouTube.talk(asked) } ?: return
            if (next != asked) return
            val seen = remarks.mapTo(HashSet()) { it.id }
            remarks += got.remarks.filter { seen.add(it.id) }
            if (got.count.isNotEmpty()) count = got.count
            if (got.orders.isNotEmpty()) orders = got.orders
            next = got.next.takeIf { it != asked }.orEmpty()
        } finally {
            if (busyWith == asked) busyWith = ""
        }
    }

    /** Starts over in another order; the list then asks for its first page itself. */
    fun order(by: TalkOrder) {
        orders = orders.map { it.copy(on = it.name == by.name) }
        remarks.clear()
        trouble = ""
        next = by.token
    }
}

/** Channels the signed-in account follows; [ids] is null until YouTube has answered. */
internal object Follows {
    private var cookie = ""
    var ids by mutableStateOf<Set<String>?>(null); private set

    suspend fun load() {
        val mine = Account.cookie
        if (mine.isEmpty() || (mine == cookie && ids != null)) return
        cookie = mine
        ids = null
        val got = attempt({}) { YouTube.guide().items }
        if (cookie == mine) ids = got.orEmpty().filter { it.kind == VideoKind.Channel }.mapTo(HashSet()) { it.id }
    }

    fun mark(id: String, on: Boolean) { ids = ids.orEmpty().let { if (on) it + id else it - id } }
}

/** What plays by itself after the current video. It only ever touches queue items it added. */
internal object Onward {
    private var added = emptyList<String>()

    private fun tail() = Play.now.value.run { queue.drop(index + 1).map { it.id } }
    private fun tailIsOurs() = tail().let { it.isNotEmpty() && it == added.takeLast(it.size) }

    suspend fun offer(id: String, next: List<Video>) {
        val now = Play.now.value
        if (now.item?.id != id || !Settings.autoplay.value) return
        // Videos already played in this run are left out, or two that suggest each other would alternate for ever.
        val played = now.queue.take(now.index + 1).mapTo(HashSet()) { it.id }
        val fresh = next.filter { it.kind == VideoKind.Video && it.id !in played }.take(12)
        val ids = fresh.map { it.id }
        if (tail() == ids || (tail().isNotEmpty() && !drop())) return
        if (Play.now.value.item?.id != id) return
        added = ids
        Play.ahead(id, fresh)
    }

    /** Takes the suggestions out of the queue again; false if what follows was chosen by the owner. */
    suspend fun drop(): Boolean {
        if (!tailIsOurs()) return false
        val at = Play.now.value
        for (i in at.queue.lastIndex downTo at.index + 1) Play.remove(i)
        // The player tells about its new queue a moment later.
        return withTimeoutOrNull(1000) { Play.now.first { it.index >= it.queue.lastIndex } } != null
    }
}
