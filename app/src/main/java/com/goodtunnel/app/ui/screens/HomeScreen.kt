package com.goodtunnel.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.goodtunnel.app.ui.GoodTunnelIcons
import com.goodtunnel.app.ui.MainUiState
import com.goodtunnel.app.ui.theme.EmeraldConnectedBright
import com.goodtunnel.app.vpn.VpnState
import java.util.Locale
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    uiState: MainUiState,
    contentPadding: PaddingValues,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onToggleDropQuic: (Boolean) -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onFindBestProfile: () -> Unit,
    onFindAndConnectBestProfile: () -> Unit = onFindBestProfile,
    modifier: Modifier = Modifier
) {
    val vpnState = uiState.vpnState
    val selectedProfile = uiState.selectedProfile

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AnimatedVisibility(visible = uiState.isAnotherVpnActive) {
            ConflictWarningCard()
        }

        if (vpnState is VpnState.Error) {
            VpnErrorCard(
                code = vpnState.code,
                message = vpnState.message,
                onOpenDiagnostics = onOpenDiagnostics
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        ConnectionPowerControl(
            vpnState = vpnState,
            onConnectClick = onConnectClick,
            onDisconnectClick = onDisconnectClick
        )

        StatusSummaryBanner(vpnState = vpnState)

        val lastConnectedSnapshot = remember { mutableStateOf<VpnState.Connected?>(null) }
        if (vpnState is VpnState.Connected) {
            lastConnectedSnapshot.value = vpnState
        }

        AnimatedVisibility(
            visible = vpnState is VpnState.Connected,
            enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(220)),
            exit = shrinkVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(tween(150))
        ) {
            lastConnectedSnapshot.value?.let { connected ->
                LiveTrafficCard(
                    rxSpeedBps = connected.rxSpeedBps,
                    txSpeedBps = connected.txSpeedBps,
                    rxBytes = connected.rxBytes,
                    txBytes = connected.txBytes
                )
            }
        }

        // Aktif Profil Özeti Kartı
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Aktif Profil",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = selectedProfile?.name ?: "Profil yükleniyor...",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    OutlinedButton(onClick = onOpenProfiles) {
                        Text("Değiştir")
                    }
                }

                if (selectedProfile != null) {
                    if (selectedProfile.tags.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            selectedProfile.tags.forEach { tag ->
                                AssistChip(
                                    onClick = onOpenProfiles,
                                    label = {
                                        Text(
                                            text = tag,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    colors = AssistChipDefaults.assistChipColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    border = null
                                )
                            }
                        }
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Text(
                            text = selectedProfile.ciadpiArgs.joinToString(" ").ifBlank { "(varsayılan argüman)" },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val dnsInfo = when (vpnState) {
                            is VpnState.Connected -> vpnState.activeDns
                            else -> uiState.selectedDnsPreset.displayName
                        }
                        Text(
                            text = "DNS: $dnsInfo",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "UDP: ${selectedProfile.udp.mode}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                AnimatedVisibility(
                    visible = uiState.vpnState is VpnState.Disconnected,
                    enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(220)),
                    exit = shrinkVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(tween(150))
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onFindAndConnectBestProfile,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Tara & Bağlan")
                        }
                        FilledTonalButton(
                            onClick = onFindBestProfile,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("En İyi Profili Bul (Oto-Test)")
                        }
                    }
                }
            }
        }

        // QUIC (UDP/443) Hızlı Anahtarı
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "QUIC (UDP/443) Engelle",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Tarayıcıları HTTP/3 yerine TCP/TLS kullanmaya zorlar. Bazı DPI engellerini aşmayı kolaylaştırır.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (vpnState is VpnState.Connected && vpnState.dropQuic != uiState.effectiveDropQuic) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Değişiklik için bağlantıyı yeniden başlatın.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
                Switch(
                    checked = uiState.effectiveDropQuic,
                    onCheckedChange = onToggleDropQuic
                )
            }
        }

        Text(
            text = "Tamamen yerel DPI/TLS desync tüneli • Uzak VPN sunucusu yok",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 4.dp)
        )
    }
}

