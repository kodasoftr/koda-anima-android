package com.example.engine

import com.example.model.AnimationProject
import com.example.model.ExportContainer
import com.example.model.ExportSettings
import com.example.model.ResolutionSource
import com.example.model.ResolvedExportDimensions
import com.example.model.ScaleAlgorithm
import com.example.model.Toggleable

/**
 * Single Source of Truth for export dimensions across BOTH Video and GIF.
 *
 * Strictly computes dimensions from:
 * 1. Explicit [ResolutionSource] (CANVAS = `project.resolution`, CAMERA = `project.camera3D.captureWidth x captureHeight`)
 * 2. Optional opt-in scale filter (`settings.filters.scale`)
 * 3. Video YUV420 even-dimension explicit edge padding (NEVER silent bit-mask cropping!)
 *
 * ZERO dependency on `LocalDensity`, `WindowMetrics`, `DisplayMetrics`, or `View` bounds.
 */
object ResolutionResolver {

    const val MIN_DIMENSION_PX = 2
    const val MAX_DIMENSION_PX = 4096

    fun resolve(
        project: AnimationProject,
        settings: ExportSettings,
        container: ExportContainer = settings.container
    ): ResolvedExportDimensions = resolveRaw(
        canvasWidth = project.resolution.width,
        canvasHeight = project.resolution.height,
        cameraEnabled = project.camera3D.isEnabled,
        cameraWidth = project.camera3D.captureWidth,
        cameraHeight = project.camera3D.captureHeight,
        settings = settings,
        container = container
    )

    fun resolveRaw(
        canvasWidth: Int,
        canvasHeight: Int,
        cameraEnabled: Boolean,
        cameraWidth: Int,
        cameraHeight: Int,
        settings: ExportSettings,
        container: ExportContainer = settings.container
    ): ResolvedExportDimensions {
        val camEnabled = cameraEnabled
        var fellBackToCanvas = false
        var warning: String? = null

        val effectiveSource: ResolutionSource
        val rawW: Int
        val rawH: Int

        when (settings.resolutionSource) {
            ResolutionSource.CAMERA -> {
                if (camEnabled) {
                    effectiveSource = ResolutionSource.CAMERA
                    rawW = cameraWidth.coerceIn(MIN_DIMENSION_PX, MAX_DIMENSION_PX)
                    rawH = cameraHeight.coerceIn(MIN_DIMENSION_PX, MAX_DIMENSION_PX)
                } else {
                    effectiveSource = ResolutionSource.CANVAS
                    fellBackToCanvas = true
                    rawW = canvasWidth.coerceIn(MIN_DIMENSION_PX, MAX_DIMENSION_PX)
                    rawH = canvasHeight.coerceIn(MIN_DIMENSION_PX, MAX_DIMENSION_PX)
                    warning = "Câmera desativada no projeto; usando resolução integral do Canvas (${rawW}x${rawH})."
                }
            }
            ResolutionSource.CANVAS -> {
                effectiveSource = ResolutionSource.CANVAS
                rawW = canvasWidth.coerceIn(MIN_DIMENSION_PX, MAX_DIMENSION_PX)
                rawH = canvasHeight.coerceIn(MIN_DIMENSION_PX, MAX_DIMENSION_PX)
            }
        }

        // Only rescale when user explicitly opts into the scale filter
        var outW = rawW
        var outH = rawH
        val scaleCfg = settings.filters.scale
        if (scaleCfg is Toggleable.Enabled) {
            val (algo, targetDims) = scaleCfg.value
            if (algo != ScaleAlgorithm.NONE && targetDims.first >= MIN_DIMENSION_PX && targetDims.second >= MIN_DIMENSION_PX) {
                outW = targetDims.first.coerceIn(MIN_DIMENSION_PX, MAX_DIMENSION_PX)
                outH = targetDims.second.coerceIn(MIN_DIMENSION_PX, MAX_DIMENSION_PX)
            }
        }

        // Video codecs (YUV420 / H.264 macroblocks) require even (or optional 16px aligned) width & height:
        // NEVER crop pixels with (w and 1.inv()); explicitly pad edge-extended border upward.
        val encW: Int
        val encH: Int
        val padRight: Int
        val padBottom: Int
        val padded: Boolean

        val requiredMultiple = if (container.isVideo && settings.align16pxForMp4) 16 else if (container.isVideo) 2 else 1
        if (requiredMultiple > 1 && ((outW % requiredMultiple) != 0 || (outH % requiredMultiple) != 0)) {
            encW = ((outW + requiredMultiple - 1) / requiredMultiple) * requiredMultiple
            encH = ((outH + requiredMultiple - 1) / requiredMultiple) * requiredMultiple
            padRight = encW - outW
            padBottom = encH - outH
            padded = true
            val padNote = "Dimensão (${outW}x${outH}) alinhada para múltiplo de ${requiredMultiple}px (+${padRight}x+${padBottom}px) sem corte."
            warning = if (warning.isNullOrBlank()) padNote else "$warning $padNote"
        } else {
            encW = outW
            encH = outH
            padRight = 0
            padBottom = 0
            padded = false
        }

        return ResolvedExportDimensions(
            source = effectiveSource,
            logicalWidth = rawW,
            logicalHeight = rawH,
            outputWidth = outW,
            outputHeight = outH,
            encodedWidth = encW,
            encodedHeight = encH,
            cameraActive = camEnabled && !fellBackToCanvas,
            fellBackToCanvas = fellBackToCanvas,
            paddedForYuv420 = padded,
            padRightPx = padRight,
            padBottomPx = padBottom,
            warningMessage = warning
        )
    }

    fun resolveWith16pxAlignment(
        canvasWidth: Int,
        canvasHeight: Int,
        cameraEnabled: Boolean,
        cameraWidth: Int,
        cameraHeight: Int,
        settings: ExportSettings,
        container: ExportContainer = settings.container
    ): ResolvedExportDimensions = resolveRaw(
        canvasWidth = canvasWidth,
        canvasHeight = canvasHeight,
        cameraEnabled = cameraEnabled,
        cameraWidth = cameraWidth,
        cameraHeight = cameraHeight,
        settings = settings.copy(align16pxForMp4 = true),
        container = container
    )
}
