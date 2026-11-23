package app.tessera.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Migration8To9Test {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        NotesDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun `existing data survives, link_previews is created empty and usable, schema matches the export`() {
        val dbName = "migration-link-previews"
        helper.createDatabase(dbName, 8).apply {
            execSQL("INSERT INTO tags (id, name, updatedAt) VALUES ('t1', 'idea', 0)")
            close()
        }

        // `validateDroppedTables = true` also compares the result with schemas/…/9.json.
        val db = helper.runMigrationsAndValidate(dbName, 9, true, MIGRATION_8_9)

        db.query("SELECT name FROM tags WHERE id = 't1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("idea", c.getString(0))
        }
        db.query("SELECT COUNT(*) FROM link_previews").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        db.execSQL("INSERT INTO link_previews (url, title, site_name, image_url, fetched_at) VALUES ('https://a', NULL, NULL, NULL, 5)")
        db.query("SELECT fetched_at FROM link_previews WHERE url = 'https://a'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(5L, c.getLong(0))
        }
    }
}
