package com.ab0x.qaema

import android.app.Application
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ab0x.qaema.core.Code
import com.ab0x.qaema.core.splitLines
import com.ab0x.qaema.device.*
import com.ab0x.qaema.ui.*
import java.util.UUID

class QaemaApp : Application() {
    val engine by lazy { Engine(this) }
    override fun onCreate() { super.onCreate(); Notes.channels(this) }
}

class MainActivity : ComponentActivity() {
    private val e get() = (application as QaemaApp).engine
    /** "home", "sharing", "connect", or "list" followed by its id. */
    private var at by mutableStateOf("home"); private var given by mutableStateOf<String?>(null); private var incoming by mutableStateOf<List<String>>(emptyList())

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); enableEdgeToEdge()
        if (b == null) { e.store.lastList?.let { if (e.book.value.list(it) != null) at = "list $it" }; Check.plan(this, e.store); take(intent) } else { at = b.getString("at") ?: "home"; given = b.getString("given"); incoming = b.getStringArrayList("incoming").orEmpty() }
        setContent { var look by remember { mutableStateOf(e.store.look) }; var looking by remember { mutableStateOf(false) }; QaemaTheme { CompositionLocalProvider(LocalLook provides look) {
            val book by e.book.collectAsStateWithLifecycle(); val shared by e.shared.collectAsStateWithLifecycle(); val peerMap by e.peers.collectAsStateWithLifecycle(); val net by e.net.collectAsStateWithLifecycle(); val page = LocalPage.current
            val peers = remember(peerMap) { peerMap.values.sortedBy { it.dev } }; val pens = remember(peerMap, page) { Pens((peerMap.keys + e.me).sorted(), e.me, page.pens, page.dim) }
            val you = stringResource(R.string.you); val someone = stringResource(R.string.someone); val name = { d: String -> if (d == e.me) you else peerMap[d]?.name ?: someone }
            val sheet = if (at.startsWith("list ")) book.list(at.substring(5)) else null
            // The list was deleted, perhaps on the other phone.
            LaunchedEffect(at, sheet == null) { if (at.startsWith("list ") && sheet == null) at = "home"; if (at == "home") e.store.lastList = null else sheet?.let { e.store.lastList = it.id } }
            val back = { at = "home" }; BackHandler(at != "home") { back() }
            when {
                at == "connect" -> key(given) { Connect(e, peerMap, given, ::send, { given = null; back() }) { given = null; back() } }
                at == "sharing" && shared -> Sharing(e, book, peers, net, pens, { given = null; at = "connect" }, back)
                sheet != null -> key(sheet.id) { ListScreen(book, sheet, pens, name, if (shared) ({ People(book, peers, net, pens) { at = "sharing" } }) else null, e::edit, ::send, { looking = true }, back) }
                else -> Home(book, shared, peers, net, pens, { at = "list $it" }, { n -> val id = UUID.randomUUID().toString().take(13); e.edit { c -> addList(id, n, c) }; at = "list $id" }, { given = null; at = "connect" }, { looking = true }) { at = "sharing" }
            }
            if (looking) LookSheet(look, { looking = false }) { look = it; e.store.look = it }
            if (incoming.isNotEmpty()) Ask(stringResource(R.string.add_to), pluralStringResource(R.plurals.adds_items, incoming.size, incoming.size) + ": " + incoming.take(6).joinToString(stringResource(R.string.comma)), stringResource(R.string.new_list), no = { incoming = emptyList() }, body = {
                Spacer(Modifier.height(8.dp)); book.lists.forEach { s -> Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { put(s.id) }, Alignment.CenterStart) { Txt(s.name.v, T.strong) }; Rule() }
            }) { val id = UUID.randomUUID().toString().take(13); val n = getString(R.string.new_list); e.edit { c -> addList(id, n, c) }; put(id) }
        } } }
    }
    private fun put(list: String) { val t = incoming; incoming = emptyList(); e.edit { c -> add(list, t, c) }; at = "list $list" }
    private fun send(t: String) { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), null)) }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); take(i) }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("at", at); o.putString("given", given); o.putStringArrayList("incoming", ArrayList(incoming)) }
    override fun onStart() { super.onStart(); e.visible(true); KeepService.follow(this, e) }
    override fun onStop() { super.onStop(); e.visible(false) }

    private fun take(i: Intent?) {
        when (i?.action) {
            "open" -> i.getStringExtra("list")?.let { if (e.book.value.list(it) != null) at = "list $it" }
            Intent.ACTION_VIEW -> Code.find(i.dataString.orEmpty())?.let { given = it; at = "connect" }
            Intent.ACTION_SEND -> { val t = i.getStringExtra(Intent.EXTRA_TEXT) ?: return; val k = Code.find(t); if (k != null) { given = k; at = "connect" } else incoming = splitLines(t) }
        }
    }
}
