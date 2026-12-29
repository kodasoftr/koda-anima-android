package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.util.LruCache
import android.graphics.LinearGradient
import android.graphics.Shader
import org.json.JSONArray
import com.example.model.AnimationProject
import com.example.model.BrushDynamicParams
import com.example.model.BrushPreset
import com.example.model.CanvasBackgroundSettings
import com.example.model.CanvasBackgroundStyle
import com.example.model.CanvasTexturePattern
import com.example.model.DrawingStroke
import com.example.model.Frame
import com.example.model.KritaBrushEngineKind
import com.example.model.Layer
import com.example.model.LayerBlendEffect
import com.example.model.MangaFontAsset
import com.example.model.RigMesh
import com.example.model.RigSetup
import com.example.model.SkyBackdropMode
import com.example.model.StrokePoint
import com.example.model.TimelineSymbolDefinition
import com.example.model.TimelineSymbolInstance
import com.example.model.TimelineSymbolType
import com.example.model.ToolType
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Kodanima 2D High-Performance Graphics Engine for Android.
 *
 * Optimizations across ARMv7-a, ARM64-v8a, and TBDR Mobile GPUs (Mali-G57 Valhall, Adreno, PowerVR):
 * - Zero-allocation ThreadLocal Paint/Path/FloatArray scratch buffers (eliminates GC pauses).
 * - Batched JNI calls via Canvas.drawPoints / Canvas.drawLines processed natively by Skia's
 *   ARM64 ASIMD / ARMv7 NEON machine code and submitted efficiently to GPU command queues.
 * - Mali-G57 / PowerVR TBDR rule: eliminates unnecessary full-screen saveLayer() when no eraser is present,
 *   and tightens saveLayer(bounds) to stroke AABB + viewport bounds when erasing, keeping tiles in SRAM/AFBC.
 * - Integer bitwise hash noise + 1024-entry Sin/Cos LUT replacing slow transcendental trig in inner loops.
 * - Primitive IntArray ring/growable queue for Flood Fill & Magic Wand (zero Integer autoboxing).
 */
object KodanimaGraphicsEngine {

    val engineBackendName: String
        get() = HardwareCapabilitiesEngine.currentProfile.let { p ->
            val api = if (p.supportsVulkan) "${p.vulkanVersionString} / OpenGL ES" else "OpenGL ES 3.x"
            "Skia Hardware ($api • ${p.gpuRenderer})"
        }

    // 1024-entry Sin/Cos lookup table for fast register-friendly angle math
    private const val LUT_SIZE = 1024
    private const val LUT_MASK = LUT_SIZE - 1
    private val SIN_LUT = FloatArray(LUT_SIZE) { i ->
        sin((i.toDouble() / LUT_SIZE) * Math.PI * 2.0).toFloat()
    }
    private val COS_LUT = FloatArray(LUT_SIZE) { i ->
        cos((i.toDouble() / LUT_SIZE) * Math.PI * 2.0).toFloat()
    }
    private const val COS_45 = 0.70710677f
    private const val SIN_45 = 0.70710677f
    private val CLEAR_XFERMODE = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    private val DST_IN_XFERMODE = PorterDuffXfermode(PorterDuff.Mode.DST_IN)

    private val tipBitmapCache = object : LruCache<String, Bitmap>(64) {}
    private val softMaskBitmapCache = object : LruCache<Int, Bitmap>(24) {}
    private val dynamicParamsCache = object : LruCache<String, BrushDynamicParams>(96) {}
    private val tintColorFilterCache = object : LruCache<Int, PorterDuffColorFilter>(64) {}
    private val layerImageBitmapCache = object : LruCache<String, Bitmap>(16) {}
    private val bucketTextureBitmapCache = object : LruCache<String, Bitmap>(16) {}
    private val meshWarpedTextureCache = object : LruCache<String, Bitmap>(16) {}
    private val symbolMasterBitmapCache = object : LruCache<String, Bitmap>(24) {}

    private data class BackdropCacheKey(
        val isSky: Boolean,
        val w: Int,
        val h: Int,
        val bgSettings: CanvasBackgroundSettings,
        val drawSkyWhenTransparent: Boolean
    )

    private val backdropBitmapCache = object : LruCache<BackdropCacheKey, Bitmap>(4) {}
    private val goiabaStampCache = object : LruCache<String, Bitmap>(56) {}
    internal const val MAX_CUSTOM_BRUSH_DABS_PER_FRAME = 96

    /**
     * Quantized cached Goiaba 2-layer bitmap eliminating per-dab offscreen saveLayer allocations.
     */
    private fun resolveGoiabaStampBitmap(
        primaryRgb: Int,
        secRgb: Int,
        biteNorm: Float,
        radiusBucketPx: Int
    ): Bitmap {
        val qRadius = radiusBucketPx.coerceIn(12, 96)
        val qBite = (biteNorm * 20f).roundToInt().coerceIn(3, 16)
        val key = "$primaryRgb:$secRgb:$qBite:$qRadius"
        goiabaStampCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }

