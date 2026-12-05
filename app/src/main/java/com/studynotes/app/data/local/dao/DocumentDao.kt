package com.studynotes.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.studynotes.app.data.local.entity.DocumentEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DocumentDao {
    @Query("SELECT * FROM documents WHERE folderId IS :folderId ORDER BY title COLLATE NOCASE ASC")
    fun observeInFolder(folderId: Long?): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE title LIKE '%' || :query || '%' ESCAPE '\\' ORDER BY title COLLATE NOCASE ASC")
    fun search(query: String): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE lastOpenedAt > 0 ORDER BY lastOpenedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE id = :id")
    fun observeById(id: Long): Flow<DocumentEntity?>

    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun getById(id: Long): DocumentEntity?

    @Query("SELECT * FROM documents")
    suspend fun getAll(): List<DocumentEntity>

    @Insert
    suspend fun insert(document: DocumentEntity): Long

    @Query("UPDATE documents SET title = :title WHERE id = :id")
    suspend fun rename(id: Long, title: String)

    @Query("UPDATE documents SET folderId = :folderId WHERE id = :id")
    suspend fun move(id: Long, folderId: Long?)

    /** Stores a new page arrangement together with the number of pages it has. */
    @Query("UPDATE documents SET pageLayout = :layout, pageCount = :pageCount WHERE id = :id")
    suspend fun updateLayout(id: Long, layout: String?, pageCount: Int)

    @Query("UPDATE documents SET lastOpenedPage = :page, lastOpenedAt = :time WHERE id = :id")
    suspend fun updateLastOpened(id: Long, page: Int, time: Long)

    /** Re-points a document at another file, e.g. after its content was copied into the app. */
    @Query("UPDATE documents SET uriString = :uriString, fileSizeBytes = :sizeBytes WHERE id = :id")
    suspend fun updateSource(id: Long, uriString: String, sizeBytes: Long)

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun delete(id: Long)
}
