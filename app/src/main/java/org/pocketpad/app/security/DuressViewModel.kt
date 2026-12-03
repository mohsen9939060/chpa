package org.pocketpad.app.security

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class DuressStep { ENTER, CONFIRM }

enum class DuressError { TOO_SHORT, MISMATCH, SAME_AS_PIN, STORAGE }

/** State of the emergency PIN settings and of the setup screen (only the PIN length, never the PIN). */
data class DuressUi(
    val configured: Boolean = false,
    val active: Boolean = false,
    val step: DuressStep = DuressStep.ENTER,
    val entered: Int = 0,
    val error: DuressError? = null,
    val busy: Boolean = false,
)

/** Drives setting, changing and removing the emergency PIN. Works only while the app is unlocked. */
class DuressViewModel(app: Application) : AndroidViewModel(app) {

    private val lock = AppLock.get(app)
    private val buffer = CharArray(LockViewModel.MAX_PIN)
    private var length = 0
    private var firstPin: CharArray? = null

    private val _state = MutableStateFlow(DuressUi())
    val state: StateFlow<DuressUi> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            lock.unlocked.collect { unlocked ->
                clearEntry()
                if (unlocked) {
                    val configured = withContext(Dispatchers.IO) { lock.isDuressConfigured() }
                    _state.value = DuressUi(configured = configured)
                } else {
                    _state.value = DuressUi()
                }
            }
        }
    }

    fun start() {
        clearEntry()
        _state.update { it.copy(active = true, step = DuressStep.ENTER, entered = 0, error = null, busy = false) }
    }

    fun cancel() {
        clearEntry()
        _state.update { it.copy(active = false, step = DuressStep.ENTER, entered = 0, error = null, busy = false) }
    }

    fun remove() {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { lock.removeDuressPin() }
            if (ok) _state.update { it.copy(configured = false) }
        }
    }

    fun onDigit(digit: Char) {
        val s = _state.value
        if (!s.active || s.busy || length >= LockViewModel.MAX_PIN) return
        buffer[length++] = digit
        _state.update { it.copy(entered = length, error = null) }
    }

    fun onBackspace() {
        val s = _state.value
        if (!s.active || s.busy || length == 0) return
        buffer[--length] = '\u0000'
        _state.update { it.copy(entered = length, error = null) }
    }

    fun onSubmit() {
        val s = _state.value
        if (!s.active || s.busy) return
        when (s.step) {
            DuressStep.ENTER -> {
                if (length < LockViewModel.MIN_PIN) {
                    _state.update { it.copy(error = DuressError.TOO_SHORT) }
                    return
                }
                firstPin = buffer.copyOf(length)
                clearBuffer()
                _state.update { it.copy(step = DuressStep.CONFIRM, entered = 0, error = null) }
            }
            DuressStep.CONFIRM -> confirm()
        }
    }

    private fun confirm() {
        val first = firstPin
        val second = buffer.copyOf(length)
        clearBuffer()
        if (first == null || !first.contentEquals(second)) {
            first?.fill('\u0000')
            second.fill('\u0000')
            firstPin = null
            _state.update { it.copy(step = DuressStep.ENTER, entered = 0, error = DuressError.MISMATCH) }
            return
        }
        first.fill('\u0000')
        firstPin = null
        _state.update { it.copy(entered = 0, busy = true, error = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                try {
                    lock.setDuressPin(second)
                } finally {
                    second.fill('\u0000')
                }
            }
            when (result) {
                is AppLock.DuressSetResult.Success ->
                    _state.update { DuressUi(configured = true) }
                is AppLock.DuressSetResult.SameAsPin ->
                    _state.update { it.copy(step = DuressStep.ENTER, entered = 0, busy = false, error = DuressError.SAME_AS_PIN) }
                is AppLock.DuressSetResult.Failure ->
                    _state.update { it.copy(step = DuressStep.ENTER, entered = 0, busy = false, error = DuressError.STORAGE) }
            }
        }
    }

    private fun clearBuffer() {
        buffer.fill('\u0000')
        length = 0
    }

    private fun clearEntry() {
        clearBuffer()
        firstPin?.fill('\u0000')
        firstPin = null
    }

    override fun onCleared() {
        clearEntry()
    }
}
