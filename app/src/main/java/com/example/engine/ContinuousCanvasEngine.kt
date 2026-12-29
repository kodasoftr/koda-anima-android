package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.opengl.GLES11Ext
import android.opengl.GLES20
import com.example.model.DrawingStroke
import com.example.model.Layer
import com.example.model.OnionSkinSettings
import com.example.model.ToolType
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Continuous mipmapped layer texture + atomic dirty-rect blit engine.
 * Replaces chunked 256x256 tile rendering in Animation 2D with Manga Studio's
 * 1:1 viewport-resolution crisp vector evaluation, live stroke overlay, and dirty-rect commit.
 */
sealed class ContinuousSliceSpec {
    abstract val sliceTag: String
    abstract val contentHash: Int

    data class LayersSlice(
        override val sliceTag: String,
        override val contentHash: Int,
        val layers: List<Layer>,
        val projWidth: Int,
        val projHeight: Int,
        val densityMult: Float
    ) : ContinuousSliceSpec()

    data class OnionSlice(
        override val sliceTag: String = "onion",
        override val contentHash: Int,
        val settings: OnionSkinSettings,
        val prevLayers: List<List<Layer>>,
        val nextLayers: List<List<Layer>>,
        val projWidth: Int,
        val projHeight: Int,
        val densityMult: Float
    ) : ContinuousSliceSpec()
}

data class ContinuousSurfacePlan(
    val bmpW: Int,
    val bmpH: Int,
    val vpScale: Float,
    val projToBmpMatrix: Matrix,
    val visLeft: Float,
    val visTop: Float,
    val visRight: Float,
    val visBottom: Float,
    val zoom: Float,
    val cameraKey: Long
)

private class CachedContinuousSlice(
    val sliceTag: String,
    var contentHash: Int,
    var cameraKey: Long,
    val bitmap: Bitmap,
    val projToBmpMatrix: Matrix
)

class ContinuousCanvasEngine {
    companion object {
        const val MIN_ZOOM_2D = 0.05f
        const val MAX_ZOOM_2D = 50.0f
        const val GL_TEXTURE_MAX_ANISOTROPY_EXT = 0x84FE

        /**
         * Configures active OpenGL ES 2D texture for trilinear mipmapped + anisotropic filtering.
         */
        fun configureGlContinuousTexture(target: Int = GLES20.GL_TEXTURE_2D, maxAnisotropy: Float = 8f) {
            GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
            GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glGenerateMipmap(target)
            val exts = GLES20.glGetString(GLES20.GL_EXTENSIONS).orEmpty()
            if (exts.contains("GL_EXT_texture_filter_anisotropic")) {
                val maxArr = FloatArray(1)
                GLES20.glGetFloatv(0x84FF, maxArr, 0) // GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT
                val cap = maxArr[0].coerceAtLeast(1f)
                GLES20.glTexParameterf(target, GL_TEXTURE_MAX_ANISOTROPY_EXT, maxAnisotropy.coerceIn(1f, cap))
            }
            @Suppress("UNUSED_EXPRESSION")
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES
        }
    }

