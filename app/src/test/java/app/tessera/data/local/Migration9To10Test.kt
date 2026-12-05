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
class Migration9To10Test {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        NotesDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun `folder from v9 survives with null position and the column is writable, schema matches the export`() {
        val dbName = "migration-folder-position"
        helper.createDatabase(dbName, 9).apply {
            execSQL("INSERT INTO folders (id, name, parentId, createdAt, updatedAt) VALUES ('r', 'Root', NULL, 1, 2)")
            execSQL("INSERT INTO folders (id, name, parentId, createdAt, updatedAt) VALUES ('c', 'Child', 'r', 1, 2)")
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 10, true, MIGRATION_9_10)

        db.query("SELECT name, parentId, updatedAt, position FROM folders WHERE id = 'c'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Child", c.getString(0))
            assertEquals("r", c.getString(1))
            assertEquals(2L, c.getLong(2))
            assertTrue(c.isNull(3))
        }
        db.query("SELECT position FROM folders WHERE id = 'r'").use { c ->
            assertTrue(c.moveToFirst())
            assertTrue(c.isNull(0))
        }
        db.execSQL("UPDATE folders SET position = 1.5 WHERE id = 'r'")
        db.query("SELECT position FROM folders WHERE id = 'r'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1.5, c.getDouble(0), 0.0)
        }
    }
}
