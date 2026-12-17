package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.LruCache
import com.example.model.DrawingStroke
import com.example.model.Layer
import com.example.model.MangaBlendMode
import com.example.model.MangaBrushType
import com.example.model.MangaKvmMode
import com.example.model.MangaLayerExtras
import com.example.model.MangaPage
import com.example.model.MangaProject
import com.example.model.MangaScreentoneType
import com.example.model.ToolType
import com.example.model.VectorPanelFrame
import kotlin.math.roundToInt

/**
 * Isolated Manga Layer Compositor supporting:
 * - Folders (`isFolder`, `parentFolderId`) inheriting folder visibility & opacity
 * - All 26 Clip Studio Paint Blend Modes (`MangaBlendMode`)
 * - KVM 3-state mode (`NORMAL`, `MASK` alpha clip below, `BLUR` Gaussian blur)
 * - HSL Tonal Adjustments (`hueDeg`, `satDelta`, `lumDelta`)
 * - Koma Symbol-Mask clipping (`ownerPanelId`, `clipStrokesInside`)
 * - Bounded LRU per-layer raster cache for 60/120 FPS performance.
 */
object MangaLayerCompositor {

    private val perLayerRasterCache = object : LruCache<String, Bitmap>(16) {
        override fun entryRemoved(evicted: Boolean, key: String?, oldValue: Bitmap?, newValue: Bitmap?) {
            if (evicted && oldValue != null && !oldValue.isRecycled) {
                oldValue.recycle()
            }
        }
    }

    private val perLayerViewportCache = object : LruCache<String, Bitmap>(20) {
        override fun entryRemoved(evicted: Boolean, key: String?, oldValue: Bitmap?, newValue: Bitmap?) {
            if (evicted && oldValue != null && !oldValue.isRecycled) {
                oldValue.recycle()
            }
        }
    }

    fun clearCache() {
        perLayerRasterCache.evictAll()
        perLayerViewportCache.evictAll()
        MangaBrushEngine.clearScreentoneCache()
    }

    fun renderStrokeToCanvas(
        canvas: Canvas,
        stroke: DrawingStroke,
        project: MangaProject,
        panels: List<VectorPanelFrame>,
        forcedPanelId: String? = null
    ) {
        val explicitPanel = forcedPanelId?.let { pid -> panels.firstOrNull { it.id == pid } }
        val enclosingPanel = explicitPanel ?: panels.firstOrNull { p ->
            p.clipStrokesInside && stroke.points.firstOrNull()?.let { pt -> p.containsPoint(pt.x, pt.y) } == true
        }
        if (enclosingPanel != null) {
            canvas.save()
            canvas.clipPath(MangaPanelEngine.buildPanelPath(enclosingPanel))
        }
        try {
            val raw = stroke.customBrushParams
            if (raw != null && raw.startsWith("manga:") && stroke.tool != ToolType.ERASER) {
                val brushType = MangaBrushType.fromId(raw.split(':').getOrNull(1))
                val oneBit = raw.contains(":true:") || project.crispOneBitInk
                MangaBrushEngine.renderMangaStroke(
                    canvas = canvas,
                    points = stroke.points,
                    brush = brushType,
                    baseColorArgb = stroke.color,
                    brushSizePx = stroke.brushSize,
                    opacity = stroke.opacity,
                    oneBitInk = oneBit,
                    halftoneLpi = project.halftoneLpi,
                    pageDpi = project.dpi,
                    stabilizerLevel = project.stabilizerLevel,
                    screentoneType = MangaScreentoneType.fromId(stroke.mangaScreentoneTypeName),
                    screentoneDensity = stroke.mangaScreentoneDensity,
                    screentoneAngleDeg = stroke.mangaScreentoneAngleDeg,
                    screentoneIntensity = stroke.mangaScreentoneIntensity,
                    speedLineCount = stroke.mangaSpeedLineCount,
                    speedLineThickness = stroke.mangaSpeedLineThickness,
                    speedLineIntensity = stroke.mangaSpeedLineIntensity
                )
            } else {
                KodanimaGraphicsEngine.drawStrokeToCanvas(stroke, canvas)
            }
        } finally {
            if (enclosingPanel != null) {
                canvas.restore()
            }
        }
    }

