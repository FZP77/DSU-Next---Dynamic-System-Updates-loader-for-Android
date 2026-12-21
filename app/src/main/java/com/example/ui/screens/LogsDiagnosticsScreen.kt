package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.AppSettings
import com.example.data.model.LogEntry
import com.example.ui.components.GlassListCard
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.StatusFail
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusWarn
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogsDiagnosticsScreen(
    logs: List<LogEntry>,
    settings: AppSettings,
    isIndonesian: Boolean,
    contentPadding: PaddingValues,
    onStartLogcat: () -> Unit,
    onClearLogs: () -> Unit,
    onExportZip: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var query by remember { mutableStateOf("") }
    var levelFilter by remember { mutableStateOf("ALL") }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    val filtered = remember(logs, query, levelFilter, settings.developerFullLogcat) {
        logs.filter { entry ->
            val matchesScope = settings.developerFullLogcat || entry.isDsuRelevant
            val matchesLevel = levelFilter == "ALL" || entry.level == levelFilter
            val matchesQuery = query.isBlank() ||
                entry.tag.contains(query, true) ||
                entry.message.contains(query, true)
            matchesScope && matchesLevel && matchesQuery
        }.reversed()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 96.dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.logs_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        item {
            GlassListCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onExportZip,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("logs_export_zip_button")
                        ) {
                            Icon(Icons.Filled.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.btn_export_zip))
                        }
                        OutlinedButton(
                            onClick = onStartLogcat,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("logs_start_logcat_button")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Logcat")
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = { Text(stringResource(R.string.hint_filter_logs)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                val text = filtered.joinToString("\n") {
                                    "${timeFmt.format(Date(it.timestampMillis))} [${it.level}/${it.tag}] ${it.message}"
                                }
                                clipboard.setText(AnnotatedString(text))
                            },
                            modifier = Modifier.testTag("logs_copy_button")
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.btn_copy_logs))
                        }
                        IconButton(
                            onClick = onClearLogs,
                            modifier = Modifier.testTag("logs_clear_button")
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = stringResource(R.string.btn_clear_logs))
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("ALL", "I", "W", "E").forEach { lvl ->
                            FilterChip(
                                selected = levelFilter == lvl,
                                onClick = { levelFilter = lvl },
                                label = { Text(lvl) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }

                    if (settings.developerOptionsUnlocked) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(R.string.opt_full_logcat), style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = settings.developerFullLogcat,
                                onCheckedChange = { c -> onUpdateSettings { it.copy(developerFullLogcat = c) } }
                            )
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                GlassListCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (isIndonesian) "Belum ada log yang cocok. Ekspor .zip akan tetap menyertakan info perangkat & laporan kompatibilitas." else "No matching log lines yet. Exporting .zip still includes device info & compatibility snapshot.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(filtered.take(200)) { entry ->
                val color = when (entry.level) {
                    "E" -> StatusFail
                    "W" -> StatusWarn
                    "I" -> StatusInfo
                    else -> MaterialTheme.colorScheme.onSurface
                }
                GlassListCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "${timeFmt.format(Date(entry.timestampMillis))}  ${entry.level}/${entry.tag}",
                            fontFamily = JetBrainsMono,
                            fontSize = 10.sp,
                            color = color
                        )
                        Text(
                            text = entry.message,
                            fontFamily = JetBrainsMono,
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}
