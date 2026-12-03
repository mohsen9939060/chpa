package org.pocketpad.app.ui.screens

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.pocketpad.app.R
import org.pocketpad.app.i18n.AppLanguage
import org.pocketpad.app.security.DuressError
import org.pocketpad.app.security.DuressStep
import org.pocketpad.app.security.DuressUi

/** Full-screen entry for choosing the emergency PIN (enter, then repeat). */
@Composable
fun DuressSetupScreen(
    ui: DuressUi,
    language: AppLanguage,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
) {
    val message = when {
        ui.busy -> stringResource(R.string.lock_checking)
        ui.error == DuressError.TOO_SHORT -> stringResource(R.string.err_short)
        ui.error == DuressError.MISMATCH -> stringResource(R.string.err_mismatch)
        ui.error == DuressError.SAME_AS_PIN -> stringResource(R.string.err_same_as_pin)
        ui.error == DuressError.STORAGE -> stringResource(R.string.err_storage)
        else -> ""
    }
    PinEntryLayout(
        title = stringResource(
            if (ui.step == DuressStep.CONFIRM) R.string.duress_confirm_title else R.string.duress_enter_title,
        ),
        hint = if (ui.step == DuressStep.ENTER) stringResource(R.string.duress_enter_hint) else null,
        entered = ui.entered,
        message = message,
        isError = ui.error != null && !ui.busy,
        enabled = !ui.busy,
        language = language,
        onDigit = onDigit,
        onBackspace = onBackspace,
        onSubmit = onSubmit,
    ) {
        TextButton(onClick = onCancel, enabled = !ui.busy) { Text(stringResource(R.string.cancel)) }
    }
}
