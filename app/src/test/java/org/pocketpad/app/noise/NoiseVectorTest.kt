package org.pocketpad.app.noise

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** Runs the official Noise test vectors (all 15 basic patterns with AES-GCM and SHA-256) through the real code. */
class NoiseVectorTest {

    private class Vector(val protocol: String, val fields: Map<String, String>, val messages: List<Pair<ByteArray, ByteArray>>)

    private fun hex(s: String): ByteArray = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun load(): List<Vector> {
        val text = javaClass.getResourceAsStream("/noise_vectors_aesgcm_sha256.txt")!!.bufferedReader().readText()
        val vectors = ArrayList<Vector>()
        var protocol: String? = null
        var fields = HashMap<String, String>()
        var messages = ArrayList<Pair<ByteArray, ByteArray>>()
        fun finish() {
            protocol?.let { vectors.add(Vector(it, fields, messages)) }
            protocol = null; fields = HashMap(); messages = ArrayList()
        }
        for (line in text.lines()) {
            if (line.startsWith("#")) continue
            if (line.isBlank()) { finish(); continue }
            val key = line.substringBefore("=")
            val value = line.substringAfter("=")
            when (key) {
                "protocol" -> protocol = value
                "msg" -> messages.add(hex(value.substringBefore(":")) to hex(value.substringAfter(":")))
                else -> fields[key] = value
            }
        }
        finish()
        return vectors
    }

    private fun run(v: Vector) {
        val name = v.protocol.split("_")[1]
        val pattern = NoisePattern.ALL.getValue(name)
        val dh = JdkNoiseDh()
        fun pair(key: String): DhKeyPair? = v.fields[key]?.let { val priv = hex(it); DhKeyPair(dh.publicFromPrivate(priv), priv) }
        val initStatic = pair("init_static")
        val respStatic = pair("resp_static")
        val initRs = if (pattern.responderPre.contains("s")) respStatic!!.publicKey else null
        val respRs = if (pattern.initiatorPre.contains("s")) initStatic!!.publicKey else null
        val init = HandshakeState(pattern, true, hex(v.fields.getValue("init_prologue")), initStatic, initRs, dh, pair("init_ephemeral"))
        val resp = HandshakeState(pattern, false, hex(v.fields.getValue("resp_prologue")), respStatic, respRs, dh, pair("resp_ephemeral"))

        val total = pattern.messages.size
        var initTransport: NoiseTransport? = null
        var respTransport: NoiseTransport? = null
        v.messages.forEachIndexed { i, (payload, ciphertext) ->
            if (i < total) {
                val (writer, reader) = if (i % 2 == 0) init to resp else resp to init
                assertArrayEquals("${v.protocol} message $i ciphertext", ciphertext, writer.writeMessage(payload))
                assertArrayEquals("${v.protocol} message $i payload", payload, reader.readMessage(ciphertext))
            } else {
                if (initTransport == null) {
                    initTransport = init.split()
                    respTransport = resp.split()
                    assertArrayEquals("${v.protocol} handshake hash", hex(v.fields.getValue("handshake_hash")), initTransport!!.handshakeHash)
                    assertArrayEquals(initTransport!!.handshakeHash, respTransport!!.handshakeHash)
                }
                val fromInitiator = pattern.isOneWay || i % 2 == 0
                val (sender, receiver) = if (fromInitiator) initTransport!! to respTransport!! else respTransport!! to initTransport!!
                assertArrayEquals("${v.protocol} transport $i ciphertext", ciphertext, sender.encrypt(payload))
                assertArrayEquals("${v.protocol} transport $i payload", payload, receiver.decrypt(ciphertext))
            }
        }
    }

    @Test
    fun allFifteenOfficialVectorsPass() {
        val vectors = load()
        assertEquals(15, vectors.size)
        vectors.forEach { run(it) }
    }
}
