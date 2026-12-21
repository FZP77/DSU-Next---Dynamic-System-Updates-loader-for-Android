package com.example.core

import java.util.Locale

object SizeCalculator {
    const val BYTES_PER_KIB: Long = 1024L
    const val BYTES_PER_MIB: Long = 1024L * 1024L
    const val BYTES_PER_GIB: Long = 1024L * 1024L * 1024L
    const val DEFAULT_USERDATA_GB: Long = 2L
    const val MIN_USERDATA_GB: Long = 1L
    const val MAX_USERDATA_GB: Long = 128L
    const val SAFETY_HEADROOM_BYTES: Long = 1024L * 1024L * 1024L // 1 GiB safety margin
    const val ALIGNMENT_4K: Long = 4096L
    const val ALIGNMENT_4M: Long = 4L * 1024L * 1024L

    val USERDATA_PRESETS_GB: List<Long> = listOf(2L, 4L, 6L, 8L, 12L, 16L, 32L)

    fun gbToBytes(gb: Long): Long {
        if (gb <= 0L) return 0L
        return gb * BYTES_PER_GIB
    }

    fun mbToBytes(mb: Long): Long {
        if (mb <= 0L) return 0L
        return mb * BYTES_PER_MIB
    }

    fun alignUp(bytes: Long, alignment: Long = ALIGNMENT_4K): Long {
        if (bytes <= 0L) return 0L
        require(alignment > 0L) { "Alignment must be positive" }
        val remainder = bytes % alignment
        return if (remainder == 0L) bytes else bytes + (alignment - remainder)
    }

    /**
     * Computes the required total free space on /data before launching DSU:
     * system image size + userdata size + optional safety headroom.
     */
    fun requiredTotalBytes(
        systemSizeBytes: Long,
        userdataSizeBytes: Long,
        includeHeadroom: Boolean = true
    ): Long {
        val safeSys = systemSizeBytes.coerceAtLeast(0L)
        val safeData = userdataSizeBytes.coerceAtLeast(0L)
        val headroom = if (includeHeadroom) SAFETY_HEADROOM_BYTES else 0L
        return safeSys + safeData + headroom
    }

    fun hasEnoughSpace(
        freeBytes: Long,
        systemSizeBytes: Long,
        userdataSizeBytes: Long,
        includeHeadroom: Boolean = true
    ): Boolean {
        return freeBytes >= requiredTotalBytes(systemSizeBytes, userdataSizeBytes, includeHeadroom)
    }

    /**
     * Computes estimated unpacked system size when exact unpacked size is not yet known.
     * For compressed archives (.gz/.xz), uses a conservative multiplier so pre-checks warn honestly.
     */
    fun estimateSystemSize(
        sourceFileSizeBytes: Long,
        knownUnpackedSizeBytes: Long?,
        isCompressed: Boolean
    ): Long {
        if (knownUnpackedSizeBytes != null && knownUnpackedSizeBytes > 0L) {
            return alignUp(knownUnpackedSizeBytes, ALIGNMENT_4K)
        }
        val estimated = if (isCompressed) {
            (sourceFileSizeBytes * 2.2).toLong().coerceAtLeast(sourceFileSizeBytes)
        } else {
            sourceFileSizeBytes
        }
        return alignUp(estimated, ALIGNMENT_4K)
    }

    fun parseManualGbInput(input: String): Long? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        val parsed = trimmed.toDoubleOrNull() ?: return null
        if (parsed < MIN_USERDATA_GB.toDouble() || parsed > MAX_USERDATA_GB.toDouble()) return null
        return (parsed * BYTES_PER_GIB).toLong()
    }

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= BYTES_PER_GIB -> String.format(Locale.US, "%.2f GB", safe.toDouble() / BYTES_PER_GIB)
            safe >= BYTES_PER_MIB -> String.format(Locale.US, "%.1f MB", safe.toDouble() / BYTES_PER_MIB)
            safe >= BYTES_PER_KIB -> String.format(Locale.US, "%.1f KB", safe.toDouble() / BYTES_PER_KIB)
            else -> "$safe B"
        }
    }

    fun formatDurationSeconds(seconds: Long): String {
        val s = seconds.coerceAtLeast(0L)
        val mins = s / 60
        val rem = s % 60
        return if (mins > 0) String.format(Locale.US, "%d:%02d", mins, rem) else "${rem}s"
    }
}
