package com.example.core

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.Settings
import com.example.data.model.CheckItem
import com.example.data.model.CompatibilityReport
import com.example.data.model.CompatibilityStatus
import com.example.data.model.DeviceInfo
import com.example.data.model.FilesystemType
import com.example.data.model.ImageInspectionResult
import java.io.File

/**
 * Probes real device properties, storage, filesystem, bootloader state, Treble/dynamic partitions,
 * and power/motion settings for accurate pre-install checks and adaptive glass quality selection.
 */
object DeviceProbe {

    fun probe(context: Context): DeviceInfo {
        val statFs = try {
            StatFs(Environment.getDataDirectory().path)
        } catch (_: Exception) {
            null
        }
        val freeBytes = statFs?.availableBytes ?: 0L
        val totalBytes = statFs?.totalBytes ?: 0L

        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        val removableIds = try {
            storageManager?.storageVolumes
                ?.filter { it.isRemovable }
                ?.mapNotNull { it.uuid ?: it.mediaStoreVolumeName }
                ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val animScale = try {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        } catch (_: Exception) {
            1f
        }

        val dynProp = getSystemProperty("ro.boot.dynamic_partitions")
        val trebleProp = getSystemProperty("ro.treble.enabled")

        return DeviceInfo(
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            device = Build.DEVICE,
            androidRelease = Build.VERSION.RELEASE,
            sdkInt = Build.VERSION.SDK_INT,
            primaryAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown",
            supportedAbis = Build.SUPPORTED_ABIS.toList(),
            dynamicPartitions = when (dynProp.lowercase()) {
                "true" -> true
                "false" -> false
                else -> null
            },
            trebleEnabled = when (trebleProp.lowercase()) {
                "true" -> true
                "false" -> false
                else -> null
            },
            vndkVersion = getSystemProperty("ro.vndk.version").ifBlank { getSystemProperty("ro.product.vndk.version").ifBlank { "unknown" } },
            flashLocked = getSystemProperty("ro.boot.flash.locked").ifBlank { "unknown" },
            verifiedBootState = getSystemProperty("ro.boot.verifiedbootstate").ifBlank { "unknown" },
            securityPatch = Build.VERSION.SECURITY_PATCH,
            kernelVersion = readKernelVersion(),
            dataFreeBytes = freeBytes,
            dataTotalBytes = totalBytes,
            dataFilesystem = detectDataFilesystem(),
            hasRemovableSd = removableIds.isNotEmpty(),
            removableSdIds = removableIds,
            isLowRamDevice = activityManager?.isLowRamDevice ?: false,
            isPowerSaveMode = powerManager?.isPowerSaveMode ?: false,
            isMotionReduced = animScale == 0f
        )
    }

    fun evaluateCompatibility(
        device: DeviceInfo,
        image: ImageInspectionResult?,
        systemSizeBytes: Long,
        userdataSizeBytes: Long,
        skipStorageCheck: Boolean
    ): CompatibilityReport {
        val items = mutableListOf<CheckItem>()

        // 1. Dynamic Partitions
        items.add(
            when (device.dynamicPartitions) {
                true -> CheckItem(
                    id = "dynamic_partitions",
                    titleEn = "Dynamic Partitions",
                    titleId = "Dynamic Partitions",
                    detailEn = "Supported (ro.boot.dynamic_partitions=true)",
                    detailId = "Didukung (ro.boot.dynamic_partitions=true)",
                    status = CompatibilityStatus.PASS
                )
                false -> CheckItem(
                    id = "dynamic_partitions",
                    titleEn = "Dynamic Partitions",
                    titleId = "Dynamic Partitions",
                    detailEn = "Disabled — DSU requires dynamic partitions or compatible retrofit support",
                    detailId = "Nonaktif — DSU membutuhkan dynamic partitions",
                    status = CompatibilityStatus.FAIL
                )
                null -> CheckItem(
                    id = "dynamic_partitions",
                    titleEn = "Dynamic Partitions",
                    titleId = "Dynamic Partitions",
                    detailEn = "Could not read ro.boot.dynamic_partitions (may be hidden on non-root)",
                    detailId = "Tidak dapat membaca ro.boot.dynamic_partitions",
                    status = CompatibilityStatus.UNKNOWN
                )
            }
        )

        // 2. Project Treble
        items.add(
            when (device.trebleEnabled) {
                true -> CheckItem(
                    id = "treble",
                    titleEn = "Project Treble",
                    titleId = "Project Treble",
                    detailEn = "Enabled (ro.treble.enabled=true)",
                    detailId = "Aktif (ro.treble.enabled=true)",
                    status = CompatibilityStatus.PASS
                )
                false -> CheckItem(
                    id = "treble",
                    titleEn = "Project Treble",
                    titleId = "Project Treble",
                    detailEn = "Disabled — GSI requires Project Treble",
                    detailId = "Nonaktif — GSI membutuhkan Project Treble",
                    status = CompatibilityStatus.FAIL
                )
                null -> CheckItem(
                    id = "treble",
                    titleEn = "Project Treble",
                    titleId = "Project Treble",
                    detailEn = "Property unreadable (Android 10+ devices usually enable Treble)",
                    detailId = "Properti tidak terbaca (umumnya aktif di Android 10+)",
                    status = CompatibilityStatus.UNKNOWN
                )
            }
        )

        // 3. CPU Architecture / ABI
        items.add(
            CheckItem(
                id = "abi",
                titleEn = "Architecture (ABI)",
                titleId = "Arsitektur (ABI)",
                detailEn = "Primary: ${device.primaryAbi} • Supported: ${device.supportedAbis.joinToString()}",
                detailId = "Utama: ${device.primaryAbi} • Didukung: ${device.supportedAbis.joinToString()}",
                status = if (device.primaryAbi.isNotBlank() && device.primaryAbi != "unknown") CompatibilityStatus.PASS else CompatibilityStatus.WARN
            )
        )

        // 4. VNDK Version
        items.add(
            CheckItem(
                id = "vndk",
                titleEn = "VNDK Version",
                titleId = "Versi VNDK",
                detailEn = if (device.vndkVersion != "unknown") "VNDK ${device.vndkVersion} (match GSI VNDK compatibility)" else "Unknown (Android API ${device.sdkInt})",
                detailId = if (device.vndkVersion != "unknown") "VNDK ${device.vndkVersion} (sesuaikan kompatibilitas GSI)" else "Tidak diketahui (API ${device.sdkInt})",
                status = if (device.vndkVersion != "unknown") CompatibilityStatus.PASS else CompatibilityStatus.UNKNOWN
            )
        )

        // 5. Bootloader & AVB Verified Boot
        val bootloaderLocked = device.flashLocked == "1" || device.verifiedBootState.equals("green", ignoreCase = true)
        items.add(
            when {
                bootloaderLocked -> CheckItem(
                    id = "bootloader_avb",
                    titleEn = "Bootloader & AVB",
                    titleId = "Bootloader & AVB",
                    detailEn = "Locked / green AVB. Only official Google-signed GSIs can boot. Unofficial GSIs will NOT boot.",
                    detailId = "Terkunci / AVB green. Hanya GSI resmi Google yang dapat boot. GSI tidak resmi TIDAK akan boot.",
                    status = CompatibilityStatus.WARN
                )
                device.flashLocked == "0" || device.verifiedBootState.equals("orange", ignoreCase = true) -> CheckItem(
                    id = "bootloader_avb",
                    titleEn = "Bootloader & AVB",
                    titleId = "Bootloader & AVB",
                    detailEn = "Unlocked (${device.verifiedBootState})",
                    detailId = "Terbuka (${device.verifiedBootState})",
                    status = CompatibilityStatus.PASS
                )
                else -> CheckItem(
                    id = "bootloader_avb",
                    titleEn = "Bootloader & AVB",
                    titleId = "Bootloader & AVB",
                    detailEn = "State: locked=${device.flashLocked}, avb=${device.verifiedBootState}",
                    detailId = "Status: locked=${device.flashLocked}, avb=${device.verifiedBootState}",
                    status = CompatibilityStatus.UNKNOWN
                )
            }
        )

        // 6. Free Storage on /data
        val required = SizeCalculator.requiredTotalBytes(systemSizeBytes, userdataSizeBytes, includeHeadroom = true)
        val enoughSpace = SizeCalculator.hasEnoughSpace(device.dataFreeBytes, systemSizeBytes, userdataSizeBytes, includeHeadroom = true)
        items.add(
            when {
                skipStorageCheck -> CheckItem(
                    id = "storage",
                    titleEn = "Free /data Space",
                    titleId = "Ruang Kosong /data",
                    detailEn = "Check skipped (Developer option). Free: ${SizeCalculator.formatBytes(device.dataFreeBytes)}",
                    detailId = "Pengecekan dilewati (Opsi Developer). Kosong: ${SizeCalculator.formatBytes(device.dataFreeBytes)}",
                    status = CompatibilityStatus.WARN
                )
                systemSizeBytes == 0L -> CheckItem(
                    id = "storage",
                    titleEn = "Free /data Space",
                    titleId = "Ruang Kosong /data",
                    detailEn = "Available: ${SizeCalculator.formatBytes(device.dataFreeBytes)} / ${SizeCalculator.formatBytes(device.dataTotalBytes)}",
                    detailId = "Tersedia: ${SizeCalculator.formatBytes(device.dataFreeBytes)} / ${SizeCalculator.formatBytes(device.dataTotalBytes)}",
                    status = CompatibilityStatus.PASS
                )
                enoughSpace -> CheckItem(
                    id = "storage",
                    titleEn = "Free /data Space",
                    titleId = "Ruang Kosong /data",
                    detailEn = "${SizeCalculator.formatBytes(device.dataFreeBytes)} free (need ~${SizeCalculator.formatBytes(required)} incl. 1 GB headroom)",
                    detailId = "${SizeCalculator.formatBytes(device.dataFreeBytes)} kosong (butuh ~${SizeCalculator.formatBytes(required)} termasuk sisa aman 1 GB)",
                    status = CompatibilityStatus.PASS
                )
                else -> CheckItem(
                    id = "storage",
                    titleEn = "Free /data Space",
                    titleId = "Ruang Kosong /data",
                    detailEn = "Low space: ${SizeCalculator.formatBytes(device.dataFreeBytes)} free, need ~${SizeCalculator.formatBytes(required)}",
                    detailId = "Ruang kurang: ${SizeCalculator.formatBytes(device.dataFreeBytes)} kosong, butuh ~${SizeCalculator.formatBytes(required)}",
                    status = CompatibilityStatus.FAIL
                )
            }
        )

        // 7. /data filesystem
        items.add(
            CheckItem(
                id = "data_fs",
                titleEn = "/data Filesystem",
                titleId = "Filesystem /data",
                detailEn = device.dataFilesystem.ifBlank { "unknown" },
                detailId = device.dataFilesystem.ifBlank { "tidak diketahui" },
                status = if (device.dataFilesystem.contains("f2fs", true) || device.dataFilesystem.contains("ext4", true)) {
                    CompatibilityStatus.PASS
                } else {
                    CompatibilityStatus.UNKNOWN
                }
            )
        )

        // 8. Image filesystem / EROFS check
        if (image != null) {
            items.add(
                CheckItem(
                    id = "image_fs",
                    titleEn = "Image Validation",
                    titleId = "Validasi Image",
                    detailEn = if (image.isValidDsuCandidate) {
                        "Format: ${image.format.name} • FS: ${image.filesystem.name}"
                    } else {
                        image.rejectionReasonEn ?: "Rejected"
                    },
                    detailId = if (image.isValidDsuCandidate) {
                        "Format: ${image.format.name} • FS: ${image.filesystem.name}"
                    } else {
                        image.rejectionReasonId ?: "Ditolak"
                    },
                    status = when {
                        !image.isValidDsuCandidate -> CompatibilityStatus.FAIL
                        image.filesystem == FilesystemType.EROFS && device.sdkInt < 31 -> CompatibilityStatus.WARN
                        else -> CompatibilityStatus.PASS
                    }
                )
            )
        }

        // 9. Security patch comparison (host vs GSI if known)
        val gsiPatch = image?.detectedSecurityPatch
        items.add(
            if (!gsiPatch.isNullOrBlank()) {
                val older = gsiPatch < device.securityPatch
                CheckItem(
                    id = "security_patch",
                    titleEn = "Security Patch",
                    titleId = "Security Patch",
                    detailEn = "Host: ${device.securityPatch} vs GSI: $gsiPatch" + if (older) " (older patch may fail rollback check)" else "",
                    detailId = "Host: ${device.securityPatch} vs GSI: $gsiPatch" + if (older) " (patch lebih lama bisa ditolak)" else "",
                    status = if (older) CompatibilityStatus.WARN else CompatibilityStatus.PASS
                )
            } else {
                CheckItem(
                    id = "security_patch",
                    titleEn = "Security Patch",
                    titleId = "Security Patch",
                    detailEn = "Host patch: ${device.securityPatch} (GSI patch unavailable until mounted)",
                    detailId = "Patch host: ${device.securityPatch} (patch GSI baru terbaca setelah mount)",
                    status = CompatibilityStatus.UNKNOWN
                )
            }
        )

        val hasBlocking = items.any { it.status == CompatibilityStatus.FAIL }
        val hasWarn = items.any { it.status == CompatibilityStatus.WARN }
        val overall = when {
            hasBlocking -> CompatibilityStatus.FAIL
            hasWarn -> CompatibilityStatus.WARN
            else -> CompatibilityStatus.PASS
        }

        return CompatibilityReport(
            items = items,
            overallStatus = overall,
            hasBlockingFailure = hasBlocking,
            bootloaderLockedWarning = bootloaderLocked
        )
    }

    fun getSystemProperty(key: String): String {
        return try {
            val clazz = Class.forName("android.os.SystemProperties")
            val getMethod = clazz.getMethod("get", String::class.java, String::class.java)
            (getMethod.invoke(null, key, "") as? String).orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    private fun readKernelVersion(): String {
        return try {
            File("/proc/version").readText().lineSequence().firstOrNull()?.take(120).orEmpty()
        } catch (_: Exception) {
            System.getProperty("os.version").orEmpty()
        }
    }

    private fun detectDataFilesystem(): String {
        return try {
            File("/proc/mounts").useLines { lines ->
                lines.firstOrNull { line ->
                    val cols = line.split(" ")
                    cols.size >= 3 && cols[1] == "/data"
                }?.split(" ")?.getOrNull(2).orEmpty()
            }
        } catch (_: Exception) {
            ""
        }
    }
}
