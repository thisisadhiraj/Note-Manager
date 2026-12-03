package com.infogiant.notemanager.ui.pdf

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.infogiant.notemanager.data.local.DocumentEntity
import com.infogiant.notemanager.data.local.NoteEntity
import com.infogiant.notemanager.pdf.PageEditSpec
import com.infogiant.notemanager.pdf.PdfToolkitEngines
import com.infogiant.notemanager.pdf.TargetSizePdfCompressor
import com.infogiant.notemanager.ui.WorkspaceViewModel
import kotlinx.coroutines.launch
import java.io.File

enum class PdfToolId(val title: String, val subtitle: String) {
    READER("PDF Reader & Annotator", "Render pages, zoom & Clip to Note"),
    MERGE("Merge / Combine PDFs", "Combine 2+ PDF files into one"),
    SPLIT("Split, Reorder & Rotate", "Extract or rotate PDF pages"),
    COMPRESS("Target-Size Compressor", "Hit exact limits like Under 200 KB"),
    IMAGE_PDF("Image <-> PDF Converter", "Batch images to PDF or PDF to JPG"),
    PDF_TO_EXCEL("PDF to Excel (CSV)", "Extract text & tables to CSV spreadsheet"),
    EDIT_TEXT("Edit PDF Text", "Overlay matched font text onto pages"),
    SIGN_STAMP("Sign & Stamp PDF", "Draw signature & flatten onto PDF"),
    PROTECT_UNLOCK("AES-256 Lock & Unlock", "Encrypt or strip restrictions"),
    EXAM_RESIZER("Exam Photo & Sig Resizer", "Exact WxH px & 20-50 KB limits"),
    ID_CARD_A4("ID Card Front + Back A4", "Align both sides on one 300 DPI sheet"),
    SCANNER("Smart Document Scanner", "Natural-tone ML Kit crop & OCR")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfToolsHubScreen(
    vm: WorkspaceViewModel,
    initialTool: PdfToolId?,
    initialDoc: DocumentEntity?,
    onBack: () -> Unit,
    onLaunchScanner: () -> Unit,
    onOpenClippedNote: (NoteEntity) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val docs by vm.allDocuments.collectAsState()
    val activeDocs = remember(docs) { docs.filter { it.trashedAt == null } }

    var activeTool by remember(initialTool) { mutableStateOf(initialTool) }
    var selectedDoc by remember(initialDoc, activeDocs) {
        mutableStateOf(initialDoc ?: activeDocs.firstOrNull())
    }
    var customPickedFile by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(false) }
    var resultMessage by remember { mutableStateOf<String?>(null) }
    var lastOutputFile by remember { mutableStateOf<File?>(null) }
    var lastOutputMime by remember { mutableStateOf("application/pdf") }

