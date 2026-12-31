package com.ab0x.qaema.core

/** When and where something was changed. The later stamp wins on every phone, so all phones settle on the same answer. */
data class Stamp(val ms: Long, val n: Int, val dev: String) : Comparable<Stamp> {
    override fun compareTo(other: Stamp): Int = compareValuesBy(this, other, { it.ms }, { it.n }, { it.dev })
}

/** Hands out stamps that always move forward, even if this phone's clock is behind the other's. */
class Clock(val dev: String, private val now: () -> Long = System::currentTimeMillis) {
    private var ms = 0L
    private var n = 0
    @Synchronized fun tick(): Stamp {
        val t = now()
        if (t > ms) { ms = t; n = 0 } else n++
        return Stamp(ms, n, dev)
    }
    @Synchronized fun see(s: Stamp) { if (s.ms > ms || (s.ms == ms && s.n > n)) { ms = s.ms; n = s.n } }
}

/** One value and when it was last set. Each value merges by itself: renaming here and ticking there keeps both. */
data class Reg<T>(val v: T, val at: Stamp) {
    fun join(o: Reg<T>): Reg<T> = if (o.at > at) o else this
}

/** [del] is set to false when the item is added, so its stamp also says who added it and when. */
data class Item(val id: String, val list: Reg<String>, val text: Reg<String>, val note: Reg<String>, val done: Reg<Boolean>, val pos: Reg<Double>, val del: Reg<Boolean>) {
    val live get() = !del.v
    val addedBy get() = del.at.dev
    val tickedBy get() = done.at.dev
    fun join(o: Item) = Item(id, list.join(o.list), text.join(o.text), note.join(o.note), done.join(o.done), pos.join(o.pos), del.join(o.del))
    fun newest() = maxOf(maxOf(list.at, text.at, note.at), maxOf(done.at, pos.at, del.at))
}

data class Sheet(val id: String, val name: Reg<String>, val pos: Reg<Double>, val del: Reg<Boolean>) {
    fun join(o: Sheet) = Sheet(id, name.join(o.name), pos.join(o.pos), del.join(o.del))
    fun newest() = maxOf(name.at, pos.at, del.at)
}

/** Something another person did that is worth telling: these texts were added to this list. */
data class News(val list: String, val listName: String, val dev: String, val texts: List<String>)

/** Every list and item, including deleted ones, which are remembered for a while so that they stay deleted everywhere. */
data class Book(val sheets: Map<String, Sheet> = emptyMap(), val items: Map<String, Item> = emptyMap()) {

    /** A deleted list comes back if someone added to it after it was deleted, so nobody's new items vanish. */
    fun gone(s: Sheet) = s.del.v && items.values.none { it.list.v == s.id && it.live && it.del.at > s.del.at }

    val lists: List<Sheet> by lazy { sheets.values.filter { !gone(it) }.sortedWith(compareBy({ it.pos.v }, { it.id })) }
    private val byList: Map<String, List<Item>> by lazy { items.values.filter { it.live }.groupBy { it.list.v } }
    fun list(id: String) = lists.find { it.id == id }
    fun open(list: String): List<Item> = byList[list].orEmpty().filter { !it.done.v }.sortedWith(compareBy({ it.pos.v }, { it.id }))
    fun ticked(list: String): List<Item> = byList[list].orEmpty().filter { it.done.v }.sortedWith(compareByDescending<Item> { it.done.at }.thenBy { it.id })

    /** A fingerprint of what people can see. Two phones with the same fingerprint show the same lists. */
    val digest: Long by lazy {
        val h = java.security.MessageDigest.getInstance("SHA-256")
        fun put(s: String) { val b = s.toByteArray(); h.update(byteArrayOf((b.size shr 8).toByte(), b.size.toByte())); h.update(b) }
        for (s in lists) {
            put(s.id); put(s.name.v); put(s.pos.v.toString())
            for (i in byList[s.id].orEmpty().sortedBy { it.id }) { put(i.id); put(i.text.v); put(i.note.v); put(i.pos.v.toString()); put(if (i.done.v) "1" else "0") }
        }
        java.nio.ByteBuffer.wrap(h.digest()).long
    }

