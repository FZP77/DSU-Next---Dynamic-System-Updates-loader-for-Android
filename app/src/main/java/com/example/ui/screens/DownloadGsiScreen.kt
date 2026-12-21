package com.example.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.SizeCalculator
import com.example.data.model.DownloadStatus
import com.example.data.model.DownloadTaskState
import com.example.data.model.GsiSourceEntry
import com.example.ui.MainUiState
import com.example.ui.components.GlassListCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.StatusFail
import com.example.ui.theme.StatusPass
import com.example.ui.theme.StatusWarn

@Composable
fun DownloadGsiScreen(
    ui: MainUiState,
    downloadTasks: Map<String, DownloadTaskState>,
    isIndonesian: Boolean,
    contentPadding: PaddingValues,
    onRefreshFeed: () -> Unit,
    onStartOrResume: (GsiSourceEntry) -> Unit,
    onPause: (String) -> Unit,
    onUseDownloadedFile: (String) -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        if (ui.officialGsiFeed.isEmpty() && !ui.isLoadingFeed) {
            onRefreshFeed()
        }
    }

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.download_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                IconButton(
                    onClick = onRefreshFeed,
                    modifier = Modifier.testTag("download_refresh_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.btn_refresh_feed))
                }
            }
        }

        item {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(stringResource(R.string.tab_official)) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("download_tab_official")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(stringResource(R.string.tab_community)) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("download_tab_community")
                )
            }
        }

        if (selectedTab == 0) {
            if (ui.isLoadingFeed) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(if (isIndonesian) "Memuat katalog resmi Google…" else "Fetching official Google GSI feed…")
                    }
                }
            } else if (ui.feedError != null) {
                item {
                    GlassListCard(accentTint = StatusWarn, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = (if (isIndonesian) "Gagal memuat feed Google: " else "Failed to load Google feed: ") + ui.feedError,
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusWarn
                            )
                            OutlinedButton(onClick = onRefreshFeed) {
                                Text(stringResource(R.string.btn_refresh_feed))
                            }
                        }
                    }
                }
            } else if (ui.officialGsiFeed.isEmpty()) {
                item {
                    GlassListCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (isIndonesian) "Tidak ada entri GSI ditemukan. Tekan Segarkan untuk memuat ulang." else "No GSI entries loaded. Tap Refresh to retry.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(ui.officialGsiFeed, key = { it.id }) { entry ->
                    GsiEntryCard(
                        entry = entry,
                        task = downloadTasks[entry.id],
                        isIndonesian = isIndonesian,
                        onStartOrResume = { onStartOrResume(entry) },
                        onPause = { onPause(entry.id) },
                        onUseFile = onUseDownloadedFile,
                        onOpenExternal = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(entry.url)))
                            }
                        }
                    )
                }
            }
        } else {
            item {
                GlassListCard(accentTint = StatusWarn, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = StatusWarn)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.warn_unofficial),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            items(ui.communityGsiRefs, key = { it.id }) { entry ->
                GsiEntryCard(
                    entry = entry,
                    task = null,
                    isIndonesian = isIndonesian,
                    onStartOrResume = {},
                    onPause = {},
                    onUseFile = {},
                    onOpenExternal = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(entry.url)))
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun GsiEntryCard(
    entry: GsiSourceEntry,
    task: DownloadTaskState?,
    isIndonesian: Boolean,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onUseFile: (String) -> Unit,
    onOpenExternal: () -> Unit
) {
    val isDirectArchive = entry.url.endsWith(".zip", true) ||
        entry.url.endsWith(".gz", true) ||
        entry.url.endsWith(".xz", true) ||
        entry.url.endsWith(".img", true)

    GlassListCard(
        accentTint = if (entry.isOfficial) StatusPass else StatusWarn,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(
                    label = if (entry.isOfficial) stringResource(R.string.badge_official) else stringResource(R.string.badge_unofficial),
                    color = if (entry.isOfficial) StatusPass else StatusWarn
                )
                Text(
                    text = entry.cpuAbi,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(entry.name, style = MaterialTheme.typography.titleMedium)
            Text(entry.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            if (entry.sizeBytes != null) {
                Text(
                    text = SizeCalculator.formatBytes(entry.sizeBytes),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (task != null && task.status != DownloadStatus.IDLE) {
                val frac = if (task.totalBytes > 0L) (task.bytesDownloaded.toFloat() / task.totalBytes).coerceIn(0f, 1f) else 0f
                LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                Text(
                    text = "${SizeCalculator.formatBytes(task.bytesDownloaded)} / ${if (task.totalBytes > 0L) SizeCalculator.formatBytes(task.totalBytes) else "?"}" +
                        if (task.speedBytesPerSec > 0L) " • ${SizeCalculator.formatBytes(task.speedBytesPerSec)}/s" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (task.sha256Match == true) {
                    Text("SHA-256 verified", style = MaterialTheme.typography.labelSmall, color = StatusPass)
                } else if (task.sha256Match == false) {
                    Text("SHA-256 mismatch!", style = MaterialTheme.typography.labelSmall, color = StatusFail)
                }
                if (task.errorMessage != null) {
                    Text(task.errorMessage, style = MaterialTheme.typography.bodySmall, color = StatusFail)
                }
            }

            Spacer(Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (isDirectArchive) {
                    when (task?.status) {
                        DownloadStatus.DOWNLOADING -> {
                            OutlinedButton(
                                onClick = onPause,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.btn_pause))
                            }
                        }
                        DownloadStatus.PAUSED -> {
                            Button(
                                onClick = onStartOrResume,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.btn_resume))
                            }
                        }
                        DownloadStatus.COMPLETED -> {
                            Button(
                                onClick = { task.savedFilePath?.let(onUseFile) },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text(stringResource(R.string.btn_use_installer))
                            }
                        }
                        else -> {
                            Button(
                                onClick = onStartOrResume,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.btn_download))
                            }
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = onOpenExternal,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isIndonesian) "Buka Halaman Rilis" else "Open Releases")
                    }
                }
            }
        }
    }
}
