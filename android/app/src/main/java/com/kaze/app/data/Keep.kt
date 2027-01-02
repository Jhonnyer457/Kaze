package com.kaze.app.data

import android.content.Context
import com.kaze.app.engine.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** What stays on this phone: history, and a guest's likes and subscriptions. */
object Keep {
    private const val MOST = 200
    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private lateinit var file: File

    private val watchedNow = MutableStateFlow(emptyList<Video>())
    private val likedVideosNow = MutableStateFlow(emptyList<Video>())
    private val followsNow = MutableStateFlow(emptyList<Video>())
    private val heardNow = MutableStateFlow(emptyList<Track>())
    private val likedSongsNow = MutableStateFlow(emptyList<Track>())
    val watched: StateFlow<List<Video>> = watchedNow
    val likedVideos: StateFlow<List<Video>> = likedVideosNow
    /** Channels, as videos of kind Channel. */
    val follows: StateFlow<List<Video>> = followsNow
    val heard: StateFlow<List<Track>> = heardNow
    val likedSongs: StateFlow<List<Track>> = likedSongsNow

    fun open(context: Context) {
        file = File(context.filesDir, "keep.json")
        val all = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return
        watchedNow.value = all.optJSONArray("watched").read { it.video() }
        likedVideosNow.value = all.optJSONArray("liked_videos").read { it.video() }
        followsNow.value = all.optJSONArray("follows").read { it.video() }
        heardNow.value = all.optJSONArray("heard").read { it.track() }
        likedSongsNow.value = all.optJSONArray("liked_songs").read { it.track() }
    }

    fun sawVideo(v: Video) { watchedNow.value = (listOf(v) + watchedNow.value.filter { it.id != v.id }).take(MOST); save() }
    fun heardSong(t: Track) { heardNow.value = (listOf(t) + heardNow.value.filter { it.id != t.id }).take(MOST); save() }
    fun likeVideo(v: Video, on: Boolean) { likedVideosNow.value = likedVideosNow.value.filter { it.id != v.id }.let { if (on) listOf(v) + it else it }; save() }
    fun likeSong(t: Track, on: Boolean) { likedSongsNow.value = likedSongsNow.value.filter { it.id != t.id }.let { if (on) listOf(t) + it else it }; save() }
    fun follow(channel: Video, on: Boolean) { followsNow.value = followsNow.value.filter { it.id != channel.id }.let { if (on) listOf(channel) + it else it }; save() }
    fun clearHistory() { watchedNow.value = emptyList(); heardNow.value = emptyList(); save() }

    private fun save() {
        writer.launch {
            val all = JSONObject()
                .put("watched", videos(watchedNow.value)).put("liked_videos", videos(likedVideosNow.value)).put("follows", videos(followsNow.value))
                .put("heard", tracks(heardNow.value)).put("liked_songs", tracks(likedSongsNow.value)).toString()
            val fresh = File(file.path + ".new")
            fresh.writeText(all)
            fresh.renameTo(file)
        }
    }

    private fun videos(all: List<Video>) = JSONArray(all.map { JSONObject().put("id", it.id).put("kind", it.kind.name).put("title", it.title).put("by", it.by).put("by_id", it.byId).put("face", it.face).put("facts", it.facts).put("length", it.length).put("art", it.art) })
    private fun tracks(all: List<Track>) = JSONArray(all.map { JSONObject().put("id", it.id).put("title", it.title).put("artist", it.artist).put("album", it.album).put("duration_ms", it.durationMs).put("cover_url", it.cover) })
}
