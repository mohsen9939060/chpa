package org.pocketpad.app.session

/** Why the initiator connects: to use an invitation, or to talk to a contact it already has. */
enum class HelloKind(val code: Byte) {
    INVITE(1),
    HELLO(2),
    ;

    companion object {
        fun fromCode(code: Byte): HelloKind? = entries.firstOrNull { it.code == code }
    }
}

/** First message of the initiator (sent encrypted inside the first Noise message). */
class Hello(val kind: HelloKind, val block: AuthBlock, val inviteSecret: ByteArray?) {

    fun encode(): ByteArray = byteArrayOf(kind.code) + block.encode() + (inviteSecret ?: ByteArray(0))

    companion object {
        fun decode(bytes: ByteArray): Hello? {
            if (bytes.isEmpty()) return null
            val kind = HelloKind.fromCode(bytes[0]) ?: return null
            val expected = 1 + AuthBlock.SIZE + if (kind == HelloKind.INVITE) InviteCodec.SECRET_SIZE else 0
            if (bytes.size != expected) return null
            val block = AuthBlock.decode(bytes, 1) ?: return null
            val secret = if (kind == HelloKind.INVITE) bytes.copyOfRange(1 + AuthBlock.SIZE, expected) else null
            return Hello(kind, block, secret)
        }
    }
}

/** The answer of the responder: only sent when it accepts. A refusal is silence. */
class Reply(val block: AuthBlock) {

    fun encode(): ByteArray = byteArrayOf(ACCEPTED) + block.encode()

    companion object {
        private const val ACCEPTED: Byte = 1

        fun decode(bytes: ByteArray): Reply? {
            if (bytes.size != 1 + AuthBlock.SIZE || bytes[0] != ACCEPTED) return null
            val block = AuthBlock.decode(bytes, 1) ?: return null
            return Reply(block)
        }
    }
}
