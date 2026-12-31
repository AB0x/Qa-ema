package com.ab0x.qaema.device

import android.content.Context
import android.os.Build
import android.util.AtomicFile
import com.ab0x.qaema.core.*
import com.ab0x.qaema.ui.Look
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom

/** Another phone that shares the lists. [digest] is what it was showing when it last wrote, at [sent]. [heard] is when that arrived here. */
data class Peer(val dev: String, val name: String, val digest: Long, val sent: Long, val heard: Long)

class Store(private val c: Context) {
    private val p = c.getSharedPreferences("qaema", Context.MODE_PRIVATE)
    private val file = AtomicFile(File(c.filesDir, "lists.bin"))

    val dev: String = p.getString("dev", null) ?: ByteArray(4).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }.also { p.edit().putString("dev", it).commit() }

    fun load(): Book? {
        if (!file.baseFile.exists()) return null
        return runCatching { Wire.unpack(file.readFully()).book }.getOrElse { runCatching { file.baseFile.copyTo(File(c.filesDir, "lists-unreadable.bin"), true) }; null }
    }
    fun save(b: Book) { val o = file.startWrite(); try { o.write(Wire.pack(Snap(dev, "", 0, b))); file.finishWrite(o) } catch (e: Exception) { file.failWrite(o) } }

    var name: String get() = p.getString("name", null) ?: Build.MODEL.take(24); set(v) = p.edit().putString("name", v.trim().take(24).ifEmpty { null }).apply()
    val code: String get() = p.getString("code", null) ?: Code.make().also { p.edit().putString("code", it).apply() }
    var master: ByteArray?
        get() = p.getString("master", null)?.let { h -> ByteArray(h.length / 2) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() } }
        set(v) = p.edit().putString("master", v?.joinToString("") { "%02x".format(it) }).apply()
    fun useCode(code: String?) = p.edit().putString("code", code).remove("master").remove("peers").apply()

    /** A phone taken off the list stays off until it writes something newer. */
    fun hide(p1: Peer) { p.edit().putLong("hide_${p1.dev}", p1.sent).apply(); peers = peers - p1.dev }
    fun hidden(dev: String, sent: Long) = sent <= p.getLong("hide_$dev", -1)

    var shared: Boolean get() = p.getBoolean("shared", false); set(v) = p.edit().putBoolean("shared", v).apply()
    var internet: Boolean get() = p.getBoolean("internet", true); set(v) = p.edit().putBoolean("internet", v).apply()
    var nearby: Boolean get() = p.getBoolean("nearby", true); set(v) = p.edit().putBoolean("nearby", v).apply()
    var instant: Boolean get() = p.getBoolean("instant", false); set(v) = p.edit().putBoolean("instant", v).apply()
    var server: String get() = p.getString("server", "") ?: ""; set(v) = p.edit().putString("server", v.trim()).apply()
    var look: Look get() = Look(p.getFloat("look_space", Look().space).coerceIn(0f, 1f), p.getInt("look_size", Look().size).coerceIn(Look.sizes), p.getInt("look_color", 0)); set(v) = p.edit().putFloat("look_space", v.space).putInt("look_size", v.size).putInt("look_color", v.color).apply()
    var lastList: String? get() = p.getString("last", null); set(v) = p.edit().putString("last", v).apply()

    var peers: Map<String, Peer>
        get() = runCatching { JSONArray(p.getString("peers", "[]")).let { a -> List(a.length()) { a.getJSONObject(it).run { Peer(getString("dev"), getString("name"), getLong("digest"), getLong("sent"), getLong("heard")) } } }.associateBy { it.dev } }.getOrDefault(emptyMap())
        set(v) = p.edit().putString("peers", JSONArray(v.values.map { JSONObject().put("dev", it.dev).put("name", it.name).put("digest", it.digest).put("sent", it.sent).put("heard", it.heard) }).toString()).apply()
}
