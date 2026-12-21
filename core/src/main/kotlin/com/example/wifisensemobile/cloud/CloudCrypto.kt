package com.example.wifisensemobile.cloud

import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

open class CloudCryptoException(message: String) : Exception(message)

/** A bundle that decrypted fine but holds impossible values (a crafted or damaged share). */
class InvalidBundleException(message: String) : CloudCryptoException(message)

/**
 * Encryption for everything that leaves the phone. Object layout: `[format version: 1 byte][nonce: 12 bytes][AES-256-GCM ciphertext + 16-byte tag]`.
 * The associated data is the object id plus the version, so a blob cannot be swapped for another object or passed off as another version.
 */
object CloudCrypto {
    const val VERSION = 1
    const val KEY_BYTES = 32
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private val random = SecureRandom()

    fun randomKey(): ByteArray = ByteArray(KEY_BYTES).also(random::nextBytes)

    private fun aad(objectId: String, version: Int) = (objectId + "|v" + version).toByteArray(Charsets.UTF_8)

    fun seal(key: ByteArray, plaintext: ByteArray, objectId: String): ByteArray {
        require(key.size == KEY_BYTES) { "key must be 32 bytes" }
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)   // random 96-bit nonce per object
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        c.updateAAD(aad(objectId, VERSION))
        return byteArrayOf(VERSION.toByte()) + nonce + c.doFinal(plaintext)
    }

    /** Throws [CloudCryptoException] for a wrong key, a changed byte, another object id or an unknown version. */
    fun open(key: ByteArray, sealed: ByteArray, objectId: String): ByteArray {
        if (key.size != KEY_BYTES) throw CloudCryptoException("bad key")
        if (sealed.size < 1 + NONCE_BYTES + TAG_BITS / 8) throw CloudCryptoException("too short")
        val version = sealed[0].toInt()
        if (version != VERSION) throw CloudCryptoException("unsupported version $version")
        try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, sealed.copyOfRange(1, 1 + NONCE_BYTES)))
            c.updateAAD(aad(objectId, version))
            return c.doFinal(sealed, 1 + NONCE_BYTES, sealed.size - 1 - NONCE_BYTES)
        } catch (e: GeneralSecurityException) {
            throw CloudCryptoException("wrong key or damaged data")
        }
    }
}

/**
 * The user's data key, wrapped by a key derived from the recovery passphrase.
 * KDF: PBKDF2-HMAC-SHA256, 600 000 iterations (Argon2id has no small pure-JVM implementation without a new dependency; the
 * iteration count is stored in the record so it can be raised later). Records below [MIN_ITERATIONS] are refused.
 */
object KeyWrap {
    const val ITERATIONS = 600_000
    const val MIN_ITERATIONS = 310_000
    private const val SALT_BYTES = 16
    private val random = SecureRandom()

    /** Layout: `[iterations: 4 bytes big-endian][salt: 16 bytes][sealed data key]`. The server may store it: it is useless without the passphrase. */
    fun wrap(dataKey: ByteArray, passphrase: String, iterations: Int = ITERATIONS): ByteArray {
        require(iterations >= MIN_ITERATIONS) { "too few iterations" }
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val kek = derive(passphrase, salt, iterations)
        val head = intBytes(iterations) + salt
        return head + CloudCrypto.seal(kek, dataKey, "key-wrap:" + hex(head))
    }

    fun unwrap(record: ByteArray, passphrase: String): ByteArray {
        if (record.size < 4 + SALT_BYTES + 1) throw CloudCryptoException("too short")
        val iterations = ((record[0].toInt() and 0xFF) shl 24) or ((record[1].toInt() and 0xFF) shl 16) or ((record[2].toInt() and 0xFF) shl 8) or (record[3].toInt() and 0xFF)
        if (iterations < MIN_ITERATIONS || iterations > 10_000_000) throw CloudCryptoException("bad iteration count")
        val head = record.copyOfRange(0, 4 + SALT_BYTES)
        val kek = derive(passphrase, head.copyOfRange(4, head.size), iterations)
        return CloudCrypto.open(kek, record.copyOfRange(head.size, record.size), "key-wrap:" + hex(head))
    }

    private fun derive(passphrase: String, salt: ByteArray, iterations: Int): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(passphrase.toCharArray(), salt, iterations, 256)).encoded

    private fun intBytes(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
}

/** `wifisense://s/<objectId>#k=<key>`: the key is in the fragment, which the app reads locally and never sends to a server. */
data class ShareLink(val objectId: String, val key: ByteArray) {
    fun toUrl(): String = "$SCHEME://s/$objectId#k=" + Base64.getUrlEncoder().withoutPadding().encodeToString(key)

    companion object {
        const val SCHEME = "wifisense"

        fun parse(url: String): ShareLink? {
            val m = Regex("^$SCHEME://s/([A-Za-z0-9_-]{16,64})#k=([A-Za-z0-9_-]{43})$").matchEntire(url.trim()) ?: return null
            val key = try { Base64.getUrlDecoder().decode(m.groupValues[2]) } catch (_: IllegalArgumentException) { return null }
            return if (key.size == CloudCrypto.KEY_BYTES) ShareLink(m.groupValues[1], key) else null
        }

        fun newObjectId(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(24).also { SecureRandom().nextBytes(it) })
    }

    override fun equals(other: Any?) = other is ShareLink && other.objectId == objectId && other.key.contentEquals(key)
    override fun hashCode() = objectId.hashCode()
}

/** Rough passphrase hint for the setup screen: length and variety, not a security proof. */
object PassphraseStrength {
    enum class Level(val label: String) { TOO_SHORT("Too short (use at least 12 characters)"), WEAK("Weak"), OK("Good"), STRONG("Strong") }

    fun rate(p: String): Level {
        if (p.length < 12) return Level.TOO_SHORT
        val classes = listOf(p.any { it.isLowerCase() }, p.any { it.isUpperCase() }, p.any { it.isDigit() }, p.any { !it.isLetterOrDigit() }).count { it }
        val words = p.trim().split(Regex("\\s+")).size
        val score = p.length + classes * 3 + (if (words >= 4) 6 else 0) - (if (p.toSet().size < 6) 12 else 0)
        return when { score < 18 -> Level.WEAK; score < 26 -> Level.OK; else -> Level.STRONG }
    }
}
