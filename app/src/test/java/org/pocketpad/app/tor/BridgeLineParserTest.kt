package org.pocketpad.app.tor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.pocketpad.app.security.crypto.SubKeys

class BridgeLineParserTest {

    private val cert = "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789AbCdEfGhIjKlMnOpQrStUvWxYz01"
    private val fp = "0123456789abcdef0123456789abcdef01234567"
    private val good = "obfs4 192.0.2.10:443 $fp cert=$cert iat-mode=0"

    private fun ok(text: String): List<String> {
        val r = BridgeLineParser.parse(text)
        assertTrue("expected Ok but was $r", r is ParseResult.Ok)
        return (r as ParseResult.Ok).lines
    }

    private fun error(text: String): ParseResult.Error {
        val r = BridgeLineParser.parse(text)
        assertTrue("expected Error but was $r", r is ParseResult.Error)
        return r as ParseResult.Error
    }

    @Test
    fun acceptsAnObfs4LineAndNormalizesIt() {
        val lines = ok(good)
        assertEquals("Bridge obfs4 192.0.2.10:443 ${fp.uppercase()} cert=$cert iat-mode=0", lines.single())
    }

    @Test
    fun acceptsTheBridgePrefixAndWindowsLineEndings() {
        val lines = ok("Bridge $good\r\nbridge $good\r\n")
        assertEquals(1, lines.size) // the second line is a duplicate
    }

    @Test
    fun acceptsIpv6AndMissingFingerprintAndPlainBridges() {
        assertEquals(1, ok("obfs4 [2001:db8::1]:8443 cert=$cert iat-mode=1").size)
        assertEquals(1, ok("obfs4 192.0.2.10:443 cert=$cert").size)
        assertEquals("Bridge 192.0.2.20:9001 ${fp.uppercase()}", ok("192.0.2.20:9001 $fp").single())
    }

    @Test
    fun skipsBlankLinesAndComments() {
        assertEquals(2, ok("# my bridges\n\n$good\n  \nobfs4 192.0.2.11:443 cert=$cert").size)
    }

    @Test
    fun webTunnelAndOtherTransportsAreReportedAsUnsupported() {
        val e = error("webtunnel [2001:db8:1::2]:443 $fp url=https://example.org/abc ver=0.0.3")
        assertEquals(BridgeError.UNSUPPORTED_TRANSPORT, e.error)
        assertEquals(1, e.line)
        assertEquals(BridgeError.UNSUPPORTED_TRANSPORT, error("snowflake 192.0.2.3:80 $fp").error)
    }

    @Test
    fun reportsTheNumberOfTheBadLine() {
        val e = error("$good\nobfs4 999.0.0.1:443 cert=$cert")
        assertEquals(BridgeError.INVALID_ADDRESS, e.error)
        assertEquals(2, e.line)
    }

    @Test
    fun rejectsBadAddressesAndPorts() {
        assertEquals(BridgeError.INVALID_ADDRESS, error("obfs4 192.0.2.10:0 cert=$cert").error)
        assertEquals(BridgeError.INVALID_ADDRESS, error("obfs4 192.0.2.10:70000 cert=$cert").error)
        assertEquals(BridgeError.INVALID_ADDRESS, error("obfs4 example.org:443 cert=$cert").error)
        assertEquals(BridgeError.INVALID_ADDRESS, error("obfs4 1.2.3:443 cert=$cert").error)
    }

    @Test
    fun rejectsABadFingerprintAndAMissingCert() {
        assertEquals(BridgeError.INVALID_FINGERPRINT, error("obfs4 192.0.2.10:443 ZZ cert=$cert").error)
        assertEquals(BridgeError.MISSING_CERT, error("obfs4 192.0.2.10:443 $fp iat-mode=0").error)
    }

    @Test
    fun rejectsUnknownOrRepeatedParametersAndInjectionAttempts() {
        assertEquals(BridgeError.INVALID_PARAMETER, error("obfs4 192.0.2.10:443 cert=$cert evil=1").error)
        assertEquals(BridgeError.INVALID_PARAMETER, error("obfs4 192.0.2.10:443 cert=$cert cert=$cert").error)
        assertEquals(BridgeError.INVALID_PARAMETER, error("obfs4 192.0.2.10:443 cert=$cert iat-mode=9").error)
        assertEquals(BridgeError.INVALID_PARAMETER, error("192.0.2.20:9001 $fp cert=$cert").error)
        assertEquals(BridgeError.INVALID_PARAMETER, error("obfs4 192.0.2.10:443 cert=$cert;SETCONF").error)
        assertEquals(BridgeError.TOO_LONG, error("obfs4 192.0.2.10:443 cert=$cert\u0001").error)
        assertEquals(BridgeError.TOO_LONG, error("obfs4 192.0.2.10:443 cert=$cert \u0627").error)
    }

    @Test
    fun rejectsEmptyInputAndTooManyOrTooLongLines() {
        assertEquals(BridgeError.EMPTY, error("").error)
        assertEquals(BridgeError.EMPTY, error("   \n# only a comment").error)
        val many = (1..21).joinToString("\n") { "obfs4 192.0.2.$it:443 cert=$cert" }
        assertEquals(BridgeError.TOO_MANY, error(many).error)
        assertEquals(BridgeError.TOO_LONG, error("obfs4 192.0.2.10:443 cert=" + "A".repeat(500)).error)
    }

    @Test
    fun sealedBridgesOpenOnlyWithTheRightKeyAndStayHidden() {
        val key = ByteArray(32) { (it + 5).toByte() }
        val lines = ok(good)
        val blob = BridgeStoreFormat.seal(lines, key)
        assertEquals(lines, BridgeStoreFormat.open(blob, key))
        assertNull(BridgeStoreFormat.open(blob, ByteArray(32) { 1 }))
        assertFalse(String(blob, Charsets.ISO_8859_1).contains("192.0.2.10"))
        assertFalse(SubKeys.bridgesKey(key).contentEquals(SubKeys.onionKey(key)))
    }
}
