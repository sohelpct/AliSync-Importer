package com.alisync.importer

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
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
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var rootContainer: FrameLayout
    private lateinit var webView: WebView
    private lateinit var txtTitle: TextView
    private lateinit var btnStoreSwitch: MaterialButton
    private lateinit var progressBar: ProgressBar
    private lateinit var fabImport: ExtendedFloatingActionButton
    private lateinit var statusCard: MaterialCardView
    private lateinit var txtStatus: TextView
    private lateinit var btnOpenDraft: MaterialButton

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mobileArmed = AtomicBoolean(false)
    private val desktopArmed = AtomicBoolean(false)
    private val importSubmitted = AtomicBoolean(false)
    private var desktopWebView: WebView? = null
    private var desktopTimeoutRunnable: Runnable? = null
    @Volatile
    private var mobileCaptureJson: String? = null
    @Volatile
    private var desktopCaptureJson: String? = null
    @Volatile
    private var mobileDone = false
    @Volatile
    private var desktopDone = false
    @Volatile
    private var currentImportSource = "aliexpress"
    private var isImporting = false
    private var lastEditUrl = ""
    @Volatile
    private var lastPageTitle = ""

    private val mobileUserAgent =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.135 Mobile Safari/537.36"

    private val desktopUserAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val productRegex = Regex("^/(?:item|i)/\\d{6,20}", RegexOption.IGNORE_CASE)
    private val aliHostRegex = Regex("(^|\\.)aliexpress\\.(com|us|ru|fr|es|it|de|nl|pl|pt|com\\.br|co\\.kr|co\\.jp)$", RegexOption.IGNORE_CASE)
    private val amzHostRegex = Regex("(^|\\.)amazon\\.(com|ca|com\\.mx|com\\.br|co\\.uk|de|fr|it|es|nl|se|pl|be|ie|co\\.za|in|co\\.jp|com\\.au|sg|ae|sa|eg|com\\.tr|cn)$", RegexOption.IGNORE_CASE)
    private val amzProductRegex = Regex("/(?:dp|gp/product|gp/aw/d)/([A-Z0-9]{10})", RegexOption.IGNORE_CASE)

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
        rootContainer = findViewById(R.id.rootContainer)
        val mainContent = findViewById<View>(R.id.mainContent)
        val topBar = findViewById<View>(R.id.topBar)
        webView = findViewById(R.id.webView)
        txtTitle = findViewById(R.id.txtTitle)
        btnStoreSwitch = findViewById(R.id.btnStoreSwitch)
        progressBar = findViewById(R.id.progressBar)
        fabImport = findViewById(R.id.fabImport)
        statusCard = findViewById(R.id.statusCard)
        txtStatus = findViewById(R.id.txtStatus)
        btnOpenDraft = findViewById(R.id.btnOpenDraft)

        applySystemBarInsets(mainContent, topBar)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            if (webView.canGoBack()) webView.goBack() else finish()
        }
        btnStoreSwitch.setOnClickListener {
            statusCard.visibility = View.GONE
            webView.stopLoading()
            CookieManager.getInstance().flush()
            if (isAmazonUrl(webView.url)) {
                webView.loadUrl("https://m.aliexpress.com/")
                btnStoreSwitch.text = getString(R.string.switch_to_amazon)
                txtTitle.text = "AliExpress"
            } else {
                webView.loadUrl("https://www.amazon.com/")
                btnStoreSwitch.text = getString(R.string.switch_to_aliexpress)
                txtTitle.text = "Amazon"
            }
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
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(false)
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
            allowFileAccess = false
            allowContentAccess = false
            allowUniversalAccessFromFileURLs = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            userAgentString = mobileUserAgent
        }

        webView.addJavascriptInterface(Bridge(), "AndroidBridge")

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressBar.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                progressBar.progress = newProgress
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                val fallback = if (isAmazonUrl(view?.url)) "Amazon" else "AliExpress"
                txtTitle.text = title?.takeIf { it.isNotBlank() } ?: fallback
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
                // Block non-http app schemes cleanly so AliExpress/Amazon don't kick user out of the browser.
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

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    val desc = error?.description?.toString()?.takeIf { it.isNotBlank() } ?: "Page failed to load"
                    showStatus("Could not load page: $desc. Tap refresh to try again.", isError = true, editUrl = "")
                }
            }

            override fun onReceivedHttpError(
                view: WebView?,
                request: WebResourceRequest?,
                errorResponse: WebResourceResponse?
            ) {
                super.onReceivedHttpError(view, request, errorResponse)
                if (request?.isForMainFrame == true) {
                    val code = errorResponse?.statusCode ?: 0
                    if (code >= 400) {
                        showStatus("Site returned HTTP $code. Tap refresh or wait a moment.", isError = true, editUrl = "")
                    }
                }
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                showStatus("Browser view stopped unexpectedly. Tap refresh to reload.", isError = true, editUrl = "")
                return true
            }
        }
    }

    private fun isAliExpressUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = Uri.parse(url).host?.lowercase().orEmpty()
        return aliHostRegex.containsMatchIn(host)
    }

    private fun isAmazonUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = Uri.parse(url).host?.lowercase().orEmpty()
        return amzHostRegex.containsMatchIn(host)
    }

    private fun isAliExpressProductUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = Uri.parse(url)
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path.orEmpty()
        return aliHostRegex.containsMatchIn(host) && productRegex.containsMatchIn(path)
    }

    private fun isAmazonProductUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = Uri.parse(url)
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path.orEmpty()
        return amzHostRegex.containsMatchIn(host) && amzProductRegex.containsMatchIn(path)
    }

    private fun isProductUrl(url: String?): Boolean =
        isAliExpressProductUrl(url) || isAmazonProductUrl(url)

    private fun updateFabVisibility(url: String?) {
        runOnUiThread {
            if (isAmazonUrl(url)) {
                btnStoreSwitch.text = getString(R.string.switch_to_aliexpress)
            } else if (isAliExpressUrl(url)) {
                btnStoreSwitch.text = getString(R.string.switch_to_amazon)
            }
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
        t = t.replace(Regex("\\s*[-|:]\\s*Amazon(?:\\.[a-z.]+)?\\s*$", RegexOption.IGNORE_CASE), "").trim()
        if (t.length < 4 || t.equals("AliExpress", ignoreCase = true) || t.equals("Amazon", ignoreCase = true)) return ""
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

    private fun buildDesktopProductUrl(currentUrl: String): String {
        val uri = Uri.parse(currentUrl)
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path.orEmpty()
        if (amzHostRegex.containsMatchIn(host)) {
            val asinMatch = amzProductRegex.find(path) ?: return currentUrl
            val asin = asinMatch.groupValues[1].uppercase()
            val desktopHost = when {
                host.startsWith("m.") -> "www." + host.removePrefix("m.")
                host.startsWith("smile.") -> "www." + host.removePrefix("smile.")
                host.startsWith("www.") -> host
                else -> "www.$host"
            }
            return "https://$desktopHost/dp/$asin"
        }
        val idMatch = Regex("/(?:item|i)/(\\d{6,20})").find(path) ?: return currentUrl
        val id = idMatch.groupValues[1]
        val desktopHost = when {
            host.endsWith("aliexpress.us") -> "www.aliexpress.us"
            host.startsWith("m.") -> "www." + host.removePrefix("m.")
            host.startsWith("www.") -> host
            else -> "www.aliexpress.com"
        }
        return "https://$desktopHost/item/$id.html"
    }

    private fun countImgTags(html: String): Int =
        Regex("<img\\b", RegexOption.IGNORE_CASE).findAll(html).count()

    private fun mergePayloads(mobileRaw: String?, desktopRaw: String?, fallbackTitle: String): String {
        val baseRaw = desktopRaw?.takeIf { it.isNotBlank() } ?: mobileRaw ?: return "{}"
        if (mobileRaw.isNullOrBlank() || desktopRaw.isNullOrBlank()) {
            return injectFallbackTitle(baseRaw, fallbackTitle)
        }
        return try {
            val dRoot = JSONObject(desktopRaw)
            val mRoot = JSONObject(mobileRaw)
            val dPay = dRoot.optJSONObject("payload") ?: return injectFallbackTitle(mobileRaw, fallbackTitle)
            val mPay = mRoot.optJSONObject("payload") ?: return injectFallbackTitle(desktopRaw, fallbackTitle)

            val merged = JSONObject(dPay.toString())

            // Title & metadata: prefer desktop, fall back to mobile, then browser title.
            val dTitle = dPay.optString("title").trim()
            val mTitle = mPay.optString("title").trim()
            merged.put("title", dTitle.ifBlank { mTitle.ifBlank { fallbackTitle } })

            if (merged.optDouble("price", 0.0) <= 0.0 && mPay.optDouble("price", 0.0) > 0.0) {
                merged.put("price", mPay.optDouble("price"))
            }
            if (merged.optString("brand").isBlank() && mPay.optString("brand").isNotBlank()) {
                merged.put("brand", mPay.optString("brand"))
            }
            if (merged.optString("store_name").isBlank() && mPay.optString("store_name").isNotBlank()) {
                merged.put("store_name", mPay.optString("store_name"))
            }
            if (merged.optString("item_id").isBlank() && mPay.optString("item_id").isNotBlank()) {
                merged.put("item_id", mPay.optString("item_id"))
            }
            if (merged.optString("video_url").isBlank() && mPay.optString("video_url").isNotBlank()) {
                merged.put("video_url", mPay.optString("video_url"))
            }
            if (merged.optString("video_poster").isBlank() && mPay.optString("video_poster").isNotBlank()) {
                merged.put("video_poster", mPay.optString("video_poster"))
            }

            // Category: prefer non-empty desktop, else mobile.
            val dCat = dPay.optJSONArray("category")
            val mCat = mPay.optJSONArray("category")
            if ((dCat == null || dCat.length() == 0) && mCat != null && mCat.length() > 0) {
                merged.put("category", mCat)
            }

            // Images: union (desktop first), deduplicated, up to 20.
            val imgs = JSONArray()
            val seen = HashSet<String>()
            listOf(dPay.optJSONArray("images"), mPay.optJSONArray("images")).forEach { arr ->
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val u = arr.optString(i).trim()
                        if (u.isNotBlank() && seen.add(u) && imgs.length() < 20) imgs.put(u)
                    }
                }
            }
            merged.put("images", imgs)

            // Specifics / Attributes: combine desktop + mobile keys.
            val specs = JSONObject()
            listOf(mPay.optJSONObject("specifics"), dPay.optJSONObject("specifics")).forEach { obj ->
                if (obj != null) {
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = obj.optString(k).trim()
                        if (k.isNotBlank() && v.isNotBlank()) specs.put(k, v)
                    }
                }
            }
            merged.put("specifics", specs)

            // Description: prefer whichever has more <img> tags, then longer HTML.
            val dDesc = dPay.optString("description_html")
            val mDesc = mPay.optString("description_html")
            val dImgCount = countImgTags(dDesc)
            val mImgCount = countImgTags(mDesc)
            val bestDesc = when {
                dImgCount > mImgCount -> dDesc
                mImgCount > dImgCount -> mDesc
                dDesc.length >= mDesc.length -> dDesc
                else -> mDesc
            }
            merged.put("description_html", bestDesc)

            // Variations: pick whichever snapshot has more SKU items.
            val dVars = dPay.optJSONObject("variations")
            val mVars = mPay.optJSONObject("variations")
            val dVarCount = dVars?.optJSONArray("items")?.length() ?: 0
            val mVarCount = mVars?.optJSONArray("items")?.length() ?: 0
            if (mVarCount > dVarCount && mVars != null) {
                merged.put("variations", mVars)
            } else if (dVars != null) {
                merged.put("variations", dVars)
            }

            val safeJson = merged.toString().replace("</", "<\\/")
            val descWrap = if (bestDesc.isNotBlank()) "<div class=\"wcalx-shadow-desc\">$bestDesc</div>" else ""
            val html = "<!doctype html><html><head><script id=\"wcalx-captured\" type=\"application/json\">$safeJson</script></head><body>$descWrap</body></html>"
            val url = dRoot.optString("url").ifBlank { mRoot.optString("url") }
            JSONObject()
                .put("url", url)
                .put("payload", merged)
                .put("html", html)
                .toString()
        } catch (_: Exception) {
            injectFallbackTitle(baseRaw, fallbackTitle)
        }
    }

    private fun destroyDesktopWebView() {
        desktopTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        desktopTimeoutRunnable = null
        desktopWebView?.let { wv ->
            try {
                wv.stopLoading()
                rootContainer.removeView(wv)
                wv.destroy()
            } catch (_: Exception) {}
        }
        desktopWebView = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun startDesktopCapture(currentUrl: String) {
        val desktopUrl = buildDesktopProductUrl(currentUrl)
        destroyDesktopWebView()
        desktopArmed.set(true)

        val wv = WebView(this).apply {
            visibility = View.INVISIBLE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                javaScriptCanOpenWindowsAutomatically = true
                setSupportMultipleWindows(false)
                mediaPlaybackRequiresUserGesture = false
                cacheMode = WebSettings.LOAD_DEFAULT
                allowFileAccess = false
                allowContentAccess = false
                allowUniversalAccessFromFileURLs = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                loadWithOverviewMode = true
                useWideViewPort = true
                userAgentString = desktopUserAgent
            }
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
        wv.addJavascriptInterface(DesktopBridge(), "AndroidBridge")

        val injected = AtomicBoolean(false)
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val scheme = request?.url?.scheme?.lowercase().orEmpty()
                return scheme != "https" && scheme != "http"
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url.isNullOrBlank() || !isProductUrl(url)) return
                if (!desktopArmed.get() || !injected.compareAndSet(false, true)) return
                // Allow React/SSR hydration for desktop swatches, specs & Shadow DOM description.
                mainHandler.postDelayed({
                    if (desktopArmed.get() && !isFinishing && !isDestroyed) {
                        view?.evaluateJavascript(CaptureScript.JS, null)
                    }
                }, 2200L)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true && desktopArmed.compareAndSet(true, false)) {
                    desktopDone = true
                    runOnUiThread { destroyDesktopWebView() }
                    maybeSubmitMergedImport()
                }
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                if (desktopArmed.compareAndSet(true, false)) {
                    desktopDone = true
                    runOnUiThread { destroyDesktopWebView() }
                    maybeSubmitMergedImport()
                }
                return true
            }
        }

        // Insert behind mainContent so user never sees the desktop WebView, yet it lays out & scrolls normally.
        rootContainer.addView(wv, 0)
        desktopWebView = wv

        val timeout = Runnable {
            if (desktopArmed.compareAndSet(true, false)) {
                desktopDone = true
                destroyDesktopWebView()
                maybeSubmitMergedImport()
            }
        }
        desktopTimeoutRunnable = timeout
        mainHandler.postDelayed(timeout, 30000L)

        wv.loadUrl(desktopUrl)
    }

    private fun onImportClicked() {
        if (isImporting) return
        if (!prefs.isConfigured()) {
            showStatus("Please connect your WordPress store in Settings first.", isError = true, editUrl = "")
            startActivity(Intent(this, SettingsActivity::class.java))
            return
        }
        val currentUrl = webView.url
        if (!isProductUrl(currentUrl) || currentUrl == null) {
            showStatus("Open an AliExpress or Amazon product page first.", isError = true, editUrl = "")
            return
        }

        val isAmz = isAmazonProductUrl(currentUrl)
        currentImportSource = if (isAmz) "amazon" else "aliexpress"
        lastPageTitle = cleanFallbackTitle(webView.title ?: txtTitle.text?.toString())
        isImporting = true
        mobileCaptureJson = null
        desktopCaptureJson = null
        mobileDone = false
        desktopDone = false
        importSubmitted.set(false)
        fabImport.isEnabled = false
        fabImport.text = getString(R.string.importing)

        if (isAmz) {
            // Amazon serves mobile HTML at www.amazon.com when the visible UA is mobile,
            // so always run hidden desktop capture and keep the visible page as fallback.
            showStatus("Reading Amazon variants, side-sheet specs, sustainability & description...", isError = false, editUrl = "")
            mobileArmed.set(true)
            webView.evaluateJavascript(CaptureScript.JS, null)
            startDesktopCapture(currentUrl)
            return
        }

        mobileArmed.set(true)
        showStatus("Reading full AliExpress variants, specs & description images...", isError = false, editUrl = "")
        webView.evaluateJavascript(CaptureScript.JS, null)
        if (currentUrl.contains("://m.aliexpress.", ignoreCase = true) || !currentUrl.contains("://www.aliexpress.", ignoreCase = true)) {
            startDesktopCapture(currentUrl)
        } else {
            desktopDone = true
        }
    }

    private fun maybeSubmitMergedImport() {
        if (!mobileDone || !desktopDone) return
        if (!importSubmitted.compareAndSet(false, true)) return

        val isAmz = currentImportSource == "amazon"
        val uploadJson = if (isAmz) {
            val dRaw = desktopCaptureJson?.takeIf { it.isNotBlank() }
            val mRaw = mobileCaptureJson?.takeIf { it.isNotBlank() }
            val hasDesktopSignals = dRaw != null && (
                dRaw.contains("voyager-ns-desktop-side-sheet-content") ||
                    dRaw.contains("colorImages") ||
                    dRaw.contains("parentAsin") ||
                    dRaw.length > 5000
                )
            val raw = if (hasDesktopSignals) dRaw else (dRaw ?: mRaw)
            if (raw.isNullOrBlank()) {
                finishImport("Could not read this Amazon product page. Wait for it to load and try again.", isError = true, editUrl = "")
                return
            }
            try {
                val obj = JSONObject(raw)
                // Keep Amazon payload free of wcalx-captured so PHP parses the real slim DOM cleanly.
                obj.remove("payload")
                obj.put("source", "amazon")
                obj.toString()
            } catch (_: Exception) {
                raw
            }
        } else {
            mergePayloads(mobileCaptureJson, desktopCaptureJson, lastPageTitle)
        }

        val site = prefs.siteUrl
        val user = prefs.username
        val pass = prefs.appPassword
        val runAi = prefs.runAiImmediately

        val (fallbackVarCount, fallbackSpecCount, fallbackDescImgCount) = if (isAmz) {
            Triple(0, 0, 0)
        } else {
            try {
                val p = JSONObject(uploadJson).optJSONObject("payload")
                val vc = p?.optJSONObject("variations")?.optJSONArray("items")?.length() ?: 0
                val sc = p?.optJSONObject("specifics")?.length() ?: 0
                val dc = countImgTags(p?.optString("description_html").orEmpty())
                Triple(vc, sc, dc)
            } catch (_: Exception) {
                Triple(0, 0, 0)
            }
        }

        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            destroyDesktopWebView()
            if (isAmz) {
                showStatus("Uploading Amazon product (variants, specs, sustainability & description)...", isError = false, editUrl = "")
            } else {
                showStatus("Uploading $fallbackVarCount variant(s), $fallbackSpecCount spec(s), $fallbackDescImgCount desc image(s)...", isError = false, editUrl = "")
            }
        }

        executor.execute {
            val client = WpClient(site, user, pass)
            val res = client.importDraft(uploadJson)
            if (!res.ok) {
                finishImport(res.message, isError = true, editUrl = "")
                return@execute
            }
            if (res.duplicate || res.productId <= 0) {
                finishImport(res.message, isError = false, editUrl = res.editUrl)
                return@execute
            }

            val finalVars = res.data?.optInt("variations", fallbackVarCount) ?: fallbackVarCount
            val varsBeforeCap = res.data?.optInt("variations_total_before_cap", finalVars) ?: finalVars
            val hasVideo = res.data?.optBoolean("has_video", false) ?: false
            val finalSpecs = res.data?.optInt("specs_count", fallbackSpecCount) ?: fallbackSpecCount
            val srcName = if ((res.data?.optString("source") ?: currentImportSource) == "amazon") "Amazon" else "AliExpress"
            val capNote = if (varsBeforeCap > finalVars) " (trimmed from $varsBeforeCap, all sizes kept)" else ""
            val vidNote = if (hasVideo) " + Video tab" else ""
            var summary = res.message
            if (res.imageToken.isNotBlank()) {
                var finishedImages = false
                var retries = 0
                var steps = 0
                while (!finishedImages && steps < 25) {
                    steps++
                    val step = client.importStep(res.imageToken)
                    if (!step.ok) {
                        if (!step.finished && retries < 2) {
                            retries++
                            Thread.sleep(1500)
                            continue
                        }
                        summary = "Saved $srcName draft (some images skipped: ${step.message})."
                        break
                    }
                    retries = 0
                    if (step.finished) {
                        finishedImages = true
                        summary = "Saved $srcName draft with $finalVars variant(s)$capNote, $finalSpecs spec(s), ${step.copied} image(s)$vidNote."
                    } else {
                        runOnUiThread {
                            if (isFinishing || isDestroyed) return@runOnUiThread
                            showStatus("Copying pictures: ${step.done} of ${step.total}...", isError = false, editUrl = res.editUrl)
                        }
                    }
                }
            }

            if (!runAi || !res.aiQueued) {
                finishImport(summary, isError = false, editUrl = res.editUrl)
                return@execute
            }

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                showStatus("$summary Running Draft AI SEO...", isError = false, editUrl = res.editUrl)
            }

            val aiRes = client.triggerAi(res.productId)
            val finalMsg = if (aiRes.ok) {
                "$summary Draft AI SEO done."
            } else {
                "$summary (AI: ${aiRes.message.ifBlank { "queued" }})"
            }
            finishImport(finalMsg, isError = false, editUrl = res.editUrl)
        }
    }

    private inner class Bridge {
        @JavascriptInterface
        fun onCaptured(rawJson: String) {
            if (!mobileArmed.compareAndSet(true, false)) return
            mobileCaptureJson = rawJson
            mobileDone = true
            maybeSubmitMergedImport()
        }

        @JavascriptInterface
        fun onCaptureError(err: String) {
            if (!mobileArmed.compareAndSet(true, false)) return
            mobileDone = true
            if (desktopDone && desktopCaptureJson.isNullOrBlank()) {
                finishImport("Could not read this product page: $err", isError = true, editUrl = "")
            } else {
                maybeSubmitMergedImport()
            }
        }
    }

    private inner class DesktopBridge {
        @JavascriptInterface
        fun onCaptured(rawJson: String) {
            if (!desktopArmed.compareAndSet(true, false)) return
            desktopCaptureJson = rawJson
            desktopDone = true
            runOnUiThread { destroyDesktopWebView() }
            maybeSubmitMergedImport()
        }

        @JavascriptInterface
        fun onCaptureError(@Suppress("UNUSED_PARAMETER") err: String) {
            if (!desktopArmed.compareAndSet(true, false)) return
            desktopDone = true
            runOnUiThread { destroyDesktopWebView() }
            maybeSubmitMergedImport()
        }
    }

    private fun finishImport(message: String, isError: Boolean, editUrl: String) {
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            destroyDesktopWebView()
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
        destroyDesktopWebView()
        executor.shutdownNow()
        webView.destroy()
        super.onDestroy()
    }
}
