package com.ab0x.qaema.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp
import com.ab0x.qaema.R

/**
 * Look: one ruled page, several pens. Everyone who shares the lists writes in their own ink, and the ink is the only strong colour on the page,
 * so a glance shows who added and who ticked. IBM Plex Sans Arabic draws Arabic and Latin as one family.
 */
class Page(val dark: Boolean, val ground: Color, val raised: Color, val line: Color, val text: Color, val dim: Color, val alarm: Color, val pens: List<Color>, /** What the items may be written in. The first is the normal one. */ val texts: List<Color>) { val pen get() = pens[0]; val onPen get() = if (dark) Color(0xFF12141F) else Color.White }
private val Light = Page(false, Color(0xFFF5F7FE), Color(0xFFFFFFFF), Color(0xFFC4D0F2), Color(0xFF1B1E2E), Color(0xFF555C7A), Color(0xFFB3261E), listOf(Color(0xFF2347D9), Color(0xFFCF2B55), Color(0xFF0B7A58), Color(0xFF7A3FBF), Color(0xFFA85800)), listOf(0xFF1B1E2E, 0xFF2347D9, 0xFFBE2049, 0xFF0B7A58, 0xFF7A3FBF, 0xFFA85800, 0xFF00728A, 0xFF6B4A32).map(::Color))
private val Dark = Page(true, Color(0xFF12141F), Color(0xFF1D2133), Color(0xFF363E5E), Color(0xFFEEF0FA), Color(0xFFA6ADCB), Color(0xFFFFB4AB), listOf(Color(0xFF93A9FF), Color(0xFFFF8CA6), Color(0xFF6FD3AE), Color(0xFFCDA4FF), Color(0xFFFFB870)), listOf(0xFFEEF0FA, 0xFF93A9FF, 0xFFFF8CA6, 0xFF6FD3AE, 0xFFCDA4FF, 0xFFFFB870, 0xFF6CCFE6, 0xFFD9B99B).map(::Color))
val LocalPage = staticCompositionLocalOf { Light }

private val Plex = FontFamily(Font(R.font.plex_400), Font(R.font.plex_600, FontWeight.SemiBold), Font(R.font.plex_700, FontWeight.Bold))
object T {
    // Direction follows the words themselves, so an Arabic item in an English list still reads correctly.
    val body = TextStyle(fontFamily = Plex, fontSize = 17.sp, lineHeight = 26.sp, textDirection = TextDirection.Content)
    val item = body.copy(fontSize = 19.sp, lineHeight = 28.sp)
    val strong = body.copy(fontWeight = FontWeight.SemiBold)
    val small = body.copy(fontSize = 15.sp, lineHeight = 22.sp)
    val smallStrong = small.copy(fontWeight = FontWeight.SemiBold)
    val head = body.copy(fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 31.sp)
    val title = body.copy(fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 46.sp)
    val code = TextStyle(fontFamily = Plex, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 36.sp, letterSpacing = 1.sp, textDirection = TextDirection.Ltr)
}

@Composable
fun QaemaTheme(content: @Composable () -> Unit) {
    val p = if (isSystemInDarkTheme()) Dark else Light; val s = if (p.dark) darkColorScheme() else lightColorScheme()
    MaterialTheme(s.copy(background = p.ground, surface = p.ground, onSurface = p.text, onBackground = p.text, primary = p.pen, onPrimary = p.onPen, surfaceContainer = p.raised, surfaceContainerHigh = p.raised, onSurfaceVariant = p.dim, outline = p.line)) {
        CompositionLocalProvider(LocalPage provides p, content = content)
    }
}

/** Everyone's ink. Sorting by phone gives the same colours on every phone. */
class Pens(private val order: List<String>, val me: String, private val colors: List<Color>, private val other: Color) { fun of(dev: String): Color = order.indexOf(dev).let { if (it < 0) other else colors[it % colors.size] } }
