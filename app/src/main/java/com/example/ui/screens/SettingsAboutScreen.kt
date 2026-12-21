package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AppLanguage
import com.example.data.model.AppSettings
import com.example.data.model.GlassQuality
import com.example.data.model.ThemeMode
import com.example.data.model.UpdateCheckResult
import com.example.ui.components.GlassListCard
import com.example.ui.components.SectionHeader
import com.example.ui.theme.StatusFail
import com.example.ui.theme.StatusPass
import com.example.ui.theme.StatusWarn

@Composable
fun SettingsAboutScreen(
    settings: AppSettings,
    effectiveGlassQuality: GlassQuality,
    updateResult: UpdateCheckResult,
    isIndonesian: Boolean,
    contentPadding: PaddingValues,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onCheckUpdates: () -> Unit,
    onVersionTapped: () -> Unit,
    onOpenWizard: () -> Unit
) {
    var urlDraft by remember(settings.updateCheckUrl) { mutableStateOf(settings.updateCheckUrl) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 96.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        // Appearance & Liquid Glass
        item {
            SectionHeader(title = stringResource(R.string.section_appearance))
            GlassListCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.label_language), style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            AppLanguage.SYSTEM to (if (isIndonesian) "Sistem" else "System"),
                            AppLanguage.ID to "Indonesia",
                            AppLanguage.EN to "English"
                        ).forEach { (lang, label) ->
                            FilterChip(
                                selected = settings.language == lang,
                                onClick = { onUpdateSettings { it.copy(language = lang) } },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            )
                        }
                    }

                    Text(stringResource(R.string.label_theme), style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            ThemeMode.SYSTEM to (if (isIndonesian) "Sistem" else "System"),
                            ThemeMode.LIGHT to (if (isIndonesian) "Terang" else "Light"),
                            ThemeMode.DARK to (if (isIndonesian) "Gelap" else "Dark")
                        ).forEach { (mode, label) ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.label_glass_quality) + " (${effectiveGlassQuality.name})",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            GlassQuality.AUTO to (if (isIndonesian) "Oto" else "Auto"),
                            GlassQuality.FULL to (if (isIndonesian) "Penuh" else "Full"),
                            GlassQuality.MEDIUM to (if (isIndonesian) "Sedang" else "Med"),
                            GlassQuality.LIGHT to (if (isIndonesian) "Ringan" else "Light")
                        ).forEach { (q, label) ->
                            FilterChip(
                                selected = settings.glassQuality == q,
                                onClick = { onUpdateSettings { it.copy(glassQuality = q) } },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.opt_reduce_motion), style = MaterialTheme.typography.bodyLarge)
                        Switch(
                            checked = settings.reduceMotion,
                            onCheckedChange = { c -> onUpdateSettings { it.copy(reduceMotion = c) } },
                            modifier = Modifier.testTag("settings_reduce_motion_switch")
                        )
                    }
                }
            }
        }

        // Update Checker (configurable release URL)
        item {
            SectionHeader(title = stringResource(R.string.section_updates))
            GlassListCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = urlDraft,
                        onValueChange = { urlDraft = it },
                        label = { Text(stringResource(R.string.label_update_url)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            onUpdateSettings { it.copy(updateCheckUrl = urlDraft.trim()) }
                            onCheckUpdates()
                        },
                        enabled = !updateResult.checking,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings_check_update_button")
                    ) {
                        if (updateResult.checking) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.btn_check_update))
                    }
                    if (updateResult.latestVersion != null) {
                        Text(
                            text = if (updateResult.hasUpdate) "New version: ${updateResult.latestVersion}" else "Up to date (${updateResult.latestVersion})",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (updateResult.hasUpdate) StatusPass else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (updateResult.errorMessage != null) {
                        Text(updateResult.errorMessage, style = MaterialTheme.typography.bodySmall, color = StatusFail)
                    }
                }
            }
        }

        // Hidden Developer Options (unlocked by tapping version 7x)
        if (settings.developerOptionsUnlocked) {
            item {
                SectionHeader(title = stringResource(R.string.section_developer))
                GlassListCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(R.string.opt_full_logcat), modifier = Modifier.weight(1f))
                            Switch(
                                checked = settings.developerFullLogcat,
                                onCheckedChange = { c -> onUpdateSettings { it.copy(developerFullLogcat = c) } }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(R.string.opt_skip_storage_check), modifier = Modifier.weight(1f))
                            Switch(
                                checked = settings.developerSkipStorageCheck,
                                onCheckedChange = { c -> onUpdateSettings { it.copy(developerSkipStorageCheck = c) } }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(if (isIndonesian) "Tampilkan menu Eksperimental" else "Show Experimental menu", modifier = Modifier.weight(1f))
                            Switch(
                                checked = settings.experimental.menuVisible,
                                onCheckedChange = { c ->
                                    onUpdateSettings { it.copy(experimental = it.experimental.copy(menuVisible = c)) }
                                }
                            )
                        }
                    }
                }
            }
        }

        // Experimental Menu (honestly disabled — not faked!)
        if (settings.experimental.menuVisible) {
            item {
                SectionHeader(title = stringResource(R.string.section_experimental))
                GlassListCard(accentTint = StatusWarn, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Science, contentDescription = null, tint = StatusWarn)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.warn_experimental), style = MaterialTheme.typography.bodySmall, color = StatusWarn)
                        }
                        val items = if (isIndonesian) {
                            listOf(
                                "Update DSU tanpa hapus userdata" to "Nonaktif — berisiko merusak /data DSU akibat perbedaan struktur versi Android.",
                                "Backup/restore userdata DSU" to "Nonaktif — FBE (File-Based Encryption) membuat hasil restore rawan tidak terbaca.",
                                "Beberapa slot DSU" to "Nonaktif — dukungan multi-slot bervariasi di OEM & tidak dijamin gsid.",
                                "Folder bersama host ↔ DSU" to "Nonaktif — dibatasi isolasi SELinux & enkripsi antar OS.",
                                "Ekstrak payload.bin dari OTA" to "Nonaktif — butuh parser protobuf/brotli OTA penuh; belum diaktifkan demi stabilitas."
                            )
                        } else {
                            listOf(
                                "Update DSU keeping userdata" to "Disabled — risks corrupting DSU userdata across Android version changes.",
                                "Backup/restore DSU userdata" to "Disabled — File-Based Encryption (FBE) can make restored data unreadable.",
                                "Multiple DSU slots" to "Disabled — inconsistent OEM gsid multi-slot support.",
                                "Shared host ↔ DSU folder" to "Disabled — blocked by SELinux isolation and encryption boundaries.",
                                "Extract payload.bin from OTA" to "Disabled — requires full OTA protobuf/brotli engine; gated for safety."
                            )
                        }
                        items.forEach { (title, note) ->
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp).padding(top = 2.dp))
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(title, style = MaterialTheme.typography.labelLarge)
                                    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }

        // About & Attributions
        item {
            SectionHeader(title = stringResource(R.string.section_about))
            GlassListCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onVersionTapped)
                            .padding(vertical = 4.dp)
                            .testTag("about_version_row")
                    ) {
                        Text("DSU Next • v1.0.0", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (isIndonesian) "Package: com.dn.fzp77 • Ketuk 7x untuk Opsi Developer" else "Package: com.dn.fzp77 • Tap 7x for Developer Options",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenWizard,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.btn_open_wizard))
                    }
                    Text(
                        text = if (isIndonesian) {
                            "Atribusi open-source:\n• VegaBobo/DSU-Sideloader (Apache-2.0)\n• kerneldroid/Dsu-Extended (referensi fitur)\n• AOSP Dynamic System Updates & gsid\n• topjohnwu/libsu (Apache-2.0)\n• RikkaApps/Shizuku API (Apache-2.0)\n• Tukaani XZ for Java (0BSD)"
                        } else {
                            "Open-source attributions:\n• VegaBobo/DSU-Sideloader (Apache-2.0)\n• kerneldroid/Dsu-Extended (feature reference)\n• AOSP Dynamic System Updates & gsid\n• topjohnwu/libsu (Apache-2.0)\n• RikkaApps/Shizuku API (Apache-2.0)\n• Tukaani XZ for Java (0BSD)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
