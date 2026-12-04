package org.pocketpad.app.settings

import android.content.Context
import android.content.SharedPreferences
import org.pocketpad.app.i18n.AppLanguage
import org.pocketpad.app.tor.BridgeMode
import org.pocketpad.app.tor.BridgeRegion

/** Light, dark, or follow the system. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** How long the app may stay in the background before it locks again. */
enum class AutoLock(val millis: Long) {
    IMMEDIATE(0L),
    ONE_MINUTE(60_000L),
    FIVE_MINUTES(300_000L),
}

/**
 * Non-sensitive interface preferences (language, theme, auto-lock delay and the bridge choice only).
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

    /** How to reach Tor: automatic (direct, then bridges), direct only, or a fixed bridge type. */
    var bridgeMode: BridgeMode
        get() = runCatching { BridgeMode.valueOf(prefs.getString(KEY_BRIDGE_MODE, null) ?: "") }
            .getOrDefault(BridgeMode.AUTO)
        set(value) {
            prefs.edit().putString(KEY_BRIDGE_MODE, value.name).apply()
        }

    /** Which built-in bridge list to use. The first guess follows the interface language. */
    var bridgeRegion: BridgeRegion
        get() = runCatching { BridgeRegion.valueOf(prefs.getString(KEY_BRIDGE_REGION, null) ?: "") }
            .getOrDefault(
                if (language == AppLanguage.ENGLISH) BridgeRegion.OTHER else BridgeRegion.IRAN,
            )
        set(value) {
            prefs.edit().putString(KEY_BRIDGE_REGION, value.name).apply()
        }

    private companion object {
        const val FILE = "ui_prefs"
        const val KEY_LANGUAGE = "language"
        const val KEY_THEME = "theme"
        const val KEY_AUTO_LOCK = "auto_lock"
        const val KEY_BRIDGE_MODE = "bridge_mode"
        const val KEY_BRIDGE_REGION = "bridge_region"
    }
}
