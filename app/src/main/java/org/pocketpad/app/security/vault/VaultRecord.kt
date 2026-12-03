package org.pocketpad.app.security.vault

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/**
 * Emergency PIN slot. It is always present in the file: when no emergency PIN is set it holds
 * random bytes of the same sizes, so the file does not reveal whether the feature is in use.
 * [sealedFlag] says (sealed with the data key) whether the slot is real.
 */
class DuressSlot(val salt: ByteArray, val verifier: ByteArray, val sealedFlag: ByteArray)

/**
 * Everything stored on disk about the PIN lock. It contains no PIN and no usable key:
 * the data key is encrypted with a key that needs both the PIN and the phone's hardware key.
 */
class VaultRecord(
    val iterations: Int,
    val salt: ByteArray,
    val wrappedMaster: ByteArray,
    val wrappedDataKey: ByteArray,
    val failedAttempts: Int,
    val lockedUntilMs: Long,
    val duress: DuressSlot? = null,
) {
    /** Returns a copy with new attempt-limiter values. */
    fun withAttempts(failed: Int, lockedUntil: Long) =
        VaultRecord(iterations, salt, wrappedMaster, wrappedDataKey, failed, lockedUntil, duress)

    /** Returns a copy with a different emergency slot. */
    fun withDuress(slot: DuressSlot?) =
        VaultRecord(iterations, salt, wrappedMaster, wrappedDataKey, failedAttempts, lockedUntilMs, slot)
}

/**
 * Binary encoding of [VaultRecord]: magic "CHPV", version, then length-prefixed fields.
 * Version 1 (steps 2a/2b) has no emergency slot; version 2 adds it. Both can be read.
 */
object VaultCodec {
    private const val MAGIC = 0x43485056 // "CHPV"
    private const val VERSION = 2
    private const val MAX_FIELD = 1024

    fun encode(record: VaultRecord): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(MAGIC)
            out.writeByte(VERSION)
            out.writeInt(record.iterations)
            writeField(out, record.salt)
            writeField(out, record.wrappedMaster)
            writeField(out, record.wrappedDataKey)
            out.writeInt(record.failedAttempts)
            out.writeLong(record.lockedUntilMs)
            val slot = record.duress
            if (slot == null) {
                out.writeByte(0)
            } else {
                out.writeByte(1)
                writeField(out, slot.salt)
                writeField(out, slot.verifier)
                writeField(out, slot.sealedFlag)
            }
        }
        return bytes.toByteArray()
    }

    /** Returns null when the data is not a valid record. */
    fun decode(data: ByteArray): VaultRecord? = try {
        DataInputStream(ByteArrayInputStream(data)).use { input ->
            val magic = input.readInt()
            val version = input.readUnsignedByte()
            if (magic != MAGIC || version !in 1..VERSION) return null
            val iterations = input.readInt()
            val salt = readField(input)
            val wrappedMaster = readField(input)
            val wrappedDataKey = readField(input)
            val failed = input.readInt()
            val until = input.readLong()
            val slot = if (version >= 2 && input.readUnsignedByte() == 1) {
                DuressSlot(readField(input), readField(input), readField(input))
            } else {
                null
            }
            if (iterations < 1 || failed < 0) null
            else VaultRecord(iterations, salt, wrappedMaster, wrappedDataKey, failed, until, slot)
        }
    } catch (e: IOException) {
        null
    }

    private fun writeField(out: DataOutputStream, field: ByteArray) {
        out.writeShort(field.size)
        out.write(field)
    }

    private fun readField(input: DataInputStream): ByteArray {
        val size = input.readUnsignedShort()
        if (size > MAX_FIELD) throw IOException("Field too large")
        return ByteArray(size).also { input.readFully(it) }
    }
}
