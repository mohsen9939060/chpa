package org.pocketpad.app.noise

import com.google.crypto.tink.subtle.X25519
import java.security.GeneralSecurityException

/** X25519 from Google Tink, so it works on every supported Android version (the system one needs Android 13). */
object TinkNoiseDh : NoiseDh {

    override fun generate(): DhKeyPair {
        val privateKey = X25519.generatePrivateKey()
        return DhKeyPair(publicFromPrivate(privateKey), privateKey)
    }

    override fun publicFromPrivate(privateKey: ByteArray): ByteArray = try {
        X25519.publicFromPrivate(privateKey)
    } catch (e: GeneralSecurityException) {
        throw NoiseException("Invalid private key")
    }

    override fun dh(privateKey: ByteArray, publicKey: ByteArray): ByteArray {
        if (publicKey.size != 32) throw NoiseException("Invalid public key")
        return try {
            X25519.computeSharedSecret(privateKey, publicKey)
        } catch (e: GeneralSecurityException) {
            throw NoiseException("Invalid key")
        }
    }
}
