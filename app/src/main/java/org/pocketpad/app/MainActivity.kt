package org.pocketpad.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import org.pocketpad.app.i18n.LocaleHelper
import org.pocketpad.app.settings.AppSettings
import org.pocketpad.app.settings.SettingsViewModel
import org.pocketpad.app.ui.PadApp

/** Single activity hosting the whole Compose UI. */
class MainActivity : ComponentActivity() {

    /** Applies the language chosen inside the app before any resource is loaded. */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase, AppSettings(newBase).language))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val settingsViewModel: SettingsViewModel = viewModel()
            PadApp(viewModel = settingsViewModel, onLanguageChanged = { recreate() })
        }
    }
}
