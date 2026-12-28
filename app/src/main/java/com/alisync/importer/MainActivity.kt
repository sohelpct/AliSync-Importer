package com.alisync.importer

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var webView: WebView
    private lateinit var txtTitle: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var fabImport: ExtendedFloatingActionButton
    private lateinit var statusCard: MaterialCardView
    private lateinit var txtStatus: TextView
    private lateinit var btnOpenDraft: MaterialButton

    private val executor = Executors.newSingleThreadExecutor()
    private val captureArmed = AtomicBoolean(false)
    private var isImporting = false
    private var lastEditUrl = ""
    @Volatile
    private var lastPageTitle = ""

    private val productRegex = Regex("^/(?:item|i)/\\d{6,20}", RegexOption.IGNORE_CASE)
    private val aliHostRegex = Regex("(^|\\.)aliexpress\\.(com|us|ru|fr|es|it|de|nl|pl|pt|com\\.br|co\\.kr|co\\.jp)$", RegexOption.IGNORE_CASE)

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.WHITE, Color.WHITE),
            navigationBarStyle = SystemBarStyle.light(Color.WHITE, Color.WHITE)
        )
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        prefs = Prefs(this)
        val mainContent = findViewById<View>(R.id.mainContent)
        val topBar = findViewById<View>(R.id.topBar)
        webView = findViewById(R.id.webView)
        txtTitle = findViewById(R.id.txtTitle)
        progressBar = findViewById(R.id.progressBar)
        fabImport = findViewById(R.id.fabImport)
        statusCard = findViewById(R.id.statusCard)
        txtStatus = findViewById(R.id.txtStatus)
        btnOpenDraft = findViewById(R.id.btnOpenDraft)

        applySystemBarInsets(mainContent, topBar)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            if (webView.canGoBack()) webView.goBack() else finish()
        }
        findViewById<ImageButton>(R.id.btnRefresh).setOnClickListener { webView.reload() }
        findViewById<ImageButton>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnDismissStatus).setOnClickListener {
            statusCard.visibility = View.GONE
        }
        btnOpenDraft.setOnClickListener {
            if (lastEditUrl.startsWith("https://", ignoreCase = true)) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(lastEditUrl)))
            }
        }
        fabImport.setOnClickListener { onImportClicked() }

        setupWebView()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack() else finish()
            }
        })

        if (!prefs.isConfigured()) {
            showStatus("Tap the gear icon to enter your WordPress username & Application Password.", isError = false, editUrl = "")
        }

        webView.loadUrl("https://m.aliexpress.com/")

        if (prefs.autoCheckUpdates) {
            checkUpdatesQuietly()
        }
    }

    private fun checkUpdatesQuietly() {
        val repo = prefs.githubRepo
        val token = prefs.githubToken
        executor.execute {
            val res = UpdateChecker.checkForUpdate(repo, BuildConfig.VERSION_CODE, token)
            val info = res.info
            if (res.ok && res.updateAvailable && info != null) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    promptUpdateDialog(info, token)
                }
            }
        }
    }

    private fun promptUpdateDialog(info: UpdateInfo, token: String) {
        val msg = buildString {
            append("A newer version is ready to install (build ${info.versionCode}).")
            if (info.notes.isNotBlank()) {
                append("\n\n")
                append(info.notes)
            }
        }
        AlertDialog.Builder(this)
            .setTitle(info.title)
            .setMessage(msg)
            .setPositiveButton("Update now") { _, _ -> startUpdateDownload(info, token) }
            .setNegativeButton("Later", null)
            .show()
    }

    private fun startUpdateDownload(info: UpdateInfo, token: String) {
        showStatus("Downloading update... 0%", isError = false, editUrl = "")
        executor.execute {
            try {
                val apk = UpdateChecker.downloadApk(this, info, token) { pct ->
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        showStatus("Downloading update... $pct%", isError = false, editUrl = "")
                    }
                }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    val started = UpdateChecker.installApk(this, apk)
                    if (started) {
                        showStatus("Update ready — confirm install on screen.", isError = false, editUrl = "")
                    } else {
                        showStatus("Allow 'Install unknown apps' for AliSync, then tap Check for update in Settings.", isError = false, editUrl = "")
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    showStatus("Update download failed: ${e.message}", isError = true, editUrl = "")
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            allowUniversalAccessFromFileURLs = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            userAgentString = userAgentString.replace("; wv", "")
        }

        webView.addJavascriptInterface(Bridge(), "AndroidBridge")

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressBar.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                progressBar.progress = newProgress
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                txtTitle.text = title?.takeIf { it.isNotBlank() } ?: "AliExpress"
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase().orEmpty()
                if (scheme == "https" || scheme == "http") {
                    if (scheme == "http") {
                        view?.loadUrl(uri.buildUpon().scheme("https").build().toString())
                        return true
                    }
                    return false
                }
                // Block non-http app schemes cleanly so AliExpress doesn't kick user out of the browser.
                return true
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                updateFabVisibility(url)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                updateFabVisibility(url)
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                updateFabVisibility(url)
            }
        }
    }

    private fun isProductUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = Uri.parse(url)
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path.orEmpty()
        return aliHostRegex.containsMatchIn(host) && productRegex.containsMatchIn(path)
    }

    private fun updateFabVisibility(url: String?) {
        runOnUiThread {
            if (isProductUrl(url)) {
                fabImport.visibility = View.VISIBLE
            } else if (!isImporting) {
                fabImport.visibility = View.GONE
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun applySystemBarInsets(mainContent: View, topBar: View) {
        val baseTopBarHeight = topBar.layoutParams.height
        val root = findViewById<View>(R.id.rootContainer)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, windowInsets ->
            val bars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            topBar.setPadding(dp(6), bars.top, dp(6), 0)
            topBar.layoutParams = topBar.layoutParams.apply {
                height = baseTopBarHeight + bars.top
            }
            mainContent.setPadding(bars.left, 0, bars.right, bars.bottom)

            (fabImport.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.bottomMargin = dp(68) + bars.bottom
                lp.marginEnd = dp(16) + bars.right
                fabImport.layoutParams = lp
            }
            (statusCard.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.bottomMargin = dp(128) + bars.bottom
                lp.marginStart = dp(12) + bars.left
                lp.marginEnd = dp(12) + bars.right
                statusCard.layoutParams = lp
            }
            windowInsets
        }
        ViewCompat.requestApplyInsets(root)
    }

    private fun cleanFallbackTitle(raw: String?): String {
        var t = raw.orEmpty().replace(Regex("\\s+"), " ").trim()
        t = t.replace(Regex("\\s*[-|]\\s*AliExpress(?:\\s+\\d+)?\\s*$", RegexOption.IGNORE_CASE), "").trim()
        if (t.length < 4 || t.equals("AliExpress", ignoreCase = true)) return ""
        return t
    }

    private fun injectFallbackTitle(rawJson: String, fallbackTitle: String): String {
        if (fallbackTitle.isBlank()) return rawJson
        return try {
            val root = JSONObject(rawJson)
            val payload = root.optJSONObject("payload") ?: return rawJson
            if (payload.optString("title").isNotBlank()) return rawJson
            payload.put("title", fallbackTitle)
            root.put("payload", payload)
            val html = root.optString("html")
            if (html.isNotBlank() && html.contains("id=\"wcalx-captured\"")) {
                val safe = payload.toString().replace("</", "<\\/")
                val updated = html.replace(
                    Regex("(<script id=\"wcalx-captured\" type=\"application/json\">)[\\s\\S]*?(</script>)")
                ) { mr -> mr.groupValues[1] + safe + mr.groupValues[2] }
                root.put("html", updated)
            }
            root.toString()
        } catch (_: Exception) {
            rawJson
        }
    }

    private fun onImportClicked() {
        if (isImporting) return
        if (!prefs.isConfigured()) {
            showStatus("Please connect your WordPress store in Settings first.", isError = true, editUrl = "")
            startActivity(Intent(this, SettingsActivity::class.java))
            return
        }
        val currentUrl = webView.url
        if (!isProductUrl(currentUrl)) {
            showStatus("Open an AliExpress product page first.", isError = true, editUrl = "")
            return
        }

        lastPageTitle = cleanFallbackTitle(webView.title ?: txtTitle.text?.toString())
        isImporting = true
        captureArmed.set(true)
        fabImport.isEnabled = false
        fabImport.text = getString(R.string.importing)
        showStatus("Reading product details, description & all variants...", isError = false, editUrl = "")
        webView.evaluateJavascript(CaptureScript.JS, null)
    }

    private inner class Bridge {
        @JavascriptInterface
        fun onCaptured(rawJson: String) {
            if (!captureArmed.compareAndSet(true, false)) return
            val site = prefs.siteUrl
            val user = prefs.username
            val pass = prefs.appPassword
            val runAi = prefs.runAiImmediately
            val enrichedJson = injectFallbackTitle(rawJson, lastPageTitle)

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                showStatus("Sending all variants & images to WooCommerce Draft...", isError = false, editUrl = "")
            }

            executor.execute {
                val client = WpClient(site, user, pass)
                val res = client.importDraft(enrichedJson)
                if (!res.ok) {
                    finishImport(res.message, isError = true, editUrl = "")
                    return@execute
                }
                if (res.duplicate || !runAi || !res.aiQueued || res.productId <= 0) {
                    finishImport(res.message, isError = false, editUrl = res.editUrl)
                    return@execute
                }

                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    showStatus("${res.message} Running AI rewrite...", isError = false, editUrl = res.editUrl)
                }

                val aiRes = client.triggerAi(res.productId)
                val finalMsg = if (aiRes.ok) {
                    "${res.message} AI rewrite done."
                } else {
                    "${res.message} (AI: ${aiRes.message.ifBlank { "queued" }})"
                }
                finishImport(finalMsg, isError = false, editUrl = res.editUrl)
            }
        }

        @JavascriptInterface
        fun onCaptureError(err: String) {
            if (!captureArmed.compareAndSet(true, false)) return
            finishImport("Could not read this product page: $err", isError = true, editUrl = "")
        }
    }

    private fun finishImport(message: String, isError: Boolean, editUrl: String) {
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            isImporting = false
            fabImport.isEnabled = true
            fabImport.text = getString(R.string.import_draft)
            updateFabVisibility(webView.url)
            showStatus(message, isError = isError, editUrl = editUrl)
        }
    }

    private fun showStatus(message: String, isError: Boolean, editUrl: String) {
        txtStatus.text = message
        txtStatus.setTextColor(
            ContextCompat.getColor(this, if (isError) R.color.status_err else R.color.ink_primary)
        )
        statusCard.setCardBackgroundColor(
            ContextCompat.getColor(this, if (isError) R.color.status_err_bg else R.color.surface_card)
        )
        lastEditUrl = editUrl
        btnOpenDraft.visibility = if (editUrl.startsWith("https://", ignoreCase = true)) View.VISIBLE else View.GONE
        statusCard.visibility = View.VISIBLE
    }

    override fun onDestroy() {
        executor.shutdownNow()
        webView.destroy()
        super.onDestroy()
    }
}
