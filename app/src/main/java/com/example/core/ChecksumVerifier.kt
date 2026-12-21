package com.example.core

import java.io.InputStream
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

object ChecksumVerifier {

    suspend fun computeSha256(
        inputStream: InputStream,
        totalBytes: Long,
        onProgress: (processedBytes: Long, fraction: Float) -> Unit = { _, _ -> }
    ): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(1024 * 1024) // 1 MiB buffer
        var totalRead = 0L
        var lastEmit = 0L

        inputStream.use { stream ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = stream.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
                totalRead += read
                val now = System.currentTimeMillis()
                if (now - lastEmit > 120L || read < buffer.size) {
                    lastEmit = now
                    val fraction = if (totalBytes > 0L) (totalRead.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
                    onProgress(totalRead, fraction)
                }
            }
        }

        val finalFraction = if (totalBytes > 0L) 1f else 1f
        onProgress(totalRead, finalFraction)
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun matches(actual: String?, expected: String?): Boolean {
        val a = actual?.trim()?.lowercase().orEmpty()
        val e = expected?.trim()?.lowercase().orEmpty()
        return a.isNotEmpty() && e.isNotEmpty() && a == e
    }
}
