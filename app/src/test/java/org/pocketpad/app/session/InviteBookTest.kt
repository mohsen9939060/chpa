package org.pocketpad.app.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class InviteBookTest {

    @Test
    fun anInvitationWorksOnceAndReturnsTheChosenName() {
        val book = InviteBook()
        val secret = book.create("Sara", 1_000L)!!
        assertEquals("Sara", book.consume(secret, 2_000L))
        assertNull(book.consume(secret, 2_001L))
    }

    @Test
    fun anInvitationExpiresAfterFifteenMinutes() {
        val book = InviteBook()
        val secret = book.create("Sara", 0L)!!
        assertNull(book.consume(secret, InviteBook.TTL_MS + 1))
        val secret2 = book.create("Sara", 0L)!!
        assertEquals("Sara", book.consume(secret2, InviteBook.TTL_MS))
    }

    @Test
    fun atMostThreeAreOpenAndExpiredOnesFreeASlot() {
        val book = InviteBook()
        repeat(3) { assertNotNull(book.create("n$it", 0L)) }
        assertNull(book.create("fourth", 1L))
        assertEquals(3, book.activeCount(1L))
        assertNotNull(book.create("fifth", InviteBook.TTL_MS + 5))
        assertEquals(1, book.activeCount(InviteBook.TTL_MS + 5))
    }

    @Test
    fun aWrongSecretUsesNothingUp() {
        val book = InviteBook()
        val secret = book.create("Sara", 0L)!!
        assertNull(book.consume(ByteArray(InviteCodec.SECRET_SIZE) { 1 }, 1L))
        assertEquals(1, book.activeCount(1L))
        assertEquals("Sara", book.consume(secret, 2L))
    }

    @Test
    fun clearForgetsEverything() {
        val book = InviteBook()
        val secret = book.create("Sara", 0L)!!
        book.clear()
        assertNull(book.consume(secret, 1L))
        assertEquals(0, book.activeCount(1L))
    }

    @Test
    fun secretsAreRandom() {
        val book = InviteBook()
        val a = book.create("a", 0L)!!
        val b = book.create("b", 0L)!!
        assertEquals(false, a.contentEquals(b))
    }
}
