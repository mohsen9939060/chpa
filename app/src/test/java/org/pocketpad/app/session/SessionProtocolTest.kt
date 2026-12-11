package org.pocketpad.app.session

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.pocketpad.app.contacts.ContactTrust
import org.pocketpad.app.contacts.Signer
import org.pocketpad.app.identity.Base32
import org.pocketpad.app.identity.JdkEd25519
import org.pocketpad.app.identity.NoiseStaticKey
import org.pocketpad.app.noise.JdkNoiseDh

class SessionProtocolTest {

    private val ed = JdkEd25519()
    private val dh = JdkNoiseDh()

    private inner class Peer(val onion: String) {
        val pair = ed.generate()
        val noise = NoiseStaticKey.derive(pair.seed, dh)
        val me = LocalIdentity(pair.publicKey, noise, onion, Signer { ed.sign(pair.seed, it) })
        fun target() = ClientTarget(onion, noise.publicKey, pair.publicKey)
    }

    private val onionA = "a".repeat(52) + "2345"
    private val onionB = "b".repeat(52) + "6723"

    private class Invites(val clock: () -> Long = { 0L }) : InviteChecker {
        val secrets = HashMap<String, Pair<String, Long>>()
        fun add(secret: ByteArray, name: String, expiresAt: Long = Long.MAX_VALUE) { secrets[secret.joinToString("") { "%02x".format(it) }] = name to expiresAt }
        override fun consume(secret: ByteArray, nowMs: Long): String? {
            val key = secret.joinToString("") { "%02x".format(it) }
            val entry = secrets.remove(key) ?: return null
            return if (nowMs <= entry.second) entry.first else null
        }
    }

    private class Contacts : KnownContacts {
        val map = HashMap<String, KnownContact>()
        fun put(c: KnownContact) { map[c.identityKey.joinToString("") { "%02x".format(it) }] = c }
        override fun find(identityKey: ByteArray) = map[identityKey.joinToString("") { "%02x".format(it) }]
    }

    private fun <S, C> runPair(server: (Socket) -> S, client: (Socket) -> C): Pair<S, C> {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { ss ->
            ss.soTimeout = 10_000
            var serverResult: S? = null
            var failure: Throwable? = null
            val thread = Thread {
                try {
                    ss.accept().use { s ->
                        s.soTimeout = 5_000
                        serverResult = server(s)
                    }
                } catch (e: Throwable) {
                    failure = e
                }
            }
            thread.start()
            val clientResult = Socket(InetAddress.getLoopbackAddress(), ss.localPort).use { s ->
                s.soTimeout = 5_000
                client(s)
            }
            thread.join(15_000)
            failure?.let { throw it }
            @Suppress("UNCHECKED_CAST")
            return (serverResult as S) to clientResult
        }
    }

    private fun serve(a: Peer, invites: InviteChecker, contacts: KnownContacts, commit: (Decision, PeerInfo) -> Boolean = { _, _ -> true }): (Socket) -> ServerResult = { s ->
        SessionHandshake.accept(
            s.getInputStream(), s.getOutputStream(), a.me, dh, ed,
            decide = { hello, noise -> SessionPolicy.decide(hello, noise, a.me.identityKey, a.noise.publicKey, invites, contacts, 0L) },
            commit = commit,
        )
    }

    private fun call(b: Peer, target: ClientTarget, kind: HelloKind, secret: ByteArray?): (Socket) -> ClientResult = { s ->
        SessionHandshake.connect(s.getInputStream(), s.getOutputStream(), b.me, target, kind, secret, dh, ed)
    }

    private val secret = ByteArray(16) { (it + 3).toByte() }

    @Test
    fun anInvitationAddsTheFriendAndProvesTheInviterToTheFriend() {
        val a = Peer(onionA); val b = Peer(onionB)
        val invites = Invites().also { it.add(secret, "Sara") }
        val (server, client) = runPair(serve(a, invites, Contacts()), call(b, a.target(), HelloKind.INVITE, secret))
        assertTrue(client is ClientResult.Accepted)
        assertArrayEquals(a.pair.publicKey, (client as ClientResult.Accepted).peer.identityKey)
        assertTrue(server is ServerResult.Served)
        val decision = (server as ServerResult.Served).decision as Decision.NewContact
        assertEquals("Sara", decision.name)
        assertArrayEquals(b.pair.publicKey, decision.identityKey)
        assertEquals(onionB, decision.onion)
        assertArrayEquals(b.noise.publicKey, decision.noiseStatic)
        assertTrue(invites.secrets.isEmpty())
    }

