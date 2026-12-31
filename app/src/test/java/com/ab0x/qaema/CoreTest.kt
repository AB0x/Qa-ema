package com.ab0x.qaema

import com.ab0x.qaema.core.*
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random

class CoreTest {
    private val now = 1_800_000_000_000L
    private var t = now
    private fun phone(dev: String) = Clock(dev) { t++ }
    private fun Book.see(o: Book) = merge(o, now)
    private fun Book.texts(l: String = "first") = open(l).map { it.text.v }

    @Test fun bothPhonesAddWhileApart() {
        val a = phone("aaaaaaaa"); val b = phone("bbbbbbbb")
        val x = Book.first("Shopping", a.dev).add("first", listOf("milk", "eggs"), a); val y = Book.first("Shopping", b.dev).add("first", listOf("bread", "Milk "), b)
        val m = x.see(y); val n = y.see(x)
        assertEquals(m.digest, n.digest); assertEquals(1, m.lists.size); assertEquals(setOf("milk", "eggs", "bread"), m.texts().map { it.lowercase() }.toSet())
    }
    @Test fun renameHereAndTickThereKeepsBoth() {
        val a = phone("aaaaaaaa"); val b = phone("bbbbbbbb"); val x = Book.first("L", a.dev).add("first", listOf("milk"), a); val id = x.open("first")[0].id
        val m = x.change(id, "oat milk", "2 L", a).see(x.tick(id, true, b))
        assertEquals("oat milk", m.items[id]!!.text.v); assertEquals("2 L", m.items[id]!!.note.v); assertTrue(m.items[id]!!.done.v); assertEquals(b.dev, m.items[id]!!.tickedBy); assertEquals(a.dev, m.items[id]!!.addedBy)
    }
    @Test fun deletedStaysDeletedAndUndoWorks() {
        val a = phone("aaaaaaaa"); val x = Book.first("L", a.dev).add("first", listOf("milk"), a); val id = x.open("first")[0].id
        val d = x.delete(listOf(id), a); assertTrue(d.see(x).open("first").isEmpty()); assertTrue(x.see(d).open("first").isEmpty()); assertEquals(1, d.restore(listOf(id), a).see(d).open("first").size)
        assertEquals(listOf("milk"), d.add("first", listOf("milk"), a).see(d).texts())
    }
    @Test fun aListDeletedHereComesBackIfSomeoneAddsLater() {
        val a = phone("aaaaaaaa"); val b = phone("bbbbbbbb"); val x = Book().addList("l", "Party", a).add("l", listOf("cake"), a)
        val del = x.deleteList("l", a); assertTrue(del.see(x).lists.isEmpty()); val add = x.add("l", listOf("candles"), b)
        assertEquals(1, del.see(add).lists.size); assertEquals(del.see(add).digest, add.see(del).digest)
    }
    @Test fun writingATickedThingAgainBringsItBack() {
        val a = phone("aaaaaaaa"); val x = Book.first("L", a.dev).add("first", listOf("قهوة", "tea"), a); val id = x.open("first")[0].id
        val y = x.tick(id, true, a).add("first", listOf("قهوه"), a); assertEquals(2, y.items.size); assertEquals(listOf("tea", "قهوة"), y.texts())
        assertSame(y, y.add("first", listOf("TEA"), a))
    }
    @Test fun aSlowClockStillWins() {
        val a = Clock("aaaaaaaa") { now }; val b = Clock("bbbbbbbb") { now - 5 * 3600_000 }
        val x = Book.first("L", a.dev).add("first", listOf("milk"), a); b.see(x.newest()!!); val id = x.open("first")[0].id
        assertTrue(x.see(x.tick(id, true, b)).items[id]!!.done.v)
    }
    @Test fun movingAndSuggesting() {
        val a = phone("aaaaaaaa"); var x = Book.first("L", a.dev).add("first", listOf("a1", "b1", "c1"), a); val (p, q, r) = x.open("first").map { it.id }
        x = x.move(r, p, q, a); assertEquals(listOf("a1", "c1", "b1"), x.texts()); x = x.move(q, null, p, a); assertEquals(listOf("b1", "a1", "c1"), x.texts())
        x = x.tick(p, true, a); assertEquals(listOf("a1"), x.suggest("first", "a")); assertEquals(listOf("a1"), x.suggest("first", "")); assertTrue(x.suggest("first", "z").isEmpty())
    }
    /** Rows of different heights, a scrolled page and rows never seen: the held row lands where it is let go, and does not move if put back. */
    @Test fun placingADraggedRow() {
        val h = mapOf("a" to 40, "b" to 80, "c" to 40, "d" to 40); val rest = listOf("a", "b", "c", "d")
        assertEquals(0, placeOf(-30f, rest, h, "a", 0f)); assertEquals(0, placeOf(0f, rest, h, "a", 0f)); assertEquals(1, placeOf(40f, rest, h, "a", 0f)); assertEquals(1, placeOf(79f, rest, h, "a", 0f)); assertEquals(2, placeOf(81f, rest, h, "a", 0f)); assertEquals(4, placeOf(999f, rest, h, "a", 0f))
        for (k in 0..4) { val y = rest.take(k).sumOf { h[it]!! } - 100f; assertEquals(k, placeOf(y, rest, h, "c", 20f)) }
        assertEquals(4, placeOf(200f, rest + "unseen" + "more", h, "a", 0f)); assertEquals(5, placeOf(230f, rest + "unseen" + "more", h, "a", 0f)); assertNull(placeOf(0f, rest, h, "gone", 0f))
    }
    @Test fun newsIsOnlyAboutOthers() {
        val a = phone("aaaaaaaa"); val b = phone("bbbbbbbb"); val x = Book.first("L", a.dev).add("first", listOf("milk"), a); val y = x.add("first", listOf("eggs", "tea"), b)
        assertEquals(listOf(News("first", "L", b.dev, listOf("eggs", "tea"))), x.see(y).newsSince(x, a.dev)); assertTrue(y.newsSince(x, b.dev).isEmpty())
        val id = x.open("first")[0].id; assertTrue(x.tick(id, true, b).newsSince(x, a.dev).isEmpty())
    }
    @Test fun oldDeletionsAreForgottenWithoutEcho() {
        val a = phone("aaaaaaaa"); val x = Book.first("L", a.dev).addList("g", "Gone", a).add("g", listOf("x"), a).add("first", listOf("milk", "eggs"), a); val d = x.delete(listOf(x.open("first")[0].id), a).deleteList("g", a)
        val later = t + Book.KEEP + 1; val f = d.forget(later); assertEquals(1, f.items.size); assertEquals(1, f.sheets.size); assertEquals(d.digest, f.digest); assertSame(f, f.merge(d, later))
    }
    /** Three phones, random edits and random meetings: once everybody has met, all show the same. */
    @Test fun randomUseAlwaysSettles() = repeat(150) { seed ->
        val r = Random(seed); val c = listOf("aaaaaaaa", "bbbbbbbb", "cccccccc").map { d -> Clock(d) { t += r.nextInt(3); t + if (d[0] == 'b') -90_000 else 0 } }; val b = c.map { Book.first("L${it.dev}", it.dev) }.toMutableList()
        repeat(80) { val k = r.nextInt(3); val l = b[k].lists.map { it.id }.randomOrNull(r); val i = b[k].items.keys.randomOrNull(r)
            b[k] = when (r.nextInt(12)) { 0, 1, 2 -> l?.let { b[k].add(it, listOf("w" + r.nextInt(9)), c[k]) }; 3 -> i?.let { b[k].tick(it, r.nextBoolean(), c[k]) }; 4 -> i?.let { b[k].change(it, "w" + r.nextInt(9), "", c[k]) }; 5 -> i?.let { b[k].delete(listOf(it), c[k]) }; 6 -> i?.let { b[k].restore(listOf(it), c[k]) }
                7 -> b[k].addList("l" + r.nextInt(4), "n" + r.nextInt(9), c[k]); 8 -> l?.let { b[k].deleteList(it, c[k]) }; 9 -> i?.let { b[k].move(it, b[k].items.keys.random(r), null, c[k]) }
                else -> { val o = r.nextInt(3); b[k].newest(); b[o].newest()?.let(c[k]::see); b[k].see(b[o]) } } ?: b[k] }
        val all = listOf(b[0].see(b[1]).see(b[2]), b[2].see(b[1]).see(b[0]), b[1].see(b[2].see(b[0]))); assertEquals(all[0], all[1]); assertEquals(all[1], all[2]); assertSame(all[0], all[0].see(b[1])); assertEquals(1, all.map { it.digest }.toSet().size)
    }
    @Test fun wireRoundTripAndTampering() {
        val a = phone("aaaaaaaa"); val x = Book.first("قائمة", a.dev).add("first", (1..500).map { "حليب item $it" }, a); val v = Vault(Vault.master("TEST")); val s = v.seal(Wire.pack(Snap(a.dev, "سارة", 5, x)))
        println("500 items take ${s.size} bytes"); val y = Wire.unpack(v.open(s)!!); assertEquals(x, y.book); assertEquals("سارة", y.name); assertNull(v.open(s.also { it[40]++ })); assertNull(Vault(Vault.master("OTHER")).open(v.seal(byteArrayOf(1))))
        val g = v.badge(0x81, "0a1b2c3d"); assertEquals(0x81 to "0a1b2c3d", v.readBadge(g)); assertNull(v.readBadge(g.also { it[3]++ }))
    }
    @Test fun codes() {
        repeat(300) { val c = Code.make(); assertEquals(c, Code.clean(Code.show(c).lowercase())); assertEquals(c, Code.find("Open this: ${Code.link(c)}\nthanks")) }
        val c = Code.make(); var caught = 0; for (i in 0 until 12) { val w = c.toCharArray(); w[i] = if (w[i] == '7') '8' else '7'; if (Code.clean(String(w)) == null) caught++ }; assertTrue("$caught", caught >= 11)
        assertNull(Code.find("milk eggs bread")); assertNull(Code.clean("milk"))
    }
    @Test fun splittingPastedText() = assertEquals(listOf("milk", "2 kg rice", "eggs", "شاي", "7up"), splitLines("- milk\n\n2 kg rice\n1. eggs\n☐ شاي\n7up\n"))
    @Test fun servers() { assertEquals(Server("a.b", 8883), Server.parse("a.b")); assertEquals(Server("a.b", 1, "u", "p:q"), Server.parse("mqtts://u:p:q@a.b:1")); assertNull(Server.parse(":")); assertNull(Server.parse("a b")) }

