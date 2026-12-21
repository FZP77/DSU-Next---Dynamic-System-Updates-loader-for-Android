package com.example.installer

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.core.ImageInspector
import com.example.data.model.ImageFormat
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.tukaani.xz.XZInputStream

/**
 * Streams, extracts, unsparses, and compresses GSI files via SAF with progress & Zip-Slip safety.
 */
object ArchiveProcessor {

    private const val IO_BUFFER = 512 * 1024 // 512 KiB
    private const val SPARSE_CHUNK_RAW: Short = 0xCAC1.toShort()
    private const val SPARSE_CHUNK_FILL: Short = 0xCAC2.toShort()
    private const val SPARSE_CHUNK_DONT_CARE: Short = 0xCAC3.toShort()
    private const val SPARSE_CHUNK_CRC32: Short = 0xCAC4.toShort()
    private val SPARSE_MAGIC = byteArrayOf(0x3A, 0xFF.toByte(), 0x26, 0xED.toByte())

    data class PreparedImage(
        val file: File,
        val rawSystemSizeBytes: Long,
        val isGzipped: Boolean,
        val exportedSafUri: Uri? = null
    )

    suspend fun extractToFile(
        context: Context,
        sourceUri: Uri,
        sourceFormat: ImageFormat,
        sourceSizeBytes: Long,
        destFile: File,
        zipEntryHint: String? = null,
        onProgress: (processed: Long, total: Long, fraction: Float) -> Unit
    ): Long {
        destFile.parentFile?.mkdirs()
        if (destFile.exists()) destFile.delete()

        return when (sourceFormat) {
            ImageFormat.GZIP -> {
                context.contentResolver.openInputStream(sourceUri)!!.use { raw ->
                    GZIPInputStream(BufferedInputStream(raw, IO_BUFFER), IO_BUFFER).use { gz ->
                        copyWithProgress(gz, FileOutputStream(destFile), sourceSizeBytes * 2L, onProgress)
                    }
                }
            }

            ImageFormat.XZ -> {
                context.contentResolver.openInputStream(sourceUri)!!.use { raw ->
                    XZInputStream(BufferedInputStream(raw, IO_BUFFER)).use { xz ->
                        copyWithProgress(xz, FileOutputStream(destFile), sourceSizeBytes * 3L, onProgress)
                    }
                }
            }

            ImageFormat.ZIP_DSU -> {
                var extractedBytes = 0L
                context.contentResolver.openInputStream(sourceUri)!!.use { raw ->
                    ZipInputStream(BufferedInputStream(raw, IO_BUFFER)).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            currentCoroutineContext().ensureActive()
                            // Zip-Slip path sanitization
                            val cleanName = entry.name.replace('\\', '/')
                            if (cleanName.contains("..")) {
                                entry = zis.nextEntry
                                continue
                            }
                            val matches = if (zipEntryHint != null) {
                                entry.name == zipEntryHint
                            } else {
                                ImageInspector.findDsuEntryInZip(listOf(entry.name)) != null
                            }
                            if (!entry.isDirectory && matches) {
                                val expected = if (entry.size > 0L) entry.size else sourceSizeBytes * 2L
                                extractedBytes = copyWithProgress(zis, FileOutputStream(destFile), expected, onProgress)
                                break
                            }
                            entry = zis.nextEntry
                        }
                    }
                }
                if (extractedBytes <= 0L) {
                    throw IllegalStateException("No valid system image found inside ZIP archive")
                }
                extractedBytes
            }

