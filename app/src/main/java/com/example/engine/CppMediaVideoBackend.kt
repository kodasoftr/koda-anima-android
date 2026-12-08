package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.example.model.AntiAliasingMode
import com.example.model.ExportCodec
import com.example.model.ExportContainer
import com.example.model.ExportFailureReason
import com.example.model.RenderProgress
import com.example.model.Toggleable
import com.example.model.VideoBackend
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/**
 * Isolated C++20 NDK Video Backend (`CPP_MEDIA_VIDEO`).
 * Communicates strictly through [CppMediaVideoBridge] (thin JNI -> extern "C" C ABI).
 * Zero hidden fallback back to MediaCodec when selected manually.
 */
object CppMediaVideoBackend : VideoEncoderBackend {

    override val backendType: VideoBackend = VideoBackend.CPP_MEDIA_VIDEO

    interface SessionDelegate {
        fun isAvailable(): Boolean
        fun openSession(
            outputPath: String,
            width: Int,
            height: Int,
            fps: Int,
            bitrateKbps: Int,
            containerId: Int,
            audioSampleRateHz: Int,
            audioChannels: Int,
            audioEnabled: Boolean
        ): Long
        fun pushRgbaFrame(handle: Long, rgbaBytes: ByteArray, width: Int, height: Int, ptsUs: Long): Int
        fun pushAudioPcm(handle: Long, pcmSamples: ShortArray, ptsUs: Long): Int
        fun requestCancel(handle: Long)
        fun finishAndMux(handle: Long): Int
        fun destroySession(handle: Long)
    }

    private object DefaultSessionDelegate : SessionDelegate {
        override fun isAvailable(): Boolean = CppMediaVideoBridge.isLibraryAvailable()
        override fun openSession(
            outputPath: String,
            width: Int,
            height: Int,
            fps: Int,
            bitrateKbps: Int,
            containerId: Int,
            audioSampleRateHz: Int,
            audioChannels: Int,
            audioEnabled: Boolean
        ): Long = CppMediaVideoBridge.nativeOpenSession(
            outputPath, width, height, fps, bitrateKbps, containerId, audioSampleRateHz, audioChannels, audioEnabled
        )

        override fun pushRgbaFrame(handle: Long, rgbaBytes: ByteArray, width: Int, height: Int, ptsUs: Long): Int =
            CppMediaVideoBridge.nativePushRgbaFrame(handle, rgbaBytes, width, height, ptsUs)

        override fun pushAudioPcm(handle: Long, pcmSamples: ShortArray, ptsUs: Long): Int =
            CppMediaVideoBridge.nativePushAudioPcm(handle, pcmSamples, ptsUs)

        override fun requestCancel(handle: Long) = CppMediaVideoBridge.nativeRequestCancel(handle)
        override fun finishAndMux(handle: Long): Int = CppMediaVideoBridge.nativeFinishAndMux(handle)
        override fun destroySession(handle: Long) = CppMediaVideoBridge.nativeDestroySession(handle)
    }

    @Volatile
    private var delegate: SessionDelegate = DefaultSessionDelegate

    fun setDelegateForTesting(custom: SessionDelegate?) {
        delegate = custom ?: DefaultSessionDelegate
    }

    override fun supports(container: ExportContainer, codec: ExportCodec): Boolean {
        return container == ExportContainer.MP4 ||
            container == ExportContainer.MOV ||
            container == ExportContainer.WEBM
    }

