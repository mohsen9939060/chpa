package org.pocketpad.app.contacts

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
import org.pocketpad.app.data.ContactRepository
import org.pocketpad.app.security.AppLock

enum class ContactsState { LOADING, READY, ERROR }

/** One row of the contact list: only what is shown, never a key. */
data class ContactItem(val id: Long, val name: String, val fingerprint: String, val trust: ContactTrust)

data class ContactsUi(val state: ContactsState = ContactsState.LOADING, val items: List<ContactItem> = emptyList())

/** Loads the contact list from the encrypted database after unlock and clears it on lock. */
class ContactsViewModel(app: Application) : AndroidViewModel(app) {

    private val lock = AppLock.get(app)
    private val data = AppData.get(app)

    private val _state = MutableStateFlow(ContactsUi())
    val state: StateFlow<ContactsUi> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            lock.unlocked.collect { unlocked ->
                if (unlocked) refresh() else _state.value = ContactsUi()
            }
        }
    }

    /** Reloads the list. Opening the database also runs the migration from version 1 when needed. */
    suspend fun refresh() {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                lock.withDataKey { key ->
                    ContactRepository(data.open(key).contactDao()).list()
                        .map { ContactItem(it.id, it.displayName, it.fingerprint, it.trust) }
                }
            }
        }
        val items = result.getOrNull()
        _state.value = if (items != null) ContactsUi(ContactsState.READY, items) else ContactsUi(ContactsState.ERROR)
    }
}
