package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AppLanguage
import com.example.ui.DsuViewModel
import com.example.ui.components.ConfirmationGlassDialog
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.LiquidGlassConfig
import com.example.ui.components.LiquidGlassPanel
import com.example.ui.components.LocalLiquidGlass
import com.example.ui.components.resolveEffectiveGlassQuality
import com.example.ui.screens.BeginnerWizardSheet
import com.example.ui.screens.DownloadGsiScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.InstallConfigScreen
import com.example.ui.screens.LogsDiagnosticsScreen
import com.example.ui.screens.ProgressScreen
import com.example.ui.screens.SettingsAboutScreen
import com.example.ui.theme.DsuNextTheme
import com.example.widget.DsuStatusWidget
import java.util.Locale

private enum class DsuTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME(R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home),
    INSTALL(R.string.nav_install, Icons.Filled.InstallMobile, Icons.Outlined.InstallMobile),
    PROGRESS(R.string.nav_progress, Icons.Filled.Speed, Icons.Outlined.Speed),
    DOWNLOAD(R.string.nav_download, Icons.Filled.CloudDownload, Icons.Outlined.CloudDownload),
    LOGS(R.string.nav_logs, Icons.Filled.BugReport, Icons.Outlined.BugReport),
    SETTINGS(R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings)
}

class MainActivity : ComponentActivity() {

    private val viewModel: DsuViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val openRebootConfirm = intent?.getBooleanExtra(DsuStatusWidget.EXTRA_OPEN_REBOOT_CONFIRM, false) == true

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val ui by viewModel.ui.collectAsStateWithLifecycle()
            val profiles by viewModel.profiles.collectAsStateWithLifecycle()
            val history by viewModel.history.collectAsStateWithLifecycle()
            val progress by viewModel.installProgress.collectAsStateWithLifecycle()
            val logs by viewModel.logs.collectAsStateWithLifecycle()
            val downloads by viewModel.downloadTasks.collectAsStateWithLifecycle()

            val isIndonesian = when (settings.language) {
                AppLanguage.ID -> true
                AppLanguage.EN -> false
                AppLanguage.SYSTEM -> {
                    val lang = Locale.getDefault().language.lowercase()
                    lang == "id" || lang == "in"
                }
            }

            val effectiveGlass = resolveEffectiveGlassQuality(
                preference = settings.glassQuality,
                sdkInt = Build.VERSION.SDK_INT,
                isLowRamDevice = ui.deviceInfo?.isLowRamDevice ?: false,
                isPowerSaveMode = ui.deviceInfo?.isPowerSaveMode ?: false
            )
            val animationsPaused = progress.isRunning ||
                settings.reduceMotion ||
                (ui.deviceInfo?.isPowerSaveMode == true) ||
                (ui.deviceInfo?.isMotionReduced == true)

            var currentTab by remember { mutableStateOf(DsuTab.HOME) }
            var showWidgetRebootConfirm by remember { mutableStateOf(openRebootConfirm) }
            val snackbarHostState = remember { SnackbarHostState() }

