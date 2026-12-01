package org.pocketpad.app.data

import org.pocketpad.app.identity.IdentityStore
import org.pocketpad.app.identity.StoredIdentity

/** Connects the identity service to the encrypted database. */
class RoomIdentityStore(private val dao: IdentityDao) : IdentityStore {
    override fun load(): StoredIdentity? =
        dao.get()?.let { StoredIdentity(it.publicKey, it.sealedSeed, it.createdAtMs) }

    override fun save(identity: StoredIdentity) {
        dao.insert(IdentityEntity(1, identity.publicKey, identity.sealedSeed, identity.createdAtMs))
    }
}
