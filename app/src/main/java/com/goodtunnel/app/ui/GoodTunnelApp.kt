package com.goodtunnel.app.ui

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.goodtunnel.app.BuildConfig
import com.goodtunnel.app.ui.screens.AdBlockManagerDialog
import com.goodtunnel.app.ui.screens.DiagnosticsScreen
import com.goodtunnel.app.ui.screens.DiagnosticsSection
import com.goodtunnel.app.ui.screens.HomeScreen
import com.goodtunnel.app.ui.screens.ProfilesScreen
import com.goodtunnel.app.ui.screens.SettingsFocusTarget
import com.goodtunnel.app.ui.screens.SettingsScreen
import com.goodtunnel.app.ui.theme.EmeraldConnected
import com.goodtunnel.app.ui.theme.EmeraldConnectedBright
import com.goodtunnel.app.update.AppUpdateInfo
import com.goodtunnel.app.vpn.VpnState
import java.util.Locale

enum class GoodTunnelTab(val label: String) {
    CONNECT("Bağlan"),
    PROFILES("Profiller"),
    DIAGNOSTICS("Tanılama"),
    SETTINGS("Ayarlar")
}

@Composable
fun GoodTunnelApp(
    onConnectRequested: (profileId: String, dnsServerId: String, dropQuic: Boolean) -> Unit,
    onDisconnectRequested: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MainViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var activeTab by rememberSaveable { mutableStateOf(GoodTunnelTab.CONNECT) }
    var diagnosticsFocusSection by remember { mutableStateOf(DiagnosticsSection.STRATEGY) }
    var diagnosticsFocusTrigger by remember { mutableIntStateOf(0) }
    var settingsFocusTarget by remember { mutableStateOf(SettingsFocusTarget.NONE) }
    var settingsFocusTrigger by remember { mutableIntStateOf(0) }
    var showAdBlockManager by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    var autoRetriedPendingPath by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(uiState.pendingInstallApkPath) {
        if (uiState.pendingInstallApkPath == null) {
            autoRetriedPendingPath = null
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val pendingPath = uiState.pendingInstallApkPath
        val canInstallPackages = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()
        if (uiState.availableUpdate != null &&
            pendingPath != null &&
            !uiState.isDownloadingUpdate &&
            canInstallPackages &&
            autoRetriedPendingPath != pendingPath
        ) {
            autoRetriedPendingPath = pendingPath
            viewModel.retryPendingApkInstall()
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbarMessage()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            GoodTunnelTopBar(
                activeTab = activeTab,
                selectedProfileName = uiState.selectedProfile?.name,
                vpnState = uiState.vpnState
            )
        },
        bottomBar = {
            FloatingPillNavBar(
                activeTab = activeTab,
                onTabSelected = { activeTab = it }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding)
        ) {
            AnimatedContent(
                targetState = activeTab,
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 32 }) togetherWith
                        fadeOut(tween(140))
                },
                label = "tab_transition"
            ) { tab ->
                val connectByProfileId: (String) -> Unit = { profileId ->
                    val latest = viewModel.uiState.value
                    val profile = latest.profiles.firstOrNull { it.id == profileId }
                    val dropQuic = latest.dropQuicOverride ?: profile?.udp?.dropQuic ?: false
                    onConnectRequested(profileId, latest.selectedDnsPresetId, dropQuic)
                }

                when (tab) {
                    GoodTunnelTab.CONNECT -> {
                        HomeScreen(
                            uiState = uiState,
                            contentPadding = innerPadding,
                            onConnectClick = {
                                val profileId = uiState.selectedProfile?.id ?: uiState.selectedProfileId
                                if (profileId.isNotBlank()) {
                                    onConnectRequested(
                                        profileId,
                                        uiState.selectedDnsPresetId,
                                        uiState.effectiveDropQuic
                                    )
                                } else {
                                    viewModel.showMessage("Önce geçerli bir profil seçin.")
                                }
                            },
                            onDisconnectClick = onDisconnectRequested,
                            onToggleDropQuic = viewModel::setDropQuicEnabled,
                            onToggleAdBlock = viewModel::setAdBlockEnabled,
                            onPauseAdBlockFor5Min = { viewModel.pauseAdBlockForMinutes(5) },
                            onResumeAdBlock = viewModel::resumeAdBlock,
                            onOpenProfiles = { activeTab = GoodTunnelTab.PROFILES },
                            onOpenDiagnostics = { activeTab = GoodTunnelTab.DIAGNOSTICS },
                            onSelectProfile = viewModel::selectProfile,
                            onOpenSettings = {
                                settingsFocusTarget = SettingsFocusTarget.DNS
                                settingsFocusTrigger++
                                activeTab = GoodTunnelTab.SETTINGS
                            },
                            onOpenAdBlockSettings = {
                                showAdBlockManager = true
                            },
                            onFindBestProfile = {
                                diagnosticsFocusSection = DiagnosticsSection.STRATEGY
                                diagnosticsFocusTrigger++
                                activeTab = GoodTunnelTab.DIAGNOSTICS
                                viewModel.runAllProfilesStrategyScan(
                                    onStopVpnRequested = onDisconnectRequested
                                )
                            },
                            onFindAndConnectBestProfile = {
                                diagnosticsFocusSection = DiagnosticsSection.STRATEGY
                                diagnosticsFocusTrigger++
                                activeTab = GoodTunnelTab.DIAGNOSTICS
                                viewModel.runAllProfilesStrategyScan(
                                    autoConnectBest = true,
                                    onStopVpnRequested = onDisconnectRequested,
                                    onConnectWithProfileRequested = connectByProfileId
                                )
                            }
                        )
                    }

                    GoodTunnelTab.PROFILES -> {
                        ProfilesScreen(
                            uiState = uiState,
                            contentPadding = innerPadding,
                            onSelectProfile = viewModel::selectProfile,
                            onTestProfile = viewModel::runSmartSelectorTest,
                            onOpenDiagnostics = { activeTab = GoodTunnelTab.DIAGNOSTICS },
                            onSaveCustomProfile = viewModel::saveCustomProfile,
                            onDeleteCustomProfile = viewModel::deleteCustomProfile,
                            onShareProfileUri = viewModel::encodeProfileShareUri,
                            onImportProfileUri = viewModel::importProfileShareUri
                        )
                    }

                    GoodTunnelTab.DIAGNOSTICS -> {
                        DiagnosticsScreen(
                            uiState = uiState,
                            contentPadding = innerPadding,
                            focusSection = diagnosticsFocusSection,
                            focusSectionTrigger = diagnosticsFocusTrigger,
                            onRunProbeTest = { viewModel.runSmartSelectorTest(uiState.selectedProfile) },
                            onRunAllProfilesScan = {
                                viewModel.runAllProfilesStrategyScan(
                                    onStopVpnRequested = onDisconnectRequested
                                )
                            },
                            onApplyProfile = viewModel::selectProfile,
                            onAddCustomDomain = viewModel::addCustomTestDomain,
                            onRemoveCustomDomain = viewModel::removeCustomTestDomain,
                            onStartSpeedTest = viewModel::startSpeedTest,
                            onCancelSpeedTest = viewModel::cancelSpeedTest,
                            onApplyAndConnectProfile = { profile ->
                                viewModel.selectProfile(profile.id)
                                onConnectRequested(
                                    profile.id,
                                    uiState.selectedDnsPresetId,
                                    uiState.dropQuicOverride ?: profile.udp.dropQuic
                                )
                                activeTab = GoodTunnelTab.CONNECT
                            },
                            onRunLeakTest = viewModel::runLeakTest,
                            onCancelStrategyScan = viewModel::cancelStrategyScan,
                            onScanAndAutoConnect = {
                                viewModel.runAllProfilesStrategyScan(
                                    autoConnectBest = true,
                                    onStopVpnRequested = onDisconnectRequested,
                                    onConnectWithProfileRequested = connectByProfileId
                                )
                            },
                            onExportDiagnostics = viewModel::exportDiagnosticsReport,
                            onShowMessage = viewModel::showMessage,
                            onClearLiveDns = viewModel::clearLiveDnsMonitor,
                            onClearProbeResults = viewModel::clearProbeResults,
                            onClearSpeedTestResult = viewModel::clearSpeedTestResult,
                            onClearLeakTestResult = viewModel::clearLeakTestResult,
                            onSelectSpeedTestProvider = viewModel::selectSpeedTestProvider,
                            onSetDefaultSpeedTestProvider = viewModel::setDefaultSpeedTestProvider,
                            onSelectSpeedTestServer = viewModel::selectSpeedTestServer,
                            onRefreshSpeedTestServers = { viewModel.loadSpeedTestServers() },
                            onSearchSpeedTestServers = { query -> viewModel.loadSpeedTestServers(searchQuery = query) },
                            onAddBypassDomain = viewModel::addBypassDomain
                        )
                    }

                    GoodTunnelTab.SETTINGS -> {
                        SettingsScreen(
                            uiState = uiState,
                            contentPadding = innerPadding,
                            focusTarget = settingsFocusTarget,
                            focusTrigger = settingsFocusTrigger,
                            onSelectDnsPreset = viewModel::selectDnsPreset,
                            onSaveCustomDoh = viewModel::saveCustomDohConfig,
                            onSetAdBlockEnabled = viewModel::setAdBlockEnabled,
                            onResetAdBlockStats = viewModel::resetAdBlockStats,
                            onOpenAdBlockManager = { showAdBlockManager = true },
                            onAddDisallowedPackage = viewModel::addDisallowedPackage,
                            onRemoveDisallowedPackage = viewModel::removeDisallowedPackage,
                            onExportProfiles = viewModel::exportProfilesJson,
                            onDismissExportPreview = viewModel::dismissExportPreview,
                            onImportProfiles = viewModel::importProfilesJson,
                            onShowMessage = viewModel::showMessage,
                            onSplitTunnelModeChange = viewModel::setSplitTunnelMode,
                            onLoadInstalledApps = viewModel::loadInstalledApps,
                            onAutoSwitchChange = viewModel::setAutoSwitchOnNetworkChange,
                            onUseProfileDnsChange = viewModel::setUseProfileDns,
                            onClearNetworkCache = viewModel::clearNetworkCache,
                            onAutoStartOnBootChange = viewModel::setAutoStartOnBoot,
                            onAddBypassDomain = viewModel::addBypassDomain,
                            onRemoveBypassDomain = viewModel::removeBypassDomain,
                            onDpiRoutingModeChange = viewModel::setDpiRoutingMode,
                            onApplyBankingGovPreset = viewModel::applyBankingGovBypassPreset,
                            onApplyGamesShoppingPreset = viewModel::applyGamesShoppingBypassPreset,
                            onCheckForUpdates = { viewModel.checkForUpdates(manual = true) },
                            onOpenWhatsNew = viewModel::openWhatsNewDialog,
                            onUpdateSavedNetworkProfile = viewModel::updateSavedNetworkProfile,
                            onRenameSavedNetwork = viewModel::renameSavedNetwork,
                            onRemoveSavedNetwork = viewModel::removeSavedNetwork,
                            onRefreshActiveNetwork = viewModel::refreshActiveNetworkInfo
                        )
                    }
                }
            }
        }
    }

    if (showAdBlockManager) {
        AdBlockManagerDialog(
            uiState = uiState,
            onSetEnabled = viewModel::setAdBlockEnabled,
            onPauseForMinutes = viewModel::pauseAdBlockForMinutes,
            onResumeNow = viewModel::resumeAdBlock,
            onApplyProtectionLevel = viewModel::applyAdBlockProtectionLevel,
            onSetAutoUpdate = viewModel::setAdBlockAutoUpdate,
            onToggleFilterList = viewModel::toggleAdBlockFilterList,
            onUpdateAllLists = viewModel::updateAdBlockFilterLists,
            onUpdateSingleList = viewModel::updateSingleAdBlockFilterList,
            onInspectList = viewModel::inspectAdBlockFilterList,
            onDismissInspector = viewModel::dismissInspectedFilterList,
            onAddWhitelist = viewModel::addAdBlockWhitelistDomain,
            onRemoveWhitelist = viewModel::removeAdBlockWhitelistDomain,
            onAddBlacklist = viewModel::addAdBlockBlacklistDomain,
            onRemoveBlacklist = viewModel::removeAdBlockBlacklistDomain,
            onCheckDomain = viewModel::checkDomainAdBlockStatus,
            onAddRulesBatch = viewModel::addAdBlockRulesBatch,
            onExportRulesText = viewModel::exportAdBlockRulesText,
            onAddCustomList = viewModel::addCustomAdBlockList,
            onRemoveCustomList = viewModel::removeCustomAdBlockList,
            onSelectDnsPreset = viewModel::selectDnsPreset,
            onResetStats = viewModel::resetAdBlockStats,
            onShowMessage = viewModel::showMessage,
            onDismiss = {
                viewModel.dismissInspectedFilterList()
                viewModel.clearDomainCheckStatus()
                showAdBlockManager = false
            }
        )
    }

    val availableUpdate = uiState.availableUpdate
    if (availableUpdate != null) {
        AppUpdateDialog(
            updateInfo = availableUpdate,
            isDownloading = uiState.isDownloadingUpdate,
            downloadProgress = uiState.updateDownloadProgress,
            errorMessage = uiState.updateErrorMessage,
            hasPendingApkInstall = uiState.pendingInstallApkPath != null,
            onStartAutoDownload = viewModel::startAutoDownloadAndInstall,
            onRetryPendingInstall = viewModel::retryPendingApkInstall,
            onOpenManualUpdatePage = viewModel::openManualUpdatePage,
            onDismiss = viewModel::dismissUpdateDialog
        )
    } else if (uiState.showWhatsNewDialog) {
        WhatsNewSheet(
            versionName = BuildConfig.VERSION_NAME,
            onOpenDetailedChangelog = viewModel::openDetailedChangelogPage,
            onDismiss = viewModel::dismissWhatsNewDialog
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WhatsNewSheet(
    versionName: String,
    onOpenDetailedChangelog: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val accentGreen = if (isDark) EmeraldConnectedBright else EmeraldConnected

    val highlights = remember {
        listOf(
            "Baştan Yenilenen Reklam Engelleyici" to "uBlock Origin, AdGuard ve EasyList listeleri, 5 yerleşik koruma modülü, tek dokunuşla koruma seviyeleri (Hafif / Dengeli / Maksimum), 5–15 dk geçici duraklatma ve tam ekran yönetim.",
            "İstatistikler, Alan Adı Testi & Hızlı Kurallar" to "Kalıcı engelleme sayacı ve oranı (%), en çok engellenen 5 alan adı, anlık alan adı testi, günlükte arama, otomatik ilk indirme ve toplu kural ekleme/yedekleme.",
            "Özel Şifreli DNS (DoH) & Akıllı Uyarılar" to "Elle Özel DoH adresi ve Google DNS desteği, Android Özel DNS (Private DNS) çakışma uyarısı, canlı DNS/QUIC durum senkronizasyonu ve dahili ciadpi rehberi.",
            "Güvenlik Sıkılaştırmaları & Performans" to "SSRF ve yönlendirme koruması, güvenli widget bileşeni, güçlendirilmiş yerel şifreleme ve disk okumadan anlık kural güncellemesiyle daha hızlı deneyim."
        )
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
                .padding(horizontal = 18.dp)
                .padding(bottom = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = accentGreen.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, accentGreen.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = "v$versionName",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = accentGreen
                    )
                }
                Text(
                    text = "Neler Yeni?",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = "GoodTunnel güncellendi. Bu sürümde öne çıkan yenilikler:",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                highlights.forEach { (title, description) ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 5.dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(accentGreen)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onOpenDetailedChangelog,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Detaylı bilgi için tıklayın ›",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Tamam")
            }
        }
    }
}

