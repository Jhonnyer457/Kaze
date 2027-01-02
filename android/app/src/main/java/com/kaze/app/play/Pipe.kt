package com.kaze.app.play

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import com.kaze.app.data.Settings
import com.kaze.app.engine.Engine
import com.kaze.app.engine.Film
import com.kaze.app.engine.Stream
import com.kaze.app.engine.Trouble
import com.kaze.app.engine.film
import com.kaze.app.engine.stream
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** Finds stream addresses when the player needs them and remembers them until YouTube lets them expire. */
object Reels {
    private class Held<T>(val it: T, val untilMs: Long)
    private val films = ConcurrentHashMap<String, Held<Film>>()
    private val sounds = ConcurrentHashMap<String, Held<Stream>>()
    private val refused: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val locks = ConcurrentHashMap<String, Any>()
    private lateinit var prefs: SharedPreferences
    /** YouTube's pass for someone not signed in. Kept, so the first video after a start is found sooner. */
    @Volatile private var guest = ""

    fun open(context: Context) {
        prefs = context.getSharedPreferences("reels", Context.MODE_PRIVATE)
        guest = prefs.getString("guest", "").orEmpty()
    }

    private fun keep(pass: String) { if (pass != guest) { guest = pass; prefs.edit().putString("guest", pass).apply() } }

    fun filmNow(id: String): Film? = films[id]?.it

    fun film(id: String): Film = held(films, id) {
        val got = Engine.askNow("film", mapOf("id" to id, "guest" to guest, "params" to way(id), "tallest" to Settings.tallest.value)) as JSONObject
        keep(got.optString("guest"))
        got.getJSONObject("film").film().let { it to it.picture.expiresInS }
    }

    fun sound(id: String): Stream = held(sounds, id) {
        val got = Engine.askNow("sound", mapOf("id" to id, "guest" to guest, "params" to way(id))) as JSONObject
        keep(got.optString("guest"))
        got.getJSONObject("stream").stream().let { it to it.expiresInS }
    }

    /** Asked anew for a download, which may want another height than the one that plays. */
    internal fun fresh(id: String, tallest: Int, careful: Boolean): Film {
        val got = Engine.askNow("film", mapOf("id" to id, "guest" to guest, "params" to if (careful) "" else "quick", "tallest" to tallest)) as JSONObject
        keep(got.optString("guest"))
        return got.getJSONObject("film").film()
    }

    internal fun freshSound(id: String, careful: Boolean): Stream {
        val got = Engine.askNow("sound", mapOf("id" to id, "guest" to guest, "params" to if (careful) "" else "quick")) as JSONObject
        keep(got.optString("guest"))
        return got.getJSONObject("stream").stream()
    }

    /** The quick way trusts YouTube's answer; after a refusal the engine tests the streams, with a new pass if it must. */
    private fun way(id: String) = if (refused.remove(id)) "" else "quick"

    fun refused(id: String) { refused.add(id); forget(id) }

    fun forget(id: String) { films.remove(id); sounds.remove(id) }

    private fun <T> held(all: ConcurrentHashMap<String, Held<T>>, id: String, find: () -> Pair<T, Long>): T = synchronized(locks.getOrPut(id) { Any() }) {
        val now = System.currentTimeMillis()
        all[id]?.takeIf { it.untilMs > now }?.let { return it.it }
        val (found, forS) = find()
        all[id] = Held(found, now + (forS.coerceIn(120, 21_540) - 60) * 1000)
        found
    }
}

/** Reads bt://picture/ID, bt://heard/ID (a video's sound) and bt://sound/ID (a song) in pieces, which keeps YouTube from slowing the stream down. */
class Pipe(private val http: HttpDataSource) : DataSource {
    class Factory : DataSource.Factory {
        private val inner = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(false).setConnectTimeoutMs(5_000).setReadTimeoutMs(5_000)
        override fun createDataSource(): DataSource = Pipe(inner.createDataSource())
    }

    private var uri: Uri? = null
    private var at = 0L
    private var end = 0L
    private var open = false
    /** The beginning, when it was fetched ahead. */
    private var head: ByteArray? = null

    override fun addTransferListener(listener: TransferListener) = http.addTransferListener(listener)
    override fun getUri(): Uri? = uri

    private fun stream(): Stream {
        val u = uri ?: throw IOException("nothing to open")
        val id = u.lastPathSegment.orEmpty()
        return try {
            when (u.host) { "picture" -> Reels.film(id).picture; "heard" -> Reels.film(id).sound; else -> Reels.sound(id) }
        } catch (e: Trouble) { throw IOException(e.message, e) }
    }

    override fun open(spec: DataSpec): Long {
        uri = spec.uri
        at = spec.position
        val s = stream()
        val whole = Uri.parse(s.url).getQueryParameter("clen")?.toLongOrNull()
        if (whole == null) Trouble("YouTube is still preparing this. Try again later").let { throw IOException(it.message, it) }
        end = if (spec.length != C.LENGTH_UNSET.toLong()) at + spec.length else whole
        head = Heads.of("${spec.uri.host}/${spec.uri.lastPathSegment}", s)?.takeIf { at < it.size }
        if (head == null) piece()
        return if (end == Long.MAX_VALUE) C.LENGTH_UNSET.toLong() else end - at
    }

    private fun piece() {
        for (tried in 0..1) {
            val s = stream()
            val length = if (end == Long.MAX_VALUE) C.LENGTH_UNSET.toLong() else minOf(PIECE, end - at)
            try {
                http.open(DataSpec.Builder().setUri(s.url).setPosition(at).setLength(length).setHttpRequestHeaders(mapOf("User-Agent" to s.userAgent)).build())
                open = true
                return
            } catch (e: HttpDataSource.InvalidResponseCodeException) {
                http.close()
                if (tried == 1 || e.responseCode !in listOf(403, 404, 410)) throw e
                Reels.refused(uri?.lastPathSegment.orEmpty())
            }
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        head?.let { h ->
            val n = minOf(length.toLong(), h.size - at, end - at).toInt()
            if (n > 0) { h.copyInto(buffer, offset, at.toInt(), at.toInt() + n); at += n; return n }
            head = null
        }
        while (at < end) {
            if (!open) piece()
            val n = http.read(buffer, offset, length)
            if (n > 0) { at += n; return n }
            http.close(); open = false
            if (end == Long.MAX_VALUE) return C.RESULT_END_OF_INPUT
        }
        return C.RESULT_END_OF_INPUT
    }

    override fun close() { head = null; if (open) { http.close(); open = false } }

    private companion object { const val PIECE = 1L shl 20 }
}
