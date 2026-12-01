package org.pocketpad.app.identity

import java.security.MessageDigest

/**
 * Short, human-comparable form of a public key: the first 10 bytes of its SHA-256 hash
 * written in Base32 as four groups of four characters (for example ABCD-EFGH-IJKL-MNOP).
 * Two people compare it in person to be sure they hold the same identity.
 */
object Fingerprint {
    fun of(publicKey: ByteArray): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(publicKey)
        return Base32.encode(hash.copyOf(10)).chunked(4).joinToString("-")
    }
}
