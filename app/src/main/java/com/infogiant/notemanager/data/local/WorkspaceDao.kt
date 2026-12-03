package com.infogiant.notemanager.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkspaceDao {
    @Query("SELECT * FROM notes ORDER BY isPinned DESC, updatedAt DESC")
    fun observeAllNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM documents ORDER BY isPinned DESC, updatedAt DESC")
    fun observeAllDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM folders ORDER BY isPinned DESC, name ASC")
    fun observeAllFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM tags ORDER BY name ASC")
    fun observeAllTags(): Flow<List<TagEntity>>

    @Query("SELECT COUNT(*) FROM notes")
    suspend fun getNoteCount(): Int

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    suspend fun getNoteById(id: String): NoteEntity?

    @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
    suspend fun getDocumentById(id: String): DocumentEntity?

    @Query("SELECT itemId FROM workspace_fts WHERE workspace_fts MATCH :ftsQuery")
    suspend fun searchItemIds(ftsQuery: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNote(note: NoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocument(doc: DocumentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolder(folder: FolderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTag(tag: TagEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFts(entry: WorkspaceFtsEntity)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteNoteById(id: String)

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun deleteDocumentById(id: String)

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun deleteFolderById(id: String)

    @Query("SELECT * FROM notes WHERE syncDirty = 1")
    suspend fun getDirtyNotes(): List<NoteEntity>

    @Query("SELECT * FROM documents WHERE syncDirty = 1 OR binaryDirty = 1")
    suspend fun getDirtyDocuments(): List<DocumentEntity>

    @Query("DELETE FROM notes WHERE trashedAt IS NOT NULL AND trashedAt < :cutoffTimestamp")
    suspend fun purgeExpiredTrashedNotes(cutoffTimestamp: Long)

    @Query("DELETE FROM documents WHERE trashedAt IS NOT NULL AND trashedAt < :cutoffTimestamp")
    suspend fun purgeExpiredTrashedDocs(cutoffTimestamp: Long)
}
