package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.view.Surface
import com.example.model.AnimationProject
import com.example.model.AntiAliasingMode
import com.example.model.RenderEnhancementSettings
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Native Android Hardware-Accelerated Video Renderer for Kodanima Studio.
 * Supports MP4 (H.264 AVC), WebM (VP9/VP8), PNG/TIFF ZIP Frame Packs,
 * custom output resolutions, QLV Anti-Aliasing (FXAA/SMAA/TAA), and FPS interpolation.
 */
object AndroidVideoRenderer {

    suspend fun renderToMp4(
        context: Context,
        project: AnimationProject,
        cropToCamera: Boolean = true,
        enhancement: RenderEnhancementSettings = project.renderEnhancement,
        onProgress: (Float, String) -> Unit
    ): File = renderVideoInternal(
        context = context,
        project = project,
        cropToCamera = cropToCamera,
        enhancement = enhancement,
        isWebm = false,
        onProgress = onProgress
    )

    suspend fun renderToWebm(
        context: Context,
        project: AnimationProject,
        cropToCamera: Boolean = true,
        enhancement: RenderEnhancementSettings = project.renderEnhancement,
        onProgress: (Float, String) -> Unit
    ): File = renderVideoInternal(
        context = context,
        project = project,
        cropToCamera = cropToCamera,
        enhancement = enhancement,
        isWebm = true,
        onProgress = onProgress
    )

    private suspend fun renderVideoInternal(
        context: Context,
        project: AnimationProject,
        cropToCamera: Boolean,
        enhancement: RenderEnhancementSettings,
        isWebm: Boolean,
        onProgress: (Float, String) -> Unit
    ): File = withContext(KodanimaDispatchers.backgroundRender) {
        val useCameraCrop = cropToCamera && project.camera3D.isEnabled
        val has3DObjects = project.camera3D.scene3DObjects.any { it.isVisible && it.meshAssetPath.isNotBlank() }

        val targetW = enhancement.width.takeIf { it >= 160 }
            ?: (if (useCameraCrop) project.camera3D.captureWidth else project.resolution.width)
        val targetH = enhancement.height.takeIf { it >= 160 }
            ?: (if (useCameraCrop) project.camera3D.captureHeight else project.resolution.height)

        val longEdge = max(targetW, targetH)
        val scaleDown = if (longEdge > 2160) 2160f / longEdge.toFloat() else 1f
        var width = ((targetW * scaleDown).toInt().coerceIn(160, 2160)) and 1.inv()
        var height = ((targetH * scaleDown).toInt().coerceIn(160, 2160)) and 1.inv()
        if (width < 160) width = 160
        if (height < 160) height = 160

        val baseFps = max(1, min(60, project.fps))
        val fps = if (enhancement.fpsInterpolationEnabled) {
            max(baseFps, min(60, enhancement.targetFps.coerceAtLeast(baseFps * 2)))
        } else baseFps
        val bitRate = ((width.toLong() * height.toLong() * fps.coerceIn(12, 60) * 0.24f)).toInt()
            .coerceIn(6_000_000, 28_000_000)

        val safeBase = project.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "kodanima" }
        val exportDir = File(context.cacheDir, "exports").apply { if (!exists()) mkdirs() }
        val ext = if (isWebm) "webm" else "mp4"
        val outputFile = File(exportDir, "${safeBase}_kodanima.$ext")
        if (outputFile.exists()) outputFile.delete()

        val mimeCandidates = if (isWebm) {
            listOf(MediaFormat.MIMETYPE_VIDEO_VP9, MediaFormat.MIMETYPE_VIDEO_VP8)
        } else {
            listOf(MediaFormat.MIMETYPE_VIDEO_AVC)
        }

