package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.SizeCalculator
import com.example.data.model.AppSettings
import com.example.data.model.EffectiveMode
import com.example.data.model.InstallHistoryItem
import com.example.data.model.OperationMode
import com.example.installer.PrivilegeManager
import com.example.ui.MainUiState
import com.example.ui.components.ConfirmationGlassDialog
import com.example.ui.components.GlassListCard
import com.example.ui.components.LiquidGlassPanel
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.springPressScale
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.GlacierTeal
import com.example.ui.theme.StatusFail
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusPass
import com.example.ui.theme.StatusWarn
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    ui: MainUiState,
    settings: AppSettings,
    history: List<InstallHistoryItem>,
    isIndonesian: Boolean,
    contentPadding: PaddingValues,
    onPickGsi: () -> Unit,
    onRefresh: () -> Unit,
    onSelectMode: (OperationMode) -> Unit,
    onRequestShizuku: () -> Unit,
    onRebootToDsu: () -> Unit,
    onDiscardDsu: () -> Unit,
    onToggleSticky: (Boolean) -> Unit,
    onOpenWizard: () -> Unit,
    onNavigateInstall: () -> Unit,
    onNavigateDownload: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    var showRebootDialog by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var showStickyDialog by remember { mutableStateOf(false) }

    val status = ui.dsuStatus
    val canPrivilegeExec = ui.effectiveMode != EffectiveMode.ADB
    val heroAccent = when {
        status.isInUse -> StatusPass
        status.isInstalled -> GlacierCyan
        ui.compatibilityReport?.bootloaderLockedWarning == true -> StatusWarn
        else -> GlacierTeal
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 96.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.app_tagline),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onOpenWizard,
                        modifier = Modifier.testTag("home_wizard_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.HelpOutline,
                            contentDescription = stringResource(R.string.btn_open_wizard),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onRefresh()
                        },
                        modifier = Modifier.testTag("home_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.btn_check_status),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }
        }

        // Hero Liquid Glass Status Card (elevated blur / shader tier!)
        item {
            LiquidGlassPanel(
                modifier = Modifier.fillMaxWidth(),
                elevatedBlur = true,
                accentTint = heroAccent,
                shape = RoundedCornerShape(28.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(
                            label = ui.effectiveMode.name.replace('_', ' '),
                            color = when (ui.effectiveMode) {
                                EffectiveMode.ROOT, EffectiveMode.SHIZUKU_ROOT -> StatusPass
                                EffectiveMode.SHIZUKU_ADB -> GlacierCyan
                                EffectiveMode.ADB -> StatusWarn
                            }
                        )
                        if (status.isInstalled) {
                            StatusPill(
                                label = if (status.isSticky) stringResource(R.string.hero_sticky_enabled) else stringResource(R.string.hero_sticky_disabled),
                                color = if (status.isSticky) StatusWarn else StatusInfo
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Layers,
                            contentDescription = null,
                            tint = heroAccent,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    status.isInUse -> stringResource(R.string.hero_status_running)
                                    status.isInstalled -> stringResource(R.string.hero_status_installed)
                                    status.isCheckSupported -> stringResource(R.string.hero_status_none)
                                    else -> stringResource(R.string.hero_status_unknown)
                                },
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val sub = when {
                                status.isCheckSupported && status.rawOutput.isNotBlank() -> status.rawOutput.lines().firstOrNull().orEmpty()
                                isIndonesian -> status.unsupportedReasonId ?: "Siapkan paket GSI atau pilih mode Root/Shizuku."
                                else -> status.unsupportedReasonEn ?: "Prepare a GSI package or enable Root/Shizuku mode."
                            }
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2
                            )
                        }
                    }

                    // Primary CTA
                    val pickInteraction = remember { MutableInteractionSource() }
                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPickGsi()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .springPressScale(pickInteraction)
                            .testTag("home_select_gsi_button"),
                        interactionSource = pickInteraction,
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.btn_select_gsi),
                            style = MaterialTheme.typography.labelLarge
                        )
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                    }

                    // Quick Action Buttons (honest disabled state when mode doesn't support!)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showRebootDialog = true },
                            enabled = canPrivilegeExec && status.isInstalled,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("home_reboot_button"),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (isIndonesian) "Reboot" else "Reboot",
                                maxLines = 1,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        OutlinedButton(
                            onClick = { showStickyDialog = true },
                            enabled = canPrivilegeExec && status.isInstalled,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("home_sticky_button"),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Icon(Icons.Filled.PushPin, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Sticky",
                                maxLines = 1,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        OutlinedButton(
                            onClick = { showDiscardDialog = true },
                            enabled = canPrivilegeExec && status.isInstalled,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = if (canPrivilegeExec && status.isInstalled) StatusFail else MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("home_discard_button"),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (isIndonesian) "Hapus" else "Discard",
                                maxLines = 1,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    if (!canPrivilegeExec) {
                        Text(
                            text = if (isIndonesian) {
                                "Reboot, Sticky, dan Hapus dinonaktifkan pada mode ADB karena memerlukan Root atau Shizuku."
                            } else {
                                "Reboot, Sticky, and Discard are disabled in ADB mode (Root or Shizuku required)."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Bootloader locked warning banner (never claims unofficial GSI boots on locked BL)
        if (ui.compatibilityReport?.bootloaderLockedWarning == true) {
            item {
                GlassListCard(accentTint = StatusWarn, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = StatusWarn, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (isIndonesian) {
                                "Bootloader terdeteksi terkunci (AVB green). Hanya GSI resmi bertanda tangan Google yang bisa boot. GSI komunitas tidak resmi TIDAK akan berjalan."
                            } else {
                                "Bootloader appears locked (AVB green). Only official Google-signed GSIs can boot. Unofficial community GSIs will NOT boot."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Storage & Bootloader summary cards
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassListCard(modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Icon(Icons.Filled.Storage, contentDescription = null, tint = GlacierCyan, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.label_free_space),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = ui.deviceInfo?.let { SizeCalculator.formatBytes(it.dataFreeBytes) } ?: "—",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                GlassListCard(modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Icon(Icons.Filled.Security, contentDescription = null, tint = if (ui.compatibilityReport?.bootloaderLockedWarning == true) StatusWarn else StatusPass, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.label_bootloader),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val blLabel = when {
                            ui.deviceInfo?.flashLocked == "1" -> if (isIndonesian) "Terkunci" else "Locked"
                            ui.deviceInfo?.flashLocked == "0" -> if (isIndonesian) "Terbuka" else "Unlocked"
                            else -> ui.deviceInfo?.verifiedBootState ?: "Unknown"
                        }
                        Text(
                            text = blLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Operation Mode Selector
        item {
            SectionHeader(title = stringResource(R.string.label_active_mode))
            GlassListCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val row1 = listOf(OperationMode.AUTO, OperationMode.ROOT, OperationMode.ADB)
                        row1.forEach { mode ->
                            val available = PrivilegeManager.isModeAvailable(mode, ui.capabilities)
                            FilterChip(
                                selected = settings.preferredMode == mode,
                                onClick = { if (available) onSelectMode(mode) },
                                enabled = available,
                                label = {
                                    Text(
                                        text = when (mode) {
                                            OperationMode.AUTO -> stringResource(R.string.mode_auto)
                                            OperationMode.ROOT -> "Root"
                                            OperationMode.ADB -> "ADB"
                                            else -> mode.name
                                        },
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("mode_chip_${mode.name.lowercase()}")
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val row2 = listOf(OperationMode.SHIZUKU_ROOT, OperationMode.SHIZUKU_ADB)
                        row2.forEach { mode ->
                            val available = PrivilegeManager.isModeAvailable(mode, ui.capabilities)
                            FilterChip(
                                selected = settings.preferredMode == mode,
                                onClick = { if (available) onSelectMode(mode) },
                                enabled = available,
                                label = {
                                    Text(
                                        text = when (mode) {
                                            OperationMode.SHIZUKU_ROOT -> "Shizuku (Root)"
                                            OperationMode.SHIZUKU_ADB -> "Shizuku (ADB)"
                                            else -> mode.name
                                        },
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("mode_chip_${mode.name.lowercase()}")
                            )
                        }
                    }

                    Text(
                        text = when (ui.effectiveMode) {
                            EffectiveMode.ROOT -> stringResource(R.string.mode_desc_root)
                            EffectiveMode.SHIZUKU_ROOT -> stringResource(R.string.mode_desc_shizuku_root)
                            EffectiveMode.SHIZUKU_ADB -> stringResource(R.string.mode_desc_shizuku_adb)
                            EffectiveMode.ADB -> stringResource(R.string.mode_desc_adb)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (ui.capabilities.isShizukuRunning && !ui.capabilities.hasShizukuPermission) {
                        OutlinedButton(
                            onClick = onRequestShizuku,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("request_shizuku_button")
                        ) {
                            Text(if (isIndonesian) "Izinkan Akses Shizuku" else "Grant Shizuku Permission")
                        }
                    }
                }
            }
        }

        // Quick Shortcut to Official GSI Downloads
        item {
            GlassListCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onNavigateDownload)
                    .testTag("home_download_shortcut_card")
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, tint = GlacierTeal, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isIndonesian) "Unduh GSI Resmi Google" else "Download Official Google GSI",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (isIndonesian) "Mendukung jeda & lanjut serta verifikasi SHA-256" else "Pause/resume downloads with SHA-256 verification",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // Selected file quick jump banner
        if (ui.selectedFileName != null) {
            item {
                GlassListCard(
                    accentTint = GlacierCyan,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onNavigateInstall)
                        .testTag("home_selected_file_card")
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Layers, contentDescription = null, tint = GlacierCyan)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ui.selectedFileName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1
                            )
                            Text(
                                text = SizeCalculator.formatBytes(ui.selectedFileSizeBytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = if (isIndonesian) "Konfigurasi" else "Configure",
                            style = MaterialTheme.typography.labelLarge,
                            color = GlacierCyan
                        )
                    }
                }
            }
        }

        // Recent History
        item {
            SectionHeader(title = stringResource(R.string.label_recent_history))
        }
        if (history.isEmpty()) {
            item {
                GlassListCard(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.empty_history),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(history.take(5), key = { it.id }) { item ->
                val df = remember { SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()) }
                GlassListCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(
                            label = if (item.succeeded) "OK" else "FAIL",
                            color = if (item.succeeded) StatusPass else StatusFail
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.fileName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1
                            )
                            Text(
                                text = "${item.modeUsed} • ${item.userdataGb} GB userdata • ${df.format(Date(item.timestampMillis))}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showRebootDialog) {
        ConfirmationGlassDialog(
            title = stringResource(R.string.dialog_reboot_title),
            message = stringResource(R.string.dialog_reboot_msg),
            confirmText = stringResource(R.string.dialog_confirm),
            dismissText = stringResource(R.string.dialog_cancel),
            onConfirm = {
                showRebootDialog = false
                onRebootToDsu()
            },
            onDismiss = { showRebootDialog = false }
        )
    }

    if (showDiscardDialog) {
        ConfirmationGlassDialog(
            title = stringResource(R.string.dialog_discard_title),
            message = stringResource(R.string.dialog_discard_msg),
            confirmText = stringResource(R.string.dialog_confirm),
            dismissText = stringResource(R.string.dialog_cancel),
            isDestructive = true,
            onConfirm = {
                showDiscardDialog = false
                onDiscardDsu()
            },
            onDismiss = { showDiscardDialog = false }
        )
    }

    if (showStickyDialog) {
        ConfirmationGlassDialog(
            title = stringResource(R.string.dialog_sticky_title),
            message = stringResource(R.string.dialog_sticky_msg),
            confirmText = if (status.isSticky) (if (isIndonesian) "Matikan Sticky" else "Disable Sticky") else (if (isIndonesian) "Aktifkan Sticky" else "Enable Sticky"),
            dismissText = stringResource(R.string.dialog_cancel),
            isDestructive = !status.isSticky,
            onConfirm = {
                showStickyDialog = false
                onToggleSticky(!status.isSticky)
            },
            onDismiss = { showStickyDialog = false }
        )
    }
}
