package org.pocketpad.app.security

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.pocketpad.app.data.AppData
import org.pocketpad.app.onion.OnionManager
import org.pocketpad.app.session.SessionState
import org.pocketpad.app.tor.TorManager
import org.pocketpad.app.security.vault.KeystoreSecretWrapper
import org.pocketpad.app.security.vault.LockoutPolicy
import org.pocketpad.app.security.vault.VaultCore
import org.pocketpad.app.security.vault.VaultKeyLostException
import org.pocketpad.app.security.vault.VaultStore

/**
 * Owns the PIN lock for the whole process: creating the PIN, unlocking, locking, the attempt
 * limiter, the emergency PIN and the panic wipe. The data key lives only in memory while
 * unlocked and is wiped on lock.
 */
class AppLock private constructor(context: Context) {

    sealed interface UnlockResult {
        data object Success : UnlockResult
        data class WrongPin(val failedAttempts: Int, val blockedUntilMs: Long) : UnlockResult
        data class Blocked(val untilMs: Long) : UnlockResult
        data object KeyLost : UnlockResult
    }

    sealed interface DuressSetResult {
        data object Success : DuressSetResult
        data object SameAsPin : DuressSetResult
        data object Failure : DuressSetResult
    }

    private val appContext = context.applicationContext
    private val store = VaultStore(appContext)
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

    /**
     * Tries [pin]. Slow (key derivation): call off the main thread.
     *
     * If [pin] is the emergency PIN, all real data and keys are destroyed and a fresh, empty profile
     * is opened with that PIN. The result is then [UnlockResult.Success], exactly like a normal unlock.
     */
    fun unlock(pin: CharArray, nowMs: Long = System.currentTimeMillis()): UnlockResult {
        val record = store.read() ?: return UnlockResult.KeyLost
        if (nowMs < record.lockedUntilMs) return UnlockResult.Blocked(record.lockedUntilMs)

        val key = try {
            VaultCore.open(pin, record, wrapper)
        } catch (e: VaultKeyLostException) {
            return UnlockResult.KeyLost
        }

        if (key == null) {
            // Always runs when a slot exists, so a wrong PIN and the emergency PIN take equally long.
            val isEmergency = try {
                VaultCore.matchesDuress(pin, record, wrapper)
            } catch (e: VaultKeyLostException) {
                false
            }
            if (isEmergency) {
                startFreshProfile(pin)
                return UnlockResult.Success
            }
            val failed = record.failedAttempts + 1
            val until = nowMs + LockoutPolicy.delayMsAfterFailures(failed)
            store.write(record.withAttempts(failed, until))
            return UnlockResult.WrongPin(failed, until)
        }

        var updated = VaultCore.upgradeIfNeeded(record, key)
        if (record.failedAttempts != 0 || record.lockedUntilMs != 0L) updated = updated.withAttempts(0, 0L)
        if (updated !== record) store.write(updated)
        replaceDataKey(key)
        return UnlockResult.Success
    }

    /** Wipes the in-memory key and shows the lock screen. */
    fun lock() {
        synchronized(stateLock) {
            dataKey?.fill(0)
            dataKey = null
            backgroundedAtMs = 0L
            SessionState.invites.clear()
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

    // ---------------- emergency PIN ----------------

    /** Whether an emergency PIN is set. Only known while unlocked. */
    fun isDuressConfigured(): Boolean {
        val record = store.read() ?: return false
        return withDataKey { VaultCore.isDuressConfigured(record, it) } ?: false
    }

    /** Sets or changes the emergency PIN. It must differ from the real PIN. Slow: call off the main thread. */
    fun setDuressPin(pin: CharArray): DuressSetResult {
        val record = store.read() ?: return DuressSetResult.Failure
        val key = synchronized(stateLock) { dataKey?.copyOf() } ?: return DuressSetResult.Failure
        try {
            VaultCore.open(pin, record, wrapper)?.let {
                it.fill(0)
                return DuressSetResult.SameAsPin
            }
            store.write(VaultCore.withDuressPin(record, pin, key, wrapper))
            return DuressSetResult.Success
        } catch (e: Exception) {
            return DuressSetResult.Failure
        } finally {
            key.fill(0)
        }
    }

    /** Removes the emergency PIN. */
    fun removeDuressPin(): Boolean {
        val record = store.read() ?: return false
        return withDataKey { key ->
            try {
                store.write(VaultCore.withoutDuress(record, key))
                true
            } catch (e: Exception) {
                false
            }
        } ?: false
    }

    // ---------------- wipe ----------------

    /** Deletes everything on this phone: data, database, PIN vault, hardware key and interface settings. */
    fun panicWipe() {
        eraseAllData()
        appContext.getSharedPreferences("ui_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    /**
     * Destroys the keys first (that is what makes the data unreadable: encrypted files without
     * their keys are useless), then removes the files too.
     */
    private fun eraseAllData() {
        lock()
        // Close the local listener, then stop Tor: it keeps files in the folder that is deleted below.
        OnionManager.get(appContext).shutdown()
        TorManager.get(appContext).stopAndWait(3_000L)
        AppData.get(appContext).deleteFiles()
        store.delete()
        try {
            wrapper.deleteKey()
        } catch (e: Exception) {
            // The vault file is already gone, so the hardware key alone opens nothing.
        }
        listOf(appContext.filesDir, appContext.cacheDir, appContext.noBackupFilesDir, appContext.codeCacheDir)
            .forEach { dir -> dir?.listFiles()?.forEach { it.deleteRecursively() } }
    }

    /** After the emergency PIN: an empty profile that opens with the same PIN. */
    private fun startFreshProfile(pin: CharArray) {
        eraseAllData()
        createPin(pin)
    }

    // ---------------- auto-lock ----------------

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
