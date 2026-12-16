package org.pocketpad.app.session

import java.security.MessageDigest
import org.pocketpad.app.contacts.ContactRules
import org.pocketpad.app.identity.Base32

/**
 * An invitation: everything a friend needs to add you, shown in person (as text now, as a QR code in step 4d).
 * [identityKey] is your Ed25519 identity, [noiseStatic] your chat key, [onion] your address (56 characters,
 * without ".onion") and [secret] a one-time number that proves the friend really got the invitation from you.
 */
class Invite(val identityKey: ByteArray, val noiseStatic: ByteArray, val onion: String, val secret: ByteArray)

object InviteCodec {
    const val PREFIX = "chpa1:"
    private const val VERSION: Byte = 1
    private const val CHECKSUM = 4
    const val SECRET_SIZE = 16

    private fun checksum(payload: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(payload).copyOf(CHECKSUM)

    /** The invitation as text: "chpa1:" and Base32 letters. The 4-byte checksum only catches typing mistakes. */
    fun encode(invite: Invite): String {
        require(invite.identityKey.size == 32 && invite.noiseStatic.size == 32 && invite.secret.size == SECRET_SIZE)
        require(ContactRules.isValidOnion(invite.onion))
        val payload = byteArrayOf(VERSION) + invite.identityKey + invite.noiseStatic +
            invite.onion.toByteArray(Charsets.US_ASCII) + invite.secret
        return PREFIX + Base32.encode(payload + checksum(payload))
    }

    /**
     * The text put into a QR code: the same invitation in capital letters. Capitals and digits let the QR code use its
     * compact "alphanumeric" mode, which makes the code much smaller and easier to scan. [decode] accepts both cases.
     */
    fun toQrText(inviteText: String): String = inviteText.uppercase()

    /** Reads an invitation; spaces, line breaks and dashes are ignored. Returns null for anything that is not valid. */
    fun decode(text: String): Invite? {
        val compact = text.filterNot { it.isWhitespace() || it == '-' }
        if (!compact.startsWith(PREFIX, ignoreCase = true)) return null
        val bytes = Base32.decode(compact.substring(PREFIX.length)) ?: return null
        if (bytes.size != 1 + 32 + 32 + 56 + SECRET_SIZE + CHECKSUM) return null
        val payload = bytes.copyOf(bytes.size - CHECKSUM)
        if (!MessageDigest.isEqual(checksum(payload), bytes.copyOfRange(bytes.size - CHECKSUM, bytes.size))) return null
        if (payload[0] != VERSION) return null
        val onion = String(payload, 65, 56, Charsets.US_ASCII)
        if (!ContactRules.isValidOnion(onion)) return null
        return Invite(
            identityKey = payload.copyOfRange(1, 33),
            noiseStatic = payload.copyOfRange(33, 65),
            onion = onion,
            secret = payload.copyOfRange(121, 137),
        )
    }
}
