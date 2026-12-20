package com.example.wifisensemobile.mesh

import java.util.PriorityQueue
import java.util.Random

/** Virtual-time world for tests and screenshots: events run in time order, no real waiting, deterministic for a seed. */
class SimNetwork(seed: Long = 1, private val baseLatencyMs: Long = 30, private val jitterMs: Long = 40) {
    private class Ev(val time: Long, val order: Long, val run: () -> Unit)
    private val queue = PriorityQueue<Ev>(compareBy<Ev>({ it.time }, { it.order }))
    private var counter = 0L
    private val rnd = Random(seed)
    var now = 0L; private set
    internal val advertisers = HashMap<String, SimTransport>()
    internal fun latency() = baseLatencyMs + (if (jitterMs > 0) rnd.nextInt(jitterMs.toInt() + 1) else 0)

    fun after(delayMs: Long, run: () -> Unit) { queue.add(Ev(now + delayMs, counter++, run)) }

    /** Repeats [run] every [periodMs] (first run after [firstMs]) until [until] returns true. */
    fun every(periodMs: Long, firstMs: Long = periodMs, until: () -> Boolean = { false }, run: () -> Unit) {
        fun step() { if (until()) return; run(); after(periodMs) { step() } }
        after(firstMs) { step() }
    }

    fun runFor(ms: Long) = runUntil(now + ms)

    fun runUntil(t: Long, stop: () -> Boolean = { false }) {
        while (queue.isNotEmpty() && queue.peek().time <= t && !stop()) { val e = queue.poll(); now = e.time; e.run() }
        if (!stop()) now = maxOf(now, t)
    }
}

/** An in-memory phone radio. Connections need both sides to accept, like Nearby. */
class SimTransport(private val net: SimNetwork, val id: String) : MeshTransport {
    override var listener: MeshListener? = null
    private val accepted = HashSet<String>()
    private val connected = HashSet<String>()
    private val others = HashMap<String, SimTransport>()
    private val lastDelivery = HashMap<String, Long>()
    /** Test hook: every payload sent is also given to this (to look at the wire). */
    var tap: ((String, ByteArray) -> Unit)? = null
    /** Test hook: silently lose this many of the next messages sent. */
    var dropOutgoing = 0

    override fun startAdvertising(code: String, name: String) { net.advertisers[code] = this }

    override fun startDiscovery(code: String, name: String) {
        net.after(net.latency()) {
            val host = net.advertisers[code] ?: run { listener?.onError("No session with that code nearby."); return@after }
            val digits = "%04d".format(((id + host.id).hashCode() and 0x7fffffff) % 10000)
            others[host.id] = host; host.others[id] = this
            host.listener?.onConnectionRequest(id, name, digits)
            listener?.onConnectionRequest(host.id, "host", digits)
        }
    }

    override fun accept(peer: String) {
        accepted += peer
        val o = others[peer] ?: return
        if (id in o.accepted && connected.add(peer)) {
            o.connected.add(id)
            net.after(net.latency()) { listener?.onConnected(peer); o.listener?.onConnected(id) }
        }
    }

    override fun reject(peer: String) { val o = others.remove(peer) ?: return; o.others.remove(id); net.after(net.latency()) { o.listener?.onDisconnected(id); listener?.onDisconnected(peer) } }

    override fun disconnect(peer: String) {
        val o = others.remove(peer) ?: return
        connected.remove(peer); accepted.remove(peer); o.others.remove(id); o.connected.remove(id); o.accepted.remove(id)
        net.after(net.latency()) { o.listener?.onDisconnected(id) }
    }

    override fun send(peer: String, bytes: ByteArray) {
        val o = others[peer] ?: return
        if (peer !in connected) return
        tap?.invoke(peer, bytes)
        if (dropOutgoing > 0) { dropOutgoing--; return }
        // one link keeps its order (like a real connection): never deliver before the previous message
        val at = maxOf(net.now + net.latency(), (lastDelivery[peer] ?: 0L) + 1).also { lastDelivery[peer] = it }
        net.after(at - net.now) { if (id in o.connected) o.listener?.onPayload(id, bytes) }
    }

    override fun stop() { net.advertisers.values.removeAll { it === this }; for (p in others.keys.toList()) disconnect(p) }

    /** Test hook: deliver arbitrary bytes to [peer] as if [from] had sent them. */
    fun inject(peer: String, bytes: ByteArray) { val o = others[peer] ?: return; net.after(net.latency()) { o.listener?.onPayload(id, bytes) } }
}
