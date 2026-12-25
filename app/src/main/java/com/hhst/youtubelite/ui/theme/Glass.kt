package com.hhst.youtubelite.ui.theme

import androidx.compose.foundation.background
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import com.hhst.youtubelite.ui.design.DesignTokens

/**
 * Page background. With glass on, paints soft color lights placed in window
 * coordinates, so bars that repaint it line up with the page behind them.
 */
fun Modifier.glassBackground(): Modifier = composed {
    val solid = DesignTokens.Background
    val dark = AppAppearance.dark ?: androidx.compose.foundation.isSystemInDarkTheme()
    if (!dark || !AppColorTheme.glass) return@composed Modifier.background(solid)
    val theme = AppColorTheme.current
    val accent = if (theme == ColorTheme.Original) Color(0xFF6C7BFF) else theme.accent
    val metrics = LocalContext.current.resources.displayMetrics
    var origin by remember { mutableStateOf(Offset.Zero) }
    Modifier.onGloballyPositioned { origin = it.positionInWindow() }.clipToBounds().drawBehind {
        val w = metrics.widthPixels.toFloat()
        val h = metrics.heightPixels.toFloat()
        drawRect(solid)
        fun light(color: Color, x: Float, y: Float, radius: Float) {
            val center = Offset(w * x, h * y) - origin
            drawRect(Brush.radialGradient(listOf(color, Color.Transparent), center, radius))
        }
        light(accent.copy(alpha = .28f), .05f, .12f, w * .95f)
        light(Color(0xFF2AA9B8).copy(alpha = .18f), 1f, .52f, w * .85f)
        light(accent.copy(alpha = .20f), .25f, .95f, w * 1.1f)
    }
}
