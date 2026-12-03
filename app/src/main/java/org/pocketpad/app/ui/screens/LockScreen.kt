package org.pocketpad.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.pocketpad.app.R
import org.pocketpad.app.i18n.AppLanguage
import org.pocketpad.app.i18n.DigitFormat
import org.pocketpad.app.security.LockError
import org.pocketpad.app.security.LockStatus
import org.pocketpad.app.security.LockUi

/** Full-screen PIN entry used for first-time setup and for unlocking. */
@Composable
fun LockScreen(
    ui: LockUi,
    language: AppLanguage,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onSubmit: () -> Unit,
    onErase: () -> Unit,
) {
    var confirmErase by remember { mutableStateOf(false) }
    val title = when (ui.status) {
        LockStatus.SETUP -> R.string.lock_setup_title
        LockStatus.SETUP_CONFIRM -> R.string.lock_confirm_title
        else -> R.string.lock_unlock_title
    }
    PinEntryLayout(
        title = stringResource(title),
        hint = if (ui.status == LockStatus.SETUP) stringResource(R.string.lock_setup_hint) else null,
        entered = ui.entered,
        message = messageFor(ui),
        isError = ui.error != null && !ui.busy,
        enabled = !ui.busy,
        language = language,
        onDigit = onDigit,
        onBackspace = onBackspace,
        onSubmit = onSubmit,
    ) {
        if (ui.status == LockStatus.LOCKED) {
            TextButton(onClick = { confirmErase = true }, enabled = !ui.busy) {
                Text(stringResource(R.string.lock_erase), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (confirmErase) {
        PanicDialog(onConfirm = { confirmErase = false; onErase() }, onDismiss = { confirmErase = false })
    }
}

@Composable
private fun messageFor(ui: LockUi): String {
    if (ui.busy) return stringResource(R.string.lock_checking)
    return when (ui.error) {
        LockError.TOO_SHORT -> stringResource(R.string.err_short)
        LockError.MISMATCH -> stringResource(R.string.err_mismatch)
        LockError.WRONG_PIN -> stringResource(R.string.err_wrong)
        LockError.BLOCKED -> stringResource(R.string.err_blocked, ui.blockedMinutes)
        LockError.KEY_LOST -> stringResource(R.string.err_key_lost)
        LockError.STORAGE -> stringResource(R.string.err_storage)
        null -> ""
    }
}

/** Shared layout for every PIN screen: title, dots, message, keypad and optional extra content. */
@Composable
internal fun PinEntryLayout(
    title: String,
    hint: String?,
    entered: Int,
    message: String,
    isError: Boolean,
    enabled: Boolean,
    language: AppLanguage,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onSubmit: () -> Unit,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text = title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        if (hint != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = hint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(24.dp))
        PinDots(entered)
        Spacer(Modifier.height(16.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.height(44.dp),
        )
        Spacer(Modifier.height(8.dp))
        Keypad(language, enabled, onDigit, onBackspace, onSubmit)
        Spacer(Modifier.height(12.dp))
        extra()
    }
}

@Composable
private fun PinDots(entered: Int) {
    val shown = maxOf(entered, 6)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(shown) { index ->
            val color = if (index < entered) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            Box(modifier = Modifier.size(14.dp).background(color, CircleShape))
        }
    }
}

/** A phone keypad is always laid out left to right, even in Persian and Kurdish. */
@Composable
private fun Keypad(
    language: AppLanguage,
    enabled: Boolean,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onSubmit: () -> Unit,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            listOf("123", "456", "789").forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { d -> KeyButton(DigitFormat.format(language, d), enabled) { onDigit(d) } }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                KeyButton(stringResource(R.string.lock_delete), enabled) { onBackspace() }
                KeyButton(DigitFormat.format(language, '0'), enabled) { onDigit('0') }
                KeyButton(stringResource(R.string.lock_ok), enabled, accent = true) { onSubmit() }
            }
        }
    }
}

@Composable
private fun KeyButton(label: String, enabled: Boolean, accent: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (accent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(76.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = if (label.length > 1) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleLarge,
                maxLines = 1,
            )
        }
    }
}
