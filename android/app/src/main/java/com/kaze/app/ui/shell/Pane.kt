package com.kaze.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaze.app.ui.Ink

/** A plain floating plate with round corners. */
fun Modifier.pane(round: Dp, colour: Color = Ink.Raised, shade: Dp = 0.dp): Modifier {
    val shape = RoundedCornerShape(round)
    return shadow(shade, shape, clip = false).background(colour, shape).border(1.dp, Ink.Line, shape)
}
