package com.infogiant.notemanager.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.infogiant.notemanager.data.local.*
import com.infogiant.notemanager.data.sync.DriveSyncManager
import com.infogiant.notemanager.data.sync.SyncState
import com.infogiant.notemanager.pdf.PdfToolkitEngines
import com.infogiant.notemanager.scanner.SmartDocumentScanner
import com.infogiant.notemanager.security.BiometricKeystoreManager
import com.infogiant.notemanager.ui.theme.BrandThemeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

class WorkspaceViewModel(application: Application) : AndroidViewModel(application) {

    private val ctx = application.applicationContext
    private val dao = NoteManagerDatabase.getInstance(ctx).workspaceDao()
    private val prefs = ctx.getSharedPreferences("notemanager_prefs", Context.MODE_PRIVATE)
    private val vaultDir = File(ctx.filesDir, "vault").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true }

    val biometricManager = BiometricKeystoreManager(
        onBackgroundAutoLock = {
            if (autoLockOnBackground.value) {
                _unlockedNoteIds.value = emptySet()
            }
        }
    )
    private val driveSyncManager = DriveSyncManager(ctx, dao)

    val syncState: StateFlow<SyncState> = driveSyncManager.syncState

    val allNotes: StateFlow<List<NoteEntity>> = dao.observeAllNotes()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val allDocuments: StateFlow<List<DocumentEntity>> = dao.observeAllDocuments()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val allFolders: StateFlow<List<FolderEntity>> = dao.observeAllFolders()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    private val _selectedFilter = MutableStateFlow("All")
    val selectedFilter: StateFlow<String> = _selectedFilter

    private val _isGridView = MutableStateFlow(true)
    val isGridView: StateFlow<Boolean> = _isGridView

    private val _unlockedNoteIds = MutableStateFlow<Set<String>>(emptySet())
    val unlockedNoteIds: StateFlow<Set<String>> = _unlockedNoteIds

    private val _selectedTheme = MutableStateFlow(
        runCatching {
            BrandThemeColor.valueOf(prefs.getString("theme_color", BrandThemeColor.SAPPHIRE.name)!!)
        }.getOrDefault(BrandThemeColor.SAPPHIRE)
    )
    val selectedTheme: StateFlow<BrandThemeColor> = _selectedTheme

    private val _darkMode = MutableStateFlow(prefs.getBoolean("dark_mode", false))
    val darkMode: StateFlow<Boolean> = _darkMode

    private val _biometricEnabled = MutableStateFlow(prefs.getBoolean("bio_enabled", true))
    val biometricEnabled: StateFlow<Boolean> = _biometricEnabled

    private val _autoLockOnBackground = MutableStateFlow(prefs.getBoolean("auto_lock_bg", true))
    val autoLockOnBackground: StateFlow<Boolean> = _autoLockOnBackground

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner

    init {
        seedInitialWorkspaceIfEmpty()
    }

    private fun seedInitialWorkspaceIfEmpty() {
        viewModelScope.launch(Dispatchers.IO) {
            if (dao.getNoteCount() > 0) return@launch
            val now = System.currentTimeMillis()
            val checklist1 = json.encodeToString(
                listOf(
                    ChecklistItemDto("c1", "Finalize Drive sync conflict copy rules", true),
                    ChecklistItemDto("c2", "Verify 200 KB PDF target compressor", true),
                    ChecklistItemDto("c3", "Prepare A4 ID card layout preset", false)
                )
            )
            dao.upsertNote(
                NoteEntity(
                    id = "note-welcome-1",
                    title = "Meeting Notes 10/26",
                    richBodyJson = "Reviewed Q4 offline sync benchmarks and biometric keystore flow.",
                    plainTextPreview = "Reviewed Q4 offline sync benchmarks and biometric keystore flow.",
                    checklistJson = checklist1,
                    attachmentsJson = "[]",
                    labelsCsv = "Work",
                    colorToken = "sky",
                    isPinned = true,
                    updatedAt = now
                )
            )

            // Create a real sample PDF file on disk so PDF tools work immediately!
            val samplePdfFile = File(vaultDir, "Quarterly_Report_Q3.pdf")
            PdfToolkitEngines.createSamplePdf(
                title = "Quarterly Report Q3",
                pages = 3,
                bodyText = "Offline-first financial summary Q3 operating revenue APAC expansion InfoGiant Pte Ltd.",
                outputPdf = samplePdfFile
            )
            dao.upsertDocument(
                DocumentEntity(
                    id = "doc-sample-1",
                    title = "Quarterly Report Q3",
                    fileName = "Quarterly_Report_Q3.pdf",
                    localRelativePath = "vault/Quarterly_Report_Q3.pdf",
                    pageCount = 3,
                    sizeBytes = samplePdfFile.length(),
                    ocrText = "Quarterly financial summary Q3 InfoGiant Pte Ltd",
                    labelsCsv = "Work",
                    isPinned = true,
                    updatedAt = now - 1000
                )
            )
        }
    }

    fun setSearchQuery(q: String) { _searchQuery.value = q }
    fun setFilter(filter: String) { _selectedFilter.value = filter }
    fun toggleGridView() { _isGridView.value = !_isGridView.value }

    fun setThemeColor(color: BrandThemeColor) {
        _selectedTheme.value = color
        prefs.edit().putString("theme_color", color.name).apply()
    }

    fun setDarkMode(enabled: Boolean) {
        _darkMode.value = enabled
        prefs.edit().putBoolean("dark_mode", enabled).apply()
    }

    fun setBiometricEnabled(enabled: Boolean) {
        _biometricEnabled.value = enabled
        prefs.edit().putBoolean("bio_enabled", enabled).apply()
    }

    fun setAutoLockOnBackground(enabled: Boolean) {
        _autoLockOnBackground.value = enabled
        prefs.edit().putBoolean("auto_lock_bg", enabled).apply()
    }

    fun unlockNoteForSession(noteId: String) {
        _unlockedNoteIds.value = _unlockedNoteIds.value + noteId
    }

    fun clearBanner() { _statusBanner.value = null }
    fun showBanner(msg: String) { _statusBanner.value = msg }

    fun decodeChecklist(raw: String): List<ChecklistItemDto> =
        runCatching { json.decodeFromString<List<ChecklistItemDto>>(raw) }.getOrDefault(emptyList())

    fun decodeAttachments(raw: String): List<AttachmentDto> =
        runCatching { json.decodeFromString<List<AttachmentDto>>(raw) }.getOrDefault(emptyList())

    fun decryptNoteBody(note: NoteEntity): String {
        if (!note.isLocked) return note.richBodyJson
        return runCatching { biometricManager.decryptNotePayload(note.richBodyJson) }
            .getOrDefault(note.richBodyJson)
    }

    fun saveNote(
        id: String?,
        title: String,
        body: String,
        checklist: List<ChecklistItemDto>,
        attachments: List<AttachmentDto>,
        colorToken: String,
        labelsCsv: String,
        isLocked: Boolean,
        isPinned: Boolean
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val noteId = id ?: UUID.randomUUID().toString()
            val storedBody = if (isLocked) {
                runCatching { biometricManager.encryptNotePayload(body) }.getOrDefault(body)
            } else {
                body
            }
            val sortedChecklist = checklist.sortedBy { it.checked }
            val entity = NoteEntity(
                id = noteId,
                title = title.ifBlank { "Untitled Note" },
                richBodyJson = storedBody,
                plainTextPreview = if (isLocked) "Protected private note" else body.take(240),
                checklistJson = json.encodeToString(sortedChecklist),
                attachmentsJson = json.encodeToString(attachments),
                labelsCsv = labelsCsv,
                colorToken = colorToken,
                isPinned = isPinned,
                isLocked = isLocked,
                updatedAt = System.currentTimeMillis(),
                syncDirty = true
            )
            dao.upsertNote(entity)
            dao.upsertFts(
                WorkspaceFtsEntity(
                    itemId = noteId,
                    itemType = "NOTE",
                    title = entity.title,
                    bodyOrOcrText = if (isLocked) "" else body,
                    tagsJoined = labelsCsv
                )
            )
            driveSyncManager.markPending()
        }
    }

    fun toggleChecklistOnCard(note: NoteEntity, itemId: String) {
        val list = decodeChecklist(note.checklistJson).map {
            if (it.id == itemId) it.copy(checked = !it.checked) else it
        }.sortedBy { it.checked }
        viewModelScope.launch(Dispatchers.IO) {
            dao.upsertNote(
                note.copy(
                    checklistJson = json.encodeToString(list),
                    updatedAt = System.currentTimeMillis(),
                    syncDirty = true
                )
            )
            driveSyncManager.markPending()
        }
    }

    fun toggleNotePin(note: NoteEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.upsertNote(note.copy(isPinned = !note.isPinned, updatedAt = System.currentTimeMillis()))
        }
    }

    fun moveNoteToTrash(note: NoteEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.upsertNote(note.copy(trashedAt = System.currentTimeMillis()))
            _statusBanner.value = "Moved note to Trash"
        }
    }

    fun restoreNote(note: NoteEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.upsertNote(note.copy(trashedAt = null))
        }
    }

    fun deleteNoteForever(note: NoteEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteNoteById(note.id)
        }
    }

    fun moveDocToTrash(doc: DocumentEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.upsertDocument(doc.copy(trashedAt = System.currentTimeMillis()))
            _statusBanner.value = "Moved document to Trash"
        }
    }

    fun restoreDoc(doc: DocumentEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.upsertDocument(doc.copy(trashedAt = null))
        }
    }

    fun deleteDocForever(doc: DocumentEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            File(ctx.filesDir, doc.localRelativePath).delete()
            dao.deleteDocumentById(doc.id)
        }
    }

    fun createFolder(name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.upsertFolder(
                FolderEntity(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun copyUriToVaultFile(uri: Uri, fallbackName: String): File {
        val displayName = resolveDisplayName(uri) ?: fallbackName
        val safeName = "${System.currentTimeMillis()}_${displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")}"
        val outFile = File(vaultDir, safeName)
        ctx.contentResolver.openInputStream(uri)?.use { input ->
            outFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        return outFile
    }

    private fun resolveDisplayName(uri: Uri): String? {
        ctx.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment
    }

    fun importFilesFromUris(uris: List<Uri>) {
        viewModelScope.launch(Dispatchers.IO) {
            for (uri in uris) {
                val mime = ctx.contentResolver.getType(uri) ?: ""
                val name = resolveDisplayName(uri) ?: "Imported_File"
                val localFile = copyUriToVaultFile(uri, name)
                if (mime.contains("pdf") || name.endsWith(".pdf", ignoreCase = true)) {
                    val (pages, ocr) = runCatching {
                        PdfToolkitEngines.inspectPageCountAndText(localFile)
                    }.getOrDefault(1 to "")
                    saveGeneratedFileAsDocument(
                        title = name.substringBeforeLast("."),
                        file = localFile,
                        mimeType = "application/pdf",
                        pageCount = pages,
                        ocrText = ocr,
                        labelsCsv = "Imported"
                    )
                } else {
                    val att = AttachmentDto(
                        id = UUID.randomUUID().toString(),
                        type = "image",
                        name = name,
                        relativePath = "vault/${localFile.name}",
                        sizeBytes = localFile.length()
                    )
                    saveNote(
                        id = null,
                        title = name.substringBeforeLast("."),
                        body = "Imported image attachment.",
                        checklist = emptyList(),
                        attachments = listOf(att),
                        colorToken = "aqua",
                        labelsCsv = "Imported",
                        isLocked = false,
                        isPinned = false
                    )
                }
            }
            _statusBanner.value = "Imported ${uris.size} file(s) to Workspace"
        }
    }

    suspend fun saveGeneratedFileAsDocument(
        title: String,
        file: File,
        mimeType: String = "application/pdf",
        pageCount: Int = 1,
        ocrText: String = "",
        labelsCsv: String = "PDF Tools",
        linkedNoteId: String? = null
    ): DocumentEntity = withContext(Dispatchers.IO) {
        val doc = DocumentEntity(
            id = UUID.randomUUID().toString(),
            title = title,
            fileName = file.name,
            localRelativePath = "vault/${file.name}",
            mimeType = mimeType,
            pageCount = pageCount,
            sizeBytes = file.length(),
            ocrText = ocrText,
            labelsCsv = labelsCsv,
            linkedNoteId = linkedNoteId,
            updatedAt = System.currentTimeMillis(),
            binaryDirty = true,
            syncDirty = true
        )
        dao.upsertDocument(doc)
        dao.upsertFts(
            WorkspaceFtsEntity(
                itemId = doc.id,
                itemType = "DOC",
                title = title,
                bodyOrOcrText = ocrText,
                tagsJoined = labelsCsv
            )
        )
        driveSyncManager.markPending()
        doc
    }

    fun handleScanResult(pdfUri: Uri?, imageUris: List<Uri>, attachToNoteId: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            val ocrBuilder = StringBuilder()
            for (imgUri in imageUris) {
                runCatching { SmartDocumentScanner.extractOcrText(ctx, imgUri) }
                    .onSuccess { ocrBuilder.append(it).append("\n") }
            }
            val ocrText = ocrBuilder.toString().trim()

            if (pdfUri != null) {
                val outPdf = copyUriToVaultFile(pdfUri, "Scan_${System.currentTimeMillis()}.pdf")
                val (pages, pdfText) = runCatching {
                    PdfToolkitEngines.inspectPageCountAndText(outPdf)
                }.getOrDefault(imageUris.size.coerceAtLeast(1) to "")
                val combinedOcr = (ocrText + " " + pdfText).trim()

                if (attachToNoteId != null) {
                    val existing = dao.getNoteById(attachToNoteId)
                    if (existing != null) {
                        val currentAtts = decodeAttachments(existing.attachmentsJson)
                        val newAtt = AttachmentDto(
                            id = UUID.randomUUID().toString(),
                            type = "pdf",
                            name = outPdf.name,
                            relativePath = "vault/${outPdf.name}",
                            sizeBytes = outPdf.length()
                        )
                        dao.upsertNote(
                            existing.copy(
                                attachmentsJson = json.encodeToString(currentAtts + newAtt),
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                    }
                }
                saveGeneratedFileAsDocument(
                    title = "Scanned Document",
                    file = outPdf,
                    pageCount = pages,
                    ocrText = combinedOcr,
                    labelsCsv = "Scans",
                    linkedNoteId = attachToNoteId
                )
                _statusBanner.value = "Scan saved as PDF (${pages} page(s))"
            } else if (imageUris.isNotEmpty()) {
                val imgFiles = imageUris.map { copyUriToVaultFile(it, "ScanPage.jpg") }
                val outPdf = File(vaultDir, "Scan_${System.currentTimeMillis()}.pdf")
                PdfToolkitEngines.imagesToPdf(imgFiles, "A4", outPdf)
                if (attachToNoteId != null) {
                    val existing = dao.getNoteById(attachToNoteId)
                    if (existing != null) {
                        val currentAtts = decodeAttachments(existing.attachmentsJson)
                        val newAtt = AttachmentDto(
                            id = UUID.randomUUID().toString(),
                            type = "pdf",
                            name = outPdf.name,
                            relativePath = "vault/${outPdf.name}",
                            sizeBytes = outPdf.length()
                        )
                        dao.upsertNote(
                            existing.copy(
                                attachmentsJson = json.encodeToString(currentAtts + newAtt),
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                    }
                }
                saveGeneratedFileAsDocument(
                    title = "Scanned Document",
                    file = outPdf,
                    pageCount = imgFiles.size,
                    ocrText = ocrText,
                    labelsCsv = "Scans",
                    linkedNoteId = attachToNoteId
                )
                _statusBanner.value = "Scan saved (${imgFiles.size} page(s))"
            }
        }
    }

    fun exportDraftToPdfAndShare(
        context: Context,
        noteId: String,
        title: String,
        body: String,
        checklist: List<ChecklistItemDto>,
        attachments: List<AttachmentDto>
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val imageFiles = attachments
                .filter { it.type == "image" || it.type == "sketch" }
                .map { File(ctx.filesDir, it.relativePath) }
            val safeTitle = title.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "Note" }
            val outPdf = File(vaultDir, "${safeTitle}_${System.currentTimeMillis()}.pdf")
            PdfToolkitEngines.exportNoteToA4Pdf(title, body, checklist, imageFiles, outPdf)
            val (pages, _) = runCatching { PdfToolkitEngines.inspectPageCountAndText(outPdf) }.getOrDefault(1 to "")
            saveGeneratedFileAsDocument(
                title = "${title.ifBlank { "Note" }} (PDF)",
                file = outPdf,
                pageCount = pages,
                ocrText = body,
                labelsCsv = "Notes",
                linkedNoteId = noteId
            )
            withContext(Dispatchers.Main) {
                shareFile(context, outPdf, "application/pdf")
            }
        }
    }

    fun exportNoteToPdfAndShare(context: Context, note: NoteEntity) {
        exportDraftToPdfAndShare(
            context = context,
            noteId = note.id,
            title = note.title,
            body = decryptNoteBody(note),
            checklist = decodeChecklist(note.checklistJson),
            attachments = decodeAttachments(note.attachmentsJson)
        )
    }

    fun getFileForDocument(doc: DocumentEntity): File = File(ctx.filesDir, doc.localRelativePath)

    fun getVaultFile(relativePath: String): File = File(ctx.filesDir, relativePath)

    fun createOutputVaultFile(fileName: String): File = File(vaultDir, fileName)

    fun shareFile(context: Context, file: File, mimeType: String) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share via"))
        }.onFailure {
            _statusBanner.value = "Share failed: ${it.localizedMessage}"
        }
    }

    fun openFileExternal(context: Context, file: File, mimeType: String) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Open with"))
        }.onFailure {
            shareFile(context, file, mimeType)
        }
    }

    fun triggerManualDriveSync() {
        val account = GoogleSignIn.getLastSignedInAccount(ctx)
        val email = account?.email
        if (email == null) {
            _statusBanner.value = "Sign in with Google Account in Settings to enable Drive sync."
            return
        }
        viewModelScope.launch {
            val lastSync = prefs.getLong("last_drive_sync", 0L)
            val service = driveSyncManager.buildDriveService(email)
            driveSyncManager.syncManually(service, lastSync)
                .onSuccess { syncedAt ->
                    prefs.edit().putLong("last_drive_sync", syncedAt).apply()
                    _statusBanner.value = "Manual Google Drive sync complete"
                }
                .onFailure {
                    _statusBanner.value = "Drive sync requires valid OAuth client in GCP: ${it.localizedMessage}"
                }
        }
    }
}
