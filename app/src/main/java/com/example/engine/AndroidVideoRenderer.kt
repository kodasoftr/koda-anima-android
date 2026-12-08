package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.example.model.AnimationProject
import com.example.model.AntiAliasingMode
import com.example.model.ExportCodec
import com.example.model.ExportContainer
import com.example.model.ExportFilterSettings
import com.example.model.ExportMode
import com.example.model.ExportSettings
import com.example.model.RenderEnhancementSettings
import com.example.model.RenderProgress
import com.example.model.ResolutionSource
import com.example.model.ScaleAlgorithm
import com.example.model.Toggleable
import com.example.model.VideoBackend
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.min

/**
 * Facade over [ExportCoordinator] & [FrameRenderer] preserving legacy entry points
 * while routing video and frame-pack exports through the unified resolution,
 * opt-in filter, and interchangeable backend pipeline.
 */
object AndroidVideoRenderer {

    suspend fun renderWithSettings(
        context: Context,
        project: AnimationProject,
        settings: ExportSettings,
        cancelFlag: AtomicBoolean = AtomicBoolean(false),
        onProgress: (RenderProgress) -> Unit
    ): ExportCoordinator.ExportExecutionOutcome = ExportCoordinator.export(
        context = context,
        project = project,
        settings = settings,
        cancelFlag = cancelFlag,
        onProgress = onProgress
    )

    suspend fun renderToMp4(
        context: Context,
        project: AnimationProject,
        cropToCamera: Boolean = true,
        enhancement: RenderEnhancementSettings = project.renderEnhancement,
        preferredBackend: VideoBackend = VideoBackend.ANDROID_MEDIACODEC,
        allowCppFallback: Boolean = true,
        audioEnabled: Boolean = false,
        cancelFlag: AtomicBoolean = AtomicBoolean(false),
        onProgress: (Float, String) -> Unit
    ): File = renderLegacyVideo(
        context = context,
        project = project,
        container = ExportContainer.MP4,
        cropToCamera = cropToCamera,
        enhancement = enhancement,
        preferredBackend = preferredBackend,
        allowCppFallback = allowCppFallback,
        audioEnabled = audioEnabled,
        cancelFlag = cancelFlag,
        onProgress = onProgress
    )

    suspend fun renderToMov(
        context: Context,
        project: AnimationProject,
        cropToCamera: Boolean = true,
        enhancement: RenderEnhancementSettings = project.renderEnhancement,
        preferredBackend: VideoBackend = VideoBackend.ANDROID_MEDIACODEC,
        allowCppFallback: Boolean = true,
        audioEnabled: Boolean = false,
        cancelFlag: AtomicBoolean = AtomicBoolean(false),
        onProgress: (Float, String) -> Unit
    ): File = renderLegacyVideo(
        context = context,
        project = project,
        container = ExportContainer.MOV,
        cropToCamera = cropToCamera,
        enhancement = enhancement,
        preferredBackend = preferredBackend,
        allowCppFallback = allowCppFallback,
        audioEnabled = audioEnabled,
        cancelFlag = cancelFlag,
        onProgress = onProgress
    )

    suspend fun renderToWebm(
        context: Context,
        project: AnimationProject,
        cropToCamera: Boolean = true,
        enhancement: RenderEnhancementSettings = project.renderEnhancement,
        preferredBackend: VideoBackend = VideoBackend.ANDROID_MEDIACODEC,
        allowCppFallback: Boolean = true,
        audioEnabled: Boolean = false,
        cancelFlag: AtomicBoolean = AtomicBoolean(false),
        onProgress: (Float, String) -> Unit
    ): File = renderLegacyVideo(
        context = context,
        project = project,
        container = ExportContainer.WEBM,
        cropToCamera = cropToCamera,
        enhancement = enhancement,
        preferredBackend = preferredBackend,
        allowCppFallback = allowCppFallback,
        audioEnabled = audioEnabled,
        cancelFlag = cancelFlag,
        onProgress = onProgress
    )

