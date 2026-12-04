package org.pocketpad.app.onion

enum class OnionPhase { OFF, PUBLISHING, PUBLISHED, ERROR }

enum class SelfTestState { IDLE, RUNNING, OK, FAILED }

/**
 * What the interface shows about the phone's onion address.
 * [address] includes ".onion" and is only set while the service is published.
 * [uploaded] becomes true when Tor reports that the address was published to the network.
 */
data class OnionUi(
    val phase: OnionPhase = OnionPhase.OFF,
    val address: String? = null,
    val uploaded: Boolean = false,
    val selfTest: SelfTestState = SelfTestState.IDLE,
)
