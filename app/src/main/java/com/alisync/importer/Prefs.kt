package com.alisync.importer

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class Prefs(context: Context) {

    private val prefs: SharedPreferences

    init {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        prefs = EncryptedSharedPreferences.create(
            context,
            "alisync_secure_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    var siteUrl: String
        get() = prefs.getString("site_url", BuildConfig.DEFAULT_SITE_URL)
            ?.trim()
            ?.trimEnd('/')
            ?.ifEmpty { BuildConfig.DEFAULT_SITE_URL }
            ?: BuildConfig.DEFAULT_SITE_URL
        set(value) = prefs.edit().putString("site_url", value.trim().trimEnd('/')).apply()

    var username: String
        get() = prefs.getString("wp_user", "")?.trim().orEmpty()
        set(value) = prefs.edit().putString("wp_user", value.trim()).apply()

    var appPassword: String
        get() = prefs.getString("wp_app_pass", "").orEmpty()
        set(value) = prefs.edit().putString("wp_app_pass", value.trim()).apply()

    var runAiImmediately: Boolean
        get() = prefs.getBoolean("run_ai_now", true)
        set(value) = prefs.edit().putBoolean("run_ai_now", value).apply()

    fun isConfigured(): Boolean =
        siteUrl.startsWith("https://", ignoreCase = true) &&
            username.isNotBlank() &&
            appPassword.isNotBlank()
}
