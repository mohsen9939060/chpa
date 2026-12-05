package org.pocketpad.app.tor

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.pocketpad.app.security.AppLock

/**
 * Keeps the user's own bridge lines sealed in a file in the no-backup folder (a panic wipe removes it).
 * Reading and writing need the app to be unlocked, because the data key seals the file.
 */
class CustomBridgeStore(context: Context) {
    private val app = context.applicationContext
    private val file = File(app.noBackupFilesDir, "bridges.bin")
    private val temp = File(app.noBackupFilesDir, "bridges.bin.tmp")

    /** Whether bridges are saved. Does not need the data key. */
    fun exists(): Boolean = file.exists()

    /** The saved bridge lines, or null when there are none or the app is locked. */
    fun readLines(): List<String>? {
        val blob = try {
            if (file.exists()) file.readBytes() else null
        } catch (e: IOException) {
            null
        } ?: return null
        return AppLock.get(app).withDataKey { key -> BridgeStoreFormat.open(blob, key) }
    }

    /** Seals and saves [lines]. Returns false when the app is locked or the file cannot be written. */
    fun write(lines: List<String>): Boolean = try {
        AppLock.get(app).withDataKey { key ->
            val sealed = BridgeStoreFormat.seal(lines, key)
            FileOutputStream(temp).use { out ->
                out.write(sealed)
                out.fd.sync()
            }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            true
        } ?: false
    } catch (e: Exception) {
        false
    }

    fun delete() {
        file.delete()
        temp.delete()
    }
}
