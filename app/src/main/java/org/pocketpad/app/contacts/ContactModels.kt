package org.pocketpad.app.contacts

import org.pocketpad.app.identity.Fingerprint

/** How much we trust a contact's identity key. A changed key is never trusted automatically. */
enum class ContactTrust(val code: Int) {
    /** Added from an invite, key not compared out loud yet. */
    UNVERIFIED(0),

    /** The short code was compared in person. */
    VERIFIED(1),

    /** The contact showed a different identity key than before: blocked until the user decides. */
    KEY_CHANGED(2),
    ;

    companion object {
        fun fromCode(code: Int): ContactTrust = entries.firstOrNull { it.code == code } ?: KEY_CHANGED
    }
}

/**
 * A person we can talk to: one identity key and one onion address (no multiple devices, by design).
 * [addressVersion] grows each time the contact publishes a new address (see [AddressStatement]).
 * [noiseStatic] is the Noise key seen in the first handshake, pinned afterwards.
 */
class Contact(
    val id: Long,
    val displayName: String,
    val identityKey: ByteArray,
    val onion: String,
    val addressVersion: Long,
    val noiseStatic: ByteArray?,
    val trust: ContactTrust,
    val createdAtMs: Long,
) {
    /** Short code for comparing the identity in person. */
    val fingerprint: String get() = Fingerprint.of(identityKey)
}

enum class ContactError { BAD_NAME, BAD_IDENTITY_KEY, BAD_ONION, BAD_NOISE_KEY }

/** Rules every contact must satisfy before it is stored (pure logic). */
object ContactRules {
    const val MAX_NAME_LENGTH = 40
    private val ONION = Regex("^[a-z2-7]{56}$")

    /** The name without surrounding spaces, or null when it is empty, too long or has control characters. */
    fun cleanName(raw: String): String? {
        val name = raw.trim().replace(Regex("\\s+"), " ")
        if (name.isEmpty() || name.length > MAX_NAME_LENGTH) return null
        if (name.any { it.isISOControl() }) return null
        return name
    }

    fun isValidOnion(onion: String): Boolean = ONION.matches(onion)

    /** Returns the first problem found, or null when everything is fine. */
    fun check(name: String, identityKey: ByteArray, onion: String, noiseStatic: ByteArray?): ContactError? = when {
        cleanName(name) == null -> ContactError.BAD_NAME
        identityKey.size != 32 -> ContactError.BAD_IDENTITY_KEY
        !isValidOnion(onion) -> ContactError.BAD_ONION
        noiseStatic != null && noiseStatic.size != 32 -> ContactError.BAD_NOISE_KEY
        else -> null
    }
}

/** What an identity key we have just seen means for the contacts we already have. */
enum class KeyMatch { NEW, SAME, CHANGED }

object ContactPolicy {
    /**
     * [existing] is the contact stored for the same onion address or name, if any.
     * A different identity key for a known contact is CHANGED: the app warns and never trusts it by itself.
     */
    fun classify(existing: Contact?, seenIdentityKey: ByteArray): KeyMatch = when {
        existing == null -> KeyMatch.NEW
        existing.identityKey.contentEquals(seenIdentityKey) -> KeyMatch.SAME
        else -> KeyMatch.CHANGED
    }
}
