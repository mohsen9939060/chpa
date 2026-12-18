package org.pocketpad.app.session

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import org.pocketpad.app.contacts.Signer
import org.pocketpad.app.identity.Ed25519
import org.pocketpad.app.noise.DhKeyPair
import org.pocketpad.app.noise.HandshakeState
import org.pocketpad.app.noise.NoiseDh
import org.pocketpad.app.noise.NoiseException
import org.pocketpad.app.noise.NoiseFraming
import org.pocketpad.app.noise.NoisePattern
import org.pocketpad.app.noise.NoiseTransport

/** Who we are in a session: identity key, chat key pair, our onion address and a way to sign with the identity. */
class LocalIdentity(val identityKey: ByteArray, val noise: DhKeyPair, val onion: String, val signer: Signer)

/** What we learn about the other side once it has proven itself. */
class PeerInfo(val identityKey: ByteArray, val onion: String, val noiseStatic: ByteArray)

/** Everything the initiator knows about the responder before connecting (from an invitation or a contact). */
class ClientTarget(val onion: String, val noiseStatic: ByteArray, val identityKey: ByteArray)

sealed interface ClientResult {
    /** The responder accepted and proved it is the expected identity. [transport] carries the encrypted messages that follow. */
    class Accepted(val peer: PeerInfo, val transport: NoiseTransport) : ClientResult

    /** The connection ended without an answer: offline, or refused (a refusal is silence on purpose). */
    data object NoAnswer : ClientResult

    /** An answer came but it was wrong (bad signature, wrong identity or address, broken message). */
    class Failed(val reason: String) : ClientResult
}

sealed interface ServerResult {
    /** [transport] carries the encrypted messages that may follow. Whoever does not use it must call destroy(). */
    class Served(val peer: PeerInfo, val decision: Decision, val transport: NoiseTransport) : ServerResult

    /** Nothing was answered: unknown sender, bad message, refused or an error. */
    data object Dropped : ServerResult
}

/**
 * The session handshake. It uses Noise IK: the initiator already knows the responder's chat key (from the
 * invitation or the contact), sends its own key and proof in the very first message, and the responder
 * answers only if it accepts. A stranger therefore learns nothing about the responder and gets silence.
 * The prologue contains the responder's address, so a connection cannot be redirected to another address.
 */
object SessionHandshake {
    private const val MAX_FIRST = 2048
    private const val MAX_REPLY = 1024
    private val PROLOGUE = "chpa/session/v1/".toByteArray(Charsets.US_ASCII)

    private fun prologue(responderOnion: String) = PROLOGUE + responderOnion.toByteArray(Charsets.US_ASCII)

    /** Runs the initiator side on an open connection. */
    fun connect(
        input: InputStream,
        output: OutputStream,
        me: LocalIdentity,
        target: ClientTarget,
        kind: HelloKind,
        inviteSecret: ByteArray?,
        dh: NoiseDh,
        ed25519: Ed25519,
    ): ClientResult {
        try {
            val hs = HandshakeState(NoisePattern.ALL.getValue("IK"), true, prologue(target.onion), me.noise, target.noiseStatic, dh)
            val ephemeral = hs.ephemeralPublic()
            val block = AuthBlock.create(Role.INITIATOR, me.identityKey, me.noise.publicKey, me.onion, target.noiseStatic, ephemeral, me.signer)
            NoiseFraming.write(output, hs.writeMessage(Hello(kind, block, inviteSecret).encode()))

            val reply = NoiseFraming.read(input, MAX_REPLY) ?: return ClientResult.NoAnswer
            val payload = hs.readMessage(reply)
            val parsed = Reply.decode(payload) ?: return ClientResult.Failed("Malformed reply")
            val responderNoise = hs.peerStatic ?: return ClientResult.Failed("No chat key")
            if (!responderNoise.contentEquals(target.noiseStatic)) return ClientResult.Failed("Unexpected chat key")
            if (!parsed.block.identityKey.contentEquals(target.identityKey)) return ClientResult.Failed("Unexpected identity")
            if (parsed.block.onion != target.onion) return ClientResult.Failed("Unexpected address")
            if (!parsed.block.verify(ed25519, Role.RESPONDER, responderNoise, me.noise.publicKey, ephemeral)) {
                return ClientResult.Failed("Bad signature")
            }
            val transport = hs.split()
            return ClientResult.Accepted(PeerInfo(parsed.block.identityKey, parsed.block.onion, responderNoise), transport)
        } catch (e: NoiseException) {
            return ClientResult.Failed("Handshake failed")
        } catch (e: IOException) {
            return ClientResult.NoAnswer
        }
    }

    /**
     * Runs the responder side on an accepted connection.
     * [decide] applies the rules ([SessionPolicy]); [commit] stores the result (for example adds the contact) and
     * returns false if that failed, in which case nothing is answered.
     */
    fun accept(
        input: InputStream,
        output: OutputStream,
        me: LocalIdentity,
        dh: NoiseDh,
        ed25519: Ed25519,
        decide: (Hello, ByteArray) -> Decision,
        commit: (Decision, PeerInfo) -> Boolean,
    ): ServerResult {
        try {
            val hs = HandshakeState(NoisePattern.ALL.getValue("IK"), false, prologue(me.onion), me.noise, null, dh)
            val first = NoiseFraming.read(input, MAX_FIRST) ?: return ServerResult.Dropped
            val hello = Hello.decode(hs.readMessage(first)) ?: return ServerResult.Dropped
            val peerNoise = hs.peerStatic ?: return ServerResult.Dropped
            val peerEphemeral = hs.peerEphemeral ?: return ServerResult.Dropped
            if (!hello.block.verify(ed25519, Role.INITIATOR, peerNoise, me.noise.publicKey, peerEphemeral)) {
                return ServerResult.Dropped
            }
            val decision = decide(hello, peerNoise)
            if (decision is Decision.Reject) return ServerResult.Dropped
            val peer = PeerInfo(hello.block.identityKey, hello.block.onion, peerNoise)
            if (!commit(decision, peer)) return ServerResult.Dropped

            val block = AuthBlock.create(Role.RESPONDER, me.identityKey, me.noise.publicKey, me.onion, peerNoise, peerEphemeral, me.signer)
            NoiseFraming.write(output, hs.writeMessage(Reply(block).encode()))
            val transport = hs.split()
            return ServerResult.Served(peer, decision, transport)
        } catch (e: NoiseException) {
            return ServerResult.Dropped
        } catch (e: IOException) {
            return ServerResult.Dropped
        }
    }
}
