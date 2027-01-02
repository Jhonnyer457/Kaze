package com.kaze.app.ui

import androidx.compose.foundation.border
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import com.kaze.app.play.Step
import com.kaze.app.play.Saves
import com.kaze.app.engine.OFFLINE
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateFloatAsState
import com.kaze.app.R
import coil3.compose.AsyncImage

object Ink {
    val Back = Color(0xFF0A0605)
    val Deep = Color(0xFF070302)
    val Raised = Color(0xFF1C0F0B)
    val Chip = Color(0xFF2A1812)
    val Line = Color(0xFF3A2219)
    val Text = Color(0xFFF5F0EC)
    val Dim = Color(0xFFB8A69D)
    val Faint = Color(0xFF8C7A70)
    val Blood = Color(0xFFFF6B2B)
    val Bright = Color(0xFFFF9B6B)
    val Dried = Color(0xFF5C200B)
}

object Type {
    val Geist = FontFamily(Font(R.font.geist_regular, FontWeight.Normal), Font(R.font.geist_medium, FontWeight.Medium), Font(R.font.geist_half, FontWeight.SemiBold), Font(R.font.geist_bold, FontWeight.Bold))
    /** Only for the app name. */
    val Gothic = FontFamily(Font(R.font.gothic_title))
    val Huge = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp, color = Ink.Text)
    val Title = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp, color = Ink.Text)
    val Head = TextStyle(fontFamily = Geist, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp, color = Ink.Text)
    val Body = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, color = Ink.Text)
    val Label = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 18.sp, color = Ink.Text)
    val Small = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp, color = Ink.Dim)
    val Tiny = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, color = Ink.Dim)
}

@Composable
fun BloodTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = Ink.Blood, onPrimary = Color.White, secondary = Ink.Bright, background = Ink.Back, onBackground = Ink.Text, surface = Ink.Back, onSurface = Ink.Text,
        surfaceVariant = Ink.Raised, onSurfaceVariant = Ink.Dim, surfaceContainer = Ink.Raised, surfaceContainerHigh = Ink.Raised, surfaceContainerLow = Ink.Raised, outline = Ink.Line, outlineVariant = Ink.Line,
    )
    MaterialTheme(colorScheme = colors) { CompositionLocalProvider(LocalContentColor provides Ink.Text, LocalTextStyle provides Type.Body, content = content) }
}

/** A picture from the web on a quiet placeholder. */
@Composable
fun Art(url: String, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(8.dp), scale: ContentScale = ContentScale.Crop, says: String? = null) {
    AsyncImage(url, says, modifier.clip(shape).background(Ink.Raised), contentScale = scale)
}

/** A round photo with the first letter behind it while there is no picture. */
@Composable
fun Face(url: String, name: String, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(Ink.Dried), Alignment.Center) {
        Text(name.take(1).uppercase(), style = Type.Label.copy(fontSize = (size.value * 0.42f).sp))
        if (url.isNotEmpty()) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** A press that sinks a little; use for cards and round buttons. */
@Composable
fun Modifier.press(says: String? = null, sink: Float = 0.97f, onPress: () -> Unit): Modifier {
    val touch = remember { MutableInteractionSource() }
    val down by touch.collectIsPressedAsState()
    val at by animateFloatAsState(if (down) sink else 1f, label = "press")
    return this.scale(at).clickable(touch, null, onClickLabel = says, role = Role.Button, onClick = onPress)
}

/** An icon with a 48dp touch area. [says] is read aloud and must not be empty. */
@Composable
fun Tap(icon: ImageVector, says: String, modifier: Modifier = Modifier, size: Dp = 24.dp, tint: Color = Ink.Text, onPress: () -> Unit) {
    IconButton(onPress, modifier.size(48.dp)) { Icon(icon, says, Modifier.size(size), tint) }
}

@Composable
fun Chip(label: String, on: Boolean, onPress: () -> Unit) {
    Box(Modifier.height(34.dp).clip(RoundedCornerShape(9.dp)).background(if (on) Color(0xEBFFEEE4) else Color(0x8C1E120E)).border(1.dp, if (on) Color.Transparent else Color(0x38FF915A), RoundedCornerShape(9.dp)).clickable(role = Role.Tab, onClick = onPress).padding(horizontal = 13.dp), Alignment.Center) {
        Text(label, style = Type.Label, color = if (on) Ink.Back else Ink.Text, maxLines = 1)
    }
}

@Composable
fun Waiting(modifier: Modifier = Modifier) { Box(modifier.fillMaxWidth().padding(28.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(30.dp), Ink.Blood, 3.dp) } }

/** Says what went wrong, or that a page is empty, with an optional way on. */
/** Without a connection, what is on the phone still plays. */
@Composable
private fun ToDownloads() {
    val all by Saves.all.collectAsState()
    if (Nav.here != Spot.Downloads && all.any { it.side == Nav.side && it.step == Step.Done }) TextButton({ Nav.playerOpen = false; Nav.open(Spot.Downloads) }) { Text("Open your downloads", style = Type.Label) }
}

@Composable
fun Notice(title: String, note: String = "", action: String = "", modifier: Modifier = Modifier, onAction: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Text(title, style = Type.Head, textAlign = TextAlign.Center)
        if (note.isNotEmpty()) Text(note, style = Type.Body, color = Ink.Dim, textAlign = TextAlign.Center)
        if (action.isNotEmpty()) Button(onAction, Modifier.padding(top = 8.dp)) { Text(action, style = Type.Label) }
        if (OFFLINE in title || OFFLINE in note) ToDownloads()
    }
}

/** How long a whole list lasts: "1 hr 23 min". */
fun lasts(ms: Long): String {
    val m = (ms + 30_000) / 60_000
    return if (ms <= 0) "" else if (m < 1) "${ms / 1000} sec" else if (m < 60) "$m min" else if (m % 60 == 0L) "${m / 60} hr" else "${m / 60} hr ${m % 60} min"
}

fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
