package com.studynotes.app.data.local.dao

import androidx.room.Embedded
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.studynotes.app.data.local.entity.PageAnnotationEntity
import kotlinx.coroutines.flow.Flow

data class DocumentPreviewRow(
    val uriString: String,
    val pageLayout: String?,
    val pageCount: Int,
    @Embedded(prefix = "ink_") val ink: PageAnnotationEntity?
)

@Dao
interface PageAnnotationDao {
    @Query("SELECT * FROM page_annotations WHERE documentId = :documentId AND pageIndex = :pageIndex LIMIT 1")
    suspend fun getForPage(documentId: Long, pageIndex: Int): PageAnnotationEntity?

    @Query("""
        SELECT d.uriString, d.pageLayout, d.pageCount,
            a.id AS ink_id, a.documentId AS ink_documentId, a.pageIndex AS ink_pageIndex,
            a.strokes AS ink_strokes, a.tapes AS ink_tapes, a.texts AS ink_texts,
            a.images AS ink_images, a.updatedAt AS ink_updatedAt
        FROM documents d LEFT JOIN page_annotations a ON a.documentId = d.id AND a.pageIndex = 0
        WHERE d.id = :documentId
    """)
    fun observeFirstPage(documentId: Long): Flow<DocumentPreviewRow?>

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

    // Two passes avoid transient unique-index collisions when adjacent pages both have rows.
    @Query("UPDATE page_annotations SET pageIndex = -pageIndex - 1 WHERE documentId = :documentId AND pageIndex >= :at")
    suspend fun stagePageInsertion(documentId: Long, at: Int)

    @Query("UPDATE page_annotations SET pageIndex = -pageIndex WHERE documentId = :documentId AND pageIndex <= -:at - 1")
    suspend fun finishPageInsertion(documentId: Long, at: Int)
}
