package org.pocketpad.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** The single identity row (id is always 1). The seed is stored sealed, never in the clear. */
@Entity(tableName = "identity")
class IdentityEntity(
    @PrimaryKey val id: Int = 1,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val publicKey: ByteArray,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val sealedSeed: ByteArray,
    val createdAtMs: Long,
)
