package org.pocketpad.app.settings

import android.content.Context
import android.content.SharedPreferences
import org.pocketpad.app.i18n.AppLanguage

/** Light, dark, or follow the system. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** How long the app may stay in the background before it locks again. */
enum class AutoLock(val millis: Long) {
    IMMEDIATE(0L),
    ONE_MINUTE(60_000L),
    FIVE_MINUTES(300_000L),
}

/**
 * Non-sensitive interface preferences (language, theme and auto-lock delay only).
 *
 * Stored in plain SharedPreferences on purpose: nothing here identifies the person.
 * Anything sensitive must go to the encrypted database introduced in Step 2.
 */
class AppSettings(context: Context) {

    private val prefs: SharedPreferences =
        (context.applicationContext ?: context).getSharedPreferences(FILE, Context.MODE_PRIVATE)

    var language: AppLanguage
        get() = AppLanguage.fromTag(prefs.getString(KEY_LANGUAGE, null)) ?: AppLanguage.systemDefault()
        set(value) {
            prefs.edit().putString(KEY_LANGUAGE, value.tag).apply()
        }

    var theme: ThemeMode
        get() = runCatching { ThemeMode.valueOf(prefs.getString(KEY_THEME, null) ?: "") }
            .getOrDefault(ThemeMode.SYSTEM)
        set(value) {
            prefs.edit().putString(KEY_THEME, value.name).apply()
        }

    var autoLock: AutoLock
        get() = runCatching { AutoLock.valueOf(prefs.getString(KEY_AUTO_LOCK, null) ?: "") }
            .getOrDefault(AutoLock.IMMEDIATE)
        set(value) {
            prefs.edit().putString(KEY_AUTO_LOCK, value.name).apply()
        }

    private companion object {
        const val FILE = "ui_prefs"
        const val KEY_LANGUAGE = "language"
        const val KEY_THEME = "theme"
        const val KEY_AUTO_LOCK = "auto_lock"
    }
}
