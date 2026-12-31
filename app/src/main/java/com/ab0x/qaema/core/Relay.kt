package com.ab0x.qaema.core

import java.io.DataInputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/** The newest locked copy of the lists. Every connection sends the latest version and skips any in between. */
class Outbox(private val make: () -> ByteArray) {
    private var made = -1L; private var bytes = ByteArray(0)
    @Volatile var version = 0L; private set
    @Synchronized fun changed() { version++ }
    @Synchronized fun latest(): Pair<Long, ByteArray> { val v = version; if (made != v) { bytes = make(); made = v }; return v to bytes }
}

/** Where a relay lives. Written as host, host:port or user:password@host:port. */
data class Server(val host: String, val port: Int = 8883, val user: String? = null, val pass: String? = null) {
    companion object {
        fun parse(s: String): Server? {
            val t = s.trim().substringAfter("://"); val at = t.substringAfterLast('@'); val who = if ('@' in t) t.substringBeforeLast('@') else null
            val host = at.substringBefore(':').trim('/'); val port = if (':' in at) at.substringAfter(':').trim('/').toIntOrNull() ?: return null else 8883
            if (host.isEmpty() || host.any { it.isWhitespace() } || port !in 1..65535) return null
            return Server(host, port, who?.substringBefore(':'), who?.substringAfter(':', ""))
        }
        val free = listOf(Server("broker.hivemq.com"), Server("broker.emqx.io"))
    }
}

/**
 * A small MQTT 3.1.1 client. Each phone leaves its newest copy on the relay ("retained"), so the other phone gets it on its next visit
 * even if the two are never online together. Some relays confirm a copy without keeping it, so each one is asked for again, and only a copy
 * that comes back is called saved.
 */
class Relay(private val at: Server, private val base: String, private val me: String, private val out: Outbox, private val onChange: () -> Unit, private val onData: (ByteArray) -> Unit) {
    @Volatile private var run = true
    @Volatile private var sock: Socket? = null
    @Volatile var up = false; private set
    /** When this connection became usable, for callers that wait for waiting copies to arrive. */
    @Volatile var since = 0L; private set
    @Volatile var saved = -1L; private set
    @Volatile var why = ""; private set
    @Volatile private var pipe: OutputStream? = null
    private val bell = Semaphore(0); private val rest = Semaphore(0)
    private val waiting = HashMap<Int, Pair<Long, Int>>(); @Volatile private var asked: Pair<Long, Int>? = null
    private val th = Thread({
        var wait = 2000L
        while (run) {
            val t = System.nanoTime()
            runCatching { talk() }.onFailure { why = it.message?.take(80) ?: it.javaClass.simpleName }
            up = false; runCatching { sock?.close() }; if (run) onChange()
            if (System.nanoTime() - t > 30e9) wait = 2000
            if (run && runCatching { rest.tryAcquire(wait, TimeUnit.MILLISECONDS) }.getOrDefault(false)) { rest.drainPermits(); wait = 2000 } else wait = (wait * 2).coerceAtMost(60_000)
        }
    }, "relay-${at.host}").apply { isDaemon = true; start() }

    fun push() = bell.release()
    /** The network changed: try again now instead of waiting. */
    fun retry() { if (!up) rest.release() }
    /** Wipes this phone's copy from the relay, then stops. */
    fun leave() { run = false; if (up) runCatching { pipe?.let { packet(it, 0x31, str("$base/$me")) } }; stop() }
    fun stop() { run = false; bell.release(); rest.release(); runCatching { sock?.close() }; th.interrupt() }

