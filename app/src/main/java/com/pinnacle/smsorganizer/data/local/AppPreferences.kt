package com.pinnacle.smsorganizer.data.local

import android.content.Context
import com.pinnacle.smsorganizer.data.model.SmsCategory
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
    val hideNotificationContentOnLockScreen: Boolean = true,
    val hideExpiredOtps: Boolean = false,
    val mutedCategories: Set<SmsCategory> = setOf(SmsCategory.PROMOTIONS)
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
        val hideExpiredOtps = prefs.getBoolean(KEY_HIDE_EXPIRED_OTPS, false)
        val mutedRaw = prefs.getStringSet(KEY_MUTED_CATEGORIES, setOf(SmsCategory.PROMOTIONS.name)).orEmpty()
        val muted = mutedRaw.mapNotNull {
            try {
                SmsCategory.valueOf(it)
            } catch (_: IllegalArgumentException) {
                null
            }
        }.toSet()
        return UserSettings(
            themeMode = themeMode,
            hideNotificationContentOnLockScreen = hideOnLockScreen,
            hideExpiredOtps = hideExpiredOtps,
            mutedCategories = muted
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

    fun setHideExpiredOtps(hide: Boolean) {
        prefs.edit().putBoolean(KEY_HIDE_EXPIRED_OTPS, hide).apply()
        _settings.value = _settings.value.copy(hideExpiredOtps = hide)
    }

    fun setMutedCategories(categories: Set<SmsCategory>) {
        prefs.edit().putStringSet(KEY_MUTED_CATEGORIES, categories.map { it.name }.toSet()).apply()
        _settings.value = _settings.value.copy(mutedCategories = categories)
    }

    fun setCategoryMuted(category: SmsCategory, muted: Boolean) {
        val updated = if (muted) {
            _settings.value.mutedCategories + category
        } else {
            _settings.value.mutedCategories - category
        }
        prefs.edit().putStringSet(KEY_MUTED_CATEGORIES, updated.map { it.name }.toSet()).apply()
        _settings.value = _settings.value.copy(mutedCategories = updated)
    }

    companion object {
        private const val PREFS_NAME = "pinnacle_sms_preferences"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_HIDE_LOCKSCREEN_CONTENT = "hide_lockscreen_content"
        private const val KEY_HIDE_EXPIRED_OTPS = "hide_expired_otps"
        private const val KEY_MUTED_CATEGORIES = "muted_categories"
    }
}
