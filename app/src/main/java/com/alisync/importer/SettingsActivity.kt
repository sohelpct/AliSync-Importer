package com.alisync.importer

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.TextInputEditText
import java.util.concurrent.Executors

class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private val executor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.WHITE, Color.WHITE),
            navigationBarStyle = SystemBarStyle.light(Color.WHITE, Color.WHITE)
        )
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        val root = findViewById<View>(R.id.settingsRoot)
        val topBar = findViewById<View>(R.id.settingsTopBar)
        val scroll = findViewById<View>(R.id.settingsScroll)
        val baseTopHeight = topBar.layoutParams.height
        val pad6 = (6 * resources.displayMetrics.density).toInt()
        val pad16 = (16 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, windowInsets ->
            val bars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            topBar.setPadding(pad6, bars.top, pad16, 0)
            topBar.layoutParams = topBar.layoutParams.apply {
                height = baseTopHeight + bars.top
            }
            scroll.setPadding(bars.left, 0, bars.right, bars.bottom)
            windowInsets
        }
        ViewCompat.requestApplyInsets(root)

        prefs = Prefs(this)
        val inputSite = findViewById<TextInputEditText>(R.id.inputSiteUrl)
        val inputUser = findViewById<TextInputEditText>(R.id.inputUsername)
        val inputPass = findViewById<TextInputEditText>(R.id.inputAppPassword)
        val switchAi = findViewById<SwitchMaterial>(R.id.switchRunAi)
        val btnTest = findViewById<MaterialButton>(R.id.btnTest)
        val btnSave = findViewById<MaterialButton>(R.id.btnSave)
        val txtResult = findViewById<TextView>(R.id.txtTestResult)

        val txtCurrentVersion = findViewById<TextView>(R.id.txtCurrentVersion)
        val switchAutoUpdate = findViewById<SwitchMaterial>(R.id.switchAutoUpdate)
        val inputRepo = findViewById<TextInputEditText>(R.id.inputGithubRepo)
        val inputToken = findViewById<TextInputEditText>(R.id.inputGithubToken)
        val btnCheckUpdate = findViewById<MaterialButton>(R.id.btnCheckUpdate)
        val txtUpdateResult = findViewById<TextView>(R.id.txtUpdateResult)

        findViewById<ImageButton>(R.id.btnBackSettings).setOnClickListener { finish() }

        inputSite.setText(prefs.siteUrl)
        inputUser.setText(prefs.username)
        inputPass.setText(prefs.appPassword)
        switchAi.isChecked = prefs.runAiImmediately

        txtCurrentVersion.text = "Current version: v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})"
        switchAutoUpdate.isChecked = prefs.autoCheckUpdates
        inputRepo.setText(prefs.githubRepo)
        inputToken.setText(prefs.githubToken)

        fun showMsg(target: TextView, msg: String, isError: Boolean) {
            target.text = msg
            target.setTextColor(
                ContextCompat.getColor(this, if (isError) R.color.status_err else R.color.status_ok)
            )
            target.setBackgroundColor(
                ContextCompat.getColor(this, if (isError) R.color.status_err_bg else R.color.status_ok_bg)
            )
            target.visibility = View.VISIBLE
        }

        btnSave.setOnClickListener {
            val url = inputSite.text?.toString()?.trim().orEmpty()
            val user = inputUser.text?.toString()?.trim().orEmpty()
            val pass = inputPass.text?.toString()?.trim().orEmpty()
            if (!url.startsWith("https://", ignoreCase = true)) {
                showMsg(txtResult, "Site URL must start with https://", true)
                return@setOnClickListener
            }
            prefs.siteUrl = url
            prefs.username = user
            prefs.appPassword = pass
            prefs.runAiImmediately = switchAi.isChecked
            prefs.autoCheckUpdates = switchAutoUpdate.isChecked
            prefs.githubRepo = inputRepo.text?.toString()?.trim().orEmpty()
            prefs.githubToken = inputToken.text?.toString()?.trim().orEmpty()
            showMsg(txtResult, "Settings saved securely on this phone.", false)
        }

        btnTest.setOnClickListener {
            val url = inputSite.text?.toString()?.trim().orEmpty()
            val user = inputUser.text?.toString()?.trim().orEmpty()
            val pass = inputPass.text?.toString()?.trim().orEmpty()
            if (!url.startsWith("https://", ignoreCase = true) || user.isBlank() || pass.isBlank()) {
                showMsg(txtResult, "Enter your https:// site URL, username, and Application Password.", true)
                return@setOnClickListener
            }
            btnTest.isEnabled = false
            showMsg(txtResult, "Testing connection...", false)
            executor.execute {
                val res = WpClient(url, user, pass).ping()
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    btnTest.isEnabled = true
                    showMsg(txtResult, res.message, !res.ok)
                }
            }
        }

        switchAutoUpdate.setOnCheckedChangeListener { _, isChecked ->
            prefs.autoCheckUpdates = isChecked
        }

        btnCheckUpdate.setOnClickListener {
            val repo = inputRepo.text?.toString()?.trim().orEmpty().ifBlank { BuildConfig.DEFAULT_GITHUB_REPO }
            val token = inputToken.text?.toString()?.trim().orEmpty()
            prefs.githubRepo = repo
            prefs.githubToken = token
            btnCheckUpdate.isEnabled = false
            showMsg(txtUpdateResult, "Checking GitHub Releases...", false)
            executor.execute {
                val res = UpdateChecker.checkForUpdate(repo, BuildConfig.VERSION_CODE, token)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    btnCheckUpdate.isEnabled = true
                    showMsg(txtUpdateResult, res.message, !res.ok)
                    val info = res.info
                    if (res.ok && res.updateAvailable && info != null) {
                        AlertDialog.Builder(this)
                            .setTitle(info.title)
                            .setMessage(
                                if (info.notes.isNotBlank()) info.notes
                                else "A newer version (build ${info.versionCode}) is ready to download and install."
                            )
                            .setPositiveButton("Update now") { _, _ ->
                                btnCheckUpdate.isEnabled = false
                                showMsg(txtUpdateResult, "Downloading update... 0%", false)
                                executor.execute {
                                    try {
                                        val apk = UpdateChecker.downloadApk(this, info, token) { pct ->
                                            runOnUiThread {
                                                if (isFinishing || isDestroyed) return@runOnUiThread
                                                showMsg(txtUpdateResult, "Downloading update... $pct%", false)
                                            }
                                        }
                                        runOnUiThread {
                                            if (isFinishing || isDestroyed) return@runOnUiThread
                                            btnCheckUpdate.isEnabled = true
                                            val started = UpdateChecker.installApk(this, apk)
                                            showMsg(
                                                txtUpdateResult,
                                                if (started) "Update ready — confirm install on screen."
                                                else "Enable 'Install unknown apps' for AliSync, then tap Check for update again.",
                                                false
                                            )
                                        }
                                    } catch (e: Exception) {
                                        runOnUiThread {
                                            if (isFinishing || isDestroyed) return@runOnUiThread
                                            btnCheckUpdate.isEnabled = true
                                            showMsg(txtUpdateResult, "Download failed: ${e.message}", true)
                                        }
                                    }
                                }
                            }
                            .setNegativeButton("Later", null)
                            .show()
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }
}
