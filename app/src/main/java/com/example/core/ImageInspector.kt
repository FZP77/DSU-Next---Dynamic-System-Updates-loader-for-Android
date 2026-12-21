package com.example.core

import com.example.data.model.FilesystemType
import com.example.data.model.ImageFormat
import com.example.data.model.ImageInspectionResult
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream
import org.tukaani.xz.XZInputStream

/**
 * Pure binary header inspector for DSU/GSI images.
 * Detects ext4, EROFS, Android sparse, gzip, xz, zip DSU packages, and rejects boot.img,
 * super.img, vbmeta/vendor/recovery images, and GPT disk images.
 */
object ImageInspector {

    private val GZIP_MAGIC = byteArrayOf(0x1F, 0x8B.toByte())
    private val XZ_MAGIC = byteArrayOf(0xFD.toByte(), 0x37, 0x7A, 0x58, 0x5A, 0x00)
    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
    private val ZIP_EMPTY_MAGIC = byteArrayOf(0x50, 0x4B, 0x05, 0x06)
    private val SPARSE_MAGIC = byteArrayOf(0x3A, 0xFF.toByte(), 0x26, 0xED.toByte())
    private val BOOT_MAGIC = "ANDROID!".toByteArray(Charsets.US_ASCII)
    private val GPT_MAGIC = "EFI PART".toByteArray(Charsets.US_ASCII)
    private val LP_GEOMETRY_MAGIC = "gDla".toByteArray(Charsets.US_ASCII) // 0x616c4467 LE

    private const val EXT4_SUPER_OFFSET = 1024
    private const val EXT4_MAGIC_OFFSET_IN_SB = 0x38 // 1080 absolute
    private const val EXT4_MAGIC_LE: Short = 0xEF53.toShort()

    private const val EROFS_SUPER_OFFSET = 1024
    private const val EROFS_MAGIC_LE: Int = 0xE0F5E1E2.toInt()

    private const val GPT_OFFSET = 512
    private const val SUPER_GEOMETRY_OFFSET = 4096

