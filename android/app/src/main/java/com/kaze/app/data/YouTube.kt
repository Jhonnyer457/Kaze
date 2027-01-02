package com.kaze.app.data

import com.kaze.app.engine.*
import org.json.JSONArray
import org.json.JSONObject

/** Every request the screens can make. All of them suspend and throw [Trouble] with words fit to show. */
object YouTube {
    const val ONLY_VIDEOS = "EgIQAQ%3D%3D"
    const val THIS_WEEK = "EgQIAxAB"
    const val VIDEOS_TAB = "EgZ2aWRlb3PyBgQKAjoA"

    private fun mine(vararg more: Pair<String, Any>): Map<String, Any> = mapOf("cookie" to Account.cookie) + more
    private suspend fun obj(op: String, vararg more: Pair<String, Any>) = Engine.ask(op, mine(*more)) as JSONObject
    private suspend fun list(op: String, vararg more: Pair<String, Any>) = Engine.ask(op, mine(*more)) as JSONArray

    suspend fun videos(query: String, params: String = ""): VideoFeed = obj("tube_search", "text" to query, "params" to params).feed()
    suspend fun moreVideos(next: String): VideoFeed = obj("tube_more", "next" to next).feed()
    /** Shorts without end: each answer brings some and the way to more. */
    suspend fun shorts(next: String = ""): VideoFeed = obj("tube_shorts", "next" to next).feed()
    /** A channel (UC…), a playlist (VL…) or an own page: FEwhat_to_watch, FEsubscriptions, FEhistory, VLLL (liked), VLWL (watch later). */
    suspend fun page(id: String, params: String = ""): Pair<Head, VideoFeed> = obj("tube_page", "id" to id, "params" to params).let { it.getJSONObject("head").head() to it.getJSONObject("feed").feed() }
    /** Signed in: own playlists and channels, as items of kind List and Channel. */
    suspend fun guide(): VideoFeed = obj("tube_guide").feed()
    suspend fun watch(id: String): Watch = obj("tube_watch", "id" to id).watch()
    suspend fun talk(token: String): Talk = obj("tube_talk", "next" to token).talk()
    suspend fun follow(channel: String, on: Boolean) { Engine.ask("tube_follow", mine("id" to channel, "on" to on)) }
    suspend fun captions(id: String): List<CaptionTrack> = list("tracks", "id" to id).read { CaptionTrack(it.optString("name"), it.optString("lang"), it.optBoolean("made"), it.optString("url")) }
    suspend fun cues(track: CaptionTrack): List<Cue> = list("cues", "id" to track.url).read { Cue(it.optLong("at_ms"), it.optLong("end_ms"), it.optString("text")) }

    suspend fun home(mood: String = ""): MusicHome = obj("home", "text" to mood).musicHome()
    suspend fun moreHome(next: String): MusicHome = obj("home_more", "next" to next).musicHome()
    suspend fun songs(query: String): List<Track> = list("songs", "text" to query).read { it.track() }
    /** [kind] is artists, albums or playlists. */
    suspend fun cards(query: String, kind: String): List<Card> = list("cards", "text" to query, "params" to kind).read { it.card() }
    /** The songs of a playlist, album, mix or artist card. */
    suspend fun mix(id: String): Songs = obj("mix", "id" to id).songs()
    suspend fun moreMix(next: String): Songs = obj("mix_more", "next" to next).songs()
    /** Songs like this one, which becomes the queue after a single song. */
    suspend fun radio(id: String): List<Track> = obj("mix", "id" to "RDAMVM$id").songs().tracks
    suspend fun lyrics(id: String): Lyrics = obj("lyrics", "id" to id).lyrics()
    suspend fun library(): List<Card> = list("library").read { it.card() }
    suspend fun likes(next: String = ""): Songs = obj("likes", "next" to next).songs()
    suspend fun rate(id: String, liked: Boolean) { Engine.ask("rate", mine("id" to id, "on" to liked)) }
    suspend fun profile(): Profile = obj("profile").profile()
}
