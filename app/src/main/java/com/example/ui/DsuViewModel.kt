package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ChecksumVerifier
import com.example.core.DeviceProbe
import com.example.core.DiagnosticsExporter
import com.example.core.DsuCommandBuilder
import com.example.core.ImageInspector
import com.example.core.SizeCalculator
import com.example.data.GsiDownloadRepository
import com.example.data.SettingsRepository
import com.example.data.UpdateChecker
import com.example.data.model.AppSettings
import com.example.data.model.CapabilitySnapshot
import com.example.data.model.CompatibilityReport
import com.example.data.model.DeviceInfo
import com.example.data.model.DownloadTaskState
import com.example.data.model.DsuStatus
import com.example.data.model.EffectiveMode
import com.example.data.model.GsiSourceEntry
import com.example.data.model.ImageFormat
import com.example.data.model.ImageInspectionResult
import com.example.data.model.InstallHistoryItem
import com.example.data.model.InstallPhase
import com.example.data.model.InstallProfile
import com.example.data.model.InstallProgressState
import com.example.data.model.LogEntry
import com.example.data.model.OperationMode
import com.example.data.model.UpdateCheckResult
import com.example.installer.DsuInstallService
import com.example.installer.InstallSessionHolder
import com.example.installer.LogcatMonitor
import com.example.installer.PrivilegeManager
import com.example.widget.DsuStatusWidget
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

data class MainUiState(
    val capabilities: CapabilitySnapshot = CapabilitySnapshot(),
    val effectiveMode: EffectiveMode = EffectiveMode.ADB,
    val deviceInfo: DeviceInfo? = null,
    val dsuStatus: DsuStatus = DsuStatus(),
    val selectedFileUri: Uri? = null,
    val selectedFileName: String? = null,
    val selectedFileSizeBytes: Long = 0L,
    val inspectionResult: ImageInspectionResult? = null,
    val isInspecting: Boolean = false,
    val compatibilityReport: CompatibilityReport? = null,
    val userdataGb: Long = 2L,
    val manualUserdataInput: String = "2",
    val systemSizeOverrideEnabled: Boolean = false,
    val manualSystemSizeMbInput: String = "",
    val expectedSha256: String = "",
    val computedSha256: String? = null,
    val sha256Match: Boolean? = null,
    val isVerifyingSha256: Boolean = false,
    val sha256Progress: Float = 0f,
    val officialGsiFeed: List<GsiSourceEntry> = emptyList(),
    val communityGsiRefs: List<GsiSourceEntry> = emptyList(),
    val isLoadingFeed: Boolean = false,
    val feedError: String? = null,
    val updateResult: UpdateCheckResult = UpdateCheckResult(),
    val devTapCounter: Int = 0,
    val snackMessage: String? = null,
    val showWizard: Boolean = false
)

class DsuViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext: Context = application.applicationContext
    private val settingsRepo = SettingsRepository(appContext)
    private val downloadRepo = GsiDownloadRepository(appContext)

    val settings: StateFlow<AppSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val profiles: StateFlow<List<InstallProfile>> = settingsRepo.profilesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val history: StateFlow<List<InstallHistoryItem>> = settingsRepo.historyFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val installProgress: StateFlow<InstallProgressState> = InstallSessionHolder.progress
    val logs: StateFlow<List<LogEntry>> = InstallSessionHolder.logs
    val downloadTasks: StateFlow<Map<String, DownloadTaskState>> = downloadRepo.tasks

    private val _ui = MutableStateFlow(MainUiState(communityGsiRefs = downloadRepo.getCommunityReferences()))
    val ui: StateFlow<MainUiState> = _ui.asStateFlow()

    private var logcatJob: Job? = null

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { _, _ ->
        refreshEnvironment()
    }

    init {
        runCatching { Shizuku.addRequestPermissionResultListener(shizukuPermissionListener) }
        refreshEnvironment()
        viewModelScope.launch {
            settings.collect { s ->
                val eff = PrivilegeManager.resolveEffectiveMode(s.preferredMode, _ui.value.capabilities)
                _ui.update { it.copy(effectiveMode = eff) }
                recomputeCompatibility()
            }
        }
        viewModelScope.launch {
            installProgress.collect { p ->
                if (p.phase == InstallPhase.COMPLETED || p.phase == InstallPhase.FAILED || p.phase == InstallPhase.ADB_READY) {
                    val fileName = _ui.value.selectedFileName ?: "system.img"
                    val sysSize = resolvedSystemSizeBytes()
                    settingsRepo.addHistory(
                        InstallHistoryItem(
                            id = UUID.randomUUID().toString(),
                            timestampMillis = System.currentTimeMillis(),
                            fileName = fileName,
                            modeUsed = p.modeUsed.name,
                            userdataGb = _ui.value.userdataGb,
                            systemSizeBytes = sysSize,
                            succeeded = p.phase != InstallPhase.FAILED,
                            summary = p.statusMessage.take(120)
                        )
                    )
                    if (p.phase == InstallPhase.COMPLETED) refreshDsuStatus()
                }
            }
        }
    }

    override fun onCleared() {
        runCatching { Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener) }
        logcatJob?.cancel()
        super.onCleared()
    }

    fun refreshEnvironment() {
        viewModelScope.launch {
            val device = withContext(Dispatchers.IO) { DeviceProbe.probe(appContext) }
            val caps = PrivilegeManager.detectCapabilities(appContext)
            val eff = PrivilegeManager.resolveEffectiveMode(settings.value.preferredMode, caps)
            _ui.update {
                it.copy(
                    capabilities = caps,
                    effectiveMode = eff,
                    deviceInfo = device
                )
            }
            InstallSessionHolder.addLog("I", "PrivilegeManager", "Detected mode=$eff (root=${caps.isRootAvailable}, shizuku=${caps.isShizukuRunning}/${caps.hasShizukuPermission}, uid=${caps.shizukuUid})")
            refreshDsuStatus()
            recomputeCompatibility()
        }
    }

    fun refreshDsuStatus() {
        viewModelScope.launch {
            val mode = _ui.value.effectiveMode
            val status = PrivilegeManager.queryDsuStatus(mode)
            _ui.update { it.copy(dsuStatus = status) }
            val widgetLabel = when {
                status.isInUse -> "Running DSU"
                status.isInstalled -> "DSU Ready to Boot"
                status.isCheckSupported -> "Host OS Active"
                else -> "ADB Mode"
            }
            InstallSessionHolder.updateWidgetSnapshot(widgetLabel, mode.name)
            DsuStatusWidget.requestRefresh(appContext)
        }
    }

    fun selectMode(mode: OperationMode) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(preferredMode = mode) }
            val eff = PrivilegeManager.resolveEffectiveMode(mode, _ui.value.capabilities)
            _ui.update { it.copy(effectiveMode = eff) }
            refreshDsuStatus()
        }
    }

    fun requestShizukuPermission() {
        val requested = PrivilegeManager.requestShizukuPermission()
        if (!requested) {
            postSnack("Shizuku service is not running. Start Shizuku first.")
        }
    }

    fun handlePickedFile(uri: Uri) {
        viewModelScope.launch {
            _ui.update {
                it.copy(
                    selectedFileUri = uri,
                    isInspecting = true,
                    computedSha256 = null,
                    sha256Match = null
                )
            }
            val (name, size) = withContext(Dispatchers.IO) { queryUriMeta(uri) }
            val inspection = withContext(Dispatchers.IO) {
                ImageInspector.inspectStream(name, size) {
                    appContext.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Cannot open input stream")
                }
            }
            _ui.update {
                it.copy(
                    selectedFileName = name,
                    selectedFileSizeBytes = size,
                    inspectionResult = inspection,
                    isInspecting = false
                )
            }
            InstallSessionHolder.addLog(
                if (inspection.isValidDsuCandidate) "I" else "E",
                "ImageInspector",
                "Inspected $name (${SizeCalculator.formatBytes(size)}): format=${inspection.format}, fs=${inspection.filesystem}, valid=${inspection.isValidDsuCandidate}"
            )
            recomputeCompatibility()
        }
    }

    fun handlePickedDownloadedFile(filePath: String) {
        val file = File(filePath)
        if (!file.exists()) {
            postSnack("Downloaded file not found.")
            return
        }
        handlePickedFile(Uri.fromFile(file))
    }

    fun setWorkingFolder(uri: Uri) {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            appContext.contentResolver.takePersistableUriPermission(uri, flags)
        }
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(workingFolderUri = uri.toString()) }
            postSnack("Working folder saved.")
        }
    }

    fun setUserdataGb(gb: Long) {
        val clamped = gb.coerceIn(SizeCalculator.MIN_USERDATA_GB, SizeCalculator.MAX_USERDATA_GB)
        _ui.update { it.copy(userdataGb = clamped, manualUserdataInput = clamped.toString()) }
        recomputeCompatibility()
    }

    fun setManualUserdataInput(input: String) {
        val parsed = input.toLongOrNull()
        _ui.update {
            it.copy(
                manualUserdataInput = input,
                userdataGb = parsed?.coerceIn(SizeCalculator.MIN_USERDATA_GB, SizeCalculator.MAX_USERDATA_GB) ?: it.userdataGb
            )
        }
        recomputeCompatibility()
    }

    fun setSystemSizeOverride(enabled: Boolean, mbText: String) {
        _ui.update { it.copy(systemSizeOverrideEnabled = enabled, manualSystemSizeMbInput = mbText) }
        recomputeCompatibility()
    }

    fun setExpectedSha256(hash: String) {
        _ui.update {
            it.copy(
                expectedSha256 = hash,
                sha256Match = if (it.computedSha256 != null && hash.isNotBlank()) {
                    ChecksumVerifier.matches(it.computedSha256, hash)
                } else null
            )
        }
    }

    fun verifySha256() {
        val uri = _ui.value.selectedFileUri ?: return
        val total = _ui.value.selectedFileSizeBytes
        viewModelScope.launch {
            _ui.update { it.copy(isVerifyingSha256 = true, sha256Progress = 0f) }
            try {
                val hash = withContext(Dispatchers.IO) {
                    val stream = appContext.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Cannot open file")
                    ChecksumVerifier.computeSha256(stream, total) { _, frac ->
                        _ui.update { it.copy(sha256Progress = frac) }
                    }
                }
                val expected = _ui.value.expectedSha256
                val match = if (expected.isNotBlank()) ChecksumVerifier.matches(hash, expected) else null
                _ui.update {
                    it.copy(
                        isVerifyingSha256 = false,
                        computedSha256 = hash,
                        sha256Match = match,
                        sha256Progress = 1f
                    )
                }
                InstallSessionHolder.addLog("I", "SHA256", "Computed=$hash match=$match")
            } catch (e: Exception) {
                _ui.update { it.copy(isVerifyingSha256 = false) }
                postSnack("SHA-256 failed: ${e.message}")
            }
        }
    }

    fun resolvedSystemSizeBytes(): Long {
        val st = _ui.value
        if (st.systemSizeOverrideEnabled) {
            val mb = st.manualSystemSizeMbInput.toLongOrNull()
            if (mb != null && mb > 0L) return SizeCalculator.alignUp(SizeCalculator.mbToBytes(mb))
        }
        val insp = st.inspectionResult
        val isCompressed = insp?.format == ImageFormat.GZIP || insp?.format == ImageFormat.XZ || insp?.format == ImageFormat.ZIP_DSU
        return SizeCalculator.estimateSystemSize(st.selectedFileSizeBytes, insp?.estimatedUnpackedSizeBytes, isCompressed)
    }

    fun buildPreviewAdbCommands(): String {
        val st = _ui.value
        val s = settings.value
        val cfg = DsuCommandBuilder.InstallCommandConfig(
            fileUriOrPath = "/storage/emulated/0/Download/dsu_next/system_raw.gz",
            systemSizeBytes = resolvedSystemSizeBytes(),
            userdataSizeBytes = SizeCalculator.gbToBytes(st.userdataGb),
            enforceFlag = s.enforceDynamicSystemFlag,
            unmountSdIds = if (s.unmountSd) st.deviceInfo?.removableSdIds.orEmpty() else emptyList()
        )
        return DsuCommandBuilder.buildAdbOneLinerBlock(cfg)
    }

    fun startInstallation() {
        val st = _ui.value
        val uri = st.selectedFileUri ?: return postSnack("Select a GSI image first.")
        val insp = st.inspectionResult ?: return
        if (!insp.isValidDsuCandidate) {
            postSnack("Selected image failed safety inspection.")
            return
        }
        val s = settings.value
        val sysOverride = if (st.systemSizeOverrideEnabled) {
            st.manualSystemSizeMbInput.toLongOrNull()?.let { SizeCalculator.alignUp(SizeCalculator.mbToBytes(it)) } ?: -1L
        } else -1L

        val intent = Intent(appContext, DsuInstallService::class.java).apply {
            action = DsuInstallService.ACTION_START
            putExtra(DsuInstallService.EXTRA_SOURCE_URI, uri.toString())
            putExtra(DsuInstallService.EXTRA_FILE_NAME, st.selectedFileName ?: "system.img")
            putExtra(DsuInstallService.EXTRA_SOURCE_SIZE, st.selectedFileSizeBytes)
            putExtra(DsuInstallService.EXTRA_FORMAT_NAME, insp.format.name)
            putExtra(DsuInstallService.EXTRA_ZIP_ENTRY, insp.zipInnerEntryName)
            putExtra(DsuInstallService.EXTRA_WORKING_FOLDER_URI, s.workingFolderUri)
            putExtra(DsuInstallService.EXTRA_SYSTEM_SIZE_OVERRIDE, sysOverride)
            putExtra(DsuInstallService.EXTRA_USERDATA_BYTES, SizeCalculator.gbToBytes(st.userdataGb))
            putExtra(DsuInstallService.EXTRA_MODE, st.effectiveMode.name)
            putExtra(DsuInstallService.EXTRA_USE_BUILTIN_ROOT, s.useBuiltInRootInstaller)
            putExtra(DsuInstallService.EXTRA_UNMOUNT_SD, s.unmountSd)
            putExtra(DsuInstallService.EXTRA_ENFORCE_FLAG, s.enforceDynamicSystemFlag)
            putStringArrayListExtra(
                DsuInstallService.EXTRA_SD_IDS,
                ArrayList(st.deviceInfo?.removableSdIds.orEmpty())
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appContext.startForegroundService(intent)
        } else {
            appContext.startService(intent)
        }
    }

    fun cancelInstallation() {
        val intent = Intent(appContext, DsuInstallService::class.java).apply {
            action = DsuInstallService.ACTION_CANCEL
        }
        appContext.startService(intent)
    }

    fun rebootToDsu() {
        viewModelScope.launch {
            val res = PrivilegeManager.runCommand(_ui.value.effectiveMode, DsuCommandBuilder.buildRebootCommand())
            if (!res.isSuccess) {
                postSnack("Reboot command failed: ${res.stderr.ifBlank { "Requires Root/Shizuku" }}")
            }
        }
    }

    fun discardDsu() {
        viewModelScope.launch {
            val res = PrivilegeManager.runCommand(_ui.value.effectiveMode, DsuCommandBuilder.buildGsiWipeCommand())
            InstallSessionHolder.addLog(if (res.isSuccess) "I" else "E", "gsi_tool", "wipe: ${res.combined}")
            postSnack(if (res.isSuccess) "DSU discarded." else "Discard failed: ${res.combined}")
            refreshDsuStatus()
        }
    }

    fun toggleStickyMode(enable: Boolean) {
        viewModelScope.launch {
            val cmd = if (enable) DsuCommandBuilder.buildGsiEnableStickyCommand(singleBoot = false)
            else DsuCommandBuilder.buildGsiDisableStickyCommand()
            val res = PrivilegeManager.runCommand(_ui.value.effectiveMode, cmd)
            InstallSessionHolder.addLog(if (res.isSuccess) "I" else "E", "gsi_tool", "$cmd -> ${res.combined}")
            postSnack(if (res.isSuccess) "Sticky mode updated." else "Sticky mode failed: ${res.combined}")
            refreshDsuStatus()
        }
    }

    fun saveCurrentProfile(name: String) {
        val clean = name.trim().ifBlank { "Profile ${_ui.value.userdataGb}GB" }
        val s = settings.value
        val profile = InstallProfile(
            id = UUID.randomUUID().toString(),
            name = clean,
            userdataGb = _ui.value.userdataGb,
            useBuiltInRootInstaller = s.useBuiltInRootInstaller,
            unmountSd = s.unmountSd,
            enforceDynamicSystemFlag = s.enforceDynamicSystemFlag,
            manualSystemSizeBytes = if (_ui.value.systemSizeOverrideEnabled) resolvedSystemSizeBytes() else null
        )
        viewModelScope.launch {
            settingsRepo.saveProfile(profile)
            postSnack("Saved profile '$clean'.")
        }
    }

    fun applyProfile(profile: InstallProfile) {
        viewModelScope.launch {
            settingsRepo.updateSettings {
                it.copy(
                    useBuiltInRootInstaller = profile.useBuiltInRootInstaller,
                    unmountSd = profile.unmountSd,
                    enforceDynamicSystemFlag = profile.enforceDynamicSystemFlag
                )
            }
            _ui.update {
                it.copy(
                    userdataGb = profile.userdataGb,
                    manualUserdataInput = profile.userdataGb.toString(),
                    systemSizeOverrideEnabled = profile.manualSystemSizeBytes != null,
                    manualSystemSizeMbInput = profile.manualSystemSizeBytes?.let { b -> (b / SizeCalculator.BYTES_PER_MIB).toString() }.orEmpty()
                )
            }
            recomputeCompatibility()
            postSnack("Applied profile '${profile.name}'.")
        }
    }

    fun deleteProfile(id: String) {
        viewModelScope.launch { settingsRepo.deleteProfile(id) }
    }

    fun refreshOfficialGsiFeed() {
        viewModelScope.launch {
            _ui.update { it.copy(isLoadingFeed = true, feedError = null) }
            val result = downloadRepo.fetchOfficialGoogleFeed()
            result.onSuccess { entries ->
                _ui.update { it.copy(officialGsiFeed = entries, isLoadingFeed = false) }
            }.onFailure { err ->
                _ui.update { it.copy(isLoadingFeed = false, feedError = err.message ?: "Failed to load feed") }
            }
        }
    }

    fun startOrResumeDownload(entry: GsiSourceEntry) {
        val job = viewModelScope.launch {
            downloadRepo.downloadWithResume(entry)
        }
        downloadRepo.registerJob(entry.id, job)
    }

    fun pauseDownload(entryId: String) {
        downloadRepo.pauseDownload(entryId)
    }

    fun startLogcatMonitor() {
        logcatJob?.cancel()
        val full = settings.value.developerFullLogcat
        logcatJob = viewModelScope.launch {
            LogcatMonitor.streamLogcat(full) { level, tag, msg, isDsu ->
                InstallSessionHolder.addLog(level, tag, msg, isDsu)
            }
        }
    }

    fun clearLogs() = InstallSessionHolder.clearLogs()

    fun exportDiagnosticsZip(targetUri: Uri) {
        viewModelScope.launch {
            try {
                val device = _ui.value.deviceInfo ?: DeviceProbe.probe(appContext)
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(targetUri, "wt")?.use { out ->
                        DiagnosticsExporter.writeZip(
                            outputStream = out,
                            deviceInfo = device,
                            effectiveMode = _ui.value.effectiveMode,
                            settings = settings.value,
                            report = _ui.value.compatibilityReport,
                            logs = logs.value
                        )
                    }
                }
                postSnack("Diagnostics .zip exported successfully.")
            } catch (e: Exception) {
                postSnack("Export failed: ${e.message}")
            }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settingsRepo.updateSettings(transform) }
    }

    fun onVersionTapped() {
        val next = _ui.value.devTapCounter + 1
        if (next >= 7 && !settings.value.developerOptionsUnlocked) {
            updateSettings { it.copy(developerOptionsUnlocked = true) }
            _ui.update { it.copy(devTapCounter = 0) }
            postSnack("Developer Options unlocked!")
        } else {
            _ui.update { it.copy(devTapCounter = next) }
        }
    }

    fun checkForUpdates() {
        val url = settings.value.updateCheckUrl
        viewModelScope.launch {
            _ui.update { it.copy(updateResult = it.updateResult.copy(checking = true, errorMessage = null)) }
            val result = UpdateChecker.check(url, "1.0.0")
            _ui.update { it.copy(updateResult = result) }
        }
    }

    fun setWizardVisible(visible: Boolean) {
        _ui.update { it.copy(showWizard = visible) }
        if (!visible) {
            updateSettings { it.copy(wizardCompleted = true) }
        }
    }

    fun postSnack(msg: String) {
        _ui.update { it.copy(snackMessage = msg) }
    }

    fun clearSnack() {
        _ui.update { it.copy(snackMessage = null) }
    }

    private fun recomputeCompatibility() {
        val dev = _ui.value.deviceInfo ?: return
        val report = DeviceProbe.evaluateCompatibility(
            device = dev,
            image = _ui.value.inspectionResult,
            systemSizeBytes = if (_ui.value.selectedFileUri != null) resolvedSystemSizeBytes() else 0L,
            userdataSizeBytes = SizeCalculator.gbToBytes(_ui.value.userdataGb),
            skipStorageCheck = settings.value.developerSkipStorageCheck
        )
        _ui.update { it.copy(compatibilityReport = report) }
    }

    private fun queryUriMeta(uri: Uri): Pair<String, Long> {
        if (uri.scheme == "file") {
            val f = File(uri.path ?: return "system.img" to 0L)
            return f.name to f.length()
        }
        var name = "system.img"
        var size = 0L
        runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni)
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                }
            }
        }
        return name to size
    }
}
