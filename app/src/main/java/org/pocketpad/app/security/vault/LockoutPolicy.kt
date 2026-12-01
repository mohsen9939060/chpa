package org.pocketpad.app.security.vault

/**
 * Delay before the next PIN attempt is allowed.
 * This is enforced in software, so a person with root access could bypass it; it still stops
 * casual guessing on an unlocked-for-a-moment phone.
 */
object LockoutPolicy {
    fun delayMsAfterFailures(failures: Int): Long = when {
        failures < 5 -> 0L
        failures == 5 -> 30_000L
        failures == 6 -> 60_000L
        failures == 7 -> 300_000L
        failures == 8 -> 900_000L
        else -> 3_600_000L
    }
}
