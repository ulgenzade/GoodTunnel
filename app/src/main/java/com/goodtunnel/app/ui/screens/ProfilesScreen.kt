package com.goodtunnel.app.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.goodtunnel.app.profile.DpiProfile
import com.goodtunnel.app.ui.MainUiState
import com.goodtunnel.app.ui.theme.EmeraldConnected
import com.goodtunnel.app.ui.theme.EmeraldConnectedBright

private enum class ProfileFilter(val label: String) {
    ALL("Tümü"),
    TR("TR Hazır"),
    CUSTOM("Özel")
}

private data class ProfileEditorState(
    val initialName: String = "",
    val initialArgsText: String = "",
    val initialDropQuic: Boolean = false,
    val baseProfileId: String? = null,
    val editingProfileId: String? = null
)

private val CIADPI_PRESET_CHIPS = listOf(
    "--split 1+s",
    "--disorder 1",
    "--tlsrec 1+s",
    "--fake -1",
    "--ttl 8",
    "--oob 1"
)

@Composable
fun ProfilesScreen(
    uiState: MainUiState,
    contentPadding: PaddingValues,
    onSelectProfile: (String) -> Unit,
    onTestProfile: (DpiProfile) -> Unit,
    onOpenDiagnostics: () -> Unit,
    onSaveCustomProfile: (
        name: String,
        ciadpiArgsText: String,
        dropQuic: Boolean,
        baseProfileId: String?,
        editingProfileId: String?
    ) -> Unit = { _, _, _, _, _ -> },
    onDeleteCustomProfile: (profileId: String) -> Unit = {},
    onShareProfileUri: (DpiProfile) -> String = { "" },
    onImportProfileUri: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    var editorState by remember { mutableStateOf<ProfileEditorState?>(null) }
    var pendingDeleteProfile by remember { mutableStateOf<DpiProfile?>(null) }
    var showImportUriDialog by remember { mutableStateOf(false) }
    var activeFilter by rememberSaveable { mutableStateOf(ProfileFilter.ALL) }
    var expandedProfileId by rememberSaveable { mutableStateOf<String?>(null) }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val connectedGreen = if (isDark) EmeraldConnectedBright else EmeraldConnected
    val connectedBg = if (isDark) Color(0xFF122619) else Color(0xFFDCFCE7)

    val recommendedProfiles = remember(uiState.profiles) {
        uiState.profiles.filter { !it.isCustomProfile() }.take(2)
    }
    val filteredProfiles = remember(uiState.profiles, activeFilter) {
        when (activeFilter) {
            ProfileFilter.ALL -> uiState.profiles
            ProfileFilter.TR -> uiState.profiles.filter { !it.isCustomProfile() }
            ProfileFilter.CUSTOM -> uiState.profiles.filter { it.isCustomProfile() }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "profiles_actions", contentType = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = { editorState = ProfileEditorState() },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Özel Profil",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = { showImportUriDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Linkten Ekle",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (recommendedProfiles.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "ÖNERİLEN TR BENTO",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            recommendedProfiles.forEach { rec ->
                                val isRecSelected = rec.id == uiState.selectedProfileId
                                Surface(
                                    onClick = { onSelectProfile(rec.id) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (isRecSelected) connectedBg else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        if (isRecSelected) 1.5.dp else 1.dp,
                                        if (isRecSelected) connectedGreen else MaterialTheme.colorScheme.outlineVariant
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = if (isRecSelected) "● Aktif" else (rec.tags.firstOrNull() ?: "TR"),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isRecSelected) connectedGreen else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = rec.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Segmente Filtre Çubuğu (Tümü | TR Hazır | Özel)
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
                        ProfileFilter.entries.forEach { filter ->
                            val selected = activeFilter == filter
                            val pillBg by animateColorAsState(
                                targetValue = if (selected) MaterialTheme.colorScheme.surfaceHighCompat() else Color.Transparent,
                                animationSpec = tween(180),
                                label = "profile_filter_${filter.name}"
                            )
                            val fgColor by animateColorAsState(
                                targetValue = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                animationSpec = tween(180),
                                label = "profile_filter_fg_${filter.name}"
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(pillBg)
                                    .clickable { activeFilter = filter }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = filter.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = fgColor,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        if (filteredProfiles.isEmpty()) {
            item(key = "profiles_empty", contentType = "empty") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = if (activeFilter == ProfileFilter.CUSTOM) {
                            "Henüz özel profil eklemediniz. Üstteki 'Özel Profil' veya 'Linkten Ekle' düğmelerini kullanabilirsiniz."
                        } else {
                            "Henüz yüklü profil bulunamadı. Ayarlar sekmesinden JSON profil listesi içe aktarabilirsiniz."
                        },
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(
                items = filteredProfiles,
                key = { it.id },
                contentType = { "profile_card" }
            ) { profile ->
                val isSelected = profile.id == uiState.selectedProfileId
                val isExpanded = expandedProfileId == profile.id
                val isThisTesting = uiState.isTestingProfile && uiState.testingProfileId == profile.id
                val showRecentResult = !uiState.isTestingProfile &&
                    uiState.lastTestedProfileName == profile.name &&
                    uiState.probeResults.isNotEmpty()

                ProfileCard(
                    profile = profile,
                    isSelected = isSelected,
                    isExpanded = isExpanded,
                    isTestingThis = isThisTesting,
                    isAnyTesting = uiState.isTestingProfile,
                    recentPassCount = if (showRecentResult) uiState.probeResults.count { it.reachable } else null,
                    recentTotalCount = if (showRecentResult) uiState.probeResults.size else null,
                    onToggleExpand = {
                        expandedProfileId = if (isExpanded) null else profile.id
                    },
                    onSelect = { onSelectProfile(profile.id) },
                    onTest = { onTestProfile(profile) },
                    onOpenDiagnostics = onOpenDiagnostics,
                    onClone = {
                        editorState = ProfileEditorState(
                            initialName = "${profile.name} (Kopya)",
                            initialArgsText = profile.ciadpiArgs.joinToString(" "),
                            initialDropQuic = profile.udp.dropQuic,
                            baseProfileId = profile.id,
                            editingProfileId = null
                        )
                    },
                    onEdit = {
                        editorState = ProfileEditorState(
                            initialName = profile.name,
                            initialArgsText = profile.ciadpiArgs.joinToString(" "),
                            initialDropQuic = profile.udp.dropQuic,
                            baseProfileId = null,
                            editingProfileId = profile.id
                        )
                    },
                    onDelete = { pendingDeleteProfile = profile },
                    onShare = {
                        val uri = onShareProfileUri(profile)
                        if (uri.isNotBlank()) {
                            clipboardManager.setText(AnnotatedString(uri))
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "GoodTunnel Profili: ${profile.name}")
                                putExtra(Intent.EXTRA_TEXT, uri)
                            }
                            try {
                                context.startActivity(
                                    Intent.createChooser(shareIntent, "Profili Paylaş")
                                )
                            } catch (_: ActivityNotFoundException) {
                                // Paylaşım uygulaması bulunamazsa URI panoya kopyalanmış kalır.
                            }
                        }
                    }
                )
            }
        }
    }

    editorState?.let { current ->
        CustomProfileEditorDialog(
            initialName = current.initialName,
            initialArgsText = current.initialArgsText,
            initialDropQuic = current.initialDropQuic,
            isEditing = current.editingProfileId != null,
            isCloning = current.baseProfileId != null,
            onDismiss = { editorState = null },
            onSave = { name, argsText, dropQuic ->
                onSaveCustomProfile(
                    name,
                    argsText,
                    dropQuic,
                    current.baseProfileId,
                    current.editingProfileId
                )
                editorState = null
            }
        )
    }

    pendingDeleteProfile?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteProfile = null },
            title = {
                Text(text = "Özel Profili Sil")
            },
            text = {
                Text(
                    text = "\"${target.name}\" profilini silmek istediğinize emin misiniz?",
                    softWrap = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteCustomProfile(target.id)
                        pendingDeleteProfile = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Sil")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteProfile = null }) {
                    Text("İptal")
                }
            }
        )
    }

    if (showImportUriDialog) {
        ImportShareUriDialog(
            onDismiss = { showImportUriDialog = false },
            onImport = { uri ->
                onImportProfileUri(uri)
                showImportUriDialog = false
            }
        )
    }
}

@Composable
private fun androidx.compose.material3.ColorScheme.surfaceHighCompat(): Color = surfaceVariant

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileCard(
    profile: DpiProfile,
    isSelected: Boolean,
    isExpanded: Boolean,
    isTestingThis: Boolean,
    isAnyTesting: Boolean,
    recentPassCount: Int?,
    recentTotalCount: Int?,
    onToggleExpand: () -> Unit,
    onSelect: () -> Unit,
    onTest: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onClone: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit
) {
    val isCustom = remember(profile.id, profile.tags) { profile.isCustomProfile() }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val connectedGreen = if (isDark) EmeraldConnectedBright else EmeraldConnected
    val connectedBg = if (isDark) Color(0xFF122619) else Color(0xFFDCFCE7)

    val borderColor by animateColorAsState(
        targetValue = if (isSelected) connectedGreen else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = tween(220),
        label = "profile_border_color"
    )
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) connectedBg.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surface,
        animationSpec = tween(220),
        label = "profile_container_color"
    )

    Surface(
        onClick = onToggleExpand,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = 0.82f,
                    stiffness = Spring.StiffnessMediumLow
                )
            ),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor)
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
                        text = profile.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSelected) connectedGreen else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (profile.description.isNotBlank()) profile.description else "ID: ${profile.id}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (isExpanded) 3 else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    onClick = onSelect,
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) connectedBg else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, if (isSelected) connectedGreen else MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = if (isSelected) "Seçili" else "Seç",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSelected) connectedGreen else MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(180)),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(tween(120))
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    if (profile.verifiedOn.isNotEmpty()) {
                        val verifiedSummary = profile.verifiedOn.joinToString(" • ") { entry ->
                            val ispPart = entry.isp.trim()
                            val connPart = entry.connectionType.trim()
                            when {
                                ispPart.isNotEmpty() && connPart.isNotEmpty() -> "$ispPart ($connPart)"
                                ispPart.isNotEmpty() -> ispPart
                                connPart.isNotEmpty() -> connPart
                                else -> entry.result.ifBlank { "Doğrulanmış" }
                            }
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = EmeraldConnectedBright.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, EmeraldConnectedBright.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Verified,
                                    contentDescription = null,
                                    tint = EmeraldConnectedBright,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Doğrulandı: $verifiedSummary",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = EmeraldConnectedBright,
                                    softWrap = true
                                )
                            }
                        }
                    }

                    if (profile.tags.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            profile.tags.forEach { tag ->
                                FilterChip(
                                    selected = isSelected,
                                    onClick = onSelect,
                                    label = {
                                        Text(
                                            text = tag,
                                            style = MaterialTheme.typography.labelMedium,
                                            softWrap = true
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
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
                            text = profile.ciadpiArgs.joinToString(" ").ifBlank { "(argüman yok)" },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.secondary,
                            softWrap = true
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "DNS: ${profile.dns.type.uppercase()} (${profile.dns.server})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            softWrap = true,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "QUIC: ${if (profile.udp.dropQuic) "Düşür" else "İzin"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            softWrap = true
                        )
                    }

                    if (recentPassCount != null && recentTotalCount != null) {
                        val allOk = recentPassCount == recentTotalCount
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Son test: $recentPassCount/$recentTotalCount hedef erişilebilir",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (allOk) EmeraldConnectedBright else MaterialTheme.colorScheme.tertiary,
                                softWrap = true,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onOpenDiagnostics) {
                                Text("Detaylar", softWrap = true)
                            }
                        }
                    }

                    Button(
                        onClick = onTest,
                        enabled = !isAnyTesting,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        if (isTestingThis) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Test ediliyor...", softWrap = true)
                        } else {
                            Text("Akıllı Seçici Testi", softWrap = true)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FlowRow(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedButton(
                                onClick = onClone,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Klonla", maxLines = 1)
                            }

                            OutlinedButton(
                                onClick = onShare,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Paylaş", maxLines = 1)
                            }
                        }

                        if (isCustom) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                IconButton(onClick = onEdit) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Özel profili düzenle",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(onClick = onDelete) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = "Özel profili sil",
                                        tint = MaterialTheme.colorScheme.error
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CustomProfileEditorDialog(
    initialName: String = "",
    initialArgsText: String = "",
    initialDropQuic: Boolean = false,
    isEditing: Boolean = false,
    isCloning: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (name: String, ciadpiArgsText: String, dropQuic: Boolean) -> Unit
) {
    var name by remember(initialName, isEditing, isCloning) { mutableStateOf(initialName) }
    var argsText by remember(initialArgsText, isEditing, isCloning) { mutableStateOf(initialArgsText) }
    var dropQuic by remember(initialDropQuic, isEditing, isCloning) { mutableStateOf(initialDropQuic) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val dialogTitle = when {
        isEditing -> "Özel Profili Düzenle"
        isCloning -> "Profili Klonla"
        else -> "Yeni Özel Profil"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = dialogTitle, softWrap = true)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        validationError = null
                    },
                    label = { Text("Profil Adı") },
                    placeholder = { Text("Örn. Türk Telekom Özel") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = argsText,
                    onValueChange = {
                        argsText = it
                        validationError = null
                    },
                    label = { Text("ciadpi Argümanları") },
                    placeholder = { Text("--disorder 1 --tlsrec 1+s") },
                    minLines = 2,
                    maxLines = 4,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth()
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Hızlı Argüman Presetleri (dokunarak ekleyin)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        softWrap = true
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CIADPI_PRESET_CHIPS.forEach { preset ->
                            AssistChip(
                                onClick = {
                                    argsText = appendCiadpiPreset(argsText, preset)
                                    validationError = null
                                },
                                label = {
                                    Text(
                                        text = preset,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace
                                        ),
                                        softWrap = true
                                    )
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "QUIC (UDP/443) Engelle",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            softWrap = true
                        )
                        Text(
                            text = "HTTP/3 yerine TCP/TLS kullanımını zorlar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            softWrap = true
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = dropQuic,
                        onCheckedChange = { dropQuic = it }
                    )
                }

                validationError?.let { errorText ->
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        softWrap = true
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedName = name.trim()
                    val trimmedArgs = argsText.trim()
                    when {
                        trimmedName.isEmpty() -> validationError = "Lütfen bir profil adı girin."
                        trimmedArgs.isEmpty() -> validationError = "En az bir ciadpi argümanı girin."
                        else -> onSave(trimmedName, trimmedArgs, dropQuic)
                    }
                }
            ) {
                Text("Kaydet")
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
internal fun ImportShareUriDialog(
    onDismiss: () -> Unit,
    onImport: (String) -> Unit
) {
    var uriInput by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = "Linkten Profil Ekle", softWrap = true)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Paylaşılan GoodTunnel profil bağlantısını yapıştırın.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    softWrap = true
                )

                OutlinedTextField(
                    value = uriInput,
                    onValueChange = {
                        uriInput = it
                        validationError = null
                    },
                    label = { Text("Profil URI") },
                    placeholder = { Text("goodtunnel://profile/v1?...") },
                    minLines = 2,
                    maxLines = 4,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth()
                )

                validationError?.let { errorText ->
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        softWrap = true
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = uriInput.trim()
                    if (trimmed.isEmpty()) {
                        validationError = "Lütfen geçerli bir profil bağlantısı yapıştırın."
                    } else {
                        onImport(trimmed)
                    }
                }
            ) {
                Text("İçe Aktar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("İptal")
            }
        }
    )
}

private fun DpiProfile.isCustomProfile(): Boolean {
    return id.startsWith("custom-", ignoreCase = true) ||
        id.startsWith("custom_", ignoreCase = true) ||
        tags.any { it.equals("Özel", ignoreCase = true) }
}

private fun appendCiadpiPreset(currentArgs: String, preset: String): String {
    val trimmed = currentArgs.trimEnd()
    return if (trimmed.isEmpty()) preset else "$trimmed $preset"
}
