package com.goodtunnel.app.ui

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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
import com.goodtunnel.app.ui.screens.DiagnosticsScreen
import com.goodtunnel.app.ui.screens.DiagnosticsSection
import com.goodtunnel.app.ui.screens.HomeScreen
import com.goodtunnel.app.ui.screens.ProfilesScreen
import com.goodtunnel.app.ui.screens.SettingsScreen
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

@OptIn(ExperimentalMaterial3Api::class)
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
            CenterAlignedTopAppBar(
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                title = {
                    val statusDotColor by animateColorAsState(
                        targetValue = when (uiState.vpnState) {
                            is VpnState.Connected -> EmeraldConnectedBright
                            is VpnState.Connecting -> MaterialTheme.colorScheme.tertiary
                            is VpnState.Error -> MaterialTheme.colorScheme.error
                            VpnState.Disconnected -> MaterialTheme.colorScheme.outline
                        },
                        animationSpec = tween(300),
                        label = "top_bar_status_dot_color"
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            modifier = Modifier.size(8.dp),
                            shape = CircleShape,
                            color = statusDotColor
                        ) {}
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "GoodTunnel",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            )
        },
        bottomBar = {
            Column {
                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    tonalElevation = 0.dp
                ) {
                    GoodTunnelTab.entries.forEach { tab ->
                        val selected = tab == activeTab
                        NavigationBarItem(
                            selected = selected,
                            onClick = { activeTab = tab },
                            icon = {
                                Icon(
                                    imageVector = when (tab) {
                                        GoodTunnelTab.CONNECT -> GoodTunnelIcons.Shield
                                        GoodTunnelTab.PROFILES -> GoodTunnelIcons.Layers
                                        GoodTunnelTab.DIAGNOSTICS -> GoodTunnelIcons.ActivityPulse
                                        GoodTunnelTab.SETTINGS -> GoodTunnelIcons.Sliders
                                    },
                                    contentDescription = tab.label,
                                    modifier = Modifier.size(22.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onSurface,
                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                indicatorColor = MaterialTheme.colorScheme.surfaceVariant,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                }
            }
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
                            onOpenProfiles = { activeTab = GoodTunnelTab.PROFILES },
                            onOpenDiagnostics = { activeTab = GoodTunnelTab.DIAGNOSTICS },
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
                            onClearLiveDns = viewModel::clearLiveDnsMonitor
                        )
                    }

                    GoodTunnelTab.SETTINGS -> {
                        SettingsScreen(
                            uiState = uiState,
                            contentPadding = innerPadding,
                            onSelectDnsPreset = viewModel::selectDnsPreset,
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
                            onCheckForUpdates = { viewModel.checkForUpdates(manual = true) }
                        )
                    }
                }
            }
        }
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
