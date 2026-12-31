package com.ab0x.qaema.device

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.ab0x.qaema.R
import com.ab0x.qaema.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/** How things stand with the other phones, for the screens. */
data class Net(val on: Boolean = false, val relay: Boolean = false, /** The newest copy is waiting on a relay. */ val saved: Boolean = false, val near: Map<String, Link.Kind> = emptyMap())

/**
 * Holds the lists and keeps them the same on every phone. It runs only while someone needs it: the open app, a background check,
 * or the always-connected service.
 */
class Engine(private val app: Application) {
    val store = Store(app)
    val me = store.dev
    private val clock = Clock(me)
    private val desk = Executors.newSingleThreadExecutor { Thread(it, "engine") }
    private val disk = Executors.newSingleThreadExecutor { Thread(it, "disk") }
    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()

    private val _book = MutableStateFlow((store.load() ?: Book.first(app.getString(R.string.first_list), me)).forget(System.currentTimeMillis())); val book: StateFlow<Book> = _book
    private val _peers = MutableStateFlow(store.peers); val peers: StateFlow<Map<String, Peer>> = _peers
    private val _net = MutableStateFlow(Net()); val net: StateFlow<Net> = _net
    private val _shared = MutableStateFlow(store.shared); val shared: StateFlow<Boolean> = _shared

    private val holders = HashSet<String>()
    @Volatile private var vault: Vault? = null; @Volatile private var relays: List<Relay> = emptyList(); @Volatile private var lan: Lan? = null; @Volatile private var ble: Ble? = null
    private var wifiLock: WifiManager.MulticastLock? = null; private var running = ""
    private val links = CopyOnWriteArrayList<Link>()
    private val out = Outbox { vault!!.seal(Wire.pack(Snap(me, store.name, System.currentTimeMillis(), _book.value))) }

