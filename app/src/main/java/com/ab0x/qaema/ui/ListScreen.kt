package com.ab0x.qaema.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.ab0x.qaema.R
import com.ab0x.qaema.core.*
import kotlinx.coroutines.launch

val Sentences = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done)

@Composable
fun ListScreen(book: Book, sheet: Sheet, pens: Pens, name: (String) -> String, status: (@Composable () -> Unit)?, edit: (Book.(Clock) -> Book) -> Unit, sendText: (String) -> Unit, looks: () -> Unit, back: () -> Unit) {
    val p = LocalPage.current; val look = LocalLook.current; val open = book.open(sheet.id); val ticked = book.ticked(sheet.id); val snack = remember { SnackbarHostState() }; val sc = rememberCoroutineScope(); val undoWord = stringResource(R.string.undo)
    var menu by remember { mutableStateOf(false) }; var naming by remember { mutableStateOf(false) }; var editing by remember { mutableStateOf<String?>(null) }; var typed by remember { mutableStateOf("") }; val scroll = rememberLazyListState(); val touch = LocalHapticFeedback.current
    fun undo(msg: String, f: Book.(Clock) -> Book) { sc.launch { snack.currentSnackbarData?.dismiss(); if (snack.showSnackbar(msg, undoWord, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) edit(f) } }
    fun addNow(t: String) { val many = splitLines(t).ifEmpty { return }; edit { c -> add(sheet.id, many, c) }; typed = ""; sc.launch { val n = book.open(sheet.id).size; if (n > 0) runCatching { scroll.animateScrollToItem(n) } } }

    val latest by rememberUpdatedState(open.map { it.id }); val editNow by rememberUpdatedState(edit); val edge = with(LocalDensity.current) { 64.dp.toPx() }
    val drag = remember { Dragger(scroll, edge, { latest }) { id, after, before -> editNow { c -> move(id, after, before, c) } } }
    val rows = if (drag.id == null) open else drag.order.withIndex().associate { it.value to it.index }.let { at -> open.sortedBy { at[it.id] ?: Int.MAX_VALUE } }
    LaunchedEffect(drag.id) { var then = 0L; while (drag.id != null) { val dt = withFrameNanos { n -> (if (then == 0L) 0f else (n - then) / 1e9f).also { then = n } }; drag.pull(dt.coerceAtMost(.05f)) } }
    fun grab(id: String) { if (drag.grab(id)) touch.performHapticFeedback(HapticFeedbackType.LongPress) }
    // A lazy list scrolls along with its first visible row when that row moves. Here the page must stay put when the top item is ticked or moved, by either person.
    val ids = rows.map { it.id }; val shown = remember { arrayOf(ids) }
    SideEffect {
        val was = shown[0]; if (was != ids) { shown[0] = ids; val first = scroll.layoutInfo.visibleItemsInfo.firstOrNull()?.key
            if (first in was && (first !in ids || (ids.size == was.size && ids.indexOf(first) != was.indexOf(first)))) scroll.requestScrollToItem(scroll.firstVisibleItemIndex, scroll.firstVisibleItemScrollOffset) }
    }

    val up = stringResource(R.string.move_up); val down = stringResource(R.string.move_down); val deletedMsg = stringResource(R.string.item_deleted, "%s"); val clearedMsg = stringResource(R.string.cleared)
    Scaffold(Modifier.fillMaxSize(), containerColor = p.ground, contentWindowInsets = WindowInsets.safeDrawing, snackbarHost = { SnackbarHost(snack) { Snackbar(it, containerColor = p.text, contentColor = p.ground, actionColor = p.ground, shape = RoundedCornerShape(12.dp)) } },
        topBar = { Column(Modifier.background(p.ground).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
            TopBar(sheet.name.v, back) { Box { Icon(R.drawable.ic_more, stringResource(R.string.more)) { menu = true }
                DropdownMenu(menu, { menu = false }, containerColor = p.raised) {
                    @Composable fun line(s: Int, on: Boolean = true, alarm: Boolean = false, f: () -> Unit) = DropdownMenuItem({ Txt(stringResource(s), color = if (alarm) p.alarm else if (on) p.text else p.dim) }, { menu = false; f() }, enabled = on)
                    line(R.string.look) { looks() }; line(R.string.rename) { naming = true }; line(R.string.untick_all, ticked.isNotEmpty()) { edit { c -> untickAll(sheet.id, c) } }
                    line(R.string.send_text, open.isNotEmpty()) { sendText(sheet.name.v + "\n" + open.joinToString("\n") { "- " + it.text.v + if (it.note.v.isEmpty()) "" else " (${it.note.v})" }) }
                    line(R.string.delete_list, alarm = true) { edit { c -> deleteList(sheet.id, c) }; back() } } } }
            status?.invoke(); Rule() } },
        bottomBar = { Column(Modifier.background(p.ground).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))) {
            Rule(); val ideas = remember(book, typed) { if (typed.isBlank()) emptyList() else book.suggest(sheet.id, typed) }
            if (ideas.isNotEmpty()) LazyRow(Modifier.fillMaxWidth().padding(top = 8.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(ideas) { s -> val what = stringResource(R.string.bought_before)
                Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(p.raised).border(1.5.dp, p.line, RoundedCornerShape(24.dp)).clickable(onClickLabel = what) { addNow(s) }.padding(horizontal = 16.dp), Alignment.Center) { Txt(s, lines = 1) } } }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                // The keyboard stays open, so a whole list can be typed in one go. A pasted list becomes one item per line.
                Field(typed, stringResource(R.string.add_hint), stringResource(R.string.add_hint), Modifier.weight(1f), title = false, keys = Sentences, hideAfter = false, done = { addNow(typed) }) { if ('\n' in it) addNow(it) else typed = it.take(Book.LONGEST) }
                Spacer(Modifier.width(10.dp)); Act(stringResource(R.string.add), main = true, enabled = typed.isNotBlank()) { addNow(typed) } } } }
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad), scroll, contentPadding = PaddingValues(top = look.pad / 2, bottom = 20.dp)) {
            if (open.isEmpty()) item("empty") { Txt(stringResource(if (ticked.isEmpty()) R.string.empty_list else R.string.nothing_left), color = p.dim, m = Modifier.padding(20.dp)) }
            items(rows, { it.id }) { i ->
                val held = drag.id == i.id
                ItemRow(i, pens, name, (if (held) Modifier.zIndex(1f).graphicsLayer { translationY = drag.lift(); shadowElevation = 8.dp.toPx() } else Modifier.animateItem()),
                    Modifier.pointerInput(i.id) { detectDragGesturesAfterLongPress(onDragStart = { grab(i.id) }, onDragEnd = { drag.drop() }, onDragCancel = { drag.drop() }) { ch, d -> ch.consume(); drag.by(d.y) } },
                    if (open.size < 2) null else Modifier.pointerInput(i.id) { detectVerticalDragGestures(onDragStart = { grab(i.id) }, onDragEnd = { drag.drop() }, onDragCancel = { drag.drop() }) { ch, d -> ch.consume(); drag.by(d) } },
                    buildList { val k = open.indexOfFirst { it.id == i.id }; if (k > 0) add(CustomAccessibilityAction(up) { edit { c -> move(i.id, open.getOrNull(k - 2)?.id, open[k - 1].id, c) }; true }); if (k in 0 until open.size - 1) add(CustomAccessibilityAction(down) { edit { c -> move(i.id, open[k + 1].id, open.getOrNull(k + 2)?.id, c) }; true }) },
                    { edit { c -> tick(i.id, true, c) } }) { editing = i.id }
            }
            if (ticked.isNotEmpty()) item("ticked") { Row(Modifier.animateItem().fillMaxWidth().padding(start = look.side, end = 8.dp, top = look.pad), verticalAlignment = Alignment.CenterVertically) { Txt(stringResource(R.string.ticked_n, ticked.size), T.smallStrong, p.dim, Modifier.weight(1f).semantics { heading() })
                Word(stringResource(R.string.clear)) { val ids = ticked.map { it.id }; edit { c -> delete(ids, c) }; undo(clearedMsg) { c -> restore(ids, c) } } } }
            items(ticked, { it.id }) { i -> ItemRow(i, pens, name, Modifier.animateItem(), Modifier, null, emptyList(), { edit { c -> tick(i.id, false, c) } }) { editing = i.id } }
        }
    }
    if (naming) NameDialog(stringResource(R.string.rename), sheet.name.v, stringResource(R.string.save), { naming = false }) { n -> naming = false; edit { c -> renameList(sheet.id, n, c) } }
    editing?.let { id -> val i = book.items[id]?.takeIf { it.live }; if (i == null) editing = null else key(id) { ItemDialog(i, pens, name, { editing = null }, { editing = null; edit { c -> delete(listOf(id), c) }; undo(deletedMsg.replace("%s", i.text.v)) { c -> restore(listOf(id), c) } }) { t, n -> editing = null; edit { c -> change(id, t, n, c) } } } }
}