        var encoder: MediaCodec? = null
        var selectedMime = mimeCandidates.first()
        var inputSurface: Surface? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var pooledFrameBitmap: Bitmap? = null
        var prevAaPixels: IntArray? = null
        var prevTickBmp: Bitmap? = null
        val blitPaint = android.graphics.Paint(
            android.graphics.Paint.ANTI_ALIAS_FLAG or
                android.graphics.Paint.FILTER_BITMAP_FLAG or
                android.graphics.Paint.DITHER_FLAG
        )

        try {
            var lastErr: Throwable? = null
            for (mime in mimeCandidates) {
                try {
                    val format = MediaFormat.createVideoFormat(mime, width, height).apply {
                        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                        setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
                        setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                        runCatching {
                            setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                        }
                    }
                    val enc = MediaCodec.createEncoderByType(mime)
                    enc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    encoder = enc
                    selectedMime = mime
                    break
                } catch (t: Throwable) {
                    lastErr = t
                }
            }
            val activeEncoder = encoder ?: throw IllegalStateException(
                "Codificador $selectedMime indisponível: ${lastErr?.localizedMessage}"
            )
            inputSurface = activeEncoder.createInputSurface()
            activeEncoder.start()

            val muxerFmt = if (isWebm) {
                MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
            } else {
                MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            }
            muxer = MediaMuxer(outputFile.absolutePath, muxerFmt)
            var trackIndex = -1
            val bufferInfo = MediaCodec.BufferInfo()
            val totalTicks = TimelineTrackEngine.computeTotalTicks(project, includeCameraRunway = useCameraCrop || has3DObjects)
            val subSteps = if (enhancement.fpsInterpolationEnabled && totalTicks > 1) 2 else 1

            fun drainEncoder(endOfStream: Boolean) {
                val mx = muxer ?: return
                val timeoutUs = if (endOfStream) 10_000L else 1_000L
                while (true) {
                    val encoderStatus = activeEncoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
                    if (encoderStatus == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        if (!endOfStream) break
                    } else if (encoderStatus == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (muxerStarted) throw RuntimeException("Format changed twice")
                        trackIndex = mx.addTrack(activeEncoder.outputFormat)
                        mx.start()
                        muxerStarted = true
                    } else if (encoderStatus >= 0) {
                        val encodedData = activeEncoder.getOutputBuffer(encoderStatus)
                            ?: throw RuntimeException("encoderOutputBuffer $encoderStatus was null")
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                            bufferInfo.size = 0
                        }
                        if (bufferInfo.size != 0) {
                            if (!muxerStarted) throw RuntimeException("Muxer hasn't started")
                            encodedData.position(bufferInfo.offset)
                            encodedData.limit(bufferInfo.offset + bufferInfo.size)
                            mx.writeSampleData(trackIndex, encodedData, bufferInfo)
                        }
                        activeEncoder.releaseOutputBuffer(encoderStatus, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
            }

            fun renderTickToBitmap(tickFloat: Float, targetBmp: Bitmap) {
                val baseTick = tickFloat.toInt().coerceIn(0, max(0, totalTicks - 1))
                val frame = TimelineTrackEngine.composeFrameAtTick(project, baseTick, activeLayerIndex = 0, fallbackFrameIndex = 0)
                if (useCameraCrop || has3DObjects || project.camera3D.postEffects.hasAnyEffect() || project.canvasBackground.show3DInCanvas) {
                    Camera3DEngine.renderFrameWithCameraAndEffects(
                        frame = frame,
                        settings = project.camera3D,
                        frameIndex = baseTick,
                        projectWidth = project.resolution.width,
                        projectHeight = project.resolution.height,
                        targetBitmap = targetBmp,
                        cropToCamera = useCameraCrop,
                        background = project.canvasBackground,
                        renderTransparentAsSky = true,
                        tickFloat = tickFloat,
                        fps = fps,
                        project = project
                    )
                } else {
                    KodanimaGraphicsEngine.drawFrameToBitmap(
                        frame = frame,
                        targetBitmap = targetBmp,
                        clearBitmap = true,
                        background = project.canvasBackground,
                        drawSkyWhenTransparent = true,
                        project = project,
                        tickFloat = tickFloat
                    )
                }
            }

            fun postFrameToSurface(bmp: Bitmap) {
                var finalBmp = bmp
                if (enhancement.antiAliasing != AntiAliasingMode.NONE) {
                    val aaBmp = RenderEnhancementEngine.applyAntiAliasing(bmp, prevAaPixels, enhancement.antiAliasing)
                    val pix = IntArray(width * height)
                    aaBmp.getPixels(pix, 0, width, 0, 0, width, height)
                    prevAaPixels = pix
                    finalBmp = aaBmp
                }
                drainEncoder(false)
                val surface = inputSurface!!
                val dstRect = android.graphics.Rect(0, 0, width, height)
                val canvas: Canvas = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    try { surface.lockHardwareCanvas() } catch (_: Throwable) { surface.lockCanvas(null) }
                } else {
                    surface.lockCanvas(null)
                }
                try {
                    canvas.drawBitmap(finalBmp, null, dstRect, blitPaint)
                } finally {
                    surface.unlockCanvasAndPost(canvas)
                }
                if (finalBmp !== bmp && !finalBmp.isRecycled) finalBmp.recycle()
            }

            pooledFrameBitmap = KodanimaBitmapPool.acquire(width, height, Bitmap.Config.ARGB_8888, Color.WHITE)
            if (subSteps > 1) {
                prevTickBmp = KodanimaBitmapPool.acquire(width, height, Bitmap.Config.ARGB_8888, Color.WHITE)
            }

            for (tick in 0 until totalTicks) {
                onProgress(
                    0.1f + 0.72f * (tick.toFloat() / totalTicks.coerceAtLeast(1)),
                    "Codificando quadro ${tick + 1}/$totalTicks (${ext.uppercase()})..."
                )
                renderTickToBitmap(tick.toFloat(), pooledFrameBitmap)

                if (subSteps > 1 && tick > 0 && prevTickBmp != null) {
                    val midBmp = RenderEnhancementEngine.interpolateFrames(prevTickBmp, pooledFrameBitmap, 0.5f)
                    try {
                        postFrameToSurface(midBmp)
                    } finally {
                        if (!midBmp.isRecycled) midBmp.recycle()
                    }
                }
                postFrameToSurface(pooledFrameBitmap)

                if (prevTickBmp != null) {
                    val cPrev = Canvas(prevTickBmp)
                    cPrev.drawBitmap(pooledFrameBitmap, 0f, 0f, null)
                }
            }

            onProgress(0.88f, "Finalizando vídeo ${ext.uppercase()}...")
            activeEncoder.signalEndOfInputStream()
            drainEncoder(true)
        } finally {
            KodanimaBitmapPool.release(pooledFrameBitmap)
            KodanimaBitmapPool.release(prevTickBmp)
            try { encoder?.stop() } catch (_: Throwable) {}
            try { encoder?.release() } catch (_: Throwable) {}
            try { inputSurface?.release() } catch (_: Throwable) {}
            if (muxerStarted) {
                try { muxer?.stop() } catch (_: Throwable) {}
            }
            try { muxer?.release() } catch (_: Throwable) {}
        }

        onProgress(1.0f, "${ext.uppercase()} concluído com sucesso!")
        outputFile
    }

