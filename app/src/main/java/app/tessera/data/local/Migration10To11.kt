package app.tessera.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

internal val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `notes` ADD COLUMN `coverPhotoId` TEXT")
        db.execSQL("ALTER TABLE `notes` ADD COLUMN `coverImageUrl` TEXT")
        db.execSQL("ALTER TABLE `notes` ADD COLUMN `coverColor` TEXT")
        db.execSQL("ALTER TABLE `notes` ADD COLUMN `coverAuthorName` TEXT")
        db.execSQL("ALTER TABLE `notes` ADD COLUMN `coverAuthorUrl` TEXT")
    }
}
