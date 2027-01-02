package com.kaze.app.play

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.kaze.app.data.Side
import com.kaze.app.engine.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class Step { Waiting, Loading, Done, Failed }

/** A video or a song kept on this phone, or on its way here. */
data class Saved(
    val side: Side, val id: String, val title: String, val by: String, val byId: String = "", val album: String = "", val art: String = "", val durationMs: Long = 0,
    val tallest: Int = 0, val height: Int = 0, val step: Step = Step.Waiting, val got: Long = 0, val size: Long = 0, val trouble: String = "",
    /** Names the streams the files hold, so a load goes on only with the very same ones. */
    val streams: String = "",
    /** Asked for by itself, not only as part of a playlist. */
    val own: Boolean = true,
) {
    val key get() = (if (side == Side.Music) "song-" else "video-") + id
    val part get() = if (size > 0) (got.toFloat() / size).coerceIn(0f, 1f) else 0f
    val cover get() = Saves.file(this, "art").let { if (it.exists()) Uri.fromFile(it).toString() else art }
    val video get() = Video(id, title = title, by = by, byId = byId, art = cover)
    val track get() = Track(id, title, by, album, durationMs, cover)
}

/** A playlist or album kept on this phone: its name, and what is in it, in its order. */
data class Pack(val side: Side, val id: String, val title: String, val by: String, val holds: List<String>)

/** Everything downloaded. Files lie in the app's own folder: picture and sound of a video apart, as YouTube serves them. */
object Saves {
    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val allNow = MutableStateFlow(emptyList<Saved>())
    /** The newest first. */
    val all: StateFlow<List<Saved>> = allNow
    private val packsNow = MutableStateFlow(emptyList<Pack>())
    /** The newest first. Something may lie in several, and is on the phone only once. */
    val packs: StateFlow<List<Pack>> = packsNow
    private lateinit var app: Context
    private lateinit var packList: File
    private lateinit var list: File
    private lateinit var folder: File

    fun open(context: Context) {
        app = context.applicationContext
        list = File(app.filesDir, "saved.json")
        packList = File(app.filesDir, "packs.json")
        folder = File(app.filesDir, "saved").apply { mkdirs() }
        packsNow.value = runCatching { JSONArray(packList.readText()) }.getOrNull().read { it.pack() }
        val held = runCatching { JSONArray(list.readText()) }.getOrNull().read { it.saved() }
        // What was under way when the app ended waits for its turn again.
        allNow.value = held.map { if (it.step == Step.Loading) it.copy(step = Step.Waiting) else it }
    }

    fun file(s: Saved, part: String) = File(folder, "${s.key}.$part")
    fun find(side: Side, id: String): Saved? = allNow.value.firstOrNull { it.side == side && it.id == id }
    fun ready(side: Side, id: String): Saved? = find(side, id)?.takeIf { it.step == Step.Done }
    val room: Long get() = folder.usableSpace

    private fun Video.saved(tallest: Int) = Saved(Side.Tube, id, title, by, byId, art = still, durationMs = lastsMs, tallest = tallest)
    private fun Track.saved() = Saved(Side.Music, id, title, artist, album = album, art = coverAt(720), durationMs = durationMs)
    fun video(v: Video, tallest: Int) = add(listOf(v.saved(tallest)))
    fun songs(some: List<Track>) = add(some.map { it.saved() })

    fun videoPack(id: String, title: String, by: String, all: List<Video>, tallest: Int) = pack(Pack(Side.Tube, id, title, by, emptyList()), all.map { it.saved(tallest) })
    fun songPack(id: String, title: String, by: String, all: List<Track>) = pack(Pack(Side.Music, id, title, by, emptyList()), all.map { it.saved() })

    /** Keeps the list and loads what is not here yet. What was here before stays as it is. */
    private fun pack(p: Pack, all: List<Saved>): Int {
        val holds = all.map { it.id }.filter { it.isNotEmpty() }.distinct()
        if (holds.isEmpty()) return 0
        packsNow.update { old -> listOf(p.copy(holds = holds)) + old.filter { it.side != p.side || it.id != p.id } }
        keep()
        return add(all.map { it.copy(own = false) })
    }

