package com.infogiant.notemanager.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.infogiant.notemanager.data.local.ChecklistItemDto
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

data class PageEditSpec(
    val sourceIndex: Int,
    val rotationDeltaDeg: Int = 0
)

object PdfToolkitEngines {

    suspend fun inspectPageCountAndText(pdfFile: File): Pair<Int, String> = withContext(Dispatchers.IO) {
        PDDocument.load(pdfFile).use { doc ->
            val pages = doc.numberOfPages.coerceAtLeast(1)
            val text = runCatching {
                PDFTextStripper().apply {
                    startPage = 1
                    endPage = minOf(pages, 5)
                }.getText(doc).trim()
            }.getOrDefault("")
            pages to text
        }
    }

    suspend fun renderPdfPageBitmap(pdfFile: File, pageIndex: Int, maxWidthPx: Int = 1080): Bitmap? =
        withContext(Dispatchers.IO) {
            runCatching {
                val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                try {
                    if (renderer.pageCount == 0) return@runCatching null
                    val safeIdx = pageIndex.coerceIn(0, renderer.pageCount - 1)
                    val page = renderer.openPage(safeIdx)
                    try {
                        val scale = maxWidthPx.toFloat() / page.width.coerceAtLeast(1)
                        val w = (page.width * scale).toInt().coerceAtLeast(1)
                        val h = (page.height * scale).toInt().coerceAtLeast(1)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    } finally {
                        page.close()
                    }
                } finally {
                    renderer.close()
                    pfd.close()
                }
            }.getOrNull()
        }

