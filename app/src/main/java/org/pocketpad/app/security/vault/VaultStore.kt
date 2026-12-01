package org.pocketpad.app.security.vault

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Reads and writes the vault file in the app's no-backup directory (never copied to backups). */
class VaultStore(context: Context) {
    private val file = File(context.noBackupFilesDir, "vault.bin")
    private val temp = File(context.noBackupFilesDir, "vault.bin.tmp")

    fun exists(): Boolean = file.exists()

    /** Returns null when there is no vault or the file is damaged. */
    fun read(): VaultRecord? = try {
        if (file.exists()) VaultCodec.decode(file.readBytes()) else null
    } catch (e: IOException) {
        null
    }

    /** Writes to a temporary file first and then replaces the real one, so a crash cannot corrupt it. */
    @Throws(IOException::class)
    fun write(record: VaultRecord) {
        FileOutputStream(temp).use { out ->
            out.write(VaultCodec.encode(record))
            out.fd.sync()
        }
        Files.move(
            temp.toPath(),
            file.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE,
        )
    }

    fun delete() {
        file.delete()
        temp.delete()
    }
}