    fun newest(): Stamp? = (sheets.values.map { it.newest() } + items.values.map { it.newest() }).maxOrNull()

    /** Combines two copies. The order and number of merges never matter. Returns this same object when nothing is new. */
    fun merge(o: Book, now: Long): Book {
        val s = HashMap(sheets); for ((k, v) in o.sheets) s[k] = s[k]?.join(v) ?: v
        val i = HashMap(items); for ((k, v) in o.items) i[k] = i[k]?.join(v) ?: v
        val r = Book(s, i).forget(now)
        return if (r == this) this else r
    }

    /** Drops what was deleted more than [KEEP] ago. */
    fun forget(now: Long): Book {
        val edge = now - KEEP
        val s = sheets.filterValues { !(gone(it) && it.del.at.ms < edge) }
        val i = items.filterValues { !(it.del.v && it.del.at.ms < edge) && !(it.list.v !in s && it.newest().ms < edge) }
        return if (s.size == sheets.size && i.size == items.size) this else Book(s, i)
    }

    // ---- What people do ----

    fun addList(id: String, name: String, c: Clock): Book {
        val at = c.tick()
        return put(Sheet(id, Reg(name.tidy(), at), Reg((lists.maxOfOrNull { it.pos.v } ?: 0.0) + 1, at), Reg(false, at)))
    }
    fun renameList(id: String, name: String, c: Clock): Book = sheets[id]?.takeIf { name.tidy().isNotEmpty() && it.name.v != name.tidy() }?.let { put(it.copy(name = Reg(name.tidy(), c.tick()))) } ?: this
    fun deleteList(id: String, c: Clock): Book = sheets[id]?.let { put(it.copy(del = Reg(true, c.tick()))) } ?: this
    fun restoreList(id: String, c: Clock): Book = sheets[id]?.let { put(it.copy(del = Reg(false, c.tick()))) } ?: this

    /**
     * Adds texts to a list. One that is already waiting there is left alone, and one that was ticked is brought back.
     * The id comes from the text, so two people who both write "milk" while apart end up with one milk.
     */
    fun add(list: String, texts: List<String>, c: Clock): Book {
        var b = this
        for (raw in texts) {
            val t = raw.tidy(); if (t.isEmpty()) continue
            val key = plain(t); val here = b.items.values.filter { it.live && it.list.v == list && plain(it.text.v) == key }
            if (here.any { !it.done.v }) continue
            val end = (b.open(list).lastOrNull()?.pos?.v ?: 0.0) + 1
            val back = here.maxByOrNull { it.done.at }
            if (back != null) { val at = c.tick(); b = b.put(back.copy(done = Reg(false, at), pos = Reg(end, at))); continue }
            var n = 0; var id: String
            while (true) { id = idOf(list, key, n++); val old = b.items[id] ?: break; if (old.del.v) break }
            val at = c.tick()
            b = b.put(Item(id, Reg(list, at), Reg(t, at), Reg("", at), Reg(false, at), Reg(end, at), Reg(false, at)))
        }
        return b
    }
    fun tick(id: String, on: Boolean, c: Clock): Book = items[id]?.takeIf { it.done.v != on }?.let { put(it.copy(done = Reg(on, c.tick()))) } ?: this
    fun change(id: String, text: String, note: String, c: Clock): Book {
        var i = items[id] ?: return this
        if (text.tidy().isNotEmpty() && text.tidy() != i.text.v) i = i.copy(text = Reg(text.tidy(), c.tick()))
        if (note.tidy() != i.note.v) i = i.copy(note = Reg(note.tidy(), c.tick()))
        return if (i === items[id]) this else put(i)
    }
    fun delete(ids: Collection<String>, c: Clock): Book = ids.mapNotNull { items[it] }.filter { it.live }.fold(this) { b, i -> b.put(i.copy(del = Reg(true, c.tick()))) }
    fun restore(ids: Collection<String>, c: Clock): Book = ids.mapNotNull { items[it] }.filter { it.del.v }.fold(this) { b, i -> b.put(i.copy(del = Reg(false, c.tick()))) }
    fun untickAll(list: String, c: Clock): Book = ticked(list).fold(this) { b, i -> b.put(i.copy(done = Reg(false, c.tick()))) }
    /** Puts an item between two others of the same list. Null means the start or the end. */
    fun move(id: String, after: String?, before: String?, c: Clock): Book {
        val i = items[id] ?: return this; val a = after?.let { items[it]?.pos?.v }; val z = before?.let { items[it]?.pos?.v }
        val p = when { a != null && z != null -> (a + z) / 2; a != null -> a + 1; z != null -> z - 1; else -> return this }
        return if (p == i.pos.v) this else put(i.copy(pos = Reg(p, c.tick())))
    }

