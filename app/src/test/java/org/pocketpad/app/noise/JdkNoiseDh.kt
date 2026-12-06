package org.pocketpad.app.noise

import java.math.BigInteger
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.interfaces.XECPrivateKey
import java.security.spec.NamedParameterSpec
import java.security.spec.XECPrivateKeySpec
import java.security.spec.XECPublicKeySpec
import javax.crypto.KeyAgreement

/** Test-only X25519 built on the JDK, so the Noise code can be tested without Tink. */
class JdkNoiseDh : NoiseDh {

    override fun generate(): DhKeyPair {
        val pair = KeyPairGenerator.getInstance("X25519").generateKeyPair()
        val privateKey = (pair.private as XECPrivateKey).scalar.get()
        return DhKeyPair(publicFromPrivate(privateKey), privateKey)
    }

    override fun publicFromPrivate(privateKey: ByteArray): ByteArray {
        val base = ByteArray(32).also { it[0] = 9 }
        return dh(privateKey, base)
    }

    override fun dh(privateKey: ByteArray, publicKey: ByteArray): ByteArray {
        if (privateKey.size != 32 || publicKey.size != 32) throw NoiseException("Invalid key size")
        try {
            val factory = KeyFactory.getInstance("X25519")
            val private = factory.generatePrivate(XECPrivateKeySpec(NamedParameterSpec.X25519, privateKey))
            val reversed = publicKey.reversedArray()
            reversed[0] = (reversed[0].toInt() and 0x7F).toByte()
            val public = factory.generatePublic(XECPublicKeySpec(NamedParameterSpec.X25519, BigInteger(1, reversed)))
            val agreement = KeyAgreement.getInstance("X25519")
            agreement.init(private)
            agreement.doPhase(public, true)
            return agreement.generateSecret()
        } catch (e: GeneralSecurityException) {
            throw NoiseException("Invalid key")
        }
    }
}
