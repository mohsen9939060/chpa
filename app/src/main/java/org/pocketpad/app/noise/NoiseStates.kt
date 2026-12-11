package org.pocketpad.app.noise

import java.security.GeneralSecurityException
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private const val HASH_LEN = 32
private const val TAG_LEN = 16

/** Largest Noise message (handshake or transport) in bytes. */
const val NOISE_MAX_MESSAGE = 65535

private fun sha256(vararg parts: ByteArray): ByteArray {
    val digest = MessageDigest.getInstance("SHA-256")
    parts.forEach { digest.update(it) }
    return digest.digest()
}

private fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(key, "HmacSHA256"))
    parts.forEach { mac.update(it) }
    return mac.doFinal()
}

/** Noise HKDF with two outputs (section 4.3 of the specification). */
private fun hkdf2(chainingKey: ByteArray, inputKeyMaterial: ByteArray): Pair<ByteArray, ByteArray> {
    val temp = hmac(chainingKey, inputKeyMaterial)
    val out1 = hmac(temp, byteArrayOf(1))
    val out2 = hmac(temp, out1, byteArrayOf(2))
    temp.fill(0)
    return out1 to out2
}

/** Noise CipherState with AES-256-GCM: a key and a counter that becomes the nonce (4 zero bytes + 8-byte counter). */
class CipherState {
    private var key: ByteArray? = null
    private var counter = 0L

    fun initializeKey(newKey: ByteArray?) {
        key?.fill(0)
        key = newKey
        counter = 0L
    }

    fun hasKey(): Boolean = key != null

    private fun nonce(n: Long): ByteArray {
        val nonce = ByteArray(12)
        for (i in 0 until 8) nonce[11 - i] = (n ushr (8 * i)).toByte()
        return nonce
    }

    /** Encrypts with the current counter, then increments it. Without a key, the text is returned unchanged. */
    fun encryptWithAd(ad: ByteArray, plaintext: ByteArray): ByteArray {
        val k = key ?: return plaintext
        if (counter == -1L) throw NoiseException("The message counter is exhausted")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(k, "AES"), GCMParameterSpec(TAG_LEN * 8, nonce(counter)))
        cipher.updateAAD(ad)
        val out = cipher.doFinal(plaintext)
        counter++
        return out
    }

    /** Decrypts with the current counter; returns null on failure (the counter is then NOT incremented). */
    fun decryptWithAd(ad: ByteArray, ciphertext: ByteArray): ByteArray? {
        val k = key ?: return ciphertext
        if (counter == -1L) throw NoiseException("The message counter is exhausted")
        if (ciphertext.size < TAG_LEN) return null
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(k, "AES"), GCMParameterSpec(TAG_LEN * 8, nonce(counter)))
            cipher.updateAAD(ad)
            val out = cipher.doFinal(ciphertext)
            counter++
            out
        } catch (e: GeneralSecurityException) {
            null
        }
    }

    fun destroy() {
        key?.fill(0)
        key = null
    }
}

/** Noise SymmetricState with SHA-256. */
class SymmetricState(protocolName: String) {
    private var chainingKey: ByteArray
    private var hash: ByteArray
    private val cipher = CipherState()

    init {
        val name = protocolName.toByteArray(Charsets.US_ASCII)
        hash = if (name.size <= HASH_LEN) name.copyOf(HASH_LEN) else sha256(name)
        chainingKey = hash.copyOf()
    }

    fun mixHash(data: ByteArray) {
        hash = sha256(hash, data)
    }

    fun mixKey(inputKeyMaterial: ByteArray) {
        val (newChainingKey, tempKey) = hkdf2(chainingKey, inputKeyMaterial)
        chainingKey.fill(0)
        chainingKey = newChainingKey
        cipher.initializeKey(tempKey)
    }

    fun hasKey(): Boolean = cipher.hasKey()

    fun encryptAndHash(plaintext: ByteArray): ByteArray {
        val ciphertext = cipher.encryptWithAd(hash, plaintext)
        mixHash(ciphertext)
        return ciphertext
    }

    fun decryptAndHash(ciphertext: ByteArray): ByteArray? {
        val plaintext = cipher.decryptWithAd(hash, ciphertext) ?: return null
        mixHash(ciphertext)
        return plaintext
    }

    fun handshakeHash(): ByteArray = hash.copyOf()

    /** The two transport cipher states (first for initiator-to-responder messages). */
    fun split(): Pair<CipherState, CipherState> {
        val (k1, k2) = hkdf2(chainingKey, ByteArray(0))
        val c1 = CipherState().also { it.initializeKey(k1) }
        val c2 = CipherState().also { it.initializeKey(k2) }
        return c1 to c2
    }

    fun destroy() {
        chainingKey.fill(0)
        cipher.destroy()
    }
}

/** What a finished handshake gives: keys for each direction, the peer's static key and the handshake hash. */
class NoiseTransport(
    private val send: CipherState,
    private val receive: CipherState,
    val remoteStatic: ByteArray?,
    val handshakeHash: ByteArray,
) {
    private val noAd = ByteArray(0)

    /** Encrypts one transport message (at most [NOISE_MAX_MESSAGE] bytes including the 16-byte tag). */
    fun encrypt(plaintext: ByteArray): ByteArray {
        if (plaintext.size + TAG_LEN > NOISE_MAX_MESSAGE) throw NoiseException("Message too long")
        return send.encryptWithAd(noAd, plaintext)
    }

    /** Decrypts one transport message; null when it is not authentic, replayed or out of order. */
    fun decrypt(ciphertext: ByteArray): ByteArray? {
        if (ciphertext.size > NOISE_MAX_MESSAGE) return null
        return receive.decryptWithAd(noAd, ciphertext)
    }

    fun destroy() {
        send.destroy()
        receive.destroy()
    }
}