        val size = qRadius * 2 + 4
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = size * 0.5f
        val cy = size * 0.5f
        val fillPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.FILL
        }
        val cutPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.FILL
            color = 0xFF000000.toInt()
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
        }

        // Layer Bottom (smaller bite, secondary color) rendered into clean offscreen stamp once per quantized key
        val botBmp = KodanimaBitmapPool.acquire(size, size, Bitmap.Config.ARGB_8888, 0)
        val topBmp = KodanimaBitmapPool.acquire(size, size, Bitmap.Config.ARGB_8888, 0)
        try {
            val botCanvas = Canvas(botBmp)
            val botR = qRadius * 1.0f
            fillPaint.color = 0xEB000000.toInt() or secRgb
            botCanvas.drawCircle(cx, cy, botR, fillPaint)
            botCanvas.drawCircle(cx - botR * 0.62f, cy + botR * 0.35f, botR * biteNorm * 0.56f, cutPaint)
            c.drawBitmap(botBmp, 0f, 0f, null)

            val topCanvas = Canvas(topBmp)
            val topR = qRadius * 0.87f
            fillPaint.color = 0xFF000000.toInt() or primaryRgb
            topCanvas.drawCircle(cx, cy, topR, fillPaint)
            topCanvas.drawCircle(cx + topR * 0.54f, cy - topR * 0.28f, topR * biteNorm * 0.92f, cutPaint)
            c.drawBitmap(topBmp, 0f, 0f, null)
        } finally {
            KodanimaBitmapPool.release(botBmp)
            KodanimaBitmapPool.release(topBmp)
        }
        goiabaStampCache.put(key, bmp)
        return bmp
    }

    /**
     * Bounded <= 32x32 local readback color sampler for smooth pigment mixing/smudge.
     */
    fun sampleLocalMixRgb(
        bitmap: Bitmap?,
        cx: Float,
        cy: Float,
        radiusPx: Float = 10f
    ): Int? {
        if (bitmap == null || bitmap.isRecycled) return null
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return null
        val half = radiusPx.roundToInt().coerceIn(1, 15) // strictly <= 31x31 (<= 32x32)
        val x0 = (cx.roundToInt() - half).coerceIn(0, w - 1)
        val y0 = (cy.roundToInt() - half).coerceIn(0, h - 1)
        val rw = ((cx.roundToInt() + half).coerceIn(x0, w - 1) - x0 + 1).coerceIn(1, 32)
        val rh = ((cy.roundToInt() + half).coerceIn(y0, h - 1) - y0 + 1).coerceIn(1, 32)
        val region = IntArray(rw * rh)
        bitmap.getPixels(region, 0, rw, x0, y0, rw, rh)
        var sumA = 0L; var sumR = 0L; var sumG = 0L; var sumB = 0L; var cnt = 0L
        for (c in region) {
            val a = (c ushr 24) and 0xFF
            if (a > 8) {
                sumA += a
                sumR += ((c ushr 16) and 0xFF).toLong() * a
                sumG += ((c ushr 8) and 0xFF).toLong() * a
                sumB += (c and 0xFF).toLong() * a
                cnt++
            }
        }
        if (cnt == 0L || sumA == 0L) return null
        val r = (sumR / sumA).toInt().coerceIn(0, 255)
        val g = (sumG / sumA).toInt().coerceIn(0, 255)
        val b = (sumB / sumA).toInt().coerceIn(0, 255)
        return (r shl 16) or (g shl 8) or b
    }

    fun registerBucketTextureBitmap(uriString: String, bitmap: Bitmap) {
        if (uriString.isBlank() || bitmap.isRecycled) return
        bucketTextureBitmapCache.put(uriString, bitmap)
    }

    fun preloadBucketTextureBitmap(context: Context, uriString: String): Bitmap? {
        if (uriString.isBlank()) return null
        bucketTextureBitmapCache.get(uriString)?.takeIf { !it.isRecycled }?.let { return it }
        return try {
            val uri = Uri.parse(uriString)
            val rawBytes = if (uriString.startsWith("content://")) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            } else null
            if (rawBytes != null && rawBytes.isNotEmpty()) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
                var sample = 1
                while ((bounds.outWidth / sample) > 512 || (bounds.outHeight / sample) > 512) {
                    sample = sample shl 1
                }
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)
                if (decoded != null) {
                    bucketTextureBitmapCache.put(uriString, decoded)
                }
                decoded
            } else {
                resolveLayerImageBitmap(uriString)?.also {
                    bucketTextureBitmapCache.put(uriString, it)
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun resolveBucketTextureBitmap(uriString: String?): Bitmap? {
        if (uriString.isNullOrBlank()) return null
        bucketTextureBitmapCache.get(uriString)?.takeIf { !it.isRecycled }?.let { return it }
        return resolveLayerImageBitmap(uriString)
    }

    private fun resolveSoftMaskBitmap(hardness: Float): Bitmap {
        val hClamped = hardness.coerceIn(0.05f, 0.99f)
        val key = (hClamped * 20f).roundToInt()
        softMaskBitmapCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }
        val size = 64
        val pixels = IntArray(size * size)
        val half = (size - 1) * 0.5f
        val invHalf = 1f / half
        val innerR = hClamped * 0.70f
        val falloffSpan = (1f - innerR).coerceAtLeast(0.08f)
        for (y in 0 until size) {
            val dy = (y - half) * invHalf
            val dy2 = dy * dy
            val rowOff = y * size
            for (x in 0 until size) {
                val dx = (x - half) * invHalf
                val dist = sqrt(dx * dx + dy2)
                val alphaF = when {
                    dist >= 1.0f -> 0f
                    dist <= innerR -> 1.0f
                    else -> {
                        val u = ((dist - innerR) / falloffSpan).coerceIn(0f, 1f)
                        val smooth = (1f - u) * (1f - u) * (1f + 2f * u)
                        val gauss = kotlin.math.exp((-2.1f * u * u).toDouble()).toFloat()
                        (smooth * 0.65f + gauss * 0.35f * (1f - u)).coerceIn(0f, 1f)
                    }
                }
                val a = (alphaF * 255f).roundToInt().coerceIn(0, 255)
                pixels[rowOff + x] = (a shl 24) or 0x00FFFFFF
            }
        }
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        softMaskBitmapCache.put(key, bmp)
        return bmp
    }

    private fun resolveTipStampBitmap(base64: String?): Bitmap? {
        if (base64.isNullOrBlank()) return null
        tipBitmapCache.get(base64)?.takeIf { !it.isRecycled }?.let { return it }
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            tipBitmapCache.put(base64, decoded)
            decoded
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveTintFilter(rgb: Int): PorterDuffColorFilter {
        val colorKey = (0xFF shl 24) or (rgb and 0x00FFFFFF)
        tintColorFilterCache.get(colorKey)?.let { return it }
        return PorterDuffColorFilter(colorKey, PorterDuff.Mode.SRC_IN).also {
            tintColorFilterCache.put(colorKey, it)
        }
    }

    fun resolveLayerImageBitmap(uriString: String): Bitmap? {
        if (uriString.isBlank()) return null
        layerImageBitmapCache.get(uriString)?.takeIf { !it.isRecycled }?.let { return it }
        val filePath = when {
            uriString.startsWith("file://") -> uriString.removePrefix("file://")
            uriString.startsWith("/") -> uriString
            else -> return null
        }
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(filePath, boundsOpts)
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null
            var inSample = 1
            val maxDim = 2048
            while ((boundsOpts.outWidth / inSample) > maxDim || (boundsOpts.outHeight / inSample) > maxDim) {
                inSample = inSample shl 1
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = inSample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(filePath, decodeOpts) ?: return null
            layerImageBitmapCache.put(uriString, decoded)
            decoded
        } catch (_: Exception) {
            null
        }
    }

    fun applyLayerBlendMode(paint: Paint, effect: LayerBlendEffect) {
        if (Build.VERSION.SDK_INT >= 29) {
            paint.xfermode = null
            paint.blendMode = when (effect) {
                LayerBlendEffect.NORMAL -> null
                LayerBlendEffect.MULTIPLY -> BlendMode.MULTIPLY
                LayerBlendEffect.SCREEN -> BlendMode.SCREEN
                LayerBlendEffect.OVERLAY -> BlendMode.OVERLAY
                LayerBlendEffect.DARKEN -> BlendMode.DARKEN
                LayerBlendEffect.LIGHTEN -> BlendMode.LIGHTEN
                LayerBlendEffect.COLOR_DODGE -> BlendMode.COLOR_DODGE
                LayerBlendEffect.SOFT_LIGHT -> BlendMode.SOFT_LIGHT
                LayerBlendEffect.ADD -> BlendMode.PLUS
                LayerBlendEffect.DIFFERENCE -> BlendMode.DIFFERENCE
            }
        } else {
            @Suppress("DEPRECATION")
            paint.xfermode = when (effect) {
                LayerBlendEffect.NORMAL -> null
                LayerBlendEffect.MULTIPLY -> PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
                LayerBlendEffect.SCREEN -> PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                LayerBlendEffect.OVERLAY -> PorterDuffXfermode(PorterDuff.Mode.OVERLAY)
                LayerBlendEffect.DARKEN -> PorterDuffXfermode(PorterDuff.Mode.DARKEN)
                LayerBlendEffect.LIGHTEN -> PorterDuffXfermode(PorterDuff.Mode.LIGHTEN)
                LayerBlendEffect.ADD -> PorterDuffXfermode(PorterDuff.Mode.ADD)
                LayerBlendEffect.COLOR_DODGE -> PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                LayerBlendEffect.SOFT_LIGHT -> PorterDuffXfermode(PorterDuff.Mode.OVERLAY)
                LayerBlendEffect.DIFFERENCE -> null
            }
        }
    }

    private const val PAINT_QUALITY_FLAGS =
        Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG or Paint.FILTER_BITMAP_FLAG

    private class StrokeScratch {
        val strokePaint = Paint(PAINT_QUALITY_FLAGS).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val fillPaint = Paint(PAINT_QUALITY_FLAGS).apply {
            style = Paint.Style.FILL
        }
        val bucketFillPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            style = Paint.Style.FILL
            isAntiAlias = true
        }
        val layerAlphaPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        val strokeIsolationPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        val innerLayerSavePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        val stackBlendPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        val stackMaskPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = DST_IN_XFERMODE }
        val haloPaint = Paint(PAINT_QUALITY_FLAGS).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val corePaint = Paint(PAINT_QUALITY_FLAGS).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val glossPaint = Paint(PAINT_QUALITY_FLAGS).apply {
            color = 0xD0FFFFFF.toInt()
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val particlePaint = Paint(PAINT_QUALITY_FLAGS).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        val eraserPaint = Paint(PAINT_QUALITY_FLAGS).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            xfermode = CLEAR_XFERMODE
        }
        val eraserFillPaint = Paint(PAINT_QUALITY_FLAGS).apply {
            style = Paint.Style.FILL
            xfermode = CLEAR_XFERMODE
        }
        val bristlePaints = Array(9) {
            Paint(PAINT_QUALITY_FLAGS).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
        }
        val path = Path()
        val clipPath = Path()
        val rectF = RectF()
        var ptsBuffer = FloatArray(4096)
        var smoothXYZ = FloatArray(4096 * 3)

        fun ensureCapacity(requiredFloats: Int): FloatArray {
            if (ptsBuffer.size < requiredFloats) {
                var newCap = ptsBuffer.size
                while (newCap < requiredFloats) newCap = newCap shl 1
                ptsBuffer = FloatArray(newCap)
            }
            return ptsBuffer
        }

        fun ensureSmoothCapacity(requiredPoints: Int): FloatArray {
            val neededFloats = requiredPoints * 3
            if (smoothXYZ.size < neededFloats) {
                var newCap = smoothXYZ.size
                while (newCap < neededFloats) newCap = newCap shl 1
                smoothXYZ = FloatArray(newCap)
            }
            return smoothXYZ
        }
    }

    /**
     * Subdivides raw pointer points using Quadratic Midpoint Bezier interpolation into a reusable
     * ThreadLocal scratch buffer (zero GC allocations) to eliminate polygonal kinks and jagged curves.
     * Each point is stored as 3 floats: (x, y, pressure). Returns total smoothed point count.
     */
    private fun smoothPointsQuadratic(
        points: List<StrokePoint>,
        scratch: StrokeScratch,
        maxSubdivisionsPerSeg: Int = 6
    ): Int {
        val n = points.size
        if (n <= 1) {
            if (n == 1) {
                val p = points[0]
                val buf = scratch.ensureSmoothCapacity(1)
                buf[0] = p.x; buf[1] = p.y; buf[2] = p.pressure
            }
            return n
        }
        if (n == 2) {
            val a = points[0]
            val b = points[1]
            val dist = hypot2(b.x - a.x, b.y - a.y)
            val steps = (dist / 4f).toInt().coerceIn(2, maxSubdivisionsPerSeg)
            val buf = scratch.ensureSmoothCapacity(steps + 1)
            val inv = 1f / steps
            for (s in 0..steps) {
                val t = s * inv
                val idx = s * 3
                buf[idx] = a.x + (b.x - a.x) * t
                buf[idx + 1] = a.y + (b.y - a.y) * t
                buf[idx + 2] = a.pressure + (b.pressure - a.pressure) * t
            }
            return steps + 1
        }

        // Upper bound estimation: 2 initial + (n - 2) * maxSubdivisionsPerSeg + 2 trailing
        val worstCase = 4 + (n - 2) * maxSubdivisionsPerSeg
        var buf = scratch.ensureSmoothCapacity(worstCase + 4)
        var outCount = 0

        fun emit(x: Float, y: Float, p: Float) {
            val base = outCount * 3
            if (base + 3 > buf.size) {
                buf = scratch.ensureSmoothCapacity(outCount + 64)
            }
            buf[base] = x
            buf[base + 1] = y
            buf[base + 2] = p
            outCount++
        }

        val pFirst = points[0]
        val pSecond = points[1]
        emit(pFirst.x, pFirst.y, pFirst.pressure)

        // Lead-in to first midpoint
        val firstMidX = (pFirst.x + pSecond.x) * 0.5f
        val firstMidY = (pFirst.y + pSecond.y) * 0.5f
        val firstMidP = (pFirst.pressure + pSecond.pressure) * 0.5f
        emit((pFirst.x + firstMidX) * 0.5f, (pFirst.y + firstMidY) * 0.5f, (pFirst.pressure + firstMidP) * 0.5f)
        emit(firstMidX, firstMidY, firstMidP)

        for (i in 1 until n - 1) {
            val prev = points[i - 1]
            val ctrl = points[i]
            val next = points[i + 1]

            val ax = (prev.x + ctrl.x) * 0.5f
            val ay = (prev.y + ctrl.y) * 0.5f
            val ap = (prev.pressure + ctrl.pressure) * 0.5f

            val bx = (ctrl.x + next.x) * 0.5f
            val by = (ctrl.y + next.y) * 0.5f
            val bp = (ctrl.pressure + next.pressure) * 0.5f

            val curveLen = hypot2(ctrl.x - ax, ctrl.y - ay) + hypot2(bx - ctrl.x, by - ctrl.y)
            val steps = (curveLen / 2.2f).toInt().coerceIn(2, maxSubdivisionsPerSeg)
            val inv = 1f / steps

            for (s in 1..steps) {
                val t = s * inv
                val omT = 1f - t
                val w0 = omT * omT
                val w1 = 2f * omT * t
                val w2 = t * t
                val sx = w0 * ax + w1 * ctrl.x + w2 * bx
                val sy = w0 * ay + w1 * ctrl.y + w2 * by
                val sp = w0 * ap + w1 * ctrl.pressure + w2 * bp
                emit(sx, sy, sp)
            }
        }

        val pLastPrev = points[n - 2]
        val pLast = points[n - 1]
        val lastMidX = (pLastPrev.x + pLast.x) * 0.5f
        val lastMidY = (pLastPrev.y + pLast.y) * 0.5f
        val lastMidP = (pLastPrev.pressure + pLast.pressure) * 0.5f
        emit((lastMidX + pLast.x) * 0.5f, (lastMidY + pLast.y) * 0.5f, (lastMidP + pLast.pressure) * 0.5f)
        emit(pLast.x, pLast.y, pLast.pressure)

        return outCount
    }

    @Suppress("NOTHING_TO_INLINE")
    private inline fun hypot2(dx: Float, dy: Float): Float = sqrt(dx * dx + dy * dy)

    /**
     * Public helper generating a smoothed quadratic Bezier polyline from raw pointer points.
     */
    fun computeSmoothedPolyline(points: List<StrokePoint>): List<StrokePoint> {
        if (points.size <= 1) return points
        val scratch = getScratch()
        val count = smoothPointsQuadratic(points, scratch)
        val buf = scratch.smoothXYZ
        val result = ArrayList<StrokePoint>(count)
        for (i in 0 until count) {
            val base = i * 3
            result.add(StrokePoint(buf[base], buf[base + 1], buf[base + 2]))
        }
        return result
    }

    private val scratchThreadLocal = object : ThreadLocal<StrokeScratch>() {
        override fun initialValue(): StrokeScratch = StrokeScratch()
    }

    private fun getScratch(): StrokeScratch {
        return scratchThreadLocal.get() ?: StrokeScratch().also { scratchThreadLocal.set(it) }
    }

    /**
     * Fast integer bitwise hash returning [0f, 1f) without Math.sin overhead.
     */
    @Suppress("NOTHING_TO_INLINE")
    inline fun fastHashNoise(x: Float, y: Float, seed: Int): Float {
        var h = (x.toInt() * 73856093) xor (y.toInt() * 19349663) xor (seed * 83492791)
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0x7FFFFF) * (1.0f / 8388608.0f)
    }

    /**
     * Primitive IntArray FIFO queue to avoid ArrayDeque<Int> Integer autoboxing churn.
     */
    private class PrimitiveIntQueue(initialCapacity: Int = 4096) {
        private var data = IntArray(initialCapacity)
        private var head = 0
        private var tail = 0
        private var mask = initialCapacity - 1

        val isEmpty: Boolean get() = head == tail

        fun add(value: Int) {
            data[tail] = value
            tail = (tail + 1) and mask
            if (tail == head) {
                grow()
            }
        }

        fun removeFirst(): Int {
            val v = data[head]
            head = (head + 1) and mask
            return v
        }

        private fun grow() {
            val oldCap = data.size
            val newCap = oldCap shl 1
            val next = IntArray(newCap)
            val rightLen = oldCap - head
            System.arraycopy(data, head, next, 0, rightLen)
            System.arraycopy(data, 0, next, rightLen, head)
            data = next
            head = 0
            tail = oldCap
            mask = newCap - 1
        }
    }

    fun drawSkyBackdropToCanvas(
        canvas: Canvas,
        width: Float,
        height: Float,
        bgSettings: CanvasBackgroundSettings
    ) {
        if (width <= 0f || height <= 0f) return
        val scratch = getScratch()
        if (bgSettings.skyMode == SkyBackdropMode.SOLIDO) {
            val lightCol = if (bgSettings.skyLightColor != 0xFF3E4E75L) {
                bgSettings.skyLightColor.toInt()
            } else {
                bgSettings.skyTopColor.toInt()
            }
            val p = scratch.fillPaint
            p.shader = null
            p.colorFilter = null
            p.color = lightCol
            canvas.drawRect(0f, 0f, width, height, p)
            return
        }
        val wi = width.roundToInt()
        val hi = height.roundToInt()
        if (wi in 1..2048 && hi in 1..2048) {
            val key = BackdropCacheKey(
                isSky = true,
                w = wi,
                h = hi,
                bgSettings = bgSettings,
                drawSkyWhenTransparent = false
            )
            var cached = backdropBitmapCache.get(key)
            if (cached == null || cached.isRecycled) {
                cached = Bitmap.createBitmap(wi, hi, Bitmap.Config.ARGB_8888)
                drawSkyBackdropUncached(Canvas(cached), wi.toFloat(), hi.toFloat(), bgSettings)
                backdropBitmapCache.put(key, cached)
            }
            val bp = scratch.layerAlphaPaint
            bp.alpha = 255
            bp.colorFilter = null
            bp.xfermode = null
            bp.isFilterBitmap = true
            scratch.rectF.set(0f, 0f, width, height)
            canvas.drawBitmap(cached, null, scratch.rectF, bp)
            return
        }
        drawSkyBackdropUncached(canvas, width, height, bgSettings)
    }

    private fun drawSkyBackdropUncached(
        canvas: Canvas,
        width: Float,
        height: Float,
        bgSettings: CanvasBackgroundSettings
    ) {
        if (width <= 0f || height <= 0f) return
        val lightCol = if (bgSettings.skyLightColor != 0xFF3E4E75L) {
            bgSettings.skyLightColor.toInt()
        } else {
            bgSettings.skyTopColor.toInt()
        }
        val darkCol = if (bgSettings.skyDarkColor != 0xFF0E1320L) {
            bgSettings.skyDarkColor.toInt()
        } else {
            bgSettings.skyBottomColor.toInt()
        }
        val orderedStops = buildList {
            if (bgSettings.skyGradientStops.none { it.position <= 0.01f }) {
                add(com.example.model.GradientColorStop(0f, lightCol.toLong()))
            }
            addAll(bgSettings.skyGradientStops.map { it.copy(position = it.position.coerceIn(0f, 1f)) })
            if (bgSettings.skyGradientStops.none { it.position >= 0.99f }) {
                add(com.example.model.GradientColorStop(1f, darkCol.toLong()))
            }
        }.sortedBy { it.position }
        val stopColors = orderedStops.map { it.color.toInt() }.toIntArray()
        val stopPositions = orderedStops.map { it.position }.toFloatArray()

        fun buildSkyGradientShader(): LinearGradient {
            val rad = Math.toRadians(bgSettings.skyGradientAngleDeg.toDouble())
            val dx = cos(rad).toFloat() * width * 0.5f
            val dy = sin(rad).toFloat() * height * 0.5f
            val cx = width * 0.5f
            val cy = height * 0.5f
            return LinearGradient(
                cx - dx, cy - dy, cx + dx, cy + dy,
                stopColors,
                stopPositions,
                Shader.TileMode.CLAMP
            )
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        when (bgSettings.skyMode) {
            SkyBackdropMode.SOLIDO -> {
                paint.color = lightCol
                canvas.drawRect(0f, 0f, width, height, paint)
            }
            SkyBackdropMode.ESTUDIO_ESCURO -> {
                if (bgSettings.skyGradientStops.isNotEmpty() ||
                    bgSettings.skyLightColor != 0xFF3E4E75L ||
                    bgSettings.skyDarkColor != 0xFF0E1320L
                ) {
                    paint.shader = buildSkyGradientShader()
                } else {
                    paint.shader = LinearGradient(
                        0f, 0f, 0f, height,
                        intArrayOf(0xFF1A1E29.toInt(), 0xFF282E3E.toInt()),
                        null,
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, width, height, paint)
            }
            SkyBackdropMode.GRADIENTE_CEU -> {
                paint.shader = buildSkyGradientShader()
                canvas.drawRect(0f, 0f, width, height, paint)
            }
            SkyBackdropMode.GRADE_ESPACIAL -> {
                paint.shader = buildSkyGradientShader()
                canvas.drawRect(0f, 0f, width, height, paint)
                val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.argb(34, 255, 255, 255)
                    strokeWidth = max(1f, min(width, height) * 0.0016f)
                    style = Paint.Style.STROKE
                }
                val step = max(24f, min(width, height) / 14f)
                var gx = 0f
                while (gx <= width) {
                    canvas.drawLine(gx, 0f, gx, height, gridPaint)
                    gx += step
                }
                var gy = 0f
                while (gy <= height) {
                    canvas.drawLine(0f, gy, width, gy, gridPaint)
                    gy += step
                }
            }
            SkyBackdropMode.ESTRELAS_NOTURNO -> {
                paint.shader = buildSkyGradientShader()
                canvas.drawRect(0f, 0f, width, height, paint)
                val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
                val starCount = 110
                for (i in 0 until starCount) {
                    val sx = fastHashNoise(i * 17f, 13f, 911) * width
                    val sy = fastHashNoise(29f, i * 23f, 419) * height
                    val rad = 0.8f + fastHashNoise(i.toFloat(), i * 3f, 77) * (min(width, height) * 0.0035f).coerceAtLeast(1.2f)
                    val alpha = (110 + (fastHashNoise(sx, sy, i) * 145f).toInt()).coerceIn(80, 255)
                    starPaint.color = (alpha shl 24) or 0x00F4F8FF
                    canvas.drawCircle(sx, sy, rad, starPaint)
                }
            }
        }
    }

    fun drawProjectBackgroundToCanvas(
        canvas: Canvas,
        width: Float,
        height: Float,
        bgSettings: CanvasBackgroundSettings,
        drawSkyWhenTransparent: Boolean = false
    ) {
        if (width <= 0f || height <= 0f) return
        if (bgSettings.style == CanvasBackgroundStyle.TRANSPARENTE) {
            if (drawSkyWhenTransparent) {
                drawSkyBackdropToCanvas(canvas, width, height, bgSettings)
            } else {
                canvas.drawColor(android.graphics.Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            }
            return
        }

        val scratch = getScratch()
        val hasTextureOverlay = bgSettings.style == CanvasBackgroundStyle.TEXTURA ||
            bgSettings.style == CanvasBackgroundStyle.PAPEL ||
            bgSettings.style == CanvasBackgroundStyle.IMAGEM ||
            (bgSettings.texturePattern != CanvasTexturePattern.NENHUMA && bgSettings.textureIntensity > 0.01f)
        if (bgSettings.style == CanvasBackgroundStyle.SOLIDO && !hasTextureOverlay) {
            val p = scratch.fillPaint
            p.shader = null
            p.colorFilter = null
            p.color = bgSettings.primaryColor.toInt()
            canvas.drawRect(0f, 0f, width, height, p)
            return
        }

        val wi = width.roundToInt()
        val hi = height.roundToInt()
        if (wi in 1..2048 && hi in 1..2048) {
            val key = BackdropCacheKey(
                isSky = false,
                w = wi,
                h = hi,
                bgSettings = bgSettings,
                drawSkyWhenTransparent = drawSkyWhenTransparent
            )
            var cached = backdropBitmapCache.get(key)
            if (cached == null || cached.isRecycled) {
                cached = Bitmap.createBitmap(wi, hi, Bitmap.Config.ARGB_8888)
                drawProjectBackgroundUncached(Canvas(cached), wi.toFloat(), hi.toFloat(), bgSettings)
                backdropBitmapCache.put(key, cached)
            }
            val bp = scratch.layerAlphaPaint
            bp.alpha = 255
            bp.colorFilter = null
            bp.xfermode = null
            bp.isFilterBitmap = true
            scratch.rectF.set(0f, 0f, width, height)
            canvas.drawBitmap(cached, null, scratch.rectF, bp)
            return
        }

        drawProjectBackgroundUncached(canvas, width, height, bgSettings)
    }

    private fun drawProjectBackgroundUncached(
        canvas: Canvas,
        width: Float,
        height: Float,
        bgSettings: CanvasBackgroundSettings
    ) {
        PaperTextureEngine.drawBackgroundSettingsToCanvas(
            canvas = canvas,
            width = width,
            height = height,
            bg = bgSettings,
            drawCheckerboardWhenTransparent = false
        )
    }

    /**
     * Renders a complete Frame into an existing or pooled Bitmap at target resolution.
     */
    fun renderFrameToBitmap(
        frame: Frame,
        width: Int,
        height: Int,
        backgroundColor: Int = android.graphics.Color.WHITE,
        background: CanvasBackgroundSettings? = null,
        project: AnimationProject? = null,
        tickFloat: Float = 0f,
        applyFilterSmoothing: Boolean = true
    ): Bitmap {
        val clearCol = if (background?.style == CanvasBackgroundStyle.TRANSPARENTE) {
            android.graphics.Color.TRANSPARENT
        } else {
            backgroundColor
        }
        val bitmap = KodanimaBitmapPool.acquire(
            max(1, width),
            max(1, height),
            Bitmap.Config.ARGB_8888,
            clearColor = clearCol
        )
        drawFrameToBitmap(
            frame = frame,
            targetBitmap = bitmap,
            backgroundColor = backgroundColor,
            clearBitmap = false,
            background = background,
            project = project,
            tickFloat = tickFloat,
            applyFilterSmoothing = applyFilterSmoothing
        )
        return bitmap
    }

    data class ViewportCacheDimensions(
        val cacheWidth: Int,
        val cacheHeight: Int,
        val marginPx: Int
    )

    const val DEFAULT_VIEWPORT_OVERSCAN_PX = 8f

    /**
     * Computes viewport cache dimensions slightly larger than screen resolution (minimum +4 px margin per edge)
     * so strokes near screen boundaries never visibly crop or pop in during drawing or panning.
     */
    fun computeViewportCacheDimensions(
        containerWidth: Float,
        containerHeight: Float,
        vpScale: Float,
        overscanScreenPx: Float = DEFAULT_VIEWPORT_OVERSCAN_PX
    ): ViewportCacheDimensions {
        val safeScale = vpScale.coerceAtLeast(0.01f)
        val marginPx = (overscanScreenPx * safeScale).roundToInt().coerceAtLeast(4)
        val baseW = (containerWidth * safeScale).roundToInt().coerceAtLeast(1)
        val baseH = (containerHeight * safeScale).roundToInt().coerceAtLeast(1)
        return ViewportCacheDimensions(
            cacheWidth = baseW + marginPx * 2,
            cacheHeight = baseH + marginPx * 2,
            marginPx = marginPx
        )
    }

    /**
     * Computes project-space visible bounds expanded by screen-space overscan margin (>= 4px)
     * plus zoom-compensated stroke padding so edge strokes never pop in late.
     */
    fun computeOverscannedVisibleProjectBounds(
        projToScreenMatrix: android.graphics.Matrix,
        containerWidth: Float,
        containerHeight: Float,
        screenOverscanPx: Float,
        zoom: Float
    ): RectF? {
        val inv = android.graphics.Matrix()
        if (!projToScreenMatrix.invert(inv)) return null
        val margin = screenOverscanPx.coerceAtLeast(4f)
        val corners = floatArrayOf(
            -margin, -margin,
            containerWidth + margin, -margin,
            containerWidth + margin, containerHeight + margin,
            -margin, containerHeight + margin
        )
        inv.mapPoints(corners)
        val safeZ = zoom.coerceAtLeast(0.05f)
        val pad = (140f / safeZ).coerceIn(64f, 600f)
        val minX = min(min(corners[0], corners[2]), min(corners[4], corners[6])) - pad
        val maxX = max(max(corners[0], corners[2]), max(corners[4], corners[6])) + pad
        val minY = min(min(corners[1], corners[3]), min(corners[5], corners[7])) - pad
        val maxY = max(max(corners[1], corners[3]), max(corners[5], corners[7])) + pad
        return RectF(minX, minY, maxX, maxY)
    }

    /**
     * Orders frame layers bottom-to-top, placing per-frame sub-layers marked [Layer.placeBelowFrame]
     * underneath global timeline layers and remaining sub-layers on top.
     */
    fun composeOrderedFrameLayers(
        timelineLayers: List<Layer>,
        localLayers: List<Layer>
    ): List<Layer> {
        if (localLayers.isEmpty()) return timelineLayers
        var hasBelow = false
        var hasAbove = false
        for (l in localLayers) {
            if (l.placeBelowFrame) hasBelow = true else hasAbove = true
        }
        if (!hasBelow) return timelineLayers + localLayers
        if (!hasAbove) return localLayers + timelineLayers
        val out = ArrayList<Layer>(timelineLayers.size + localLayers.size)
        for (l in localLayers) if (l.placeBelowFrame) out.add(l)
        out.addAll(timelineLayers)
        for (l in localLayers) if (!l.placeBelowFrame) out.add(l)
        return out
    }

    fun composeOrderedFrameLayers(frame: Frame): List<Layer> {
        return composeOrderedFrameLayers(frame.layers, frame.localLayers)
    }

    /**
     * Renders only selected reference layers (when non-empty) or all visible layers into a pooled Bitmap.
     */
    fun renderSelectedLayersToBitmap(
        frame: Frame,
        width: Int,
        height: Int,
        selectedLayerIds: Set<String>?,
        backgroundColor: Int = android.graphics.Color.WHITE
    ): Bitmap {
        if (selectedLayerIds.isNullOrEmpty()) {
            return renderFrameToBitmap(frame, width, height, backgroundColor)
        }
        val bitmap = KodanimaBitmapPool.acquire(
            max(1, width),
            max(1, height),
            Bitmap.Config.ARGB_8888,
            clearColor = backgroundColor
        )
        val canvas = Canvas(bitmap)
        val allLayers = composeOrderedFrameLayers(frame)
        val filtered = allLayers.filter { it.id in selectedLayerIds }
        drawLayersStackToCanvas(
            layers = filtered,
            canvas = canvas,
            targetWidth = bitmap.width,
            targetHeight = bitmap.height
        )
        return bitmap
    }

    /**
     * Renders selected (or all visible) layers across an arbitrary project-space window (supporting
     * off-canvas drawings) into a pooled Bitmap at [renderScale].
     */
    fun renderSelectedLayersRegionToBitmap(
        frame: Frame,
        width: Int,
        height: Int,
        selectedLayerIds: Set<String>?,
        offsetX: Float = 0f,
        offsetY: Float = 0f,
        renderScale: Float = 1.0f,
        projectWidth: Int = width,
        projectHeight: Int = height,
        backgroundColor: Int = android.graphics.Color.TRANSPARENT
    ): Bitmap {
        val bitmap = KodanimaBitmapPool.acquire(
            max(1, width),
            max(1, height),
            Bitmap.Config.ARGB_8888,
            clearColor = backgroundColor
        )
        val canvas = Canvas(bitmap)
        val allLayers = composeOrderedFrameLayers(frame)
        val targetLayers = if (selectedLayerIds.isNullOrEmpty()) {
            allLayers
        } else {
            allLayers.filter { it.id in selectedLayerIds }
        }
        val vpMat = android.graphics.Matrix().apply {
            postTranslate(-offsetX, -offsetY)
            postScale(renderScale, renderScale)
        }
        drawLayersStackToCanvas(
            layers = targetLayers,
            canvas = canvas,
            targetWidth = projectWidth,
            targetHeight = projectHeight,
            allowOutOfBounds = true,
            viewportMatrix = vpMat,
            viewportWidth = bitmap.width,
            viewportHeight = bitmap.height
        )
        return bitmap
    }

    fun drawFrameTextsToCanvas(
        frame: Frame,
        canvas: Canvas,
        embeddedFonts: List<MangaFontAsset>,
        context: Context? = null,
        selectedBalloonId: String? = null,
        selectedLooseTextId: String? = null
    ) {
        if (frame.balloons.isEmpty() && frame.looseTexts.isEmpty()) return
        for (balloon in frame.balloons) {
            MangaBalloonEngine.drawBalloon(
                canvas = canvas,
                balloon = balloon,
                embeddedFonts = embeddedFonts,
                context = context,
                isSelected = (selectedBalloonId != null && balloon.id == selectedBalloonId)
            )
        }
        for (item in frame.looseTexts) {
            MangaBalloonEngine.drawLooseText(
                canvas = canvas,
                item = item,
                embeddedFonts = embeddedFonts,
                context = context,
                isSelected = (selectedLooseTextId != null && item.id == selectedLooseTextId)
            )
        }
    }

    private fun tryDrawRiggedLayer(
        layer: Layer,
        canvas: Canvas,
        targetWidth: Int,
        targetHeight: Int,
        alphaMultiplier: Float,
        colorFilterOverride: ColorFilter?,
        extraStrokes: List<DrawingStroke>?,
        densityMultiplier: Float,
        rigSetups: List<RigSetup>,
        tickFloat: Float
    ): Boolean {
        if (rigSetups.isEmpty()) return false
        var matchedRig: RigSetup? = null
        var matchedMesh: RigMesh? = null
        for (rig in rigSetups) {
            if (!rig.isVisible) continue
            val m = rig.meshes.firstOrNull { it.ownerLayerId == layer.id }
            if (m != null && m.vertices.isNotEmpty() && m.triangles.isNotEmpty()) {
                matchedRig = rig
                matchedMesh = m
                break
            }
        }
        val rig = matchedRig ?: return false
        val mesh = matchedMesh ?: return false
        if (rig.bones.isEmpty() && mesh.pins.isEmpty()) return false

        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (v in mesh.vertices) {
            if (v.x < minX) minX = v.x
            if (v.y < minY) minY = v.y
            if (v.x > maxX) maxX = v.x
            if (v.y > maxY) maxY = v.y
        }
        val meshW = (maxX - minX).coerceAtLeast(16f)
        val meshH = (maxY - minY).coerceAtLeast(16f)
        val bmpW = meshW.roundToInt().coerceIn(32, 1280)
        val bmpH = meshH.roundToInt().coerceIn(32, 1280)
        val scaleX = bmpW.toFloat() / meshW
        val scaleY = bmpH.toFloat() / meshH

        val srcBmp = KodanimaBitmapPool.acquire(bmpW, bmpH, Bitmap.Config.ARGB_8888, android.graphics.Color.TRANSPARENT)
        try {
            val sc = Canvas(srcBmp)
            sc.save()
            sc.scale(scaleX, scaleY)
            sc.translate(-minX, -minY)
            drawLayerToCanvas(
                layer = layer.copy(opacity = 1.0f),
                canvas = sc,
                targetWidth = targetWidth,
                targetHeight = targetHeight,
                alphaMultiplier = 1.0f,
                colorFilterOverride = colorFilterOverride,
                visibleBounds = null,
                extraStrokes = extraStrokes,
                densityMultiplier = densityMultiplier,
                allowOutOfBounds = true
            )
            sc.restore()

            val bonePoses = RigSkinningEngine.evaluateRigPoseAtTick(rig, tickFloat)
            val deformedXy = RigSkinningEngine.deformMesh(mesh, bonePoses)
            RigSkinningEngine.drawWarpedBitmapWithMesh(
                canvas = canvas,
                sourceBitmap = srcBmp,
                mesh = mesh,
                deformedXy = deformedXy,
                meshLeft = minX,
                meshTop = minY,
                meshWidth = meshW,
                meshHeight = meshH,
                opacity = (layer.opacity * alphaMultiplier).coerceIn(0f, 1f)
            )
        } finally {
            KodanimaBitmapPool.release(srcBmp)
        }
        return true
    }

    /**
     * Renders a complete Frame directly into a caller-supplied mutable Bitmap (zero allocation).
     */
    fun drawFrameToBitmap(
        frame: Frame,
        targetBitmap: Bitmap,
        backgroundColor: Int = android.graphics.Color.WHITE,
        clearBitmap: Boolean = true,
        background: CanvasBackgroundSettings? = null,
        drawSkyWhenTransparent: Boolean = false,
        project: AnimationProject? = null,
        tickFloat: Float = 0f,
        applyFilterSmoothing: Boolean = true,
        context: Context? = null
    ) {
        val canvas = Canvas(targetBitmap)
        val w = targetBitmap.width
        val h = targetBitmap.height
        if (background != null) {
            drawProjectBackgroundToCanvas(
                canvas = canvas,
                width = w.toFloat(),
                height = h.toFloat(),
                bgSettings = background,
                drawSkyWhenTransparent = drawSkyWhenTransparent
            )
        } else if (clearBitmap) {
            if (backgroundColor != android.graphics.Color.TRANSPARENT) {
                canvas.drawColor(backgroundColor)
            } else {
                canvas.drawColor(android.graphics.Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            }
        }
        val combinedLayers = composeOrderedFrameLayers(frame)
        val rigs = project?.rigSetups ?: emptyList()
        drawLayersStackToCanvas(
            layers = combinedLayers,
            canvas = canvas,
            targetWidth = w,
            targetHeight = h,
            applyFilterSmoothing = applyFilterSmoothing,
            rigSetups = rigs,
            tickFloat = tickFloat
        )
        if (project != null && project.symbolInstances.isNotEmpty()) {
            drawActiveSymbolsToCanvas(
                project = project,
                tickFloat = tickFloat,
                canvas = canvas,
                targetWidth = w,
                targetHeight = h,
                allowOutOfBounds = false
            )
        }
        drawFrameTextsToCanvas(
            frame = frame,
            canvas = canvas,
            embeddedFonts = project?.embeddedFonts ?: emptyList(),
            context = context
        )
    }

    data class SymbolWorldProjection(
        val bounds: RectF,
        val pivotX: Float,
        val pivotY: Float
    )

    fun computeSymbolInstanceWorldBounds(
        project: AnimationProject,
        instance: TimelineSymbolInstance,
        tickFloat: Float,
        movieClipElapsedTicks: Float? = null
    ): SymbolWorldProjection {
        val symById = project.symbols.associateBy { it.id }
        val projW = project.resolution.width.toFloat().coerceAtLeast(1f)
        val projH = project.resolution.height.toFloat().coerceAtLeast(1f)
        val rect = computeSymbolBoundsRecursive(
            inst = instance,
            symById = symById,
            tickFloat = tickFloat,
            movieClipElapsedTicks = movieClipElapsedTicks,
            projW = projW,
            projH = projH,
            parentMat = null,
            depth = 0,
            visitedSymbolIds = emptySet()
        )
        val sym = symById[instance.symbolId]
        val evalTf = TimelineTrackEngine.evaluateSymbolInstanceAtTick(instance, tickFloat)
        val pX = when {
            instance.hasCustomPivot -> instance.pivotX
            sym != null && sym.hasCustomPivot -> sym.pivotX
            else -> projW * 0.5f
        }
        val pY = when {
            instance.hasCustomPivot -> instance.pivotY
            sym != null && sym.hasCustomPivot -> sym.pivotY
            else -> projH * 0.5f
        }
        val safeRect = rect ?: RectF(pX - 96f, pY - 96f, pX + 96f, pY + 96f)
        return SymbolWorldProjection(
            bounds = safeRect,
            pivotX = pX + evalTf.x,
            pivotY = pY + evalTf.y
        )
    }

    private fun computeSymbolBoundsRecursive(
        inst: TimelineSymbolInstance,
        symById: Map<String, TimelineSymbolDefinition>,
        tickFloat: Float,
        movieClipElapsedTicks: Float?,
        projW: Float,
        projH: Float,
        parentMat: android.graphics.Matrix?,
        depth: Int,
        visitedSymbolIds: Set<String>
    ): RectF? {
        if (depth > 12 || inst.symbolId in visitedSymbolIds) return null
        val sym = symById[inst.symbolId] ?: return null
        val evalTf = TimelineTrackEngine.evaluateSymbolInstanceAtTick(inst, tickFloat)
        val pX = when {
            inst.hasCustomPivot -> inst.pivotX
            sym.hasCustomPivot -> sym.pivotX
            else -> projW * 0.5f
        }
        val pY = when {
            inst.hasCustomPivot -> inst.pivotY
            sym.hasCustomPivot -> sym.pivotY
            else -> projH * 0.5f
        }
        val localMat = android.graphics.Matrix().apply {
            postTranslate(-pX, -pY)
            postScale(evalTf.scaleX, evalTf.scaleY)
            if (kotlin.math.abs(evalTf.rotationZ) > 0.001f) {
                postRotate(evalTf.rotationZ)
            }
            postTranslate(pX + evalTf.x, pY + evalTf.y)
        }
        val worldMat = android.graphics.Matrix().apply {
            if (parentMat != null) set(parentMat)
            preConcat(localMat)
        }

        val frame = TimelineTrackEngine.resolveSymbolInternalFrame(sym, inst, tickFloat, movieClipElapsedTicks)
        var acc: RectF? = null
        fun unionLocalRect(r: RectF) {
            val mapped = RectF(r)
            worldMat.mapRect(mapped)
            if (acc == null) acc = mapped else acc!!.union(mapped)
        }
        if (frame != null) {
            for (layer in composeOrderedFrameLayers(frame)) {
                if (!layer.isVisible || layer.opacity <= 0f) continue
                for (st in layer.strokes) {
                    if (st.points.isEmpty()) continue
                    val pad = st.brushSize * 0.6f + 4f
                    val minX = (if (st.minX != Float.MAX_VALUE) st.minX else st.points.minOf { it.x }) - pad
                    val minY = (if (st.minY != Float.MAX_VALUE) st.minY else st.points.minOf { it.y }) - pad
                    val maxX = (if (st.maxX != -Float.MAX_VALUE) st.maxX else st.points.maxOf { it.x }) + pad
                    val maxY = (if (st.maxY != -Float.MAX_VALUE) st.maxY else st.points.maxOf { it.y }) + pad
                    unionLocalRect(RectF(minX, minY, maxX, maxY))
                }
            }
        }
        val childTickIdx = TimelineTrackEngine.resolveSymbolInternalTickIndex(sym, inst, tickFloat, movieClipElapsedTicks)
        val childTickFloat = childTickIdx.toFloat()
        val nextVisited = visitedSymbolIds + sym.id
        for (child in sym.symbolInstances) {
            if (!child.isVisible) continue
            if (childTickIdx !in child.startTick until (child.startTick + max(1, child.durationTicks))) continue
            val childBounds = computeSymbolBoundsRecursive(
                inst = child,
                symById = symById,
                tickFloat = childTickFloat,
                movieClipElapsedTicks = movieClipElapsedTicks,
                projW = projW,
                projH = projH,
                parentMat = worldMat,
                depth = depth + 1,
                visitedSymbolIds = nextVisited
            )
            if (childBounds != null) {
                if (acc == null) acc = RectF(childBounds) else acc!!.union(childBounds)
            }
        }
        if (acc == null && sym.sourceWidth > 0f && sym.sourceHeight > 0f) {
            val halfW = sym.sourceWidth * 0.5f
            val halfH = sym.sourceHeight * 0.5f
            unionLocalRect(RectF(pX - halfW, pY - halfH, pX + halfW, pY + halfH))
        }
        return acc
    }

    /**
     * Composites all TimelineSymbolInstance blocks active at [tickFloat] recursively (supports parent->child
     * Symbol nesting, registration Pivot transforms, Graphic LOOP/PLAY_ONCE/SINGLE_FRAME, MovieClip
     * independent timelines, and Adobe Flash CS3-style Symbol Effects).
     */
    fun drawActiveSymbolsToCanvas(
        project: AnimationProject,
        tickFloat: Float,
        canvas: Canvas,
        targetWidth: Int,
        targetHeight: Int,
        allowOutOfBounds: Boolean = true,
        viewportMatrix: android.graphics.Matrix? = null,
        viewportWidth: Int = targetWidth,
        viewportHeight: Int = targetHeight,
        excludeSymbolId: String? = null,
        excludeInstanceId: String? = null,
        alphaMultiplier: Float = 1.0f,
        movieClipElapsedTicks: Float? = null
    ) {
        if (project.symbolInstances.isEmpty() || project.symbols.isEmpty()) return
        val symById = project.symbols.associateBy { it.id }
        drawSymbolInstancesRecursive(
            instances = project.symbolInstances,
            symById = symById,
            tickFloat = tickFloat,
            canvas = canvas,
            targetWidth = targetWidth,
            targetHeight = targetHeight,
            allowOutOfBounds = allowOutOfBounds,
            parentMatrix = viewportMatrix,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            excludeSymbolId = excludeSymbolId,
            excludeInstanceId = excludeInstanceId,
            alphaMultiplier = alphaMultiplier,
            movieClipElapsedTicks = movieClipElapsedTicks,
            depth = 0,
            visitedSymbolIds = emptySet(),
            rigSetups = project.rigSetups
        )
    }

    private fun drawSymbolInstancesRecursive(
        instances: List<TimelineSymbolInstance>,
        symById: Map<String, TimelineSymbolDefinition>,
        tickFloat: Float,
        canvas: Canvas,
        targetWidth: Int,
        targetHeight: Int,
        allowOutOfBounds: Boolean,
        parentMatrix: android.graphics.Matrix?,
        viewportWidth: Int,
        viewportHeight: Int,
        excludeSymbolId: String?,
        excludeInstanceId: String?,
        alphaMultiplier: Float,
        movieClipElapsedTicks: Float?,
        depth: Int,
        visitedSymbolIds: Set<String>,
        rigSetups: List<RigSetup> = emptyList()
    ) {
        if (depth > 12 || instances.isEmpty()) return
        val curTick = kotlin.math.floor(tickFloat.toDouble()).toInt().coerceAtLeast(0)
        val activeInstances = instances.filter { inst ->
            inst.isVisible &&
                inst.symbolId != excludeSymbolId &&
                inst.id != excludeInstanceId &&
                inst.symbolId !in visitedSymbolIds &&
                curTick >= inst.startTick &&
                curTick < inst.startTick + inst.durationTicks.coerceAtLeast(1)
        }
        if (activeInstances.isEmpty()) return

        val scratch = getScratch()
        val paint = scratch.layerAlphaPaint
        val cx = targetWidth * 0.5f
        val cy = targetHeight * 0.5f
        val bmpW = targetWidth.coerceAtLeast(1)
        val bmpH = targetHeight.coerceAtLeast(1)

        // Prepare Flyweight Master & Viewport Frustum Culling plan via Rust/Kotlin bridge
        val symIdCounts = HashMap<String, Int>(activeInstances.size)
        val resolvedTicks = IntArray(activeInstances.size)
        val cullInputs = activeInstances.mapIndexed { idx, inst ->
            val sym = symById[inst.symbolId]
            val internalTickIdx = if (sym != null) {
                TimelineTrackEngine.resolveSymbolInternalTickIndex(
                    symbol = sym,
                    instance = inst,
                    timelineTickFloat = tickFloat,
                    movieClipElapsedTicks = movieClipElapsedTicks
                )
            } else 0
            resolvedTicks[idx] = internalTickIdx
            val fwKey = "${inst.symbolId}:$internalTickIdx"
            symIdCounts[fwKey] = (symIdCounts[fwKey] ?: 0) + 1

            val evalTf = TimelineTrackEngine.evaluateSymbolInstanceAtTick(inst, tickFloat)
            val pX = when {
                inst.hasCustomPivot -> inst.pivotX
                sym != null && sym.hasCustomPivot -> sym.pivotX
                else -> cx
            }
            val pY = when {
                inst.hasCustomPivot -> inst.pivotY
                sym != null && sym.hasCustomPivot -> sym.pivotY
                else -> cy
            }
            val tfMat = android.graphics.Matrix().apply {
                if (parentMatrix != null) set(parentMatrix)
                preTranslate(pX + evalTf.x, pY + evalTf.y)
                preRotate(evalTf.rotationZ)
                preScale(evalTf.scaleX, evalTf.scaleY)
                preTranslate(-pX, -pY)
            }
            val halfW = ((sym?.sourceWidth ?: targetWidth.toFloat()).coerceAtLeast(120f)) * 0.65f + 48f
            val halfH = ((sym?.sourceHeight ?: targetHeight.toFloat()).coerceAtLeast(120f)) * 0.65f + 48f
            val localRect = RectF(pX - halfW, pY - halfH, pX + halfW, pY + halfH)
            tfMat.mapRect(localRect)
            NativeRustBridge.SymbolBoundsItem(
                instanceId = inst.id,
                symbolId = inst.symbolId,
                internalTick = internalTickIdx,
                minX = localRect.left,
                minY = localRect.top,
                maxX = localRect.right,
                maxY = localRect.bottom
            )
        }
        val cullPlan = if (viewportWidth > 0 && viewportHeight > 0 && parentMatrix != null) {
            NativeRustBridge.planSymbolFlyweightAndCull(
                items = cullInputs,
                vpLeft = -96f,
                vpTop = -96f,
                vpRight = viewportWidth + 96f,
                vpBottom = viewportHeight + 96f
            )
        } else null

        for ((idx, inst) in activeInstances.withIndex()) {
            // Check if a Rig binds this symbol instance (and may swap symbol definition at current tick!)
            var rigForInst: RigSetup? = null
            var meshForInst: RigMesh? = null
            var evaluatedPosesForInst: List<RigSkinningEngine.EvaluatedBonePose>? = null
            var effectiveSymbolId = inst.symbolId
            if (rigSetups.isNotEmpty()) {
                for (r in rigSetups) {
                    if (!r.isVisible) continue
                    val m = r.meshes.firstOrNull { it.ownerSymbolInstanceId == inst.id }
                    val bAttached = r.bones.firstOrNull { it.attachedSymbolInstanceId == inst.id }
                    if (m != null || bAttached != null) {
                        rigForInst = r
                        meshForInst = m
                        val poses = RigSkinningEngine.evaluateRigPoseAtTick(r, tickFloat)
                        evaluatedPosesForInst = poses
                        val swapOverride = poses.firstOrNull {
                            it.bone.attachedSymbolInstanceId == inst.id && !it.effectiveSymbolId.isNullOrBlank()
                        }?.effectiveSymbolId
                        if (!swapOverride.isNullOrBlank() && symById.containsKey(swapOverride)) {
                            effectiveSymbolId = swapOverride
                        }
                        break
                    }
                }
            }

            val sym = symById[effectiveSymbolId] ?: continue
            if (cullPlan != null && inst.id !in cullPlan.visibleInstanceIds && rigForInst == null) continue

            val evalTf = TimelineTrackEngine.evaluateSymbolInstanceAtTick(inst, tickFloat)
            val internalTickIdx = if (effectiveSymbolId == inst.symbolId) {
                resolvedTicks[idx]
            } else {
                TimelineTrackEngine.resolveSymbolInternalTickIndex(
                    symbol = sym,
                    instance = inst,
                    timelineTickFloat = tickFloat,
                    movieClipElapsedTicks = movieClipElapsedTicks
                )
            }
            val internalFrame = TimelineTrackEngine.resolveSymbolInternalFrame(
                symbol = sym,
                instance = inst,
                timelineTickFloat = tickFloat,
                movieClipElapsedTicks = movieClipElapsedTicks
            )
            val internalLayers = if (internalFrame != null) composeOrderedFrameLayers(internalFrame) else emptyList()
            val hasNested = sym.symbolInstances.isNotEmpty()
            if (internalLayers.isEmpty() && !hasNested) continue

            val fx = inst.effects
            val effGlow = max(fx.glowRadius, evalTf.glowRadius)
            val effBlur = max(fx.blurRadius, evalTf.blurRadius)
            val effAlpha = (evalTf.opacity * fx.opacity * alphaMultiplier).coerceIn(0f, 1f)
            if (effAlpha <= 0.005f) continue

            val pX = when {
                inst.hasCustomPivot -> inst.pivotX
                sym.hasCustomPivot -> sym.pivotX
                else -> cx
            }
            val pY = when {
                inst.hasCustomPivot -> inst.pivotY
                sym.hasCustomPivot -> sym.pivotY
                else -> cy
            }

            val isSharedFlyweight = (symIdCounts["$effectiveSymbolId:$internalTickIdx"] ?: 1) > 1
            val needsOffscreenBuffer = isSharedFlyweight || effAlpha < 0.99f || (sym.type == TimelineSymbolType.EFFECTS && (
                effGlow > 0.5f ||
                    effBlur > 0.5f ||
                    fx.dropShadowRadius > 0.2f ||
                    fx.tintStrength > 0.02f ||
                    fx.blendEffect != LayerBlendEffect.NORMAL
                ))

            val tfMatrix = android.graphics.Matrix().apply {
                if (parentMatrix != null) {
                    set(parentMatrix)
                }
                preTranslate(pX + evalTf.x, pY + evalTf.y)
                preRotate(evalTf.rotationZ)
                preScale(evalTf.scaleX, evalTf.scaleY)
                preTranslate(-pX, -pY)
            }

            val nextVisited = visitedSymbolIds + sym.id
            val childTickFloat = internalTickIdx.toFloat()

            // If bound to a 2D Mesh + Bone Rig, deform symbol source cleanly using Dual Quaternion Skinning
            val mesh = meshForInst
            val poses = evaluatedPosesForInst
            if (rigForInst != null && mesh != null && mesh.vertices.isNotEmpty() && mesh.triangles.isNotEmpty() &&
                poses != null && (poses.isNotEmpty() || mesh.pins.isNotEmpty())
            ) {
                var minX = Float.MAX_VALUE
                var minY = Float.MAX_VALUE
                var maxX = -Float.MAX_VALUE
                var maxY = -Float.MAX_VALUE
                for (v in mesh.vertices) {
                    if (v.x < minX) minX = v.x
                    if (v.y < minY) minY = v.y
                    if (v.x > maxX) maxX = v.x
                    if (v.y > maxY) maxY = v.y
                }
                val meshW = (maxX - minX).coerceAtLeast(16f)
                val meshH = (maxY - minY).coerceAtLeast(16f)
                val warpBmpW = meshW.roundToInt().coerceIn(32, 1280)
                val warpBmpH = meshH.roundToInt().coerceIn(32, 1280)
                val sx = warpBmpW.toFloat() / meshW
                val sy = warpBmpH.toFloat() / meshH
                val srcBmp = KodanimaBitmapPool.acquire(warpBmpW, warpBmpH, Bitmap.Config.ARGB_8888, android.graphics.Color.TRANSPARENT)
                try {
                    val sc = Canvas(srcBmp)
                    sc.save()
                    sc.scale(sx, sy)
                    sc.translate(-minX, -minY)
                    if (internalLayers.isNotEmpty()) {
                        drawLayersStackToCanvas(
                            layers = internalLayers,
                            canvas = sc,
                            targetWidth = targetWidth,
                            targetHeight = targetHeight,
                            allowOutOfBounds = true
                        )
                    }
                    if (hasNested) {
                        drawSymbolInstancesRecursive(
                            instances = sym.symbolInstances,
                            symById = symById,
                            tickFloat = childTickFloat,
                            canvas = sc,
                            targetWidth = targetWidth,
                            targetHeight = targetHeight,
                            allowOutOfBounds = true,
                            parentMatrix = null,
                            viewportWidth = warpBmpW,
                            viewportHeight = warpBmpH,
                            excludeSymbolId = excludeSymbolId,
                            excludeInstanceId = excludeInstanceId,
                            alphaMultiplier = 1.0f,
                            movieClipElapsedTicks = movieClipElapsedTicks,
                            depth = depth + 1,
                            visitedSymbolIds = nextVisited,
                            rigSetups = rigSetups
                        )
                    }
                    sc.restore()
                    val deformedXy = RigSkinningEngine.deformMesh(mesh, poses)
                    canvas.save()
                    if (parentMatrix != null) {
                        canvas.concat(parentMatrix)
                    }
                    RigSkinningEngine.drawWarpedBitmapWithMesh(
                        canvas = canvas,
                        sourceBitmap = srcBmp,
                        mesh = mesh,
                        deformedXy = deformedXy,
                        meshLeft = minX,
                        meshTop = minY,
                        meshWidth = meshW,
                        meshHeight = meshH,
                        opacity = effAlpha
                    )
                    canvas.restore()
                } finally {
                    KodanimaBitmapPool.release(srcBmp)
                }
                continue
            }

            if (!needsOffscreenBuffer && effAlpha >= 0.99f) {
                if (internalLayers.isNotEmpty()) {
                    drawLayersStackToCanvas(
                        layers = internalLayers,
                        canvas = canvas,
                        targetWidth = targetWidth,
                        targetHeight = targetHeight,
                        allowOutOfBounds = allowOutOfBounds,
                        viewportMatrix = tfMatrix,
                        viewportWidth = viewportWidth,
                        viewportHeight = viewportHeight
                    )
                }
                if (hasNested) {
                    drawSymbolInstancesRecursive(
                        instances = sym.symbolInstances,
                        symById = symById,
                        tickFloat = childTickFloat,
                        canvas = canvas,
                        targetWidth = targetWidth,
                        targetHeight = targetHeight,
                        allowOutOfBounds = allowOutOfBounds,
                        parentMatrix = tfMatrix,
                        viewportWidth = viewportWidth,
                        viewportHeight = viewportHeight,
                        excludeSymbolId = excludeSymbolId,
                        excludeInstanceId = excludeInstanceId,
                        alphaMultiplier = 1.0f,
                        movieClipElapsedTicks = movieClipElapsedTicks,
                        depth = depth + 1,
                        visitedSymbolIds = nextVisited,
                        rigSetups = rigSetups
                    )
                }
            } else {
                val contentSig = sym.internalFrames.hashCode() xor sym.symbolInstances.hashCode()
                val flyweightCacheKey = if (excludeSymbolId == null && excludeInstanceId == null) {
                    "${sym.id}|$internalTickIdx|$contentSig|${bmpW}x${bmpH}"
                } else null
                val cachedMaster = flyweightCacheKey?.let {
                    symbolMasterBitmapCache.get(it)?.takeIf { b -> !b.isRecycled && b.width == bmpW && b.height == bmpH }
                }
                var pooledLocalBmp: Bitmap? = null
                val symBmp = cachedMaster ?: run {
                    val b = if (flyweightCacheKey != null && isSharedFlyweight) {
                        Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                    } else {
                        KodanimaBitmapPool.acquire(bmpW, bmpH, Bitmap.Config.ARGB_8888, android.graphics.Color.TRANSPARENT)
                            .also { pooledLocalBmp = it }
                    }
                    val sc = Canvas(b)
                    if (internalLayers.isNotEmpty()) {
                        drawLayersStackToCanvas(
                            layers = internalLayers,
                            canvas = sc,
                            targetWidth = targetWidth,
                            targetHeight = targetHeight,
                            allowOutOfBounds = false
                        )
                    }
                    if (hasNested) {
                        drawSymbolInstancesRecursive(
                            instances = sym.symbolInstances,
                            symById = symById,
                            tickFloat = childTickFloat,
                            canvas = sc,
                            targetWidth = targetWidth,
                            targetHeight = targetHeight,
                            allowOutOfBounds = false,
                            parentMatrix = null,
                            viewportWidth = bmpW,
                            viewportHeight = bmpH,
                            excludeSymbolId = excludeSymbolId,
                            excludeInstanceId = excludeInstanceId,
                            alphaMultiplier = 1.0f,
                            movieClipElapsedTicks = movieClipElapsedTicks,
                            depth = depth + 1,
                            visitedSymbolIds = nextVisited
                        )
                    }
                    if (flyweightCacheKey != null && isSharedFlyweight) {
                        symbolMasterBitmapCache.put(flyweightCacheKey, b)
                    }
                    b
                }
                try {
                    val tintFiltered = if (sym.type == TimelineSymbolType.EFFECTS && fx.tintStrength > 0.02f) {
                        val s = fx.tintStrength.coerceIn(0f, 1f)
                        val tCol = fx.tintColorArgb.toInt()
                        val tr = ((tCol ushr 16) and 0xFF) / 255f
                        val tg = ((tCol ushr 8) and 0xFF) / 255f
                        val tb = (tCol and 0xFF) / 255f
                        val cm = android.graphics.ColorMatrix(
                            floatArrayOf(
                                1f - s + s * tr, 0f, 0f, 0f, s * tr * 40f,
                                0f, 1f - s + s * tg, 0f, 0f, s * tg * 40f,
                                0f, 0f, 1f - s + s * tb, 0f, s * tb * 40f,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                        android.graphics.ColorMatrixColorFilter(cm)
                    } else null

                    canvas.save()
                    canvas.concat(tfMatrix)

                    // Optional Drop Shadow behind Symbol
                    if (sym.type == TimelineSymbolType.EFFECTS && fx.dropShadowRadius > 0.2f) {
                        paint.reset()
                        paint.isFilterBitmap = true
                        paint.alpha = (effAlpha * 140f).roundToInt().coerceIn(0, 255)
                        paint.colorFilter = android.graphics.PorterDuffColorFilter(fx.dropShadowColorArgb.toInt(), PorterDuff.Mode.SRC_IN)
                        canvas.drawBitmap(symBmp, fx.dropShadowOffsetX, fx.dropShadowOffsetY, paint)
                    }

                    // Optional Glow Halo behind Symbol
                    if (sym.type == TimelineSymbolType.EFFECTS && effGlow > 0.5f) {
                        val downFactor = (1f + effGlow * 0.25f).coerceIn(1.5f, 8f)
                        val dw = (bmpW / downFactor).roundToInt().coerceIn(16, bmpW)
                        val dh = (bmpH / downFactor).roundToInt().coerceIn(16, bmpH)
                        val glowBmp = KodanimaBitmapPool.acquire(dw, dh, Bitmap.Config.ARGB_8888, android.graphics.Color.TRANSPARENT)
                        try {
                            val gc = Canvas(glowBmp)
                            paint.reset()
                            paint.isFilterBitmap = true
                            paint.colorFilter = android.graphics.PorterDuffColorFilter(fx.glowColorArgb.toInt(), PorterDuff.Mode.SRC_IN)
                            gc.drawBitmap(symBmp, null, android.graphics.Rect(0, 0, dw, dh), paint)
                            paint.colorFilter = null
                            paint.alpha = (effAlpha * 175f).roundToInt().coerceIn(0, 255)
                            paint.xfermode = android.graphics.PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                            canvas.drawBitmap(glowBmp, null, android.graphics.RectF(0f, 0f, targetWidth.toFloat(), targetHeight.toFloat()), paint)
                        } finally {
                            paint.xfermode = null
                            KodanimaBitmapPool.release(glowBmp)
                        }
                    }

                    // Main Symbol Pass (with optional Blur + Tint + BlendEffect + Opacity)
                    paint.reset()
                    paint.isFilterBitmap = true
                    paint.isAntiAlias = true
                    paint.alpha = (effAlpha * 255f).roundToInt().coerceIn(0, 255)
                    paint.colorFilter = tintFiltered
                    applyLayerBlendMode(paint, if (sym.type == TimelineSymbolType.EFFECTS) fx.blendEffect else LayerBlendEffect.NORMAL)

                    if (sym.type == TimelineSymbolType.EFFECTS && effBlur > 0.5f) {
                        val downFactor = (1f + effBlur * 0.35f).coerceIn(1.5f, 10f)
                        val bw = (bmpW / downFactor).roundToInt().coerceIn(12, bmpW)
                        val bh = (bmpH / downFactor).roundToInt().coerceIn(12, bmpH)
                        val blurBmp = KodanimaBitmapPool.acquire(bw, bh, Bitmap.Config.ARGB_8888, android.graphics.Color.TRANSPARENT)
                        try {
                            Canvas(blurBmp).drawBitmap(symBmp, null, android.graphics.Rect(0, 0, bw, bh), null)
                            canvas.drawBitmap(blurBmp, null, android.graphics.RectF(0f, 0f, targetWidth.toFloat(), targetHeight.toFloat()), paint)
                        } finally {
                            KodanimaBitmapPool.release(blurBmp)
                        }
                    } else {
                        canvas.drawBitmap(symBmp, 0f, 0f, paint)
                    }
                    paint.xfermode = null
                    paint.colorFilter = null
                    canvas.restore()
                } finally {
                    pooledLocalBmp?.let { KodanimaBitmapPool.release(it) }
                }
            }
        }
    }

    /**
     * Composites a stack of layers supporting LayerBlendEffect and Clipping Mask ("Máscara de Recorte").
     * Zero extra allocations on standard NORMAL non-clipped stacks.
     */
    fun drawLayersStackToCanvas(
        layers: List<Layer>,
        canvas: Canvas,
        targetWidth: Int,
        targetHeight: Int,
        colorFilterOverride: ColorFilter? = null,
        visibleBounds: RectF? = null,
        extraStrokesByLayerIndex: Map<Int, List<DrawingStroke>>? = null,
        baseLayerForFirstClipped: Layer? = null,
        baseExtraStrokes: List<DrawingStroke>? = null,
        densityMultiplier: Float = HardwareCapabilitiesEngine.currentProfile.particleDensityMultiplier,
        renderScale: Float = 1.0f,
        allowOutOfBounds: Boolean = false,
        viewportMatrix: android.graphics.Matrix? = null,
        viewportWidth: Int = 0,
        viewportHeight: Int = 0,
        alphaMultiplier: Float = 1.0f,
        applyFilterSmoothing: Boolean = true,
        rigSetups: List<RigSetup> = emptyList(),
        tickFloat: Float = 0f
    ) {
        val clampedAlpha = alphaMultiplier.coerceIn(0f, 1f)
        if (layers.isEmpty() || clampedAlpha <= 0.001f) return
        val useVpMat = viewportMatrix != null && viewportWidth > 0 && viewportHeight > 0
        val effScale = if (useVpMat) 1.0f else renderScale.coerceAtLeast(0.05f)
        val effOutOfBounds = allowOutOfBounds || useVpMat
        val needsAdvancedCompositing = layers.any {
            it.isClippingMask || it.blendEffect != LayerBlendEffect.NORMAL
        }
        if (!needsAdvancedCompositing) {
            if (useVpMat) {
                canvas.save()
                canvas.concat(viewportMatrix!!)
            } else if (effScale != 1.0f) {
                canvas.save()
                canvas.scale(effScale, effScale)
            }
            for (i in layers.indices) {
                val layer = layers[i]
                val extra = extraStrokesByLayerIndex?.get(i)
                if (!layer.isVisible || layer.opacity <= 0f) continue
                if (rigSetups.isNotEmpty() && tryDrawRiggedLayer(
                        layer = layer,
                        canvas = canvas,
                        targetWidth = targetWidth,
                        targetHeight = targetHeight,
                        alphaMultiplier = clampedAlpha,
                        colorFilterOverride = colorFilterOverride,
                        extraStrokes = extra,
                        densityMultiplier = densityMultiplier,
                        rigSetups = rigSetups,
                        tickFloat = tickFloat
                    )
                ) {
                    continue
                }
                drawLayerToCanvas(
                    layer = layer,
                    canvas = canvas,
                    targetWidth = targetWidth,
                    targetHeight = targetHeight,
                    alphaMultiplier = clampedAlpha,
                    colorFilterOverride = colorFilterOverride,
                    visibleBounds = visibleBounds,
                    extraStrokes = extra,
                    densityMultiplier = densityMultiplier,
                    allowOutOfBounds = effOutOfBounds
                )
            }
            if (useVpMat || effScale != 1.0f) {
                canvas.restore()
            }
            return
        }

        val w = if (useVpMat) viewportWidth else max(1, if (effScale == 1.0f) targetWidth else (targetWidth * effScale + 0.5f).toInt())
        val h = if (useVpMat) viewportHeight else max(1, if (effScale == 1.0f) targetHeight else (targetHeight * effScale + 0.5f).toInt())
        var baseMaskBitmap: Bitmap? = null
        var workBitmap: Bitmap? = null
        var baseLayerRef: Layer? = baseLayerForFirstClipped?.takeIf { it.isVisible && it.opacity > 0f }
        var baseExtraRef: List<DrawingStroke>? = if (baseLayerRef != null) baseExtraStrokes else null
        var sawNonClippedLayerBelow = baseLayerForFirstClipped != null
        var baseMaskReady = false

        val scratch = getScratch()
        val blendPaint = scratch.stackBlendPaint.apply {
            isFilterBitmap = applyFilterSmoothing
            isDither = applyFilterSmoothing
            alpha = 255
            colorFilter = null
            xfermode = null
        }
        val maskPaint = scratch.stackMaskPaint.apply {
            isFilterBitmap = applyFilterSmoothing
            xfermode = DST_IN_XFERMODE
        }

        try {
            for (i in layers.indices) {
                val layer = layers[i]
                val extra = extraStrokesByLayerIndex?.get(i)
                if (!layer.isClippingMask) {
                    sawNonClippedLayerBelow = true
                    if (!layer.isVisible || layer.opacity <= 0f) {
                        baseLayerRef = null
                        baseExtraRef = null
                        baseMaskReady = false
                        continue
                    }
                    baseLayerRef = layer
                    baseExtraRef = extra
                    baseMaskReady = false

                    if (layer.blendEffect == LayerBlendEffect.NORMAL) {
                        if (useVpMat) {
                            canvas.save()
                            canvas.concat(viewportMatrix!!)
                        } else if (effScale != 1.0f) {
                            canvas.save()
                            canvas.scale(effScale, effScale)
                        }
                        drawLayerToCanvas(
                            layer = layer,
                            canvas = canvas,
                            targetWidth = targetWidth,
                            targetHeight = targetHeight,
                            alphaMultiplier = clampedAlpha,
                            colorFilterOverride = colorFilterOverride,
                            visibleBounds = visibleBounds,
                            extraStrokes = extra,
                            densityMultiplier = densityMultiplier,
                            allowOutOfBounds = effOutOfBounds
                        )
                        if (useVpMat || effScale != 1.0f) {
                            canvas.restore()
                        }
                    } else {
                        val wb = workBitmap ?: KodanimaBitmapPool.acquire(
                            w, h, Bitmap.Config.ARGB_8888, android.graphics.Color.TRANSPARENT
                        ).also { workBitmap = it }
                        val wc = Canvas(wb)
                        wc.drawColor(android.graphics.Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                        if (useVpMat) {
                            wc.save()
                            wc.concat(viewportMatrix!!)
                        } else if (effScale != 1.0f) {
                            wc.save()
                            wc.scale(effScale, effScale)
                        }
                        drawLayerToCanvas(
                            layer = layer,
                            canvas = wc,
                            targetWidth = targetWidth,
                            targetHeight = targetHeight,
                            alphaMultiplier = 1.0f,
                            colorFilterOverride = colorFilterOverride,
                            visibleBounds = visibleBounds,
                            extraStrokes = extra,
                            densityMultiplier = densityMultiplier,
                            allowOutOfBounds = effOutOfBounds
                        )
                        if (useVpMat || effScale != 1.0f) {
                            wc.restore()
                        }
                        blendPaint.alpha = (255f * clampedAlpha).roundToInt().coerceIn(0, 255)
                        applyLayerBlendMode(blendPaint, layer.blendEffect)
                        canvas.drawBitmap(wb, 0f, 0f, blendPaint)
                    }
                } else {
                    if (!layer.isVisible || layer.opacity <= 0f) continue
                    val base = baseLayerRef
                    if (base == null) {
                        if (sawNonClippedLayerBelow) {
                            // Base layer exists below but is hidden/zero-opacity: clipped child stays hidden
                            continue
                        }
                        // Orphan clipping mask (e.g. bottom layer 0 flagged as clipping mask with no base below): render unclipped
                        baseLayerRef = layer
                        baseExtraRef = extra
                        baseMaskReady = false
                        if (layer.blendEffect == LayerBlendEffect.NORMAL) {
                            if (useVpMat) {
                                canvas.save()
                                canvas.concat(viewportMatrix!!)
                            } else if (effScale != 1.0f) {
                                canvas.save()
                                canvas.scale(effScale, effScale)
                            }
                            drawLayerToCanvas(
                                layer = layer,
                                canvas = canvas,
                                targetWidth = targetWidth,
                                targetHeight = targetHeight,
                                alphaMultiplier = clampedAlpha,
                                colorFilterOverride = colorFilterOverride,
                                visibleBounds = visibleBounds,
                                extraStrokes = extra,
                                densityMultiplier = densityMultiplier,
                                allowOutOfBounds = effOutOfBounds
                            )
                            if (useVpMat || effScale != 1.0f) {
                                canvas.restore()
                            }
                        } else {
                            val wb = workBitmap ?: KodanimaBitmapPool.acquire(
                                w, h, Bitmap.Config.ARGB_8888, android.graphics.Color.TRANSPARENT
                            ).also { workBitmap = it }
                            val wc = Canvas(wb)
                            wc.drawColor(android.graphics.Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                            if (useVpMat) {
                                wc.save()
                                wc.concat(viewportMatrix!!)
                            } else if (effScale != 1.0f) {
                                wc.save()
                                wc.scale(effScale, effScale)
                            }
                            drawLayerToCanvas(
                                layer = layer,
                                canvas = wc,
                                targetWidth = targetWidth,
                                targetHeight = targetHeight,
                                alphaMultiplier = 1.0f,
                                colorFilterOverride = colorFilterOverride,
                                visibleBounds = visibleBounds,
                                extraStrokes = extra,
                                densityMultiplier = densityMultiplier,
                                allowOutOfBounds = effOutOfBounds
                            )
                            if (useVpMat || effScale != 1.0f) {
                                wc.restore()
                            }
                            blendPaint.alpha = (255f * clampedAlpha).roundToInt().coerceIn(0, 255)
                            applyLayerBlendMode(blendPaint, layer.blendEffect)
                            canvas.drawBitmap(wb, 0f, 0f, blendPaint)
                        }
                        continue
                    }

                    // Lazy-populate alpha mask bitmap of the nearest visible non-clipped layer below
                    if (!baseMaskReady) {
                        val bmb = baseMaskBitmap ?: KodanimaBitmapPool.acquire(
                            w, h, Bitmap.Config.ARGB_8888, android.graphics.Color.TRANSPARENT
                        ).also { baseMaskBitmap = it }
                        val bc = Canvas(bmb)
                        bc.drawColor(android.graphics.Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                        if (useVpMat) {
                            bc.save()
                            bc.concat(viewportMatrix!!)
                        } else if (effScale != 1.0f) {
                            bc.save()
                            bc.scale(effScale, effScale)
                        }
                        drawLayerToCanvas(
                            layer = base,
                            canvas = bc,
                            targetWidth = targetWidth,
                            targetHeight = targetHeight,
                            alphaMultiplier = 1.0f,
                            colorFilterOverride = colorFilterOverride,
                            visibleBounds = visibleBounds,
                            extraStrokes = baseExtraRef,
                            densityMultiplier = densityMultiplier,
                            allowOutOfBounds = effOutOfBounds
                        )
                        if (useVpMat || effScale != 1.0f) {
                            bc.restore()
                        }
                        baseMaskReady = true
                    }

                    val wb = workBitmap ?: KodanimaBitmapPool.acquire(
                        w, h, Bitmap.Config.ARGB_8888, android.graphics.Color.TRANSPARENT
                    ).also { workBitmap = it }
                    val wc = Canvas(wb)
                    wc.drawColor(android.graphics.Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                    if (useVpMat) {
                        wc.save()
                        wc.concat(viewportMatrix!!)
                    } else if (effScale != 1.0f) {
                        wc.save()
                        wc.scale(effScale, effScale)
                    }
                    drawLayerToCanvas(
                        layer = layer,
                        canvas = wc,
                        targetWidth = targetWidth,
                        targetHeight = targetHeight,
                        alphaMultiplier = 1.0f,
                        colorFilterOverride = colorFilterOverride,
                        visibleBounds = visibleBounds,
                        extraStrokes = extra,
                        densityMultiplier = densityMultiplier,
                        allowOutOfBounds = effOutOfBounds
                    )
                    if (useVpMat || effScale != 1.0f) {
                        wc.restore()
                    }
                    // Clip strictly to the base layer's painted alpha pixels
                    wc.drawBitmap(baseMaskBitmap!!, 0f, 0f, maskPaint)

                    blendPaint.alpha = (255f * clampedAlpha).roundToInt().coerceIn(0, 255)
                    applyLayerBlendMode(blendPaint, layer.blendEffect)
                    canvas.drawBitmap(wb, 0f, 0f, blendPaint)
                }
            }
        } finally {
            workBitmap?.let { KodanimaBitmapPool.release(it) }
            baseMaskBitmap?.let { KodanimaBitmapPool.release(it) }
        }
    }

    /**
     * Draws a single layer onto a Canvas with viewport chunk culling and Mali-G57 TBDR optimization.
     * Avoids allocating an offscreen saveLayer() FBO unless the layer actually contains ERASER strokes;
     * when ERASER strokes are present, restricts saveLayer() to the tight bounding rect of the layer.
     */
    fun drawLayerToCanvas(
        layer: Layer,
        canvas: Canvas,
        targetWidth: Int,
        targetHeight: Int,
        alphaMultiplier: Float = 1.0f,
        colorFilterOverride: ColorFilter? = null,
        visibleBounds: RectF? = null,
        extraStrokes: List<DrawingStroke>? = null,
        densityMultiplier: Float = HardwareCapabilitiesEngine.currentProfile.particleDensityMultiplier,
        allowOutOfBounds: Boolean = false
    ) {
        val layerAlpha = (layer.opacity * alphaMultiplier).coerceIn(0f, 1f)
        if (layerAlpha <= 0f) return

        val baseStrokes = layer.strokes
        val extraCount = extraStrokes?.size ?: 0
        val attachment = layer.imageAttachment
        val hasAttachment = attachment != null && attachment.uriString.isNotBlank()
        if (baseStrokes.isEmpty() && extraCount == 0 && !hasAttachment) return

        // Scan once to check for eraser strokes and compute tight layer bounds (for TBDR saveLayer)
        var hasEraser = false
        var minX = if (hasAttachment) 0f else Float.MAX_VALUE
        var minY = if (hasAttachment) 0f else Float.MAX_VALUE
        var maxX = if (hasAttachment) targetWidth.toFloat() else -Float.MAX_VALUE
        var maxY = if (hasAttachment) targetHeight.toFloat() else -Float.MAX_VALUE

        for (i in baseStrokes.indices) {
            val s = baseStrokes[i]
            if (s.tool == ToolType.ERASER) hasEraser = true
            if (s.points.isNotEmpty()) {
                val pad = s.brushSize * 2.4f + 36f
                if (s.minX != Float.MAX_VALUE && s.maxX != -Float.MAX_VALUE) {
                    if (s.minX - pad < minX) minX = s.minX - pad
                    if (s.minY - pad < minY) minY = s.minY - pad
                    if (s.maxX + pad > maxX) maxX = s.maxX + pad
                    if (s.maxY + pad > maxY) maxY = s.maxY + pad
                } else {
                    for (pt in s.points) {
                        if (pt.x - pad < minX) minX = pt.x - pad
                        if (pt.y - pad < minY) minY = pt.y - pad
                        if (pt.x + pad > maxX) maxX = pt.x + pad
                        if (pt.y + pad > maxY) maxY = pt.y + pad
                    }
                }
            }
        }
        if (extraStrokes != null) {
            for (i in extraStrokes.indices) {
                val s = extraStrokes[i]
                if (s.tool == ToolType.ERASER) hasEraser = true
                if (s.points.isNotEmpty()) {
                    val pad = s.brushSize * 2.4f + 36f
                    if (s.minX != Float.MAX_VALUE && s.maxX != -Float.MAX_VALUE) {
                        if (s.minX - pad < minX) minX = s.minX - pad
                        if (s.minY - pad < minY) minY = s.minY - pad
                        if (s.maxX + pad > maxX) maxX = s.maxX + pad
                        if (s.maxY + pad > maxY) maxY = s.maxY + pad
                    } else {
                        for (pt in s.points) {
                            if (pt.x - pad < minX) minX = pt.x - pad
                            if (pt.y - pad < minY) minY = pt.y - pad
                            if (pt.x + pad > maxX) maxX = pt.x + pad
                            if (pt.y + pad > maxY) maxY = pt.y + pad
                        }
                    }
                }
            }
        }

        // Isolate via bounded saveLayer when ERASER is present OR semi-transparent multi-stroke layer needs flat alpha;
        // single non-eraser strokes without attachments can draw directly with strokeAlphaMult to avoid tile edge seams.
        val scratch = getScratch()
        val totalItemCount = baseStrokes.size + extraCount
        val needsLayerIsolation = hasEraser || (layerAlpha < 0.999f && (totalItemCount > 1 || hasAttachment))
        val layerCount = if (needsLayerIsolation) {
            val savePad = if (allowOutOfBounds) 12f else 0f
            val lLeft: Float
            val lTop: Float
            val lRight: Float
            val lBottom: Float
            if (allowOutOfBounds) {
                lLeft = (if (visibleBounds != null) max(minX, visibleBounds.left) else minX) - savePad
                lTop = (if (visibleBounds != null) max(minY, visibleBounds.top) else minY) - savePad
                lRight = (if (visibleBounds != null) min(maxX, visibleBounds.right) else maxX) + savePad
                lBottom = (if (visibleBounds != null) min(maxY, visibleBounds.bottom) else maxY) + savePad
            } else {
                lLeft = max(0f, if (visibleBounds != null) max(minX, visibleBounds.left) else minX)
                lTop = max(0f, if (visibleBounds != null) max(minY, visibleBounds.top) else minY)
                lRight = min(targetWidth.toFloat(), if (visibleBounds != null) min(maxX, visibleBounds.right) else maxX)
                lBottom = min(targetHeight.toFloat(), if (visibleBounds != null) min(maxY, visibleBounds.bottom) else maxY)
            }
            if (lRight <= lLeft || lBottom <= lTop) return

            val layerPaint = if (layerAlpha < 0.999f) {
                scratch.layerAlphaPaint.apply {
                    alpha = (layerAlpha * 255f).toInt().coerceIn(0, 255)
                    colorFilter = null
                }
            } else null
            canvas.saveLayer(lLeft, lTop, lRight, lBottom, layerPaint)
        } else {
            -1
        }

        val strokeAlphaMult = if (layerCount != -1) 1.0f else layerAlpha

        if (attachment != null) {
            val bmp = resolveLayerImageBitmap(attachment.uriString)
            if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                val baseFit = min(
                    targetWidth.toFloat() / bmp.width.toFloat(),
                    targetHeight.toFloat() / bmp.height.toFloat()
                )
                val totalScale = baseFit * attachment.normalizedScaleFactor()
                val cx = targetWidth * 0.5f + attachment.offsetX * targetWidth
                val cy = targetHeight * 0.5f + attachment.offsetY * targetHeight
                val imgPaint = scratch.layerAlphaPaint
                imgPaint.alpha = (attachment.opacity.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
                imgPaint.colorFilter = colorFilterOverride
                canvas.save()
                canvas.translate(cx, cy)
                if (abs(attachment.rotationDegrees) > 0.01f) {
                    canvas.rotate(attachment.rotationDegrees)
                }
                canvas.scale(totalScale, totalScale)
                canvas.drawBitmap(bmp, -bmp.width * 0.5f, -bmp.height * 0.5f, imgPaint)
                imgPaint.colorFilter = null
                canvas.restore()
            }
        }

        for (i in baseStrokes.indices) {
            val stroke = baseStrokes[i]
            if (visibleBounds != null && !stroke.intersects(visibleBounds.left, visibleBounds.top, visibleBounds.right, visibleBounds.bottom)) {
                continue
            }
            drawStrokeToCanvas(stroke, canvas, strokeAlphaMult, colorFilterOverride, densityMultiplier)
        }

        if (extraStrokes != null) {
            for (i in extraStrokes.indices) {
                val stroke = extraStrokes[i]
                if (visibleBounds != null && !stroke.intersects(visibleBounds.left, visibleBounds.top, visibleBounds.right, visibleBounds.bottom)) {
                    continue
                }
                drawStrokeToCanvas(stroke, canvas, strokeAlphaMult, colorFilterOverride, densityMultiplier)
            }
        }

        if (layerCount != -1) {
            canvas.restoreToCount(layerCount)
        }
    }

    /**
     * Incrementally draws only a slice of stroke points [startPointIdx..endPointIdx] for O(1) active stroke/eraser updates.
     */
    fun drawStrokeSegmentRange(
        stroke: DrawingStroke,
        canvas: Canvas,
        startPointIdx: Int,
        endPointIdx: Int,
        alphaMultiplier: Float = 1.0f,
        colorFilterOverride: ColorFilter? = null,
        densityMultiplier: Float = HardwareCapabilitiesEngine.currentProfile.particleDensityMultiplier
    ) {
        val pts = stroke.points
        if (pts.isEmpty()) return
        val from = startPointIdx.coerceIn(0, pts.lastIndex)
        val to = endPointIdx.coerceIn(from, pts.lastIndex)
        if (from == to && pts.size > 1) return
        val subPoints = if (from == 0 && to == pts.lastIndex) pts else pts.subList(from, to + 1)
        val slice = stroke.copy(points = subPoints)
        drawStrokeToCanvas(slice, canvas, alphaMultiplier, colorFilterOverride, densityMultiplier)
    }

    /**
     * Draws a single stroke onto a Canvas with zero-allocation Paint reuse and Skia NEON batching.
     */
    fun drawStrokeToCanvas(
        stroke: DrawingStroke,
        canvas: Canvas,
        alphaMultiplier: Float = 1.0f,
        colorFilterOverride: ColorFilter? = null,
        densityMultiplier: Float = HardwareCapabilitiesEngine.currentProfile.particleDensityMultiplier
    ) {
        val rawPoints = stroke.points
        if (rawPoints.isEmpty()) return
        val points = if (rawPoints.any { !it.x.isFinite() || !it.y.isFinite() || !it.pressure.isFinite() }) {
            rawPoints.mapNotNull { pt ->
                if (!pt.x.isFinite() || !pt.y.isFinite()) null
                else if (!pt.pressure.isFinite()) pt.copy(pressure = 0.65f)
                else pt.copy(pressure = pt.pressure.coerceIn(0.05f, 1.5f))
            }.ifEmpty { return }
        } else rawPoints
        val safeBrushSize = if (stroke.brushSize.isFinite()) stroke.brushSize.coerceIn(0.5f, 240f) else 8f
        val safeStroke = if (points !== rawPoints || safeBrushSize != stroke.brushSize) {
            stroke.copy(points = points, brushSize = safeBrushSize)
        } else stroke

        val scratch = getScratch()
        val params = resolveDynamicParams(safeStroke)
        val baseColor = safeStroke.color.toInt()
        val originalAlpha = (baseColor ushr 24) and 0xFF
        val safeOpacity = safeStroke.opacity.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f
        val safeAlphaMult = alphaMultiplier.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f
        val effStrokeOpacity = ((originalAlpha / 255f) * safeOpacity * safeAlphaMult).coerceIn(0f, 1f)
        val isBrushOpacityTool = safeStroke.tool == ToolType.PEN ||
            safeStroke.tool == ToolType.PENCIL ||
            safeStroke.tool == ToolType.BRUSH ||
            safeStroke.tool == ToolType.BEZIER_PEN ||
            safeStroke.tool == ToolType.EYEDROPPER ||
            safeStroke.tool == ToolType.MAGIC_WAND
        val totalStrokeCeiling = if (isBrushOpacityTool) {
            (effStrokeOpacity * params.opacityScale.takeIf { it.isFinite() }.let { it ?: 1f }).coerceIn(0f, 1f)
        } else if (safeStroke.tool == ToolType.BUCKET) {
            (effStrokeOpacity * safeStroke.bucketOpacity.coerceIn(0f, 1f)).coerceIn(0f, 1f)
        } else {
            effStrokeOpacity
        }
        val isolateSemiTransparentStroke = points.size > 1 &&
            totalStrokeCeiling < 0.999f &&
            isBrushOpacityTool

        val finalAlpha = if (isolateSemiTransparentStroke) {
            255
        } else {
            (totalStrokeCeiling * 255f).roundToInt().coerceIn(0, 255)
        }
        val strokeColor = (finalAlpha shl 24) or (baseColor and 0x00FFFFFF)

        // Always compute reliable finite point bounds when raw bounds are missing, inverted, or sanitized
        val needsPointBounds = (safeStroke.tool != ToolType.ERASER && isolateSemiTransparentStroke) ||
            (safeStroke.clipPolygon != null && safeStroke.clipPolygon.size >= 3 && safeStroke.clipInverted)
        var ptMinX = safeStroke.minX
        var ptMinY = safeStroke.minY
        var ptMaxX = safeStroke.maxX
        var ptMaxY = safeStroke.maxY
        if (needsPointBounds && (
                points !== rawPoints ||
                    !ptMinX.isFinite() || !ptMinY.isFinite() || !ptMaxX.isFinite() || !ptMaxY.isFinite() ||
                    ptMinX == Float.MAX_VALUE || ptMaxX == -Float.MAX_VALUE || ptMaxX < ptMinX || ptMaxY < ptMinY
                )
        ) {
            ptMinX = Float.MAX_VALUE; ptMinY = Float.MAX_VALUE
            ptMaxX = -Float.MAX_VALUE; ptMaxY = -Float.MAX_VALUE
            for (pt in points) {
                if (pt.x < ptMinX) ptMinX = pt.x
                if (pt.y < ptMinY) ptMinY = pt.y
                if (pt.x > ptMaxX) ptMaxX = pt.x
                if (pt.y > ptMaxY) ptMaxY = pt.y
            }
        }

        val clipPoly = safeStroke.clipPolygon
        val hasClip = clipPoly != null && clipPoly.size >= 3
        if (hasClip) {
            val cp = scratch.clipPath
            cp.reset()
            if (safeStroke.clipInverted) {
                cp.fillType = android.graphics.Path.FillType.EVEN_ODD
                val safeClipW = if (safeStroke.clipBoundsWidth.isFinite() && safeStroke.clipBoundsWidth > 0f) safeStroke.clipBoundsWidth else 4096f
                val safeClipH = if (safeStroke.clipBoundsHeight.isFinite() && safeStroke.clipBoundsHeight > 0f) safeStroke.clipBoundsHeight else 4096f
                val fMinX = if (ptMinX.isFinite() && ptMinX != Float.MAX_VALUE) ptMinX else 0f
                val fMinY = if (ptMinY.isFinite() && ptMinY != Float.MAX_VALUE) ptMinY else 0f
                val fMaxX = if (ptMaxX.isFinite() && ptMaxX != -Float.MAX_VALUE) ptMaxX else safeClipW
                val fMaxY = if (ptMaxY.isFinite() && ptMaxY != -Float.MAX_VALUE) ptMaxY else safeClipH
                val boundMinX = min(-8192f, fMinX - safeBrushSize - 256f)
                val boundMinY = min(-8192f, fMinY - safeBrushSize - 256f)
                val boundW = max(8192f, max(safeClipW, fMaxX) + safeBrushSize + 2048f)
                val boundH = max(8192f, max(safeClipH, fMaxY) + safeBrushSize + 2048f)
                cp.addRect(boundMinX, boundMinY, boundW, boundH, android.graphics.Path.Direction.CW)
            } else {
                cp.fillType = android.graphics.Path.FillType.WINDING
            }
            val validFirst = clipPoly!!.firstOrNull { it.x.isFinite() && it.y.isFinite() }
            if (validFirst != null) {
                cp.moveTo(validFirst.x, validFirst.y)
                for (i in 1 until clipPoly.size) {
                    val v = clipPoly[i]
                    if (v.x.isFinite() && v.y.isFinite()) {
                        cp.lineTo(v.x, v.y)
                    }
                }
                cp.close()
            }
            canvas.save()
            canvas.clipPath(cp)
        }
        var strokeSaveLayerCount = -1
        if (isolateSemiTransparentStroke) {
            val pad = safeBrushSize * 2.25f + 24f
            val isoPaint = scratch.strokeIsolationPaint.apply {
                alpha = (totalStrokeCeiling * 255f).roundToInt().coerceIn(0, 255)
                colorFilter = null
                xfermode = null
            }
            val lL = ptMinX - pad
            val lT = ptMinY - pad
            val lR = ptMaxX + pad
            val lB = ptMaxY + pad
            if (lL.isFinite() && lT.isFinite() && lR.isFinite() && lB.isFinite() && lR > lL && lB > lT) {
                strokeSaveLayerCount = canvas.saveLayer(lL, lT, lR, lB, isoPaint)
            }
        }
        try {
            when (safeStroke.tool) {
                ToolType.ERASER -> {
                    val eraserSizeScale = params.sizeScale.takeIf { it.isFinite() }?.coerceIn(0.6f, 1.5f) ?: 1f
                    // Clean, full-strength erasing at stroke opacity (never degraded by unrelated brush preset opacityScale)
                    val eraserAlpha = (safeOpacity * safeAlphaMult * 255f).roundToInt().coerceIn(0, 255)
                    if (eraserAlpha > 0) {
                        if (points.size == 1) {
                            val p = points[0]
                            val rad = max(1.5f, (safeBrushSize * eraserSizeScale * p.pressure.coerceIn(0.15f, 1.25f)) * 0.5f)
                            scratch.eraserFillPaint.alpha = eraserAlpha
                            scratch.eraserFillPaint.xfermode = CLEAR_XFERMODE
                            canvas.drawCircle(p.x, p.y, rad, scratch.eraserFillPaint)
                        } else {
                            val ep = scratch.eraserPaint
                            ep.alpha = eraserAlpha
                            ep.xfermode = CLEAR_XFERMODE
                            val smCount = smoothPointsQuadratic(points, scratch)
                            val sm = scratch.smoothXYZ
                            for (i in 1 until smCount) {
                                val b0 = (i - 1) * 3
                                val b1 = i * 3
                                val avgPress = ((sm[b0 + 2] + sm[b1 + 2]) * 0.5f).coerceIn(0.15f, 1.15f)
                                ep.strokeWidth = max(1.5f, safeBrushSize * eraserSizeScale * avgPress)
                                canvas.drawLine(sm[b0], sm[b0 + 1], sm[b1], sm[b1 + 1], ep)
                            }
                        }
                    }
                }
                ToolType.LINE -> {
                    val p = scratch.strokePaint.apply {
                        color = strokeColor
                        strokeWidth = stroke.brushSize
                        colorFilter = colorFilterOverride
                    }
                    val first = points[0]
                    val last = points[points.lastIndex]
                    canvas.drawLine(first.x, first.y, last.x, last.y, p)
                }
                ToolType.RECTANGLE -> {
                    val p = if (stroke.isFilled) scratch.fillPaint else scratch.strokePaint
                    p.color = strokeColor
                    p.strokeWidth = stroke.brushSize
                    p.colorFilter = colorFilterOverride
                    val first = points[0]
                    val last = points[points.lastIndex]
                    canvas.drawRect(
                        min(first.x, last.x),
                        min(first.y, last.y),
                        max(first.x, last.x),
                        max(first.y, last.y),
                        p
                    )
                }
                ToolType.CIRCLE -> {
                    val p = if (stroke.isFilled) scratch.fillPaint else scratch.strokePaint
                    p.color = strokeColor
                    p.strokeWidth = stroke.brushSize
                    p.colorFilter = colorFilterOverride
                    val first = points[0]
                    val last = points[points.lastIndex]
                    scratch.rectF.set(
                        min(first.x, last.x),
                        min(first.y, last.y),
                        max(first.x, last.x),
                        max(first.y, last.y)
                    )
                    canvas.drawOval(scratch.rectF, p)
                }
                ToolType.BUCKET -> {
                    val p = scratch.bucketFillPaint.apply {
                        color = strokeColor
                        colorFilter = colorFilterOverride
                        shader = null
                        isAntiAlias = true
                    }
                    val step = stroke.brushSize.coerceAtLeast(1f)
                    val seamPad = 0.06f
                    val pairCount = (points.size / 2) * 2
                    if (pairCount >= 2) {
                        val path = scratch.path
                        path.reset()
                        path.fillType = Path.FillType.WINDING
                        var minBx = Float.MAX_VALUE
                        var minBy = Float.MAX_VALUE
                        var maxBx = -Float.MAX_VALUE
                        var maxBy = -Float.MAX_VALUE

                        // Group spans by scanline row so diagonal borders form smooth anti-aliased trapezoids
                        // instead of pixelated stair-step squares.
                        data class BucketSpan(val x0: Float, val x1: Float, val y: Float)
                        val rows = ArrayList<MutableList<BucketSpan>>(64)
                        var currentRowY = Float.NaN
                        var currentRowList: MutableList<BucketSpan>? = null
                        var i = 0
                        while (i < pairCount) {
                            val pt0 = points[i]
                            val pt1 = points[i + 1]
                            val sx0 = min(pt0.x, pt1.x)
                            val sx1 = max(pt0.x, pt1.x) + step
                            val sy = pt0.y
                            if (sx0 < minBx) minBx = sx0
                            if (sx1 + seamPad > maxBx) maxBx = sx1 + seamPad
                            if (sy < minBy) minBy = sy
                            if (sy + step + seamPad > maxBy) maxBy = sy + step + seamPad
                            if (currentRowList == null || abs(sy - currentRowY) > step * 0.35f) {
                                currentRowList = ArrayList(2)
                                rows.add(currentRowList)
                                currentRowY = sy
                            }
                            currentRowList.add(BucketSpan(sx0, sx1, sy))
                            i += 2
                        }

                        var rIdx = 0
                        while (rIdx < rows.size) {
                            val rowSpans = rows[rIdx]
                            if (rowSpans.size == 1) {
                                // Try to chain consecutive single-span rows with gentle slopes into smooth trapezoids
                                var endIdx = rIdx
                                while (endIdx + 1 < rows.size) {
                                    val cur = rows[endIdx][0]
                                    val nextRow = rows[endIdx + 1]
                                    if (nextRow.size != 1) break
                                    val nxt = nextRow[0]
                                    val dy = nxt.y - cur.y
                                    if (dy <= 0f || dy > step * 1.45f) break
                                    val dx0 = abs(nxt.x0 - cur.x0)
                                    val dx1 = abs(nxt.x1 - cur.x1)
                                    val overlaps = nxt.x1 >= cur.x0 - step && nxt.x0 <= cur.x1 + step
                                    if (!overlaps || dx0 > step * 4.5f || dx1 > step * 4.5f) break
                                    endIdx++
                                }
                                if (endIdx > rIdx) {
                                    val first = rows[rIdx][0]
                                    val last = rows[endIdx][0]
                                    path.moveTo(first.x0, first.y)
                                    path.lineTo(first.x1 + seamPad, first.y)
                                    for (k in rIdx + 1..endIdx) {
                                        val sp = rows[k][0]
                                        path.lineTo(sp.x1 + seamPad, sp.y + step * 0.5f)
                                    }
                                    path.lineTo(last.x1 + seamPad, last.y + step + seamPad)
                                    path.lineTo(last.x0, last.y + step + seamPad)
                                    for (k in endIdx downTo rIdx + 1) {
                                        val sp = rows[k][0]
                                        path.lineTo(sp.x0, sp.y + step * 0.5f)
                                    }
                                    path.close()
                                    rIdx = endIdx + 1
                                    continue
                                }
                            }
                            for (sp in rowSpans) {
                                path.addRect(sp.x0, sp.y, sp.x1 + seamPad, sp.y + step + seamPad, Path.Direction.CW)
                            }
                            rIdx++
                        }

                        val fillMode = stroke.bucketFillModeName
                        if (fillMode == "GRADIENT" && !stroke.bucketGradientStopsJson.isNullOrBlank() && maxBx > minBx && maxBy > minBy) {
                            p.shader = buildBucketGradientShader(
                                stopsJson = stroke.bucketGradientStopsJson!!,
                                gradType = stroke.bucketGradientTypeName,
                                angleDeg = stroke.bucketGradientAngleDeg,
                                minX = minBx,
                                minY = minBy,
                                maxX = maxBx,
                                maxY = maxBy,
                                alphaMul = totalStrokeCeiling,
                                offsetX = stroke.bucketGradientOffsetX,
                                offsetY = stroke.bucketGradientOffsetY,
                                scale = stroke.bucketGradientScale
                            )
                        } else if (fillMode == "TEXTURE" && !stroke.bucketTextureUri.isNullOrBlank() && maxBx > minBx && maxBy > minBy) {
                            p.shader = buildBucketTextureShader(
                                uriString = stroke.bucketTextureUri!!,
                                scale = stroke.bucketTextureScale,
                                rotationDeg = stroke.bucketTextureRotationDeg,
                                meshGridDensity = stroke.bucketMeshGridDensity,
                                meshControlPoints = stroke.bucketMeshControlPoints,
                                minX = minBx,
                                minY = minBy,
                                maxX = maxBx,
                                maxY = maxBy
                            )
                            if (p.shader != null) {
                                p.alpha = (totalStrokeCeiling * 255f).roundToInt().coerceIn(0, 255)
                            }
                        }
                        canvas.drawPath(path, p)
                        p.shader = null
                    }
                }
                ToolType.BEZIER_PEN -> {
                    val bezRawAlpha = (strokeColor ushr 24) and 0xFF
                    val bezAlpha = if (bezRawAlpha <= 0 || params.flow <= 0.002f) 0 else (bezRawAlpha * params.flow).roundToInt().coerceIn(1, 255)
                    val bezColor = (bezAlpha shl 24) or (baseColor and 0x00FFFFFF)
                    val p = scratch.strokePaint.apply {
                        color = bezColor
                        strokeWidth = max(0.8f, stroke.brushSize * params.sizeScale)
                        colorFilter = colorFilterOverride
                    }
                    if (points.size == 1) {
                        canvas.drawCircle(points[0].x, points[0].y, p.strokeWidth * 0.5f, scratch.fillPaint.apply {
                            color = bezColor
                            colorFilter = colorFilterOverride
                        })
                    } else {
                        val path = scratch.path
                        path.reset()
                        path.moveTo(points[0].x, points[0].y)
                        for (i in 1 until points.size - 1) {
                            val curr = points[i]
                            val next = points[i + 1]
                            path.quadTo(curr.x, curr.y, (curr.x + next.x) * 0.5f, (curr.y + next.y) * 0.5f)
                        }
                        val last = points[points.lastIndex]
                        path.lineTo(last.x, last.y)
                        canvas.drawPath(path, p)
                    }
                }
                ToolType.LASSO -> {
                    if (stroke.isFilled && points.size >= 3) {
                        val path = scratch.path
                        path.reset()
                        path.moveTo(points[0].x, points[0].y)
                        for (i in 1 until points.size) {
                            path.lineTo(points[i].x, points[i].y)
                        }
                        path.close()
                        val fp = scratch.fillPaint.apply {
                            color = strokeColor
                            colorFilter = colorFilterOverride
                        }
                        canvas.drawPath(path, fp)
                    } else {
                        // Live Lasso selection outlines are rendered exclusively as dashed marching-ants
                    }
                }
                ToolType.TEXT, ToolType.RIG_BONES, ToolType.SELECTION_ARROW -> Unit
                ToolType.PEN, ToolType.PENCIL, ToolType.BRUSH, ToolType.EYEDROPPER, ToolType.MAGIC_WAND -> {
                    drawCustomTexturedBrushStroke(
                        canvas = canvas,
                        stroke = safeStroke,
                        strokeColor = strokeColor,
                        colorFilterOverride = colorFilterOverride,
                        scratch = scratch,
                        densityMultiplier = densityMultiplier,
                        alreadyIsolated = strokeSaveLayerCount != -1
                    )
                }
            }
        } finally {
            if (strokeSaveLayerCount != -1) {
                canvas.restoreToCount(strokeSaveLayerCount)
            }
            if (hasClip) {
                canvas.restore()
            }
        }
    }

    private fun resolveDynamicParams(stroke: DrawingStroke): BrushDynamicParams {
        val raw = stroke.customBrushParams
        if (!raw.isNullOrEmpty()) {
            dynamicParamsCache.get(raw)?.let { return it }
            BrushDynamicParams.fromJsonOrNull(raw)?.let { parsed ->
                dynamicParamsCache.put(raw, parsed)
                return parsed
            }
        }
        val preset = BrushPreset.findById(stroke.brushPresetId)
        return preset.dynamicParams
    }

    private fun buildBucketGradientShader(
        stopsJson: String,
        gradType: String,
        angleDeg: Float,
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
        alphaMul: Float,
        offsetX: Float = 0f,
        offsetY: Float = 0f,
        scale: Float = 1.0f
    ): Shader? {
        return try {
            val arr = JSONArray(stopsJson)
            if (arr.length() < 2) return null
            val list = ArrayList<Pair<Float, Int>>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val pos = obj.optDouble("pos", i.toDouble() / max(1, arr.length() - 1)).toFloat().coerceIn(0f, 1f)
                val rawArgb = obj.optLong("argb", 0xFFFFFFFFL).toInt()
                val a = (((rawArgb ushr 24) and 0xFF) * alphaMul).roundToInt().coerceIn(0, 255)
                val finalColor = (a shl 24) or (rawArgb and 0x00FFFFFF)
                list.add(pos to finalColor)
            }
            list.sortBy { it.first }
            val colors = IntArray(list.size) { list[it].second }
            val positions = FloatArray(list.size)
            for (i in list.indices) {
                val rawP = list[i].first.coerceIn(0f, 1f)
                positions[i] = if (i == 0) rawP else max(rawP, (positions[i - 1] + 0.0005f)).coerceAtMost(1f)
            }
            val cx = (minX + maxX) * 0.5f + offsetX
            val cy = (minY + maxY) * 0.5f + offsetY
            val gScale = scale.coerceIn(0.15f, 5.0f)
            val w = (maxX - minX).coerceAtLeast(2f) * gScale
            val h = (maxY - minY).coerceAtLeast(2f) * gScale
            when (gradType.trim().uppercase()) {
                "RADIAL" -> {
                    val rad = max(w, h) * 0.55f
                    RadialGradient(cx, cy, rad.coerceAtLeast(1f), colors, positions, Shader.TileMode.CLAMP)
                }
                "SWEEP" -> {
                    android.graphics.SweepGradient(cx, cy, colors, positions).apply {
                        if (abs(angleDeg) > 0.01f) {
                            setLocalMatrix(android.graphics.Matrix().apply { setRotate(angleDeg, cx, cy) })
                        }
                    }
                }
                else -> {
                    val rad = Math.toRadians(angleDeg.toDouble())
                    val dx = cos(rad).toFloat() * (w * 0.5f)
                    val dy = sin(rad).toFloat() * (h * 0.5f)
                    LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy, colors, positions, Shader.TileMode.CLAMP)
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun buildBucketTextureShader(
        uriString: String,
        scale: Float,
        rotationDeg: Float,
        meshGridDensity: Int,
        meshControlPoints: List<StrokePoint>?,
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float
    ): Shader? {
        val baseBmp = resolveBucketTextureBitmap(uriString) ?: return null
        if (baseBmp.isRecycled || baseBmp.width <= 0 || baseBmp.height <= 0) return null
        val useMesh = meshGridDensity >= 2 && !meshControlPoints.isNullOrEmpty() &&
            meshControlPoints.size == meshGridDensity * meshGridDensity
        val finalBmp = if (useMesh) {
            val ctrlKey = meshControlPoints!!.joinToString(",") { "${(it.x * 100).toInt()}_${(it.y * 100).toInt()}" }
            val key = "$uriString|$meshGridDensity|$ctrlKey"
            meshWarpedTextureCache.get(key)?.takeIf { !it.isRecycled } ?: run {
                val w = baseBmp.width.coerceAtMost(512)
                val h = baseBmp.height.coerceAtMost(512)
                val scaledSrc = if (baseBmp.width != w || baseBmp.height != h) {
                    Bitmap.createScaledBitmap(baseBmp, w, h, true)
                } else baseBmp
                val argb = IntArray(w * h)
                scaledSrc.getPixels(argb, 0, w, 0, 0, w, h)
                if (scaledSrc !== baseBmp) scaledSrc.recycle()
                val flatCtrl = FloatArray(meshControlPoints.size * 2)
                meshControlPoints.forEachIndexed { idx, pt ->
                    flatCtrl[idx * 2] = pt.x * w.toFloat()
                    flatCtrl[idx * 2 + 1] = pt.y * h.toFloat()
                }
                val warpedPixels = NativeRustBridge.meshWarpArgb(argb, w, h, w, h, meshGridDensity, flatCtrl) ?: argb
                val outBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                outBmp.setPixels(warpedPixels, 0, w, 0, 0, w, h)
                meshWarpedTextureCache.put(key, outBmp)
                outBmp
            }
        } else baseBmp

        val shader = BitmapShader(
            finalBmp,
            if (useMesh) Shader.TileMode.CLAMP else Shader.TileMode.REPEAT,
            if (useMesh) Shader.TileMode.CLAMP else Shader.TileMode.REPEAT
        )
        val m = android.graphics.Matrix()
        if (useMesh) {
            val sx = ((maxX - minX) / finalBmp.width.toFloat()).coerceAtLeast(0.05f)
            val sy = ((maxY - minY) / finalBmp.height.toFloat()).coerceAtLeast(0.05f)
            m.postScale(sx, sy)
            m.postTranslate(minX, minY)
        } else {
            val s = scale.coerceIn(0.15f, 4f)
            m.postRotate(rotationDeg)
            m.postScale(s, s)
            m.postTranslate(minX, minY)
        }
        shader.setLocalMatrix(m)
        return shader
    }

    private fun lerpRgb(primaryRgb: Int, secondaryRgb: Int, mix: Float): Int {
        val t = mix.coerceIn(0f, 1f)
        if (t <= 0.001f) return primaryRgb and 0x00FFFFFF
        if (t >= 0.999f) return secondaryRgb and 0x00FFFFFF
        val r1 = (primaryRgb ushr 16) and 0xFF
        val g1 = (primaryRgb ushr 8) and 0xFF
        val b1 = primaryRgb and 0xFF
        val r2 = (secondaryRgb ushr 16) and 0xFF
        val g2 = (secondaryRgb ushr 8) and 0xFF
        val b2 = secondaryRgb and 0xFF
        val r = (r1 + (r2 - r1) * t + 0.5f).toInt().coerceIn(0, 255)
        val g = (g1 + (g2 - g1) * t + 0.5f).toInt().coerceIn(0, 255)
        val b = (b1 + (b2 - b1) * t + 0.5f).toInt().coerceIn(0, 255)
        return (r shl 16) or (g shl 8) or b
    }

    private fun computeContrastDotRgb(baseRgb: Int): Int {
        val r = (baseRgb ushr 16) and 0xFF
        val g = (baseRgb ushr 8) and 0xFF
        val b = baseRgb and 0xFF
        val luma = r * 0.299f + g * 0.587f + b * 0.114f
        val shift = if (luma > 135f) -68 else 68
        val nr = (r + shift).coerceIn(0, 255)
        val ng = (g + shift).coerceIn(0, 255)
        val nb = (b + shift).coerceIn(0, 255)
        return (nr shl 16) or (ng shl 8) or nb
    }

    private fun computeShiftedWatercolorRgb(baseRgb: Int, progress: Float, shiftStrength: Float, dabIdx: Int): Int {
        if (shiftStrength <= 0.005f) return baseRgb
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(0xFF000000.toInt() or baseRgb, hsv)
        val wave = sin(progress * Math.PI * 2.0 + dabIdx * 0.35).toFloat()
        hsv[0] = (hsv[0] + shiftStrength * 44f * (0.5f + 0.5f * wave) + 360f) % 360f
        hsv[1] = (hsv[1] + shiftStrength * 0.14f * wave).coerceIn(0.08f, 1.0f)
        hsv[2] = (hsv[2] - shiftStrength * 0.08f * (1f - wave) * 0.5f).coerceIn(0.12f, 1.0f)
        return android.graphics.Color.HSVToColor(hsv) and 0x00FFFFFF
    }

    private fun interpolateMultiColorRgb(colors: List<Long>, primaryRgb: Int, t: Float, mixStrength: Float): Int {
        if (colors.isEmpty()) return primaryRgb
        if (colors.size == 1) return lerpRgb(primaryRgb, colors[0].toInt() and 0x00FFFFFF, mixStrength)
        val clampedT = t.coerceIn(0f, 0.9999f)
        val scaled = clampedT * (colors.size - 1)
        val idx0 = scaled.toInt().coerceIn(0, colors.lastIndex)
        val idx1 = (idx0 + 1).coerceIn(0, colors.lastIndex)
        val frac = (scaled - idx0).coerceIn(0f, 1f)
        val blended = lerpRgb(colors[idx0].toInt() and 0x00FFFFFF, colors[idx1].toInt() and 0x00FFFFFF, frac)
        return lerpRgb(primaryRgb, blended, mixStrength.coerceIn(0.15f, 1.0f))
    }

    private fun drawCustomStudioBrushStroke(
        canvas: Canvas,
        points: List<StrokePoint>,
        baseWidth: Float,
        strokeColor: Int,
        params: BrushDynamicParams,
        colorFilterOverride: ColorFilter?,
        scratch: StrokeScratch,
        densityMultiplier: Float
    ) {
        val rawStrokeAlpha = (strokeColor ushr 24) and 0xFF
        if (rawStrokeAlpha <= 0 || params.flow <= 0.002f) return
        val effectiveOrigAlpha = (rawStrokeAlpha * params.flow).roundToInt().coerceIn(1, 255)
        val primaryRgb = strokeColor and 0x00FFFFFF
        val secRgb = params.secondaryColor.toInt() and 0x00FFFFFF
        val style = params.customBrushStyle.lowercase(java.util.Locale.ROOT)
        val spacingRatio = params.spacing.coerceIn(0.04f, 0.85f)
        val minStep = max(1.1f, baseWidth * spacingRatio * 0.45f)

        fun emitDab(
            cx: Float,
            cy: Float,
            pressure: Float,
            tiltX: Float,
            orientRad: Float,
            segDirDeg: Float,
            velocityNorm: Float,
            progress: Float,
            dabIdx: Int
        ) {
            val baseDia = max(1.6f, baseWidth * pressure.coerceIn(0.15f, 1.25f))
            val halfR = baseDia * 0.5f
            when (style) {
                "lorico" -> {
                    val rw = halfR * 1.18f
                    val rh = max(1.2f, halfR * 0.72f)
                    canvas.save()
                    canvas.translate(cx, cy)
                    canvas.rotate(segDirDeg + params.angleDeg)
                    try {
                        val p = scratch.path
                        p.reset()
                        val sides = 8
                        for (s in 0 until sides) {
                            val edgeNoise = 0.84f + 0.30f * fastHashNoise(cx, cy, dabIdx * 13 + s)
                            val (vx, vy) = when (s) {
                                0 -> -rw * edgeNoise to -rh
                                1 -> 0f to -rh * (0.86f + 0.28f * fastHashNoise(cy, cx, dabIdx * 7 + 1))
                                2 -> rw * edgeNoise to -rh
                                3 -> rw * (0.86f + 0.28f * fastHashNoise(cx, cy, dabIdx * 11 + 3)) to 0f
                                4 -> rw * edgeNoise to rh
                                5 -> 0f to rh * (0.86f + 0.28f * fastHashNoise(cy, cx, dabIdx * 17 + 5))
                                6 -> -rw * edgeNoise to rh
                                else -> -rw * (0.86f + 0.28f * fastHashNoise(cx, cy, dabIdx * 19 + 7)) to 0f
                            }
                            if (s == 0) p.moveTo(vx, vy) else p.lineTo(vx, vy)
                        }
                        p.close()
                        val fillPaint = scratch.fillPaint.apply {
                            color = (effectiveOrigAlpha shl 24) or primaryRgb
                            colorFilter = colorFilterOverride
                            xfermode = null
                        }
                        canvas.drawPath(p, fillPaint)
                        // Stipple dots inside & around irregular edges
                        val dotRgb = computeContrastDotRgb(primaryRgb)
                        val dotCount = (6 * densityMultiplier).toInt().coerceIn(3, 10)
                        val dotPaint = scratch.fillPaint.apply {
                            color = ((effectiveOrigAlpha * 0.85f).toInt().coerceIn(10, 255) shl 24) or dotRgb
                            colorFilter = colorFilterOverride
                        }
                        val dotRad = max(0.8f, halfR * 0.12f)
                        for (d in 0 until dotCount) {
                            val dx = (fastHashNoise(cx, cy, dabIdx * 23 + d * 3) - 0.5f) * rw * 1.9f
                            val dy = (fastHashNoise(cy, cx, dabIdx * 31 + d * 5) - 0.5f) * rh * 1.9f
                            canvas.drawCircle(dx, dy, dotRad, dotPaint)
                        }
                    } finally {
                        canvas.restore()
                    }
                }
                "tratico" -> {
                    val tiltMag = abs(tiltX).coerceIn(0f, 1.0f)
                    val speedThin = (1.0f - 0.36f * velocityNorm.coerceIn(0f, 1f)).coerceIn(0.55f, 1.15f)
                    val taper = (1.0f - params.taperStrength * 0.45f * abs(progress * 2f - 1f)).coerceIn(0.32f, 1.0f)
                    val rx = max(1.0f, halfR * speedThin * taper * (1f + tiltMag * 0.45f))
                    val ry = max(0.75f, rx * (0.82f - 0.48f * tiltMag).coerceIn(0.24f, 0.92f))
                    val orientDeg = if (abs(orientRad) > 0.02f) {
                        Math.toDegrees(orientRad.toDouble()).toFloat()
                    } else segDirDeg
                    canvas.save()
                    canvas.translate(cx, cy)
                    canvas.rotate(orientDeg + params.angleDeg)
                    try {
                        val fillPaint = scratch.fillPaint.apply {
                            color = (effectiveOrigAlpha shl 24) or primaryRgb
                            colorFilter = colorFilterOverride
                            xfermode = null
                        }
                        scratch.rectF.set(-rx, -ry, rx, ry)
                        canvas.drawOval(scratch.rectF, fillPaint)
                    } finally {
                        canvas.restore()
                    }
                }
                "goiaba" -> {
                    val biteNorm = params.biteSize.coerceIn(0.18f, 0.78f)
                    val radiusBucket = ((halfR * 1.1f).roundToInt() / 8 * 8).coerceIn(16, 96)
                    val stampBmp = resolveGoiabaStampBitmap(primaryRgb, secRgb, biteNorm, radiusBucket)
                    val drawR = halfR * 1.10f
                    canvas.save()
                    canvas.translate(cx, cy)
                    canvas.rotate(segDirDeg + params.angleDeg)
                    try {
                        val stampPaint = scratch.layerAlphaPaint
                        stampPaint.alpha = effectiveOrigAlpha
                        stampPaint.colorFilter = colorFilterOverride
                        stampPaint.xfermode = null
                        scratch.rectF.set(-drawR, -drawR, drawR, drawR)
                        canvas.drawBitmap(stampBmp, null, scratch.rectF, stampPaint)
                        stampPaint.colorFilter = null
                    } finally {
                        canvas.restore()
                    }
                }
                "araca" -> {
                    val wcShape = params.watercolorShapeIndex.coerceIn(0, 7)
                    val settled = params.watercolorSettled
                    val activeRgb = if (settled) {
                        computeShiftedWatercolorRgb(primaryRgb, progress, params.watercolorColorShift, dabIdx)
                    } else primaryRgb
                    val bleedExpand = if (settled) (1f + params.watercolorBlurBleed * 0.58f) else 1.0f
                    val drawAlpha = if (settled) {
                        (effectiveOrigAlpha * (0.72f - params.watercolorBlurBleed * 0.22f)).toInt().coerceIn(8, 255)
                    } else effectiveOrigAlpha

                    canvas.save()
                    canvas.translate(cx, cy)
                    canvas.rotate(segDirDeg + params.angleDeg)
                    try {
                        if (settled) {
                            val haloMask = resolveSoftMaskBitmap(0.18f)
                            val haloPaint = scratch.layerAlphaPaint
                            haloPaint.alpha = (drawAlpha * 0.45f).toInt().coerceIn(6, 200)
                            haloPaint.colorFilter = colorFilterOverride ?: resolveTintFilter(activeRgb)
                            haloPaint.xfermode = null
                            val hr = halfR * bleedExpand * 1.25f
                            scratch.rectF.set(-hr, -hr, hr, hr)
                            canvas.drawBitmap(haloMask, null, scratch.rectF, haloPaint)
                            haloPaint.colorFilter = null
                        }
                        val tipMask = resolveSoftMaskBitmap(if (settled) 0.22f else 0.46f)
                        val tipPaint = scratch.layerAlphaPaint
                        tipPaint.alpha = drawAlpha
                        tipPaint.colorFilter = colorFilterOverride ?: resolveTintFilter(activeRgb)
                        tipPaint.xfermode = null
                        when (wcShape) {
                            0 -> { // Mop Redondo
                                val r = halfR * bleedExpand
                                scratch.rectF.set(-r, -r, r, r)
                                canvas.drawBitmap(tipMask, null, scratch.rectF, tipPaint)
                            }
                            1 -> { // Lavagem Chata
                                val rw = halfR * 1.28f * bleedExpand
                                val rh = halfR * 0.48f * bleedExpand
                                scratch.rectF.set(-rw, -rh, rw, rh)
                                canvas.drawBitmap(tipMask, null, scratch.rectF, tipPaint)
                            }
                            2 -> { // Língua de Gato
                                val rw = halfR * 1.15f * bleedExpand
                                val rh = halfR * 0.68f * bleedExpand
                                scratch.rectF.set(-rw, -rh, rw, rh)
                                canvas.drawBitmap(tipMask, null, scratch.rectF, tipPaint)
                            }
                            3 -> { // Leque (Fan)
                                for (f in -2..2) {
                                    val ang = f * 18f
                                    canvas.save()
                                    canvas.rotate(ang)
                                    val r = halfR * 0.62f * bleedExpand
                                    scratch.rectF.set(-r * 0.45f, -r * 1.25f, r * 0.45f, 0f)
                                    canvas.drawBitmap(tipMask, null, scratch.rectF, tipPaint)
                                    canvas.restore()
                                }
                            }
                            4 -> { // Rigger Fino
                                val r = halfR * 0.36f * bleedExpand
                                scratch.rectF.set(-r, -r, r, r)
                                canvas.drawBitmap(tipMask, null, scratch.rectF, tipPaint)
                            }
                            5 -> { // Esponja Natural
                                for (s in 0..4) {
                                    val ox = (fastHashNoise(cx, cy, dabIdx * 7 + s) - 0.5f) * halfR * 1.3f
                                    val oy = (fastHashNoise(cy, cx, dabIdx * 11 + s) - 0.5f) * halfR * 1.3f
                                    val sr = halfR * 0.42f * bleedExpand
                                    scratch.rectF.set(ox - sr, oy - sr, ox + sr, oy + sr)
                                    canvas.drawBitmap(tipMask, null, scratch.rectF, tipPaint)
                                }
                            }
                            6 -> { // Pena Larga
                                val rw = halfR * 1.35f * bleedExpand
                                val rh = halfR * 0.38f * bleedExpand
                                canvas.rotate(24f)
                                scratch.rectF.set(-rw, -rh, rw, rh)
                                canvas.drawBitmap(tipMask, null, scratch.rectF, tipPaint)
                            }
                            else -> { // 7: Ponta Dupla
                                val subR = halfR * 0.58f * bleedExpand
                                scratch.rectF.set(-subR, -halfR * 0.85f, subR, -halfR * 0.85f + subR * 2f)
                                canvas.drawBitmap(tipMask, null, scratch.rectF, tipPaint)
                                scratch.rectF.set(-subR, halfR * 0.85f - subR * 2f, subR, halfR * 0.85f)
                                canvas.drawBitmap(tipMask, null, scratch.rectF, tipPaint)
                            }
                        }
                        tipPaint.colorFilter = null

                        if (settled && params.watercolorAutoDots) {
                            val dotRgb = computeShiftedWatercolorRgb(activeRgb, 1f - progress, params.watercolorColorShift * 1.25f, dabIdx + 9)
                            val dotCount = (5 * densityMultiplier).toInt().coerceIn(3, 9)
                            val dotPaint = scratch.fillPaint.apply {
                                color = ((drawAlpha * 0.9f).toInt().coerceIn(12, 240) shl 24) or dotRgb
                                colorFilter = colorFilterOverride
                                xfermode = null
                            }
                            val dr = max(0.8f, halfR * 0.11f)
                            for (d in 0 until dotCount) {
                                val lutIdx = (fastHashNoise(cx, cy, dabIdx * 17 + d * 19) * LUT_SIZE).toInt() and LUT_MASK
                                val radPos = (0.35f + 0.78f * fastHashNoise(cy, cx, dabIdx * 29 + d)) * halfR * bleedExpand
                                canvas.drawCircle(COS_LUT[lutIdx] * radPos, SIN_LUT[lutIdx] * radPos, dr, dotPaint)
                            }
                        }
                    } finally {
                        canvas.restore()
                    }
                }
                "troinha" -> {
                    val palette = params.multiColors.ifEmpty { listOf(0xFFFF3366L, 0xFF00E5FFL) }
                    val waveT = (sin(progress * Math.PI * 2.0 + dabIdx * 0.28).toFloat() * 0.5f + 0.5f)
                    val dabRgb = interpolateMultiColorRgb(palette, primaryRgb, waveT, params.multiColorMix)
                    val mechs = params.troinhaMixedMechanics.lowercase(java.util.Locale.ROOT)
                    var jx = cx
                    var jy = cy
                    if (mechs.contains("scatter")) {
                        val lut = (fastHashNoise(cx, cy, dabIdx * 11 + 5) * LUT_SIZE).toInt() and LUT_MASK
                        val sr = halfR * 0.85f * fastHashNoise(cy, cx, dabIdx * 13 + 2)
                        jx += COS_LUT[lut] * sr
                        jy += SIN_LUT[lut] * sr
                    }
                    canvas.save()
                    canvas.translate(jx, jy)
                    canvas.rotate(segDirDeg + params.angleDeg)
                    try {
                        val fillPaint = scratch.fillPaint.apply {
                            color = (effectiveOrigAlpha shl 24) or dabRgb
                            colorFilter = colorFilterOverride
                            xfermode = null
                        }
                        when {
                            mechs.contains("lorico") -> {
                                canvas.drawRect(-halfR * 1.1f, -halfR * 0.65f, halfR * 1.1f, halfR * 0.65f, fillPaint)
                            }
                            mechs.contains("bristle") -> {
                                for (b in -2..2) {
                                    canvas.drawCircle(0f, b * halfR * 0.34f, max(0.9f, halfR * 0.28f), fillPaint)
                                }
                            }
                            mechs.contains("chisel") -> {
                                canvas.rotate(35f)
                                scratch.rectF.set(-halfR * 1.25f, -halfR * 0.42f, halfR * 1.25f, halfR * 0.42f)
                                canvas.drawRoundRect(scratch.rectF, halfR * 0.18f, halfR * 0.18f, fillPaint)
                            }
                            else -> {
                                canvas.drawCircle(0f, 0f, halfR, fillPaint)
                            }
                        }
                        if (mechs.contains("dots")) {
                            val altCol = palette[(dabIdx + 1) % palette.size].toInt() and 0x00FFFFFF
                            val dotP = scratch.fillPaint.apply {
                                color = ((effectiveOrigAlpha * 0.9f).toInt().coerceIn(10, 255) shl 24) or altCol
                                colorFilter = colorFilterOverride
                            }
                            for (d in 0..3) {
                                val ox = (fastHashNoise(jx, jy, dabIdx * 19 + d * 7) - 0.5f) * halfR * 1.5f
                                val oy = (fastHashNoise(jy, jx, dabIdx * 23 + d * 9) - 0.5f) * halfR * 1.5f
                                canvas.drawCircle(ox, oy, max(0.8f, halfR * 0.14f), dotP)
                            }
                        }
                    } finally {
                        canvas.restore()
                    }
                }
                "bob" -> {
                    val shapeIdx = params.sceneryShapeIndex.coerceIn(0, 9)
                    val mixT = fastHashNoise(cx, cy, dabIdx * 11 + 3) * params.multiColorMix
                    val sceneryRgb = lerpRgb(primaryRgb, secRgb, mixT)
                    val dabAlpha = (effectiveOrigAlpha * (0.65f + 0.35f * params.hardness)).toInt().coerceIn(8, 255)
                    val blurFrac = params.sceneryBlur.coerceIn(0f, 1f)
                    canvas.save()
                    canvas.translate(cx, cy)
                    canvas.rotate((fastHashNoise(cy, cx, dabIdx * 5 + 1) - 0.5f) * 28f + params.angleDeg)
                    try {
                        if (blurFrac > 0.08f) {
                            val softMask = resolveSoftMaskBitmap((1f - blurFrac).coerceIn(0.15f, 0.85f))
                            val bp = scratch.layerAlphaPaint
                            bp.alpha = (dabAlpha * 0.35f * blurFrac).toInt().coerceIn(4, 160)
                            bp.colorFilter = colorFilterOverride ?: resolveTintFilter(sceneryRgb)
                            bp.xfermode = null
                            val br = halfR * (1.1f + blurFrac * 0.45f)
                            scratch.rectF.set(-br, -br, br, br)
                            canvas.drawBitmap(softMask, null, scratch.rectF, bp)
                            bp.colorFilter = null
                        }
                        val fillPaint = scratch.fillPaint.apply {
                            color = (dabAlpha shl 24) or sceneryRgb
                            colorFilter = colorFilterOverride
                            xfermode = null
                        }
                        val p = scratch.path
                        p.reset()
                        when (shapeIdx) {
                            0 -> { // Folhagem (clustered leaves)
                                for (k in 0..4) {
                                    val ang = (k / 5.0) * Math.PI * 2.0
                                    val lx = cos(ang).toFloat() * halfR * 0.46f
                                    val ly = sin(ang).toFloat() * halfR * 0.46f
                                    canvas.drawCircle(lx, ly, halfR * 0.48f, fillPaint)
                                }
                            }
                            1 -> { // Pinheiro (layered conifer)
                                for (tier in 0..2) {
                                    val topY = -halfR * (1.0f - tier * 0.35f)
                                    val botY = topY + halfR * 0.68f
                                    val hw = halfR * (0.45f + tier * 0.25f)
                                    p.moveTo(0f, topY); p.lineTo(hw, botY); p.lineTo(-hw, botY); p.close()
                                }
                                canvas.drawPath(p, fillPaint)
                            }
                            2 -> { // Nuvem (fluffy puffs)
                                canvas.drawCircle(-halfR * 0.48f, halfR * 0.1f, halfR * 0.45f, fillPaint)
                                canvas.drawCircle(0f, -halfR * 0.18f, halfR * 0.58f, fillPaint)
                                canvas.drawCircle(halfR * 0.50f, halfR * 0.12f, halfR * 0.44f, fillPaint)
                                scratch.rectF.set(-halfR * 0.72f, 0f, halfR * 0.72f, halfR * 0.45f)
                                canvas.drawRoundRect(scratch.rectF, halfR * 0.2f, halfR * 0.2f, fillPaint)
                            }
                            3 -> { // Arbusto (dense shrub)
                                for (k in 0..5) {
                                    val ox = ((k % 3) - 1) * halfR * 0.46f
                                    val oy = if (k < 3) halfR * 0.18f else -halfR * 0.22f
                                    canvas.drawCircle(ox, oy, halfR * 0.44f, fillPaint)
                                }
                            }
                            4 -> { // Montanha (jagged peak)
                                p.moveTo(-halfR * 1.15f, halfR * 0.75f)
                                p.lineTo(-halfR * 0.35f, -halfR * 0.35f)
                                p.lineTo(0f, -halfR * 0.95f)
                                p.lineTo(halfR * 0.45f, -halfR * 0.25f)
                                p.lineTo(halfR * 1.15f, halfR * 0.75f)
                                p.close()
                                canvas.drawPath(p, fillPaint)
                            }
                            5 -> { // Grama (grass blades)
                                for (b in -2..2) {
                                    p.moveTo(b * halfR * 0.22f - halfR * 0.1f, halfR * 0.75f)
                                    p.lineTo(b * halfR * 0.35f, -halfR * (0.75f - abs(b) * 0.12f))
                                    p.lineTo(b * halfR * 0.22f + halfR * 0.1f, halfR * 0.75f)
                                    p.close()
                                }
                                canvas.drawPath(p, fillPaint)
                            }
                            6 -> { // Pedra (faceted rock)
                                p.moveTo(-halfR * 0.85f, halfR * 0.55f)
                                p.lineTo(-halfR * 0.65f, -halfR * 0.45f)
                                p.lineTo(halfR * 0.15f, -halfR * 0.75f)
                                p.lineTo(halfR * 0.88f, -halfR * 0.15f)
                                p.lineTo(halfR * 0.62f, halfR * 0.65f)
                                p.close()
                                canvas.drawPath(p, fillPaint)
                            }
                            7 -> { // Onda Água (curved wave crest)
                                p.moveTo(-halfR, halfR * 0.45f)
                                p.quadTo(-halfR * 0.2f, -halfR * 0.95f, halfR * 0.85f, -halfR * 0.25f)
                                p.quadTo(halfR * 0.25f, -halfR * 0.1f, halfR, halfR * 0.45f)
                                p.close()
                                canvas.drawPath(p, fillPaint)
                            }
                            8 -> { // Brilho / Estrela
                                val pts = 8
                                for (v in 0 until pts) {
                                    val a = (v.toDouble() / pts) * Math.PI * 2.0
                                    val rScale = if (v % 2 == 0) 1.0f else 0.32f
                                    val px = (cos(a) * halfR * rScale).toFloat()
                                    val py = (sin(a) * halfR * rScale).toFloat()
                                    if (v == 0) p.moveTo(px, py) else p.lineTo(px, py)
                                }
                                p.close()
                                canvas.drawPath(p, fillPaint)
                            }
                            else -> { // 9: Galhos (forked branch)
                                val sp = scratch.strokePaint.apply {
                                    color = (dabAlpha shl 24) or sceneryRgb
                                    colorFilter = colorFilterOverride
                                    strokeWidth = max(1.4f, halfR * 0.22f)
                                }
                                canvas.drawLine(-halfR * 0.6f, halfR * 0.7f, halfR * 0.2f, -halfR * 0.4f, sp)
                                canvas.drawLine(0f, 0.1f, halfR * 0.75f, -halfR * 0.75f, sp)
                                canvas.drawLine(-halfR * 0.15f, halfR * 0.2f, -halfR * 0.85f, -halfR * 0.5f, sp)
                            }
                        }

                        if (params.sceneryParticles > 0.05f) {
                            val pCount = ((2f + params.sceneryParticles * 8f) * densityMultiplier).toInt().coerceIn(1, 12)
                            val ptPaint = scratch.fillPaint.apply {
                                color = ((dabAlpha * 0.75f).toInt().coerceIn(8, 220) shl 24) or secRgb
                                colorFilter = colorFilterOverride
                                xfermode = null
                            }
                            val pr = max(0.8f, halfR * 0.11f)
                            for (pi in 0 until pCount) {
                                val ox = (fastHashNoise(cx, cy, dabIdx * 31 + pi * 5) - 0.5f) * halfR * 2.5f
                                val oy = (fastHashNoise(cy, cx, dabIdx * 37 + pi * 7) - 0.5f) * halfR * 2.5f
                                canvas.drawCircle(ox, oy, pr, ptPaint)
                            }
                        }
                    } finally {
                        canvas.restore()
                    }
                }
                else -> {
                    val fillPaint = scratch.fillPaint.apply {
                        color = (effectiveOrigAlpha shl 24) or primaryRgb
                        colorFilter = colorFilterOverride
                        xfermode = null
                    }
                    canvas.drawCircle(cx, cy, halfR, fillPaint)
                }
            }
        }

        if (points.size == 1) {
            val pt = points[0]
            emitDab(pt.x, pt.y, pt.pressure, pt.tiltX, pt.orientationRad, 0f, 0.2f, 0.5f, 0)
            return
        }

        var totalLen = 0f
        for (i in 1 until points.size) {
            totalLen += hypot2(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
        }
        val safeTotal = max(0.01f, totalLen)
        // Resample along arc length with per-frame dab cap to guarantee zero lag on rapid "goiaba"/"troinha" strokes
        val effectiveStep = if (safeTotal > minStep * MAX_CUSTOM_BRUSH_DABS_PER_FRAME) {
            safeTotal / MAX_CUSTOM_BRUSH_DABS_PER_FRAME.toFloat()
        } else {
            minStep
        }
        var accum = effectiveStep
        var dabIdx = 0
        var distSoFar = 0f
        for (i in 1 until points.size) {
            if (dabIdx >= MAX_CUSTOM_BRUSH_DABS_PER_FRAME) break
            val p0 = points[i - 1]
            val p1 = points[i]
            val dx = p1.x - p0.x
            val dy = p1.y - p0.y
            val segLen = sqrt(dx * dx + dy * dy)
            if (segLen < 0.01f) continue
            val dirDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
            val velNorm = (segLen / max(1f, baseWidth * 1.4f)).coerceIn(0f, 1f)
            val invSeg = 1f / segLen
            var walked = 0f
            while (walked < segLen && dabIdx < MAX_CUSTOM_BRUSH_DABS_PER_FRAME) {
                val needed = effectiveStep - accum
                if (walked + needed <= segLen) {
                    walked += needed
                    val t = (walked * invSeg).coerceIn(0f, 1f)
                    val sx = p0.x + dx * t
                    val sy = p0.y + dy * t
                    val sp = p0.pressure + (p1.pressure - p0.pressure) * t
                    val sTilt = p0.tiltX + (p1.tiltX - p0.tiltX) * t
                    val sOrient = p0.orientationRad + (p1.orientationRad - p0.orientationRad) * t
                    val prog = ((distSoFar + walked) / safeTotal).coerceIn(0f, 1f)
                    emitDab(sx, sy, sp, sTilt, sOrient, dirDeg, velNorm, prog, dabIdx++)
                    accum = 0f
                } else {
                    accum += (segLen - walked)
                    walked = segLen
                }
            }
            distSoFar += segLen
        }
    }

    private fun drawKritaParametricOrTipStroke(
        canvas: Canvas,
        points: List<StrokePoint>,
        baseWidth: Float,
        strokeColor: Int,
        params: BrushDynamicParams,
        colorFilterOverride: ColorFilter?,
        scratch: StrokeScratch,
        densityMultiplier: Float
    ) {
        if (params.customBrushStyle.isNotBlank()) {
            drawCustomStudioBrushStroke(
                canvas = canvas,
                points = points,
                baseWidth = baseWidth,
                strokeColor = strokeColor,
                params = params,
                colorFilterOverride = colorFilterOverride,
                scratch = scratch,
                densityMultiplier = densityMultiplier
            )
            return
        }
        val rawStrokeAlpha = (strokeColor ushr 24) and 0xFF
        if (rawStrokeAlpha <= 0 || params.flow <= 0.002f) return
        val effectiveOrigAlpha = (rawStrokeAlpha * params.flow).roundToInt().coerceIn(1, 255)
        val rgb = strokeColor and 0x00FFFFFF
        val tipBmp = resolveTipStampBitmap(params.tipStampBase64)
        val secTipBmp = if (params.dualShapeEnabled) resolveTipStampBitmap(params.secondaryTipStampBase64) else null

        if (points.size == 1) {
            val p = points[0]
            stampKritaDab(
                canvas = canvas,
                cx = p.x,
                cy = p.y,
                diameter = max(1.6f, baseWidth * p.pressure),
                strokeDirDeg = 0f,
                dabIdx = 0,
                progress = 0.5f,
                tipBmp = tipBmp,
                secTipBmp = secTipBmp,
                colorFilterOverride = colorFilterOverride,
                rgb = rgb,
                alpha = effectiveOrigAlpha,
                params = params,
                scratch = scratch,
                densityMultiplier = densityMultiplier
            )
            return
        }

        val smCount = smoothPointsQuadratic(points, scratch, maxSubdivisionsPerSeg = 6)
        val sm = scratch.smoothXYZ
        val spacingRatio = params.spacing.coerceIn(0.04f, 0.85f)
        val minStep = max(1.0f, baseWidth * spacingRatio * 0.45f)

        var totalLen = 0f
        for (i in 1 until smCount) {
            val b0 = (i - 1) * 3
            val b1 = i * 3
            totalLen += hypot2(sm[b1] - sm[b0], sm[b1 + 1] - sm[b0 + 1])
        }
        val safeTotalLen = max(0.01f, totalLen)

        var accum = minStep // stamp first point immediately
        var dabIdx = 0
        var distSoFar = 0f
        for (i in 1 until smCount) {
            val b0 = (i - 1) * 3
            val b1 = i * 3
            val x0 = sm[b0]; val y0 = sm[b0 + 1]; val p0 = sm[b0 + 2]
            val x1 = sm[b1]; val y1 = sm[b1 + 1]; val p1 = sm[b1 + 2]
            val dx = x1 - x0
            val dy = y1 - y0
            val segLen = sqrt(dx * dx + dy * dy)
            if (segLen < 0.01f) continue

            val dirDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
            val invSeg = 1f / segLen
            var walked = 0f
            while (walked < segLen) {
                val needed = minStep - accum
                if (walked + needed <= segLen) {
                    walked += needed
                    val t = (walked * invSeg).coerceIn(0f, 1f)
                    val sx = x0 + dx * t
                    val sy = y0 + dy * t
                    val sp = (p0 + (p1 - p0) * t).coerceIn(0.12f, 1.15f)
                    val prog = ((distSoFar + walked) / safeTotalLen).coerceIn(0f, 1f)
                    val taper = if (params.taperStrength > 0.05f) {
                        val sT = if (prog < 0.09f) (1f - (1f - prog / 0.09f) * 0.6f * params.taperStrength) else 1f
                        val eT = if (prog > 0.90f) (1f - ((prog - 0.90f) / 0.10f) * 0.6f * params.taperStrength) else 1f
                        min(sT, eT).coerceIn(0.2f, 1f)
                    } else 1f
                    stampKritaDab(
                        canvas = canvas,
                        cx = sx,
                        cy = sy,
                        diameter = max(1.5f, baseWidth * sp * taper),
                        strokeDirDeg = dirDeg,
                        dabIdx = dabIdx++,
                        progress = prog,
                        tipBmp = tipBmp,
                        secTipBmp = secTipBmp,
                        colorFilterOverride = colorFilterOverride,
                        rgb = rgb,
                        alpha = effectiveOrigAlpha,
                        params = params,
                        scratch = scratch,
                        densityMultiplier = densityMultiplier
                    )
                    accum = 0f
                } else {
                    accum += (segLen - walked)
                    walked = segLen
                }
            }
            distSoFar += segLen
        }
    }

    private fun drawSingleShapeStamp(
        canvas: Canvas,
        halfW: Float,
        halfH: Float,
        shapeKind: String,
        spikes: Int,
        hardness: Float,
        tipBmp: Bitmap?,
        dabRgb: Int,
        dabAlpha: Int,
        colorFilterOverride: ColorFilter?,
        scratch: StrokeScratch,
        overrideXfermode: PorterDuffXfermode? = null
    ) {
        if (tipBmp != null && !tipBmp.isRecycled) {
            val bmpPaint = scratch.layerAlphaPaint
            bmpPaint.alpha = dabAlpha
            bmpPaint.colorFilter = colorFilterOverride ?: resolveTintFilter(dabRgb)
            bmpPaint.xfermode = overrideXfermode
            scratch.rectF.set(-halfW, -halfH, halfW, halfH)
            canvas.drawBitmap(tipBmp, null, scratch.rectF, bmpPaint)
            bmpPaint.xfermode = null
            bmpPaint.colorFilter = null
            return
        }
        val fillPaint = scratch.fillPaint.apply {
            color = (dabAlpha shl 24) or dabRgb
            colorFilter = colorFilterOverride
            xfermode = overrideXfermode
        }
        val softness = (1f - hardness).coerceIn(0f, 0.95f)
        if (spikes > 2 && overrideXfermode == null) {
            val p = scratch.path
            p.reset()
            val vertices = spikes * 2
            for (v in 0 until vertices) {
                val a = (v.toFloat() / vertices) * Math.PI * 2.0
                val rScale = if (v % 2 == 0) 1.0f else (0.45f + 0.35f * hardness)
                val px = (cos(a) * halfW * rScale).toFloat()
                val py = (sin(a) * halfH * rScale).toFloat()
                if (v == 0) p.moveTo(px, py) else p.lineTo(px, py)
            }
            p.close()
            canvas.drawPath(p, fillPaint)
        } else if (shapeKind == "rect") {
            canvas.drawRect(-halfW, -halfH, halfW, halfH, fillPaint)
        } else if ((softness > 0.18f || shapeKind == "gauss" || shapeKind == "soft") && overrideXfermode == null) {
            val maskHardness = when (shapeKind) {
                "gauss" -> min(hardness, 0.25f)
                "soft" -> min(hardness, 0.40f)
                else -> hardness
            }
            val maskBmp = resolveSoftMaskBitmap(maskHardness)
            val bmpPaint = scratch.layerAlphaPaint
            bmpPaint.alpha = dabAlpha
            bmpPaint.colorFilter = colorFilterOverride ?: resolveTintFilter(dabRgb)
            bmpPaint.xfermode = null
            val spread = 1.15f + softness * 0.25f
            scratch.rectF.set(-halfW * spread, -halfH * spread, halfW * spread, halfH * spread)
            canvas.drawBitmap(maskBmp, null, scratch.rectF, bmpPaint)
            bmpPaint.colorFilter = null
        } else {
            scratch.rectF.set(-halfW, -halfH, halfW, halfH)
            canvas.drawOval(scratch.rectF, fillPaint)
        }
        fillPaint.xfermode = null
    }

    private fun stampKritaDab(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        diameter: Float,
        strokeDirDeg: Float,
        dabIdx: Int,
        progress: Float,
        tipBmp: Bitmap?,
        secTipBmp: Bitmap?,
        colorFilterOverride: ColorFilter?,
        rgb: Int,
        alpha: Int,
        params: BrushDynamicParams,
        scratch: StrokeScratch,
        densityMultiplier: Float
    ) {
        val halfW = max(0.8f, diameter * 0.5f)
        val halfH = max(0.6f, halfW * params.aspectRatio.coerceIn(0.08f, 1.0f))

        var drawX = cx
        var drawY = cy
        if (params.scatter > 0.01f) {
            val angleLut = (fastHashNoise(cx, cy, dabIdx * 11 + 3) * LUT_SIZE).toInt() and LUT_MASK
            val scatterR = halfW * params.scatter * 1.4f * fastHashNoise(cx, cy, dabIdx * 17 + 7)
            drawX += COS_LUT[angleLut] * scatterR
            drawY += SIN_LUT[angleLut] * scatterR
        }

        val grainMod = if (params.grainAmount > 0.1f) {
            1f - params.grainAmount * 0.42f * fastHashNoise(drawX, drawY, dabIdx * 5 + 1)
        } else 1f
        val dabAlpha = (alpha * grainMod).roundToInt().coerceIn(1, 255)

        val secRawRgb = (params.secondaryColor.toInt() and 0x00FFFFFF)
        val baseDabRgb = if (params.dualColorEnabled) {
            when (params.dualColorMode) {
                "gradient" -> lerpRgb(rgb, secRawRgb, progress * (0.35f + 0.65f * params.secondaryColorMix))
                "alternating" -> if ((dabIdx and 1) == 1) lerpRgb(rgb, secRawRgb, max(0.65f, params.secondaryColorMix)) else rgb
                "edge" -> lerpRgb(rgb, secRawRgb, params.secondaryColorMix * 0.25f)
                else -> rgb
            }
        } else rgb
        val dabRgb = if (params.hueJitter > 0.005f || params.satJitter > 0.005f || params.valJitter > 0.005f) {
            val seed = dabIdx * 97 + drawX.toInt() * 31 + drawY.toInt() * 17
            runCatching {
                NativeRustBridge.applyColorJitterArgb(
                    argb = (dabAlpha shl 24) or baseDabRgb,
                    dabIndex = dabIdx,
                    seed = seed,
                    hueJitter = params.hueJitter,
                    satJitter = params.satJitter,
                    valJitter = params.valJitter
                ) and 0x00FFFFFF
            }.getOrDefault(baseDabRgb)
        } else baseDabRgb

        var totalRot = params.angleDeg
        if (params.followStrokeAngle) totalRot += strokeDirDeg
        if (params.angularJitter > 0.01f) {
            totalRot += (fastHashNoise(drawX, drawY, dabIdx * 19 + 11) - 0.5f) * 180f * params.angularJitter
        }

        canvas.save()
        canvas.translate(drawX, drawY)
        if (abs(totalRot) > 0.25f) {
            canvas.rotate(totalRot)
        }
        try {
            if (params.smudgeRate > 0.12f) {
                val wetPaint = scratch.fillPaint.apply {
                    color = dabRgb or ((dabAlpha * 0.22f * params.smudgeRate).toInt().coerceIn(3, 180) shl 24)
                    colorFilter = colorFilterOverride
                    xfermode = null
                }
                scratch.rectF.set(-halfW * 1.25f, -halfH * 1.25f, halfW * 1.25f, halfH * 1.25f)
                canvas.drawOval(scratch.rectF, wetPaint)
            }

            // Dual-color "edge" outer rim behind the primary dab
            if (params.dualColorEnabled && params.dualColorMode == "edge") {
                val edgeScale = 1.18f + 0.22f * params.secondaryColorMix
                val edgeAlpha = (dabAlpha * (0.45f + 0.45f * params.secondaryColorMix)).toInt().coerceIn(6, 255)
                drawSingleShapeStamp(
                    canvas = canvas,
                    halfW = halfW * edgeScale,
                    halfH = halfH * edgeScale,
                    shapeKind = params.shapeKind,
                    spikes = params.spikes,
                    hardness = params.hardness,
                    tipBmp = tipBmp,
                    dabRgb = secRawRgb,
                    dabAlpha = edgeAlpha,
                    colorFilterOverride = colorFilterOverride,
                    scratch = scratch
                )
            }

            val isMaskedDualShape = params.dualShapeEnabled && params.dualShapeBlendMode == "mask"
            val secScale = params.dualShapeScale.coerceIn(0.25f, 1.8f)
            val maskSaveCount = if (isMaskedDualShape) {
                val mW = max(halfW * 1.45f, halfW * secScale * 1.35f)
                val mH = max(halfH * 1.45f, halfH * secScale * 1.35f)
                canvas.saveLayer(-mW, -mH, mW, mH, null)
            } else -1

            try {
                drawSingleShapeStamp(
                    canvas = canvas,
                    halfW = halfW,
                    halfH = halfH,
                    shapeKind = params.shapeKind,
                    spikes = params.spikes,
                    hardness = params.hardness,
                    tipBmp = tipBmp,
                    dabRgb = dabRgb,
                    dabAlpha = dabAlpha,
                    colorFilterOverride = colorFilterOverride,
                    scratch = scratch
                )

                if (params.dualShapeEnabled) {
                    if (isMaskedDualShape) {
                        canvas.save()
                        canvas.rotate((dabIdx * 23f) % 360f)
                        drawSingleShapeStamp(
                            canvas = canvas,
                            halfW = halfW * secScale,
                            halfH = halfH * secScale,
                            shapeKind = params.secondaryShapeKind,
                            spikes = 0,
                            hardness = params.hardness,
                            tipBmp = secTipBmp,
                            dabRgb = 0xFFFFFF,
                            dabAlpha = 255,
                            colorFilterOverride = null,
                            scratch = scratch,
                            overrideXfermode = DST_IN_XFERMODE
                        )
                        canvas.restore()
                    } else if (secTipBmp != null || params.secondaryShapeKind != params.shapeKind) {
                        // "combine": stamps genuinely distinct secondary shape/tip alongside primary shape
                        val secColor = if (params.dualColorEnabled) secRawRgb else dabRgb
                        val secAlpha = (dabAlpha * 0.80f).roundToInt().coerceIn(1, 255)
                        val offsetX = halfW * 0.14f * ((dabIdx and 1) * 2 - 1)
                        val offsetY = halfH * 0.14f * (((dabIdx ushr 1) and 1) * 2 - 1)
                        canvas.save()
                        canvas.translate(offsetX, offsetY)
                        canvas.rotate(18f + (dabIdx % 4) * 15f)
                        drawSingleShapeStamp(
                            canvas = canvas,
                            halfW = halfW * secScale,
                            halfH = halfH * secScale,
                            shapeKind = params.secondaryShapeKind,
                            spikes = 0,
                            hardness = params.hardness,
                            tipBmp = secTipBmp,
                            dabRgb = secColor,
                            dabAlpha = secAlpha,
                            colorFilterOverride = colorFilterOverride,
                            scratch = scratch
                        )
                        canvas.restore()
                    }
                }
            } finally {
                if (maskSaveCount != -1) {
                    canvas.restoreToCount(maskSaveCount)
                }
            }

            if (tipBmp == null && params.grainAmount > 0.25f) {
                val speckCount = (4 * densityMultiplier).toInt().coerceIn(1, 5)
                val buf = scratch.ensureCapacity(speckCount * 2)
                for (s in 0 until speckCount) {
                    buf[s * 2] = (fastHashNoise(drawX, drawY, dabIdx * 7 + s) - 0.5f) * halfW * 1.8f
                    buf[s * 2 + 1] = (fastHashNoise(drawY, drawX, dabIdx * 9 + s) - 0.5f) * halfH * 1.8f
                }
                val ptPaint = scratch.particlePaint.apply {
                    color = ((dabAlpha * 0.7f).toInt().coerceIn(4, 255) shl 24) or dabRgb
                    colorFilter = colorFilterOverride
                    strokeWidth = max(1.1f, halfW * 0.16f)
                }
                canvas.drawPoints(buf, 0, speckCount * 2, ptPaint)
            }

            // Crisp internal dots inside the dab bounds
            if (params.innerDotsEnabled) {
                val dotCount = ((3f + params.innerDotsDensity * 11f) * densityMultiplier).toInt().coerceIn(2, 16)
                val dotRgb = if (params.innerDotsUseSecondaryColor) {
                    if (secRawRgb != dabRgb) secRawRgb else computeContrastDotRgb(dabRgb)
                } else {
                    computeContrastDotRgb(dabRgb)
                }
                val dotAlpha = (dabAlpha * 0.92f).toInt().coerceIn(12, 255)
                val dotPaint = scratch.fillPaint.apply {
                    color = (dotAlpha shl 24) or dotRgb
                    colorFilter = colorFilterOverride
                    xfermode = null
                }
                val dotRadius = max(0.8f, min(halfW, halfH) * (0.07f + 0.15f * params.innerDotsSize))
                for (d in 0 until dotCount) {
                    val lutIdx = (fastHashNoise(drawX, drawY, dabIdx * 29 + d * 13) * LUT_SIZE).toInt() and LUT_MASK
                    val radial = sqrt(fastHashNoise(drawY, drawX, dabIdx * 37 + d * 17)) * 0.76f
                    val dxPos = COS_LUT[lutIdx] * radial * halfW
                    val dyPos = SIN_LUT[lutIdx] * radial * halfH
                    canvas.drawCircle(dxPos, dyPos, dotRadius, dotPaint)
                }
            }
        } finally {
            canvas.restore()
        }
    }

    private fun drawCustomTexturedBrushStroke(
        canvas: Canvas,
        stroke: DrawingStroke,
        strokeColor: Int,
        colorFilterOverride: ColorFilter?,
        scratch: StrokeScratch,
        densityMultiplier: Float,
        alreadyIsolated: Boolean = false
    ) {
        val points = stroke.points
        if (points.isEmpty()) return

        val params = resolveDynamicParams(stroke)
        if (params.hasCustomKritaShapeOrTip()) {
            drawKritaParametricOrTipStroke(
                canvas = canvas,
                points = points,
                baseWidth = stroke.brushSize * params.sizeScale,
                strokeColor = strokeColor,
                params = params,
                colorFilterOverride = colorFilterOverride,
                scratch = scratch,
                densityMultiplier = densityMultiplier
            )
            return
        }

        val engine = params.engineKind
        val baseWidth = stroke.brushSize * params.sizeScale
        val rawStrokeAlpha = (strokeColor ushr 24) and 0xFF
        if (rawStrokeAlpha <= 0 || params.flow <= 0.002f) return
        // Avoid double-multiplying opacity when outer saveLayer already carries stroke opacity
        val flowFactor = if (alreadyIsolated) (0.55f + 0.45f * params.flow).coerceIn(0.35f, 1.0f) else params.flow
        val effectiveOrigAlpha = (rawStrokeAlpha * flowFactor).roundToInt().coerceIn(1, 255)
        val rgb = strokeColor and 0x00FFFFFF
        val effColor = (effectiveOrigAlpha shl 24) or rgb

        val paint = scratch.strokePaint.apply {
            color = effColor
            colorFilter = colorFilterOverride
            xfermode = null
            shader = null
        }
        val fillPaint = scratch.fillPaint.apply {
            color = effColor
            colorFilter = colorFilterOverride
            xfermode = null
            shader = null
        }
        val ptPaint = scratch.particlePaint.apply {
            color = effColor
            colorFilter = colorFilterOverride
            xfermode = null
            shader = null
        }
        scratch.layerAlphaPaint.xfermode = null
        scratch.layerAlphaPaint.shader = null
        scratch.corePaint.xfermode = null
        scratch.corePaint.shader = null
        scratch.haloPaint.xfermode = null
        scratch.haloPaint.shader = null

        // Single tap stamp
        if (points.size == 1) {
            val p = points[0]
            val rad = max(1.2f, (baseWidth * p.pressure) * 0.5f)
            when (engine) {
                KritaBrushEngineKind.PIXEL_ROUND_SIZE, KritaBrushEngineKind.INK_GPEN -> {
                    canvas.drawCircle(p.x, p.y, rad, fillPaint)
                }
                KritaBrushEngineKind.PIXEL_OPACITY -> {
                    val softMask = resolveSoftMaskBitmap(params.hardness)
                    val bmpPaint = scratch.layerAlphaPaint
                    bmpPaint.alpha = (effectiveOrigAlpha * 0.85f).roundToInt().coerceIn(1, 255)
                    bmpPaint.colorFilter = colorFilterOverride ?: resolveTintFilter(rgb)
                    scratch.rectF.set(p.x - rad * 1.15f, p.y - rad * 1.15f, p.x + rad * 1.15f, p.y + rad * 1.15f)
                    canvas.drawBitmap(softMask, null, scratch.rectF, bmpPaint)
                    bmpPaint.colorFilter = null
                }
                KritaBrushEngineKind.BLENDER_WET_SOFT -> {
                    val wetMask = resolveSoftMaskBitmap(0.24f)
                    val bmpPaint = scratch.layerAlphaPaint
                    bmpPaint.alpha = (effectiveOrigAlpha * 0.62f).roundToInt().coerceIn(1, 255)
                    bmpPaint.colorFilter = colorFilterOverride ?: resolveTintFilter(rgb)
                    val outerR = rad * 1.38f
                    scratch.rectF.set(p.x - outerR, p.y - outerR, p.x + outerR, p.y + outerR)
                    canvas.drawBitmap(wetMask, null, scratch.rectF, bmpPaint)
                    bmpPaint.colorFilter = null
                    paint.alpha = (effectiveOrigAlpha * 0.22f).roundToInt().coerceIn(1, 255)
                    paint.strokeWidth = max(1f, rad * 0.14f)
                    canvas.drawCircle(p.x, p.y, rad * 1.05f, paint)
                }
                KritaBrushEngineKind.CHALK_GRAINY -> {
                    val grains = (14 * densityMultiplier).toInt().coerceIn(6, 18)
                    val chalkMask = resolveSoftMaskBitmap(0.55f)
                    val bmpPaint = scratch.layerAlphaPaint
                    bmpPaint.alpha = (effectiveOrigAlpha * 0.45f).roundToInt().coerceIn(1, 255)
                    bmpPaint.colorFilter = colorFilterOverride ?: resolveTintFilter(rgb)
                    scratch.rectF.set(p.x - rad * 0.9f, p.y - rad * 0.9f, p.x + rad * 0.9f, p.y + rad * 0.9f)
                    canvas.drawBitmap(chalkMask, null, scratch.rectF, bmpPaint)
                    bmpPaint.colorFilter = null
                    for (s in 0 until grains) {
                        val lutIdx = (fastHashNoise(p.x, p.y, s * 11) * LUT_SIZE).toInt() and LUT_MASK
                        val dist = rad * (0.12f + 0.92f * sqrt(fastHashNoise(p.x, p.y, s + 29)))
                        val gx = p.x + COS_LUT[lutIdx] * dist
                        val gy = p.y + SIN_LUT[lutIdx] * dist
                        val cr = max(0.8f, rad * (0.14f + 0.16f * fastHashNoise(gx, gy, s)))
                        fillPaint.alpha = (effectiveOrigAlpha * (0.35f + 0.50f * fastHashNoise(gx, gy, s + 7))).roundToInt().coerceIn(1, 255)
                        canvas.drawCircle(gx, gy, cr, fillPaint)
                    }
                }
                KritaBrushEngineKind.PENCIL_GRAPHITE, KritaBrushEngineKind.INK_ROUGH,
                KritaBrushEngineKind.CHARCOAL_SOFT -> {
                    fillPaint.alpha = (effectiveOrigAlpha * 0.58f).roundToInt().coerceIn(1, 255)
                    canvas.drawCircle(p.x, p.y, rad * 0.85f, fillPaint)
                    val specks = 12
                    val buf = scratch.ensureCapacity(specks * 2)
                    for (s in 0 until specks) {
                        val lutIdx = (fastHashNoise(p.x, p.y, s) * LUT_SIZE).toInt() and LUT_MASK
                        val dist = rad * (0.15f + 0.85f * fastHashNoise(p.x, p.y, s + 20))
                        buf[s * 2] = p.x + COS_LUT[lutIdx] * dist
                        buf[s * 2 + 1] = p.y + SIN_LUT[lutIdx] * dist
                    }
                    ptPaint.alpha = (effectiveOrigAlpha * 0.82f).roundToInt().coerceIn(1, 255)
                    ptPaint.strokeWidth = if (engine == KritaBrushEngineKind.CHARCOAL_SOFT) 2.6f else 1.8f
                    canvas.drawPoints(buf, 0, specks * 2, ptPaint)
                }
                KritaBrushEngineKind.MARKER_CHISEL -> {
                    canvas.save()
                    canvas.translate(p.x, p.y)
                    canvas.rotate(42f)
                    fillPaint.alpha = (effectiveOrigAlpha * 0.65f).roundToInt().coerceIn(1, 255)
                    canvas.drawRoundRect(-rad * 1.30f, -rad * 0.40f, rad * 1.30f, rad * 0.40f, rad * 0.18f, rad * 0.18f, fillPaint)
                    canvas.restore()
                }
                KritaBrushEngineKind.AIRBRUSH_SOFT -> {
                    val softMask = resolveSoftMaskBitmap(0.14f)
                    val bmpPaint = scratch.layerAlphaPaint
                    bmpPaint.alpha = (effectiveOrigAlpha * 0.52f).roundToInt().coerceIn(1, 255)
                    bmpPaint.colorFilter = colorFilterOverride ?: resolveTintFilter(rgb)
                    val sprayRad = rad * 1.75f
                    scratch.rectF.set(p.x - sprayRad, p.y - sprayRad, p.x + sprayRad, p.y + sprayRad)
                    canvas.drawBitmap(softMask, null, scratch.rectF, bmpPaint)
                    bmpPaint.colorFilter = null
                    val count = (14 * densityMultiplier).toInt().coerceIn(5, 16)
                    val buf = scratch.ensureCapacity(count * 2)
                    for (s in 0 until count) {
                        val lutIdx = (fastHashNoise(p.x, p.y, s) * LUT_SIZE).toInt() and LUT_MASK
                        val dist = sprayRad * 0.88f * sqrt(fastHashNoise(p.x, p.y, s + 30))
                        buf[s * 2] = p.x + COS_LUT[lutIdx] * dist
                        buf[s * 2 + 1] = p.y + SIN_LUT[lutIdx] * dist
                    }
                    ptPaint.alpha = (effectiveOrigAlpha * 0.20f).roundToInt().coerceIn(1, 90)
                    ptPaint.strokeWidth = 1.5f
                    canvas.drawPoints(buf, 0, count * 2, ptPaint)
                }
                KritaBrushEngineKind.BRISTLE_DRY -> {
                    val bCount = params.bristleCount.coerceIn(5, 9)
                    val denom = max(1, bCount - 1).toFloat()
                    for (k in 0 until bCount) {
                        val frac = (k / denom) - 0.5f
                        val offX = frac * rad * 1.45f
                        val offY = (fastHashNoise(p.x, p.y, k * 7) - 0.5f) * rad * 0.45f
                        val rScale = (1f - abs(frac) * 0.7f) * 0.24f
                        fillPaint.alpha = (effectiveOrigAlpha * (0.90f - abs(frac) * 0.45f)).roundToInt().coerceIn(1, 255)
                        canvas.drawCircle(p.x + offX, p.y + offY, max(0.9f, rad * rScale), fillPaint)
                    }
                }
                KritaBrushEngineKind.BRISTLE_GLAZE -> {
                    fillPaint.alpha = (effectiveOrigAlpha * 0.78f).roundToInt().coerceIn(1, 255)
                    canvas.save()
                    canvas.translate(p.x, p.y)
                    canvas.rotate(24f)
                    canvas.drawRoundRect(-rad * 1.15f, -rad * 0.45f, rad * 1.15f, rad * 0.45f, rad * 0.22f, rad * 0.22f, fillPaint)
                    canvas.restore()
                }
            }
            return
        }

        // Multi-point smoothed Bezier curve rendering (anti-aliased silky strokes identical across Host & Collaborators)
        val smCount = smoothPointsQuadratic(points, scratch, maxSubdivisionsPerSeg = 6)
        val sm = scratch.smoothXYZ

        when (engine) {
            KritaBrushEngineKind.PIXEL_ROUND_SIZE -> { // Krita Basic-5 Size
                val softnessRatio = (1f - params.hardness).coerceIn(0f, 0.95f)
                val coreAlpha = effectiveOrigAlpha
                if (softnessRatio > 0.15f) {
                    val haloPaint = scratch.haloPaint.apply {
                        color = effColor
                        alpha = (effectiveOrigAlpha * 0.28f * softnessRatio).toInt().coerceIn(4, 255)
                        colorFilter = colorFilterOverride
                    }
                    for (i in 1 until smCount) {
                        val b0 = (i - 1) * 3; val b1 = i * 3
                        val avgPress = ((sm[b0 + 2] + sm[b1 + 2]) * 0.5f).coerceIn(0.15f, 1.05f)
                        haloPaint.strokeWidth = max(1.4f, baseWidth * avgPress * (1f + softnessRatio * 0.45f))
                        canvas.drawLine(sm[b0], sm[b0 + 1], sm[b1], sm[b1 + 1], haloPaint)
                    }
                }
                paint.alpha = coreAlpha
                for (i in 1 until smCount) {
                    val b0 = (i - 1) * 3
                    val b1 = i * 3
                    val avgPress = ((sm[b0 + 2] + sm[b1 + 2]) * 0.5f).coerceIn(0.15f, 1.05f)
                    val prog = i.toFloat() / max(1, smCount - 1)
                    val startTaper = if (params.taperStrength > 0.05f && prog < 0.10f) {
                        (1f - (1f - prog / 0.10f) * 0.65f * params.taperStrength).coerceIn(0.25f, 1f)
                    } else 1f
                    val endTaper = if (params.taperStrength > 0.05f && prog > 0.90f) {
                        (1f - ((prog - 0.90f) / 0.10f) * 0.65f * params.taperStrength).coerceIn(0.25f, 1f)
                    } else 1f
                    paint.strokeWidth = max(0.9f, baseWidth * avgPress * startTaper * endTaper)
                    canvas.drawLine(sm[b0], sm[b0 + 1], sm[b1], sm[b1 + 1], paint)
                }
            }

            KritaBrushEngineKind.PIXEL_OPACITY -> { // Krita Basic-2 Opacity
                val corePaint = scratch.corePaint.apply {
                    color = effColor
                    colorFilter = colorFilterOverride
                }
                for (i in 1 until smCount) {
                    val b0 = (i - 1) * 3
                    val b1 = i * 3
                    val avgPress = ((sm[b0 + 2] + sm[b1 + 2]) * 0.5f).coerceIn(0.15f, 1.05f)
                    corePaint.alpha = (effectiveOrigAlpha * (0.28f + 0.72f * avgPress * params.hardness)).roundToInt().coerceIn(1, 255)
                    corePaint.strokeWidth = max(1.2f, baseWidth * (0.72f + 0.28f * avgPress))
                    canvas.drawLine(sm[b0], sm[b0 + 1], sm[b1], sm[b1 + 1], corePaint)
                }
            }

            KritaBrushEngineKind.INK_GPEN -> { // Krita Ink-3 G-Pen (Silky comic/anime calligraphy)
                paint.alpha = effectiveOrigAlpha
                val taperMult = params.taperStrength.coerceIn(0.05f, 1.0f)
                for (i in 1 until smCount) {
                    val b0 = (i - 1) * 3
                    val b1 = i * 3
                    val avgPress = ((sm[b0 + 2] + sm[b1 + 2]) * 0.5f).coerceIn(0.12f, 1.05f)
                    val progress = i.toFloat() / max(1, smCount - 1)
                    var taper = 1.0f
                    if (progress < 0.09f) {
                        val rawT = (progress / 0.09f).coerceIn(0.15f, 1f)
                        taper = 1f - (1f - rawT) * taperMult
                    }
                    if (progress > 0.88f) {
                        val rawT = ((1f - progress) / 0.12f).coerceIn(0.12f, 1f)
                        taper = min(taper, 1f - (1f - rawT) * taperMult)
                    }
                    val pressCurve = avgPress * sqrt(avgPress.coerceAtLeast(0.01f))
                    paint.strokeWidth = max(0.75f, baseWidth * pressCurve * 1.05f * taper)
                    canvas.drawLine(sm[b0], sm[b0 + 1], sm[b1], sm[b1 + 1], paint)
                }
            }

            KritaBrushEngineKind.INK_ROUGH -> { // Krita Ink-4 Pen Rough
                paint.alpha = effectiveOrigAlpha
                var ptCount = 0
                val stepDiv = 2.8f
                for (i in 1 until smCount) {
                    val b0 = (i - 1) * 3
                    val b1 = i * 3
                    val x0 = sm[b0]; val y0 = sm[b0 + 1]
                    val x1 = sm[b1]; val y1 = sm[b1 + 1]
                    val avgPress = ((sm[b0 + 2] + sm[b1 + 2]) * 0.5f).coerceIn(0.15f, 1.05f)
                    val w = max(1.1f, baseWidth * avgPress)
                    paint.strokeWidth = w * 0.88f
                    canvas.drawLine(x0, y0, x1, y1, paint)

                    val dx = x1 - x0; val dy = y1 - y0
                    val dist = sqrt(dx * dx + dy * dy)
                    val steps = max(1, (dist / stepDiv).toInt()).coerceAtMost(10)
                    val invDist = if (dist > 0.001f) 1f / dist else 0f
                    val nx = -dy * invDist; val ny = dx * invDist
                    val buf = scratch.ensureCapacity((ptCount + steps + 1) * 2)
                    val invS = 1f / steps
                    for (s in 0..steps) {
                        val t = s * invS
                        val cx = x0 + dx * t; val cy = y0 + dy * t
                        val jitter = (fastHashNoise(cx, cy, s * 13) - 0.5f) * w * 0.92f
                        buf[ptCount * 2] = cx + nx * jitter
                        buf[ptCount * 2 + 1] = cy + ny * jitter
                        ptCount++
                    }
                }
                if (ptCount > 0) {
                    ptPaint.alpha = (effectiveOrigAlpha * 0.82f).roundToInt().coerceIn(1, 255)
                    ptPaint.strokeWidth = max(1.4f, baseWidth * 0.25f)
                    canvas.drawPoints(scratch.ptsBuffer, 0, ptCount * 2, ptPaint)
                }
            }

            KritaBrushEngineKind.PENCIL_GRAPHITE -> { // Krita Pencil-2B
                paint.alpha = (effectiveOrigAlpha * 0.65f).roundToInt().coerceIn(1, 255)
                var pointCount = 0
                val stepDiv = if (densityMultiplier < 0.75f) 4.0f else 2.8f
                for (i in 1 until smCount) {
                    val b0 = (i - 1) * 3
                    val b1 = i * 3
                    val x0 = sm[b0]; val y0 = sm[b0 + 1]
                    val x1 = sm[b1]; val y1 = sm[b1 + 1]
                    val avgPress = ((sm[b0 + 2] + sm[b1 + 2]) * 0.5f).coerceIn(0.15f, 1.05f)
                    val w = max(1.0f, baseWidth * 0.85f * avgPress)
                    paint.strokeWidth = w * 0.68f
                    canvas.drawLine(x0, y0, x1, y1, paint)

                    val dx = x1 - x0; val dy = y1 - y0
                    val dist = sqrt(dx * dx + dy * dy)
                    val steps = max(1, (dist / stepDiv).toInt()).coerceAtMost(12)
                    val invDist = if (dist > 0.001f) 1f / dist else 0f
                    val normalX = -dy * invDist; val normalY = dx * invDist
                    val buf = scratch.ensureCapacity((pointCount + steps + 1) * 2)
                    val invSteps = 1f / steps
                    for (s in 0..steps) {
                        val t = s * invSteps
                        val cx = x0 + dx * t; val cy = y0 + dy * t
                        val seed = cx.toInt() * 10 + cy.toInt() * 5 + s
                        val noiseOffset = (fastHashNoise(cx, cy, seed) - 0.5f) * w * 1.15f
                        buf[pointCount * 2] = cx + normalX * noiseOffset
                        buf[pointCount * 2 + 1] = cy + normalY * noiseOffset
                        pointCount++
                    }
                }
                if (pointCount > 0) {
                    ptPaint.alpha = (effectiveOrigAlpha * 0.68f).roundToInt().coerceIn(1, 255)
                    ptPaint.strokeWidth = 2.0f
                    canvas.drawPoints(scratch.ptsBuffer, 0, pointCount * 2, ptPaint)
                }
            }

            KritaBrushEngineKind.CHARCOAL_SOFT -> { // Krita Charcoal Rock Soft
                paint.alpha = (effectiveOrigAlpha * 0.55f).roundToInt().coerceIn(1, 255)
                var ptCount = 0
                val stepDiv = if (densityMultiplier < 0.75f) 3.4f else 2.2f
                for (i in 1 until smCount) {
                    val b0 = (i - 1) * 3; val b1 = i * 3
                    val x0 = sm[b0]; val y0 = sm[b0 + 1]
                    val x1 = sm[b1]; val y1 = sm[b1 + 1]
                    val avgPress = ((sm[b0 + 2] + sm[b1 + 2]) * 0.5f).coerceIn(0.2f, 1.05f)
                    val w = max(1.8f, baseWidth * avgPress)
                    paint.strokeWidth = w * 0.62f
                    canvas.drawLine(x0, y0, x1, y1, paint)

                    val dx = x1 - x0; val dy = y1 - y0
                    val dist = sqrt(dx * dx + dy * dy)
                    val steps = max(1, (dist / stepDiv).toInt()).coerceAtMost(12)
                    val invDist = if (dist > 0.001f) 1f / dist else 0f
                    val nx = -dy * invDist; val ny = dx * invDist
                    val specks = (5 * densityMultiplier).toInt().coerceIn(2, 6)
                    val buf = scratch.ensureCapacity((ptCount + (steps + 1) * specks) * 2)
                    val invS = 1f / steps
                    for (s in 0..steps) {
                        val t = s * invS
                        val cx = x0 + dx * t; val cy = y0 + dy * t
                        for (k in 0 until specks) {
                            val j = (fastHashNoise(cx, cy, s * 17 + k) - 0.5f) * w * 1.25f
                            val f = (fastHashNoise(cx, cy, s * 31 + k) - 0.5f) * 2.5f
                            buf[ptCount * 2] = cx + nx * j + f
                            buf[ptCount * 2 + 1] = cy + ny * j + f
                            ptCount++
                        }
                    }
                }
                if (ptCount > 0) {
                    ptPaint.alpha = (effectiveOrigAlpha * 0.78f).roundToInt().coerceIn(1, 255)
                    ptPaint.strokeWidth = 2.6f
                    canvas.drawPoints(scratch.ptsBuffer, 0, ptCount * 2, ptPaint)
                }
            }

            KritaBrushEngineKind.MARKER_CHISEL -> { // Krita Marker Chisel (seam-free translucent saveLayer)
                val saveId = if (alreadyIsolated) {
                    -1
                } else {
                    var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
                    var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
                    for (i in 0 until smCount) {
                        val sx = sm[i * 3]; val sy = sm[i * 3 + 1]
                        if (sx < minX) minX = sx; if (sx > maxX) maxX = sx
                        if (sy < minY) minY = sy; if (sy > maxY) maxY = sy
                    }
                    val pad = baseWidth * 1.25f + 4f
                    val lL = minX - pad; val lT = minY - pad; val lR = maxX + pad; val lB = maxY + pad
                    if (!lL.isFinite() || !lT.isFinite() || !lR.isFinite() || !lB.isFinite() || lR <= lL || lB <= lT) return
                    val layerPaint = scratch.innerLayerSavePaint
                    layerPaint.alpha = (effectiveOrigAlpha * 0.82f).roundToInt().coerceIn(1, 255)
                    layerPaint.colorFilter = null
                    layerPaint.xfermode = null
                    canvas.saveLayer(lL, lT, lR, lB, layerPaint)
                }
                try {
                    fillPaint.color = (0xFF shl 24) or rgb
                    fillPaint.alpha = 255
                    val quadPath = scratch.path
                    for (i in 1 until smCount) {
                        val b0 = (i - 1) * 3; val b1 = i * 3
                        val avgPress = ((sm[b0 + 2] + sm[b1 + 2]) * 0.5f).coerceIn(0.25f, 1.05f)
                        val halfW = max(1.8f, baseWidth * 0.70f * avgPress)
                        val offX = COS_45 * halfW
                        val offY = SIN_45 * halfW
                        quadPath.reset()
                        quadPath.moveTo(sm[b0] - offX, sm[b0 + 1] - offY)
                        quadPath.lineTo(sm[b0] + offX, sm[b0 + 1] + offY)
                        quadPath.lineTo(sm[b1] + offX, sm[b1 + 1] + offY)
                        quadPath.lineTo(sm[b1] - offX, sm[b1 + 1] - offY)
                        quadPath.close()
                        canvas.drawPath(quadPath, fillPaint)
                        canvas.drawLine(sm[b0] - offX * 0.85f, sm[b0 + 1] - offY * 0.85f, sm[b0] + offX * 0.85f, sm[b0 + 1] + offY * 0.85f, paint.apply { alpha = 255; strokeWidth = max(1.5f, halfW * 0.32f) })
                    }
                } finally {
                    if (saveId != -1) {
                        canvas.restoreToCount(saveId)
                    }
                }
            }

            KritaBrushEngineKind.BRISTLE_DRY -> { // Overhauled Organic Split Dry Bristles
                val numBristles = params.bristleCount.coerceIn(5, 9)
                val bristlePaints = scratch.bristlePaints
                val denom = max(1, numBristles - 1).toFloat()
                for (k in 0 until numBristles) {
                    val frac = (k / denom) - 0.5f
                    val centerBias = (1f - abs(frac) * 1.15f).coerceIn(0.32f, 1.0f)
                    val bAlpha = (effectiveOrigAlpha * centerBias * (0.94f - params.grainAmount * 0.16f)).roundToInt().coerceIn(1, 255)
                    bristlePaints[k].color = (bAlpha shl 24) or rgb
                    bristlePaints[k].colorFilter = colorFilterOverride
                }
                var distAccum = 0f
                for (i in 1 until smCount) {
                    val b0 = (i - 1) * 3; val b1 = i * 3
                    val x0 = sm[b0]; val y0 = sm[b0 + 1]
                    val x1 = sm[b1]; val y1 = sm[b1 + 1]
                    val avgPress = ((sm[b0 + 2] + sm[b1 + 2]) * 0.5f).coerceIn(0.22f, 1.05f)
                    val dx = x1 - x0; val dy = y1 - y0
                    val dist = sqrt(dx * dx + dy * dy)
                    val invDist = if (dist > 0.001f) 1f / dist else 0f
                    val normX = -dy * invDist; val normY = dx * invDist
                    val prog = i.toFloat() / max(1, smCount - 1)
                    val endTaper = if (prog > 0.85f) (1f - ((prog - 0.85f) / 0.15f) * 0.65f * params.taperStrength) else 1f
                    val totalSpread = baseWidth * (0.68f + params.spacing * 0.35f) * avgPress * endTaper
                    val baseFilament = max(0.85f, (totalSpread / numBristles) * 0.92f)
                    for (b in 0 until numBristles) {
                        val frac = (b / denom) - 0.5f
                        val toothDrop = fastHashNoise((x0 + distAccum) * 0.45f, y0 * 0.45f, b * 19 + i)
                        if (abs(frac) > 0.25f && toothDrop < params.grainAmount * 0.42f) continue
                        val wave0 = (COS_LUT[((i * 19 + b * 73) and LUT_MASK)] - 0.5f) * totalSpread * 0.08f
                        val wave1 = (COS_LUT[(((i + 1) * 19 + b * 73) and LUT_MASK)] - 0.5f) * totalSpread * 0.08f
                        val off0 = frac * totalSpread + wave0
                        val off1 = frac * totalSpread + wave1
                        val thickBias = (1.18f - abs(frac) * 0.72f).coerceIn(0.45f, 1.25f)
                        val bp = bristlePaints[b]
                        bp.strokeWidth = max(0.65f, baseFilament * thickBias)
                        canvas.drawLine(
                            x0 + normX * off0, y0 + normY * off0,
                            x1 + normX * off1, y1 + normY * off1, bp
                        )
                    }
                    distAccum += dist
                }
            }

            KritaBrushEngineKind.BRISTLE_GLAZE -> { // Overhauled Painterly Flat Glaze (seam-free + bristle grooves)
                val saveId = if (alreadyIsolated) {
                    -1
                } else {
                    var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
                    var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
                    for (i in 0 until smCount) {
                        val sx = sm[i * 3]; val sy = sm[i * 3 + 1]
                        if (sx < minX) minX = sx; if (sx > maxX) maxX = sx
                        if (sy < minY) minY = sy; if (sy > maxY) maxY = sy
                    }
                    val pad = baseWidth * 1.1f + 4f
                    val lL = minX - pad; val lT = minY - pad; val lR = maxX + pad; val lB = maxY + pad
                    if (!lL.isFinite() || !lT.isFinite() || !lR.isFinite() || !lB.isFinite() || lR <= lL || lB <= lT) return
                    val layerPaint = scratch.innerLayerSavePaint
                    layerPaint.alpha = (effectiveOrigAlpha * 0.88f).roundToInt().coerceIn(1, 255)
                    layerPaint.colorFilter = null
                    layerPaint.xfermode = null
                    canvas.saveLayer(lL, lT, lR, lB, layerPaint)
                }
                try {
                    fillPaint.color = (0xFF shl 24) or rgb
                    fillPaint.alpha = 255
                    val groovePaint = scratch.corePaint.apply {
                        color = (0xC0 shl 24) or rgb
                        colorFilter = colorFilterOverride
                    }
                    val flatQuad = scratch.path
                    for (i in 1 until smCount) {
                        val b0 = (i - 1) * 3; val b1 = i * 3
                        val x0 = sm[b0]; val y0 = sm[b0 + 1]
                        val x1 = sm[b1]; val y1 = sm[b1 + 1]
                        val avgPress = ((sm[b0 + 2] + sm[b1 + 2]) * 0.5f).coerceIn(0.22f, 1.05f)
                        val dx = x1 - x0; val dy = y1 - y0
                        val dist = sqrt(dx * dx + dy * dy)
                        val invDist = if (dist > 0.001f) 1f / dist else 0f
                        val normX = -dy * invDist; val normY = dx * invDist
                        val halfW = max(1.6f, baseWidth * 0.54f * avgPress)
                        val offX = normX * halfW; val offY = normY * halfW
                        flatQuad.reset()
                        flatQuad.moveTo(x0 - offX, y0 - offY)
                        flatQuad.lineTo(x0 + offX, y0 + offY)
                        flatQuad.lineTo(x1 + offX, y1 + offY)
                        flatQuad.lineTo(x1 - offX, y1 - offY)
                        flatQuad.close()
                        canvas.drawPath(flatQuad, fillPaint)
                        // Subtle painterly ridge filaments along outer brush edges
                        groovePaint.strokeWidth = max(1.1f, halfW * 0.28f)
                        canvas.drawLine(x0 - offX * 0.78f, y0 - offY * 0.78f, x1 - offX * 0.78f, y1 - offY * 0.78f, groovePaint)
                        canvas.drawLine(x0 + offX * 0.78f, y0 + offY * 0.78f, x1 + offX * 0.78f, y1 + offY * 0.78f, groovePaint)
                    }
                } finally {
                    if (saveId != -1) {
                        canvas.restoreToCount(saveId)
                    }
                }
            }

            KritaBrushEngineKind.CHALK_GRAINY -> { // Overhauled Textured Pastel / Chalk Grainy
                val chalkMask = resolveSoftMaskBitmap(0.58f)
                val bmpPaint = scratch.layerAlphaPaint
                bmpPaint.colorFilter = colorFilterOverride ?: resolveTintFilter(rgb)
                bmpPaint.xfermode = null
                val grainDensity = params.grainAmount.coerceIn(0.35f, 1.0f)
                val stepDist = max(1.8f, baseWidth * 0.20f)
                var accum = stepDist
                for (i in 1 until smCount) {
                    val b0 = (i - 1) * 3; val b1 = i * 3
                    val x0 = sm[b0]; val y0 = sm[b0 + 1]; val p0 = sm[b0 + 2]
                    val x1 = sm[b1]; val y1 = sm[b1 + 1]; val p1 = sm[b1 + 2]
                    val dx = x1 - x0; val dy = y1 - y0
                    val dist = sqrt(dx * dx + dy * dy)
                    if (dist < 0.01f) continue
                    val invDist = 1f / dist
                    val normX = -dy * invDist; val normY = dx * invDist
                    var walked = 0f
                    while (walked < dist) {
                        val needed = stepDist - accum
                        if (walked + needed <= dist) {
                            walked += needed
                            val t = (walked * invDist).coerceIn(0f, 1f)
                            val cx = x0 + dx * t; val cy = y0 + dy * t
                            val press = (p0 + (p1 - p0) * t).coerceIn(0.20f, 1.05f)
                            val halfW = max(1.6f, baseWidth * 0.56f * press)
                            // Soft chalk undertone stamp
                            val baseNoise = fastHashNoise(cx, cy, i * 13)
                            if (baseNoise > 0.18f * grainDensity) {
                                bmpPaint.alpha = (effectiveOrigAlpha * 0.24f * (0.6f + 0.4f * baseNoise)).roundToInt().coerceIn(1, 220)
                                scratch.rectF.set(cx - halfW * 1.05f, cy - halfW * 1.05f, cx + halfW * 1.05f, cy + halfW * 1.05f)
                                canvas.drawBitmap(chalkMask, null, scratch.rectF, bmpPaint)
                            }
                            // Paper-tooth chalk grains scattered across normal & tangent
                            val crumbs = ((4 + baseWidth * 0.35f) * densityMultiplier).toInt().coerceIn(3, 12)
                            for (k in 0 until crumbs) {
                                val tooth = fastHashNoise(cx * 0.7f, cy * 0.7f, k * 23 + i * 7)
                                if (tooth < grainDensity * 0.28f) continue
                                val nOff = (fastHashNoise(cx, cy, k * 17 + 3) - 0.5f) * halfW * 2.1f
                                val tOff = (fastHashNoise(cy, cx, k * 31 + 9) - 0.5f) * halfW * 1.1f
                                val gx = cx + normX * nOff + (dx * invDist) * tOff
                                val gy = cy + normY * nOff + (dy * invDist) * tOff
                                val cr = max(0.7f, halfW * (0.12f + 0.16f * tooth))
                                fillPaint.alpha = (effectiveOrigAlpha * (0.28f + 0.58f * tooth)).roundToInt().coerceIn(1, 255)
                                canvas.drawCircle(gx, gy, cr, fillPaint)
                            }
                            accum = 0f
                        } else {
                            accum += (dist - walked)
                            walked = dist
                        }
                    }
                }
                bmpPaint.colorFilter = null
            }

            KritaBrushEngineKind.AIRBRUSH_SOFT -> { // Overhauled Velvety Gaussian Studio Airbrush
                val softMask = resolveSoftMaskBitmap(params.hardness.coerceAtMost(0.20f))
                val bmpPaint = scratch.layerAlphaPaint
                bmpPaint.colorFilter = colorFilterOverride ?: resolveTintFilter(rgb)
                bmpPaint.xfermode = null
                val dabGain = if (alreadyIsolated) 0.42f else 0.28f
                val dabAlpha = (effectiveOrigAlpha * dabGain).roundToInt().coerceIn(2, 165)
                val mistAlpha = (effectiveOrigAlpha * (if (alreadyIsolated) 0.20f else 0.14f)).roundToInt().coerceIn(2, 72)
                val stepDist = max(1.4f, baseWidth * 0.16f)
                var accum = stepDist
                var ptCount = 0
                val mistPerStep = (4 * densityMultiplier).toInt().coerceIn(1, 5)
                for (i in 1 until smCount) {
                    val b0 = (i - 1) * 3; val b1 = i * 3
                    val x0 = sm[b0]; val y0 = sm[b0 + 1]; val p0 = sm[b0 + 2]
                    val x1 = sm[b1]; val y1 = sm[b1 + 1]; val p1 = sm[b1 + 2]
                    val dx = x1 - x0; val dy = y1 - y0
                    val dist = sqrt(dx * dx + dy * dy)
                    if (dist < 0.01f) continue
                    val invDist = 1f / dist
                    var walked = 0f
                    while (walked < dist) {
                        val needed = stepDist - accum
                        if (walked + needed <= dist) {
                            walked += needed
                            val t = (walked * invDist).coerceIn(0f, 1f)
                            val cx = x0 + dx * t; val cy = y0 + dy * t
                            val press = (p0 + (p1 - p0) * t).coerceIn(0.18f, 1.05f)
                            val sprayRad = max(3.5f, baseWidth * 0.92f * press)
                            bmpPaint.alpha = (dabAlpha * (0.45f + 0.55f * press)).roundToInt().coerceIn(2, 190)
                            scratch.rectF.set(cx - sprayRad, cy - sprayRad, cx + sprayRad, cy + sprayRad)
                            canvas.drawBitmap(softMask, null, scratch.rectF, bmpPaint)
                            // Ultra-subtle outer mist specks
                            val buf = scratch.ensureCapacity((ptCount + mistPerStep) * 2)
                            for (d in 0 until mistPerStep) {
                                val lutIdx = (fastHashNoise(cx, cy, i * 19 + d) * LUT_SIZE).toInt() and LUT_MASK
                                val r = sprayRad * (0.45f + 0.65f * sqrt(fastHashNoise(cy, cx, i * 23 + d)))
                                buf[ptCount * 2] = cx + COS_LUT[lutIdx] * r
                                buf[ptCount * 2 + 1] = cy + SIN_LUT[lutIdx] * r
                                ptCount++
                            }
                            accum = 0f
                        } else {
                            accum += (dist - walked)
                            walked = dist
                        }
                    }
                }
                bmpPaint.colorFilter = null
                if (ptCount > 0) {
                    ptPaint.alpha = mistAlpha
                    ptPaint.strokeWidth = max(1.0f, baseWidth * 0.06f)
                    canvas.drawPoints(scratch.ptsBuffer, 0, ptCount * 2, ptPaint)
                }
            }

            KritaBrushEngineKind.BLENDER_WET_SOFT -> { // Overhauled Wet Watercolor / Soft Smudge Wash
                val wetMask = resolveSoftMaskBitmap(0.26f)
                val bmpPaint = scratch.layerAlphaPaint
                bmpPaint.colorFilter = colorFilterOverride ?: resolveTintFilter(rgb)
                bmpPaint.xfermode = null
                val stepDist = max(1.5f, baseWidth * 0.20f)
                val dabAlpha = (effectiveOrigAlpha * (if (alreadyIsolated) 0.52f else 0.38f)).roundToInt().coerceIn(2, 205)
                var accum = stepDist
                for (i in 1 until smCount) {
                    val b0 = (i - 1) * 3; val b1 = i * 3
                    val x0 = sm[b0]; val y0 = sm[b0 + 1]; val p0 = sm[b0 + 2]
                    val x1 = sm[b1]; val y1 = sm[b1 + 1]; val p1 = sm[b1 + 2]
                    val dx = x1 - x0; val dy = y1 - y0
                    val dist = sqrt(dx * dx + dy * dy)
                    if (dist < 0.01f) continue
                    val invDist = 1f / dist
                    var walked = 0f
                    while (walked < dist) {
                        val needed = stepDist - accum
                        if (walked + needed <= dist) {
                            walked += needed
                            val t = (walked * invDist).coerceIn(0f, 1f)
                            val cx = x0 + dx * t; val cy = y0 + dy * t
                            val press = (p0 + (p1 - p0) * t).coerceIn(0.20f, 1.05f)
                            val rad = max(2.0f, baseWidth * 0.72f * press)
                            bmpPaint.alpha = (dabAlpha * (0.55f + 0.45f * press)).roundToInt().coerceIn(1, 175)
                            scratch.rectF.set(cx - rad * 1.18f, cy - rad * 1.18f, cx + rad * 1.18f, cy + rad * 1.18f)
                            canvas.drawBitmap(wetMask, null, scratch.rectF, bmpPaint)
                            accum = 0f
                        } else {
                            accum += (dist - walked)
                            walked = dist
                        }
                    }
                }
                bmpPaint.colorFilter = null
                // Delicate translucent watercolor core glide
                val corePaint = scratch.corePaint.apply {
                    color = effColor
                    alpha = (effectiveOrigAlpha * 0.24f).roundToInt().coerceIn(1, 96)
                    colorFilter = colorFilterOverride
                }
                for (i in 1 until smCount) {
                    val b0 = (i - 1) * 3; val b1 = i * 3
                    val avgPress = ((sm[b0 + 2] + sm[b1 + 2]) * 0.5f).coerceIn(0.2f, 1.05f)
                    corePaint.strokeWidth = max(1.2f, baseWidth * 0.62f * avgPress)
                    canvas.drawLine(sm[b0], sm[b0 + 1], sm[b1], sm[b1 + 1], corePaint)
                }
            }
        }
    }

    /**
     * Generates a PorterDuff color filter for onion skinning (camada cebola).
     */
    fun createOnionSkinColorFilter(tintColorLong: Long): ColorFilter {
        return PorterDuffColorFilter(tintColorLong.toInt(), PorterDuff.Mode.SRC_IN)
    }

    /**
     * 4-way flood fill using zero-boxing PrimitiveIntQueue.
     */
    /**
     * Canonical RGBA8 flood fill using Rust (`canvas_tools::flood_fill_canonical_rgba8`) with
     * Kotlin scanline fallback. Works purely in memory with unpremultiplied/sRGB-consistent delta
     * (never reads fragile EGL/GLES framebuffers on Mali-G52 / Galaxy A06).
     */
    fun floodFill(
        bitmap: Bitmap,
        startX: Int,
        startY: Int,
        fillColor: Int,
        tolerance: Int = 10
    ): Boolean {
        val width = bitmap.width
        val height = bitmap.height
        if (startX !in 0 until width || startY !in 0 until height) return false

        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val isPremul = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) bitmap.isPremultiplied else false

        val filled = NativeRustBridge.floodFillCanonicalRgba8(
            targetArgb = pixels,
            width = width,
            height = height,
            seedX = startX,
            seedY = startY,
            fillArgb = fillColor,
            tolerance = tolerance,
            isPremultipliedInput = isPremul
        )
        if (!filled) return false
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        return true
    }

    private fun canonicalChannelVal(c: Int): Int {
        val a = (c ushr 24) and 0xFF
        if (a <= 0 || a == 255) return c
        val r = ((((c ushr 16) and 0xFF) * 255 + (a ushr 1)) / a).coerceIn(0, 255)
        val g = ((((c ushr 8) and 0xFF) * 255 + (a ushr 1)) / a).coerceIn(0, 255)
        val b = (((c and 0xFF) * 255 + (a ushr 1)) / a).coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun colorMatch(c1: Int, c2: Int, tolerance: Int): Boolean {
        if (c1 == c2) return true
        val n1 = canonicalChannelVal(c1)
        val n2 = canonicalChannelVal(c2)
        val a1 = (n1 ushr 24) and 0xFF
        val a2 = (n2 ushr 24) and 0xFF
        if (a1 <= 12 && a2 <= 12) return true
        if (tolerance == 0) return n1 == n2

        val r1 = (n1 ushr 16) and 0xFF
        val g1 = (n1 ushr 8) and 0xFF
        val b1 = n1 and 0xFF

        val r2 = (n2 ushr 16) and 0xFF
        val g2 = (n2 ushr 8) and 0xFF
        val b2 = n2 and 0xFF

        return abs(a1 - a2) <= tolerance + 32 &&
            abs(r1 - r2) <= tolerance &&
            abs(g1 - g2) <= tolerance &&
            abs(b1 - b2) <= tolerance
    }

    /**
     * Executes flood fill with zero-boxing PrimitiveIntQueue and returns horizontal stroke spans.
     * Supports optional [closeGapsPixels] morphological line closing so small gaps in line art don't leak.
     * When [selectionPoly] is provided, strictly confines flood fill inside the selection polygon.
     */
    fun createFloodFillSpans(
        bitmap: Bitmap,
        startX: Int,
        startY: Int,
        tolerance: Int = 20,
        selectionPoly: List<StrokePoint>? = null,
        isSelectionInverted: Boolean = false,
        expandPixels: Int = 0,
        closeGapsPixels: Int = 0
    ): List<StrokePoint> {
        val width = bitmap.width
        val height = bitmap.height
        if (startX !in 0 until width || startY !in 0 until height) return emptyList()
        val hasSelectionClip = selectionPoly != null && selectionPoly.size >= 3
        if (hasSelectionClip) {
            val inPoly = SelectionGeometryHelper.isPointInPolygon(startX.toFloat(), startY.toFloat(), selectionPoly!!)
            val allowed = if (isSelectionInverted) !inPoly else inPoly
            if (!allowed) return emptyList()
        }

        val targetColor = bitmap.getPixel(startX, startY)
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val gapRadius = closeGapsPixels.coerceIn(0, 6)
        val barrierMask: BooleanArray? = if (gapRadius > 0) {
            var cur = BooleanArray(width * height) { i -> !colorMatch(pixels[i], targetColor, tolerance) }
            var tmp = BooleanArray(width * height)
            repeat(gapRadius) {
                cur.copyInto(tmp)
                for (y in 0 until height) {
                    val row = y * width
                    val y0 = if (y > 0) y - 1 else 0
                    val y1 = if (y < height - 1) y + 1 else height - 1
                    for (x in 0 until width) {
                        val i = row + x
                        if (cur[i]) continue
                        val x0 = if (x > 0) x - 1 else 0
                        val x1 = if (x < width - 1) x + 1 else width - 1
                        var hit = false
                        var ny = y0
                        while (ny <= y1 && !hit) {
                            val nRow = ny * width
                            var nx = x0
                            while (nx <= x1) {
                                if (cur[nRow + nx]) {
                                    hit = true
                                    break
                                }
                                nx++
                            }
                            ny++
                        }
                        if (hit) tmp[i] = true
                    }
                }
                val swap = cur; cur = tmp; tmp = swap
            }
            repeat(gapRadius) {
                cur.copyInto(tmp)
                for (y in 0 until height) {
                    val row = y * width
                    val y0 = y - 1
                    val y1 = y + 1
                    for (x in 0 until width) {
                        val i = row + x
                        if (!cur[i]) continue
                        var open = false
                        var ny = y0
                        while (ny <= y1 && !open) {
                            if (ny < 0 || ny >= height) {
                                open = true
                                break
                            }
                            val nRow = ny * width
                            var nx = x - 1
                            val x1 = x + 1
                            while (nx <= x1) {
                                if (nx < 0 || nx >= width || !cur[nRow + nx]) {
                                    open = true
                                    break
                                }
                                nx++
                            }
                            ny++
                        }
                        if (open) tmp[i] = false
                    }
                }
                val swap = cur; cur = tmp; tmp = swap
            }
            cur[startY * width + startX] = false
            cur
        } else null

        val visited = BooleanArray(width * height)
        var filledMask = BooleanArray(width * height)
        val queue = PrimitiveIntQueue(4096)

        val startIdx = startY * width + startX
        visited[startIdx] = true
        queue.add(startX or (startY shl 16))
        var minY = startY
        var maxY = startY

        fun isInsideSelection(px: Int, py: Int): Boolean {
            if (!hasSelectionClip) return true
            val inPoly = SelectionGeometryHelper.isPointInPolygon(px.toFloat(), py.toFloat(), selectionPoly!!)
            return if (isSelectionInverted) !inPoly else inPoly
        }

        fun canVisitPixel(px: Int, py: Int, nIdx: Int): Boolean {
            if (visited[nIdx]) return false
            return isInsideSelection(px, py)
        }

        while (!queue.isEmpty) {
            val packed = queue.removeFirst()
            val x = packed and 0xFFFF
            val y = packed ushr 16
            val idx = y * width + x

            val isPassable = if (barrierMask != null) {
                !barrierMask[idx] && colorMatch(pixels[idx], targetColor, tolerance)
            } else {
                colorMatch(pixels[idx], targetColor, tolerance)
            }

            if (isPassable) {
                filledMask[idx] = true
                if (y < minY) minY = y
                if (y > maxY) maxY = y

                if (x > 0) {
                    val n = idx - 1
                    if (canVisitPixel(x - 1, y, n)) { visited[n] = true; queue.add((x - 1) or (y shl 16)) }
                }
                if (x < width - 1) {
                    val n = idx + 1
                    if (canVisitPixel(x + 1, y, n)) { visited[n] = true; queue.add((x + 1) or (y shl 16)) }
                }
                if (y > 0) {
                    val n = idx - width
                    if (canVisitPixel(x, y - 1, n)) { visited[n] = true; queue.add(x or ((y - 1) shl 16)) }
                }
                if (y < height - 1) {
                    val n = idx + width
                    if (canVisitPixel(x, y + 1, n)) { visited[n] = true; queue.add(x or ((y + 1) shl 16)) }
                }
            }
        }

        val clampedExpand = expandPixels.coerceIn(-8, 24)
        if (clampedExpand > 0) {
            var nextMask = BooleanArray(width * height)
            repeat(clampedExpand) {
                filledMask.copyInto(nextMask)
                val yFrom = (minY - 1).coerceAtLeast(0)
                val yTo = (maxY + 1).coerceAtMost(height - 1)
                for (y in yFrom..yTo) {
                    val rowOff = y * width
                    for (x in 0 until width) {
                        val idx = rowOff + x
                        if (filledMask[idx]) continue
                        val hasNeighbor =
                            (x > 0 && filledMask[idx - 1]) ||
                            (x < width - 1 && filledMask[idx + 1]) ||
                            (y > 0 && filledMask[idx - width]) ||
                            (y < height - 1 && filledMask[idx + width])
                        if (hasNeighbor && isInsideSelection(x, y)) {
                            nextMask[idx] = true
                            if (y < minY) minY = y
                            if (y > maxY) maxY = y
                        }
                    }
                }
                val tmp = filledMask
                filledMask = nextMask
                nextMask = tmp
            }
        } else if (clampedExpand < 0) {
            var nextMask = BooleanArray(width * height)
            repeat(-clampedExpand) {
                filledMask.copyInto(nextMask)
                for (y in minY..maxY) {
                    val rowOff = y * width
                    for (x in 0 until width) {
                        val idx = rowOff + x
                        if (!filledMask[idx]) continue
                        val isBorder =
                            x == 0 || !filledMask[idx - 1] ||
                            x == width - 1 || !filledMask[idx + 1] ||
                            y == 0 || !filledMask[idx - width] ||
                            y == height - 1 || !filledMask[idx + width]
                        if (isBorder) {
                            nextMask[idx] = false
                        }
                    }
                }
                val tmp = filledMask
                filledMask = nextMask
                nextMask = tmp
            }
        }

        val spans = ArrayList<StrokePoint>(256)
        for (y in minY..maxY) {
            var inSpan = false
            var spanStart = 0
            val rowOffset = y * width

            for (x in 0 until width) {
                val isFilled = filledMask[rowOffset + x]
                if (isFilled && !inSpan) {
                    inSpan = true
                    spanStart = x
                } else if (!isFilled && inSpan) {
                    inSpan = false
                    spans.add(StrokePoint(spanStart.toFloat(), y.toFloat()))
                    spans.add(StrokePoint((x - 1).toFloat(), y.toFloat()))
                }
            }
            if (inSpan) {
                spans.add(StrokePoint(spanStart.toFloat(), y.toFloat()))
                spans.add(StrokePoint((width - 1).toFloat(), y.toFloat()))
            }
        }
        return spans
    }

    data class SafeBucketResult(
        val spans: List<StrokePoint>,
        val isUnboundedVoid: Boolean = false
    )

    /**
     * Unified high-precision Rust/Kotlin Scanline Flood Fill with:
     * - Morphological micro-gap closing ([closeGapsPixels])
     * - Anti-aliasing edge feathering ([aaFeather])
     * - Perimeter sentinel anti-infinity lock ([abortOnOuterPerimeter]) for out-of-canvas shapes
     * - Coordinate remapping back to project world space (`offset + px / worldScale`).
     */
    fun createSafeFloodFillSpans(
        bitmap: Bitmap,
        startX: Int,
        startY: Int,
        offsetX: Float = 0f,
        offsetY: Float = 0f,
        worldScale: Float = 1f,
        tolerance: Int = 20,
        selectionPoly: List<StrokePoint>? = null,
        isSelectionInverted: Boolean = false,
        expandPixels: Int = 0,
        closeGapsPixels: Int = 2,
        abortOnOuterPerimeter: Boolean = true,
        aaFeather: Float = 0.75f
    ): SafeBucketResult {
        val width = bitmap.width
        val height = bitmap.height
        if (startX !in 0 until width || startY !in 0 until height) {
            return SafeBucketResult(emptyList(), isUnboundedVoid = false)
        }
        val safeScale = worldScale.coerceAtLeast(0.05f)
        val hasSelectionClip = selectionPoly != null && selectionPoly.size >= 3
        if (hasSelectionClip) {
            val wx = offsetX + startX / safeScale
            val wy = offsetY + startY / safeScale
            val inPoly = SelectionGeometryHelper.isPointInPolygon(wx, wy, selectionPoly!!)
            val allowed = if (isSelectionInverted) !inPoly else inPoly
            if (!allowed) return SafeBucketResult(emptyList(), isUnboundedVoid = false)
        }

        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val result = NativeRustBridge.floodFillBoundedSafe(
            refArgb = pixels,
            width = width,
            height = height,
            seedX = startX,
            seedY = startY,
            tolerance = tolerance,
            expandPx = expandPixels,
            closeGapsPx = closeGapsPixels,
            abortOnOuterPerimeter = abortOnOuterPerimeter,
            aaFeather = aaFeather > 0f
        )
        if (result.status == NativeRustBridge.FloodFillSafeStatus.UNBOUNDED_VOID) {
            return SafeBucketResult(emptyList(), isUnboundedVoid = true)
        }
        val mask = result.mask
        if (result.status != NativeRustBridge.FloodFillSafeStatus.OK || mask == null || mask.size != width * height) {
            return SafeBucketResult(emptyList(), isUnboundedVoid = false)
        }

        val invScale = 1f / safeScale
        val y0 = result.minY.coerceIn(0, height - 1)
        val y1 = result.maxY.coerceIn(y0, height - 1)
        val x0Bound = result.minX.coerceIn(0, width - 1)
        val x1Bound = result.maxX.coerceIn(x0Bound, width - 1)
        val spans = ArrayList<StrokePoint>(256)

        for (y in y0..y1) {
            val rowOff = y * width
            var inSpan = false
            var spanStartX = 0
            val wy = offsetY + y * invScale
            for (x in x0Bound..x1Bound) {
                val filled = (mask[rowOff + x].toInt() and 0xFF) > 0
                if (filled && !inSpan) {
                    inSpan = true
                    spanStartX = x
                } else if (!filled && inSpan) {
                    inSpan = false
                    val wx0 = offsetX + spanStartX * invScale
                    val wx1 = offsetX + (x - 1) * invScale
                    if (!hasSelectionClip || run {
                            val mx = (wx0 + wx1) * 0.5f
                            val inPoly = SelectionGeometryHelper.isPointInPolygon(mx, wy, selectionPoly!!)
                            if (isSelectionInverted) !inPoly else inPoly
                        }) {
                        spans.add(StrokePoint(wx0, wy))
                        spans.add(StrokePoint(wx1, wy))
                    }
                }
            }
            if (inSpan) {
                val wx0 = offsetX + spanStartX * invScale
                val wx1 = offsetX + x1Bound * invScale
                if (!hasSelectionClip || run {
                        val mx = (wx0 + wx1) * 0.5f
                        val inPoly = SelectionGeometryHelper.isPointInPolygon(mx, wy, selectionPoly!!)
                        if (isSelectionInverted) !inPoly else inPoly
                    }) {
                    spans.add(StrokePoint(wx0, wy))
                    spans.add(StrokePoint(wx1, wy))
                }
            }
        }
        return SafeBucketResult(spans = spans, isUnboundedVoid = false)
    }

    data class MagicWandResult(
        val boundary: List<StrokePoint>,
        val minX: Float,
        val minY: Float,
        val maxX: Float,
        val maxY: Float
    )

    /**
     * Ordered 4-connected crack/corner perimeter extractor for Magic Wand.
     * Builds a contiguous mask via BFS and walks its outer perimeter in order,
     * collapsing collinear segments so no jagged multi-branch zigzags occur.
     */
    fun createMagicWandRegion(
        bitmap: Bitmap,
        startX: Int,
        startY: Int,
        tolerance: Int = 24
    ): MagicWandResult {
        val width = bitmap.width
        val height = bitmap.height
        if (startX !in 0 until width || startY !in 0 until height) {
            return MagicWandResult(emptyList(), 0f, 0f, 0f, 0f)
        }

        val targetColor = bitmap.getPixel(startX, startY)
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val visited = BooleanArray(width * height)
        val mask = BooleanArray(width * height)
        val queue = PrimitiveIntQueue(4096)

        val startIdx = startY * width + startX
        visited[startIdx] = true
        queue.add(startX or (startY shl 16))

        var minPxX = width
        var minPxY = height
        var maxPxX = -1
        var maxPxY = -1
        var firstSeedX = -1
        var firstSeedY = -1

        while (!queue.isEmpty) {
            val packed = queue.removeFirst()
            val x = packed and 0xFFFF
            val y = packed ushr 16
            val idx = y * width + x

            if (colorMatch(pixels[idx], targetColor, tolerance)) {
                mask[idx] = true
                if (x < minPxX) minPxX = x
                if (y < minPxY) minPxY = y
                if (x > maxPxX) maxPxX = x
                if (y > maxPxY) maxPxY = y
                if (firstSeedY == -1 || y < firstSeedY || (y == firstSeedY && x < firstSeedX)) {
                    firstSeedX = x
                    firstSeedY = y
                }

                if (x > 0) {
                    val n = idx - 1
                    if (!visited[n]) { visited[n] = true; queue.add((x - 1) or (y shl 16)) }
                }
                if (x < width - 1) {
                    val n = idx + 1
                    if (!visited[n]) { visited[n] = true; queue.add((x + 1) or (y shl 16)) }
                }
                if (y > 0) {
                    val n = idx - width
                    if (!visited[n]) { visited[n] = true; queue.add(x or ((y - 1) shl 16)) }
                }
                if (y < height - 1) {
                    val n = idx + width
                    if (!visited[n]) { visited[n] = true; queue.add(x or ((y + 1) shl 16)) }
                }
            }
        }

        if (firstSeedX < 0 || maxPxX < minPxX || maxPxY < minPxY) {
            return MagicWandResult(emptyList(), 0f, 0f, 0f, 0f)
        }

        fun inMask(px: Int, py: Int): Boolean {
            if (px !in 0 until width || py !in 0 until height) return false
            return mask[py * width + px]
        }

        // Crack/vertex clockwise perimeter walker with object kept on the right of directed edge:
        // dir: 0=East(+x), 1=South(+y), 2=West(-x), 3=North(-y)
        val rawVerts = ArrayList<StrokePoint>(256)
        val startVx = firstSeedX
        val startVy = firstSeedY
        var vx = startVx
        var vy = startVy
        var dir = 0
        rawVerts.add(StrokePoint(vx.toFloat(), vy.toFloat()))

        val maxSteps = max(64, (maxPxX - minPxX + 2) * (maxPxY - minPxY + 2) * 2)
        var steps = 0
        while (steps < maxSteps) {
            steps++
            when (dir) {
                0 -> vx += 1
                1 -> vy += 1
                2 -> vx -= 1
                3 -> vy -= 1
            }

            if (vx == startVx && vy == startVy) {
                break
            }

            // Pick next direction maintaining interior pixel on the right:
            // Try Right -> Straight -> Left -> U-turn
            val frontRight = when (dir) {
                0 -> inMask(vx, vy)
                1 -> inMask(vx - 1, vy)
                2 -> inMask(vx - 1, vy - 1)
                else -> inMask(vx, vy - 1)
            }
            val frontLeft = when (dir) {
                0 -> inMask(vx, vy - 1)
                1 -> inMask(vx, vy)
                2 -> inMask(vx - 1, vy)
                else -> inMask(vx - 1, vy - 1)
            }

            val nextDir = when {
                !frontRight && !frontLeft -> (dir + 1) and 3 // turn right around convex corner
                frontRight && !frontLeft -> dir              // continue straight along outer edge
                frontLeft -> (dir + 3) and 3                 // turn left around concave corner
                else -> (dir + 2) and 3
            }

            if (nextDir != dir) {
                rawVerts.add(StrokePoint(vx.toFloat(), vy.toFloat()))
                dir = nextDir
            }
        }

        // Collapse strictly collinear vertices (if any) and close the loop cleanly
        val simplified = ArrayList<StrokePoint>(rawVerts.size + 1)
        for (pt in rawVerts) {
            if (simplified.size >= 2) {
                val a = simplified[simplified.size - 2]
                val b = simplified[simplified.size - 1]
                val cross = (b.x - a.x) * (pt.y - b.y) - (b.y - a.y) * (pt.x - b.x)
                if (abs(cross) < 0.01f) {
                    simplified[simplified.size - 1] = pt
                    continue
                }
            }
            simplified.add(pt)
        }
        if (simplified.isNotEmpty()) {
            val first = simplified[0]
            val last = simplified.last()
            if (abs(first.x - last.x) > 0.01f || abs(first.y - last.y) > 0.01f) {
                simplified.add(first)
            }
        }

        return MagicWandResult(
            boundary = simplified,
            minX = minPxX.toFloat(),
            minY = minPxY.toFloat(),
            maxX = (maxPxX + 1).toFloat(),
            maxY = (maxPxY + 1).toFloat()
        )
    }

    /**
     * Magic Wand boundary extractor delegating to ordered 4-connected contour tracer.
     */
    fun createMagicWandBoundary(
        bitmap: Bitmap,
        startX: Int,
        startY: Int,
        tolerance: Int = 20
    ): List<StrokePoint> {
        return createMagicWandRegion(bitmap, startX, startY, tolerance).boundary
    }

    /**
     * Builds a Sprite Sheet containing all frames using a pooled scratch bitmap (minimal memory churn).
     */
    fun generateSpriteSheet(
        frames: List<Frame>,
        frameWidth: Int,
        frameHeight: Int,
        columns: Int = 4,
        background: CanvasBackgroundSettings? = null
    ): Bitmap {
        val totalFrames = max(1, frames.size)
        val cols = min(columns, totalFrames)
        val rows = (totalFrames + cols - 1) / cols

        val sheetBitmap = Bitmap.createBitmap(
            frameWidth * cols,
            frameHeight * rows,
            Bitmap.Config.ARGB_8888
        )
        val sheetCanvas = Canvas(sheetBitmap)
        sheetCanvas.drawColor(android.graphics.Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

        val scratchBitmap = KodanimaBitmapPool.acquire(
            frameWidth,
            frameHeight,
            Bitmap.Config.ARGB_8888,
            android.graphics.Color.TRANSPARENT
        )
        try {
            for (i in frames.indices) {
                val col = i % cols
                val row = i / cols
                drawFrameToBitmap(
                    frames[i],
                    scratchBitmap,
                    android.graphics.Color.TRANSPARENT,
                    clearBitmap = true,
                    background = background
                )
                sheetCanvas.drawBitmap(scratchBitmap, (col * frameWidth).toFloat(), (row * frameHeight).toFloat(), null)
            }
        } finally {
            KodanimaBitmapPool.release(scratchBitmap)
        }

        return sheetBitmap
    }

    /**
     * O(1)-per-stroke structural content hash avoiding full `List<StrokePoint>.hashCode()`
     * traversals on every Compose recomposition or DrawScope frame.
     */
    fun computeStrokeContentHash(s: DrawingStroke): Int {
        var h = s.id.hashCode()
        // Exclude authorId & raw min/max cached bounds so optimistic CanvasView commits match
        // ViewModel-stamped strokes with identical visual pixels (prevents post-stroke cache flicker).
        h = 31 * h + s.tool.ordinal
        h = 31 * h + s.color.hashCode()
        h = 31 * h + java.lang.Float.floatToRawIntBits(s.brushSize)
        h = 31 * h + java.lang.Float.floatToRawIntBits(s.opacity)
        h = 31 * h + (if (s.isFilled) 1 else 0)
        h = 31 * h + s.brushPresetId
        h = 31 * h + (s.customBrushParams?.hashCode() ?: 0)
        h = 31 * h + (s.clipPolygon?.size ?: 0)
        h = 31 * h + (if (s.clipInverted) 1 else 0)
        h = 31 * h + java.lang.Float.floatToRawIntBits(s.clipBoundsWidth)
        h = 31 * h + java.lang.Float.floatToRawIntBits(s.clipBoundsHeight)
        h = 31 * h + java.lang.Float.floatToRawIntBits(s.bucketOpacity)
        h = 31 * h + s.bucketFillModeName.hashCode()
        h = 31 * h + s.bucketGradientTypeName.hashCode()
        h = 31 * h + java.lang.Float.floatToRawIntBits(s.bucketGradientAngleDeg)
        h = 31 * h + java.lang.Float.floatToRawIntBits(s.bucketGradientOffsetX)
        h = 31 * h + java.lang.Float.floatToRawIntBits(s.bucketGradientOffsetY)
        h = 31 * h + java.lang.Float.floatToRawIntBits(s.bucketGradientScale)
        h = 31 * h + (s.bucketGradientStopsJson?.hashCode() ?: 0)
        h = 31 * h + (s.bucketTextureUri?.hashCode() ?: 0)
        h = 31 * h + java.lang.Float.floatToRawIntBits(s.bucketTextureScale)
        h = 31 * h + java.lang.Float.floatToRawIntBits(s.bucketTextureRotationDeg)
        h = 31 * h + s.bucketMeshGridDensity
        h = 31 * h + (s.bucketMeshControlPoints?.size ?: 0)
        val pCount = s.points.size
        h = 31 * h + pCount
        if (pCount > 0) {
            val first = s.points[0]
            val q1 = s.points[pCount ushr 2]
            val mid = s.points[pCount ushr 1]
            val q3 = s.points[(pCount * 3) ushr 2]
            val last = s.points[pCount - 1]
            h = 31 * h + java.lang.Float.floatToRawIntBits(first.x)
            h = 31 * h + java.lang.Float.floatToRawIntBits(first.y)
            h = 31 * h + java.lang.Float.floatToRawIntBits(first.pressure)
            h = 31 * h + java.lang.Float.floatToRawIntBits(q1.x)
            h = 31 * h + java.lang.Float.floatToRawIntBits(q1.y)
            h = 31 * h + java.lang.Float.floatToRawIntBits(mid.x)
            h = 31 * h + java.lang.Float.floatToRawIntBits(mid.y)
            h = 31 * h + java.lang.Float.floatToRawIntBits(q3.x)
            h = 31 * h + java.lang.Float.floatToRawIntBits(q3.y)
            h = 31 * h + java.lang.Float.floatToRawIntBits(last.x)
            h = 31 * h + java.lang.Float.floatToRawIntBits(last.y)
            h = 31 * h + java.lang.Float.floatToRawIntBits(last.pressure)
        }
        return h
    }

    fun computeLayerContentHash(layer: Layer): Int {
        var h = layer.id.hashCode()
        h = 31 * h + layer.name.hashCode()
        h = 31 * h + (if (layer.isVisible) 1 else 0)
        h = 31 * h + (if (layer.isLocked) 1 else 0)
        h = 31 * h + java.lang.Float.floatToRawIntBits(layer.opacity)
        h = 31 * h + (layer.referenceImageUri?.hashCode() ?: 0)
        h = 31 * h + layer.blendEffect.ordinal
        h = 31 * h + (if (layer.isClippingMask) 1 else 0)
        h = 31 * h + (layer.imageAttachment?.hashCode() ?: 0)
        h = 31 * h + (if (layer.isBucketLayer) 1 else 0)
        h = 31 * h + (if (layer.isBucketReference) 1 else 0)
        h = 31 * h + (layer.celHoldTicks ?: -1)
        h = 31 * h + (layer.celStartTick ?: -1)
        h = 31 * h + (if (layer.placeBelowFrame) 1 else 0)
        val strokes = layer.strokes
        h = 31 * h + strokes.size
        for (i in strokes.indices) {
            h = 31 * h + computeStrokeContentHash(strokes[i])
        }
        return h
    }

    fun computeLayersContentHash(layers: List<Layer>): Int {
        var h = layers.size
        for (i in layers.indices) {
            h = 31 * h + computeLayerContentHash(layers[i])
        }
        return h
    }

    fun computeOnionSlicesHash(
        prevLayers: List<List<Layer>>,
        nextLayers: List<List<Layer>>
    ): Int {
        var h = prevLayers.size * 31 + nextLayers.size
        for (i in prevLayers.indices) {
            h = 31 * h + computeLayersContentHash(prevLayers[i])
        }
        for (i in nextLayers.indices) {
            h = 31 * h + computeLayersContentHash(nextLayers[i])
        }
        return h
    }

    fun computeSymbolDefinitionContentHash(sym: TimelineSymbolDefinition): Int {
        var h = sym.id.hashCode()
        h = 31 * h + sym.name.hashCode()
        h = 31 * h + sym.type.ordinal
        h = 31 * h + sym.behavior.ordinal
        h = 31 * h + sym.totalInternalTicks
        h = 31 * h + (if (sym.loopInternalAnimation) 1 else 0)
        h = 31 * h + java.lang.Float.floatToRawIntBits(sym.pivotX)
        h = 31 * h + java.lang.Float.floatToRawIntBits(sym.pivotY)
        h = 31 * h + (if (sym.hasCustomPivot) 1 else 0)
        h = 31 * h + java.lang.Float.floatToRawIntBits(sym.sourceWidth)
        h = 31 * h + java.lang.Float.floatToRawIntBits(sym.sourceHeight)
        h = 31 * h + sym.symbolInstances.hashCode()
        h = 31 * h + sym.internalFrames.size
        for (f in sym.internalFrames) {
            h = 31 * h + f.id.hashCode()
            h = 31 * h + f.holdFrames
            h = 31 * h + computeLayersContentHash(f.layers)
            h = 31 * h + computeLayersContentHash(f.localLayers)
            h = 31 * h + f.balloons.hashCode()
            h = 31 * h + f.looseTexts.hashCode()
        }
        return h
    }

    fun computeSymbolsContentHash(symbols: List<TimelineSymbolDefinition>): Int {
        var h = symbols.size
        for (i in symbols.indices) {
            h = 31 * h + computeSymbolDefinitionContentHash(symbols[i])
        }
        return h
    }
}
