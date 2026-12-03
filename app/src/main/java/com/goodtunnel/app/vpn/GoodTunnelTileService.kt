package com.goodtunnel.app.vpn

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.goodtunnel.app.MainActivity
import com.goodtunnel.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@RequiresApi(Build.VERSION_CODES.N)
class GoodTunnelTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateCollectorJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        stateCollectorJob?.cancel()
        stateCollectorJob = tileScope.launch {
            VpnStateHolder.state.collectLatest { state ->
                updateTile(state)
            }
        }
    }

    override fun onStopListening() {
        stateCollectorJob?.cancel()
        stateCollectorJob = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) {
            unlockAndRun { handleTileClick() }
        } else {
            handleTileClick()
        }
    }

    override fun onDestroy() {
        stateCollectorJob?.cancel()
        stateCollectorJob = null
        tileScope.cancel()
        super.onDestroy()
    }

    private fun handleTileClick() {
        when (VpnStateHolder.state.value) {
            is VpnState.Connected,
            is VpnState.Connecting -> {
                GoodTunnelVpnService.stop(applicationContext)
            }

            is VpnState.Disconnected,
            is VpnState.Error -> {
                val prepareIntent = VpnService.prepare(applicationContext)
                if (prepareIntent == null) {
                    GoodTunnelVpnService.start(applicationContext)
                } else {
                    openMainActivityForPermission()
                }
            }
        }
    }

    private fun openMainActivityForPermission() {
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                applicationContext,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun updateTile(state: VpnState) {
        val tile = qsTile ?: return
        tile.label = "GoodTunnel"
        tile.icon = Icon.createWithResource(this, R.drawable.ic_stat_goodtunnel)

        when (state) {
            is VpnState.Connected -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = state.profileName
                }
                tile.contentDescription = "GoodTunnel Bağlı: ${state.profileName}"
            }

            is VpnState.Connecting -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "Bağlanıyor…"
                }
                tile.contentDescription = "GoodTunnel Bağlanıyor"
            }

            is VpnState.Error -> {
                tile.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "Hata"
                }
                tile.contentDescription = "GoodTunnel Hata"
            }

            VpnState.Disconnected -> {
                tile.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "Kapalı"
                }
                tile.contentDescription = "GoodTunnel Kapalı"
            }
        }
        tile.updateTile()
    }
}