    private fun talk() {
        var fail: Exception? = null
        val raw = InetAddress.getAllByName(at.host).firstNotNullOfOrNull { a ->
            val t = Socket(); try { t.connect(InetSocketAddress(a, at.port), 6000); t } catch (e: Exception) { fail = e; runCatching { t.close() }; null }
        } ?: throw fail ?: Exception("No address")
        sock = raw; raw.tcpNoDelay = true; raw.soTimeout = 12_000
        // 1883 is the plain port. The lists are locked before they get here either way.
        val s = if (at.port == 1883) raw else ((SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(raw, at.host, at.port, true) as SSLSocket).also {
            sock = it; it.sslParameters = it.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }; it.startHandshake()
        }
        val o = s.getOutputStream(); val i = DataInputStream(s.getInputStream().buffered())
        val id = "q" + java.util.UUID.randomUUID().toString().replace("-", "").take(20)
        val flags = 2 or (if (at.user != null) 0xC0 else 0)
        packet(o, 0x10, str("MQTT") + byteArrayOf(4, flags.toByte(), 0, 60) + str(id) + (if (at.user != null) str(at.user) + str(at.pass.orEmpty()) else ByteArray(0)))
        val (t, b) = read(i); if (t shr 4 != 2 || b.size < 2 || b[1].toInt() != 0) error("Refused by ${at.host}")
        packet(o, 0x82, byteArrayOf(0, 1) + str("$base/+") + byteArrayOf(1))
        synchronized(waiting) { waiting.clear() }; asked = null
        pipe = o; up = true; since = System.nanoTime(); why = ""; s.soTimeout = 70_000; onChange()
        val writer = Thread({ runCatching { write(s, o) }.onFailure { runCatching { s.close() } } }, "relay-out").apply { isDaemon = true; start() }
        try {
            while (run) {
                val (k, d) = read(i)
                when (k shr 4) {
                    3 -> {
                        val n = short(d, 0); val topic = String(d, 2, n); val q = (k shr 1) and 3; val from = 2 + n + if (q > 0) 2 else 0
                        if (q > 0) packet(o, 0x40, byteArrayOf(d[2 + n], d[3 + n]))
                        if (d.size <= from) continue; val x = d.copyOfRange(from, d.size)
                        if (!topic.endsWith("/$me")) onData(x)
                        else if (k and 1 == 1) asked?.let { (v, h) -> if (h == x.contentHashCode() && v > saved) { saved = v; why = ""; onChange() } }
                    }
                    // Confirmed. Now ask for it back, which a relay answers with the copy it has kept.
                    4 -> synchronized(waiting) { waiting.remove(short(d, 0)) }?.let { asked = it; why = "Has not kept the copy"; packet(o, 0x82, byteArrayOf(0, 2) + str("$base/$me") + byteArrayOf(0)) }
                }
            }
        } finally { up = false; writer.interrupt() }
    }

    private fun write(s: Socket, o: OutputStream) {
        var sent = -1L; var id = 1; var last = System.nanoTime()
        while (run && !s.isClosed) {
            val (v, b) = out.latest()
            if (v != sent) {
                id = id % 65535 + 1; synchronized(waiting) { waiting[id] = v to b.contentHashCode() }
                packet(o, 0x33, str("$base/$me") + byteArrayOf((id shr 8).toByte(), id.toByte()) + b); sent = v; last = System.nanoTime()
            }
            bell.tryAcquire(5, TimeUnit.SECONDS); bell.drainPermits()
            if (System.nanoTime() - last > 25e9) { packet(o, 0xC0, ByteArray(0)); last = System.nanoTime() }
        }
    }

    private fun short(b: ByteArray, i: Int) = ((b[i].toInt() and 255) shl 8) or (b[i + 1].toInt() and 255)
    private fun str(s: String) = s.toByteArray().let { byteArrayOf((it.size shr 8).toByte(), it.size.toByte()) + it }
    @Synchronized private fun packet(o: OutputStream, type: Int, body: ByteArray) {
        var n = body.size; val h = ArrayList<Byte>(); h.add(type.toByte())
        do { var d = n and 127; n = n shr 7; if (n > 0) d = d or 128; h.add(d.toByte()) } while (n > 0)
        o.write(h.toByteArray() + body); o.flush()
    }
    private fun read(i: DataInputStream): Pair<Int, ByteArray> {
        val t = i.readUnsignedByte(); var n = 0; var sh = 0
        do { val d = i.readUnsignedByte(); n = n or ((d and 127) shl sh); sh += 7 } while (d and 128 != 0 && sh < 28)
        if (n > 4 shl 20) error("Too big"); return t to ByteArray(n).also(i::readFully)
    }
}
