package com.example.wifisensemobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.wifisensemobile.data.ScanRepository
import com.example.wifisensemobile.database.DiagnosisDao
import com.example.wifisensemobile.database.DiagnosisEntity
import com.example.wifisensemobile.diagnose.AndroidGatewayProbe
import com.example.wifisensemobile.diagnose.ConnectedSnapshot
import com.example.wifisensemobile.diagnose.Diagnosis
import com.example.wifisensemobile.diagnose.Finding
import com.example.wifisensemobile.diagnose.GatewayProbe
import com.example.wifisensemobile.diagnose.GatewayStats
import com.example.wifisensemobile.congestion.CongestionAnalyzer
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What one run measured and concluded; [ran] lists the tests that actually ran, in plain words. */
data class DiagnoseResult(
    val at: Long, val label: String, val link: ConnectedSnapshot?, val congestionScore: Int?, val gateway: GatewayStats?,
    val validated: Boolean?, val findings: List<Finding>, val ran: List<String>
)

data class HistoryItem(val id: Long, val at: Long, val label: String, val ssid: String, val summary: String, val findings: List<Finding>, val rssi: Double? = null)

data class DiagnoseUiState(val running: Boolean = false, val step: String = "", val label: String = "", val result: DiagnoseResult? = null)

/** The Diagnose tab: one button measures here, ranks the findings and keeps the run in the history. */
class DiagnoseViewModel(
    private val scans: ScanRepository,
    private val dao: DiagnosisDao,
    private val probe: GatewayProbe,
    private val now: () -> Long = System::currentTimeMillis
) : ViewModel() {
    private val _state = MutableStateFlow(DiagnoseUiState())
    val state: StateFlow<DiagnoseUiState> = _state.asStateFlow()

    val history: StateFlow<List<HistoryItem>> = dao.observeAll()
        .map { l -> l.map { HistoryItem(it.id, it.createdAt, it.label, it.ssid, it.summary, Diagnosis.decode(it.findings), it.rssi) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun setLabel(text: String) = _state.update { it.copy(label = text.take(60)) }

    fun run() {
        if (_state.value.running) return
        _state.update { it.copy(running = true, step = "Reading the connected network (5 samples)...", result = null) }
        viewModelScope.launch {
            val label = _state.value.label.trim()
            val result = try {
                coroutineScope {
                    val gw = async { probe.run() }
                    val link = scans.connectedSnapshot()
                    _state.update { it.copy(step = "Testing the router...") }
                    val gateway = gw.await()
                    val validated = scans.internetValidated()
                    val networks = scans.latestNetworks()
                    val findings = Diagnosis.analyze(link, networks, gateway, validated)
                    val score = link?.let { l -> CongestionAnalyzer.analyze(networks, l.band, setOf(l.bssid)).firstOrNull { it.channel == l.channel }?.score }
                    val ran = buildList {
                        if (link != null) add("Connected signal: median of 5 samples")
                        add(gateway?.let { "Router ${it.method}: ${it.sent} tries" } ?: "Router test: could not run")
                        add("Channel load from the latest scan (${networks.size} networks)")
                        add("Internet check: Android's own validation state (no traffic sent)")
                    }
                    DiagnoseResult(now(), label, link, score, gateway, validated, findings, ran)
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) {
                DiagnoseResult(now(), label, null, null, null, null, listOf(Finding(1, "The check could not finish", e.message ?: "Unexpected error.", "Try again.")), emptyList())
            }
            _state.update { it.copy(running = false, step = "", result = result) }
            dao.insert(DiagnosisEntity(createdAt = result.at, label = label, ssid = result.link?.ssid.orEmpty(), summary = Diagnosis.headline(result.findings), findings = Diagnosis.encode(result.findings),
                rssi = result.link?.rssi?.toDouble(), band = result.link?.band?.label, linkMbps = result.link?.linkMbps,
                routerAvgMs = result.gateway?.takeIf { it.received > 0 }?.avgMs, routerLossPct = result.gateway?.lossPct, internetOk = result.validated))
        }
    }

    fun delete(id: Long) {
        viewModelScope.launch {
            dao.createdAtOf(id)?.let { dao.insertTombstone(com.example.wifisensemobile.database.SyncTombstoneEntity("diag:$it", System.currentTimeMillis())) }
            dao.delete(id)
        }
    }
}