    suspend fun exportFramePackZip(
        context: Context,
        project: AnimationProject,
        cropToCamera: Boolean = true,
        asTiff: Boolean = false,
        enhancement: RenderEnhancementSettings = project.renderEnhancement,
        onProgress: (Float, String) -> Unit
    ): File = withContext(KodanimaDispatchers.backgroundRender) {
        val safeBase = project.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "kodanima" }
        val exportDir = File(context.cacheDir, "exports").apply { if (!exists()) mkdirs() }
        val suffix = if (asTiff) "quadros_tiff" else "quadros_png"
        val zipFile = File(exportDir, "${safeBase}_$suffix.zip")
        if (zipFile.exists()) zipFile.delete()

        val useCameraCrop = cropToCamera && project.camera3D.isEnabled
        val has3DObjects = project.camera3D.scene3DObjects.any { it.isVisible && it.meshAssetPath.isNotBlank() }
        val baseW = enhancement.width.takeIf { it >= 160 }
            ?: (if (useCameraCrop) project.camera3D.captureWidth else project.resolution.width)
        val baseH = enhancement.height.takeIf { it >= 160 }
            ?: (if (useCameraCrop) project.camera3D.captureHeight else project.resolution.height)
        val w = baseW.coerceIn(160, 4096)
        val h = baseH.coerceIn(160, 4096)
        val scratchBmp = KodanimaBitmapPool.acquire(w, h, Bitmap.Config.ARGB_8888, Color.TRANSPARENT)
        var prevAaPixels: IntArray? = null

