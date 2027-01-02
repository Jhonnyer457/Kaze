package com.kaze.app.ui.shell

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Settings
import com.kaze.app.data.Side
import com.kaze.app.ui.Ink
import com.kaze.app.ui.Nav
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val WIDE = 76f
private const val TALL = 36f
private const val GAP = 3f
private const val THUMB = (WIDE - GAP * 2) / 2
private const val SPLASH = 520f

/** The two logos in a small capsule. A tap or a slide of the thumb goes to the other side. */
@Composable
fun SideSwitch(modifier: Modifier = Modifier) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val place = if (Nav.heading == Side.Music) 1f else 0f
    // 0 is YouTube, 1 is Music.
    val thumb = remember { Animatable(place) }
    val splash = remember { Animatable(SPLASH) }
    val known = remember { intArrayOf(Nav.crossings) }
    LaunchedEffect(place) { thumb.animateTo(place, spring(0.6f, 420f)) }
    LaunchedEffect(Nav.crossings) {
        if (known[0] == Nav.crossings) return@LaunchedEffect
        known[0] = Nav.crossings
        // The blood covers this bar at once, so the drops wait until it shows again.
        if (Settings.bloodEffects.value) { delay(DRAIN_AT.toLong() + 40); splash.snapTo(0f); splash.animateTo(SPLASH, tween(SPLASH.toInt(), easing = LinearEasing)) }
    }
    fun cross() { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); Nav.cross() }
    val slide = rememberDraggableState { by -> scope.launch { thumb.snapTo((thumb.value + by / (THUMB * density)).coerceIn(0f, 1f)) } }
    Spacer(
        modifier.size(WIDE.dp, 48.dp)
            .semantics { contentDescription = if (Nav.side == Side.Tube) "Switch to Music" else "Switch to YouTube" }
            .draggable(slide, Orientation.Horizontal, onDragStopped = { speed ->
                val far = kotlin.math.abs(thumb.value - place) + (if (place == 0f) speed else -speed) / (THUMB * density) * 0.12f
                if (far > 0.5f) cross() else thumb.animateTo(place, spring(0.6f, 420f), speed / (THUMB * density))
            })
            .clickable(null, null, role = Role.Button) { cross() }
            .drawWithCache {
                val art = SwitchArt(density)
                onDrawBehind { drawSwitch(art, thumb.value, splash.value) }
            },
    )
}

private class SwitchArt(val dp: Float) {
    val tube = MarkShape(Side.Tube, 14.5f * dp, fine = false)
    val music = MarkShape(Side.Music, 18f * dp, fine = false)
    val line = Stroke(dp)
    val drips = Path()
}

private fun DrawScope.drawSwitch(art: SwitchArt, at: Float, splash: Float) {
    val dp = art.dp
    val top = (size.height - TALL * dp) / 2
    val round = CornerRadius(TALL * dp / 2)
    drawRoundRect(Ink.Raised, Offset(0f, top), Size(size.width, TALL * dp), round)
    drawRoundRect(Ink.Line, Offset(dp / 2, top + dp / 2), Size(size.width - dp, TALL * dp - dp), round, art.line)
    drawThumb(art, (GAP + at * THUMB) * dp, top + GAP * dp)
    logo(art.tube, (GAP + THUMB / 2) * dp, 1f - at)
    logo(art.music, (GAP + THUMB * 1.5f) * dp, at)
    thrown(Offset((GAP + THUMB / 2 + at * THUMB) * dp, size.height / 2), splash, SPLASH, 90f * dp, 2f * dp, 11)
}

/** Blood red, with two short runs that hang over the rim of the capsule. */
private fun DrawScope.drawThumb(art: SwitchArt, x: Float, y: Float) {
    val dp = art.dp
    val tall = (TALL - GAP * 2) * dp
    drawRoundRect(Ink.Blood, Offset(x, y), Size(THUMB * dp, tall), CornerRadius(tall / 2))
    art.drips.rewind()
    hang(art.drips, x + THUMB * 0.36f * dp, y + tall - 3f * dp, y + tall + 7f * dp, 1.9f * dp)
    hang(art.drips, x + THUMB * 0.62f * dp, y + tall - 3f * dp, y + tall + 3.5f * dp, 1.6f * dp)
    drawPath(art.drips, Ink.Blood)
}

/** [lit] 1 is white on the thumb, 0 is quiet on the capsule. */
private fun DrawScope.logo(mark: MarkShape, middle: Float, lit: Float) {
    val on = lit.coerceIn(0f, 1f)
    drawMark(mark, middle - mark.wide / 2, (size.height - mark.tall) / 2, 0f, face = lerp(Ink.Faint, Color.White, on), sign = lerp(Ink.Raised, Ink.Blood, on))
}
