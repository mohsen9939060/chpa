package org.pocketpad.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import org.pocketpad.app.R
import org.pocketpad.app.session.AddResult
import org.pocketpad.app.session.CheckResult
import org.pocketpad.app.session.InviteResult

/** Asks who the invitation is for and shows the invitation text once it is created. */
@Composable
fun InviteCreateDialog(
    onCreate: (String, (InviteResult) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<InviteResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    val created = result as? InviteResult.Created

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.invite_create_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (created != null) {
                    Text(
                        text = stringResource(R.string.invite_created, created.minutes.toInt()),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    QrCodeImage(inviteText = created.text, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    Text(text = stringResource(R.string.invite_show_qr), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = created.text,
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                        fontFamily = FontFamily.Monospace,
                    )
                    TextButton(onClick = { ClipboardUtil.copy(context, "invitation", created.text) }) {
                        Text(stringResource(R.string.invite_copy))
                    }
                    Text(
                        text = stringResource(R.string.invite_warning),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it
                            result = null
                        },
                        label = { Text(stringResource(R.string.invite_name_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val current = result
                    if (current != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = createError(current),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (created != null) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.invite_done)) }
            } else {
                TextButton(
                    enabled = !busy && name.isNotBlank(),
                    onClick = {
                        busy = true
                        onCreate(name) { r ->
                            busy = false
                            result = r
                        }
                    },
                ) { Text(stringResource(R.string.invite_create_button)) }
            }
        },
        dismissButton = {
            if (created == null) {
                TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

@Composable
private fun createError(result: InviteResult): String = when (result) {
    is InviteResult.Created -> ""
    InviteResult.NeedReachable -> stringResource(R.string.need_reachable)
    InviteResult.BadName -> stringResource(R.string.invite_err_name)
    InviteResult.TooMany -> stringResource(R.string.invite_err_too_many)
    InviteResult.Locked -> stringResource(R.string.err_storage)
}

/** Asks for the invitation text and a name for the new contact, then connects through Tor. */
@Composable
fun InviteAddDialog(
    initialText: String,
    onScan: () -> Unit,
    onAdd: (String, String, (AddResult) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var text by remember(initialText) { mutableStateOf(initialText) }
    var name by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<AddResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    val added = result == AddResult.Added

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.invite_add_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (added) {
                    Text(text = stringResource(R.string.invite_added), style = MaterialTheme.typography.bodyMedium)
                } else {
                    OutlinedTextField(
                        value = text,
                        onValueChange = {
                            text = it
                            result = null
                        },
                        label = { Text(stringResource(R.string.invite_paste_label)) },
                        minLines = 3,
                        maxLines = 6,
                        enabled = !busy,
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row {
                        TextButton(
                            enabled = !busy,
                            onClick = {
                                ClipboardUtil.read(context)?.let {
                                    text = it
                                    result = null
                                }
                            },
                        ) { Text(stringResource(R.string.bridge_paste)) }
                        TextButton(enabled = !busy, onClick = onScan) { Text(stringResource(R.string.invite_scan_button)) }
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it
                            result = null
                        },
                        label = { Text(stringResource(R.string.invite_what_call)) },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    if (busy) {
                        Text(text = stringResource(R.string.invite_adding), style = MaterialTheme.typography.bodyMedium)
                    }
                    val current = result
                    if (current != null && current != AddResult.Added) {
                        Text(
                            text = addError(current),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (added) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.invite_done)) }
            } else {
                TextButton(
                    enabled = !busy && text.isNotBlank() && name.isNotBlank(),
                    onClick = {
                        busy = true
                        result = null
                        onAdd(text, name) { r ->
                            busy = false
                            result = r
                        }
                    },
                ) { Text(stringResource(R.string.invite_add_button)) }
            }
        },
        dismissButton = {
            if (!added) {
                TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

@Composable
private fun addError(result: AddResult): String = when (result) {
    AddResult.Added -> ""
    AddResult.InvalidInvite -> stringResource(R.string.invite_err_invalid)
    AddResult.BadName -> stringResource(R.string.invite_err_name)
    AddResult.NeedTor -> stringResource(R.string.check_need_tor)
    AddResult.NeedReachable -> stringResource(R.string.need_reachable)
    AddResult.AlreadyContact -> stringResource(R.string.invite_err_already)
    AddResult.NoAnswer -> stringResource(R.string.invite_err_no_answer)
    AddResult.Failed -> stringResource(R.string.invite_err_failed)
    AddResult.Locked -> stringResource(R.string.err_storage)
    AddResult.StorageError -> stringResource(R.string.invite_err_storage)
}

/** The text that describes the result of "Check connection". */
@Composable
internal fun checkText(result: CheckResult): String = when (result) {
    CheckResult.Reachable -> stringResource(R.string.check_ok)
    CheckResult.NoAnswer -> stringResource(R.string.check_no_answer)
    CheckResult.Failed -> stringResource(R.string.check_failed)
    CheckResult.NeedTor -> stringResource(R.string.check_need_tor)
    CheckResult.NeedReachable -> stringResource(R.string.need_reachable)
    CheckResult.NoKey -> stringResource(R.string.check_no_key)
    CheckResult.Locked -> stringResource(R.string.err_storage)
}
