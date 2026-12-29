package com.example.util

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.data.local.entity.AdminSettingsEntity
import com.example.data.local.entity.VoucherOrderEntity
import com.example.data.local.entity.VoucherStubEntry
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object StorageHelper {

    enum class SheetExportFormat(val label: String) {
        PDF("PDF Sheet"),
        PNG("PNG Grid Image")
    }

    private const val RECEIPT_MAX_WIDTH_PX = 600
    private const val RECEIPT_MAX_HEIGHT_PX = 1200
    private const val RECEIPT_JPEG_QUALITY = 60

    private const val GRID_COLUMNS = 4
    private const val GRID_ROWS_PER_PAGE = 10
    private const val CARDS_PER_PAGE = GRID_COLUMNS * GRID_ROWS_PER_PAGE
    private const val A4_WIDTH_PT = 595
    private const val A4_HEIGHT_PT = 842
    private const val PNG_PAGE_WIDTH_PX = 1240
    private const val PNG_PAGE_HEIGHT_PX = 1754

    fun safeExistingFile(path: String?): File? {
        if (path.isNullOrBlank()) return null
        return runCatching {
            File(path).takeIf { it.exists() && it.isFile && it.length() > 0L }
        }.getOrNull()
    }

    private const val TAG = "StorageHelper"
    private const val MAX_RAW_IMAGE_BYTES = 25L * 1024L * 1024L // 25 MB safety cap

    suspend fun copyPickedImageToInternalStorage(
        context: Context,
        sourceUri: Uri,
        subDirName: String,
        fileNamePrefix: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val targetDir = File(context.filesDir, subDirName).apply { mkdirs() }
        val targetFile = File(targetDir, "${fileNamePrefix}_${System.currentTimeMillis()}.jpg")
        val tempFile = File(context.cacheDir, "tmp_pick_${System.currentTimeMillis()}_${sourceUri.hashCode()}")
        val mimeType = runCatching { context.contentResolver.getType(sourceUri) }.getOrNull().orEmpty()
        var decodedBitmap: Bitmap? = null
        var scaledBitmap: Bitmap? = null
        var canvasBitmap: Bitmap? = null

        try {
            // 1. Copy URI stream ONCE into a local temp file so transient content:// URIs never fail on re-open.
            val copiedBytes = copyUriToTempFileWithFallbacks(context, sourceUri, tempFile)

            // 2. Primary decode: BitmapFactory from the buffered temp file (if copied).
            if (copiedBytes > 0L && tempFile.exists()) {
                decodedBitmap = tryDecodeWithBitmapFactory(tempFile)
            }

            // 3. Fallback A (API 28+): ImageDecoder from buffered temp file (handles HEIC/HEIF/AVIF/WebP + EXIF).
            if (decodedBitmap == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                copiedBytes > 0L && tempFile.exists()
            ) {
                decodedBitmap = tryDecodeWithImageDecoderFile(tempFile)
            }

            // 4. Fallback B (API 28+): ImageDecoder directly from ContentResolver source URI.
            if (decodedBitmap == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                decodedBitmap = tryDecodeWithImageDecoderUri(context, sourceUri)
            }

            // 5. Fallback C: ParcelFileDescriptor + BitmapFactory.decodeFileDescriptor.
            if (decodedBitmap == null) {
                decodedBitmap = tryDecodeWithFileDescriptor(context, sourceUri)
            }

            val sourceBitmap = decodedBitmap
                ?: throw IOException(
                    "Unable to read selected image" +
                        if (mimeType.isNotBlank()) " ($mimeType)." else "."
                )

            // 6. Scale proportionally within max receipt dimensions to prevent OOM & storage bloat.
            val widthScale = RECEIPT_MAX_WIDTH_PX.toFloat() / sourceBitmap.width.toFloat()
            val heightScale = RECEIPT_MAX_HEIGHT_PX.toFloat() / sourceBitmap.height.toFloat()
            val scale = minOf(1f, minOf(widthScale, heightScale))

            val resizedBitmap = if (scale < 1f) {
                val targetW = (sourceBitmap.width * scale).toInt().coerceAtLeast(1)
                val targetH = (sourceBitmap.height * scale).toInt().coerceAtLeast(1)
                scaledBitmap = Bitmap.createScaledBitmap(sourceBitmap, targetW, targetH, true)
                scaledBitmap
            } else {
                sourceBitmap
            }

            // 7. Draw onto an opaque white RGB canvas before JPEG export so PNG transparency never turns black.
            val bitmapToSave = if (resizedBitmap.hasAlpha() || resizedBitmap.config == Bitmap.Config.HARDWARE) {
                val softwareBitmap = Bitmap.createBitmap(
                    resizedBitmap.width.coerceAtLeast(1),
                    resizedBitmap.height.coerceAtLeast(1),
                    Bitmap.Config.RGB_565
                )
                canvasBitmap = softwareBitmap
                val drawSource = if (resizedBitmap.config == Bitmap.Config.HARDWARE) {
                    resizedBitmap.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    resizedBitmap
                }
                val canvas = Canvas(softwareBitmap)
                canvas.drawColor(Color.WHITE)
                canvas.drawBitmap(drawSource, 0f, 0f, null)
                if (drawSource !== resizedBitmap) {
                    runCatching { drawSource.recycle() }
                }
                softwareBitmap
            } else {
                resizedBitmap
            }

            FileOutputStream(targetFile).use { output ->
                val ok = bitmapToSave.compress(Bitmap.CompressFormat.JPEG, RECEIPT_JPEG_QUALITY, output)
                if (!ok) {
                    throw IOException("Could not compress receipt image.")
                }
            }
            Result.success(targetFile.absolutePath)
        } catch (t: Throwable) {
            runCatching { targetFile.delete() }
            Log.e(
                TAG,
                "Failed to read/process image uri=$sourceUri scheme=${sourceUri.scheme} mime=$mimeType: ${t.javaClass.simpleName}: ${t.message}",
                t
            )
            val message = if (t is OutOfMemoryError) {
                "Selected image was too large. Try a smaller screenshot."
            } else {
                t.message ?: "Unable to read selected image."
            }
            Result.failure(IOException(message, t))
        } finally {
            runCatching { tempFile.delete() }
            if (canvasBitmap != null && canvasBitmap !== scaledBitmap && canvasBitmap !== decodedBitmap) {
                runCatching { canvasBitmap.recycle() }
            }
            if (scaledBitmap != null && scaledBitmap !== decodedBitmap) {
                runCatching { scaledBitmap.recycle() }
            }
            runCatching { decodedBitmap?.recycle() }
        }
    }

    private fun copyUriToTempFileWithFallbacks(
        context: Context,
        sourceUri: Uri,
        tempFile: File
    ): Long {
        val resolver = context.contentResolver

        // Attempt 1: ContentResolver.openInputStream
        runCatching {
            resolver.openInputStream(sourceUri)?.use { input ->
                return copyStreamBounded(input, tempFile)
            }
        }.onFailure { err ->
            Log.w(TAG, "openInputStream failed for $sourceUri: ${err.javaClass.simpleName}: ${err.message}")
        }

        // Attempt 2: ContentResolver.openAssetFileDescriptor
        runCatching {
            resolver.openAssetFileDescriptor(sourceUri, "r")?.use { afd ->
                afd.createInputStream().use { input ->
                    return copyStreamBounded(input, tempFile)
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "openAssetFileDescriptor failed for $sourceUri: ${err.javaClass.simpleName}: ${err.message}")
        }

        // Attempt 3: ContentResolver.openFileDescriptor
        runCatching {
            resolver.openFileDescriptor(sourceUri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { input ->
                    return copyStreamBounded(input, tempFile)
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "openFileDescriptor failed for $sourceUri: ${err.javaClass.simpleName}: ${err.message}")
        }

        // Attempt 4: Direct file:// fallback
        if (sourceUri.scheme.equals("file", ignoreCase = true)) {
            val path = sourceUri.path
            if (!path.isNullOrBlank()) {
                runCatching {
                    val directFile = File(path)
                    if (directFile.exists() && directFile.canRead()) {
                        directFile.inputStream().use { input ->
                            return copyStreamBounded(input, tempFile)
                        }
                    }
                }.onFailure { err ->
                    Log.w(TAG, "Direct file read failed for $sourceUri: ${err.javaClass.simpleName}: ${err.message}")
                }
            }
        }

        return 0L
    }

    private fun copyStreamBounded(input: java.io.InputStream, dest: File): Long {
        var total = 0L
        val buffer = ByteArray(16 * 1024)
        FileOutputStream(dest).use { output ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > MAX_RAW_IMAGE_BYTES) {
                    throw IOException("Selected image exceeds 25 MB limit.")
                }
                output.write(buffer, 0, read)
            }
            output.flush()
        }
        return total
    }

    private fun tryDecodeWithBitmapFactory(file: File): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val rawWidth = bounds.outWidth
            val rawHeight = bounds.outHeight
            if (rawWidth <= 0 || rawHeight <= 0) {
                return null
            }

            var inSampleSize = 1
            while ((rawWidth / inSampleSize) > RECEIPT_MAX_WIDTH_PX * 2 ||
                (rawHeight / inSampleSize) > RECEIPT_MAX_HEIGHT_PX * 2
            ) {
                inSampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
        }.onFailure { err ->
            Log.w(TAG, "BitmapFactory decodeFile failed: ${err.javaClass.simpleName}: ${err.message}")
        }.getOrNull()
    }

    private fun tryDecodeWithImageDecoderFile(file: File): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return runCatching {
            val source = ImageDecoder.createSource(file)
            decodeWithImageDecoder(source)
        }.onFailure { err ->
            Log.w(TAG, "ImageDecoder file fallback failed: ${err.javaClass.simpleName}: ${err.message}")
        }.getOrNull()
    }

    private fun tryDecodeWithImageDecoderUri(context: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return runCatching {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            decodeWithImageDecoder(source)
        }.onFailure { err ->
            Log.w(TAG, "ImageDecoder URI fallback failed for $uri: ${err.javaClass.simpleName}: ${err.message}")
        }.getOrNull()
    }

    private fun decodeWithImageDecoder(source: ImageDecoder.Source): Bitmap {
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            if (w > 0 && h > 0) {
                val widthScale = (RECEIPT_MAX_WIDTH_PX * 2f) / w.toFloat()
                val heightScale = (RECEIPT_MAX_HEIGHT_PX * 2f) / h.toFloat()
                val scale = minOf(1f, minOf(widthScale, heightScale))
                if (scale < 1f) {
                    decoder.setTargetSize(
                        (w * scale).toInt().coerceAtLeast(1),
                        (h * scale).toInt().coerceAtLeast(1)
                    )
                }
            }
        }
    }

    private fun tryDecodeWithFileDescriptor(context: Context, uri: Uri): Bitmap? {
        return runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                val fd = pfd.fileDescriptor
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFileDescriptor(fd, null, bounds)
                val rawWidth = bounds.outWidth
                val rawHeight = bounds.outHeight
                if (rawWidth <= 0 || rawHeight <= 0) {
                    return null
                }
                runCatching { android.system.Os.lseek(fd, 0L, android.system.OsConstants.SEEK_SET) }
                var inSampleSize = 1
                while ((rawWidth / inSampleSize) > RECEIPT_MAX_WIDTH_PX * 2 ||
                    (rawHeight / inSampleSize) > RECEIPT_MAX_HEIGHT_PX * 2
                ) {
                    inSampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    this.inSampleSize = inSampleSize
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeFileDescriptor(fd, null, decodeOpts)
            }
        }.onFailure { err ->
            Log.w(TAG, "decodeFileDescriptor fallback failed for $uri: ${err.javaClass.simpleName}: ${err.message}")
        }.getOrNull()
    }

    data class ExportedFilesResult(
        val pdfFileName: String,
        val htmlFileName: String,
        val shareablePdfFile: File,
        val shareablePngFile: File? = null,
        val primaryFileName: String = pdfFileName,
        val format: SheetExportFormat = SheetExportFormat.PDF,
        val pageCount: Int = 1,
        val locationLabel: String
    )

    suspend fun exportVoucherStubPdfAndHtml(
        context: Context,
        order: VoucherOrderEntity
    ): Result<ExportedFilesResult> = exportVoucherSheet(
        context = context,
        order = order,
        format = SheetExportFormat.PDF
    )

    suspend fun exportVoucherSheet(
        context: Context,
        order: VoucherOrderEntity,
        format: SheetExportFormat
    ): Result<ExportedFilesResult> = withContext(Dispatchers.IO) {
        try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val baseName = "vouchers_sheet_order_${order.id}_$timestamp"
            val shareDir = File(context.filesDir, "vouchers").apply { mkdirs() }
            val stubEntries = runCatching { order.stubEntries() }.getOrDefault(emptyList())
            if (stubEntries.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("No voucher codes found in this order yet.")
                )
            }
            val totalPages = ((stubEntries.size - 1).coerceAtLeast(0) / CARDS_PER_PAGE) + 1

            when (format) {
                SheetExportFormat.PDF -> {
                    val pdfName = "$baseName.pdf"
                    val htmlName = "$baseName.html"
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

                    val savedToMediaStore = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                        runCatching {
                            writeBytesToMediaStoreDownloads(context, pdfName, "application/pdf", pdfBytes) &&
                                writeBytesToMediaStoreDownloads(
                                    context,
                                    htmlName,
                                    "text/html",
                                    htmlContent.toByteArray(Charsets.UTF_8)
                                )
                        }.getOrDefault(false)

                    val locationLabel = if (savedToMediaStore) {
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
                            primaryFileName = pdfName,
                            format = SheetExportFormat.PDF,
                            pageCount = totalPages,
                            locationLabel = locationLabel
                        )
                    )
                }

                SheetExportFormat.PNG -> {
                    val pageFiles = writeVoucherSheetPngPages(order, shareDir, baseName)
                    val firstFile = pageFiles.firstOrNull()
                        ?: return@withContext Result.failure(IOException("No PNG sheet pages generated."))

                    var savedAllToPublicDownloads = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    if (savedAllToPublicDownloads) {
                        for (pageFile in pageFiles) {
                            val ok = runCatching {
                                writeBytesToMediaStoreDownloads(
                                    context = context,
                                    fileName = pageFile.name,
                                    mimeType = "image/png",
                                    bytes = pageFile.readBytes()
                                )
                            }.getOrDefault(false)
                            if (!ok) {
                                savedAllToPublicDownloads = false
                                break
                            }
                        }
                    }

                    val locationLabel = if (savedAllToPublicDownloads) {
                        "Downloads folder"
                    } else {
                        val downloadsDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                            ?: File(context.filesDir, "downloads").apply { mkdirs() }
                        pageFiles.forEach { src ->
                            File(downloadsDir, src.name).writeBytes(src.readBytes())
                        }
                        "App Downloads folder"
                    }

                    Result.success(
                        ExportedFilesResult(
                            pdfFileName = firstFile.name,
                            htmlFileName = "",
                            shareablePdfFile = firstFile,
                            shareablePngFile = firstFile,
                            primaryFileName = firstFile.name,
                            format = SheetExportFormat.PNG,
                            pageCount = pageFiles.size,
                            locationLabel = locationLabel
                        )
                    )
                }
            }
        } catch (t: Throwable) {
            Result.failure(IOException(t.message ?: "Failed to export voucher sheet.", t))
        }
    }

    fun openOrSharePdf(context: Context, pdfFile: File): Result<Unit> =
        openOrShareFile(
            context = context,
            file = pdfFile,
            mimeType = "application/pdf",
            chooserTitle = "Open or Print Voucher Sheet PDF",
            preferViewFirst = true,
            noViewerMessage = "PDF saved to Downloads. Install a PDF viewer app to open it externally."
        )

    fun openOrSharePng(context: Context, pngFile: File): Result<Unit> =
        openOrShareFile(
            context = context,
            file = pngFile,
            mimeType = "image/png",
            chooserTitle = "Share or Print Voucher Grid PNG",
            preferViewFirst = false,
            noViewerMessage = "PNG sheet saved to Downloads. No compatible viewer or share app found."
        )

    private fun openOrShareFile(
        context: Context,
        file: File,
        mimeType: String,
        chooserTitle: String,
        preferViewFirst: Boolean,
        noViewerMessage: String
    ): Result<Unit> {
        return try {
            if (!file.exists() || file.length() <= 0L) {
                Toast.makeText(context, "Exported file could not be found.", Toast.LENGTH_SHORT).show()
                return Result.failure(IOException("Exported file is missing."))
            }

            // Ensure file lives in filesDir/vouchers so FileProvider can always grant a content:// URI
            val shareDir = File(context.filesDir, "vouchers").apply { mkdirs() }
            val providerFile = if (file.parentFile?.canonicalPath == shareDir.canonicalPath) {
                file
            } else {
                File(shareDir, file.name).also { target ->
                    if (!target.exists() || target.length() != file.length()) {
                        file.copyTo(target, overwrite = true)
                    }
                }
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                providerFile
            )
            val clipData = ClipData.newRawUri(providerFile.name, uri)

            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                this.clipData = clipData
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                this.clipData = clipData
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            val primaryIntent = if (preferViewFirst) viewIntent else shareIntent
            val secondaryIntent = if (preferViewFirst) shareIntent else viewIntent

            val chooser = Intent.createChooser(primaryIntent, chooserTitle).apply {
                putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(secondaryIntent))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            try {
                context.startActivity(chooser)
                Result.success(Unit)
            } catch (_: ActivityNotFoundException) {
                try {
                    val fallbackShare = Intent.createChooser(shareIntent, chooserTitle).apply {
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(fallbackShare)
                    Result.success(Unit)
                } catch (t: Throwable) {
                    Toast.makeText(context, noViewerMessage, Toast.LENGTH_LONG).show()
                    Result.failure(t)
                }
            }
        } catch (t: Throwable) {
            Toast.makeText(context, noViewerMessage, Toast.LENGTH_LONG).show()
            Result.failure(t)
        }
    }

    private fun writeVoucherPdfWithAndroidSdk(order: VoucherOrderEntity, targetFile: File) {
        val document = PdfDocument()
        try {
            val stubEntries = order.stubEntries()
            val totalPages = ((stubEntries.size - 1).coerceAtLeast(0) / CARDS_PER_PAGE) + 1

            for (pageIndex in 0 until totalPages) {
                val pageInfo = PdfDocument.PageInfo.Builder(
                    A4_WIDTH_PT,
                    A4_HEIGHT_PT,
                    pageIndex + 1
                ).create()
                val page = document.startPage(pageInfo)
                val canvas: Canvas = page.canvas
                drawCutReadyGridPage(
                    canvas = canvas,
                    pageWidth = A4_WIDTH_PT.toFloat(),
                    pageHeight = A4_HEIGHT_PT.toFloat(),
                    order = order,
                    stubEntries = stubEntries,
                    pageIndex = pageIndex,
                    totalPages = totalPages
                )
                document.finishPage(page)
            }

            FileOutputStream(targetFile).use { fos ->
                document.writeTo(fos)
            }
        } finally {
            runCatching { document.close() }
        }
    }

    private fun writeVoucherSheetPngPages(
        order: VoucherOrderEntity,
        outputDir: File,
        baseName: String
    ): List<File> {
        val stubEntries = order.stubEntries()
        val totalPages = ((stubEntries.size - 1).coerceAtLeast(0) / CARDS_PER_PAGE) + 1
        val scaleFactor = PNG_PAGE_WIDTH_PX.toFloat() / A4_WIDTH_PT.toFloat()
        val outputFiles = mutableListOf<File>()

        for (pageIndex in 0 until totalPages) {
            val bitmap = Bitmap.createBitmap(
                PNG_PAGE_WIDTH_PX,
                PNG_PAGE_HEIGHT_PX,
                Bitmap.Config.ARGB_8888
            )
            try {
                val canvas = Canvas(bitmap)
                canvas.save()
                canvas.scale(scaleFactor, scaleFactor)
                drawCutReadyGridPage(
                    canvas = canvas,
                    pageWidth = A4_WIDTH_PT.toFloat(),
                    pageHeight = A4_HEIGHT_PT.toFloat(),
                    order = order,
                    stubEntries = stubEntries,
                    pageIndex = pageIndex,
                    totalPages = totalPages
                )
                canvas.restore()

                val pageSuffix = if (totalPages > 1) "_page${pageIndex + 1}" else ""
                val file = File(outputDir, "${baseName}${pageSuffix}.png")
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                outputFiles.add(file)
            } finally {
                bitmap.recycle()
            }
        }
        return outputFiles
    }

    private fun drawCutReadyGridPage(
        canvas: Canvas,
        pageWidth: Float,
        pageHeight: Float,
        order: VoucherOrderEntity,
        stubEntries: List<VoucherStubEntry>,
        pageIndex: Int,
        totalPages: Int
    ) {
        canvas.drawColor(Color.WHITE)

        val margin = 16f
        val topBannerHeight = 24f
        val colGap = 5f
        val rowGap = 5f
        val contentTop = margin + topBannerHeight
        val cardWidth = (pageWidth - margin * 2 - colGap * (GRID_COLUMNS - 1)) / GRID_COLUMNS
        val cardHeight = (pageHeight - contentTop - margin - rowGap * (GRID_ROWS_PER_PAGE - 1)) / GRID_ROWS_PER_PAGE

        val sheetTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 9.5f
            textAlign = Paint.Align.LEFT
        }
        val sheetMetaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textSize = 8f
            textAlign = Paint.Align.RIGHT
        }
        val cutBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
            pathEffect = DashPathEffect(floatArrayOf(4f, 3f), 0f)
        }
        val fillPaint = Paint().apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val headerBandPaint = Paint().apply {
            color = Color.rgb(240, 244, 248)
            style = Paint.Style.FILL
        }
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 7.2f
            textAlign = Paint.Align.LEFT
        }
        val barangayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textSize = 5.8f
            textAlign = Paint.Align.LEFT
        }
        val pricePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 9.8f
            textAlign = Paint.Align.RIGHT
        }
        val codePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textSize = 13.5f
            textAlign = Paint.Align.CENTER
        }
        val promoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 6.8f
            textAlign = Paint.Align.CENTER
        }
        val portalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textSize = 5.5f
            textAlign = Paint.Align.LEFT
        }
        val indexPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textSize = 5.8f
            textAlign = Paint.Align.RIGHT
        }

        val headerName = order.hotspotHeaderName.ifBlank { AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER }
        val barangayLabel = order.originBarangay.ifBlank { "Hotspot" }
        val sheetHeader = "$headerName • $barangayLabel • Order #${order.id} (${stubEntries.size} pcs)"
        canvas.drawText(sheetHeader, margin, margin + 12f, sheetTitlePaint)
        canvas.drawText(
            "Page ${pageIndex + 1}/$totalPages • Cut along dashed lines",
            pageWidth - margin,
            margin + 12f,
            sheetMetaPaint
        )

        val startIdx = pageIndex * CARDS_PER_PAGE
        val endIdx = (startIdx + CARDS_PER_PAGE).coerceAtMost(stubEntries.size)

        for (i in startIdx until endIdx) {
            val entry = stubEntries[i]
            val localIdx = i - startIdx
            val col = localIdx % GRID_COLUMNS
            val row = localIdx / GRID_COLUMNS
            val left = margin + col * (cardWidth + colGap)
            val top = contentTop + row * (cardHeight + rowGap)
            val right = left + cardWidth
            val bottom = top + cardHeight

            val cardRect = RectF(left, top, right, bottom)
            canvas.drawRect(cardRect, fillPaint)
            canvas.drawRect(left, top, right, top + 18f, headerBandPaint)
            canvas.drawRect(cardRect, cutBorderPaint)

            val pad = 5f
            val priceText = formatShortPeso(entry.unitPrice)
            val durationLabel = VoucherOrderEntity.extractDurationLabel(entry.promoTitle)
                .ifBlank { entry.promoTitle }

            // Header + Barangay
            canvas.drawText(headerName.take(15), left + pad, top + 8.5f, headerPaint)
            canvas.drawText(barangayLabel.take(20), left + pad, top + 15.5f, barangayPaint)
            // Price top-right (72.6% of 13.5f voucher code size)
            canvas.drawText(priceText, right - pad, top + 12f, pricePaint)

            // Centered bold voucher code
            val centerX = (left + right) / 2f
            canvas.drawText(entry.code, centerX, top + cardHeight * 0.56f, codePaint)

            // Promo / Duration
            canvas.drawText(durationLabel.take(22), centerX, top + cardHeight * 0.75f, promoPaint)

            // Login portal instructions + ticket index
            canvas.drawText("Connect WiFi -> Open browser", left + pad, bottom - 4.5f, portalPaint)
            canvas.drawText("#${i + 1}", right - pad, bottom - 4.5f, indexPaint)
        }
    }

    fun buildPureKotlinVoucherPdfBytes(order: VoucherOrderEntity): ByteArray {
        val pageWidth = A4_WIDTH_PT.toFloat()
        val pageHeight = A4_HEIGHT_PT.toFloat()
        val margin = 16f
        val topBannerHeight = 24f
        val contentTop = margin + topBannerHeight
        val colGap = 5f
        val rowGap = 5f

        val cardWidth = (pageWidth - margin * 2 - colGap * (GRID_COLUMNS - 1)) / GRID_COLUMNS
        val cardHeight = (pageHeight - contentTop - margin - rowGap * (GRID_ROWS_PER_PAGE - 1)) / GRID_ROWS_PER_PAGE

        val stubEntries = order.stubEntries()
        val headerName = order.hotspotHeaderName.ifBlank { AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER }
        val barangayLabel = order.originBarangay.ifBlank { "Hotspot" }
        val totalPages = ((stubEntries.size - 1).coerceAtLeast(0) / CARDS_PER_PAGE) + 1

        // Object IDs: 1=Catalog, 2=Pages, 3=Helvetica-Bold, 4=Courier-Bold, 5=Helvetica
        val objects = mutableListOf<String>()
        val pageIds = (0 until totalPages).map { 6 + it * 2 }

        objects.add("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        objects.add(
            "2 0 obj\n<< /Type /Pages /Kids [${pageIds.joinToString(" ") { "$it 0 R" }}] /Count $totalPages >>\nendobj\n"
        )
        objects.add("3 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>\nendobj\n")
        objects.add("4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Courier-Bold >>\nendobj\n")
        objects.add("5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n")

        for (pageIndex in 0 until totalPages) {
            val pageId = 6 + pageIndex * 2
            val contentId = pageId + 1
            val startIdx = pageIndex * CARDS_PER_PAGE
            val endIdx = (startIdx + CARDS_PER_PAGE).coerceAtMost(stubEntries.size)

            val stream = buildString {
                // Sheet header
                val sheetHeader = "$headerName - $barangayLabel - Order #${order.id} (${stubEntries.size} pcs)"
                appendLine(
                    "BT /F1 9.5 Tf 0 0 0 rg %.2f %.2f Td (%s) Tj ET".format(
                        Locale.US, margin, pageHeight - (margin + 12f), escapePdfText(sheetHeader)
                    )
                )
                val pageMeta = "Page ${pageIndex + 1}/$totalPages - Cut along dashed lines"
                appendLine(
                    "BT /F3 8 Tf 0.2 0.2 0.2 rg %.2f %.2f Td (%s) Tj ET".format(
                        Locale.US, pageWidth - margin - pageMeta.length * 4f, pageHeight - (margin + 12f), escapePdfText(pageMeta)
                    )
                )

                for (i in startIdx until endIdx) {
                    val entry = stubEntries[i]
                    val localIdx = i - startIdx
                    val col = localIdx % GRID_COLUMNS
                    val row = localIdx / GRID_COLUMNS
                    val left = margin + col * (cardWidth + colGap)
                    val topFromTop = contentTop + row * (cardHeight + rowGap)
                    val pdfBottom = pageHeight - (topFromTop + cardHeight)
                    val pdfTop = pageHeight - topFromTop

                    val priceText = formatShortPeso(entry.unitPrice)
                    val durationLabel = VoucherOrderEntity.extractDurationLabel(entry.promoTitle)
                        .ifBlank { entry.promoTitle }

                    // Dashed cut-ready border
                    appendLine(
                        "q [4 3] 0 d 0.9 w 0 0 0 RG %.2f %.2f %.2f %.2f re S Q".format(
                            Locale.US, left, pdfBottom, cardWidth, cardHeight
                        )
                    )
                    // Header name + Barangay + Price
                    appendLine(
                        "BT /F1 7 Tf 0 0 0 rg %.2f %.2f Td (%s) Tj ET".format(
                            Locale.US, left + 5f, pdfTop - 9f, escapePdfText(headerName.take(15))
                        )
                    )
                    appendLine(
                        "BT /F3 5.8 Tf 0.25 0.25 0.25 rg %.2f %.2f Td (%s) Tj ET".format(
                            Locale.US, left + 5f, pdfTop - 16f, escapePdfText(barangayLabel.take(20))
                        )
                    )
                    appendLine(
                        "BT /F1 9.8 Tf 0 0 0 rg %.2f %.2f Td (%s) Tj ET".format(
                            Locale.US, left + cardWidth - 5f - priceText.length * 5.6f, pdfTop - 12f, escapePdfText(priceText)
                        )
                    )
                    // Centered bold voucher code
                    val codeX = left + (cardWidth - entry.code.length * 8f) / 2f
                    appendLine(
                        "BT /F2 13.5 Tf 0 0 0 rg %.2f %.2f Td (%s) Tj ET".format(
                            Locale.US, codeX, pdfBottom + cardHeight * 0.42f, escapePdfText(entry.code)
                        )
                    )
                    // Promo / Duration
                    val durText = durationLabel.take(22)
                    val durX = left + (cardWidth - durText.length * 3.8f) / 2f
                    appendLine(
                        "BT /F1 6.8 Tf 0 0 0 rg %.2f %.2f Td (%s) Tj ET".format(
                            Locale.US, durX, pdfBottom + cardHeight * 0.24f, escapePdfText(durText)
                        )
                    )
                    // Login portal instructions + ticket index
                    appendLine(
                        "BT /F3 5.5 Tf 0.25 0.25 0.25 rg %.2f %.2f Td (%s) Tj ET".format(
                            Locale.US, left + 5f, pdfBottom + 5f, escapePdfText("Connect WiFi -> Open browser")
                        )
                    )
                    val idxStr = "#${i + 1}"
                    appendLine(
                        "BT /F2 5.8 Tf 0.25 0.25 0.25 rg %.2f %.2f Td (%s) Tj ET".format(
                            Locale.US, left + cardWidth - 5f - idxStr.length * 3.6f, pdfBottom + 5f, escapePdfText(idxStr)
                        )
                    )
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

    private fun formatShortPeso(amount: Double): String {
        return "PHP ${"%.2f".format(Locale.US, amount)}"
    }

    private fun escapePdfText(raw: String): String = raw
        .replace("₱", "PHP ")
        .replace("•", "-")
        .replace("→", "->")
        .replace("\\", "\\\\")
        .replace("(", "\\(")
        .replace(")", "\\)")

    fun formatPrintableHtml(order: VoucherOrderEntity): String {
        val headerName = escapeHtml(
            order.hotspotHeaderName.ifBlank { AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER }
        )
        val barangayLabel = escapeHtml(order.originBarangay.ifBlank { "Hotspot" })
        val commentLabel = escapeHtml(order.mikrotikComment.ifBlank { "vc-${order.id}" })
        val stubEntries = order.stubEntries()

        return buildString {
            appendLine("<!DOCTYPE html>")
            appendLine("<html lang=\"en\"><head><meta charset=\"UTF-8\">")
            appendLine("<title>Printable Voucher Sheet - Order #${order.id}</title>")
            appendLine("<style>")
            appendLine("body { font-family: Arial, sans-serif; margin: 12px; background: #fff; color: #000; }")
            appendLine(".sheet-title { display: flex; justify-content: space-between; font-size: 12px; font-weight: 700; margin-bottom: 8px; }")
            appendLine(".grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 6px; }")
            appendLine(".stub { display: flex; flex-direction: column; justify-content: space-between; border: 1.5px dashed #000; padding: 6px; height: 84px; break-inside: avoid; background: #fff; }")
            appendLine(".top-row { display: flex; justify-content: space-between; align-items: flex-start; border-bottom: 1px solid #e5e7eb; padding-bottom: 3px; }")
            appendLine(".header { font-weight: 700; font-size: 10px; line-height: 1.1; }")
            appendLine(".barangay { font-size: 8px; color: #4b5563; }")
            appendLine(".price { font-weight: 800; font-size: 11px; white-space: nowrap; }")
            appendLine(".code { text-align: center; font-family: monospace; font-weight: 800; font-size: 17px; letter-spacing: 1.5px; margin: 2px 0; }")
            appendLine(".promo { text-align: center; font-weight: 700; font-size: 9px; }")
            appendLine(".footer { display: flex; justify-content: space-between; font-size: 7.5px; color: #374151; }")
            appendLine("@media print { body { margin: 6mm; } }")
            appendLine("</style></head><body>")
            appendLine("<div class=\"sheet-title\"><span>$headerName &bull; $barangayLabel &bull; $commentLabel (${stubEntries.size} pcs)</span><span>Cut along dashed lines</span></div>")
            appendLine("<div class=\"grid\">")
            stubEntries.forEachIndexed { index, entry ->
                val priceLabel = "PHP ${"%.2f".format(Locale.US, entry.unitPrice)}"
                val duration = escapeHtml(
                    VoucherOrderEntity.extractDurationLabel(entry.promoTitle).ifBlank { entry.promoTitle }
                )
                appendLine("<div class=\"stub\">")
                appendLine("  <div class=\"top-row\">")
                appendLine("    <div><div class=\"header\">$headerName</div><div class=\"barangay\">$barangayLabel</div></div>")
                appendLine("    <div class=\"price\">$priceLabel</div>")
                appendLine("  </div>")
                appendLine("  <div class=\"code\">${escapeHtml(entry.code)}</div>")
                appendLine("  <div class=\"promo\">$duration</div>")
                appendLine("  <div class=\"footer\"><span>Connect WiFi &rarr; Open browser</span><span>[${index + 1}]</span></div>")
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
