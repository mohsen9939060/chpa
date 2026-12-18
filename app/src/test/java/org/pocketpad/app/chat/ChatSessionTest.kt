package org.pocketpad.app.chat

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.pocketpad.app.contacts.ContactTrust
import org.pocketpad.app.contacts.Signer
import org.pocketpad.app.identity.JdkEd25519
import org.pocketpad.app.identity.NoiseStaticKey
import org.pocketpad.app.noise.JdkNoiseDh
import org.pocketpad.app.noise.NoiseFraming
import org.pocketpad.app.session.ClientResult
import org.pocketpad.app.session.ClientTarget
import org.pocketpad.app.session.Decision
import org.pocketpad.app.session.HelloKind
import org.pocketpad.app.session.InviteChecker
import org.pocketpad.app.session.KnownContact
import org.pocketpad.app.session.KnownContacts
import org.pocketpad.app.session.LocalIdentity
import org.pocketpad.app.session.ServerResult
import org.pocketpad.app.session.SessionHandshake
import org.pocketpad.app.session.SessionPolicy

/** Full chat sessions over real loopback sockets: handshake, messages, acknowledgements. */
class ChatSessionTest {

    private val ed = JdkEd25519()
    private val dh = JdkNoiseDh()

    private inner class Peer(val onion: String) {
        val pair = ed.generate()
        val noise = NoiseStaticKey.derive(pair.seed, dh)
        val me = LocalIdentity(pair.publicKey, noise, onion, Signer { ed.sign(pair.seed, it) })
    }

    private val noInvites = object : InviteChecker { override fun consume(secret: ByteArray, nowMs: Long): String? = null }

    private fun known(peer: Peer) = object : KnownContacts {
        override fun find(identityKey: ByteArray) =
            if (identityKey.contentEquals(peer.pair.publicKey)) KnownContact(peer.pair.publicKey, peer.noise.publicKey, ContactTrust.VERIFIED) else null
    }

    /** A message with a unique id: the first two bytes hold the number n, the rest is fixed. */
    private fun msg(n: Int, body: String) =
        ChatFrame.Message(ByteArray(16) { i -> if (i == 0) (n shr 8).toByte() else if (i == 1) n.toByte() else i.toByte() }, 1_000L + n, 0, body)

    private class Result<S, C>(val server: S, val client: C)

    /** Runs the receiver of [a] against a sender of [b]; [onServer] and [onClient] get the open connection and transport. */
    private fun <S, C> run(
        a: Peer, b: Peer,
        onServer: (Socket, org.pocketpad.app.noise.NoiseTransport) -> S,
        onClient: (Socket, org.pocketpad.app.noise.NoiseTransport) -> C,
    ): Result<S?, C?> {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { ss ->
            ss.soTimeout = 10_000
            var serverResult: S? = null
            var failure: Throwable? = null
            val thread = Thread {
                try {
                    ss.accept().use { s ->
                        s.soTimeout = 5_000
                        val r = SessionHandshake.accept(
                            s.getInputStream(), s.getOutputStream(), a.me, dh, ed,
                            decide = { hello, noise -> SessionPolicy.decide(hello, noise, a.me.identityKey, a.noise.publicKey, noInvites, known(b), 0L) },
                            commit = { _, _ -> true },
                        )
                        if (r is ServerResult.Served && r.decision is Decision.KnownContactOk) serverResult = onServer(s, r.transport)
                    }
                } catch (e: Throwable) { failure = e }
            }
            thread.start()
            var clientResult: C? = null
            Socket(InetAddress.getLoopbackAddress(), ss.localPort).use { s ->
                s.soTimeout = 5_000
                val r = SessionHandshake.connect(
                    s.getInputStream(), s.getOutputStream(), b.me,
                    ClientTarget(a.onion, a.noise.publicKey, a.pair.publicKey), HelloKind.HELLO, null, dh, ed,
                )
                if (r is ClientResult.Accepted) clientResult = onClient(s, r.transport)
            }
            thread.join(15_000)
            failure?.let { throw it }
            return Result(serverResult, clientResult)
        }
    }

    private val onionA = "a".repeat(52) + "2345"
    private val onionB = "b".repeat(52) + "6723"

    private class Store : MessageSink {
        val seen = LinkedHashMap<String, String>()
        var accepted = 0
        override fun accept(message: ChatFrame.Message): Boolean {
            val key = message.msgId.joinToString("") { "%02x".format(it) }
            if (!seen.containsKey(key)) seen[key] = message.body
            accepted++
            return true
        }
    }

