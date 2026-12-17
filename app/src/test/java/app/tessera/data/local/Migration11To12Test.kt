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
class Migration11To12Test {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        NotesDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun `notes survive, the journal table appears empty and matches the exported schema`() {
        val dbName = "migration-journal"
        helper.createDatabase(dbName, 11).apply {
            execSQL(
                """
                INSERT INTO notes (id, title, content, isPinned, createdAt, updatedAt, deletedAt, syncedAt, ownerId,
                    isArchived, shareState, myRole)
                VALUES ('n1', 'Title', 'Body', 0, 5, 6, NULL, 7, 'u1', 0, 'PRIVATE', NULL)
                """.trimIndent(),
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 12, true, MIGRATION_11_12)

        db.query("SELECT title, ownerId FROM notes WHERE id = 'n1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Title", c.getString(0))
            assertEquals("u1", c.getString(1))
        }
        db.query("SELECT COUNT(*) FROM journal_entries").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
    }

    @Test
    fun `journal rows are writable and isNew defaults to regular`() {
        val dbName = "migration-journal-write"
        helper.createDatabase(dbName, 11).close()

        val db = helper.runMigrationsAndValidate(dbName, 12, true, MIGRATION_11_12)

        db.execSQL(
            "INSERT INTO journal_entries (id, epochDay, minuteOfDay, text, placedAt, updatedAt) " +
                "VALUES ('j1', 20000, 575, 'text', 1, 2)",
        )
        db.query("SELECT isNew, ownerId, deletedAt, syncedAt FROM journal_entries WHERE id = 'j1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
            assertTrue(c.isNull(1))
            assertTrue(c.isNull(2))
            assertTrue(c.isNull(3))
        }
    }
}
