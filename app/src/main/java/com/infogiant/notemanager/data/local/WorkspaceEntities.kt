package com.infogiant.notemanager.data.local

import androidx.room.*
import kotlinx.serialization.Serializable

@Serializable
data class ChecklistItemDto(
    val id: String,
    val text: String,
    val checked: Boolean = false
)

@Serializable
data class AttachmentDto(
    val id: String,
    val type: String, // "image" | "pdf" | "sketch"
    val name: String,
    val relativePath: String,
    val sizeBytes: Long = 0L
)

@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val colorToken: String = "mint",
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val trashedAt: Long? = null,
    val updatedAt: Long = System.currentTimeMillis(),
    val driveFileId: String? = null,
    val syncDirty: Boolean = true
)

@Entity(
    tableName = "notes",
    foreignKeys = [
        ForeignKey(
            entity = FolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("folderId"), Index("updatedAt")]
)
data class NoteEntity(
    @PrimaryKey val id: String,
    val title: String,
    val richBodyJson: String,
    val plainTextPreview: String,
    val checklistJson: String,
    val attachmentsJson: String,
    val labelsCsv: String = "",
    val colorToken: String = "sky",
    val folderId: String? = null,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val isLocked: Boolean = false,
    val trashedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val driveFileId: String? = null,
    val syncDirty: Boolean = true
)

@Entity(
    tableName = "documents",
    foreignKeys = [
        ForeignKey(
            entity = FolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("folderId"), Index("linkedNoteId"), Index("updatedAt")]
)
data class DocumentEntity(
    @PrimaryKey val id: String,
    val title: String,
    val fileName: String,
    val localRelativePath: String,
    val mimeType: String = "application/pdf",
    val pageCount: Int = 1,
    val sizeBytes: Long = 0L,
    val ocrText: String = "",
    val labelsCsv: String = "",
    val linkedNoteId: String? = null,
    val folderId: String? = null,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val isLocked: Boolean = false,
    val trashedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val driveFileId: String? = null,
    val binaryDirty: Boolean = true,
    val syncDirty: Boolean = true
)

@Entity(tableName = "tags")
data class TagEntity(
    @PrimaryKey val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "item_tag_cross_ref",
    primaryKeys = ["itemId", "tagName"],
    indices = [Index("tagName")]
)
data class ItemTagCrossRef(
    val itemId: String,
    val itemType: String,
    val tagName: String
)

@Fts4
@Entity(tableName = "workspace_fts")
data class WorkspaceFtsEntity(
    val itemId: String,
    val itemType: String,
    val title: String,
    val bodyOrOcrText: String,
    val tagsJoined: String
)
