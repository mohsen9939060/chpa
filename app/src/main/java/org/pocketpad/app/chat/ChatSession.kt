package org.pocketpad.app.chat

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import org.pocketpad.app.noise.NoiseException
import org.pocketpad.app.noise.NoiseFraming
import org.pocketpad.app.noise.NoiseTransport

/** Reads and writes encrypted chat frames on an open connection. */
internal object ChatWire {
    @Throws(IOException::class, NoiseException::class)
    fun write(output: OutputStream, transport: NoiseTransport, frame: ChatFrame) {
        NoiseFraming.write(output, transport.encrypt(ChatFrames.encode(frame)))
    }

    /** The next frame, or null at the end of the stream or for anything that is not authentic and well formed. */
    @Throws(IOException::class)
    fun read(input: InputStream, transport: NoiseTransport): ChatFrame? {
        val encrypted = NoiseFraming.read(input, ChatFrames.MAX_FRAME + 64) ?: return null
        val plain = transport.decrypt(encrypted) ?: return null
        return ChatFrames.decode(plain)
    }
}

/** The side that sends queued messages (the one that opened the connection). */
object ChatSender {
    /**
     * Sends [messages] one at a time and waits for each acknowledgement before sending the next.
     * Returns the ids that were acknowledged, in order. It stops at the first problem, so the caller keeps
     * everything that was not acknowledged and tries again later.
     */
    fun sendAll(
        input: InputStream,
        output: OutputStream,
        transport: NoiseTransport,
        messages: List<ChatFrame.Message>,
    ): List<ByteArray> {
        val delivered = ArrayList<ByteArray>()
        try {
            for (message in messages) {
                ChatWire.write(output, transport, message)
                val reply = ChatWire.read(input, transport) as? ChatFrame.Ack ?: return delivered
                if (!reply.msgId.contentEquals(message.msgId)) return delivered
                delivered.add(message.msgId)
            }
            ChatWire.write(output, transport, ChatFrame.End)
        } catch (e: IOException) {
            // The connection broke: what was acknowledged so far counts.
        } catch (e: NoiseException) {
            // Same.
        }
        return delivered
    }
}

/** Where received messages are stored. */
fun interface MessageSink {
    /**
     * Stores [message] and returns true, or returns true when it was stored before (a repeat after a lost
     * acknowledgement). Returns false if it could not be stored: then nothing is acknowledged.
     */
    fun accept(message: ChatFrame.Message): Boolean
}

/** The side that receives messages (the one that answered the connection). */
object ChatReceiver {
    /** The most messages accepted in one session; the sender simply continues in the next one. */
    const val MAX_PER_SESSION = 256

    /** Reads messages until the sender says it is done or something goes wrong. Returns how many were acknowledged. */
    fun receiveAll(
        input: InputStream,
        output: OutputStream,
        transport: NoiseTransport,
        sink: MessageSink,
    ): Int {
        var count = 0
        try {
            while (count < MAX_PER_SESSION) {
                val frame = ChatWire.read(input, transport)
                if (frame !is ChatFrame.Message) return count
                if (!sink.accept(frame)) return count
                ChatWire.write(output, transport, ChatFrame.Ack(frame.msgId))
                count++
            }
        } catch (e: IOException) {
            // The connection broke.
        } catch (e: NoiseException) {
            // A frame could not be encrypted or decrypted: end the session.
        }
        return count
    }
}
