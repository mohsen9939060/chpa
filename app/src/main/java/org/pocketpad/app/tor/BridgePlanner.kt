package org.pocketpad.app.tor

/** How the user wants to reach the Tor network. */
enum class BridgeMode { AUTO, DIRECT, SNOWFLAKE, OBFS4 }

/**
 * Where the user is. It only selects which built-in bridge list is used (country code of the list).
 * "ZZ" is the general list used when there is no list for a country.
 */
enum class BridgeRegion(val countryCode: String) { IRAN("IR"), OTHER("ZZ") }

/** The way Tor is trying to connect right now. */
enum class BridgeStage { DIRECT, SNOWFLAKE, OBFS4 }

/**
 * Decides which way to connect and when to give up on one way and try the next (pure logic).
 *
 * Automatic mode starts direct, then switches to Snowflake and finally to obfs4 when the connection
 * does not finish in time. The other modes never switch on their own.
 */
object BridgePlanner {
    /** Seconds to wait for a direct connection before trying Snowflake. */
    const val DIRECT_SECONDS = 45L

    /** Seconds to wait for Snowflake (it needs a little longer to set up) before trying obfs4. */
    const val SNOWFLAKE_SECONDS = 120L

    fun initialStage(mode: BridgeMode): BridgeStage = when (mode) {
        BridgeMode.AUTO, BridgeMode.DIRECT -> BridgeStage.DIRECT
        BridgeMode.SNOWFLAKE -> BridgeStage.SNOWFLAKE
        BridgeMode.OBFS4 -> BridgeStage.OBFS4
    }

    /**
     * The next stage to try after [secondsInStage] seconds without a connection, or null to keep waiting.
     */
    fun nextStage(mode: BridgeMode, current: BridgeStage, secondsInStage: Long): BridgeStage? {
        if (mode != BridgeMode.AUTO) return null
        return when (current) {
            BridgeStage.DIRECT -> if (secondsInStage >= DIRECT_SECONDS) BridgeStage.SNOWFLAKE else null
            BridgeStage.SNOWFLAKE -> if (secondsInStage >= SNOWFLAKE_SECONDS) BridgeStage.OBFS4 else null
            BridgeStage.OBFS4 -> null
        }
    }
}
