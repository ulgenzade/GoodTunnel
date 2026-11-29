package com.goodtunnel.app.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import com.goodtunnel.app.diagnostics.DiagnosticCategory
import com.goodtunnel.app.diagnostics.DiagnosticLevel
import com.goodtunnel.app.profile.ProfileRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Cihaz açılışı tamamlandığında (`ACTION_BOOT_COMPLETED`) otomatik VPN başlatma ayarını
 * denetler ve VPN izni mevcutsa tüneli kayıtlı profille başlatır.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return

        val appContext = context.applicationContext
        val pendingResult = goAsync()

        bootScope.launch {
            try {
                val profileRepository = ProfileRepository(appContext)
                val profiles = profileRepository.initialize()
                if (!profileRepository.autoStartOnBoot.value) return@launch
                if (VpnService.prepare(appContext) != null) return@launch

                val selectedId = profileRepository.selectedProfileId.value
                val targetProfileId = selectedId.takeIf { id -> profiles.any { it.id == id } }
                    ?: profiles.firstOrNull()?.id

                GoodTunnelVpnService.start(
                    context = appContext,
                    profileId = targetProfileId
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                VpnStateHolder.logEvent(
                    level = DiagnosticLevel.WARN,
                    category = DiagnosticCategory.VPN_LIFECYCLE,
                    code = "BOOT_AUTOSTART_FAILED",
                    message = "Açılışta otomatik başlatma başarısız: ${t.javaClass.simpleName}"
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val bootScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
