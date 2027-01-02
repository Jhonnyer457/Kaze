package com.kaze.app.ui.shell

import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Side
import com.kaze.app.ui.Ink
import com.kaze.app.ui.Type
import kotlin.math.PI
import kotlin.math.sin

private const val FILL = 820
private const val SPLASH = 620f

/** Subscribe or Subscribed. Dark blood rises in the red plate when [on] turns true, and sinks again when it turns false. */
@Composable
fun FollowPlate(on: Boolean, channel: String, seed: Float, tall: Dp, modifier: Modifier = Modifier) = key(channel) {
    val blood = rememberBleeding(seed, moves = !on)
    val level = remember { Animatable(if (on) 1f else 0f) }
    val splash = remember { Animatable(SPLASH) }
    val known = remember { booleanArrayOf(on) }
    LaunchedEffect(on) { level.animateTo(if (on) 1f else 0f, tween(FILL, easing = FastOutSlowInEasing)) }
    LaunchedEffect(on) {
        if (known[0] == on) return@LaunchedEffect
        known[0] = on
        if (on) { splash.snapTo(0f); splash.animateTo(SPLASH, tween(SPLASH.toInt(), easing = LinearEasing)) }
    }
    val art = Modifier.drawWithCache {
        val mark = MarkShape(Side.Tube, size.height, fine = true, width = size.width)
        val wave = Path()
        onDrawBehind {
            val full = level.value
            if (full < 1f) drawPlate(mark, blood, 1f - full)
            if (full > 0f) clipPath(mark.face) { liquid(wave, size.width, size.height, full, full * 11f, Ink.Dried) }
            thrown(Offset(size.width / 2, size.height / 2), splash.value, SPLASH, 110.dp.toPx(), 2.dp.toPx(), 14)
        }
    }
    Box(modifier.heightIn(min = tall).then(art).padding(horizontal = 14.dp), Alignment.Center) {
        AnimatedContent(on, transitionSpec = {
            val way = if (targetState) 1 else -1
            (slideInVertically(tween(320, 170)) { it * way } + fadeIn(tween(260, 190)) togetherWith slideOutVertically(tween(300)) { -it * way } + fadeOut(tween(220))) using SizeTransform(false) { _, _ -> tween(420, 120) }
        }, label = "follow") { yes ->
            Row(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
                if (yes) Icon(Icons.Rounded.Check, null, Modifier.size(17.dp), Color.White)
                Text(if (yes) "Suscrito" else "Suscribirse", style = Type.Label, color = Color.White, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** Fills a place up to [level] (0..1) with a surface that rolls while it is neither empty nor full. */
internal fun DrawScope.liquid(into: Path, wide: Float, tall: Float, level: Float, phase: Float, color: Color) {
    val swing = tall * 0.13f * sin(PI.toFloat() * level.coerceIn(0f, 1f))
    val y = tall * (1f - level)
    into.rewind()
    into.moveTo(0f, tall)
    for (k in 0..18) (k / 18f).let { into.lineTo(wide * it, y + swing * sin(it * 7f + phase)) }
    into.lineTo(wide, tall)
    into.close()
    drawPath(into, color)
}
