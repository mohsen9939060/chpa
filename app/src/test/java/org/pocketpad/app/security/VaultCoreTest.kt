package org.pocketpad.app.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.pocketpad.app.security.crypto.Aead
import org.pocketpad.app.security.vault.LockoutPolicy
import org.pocketpad.app.security.vault.SecretWrapper
import org.pocketpad.app.security.vault.VaultCodec
import org.pocketpad.app.security.vault.VaultCore
import org.pocketpad.app.security.vault.VaultKeyLostException

class VaultCoreTest {

    /** In-memory stand-in for the Android Keystore wrapper. */
    private class FakeWrapper(var lost: Boolean = false) : SecretWrapper {
        private val key = ByteArray(32) { (it * 7).toByte() }
        private val aad = "fake".toByteArray()
        override fun wrap(secret: ByteArray) = Aead.encrypt(key, secret, aad)
        override fun unwrap(wrapped: ByteArray): ByteArray {
            if (lost) throw VaultKeyLostException("lost")
            return Aead.decrypt(key, wrapped, aad) ?: throw VaultKeyLostException("bad")
        }
    }

    private val iterations = 1000

    @Test
    fun rightPinOpensAndReturnsTheSameDataKey() {
        val w = FakeWrapper()
        val created = VaultCore.create("123456".toCharArray(), w, iterations)
        val opened = VaultCore.open("123456".toCharArray(), created.record, w)
        assertNotNull(opened)
        assertArrayEquals(created.dataKey, opened)
    }

    @Test
    fun wrongPinIsRejected() {
        val w = FakeWrapper()
        val created = VaultCore.create("123456".toCharArray(), w, iterations)
        assertNull(VaultCore.open("123457".toCharArray(), created.record, w))
        assertNull(VaultCore.open("1234567".toCharArray(), created.record, w))
    }

    @Test(expected = VaultKeyLostException::class)
    fun lostHardwareKeyIsReportedNotTreatedAsWrongPin() {
        val w = FakeWrapper()
        val created = VaultCore.create("123456".toCharArray(), w, iterations)
        w.lost = true
        VaultCore.open("123456".toCharArray(), created.record, w)
    }

    @Test
    fun twoVaultsWithTheSamePinHaveDifferentKeys() {
        val w = FakeWrapper()
        val a = VaultCore.create("123456".toCharArray(), w, iterations)
        val b = VaultCore.create("123456".toCharArray(), w, iterations)
        assertFalse(a.dataKey.contentEquals(b.dataKey))
        assertFalse(a.record.salt.contentEquals(b.record.salt))
    }

    @Test
    fun codecRoundTripKeepsEverything() {
        val w = FakeWrapper()
        val created = VaultCore.create("123456".toCharArray(), w, iterations)
        val withAttempts = created.record.withAttempts(3, 12345L)
        val decoded = VaultCodec.decode(VaultCodec.encode(withAttempts))
        assertNotNull(decoded)
        assertEquals(iterations, decoded!!.iterations)
        assertEquals(3, decoded.failedAttempts)
        assertEquals(12345L, decoded.lockedUntilMs)
        assertArrayEquals(created.dataKey, VaultCore.open("123456".toCharArray(), decoded, w))
    }

    @Test
    fun codecRejectsGarbageAndTruncation() {
        assertNull(VaultCodec.decode(ByteArray(0)))
        assertNull(VaultCodec.decode(ByteArray(64) { 1 }))
        val w = FakeWrapper()
        val encoded = VaultCodec.encode(VaultCore.create("123456".toCharArray(), w, iterations).record)
        assertNull(VaultCodec.decode(encoded.copyOf(encoded.size - 3)))
    }

    @Test
    fun lockoutGrowsAndNeverShrinks() {
        assertEquals(0L, LockoutPolicy.delayMsAfterFailures(4))
        assertEquals(30_000L, LockoutPolicy.delayMsAfterFailures(5))
        assertTrue(LockoutPolicy.delayMsAfterFailures(8) > LockoutPolicy.delayMsAfterFailures(7))
        assertEquals(3_600_000L, LockoutPolicy.delayMsAfterFailures(50))
    }
}
