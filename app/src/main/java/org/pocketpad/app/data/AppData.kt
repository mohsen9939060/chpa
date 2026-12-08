package org.pocketpad.app.data

import android.content.Context
import androidx.room.Room
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.pocketpad.app.security.crypto.SubKeys

/**
 * Owns the encrypted database for the process. It is opened only while the app is unlocked and
 * closed when it locks. The database key is derived from the vault data key (see SubKeys).
 */
class AppData private constructor(context: Context) {
    private val appContext = context.applicationContext
    private var database: PadDatabase? = null

    /** Opens the database with a key derived from [dataKey]. Call from a background thread. */
    @Synchronized
    fun open(dataKey: ByteArray): PadDatabase {
        database?.let { return it }
        loadNativeLibrary()
        val passphrase = SubKeys.sqlcipherPassphrase(dataKey)
        val factory = SupportOpenHelperFactory(passphrase)
        val db = Room.databaseBuilder(appContext, PadDatabase::class.java, DB_NAME)
            .openHelperFactory(factory)
            .addMigrations(MIGRATION_1_2)
            .build()
        database = db
        return db
    }

    @Synchronized
    fun close() {
        database?.close()
        database = null
    }

    /** Deletes the database files (used by panic wipe). */
    @Synchronized
    fun deleteFiles() {
        close()
        appContext.deleteDatabase(DB_NAME)
    }

    companion object {
        private const val DB_NAME = "pad.db"

        @Volatile
        private var nativeLoaded = false

        @Volatile
        private var instance: AppData? = null

        fun get(context: Context): AppData =
            instance ?: synchronized(this) {
                instance ?: AppData(context).also { instance = it }
            }

        private fun loadNativeLibrary() {
            if (!nativeLoaded) {
                System.loadLibrary("sqlcipher")
                nativeLoaded = true
            }
        }
    }
}
