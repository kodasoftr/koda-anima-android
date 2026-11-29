package com.example.engine

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import com.example.model.AntiAliasingMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Post-processing anti-aliasing (FXAA / SMAA / TAA), FPS frame interpolation,
 * TIFF export encoding, and Play-compliant SAF / FileProvider export helpers.
 */
object RenderEnhancementEngine {

    fun applyAntiAliasing(
        src: Bitmap,
        prevFramePixels: IntArray?,
        mode: AntiAliasingMode
    ): Bitmap {
        if (mode == AntiAliasingMode.NONE) return src
        val w = src.width
        val h = src.height
        if (w <= 2 || h <= 2) return src

        val srcPixels = IntArray(w * h)
        src.getPixels(srcPixels, 0, w, 0, 0, w, h)

        val validPrev = if (prevFramePixels != null && prevFramePixels.size == srcPixels.size) prevFramePixels else null
        val processed = NativeRustBridge.applyAntiAliasingOrNull(srcPixels, validPrev, w, h, mode)
            ?: when (mode) {
                AntiAliasingMode.NONE -> srcPixels
                AntiAliasingMode.FXAA -> applyFxaaKotlin(srcPixels, w, h)
                AntiAliasingMode.SMAA -> applySmaaKotlin(srcPixels, w, h)
                AntiAliasingMode.TAA -> applyTaaKotlin(srcPixels, validPrev, w, h)
            }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(processed, 0, w, 0, 0, w, h)
        return out
    }

