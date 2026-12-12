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
import org.pocketpad.app.session.AddResult
import org.pocketpad.app.session.CheckResult
import org.pocketpad.app.session.InviteResult
import org.pocketpad.app.session.SessionHub

enum class ContactsState { LOADING, READY, ERROR }

/** One row of the contact list: only what is shown, never a key. */
data class ContactItem(val id: Long, val name: String, val fingerprint: String, val trust: ContactTrust)

data class ContactsUi(val state: ContactsState = ContactsState.LOADING, val items: List<ContactItem> = emptyList())

/** Loads the contact list after unlock and runs the invitation actions. Results are delivered on the main thread. */
class ContactsViewModel(app: Application) : AndroidViewModel(app) {

    private val lock = AppLock.get(app)
    private val data = AppData.get(app)
    private val hub = SessionHub.get(app)

    private val _state = MutableStateFlow(ContactsUi())
    val state: StateFlow<ContactsUi> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            lock.unlocked.collect { unlocked ->
                if (unlocked) refresh() else _state.value = ContactsUi()
            }
        }
        // Someone used an invitation, or a contact's chat key was remembered: show the new list.
        viewModelScope.launch {
            ContactEvents.changes.collect { if (lock.unlocked.value) refresh() }
        }
    }

    /** Reloads the list. Opening the database also runs a pending migration. */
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

    fun createInvite(name: String, onResult: (InviteResult) -> Unit) {
        viewModelScope.launch { onResult(withContext(Dispatchers.IO) { hub.createInvite(name) }) }
    }

    fun addByInvite(text: String, name: String, onResult: (AddResult) -> Unit) {
        viewModelScope.launch { onResult(withContext(Dispatchers.IO) { hub.addByInvite(text, name) }) }
    }

    fun check(contactId: Long, onResult: (CheckResult) -> Unit) {
        viewModelScope.launch { onResult(withContext(Dispatchers.IO) { hub.check(contactId) }) }
    }
}
