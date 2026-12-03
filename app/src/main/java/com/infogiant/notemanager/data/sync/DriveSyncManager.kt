package com.infogiant.notemanager.data.sync

import android.content.Context
import com.google.api.client.extensions.android.http.AndroidHttp
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.http.ByteArrayContent
import com.google.api.client.http.FileContent
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.drive.Drive
import com.google.api.services.drive.DriveScopes
import com.google.api.services.drive.model.File as DriveFile
import com.infogiant.notemanager.data.local.WorkspaceDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

enum class SyncState { SYNCED, PENDING, SYNCING, ERROR }

@Serializable
data class WorkspaceMetadataManifest(
    val schemaVersion: Int = 1,
    val exportedAt: Long,
    val notes: List<NoteSyncPayload>
)

@Serializable
data class NoteSyncPayload(
    val id: String,
    val title: String,
    val richBodyJson: String,
    val plainTextPreview: String,
    val checklistJson: String,
    val colorToken: String,
    val isLocked: Boolean,
    val updatedAt: Long
)

class DriveSyncManager(
    private val context: Context,
    private val dao: WorkspaceDao
) {
    private val _syncState = MutableStateFlow(SyncState.SYNCED)
    val syncState: StateFlow<SyncState> = _syncState

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

    fun markPending() {
        if (_syncState.value != SyncState.SYNCING) {
            _syncState.value = SyncState.PENDING
        }
    }

    fun buildDriveService(accountName: String): Drive {
        val credential = GoogleAccountCredential.usingOAuth2(
            context,
            listOf(DriveScopes.DRIVE_FILE)
        ).apply {
            selectedAccountName = accountName
        }
        return Drive.Builder(
            AndroidHttp.newCompatibleTransport(),
            GsonFactory.getDefaultInstance(),
            credential
        )
            .setApplicationName("NoteManager")
            .build()
    }

    suspend fun syncManually(driveService: Drive, lastLocalSyncAt: Long): Result<Long> =
        withContext(Dispatchers.IO) {
            runCatching {
                _syncState.value = SyncState.SYNCING
                val folderId = ensureAppRootFolder(driveService)

                val remoteManifest = downloadRemoteManifest(driveService, folderId)
                val localDirtyNotes = dao.getDirtyNotes()

                if (remoteManifest != null) {
                    val localMap = localDirtyNotes.associateBy { it.id }
                    for (remoteNote in remoteManifest.notes) {
                        val localNote = localMap[remoteNote.id]
                        if (localNote != null &&
                            localNote.updatedAt > lastLocalSyncAt &&
                            remoteNote.updatedAt > lastLocalSyncAt &&
                            localNote.updatedAt != remoteNote.updatedAt
                        ) {
                            val conflictCopy = localNote.copy(
                                id = UUID.randomUUID().toString(),
                                title = "${localNote.title} (Conflict Copy)",
                                updatedAt = System.currentTimeMillis(),
                                syncDirty = true
                            )
                            dao.upsertNote(conflictCopy)
                        }
                    }
                }

                val allDirty = dao.getDirtyNotes()
                val manifest = WorkspaceMetadataManifest(
                    exportedAt = System.currentTimeMillis(),
                    notes = allDirty.map {
                        NoteSyncPayload(
                            id = it.id,
                            title = it.title,
                            richBodyJson = it.richBodyJson,
                            plainTextPreview = it.plainTextPreview,
                            checklistJson = it.checklistJson,
                            colorToken = it.colorToken,
                            isLocked = it.isLocked,
                            updatedAt = it.updatedAt
                        )
                    }
                )
                uploadManifestJson(driveService, folderId, json.encodeToString(manifest))

                val dirtyDocs = dao.getDirtyDocuments()
                for (doc in dirtyDocs) {
                    if (doc.binaryDirty) {
                        val file = File(context.filesDir, doc.localRelativePath)
                        if (file.exists()) {
                            val meta = DriveFile().apply {
                                name = doc.fileName
                                parents = listOf(folderId)
                            }
                            val media = FileContent(doc.mimeType, file)
                            val uploaded = if (doc.driveFileId != null) {
                                driveService.files().update(doc.driveFileId, null, media).execute()
                            } else {
                                driveService.files().create(meta, media).setFields("id").execute()
                            }
                            dao.upsertDocument(
                                doc.copy(
                                    driveFileId = uploaded.id,
                                    binaryDirty = false,
                                    syncDirty = false
                                )
                            )
                        }
                    }
                }

                val now = System.currentTimeMillis()
                _syncState.value = SyncState.SYNCED
                now
            }.onFailure {
                _syncState.value = SyncState.ERROR
            }
        }

    private fun ensureAppRootFolder(drive: Drive): String {
        val query = "name='NoteManager_Vault' and mimeType='application/vnd.google-apps.folder' and trashed=false"
        val existing = drive.files().list().setQ(query).setFields("files(id)").execute().files
        if (!existing.isNullOrEmpty()) return existing.first().id

        val folder = DriveFile().apply {
            name = "NoteManager_Vault"
            mimeType = "application/vnd.google-apps.folder"
        }
        return drive.files().create(folder).setFields("id").execute().id
    }

    private fun downloadRemoteManifest(drive: Drive, folderId: String): WorkspaceMetadataManifest? {
        val query = "name='workspace_manifest.json' and '$folderId' in parents and trashed=false"
        val files = drive.files().list().setQ(query).setFields("files(id)").execute().files
        val fileId = files?.firstOrNull()?.id ?: return null
        val out = ByteArrayOutputStream()
        drive.files().get(fileId).executeMediaAndDownloadTo(out)
        return json.decodeFromString<WorkspaceMetadataManifest>(out.toString(Charsets.UTF_8.name()))
    }

    private fun uploadManifestJson(drive: Drive, folderId: String, rawJson: String) {
        val query = "name='workspace_manifest.json' and '$folderId' in parents and trashed=false"
        val existingId = drive.files().list().setQ(query).setFields("files(id)").execute().files?.firstOrNull()?.id
        val media = ByteArrayContent.fromString("application/json", rawJson)
        if (existingId != null) {
            drive.files().update(existingId, null, media).execute()
        } else {
            val meta = DriveFile().apply {
                name = "workspace_manifest.json"
                parents = listOf(folderId)
            }
            drive.files().create(meta, media).execute()
        }
    }
}
