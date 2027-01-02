package com.kaze.app.play

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import com.kaze.app.engine.Film
import com.kaze.app.engine.Stream
import com.kaze.app.engine.Trouble
import java.io.IOException
import java.util.Locale
import kotlin.math.ceil

/**
 * A stream that has just ended is not a file yet: YouTube keeps it as numbered pieces of a few seconds, and its own list leaves out
 * all but the last hours. This writes a list of every piece, bt://over/ID/all.m3u8, and fetches bt://over/ID/picture/7.mp4 and the like.
 */
@OptIn(UnstableApi::class)
internal class Pieces private constructor(private val over: Over) : DataSource {
    class Factory(id: String, film: Film) : DataSource.Factory {
        private val over = Over(id, film)
        override fun createDataSource(): DataSource = Pieces(over)
    }

    /** What all readers of one stream share. */
    private class Over(val id: String, @Volatile var film: Film) {
        private class Reach(val last: Long, val ms: Long)
        private val reach by lazy { measure() }

        fun stream(kind: String): Stream = if (kind == "heard") film.sound else film.picture

        /** New addresses after [old] was refused, unless another reader has already got them. */
        @Synchronized fun renew(kind: String, old: Stream) {
            if (stream(kind).url != old.url) return
            Reels.refused(id)
            val found = try { Reels.film(id) } catch (e: Trouble) { throw IOException(e.message, e) }
            // By now it may be a file like any other, which the player finds when it starts again.
            if (!found.ended) Trouble("YouTube has just put this stream together. Try again").let { throw IOException(it.message, it) }
            film = found
        }

        /** Every piece names the last one and when it starts. Asked without a number, YouTube may keep us waiting. */
        private fun measure(): Reach {
            var last: IOException? = null
            repeat(3) {
                for (s in listOf(film.picture, film.sound)) if (s.url.isNotEmpty()) {
                    val http = web()
                    try {
                        http.open(DataSpec.Builder().setUri("${s.url}&sq=0").setPosition(0).setLength(2).setHttpRequestHeaders(mapOf("User-Agent" to s.userAgent)).build())
                        fun told(name: String) = http.responseHeaders.entries.firstOrNull { name.equals(it.key, true) }?.value?.firstOrNull()?.toLongOrNull() ?: 0
                        val n = told("X-Head-Seqnum"); val ms = told("X-Head-Time-Millis")
                        if (n > 0 && ms > 0) return Reach(n, ms)
                    } catch (e: IOException) { last = e } finally { http.close() }
                }
            }
            throw last ?: Trouble("YouTube is still preparing this. Try again later").let { IOException(it.message, it) }
        }

        fun all(): String = buildString {
            val p = film.picture
            append("#EXTM3U\n")
            if (film.sound.url.isNotEmpty()) append("#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"heard\",NAME=\"Sound\",DEFAULT=YES,AUTOSELECT=YES,URI=\"heard.m3u8\"\n")
            val codecs = listOf(p, film.sound).map { it.mime.substringAfter("codecs=\"", "").substringBefore('"') }.filter { it.isNotEmpty() }.joinToString(",")
            append("#EXT-X-STREAM-INF:BANDWIDTH=${(p.bitrate + film.sound.bitrate).coerceAtLeast(1)},CODECS=\"$codecs\",RESOLUTION=${film.width}x${film.height}")
            if (film.sound.url.isNotEmpty()) append(",AUDIO=\"heard\"")
            append("\npicture.m3u8\n")
        }

        fun list(kind: String): String = buildString {
            val each = reach.ms / 1000.0 / reach.last
            val long = String.format(Locale.US, "#EXTINF:%.6f,\n", each)
            append("#EXTM3U\n#EXT-X-VERSION:7\n#EXT-X-PLAYLIST-TYPE:VOD\n#EXT-X-INDEPENDENT-SEGMENTS\n#EXT-X-TARGETDURATION:${ceil(each).toInt()}\n#EXT-X-MEDIA-SEQUENCE:0\n")
            for (n in 0..reach.last) append(long).append(kind).append('/').append(n).append(".mp4\n")
            append("#EXT-X-ENDLIST\n")
        }
    }

    private val http = web()
    private var from: DataSource? = null
    private var uri: Uri? = null

    override fun addTransferListener(listener: TransferListener) { http.addTransferListener(listener) }
    override fun getUri(): Uri? = uri

    override fun open(spec: DataSpec): Long {
        uri = spec.uri
        val path = spec.uri.pathSegments.drop(1)
        val text = when (path) { listOf("all.m3u8") -> over.all(); listOf("picture.m3u8") -> over.list("picture"); listOf("heard.m3u8") -> over.list("heard"); else -> null }
        if (text != null) return ByteArrayDataSource(text.toByteArray()).also { from = it }.open(spec)
        return piece(path[0], path[1].removeSuffix(".mp4").toLong(), spec)
    }

    private fun piece(kind: String, n: Long, spec: DataSpec): Long {
        from = http
        for (tried in 0..1) {
            val s = over.stream(kind)
            try {
                return http.open(DataSpec.Builder().setUri("${s.url}&sq=$n").setPosition(spec.position).setLength(spec.length).setHttpRequestHeaders(mapOf("User-Agent" to s.userAgent)).build())
            } catch (e: HttpDataSource.InvalidResponseCodeException) {
                http.close()
                if (tried == 1 || e.responseCode !in listOf(403, 404, 410)) throw e
                over.renew(kind, s)
            }
        }
        throw IOException("no piece $n")
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = from?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
    override fun close() { from?.close(); from = null }

    companion object {
        fun start(id: String): Uri = Uri.parse("bt://over/$id/all.m3u8")
        private fun web(): HttpDataSource = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(false).setConnectTimeoutMs(5_000).setReadTimeoutMs(5_000).createDataSource()
    }
}
