package org.pocketpad.app.security

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.pocketpad.app.security.vault.KeystoreSecretWrapper
import org.pocketpad.app.security.vault.LockoutPolicy
import org.pocketpad.app.security.vault.VaultCore
import org.pocketpad.app.security.vault.VaultKeyLostException
import org.pocketpad.app.security.vault.VaultStore

/**
 * Owns the PIN lock for the whole process: creating the PIN, unlocking, locking and the
 * attempt limiter. The data key lives only in memory while unlocked and is wiped on lock.
 */
class AppLock private constructor(context: Context) {

    sealed interface UnlockResult {
        data object Success : UnlockResult
        data class WrongPin(val failedAttempts: Int, val blockedUntilMs: Long) : UnlockResult
        data class Blocked(val untilMs: Long) : UnlockResult
        data object KeyLost : UnlockResult
    }

    private val store = VaultStore(context.applicationContext)
    private val wrapper = KeystoreSecretWrapper()
    private val stateLock = Any()

    private var dataKey: ByteArray? = null
    private var backgroundedAtMs = 0L
    private var skipNextBackground = false

    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    fun hasPin(): Boolean = store.exists()

    /** Time until which attempts are blocked (0 when not blocked or no vault). */
    fun blockedUntilMs(): Long = store.read()?.lockedUntilMs ?: 0L

    /** Creates the vault for a new [pin] and unlocks it. Slow (key derivation): call off the main thread. */
    fun createPin(pin: CharArray) {
        val created = VaultCore.create(pin, wrapper)
        store.write(created.record)
        replaceDataKey(created.dataKey)
    }

    /** Tries [pin]. Slow (key derivation): call off the main thread. */
    fun unlock(pin: CharArray, nowMs: Long = System.currentTimeMillis()): UnlockResult {
        val record = store.read() ?: return UnlockResult.KeyLost
        if (nowMs < record.lockedUntilMs) return UnlockResult.Blocked(record.lockedUntilMs)

        val key = try {
            VaultCore.open(pin, record, wrapper)
        } catch (e: VaultKeyLostException) {
            return UnlockResult.KeyLost
        }

        if (key == null) {
            val failed = record.failedAttempts + 1
            val until = nowMs + LockoutPolicy.delayMsAfterFailures(failed)
            store.write(record.withAttempts(failed, until))
            return UnlockResult.WrongPin(failed, until)
        }
        if (record.failedAttempts != 0 || record.lockedUntilMs != 0L) {
            store.write(record.withAttempts(0, 0L))
        }
        replaceDataKey(key)
        return UnlockResult.Success
    }

    /** Wipes the in-memory key and shows the lock screen. */
    fun lock() {
        synchronized(stateLock) {
            dataKey?.fill(0)
            dataKey = null
            backgroundedAtMs = 0L
            _unlocked.value = false
        }
    }

    /** Runs [block] with the data key while unlocked. The key must not be stored or leaked. */
    fun <T> withDataKey(block: (ByteArray) -> T): T? {
        val key = synchronized(stateLock) { dataKey?.copyOf() } ?: return null
        try {
            return block(key)
        } finally {
            key.fill(0)
        }
    }

    /** Call before recreating the activity on purpose (language change) so it does not lock. */
    fun expectRecreate() {
        synchronized(stateLock) { skipNextBackground = true }
    }

    /** The app left the screen. [autoLockMs] = 0 locks immediately. */
    fun onBackground(autoLockMs: Long, elapsedNowMs: Long) {
        val lockNow = synchronized(stateLock) {
            if (skipNextBackground) {
                skipNextBackground = false
                return
            }
            if (dataKey == null) return
            if (autoLockMs <= 0L) {
                true
            } else {
                backgroundedAtMs = elapsedNowMs
                false
            }
        }
        if (lockNow) lock()
    }

    /** The app came back to the screen. */
    fun onForeground(autoLockMs: Long, elapsedNowMs: Long) {
        val expired = synchronized(stateLock) {
            val away = backgroundedAtMs
            backgroundedAtMs = 0L
            away != 0L && elapsedNowMs - away >= autoLockMs
        }
        if (expired) lock()
    }

    private fun replaceDataKey(key: ByteArray) {
        synchronized(stateLock) {
            dataKey?.fill(0)
            dataKey = key
            _unlocked.value = true
        }
    }

    companion object {
        @Volatile
        private var instance: AppLock? = null

        fun get(context: Context): AppLock =
            instance ?: synchronized(this) {
                instance ?: AppLock(context.applicationContext).also { instance = it }
            }
    }
}
