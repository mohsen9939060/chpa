package org.pocketpad.app.data

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * The encrypted local database. Version 1 holds only the identity; contacts, messages and
 * boards are added by later steps together with proper migrations (and schema export).
 */
@Database(entities = [IdentityEntity::class], version = 1, exportSchema = false)
abstract class PadDatabase : RoomDatabase() {
    abstract fun identityDao(): IdentityDao
}
