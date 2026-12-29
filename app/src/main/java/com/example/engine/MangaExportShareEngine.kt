package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.model.MangaPage
import com.example.model.MangaProject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class MangaExportFormat(val id: String, val label: String, val extension: String, val mimeType: String) {
    PNG("PNG", "PNG", "png", "image/png"),
    JPG("JPG", "JPG", "jpg", "image/jpeg"),
    PDF("PDF", "PDF", "pdf", "application/pdf"),
    ZIP("ZIP", "ZIP (Páginas)", "zip", "application/zip")
}

enum class MangaExportScope(val id: String, val labelPt: String) {
    ACTIVE_PAGE("ACTIVE_PAGE", "Página Atual"),
    ALL_PAGES("ALL_PAGES", "Todas as Páginas")
}

data class MangaExportResult(
    val success: Boolean,
    val message: String,
    val outputUri: Uri? = null,
    val outputFile: File? = null
)

/**
 * Isolated Manga Export & Share Engine supporting PNG, JPG, PDF, and ZIP
 * via Storage Access Framework (`OpenDocumentTree`), `MediaStore` fallback, and `FileProvider` Share Sheet.
 */
object MangaExportShareEngine {

    fun renderFullPageBitmap(
        context: Context?,
        project: MangaProject,
        page: MangaPage,
        maxDimensionPx: Int = 4096
    ): Bitmap {
        val lowRamCap = if (HardwareCapabilitiesEngine.currentProfile.isLowRamDevice) {
            minOf(maxDimensionPx, 2048)
        } else {
            maxDimensionPx
        }
        val attempts = listOf(lowRamCap, minOf(lowRamCap, 2048), 1280).distinct()
        var lastError: OutOfMemoryError? = null
        for (targetMax in attempts) {
            try {
                return renderFullPageBitmapInternal(context, project, page, targetMax)
            } catch (oom: OutOfMemoryError) {
                lastError = oom
                KodanimaBitmapPool.clear()
                MangaLayerCompositor.clearCache()
            }
        }
        throw lastError ?: OutOfMemoryError("Memória insuficiente para renderizar a página.")
    }

    private fun renderFullPageBitmapInternal(
        context: Context?,
        project: MangaProject,
        page: MangaPage,
        maxDimensionPx: Int
    ): Bitmap {
        val maxSide = maxOf(page.widthPx, page.heightPx).coerceAtLeast(1)
        val scale = if (maxSide > maxDimensionPx) maxDimensionPx.toFloat() / maxSide else 1f
        val outW = (page.widthPx * scale).toInt().coerceAtLeast(64)
        val outH = (page.heightPx * scale).toInt().coerceAtLeast(64)

        val result = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)

        // 1. Paper Background
        val bgPaint = Paint().apply {
            color = project.paperStyle.paperArgb.toInt()
            style = Paint.Style.FILL
        }
        canvas.drawRect(0f, 0f, outW.toFloat(), outH.toFloat(), bgPaint)

        // 2. Composited Artwork Layers (Folders + 26 Blends + HSL + KVM + Koma Clip)
        val composed = MangaLayerCompositor.composePageLayersBitmap(page, project, outW, outH)
        canvas.drawBitmap(composed, 0f, 0f, null)
        composed.recycle()

        // 3. Balloons & Loose SFX Texts in Page Space (Z-ordered Koma backings & borders are already composited above)
        canvas.save()
        canvas.scale(scale, scale)
        for (balloon in page.balloons) {
            MangaBalloonEngine.drawBalloon(canvas, balloon, project.embeddedFonts, context, isSelected = false)
        }
        for (lt in page.looseTexts) {
            MangaBalloonEngine.drawLooseText(canvas, lt, project.embeddedFonts, context, isSelected = false)
        }
        canvas.restore()

        if (project.crispOneBitInk) {
            val px = IntArray(outW * outH)
            result.getPixels(px, 0, outW, 0, 0, outW, outH)
            MangaBrushEngine.applyOneBitMonochromeFilter(px)
            result.setPixels(px, 0, outW, 0, 0, outW, outH)
        }

