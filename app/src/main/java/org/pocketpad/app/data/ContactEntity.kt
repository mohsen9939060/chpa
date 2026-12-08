package org.pocketpad.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A stored contact. The table lives in the encrypted database. One identity key can appear only once.
 * If you change this class you must also change the SQL in [MIGRATION_1_2] (and later migrations) so the
 * two stay identical; Room refuses to open a database whose tables differ from the classes.
 */
@Entity(tableName = "contact", indices = [Index(value = ["identityKey"], unique = true)])
class ContactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val displayName: String,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val identityKey: ByteArray,
    val onion: String,
    val addressVersion: Long,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val noiseStatic: ByteArray?,
    val trust: Int,
    val createdAtMs: Long,
)
