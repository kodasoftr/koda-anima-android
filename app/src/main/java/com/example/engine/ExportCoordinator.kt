package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.example.model.AnimationProject
import com.example.model.AntiAliasingMode
import com.example.model.ExportContainer
import com.example.model.ExportFailureReason
import com.example.model.ExportSettings
import com.example.model.FallbackNotice
import com.example.model.RenderProgress
import com.example.model.ResolvedExportDimensions
import com.example.model.Toggleable
import com.example.model.VideoBackend
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Single orchestrator coordinating:
 * 1. Single logical resolution resolution ([ResolutionResolver])
 * 2. On-demand wake ONLY on render start ([NativeModuleManager.wakeForExport])
 * 3. Streaming GIF export (zero full-frame-list RAM spike, zero 800px cap) OR interchangeable video backend
 * 4. Transparent fallback from ANDROID_MEDIACODEC -> CPP_MEDIA_VIDEO ONLY when enabled in settings
 * 5. Guaranteed DRAINING -> IDLE_SLEEP teardown in `finally` (success, cancel, or error)
 */
object ExportCoordinator {

    sealed class ExportExecutionOutcome {
        data class Success(
            val outputFile: File,
            val mimeType: String,
            val resolvedDimensions: ResolvedExportDimensions,
            val backendUsed: VideoBackend?,
            val fallbackNotice: FallbackNotice?
        ) : ExportExecutionOutcome()

        data class Failure(
            val reason: ExportFailureReason
        ) : ExportExecutionOutcome()
    }

    @Volatile
    private var mediaCodecBackendOverride: VideoEncoderBackend? = null

    @Volatile
    private var cppBackendOverride: VideoEncoderBackend? = null

    fun setBackendsForTesting(
        mediaCodec: VideoEncoderBackend?,
        cpp: VideoEncoderBackend?
    ) {
        mediaCodecBackendOverride = mediaCodec
        cppBackendOverride = cpp
    }

    suspend fun export(
        context: Context,
        project: AnimationProject,
        settings: ExportSettings,
        cancelFlag: AtomicBoolean,
        onProgress: (RenderProgress) -> Unit
    ): ExportExecutionOutcome {
        val container = if (settings.webPreset != com.example.model.ExportWebPreset.NONE) {
            settings.webPreset.container
        } else {
            settings.container
        }
        val effectiveSettings = settings.copy(container = container)
        val dims = ResolutionResolver.resolve(project, effectiveSettings, container)

        val safeBase = project.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "kodanima" }
        val exportDir = File(context.cacheDir, "exports").apply { if (!exists()) mkdirs() }
        val outFile = File(exportDir, "${safeBase}_kodanima.${container.extension}")
        if (outFile.exists()) outFile.delete()

        NativeModuleManager.wakeForExport(
            container = container,
            backend = effectiveSettings.preferredBackend,
            audioEnabled = container.isVideo && effectiveSettings.audio.enabled
        )

