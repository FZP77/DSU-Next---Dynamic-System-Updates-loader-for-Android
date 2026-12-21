package com.example.data.model

import com.squareup.moshi.JsonClass

enum class OperationMode {
    AUTO,
    ROOT,
    SHIZUKU_ROOT,
    SHIZUKU_ADB,
    ADB
}

enum class EffectiveMode {
    ROOT,
    SHIZUKU_ROOT,
    SHIZUKU_ADB,
    ADB
}

enum class GlassQuality {
    AUTO,
    FULL,
    MEDIUM,
    LIGHT
}

enum class AppLanguage {
    SYSTEM,
    ID,
    EN
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

enum class ImageFormat {
    RAW_IMG,
    GZIP,
    XZ,
    ZIP_DSU,
    SPARSE_IMG,
    BOOT_IMG,
    SUPER_IMG,
    GPT_DISK,
    UNKNOWN
}

enum class FilesystemType {
    EXT4,
    EROFS,
    UNKNOWN
}

enum class CompatibilityStatus {
    PASS,
    WARN,
    FAIL,
    UNKNOWN
}

data class CapabilitySnapshot(
    val isRootAvailable: Boolean = false,
    val isShizukuInstalled: Boolean = false,
    val isShizukuRunning: Boolean = false,
    val hasShizukuPermission: Boolean = false,
    val shizukuUid: Int = -1,
    val hasReadLogsPermission: Boolean = false,
    val isAdbFallbackOnly: Boolean = true,
    val detectedBestMode: EffectiveMode = EffectiveMode.ADB
)

data class CheckItem(
    val id: String,
    val titleEn: String,
    val titleId: String,
    val detailEn: String,
    val detailId: String,
    val status: CompatibilityStatus
)

data class DeviceInfo(
    val manufacturer: String,
    val model: String,
    val device: String,
    val androidRelease: String,
    val sdkInt: Int,
    val primaryAbi: String,
    val supportedAbis: List<String>,
    val dynamicPartitions: Boolean?,
    val trebleEnabled: Boolean?,
    val vndkVersion: String,
    val flashLocked: String,
    val verifiedBootState: String,
    val securityPatch: String,
    val kernelVersion: String,
    val dataFreeBytes: Long,
    val dataTotalBytes: Long,
    val dataFilesystem: String,
    val hasRemovableSd: Boolean,
    val removableSdIds: List<String>,
    val isLowRamDevice: Boolean,
    val isPowerSaveMode: Boolean,
    val isMotionReduced: Boolean
)

data class ImageInspectionResult(
    val fileName: String,
    val sizeBytes: Long,
    val format: ImageFormat,
    val filesystem: FilesystemType = FilesystemType.UNKNOWN,
    val estimatedUnpackedSizeBytes: Long? = null,
    val zipInnerEntryName: String? = null,
    val isValidDsuCandidate: Boolean,
    val rejectionReasonEn: String? = null,
    val rejectionReasonId: String? = null,
    val warningEn: String? = null,
    val warningId: String? = null,
    val detectedSecurityPatch: String? = null
)

data class CompatibilityReport(
    val items: List<CheckItem>,
    val overallStatus: CompatibilityStatus,
    val hasBlockingFailure: Boolean,
    val bootloaderLockedWarning: Boolean
)

data class DsuStatus(
    val isInUse: Boolean = false,
    val isInstalled: Boolean = false,
    val isEnabled: Boolean = false,
    val isSticky: Boolean = false,
    val rawOutput: String = "",
    val checkedAtMillis: Long = 0L,
    val isCheckSupported: Boolean = false,
    val unsupportedReasonEn: String? = null,
    val unsupportedReasonId: String? = null
)

@JsonClass(generateAdapter = true)
data class InstallProfile(
    val id: String,
    val name: String,
    val userdataGb: Long,
    val useBuiltInRootInstaller: Boolean,
    val unmountSd: Boolean,
    val enforceDynamicSystemFlag: Boolean,
    val manualSystemSizeBytes: Long? = null
)

@JsonClass(generateAdapter = true)
data class InstallHistoryItem(
    val id: String,
    val timestampMillis: Long,
    val fileName: String,
    val modeUsed: String,
    val userdataGb: Long,
    val systemSizeBytes: Long,
    val succeeded: Boolean,
    val summary: String
)

data class GsiSourceEntry(
    val id: String,
    val name: String,
    val description: String,
    val version: String,
    val cpuAbi: String,
    val url: String,
    val sha256: String? = null,
    val sizeBytes: Long? = null,
    val isOfficial: Boolean,
    val publisher: String,
    val osVersionCode: String = ""
)

enum class DownloadStatus {
    IDLE,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED
}

data class DownloadTaskState(
    val entryId: String,
    val fileName: String,
    val status: DownloadStatus = DownloadStatus.IDLE,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val savedFilePath: String? = null,
    val sha256Actual: String? = null,
    val sha256Match: Boolean? = null,
    val errorMessage: String? = null
)

enum class InstallPhase {
    IDLE,
    VALIDATING,
    EXTRACTING,
    COMPRESSING,
    CREATING_PARTITION,
    STREAMING_SYSTEM,
    CREATING_USERDATA,
    FINALIZING,
    LAUNCHING_SYSTEM_DSU,
    ADB_READY,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class ErrorDiagnosis(
    val code: String,
    val titleEn: String,
    val titleId: String,
    val explanationEn: String,
    val explanationId: String,
    val solutionsEn: List<String>,
    val solutionsId: List<String>,
    val rawSnippet: String
)

data class InstallProgressState(
    val phase: InstallPhase = InstallPhase.IDLE,
    val progressFraction: Float = 0f,
    val processedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val startedAtMillis: Long = 0L,
    val statusMessage: String = "",
    val modeUsed: EffectiveMode = EffectiveMode.ADB,
    val generatedAdbCommands: String = "",
    val generatedScriptContent: String = "",
    val savedScriptUri: String? = null,
    val diagnosis: ErrorDiagnosis? = null,
    val isRunning: Boolean = false
)

data class LogEntry(
    val timestampMillis: Long,
    val level: String,
    val tag: String,
    val message: String,
    val isDsuRelevant: Boolean = true
)

data class UpdateCheckResult(
    val checking: Boolean = false,
    val latestVersion: String? = null,
    val currentVersion: String = "1.0.0",
    val hasUpdate: Boolean = false,
    val releaseUrl: String? = null,
    val errorMessage: String? = null
)

data class ExperimentalFlags(
    val menuVisible: Boolean = false,
    val preserveUserdataUpdate: Boolean = false,
    val backupRestoreUserdata: Boolean = false,
    val multiSlotExperimental: Boolean = false,
    val sharedFolderExperimental: Boolean = false,
    val payloadExtractorExperimental: Boolean = false
)

data class AppSettings(
    val preferredMode: OperationMode = OperationMode.AUTO,
    val workingFolderUri: String? = null,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val glassQuality: GlassQuality = GlassQuality.AUTO,
    val reduceMotion: Boolean = false,
    val useBuiltInRootInstaller: Boolean = true,
    val unmountSd: Boolean = false,
    val enforceDynamicSystemFlag: Boolean = true,
    val defaultUserdataGb: Long = 2L,
    val updateCheckUrl: String = "https://api.github.com/repos/VegaBobo/DSU-Sideloader/releases/latest",
    val developerOptionsUnlocked: Boolean = false,
    val developerFullLogcat: Boolean = false,
    val developerSkipStorageCheck: Boolean = false,
    val wizardCompleted: Boolean = false,
    val experimental: ExperimentalFlags = ExperimentalFlags()
)
