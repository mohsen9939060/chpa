package org.pocketpad.app.identity

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.pocketpad.app.security.crypto.SubKeys

class IdentityCoreTest {

    private class MemoryStore : IdentityStore {
        var row: StoredIdentity? = null
        var saves = 0
        override fun load() = row
        override fun save(identity: StoredIdentity) { row = identity; saves++ }
    }

    private val dataKey = ByteArray(32) { (it + 1).toByte() }
    private fun service(store: IdentityStore, ed: Ed25519 = JdkEd25519()) = IdentityService(ed, store)

    @Test
    fun base32_matchesRfc4648Vectors() {
        assertEquals("", Base32.encode("".toByteArray()))
        assertEquals("MY", Base32.encode("f".toByteArray()))
        assertEquals("MZXQ", Base32.encode("fo".toByteArray()))
        assertEquals("MZXW6", Base32.encode("foo".toByteArray()))
        assertEquals("MZXW6YQ", Base32.encode("foob".toByteArray()))
        assertEquals("MZXW6YTB", Base32.encode("fooba".toByteArray()))
        assertEquals("MZXW6YTBOI", Base32.encode("foobar".toByteArray()))
    }

    @Test
    fun fingerprint_hasExpectedShapeAndIsStable() {
        val pub = ByteArray(32) { it.toByte() }
        val fp = Fingerprint.of(pub)
        assertTrue(Regex("^[A-Z2-7]{4}(-[A-Z2-7]{4}){3}$").matches(fp))
        assertEquals(fp, Fingerprint.of(pub.copyOf()))
        assertFalse(fp == Fingerprint.of(ByteArray(32) { 9 }))
    }

    @Test
    fun subKeys_areSeparatedByPurposeAndDeterministic() {
        val a = SubKeys.sqlcipherPassphrase(dataKey)
        assertArrayEquals(a, SubKeys.sqlcipherPassphrase(dataKey))
        assertTrue(String(a, Charsets.US_ASCII).matches(Regex("^x'[0-9a-f]{64}'$")))
        assertFalse(SubKeys.identityKey(dataKey).contentEquals(String(a).substring(2, 34).toByteArray()))
        assertFalse(a.contentEquals(SubKeys.sqlcipherPassphrase(ByteArray(32))))
    }

    @Test
    fun firstUseCreatesIdentityAndLaterUseReturnsTheSameOne() {
        val store = MemoryStore()
        val svc = service(store)
        val first = svc.ensure(dataKey)
        val second = svc.ensure(dataKey)
        assertArrayEquals(first.publicKey, second.publicKey)
        assertEquals(1, store.saves)
        assertEquals(first.fingerprint, second.fingerprint)
    }

    /** Wraps an Ed25519 and remembers the last generated seed, so a test can look for it on disk. */
    private class RecordingEd25519(private val inner: Ed25519) : Ed25519 by inner {
        var lastSeed: ByteArray? = null
        override fun generate(): Ed25519.KeyPair = inner.generate().also { lastSeed = it.seed.copyOf() }
    }

    private fun contains(haystack: ByteArray, needle: ByteArray): Boolean =
        (0..haystack.size - needle.size).any { i -> needle.indices.all { haystack[i + it] == needle[it] } }

    @Test
    fun theSeedIsNeverStoredInTheClear() {
        val store = MemoryStore()
        val ed = RecordingEd25519(JdkEd25519())
        service(store, ed).ensure(dataKey)
        val seed = ed.lastSeed!!
        val row = store.row!!
        assertEquals(32, seed.size)
        assertFalse(contains(row.sealedSeed, seed))
        assertFalse(contains(row.publicKey, seed))
    }

    @Test(expected = IdentityException::class)
    fun wrongDataKeyCannotOpenTheIdentity() {
        val store = MemoryStore()
        val svc = service(store)
        svc.ensure(dataKey)
        svc.ensure(ByteArray(32) { 7 })
    }

    @Test(expected = IdentityException::class)
    fun aSeedSwappedFromAnotherIdentityIsRejected() {
        val ed = JdkEd25519()
        val storeA = MemoryStore(); val storeB = MemoryStore()
        IdentityService(ed, storeA).ensure(dataKey)
        IdentityService(ed, storeB).ensure(dataKey)
        val a = storeA.row!!; val b = storeB.row!!
        storeA.row = StoredIdentity(a.publicKey, b.sealedSeed, a.createdAtMs)
        IdentityService(ed, storeA).ensure(dataKey)
    }

    @Test
    fun signaturesVerifyAndRejectTampering() {
        val ed = JdkEd25519()
        val store = MemoryStore()
        val svc = IdentityService(ed, store)
        val id = svc.ensure(dataKey)
        val msg = "meet at six".toByteArray()
        val sig = svc.sign(dataKey, msg)
        assertTrue(ed.verify(id.publicKey, msg, sig))
        assertFalse(ed.verify(id.publicKey, "meet at seven".toByteArray(), sig))
        assertFalse(ed.verify(id.publicKey, msg, sig.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }))
        assertNotNull(sig)
    }
}