@Composable
private fun AppUpdateDialog(
    updateInfo: AppUpdateInfo,
    isDownloading: Boolean,
    downloadProgress: Float,
    errorMessage: String?,
    hasPendingApkInstall: Boolean,
    onStartAutoDownload: () -> Unit,
    onRetryPendingInstall: () -> Unit,
    onOpenManualUpdatePage: () -> Unit,
    onDismiss: () -> Unit
) {
    val apkSizeText = if (updateInfo.apkSizeBytes > 0L) {
        String.format(Locale.US, "%.1f MB", updateInfo.apkSizeBytes / (1024.0 * 1024.0))
    } else {
        null
    }
    val fileMetaText = listOfNotNull(
        updateInfo.apkFileName?.takeIf { it.isNotBlank() },
        apkSizeText
    ).joinToString(" • ")

    AlertDialog(
        onDismissRequest = {
            if (!isDownloading) {
                onDismiss()
            }
        },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Yeni Güncelleme Mevcut (${updateInfo.tagName})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Mevcut: v${BuildConfig.VERSION_NAME} → Yeni: v${updateInfo.latestVersion}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (fileMetaText.isNotEmpty()) {
                    Text(
                        text = fileMetaText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 180.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = updateInfo.releaseNotes.ifBlank { "Sürüm notu paylaşılmamış." },
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (isDownloading) {
                    val clampedProgress = downloadProgress.coerceIn(0f, 1f)
                    val percent = (clampedProgress * 100f).toInt()
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        LinearProgressIndicator(
                            progress = { clampedProgress },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "İndiriliyor… %$percent",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = errorMessage,
                            modifier = Modifier.padding(10.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (hasPendingApkInstall) {
                    Button(
                        onClick = onRetryPendingInstall,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Kuruluma Devam Et",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Button(
                        onClick = onStartAutoDownload,
                        enabled = !isDownloading && updateInfo.apkDownloadUrl != null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Oto İndir & Kur",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                OutlinedButton(
                    onClick = onOpenManualUpdatePage,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "GitHub'dan Manuel Kur",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isDownloading) "İndirmeyi İptal Et & Kapat" else "Sonra",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    )
}

internal object GoodTunnelIcons {
    val Shield: ImageVector by lazy {
        ImageVector.Builder(
            name = "Shield",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 2f)
                lineTo(4f, 5.5f)
                verticalLineTo(11.5f)
                curveTo(4f, 16.5f, 7.4f, 20.9f, 12f, 22f)
                curveTo(16.6f, 20.9f, 20f, 16.5f, 20f, 11.5f)
                verticalLineTo(5.5f)
                close()
            }
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 12f)
                lineTo(11.2f, 14.2f)
                lineTo(15.5f, 9.8f)
            }
        }.build()
    }

    val Power: ImageVector by lazy {
        ImageVector.Builder(
            name = "Power",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(12f, 3f)
                verticalLineTo(11f)
            }
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(7.05f, 5.64f)
                arcTo(8.5f, 8.5f, 0f, true, false, 16.95f, 5.64f)
            }
        }.build()
    }

    val Layers: ImageVector by lazy {
        ImageVector.Builder(
            name = "Layers",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3f)
                lineTo(3f, 8f)
                lineTo(12f, 13f)
                lineTo(21f, 8f)
                close()
                moveTo(3f, 12.5f)
                lineTo(12f, 17.5f)
                lineTo(21f, 12.5f)
                moveTo(3f, 17f)
                lineTo(12f, 22f)
                lineTo(21f, 17f)
            }
        }.build()
    }

    val ActivityPulse: ImageVector by lazy {
        ImageVector.Builder(
            name = "ActivityPulse",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 12f)
                horizontalLineTo(7f)
                lineTo(10f, 4.5f)
                lineTo(14f, 19.5f)
                lineTo(17f, 12f)
                horizontalLineTo(21f)
            }
        }.build()
    }

    val Sliders: ImageVector by lazy {
        ImageVector.Builder(
            name = "Sliders",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(4f, 6f)
                horizontalLineTo(20f)
                moveTo(4f, 12f)
                horizontalLineTo(20f)
                moveTo(4f, 18f)
                horizontalLineTo(20f)
            }
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero
            ) {
                moveTo(9f, 4f)
                arcTo(2f, 2f, 0f, true, true, 9f, 8f)
                arcTo(2f, 2f, 0f, true, true, 9f, 4f)
                moveTo(15f, 10f)
                arcTo(2f, 2f, 0f, true, true, 15f, 14f)
                arcTo(2f, 2f, 0f, true, true, 15f, 10f)
                moveTo(10f, 16f)
                arcTo(2f, 2f, 0f, true, true, 10f, 20f)
                arcTo(2f, 2f, 0f, true, true, 10f, 16f)
            }
        }.build()
    }

    val Warning: ImageVector by lazy {
        ImageVector.Builder(
            name = "Warning",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3.5f)
                lineTo(2.5f, 20f)
                horizontalLineTo(21.5f)
                close()
                moveTo(12f, 10f)
                verticalLineTo(14f)
                moveTo(12f, 17f)
                verticalLineTo(17.5f)
            }
        }.build()
    }
}