    @Test
    fun anInvitationWorksOnlyOnce() {
        val a = Peer(onionA); val b = Peer(onionB); val c = Peer("c".repeat(52) + "2222")
        val invites = Invites().also { it.add(secret, "Sara") }
        val contacts = Contacts()
        runPair(serve(a, invites, contacts), call(b, a.target(), HelloKind.INVITE, secret))
        val (server, client) = runPair(serve(a, invites, contacts), call(c, a.target(), HelloKind.INVITE, secret))
        assertTrue(server is ServerResult.Dropped)
        assertTrue(client is ClientResult.NoAnswer)
    }

    @Test
    fun aWrongOrExpiredSecretGetsSilence() {
        val a = Peer(onionA); val b = Peer(onionB)
        val invites = Invites().also { it.add(secret, "Sara", expiresAt = -1L) }
        val (s1, c1) = runPair(serve(a, invites, Contacts()), call(b, a.target(), HelloKind.INVITE, secret))
        assertTrue(s1 is ServerResult.Dropped && c1 is ClientResult.NoAnswer)
        val invites2 = Invites().also { it.add(secret, "Sara") }
        val (s2, c2) = runPair(serve(a, invites2, Contacts()), call(b, a.target(), HelloKind.INVITE, ByteArray(16) { 9 }))
        assertTrue(s2 is ServerResult.Dropped && c2 is ClientResult.NoAnswer)
        assertEquals(1, invites2.secrets.size)
    }

    @Test
    fun aKnownContactCanSayHelloAndItsChatKeyGetsPinned() {
        val a = Peer(onionA); val b = Peer(onionB)
        val contacts = Contacts().also { it.put(KnownContact(b.pair.publicKey, null, ContactTrust.UNVERIFIED)) }
        val (server, client) = runPair(serve(a, Invites(), contacts), call(b, a.target(), HelloKind.HELLO, null))
        assertTrue(client is ClientResult.Accepted)
        val decision = (server as ServerResult.Served).decision as Decision.KnownContactOk
        assertTrue(decision.pinNoiseStatic)
        val pinned = Contacts().also { it.put(KnownContact(b.pair.publicKey, b.noise.publicKey, ContactTrust.VERIFIED)) }
        val (server2, _) = runPair(serve(a, Invites(), pinned), call(b, a.target(), HelloKind.HELLO, null))
        assertFalse(((server2 as ServerResult.Served).decision as Decision.KnownContactOk).pinNoiseStatic)
    }

    @Test
    fun strangersAndBlockedContactsGetSilence() {
        val a = Peer(onionA); val b = Peer(onionB)
        val (s1, c1) = runPair(serve(a, Invites(), Contacts()), call(b, a.target(), HelloKind.HELLO, null))
        assertTrue(s1 is ServerResult.Dropped && c1 is ClientResult.NoAnswer)
        val changed = Contacts().also { it.put(KnownContact(b.pair.publicKey, null, ContactTrust.KEY_CHANGED)) }
        val (s2, c2) = runPair(serve(a, Invites(), changed), call(b, a.target(), HelloKind.HELLO, null))
        assertTrue(s2 is ServerResult.Dropped && c2 is ClientResult.NoAnswer)
        val otherKey = Contacts().also { it.put(KnownContact(b.pair.publicKey, ByteArray(32) { 1 }, ContactTrust.VERIFIED)) }
        val (s3, c3) = runPair(serve(a, Invites(), otherKey), call(b, a.target(), HelloKind.HELLO, null))
        assertTrue(s3 is ServerResult.Dropped && c3 is ClientResult.NoAnswer)
    }

    @Test
    fun someoneWhoDoesNotKnowTheResponderChatKeyLearnsNothing() {
        val a = Peer(onionA); val b = Peer(onionB)
        val guess = ClientTarget(onionA, dh.generate().publicKey, a.pair.publicKey)
        val invites = Invites().also { it.add(secret, "Sara") }
        val (server, client) = runPair(serve(a, invites, Contacts()), call(b, guess, HelloKind.INVITE, secret))
        assertTrue(server is ServerResult.Dropped && client is ClientResult.NoAnswer)
        assertEquals(1, invites.secrets.size)
    }

