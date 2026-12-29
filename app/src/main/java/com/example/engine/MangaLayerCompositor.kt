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

    fun orderedPanels(panels: List<VectorPanelFrame>): List<VectorPanelFrame> =
        panels.sortedBy { it.zIndex }

    fun resolveStrokePanelId(
        stroke: DrawingStroke,
        extras: MangaLayerExtras,
        orderedPanels: List<VectorPanelFrame>
    ): String? {
        val explicit = extras.ownerPanelId
        if (explicit != null && orderedPanels.any { it.id == explicit }) {
            return explicit
        }
        val firstPt = stroke.points.firstOrNull() ?: return null
        return orderedPanels.lastOrNull { p ->
            p.clipStrokesInside && p.containsPoint(firstPt.x, firstPt.y)
        }?.id
    }

    private fun strokeIntersectsPanelBounds(stroke: DrawingStroke, panel: VectorPanelFrame): Boolean {
        if (panel.pointsX.isEmpty() || panel.pointsY.isEmpty() || stroke.points.isEmpty()) return false
        var pMinX = Float.MAX_VALUE; var pMaxX = -Float.MAX_VALUE
        var pMinY = Float.MAX_VALUE; var pMaxY = -Float.MAX_VALUE
        for (x in panel.pointsX) {
            if (x < pMinX) pMinX = x
            if (x > pMaxX) pMaxX = x
        }
        for (y in panel.pointsY) {
            if (y < pMinY) pMinY = y
            if (y > pMaxY) pMaxY = y
        }
        return strokeIntersectsRect(stroke, pMinX, pMinY, pMaxX, pMaxY)
    }

    private fun shouldIncludeStrokeInPass(
        stroke: DrawingStroke,
        extras: MangaLayerExtras,
        sortedPanels: List<VectorPanelFrame>,
        filterPanelId: String?,
        filterUnownedOnly: Boolean
    ): Boolean {
        if (filterPanelId == null && !filterUnownedOnly) return true
        // Eraser strokes without an explicit owner panel must erase inside every panel they cross
        // (clipped strictly to each panel's path) AND on the global background pass.
        if (stroke.tool == ToolType.ERASER && extras.ownerPanelId == null) {
            if (filterUnownedOnly) return true
            val panel = sortedPanels.firstOrNull { it.id == filterPanelId } ?: return false
            return strokeIntersectsPanelBounds(stroke, panel)
        }
        val owner = resolveStrokePanelId(stroke, extras, sortedPanels)
        if (filterPanelId != null) return owner == filterPanelId
        return owner == null
    }

    fun renderStrokeToCanvas(
        canvas: Canvas,
        stroke: DrawingStroke,
        project: MangaProject,
        panels: List<VectorPanelFrame>,
        forcedPanelId: String? = null
    ) {
        val sortedPanels = orderedPanels(panels)
        val explicitPanel = forcedPanelId?.let { pid -> sortedPanels.firstOrNull { it.id == pid } }
        val enclosingPanel = explicitPanel ?: if (stroke.tool == ToolType.ERASER) {
            null
        } else {
            sortedPanels.lastOrNull { p ->
                p.clipStrokesInside && stroke.points.firstOrNull()?.let { pt -> p.containsPoint(pt.x, pt.y) } == true
            }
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

    private fun drawPanelBackingAndBorder(
        canvas: Canvas,
        panel: VectorPanelFrame,
        page: MangaPage,
        project: MangaProject,
        worldToTargetMatrix: android.graphics.Matrix?,
        drawBorder: Boolean
    ) {
        val path = MangaPanelEngine.buildPanelPath(panel)
        if (panel.opaqueBackground) {
            canvas.save()
            if (worldToTargetMatrix != null) {
                canvas.concat(worldToTargetMatrix)
            }
            canvas.clipPath(path)
            val bg = project.effectivePaperBackground()
            if (bg.style == com.example.model.CanvasBackgroundStyle.TRANSPARENTE) {
                val clearPaint = android.graphics.Paint().apply {
                    style = android.graphics.Paint.Style.FILL
                    xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
                }
                canvas.drawRect(0f, 0f, page.widthPx.toFloat(), page.heightPx.toFloat(), clearPaint)
            } else {
                PaperTextureEngine.drawBackgroundSettingsToCanvas(
                    canvas = canvas,
                    width = page.widthPx.toFloat(),
                    height = page.heightPx.toFloat(),
                    bg = bg,
                    drawCheckerboardWhenTransparent = false
                )
            }
            canvas.restore()
        }
        if (drawBorder) {
            canvas.save()
            if (worldToTargetMatrix != null) {
                canvas.concat(worldToTargetMatrix)
            }
            val pPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = panel.borderWidth
                strokeJoin = android.graphics.Paint.Join.MITER
                color = panel.borderColor.toInt()
            }
            canvas.drawPath(path, pPaint)
            canvas.restore()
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
        scale: Float,
        filterPanelId: String? = null,
        filterUnownedOnly: Boolean = false
    ): Bitmap {
        val sortedPanels = orderedPanels(page.panels)
        val panelsSig = sortedPanels.joinToString(";") { p -> "${p.id}:${p.zIndex}:${p.clipStrokesInside}" }
        val scopeTag = when {
            filterPanelId != null -> "p:$filterPanelId"
            filterUnownedOnly -> "global"
            else -> "all"
        }
        val layerHash = KodanimaGraphicsEngine.computeLayerContentHash(layer)
        val key = "${page.id}:${layer.id}:$layerHash:${bmpW}x${bmpH}:$scopeTag:" +
            "${project.crispOneBitInk}:${project.halftoneLpi}:${project.stabilizerLevel}:" +
            "$panelsSig:${extras.ownerPanelId.orEmpty()}:${extras.kvmMode.id}:${extras.blurRadiusPx}:" +
            "${extras.hueDeg}:${extras.satDelta}:${extras.lumDelta}"

        perLayerRasterCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }

        val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.TRANSPARENT)
        val c = Canvas(bmp)
        c.scale(scale, scale)
        for (st in layer.strokes) {
            if (!shouldIncludeStrokeInPass(st, extras, sortedPanels, filterPanelId, filterUnownedOnly)) continue
            renderStrokeToCanvas(c, st, project, sortedPanels, forcedPanelId = filterPanelId ?: extras.ownerPanelId)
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
        sortedPanels: List<VectorPanelFrame>,
        bmpW: Int,
        bmpH: Int,
        worldToBmpMatrix: android.graphics.Matrix,
        visLeft: Float,
        visTop: Float,
        visRight: Float,
        visBottom: Float,
        effectiveWorldScale: Float,
        cameraKey: String,
        filterPanelId: String? = null,
        filterUnownedOnly: Boolean = false
    ): Bitmap {
        val scopeTag = when {
            filterPanelId != null -> "p:$filterPanelId"
            filterUnownedOnly -> "global"
            else -> "all"
        }
        val layerHash = KodanimaGraphicsEngine.computeLayerContentHash(layer)
        val panelsSig = sortedPanels.joinToString(";") { p ->
            "${p.id}:${p.zIndex}:${p.pointsX.size}:${p.pointsX.firstOrNull()}:${p.clipStrokesInside}"
        }
        val key = "vp:${page.id}:${layer.id}:$layerHash:${bmpW}x${bmpH}:$cameraKey:$scopeTag:" +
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
            if (!strokeIntersectsRect(st, visLeft, visTop, visRight, visBottom)) continue
            if (!shouldIncludeStrokeInPass(st, extras, sortedPanels, filterPanelId, filterUnownedOnly)) continue
            renderStrokeToCanvas(c, st, project, sortedPanels, forcedPanelId = filterPanelId ?: extras.ownerPanelId)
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

    private fun compositeLayerSubsetInto(
        outCanvas: Canvas,
        outPixels: IntArray?,
        page: MangaPage,
        project: MangaProject,
        sortedPanels: List<VectorPanelFrame>,
        layerById: Map<String, Layer>,
        needsCustomPixelBlend: Boolean,
        safeW: Int,
        safeH: Int,
        worldToBmpMatrix: android.graphics.Matrix,
        visLeft: Float,
        visTop: Float,
        visRight: Float,
        visBottom: Float,
        effectiveWorldScale: Float,
        cameraKey: String,
        filterPanelId: String?,
        filterUnownedOnly: Boolean
    ) {
        val reversedIndices = page.layers.indices.reversed()
        val blitPaint = android.graphics.Paint()
        val total = safeW * safeH
        var prevRasterPixels: IntArray? = null

        for (idx in reversedIndices) {
            val layer = page.layers[idx]
            val extras = page.extrasFor(layer.id)
            if (extras.isFolder || !layer.isVisible) continue
            val parentFolder = extras.parentFolderId?.let { layerById[it] }
            if (parentFolder != null && !parentFolder.isVisible) continue
            val effectiveOpacity = (layer.opacity * (parentFolder?.opacity ?: 1f)).coerceIn(0f, 1f)
            if (effectiveOpacity <= 0.005f || layer.strokes.isEmpty()) continue

            val layerBmp = getOrRasterizeViewportLayer(
                layer, extras, page, project, sortedPanels, safeW, safeH,
                worldToBmpMatrix, visLeft, visTop, visRight, visBottom, effectiveWorldScale, cameraKey,
                filterPanelId = filterPanelId,
                filterUnownedOnly = filterUnownedOnly
            )
            if (!needsCustomPixelBlend || outPixels == null) {
                if (!layerBmp.isRecycled) {
                    blitPaint.alpha = (effectiveOpacity * 255f).roundToInt().coerceIn(0, 255)
                    outCanvas.drawBitmap(layerBmp, 0f, 0f, blitPaint)
                }
            } else {
                val folderExtras = parentFolder?.let { page.extrasFor(it.id) }
                val effectiveBlend = if (extras.blendMode != MangaBlendMode.NORMAL) {
                    extras.blendMode
                } else if (layer.blendEffect != com.example.model.LayerBlendEffect.NORMAL) {
                    MangaBlendMode.fromLayerBlendEffect(layer.blendEffect)
                } else {
                    folderExtras?.blendMode ?: MangaBlendMode.NORMAL
                }
                val srcPixels = IntArray(total)
                layerBmp.getPixels(srcPixels, 0, safeW, 0, 0, safeW, safeH)
                val maskBelow = if (extras.kvmMode == MangaKvmMode.MASK) prevRasterPixels else null
                MangaPixelOps.composeLayerArgb(
                    dst = outPixels,
                    src = srcPixels,
                    blendMode = effectiveBlend,
                    layerAlpha = effectiveOpacity,
                    maskBelow = maskBelow
                )
                if (extras.kvmMode != MangaKvmMode.MASK) {
                    prevRasterPixels = srcPixels
                }
            }
        }
    }

    /**
     * Composites visible layers and overlapping Koma panels into an exact 1:1 device-screen-resolution
     * backing bitmap evaluated directly from vector strokes at current zoom/pan/rotation.
     * Overlapping Komas render in ascending `zIndex` order with opaque backing paper so lower panels
     * never bleed through or cancel upper panels.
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
        val sortedPanels = orderedPanels(page.panels)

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

        val out = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        out.eraseColor(Color.TRANSPARENT)
        val outCanvas = Canvas(out)

        if (sortedPanels.isEmpty()) {
            val dstPixels = if (needsCustomPixelBlend) IntArray(safeW * safeH) { Color.TRANSPARENT } else null
            compositeLayerSubsetInto(
                outCanvas, dstPixels, page, project, sortedPanels, layerById, needsCustomPixelBlend,
                safeW, safeH, worldToBmpMatrix, visLeft, visTop, visRight, visBottom,
                effectiveWorldScale, cameraKey, filterPanelId = null, filterUnownedOnly = false
            )
            if (dstPixels != null) {
                out.setPixels(dstPixels, 0, safeW, 0, 0, safeW, safeH)
            }
            return out
        }

        // 1. Base global strokes outside any Koma panel
        val globalPixels = if (needsCustomPixelBlend) IntArray(safeW * safeH) { Color.TRANSPARENT } else null
        compositeLayerSubsetInto(
            outCanvas, globalPixels, page, project, sortedPanels, layerById, needsCustomPixelBlend,
            safeW, safeH, worldToBmpMatrix, visLeft, visTop, visRight, visBottom,
            effectiveWorldScale, cameraKey, filterPanelId = null, filterUnownedOnly = true
        )
        if (globalPixels != null) {
            out.setPixels(globalPixels, 0, safeW, 0, 0, safeW, safeH)
        }

        // 2. Render each Koma in ascending Z-order: opaque paper backing -> clipped panel art -> border
        for (panel in sortedPanels) {
            drawPanelBackingAndBorder(outCanvas, panel, page, project, worldToBmpMatrix, drawBorder = false)

            val panelHasStrokes = page.layers.any { l ->
                l.isVisible && !page.extrasFor(l.id).isFolder && l.strokes.any { st ->
                    shouldIncludeStrokeInPass(st, page.extrasFor(l.id), sortedPanels, filterPanelId = panel.id, filterUnownedOnly = false)
                }
            }
            if (panelHasStrokes) {
                outCanvas.save()
                outCanvas.concat(worldToBmpMatrix)
                outCanvas.clipPath(MangaPanelEngine.buildPanelPath(panel))
                // Undo matrix concatenation before blitting pre-transformed viewport layer bitmaps
                val invMat = android.graphics.Matrix()
                if (worldToBmpMatrix.invert(invMat)) {
                    outCanvas.concat(invMat)
                    if (!needsCustomPixelBlend) {
                        compositeLayerSubsetInto(
                            outCanvas, null, page, project, sortedPanels, layerById, false,
                            safeW, safeH, worldToBmpMatrix, visLeft, visTop, visRight, visBottom,
                            effectiveWorldScale, cameraKey, filterPanelId = panel.id, filterUnownedOnly = false
                        )
                    } else {
                        val panelDst = IntArray(safeW * safeH) { Color.TRANSPARENT }
                        val dummyCanvas = Canvas()
                        compositeLayerSubsetInto(
                            dummyCanvas, panelDst, page, project, sortedPanels, layerById, true,
                            safeW, safeH, worldToBmpMatrix, visLeft, visTop, visRight, visBottom,
                            effectiveWorldScale, cameraKey, filterPanelId = panel.id, filterUnownedOnly = false
                        )
                        val panelBmp = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
                        panelBmp.setPixels(panelDst, 0, safeW, 0, 0, safeW, safeH)
                        outCanvas.drawBitmap(panelBmp, 0f, 0f, null)
                        panelBmp.recycle()
                    }
                }
                outCanvas.restore()
            }

            drawPanelBackingAndBorder(
                outCanvas,
                panel.copy(opaqueBackground = false),
                page,
                project,
                worldToBmpMatrix,
                drawBorder = true
            )
        }
        return out
    }

    /**
     * Composites all visible layers of [page] bottom-to-top using Folders, 26 CSP Blend Modes,
     * KVM (Normal/Mask/Blur), HSL tonal adjustments, and Z-ordered opaque Koma panel isolation.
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
        val sortedPanels = orderedPanels(page.panels)
        val total = safeW * safeH
        val layerById = page.layers.associateBy { it.id }

        fun composeSubsetPixels(filterPanelId: String?, filterUnownedOnly: Boolean): IntArray {
            val dstPixels = IntArray(total) { Color.TRANSPARENT }
            var prevRasterPixels: IntArray? = null
            val reversedIndices = page.layers.indices.reversed()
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

                val baseBmp = getOrRasterizeSingleLayer(
                    layer, extras, page, project, safeW, safeH, scale,
                    filterPanelId = filterPanelId,
                    filterUnownedOnly = filterUnownedOnly
                )
                val srcPixels = IntArray(total)
                baseBmp.getPixels(srcPixels, 0, safeW, 0, 0, safeW, safeH)

                if (idx == livePreviewLayerIndex && livePreviewStroke != null &&
                    shouldIncludeStrokeInPass(
                        livePreviewStroke,
                        extras,
                        sortedPanels,
                        filterPanelId = filterPanelId,
                        filterUnownedOnly = filterUnownedOnly
                    )
                ) {
                    val liveBmp = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
                    liveBmp.setPixels(srcPixels, 0, safeW, 0, 0, safeW, safeH)
                    val lc = Canvas(liveBmp)
                    lc.scale(scale, scale)
                    renderStrokeToCanvas(lc, livePreviewStroke, project, sortedPanels, forcedPanelId = filterPanelId ?: livePreviewForcedPanelId ?: extras.ownerPanelId)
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
            return dstPixels
        }

        if (sortedPanels.isEmpty()) {
            val out = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
            out.setPixels(composeSubsetPixels(null, false), 0, safeW, 0, 0, safeW, safeH)
            return out
        }

        val out = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        out.setPixels(composeSubsetPixels(null, true), 0, safeW, 0, 0, safeW, safeH)
        val outCanvas = Canvas(out)
        val scaleMat = android.graphics.Matrix().apply { postScale(scale, scale) }

        for (panel in sortedPanels) {
            drawPanelBackingAndBorder(outCanvas, panel, page, project, scaleMat, drawBorder = false)
            val panelDst = composeSubsetPixels(panel.id, false)
            val panelBmp = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
            panelBmp.setPixels(panelDst, 0, safeW, 0, 0, safeW, safeH)
            outCanvas.save()
            outCanvas.concat(scaleMat)
            outCanvas.clipPath(MangaPanelEngine.buildPanelPath(panel))
            val invMat = android.graphics.Matrix()
            if (scaleMat.invert(invMat)) {
                outCanvas.concat(invMat)
                outCanvas.drawBitmap(panelBmp, 0f, 0f, null)
            }
            outCanvas.restore()
            panelBmp.recycle()
            drawPanelBackingAndBorder(outCanvas, panel.copy(opaqueBackground = false), page, project, scaleMat, drawBorder = true)
        }
        return out
    }
}
