package app.keepsake.gallery.data.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Every schema step since version 2. Version 5 is the baseline for new installs (see schemas/ and
 * docs/data-layer.md); each schema change adds a Migration here plus a test, never a destructive fallback.
 */
object DatabaseMigrations {

    /** The only version with no way forward: early dev builds that were never distributed. */
    const val UNSUPPORTED_VERSION = 1

    // Adds hidden tags
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE tags ADD COLUMN isHidden INTEGER NOT NULL DEFAULT 0")
        }
    }

    // Adds the index on file_tag_cross_ref.tagId (the foreign key's child column)
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE INDEX IF NOT EXISTS index_file_tag_cross_ref_tagId ON file_tag_cross_ref(tagId)")
        }
    }

    // Adds tag categories: a category tag (isCategory) groups member tags via
    // tag_group_cross_ref so the group can be used as one unit in Search by Tags.
    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE tags ADD COLUMN isCategory INTEGER NOT NULL DEFAULT 0")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS tag_group_cross_ref (
                    categoryTagId INTEGER NOT NULL,
                    memberTagId INTEGER NOT NULL,
                    PRIMARY KEY(categoryTagId, memberTagId),
                    FOREIGN KEY(categoryTagId) REFERENCES tags(tagId) ON DELETE CASCADE,
                    FOREIGN KEY(memberTagId) REFERENCES tags(tagId) ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS index_tag_group_cross_ref_categoryTagId ON tag_group_cross_ref(categoryTagId)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_tag_group_cross_ref_memberTagId ON tag_group_cross_ref(memberTagId)")
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
}
