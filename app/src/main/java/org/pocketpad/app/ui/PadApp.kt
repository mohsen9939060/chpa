package org.pocketpad.app.ui

import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import org.pocketpad.app.R
import org.pocketpad.app.contacts.ContactsUi
import org.pocketpad.app.contacts.ContactsViewModel
import org.pocketpad.app.identity.IdentityUi
import org.pocketpad.app.identity.IdentityViewModel
import org.pocketpad.app.security.DuressUi
import org.pocketpad.app.security.DuressViewModel
import org.pocketpad.app.security.LockStatus
import org.pocketpad.app.security.LockViewModel
import org.pocketpad.app.settings.SettingsViewModel
import org.pocketpad.app.settings.UiSettings
import org.pocketpad.app.onion.OnionUi
import org.pocketpad.app.onion.OnionViewModel
import org.pocketpad.app.tor.BridgeUi
import org.pocketpad.app.tor.TorUi
import org.pocketpad.app.tor.TorViewModel
import org.pocketpad.app.ui.screens.ContactsScreen
import org.pocketpad.app.ui.screens.DuressSetupScreen
import org.pocketpad.app.ui.screens.LockScreen
import org.pocketpad.app.ui.screens.PlaceholderScreen
import org.pocketpad.app.ui.screens.SettingsScreen
import org.pocketpad.app.ui.theme.PadTheme
import org.pocketpad.app.ui.theme.isDarkTheme

private enum class HomeTab(val route: String, @StringRes val label: Int, @DrawableRes val icon: Int) {
    CHATS("chats", R.string.tab_chats, R.drawable.ic_nav_chat),
    BOARD("board", R.string.tab_board, R.drawable.ic_nav_board),
    SETTINGS("settings", R.string.tab_settings, R.drawable.ic_nav_settings),
}

/** Root composable: theme, system bars, the PIN lock gate and the three-tab navigation. */
@Composable
fun PadApp(
    viewModel: SettingsViewModel,
    lockViewModel: LockViewModel,
    identityViewModel: IdentityViewModel,
    duressViewModel: DuressViewModel,
    torViewModel: TorViewModel,
    onionViewModel: OnionViewModel,
    contactsViewModel: ContactsViewModel,
    onLanguageChanged: () -> Unit,
) {
    val ui by viewModel.state.collectAsState()
    val lockUi by lockViewModel.state.collectAsState()
    val identityUi by identityViewModel.state.collectAsState()
    val duressUi by duressViewModel.state.collectAsState()
    val torUi by torViewModel.state.collectAsState()
    val bridgeUi by torViewModel.bridge.collectAsState()
    val onionUi by onionViewModel.state.collectAsState()
    val contactsUi by contactsViewModel.state.collectAsState()
    val dark = isDarkTheme(ui.theme)
    SystemBarsEffect(dark)
    PadTheme(dark = dark, language = ui.language) {
        if (lockUi.status == LockStatus.UNLOCKED) {
            if (duressUi.active) {
                DuressSetupScreen(
                    ui = duressUi,
                    language = ui.language,
                    onDigit = duressViewModel::onDigit,
                    onBackspace = duressViewModel::onBackspace,
                    onSubmit = duressViewModel::onSubmit,
                    onCancel = duressViewModel::cancel,
                )
            } else {
                PadScaffold(viewModel, lockViewModel, duressViewModel, torViewModel, onionViewModel, contactsViewModel, ui, identityUi, duressUi, torUi, bridgeUi, onionUi, contactsUi, onLanguageChanged)
            }
        } else {
            LockScreen(
                ui = lockUi,
                language = ui.language,
                onDigit = lockViewModel::onDigit,
                onBackspace = lockViewModel::onBackspace,
                onSubmit = lockViewModel::onSubmit,
                onErase = lockViewModel::panicWipe,
            )
        }
    }
}

/** Keeps status and navigation bar icons readable when the in-app theme differs from the system. */
@Composable
private fun SystemBarsEffect(dark: Boolean) {
    val activity = LocalContext.current as ComponentActivity
    DisposableEffect(dark) {
        val transparent = android.graphics.Color.TRANSPARENT
        val style = if (dark) {
            SystemBarStyle.dark(transparent)
        } else {
            SystemBarStyle.light(transparent, transparent)
        }
        activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        onDispose { }
    }
}

@Composable
private fun PadScaffold(
    viewModel: SettingsViewModel,
    lockViewModel: LockViewModel,
    duressViewModel: DuressViewModel,
    torViewModel: TorViewModel,
    onionViewModel: OnionViewModel,
    contactsViewModel: ContactsViewModel,
    ui: UiSettings,
    identity: IdentityUi,
    duress: DuressUi,
    tor: TorUi,
    bridge: BridgeUi,
    onion: OnionUi,
    contacts: ContactsUi,
    onLanguageChanged: () -> Unit,
) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar {
                HomeTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = route == tab.route,
                        onClick = {
                            nav.navigate(tab.route) {
                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                        label = { Text(stringResource(tab.label)) },
                    )
                }
            }
        },
    ) { inner ->
        NavHost(
            navController = nav,
            startDestination = HomeTab.CHATS.route,
            modifier = Modifier.padding(inner),
        ) {
            composable(HomeTab.CHATS.route) {
                ContactsScreen(
                    ui = contacts,
                    onCreateInvite = contactsViewModel::createInvite,
                    onAddByInvite = contactsViewModel::addByInvite,
                    onCheck = contactsViewModel::check,
                )
            }
            composable(HomeTab.BOARD.route) { PlaceholderScreen(R.string.board_title, R.string.board_empty) }
            composable(HomeTab.SETTINGS.route) {
                SettingsScreen(
                    ui = ui,
                    identity = identity,
                    duress = duress,
                    tor = tor,
                    bridge = bridge,
                    onion = onion,
                    onLanguage = { language ->
                        if (language != ui.language) {
                            viewModel.setLanguage(language)
                            onLanguageChanged()
                        }
                    },
                    onTheme = viewModel::setTheme,
                    onDisguise = viewModel::setDisguise,
                    onAutoLock = viewModel::setAutoLock,
                    onLockNow = lockViewModel::lockNow,
                    onDuressStart = duressViewModel::start,
                    onDuressRemove = duressViewModel::remove,
                    onPanic = lockViewModel::panicWipe,
                    onTorToggle = torViewModel::toggle,
                    onBridgeMode = torViewModel::setBridgeMode,
                    onBridgeRegion = torViewModel::setBridgeRegion,
                    onSaveBridges = torViewModel::saveBridges,
                    onRemoveBridges = torViewModel::removeBridges,
                    onOnionToggle = onionViewModel::toggle,
                    onOnionTest = onionViewModel::selfTest,
                )
            }
        }
    }
}
