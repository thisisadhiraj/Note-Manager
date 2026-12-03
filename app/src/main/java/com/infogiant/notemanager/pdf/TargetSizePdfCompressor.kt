package com.infogiant.notemanager.pdf

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

data class CompressionResult(
    val outputFile: File,
    val finalSizeBytes: Long,
    val dpiUsed: Int,
    val jpegQualityUsed: Int,
    val iterations: Int
)

object TargetSizePdfCompressor {

    suspend fun compressToTargetSize(
        inputFile: File,
        outputFile: File,
        targetSizeKb: Long
    ): CompressionResult = withContext(Dispatchers.IO) {
        val targetBytes = targetSizeKb * 1024L
        val dpiSchedule = listOf(150, 120, 96, 72, 60)
        val qualitySchedule = listOf(82, 68, 52, 38, 24)

        var iterations = 0
        var lastDpi = 150
        var lastQuality = 82

        val pfd = ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = PdfRenderer(pfd)

        try {
            for (step in dpiSchedule.indices) {
                iterations++
                lastDpi = dpiSchedule[step]
                lastQuality = qualitySchedule[step]

                PDDocument().use { outDoc ->
                    outDoc.documentInformation.title = ""
                    outDoc.documentInformation.author = ""
                    outDoc.documentInformation.subject = ""

                    val scale = lastDpi / 72f
                    for (i in 0 until renderer.pageCount) {
                        renderer.openPage(i).use { page ->
                            val bmpW = (page.width * scale).toInt().coerceAtLeast(1)
                            val bmpH = (page.height * scale).toInt().coerceAtLeast(1)
                            val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(android.graphics.Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                            val jpegStream = ByteArrayOutputStream()
                            bitmap.compress(Bitmap.CompressFormat.JPEG, lastQuality, jpegStream)
                            bitmap.recycle()

                            val pdPage = PDPage(PDRectangle(page.width.toFloat(), page.height.toFloat()))
                            outDoc.addPage(pdPage)

                            val pdImage = JPEGFactory.createFromByteArray(outDoc, jpegStream.toByteArray())
                            PDPageContentStream(outDoc, pdPage).use { cs ->
                                cs.drawImage(pdImage, 0f, 0f, pdPage.mediaBox.width, pdPage.mediaBox.height)
                            }
                        }
                    }
                    outDoc.save(outputFile)
                }

                if (outputFile.length() <= targetBytes) break
            }
        } finally {
            renderer.close()
            pfd.close()
        }

        CompressionResult(
            outputFile = outputFile,
            finalSizeBytes = outputFile.length(),
            dpiUsed = lastDpi,
            jpegQualityUsed = lastQuality,
            iterations = iterations
        )
    }
}
