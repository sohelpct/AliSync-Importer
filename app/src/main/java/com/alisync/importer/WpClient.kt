package com.alisync.importer

import android.util.Base64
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
    val data: JSONObject? = null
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

    fun ping(): ApiResult {
        return try {
            val (code, raw) = request("GET", "/wp-json/wcalx/v1/ping", null, 20000)
            val json = if (raw.isNotBlank()) JSONObject(raw) else JSONObject()
            if (code !in 200..299) {
                val msg = json.optString("message", "HTTP $code: Check URL, username, and Application Password.")
                ApiResult(false, msg)
            } else {
                val name = json.optString("site_name", "WordPress")
                val ver = json.optString("version", "")
                val aiReady = json.optBoolean("ai_ready", false)
                val aiSrc = json.optString("ai_source", "none")
                val aiText = if (aiReady) {
                    "AI ready (${json.optString("ai_provider")}/${json.optString("ai_model")}, $aiSrc key)"
                } else {
                    "AI key missing"
                }
                ApiResult(true, "Connected to $name · plugin v$ver · $aiText", data = json)
            }
        } catch (e: Exception) {
            ApiResult(false, e.message ?: "Connection failed")
        }
    }

    fun importDraft(capturedJson: String): ApiResult {
        return try {
            val body = JSONObject(capturedJson)
            val (code, raw) = request("POST", "/wp-json/wcalx/v1/import", body, 180000)
            val json = if (raw.isNotBlank()) JSONObject(raw) else JSONObject()
            if (code !in 200..299) {
                val msg = json.optString("message", "Import failed (HTTP $code).")
                ApiResult(false, msg)
            } else {
                ApiResult(
                    ok = json.optBoolean("ok", true),
                    message = json.optString("message", "Imported as Draft."),
                    productId = json.optInt("product_id", 0),
                    editUrl = json.optString("edit_url", ""),
                    duplicate = json.optBoolean("duplicate", false),
                    aiQueued = json.optBoolean("ai_queued", false),
                    data = json
                )
            }
        } catch (e: Exception) {
            ApiResult(false, e.message ?: "Import failed")
        }
    }

    fun triggerAi(productId: Int): ApiResult {
        return try {
            val (code, raw) = request("POST", "/wp-json/wcalx/v1/ai/$productId", JSONObject(), 120000)
            val json = if (raw.isNotBlank()) JSONObject(raw) else JSONObject()
            if (code !in 200..299) {
                ApiResult(false, json.optString("message", "AI HTTP $code"))
            } else {
                ApiResult(
                    ok = json.optBoolean("ok", false),
                    message = json.optString("message", "")
                )
            }
        } catch (e: Exception) {
            ApiResult(false, e.message ?: "AI request failed")
        }
    }
}
