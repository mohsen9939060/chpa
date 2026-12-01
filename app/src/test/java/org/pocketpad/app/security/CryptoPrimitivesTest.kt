package org.pocketpad.app.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.pocketpad.app.security.crypto.Aead
import org.pocketpad.app.security.crypto.Hkdf
import org.pocketpad.app.security.crypto.PinKdf

class CryptoPrimitivesTest {

    private fun hex(s: String): ByteArray = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    @Test
    fun hkdf_matchesRfc5869TestCase1() {
        val ikm = ByteArray(22) { 0x0b }
        val salt = hex("000102030405060708090a0b0c")
        val info = hex("f0f1f2f3f4f5f6f7f8f9")
        val expected = hex("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865")
        assertArrayEquals(expected, Hkdf.derive(ikm, salt, info, 42))
    }

    @Test
    fun hkdf_matchesRfc5869TestCase3() {
        val ikm = ByteArray(22) { 0x0b }
        val expected = hex("8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8")
        assertArrayEquals(expected, Hkdf.derive(ikm, ByteArray(0), ByteArray(0), 42))
    }

    @Test
    fun pbkdf2_matchesRfc7914Vector() {
        val out = PinKdf.derive("passwd".toCharArray(), "salt".toByteArray(), 1)
        assertArrayEquals(hex("55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc"), out)
    }

    @Test
    fun aead_roundTrip() {
        val key = ByteArray(32) { it.toByte() }
        val blob = Aead.encrypt(key, "hello".toByteArray(), "ctx".toByteArray())
        assertArrayEquals("hello".toByteArray(), Aead.decrypt(key, blob, "ctx".toByteArray()))
    }

    @Test
    fun aead_rejectsWrongKeyAadAndTampering() {
        val key = ByteArray(32) { it.toByte() }
        val blob = Aead.encrypt(key, "hello".toByteArray(), "ctx".toByteArray())
        assertNull(Aead.decrypt(ByteArray(32) { 9 }, blob, "ctx".toByteArray()))
        assertNull(Aead.decrypt(key, blob, "other".toByteArray()))
        val tampered = blob.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        assertNull(Aead.decrypt(key, tampered, "ctx".toByteArray()))
        assertNull(Aead.decrypt(key, ByteArray(5), "ctx".toByteArray()))
    }

    @Test
    fun aead_usesFreshNonceEachTime() {
        val key = ByteArray(32)
        val a = Aead.encrypt(key, "x".toByteArray(), ByteArray(0))
        val b = Aead.encrypt(key, "x".toByteArray(), ByteArray(0))
        assertNotNull(a)
        assertFalse(a.contentEquals(b))
    }
}
