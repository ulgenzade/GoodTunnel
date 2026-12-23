package com.goodtunnel.app.ui.screens

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.goodtunnel.app.BuildConfig
import com.goodtunnel.app.dns.DohPreset
import com.goodtunnel.app.dns.DohResolver
import com.goodtunnel.app.profile.DpiRoutingMode
import com.goodtunnel.app.profile.SavedNetworkEntry
import com.goodtunnel.app.profile.SplitTunnelMode
import com.goodtunnel.app.selector.SmartProfileSelector
import com.goodtunnel.app.ui.AppCategory
import com.goodtunnel.app.ui.InstalledAppInfo
import com.goodtunnel.app.ui.MainUiState
import com.goodtunnel.app.ui.theme.EmeraldConnected
import com.goodtunnel.app.ui.theme.EmeraldConnectedBright

enum class SettingsFocusTarget {
    NONE,
    DNS,
    ADBLOCK
}

private enum class SettingsCategory(val label: String) {
    NETWORK("Ağ & DNS"),
    ROUTING("Yönlendirme"),
    SYSTEM("Sistem & Yedek")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: MainUiState,
    contentPadding: PaddingValues,
    onSelectDnsPreset: (String) -> Unit,
    onAddDisallowedPackage: (String) -> Unit,
    onRemoveDisallowedPackage: (String) -> Unit,
    onExportProfiles: () -> Unit,
    onDismissExportPreview: () -> Unit,
    onImportProfiles: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    focusTarget: SettingsFocusTarget = SettingsFocusTarget.NONE,
    focusTrigger: Int = 0,
    onSaveCustomDoh: (url: String, bootstrapIp: String) -> Unit = { _, _ -> },
    onSetAdBlockEnabled: (Boolean) -> Unit = {},
    onResetAdBlockStats: () -> Unit = {},
    onOpenAdBlockManager: () -> Unit = {},
    onSplitTunnelModeChange: (SplitTunnelMode) -> Unit = {},
    onLoadInstalledApps: () -> Unit = {},
    onAutoSwitchChange: (Boolean) -> Unit = {},
    onUseProfileDnsChange: (Boolean) -> Unit = {},
    onClearNetworkCache: () -> Unit = {},
    onAutoStartOnBootChange: (Boolean) -> Unit = {},
    onAddBypassDomain: (String) -> Unit = {},
    onRemoveBypassDomain: (String) -> Unit = {},
    onAddCustomTestDomain: (String) -> Unit = {},
    onRemoveCustomTestDomain: (String) -> Unit = {},
    onDpiRoutingModeChange: (DpiRoutingMode) -> Unit = {},
    onApplyBankingGovPreset: () -> Unit = {},
    onApplyGamesShoppingPreset: () -> Unit = {},
    onCheckForUpdates: () -> Unit = {},
    onOpenWhatsNew: () -> Unit = {},
    onUpdateSavedNetworkProfile: (keyHash: String, profileId: String) -> Unit = { _, _ -> },
    onRenameSavedNetwork: (keyHash: String, newLabel: String) -> Unit = { _, _ -> },
    onRemoveSavedNetwork: (keyHash: String) -> Unit = {},
    onRefreshActiveNetwork: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current

