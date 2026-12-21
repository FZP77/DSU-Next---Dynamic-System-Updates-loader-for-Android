package com.example.core

import com.example.data.model.AppSettings
import com.example.data.model.CompatibilityReport
import com.example.data.model.DeviceInfo
import com.example.data.model.EffectiveMode
import com.example.data.model.LogEntry
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Exports a privacy-sanitized diagnostic .zip bundle (no serial, IMEI, Android ID, or user paths).
 */
object DiagnosticsExporter {

    private val pathSanitizer = Regex("""/storage/emulated/\d+/[^\s"']+""")
    private val emailSanitizer = Regex("""[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}""")

    fun sanitize(text: String): String {
        return text
            .replace(pathSanitizer, "<USER_STORAGE_PATH>")
            .replace(emailSanitizer, "<REDACTED_EMAIL>")
    }

    fun writeZip(
        outputStream: OutputStream,
        deviceInfo: DeviceInfo,
        effectiveMode: EffectiveMode,
        settings: AppSettings,
        report: CompatibilityReport?,
        logs: List<LogEntry>
    ) {
        val df = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

        ZipOutputStream(outputStream).use { zos ->
            // 1. Device info (sanitized)
            zos.putNextEntry(ZipEntry("device_info.txt"))
            val devText = buildString {
                appendLine("DSU Next Diagnostic Report")
                appendLine("Generated: ${df.format(Date())}")
                appendLine("Manufacturer: ${deviceInfo.manufacturer}")
                appendLine("Model: ${deviceInfo.model}")
                appendLine("Device: ${deviceInfo.device}")
                appendLine("Android: ${deviceInfo.androidRelease} (API ${deviceInfo.sdkInt})")
                appendLine("ABIs: ${deviceInfo.supportedAbis.joinToString()}")
                appendLine("Dynamic Partitions: ${deviceInfo.dynamicPartitions}")
                appendLine("Treble Enabled: ${deviceInfo.trebleEnabled}")
                appendLine("VNDK: ${deviceInfo.vndkVersion}")
                appendLine("Flash Locked: ${deviceInfo.flashLocked}")
                appendLine("AVB State: ${deviceInfo.verifiedBootState}")
                appendLine("Security Patch: ${deviceInfo.securityPatch}")
                appendLine("Kernel: ${deviceInfo.kernelVersion}")
                appendLine("Data FS: ${deviceInfo.dataFilesystem}")
                appendLine("Data Free: ${SizeCalculator.formatBytes(deviceInfo.dataFreeBytes)}")
                appendLine("Removable SD Count: ${deviceInfo.removableSdIds.size}")
                appendLine("Effective Mode: $effectiveMode")
            }
            zos.write(devText.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            // 2. Compatibility report
            zos.putNextEntry(ZipEntry("compatibility_report.txt"))
            val compText = if (report == null) {
                "No compatibility check recorded in this session.\n"
            } else {
                buildString {
                    appendLine("Overall: ${report.overallStatus}")
                    appendLine("Bootloader Locked Warning: ${report.bootloaderLockedWarning}")
                    appendLine()
                    report.items.forEach { item ->
                        appendLine("[${item.status}] ${item.titleEn}: ${sanitize(item.detailEn)}")
                    }
                }
            }
            zos.write(compText.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            // 3. Settings snapshot (excluding personal URIs)
            zos.putNextEntry(ZipEntry("settings_snapshot.txt"))
            val settingsText = buildString {
                appendLine("preferredMode=${settings.preferredMode}")
                appendLine("language=${settings.language}")
                appendLine("themeMode=${settings.themeMode}")
                appendLine("glassQuality=${settings.glassQuality}")
                appendLine("reduceMotion=${settings.reduceMotion}")
                appendLine("useBuiltInRootInstaller=${settings.useBuiltInRootInstaller}")
                appendLine("unmountSd=${settings.unmountSd}")
                appendLine("enforceDynamicSystemFlag=${settings.enforceDynamicSystemFlag}")
                appendLine("defaultUserdataGb=${settings.defaultUserdataGb}")
                appendLine("workingFolderSet=${settings.workingFolderUri != null}")
                appendLine("developerFullLogcat=${settings.developerFullLogcat}")
                appendLine("developerSkipStorageCheck=${settings.developerSkipStorageCheck}")
                appendLine("experimentalMenuVisible=${settings.experimental.menuVisible}")
            }
            zos.write(settingsText.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            // 4. Filtered logs
            zos.putNextEntry(ZipEntry("dsu_logs.txt"))
            val logsText = buildString {
                if (logs.isEmpty()) {
                    appendLine("(no logs captured)")
                } else {
                    logs.forEach { entry ->
                        val ts = df.format(Date(entry.timestampMillis))
                        appendLine("$ts [${entry.level}/${entry.tag}] ${sanitize(entry.message)}")
                    }
                }
            }
            zos.write(logsText.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
    }
}
