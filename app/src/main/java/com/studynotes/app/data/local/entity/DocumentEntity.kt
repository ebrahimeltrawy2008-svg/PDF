package com.studynotes.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "documents",
    foreignKeys = [
        ForeignKey(
            entity = FolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("folderId")]
)
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val folderId: Long? = null,
    val title: String,
    val uriString: String,
    val fileSizeBytes: Long = 0L,
    val pageCount: Int = 0,
    /** The stored page layout (see PageLayouts). Null means the file's own pages, in order. */
    val pageLayout: String? = null,
    val lastOpenedPage: Int = 0,
    val lastOpenedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)
