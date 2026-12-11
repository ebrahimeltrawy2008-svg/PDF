package com.studynotes.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.studynotes.app.data.local.dao.BookmarkDao
import com.studynotes.app.data.local.dao.DocumentDao
import com.studynotes.app.data.local.dao.FolderDao
import com.studynotes.app.data.local.dao.PageAnnotationDao
import com.studynotes.app.data.local.entity.BookmarkCategoryEntity
import com.studynotes.app.data.local.entity.DocumentEntity
import com.studynotes.app.data.local.entity.FolderEntity
import com.studynotes.app.data.local.entity.PageAnnotationEntity
import com.studynotes.app.data.local.entity.PageBookmarkEntity

@Database(
    entities = [
        FolderEntity::class,
        DocumentEntity::class,
        PageAnnotationEntity::class,
        BookmarkCategoryEntity::class,
        PageBookmarkEntity::class
    ],
    version = 5,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun folderDao(): FolderDao
    abstract fun documentDao(): DocumentDao
    abstract fun pageAnnotationDao(): PageAnnotationDao
    abstract fun bookmarkDao(): BookmarkDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        /**
         * Bookmarks. Two new tables only: nothing already in the library is read, rewritten or moved,
         * and the five starting categories are added as ordinary rows he can rename or delete.
         */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `bookmark_categories` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`color` INTEGER NOT NULL, " +
                        "`position` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `page_bookmarks` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`documentId` INTEGER NOT NULL, " +
                        "`pageIndex` INTEGER NOT NULL, " +
                        "`categoryId` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, " +
                        "FOREIGN KEY(`categoryId`) REFERENCES `bookmark_categories`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_page_bookmarks_documentId_pageIndex_categoryId` " +
                        "ON `page_bookmarks` (`documentId`, `pageIndex`, `categoryId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_page_bookmarks_categoryId` ON `page_bookmarks` (`categoryId`)"
                )
                val seeds = listOf(
                    "مهم" to -2074041,
                    "مراجعة" to -12615745,
                    "سؤال" to -2055378,
                    "حفظ" to -11624861,
                    "توقف" to -7704641
                )
                seeds.forEachIndexed { position, (name, color) ->
                    db.execSQL(
                        "INSERT INTO bookmark_categories (name, color, position) VALUES (?, ?, ?)",
                        arrayOf<Any>(name, color, position)
                    )
                }
            }
        }

        /**
         * The five starting categories a brand-new install should have. A new database file never runs
         * MIGRATION_4_5, so the same rows are written here when the file is first created. This runs
         * once, on creation only, so a library that already has categories is never touched.
         */
        private val SEED_CATEGORIES = listOf(
            "مهم" to -2074041,
            "مراجعة" to -12615745,
            "سؤال" to -2055378,
            "حفظ" to -11624861,
            "توقف" to -7704641
        )

        private val SEED_ON_CREATE = object : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                SEED_CATEGORIES.forEachIndexed { position, (name, color) ->
                    db.execSQL(
                        "INSERT INTO bookmark_categories (name, color, position) VALUES (?, ?, ?)",
                        arrayOf<Any>(name, color, position)
                    )
                }
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE documents ADD COLUMN pageLayout TEXT")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE page_annotations ADD COLUMN images TEXT NOT NULL DEFAULT '[]'")
            }
        }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE page_annotations ADD COLUMN texts TEXT NOT NULL DEFAULT '[]'")
            }
        }

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "studynotes.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .addCallback(SEED_ON_CREATE)
                    .build()
                    .also { instance = it }
            }
    }
}
