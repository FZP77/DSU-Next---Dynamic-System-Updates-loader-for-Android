package com.example.installer

import android.content.Context
import android.content.pm.PackageManager
import com.example.core.DsuCommandBuilder
import com.example.data.model.CapabilitySnapshot
import com.example.data.model.DsuStatus
import com.example.data.model.EffectiveMode
import com.example.data.model.OperationMode
import com.topjohnwu.superuser.Shell
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

data class ShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
) {
    val isSuccess: Boolean get() = exitCode == 0
    val combined: String get() = buildString {
        if (stdout.isNotBlank()) append(stdout.trim())
        if (stderr.isNotBlank()) {
            if (isNotEmpty()) append('\n')
            append(stderr.trim())
        }
    }
}

/**
 * Detects real privileges (Root via libsu, Shizuku UID 0 / UID 2000, ADB fallback)
 * and runs commands with the selected operation mode.
 */
object PrivilegeManager {

    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    const val READ_LOGS_PERMISSION = "android.permission.READ_LOGS"

    suspend fun detectCapabilities(context: Context): CapabilitySnapshot = withContext(Dispatchers.IO) {
        val rootAvailable = try {
            val shell = Shell.getShell()
            shell.isRoot
        } catch (_: Exception) {
            false
        }

        val shizukuInstalled = try {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (_: Exception) {
            false
        }

        val shizukuRunning = try {
            Shizuku.pingBinder()
        } catch (_: Exception) {
            false
        }

        val shizukuPermission = if (shizukuRunning) {
            try {
                if (Shizuku.isPreV11()) false
                else Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            } catch (_: Exception) {
                false
            }
        } else false

        val shizukuUid = if (shizukuRunning && shizukuPermission) {
            try {
                Shizuku.getUid()
            } catch (_: Exception) {
                -1
            }
        } else -1

        val hasReadLogs = context.checkSelfPermission(READ_LOGS_PERMISSION) == PackageManager.PERMISSION_GRANTED ||
            rootAvailable || shizukuUid == 0

        val bestMode = when {
            rootAvailable -> EffectiveMode.ROOT
            shizukuRunning && shizukuPermission && shizukuUid == 0 -> EffectiveMode.SHIZUKU_ROOT
            shizukuRunning && shizukuPermission && shizukuUid == 2000 -> EffectiveMode.SHIZUKU_ADB
            else -> EffectiveMode.ADB
        }

        CapabilitySnapshot(
            isRootAvailable = rootAvailable,
            isShizukuInstalled = shizukuInstalled,
            isShizukuRunning = shizukuRunning,
            hasShizukuPermission = shizukuPermission,
            shizukuUid = shizukuUid,
            hasReadLogsPermission = hasReadLogs,
            isAdbFallbackOnly = bestMode == EffectiveMode.ADB,
            detectedBestMode = bestMode
        )
    }

    fun resolveEffectiveMode(
        preferred: OperationMode,
        caps: CapabilitySnapshot
    ): EffectiveMode {
        return when (preferred) {
            OperationMode.AUTO -> caps.detectedBestMode
            OperationMode.ROOT -> if (caps.isRootAvailable) EffectiveMode.ROOT else EffectiveMode.ADB
            OperationMode.SHIZUKU_ROOT -> if (caps.isShizukuRunning && caps.hasShizukuPermission && caps.shizukuUid == 0) {
                EffectiveMode.SHIZUKU_ROOT
            } else EffectiveMode.ADB
            OperationMode.SHIZUKU_ADB -> if (caps.isShizukuRunning && caps.hasShizukuPermission) {
                if (caps.shizukuUid == 0) EffectiveMode.SHIZUKU_ROOT else EffectiveMode.SHIZUKU_ADB
            } else EffectiveMode.ADB
            OperationMode.ADB -> EffectiveMode.ADB
        }
    }

    fun isModeAvailable(mode: OperationMode, caps: CapabilitySnapshot): Boolean {
        return when (mode) {
            OperationMode.AUTO, OperationMode.ADB -> true
            OperationMode.ROOT -> caps.isRootAvailable
            OperationMode.SHIZUKU_ROOT -> caps.isShizukuRunning && caps.hasShizukuPermission && caps.shizukuUid == 0
            OperationMode.SHIZUKU_ADB -> caps.isShizukuRunning && caps.hasShizukuPermission
        }
    }

    fun requestShizukuPermission(requestCode: Int = 7701): Boolean {
        return try {
            if (!Shizuku.pingBinder() || Shizuku.isPreV11()) return false
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) return true
            if (Shizuku.shouldShowRequestPermissionRationale()) {
                Shizuku.requestPermission(requestCode)
            } else {
                Shizuku.requestPermission(requestCode)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun runCommand(mode: EffectiveMode, command: String): ShellResult = withContext(Dispatchers.IO) {
        when (mode) {
            EffectiveMode.ROOT -> runRootCommand(command)
            EffectiveMode.SHIZUKU_ROOT, EffectiveMode.SHIZUKU_ADB -> runShizukuCommand(command)
            EffectiveMode.ADB -> ShellResult(
                exitCode = -1,
                stdout = "",
                stderr = "ADB mode cannot execute privileged commands directly on device. Copy and run via ADB."
            )
        }
    }

    private fun runRootCommand(command: String): ShellResult {
        return try {
            val result = Shell.cmd(command).exec()
            ShellResult(
                exitCode = result.code,
                stdout = result.out.joinToString("\n"),
                stderr = result.err.joinToString("\n")
            )
        } catch (e: Exception) {
            ShellResult(-1, "", e.message ?: "Root execution error")
        }
    }

    /**
     * Executes a shell command through Shizuku using reflection-safe invocation of `Shizuku.newProcess`
     * (available across Shizuku 13.x APIs while keeping compile-time compatibility clean).
     */
    private fun runShizukuCommand(command: String): ShellResult {
        return try {
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            )
            method.isAccessible = true
            val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
            val stdout = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
            val stderr = BufferedReader(InputStreamReader(process.errorStream)).use { it.readText() }
            val code = process.waitFor()
            ShellResult(code, stdout, stderr)
        } catch (e: Exception) {
            ShellResult(-1, "", "Shizuku shell failed: ${e.message}")
        }
    }

    suspend fun queryDsuStatus(mode: EffectiveMode): DsuStatus {
        if (mode == EffectiveMode.ADB) {
            return DsuStatus(
                checkedAtMillis = System.currentTimeMillis(),
                isCheckSupported = false,
                unsupportedReasonEn = "Status check requires Root or Shizuku. In ADB mode, run: adb shell gsi_tool status",
                unsupportedReasonId = "Cek status membutuhkan Root atau Shizuku. Di mode ADB, jalankan: adb shell gsi_tool status"
            )
        }
        val res = runCommand(mode, DsuCommandBuilder.buildGsiStatusCommand())
        val out = res.combined
        val lower = out.lowercase()
        val installed = lower.contains("installed") || lower.contains("normal") || lower.contains("running")
        val running = lower.contains("running")
        val enabled = lower.contains("enabled") && !lower.contains("disabled")
        val sticky = enabled && !lower.contains("single-boot") && !lower.contains("one-shot")
        return DsuStatus(
            isInUse = running,
            isInstalled = installed && !lower.contains("not installed"),
            isEnabled = enabled,
            isSticky = sticky && installed,
            rawOutput = out.ifBlank { "(empty output, exit ${res.exitCode})" },
            checkedAtMillis = System.currentTimeMillis(),
            isCheckSupported = res.exitCode == 0 || out.isNotBlank(),
            unsupportedReasonEn = if (!res.isSuccess && out.isBlank()) "gsi_tool unavailable or denied (exit ${res.exitCode})" else null,
            unsupportedReasonId = if (!res.isSuccess && out.isBlank()) "gsi_tool tidak tersedia atau ditolak (exit ${res.exitCode})" else null
        )
    }
}
