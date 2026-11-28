package com.studynotes.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.studynotes.app.data.local.dao.DocumentDao
import com.studynotes.app.data.local.dao.FolderDao
import com.studynotes.app.data.local.dao.PageAnnotationDao
import com.studynotes.app.data.local.entity.DocumentEntity
import com.studynotes.app.data.local.entity.FolderEntity
import com.studynotes.app.data.local.entity.PageAnnotationEntity

@Database(
    entities = [FolderEntity::class, DocumentEntity::class, PageAnnotationEntity::class],
    version = 1,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun folderDao(): FolderDao
    abstract fun documentDao(): DocumentDao
    abstract fun pageAnnotationDao(): PageAnnotationDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "studynotes.db"
                ).build().also { instance = it }
            }
    }
}
