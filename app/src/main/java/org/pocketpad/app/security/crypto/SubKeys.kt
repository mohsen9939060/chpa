package org.pocketpad.app.security.crypto

/**
 * Derives separate keys for separate purposes from the vault data key (HKDF, distinct `info`),
 * so the same key bytes are never used for two different jobs.
 */
object SubKeys {
    private val SQLCIPHER_INFO = "chpa/sqlcipher/v1".toByteArray()
    private val IDENTITY_INFO = "chpa/identity/v1".toByteArray()
    private val FLAGS_INFO = "chpa/flags/v1".toByteArray()
    private val ONION_INFO = "chpa/onion/v1".toByteArray()
    private val BRIDGES_INFO = "chpa/bridges/v1".toByteArray()

    /**
     * Raw SQLCipher key as the text `x'<64 hex digits>'`, which SQLCipher treats as a ready-made
     * 256-bit key (no slow password stretching: the input is already a random key).
     */
    fun sqlcipherPassphrase(dataKey: ByteArray): ByteArray {
        val key = Hkdf.derive(dataKey, ByteArray(0), SQLCIPHER_INFO, 32)
        val hex = key.joinToString("") { "%02x".format(it) }
        key.fill(0)
        return "x'$hex'".toByteArray(Charsets.US_ASCII)
    }

    /** 32-byte key that seals the identity seed. The caller must wipe it after use. */
    fun identityKey(dataKey: ByteArray): ByteArray = Hkdf.derive(dataKey, ByteArray(0), IDENTITY_INFO, 32)

    /** 32-byte key that seals small settings kept inside the vault file (for example "emergency PIN is set"). */
    fun flagsKey(dataKey: ByteArray): ByteArray = Hkdf.derive(dataKey, ByteArray(0), FLAGS_INFO, 32)

    /** 32-byte key that seals the onion service private key. The caller must wipe it after use. */
    fun onionKey(dataKey: ByteArray): ByteArray = Hkdf.derive(dataKey, ByteArray(0), ONION_INFO, 32)

    /** 32-byte key that seals the user's own bridge lines. The caller must wipe it after use. */
    fun bridgesKey(dataKey: ByteArray): ByteArray = Hkdf.derive(dataKey, ByteArray(0), BRIDGES_INFO, 32)
}
