package org.pocketpad.app.session

import org.pocketpad.app.contacts.ContactTrust

/** What the responder knows about a contact it already has. */
class KnownContact(val identityKey: ByteArray, val noiseStatic: ByteArray?, val trust: ContactTrust)

/** Looks up invitations and consumes them (each works once, for a limited time). */
interface InviteChecker {
    /** Returns the name chosen for the invited person and uses the invitation up, or null if it is unknown, used or expired. */
    fun consume(secret: ByteArray, nowMs: Long): String?
}

interface KnownContacts {
    fun find(identityKey: ByteArray): KnownContact?
}

/** The responder's decision about a connection that proved who it is. */
sealed interface Decision {
    /** An invitation was used: add this person as a contact. */
    class NewContact(val name: String, val identityKey: ByteArray, val onion: String, val noiseStatic: ByteArray) : Decision

    /** A known contact connected. [pinNoiseStatic] is true when its chat key was not stored yet and must be remembered now. */
    class KnownContactOk(val identityKey: ByteArray, val pinNoiseStatic: Boolean) : Decision

    /** We called ourselves (the "test: connect to myself" button). */
    data object SelfTest : Decision

    data object Reject : Decision
}

/** The rules of who may connect (pure logic). Everything not allowed here is answered with silence. */
object SessionPolicy {

    fun decide(
        hello: Hello,
        peerNoiseStatic: ByteArray,
        ownIdentityKey: ByteArray,
        ownNoiseStatic: ByteArray,
        invites: InviteChecker,
        contacts: KnownContacts,
        nowMs: Long,
    ): Decision {
        val peerIdentity = hello.block.identityKey
        return when (hello.kind) {
            HelloKind.INVITE -> {
                val secret = hello.inviteSecret ?: return Decision.Reject
                // Someone we already know cannot be added again, and the invitation is not used up for them.
                if (contacts.find(peerIdentity) != null) return Decision.Reject
                if (peerIdentity.contentEquals(ownIdentityKey)) return Decision.Reject
                val name = invites.consume(secret, nowMs) ?: return Decision.Reject
                Decision.NewContact(name, peerIdentity, hello.block.onion, peerNoiseStatic)
            }
            HelloKind.HELLO -> {
                if (peerIdentity.contentEquals(ownIdentityKey)) {
                    return if (peerNoiseStatic.contentEquals(ownNoiseStatic)) Decision.SelfTest else Decision.Reject
                }
                val known = contacts.find(peerIdentity) ?: return Decision.Reject
                if (known.trust == ContactTrust.KEY_CHANGED) return Decision.Reject
                val pinned = known.noiseStatic
                when {
                    pinned == null -> Decision.KnownContactOk(peerIdentity, pinNoiseStatic = true)
                    pinned.contentEquals(peerNoiseStatic) -> Decision.KnownContactOk(peerIdentity, pinNoiseStatic = false)
                    else -> Decision.Reject
                }
            }
        }
    }
}
