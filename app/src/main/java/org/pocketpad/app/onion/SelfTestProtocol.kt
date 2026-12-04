package org.pocketpad.app.onion

import java.io.IOException
import java.io.InputStream
import java.security.SecureRandom

/**
 * The tiny test protocol of step 3b: the client sends "PING <nonce>" and the listener answers
 * "PONG <nonce>". It carries no data and is replaced by the real, authenticated protocol later.
 */
object SelfTestProtocol {
    const val MAX_LINE = 64
    private val NONCE_REGEX = Regex("^[0-9a-f]{16}$")

    fun newNonce(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(8).also { random.nextBytes(it) }
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun pingLine(nonce: String): String = "PING $nonce\n"

    /** The reply for a received line, or null when the line is not a valid ping. */
    fun replyFor(line: String): String? {
        if (!line.startsWith("PING ")) return null
        val nonce = line.removePrefix("PING ").trim()
        return if (NONCE_REGEX.matches(nonce)) "PONG $nonce\n" else null
    }

    fun isValidPong(nonce: String, line: String): Boolean = line.trim() == "PONG $nonce"
}

/** Reads one line from a stream without ever buffering more than a fixed number of bytes. */
object BoundedLineReader {
    /** Returns the line without its newline, or null when the stream ends early or the line is too long. */
    @Throws(IOException::class)
    fun readLine(input: InputStream, maxLength: Int): String? {
        val bytes = ByteArray(maxLength)
        var length = 0
        while (true) {
            val b = input.read()
            if (b < 0) return null
            if (b == '\n'.code) return String(bytes, 0, length, Charsets.UTF_8)
            if (length >= maxLength) return null
            bytes[length++] = b.toByte()
        }
    }
}
