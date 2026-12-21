package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.PowerManager
import android.view.Surface
import com.example.model.AntiAliasingMode
import com.example.model.ExportCodec
import com.example.model.ExportContainer
import com.example.model.ExportFailureReason
import com.example.model.RenderProgress
import com.example.model.Toggleable
import com.example.model.VideoBackend
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

/**
 * Primary hardware-accelerated Android MediaCodec + MediaMuxer backend (`ANDROID_MEDIACODEC`).
 * Uses deterministic frameIndex/fps timestamps, opt-in crisp blitting, thermal pacing,
 * and optional AAC/Opus audio track muxing.
 */
object MediaCodecVideoBackend : VideoEncoderBackend {

    override val backendType: VideoBackend = VideoBackend.ANDROID_MEDIACODEC

    internal const val WATCHDOG_TIMEOUT_MS = 4_500L
    internal const val MAX_EMPTY_EOS_POLLS = 240
    internal const val AUDIO_FORMAT_TIMEOUT_MS = 1_500L

    internal fun computeMonotonicVideoPtsUs(frameIdx: Int, fps: Int, lastPtsUs: Long): Long {
        val safeFps = fps.coerceIn(1, 240).toLong()
        val nominal = (frameIdx.coerceAtLeast(0).toLong() * 1_000_000L) / safeFps
        return if (lastPtsUs < 0L) nominal else maxOf(nominal, lastPtsUs + 1L)
    }

    internal fun clampMonotonicSamplePtsUs(rawPtsUs: Long, lastMuxedPtsUs: Long): Long {
        return if (lastMuxedPtsUs < 0L) rawPtsUs.coerceAtLeast(0L) else maxOf(rawPtsUs, lastMuxedPtsUs + 1L)
    }

    override fun supports(container: ExportContainer, codec: ExportCodec): Boolean {
        return when (container) {
            ExportContainer.MP4 -> codec == ExportCodec.H264 || codec == ExportCodec.HEVC || codec == ExportCodec.AV1
            ExportContainer.WEBM -> codec == ExportCodec.VP9 || codec == ExportCodec.VP8 || codec == ExportCodec.AV1
            // Android MediaMuxer officially supports MPEG_4, WEBM, 3GPP, OGG, HEIF; QuickTime MOV requires
            // explicit compatibility fallback unless platform muxer accepts it.
            ExportContainer.MOV -> false
            ExportContainer.GIF -> false
        }
    }