@Composable
private fun ConnectionPowerControl(
    vpnState: VpnState,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit
) {
    val isConnected = vpnState is VpnState.Connected
    val isConnecting = vpnState is VpnState.Connecting

    val disconnectedBorder = Color(0xFF475569)
    val disconnectedBg = Color(0xFF1E293B)
    val disconnectedContent = Color(0xFFCBD5E1)
    val connectingAmber = Color(0xFFF59E0B)
    val connectedContent = Color(0xFF042F2E)

    val borderColor by animateColorAsState(
        targetValue = when (vpnState) {
            is VpnState.Connected -> EmeraldConnectedBright
            is VpnState.Connecting -> connectingAmber
            is VpnState.Error -> MaterialTheme.colorScheme.error
            VpnState.Disconnected -> disconnectedBorder
        },
        animationSpec = tween(380),
        label = "power_border_color"
    )

    val containerColor by animateColorAsState(
        targetValue = when (vpnState) {
            is VpnState.Connected -> EmeraldConnectedBright
            is VpnState.Connecting -> connectingAmber.copy(alpha = 0.14f)
            is VpnState.Error -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
            VpnState.Disconnected -> disconnectedBg
        },
        animationSpec = tween(380),
        label = "power_container_color"
    )

    val contentColor by animateColorAsState(
        targetValue = when (vpnState) {
            is VpnState.Connected -> connectedContent
            is VpnState.Connecting -> connectingAmber
            is VpnState.Error -> MaterialTheme.colorScheme.error
            VpnState.Disconnected -> disconnectedContent
        },
        animationSpec = tween(380),
        label = "power_content_color"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "connect_pulse")
    val connectingPulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "connecting_pulse_scale"
    )
    val connectingPulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "connecting_pulse_alpha"
    )
    val connectedPulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "connected_pulse_scale"
    )
    val connectedPulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.16f,
        targetValue = 0.34f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "connected_pulse_alpha"
    )

    val actionDescription = when {
        isConnected -> "VPN bağlantısını kes"
        isConnecting -> "Bağlanılıyor, iptal etmek için dokun"
        else -> "VPN bağlantısını başlat"
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(196.dp)
            .semantics { contentDescription = actionDescription }
    ) {
        if (isConnecting || isConnected) {
            Surface(
                modifier = Modifier
                    .size(182.dp)
                    .graphicsLayer {
                        val s = if (isConnecting) connectingPulseScale else connectedPulseScale
                        scaleX = s
                        scaleY = s
                        alpha = if (isConnecting) connectingPulseAlpha else connectedPulseAlpha
                    },
                shape = CircleShape,
                color = if (isConnected) EmeraldConnectedBright else Color.Transparent,
                border = if (isConnected) null else BorderStroke(2.dp, borderColor)
            ) {}
        }

        Surface(
            onClick = {
                if (isConnected || isConnecting) {
                    onDisconnectClick()
                } else {
                    onConnectClick()
                }
            },
            modifier = Modifier.size(156.dp),
            shape = CircleShape,
            color = containerColor,
            border = BorderStroke(2.5.dp, borderColor),
            tonalElevation = 4.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (isConnecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(38.dp),
                        color = contentColor,
                        strokeWidth = 3.dp
                    )
                } else {
                    Icon(
                        imageVector = GoodTunnelIcons.Power,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(42.dp)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = when {
                        isConnected -> "BAĞLI"
                        isConnecting -> "BAĞLANIYOR"
                        vpnState is VpnState.Error -> "TEKRAR DENE"
                        else -> "BAĞLAN"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = contentColor
                )
                if (isConnected) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Kesmek için dokunun",
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusSummaryBanner(vpnState: VpnState) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val statusTitle = when (vpnState) {
            is VpnState.Connected -> "Tünel Aktif — ${vpnState.profileName}"
            is VpnState.Connecting -> "Yerel DPI tüneli hazırlanıyor..."
            is VpnState.Error -> "Bağlantı kurulamadı"
            VpnState.Disconnected -> "Koruma Kapalı"
        }
        AnimatedContent(
            targetState = statusTitle,
            transitionSpec = {
                fadeIn(tween(220)) togetherWith fadeOut(tween(150))
            },
            label = "status_title"
        ) { title ->
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
        }

        if (vpnState is VpnState.Connected) {
            ConnectedDurationTimer(startedAtMs = vpnState.startedAtMs)
        } else {
            Text(
                text = when (vpnState) {
                    is VpnState.Connecting -> "ciadpi ve TUN arayüzü başlatılıyor"
                    is VpnState.Error -> "Ayrıntılar için yukarıdaki hata kartını inceleyin"
                    VpnState.Disconnected -> "Başlamak için güç düğmesine dokunun"
                    is VpnState.Connected -> ""
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ConnectedDurationTimer(startedAtMs: Long) {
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
    val formatted = if (hours > 0) {
        "%02d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }

    Text(
        text = "Bağlantı süresi: $formatted",
        style = MaterialTheme.typography.labelLarge.copy(
            fontFamily = FontFamily.Monospace,
            fontFeatureSettings = "tnum"
        ),
        color = EmeraldConnectedBright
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
private fun LiveTrafficCard(
    rxSpeedBps: Long,
    txSpeedBps: Long,
    rxBytes: Long,
    txBytes: Long
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, EmeraldConnectedBright.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Canlı Trafik",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = EmeraldConnectedBright.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "Anlık",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = EmeraldConnectedBright
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TrafficStatColumn(
                    label = "İndirme",
                    icon = Icons.Rounded.ArrowDownward,
                    accentColor = EmeraldConnectedBright,
                    speedText = formatSpeed(rxSpeedBps),
                    totalText = "Toplam: ${formatBytes(rxBytes)}",
                    modifier = Modifier.weight(1f)
                )

                Surface(
                    modifier = Modifier
                        .width(1.dp)
                        .height(56.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                ) {}

                TrafficStatColumn(
                    label = "Yükleme",
                    icon = Icons.Rounded.ArrowUpward,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    speedText = formatSpeed(txSpeedBps),
                    totalText = "Toplam: ${formatBytes(txBytes)}",
                    modifier = Modifier.weight(1f)
                )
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
