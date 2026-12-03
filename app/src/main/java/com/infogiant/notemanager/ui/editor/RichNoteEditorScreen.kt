package com.infogiant.notemanager.ui.editor

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.infogiant.notemanager.data.local.AttachmentDto
import com.infogiant.notemanager.data.local.ChecklistItemDto
import com.infogiant.notemanager.data.local.DocumentEntity
import com.infogiant.notemanager.data.local.NoteEntity
import com.infogiant.notemanager.ui.WorkspaceViewModel
import com.infogiant.notemanager.ui.theme.notePastelBackground
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RichNoteEditorScreen(
    vm: WorkspaceViewModel,
    existingNote: NoteEntity?,
    activity: FragmentActivity,
    onBack: () -> Unit,
    onScanInsideNote: (String) -> Unit,
    onOpenAttachedPdf: (DocumentEntity) -> Unit
) {
    val context = LocalContext.current
    val darkMode by vm.darkMode.collectAsState()
    val biometricEnabled by vm.biometricEnabled.collectAsState()
    val allNotes by vm.allNotes.collectAsState()

    val noteId = remember(existingNote) { existingNote?.id ?: UUID.randomUUID().toString() }
    val liveNote = remember(allNotes, noteId) { allNotes.find { it.id == noteId } }

    var title by remember(existingNote) { mutableStateOf(existingNote?.title ?: "") }
    var body by remember(existingNote) {
        mutableStateOf(if (existingNote != null) vm.decryptNoteBody(existingNote) else "")
    }
    var checklist by remember(existingNote) {
        mutableStateOf(
            if (existingNote != null) vm.decodeChecklist(existingNote.checklistJson) else emptyList()
        )
    }
    var attachments by remember(existingNote) {
        mutableStateOf(
            if (existingNote != null) vm.decodeAttachments(existingNote.attachmentsJson) else emptyList()
        )
    }
    LaunchedEffect(liveNote?.attachmentsJson) {
        val dbAtts = liveNote?.let { vm.decodeAttachments(it.attachmentsJson) }.orEmpty()
        if (dbAtts.size > attachments.size) {
            attachments = dbAtts
        }
    }
    var colorToken by remember(existingNote) { mutableStateOf(existingNote?.colorToken ?: "sky") }
    var labelsCsv by remember(existingNote) { mutableStateOf(existingNote?.labelsCsv ?: "Work") }
    var isLocked by remember(existingNote) { mutableStateOf(existingNote?.isLocked ?: false) }
    var isPinned by remember(existingNote) { mutableStateOf(existingNote?.isPinned ?: false) }

    val undoStack = remember { mutableStateListOf<String>() }
    val redoStack = remember { mutableStateListOf<String>() }

    var newCheckText by remember { mutableStateOf("") }
    var showColorBar by remember { mutableStateOf(false) }
    var showSketchDialog by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val localFile = vm.copyUriToVaultFile(uri, "NoteImage.jpg")
        attachments = attachments + AttachmentDto(
            id = UUID.randomUUID().toString(),
            type = "image",
            name = localFile.name,
            relativePath = "vault/${localFile.name}",
            sizeBytes = localFile.length()
        )
    }

    fun persistNote() {
        vm.saveNote(
            id = noteId,
            title = title,
            body = body,
            checklist = checklist,
            attachments = attachments,
            colorToken = colorToken,
            labelsCsv = labelsCsv,
            isLocked = isLocked,
            isPinned = isPinned
        )
    }

    fun updateBodyWithHistory(newText: String) {
        if (newText != body) {
            undoStack.add(body)
            redoStack.clear()
            body = newText
        }
    }

    BackHandler {
        persistNote()
        onBack()
    }

    val pastelBg = notePastelBackground(colorToken, darkMode)
    val paletteTokens = listOf("default", "sky", "rose", "butter", "mint", "lavender", "peach", "sand", "aqua")

    Scaffold(
        containerColor = pastelBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                navigationIcon = {
                    IconButton(onClick = { persistNote(); onBack() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Save & Back")
                    }
                },
                title = { Text("Note", style = MaterialTheme.typography.titleMedium) },
                actions = {
                    IconButton(onClick = { isPinned = !isPinned }) {
                        Icon(Icons.Rounded.PushPin, contentDescription = "Pin")
                    }
                    IconButton(onClick = {
                        if (!isLocked && biometricEnabled) {
                            vm.biometricManager.authenticate(
                                activity = activity,
                                title = "Lock Private Note",
                                onSuccess = { isLocked = true },
                                onError = { msg -> vm.showBanner(msg) }
                            )
                        } else {
                            isLocked = !isLocked
                        }
                    }) {
                        Icon(
                            if (isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = "Toggle Biometric Lock"
                        )
                    }
                    IconButton(onClick = {
                        persistNote()
                        onScanInsideNote(noteId)
                    }) {
                        Icon(Icons.Rounded.DocumentScanner, contentDescription = "Scan into Note")
                    }
                    IconButton(onClick = {
                        persistNote()
                        vm.exportDraftToPdfAndShare(
                            context = context,
                            noteId = noteId,
                            title = title.ifBlank { "Note" },
                            body = body,
                            checklist = checklist,
                            attachments = attachments
                        )
                    }) {
                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = "Export Note to PDF")
                    }
                    TextButton(onClick = { persistNote(); vm.showBanner("Note saved"); onBack() }) {
                        Text("Save")
                    }
                }
            )
        },
        bottomBar = {
            BottomAppBar(containerColor = Color.Black.copy(alpha = 0.05f)) {
                IconButton(onClick = { updateBodyWithHistory(body + "\n# Heading") }) {
                    Icon(Icons.Rounded.Title, "Heading")
                }
                IconButton(onClick = { updateBodyWithHistory(body + "**bold**") }) {
                    Icon(Icons.Rounded.FormatBold, "Bold")
                }
                IconButton(onClick = { updateBodyWithHistory(body + "*italic*") }) {
                    Icon(Icons.Rounded.FormatItalic, "Italic")
                }
                IconButton(onClick = { updateBodyWithHistory(body + "\n• ") }) {
                    Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, "Bullet List")
                }
                IconButton(onClick = {
                    if (undoStack.isNotEmpty()) {
                        redoStack.add(body)
                        body = undoStack.removeAt(undoStack.lastIndex)
                    }
                }) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, "Undo")
                }
                IconButton(onClick = {
                    if (redoStack.isNotEmpty()) {
                        undoStack.add(body)
                        body = redoStack.removeAt(redoStack.lastIndex)
                    }
                }) {
                    Icon(Icons.AutoMirrored.Rounded.Redo, "Redo")
                }
                IconButton(onClick = { imagePicker.launch("image/*") }) {
                    Icon(Icons.Rounded.Image, "Attach Image")
                }
                IconButton(onClick = { showSketchDialog = true }) {
                    Icon(Icons.Rounded.Draw, "Freehand Sketch")
                }
                IconButton(onClick = { showColorBar = !showColorBar }) {
                    Icon(Icons.Rounded.Palette, "Pastel Color")
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (showColorBar) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(paletteTokens) { token ->
                        val c = notePastelBackground(token, darkMode)
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(c)
                                .border(
                                    width = if (token == colorToken) 2.5.dp else 1.dp,
                                    color = if (token == colorToken) MaterialTheme.colorScheme.primary else Color.Gray,
                                    shape = CircleShape
                                )
                                .clickable { colorToken = token }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = { Text("Note Title") },
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.headlineSmall
            )

            OutlinedTextField(
                value = body,
                onValueChange = { updateBodyWithHistory(it) },
                placeholder = { Text("Write private notes, checklists, or attach scans...") },
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 160.dp)
            )

            // Interactive Checklist Section
            Text("Checklist", style = MaterialTheme.typography.labelLarge)
            checklist.sortedBy { it.checked }.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = item.checked,
                        onCheckedChange = { checked ->
                            checklist = checklist.map {
                                if (it.id == item.id) it.copy(checked = checked) else it
                            }.sortedBy { it.checked }
                        }
                    )
                    Text(
                        item.text,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None
                        )
                    )
                    IconButton(onClick = { checklist = checklist.filterNot { it.id == item.id } }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Remove")
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = newCheckText,
                    onValueChange = { newCheckText = it },
                    placeholder = { Text("Add checklist item") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(onClick = {
                    if (newCheckText.isNotBlank()) {
                        checklist = (checklist + ChecklistItemDto(UUID.randomUUID().toString(), newCheckText.trim(), false))
                            .sortedBy { it.checked }
                        newCheckText = ""
                    }
                }) { Text("Add") }
            }

            // Label selector
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("Work", "Study", "Travel", "IDs & Forms")) { lbl ->
                    FilterChip(
                        selected = labelsCsv.equals(lbl, ignoreCase = true),
                        onClick = { labelsCsv = lbl },
                        label = { Text("#$lbl") }
                    )
                }
            }

            // Attachments list
            if (attachments.isNotEmpty()) {
                Text("Attachments (${attachments.size})", style = MaterialTheme.typography.labelLarge)
                attachments.forEach { att ->
                    ElevatedCard(
                        onClick = {
                            val file = vm.getVaultFile(att.relativePath)
                            if (att.type == "pdf") {
                                onOpenAttachedPdf(
                                    DocumentEntity(
                                        id = att.id,
                                        title = att.name,
                                        fileName = att.name,
                                        localRelativePath = att.relativePath,
                                        sizeBytes = att.sizeBytes
                                    )
                                )
                            } else {
                                vm.openFileExternal(context, file, "image/*")
                            }
                        },
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    if (att.type == "pdf") Icons.Rounded.PictureAsPdf else Icons.Rounded.Image,
                                    contentDescription = null
                                )
                                Text(att.name, style = MaterialTheme.typography.bodySmall)
                            }
                            IconButton(onClick = { attachments = attachments.filterNot { it.id == att.id } }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSketchDialog) {
        val strokes = remember { mutableStateListOf<List<Offset>>() }
        val activeStroke = remember { mutableStateListOf<Offset>() }
        var canvasSize by remember { mutableStateOf(IntSize(720, 440)) }

        AlertDialog(
            onDismissRequest = { showSketchDialog = false },
            title = { Text("Freehand Sketch") },
            text = {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .background(Color.White, RoundedCornerShape(12.dp))
                        .border(1.dp, Color.LightGray, RoundedCornerShape(12.dp))
                        .onSizeChanged { if (it.width > 0 && it.height > 0) canvasSize = it }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { pos -> activeStroke.clear(); activeStroke.add(pos) },
                                onDrag = { change, _ -> activeStroke.add(change.position) },
                                onDragEnd = {
                                    if (activeStroke.isNotEmpty()) strokes.add(activeStroke.toList())
                                    activeStroke.clear()
                                }
                            )
                        }
                ) {
                    fun drawPts(pts: List<Offset>) {
                        if (pts.size < 2) return
                        val path = Path().apply {
                            moveTo(pts.first().x, pts.first().y)
                            pts.drop(1).forEach { lineTo(it.x, it.y) }
                        }
                        drawPath(path, Color(0xFF0F172A), style = Stroke(width = 6f, cap = StrokeCap.Round))
                    }
                    strokes.forEach { drawPts(it) }
                    drawPts(activeStroke)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val outFile = vm.createOutputVaultFile("Sketch_${System.currentTimeMillis()}.png")
                    val bmpW = 720
                    val bmpH = 440
                    val sx = bmpW.toFloat() / canvasSize.width.coerceAtLeast(1)
                    val sy = bmpH.toFloat() / canvasSize.height.coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                    val canvas = android.graphics.Canvas(bmp)
                    canvas.drawColor(android.graphics.Color.WHITE)
                    val paint = android.graphics.Paint().apply {
                        color = android.graphics.Color.BLACK
                        strokeWidth = 6f
                        style = android.graphics.Paint.Style.STROKE
                        strokeCap = android.graphics.Paint.Cap.ROUND
                    }
                    strokes.forEach { pts ->
                        for (i in 1 until pts.size) {
                            canvas.drawLine(pts[i - 1].x * sx, pts[i - 1].y * sy, pts[i].x * sx, pts[i].y * sy, paint)
                        }
                    }
                    outFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bmp.recycle()
                    attachments = attachments + AttachmentDto(
                        id = UUID.randomUUID().toString(),
                        type = "sketch",
                        name = outFile.name,
                        relativePath = "vault/${outFile.name}",
                        sizeBytes = outFile.length()
                    )
                    showSketchDialog = false
                }) { Text("Attach Sketch") }
            },
            dismissButton = {
                TextButton(onClick = { showSketchDialog = false }) { Text("Cancel") }
            }
        )
    }
}
