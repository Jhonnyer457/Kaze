package com.kaze.app.play

import com.kaze.app.engine.Stream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * The first seconds of the Shorts that come next, kept in memory so a swipe shows them at once.
 * The player cannot do this itself: a Short repeats, so for the player the next one is the same one.
 */
object Heads {
    private const val MOST = 6
    private const val LONGEST = 900_000L
    private val workers = Executors.newFixedThreadPool(2)
    private class Head(val url: String, val bytes: ByteArray)
    private val heads = object : LinkedHashMap<String, Head>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Head>) = size > MOST * 2
    }
    @Volatile private var wanted = emptyList<String>()
    private val busy = HashSet<String>()

    /** The most urgent first. What is no longer listed is not begun any more. */
    fun want(ids: List<String>) {
        wanted = ids
        for (id in ids) {
            if (!synchronized(busy) { busy.add(id) }) continue
            workers.execute { try { if (id in wanted) runCatching { fetch(id) } } finally { synchronized(busy) { busy.remove(id) } } }
        }
    }

    /** What is held of this very stream; another quality of the same Short does not count. */
    internal fun of(place: String, stream: Stream): ByteArray? = synchronized(heads) { heads[place]?.takeIf { it.url == stream.url }?.bytes }

    fun clear() { wanted = emptyList(); synchronized(heads) { heads.clear() } }

    private fun fetch(id: String) {
        val film = Reels.film(id)
        if (film.live.isNotEmpty() || film.ended) return
        take("heard/$id", film.sound, 64_000)
        if (id in wanted) take("picture/$id", film.picture, (film.picture.bitrate / 8 * 2).coerceIn(200_000, LONGEST))
    }

    private fun take(place: String, s: Stream, size: Long) {
        if (s.url.isEmpty() || of(place, s) != null) return
        val http = URL(s.url).openConnection() as HttpURLConnection
        http.connectTimeout = 5_000; http.readTimeout = 5_000
        http.setRequestProperty("User-Agent", s.userAgent)
        http.setRequestProperty("Range", "bytes=0-${size - 1}")
        if (http.responseCode != 206) { http.disconnect(); return }
        val bytes = http.inputStream.use { it.readBytes() }
        synchronized(heads) { heads[place] = Head(s.url, bytes) }
    }
}
