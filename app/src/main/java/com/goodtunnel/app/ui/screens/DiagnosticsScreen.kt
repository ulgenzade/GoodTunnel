package com.goodtunnel.app.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Paint
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.goodtunnel.app.diagnostics.DiagnosticEvent
import com.goodtunnel.app.diagnostics.LeakTestItem
import com.goodtunnel.app.diagnostics.LeakTestResult
import com.goodtunnel.app.diagnostics.SpeedTestPhase
import com.goodtunnel.app.diagnostics.SpeedTestProvider
import com.goodtunnel.app.diagnostics.SpeedTestResult
import com.goodtunnel.app.diagnostics.SpeedTestServer
import com.goodtunnel.app.dns.LiveDnsEntry
import com.goodtunnel.app.profile.DpiProfile
import com.goodtunnel.app.selector.ProfileEvaluation
import com.goodtunnel.app.selector.SmartProfileSelector
import com.goodtunnel.app.selector.TargetProbeResult
import com.goodtunnel.app.ui.GoodTunnelIcons
import com.goodtunnel.app.ui.MainUiState
import com.goodtunnel.app.ui.theme.EmeraldConnected
import com.goodtunnel.app.ui.theme.EmeraldConnectedBright
import com.goodtunnel.app.vpn.VpnState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DiagnosticsSection(val label: String) {
    STRATEGY("BTK & Strateji"),
    SPEEDTEST("Hız Testi"),
    LEAK_DNS("Sızıntı & DNS")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiagnosticsScreen(
    uiState: MainUiState,
    contentPadding: PaddingValues,
    onRunProbeTest: () -> Unit,
    onRunAllProfilesScan: () -> Unit,
    onApplyProfile: (String) -> Unit,
    onAddCustomDomain: (String) -> Unit,
    onRemoveCustomDomain: (String) -> Unit,
    onStartSpeedTest: () -> Unit,
    onCancelSpeedTest: () -> Unit,
    onApplyAndConnectProfile: (DpiProfile) -> Unit,
    onRunLeakTest: () -> Unit = {},
    onCancelStrategyScan: () -> Unit = {},
    onScanAndAutoConnect: () -> Unit = {},
    onExportDiagnostics: () -> String = { "" },
    onShowMessage: (String) -> Unit = {},
    onClearLiveDns: () -> Unit = {},
    onClearProbeResults: () -> Unit = {},
    onClearSpeedTestResult: () -> Unit = {},
    onClearLeakTestResult: () -> Unit = {},
    onSelectSpeedTestProvider: (SpeedTestProvider) -> Unit = {},
    onSetDefaultSpeedTestProvider: (SpeedTestProvider) -> Unit = {},
    onSelectSpeedTestServer: (SpeedTestServer?) -> Unit = {},
    onRefreshSpeedTestServers: () -> Unit = {},
    onSearchSpeedTestServers: (String?) -> Unit = {},
    onAddBypassDomain: (String) -> Unit = {},
    onAllowAdBlockDomain: (String) -> Unit = {},
    focusSection: DiagnosticsSection = DiagnosticsSection.STRATEGY,
    focusSectionTrigger: Int = 0,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val timeFormatter = remember {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    }
    val reversedEvents = remember(uiState.diagnosticEvents) {
        uiState.diagnosticEvents.asReversed()
    }
    var domainInput by rememberSaveable { mutableStateOf("") }
    var isDefaultTargetsExpanded by rememberSaveable { mutableStateOf(false) }
    var isProbeListExpanded by rememberSaveable { mutableStateOf(false) }
    var isLiveDnsExpanded by rememberSaveable { mutableStateOf(false) }
    val passedProbeCount = remember(uiState.probeResults) {
        uiState.probeResults.count { it.reachable }
    }
    val failedProbes = remember(uiState.probeResults) {
        uiState.probeResults.filter { !it.reachable }
    }
    val isVpnActive = uiState.vpnState is VpnState.Connected || uiState.vpnState is VpnState.Connecting
    val isVpnConnected = uiState.vpnState is VpnState.Connected
    val listState = rememberLazyListState()
    var activeSection by rememberSaveable { mutableStateOf(focusSection) }

    LaunchedEffect(focusSectionTrigger) {
        if (focusSectionTrigger > 0) {
            activeSection = focusSection
            listState.animateScrollToItem(0)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "diag_header", contentType = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Gizlilik güvenli canlı olay akışı — trafik içeriği ve tam URL'ler asla loglanmaz.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        DiagnosticsSection.entries.forEach { section ->
                            val selected = activeSection == section
                            val pillBg by animateColorAsState(
                                targetValue = if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
                                animationSpec = tween(180),
                                label = "diag_seg_bg_${section.name}"
                            )
                            val fgColor by animateColorAsState(
                                targetValue = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                animationSpec = tween(180),
                                label = "diag_seg_fg_${section.name}"
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(pillBg)
                                    .clickable { activeSection = section }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = section.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = fgColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        when (activeSection) {
            DiagnosticsSection.STRATEGY -> {

        // BTK Engelli Site & Strateji Ping Testi Kontrol Kartı (Sayfa başı, index 1)
        item(key = "probe_control", contentType = "probe_control") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "BTK Engelli Site & Strateji Testi",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            if (uiState.probeResults.isNotEmpty() || uiState.strategyEvaluations.isNotEmpty()) {
                                IconButton(
                                    onClick = onClearProbeResults,
                                    enabled = !uiState.isTestingProfile && !uiState.isScanningAllProfiles,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteSweep,
                                        contentDescription = "Test sonuçlarını temizle",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = if (isVpnActive) {
                                "Hızlı ping aktif tünel üzerinden çalışır. Tümünü Tara veya Tara & Otomatik Bağlan seçildiğinde VPN geçici olarak durdurulup tüm profiller taranır."
                            } else {
                                "Tüm profilleri sırayla test edip operatörünüzde en iyi çalışan VPN profilini otomatik bulun."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Aktif/Son Profil: ${uiState.lastTestedProfileName ?: uiState.selectedProfile?.name ?: "Seçilmedi"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onRunProbeTest,
                            enabled = !uiState.isTestingProfile && !uiState.isScanningAllProfiles && uiState.selectedProfile != null,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            if (uiState.isTestingProfile) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Test...", maxLines = 1)
                            } else {
                                Text("Hızlı Ping", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        OutlinedButton(
                            onClick = onRunAllProfilesScan,
                            enabled = !uiState.isScanningAllProfiles && !uiState.isTestingProfile && uiState.profiles.isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (uiState.isScanningAllProfiles) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Taranıyor...", maxLines = 1)
                            } else {
                                Text("Tümünü Tara", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    if (uiState.isScanningAllProfiles) {
                        OutlinedButton(
                            onClick = onCancelStrategyScan,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f))
                        ) {
                            Text("İptal", maxLines = 1)
                        }
                    } else {
                        FilledTonalButton(
                            onClick = onScanAndAutoConnect,
                            enabled = !uiState.isTestingProfile && uiState.profiles.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Tara & Otomatik Bağlan", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    AnimatedVisibility(
                        visible = uiState.isScanningAllProfiles,
                        enter = expandVertically(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ) + fadeIn(animationSpec = tween(200)),
                        exit = shrinkVertically(
                            animationSpec = spring(stiffness = Spring.StiffnessMedium)
                        ) + fadeOut(animationSpec = tween(150))
                    ) {
                        val scanTargetProgress = if (uiState.scanTotalSteps > 0 && uiState.scanCurrentStep > 0) {
                            (uiState.scanCurrentStep.toFloat() / uiState.scanTotalSteps.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        val animatedScanProgress by animateFloatAsState(
                            targetValue = scanTargetProgress,
                            animationSpec = tween(180),
                            label = "scan_progress"
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (uiState.scanTotalSteps > 0 && uiState.scanCurrentStep > 0) {
                                LinearProgressIndicator(
                                    progress = { animatedScanProgress },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            uiState.scanProgressText?.takeIf { it.isNotBlank() }?.let { progressText ->
                                Text(
                                    text = progressText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val defaultTargets = remember { SmartProfileSelector.defaultTargets() }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Test Siteleri (${defaultTargets.size} varsayılan + ${uiState.customTestDomains.size} özel)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { isDefaultTargetsExpanded = !isDefaultTargetsExpanded }
                            ) {
                                Text(
                                    text = if (isDefaultTargetsExpanded) "Gizle" else "15 Siteyi Gör",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        if (isDefaultTargetsExpanded) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Her strateji taramasında otomatik yoklanan 15 varsayılan hedef:",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        defaultTargets.forEach { target ->
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.surfaceVariant
                                            ) {
                                                Text(
                                                    text = if (target.requiresUdp) "${target.host} · UDP" else target.host,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = domainInput,
                                onValueChange = { domainInput = it },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                label = { Text("Özel domain (ör. eksisozluk.com)") }
                            )
                            Button(
                                onClick = {
                                    onAddCustomDomain(domainInput)
                                    if (SmartProfileSelector.normalizeDomain(domainInput) != null) {
                                        domainInput = ""
                                    }
                                },
                                enabled = domainInput.isNotBlank() && !uiState.isScanningAllProfiles && !uiState.isTestingProfile
                            ) {
                                Text("Ekle")
                            }
                        }

                        if (uiState.customTestDomains.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                uiState.customTestDomains.forEach { domain ->
                                    InputChip(
                                        selected = true,
                                        onClick = { onRemoveCustomDomain(domain) },
                                        enabled = !uiState.isScanningAllProfiles && !uiState.isTestingProfile,
                                        label = {
                                            Text(
                                                text = "$domain  ✕",
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Strateji Tarama Sonuçları + Probe Özeti/Akordeon + Dürüst Engel Uyarısı (index 2, sabit)
        item(key = "probe_details", contentType = "probe_details") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Strateji Tarama Sonuçları
                AnimatedVisibility(
                    visible = uiState.strategyEvaluations.isNotEmpty(),
                    enter = expandVertically(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ) + fadeIn(animationSpec = tween(220)),
                    exit = shrinkVertically(
                        animationSpec = spring(stiffness = Spring.StiffnessMedium)
                    ) + fadeOut(animationSpec = tween(160))
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Strateji Tarama Sonuçları (${uiState.strategyEvaluations.size} profil)",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        uiState.strategyEvaluations.forEach { eval ->
                            StrategyEvaluationCard(
                                eval = eval,
                                isRecommended = uiState.recommendedProfileId == eval.profile.id,
                                isSelected = uiState.selectedProfile?.id == eval.profile.id,
                                onApply = { onApplyProfile(eval.profile.id) },
                                onApplyAndConnect = { onApplyAndConnectProfile(eval.profile) }
                            )
                        }
                    }
                }

                // Probe Sonuçları (Açılır-Kapanır)
                if (uiState.probeResults.isNotEmpty()) {
                    ProbeSummaryHeaderCard(
                        passed = passedProbeCount,
                        total = uiState.probeResults.size,
                        failedProbes = failedProbes,
                        isExpanded = isProbeListExpanded,
                        onToggleExpand = { isProbeListExpanded = !isProbeListExpanded }
                    )

                    AnimatedVisibility(
                        visible = isProbeListExpanded,
                        enter = expandVertically(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ) + fadeIn(animationSpec = tween(220)),
                        exit = shrinkVertically(
                            animationSpec = spring(stiffness = Spring.StiffnessMedium)
                        ) + fadeOut(animationSpec = tween(160))
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            uiState.probeResults.forEach { probe ->
                                ProbeResultRow(probe = probe)
                            }
                        }
                    }
                }

                // Dürüst IP/UDP Engel Uyarısı (herhangi bir probe başarısız olduğunda)
                AnimatedVisibility(
                    visible = uiState.hasProbeFailure || uiState.isLikelyIpOrUdpBlocked,
                    enter = expandVertically(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ) + fadeIn(animationSpec = tween(220)),
                    exit = shrinkVertically(
                        animationSpec = spring(stiffness = Spring.StiffnessMedium)
                    ) + fadeOut(animationSpec = tween(160))
                ) {
                    HonestBlockWarningCard(
                        allFailed = uiState.allProbesFailed,
                        summary = uiState.selectorSummary
                    )
                }
            }
        }
            }

            DiagnosticsSection.SPEEDTEST -> {
        // Hız Testi (Speedtest) Kartı
        item(key = "speed_test_card", contentType = "speed_test") {
            SpeedTestCard(
                speedTestResult = uiState.speedTestResult,
                isRunning = uiState.isRunningSpeedTest,
                isVpnConnected = isVpnConnected,
                selectedProvider = uiState.selectedSpeedTestProvider,
                defaultProviderId = uiState.defaultSpeedTestProviderId,
                availableServers = uiState.availableSpeedTestServers,
                selectedServer = uiState.selectedSpeedTestServer,
                isLoadingServers = uiState.isLoadingSpeedTestServers,
                onStart = onStartSpeedTest,
                onCancel = onCancelSpeedTest,
                onClear = onClearSpeedTestResult,
                onSelectProvider = onSelectSpeedTestProvider,
                onSetDefaultProvider = onSetDefaultSpeedTestProvider,
                onSelectServer = onSelectSpeedTestServer,
                onRefreshServers = onRefreshSpeedTestServers,
                onSearchServers = onSearchSpeedTestServers
            )
        }
            }

            DiagnosticsSection.LEAK_DNS -> {
        // DNS & IPv6 Sızıntı Testi Kartı
        item(key = "leak_test_card", contentType = "leak_test") {
            LeakTestCard(
                leakTestResult = uiState.leakTestResult,
                isRunning = uiState.isLeakTestRunning,
                onRunLeakTest = onRunLeakTest,
                onClear = onClearLeakTestResult
            )
        }

        // Canlı Şifreli DNS (DoH) Monitörü (RAM-Only Accordion)
        item(key = "live_dns_monitor_card", contentType = "live_dns_monitor") {
            LiveDnsMonitorCard(
                entries = uiState.liveDnsEntries,
                isExpanded = isLiveDnsExpanded,
                onToggleExpand = { isLiveDnsExpanded = !isLiveDnsExpanded },
                onClear = onClearLiveDns,
                onAddBypassDomain = onAddBypassDomain,
                onAllowAdBlockDomain = onAllowAdBlockDomain
            )
        }

        // Canlı Olay Akışı Başlığı
        item(key = "events_header", contentType = "section_title") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Canlı Sistem Olayları",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${reversedEvents.size} kayıt",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedButton(
                    onClick = {
                        val report = onExportDiagnostics()
                        if (report.isBlank()) {
                            onShowMessage("Dışa aktarılacak tanılama verisi bulunamadı.")
                            return@OutlinedButton
                        }
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "GoodTunnel Tanılama Raporu")
                            putExtra(Intent.EXTRA_TEXT, report)
                        }
                        try {
                            context.startActivity(
                                Intent.createChooser(shareIntent, "Tanılama Raporunu Paylaş")
                            )
                        } catch (_: ActivityNotFoundException) {
                            clipboardManager.setText(AnnotatedString(report))
                            onShowMessage("Paylaşım uygulaması bulunamadı; rapor panoya kopyalandı.")
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("Raporu Paylaş", maxLines = 1)
                }
            }
        }

        if (reversedEvents.isEmpty()) {
            item(key = "events_empty", contentType = "empty") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Text(
                        text = "Henüz tanılama olayı kaydedilmedi. VPN başlatıldığında veya profil test edildiğinde olaylar burada canlı akacaktır.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(
                items = reversedEvents,
                key = { ev -> ev.id },
                contentType = { "diagnostic_event" }
            ) { event ->
                DiagnosticEventCard(
                    event = event,
                    formattedTime = timeFormatter.format(Date(event.timestampMs))
                )
            }
        }
            }
        }
    }
}

@Composable
private fun HonestBlockWarningCard(
    allFailed: Boolean,
    summary: String?
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = GoodTunnelIcons.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(22.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Bu alan adı IP/UDP seviyesinde engelli olabilir.",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = summary ?: if (allFailed) {
                        "Test edilen hedeflerin tamamına ulaşılamadı. Farklı bir operatör profili seçmeyi deneyin; ancak hedef IP veya UDP portları doğrudan engellendiyse yerel DPI aşma yöntemi tek başına yeterli olmaz."
                    } else {
                        "Bazı hedefler yanıt vermedi. Başarısız alan adları veya ses/oyun UDP portları ISS tarafından IP seviyesinde engellenmiş olabilir."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
    }
}

@Composable
private fun SpeedTestCard(
    speedTestResult: SpeedTestResult,
    isRunning: Boolean,
    isVpnConnected: Boolean,
    selectedProvider: SpeedTestProvider,
    defaultProviderId: String,
    availableServers: List<SpeedTestServer>,
    selectedServer: SpeedTestServer?,
    isLoadingServers: Boolean,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onClear: () -> Unit = {},
    onSelectProvider: (SpeedTestProvider) -> Unit = {},
    onSetDefaultProvider: (SpeedTestProvider) -> Unit = {},
    onSelectServer: (SpeedTestServer?) -> Unit = {},
    onRefreshServers: () -> Unit = {},
    onSearchServers: (String?) -> Unit = {}
) {
    var showServerDialog by remember { mutableStateOf(false) }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val connectedGreen = if (isDark) EmeraldConnectedBright else EmeraldConnected
    val badgeText = if (isVpnConnected) "Tünel Üzerinden" else "Doğrudan Ağ"
    val badgeBg = if (isVpnConnected) {
        connectedGreen.copy(alpha = 0.16f)
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val badgeColor = if (isVpnConnected) {
        connectedGreen
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }

    val pingValue = "${speedTestResult.pingMs ?: "--"}"
    val pingSubValue = "ms • J:${speedTestResult.jitterMs ?: "-"}"
    val downloadValue = speedTestResult.downloadMbps?.let { String.format(Locale.US, "%.1f", it) } ?: "--"
    val uploadValue = speedTestResult.uploadMbps?.let { String.format(Locale.US, "%.1f", it) } ?: "--"

    val gaugeMbps = when (speedTestResult.phase) {
        SpeedTestPhase.UPLOAD -> (speedTestResult.uploadMbps ?: 0.0).toFloat()
        SpeedTestPhase.DOWNLOAD -> (speedTestResult.downloadMbps ?: 0.0).toFloat()
        else -> (speedTestResult.downloadMbps ?: 0.0).toFloat()
    }
    val gaugeLabel = when (speedTestResult.phase) {
        SpeedTestPhase.PING -> "Ping ölçülüyor"
        SpeedTestPhase.DOWNLOAD -> "İndirme hızı"
        SpeedTestPhase.UPLOAD -> "Yükleme hızı"
        else -> if (speedTestResult.downloadMbps != null) "İndirme sonucu" else "Ölçüme hazır"
    }
    val hasResult = !isRunning && (speedTestResult.downloadMbps != null || speedTestResult.pingMs != null)
    val isSelectedDefault = selectedProvider.id == defaultProviderId

    val animatedProgress by animateFloatAsState(
        targetValue = speedTestResult.progress.coerceIn(0f, 1f),
        animationSpec = tween(180),
        label = "speed_test_progress"
    )
    val cardBorderColor by animateColorAsState(
        targetValue = if (isRunning) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = tween(280),
        label = "speed_test_border_color"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, cardBorderColor)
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
                    text = "Hız Testi",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = badgeBg
                    ) {
                        Text(
                            text = badgeText,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor,
                            maxLines = 1
                        )
                    }
                    if (hasResult) {
                        IconButton(
                            onClick = onClear,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = "Hız testi sonucunu temizle",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // 3'lü Sağlayıcı Segmented Şeridi (Cloudflare | Ookla | LibreSpeed)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SpeedTestProvider.entries.forEach { provider ->
                            val selected = selectedProvider == provider
                            val isDef = provider.id == defaultProviderId
                            val pillBg by animateColorAsState(
                                targetValue = if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
                                animationSpec = tween(180),
                                label = "st_prov_bg_${provider.name}"
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(pillBg)
                                    .clickable(enabled = !isRunning) { onSelectProvider(provider) }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isDef) "${provider.displayName} ★" else provider.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isSelectedDefault) {
                            "${selectedProvider.displayName} (Varsayılan)"
                        } else {
                            "Altyapı: ${selectedProvider.displayName}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelectedDefault) connectedGreen else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!isSelectedDefault && !isRunning) {
                        Text(
                            text = "Varsayılan Yap",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onSetDefaultProvider(selectedProvider) }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // Sunucu Seçici Satırı
            Surface(
                onClick = {
                    if (!isRunning) {
                        onRefreshServers()
                        showServerDialog = true
                    }
                },
                enabled = !isRunning,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val serverSelectorText = when {
                        selectedServer != null -> {
                            val loc = selectedServer.location.trim()
                            val name = selectedServer.name.trim()
                            val joined = if (loc.isNotEmpty() && !loc.equals(name, ignoreCase = true)) {
                                "$loc • $name"
                            } else {
                                name
                            }
                            "Sunucu: $joined"
                        }
                        speedTestResult.phase != SpeedTestPhase.IDLE && speedTestResult.serverLabel.isNotBlank() ->
                            "Sunucu: Otomatik (${speedTestResult.serverLabel})"
                        else -> "Sunucu: Otomatik (En Yakın)"
                    }
                    Text(
                        text = serverSelectorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Seç ›",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            SpeedometerGauge(
                mbps = gaugeMbps,
                phaseLabel = gaugeLabel,
                accentColor = if (speedTestResult.phase == SpeedTestPhase.UPLOAD) {
                    MaterialTheme.colorScheme.primary
                } else {
                    connectedGreen
                }
            )

            val activeServerText = speedTestResult.serverLabel
                .takeIf { it.isNotBlank() && speedTestResult.phase != SpeedTestPhase.IDLE }
            AnimatedVisibility(
                visible = activeServerText != null,
                enter = fadeIn(animationSpec = tween(180)) + expandVertically(),
                exit = fadeOut(animationSpec = tween(140)) + shrinkVertically()
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(connectedGreen)
                        )
                        Text(
                            text = "Test Sunucusu: ${activeServerText.orEmpty()}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SpeedMetricTile(
                    label = "Ping",
                    value = pingValue,
                    subValue = pingSubValue,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
                SpeedMetricTile(
                    label = "İndirme",
                    value = downloadValue,
                    subValue = "Mbps",
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
                SpeedMetricTile(
                    label = "Yükleme",
                    value = uploadValue,
                    subValue = "Mbps",
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }

            AnimatedVisibility(
                visible = isRunning,
                enter = expandVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) + fadeIn(animationSpec = tween(200)),
                exit = shrinkVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessMedium)
                ) + fadeOut(animationSpec = tween(150))
            ) {
                val phaseLabel = when (speedTestResult.phase) {
                    SpeedTestPhase.PING -> "Ping ölçülüyor..."
                    SpeedTestPhase.DOWNLOAD -> "İndirme hızı ölçülüyor..."
                    SpeedTestPhase.UPLOAD -> "Yükleme hızı ölçülüyor..."
                    else -> ""
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = { animatedProgress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    AnimatedVisibility(
                        visible = phaseLabel.isNotEmpty(),
                        enter = fadeIn(animationSpec = tween(180)),
                        exit = fadeOut(animationSpec = tween(140))
                    ) {
                        Text(
                            text = phaseLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            val err = speedTestResult.errorMessage
            if (!err.isNullOrBlank()) {
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (isRunning) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f))
                ) {
                    Text("Testi Durdur")
                }
            } else {
                Button(
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Hız Testini Başlat")
                }
            }
        }
    }

    if (showServerDialog) {
        SpeedTestServerPickerSheet(
            selectedProvider = selectedProvider,
            availableServers = availableServers,
            selectedServer = selectedServer,
            isLoadingServers = isLoadingServers,
            connectedGreen = connectedGreen,
            onSelectServer = { server ->
                onSelectServer(server)
                showServerDialog = false
            },
            onRefreshServers = onRefreshServers,
            onSearchServers = onSearchServers,
            onDismiss = { showServerDialog = false }
        )
    }
}

private val OOKLA_TR_CITY_CHIPS = listOf(
    "İstanbul", "Ankara", "İzmir", "Bursa", "Antalya", "Adana",
    "Konya", "Gaziantep", "Samsun", "Trabzon", "Erzurum", "Kayseri",
    "Mersin", "Eskişehir", "Kocaeli", "Diyarbakır", "Denizli", "Sakarya",
    "Şanlıurfa", "Malatya", "Muğla", "Hatay", "Tekirdağ", "Balıkesir",
    "Aydın", "Manisa", "Van", "Sivas", "Elazığ", "Ordu",
    "Çanakkale", "Kahramanmaraş"
)

private fun normalizeSearchText(text: String): String {
    return text.lowercase(Locale("tr", "TR"))
        .replace('ı', 'i')
        .replace('ş', 's')
        .replace('ğ', 'g')
        .replace('ü', 'u')
        .replace('ö', 'o')
        .replace('ç', 'c')
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedTestServerPickerSheet(
    selectedProvider: SpeedTestProvider,
    availableServers: List<SpeedTestServer>,
    selectedServer: SpeedTestServer?,
    isLoadingServers: Boolean,
    connectedGreen: Color,
    onSelectServer: (SpeedTestServer?) -> Unit,
    onRefreshServers: () -> Unit,
    onSearchServers: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember(selectedProvider) { mutableStateOf("") }
    var selectedCityChip by remember(selectedProvider) { mutableStateOf<String?>(null) }
    var hasRemoteSearch by remember(selectedProvider) { mutableStateOf(false) }

    LaunchedEffect(searchQuery, selectedProvider, selectedCityChip) {
        if (selectedProvider != SpeedTestProvider.OOKLA) return@LaunchedEffect
        if (selectedCityChip != null) return@LaunchedEffect
        val trimmed = searchQuery.trim()
        if (trimmed.isEmpty()) {
            if (hasRemoteSearch) {
                hasRemoteSearch = false
                onSearchServers(null)
            }
            return@LaunchedEffect
        }
        if (trimmed.length >= 2) {
            delay(450L)
            hasRemoteSearch = true
            onSearchServers(normalizeSearchText(trimmed))
        }
    }

    val normalizedQuery = remember(searchQuery) { normalizeSearchText(searchQuery.trim()) }
    val filteredServers = remember(availableServers, normalizedQuery, selectedProvider) {
        if (selectedProvider == SpeedTestProvider.CLOUDFLARE || normalizedQuery.isEmpty()) {
            availableServers
        } else {
            availableServers.filter { server ->
                normalizeSearchText(server.name).contains(normalizedQuery) ||
                    normalizeSearchText(server.location).contains(normalizedQuery) ||
                    normalizeSearchText(server.host).contains(normalizedQuery)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.outlineVariant)
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "${selectedProvider.displayName} Sunucuları",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (selectedProvider != SpeedTestProvider.CLOUDFLARE && filteredServers.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = "${filteredServers.size}",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                IconButton(
                    onClick = {
                        val activeCity = selectedCityChip
                        if (selectedProvider == SpeedTestProvider.OOKLA && activeCity != null) {
                            onSearchServers(normalizeSearchText(activeCity))
                        } else if (selectedProvider == SpeedTestProvider.OOKLA && hasRemoteSearch && normalizedQuery.length >= 2) {
                            onSearchServers(normalizedQuery)
                        } else {
                            searchQuery = ""
                            selectedCityChip = null
                            hasRemoteSearch = false
                            onRefreshServers()
                        }
                    },
                    enabled = !isLoadingServers
                ) {
                    if (isLoadingServers) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Sunucuları yenile",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (selectedProvider == SpeedTestProvider.CLOUDFLARE) {
                val detectedEdge = availableServers.firstOrNull()
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (detectedEdge != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(connectedGreen)
                                )
                                Text(
                                    text = "${detectedEdge.location} • ${detectedEdge.name}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Text(
                            text = "Cloudflare Anycast ağı, hız testini otomatik olarak en yakın uygun veri merkezine yönlendirir; manuel sunucu seçimi bulunmaz.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                SpeedTestServerOptionCard(
                    title = "Otomatik (Anycast Edge)",
                    subtitle = "Cloudflare ağı en yakın veri merkezini otomatik seçer",
                    locationBadge = "Önerilen",
                    isSelected = true,
                    connectedGreen = connectedGreen,
                    onClick = { onSelectServer(null) }
                )
            } else {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    placeholder = {
                        Text(
                            text = if (selectedCityChip != null) {
                                "$selectedCityChip içinde operatör ara..."
                            } else {
                                "Şehir veya operatör ara..."
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    searchQuery = ""
                                    if (selectedCityChip == null && hasRemoteSearch) {
                                        hasRemoteSearch = false
                                        onSearchServers(null)
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Aramayı temizle",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = connectedGreen,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    )
                )

                if (selectedProvider == SpeedTestProvider.OOKLA) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item(key = "city_all") {
                            FilterChip(
                                selected = selectedCityChip == null && searchQuery.isBlank(),
                                onClick = {
                                    selectedCityChip = null
                                    searchQuery = ""
                                    if (hasRemoteSearch) {
                                        hasRemoteSearch = false
                                        onSearchServers(null)
                                    }
                                },
                                label = { Text("Tümü", maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = connectedGreen.copy(alpha = 0.16f),
                                    selectedLabelColor = connectedGreen
                                )
                            )
                        }
                        items(
                            items = OOKLA_TR_CITY_CHIPS,
                            key = { it }
                        ) { city ->
                            FilterChip(
                                selected = selectedCityChip == city,
                                onClick = {
                                    selectedCityChip = city
                                    searchQuery = ""
                                    hasRemoteSearch = true
                                    onSearchServers(normalizeSearchText(city))
                                },
                                label = { Text(city, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = connectedGreen.copy(alpha = 0.16f),
                                    selectedLabelColor = connectedGreen
                                )
                            )
                        }
                    }
                }

                if (isLoadingServers) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = connectedGreen
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "auto_server_option") {
                        SpeedTestServerOptionCard(
                            title = "Otomatik (En Yakın)",
                            subtitle = "Başlatınca uygun sunucuyu otomatik seçer",
                            locationBadge = null,
                            isSelected = selectedServer == null,
                            connectedGreen = connectedGreen,
                            onClick = { onSelectServer(null) }
                        )
                    }

                    if (isLoadingServers && filteredServers.isEmpty()) {
                        item(key = "servers_loading") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 20.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Sunucular yükleniyor…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else if (filteredServers.isEmpty()) {
                        item(key = "servers_empty") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Text(
                                    text = when {
                                        normalizedQuery.isNotEmpty() ->
                                            "\"${searchQuery.trim()}\" için eşleşen sunucu bulunamadı."
                                        selectedCityChip != null ->
                                            "$selectedCityChip için aktif sunucu bulunamadı."
                                        else ->
                                            "Sunucu listesi çekilemedi. Otomatik seçim ile test etmeyi deneyin."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    } else {
                        items(
                            items = filteredServers,
                            key = { it.id }
                        ) { server ->
                            SpeedTestServerOptionCard(
                                title = server.name,
                                subtitle = server.host,
                                locationBadge = server.location.takeIf { it.isNotBlank() },
                                isSelected = selectedServer?.id == server.id,
                                connectedGreen = connectedGreen,
                                onClick = { onSelectServer(server) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedTestServerOptionCard(
    title: String,
    subtitle: String,
    locationBadge: String?,
    isSelected: Boolean,
    connectedGreen: Color,
    onClick: () -> Unit
) {
    val bgColor = if (isSelected) {
        connectedGreen.copy(alpha = 0.10f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val borderColor = if (isSelected) {
        connectedGreen.copy(alpha = 0.6f)
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!locationBadge.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isSelected) {
                                connectedGreen.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        ) {
                            Text(
                                text = locationBadge,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = if (isSelected) {
                                    connectedGreen
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Seçili",
                    tint = connectedGreen,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun SpeedometerGauge(
    mbps: Float,
    phaseLabel: String,
    accentColor: Color
) {
    val normalizedTarget = remember(mbps) {
        val clamped = mbps.coerceIn(0f, 500f)
        (ln(1f + clamped) / ln(501f)).coerceIn(0f, 1f)
    }
    val animatedFraction by animateFloatAsState(
        targetValue = normalizedTarget,
        animationSpec = spring(
            dampingRatio = 0.75f,
            stiffness = Spring.StiffnessLow
        ),
        label = "speedometer_fraction"
    )
    val animatedDisplayMbps by animateFloatAsState(
        targetValue = mbps.coerceAtLeast(0f),
        animationSpec = spring(
            dampingRatio = 0.8f,
            stiffness = Spring.StiffnessLow
        ),
        label = "speedometer_mbps"
    )

    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val tickColor = MaterialTheme.colorScheme.outline
    val hubColor = MaterialTheme.colorScheme.onSurface
    val labelTextColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(234.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Canvas(
            modifier = Modifier
                .size(236.dp)
                .padding(top = 6.dp)
        ) {
            val strokePx = 12.dp.toPx()
            val arcInset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            val topLeft = Offset(arcInset, arcInset)
            val startAngle = 150f
            val sweepTotal = 240f

            // Arka plan yay izi
            drawArc(
                color = trackColor,
                startAngle = startAngle,
                sweepAngle = sweepTotal,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            // Dolan hız yayı
            if (animatedFraction > 0.005f) {
                drawArc(
                    color = accentColor,
                    startAngle = startAngle,
                    sweepAngle = sweepTotal * animatedFraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }

            // Kadran tik işaretleri & sayısal ölçek etiketleri
            val center = Offset(size.width / 2f, size.height / 2f)
            val outerR = (arcSize.minDimension / 2f) - strokePx * 0.9f
            val innerR = outerR - 8.dp.toPx()
            val tickCount = 12
            for (i in 0..tickCount) {
                val deg = startAngle + (sweepTotal * i / tickCount.toFloat())
                val rad = deg * (PI.toFloat() / 180f)
                val p1 = Offset(center.x + cos(rad) * innerR, center.y + sin(rad) * innerR)
                val p2 = Offset(center.x + cos(rad) * outerR, center.y + sin(rad) * outerR)
                val activeTick = (i / tickCount.toFloat()) <= animatedFraction + 0.01f
                drawLine(
                    color = if (activeTick && animatedFraction > 0.01f) accentColor else tickColor,
                    start = p1,
                    end = p2,
                    strokeWidth = if (i % 3 == 0) 2.2.dp.toPx() else 1.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            val labelPaint = Paint().apply {
                isAntiAlias = true
                textAlign = Paint.Align.CENTER
                textSize = 10.dp.toPx()
                color = labelTextColor
            }
            val labelR = outerR - 18.dp.toPx()
            val scaleMarks = listOf(0, 10, 50, 100, 250, 500)
            scaleMarks.forEach { mark ->
                val frac = (ln(1f + mark.toFloat()) / ln(501f)).coerceIn(0f, 1f)
                val deg = startAngle + sweepTotal * frac
                val rad = deg * (PI.toFloat() / 180f)
                val lx = center.x + cos(rad) * labelR
                val ly = center.y + sin(rad) * labelR + 3.5.dp.toPx()
                drawContext.canvas.nativeCanvas.drawText(mark.toString(), lx, ly, labelPaint)
            }

            // Konik ibre (merkez göbeği açık)
            val needleDeg = startAngle + (sweepTotal * animatedFraction)
            val needleRad = needleDeg * (PI.toFloat() / 180f)
            val perpRad = needleRad + (PI.toFloat() / 2f)
            val needleLen = outerR - 10.dp.toPx()
            val baseHalfWidth = 3.2.dp.toPx()
            val tipHalfWidth = 0.8.dp.toPx()

            val tipCenter = Offset(center.x + cos(needleRad) * needleLen, center.y + sin(needleRad) * needleLen)
            val needlePath = Path().apply {
                moveTo(center.x + cos(perpRad) * baseHalfWidth, center.y + sin(perpRad) * baseHalfWidth)
                lineTo(tipCenter.x + cos(perpRad) * tipHalfWidth, tipCenter.y + sin(perpRad) * tipHalfWidth)
                lineTo(tipCenter.x - cos(perpRad) * tipHalfWidth, tipCenter.y - sin(perpRad) * tipHalfWidth)
                lineTo(center.x - cos(perpRad) * baseHalfWidth, center.y - sin(perpRad) * baseHalfWidth)
                close()
            }
            drawPath(path = needlePath, color = hubColor)
            drawCircle(
                color = accentColor,
                radius = 7.dp.toPx(),
                center = center
            )
        }

        // Hız rakamları ibre merkezinin ALTINDA, açık yay boşluğunda konumlanır
        Column(
            modifier = Modifier.padding(top = 148.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = if (animatedDisplayMbps >= 0.05f) {
                    String.format(Locale.US, "%.1f", animatedDisplayMbps)
                } else {
                    "0.0"
                },
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontFeatureSettings = "tnum"
                ),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Mbps • $phaseLabel",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SpeedMetricTile(
    label: String,
    value: String,
    subValue: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontFeatureSettings = "tnum"
                ),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subValue,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun StrategyEvaluationCard(
    eval: ProfileEvaluation,
    isRecommended: Boolean,
    isSelected: Boolean,
    onApply: () -> Unit,
    onApplyAndConnect: () -> Unit
) {
    val successColor = when {
        eval.successPercent >= 75 -> EmeraldConnectedBright
        eval.successPercent > 0 -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.error
    }
    val pingText = if (eval.passedCount > 0 && eval.averageLatencyMs != Long.MAX_VALUE) {
        "${eval.averageLatencyMs} ms"
    } else {
        "—"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isRecommended) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (isRecommended) 1.5.dp else 1.dp,
            color = if (isRecommended) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = eval.profile.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isRecommended) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = EmeraldConnectedBright.copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = "ÖNERİLEN",
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldConnectedBright
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = successColor.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "%${eval.successPercent} • ${eval.passedCount}/${eval.totalCount}",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontFeatureSettings = "tnum"
                            ),
                            fontWeight = FontWeight.Bold,
                            color = successColor
                        )
                    }

                    Text(
                        text = pingText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onApply,
                        enabled = !isSelected,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(if (isSelected) "Seçili" else "Seç", maxLines = 1)
                    }

                    Button(
                        onClick = onApplyAndConnect,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRecommended) {
                                EmeraldConnectedBright
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            contentColor = if (isRecommended) {
                                Color(0xFF042F2E)
                            } else {
                                MaterialTheme.colorScheme.onPrimary
                            }
                        )
                    ) {
                        Text("Bağlan", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProbeSummaryHeaderCard(
    passed: Int,
    total: Int,
    failedProbes: List<TargetProbeResult>,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit
) {
    val clipboardManager = LocalClipboardManager.current
    var allErrorsCopied by remember(failedProbes) { mutableStateOf(false) }

    LaunchedEffect(allErrorsCopied) {
        if (allErrorsCopied) {
            delay(2000L)
            allErrorsCopied = false
        }
    }

    val scoreColor = when {
        total > 0 && passed == total -> EmeraldConnectedBright
        passed > 0 -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.error
    }

    val allErrorReport = remember(failedProbes) {
        failedProbes.joinToString("\n") { probe ->
            probe.errorDetail?.takeIf { it.isNotBlank() }
                ?: "${probe.target.host} | ${probe.errorCode ?: "ERR_FAIL"} | ${probe.errorSummary ?: "Bağlantı hatası"}"
        }
    }

    val arrowRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "probe_arrow_rotation"
    )

    Card(
        onClick = onToggleExpand,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "BTK Site Test Sonuçları",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (isExpanded) "Gizlemek için dokunun" else "Detaylar için dokunun",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = scoreColor.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "$passed/$total",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontFeatureSettings = "tnum"
                            ),
                            fontWeight = FontWeight.Bold,
                            color = scoreColor
                        )
                    }

                    Text(
                        text = "▼",
                        modifier = Modifier.rotate(arrowRotation),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (failedProbes.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${failedProbes.size} sitede erişim hatası",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )

                    OutlinedButton(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(allErrorReport))
                            allErrorsCopied = true
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (allErrorsCopied) {
                                EmeraldConnectedBright.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.outline
                            }
                        )
                    ) {
                        Text(
                            text = if (allErrorsCopied) "Kopyalandı ✓" else "Hataları Kopyala",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (allErrorsCopied) {
                                EmeraldConnectedBright
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProbeResultRow(probe: TargetProbeResult) {
    val clipboardManager = LocalClipboardManager.current
    var copied by remember(probe.target.host, probe.errorCode, probe.errorDetail) {
        mutableStateOf(false)
    }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2000L)
            copied = false
        }
    }

    val statusColor = if (probe.reachable) EmeraldConnectedBright else MaterialTheme.colorScheme.error
    val statusBadgeText = if (probe.reachable) {
        if (probe.httpStatusCode != null) {
            "${probe.latencyMs} ms • ${probe.httpStatusCode}"
        } else {
            "${probe.latencyMs} ms"
        }
    } else {
        "ENGEL / HATA"
    }
    val detailNote = buildList {
        if (!probe.reachable && probe.target.requiresUdp) {
            add("Oyun/ses (UDP) engelli olabilir")
        }
        probe.errorSummary?.takeIf { it.isNotBlank() }?.let { add(it) }
    }.joinToString(" • ")

    val errorCodeLabel = probe.errorCode?.takeIf { it.isNotBlank() } ?: "ERR_FAIL"
    val copyPayload = probe.errorDetail?.takeIf { it.isNotBlank() }
        ?: "${probe.target.host} | $errorCodeLabel | ${probe.errorSummary ?: "Bağlantı hatası"}"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = probe.target.host,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = statusColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = statusBadgeText,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum"
                        ),
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                        maxLines = 1
                    )
                }
            }

            if (probe.reachable) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = probe.target.category.label,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    if (detailNote.isNotBlank()) {
                        Text(
                            text = detailNote,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = probe.target.category.label,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = errorCodeLabel,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }

                    TextButton(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(copyPayload))
                            copied = true
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (copied) "Kopyalandı ✓" else "Kopyala",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (copied) EmeraldConnectedBright else MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                    }
                }

                if (detailNote.isNotBlank()) {
                    Text(
                        text = detailNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun LeakTestCard(
    leakTestResult: LeakTestResult?,
    isRunning: Boolean,
    onRunLeakTest: () -> Unit,
    onClear: () -> Unit = {}
) {
    val cardBorderColor by animateColorAsState(
        targetValue = when {
            isRunning -> MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
            leakTestResult != null && !leakTestResult.overallPassed -> MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
            else -> MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = tween(250),
        label = "leak_test_border_color"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, cardBorderColor)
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
                    text = "DNS & IPv6 Sızıntı Testi",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )

                if (leakTestResult != null) {
                    val passed = leakTestResult.overallPassed
                    val badgeColor = if (passed) EmeraldConnectedBright else MaterialTheme.colorScheme.error
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = badgeColor.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = if (passed) "Sızıntı Yok" else "Uyarı",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = badgeColor,
                                maxLines = 1
                            )
                        }
                        if (!isRunning) {
                            IconButton(
                                onClick = onClear,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteSweep,
                                    contentDescription = "Sızıntı testi sonucunu temizle",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = "DoH DNS çözümleme, doğrudan IPv6 sızıntı tespiti ve tünel çıkış bütünlüğünü doğrular.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = onRunLeakTest,
                enabled = !isRunning,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isRunning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Sızıntı Testi Çalışıyor...", maxLines = 1)
                } else {
                    Text(
                        text = if (leakTestResult != null) "Sızıntı Testini Tekrarla" else "Sızıntı Testini Başlat",
                        maxLines = 1
                    )
                }
            }

            AnimatedVisibility(
                visible = leakTestResult != null,
                enter = expandVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) + fadeIn(animationSpec = tween(220)),
                exit = shrinkVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessMedium)
                ) + fadeOut(animationSpec = tween(160))
            ) {
                leakTestResult?.let { result ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        LeakTestCheckRow(
                            label = "DoH Kontrolü",
                            item = result.dohCheck
                        )
                        LeakTestCheckRow(
                            label = "IPv6 Sızıntı Kontrolü",
                            item = result.ipv6Check
                        )
                        LeakTestCheckRow(
                            label = "Tünel Bütünlüğü",
                            item = result.tunnelCheck
                        )

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = if (result.isVpnActive) "Çıkış Bilgisi (VPN Aktif)" else "Çıkış Bilgisi (Doğrudan Ağ)",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = result.egressInfo,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LeakTestCheckRow(
    label: String,
    item: LeakTestItem
) {
    val statusColor = if (item.passed) EmeraldConnectedBright else MaterialTheme.colorScheme.error
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = statusColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = if (item.passed) "GEÇTİ" else "UYARI",
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )
                }
            }
            Text(
                text = item.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (item.detail.isNotBlank()) {
                Text(
                    text = item.detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiagnosticEventCard(
    event: DiagnosticEvent,
    formattedTime: String
) {
    val levelName = event.level.name.uppercase()
    val badgeColor = when (levelName) {
        "ERROR", "FATAL" -> MaterialTheme.colorScheme.error
        "WARN", "WARNING" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.secondary
    }
    val metadataLine = remember(event.metadata) {
        event.metadata.entries.joinToString(" • ") { (k, v) -> "$k=$v" }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeColor.copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = levelName,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = event.category.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    if (event.code.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = event.code,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace
                                ),
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = formattedTime,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = event.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (metadataLine.isNotEmpty()) {
                Text(
                    text = metadataLine,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun LiveDnsMonitorCard(
    entries: List<LiveDnsEntry>,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onClear: () -> Unit,
    onAddBypassDomain: (String) -> Unit = {},
    onAllowAdBlockDomain: (String) -> Unit = {}
) {
    val recentEntries = remember(entries) { entries.take(20) }
    val arrowRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "live_dns_arrow_rotation"
    )

    Card(
        onClick = onToggleExpand,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Canlı Şifreli DNS (DoH) Monitörü",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = "${entries.size}",
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontFeatureSettings = "tnum"
                            ),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }

                    IconButton(
                        onClick = onClear,
                        enabled = entries.isNotEmpty(),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Temizle",
                            tint = if (entries.isNotEmpty()) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (isExpanded) "Daralt" else "Genişlet",
                        modifier = Modifier
                            .size(22.dp)
                            .rotate(arrowRotation),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = "Yalnızca RAM'de tutulur, diske asla yazılmaz. Video/CDN domain'lerinin DoH çözümlemesini canlı izleyin.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) + fadeIn(animationSpec = tween(220)),
                exit = shrinkVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessMedium)
                ) + fadeOut(animationSpec = tween(160))
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (recentEntries.isEmpty()) {
                        Text(
                            text = "Henüz canlı DNS kaydı yok. VPN bağlıyken yapılan DoH sorguları burada anlık listelenir.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    } else {
                        recentEntries.forEach { entry ->
                            LiveDnsEntryRow(
                                entry = entry,
                                onAddBypass = { onAddBypassDomain(entry.domain) },
                                onAllowAdBlock = { onAllowAdBlockDomain(entry.domain) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveDnsEntryRow(
    entry: LiveDnsEntry,
    onAddBypass: () -> Unit = {},
    onAllowAdBlock: () -> Unit = {}
) {
    val (badgeText, badgeColor) = when {
        entry.blocked -> "Engellendi" to MaterialTheme.colorScheme.error
        !entry.success -> "Hata" to MaterialTheme.colorScheme.error
        entry.cached -> "Önbellek" to MaterialTheme.colorScheme.secondary
        else -> "DoH" to EmeraldConnectedBright
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = entry.domain,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.width(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = "${entry.latencyMs}ms",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = badgeColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = badgeText,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeColor,
                        maxLines = 1
                    )
                }

                Surface(
                    onClick = if (entry.blocked) onAllowAdBlock else onAddBypass,
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = if (entry.blocked) "İzin Ver" else "+ İstisna",
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
