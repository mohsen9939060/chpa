package org.pocketpad.app.onion

import org.pocketpad.app.security.crypto.Aead
import org.pocketpad.app.security.crypto.SubKeys

/**
 * The phone's onion service: its address (56 characters, without ".onion") and the private key in
 * the text form Tor uses ("ED25519-V3:" followed by base64).
 */
class OnionRecord(val onion: String, val privateKey: String)

/** Seals and opens the onion service record with a key derived from the vault data key. */
object OnionStoreFormat {
    private val AAD = "chpa/onion-service/v1".toByteArray()
    private val ONION_REGEX = Regex("^[a-z2-7]{56}$")
    private val KEY_REGEX = Regex("^ED25519-V3:[A-Za-z0-9+/=]{20,120}$")

    fun isValid(record: OnionRecord): Boolean =
        ONION_REGEX.matches(record.onion) && KEY_REGEX.matches(record.privateKey)

    fun seal(record: OnionRecord, dataKey: ByteArray): ByteArray {
        require(isValid(record)) { "Invalid onion record" }
        val key = SubKeys.onionKey(dataKey)
        try {
            return Aead.encrypt(key, "${record.onion}\n${record.privateKey}".toByteArray(Charsets.UTF_8), AAD)
        } finally {
            key.fill(0)
        }
    }

    /** Returns the record, or null when the key is wrong, the data was changed or the content is invalid. */
    fun open(blob: ByteArray, dataKey: ByteArray): OnionRecord? {
        val key = SubKeys.onionKey(dataKey)
        val plain = try {
            Aead.decrypt(key, blob, AAD)
        } finally {
            key.fill(0)
        } ?: return null
        val parts = String(plain, Charsets.UTF_8).split("\n")
        plain.fill(0)
        if (parts.size != 2) return null
        val record = OnionRecord(parts[0], parts[1])
        return if (isValid(record)) record else null
    }
}
