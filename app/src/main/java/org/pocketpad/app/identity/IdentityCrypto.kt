package org.pocketpad.app.identity

import org.pocketpad.app.security.crypto.Aead
import org.pocketpad.app.security.crypto.SubKeys

/** Seals the identity seed with a key derived from the vault data key. */
object IdentityCrypto {
    private val AAD_PREFIX = "chpa/identity-seed/v1".toByteArray()

    /** The public key is part of the authenticated data, so a seed cannot be swapped between rows. */
    private fun aad(publicKey: ByteArray) = AAD_PREFIX + publicKey

    fun seal(seed: ByteArray, dataKey: ByteArray, publicKey: ByteArray): ByteArray {
        val key = SubKeys.identityKey(dataKey)
        try {
            return Aead.encrypt(key, seed, aad(publicKey))
        } finally {
            key.fill(0)
        }
    }

    /** Returns the seed, or null when the data key is wrong or the data was changed. */
    fun open(sealed: ByteArray, dataKey: ByteArray, publicKey: ByteArray): ByteArray? {
        val key = SubKeys.identityKey(dataKey)
        try {
            return Aead.decrypt(key, sealed, aad(publicKey))
        } finally {
            key.fill(0)
        }
    }
}