    fun findPack(side: Side, id: String) = packsNow.value.firstOrNull { it.side == side && it.id == id }

    /** Removes a list with everything that is on the phone only for it. */
    fun dropPack(p: Pack) {
        packsNow.update { all -> all.filter { it.side != p.side || it.id != p.id } }
        val others = packsNow.value.filter { it.side == p.side }.flatMapTo(HashSet()) { it.holds }
        val holds = p.holds.toHashSet()
        dropAll(allNow.value.filter { it.side == p.side && !it.own && it.id in holds && it.id !in others })
    }

    /** Gives back how many are new. The first of them loads first. */
    private fun add(some: List<Saved>): Int {
        val here = allNow.value.mapTo(HashSet()) { it.key }
        val fresh = some.distinctBy { it.key }.filter { it.id.isNotEmpty() && it.key !in here }
        if (fresh.isEmpty()) return 0
        allNow.update { fresh.reversed() + it }
        keep(); begin()
        return fresh.size
    }

    fun again(s: Saved) { change(s.key) { it.copy(step = Step.Waiting, trouble = "") }; keep(); begin() }

    /** Everything in [some] that failed waits for its turn once more. */
    fun againAll(some: List<Saved>) {
        val keys = some.filter { it.step == Step.Failed }.mapTo(HashSet()) { it.key }
        allNow.update { all -> all.map { if (it.key in keys) it.copy(step = Step.Waiting, trouble = "") else it } }
        keep(); begin()
    }

    /** Also takes it out of the playlists it lies in. */
    fun drop(s: Saved) {
        packsNow.update { all -> all.map { if (it.side == s.side && s.id in it.holds) it.copy(holds = it.holds - s.id) else it }.filter { it.holds.isNotEmpty() } }
        dropAll(listOf(s))
    }

    private fun dropAll(some: List<Saved>) {
        val keys = some.mapTo(HashSet()) { it.key }
        allNow.update { all -> all.filter { it.key !in keys } }
        keep()
        writer.launch { for (s in some) for (part in listOf("picture", "heard", "sound", "art")) if (find(s.side, s.id) == null) file(s, part).delete() }
    }

    /** Goes on with what waits. Only while the app is in sight, as Android demands. */
    fun begin() {
        if (allNow.value.any { it.step == Step.Waiting }) runCatching { app.startForegroundService(Intent(app, SaveService::class.java)) }
    }

    internal fun change(key: String, to: (Saved) -> Saved) = allNow.update { all -> all.map { if (it.key == key) to(it) else it } }

    internal fun keep() {
        writer.launch {
            write(list, JSONArray(allNow.value.map { it.json() }))
            write(packList, JSONArray(packsNow.value.map { it.json() }))
        }
    }

    private fun write(to: File, all: JSONArray) {
        val fresh = File(to.path + ".new")
        fresh.writeText(all.toString())
        fresh.renameTo(to)
    }

    private fun Pack.json() = JSONObject().put("side", side.name).put("id", id).put("title", title).put("by", by).put("holds", JSONArray(holds))
    private fun JSONObject.pack() = Pack(
        if (optString("side") == Side.Music.name) Side.Music else Side.Tube, optString("id"), optString("title"), optString("by"),
        optJSONArray("holds").let { a -> List(a?.length() ?: 0) { a!!.optString(it) } },
    )

    private fun Saved.json() = JSONObject().put("side", side.name).put("id", id).put("title", title).put("by", by).put("by_id", byId).put("album", album).put("art", art).put("ms", durationMs)
        .put("tallest", tallest).put("height", height).put("step", step.name).put("got", got).put("size", size).put("trouble", trouble).put("streams", streams).put("own", own)

    private fun JSONObject.saved() = Saved(
        if (optString("side") == Side.Music.name) Side.Music else Side.Tube, optString("id"), optString("title"), optString("by"), optString("by_id"), optString("album"), optString("art"), optLong("ms"),
        optInt("tallest"), optInt("height"), Step.entries.firstOrNull { it.name == optString("step") } ?: Step.Failed, optLong("got"), optLong("size"), optString("trouble"), optString("streams"), optBoolean("own", true),
    )
}
