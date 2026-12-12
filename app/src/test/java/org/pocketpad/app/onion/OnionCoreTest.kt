package org.pocketpad.app.onion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.pocketpad.app.security.crypto.SubKeys

class OnionCoreTest {

    private val dataKey = ByteArray(32) { (it * 3 + 1).toByte() }
    private val record = OnionRecord(
        onion = "a".repeat(52) + "2345",
        privateKey = "ED25519-V3:" + "QUJD".repeat(21) + "QQ==",
    )

    @Test
    fun sealedRecordOpensWithTheSameKey() {
        val opened = OnionStoreFormat.open(OnionStoreFormat.seal(record, dataKey), dataKey)
        assertNotNull(opened)
        assertEquals(record.onion, opened!!.onion)
        assertEquals(record.privateKey, opened.privateKey)
    }

    @Test
    fun wrongKeyOrTamperedDataIsRejected() {
        val blob = OnionStoreFormat.seal(record, dataKey)
        assertNull(OnionStoreFormat.open(blob, ByteArray(32) { 9 }))
        val tampered = blob.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        assertNull(OnionStoreFormat.open(tampered, dataKey))
        assertNull(OnionStoreFormat.open(ByteArray(10), dataKey))
    }

    @Test
    fun theKeyIsNeverVisibleInTheSealedBytes() {
        val blob = OnionStoreFormat.seal(record, dataKey)
        val text = String(blob, Charsets.ISO_8859_1)
        assertFalse(text.contains("ED25519-V3"))
        assertFalse(text.contains(record.onion))
    }

    @Test
    fun invalidRecordsAreRefused() {
        assertFalse(OnionStoreFormat.isValid(OnionRecord("short", record.privateKey)))
        assertFalse(OnionStoreFormat.isValid(OnionRecord("A".repeat(56), record.privateKey)))
        assertFalse(OnionStoreFormat.isValid(OnionRecord(record.onion, "RSA1024:abcdefghijklmnopqrstuvwxyz")))
        assertTrue(OnionStoreFormat.isValid(record))
    }

    @Test(expected = IllegalArgumentException::class)
    fun sealingAnInvalidRecordFails() {
        OnionStoreFormat.seal(OnionRecord("bad", "bad"), dataKey)
    }

    @Test
    fun onionKeyIsSeparateFromTheOtherSubKeys() {
        assertFalse(SubKeys.onionKey(dataKey).contentEquals(SubKeys.identityKey(dataKey)))
        assertFalse(SubKeys.onionKey(dataKey).contentEquals(SubKeys.flagsKey(dataKey)))
        assertEquals(32, SubKeys.onionKey(dataKey).size)
    }

}
