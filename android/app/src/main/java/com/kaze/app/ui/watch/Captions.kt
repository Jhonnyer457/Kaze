package com.kaze.app.ui.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaze.app.data.YouTube
import com.kaze.app.engine.CaptionTrack
import com.kaze.app.engine.Cue
import com.kaze.app.ui.Type
import java.util.Locale

/** The language last chosen, which the next video starts with; null is off. */
private object Wanted { var lang: String? = null }

/** The captions of one video. */
@Stable
internal class Captions(private val id: String) {
    /** Null until asked for. */
    var tracks by mutableStateOf<List<CaptionTrack>?>(null); private set
    var chosen by mutableStateOf<CaptionTrack?>(null); private set
    var cues by mutableStateOf(emptyList<Cue>()); private set
    var trouble by mutableStateOf(""); private set

    suspend fun find() {
        if (tracks != null) return
        trouble = ""
        tracks = attempt({ trouble = it }) { YouTube.captions(id) }
    }

    suspend fun choose(track: CaptionTrack?) {
        Wanted.lang = track?.lang
        chosen = track
        cues = emptyList()
        if (track == null) return
        trouble = ""
        val got = attempt({ trouble = it }) { YouTube.cues(track) }
        if (chosen != track) return
        if (got == null) chosen = null else cues = got
    }

    /** Turns them on in the last language, the phone's, or the first there is. */
    suspend fun turnOn() {
        find()
        val all = tracks.orEmpty()
        val langs = listOfNotNull(Wanted.lang, Locale.getDefault().language)
        val best = langs.firstNotNullOfOrNull { l -> all.filter { it.lang.substringBefore('-') == l.substringBefore('-') }.minByOrNull { it.made } } ?: all.firstOrNull()
        if (best != null) choose(best) else if (trouble.isEmpty()) trouble = "This video has no captions"
    }

    /** Carries captions over from the video before, quietly. */
    suspend fun carryOver() {
        val lang = Wanted.lang ?: return
        if (chosen != null) return
        find()
        tracks.orEmpty().filter { it.lang == lang }.minByOrNull { it.made }?.let { choose(it) }
    }
}

@Composable
internal fun CueLines(captions: Captions, place: Place, big: Boolean, modifier: Modifier = Modifier) {
    val cues = captions.cues
    if (cues.isEmpty()) return
    val line by remember(cues) { derivedStateOf { val t = place.at; cues.lastOrNull { t >= it.atMs && t < it.endMs }?.text.orEmpty() } }
    if (line.isBlank()) return
    val size = if (big) 18.sp else 14.sp
    Text(
        line, modifier.background(Color.Black.copy(alpha = 0.76f), RoundedCornerShape(4.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
        style = Type.Label.copy(fontSize = size, lineHeight = size * 1.3f), color = Color.White, textAlign = TextAlign.Center,
    )
}
