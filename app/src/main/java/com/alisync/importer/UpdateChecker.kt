package com.alisync.importer

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

data class UpdateInfo(
    val versionCode: Int,
    val title: String,
    val notes: String,
    val downloadUrl: String,
    val useApiAsset: Boolean
)

data class UpdateCheckResult(
    val ok: Boolean,
    val updateAvailable: Boolean = false,
    val message: String,
    val info: UpdateInfo? = null
)

object UpdateChecker {

    private fun isAllowedGithubUrl(rawUrl: String): Boolean {
        return try {
            val uri = Uri.parse(rawUrl)
            if (!"https".equals(uri.scheme, ignoreCase = true)) return false
            val host = uri.host?.lowercase().orEmpty()
            host == "github.com" ||
                host == "api.github.com" ||
                host.endsWith(".githubusercontent.com")
        } catch (_: Exception) {
            false
        }
    }

    private fun sanitizeRepo(raw: String): String {
        return raw.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removeSuffix(".git")
            .trim('/')
    }

    private fun parseBuildCode(tag: String): Int {
        val buildMatch = Regex("(?:-b|build-?|\\+)(\\d+)$", RegexOption.IGNORE_CASE).find(tag.trim())
        if (buildMatch != null) return buildMatch.groupValues[1].toIntOrNull() ?: 0
        val trailing = Regex("(\\d+)$").find(tag.trim())
        return trailing?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    fun checkForUpdate(rawRepo: String, currentCode: Int, githubToken: String): UpdateCheckResult {
        val repo = sanitizeRepo(rawRepo)
        if (!Regex("^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$").matches(repo)) {
            return UpdateCheckResult(false, message = "Enter GitHub repo as owner/name.")
        }
        val apiUrl = "https://api.github.com/repos/$repo/releases/latest"
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 20000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", "AliSync-Android/$currentCode")
                if (githubToken.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $githubToken")
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let { BufferedReader(InputStreamReader(it, StandardCharsets.UTF_8)).use { br -> br.readText() } }.orEmpty()
            if (code == 404) {
                return UpdateCheckResult(
                    false,
                    message = if (githubToken.isBlank()) {
                        "No public release found yet. If this repo is private, add a GitHub token above."
                    } else {
                        "No release found in $repo yet."
                    }
                )
            }
            if (code !in 200..299) {
                return UpdateCheckResult(false, message = "Update check failed (HTTP $code).")
            }

            val json = JSONObject(body)
            val tag = json.optString("tag_name")
            val remoteCode = parseBuildCode(tag)
            val title = json.optString("name").ifBlank { tag.ifBlank { "New version" } }
            val notes = json.optString("body").trim().take(500)
            val assets = json.optJSONArray("assets")
            var downloadUrl = ""
            var useApiAsset = false
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val name = a.optString("name")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        if (githubToken.isNotBlank() && a.optString("url").isNotBlank()) {
                            downloadUrl = a.optString("url")
                            useApiAsset = true
                        } else {
                            downloadUrl = a.optString("browser_download_url")
                            useApiAsset = false
                        }
                        break
                    }
                }
            }
            if (downloadUrl.isBlank() || !isAllowedGithubUrl(downloadUrl)) {
                return UpdateCheckResult(false, message = "Release found, but no valid APK download URL.")
            }
            if (remoteCode > currentCode) {
                UpdateCheckResult(
                    ok = true,
                    updateAvailable = true,
                    message = "Update available: $title",
                    info = UpdateInfo(remoteCode, title, notes, downloadUrl, useApiAsset)
                )
            } else {
                UpdateCheckResult(
                    ok = true,
                    updateAvailable = false,
                    message = "You're up to date (build $currentCode)."
                )
            }
        } catch (e: Exception) {
            UpdateCheckResult(false, message = e.message ?: "Could not check for updates.")
        } finally {
            conn?.disconnect()
        }
    }

    fun downloadApk(
        context: Context,
        info: UpdateInfo,
        githubToken: String,
        onProgress: (Int) -> Unit
    ): File {
        var currentUrl = info.downloadUrl
        var redirects = 0
        while (redirects < 6) {
            if (!isAllowedGithubUrl(currentUrl)) {
                throw SecurityException("Blocked non-GitHub update URL.")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = 20000
                readTimeout = 60000
                setRequestProperty("User-Agent", "AliSync-Android")
                val host = URL(currentUrl).host.lowercase()
                if (host == "api.github.com") {
                    setRequestProperty("Accept", "application/octet-stream")
                    if (githubToken.isNotBlank() && info.useApiAsset) {
                        setRequestProperty("Authorization", "Bearer $githubToken")
                    }
                }
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val next = conn.getHeaderField("Location").orEmpty()
                conn.disconnect()
                if (next.isBlank()) throw IllegalStateException("Redirect missing Location header.")
                currentUrl = next
                redirects++
                continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw IllegalStateException("Download failed (HTTP $code).")
            }

            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            val outFile = File(dir, "alisync-update.apk")
            if (outFile.exists()) outFile.delete()
            val total = conn.contentLengthLong
            var done = 0L
            var lastPct = -1
            conn.inputStream.use { input ->
                FileOutputStream(outFile).use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val pct = ((done * 100L) / total).toInt().coerceIn(0, 100)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                    output.flush()
                }
            }
            conn.disconnect()
            if (outFile.length() < 102400L) {
                throw IllegalStateException("Downloaded APK is incomplete.")
            }
            return outFile
        }
        throw IllegalStateException("Too many redirects while downloading update.")
    }

    /** Returns true if installer opened, false if user must allow unknown-app installs first. */
    fun installApk(context: Context, apkFile: File): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(permIntent)
            return false
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }
}