    @Test
    fun messagesAreDeliveredInOrderAndAcknowledged() {
        val a = Peer(onionA); val b = Peer(onionB)
        val store = Store()
        val texts = listOf("سلام", "سڵاو", "hello there", "line1\nline2")
        val sent = texts.mapIndexed { i, t -> msg(i, t) }
        val r = run(a, b,
            onServer = { s, t -> ChatReceiver.receiveAll(s.getInputStream(), s.getOutputStream(), t, store) },
            onClient = { s, t -> ChatSender.sendAll(s.getInputStream(), s.getOutputStream(), t, sent) },
        )
        assertEquals(4, r.server)
        assertEquals(4, r.client!!.size)
        assertEquals(texts, store.seen.values.toList())
        sent.forEachIndexed { i, m -> assertArrayEquals(m.msgId, r.client!![i]) }
    }

    @Test
    fun aRepeatedMessageIsStoredOnceButAcknowledgedAgain() {
        val a = Peer(onionA); val b = Peer(onionB)
        val store = Store()
        val one = listOf(msg(1, "only once"))
        repeat(2) {
            val r = run(a, b,
                onServer = { s, t -> ChatReceiver.receiveAll(s.getInputStream(), s.getOutputStream(), t, store) },
                onClient = { s, t -> ChatSender.sendAll(s.getInputStream(), s.getOutputStream(), t, one) },
            )
            assertEquals(1, r.client!!.size)
        }
        assertEquals(1, store.seen.size)
        assertEquals(2, store.accepted)
    }

    @Test
    fun nothingIsAcknowledgedWhenStoringFails() {
        val a = Peer(onionA); val b = Peer(onionB)
        val r = run(a, b,
            onServer = { s, t -> ChatReceiver.receiveAll(s.getInputStream(), s.getOutputStream(), t) { false } },
            onClient = { s, t -> ChatSender.sendAll(s.getInputStream(), s.getOutputStream(), t, listOf(msg(1, "a"), msg(2, "b"))) },
        )
        assertEquals(0, r.server)
        assertTrue(r.client!!.isEmpty())
    }

    @Test
    fun garbageInsteadOfAFrameEndsTheSessionWithoutAcknowledgement() {
        val a = Peer(onionA); val b = Peer(onionB)
        val store = Store()
        val r = run(a, b,
            onServer = { s, t -> ChatReceiver.receiveAll(s.getInputStream(), s.getOutputStream(), t, store) },
            onClient = { s, _ ->
                NoiseFraming.write(s.getOutputStream(), ByteArray(300) { 7 })
                NoiseFraming.read(s.getInputStream())
            },
        )
        assertEquals(0, r.server)
        assertEquals(0, store.seen.size)
        assertTrue(r.client == null)
    }

    @Test
    fun anAcknowledgementForTheWrongMessageStopsTheSender() {
        val a = Peer(onionA); val b = Peer(onionB)
        val r = run(a, b,
            onServer = { s, t ->
                ChatWire.read(s.getInputStream(), t)
                ChatWire.write(s.getOutputStream(), t, ChatFrame.Ack(ByteArray(16) { 99 }))
                1
            },
            onClient = { s, t -> ChatSender.sendAll(s.getInputStream(), s.getOutputStream(), t, listOf(msg(1, "a"), msg(2, "b"))) },
        )
        assertTrue(r.client!!.isEmpty())
    }

    @Test
    fun aSessionAcceptsAtMostTheLimitAndTheRestWaitsForTheNextOne() {
        val a = Peer(onionA); val b = Peer(onionB)
        val store = Store()
        val many = (0 until ChatReceiver.MAX_PER_SESSION + 20).map { msg(it, "m$it") }
        val r = run(a, b,
            onServer = { s, t -> ChatReceiver.receiveAll(s.getInputStream(), s.getOutputStream(), t, store) },
            onClient = { s, t -> ChatSender.sendAll(s.getInputStream(), s.getOutputStream(), t, many) },
        )
        assertEquals(ChatReceiver.MAX_PER_SESSION, r.server)
        assertEquals(ChatReceiver.MAX_PER_SESSION, r.client!!.size)
        assertEquals(ChatReceiver.MAX_PER_SESSION, store.seen.size)
    }

    @Test
    fun theEndMarkerLetsTheReceiverFinishCleanly() {
        val a = Peer(onionA); val b = Peer(onionB)
        val r = run(a, b,
            onServer = { s, t -> ChatReceiver.receiveAll(s.getInputStream(), s.getOutputStream(), t, Store()) },
            onClient = { s, t -> ChatSender.sendAll(s.getInputStream(), s.getOutputStream(), t, emptyList()) },
        )
        assertEquals(0, r.server)
        assertEquals(0, r.client!!.size)
    }
}
