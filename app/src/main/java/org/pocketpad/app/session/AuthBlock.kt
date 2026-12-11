package org.pocketpad.app.session

import org.pocketpad.app.contacts.ContactRules
import org.pocketpad.app.contacts.Signer
import org.pocketpad.app.identity.Ed25519

enum class Role(val code: Byte) { INITIATOR(1), RESPONDER(2) }

/**
 * Proof of who is on the other end of a Noise connection: "this chat key and this onion address belong to
 * my identity key", signed with the identity key.
 *
 * The signature also covers the other side's chat key and the sender's temporary key of this very session,
 * so it cannot be reused in another session or toward another person.
 */
class AuthBlock(val identityKey: ByteArray, val onion: String, val signature: ByteArray) {

    fun encode(): ByteArray = identityKey + onion.toByteArray(Charsets.US_ASCII) + signature

    /**
     * @param noiseStatic the chat key of the sender of this block
     * @param peerNoiseStatic the chat key of the receiver
     * @param ephemeral the temporary key of the INITIATOR in this session (both sides know it)
     */
    fun verify(ed25519: Ed25519, role: Role, noiseStatic: ByteArray, peerNoiseStatic: ByteArray, ephemeral: ByteArray): Boolean =
        identityKey.size == 32 && signature.size == 64 && ContactRules.isValidOnion(onion) &&
            ed25519.verify(identityKey, signedBytes(role, noiseStatic, onion, peerNoiseStatic, ephemeral), signature)

    companion object {
        const val SIZE = 32 + 56 + 64
        private val CONTEXT = "chpa/session-auth/v1".toByteArray(Charsets.US_ASCII)

        fun signedBytes(role: Role, noiseStatic: ByteArray, onion: String, peerNoiseStatic: ByteArray, ephemeral: ByteArray): ByteArray =
            CONTEXT + byteArrayOf(0, role.code) + noiseStatic + peerNoiseStatic + ephemeral + onion.toByteArray(Charsets.US_ASCII)

        fun create(
            role: Role,
            identityKey: ByteArray,
            noiseStatic: ByteArray,
            onion: String,
            peerNoiseStatic: ByteArray,
            ephemeral: ByteArray,
            signer: Signer,
        ): AuthBlock = AuthBlock(identityKey, onion, signer.sign(signedBytes(role, noiseStatic, onion, peerNoiseStatic, ephemeral)))

        /** Reads a block from [bytes] starting at [offset]; null when it is too short or malformed. */
        fun decode(bytes: ByteArray, offset: Int = 0): AuthBlock? {
            if (bytes.size < offset + SIZE) return null
            val onion = String(bytes, offset + 32, 56, Charsets.US_ASCII)
            if (!ContactRules.isValidOnion(onion)) return null
            return AuthBlock(
                identityKey = bytes.copyOfRange(offset, offset + 32),
                onion = onion,
                signature = bytes.copyOfRange(offset + 88, offset + SIZE),
            )
        }
    }
}
