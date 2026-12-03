package org.pocketpad.app.tor

/** What the user sees about the Tor connection. */
enum class TorPhase { OFF, STARTING, CONNECTING, CONNECTED, STOPPING, ERROR }

/**
 * State of the Tor connection for the interface.
 * [percent] is the bootstrap progress (0 to 100); [clockSkewSeconds] is not zero when Tor reports
 * that the phone clock is wrong, which stops Tor from connecting.
 */
data class TorUi(
    val phase: TorPhase = TorPhase.OFF,
    val percent: Int = 0,
    val clockSkewSeconds: Long = 0L,
)
