package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import com.example.model.AnimationProject
import com.example.model.AntiAliasingMode
import com.example.model.ExportSettings
import com.example.model.ResolvedExportDimensions
import com.example.model.Toggleable
import kotlin.math.max

/**
 * Deterministic frame renderer decoupled cleanly from UI Views, WindowMetrics, and screen density.
 * Renders at exact logical/resolved dimensions using pooled Bitmaps and strict opt-in filter control.
 */
object FrameRenderer {

    fun renderFrame(
        project: AnimationProject,
        tickFloat: Float,
        dims: ResolvedExportDimensions,
        settings: ExportSettings,
        targetBitmap: Bitmap,
        drawSkyWhenTransparent: Boolean,
        prevAaPixels: IntArray? = null,
        outCurrentPixels: IntArray? = null
    ): Bitmap {
        val aaMode = when (val aa = settings.filters.antiAliasing) {
            is Toggleable.Enabled -> aa.value
            Toggleable.Disabled -> AntiAliasingMode.NONE
        }
        val smoothBlit = settings.filters.hasAnyVisualFilter() || aaMode != AntiAliasingMode.NONE
        val useCamera = dims.cameraActive && settings.resolutionSource == com.example.model.ResolutionSource.CAMERA
        val has3DObjects = project.camera3D.scene3DObjects.any { it.isVisible && it.meshAssetPath.isNotBlank() }

        val needsLogicalTemp = dims.logicalWidth != dims.outputWidth ||
            dims.logicalHeight != dims.outputHeight ||
            dims.paddedForYuv420

        val baseTick = tickFloat.toInt().coerceAtLeast(0)
        val composed = TimelineTrackEngine.composeFrameAtTick(
            project = project,
            tick = baseTick,
            activeLayerIndex = 0,
            fallbackFrameIndex = 0
        )

        val rawBitmap = if (needsLogicalTemp) {
            val logicalBmp = KodanimaBitmapPool.acquire(
                dims.logicalWidth,
                dims.logicalHeight,
                Bitmap.Config.ARGB_8888,
                Color.TRANSPARENT
            )
            try {
                renderCoreToBitmap(
                    project = project,
                    composed = composed,
                    tickFloat = tickFloat,
                    baseTick = baseTick,
                    targetBmp = logicalBmp,
                    useCamera = useCamera,
                    has3DObjects = has3DObjects,
                    drawSkyWhenTransparent = drawSkyWhenTransparent,
                    applyFilterSmoothing = smoothBlit
                )
                val srcPx = IntArray(dims.logicalWidth * dims.logicalHeight)
                logicalBmp.getPixels(srcPx, 0, dims.logicalWidth, 0, 0, dims.logicalWidth, dims.logicalHeight)

                // Apply opt-in scale/filters to exact outputWidth x outputHeight
                val processedPx = RustExportEngine.processPixelsArgb(
                    srcArgb = srcPx,
                    srcW = dims.logicalWidth,
                    srcH = dims.logicalHeight,
                    dstW = dims.outputWidth,
                    dstH = dims.outputHeight,
                    filters = settings.filters
                )

                // Place onto targetBitmap (dims.encodedWidth x dims.encodedHeight) with explicit edge padding
                val paddedPx = if (dims.paddedForYuv420) {
                    padEdgeExtendArgb(processedPx, dims.outputWidth, dims.outputHeight, dims.encodedWidth, dims.encodedHeight)
                } else {
                    processedPx
                }
                targetBitmap.setPixels(paddedPx, 0, dims.encodedWidth, 0, 0, dims.encodedWidth, dims.encodedHeight)
            } finally {
                KodanimaBitmapPool.release(logicalBmp)
            }
            targetBitmap
        } else {
            renderCoreToBitmap(
                project = project,
                composed = composed,
                tickFloat = tickFloat,
                baseTick = baseTick,
                targetBmp = targetBitmap,
                useCamera = useCamera,
                has3DObjects = has3DObjects,
                drawSkyWhenTransparent = drawSkyWhenTransparent,
                applyFilterSmoothing = smoothBlit
            )
            if (settings.filters.hasAnyVisualFilter()) {
                val px = IntArray(dims.encodedWidth * dims.encodedHeight)
                targetBitmap.getPixels(px, 0, dims.encodedWidth, 0, 0, dims.encodedWidth, dims.encodedHeight)
                val processed = RustExportEngine.processPixelsArgb(
                    srcArgb = px,
                    srcW = dims.encodedWidth,
                    srcH = dims.encodedHeight,
                    dstW = dims.encodedWidth,
                    dstH = dims.encodedHeight,
                    filters = settings.filters
                )
                if (processed !== px) {
                    targetBitmap.setPixels(processed, 0, dims.encodedWidth, 0, 0, dims.encodedWidth, dims.encodedHeight)
                }
            }
            targetBitmap
        }

        val finalBmp = if (aaMode != AntiAliasingMode.NONE) {
            RenderEnhancementEngine.applyAntiAliasing(rawBitmap, prevAaPixels, aaMode)
        } else {
            rawBitmap
        }

        if (outCurrentPixels != null && outCurrentPixels.size == finalBmp.width * finalBmp.height) {
            finalBmp.getPixels(outCurrentPixels, 0, finalBmp.width, 0, 0, finalBmp.width, finalBmp.height)
        }

        return finalBmp
    }

    private fun renderCoreToBitmap(
        project: AnimationProject,
        composed: com.example.model.Frame,
        tickFloat: Float,
        baseTick: Int,
        targetBmp: Bitmap,
        useCamera: Boolean,
        has3DObjects: Boolean,
        drawSkyWhenTransparent: Boolean,
        applyFilterSmoothing: Boolean
    ) {
        if (useCamera || has3DObjects || project.camera3D.postEffects.hasAnyEffect() || project.canvasBackground.show3DInCanvas) {
            Camera3DEngine.renderFrameWithCameraAndEffects(
                frame = composed,
                settings = project.camera3D,
                frameIndex = baseTick,
                projectWidth = project.resolution.width,
                projectHeight = project.resolution.height,
                targetBitmap = targetBmp,
                cropToCamera = useCamera,
                background = project.canvasBackground,
                renderTransparentAsSky = drawSkyWhenTransparent,
                tickFloat = tickFloat,
                fps = max(1, project.fps),
                project = project,
                applyFilterSmoothing = applyFilterSmoothing
            )
        } else {
            KodanimaGraphicsEngine.drawFrameToBitmap(
                frame = composed,
                targetBitmap = targetBmp,
                clearBitmap = true,
                background = project.canvasBackground,
                drawSkyWhenTransparent = drawSkyWhenTransparent,
                project = project,
                tickFloat = tickFloat,
                applyFilterSmoothing = applyFilterSmoothing
            )
        }
    }

    fun padEdgeExtendArgb(
        src: IntArray,
        srcW: Int,
        srcH: Int,
        dstW: Int,
        dstH: Int
    ): IntArray {
        if (srcW == dstW && srcH == dstH) return src
        val out = IntArray(dstW * dstH)
        for (y in 0 until dstH) {
            val sy = y.coerceAtMost(srcH - 1)
            val sRow = sy * srcW
            val dRow = y * dstW
            for (x in 0 until dstW) {
                val sx = x.coerceAtMost(srcW - 1)
                out[dRow + x] = src[sRow + sx]
            }
        }
        return out
    }
}
