package com.ab0x.qaema

import com.ab0x.qaema.core.*
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Talks to the real public relays, so it only runs when asked: RELAYS=1. */
class RelayTest {
    /** One phone saves a copy and leaves. The other arrives later and must still get it. */
    private fun leftBehind(s: Server, size: Int): String {
        val base = "qaema1/test-" + java.util.UUID.randomUUID(); val a = Outbox { ByteArray(size) { 7 } }
        val saved = CountDownLatch(1); lateinit var one: Relay; one = Relay(s, base, "aaaaaaaa", a, { if (runCatching { one.saved }.getOrDefault(-1) >= 0) saved.countDown() }) {}
        val ok = saved.await(20, TimeUnit.SECONDS); val why = one.why; one.stop(); if (!ok) return "not saved: $why"
        Thread.sleep(3000); val got = CountDownLatch(1); val two = Relay(s, base, "bbbbbbbb", Outbox { byteArrayOf(1) }, {}) { if (it.size == size && it[5].toInt() == 7) got.countDown() }
        return try { if (got.await(20, TimeUnit.SECONDS)) "ok" else "not received: ${two.why}" } finally { two.stop() }
    }
    @Test fun aCopyWaitsForTheOtherPhone() { assumeTrue(System.getenv("RELAYS") == "1"); val all = Server.free + Server("test.mosquitto.org", 8886); val r = all.flatMap { s -> listOf(1024, 60_000).map { "${s.host} $it" to leftBehind(s, it) } }; println("RELAYS $r"); assertTrue(r.toString(), r.any { it.second == "ok" }) }
}