/** Tapping anywhere on the words ticks the item. The dots open the details. The grip at the end, or holding the words, moves it. */
@Composable
private fun ItemRow(i: Item, pens: Pens, name: (String) -> String, outer: Modifier, hold: Modifier, grip: Modifier?, moves: List<CustomAccessibilityAction>, tick: () -> Unit, more: () -> Unit) {
    val p = LocalPage.current; val look = LocalLook.current; val done = i.done.v; val who = stringResource(R.string.added_by, name(i.addedBy)) + if (done) stringResource(R.string.comma) + stringResource(R.string.ticked_by, name(i.tickedBy)) else ""
    Column(outer.background(p.ground)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = look.row).clickable(onClick = tick).then(hold).semantics(mergeDescendants = true) { toggleableState = androidx.compose.ui.state.ToggleableState(done); role = Role.Checkbox; stateDescription = who; customActions = moves }.padding(start = look.side, top = look.pad, bottom = look.pad), verticalAlignment = Alignment.CenterVertically) {
                Tick(done, pens.of(i.addedBy), pens.of(i.tickedBy), look.tick); Spacer(Modifier.width(look.gap))
                Column(Modifier.weight(1f)) { Txt(i.text.v, look.item.copy(textDecoration = if (done) TextDecoration.LineThrough else null), if (done) p.dim else look.ink()); if (i.note.v.isNotEmpty()) Txt(i.note.v, look.note, p.dim) }
            }
            // These two take the full height of the row, so they stay easy to hit however tight the rows are.
            Box(Modifier.width(42.dp).fillMaxHeight().clickable(role = Role.Button, onClick = more), Alignment.Center) { Icon(painterResource(R.drawable.ic_dots), stringResource(R.string.edit_item) + " " + i.text.v, Modifier.size(22.dp), p.dim) }
            if (grip != null) Box(Modifier.width(42.dp).fillMaxHeight().then(grip), Alignment.Center) { Icon(painterResource(R.drawable.ic_grip), stringResource(R.string.move_item, i.text.v), Modifier.size(22.dp), p.dim) }
        }
        Rule(Modifier.padding(start = look.side + look.tick + look.gap, end = look.side))
    }
}

@Composable
private fun ItemDialog(i: Item, pens: Pens, name: (String) -> String, no: () -> Unit, delete: () -> Unit, save: (String, String) -> Unit) {
    var t by remember { mutableStateOf(i.text.v) }; var n by remember { mutableStateOf(i.note.v) }; val p = LocalPage.current
    Ask(stringResource(R.string.edit_item), null, stringResource(R.string.save), enabled = t.tidy().isNotEmpty(), no = no, body = {
        Field(t, "", stringResource(R.string.item), keys = Sentences) { t = it.take(Book.LONGEST) }; Spacer(Modifier.height(14.dp))
        Field(n, stringResource(R.string.note_hint), stringResource(R.string.note)) { n = it.take(Book.LONGEST) }; Spacer(Modifier.height(14.dp))
        Txt(stringResource(R.string.added_by, name(i.addedBy)), T.smallStrong, pens.of(i.addedBy)); if (i.done.v) Txt(stringResource(R.string.ticked_by, name(i.tickedBy)), T.smallStrong, pens.of(i.tickedBy))
        Spacer(Modifier.height(8.dp)); Act(stringResource(R.string.delete), Modifier.fillMaxWidth(), alarm = true, click = delete)
    }) { save(t, n) }
}
