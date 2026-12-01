package org.pocketpad.app.security.crypto

import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Turns a PIN into 32 bytes with PBKDF2-HMAC-SHA-256 (standard Java provider).
 *
 * PBKDF2 is not memory-hard, so a short PIN could be guessed quickly by someone who also holds
 * the phone's hardware-protected key. The hardware key plus the attempt limiter are the real
 * protection; a memory-hard function (Argon2id) is planned as an upgrade.
 */
object PinKdf {
    /** Iteration count stored with every vault, so it can be raised later without a format change. */
    const val DEFAULT_ITERATIONS = 600_000

    fun derive(pin: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin, salt, iterations, 256)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
