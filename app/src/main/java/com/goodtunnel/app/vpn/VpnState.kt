package com.goodtunnel.app.vpn

sealed interface VpnState {
    data object Disconnected : VpnState
    data object Connecting : VpnState
    data class Connected(
        val profileId: String,
        val profileName: String,
        val activeDns: String,
        val dropQuic: Boolean,
        val startedAtMs: Long,
        val txBytes: Long = 0L,
        val rxBytes: Long = 0L,
        val txSpeedBps: Long = 0L,
        val rxSpeedBps: Long = 0L
    ) : VpnState

    data class Error(
        val code: String,
        val message: String
    ) : VpnState
}
