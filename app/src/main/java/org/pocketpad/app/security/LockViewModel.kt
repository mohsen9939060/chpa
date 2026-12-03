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

enum class LockStatus { SETUP, SETUP_CONFIRM, LOCKED, UNLOCKED }

enum class LockError { TOO_SHORT, MISMATCH, WRONG_PIN, BLOCKED, KEY_LOST, STORAGE }

/** What the lock screen shows. The PIN itself is never part of this state, only its length. */
data class LockUi(
    val status: LockStatus,
    val entered: Int = 0,
    val error: LockError? = null,
    val blockedMinutes: Int = 0,
    val busy: Boolean = false,
)

/** Collects PIN digits and drives setup and unlock through [AppLock]. */
class LockViewModel(app: Application) : AndroidViewModel(app) {

    private val lock = AppLock.get(app)
    private val buffer = CharArray(MAX_PIN)
    private var length = 0
    private var firstPin: CharArray? = null

    private val _state = MutableStateFlow(lockedState())
    val state: StateFlow<LockUi> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            lock.unlocked.collect { unlocked ->
                clearEntry()
                _state.value = if (unlocked) LockUi(LockStatus.UNLOCKED) else lockedState()
            }
        }
    }

    fun onDigit(digit: Char) {
        val s = _state.value
        if (s.busy || s.status == LockStatus.UNLOCKED || length >= MAX_PIN) return
        buffer[length++] = digit
        _state.update { it.copy(entered = length, error = null) }
    }

    fun onBackspace() {
        val s = _state.value
        if (s.busy || length == 0) return
        buffer[--length] = '\u0000'
        _state.update { it.copy(entered = length, error = null) }
    }

    fun onSubmit() {
        val s = _state.value
        if (s.busy) return
        when (s.status) {
            LockStatus.SETUP -> submitSetup()
            LockStatus.SETUP_CONFIRM -> submitConfirm()
            LockStatus.LOCKED -> submitUnlock()
            LockStatus.UNLOCKED -> Unit
        }
    }

    /** Locks the app right now (from settings). */
    fun lockNow() = lock.lock()

    /** Erases everything on this phone. The lock screen then shows first-time setup again. */
    fun panicWipe() {
        viewModelScope.launch(Dispatchers.IO) { lock.panicWipe() }
    }

    private fun submitSetup() {
        if (length < MIN_PIN) {
            _state.update { it.copy(error = LockError.TOO_SHORT) }
            return
        }
        firstPin = buffer.copyOf(length)
        clearBuffer()
        _state.update { it.copy(status = LockStatus.SETUP_CONFIRM, entered = 0, error = null) }
    }

    private fun submitConfirm() {
        val first = firstPin
        val second = buffer.copyOf(length)
        clearBuffer()
        if (first == null || !first.contentEquals(second)) {
            first?.fill('\u0000')
            second.fill('\u0000')
            firstPin = null
            _state.value = LockUi(LockStatus.SETUP, error = LockError.MISMATCH)
            return
        }
        first.fill('\u0000')
        firstPin = null
        _state.update { it.copy(entered = 0, busy = true, error = null) }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.Default) {
                try {
                    lock.createPin(second)
                    true
                } catch (e: Exception) {
                    false
                } finally {
                    second.fill('\u0000')
                }
            }
            // On success the unlocked flow moves the screen on; on failure stay on setup.
            if (!ok) _state.value = LockUi(LockStatus.SETUP, error = LockError.STORAGE)
        }
    }

    private fun submitUnlock() {
        if (length == 0) return
        val pin = buffer.copyOf(length)
        clearBuffer()
        _state.update { it.copy(entered = 0, busy = true, error = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                try {
                    lock.unlock(pin)
                } finally {
                    pin.fill('\u0000')
                }
            }
            val now = System.currentTimeMillis()
            when (result) {
                is AppLock.UnlockResult.Success -> Unit
                is AppLock.UnlockResult.WrongPin -> showFailure(result.blockedUntilMs, now, LockError.WRONG_PIN)
                is AppLock.UnlockResult.Blocked -> showFailure(result.untilMs, now, LockError.BLOCKED)
                is AppLock.UnlockResult.KeyLost ->
                    _state.value = LockUi(LockStatus.LOCKED, error = LockError.KEY_LOST)
            }
        }
    }

    private fun showFailure(blockedUntilMs: Long, now: Long, plainError: LockError) {
        val minutes = ((blockedUntilMs - now + 59_999L) / 60_000L).toInt()
        _state.value = if (blockedUntilMs > now) {
            LockUi(LockStatus.LOCKED, error = LockError.BLOCKED, blockedMinutes = minutes.coerceAtLeast(1))
        } else {
            LockUi(LockStatus.LOCKED, error = plainError)
        }
    }

    private fun lockedState(): LockUi {
        if (!lock.hasPin()) return LockUi(LockStatus.SETUP)
        val until = lock.blockedUntilMs()
        val now = System.currentTimeMillis()
        return if (until > now) {
            val minutes = ((until - now + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
            LockUi(LockStatus.LOCKED, error = LockError.BLOCKED, blockedMinutes = minutes)
        } else {
            LockUi(LockStatus.LOCKED)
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
        // The screen was closed for good (not a rotation): drop the key from memory.
        lock.lock()
    }

    companion object {
        const val MIN_PIN = 6
        const val MAX_PIN = 12
    }
}
