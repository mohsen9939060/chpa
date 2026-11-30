package org.pocketpad.app.i18n

import java.util.Locale

/**
 * Languages offered by the app.
 *
 * [nativeName] is always shown in the language itself so a person can find their own
 * language even when the interface is currently in another one.
 */
enum class AppLanguage(val tag: String, val nativeName: String, val isRtl: Boolean) {
    PERSIAN("fa", "فارسی", true),
    KURDISH("ckb", "کوردی سۆرانی", true),
    ENGLISH("en", "English", false);

    /** Locale for this language (BCP 47 tag, so the three-letter code "ckb" works). */
    val locale: Locale get() = Locale.forLanguageTag(tag)

    companion object {
        /** Returns the language for a stored tag, or null when the tag is unknown. */
        fun fromTag(tag: String?): AppLanguage? = entries.firstOrNull { it.tag == tag }

        /** First-run default: follow the phone language when supported, otherwise English. */
        fun systemDefault(): AppLanguage = when (Locale.getDefault().language) {
            "fa" -> PERSIAN
            "ckb", "ku" -> KURDISH
            else -> ENGLISH
        }
    }
}
