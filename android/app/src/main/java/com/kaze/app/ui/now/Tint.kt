package com.kaze.app.ui.now

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import com.kaze.app.engine.Track
import com.kaze.app.ui.Ink
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val known = LruCache<String, Int>(64)

/** The cover's strongest colour, fading over from one song to the next. */
@Composable
internal fun coverTint(track: Track): State<Color> {
    val context = LocalContext.current
    val url = track.coverAt(60)
    var color by remember { mutableStateOf(known[url]?.let { Color(it) } ?: Ink.Dried) }
    LaunchedEffect(url) { color = vivid(context, url) }
    return animateColorAsState(color, tween(900), label = "tint")
}

private suspend fun vivid(context: Context, url: String): Color {
    known[url]?.let { return Color(it) }
    if (url.isEmpty()) return Ink.Dried
    val asked = ImageRequest.Builder(context).data(url).size(40).allowHardware(false).build()
    val got = SingletonImageLoader.get(context).execute(asked) as? SuccessResult ?: return Ink.Dried
    return withContext(Dispatchers.Default) { strongest(got.image.toBitmap()) }.also { known.put(url, it.toArgb()) }
}

/** Votes for one of 12 hues, where vivid and bright pixels count more, and answers with that hue's average. */
private fun strongest(cover: Bitmap): Color {
    val votes = FloatArray(12)
    val sums = FloatArray(36)
    val hsv = FloatArray(3)
    val stepX = (cover.width / 40).coerceAtLeast(1)
    val stepY = (cover.height / 40).coerceAtLeast(1)
    for (y in 0 until cover.height step stepY) for (x in 0 until cover.width step stepX) {
        val c = cover.getPixel(x, y)
        android.graphics.Color.colorToHSV(c, hsv)
        val vote = hsv[1] * hsv[1] * hsv[2]
        if (vote < 0.04f) continue
        val hue = (hsv[0] / 30f).toInt().coerceIn(0, 11)
        votes[hue] += vote
        sums[hue * 3] += android.graphics.Color.red(c) * vote
        sums[hue * 3 + 1] += android.graphics.Color.green(c) * vote
        sums[hue * 3 + 2] += android.graphics.Color.blue(c) * vote
    }
    val best = votes.indices.maxBy { votes[it] }
    val all = votes[best]
    // A grey cover has no colour of its own.
    if (all < 6f) return Ink.Dried
    return Color((sums[best * 3] / all / 255f).coerceIn(0f, 1f), (sums[best * 3 + 1] / all / 255f).coerceIn(0f, 1f), (sums[best * 3 + 2] / all / 255f).coerceIn(0f, 1f))
}