    @Test
    fun aConnectionCannotBeSentToAnotherAddress() {
        val a = Peer(onionA); val b = Peer(onionB)
        val invites = Invites().also { it.add(secret, "Sara") }
        val wrongAddress = ClientTarget("d".repeat(52) + "3456", a.noise.publicKey, a.pair.publicKey)
        val (server, client) = runPair(serve(a, invites, Contacts()), call(b, wrongAddress, HelloKind.INVITE, secret))
        assertTrue(server is ServerResult.Dropped && client is ClientResult.NoAnswer)
    }

    @Test
    fun theInitiatorRejectsAResponderWithADifferentIdentity() {
        val a = Peer(onionA); val b = Peer(onionB); val other = ed.generate()
        val invites = Invites().also { it.add(secret, "Sara") }
        val expectsSomeoneElse = ClientTarget(onionA, a.noise.publicKey, other.publicKey)
        val (_, client) = runPair(serve(a, invites, Contacts()), call(b, expectsSomeoneElse, HelloKind.INVITE, secret))
        assertTrue(client is ClientResult.Failed)
    }

    @Test
    fun noReplyIsSentWhenStoringTheContactFails() {
        val a = Peer(onionA); val b = Peer(onionB)
        val invites = Invites().also { it.add(secret, "Sara") }
        val (server, client) = runPair(serve(a, invites, Contacts()) { _, _ -> false }, call(b, a.target(), HelloKind.INVITE, secret))
        assertTrue(server is ServerResult.Dropped && client is ClientResult.NoAnswer)
    }

    @Test
    fun theTestToMyselfWorks() {
        val a = Peer(onionA)
        val (server, client) = runPair(serve(a, Invites(), Contacts()), call(a, a.target(), HelloKind.HELLO, null))
        assertTrue(client is ClientResult.Accepted)
        assertEquals(Decision.SelfTest, (server as ServerResult.Served).decision)
    }

    @Test
    fun theSelfTestDoesNotOpenTheDoorForSomeoneWithTheSameIdentityButAnotherChatKey() {
        val a = Peer(onionA)
        val impostor = LocalIdentity(a.pair.publicKey, dh.generate(), onionB, Signer { ed.sign(a.pair.seed, it) })
        val (server, client) = runPair(serve(a, Invites(), Contacts()), { s ->
            SessionHandshake.connect(s.getInputStream(), s.getOutputStream(), impostor, a.target(), HelloKind.HELLO, null, dh, ed)
        })
        assertTrue(server is ServerResult.Dropped && client is ClientResult.NoAnswer)
    }

    // ---------------- pieces ----------------

    @Test
    fun invitationsRoundTripAndSurviveFormatting() {
        val a = Peer(onionA)
        val invite = Invite(a.pair.publicKey, a.noise.publicKey, onionA, secret)
        val text = InviteCodec.encode(invite)
        assertTrue(text.startsWith("chpa1:"))
        val spaced = text.chunked(20).joinToString(" - ").lowercase().replaceFirst("chpa1:", "CHPA1:")
        for (candidate in listOf(text, "  $text\n", spaced)) {
            val decoded = InviteCodec.decode(candidate)
            assertNotNull(candidate, decoded)
            assertArrayEquals(invite.identityKey, decoded!!.identityKey)
            assertArrayEquals(invite.noiseStatic, decoded.noiseStatic)
            assertEquals(onionA, decoded.onion)
            assertArrayEquals(secret, decoded.secret)
        }
    }

    @Test
    fun brokenInvitationsAreRefused() {
        val a = Peer(onionA)
        val text = InviteCodec.encode(Invite(a.pair.publicKey, a.noise.publicKey, onionA, secret))
        assertNull(InviteCodec.decode(""))
        assertNull(InviteCodec.decode("hello"))
        assertNull(InviteCodec.decode(text.dropLast(3)))
        val flipped = text.dropLast(1) + (if (text.last() == 'A') 'B' else 'A')
        assertNull(InviteCodec.decode(flipped))
        assertNull(InviteCodec.decode("chpa2:" + text.removePrefix("chpa1:")))
        assertNull(InviteCodec.decode(text + "A"))
    }

