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
class Migration10To11Test {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        NotesDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun `note from v10 survives with null cover columns and the columns are writable, schema matches the export`() {
        val dbName = "migration-note-cover"
        helper.createDatabase(dbName, 10).apply {
            execSQL(
                """
                INSERT INTO notes (id, title, content, isPinned, createdAt, updatedAt, deletedAt, syncedAt, ownerId,
                    isArchived, shareState, myRole)
                VALUES ('n1', 'Title', 'Body', 1, 5, 6, NULL, 7, 'u1', 0, 'PRIVATE', NULL)
                """.trimIndent(),
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 11, true, MIGRATION_10_11)

        db.query(
            "SELECT title, content, isPinned, updatedAt, ownerId, coverPhotoId, coverImageUrl, coverColor, " +
                "coverAuthorName, coverAuthorUrl FROM notes WHERE id = 'n1'",
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Title", c.getString(0))
            assertEquals("Body", c.getString(1))
            assertEquals(1, c.getInt(2))
            assertEquals(6L, c.getLong(3))
            assertEquals("u1", c.getString(4))
            (5..9).forEach { assertTrue("column $it must be null", c.isNull(it)) }
        }

        db.execSQL(
            "UPDATE notes SET coverPhotoId = 'p', coverImageUrl = 'https://images.unsplash.com/p', coverColor = '#000000', " +
                "coverAuthorName = 'Ann', coverAuthorUrl = 'https://unsplash.com/@ann' WHERE id = 'n1'",
        )
        db.query("SELECT coverPhotoId, coverAuthorName FROM notes WHERE id = 'n1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("p", c.getString(0))
            assertEquals("Ann", c.getString(1))
        }
    }

    @Test
    fun `full text search over notes still works after the migration`() {
        val dbName = "migration-note-cover-fts"
        helper.createDatabase(dbName, 10).apply {
            execSQL(
                """
                INSERT INTO notes (id, title, content, isPinned, createdAt, updatedAt, deletedAt, syncedAt, ownerId,
                    isArchived, shareState, myRole)
                VALUES ('n1', 'Title', 'needle', 0, 1, 1, NULL, NULL, NULL, 0, 'PRIVATE', NULL)
                """.trimIndent(),
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 11, true, MIGRATION_10_11)

        db.query("SELECT notes.id FROM notes JOIN notes_fts ON notes.rowid = notes_fts.rowid WHERE notes_fts MATCH 'needle'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("n1", c.getString(0))
        }
    }
}