/**
 * A Noise handshake (section 5.3 of the specification) for any pattern in [NoisePattern.ALL].
 *
 * The handshake messages are written and read alternately, starting with the initiator.
 * [fixedEphemeral] exists only for tests with the official vectors; the app never sets it.
 */
class HandshakeState(
    private val pattern: NoisePattern,
    private val initiator: Boolean,
    prologue: ByteArray,
    private val localStatic: DhKeyPair?,
    private var remoteStatic: ByteArray?,
    private val dh: NoiseDh,
    private val fixedEphemeral: DhKeyPair? = null,
) {
    private val symmetric = SymmetricState(pattern.protocolName)
    private var ephemeral: DhKeyPair? = null
    private var remoteEphemeral: ByteArray? = null
    private var messageIndex = 0

    val isComplete: Boolean get() = messageIndex >= pattern.messages.size

    /** The static key the other side sent (or that was known beforehand). */
    val peerStatic: ByteArray? get() = remoteStatic

    /** The other side's temporary public key, once its first message has been read. */
    val peerEphemeral: ByteArray? get() = remoteEphemeral

    /**
     * Our temporary public key. It is created on first use and then kept, so a signature that covers it can
     * be made before the message that carries it is written.
     */
    fun ephemeralPublic(): ByteArray {
        val pair = ephemeral ?: (fixedEphemeral ?: dh.generate()).also { ephemeral = it }
        return pair.publicKey
    }

    init {
        symmetric.mixHash(prologue)
        pattern.initiatorPre.forEach {
            symmetric.mixHash(if (initiator) need(localStatic?.publicKey) else need(remoteStatic))
        }
        pattern.responderPre.forEach {
            symmetric.mixHash(if (initiator) need(remoteStatic) else need(localStatic?.publicKey))
        }
    }

    private fun need(value: ByteArray?): ByteArray = value ?: throw NoiseException("A required key is missing")

    private fun myTurn(): Boolean = (messageIndex % 2 == 0) == initiator

    /** Writes the next handshake message with [payload] (encrypted once a key is established). */
    fun writeMessage(payload: ByteArray): ByteArray {
        if (isComplete) throw NoiseException("The handshake is finished")
        if (!myTurn()) throw NoiseException("It is not our turn to write")
        val out = java.io.ByteArrayOutputStream()
        for (token in pattern.messages[messageIndex]) {
            when (token) {
                "e" -> {
                    val pair = ephemeral ?: (fixedEphemeral ?: dh.generate()).also { ephemeral = it }
                    out.write(pair.publicKey)
                    symmetric.mixHash(pair.publicKey)
                }
                "s" -> out.write(symmetric.encryptAndHash(need(localStatic?.publicKey)))
                else -> mixDh(token)
            }
        }
        out.write(symmetric.encryptAndHash(payload))
        val message = out.toByteArray()
        if (message.size > NOISE_MAX_MESSAGE) throw NoiseException("Handshake message too long")
        messageIndex++
        return message
    }

    /** Reads the next handshake message and returns its payload. Any failure ends the handshake. */
    fun readMessage(message: ByteArray): ByteArray {
        if (isComplete) throw NoiseException("The handshake is finished")
        if (myTurn()) throw NoiseException("It is not our turn to read")
        if (message.size > NOISE_MAX_MESSAGE) throw NoiseException("Handshake message too long")
        var position = 0
        for (token in pattern.messages[messageIndex]) {
            when (token) {
                "e" -> {
                    if (message.size < position + 32) throw NoiseException("Message too short")
                    val re = message.copyOfRange(position, position + 32)
                    position += 32
                    remoteEphemeral = re
                    symmetric.mixHash(re)
                }
                "s" -> {
                    val length = 32 + if (symmetric.hasKey()) TAG_LEN else 0
                    if (message.size < position + length) throw NoiseException("Message too short")
                    val encrypted = message.copyOfRange(position, position + length)
                    position += length
                    remoteStatic = symmetric.decryptAndHash(encrypted) ?: throw NoiseException("Authentication failed")
                }
                else -> mixDh(token)
            }
        }
        val payload = symmetric.decryptAndHash(message.copyOfRange(position, message.size))
            ?: throw NoiseException("Authentication failed")
        messageIndex++
        return payload
    }

    private fun mixDh(token: String) {
        val s = localStatic?.privateKey
        val e = ephemeral?.privateKey
        val secret = when (token) {
            "ee" -> dh.dh(need(e), need(remoteEphemeral))
            "es" -> if (initiator) dh.dh(need(e), need(remoteStatic)) else dh.dh(need(s), need(remoteEphemeral))
            "se" -> if (initiator) dh.dh(need(s), need(remoteEphemeral)) else dh.dh(need(e), need(remoteStatic))
            "ss" -> dh.dh(need(s), need(remoteStatic))
            else -> throw NoiseException("Unknown token")
        }
        // An all-zero result means the other side sent a point of small order: refuse it.
        if (secret.all { it == 0.toByte() }) throw NoiseException("Invalid public key")
        symmetric.mixKey(secret)
        secret.fill(0)
    }

    /** After the last message: the keys for sending and receiving. */
    fun split(): NoiseTransport {
        if (!isComplete) throw NoiseException("The handshake is not finished")
        val (c1, c2) = symmetric.split()
        val hash = symmetric.handshakeHash()
        symmetric.destroy()
        // One-way patterns use only the first state; the other one is not needed.
        return if (initiator) NoiseTransport(c1, c2, remoteStatic, hash) else NoiseTransport(c2, c1, remoteStatic, hash)
    }
}
