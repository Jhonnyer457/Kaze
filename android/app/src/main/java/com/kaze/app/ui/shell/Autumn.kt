package com.kaze.app.ui.shell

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