    private val sliceCache = HashMap<String, CachedContinuousSlice>(16)
    private val retiredBitmaps = ArrayDeque<Bitmap>(8)
    private val blitPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)

    private fun quarantineBitmap(bmp: Bitmap?) {
        if (bmp == null || bmp.isRecycled) return
        retiredBitmaps.addLast(bmp)
        while (retiredBitmaps.size > 6) {
            val oldest = retiredBitmaps.removeFirst()
            if (!oldest.isRecycled) {
                KodanimaBitmapPool.release(oldest)
            }
        }
    }

    fun invalidateSlice(sliceTag: String) {
        val removed = synchronized(sliceCache) { sliceCache.remove(sliceTag) }
        if (removed != null) {
            quarantineBitmap(removed.bitmap)
        }
    }
    private val invCachedMatrix = Matrix()
    private val invPlanScratch = Matrix()
    private val deltaMatrix = Matrix()
    private val srcRectScratch = Rect()
    private val dstRectFScratch = RectF()
    private val cornersScratch = FloatArray(8)
    private val matrixValsScratch = FloatArray(9)

    private fun packCameraKey(bmpW: Int, bmpH: Int, vals: FloatArray): Long {
        var h = -3750763034362895579L // FNV-1a 64-bit offset basis
        fun mix(v: Int) {
            h = (h xor v.toLong()) * 1099511628211L
        }
        mix(bmpW)
        mix(bmpH)
        mix((vals[0] * 200f).roundToInt())
        mix((vals[1] * 200f).roundToInt())
        mix(vals[2].roundToInt())
        mix((vals[3] * 200f).roundToInt())
        mix((vals[4] * 200f).roundToInt())
        mix(vals[5].roundToInt())
        return h
    }

    fun buildPlan(
        projToScreenMatrix: Matrix,
        containerWidth: Float,
        containerHeight: Float,
        zoom: Float,
        maxCacheDimPx: Int
    ): ContinuousSurfacePlan? {
        if (containerWidth <= 2f || containerHeight <= 2f) return null
        val clampedZoom = zoom.coerceIn(MIN_ZOOM_2D, MAX_ZOOM_2D)
        val safeMaxDim = maxCacheDimPx.coerceIn(512, 3072)
        val longest = max(containerWidth, containerHeight).coerceAtLeast(1f)
        val vpScale = if (longest > safeMaxDim) safeMaxDim.toFloat() / longest else 1.0f
        val bmpW = (containerWidth * vpScale).roundToInt().coerceIn(16, safeMaxDim)
        val bmpH = (containerHeight * vpScale).roundToInt().coerceIn(16, safeMaxDim)

        val worldToBmp = Matrix(projToScreenMatrix).apply {
            if (vpScale != 1f) postScale(vpScale, vpScale)
        }
        var visLeft = -100000f
        var visTop = -100000f
        var visRight = 100000f
        var visBottom = 100000f
        if (worldToBmp.invert(invPlanScratch)) {
            val bw = bmpW.toFloat()
            val bh = bmpH.toFloat()
            cornersScratch[0] = 0f; cornersScratch[1] = 0f
            cornersScratch[2] = bw; cornersScratch[3] = 0f
            cornersScratch[4] = 0f; cornersScratch[5] = bh
            cornersScratch[6] = bw; cornersScratch[7] = bh
            invPlanScratch.mapPoints(cornersScratch)
            visLeft = minOf(cornersScratch[0], cornersScratch[2], cornersScratch[4], cornersScratch[6])
            visRight = maxOf(cornersScratch[0], cornersScratch[2], cornersScratch[4], cornersScratch[6])
            visTop = minOf(cornersScratch[1], cornersScratch[3], cornersScratch[5], cornersScratch[7])
            visBottom = maxOf(cornersScratch[1], cornersScratch[3], cornersScratch[5], cornersScratch[7])
        }
        worldToBmp.getValues(matrixValsScratch)
        val camKey = packCameraKey(bmpW, bmpH, matrixValsScratch)
        return ContinuousSurfacePlan(
            bmpW = bmpW,
            bmpH = bmpH,
            vpScale = vpScale,
            projToBmpMatrix = worldToBmp,
            visLeft = visLeft,
            visTop = visTop,
            visRight = visRight,
            visBottom = visBottom,
            zoom = clampedZoom,
            cameraKey = camKey
        )
    }

    /**
     * Draws a continuous layer slice directly at 1:1 viewport vector precision.
     * While [isTransforming] is true (active pinch/pan/rotate), reuses the mipmapped
     * continuous texture via GPU delta matrix transform for fluid 60/120 FPS motion,
     * then sharpens cleanly to 1:1 vectors without seams or chunks.
     */
    fun drawSliceContinuous(
        canvas: Canvas,
        liveProjToScreen: Matrix,
        plan: ContinuousSurfacePlan,
        spec: ContinuousSliceSpec,
        isTransforming: Boolean,
        paintOverride: Paint? = null
    ) {
        val tag = spec.sliceTag
        val existing = synchronized(sliceCache) { sliceCache[tag] }
        val validExisting = existing?.takeIf { !it.bitmap.isRecycled && it.contentHash == spec.contentHash }
        val exactMatch = validExisting != null && validExisting.cameraKey == plan.cameraKey

        val chosen: CachedContinuousSlice = if (validExisting != null && (exactMatch || isTransforming)) {
            validExisting
        } else {
            // Double-buffer write: allocate a fresh pooled bitmap instead of erasing the live front surface
            val bmp = KodanimaBitmapPool.acquire(plan.bmpW, plan.bmpH, Bitmap.Config.ARGB_8888, Color.TRANSPARENT)
            bmp.isPremultiplied = true
            bmp.setHasMipMap(true)
            val c = Canvas(bmp)
            rasterizeSpecToBitmap(spec, c, plan)
            bmp.prepareToDraw()
            val next = CachedContinuousSlice(
                sliceTag = tag,
                contentHash = spec.contentHash,
                cameraKey = plan.cameraKey,
                bitmap = bmp,
                projToBmpMatrix = Matrix(plan.projToBmpMatrix)
            )
            val old = synchronized(sliceCache) { sliceCache.put(tag, next) }
            if (old != null && old.bitmap !== bmp && !old.bitmap.isRecycled) {
                quarantineBitmap(old.bitmap)
            }
            next
        }

        val bmp = chosen.bitmap
        if (bmp.isRecycled) return
        bmp.isPremultiplied = true
        bmp.setHasMipMap(true)

        val drawPaint = paintOverride ?: blitPaint.apply {
            isAntiAlias = true
            isFilterBitmap = true
            isDither = true
            alpha = 255
        }

        if (chosen.cameraKey == plan.cameraKey && plan.vpScale == 1f) {
            srcRectScratch.set(0, 0, bmp.width, bmp.height)
            dstRectFScratch.set(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat())
            canvas.drawBitmap(bmp, srcRectScratch, dstRectFScratch, drawPaint)
        } else if (chosen.projToBmpMatrix.invert(invCachedMatrix)) {
            deltaMatrix.setConcat(liveProjToScreen, invCachedMatrix)
            canvas.save()
            canvas.concat(deltaMatrix)
            srcRectScratch.set(0, 0, bmp.width, bmp.height)
            dstRectFScratch.set(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat())
            canvas.drawBitmap(bmp, srcRectScratch, dstRectFScratch, drawPaint)
            canvas.restore()
        }
    }

    /**
     * Atomic dirty-rectangle commit on ACTION_UP:
     * Blits ONLY the newly completed stroke's bounding box onto the cached continuous
     * "active" surface without reloading or flickering the rest of the canvas.
     */
    fun commitStrokeDirtyRectAtomic(
        sliceTag: String,
        expectedOldHash: Int,
        newContentHash: Int,
        stroke: DrawingStroke,
        densityMult: Float,
        eraserSnapshotBitmap: Bitmap? = null,
        eraserSessionMatrix: Matrix? = null,
        eraserSessionVpScale: Float = 1f,
        eraserSessionMarginPx: Int = 0
    ): Boolean {
        val cached = synchronized(sliceCache) { sliceCache[sliceTag] } ?: return false
        if (cached.bitmap.isRecycled) return false
        if (cached.contentHash != expectedOldHash) return false
        if (stroke.points.isEmpty()) return false

        // Compute stroke AABB in project coordinates (skipping any non-finite points)
        var minPx = Float.POSITIVE_INFINITY
        var minPy = Float.POSITIVE_INFINITY
        var maxPx = Float.NEGATIVE_INFINITY
        var maxPy = Float.NEGATIVE_INFINITY
        var finiteCount = 0
        for (p in stroke.points) {
            if (!p.x.isFinite() || !p.y.isFinite()) continue
            finiteCount++
            if (p.x < minPx) minPx = p.x
            if (p.y < minPy) minPy = p.y
            if (p.x > maxPx) maxPx = p.x
            if (p.y > maxPy) maxPy = p.y
        }
        if (finiteCount == 0 || !minPx.isFinite() || !minPy.isFinite() || !maxPx.isFinite() || !maxPy.isFinite()) {
            return false
        }
        val safeBrushSize = stroke.brushSize.takeIf { it.isFinite() }?.coerceIn(0.5f, 240f) ?: 8f
        val padWorld = (safeBrushSize * 3.0f).coerceAtLeast(24f) + 24f
        val corners = floatArrayOf(
            minPx - padWorld, minPy - padWorld,
            maxPx + padWorld, minPy - padWorld,
            minPx - padWorld, maxPy + padWorld,
            maxPx + padWorld, maxPy + padWorld
        )
        cached.projToBmpMatrix.mapPoints(corners)
        val dx0 = floor(minOf(corners[0], corners[2], corners[4], corners[6]) - 6f).toInt().coerceIn(0, cached.bitmap.width)
        val dy0 = floor(minOf(corners[1], corners[3], corners[5], corners[7]) - 6f).toInt().coerceIn(0, cached.bitmap.height)
        val dx1 = ceil(maxOf(corners[0], corners[2], corners[4], corners[6]) + 6f).toInt().coerceIn(0, cached.bitmap.width)
        val dy1 = ceil(maxOf(corners[1], corners[3], corners[5], corners[7]) + 6f).toInt().coerceIn(0, cached.bitmap.height)

        if (dx1 <= dx0 || dy1 <= dy0) {
            cached.contentHash = newContentHash
            return true
        }

        // Direct atomic dirty-rect blit without per-stroke JNI/JSON roundtrip
        val drawOk = runCatching {
            cached.bitmap.isPremultiplied = true
            val dstCanvas = Canvas(cached.bitmap)
            dstCanvas.save()
            try {
                dstCanvas.clipRect(dx0, dy0, dx1, dy1)
                if (stroke.tool == ToolType.ERASER && eraserSnapshotBitmap != null && !eraserSnapshotBitmap.isRecycled && eraserSessionMatrix != null) {
                    val invSrc = Matrix()
                    if (eraserSessionMatrix.invert(invSrc)) {
                        dstCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                        val mapMat = Matrix().apply { setConcat(cached.projToBmpMatrix, invSrc) }
                        val invVp = 1f / eraserSessionVpScale.coerceAtLeast(0.01f)
                        val marginScreen = eraserSessionMarginPx * invVp
                        dstCanvas.concat(mapMat)
                        srcRectScratch.set(0, 0, eraserSnapshotBitmap.width, eraserSnapshotBitmap.height)
                        dstRectFScratch.set(
                            -marginScreen,
                            -marginScreen,
                            eraserSnapshotBitmap.width * invVp - marginScreen,
                            eraserSnapshotBitmap.height * invVp - marginScreen
                        )
                        blitPaint.alpha = 255
                        blitPaint.colorFilter = null
                        blitPaint.xfermode = android.graphics.PorterDuffXfermode(PorterDuff.Mode.SRC)
                        try {
                            dstCanvas.drawBitmap(eraserSnapshotBitmap, srcRectScratch, dstRectFScratch, blitPaint)
                        } finally {
                            blitPaint.xfermode = null
                        }
                    }
                } else if (stroke.tool != ToolType.ERASER) {
                    dstCanvas.concat(cached.projToBmpMatrix)
                    KodanimaGraphicsEngine.drawStrokeToCanvas(
                        stroke = stroke,
                        canvas = dstCanvas,
                        alphaMultiplier = 1.0f,
                        colorFilterOverride = null,
                        densityMultiplier = densityMult
                    )
                }
            } finally {
                dstCanvas.restore()
            }
            cached.bitmap.setHasMipMap(true)
            cached.bitmap.prepareToDraw()
            cached.contentHash = newContentHash
            true
        }.getOrDefault(false)
        if (!drawOk) {
            invalidateSlice(sliceTag)
        }
        return drawOk
    }

    fun tryBlitCompleteVisibleSlice(
        canvas: Canvas,
        projToDestMatrix: Matrix,
        sliceTag: String,
        contentHash: Int
    ): Boolean {
        val cached = synchronized(sliceCache) { sliceCache[sliceTag] } ?: return false
        if (cached.bitmap.isRecycled || cached.contentHash != contentHash) return false
        val inv = Matrix()
        if (!cached.projToBmpMatrix.invert(inv)) return false
        val map = Matrix().apply { setConcat(projToDestMatrix, inv) }
        canvas.save()
        canvas.concat(map)
        srcRectScratch.set(0, 0, cached.bitmap.width, cached.bitmap.height)
        dstRectFScratch.set(0f, 0f, cached.bitmap.width.toFloat(), cached.bitmap.height.toFloat())
        canvas.drawBitmap(cached.bitmap, srcRectScratch, dstRectFScratch, blitPaint)
        canvas.restore()
        return true
    }

    fun hasSliceReady(sliceTag: String, contentHash: Int): Boolean {
        val cached = synchronized(sliceCache) { sliceCache[sliceTag] } ?: return false
        return !cached.bitmap.isRecycled && cached.contentHash == contentHash
    }

    fun sampleProjectPixelAt(
        layers: List<Layer>,
        projWidth: Int,
        projHeight: Int,
        projX: Float,
        projY: Float,
        densityMult: Float,
        baseBackgroundColor: Int = Color.WHITE
    ): Int {
        val probe = KodanimaBitmapPool.acquire(3, 3, Bitmap.Config.ARGB_8888, baseBackgroundColor)
        return try {
            val c = Canvas(probe)
            val mat = Matrix().apply { setTranslate(-projX + 1.5f, -projY + 1.5f) }
            val vis = RectF(projX - 4f, projY - 4f, projX + 4f, projY + 4f)
            KodanimaGraphicsEngine.drawLayersStackToCanvas(
                layers = layers,
                canvas = c,
                targetWidth = projWidth,
                targetHeight = projHeight,
                visibleBounds = vis,
                densityMultiplier = densityMult,
                allowOutOfBounds = true,
                viewportMatrix = mat,
                viewportWidth = 3,
                viewportHeight = 3,
                applyFilterSmoothing = false
            )
            probe.getPixel(1, 1)
        } finally {
            KodanimaBitmapPool.release(probe)
        }
    }

    fun releaseAll() {
        val toRelease = synchronized(sliceCache) {
            val entries = sliceCache.values.toList()
            sliceCache.clear()
            entries
        }
        toRelease.forEach { entry ->
            if (!entry.bitmap.isRecycled) {
                KodanimaBitmapPool.release(entry.bitmap)
            }
        }
        while (retiredBitmaps.isNotEmpty()) {
            val b = retiredBitmaps.removeFirst()
            if (!b.isRecycled) KodanimaBitmapPool.release(b)
        }
    }

    private fun rasterizeSpecToBitmap(
        spec: ContinuousSliceSpec,
        canvas: Canvas,
        plan: ContinuousSurfacePlan
    ) {
        val visBounds = RectF(plan.visLeft, plan.visTop, plan.visRight, plan.visBottom)
        when (spec) {
            is ContinuousSliceSpec.LayersSlice -> {
                KodanimaGraphicsEngine.drawLayersStackToCanvas(
                    layers = spec.layers,
                    canvas = canvas,
                    targetWidth = spec.projWidth,
                    targetHeight = spec.projHeight,
                    visibleBounds = visBounds,
                    densityMultiplier = spec.densityMult,
                    allowOutOfBounds = true,
                    viewportMatrix = plan.projToBmpMatrix,
                    viewportWidth = plan.bmpW,
                    viewportHeight = plan.bmpH,
                    applyFilterSmoothing = true
                )
            }
            is ContinuousSliceSpec.OnionSlice -> {
                if (!spec.settings.isEnabled) return
                val oSet = spec.settings
                for (i in spec.prevLayers.indices) {
                    val stepDist = spec.prevLayers.size - i
                    val shift = oSet.ghostOffsets[-stepDist] ?: oSet.ghostOffsets[-1]
                    val alphaMul = if (oSet.gradualOpacity) {
                        (oSet.opacity * (1f - i * 0.22f)).coerceIn(0.04f, 1f)
                    } else {
                        oSet.prevIndividualOpacities.getOrNull(stepDist - 1)?.coerceIn(0.02f, 1f) ?: oSet.opacity
                    }
                    val mat = Matrix(plan.projToBmpMatrix).apply {
                        if (shift != null) preTranslate(shift.offsetX, shift.offsetY)
                    }
                    val filter = PorterDuffColorFilter(oSet.prevColor.toInt(), PorterDuff.Mode.SRC_IN)
                    KodanimaGraphicsEngine.drawLayersStackToCanvas(
                        layers = spec.prevLayers[i],
                        canvas = canvas,
                        targetWidth = spec.projWidth,
                        targetHeight = spec.projHeight,
                        alphaMultiplier = alphaMul,
                        colorFilterOverride = filter,
                        visibleBounds = visBounds,
                        densityMultiplier = spec.densityMult,
                        allowOutOfBounds = true,
                        viewportMatrix = mat,
                        viewportWidth = plan.bmpW,
                        viewportHeight = plan.bmpH,
                        applyFilterSmoothing = true
                    )
                }
                for (i in spec.nextLayers.indices) {
                    val stepDist = i + 1
                    val shift = oSet.ghostOffsets[stepDist] ?: oSet.ghostOffsets[-1]
                    val alphaMul = if (oSet.gradualOpacity) {
                        (oSet.opacity * (1f - i * 0.22f)).coerceIn(0.04f, 1f)
                    } else {
                        oSet.nextIndividualOpacities.getOrNull(i)?.coerceIn(0.02f, 1f) ?: oSet.opacity
                    }
                    val mat = Matrix(plan.projToBmpMatrix).apply {
                        if (shift != null) preTranslate(shift.offsetX, shift.offsetY)
                    }
                    val filter = PorterDuffColorFilter(oSet.nextColor.toInt(), PorterDuff.Mode.SRC_IN)
                    KodanimaGraphicsEngine.drawLayersStackToCanvas(
                        layers = spec.nextLayers[i],
                        canvas = canvas,
                        targetWidth = spec.projWidth,
                        targetHeight = spec.projHeight,
                        alphaMultiplier = alphaMul,
                        colorFilterOverride = filter,
                        visibleBounds = visBounds,
                        densityMultiplier = spec.densityMult,
                        allowOutOfBounds = true,
                        viewportMatrix = mat,
                        viewportWidth = plan.bmpW,
                        viewportHeight = plan.bmpH,
                        applyFilterSmoothing = true
                    )
                }
            }
        }
    }
}
