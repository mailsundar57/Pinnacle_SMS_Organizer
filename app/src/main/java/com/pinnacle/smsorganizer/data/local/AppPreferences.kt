package com.pinnacle.smsorganizer.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val hideNotificationContentOnLockScreen: Boolean = true
)

class AppPreferences(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<UserSettings> = _settings.asStateFlow()

    private fun readSettings(): UserSettings {
        val themeName = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name)
        val themeMode = try {
            ThemeMode.valueOf(themeName ?: ThemeMode.SYSTEM.name)
        } catch (_: IllegalArgumentException) {
            ThemeMode.SYSTEM
        }
        val hideOnLockScreen = prefs.getBoolean(KEY_HIDE_LOCKSCREEN_CONTENT, true)
        return UserSettings(
            themeMode = themeMode,
            hideNotificationContentOnLockScreen = hideOnLockScreen
        )
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _settings.value = _settings.value.copy(themeMode = mode)
    }

    fun setHideNotificationContentOnLockScreen(hide: Boolean) {
        prefs.edit().putBoolean(KEY_HIDE_LOCKSCREEN_CONTENT, hide).apply()
        _settings.value = _settings.value.copy(hideNotificationContentOnLockScreen = hide)
    }

    companion object {
        private const val PREFS_NAME = "pinnacle_sms_preferences"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_HIDE_LOCKSCREEN_CONTENT = "hide_lockscreen_content"
    }
}
