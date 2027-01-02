package com.kaze.app.ui.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import com.kaze.app.data.Settings
import com.kaze.app.data.Side
import kotlin.math.min

private const val SPLASH = 520f

/** The open page's place in the bar, a blood plate like [bloodPlate]. [middle] is where it lies and [wide] how wide its place is, both 0..1 of the bar. */
@Composable
internal fun BarBlood(middle: () -> Float, wide: Float, at: Int, modifier: Modifier) {
    val blood = rememberBleeding(3f)
    val splash = remember { Animatable(SPLASH) }
    val known = remember { intArrayOf(at) }
    LaunchedEffect(at) {
        if (known[0] == at) return@LaunchedEffect
        known[0] = at
        if (Settings.bloodEffects.value) { splash.snapTo(0f); splash.animateTo(SPLASH, tween(SPLASH.toInt(), easing = LinearEasing)) }
    }
    Spacer(modifier.drawWithCache {
        val dp = density
        val top = BAR_EDGE.toPx()
        val mark = MarkShape(Side.Tube, size.height - top * 2, fine = true, width = min(wide * size.width - 4f * dp, 84f * dp))
        onDrawBehind {
            val left = middle() * size.width - mark.wide / 2
            translate(left, top) { drawPlate(mark, blood) }
            thrown(Offset(left + mark.wide / 2, size.height / 2), splash.value, SPLASH, 130f * dp, 2.2f * dp, 12)
        }
    })
}