    fun interpolateFrames(
        prevBmp: Bitmap,
        nextBmp: Bitmap,
        alpha: Float
    ): Bitmap {
        val w = prevBmp.width
        val h = prevBmp.height
        if (w != nextBmp.width || h != nextBmp.height || w <= 0 || h <= 0) {
            return nextBmp.copy(Bitmap.Config.ARGB_8888, false)
        }
        val t = alpha.coerceIn(0f, 1f)
        val pArr = IntArray(w * h)
        val nArr = IntArray(w * h)
        prevBmp.getPixels(pArr, 0, w, 0, 0, w, h)
        nextBmp.getPixels(nArr, 0, w, 0, 0, w, h)

        val blended = NativeRustBridge.interpolateFramesOrNull(pArr, nArr, w, h, t)
            ?: IntArray(w * h) { idx -> lerpArgb(pArr[idx], nArr[idx], t) }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(blended, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Encodes an ARGB_8888 pixel array into a valid Little-Endian uncompressed RGBA TIFF file.
     */
    fun encodeArgbToTiffBytes(pixels: IntArray, width: Int, height: Int): ByteArray {
        val w = width.coerceAtLeast(1)
        val h = height.coerceAtLeast(1)
        val stripBytes = w * h * 4
        val ifdOffset = 8
        val entryCount = 11
        val ifdSize = 2 + entryCount * 12 + 4
        val bpsOffset = ifdOffset + ifdSize
        val pixelOffset = bpsOffset + 8
        val totalSize = pixelOffset + stripBytes

        val bb = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        // TIFF header
        bb.put('I'.code.toByte()).put('I'.code.toByte())
        bb.putShort(42.toShort())
        bb.putInt(ifdOffset)

        fun putTag(tag: Int, type: Int, count: Int, valueOrOffset: Int) {
            bb.putShort(tag.toShort())
            bb.putShort(type.toShort())
            bb.putInt(count)
            bb.putInt(valueOrOffset)
        }

        bb.position(ifdOffset)
        bb.putShort(entryCount.toShort())
        putTag(256, 4, 1, w)                  // ImageWidth
        putTag(257, 4, 1, h)                  // ImageLength
        putTag(258, 3, 4, bpsOffset)          // BitsPerSample (8,8,8,8)
        putTag(259, 3, 1, 1)                  // Compression = Uncompressed
        putTag(262, 3, 1, 2)                  // PhotometricInterpretation = RGB
        putTag(273, 4, 1, pixelOffset)        // StripOffsets
        putTag(277, 3, 1, 4)                  // SamplesPerPixel = RGBA
        putTag(278, 4, 1, h)                  // RowsPerStrip
        putTag(279, 4, 1, stripBytes)         // StripByteCounts
        putTag(284, 3, 1, 1)                  // PlanarConfiguration = Chunky
        putTag(338, 3, 1, 2)                  // ExtraSamples = Unassociated Alpha
        bb.putInt(0)                          // Next IFD = 0

        bb.position(bpsOffset)
        repeat(4) { bb.putShort(8.toShort()) }

        bb.position(pixelOffset)
        val count = min(pixels.size, w * h)
        for (i in 0 until count) {
            val px = pixels[i]
            bb.put(((px ushr 16) and 0xFF).toByte()) // R
            bb.put(((px ushr 8) and 0xFF).toByte())  // G
            bb.put((px and 0xFF).toByte())           // B
            bb.put(((px ushr 24) and 0xFF).toByte()) // A
        }
        return bb.array()
    }

    fun bitmapToTiffBytes(bitmap: Bitmap): ByteArray {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        return encodeArgbToTiffBytes(pixels, w, h)
    }

    private fun luma(argb: Int): Float {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        return 0.299f * r + 0.587f * g + 0.114f * b
    }

    private fun lerpArgb(c0: Int, c1: Int, t: Float): Int {
        val inv = 1f - t
        val a = (((c0 ushr 24) and 0xFF) * inv + ((c1 ushr 24) and 0xFF) * t).roundToInt().coerceIn(0, 255)
        val r = (((c0 ushr 16) and 0xFF) * inv + ((c1 ushr 16) and 0xFF) * t).roundToInt().coerceIn(0, 255)
        val g = (((c0 ushr 8) and 0xFF) * inv + ((c1 ushr 8) and 0xFF) * t).roundToInt().coerceIn(0, 255)
        val b = ((c0 and 0xFF) * inv + (c1 and 0xFF) * t).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun applyFxaaKotlin(src: IntArray, w: Int, h: Int): IntArray {
        val out = src.copyOf()
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val c = src[row + x]
                val n = src[row - w + x]
                val s = src[row + w + x]
                val e = src[row + x + 1]
                val wPx = src[row + x - 1]
                val lC = luma(c)
                val lN = luma(n); val lS = luma(s); val lE = luma(e); val lW = luma(wPx)
                val lMin = min(lC, min(min(lN, lS), min(lE, lW)))
                val lMax = max(lC, max(max(lN, lS), max(lE, lW)))
                val contrast = lMax - lMin
                if (contrast < max(0.06f, lMax * 0.14f)) continue
                val horizEdge = abs((lN + lS) - 2f * lC) >= abs((lE + lW) - 2f * lC)
                val neighbor = if (horizEdge) {
                    if (abs(lN - lC) > abs(lS - lC)) n else s
                } else {
                    if (abs(lW - lC) > abs(lE - lC)) wPx else e
                }
                val blend = min(0.55f, contrast * 0.7f)
                out[row + x] = lerpArgb(c, neighbor, blend)
            }
        }
        return out
    }

    private fun applySmaaKotlin(src: IntArray, w: Int, h: Int): IntArray {
        val out = src.copyOf()
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val c = src[row + x]
                val lC = luma(c)
                val lN = luma(src[row - w + x])
                val lS = luma(src[row + w + x])
                val lE = luma(src[row + x + 1])
                val lW = luma(src[row + x - 1])
                val dx = abs(lE - lW)
                val dy = abs(lN - lS)
                if (max(dx, dy) < 0.08f) continue
                val crossAvg = lerpArgb(
                    lerpArgb(src[row - w + x], src[row + w + x], 0.5f),
                    lerpArgb(src[row + x - 1], src[row + x + 1], 0.5f),
                    0.5f
                )
                val diagAvg = lerpArgb(
                    lerpArgb(src[row - w + x - 1], src[row - w + x + 1], 0.5f),
                    lerpArgb(src[row + w + x - 1], src[row + w + x + 1], 0.5f),
                    0.5f
                )
                val target = lerpArgb(crossAvg, diagAvg, 0.35f)
                val weight = min(0.65f, max(dx, dy) * 0.85f)
                out[row + x] = lerpArgb(c, target, weight)
            }
        }
        return out
    }

    private fun applyTaaKotlin(src: IntArray, prev: IntArray?, w: Int, h: Int): IntArray {
        val spatial = applySmaaKotlin(src, w, h)
        if (prev == null || prev.size != src.size) return spatial
        val out = IntArray(src.size)
        for (i in src.indices) {
            val diff = abs(luma(spatial[i]) - luma(prev[i]))
            val alpha = if (diff < 0.14f) 0.28f else 0.05f
            out[i] = lerpArgb(spatial[i], prev[i], alpha)
        }
        return out
    }
}

object SafExportManager {

    fun persistTreePermission(context: Context, treeUri: Uri) {
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
        } catch (_: Throwable) {
        }
    }

    fun saveFileToSafTree(
        context: Context,
        sourceFile: File,
        mimeType: String,
        treeUriString: String
    ): Uri? {
        if (!sourceFile.exists() || treeUriString.isBlank()) return null
        return try {
            val treeUri = Uri.parse(treeUriString)
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            val createdUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                mimeType,
                sourceFile.name
            ) ?: return null
            context.contentResolver.openOutputStream(createdUri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out)
                }
            } ?: return null
            createdUri
        } catch (_: Throwable) {
            null
        }
    }

    fun shareFileViaFileProvider(
        context: Context,
        file: File,
        mimeType: String
    ): Boolean {
        if (!file.exists()) return false
        return try {
            val uri = try {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            } catch (_: Exception) {
                Uri.fromFile(file)
            }
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(shareIntent, "Compartilhar ${file.name}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        } catch (_: Throwable) {
            false
        }
    }
}
