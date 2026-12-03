package org.pocketpad.app.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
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

    // ---------------- emergency PIN ----------------

    @Test
    fun newVaultHasAnUnusedEmergencySlotThatMatchesNothing() {
        val w = FakeWrapper()
        val created = VaultCore.create("123456".toCharArray(), w, iterations)
        assertNotNull(created.record.duress)
        assertFalse(VaultCore.isDuressConfigured(created.record, created.dataKey))
        assertFalse(VaultCore.matchesDuress("654321".toCharArray(), created.record, w))
        assertFalse(VaultCore.matchesDuress("123456".toCharArray(), created.record, w))
    }

    @Test
    fun emergencyPinMatchesOnlyItselfAndNeverOpensTheRealVault() {
        val w = FakeWrapper()
        val created = VaultCore.create("123456".toCharArray(), w, iterations)
        val updated = VaultCore.withDuressPin(created.record, "999999".toCharArray(), created.dataKey, w)
        assertTrue(VaultCore.isDuressConfigured(updated, created.dataKey))
        assertTrue(VaultCore.matchesDuress("999999".toCharArray(), updated, w))
        assertFalse(VaultCore.matchesDuress("123456".toCharArray(), updated, w))
        assertFalse(VaultCore.matchesDuress("999998".toCharArray(), updated, w))
        assertNull(VaultCore.open("999999".toCharArray(), updated, w))
        assertArrayEquals(created.dataKey, VaultCore.open("123456".toCharArray(), updated, w))
    }

    @Test
    fun removingTheEmergencyPinTurnsTheSlotBackIntoRandomData() {
        val w = FakeWrapper()
        val created = VaultCore.create("123456".toCharArray(), w, iterations)
        val withPin = VaultCore.withDuressPin(created.record, "999999".toCharArray(), created.dataKey, w)
        val removed = VaultCore.withoutDuress(withPin, created.dataKey)
        assertFalse(VaultCore.isDuressConfigured(removed, created.dataKey))
        assertFalse(VaultCore.matchesDuress("999999".toCharArray(), removed, w))
    }

    @Test
    fun realAndUnusedSlotsLookTheSameOnDisk() {
        val w = FakeWrapper()
        val created = VaultCore.create("123456".toCharArray(), w, iterations)
        val real = VaultCore.withDuressPin(created.record, "999999".toCharArray(), created.dataKey, w).duress!!
        val dummy = created.record.duress!!
        assertEquals(real.salt.size, dummy.salt.size)
        assertEquals(real.verifier.size, dummy.verifier.size)
        assertEquals(real.sealedFlag.size, dummy.sealedFlag.size)
        assertEquals(real.verifier[0], dummy.verifier[0])
    }

    @Test
    fun emergencySlotSurvivesTheCodec() {
        val w = FakeWrapper()
        val created = VaultCore.create("123456".toCharArray(), w, iterations)
        val updated = VaultCore.withDuressPin(created.record, "999999".toCharArray(), created.dataKey, w)
        val decoded = VaultCodec.decode(VaultCodec.encode(updated))!!
        assertTrue(VaultCore.matchesDuress("999999".toCharArray(), decoded, w))
        assertTrue(VaultCore.isDuressConfigured(decoded, created.dataKey))
    }

    @Test
    fun versionOneVaultsStillOpenAndGetUpgraded() {
        val w = FakeWrapper()
        val created = VaultCore.create("123456".toCharArray(), w, iterations)
        val r = created.record
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(0x43485056)
            out.writeByte(1)
            out.writeInt(r.iterations)
            out.writeShort(r.salt.size); out.write(r.salt)
            out.writeShort(r.wrappedMaster.size); out.write(r.wrappedMaster)
            out.writeShort(r.wrappedDataKey.size); out.write(r.wrappedDataKey)
            out.writeInt(2)
            out.writeLong(77L)
        }
        val old = VaultCodec.decode(bytes.toByteArray())
        assertNotNull(old)
        assertNull(old!!.duress)
        assertEquals(2, old.failedAttempts)
        assertArrayEquals(created.dataKey, VaultCore.open("123456".toCharArray(), old, w))
        assertFalse(VaultCore.matchesDuress("123456".toCharArray(), old, w))
        val upgraded = VaultCore.upgradeIfNeeded(old, created.dataKey)
        assertNotNull(upgraded.duress)
        assertFalse(VaultCore.isDuressConfigured(upgraded, created.dataKey))
        assertEquals(2, upgraded.failedAttempts)
    }
}
