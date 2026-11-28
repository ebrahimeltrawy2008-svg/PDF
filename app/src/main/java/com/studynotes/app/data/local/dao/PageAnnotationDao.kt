package com.studynotes.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.studynotes.app.data.local.entity.PageAnnotationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PageAnnotationDao {
    @Query("SELECT * FROM page_annotations WHERE documentId = :documentId AND pageIndex = :pageIndex LIMIT 1")
    suspend fun getForPage(documentId: Long, pageIndex: Int): PageAnnotationEntity?

    @Query("SELECT * FROM page_annotations WHERE documentId = :documentId ORDER BY pageIndex ASC")
    suspend fun getForDocument(documentId: Long): List<PageAnnotationEntity>

    @Query("SELECT * FROM page_annotations WHERE documentId = :documentId ORDER BY pageIndex ASC")
    fun observeForDocument(documentId: Long): Flow<List<PageAnnotationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PageAnnotationEntity): Long

    @Query("DELETE FROM page_annotations WHERE documentId = :documentId AND pageIndex = :pageIndex")
    suspend fun deleteForPage(documentId: Long, pageIndex: Int)

    @Query("DELETE FROM page_annotations WHERE documentId = :documentId")
    suspend fun deleteForDocument(documentId: Long)
}
