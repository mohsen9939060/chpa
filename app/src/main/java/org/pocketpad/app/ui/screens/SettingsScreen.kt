package org.pocketpad.app.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.pocketpad.app.R
import org.pocketpad.app.i18n.AppLanguage
import org.pocketpad.app.identity.IdentityState
import org.pocketpad.app.identity.IdentityUi
import org.pocketpad.app.settings.AutoLock
import org.pocketpad.app.settings.ThemeMode
import org.pocketpad.app.settings.UiSettings
import org.pocketpad.app.stealth.AppDisguise

/** Language, security, appearance, app disguise and an honest note about this version. */
@Composable
fun SettingsScreen(
    ui: UiSettings,
    identity: IdentityUi,
    onLanguage: (AppLanguage) -> Unit,
    onTheme: (ThemeMode) -> Unit,
    onDisguise: (AppDisguise.Option) -> Unit,
    onAutoLock: (AutoLock) -> Unit,
    onLockNow: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(text = stringResource(R.string.settings_title), style = MaterialTheme.typography.titleLarge)

        SettingsCard(R.string.settings_language) {
            AppLanguage.entries.forEach { lang ->
                OptionRow(lang.nativeName, ui.language == lang) { onLanguage(lang) }
            }
        }

        SettingsCard(R.string.settings_identity, hint = R.string.settings_identity_hint) {
            when (identity.state) {
                IdentityState.READY -> CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = identity.fingerprint,
                        style = MaterialTheme.typography.titleLarge,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                IdentityState.LOADING -> Text(stringResource(R.string.identity_loading), style = MaterialTheme.typography.bodyMedium)
                IdentityState.ERROR -> Text(
                    stringResource(R.string.identity_error),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        SettingsCard(R.string.settings_security, hint = R.string.settings_security_hint) {
            Text(text = stringResource(R.string.settings_autolock), style = MaterialTheme.typography.titleMedium)
            OptionRow(stringResource(R.string.autolock_now), ui.autoLock == AutoLock.IMMEDIATE) { onAutoLock(AutoLock.IMMEDIATE) }
            OptionRow(stringResource(R.string.autolock_1), ui.autoLock == AutoLock.ONE_MINUTE) { onAutoLock(AutoLock.ONE_MINUTE) }
            OptionRow(stringResource(R.string.autolock_5), ui.autoLock == AutoLock.FIVE_MINUTES) { onAutoLock(AutoLock.FIVE_MINUTES) }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onLockNow) { Text(stringResource(R.string.settings_lock_now)) }
        }

        SettingsCard(R.string.settings_theme) {
            OptionRow(stringResource(R.string.theme_system), ui.theme == ThemeMode.SYSTEM) { onTheme(ThemeMode.SYSTEM) }
            OptionRow(stringResource(R.string.theme_light), ui.theme == ThemeMode.LIGHT) { onTheme(ThemeMode.LIGHT) }
            OptionRow(stringResource(R.string.theme_dark), ui.theme == ThemeMode.DARK) { onTheme(ThemeMode.DARK) }
        }

        SettingsCard(R.string.settings_disguise, hint = R.string.settings_disguise_hint) {
            OptionRow(stringResource(R.string.disguise_notes), ui.disguise == AppDisguise.Option.NOTES) {
                onDisguise(AppDisguise.Option.NOTES)
            }
            OptionRow(stringResource(R.string.disguise_calc), ui.disguise == AppDisguise.Option.CALCULATOR) {
                onDisguise(AppDisguise.Option.CALCULATOR)
            }
        }

        SettingsCard(R.string.settings_about) {
            Text(
                text = stringResource(R.string.about_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingsCard(
    @StringRes title: Int,
    @StringRes hint: Int? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = stringResource(title), style = MaterialTheme.typography.titleMedium)
            if (hint != null) {
                Text(
                    text = stringResource(hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun OptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(8.dp))
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
}
