package org.pocketpad.app.noise

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Puts Noise messages on a stream: a 2-byte big-endian length, then the message. */
object NoiseFraming {

    @Throws(IOException::class)
    fun write(out: OutputStream, message: ByteArray) {
        if (message.size > NOISE_MAX_MESSAGE) throw IOException("Message too long")
        out.write(message.size ushr 8)
        out.write(message.size and 0xFF)
        out.write(message)
        out.flush()
    }

    /** Reads one message. Returns null at a clean end of the stream; throws if the stream stops in the middle. */
    @Throws(IOException::class)
    fun read(input: InputStream, maxLength: Int = NOISE_MAX_MESSAGE): ByteArray? {
        val first = input.read()
        if (first < 0) return null
        val second = input.read()
        if (second < 0) throw EOFException("Stream ended inside a length prefix")
        val length = (first shl 8) or second
        if (length > maxLength) throw IOException("Message too long")
        val data = ByteArray(length)
        var done = 0
        while (done < length) {
            val n = input.read(data, done, length - done)
            if (n < 0) throw EOFException("Stream ended inside a message")
            done += n
        }
        return data
    }
}
