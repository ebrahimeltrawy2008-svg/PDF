package com.studynotes.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.studynotes.app.data.model.ImageData
import com.studynotes.app.data.model.StrokeData
import com.studynotes.app.data.model.TapeData
import com.studynotes.app.data.model.TextData

@Entity(
    tableName = "page_annotations",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["documentId", "pageIndex"], unique = true)]
)
data class PageAnnotationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    val pageIndex: Int,
    val strokes: List<StrokeData> = emptyList(),
    val tapes: List<TapeData> = emptyList(),
    @ColumnInfo(defaultValue = "'[]'") val texts: List<TextData> = emptyList(),
    @ColumnInfo(defaultValue = "'[]'") val images: List<ImageData> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
)