@Composable
private fun GoodTunnelTopBar(
    activeTab: GoodTunnelTab,
    selectedProfileName: String?,
    vpnState: VpnState
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val connectedGreen = if (isDark) EmeraldConnectedBright else EmeraldConnected
    val connectedBg = if (isDark) Color(0xFF122619) else Color(0xFFDCFCE7)

    val titleText = when (activeTab) {
        GoodTunnelTab.CONNECT -> "GoodTunnel"
        GoodTunnelTab.PROFILES -> "Profiller"
        GoodTunnelTab.DIAGNOSTICS -> "Tanılama"
        GoodTunnelTab.SETTINGS -> "Ayarlar"
    }
    val subtitleText = if (activeTab == GoodTunnelTab.CONNECT) {
        "Yerel DPI & Şifreli DNS"
    } else {
        selectedProfileName ?: "Profil seçilmedi"
    }

    val dotColor by animateColorAsState(
        targetValue = when (vpnState) {
            is VpnState.Connected -> connectedGreen
            is VpnState.Connecting -> MaterialTheme.colorScheme.tertiary
            is VpnState.Error -> MaterialTheme.colorScheme.error
            VpnState.Disconnected -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(260),
        label = "topbar_dot"
    )
    val badgeBg by animateColorAsState(
        targetValue = when (vpnState) {
            is VpnState.Connected -> connectedBg
            is VpnState.Connecting -> MaterialTheme.colorScheme.tertiaryContainer
            is VpnState.Error -> MaterialTheme.colorScheme.errorContainer
            VpnState.Disconnected -> MaterialTheme.colorScheme.surface
        },
        animationSpec = tween(260),
        label = "topbar_badge_bg"
    )
    val badgeBorder by animateColorAsState(
        targetValue = when (vpnState) {
            is VpnState.Connected -> connectedGreen
            is VpnState.Connecting -> MaterialTheme.colorScheme.tertiary
            is VpnState.Error -> MaterialTheme.colorScheme.error
            VpnState.Disconnected -> MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = tween(260),
        label = "topbar_badge_border"
    )
    val badgeLabel = when (vpnState) {
        is VpnState.Connected -> "ŞİFRELİ"
        is VpnState.Connecting -> "BAĞLANIYOR"
        is VpnState.Error -> "HATA"
        VpnState.Disconnected -> "HAZIR"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            AnimatedContent(
                targetState = titleText,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "topbar_title"
            ) { title ->
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = subtitleText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Surface(
            shape = CircleShape,
            color = badgeBg,
            border = BorderStroke(1.dp, badgeBorder)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    modifier = Modifier.size(8.dp),
                    shape = CircleShape,
                    color = dotColor
                ) {}
                Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (vpnState is VpnState.Connected) connectedGreen else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun FloatingPillNavBar(
    activeTab: GoodTunnelTab,
    onTabSelected: (GoodTunnelTab) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            shadowElevation = 8.dp
        ) {
            Row(
                modifier = Modifier
                    .padding(6.dp)
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = 0.78f,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GoodTunnelTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    val pillBg by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        animationSpec = spring(
                            dampingRatio = 0.82f,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "pill_bg_${tab.name}"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(180),
                        label = "pill_fg_${tab.name}"
                    )
                    val itemScale by animateFloatAsState(
                        targetValue = if (selected) 1.0f else 0.94f,
                        animationSpec = spring(
                            dampingRatio = 0.72f,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "pill_scale_${tab.name}"
                    )
                    val interactionSource = remember { MutableInteractionSource() }

                    Row(
                        modifier = Modifier
                            .graphicsLayer {
                                scaleX = itemScale
                                scaleY = itemScale
                            }
                            .clip(CircleShape)
                            .background(pillBg)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null
                            ) { onTabSelected(tab) }
                            .padding(
                                horizontal = if (selected) 16.dp else 14.dp,
                                vertical = 10.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = when (tab) {
                                GoodTunnelTab.CONNECT -> GoodTunnelIcons.Shield
                                GoodTunnelTab.PROFILES -> GoodTunnelIcons.Layers
                                GoodTunnelTab.DIAGNOSTICS -> GoodTunnelIcons.ActivityPulse
                                GoodTunnelTab.SETTINGS -> GoodTunnelIcons.Sliders
                            },
                            contentDescription = tab.label,
                            tint = contentColor,
                            modifier = Modifier.size(20.dp)
                        )
                        AnimatedVisibility(
                            visible = selected,
                            enter = expandHorizontally(
                                animationSpec = spring(
                                    dampingRatio = 0.78f,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            ) + fadeIn(tween(180)),
                            exit = shrinkHorizontally(
                                animationSpec = spring(
                                    dampingRatio = 0.82f,
                                    stiffness = Spring.StiffnessMedium
                                )
                            ) + fadeOut(tween(120))
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = contentColor,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
