package com.ab0x.qaema.core

import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/** A direct line to one phone nearby, over Wi-Fi or Bluetooth. Both ends send their newest copy at once and again after each change. */
class Link(val kind: Kind, ins: InputStream, outs: OutputStream, private val sock: Closeable, private val out: Outbox, private val onData: (Link, ByteArray) -> Unit, private val onEnd: (Link) -> Unit) {
    enum class Kind { WIFI, BLUETOOTH }
    /** Who is at the other end. Known at the latest after their first message. */
    @Volatile var dev: String? = null
    @Volatile var alive = true; private set
    private val i = DataInputStream(ins.buffered(8192)); private val o = DataOutputStream(outs.buffered(8192)); private val bell = Semaphore(0)

    fun open(): Link {
        Thread({ runCatching { while (alive) { val n = i.readInt(); if (n == 0) continue; if (n !in 1..(4 shl 20)) break; onData(this, ByteArray(n).also(i::readFully)) } }; close() }, "link-in").apply { isDaemon = true; start() }
        Thread({ runCatching {
            var sent = -1L
            while (alive) {
                val (v, b) = out.latest()
                if (v != sent) { o.writeInt(b.size); o.write(b); sent = v } else o.writeInt(0)
                o.flush(); if (bell.tryAcquire(12, TimeUnit.SECONDS)) bell.drainPermits()
            }
        }; close() }, "link-out").apply { isDaemon = true; start() }
        return this
    }
    fun push() = bell.release()
    fun close() { synchronized(this) { if (!alive) return; alive = false }; bell.release(); runCatching { sock.close() }; onEnd(this) }
}