    /**
     * Inspects raw header bytes (at least 8192 bytes recommended) plus filename and file size.
     * Safe for unit tests without Android Context.
     */
    fun inspectHeaderBytes(
        fileName: String,
        sizeBytes: Long,
        headerBytes: ByteArray,
        zipEntries: List<String> = emptyList()
    ): ImageInspectionResult {
        val lowerName = fileName.lowercase()

        // 1. Check clearly forbidden filenames first if they match non-system images
        if (lowerName == "vbmeta.img" || lowerName.endsWith("_vbmeta.img")) {
            return rejected(
                fileName, sizeBytes, ImageFormat.UNKNOWN,
                "vbmeta.img cannot be loaded via DSU. Flashing physical partitions from the app is forbidden.",
                "vbmeta.img tidak dapat dimuat lewat DSU. Flash partisi fisik dari aplikasi dilarang."
            )
        }

        // 2. Binary signature detection
        if (startsWith(headerBytes, BOOT_MAGIC) || lowerName == "boot.img" || lowerName == "init_boot.img" || lowerName == "vendor_boot.img" || lowerName == "recovery.img") {
            if (startsWith(headerBytes, BOOT_MAGIC) || lowerName.endsWith(".img")) {
                return rejected(
                    fileName, sizeBytes, ImageFormat.BOOT_IMG,
                    "Detected Android boot/recovery image (ANDROID! magic). DSU only accepts system images.",
                    "Terdeteksi image boot/recovery Android (magic ANDROID!). DSU hanya menerima system image."
                )
            }
        }

        if (matchesAt(headerBytes, GPT_OFFSET, GPT_MAGIC)) {
            return rejected(
                fileName, sizeBytes, ImageFormat.GPT_DISK,
                "Detected full GPT disk image (EFI PART header at offset 512). Extract system.img first.",
                "Terdeteksi disk image GPT penuh (header EFI PART pada offset 512). Ekstrak system.img terlebih dahulu."
            )
        }

        if (matchesAt(headerBytes, SUPER_GEOMETRY_OFFSET, LP_GEOMETRY_MAGIC) || lowerName == "super.img") {
            return rejected(
                fileName, sizeBytes, ImageFormat.SUPER_IMG,
                "Detected super.img (logical partition metadata). DSU requires a standalone system image, not super.img.",
                "Terdeteksi super.img (metadata partisi logis). DSU membutuhkan system image tunggal, bukan super.img."
            )
        }

        if (startsWith(headerBytes, GZIP_MAGIC)) {
            val innerFs = peekCompressedFilesystem { GZIPInputStream(ByteArrayInputStream(headerBytes)) }
            return ImageInspectionResult(
                fileName = fileName,
                sizeBytes = sizeBytes,
                format = ImageFormat.GZIP,
                filesystem = innerFs,
                estimatedUnpackedSizeBytes = null,
                isValidDsuCandidate = true,
                warningEn = if (innerFs == FilesystemType.EROFS) {
                    "GZIP contains EROFS image. Ensure your kernel supports EROFS (common on Android 12+)."
                } else null,
                warningId = if (innerFs == FilesystemType.EROFS) {
                    "GZIP berisi image EROFS. Pastikan kernel mendukung EROFS (umumnya Android 12+)."
                } else null
            )
        }

        if (startsWith(headerBytes, XZ_MAGIC)) {
            return ImageInspectionResult(
                fileName = fileName,
                sizeBytes = sizeBytes,
                format = ImageFormat.XZ,
                filesystem = FilesystemType.UNKNOWN,
                estimatedUnpackedSizeBytes = null,
                isValidDsuCandidate = true,
                warningEn = "XZ archives must be extracted before installing via DSU (automatically handled by DSU Next).",
                warningId = "Arsip XZ harus diekstrak sebelum dipasang lewat DSU (otomatis ditangani DSU Next)."
            )
        }

        if (startsWith(headerBytes, ZIP_MAGIC) || startsWith(headerBytes, ZIP_EMPTY_MAGIC)) {
            val dsuEntry = findDsuEntryInZip(zipEntries)
            if (zipEntries.isNotEmpty() && dsuEntry == null) {
                return rejected(
                    fileName, sizeBytes, ImageFormat.UNKNOWN,
                    "ZIP does not look like a DSU package (no system.img found inside).",
                    "ZIP bukan paket DSU yang valid (tidak ditemukan system.img di dalamnya)."
                )
            }
            return ImageInspectionResult(
                fileName = fileName,
                sizeBytes = sizeBytes,
                format = ImageFormat.ZIP_DSU,
                filesystem = FilesystemType.UNKNOWN,
                zipInnerEntryName = dsuEntry,
                isValidDsuCandidate = true,
                warningEn = "Only DSU-formatted ZIP packages containing system.img are accepted.",
                warningId = "Hanya paket ZIP berformat DSU yang berisi system.img yang diterima."
            )
        }

        if (startsWith(headerBytes, SPARSE_MAGIC)) {
            val unpackedSize = parseSparseUnpackedSize(headerBytes)
            return ImageInspectionResult(
                fileName = fileName,
                sizeBytes = sizeBytes,
                format = ImageFormat.SPARSE_IMG,
                filesystem = FilesystemType.UNKNOWN,
                estimatedUnpackedSizeBytes = unpackedSize,
                isValidDsuCandidate = true,
                warningEn = "Android Sparse image detected. DSU Next will automatically unsparse it before installation.",
                warningId = "Image Android Sparse terdeteksi. DSU Next akan otomatis meng-unsparse sebelum instalasi."
            )
        }

        // Raw filesystem detection
        val fs = detectRawFilesystem(headerBytes)
        if (fs != FilesystemType.UNKNOWN) {
            return ImageInspectionResult(
                fileName = fileName,
                sizeBytes = sizeBytes,
                format = ImageFormat.RAW_IMG,
                filesystem = fs,
                estimatedUnpackedSizeBytes = sizeBytes,
                isValidDsuCandidate = true,
                warningEn = if (fs == FilesystemType.EROFS) {
                    "EROFS filesystem detected. Supported only if the host kernel has CONFIG_EROFS_FS enabled."
                } else null,
                warningId = if (fs == FilesystemType.EROFS) {
                    "Filesystem EROFS terdeteksi. Hanya didukung jika kernel host mengaktifkan CONFIG_EROFS_FS."
                } else null
            )
        }

        // Fallback: allow raw .img with warning ONLY if extension is .img and size >= 128 MB
        if (lowerName.endsWith(".img") && sizeBytes >= 128L * SizeCalculator.BYTES_PER_MIB) {
            return ImageInspectionResult(
                fileName = fileName,
                sizeBytes = sizeBytes,
                format = ImageFormat.RAW_IMG,
                filesystem = FilesystemType.UNKNOWN,
                estimatedUnpackedSizeBytes = sizeBytes,
                isValidDsuCandidate = true,
                warningEn = "Could not identify ext4/EROFS magic in header. Verify this is a valid raw system image.",
                warningId = "Magic ext4/EROFS tidak ditemukan di header. Pastikan ini adalah raw system image yang valid."
            )
        }

        return rejected(
            fileName, sizeBytes, ImageFormat.UNKNOWN,
            "Unsupported or unrecognized image format. Choose a valid .img, .gz, .xz, or DSU .zip.",
            "Format image tidak didukung atau tidak dikenali. Pilih file .img, .gz, .xz, atau .zip DSU yang valid."
        )
    }

