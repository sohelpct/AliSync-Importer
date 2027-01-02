package com.alisync.importer

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

data class ApiResult(
    val ok: Boolean,
    val message: String,
    val productId: Int = 0,
    val editUrl: String = "",
    val duplicate: Boolean = false,
    val aiQueued: Boolean = false,
    val imageToken: String = "",
    val imageTotal: Int = 0,
    val data: JSONObject? = null
)

data class StepResult(
    val ok: Boolean,
    val finished: Boolean,
    val done: Int = 0,
    val total: Int = 0,
    val copied: Int = 0,
    val failed: Int = 0,
    val message: String = ""
)

class WpClient(
    private val siteUrl: String,
    private val username: String,
    private val appPassword: String
) {
    private fun baseUrl(): String {
        val clean = siteUrl.trim().trimEnd('/')
        val isLocal = clean.startsWith("http://localhost") || clean.startsWith("http://127.0.0.1")
        if (!clean.startsWith("https://", ignoreCase = true) && !isLocal) {
            throw IllegalArgumentException("Site URL must start with https://")
        }
        return clean
    }

    private fun authHeader(): String {
        val raw = "$username:$appPassword"
        val encoded = Base64.encodeToString(raw.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
        return "Basic $encoded"
    }

    private fun readStream(conn: HttpURLConnection): String {
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        if (stream == null) return ""
        BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { br ->
            return br.readText()
        }
    }

    private fun request(method: String, path: String, body: JSONObject? = null, readTimeoutMs: Int = 45000): Pair<Int, String> {
        val url = URL(baseUrl() + path)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20000
            readTimeout = readTimeoutMs
            setRequestProperty("Authorization", authHeader())
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
        }
        try {
            if (body != null) {
                OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { writer ->
                    writer.write(body.toString())
                    writer.flush()
                }
            }
            return conn.responseCode to readStream(conn)
        } finally {
            conn.disconnect()
        }
    }

    private fun stripHtml(raw: String): String {
        return raw
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("</p>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun parseJsonOrNull(raw: String): JSONObject? {
        return try {
            if (raw.trimStart().startsWith("{")) JSONObject(raw) else null
        } catch (_: Exception) {
            null
        }
    }

    fun ping(): ApiResult {
        return try {
            val (code, raw) = request("GET", "/wp-json/wcalx/v1/ping", null, 20000)
            val json = parseJsonOrNull(raw)
            if (code !in 200..299 || json == null) {
                val msg = json?.optString("message")?.let { stripHtml(it) }?.takeIf { it.isNotBlank() }
                    ?: stripHtml(raw).take(220).ifBlank { "HTTP $code: Check URL, username, and Application Password." }
                ApiResult(false, msg)
            } else {
                val name = json.optString("site_name", "WordPress")
                val ver = json.optString("version", "")
                val aiReady = json.optBoolean("ai_ready", false)
                val aiModel = json.optString("ai_model", "")
                val aiEngine = json.optString("ai_engine", "draft-ai-seo")
                val aiLabel = if (aiEngine == "draft-ai-seo") "Draft AI SEO" else aiEngine
                val aiText = if (aiReady) {
                    "$aiLabel ready (${aiModel.ifBlank { json.optString("ai_provider") }})"
                } else {
                    "$aiLabel key missing"
                }
                ApiResult(true, "Connected to $name · plugin v$ver · AliExpress + Amazon · $aiText", data = json)
            }
        } catch (e: Exception) {
            ApiResult(false, e.message ?: "Connection failed")
        }
    }

    fun importDraft(capturedJson: String): ApiResult {
        return try {
            val body = JSONObject(capturedJson).put("chunk_images", true)
            val (code, raw) = request("POST", "/wp-json/wcalx/v1/import", body, 90000)
            val json = parseJsonOrNull(raw)
            if (code !in 200..299 || json == null) {
                val msg = json?.optString("message")?.let { stripHtml(it) }?.takeIf { it.isNotBlank() }
                    ?: stripHtml(raw).take(260).ifBlank { "Import failed (HTTP $code)." }
                ApiResult(false, msg)
            } else {
                ApiResult(
                    ok = json.optBoolean("ok", true),
                    message = stripHtml(json.optString("message", "Imported as Draft.")),
                    productId = json.optInt("product_id", 0),
                    editUrl = json.optString("edit_url", ""),
                    duplicate = json.optBoolean("duplicate", false),
                    aiQueued = json.optBoolean("ai_queued", false),
                    imageToken = json.optString("image_token", ""),
                    imageTotal = json.optInt("image_total", 0),
                    data = json
                )
            }
        } catch (e: Exception) {
            ApiResult(false, e.message ?: "Import failed")
        }
    }

    fun importStep(token: String): StepResult {
        return try {
            val body = JSONObject().put("token", token)
            val (code, raw) = request("POST", "/wp-json/wcalx/v1/import-step", body, 90000)
            val json = parseJsonOrNull(raw)
            if (code !in 200..299 || json == null) {
                val msg = json?.optString("message")?.let { stripHtml(it) }?.takeIf { it.isNotBlank() }
                    ?: stripHtml(raw).take(220).ifBlank { "Image step failed (HTTP $code)." }
                StepResult(ok = false, finished = true, message = msg)
            } else {
                StepResult(
                    ok = json.optBoolean("ok", true),
                    finished = json.optBoolean("finished", true),
                    done = json.optInt("done", 0),
                    total = json.optInt("total", 0),
                    copied = json.optInt("copied", 0),
                    failed = json.optInt("failed", 0),
                    message = stripHtml(json.optString("message", ""))
                )
            }
        } catch (e: Exception) {
            StepResult(ok = false, finished = false, message = e.message ?: "Network error")
        }
    }

    fun triggerAi(productId: Int): ApiResult {
        return try {
            val (code, raw) = request("POST", "/wp-json/wcalx/v1/ai/$productId", JSONObject(), 120000)
            val json = parseJsonOrNull(raw)
            if (code !in 200..299 || json == null) {
                val msg = json?.optString("message")?.let { stripHtml(it) }?.takeIf { it.isNotBlank() }
                    ?: stripHtml(raw).take(220).ifBlank { "AI HTTP $code" }
                ApiResult(false, msg)
            } else {
                ApiResult(
                    ok = json.optBoolean("ok", false),
                    message = stripHtml(json.optString("message", ""))
                )
            }
        } catch (e: Exception) {
            ApiResult(false, e.message ?: "AI request failed")
        }
    }

    fun checkExisting(itemIds: List<String>): Set<String> {
        if (itemIds.isEmpty()) return emptySet()
        return try {
            val arr = JSONArray()
            itemIds.take(200).forEach { arr.put(it) }
            val body = JSONObject().put("item_ids", arr)
            val (code, raw) = request("POST", "/wp-json/wcalx/v1/check-existing", body, 25000)
            val json = parseJsonOrNull(raw) ?: return emptySet()
            if (code !in 200..299) return emptySet()
            val found = json.optJSONArray("existing") ?: return emptySet()
            val out = HashSet<String>()
            for (i in 0 until found.length()) {
                val id = found.optString(i).trim()
                if (id.isNotBlank()) out.add(id)
            }
            out
        } catch (_: Exception) {
            emptySet()
        }
    }

    fun getRobotRules(): JSONArray {
        return try {
            val (code, raw) = request("GET", "/wp-json/wcalx/v1/robot-rules", null, 25000)
            val json = parseJsonOrNull(raw) ?: return JSONArray()
            if (code !in 200..299) return JSONArray()
            json.optJSONArray("rules") ?: JSONArray()
        } catch (_: Exception) {
            JSONArray()
        }
    }

    fun saveRobotRule(
        name: String,
        url: String,
        minSold: Int,
        minRating: Float,
        maxItems: Int,
        delaySec: Int,
        skipFreebies: Boolean
    ): ApiResult {
        return try {
            val body = JSONObject()
                .put("name", name)
                .put("url", url)
                .put("min_sold", minSold)
                .put("min_rating", minRating.toDouble())
                .put("max_items", maxItems)
                .put("delay_sec", delaySec)
                .put("skip_freebies", skipFreebies)
                .put("enabled", true)
            val (code, raw) = request("POST", "/wp-json/wcalx/v1/robot-rules", body, 25000)
            val json = parseJsonOrNull(raw)
            if (code in 200..299 && json != null && json.optBoolean("ok", true)) {
                ApiResult(true, json.optString("message", "Saved to WordPress watchlist."))
            } else {
                val msg = json?.optString("message")?.takeIf { it.isNotBlank() }
                    ?: "Could not save watchlist (HTTP $code)."
                ApiResult(false, msg)
            }
        } catch (e: Exception) {
            ApiResult(false, e.message ?: "Could not save watchlist.")
        }
    }
}
