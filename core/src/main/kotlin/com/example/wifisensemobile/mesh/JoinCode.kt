package com.example.wifisensemobile.mesh

import java.math.BigInteger
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * What a helper needs to join: a short public [code] (found in the host's Nearby endpoint name) and a 72-bit [seed]
 * (never sent over the air). The 128-bit HMAC [secret] is stretched from the seed (PBKDF2, salt = the code), so the QR
 * and the typed 6 words (the same 72 bits) end with the same key. Typing 72 bits is fine for a short-lived local session.
 */
class JoinPayload(val code: String, val seed: ByteArray) {
    init { require(seed.size == SEED_BYTES) }

    /** Stretched on first use (about a tenth of a second); the QR and the words show only the seed. */
    val secret: ByteArray by lazy { Pbkdf2.hmacSha256(seed, "wsm2:$code".toByteArray(), ITERATIONS, 16) }

    fun toQr(): String = "wsm2:$code:" + Base64.getUrlEncoder().withoutPadding().encodeToString(seed)

    /** The seed as 6 pronounceable four-letter words (12 bits each, exactly 72 bits). */
    fun words(): String = SecretWords.encode(seed)

    companion object {
        const val CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        const val SEED_BYTES = 9
        const val ITERATIONS = 100_000

        fun create(rnd: SecureRandom = SecureRandom()) =
            JoinPayload(String(CharArray(4) { CODE_CHARS[rnd.nextInt(CODE_CHARS.length)] }), ByteArray(SEED_BYTES).also { rnd.nextBytes(it) })

        fun fromQr(text: String): JoinPayload? {
            val p = text.trim().split(":")
            if (p.size != 3 || p[0] != "wsm2" || !validCode(p[1])) return null
            val s = try { Base64.getUrlDecoder().decode(p[2]) } catch (e: IllegalArgumentException) { return null }
            return if (s.size == SEED_BYTES) JoinPayload(p[1], s) else null
        }

        /** Typed fallback: the code plus the words (any case, separated by spaces or dashes). */
        fun fromTyped(code: String, words: String): JoinPayload? {
            val c = code.trim().uppercase()
            val s = SecretWords.decode(words) ?: return null
            return if (validCode(c)) JoinPayload(c, s) else null
        }

        fun validCode(c: String) = c.length == 4 && c.all { it in CODE_CHARS }
    }
}

/** PBKDF2-HMAC-SHA256 on raw bytes (the JDK's PBEKeySpec only takes text). Output of at most one block (32 bytes). */
internal object Pbkdf2 {
    fun hmacSha256(password: ByteArray, salt: ByteArray, iterations: Int, length: Int): ByteArray {
        require(length <= 32)
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(password, "HmacSHA256")) }
        var u = mac.doFinal(salt + byteArrayOf(0, 0, 0, 1))
        val t = u.copyOf()
        repeat(iterations - 1) { u = mac.doFinal(u); for (i in t.indices) t[i] = (t[i].toInt() xor u[i].toInt()).toByte() }
        return t.copyOf(length)
    }
}

/** 12 bits per word: two syllables of 6 bits (16 consonants x 4 vowels). 6 words carry exactly the 72-bit seed. */
object SecretWords {
    private const val CONSONANTS = "bdfghjklmnprstvz"
    private const val VOWELS = "aeio"
    private const val WORDS = 6

    private fun syl(i: Int) = "${CONSONANTS[i / 4]}${VOWELS[i % 4]}"

    fun encode(seed: ByteArray): String {
        require(seed.size == JoinPayload.SEED_BYTES)
        val n = BigInteger(1, seed)
        return (WORDS - 1 downTo 0).joinToString(" ") { w ->
            val v = n.shiftRight(w * 12).toInt() and 0xFFF
            syl(v shr 6) + syl(v and 63)
        }
    }

    fun decode(text: String): ByteArray? {
        val words = text.lowercase().split(Regex("[\\s-]+")).filter { it.isNotEmpty() }
        if (words.size != WORDS) return null
        var n = BigInteger.ZERO
        for (w in words) {
            if (w.length != 4) return null
            val a = idx(w[0], w[1]) ?: return null
            val b = idx(w[2], w[3]) ?: return null
            n = n.shiftLeft(12).or(BigInteger.valueOf((a * 64 + b).toLong()))
        }
        val bytes = n.toByteArray()
        return ByteArray(JoinPayload.SEED_BYTES) { i -> bytes.getOrElse(bytes.size - JoinPayload.SEED_BYTES + i) { 0 } }
    }

    private fun idx(c: Char, v: Char): Int? {
        val a = CONSONANTS.indexOf(c); val b = VOWELS.indexOf(v)
        return if (a < 0 || b < 0) null else a * 4 + b
    }
}
