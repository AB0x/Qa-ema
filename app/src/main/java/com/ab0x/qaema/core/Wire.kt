package com.ab0x.qaema.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

/** Everything one phone knows, with its owner's name and when it was sent. Phones only ever exchange whole copies, so a lost message costs nothing. */
data class Snap(val dev: String, val name: String, val sent: Long, val book: Book)

object Wire {
    private const val VERSION = 1
    private const val BIGGEST = 8 shl 20

    fun pack(s: Snap): ByteArray {
        val raw = ByteArrayOutputStream(); val o = DataOutputStream(raw)
        o.writeByte(VERSION); o.writeUTF(s.dev); o.writeUTF(s.name); o.writeLong(s.sent)
        o.writeInt(s.book.sheets.size); for (x in s.book.sheets.values) o.part { writeUTF(x.id); text(x.name); num(x.pos); flag(x.del) }
        o.writeInt(s.book.items.size); for (x in s.book.items.values) o.part { writeUTF(x.id); text(x.list); text(x.text); text(x.note); flag(x.done); num(x.pos); flag(x.del) }
        val z = ByteArrayOutputStream(); DeflaterOutputStream(z).use { it.write(raw.toByteArray()) }
        // Rounded up so that the size on the wire does not give away each small edit.
        return z.toByteArray().let { it.copyOf((it.size + 255) / 256 * 256) }
    }

    fun unpack(b: ByteArray): Snap {
        val raw = InflaterInputStream(ByteArrayInputStream(b)).use { z ->
            val out = ByteArrayOutputStream(); val buf = ByteArray(8192)
            while (true) { val n = z.read(buf); if (n < 0) break; out.write(buf, 0, n); require(out.size() <= BIGGEST) { "Too big" } }
            out.toByteArray()
        }
        val i = DataInputStream(ByteArrayInputStream(raw))
        require(i.readUnsignedByte() >= VERSION) { "Unknown version" }
        val dev = i.readUTF(); val name = i.readUTF(); val sent = i.readLong()
        val sheets = HashMap<String, Sheet>(); repeat(i.count()) { i.part { val s = Sheet(readUTF(), text(), num(), flag()); sheets[s.id] = s } }
        val items = HashMap<String, Item>(); repeat(i.count()) { i.part { val x = Item(readUTF(), text(), text(), text(), flag(), num(), flag()); items[x.id] = x } }
        return Snap(dev, name, sent, Book(sheets, items))
    }

    // Each record carries its own length, so a newer app may add fields at the end and an older one skips them.
    private fun DataOutputStream.part(f: DataOutputStream.() -> Unit) { val b = ByteArrayOutputStream(); DataOutputStream(b).f(); writeInt(b.size()); write(b.toByteArray()) }
    private fun DataInputStream.part(f: DataInputStream.() -> Unit) { val n = readInt(); require(n in 0..available()) { "Bad length" }; val b = ByteArray(n); readFully(b); DataInputStream(ByteArrayInputStream(b)).f() }
    private fun DataInputStream.count() = readInt().also { require(it in 0..200_000) { "Bad count" } }

    private fun DataOutputStream.stamp(s: Stamp) { writeLong(s.ms); writeInt(s.n); writeUTF(s.dev) }
    private fun DataInputStream.stamp() = Stamp(readLong(), readInt(), readUTF())
    private fun DataOutputStream.text(r: Reg<String>) { writeUTF(r.v); stamp(r.at) }
    private fun DataInputStream.text() = Reg(readUTF(), stamp())
    private fun DataOutputStream.num(r: Reg<Double>) { writeDouble(r.v); stamp(r.at) }
    private fun DataInputStream.num() = Reg(readDouble().also { require(!it.isNaN() && !it.isInfinite()) }, stamp())
    private fun DataOutputStream.flag(r: Reg<Boolean>) { writeBoolean(r.v); stamp(r.at) }
    private fun DataInputStream.flag() = Reg(readBoolean(), stamp())
}
