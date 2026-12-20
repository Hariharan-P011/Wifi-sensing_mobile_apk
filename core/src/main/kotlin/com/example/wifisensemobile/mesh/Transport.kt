package com.example.wifisensemobile.mesh

/** What a phone's radio link reports. Peer ids are opaque (Nearby endpoint ids on Android). */
interface MeshListener {
    /** A peer wants to connect. [digits] is Nearby's authentication code, shown on both phones; nothing flows until [MeshTransport.accept]. */
    fun onConnectionRequest(peer: String, name: String, digits: String)
    fun onConnected(peer: String)
    fun onPayload(peer: String, bytes: ByteArray)
    fun onDisconnected(peer: String)
    fun onError(text: String)
}

/**
 * The link between phones. Android wraps Nearby Connections (P2P_STAR, Bluetooth only); tests use [SimTransport].
 * The host advertises under a short [code]; a helper discovers that code and requests the connection itself.
 */
interface MeshTransport {
    var listener: MeshListener?
    fun startAdvertising(code: String, name: String)
    fun startDiscovery(code: String, name: String)
    fun accept(peer: String)
    fun reject(peer: String)
    fun disconnect(peer: String)
    fun send(peer: String, bytes: ByteArray)
    /** Stops advertising, discovery and every connection. */
    fun stop()
}

/** Splits a message into chunks of at most [maxChunk] bytes (Nearby bytes payloads are limited to 32 KB) and puts it back together. */
object Chunker {
    private const val HEAD = 3     // message id, chunk index, chunk count... as bytes (messages stay below 256 chunks)

    fun split(msgId: Int, data: ByteArray, maxChunk: Int): List<ByteArray> {
        val body = maxChunk - HEAD
        val n = maxOf(1, (data.size + body - 1) / body)
        require(n < 256) { "message too large" }
        return (0 until n).map { i -> byteArrayOf(msgId.toByte(), i.toByte(), n.toByte()) + data.copyOfRange(i * body, minOf(data.size, (i + 1) * body)) }
    }

    /** One per peer. [add] returns the whole message when the last chunk arrives, else null; a message above [maxBytes] is discarded. */
    class Reassembler(private val maxBytes: Int = Codec.MAX_PREVIEW_BYTES + Codec.HEADER) {
        private var id = -1
        private var parts = arrayOfNulls<ByteArray>(0)
        private var size = 0

        fun add(chunk: ByteArray): ByteArray? {
            if (chunk.size < HEAD) return null
            val mid = chunk[0].toInt() and 255; val idx = chunk[1].toInt() and 255; val n = chunk[2].toInt() and 255
            if (n == 0 || idx >= n) return null
            if (mid != id || parts.size != n) { id = mid; parts = arrayOfNulls(n); size = 0 }
            if (parts[idx] == null) { parts[idx] = chunk.copyOfRange(HEAD, chunk.size); size += chunk.size - HEAD }
            if (size > maxBytes) { parts = arrayOfNulls(0); id = -1; return null }
            if (parts.any { it == null }) return null
            val out = parts.fold(ByteArray(0)) { a, b -> a + b!! }
            parts = arrayOfNulls(0); id = -1
            return out
        }
    }
}