    init {
        _book.value.newest()?.let(clock::see)
        runCatching { app.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() { override fun onAvailable(n: Network) { relays.forEach { it.retry() }; lan?.retry() } }) }
    }

    // ---- The lists ----

    fun edit(f: Book.(Clock) -> Book) { synchronized(lock) { val old = _book.value; val new = old.f(clock); if (new === old) return; _book.value = new }; changed() }
    private fun changed() { disk.execute { store.save(_book.value) }; publish() }
    private fun publish() { out.changed(); links.forEach { it.push() }; relays.forEach { it.push() }; show() }

    private fun received(v: Vault, bytes: ByteArray, link: Link?) {
        val s = v.open(bytes)?.let { runCatching { Wire.unpack(it) }.getOrNull() } ?: return
        if (v !== vault || s.dev == me) return
        link?.dev = s.dev; val now = System.currentTimeMillis(); val old: Book; val new: Book
        synchronized(lock) {
            old = _book.value; s.book.newest()?.let(clock::see); new = old.merge(s.book, now); _book.value = new
            val was = _peers.value[s.dev]
            // Two relays can deliver out of order, so an older copy never replaces what is known about a phone.
            if (!store.hidden(s.dev, s.sent) && (was == null || s.sent >= was.sent)) { _peers.value = _peers.value + (s.dev to Peer(s.dev, s.name.ifBlank { "?" }, s.book.digest, s.sent, now)); store.peers = _peers.value }
        }
        Log.i(Ble.TAG, "received ${s.book.items.size} items by ${link?.kind ?: "RELAY"}, new: ${new !== old}")
        if (new !== old) { changed(); if (!seen) Notes.added(app, new.newsSince(old, me)) { d -> name(d) } } else show()
    }
    fun name(dev: String): String = _peers.value[dev]?.name ?: app.getString(R.string.someone)

    // ---- Sharing ----

    /** Turns sharing on with this phone's own code, so another phone can join at any moment. */
    fun invite(): String { if (!store.shared) { store.shared = true; _shared.value = true; Check.plan(app, store) }; refresh(); return store.code }
    /** Joins the phone that showed this code. The lists of both phones are combined. */
    fun join(code: String) { if (code == store.code && store.shared) return; desk.execute { leave() }; swap(code) }
    /** Stops sharing. Everything stays on this phone, and the old code no longer reaches it. */
    fun stopSharing() { desk.execute { leave() }; store.shared = false; store.instant = false; _shared.value = false; swap(null); KeepService.follow(app, this) }
    private fun swap(code: String?) { vault = null; store.useCode(code); if (code != null) { store.shared = true; _shared.value = true }; _peers.value = emptyMap(); desk.execute { bringDown(); vault = null }; refresh(); Check.plan(app, store) }
    private fun leave() { relays.forEach { it.leave() }; bringDown() }
    fun forget(p: Peer) { synchronized(lock) { store.hide(p); _peers.value = _peers.value - p.dev }; show() }
    fun rename(n: String) { store.name = n; publish() }
    fun settingsChanged() { refresh(); KeepService.follow(app, this); Check.plan(app, store) }

    // ---- Connections ----

    /** True while the lists are on the screen. */
    @Volatile var seen = false; private set
    private val letGo = Runnable { release("screen") }
    fun visible(on: Boolean) {
        seen = on; main.removeCallbacks(letGo)
        if (on) { Notes.clear(app); hold("screen"); relays.forEach { it.retry() }; lan?.retry() }
        else { main.postDelayed(letGo, 15_000); if (store.shared && store.internet && !_net.value.saved) Check.soon(app) }
    }
    fun hold(who: String) { synchronized(holders) { holders.add(who) }; refresh() }
    fun release(who: String) { synchronized(holders) { holders.remove(who) }; refresh() }

    private fun refresh() = desk.execute {
        val wanted = synchronized(holders) { holders.isNotEmpty() } && store.shared
        val plan = if (wanted) "${store.internet} ${store.nearby} ${store.server}" else ""
        if (plan == running && (plan.isEmpty() || vault != null)) return@execute
        bringDown(); if (!wanted) { show(); return@execute }
        val v = vault ?: Vault(store.master ?: Vault.master(store.code).also { store.master = it }).also { vault = it }
        running = plan; out.changed()
        if (store.internet) relays = (Server.parse(store.server)?.let(::listOf) ?: Server.free).map { Relay(it, "qaema1/${v.topic}", me, out, ::show) { b -> received(v, b, null) } }
        if (store.nearby) {
            wifiLock = runCatching { app.getSystemService(WifiManager::class.java).createMulticastLock("qaema").apply { setReferenceCounted(false); acquire() } }.getOrNull()
            lan = runCatching { Lan(v, me, ::linked) { s, d -> link(v, Link.Kind.WIFI, s, s.getInputStream(), s.getOutputStream(), d) } }.onFailure { Log.w(Ble.TAG, "wifi: $it") }.getOrNull()
            ble = Ble(app, v, me, ::linked, { val p = _peers.value.keys; p.isEmpty() || p.any { !linked(it) } }, { seen }) { s, d -> link(v, Link.Kind.BLUETOOTH, s, s.inputStream, s.outputStream, d) }
        }
        show()
    }
    private fun bringDown() {
        running = ""; relays.forEach { it.stop() }; relays = emptyList(); lan?.stop(); lan = null; ble?.stop(); ble = null; links.forEach { it.close() }; links.clear()
        runCatching { wifiLock?.release() }; wifiLock = null
    }
    private fun linked(dev: String) = links.any { it.alive && it.dev == dev }
    private fun link(v: Vault, kind: Link.Kind, sock: java.io.Closeable, i: java.io.InputStream, o: java.io.OutputStream, dev: String?) {
        if (v !== vault || running.isEmpty()) { runCatching { sock.close() }; return }
        val l = Link(kind, i, o, sock, out, { me, b -> received(v, b, me) }) { links.remove(it); show() }; l.dev = dev; links.add(l); l.open(); show()
    }
    private fun show() { val now = out.version; _net.update { Net(running.isNotEmpty(), relays.any { it.up }, relays.any { it.saved >= now }, links.filter { it.alive && it.dev != null }.associate { it.dev!! to it.kind }) } }

    /** For background checks: true once this phone's copy is on a relay and there was time to fetch what was waiting there. */
    fun caughtUp(): Boolean { val r = relays; return r.any { it.up && it.saved >= out.version && System.nanoTime() - it.since > 4_000_000_000 } }
}
