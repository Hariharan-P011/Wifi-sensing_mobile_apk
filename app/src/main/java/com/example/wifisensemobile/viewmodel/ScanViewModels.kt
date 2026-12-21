package com.example.wifisensemobile.viewmodel

import androidx.lifecycle.ViewModel
import com.example.wifisensemobile.data.ScanRepository
import com.example.wifisensemobile.data.ScanUiState
import kotlinx.coroutines.flow.StateFlow

class NetworksViewModel(private val scans: ScanRepository) : ViewModel() {
    val scan: StateFlow<ScanUiState> = scans.state
    fun setAutoScan(on: Boolean) = scans.setAutoScan(on)
    fun setMyHotspot(bssid: String?) = scans.setMyHotspot(bssid)
}

class DroneViewModel(private val scans: ScanRepository) : ViewModel() {
    val scan: StateFlow<ScanUiState> = scans.state
    fun setAutoScan(on: Boolean) = scans.setAutoScan(on)
}

class SettingsViewModel(private val scans: ScanRepository, val cloud: com.example.wifisensemobile.cloud.CloudController) : ViewModel() {
    val scan: StateFlow<ScanUiState> = scans.state
    fun setAutoScan(on: Boolean) = scans.setAutoScan(on)
}
