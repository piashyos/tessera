package app.tessera.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Local cache of link-card metadata (`link_previews`). Not synced, so nothing else changes. */
internal val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `link_previews` (`url` TEXT NOT NULL, `title` TEXT, " +
                "`site_name` TEXT, `image_url` TEXT, `fetched_at` INTEGER NOT NULL, PRIMARY KEY(`url`))",
        )
    }
}
