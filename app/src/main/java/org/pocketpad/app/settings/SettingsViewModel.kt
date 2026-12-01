package org.pocketpad.app.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.pocketpad.app.i18n.AppLanguage
import org.pocketpad.app.stealth.AppDisguise

/** Everything the settings screen shows. */
data class UiSettings(
    val language: AppLanguage,
    val theme: ThemeMode,
    val disguise: AppDisguise.Option,
    val autoLock: AutoLock,
)

/** Holds interface settings and writes changes through to storage. */
class SettingsViewModel(app: Application) : AndroidViewModel(app) {

    private val settings = AppSettings(app)

    private val _state = MutableStateFlow(
        UiSettings(settings.language, settings.theme, AppDisguise.current(app), settings.autoLock),
    )
    val state: StateFlow<UiSettings> = _state.asStateFlow()

    fun setLanguage(language: AppLanguage) {
        settings.language = language
        _state.update { it.copy(language = language) }
    }

    fun setTheme(theme: ThemeMode) {
        settings.theme = theme
        _state.update { it.copy(theme = theme) }
    }

    fun setAutoLock(autoLock: AutoLock) {
        settings.autoLock = autoLock
        _state.update { it.copy(autoLock = autoLock) }
    }

    fun setDisguise(option: AppDisguise.Option) {
        AppDisguise.apply(getApplication(), option)
        _state.update { it.copy(disguise = option) }
    }
}
