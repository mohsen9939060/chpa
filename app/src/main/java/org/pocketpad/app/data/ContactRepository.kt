package org.pocketpad.app.data

import org.pocketpad.app.contacts.Contact
import org.pocketpad.app.contacts.ContactError
import org.pocketpad.app.contacts.ContactRules
import org.pocketpad.app.contacts.ContactTrust

/** Result of adding a contact. */
sealed interface AddContactResult {
    data class Added(val id: Long) : AddContactResult
    data class Invalid(val error: ContactError) : AddContactResult
    data object AlreadyExists : AddContactResult
}

/** Reads and writes contacts and applies the rules of [ContactRules]. Blocking: call from a background thread. */
class ContactRepository(private val dao: ContactDao) {

    fun list(): List<Contact> = dao.all().map { it.toContact() }

    fun findByIdentity(identityKey: ByteArray): Contact? = dao.byIdentity(identityKey)?.toContact()

    /** Adds a contact after checking every field. An identity key we already know is refused, never overwritten. */
    fun add(
        name: String,
        identityKey: ByteArray,
        onion: String,
        noiseStatic: ByteArray?,
        trust: ContactTrust,
        nowMs: Long,
    ): AddContactResult {
        val problem = ContactRules.check(name, identityKey, onion, noiseStatic)
        if (problem != null) return AddContactResult.Invalid(problem)
        if (dao.byIdentity(identityKey) != null) return AddContactResult.AlreadyExists
        val id = dao.insert(
            ContactEntity(
                displayName = ContactRules.cleanName(name)!!,
                identityKey = identityKey,
                onion = onion,
                addressVersion = 0L,
                noiseStatic = noiseStatic,
                trust = trust.code,
                createdAtMs = nowMs,
            ),
        )
        return AddContactResult.Added(id)
    }

    fun findById(id: Long): Contact? = dao.byId(id)?.toContact()

    /** Remembers the chat key a contact used for the first time. Returns false if the contact is unknown. */
    fun pinNoiseStatic(identityKey: ByteArray, noiseStatic: ByteArray): Boolean {
        val e = dao.byIdentity(identityKey) ?: return false
        dao.update(
            ContactEntity(e.id, e.displayName, e.identityKey, e.onion, e.addressVersion, noiseStatic, e.trust, e.createdAtMs),
        )
        return true
    }

    fun delete(id: Long) = dao.delete(id)

    private fun ContactEntity.toContact() = Contact(
        id = id,
        displayName = displayName,
        identityKey = identityKey,
        onion = onion,
        addressVersion = addressVersion,
        noiseStatic = noiseStatic,
        trust = ContactTrust.fromCode(trust),
        createdAtMs = createdAtMs,
    )
}