            // Request POST_NOTIFICATIONS on Android 13+ gracefully
            val notifPermLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { }
            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }

            val filePickerLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    viewModel.handlePickedFile(uri)
                    currentTab = DsuTab.INSTALL
                }
            }

            val folderPickerLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocumentTree()
            ) { uri ->
                if (uri != null) {
                    viewModel.setWorkingFolder(uri)
                }
            }

            val exportZipLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/zip")
            ) { uri ->
                if (uri != null) {
                    viewModel.exportDiagnosticsZip(uri)
                }
            }

            LaunchedEffect(ui.snackMessage) {
                val msg = ui.snackMessage ?: return@LaunchedEffect
                snackbarHostState.showSnackbar(msg)
                viewModel.clearSnack()
            }

            DsuNextTheme(themeMode = settings.themeMode) {
                CompositionLocalProvider(
                    LocalLiquidGlass provides LiquidGlassConfig(
                        effectiveQuality = effectiveGlass,
                        animationsPaused = animationsPaused
                    )
                ) {
                    LiquidGlassBackdrop {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val isExpanded = maxWidth >= 600.dp

                            Scaffold(
                                containerColor = Color.Transparent,
                                contentWindowInsets = WindowInsets.safeDrawing,
                                snackbarHost = { SnackbarHost(snackbarHostState) },
                                bottomBar = {
                                    if (!isExpanded) {
                                        FloatingGlassBottomNav(
                                            currentTab = currentTab,
                                            onSelectTab = { currentTab = it }
                                        )
                                    }
                                }
                            ) { innerPadding ->
                                Row(modifier = Modifier.fillMaxSize()) {
                                    if (isExpanded) {
                                        NavigationRail(
                                            containerColor = Color.Transparent,
                                            modifier = Modifier.padding(top = 12.dp)
                                        ) {
                                            DsuTab.entries.forEach { tab ->
                                                val selected = currentTab == tab
                                                NavigationRailItem(
                                                    selected = selected,
                                                    onClick = { currentTab = tab },
                                                    icon = {
                                                        Icon(
                                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                            contentDescription = stringResource(tab.labelRes)
                                                        )
                                                    },
                                                    label = { Text(stringResource(tab.labelRes)) }
                                                )
                                            }
                                        }
                                    }

                                    Crossfade(
                                        targetState = currentTab,
                                        label = "dsu_screen_transition",
                                        modifier = Modifier.weight(1f)
                                    ) { tab ->
                                        val contentPad = PaddingValues(
                                            top = innerPadding.calculateTopPadding(),
                                            bottom = if (isExpanded) innerPadding.calculateBottomPadding() else 0.dp
                                        )
                                        when (tab) {
                                            DsuTab.HOME -> HomeScreen(
                                                ui = ui,
                                                settings = settings,
                                                history = history,
                                                isIndonesian = isIndonesian,
                                                contentPadding = contentPad,
                                                onPickGsi = { filePickerLauncher.launch(arrayOf("*/*")) },
                                                onRefresh = { viewModel.refreshEnvironment() },
                                                onSelectMode = { viewModel.selectMode(it) },
                                                onRequestShizuku = { viewModel.requestShizukuPermission() },
                                                onRebootToDsu = { viewModel.rebootToDsu() },
                                                onDiscardDsu = { viewModel.discardDsu() },
                                                onToggleSticky = { viewModel.toggleStickyMode(it) },
                                                onOpenWizard = { viewModel.setWizardVisible(true) },
                                                onNavigateInstall = { currentTab = DsuTab.INSTALL },
                                                onNavigateDownload = { currentTab = DsuTab.DOWNLOAD }
                                            )

                                            DsuTab.INSTALL -> InstallConfigScreen(
                                                ui = ui,
                                                settings = settings,
                                                profiles = profiles,
                                                isIndonesian = isIndonesian,
                                                contentPadding = contentPad,
                                                previewAdbCommands = viewModel.buildPreviewAdbCommands(),
                                                resolvedSystemSizeBytes = viewModel.resolvedSystemSizeBytes(),
                                                onPickFile = { filePickerLauncher.launch(arrayOf("*/*")) },
                                                onPickWorkingFolder = { folderPickerLauncher.launch(null) },
                                                onSelectUserdataGb = { viewModel.setUserdataGb(it) },
                                                onManualUserdataChange = { viewModel.setManualUserdataInput(it) },
                                                onSystemOverrideChange = { en, txt -> viewModel.setSystemSizeOverride(en, txt) },
                                                onExpectedShaChange = { viewModel.setExpectedSha256(it) },
                                                onVerifySha256 = { viewModel.verifySha256() },
                                                onUpdateSettings = { viewModel.updateSettings(it) },
                                                onSaveProfile = { viewModel.saveCurrentProfile(it) },
                                                onApplyProfile = { viewModel.applyProfile(it) },
                                                onDeleteProfile = { viewModel.deleteProfile(it) },
                                                onStartInstall = {
                                                    viewModel.startInstallation()
                                                    currentTab = DsuTab.PROGRESS
                                                }
                                            )

                                            DsuTab.PROGRESS -> ProgressScreen(
                                                progress = progress,
                                                logs = logs,
                                                effectiveMode = ui.effectiveMode,
                                                isIndonesian = isIndonesian,
                                                contentPadding = contentPad,
                                                onCancelInstall = { viewModel.cancelInstallation() },
                                                onRebootToDsu = { viewModel.rebootToDsu() }
                                            )

                                            DsuTab.DOWNLOAD -> DownloadGsiScreen(
                                                ui = ui,
                                                downloadTasks = downloads,
                                                isIndonesian = isIndonesian,
                                                contentPadding = contentPad,
                                                onRefreshFeed = { viewModel.refreshOfficialGsiFeed() },
                                                onStartOrResume = { viewModel.startOrResumeDownload(it) },
                                                onPause = { viewModel.pauseDownload(it) },
                                                onUseDownloadedFile = { path ->
                                                    viewModel.handlePickedDownloadedFile(path)
                                                    currentTab = DsuTab.INSTALL
                                                }
                                            )

                                            DsuTab.LOGS -> LogsDiagnosticsScreen(
                                                logs = logs,
                                                settings = settings,
                                                isIndonesian = isIndonesian,
                                                contentPadding = contentPad,
                                                onStartLogcat = { viewModel.startLogcatMonitor() },
                                                onClearLogs = { viewModel.clearLogs() },
                                                onExportZip = { exportZipLauncher.launch("dsu_next_diagnostics.zip") },
                                                onUpdateSettings = { viewModel.updateSettings(it) }
                                            )

                                            DsuTab.SETTINGS -> SettingsAboutScreen(
                                                settings = settings,
                                                effectiveGlassQuality = effectiveGlass,
                                                updateResult = ui.updateResult,
                                                isIndonesian = isIndonesian,
                                                contentPadding = contentPad,
                                                onUpdateSettings = { viewModel.updateSettings(it) },
                                                onCheckUpdates = { viewModel.checkForUpdates() },
                                                onVersionTapped = { viewModel.onVersionTapped() },
                                                onOpenWizard = { viewModel.setWizardVisible(true) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (ui.showWizard) {
                            BeginnerWizardSheet(
                                isIndonesian = isIndonesian,
                                onDismiss = { viewModel.setWizardVisible(false) },
                                onPickGsi = { filePickerLauncher.launch(arrayOf("*/*")) }
                            )
                        }

                        if (showWidgetRebootConfirm) {
                            ConfirmationGlassDialog(
                                title = stringResource(R.string.dialog_reboot_title),
                                message = stringResource(R.string.dialog_reboot_msg),
                                confirmText = stringResource(R.string.dialog_confirm),
                                dismissText = stringResource(R.string.dialog_cancel),
                                onConfirm = {
                                    showWidgetRebootConfirm = false
                                    viewModel.rebootToDsu()
                                },
                                onDismiss = { showWidgetRebootConfirm = false }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingGlassBottomNav(
    currentTab: DsuTab,
    onSelectTab: (DsuTab) -> Unit
) {
    LiquidGlassPanel(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        shape = RoundedCornerShape(26.dp),
        elevatedBlur = true
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DsuTab.entries.forEach { tab ->
                val selected = currentTab == tab
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelectTab(tab) },
                    icon = {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = stringResource(tab.labelRes),
                            modifier = Modifier.size(21.dp)
                        )
                    },
                    label = {
                        Text(
                            text = stringResource(tab.labelRes),
                            maxLines = 1,
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                )
            }
        }
    }
}