    var packageInput by rememberSaveable { mutableStateOf("") }
    var bypassDomainInput by rememberSaveable { mutableStateOf("") }
    var testDomainInput by rememberSaveable { mutableStateOf("") }
    var isDefaultTestTargetsExpanded by rememberSaveable { mutableStateOf(false) }
    var showImportDialog by rememberSaveable { mutableStateOf(false) }
    var importJsonInput by rememberSaveable { mutableStateOf("") }
    var showAppsPickerDialog by rememberSaveable { mutableStateOf(false) }
    var showSavedNetworksDialog by rememberSaveable { mutableStateOf(false) }
    var renamingNetwork by remember { mutableStateOf<SavedNetworkEntry?>(null) }
    var renameNetworkInput by remember { mutableStateOf("") }
    var editingProfileForNetwork by remember { mutableStateOf<SavedNetworkEntry?>(null) }
    var isIgnoringBatteryOptimizations by remember {
        mutableStateOf(isBatteryOptimizationIgnored(context))
    }
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var activeCategory by rememberSaveable { mutableStateOf(SettingsCategory.NETWORK) }
    var isDnsExpanded by rememberSaveable { mutableStateOf(false) }
    var isAdBlockExpanded by rememberSaveable { mutableStateOf(false) }
    var customDohUrlInput by rememberSaveable(uiState.customDohUrl) { mutableStateOf(uiState.customDohUrl) }
    var customDohBootstrapInput by rememberSaveable(uiState.customDohBootstrapIp) {
        mutableStateOf(uiState.customDohBootstrapIp)
    }
    var customDohError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(focusTrigger) {
        if (focusTrigger > 0) {
            when (focusTarget) {
                SettingsFocusTarget.DNS -> {
                    activeCategory = SettingsCategory.NETWORK
                    isDnsExpanded = true
                }
                SettingsFocusTarget.ADBLOCK -> {
                    activeCategory = SettingsCategory.NETWORK
                    isAdBlockExpanded = true
                }
                SettingsFocusTarget.NONE -> Unit
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        hasLocationPermission = granted
        onRefreshActiveNetwork()
        if (!granted) {
            onShowMessage("Wi-Fi adını otomatik okumak için konum izni gerekir. Ağ adını manuel de düzenleyebilirsiniz.")
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        isIgnoringBatteryOptimizations = isBatteryOptimizationIgnored(context)
        hasLocationPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        onRefreshActiveNetwork()
    }

    val openJsonFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.onSuccess { text ->
                if (!text.isNullOrBlank()) {
                    importJsonInput = text
                    showImportDialog = true
                } else {
                    onShowMessage("Seçilen dosya boş görünüyor.")
                }
            }.onFailure {
                onShowMessage("Dosya okunamadı: ${it.localizedMessage ?: "Bilinmeyen hata"}")
            }
        }
    }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val connectedGreen = if (isDark) EmeraldConnectedBright else EmeraldConnected
    val connectedBg = if (isDark) Color(0xFF122619) else Color(0xFFDCFCE7)

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Kompakt Sürüm & Güncelleme Şeridi
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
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
                        text = "GoodTunnel v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            uiState.availableUpdate != null -> "Yeni sürüm hazır: v${uiState.availableUpdate.latestVersion}"
                            uiState.isCheckingUpdate -> "Güncellemeler denetleniyor…"
                            else -> "GitHub Releases üzerinden denetle"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (uiState.availableUpdate != null) connectedGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = onCheckForUpdates,
                    enabled = !uiState.isCheckingUpdate,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = if (uiState.isCheckingUpdate) "…" else "Denetle",
                        maxLines = 1
                    )
                }
            }
        }

        // 2x2 Hızlı Ayar Bento Izgarası
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = {
                        activeCategory = SettingsCategory.NETWORK
                        isDnsExpanded = true
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Şifreli DNS (DoH)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = uiState.effectiveDnsDisplayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = connectedGreen,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                val splitSummary = when (uiState.splitTunnelMode) {
                    SplitTunnelMode.EXCLUDE -> "${uiState.disallowedPackages.size} hariç"
                    SplitTunnelMode.INCLUDE -> "${uiState.disallowedPackages.size} dahil"
                }
                Surface(
                    onClick = {
                        onLoadInstalledApps()
                        showAppsPickerDialog = true
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Bölünmüş Tünel",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = splitSummary,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = { onAutoStartOnBootChange(!uiState.autoStartOnBoot) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    color = if (uiState.autoStartOnBoot) connectedBg else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (uiState.autoStartOnBoot) connectedGreen else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Açılışta Başlat",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (uiState.autoStartOnBoot) "Açık" else "Kapalı",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (uiState.autoStartOnBoot) connectedGreen else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    onClick = {
                        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        try {
                            context.startActivity(intent)
                        } catch (_: ActivityNotFoundException) {
                            onShowMessage("Pil optimizasyonu ayarları bu cihazda açılamadı.")
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Pil Optimizasyonu",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (isIgnoringBatteryOptimizations) "Kısıtlamasız" else "Kısıtlı",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isIgnoringBatteryOptimizations) connectedGreen else MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
            }
        }

        // 3'lü Segmented Kategori Kontrolü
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
                SettingsCategory.entries.forEach { category ->
                    val selected = activeCategory == category
                    val pillBg by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
                        animationSpec = tween(180),
                        label = "settings_cat_bg_${category.name}"
                    )
                    val fgColor by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(180),
                        label = "settings_cat_fg_${category.name}"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(pillBg)
                            .clickable { activeCategory = category }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = category.label,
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

        AnimatedContent(
            targetState = activeCategory,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            label = "settings_category_content"
        ) { category ->
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (category) {
                    SettingsCategory.NETWORK -> {
                        // Şifreli DNS (DoH) Seçimi (Açılır / Kapanır)
                        val dnsArrowRotation by animateFloatAsState(
                            targetValue = if (isDnsExpanded) 180f else 0f,
                            animationSpec = tween(240),
                            label = "dns_arrow_rotation"
                        )
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize(
                                    animationSpec = spring(
                                        dampingRatio = 0.85f,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                ),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { isDnsExpanded = !isDnsExpanded }
                                        .padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = "Şifreli DNS (DoH)",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Seçili: ${uiState.effectiveDnsDisplayName}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = connectedGreen,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = if (isDnsExpanded) "Daralt" else "Genişlet",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.graphicsLayer { rotationZ = dnsArrowRotation }
                                    )
                                }

                                AnimatedVisibility(
                                    visible = isDnsExpanded,
                                    enter = expandVertically(tween(260)) + fadeIn(tween(200)),
                                    exit = shrinkVertically(tween(220)) + fadeOut(tween(150))
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = "DNS tabanlı engellemeleri ve DNS zehirlenmesini önlemek için şifreli DNS (HTTPS üzerinden DNS) çözümleyicisi seçin.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )

                                        uiState.selectedProfile?.let { profile ->
                                            Text(
                                                text = "Seçili profil DNS'i: ${profile.dns.type.uppercase()} • ${profile.dns.server}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                        }

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onUseProfileDnsChange(!uiState.useProfileDns) }
                                                .padding(vertical = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(end = 12.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    text = "Profil DNS'ini Önceliklendir",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = "Açıkken seçili profilin kendi DoH ayarı genel önayarın yerine kullanılır.",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Switch(
                                                checked = uiState.useProfileDns,
                                                onCheckedChange = onUseProfileDnsChange
                                            )
                                        }

                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                        DohPreset.entries.forEach { preset ->
                                            val selected = preset.id == uiState.selectedDnsPresetId
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .clickable { onSelectDnsPreset(preset.id) }
                                                    .padding(vertical = 5.dp, horizontal = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                RadioButton(
                                                    selected = selected,
                                                    onClick = { onSelectDnsPreset(preset.id) }
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Text(
                                                            text = preset.displayName,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                            color = if (selected) connectedGreen else MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f, fill = false)
                                                        )
                                                        if (preset != DohPreset.CUSTOM) {
                                                            Surface(
                                                                shape = RoundedCornerShape(6.dp),
                                                                color = if (preset.isNumericIpEndpoint) connectedBg else MaterialTheme.colorScheme.surfaceVariant
                                                            ) {
                                                                Text(
                                                                    text = if (preset.isNumericIpEndpoint) "IP DoH" else "Alan Adı",
                                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = if (preset.isNumericIpEndpoint) connectedGreen else MaterialTheme.colorScheme.onSurfaceVariant
                                                                )
                                                            }
                                                        }
                                                    }
                                                    val subtitle = if (preset == DohPreset.CUSTOM) {
                                                        uiState.customDohUrl.ifBlank { preset.description }
                                                    } else {
                                                        "${preset.description} • ${preset.dohUrl}"
                                                    }
                                                    Text(
                                                        text = subtitle,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }

                                        AnimatedVisibility(
                                            visible = uiState.selectedDnsPreset == DohPreset.CUSTOM,
                                            enter = expandVertically(tween(220)) + fadeIn(tween(180)),
                                            exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
                                        ) {
                                            Surface(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 4.dp),
                                                shape = RoundedCornerShape(14.dp),
                                                color = MaterialTheme.colorScheme.surfaceVariant,
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(12.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Text(
                                                        text = "Özel DoH Sunucu Bilgileri",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    OutlinedTextField(
                                                        value = customDohUrlInput,
                                                        onValueChange = {
                                                            customDohUrlInput = it
                                                            customDohError = null
                                                        },
                                                        label = { Text("DoH URL (HTTPS)") },
                                                        placeholder = { Text("https://dns.ornek.com/dns-query") },
                                                        singleLine = true,
                                                        textStyle = MaterialTheme.typography.bodySmall.copy(
                                                            fontFamily = FontFamily.Monospace
                                                        ),
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    OutlinedTextField(
                                                        value = customDohBootstrapInput,
                                                        onValueChange = {
                                                            customDohBootstrapInput = it
                                                            customDohError = null
                                                        },
                                                        label = { Text("Bootstrap IP (İsteğe bağlı)") },
                                                        placeholder = { Text("Örn. 1.1.1.1") },
                                                        singleLine = true,
                                                        textStyle = MaterialTheme.typography.bodySmall.copy(
                                                            fontFamily = FontFamily.Monospace
                                                        ),
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    customDohError?.let { err ->
                                                        Text(
                                                            text = err,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.error
                                                        )
                                                    }
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.End
                                                    ) {
                                                        Button(
                                                            onClick = {
                                                                val urlCheck = DohResolver.validateCustomDohUrl(customDohUrlInput)
                                                                val ipCheck = DohResolver.validateBootstrapIp(customDohBootstrapInput)
                                                                when {
                                                                    urlCheck.isFailure -> {
                                                                        customDohError = urlCheck.exceptionOrNull()?.localizedMessage
                                                                            ?: "Geçerli bir https:// DoH URL girin."
                                                                    }
                                                                    ipCheck.isFailure -> {
                                                                        customDohError = ipCheck.exceptionOrNull()?.localizedMessage
                                                                            ?: "Geçerli bir IPv4/IPv6 adresi girin."
                                                                    }
                                                                    else -> {
                                                                        customDohError = null
                                                                        onSaveCustomDoh(
                                                                            urlCheck.getOrThrow(),
                                                                            ipCheck.getOrThrow()
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        ) {
                                                            Text("Özel DNS'i Kaydet")
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Dahili Reklam Engelleyici (AdBlock) & Filtre Ayarları
                        val adBlockArrowRotation by animateFloatAsState(
                            targetValue = if (isAdBlockExpanded) 180f else 0f,
                            animationSpec = tween(240),
                            label = "adblock_arrow_rotation"
                        )
                        val adBlockStats = uiState.adBlockStats
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize(
                                    animationSpec = spring(
                                        dampingRatio = 0.85f,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                ),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(
                                1.dp,
                                if (uiState.adBlockEnabled) connectedGreen.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { isAdBlockExpanded = !isAdBlockExpanded },
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = "Reklam Engelleyici (AdBlock)",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (uiState.adBlockEnabled) {
                                                "${adBlockStats.totalBlockedCount} engellendi • ${adBlockStats.activeRuleCount} kural"
                                            } else {
                                                "Kapalı • ${adBlockStats.activeRuleCount} kural hazır"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (uiState.adBlockEnabled) connectedGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Switch(
                                            checked = uiState.adBlockEnabled,
                                            onCheckedChange = onSetAdBlockEnabled
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = if (isAdBlockExpanded) "Daralt" else "Genişlet",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.graphicsLayer { rotationZ = adBlockArrowRotation }
                                        )
                                    }
                                }

                                AnimatedVisibility(
                                    visible = isAdBlockExpanded,
                                    enter = expandVertically(tween(260)) + fadeIn(tween(200)),
                                    exit = shrinkVertically(tween(220)) + fadeOut(tween(150))
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Text(
                                                        text = "Engellenen: ${adBlockStats.totalBlockedCount} • Aktif Kural: ${adBlockStats.activeRuleCount}",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    val lastDomain = adBlockStats.lastBlockedDomain
                                                    Text(
                                                        text = if (!lastDomain.isNullOrBlank()) {
                                                            "Son engellenen: $lastDomain"
                                                        } else {
                                                            "DNS sorguları cihazda filtrelenir (sıfır veri çıkışı)"
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                TextButton(
                                                    onClick = onResetAdBlockStats,
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                                ) {
                                                    Text("Sıfırla", style = MaterialTheme.typography.labelMedium)
                                                }
                                            }
                                        }

                                        Text(
                                            text = "Filtre Yönetimi",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "5 yerleşik koruma modülünü, resmi AdGuard / uBlock / EasyList filtrelerini, her listenin içindeki kuralları ve canlı engelleme günlüğünü tek yerden yönetin.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )

                                        FilledTonalButton(
                                            onClick = onOpenAdBlockManager,
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text("Koruma & Filtre Listelerini Yönet ›")
                                        }
                                    }
                                }
                            }
                        }

                        // Akıllı Ağ Geçişi (Smart Roaming)
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Akıllı Ağ Geçişi (Smart Roaming)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )

                                Surface(
                                    onClick = { showSavedNetworksDialog = true },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Aktif ağ: ${uiState.activeNetworkLabel}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Kayıtlı: ${uiState.savedNetworkCount} · Yönet ›",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = connectedGreen,
                                            maxLines = 1
                                        )
                                    }
                                }

                                if (!hasLocationPermission || uiState.activeNetworkLabel == "Wi-Fi Ağı") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (!hasLocationPermission) {
                                                "Wi-Fi adını otomatik görmek için konum izni gerekir."
                                            } else {
                                                "Wi-Fi adı okunamadı. Cihaz Konum servisinin açık olduğundan emin olun."
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            onClick = {
                                                if (!hasLocationPermission) {
                                                    locationPermissionLauncher.launch(
                                                        arrayOf(
                                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                                        )
                                                    )
                                                } else {
                                                    onRefreshActiveNetwork()
                                                }
                                            },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = if (!hasLocationPermission) "İzin Ver" else "Yenile",
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onAutoSwitchChange(!uiState.autoSwitchOnNetworkChange) }
                                        .padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = "Ağ Değişiminde Otomatik Geçiş",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Wi-Fi ve mobil veri arasında geçiş yapıldığında o ağ için kaydedilmiş profile otomatik geçer.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = uiState.autoSwitchOnNetworkChange,
                                        onCheckedChange = onAutoSwitchChange
                                    )
                                }

                                OutlinedButton(
                                    onClick = onClearNetworkCache,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Ağ Profil Önbelleğini Temizle")
                                }
                            }
                        }
                    }

                    SettingsCategory.ROUTING -> {
                        // Split Tunneling — Uygulama Seçimi / Dışlama
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Split Tunneling (Bölünmüş Tünelleme)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )

                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    val modes = listOf(
                                        SplitTunnelMode.EXCLUDE to "Hariç Tut",
                                        SplitTunnelMode.INCLUDE to "Sadece Seçili"
                                    )
                                    modes.forEachIndexed { index, (mode, label) ->
                                        SegmentedButton(
                                            selected = uiState.splitTunnelMode == mode,
                                            onClick = { onSplitTunnelModeChange(mode) },
                                            shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size)
                                        ) {
                                            Text(
                                                text = label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = when (uiState.splitTunnelMode) {
                                        SplitTunnelMode.EXCLUDE ->
                                            "Listelenen uygulamalar VPN tüneli dışında tutulur. Değişiklikler yeniden bağlanınca uygulanır."
                                        SplitTunnelMode.INCLUDE ->
                                            "Yalnızca listelenen uygulamaların trafiği VPN tünelinden geçirilir. Değişiklikler yeniden bağlanınca uygulanır."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                FilledTonalButton(
                                    onClick = {
                                        onLoadInstalledApps()
                                        showAppsPickerDialog = true
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Uygulama Seç (${uiState.disallowedPackages.size} seçili)")
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = packageInput,
                                        onValueChange = { packageInput = it },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                        label = { Text("Paket adı") },
                                        placeholder = { Text("ör. com.garanti.cepsubesi") }
                                    )
                                    Button(
                                        onClick = {
                                            val trimmed = packageInput.trim()
                                            onAddDisallowedPackage(packageInput)
                                            if (trimmed.isNotEmpty() && trimmed.contains('.') && !trimmed.contains(' ')) {
                                                packageInput = ""
                                            }
                                        }
                                    ) {
                                        Text("Ekle")
                                    }
                                }

                                if (uiState.disallowedPackages.isEmpty()) {
                                    Text(
                                        text = when (uiState.splitTunnelMode) {
                                            SplitTunnelMode.EXCLUDE ->
                                                "Dışlanan uygulama yok — cihazdaki tüm uygulamaların trafiği tünelden geçirilir."
                                            SplitTunnelMode.INCLUDE ->
                                                "Henüz uygulama seçilmedi — yalnızca seçilenler modunda kullanmak için uygulama ekleyin."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    val sortedPackages = remember(uiState.disallowedPackages) {
                                        uiState.disallowedPackages.sorted()
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        sortedPackages.forEach { pkg ->
                                            InputChip(
                                                selected = true,
                                                onClick = { onRemoveDisallowedPackage(pkg) },
                                                label = {
                                                    Text(
                                                        text = "$pkg  ✕",
                                                        style = MaterialTheme.typography.labelMedium
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Domain Bazlı DPI Kuralları
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Domain Bazlı DPI Kuralları",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )

                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    val dpiModes = listOf(
                                        DpiRoutingMode.ALL_EXCEPT_BYPASS to "Tümü (İstisna)",
                                        DpiRoutingMode.ONLY_TARGET_DOMAINS to "Sadece Hedefler"
                                    )
                                    dpiModes.forEachIndexed { index, (mode, label) ->
                                        SegmentedButton(
                                            selected = uiState.dpiRoutingMode == mode,
                                            onClick = { onDpiRoutingModeChange(mode) },
                                            shape = SegmentedButtonDefaults.itemShape(index = index, count = dpiModes.size)
                                        ) {
                                            Text(
                                                text = label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }
                                    }
                                }

                                if (uiState.dpiRoutingMode == DpiRoutingMode.ONLY_TARGET_DOMAINS) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                    ) {
                                        Text(
                                            text = "Yalnızca engelli siteler (Discord, Roblox, özel test siteleriniz vb.) DPI ayrıştırmasından geçer; diğer tüm siteler sıfır gecikmeyle doğrudan bağlanır.",
                                            modifier = Modifier.padding(12.dp),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                } else {
                                    Text(
                                        text = "Banka, e-Devlet gibi siteleri DPI ayrıştırmasından hariç tutun. Buradaki alan adları yerel tünelin DPI parçalama işleminden muaf tutulur.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = bypassDomainInput,
                                        onValueChange = { bypassDomainInput = it },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                        label = { Text("Alan adı") },
                                        placeholder = { Text("ör. turkiye.gov.tr") }
                                    )
                                    Button(
                                        onClick = {
                                            val trimmed = bypassDomainInput.trim()
                                            onAddBypassDomain(bypassDomainInput)
                                            if (trimmed.isNotEmpty() && trimmed.contains('.') && !trimmed.contains(' ')) {
                                                bypassDomainInput = ""
                                            }
                                        }
                                    ) {
                                        Text("Ekle")
                                    }
                                }

                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = onApplyBankingGovPreset,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = "+ TR Bankalar & e-Devlet",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = onApplyGamesShoppingPreset,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = "+ Oyunlar & TR Alışveriş",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                }

                                if (uiState.bypassDomains.isEmpty()) {
                                    Text(
                                        text = "Henüz hariç tutulan alan adı eklenmedi.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    val sortedBypassDomains = remember(uiState.bypassDomains) {
                                        uiState.bypassDomains.sorted()
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        sortedBypassDomains.forEach { domain ->
                                            InputChip(
                                                selected = true,
                                                onClick = { onRemoveBypassDomain(domain) },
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

                        // Profil Hız / Erişim Test Siteleri Kartı
                        val defaultTestTargets = remember { SmartProfileSelector.defaultTargets() }
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Profil Test Siteleri",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${defaultTestTargets.size} + ${uiState.customTestDomains.size}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }

                                Text(
                                    text = "En hızlı profil taramasında yoklanan 15 varsayılan siteyi görüntüleyin veya kendi test etmek istediğiniz alan adlarını ekleyin.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = testDomainInput,
                                        onValueChange = { testDomainInput = it },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                        label = { Text("Özel test sitesi") },
                                        placeholder = { Text("ör. wikipedia.org") }
                                    )
                                    Button(
                                        onClick = {
                                            onAddCustomTestDomain(testDomainInput)
                                            if (SmartProfileSelector.normalizeDomain(testDomainInput) != null) {
                                                testDomainInput = ""
                                            }
                                        },
                                        enabled = testDomainInput.isNotBlank() &&
                                            !uiState.isScanningAllProfiles &&
                                            !uiState.isTestingProfile
                                    ) {
                                        Text("Ekle")
                                    }
                                }

                                if (uiState.customTestDomains.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        uiState.customTestDomains.forEach { domain ->
                                            InputChip(
                                                selected = true,
                                                onClick = { onRemoveCustomTestDomain(domain) },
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
                                } else {
                                    Text(
                                        text = "Henüz özel test sitesi eklenmedi.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { isDefaultTestTargetsExpanded = !isDefaultTestTargetsExpanded },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Varsayılan ${defaultTestTargets.size} Test Sitesini ${if (isDefaultTestTargetsExpanded) "Gizle" else "Göster"}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = if (isDefaultTestTargetsExpanded) "▲" else "▼",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                if (isDefaultTestTargetsExpanded) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        defaultTestTargets.forEachIndexed { index, target ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "${index + 1}. ${target.host}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = target.category.label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SettingsCategory.SYSTEM -> {
                        // Sistem & Pil Yönetimi
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Sistem & Pil Yönetimi",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onAutoStartOnBootChange(!uiState.autoStartOnBoot) }
                                        .padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = "Cihaz Açılışında Otomatik Başlat",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Telefon yeniden başlatıldığında son seçili profil ile VPN bağlantısını otomatik başlatır.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = uiState.autoStartOnBoot,
                                        onCheckedChange = onAutoStartOnBootChange
                                    )
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Pil Optimizasyonu",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (isIgnoringBatteryOptimizations) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = EmeraldConnected.copy(alpha = 0.16f),
                                            border = BorderStroke(1.dp, EmeraldConnected.copy(alpha = 0.45f))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Surface(
                                                    modifier = Modifier.size(8.dp),
                                                    shape = CircleShape,
                                                    color = EmeraldConnected
                                                ) {}
                                                Text(
                                                    text = "Pil Optimizasyonu Muaf",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = EmeraldConnected
                                                )
                                            }
                                        }
                                    }
                                }

                                if (!isIgnoringBatteryOptimizations) {
                                    Text(
                                        text = "Arka plan pil kısıtlamaları aktifken VPN servisi uyku modunda durdurulabilir. Kesintisiz bağlantı için pil optimizasyonunu kapatın.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                            try {
                                                context.startActivity(intent)
                                            } catch (_: ActivityNotFoundException) {
                                                onShowMessage("Pil optimizasyonu ayarları bu cihazda açılamadı.")
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Pil Kısıtlamasını Kaldır")
                                    }
                                }
                            }
                        }

                        // Uygulama Güncellemesi
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Uygulama Güncellemesi",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Mevcut sürüm: v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FilledTonalButton(
                                    onClick = onCheckForUpdates,
                                    enabled = !uiState.isCheckingUpdate,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (uiState.isCheckingUpdate) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Kontrol ediliyor…")
                                    } else {
                                        Text("Güncellemeleri Kontrol Et")
                                    }
                                }
                                OutlinedButton(
                                    onClick = onOpenWhatsNew,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Son Sürüm Notları")
                                }
                            }
                        }

                        // Profil JSON İçe / Dışa Aktarma
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Profil JSON İçe / Dışa Aktarma",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Topluluk profillerini veya özel yapılandırmalarınızı JSON formatında paylaşın ya da içeri aktarın.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = onExportProfiles,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Dışa Aktar", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Button(
                                        onClick = { showImportDialog = true },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("İçe Aktar", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }

                                TextButton(
                                    onClick = {
                                        openJsonFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                    }
                                ) {
                                    Text("Cihazdan .json dosyası seç")
                                }
                            }
                        }

                        // Gizlilik ve Telemetrisiz Beyan
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Gizlilik Beyanı — Telemetri Yok",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "GoodTunnel tamamen cihazınızda yerel olarak çalışır. Uzak VPN sunucusu yoktur, analitik veya telemetri toplamaz, tarama içeriğini ve tam URL'leri loglamaz.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }

    if (showSavedNetworksDialog) {
        AlertDialog(
            onDismissRequest = { showSavedNetworksDialog = false },
            title = {
                Text(text = "Kayıtlı Ağlar (${uiState.savedNetworks.size})")
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!hasLocationPermission || uiState.activeNetworkLabel == "Wi-Fi Ağı") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (!hasLocationPermission) {
                                        "Wi-Fi adını otomatik görmek için konum izni gerekir."
                                    } else {
                                        "Wi-Fi adı okunamadı. Konum servisi açık mı kontrol edin."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        if (!hasLocationPermission) {
                                            locationPermissionLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                                )
                                            )
                                        } else {
                                            onRefreshActiveNetwork()
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (!hasLocationPermission) "İzin Ver" else "Yenile",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.savedNetworks.isEmpty()) {
                        Text(
                            text = "Henüz kayıtlı ağ yok. Bir Wi-Fi veya mobil ağda profil seçtiğinizde ya da bağlandığınızda ağ buraya eklenir.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        uiState.savedNetworks.forEach { entry ->
                            val assignedProfileName = uiState.profiles
                                .firstOrNull { it.id == entry.profileId }
                                ?.name ?: entry.profileId
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = entry.label,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "DPI: $assignedProfileName",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = connectedGreen,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Row {
                                            IconButton(
                                                onClick = {
                                                    renamingNetwork = entry
                                                    renameNetworkInput = entry.label
                                                },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Edit,
                                                    contentDescription = "Ağ adını düzenle",
                                                    modifier = Modifier.size(18.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            IconButton(
                                                onClick = { onRemoveSavedNetwork(entry.keyHash) },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Delete,
                                                    contentDescription = "Kayıtlı ağı sil",
                                                    modifier = Modifier.size(18.dp),
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }

                                    OutlinedButton(
                                        onClick = { editingProfileForNetwork = entry },
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text("Profili Değiştir", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSavedNetworksDialog = false }) {
                    Text("Kapat")
                }
            }
        )
    }

    val targetRename = renamingNetwork
    if (targetRename != null) {
        AlertDialog(
            onDismissRequest = { renamingNetwork = null },
            title = { Text("Ağ Adını Düzenle") },
            text = {
                OutlinedTextField(
                    value = renameNetworkInput,
                    onValueChange = { renameNetworkInput = it },
                    singleLine = true,
                    label = { Text("Ağ adı (ör. Ev Wi-Fi)") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameSavedNetwork(targetRename.keyHash, renameNetworkInput)
                        renamingNetwork = null
                    },
                    enabled = renameNetworkInput.trim().isNotEmpty()
                ) {
                    Text("Kaydet")
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingNetwork = null }) {
                    Text("İptal")
                }
            }
        )
    }

    val targetProfileEdit = editingProfileForNetwork
    if (targetProfileEdit != null) {
        AlertDialog(
            onDismissRequest = { editingProfileForNetwork = null },
            title = { Text("${targetProfileEdit.label} için DPI Seç") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    uiState.profiles.forEach { profile ->
                        val selected = profile.id == targetProfileEdit.profileId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onUpdateSavedNetworkProfile(targetProfileEdit.keyHash, profile.id)
                                    editingProfileForNetwork = null
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = {
                                    onUpdateSavedNetworkProfile(targetProfileEdit.keyHash, profile.id)
                                    editingProfileForNetwork = null
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = profile.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editingProfileForNetwork = null }) {
                    Text("İptal")
                }
            }
        )
    }

    // Dışa Aktarılan JSON Önizleme Dialogu
    val exportedJson = uiState.exportedJsonPreview
    if (exportedJson != null) {
        AlertDialog(
            onDismissRequest = onDismissExportPreview,
            title = { Text("Dışa Aktarılan Profiller (JSON)") },
            text = {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = exportedJson,
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(exportedJson))
                        onShowMessage("Profil JSON'u panoya kopyalandı.")
                        onDismissExportPreview()
                    }
                ) {
                    Text("Kopyala")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "GoodTunnel Profilleri")
                                putExtra(Intent.EXTRA_TEXT, exportedJson)
                            }
                            try {
                                context.startActivity(
                                    Intent.createChooser(shareIntent, "Profilleri Paylaş")
                                )
                            } catch (_: ActivityNotFoundException) {
                                clipboardManager.setText(AnnotatedString(exportedJson))
                                onShowMessage("Paylaşım uygulaması bulunamadı; JSON panoya kopyalandı.")
                            }
                        }
                    ) {
                        Text("Paylaş")
                    }
                    TextButton(onClick = onDismissExportPreview) {
                        Text("Kapat")
                    }
                }
            }
        )
    }

    // JSON İçe Aktarma Dialogu
    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Profil JSON İçe Aktar") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Profil JSON içeriğini aşağıya yapıştırın:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = importJsonInput,
                        onValueChange = { importJsonInput = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 140.dp, max = 260.dp),
                        textStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        placeholder = { Text("[{\"id\": \"...\", \"name\": \"...\"}]") }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onImportProfiles(importJsonInput)
                        showImportDialog = false
                    }
                ) {
                    Text("İçe Aktar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text("İptal")
                }
            }
        )
    }

    if (showAppsPickerDialog) {
        InstalledAppsPickerDialog(
            installedApps = uiState.installedApps,
            isLoading = uiState.isLoadingInstalledApps,
            selectedPackages = uiState.disallowedPackages,
            splitTunnelMode = uiState.splitTunnelMode,
            onToggleApp = { packageName, shouldSelect ->
                if (shouldSelect) {
                    onAddDisallowedPackage(packageName)
                } else {
                    onRemoveDisallowedPackage(packageName)
                }
            },
            onDismiss = { showAppsPickerDialog = false }
        )
    }
}

@Composable
private fun InstalledAppsPickerDialog(
    installedApps: List<InstalledAppInfo>,
    isLoading: Boolean = false,
    selectedPackages: Set<String>,
    splitTunnelMode: SplitTunnelMode,
    onToggleApp: (packageName: String, select: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showSystemApps by rememberSaveable { mutableStateOf(false) }
    var selectedCategory by rememberSaveable { mutableStateOf(AppCategory.ALL) }

    val filteredApps = remember(installedApps, searchQuery, showSystemApps, selectedCategory) {
        val q = searchQuery.trim()
        installedApps.filter { app ->
            val passesSystem = showSystemApps || !app.isSystemApp
            val passesCategory = selectedCategory == AppCategory.ALL || app.category == selectedCategory
            val passesQuery = q.isEmpty() ||
                app.label.contains(q, ignoreCase = true) ||
                app.packageName.contains(q, ignoreCase = true)
            passesSystem && passesCategory && passesQuery
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = when (splitTunnelMode) {
                        SplitTunnelMode.EXCLUDE -> "Tünel Dışı Uygulamalar"
                        SplitTunnelMode.INCLUDE -> "Tünellenecek Uygulamalar"
                    }
                )
                Text(
                    text = "${filteredApps.size} uygulama • ${selectedPackages.size} seçili",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Uygulama veya paket ara") }
                )

                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        items = AppCategory.entries,
                        key = { it.name }
                    ) { category ->
                        FilterChip(
                            selected = selectedCategory == category,
                            onClick = { selectedCategory = category },
                            label = {
                                Text(
                                    text = category.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            }
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showSystemApps = !showSystemApps },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Sistem uygulamalarını göster",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Switch(
                        checked = showSystemApps,
                        onCheckedChange = { showSystemApps = it }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                if (isLoading) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                    )
                }

                when {
                    installedApps.isEmpty() && isLoading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                Text(
                                    text = "Kurulu uygulamalar yükleniyor...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    installedApps.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Gösterilecek uygulama bulunamadı.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    filteredApps.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Aramayla eşleşen uygulama bulunamadı.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 180.dp, max = 340.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            items(
                                items = filteredApps,
                                key = { it.packageName },
                                contentType = { "installed_app" }
                            ) { app ->
                                val checked = app.packageName in selectedPackages
                                val iconBitmap = remember(app.packageName) {
                                    runCatching {
                                        context.packageManager
                                            .getApplicationIcon(app.packageName)
                                            .toBitmap(width = 72, height = 72)
                                            .asImageBitmap()
                                    }.getOrNull()
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onToggleApp(app.packageName, !checked) }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (iconBitmap != null) {
                                        Image(
                                            bitmap = iconBitmap,
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Android,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = app.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = app.packageName,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = FontFamily.Monospace
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { isChecked ->
                                            onToggleApp(app.packageName, isChecked)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Tamam")
            }
        }
    )
}

private fun isBatteryOptimizationIgnored(context: Context): Boolean {
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    return powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
}
