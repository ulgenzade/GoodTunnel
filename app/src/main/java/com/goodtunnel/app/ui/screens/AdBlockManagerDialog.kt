package com.goodtunnel.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.material3.AssistChip
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.goodtunnel.app.adblock.AdBlockCategory
import com.goodtunnel.app.adblock.AdBlockFilterList
import com.goodtunnel.app.adblock.AdBlockFilterPresets
import com.goodtunnel.app.adblock.AdBlockProtectionLevel
import com.goodtunnel.app.dns.DohPreset
import com.goodtunnel.app.ui.MainUiState
import com.goodtunnel.app.ui.theme.EmeraldConnected
import com.goodtunnel.app.ui.theme.EmeraldConnectedBright
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

private enum class AdBlockManagerTab(val label: String) {
    PROTECTION("Koruma"),
    LISTS("Listeler"),
    RULES("Kurallar"),
    LOG("Günlük")
}

private enum class CustomRuleSubTab(val label: String) {
    WHITELIST("İzin Verilenler"),
    BLACKLIST("Özel Engelleme")
}

@Composable
fun AdBlockManagerDialog(
    uiState: MainUiState,
    onSetEnabled: (Boolean) -> Unit,
    onPauseForMinutes: (Int) -> Unit,
    onResumeNow: () -> Unit,
    onApplyProtectionLevel: (AdBlockProtectionLevel) -> Unit,
    onSetAutoUpdate: (Boolean) -> Unit,
    onToggleFilterList: (listId: String, enabled: Boolean) -> Unit,
    onUpdateAllLists: () -> Unit,
    onUpdateSingleList: (AdBlockFilterList) -> Unit,
    onInspectList: (AdBlockFilterList) -> Unit,
    onDismissInspector: () -> Unit,
    onAddWhitelist: (String) -> Unit,
    onRemoveWhitelist: (String) -> Unit,
    onAddBlacklist: (String) -> Unit,
    onRemoveBlacklist: (String) -> Unit,
    onCheckDomain: (String) -> Unit,
    onAddRulesBatch: (rawText: String, isWhitelist: Boolean) -> Unit,
    onExportRulesText: (isWhitelist: Boolean) -> String,
    onAddCustomList: (name: String, url: String) -> Unit,
    onRemoveCustomList: (listId: String) -> Unit,
    onSelectDnsPreset: (String) -> Unit,
    onResetStats: () -> Unit,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val connectedGreen = if (isDark) EmeraldConnectedBright else EmeraldConnected
    val connectedBg = if (isDark) Color(0xFF122619) else Color(0xFFDCFCE7)
    var activeTab by rememberSaveable { mutableStateOf(AdBlockManagerTab.PROTECTION) }
    var showAddCustomListDialog by rememberSaveable { mutableStateOf(false) }

    val stats = uiState.adBlockStats
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(stats.pausedUntilMs) {
        if (stats.pausedUntilMs > System.currentTimeMillis()) {
            while (true) {
                val current = System.currentTimeMillis()
                nowMs = current
                if (current >= stats.pausedUntilMs) break
                delay(1000L)
            }
        } else {
            nowMs = System.currentTimeMillis()
        }
    }
    val remainingPauseSec = ((stats.pausedUntilMs - nowMs) / 1000L).coerceAtLeast(0L)
    val isPaused = remainingPauseSec > 0L

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Üst Başlık & Ana Aç/Kapa
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Reklam Engelleyici",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = when {
                                isPaused -> "Geçici olarak duraklatıldı (${formatCountdown(remainingPauseSec)})"
                                uiState.adBlockEnabled -> "${formatCount(stats.activeRuleCount)} aktif kural • %${stats.blockRatePercent} engelleme"
                                else -> "Devre dışı • ${formatCount(stats.activeRuleCount)} kural hazır"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = when {
                                isPaused -> MaterialTheme.colorScheme.tertiary
                                uiState.adBlockEnabled -> connectedGreen
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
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
                            onCheckedChange = onSetEnabled
                        )
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Kapat",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Geçici Duraklatma Şeridi (AdBlock açıkken)
                AnimatedVisibility(visible = uiState.adBlockEnabled) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isPaused) {
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Duraklatıldı • ${formatCountdown(remainingPauseSec)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                    TextButton(
                                        onClick = onResumeNow,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Devam Et")
                                    }
                                }
                            }
                        } else {
                            OutlinedButton(
                                onClick = { onPauseForMinutes(5) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Pause,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("5 dk Duraklat", style = MaterialTheme.typography.labelMedium)
                            }
                            OutlinedButton(
                                onClick = { onPauseForMinutes(15) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Pause,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("15 dk Duraklat", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                // Sistem Özel DNS (Private DNS / DoT) Uyarısı
                AnimatedVisibility(visible = uiState.isSystemPrivateDnsActive) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 8.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Android Özel DNS (DoT) Açık",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Cihaz Ayarları → Özel DNS (${uiState.systemPrivateDnsHost ?: "Aktif"}) açıkken reklam engelleme ve yerel DoH devre dışı kalır.",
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
                                    }.onFailure {
                                        onShowMessage("Cihaz ağ ayarları açılamadı.")
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text("Ayarlar", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                // Filtreli DNS + Dahili AdBlock Çakışma İpucu
                AnimatedVisibility(
                    visible = uiState.adBlockEnabled &&
                        uiState.selectedDnsPreset.isAdFilteringServer &&
                        !uiState.isSystemPrivateDnsActive
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 8.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "İpucu: ${uiState.selectedDnsPreset.displayName} sunucu tarafında da reklam engeller.",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "İzin Ver (Whitelist) ve yerel sayaçların tam çalışması için filtresiz bir DoH DNS kullanmanız önerilir.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onSelectDnsPreset(DohPreset.CLOUDFLARE.id) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("Cloudflare'e Geç", style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinedButton(
                                    onClick = { onSelectDnsPreset(DohPreset.ADGUARD_UNFILTERED.id) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("AdGuard Filtresiz", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }

                // Canlı İndirme / Güncelleme İlerleme Çubuğu
                val updateProgress = uiState.adBlockUpdateProgress
                AnimatedVisibility(visible = uiState.isUpdatingAdBlockLists) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (updateProgress != null && updateProgress.totalCount > 0) {
                            LinearProgressIndicator(
                                progress = {
                                    (updateProgress.completedCount.toFloat() / updateProgress.totalCount.toFloat())
                                        .coerceIn(0f, 1f)
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "${updateProgress.currentListName} indiriliyor (${updateProgress.completedCount}/${updateProgress.totalCount})…",
                                style = MaterialTheme.typography.labelSmall,
                                color = connectedGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                text = "Filtre listeleri hazırlanıyor…",
                                style = MaterialTheme.typography.labelSmall,
                                color = connectedGreen
                            )
                        }
                    }
                }

                // 4 Kısa, Kesilmeyen Sekme
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AdBlockManagerTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.surface
                                    else Color.Transparent
                                )
                                .clickable { activeTab = tab }
                                .padding(vertical = 9.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) connectedGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                    modifier = Modifier.weight(1f),
                    label = "adblock_manager_tab"
                ) { tab ->
                    when (tab) {
                        AdBlockManagerTab.PROTECTION -> {
                            BuiltInProtectionTabContent(
                                uiState = uiState,
                                connectedGreen = connectedGreen,
                                connectedBg = connectedBg,
                                onApplyProtectionLevel = onApplyProtectionLevel,
                                onToggleModule = onToggleFilterList,
                                onInspectModule = onInspectList,
                                onAllowTopDomain = onAddWhitelist
                            )
                        }

                        AdBlockManagerTab.LISTS -> {
                            OfficialListsTabContent(
                                uiState = uiState,
                                connectedGreen = connectedGreen,
                                connectedBg = connectedBg,
                                onSetAutoUpdate = onSetAutoUpdate,
                                onToggleFilterList = onToggleFilterList,
                                onUpdateAllLists = onUpdateAllLists,
                                onUpdateSingleList = onUpdateSingleList,
                                onInspectList = onInspectList,
                                onOpenAddCustomDialog = { showAddCustomListDialog = true },
                                onRemoveCustomList = onRemoveCustomList
                            )
                        }

                        AdBlockManagerTab.RULES -> {
                            MyRulesTabContent(
                                uiState = uiState,
                                connectedGreen = connectedGreen,
                                onAddWhitelist = onAddWhitelist,
                                onRemoveWhitelist = onRemoveWhitelist,
                                onAddBlacklist = onAddBlacklist,
                                onRemoveBlacklist = onRemoveBlacklist,
                                onCheckDomain = onCheckDomain,
                                onAddRulesBatch = onAddRulesBatch,
                                onExportRulesText = onExportRulesText,
                                onShowMessage = onShowMessage
                            )
                        }

                        AdBlockManagerTab.LOG -> {
                            BlockedLogTabContent(
                                uiState = uiState,
                                connectedGreen = connectedGreen,
                                onAllowDomain = onAddWhitelist,
                                onResetStats = onResetStats
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddCustomListDialog) {
        AddCustomFilterListDialog(
            onAdd = { name, url ->
                onAddCustomList(name, url)
                showAddCustomListDialog = false
            },
            onDismiss = { showAddCustomListDialog = false }
        )
    }

    val inspectedList = uiState.inspectedFilterList
    if (inspectedList != null) {
        FilterListDetailDialog(
            list = inspectedList,
            isEnabled = inspectedList.id in uiState.enabledAdBlockListIds,
            domains = uiState.inspectedFilterDomains,
            isLoading = uiState.isLoadingInspectedFilter,
            isUpdatingThis = uiState.updatingSingleListId == inspectedList.id,
            whitelist = uiState.adBlockWhitelist,
            connectedGreen = connectedGreen,
            onToggleEnabled = { onToggleFilterList(inspectedList.id, it) },
            onDownloadNow = { onUpdateSingleList(inspectedList) },
            onAddWhitelist = onAddWhitelist,
            onRemoveWhitelist = onRemoveWhitelist,
            onDismiss = onDismissInspector
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BuiltInProtectionTabContent(
    uiState: MainUiState,
    connectedGreen: Color,
    connectedBg: Color,
    onApplyProtectionLevel: (AdBlockProtectionLevel) -> Unit,
    onToggleModule: (String, Boolean) -> Unit,
    onInspectModule: (AdBlockFilterList) -> Unit,
    onAllowTopDomain: (String) -> Unit
) {
    val matchedLevel = remember(uiState.enabledAdBlockListIds) {
        AdBlockProtectionLevel.match(uiState.enabledAdBlockListIds)
    }
    val stats = uiState.adBlockStats

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Tek Dokunuşla Koruma Seviyeleri
        item(key = "protection_levels") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Tek Dokunuşla Koruma Seviyesi",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (matchedLevel == null) {
                            Text(
                                text = "Özel",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AdBlockProtectionLevel.entries.forEach { level ->
                            val selected = matchedLevel == level
                            Surface(
                                onClick = { onApplyProtectionLevel(level) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) connectedBg else MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(
                                    if (selected) 1.5.dp else 1.dp,
                                    if (selected) connectedGreen else MaterialTheme.colorScheme.outlineVariant
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = level.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selected) connectedGreen else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = level.shortDesc,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Kalıcı İstatistikler & En Çok Engellenen 5 Alan Adı
        item(key = "persistent_stats") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatMetricBox(
                            label = "Bugün",
                            value = formatCount(stats.todayBlockedCount.toInt()),
                            accent = connectedGreen,
                            modifier = Modifier.weight(1f)
                        )
                        StatMetricBox(
                            label = "Toplam",
                            value = formatCount(stats.lifetimeBlockedCount.toInt()),
                            accent = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        StatMetricBox(
                            label = "Engel Oranı",
                            value = "%${stats.blockRatePercent}",
                            accent = connectedGreen,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (stats.topBlockedDomains.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            text = "En Çok Engellenenler (dokunarak izin verebilirsiniz)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            stats.topBlockedDomains.forEach { top ->
                                AssistChip(
                                    onClick = { onAllowTopDomain(top.domain) },
                                    label = {
                                        Text(
                                            text = "${top.domain} · ${top.count}",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = FontFamily.Monospace
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "builtin_header") {
            Text(
                text = "Yerleşik Çevrimdışı Koruma Modülleri",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 2.dp)
            )
        }

        items(
            items = AdBlockFilterPresets.BUILT_IN_MODULES,
            key = { it.id }
        ) { module ->
            val enabled = module.id in uiState.enabledAdBlockListIds
            val domainCount = AdBlockFilterPresets.builtInDomainsFor(module.id).size

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    1.dp,
                    if (enabled) connectedGreen.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = module.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        )
                        Switch(
                            checked = enabled,
                            onCheckedChange = { onToggleModule(module.id, it) }
                        )
                    }

                    Text(
                        text = module.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "$domainCount alan adı • Çevrimdışı hazır",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (enabled) connectedGreen else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        TextButton(
                            onClick = { onInspectModule(module) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Visibility,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("İçeriği Gör", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatMetricBox(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = accent
        )
    }
}

@Composable
private fun OfficialListsTabContent(
    uiState: MainUiState,
    connectedGreen: Color,
    connectedBg: Color,
    onSetAutoUpdate: (Boolean) -> Unit,
    onToggleFilterList: (String, Boolean) -> Unit,
    onUpdateAllLists: () -> Unit,
    onUpdateSingleList: (AdBlockFilterList) -> Unit,
    onInspectList: (AdBlockFilterList) -> Unit,
    onOpenAddCustomDialog: () -> Unit,
    onRemoveCustomList: (String) -> Unit
) {
    val context = LocalContext.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val expandedCategories = remember {
        mutableStateMapOf(
            AdBlockCategory.ADGUARD to true,
            AdBlockCategory.UBLOCK to true,
            AdBlockCategory.EASYLIST to true,
            AdBlockCategory.CUSTOM to true
        )
    }

    val allRemoteLists = remember(uiState.customAdBlockLists) {
        AdBlockFilterPresets.REMOTE_LISTS + uiState.customAdBlockLists.map(AdBlockFilterPresets::toFilterList)
    }
    val queryLower = searchQuery.trim().lowercase()
    val filteredLists = remember(allRemoteLists, queryLower) {
        if (queryLower.isEmpty()) {
            allRemoteLists
        } else {
            allRemoteLists.filter {
                it.name.lowercase().contains(queryLower) ||
                    it.description.lowercase().contains(queryLower) ||
                    it.category.label.lowercase().contains(queryLower)
            }
        }
    }
    val remoteCategories = remember {
        listOf(
            AdBlockCategory.ADGUARD,
            AdBlockCategory.UBLOCK,
            AdBlockCategory.EASYLIST,
            AdBlockCategory.CUSTOM
        )
    }
    val grouped = remember(filteredLists) {
        remoteCategories.mapNotNull { cat ->
            val itemsInCat = filteredLists.filter { it.category == cat }
            if (itemsInCat.isEmpty()) null else cat to itemsInCat
        }
    }

    val openUrl: (String) -> Unit = { url ->
        if (url.startsWith("https://", ignoreCase = true)) {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = onUpdateAllLists,
                enabled = !uiState.isUpdatingAdBlockLists,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                if (uiState.isUpdatingAdBlockLists) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(15.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Güncelleniyor…", style = MaterialTheme.typography.labelMedium)
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Güncelle", style = MaterialTheme.typography.labelMedium)
                }
            }

            OutlinedButton(
                onClick = onOpenAddCustomDialog,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Özel URL", style = MaterialTheme.typography.labelMedium)
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSetAutoUpdate(!uiState.adBlockAutoUpdate) }
                    .padding(horizontal = 2.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                Checkbox(
                    checked = uiState.adBlockAutoUpdate,
                    onCheckedChange = onSetAutoUpdate
                )
                Text(
                    text = "Oto",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Liste ara (AdGuard, uBlock, Türkçe, EasyList)…") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Temizle",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            grouped.forEach { (category, items) ->
                val isCatExpanded = if (queryLower.isNotEmpty()) true else (expandedCategories[category] ?: true)
                val activeInCat = items.count { it.id in uiState.enabledAdBlockListIds }

                item(key = "cat_${category.name}") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            val arrowRot by animateFloatAsState(
                                targetValue = if (isCatExpanded) 180f else 0f,
                                animationSpec = tween(220),
                                label = "cat_arrow_${category.name}"
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        expandedCategories[category] = !isCatExpanded
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = category.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (activeInCat > 0) connectedBg else MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Text(
                                            text = "$activeInCat/${items.size}",
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (activeInCat > 0) connectedGreen else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = if (isCatExpanded) "Daralt" else "Genişlet",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.graphicsLayer { rotationZ = arrowRot }
                                )
                            }

                            AnimatedVisibility(
                                visible = isCatExpanded,
                                enter = expandVertically(tween(220)) + fadeIn(tween(180)),
                                exit = shrinkVertically(tween(180)) + fadeOut(tween(130))
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items.forEach { list ->
                                        val enabled = list.id in uiState.enabledAdBlockListIds
                                        val loadedCount = uiState.adBlockStats.loadedListCounts[list.id] ?: 0
                                        val updatedAtMs = uiState.adBlockStats.listUpdatedAtMs[list.id] ?: 0L
                                        val isUpdatingThis = uiState.updatingSingleListId == list.id

                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                            border = BorderStroke(
                                                1.dp,
                                                if (enabled) connectedGreen.copy(alpha = 0.35f)
                                                else MaterialTheme.colorScheme.outlineVariant
                                            )
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = list.name,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .padding(end = 8.dp)
                                                    )
                                                    Switch(
                                                        checked = enabled,
                                                        onCheckedChange = { onToggleFilterList(list.id, it) }
                                                    )
                                                }

                                                Text(
                                                    text = list.description,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = if (loadedCount > 0) {
                                                            "${formatCount(loadedCount)} kural • ${formatShortDate(updatedAtMs)}"
                                                        } else {
                                                            "İndirilmedi • ${list.estimatedRulesLabel}"
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (loadedCount > 0) connectedGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.weight(1f),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )

                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                    ) {
                                                        TextButton(
                                                            onClick = { onInspectList(list) },
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Visibility,
                                                                contentDescription = null,
                                                                modifier = Modifier.size(15.dp)
                                                            )
                                                            Spacer(modifier = Modifier.width(4.dp))
                                                            Text("İçerik", style = MaterialTheme.typography.labelSmall)
                                                        }

                                                        TextButton(
                                                            onClick = { onUpdateSingleList(list) },
                                                            enabled = !isUpdatingThis && !uiState.isUpdatingAdBlockLists,
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                                        ) {
                                                            if (isUpdatingThis) {
                                                                CircularProgressIndicator(
                                                                    modifier = Modifier.size(14.dp),
                                                                    strokeWidth = 2.dp
                                                                )
                                                            } else {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.Refresh,
                                                                    contentDescription = null,
                                                                    modifier = Modifier.size(15.dp)
                                                                )
                                                            }
                                                            Spacer(modifier = Modifier.width(4.dp))
                                                            Text("Güncelle", style = MaterialTheme.typography.labelSmall)
                                                        }

                                                        if (list.homepageUrl.isNotBlank()) {
                                                            IconButton(
                                                                onClick = { openUrl(list.homepageUrl) },
                                                                modifier = Modifier.size(30.dp)
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                                                    contentDescription = "Resmi sayfa",
                                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    modifier = Modifier.size(15.dp)
                                                                )
                                                            }
                                                        }

                                                        if (list.isCustom) {
                                                            IconButton(
                                                                onClick = { onRemoveCustomList(list.id) },
                                                                modifier = Modifier.size(30.dp)
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.Delete,
                                                                    contentDescription = "Özel listeyi sil",
                                                                    tint = MaterialTheme.colorScheme.error,
                                                                    modifier = Modifier.size(15.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MyRulesTabContent(
    uiState: MainUiState,
    connectedGreen: Color,
    onAddWhitelist: (String) -> Unit,
    onRemoveWhitelist: (String) -> Unit,
    onAddBlacklist: (String) -> Unit,
    onRemoveBlacklist: (String) -> Unit,
    onCheckDomain: (String) -> Unit,
    onAddRulesBatch: (rawText: String, isWhitelist: Boolean) -> Unit,
    onExportRulesText: (isWhitelist: Boolean) -> String,
    onShowMessage: (String) -> Unit
) {
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    var checkInput by rememberSaveable { mutableStateOf("") }
    var ruleTab by rememberSaveable { mutableStateOf(CustomRuleSubTab.WHITELIST) }
    var domainInput by rememberSaveable { mutableStateOf("") }
    var filterQuery by rememberSaveable { mutableStateOf("") }
    var showBatchImportDialog by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. "Bu Alan Adı Engelleniyor mu?" Hızlı Test Kutusu
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Bu Alan Adı Engelleniyor mu?",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = checkInput,
                        onValueChange = { checkInput = it },
                        placeholder = { Text("örn. doubleclick.net veya trendyol.com") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = {
                            if (checkInput.isNotBlank()) onCheckDomain(checkInput)
                        }
                    ) {
                        Text("Kontrol Et")
                    }
                }

                uiState.domainCheckResult?.let { result ->
                    val statusColor = if (result.blocked) MaterialTheme.colorScheme.error else connectedGreen
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = statusColor.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (result.blocked) "ENGELLENİYOR • ${result.domain}" else "İZİNLİ • ${result.domain}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = statusColor
                                )
                                Text(
                                    text = "${result.reason} (${result.sourceName})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(
                                onClick = {
                                    if (result.blocked) onAddWhitelist(result.domain)
                                    else onAddBlacklist(result.domain)
                                }
                            ) {
                                Text(if (result.blocked) "İzin Ver" else "Engelle")
                            }
                        }
                    }
                }
            }
        }

        // 2. İzin Verilenler / Özel Engelleme Sekmeleri
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CustomRuleSubTab.entries.forEach { tab ->
                val selected = ruleTab == tab
                val count = if (tab == CustomRuleSubTab.WHITELIST) {
                    uiState.adBlockWhitelist.size
                } else {
                    uiState.adBlockCustomBlocklist.size
                }
                FilterChip(
                    selected = selected,
                    onClick = { ruleTab = tab },
                    label = { Text("${tab.label} ($count)") },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = domainInput,
                onValueChange = { domainInput = it },
                label = {
                    Text(
                        if (ruleTab == CustomRuleSubTab.WHITELIST) {
                            "İzin verilecek alan adı"
                        } else {
                            "Engellenecek alan adı"
                        }
                    )
                },
                placeholder = { Text("örn. ads.ornek.com") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            FilledTonalButton(
                onClick = {
                    val value = domainInput.trim()
                    if (value.isNotEmpty()) {
                        if (ruleTab == CustomRuleSubTab.WHITELIST) {
                            onAddWhitelist(value)
                        } else {
                            onAddBlacklist(value)
                        }
                        domainInput = ""
                    }
                }
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Ekle")
            }
        }

        // Toplu Ekle & Yedekleme (Kopyala/Yapıştır)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { showBatchImportDialog = true },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Toplu Ekle", style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                onClick = {
                    val text = onExportRulesText(ruleTab == CustomRuleSubTab.WHITELIST)
                    if (text.isBlank()) {
                        onShowMessage("Dışa aktarılacak kural bulunamadı.")
                    } else {
                        clipboardManager.setText(AnnotatedString(text))
                        onShowMessage("Kurallar panoya kopyalandı.")
                    }
                },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Panoya Kopyala", style = MaterialTheme.typography.labelMedium)
            }
        }

        val sourceDomains = if (ruleTab == CustomRuleSubTab.WHITELIST) {
            uiState.adBlockWhitelist
        } else {
            uiState.adBlockCustomBlocklist
        }

        if (sourceDomains.size > 5) {
            OutlinedTextField(
                value = filterQuery,
                onValueChange = { filterQuery = it },
                placeholder = { Text("Kurallarım içinde ara…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        val visibleDomains = remember(sourceDomains, filterQuery) {
            val q = filterQuery.trim().lowercase()
            if (q.isEmpty()) sourceDomains else sourceDomains.filter { it.lowercase().contains(q) }
        }

        if (visibleDomains.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Text(
                    text = if (ruleTab == CustomRuleSubTab.WHITELIST) {
                        "İzin verilen alan adı yok. Bir site yanlışlıkla engelleniyorsa buradan, modül/liste içeriğinden veya Günlük'ten ekleyebilirsiniz."
                    } else {
                        "Özel engellenen alan adı yok. Filtrelerde olmayan reklam/telemetri alan adlarını tek tek veya toplu ekleyebilirsiniz."
                    },
                    modifier = Modifier.padding(14.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                visibleDomains.forEach { domain ->
                    InputChip(
                        selected = true,
                        onClick = {
                            if (ruleTab == CustomRuleSubTab.WHITELIST) {
                                onRemoveWhitelist(domain)
                            } else {
                                onRemoveBlacklist(domain)
                            }
                        },
                        label = {
                            Text(
                                text = domain,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace
                                ),
                                color = if (ruleTab == CustomRuleSubTab.WHITELIST) connectedGreen else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Kaldır",
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    )
                }
            }
        }
    }

    if (showBatchImportDialog) {
        BatchImportRulesDialog(
            targetTitle = if (ruleTab == CustomRuleSubTab.WHITELIST) {
                "İzin Verilenlere Toplu Ekle"
            } else {
                "Özel Engellemeye Toplu Ekle"
            },
            onConfirm = { rawText ->
                onAddRulesBatch(rawText, ruleTab == CustomRuleSubTab.WHITELIST)
                showBatchImportDialog = false
            },
            onDismiss = { showBatchImportDialog = false }
        )
    }
}

@Composable
private fun BatchImportRulesDialog(
    targetTitle: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var batchText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(targetTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Her satıra bir alan adı (veya virgül/boşlukla ayırarak) yapıştırın.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = batchText,
                    onValueChange = { batchText = it },
                    placeholder = { Text("ads.ornek.com\ntracker.ornek.net") },
                    minLines = 4,
                    maxLines = 8,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(batchText) },
                enabled = batchText.isNotBlank()
            ) {
                Text("Ekle")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("İptal")
            }
        }
    )
}

@Composable
private fun BlockedLogTabContent(
    uiState: MainUiState,
    connectedGreen: Color,
    onAllowDomain: (String) -> Unit,
    onResetStats: () -> Unit
) {
    val whitelistSet = remember(uiState.adBlockWhitelist) {
        uiState.adBlockWhitelist.map { it.lowercase() }.toSet()
    }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val q = searchQuery.trim().lowercase()
    val filteredEntries = remember(uiState.adBlockRecentBlocked, q) {
        if (q.isEmpty()) uiState.adBlockRecentBlocked
        else uiState.adBlockRecentBlocked.filter { it.domain.lowercase().contains(q) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Canlı Engelleme Günlüğü",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Son 50 engellenen sorgu yalnızca RAM'de tutulur.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onResetStats) {
                Text("Sıfırla")
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Günlükte ara (ör. adjust, doubleclick)…") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Temizle",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )

        if (filteredEntries.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Text(
                    text = if (uiState.adBlockRecentBlocked.isEmpty()) {
                        "Henüz engellenen sorgu kaydedilmedi. Reklam Engelleyici açıkken tünel üzerinden geçen engellenmiş DNS istekleri burada anlık görünür."
                    } else {
                        "Aramanızla eşleşen engelleme kaydı bulunamadı."
                    },
                    modifier = Modifier.padding(14.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(
                    items = filteredEntries,
                    key = { "${it.timestampMs}_${it.domain}" }
                ) { entry ->
                    val alreadyAllowed = entry.domain.lowercase() in whitelistSet
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.domain,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = formatTimeOnly(entry.timestampMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(
                                onClick = { if (!alreadyAllowed) onAllowDomain(entry.domain) },
                                enabled = !alreadyAllowed,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (alreadyAllowed) "İzinli" else "İzin Ver",
                                    color = if (alreadyAllowed) connectedGreen else MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium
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
private fun AddCustomFilterListDialog(
    onAdd: (name: String, url: String) -> Unit,
    onDismiss: () -> Unit
) {
    var nameInput by remember { mutableStateOf("") }
    var urlInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Özel Filtre Listesi Ekle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "AdGuard, uBlock/EasyList (||domain^) veya Hosts (0.0.0.0 domain) biçimindeki herhangi bir HTTPS listeyi ekleyebilirsiniz.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("Liste Adı") },
                    placeholder = { Text("Örn. Özel Reklam Listem") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    label = { Text("Liste URL (https://...)") },
                    placeholder = { Text("https://.../filter.txt") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(nameInput, urlInput) },
                enabled = nameInput.isNotBlank() && urlInput.isNotBlank()
            ) {
                Text("Ekle ve İndir")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("İptal")
            }
        }
    )
}

@Composable
private fun FilterListDetailDialog(
    list: AdBlockFilterList,
    isEnabled: Boolean,
    domains: List<String>,
    isLoading: Boolean,
    isUpdatingThis: Boolean,
    whitelist: List<String>,
    connectedGreen: Color,
    onToggleEnabled: (Boolean) -> Unit,
    onDownloadNow: () -> Unit,
    onAddWhitelist: (String) -> Unit,
    onRemoveWhitelist: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember(list.id) { mutableStateOf("") }
    val whitelistSet = remember(whitelist) { whitelist.map { it.lowercase() }.toSet() }
    val query = searchQuery.trim().lowercase()
    val filteredDomains = remember(domains, query) {
        if (query.isEmpty()) domains else domains.filter { it.contains(query) }
    }
    val displayedDomains = remember(filteredDomains) {
        filteredDomains.take(500)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(min = 460.dp, max = 720.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    ) {
                        Text(
                            text = list.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${list.category.label} • ${formatCount(domains.size)} kural",
                            style = MaterialTheme.typography.labelSmall,
                            color = connectedGreen
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = onToggleEnabled
                        )
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Kapat"
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = list.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!list.isBuiltIn && list.sourceUrl.isNotBlank()) {
                        Text(
                            text = list.sourceUrl,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                when {
                    isLoading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator()
                                Text(
                                    text = "Liste kuralları okunuyor…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    domains.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "Bu filtre listesi henüz cihaza indirilmemiş.",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "İçeriğindeki alan adlarını incelemek ve gerektiğinde tek tıkla izin vermek için listeyi şimdi indirebilirsiniz.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!list.isBuiltIn) {
                                    Button(
                                        onClick = onDownloadNow,
                                        enabled = !isUpdatingThis
                                    ) {
                                        if (isUpdatingThis) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("İndiriliyor…")
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Listeyi Şimdi İndir")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Alan adı ara (örn. doubleclick, tiktok)…") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Temizle",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (filteredDomains.size > displayedDomains.size) {
                                        "${formatCount(filteredDomains.size)} eşleşmeden ilk ${displayedDomains.size} gösteriliyor (aramayla daraltın)"
                                    } else {
                                        "${formatCount(filteredDomains.size)} / ${formatCount(domains.size)} kural"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!list.isBuiltIn) {
                                    TextButton(
                                        onClick = onDownloadNow,
                                        enabled = !isUpdatingThis,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = if (isUpdatingThis) "Güncelleniyor…" else "Güncelle",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }

                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                items(displayedDomains, key = { it }) { domain ->
                                    val whitelisted = domain in whitelistSet
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(9.dp),
                                        color = if (whitelisted) {
                                            connectedGreen.copy(alpha = 0.08f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                        },
                                        border = BorderStroke(
                                            1.dp,
                                            if (whitelisted) connectedGreen.copy(alpha = 0.4f)
                                            else MaterialTheme.colorScheme.outlineVariant
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = domain,
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontFamily = FontFamily.Monospace
                                                ),
                                                color = if (whitelisted) connectedGreen else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            TextButton(
                                                onClick = {
                                                    if (whitelisted) {
                                                        onRemoveWhitelist(domain)
                                                    } else {
                                                        onAddWhitelist(domain)
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                            ) {
                                                if (whitelisted) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        tint = connectedGreen,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = "İzinli",
                                                        color = connectedGreen,
                                                        style = MaterialTheme.typography.labelSmall
                                                    )
                                                } else {
                                                    Text(
                                                        text = "İzin Ver",
                                                        style = MaterialTheme.typography.labelSmall
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatCount(value: Int): String {
    return NumberFormat.getIntegerInstance(Locale("tr", "TR")).format(value)
}

private fun formatCountdown(seconds: Long): String {
    val mins = seconds / 60L
    val secs = seconds % 60L
    return String.format(Locale.ROOT, "%02d:%02d", mins, secs)
}

private fun formatShortDate(timestampMs: Long): String {
    if (timestampMs <= 0L) return "Önbellek"
    return runCatching {
        SimpleDateFormat("dd.MM HH:mm", Locale("tr", "TR")).format(Date(timestampMs))
    }.getOrDefault("Güncel")
}

private fun formatTimeOnly(timestampMs: Long): String {
    return runCatching {
        SimpleDateFormat("HH:mm:ss", Locale("tr", "TR")).format(Date(timestampMs))
    }.getOrDefault("")
}
