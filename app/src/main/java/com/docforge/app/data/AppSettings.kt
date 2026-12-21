package com.docforge.app.data

import android.content.Context
import com.docforge.app.pdf.WatermarkPosition
import com.docforge.app.pdf.WatermarkSpec
import org.json.JSONObject

enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

/**
 * Small SharedPreferences store for app settings: theme mode, recent annotation colors, the
 * Tools grid order, the pinned quick actions and the last watermark configuration (used by the
 * Batch screen so one watermark can be applied to many files).
 */
class AppSettings(context: Context) {

    private val prefs = context.getSharedPreferences("docforge_settings", Context.MODE_PRIVATE)

    var themeMode: ThemeMode
        get() = ThemeMode.fromKey(prefs.getString(KEY_THEME, ThemeMode.SYSTEM.key))
        set(value) = prefs.edit().putString(KEY_THEME, value.key).apply()

    /** Keys of the Tools grid in the user's order. Unknown keys are ignored by the UI. */
    var toolOrder: List<String>
        get() = prefs.getString(KEY_TOOL_ORDER, null)
            ?.split(',')?.filter { it.isNotBlank() } ?: emptyList()
        set(value) = prefs.edit().putString(KEY_TOOL_ORDER, value.joinToString(",")).apply()

    /** Up to three tool keys shown as quick actions on the Home screen. */
    var pinnedTools: List<String>
        get() = prefs.getString(KEY_PINNED, null)
            ?.split(',')?.filter { it.isNotBlank() }?.take(MAX_PINNED) ?: emptyList()
        set(value) = prefs.edit().putString(KEY_PINNED, value.take(MAX_PINNED).joinToString(",")).apply()

    /** Speech rate used by Read Aloud (0.5x .. 2x). */
    var speechRate: Float
        get() = prefs.getFloat(KEY_SPEECH_RATE, 1f).coerceIn(0.5f, 2f)
        set(value) = prefs.edit().putFloat(KEY_SPEECH_RATE, value.coerceIn(0.5f, 2f)).apply()
    var speechPitch: Float
        get() = prefs.getFloat(KEY_SPEECH_PITCH, 1f).coerceIn(0.5f, 2f)
        set(value) = prefs.edit().putFloat(KEY_SPEECH_PITCH, value.coerceIn(0.5f, 2f)).apply()
    var speechVoice: String
        get() = prefs.getString(KEY_SPEECH_VOICE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SPEECH_VOICE, value).apply()

