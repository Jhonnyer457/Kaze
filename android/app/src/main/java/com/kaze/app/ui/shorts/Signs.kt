package com.kaze.app.ui.shorts

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

private const val BODY = "M13.7 2.9 L6.2 6.9 C3.2 8.5 3.4 12 6.3 13.2 L7.2 13.6 L6.4 14 C3.2 15.7 4.2 21.3 8.6 21.4 C9.2 21.4 9.8 21.3 10.3 21.1 L17.8 17.1 C20.8 15.5 20.6 12 17.7 10.8 L16.8 10.4 L17.6 10 C20.8 8.3 19.8 2.7 15.4 2.6 C14.8 2.6 14.2 2.7 13.7 2.9 Z"
private const val ARROW = "M10.2 9.2 L15 12 L10.2 14.8 Z"

private fun sign(name: String, build: ImageVector.Builder.() -> Unit) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(build).build()

internal val ShortsOn = sign("Shorts on") { addPath(addPathNodes(BODY + ARROW), PathFillType.EvenOdd, fill = SolidColor(Color.Black)) }
internal val ShortsOff = sign("Shorts") {
    addPath(addPathNodes(BODY), stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f, strokeLineJoin = StrokeJoin.Round)
    addPath(addPathNodes(ARROW), fill = SolidColor(Color.Black))
}
