package com.goodtunnel.app.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.goodtunnel.app.profile.DpiProfile
import com.goodtunnel.app.ui.GoodTunnelIcons
import com.goodtunnel.app.ui.MainUiState
import com.goodtunnel.app.ui.theme.EmeraldConnected
import com.goodtunnel.app.ui.theme.EmeraldConnectedBright
import com.goodtunnel.app.vpn.VpnState
import java.util.Locale
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: MainUiState,
    contentPadding: PaddingValues,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onToggleDropQuic: (Boolean) -> Unit,
    onToggleAdBlock: (Boolean) -> Unit = {},
    onPauseAdBlockFor5Min: () -> Unit = {},
    onResumeAdBlock: () -> Unit = {},
    onOpenProfiles: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onFindBestProfile: () -> Unit,
    onFindAndConnectBestProfile: () -> Unit = onFindBestProfile,
    onSelectProfile: (String) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenAdBlockSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val vpnState = uiState.vpnState
    val selectedProfile = uiState.selectedProfile
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val connectedGreen = if (isDark) EmeraldConnectedBright else EmeraldConnected
    val connectedBg = if (isDark) Color(0xFF122619) else Color(0xFFDCFCE7)

    var showProfileSheet by remember { mutableStateOf(false) }
    val speedHistory = remember { mutableStateListOf<Float>() }
    val lastConnectedSnapshot = remember { mutableStateOf<VpnState.Connected?>(null) }

    LaunchedEffect(vpnState) {
        when (vpnState) {
            is VpnState.Connected -> {
                lastConnectedSnapshot.value = vpnState
                speedHistory.add(vpnState.rxSpeedBps.toFloat())
                while (speedHistory.size > 24) {
                    speedHistory.removeAt(0)
                }
            }
            VpnState.Disconnected -> {
                speedHistory.clear()
            }
            else -> Unit
        }
    }

    val dnsSummary = when (vpnState) {
        is VpnState.Connected -> vpnState.activeDns
        else -> uiState.effectiveDnsDisplayName
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AnimatedVisibility(visible = uiState.isAnotherVpnActive) {
            ConflictWarningCard()
        }

        AnimatedVisibility(
            visible = uiState.isSystemPrivateDnsActive && (uiState.adBlockEnabled || vpnState is VpnState.Connected)
        ) {
            val context = LocalContext.current
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Android Özel DNS (DoT) Aktif",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Cihaz Ayarları → Özel DNS (${uiState.systemPrivateDnsHost ?: "Açık"}) nedeniyle Reklam Engelleyici ve yerel DoH atlanıyor.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            }
                        }
                    ) {
                        Text("Ayarlar")
                    }
                }
            }
        }

        if (vpnState is VpnState.Error) {
            VpnErrorCard(
                code = vpnState.code,
                message = vpnState.message,
                onOpenDiagnostics = onOpenDiagnostics
            )
        }

        // Hero Telemetri Sahnesi
        val heroBorder by animateColorAsState(
            targetValue = when (vpnState) {
                is VpnState.Connected -> connectedGreen.copy(alpha = 0.42f)
                is VpnState.Connecting -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)
                is VpnState.Error -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
                VpnState.Disconnected -> MaterialTheme.colorScheme.outlineVariant
            },
            animationSpec = tween(300),
            label = "hero_border"
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, heroBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = when (vpnState) {
                                is VpnState.Connected -> "TÜNEL AKTİF"
                                is VpnState.Connecting -> "BAĞLANIYOR"
                                is VpnState.Error -> "BAĞLANTI HATASI"
                                VpnState.Disconnected -> "KORUMA KAPALI"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = when (vpnState) {
                                is VpnState.Connected -> connectedGreen
                                is VpnState.Connecting -> MaterialTheme.colorScheme.tertiary
                                is VpnState.Error -> MaterialTheme.colorScheme.error
                                VpnState.Disconnected -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )

                        if (vpnState is VpnState.Connected) {
                            ConnectedDurationTimer(
                                startedAtMs = vpnState.startedAtMs,
                                textColor = MaterialTheme.colorScheme.onSurface
                            )
                        } else {
                            Text(
                                text = when (vpnState) {
                                    is VpnState.Connecting -> "Hazırlanıyor…"
                                    is VpnState.Error -> "Kurulamadı"
                                    else -> "Bağlantı Hazır"
                                },
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Text(
                            text = "$dnsSummary • QUIC ${if (uiState.effectiveDropQuic) "Engelli" else "Serbest"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    HeroPowerButton(
                        vpnState = vpnState,
                        connectedAccent = connectedGreen,
                        connectedBg = connectedBg,
                        onConnectClick = onConnectClick,
                        onDisconnectClick = onDisconnectClick
                    )
                }

                AnimatedContent(
                    targetState = vpnState is VpnState.Connected,
                    transitionSpec = {
                        fadeIn(tween(220)) togetherWith fadeOut(tween(160))
                    },
                    label = "hero_stage_body"
                ) { showConnectedStage ->
                    if (showConnectedStage) {
                        val connected = lastConnectedSnapshot.value
                        if (connected != null) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                SpeedSparkline(
                                    samples = speedHistory,
                                    lineColor = connectedGreen,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(56.dp)
                                )

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    TrafficStatColumn(
                                        label = "İndirme",
                                        icon = Icons.Rounded.ArrowDownward,
                                        accentColor = connectedGreen,
                                        speedText = formatSpeed(connected.rxSpeedBps),
                                        totalText = "Toplam: ${formatBytes(connected.rxBytes)}",
                                        modifier = Modifier.weight(1f)
                                    )

                                    Surface(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .height(48.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant
                                    ) {}

                                    TrafficStatColumn(
                                        label = "Yükleme",
                                        icon = Icons.Rounded.ArrowUpward,
                                        accentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        speedText = formatSpeed(connected.txSpeedBps),
                                        totalText = "Toplam: ${formatBytes(connected.txBytes)}",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    } else {
                        val isBusy = vpnState is VpnState.Connecting
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onConnectClick,
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = if (isBusy) "Bağlanıyor…" else "Tüneli Başlat",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                onClick = onFindAndConnectBestProfile,
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "Tara & Bağlan",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2'li Hızlı Kontrol Kutuları
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val quicActive = uiState.effectiveDropQuic
            Surface(
                onClick = { onToggleDropQuic(!quicActive) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    1.dp,
                    if (quicActive) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "UDP/443",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (quicActive) "AÇIK" else "KAPALI",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (quicActive) connectedGreen else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "QUIC Engelle",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    val quicNote = if (vpnState is VpnState.Connected && vpnState.dropQuic != quicActive) {
                        "Yeniden bağlanın"
                    } else {
                        "TCP/TLS zorla"
                    }
                    Text(
                        text = quicNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (vpnState is VpnState.Connected && vpnState.dropQuic != quicActive) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                onClick = onOpenSettings,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "DoH",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "AÇIK",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = connectedGreen
                        )
                    }
                    Text(
                        text = "Şifreli DNS",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    Text(
                        text = uiState.effectiveDnsDisplayName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Dahili Reklam Engelleyici (AdBlock) Kartı
        val adBlockOn = uiState.adBlockEnabled
        val adBlockStats = uiState.adBlockStats
        var pauseTickMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(adBlockStats.pausedUntilMs) {
            if (adBlockStats.pausedUntilMs > System.currentTimeMillis()) {
                while (true) {
                    val current = System.currentTimeMillis()
                    pauseTickMs = current
                    if (current >= adBlockStats.pausedUntilMs) break
                    delay(1000L)
                }
            } else {
                pauseTickMs = System.currentTimeMillis()
            }
        }
        val remainingPauseSecs = ((adBlockStats.pausedUntilMs - pauseTickMs) / 1000L).coerceAtLeast(0L)
        val adBlockPaused = adBlockOn && remainingPauseSecs > 0L

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                1.dp,
                when {
                    adBlockPaused -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)
                    adBlockOn -> connectedGreen.copy(alpha = 0.45f)
                    else -> MaterialTheme.colorScheme.outlineVariant
                }
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleAdBlock(!adBlockOn) },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Reklam Engelleyici",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = when {
                                    adBlockPaused -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f)
                                    adBlockOn -> connectedBg
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                },
                                border = BorderStroke(
                                    1.dp,
                                    when {
                                        adBlockPaused -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)
                                        adBlockOn -> connectedGreen.copy(alpha = 0.5f)
                                        else -> MaterialTheme.colorScheme.outlineVariant
                                    }
                                )
                            ) {
                                Text(
                                    text = when {
                                        adBlockPaused -> "DURAKLATILDI"
                                        adBlockOn -> "AÇIK"
                                        else -> "KAPALI"
                                    },
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = when {
                                        adBlockPaused -> MaterialTheme.colorScheme.tertiary
                                        adBlockOn -> connectedGreen
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                        Text(
                            text = when {
                                adBlockPaused -> {
                                    val m = remainingPauseSecs / 60L
                                    val s = remainingPauseSecs % 60L
                                    String.format(Locale.ROOT, "Geri sayım: %02d:%02d • Sonra otomatik açılır", m, s)
                                }
                                adBlockOn -> {
                                    "${adBlockStats.todayBlockedCount} bugün • %${adBlockStats.blockRatePercent} engellendi (${adBlockStats.activeRuleCount} kural)"
                                }
                                else -> {
                                    "DNS tabanlı reklam ve izleyici koruması (${adBlockStats.activeRuleCount} kural hazır)"
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = adBlockOn,
                        onCheckedChange = onToggleAdBlock
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (adBlockOn) {
                        TextButton(
                            onClick = if (adBlockPaused) onResumeAdBlock else onPauseAdBlockFor5Min,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (adBlockPaused) "Devam Et" else "5 dk Duraklat",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (adBlockPaused) connectedGreen else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Text(
                            text = "Koruma & Filtre Listeleri (${uiState.enabledAdBlockListIds.size} aktif)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    TextButton(
                        onClick = onOpenAdBlockSettings,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Yönet ›",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = connectedGreen
                        )
                    }
                }
            }
        }

        // Tek Satır Aktif Profil Seçici (Bottom Sheet tetikleyici)
        Surface(
            onClick = { showProfileSheet = true },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Aktif Strateji Profili",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = selectedProfile?.name ?: "Profil yükleniyor...",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Değiştir ›",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Text(
            text = "Tamamen yerel DPI/TLS desync tüneli • Uzak VPN sunucusu yok",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        )
    }

    if (showProfileSheet) {
        ProfilePickerBottomSheet(
            profiles = uiState.profiles,
            selectedProfileId = uiState.selectedProfileId,
            connectedAccent = connectedGreen,
            connectedBg = connectedBg,
            onSelectProfile = { profileId ->
                onSelectProfile(profileId)
                showProfileSheet = false
            },
            onManageAllProfiles = {
                showProfileSheet = false
                onOpenProfiles()
            },
            onDismiss = { showProfileSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfilePickerBottomSheet(
    profiles: List<DpiProfile>,
    selectedProfileId: String,
    connectedAccent: Color,
    connectedBg: Color,
    onSelectProfile: (String) -> Unit,
    onManageAllProfiles: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Strateji Profili Seç",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                profiles.forEach { profile ->
                    val active = profile.id == selectedProfileId
                    Surface(
                        onClick = { onSelectProfile(profile.id) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = if (active) connectedBg else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            if (active) 1.5.dp else 1.dp,
                            if (active) connectedAccent else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = profile.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (profile.description.isNotBlank()) {
                                    Text(
                                        text = profile.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (active) "Aktif" else "Seç",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (active) connectedAccent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            OutlinedButton(
                onClick = onManageAllProfiles,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Tüm Profilleri Yönet")
            }
        }
    }
}

@Composable
private fun HeroPowerButton(
    vpnState: VpnState,
    connectedAccent: Color,
    connectedBg: Color,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit
) {
    val isConnected = vpnState is VpnState.Connected
    val isConnecting = vpnState is VpnState.Connecting

    val borderColor by animateColorAsState(
        targetValue = when (vpnState) {
            is VpnState.Connected -> connectedAccent
            is VpnState.Connecting -> MaterialTheme.colorScheme.tertiary
            is VpnState.Error -> MaterialTheme.colorScheme.error
            VpnState.Disconnected -> MaterialTheme.colorScheme.primary
        },
        animationSpec = tween(300),
        label = "hero_power_border"
    )
    val containerColor by animateColorAsState(
        targetValue = when (vpnState) {
            is VpnState.Connected -> connectedBg
            is VpnState.Connecting -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f)
            is VpnState.Error -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
            VpnState.Disconnected -> MaterialTheme.colorScheme.surfaceVariant
        },
        animationSpec = tween(300),
        label = "hero_power_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = when (vpnState) {
            is VpnState.Connected -> connectedAccent
            is VpnState.Connecting -> MaterialTheme.colorScheme.tertiary
            is VpnState.Error -> MaterialTheme.colorScheme.error
            VpnState.Disconnected -> MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(300),
        label = "hero_power_fg"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "hero_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = if (isConnecting) 1.12f else 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isConnecting) 650 else 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hero_pulse_scale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = if (isConnecting) 0.55f else 0.10f,
        targetValue = if (isConnecting) 0.12f else 0.28f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isConnecting) 650 else 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hero_pulse_alpha"
    )

    val actionDesc = when {
        isConnected -> "VPN bağlantısını kes"
        isConnecting -> "Bağlanılıyor, iptal etmek için dokun"
        else -> "VPN bağlantısını başlat"
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(78.dp)
            .semantics { contentDescription = actionDesc }
    ) {
        if (isConnected || isConnecting) {
            Surface(
                modifier = Modifier
                    .size(74.dp)
                    .graphicsLayer {
                        scaleX = pulseScale
                        scaleY = pulseScale
                        alpha = pulseAlpha
                    },
                shape = RoundedCornerShape(22.dp),
                color = Color.Transparent,
                border = BorderStroke(1.dp, borderColor)
            ) {}
        }

        Surface(
            onClick = {
                if (isConnected || isConnecting) onDisconnectClick() else onConnectClick()
            },
            modifier = Modifier.size(68.dp),
            shape = RoundedCornerShape(20.dp),
            color = containerColor,
            border = BorderStroke(1.5.dp, borderColor),
            tonalElevation = 0.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isConnecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(26.dp),
                        color = contentColor,
                        strokeWidth = 2.5.dp
                    )
                } else {
                    Icon(
                        imageVector = GoodTunnelIcons.Power,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SpeedSparkline(
    samples: List<Float>,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val values = if (samples.size < 2) listOf(0f, 0f) else samples
        val maxVal = (values.maxOrNull() ?: 0f).coerceAtLeast(1024f)
        val count = values.size
        val stepX = w / (count - 1).coerceAtLeast(1)

        val linePath = Path()
        val fillPath = Path()

        values.forEachIndexed { index, raw ->
            val x = index * stepX
            val normalized = (raw / maxVal).coerceIn(0f, 1f)
            val y = h - 4f - (normalized * (h - 10f))
            if (index == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
            } else {
                val prevX = (index - 1) * stepX
                val prevNorm = (values[index - 1] / maxVal).coerceIn(0f, 1f)
                val prevY = h - 4f - (prevNorm * (h - 10f))
                val midX = (prevX + x) / 2f
                linePath.cubicTo(midX, prevY, midX, y, x, y)
                fillPath.cubicTo(midX, prevY, midX, y, x, y)
            }
        }
        fillPath.lineTo(w, h)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.25f), Color.Transparent)
            )
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 2.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun ConnectedDurationTimer(
    startedAtMs: Long,
    textColor: Color = EmeraldConnectedBright
) {
    var elapsedSec by remember(startedAtMs) {
        mutableLongStateOf(((System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)) / 1000L)
    }

    LaunchedEffect(startedAtMs) {
        while (true) {
            elapsedSec = ((System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)) / 1000L
            delay(1_000L)
        }
    }

    val hours = elapsedSec / 3600
    val minutes = (elapsedSec % 3600) / 60
    val seconds = elapsedSec % 60
    val formatted = "%02d:%02d:%02d".format(hours, minutes, seconds)

    Text(
        text = formatted,
        style = MaterialTheme.typography.headlineSmall.copy(
            fontFamily = FontFamily.Monospace,
            fontFeatureSettings = "tnum"
        ),
        fontWeight = FontWeight.Bold,
        color = textColor
    )
}

@Composable
private fun ConflictWarningCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = GoodTunnelIcons.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(22.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Başka Bir VPN Aktif",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Android aynı anda yalnızca bir VPN bağlantısına izin verir. Başka bir VPN veya AdGuard benzeri yerel tünel açıksa GoodTunnel bağlanamaz; önce diğer VPN'i kapatın.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
        }
    }
}

@Composable
private fun VpnErrorCard(
    code: String,
    message: String,
    onOpenDiagnostics: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = GoodTunnelIcons.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Bağlantı Hatası ($code)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onOpenDiagnostics) {
                    Text(
                        text = "Tanılama Kayıtlarını Gör",
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun TrafficStatColumn(
    label: String,
    icon: ImageVector,
    accentColor: Color,
    speedText: String,
    totalText: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = speedText,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = FontFamily.Monospace,
                fontFeatureSettings = "tnum"
            ),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = totalText,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                fontFeatureSettings = "tnum"
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

internal fun formatSpeed(bps: Long): String {
    val safe = bps.coerceAtLeast(0L)
    return when {
        safe < 1024L -> "$safe B/s"
        safe < 1024L * 1024L -> String.format(Locale.US, "%.1f KB/s", safe / 1024.0)
        else -> String.format(Locale.US, "%.2f MB/s", safe / (1024.0 * 1024.0))
    }
}

internal fun formatBytes(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe < 1024L -> "$safe B"
        safe < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
        safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
    }
}
