package org.pocketpad.app.i18n

/** Shows digits in the script of the chosen language (Persian and Kurdish use different forms). */
object DigitFormat {
    fun format(language: AppLanguage, digit: Char): String {
        val n = digit - '0'
        return when (language) {
            AppLanguage.PERSIAN -> ('\u06F0' + n).toString()
            AppLanguage.KURDISH -> ('\u0660' + n).toString()
            AppLanguage.ENGLISH -> digit.toString()
        }
    }
}
