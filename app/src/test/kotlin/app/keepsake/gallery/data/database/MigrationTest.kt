package app.keepsake.gallery.data.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.keepsake.gallery.di.DatabaseModule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @get:Rule val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    @After fun deleteDatabase() {
        context.deleteDatabase(DB_NAME)
    }

    // the exported 5.json is the baseline: it must create a database that Room accepts as is
    @Test fun `the exported version 5 schema opens with the real entities`() {
        helper.createDatabase(TEST_DB, 5).apply {
            execSQL("INSERT INTO tags (tagName, isHidden, isCategory) VALUES ('keep', 0, 0)")
            close()
        }
        helper.runMigrationsAndValidate(TEST_DB, 5, true, *DatabaseMigrations.ALL).close()
    }

    @Test fun `the migrations are one unbroken chain from 2 to 5`() {
        val steps = DatabaseMigrations.ALL.sortedBy { it.startVersion }
        assertEquals(listOf(2, 3, 4), steps.map { it.startVersion })
        assertEquals(listOf(3, 4, 5), steps.map { it.endVersion })
    }

    @Test fun `every legacy version from 2 to 4 reaches 5 with its tags and links intact`() = runBlocking {
        for (version in 2..4) {
            context.deleteDatabase(DB_NAME)
            createLegacyDatabase(version)

            val db = DatabaseModule.provideDatabase(context)
            try {
                val tags = db.tagDao().getAllTags().first()
                assertEquals("version $version", setOf("holiday", "family"), tags.map { it.tagName }.toSet())
                assertTrue("version $version: hidden flag defaults off", tags.none { it.isHidden || it.isCategory })
                assertEquals("version $version", 2, db.fileTagCrossRefDao().getAllFileTagCrossRefs().first().size)
                // the table added in 4 -> 5 exists and works
                db.openHelper.writableDatabase.execSQL("INSERT INTO tag_group_cross_ref VALUES (1, 2)")
            } finally {
                db.close()
            }
        }
    }

    @Test fun `only version 1 is wiped, because it has no way forward`() = runBlocking {
        createLegacyDatabase(1)

        val db = DatabaseModule.provideDatabase(context)
        try {
            assertTrue(db.tagDao().getAllTags().first().isEmpty())
        } finally {
            db.close()
        }
        assertEquals(1, DatabaseMigrations.UNSUPPORTED_VERSION)
        assertFalse(DatabaseMigrations.ALL.any { it.startVersion == DatabaseMigrations.UNSUPPORTED_VERSION })
    }

    // builds the tables as they were at [version], with two tags linked to two files
    private fun createLegacyDatabase(version: Int) {
        val file = context.getDatabasePath(DB_NAME)
        file.parentFile?.mkdirs()
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        db.execSQL("CREATE TABLE directories (uri TEXT NOT NULL, name TEXT NOT NULL, parentUri TEXT, createdTime INTEGER, modifiedTime INTEGER, size INTEGER NOT NULL, PRIMARY KEY(uri))")
        db.execSQL("CREATE TABLE files (fileId TEXT NOT NULL, uri TEXT NOT NULL, name TEXT NOT NULL, mimeType TEXT NOT NULL, parentUri TEXT NOT NULL, relativePath TEXT NOT NULL, createdTime INTEGER NOT NULL, modifiedTime INTEGER NOT NULL, size INTEGER NOT NULL, PRIMARY KEY(fileId))")
        db.execSQL("CREATE UNIQUE INDEX index_files_parentUri_name ON files (parentUri, name)")
        val hidden = if (version >= 3) ", isHidden INTEGER NOT NULL" else ""
        val category = if (version >= 5) ", isCategory INTEGER NOT NULL" else ""
        db.execSQL("CREATE TABLE tags (tagId INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, tagName TEXT NOT NULL$hidden$category)")
        db.execSQL("CREATE TABLE file_tag_cross_ref (fileId TEXT NOT NULL, tagId INTEGER NOT NULL, PRIMARY KEY(fileId, tagId), FOREIGN KEY(tagId) REFERENCES tags(tagId) ON UPDATE NO ACTION ON DELETE CASCADE)")
        if (version >= 4) db.execSQL("CREATE INDEX index_file_tag_cross_ref_tagId ON file_tag_cross_ref (tagId)")
        db.execSQL("CREATE TABLE file_hash_cache (cacheKey TEXT NOT NULL, hash TEXT NOT NULL, PRIMARY KEY(cacheKey))")

        val values = if (version >= 3) "(tagName, isHidden)" else "(tagName)"
        val holiday = if (version >= 3) "('holiday', 0)" else "('holiday')"
        val family = if (version >= 3) "('family', 0)" else "('family')"
        db.execSQL("INSERT INTO tags $values VALUES $holiday")
        db.execSQL("INSERT INTO tags $values VALUES $family")
        db.execSQL("INSERT INTO file_tag_cross_ref VALUES ('file-a', 1), ('file-b', 2)")
        db.version = version
        db.close()
    }

    private companion object {
        const val TEST_DB = "migration-test"
        const val DB_NAME = "file_tree_database"
    }
}
