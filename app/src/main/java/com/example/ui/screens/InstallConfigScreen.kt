package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.SizeCalculator
import com.example.data.model.AppSettings
import com.example.data.model.EffectiveMode
import com.example.data.model.InstallProfile
import com.example.ui.MainUiState
import com.example.ui.components.CompatibilityBadgeIcon
import com.example.ui.components.CopyableCodeBlock
import com.example.ui.components.GlassListCard
import com.example.ui.components.LiquidGlassPanel
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.StatusFail
import com.example.ui.theme.StatusPass
import com.example.ui.theme.StatusWarn

@Composable
fun InstallConfigScreen(
    ui: MainUiState,
    settings: AppSettings,
    profiles: List<InstallProfile>,
    isIndonesian: Boolean,
    contentPadding: PaddingValues,
    previewAdbCommands: String,
    resolvedSystemSizeBytes: Long,
    onPickFile: () -> Unit,
    onPickWorkingFolder: () -> Unit,
    onSelectUserdataGb: (Long) -> Unit,
    onManualUserdataChange: (String) -> Unit,
    onSystemOverrideChange: (Boolean, String) -> Unit,
    onExpectedShaChange: (String) -> Unit,
    onVerifySha256: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onSaveProfile: (String) -> Unit,
    onApplyProfile: (InstallProfile) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onStartInstall: () -> Unit
) {
    var profileNameInput by remember { mutableStateOf("") }
    val insp = ui.inspectionResult
    val canStart = ui.selectedFileUri != null &&
        (insp?.isValidDsuCandidate == true) &&
        (!settings.developerSkipStorageCheck && ui.compatibilityReport?.hasBlockingFailure == true).not()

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
        item {
            Text(
                text = stringResource(R.string.install_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        // Source File & SAF Working Folder
        item {
            SectionHeader(title = stringResource(R.string.section_source_file))
            LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), elevatedBlur = true) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onPickFile,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("config_pick_file_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = ui.selectedFileName ?: stringResource(R.string.btn_pick_file),
                            maxLines = 1
                        )
                    }

                    OutlinedButton(
                        onClick = onPickWorkingFolder,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("config_pick_folder_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = if (settings.workingFolderUri != null) {
                                (if (isIndonesian) "Folder Kerja: Terpasang" else "Working Folder: Configured")
                            } else {
                                stringResource(R.string.btn_pick_folder)
                            },
                            maxLines = 1
                        )
                    }
                    if (settings.workingFolderUri == null) {
                        Text(
                            text = stringResource(R.string.label_folder_unset),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Image Inspector Card
        if (ui.isInspecting || insp != null) {
            item {
                SectionHeader(title = stringResource(R.string.section_inspector))
                GlassListCard(
                    accentTint = when {
                        insp == null -> GlacierCyan
                        insp.isValidDsuCandidate -> StatusPass
                        else -> StatusFail
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (ui.isInspecting) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(if (isIndonesian) "Memeriksa header binary image…" else "Inspecting image binary header…")
                            }
                        } else if (insp != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(insp.fileName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1)
                                StatusPill(
                                    label = if (insp.isValidDsuCandidate) insp.format.name else "REJECTED",
                                    color = if (insp.isValidDsuCandidate) StatusPass else StatusFail
                                )
                            }
                            Text(
                                text = "Size: ${SizeCalculator.formatBytes(insp.sizeBytes)} • Filesystem: ${insp.filesystem.name}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val reason = if (isIndonesian) insp.rejectionReasonId else insp.rejectionReasonEn
                            if (reason != null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Error, contentDescription = null, tint = StatusFail, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(reason, style = MaterialTheme.typography.bodySmall, color = StatusFail)
                                }
                            }
                            val warn = if (isIndonesian) insp.warningId else insp.warningEn
                            if (warn != null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Warning, contentDescription = null, tint = StatusWarn, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(warn, style = MaterialTheme.typography.bodySmall, color = StatusWarn)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Partition Sizing
        item {
            SectionHeader(title = stringResource(R.string.section_sizing))
            GlassListCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.label_userdata_size), style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(SizeCalculator.USERDATA_PRESETS_GB) { gb ->
                            FilterChip(
                                selected = ui.userdataGb == gb,
                                onClick = { onSelectUserdataGb(gb) },
                                label = { Text("$gb GB") },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("userdata_preset_${gb}gb")
                            )
                        }
                    }
                    OutlinedTextField(
                        value = ui.manualUserdataInput,
                        onValueChange = onManualUserdataChange,
                        label = { Text(if (isIndonesian) "Userdata manual (GB, 1–128)" else "Manual userdata (GB, 1–128)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("userdata_manual_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.label_system_size), style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = SizeCalculator.formatBytes(resolvedSystemSizeBytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = GlacierCyan
                            )
                        }
                        Switch(
                            checked = ui.systemSizeOverrideEnabled,
                            onCheckedChange = { onSystemOverrideChange(it, ui.manualSystemSizeMbInput) },
                            modifier = Modifier.testTag("system_size_override_switch")
                        )
                    }

                    if (ui.systemSizeOverrideEnabled) {
                        Text(
                            text = stringResource(R.string.warn_system_override),
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusWarn
                        )
                        OutlinedTextField(
                            value = ui.manualSystemSizeMbInput,
                            onValueChange = { onSystemOverrideChange(true, it) },
                            label = { Text(if (isIndonesian) "Ukuran system manual (MB)" else "Manual system size (MB)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("system_size_manual_input")
                        )
                    }
                }
            }
        }

        // SHA-256 Verification
        item {
            SectionHeader(title = stringResource(R.string.section_checksum))
            GlassListCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ui.expectedSha256,
                        onValueChange = onExpectedShaChange,
                        label = { Text(stringResource(R.string.hint_expected_sha256)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("sha256_expected_input")
                    )
                    Button(
                        onClick = onVerifySha256,
                        enabled = ui.selectedFileUri != null && !ui.isVerifyingSha256,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("verify_sha256_button")
                    ) {
                        Icon(Icons.Filled.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.btn_verify_sha256))
                    }
                    if (ui.isVerifyingSha256) {
                        LinearProgressIndicator(progress = { ui.sha256Progress }, modifier = Modifier.fillMaxWidth())
                    }
                    if (ui.computedSha256 != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            when (ui.sha256Match) {
                                true -> Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = StatusPass)
                                false -> Icon(Icons.Filled.Close, contentDescription = null, tint = StatusFail)
                                null -> Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = GlacierCyan)
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = when (ui.sha256Match) {
                                    true -> if (isIndonesian) "SHA-256 Cocok!" else "SHA-256 Verified Match!"
                                    false -> if (isIndonesian) "SHA-256 TIDAK COCOK!" else "SHA-256 MISMATCH!"
                                    null -> "SHA-256:"
                                },
                                color = when (ui.sha256Match) {
                                    true -> StatusPass
                                    false -> StatusFail
                                    null -> MaterialTheme.colorScheme.onSurface
                                },
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        Text(
                            text = ui.computedSha256,
                            fontFamily = JetBrainsMono,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Installer Options
        item {
            SectionHeader(title = stringResource(R.string.section_options))
            GlassListCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(stringResource(R.string.opt_builtin_root), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = if (ui.effectiveMode != EffectiveMode.ROOT) {
                                    if (isIndonesian) "Hanya aktif pada mode Root (Android 11+)" else "Active only in Root mode (Android 11+)"
                                } else stringResource(R.string.opt_builtin_root_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.useBuiltInRootInstaller,
                            enabled = ui.effectiveMode == EffectiveMode.ROOT,
                            onCheckedChange = { checked -> onUpdateSettings { it.copy(useBuiltInRootInstaller = checked) } },
                            modifier = Modifier.testTag("opt_builtin_root_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(stringResource(R.string.opt_unmount_sd), style = MaterialTheme.typography.bodyLarge)
                            Text(stringResource(R.string.opt_unmount_sd_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = settings.unmountSd,
                            onCheckedChange = { checked -> onUpdateSettings { it.copy(unmountSd = checked) } },
                            modifier = Modifier.testTag("opt_unmount_sd_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.opt_enable_flag), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Switch(
                            checked = settings.enforceDynamicSystemFlag,
                            onCheckedChange = { checked -> onUpdateSettings { it.copy(enforceDynamicSystemFlag = checked) } },
                            modifier = Modifier.testTag("opt_enforce_flag_switch")
                        )
                    }
                }
            }
        }

        // Pre-install Compatibility Report
        ui.compatibilityReport?.let { report ->
            item {
                SectionHeader(title = stringResource(R.string.section_compat))
                GlassListCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        report.items.forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top
                            ) {
                                CompatibilityBadgeIcon(item.status, modifier = Modifier.padding(top = 2.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isIndonesian) item.titleId else item.titleEn,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        text = if (isIndonesian) item.detailId else item.detailEn,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Profiles
        item {
            SectionHeader(title = stringResource(R.string.section_profiles))
            GlassListCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = profileNameInput,
                            onValueChange = { profileNameInput = it },
                            label = { Text(if (isIndonesian) "Nama profil" else "Profile name") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                onSaveProfile(profileNameInput)
                                profileNameInput = ""
                            },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("save_profile_button")
                        ) {
                            Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                    profiles.forEach { p ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            OutlinedButton(
                                onClick = { onApplyProfile(p) },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text("${p.name} • ${p.userdataGb}GB", maxLines = 1)
                            }
                            IconButton(onClick = { onDeleteProfile(p.id) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = StatusFail)
                            }
                        }
                    }
                }
            }
        }

        // ADB Command Preview (especially useful in ADB mode)
        if (ui.selectedFileUri != null) {
            item {
                CopyableCodeBlock(
                    title = if (isIndonesian) "Pratinjau Perintah ADB" else "ADB Commands Preview",
                    code = previewAdbCommands,
                    copyLabel = stringResource(R.string.dialog_copy)
                )
            }
        }

        // Start Installation Button
        item {
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onStartInstall,
                enabled = canStart,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("start_install_button"),
                shape = RoundedCornerShape(18.dp)
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (ui.effectiveMode == EffectiveMode.ADB) {
                        stringResource(R.string.btn_prepare_adb)
                    } else {
                        stringResource(R.string.btn_start_install)
                    },
                    style = MaterialTheme.typography.titleMedium
                )
            }
            if (!canStart) {
                val reason = when {
                    ui.selectedFileUri == null -> if (isIndonesian) "Pilih file GSI terlebih dahulu." else "Pick a GSI image file first."
                    insp?.isValidDsuCandidate == false -> if (isIndonesian) "File ditolak oleh inspektor keamanan." else "File rejected by safety inspector."
                    else -> if (isIndonesian) "Perbaiki error kompatibilitas yang memblokir di atas." else "Resolve blocking compatibility errors above."
                }
                Text(
                    text = reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusWarn,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
    }
}