    /**
     * Inspects an InputStream (and optional zip entry list provider) safely without loading the whole file.
     */
    fun inspectStream(
        fileName: String,
        sizeBytes: Long,
        openStream: () -> InputStream
    ): ImageInspectionResult {
        val header = ByteArray(8192)
        var totalRead = 0
        try {
            openStream().use { input ->
                while (totalRead < header.size) {
                    val r = input.read(header, totalRead, header.size - totalRead)
                    if (r <= 0) break
                    totalRead += r
                }
            }
        } catch (e: Exception) {
            return rejected(
                fileName, sizeBytes, ImageFormat.UNKNOWN,
                "Failed to read file header: ${e.message}",
                "Gagal membaca header file: ${e.message}"
            )
        }

        val effectiveHeader = if (totalRead < header.size) header.copyOf(totalRead) else header

        // If it's a ZIP, inspect entry names (limit scan to avoid huge memory)
        val zipEntries = if (startsWith(effectiveHeader, ZIP_MAGIC)) {
            val entries = mutableListOf<String>()
            try {
                openStream().use { raw ->
                    ZipInputStream(raw).use { zis ->
                        var entry = zis.nextEntry
                        var count = 0
                        while (entry != null && count < 64) {
                            entries.add(entry.name)
                            count++
                            entry = zis.nextEntry
                        }
                    }
                }
            } catch (_: Exception) {
                // Keep empty; inspector will handle gracefully
            }
            entries
        } else emptyList()

        val baseResult = inspectHeaderBytes(fileName, sizeBytes, effectiveHeader, zipEntries)

        // If GZIP or XZ, try a tiny peek into decompressed stream for ext4/EROFS/sparse detection
        return when (baseResult.format) {
            ImageFormat.GZIP -> {
                val peek = peekCompressedHeader(openStream) { GZIPInputStream(it) }
                enrichWithInnerPeek(baseResult, peek)
            }
            ImageFormat.XZ -> {
                val peek = peekCompressedHeader(openStream) { XZInputStream(it) }
                enrichWithInnerPeek(baseResult, peek)
            }
            else -> baseResult
        }
    }

