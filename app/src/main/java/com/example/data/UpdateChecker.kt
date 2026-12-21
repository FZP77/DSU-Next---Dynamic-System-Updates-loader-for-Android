package com.example.data

import com.example.data.model.UpdateCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

object UpdateChecker {

    private val client = OkHttpClient.Builder().build()

    suspend fun check(url: String, currentVersion: String = "1.0.0"): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            val cleanUrl = url.trim()
            if (!cleanUrl.startsWith("https://")) {
                return@withContext UpdateCheckResult(
                    checking = false,
                    currentVersion = currentVersion,
                    errorMessage = "Release URL must start with https://"
                )
            }
            try {
                val req = Request.Builder()
                    .url(cleanUrl)
                    .header("Accept", "application/vnd.github+json")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext UpdateCheckResult(
                            checking = false,
                            currentVersion = currentVersion,
                            errorMessage = "HTTP ${resp.code}"
                        )
                    }
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val tag = json.optString("tag_name").ifBlank { json.optString("name") }.removePrefix("v").trim()
                    val htmlUrl = json.optString("html_url").takeIf { it.startsWith("https://") }
                    val hasNewer = tag.isNotBlank() && compareSemVer(tag, currentVersion) > 0
                    UpdateCheckResult(
                        checking = false,
                        latestVersion = tag.ifBlank { currentVersion },
                        currentVersion = currentVersion,
                        hasUpdate = hasNewer,
                        releaseUrl = htmlUrl
                    )
                }
            } catch (e: Exception) {
                UpdateCheckResult(
                    checking = false,
                    currentVersion = currentVersion,
                    errorMessage = e.message ?: "Network error"
                )
            }
        }

    internal fun compareSemVer(a: String, b: String): Int {
        val pa = a.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val pb = b.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val maxLen = maxOf(pa.size, pb.size)
        for (i in 0 until maxLen) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }
}
