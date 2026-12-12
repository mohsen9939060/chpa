package org.pocketpad.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

/** Blocking queries: always call from a background thread. */
@Dao
interface ContactDao {
    @Query("SELECT * FROM contact ORDER BY displayName COLLATE NOCASE")
    fun all(): List<ContactEntity>

    @Query("SELECT * FROM contact WHERE id = :id LIMIT 1")
    fun byId(id: Long): ContactEntity?

    @Query("SELECT * FROM contact WHERE identityKey = :identityKey LIMIT 1")
    fun byIdentity(identityKey: ByteArray): ContactEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insert(entity: ContactEntity): Long

    @Update
    fun update(entity: ContactEntity)

    @Query("DELETE FROM contact WHERE id = :id")
    fun delete(id: Long)
}
