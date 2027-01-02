package com.kaze.app.engine

import org.json.JSONArray
import org.json.JSONObject

enum class VideoKind { Video, Short, Channel, List }

data class Video(
    val id: String, val kind: VideoKind = VideoKind.Video, val title: String = "", val by: String = "", val byId: String = "",
    val face: String = "", val facts: String = "", val length: String = "", val about: String = "", val art: String = "", val live: Boolean = false,
) {
    /** What [length] says, "1:02:03", in milliseconds; 0 when it says nothing. */
    val lastsMs: Long get() = length.split(":").map { it.trim().toLongOrNull() ?: return 0 }.fold(0L) { sum, n -> sum * 60 + n } * 1000
    val still: String get() = (art.ifEmpty { id }).let { if (it.isAddress) it else "https://i.ytimg.com/vi/$it/hq720.jpg" }
}

/** A whole address, not only the id of a video whose picture is meant. */
internal val String.isAddress get() = startsWith("http") || startsWith("file:")

data class VideoFeed(val items: List<Video> = emptyList(), val next: String = "")
data class Tab(val name: String, val params: String)
data class Head(val id: String = "", val name: String = "", val face: String = "", val banner: String = "", val facts: String = "", val about: String = "", val tabs: List<Tab> = emptyList())
data class Watch(val video: Video, val views: String, val `when`: String, val likes: String, val fans: String, val talk: String, val ahead: VideoFeed)
data class Remark(val id: String, val by: String, val face: String, val text: String, val `when`: String, val likes: String, val pinned: String, val maker: Boolean, val loved: Boolean, val replies: String, val thread: String)
data class TalkOrder(val name: String, val token: String, val on: Boolean)
data class Talk(val remarks: List<Remark> = emptyList(), val next: String = "", val count: String = "", val orders: List<TalkOrder> = emptyList())
data class CaptionTrack(val name: String, val lang: String, val made: Boolean, val url: String)
data class Cue(val atMs: Long, val endMs: Long, val text: String)

data class Track(val id: String, val title: String = "", val artist: String = "", val album: String = "", val durationMs: Long = 0, val cover: String = "") {
    /** The same cover at another size in pixels, where Google's image host allows it. */
    fun coverAt(px: Int): String = sized(cover, px)
}
data class Card(val id: String, val title: String = "", val by: String = "", val cover: String = "") {
    val isArtist: Boolean get() = id.startsWith("UC")
    fun coverAt(px: Int): String = sized(cover, px)
}
sealed interface Pick {
    data class Song(val track: Track) : Pick
    data class Of(val card: Card) : Pick
}
enum class Shape { Cards, Songs, Dial }
data class Shelf(val title: String, val note: String, val shape: Shape, val picks: List<Pick>)
data class Mood(val name: String, val key: String)
data class MusicHome(val shelves: List<Shelf> = emptyList(), val moods: List<Mood> = emptyList(), val next: String = "")
data class Songs(val tracks: List<Track> = emptyList(), val next: String = "")
data class LyricLine(val atMs: Long, val text: String)
data class Lyrics(val text: String, val lines: List<LyricLine>, val source: String)
data class Profile(val name: String = "", val handle: String = "", val photo: String = "")

data class Stream(val url: String, val userAgent: String, val mime: String, val bitrate: Long, val durationMs: Long, val expiresInS: Long)
data class Film(val picture: Stream, val sound: Stream, val width: Int, val height: Int, val fps: Int, val heights: List<Int>, val live: String = "", val ended: Boolean = false)

private val size = Regex("=w\\d+-h\\d+")
internal fun sized(url: String, px: Int): String = url.replace(size, "=w$px-h$px")

internal fun <T> JSONArray?.read(one: (JSONObject) -> T): List<T> = if (this == null) emptyList() else List(length()) { one(getJSONObject(it)) }
private fun JSONObject.s(key: String): String = optString(key, "")

internal fun JSONObject.video() = Video(
    s("id"), VideoKind.entries.firstOrNull { it.name == s("kind") } ?: VideoKind.Video, s("title"), s("by"), s("by_id"),
    s("face"), s("facts"), s("length"), s("about"), s("art"), optBoolean("live"),
)
internal fun JSONObject.feed() = VideoFeed(optJSONArray("items").read { it.video() }, s("next"))
internal fun JSONObject.head() = Head(s("id"), s("name"), s("face"), s("banner"), s("facts"), s("about"), optJSONArray("tabs").read { Tab(it.s("name"), it.s("params")) })
internal fun JSONObject.watch() = Watch(getJSONObject("video").video(), s("views"), s("when"), s("likes"), s("fans"), s("talk"), getJSONObject("ahead").feed())
internal fun JSONObject.talk() = Talk(
    optJSONArray("remarks").read { Remark(it.s("id"), it.s("by"), it.s("face"), it.s("text"), it.s("when"), it.s("likes"), it.s("pinned"), it.optBoolean("maker"), it.optBoolean("loved"), it.s("replies"), it.s("thread")) },
    s("next"), s("count"), optJSONArray("orders").read { TalkOrder(it.s("name"), it.s("token"), it.optBoolean("on")) },
)
internal fun JSONObject.track() = Track(s("id"), s("title"), s("artist"), s("album").takeUnless { it.endsWith(" plays") }.orEmpty(), optLong("duration_ms"), s("cover_url"))
internal fun JSONObject.card() = Card(s("id"), s("title"), s("by"), s("cover_url"))
private fun JSONObject.pick(): Pick = optJSONObject("Song")?.let { Pick.Song(it.getJSONObject("0").track()) } ?: Pick.Of(getJSONObject("Card").getJSONObject("0").card())
internal fun JSONObject.musicHome() = MusicHome(
    optJSONArray("shelves").read { Shelf(it.s("title"), it.s("note"), Shape.entries.firstOrNull { x -> x.name == it.s("shape") } ?: Shape.Cards, it.optJSONArray("picks").read { p -> p.pick() }) },
    optJSONArray("moods").read { Mood(it.s("name"), it.s("key")) }, s("next"),
)
internal fun JSONObject.songs() = Songs(optJSONArray("tracks").read { it.track() }, s("next"))
internal fun JSONObject.lyrics() = Lyrics(s("text"), optJSONArray("lines").read { LyricLine(it.optLong("at_ms"), it.s("text")) }, s("source"))
internal fun JSONObject.profile() = Profile(s("name"), s("handle"), s("photo_url"))
internal fun JSONObject.stream() = Stream(s("url"), s("user_agent"), s("mime"), optLong("bitrate"), optLong("duration_ms"), optLong("expires_at_s"))
internal fun JSONObject.film() = Film(
    getJSONObject("picture").stream(), getJSONObject("sound").stream(), optInt("width"), optInt("height"), optInt("fps"),
    optJSONArray("heights").let { a -> if (a == null) emptyList() else List(a.length()) { a.getInt(it) } }, s("live"), optBoolean("ended"),
)
