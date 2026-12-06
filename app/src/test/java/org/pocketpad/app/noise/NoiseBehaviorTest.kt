package org.pocketpad.app.noise

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoiseBehaviorTest {

    private val dh = JdkNoiseDh()
    private val prologue = "chpa/test".toByteArray()

    private class Pair2(val initiator: HandshakeState, val responder: HandshakeState, val initKey: DhKeyPair, val respKey: DhKeyPair)

    private fun start(initPrologue: ByteArray = prologue, respPrologue: ByteArray = prologue): Pair2 {
        val a = dh.generate()
        val b = dh.generate()
        return Pair2(
            HandshakeState(NoisePattern.XX, true, initPrologue, a, null, dh),
            HandshakeState(NoisePattern.XX, false, respPrologue, b, null, dh),
            a, b,
        )
    }

    private fun fullHandshake(): Triple<NoiseTransport, NoiseTransport, Pair2> {
        val p = start()
        val m1 = p.initiator.writeMessage("hello".toByteArray())
        assertArrayEquals("hello".toByteArray(), p.responder.readMessage(m1))
        val m2 = p.responder.writeMessage("proof-b".toByteArray())
        assertArrayEquals("proof-b".toByteArray(), p.initiator.readMessage(m2))
        val m3 = p.initiator.writeMessage("proof-a".toByteArray())
        assertArrayEquals("proof-a".toByteArray(), p.responder.readMessage(m3))
        return Triple(p.initiator.split(), p.responder.split(), p)
    }

    @Test
    fun xxHandshakeAuthenticatesBothSidesAndCarriesTransportMessages() {
        val (a, b, p) = fullHandshake()
        assertArrayEquals(p.respKey.publicKey, a.remoteStatic)
        assertArrayEquals(p.initKey.publicKey, b.remoteStatic)
        assertArrayEquals(a.handshakeHash, b.handshakeHash)
        assertArrayEquals("to b".toByteArray(), b.decrypt(a.encrypt("to b".toByteArray())))
        assertArrayEquals("to a".toByteArray(), a.decrypt(b.encrypt("to a".toByteArray())))
    }

    @Test(expected = NoiseException::class)
    fun aTamperedHandshakeMessageIsRejected() {
        val p = start()
        p.responder.readMessage(p.initiator.writeMessage(ByteArray(0)))
        val m2 = p.responder.writeMessage("x".toByteArray())
        m2[m2.size - 1] = (m2[m2.size - 1].toInt() xor 1).toByte()
        p.initiator.readMessage(m2)
    }

    @Test(expected = NoiseException::class)
    fun differentPrologueBreaksTheHandshake() {
        val p = start(respPrologue = "other".toByteArray())
        p.responder.readMessage(p.initiator.writeMessage(ByteArray(0)))
        p.initiator.readMessage(p.responder.writeMessage(ByteArray(0)))
    }

    @Test
    fun messagesInTheWrongOrderAreRefused() {
        val p = start()
        try { p.responder.writeMessage(ByteArray(0)); throw AssertionError("responder wrote first") } catch (e: NoiseException) { /* expected */ }
        try { p.initiator.readMessage(ByteArray(40)); throw AssertionError("initiator read first") } catch (e: NoiseException) { /* expected */ }
    }

    @Test
    fun transportMessagesCannotBeReplayedOrReordered() {
        val (a, b, _) = fullHandshake()
        val first = a.encrypt("one".toByteArray())
        val second = a.encrypt("two".toByteArray())
        assertNull(b.decrypt(second))
        assertArrayEquals("one".toByteArray(), b.decrypt(first))
        assertNull(b.decrypt(first))
        assertArrayEquals("two".toByteArray(), b.decrypt(second))
        assertNull(b.decrypt(ByteArray(5)))
    }

    @Test
    fun twoEncryptionsOfTheSameTextDiffer() {
        val (a, _, _) = fullHandshake()
        assertFalse(a.encrypt("same".toByteArray()).contentEquals(a.encrypt("same".toByteArray())))
    }

    @Test(expected = NoiseException::class)
    fun aPointOfSmallOrderIsRejected() {
        val p = start()
        // A first message whose ephemeral key is all zeros: the response would need a DH with it.
        p.responder.readMessage(ByteArray(32))
        p.responder.writeMessage(ByteArray(0))
    }

    @Test
    fun theTransportSizeLimitIsEnforced() {
        val (a, b, _) = fullHandshake()
        val biggest = ByteArray(NOISE_MAX_MESSAGE - 16) { 7 }
        assertEquals(biggest.size, b.decrypt(a.encrypt(biggest))!!.size)
        try { a.encrypt(ByteArray(NOISE_MAX_MESSAGE - 15)); throw AssertionError("too long was accepted") } catch (e: NoiseException) { /* expected */ }
    }

    @Test
    fun framingRoundTripsAndStopsCleanly() {
        val out = ByteArrayOutputStream()
        NoiseFraming.write(out, "abc".toByteArray())
        NoiseFraming.write(out, ByteArray(0))
        val input = ByteArrayInputStream(out.toByteArray())
        assertArrayEquals("abc".toByteArray(), NoiseFraming.read(input))
        assertEquals(0, NoiseFraming.read(input)!!.size)
        assertNull(NoiseFraming.read(input))
    }

    @Test
    fun framingRejectsTruncatedAndOversizedInput() {
        try { NoiseFraming.read(ByteArrayInputStream(byteArrayOf(0, 10, 1, 2))); throw AssertionError("truncated accepted") } catch (e: EOFException) { /* expected */ }
        try { NoiseFraming.read(ByteArrayInputStream(byteArrayOf(0))); throw AssertionError("half prefix accepted") } catch (e: EOFException) { /* expected */ }
        try { NoiseFraming.read(ByteArrayInputStream(byteArrayOf(1, 0) + ByteArray(256)), maxLength = 100); throw AssertionError("oversized accepted") } catch (e: IOException) { /* expected */ }
        assertNotNull(NoiseFraming.read(ByteArrayInputStream(byteArrayOf(0, 1, 9)), maxLength = 100))
        assertTrue(true)
    }
}
