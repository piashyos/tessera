package app.tessera.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

internal val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `journal_entries` (
                `id` TEXT NOT NULL,
                `ownerId` TEXT,
                `epochDay` INTEGER NOT NULL,
                `minuteOfDay` INTEGER NOT NULL,
                `text` TEXT NOT NULL,
                `placedAt` INTEGER NOT NULL,
                `isNew` INTEGER NOT NULL DEFAULT 0,
                `updatedAt` INTEGER NOT NULL,
                `deletedAt` INTEGER,
                `syncedAt` INTEGER,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_journal_entries_epochDay` ON `journal_entries` (`epochDay`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_journal_entries_ownerId` ON `journal_entries` (`ownerId`)")
    }
}