    suspend fun createSamplePdf(title: String, pages: Int, bodyText: String, outputPdf: File): File =
        withContext(Dispatchers.IO) {
            PDDocument().use { doc ->
                val count = pages.coerceIn(1, 25)
                for (i in 0 until count) {
                    val page = PDPage(PDRectangle.A4)
                    doc.addPage(page)
                    PDPageContentStream(doc, page).use { cs ->
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA_BOLD, 18f)
                        cs.newLineAtOffset(48f, 775f)
                        cs.showText(sanitizePdfAscii(title))
                        cs.endText()

                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA, 11f)
                        cs.newLineAtOffset(48f, 748f)
                        cs.showText("Page ${i + 1} of $count - NoteManager Offline Document")
                        cs.endText()

                        var y = 710f
                        for (line in bodyText.chunked(78).take(14)) {
                            cs.beginText()
                            cs.setFont(PDType1Font.HELVETICA, 11f)
                            cs.newLineAtOffset(48f, y)
                            cs.showText(sanitizePdfAscii(line))
                            cs.endText()
                            y -= 18f
                        }
                    }
                }
                doc.save(outputPdf)
            }
            outputPdf
        }

    suspend fun exportNoteToA4Pdf(
        title: String,
        body: String,
        checklist: List<ChecklistItemDto>,
        imageFiles: List<File>,
        outputPdf: File
    ): File = withContext(Dispatchers.IO) {
        PDDocument().use { doc ->
            var page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            var cs = PDPageContentStream(doc, page)
            var y = 780f

            fun nextPageIfNeeded(needed: Float) {
                if (y - needed < 60f) {
                    cs.close()
                    page = PDPage(PDRectangle.A4)
                    doc.addPage(page)
                    cs = PDPageContentStream(doc, page)
                    y = 780f
                }
            }

            cs.beginText()
            cs.setFont(PDType1Font.HELVETICA_BOLD, 19f)
            cs.newLineAtOffset(48f, y)
            cs.showText(sanitizePdfAscii(title.ifBlank { "Untitled Note" }))
            cs.endText()
            y -= 28f

            for (rawLine in body.split("\n")) {
                val wrapped = if (rawLine.isBlank()) listOf("") else rawLine.chunked(82)
                for (w in wrapped) {
                    nextPageIfNeeded(18f)
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 11.5f)
                    cs.newLineAtOffset(48f, y)
                    cs.showText(sanitizePdfAscii(w))
                    cs.endText()
                    y -= 17f
                }
            }

            if (checklist.isNotEmpty()) {
                nextPageIfNeeded(30f)
                y -= 10f
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 13f)
                cs.newLineAtOffset(48f, y)
                cs.showText("Checklist")
                cs.endText()
                y -= 20f

                for (item in checklist) {
                    nextPageIfNeeded(18f)
                    val box = if (item.checked) "[x] " else "[ ] "
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 11f)
                    cs.newLineAtOffset(54f, y)
                    cs.showText(sanitizePdfAscii(box + item.text))
                    cs.endText()
                    y -= 17f
                }
            }

            for (imgFile in imageFiles) {
                if (!imgFile.exists()) continue
                val bmp = BitmapFactory.decodeFile(imgFile.absolutePath) ?: continue
                val scale = minOf(460f / bmp.width, 260f / bmp.height, 1f)
                val w = bmp.width * scale
                val h = bmp.height * scale
                nextPageIfNeeded(h + 24f)
                y -= (h + 12f)
                val pdImg = LosslessFactory.createFromImage(doc, bmp)
                cs.drawImage(pdImg, 48f, y, w, h)
                bmp.recycle()
                y -= 14f
            }

            cs.close()
            doc.save(outputPdf)
        }
        outputPdf
    }

    suspend fun mergePdfs(inputs: List<File>, outputPdf: File): File = withContext(Dispatchers.IO) {
        val merger = PDFMergerUtility()
        merger.destinationFileName = outputPdf.absolutePath
        inputs.forEach { merger.addSource(it) }
        merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
        outputPdf
    }

    suspend fun splitAndReorderPdf(
        inputPdf: File,
        pageSpecs: List<PageEditSpec>,
        outputPdf: File
    ): File = withContext(Dispatchers.IO) {
        PDDocument.load(inputPdf).use { src ->
            PDDocument().use { out ->
                for (spec in pageSpecs) {
                    if (spec.sourceIndex in 0 until src.numberOfPages) {
                        val imported = out.importPage(src.getPage(spec.sourceIndex))
                        if (spec.rotationDeltaDeg != 0) {
                            imported.rotation = (imported.rotation + spec.rotationDeltaDeg) % 360
                        }
                    }
                }
                out.save(outputPdf)
            }
        }
        outputPdf
    }

    suspend fun imagesToPdf(
        imageFiles: List<File>,
        pageSize: String, // "A4" | "LETTER" | "FIT"
        outputPdf: File
    ): File = withContext(Dispatchers.IO) {
        PDDocument().use { doc ->
            for (imgFile in imageFiles) {
                val bmp = BitmapFactory.decodeFile(imgFile.absolutePath) ?: continue
                val baos = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, 90, baos)
                val pdImg = JPEGFactory.createFromByteArray(doc, baos.toByteArray())

                if (pageSize == "FIT") {
                    val page = PDPage(PDRectangle(bmp.width.toFloat(), bmp.height.toFloat()))
                    doc.addPage(page)
                    PDPageContentStream(doc, page).use { cs ->
                        cs.drawImage(pdImg, 0f, 0f, bmp.width.toFloat(), bmp.height.toFloat())
                    }
                } else {
                    val rect = if (pageSize == "LETTER") PDRectangle.LETTER else PDRectangle.A4
                    val page = PDPage(rect)
                    doc.addPage(page)
                    val margin = 24f
                    val scale = minOf(
                        (rect.width - margin * 2) / bmp.width,
                        (rect.height - margin * 2) / bmp.height
                    )
                    val w = bmp.width * scale
                    val h = bmp.height * scale
                    PDPageContentStream(doc, page).use { cs ->
                        cs.drawImage(pdImg, (rect.width - w) / 2f, (rect.height - h) / 2f, w, h)
                    }
                }
                bmp.recycle()
            }
            doc.save(outputPdf)
        }
        outputPdf
    }

    suspend fun pdfToImages(inputPdf: File, outDir: File, prefix: String): List<File> =
        withContext(Dispatchers.IO) {
            val saved = mutableListOf<File>()
            val pfd = ParcelFileDescriptor.open(inputPdf, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            try {
                for (i in 0 until renderer.pageCount) {
                    val page = renderer.openPage(i)
                    try {
                        val scale = 2f
                        val bmp = Bitmap.createBitmap(
                            (page.width * scale).toInt().coerceAtLeast(1),
                            (page.height * scale).toInt().coerceAtLeast(1),
                            Bitmap.Config.ARGB_8888
                        )
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val outFile = File(outDir, "${prefix}_page_${i + 1}.jpg")
                        outFile.outputStream().use { fos ->
                            bmp.compress(Bitmap.CompressFormat.JPEG, 92, fos)
                        }
                        bmp.recycle()
                        saved.add(outFile)
                    } finally {
                        page.close()
                    }
                }
            } finally {
                renderer.close()
                pfd.close()
            }
            saved
        }

    /**
     * Extracts text/tabular lines from PDF into a UTF-8 BOM CSV file readable by Microsoft Excel.
     */
    suspend fun pdfToExcelCsv(inputPdf: File, outputCsv: File): Int = withContext(Dispatchers.IO) {
        var rowCount = 0
        PDDocument.load(inputPdf).use { doc ->
            val stripper = PDFTextStripper().apply { sortByPosition = true }
            val sb = StringBuilder("\uFEFFPage,Column1,Column2,Column3,Column4\r\n")
            val colSplitRegex = Regex("""\s{2,}|\t""")
            for (p in 1..doc.numberOfPages) {
                stripper.startPage = p
                stripper.endPage = p
                val text = stripper.getText(doc)
                for (rawLine in text.lines()) {
                    val trimmed = rawLine.trim()
                    if (trimmed.isEmpty()) continue
                    val cols = trimmed.split(colSplitRegex).take(4)
                    val padded = (0 until 4).map { idx ->
                        val cell = cols.getOrElse(idx) { "" }.replace("\"", "\"\"")
                        "\"$cell\""
                    }
                    sb.append(p).append(",").append(padded.joinToString(",")).append("\r\n")
                    rowCount++
                }
            }
            outputCsv.writeText(sb.toString(), Charsets.UTF_8)
        }
        rowCount
    }

    suspend fun createIdCardA4Sheet(
        frontImage: File,
        backImage: File,
        outputPdf: File
    ): File = withContext(Dispatchers.IO) {
        PDDocument().use { doc ->
            val a4 = PDRectangle.A4
            val page = PDPage(a4)
            doc.addPage(page)

            val cardWidthPt = 310f
            val cardHeightPt = 196f
            val centerX = (a4.width - cardWidthPt) / 2f

            val frontBmp = BitmapFactory.decodeFile(frontImage.absolutePath)
            val backBmp = BitmapFactory.decodeFile(backImage.absolutePath)
            val frontPdImg = LosslessFactory.createFromImage(doc, frontBmp)
            val backPdImg = LosslessFactory.createFromImage(doc, backBmp)

            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 12f)
                cs.newLineAtOffset(centerX, 725f)
                cs.showText("FRONT SIDE")
                cs.endText()
                cs.drawImage(frontPdImg, centerX, 515f, cardWidthPt, cardHeightPt)

                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 12f)
                cs.newLineAtOffset(centerX, 440f)
                cs.showText("BACK SIDE")
                cs.endText()
                cs.drawImage(backPdImg, centerX, 230f, cardWidthPt, cardHeightPt)
            }
            frontBmp?.recycle()
            backBmp?.recycle()
            doc.save(outputPdf)
        }
        outputPdf
    }

    suspend fun overlayMatchedFontText(
        context: Context,
        inputPdf: File,
        outputPdf: File,
        pageIndex: Int,
        fontStyle: String, // "Sans" | "Serif" | "Mono"
        fontSizePt: Float,
        xPercent: Float,
        yPercent: Float,
        newText: String
    ): File = withContext(Dispatchers.IO) {
        PDDocument.load(inputPdf).use { doc ->
            val safeIdx = pageIndex.coerceIn(0, doc.numberOfPages - 1)
            val page = doc.getPage(safeIdx)
            val font: PDFont = runCatching {
                val assetName = when (fontStyle) {
                    "Serif" -> "fonts/Lora-Regular.ttf"
                    "Mono" -> "fonts/JetBrainsMono-Regular.ttf"
                    else -> "fonts/PlusJakartaSans-Regular.ttf"
                }
                context.assets.open(assetName).use { PDType0Font.load(doc, it) }
            }.getOrElse {
                when (fontStyle) {
                    "Serif" -> PDType1Font.TIMES_ROMAN
                    "Mono" -> PDType1Font.COURIER
                    else -> PDType1Font.HELVETICA
                }
            }

            val box = page.mediaBox
            val xPt = (xPercent / 100f) * box.width
            val yPt = box.height - (yPercent / 100f) * box.height

            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                cs.beginText()
                cs.setFont(font, fontSizePt)
                cs.newLineAtOffset(xPt, yPt)
                cs.showText(sanitizePdfAscii(newText))
                cs.endText()
            }
            doc.save(outputPdf)
        }
        outputPdf
    }

    suspend fun stampImageOnPdf(
        inputPdf: File,
        imageFile: File,
        pageIndex: Int,
        xPercent: Float,
        yPercent: Float,
        widthPt: Float,
        outputPdf: File
    ): File = withContext(Dispatchers.IO) {
        PDDocument.load(inputPdf).use { doc ->
            val safeIdx = pageIndex.coerceIn(0, doc.numberOfPages - 1)
            val page = doc.getPage(safeIdx)
            val bmp = BitmapFactory.decodeFile(imageFile.absolutePath)
                ?: throw IllegalArgumentException("Could not decode stamp image")
            val pdImg = LosslessFactory.createFromImage(doc, bmp)
            val hPt = (bmp.height.toFloat() / bmp.width.coerceAtLeast(1)) * widthPt
            val box = page.mediaBox
            val xPt = (xPercent / 100f) * box.width
            val yPt = box.height - (yPercent / 100f) * box.height - hPt / 2f

            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                cs.drawImage(pdImg, xPt, yPt, widthPt, hPt)
            }
            bmp.recycle()
            doc.save(outputPdf)
        }
        outputPdf
    }

    suspend fun protectWithAes256(
        inputPdf: File,
        outputPdf: File,
        userPwd: String,
        ownerPwd: String
    ): File = withContext(Dispatchers.IO) {
        PDDocument.load(inputPdf).use { doc ->
            val perms = AccessPermission().apply {
                setCanPrint(false)
                setCanExtractContent(false)
                setCanModify(false)
            }
            val policy = StandardProtectionPolicy(ownerPwd.ifBlank { userPwd }, userPwd, perms).apply {
                encryptionKeyLength = 256
            }
            doc.protect(policy)
            doc.save(outputPdf)
        }
        outputPdf
    }

    suspend fun stripOwnerRestrictionsOneClick(
        inputPdf: File,
        outputPdf: File,
        userPassword: String = ""
    ): File = withContext(Dispatchers.IO) {
        PDDocument.load(inputPdf, userPassword).use { doc ->
            doc.isAllSecurityToBeRemoved = true
            doc.save(outputPdf)
        }
        outputPdf
    }

    suspend fun resizeExamPhoto(
        sourceImage: File,
        outputFile: File,
        targetW: Int,
        targetH: Int,
        minKb: Int,
        maxKb: Int
    ): Pair<File, Int> = withContext(Dispatchers.IO) {
        val raw = BitmapFactory.decodeFile(sourceImage.absolutePath)
            ?: throw IllegalArgumentException("Invalid image file")
        val scaled = Bitmap.createScaledBitmap(raw, targetW.coerceAtLeast(16), targetH.coerceAtLeast(16), true)
        raw.recycle()

        var low = 10
        var high = 98
        var bestBytes = ByteArray(0)

        repeat(10) {
            val mid = (low + high) / 2
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, mid, baos)
            val bytes = baos.toByteArray()
            val kb = bytes.size / 1024
            bestBytes = bytes
            when {
                kb > maxKb -> high = mid - 1
                kb < minKb -> low = mid + 1
                else -> return@repeat
            }
        }
        scaled.recycle()
        outputFile.writeBytes(bestBytes)
        outputFile to (bestBytes.size / 1024).coerceAtLeast(1)
    }

    private fun sanitizePdfAscii(input: String): String {
        return buildString(input.length) {
            for (ch in input) {
                append(if (ch.code in 32..126) ch else ' ')
            }
        }
    }
}
