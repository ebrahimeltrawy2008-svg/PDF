package com.studynotes.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A bookmark category: the name he reads and the colour it is shown in. The five the app starts with
 * are ordinary rows, so he can rename, recolour or delete any of them, and add his own.
 */
@Entity(tableName = "bookmark_categories")
data class BookmarkCategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val color: Int,
    val position: Int = 0
)

/**
 * One page marked with one category. A page can carry several categories at once, and a category
 * marks as many pages as he likes.
 */
@Entity(
    tableName = "page_bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = BookmarkCategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["documentId", "pageIndex", "categoryId"], unique = true),
        Index("categoryId")
    ]
)
data class PageBookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    val pageIndex: Int,
    val categoryId: Long
)
