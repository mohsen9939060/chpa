package org.pocketpad.app.chat

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** What is sent inside an encrypted chat session. */
sealed interface ChatFrame {
    /** One chat message. [ttlSeconds] is the sender's wish for how long it may be kept (0 = no limit). */
    class Message(val msgId: ByteArray, val sentAtMs: Long, val ttlSeconds: Int, val body: String) : ChatFrame

    /** "I have stored the message with this id." The sender may stop retrying it. */
    class Ack(val msgId: ByteArray) : ChatFrame

    /** "No more messages in this session." */
    data object End : ChatFrame
}

/**
 * The exact bytes of a chat frame. Every frame is padded with zeros to a multiple of [PAD_BLOCK] bytes, so an
 * observer of the encrypted traffic cannot tell a short message from a longer one (only the size class shows).
 *
 * Layout: type(1) then, for a message: id(16) | sent time(8) | ttl seconds(4) | body length(2) | body (UTF-8).
 */
object ChatFrames {
    const val MSG_ID_SIZE = 16
    const val MAX_BODY_BYTES = 4096
    const val PAD_BLOCK = 256
    /** The largest padded frame: a message with the biggest body. */
    const val MAX_FRAME = 1 + MSG_ID_SIZE + 8 + 4 + 2 + MAX_BODY_BYTES + PAD_BLOCK

    private const val TYPE_MESSAGE = 1
    private const val TYPE_ACK = 2
    private const val TYPE_END = 3

    fun encode(frame: ChatFrame): ByteArray {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        when (frame) {
            is ChatFrame.Message -> {
                val body = frame.body.toByteArray(Charsets.UTF_8)
                require(frame.msgId.size == MSG_ID_SIZE && body.isNotEmpty() && body.size <= MAX_BODY_BYTES && frame.ttlSeconds >= 0)
                require(isAllowedText(frame.body)) { "The text has characters that are not allowed" }
                out.writeByte(TYPE_MESSAGE)
                out.write(frame.msgId)
                out.writeLong(frame.sentAtMs)
                out.writeInt(frame.ttlSeconds)
                out.writeShort(body.size)
                out.write(body)
            }
            is ChatFrame.Ack -> {
                require(frame.msgId.size == MSG_ID_SIZE)
                out.writeByte(TYPE_ACK)
                out.write(frame.msgId)
            }
            ChatFrame.End -> out.writeByte(TYPE_END)
        }
        val raw = bytes.toByteArray()
        return raw.copyOf(paddedSize(raw.size))
    }

    /** Reads a frame; returns null for anything that is not exactly a well-formed, canonically padded frame. */
    fun decode(bytes: ByteArray): ChatFrame? {
        if (bytes.isEmpty() || bytes.size % PAD_BLOCK != 0 || bytes.size > MAX_FRAME) return null
        val source = ByteArrayInputStream(bytes)
        val input = DataInputStream(source)
        try {
            val frame: ChatFrame = when (input.readUnsignedByte()) {
                TYPE_MESSAGE -> {
                    val id = ByteArray(MSG_ID_SIZE).also { input.readFully(it) }
                    val sentAt = input.readLong()
                    val ttl = input.readInt()
                    val length = input.readUnsignedShort()
                    if (ttl < 0 || length == 0 || length > MAX_BODY_BYTES) return null
                    val body = ByteArray(length).also { input.readFully(it) }
                    val text = decodeStrict(body) ?: return null
                    if (!isAllowedText(text)) return null
                    ChatFrame.Message(id, sentAt, ttl, text)
                }
                TYPE_ACK -> ChatFrame.Ack(ByteArray(MSG_ID_SIZE).also { input.readFully(it) })
                TYPE_END -> ChatFrame.End
                else -> return null
            }
            val used = bytes.size - source.available()
            // The rest must be exactly the zero padding of the canonical size.
            if (paddedSize(used) != bytes.size) return null
            for (i in used until bytes.size) if (bytes[i] != 0.toByte()) return null
            return frame
        } catch (e: IOException) {
            return null
        }
    }

    private fun paddedSize(size: Int): Int = ((size + PAD_BLOCK - 1) / PAD_BLOCK) * PAD_BLOCK

    private fun decodeStrict(bytes: ByteArray): String? = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (e: CharacterCodingException) {
        null
    }

    /** Messages are plain text: line breaks and tabs are fine, other control characters are not. */
    fun isAllowedText(text: String): Boolean =
        text.isNotEmpty() && text.none { it.isISOControl() && it != '\n' && it != '\t' }
}
