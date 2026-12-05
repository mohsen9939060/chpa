package org.pocketpad.app.tor

import org.pocketpad.app.security.crypto.Aead
import org.pocketpad.app.security.crypto.SubKeys

enum class BridgeError {
    EMPTY,
    TOO_MANY,
    TOO_LONG,
    UNSUPPORTED_TRANSPORT,
    INVALID_ADDRESS,
    INVALID_FINGERPRINT,
    MISSING_CERT,
    INVALID_PARAMETER,
}

sealed interface ParseResult {
    /** All lines are valid; [lines] are normalized ("Bridge ..." form) and without duplicates. */
    data class Ok(val lines: List<String>) : ParseResult

    /** [line] is the 1-based number of the bad line, or 0 when the problem is not tied to one line. */
    data class Error(val error: BridgeError, val line: Int) : ParseResult
}

/**
 * Checks bridge lines pasted by the user (for example from Tor's Telegram bot or website).
 *
 * The lines are later sent to the Tor control port, so only a strict, known shape is accepted:
 * `[Bridge] [obfs4] IP:PORT [FINGERPRINT] [cert=... iat-mode=...]`. Anything else (other transports,
 * unknown parameters, control characters, non-ASCII text) is refused.
 */
object BridgeLineParser {
    const val MAX_LINES = 20
    const val MAX_LINE_LENGTH = 400

    private val IPV4 = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3}):(\\d{1,5})$")
    private val IPV6 = Regex("^\\[([0-9a-fA-F:]{2,39})\\]:(\\d{1,5})$")
    private val FINGERPRINT = Regex("^[0-9a-fA-F]{40}$")
    private val TRANSPORT = Regex("^[a-z0-9_]{1,20}$")
    private val CERT = Regex("^[A-Za-z0-9+/]{20,200}$")
    private val IAT_MODE = Regex("^[0-2]$")

    fun parse(text: String): ParseResult {
        val lines = LinkedHashSet<String>()
        var number = 0
        for (raw in text.split("\n")) {
            number++
            var line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            if (line.length > MAX_LINE_LENGTH || line.any { it.code < 0x20 || it.code > 0x7E }) {
                return ParseResult.Error(BridgeError.TOO_LONG, number)
            }
            if (line.startsWith("Bridge ", ignoreCase = true)) line = line.substring(7).trim()
            when (val result = normalize(line, number)) {
                is ParseResult.Error -> return result
                is ParseResult.Ok -> lines.add(result.lines.first())
            }
            if (lines.size > MAX_LINES) return ParseResult.Error(BridgeError.TOO_MANY, 0)
        }
        return if (lines.isEmpty()) ParseResult.Error(BridgeError.EMPTY, 0) else ParseResult.Ok(lines.toList())
    }

    private fun normalize(line: String, number: Int): ParseResult {
        val tokens = line.split(Regex(" +"))
        var index = 0
        var transport: String? = null
        if (!tokens[0].contains(':')) {
            val name = tokens[0]
            if (!TRANSPORT.matches(name) || name != "obfs4") {
                return ParseResult.Error(BridgeError.UNSUPPORTED_TRANSPORT, number)
            }
            transport = name
            index = 1
        }
        val address = tokens.getOrNull(index)
        if (address == null || !isValidAddress(address)) return ParseResult.Error(BridgeError.INVALID_ADDRESS, number)
        index++

        var fingerprint: String? = null
        val next = tokens.getOrNull(index)
        if (next != null && !next.contains('=')) {
            if (!FINGERPRINT.matches(next)) return ParseResult.Error(BridgeError.INVALID_FINGERPRINT, number)
            fingerprint = next.uppercase()
            index++
        }

        val params = LinkedHashMap<String, String>()
        for (token in tokens.drop(index)) {
            val eq = token.indexOf('=')
            if (eq <= 0) return ParseResult.Error(BridgeError.INVALID_PARAMETER, number)
            val key = token.substring(0, eq)
            val value = token.substring(eq + 1)
            val allowed = transport == "obfs4" &&
                ((key == "cert" && CERT.matches(value)) || (key == "iat-mode" && IAT_MODE.matches(value)))
            if (!allowed || params.containsKey(key)) return ParseResult.Error(BridgeError.INVALID_PARAMETER, number)
            params[key] = value
        }
        if (transport == "obfs4" && !params.containsKey("cert")) return ParseResult.Error(BridgeError.MISSING_CERT, number)

        val parts = ArrayList<String>()
        parts.add("Bridge")
        if (transport != null) parts.add(transport)
        parts.add(address)
        if (fingerprint != null) parts.add(fingerprint)
        params.forEach { (k, v) -> parts.add("$k=$v") }
        return ParseResult.Ok(listOf(parts.joinToString(" ")))
    }

    private fun isValidAddress(token: String): Boolean {
        IPV4.matchEntire(token)?.let { m ->
            val octets = m.groupValues.subList(1, 5).map { it.toInt() }
            return octets.all { it in 0..255 } && m.groupValues[5].toInt() in 1..65535
        }
        IPV6.matchEntire(token)?.let { m ->
            return m.groupValues[1].count { it == ':' } >= 2 && m.groupValues[2].toInt() in 1..65535
        }
        return false
    }
}

/** Seals and opens the saved bridge lines with a key derived from the vault data key. */
object BridgeStoreFormat {
    private val AAD = "chpa/bridges/v1".toByteArray()

    fun seal(lines: List<String>, dataKey: ByteArray): ByteArray {
        require(lines.isNotEmpty()) { "No bridges" }
        val key = SubKeys.bridgesKey(dataKey)
        try {
            return Aead.encrypt(key, lines.joinToString("\n").toByteArray(Charsets.UTF_8), AAD)
        } finally {
            key.fill(0)
        }
    }

    /** Returns the lines, or null when the key is wrong, the data was changed or the lines are invalid. */
    fun open(blob: ByteArray, dataKey: ByteArray): List<String>? {
        val key = SubKeys.bridgesKey(dataKey)
        val plain = try {
            Aead.decrypt(key, blob, AAD)
        } finally {
            key.fill(0)
        } ?: return null
        val text = String(plain, Charsets.UTF_8)
        plain.fill(0)
        return (BridgeLineParser.parse(text) as? ParseResult.Ok)?.lines
    }
}
