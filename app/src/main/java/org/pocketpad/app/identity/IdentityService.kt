package org.pocketpad.app.identity

/** What is stored for the identity: the public key and the sealed seed. */
class StoredIdentity(val publicKey: ByteArray, val sealedSeed: ByteArray, val createdAtMs: Long)

/** Blocking storage for the single identity row. Call it from a background thread. */
interface IdentityStore {
    fun load(): StoredIdentity?
    fun save(identity: StoredIdentity)
}

/** The public part of the identity. */
class Identity(val publicKey: ByteArray) {
    val fingerprint: String get() = Fingerprint.of(publicKey)
}

class IdentityException(message: String) : Exception(message)

/**
 * Creates the identity on first use and loads it afterwards. The private seed is only in memory
 * for the duration of a call and is wiped right after.
 */
class IdentityService(
    private val ed25519: Ed25519,
    private val store: IdentityStore,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    /** Returns the identity, creating and storing a new one when none exists. */
    fun ensure(dataKey: ByteArray): Identity {
        val stored = store.load() ?: return create(dataKey)
        val seed = IdentityCrypto.open(stored.sealedSeed, dataKey, stored.publicKey)
            ?: throw IdentityException("The stored identity cannot be opened")
        try {
            if (!ed25519.publicKeyFor(seed).contentEquals(stored.publicKey)) {
                throw IdentityException("The stored identity is inconsistent")
            }
        } finally {
            seed.fill(0)
        }
        return Identity(stored.publicKey)
    }

    /** Signs [message] with the identity. */
    fun sign(dataKey: ByteArray, message: ByteArray): ByteArray {
        val stored = store.load() ?: throw IdentityException("There is no identity yet")
        val seed = IdentityCrypto.open(stored.sealedSeed, dataKey, stored.publicKey)
            ?: throw IdentityException("The stored identity cannot be opened")
        try {
            return ed25519.sign(seed, message)
        } finally {
            seed.fill(0)
        }
    }

    /** The chat (Noise) key pair that belongs to the identity (see [NoiseStaticKey]). */
    fun noiseStatic(dataKey: ByteArray, dh: org.pocketpad.app.noise.NoiseDh): org.pocketpad.app.noise.DhKeyPair {
        val stored = store.load() ?: throw IdentityException("There is no identity yet")
        val seed = IdentityCrypto.open(stored.sealedSeed, dataKey, stored.publicKey)
            ?: throw IdentityException("The stored identity cannot be opened")
        try {
            return NoiseStaticKey.derive(seed, dh)
        } finally {
            seed.fill(0)
        }
    }

    private fun create(dataKey: ByteArray): Identity {
        val pair = ed25519.generate()
        try {
            val sealed = IdentityCrypto.seal(pair.seed, dataKey, pair.publicKey)
            store.save(StoredIdentity(pair.publicKey, sealed, clock()))
        } finally {
            pair.seed.fill(0)
        }
        return Identity(pair.publicKey)
    }
}
