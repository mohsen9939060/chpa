package org.pocketpad.app.security.crypto

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Authenticated encryption with AES-256-GCM from the standard Java provider.
 *
 * Blob layout: version (1 byte) | random nonce (12 bytes) | ciphertext and 16-byte tag.
 * Every key encrypts only a handful of values, so random 96-bit nonces are safe here.
 */
object Aead {
    private const val VERSION: Byte = 1
    private const val NONCE_LEN = 12
    private const val TAG_BITS = 128
    private const val TAG_LEN = 16
    private val random = SecureRandom()

    /** Encrypts [plaintext] with a 32-byte [key]; [aad] is authenticated but not stored. */
    fun encrypt(key: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray {
        require(key.size == 32) { "Key must be 32 bytes" }
        val nonce = ByteArray(NONCE_LEN).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(aad)
        return byteArrayOf(VERSION) + nonce + cipher.doFinal(plaintext)
    }

    /** Returns the plaintext, or null when the key, data or [aad] do not authenticate. */
    fun decrypt(key: ByteArray, blob: ByteArray, aad: ByteArray): ByteArray? {
        if (key.size != 32 || blob.size < 1 + NONCE_LEN + TAG_LEN || blob[0] != VERSION) return null
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val nonce = blob.copyOfRange(1, 1 + NONCE_LEN)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(aad)
            cipher.doFinal(blob, 1 + NONCE_LEN, blob.size - 1 - NONCE_LEN)
        } catch (e: GeneralSecurityException) {
            null
        }
    }
}
