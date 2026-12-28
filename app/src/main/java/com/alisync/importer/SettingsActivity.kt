package com.alisync.importer

import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.TextInputEditText
import java.util.concurrent.Executors

class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private val executor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        prefs = Prefs(this)
        val inputSite = findViewById<TextInputEditText>(R.id.inputSiteUrl)
        val inputUser = findViewById<TextInputEditText>(R.id.inputUsername)
        val inputPass = findViewById<TextInputEditText>(R.id.inputAppPassword)
        val switchAi = findViewById<SwitchMaterial>(R.id.switchRunAi)
        val btnTest = findViewById<MaterialButton>(R.id.btnTest)
        val btnSave = findViewById<MaterialButton>(R.id.btnSave)
        val txtResult = findViewById<TextView>(R.id.txtTestResult)

        findViewById<ImageButton>(R.id.btnBackSettings).setOnClickListener { finish() }

        inputSite.setText(prefs.siteUrl)
        inputUser.setText(prefs.username)
        inputPass.setText(prefs.appPassword)
        switchAi.isChecked = prefs.runAiImmediately

        fun showMsg(msg: String, isError: Boolean) {
            txtResult.text = msg
            txtResult.setTextColor(
                ContextCompat.getColor(this, if (isError) R.color.status_err else R.color.status_ok)
            )
            txtResult.setBackgroundColor(
                ContextCompat.getColor(this, if (isError) R.color.status_err_bg else R.color.status_ok_bg)
            )
            txtResult.visibility = View.VISIBLE
        }

        btnSave.setOnClickListener {
            val url = inputSite.text?.toString()?.trim().orEmpty()
            val user = inputUser.text?.toString()?.trim().orEmpty()
            val pass = inputPass.text?.toString()?.trim().orEmpty()
            if (!url.startsWith("https://", ignoreCase = true)) {
                showMsg("Site URL must start with https://", true)
                return@setOnClickListener
            }
            prefs.siteUrl = url
            prefs.username = user
            prefs.appPassword = pass
            prefs.runAiImmediately = switchAi.isChecked
            showMsg("Settings saved securely on this phone.", false)
        }

        btnTest.setOnClickListener {
            val url = inputSite.text?.toString()?.trim().orEmpty()
            val user = inputUser.text?.toString()?.trim().orEmpty()
            val pass = inputPass.text?.toString()?.trim().orEmpty()
            if (!url.startsWith("https://", ignoreCase = true) || user.isBlank() || pass.isBlank()) {
                showMsg("Enter your https:// site URL, username, and Application Password.", true)
                return@setOnClickListener
            }
            btnTest.isEnabled = false
            showMsg("Testing connection...", false)
            executor.execute {
                val res = WpClient(url, user, pass).ping()
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    btnTest.isEnabled = true
                    showMsg(res.message, !res.ok)
                }
            }
        }
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }
}
