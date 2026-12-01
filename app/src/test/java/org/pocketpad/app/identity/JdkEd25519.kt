package org.pocketpad.app.identity

import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.EdECPrivateKey
import java.security.interfaces.EdECPublicKey
import java.security.spec.EdECPoint
import java.security.spec.EdECPrivateKeySpec
import java.security.spec.EdECPublicKeySpec
import java.security.spec.NamedParameterSpec

/** Test-only Ed25519 built on the JDK, so the identity logic can be tested without Tink. */
class JdkEd25519 : Ed25519 {
    private val publicBySeed = HashMap<String, ByteArray>()

    override fun generate(): Ed25519.KeyPair {
        val pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
        val seed = (pair.private as EdECPrivateKey).bytes.get()
        val pub = encodePublic((pair.public as EdECPublicKey).point)
        publicBySeed[seed.joinToString("") { "%02x".format(it) }] = pub
        return Ed25519.KeyPair(pub, seed)
    }

    override fun publicKeyFor(seed: ByteArray): ByteArray =
        publicBySeed[seed.joinToString("") { "%02x".format(it) }] ?: error("Unknown seed (test helper)")

    override fun sign(seed: ByteArray, message: ByteArray): ByteArray {
        val key = KeyFactory.getInstance("Ed25519").generatePrivate(EdECPrivateKeySpec(NamedParameterSpec.ED25519, seed))
        val sig = Signature.getInstance("Ed25519")
        sig.initSign(key)
        sig.update(message)
        return sig.sign()
    }

    override fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean = try {
        val key = KeyFactory.getInstance("Ed25519").generatePublic(EdECPublicKeySpec(NamedParameterSpec.ED25519, decodePublic(publicKey)))
        val sig = Signature.getInstance("Ed25519")
        sig.initVerify(key)
        sig.update(message)
        sig.verify(signature)
    } catch (e: Exception) {
        false
    }

    private fun encodePublic(point: EdECPoint): ByteArray {
        val le = point.y.toByteArray().reversedArray().copyOf(32)
        if (point.isXOdd) le[31] = (le[31].toInt() or 0x80).toByte()
        return le
    }

    private fun decodePublic(raw: ByteArray): EdECPoint {
        val copy = raw.copyOf()
        val xOdd = (copy[31].toInt() and 0x80) != 0
        copy[31] = (copy[31].toInt() and 0x7F).toByte()
        return EdECPoint(xOdd, BigInteger(1, copy.reversedArray()))
    }
}
