package com.example.installer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.core.DsuCommandBuilder
import com.example.core.ErrorDiagnoser
import com.example.core.ImageInspector
import com.example.core.SizeCalculator
import com.example.data.model.EffectiveMode
import com.example.data.model.ImageFormat
import com.example.data.model.InstallPhase
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground service keeping DSU archive preparation, unsparsing, compression,
 * Root `IDynamicSystemService` streaming, and Shizuku/ADB launching alive reliably.
 */
class DsuInstallService : Service() {

    companion object {
        const val CHANNEL_ID = "dsu_install_channel"
        const val NOTIF_ID = 7710
        const val ACTION_START = "com.dn.fzp77.action.START_INSTALL"
        const val ACTION_CANCEL = "com.dn.fzp77.action.CANCEL_INSTALL"

        const val EXTRA_SOURCE_URI = "source_uri"
        const val EXTRA_FILE_NAME = "file_name"
        const val EXTRA_SOURCE_SIZE = "source_size"
        const val EXTRA_FORMAT_NAME = "format_name"
        const val EXTRA_ZIP_ENTRY = "zip_entry"
        const val EXTRA_WORKING_FOLDER_URI = "working_folder_uri"
        const val EXTRA_SYSTEM_SIZE_OVERRIDE = "system_size_override"
        const val EXTRA_USERDATA_BYTES = "userdata_bytes"
        const val EXTRA_MODE = "effective_mode"
        const val EXTRA_USE_BUILTIN_ROOT = "use_builtin_root"
        const val EXTRA_UNMOUNT_SD = "unmount_sd"
        const val EXTRA_ENFORCE_FLAG = "enforce_flag"
        const val EXTRA_SD_IDS = "sd_ids"

        fun createNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notif_channel_install),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.notif_channel_install_desc)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var installJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                InstallSessionHolder.addLog("W", "DsuInstallService", "Cancellation requested by user.")
                installJob?.cancel()
                InstallSessionHolder.updateProgress {
                    it.copy(phase = InstallPhase.CANCELLED, isRunning = false, statusMessage = "Cancelled")
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                createNotificationChannel(this)
                startCompatForeground(getString(R.string.notif_preparing), 0)
                installJob?.cancel()
                installJob = scope.launch {
                    runInstallPipeline(intent)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startCompatForeground(text: String, progressPct: Int) {
        val notif = buildNotification(text, progressPct)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun updateNotification(text: String, progressPct: Int, ongoing: Boolean = true) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildNotification(text, progressPct, ongoing))
    }

    private fun buildNotification(text: String, progressPct: Int, ongoing: Boolean = true): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancelIntent = Intent(this, DsuInstallService::class.java).apply { action = ACTION_CANCEL }
        val cancelPi = PendingIntent.getService(
            this, 1, cancelIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_dsu_tile)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(openPi)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setProgress(100, progressPct.coerceIn(0, 100), ongoing && progressPct == 0)
            .apply {
                if (ongoing) {
                    addAction(0, getString(R.string.notif_cancel), cancelPi)
                }
            }
            .build()
    }

    private suspend fun runInstallPipeline(intent: Intent) {
        val sourceUriStr = intent.getStringExtra(EXTRA_SOURCE_URI) ?: return finishError("Missing source URI")
        val sourceUri = Uri.parse(sourceUriStr)
        val fileName = intent.getStringExtra(EXTRA_FILE_NAME) ?: "system.img"
        val sourceSize = intent.getLongExtra(EXTRA_SOURCE_SIZE, 0L)
        val formatName = intent.getStringExtra(EXTRA_FORMAT_NAME) ?: ImageFormat.RAW_IMG.name
        val format = runCatching { ImageFormat.valueOf(formatName) }.getOrDefault(ImageFormat.RAW_IMG)
        val zipEntry = intent.getStringExtra(EXTRA_ZIP_ENTRY)
        val workingFolderStr = intent.getStringExtra(EXTRA_WORKING_FOLDER_URI)
        val sysOverride = intent.getLongExtra(EXTRA_SYSTEM_SIZE_OVERRIDE, -1L).takeIf { it > 0L }
        val userdataBytes = intent.getLongExtra(EXTRA_USERDATA_BYTES, SizeCalculator.gbToBytes(2L))
        val mode = runCatching { EffectiveMode.valueOf(intent.getStringExtra(EXTRA_MODE) ?: "ADB") }
            .getOrDefault(EffectiveMode.ADB)
        val useBuiltinRoot = intent.getBooleanExtra(EXTRA_USE_BUILTIN_ROOT, true)
        val unmountSd = intent.getBooleanExtra(EXTRA_UNMOUNT_SD, false)
        val enforceFlag = intent.getBooleanExtra(EXTRA_ENFORCE_FLAG, true)
        val sdIds = intent.getStringArrayListExtra(EXTRA_SD_IDS)?.toList().orEmpty()
        val activeSdUnmount = if (unmountSd) sdIds else emptyList()

        val startedAt = System.currentTimeMillis()
        InstallSessionHolder.updateProgress {
            it.copy(
                phase = InstallPhase.VALIDATING,
                progressFraction = 0.02f,
                startedAtMillis = startedAt,
                modeUsed = mode,
                isRunning = true,
                diagnosis = null,
                statusMessage = "Validating $fileName…"
            )
        }
        InstallSessionHolder.addLog("I", "DsuInstallService", "Starting pipeline for $fileName (mode=$mode, format=$format)")

        val workspaceDir = File(cacheDir, "dsu_workspace").apply { mkdirs() }
        val extractedFile = File(workspaceDir, "extracted_system.img")
        val rawFile = File(workspaceDir, "system_raw.img")
        val gzFile = File(workspaceDir, "system_raw.gz")

        try {
            // 1. Extract source if compressed or SAF copy for local processing
            val needsExtract = format != ImageFormat.RAW_IMG || (mode == EffectiveMode.ROOT && useBuiltinRoot)
            val workingRawSource: File
            val rawSystemSize: Long

            if (needsExtract || format == ImageFormat.SPARSE_IMG || format == ImageFormat.ZIP_DSU || format == ImageFormat.XZ || format == ImageFormat.GZIP) {
                InstallSessionHolder.updateProgress {
                    it.copy(phase = InstallPhase.EXTRACTING, statusMessage = "Extracting / staging $fileName…")
                }
                InstallSessionHolder.addLog("I", "ArchiveProcessor", "Extracting $fileName ($format)…")
                val extractedBytes = ArchiveProcessor.extractToFile(
                    context = this,
                    sourceUri = sourceUri,
                    sourceFormat = format,
                    sourceSizeBytes = sourceSize,
                    destFile = extractedFile,
                    zipEntryHint = zipEntry
                ) { processed, total, frac ->
                    val elapsedSec = ((System.currentTimeMillis() - startedAt) / 1000L).coerceAtLeast(1L)
                    InstallSessionHolder.updateProgress {
                        it.copy(
                            progressFraction = (frac * 0.45f).coerceIn(0f, 0.45f),
                            processedBytes = processed,
                            totalBytes = total,
                            speedBytesPerSec = processed / elapsedSec
                        )
                    }
                    updateNotification("Preparing ${(frac * 100).toInt()}%", (frac * 45).toInt())
                }
                InstallSessionHolder.addLog("I", "ArchiveProcessor", "Extracted ${SizeCalculator.formatBytes(extractedBytes)}")

                // Validate header of extracted image (prevent disguised boot/super/GPT inside archives!)
                val innerCheck = ImageInspector.inspectStream(
                    fileName = fileName,
                    sizeBytes = extractedBytes,
                    openStream = { extractedFile.inputStream() }
                )
                if (!innerCheck.isValidDsuCandidate) {
                    throw IllegalStateException(innerCheck.rejectionReasonEn ?: "Extracted image failed validation")
                }

                // Unsparse if Android sparse image
                val (unsparsedFile, unsparsedSize) = ArchiveProcessor.unsparseIfNeeded(
                    sourceFile = extractedFile,
                    destRawFile = rawFile
                ) { processed, total, frac ->
                    InstallSessionHolder.updateProgress {
                        it.copy(
                            statusMessage = "Converting sparse image…",
                            progressFraction = 0.45f + (frac * 0.15f),
                            processedBytes = processed,
                            totalBytes = total
                        )
                    }
                }
                workingRawSource = unsparsedFile
                rawSystemSize = sysOverride ?: SizeCalculator.alignUp(unsparsedSize)
            } else {
                workingRawSource = extractedFile
                rawSystemSize = sysOverride ?: SizeCalculator.alignUp(sourceSize)
            }

            // 2. Branch by effective mode
            when {
                mode == EffectiveMode.ROOT && useBuiltinRoot && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                    InstallSessionHolder.addLog("I", "RootDsuInstaller", "Launching built-in IDynamicSystemService installer…")
                    val res = RootDsuInstaller.installRawImage(
                        context = this,
                        rawSystemFile = workingRawSource,
                        systemSizeBytes = rawSystemSize,
                        userdataSizeBytes = userdataBytes,
                        onLog = { msg -> InstallSessionHolder.addLog("I", "RootDsuInstaller", msg) },
                        onStage = { phaseName, frac, bytes ->
                            val phase = runCatching { InstallPhase.valueOf(phaseName) }.getOrDefault(InstallPhase.STREAMING_SYSTEM)
                            InstallSessionHolder.updateProgress {
                                it.copy(
                                    phase = phase,
                                    progressFraction = frac,
                                    processedBytes = bytes,
                                    totalBytes = rawSystemSize,
                                    statusMessage = when (phase) {
                                        InstallPhase.CREATING_USERDATA -> "Creating userdata partition…"
                                        InstallPhase.CREATING_PARTITION -> "Creating system partition…"
                                        InstallPhase.STREAMING_SYSTEM -> "Streaming system via SharedMemory…"
                                        InstallPhase.FINALIZING -> "Finalizing DSU installation…"
                                        else -> it.statusMessage
                                    }
                                )
                            }
                            updateNotification(getString(R.string.notif_installing) + " ${(frac * 100).toInt()}%", (frac * 100).toInt())
                        }
                    )
                    if (!res.success) {
                        throw IllegalStateException(res.errorMessage ?: "Built-in Root DSU installation failed")
                    }
                    cleanupWorkspace(workspaceDir)
                    InstallSessionHolder.updateProgress {
                        it.copy(
                            phase = InstallPhase.COMPLETED,
                            progressFraction = 1f,
                            isRunning = false,
                            statusMessage = "DSU installed! Ready to reboot."
                        )
                    }
                    updateNotification(getString(R.string.notif_completed), 100, ongoing = false)
                }

                mode == EffectiveMode.ADB -> {
                    // Compress raw image to .gz (required by AOSP VerificationActivity) and export script
                    InstallSessionHolder.updateProgress {
                        it.copy(phase = InstallPhase.COMPRESSING, statusMessage = "Compressing to system_raw.gz for ADB…")
                    }
                    ArchiveProcessor.compressToGzip(workingRawSource, gzFile) { processed, total, frac ->
                        InstallSessionHolder.updateProgress {
                            it.copy(
                                progressFraction = 0.6f + (frac * 0.35f),
                                processedBytes = processed,
                                totalBytes = total
                            )
                        }
                        updateNotification("Compressing ${(frac * 100).toInt()}%", (60 + frac * 35).toInt())
                    }

                    val targetPath = "/storage/emulated/0/Download/dsu_next/system_raw.gz"
                    val cmdConfig = DsuCommandBuilder.InstallCommandConfig(
                        fileUriOrPath = targetPath,
                        systemSizeBytes = rawSystemSize,
                        userdataSizeBytes = userdataBytes,
                        enforceFlag = enforceFlag,
                        unmountSdIds = activeSdUnmount
                    )
                    val oneLiner = DsuCommandBuilder.buildAdbOneLinerBlock(cmdConfig)
                    val script = DsuCommandBuilder.buildInstallScript(cmdConfig, packageName)

                    var savedScriptUri: String? = null
                    if (!workingFolderStr.isNullOrBlank()) {
                        val treeUri = Uri.parse(workingFolderStr)
                        ArchiveProcessor.copyFileToSafFolder(this, treeUri, "system_raw.gz", "application/gzip", gzFile)
                        savedScriptUri = ArchiveProcessor.writeTextFileToSafFolder(
                            this, treeUri, "dsu_install.sh", "text/x-shellscript", script
                        )?.toString()
                        InstallSessionHolder.addLog("I", "ArchiveProcessor", "Exported system_raw.gz & dsu_install.sh to working folder.")
                    }

                    InstallSessionHolder.updateProgress {
                        it.copy(
                            phase = InstallPhase.ADB_READY,
                            progressFraction = 1f,
                            isRunning = false,
                            generatedAdbCommands = oneLiner,
                            generatedScriptContent = script,
                            savedScriptUri = savedScriptUri,
                            statusMessage = "Files & ADB script ready! Copy commands below."
                        )
                    }
                    updateNotification("ADB package ready", 100, ongoing = false)
                }

                else -> {
                    // Shizuku (Root/ADB) or Root with built-in installer disabled -> use System DSU VerificationActivity
                    InstallSessionHolder.updateProgress {
                        it.copy(phase = InstallPhase.COMPRESSING, statusMessage = "Preparing system_raw.gz for System DSU…")
                    }
                    ArchiveProcessor.compressToGzip(workingRawSource, gzFile) { processed, total, frac ->
                        InstallSessionHolder.updateProgress {
                            it.copy(
                                progressFraction = 0.6f + (frac * 0.30f),
                                processedBytes = processed,
                                totalBytes = total
                            )
                        }
                        updateNotification("Compressing ${(frac * 100).toInt()}%", (60 + frac * 30).toInt())
                    }

                    // Stage to readable location for com.android.dynsystem
                    val stageDir = File("/storage/emulated/0/Download/dsu_next")
                    val stagedPath = "${stageDir.absolutePath}/system_raw.gz"
                    PrivilegeManager.runCommand(
                        mode,
                        "mkdir -p ${DsuCommandBuilder.shellQuote(stageDir.absolutePath)} && cp ${DsuCommandBuilder.shellQuote(gzFile.absolutePath)} ${DsuCommandBuilder.shellQuote(stagedPath)} && chmod 644 ${DsuCommandBuilder.shellQuote(stagedPath)}"
                    )

                    if (enforceFlag) {
                        val flagRes = PrivilegeManager.runCommand(mode, DsuCommandBuilder.buildEnableFeatureFlagCommand())
                        InstallSessionHolder.addLog("I", "Flag", "setprop result=${flagRes.exitCode} ${flagRes.combined}")
                    }
                    activeSdUnmount.forEach { volId ->
                        val umRes = PrivilegeManager.runCommand(mode, DsuCommandBuilder.buildUnmountSdCommand(volId))
                        InstallSessionHolder.addLog("I", "UnmountSD", "sm unmount $volId -> exit ${umRes.exitCode}")
                    }

                    InstallSessionHolder.updateProgress {
                        it.copy(phase = InstallPhase.LAUNCHING_SYSTEM_DSU, progressFraction = 0.95f, statusMessage = "Launching system DSU installer…")
                    }

                    val cmdConfig = DsuCommandBuilder.InstallCommandConfig(
                        fileUriOrPath = stagedPath,
                        systemSizeBytes = rawSystemSize,
                        userdataSizeBytes = userdataBytes,
                        enforceFlag = enforceFlag,
                        unmountSdIds = activeSdUnmount
                    )
                    val launchRes = PrivilegeManager.runCommand(mode, DsuCommandBuilder.buildStartInstallCommand(cmdConfig))
                    if (!launchRes.isSuccess) {
                        throw IllegalStateException("System DSU launch failed (exit ${launchRes.exitCode}): ${launchRes.combined}")
                    }

                    cleanupWorkspace(workspaceDir)
                    InstallSessionHolder.addLog("I", "DsuInstallService", "Launched VerificationActivity. Follow notification shade for DSU progress.")
                    InstallSessionHolder.updateProgress {
                        it.copy(
                            phase = InstallPhase.COMPLETED,
                            progressFraction = 1f,
                            isRunning = false,
                            generatedAdbCommands = DsuCommandBuilder.buildAdbOneLinerBlock(cmdConfig),
                            statusMessage = "System DSU launched! Check your notification shade."
                        )
                    }
                    updateNotification(getString(R.string.notif_completed), 100, ongoing = false)
                }
            }
        } catch (ce: CancellationException) {
            cleanupWorkspace(workspaceDir)
            InstallSessionHolder.updateProgress {
                it.copy(phase = InstallPhase.CANCELLED, isRunning = false, statusMessage = "Cancelled & cleaned up.")
            }
            updateNotification("Cancelled", 0, ongoing = false)
        } catch (t: Throwable) {
            finishError(t.message ?: t.javaClass.simpleName)
        } finally {
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf()
        }
    }

    private fun finishError(message: String) {
        val diag = ErrorDiagnoser.diagnose(message)
        InstallSessionHolder.addLog("E", "DsuInstallService", message)
        InstallSessionHolder.updateProgress {
            it.copy(
                phase = InstallPhase.FAILED,
                isRunning = false,
                statusMessage = message,
                diagnosis = diag
            )
        }
        updateNotification(getString(R.string.notif_failed), 0, ongoing = false)
    }

    private fun cleanupWorkspace(dir: File) {
        try { dir.deleteRecursively() } catch (_: Exception) {}
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
