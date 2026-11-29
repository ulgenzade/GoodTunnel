package com.goodtunnel.app

import android.Manifest
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import com.goodtunnel.app.ui.GoodTunnelApp
import com.goodtunnel.app.ui.MainViewModel
import com.goodtunnel.app.ui.theme.GoodTunnelTheme
import com.goodtunnel.app.vpn.GoodTunnelVpnService

class MainActivity : ComponentActivity() {

    private lateinit var viewModel: MainViewModel

    private var pendingProfileId: String? = null
    private var pendingDnsServerId: String? = null
    private var pendingDropQuic: Boolean = false

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val profileId = pendingProfileId
        val dnsServerId = pendingDnsServerId
        val dropQuic = pendingDropQuic
        pendingProfileId = null
        pendingDnsServerId = null
        pendingDropQuic = false

        if (result.resultCode == RESULT_OK && !profileId.isNullOrBlank()) {
            startVpnService(profileId, dnsServerId, dropQuic)
        } else {
            viewModel.showMessage("VPN izni verilmediği için bağlantı başlatılamadı.")
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            viewModel.showMessage("Bildirim izni kapalı; tünel çalışır ancak durum bildirimi gizlenebilir.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        if (savedInstanceState != null) {
            pendingProfileId = savedInstanceState.getString(KEY_PENDING_PROFILE_ID)
            pendingDnsServerId = savedInstanceState.getString(KEY_PENDING_DNS_SERVER_ID)
            pendingDropQuic = savedInstanceState.getBoolean(KEY_PENDING_DROP_QUIC, false)
        }

        viewModel = ViewModelProvider(this)[MainViewModel::class.java]
        requestNotificationPermissionIfNeeded()

        setContent {
            GoodTunnelTheme {
                GoodTunnelApp(
                    viewModel = viewModel,
                    onConnectRequested = ::handleConnectRequested,
                    onDisconnectRequested = ::stopVpnService
                )
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun handleConnectRequested(
        profileId: String,
        dnsServerId: String,
        dropQuic: Boolean
    ) {
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent == null) {
            startVpnService(profileId, dnsServerId, dropQuic)
        } else {
            pendingProfileId = profileId
            pendingDnsServerId = dnsServerId
            pendingDropQuic = dropQuic
            vpnPermissionLauncher.launch(prepareIntent)
        }
    }

    private fun startVpnService(
        profileId: String,
        dnsServerId: String?,
        dropQuic: Boolean
    ) {
        GoodTunnelVpnService.start(
            context = this,
            profileId = profileId,
            dnsServerId = dnsServerId,
            dropQuic = dropQuic
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_PENDING_PROFILE_ID, pendingProfileId)
        outState.putString(KEY_PENDING_DNS_SERVER_ID, pendingDnsServerId)
        outState.putBoolean(KEY_PENDING_DROP_QUIC, pendingDropQuic)
    }

    private fun stopVpnService() {
        GoodTunnelVpnService.stop(this)
    }

    private companion object {
        const val KEY_PENDING_PROFILE_ID = "pending_profile_id"
        const val KEY_PENDING_DNS_SERVER_ID = "pending_dns_server_id"
        const val KEY_PENDING_DROP_QUIC = "pending_drop_quic"
    }
}
