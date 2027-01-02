package com.kaze.app.ui.tube

import android.os.SystemClock
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import com.kaze.app.data.Account
import com.kaze.app.data.Who
import com.kaze.app.data.YouTube
import com.kaze.app.engine.Head
import com.kaze.app.engine.Trouble
import com.kaze.app.engine.Video
import com.kaze.app.engine.VideoFeed
import com.kaze.app.engine.VideoKind
import com.kaze.app.ui.Nav
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** First pages load to their end even when the page is left: the engine cannot stop halfway, and coming back finds the answer. */
private val loading = MainScope()

/** Hands over what has arrived so far; a source may call it several times. */
typealias Give = (page: VideoFeed, head: Head?) -> Unit

/** An endless list of videos. [load] gives the first page; [fix] completes an item or leaves it out. Use from the main thread. */
@Stable
class Feed(private val fix: (Video, Head?) -> Video?, private val load: suspend (Give) -> Unit) {
    var items by mutableStateOf(emptyList<Video>()); private set
    var head by mutableStateOf<Head?>(null); private set
    /** The first page has arrived, even if it was empty. */
    var done by mutableStateOf(false); private set
    var refreshing by mutableStateOf(false); private set
    var trouble by mutableStateOf(""); private set
    var moreTrouble by mutableStateOf(""); private set
    /** Counts loads, so the end of the list is looked at again after each. */
    var turn by mutableIntStateOf(0); private set
    val canMore: Boolean get() = done && nexts.isNotEmpty()

    private val nexts = mutableStateListOf<String>()
    private val seen = HashSet<String>()
    private val one = Mutex()
    private var loadedAt = 0L

    /** Loads the first page unless it is here and younger than [staleMs]. */
    suspend fun start(staleMs: Long = Long.MAX_VALUE) {
        loading.launch { one.withLock { if (!done || SystemClock.elapsedRealtime() - loadedAt > staleMs) read() } }.join()
    }

    suspend fun refresh() {
        refreshing = true
        try { one.withLock { read() } } finally { refreshing = false }
    }

    /** For the "Try again" of the first page. */
    suspend fun again() = if (done) refresh() else start()

    private suspend fun read() {
        trouble = ""
        // A complete list is replaced once the new one arrives. A load that was cut off is only added to.
        var replace = done
        if (!done) nexts.clear()
        try {
            load { page, top ->
                if (replace) { items = emptyList(); seen.clear(); nexts.clear(); moreTrouble = ""; replace = false }
                if (top != null) head = top
                add(page.items)
                if (page.next.isNotEmpty()) nexts += page.next
            }
            done = true
            loadedAt = SystemClock.elapsedRealtime()
            turn++
        } catch (e: CancellationException) { throw e } catch (e: Exception) { trouble = words(e) }
    }

    suspend fun more() {
        one.withLock {
            val next = nexts.firstOrNull() ?: return
            moreTrouble = ""
            try {
                val page = YouTube.moreVideos(next)
                nexts.remove(next)
                // A page with nothing new would go round for ever.
                if (add(page.items) && page.next.isNotEmpty()) nexts += page.next
                turn++
            } catch (e: CancellationException) { throw e } catch (e: Exception) { moreTrouble = words(e) }
        }
    }

    /** Loads page after page to the end, or until [most] are here. */
    suspend fun rest(most: Int = 2000) {
        while (canMore && moreTrouble.isEmpty() && items.size < most) loading.launch { more() }.join()
    }

    private fun add(all: List<Video>): Boolean {
        val fresh = all.mapNotNull { fix(it, head) }.filter { seen.add(it.key) }
        items = items + fresh
        return fresh.isNotEmpty()
    }

    fun put(v: Video) { if (seen.add(v.key)) items = listOf(v) + items }
    fun drop(v: Video) { if (seen.remove(v.key)) items = items.filter { it.key != v.key } }
}

val Video.key: String get() = "$kind $id"
val Video.plays: Boolean get() = kind == VideoKind.Video || kind == VideoKind.Short

fun words(e: Exception): String = (e as? Trouble)?.message?.takeIf { it.isNotBlank() } ?: "Something went wrong"

/** The lists used last, for the account in use now. */
object Feeds {
    private const val MOST = 16
    private var owner = ""
    private val kept = LinkedHashMap<String, Feed>(MOST, 0.75f, true)

    fun of(key: String, fix: (Video, Head?) -> Video?, load: suspend (Give) -> Unit): Feed {
        if (owner != Account.cookie) { kept.clear(); owner = Account.cookie }
        val feed = kept.getOrPut(key) { Feed(fix, load) }
        if (kept.size > MOST) kept.remove(kept.keys.first())
        return feed
    }

    fun forget(key: String) { kept.remove(key) }
}

@Composable
fun isMember(): Boolean { val who by Account.who.collectAsState(); return who is Who.Member }

/** The kept list for [key], started if it has not been. */
@Composable
fun rememberFeed(key: String, staleMs: Long = Long.MAX_VALUE, fix: (Video, Head?) -> Video? = { v, _ -> v }, load: suspend (Give) -> Unit): Feed {
    val member = isMember()
    val feed = remember(key, member) { Feeds.of(key, fix, load) }
    LaunchedEffect(feed) { feed.start(staleMs) }
    return feed
}

/** A playlist id, WL, LL or FEhistory. */
@Composable
fun rememberList(id: String, staleMs: Long = Long.MAX_VALUE): Feed = rememberFeed("list $id", staleMs) { give ->
    val (head, page) = YouTube.page(if (id == "FEhistory") id else "VL$id")
    give(page, head)
}

/** A member's own channels and playlists. */
@Composable
fun rememberGuide(): Feed = rememberFeed("guide") { give -> give(YouTube.guide(), null) }

/** Loads the next page while the end of the list is near. */
@Composable
fun MoreNearEnd(state: LazyListState, feed: Feed) {
    LaunchedEffect(state, feed) {
        snapshotFlow {
            val at = state.layoutInfo
            val near = (at.visibleItemsInfo.lastOrNull()?.index ?: 0) >= at.totalItemsCount - 5
            if (near && feed.canMore && feed.moreTrouble.isEmpty()) feed.turn else -1
        }.collect {
            if (it < 0) return@collect
            feed.more()
            // Let the new rows be laid out before looking again.
            repeat(2) { withFrameNanos { } }
        }
    }
}

@Composable
fun ToTop(state: LazyListState) {
    LaunchedEffect(state) { snapshotFlow { Nav.toTop }.drop(1).collect { state.animateScrollToItem(0) } }
}

/** One from each list in turn. */
fun <T> weave(lists: List<List<T>>): List<T> = List(lists.maxOfOrNull { it.size } ?: 0) { at -> lists.mapNotNull { it.getOrNull(at) } }.flatten()
