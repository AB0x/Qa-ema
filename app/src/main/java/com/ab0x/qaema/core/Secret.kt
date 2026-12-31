package com.ab0x.qaema.core

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** The twelve-character code that links phones. Eleven are random and the last one catches typing mistakes. */
object Code {
    private const val ABC = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    const val LINK = "qaema://join/"
    private fun check(s: String) = ABC[s.foldIndexed(7) { i, a, c -> (a * 5 + ABC.indexOf(c) * (2 * i + 1)) % 32 }]
    fun make(r: SecureRandom = SecureRandom()): String { val s = (1..11).map { ABC[r.nextInt(32)] }.joinToString(""); return s + check(s) }
    /** Accepts lower case, spaces, dashes and look-alike letters. Null if it cannot be a code. */
    fun clean(s: String): String? {
        val t = s.uppercase().replace('O', '0').replace('I', '1').replace('L', '1').filter { it.isLetterOrDigit() }
        return t.takeIf { it.length == 12 && it.all { c -> c in ABC } && check(it.take(11)) == it.last() }
    }
    fun show(c: String) = c.chunked(4).joinToString(" ")
    fun link(c: String) = LINK + c
    /** Finds a code in a scanned square or a shared message. Only the app's own link counts, so ordinary text is never mistaken for one. */
    fun find(s: String): String? = s.substringAfter(LINK, "").takeWhile { it.isLetterOrDigit() }.let(::clean)
}

/** Locks everything that leaves the phone. Only phones that were given the code can open it, and a changed message is refused. */
class Vault(private val master: ByteArray) {
    private fun mac(k: ByteArray, x: ByteArray) = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(k, "HmacSHA256")) }.doFinal(x)
    private fun grow(label: String) = mac(master, label.toByteArray())
    private val key = SecretKeySpec(grow("lists"), "AES")
    private val radio = grow("radio")
    private val rnd = SecureRandom()
    val topic = grow("topic").copyOf(16).joinToString("") { "%02x".format(it) }

    fun seal(x: ByteArray): ByteArray {
        val iv = ByteArray(12).also(rnd::nextBytes)
        return iv + Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv)) }.doFinal(x)
    }
    fun open(b: ByteArray): ByteArray? = runCatching {
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, b, 0, 12)) }.doFinal(b, 12, b.size - 12)
    }.getOrNull()

    /** The Bluetooth announcement: which channel to call, and who is calling, readable only by phones with the code. 14 bytes. */
    fun badge(channel: Int, dev: String): ByteArray {
        val nonce = ByteArray(2).also(rnd::nextBytes)
        val body = byteArrayOf((channel shr 8).toByte(), channel.toByte()) + ByteArray(4) { dev.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        return nonce + mix(nonce, body) + mac(radio, nonce + body).copyOf(6)
    }
    fun readBadge(b: ByteArray): Pair<Int, String>? {
        if (b.size != 14) return null
        val nonce = b.copyOf(2); val body = mix(nonce, b.copyOfRange(2, 8))
        if (!mac(radio, nonce + body).copyOf(6).contentEquals(b.copyOfRange(8, 14))) return null
        return (((body[0].toInt() and 255) shl 8) or (body[1].toInt() and 255)) to body.drop(2).joinToString("") { "%02x".format(it) }
    }
    private fun mix(nonce: ByteArray, x: ByteArray): ByteArray { val p = mac(radio, nonce + "pad".toByteArray()); return ByteArray(x.size) { (x[it].toInt() xor p[it].toInt()).toByte() } }

    companion object {
        fun master(code: String): ByteArray = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(code.toCharArray(), "qaema one".toByteArray(), 200_000, 256)).encoded
    }
}