    // Biometric lock settings (v7).
    var biometricEnabled: Boolean
        get() = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, value).apply()

    /** Timeout in minutes before the app locks again (0 = immediate). */
    var biometricTimeoutMinutes: Int
        get() = prefs.getInt(KEY_BIOMETRIC_TIMEOUT, 0)
        set(value) = prefs.edit().putInt(KEY_BIOMETRIC_TIMEOUT, value).apply()

    var lastUnlockTimeMs: Long
        get() = prefs.getLong(KEY_LAST_UNLOCK, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_UNLOCK, value).apply()

    // v6 accessibility settings
    var highContrast: Boolean
        get() = prefs.getBoolean(KEY_HIGH_CONTRAST, false)
        set(value) = prefs.edit().putBoolean(KEY_HIGH_CONTRAST, value).apply()
    var dyslexiaFont: Boolean
        get() = prefs.getBoolean(KEY_DYSLEXIA, false)
        set(value) = prefs.edit().putBoolean(KEY_DYSLEXIA, value).apply()
    var textScale: Float
        get() = prefs.getFloat(KEY_TEXT_SCALE, 1f).coerceIn(0.85f, 1.5f)
        set(value) = prefs.edit().putFloat(KEY_TEXT_SCALE, value.coerceIn(0.85f, 1.5f)).apply()
    var colorBlindMode: String
        get() = prefs.getString(KEY_COLOR_BLIND, "none") ?: "none"
        set(value) = prefs.edit().putString(KEY_COLOR_BLIND, value).apply()

    // v10: onboarding and first-use hints.
    var onboardingDone: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING_DONE, value).apply()

    /** True when the one-line hint for this tool was already shown and dismissed. */
    fun hintSeen(key: String): Boolean = prefs.getBoolean(KEY_HINT_PREFIX + key, false)

    fun markHintSeen(key: String) {
        prefs.edit().putBoolean(KEY_HINT_PREFIX + key, true).apply()
    }

    /** Clears every seen hint, so the hints show again. */
    fun resetHints() {
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith(KEY_HINT_PREFIX) }.forEach { editor.remove(it) }
        editor.apply()
    }

    /** The last six tools the user opened, newest first. */
    var recentTools: List<String>
        get() = prefs.getString(KEY_RECENT_TOOLS, null)
            ?.split(',')?.filter { it.isNotBlank() } ?: emptyList()
        private set(value) =
            prefs.edit().putString(KEY_RECENT_TOOLS, value.joinToString(",")).apply()

    fun recordTool(key: String) {
        recentTools = (listOf(key) + recentTools.filterNot { it == key }).take(MAX_RECENT_TOOLS)
    }

    fun recentColors(): List<String> =
        prefs.getString(KEY_RECENT_COLORS, null)?.split(',')?.filter { it.isNotBlank() } ?: emptyList()

    fun addRecentColor(hex: String) {
        val existing = recentColors().filter { !it.equals(hex, ignoreCase = true) }
        val updated = (listOf(hex) + existing).take(MAX_RECENT_COLORS)
        prefs.edit().putString(KEY_RECENT_COLORS, updated.joinToString(",")).apply()
    }

    /** Remembers the last watermark so the Batch screen can reuse it without a document open. */
    fun saveWatermark(spec: WatermarkSpec) {
        val json = JSONObject()
            .put("text", spec.text)
            .put("font", spec.fontFamily)
            .put("size", spec.fontSize.toDouble())
            .put("color", spec.color)
            .put("opacity", spec.opacity.toDouble())
            .put("rotation", spec.rotation.toDouble())
            .put("position", spec.position.name)
            .put("pageMode", spec.pageMode.name)
            .put("range", spec.pageRange)
        prefs.edit().putString(KEY_WATERMARK, json.toString()).apply()
    }

    fun savedWatermark(): WatermarkSpec? {
        val raw = prefs.getString(KEY_WATERMARK, null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            WatermarkSpec(
                text = o.optString("text", "CONFIDENTIAL"),
                fontFamily = o.optString("font", "Inter"),
                fontSize = o.optDouble("size", 48.0).toFloat(),
                color = o.optString("color", "#808080"),
                opacity = o.optDouble("opacity", 0.3).toFloat(),
                rotation = o.optDouble("rotation", 45.0).toFloat(),
                position = runCatching {
                    WatermarkPosition.valueOf(o.optString("position", WatermarkPosition.CENTER.name))
                }.getOrDefault(WatermarkPosition.CENTER),
                pageRange = o.optString("range", "")
            )
        }.getOrNull()
    }

    private companion object {
        const val KEY_THEME = "theme_mode"
        const val KEY_RECENT_COLORS = "recent_colors"
        const val KEY_TOOL_ORDER = "tool_order"
        const val KEY_PINNED = "pinned_tools"
        const val KEY_SPEECH_RATE = "speech_rate"
        const val KEY_SPEECH_PITCH = "speech_pitch"
        const val KEY_SPEECH_VOICE = "speech_voice"
        const val KEY_WATERMARK = "saved_watermark"
        const val KEY_HIGH_CONTRAST = "high_contrast"
        const val KEY_DYSLEXIA = "dyslexia_font"
        const val KEY_TEXT_SCALE = "text_scale"
        const val KEY_COLOR_BLIND = "color_blind"
        const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        const val KEY_BIOMETRIC_TIMEOUT = "biometric_timeout"
        const val KEY_LAST_UNLOCK = "last_unlock"
        const val KEY_ONBOARDING_DONE = "onboarding_done"
        const val KEY_HINT_PREFIX = "hint_seen_"
        const val KEY_RECENT_TOOLS = "recent_tools"

        const val MAX_RECENT_TOOLS = 6
        const val MAX_RECENT_COLORS = 8
        const val MAX_PINNED = 3
    }
}
