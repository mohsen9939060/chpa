package org.pocketpad.app.identity

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks the real Android implementation (Tink) against RFC 8032 test vector 1. */
class TinkEd25519Test {

    private fun hex(s: String): ByteArray = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private val seed = hex("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60")
    private val publicKey = hex("d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a")
    private val signature = hex(
        "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b",
    )

    @Test
    fun publicKeyFromSeedMatchesTheRfcVector() {
        assertArrayEquals(publicKey, TinkEd25519.publicKeyFor(seed))
    }

    @Test
    fun signatureOfEmptyMessageMatchesTheRfcVector() {
        assertArrayEquals(signature, TinkEd25519.sign(seed, ByteArray(0)))
    }

    @Test
    fun verifyAcceptsTheVectorAndRejectsChanges() {
        assertTrue(TinkEd25519.verify(publicKey, ByteArray(0), signature))
        assertFalse(TinkEd25519.verify(publicKey, "x".toByteArray(), signature))
        assertFalse(TinkEd25519.verify(publicKey, ByteArray(0), ByteArray(64)))
    }

    @Test
    fun generatedKeysSignAndVerify() {
        val pair = TinkEd25519.generate()
        val sig = TinkEd25519.sign(pair.seed, "hello".toByteArray())
        assertTrue(TinkEd25519.verify(pair.publicKey, "hello".toByteArray(), sig))
    }
}
