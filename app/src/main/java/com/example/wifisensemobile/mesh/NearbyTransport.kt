package com.example.wifisensemobile.mesh

import android.content.Context
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionOptions
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionType
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import com.example.wifisensemobile.mesh.Chunker
import com.example.wifisensemobile.mesh.MeshListener
import com.example.wifisensemobile.mesh.MeshTransport

/**
 * Nearby Connections as a [MeshTransport]. Strategy P2P_STAR (one host, many helpers). Phones must stay on the Wi-Fi
 * network being measured, so every option that could move them is switched off: connection type NON_DISRUPTIVE (no
 * Wi-Fi upgrade, the successor of setDisruptiveUpgrade(false)) and low power (Bluetooth LE only). Callbacks arrive on the main thread.
 */
class NearbyTransport(context: Context) : MeshTransport {
    private val client: ConnectionsClient = Nearby.getConnectionsClient(context.applicationContext)
    override var listener: MeshListener? = null
    private val reassemblers = HashMap<String, Chunker.Reassembler>()
    private var msgId = 0
    private var wantedName: String? = null
    private var myName = ""
    private var requested = false

    private val lifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            listener?.onConnectionRequest(endpointId, info.endpointName, info.authenticationDigits)
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            if (result.status.statusCode == ConnectionsStatusCodes.STATUS_OK) listener?.onConnected(endpointId)
            else listener?.onDisconnected(endpointId)
        }

        override fun onDisconnected(endpointId: String) { reassemblers.remove(endpointId); listener?.onDisconnected(endpointId) }
    }

    private val payloads = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            val b = payload.asBytes() ?: return          // only byte payloads are ever sent; files and streams are ignored
            val whole = reassemblers.getOrPut(endpointId) { Chunker.Reassembler() }.add(b) ?: return
            listener?.onPayload(endpointId, whole)
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {}
    }

    private val discovery = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            if (requested || info.endpointName != wantedName) return
            requested = true
            client.stopDiscovery()
            client.requestConnection(myName, endpointId, lifecycle, ConnectionOptions.Builder().setConnectionType(ConnectionType.NON_DISRUPTIVE).setLowPower(true).build())
                .addOnFailureListener { requested = false; listener?.onError("Could not connect: ${it.message}") }
        }

        override fun onEndpointLost(endpointId: String) {}
    }

    override fun startAdvertising(code: String, name: String) {
        client.startAdvertising(name, SERVICE_ID, lifecycle,
            AdvertisingOptions.Builder().setStrategy(Strategy.P2P_STAR).setConnectionType(ConnectionType.NON_DISRUPTIVE).setLowPower(true).build())
            .addOnFailureListener { listener?.onError("Could not start the session: ${it.message}") }
    }

    override fun startDiscovery(code: String, name: String) {
        wantedName = "WSM-$code"; myName = name.take(30); requested = false
        client.startDiscovery(SERVICE_ID, discovery, DiscoveryOptions.Builder().setStrategy(Strategy.P2P_STAR).setLowPower(true).build())
            .addOnFailureListener { listener?.onError("Could not look for sessions: ${it.message}") }
    }

    override fun accept(peer: String) { client.acceptConnection(peer, payloads) }
    override fun reject(peer: String) { client.rejectConnection(peer) }
    override fun disconnect(peer: String) { reassemblers.remove(peer); client.disconnectFromEndpoint(peer) }

    override fun send(peer: String, bytes: ByteArray) {
        for (c in Chunker.split(msgId++ and 255, bytes, ConnectionsClient.MAX_BYTES_DATA_SIZE)) client.sendPayload(peer, Payload.fromBytes(c))
    }

    override fun stop() {
        client.stopAdvertising(); client.stopDiscovery(); client.stopAllEndpoints(); reassemblers.clear(); listener = null
    }

    companion object { const val SERVICE_ID = "com.example.wifisensemobile.mesh" }
}