    override suspend fun encode(context: Context, request: VideoEncodeRequest): VideoEncodeResult =
        withContext(KodanimaDispatchers.backgroundRender) {
            if (!delegate.isAvailable()) {
                return@withContext VideoEncodeResult.Failure(
                    ExportFailureReason.BackendUnavailable(
                        backend = VideoBackend.CPP_MEDIA_VIDEO,
                        userMessage = "Módulo nativo C++ Mídia Vídeo (libkodanima_cpp_video.so) não compilado neste APK."
                    )
                )
            }

            val container = request.settings.container
            val containerId = when (container) {
                ExportContainer.MP4 -> 0
                ExportContainer.MOV -> 1
                ExportContainer.WEBM -> 2
                ExportContainer.GIF -> return@withContext VideoEncodeResult.Failure(
                    ExportFailureReason.CodecUnsupported(
                        codec = ExportCodec.GIF89A,
                        container = container,
                        userMessage = "Módulo C++ Vídeo não codifica GIF."
                    )
                )
            }

            val width = request.dimensions.encodedWidth
            val height = request.dimensions.encodedHeight
            val outFile = request.outputFile
            if (outFile.exists()) outFile.delete()
            outFile.parentFile?.mkdirs()

            val audioActive = request.settings.audio.enabled &&
                request.mixedAudio.hasAudibleContent &&
                request.mixedAudio.stereoPcmI16.isNotEmpty()

            val sessionHandle = delegate.openSession(
                outputPath = outFile.absolutePath,
                width = width,
                height = height,
                fps = request.fps,
                bitrateKbps = (request.bitrateBps / 1000).coerceAtLeast(300),
                containerId = containerId,
                audioSampleRateHz = request.mixedAudio.sampleRateHz,
                audioChannels = request.mixedAudio.channels,
                audioEnabled = audioActive
            )
            if (sessionHandle == 0L) {
                return@withContext VideoEncodeResult.Failure(
                    ExportFailureReason.MuxerError("Módulo C++ Mídia Vídeo falhou ao abrir sessão em ${outFile.name}.")
                )
            }

            var pooledFrameBmp: Bitmap? = null
            var prevTickBmp: Bitmap? = null
            var prevAaPixels: IntArray? = null
            val argbArena = IntArray(width * height)
            val rgbaArena = ByteArray(width * height * 4)

            try {
                val totalTicks = request.totalTicks.coerceAtLeast(1)
                val subSteps = request.subSteps.coerceIn(1, 2)
                pooledFrameBmp = KodanimaBitmapPool.acquire(width, height, Bitmap.Config.ARGB_8888, Color.WHITE)
                if (subSteps > 1) {
                    prevTickBmp = KodanimaBitmapPool.acquire(width, height, Bitmap.Config.ARGB_8888, Color.WHITE)
                }

                var frameIdx = 0

                fun pushBitmap(bmp: Bitmap): Boolean {
                    bmp.getPixels(argbArena, 0, width, 0, 0, width, height)
                    RustExportEngine.argbToRgbaBytes(argbArena, width * height, rgbaArena)
                    val ptsUs = RustExportEngine.computeDeterministicPtsUs(frameIdx, request.fps)
                    frameIdx++
                    val rc = delegate.pushRgbaFrame(sessionHandle, rgbaArena, width, height, ptsUs)
                    return rc == 0
                }

                for (tick in 0 until totalTicks) {
                    if (request.isCancelled()) {
                        delegate.requestCancel(sessionHandle)
                        return@withContext VideoEncodeResult.Failure(ExportFailureReason.Cancelled())
                    }

                    request.onProgress(
                        RenderProgress(
                            fraction = 0.08f + 0.72f * (tick.toFloat() / totalTicks.toFloat()),
                            currentFrame = tick + 1,
                            totalFrames = totalTicks,
                            message = "Módulo C++: quadro ${tick + 1}/$totalTicks (${container.labelPt})..."
                        )
                    )

                    val frameAaPixels = if (request.settings.filters.antiAliasing is Toggleable.Enabled) {
                        IntArray(width * height)
                    } else null

                    val rendered = FrameRenderer.renderFrame(
                        project = request.project,
                        tickFloat = tick.toFloat(),
                        dims = request.dimensions,
                        settings = request.settings,
                        targetBitmap = pooledFrameBmp,
                        drawSkyWhenTransparent = true,
                        prevAaPixels = prevAaPixels,
                        outCurrentPixels = frameAaPixels
                    )
                    if (frameAaPixels != null) prevAaPixels = frameAaPixels

                    if (subSteps > 1 && tick > 0 && prevTickBmp != null) {
                        val mid = RenderEnhancementEngine.interpolateFrames(prevTickBmp, rendered, 0.5f)
                        try {
                            if (!pushBitmap(mid)) {
                                return@withContext VideoEncodeResult.Failure(
                                    ExportFailureReason.MuxerError("Módulo C++ falhou ao gravar quadro interpolado.")
                                )
                            }
                        } finally {
                            if (!mid.isRecycled) mid.recycle()
                        }
                    }

                    if (!pushBitmap(rendered)) {
                        return@withContext VideoEncodeResult.Failure(
                            ExportFailureReason.MuxerError("Módulo C++ falhou ao gravar quadro ${tick + 1}.")
                        )
                    }

                    if (prevTickBmp != null) {
                        Canvas(prevTickBmp).drawBitmap(rendered, 0f, 0f, null)
                    }
                    if (rendered !== pooledFrameBmp && !rendered.isRecycled) {
                        rendered.recycle()
                    }
                    yield()
                }

                if (audioActive && !request.isCancelled()) {
                    val rcAudio = delegate.pushAudioPcm(sessionHandle, request.mixedAudio.stereoPcmI16, 0L)
                    if (rcAudio != 0) {
                        return@withContext VideoEncodeResult.Failure(
                            ExportFailureReason.MuxerError("Módulo C++ falhou ao gravar trilha de áudio PCM.")
                        )
                    }
                }

                if (request.isCancelled()) {
                    delegate.requestCancel(sessionHandle)
                    return@withContext VideoEncodeResult.Failure(ExportFailureReason.Cancelled())
                }

                request.onProgress(
                    RenderProgress(
                        fraction = 0.90f,
                        currentFrame = frameIdx,
                        totalFrames = frameIdx,
                        message = "Módulo C++: fechando container ${container.labelPt}..."
                    )
                )

                val finishRc = delegate.finishAndMux(sessionHandle)
                if (finishRc != 0 || !outFile.exists() || outFile.length() <= 0L) {
                    return@withContext VideoEncodeResult.Failure(
                        ExportFailureReason.MuxerError("Módulo C++ falhou ao finalizar container (código $finishRc).")
                    )
                }

                VideoEncodeResult.Success(
                    outputFile = outFile,
                    backendUsed = VideoBackend.CPP_MEDIA_VIDEO
                )
            } finally {
                KodanimaBitmapPool.release(pooledFrameBmp)
                KodanimaBitmapPool.release(prevTickBmp)
                delegate.destroySession(sessionHandle)
            }
        }
}