    override suspend fun encode(context: Context, request: VideoEncodeRequest): VideoEncodeResult =
        withContext(KodanimaDispatchers.backgroundRender) {
            val container = request.settings.container
            val desiredCodec = ExportParameterCalculator.resolveCodecForContainer(request.settings)
            if (!supports(container, desiredCodec)) {
                return@withContext VideoEncodeResult.Failure(
                    ExportFailureReason.CodecUnsupported(
                        codec = desiredCodec,
                        container = container,
                        userMessage = "MediaCodec/MediaMuxer não suporta nativamente ${container.labelPt} (${desiredCodec.labelPt})."
                    )
                )
            }

            val width = request.dimensions.encodedWidth
            val height = request.dimensions.encodedHeight
            val fps = request.fps
            val bitRate = request.bitrateBps
            val outFile = request.outputFile
            if (outFile.exists()) outFile.delete()

            val mimeCandidates = buildMimeCandidates(container, desiredCodec)
            var encoder: MediaCodec? = null
            var selectedMime = mimeCandidates.first()
            var inputSurface: Surface? = null
            var muxer: MediaMuxer? = null
            var muxerStarted = false
            var pooledFrameBmp: Bitmap? = null
            var prevTickBmp: Bitmap? = null
            var prevAaPixels: IntArray? = null
            var audioEncoder: MediaCodec? = null

            val smoothBlit = request.settings.filters.hasAnyVisualFilter() ||
                (request.settings.filters.antiAliasing is Toggleable.Enabled &&
                    (request.settings.filters.antiAliasing as Toggleable.Enabled<AntiAliasingMode>).value != AntiAliasingMode.NONE)

            val blitPaint = Paint().apply {
                isAntiAlias = smoothBlit
                isFilterBitmap = smoothBlit
                isDither = smoothBlit
            }

            val powerManager = runCatching {
                context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            }.getOrNull()

            try {
                var lastErr: Throwable? = null
                for (mime in mimeCandidates) {
                    val builders: List<() -> MediaCodec> = listOf(
                        { createPreferredEncoder(mime) },
                        { MediaCodec.createEncoderByType(mime) }
                    )
                    for (createFn in builders) {
                        var candidateEnc: MediaCodec? = null
                        var candidateSurface: Surface? = null
                        try {
                            candidateEnc = createFn()
                            val format = MediaFormat.createVideoFormat(mime, width, height).apply {
                                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                                setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
                                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                                runCatching {
                                    setInteger(
                                        MediaFormat.KEY_BITRATE_MODE,
                                        MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
                                    )
                                }
                            }
                            candidateEnc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                            candidateSurface = candidateEnc.createInputSurface()
                            candidateEnc.start()
                            encoder = candidateEnc
                            inputSurface = candidateSurface
                            selectedMime = mime
                            break
                        } catch (t: Throwable) {
                            lastErr = t
                            runCatching { candidateSurface?.release() }
                            runCatching { candidateEnc?.stop() }
                            runCatching { candidateEnc?.release() }
                        }
                    }
                    if (encoder != null) break
                }

                val activeEncoder = encoder ?: return@withContext VideoEncodeResult.Failure(
                    ExportFailureReason.CodecUnsupported(
                        codec = desiredCodec,
                        container = container,
                        userMessage = "Codificador $selectedMime indisponível no dispositivo: ${lastErr?.localizedMessage ?: "erro desconhecido"}"
                    )
                )

                val muxerFmt = if (container == ExportContainer.WEBM) {
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
                } else {
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
                }
                muxer = MediaMuxer(outFile.absolutePath, muxerFmt)

                val hasAudio = request.settings.audio.enabled &&
                    request.mixedAudio.hasAudibleContent &&
                    request.mixedAudio.stereoPcmI16.isNotEmpty()
                val audioMime = if (container == ExportContainer.WEBM) {
                    MediaFormat.MIMETYPE_AUDIO_OPUS
                } else {
                    MediaFormat.MIMETYPE_AUDIO_AAC
                }
                if (hasAudio) {
                    runCatching {
                        val aFmt = MediaFormat.createAudioFormat(
                            audioMime,
                            request.mixedAudio.sampleRateHz,
                            request.mixedAudio.channels
                        ).apply {
                            setInteger(MediaFormat.KEY_BIT_RATE, 192_000)
                            if (audioMime == MediaFormat.MIMETYPE_AUDIO_AAC) {
                                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                            }
                            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
                        }
                        val aEnc = MediaCodec.createEncoderByType(audioMime)
                        aEnc.configure(aFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                        aEnc.start()
                        audioEncoder = aEnc
                    }
                }

                var videoTrackIndex = -1
                var audioTrackIndex = -1
                var videoFormatReady = false
                var audioFormatReady = (audioEncoder == null)
                var lastSubmittedVideoPtsUs = -1L
                var lastMuxedVideoPtsUs = -1L
                var lastMuxedAudioPtsUs = -1L
                val submittedVideoPtsQueue = ArrayDeque<Long>()
                val videoInfo = MediaCodec.BufferInfo()
                val audioInfo = MediaCodec.BufferInfo()
                val pendingAudioSamples = ArrayList<Pair<ByteArray, MediaCodec.BufferInfo>>()
                val pendingVideoSamples = ArrayList<Pair<ByteArray, MediaCodec.BufferInfo>>()
                var pendingSampleBytes = 0L
                val maxPendingSampleBytes = 24L * 1024L * 1024L

                fun maybeStartMuxer() {
                    val mx = muxer ?: return
                    if (!muxerStarted && videoFormatReady && audioFormatReady && videoTrackIndex >= 0) {
                        mx.start()
                        muxerStarted = true
                        for ((bytes, info) in pendingVideoSamples) {
                            mx.writeSampleData(videoTrackIndex, ByteBuffer.wrap(bytes), info)
                        }
                        pendingVideoSamples.clear()
                        for ((bytes, info) in pendingAudioSamples) {
                            if (audioTrackIndex >= 0) {
                                mx.writeSampleData(audioTrackIndex, ByteBuffer.wrap(bytes), info)
                            }
                        }
                        pendingAudioSamples.clear()
                        pendingSampleBytes = 0L
                    }
                }

                fun abortAudioTrackGracefully() {
                    if (audioEncoder != null || !audioFormatReady) {
                        runCatching { audioEncoder?.stop() }
                        runCatching { audioEncoder?.release() }
                        audioEncoder = null
                        audioTrackIndex = -1
                        pendingAudioSamples.clear()
                        audioFormatReady = true
                        maybeStartMuxer()
                    }
                }

                fun drainVideo(endOfStream: Boolean) {
                    val mx = muxer ?: return
                    val timeoutUs = if (endOfStream) 10_000L else 1_000L
                    val drainStartMs = System.currentTimeMillis()
                    var emptyPolls = 0
                    while (true) {
                        if (request.isCancelled()) break
                        val status = activeEncoder.dequeueOutputBuffer(videoInfo, timeoutUs)
                        if (status == MediaCodec.INFO_TRY_AGAIN_LATER) {
                            if (!endOfStream) break
                            emptyPolls++
                            if (emptyPolls >= MAX_EMPTY_EOS_POLLS ||
                                (System.currentTimeMillis() - drainStartMs) > WATCHDOG_TIMEOUT_MS
                            ) {
                                throw IllegalStateException("Watchdog timeout aguardando EOS do encoder de vídeo.")
                            }
                        } else if (status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                            emptyPolls = 0
                            if (!videoFormatReady) {
                                videoTrackIndex = mx.addTrack(activeEncoder.outputFormat)
                                videoFormatReady = true
                                maybeStartMuxer()
                            }
                        } else if (status >= 0) {
                            emptyPolls = 0
                            val buf = activeEncoder.getOutputBuffer(status)
                            if ((videoInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                videoInfo.size = 0
                            }
                            if (buf != null && videoInfo.size > 0 &&
                                videoInfo.offset >= 0 &&
                                videoInfo.offset + videoInfo.size <= buf.capacity()
                            ) {
                                val expectedPts = submittedVideoPtsQueue.removeFirstOrNull()
                                    ?: videoInfo.presentationTimeUs
                                val monoPts = clampMonotonicSamplePtsUs(expectedPts, lastMuxedVideoPtsUs)
                                lastMuxedVideoPtsUs = monoPts
                                videoInfo.presentationTimeUs = monoPts

                                buf.position(videoInfo.offset)
                                buf.limit(videoInfo.offset + videoInfo.size)
                                if (muxerStarted && videoTrackIndex >= 0) {
                                    mx.writeSampleData(videoTrackIndex, buf, videoInfo)
                                } else {
                                    val copy = ByteArray(videoInfo.size)
                                    buf.get(copy)
                                    val cloneInfo = MediaCodec.BufferInfo().apply {
                                        set(0, copy.size, monoPts, videoInfo.flags)
                                    }
                                    pendingVideoSamples.add(copy to cloneInfo)
                                    pendingSampleBytes += copy.size.toLong()
                                    if (pendingSampleBytes > maxPendingSampleBytes && !audioFormatReady) {
                                        abortAudioTrackGracefully()
                                    }
                                }
                            }
                            activeEncoder.releaseOutputBuffer(status, false)
                            if ((videoInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                        }
                    }
                }

                fun drainAudio(endOfStream: Boolean) {
                    val aEnc = audioEncoder ?: return
                    val mx = muxer ?: return
                    val timeoutUs = if (endOfStream) 8_000L else 500L
                    val drainStartMs = System.currentTimeMillis()
                    var emptyPolls = 0
                    while (true) {
                        if (request.isCancelled()) break
                        val status = aEnc.dequeueOutputBuffer(audioInfo, timeoutUs)
                        if (status == MediaCodec.INFO_TRY_AGAIN_LATER) {
                            if (!audioFormatReady && (System.currentTimeMillis() - drainStartMs) > AUDIO_FORMAT_TIMEOUT_MS) {
                                abortAudioTrackGracefully()
                                break
                            }
                            if (!endOfStream) break
                            emptyPolls++
                            if (emptyPolls >= MAX_EMPTY_EOS_POLLS ||
                                (System.currentTimeMillis() - drainStartMs) > WATCHDOG_TIMEOUT_MS
                            ) {
                                if (!audioFormatReady) abortAudioTrackGracefully()
                                break
                            }
                        } else if (status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                            emptyPolls = 0
                            if (!audioFormatReady) {
                                audioTrackIndex = mx.addTrack(aEnc.outputFormat)
                                audioFormatReady = true
                                maybeStartMuxer()
                            }
                        } else if (status >= 0) {
                            emptyPolls = 0
                            val buf = aEnc.getOutputBuffer(status)
                            if ((audioInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                audioInfo.size = 0
                            }
                            if (buf != null && audioInfo.size > 0 &&
                                audioInfo.offset >= 0 &&
                                audioInfo.offset + audioInfo.size <= buf.capacity()
                            ) {
                                val monoAudioPts = clampMonotonicSamplePtsUs(audioInfo.presentationTimeUs, lastMuxedAudioPtsUs)
                                lastMuxedAudioPtsUs = monoAudioPts
                                audioInfo.presentationTimeUs = monoAudioPts

                                buf.position(audioInfo.offset)
                                buf.limit(audioInfo.offset + audioInfo.size)
                                if (muxerStarted && audioTrackIndex >= 0) {
                                    mx.writeSampleData(audioTrackIndex, buf, audioInfo)
                                } else if (pendingSampleBytes + audioInfo.size <= maxPendingSampleBytes) {
                                    val copy = ByteArray(audioInfo.size)
                                    buf.get(copy)
                                    val cloneInfo = MediaCodec.BufferInfo().apply {
                                        set(0, copy.size, monoAudioPts, audioInfo.flags)
                                    }
                                    pendingAudioSamples.add(copy to cloneInfo)
                                    pendingSampleBytes += copy.size.toLong()
                                }
                            }
                            aEnc.releaseOutputBuffer(status, false)
                            if ((audioInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                        }
                    }
                }

                val totalTicks = request.totalTicks.coerceAtLeast(1)
                val subSteps = request.subSteps.coerceIn(1, 2)
                val totalOutputFrames = if (subSteps > 1 && totalTicks > 1) totalTicks * 2 - 1 else totalTicks
                pooledFrameBmp = KodanimaBitmapPool.acquire(width, height, Bitmap.Config.ARGB_8888, Color.WHITE)
                if (subSteps > 1) {
                    prevTickBmp = KodanimaBitmapPool.acquire(width, height, Bitmap.Config.ARGB_8888, Color.WHITE)
                }

                val dstRect = Rect(0, 0, width, height)
                var outFrameIdx = 0

                fun submitBitmapToSurface(bmp: Bitmap) {
                    drainVideo(false)
                    val surface = inputSurface ?: return
                    val nextPtsUs = computeMonotonicVideoPtsUs(outFrameIdx, fps, lastSubmittedVideoPtsUs)
                    lastSubmittedVideoPtsUs = nextPtsUs
                    submittedVideoPtsQueue.addLast(nextPtsUs)
                    val canvas: Canvas = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        try {
                            surface.lockHardwareCanvas()
                        } catch (_: Throwable) {
                            surface.lockCanvas(null)
                        }
                    } else {
                        surface.lockCanvas(null)
                    }
                    try {
                        canvas.drawBitmap(bmp, null, dstRect, blitPaint)
                    } finally {
                        surface.unlockCanvasAndPost(canvas)
                    }
                    outFrameIdx++
                }

                for (tick in 0 until totalTicks) {
                    if (request.isCancelled()) {
                        return@withContext VideoEncodeResult.Failure(ExportFailureReason.Cancelled())
                    }

                    val thermalThrottled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && powerManager != null) {
                        powerManager.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
                    } else false

                    request.onProgress(
                        RenderProgress(
                            fraction = 0.08f + 0.72f * (tick.toFloat() / totalTicks.toFloat()),
                            currentFrame = tick + 1,
                            totalFrames = totalTicks,
                            message = if (thermalThrottled) {
                                "Renderizando quadro ${tick + 1}/$totalTicks (proteção térmica)..."
                            } else {
                                "Renderizando quadro ${tick + 1}/$totalTicks (${container.labelPt})..."
                            },
                            thermalThrottled = thermalThrottled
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
                    if (frameAaPixels != null) {
                        prevAaPixels = frameAaPixels
                    }

                    if (subSteps > 1 && tick > 0 && prevTickBmp != null) {
                        val midBmp = RenderEnhancementEngine.interpolateFrames(prevTickBmp, rendered, 0.5f)
                        try {
                            submitBitmapToSurface(midBmp)
                        } finally {
                            if (!midBmp.isRecycled) midBmp.recycle()
                        }
                    }
                    submitBitmapToSurface(rendered)

                    if (prevTickBmp != null) {
                        val cPrev = Canvas(prevTickBmp)
                        cPrev.drawBitmap(rendered, 0f, 0f, null)
                    }
                    if (rendered !== pooledFrameBmp && !rendered.isRecycled) {
                        rendered.recycle()
                    }

                    if (thermalThrottled) {
                        delay(4L)
                    } else {
                        yield()
                    }
                }

                if (request.isCancelled()) {
                    return@withContext VideoEncodeResult.Failure(ExportFailureReason.Cancelled())
                }

                // Feed mixed PCM audio into AAC/Opus encoder if present (never stalls if no audio)
                audioEncoder?.let { aEnc ->
                    runCatching {
                        val pcm = request.mixedAudio.stereoPcmI16
                        val chunkSamples = 2048 // 1024 stereo frames per packet
                        var offset = 0
                        var audioSpinCount = 0
                        while (offset < pcm.size && !request.isCancelled()) {
                            val inIdx = aEnc.dequeueInputBuffer(5_000L)
                            if (inIdx >= 0) {
                                audioSpinCount = 0
                                val inBuf = aEnc.getInputBuffer(inIdx)
                                if (inBuf != null) {
                                    val count = min(chunkSamples, pcm.size - offset)
                                    val byteCount = count * 2
                                    val tmpBytes = ByteArray(byteCount)
                                    ByteBuffer.wrap(tmpBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(pcm, offset, count)
                                    inBuf.clear()
                                    inBuf.put(tmpBytes)
                                    val frameOffset = offset / request.mixedAudio.channels
                                    val ptsUs = (frameOffset.toLong() * 1_000_000L) / request.mixedAudio.sampleRateHz
                                    aEnc.queueInputBuffer(inIdx, 0, byteCount, ptsUs, 0)
                                    offset += count
                                }
                            } else {
                                audioSpinCount++
                                if (audioSpinCount > MAX_EMPTY_EOS_POLLS) {
                                    abortAudioTrackGracefully()
                                    break
                                }
                            }
                            drainAudio(false)
                        }
                        if (audioEncoder != null) {
                            val eosIdx = aEnc.dequeueInputBuffer(5_000L)
                            if (eosIdx >= 0) {
                                val totalAudioFrames = pcm.size / request.mixedAudio.channels
                                val eosPtsUs = (totalAudioFrames.toLong() * 1_000_000L) / request.mixedAudio.sampleRateHz
                                aEnc.queueInputBuffer(eosIdx, 0, 0, eosPtsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            }
                            drainAudio(true)
                        }
                    }.onFailure {
                        abortAudioTrackGracefully()
                    }
                }
                if (!audioFormatReady) {
                    abortAudioTrackGracefully()
                }

                request.onProgress(
                    RenderProgress(
                        fraction = 0.90f,
                        currentFrame = totalOutputFrames,
                        totalFrames = totalOutputFrames,
                        message = "Finalizando muxer ${container.labelPt}..."
                    )
                )
                activeEncoder.signalEndOfInputStream()
                drainVideo(true)

                if (!outFile.exists() || outFile.length() <= 0L) {
                    return@withContext VideoEncodeResult.Failure(
                        ExportFailureReason.MuxerError("Arquivo final de vídeo vazio ou corrompido.")
                    )
                }

                VideoEncodeResult.Success(
                    outputFile = outFile,
                    backendUsed = VideoBackend.ANDROID_MEDIACODEC
                )
            } catch (t: Throwable) {
                if (request.isCancelled()) {
                    VideoEncodeResult.Failure(ExportFailureReason.Cancelled())
                } else {
                    VideoEncodeResult.Failure(
                        ExportFailureReason.MuxerError(
                            "Falha no MediaCodec/MediaMuxer: ${t.localizedMessage ?: t.javaClass.simpleName}"
                        )
                    )
                }
            } finally {
                KodanimaBitmapPool.release(pooledFrameBmp)
                KodanimaBitmapPool.release(prevTickBmp)
                try { encoder?.stop() } catch (_: Throwable) {}
                try { encoder?.release() } catch (_: Throwable) {}
                try { inputSurface?.release() } catch (_: Throwable) {}
                try { audioEncoder?.stop() } catch (_: Throwable) {}
                try { audioEncoder?.release() } catch (_: Throwable) {}
                if (muxerStarted) {
                    try { muxer?.stop() } catch (_: Throwable) {}
                }
                try { muxer?.release() } catch (_: Throwable) {}
            }
        }

    private fun buildMimeCandidates(container: ExportContainer, codec: ExportCodec): List<String> {
        return when (container) {
            ExportContainer.WEBM -> when (codec) {
                ExportCodec.VP8 -> listOf(MediaFormat.MIMETYPE_VIDEO_VP8, MediaFormat.MIMETYPE_VIDEO_VP9)
                ExportCodec.AV1 -> listOf("video/av01", MediaFormat.MIMETYPE_VIDEO_VP9, MediaFormat.MIMETYPE_VIDEO_VP8)
                else -> listOf(MediaFormat.MIMETYPE_VIDEO_VP9, MediaFormat.MIMETYPE_VIDEO_VP8)
            }
            else -> when (codec) {
                ExportCodec.HEVC -> listOf(MediaFormat.MIMETYPE_VIDEO_HEVC, MediaFormat.MIMETYPE_VIDEO_AVC)
                ExportCodec.AV1 -> listOf("video/av01", MediaFormat.MIMETYPE_VIDEO_AVC)
                else -> listOf(MediaFormat.MIMETYPE_VIDEO_AVC)
            }
        }
    }

    private fun createPreferredEncoder(mime: String): MediaCodec {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            val hwCodecName = list.codecInfos.firstOrNull { info ->
                info.isEncoder && info.isHardwareAccelerated && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
            }?.name
            if (!hwCodecName.isNullOrBlank()) {
                return MediaCodec.createByCodecName(hwCodecName)
            }
        }
        return MediaCodec.createEncoderByType(mime)
    }
}
