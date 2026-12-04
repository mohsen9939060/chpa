package org.pocketpad.app.onion

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Keeps the sealed onion service record in a file in the no-backup folder (so a panic wipe removes it
 * and it is never backed up). The content is already encrypted; this class only moves bytes.
 */
class OnionFileStore(context: Context) {
    private val file = File(context.noBackupFilesDir, "onion.bin")
    private val temp = File(context.noBackupFilesDir, "onion.bin.tmp")

    fun read(): ByteArray? = try {
        if (file.exists()) file.readBytes() else null
    } catch (e: IOException) {
        null
    }

    @Throws(IOException::class)
    fun write(sealed: ByteArray) {
        FileOutputStream(temp).use { out ->
            out.write(sealed)
            out.fd.sync()
        }
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    fun delete() {
        file.delete()
        temp.delete()
    }
}
