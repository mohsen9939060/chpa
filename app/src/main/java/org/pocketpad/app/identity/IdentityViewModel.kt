package org.pocketpad.app.identity

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.pocketpad.app.data.AppData
import org.pocketpad.app.data.RoomIdentityStore
import org.pocketpad.app.security.AppLock

enum class IdentityState { LOADING, READY, ERROR }

/** What the settings screen shows about the identity (only the short fingerprint, never keys). */
data class IdentityUi(val state: IdentityState = IdentityState.LOADING, val fingerprint: String = "")

/** Opens the encrypted database and prepares the identity after unlock; closes the database on lock. */
class IdentityViewModel(app: Application) : AndroidViewModel(app) {

    private val lock = AppLock.get(app)
    private val data = AppData.get(app)

    private val _state = MutableStateFlow(IdentityUi())
    val state: StateFlow<IdentityUi> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            lock.unlocked.collect { unlocked ->
                if (unlocked) {
                    prepare()
                } else {
                    withContext(Dispatchers.IO) { data.close() }
                    _state.value = IdentityUi()
                }
            }
        }
    }

    private suspend fun prepare() {
        _state.value = IdentityUi(IdentityState.LOADING)
        val result = withContext(Dispatchers.IO) {
            runCatching {
                lock.withDataKey { key ->
                    val db = data.open(key)
                    IdentityService(TinkEd25519, RoomIdentityStore(db.identityDao())).ensure(key)
                }
            }
        }
        val identity = result.getOrNull()
        _state.value = if (identity != null) {
            IdentityUi(IdentityState.READY, identity.fingerprint)
        } else {
            IdentityUi(IdentityState.ERROR)
        }
    }

    override fun onCleared() {
        data.close()
    }
}
