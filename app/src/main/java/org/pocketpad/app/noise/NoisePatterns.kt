package org.pocketpad.app.noise

/**
 * A Noise handshake pattern (section 7 of the Noise specification).
 *
 * [initiatorPre] and [responderPre] list static keys both sides already know before the handshake;
 * [messages] are the tokens of each handshake message, the first written by the initiator.
 */
class NoisePattern(
    val name: String,
    val initiatorPre: List<String>,
    val responderPre: List<String>,
    val messages: List<List<String>>,
) {
    /** The protocol name used to start the hash: the pattern with the fixed cipher suite. */
    val protocolName: String get() = "Noise_${name}_25519_AESGCM_SHA256"

    /** One-way patterns (N, K, X): only the initiator sends, even after the handshake. */
    val isOneWay: Boolean get() = name == "N" || name == "K" || name == "X"

    companion object {
        private fun p(
            name: String,
            ipre: List<String>,
            rpre: List<String>,
            vararg msgs: List<String>,
        ) = NoisePattern(name, ipre, rpre, msgs.toList())

        /** The patterns without PSK, deferred keys or fallback. The app uses [XX]. */
        val ALL: Map<String, NoisePattern> = listOf(
            p("N", emptyList(), listOf("s"), listOf("e", "es")),
            p("K", listOf("s"), listOf("s"), listOf("e", "es", "ss")),
            p("X", emptyList(), listOf("s"), listOf("e", "es", "s", "ss")),
            p("NN", emptyList(), emptyList(), listOf("e"), listOf("e", "ee")),
            p("KN", listOf("s"), emptyList(), listOf("e"), listOf("e", "ee", "se")),
            p("NK", emptyList(), listOf("s"), listOf("e", "es"), listOf("e", "ee")),
            p("KK", listOf("s"), listOf("s"), listOf("e", "es", "ss"), listOf("e", "ee", "se")),
            p("NX", emptyList(), emptyList(), listOf("e"), listOf("e", "ee", "s", "es")),
            p("KX", listOf("s"), emptyList(), listOf("e"), listOf("e", "ee", "se", "s", "es")),
            p("XN", emptyList(), emptyList(), listOf("e"), listOf("e", "ee"), listOf("s", "se")),
            p("IN", emptyList(), emptyList(), listOf("e", "s"), listOf("e", "ee", "se")),
            p("XK", emptyList(), listOf("s"), listOf("e", "es"), listOf("e", "ee"), listOf("s", "se")),
            p("IK", emptyList(), listOf("s"), listOf("e", "es", "s", "ss"), listOf("e", "ee", "se")),
            p("XX", emptyList(), emptyList(), listOf("e"), listOf("e", "ee", "s", "es"), listOf("s", "se")),
            p("IX", emptyList(), emptyList(), listOf("e", "s"), listOf("e", "ee", "se", "s", "es")),
        ).associateBy { it.name }

        /** The pattern of the app: both sides send their static key, encrypted, and prove who they are. */
        val XX: NoisePattern get() = ALL.getValue("XX")
    }
}