    private suspend fun renderLegacyVideo(
        context: Context,
        project: AnimationProject,
        container: ExportContainer,
        cropToCamera: Boolean,
        enhancement: RenderEnhancementSettings,
        preferredBackend: VideoBackend,
        allowCppFallback: Boolean,
        audioEnabled: Boolean,
        cancelFlag: AtomicBoolean,
        onProgress: (Float, String) -> Unit
    ): File {
        val resolutionSource = if (cropToCamera && project.camera3D.isEnabled) {
            ResolutionSource.CAMERA
        } else {
            ResolutionSource.CANVAS
        }
        val aaToggle = if (enhancement.antiAliasing != AntiAliasingMode.NONE) {
            Toggleable.Enabled(enhancement.antiAliasing)
        } else {
            Toggleable.Disabled
        }
        val hasCustomSize = enhancement.width > 0 && enhancement.height > 0
        val scaleToggle = if (hasCustomSize) {
            Toggleable.Enabled(ScaleAlgorithm.BICUBIC to (enhancement.width to enhancement.height))
        } else {
            Toggleable.Disabled
        }
        val codec = when (container) {
            ExportContainer.WEBM -> ExportCodec.VP9
            ExportContainer.MOV -> ExportCodec.H264
            else -> ExportCodec.H264
        }
        val settings = ExportSettings(
            mode = if (aaToggle is Toggleable.Enabled || hasCustomSize || enhancement.fpsInterpolationEnabled) {
                ExportMode.CUSTOM
            } else {
                ExportMode.AUTO
            },
            resolutionSource = resolutionSource,
            container = container,
            codec = codec,
            fpsOverride = project.fps.coerceIn(1, 60),
            fpsInterpolationEnabled = enhancement.fpsInterpolationEnabled,
            preferredBackend = preferredBackend,
            allowCppFallback = allowCppFallback,
            audio = com.example.model.ExportAudioSettings(enabled = audioEnabled),
            filters = ExportFilterSettings(
                antiAliasing = aaToggle,
                scale = scaleToggle
            )
        )
        return when (
            val outcome = ExportCoordinator.export(
                context = context,
                project = project,
                settings = settings,
                cancelFlag = cancelFlag,
                onProgress = { rp -> onProgress(rp.fraction, rp.message) }
            )
        ) {
            is ExportCoordinator.ExportExecutionOutcome.Success -> outcome.outputFile
            is ExportCoordinator.ExportExecutionOutcome.Failure -> {
                throw IllegalStateException(outcome.reason.userMessage)
            }
        }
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

        val resolutionSource = if (cropToCamera && project.camera3D.isEnabled) {
            ResolutionSource.CAMERA
        } else {
            ResolutionSource.CANVAS
        }
        val hasCustomSize = enhancement.width > 0 && enhancement.height > 0
        val exportSettings = ExportSettings(
            resolutionSource = resolutionSource,
            container = ExportContainer.GIF, // Lossless/raw exact dimensions (no forced YUV even rounding)
            filters = ExportFilterSettings(
                antiAliasing = if (enhancement.antiAliasing != AntiAliasingMode.NONE) {
                    Toggleable.Enabled(enhancement.antiAliasing)
                } else Toggleable.Disabled,
                scale = if (hasCustomSize) {
                    Toggleable.Enabled(ScaleAlgorithm.BICUBIC to (enhancement.width to enhancement.height))
                } else Toggleable.Disabled
            )
        )
        val dims = ResolutionResolver.resolve(project, exportSettings, ExportContainer.GIF)
        val w = dims.outputWidth
        val h = dims.outputHeight
        val scratchBmp = KodanimaBitmapPool.acquire(w, h, Bitmap.Config.ARGB_8888, Color.TRANSPARENT)
        var prevAaPixels: IntArray? = null
        val has3DObjects = project.camera3D.scene3DObjects.any { it.isVisible && it.meshAssetPath.isNotBlank() }

        try {
            ZipOutputStream(FileOutputStream(zipFile)).use { zipOut ->
                val totalTicks = TimelineTrackEngine.computeTotalTicks(
                    project,
                    includeCameraRunway = dims.cameraActive || has3DObjects
                )
                for (tick in 0 until totalTicks) {
                    onProgress(
                        0.1f + 0.8f * (tick.toFloat() / totalTicks.coerceAtLeast(1)),
                        "Compactando quadro ${tick + 1}/$totalTicks (${if (asTiff) "TIFF" else "PNG"})..."
                    )
                    val curPixels = if (exportSettings.filters.antiAliasing is Toggleable.Enabled) {
                        IntArray(w * h)
                    } else null
                    val outBmp = FrameRenderer.renderFrame(
                        project = project,
                        tickFloat = tick.toFloat(),
                        dims = dims,
                        settings = exportSettings,
                        targetBitmap = scratchBmp,
                        drawSkyWhenTransparent = false,
                        prevAaPixels = prevAaPixels,
                        outCurrentPixels = curPixels
                    )
                    if (curPixels != null) prevAaPixels = curPixels

                    try {
                        val entryExt = if (asTiff) "tif" else "png"
                        val entryName = String.format("frame_%06d.%s", tick + 1, entryExt)
                        zipOut.putNextEntry(ZipEntry(entryName))
                        if (asTiff) {
                            zipOut.write(RenderEnhancementEngine.bitmapToTiffBytes(outBmp))
                        } else {
                            outBmp.compress(Bitmap.CompressFormat.PNG, 100, zipOut)
                        }
                        zipOut.closeEntry()
                    } finally {
                        if (outBmp !== scratchBmp && !outBmp.isRecycled) outBmp.recycle()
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
