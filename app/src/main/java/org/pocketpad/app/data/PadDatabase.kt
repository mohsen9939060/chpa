package org.pocketpad.app.data

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * The encrypted local database. Version 1 held only the identity; version 2 adds contacts
 * (see MIGRATION_1_2). Messages and boards are added by later steps, each with its own migration.
 */
@Database(entities = [IdentityEntity::class, ContactEntity::class], version = 2, exportSchema = false)
abstract class PadDatabase : RoomDatabase() {
    abstract fun identityDao(): IdentityDao

    abstract fun contactDao(): ContactDao
}
