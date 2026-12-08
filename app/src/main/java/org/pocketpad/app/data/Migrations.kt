package org.pocketpad.app.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Version 1 had only the identity. Version 2 adds the contact table. The SQL must match what Room
 * generates for [ContactEntity] exactly (column types, NOT NULL, primary key, index name).
 * Room runs a migration inside one transaction, so if anything fails the old database stays untouched.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `contact` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`displayName` TEXT NOT NULL, " +
                "`identityKey` BLOB NOT NULL, " +
                "`onion` TEXT NOT NULL, " +
                "`addressVersion` INTEGER NOT NULL, " +
                "`noiseStatic` BLOB, " +
                "`trust` INTEGER NOT NULL, " +
                "`createdAtMs` INTEGER NOT NULL)",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_contact_identityKey` ON `contact` (`identityKey`)")
    }
}
