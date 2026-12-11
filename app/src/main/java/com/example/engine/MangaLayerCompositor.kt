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

    fun clearCache() {
        perLayerRasterCache.evictAll()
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
                    stabilizerLevel = project.stabilizerLevel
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
