package com.example.wifisensemobile.mesh

import java.math.BigInteger
import java.security.SecureRandom
import java.util.Base64

/**
 * What a helper needs to join: a short public [code] (found in the host's Nearby endpoint name) and the 128-bit [secret]
 * (never sent over the air; it signs every message). Carried by the QR code, or typed as code + [words].
 */
class JoinPayload(val code: String, val secret: ByteArray) {
    fun toQr(): String = "wsm1:$code:" + Base64.getUrlEncoder().withoutPadding().encodeToString(secret)

    /** The secret as 11 pronounceable four-letter words (132 bits for 128 bits of secret: the rest is zero padding). */
    fun words(): String = SecretWords.encode(secret)

    companion object {
        const val CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

        fun create(rnd: SecureRandom = SecureRandom()) =
            JoinPayload(String(CharArray(4) { CODE_CHARS[rnd.nextInt(CODE_CHARS.length)] }), Validate.newSecret())

        fun fromQr(text: String): JoinPayload? {
            val p = text.trim().split(":")
            if (p.size != 3 || p[0] != "wsm1" || !validCode(p[1])) return null
            val s = try { Base64.getUrlDecoder().decode(p[2]) } catch (e: IllegalArgumentException) { return null }
            return if (s.size == 16) JoinPayload(p[1], s) else null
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

/** 12 bits per word: two syllables of 6 bits (16 consonants x 4 vowels). 6 such words would only carry 72 bits, so the secret takes 11. */
object SecretWords {
    private const val CONSONANTS = "bdfghjklmnprstvz"
    private const val VOWELS = "aeio"
    private const val WORDS = 11

    private fun syl(i: Int) = "${CONSONANTS[i / 4]}${VOWELS[i % 4]}"

    fun encode(secret: ByteArray): String {
        require(secret.size == 16)
        val n = BigInteger(1, secret).shiftLeft(WORDS * 12 - 128)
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
        if (n.and(BigInteger.valueOf(15)) != BigInteger.ZERO) return null       // the 4 padding bits must be zero
        val bytes = n.shiftRight(WORDS * 12 - 128).toByteArray()
        return ByteArray(16) { i -> bytes.getOrElse(bytes.size - 16 + i) { 0 } }
    }

    private fun idx(c: Char, v: Char): Int? {
        val a = CONSONANTS.indexOf(c); val b = VOWELS.indexOf(v)
        return if (a < 0 || b < 0) null else a * 4 + b
    }
}
