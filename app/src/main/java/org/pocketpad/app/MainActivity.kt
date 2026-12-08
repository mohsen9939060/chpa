package org.pocketpad.app

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import org.pocketpad.app.contacts.ContactsViewModel
import org.pocketpad.app.i18n.LocaleHelper
import org.pocketpad.app.identity.IdentityViewModel
import org.pocketpad.app.security.AppLock
import org.pocketpad.app.security.DuressViewModel
import org.pocketpad.app.security.LockViewModel
import org.pocketpad.app.settings.AppSettings
import org.pocketpad.app.settings.SettingsViewModel
import org.pocketpad.app.onion.OnionViewModel
import org.pocketpad.app.tor.TorViewModel
import org.pocketpad.app.ui.PadApp

/** Single activity hosting the whole Compose UI. */
class MainActivity : ComponentActivity() {

    /** Applies the language chosen inside the app before any resource is loaded. */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase, AppSettings(newBase).language))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Blocks screenshots and screen recording, and hides the content in the recent apps list.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val settingsViewModel: SettingsViewModel = viewModel()
            val lockViewModel: LockViewModel = viewModel()
            val identityViewModel: IdentityViewModel = viewModel()
            val duressViewModel: DuressViewModel = viewModel()
            val torViewModel: TorViewModel = viewModel()
            val onionViewModel: OnionViewModel = viewModel()
            val contactsViewModel: ContactsViewModel = viewModel()
            PadApp(
                viewModel = settingsViewModel,
                lockViewModel = lockViewModel,
                identityViewModel = identityViewModel,
                duressViewModel = duressViewModel,
                torViewModel = torViewModel,
                onionViewModel = onionViewModel,
                contactsViewModel = contactsViewModel,
                onLanguageChanged = {
                    // Recreating the activity must not trigger the auto-lock.
                    AppLock.get(this).expectRecreate()
                    recreate()
                },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        AppLock.get(this).onForeground(AppSettings(this).autoLock.millis, SystemClock.elapsedRealtime())
    }

    override fun onStop() {
        super.onStop()
        // Rotation and similar configuration changes also stop the activity; they must not lock.
        if (!isChangingConfigurations) {
            AppLock.get(this).onBackground(AppSettings(this).autoLock.millis, SystemClock.elapsedRealtime())
        }
    }
}
