package org.pocketpad.app.security.vault

/** Thrown when the hardware-protected key is gone (for example after a security reset). */
class VaultKeyLostException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Wraps a small secret with a key that never leaves secure hardware.
 * The Android implementation uses the Android Keystore; tests use an in-memory fake.
 */
interface SecretWrapper {
    fun wrap(secret: ByteArray): ByteArray

    /** @throws VaultKeyLostException when the wrapping key no longer exists. */
    fun unwrap(wrapped: ByteArray): ByteArray
}
