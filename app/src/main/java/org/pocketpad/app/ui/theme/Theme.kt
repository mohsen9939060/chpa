package org.pocketpad.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import org.pocketpad.app.R
import org.pocketpad.app.i18n.AppLanguage
import org.pocketpad.app.settings.ThemeMode

/** Vazirmatn (regular and bold) covers Persian, Kurdish Sorani and Latin text. */
val PadFontFamily = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
)

private val Base = Typography()

val PadTypography = Typography(
    headlineSmall = Base.headlineSmall.copy(fontFamily = PadFontFamily, fontWeight = FontWeight.Bold),
    titleLarge = Base.titleLarge.copy(fontFamily = PadFontFamily, fontWeight = FontWeight.Bold),
    titleMedium = Base.titleMedium.copy(fontFamily = PadFontFamily, fontWeight = FontWeight.Bold),
    bodyLarge = Base.bodyLarge.copy(fontFamily = PadFontFamily),
    bodyMedium = Base.bodyMedium.copy(fontFamily = PadFontFamily),
    labelLarge = Base.labelLarge.copy(fontFamily = PadFontFamily),
    labelMedium = Base.labelMedium.copy(fontFamily = PadFontFamily),
)

/** Resolves the theme mode to a concrete dark or light decision. */
@Composable
fun isDarkTheme(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/** App theme: colors from the design tokens, plus an explicit layout direction for the language. */
@Composable
fun PadTheme(dark: Boolean, language: AppLanguage, content: @Composable () -> Unit) {
    val direction = if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = PadTypography,
            content = content,
        )
    }
}