            else -> {
                context.contentResolver.openInputStream(sourceUri)!!.use { raw ->
                    copyWithProgress(BufferedInputStream(raw, IO_BUFFER), FileOutputStream(destFile), sourceSizeBytes, onProgress)
                }
            }
        }
    }

    /**
     * Checks if [file] starts with Android sparse magic and converts it to raw ext4/EROFS image.
     * Returns the raw byte count written.
     */
    suspend fun unsparseIfNeeded(
        sourceFile: File,
        destRawFile: File,
        onProgress: (processed: Long, total: Long, fraction: Float) -> Unit
    ): Pair<File, Long> {
        val magic = ByteArray(4)
        FileInputStream(sourceFile).use { fis ->
            val r = fis.read(magic)
            if (r < 4 || !magic.contentEquals(SPARSE_MAGIC)) {
                return sourceFile to sourceFile.length()
            }
        }

        destRawFile.parentFile?.mkdirs()
        if (destRawFile.exists()) destRawFile.delete()

        FileInputStream(sourceFile).use { fis ->
            val input = BufferedInputStream(fis, IO_BUFFER)
            val fileHeader = ByteArray(28)
            readFully(input, fileHeader)
            val bb = ByteBuffer.wrap(fileHeader).order(ByteOrder.LITTLE_ENDIAN)
            bb.position(8)
            val fileHeaderSize = bb.short.toInt() and 0xFFFF
            val chunkHeaderSize = bb.short.toInt() and 0xFFFF
            val blockSize = bb.int.toLong() and 0xFFFFFFFFL
            val totalBlocks = bb.int.toLong() and 0xFFFFFFFFL
            val totalChunks = bb.int
            val expectedTotalBytes = blockSize * totalBlocks

            if (fileHeaderSize > 28) {
                skipFully(input, (fileHeaderSize - 28).toLong())
            }

            val zeroBlock = ByteArray(blockSize.coerceAtMost(IO_BUFFER.toLong()).toInt())
            val chunkHdr = ByteArray(chunkHeaderSize.coerceAtLeast(12))
            val copyBuf = ByteArray(IO_BUFFER)
            var written = 0L
            var lastEmit = 0L

            BufferedOutputStream(FileOutputStream(destRawFile), IO_BUFFER).use { out ->
                for (i in 0 until totalChunks) {
                    currentCoroutineContext().ensureActive()
                    readFully(input, chunkHdr)
                    val cb = ByteBuffer.wrap(chunkHdr).order(ByteOrder.LITTLE_ENDIAN)
                    val chunkType = cb.short
                    cb.short // reserved
                    val chunkBlocks = cb.int.toLong() and 0xFFFFFFFFL
                    val chunkTotalBytes = cb.int.toLong() and 0xFFFFFFFFL
                    val outputBytes = chunkBlocks * blockSize
                    val dataBytes = (chunkTotalBytes - chunkHeaderSize).coerceAtLeast(0L)

                    when (chunkType) {
                        SPARSE_CHUNK_RAW -> {
                            var rem = dataBytes
                            while (rem > 0L) {
                                currentCoroutineContext().ensureActive()
                                val toRead = minOf(rem, copyBuf.size.toLong()).toInt()
                                val r = input.read(copyBuf, 0, toRead)
                                if (r <= 0) break
                                out.write(copyBuf, 0, r)
                                rem -= r
                                written += r
                            }
                        }
                        SPARSE_CHUNK_FILL -> {
                            val fillWord = ByteArray(4)
                            readFully(input, fillWord)
                            if (dataBytes > 4L) skipFully(input, dataBytes - 4L)
                            val fillBuf = ByteArray(zeroBlock.size)
                            for (idx in fillBuf.indices) fillBuf[idx] = fillWord[idx % 4]
                            var rem = outputBytes
                            while (rem > 0L) {
                                currentCoroutineContext().ensureActive()
                                val chunk = minOf(rem, fillBuf.size.toLong()).toInt()
                                out.write(fillBuf, 0, chunk)
                                rem -= chunk
                                written += chunk
                            }
                        }
                        SPARSE_CHUNK_DONT_CARE -> {
                            if (dataBytes > 0L) skipFully(input, dataBytes)
                            var rem = outputBytes
                            while (rem > 0L) {
                                currentCoroutineContext().ensureActive()
                                val chunk = minOf(rem, zeroBlock.size.toLong()).toInt()
                                out.write(zeroBlock, 0, chunk)
                                rem -= chunk
                                written += chunk
                            }
                        }
                        SPARSE_CHUNK_CRC32 -> {
                            if (dataBytes > 0L) skipFully(input, dataBytes)
                        }
                        else -> throw IllegalStateException("Unknown Android sparse chunk type: 0x${chunkType.toInt().and(0xFFFF).toString(16)}")
                    }

                    val now = System.currentTimeMillis()
                    if (now - lastEmit > 150L || i == totalChunks - 1) {
                        lastEmit = now
                        val frac = if (expectedTotalBytes > 0L) (written.toFloat() / expectedTotalBytes).coerceIn(0f, 1f) else 0f
                        onProgress(written, expectedTotalBytes, frac)
                    }
                }
            }
            return destRawFile to written
        }
    }

    suspend fun compressToGzip(
        rawFile: File,
        destGzFile: File,
        onProgress: (processed: Long, total: Long, fraction: Float) -> Unit
    ): Long {
        destGzFile.parentFile?.mkdirs()
        if (destGzFile.exists()) destGzFile.delete()
        val total = rawFile.length()
        val buf = ByteArray(IO_BUFFER)
        var readTotal = 0L
        var lastEmit = 0L

        BufferedInputStream(FileInputStream(rawFile), IO_BUFFER).use { input ->
            GZIPOutputStream(BufferedOutputStream(FileOutputStream(destGzFile), IO_BUFFER), IO_BUFFER).use { gzOut ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val r = input.read(buf)
                    if (r <= 0) break
                    gzOut.write(buf, 0, r)
                    readTotal += r
                    val now = System.currentTimeMillis()
                    if (now - lastEmit > 150L || readTotal == total) {
                        lastEmit = now
                        val frac = if (total > 0L) (readTotal.toFloat() / total).coerceIn(0f, 1f) else 0f
                        onProgress(readTotal, total, frac)
                    }
                }
            }
        }
        return destGzFile.length()
    }

    fun writeTextFileToSafFolder(
        context: Context,
        treeUri: Uri,
        displayName: String,
        mimeType: String,
        content: String
    ): Uri? {
        return try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            val fileUri = DocumentsContract.createDocument(context.contentResolver, parentDocUri, mimeType, displayName)
                ?: return null
            context.contentResolver.openOutputStream(fileUri, "wt")?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
            }
            fileUri
        } catch (_: Exception) {
            null
        }
    }

    fun copyFileToSafFolder(
        context: Context,
        treeUri: Uri,
        displayName: String,
        mimeType: String,
        sourceFile: File
    ): Uri? {
        return try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            val fileUri = DocumentsContract.createDocument(context.contentResolver, parentDocUri, mimeType, displayName)
                ?: return null
            context.contentResolver.openOutputStream(fileUri, "wt")?.use { out ->
                FileInputStream(sourceFile).use { input -> input.copyTo(out, IO_BUFFER) }
            }
            fileUri
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun copyWithProgress(
        input: InputStream,
        output: OutputStream,
        expectedTotalBytes: Long,
        onProgress: (processed: Long, total: Long, fraction: Float) -> Unit
    ): Long {
        val buf = ByteArray(IO_BUFFER)
        var total = 0L
        var lastEmit = 0L
        BufferedOutputStream(output, IO_BUFFER).use { bos ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val r = input.read(buf)
                if (r <= 0) break
                bos.write(buf, 0, r)
                total += r
                val now = System.currentTimeMillis()
                if (now - lastEmit > 150L) {
                    lastEmit = now
                    val frac = if (expectedTotalBytes > 0L) (total.toFloat() / expectedTotalBytes).coerceIn(0f, 0.99f) else 0f
                    onProgress(total, expectedTotalBytes, frac)
                }
            }
        }
        onProgress(total, total, 1f)
        return total
    }

    private fun readFully(input: InputStream, target: ByteArray) {
        var offset = 0
        while (offset < target.size) {
            val r = input.read(target, offset, target.size - offset)
            if (r <= 0) throw IllegalStateException("Unexpected EOF while reading sparse image")
            offset += r
        }
    }

    private fun skipFully(input: InputStream, bytes: Long) {
        var rem = bytes
        while (rem > 0L) {
            val s = input.skip(rem)
            if (s > 0L) {
                rem -= s
            } else {
                if (input.read() < 0) break
                rem -= 1L
            }
        }
    }
}
