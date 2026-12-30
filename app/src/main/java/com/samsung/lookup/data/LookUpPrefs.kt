package com.samsung.lookup.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle

data class LookUpConfig(
    // Functionality
    val enabled: Boolean = true,
    val menuLabel: String = "Look Up",
    val menuIcon: String = "search", // search, book, sparkle, translate
    val menuPosition: String = "primary_end", // primary_start, primary_end, overflow, auto
    val enablePronunciation: Boolean = true,
    val onlineLookupEnabled: Boolean = true,
    val enableTranslation: Boolean = true,
    val targetLanguage: String = "en",
    val enableOfflineDefinitions: Boolean = true,
    val enableSearchHistory: Boolean = true,
    val enableAutoLangDetect: Boolean = true,
    val preferredBackend: String = "auto", // auto, samsung, online, offline
    val preferredSearchEngine: String = "google", // google, samsung_internet, duckduckgo
    val disabledPackages: Set<String> = emptySet(),
    val debugLogging: Boolean = false,

    // Appearance
    val blurEnabled: Boolean = true,
    val popupOpacity: Float = 0.94f,
    val cornerRadiusDp: Int = 28,
    val popupWidthPercent: Int = 94,
    val popupMaxHeightPercent: Int = 68,
    val fontSizeSp: Int = 15,
    val fontStyle: String = "default", // default, serif, sans_medium
    val accentColorHex: String = "#387AFF",
    val themeMode: String = "system", // system, light, dark
    val animationSpeed: String = "normal", // fast, normal, slow
    val animationStyle: String = "spring", // spring, fade, slide
    val visualStyle: String = "oneui" // oneui, ios
) {
    fun toBundle(): Bundle = Bundle().apply {
        putBoolean("enabled", enabled)
        putString("menuLabel", menuLabel)
        putString("menuIcon", menuIcon)
        putString("menuPosition", menuPosition)
        putBoolean("debugLogging", debugLogging)
        putStringArrayList("disabledPackages", ArrayList(disabledPackages))
    }

    companion object {
        fun fromBundle(b: Bundle): LookUpConfig = LookUpConfig(
            enabled = b.getBoolean("enabled", true),
            menuLabel = b.getString("menuLabel", "Look Up") ?: "Look Up",
            menuIcon = b.getString("menuIcon", "search") ?: "search",
            menuPosition = b.getString("menuPosition", "primary_end") ?: "primary_end",
            debugLogging = b.getBoolean("debugLogging", false),
            disabledPackages = b.getStringArrayList("disabledPackages")?.toSet() ?: emptySet()
        )
    }
}

object LookUpPrefs {
    const val PREFS_NAME = "lookup_prefs"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): LookUpConfig {
        val p = prefs(context)
        return LookUpConfig(
            enabled = p.getBoolean("enabled", true),
            menuLabel = p.getString("menuLabel", "Look Up") ?: "Look Up",
            menuIcon = p.getString("menuIcon", "search") ?: "search",
            menuPosition = p.getString("menuPosition", "primary_end") ?: "primary_end",
            enablePronunciation = p.getBoolean("enablePronunciation", true),
            onlineLookupEnabled = p.getBoolean("onlineLookupEnabled", true),
            enableTranslation = p.getBoolean("enableTranslation", true),
            targetLanguage = p.getString("targetLanguage", "en") ?: "en",
            enableOfflineDefinitions = p.getBoolean("enableOfflineDefinitions", true),
            enableSearchHistory = p.getBoolean("enableSearchHistory", true),
            enableAutoLangDetect = p.getBoolean("enableAutoLangDetect", true),
            preferredBackend = p.getString("preferredBackend", "auto") ?: "auto",
            preferredSearchEngine = p.getString("preferredSearchEngine", "google") ?: "google",
            disabledPackages = p.getStringSet("disabledPackages", emptySet()) ?: emptySet(),
            debugLogging = p.getBoolean("debugLogging", false),
            blurEnabled = p.getBoolean("blurEnabled", true),
            popupOpacity = p.getFloat("popupOpacity", 0.94f),
            cornerRadiusDp = p.getInt("cornerRadiusDp", 28),
            popupWidthPercent = p.getInt("popupWidthPercent", 94),
            popupMaxHeightPercent = p.getInt("popupMaxHeightPercent", 68),
            fontSizeSp = p.getInt("fontSizeSp", 15),
            fontStyle = p.getString("fontStyle", "default") ?: "default",
            accentColorHex = p.getString("accentColorHex", "#387AFF") ?: "#387AFF",
            themeMode = p.getString("themeMode", "system") ?: "system",
            animationSpeed = p.getString("animationSpeed", "normal") ?: "normal",
            animationStyle = p.getString("animationStyle", "spring") ?: "spring",
            visualStyle = p.getString("visualStyle", "oneui") ?: "oneui"
        )
    }

    fun edit(context: Context, block: SharedPreferences.Editor.() -> Unit) {
        prefs(context).edit().apply(block).apply()
    }
}
