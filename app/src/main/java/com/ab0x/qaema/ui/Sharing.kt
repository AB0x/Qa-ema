package com.ab0x.qaema.ui

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.ab0x.qaema.R
import com.ab0x.qaema.core.*
import com.ab0x.qaema.device.*

@Composable
fun Sharing(e: Engine, book: Book, peers: Collection<Peer>, net: Net, pens: Pens, connect: () -> Unit, back: () -> Unit) = ScrollPage(stringResource(R.string.sharing), back) {
    val p = LocalPage.current; val c = LocalContext.current; val s = e.store
    var me by remember { mutableStateOf(s.name) }; var internet by remember { mutableStateOf(s.internet) }; var nearby by remember { mutableStateOf(s.nearby) }; var instant by remember { mutableStateOf(s.instant) }; var server by remember { mutableStateOf(s.server) }; var stop by remember { mutableStateOf(false) }; var off by remember { mutableStateOf<Peer?>(null) }; var radio by remember { mutableStateOf(Access.radioOk(c)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { radio = Access.radioOk(c); e.settingsChanged() }
    @Composable fun person(dev: String, name: String, about: String, more: (() -> Unit)?) = Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(16.dp).clip(CircleShape).background(pens.of(dev))); Column(Modifier.weight(1f).padding(start = 14.dp)) { Txt(name, T.strong); if (about.isNotEmpty()) Txt(about, T.small, p.dim) }; if (more != null) Word(stringResource(R.string.remove), color = p.dim, click = more) }

    Txt(stringResource(R.string.people), T.head, m = Modifier.semantics { heading() })
    person(e.me, "$me (${stringResource(R.string.you)})", "", null); Rule()
    peers.forEach { x -> val near = net.near[x.dev]
        val where = when (near) { Link.Kind.WIFI -> stringResource(R.string.near_wifi); Link.Kind.BLUETOOTH -> stringResource(R.string.near_bt); null -> stringResource(R.string.seen_at, DateUtils.getRelativeTimeSpanString(minOf(x.sent, System.currentTimeMillis()), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()) }
        person(x.dev, x.name, stringResource(if (x.digest == book.digest) R.string.up_to_date else R.string.behind) + "\n" + where, if (near == null) ({ off = x }) else null); Rule() }
    if (peers.isEmpty()) Txt(stringResource(R.string.st_waiting), color = p.dim, m = Modifier.padding(vertical = 14.dp))
    Spacer(Modifier.height(16.dp)); Act(stringResource(if (peers.isEmpty()) R.string.connect else R.string.add_phone), Modifier.fillMaxWidth(), main = peers.isEmpty(), click = connect)
    Spacer(Modifier.height(22.dp)); Field(me, "", stringResource(R.string.your_name), done = { e.rename(me) }) { me = it.take(24) }; DisposableEffect(Unit) { onDispose { if (me.isNotBlank() && me.trim() != s.name) e.rename(me) } }

    Txt(stringResource(R.string.how), T.head, m = Modifier.padding(top = 30.dp, bottom = 4.dp).semantics { heading() })
    Switcher(stringResource(R.string.internet), stringResource(R.string.internet_about), internet) { internet = it; s.internet = it; e.settingsChanged() }; Rule()
    Switcher(stringResource(R.string.nearby), stringResource(R.string.nearby_about), nearby) { nearby = it; s.nearby = it; e.settingsChanged() }
    if (nearby && !radio) { Txt(stringResource(R.string.nearby_missing), T.small, p.dim); Act(stringResource(R.string.nearby_allow), Modifier.fillMaxWidth().padding(vertical = 10.dp)) { ask.launch(Access.radio.toTypedArray()) } }; Rule()
    Switcher(stringResource(R.string.instant), stringResource(R.string.instant_about), instant) { instant = it; s.instant = it; e.settingsChanged() }; Rule(); Spacer(Modifier.height(18.dp))
    val fine = server.isBlank() || Server.parse(server) != null
    Field(server, "broker.example.com:8883", stringResource(R.string.server), done = { if (fine) { s.server = server; e.settingsChanged() } }) { server = it.trim().take(200) }
    Txt(stringResource(if (fine) R.string.server_about else R.string.server_bad), T.small, if (fine) p.dim else p.alarm, Modifier.padding(top = 6.dp)); DisposableEffect(Unit) { onDispose { if (server != s.server && (server.isBlank() || Server.parse(server) != null)) { s.server = server; e.settingsChanged() } } }
    Spacer(Modifier.height(30.dp)); Act(stringResource(R.string.stop_sharing), Modifier.fillMaxWidth(), alarm = true) { stop = true }

    if (stop) Ask(stringResource(R.string.stop_sharing), stringResource(R.string.stop_about), stringResource(R.string.stop_sharing), alarm = true, no = { stop = false }) { stop = false; e.stopSharing(); back() }
    off?.let { x -> Ask(stringResource(R.string.take_off, x.name), stringResource(R.string.take_off_about), stringResource(R.string.remove), no = { off = null }) { off = null; e.forget(x) } }
}
