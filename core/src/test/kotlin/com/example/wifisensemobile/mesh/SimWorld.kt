package com.example.wifisensemobile.mesh

import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.plan.Plan
import java.util.Random
import java.util.UUID
import kotlin.math.log10
import kotlin.math.max

/** A host and N simulated helper phones on a virtual clock; each phone reads the true field plus its own dB offset and noise. */
class SimWorld(seed: Long = 1, val plan: Plan = Plan.rectangle(10.0, 8.0), val hotspot: Point2 = Point2(0.5, 0.5), autoApprove: Boolean = true) {
    val net = SimNetwork(seed)
    val rnd = Random(seed * 31 + 7)
    val payload = JoinPayload.create()
    val hostTransport = SimTransport(net, "host")
    val book = CalibrationBook()
    val host = HostSession(hostTransport, payload, plan, hotspot, "aa:bb:cc:dd:ee:ff", "Home", UUID.randomUUID().toString(), { net.now + 7777 }, book)
    val phones = ArrayList<Phone>()

    fun truth(x: Double, y: Double) = -35.0 - 30.0 * log10(max(hotspot.distanceTo(Point2(x, y)), 0.5))
    fun gauss(sd: Double) = rnd.nextGaussian() * sd

    init {
        host.start()
        net.every(500) { host.tick() }
        net.every(1000) { host.hostCalibrationReading(truth(2.0, 2.0) + gauss(1.5)) }
        if (autoApprove) net.every(250) { host.state().peers.filter { it.status == PeerStatus.PENDING }.forEach { host.approve(it.peer) } }
    }

    inner class Phone(val id: String, val offsetDb: Double, skewMs: Long, val noise: Double = 1.5, join: JoinPayload = payload, model: String = "Model-$id") {
        val transport = SimTransport(net, id)
        val session = HelperSession(transport, id, model, "2.0", { net.now + skewMs })
        init {
            phones += this
            net.every(500) { session.tick(); if (session.state.status == HelperStatus.CONFIRM_DIGITS) session.confirmDigits() }
            net.every(1000) { session.calibrationReading(truth(2.0, 2.0) + offsetDb + gauss(noise)) }
            session.join(join)
        }
        fun reading(x: Double, y: Double) = truth(x, y) + offsetDb + gauss(noise)
        fun sendAt(x: Double, y: Double) = session.submitSample(x, y, null, "aa:bb:cc:dd:ee:ff", "5", reading(x, y), 1.5, 5, "connected")
    }

    fun peerFor(p: Phone) = host.state().peers.first { it.deviceId == p.id }
}