    val singlePdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        customPickedFile = vm.copyUriToVaultFile(uri, "Picked.pdf")
        resultMessage = "Loaded: ${customPickedFile?.name}"
    }

    fun activeInputFile(): File? = customPickedFile ?: selectedDoc?.let { vm.getFileForDocument(it) }

    BackHandler {
        if (activeTool != null) {
            activeTool = null
            resultMessage = null
            lastOutputFile = null
        } else {
            onBack()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = {
                        if (activeTool != null) {
                            activeTool = null
                            resultMessage = null
                            lastOutputFile = null
                        } else {
                            onBack()
                        }
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text(activeTool?.title ?: "All-in-One PDF Toolkit") }
            )
        }
    ) { padding ->
        if (activeTool == null) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(165.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(padding).fillMaxSize()
            ) {
                items(PdfToolId.entries) { tool ->
                    ElevatedCard(
                        onClick = {
                            if (tool == PdfToolId.SCANNER) {
                                onLaunchScanner()
                            } else {
                                activeTool = tool
                                resultMessage = null
                                lastOutputFile = null
                            }
                        },
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(tool.title, style = MaterialTheme.typography.titleSmall)
                            Text(
                                tool.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Source PDF Selector for single-PDF tools
                if (activeTool in listOf(
                        PdfToolId.READER,
                        PdfToolId.SPLIT,
                        PdfToolId.COMPRESS,
                        PdfToolId.PDF_TO_EXCEL,
                        PdfToolId.EDIT_TEXT,
                        PdfToolId.SIGN_STAMP,
                        PdfToolId.PROTECT_UNLOCK
                    )
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(onClick = { singlePdfPicker.launch(arrayOf("application/pdf")) }) {
                            Icon(Icons.Rounded.UploadFile, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pick PDF File")
                        }
                        Text(
                            activeInputFile()?.name ?: "No PDF selected",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (activeDocs.isNotEmpty()) {
                        var dropOpen by remember { mutableStateOf(false) }
                        Box {
                            TextButton(onClick = { dropOpen = true }) {
                                Text("Or choose Workspace PDF (${activeDocs.size})")
                            }
                            DropdownMenu(expanded = dropOpen, onDismissRequest = { dropOpen = false }) {
                                activeDocs.forEach { d ->
                                    DropdownMenuItem(
                                        text = { Text(d.title) },
                                        onClick = {
                                            selectedDoc = d
                                            customPickedFile = null
                                            dropOpen = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                if (busy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                when (activeTool) {
                    PdfToolId.READER -> {
                        val file = activeInputFile()
                        var pageIdx by remember(file) { mutableIntStateOf(0) }
                        var totalPages by remember(file) { mutableIntStateOf(1) }
                        var bmp by remember(file, pageIdx) { mutableStateOf<Bitmap?>(null) }
                        var clipText by remember { mutableStateOf(selectedDoc?.ocrText ?: "") }

                        LaunchedEffect(file, pageIdx) {
                            if (file != null && file.exists()) {
                                val (count, txt) = runCatching {
                                    PdfToolkitEngines.inspectPageCountAndText(file)
                                }.getOrDefault(1 to "")
                                totalPages = count
                                if (clipText.isBlank()) clipText = txt
                                bmp = PdfToolkitEngines.renderPdfPageBitmap(file, pageIdx)
                            }
                        }

                        bmp?.let { b ->
                            Image(
                                bitmap = b.asImageBitmap(),
                                contentDescription = "PDF Page",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 420.dp)
                                    .border(1.dp, Color.LightGray, RoundedCornerShape(12.dp))
                            )
                        }

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            OutlinedButton(onClick = { if (pageIdx > 0) pageIdx-- }) { Text("Prev") }
                            Text("Page ${pageIdx + 1} / $totalPages", modifier = Modifier.align(Alignment.CenterVertically))
                            OutlinedButton(onClick = { if (pageIdx + 1 < totalPages) pageIdx++ }) { Text("Next") }
                        }

                        OutlinedTextField(
                            value = clipText,
                            onValueChange = { clipText = it },
                            label = { Text("Clip Text to Note") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(onClick = {
                            vm.saveNote(
                                id = null,
                                title = "Clip: ${file?.name ?: "PDF"} (p.${pageIdx + 1})",
                                body = clipText,
                                checklist = emptyList(),
                                attachments = emptyList(),
                                colorToken = "sky",
                                labelsCsv = "Study",
                                isLocked = false,
                                isPinned = false
                            )
                            vm.showBanner("Clipped to Note!")
                        }) { Text("Clip to Note") }
                    }

                    PdfToolId.MERGE -> {
                        val multiPicker = rememberLauncherForActivityResult(
                            ActivityResultContracts.OpenMultipleDocuments()
                        ) { uris ->
                            if (uris.isNotEmpty()) {
                                val picked = uris.map { vm.copyUriToVaultFile(it, "MergePart.pdf") }
                                scope.launch {
                                    busy = true
                                    val out = vm.createOutputVaultFile("Merged_${System.currentTimeMillis()}.pdf")
                                    runCatching {
                                        PdfToolkitEngines.mergePdfs(picked, out)
                                        val (pages, ocr) = PdfToolkitEngines.inspectPageCountAndText(out)
                                        vm.saveGeneratedFileAsDocument("Merged Document", out, pageCount = pages, ocrText = ocr)
                                        lastOutputFile = out
                                        lastOutputMime = "application/pdf"
                                        resultMessage = "Merged ${picked.size} PDFs ($pages pages)"
                                    }.onFailure { resultMessage = "Merge failed: ${it.localizedMessage}" }
                                    busy = false
                                }
                            }
                        }

                        val selectedIds = remember { mutableStateListOf<String>() }
                        Text("Select 2+ Workspace PDFs or pick files from storage:")
                        activeDocs.forEach { d ->
                            val checked = selectedIds.contains(d.id)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = checked, onCheckedChange = {
                                    if (it) selectedIds.add(d.id) else selectedIds.remove(d.id)
                                })
                                Text("${d.title} (${d.pageCount}p)")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = selectedIds.size >= 2 && !busy,
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        val inputs = selectedIds.mapNotNull { id ->
                                            activeDocs.find { it.id == id }?.let { vm.getFileForDocument(it) }
                                        }
                                        val out = vm.createOutputVaultFile("Merged_${System.currentTimeMillis()}.pdf")
                                        runCatching {
                                            PdfToolkitEngines.mergePdfs(inputs, out)
                                            val (pages, ocr) = PdfToolkitEngines.inspectPageCountAndText(out)
                                            vm.saveGeneratedFileAsDocument("Merged Document", out, pageCount = pages, ocrText = ocr)
                                            lastOutputFile = out
                                            lastOutputMime = "application/pdf"
                                            resultMessage = "Merged ${inputs.size} PDFs ($pages pages)"
                                        }.onFailure { resultMessage = "Error: ${it.localizedMessage}" }
                                        busy = false
                                    }
                                }
                            ) { Text("Merge Selected (${selectedIds.size})") }
                            OutlinedButton(onClick = { multiPicker.launch(arrayOf("application/pdf")) }) {
                                Text("Pick & Merge Files")
                            }
                        }
                    }

                    PdfToolId.SPLIT -> {
                        val file = activeInputFile()
                        var pageSpecs by remember(file) { mutableStateOf<List<PageEditSpec>>(emptyList()) }
                        LaunchedEffect(file) {
                            if (file != null && file.exists()) {
                                val (count, _) = runCatching { PdfToolkitEngines.inspectPageCountAndText(file) }.getOrDefault(1 to "")
                                pageSpecs = (0 until count).map { PageEditSpec(it, 0) }
                            }
                        }
                        pageSpecs.forEachIndexed { idx, spec ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Page ${spec.sourceIndex + 1} (Rot: ${spec.rotationDeltaDeg}°)")
                                Row {
                                    IconButton(onClick = {
                                        pageSpecs = pageSpecs.toMutableList().also {
                                            it[idx] = spec.copy(rotationDeltaDeg = (spec.rotationDeltaDeg + 90) % 360)
                                        }
                                    }) { Icon(Icons.Rounded.RotateRight, "Rotate") }
                                    IconButton(onClick = {
                                        pageSpecs = pageSpecs.filterIndexed { i, _ -> i != idx }
                                    }) { Icon(Icons.Rounded.DeleteOutline, "Remove") }
                                }
                            }
                        }
                        Button(enabled = file != null && pageSpecs.isNotEmpty() && !busy, onClick = {
                            scope.launch {
                                busy = true
                                val out = vm.createOutputVaultFile("Split_${System.currentTimeMillis()}.pdf")
                                runCatching {
                                    PdfToolkitEngines.splitAndReorderPdf(file!!, pageSpecs, out)
                                    vm.saveGeneratedFileAsDocument("Split/Reordered PDF", out, pageCount = pageSpecs.size)
                                    lastOutputFile = out
                                    lastOutputMime = "application/pdf"
                                    resultMessage = "Saved ${pageSpecs.size} pages"
                                }.onFailure { resultMessage = "Error: ${it.localizedMessage}" }
                                busy = false
                            }
                        }) { Text("Save Reordered / Split PDF") }
                    }

                    PdfToolId.COMPRESS -> {
                        var targetKbText by remember { mutableStateOf("200") }
                        OutlinedTextField(
                            value = targetKbText,
                            onValueChange = { targetKbText = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Target Maximum Size (KB)") },
                            singleLine = true
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("100", "200", "500").forEach { preset ->
                                OutlinedButton(onClick = { targetKbText = preset }) { Text("$preset KB") }
                            }
                        }
                        Button(enabled = activeInputFile() != null && !busy, onClick = {
                            scope.launch {
                                busy = true
                                val input = activeInputFile()!!
                                val out = vm.createOutputVaultFile("Compressed_${System.currentTimeMillis()}.pdf")
                                val kb = targetKbText.toLongOrNull() ?: 200L
                                runCatching {
                                    val res = TargetSizePdfCompressor.compressToTargetSize(input, out, kb)
                                    val (pages, _) = PdfToolkitEngines.inspectPageCountAndText(out)
                                    vm.saveGeneratedFileAsDocument("Compressed (${res.finalSizeBytes / 1024} KB)", out, pageCount = pages)
                                    lastOutputFile = out
                                    lastOutputMime = "application/pdf"
                                    resultMessage = "Compressed ${input.length() / 1024} KB -> ${res.finalSizeBytes / 1024} KB in ${res.iterations} pass(es)"
                                }.onFailure { resultMessage = "Error: ${it.localizedMessage}" }
                                busy = false
                            }
                        }) { Text("Compress PDF Now") }
                    }

                    PdfToolId.IMAGE_PDF -> {
                        var pageSize by remember { mutableStateOf("A4") }
                        val imgPicker = rememberLauncherForActivityResult(
                            ActivityResultContracts.OpenMultipleDocuments()
                        ) { uris ->
                            if (uris.isNotEmpty()) {
                                scope.launch {
                                    busy = true
                                    val files = uris.map { vm.copyUriToVaultFile(it, "Img.jpg") }
                                    val out = vm.createOutputVaultFile("Images_${System.currentTimeMillis()}.pdf")
                                    runCatching {
                                        PdfToolkitEngines.imagesToPdf(files, pageSize, out)
                                        vm.saveGeneratedFileAsDocument("Images to PDF", out, pageCount = files.size)
                                        lastOutputFile = out
                                        lastOutputMime = "application/pdf"
                                        resultMessage = "Converted ${files.size} images to $pageSize PDF"
                                    }.onFailure { resultMessage = "Error: ${it.localizedMessage}" }
                                    busy = false
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("A4", "LETTER", "FIT").forEach { sz ->
                                FilterChip(selected = pageSize == sz, onClick = { pageSize = sz }, label = { Text(sz) })
                            }
                        }
                        Button(onClick = { imgPicker.launch(arrayOf("image/*")) }) {
                            Text("Pick Images & Build PDF")
                        }
                        Button(enabled = activeInputFile() != null && !busy, onClick = {
                            scope.launch {
                                busy = true
                                runCatching {
                                    val outDir = vm.createOutputVaultFile("pages_${System.currentTimeMillis()}").apply { mkdirs() }
                                    val imgs = PdfToolkitEngines.pdfToImages(activeInputFile()!!, outDir, "page")
                                    if (imgs.isNotEmpty()) {
                                        lastOutputFile = imgs.first()
                                        lastOutputMime = "image/jpeg"
                                    }
                                    resultMessage = "Exported ${imgs.size} JPEG page(s) to vault"
                                }.onFailure { resultMessage = "Error: ${it.localizedMessage}" }
                                busy = false
                            }
                        }) { Text("Export Current PDF Pages to JPG") }
                    }

                    PdfToolId.PDF_TO_EXCEL -> {
                        Button(enabled = activeInputFile() != null && !busy, onClick = {
                            scope.launch {
                                busy = true
                                val outCsv = vm.createOutputVaultFile("Excel_${System.currentTimeMillis()}.csv")
                                runCatching {
                                    val rows = PdfToolkitEngines.pdfToExcelCsv(activeInputFile()!!, outCsv)
                                    vm.saveGeneratedFileAsDocument(
                                        title = "Excel Export (CSV)",
                                        file = outCsv,
                                        mimeType = "text/csv",
                                        pageCount = 1
                                    )
                                    lastOutputFile = outCsv
                                    lastOutputMime = "text/csv"
                                    resultMessage = "Extracted $rows rows into Excel CSV!"
                                }.onFailure { resultMessage = "Error: ${it.localizedMessage}" }
                                busy = false
                            }
                        }) { Text("Convert PDF to Excel (.csv)") }
                    }

                    PdfToolId.EDIT_TEXT -> {
                        var textToPlace by remember { mutableStateOf("Approved - InfoGiant Pte Ltd") }
                        var fontStyle by remember { mutableStateOf("Sans") }
                        var fontSize by remember { mutableStateOf("14") }
                        var xPct by remember { mutableStateOf("12") }
                        var yPct by remember { mutableStateOf("18") }
                        OutlinedTextField(value = textToPlace, onValueChange = { textToPlace = it }, label = { Text("Text") }, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Sans", "Serif", "Mono").forEach { f ->
                                FilterChip(selected = fontStyle == f, onClick = { fontStyle = f }, label = { Text(f) })
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = fontSize, onValueChange = { fontSize = it }, label = { Text("Size pt") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = xPct, onValueChange = { xPct = it }, label = { Text("X %") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = yPct, onValueChange = { yPct = it }, label = { Text("Y %") }, modifier = Modifier.weight(1f))
                        }
                        Button(enabled = activeInputFile() != null && !busy, onClick = {
                            scope.launch {
                                busy = true
                                val out = vm.createOutputVaultFile("EditedText_${System.currentTimeMillis()}.pdf")
                                runCatching {
                                    PdfToolkitEngines.overlayMatchedFontText(
                                        context,
                                        activeInputFile()!!,
                                        out,
                                        0,
                                        fontStyle,
                                        fontSize.toFloatOrNull() ?: 14f,
                                        xPct.toFloatOrNull() ?: 12f,
                                        yPct.toFloatOrNull() ?: 18f,
                                        textToPlace
                                    )
                                    vm.saveGeneratedFileAsDocument("Text Edited PDF", out)
                                    lastOutputFile = out
                                    lastOutputMime = "application/pdf"
                                    resultMessage = "Text flattened onto Page 1"
                                }.onFailure { resultMessage = "Error: ${it.localizedMessage}" }
                                busy = false
                            }
                        }) { Text("Apply Text & Save PDF") }
                    }

                    PdfToolId.SIGN_STAMP -> {
                        val strokes = remember { mutableStateListOf<List<Offset>>() }
                        val activeStroke = remember { mutableStateListOf<Offset>() }
                        var sigCanvasSize by remember { mutableStateOf(IntSize(600, 240)) }
                        var xPct by remember { mutableStateOf("55") }
                        var yPct by remember { mutableStateOf("76") }
                        Text("Draw Signature Below:")
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .background(Color.White, RoundedCornerShape(12.dp))
                                .border(1.dp, Color.Gray, RoundedCornerShape(12.dp))
                                .onSizeChanged { if (it.width > 0 && it.height > 0) sigCanvasSize = it }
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
                                drawPath(path, Color(0xFF1E3A8A), style = Stroke(width = 6f, cap = StrokeCap.Round))
                            }
                            strokes.forEach { drawPts(it) }
                            drawPts(activeStroke)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { strokes.clear() }) { Text("Clear") }
                            OutlinedTextField(value = xPct, onValueChange = { xPct = it }, label = { Text("X %") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = yPct, onValueChange = { yPct = it }, label = { Text("Y %") }, modifier = Modifier.weight(1f))
                        }
                        Button(enabled = activeInputFile() != null && strokes.isNotEmpty() && !busy, onClick = {
                            scope.launch {
                                busy = true
                                val sigFile = vm.createOutputVaultFile("sig_${System.currentTimeMillis()}.png")
                                val bmpW = 600
                                val bmpH = 240
                                val sx = bmpW.toFloat() / sigCanvasSize.width.coerceAtLeast(1)
                                val sy = bmpH.toFloat() / sigCanvasSize.height.coerceAtLeast(1)
                                val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                                val canvas = android.graphics.Canvas(bmp)
                                val paint = android.graphics.Paint().apply {
                                    color = android.graphics.Color.rgb(30, 58, 138)
                                    strokeWidth = 6f
                                    style = android.graphics.Paint.Style.STROKE
                                    strokeCap = android.graphics.Paint.Cap.ROUND
                                }
                                strokes.forEach { pts ->
                                    for (i in 1 until pts.size) {
                                        canvas.drawLine(pts[i - 1].x * sx, pts[i - 1].y * sy, pts[i].x * sx, pts[i].y * sy, paint)
                                    }
                                }
                                sigFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                                bmp.recycle()
                                val out = vm.createOutputVaultFile("Signed_${System.currentTimeMillis()}.pdf")
                                runCatching {
                                    PdfToolkitEngines.stampImageOnPdf(
                                        activeInputFile()!!,
                                        sigFile,
                                        0,
                                        xPct.toFloatOrNull() ?: 55f,
                                        yPct.toFloatOrNull() ?: 76f,
                                        140f,
                                        out
                                    )
                                    vm.saveGeneratedFileAsDocument("Signed PDF", out)
                                    lastOutputFile = out
                                    lastOutputMime = "application/pdf"
                                    resultMessage = "Signature flattened onto PDF"
                                }.onFailure { resultMessage = "Error: ${it.localizedMessage}" }
                                busy = false
                            }
                        }) { Text("Sign & Save PDF") }
                    }

                    PdfToolId.PROTECT_UNLOCK -> {
                        var password by remember { mutableStateOf("") }
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password (for lock or user-locked unlock)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(enabled = activeInputFile() != null && password.isNotBlank() && !busy, onClick = {
                                scope.launch {
                                    busy = true
                                    val out = vm.createOutputVaultFile("Protected_${System.currentTimeMillis()}.pdf")
                                    runCatching {
                                        PdfToolkitEngines.protectWithAes256(activeInputFile()!!, out, password, password)
                                        vm.saveGeneratedFileAsDocument("Protected PDF", out)
                                        lastOutputFile = out
                                        lastOutputMime = "application/pdf"
                                        resultMessage = "Encrypted with AES-256"
                                    }.onFailure { resultMessage = "Error: ${it.localizedMessage}" }
                                    busy = false
                                }
                            }) { Text("AES-256 Lock") }

                            OutlinedButton(enabled = activeInputFile() != null && !busy, onClick = {
                                scope.launch {
                                    busy = true
                                    val out = vm.createOutputVaultFile("Unlocked_${System.currentTimeMillis()}.pdf")
                                    runCatching {
                                        PdfToolkitEngines.stripOwnerRestrictionsOneClick(activeInputFile()!!, out, password)
                                        vm.saveGeneratedFileAsDocument("Unlocked PDF", out)
                                        lastOutputFile = out
                                        lastOutputMime = "application/pdf"
                                        resultMessage = "Restrictions stripped & unlocked copy saved"
                                    }.onFailure { resultMessage = "Unlock error: ${it.localizedMessage}" }
                                    busy = false
                                }
                            }) { Text("One-Click Unlock") }
                        }
                    }

                    PdfToolId.EXAM_RESIZER -> {
                        var wPx by remember { mutableStateOf("200") }
                        var hPx by remember { mutableStateOf("230") }
                        var minKb by remember { mutableStateOf("20") }
                        var maxKb by remember { mutableStateOf("50") }
                        val photoPicker = rememberLauncherForActivityResult(
                            ActivityResultContracts.GetContent()
                        ) { uri ->
                            uri ?: return@rememberLauncherForActivityResult
                            scope.launch {
                                busy = true
                                val src = vm.copyUriToVaultFile(uri, "ExamSrc.jpg")
                                val out = vm.createOutputVaultFile("ExamResized_${System.currentTimeMillis()}.jpg")
                                runCatching {
                                    val (_, finalKb) = PdfToolkitEngines.resizeExamPhoto(
                                        src,
                                        out,
                                        wPx.toIntOrNull() ?: 200,
                                        hPx.toIntOrNull() ?: 230,
                                        minKb.toIntOrNull() ?: 20,
                                        maxKb.toIntOrNull() ?: 50
                                    )
                                    lastOutputFile = out
                                    lastOutputMime = "image/jpeg"
                                    resultMessage = "Resized to ${wPx}x${hPx} px (${finalKb} KB)"
                                }.onFailure { resultMessage = "Error: ${it.localizedMessage}" }
                                busy = false
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { wPx = "200"; hPx = "230"; minKb = "20"; maxKb = "50" }) { Text("Exam Photo") }
                            OutlinedButton(onClick = { wPx = "140"; hPx = "60"; minKb = "10"; maxKb = "20" }) { Text("Signature") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = wPx, onValueChange = { wPx = it }, label = { Text("W px") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = hPx, onValueChange = { hPx = it }, label = { Text("H px") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = minKb, onValueChange = { minKb = it }, label = { Text("Min KB") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = maxKb, onValueChange = { maxKb = it }, label = { Text("Max KB") }, modifier = Modifier.weight(1f))
                        }
                        Button(onClick = { photoPicker.launch("image/*") }) { Text("Pick Image & Resize Now") }
                    }

                    PdfToolId.ID_CARD_A4 -> {
                        var frontFile by remember { mutableStateOf<File?>(null) }
                        var backFile by remember { mutableStateOf<File?>(null) }
                        val frontPick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                            uri?.let { frontFile = vm.copyUriToVaultFile(it, "ID_Front.jpg") }
                        }
                        val backPick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                            uri?.let { backFile = vm.copyUriToVaultFile(it, "ID_Back.jpg") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { frontPick.launch("image/*") }) {
                                Text(if (frontFile != null) "Front Loaded ✓" else "1. Pick ID Front")
                            }
                            OutlinedButton(onClick = { backPick.launch("image/*") }) {
                                Text(if (backFile != null) "Back Loaded ✓" else "2. Pick ID Back")
                            }
                        }
                        Button(enabled = frontFile != null && backFile != null && !busy, onClick = {
                            scope.launch {
                                busy = true
                                val out = vm.createOutputVaultFile("ID_Card_A4_${System.currentTimeMillis()}.pdf")
                                runCatching {
                                    PdfToolkitEngines.createIdCardA4Sheet(frontFile!!, backFile!!, out)
                                    vm.saveGeneratedFileAsDocument("ID Card A4 Sheet", out, pageCount = 1)
                                    lastOutputFile = out
                                    lastOutputMime = "application/pdf"
                                    resultMessage = "Generated single-page A4 ID Card PDF!"
                                }.onFailure { resultMessage = "Error: ${it.localizedMessage}" }
                                busy = false
                            }
                        }) { Text("Generate A4 ID Sheet PDF") }
                    }

                    else -> Unit
                }

                resultMessage?.let { msg ->
                    ElevatedCard(shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(msg, style = MaterialTheme.typography.bodyMedium)
                            lastOutputFile?.let { file ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { vm.openFileExternal(context, file, lastOutputMime) }) {
                                        Text("Open File")
                                    }
                                    OutlinedButton(onClick = { vm.shareFile(context, file, lastOutputMime) }) {
                                        Text("Share / Save")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
