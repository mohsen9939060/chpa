package org.pocketpad.app.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.pocketpad.app.R
import org.pocketpad.app.i18n.AppLanguage
import org.pocketpad.app.identity.IdentityState
import org.pocketpad.app.onion.OnionPhase
import org.pocketpad.app.onion.OnionUi
import org.pocketpad.app.onion.SelfTestState
import org.pocketpad.app.identity.IdentityUi
import org.pocketpad.app.security.DuressUi
import org.pocketpad.app.settings.AutoLock
import org.pocketpad.app.settings.ThemeMode
import org.pocketpad.app.settings.UiSettings
import org.pocketpad.app.stealth.AppDisguise
import org.pocketpad.app.tor.BridgeMode
import org.pocketpad.app.tor.BridgeRegion
import org.pocketpad.app.tor.BridgeSaveResult
import org.pocketpad.app.tor.BridgeStage
import org.pocketpad.app.tor.BridgeUi
import org.pocketpad.app.tor.TorPhase
import org.pocketpad.app.tor.TorUi

/** Language, security, appearance, app disguise and an honest note about this version. */
@Composable
fun SettingsScreen(
    ui: UiSettings,
    identity: IdentityUi,
    duress: DuressUi,
    tor: TorUi,
    bridge: BridgeUi,
    onion: OnionUi,
    onLanguage: (AppLanguage) -> Unit,
    onTheme: (ThemeMode) -> Unit,
    onDisguise: (AppDisguise.Option) -> Unit,
    onAutoLock: (AutoLock) -> Unit,
    onLockNow: () -> Unit,
    onDuressStart: () -> Unit,
    onDuressRemove: () -> Unit,
    onPanic: () -> Unit,
    onTorToggle: () -> Unit,
    onBridgeMode: (BridgeMode) -> Unit,
    onBridgeRegion: (BridgeRegion) -> Unit,
    onSaveBridges: (String, (BridgeSaveResult) -> Unit) -> Unit,
    onRemoveBridges: () -> Unit,
    onOnionToggle: () -> Unit,
    onOnionTest: () -> Unit,
) {
    var confirmPanic by remember { mutableStateOf(false) }
    var showBridgeEditor by remember { mutableStateOf(false) }
    val context = LocalContext.current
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

        SettingsCard(R.string.settings_connection, hint = R.string.settings_connection_hint) {
            val torBusy = tor.phase == TorPhase.STOPPING
            Text(
                text = when (tor.phase) {
                    TorPhase.OFF -> stringResource(R.string.tor_off)
                    TorPhase.STARTING -> stringResource(R.string.tor_starting)
                    TorPhase.CONNECTING -> stringResource(
                        when (tor.stage) {
                            BridgeStage.DIRECT -> R.string.tor_connecting
                            BridgeStage.SNOWFLAKE -> R.string.tor_connecting_snowflake
                            BridgeStage.CUSTOM -> R.string.tor_connecting_custom
                            BridgeStage.OBFS4 -> R.string.tor_connecting_obfs4
                        },
                        tor.percent,
                    )
                    TorPhase.CONNECTED -> stringResource(R.string.tor_connected)
                    TorPhase.STOPPING -> stringResource(R.string.tor_stopping)
                    TorPhase.ERROR -> stringResource(R.string.tor_error)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = if (tor.phase == TorPhase.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            if (tor.phase == TorPhase.CONNECTING || tor.phase == TorPhase.STARTING) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { tor.percent / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (tor.clockSkewSeconds != 0L) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.tor_clock_skew),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onTorToggle, enabled = !torBusy) {
                Text(
                    stringResource(
                        if (tor.phase == TorPhase.OFF || tor.phase == TorPhase.ERROR) R.string.tor_connect_button
                        else R.string.tor_disconnect_button,
                    ),
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(text = stringResource(R.string.settings_bridge_method), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(R.string.settings_bridge_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OptionRow(stringResource(R.string.bridge_auto), bridge.mode == BridgeMode.AUTO) { onBridgeMode(BridgeMode.AUTO) }
            OptionRow(stringResource(R.string.bridge_direct), bridge.mode == BridgeMode.DIRECT) { onBridgeMode(BridgeMode.DIRECT) }
            OptionRow(stringResource(R.string.bridge_snowflake), bridge.mode == BridgeMode.SNOWFLAKE) { onBridgeMode(BridgeMode.SNOWFLAKE) }
            OptionRow(stringResource(R.string.bridge_obfs4), bridge.mode == BridgeMode.OBFS4) { onBridgeMode(BridgeMode.OBFS4) }
            OptionRow(stringResource(R.string.bridge_custom), bridge.mode == BridgeMode.CUSTOM) { onBridgeMode(BridgeMode.CUSTOM) }
            Spacer(Modifier.height(8.dp))
            Text(text = stringResource(R.string.settings_bridge_region), style = MaterialTheme.typography.titleMedium)
            OptionRow(stringResource(R.string.region_iran), bridge.region == BridgeRegion.IRAN) { onBridgeRegion(BridgeRegion.IRAN) }
            OptionRow(stringResource(R.string.region_other), bridge.region == BridgeRegion.OTHER) { onBridgeRegion(BridgeRegion.OTHER) }
            Spacer(Modifier.height(16.dp))
            Text(text = stringResource(R.string.bridge_custom), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(R.string.bridge_custom_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (bridge.customCount > 0) stringResource(R.string.bridge_count, bridge.customCount) else stringResource(R.string.bridge_none),
                style = MaterialTheme.typography.bodyLarge,
                color = if (bridge.mode == BridgeMode.CUSTOM && bridge.customCount == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { openLink(context, TELEGRAM_BOT_URL) }) { Text(stringResource(R.string.bridge_get_telegram)) }
            OutlinedButton(onClick = { openLink(context, BRIDGES_WEB_URL) }) { Text(stringResource(R.string.bridge_get_web)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { showBridgeEditor = true }) { Text(stringResource(R.string.bridge_add)) }
                if (bridge.customCount > 0) {
                    TextButton(onClick = onRemoveBridges) { Text(stringResource(R.string.bridge_remove)) }
                }
            }
        }

        SettingsCard(R.string.settings_onion, hint = R.string.settings_onion_hint) {
            val torConnected = tor.phase == TorPhase.CONNECTED
            if (!torConnected && onion.phase == OnionPhase.OFF) {
                Text(text = stringResource(R.string.onion_need_tor), style = MaterialTheme.typography.bodyMedium)
            }
            Text(
                text = when (onion.phase) {
                    OnionPhase.OFF -> stringResource(R.string.onion_off)
                    OnionPhase.PUBLISHING -> stringResource(R.string.onion_publishing)
                    OnionPhase.PUBLISHED -> stringResource(R.string.onion_published)
                    OnionPhase.ERROR -> stringResource(R.string.onion_error)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = if (onion.phase == OnionPhase.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            if (onion.phase == OnionPhase.PUBLISHED && onion.address != null) {
                Spacer(Modifier.height(8.dp))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = onion.address,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(if (onion.uploaded) R.string.onion_uploaded else R.string.onion_uploading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = onOnionToggle,
                    enabled = onion.phase != OnionPhase.PUBLISHING && (torConnected || onion.phase == OnionPhase.PUBLISHED),
                ) {
                    Text(stringResource(if (onion.phase == OnionPhase.PUBLISHED) R.string.onion_stop_button else R.string.onion_publish_button))
                }
                if (onion.phase == OnionPhase.PUBLISHED) {
                    OutlinedButton(onClick = onOnionTest, enabled = onion.selfTest != SelfTestState.RUNNING) {
                        Text(stringResource(R.string.onion_test_button))
                    }
                }
            }
            if (onion.phase == OnionPhase.PUBLISHED && onion.selfTest != SelfTestState.IDLE) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(
                        when (onion.selfTest) {
                            SelfTestState.RUNNING -> R.string.onion_test_running
                            SelfTestState.OK -> R.string.onion_test_ok
                            else -> R.string.onion_test_failed
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (onion.selfTest == SelfTestState.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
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

        SettingsCard(R.string.settings_emergency) {
            Text(text = stringResource(R.string.settings_duress_title), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(R.string.settings_duress_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(if (duress.configured) R.string.duress_status_set else R.string.duress_status_unset),
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = onDuressStart) {
                    Text(stringResource(if (duress.configured) R.string.duress_change_button else R.string.duress_set_button))
                }
                if (duress.configured) {
                    TextButton(onClick = onDuressRemove) { Text(stringResource(R.string.duress_remove_button)) }
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(text = stringResource(R.string.settings_panic_title), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(R.string.settings_panic_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { confirmPanic = true },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) { Text(stringResource(R.string.panic_button)) }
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
    if (showBridgeEditor) {
        BridgeEditorDialog(onSave = onSaveBridges, onDismiss = { showBridgeEditor = false })
    }
    if (confirmPanic) {
        PanicDialog(
            onConfirm = {
                confirmPanic = false
                onPanic()
            },
            onDismiss = { confirmPanic = false },
        )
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

/** Official Tor Project places to ask for bridges (checked on support.torproject.org). */
private const val TELEGRAM_BOT_URL = "https://t.me/GetBridgesBot"
private const val BRIDGES_WEB_URL = "https://bridges.torproject.org/"

/** Opens [url] in the app that handles it (Telegram or a browser). Does nothing if there is none. */
private fun openLink(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        // No app can open the link.
    }
}