        return result
    }

    fun buildExportPayload(
        context: Context?,
        project: MangaProject,
        scope: MangaExportScope,
        format: MangaExportFormat,
        maxDimensionPx: Int = 4096
    ): Pair<String, ByteArray> {
        val safeTitle = project.name.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "KodanimaManga" }
        val targetPages = when (scope) {
            MangaExportScope.ACTIVE_PAGE -> listOf(project.activePage)
            MangaExportScope.ALL_PAGES -> project.pages
        }

        return when (format) {
            MangaExportFormat.PNG, MangaExportFormat.JPG -> {
                if (targetPages.size == 1) {
                    val page = targetPages.first()
                    val bmp = renderFullPageBitmap(context, project, page, maxDimensionPx)
                    val baos = ByteArrayOutputStream()
                    val compressFmt = if (format == MangaExportFormat.PNG) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                    bmp.compress(compressFmt, 94, baos)
                    bmp.recycle()
                    "${safeTitle}_p${page.pageNumber}.${format.extension}" to baos.toByteArray()
                } else {
                    // Multi-page image export automatically bundles cleanly into a ZIP archive
                    val zipBytes = buildPagesZipBytes(context, project, targetPages, format, maxDimensionPx)
                    "${safeTitle}_paginas_${format.extension}.zip" to zipBytes
                }
            }
            MangaExportFormat.PDF -> {
                val pdfBytes = buildPdfBytes(context, project, targetPages, maxDimensionPx.coerceAtMost(2480))
                "${safeTitle}.pdf" to pdfBytes
            }
            MangaExportFormat.ZIP -> {
                val zipBytes = buildPagesZipBytes(context, project, targetPages, MangaExportFormat.PNG, maxDimensionPx)
                "${safeTitle}_hq.zip" to zipBytes
            }
        }
    }

    private fun buildPdfBytes(
        context: Context?,
        project: MangaProject,
        pages: List<MangaPage>,
        maxDimensionPx: Int
    ): ByteArray {
        val nativeAttempt = runCatching {
            val pdf = PdfDocument()
            try {
                pages.forEachIndexed { idx, page ->
                    val bmp = renderFullPageBitmap(context, project, page, maxDimensionPx)
                    try {
                        val info = PdfDocument.PageInfo.Builder(bmp.width, bmp.height, idx + 1).create()
                        val pdfPage = pdf.startPage(info)
                        pdfPage.canvas.drawBitmap(bmp, 0f, 0f, null)
                        pdf.finishPage(pdfPage)
                    } finally {
                        bmp.recycle()
                    }
                }
                ByteArrayOutputStream().also { pdf.writeTo(it) }.toByteArray()
            } finally {
                runCatching { pdf.close() }
            }
        }
        nativeAttempt.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }

        // Spec-compliant PDF 1.4 fallback (JPEG XObjects) if native PdfDocument is unavailable (e.g., Robolectric/stripped ROMs)
        val out = ByteArrayOutputStream()
        fun writeAscii(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
        val offsets = mutableListOf<Int>()
        writeAscii("%PDF-1.4\n")

        val pageCount = pages.size.coerceAtLeast(1)
        val kidsRef = (0 until pageCount).joinToString(" ") { "${3 + it * 3} 0 R" }

        offsets.add(out.size())
        writeAscii("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")

        offsets.add(out.size())
        writeAscii("2 0 obj\n<< /Type /Pages /Kids [$kidsRef] /Count $pageCount >>\nendobj\n")

        pages.forEachIndexed { idx, page ->
            val bmp = renderFullPageBitmap(context, project, page, maxDimensionPx)
            val w = bmp.width.coerceAtLeast(1)
            val h = bmp.height.coerceAtLeast(1)
            val jpgStream = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, jpgStream)
            bmp.recycle()
            val jpgBytes = jpgStream.toByteArray()

            val pObj = 3 + idx * 3
            val cObj = pObj + 1
            val iObj = pObj + 2
            val contentCmd = "q $w 0 0 $h 0 0 cm /Im0 Do Q\n"

            offsets.add(out.size())
            writeAscii(
                "$pObj 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $w $h] " +
                    "/Resources << /XObject << /Im0 $iObj 0 R >> >> /Contents $cObj 0 R >>\nendobj\n"
            )

            offsets.add(out.size())
            writeAscii("$cObj 0 obj\n<< /Length ${contentCmd.length} >>\nstream\n${contentCmd}endstream\nendobj\n")

            offsets.add(out.size())
            writeAscii(
                "$iObj 0 obj\n<< /Type /XObject /Subtype /Image /Width $w /Height $h " +
                    "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpgBytes.size} >>\nstream\n"
            )
            out.write(jpgBytes)
            writeAscii("\nendstream\nendobj\n")
        }

        val xrefStart = out.size()
        val totalObjs = offsets.size + 1
        writeAscii("xref\n0 $totalObjs\n0000000000 65535 f \n")
        for (off in offsets) {
            writeAscii(String.format(java.util.Locale.US, "%010d 00000 n \n", off))
        }
        writeAscii("trailer\n<< /Size $totalObjs /Root 1 0 R >>\nstartxref\n$xrefStart\n%%EOF\n")
        return out.toByteArray()
    }

    private fun buildPagesZipBytes(
        context: Context?,
        project: MangaProject,
        pages: List<MangaPage>,
        innerImageFormat: MangaExportFormat,
        maxDimensionPx: Int
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        val compressFmt = if (innerImageFormat == MangaExportFormat.JPG) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG
        val ext = if (innerImageFormat == MangaExportFormat.JPG) "jpg" else "png"
        ZipOutputStream(baos).use { zos ->
            pages.forEachIndexed { idx, p ->
                val bmp = renderFullPageBitmap(context, project, p, maxDimensionPx)
                val entryName = "pagina_${String.format("%03d", idx + 1)}.$ext"
                zos.putNextEntry(ZipEntry(entryName))
                val imgStream = ByteArrayOutputStream()
                bmp.compress(compressFmt, 94, imgStream)
                bmp.recycle()
                zos.write(imgStream.toByteArray())
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    fun saveToUserFolder(
        context: Context,
        project: MangaProject,
        scope: MangaExportScope,
        format: MangaExportFormat,
        folderTreeUri: Uri?
    ): MangaExportResult {
        return runCatching {
            val (fileName, bytes) = buildExportPayload(context, project, scope, format)
            val actualMime = if (fileName.endsWith(".zip", true)) "application/zip" else format.mimeType

            if (folderTreeUri != null) {
                val docId = DocumentsContract.getTreeDocumentId(folderTreeUri)
                val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(folderTreeUri, docId)
                val createdUri = DocumentsContract.createDocument(context.contentResolver, parentDocUri, actualMime, fileName)
                    ?: return MangaExportResult(false, "Não foi possível criar arquivo na pasta selecionada.")
                context.contentResolver.openOutputStream(createdUri)?.use { out ->
                    out.write(bytes)
                    out.flush()
                } ?: return MangaExportResult(false, "Falha ao gravar arquivo via SAF.")
                return MangaExportResult(true, "Salvo na pasta: $fileName", outputUri = createdUri)
            }

            // Fallback: MediaStore Pictures/Downloads (zero storage permissions needed on API 29+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val collection = if (actualMime.startsWith("image/")) {
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, actualMime)
                    put(
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        if (actualMime.startsWith("image/")) "${Environment.DIRECTORY_PICTURES}/Kodanima"
                        else "${Environment.DIRECTORY_DOWNLOADS}/Kodanima"
                    )
                }
                val uri = context.contentResolver.insert(collection, values)
                    ?: return MangaExportResult(false, "Falha ao criar item na Galeria/Downloads.")
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                return MangaExportResult(true, "Exportado para Kodanima/$fileName", outputUri = uri)
            }

            // Internal fallback for Robolectric or pre-Q
            val outDir = File(context.filesDir, "exports").apply { mkdirs() }
            val outFile = File(outDir, fileName)
            FileOutputStream(outFile).use { it.write(bytes) }
            MangaExportResult(true, "Salvo em exports/$fileName", outputFile = outFile)
        }.getOrElse { err ->
            MangaExportResult(false, "Erro ao salvar: ${err.message ?: "desconhecido"}")
        }
    }

    fun exportToCacheForShare(
        context: Context,
        project: MangaProject,
        scope: MangaExportScope,
        format: MangaExportFormat
    ): Triple<Uri, String, File>? {
        return runCatching {
            val (fileName, bytes) = buildExportPayload(context, project, scope, format)
            val actualMime = if (fileName.endsWith(".zip", true)) "application/zip" else format.mimeType
            val shareDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val outFile = File(shareDir, fileName)
            FileOutputStream(outFile).use { it.write(bytes) }
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            Triple(contentUri, actualMime, outFile)
        }.getOrNull()
    }

    fun buildShareIntent(context: Context, uri: Uri, mimeType: String, title: String): Intent {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(shareIntent, "Compartilhar $title").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
