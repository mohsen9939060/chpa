package org.pocketpad.app.qr

import java.util.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.pocketpad.app.session.Invite
import org.pocketpad.app.session.InviteCodec

class QrCodeTest {

    private val onion = "a".repeat(52) + "2345"

    private fun invite(): Invite {
        val r = Random(7)
        fun bytes(n: Int) = ByteArray(n).also { r.nextBytes(it) }
        return Invite(bytes(32), bytes(32), onion, bytes(16))
    }

    private class Frame(val luma: ByteArray, val stride: Int, val width: Int, val height: Int)

    /** Draws the matrix as a grey image: [scale] pixels per module, a white border and extra bytes at the end of each row. */
    private fun render(m: QrMatrix, scale: Int, border: Int = 20, extraStride: Int = 7): Frame {
        val width = m.size * scale + 2 * border
        val height = width
        val stride = width + extraStride
        val luma = ByteArray(stride * height) { 0xFF.toByte() }
        for (y in 0 until m.size) for (x in 0 until m.size) {
            if (!m.isDark(x, y)) continue
            for (dy in 0 until scale) for (dx in 0 until scale) {
                luma[(border + y * scale + dy) * stride + border + x * scale + dx] = 0
            }
        }
        return Frame(luma, stride, width, height)
    }

    private fun rotate90(f: Frame): Frame {
        val out = ByteArray(f.height * f.width) { 0xFF.toByte() }
        for (y in 0 until f.height) for (x in 0 until f.width) out[x * f.height + (f.height - 1 - y)] = f.luma[y * f.stride + x]
        return Frame(out, f.height, f.height, f.width)
    }

    private fun read(f: Frame) = QrFrameDecoder.decode(f.luma, f.stride, f.width, f.height)

    @Test
    fun anInvitationSurvivesTheRoundTripThroughAQrCode() {
        val text = InviteCodec.encode(invite())
        val matrix = QrEncoder.encode(InviteCodec.toQrText(text))
        val result = read(render(matrix, scale = 6))
        assertEquals(InviteCodec.toQrText(text), result)
        val decoded = InviteCodec.decode(result!!)
        assertNotNull(decoded)
        assertArrayEquals(invite().identityKey, decoded!!.identityKey)
        assertArrayEquals(invite().noiseStatic, decoded.noiseStatic)
        assertEquals(onion, decoded.onion)
        assertArrayEquals(invite().secret, decoded.secret)
    }

    @Test
    fun capitalLettersMakeAMuchSmallerCode() {
        val text = InviteCodec.encode(invite())
        val small = QrEncoder.encode(InviteCodec.toQrText(text))
        val big = QrEncoder.encode(text)
        assertTrue("capitals ${small.size} vs mixed ${big.size}", small.size < big.size)
        assertTrue("an invitation QR code should stay below 80 modules, was ${small.size}", small.size < 80)
    }

    @Test
    fun theCodeIsReadWhenTheCameraIsTurned() {
        val expected = InviteCodec.toQrText(InviteCodec.encode(invite()))
        val f0 = render(QrEncoder.encode(expected), 6)
        val f90 = rotate90(f0)
        val f180 = rotate90(f90)
        assertEquals(expected, read(f90))
        assertEquals(expected, read(f180))
    }

    @Test
    fun aSmallPictureOfTheCodeIsStillReadable() {
        val expected = InviteCodec.toQrText(InviteCodec.encode(invite()))
        assertEquals(expected, read(render(QrEncoder.encode(expected), scale = 3, border = 12)))
    }

    @Test
    fun noiseAndEmptyFramesGiveNothing() {
        val r = Random(3)
        val noise = ByteArray(300 * 300).also { r.nextBytes(it) }
        assertNull(QrFrameDecoder.decode(noise, 300, 300, 300))
        assertNull(QrFrameDecoder.decode(ByteArray(100 * 100) { 0x80.toByte() }, 100, 100, 100))
        assertNull(QrFrameDecoder.decode(ByteArray(10), 100, 100, 100))
        assertNull(QrFrameDecoder.decode(ByteArray(10), 0, 0, 0))
    }

    @Test
    fun someoneElsesQrCodeIsNotAnInvitation() {
        val result = read(render(QrEncoder.encode("HTTPS://EXAMPLE.ORG/"), 6))
        assertEquals("HTTPS://EXAMPLE.ORG/", result)
        assertNull(InviteCodec.decode(result!!))
    }
}
