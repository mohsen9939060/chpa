package org.pocketpad.app.security.vault

import java.security.SecureRandom
import org.pocketpad.app.security.crypto.Aead
import org.pocketpad.app.security.crypto.Hkdf
import org.pocketpad.app.security.crypto.PinKdf

/**
 * Key hierarchy (pure Kotlin, no Android classes, unit-tested):
 *
 *   masterSecret   random 32 bytes, stored wrapped by the hardware key (Android Keystore)
 *   pinKey         PBKDF2-HMAC-SHA-256(PIN, salt)
 *   kek            HKDF-SHA-256(ikm = pinKey, salt = masterSecret, info = "chpa/kek/v1")
 *   dataKey        random 32 bytes, stored encrypted with kek (AES-256-GCM)
 *
 * The dataKey is what protects the database and other private data. Opening it needs the PIN
 * and this phone's hardware key. Changing the PIN only re-encrypts the dataKey.
 * A wrong PIN is detected by the GCM tag check failing, so no PIN hash is stored.
 */
object VaultCore {
    private val KEK_INFO = "chpa/kek/v1".toByteArray()
    private val DATA_KEY_AAD = "chpa/dataKey/v1".toByteArray()

    class Created(val record: VaultRecord, val dataKey: ByteArray)

    /** Creates a new vault for [pin]. The caller must wipe [pin] and the returned dataKey after use. */
    fun create(
        pin: CharArray,
        wrapper: SecretWrapper,
        iterations: Int = PinKdf.DEFAULT_ITERATIONS,
        random: SecureRandom = SecureRandom(),
    ): Created {
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val master = ByteArray(32).also { random.nextBytes(it) }
        val dataKey = ByteArray(32).also { random.nextBytes(it) }
        val kek = deriveKek(pin, salt, iterations, master)
        val wrappedDataKey = Aead.encrypt(kek, dataKey, DATA_KEY_AAD)
        val record = VaultRecord(iterations, salt, wrapper.wrap(master), wrappedDataKey, 0, 0L)
        kek.fill(0)
        master.fill(0)
        return Created(record, dataKey)
    }

    /**
     * Returns the dataKey for the right [pin], or null for a wrong PIN.
     * @throws VaultKeyLostException when the hardware key is gone.
     */
    fun open(pin: CharArray, record: VaultRecord, wrapper: SecretWrapper): ByteArray? {
        val master = wrapper.unwrap(record.wrappedMaster)
        val kek = deriveKek(pin, record.salt, record.iterations, master)
        val dataKey = Aead.decrypt(kek, record.wrappedDataKey, DATA_KEY_AAD)
        kek.fill(0)
        master.fill(0)
        return dataKey
    }

    private fun deriveKek(pin: CharArray, salt: ByteArray, iterations: Int, master: ByteArray): ByteArray {
        val pinKey = PinKdf.derive(pin, salt, iterations)
        val kek = Hkdf.derive(pinKey, master, KEK_INFO, 32)
        pinKey.fill(0)
        return kek
    }
}
