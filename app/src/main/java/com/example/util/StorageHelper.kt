package com.example.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.local.entity.AdminSettingsEntity
import com.example.data.local.entity.VoucherOrderEntity
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object StorageHelper {

    suspend fun copyPickedImageToInternalStorage(
        context: Context,
        sourceUri: Uri,
        subDirName: String,
        fileNamePrefix: String
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val targetDir = File(context.filesDir, subDirName).apply { mkdirs() }
            val targetFile = File(targetDir, "${fileNamePrefix}_${System.currentTimeMillis()}.jpg")
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                targetFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext Result.failure(IOException("Unable to read selected image."))
            Result.success(targetFile.absolutePath)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    data class ExportedFilesResult(
        val pdfFileName: String,
        val htmlFileName: String,
        val shareablePdfFile: File,
        val locationLabel: String
    )

    suspend fun exportVoucherStubPdfAndHtml(
        context: Context,
        order: VoucherOrderEntity
    ): Result<ExportedFilesResult> = withContext(Dispatchers.IO) {
        try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val baseName = "vouchers_order_${order.id}_$timestamp"
            val pdfName = "$baseName.pdf"
            val htmlName = "$baseName.html"

            val shareDir = File(context.filesDir, "vouchers").apply { mkdirs() }
            val sharePdfFile = File(shareDir, pdfName)

            val nativeSuccess = runCatching {
                writeVoucherPdfWithAndroidSdk(order, sharePdfFile)
                sharePdfFile.exists() && sharePdfFile.length() > 100L
            }.getOrDefault(false)

            if (!nativeSuccess) {
                sharePdfFile.writeBytes(buildPureKotlinVoucherPdfBytes(order))
            }

            val htmlContent = formatPrintableHtml(order)
            val pdfBytes = sharePdfFile.readBytes()

            val locationLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                writeBytesToMediaStoreDownloads(context, pdfName, "application/pdf", pdfBytes) &&
                writeBytesToMediaStoreDownloads(
                    context,
                    htmlName,
                    "text/html",
                    htmlContent.toByteArray(Charsets.UTF_8)
                )
            ) {
                "Downloads folder"
            } else {
                val downloadsDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: File(context.filesDir, "downloads").apply { mkdirs() }
                File(downloadsDir, pdfName).writeBytes(pdfBytes)
                File(downloadsDir, htmlName).writeText(htmlContent)
                "App Downloads folder"
            }

            Result.success(
                ExportedFilesResult(
                    pdfFileName = pdfName,
                    htmlFileName = htmlName,
                    shareablePdfFile = sharePdfFile,
                    locationLabel = locationLabel
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun openOrSharePdf(context: Context, pdfFile: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pdfFile
        )
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(viewIntent, "Open or Print Voucher PDF").apply {
            putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(shareIntent))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(chooser)
        }
    }

    private fun writeVoucherPdfWithAndroidSdk(order: VoucherOrderEntity, targetFile: File) {
        val document = PdfDocument()
        try {
            // A4 portrait at 72 DPI: 595 x 842
            val pageWidth = 595
            val pageHeight = 842
            val margin = 24f
            val colGap = 12f
            val rowGap = 10f
            val columns = 2
            val rowsPerPage = 7
            val cardsPerPage = columns * rowsPerPage

            val cardWidth = (pageWidth - margin * 2 - colGap * (columns - 1)) / columns
            val cardHeight = (pageHeight - margin * 2 - rowGap * (rowsPerPage - 1)) / rowsPerPage

            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                style = Paint.Style.STROKE
                strokeWidth = 1.5f
            }
            val dashedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                style = Paint.Style.STROKE
                strokeWidth = 1f
                pathEffect = DashPathEffect(floatArrayOf(4f, 4f), 0f)
            }
            val fillPaint = Paint().apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }
            val pricePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = 11f
                textAlign = Paint.Align.CENTER
            }
            val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = 11f
                textAlign = Paint.Align.LEFT
            }
            val codePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textSize = 21f
                textAlign = Paint.Align.CENTER
            }
            val commentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.DKGRAY
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
                textSize = 7.5f
                textAlign = Paint.Align.LEFT
            }
            val indexPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.DKGRAY
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textSize = 8f
                textAlign = Paint.Align.RIGHT
            }

            val codes = order.codesList()
            val headerName = order.hotspotHeaderName.ifBlank { AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER }
            val priceLabel = "PHP ${"%.2f".format(Locale.US, order.unitPrice)}"
            val commentLabel = order.mikrotikComment.ifBlank { "vc-${order.id}" }

            val totalPages = ((codes.size - 1).coerceAtLeast(0) / cardsPerPage) + 1
            for (pageIndex in 0 until totalPages) {
                val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageIndex + 1).create()
                val page = document.startPage(pageInfo)
                val canvas: Canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                val startIdx = pageIndex * cardsPerPage
                val endIdx = (startIdx + cardsPerPage).coerceAtMost(codes.size)

                for (i in startIdx until endIdx) {
                    val localIdx = i - startIdx
                    val col = localIdx % columns
                    val row = localIdx / columns
                    val left = margin + col * (cardWidth + colGap)
                    val top = margin + row * (cardHeight + rowGap)
                    val right = left + cardWidth
                    val bottom = top + cardHeight

                    // Card background & outer solid black border
                    canvas.drawRect(left, top, right, bottom, fillPaint)
                    canvas.drawRect(left, top, right, bottom, borderPaint)

                    // Left stub strip separated by vertical dashed line
                    val stubWidth = 34f
                    val dividerX = left + stubWidth
                    canvas.drawLine(dividerX, top + 3f, dividerX, bottom - 3f, dashedPaint)

                    // Rotated vertical price inside left stub strip
                    canvas.save()
                    val centerStubX = left + stubWidth / 2f
                    val centerStubY = top + cardHeight / 2f
                    canvas.rotate(-90f, centerStubX, centerStubY)
                    val priceBaselineOffset = -(pricePaint.descent() + pricePaint.ascent()) / 2f
                    canvas.drawText(priceLabel, centerStubX, centerStubY + priceBaselineOffset, pricePaint)
                    canvas.restore()

                    // Right main voucher body
                    val bodyLeft = dividerX + 8f
                    val bodyRight = right - 8f
                    val bodyCenterX = (dividerX + right) / 2f

                    // Top-left bold header: Hotspot/Vendo Name
                    canvas.drawText(headerName, bodyLeft, top + 17f, headerPaint)

                    // Center large bold voucher code
                    val codeBaselineOffset = -(codePaint.descent() + codePaint.ascent()) / 2f
                    canvas.drawText(
                        codes[i],
                        bodyCenterX,
                        top + cardHeight / 2f + codeBaselineOffset + 1f,
                        codePaint
                    )

                    // Bottom-left small text: MikroTik comment with date
                    canvas.drawText(commentLabel, bodyLeft, bottom - 7f, commentPaint)

                    // Bottom-right small text: Ticket index number [1], [2], ...
                    canvas.drawText("[${i + 1}]", bodyRight, bottom - 7f, indexPaint)
                }

                document.finishPage(page)
            }

            FileOutputStream(targetFile).use { fos ->
                document.writeTo(fos)
            }
        } finally {
            runCatching { document.close() }
        }
    }

    fun buildPureKotlinVoucherPdfBytes(order: VoucherOrderEntity): ByteArray {
        val pageWidth = 595f
        val pageHeight = 842f
        val margin = 24f
        val colGap = 12f
        val rowGap = 10f
        val columns = 2
        val rowsPerPage = 7
        val cardsPerPage = columns * rowsPerPage

        val cardWidth = (pageWidth - margin * 2 - colGap * (columns - 1)) / columns
        val cardHeight = (pageHeight - margin * 2 - rowGap * (rowsPerPage - 1)) / rowsPerPage

        val codes = order.codesList()
        val headerName = order.hotspotHeaderName.ifBlank { AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER }
        val priceLabel = "PHP ${"%.2f".format(Locale.US, order.unitPrice)}"
        val commentLabel = order.mikrotikComment.ifBlank { "vc-${order.id}" }

        val totalPages = ((codes.size - 1).coerceAtLeast(0) / cardsPerPage) + 1

        // Object IDs: 1=Catalog, 2=Pages, 3=Helvetica-Bold, 4=Courier-Bold, 5=Courier
        // Then for each page p (0..totalPages-1): pageObjId = 6 + p*2, contentObjId = 7 + p*2
        val objects = mutableListOf<String>()
        val pageIds = (0 until totalPages).map { 6 + it * 2 }

        objects.add("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        objects.add(
            "2 0 obj\n<< /Type /Pages /Kids [${pageIds.joinToString(" ") { "$it 0 R" }}] /Count $totalPages >>\nendobj\n"
        )
        objects.add("3 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>\nendobj\n")
        objects.add("4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Courier-Bold >>\nendobj\n")
        objects.add("5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Courier >>\nendobj\n")

        for (pageIndex in 0 until totalPages) {
            val pageId = 6 + pageIndex * 2
            val contentId = pageId + 1
            val startIdx = pageIndex * cardsPerPage
            val endIdx = (startIdx + cardsPerPage).coerceAtMost(codes.size)

            val stream = buildString {
                for (i in startIdx until endIdx) {
                    val localIdx = i - startIdx
                    val col = localIdx % columns
                    val row = localIdx / columns
                    val left = margin + col * (cardWidth + colGap)
                    val topFromTop = margin + row * (cardHeight + rowGap)
                    val pdfBottom = pageHeight - (topFromTop + cardHeight)
                    val pdfTop = pageHeight - topFromTop
                    val stubWidth = 34f
                    val dividerX = left + stubWidth

                    // Outer black border
                    appendLine("q 1.5 w 0 0 0 RG %.2f %.2f %.2f %.2f re S Q".format(
                        Locale.US, left, pdfBottom, cardWidth, cardHeight
                    ))
                    // Vertical dashed stub line
                    appendLine("q [4 4] 0 d 1 w 0 0 0 RG %.2f %.2f m %.2f %.2f l S Q".format(
                        Locale.US, dividerX, pdfBottom + 3f, dividerX, pdfTop - 3f
                    ))
                    // Rotated price on left stub (bottom-to-top)
                    val approxPriceWidth = priceLabel.length * 5.8f
                    val priceX = left + stubWidth / 2f + 3.5f
                    val priceY = pdfBottom + (cardHeight - approxPriceWidth) / 2f
                    appendLine("BT /F1 10 Tf 0 0 0 rg 0 1 -1 0 %.2f %.2f Tm (%s) Tj ET".format(
                        Locale.US, priceX, priceY, escapePdfText(priceLabel)
                    ))
                    // Header name top-left
                    val bodyLeft = dividerX + 8f
                    appendLine("BT /F1 11 Tf 0 0 0 rg %.2f %.2f Td (%s) Tj ET".format(
                        Locale.US, bodyLeft, pdfTop - 17f, escapePdfText(headerName)
                    ))
                    // Centered large voucher code
                    val code = codes[i]
                    val approxCodeWidth = code.length * 12.6f
                    val codeX = dividerX + ((left + cardWidth - dividerX) - approxCodeWidth) / 2f
                    val codeY = pdfBottom + cardHeight / 2f - 7f
                    appendLine("BT /F2 21 Tf 0 0 0 rg %.2f %.2f Td (%s) Tj ET".format(
                        Locale.US, codeX, codeY, escapePdfText(code)
                    ))
                    // Bottom-left MikroTik comment
                    appendLine("BT /F3 7.5 Tf 0.2 0.2 0.2 rg %.2f %.2f Td (%s) Tj ET".format(
                        Locale.US, bodyLeft, pdfBottom + 7f, escapePdfText(commentLabel)
                    ))
                    // Bottom-right index [1]
                    val indexStr = "[${i + 1}]"
                    val indexX = left + cardWidth - 8f - (indexStr.length * 4.8f)
                    appendLine("BT /F2 8 Tf 0.2 0.2 0.2 rg %.2f %.2f Td (%s) Tj ET".format(
                        Locale.US, indexX, pdfBottom + 7f, escapePdfText(indexStr)
                    ))
                }
            }

            val streamBytes = stream.toByteArray(Charsets.ISO_8859_1)
            objects.add(
                "$pageId 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] " +
                    "/Resources << /Font << /F1 3 0 R /F2 4 0 R /F3 5 0 R >> >> " +
                    "/Contents $contentId 0 R >>\nendobj\n"
            )
            objects.add(
                "$contentId 0 obj\n<< /Length ${streamBytes.size} >>\nstream\n$stream\nendstream\nendobj\n"
            )
        }

        val pdfBuilder = StringBuilder("%PDF-1.4\n")
        val offsets = mutableListOf(0)
        for (obj in objects) {
            offsets.add(pdfBuilder.length)
            pdfBuilder.append(obj)
        }

        val xrefOffset = pdfBuilder.length
        pdfBuilder.append("xref\n0 ${objects.size + 1}\n")
        pdfBuilder.append("0000000000 65535 f \n")
        for (i in 1..objects.size) {
            pdfBuilder.append(String.format(Locale.US, "%010d 00000 n \n", offsets[i]))
        }
        pdfBuilder.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\n")
        pdfBuilder.append("startxref\n$xrefOffset\n%%EOF\n")

        return pdfBuilder.toString().toByteArray(Charsets.ISO_8859_1)
    }

    private fun escapePdfText(raw: String): String = raw
        .replace("\\", "\\\\")
        .replace("(", "\\(")
        .replace(")", "\\)")

    fun formatPrintableHtml(order: VoucherOrderEntity): String {
        val headerName = escapeHtml(
            order.hotspotHeaderName.ifBlank { AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER }
        )
        val priceLabel = "PHP ${"%.2f".format(Locale.US, order.unitPrice)}"
        val commentLabel = escapeHtml(order.mikrotikComment.ifBlank { "vc-${order.id}" })
        val codes = order.codesList()

        return buildString {
            appendLine("<!DOCTYPE html>")
            appendLine("<html lang=\"en\"><head><meta charset=\"UTF-8\">")
            appendLine("<title>Voucher Sheet - Order #${order.id}</title>")
            appendLine("<style>")
            appendLine("body { font-family: Arial, sans-serif; margin: 16px; background: #fff; color: #000; }")
            appendLine(".grid { display: grid; grid-template-columns: repeat(2, 1fr); gap: 10px; }")
            appendLine(".stub { display: flex; border: 2px solid #000; height: 96px; break-inside: avoid; background: #fff; }")
            appendLine(".left-strip { width: 34px; border-right: 1.5px dashed #000; display: flex; align-items: center; justify-content: center; }")
            appendLine(".price { transform: rotate(-90deg); white-space: nowrap; font-weight: 700; font-size: 11px; }")
            appendLine(".main { flex: 1; display: flex; flex-direction: column; justify-content: space-between; padding: 8px 10px; }")
            appendLine(".header { font-weight: 700; font-size: 12px; }")
            appendLine(".code { text-align: center; font-family: monospace; font-weight: 800; font-size: 22px; letter-spacing: 2px; }")
            appendLine(".footer { display: flex; justify-content: space-between; font-family: monospace; font-size: 9px; color: #333; }")
            appendLine("@media print { body { margin: 8mm; } }")
            appendLine("</style></head><body>")
            appendLine("<div class=\"grid\">")
            codes.forEachIndexed { index, code ->
                appendLine("<div class=\"stub\">")
                appendLine("  <div class=\"left-strip\"><span class=\"price\">$priceLabel</span></div>")
                appendLine("  <div class=\"main\">")
                appendLine("    <div class=\"header\">$headerName</div>")
                appendLine("    <div class=\"code\">${escapeHtml(code)}</div>")
                appendLine("    <div class=\"footer\"><span>$commentLabel</span><span>[${index + 1}]</span></div>")
                appendLine("  </div>")
                appendLine("</div>")
            }
            appendLine("</div></body></html>")
        }
    }

    private fun escapeHtml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    private fun writeBytesToMediaStoreDownloads(
        context: Context,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return false
        return try {
            resolver.openOutputStream(uri)?.use { stream ->
                stream.write(bytes)
            } ?: throw IOException("Could not open output stream for $fileName.")

            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }
}
