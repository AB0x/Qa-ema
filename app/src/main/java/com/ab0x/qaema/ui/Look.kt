package com.ab0x.qaema.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import com.ab0x.qaema.R
import kotlin.math.roundToInt

/** How the lists look on this phone. It is not shared: each person sets their own. [space] goes from 0, tight, to 1, roomy. */
data class Look(val space: Float = .35f, val size: Int = 19, val color: Int = 0) {
    private fun mix(a: Float, b: Float) = a + (b - a) * space
    val pad get() = mix(0f, 12f).dp
    val row get() = mix(24f, 62f).dp
    val side get() = mix(10f, 24f).dp
    val gap get() = mix(6f, 18f).dp
    val item: TextStyle get() = T.item.copy(fontSize = size.sp, lineHeight = (size * mix(1.28f, 1.55f)).sp)
    val note: TextStyle get() = T.small.copy(fontSize = (size * .8f).sp, lineHeight = (size * .8f * mix(1.28f, 1.5f)).sp)
    val name: TextStyle get() = T.head.copy(fontSize = (size * 1.15f).sp, lineHeight = (size * 1.15f * mix(1.28f, 1.5f)).sp)
    val tick get() = (size * 1.45f).coerceIn(20f, 40f).dp
    @Composable fun ink(): Color = LocalPage.current.texts.let { it.getOrElse(color) { _ -> it[0] } }
    companion object { val sizes = 13..32 }
}
val LocalLook = staticCompositionLocalOf { Look() }

/** Opens over the list without dimming it, so every change is seen on the real items at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LookSheet(look: Look, close: () -> Unit, set: (Look) -> Unit) {
    val p = LocalPage.current; val names = stringArrayResource(R.array.colors)
    @Composable fun slide(label: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, shown: String, move: (Float) -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically) { Txt(label, T.strong, m = Modifier.weight(1f)); Txt(shown, T.smallStrong, p.dim) }
        // Without the exclusion, sliding near the edge of the screen would count as the back gesture.
        Slider(value, move, Modifier.systemGestureExclusion().semantics { contentDescription = label; stateDescription = shown }, valueRange = range, steps = steps, colors = SliderDefaults.colors(thumbColor = p.pen, activeTrackColor = p.pen, inactiveTrackColor = p.line, activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent))
    }
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.raised, contentColor = p.text, scrimColor = Color.Transparent, tonalElevation = 0.dp) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Txt(stringResource(R.string.look), T.head, m = Modifier.weight(1f).semantics { heading() }); Word(stringResource(R.string.reset)) { set(Look()) } }
            slide(stringResource(R.string.spacing), look.space, 0f..1f, 19, "%d%%".format((look.space * 100).roundToInt())) { set(look.copy(space = (it * 20).roundToInt() / 20f)) }
            slide(stringResource(R.string.text_size), look.size.toFloat(), Look.sizes.first.toFloat()..Look.sizes.last.toFloat(), Look.sizes.count() - 2, "%d".format(look.size)) { set(look.copy(size = it.roundToInt())) }
            Txt(stringResource(R.string.text_color), T.strong)
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.SpaceBetween) { p.texts.forEachIndexed { k, c -> val on = k == look.color
                Box(Modifier.weight(1f).height(52.dp).selectable(on, role = Role.RadioButton) { set(look.copy(color = k)) }.semantics { contentDescription = names.getOrElse(k) { "" } }, Alignment.Center) {
                    Box(Modifier.size(34.dp).clip(CircleShape).then(if (on) Modifier.border(2.5.dp, c, CircleShape) else Modifier), Alignment.Center) { Box(Modifier.size(if (on) 22.dp else 26.dp).clip(CircleShape).background(c)) } } } }
        }
    }
}
