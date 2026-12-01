package org.pocketpad.app.identity

/**
 * Ed25519 signatures (RFC 8032). The Android implementation uses Google Tink; tests use the JDK.
 * A private key is represented by its 32-byte seed.
 */
interface Ed25519 {
    class KeyPair(val publicKey: ByteArray, val seed: ByteArray)

    fun generate(): KeyPair

    /** Public key belonging to [seed]. */
    fun publicKeyFor(seed: ByteArray): ByteArray

    fun sign(seed: ByteArray, message: ByteArray): ByteArray

    /** Returns false for any invalid signature (never throws for bad input). */
    fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean
}
