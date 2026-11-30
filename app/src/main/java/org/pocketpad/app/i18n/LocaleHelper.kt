package org.pocketpad.app.i18n

import android.content.Context
import android.content.res.Configuration

/** Applies the language chosen inside the app, independent of the phone language. */
object LocaleHelper {

    /**
     * Returns a context whose resources and layout direction use [language].
     * Call it from `Activity.attachBaseContext`.
     */
    fun wrap(base: Context, language: AppLanguage): Context {
        val config = Configuration(base.resources.configuration)
        config.setLocale(language.locale)
        config.setLayoutDirection(language.locale)
        return base.createConfigurationContext(config)
    }
}