    /** Things bought before that fit what is being typed and are not already waiting in this list. */
    fun suggest(list: String, typed: String, max: Int = 6): List<String> {
        val q = plain(typed.tidy()); val waiting = open(list).map { plain(it.text.v) }.toSet()
        return items.values.filter { it.done.v }.sortedByDescending { it.done.at }.distinctBy { plain(it.text.v) }
            .filter { val p = plain(it.text.v); p !in waiting && p != q && (q.isEmpty() || p.startsWith(q) || p.contains(" $q")) }.take(max).map { it.text.v }
    }

    /** What other people added between [old] and this copy. */
    fun newsSince(old: Book, me: String): List<News> = lists.flatMap { s ->
        val had = old.open(s.id).map { it.id }.toSet()
        open(s.id).filter { it.id !in had }.mapNotNull { i -> val who = maxOf(i.del.at, i.done.at).dev; if (who == me) null else who to i.text.v }
            .groupBy({ it.first }, { it.second }).map { (who, t) -> News(s.id, s.name.v, who, t) }
    }

    private fun put(i: Item) = copy(items = items + (i.id to i))
    private fun put(s: Sheet) = copy(sheets = sheets + (s.id to s))

    companion object {
        const val KEEP = 90L * 24 * 3600 * 1000
        const val LONGEST = 300
        /** The list every phone starts with has one fixed id, so two phones that join do not end up with it twice. */
        fun first(name: String, dev: String): Book { val at = Stamp(0, 0, dev); return Book(mapOf("first" to Sheet("first", Reg(name, at), Reg(0.0, at), Reg(false, at)))) }
        private fun idOf(list: String, key: String, n: Int): String =
            java.security.MessageDigest.getInstance("SHA-256").digest("$list\n$key\n$n".toByteArray()).take(8).joinToString("") { "%02x".format(it) }
    }
}

fun String.tidy() = trim().replace(Regex("\\s+"), " ").let { if (it.length <= Book.LONGEST) it else it.take(Book.LONGEST).trimEnd() }

/** The same word written in slightly different ways: case, Arabic vowel marks, alef and hamza forms, teh marbuta. */
fun plain(s: String): String = buildString {
    for (ch in s.lowercase()) when (ch) {
        in '\u064B'..'\u0652', '\u0640', '\u0670' -> {}
        'أ', 'إ', 'آ', 'ٱ' -> append('ا')
        'ة' -> append('ه')
        'ى' -> append('ي')
        in '٠'..'٩' -> append('0' + (ch - '٠'))
        else -> append(ch)
    }
}

/** Splits pasted text into items: one per line, without bullets, numbering or tick boxes. */
fun splitLines(s: String): List<String> = s.lines().map { it.trim().replace(Regex("^(?:[-*•●▪☐☑✓✔✅]|\\[[ xX]?]|\\d{1,2}[.)](?=\\s))\\s*"), "").tidy() }.filter { it.isNotEmpty() }.take(200)
