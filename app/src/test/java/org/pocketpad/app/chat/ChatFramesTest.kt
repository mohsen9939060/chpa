package org.pocketpad.app.chat

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatFramesTest {

    private val id = ByteArray(16) { (it + 1).toByte() }

    private fun message(body: String, ttl: Int = 0) = ChatFrame.Message(id, 1_700_000_000_000L, ttl, body)

    @Test
    fun aMessageRoundTripsWithItsTextAndOptions() {
        val bodies = listOf("hello", "سلام، چطوری؟", "سڵاو، باشی؟", "line one\nline two\ttabbed", "emoji \uD83D\uDE00 ok")
        for (b in bodies) {
            val decoded = ChatFrames.decode(ChatFrames.encode(message(b, ttl = 3600))) as ChatFrame.Message
            assertEquals(b, decoded.body)
            assertArrayEquals(id, decoded.msgId)
            assertEquals(1_700_000_000_000L, decoded.sentAtMs)
            assertEquals(3600, decoded.ttlSeconds)
        }
    }

    @Test
    fun ackAndEndRoundTrip() {
        val ack = ChatFrames.decode(ChatFrames.encode(ChatFrame.Ack(id))) as ChatFrame.Ack
        assertArrayEquals(id, ack.msgId)
        assertEquals(ChatFrame.End, ChatFrames.decode(ChatFrames.encode(ChatFrame.End)))
    }

    @Test
    fun everyFrameIsPaddedToAMultipleOfTheBlockSoShortAndLongLookAlike() {
        val short = ChatFrames.encode(message("hi"))
        val medium = ChatFrames.encode(message("x".repeat(150)))
        val long = ChatFrames.encode(message("x".repeat(400)))
        assertEquals(256, short.size)
        assertEquals(short.size, medium.size)
        assertEquals(512, long.size)
        assertEquals(256, ChatFrames.encode(ChatFrame.Ack(id)).size)
        assertEquals(256, ChatFrames.encode(ChatFrame.End).size)
    }

    @Test
    fun theBiggestAllowedMessageFitsAndAnythingBiggerIsRefused() {
        val biggest = message("x".repeat(ChatFrames.MAX_BODY_BYTES))
        val encoded = ChatFrames.encode(biggest)
        assertTrue(encoded.size <= ChatFrames.MAX_FRAME)
        assertEquals(ChatFrames.MAX_BODY_BYTES, (ChatFrames.decode(encoded) as ChatFrame.Message).body.length)
        try { ChatFrames.encode(message("x".repeat(ChatFrames.MAX_BODY_BYTES + 1))); throw AssertionError("too long accepted") } catch (e: IllegalArgumentException) { /* expected */ }
    }

    @Test
    fun emptyMessagesAndControlCharactersAreRefused() {
        for (bad in listOf("", "bad\u0000text", "bell\u0007", "esc\u001B[0m")) {
            try { ChatFrames.encode(message(bad)); throw AssertionError("accepted: $bad") } catch (e: IllegalArgumentException) { /* expected */ }
        }
        assertTrue(ChatFrames.isAllowedText("ok\nfine\ttoo"))
        assertFalse(ChatFrames.isAllowedText(""))
    }

    @Test
    fun malformedFramesAreRefused() {
        val good = ChatFrames.encode(message("hello"))
        assertNull(ChatFrames.decode(ByteArray(0)))
        assertNull(ChatFrames.decode(good.copyOf(good.size - 1)))
        assertNull(ChatFrames.decode(good + ByteArray(256)))
        assertNull(ChatFrames.decode(ByteArray(256)))
        assertNull(ChatFrames.decode(byteArrayOf(9) + ByteArray(255)))
        val dirtyPadding = good.copyOf().also { it[it.size - 1] = 1 }
        assertNull(ChatFrames.decode(dirtyPadding))
        assertNotNull(ChatFrames.decode(good))
    }

    @Test
    fun invalidUtf8AndLyingLengthsAreRefused() {
        val good = ChatFrames.encode(message("hello")).copyOf()
        val bodyStart = 1 + 16 + 8 + 4 + 2
        good[bodyStart] = 0xFF.toByte()
        assertNull(ChatFrames.decode(good))
        val lying = ChatFrames.encode(message("hello")).copyOf()
        lying[1 + 16 + 8 + 4 + 1] = 100
        assertNull(ChatFrames.decode(lying))
        val negativeTtl = ChatFrames.encode(message("hello")).copyOf()
        negativeTtl[1 + 16 + 8] = 0x80.toByte()
        assertNull(ChatFrames.decode(negativeTtl))
    }

    @Test
    fun retryDelaysGrowAndEndAtTenMinutes() {
        assertEquals(0L, RetryPolicy.delayAfterMs(0))
        assertEquals(15_000L, RetryPolicy.delayAfterMs(1))
        assertEquals(30_000L, RetryPolicy.delayAfterMs(2))
        assertEquals(60_000L, RetryPolicy.delayAfterMs(3))
        assertEquals(120_000L, RetryPolicy.delayAfterMs(4))
        assertEquals(300_000L, RetryPolicy.delayAfterMs(5))
        assertEquals(600_000L, RetryPolicy.delayAfterMs(6))
        assertEquals(600_000L, RetryPolicy.delayAfterMs(500))
        for (n in 1..8) assertTrue(RetryPolicy.delayAfterMs(n + 1) >= RetryPolicy.delayAfterMs(n))
        assertEquals(1_000L + 15_000L, RetryPolicy.nextAttemptAtMs(1_000L, 1))
    }

    @Test
    fun aMessageIsGivenUpAfterSevenDays() {
        val day = 24 * 60 * 60 * 1000L
        assertFalse(RetryPolicy.shouldGiveUp(0L, 6 * day))
        assertTrue(RetryPolicy.shouldGiveUp(0L, 7 * day))
    }
}
