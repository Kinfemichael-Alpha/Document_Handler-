package com.docforge.app.data

import android.content.Context

enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

/** Small SharedPreferences store for app settings (theme mode and recent annotation colors). */
class AppSettings(context: Context) {

    private val prefs = context.getSharedPreferences("docforge_settings", Context.MODE_PRIVATE)

    var themeMode: ThemeMode
        get() = ThemeMode.fromKey(prefs.getString(KEY_THEME, ThemeMode.SYSTEM.key))
        set(value) = prefs.edit().putString(KEY_THEME, value.key).apply()

    fun recentColors(): List<String> =
        prefs.getString(KEY_RECENT_COLORS, null)?.split(',')?.filter { it.isNotBlank() } ?: emptyList()

    fun addRecentColor(hex: String) {
        val existing = recentColors().filter { !it.equals(hex, ignoreCase = true) }
        val updated = (listOf(hex) + existing).take(MAX_RECENT_COLORS)
        prefs.edit().putString(KEY_RECENT_COLORS, updated.joinToString(",")).apply()
    }

    private companion object {
        const val KEY_THEME = "theme_mode"
        const val KEY_RECENT_COLORS = "recent_colors"
        const val MAX_RECENT_COLORS = 8
    }
}
