package org.pocketpad.app.identity

import org.pocketpad.app.noise.DhKeyPair
import org.pocketpad.app.noise.NoiseDh
import org.pocketpad.app.security.crypto.Hkdf

/**
 * The chat (Noise) key of this phone, derived from the identity seed. Nothing extra is stored: the same
 * identity always gives the same chat key, and a new identity gives a new one. The identity signs the chat
 * key together with the address, so the two cannot be separated or swapped.
 */
object NoiseStaticKey {
    private val INFO = "chpa/noise-static/v1".toByteArray(Charsets.US_ASCII)

    fun derive(identitySeed: ByteArray, dh: NoiseDh): DhKeyPair {
        val privateKey = Hkdf.derive(identitySeed, ByteArray(0), INFO, 32)
        return DhKeyPair(dh.publicFromPrivate(privateKey), privateKey)
    }
}
