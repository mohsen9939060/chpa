package org.pocketpad.app.noise

/** A Curve25519 key pair: 32-byte public key and 32-byte private key. */
class DhKeyPair(val publicKey: ByteArray, val privateKey: ByteArray)

/** Thrown for any Noise failure: bad key, failed decryption, wrong message order or size. */
class NoiseException(message: String) : Exception(message)

/** The Diffie-Hellman function (X25519) used by Noise. The Android implementation uses Google Tink. */
interface NoiseDh {
    fun generate(): DhKeyPair

    /** The public key that belongs to [privateKey]. */
    fun publicFromPrivate(privateKey: ByteArray): ByteArray

    /** The 32-byte shared secret. @throws NoiseException for an invalid key. */
    fun dh(privateKey: ByteArray, publicKey: ByteArray): ByteArray
}
