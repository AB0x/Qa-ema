package com.ab0x.qaema.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ab0x.qaema.R

@Composable fun Txt(s: String, style: TextStyle = T.body, color: Color = LocalPage.current.text, m: Modifier = Modifier, align: TextAlign? = null, lines: Int = Int.MAX_VALUE) = Text(s, m, color, style = style, textAlign = align, maxLines = lines, overflow = TextOverflow.Ellipsis)

private val Soft = RoundedCornerShape(12.dp)

/** Filled for the main thing to do on a screen, outlined for the rest. */
@Composable
fun Act(label: String, m: Modifier = Modifier, main: Boolean = false, enabled: Boolean = true, alarm: Boolean = false, click: () -> Unit) {
    val p = LocalPage.current; val ink = if (alarm) p.alarm else if (main) p.onPen else p.text
    Box(m.alpha(if (enabled) 1f else .45f).heightIn(min = 52.dp).clip(Soft).then(if (main) Modifier.background(p.pen) else Modifier.border(1.5.dp, p.line, Soft)).clickable(enabled, role = Role.Button, onClick = click).padding(horizontal = 18.dp, vertical = 10.dp), Alignment.Center) { Txt(label, T.strong, ink, align = TextAlign.Center) }
}
/** A quiet button made of words only. */
@Composable
fun Word(label: String, m: Modifier = Modifier, color: Color = LocalPage.current.pen, click: () -> Unit) = Box(m.heightIn(min = 48.dp).clip(Soft).clickable(role = Role.Button, onClick = click).padding(horizontal = 12.dp), Alignment.Center) { Txt(label, T.smallStrong, color) }

@Composable
fun Icon(@DrawableRes id: Int, label: String, m: Modifier = Modifier, color: Color = LocalPage.current.text, click: () -> Unit) =
    Box(m.size(48.dp).clip(Soft).clickable(role = Role.Button, onClick = click), Alignment.Center) { androidx.compose.material3.Icon(painterResource(id), label, Modifier.size(24.dp), color) }

@Composable
fun Choice(options: List<String>, at: Int, m: Modifier = Modifier, pick: (Int) -> Unit) {
    val p = LocalPage.current
    Row(m.fillMaxWidth().clip(Soft).background(p.raised).border(1.5.dp, p.line, Soft).padding(4.dp).selectableGroup()) { options.forEachIndexed { k, s -> val on = k == at
        Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(9.dp)).background(if (on) p.pen else Color.Transparent).selectable(on, role = Role.RadioButton) { pick(k) }.padding(horizontal = 6.dp), Alignment.Center) { Txt(s, T.strong, if (on) p.onPen else p.text, align = TextAlign.Center) } } }
}

@Composable
fun Switcher(title: String, about: String, on: Boolean, set: (Boolean) -> Unit) {
    val p = LocalPage.current
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = set).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) { Txt(title, T.strong); Txt(about, T.small, p.dim) }
        Switch(on, null, colors = SwitchDefaults.colors(checkedThumbColor = p.onPen, checkedTrackColor = p.pen, checkedBorderColor = p.pen, uncheckedThumbColor = p.dim, uncheckedTrackColor = p.raised, uncheckedBorderColor = p.line))
    }
}

@Composable
fun Field(value: String, hint: String, label: String, m: Modifier = Modifier, title: Boolean = true, style: TextStyle = T.body, keys: KeyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), focus: FocusRequester? = null, hideAfter: Boolean = true, done: () -> Unit = {}, set: (String) -> Unit) {
    val p = LocalPage.current; val board = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    Column(m.fillMaxWidth()) {
        if (title) Txt(label, T.smallStrong, p.dim, Modifier.padding(bottom = 6.dp))
        BasicTextField(value, set, Modifier.fillMaxWidth().then(if (focus != null) Modifier.focusRequester(focus) else Modifier).semantics { contentDescription = label }, textStyle = style.copy(color = p.text), singleLine = true, cursorBrush = SolidColor(p.pen), keyboardOptions = keys, keyboardActions = KeyboardActions { if (hideAfter) board?.hide(); done() }) { inner ->
            Box(Modifier.heightIn(min = 52.dp).clip(Soft).background(p.raised).border(1.5.dp, p.line, Soft).padding(horizontal = 14.dp, vertical = 10.dp), Alignment.CenterStart) { if (value.isEmpty()) Txt(hint, style, p.dim, lines = 1); inner() } }
    }
}

@Composable
fun TopBar(title: String, back: (() -> Unit)?, end: @Composable RowScope.() -> Unit = {}) = Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    if (back != null) Icon(R.drawable.ic_back, stringResource(R.string.back), click = back)
    // Boxed, so that an English name in the Arabic layout still starts from the right, and the other way round.
    Box(Modifier.weight(1f).padding(horizontal = 6.dp)) { Txt(title, T.head, m = Modifier.semantics { heading() }, lines = 1) }; end()
}

@Composable
fun ScrollPage(title: String, back: () -> Unit, body: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().background(LocalPage.current.ground).safeDrawingPadding()) {
    TopBar(title, back); Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 32.dp), content = body)
}

@Composable fun Rule(m: Modifier = Modifier) = Box(m.fillMaxWidth().height(1.dp).background(LocalPage.current.line))

/** A box outlined in the ink of whoever added the item, ticked in the ink of whoever ticked it. The tick runs over the edge, as a pen does. */
@Composable
fun Tick(on: Boolean, box: Color, pen: Color, size: androidx.compose.ui.unit.Dp = 30.dp, m: Modifier = Modifier) {
    val draw by animateFloatAsState(if (on) 1f else 0f, tween(if (on) 240 else 90, easing = FastOutSlowInEasing), label = "tick"); val measure = remember { PathMeasure() }; val whole = remember { Path() }; val part = remember { Path() }
    Canvas(m.size(size)) {
        val s = this.size.width; val inset = s * .14f
        drawRoundRect(box.copy(alpha = if (on) .45f else 1f), Offset(inset, inset), Size(s - 2 * inset, s - 2 * inset), CornerRadius(s * .16f), style = Stroke(1.8.dp.toPx()))
        if (draw > 0f) { whole.rewind(); whole.moveTo(s * .24f, s * .50f); whole.lineTo(s * .46f, s * .74f); whole.lineTo(s * .98f, s * .06f); measure.setPath(whole, false); part.rewind(); measure.getSegment(0f, measure.length * draw, part, true)
            drawPath(part, pen, style = Stroke(s * .113f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    }
}

@Composable
fun Ask(title: String, about: String?, yes: String, alarm: Boolean = false, enabled: Boolean = true, no: () -> Unit, body: (@Composable ColumnScope.() -> Unit)? = null, ok: () -> Unit) {
    val p = LocalPage.current
    AlertDialog(no, { Word(yes, color = if (alarm) p.alarm else p.pen) { if (enabled) ok() } }, dismissButton = { Word(stringResource(R.string.cancel), color = p.dim, click = no) }, title = { Txt(title, T.head) }, containerColor = p.raised,
        text = if (about != null || body != null) ({ Column { about?.let { Txt(it, T.small, p.dim) }; body?.invoke(this) } }) else null)
}
