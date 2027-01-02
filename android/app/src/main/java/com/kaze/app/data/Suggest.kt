package com.kaze.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** What others search for that starts like the words typed so far. Asked apart from the engine and without the account, so typing never holds up a video. */
object Suggest {
    private const val PLACE = "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&oe=utf-8&q="
    private val known = object : LinkedHashMap<String, List<String>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, List<String>>) = size > 60
    }

    fun held(text: String): List<String>? = synchronized(known) { known[text.lowercase()] }

    /** Nothing when YouTube cannot be reached: a search works without them. */
    suspend fun of(text: String): List<String>? = held(text) ?: withContext(Dispatchers.IO) {
        try {
            val all = JSONArray(read(PLACE + URLEncoder.encode(text, "UTF-8"))).getJSONArray(1)
            List(all.length()) { all.getString(it) }.also { synchronized(known) { known[text.lowercase()] = it } }
        } catch (stop: CancellationException) { throw stop } catch (_: Exception) { null }
    }

    private fun read(place: String): String {
        val line = URL(place).openConnection() as HttpURLConnection
        line.connectTimeout = 5000; line.readTimeout = 5000
        line.setRequestProperty("User-Agent", "Mozilla/5.0")
        try { return line.inputStream.use { String(it.readBytes()) } } finally { line.disconnect() }
    }
}
