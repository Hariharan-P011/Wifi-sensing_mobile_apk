package com.example.wifisensemobile.diagnose

import android.net.Network
import com.example.wifisensemobile.scanner.WifiScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit

/** Round trips to the local router only (never an outside host). */
interface GatewayProbe { suspend fun run(): GatewayStats? }

/**
 * ICMP via `/system/bin/ping -c 10 -i 0.2` when the phone lets the app run it; otherwise TCP connects to the router on
 * port 53, then 80 (a refused connection still proves the router answered, so its time counts; a timeout is a loss).
 * [GatewayStats.method] records which one produced the numbers.
 */
class AndroidGatewayProbe(private val scanner: WifiScanner) : GatewayProbe {
    override suspend fun run(): GatewayStats? = withContext(Dispatchers.IO) {
        if (!com.example.wifisensemobile.BuildConfig.CLOUD) return@withContext null       // the offline flavour has no INTERNET permission: sockets and ping are refused
        val net = scanner.wifiNetwork() ?: return@withContext null
        val ip = scanner.gatewayOf(net)?.hostAddress ?: return@withContext null
        ping(ip) ?: listOf(53, 80).firstNotNullOfOrNull { tcp(net, ip, it) }
    }

    private fun ping(ip: String): GatewayStats? = try {
        val p = ProcessBuilder("/system/bin/ping", "-c", "10", "-i", "0.2", "-W", "1", ip).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        if (!p.waitFor(10, TimeUnit.SECONDS)) { p.destroy(); null }
        else PingParser.parse(out)?.takeIf { it.received > 0 }          // nothing back: try TCP before calling it loss (ICMP may be blocked)
    } catch (_: Exception) { null }

    private fun tcp(net: Network, ip: String, port: Int): GatewayStats? {
        val rtts = ArrayList<Double>()
        repeat(10) {
            val t0 = System.nanoTime()
            val s = net.socketFactory.createSocket()
            try { s.connect(InetSocketAddress(ip, port), 1000); rtts += (System.nanoTime() - t0) / 1e6 }
            catch (e: java.net.ConnectException) { rtts += (System.nanoTime() - t0) / 1e6 }      // refused = the router answered
            catch (_: Exception) { /* timeout or unreachable: lost */ }
            finally { runCatching { s.close() } }
            Thread.sleep(200)
        }
        return GatewayStats.of("TCP connect to port $port", 10, rtts).takeIf { it != null && it.received > 0 }
    }
}
