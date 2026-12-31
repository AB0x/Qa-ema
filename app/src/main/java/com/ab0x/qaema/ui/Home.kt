package com.ab0x.qaema.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.ab0x.qaema.R
import com.ab0x.qaema.core.Book
import com.ab0x.qaema.core.tidy
import com.ab0x.qaema.device.Net
import com.ab0x.qaema.device.Peer

/** One honest line about where this phone's changes have got to. */
@Composable
fun statusLine(book: Book, peers: Collection<Peer>, net: Net): String {
    val late = peers.filter { it.digest != book.digest }
    return when {
        peers.isEmpty() -> stringResource(R.string.st_waiting)
        late.isEmpty() -> if (peers.size == 1) stringResource(R.string.st_all, peers.first().name) else stringResource(R.string.st_all_many)
        net.saved -> if (late.size == 1) stringResource(R.string.st_saved, late.first().name) else stringResource(R.string.st_saved_many)
        net.relay || late.all { it.dev in net.near } -> stringResource(R.string.st_sending)
        else -> stringResource(R.string.st_offline)
    }
}

/** The people on these lists, each as a dot of their ink, with the status line. Opens the sharing screen. */
@Composable
fun People(book: Book, peers: Collection<Peer>, net: Net, pens: Pens, m: Modifier = Modifier, click: () -> Unit) = Row(m.fillMaxWidth().heightIn(min = 40.dp).clickable(onClickLabel = stringResource(R.string.sharing), onClick = click).padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { (listOf(pens.me) + peers.map { it.dev }).forEach { Box(Modifier.size(11.dp).clip(CircleShape).background(pens.of(it))) } }
    Txt(statusLine(book, peers, net), T.small, LocalPage.current.dim, Modifier.padding(start = 10.dp).semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
fun Home(book: Book, shared: Boolean, peers: Collection<Peer>, net: Net, pens: Pens, open: (String) -> Unit, create: (String) -> Unit, connect: () -> Unit, looks: () -> Unit, sharing: () -> Unit) {
    val p = LocalPage.current; val look = LocalLook.current; var making by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(p.ground).safeDrawingPadding()) {
        Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { Txt(stringResource(R.string.lists), T.title, m = Modifier.semantics { heading() }) }; Icon(R.drawable.ic_look, stringResource(R.string.look), click = looks) }
        if (shared) People(book, peers, net, pens, click = sharing) else Spacer(Modifier.height(10.dp))
        LazyColumn(Modifier.weight(1f)) {
            if (book.lists.isEmpty()) item { Txt(stringResource(R.string.no_lists), color = p.dim, m = Modifier.padding(20.dp)) }
            items(book.lists, { it.id }) { s ->
                val left = book.open(s.id); val ticked = book.ticked(s.id).size
                Column(Modifier.animateItem()) {
                    Row(Modifier.fillMaxWidth().clickable { open(s.id) }.padding(horizontal = 20.dp, vertical = look.pad + 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Txt(s.name.v, look.name, look.ink(), lines = 2)
                            Txt(if (left.isEmpty()) stringResource(if (ticked > 0) R.string.all_ticked else R.string.list_empty) else left.take(8).joinToString(stringResource(R.string.comma)) { it.text.v }, look.note, p.dim, lines = 1) }
                        if (left.isNotEmpty()) Txt(pluralStringResource(R.plurals.left, left.size, left.size), T.smallStrong, p.text, Modifier.padding(start = 14.dp))
                    }
                    Rule(Modifier.padding(horizontal = 20.dp))
                }
            }
            if (!shared) item { Column(Modifier.padding(20.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.raised).border(1.5.dp, p.line, RoundedCornerShape(16.dp)).padding(18.dp)) {
                Txt(stringResource(R.string.share_title), T.strong); Txt(stringResource(R.string.share_about), T.small, p.dim, Modifier.padding(top = 4.dp, bottom = 14.dp)); Act(stringResource(R.string.share_lists), Modifier.fillMaxWidth(), main = true, click = connect) } }
        }
        Act(stringResource(R.string.new_list), Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), main = shared) { making = true }
    }
    if (making) NameDialog(stringResource(R.string.new_list), "", stringResource(R.string.create), { making = false }) { making = false; create(it) }
}

@Composable
fun NameDialog(title: String, start: String, yes: String, no: () -> Unit, ok: (String) -> Unit) {
    var t by remember { mutableStateOf(start) }; val f = remember { FocusRequester() }; LaunchedEffect(Unit) { runCatching { f.requestFocus() } }
    fun go() { if (t.tidy().isNotEmpty()) ok(t) }
    Ask(title, null, yes, enabled = t.tidy().isNotEmpty(), no = no, body = { Field(t, stringResource(R.string.list_name), stringResource(R.string.list_name), title = false, focus = f, keys = Sentences, done = ::go) { t = it.take(60) } }) { go() }
}
