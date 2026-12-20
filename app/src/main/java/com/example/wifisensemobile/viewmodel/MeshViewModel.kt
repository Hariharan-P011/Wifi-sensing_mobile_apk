package com.example.wifisensemobile.viewmodel

import androidx.lifecycle.ViewModel
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.mesh.JoinPayload
import com.example.wifisensemobile.mesh.MeshController
import com.example.wifisensemobile.mesh.Role
import com.example.wifisensemobile.plan.Plan

/** The Host and Join screens: a thin face over the app-wide [MeshController] (the session outlives this screen). */
class MeshViewModel(private val mesh: MeshController) : ViewModel() {
    val host = mesh.host
    val helper = mesh.helper
    val payload = mesh.payload
    val active: Boolean get() = mesh.active

    fun startHost(plan: Plan, hotspot: Point2, bssid: String, ssid: String) = mesh.startHost(plan, hotspot, bssid, ssid)
    fun approve(peer: String) = mesh.approve(peer)
    fun reject(peer: String) = mesh.rejectPeer(peer)
    fun setRole(peer: String, role: Role) = mesh.setRole(peer, role)
    fun calibrate() = mesh.startCalibration()
    fun stop() = mesh.stop()
    fun dismiss() = mesh.dismiss()

    fun join(p: JoinPayload) = mesh.join(p)
    fun confirmDigits() = mesh.confirmDigits()
    fun declineDigits() = mesh.declineDigits()
}
