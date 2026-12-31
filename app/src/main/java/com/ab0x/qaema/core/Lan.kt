package com.ab0x.qaema.core

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * Finds the other phone on the same Wi-Fi or hotspot, with or without internet. Each phone calls out a locked "I am here" that only phones
 * with the code can read, then one of the two opens a direct connection.
 */
class Lan(private val vault: Vault, private val me: String, private val linked: (String) -> Boolean, private val extra: List<InetAddress> = emptyList(), private val port: Int = 47653, private val join: (Socket, String?) -> Unit) {
    @Volatile private var run = true
    private val door = ServerSocket(0); private val bell = Semaphore(0)
    private val ears = DatagramSocket(null as java.net.SocketAddress?).apply { reuseAddress = true; broadcast = true; bind(InetSocketAddress(this@Lan.port)) }
    private val met = HashMap<String, Long>(); private val calling = HashSet<String>(); private val answered = HashMap<String, Long>()

    init {
        loop("lan-door") { val s = door.accept(); s.soTimeout = 40_000; s.tcpNoDelay = true; join(s, null) }
        loop("lan-ears") { val p = DatagramPacket(ByteArray(256), 256); ears.receive(p); heard(p) }
        var n = 0
        loop("lan-call") { targets().forEach { call(it, port) }; if (bell.tryAcquire(if (n++ < 10) 2 else 8, TimeUnit.SECONDS)) { bell.drainPermits(); n = 0 } }
    }
    private fun loop(name: String, f: () -> Unit) = Thread({ while (run) runCatching(f).onFailure { if (run) runCatching { Thread.sleep(1000) } } }, name).apply { isDaemon = true; start() }

    private fun call(to: InetAddress, p: Int) { runCatching { val b = vault.seal("here $me ${door.localPort}".toByteArray()); ears.send(DatagramPacket(b, b.size, to, p)) } }
    private fun targets(): List<InetAddress> = extra + InetAddress.getByName("255.255.255.255") + runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.flatMap { it.interfaceAddresses }.mapNotNull { it.broadcast }
    }.getOrDefault(emptyList())

    private fun heard(p: DatagramPacket) {
        val (word, dev, gate) = vault.open(p.data.copyOf(p.length))?.let { String(it).split(' ') }?.takeIf { it.size == 3 } ?: return
        if (word != "here" || dev == me || linked(dev)) return
        val now = System.nanoTime(); val first = met.getOrPut(dev) { now }
        // Some routers pass a broadcast one way only, so answer directly as well.
        if (now - (answered[dev] ?: (now - 10_000_000_000)) > 1_500_000_000) { answered[dev] = now; call(p.address, p.port) }
        // One side calls. The other steps in if nothing has happened for a while.
        if (me > dev && now - first < 9_000_000_000) return
        synchronized(calling) { if (!calling.add(dev)) return }
        Thread({
            try { val s = Socket(); s.connect(InetSocketAddress(p.address, gate.toInt()), 4000); s.soTimeout = 40_000; s.tcpNoDelay = true; if (run && !linked(dev)) join(s, dev) else s.close() } catch (_: Exception) {}
            finally { synchronized(calling) { calling.remove(dev) } }
        }, "lan-dial").apply { isDaemon = true; start() }
    }
    fun retry() = bell.release()
    fun stop() { run = false; bell.release(); runCatching { door.close() }; runCatching { ears.close() } }
}
