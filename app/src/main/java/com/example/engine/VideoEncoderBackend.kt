package com.example.engine

import android.content.Context
import com.example.model.AnimationProject
import com.example.model.ExportCodec
import com.example.model.ExportContainer
import com.example.model.ExportFailureReason
import com.example.model.ExportQuality
import com.example.model.ExportSettings
import com.example.model.ExportWebPreset
import com.example.model.FallbackNotice
import com.example.model.RenderProgress
import com.example.model.ResolvedExportDimensions
import com.example.model.VideoBackend
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class VideoEncodeRequest(
    val project: AnimationProject,
    val settings: ExportSettings,
    val dimensions: ResolvedExportDimensions,
    val outputFile: File,
    val fps: Int,
    val bitrateBps: Int,
    val totalTicks: Int,
    val subSteps: Int,
    val mixedAudio: AudioMixer.MixedAudioResult,
    val isCancelled: () -> Boolean,
    val onProgress: (RenderProgress) -> Unit
)

sealed class VideoEncodeResult {
    data class Success(
        val outputFile: File,
        val backendUsed: VideoBackend,
        val fallbackNotice: FallbackNotice? = null
    ) : VideoEncodeResult()

    data class Failure(
        val reason: ExportFailureReason
    ) : VideoEncodeResult()
}

interface VideoEncoderBackend {
    val backendType: VideoBackend

    fun supports(container: ExportContainer, codec: ExportCodec): Boolean

    suspend fun encode(context: Context, request: VideoEncodeRequest): VideoEncodeResult
}

object ExportParameterCalculator {

    fun resolveEffectiveFps(project: AnimationProject, settings: ExportSettings): Int {
        val baseFps = project.fps.coerceIn(1, 60)
        val presetFps = if (settings.webPreset != ExportWebPreset.NONE && settings.webPreset.suggestedFps > 0) {
            settings.webPreset.suggestedFps
        } else 0
        val chosen = when {
            settings.fpsOverride > 0 -> settings.fpsOverride
            presetFps > 0 -> presetFps
            else -> baseFps
        }.coerceIn(1, 120)

        return if (settings.fpsInterpolationEnabled) {
            max(chosen, min(60, max(baseFps * 2, chosen)))
        } else {
            chosen
        }
    }

    fun resolveEffectiveBitrateBps(
        dims: ResolvedExportDimensions,
        fps: Int,
        settings: ExportSettings
    ): Int {
        if (settings.customBitrateKbps > 0) {
            return (settings.customBitrateKbps.coerceIn(300, 120_000)) * 1000
        }
        if (settings.webPreset != ExportWebPreset.NONE && settings.webPreset.suggestedBitrateKbps > 0) {
            val presetBase = settings.webPreset.suggestedBitrateKbps * 1000L
            return (presetBase * settings.quality.bitrateScale).roundToInt().coerceIn(500_000, 80_000_000)
        }
        val pixelsPerSec = dims.encodedWidth.toDouble() * dims.encodedHeight.toDouble() * fps.coerceIn(1, 60)
        val raw = (pixelsPerSec * 0.16 * settings.quality.bitrateScale).roundToInt()
        return raw.coerceIn(800_000, 60_000_000)
    }

    fun resolveCodecForContainer(settings: ExportSettings): ExportCodec {
        if (settings.webPreset != ExportWebPreset.NONE) {
            return settings.webPreset.codec
        }
        return when (settings.container) {
            ExportContainer.GIF -> ExportCodec.GIF89A
            ExportContainer.WEBM -> when (settings.codec) {
                ExportCodec.VP8, ExportCodec.VP9, ExportCodec.AV1 -> settings.codec
                else -> ExportCodec.VP9
            }
            ExportContainer.MP4, ExportContainer.MOV -> when (settings.codec) {
                ExportCodec.H264, ExportCodec.HEVC, ExportCodec.AV1 -> settings.codec
                else -> ExportCodec.H264
            }
        }
    }

    fun applyWebPresetPreservingResolution(
        current: ExportSettings,
        preset: ExportWebPreset
    ): ExportSettings {
        if (preset == ExportWebPreset.NONE) {
            return current.copy(webPreset = ExportWebPreset.NONE)
        }
        return current.copy(
            webPreset = preset,
            container = preset.container,
            codec = preset.codec,
            fpsOverride = if (preset.suggestedFps > 0) preset.suggestedFps else current.fpsOverride,
            customBitrateKbps = preset.suggestedBitrateKbps
            // Explicitly NEVER modifies current.resolutionSource (Canvas vs Camera remains user's sole choice)
        )
    }
}
