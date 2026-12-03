package com.infogiant.notemanager.ui.workspace

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.infogiant.notemanager.data.local.DocumentEntity
import com.infogiant.notemanager.data.local.FolderEntity
import com.infogiant.notemanager.data.local.NoteEntity
import com.infogiant.notemanager.data.sync.SyncState
import com.infogiant.notemanager.ui.WorkspaceViewModel
import com.infogiant.notemanager.ui.pdf.PdfToolId
import com.infogiant.notemanager.ui.theme.notePastelBackground

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceScreen(
    vm: WorkspaceViewModel,
    onOpenNote: (NoteEntity, Boolean) -> Unit,
    onCreateNote: () -> Unit,
    onOpenPdf: (DocumentEntity, PdfToolId) -> Unit,
    onOpenPdfToolsHub: () -> Unit,
    onLaunchScanner: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val notes by vm.allNotes.collectAsState()
    val docs by vm.allDocuments.collectAsState()
    val folders by vm.allFolders.collectAsState()
    val searchQuery by vm.searchQuery.collectAsState()
    val selectedFilter by vm.selectedFilter.collectAsState()
    val isGridView by vm.isGridView.collectAsState()
    val unlockedIds by vm.unlockedNoteIds.collectAsState()
    val darkMode by vm.darkMode.collectAsState()
    val syncState by vm.syncState.collectAsState()

    var fabExpanded by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) vm.importFilesFromUris(uris)
    }

    val filters = listOf("All", "Notes", "PDFs & Scans", "Folders", "Locked", "Trash", "Work", "Study", "Travel")

    val q = searchQuery.trim().lowercase()

    val visibleNotes = remember(notes, selectedFilter, q) {
        notes.filter { n ->
            if (selectedFilter == "Trash") return@filter n.trashedAt != null
            if (n.trashedAt != null || n.isArchived) return@filter false
            val matchesFilter = when (selectedFilter) {
                "All", "Notes" -> true
                "Locked" -> n.isLocked
                "PDFs & Scans", "Folders" -> false
                else -> n.labelsCsv.contains(selectedFilter, ignoreCase = true)
            }
            if (!matchesFilter) return@filter false
            if (q.isEmpty()) return@filter true
            n.title.lowercase().contains(q) ||
                (!n.isLocked && n.plainTextPreview.lowercase().contains(q)) ||
                n.labelsCsv.lowercase().contains(q)
        }
    }

    val visibleDocs = remember(docs, selectedFilter, q) {
        docs.filter { d ->
            if (selectedFilter == "Trash") return@filter d.trashedAt != null
            if (d.trashedAt != null || d.isArchived) return@filter false
            val matchesFilter = when (selectedFilter) {
                "All", "PDFs & Scans" -> true
                "Locked" -> d.isLocked
                "Notes", "Folders" -> false
                else -> d.labelsCsv.contains(selectedFilter, ignoreCase = true)
            }
            if (!matchesFilter) return@filter false
            if (q.isEmpty()) return@filter true
            d.title.lowercase().contains(q) ||
                d.fileName.lowercase().contains(q) ||
                d.ocrText.lowercase().contains(q) ||
                d.labelsCsv.lowercase().contains(q)
        }
    }

    val visibleFolders = remember(folders, selectedFilter, q) {
        folders.filter { f ->
            if (selectedFilter == "Trash") return@filter f.trashedAt != null
            if (f.trashedAt != null) return@filter false
            val matches = selectedFilter == "All" || selectedFilter == "Folders"
            matches && (q.isEmpty() || f.name.lowercase().contains(q))
        }
    }

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { vm.setSearchQuery(it) },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Search Workspace...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { vm.setSearchQuery("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp)
                )
                IconButton(onClick = { vm.toggleGridView() }) {
                    Icon(
                        if (isGridView) Icons.Rounded.ViewAgenda else Icons.Rounded.GridView,
                        contentDescription = "Toggle Grid/List"
                    )
                }
                IconButton(onClick = { vm.triggerManualDriveSync() }) {
                    Icon(
                        imageVector = when (syncState) {
                            SyncState.SYNCING -> Icons.Rounded.Sync
                            SyncState.ERROR -> Icons.Rounded.SyncProblem
                            SyncState.PENDING -> Icons.Rounded.CloudUpload
                            else -> Icons.Rounded.CloudDone
                        },
                        contentDescription = "Manual Google Drive Sync"
                    )
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Rounded.AccountCircle, contentDescription = "Settings")
                }
            }
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (fabExpanded) {
                    ElevatedCard(shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.padding(6.dp)) {
                            DropdownMenuItem(
                                text = { Text("New Note") },
                                leadingIcon = { Icon(Icons.Rounded.EditNote, null) },
                                onClick = { fabExpanded = false; onCreateNote() }
                            )
                            DropdownMenuItem(
                                text = { Text("Scan Document") },
                                leadingIcon = { Icon(Icons.Rounded.DocumentScanner, null) },
                                onClick = { fabExpanded = false; onLaunchScanner() }
                            )
                            DropdownMenuItem(
                                text = { Text("Import PDF / Image") },
                                leadingIcon = { Icon(Icons.Rounded.UploadFile, null) },
                                onClick = {
                                    fabExpanded = false
                                    importLauncher.launch(arrayOf("application/pdf", "image/*"))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("New Folder") },
                                leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                                onClick = {
                                    fabExpanded = false
                                    showNewFolderDialog = true
                                }
                            )
                        }
                    }
                }
                ExtendedFloatingActionButton(
                    onClick = { fabExpanded = !fabExpanded },
                    icon = { Icon(if (fabExpanded) Icons.Rounded.Close else Icons.Rounded.Add, null) },
                    text = { Text("New") }
                )
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = true,
                    onClick = {},
                    icon = { Icon(Icons.Rounded.Folder, null) },
                    label = { Text("Workspace") }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = onOpenPdfToolsHub,
                    icon = { Icon(Icons.Rounded.PictureAsPdf, null) },
                    label = { Text("PDF Tools") }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = onLaunchScanner,
                    icon = { Icon(Icons.Rounded.DocumentScanner, null) },
                    label = { Text("Scanner") }
                )
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filters) { chip ->
                    FilterChip(
                        selected = selectedFilter == chip,
                        onClick = { vm.setFilter(chip) },
                        label = { Text(chip) }
                    )
                }
            }

            if (visibleNotes.isEmpty() && visibleDocs.isEmpty() && visibleFolders.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "No items yet — tap + New to create a note, scan, or import a PDF.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp)
                    )
                }
            } else if (isGridView) {
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Adaptive(minSize = 165.dp),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 92.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalItemSpacing = 12.dp,
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(visibleFolders, key = { "f_${it.id}" }) { folder ->
                        FolderCard(folder)
                    }
                    items(visibleNotes, key = { "n_${it.id}" }) { note ->
                        val unlocked = unlockedIds.contains(note.id)
                        NoteCard(
                            note = note,
                            unlocked = unlocked,
                            darkMode = darkMode,
                            isTrashView = selectedFilter == "Trash",
                            vm = vm,
                            onClick = { onOpenNote(note, unlocked) }
                        )
                    }
                    items(visibleDocs, key = { "d_${it.id}" }) { doc ->
                        PdfDocumentCard(
                            doc = doc,
                            isTrashView = selectedFilter == "Trash",
                            onOpenReader = { onOpenPdf(doc, PdfToolId.READER) },
                            onAction = { tool -> onOpenPdf(doc, tool) },
                            onShare = { vm.shareFile(context, vm.getFileForDocument(doc), doc.mimeType) },
                            onTrash = { vm.moveDocToTrash(doc) },
                            onRestore = { vm.restoreDoc(doc) },
                            onDeleteForever = { vm.deleteDocForever(doc) }
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 92.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(visibleFolders, key = { "f_${it.id}" }) { folder ->
                        FolderCard(folder)
                    }
                    items(visibleNotes, key = { "n_${it.id}" }) { note ->
                        val unlocked = unlockedIds.contains(note.id)
                        NoteCard(
                            note = note,
                            unlocked = unlocked,
                            darkMode = darkMode,
                            isTrashView = selectedFilter == "Trash",
                            vm = vm,
                            onClick = { onOpenNote(note, unlocked) }
                        )
                    }
                    items(visibleDocs, key = { "d_${it.id}" }) { doc ->
                        PdfDocumentCard(
                            doc = doc,
                            isTrashView = selectedFilter == "Trash",
                            onOpenReader = { onOpenPdf(doc, PdfToolId.READER) },
                            onAction = { tool -> onOpenPdf(doc, tool) },
                            onShare = { vm.shareFile(context, vm.getFileForDocument(doc), doc.mimeType) },
                            onTrash = { vm.moveDocToTrash(doc) },
                            onRestore = { vm.restoreDoc(doc) },
                            onDeleteForever = { vm.deleteDocForever(doc) }
                        )
                    }
                }
            }
        }
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("New Folder") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    placeholder = { Text("Folder name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newFolderName.isNotBlank()) {
                        vm.createFolder(newFolderName.trim())
                        newFolderName = ""
                    }
                    showNewFolderDialog = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun FolderCard(folder: FolderEntity) {
    ElevatedCard(shape = RoundedCornerShape(18.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(folder.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun NoteCard(
    note: NoteEntity,
    unlocked: Boolean,
    darkMode: Boolean,
    isTrashView: Boolean,
    vm: WorkspaceViewModel,
    onClick: () -> Unit
) {
    val bg = notePastelBackground(note.colorToken, darkMode)
    val checklist = remember(note.checklistJson) { vm.decodeChecklist(note.checklistJson) }
    val hidden = note.isLocked && !unlocked

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = bg)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    note.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (note.isLocked) {
                    Icon(Icons.Rounded.Lock, contentDescription = "Locked", modifier = Modifier.size(16.dp))
                } else if (note.isPinned) {
                    Icon(Icons.Rounded.PushPin, contentDescription = "Pinned", modifier = Modifier.size(16.dp))
                }
            }

            if (hidden) {
                Text(
                    "Locked private note — tap to unlock with fingerprint or PIN",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                if (note.plainTextPreview.isNotBlank()) {
                    Text(
                        note.plainTextPreview,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                checklist.take(4).forEach { item ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { vm.toggleChecklistOnCard(note, item.id) }
                    ) {
                        Icon(
                            if (item.checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            item.text,
                            style = MaterialTheme.typography.bodySmall.copy(
                                textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (note.labelsCsv.isNotBlank()) "#${note.labelsCsv}" else "Note",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row {
                    if (isTrashView) {
                        IconButton(onClick = { vm.restoreNote(note) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Restore, contentDescription = "Restore", modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { vm.deleteNoteForever(note) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = "Delete", modifier = Modifier.size(16.dp))
                        }
                    } else {
                        IconButton(onClick = { vm.toggleNotePin(note) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.PushPin, contentDescription = "Pin", modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { vm.moveNoteToTrash(note) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Trash", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfDocumentCard(
    doc: DocumentEntity,
    isTrashView: Boolean,
    onOpenReader: () -> Unit,
    onAction: (PdfToolId) -> Unit,
    onShare: () -> Unit,
    onTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val sizeKb = (doc.sizeBytes / 1024L).coerceAtLeast(1L)
    val sizeText = if (sizeKb >= 1024) String.format("%.1f MB", sizeKb / 1024f) else "${sizeKb} KB"

    ElevatedCard(onClick = onOpenReader, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(width = 40.dp, height = 46.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFE11D48)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("PDF", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        doc.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${doc.pageCount} Pages · $sizeText",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isTrashView) {
                    IconButton(onClick = onRestore, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.Restore, contentDescription = "Restore", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDeleteForever, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = "Delete", modifier = Modifier.size(18.dp))
                    }
                } else {
                    IconButton(onClick = onShare, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share", modifier = Modifier.size(18.dp))
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "More", modifier = Modifier.size(18.dp))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text("Open Reader") }, onClick = { menuOpen = false; onAction(PdfToolId.READER) })
                            DropdownMenuItem(text = { Text("Compress Target KB") }, onClick = { menuOpen = false; onAction(PdfToolId.COMPRESS) })
                            DropdownMenuItem(text = { Text("Sign & Stamp") }, onClick = { menuOpen = false; onAction(PdfToolId.SIGN_STAMP) })
                            DropdownMenuItem(text = { Text("Convert to Excel (CSV)") }, onClick = { menuOpen = false; onAction(PdfToolId.PDF_TO_EXCEL) })
                            DropdownMenuItem(text = { Text("Move to Trash") }, onClick = { menuOpen = false; onTrash() })
                        }
                    }
                }
            }
        }
    }
}