    /**
     * Reads the exact uncompressed size stored in a GZIP trailer (last 4 bytes, modulo 2^32).
     * Note: for images >= 4 GiB, GZIP trailer wraps mod 2^32, so callers should also respect actual streaming count.
     */
    fun readGzipTrailerSizeMod4Gb(file: File): Long? {
        if (!file.exists() || file.length() < 18L) return null
        return try {
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(file.length() - 4L)
                val buf = ByteArray(4)
                raf.readFully(buf)
                ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Parses Android sparse image header (28 bytes):
     * magic (4), major (2), minor (2), file_hdr_sz (2), chunk_hdr_sz (2), blk_sz (4), total_blks (4), total_chunks (4), checksum (4).
     */
    fun parseSparseUnpackedSize(header: ByteArray): Long? {
        if (header.size < 28 || !startsWith(header, SPARSE_MAGIC)) return null
        val bb = ByteBuffer.wrap(header, 0, 28).order(ByteOrder.LITTLE_ENDIAN)
        bb.position(12)
        val blockSize = bb.int.toLong() and 0xFFFFFFFFL
        val totalBlocks = bb.int.toLong() and 0xFFFFFFFFL
        if (blockSize == 0L || totalBlocks == 0L) return null
        return blockSize * totalBlocks
    }

    fun detectRawFilesystem(header: ByteArray): FilesystemType {
        // Check EROFS first at 1024
        if (header.size >= EROFS_SUPER_OFFSET + 4) {
            val erofsMagic = ByteBuffer.wrap(header, EROFS_SUPER_OFFSET, 4)
                .order(ByteOrder.LITTLE_ENDIAN).int
            if (erofsMagic == EROFS_MAGIC_LE) return FilesystemType.EROFS
        }
        // Check ext4 magic 0xEF53 at 1024 + 0x38 = 1080
        val ext4Offset = EXT4_SUPER_OFFSET + EXT4_MAGIC_OFFSET_IN_SB
        if (header.size >= ext4Offset + 2) {
            val ext4Magic = ByteBuffer.wrap(header, ext4Offset, 2)
                .order(ByteOrder.LITTLE_ENDIAN).short
            if (ext4Magic == EXT4_MAGIC_LE) return FilesystemType.EXT4
        }
        return FilesystemType.UNKNOWN
    }

    fun findDsuEntryInZip(entries: List<String>): String? {
        val exact = entries.firstOrNull { name ->
            val base = name.substringAfterLast('/').lowercase()
            base == "system.img" || base == "system_raw.img" || base == "system.img.gz" || base == "system.img.xz"
        }
        if (exact != null) return exact
        // Accept zip containing a single large .img that isn't boot/super/vbmeta/vendor/recovery
        return entries.firstOrNull { name ->
            val base = name.substringAfterLast('/').lowercase()
            base.endsWith(".img") &&
                !base.contains("boot") &&
                !base.contains("super") &&
                !base.contains("vbmeta") &&
                !base.contains("vendor") &&
                !base.contains("recovery")
        }
    }

    private fun enrichWithInnerPeek(base: ImageInspectionResult, peek: ByteArray?): ImageInspectionResult {
        if (peek == null || peek.isEmpty()) return base
        if (startsWith(peek, BOOT_MAGIC)) {
            return rejected(
                base.fileName, base.sizeBytes, ImageFormat.BOOT_IMG,
                "Compressed archive contains a boot/recovery image (ANDROID!). Rejected for safety.",
                "Arsip terkompresi berisi image boot/recovery (ANDROID!). Ditolak demi keamanan."
            )
        }
        if (matchesAt(peek, GPT_OFFSET, GPT_MAGIC)) {
            return rejected(
                base.fileName, base.sizeBytes, ImageFormat.GPT_DISK,
                "Compressed archive contains a GPT disk image. Extract system.img first.",
                "Arsip terkompresi berisi disk image GPT. Ekstrak system.img terlebih dahulu."
            )
        }
        if (matchesAt(peek, SUPER_GEOMETRY_OFFSET, LP_GEOMETRY_MAGIC)) {
            return rejected(
                base.fileName, base.sizeBytes, ImageFormat.SUPER_IMG,
                "Compressed archive contains super.img. DSU requires a standalone system image.",
                "Arsip terkompresi berisi super.img. DSU membutuhkan system image tunggal."
            )
        }
        if (startsWith(peek, SPARSE_MAGIC)) {
            val unpacked = parseSparseUnpackedSize(peek)
            return base.copy(
                estimatedUnpackedSizeBytes = unpacked,
                warningEn = "Compressed Android Sparse image detected. It will be extracted and unsparsed automatically.",
                warningId = "Image Android Sparse terkompresi terdeteksi. Akan diekstrak dan di-unsparse otomatis."
            )
        }
        val innerFs = detectRawFilesystem(peek)
        return base.copy(
            filesystem = if (innerFs != FilesystemType.UNKNOWN) innerFs else base.filesystem,
            warningEn = if (innerFs == FilesystemType.EROFS) {
                "Archive contains EROFS image. Ensure host kernel supports EROFS."
            } else base.warningEn,
            warningId = if (innerFs == FilesystemType.EROFS) {
                "Arsip berisi image EROFS. Pastikan kernel host mendukung EROFS."
            } else base.warningId
        )
    }

    private fun peekCompressedHeader(
        openStream: () -> InputStream,
        wrapper: (InputStream) -> InputStream
    ): ByteArray? {
        return try {
            openStream().use { raw ->
                wrapper(raw).use { dec ->
                    val buf = ByteArray(8192)
                    var read = 0
                    while (read < buf.size) {
                        val r = dec.read(buf, read, buf.size - read)
                        if (r <= 0) break
                        read += r
                    }
                    if (read > 0) buf.copyOf(read) else null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun peekCompressedFilesystem(streamProvider: () -> InputStream): FilesystemType {
        return try {
            streamProvider().use { dec ->
                val buf = ByteArray(2048)
                var read = 0
                while (read < buf.size) {
                    val r = dec.read(buf, read, buf.size - read)
                    if (r <= 0) break
                    read += r
                }
                detectRawFilesystem(buf.copyOf(read))
            }
        } catch (_: Exception) {
            FilesystemType.UNKNOWN
        }
    }

    private fun rejected(
        fileName: String,
        sizeBytes: Long,
        format: ImageFormat,
        reasonEn: String,
        reasonId: String
    ) = ImageInspectionResult(
        fileName = fileName,
        sizeBytes = sizeBytes,
        format = format,
        filesystem = FilesystemType.UNKNOWN,
        isValidDsuCandidate = false,
        rejectionReasonEn = reasonEn,
        rejectionReasonId = reasonId
    )

    private fun startsWith(data: ByteArray, prefix: ByteArray): Boolean = matchesAt(data, 0, prefix)

    private fun matchesAt(data: ByteArray, offset: Int, target: ByteArray): Boolean {
        if (offset < 0 || data.size < offset + target.size) return false
        for (i in target.indices) {
            if (data[offset + i] != target[i]) return false
        }
        return true
    }
}
