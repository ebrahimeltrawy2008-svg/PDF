package com.studynotes.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.studynotes.app.data.local.entity.BookmarkCategoryEntity
import com.studynotes.app.data.local.entity.PageBookmarkEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkDao {

    // ---------- Categories ----------

    @Query("SELECT * FROM bookmark_categories ORDER BY position ASC, id ASC")
    fun observeCategories(): Flow<List<BookmarkCategoryEntity>>

    @Query("SELECT * FROM bookmark_categories ORDER BY position ASC, id ASC")
    suspend fun categories(): List<BookmarkCategoryEntity>

    @Query("SELECT COALESCE(MAX(position), -1) FROM bookmark_categories")
    suspend fun lastPosition(): Int

    @Insert
    suspend fun insertCategory(category: BookmarkCategoryEntity): Long

    @Query("UPDATE bookmark_categories SET name = :name, color = :color WHERE id = :id")
    suspend fun updateCategory(id: Long, name: String, color: Int)

    /** Removing a category removes it from every page it marked, which is what its foreign key does. */
    @Query("DELETE FROM bookmark_categories WHERE id = :id")
    suspend fun deleteCategory(id: Long)

    // ---------- Page marks ----------

    @Query("SELECT * FROM page_bookmarks WHERE documentId = :documentId ORDER BY pageIndex ASC")
    fun observeForDocument(documentId: Long): Flow<List<PageBookmarkEntity>>

    @Query("SELECT * FROM page_bookmarks WHERE documentId = :documentId")
    suspend fun forDocument(documentId: Long): List<PageBookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun add(bookmark: PageBookmarkEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addAll(bookmarks: List<PageBookmarkEntity>)

    @Query("DELETE FROM page_bookmarks WHERE documentId = :documentId AND pageIndex = :pageIndex AND categoryId = :categoryId")
    suspend fun remove(documentId: Long, pageIndex: Int, categoryId: Long)

    @Query("DELETE FROM page_bookmarks WHERE documentId = :documentId")
    suspend fun deleteForDocument(documentId: Long)

    // Two passes avoid transient unique-index collisions when adjacent pages both have rows.
    @Query("UPDATE page_bookmarks SET pageIndex = -pageIndex - 1 WHERE documentId = :documentId AND pageIndex >= :at")
    suspend fun stagePageInsertion(documentId: Long, at: Int)

    @Query("UPDATE page_bookmarks SET pageIndex = -pageIndex WHERE documentId = :documentId AND pageIndex <= -:at - 1")
    suspend fun finishPageInsertion(documentId: Long, at: Int)
}
