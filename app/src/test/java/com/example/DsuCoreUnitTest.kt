package com.example

import com.example.core.DiagnosticsExporter
import com.example.core.DsuCommandBuilder
import com.example.core.ErrorDiagnoser
import com.example.core.ImageInspector
import com.example.core.SizeCalculator
import com.example.data.model.FilesystemType
import com.example.data.model.ImageFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DsuCoreUnitTest {

    @Test
    fun `detects ext4 raw image`() {
        val header = ByteArray(4096)
        // ext4 magic 0xEF53 little-endian at offset 1024 + 0x38 = 1080
        ByteBuffer.wrap(header, 1080, 2).order(ByteOrder.LITTLE_ENDIAN).putShort(0xEF53.toShort())
        val res = ImageInspector.inspectHeaderBytes("system.img", 2_000_000_000L, header)
        assertTrue(res.isValidDsuCandidate)
        assertEquals(ImageFormat.RAW_IMG, res.format)
        assertEquals(FilesystemType.EXT4, res.filesystem)
    }

    @Test
    fun `detects erofs raw image with warning`() {
        val header = ByteArray(4096)
        ByteBuffer.wrap(header, 1024, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(0xE0F5E1E2.toInt())
        val res = ImageInspector.inspectHeaderBytes("system_erofs.img", 1_800_000_000L, header)
        assertTrue(res.isValidDsuCandidate)
        assertEquals(ImageFormat.RAW_IMG, res.format)
        assertEquals(FilesystemType.EROFS, res.filesystem)
        assertNotNull(res.warningEn)
    }

    @Test
    fun `detects android sparse image and computes unpacked size`() {
        val header = ByteArray(28)
        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(byteArrayOf(0x3A, 0xFF.toByte(), 0x26, 0xED.toByte())) // magic
        bb.putShort(1) // major
        bb.putShort(0) // minor
        bb.putShort(28) // file_hdr_sz
        bb.putShort(12) // chunk_hdr_sz
        bb.putInt(4096) // blk_sz
        bb.putInt(1000) // total_blks
        bb.putInt(10) // total_chunks
        bb.putInt(0) // checksum

        val res = ImageInspector.inspectHeaderBytes("gsi_sparse.img", 1_000_000L, header)
        assertTrue(res.isValidDsuCandidate)
        assertEquals(ImageFormat.SPARSE_IMG, res.format)
        assertEquals(4_096_000L, res.estimatedUnpackedSizeBytes)
    }

    @Test
    fun `rejects boot img super img gpt disk and vbmeta`() {
        val bootHdr = ByteArray(2048).apply {
            "ANDROID!".toByteArray().copyInto(this, 0)
        }
        assertFalse(ImageInspector.inspectHeaderBytes("boot.img", 64_000_000L, bootHdr).isValidDsuCandidate)

        val gptHdr = ByteArray(2048).apply {
            "EFI PART".toByteArray().copyInto(this, 512)
        }
        assertFalse(ImageInspector.inspectHeaderBytes("disk.img", 4_000_000_000L, gptHdr).isValidDsuCandidate)

        val superHdr = ByteArray(8192).apply {
            "gDla".toByteArray().copyInto(this, 4096)
        }
        assertFalse(ImageInspector.inspectHeaderBytes("super.img", 4_000_000_000L, superHdr).isValidDsuCandidate)

        assertFalse(ImageInspector.inspectHeaderBytes("vbmeta.img", 4096L, ByteArray(4096)).isValidDsuCandidate)
    }

    @Test
    fun `size calculator aligns and validates headroom`() {
        assertEquals(4096L, SizeCalculator.alignUp(1L))
        assertEquals(4096L, SizeCalculator.alignUp(4096L))
        assertEquals(8192L, SizeCalculator.alignUp(4097L))
        assertEquals(2L * SizeCalculator.BYTES_PER_GIB, SizeCalculator.gbToBytes(2L))

        val sys = SizeCalculator.gbToBytes(2L)
        val data = SizeCalculator.gbToBytes(2L)
        val required = SizeCalculator.requiredTotalBytes(sys, data, includeHeadroom = true)
        assertEquals(SizeCalculator.gbToBytes(5L), required)
        assertTrue(SizeCalculator.hasEnoughSpace(SizeCalculator.gbToBytes(6L), sys, data))
        assertFalse(SizeCalculator.hasEnoughSpace(SizeCalculator.gbToBytes(4L), sys, data))
    }

    @Test
    fun `command builder produces valid escaped adb and script commands`() {
        val cfg = DsuCommandBuilder.InstallCommandConfig(
            fileUriOrPath = "/storage/emulated/0/Download/my gsi's/system_raw.gz",
            systemSizeBytes = 2_147_483_648L,
            userdataSizeBytes = 2_147_483_648L,
            enforceFlag = true,
            unmountSdIds = listOf("public:179,65")
        )
        val cmd = DsuCommandBuilder.buildStartInstallCommand(cfg)
        assertTrue(cmd.contains("am start-activity"))
        assertTrue(cmd.contains("com.android.dynsystem/com.android.dynsystem.VerificationActivity"))
        assertTrue(cmd.contains("android.os.image.action.START_INSTALL"))
        assertTrue(cmd.contains("--el KEY_SYSTEM_SIZE 2147483648"))
        assertTrue(cmd.contains("--el KEY_USERDATA_SIZE 2147483648"))
        assertTrue(cmd.contains("'\"'\"'"))

        val script = DsuCommandBuilder.buildInstallScript(cfg)
        assertTrue(script.startsWith("#!/system/bin/sh"))
        assertTrue(script.contains("persist.sys.fflag.override.settings_dynamic_system true"))
        assertTrue(script.contains("sm unmount 'public:179,65'"))
    }

    @Test
    fun `error diagnoser classifies avb selinux and storage errors`() {
        assertEquals("AVB_VERIFY_FAIL", ErrorDiagnoser.diagnose("AVB verification failed for vbmeta").code)
        assertEquals("SELINUX_DENIED", ErrorDiagnoser.diagnose("avc: denied { read } for gsid").code)
        assertEquals("ALLOCATION_LIMIT", ErrorDiagnoser.diagnose("ENOSPC: not enough space for partition").code)
        assertEquals("PARTITION_CREATE_FAIL", ErrorDiagnoser.diagnose("createPartition failed in gsid").code)
    }

    @Test
    fun `diagnostics sanitizer redacts storage paths and emails`() {
        val raw = "Reading /storage/emulated/0/Download/secret.img by user@example.com"
        val sanitized = DiagnosticsExporter.sanitize(raw)
        assertFalse(sanitized.contains("/storage/emulated/0"))
        assertFalse(sanitized.contains("user@example.com"))
    }
}
