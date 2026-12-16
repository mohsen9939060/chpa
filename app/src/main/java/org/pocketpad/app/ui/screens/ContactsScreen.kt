package org.pocketpad.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.pocketpad.app.R
import org.pocketpad.app.contacts.ContactItem
import org.pocketpad.app.contacts.ContactTrust
import org.pocketpad.app.contacts.ContactsState
import org.pocketpad.app.contacts.ContactsUi
import org.pocketpad.app.session.AddResult
import org.pocketpad.app.session.CheckResult
import org.pocketpad.app.session.InviteResult

/** The Chats tab: buttons to invite or add someone, and the list of contacts. */
@Composable
fun ContactsScreen(
    ui: ContactsUi,
    onCreateInvite: (String, (InviteResult) -> Unit) -> Unit,
    onAddByInvite: (String, String, (AddResult) -> Unit) -> Unit,
    onCheck: (Long, (CheckResult) -> Unit) -> Unit,
) {
    var showCreate by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    var showScanner by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf("") }

    if (showScanner) {
        QrScannerScreen(
            onScanned = { text ->
                scanned = text
                showScanner = false
                showAdd = true
            },
            onCancel = {
                showScanner = false
                showAdd = true
            },
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(text = stringResource(R.string.chats_title), style = MaterialTheme.typography.titleLarge)
        Button(onClick = { showCreate = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.contacts_create_invite))
        }
        OutlinedButton(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.contacts_add_by_invite))
        }
        when {
            ui.state == ContactsState.ERROR -> Text(
                text = stringResource(R.string.contacts_error),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
            ui.state == ContactsState.LOADING -> Text(
                text = stringResource(R.string.contacts_loading),
                style = MaterialTheme.typography.bodyMedium,
            )
            ui.items.isEmpty() -> Text(
                text = stringResource(R.string.chats_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(ui.items, key = { it.id }) { item -> ContactCard(item, onCheck) }
            }
        }
    }

    if (showCreate) InviteCreateDialog(onCreate = onCreateInvite, onDismiss = { showCreate = false })
    if (showAdd) {
        InviteAddDialog(
            initialText = scanned,
            onScan = {
                showAdd = false
                showScanner = true
            },
            onAdd = onAddByInvite,
            onDismiss = {
                showAdd = false
                scanned = ""
            },
        )
    }
}

@Composable
private fun ContactCard(item: ContactItem, onCheck: (Long, (CheckResult) -> Unit) -> Unit) {
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<CheckResult?>(null) }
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
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                enabled = !checking,
                onClick = {
                    checking = true
                    result = null
                    onCheck(item.id) { r ->
                        checking = false
                        result = r
                    }
                },
            ) { Text(stringResource(R.string.contact_check)) }
            if (checking) {
                Text(text = stringResource(R.string.check_running), style = MaterialTheme.typography.bodyMedium)
            }
            val current = result
            if (current != null) {
                Text(
                    text = checkText(current),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (current == CheckResult.Reachable) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
