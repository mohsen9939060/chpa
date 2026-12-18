package org.pocketpad.app.chat

/** When to try again to deliver a message that could not be delivered (pure logic). */
object RetryPolicy {
    private const val SECOND = 1_000L
    private const val MINUTE = 60 * SECOND

    /** How long to give up on a message that was never delivered: 7 days. */
    const val GIVE_UP_AFTER_MS = 7 * 24 * 60 * MINUTE

    /** The wait before the next attempt, after [failedAttempts] failed attempts: 15 s, 30 s, 1, 2, 5 and then 10 minutes. */
    fun delayAfterMs(failedAttempts: Int): Long = when {
        failedAttempts <= 0 -> 0L
        failedAttempts == 1 -> 15 * SECOND
        failedAttempts == 2 -> 30 * SECOND
        failedAttempts == 3 -> MINUTE
        failedAttempts == 4 -> 2 * MINUTE
        failedAttempts == 5 -> 5 * MINUTE
        else -> 10 * MINUTE
    }

    fun nextAttemptAtMs(nowMs: Long, failedAttempts: Int): Long = nowMs + delayAfterMs(failedAttempts)

    fun shouldGiveUp(createdAtMs: Long, nowMs: Long): Boolean = nowMs - createdAtMs >= GIVE_UP_AFTER_MS
}
