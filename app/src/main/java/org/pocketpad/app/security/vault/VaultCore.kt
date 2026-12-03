package org.pocketpad.app.security.vault

import java.security.SecureRandom
import org.pocketpad.app.security.crypto.Aead
import org.pocketpad.app.security.crypto.Hkdf
import org.pocketpad.app.security.crypto.PinKdf
import org.pocketpad.app.security.crypto.SubKeys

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
 *
 * Emergency PIN: a second slot (own salt) holds a verifier encrypted under
 * HKDF(PBKDF2(emergencyPin, salt2), masterSecret, "chpa/duress-kek/v1"). It only proves that a
 * PIN is the emergency PIN; it opens nothing. The slot always exists (random data when unused).
 */
object VaultCore {
    private val KEK_INFO = "chpa/kek/v1".toByteArray()
    private val DURESS_KEK_INFO = "chpa/duress-kek/v1".toByteArray()
    private val DATA_KEY_AAD = "chpa/dataKey/v1".toByteArray()
    private val DURESS_AAD = "chpa/duress/v1".toByteArray()
    private val FLAG_AAD = "chpa/duress-flag/v1".toByteArray()

    /** Fixed 16-byte plaintext of the verifier, so a real verifier is always 45 bytes long. */
    private val DURESS_PLAINTEXT = "chpa/duress/ok/1".toByteArray()
    private const val VERIFIER_LEN = 1 + 12 + 16 + 16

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
        val record = VaultRecord(
            iterations, salt, wrapper.wrap(master), wrappedDataKey, 0, 0L,
            duress = dummySlot(dataKey, random),
        )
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

    /**
     * True when [pin] is the emergency PIN. The slow derivation runs whenever a slot exists
     * (also when it holds random data), so a wrong PIN and the emergency PIN take equally long.
     */
    fun matchesDuress(pin: CharArray, record: VaultRecord, wrapper: SecretWrapper): Boolean {
        val slot = record.duress ?: return false
        val master = wrapper.unwrap(record.wrappedMaster)
        val kek = deriveDuressKek(pin, slot.salt, record.iterations, master)
        val plain = Aead.decrypt(kek, slot.verifier, DURESS_AAD)
        kek.fill(0)
        master.fill(0)
        return plain != null && plain.contentEquals(DURESS_PLAINTEXT)
    }

    /** Returns a copy of [record] whose emergency slot belongs to [pin]. */
    fun withDuressPin(
        record: VaultRecord,
        pin: CharArray,
        dataKey: ByteArray,
        wrapper: SecretWrapper,
        random: SecureRandom = SecureRandom(),
    ): VaultRecord {
        val master = wrapper.unwrap(record.wrappedMaster)
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val kek = deriveDuressKek(pin, salt, record.iterations, master)
        val verifier = Aead.encrypt(kek, DURESS_PLAINTEXT, DURESS_AAD)
        kek.fill(0)
        master.fill(0)
        return record.withDuress(DuressSlot(salt, verifier, sealFlag(dataKey, true)))
    }

    /** Returns a copy of [record] with the emergency PIN removed (the slot becomes random data again). */
    fun withoutDuress(record: VaultRecord, dataKey: ByteArray, random: SecureRandom = SecureRandom()): VaultRecord =
        record.withDuress(dummySlot(dataKey, random))

    /** Whether an emergency PIN is set. Needs the dataKey, so only the unlocked app can know. */
    fun isDuressConfigured(record: VaultRecord, dataKey: ByteArray): Boolean {
        val slot = record.duress ?: return false
        val key = SubKeys.flagsKey(dataKey)
        val flag = Aead.decrypt(key, slot.sealedFlag, FLAG_AAD)
        key.fill(0)
        return flag != null && flag.size == 1 && flag[0] == 1.toByte()
    }

    /** Adds the (random) emergency slot to a version-1 vault; returns [record] unchanged otherwise. */
    fun upgradeIfNeeded(record: VaultRecord, dataKey: ByteArray, random: SecureRandom = SecureRandom()): VaultRecord =
        if (record.duress != null) record else record.withDuress(dummySlot(dataKey, random))

    private fun dummySlot(dataKey: ByteArray, random: SecureRandom): DuressSlot {
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val verifier = ByteArray(VERIFIER_LEN).also { random.nextBytes(it) }
        verifier[0] = 1 // same version byte as a real AEAD blob
        return DuressSlot(salt, verifier, sealFlag(dataKey, false))
    }

    private fun sealFlag(dataKey: ByteArray, value: Boolean): ByteArray {
        val key = SubKeys.flagsKey(dataKey)
        try {
            return Aead.encrypt(key, byteArrayOf(if (value) 1 else 0), FLAG_AAD)
        } finally {
            key.fill(0)
        }
    }

    private fun deriveKek(pin: CharArray, salt: ByteArray, iterations: Int, master: ByteArray): ByteArray {
        val pinKey = PinKdf.derive(pin, salt, iterations)
        val kek = Hkdf.derive(pinKey, master, KEK_INFO, 32)
        pinKey.fill(0)
        return kek
    }

    private fun deriveDuressKek(pin: CharArray, salt: ByteArray, iterations: Int, master: ByteArray): ByteArray {
        val pinKey = PinKdf.derive(pin, salt, iterations)
        val kek = Hkdf.derive(pinKey, master, DURESS_KEK_INFO, 32)
        pinKey.fill(0)
        return kek
    }
}