        try {
            ZipOutputStream(FileOutputStream(zipFile)).use { zipOut ->
                val totalTicks = TimelineTrackEngine.computeTotalTicks(project, includeCameraRunway = useCameraCrop || has3DObjects)
                val exportFps = max(1, min(60, project.fps))
                for (tick in 0 until totalTicks) {
                    onProgress(
                        0.1f + 0.8f * (tick.toFloat() / totalTicks.coerceAtLeast(1)),
                        "Compactando quadro ${tick + 1}/$totalTicks (${if (asTiff) "TIFF" else "PNG"})..."
                    )
                    val frame = TimelineTrackEngine.composeFrameAtTick(project, tick, activeLayerIndex = 0, fallbackFrameIndex = 0)
                    if (useCameraCrop || has3DObjects || project.camera3D.postEffects.hasAnyEffect() || project.canvasBackground.show3DInCanvas) {
                        Camera3DEngine.renderFrameWithCameraAndEffects(
                            frame = frame,
                            settings = project.camera3D,
                            frameIndex = tick,
                            projectWidth = project.resolution.width,
                            projectHeight = project.resolution.height,
                            targetBitmap = scratchBmp,
                            cropToCamera = useCameraCrop,
                            background = project.canvasBackground,
                            renderTransparentAsSky = false,
                            tickFloat = tick.toFloat(),
                            fps = exportFps,
                            project = project
                        )
                    } else {
                        KodanimaGraphicsEngine.drawFrameToBitmap(
                            frame = frame,
                            targetBitmap = scratchBmp,
                            clearBitmap = true,
                            background = project.canvasBackground,
                            drawSkyWhenTransparent = false,
                            project = project,
                            tickFloat = tick.toFloat()
                        )
                    }

                    val aaBmp = if (enhancement.antiAliasing != AntiAliasingMode.NONE) {
                        RenderEnhancementEngine.applyAntiAliasing(scratchBmp, prevAaPixels, enhancement.antiAliasing).also {
                            val pix = IntArray(w * h)
                            it.getPixels(pix, 0, w, 0, 0, w, h)
                            prevAaPixels = pix
                        }
                    } else scratchBmp

                    try {
                        val entryExt = if (asTiff) "tif" else "png"
                        val entryName = String.format("frame_%06d.%s", tick + 1, entryExt)
                        zipOut.putNextEntry(ZipEntry(entryName))
                        if (asTiff) {
                            zipOut.write(RenderEnhancementEngine.bitmapToTiffBytes(aaBmp))
                        } else {
                            aaBmp.compress(Bitmap.CompressFormat.PNG, 100, zipOut)
                        }
                        zipOut.closeEntry()
                    } finally {
                        if (aaBmp !== scratchBmp && !aaBmp.isRecycled) aaBmp.recycle()
                    }
                }
            }
        } finally {
            KodanimaBitmapPool.release(scratchBmp)
        }

        onProgress(1.0f, "Pacote de quadros ${if (asTiff) "TIFF" else "PNG"} criado com sucesso!")
        zipFile
    }
}
