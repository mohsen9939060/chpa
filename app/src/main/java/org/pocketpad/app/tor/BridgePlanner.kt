package org.pocketpad.app.tor

/** How the user wants to reach the Tor network. */
enum class BridgeMode { AUTO, DIRECT, SNOWFLAKE, OBFS4, CUSTOM }

/**
 * Where the user is. It only selects which built-in bridge list is used (country code of the list).
 * "ZZ" is the general list used when there is no list for a country.
 */
enum class BridgeRegion(val countryCode: String) { IRAN("IR"), OTHER("ZZ") }

/** The way Tor is trying to connect right now. */
enum class BridgeStage { DIRECT, SNOWFLAKE, CUSTOM, OBFS4 }

/**
 * Decides which way to connect and when to give up on one way and try the next (pure logic).
 *
 * Automatic mode starts direct, then Snowflake, then the user's own bridges (only if there are any) and
 * finally the built-in obfs4 bridges (which are widely known and often blocked, so they come last).
 * The other modes never switch on their own.
 */
object BridgePlanner {
    /** Seconds to wait for a direct connection before trying Snowflake. */
    const val DIRECT_SECONDS = 45L

    /** Seconds to wait for Snowflake (it needs a little longer to set up) before the next way. */
    const val SNOWFLAKE_SECONDS = 120L

    /** Seconds to wait for the user's own bridges before trying the built-in obfs4 bridges. */
    const val CUSTOM_SECONDS = 90L

    fun initialStage(mode: BridgeMode): BridgeStage = when (mode) {
        BridgeMode.AUTO, BridgeMode.DIRECT -> BridgeStage.DIRECT
        BridgeMode.SNOWFLAKE -> BridgeStage.SNOWFLAKE
        BridgeMode.OBFS4 -> BridgeStage.OBFS4
        BridgeMode.CUSTOM -> BridgeStage.CUSTOM
    }

    /**
     * The next stage to try after [secondsInStage] seconds without a connection, or null to keep waiting.
     * [hasCustom] tells whether the user saved bridges of their own.
     */
    fun nextStage(
        mode: BridgeMode,
        current: BridgeStage,
        secondsInStage: Long,
        hasCustom: Boolean = false,
    ): BridgeStage? {
        if (mode != BridgeMode.AUTO) return null
        return when (current) {
            BridgeStage.DIRECT -> if (secondsInStage >= DIRECT_SECONDS) BridgeStage.SNOWFLAKE else null
            BridgeStage.SNOWFLAKE ->
                if (secondsInStage >= SNOWFLAKE_SECONDS) (if (hasCustom) BridgeStage.CUSTOM else BridgeStage.OBFS4) else null
            BridgeStage.CUSTOM -> if (secondsInStage >= CUSTOM_SECONDS) BridgeStage.OBFS4 else null
            BridgeStage.OBFS4 -> null
        }
    }
}
