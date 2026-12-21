package com.example.jobsheetbook.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.example.jobsheetbook.domain.models.Job
import com.example.jobsheetbook.domain.models.WALK_IN_NAME
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Layout and pagination for the customer-facing job receipt. */
internal object JobSheetPdfLayout {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val LEFT_MARGIN = 50f
    private const val RIGHT_MARGIN = 545f
    private const val CONTENT_BOTTOM = 780f
    private const val LINE_HEIGHT = 16f

    suspend fun generate(context: Context, job: Job): File? = withContext(Dispatchers.IO) {
        val document = PdfDocument()
        try {
            val writer = ReceiptWriter(document, job)
            val createdAt = Date(job.createdAt)
            val date = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(createdAt)
            val time = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(createdAt)

            writer.drawSection("JOB DETAILS")
            writer.drawField("Job ID", job.displayId)
            writer.drawField("Date / Time", "$date  $time")
            writer.drawField("Status", job.rawStatus)

            writer.drawSection("CUSTOMER")
            writer.drawField("Name", job.customerName.ifBlank { WALK_IN_NAME })
            writer.drawField("Phone", PhoneNormalizer.formatForDisplay(job.customerPhone).ifBlank { "—" })

            writer.drawSection("DEVICE")
            writer.drawField("Type", job.itemType)
            writer.drawField("Make / Model", listOf(job.make, job.model).filter(String::isNotBlank).joinToString(" "))
            writer.drawField("Serial", job.serialNumber.ifBlank { "N/A" })

            if (job.remarks.isNotBlank()) {
                writer.drawSection("REMARKS")
                writer.drawField("", job.remarks)
            }

            writer.finish()
            val outputDirectory = File(context.getExternalFilesDir(null) ?: context.filesDir, "exports").apply { mkdirs() }
            val file = File(outputDirectory, "Job_${job.jobId}.pdf")
            try {
                FileOutputStream(file).use(document::writeTo)
            } catch (e: Exception) {
                file.delete()
                throw e
            }
            file
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("PdfGenerator", "Failed to generate job sheet PDF", e)
            null
        } finally {
            document.close()
        }
    }

    private class ReceiptWriter(
        private val document: PdfDocument,
        private val job: Job
    ) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        private var pageNumber = 0
        private lateinit var page: PdfDocument.Page
        private lateinit var canvas: Canvas
        private var y = 0f

        init {
            startFirstPage()
        }

        private fun startFirstPage() {
            page = newPage()
            canvas = page.canvas
            paint.textSize = 22f
            paint.isFakeBoldText = true
            canvas.drawText("JobSheetBook — Service Receipt", LEFT_MARGIN, 55f, paint)
            paint.textSize = 10f
            paint.isFakeBoldText = false
            paint.color = Color.GRAY
            canvas.drawText("Admin Info Solution, Haripad", LEFT_MARGIN, 72f, paint)
            paint.color = Color.BLACK
            paint.strokeWidth = 1f
            val qrBitmap = QRCodeGenerator.generate("JOBSHEET_${job.jobId}", 100)
            val ruleEndX = if (qrBitmap != null) 430f else RIGHT_MARGIN
            canvas.drawLine(LEFT_MARGIN, 82f, ruleEndX, 82f, paint)
            qrBitmap?.let { bitmap ->
                try {
                    canvas.drawBitmap(bitmap, 445f, 40f, paint)
                } finally {
                    bitmap.recycle()
                }
            }
            y = 96f
        }

        private fun newPage(): PdfDocument.Page {
            pageNumber += 1
            return document.startPage(
                PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            )
        }

        private fun startContinuationPage() {
            drawFooter()
            document.finishPage(page)
            page = newPage()
            canvas = page.canvas
            paint.color = Color.BLACK
            paint.textSize = 14f
            paint.isFakeBoldText = true
            canvas.drawText("JobSheetBook — Service Receipt", LEFT_MARGIN, 43f, paint)
            paint.textSize = 10f
            paint.isFakeBoldText = false
            canvas.drawText("Job ID: ${job.displayId}", LEFT_MARGIN, 60f, paint)
            paint.strokeWidth = 1f
            canvas.drawLine(LEFT_MARGIN, 70f, RIGHT_MARGIN, 70f, paint)
            y = 95f
        }

        private fun ensureSpace(height: Float) {
            if (y + height > CONTENT_BOTTOM) startContinuationPage()
        }

        fun drawSection(title: String) {
            ensureSpace(34f)
            y += 4f
            paint.textSize = 13f
            paint.isFakeBoldText = true
            paint.color = Color.BLACK
            canvas.drawText(title, LEFT_MARGIN, y + 12f, paint)
            y += 23f
        }

        fun drawField(label: String, value: String) {
            paint.textSize = 12f
            paint.isFakeBoldText = false
            val maxWidth = if (pageNumber == 1 && y < 145f) 295f else 405f
            val lines = wrap(value.ifBlank { "—" }, maxWidth)
            lines.forEachIndexed { index, line ->
                ensureSpace(LINE_HEIGHT)
                paint.color = Color.BLACK
                paint.textSize = 12f
                paint.isFakeBoldText = index == 0 && label.isNotBlank()
                if (index == 0 && label.isNotBlank()) {
                    canvas.drawText(label, LEFT_MARGIN, y + 12f, paint)
                }
                paint.isFakeBoldText = false
                canvas.drawText(line, 135f, y + 12f, paint)
                y += LINE_HEIGHT
            }
            y += 3f
        }

        fun finish() {
            drawFooter()
            document.finishPage(page)
        }

        private fun drawFooter() {
            paint.color = Color.GRAY
            paint.strokeWidth = 1f
            canvas.drawLine(LEFT_MARGIN, 800f, RIGHT_MARGIN, 800f, paint)
            paint.textSize = 9f
            paint.isFakeBoldText = false
            canvas.drawText("Service receipt  •  Job ${job.displayId}  •  Page $pageNumber", LEFT_MARGIN, 819f, paint)
        }

        private fun wrap(text: String, maxWidth: Float): List<String> {
            val lines = mutableListOf<String>()
            text.replace("\r\n", "\n").replace('\r', '\n').split('\n').forEach { paragraph ->
                var remaining = paragraph.trim()
                if (remaining.isEmpty()) {
                    lines.add("")
                } else {
                    while (remaining.isNotEmpty()) {
                        val fittingChars = paint.breakText(remaining, true, maxWidth, null)
                            .coerceAtLeast(1)
                            .coerceAtMost(remaining.length)
                        if (fittingChars == remaining.length) {
                            lines.add(remaining)
                            break
                        }
                        val wordBoundary = remaining.lastIndexOf(' ', fittingChars)
                        val lineEnd = if (wordBoundary > 0) wordBoundary else fittingChars
                        lines.add(remaining.substring(0, lineEnd).trimEnd())
                        remaining = remaining.substring(lineEnd).trimStart()
                    }
                }
            }
            return lines
        }
    }
}
