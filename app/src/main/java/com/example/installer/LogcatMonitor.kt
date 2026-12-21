package com.example.installer

import java.io.BufferedReader
import java.io.InputStreamReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * Reads live logcat filtered for DSU/gsid tags (or full logcat when Developer option is active).
 */
object LogcatMonitor {

    private val DSU_TAGS = setOf(
        "DynamicSystemService",
        "VerificationActivity",
        "DynamicSystemInstallationService",
        "gsid",
        "DSUInstaller",
        "liblp",
        "avb"
    )

    suspend fun streamLogcat(
        fullLogcat: Boolean,
        onLine: (level: String, tag: String, msg: String, isDsu: Boolean) -> Unit
    ) = withContext(Dispatchers.IO) {
        val cmd = if (fullLogcat) {
            arrayOf("logcat", "-v", "brief", "-T", "50")
        } else {
            arrayOf(
                "logcat", "-v", "brief", "-T", "50",
                "DynamicSystemService:V",
                "VerificationActivity:V",
                "DynamicSystemInstallationService:V",
                "gsid:V",
                "liblp:W",
                "*:S"
            )
        }

        var process: Process? = null
        try {
            process = ProcessBuilder(*cmd).redirectErrorStream(true).start()
            BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                while (isActive) {
                    val line = reader.readLine() ?: break
                    val parsed = parseBriefLine(line)
                    val isDsu = DSU_TAGS.any { parsed.second.contains(it, ignoreCase = true) } ||
                        parsed.third.contains("dynamic_system", true) ||
                        parsed.third.contains("gsid", true) ||
                        parsed.third.contains("dsu", true)
                    onLine(parsed.first, parsed.second, parsed.third, isDsu)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            onLine("W", "LogcatMonitor", "Unable to read logcat (${e.message}). Grant READ_LOGS in Shizuku/ADB mode.", true)
        } finally {
            try { process?.destroy() } catch (_: Exception) {}
        }
    }

    private fun parseBriefLine(line: String): Triple<String, String, String> {
        // Format: D/Tag(1234): message
        val slash = line.indexOf('/')
        val colon = line.indexOf(':')
        if (slash == 1 && colon > slash) {
            val level = line.substring(0, 1)
            val rawTag = line.substring(2, colon)
            val tag = rawTag.substringBefore('(').trim()
            val msg = line.substring(colon + 1).trim()
            return Triple(level, tag, msg)
        }
        return Triple("I", "logcat", line)
    }
}
