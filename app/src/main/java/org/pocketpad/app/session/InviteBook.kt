package org.pocketpad.app.session

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * The invitations that are open right now (kept in memory only). Each one works once, expires after
 * [TTL_MS] and at most [MAX_ACTIVE] can be open at the same time.
 */
class InviteBook(private val random: SecureRandom = SecureRandom()) : InviteChecker {

    private class Entry(val secret: ByteArray, val name: String, val expiresAtMs: Long)

    private val entries = ArrayList<Entry>()

    /** Creates an invitation for [name] and returns its secret, or null when too many are open. */
    @Synchronized
    fun create(name: String, nowMs: Long): ByteArray? {
        purge(nowMs)
        if (entries.size >= MAX_ACTIVE) return null
        val secret = ByteArray(InviteCodec.SECRET_SIZE).also { random.nextBytes(it) }
        entries.add(Entry(secret, name, nowMs + TTL_MS))
        return secret.copyOf()
    }

    /** Uses the invitation up and returns the name chosen for it, or null if it is unknown, used or expired. */
    @Synchronized
    override fun consume(secret: ByteArray, nowMs: Long): String? {
        purge(nowMs)
        // Compare against every entry without stopping early, so timing does not show which one matched.
        var match: Entry? = null
        for (entry in entries) {
            if (MessageDigest.isEqual(entry.secret, secret)) match = entry
        }
        return match?.let {
            entries.remove(it)
            it.secret.fill(0)
            it.name
        }
    }

    @Synchronized
    fun activeCount(nowMs: Long): Int {
        purge(nowMs)
        return entries.size
    }

    @Synchronized
    fun clear() {
        entries.forEach { it.secret.fill(0) }
        entries.clear()
    }

    private fun purge(nowMs: Long) {
        entries.removeAll { it.expiresAtMs < nowMs }
    }

    companion object {
        const val TTL_MS = 15 * 60 * 1000L
        const val MAX_ACTIVE = 3
    }
}

/** The one invitation book of the app (memory only; emptied when the app locks or everything is erased). */
object SessionState {
    val invites = InviteBook()
}