    private fun strokeIntersectsRect(stroke: DrawingStroke, left: Float, top: Float, right: Float, bottom: Float): Boolean {
        val pts = stroke.points
        if (pts.isEmpty()) return false
        val pad = stroke.brushSize.coerceAtLeast(8f) * 2.5f + 24f
        var sMinX = stroke.minX
        var sMinY = stroke.minY
        var sMaxX = stroke.maxX
        var sMaxY = stroke.maxY
        if (sMinX > sMaxX || sMinX == Float.MAX_VALUE) {
            sMinX = Float.MAX_VALUE
            sMinY = Float.MAX_VALUE
            sMaxX = -Float.MAX_VALUE
            sMaxY = -Float.MAX_VALUE
            for (pt in pts) {
                if (pt.x < sMinX) sMinX = pt.x
                if (pt.y < sMinY) sMinY = pt.y
                if (pt.x > sMaxX) sMaxX = pt.x
                if (pt.y > sMaxY) sMaxY = pt.y
            }
        }
        return (sMaxX + pad) >= left &&
            (sMinX - pad) <= right &&
            (sMaxY + pad) >= top &&
            (sMinY - pad) <= bottom
    }

    fun getOrRasterizeSingleLayer(
        layer: Layer,
        extras: MangaLayerExtras,
        page: MangaPage,
        project: MangaProject,
        bmpW: Int,
        bmpH: Int,
        scale: Float
    ): Bitmap {
        val lastId = layer.strokes.lastOrNull()?.id ?: ""
        val key = "${page.id}:${layer.id}:${layer.strokes.size}:$lastId:${bmpW}x${bmpH}:" +
            "${project.crispOneBitInk}:${project.halftoneLpi}:${project.stabilizerLevel}:" +
            "${page.panels.size}:${extras.ownerPanelId.orEmpty()}:${extras.kvmMode.id}:${extras.blurRadiusPx}:" +
            "${extras.hueDeg}:${extras.satDelta}:${extras.lumDelta}"

        perLayerRasterCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }

