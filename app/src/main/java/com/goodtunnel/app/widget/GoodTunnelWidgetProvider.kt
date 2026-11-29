package com.goodtunnel.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.VpnService
import android.widget.RemoteViews
import com.goodtunnel.app.MainActivity
import com.goodtunnel.app.R
import com.goodtunnel.app.profile.ProfileRepository
import com.goodtunnel.app.vpn.GoodTunnelVpnService
import com.goodtunnel.app.vpn.VpnState
import com.goodtunnel.app.vpn.VpnStateHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Ana ekran widget sağlayıcısı.
 * Tek dokunuşla seçili DPI profili üzerinden VPN tünelini başlatır veya durdurur.
 */
class GoodTunnelWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val appContext = context.applicationContext
        appWidgetIds.forEach { appWidgetId ->
            updateWidget(appContext, appWidgetManager, appWidgetId)
        }

        if (cachedProfileName == null && VpnStateHolder.state.value !is VpnState.Connected) {
            val pendingResult = goAsync()
            widgetScope.launch {
                try {
                    val repo = ProfileRepository(appContext)
                    val profiles = repo.initialize()
                    val selectedId = repo.selectedProfileId.value
                    cachedProfileName = (profiles.firstOrNull { it.id == selectedId }
                        ?: profiles.firstOrNull())?.name
                    requestUpdate(appContext)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_TOGGLE_VPN) {
            handleToggleVpn(context.applicationContext)
            return
        }
        super.onReceive(context, intent)
    }

    private fun handleToggleVpn(appContext: Context) {
        when (VpnStateHolder.state.value) {
            is VpnState.Connected,
            is VpnState.Connecting -> {
                GoodTunnelVpnService.stop(appContext)
                requestUpdate(appContext)
            }

            is VpnState.Disconnected,
            is VpnState.Error -> {
                val prepareIntent = VpnService.prepare(appContext)
                if (prepareIntent != null) {
                    val openMainIntent = Intent(appContext, MainActivity::class.java).apply {
                        component = ComponentName(appContext, MainActivity::class.java)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    appContext.startActivity(openMainIntent)
                    return
                }

                val pendingResult = goAsync()
                widgetScope.launch {
                    try {
                        val repo = ProfileRepository(appContext)
                        val profiles = repo.initialize()
                        val selectedId = repo.selectedProfileId.value
                        val selectedProfile = profiles.firstOrNull { it.id == selectedId }
                            ?: profiles.firstOrNull()
                        cachedProfileName = selectedProfile?.name
                        GoodTunnelVpnService.start(
                            context = appContext,
                            profileId = selectedProfile?.id ?: selectedId
                        )
                        requestUpdate(appContext)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_TOGGLE_VPN = "com.goodtunnel.app.widget.ACTION_TOGGLE_VPN"

        private const val REQUEST_CODE_TOGGLE = 1001
        private const val REQUEST_CODE_OPEN_APP = 1002

        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        @Volatile
        private var cachedProfileName: String? = null

        fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val appContext = context.applicationContext
            val views = RemoteViews(appContext.packageName, R.layout.widget_goodtunnel)
            val state = VpnStateHolder.state.value

            val bgRes: Int
            val pillRes: Int
            val statusText: String
            val statusColor: Int
            val subtitleText: String
            val buttonText: String
            val btnRes: Int

            when (state) {
                is VpnState.Connected -> {
                    cachedProfileName = state.profileName
                    bgRes = R.drawable.widget_bg_connected
                    pillRes = R.drawable.widget_status_pill_connected
                    statusText = "● Bağlı"
                    statusColor = Color.parseColor("#34D399")
                    val speedText = "↓ ${formatSpeedBps(state.rxSpeedBps)} ↑ ${formatSpeedBps(state.txSpeedBps)}"
                    subtitleText = "${state.profileName} · $speedText"
                    buttonText = "Kes"
                    btnRes = R.drawable.widget_btn_disconnect
                }

                is VpnState.Connecting -> {
                    bgRes = R.drawable.widget_bg_disconnected
                    pillRes = R.drawable.widget_status_pill_connecting
                    statusText = "● Bağlanıyor"
                    statusColor = Color.parseColor("#FBBF24")
                    subtitleText = cachedProfileName ?: "Tünel başlatılıyor…"
                    buttonText = "Kes"
                    btnRes = R.drawable.widget_btn_connecting
                }

                is VpnState.Error -> {
                    bgRes = R.drawable.widget_bg_disconnected
                    pillRes = R.drawable.widget_status_pill_disconnected
                    statusText = "● Kapalı"
                    statusColor = Color.parseColor("#EF4444")
                    subtitleText = cachedProfileName?.let { "$it · Hata" } ?: state.message
                    buttonText = "Bağlan"
                    btnRes = R.drawable.widget_btn_connect
                }

                VpnState.Disconnected -> {
                    bgRes = R.drawable.widget_bg_disconnected
                    pillRes = R.drawable.widget_status_pill_disconnected
                    statusText = "● Kapalı"
                    statusColor = Color.parseColor("#94A3B8")
                    subtitleText = cachedProfileName ?: "Dokunarak bağlan"
                    buttonText = "Bağlan"
                    btnRes = R.drawable.widget_btn_connect
                }
            }

            views.setInt(R.id.widget_root, "setBackgroundResource", bgRes)
            views.setInt(R.id.widget_status_text, "setBackgroundResource", pillRes)
            views.setTextViewText(R.id.widget_status_text, statusText)
            views.setTextColor(R.id.widget_status_text, statusColor)
            views.setTextViewText(R.id.widget_subtitle_text, subtitleText)
            views.setTextViewText(R.id.widget_toggle_button, buttonText)
            views.setInt(R.id.widget_toggle_button, "setBackgroundResource", btnRes)

            val toggleIntent = Intent(ACTION_TOGGLE_VPN).apply {
                component = ComponentName(appContext, GoodTunnelWidgetProvider::class.java)
            }
            val togglePendingIntent = PendingIntent.getBroadcast(
                appContext,
                REQUEST_CODE_TOGGLE,
                toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_toggle_button, togglePendingIntent)

            val openAppIntent = Intent(appContext, MainActivity::class.java).apply {
                component = ComponentName(appContext, MainActivity::class.java)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val openAppPendingIntent = PendingIntent.getActivity(
                appContext,
                REQUEST_CODE_OPEN_APP,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openAppPendingIntent)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        fun requestUpdate(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val componentName = ComponentName(appContext, GoodTunnelWidgetProvider::class.java)
            val appWidgetIds = manager.getAppWidgetIds(componentName)
            if (appWidgetIds.isEmpty()) return
            appWidgetIds.forEach { appWidgetId ->
                updateWidget(appContext, manager, appWidgetId)
            }
        }

        private fun formatSpeedBps(bytesPerSec: Long): String {
            return when {
                bytesPerSec >= 1_000_000L -> String.format("%.1f MB/s", bytesPerSec / 1_000_000.0)
                bytesPerSec >= 1_000L -> "${bytesPerSec / 1_000L} KB/s"
                else -> "$bytesPerSec B/s"
            }
        }
    }
}
