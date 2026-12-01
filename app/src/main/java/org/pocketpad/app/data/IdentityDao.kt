package org.pocketpad.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/** Blocking queries: always call from a background thread (Room refuses the main thread). */
@Dao
interface IdentityDao {
    @Query("SELECT * FROM identity WHERE id = 1")
    fun get(): IdentityEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insert(entity: IdentityEntity)
}