        try {
            if (cancelFlag.get()) {
                return ExportExecutionOutcome.Failure(ExportFailureReason.Cancelled())
            }

            if (!container.isVideo) {
                return exportStreamingGif(
                    project = project,
                    settings = effectiveSettings,
                    dims = dims,
                    outFile = outFile,
                    cancelFlag = cancelFlag,
                    onProgress = onProgress
                )
            }

            val fps = ExportParameterCalculator.resolveEffectiveFps(project, effectiveSettings)
            val bitrateBps = ExportParameterCalculator.resolveEffectiveBitrateBps(dims, fps, effectiveSettings)
            val has3DObjects = project.camera3D.scene3DObjects.any { it.isVisible && it.meshAssetPath.isNotBlank() }
            val totalTicks = TimelineTrackEngine.computeTotalTicks(
                project,
                includeCameraRunway = dims.cameraActive || has3DObjects
            ).coerceAtLeast(1)
            val subSteps = if (effectiveSettings.fpsInterpolationEnabled && totalTicks > 1) 2 else 1

            val totalDurationSec = totalTicks.toDouble() / max(1, project.fps).toDouble()
            val mixedAudio = withContext(KodanimaDispatchers.backgroundRender) {
                AudioMixer.mixProjectAudio(
                    context = context,
                    project = project,
                    audioSettings = effectiveSettings.audio,
                    totalDurationSec = totalDurationSec,
                    isCancelled = { cancelFlag.get() }
                )
            }
            if (cancelFlag.get()) {
                return ExportExecutionOutcome.Failure(ExportFailureReason.Cancelled())
            }

            val request = VideoEncodeRequest(
                project = project,
                settings = effectiveSettings,
                dimensions = dims,
                outputFile = outFile,
                fps = fps,
                bitrateBps = bitrateBps,
                totalTicks = totalTicks,
                subSteps = subSteps,
                mixedAudio = mixedAudio,
                isCancelled = { cancelFlag.get() },
                onProgress = onProgress
            )

            val mcBackend = mediaCodecBackendOverride ?: MediaCodecVideoBackend
            val cppBackend = cppBackendOverride ?: CppMediaVideoBackend

            if (effectiveSettings.preferredBackend == VideoBackend.CPP_MEDIA_VIDEO) {
                // Manual C++ selection: NEVER silently falls back to MediaCodec
                return when (val res = cppBackend.encode(context, request)) {
                    is VideoEncodeResult.Success -> ExportExecutionOutcome.Success(
                        outputFile = res.outputFile,
                        mimeType = container.mimeType,
                        resolvedDimensions = dims,
                        backendUsed = VideoBackend.CPP_MEDIA_VIDEO,
                        fallbackNotice = null
                    )
                    is VideoEncodeResult.Failure -> ExportExecutionOutcome.Failure(res.reason)
                }
            }

            // Primary ANDROID_MEDIACODEC path
            val mcResult = mcBackend.encode(context, request)
            if (mcResult is VideoEncodeResult.Success) {
                return ExportExecutionOutcome.Success(
                    outputFile = mcResult.outputFile,
                    mimeType = container.mimeType,
                    resolvedDimensions = dims,
                    backendUsed = VideoBackend.ANDROID_MEDIACODEC,
                    fallbackNotice = null
                )
            }

            val mcFailure = (mcResult as VideoEncodeResult.Failure).reason
            if (mcFailure is ExportFailureReason.Cancelled || cancelFlag.get()) {
                return ExportExecutionOutcome.Failure(ExportFailureReason.Cancelled())
            }

            val eligibleForFallback = effectiveSettings.allowCppFallback &&
                (mcFailure is ExportFailureReason.CodecUnsupported ||
                    mcFailure is ExportFailureReason.MuxerError ||
                    mcFailure is ExportFailureReason.BackendUnavailable)

            if (!eligibleForFallback) {
                return ExportExecutionOutcome.Failure(mcFailure)
            }

            // Wake C++ fallback ONLY on demand after MediaCodec failure/unsupported
            val notice = FallbackNotice(
                fromBackend = VideoBackend.ANDROID_MEDIACODEC,
                toBackend = VideoBackend.CPP_MEDIA_VIDEO,
                reason = mcFailure.userMessage
            )
            NativeModuleManager.wakeCppFallbackOnDemand(mcFailure.userMessage)
            onProgress(
                RenderProgress(
                    fraction = 0.05f,
                    currentFrame = 0,
                    totalFrames = totalTicks,
                    message = "Fallback automático para Módulo C++ Mídia Vídeo...",
                    fallbackNotice = notice
                )
            )

            return when (val cppRes = cppBackend.encode(context, request)) {
                is VideoEncodeResult.Success -> ExportExecutionOutcome.Success(
                    outputFile = cppRes.outputFile,
                    mimeType = container.mimeType,
                    resolvedDimensions = dims,
                    backendUsed = VideoBackend.CPP_MEDIA_VIDEO,
                    fallbackNotice = notice
                )
                is VideoEncodeResult.Failure -> ExportExecutionOutcome.Failure(cppRes.reason)
            }
        } catch (t: Throwable) {
            return if (cancelFlag.get()) {
                ExportExecutionOutcome.Failure(ExportFailureReason.Cancelled())
            } else {
                ExportExecutionOutcome.Failure(
                    ExportFailureReason.IoFailure("Falha na renderização: ${t.localizedMessage ?: t.javaClass.simpleName}")
                )
            }
        } finally {
            NativeModuleManager.beginDrain()
            NativeModuleManager.shutdownToSleep(unloadCompletely = false)
        }
    }

    private suspend fun exportStreamingGif(
        project: AnimationProject,
        settings: ExportSettings,
        dims: ResolvedExportDimensions,
        outFile: File,
        cancelFlag: AtomicBoolean,
        onProgress: (RenderProgress) -> Unit
    ): ExportExecutionOutcome = withContext(KodanimaDispatchers.backgroundRender) {
        val w = dims.outputWidth
        val h = dims.outputHeight
        val safeFps = ExportParameterCalculator.resolveEffectiveFps(project, settings).coerceIn(1, 60)
        val has3DObjects = project.camera3D.scene3DObjects.any { it.isVisible && it.meshAssetPath.isNotBlank() }
        val hasDecoupledTiming = project.frames.any { f -> f.layers.any { it.celHoldTicks != null || it.celStartTick != null } }
        val useTimelineTicks = dims.cameraActive || has3DObjects ||
            project.camera3D.postEffects.hasAnyEffect() ||
            project.canvasBackground.show3DInCanvas ||
            hasDecoupledTiming ||
            project.symbolInstances.isNotEmpty()

        val gifEncoder = GifEncoder().apply {
            setRepeat(0)
            setDelay(safeFps)
        }
        val ditherGif = when (val d = settings.filters.ditherDeband) {
            is Toggleable.Enabled -> d.value
            Toggleable.Disabled -> false
        }

        val scratchBmp = KodanimaBitmapPool.acquire(w, h, Bitmap.Config.ARGB_8888, Color.TRANSPARENT)
        val pxArena = IntArray(w * h)
        val idxArena = ByteArray(w * h)
        val colorTable = ByteArray(256 * 3)
        var prevAaPixels: IntArray? = null

        try {
            FileOutputStream(outFile).buffered(64 * 1024).use { fos ->
                gifEncoder.beginStream(w, h, fos)
                val totalCount = if (useTimelineTicks) {
                    TimelineTrackEngine.computeTotalTicks(project, includeCameraRunway = dims.cameraActive || has3DObjects)
                } else {
                    max(1, project.frames.size)
                }

                for (idx in 0 until totalCount) {
                    if (cancelFlag.get()) {
                        return@withContext ExportExecutionOutcome.Failure(ExportFailureReason.Cancelled())
                    }
                    onProgress(
                        RenderProgress(
                            fraction = 0.08f + 0.85f * (idx.toFloat() / totalCount.coerceAtLeast(1)),
                            currentFrame = idx + 1,
                            totalFrames = totalCount,
                            message = "Renderizando e comprimindo quadro GIF ${idx + 1}/$totalCount..."
                        )
                    )

                    val holdCount = if (useTimelineTicks) 1 else max(1, project.frames[idx].holdFrames)
                    val delayHundredths = ((100f * holdCount) / safeFps.toFloat()).roundToInt().coerceAtLeast(1)

                    val frameAa = if (settings.filters.antiAliasing is Toggleable.Enabled) {
                        IntArray(w * h)
                    } else null

                    val rendered = FrameRenderer.renderFrame(
                        project = project,
                        tickFloat = idx.toFloat(),
                        dims = dims,
                        settings = settings,
                        targetBitmap = scratchBmp,
                        drawSkyWhenTransparent = false,
                        prevAaPixels = prevAaPixels,
                        outCurrentPixels = frameAa
                    )
                    if (frameAa != null) prevAaPixels = frameAa

                    try {
                        gifEncoder.writeStreamFrame(
                            bitmap = rendered,
                            delayHundredths = delayHundredths,
                            out = fos,
                            reusablePixels = pxArena,
                            reusableIndexed = idxArena,
                            reusableColorTable = colorTable,
                            useOrderedDither = ditherGif
                        )
                    } finally {
                        if (rendered !== scratchBmp && !rendered.isRecycled) {
                            rendered.recycle()
                        }
                    }
                    yield()
                }
                gifEncoder.endStream(fos)
                fos.flush()
            }

            if (!outFile.exists() || outFile.length() <= 0L) {
                return@withContext ExportExecutionOutcome.Failure(
                    ExportFailureReason.IoFailure("Arquivo GIF vazio após gravação.")
                )
            }

            ExportExecutionOutcome.Success(
                outputFile = outFile,
                mimeType = ExportContainer.GIF.mimeType,
                resolvedDimensions = dims,
                backendUsed = null,
                fallbackNotice = null
            )
        } finally {
            KodanimaBitmapPool.release(scratchBmp)
        }
    }
}
