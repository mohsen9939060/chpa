package org.pocketpad.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.pocketpad.app.R
import org.pocketpad.app.contacts.ContactTrust
import org.pocketpad.app.contacts.ContactsState
import org.pocketpad.app.contacts.ContactsUi

/** The Chats tab: the list of contacts, or a message when there are none yet. */
@Composable
fun ContactsScreen(ui: ContactsUi) {
    when {
        ui.state == ContactsState.ERROR ->
            PlaceholderScreen(R.string.chats_title, R.string.contacts_error)
        ui.state == ContactsState.LOADING ->
            PlaceholderScreen(R.string.chats_title, R.string.contacts_loading)
        ui.items.isEmpty() ->
            PlaceholderScreen(R.string.chats_title, R.string.chats_empty)
        else -> Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text = stringResource(R.string.chats_title), style = MaterialTheme.typography.titleLarge)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(ui.items, key = { it.id }) { item ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(text = item.name, style = MaterialTheme.typography.titleMedium)
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = item.fingerprint,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                            Text(
                                text = stringResource(
                                    when (item.trust) {
                                        ContactTrust.UNVERIFIED -> R.string.trust_unverified
                                        ContactTrust.VERIFIED -> R.string.trust_verified
                                        ContactTrust.KEY_CHANGED -> R.string.trust_changed
                                    },
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (item.trust == ContactTrust.KEY_CHANGED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
