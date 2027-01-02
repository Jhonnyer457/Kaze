package com.kaze.app.ui.music

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Account
import com.kaze.app.data.YouTube
import com.kaze.app.engine.*
import com.kaze.app.ui.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val work = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

internal fun words(e: Exception): String = (e as? Trouble)?.message?.ifEmpty { null } ?: "Something went wrong"

internal class Page<T>(val items: List<T>, val next: String = "", val moods: List<Mood> = emptyList())

/**
 * What one page shows and how to get more of it. A request runs to its end even when the page is left,
 * because the engine cannot stop halfway, and so coming back finds the answer.
 */
@Stable
internal class Feed<T>(private val key: ((T) -> Any)? = null, private val after: (suspend (String) -> Page<T>)? = null, private val first: suspend () -> Page<T>) {
    var items by mutableStateOf(emptyList<T>()); private set
    var moods by mutableStateOf(emptyList<Mood>()); private set
    var next by mutableStateOf(""); private set
    var loaded by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var trouble by mutableStateOf(""); private set
    var moreBusy by mutableStateOf(false); private set
    var moreTrouble by mutableStateOf(""); private set
    private var job: Job? = null
    private var moreJob: Job? = null

    /** True once there is an answer of any kind. */
    val done get() = !busy && (loaded || trouble.isNotEmpty())
    val empty get() = loaded && items.isEmpty() && next.isEmpty()

    fun load(fresh: Boolean = false) {
        if (!fresh && (loaded || busy)) return
        job?.cancel(); moreJob?.cancel()
        busy = true; trouble = ""; moreBusy = false; moreTrouble = ""
        job = work.launch {
            try {
                val page = withContext(Dispatchers.Default) { first() }
                items = once(page.items); moods = page.moods; next = page.next; loaded = true
            } catch (e: CancellationException) { throw e } catch (e: Exception) { trouble = words(e) }
            busy = false
        }
    }

    fun more() {
        val ask = after ?: return
        val token = next
        if (token.isEmpty() || busy || moreBusy) return
        moreBusy = true; moreTrouble = ""
        moreJob = work.launch {
            try {
                val page = withContext(Dispatchers.Default) { ask(token) }
                items = once(items + page.items)
                next = page.next.takeIf { it != token }.orEmpty()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { moreTrouble = words(e) }
            moreBusy = false
        }
    }

    /** Loads page after page to the end, or until [most] are here. */
    suspend fun rest(most: Int = 2000) {
        while (next.isNotEmpty() && moreTrouble.isEmpty() && items.size < most) { more(); moreJob?.join() ?: return }
    }

    fun edit(change: (List<T>) -> List<T>) { items = change(items) }

    private fun once(all: List<T>) = if (key == null) all else all.distinctBy(key)
}

/** The pages visited last, so going back does not ask again. Emptied when the account changes. */
internal object Held {
    fun account() = if (Account.signedIn) Account.cookie.hashCode() else 0

    private const val MOST = 24
    private val feeds = object : LinkedHashMap<String, Feed<*>>(MOST, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Feed<*>>?) = size > MOST
    }
    private var owner = 0

    @Suppress("UNCHECKED_CAST")
    fun <T> feed(account: Int, key: String, make: () -> Feed<T>): Feed<T> {
        if (account != owner) { feeds.clear(); owner = account }
        return feeds.getOrPut(key, make) as Feed<T>
    }

    @Suppress("UNCHECKED_CAST")
    val likes: Feed<Track>? get() = if (owner == account()) feeds["likes"] as Feed<Track>? else null
}

/** The feed kept under [key], loaded once it is [wanted]. */
@Composable
internal fun <T> held(key: String, wanted: Boolean = true, make: () -> Feed<T>): Feed<T> {
    val who by Account.who.collectAsState()
    // The profile arrives after the sign-in; only the session says whether it is another account.
    val account = remember(who) { Held.account() }
    val feed = remember(key, account) { Held.feed(account, key, make) }
    LaunchedEffect(feed, wanted) { if (wanted) feed.load() }
    return feed
}

@Composable
internal fun homeFeed(mood: String, wanted: Boolean = true): Feed<Shelf> = held("home $mood", wanted) {
    Feed(after = { YouTube.moreHome(it).page() }) { YouTube.home(mood).page() }
}

private fun com.kaze.app.engine.MusicHome.page() = Page(shelves.filter { it.picks.isNotEmpty() }, next, moods)

@Composable
internal fun cardFeed(query: String, kind: String, wanted: Boolean = true): Feed<Card> = held("$kind $query", wanted) { Feed(Card::id) { Page(YouTube.cards(query, kind)) } }

/** Asks for the next page shortly before the end of the list is reached. */
@Composable
internal fun Endless(state: LazyListState, feed: Feed<*>) {
    LaunchedEffect(state, feed) {
        snapshotFlow {
            val seen = state.layoutInfo
            val last = seen.visibleItemsInfo.lastOrNull()?.index ?: -1
            if (last >= 0 && last >= seen.totalItemsCount - 4 && !feed.busy && !feed.moreBusy && feed.moreTrouble.isEmpty()) feed.next else ""
        }.collect { if (it.isNotEmpty()) feed.more() }
    }
}

/** Runs [act] when the open tab is pressed again. */
@Composable
internal fun OnTabAgain(act: suspend () -> Unit) {
    val seen = remember { intArrayOf(Nav.toTop) }
    val now by rememberUpdatedState(act)
    LaunchedEffect(Nav.toTop) { if (seen[0] != Nav.toTop) { seen[0] = Nav.toTop; now() } }
}

/** Waiting, trouble or nothing found, in place of the first page. */
internal fun LazyListScope.firstPage(feed: Feed<*>, nothing: String, note: String = "") {
    when {
        feed.loaded && feed.trouble.isNotEmpty() -> item("stale", "line") { TroubleLine("Could not refresh. ${feed.trouble}") { feed.load(true) } }
        feed.trouble.isNotEmpty() -> item("trouble", "notice") { Notice("This did not load", feed.trouble, "Try again") { feed.load(true) } }
        feed.empty -> item("empty", "notice") { Notice(nothing, note) }
        !feed.loaded -> item("first wait", "waiting") { Waiting() }
    }
}

/** The end of a list that has more to come. */
internal fun LazyListScope.morePages(feed: Feed<*>) {
    when {
        feed.moreTrouble.isNotEmpty() -> item("more trouble", "line") { TroubleLine(feed.moreTrouble) { feed.more() } }
        feed.loaded && feed.next.isNotEmpty() -> item("more", "waiting") { Waiting() }
    }
}

@Composable
internal fun TroubleLine(text: String, again: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = Type.Body, color = Ink.Dim)
        TextButton(again) { Text("Try again", style = Type.Label, color = Ink.Bright) }
    }
}