        val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.TRANSPARENT)
        val c = Canvas(bmp)
        c.scale(scale, scale)
        for (st in layer.strokes) {
            renderStrokeToCanvas(c, st, project, page.panels, forcedPanelId = extras.ownerPanelId)
        }

        if (extras.hasTonalOrBlurEffect()) {
            val pixels = IntArray(bmpW * bmpH)
            bmp.getPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)
            val blurR = if (extras.kvmMode == MangaKvmMode.BLUR) extras.blurRadiusPx * scale else 0f
            MangaPixelOps.applyHslAndBlurArgb(
                pixels = pixels,
                width = bmpW,
                height = bmpH,
                hueDeg = extras.hueDeg,
                satDelta = extras.satDelta,
                lumDelta = extras.lumDelta,
                blurRadiusPx = blurR
            )
            bmp.setPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)
        }

        perLayerRasterCache.put(key, bmp)
        return bmp
    }

    /**
     * Builds the screen-space page-to-viewport matrix matching [MangaEditorScreen]'s Canvas camera.
     */
    fun buildViewportMatrix(
        pageWidthPx: Int,
        pageHeightPx: Int,
        viewWidthPx: Int,
        viewHeightPx: Int,
        panX: Float,
        panY: Float,
        totalScale: Float,
        rotationDeg: Float,
        flipHorizontal: Boolean = false,
        bitmapScale: Float = 1f
    ): android.graphics.Matrix {
        val m = android.graphics.Matrix()
        m.postTranslate(-pageWidthPx * 0.5f, -pageHeightPx * 0.5f)
        m.postScale(if (flipHorizontal) -totalScale else totalScale, totalScale)
        if (kotlin.math.abs(rotationDeg) > 0.01f) {
            m.postRotate(rotationDeg)
        }
        m.postTranslate(viewWidthPx * 0.5f + panX, viewHeightPx * 0.5f + panY)
        if (kotlin.math.abs(bitmapScale - 1f) > 0.001f) {
            m.postScale(bitmapScale, bitmapScale)
        }
        return m
    }

    private fun getOrRasterizeViewportLayer(
        layer: Layer,
        extras: MangaLayerExtras,
        page: MangaPage,
        project: MangaProject,
        bmpW: Int,
        bmpH: Int,
        worldToBmpMatrix: android.graphics.Matrix,
        visLeft: Float,
        visTop: Float,
        visRight: Float,
        visBottom: Float,
        effectiveWorldScale: Float,
        cameraKey: String
    ): Bitmap {
        val lastId = layer.strokes.lastOrNull()?.id ?: ""
        val panelsSig = page.panels.joinToString(";") { p ->
            "${p.id}:${p.pointsX.size}:${p.pointsX.firstOrNull()}:${p.clipStrokesInside}"
        }
        val key = "vp:${page.id}:${layer.id}:${layer.strokes.size}:$lastId:${bmpW}x${bmpH}:$cameraKey:" +
            "${project.crispOneBitInk}:${project.halftoneLpi}:${project.stabilizerLevel}:" +
            "$panelsSig:${extras.ownerPanelId.orEmpty()}:${extras.kvmMode.id}:${extras.blurRadiusPx}:" +
            "${extras.hueDeg}:${extras.satDelta}:${extras.lumDelta}"

        perLayerViewportCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }

        val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.TRANSPARENT)
        val c = Canvas(bmp)
        c.concat(worldToBmpMatrix)
        // Clip to logical page bounds so strokes don't bleed onto background outside the sheet
        c.clipRect(0f, 0f, page.widthPx.toFloat(), page.heightPx.toFloat())
        for (st in layer.strokes) {
            if (strokeIntersectsRect(st, visLeft, visTop, visRight, visBottom)) {
                renderStrokeToCanvas(c, st, project, page.panels, forcedPanelId = extras.ownerPanelId)
            }
        }

        if (extras.hasTonalOrBlurEffect()) {
            val pixels = IntArray(bmpW * bmpH)
            bmp.getPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)
            val blurR = if (extras.kvmMode == MangaKvmMode.BLUR) extras.blurRadiusPx * effectiveWorldScale else 0f
            MangaPixelOps.applyHslAndBlurArgb(
                pixels = pixels,
                width = bmpW,
                height = bmpH,
                hueDeg = extras.hueDeg,
                satDelta = extras.satDelta,
                lumDelta = extras.lumDelta,
                blurRadiusPx = blurR
            )
            bmp.setPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)
        }

        perLayerViewportCache.put(key, bmp)
        return bmp
    }

    /**
     * Composites visible layers into an exact 1:1 device-screen-resolution backing bitmap
     * evaluated directly from vector strokes at current zoom/pan/rotation.
     * Eliminates committed-stroke pixelation at any zoom level while preserving 60/120fps caching.
     */
    fun composeViewportBitmap(
        page: MangaPage,
        project: MangaProject,
        bmpW: Int,
        bmpH: Int,
        worldToBmpMatrix: android.graphics.Matrix,
        effectiveWorldScale: Float,
        cameraKey: String
    ): Bitmap {
        val safeW = bmpW.coerceAtLeast(16)
        val safeH = bmpH.coerceAtLeast(16)

        // Inverse-map screen corners to world page rect for O(1) stroke culling
        val inv = android.graphics.Matrix()
        var visLeft = 0f
        var visTop = 0f
        var visRight = page.widthPx.toFloat()
        var visBottom = page.heightPx.toFloat()
        if (worldToBmpMatrix.invert(inv)) {
            val pts = floatArrayOf(0f, 0f, safeW.toFloat(), 0f, 0f, safeH.toFloat(), safeW.toFloat(), safeH.toFloat())
            inv.mapPoints(pts)
            visLeft = minOf(pts[0], pts[2], pts[4], pts[6])
            visRight = maxOf(pts[0], pts[2], pts[4], pts[6])
            visTop = minOf(pts[1], pts[3], pts[5], pts[7])
            visBottom = maxOf(pts[1], pts[3], pts[5], pts[7])
        }

        val layerById = page.layers.associateBy { it.id }
        var needsCustomPixelBlend = false
        for (layer in page.layers) {
            if (!layer.isVisible) continue
            val ex = page.extrasFor(layer.id)
            if (ex.isFolder) continue
            val parentFolder = ex.parentFolderId?.let { layerById[it] }
            if (parentFolder != null && !parentFolder.isVisible) continue
            val effBlend = if (ex.blendMode != MangaBlendMode.NORMAL) ex.blendMode
            else if (layer.blendEffect != com.example.model.LayerBlendEffect.NORMAL) MangaBlendMode.fromLayerBlendEffect(layer.blendEffect)
            else parentFolder?.let { page.extrasFor(it.id).blendMode } ?: MangaBlendMode.NORMAL
            if (effBlend != MangaBlendMode.NORMAL || ex.kvmMode == MangaKvmMode.MASK) {
                needsCustomPixelBlend = true
                break
            }
        }

        val reversedIndices = page.layers.indices.reversed()
        if (!needsCustomPixelBlend) {
            val out = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
            out.eraseColor(Color.TRANSPARENT)
            val outCanvas = Canvas(out)
            val blitPaint = android.graphics.Paint()
            for (idx in reversedIndices) {
                val layer = page.layers[idx]
                val extras = page.extrasFor(layer.id)
                if (extras.isFolder || !layer.isVisible) continue
                val parentFolder = extras.parentFolderId?.let { layerById[it] }
                if (parentFolder != null && !parentFolder.isVisible) continue
                val effectiveOpacity = (layer.opacity * (parentFolder?.opacity ?: 1f)).coerceIn(0f, 1f)
                if (effectiveOpacity <= 0.005f || layer.strokes.isEmpty()) continue
                val layerBmp = getOrRasterizeViewportLayer(
                    layer, extras, page, project, safeW, safeH,
                    worldToBmpMatrix, visLeft, visTop, visRight, visBottom, effectiveWorldScale, cameraKey
                )
                if (!layerBmp.isRecycled) {
                    blitPaint.alpha = (effectiveOpacity * 255f).roundToInt().coerceIn(0, 255)
                    outCanvas.drawBitmap(layerBmp, 0f, 0f, blitPaint)
                }
            }
            return out
        }

        val total = safeW * safeH
        val dstPixels = IntArray(total) { Color.TRANSPARENT }
        var prevRasterPixels: IntArray? = null
        for (idx in reversedIndices) {
            val layer = page.layers[idx]
            val extras = page.extrasFor(layer.id)
            if (extras.isFolder || !layer.isVisible) continue
            val parentFolder = extras.parentFolderId?.let { layerById[it] }
            if (parentFolder != null && !parentFolder.isVisible) continue
            val folderExtras = parentFolder?.let { page.extrasFor(it.id) }
            val effectiveOpacity = (layer.opacity * (parentFolder?.opacity ?: 1f)).coerceIn(0f, 1f)
            if (effectiveOpacity <= 0.005f) continue

            val effectiveBlend = if (extras.blendMode != MangaBlendMode.NORMAL) {
                extras.blendMode
            } else if (layer.blendEffect != com.example.model.LayerBlendEffect.NORMAL) {
                MangaBlendMode.fromLayerBlendEffect(layer.blendEffect)
            } else {
                folderExtras?.blendMode ?: MangaBlendMode.NORMAL
            }

            val baseBmp = getOrRasterizeViewportLayer(
                layer, extras, page, project, safeW, safeH,
                worldToBmpMatrix, visLeft, visTop, visRight, visBottom, effectiveWorldScale, cameraKey
            )
            val srcPixels = IntArray(total)
            baseBmp.getPixels(srcPixels, 0, safeW, 0, 0, safeW, safeH)
            val maskBelow = if (extras.kvmMode == MangaKvmMode.MASK) prevRasterPixels else null
            MangaPixelOps.composeLayerArgb(
                dst = dstPixels,
                src = srcPixels,
                blendMode = effectiveBlend,
                layerAlpha = effectiveOpacity,
                maskBelow = maskBelow
            )
            if (extras.kvmMode != MangaKvmMode.MASK) {
                prevRasterPixels = srcPixels
            }
        }
        val out = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        out.setPixels(dstPixels, 0, safeW, 0, 0, safeW, safeH)
        return out
    }

    /**
     * Composites all visible layers of [page] bottom-to-top using Folders, 26 CSP Blend Modes,
     * KVM (Normal/Mask/Blur), HSL tonal adjustments, and optional live preview stroke injection.
     */
    fun composePageLayersBitmap(
        page: MangaPage,
        project: MangaProject,
        targetW: Int,
        targetH: Int,
        livePreviewLayerIndex: Int = -1,
        livePreviewStroke: DrawingStroke? = null,
        livePreviewForcedPanelId: String? = null
    ): Bitmap {
        val safeW = targetW.coerceAtLeast(16)
        val safeH = targetH.coerceAtLeast(16)
        val scale = safeW.toFloat() / page.widthPx.toFloat().coerceAtLeast(1f)
        val total = safeW * safeH
        val dstPixels = IntArray(total) { Color.TRANSPARENT }

        val layerById = page.layers.associateBy { it.id }
        var prevRasterPixels: IntArray? = null

        // `page.layers` is ordered top-to-bottom in UI; render bottom-to-top (`asReversed()`).
        val reversedIndices = page.layers.indices.reversed()
        for (idx in reversedIndices) {
            val layer = page.layers[idx]
            val extras = page.extrasFor(layer.id)
            if (extras.isFolder) continue
            if (!layer.isVisible) continue

            val parentFolder = extras.parentFolderId?.let { layerById[it] }
            if (parentFolder != null && !parentFolder.isVisible) continue

            val folderExtras = parentFolder?.let { page.extrasFor(it.id) }
            val effectiveOpacity = (layer.opacity * (parentFolder?.opacity ?: 1f)).coerceIn(0f, 1f)
            if (effectiveOpacity <= 0.005f) continue

            val effectiveBlend = if (extras.blendMode != MangaBlendMode.NORMAL) {
                extras.blendMode
            } else if (layer.blendEffect != com.example.model.LayerBlendEffect.NORMAL) {
                MangaBlendMode.fromLayerBlendEffect(layer.blendEffect)
            } else {
                folderExtras?.blendMode ?: MangaBlendMode.NORMAL
            }

            val baseBmp = getOrRasterizeSingleLayer(layer, extras, page, project, safeW, safeH, scale)
            val srcPixels = IntArray(total)
            baseBmp.getPixels(srcPixels, 0, safeW, 0, 0, safeW, safeH)

            if (idx == livePreviewLayerIndex && livePreviewStroke != null) {
                val liveBmp = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
                liveBmp.setPixels(srcPixels, 0, safeW, 0, 0, safeW, safeH)
                val lc = Canvas(liveBmp)
                lc.scale(scale, scale)
                renderStrokeToCanvas(lc, livePreviewStroke, project, page.panels, forcedPanelId = livePreviewForcedPanelId ?: extras.ownerPanelId)
                liveBmp.getPixels(srcPixels, 0, safeW, 0, 0, safeW, safeH)
                liveBmp.recycle()
            }

            val maskBelow = if (extras.kvmMode == MangaKvmMode.MASK) prevRasterPixels else null
            MangaPixelOps.composeLayerArgb(
                dst = dstPixels,
                src = srcPixels,
                blendMode = effectiveBlend,
                layerAlpha = effectiveOpacity,
                maskBelow = maskBelow
            )

            if (extras.kvmMode != MangaKvmMode.MASK) {
                prevRasterPixels = srcPixels
            }
        }

        val out = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        out.setPixels(dstPixels, 0, safeW, 0, 0, safeW, safeH)
        return out
    }
}
