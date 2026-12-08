package org.pocketpad.app.contacts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.pocketpad.app.identity.JdkEd25519

class ContactCoreTest {

    private val ed = JdkEd25519()
    private val onionA = "a".repeat(52) + "2345"
    private val onionB = "b".repeat(52) + "6723"

    private fun contact(identity: ByteArray, onion: String = onionA, version: Long = 0, trust: ContactTrust = ContactTrust.UNVERIFIED) =
        Contact(1, "Sara", identity, onion, version, null, trust, 0L)

    @Test
    fun namesAreCleanedAndLimited() {
        assertEquals("Sara K", ContactRules.cleanName("  Sara   K  "))
        assertNull(ContactRules.cleanName("   "))
        assertNull(ContactRules.cleanName("a".repeat(41)))
        assertNull(ContactRules.cleanName("bad\u0007name"))
        assertEquals("a".repeat(40), ContactRules.cleanName("a".repeat(40)))
        assertEquals("\u0633\u0627\u0631\u0627", ContactRules.cleanName("\u0633\u0627\u0631\u0627"))
    }

    @Test
    fun checkFindsTheFirstProblem() {
        val key = ByteArray(32) { 1 }
        assertNull(ContactRules.check("Sara", key, onionA, null))
        assertNull(ContactRules.check("Sara", key, onionA, ByteArray(32)))
        assertEquals(ContactError.BAD_NAME, ContactRules.check("", key, onionA, null))
        assertEquals(ContactError.BAD_IDENTITY_KEY, ContactRules.check("Sara", ByteArray(31), onionA, null))
        assertEquals(ContactError.BAD_ONION, ContactRules.check("Sara", key, "short.onion", null))
        assertEquals(ContactError.BAD_ONION, ContactRules.check("Sara", key, onionA.uppercase(), null))
        assertEquals(ContactError.BAD_NOISE_KEY, ContactRules.check("Sara", key, onionA, ByteArray(5)))
    }

    @Test
    fun trustCodesRoundTripAndUnknownCodesAreTreatedAsChanged() {
        for (t in ContactTrust.entries) assertEquals(t, ContactTrust.fromCode(t.code))
        assertEquals(ContactTrust.KEY_CHANGED, ContactTrust.fromCode(99))
    }

    @Test
    fun aDifferentIdentityKeyIsNeverTrustedAutomatically() {
        val key = ByteArray(32) { 1 }
        assertEquals(KeyMatch.NEW, ContactPolicy.classify(null, key))
        assertEquals(KeyMatch.SAME, ContactPolicy.classify(contact(key), key.copyOf()))
        assertEquals(KeyMatch.CHANGED, ContactPolicy.classify(contact(key), ByteArray(32) { 2 }))
    }

    @Test
    fun fingerprintIsShortAndStable() {
        val c = contact(ByteArray(32) { 5 })
        assertTrue(Regex("^[A-Z2-7]{4}(-[A-Z2-7]{4}){3}$").matches(c.fingerprint))
        assertEquals(c.fingerprint, contact(ByteArray(32) { 5 }).fingerprint)
    }

    @Test
    fun aSignedAddressStatementIsAcceptedWhenNewerAndForTheSameIdentity() {
        val pair = ed.generate()
        val c = contact(pair.publicKey, onionA, version = 3)
        val statement = AddressStatement.create(pair.publicKey, onionB, 4) { msg -> ed.sign(pair.seed, msg) }
        assertTrue(statement.hasValidSignature(ed))
        assertTrue(AddressUpdatePolicy.accepts(c, statement, ed))
    }

    @Test
    fun oldOrEqualVersionsAreRejectedSoAGivenUpAddressCannotComeBack() {
        val pair = ed.generate()
        val c = contact(pair.publicKey, onionA, version = 5)
        val same = AddressStatement.create(pair.publicKey, onionB, 5) { msg -> ed.sign(pair.seed, msg) }
        val older = AddressStatement.create(pair.publicKey, onionB, 2) { msg -> ed.sign(pair.seed, msg) }
        assertFalse(AddressUpdatePolicy.accepts(c, same, ed))
        assertFalse(AddressUpdatePolicy.accepts(c, older, ed))
    }

    @Test
    fun aStatementFromAnotherIdentityOrWithATamperedAddressIsRejected() {
        val owner = ed.generate()
        val stranger = ed.generate()
        val c = contact(owner.publicKey, onionA, version = 0)
        val fromStranger = AddressStatement.create(stranger.publicKey, onionB, 1) { msg -> ed.sign(stranger.seed, msg) }
        assertFalse(AddressUpdatePolicy.accepts(c, fromStranger, ed))

        val good = AddressStatement.create(owner.publicKey, onionB, 1) { msg -> ed.sign(owner.seed, msg) }
        val tampered = AddressStatement(owner.publicKey, onionA, 1, good.signature)
        assertFalse(AddressUpdatePolicy.accepts(c, tampered, ed))
        val badSignature = AddressStatement(owner.publicKey, onionB, 1, ByteArray(64))
        assertFalse(AddressUpdatePolicy.accepts(c, badSignature, ed))
    }

    @Test
    fun theVersionNumberIsPartOfTheSignedBytes() {
        val pair = ed.generate()
        val good = AddressStatement.create(pair.publicKey, onionB, 7) { msg -> ed.sign(pair.seed, msg) }
        val replayedWithHigherNumber = AddressStatement(pair.publicKey, onionB, 8, good.signature)
        assertFalse(replayedWithHigherNumber.hasValidSignature(ed))
        assertFalse(AddressStatement.signedBytes(pair.publicKey, onionB, 7).contentEquals(AddressStatement.signedBytes(pair.publicKey, onionB, 8)))
    }
}
