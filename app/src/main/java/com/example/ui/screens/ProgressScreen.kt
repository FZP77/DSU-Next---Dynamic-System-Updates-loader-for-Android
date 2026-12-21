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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.SizeCalculator
import com.example.data.model.EffectiveMode
import com.example.data.model.InstallPhase
import com.example.data.model.InstallProgressState
import com.example.data.model.LogEntry
import com.example.ui.components.ConfirmationGlassDialog
import com.example.ui.components.CopyableCodeBlock
import com.example.ui.components.ErrorDiagnosisCard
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
fun ProgressScreen(
    progress: InstallProgressState,
    logs: List<LogEntry>,
    effectiveMode: EffectiveMode,
    isIndonesian: Boolean,
    contentPadding: PaddingValues,
    onCancelInstall: () -> Unit,
    onRebootToDsu: () -> Unit
) {
    var showCancelDialog by remember { mutableStateOf(false) }
    var showRebootDialog by remember { mutableStateOf(false) }

    val pct = (progress.progressFraction * 100f).toInt().coerceIn(0, 100)
    val accent = when (progress.phase) {
        InstallPhase.COMPLETED, InstallPhase.ADB_READY -> StatusPass
        InstallPhase.FAILED -> StatusFail
        InstallPhase.CANCELLED -> StatusWarn
        else -> GlacierCyan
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
        item {
            Text(
                text = stringResource(R.string.progress_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        // Main Progress Glass Card
        item {
            LiquidGlassPanel(
                modifier = Modifier.fillMaxWidth(),
                elevatedBlur = true,
                accentTint = accent,
                shape = RoundedCornerShape(26.dp)
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(label = progress.phase.name.replace('_', ' '), color = accent)
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.headlineMedium,
                            color = accent
                        )
                    }

                    if (progress.phase == InstallPhase.IDLE) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Layers, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.progress_idle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Text(
                            text = progress.statusMessage,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        LinearProgressIndicator(
                            progress = { progress.progressFraction.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp),
                            color = accent
                        )
                        if (progress.totalBytes > 0L) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${SizeCalculator.formatBytes(progress.processedBytes)} / ${SizeCalculator.formatBytes(progress.totalBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (progress.speedBytesPerSec > 0L) {
                                    Text(
                                        text = "${SizeCalculator.formatBytes(progress.speedBytesPerSec)}/s",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = accent
                                    )
                                }
                            }
                        }
                    }

                    if (progress.isRunning) {
                        OutlinedButton(
                            onClick = { showCancelDialog = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusFail),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("progress_cancel_button")
                        ) {
                            Icon(Icons.Filled.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.btn_cancel_install))
                        }
                    } else if (progress.phase == InstallPhase.COMPLETED && effectiveMode != EffectiveMode.ADB) {
                        Button(
                            onClick = { showRebootDialog = true },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("progress_reboot_button")
                        ) {
                            Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.btn_reboot_dsu))
                        }
                    } else if (progress.phase == InstallPhase.COMPLETED) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = StatusPass)
                            Spacer(Modifier.width(8.dp))
                            Text(if (isIndonesian) "Selesai!" else "Completed!", color = StatusPass)
                        }
                    }
                }
            }
        }

        // Human-readable Error Diagnosis
        progress.diagnosis?.let { diag ->
            item {
                SectionHeader(title = stringResource(R.string.label_error_diagnosis))
                ErrorDiagnosisCard(diagnosis = diag, isIndonesian = isIndonesian)
            }
        }

        // Generated ADB Commands / Script
        if (progress.generatedAdbCommands.isNotBlank()) {
            item {
                CopyableCodeBlock(
                    title = if (isIndonesian) "Perintah ADB Siap Salin" else "Ready-to-Copy ADB Commands",
                    code = progress.generatedAdbCommands,
                    copyLabel = stringResource(R.string.dialog_copy)
                )
            }
        }
        if (progress.generatedScriptContent.isNotBlank()) {
            item {
                CopyableCodeBlock(
                    title = "dsu_install.sh",
                    code = progress.generatedScriptContent,
                    copyLabel = stringResource(R.string.dialog_copy)
                )
            }
        }

        // Live Tail Log
        item {
            SectionHeader(title = if (isIndonesian) "Log Instalasi Terbaru" else "Recent Session Logs")
        }
        items(logs.takeLast(20).reversed()) { entry ->
            GlassListCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "[${entry.level}/${entry.tag}] ${entry.message}",
                    fontFamily = JetBrainsMono,
                    fontSize = 11.sp,
                    color = when (entry.level) {
                        "E" -> StatusFail
                        "W" -> StatusWarn
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
    }

    if (showCancelDialog) {
        ConfirmationGlassDialog(
            title = stringResource(R.string.btn_cancel_install),
            message = if (isIndonesian) "Proses aktif akan dihentikan dan file sementara dibersihkan." else "The active job will stop and temporary files will be cleaned up.",
            confirmText = stringResource(R.string.dialog_confirm),
            dismissText = stringResource(R.string.dialog_cancel),
            isDestructive = true,
            onConfirm = {
                showCancelDialog = false
                onCancelInstall()
            },
            onDismiss = { showCancelDialog = false }
        )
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
}
