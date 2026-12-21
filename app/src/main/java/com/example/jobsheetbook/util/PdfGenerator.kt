package com.example.jobsheetbook.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.example.jobsheetbook.domain.models.Job
import com.example.jobsheetbook.domain.models.JobStatus
import com.example.jobsheetbook.domain.models.WALK_IN_NAME
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Date

object PdfGenerator {
    suspend fun generateJobSheet(context: Context, job: Job): File? = JobSheetPdfLayout.generate(context, job)

    suspend fun generateChipLevelReportPdf(context: Context, jobs: List<com.example.jobsheetbook.ui.viewmodel.ChipLevelJobItem>): File? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val pdfDocument = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create() // A4 size
            var page = pdfDocument.startPage(pageInfo)
            var canvas: Canvas = page.canvas
            val paint = Paint()

            var y = 45f

        // ── Title Header ──
        paint.textSize = 18f
        paint.isFakeBoldText = true
        paint.color = Color.BLACK
        canvas.drawText("TechMech Payment Cross-Check Report", 40f, y, paint)
        y += 18f

        paint.textSize = 9f
        paint.isFakeBoldText = false
        paint.color = Color.DKGRAY
        val dateStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
        canvas.drawText("Admin Info Solution, Haripad  —  Generated: $dateStr", 40f, y, paint)
        y += 12f

        paint.strokeWidth = 1.5f
        paint.color = Color.BLACK
        canvas.drawLine(40f, y, 555f, y, paint)
        y += 20f

        // ── Summary Cards Data ──
        val atTechMech = mutableListOf<com.example.jobsheetbook.ui.viewmodel.ChipLevelJobItem>()
        val delivered = mutableListOf<com.example.jobsheetbook.ui.viewmodel.ChipLevelJobItem>()
        val stillWithShop = mutableListOf<com.example.jobsheetbook.ui.viewmodel.ChipLevelJobItem>()
        for (item in jobs) {
            when (item.job.status) {
                JobStatus.CHIP_LEVEL, JobStatus.SENT_OUT -> atTechMech.add(item)
                JobStatus.DELIVERED, JobStatus.RETURN -> delivered.add(item)
                else -> stillWithShop.add(item)
            }
        }

        val atTechMechSum = atTechMech.sumOf { it.info.tmCost }
        val deliveredSum = delivered.sumOf { it.info.tmCost }
        val stillWithShopSum = stillWithShop.sumOf { it.info.tmCost }
        val grandTotal = jobs.sumOf { it.info.tmCost }

        // Summary Boxes Row
        paint.textSize = 10f
        paint.isFakeBoldText = true
        paint.color = Color.rgb(179, 107, 0) // orange text
        canvas.drawText("AT TECHMECH: ${atTechMech.size} units (₹$atTechMechSum)", 40f, y, paint)

        paint.color = Color.rgb(26, 61, 42) // dark green text
        canvas.drawText("DELIVERED: ${delivered.size} units (₹$deliveredSum)", 230f, y, paint)

        paint.color = Color.DKGRAY
        canvas.drawText("WITH SHOP: ${stillWithShop.size} units (₹$stillWithShopSum)", 410f, y, paint)
        y += 20f

        paint.strokeWidth = 0.5f
        paint.color = Color.LTGRAY
        canvas.drawLine(40f, y, 555f, y, paint)
        y += 15f

        fun startNewPage() {
            pdfDocument.finishPage(page)
            val newPageInfo = PdfDocument.PageInfo.Builder(595, 842, pdfDocument.pages.size + 1).create()
            page = pdfDocument.startPage(newPageInfo)
            canvas = page.canvas
            y = 40f
        }

        fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > 795f) {
                startNewPage()
            }
        }

        fun drawTableHeader() {
            paint.textSize = 8.5f
            paint.isFakeBoldText = true
            paint.color = Color.DKGRAY
            canvas.drawText("#", 40f, y, paint)
            canvas.drawText("TM JOB", 65f, y, paint)
            canvas.drawText("AI JOB", 115f, y, paint)
            canvas.drawText("CUSTOMER", 165f, y, paint)
            canvas.drawText("BRAND", 285f, y, paint)
            canvas.drawText("WORK", 355f, y, paint)
            canvas.drawText("DATE", 450f, y, paint)
            canvas.drawText("AMOUNT", 505f, y, paint)
            y += 6f

            paint.strokeWidth = 0.8f
            paint.color = Color.GRAY
            canvas.drawLine(40f, y, 555f, y, paint)
            y += 14f

            paint.isFakeBoldText = false
            paint.color = Color.BLACK
            paint.textSize = 8.5f
        }

        fun drawSectionTable(title: String, list: List<com.example.jobsheetbook.ui.viewmodel.ChipLevelJobItem>, titleColor: Int) {
            // Keep section title, column header, and at least one row/empty line together
            ensureSpace(58f)
            paint.textSize = 11f
            paint.isFakeBoldText = true
            paint.color = titleColor
            canvas.drawText(title, 40f, y, paint)
            y += 14f

            drawTableHeader()

            if (list.isEmpty()) {
                ensureSpace(20f)
                paint.color = Color.GRAY
                canvas.drawText("No jobs in this section", 40f, y, paint)
                y += 16f
            } else {
                list.forEachIndexed { index, item ->
                    if (y > 785f) {
                        startNewPage()
                        drawTableHeader()
                    }

                    val jobDateStr = SimpleDateFormat("dd/MM/yy", Locale.getDefault()).format(Date(item.job.createdAt))
                    val rawTmId = item.info.tmJobId.ifBlank { "--" }
                    val fitCount = paint.breakText(rawTmId, true, 46f, null).coerceAtLeast(1)
                    val tmIdDisplay = if (fitCount < rawTmId.length) rawTmId.take(fitCount) else rawTmId

                    val rawDisplayId = item.job.displayId
                    val idFitCount = paint.breakText(rawDisplayId, true, 46f, null).coerceAtLeast(1)
                    val displayIdText = if (idFitCount < rawDisplayId.length) rawDisplayId.take(idFitCount) else rawDisplayId

                    canvas.drawText("${index + 1}", 40f, y, paint)
                    canvas.drawText(tmIdDisplay, 65f, y, paint)
                    canvas.drawText(displayIdText, 115f, y, paint)
                    canvas.drawText(item.job.customerName.take(18), 165f, y, paint)
                    canvas.drawText("${item.job.make}".take(12), 285f, y, paint)
                    canvas.drawText(item.info.workDone.ifBlank { "--" }.take(16), 355f, y, paint)
                    canvas.drawText(jobDateStr, 450f, y, paint)
                    canvas.drawText("₹${item.info.tmCost}", 505f, y, paint)
                    y += 15f
                }
            }

            // Subtotal row
            ensureSpace(26f)
            val subtotal = list.sumOf { it.info.tmCost }
            paint.isFakeBoldText = true
            paint.textSize = 9.5f
            paint.color = Color.BLACK
            canvas.drawText("Subtotal (${list.size} jobs): ₹$subtotal", 380f, y, paint)
            y += 22f
        }

        drawSectionTable("⏳ At TechMech", atTechMech, Color.rgb(179, 107, 0))
        drawSectionTable("✓ Delivered to Customer", delivered, Color.rgb(26, 122, 63))
        drawSectionTable("🏬 Still with Shop", stillWithShop, Color.DKGRAY)

        // Grand Total Banner
        y += 10f
        if (y > 780f) {
            pdfDocument.finishPage(page)
            val newPageInfo = PdfDocument.PageInfo.Builder(595, 842, pdfDocument.pages.size + 1).create()
            page = pdfDocument.startPage(newPageInfo)
            canvas = page.canvas
            y = 40f
        }

        paint.color = Color.rgb(20, 20, 20)
        canvas.drawRect(40f, y, 555f, y + 32f, paint)

        paint.color = Color.WHITE
        paint.textSize = 11f
        paint.isFakeBoldText = true
        canvas.drawText("Total TechMech Cost (All Listed)", 55f, y + 20f, paint)
        canvas.drawText("₹$grandTotal", 470f, y + 20f, paint)

        pdfDocument.finishPage(page)

        val outputDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "exports").apply { mkdirs() }
        val file = File(outputDir, "TechMech_CrossCheck_Report.pdf")

        try {
            FileOutputStream(file).use { out ->
                pdfDocument.writeTo(out)
            }
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        file
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("PdfGenerator", "Failed to generate TechMech report PDF", e)
            null
        } finally {
            pdfDocument.close()
        }
    }
}