    /** Two whole phones on one Wi-Fi: they find each other, connect once, and pass edits both ways. */
    @Test fun wifiFindsAndSyncs() {
        val v = Vault(Vault.master("WIFI"))
        class P(val dev: String) { val c = Clock(dev); @Volatile var b = Book.first("L", dev); val links = CopyOnWriteArrayList<Link>(); val out = Outbox { v.seal(Wire.pack(Snap(dev, dev, 0, b))) }
            @Synchronized fun edit(f: (Book) -> Book) { val n = f(b); if (n === b) return; b = n; out.changed(); links.forEach { it.push() } }
            val lan = Lan(v, dev, { d -> links.any { it.dev == d } }, listOf(InetAddress.getByName("127.255.255.255")), 47999) { s, d -> val l = Link(Link.Kind.WIFI, s.getInputStream(), s.getOutputStream(), s, out, { l, x -> val sn = Wire.unpack(v.open(x)!!); l.dev = sn.dev; edit { it.merge(sn.book, System.currentTimeMillis()) } }, { links.remove(it) }); l.dev = d; links.add(l); l.open() } }
        val a = P("aaaaaaaa"); val b = P("bbbbbbbb"); a.edit { it.add("first", listOf("milk"), a.c) }; b.edit { it.add("first", listOf("eggs"), b.c) }
        fun until(what: String, f: () -> Boolean) { val end = System.nanoTime() + 20_000_000_000; while (!f()) { assertTrue(what, System.nanoTime() < end); Thread.sleep(20) } }
        try { until("first sync") { a.b.open("first").size == 2 && a.b.digest == b.b.digest }; val id = a.b.open("first")[0].id; b.edit { it.tick(id, true, b.c) }; until("tick") { a.b.items[id]!!.done.v }
            a.links.toList().forEach { it.close() }; a.edit { it.add("first", listOf("tea"), a.c) }; until("reconnect") { b.b.digest == a.b.digest && b.b.open("first").any { it.text.v == "tea" } } } finally { a.lan.stop(); b.lan.stop() }
    }
}
