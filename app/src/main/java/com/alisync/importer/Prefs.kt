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

    var autoCheckUpdates: Boolean
        get() = prefs.getBoolean("auto_check_updates", true)
        set(value) = prefs.edit().putBoolean("auto_check_updates", value).apply()

    var githubRepo: String
        get() = prefs.getString("github_repo", BuildConfig.DEFAULT_GITHUB_REPO)
            ?.trim()
            ?.trim('/')
            ?.ifEmpty { BuildConfig.DEFAULT_GITHUB_REPO }
            ?: BuildConfig.DEFAULT_GITHUB_REPO
        set(value) = prefs.edit().putString("github_repo", value.trim().trim('/')).apply()

    var githubToken: String
        get() = prefs.getString("github_token", "")?.trim().orEmpty()
        set(value) = prefs.edit().putString("github_token", value.trim()).apply()

    var robotSearchUrl: String
        get() = prefs.getString(
            "robot_search_url",
            "https://www.aliexpress.us/w/wholesale-portable-fan.html?g=y&SearchText=portable+fan&sortType=total_tranpro_desc&selectedSwitches=filterCode%3A4StarRating&shpf_co=US"
        )?.trim().orEmpty()
        set(value) = prefs.edit().putString("robot_search_url", value.trim()).apply()

    var robotMinSold: Int
        get() = prefs.getInt("robot_min_sold", 1000).coerceAtLeast(0)
        set(value) = prefs.edit().putInt("robot_min_sold", value.coerceAtLeast(0)).apply()

    var robotMinRating: Float
        get() = prefs.getFloat("robot_min_rating", 4.0f).coerceIn(0f, 5f)
        set(value) = prefs.edit().putFloat("robot_min_rating", value.coerceIn(0f, 5f)).apply()

    var robotMaxItems: Int
        get() = prefs.getInt("robot_max_items", 10).coerceIn(1, 50)
        set(value) = prefs.edit().putInt("robot_max_items", value.coerceIn(1, 50)).apply()

    var robotDelaySec: Int
        get() = prefs.getInt("robot_delay_sec", 15).coerceIn(8, 120)
        set(value) = prefs.edit().putInt("robot_delay_sec", value.coerceIn(8, 120)).apply()

    var robotSkipFreebies: Boolean
        get() = prefs.getBoolean("robot_skip_freebies", true)
        set(value) = prefs.edit().putBoolean("robot_skip_freebies", value).apply()

    fun isConfigured(): Boolean =
        siteUrl.startsWith("https://", ignoreCase = true) &&
            username.isNotBlank() &&
            appPassword.isNotBlank()
}
