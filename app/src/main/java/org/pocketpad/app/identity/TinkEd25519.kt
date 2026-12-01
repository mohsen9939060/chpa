package org.pocketpad.app.identity

import com.google.crypto.tink.subtle.Ed25519Sign
import com.google.crypto.tink.subtle.Ed25519Verify
import java.security.GeneralSecurityException

/** Ed25519 from Google Tink (reviewed, widely used). Raw 32-byte keys, no Tink keysets. */
object TinkEd25519 : Ed25519 {

    override fun generate(): Ed25519.KeyPair {
        val pair = Ed25519Sign.KeyPair.newKeyPair()
        return Ed25519.KeyPair(pair.publicKey, pair.privateKey)
    }

    override fun publicKeyFor(seed: ByteArray): ByteArray =
        Ed25519Sign.KeyPair.newKeyPairFromSeed(seed).publicKey

    override fun sign(seed: ByteArray, message: ByteArray): ByteArray =
        Ed25519Sign(seed).sign(message)

    override fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean =
        try {
            Ed25519Verify(publicKey).verify(signature, message)
            true
        } catch (e: GeneralSecurityException) {
            false
        }
}