    @Test
    fun base32DecodeInvertsEncodeAndRejectsBadInput() {
        for (len in 0..40) {
            val data = ByteArray(len) { (it * 7 + len).toByte() }
            assertArrayEquals(data, Base32.decode(Base32.encode(data)))
        }
        assertNull(Base32.decode("MZXW1"))
        assertNull(Base32.decode("M"))
        assertNull(Base32.decode("MZXW6!"))
        assertNull(Base32.decode("MZ"))  // leftover bits are not zero padding of an encoded byte string? "MZ" = 'f' + nonzero
    }

    @Test
    fun anAuthBlockIsBoundToRoleKeysAndTheSession() {
        val a = Peer(onionA); val b = Peer(onionB)
        val eph = ByteArray(32) { 4 }
        val block = AuthBlock.create(Role.INITIATOR, a.pair.publicKey, a.noise.publicKey, onionA, b.noise.publicKey, eph, a.me.signer)
        assertTrue(block.verify(ed, Role.INITIATOR, a.noise.publicKey, b.noise.publicKey, eph))
        assertFalse(block.verify(ed, Role.RESPONDER, a.noise.publicKey, b.noise.publicKey, eph))
        assertFalse(block.verify(ed, Role.INITIATOR, b.noise.publicKey, b.noise.publicKey, eph))
        assertFalse(block.verify(ed, Role.INITIATOR, a.noise.publicKey, a.noise.publicKey, eph))
        assertFalse(block.verify(ed, Role.INITIATOR, a.noise.publicKey, b.noise.publicKey, ByteArray(32) { 5 }))
        val decoded = AuthBlock.decode(block.encode())!!
        assertTrue(decoded.verify(ed, Role.INITIATOR, a.noise.publicKey, b.noise.publicKey, eph))
        assertNull(AuthBlock.decode(ByteArray(10)))
    }

    @Test
    fun messagesWithTheWrongShapeAreRefused() {
        val a = Peer(onionA)
        val block = AuthBlock.create(Role.INITIATOR, a.pair.publicKey, a.noise.publicKey, onionA, a.noise.publicKey, ByteArray(32), a.me.signer)
        val hello = Hello(HelloKind.INVITE, block, secret)
        assertNotNull(Hello.decode(hello.encode()))
        assertNull(Hello.decode(hello.encode() + 0))
        assertNull(Hello.decode(hello.encode().copyOf(hello.encode().size - 1)))
        assertNull(Hello.decode(byteArrayOf(9) + block.encode()))
        assertNull(Hello.decode(ByteArray(0)))
        assertNull(Reply.decode(byteArrayOf(0) + block.encode()))
        assertNotNull(Reply.decode(Reply(block).encode()))
    }

    @Test
    fun theChatKeyIsDerivedFromTheIdentityAndDiffersFromIt() {
        val seed = ByteArray(32) { it.toByte() }
        val k1 = NoiseStaticKey.derive(seed, dh)
        val k2 = NoiseStaticKey.derive(seed.copyOf(), dh)
        assertArrayEquals(k1.publicKey, k2.publicKey)
        assertFalse(k1.privateKey.contentEquals(seed))
        assertFalse(NoiseStaticKey.derive(ByteArray(32) { 1 }, dh).publicKey.contentEquals(k1.publicKey))
    }

    @Test
    fun theRulesRefuseReinvitingSomeoneWeAlreadyKnowAndSelfInvites() {
        val a = Peer(onionA); val b = Peer(onionB)
        val block = AuthBlock.create(Role.INITIATOR, b.pair.publicKey, b.noise.publicKey, onionB, a.noise.publicKey, ByteArray(32), b.me.signer)
        val hello = Hello(HelloKind.INVITE, block, secret)
        val invites = Invites().also { it.add(secret, "Sara") }
        val known = Contacts().also { it.put(KnownContact(b.pair.publicKey, null, ContactTrust.UNVERIFIED)) }
        assertEquals(Decision.Reject, SessionPolicy.decide(hello, b.noise.publicKey, a.pair.publicKey, a.noise.publicKey, invites, known, 0L))
        assertEquals(1, invites.secrets.size)
        val selfBlock = AuthBlock.create(Role.INITIATOR, a.pair.publicKey, a.noise.publicKey, onionA, a.noise.publicKey, ByteArray(32), a.me.signer)
        assertEquals(Decision.Reject, SessionPolicy.decide(Hello(HelloKind.INVITE, selfBlock, secret), a.noise.publicKey, a.pair.publicKey, a.noise.publicKey, invites, Contacts(), 0L))
    }
}
