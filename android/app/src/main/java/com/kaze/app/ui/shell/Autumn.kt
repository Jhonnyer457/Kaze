package com.kaze.app.ui.shell

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.kaze.app.data.Settings
import kotlin.math.sin

private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textAlign = android.graphics.Paint.Align.CENTER }

internal fun DrawScope.emoji(text: String, x: Float, y: Float, size: Float, turn: Float, alpha: Float) = drawIntoCanvas {
    val c = it.nativeCanvas
    paint.color = 0xFFFFE3D2.toInt()
    paint.textSize = size
    paint.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
    c.save()
    c.rotate(turn, x, y)
    c.drawText(text, x, y + size * 0.35f, paint)
    c.restore()
}

/** Doce hojas lentas que caen y se mecen, con un brillo cálido arriba. */
@Composable
fun Ambient() {
    if (!Settings.bloodEffects.value) return
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { val from = withFrameMillis { it }; while (true) withFrameMillis { time = (it - from) / 1000f } }
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.radialGradient(listOf(Color(0x33A0400F), Color.Transparent), Offset(size.width / 2, 0f), size.width))
        for (i in 0 until 12) {
            val q = (chance(i, 2f) + time / (11f + 12f * chance(i, 4f))) % 1f
            val sway = (1f + sin(time * 6.28f / (3f + 4f * chance(i, 6f)) + i)) * 15f * density
            emoji(if (i % 2 == 0) "🍁" else "🍂", size.width * chance(i, 3f) + sway, size.height * (q * 1.1f - 0.05f), (14f + 10f * chance(i, 8f)) * density, q * 360f, 0.35f)
        }
    }
}

/** Sube de 0 a 1 en cada cambio entre videos y música, cuando la brisa empieza a retirarse. */
@Composable
private fun afterCross(wait: Int, long: Int): State<Float> {
    val k = remember { Animatable(1f) }
    val seen = remember { intArrayOf(com.kaze.app.ui.Nav.crossings) }
    val turn = com.kaze.app.ui.Nav.crossings
    LaunchedEffect(turn) {
        if (seen[0] == turn) { k.snapTo(1f); return@LaunchedEffect }
        seen[0] = turn
        k.snapTo(0f)
        k.animateTo(1f, tween(long, wait, FastOutSlowInEasing))
    }
    return k.asState()
}

@Composable
fun Modifier.spinOnCross(): Modifier {
    val k by afterCross(DRAIN_AT.toInt(), 500)
    return graphicsLayer { rotationZ = 360f * k; val big = 1f + 0.25f * sin(3.1416f * k); scaleX = big; scaleY = big }
}

@Composable
fun Modifier.riseOnCross(): Modifier {
    val k by afterCross(DRAIN_AT.toInt(), 420)
    return graphicsLayer { translationY = (1f - k) * 16.dp.toPx(); val s = 0.985f + 0.015f * k; scaleX = s; scaleY = s }
        .then(if (k > 0f && k < 1f) Modifier.blur((6f * (1f - k)).dp) else Modifier)
}

@Composable
private fun clock(): State<Float> = produceState(0f) { val from = withFrameMillis { it }; while (true) withFrameMillis { value = (it - from) / 1000f } }

/** Hojitas que caen dentro de una tarjeta. */
@Composable
fun Modifier.miniLeaves(): Modifier {
    if (!Settings.bloodEffects.value) return this
    val time = clock()
    return drawBehind {
        for (i in 0 until 6) {
            val q = (chance(i, 2f) + time.value / (4f + 4f * chance(i, 4f))) % 1f
            emoji("🍁", size.width * chance(i, 3f) + q * 18.dp.toPx(), q * size.height, 12.dp.toPx(), q * 220f, 0.35f * sin(3.1416f * q))
        }
    }
}

/** Un destello que cruza el botón cada 3,6 segundos. */
@Composable
fun Modifier.shimmer(): Modifier {
    val time = clock()
    return drawWithContent {
        drawContent()
        val q = ((time.value % 3.6f) / 3.6f - 0.6f) / 0.4f
        if (q > 0f) {
            val x = size.width * (q * 2.6f - 1f)
            drawRect(Brush.linearGradient(listOf(Color.Transparent, Color(0x47FFDCBE), Color.Transparent), Offset(x, 0f), Offset(x + size.width * 0.6f, size.height)))
        }
    }
}
