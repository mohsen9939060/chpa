package org.pocketpad.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Column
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
import org.pocketpad.app.tor.BridgeError
import org.pocketpad.app.tor.BridgeSaveResult

/**
 * Asks the user to paste bridge lines (copied from Tor's Telegram bot or website), checks them and saves
 * them. After a successful save the clipboard is cleared so the lines do not stay there.
 */
@Composable
fun BridgeEditorDialog(
    onSave: (String, (BridgeSaveResult) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    var failure by remember { mutableStateOf<BridgeSaveResult?>(null) }
    var saving by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.bridge_dialog_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(text = stringResource(R.string.bridge_dialog_steps), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        failure = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4,
                    maxLines = 8,
                    textStyle = LocalTextStyle.current.copy(
                        fontFamily = FontFamily.Monospace,
                        textDirection = TextDirection.Ltr,
                    ),
                )
                TextButton(
                    onClick = {
                        readClipboard(context)?.let {
                            text = it
                            failure = null
                        }
                    },
                ) { Text(stringResource(R.string.bridge_paste)) }
                val current = failure
                if (current != null) {
                    Text(
                        text = failureText(current),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving && text.isNotBlank(),
                onClick = {
                    saving = true
                    onSave(text) { result ->
                        saving = false
                        if (result is BridgeSaveResult.Saved) {
                            clearClipboard(context)
                            onDismiss()
                        } else {
                            failure = result
                        }
                    }
                },
            ) { Text(stringResource(R.string.bridge_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun failureText(result: BridgeSaveResult): String = when (result) {
    is BridgeSaveResult.Saved -> ""
    is BridgeSaveResult.StorageError -> stringResource(R.string.bridge_err_storage)
    is BridgeSaveResult.Invalid -> when (result.error) {
        BridgeError.EMPTY -> stringResource(R.string.bridge_err_empty)
        BridgeError.TOO_MANY -> stringResource(R.string.bridge_err_too_many)
        BridgeError.TOO_LONG -> stringResource(R.string.bridge_err_long, result.line)
        BridgeError.UNSUPPORTED_TRANSPORT -> stringResource(R.string.bridge_err_unsupported, result.line)
        BridgeError.INVALID_ADDRESS -> stringResource(R.string.bridge_err_address, result.line)
        BridgeError.INVALID_FINGERPRINT -> stringResource(R.string.bridge_err_fingerprint, result.line)
        BridgeError.MISSING_CERT -> stringResource(R.string.bridge_err_cert, result.line)
        BridgeError.INVALID_PARAMETER -> stringResource(R.string.bridge_err_param, result.line)
    }
}

private fun readClipboard(context: Context): String? {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = manager.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
}

private fun clearClipboard(context: Context) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        manager.clearPrimaryClip()
    } else {
        manager.setPrimaryClip(ClipData.newPlainText("", ""))
    }
}
