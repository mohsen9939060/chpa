package org.pocketpad.app.contacts

import org.pocketpad.app.identity.Ed25519

/** Something that can sign with the identity key (the app's identity service, or a test key). */
fun interface Signer {
    fun sign(message: ByteArray): ByteArray
}

/**
 * A contact's statement "my address is now X", signed with the identity key and numbered, so a new
 * onion address can replace the old one without the identity changing, and an old statement cannot be
 * replayed to bring back an address that was given up.
 */
class AddressStatement(
    val identityKey: ByteArray,
    val onion: String,
    val version: Long,
    val signature: ByteArray,
) {
    companion object {
        private val CONTEXT = "chpa/address/v1".toByteArray(Charsets.US_ASCII)

        /** The exact bytes that are signed. */
        fun signedBytes(identityKey: ByteArray, onion: String, version: Long): ByteArray {
            val number = ByteArray(8) { i -> (version ushr (8 * (7 - i))).toByte() }
            return CONTEXT + byteArrayOf(0) + identityKey + onion.toByteArray(Charsets.US_ASCII) + number
        }

        fun create(identityKey: ByteArray, onion: String, version: Long, signer: Signer): AddressStatement {
            require(identityKey.size == 32 && ContactRules.isValidOnion(onion) && version >= 0)
            return AddressStatement(identityKey, onion, version, signer.sign(signedBytes(identityKey, onion, version)))
        }
    }

    /** True when the signature is valid for the identity key inside the statement. */
    fun hasValidSignature(ed25519: Ed25519): Boolean =
        identityKey.size == 32 && signature.size == 64 && ContactRules.isValidOnion(onion) &&
            ed25519.verify(identityKey, signedBytes(identityKey, onion, version), signature)
}

object AddressUpdatePolicy {
    /**
     * A statement may replace [contact]'s address only if it is for the same identity key, has a valid
     * signature and a higher number than the one we already hold.
     */
    fun accepts(contact: Contact, statement: AddressStatement, ed25519: Ed25519): Boolean =
        contact.identityKey.contentEquals(statement.identityKey) &&
            statement.version > contact.addressVersion &&
            statement.hasValidSignature(ed25519)
}
