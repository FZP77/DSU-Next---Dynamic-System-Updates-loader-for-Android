package com.example.data

import android.content.Context
import com.example.core.ChecksumVerifier
import com.example.data.model.DownloadStatus
import com.example.data.model.DownloadTaskState
import com.example.data.model.GsiSourceEntry
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Fetches Google's official DSU Loader manifest (`https://dl.google.com/developers/android/gsi/gsi-src.json`)
 * and supports HTTP Range pause/resume downloading with SHA-256 verification.
 * Community entries are clearly marked UNOFFICIAL.
 */
class GsiDownloadRepository(private val context: Context) {

    companion object {
        const val OFFICIAL_DSU_FEED_URL = "https://dl.google.com/developers/android/gsi/gsi-src.json"
    }

    private val client = OkHttpClient.Builder().build()

    private val _tasks = MutableStateFlow<Map<String, DownloadTaskState>>(emptyMap())
    val tasks: StateFlow<Map<String, DownloadTaskState>> = _tasks.asStateFlow()

    private val activeJobs = mutableMapOf<String, Job>()

    /**
     * Fetches official Google GSI entries from Google's live DSU JSON manifest.
     */
    suspend fun fetchOfficialGoogleFeed(): Result<List<GsiSourceEntry>> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(OFFICIAL_DSU_FEED_URL).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${resp.code} fetching official GSI feed"))
                }
                val body = resp.body?.string().orEmpty()
                val entries = parseGoogleDsuJson(body)
                Result.success(entries)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Curated community reference entries — explicitly labeled UNOFFICIAL.
     * Users can also add/verify custom direct URLs.
     */
    fun getCommunityReferences(): List<GsiSourceEntry> = listOf(
        GsiSourceEntry(
            id = "community_phh_treble",
            name = "PHH Treble / TrebleDroid (GitHub Releases)",
            description = "Community AOSP GSI builds. Requires unlocked bootloader — check your ABI (arm64_bvN / arm64_bgN) carefully.",
            version = "Check Releases",
            cpuAbi = "arm64-v8a",
            url = "https://github.com/TrebleDroid/treble_experimentations/releases",
            isOfficial = false,
            publisher = "TrebleDroid Community"
        ),
        GsiSourceEntry(
            id = "community_lineage_gsi",
            name = "LineageOS GSI (AndyYan / SourceForge)",
            description = "Unofficial community LineageOS GSI port. Verify SHA-256 and ensure your bootloader is unlocked.",
            version = "Check Releases",
            cpuAbi = "arm64-v8a",
            url = "https://sourceforge.net/projects/andyyan-gsi/files/",
            isOfficial = false,
            publisher = "Community Maintainer"
        ),
        GsiSourceEntry(
            id = "community_evolution_x",
            name = "Evolution X GSI (Ponydroid / Community)",
            description = "Custom ROM GSI maintained by the community. Bootloader unlock mandatory; unofficial signature.",
            version = "Check Releases",
            cpuAbi = "arm64-v8a",
            url = "https://github.com/mytja/treble_evo/releases",
            isOfficial = false,
            publisher = "Community Maintainer"
        )
    )

    internal fun parseGoogleDsuJson(jsonText: String): List<GsiSourceEntry> {
        val result = mutableListOf<GsiSourceEntry>()
        val root = JSONObject(jsonText)
        val images = root.optJSONArray("images") ?: return result
        for (i in 0 until images.length()) {
            val obj = images.optJSONObject(i) ?: continue
            val name = obj.optString("name", "Google GSI")
            val details = obj.optString("details", "")
            val cpuAbi = obj.optString("cpu_abi", "")
            val uri = obj.optString("uri", "")
            val osVersion = obj.optString("os_version", "")
            val sha = obj.optString("sha256", "").takeIf { it.isNotBlank() }
            val size = obj.optLong("size", 0L).takeIf { it > 0L }
            if (uri.startsWith("https://")) {
                result.add(
                    GsiSourceEntry(
                        id = "google_${i}_${cpuAbi}_$osVersion",
                        name = name,
                        description = details.ifBlank { "Official Google-signed Dynamic System Update GSI" },
                        version = osVersion.ifBlank { "GSI" },
                        cpuAbi = cpuAbi.ifBlank { "arm64-v8a" },
                        url = uri,
                        sha256 = sha,
                        sizeBytes = size,
                        isOfficial = true,
                        publisher = "Google LLC",
                        osVersionCode = osVersion
                    )
                )
            }
        }
        return result
    }

    suspend fun downloadWithResume(entry: GsiSourceEntry) = withContext(Dispatchers.IO) {
        val downloadsDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "gsi_downloads").apply { mkdirs() }
        val safeName = entry.url.substringAfterLast('/').substringBefore('?').ifBlank { "${entry.id}.zip" }
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val destFile = File(downloadsDir, safeName)
        val partFile = File(downloadsDir, "$safeName.part")
        val existingBytes = if (partFile.exists()) partFile.length() else 0L

        _tasks.update { map ->
            map + (entry.id to DownloadTaskState(
                entryId = entry.id,
                fileName = safeName,
                status = DownloadStatus.DOWNLOADING,
                bytesDownloaded = existingBytes,
                totalBytes = entry.sizeBytes ?: 0L
            ))
        }

        try {
            val reqBuilder = Request.Builder().url(entry.url)
            if (existingBytes > 0L) {
                reqBuilder.addHeader("Range", "bytes=$existingBytes-")
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 206) {
                    throw IllegalStateException("Server returned HTTP ${resp.code}")
                }
                val isResumed = resp.code == 206
                val contentLength = resp.body?.contentLength()?.takeIf { it > 0L } ?: 0L
                val totalExpected = if (isResumed) existingBytes + contentLength else contentLength

                val bodyStream = resp.body?.byteStream() ?: throw IllegalStateException("Empty response body")
                val writeOffset = if (isResumed) existingBytes else 0L
                var written = writeOffset
                var lastEmit = 0L
                val startedAt = System.currentTimeMillis()
                val buf = ByteArray(256 * 1024)

                RandomAccessFile(partFile, "rw").use { raf ->
                    if (!isResumed) raf.setLength(0L)
                    raf.seek(writeOffset)
                    bodyStream.use { input ->
                        while (true) {
                            val currentStatus = _tasks.value[entry.id]?.status
                            if (currentStatus == DownloadStatus.PAUSED) {
                                return@withContext
                            }
                            val r = input.read(buf)
                            if (r <= 0) break
                            raf.write(buf, 0, r)
                            written += r
                            val now = System.currentTimeMillis()
                            if (now - lastEmit > 160L) {
                                lastEmit = now
                                val elapsedSec = ((now - startedAt) / 1000L).coerceAtLeast(1L)
                                val speed = (written - writeOffset) / elapsedSec
                                _tasks.update { map ->
                                    map + (entry.id to DownloadTaskState(
                                        entryId = entry.id,
                                        fileName = safeName,
                                        status = DownloadStatus.DOWNLOADING,
                                        bytesDownloaded = written,
                                        totalBytes = if (totalExpected > 0L) totalExpected else (entry.sizeBytes ?: 0L),
                                        speedBytesPerSec = speed
                                    ))
                                }
                            }
                        }
                    }
                }

                if (destFile.exists()) destFile.delete()
                partFile.renameTo(destFile)

                val actualSha = ChecksumVerifier.computeSha256(FileInputStream(destFile), destFile.length())
                val shaMatch = entry.sha256?.let { ChecksumVerifier.matches(actualSha, it) }

                _tasks.update { map ->
                    map + (entry.id to DownloadTaskState(
                        entryId = entry.id,
                        fileName = safeName,
                        status = DownloadStatus.COMPLETED,
                        bytesDownloaded = destFile.length(),
                        totalBytes = destFile.length(),
                        savedFilePath = destFile.absolutePath,
                        sha256Actual = actualSha,
                        sha256Match = shaMatch
                    ))
                }
            }
        } catch (ce: CancellationException) {
            _tasks.update { map ->
                val cur = map[entry.id] ?: DownloadTaskState(entry.id, safeName)
                map + (entry.id to cur.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L))
            }
            throw ce
        } catch (e: Exception) {
            _tasks.update { map ->
                val cur = map[entry.id] ?: DownloadTaskState(entry.id, safeName)
                map + (entry.id to cur.copy(
                    status = DownloadStatus.FAILED,
                    speedBytesPerSec = 0L,
                    errorMessage = e.message ?: "Download failed"
                ))
            }
        }
    }

    fun pauseDownload(entryId: String) {
        activeJobs[entryId]?.cancel()
        activeJobs.remove(entryId)
        _tasks.update { map ->
            val cur = map[entryId] ?: return@update map
            map + (entryId to cur.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L))
        }
    }

    fun registerJob(entryId: String, job: Job) {
        activeJobs[entryId] = job
    }
}
