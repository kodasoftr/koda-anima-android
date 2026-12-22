package com.example.engine

import com.example.model.AntiAliasingMode
import java.nio.ByteBuffer
import kotlin.math.cos
import kotlin.math.sin

sealed class NativeBridgeResult<out T> {
    data class Success<T>(val value: T) : NativeBridgeResult<T>()
    data class Error(val message: String, val cause: Throwable? = null) : NativeBridgeResult<Nothing>()
}

data class ClippedStageVertex(
    val sx: Float,
    val sy: Float,
    val camZ: Float,
    val u: Float,
    val v: Float
)

/**
 * Hybrid JNI bridge to the `kodanima_core` Rust native library (`rust-core/`).
 *
 * When compiled `.so` binaries are present in `app/src/main/jniLibs/<abi>/libkodanima_core.so`,
 * hybrid 2D+3D near-plane frustum clipping, batch .zip/.rar extraction, Krita `.kpp/.bundle/.gbr`
 * parsing & dab stamping, QUIC/bincode LAN deltas, texture decoding, AA filtering, and frame
 * interpolation execute on the native Rust core; otherwise it transparently uses pure-Kotlin fallbacks.
 */
object NativeRustBridge {

    private var nativeLoaded: Boolean = false
    private var loadAttempted: Boolean = false

    @Synchronized
    fun isNativeAvailable(): Boolean {
        if (!loadAttempted) {
            loadAttempted = true
            nativeLoaded = try {
                System.loadLibrary("kodanima_core")
                nativePing()
            } catch (_: UnsatisfiedLinkError) {
                false
            } catch (_: Throwable) {
                false
            }
        }
        return nativeLoaded
    }

    @JvmStatic
    external fun nativePing(): Boolean

    @JvmStatic
    external fun nativeDecodeTextureRgba(
        rawBytes: ByteArray,
        extHint: String,
        outDims: IntArray
    ): IntArray?

    @JvmStatic
    external fun nativeApplyPostAaArgb(
        srcArgb: IntArray,
        prevArgb: IntArray?,
        width: Int,
        height: Int,
        modeId: Int
    ): IntArray?

    @JvmStatic
    external fun nativeInterpolateFrameArgb(
        prevArgb: IntArray,
        nextArgb: IntArray,
        width: Int,
        height: Int,
        alpha: Float
    ): IntArray?

    @JvmStatic
    external fun nativeNormalizeArchivePath(rawRef: String): String?

    @JvmStatic
    external fun nativeClipAndProjectStageQuad(
        quadXyzuv: FloatArray,
        yawDeg: Float,
        pitchDeg: Float,
        focal: Float,
        vpCx: Float,
        vpCy: Float,
        nearZ: Float
    ): FloatArray?

    @JvmStatic
    external fun nativeImportArchivePackageToDir(
        archiveBytes: ByteArray,
        extHint: String,
        destDirPath: String
    ): String?

    @JvmStatic
    external fun nativeParseKritaBrushPackage(
        rawBytes: ByteArray,
        fileName: String
    ): String?

    @JvmStatic
    external fun nativeStampKritaStrokeArgb(
        targetArgb: IntArray,
        width: Int,
        height: Int,
        pointsXypFlat: FloatArray,
        argbColor: Int,
        brushSize: Float,
        spacing: Float,
        hardness: Float,
        flow: Float,
        tipAlpha: ByteArray?,
        tipW: Int,
        tipH: Int
    ): Boolean

    @JvmStatic
    external fun nativeStampKritaStrokeDirectBuffer(
        targetDirect: ByteBuffer,
        width: Int,
        height: Int,
        pointsXypFlat: FloatArray,
        argbColor: Int,
        brushSize: Float,
        spacing: Float,
        hardness: Float,
        strokeOpacity: Float,
        flow: Float,
        angleDeg: Float,
        aspectRatio: Float,
        tipAlpha: ByteArray?,
        tipW: Int,
        tipH: Int,
        isRgbaByteOrder: Boolean,
        outDirtyRect: IntArray?
    ): Boolean

    @JvmStatic
    external fun nativeCreateSymbolTimelineJson(
        timelineJson: String,
        requestJson: String
    ): String?

    @JvmStatic
    external fun nativeEncodeLanDeltaBinary(packetJson: String): ByteArray?

    @JvmStatic
    external fun nativeDecodeLanDeltaBinary(frameBytes: ByteArray): String?

    @JvmStatic
    external fun nativeStartMdnsRoom(
        serviceInstance: String,
        hostIp: String,
        tcpPort: Int,
        roomId: String,
        hostName: String
    ): Boolean

    @JvmStatic
    external fun nativeStopMdnsRoom()

    @JvmStatic
    external fun nativeExportInit(): Int

    @JvmStatic
    external fun nativeExportWake(): Int

    @JvmStatic
    external fun nativeExportBeginDrain(): Int

    @JvmStatic
    external fun nativeExportEnterSleep(): Int

    @JvmStatic
    external fun nativeExportRelease(): Int

    @JvmStatic
    external fun nativeExportStatus(): Int

    @JvmStatic
    external fun nativeExportRequestCancel()

    @JvmStatic
    external fun nativeExportProcessFrameArgb(
        srcArgb: IntArray,
        srcW: Int,
        srcH: Int,
        dstW: Int,
        dstH: Int,
        sharpenAmount: Float,
        ditherDeband: Boolean,
        scaleAlgo: Int,
        colorSpace: Int
    ): IntArray?

    @JvmStatic
    external fun nativeExportArgbToI420Padded(
        srcArgb: IntArray,
        srcW: Int,
        srcH: Int,
        outDims: IntArray
    ): ByteArray?

    @JvmStatic
    external fun nativeGifStreamBegin(
        width: Int,
        height: Int,
        repeatCount: Int,
        dither: Boolean
    ): Long

    @JvmStatic
    external fun nativeGifStreamPushFrame(
        handle: Long,
        argbPixels: IntArray,
        delayCs: Int
    ): Boolean

    @JvmStatic
    external fun nativeGifStreamFinish(handle: Long): ByteArray?

    @JvmStatic
    external fun nativeMixAudioTrackStereo(
        pcmSamples: ShortArray,
        startSec: Double,
        trimInSec: Double,
        trimOutSec: Double,
        volumePercent: Int,
        muted: Boolean,
        solo: Boolean,
        fadeInSec: Float,
        fadeOutSec: Float,
        totalDurationSec: Double,
        sampleRateHz: Int
    ): ShortArray?

    @JvmStatic
    external fun nativeGetHardwareCapabilitiesJson(
        supportsVulkan: Boolean,
        glesMajor: Int,
        gpuRendererHint: String
    ): String?

    @JvmStatic
    external fun nativeSetPowerProfile(profileCode: String): String?

    @JvmStatic
    external fun nativeSetThermalState(thermalCode: String): String?

    @JvmStatic
    external fun nativeSetRustModuleEnabled(moduleId: String, enabled: Boolean): String?

    @JvmStatic
    external fun nativeGetOrchestratorStatusJson(): String?

    @JvmStatic
    external fun nativeNotifyPenUp()

    @JvmStatic
    external fun nativeConfigureContinuousCanvasJson(
        minZoom: Float,
        maxZoom: Float,
        anisotropy: Float,
        requestedZoom: Float,
        maxMipLevels: Int
    ): String?

    @JvmStatic
    external fun nativeCommitStrokeDirtyRectArgb(
        layerDstArgb: IntArray,
        dstW: Int,
        dstH: Int,
        patchArgb: IntArray,
        patchX: Int,
        patchY: Int,
        patchW: Int,
        patchH: Int,
        opacity: Float
    ): IntArray?

    @JvmStatic
    external fun nativeGenerateMipLevelArgb(
        srcArgb: IntArray,
        srcW: Int,
        srcH: Int
    ): IntArray?

    @JvmStatic
    external fun nativeSelectContinuousMipLevel(
        screenPxPerProjPx: Float,
        maxLevels: Int
    ): Int

    @JvmStatic
    external fun nativeSetActiveColor(argbColor: Int): Int

    @JvmStatic
    external fun nativeGetActiveColor(): Int

    @JvmStatic
    external fun nativeResolveLocale(rawLocaleTag: String): String?

    @JvmStatic
    external fun nativeGetTranslationCatalogJson(localeTag: String): String?

    @JvmStatic
    external fun nativeBlitDirtyRectToNativeSurface(
        surface: android.view.Surface,
        srcDirect: ByteBuffer,
        width: Int,
        height: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int
    ): Boolean

    @JvmStatic
    external fun nativeFloodFillBounded(
        refArgb: IntArray,
        width: Int,
        height: Int,
        seedX: Int,
        seedY: Int,
        tolerance: Int,
        expandPx: Int,
        closeGapsPx: Int,
        outBounds: IntArray
    ): ByteArray?

    @JvmStatic
    external fun nativeCancelFloodFill()

    @JvmStatic
    external fun nativeTransformPointsAffine2D(
        pointsXy: FloatArray,
        pivotX: Float,
        pivotY: Float,
        dx: Float,
        dy: Float,
        scaleX: Float,
        scaleY: Float,
        rotDeg: Float
    ): FloatArray?

    @JvmStatic
    external fun nativeMeshWarpRgba(
        srcArgb: IntArray,
        srcW: Int,
        srcH: Int,
        dstW: Int,
        dstH: Int,
        gridN: Int,
        ctrlXy: FloatArray
    ): IntArray?

    @JvmStatic
    external fun nativeApplyColorJitterArgb(
        argb: Int,
        dabIndex: Int,
        seed: Int,
        hueJitter: Float,
        satJitter: Float,
        valJitter: Float
    ): Int

    @JvmStatic
    external fun nativeReconcileCoopCommit(
        authorId: String,
        strokeId: String,
        tilesReady: Boolean
    ): Boolean

    @JvmStatic
    external fun nativePlanSymbolFlyweightAndCull(
        itemsJson: String,
        vpLeft: Float,
        vpTop: Float,
        vpRight: Float,
        vpBottom: Float
    ): String?

    @JvmStatic
    external fun nativeSetPowerSubModeJson(subModeCode: String): String?

    @JvmStatic
    external fun nativeGetPowerPolicyJson(): String?

    @JvmStatic
    external fun nativeIngestStylusDirectBuffer(
        sampleDirect: ByteBuffer,
        timestampMs: Long,
        brushRadiusPx: Float
    ): FloatArray?

    @JvmStatic
    external fun nativePlanViewportChunksJson(
        sliceId: Long,
        generation: Long,
        vpLeft: Float,
        vpTop: Float,
        vpRight: Float,
        vpBottom: Float,
        screenPxPerWorldPx: Float,
        brushRadiusPx: Float,
        overscanWorld: Float
    ): String?

    @JvmStatic
    external fun nativeStageChunkBackAndTrySwap(
        sliceId: Long,
        generation: Long,
        lodLevel: Int,
        cx: Int,
        cy: Int,
        chunkSpan: Float,
        trySwap: Boolean
    ): Boolean

    @JvmStatic
    external fun nativePushCoopJitterAndSmooth(
        peerId: String,
        seqId: Int,
        strokeId: String,
        pointsXyp: FloatArray,
        flush: Boolean
    ): FloatArray?

    @JvmStatic
    external fun nativePlanModule3InstancedBatchesJson(
        inputsJson: String,
        vpLeft: Float,
        vpTop: Float,
        vpRight: Float,
        vpBottom: Float
    ): String?

    @JvmStatic
    external fun nativeComputePlayProjection(
        bufW: Int,
        bufH: Int,
        projW: Float,
        projH: Float
    ): FloatArray?

    @JvmStatic
    external fun nativeProbeExtendedHardwareProfileJson(
        supportsVulkan: Boolean,
        glesMajor: Int,
        gpuRendererHint: String,
        maxTextureSize: Int,
        maxColorAttachments: Int,
        supportsFloatFbo: Boolean,
        supportsFrontBufferExt: Boolean,
        availableRamMb: Int,
        displayMaxHz: Int
    ): String?

    @JvmStatic
    external fun nativeApplyThreadAffinityBestEffort(policyCode: String): Boolean

    @JvmStatic
    external fun nativeSetDisplayAndRamMetrics(
        displayMaxHz: Int,
        frontBufferSupported: Boolean
    ): String?

    @JvmStatic
    external fun nativeOnLifecyclePause(): String?

    @JvmStatic
    external fun nativeOnLifecycleResume(): String?

    @JvmStatic
    external fun nativeRaycastMeshBvh(
        ox: Float,
        oy: Float,
        oz: Float,
        dx: Float,
        dy: Float,
        dz: Float,
        vertices: FloatArray,
        uvs: FloatArray,
        indices: IntArray
    ): FloatArray?

    @JvmStatic
    external fun nativePaint3DSphericalArgb(
        targetArgb: IntArray,
        texW: Int,
        texH: Int,
        vertices: FloatArray,
        uvs: FloatArray,
        indices: IntArray,
        hitX: Float,
        hitY: Float,
        hitZ: Float,
        worldRadius: Float,
        argbColor: Int,
        opacity: Float,
        hardness: Float,
        isEraser: Boolean,
        symMask: Int,
        outDirtyRect: IntArray?
    ): Boolean

    @JvmStatic
    external fun nativeApplyUvSeamPaddingArgb(
        targetArgb: IntArray,
        width: Int,
        height: Int,
        radiusPx: Int
    ): Int

    @JvmStatic
    external fun nativeBucketFillUvArgb(
        targetArgb: IntArray,
        width: Int,
        height: Int,
        seedX: Int,
        seedY: Int,
        fillArgb: Int,
        tolerance: Int,
        outBounds: IntArray?
    ): Boolean

    @JvmStatic
    external fun nativeDecimateMeshPacked(
        positions: FloatArray,
        normals: FloatArray,
        uvs: FloatArray,
        indices: IntArray,
        maxTriangles: Int,
        outCounts: IntArray
    ): IntArray?

    @JvmStatic
    external fun nativeCompressLanVaultZip(jsonPayload: String): ByteArray?

    @JvmStatic
    external fun nativeDecompressLanVaultZip(zipBytes: ByteArray): String?

    @JvmStatic
    external fun nativeStampCustomBrushDirectBuffer(
        targetDirect: ByteBuffer,
        width: Int,
        height: Int,
        styleCode: String,
        points5f: FloatArray,
        primaryArgb: Int,
        secondaryArgb: Int,
        multiColorsArgb: IntArray?,
        multiMix: Float,
        brushSize: Float,
        opacity: Float,
        hardness: Float,
        spacing: Float,
        biteSize: Float,
        wcColorShift: Float,
        wcBlurBleed: Float,
        wcAutoDots: Boolean,
        wcShapeIdx: Int,
        wcSettled: Boolean,
        troinhaSeed: Long,
        troinhaMechanics: String,
        sceneryShapeIdx: Int,
        sceneryBlur: Float,
        sceneryParticles: Float,
        isRgbaByteOrder: Boolean,
        outDirtyRect: IntArray?
    ): Boolean

    @JvmStatic
    external fun nativeFloodFillCanonicalRgba8(
        targetArgb: IntArray,
        width: Int,
        height: Int,
        seedX: Int,
        seedY: Int,
        fillArgb: Int,
        tolerance: Int,
        isPremultipliedInput: Boolean,
        outBounds: IntArray?
    ): Boolean

    @JvmStatic
    external fun nativePackKhqZip(
        manifestJson: String,
        pagesJsonList: Array<String>,
        fontNames: Array<String>,
        fontBlobs: Array<ByteArray>
    ): ByteArray?

    @JvmStatic
    external fun nativeUnpackKhqZip(zipBytes: ByteArray): Array<String>?

    @JvmStatic
    external fun nativeMangaSmoothStrokeXYP(
        pointsXyp: FloatArray,
        stabilizer: Int,
        brushId: Int
    ): FloatArray?

    @JvmStatic
    external fun nativeMangaRenderStrokeArgb(
        targetArgb: IntArray,
        width: Int,
        height: Int,
        pointsXyp: FloatArray,
        argbColor: Int,
        brushSize: Float,
        opacity: Float,
        brushId: Int,
        oneBit: Boolean,
        outDirtyRect: IntArray?
    ): Boolean

    @JvmStatic
    external fun nativeMangaComposeLayerArgb(
        dstArgb: IntArray,
        srcArgb: IntArray,
        blendId: Int,
        layerAlpha: Float,
        maskBelowArgb: IntArray?
    ): Boolean

    @JvmStatic
    external fun nativeMangaApplyHslBlurArgb(
        pixelsArgb: IntArray,
        width: Int,
        height: Int,
        hueDeg: Float,
        satDelta: Float,
        lumDelta: Float,
        blurRadius: Float
    ): Boolean

    @JvmStatic
    external fun nativeFloodFillBoundedSafe(
        refArgb: IntArray,
        width: Int,
        height: Int,
        seedX: Int,
        seedY: Int,
        tolerance: Int,
        expandPx: Int,
        closeGapsPx: Int,
        abortOnOuterPerimeter: Boolean,
        aaFeather: Boolean,
        outMeta: IntArray
    ): ByteArray?

    @JvmStatic
    external fun nativeRenderPaperTextureArgb(
        outArgb: IntArray,
        width: Int,
        height: Int,
        patternId: Int,
        primaryArgb: Int,
        secondaryArgb: Int,
        intensity: Float
    ): Boolean

    @JvmStatic
    external fun nativeDeformMeshDualQuaternion(
        restXy: FloatArray,
        bonesFlat: FloatArray,
        weightsFlat: FloatArray?
    ): FloatArray?

    @JvmStatic
    external fun nativeStepOrbitCameraPhysics(
        yawDeg: Float,
        pitchDeg: Float,
        zoom: Float,
        panX: Float,
        panY: Float,
        velYaw: Float,
        velPitch: Float,
        velZoom: Float,
        velPanX: Float,
        velPanY: Float,
        dtSec: Float,
        damping: Float
    ): FloatArray?

    @JvmStatic
    external fun nativeSolveAxisLockedGizmoDelta(
        mode: Int,
        axisLock: Int,
        screenDx: Float,
        screenDy: Float,
        axisXDx: Float,
        axisXDy: Float,
        axisYDx: Float,
        axisYDy: Float,
        axisZDx: Float,
        axisZDy: Float
    ): FloatArray?

    @JvmStatic
    external fun nativeStabilizeRealtimeStylusPoint(
        prevX: Float,
        prevY: Float,
        rawX: Float,
        rawY: Float,
        velocityPx: Float,
        stabilizerLevel: Int,
        lazyRadiusPx: Float
    ): FloatArray?

    @JvmStatic
    external fun nativeEvalLayer2DTween(
        kfsFlat: FloatArray,
        tickFloat: Float,
        autoInterp: Boolean
    ): FloatArray?

    @JvmStatic
    external fun nativeGenerateScreentonePatternArgb(
        outArgb: IntArray,
        width: Int,
        height: Int,
        patternKind: Int,
        density: Float,
        angleDeg: Float,
        spacingPx: Float,
        intensity: Float,
        inkArgb: Int,
        oneBit: Boolean
    ): Boolean

    @JvmStatic
    external fun nativeGenerateSpeedOrFocusLines(
        isRadial: Boolean,
        cx: Float,
        cy: Float,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        innerR: Float,
        outerR: Float,
        count: Int,
        thickness: Float,
        intensity: Float,
        seed: Int
    ): FloatArray?

    @JvmStatic
    external fun nativeSplitKomaPanelPolygon(
        polyXy: FloatArray,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        gutterPx: Float
    ): FloatArray?

    @JvmStatic
    external fun nativeComputeCspStrokeWaveform(
        brushSize: Float,
        hardness: Float,
        stabilization: Int,
        antiAliasLevel: Int,
        taperStrength: Float,
        aspectRatio: Float,
        samples: Int
    ): FloatArray?

    @JvmStatic
    external fun nativeStabilizeAndCorrectStrokeXYP(
        rawXyp: FloatArray,
        stabilization: Int,
        postCorrection: Int,
        antiAliasLevel: Int
    ): FloatArray?

    @JvmStatic
    external fun nativeHsvToArgb(hueDeg: Float, sat: Float, value: Float, alpha: Int): Int

    @JvmStatic
    external fun nativeArgbToHsv(argb: Int): FloatArray?

    @JvmStatic
    external fun nativeComputeNavigatorViewportRect(
        zoom: Float,
        panX: Float,
        panY: Float,
        projectW: Float,
        projectH: Float
    ): FloatArray?

    @JvmStatic
    external fun nativeEvalBlendModeArgb(dstArgb: Int, srcArgb: Int, modeId: Int, opacity: Float): Int

    @JvmStatic
    external fun nativeDefaultDockLayoutJson(profileId: String, viewportWDp: Float, viewportHDp: Float): String?

    @JvmStatic
    external fun nativeDispatchDockActionJson(
        profileId: String,
        currentJson: String,
        action: String,
        panelId: String,
        regionId: String,
        deltaA: Float,
        deltaB: Float,
        viewportWDp: Float,
        viewportHDp: Float
    ): String?

    @JvmStatic
    external fun nativeResolveThemeTokens(bg: Int, panel: Int, accent: Int, text: Int, isLight: Boolean): IntArray?

    @JvmStatic
    external fun nativePropagateLinkedSwatchArgb(strokeColors: IntArray, oldArgb: Int, newArgb: Int): IntArray?

    @JvmStatic
    external fun nativeEvalScreentoneDotMask(
        x: Float,
        y: Float,
        frequencyLpi: Float,
        angleDeg: Float,
        density01: Float
    ): Boolean

    @JvmStatic
    external fun nativeCloseGapLevelToPx(level: Int): Int

    @JvmStatic
    external fun nativeApplyFlaxColorEffectArgb(
        srcArgb: Int,
        effectMode: Int,
        amount01: Float,
        tintArgb: Int
    ): Int

    @JvmStatic
    external fun nativeEvalFlaxTweenProgress(t01: Float, tweenMode: Int, easeNeg1To1: Float): Float

    @JvmStatic
    external fun nativeSwitchWorkspaceProfileJson(
        profileId: String,
        savedJson: String,
        viewportWDp: Float,
        viewportHDp: Float
    ): String?

    @JvmStatic
    external fun nativeSetActiveToolJson(profileId: String, rawToolId: String): String?

    @JvmStatic
    external fun nativeGetActiveToolId(profileId: String): String?

    @JvmStatic
    external fun nativeGetToolCatalogJson(profileId: String): String?

    @JvmStatic
    external fun nativeResolveKeymapActionJson(profileId: String, keyCombo: String): String?

    @JvmStatic
    external fun nativeGetKeymapCatalogJson(profileId: String): String?

    @JvmStatic
    external fun nativeBuildSelectionShapePolygon(
        shapeId: String,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        segments: Int
    ): FloatArray?

    @JvmStatic
    external fun nativeExpandShrinkSelectionPolygon(pointsXy: FloatArray, deltaPx: Float): FloatArray?

    @JvmStatic
    external fun nativeFlipSelectionPolygon(
        pointsXy: FloatArray,
        flipX: Boolean,
        pivotX: Float,
        pivotY: Float
    ): FloatArray?

    @JvmStatic
    external fun nativeApplySelectionActionJson(
        stateJson: String,
        action: String,
        argA: Float,
        argB: Float,
        argC: Float,
        argD: Float
    ): String?

    @JvmStatic
    external fun nativeTonyPaintModeApplies(paintModeId: Int, dstAlpha: Int): Boolean

    @JvmStatic
    external fun nativeClipEffectiveFillExpandPx(areaScalingPx: Int): Int

    @JvmStatic
    external fun nativeComputeDockSnapZoneJson(
        profileId: String,
        panelId: String,
        cursorXDp: Float,
        cursorYDp: Float,
        viewportWDp: Float,
        viewportHDp: Float
    ): String?

    @JvmStatic
    external fun nativeResolveThreeWheelThemeTokensJson(
        bgArgb: Int,
        panelArgb: Int,
        accentArgb: Int
    ): String?

    @JvmStatic
    external fun nativeTonyEvalArtLayerAlpha(
        activeLayerId: Int,
        targetLayerId: Int,
        drawingViewIsolated: Boolean
    ): Float

    @JvmStatic
    external fun nativeClipExpressionColorArgb(srcArgb: Int, exprModeId: Int): Int

    @JvmStatic
    external fun nativeFlaxEvalEaseCurvePoints(
        tweenMode: Int,
        easeNeg1To1: Float,
        steps: Int
    ): FloatArray?

    @JvmStatic
    external fun nativeComputeBrushDabSpacingPx(radiusPx: Float, baseSpacingRatio: Float): Float

    @JvmStatic
    external fun nativeBrushTipMask(
        radiusPx: Float,
        hardness: Float,
        shapeId: Int,
        angleRad: Float,
        outSide: IntArray
    ): ByteArray?

    /**
     * Task 1: Sutherland-Hodgman 3D near-plane clipper (`camZ >= nearZ`) across Rust JNI or pure-Kotlin math.
     * Prevents perspective sign-flips, bow-tie homographies, and duplicate ghost layers when zooming close.
     */
    fun clipAndProjectStageQuad(
        quadXyzuv: FloatArray,
        yawDeg: Float,
        pitchDeg: Float,
        focal: Float,
        vpCx: Float,
        vpCy: Float,
        nearZ: Float
    ): List<ClippedStageVertex> {
        if (quadXyzuv.size < 20 || focal <= 1f || nearZ <= 1f) return emptyList()
        if (isNativeAvailable()) {
            try {
                val res = nativeClipAndProjectStageQuad(quadXyzuv, yawDeg, pitchDeg, focal, vpCx, vpCy, nearZ)
                if (res != null && res.size >= 15 && res.size % 5 == 0) {
                    val out = ArrayList<ClippedStageVertex>(res.size / 5)
                    var i = 0
                    while (i + 4 < res.size) {
                        out.add(ClippedStageVertex(res[i], res[i + 1], res[i + 2], res[i + 3], res[i + 4]))
                        i += 5
                    }
                    return out
                }
            } catch (_: Throwable) {
            }
        }
        return clipQuadNearPlaneKotlin(quadXyzuv, yawDeg, pitchDeg, focal, vpCx, vpCy, nearZ)
    }

    private fun clipQuadNearPlaneKotlin(
        quadXyzuv: FloatArray,
        yawDeg: Float,
        pitchDeg: Float,
        focal: Float,
        vpCx: Float,
        vpCy: Float,
        nearZ: Float
    ): List<ClippedStageVertex> {
        val yawRad = Math.toRadians(yawDeg.toDouble())
        val pitchRad = Math.toRadians(pitchDeg.toDouble())
        val cosY = cos(yawRad).toFloat()
        val sinY = sin(yawRad).toFloat()
        val cosP = cos(pitchRad).toFloat()
        val sinP = sin(pitchRad).toFloat()

        data class CamV(val cx: Float, val cy: Float, val cz: Float, val u: Float, val v: Float)

        val poly = ArrayList<CamV>(4)
        for (k in 0 until 4) {
            val base = k * 5
            val wx = quadXyzuv[base]
            val wy = quadXyzuv[base + 1]
            val wz = quadXyzuv[base + 2]
            val u = quadXyzuv[base + 3]
            val v = quadXyzuv[base + 4]
            val rx = wx * cosY - wz * sinY
            val rz = wx * sinY + wz * cosY
            val ry = wy * cosP - rz * sinP
            val zz = wy * sinP + rz * cosP
            poly.add(CamV(rx, ry, focal + zz, u, v))
        }

        val clipped = ArrayList<CamV>(8)
        val n = poly.size
        for (i in 0 until n) {
            val cur = poly[i]
            val prev = poly[(i + n - 1) % n]
            val curIn = cur.cz >= nearZ
            val prevIn = prev.cz >= nearZ
            if (curIn != prevIn) {
                val denom = cur.cz - prev.cz
                val t = if (kotlin.math.abs(denom) > 1e-5f) {
                    ((nearZ - prev.cz) / denom).coerceIn(0f, 1f)
                } else 0.5f
                clipped.add(
                    CamV(
                        cx = prev.cx + (cur.cx - prev.cx) * t,
                        cy = prev.cy + (cur.cy - prev.cy) * t,
                        cz = nearZ,
                        u = prev.u + (cur.u - prev.u) * t,
                        v = prev.v + (cur.v - prev.v) * t
                    )
                )
            }
            if (curIn) clipped.add(cur)
        }
        if (clipped.size < 3) return emptyList()
        return clipped.map { cv ->
            val safeZ = cv.cz.coerceAtLeast(nearZ)
            val persp = focal / safeZ
            ClippedStageVertex(
                sx = vpCx + cv.cx * persp,
                sy = vpCy + cv.cy * persp,
                camZ = safeZ,
                u = cv.u,
                v = cv.v
            )
        }
    }

    fun importArchivePackageOrNull(
        archiveBytes: ByteArray,
        extHint: String,
        destDirPath: String
    ): String? {
        if (!isNativeAvailable()) return null
        return try {
            nativeImportArchivePackageToDir(archiveBytes, extHint, destDirPath)?.takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }

    fun parseKritaBrushPackageJsonOrNull(rawBytes: ByteArray, fileName: String): String? {
        if (!isNativeAvailable()) return null
        return try {
            nativeParseKritaBrushPackage(rawBytes, fileName)?.takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }

    fun stampKritaStrokeArgbNative(
        targetArgb: IntArray,
        width: Int,
        height: Int,
        pointsXypFlat: FloatArray,
        argbColor: Int,
        brushSize: Float,
        spacing: Float,
        hardness: Float,
        flow: Float,
        tipAlpha: ByteArray? = null,
        tipW: Int = 0,
        tipH: Int = 0
    ): Boolean {
        if (!isNativeAvailable()) return false
        return try {
            nativeStampKritaStrokeArgb(
                targetArgb, width, height, pointsXypFlat, argbColor,
                brushSize, spacing, hardness, flow, tipAlpha, tipW, tipH
            )
        } catch (_: Throwable) {
            false
        }
    }

    fun stampKritaStrokeDirectBufferNative(
        targetDirect: ByteBuffer,
        width: Int,
        height: Int,
        pointsXypFlat: FloatArray,
        argbColor: Int,
        brushSize: Float,
        spacing: Float,
        hardness: Float,
        strokeOpacity: Float,
        flow: Float,
        angleDeg: Float = 0f,
        aspectRatio: Float = 1f,
        tipAlpha: ByteArray? = null,
        tipW: Int = 0,
        tipH: Int = 0,
        isRgbaByteOrder: Boolean = true,
        outDirtyRect: IntArray? = null
    ): Boolean {
        if (!isNativeAvailable() || !targetDirect.isDirect) return false
        return try {
            nativeStampKritaStrokeDirectBuffer(
                targetDirect, width, height, pointsXypFlat, argbColor,
                brushSize, spacing, hardness, strokeOpacity, flow,
                angleDeg, aspectRatio, tipAlpha, tipW, tipH,
                isRgbaByteOrder, outDirtyRect
            )
        } catch (_: Throwable) {
            false
        }
    }

    fun createSymbolTimelineJsonOrNull(timelineJson: String, requestJson: String): String? {
        if (!isNativeAvailable()) return null
        return try {
            nativeCreateSymbolTimelineJson(timelineJson, requestJson)?.takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }

    fun encodeLanDeltaBinaryOrNull(packetJson: String): ByteArray? {
        if (!isNativeAvailable()) return null
        return try {
            nativeEncodeLanDeltaBinary(packetJson)?.takeIf { it.size > 4 }
        } catch (_: Throwable) {
            null
        }
    }

    fun decodeLanDeltaBinaryOrNull(frameBytes: ByteArray): String? {
        if (!isNativeAvailable()) return null
        return try {
            nativeDecodeLanDeltaBinary(frameBytes)?.takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }

    fun decodeTextureOrNull(rawBytes: ByteArray, extHint: String): DecodedTextureRgba? {
        if (!isNativeAvailable()) return null
        val dims = IntArray(3)
        val pixels = try {
            nativeDecodeTextureRgba(rawBytes, extHint, dims)
        } catch (_: Throwable) {
            null
        } ?: return null
        val w = dims[0]
        val h = dims[1]
        if (w <= 0 || h <= 0 || pixels.size != w * h) return null
        return DecodedTextureRgba(
            pixels = pixels,
            width = w,
            height = h,
            hasAlpha = dims[2] != 0
        )
    }

    fun applyAntiAliasingOrNull(
        srcPixels: IntArray,
        prevPixels: IntArray?,
        width: Int,
        height: Int,
        mode: AntiAliasingMode
    ): IntArray? {
        if (!isNativeAvailable() || mode == AntiAliasingMode.NONE) return null
        val modeId = when (mode) {
            AntiAliasingMode.NONE -> 0
            AntiAliasingMode.FXAA -> 1
            AntiAliasingMode.SMAA -> 2
            AntiAliasingMode.TAA -> 3
        }
        return try {
            nativeApplyPostAaArgb(srcPixels, prevPixels, width, height, modeId)
        } catch (_: Throwable) {
            null
        }
    }

    fun interpolateFramesOrNull(
        prevPixels: IntArray,
        nextPixels: IntArray,
        width: Int,
        height: Int,
        alpha: Float
    ): IntArray? {
        if (!isNativeAvailable()) return null
        return try {
            nativeInterpolateFrameArgb(prevPixels, nextPixels, width, height, alpha)
        } catch (_: Throwable) {
            null
        }
    }

    fun normalizeArchivePath(rawPath: String): String {
        if (isNativeAvailable()) {
            try {
                nativeNormalizeArchivePath(rawPath)?.takeIf { it.isNotBlank() }?.let { return it }
            } catch (_: Throwable) {
            }
        }
        val unified = rawPath.trim().replace('\\', '/')
        val noScheme = if (unified.startsWith("file://", ignoreCase = true)) {
            unified.substring(7)
        } else {
            unified
        }
        return noScheme.removePrefix("./").substringAfterLast('/').trim()
    }

    // --- Hybrid Hardware Capabilities, Rust Module Orchestrator, Active Color & i18n ---

    @Volatile private var fallbackPowerProfile: String = "NORMAL"
    @Volatile private var fallbackThermalState: String = "COOL"
    @Volatile private var fallbackActiveColor: Int = 0xFF00D2FF.toInt()
    @Volatile private var fallbackLocaleCode: String = "en"
    @Volatile private var fallbackPenUpCount: Long = 0L

    private val fallbackModuleStates: MutableMap<String, Boolean> = java.util.Collections.synchronizedMap(
        linkedMapOf(
            "canvas_renderer" to true,
            "stage_3d" to true,
            "lan_server" to true,
            "video_export" to false,
            "brush_parser" to false,
            "audio_synth" to false,
            "frame_interp" to false
        )
    )

    fun probeHardwareCapabilitiesJson(
        supportsVulkan: Boolean,
        glesMajor: Int,
        gpuRendererHint: String
    ): String {
        if (isNativeAvailable()) {
            try {
                nativeGetHardwareCapabilitiesJson(supportsVulkan, glesMajor, gpuRendererHint)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { return it }
            } catch (_: Throwable) {}
        }
        val abis = (android.os.Build.SUPPORTED_ABIS as? Array<*>)?.map { it?.toString()?.lowercase().orEmpty() } ?: emptyList()
        val primaryAbi = abis.firstOrNull().orEmpty()
        val simd = when {
            primaryAbi.contains("arm64") -> "AARCH64_NEON"
            primaryAbi.contains("armeabi") -> "ARMV7_NEON"
            primaryAbi.contains("x86_64") -> "X86_64_AVX2"
            else -> "SCALAR"
        }
        val simdLanes = when (simd) {
            "X86_64_AVX2" -> 8
            "AARCH64_NEON", "ARMV7_NEON" -> 4
            else -> 1
        }
        val lowerHint = gpuRendererHint.lowercase()
        val isSw = lowerHint.contains("swiftshader") || lowerHint.contains("llvmpipe")
        val backend = when {
            isSw && !supportsVulkan -> "SOFTWARE_FALLBACK"
            supportsVulkan -> "VULKAN"
            glesMajor >= 3 -> "OPENGL_ES_3"
            glesMajor >= 2 -> "OPENGL_ES_2"
            else -> "SOFTWARE_FALLBACK"
        }
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        return org.json.JSONObject().apply {
            put("target_os", "android")
            put("target_arch", primaryAbi.ifBlank { "arm64-v8a" })
            put("cpu_cores", cores)
            put("simd_level", simd)
            put("simd_lanes", simdLanes)
            put("active_gpu_backend", backend)
            put("fallback_chain", org.json.JSONArray(listOf("VULKAN", "OPENGL_ES_3", "OPENGL_ES_2", "SOFTWARE_FALLBACK")))
            put("zero_copy_native_window", isNativeAvailable())
            put("gpu_vendor_hint", gpuRendererHint)
        }.toString()
    }

    @Volatile private var fallbackPowerSubModeId: String = "NORMAL_AUTO_BALANCED"
    @Volatile private var fallbackStylusPrevX: Float = Float.NaN
    @Volatile private var fallbackStylusPrevY: Float = Float.NaN
    @Volatile private var fallbackStylusPrevP: Float = 1f
    @Volatile private var fallbackStylusPrevTs: Long = 0L
    private val stylusDirectPacketBuffer: ThreadLocal<ByteBuffer> = ThreadLocal.withInitial {
        ByteBuffer.allocateDirect(20).order(java.nio.ByteOrder.nativeOrder())
    }
    private val fallbackChunkLock = Any()
    private val fallbackChunkFrontGen = java.util.HashMap<Long, Long>()
    private val fallbackChunkBackStaged = java.util.HashMap<Long, MutableSet<String>>()
    private val fallbackCoopLastSeq = java.util.concurrent.ConcurrentHashMap<String, Int>()

    fun setPowerProfile(profileCode: String): String {
        val norm = when (profileCode.trim().uppercase()) {
            "ECO" -> "ECO"
            "TURBO" -> "TURBO"
            else -> "NORMAL"
        }
        fallbackPowerProfile = norm
        fallbackPowerSubModeId = when (norm) {
            "ECO" -> "ECO_AUTO"
            "TURBO" -> "TURBO_AUTO_THERMAL_GUARD"
            else -> "NORMAL_AUTO_BALANCED"
        }
        if (norm == "ECO") {
            fallbackModuleStates["stage_3d"] = false
            fallbackModuleStates["video_export"] = false
            fallbackModuleStates["audio_synth"] = false
            fallbackModuleStates["frame_interp"] = false
        }
        if (isNativeAvailable()) {
            try {
                nativeSetPowerSubModeJson(fallbackPowerSubModeId)
            } catch (_: Throwable) {}
            try {
                nativeSetPowerProfile(norm)?.takeIf { it.isNotBlank() }?.let { return it }
            } catch (_: Throwable) {}
        }
        return buildFallbackOrchestratorJson()
    }

    fun setPowerSubModeJson(subModeCode: String): String {
        val sub = com.example.model.RustPowerSubMode.fromId(subModeCode)
        fallbackPowerSubModeId = sub.id
        fallbackPowerProfile = sub.parentProfile.id
        if (sub.parentProfile == com.example.model.RustPowerProfile.ECO) {
            fallbackModuleStates["stage_3d"] = false
            fallbackModuleStates["video_export"] = false
            fallbackModuleStates["audio_synth"] = false
            fallbackModuleStates["frame_interp"] = false
        }
        if (isNativeAvailable()) {
            try {
                nativeSetPowerProfile(sub.parentProfile.id)
                nativeSetPowerSubModeJson(sub.id)?.takeIf { it.isNotBlank() }?.let { return it }
            } catch (_: Throwable) {}
        }
        return buildFallbackPowerPolicyJson(sub)
    }

    fun getPowerPolicyJson(): String {
        if (isNativeAvailable()) {
            try {
                nativeGetPowerPolicyJson()?.takeIf { it.isNotBlank() }?.let { return it }
            } catch (_: Throwable) {}
        }
        return buildFallbackPowerPolicyJson(com.example.model.RustPowerSubMode.fromId(fallbackPowerSubModeId))
    }

    private fun buildFallbackPowerPolicyJson(sub: com.example.model.RustPowerSubMode): String {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        val rawWorkers = when (sub.parentProfile) {
            com.example.model.RustPowerProfile.ECO -> 1
            com.example.model.RustPowerProfile.NORMAL -> 2.coerceAtMost(cores)
            com.example.model.RustPowerProfile.TURBO -> cores.coerceIn(2, 6)
        }
        val activeWorkers = when (fallbackThermalState) {
            "CRITICAL" -> 1
            "THROTTLED" -> rawWorkers.coerceAtMost(2).coerceAtLeast(1)
            "WARM" -> rawWorkers.coerceAtMost(3).coerceAtLeast(1)
            else -> rawWorkers
        }
        val effectiveFps = when (fallbackThermalState) {
            "CRITICAL" -> sub.fpsCap.coerceAtMost(30)
            "THROTTLED" -> sub.fpsCap.coerceAtMost(60)
            "WARM" -> sub.fpsCap.coerceAtMost(90)
            else -> sub.fpsCap
        }
        val cpuAffinity = when {
            sub.parentProfile == com.example.model.RustPowerProfile.ECO || fallbackThermalState == "CRITICAL" -> "LITTLE_CORES_ONLY"
            sub.parentProfile == com.example.model.RustPowerProfile.TURBO && fallbackThermalState == "COOL" -> "BIG_CORES_PREFERRED"
            else -> "ADAPTIVE_BALANCED"
        }
        val frontBuf = (sub == com.example.model.RustPowerSubMode.TURBO_120HZ_FRONTBUF ||
            sub == com.example.model.RustPowerSubMode.TURBO_UNLIMITED ||
            sub == com.example.model.RustPowerSubMode.TURBO_AUTO_THERMAL_GUARD) &&
            fallbackThermalState == "COOL"
        val lanHz = when {
            sub.parentProfile == com.example.model.RustPowerProfile.ECO || fallbackThermalState == "CRITICAL" -> 30
            sub.parentProfile == com.example.model.RustPowerProfile.TURBO && fallbackThermalState == "COOL" -> 120
            sub.parentProfile == com.example.model.RustPowerProfile.TURBO && fallbackThermalState == "WARM" -> 90
            else -> 60
        }
        return org.json.JSONObject().apply {
            put("main_mode", sub.parentProfile.id)
            put("sub_mode", sub.id)
            put("thermal_state", fallbackThermalState)
            put("cpu_affinity", cpuAffinity)
            put("effective_fps_cap", effectiveFps)
            put("idle_fps_zero", sub.parentProfile == com.example.model.RustPowerProfile.ECO ||
                sub == com.example.model.RustPowerSubMode.NORMAL_DYNAMIC_ON_DEMAND ||
                sub == com.example.model.RustPowerSubMode.NORMAL_AUTO_BALANCED)
            put("active_workers", activeWorkers)
            put("lan_tick_hz", lanHz)
            put("front_buffer_enabled", frontBuf)
            put("strict_dirty_rects", sub.parentProfile == com.example.model.RustPowerProfile.ECO ||
                sub == com.example.model.RustPowerSubMode.NORMAL_DYNAMIC_ON_DEMAND ||
                fallbackThermalState != "COOL")
            put("stylus_prediction_enabled", sub.parentProfile != com.example.model.RustPowerProfile.ECO &&
                fallbackThermalState != "CRITICAL")
        }.toString()
    }

    fun setThermalState(thermalCode: String): String {
        val norm = when (thermalCode.trim().uppercase()) {
            "CRITICAL" -> "CRITICAL"
            "WARM" -> "WARM"
            "THROTTLED" -> "THROTTLED"
            else -> "COOL"
        }
        fallbackThermalState = norm
        if (isNativeAvailable()) {
            try {
                nativeSetThermalState(norm)?.takeIf { it.isNotBlank() }?.let { return it }
            } catch (_: Throwable) {}
        }
        return buildFallbackOrchestratorJson()
    }

    fun setRustModuleEnabled(moduleId: String, enabled: Boolean): String {
        val key = moduleId.trim().lowercase()
        fallbackModuleStates[key] = enabled
        if (key == "lan_server" && !enabled) {
            try {
                if (isNativeAvailable()) nativeStopMdnsRoom()
            } catch (_: Throwable) {}
        }
        if (isNativeAvailable()) {
            try {
                nativeSetRustModuleEnabled(key, enabled)?.takeIf { it.isNotBlank() }?.let { return it }
            } catch (_: Throwable) {}
        }
        return buildFallbackOrchestratorJson()
    }

    fun getOrchestratorStatusJson(): String {
        if (isNativeAvailable()) {
            try {
                nativeGetOrchestratorStatusJson()?.takeIf { it.isNotBlank() }?.let { return it }
            } catch (_: Throwable) {}
        }
        return buildFallbackOrchestratorJson()
    }

    fun notifyPenUp() {
        fallbackPenUpCount += 1L
        if (isNativeAvailable()) {
            try {
                nativeNotifyPenUp()
            } catch (_: Throwable) {}
        }
    }

    fun setActiveColor(argbColor: Long): Long {
        val colorInt = argbColor.toInt()
        fallbackActiveColor = colorInt
        if (isNativeAvailable()) {
            try {
                val res = nativeSetActiveColor(colorInt)
                return res.toLong() and 0xFFFFFFFFL
            } catch (_: Throwable) {}
        }
        return colorInt.toLong() and 0xFFFFFFFFL
    }

    fun getActiveColor(): Long {
        if (isNativeAvailable()) {
            try {
                return nativeGetActiveColor().toLong() and 0xFFFFFFFFL
            } catch (_: Throwable) {}
        }
        return fallbackActiveColor.toLong() and 0xFFFFFFFFL
    }

    fun resolveLocale(rawTag: String): String {
        if (isNativeAvailable()) {
            try {
                nativeResolveLocale(rawTag)?.takeIf { it.isNotBlank() }?.let {
                    fallbackLocaleCode = it
                    return it
                }
            } catch (_: Throwable) {}
        }
        val clean = rawTag.trim().replace('_', '-').lowercase()
        val prefix = clean.substringBefore('-')
        val resolved = when (prefix) {
            "pt", "en", "es", "ja", "ko", "fr", "de", "zh", "ru", "ar", "hi", "it" -> prefix
            else -> "en"
        }
        fallbackLocaleCode = resolved
        return resolved
    }

    fun getTranslationCatalogJson(rawTag: String): String {
        if (isNativeAvailable()) {
            try {
                nativeGetTranslationCatalogJson(rawTag)?.takeIf { it.isNotBlank() }?.let { return it }
            } catch (_: Throwable) {}
        }
        val resolved = resolveLocale(rawTag)
        val strings = com.example.model.I18nManager.stringsFor(resolved)
        return org.json.JSONObject().apply {
            put("code", strings.code)
            put("app_subtitle", strings.appSubtitle)
            put("new_project", strings.newProject)
            put("import_project", strings.importProject)
            put("saved_projects", strings.savedProjects)
            put("apply", strings.apply)
            put("cancel", strings.cancel)
        }.toString()
    }

    fun getFallbackPenUpCountForTest(): Long = fallbackPenUpCount

    private fun buildFallbackOrchestratorJson(): String {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        val baseCap = when (fallbackPowerProfile) {
            "ECO" -> 1
            "TURBO" -> cores.coerceIn(2, 8)
            else -> (cores / 2).coerceIn(2, 4)
        }
        val effectiveWorkers = when (fallbackThermalState) {
            "THROTTLED" -> 1
            "WARM" -> (baseCap / 2).coerceAtLeast(1)
            else -> baseCap
        }
        val fpsCap = when (fallbackPowerProfile) {
            "ECO" -> 60
            "TURBO" -> 240
            else -> 120
        }
        val lanOn = fallbackModuleStates["lan_server"] == true
        return org.json.JSONObject().apply {
            put("power_profile", fallbackPowerProfile)
            put("thermal_state", fallbackThermalState)
            put("fps_cap", fpsCap)
            put("effective_worker_cap", effectiveWorkers)
            put("stroke_active", false)
            put("strict_dirty_rects", fallbackPowerProfile == "ECO")
            put("lan_active_threads", if (lanOn) 1 else 0)
            put("lan_active_sockets", if (lanOn) 1 else 0)
            put("pen_up_park_count", fallbackPenUpCount)
            put("modules", org.json.JSONObject().apply {
                fallbackModuleStates.forEach { (k, v) -> put(k, v) }
            })
        }.toString()
    }

    // --- Module 1..7 Hybrid Fallbacks (Co-op double-buffer, Bounded Cancellable Flood Fill, 2D Affine, Mesh Warp, HSV Jitter, Symbol Flyweight+Cull) ---

    private val fallbackFloodFillCancelled = java.util.concurrent.atomic.AtomicBoolean(false)
    private val fallbackCoopStage = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun cancelFloodFill() {
        fallbackFloodFillCancelled.set(true)
        if (isNativeAvailable()) {
            try {
                nativeCancelFloodFill()
            } catch (_: Throwable) {}
        }
    }

    fun resetFloodFillCancellation() {
        fallbackFloodFillCancelled.set(false)
    }

    fun isFloodFillCancelled(): Boolean = fallbackFloodFillCancelled.get()

    /**
     * Strictly canvas-bounded, undo-cancellable flood fill (`0 <= x < width`, `0 <= y < height`).
     * Returns null if seed is outside canvas bounds or cancelled.
     */
    fun floodFillBoundedMaskOrNull(
        refArgb: IntArray,
        width: Int,
        height: Int,
        seedX: Int,
        seedY: Int,
        tolerance: Int,
        expandPx: Int,
        closeGapsPx: Int,
        outBounds: IntArray
    ): ByteArray? {
        fallbackFloodFillCancelled.set(false)
        if (width <= 0 || height <= 0 || seedX !in 0 until width || seedY !in 0 until height) {
            return null
        }
        val totalLong = width.toLong() * height.toLong()
        if (totalLong <= 0L || totalLong > 33_554_432L || refArgb.size.toLong() < totalLong) return null
        val total = totalLong.toInt()
        if (isNativeAvailable()) {
            try {
                val res = nativeFloodFillBounded(
                    refArgb, width, height, seedX, seedY,
                    tolerance, expandPx, closeGapsPx, outBounds
                )
                if (res != null && res.size == total) return res
            } catch (_: Throwable) {}
        }
        return floodFillBoundedKotlin(refArgb, width, height, seedX, seedY, tolerance, expandPx, closeGapsPx, outBounds)
    }

    private fun channelDiffOk(a: Int, b: Int, tol: Int): Boolean {
        val aa = (a ushr 24) and 0xFF
        val ar = (a ushr 16) and 0xFF
        val ag = (a ushr 8) and 0xFF
        val ab = a and 0xFF
        val ba = (b ushr 24) and 0xFF
        val br = (b ushr 16) and 0xFF
        val bg = (b ushr 8) and 0xFF
        val bb = b and 0xFF
        if (aa <= 12 && ba <= 12) return true
        if (kotlin.math.abs(aa - ba) > tol + 32) return false
        val maxD = maxOf(kotlin.math.abs(ar - br), kotlin.math.abs(ag - bg), kotlin.math.abs(ab - bb))
        return maxD <= tol
    }

    private fun floodFillBoundedKotlin(
        refArgb: IntArray,
        width: Int,
        height: Int,
        seedX: Int,
        seedY: Int,
        tolerance: Int,
        expandPx: Int,
        closeGapsPx: Int,
        outBounds: IntArray
    ): ByteArray? {
        val total = width * height
        val tol = tolerance.coerceIn(0, 255)
        val seedColor = refArgb[seedY * width + seedX]
        val gapR = if (total > 4_194_304) closeGapsPx.coerceIn(0, 2) else closeGapsPx.coerceIn(0, 8)
        val barrier = if (gapR > 0) ByteArray(total) else null
        if (barrier != null) {
            for (y in 0 until height) {
                if ((y and 31) == 0 && fallbackFloodFillCancelled.get()) return null
                val row = y * width
                for (x in 0 until width) {
                    if (!channelDiffOk(refArgb[row + x], seedColor, tol)) {
                        val y0 = (y - gapR).coerceAtLeast(0)
                        val y1 = (y + gapR).coerceAtMost(height - 1)
                        val x0 = (x - gapR).coerceAtLeast(0)
                        val x1 = (x + gapR).coerceAtMost(width - 1)
                        for (yy in y0..y1) {
                            val dr = yy * width
                            for (xx in x0..x1) barrier[dr + xx] = 1
                        }
                    }
                }
            }
            barrier[seedY * width + seedX] = 0
        }
        val mask = ByteArray(total)
        val maxStack = (total / 4).coerceIn(1024, 262_144)
        val maxOps = (total.toLong() * 2L).coerceIn(65_536L, 67_108_864L).toInt()
        val stackX = IntArray(maxStack)
        val stackY = IntArray(maxStack)
        var sp = 0
        stackX[sp] = seedX
        stackY[sp] = seedY
        sp++
        var minX = width - 1
        var minY = height - 1
        var maxX = 0
        var maxY = 0
        var ops = 0
        while (sp > 0 && ops < maxOps) {
            sp--
            ops++
            if ((ops and 255) == 0 && fallbackFloodFillCancelled.get()) return null
            val px = stackX[sp]
            val py = stackY[sp]
            val rowOff = py * width
            if (mask[rowOff + px].toInt() != 0) continue
            if (barrier != null && barrier[rowOff + px].toInt() != 0) continue
            if (!channelDiffOk(refArgb[rowOff + px], seedColor, tol)) continue

            var lx = px
            while (lx > 0) {
                val nl = lx - 1
                if (mask[rowOff + nl].toInt() != 0) break
                if (barrier != null && barrier[rowOff + nl].toInt() != 0) break
                if (!channelDiffOk(refArgb[rowOff + nl], seedColor, tol)) break
                lx = nl
            }
            var rx = px
            while (rx + 1 < width) {
                val nr = rx + 1
                if (mask[rowOff + nr].toInt() != 0) break
                if (barrier != null && barrier[rowOff + nr].toInt() != 0) break
                if (!channelDiffOk(refArgb[rowOff + nr], seedColor, tol)) break
                rx = nr
            }
            for (x in lx..rx) mask[rowOff + x] = 1
            if (lx < minX) minX = lx
            if (rx > maxX) maxX = rx
            if (py < minY) minY = py
            if (py > maxY) maxY = py

            for (ny in intArrayOf(py - 1, py + 1)) {
                if (ny in 0 until height) {
                    val nRow = ny * width
                    var inSpan = false
                    for (x in lx..rx) {
                        val ok = mask[nRow + x].toInt() == 0 &&
                            (barrier == null || barrier[nRow + x].toInt() == 0) &&
                            channelDiffOk(refArgb[nRow + x], seedColor, tol)
                        if (ok && !inSpan && sp < stackX.size) {
                            stackX[sp] = x
                            stackY[sp] = ny
                            sp++
                            inSpan = true
                        } else if (!ok) {
                            inSpan = false
                        }
                    }
                }
            }
        }
        if (fallbackFloodFillCancelled.get()) return null
        if (minX > maxX || minY > maxY) return null

        val exp = expandPx.coerceIn(-8, 24)
        if (exp > 0) {
            val bw = maxX - minX + 1
            val bh = maxY - minY + 1
            val origBbox = ByteArray(bw * bh)
            for (ry in 0 until bh) {
                System.arraycopy(mask, (minY + ry) * width + minX, origBbox, ry * bw, bw)
            }
            for (ry in 0 until bh) {
                if ((ry and 63) == 0 && fallbackFloodFillCancelled.get()) return null
                val y = minY + ry
                val bRow = ry * bw
                for (rx in 0 until bw) {
                    if (origBbox[bRow + rx].toInt() == 1) {
                        val x = minX + rx
                        val x0 = (x - exp).coerceAtLeast(0)
                        val x1 = (x + exp).coerceAtMost(width - 1)
                        val y0 = (y - exp).coerceAtLeast(0)
                        val y1 = (y + exp).coerceAtMost(height - 1)
                        for (yy in y0..y1) {
                            val dr = yy * width
                            for (xx in x0..x1) mask[dr + xx] = 1
                        }
                    }
                }
            }
            minX = (minX - exp).coerceAtLeast(0)
            minY = (minY - exp).coerceAtLeast(0)
            maxX = (maxX + exp).coerceAtMost(width - 1)
            maxY = (maxY + exp).coerceAtMost(height - 1)
        } else if (exp < 0) {
            val rad = -exp
            val orig = mask.copyOf()
            for (y in minY..maxY) {
                for (x in minX..maxX) {
                    val idx = y * width + x
                    if (orig[idx].toInt() == 0) continue
                    var erode = false
                    val x0 = (x - rad).coerceAtLeast(0)
                    val x1 = (x + rad).coerceAtMost(width - 1)
                    val y0 = (y - rad).coerceAtLeast(0)
                    val y1 = (y + rad).coerceAtMost(height - 1)
                    outer@ for (yy in y0..y1) {
                        for (xx in x0..x1) {
                            if (orig[yy * width + xx].toInt() == 0) {
                                erode = true
                                break@outer
                            }
                        }
                    }
                    if (erode) mask[idx] = 0
                }
            }
        }
        if (outBounds.size >= 4) {
            outBounds[0] = minX
            outBounds[1] = minY
            outBounds[2] = maxX
            outBounds[3] = maxY
        }
        return mask
    }

    /**
     * Smooth 2D affine matrix transformation around pivot (`T(pivot+d) * R(deg) * S(sx, sy) * T(-pivot)`).
     */
    fun transformPointsAffine2D(
        pointsXy: FloatArray,
        pivotX: Float,
        pivotY: Float,
        dx: Float,
        dy: Float,
        scaleX: Float,
        scaleY: Float,
        rotDeg: Float
    ): FloatArray {
        if (pointsXy.size < 2) return pointsXy
        if (isNativeAvailable()) {
            try {
                nativeTransformPointsAffine2D(
                    pointsXy, pivotX, pivotY, dx, dy, scaleX, scaleY, rotDeg
                )?.takeIf { it.size == pointsXy.size }?.let { return it }
            } catch (_: Throwable) {}
        }
        val out = FloatArray(pointsXy.size)
        val rad = Math.toRadians(rotDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        var i = 0
        while (i + 1 < pointsXy.size) {
            val lx = (pointsXy[i] - pivotX) * scaleX
            val ly = (pointsXy[i + 1] - pivotY) * scaleY
            out[i] = pivotX + dx + (lx * c - ly * s)
            out[i + 1] = pivotY + dy + (lx * s + ly * c)
            i += 2
        }
        return out
    }

    /**
     * Clip Studio Paint-style bilinear mesh warp across `gridN x gridN` (`2x2`, `3x3`, `4x4`) control points.
     */
    fun meshWarpArgb(
        srcArgb: IntArray,
        srcW: Int,
        srcH: Int,
        dstW: Int,
        dstH: Int,
        gridN: Int,
        ctrlXy: FloatArray
    ): IntArray? {
        if (srcW <= 0 || srcH <= 0 || dstW <= 0 || dstH <= 0 || gridN !in 2..6) return null
        if (ctrlXy.size < gridN * gridN * 2 || srcArgb.size < srcW * srcH) return null
        if (isNativeAvailable()) {
            try {
                nativeMeshWarpRgba(srcArgb, srcW, srcH, dstW, dstH, gridN, ctrlXy)
                    ?.takeIf { it.size == dstW * dstH }
                    ?.let { return it }
            } catch (_: Throwable) {}
        }
        val dst = IntArray(dstW * dstH)
        val cells = gridN - 1
        val subSteps = 16
        fun ptX(gx: Int, gy: Int) = ctrlXy[(gy * gridN + gx) * 2]
        fun ptY(gx: Int, gy: Int) = ctrlXy[(gy * gridN + gx) * 2 + 1]
        for (cy in 0 until cells) {
            val v0 = cy.toFloat() / cells.toFloat()
            val v1 = (cy + 1).toFloat() / cells.toFloat()
            for (cx in 0 until cells) {
                val u0 = cx.toFloat() / cells.toFloat()
                val u1 = (cx + 1).toFloat() / cells.toFloat()
                val p00x = ptX(cx, cy); val p00y = ptY(cx, cy)
                val p10x = ptX(cx + 1, cy); val p10y = ptY(cx + 1, cy)
                val p01x = ptX(cx, cy + 1); val p01y = ptY(cx, cy + 1)
                val p11x = ptX(cx + 1, cy + 1); val p11y = ptY(cx + 1, cy + 1)
                for (sv in 0 until subSteps) {
                    val tv0 = sv.toFloat() / subSteps
                    val tv1 = (sv + 1).toFloat() / subSteps
                    val srcV = v0 + (v1 - v0) * (0.5f * (tv0 + tv1))
                    for (su in 0 until subSteps) {
                        val tu0 = su.toFloat() / subSteps
                        val tu1 = (su + 1).toFloat() / subSteps
                        val srcU = u0 + (u1 - u0) * (0.5f * (tu0 + tu1))
                        val ix = (srcU * (srcW - 1)).toInt().coerceIn(0, srcW - 1)
                        val iy = (srcV * (srcH - 1)).toInt().coerceIn(0, srcH - 1)
                        val col = srcArgb[iy * srcW + ix]
                        if ((col ushr 24) == 0) continue
                        var minDx = dstW.toFloat(); var maxDx = 0f
                        var minDy = dstH.toFloat(); var maxDy = 0f
                        for (corner in 0 until 4) {
                            val tu = if ((corner and 1) == 0) tu0 else tu1
                            val tv = if ((corner and 2) == 0) tv0 else tv1
                            val ou = 1f - tu; val ov = 1f - tv
                            val dx = p00x * ou * ov + p10x * tu * ov + p01x * ou * tv + p11x * tu * tv
                            val dy = p00y * ou * ov + p10y * tu * ov + p01y * ou * tv + p11y * tu * tv
                            if (dx < minDx) minDx = dx; if (dx > maxDx) maxDx = dx
                            if (dy < minDy) minDy = dy; if (dy > maxDy) maxDy = dy
                        }
                        val ix0 = kotlin.math.floor(minDx.toDouble()).toInt().coerceIn(0, dstW - 1)
                        val ix1 = kotlin.math.ceil(maxDx.toDouble()).toInt().coerceIn(0, dstW - 1)
                        val iy0 = kotlin.math.floor(minDy.toDouble()).toInt().coerceIn(0, dstH - 1)
                        val iy1 = kotlin.math.ceil(maxDy.toDouble()).toInt().coerceIn(0, dstH - 1)
                        for (py in iy0..iy1) {
                            val rOff = py * dstW
                            for (px in ix0..ix1) dst[rOff + px] = col
                        }
                    }
                }
            }
        }
        return dst
    }

    /**
     * Peaches-style per-dab HSV color jitter (`hueJitter`, `satJitter`, `valJitter` in `0f..1f`).
     */
    fun applyColorJitterArgb(
        argb: Int,
        dabIndex: Int,
        seed: Int,
        hueJitter: Float,
        satJitter: Float,
        valJitter: Float
    ): Int {
        if (hueJitter <= 0.001f && satJitter <= 0.001f && valJitter <= 0.001f) return argb
        if (isNativeAvailable()) {
            try {
                return nativeApplyColorJitterArgb(argb, dabIndex, seed, hueJitter, satJitter, valJitter)
            } catch (_: Throwable) {}
        }
        fun unitHash(ch: Int): Float {
            var x = seed.toLong() + dabIndex.toLong() * -7046029254386353131L + ch.toLong() * -4658895280553007687L
            x = x xor (x ushr 30)
            x *= -4658895280553007687L
            x = x xor (x ushr 27)
            x *= -7723592293110705685L
            x = x xor (x ushr 31)
            val norm = ((x and 0xFFFFFFFFL).toFloat()) / 4294967295f
            return norm * 2f - 1f
        }
        val a = (argb ushr 24) and 0xFF
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(argb, hsv)
        hsv[0] = (hsv[0] + unitHash(1) * hueJitter.coerceIn(0f, 1f) * 180f).mod(360f)
        hsv[1] = (hsv[1] + unitHash(2) * satJitter.coerceIn(0f, 1f) * 0.5f).coerceIn(0f, 1f)
        hsv[2] = (hsv[2] + unitHash(3) * valJitter.coerceIn(0f, 1f) * 0.5f).coerceIn(0f, 1f)
        val out = android.graphics.Color.HSVToColor(a, hsv)
        return out
    }

    /**
     * Double-buffered Co-op reconciliation: keeps live preview overlay visible until committed tiles are ready.
     */
    fun reconcileCoopCommit(authorId: String, strokeId: String, tilesReady: Boolean): Boolean {
        if (isNativeAvailable()) {
            try {
                return nativeReconcileCoopCommit(authorId, strokeId, tilesReady)
            } catch (_: Throwable) {}
        }
        return if (tilesReady) {
            fallbackCoopStage.remove(authorId)
            false
        } else {
            fallbackCoopStage[authorId] = strokeId
            true
        }
    }

    data class SymbolFlyweightPlan(
        val visibleInstanceIds: Set<String>,
        val sharedMasterKeys: Set<String>,
        val culledCount: Int
    )

    data class SymbolBoundsItem(
        val instanceId: String,
        val symbolId: String,
        val internalTick: Int,
        val minX: Float,
        val minY: Float,
        val maxX: Float,
        val maxY: Float
    )

    fun planSymbolFlyweightAndCull(
        items: List<SymbolBoundsItem>,
        vpLeft: Float,
        vpTop: Float,
        vpRight: Float,
        vpBottom: Float
    ): SymbolFlyweightPlan {
        if (items.isEmpty()) return SymbolFlyweightPlan(emptySet(), emptySet(), 0)
        if (isNativeAvailable()) {
            try {
                val arr = org.json.JSONArray()
                for (it in items) {
                    arr.put(org.json.JSONObject().apply {
                        put("instance_id", it.instanceId)
                        put("symbol_id", it.symbolId)
                        put("internal_tick", it.internalTick)
                        put("min_x", it.minX.toDouble())
                        put("min_y", it.minY.toDouble())
                        put("max_x", it.maxX.toDouble())
                        put("max_y", it.maxY.toDouble())
                    })
                }
                val json = nativePlanSymbolFlyweightAndCull(arr.toString(), vpLeft, vpTop, vpRight, vpBottom)
                if (!json.isNullOrBlank()) {
                    val obj = org.json.JSONObject(json)
                    val vis = LinkedHashSet<String>()
                    val keys = LinkedHashSet<String>()
                    obj.optJSONArray("visible_instance_ids")?.let { ja ->
                        for (i in 0 until ja.length()) vis.add(ja.optString(i))
                    }
                    obj.optJSONArray("shared_master_keys")?.let { ja ->
                        for (i in 0 until ja.length()) keys.add(ja.optString(i))
                    }
                    return SymbolFlyweightPlan(vis, keys, obj.optInt("culled_count", 0))
                }
            } catch (_: Throwable) {}
        }
        val vis = LinkedHashSet<String>()
        val keys = LinkedHashSet<String>()
        var culled = 0
        for (it in items) {
            val hits = it.maxX >= vpLeft && it.minX <= vpRight && it.maxY >= vpTop && it.minY <= vpBottom
            if (hits) {
                vis.add(it.instanceId)
                keys.add("${it.symbolId}#${it.internalTick}")
            } else {
                culled++
            }
        }
        return SymbolFlyweightPlan(vis, keys, culled)
    }

    /**
     * Zero-allocation DirectByteBuffer stylus ingestion + 1-frame linear velocity lookahead.
     */
    fun ingestStylusSampleDirect(
        x: Float,
        y: Float,
        pressure: Float,
        tiltX: Float = 0f,
        tiltY: Float = 0f,
        timestampMs: Long = System.currentTimeMillis(),
        brushRadiusPx: Float = 12f
    ): FloatArray {
        val clampedP = pressure.coerceIn(0f, 1f)
        if (isNativeAvailable()) {
            try {
                val buf = stylusDirectPacketBuffer.get()
                if (buf != null) {
                    buf.clear()
                    buf.putFloat(x)
                    buf.putFloat(y)
                    buf.putFloat(clampedP)
                    buf.putFloat(tiltX)
                    buf.putFloat(tiltY)
                    buf.flip()
                    val res = nativeIngestStylusDirectBuffer(buf, timestampMs, brushRadiusPx)
                    if (res != null && res.size >= 3) {
                        return res
                    }
                }
            } catch (_: Throwable) {}
        }
        val prevX = fallbackStylusPrevX
        val prevY = fallbackStylusPrevY
        val prevTs = fallbackStylusPrevTs
        fallbackStylusPrevX = x
        fallbackStylusPrevY = y
        fallbackStylusPrevP = clampedP
        fallbackStylusPrevTs = timestampMs
        if (!prevX.isNaN() && !prevY.isNaN() && prevTs > 0L && timestampMs > prevTs && fallbackPowerProfile != "ECO") {
            val dtMs = (timestampMs - prevTs).coerceIn(1L, 40L).toFloat()
            val gain = (8f / dtMs).coerceIn(0.15f, 0.65f)
            val predX = x + (x - prevX).coerceIn(-64f, 64f) * gain
            val predY = y + (y - prevY).coerceIn(-64f, 64f) * gain
            return floatArrayOf(predX, predY, clampedP)
        }
        return floatArrayOf(x, y, clampedP)
    }

    fun resetStylusPredictionHistory() {
        fallbackStylusPrevX = Float.NaN
        fallbackStylusPrevY = Float.NaN
        fallbackStylusPrevTs = 0L
        notifyPenUp()
    }

    /**
     * Plans visible + 1-ring prefetch chunks & strictly evicts offscreen chunks via Rust chunk_engine.
     */
    fun planViewportChunksJson(
        sliceId: Long,
        generation: Long,
        vpLeft: Float,
        vpTop: Float,
        vpRight: Float,
        vpBottom: Float,
        screenPxPerWorldPx: Float,
        brushRadiusPx: Float,
        overscanWorld: Float = 0f
    ): String? {
        if (isNativeAvailable()) {
            try {
                nativePlanViewportChunksJson(
                    sliceId, generation, vpLeft, vpTop, vpRight, vpBottom,
                    screenPxPerWorldPx, brushRadiusPx, overscanWorld
                )?.takeIf { it.isNotBlank() }?.let { return it }
            } catch (_: Throwable) {}
        }
        return null
    }

    fun stageChunkBackAndTrySwap(
        sliceId: Long,
        generation: Long,
        lodLevel: Int,
        cx: Int,
        cy: Int,
        chunkSpan: Float,
        trySwap: Boolean
    ): Boolean {
        if (isNativeAvailable()) {
            try {
                return nativeStageChunkBackAndTrySwap(sliceId, generation, lodLevel, cx, cy, chunkSpan, trySwap)
            } catch (_: Throwable) {}
        }
        synchronized(fallbackChunkLock) {
            val set = fallbackChunkBackStaged.getOrPut(sliceId) { HashSet() }
            set.add("$generation:$lodLevel:$cx:$cy")
            if (trySwap) {
                fallbackChunkFrontGen[sliceId] = generation
                return true
            }
        }
        return false
    }

    /**
     * Pushes a Co-op point slice into Rust jitter buffer and returns Catmull-Rom smoothed `[x,y,p,...]`.
     */
    fun pushCoopJitterAndSmooth(
        peerId: String,
        seqId: Int,
        strokeId: String,
        pointsXyp: FloatArray,
        flush: Boolean = false
    ): FloatArray {
        if (pointsXyp.size < 3) return pointsXyp
        if (isNativeAvailable()) {
            try {
                val res = nativePushCoopJitterAndSmooth(peerId, seqId, strokeId, pointsXyp, flush)
                if (res != null && res.size >= 3) return res
            } catch (_: Throwable) {}
        }
        val key = "$peerId:$strokeId"
        val prevSeq = fallbackCoopLastSeq[key] ?: -1
        if (seqId <= prevSeq && prevSeq >= 0) {
            return pointsXyp
        }
        fallbackCoopLastSeq[key] = seqId
        val n = pointsXyp.size / 3
        if (n < 3) return pointsXyp
        val out = FloatArray(((n - 1) * 2 + 1) * 3)
        var w = 0
        for (i in 0 until n - 1) {
            val i0 = (i - 1).coerceAtLeast(0) * 3
            val i1 = i * 3
            val i2 = (i + 1) * 3
            val i3 = (i + 2).coerceAtMost(n - 1) * 3
            out[w++] = pointsXyp[i1]
            out[w++] = pointsXyp[i1 + 1]
            out[w++] = pointsXyp[i1 + 2]
            val t = 0.5f
            val t2 = t * t
            val t3 = t2 * t
            for (c in 0..2) {
                val p0 = pointsXyp[i0 + c]; val p1 = pointsXyp[i1 + c]
                val p2 = pointsXyp[i2 + c]; val p3 = pointsXyp[i3 + c]
                val v = 0.5f * ((2f * p1) + (-p0 + p2) * t + (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 + (-p0 + 3f * p1 - 3f * p2 + p3) * t3)
                out[w++] = if (c == 2) v.coerceIn(0.05f, 1f) else v
            }
        }
        val last = (n - 1) * 3
        out[w++] = pointsXyp[last]
        out[w++] = pointsXyp[last + 1]
        out[w] = pointsXyp[last + 2]
        return out
    }

    /**
     * Computes Play buffer projection scaling `[scaleX, scaleY, projW, projH]` via Rust so frames never crop.
     */
    fun computePlayProjection(
        bufW: Int,
        bufH: Int,
        projW: Float,
        projH: Float
    ): FloatArray {
        val sw = bufW.coerceAtLeast(1)
        val sh = bufH.coerceAtLeast(1)
        val pw = projW.coerceAtLeast(1f)
        val ph = projH.coerceAtLeast(1f)
        if (isNativeAvailable()) {
            try {
                val res = nativeComputePlayProjection(sw, sh, pw, ph)
                if (res != null && res.size >= 4 && res[0] > 0f && res[1] > 0f) return res
            } catch (_: Throwable) {}
        }
        return floatArrayOf(sw.toFloat() / pw, sh.toFloat() / ph, pw, ph)
    }

    fun planModule3InstancedBatchesJson(
        inputsJson: String,
        vpLeft: Float,
        vpTop: Float,
        vpRight: Float,
        vpBottom: Float
    ): String? {
        if (isNativeAvailable()) {
            try {
                nativePlanModule3InstancedBatchesJson(inputsJson, vpLeft, vpTop, vpRight, vpBottom)
                    ?.takeIf { it.isNotBlank() }?.let { return it }
            } catch (_: Throwable) {}
        }
        return null
    }

    fun probeExtendedHardwareProfileJson(
        supportsVulkan: Boolean,
        glesMajor: Int,
        gpuRendererHint: String,
        maxTextureSize: Int,
        maxColorAttachments: Int,
        supportsFloatFbo: Boolean,
        supportsFrontBufferExt: Boolean,
        availableRamMb: Int,
        displayMaxHz: Int
    ): String? {
        if (isNativeAvailable()) {
            try {
                nativeProbeExtendedHardwareProfileJson(
                    supportsVulkan, glesMajor, gpuRendererHint,
                    maxTextureSize, maxColorAttachments,
                    supportsFloatFbo, supportsFrontBufferExt,
                    availableRamMb, displayMaxHz
                )?.takeIf { it.isNotBlank() }?.let { return it }
            } catch (_: Throwable) {}
        }
        return null
    }

    fun applyThreadAffinityBestEffort(policyCode: String): Boolean {
        if (isNativeAvailable()) {
            try {
                return nativeApplyThreadAffinityBestEffort(policyCode)
            } catch (_: Throwable) {}
        }
        return false
    }

    fun setDisplayAndRamMetrics(displayMaxHz: Int, frontBufferSupported: Boolean) {
        if (isNativeAvailable()) {
            try {
                nativeSetDisplayAndRamMetrics(displayMaxHz.coerceIn(24, 240), frontBufferSupported)
            } catch (_: Throwable) {}
        }
    }

    fun onLifecyclePause() {
        resetStylusPredictionHistory()
        if (isNativeAvailable()) {
            try {
                nativeOnLifecyclePause()
            } catch (_: Throwable) {}
        }
    }

    fun onLifecycleResume() {
        if (isNativeAvailable()) {
            try {
                nativeOnLifecycleResume()
            } catch (_: Throwable) {}
        }
    }

    data class RaycastMeshHit(
        val triIndex: Int,
        val distance: Float,
        val u: Float,
        val v: Float,
        val worldX: Float,
        val worldY: Float,
        val worldZ: Float,
        val normalX: Float,
        val normalY: Float,
        val normalZ: Float
    )

    fun raycastMeshBvh(
        ox: Float,
        oy: Float,
        oz: Float,
        dx: Float,
        dy: Float,
        dz: Float,
        vertices: FloatArray,
        uvs: FloatArray,
        indices: IntArray
    ): RaycastMeshHit? {
        if (vertices.size < 9 || indices.size < 3) return null
        if (isNativeAvailable()) {
            try {
                val res = nativeRaycastMeshBvh(ox, oy, oz, dx, dy, dz, vertices, uvs, indices)
                if (res != null && res.size >= 10) {
                    return RaycastMeshHit(
                        triIndex = res[0].toInt(),
                        distance = res[1],
                        u = res[2],
                        v = res[3],
                        worldX = res[4],
                        worldY = res[5],
                        worldZ = res[6],
                        normalX = res[7],
                        normalY = res[8],
                        normalZ = res[9]
                    )
                }
            } catch (_: Throwable) {}
        }
        return raycastMeshKotlinFallback(ox, oy, oz, dx, dy, dz, vertices, uvs, indices)
    }

    private fun raycastMeshKotlinFallback(
        ox: Float,
        oy: Float,
        oz: Float,
        dxRaw: Float,
        dyRaw: Float,
        dzRaw: Float,
        vertices: FloatArray,
        uvs: FloatArray,
        indices: IntArray
    ): RaycastMeshHit? {
        val len = kotlin.math.sqrt(dxRaw * dxRaw + dyRaw * dyRaw + dzRaw * dzRaw)
        if (len < 1e-6f) return null
        val dx = dxRaw / len
        val dy = dyRaw / len
        val dz = dzRaw / len
        val vCount = vertices.size / 3
        val uvCount = uvs.size / 2
        var bestT = Float.MAX_VALUE
        var bestHit: RaycastMeshHit? = null
        var tIdx = 0
        while (tIdx + 2 < indices.size) {
            val i0 = indices[tIdx]; val i1 = indices[tIdx + 1]; val i2 = indices[tIdx + 2]
            val tri = tIdx / 3
            tIdx += 3
            if (i0 !in 0 until vCount || i1 !in 0 until vCount || i2 !in 0 until vCount) continue
            val p0x = vertices[i0 * 3]; val p0y = vertices[i0 * 3 + 1]; val p0z = vertices[i0 * 3 + 2]
            val e1x = vertices[i1 * 3] - p0x; val e1y = vertices[i1 * 3 + 1] - p0y; val e1z = vertices[i1 * 3 + 2] - p0z
            val e2x = vertices[i2 * 3] - p0x; val e2y = vertices[i2 * 3 + 1] - p0y; val e2z = vertices[i2 * 3 + 2] - p0z
            val px = dy * e2z - dz * e2y
            val py = dz * e2x - dx * e2z
            val pz = dx * e2y - dy * e2x
            val det = e1x * px + e1y * py + e1z * pz
            if (kotlin.math.abs(det) < 1e-7f) continue
            val invDet = 1f / det
            val tx = ox - p0x; val ty = oy - p0y; val tz = oz - p0z
            val bv = (tx * px + ty * py + tz * pz) * invDet
            if (bv < -1e-4f || bv > 1.0001f) continue
            val qx = ty * e1z - tz * e1y
            val qy = tz * e1x - tx * e1z
            val qz = tx * e1y - ty * e1x
            val bw = (dx * qx + dy * qy + dz * qz) * invDet
            if (bw < -1e-4f || bv + bw > 1.0001f) continue
            val dist = (e2x * qx + e2y * qy + e2z * qz) * invDet
            if (dist > 1e-5f && dist < bestT) {
                bestT = dist
                val bu = (1f - bv - bw).coerceAtLeast(0f)
                val u0 = if (i0 < uvCount) uvs[i0 * 2] else 0f
                val v0 = if (i0 < uvCount) uvs[i0 * 2 + 1] else 0f
                val u1 = if (i1 < uvCount) uvs[i1 * 2] else 0f
                val v1 = if (i1 < uvCount) uvs[i1 * 2 + 1] else 0f
                val u2 = if (i2 < uvCount) uvs[i2 * 2] else 0f
                val v2 = if (i2 < uvCount) uvs[i2 * 2 + 1] else 0f
                val hu = (((bu * u0 + bv.coerceAtLeast(0f) * u1 + bw.coerceAtLeast(0f) * u2) % 1f) + 1f) % 1f
                val hv = (((bu * v0 + bv.coerceAtLeast(0f) * v1 + bw.coerceAtLeast(0f) * v2) % 1f) + 1f) % 1f
                val nx = e1y * e2z - e1z * e2y
                val ny = e1z * e2x - e1x * e2z
                val nz = e1x * e2y - e1y * e2x
                val nLen = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
                bestHit = RaycastMeshHit(
                    triIndex = tri,
                    distance = dist,
                    u = hu,
                    v = hv,
                    worldX = ox + dx * dist,
                    worldY = oy + dy * dist,
                    worldZ = oz + dz * dist,
                    normalX = nx / nLen,
                    normalY = ny / nLen,
                    normalZ = nz / nLen
                )
            }
        }
        return bestHit
    }

    /**
     * Paints a 3D sphere projected onto object-space UV texels (supporting X/Y/Z symmetry bitmask).
     * Bitmask: 1 = X, 2 = Y, 4 = Z. Returns true when at least 1 pixel changed.
     */
    fun paint3DSphericalArgb(
        targetArgb: IntArray,
        texW: Int,
        texH: Int,
        vertices: FloatArray,
        uvs: FloatArray,
        indices: IntArray,
        hitX: Float,
        hitY: Float,
        hitZ: Float,
        worldRadius: Float,
        argbColor: Int,
        opacity: Float,
        hardness: Float,
        isEraser: Boolean,
        symMask: Int,
        outDirtyRect: IntArray? = null
    ): Boolean {
        if (texW <= 0 || texH <= 0 || targetArgb.size < texW * texH || vertices.size < 9 || indices.size < 3) {
            return false
        }
        if (isNativeAvailable()) {
            try {
                if (nativePaint3DSphericalArgb(
                        targetArgb, texW, texH, vertices, uvs, indices,
                        hitX, hitY, hitZ, worldRadius, argbColor, opacity, hardness,
                        isEraser, symMask, outDirtyRect
                    )
                ) {
                    return true
                }
            } catch (_: Throwable) {}
        }
        return paint3DSphericalKotlin(
            targetArgb, texW, texH, vertices, uvs, indices,
            hitX, hitY, hitZ, worldRadius, argbColor, opacity, hardness,
            isEraser, symMask, outDirtyRect
        )
    }

    private fun paint3DSphericalKotlin(
        targetArgb: IntArray,
        texW: Int,
        texH: Int,
        vertices: FloatArray,
        uvs: FloatArray,
        indices: IntArray,
        hitX: Float,
        hitY: Float,
        hitZ: Float,
        worldRadius: Float,
        argbColor: Int,
        opacity: Float,
        hardness: Float,
        isEraser: Boolean,
        symMask: Int,
        outDirtyRect: IntArray?
    ): Boolean {
        val radius = worldRadius.coerceIn(0.002f, 250f)
        val radiusSq = radius * radius
        val op = opacity.coerceIn(0.01f, 1f)
        val hard = hardness.coerceIn(0.05f, 1f)
        val sxList = if ((symMask and 1) != 0) floatArrayOf(1f, -1f) else floatArrayOf(1f)
        val syList = if ((symMask and 2) != 0) floatArrayOf(1f, -1f) else floatArrayOf(1f)
        val szList = if ((symMask and 4) != 0) floatArrayOf(1f, -1f) else floatArrayOf(1f)

        val targets = ArrayList<FloatArray>(8)
        for (sx in sxList) for (sy in syList) for (sz in szList) {
            val px = hitX * sx; val py = hitY * sy; val pz = hitZ * sz
            if (targets.none { d ->
                    val dx = d[0] - px; val dy = d[1] - py; val dz = d[2] - pz
                    dx * dx + dy * dy + dz * dz < 1e-8f
                }
            ) {
                targets.add(floatArrayOf(px, py, pz))
            }
        }

        val vCount = vertices.size / 3
        val uvCount = uvs.size / 2
        val wf = texW.toFloat()
        val hf = texH.toFloat()
        fun wrap01(v: Float): Float = if (v in 0f..1f) v else ((v % 1f) + 1f) % 1f
        fun edge2d(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float): Float =
            (cx - ax) * (by - ay) - (cy - ay) * (bx - ax)

        val sr = ((argbColor ushr 16) and 0xFF).toFloat()
        val sg = ((argbColor ushr 8) and 0xFF).toFloat()
        val sb = (argbColor and 0xFF).toFloat()
        val sAlphaNorm = ((argbColor ushr 24) and 0xFF) / 255f

        var minDx = Int.MAX_VALUE; var minDy = Int.MAX_VALUE
        var maxDx = -1; var maxDy = -1
        var tIdx = 0
        while (tIdx + 2 < indices.size) {
            val i0 = indices[tIdx]; val i1 = indices[tIdx + 1]; val i2 = indices[tIdx + 2]
            tIdx += 3
            if (i0 !in 0 until vCount || i1 !in 0 until vCount || i2 !in 0 until vCount) continue
            val p0x = vertices[i0 * 3]; val p0y = vertices[i0 * 3 + 1]; val p0z = vertices[i0 * 3 + 2]
            val p1x = vertices[i1 * 3]; val p1y = vertices[i1 * 3 + 1]; val p1z = vertices[i1 * 3 + 2]
            val p2x = vertices[i2 * 3]; val p2y = vertices[i2 * 3 + 1]; val p2z = vertices[i2 * 3 + 2]

            val bMinX = minOf(p0x, p1x, p2x) - radius; val bMaxX = maxOf(p0x, p1x, p2x) + radius
            val bMinY = minOf(p0y, p1y, p2y) - radius; val bMaxY = maxOf(p0y, p1y, p2y) + radius
            val bMinZ = minOf(p0z, p1z, p2z) - radius; val bMaxZ = maxOf(p0z, p1z, p2z) + radius
            if (targets.none { c ->
                    c[0] in bMinX..bMaxX && c[1] in bMinY..bMaxY && c[2] in bMinZ..bMaxZ
                }
            ) continue

            val px0 = wrap01(if (i0 < uvCount) uvs[i0 * 2] else 0f) * wf
            val py0 = wrap01(if (i0 < uvCount) uvs[i0 * 2 + 1] else 0f) * hf
            val px1 = wrap01(if (i1 < uvCount) uvs[i1 * 2] else 0f) * wf
            val py1 = wrap01(if (i1 < uvCount) uvs[i1 * 2 + 1] else 0f) * hf
            val px2 = wrap01(if (i2 < uvCount) uvs[i2 * 2] else 0f) * wf
            val py2 = wrap01(if (i2 < uvCount) uvs[i2 * 2 + 1] else 0f) * hf

            val area = edge2d(px0, py0, px1, py1, px2, py2)
            if (kotlin.math.abs(area) < 1e-4f) continue
            val invArea = 1f / area

            val cx0 = (kotlin.math.floor(minOf(px0, px1, px2)).toInt() - 1).coerceIn(0, texW - 1)
            val cx1 = (kotlin.math.ceil(maxOf(px0, px1, px2)).toInt() + 1).coerceIn(0, texW - 1)
            val cy0 = (kotlin.math.floor(minOf(py0, py1, py2)).toInt() - 1).coerceIn(0, texH - 1)
            val cy1 = (kotlin.math.ceil(maxOf(py0, py1, py2)).toInt() + 1).coerceIn(0, texH - 1)

            for (py in cy0..cy1) {
                val fy = py + 0.5f
                val rowOff = py * texW
                for (px in cx0..cx1) {
                    val fx = px + 0.5f
                    val w0 = edge2d(px1, py1, px2, py2, fx, fy) * invArea
                    val w1 = edge2d(px2, py2, px0, py0, fx, fy) * invArea
                    val w2 = 1f - w0 - w1
                    if (w0 < -0.04f || w1 < -0.04f || w2 < -0.04f) continue
                    val cw0 = w0.coerceAtLeast(0f)
                    val cw1 = w1.coerceAtLeast(0f)
                    val cw2 = w2.coerceAtLeast(0f)
                    val wSum = (cw0 + cw1 + cw2).coerceAtLeast(1e-5f)
                    val wx = (p0x * cw0 + p1x * cw1 + p2x * cw2) / wSum
                    val wy = (p0y * cw0 + p1y * cw1 + p2y * cw2) / wSum
                    val wz = (p0z * cw0 + p1z * cw1 + p2z * cw2) / wSum

                    var minDSq = Float.MAX_VALUE
                    for (c in targets) {
                        val dx = wx - c[0]; val dy = wy - c[1]; val dz = wz - c[2]
                        val dSq = dx * dx + dy * dy + dz * dz
                        if (dSq < minDSq) minDSq = dSq
                    }
                    if (minDSq > radiusSq) continue

                    val normDist = (kotlin.math.sqrt(minDSq) / radius).coerceIn(0f, 1f)
                    val falloff = if (normDist <= hard) 1f else {
                        val tSoft = ((normDist - hard) / (1f - hard).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
                        1f - (tSoft * tSoft * (3f - 2f * tSoft))
                    }
                    val cov = (falloff * op).coerceIn(0f, 1f)
                    if (cov <= 0.002f) continue

                    val idx = rowOff + px
                    val dst = targetArgb[idx]
                    if (isEraser) {
                        val da = ((dst ushr 24) and 0xFF).toFloat()
                        val na = (da * (1f - cov)).toInt().coerceIn(0, 255)
                        targetArgb[idx] = (na shl 24) or (dst and 0x00FF_FFFF)
                    } else {
                        val sa = (sAlphaNorm * cov).coerceIn(0f, 1f)
                        val da = ((dst ushr 24) and 0xFF) / 255f
                        val dr = ((dst ushr 16) and 0xFF).toFloat()
                        val dg = ((dst ushr 8) and 0xFF).toFloat()
                        val db = (dst and 0xFF).toFloat()
                        val inv = 1f - sa
                        val oa = (sa + da * inv).coerceIn(0f, 1f)
                        if (oa > 1e-4f) {
                            val invOa = 1f / oa
                            val or = ((sr * sa + dr * da * inv) * invOa).toInt().coerceIn(0, 255)
                            val og = ((sg * sa + dg * da * inv) * invOa).toInt().coerceIn(0, 255)
                            val ob = ((sb * sa + db * da * inv) * invOa).toInt().coerceIn(0, 255)
                            val oau = (oa * 255f).toInt().coerceIn(0, 255)
                            targetArgb[idx] = (oau shl 24) or (or shl 16) or (og shl 8) or ob
                        }
                    }
                    if (px < minDx) minDx = px
                    if (py < minDy) minDy = py
                    if (px > maxDx) maxDx = px
                    if (py > maxDy) maxDy = py
                }
            }
        }
        if (maxDx < 0) return false
        if (outDirtyRect != null && outDirtyRect.size >= 4) {
            outDirtyRect[0] = minDx
            outDirtyRect[1] = minDy
            outDirtyRect[2] = maxDx
            outDirtyRect[3] = maxDy
        }
        return true
    }

    /**
     * Dilates UV island border texels outward by `radiusPx` pixels to eliminate UV seams under mipmapping.
     */
    fun applyUvSeamPaddingArgb(
        targetArgb: IntArray,
        width: Int,
        height: Int,
        radiusPx: Int = 4
    ): Int {
        val total = width * height
        if (width <= 0 || height <= 0 || targetArgb.size < total || radiusPx <= 0) return 0
        if (isNativeAvailable()) {
            try {
                return nativeApplyUvSeamPaddingArgb(targetArgb, width, height, radiusPx)
            } catch (_: Throwable) {}
        }
        val rad = radiusPx.coerceIn(1, 16)
        val dist = IntArray(total) { Int.MAX_VALUE }
        val queue = IntArray(total)
        var head = 0
        var tail = 0
        for (i in 0 until total) {
            if (((targetArgb[i] ushr 24) and 0xFF) >= 12) {
                dist[i] = 0
                queue[tail++] = i
            }
        }
        val dxs = intArrayOf(-1, 1, 0, 0, -1, 1, -1, 1)
        val dys = intArrayOf(0, 0, -1, 1, -1, -1, 1, 1)
        var padded = 0
        while (head < tail) {
            val idx = queue[head++]
            val d = dist[idx]
            if (d >= rad) continue
            val x = idx % width
            val y = idx / width
            val src = targetArgb[idx]
            for (k in 0 until 8) {
                val nx = x + dxs[k]
                val ny = y + dys[k]
                if (nx !in 0 until width || ny !in 0 until height) continue
                val nIdx = ny * width + nx
                if (dist[nIdx] > d + 1) {
                    dist[nIdx] = d + 1
                    val dst = targetArgb[nIdx]
                    if (((dst ushr 24) and 0xFF) < 12) {
                        val a = ((src ushr 24) and 0xFF).coerceAtLeast(200)
                        targetArgb[nIdx] = (a shl 24) or (src and 0x00FF_FFFF)
                        padded++
                    }
                    queue[tail++] = nIdx
                }
            }
        }
        return padded
    }

    /**
     * Flood-fills UV texture pixels starting from `(seedX, seedY)`. Returns true if modified.
     */
    fun bucketFillUvArgb(
        targetArgb: IntArray,
        width: Int,
        height: Int,
        seedX: Int,
        seedY: Int,
        fillArgb: Int,
        tolerance: Int = 28,
        outBounds: IntArray? = null
    ): Boolean {
        val total = width * height
        if (width <= 0 || height <= 0 || targetArgb.size < total) return false
        if (seedX !in 0 until width || seedY !in 0 until height) return false
        if (isNativeAvailable()) {
            try {
                if (nativeBucketFillUvArgb(targetArgb, width, height, seedX, seedY, fillArgb, tolerance, outBounds)) {
                    return true
                }
            } catch (_: Throwable) {}
        }
        val targetPx = targetArgb[seedY * width + seedX]
        if (targetPx == fillArgb) return false
        val tol = tolerance.coerceIn(0, 255)
        val visited = ByteArray(total)
        val queue = IntArray(total)
        var head = 0
        var tail = 0
        val start = seedY * width + seedX
        visited[start] = 1
        queue[tail++] = start
        var minX = seedX; var minY = seedY; var maxX = seedX; var maxY = seedY
        fun match(a: Int, b: Int): Boolean {
            val da = kotlin.math.abs(((a ushr 24) and 0xFF) - ((b ushr 24) and 0xFF))
            val dr = kotlin.math.abs(((a ushr 16) and 0xFF) - ((b ushr 16) and 0xFF))
            val dg = kotlin.math.abs(((a ushr 8) and 0xFF) - ((b ushr 8) and 0xFF))
            val db = kotlin.math.abs((a and 0xFF) - (b and 0xFF))
            return maxOf(da, dr, dg, db) <= tol
        }
        while (head < tail) {
            val idx = queue[head++]
            if (!match(targetArgb[idx], targetPx)) continue
            targetArgb[idx] = fillArgb
            val x = idx % width
            val y = idx / width
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
            if (x > 0 && visited[idx - 1].toInt() == 0) { visited[idx - 1] = 1; queue[tail++] = idx - 1 }
            if (x + 1 < width && visited[idx + 1].toInt() == 0) { visited[idx + 1] = 1; queue[tail++] = idx + 1 }
            if (y > 0 && visited[idx - width].toInt() == 0) { visited[idx - width] = 1; queue[tail++] = idx - width }
            if (y + 1 < height && visited[idx + width].toInt() == 0) { visited[idx + width] = 1; queue[tail++] = idx + width }
        }
        if (outBounds != null && outBounds.size >= 4) {
            outBounds[0] = minX; outBounds[1] = minY; outBounds[2] = maxX; outBounds[3] = maxY
        }
        return true
    }

    data class DecimatedMeshData(
        val vertices: FloatArray,
        val normals: FloatArray,
        val uvs: FloatArray,
        val indices: IntArray
    )

    fun decimateMeshForTier(
        vertices: FloatArray,
        normals: FloatArray,
        uvs: FloatArray,
        indices: IntArray,
        maxTriangles: Int
    ): DecimatedMeshData {
        val triCount = indices.size / 3
        if (maxTriangles <= 0 || triCount <= maxTriangles || vertices.size < 9) {
            return DecimatedMeshData(vertices, normals, uvs, indices)
        }
        if (isNativeAvailable()) {
            try {
                val counts = IntArray(2)
                val packed = nativeDecimateMeshPacked(vertices, normals, uvs, indices, maxTriangles, counts)
                val newV = counts[0]
                val newI = counts[1]
                if (packed != null && newV > 0 && newI >= 3 && packed.size >= newV * 8 + newI) {
                    var off = 0
                    val pos = FloatArray(newV * 3) { java.lang.Float.intBitsToFloat(packed[off++]) }
                    val nrm = FloatArray(newV * 3) { java.lang.Float.intBitsToFloat(packed[off++]) }
                    val nUvs = FloatArray(newV * 2) { java.lang.Float.intBitsToFloat(packed[off++]) }
                    val nIdx = IntArray(newI) { packed[off++] }
                    return DecimatedMeshData(pos, nrm, nUvs, nIdx)
                }
            } catch (_: Throwable) {}
        }
        // Pure-Kotlin spatial-grid vertex-clustering decimation fallback
        val vCount = vertices.size / 3
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
        for (vi in 0 until vCount) {
            val x = vertices[vi * 3]; val y = vertices[vi * 3 + 1]; val z = vertices[vi * 3 + 2]
            if (x < minX) minX = x; if (x > maxX) maxX = x
            if (y < minY) minY = y; if (y > maxY) maxY = y
            if (z < minZ) minZ = z; if (z > maxZ) maxZ = z
        }
        val ratio = (maxTriangles.toFloat() / triCount.toFloat()).coerceIn(0.05f, 0.98f)
        val gridDim = Math.cbrt((vCount * ratio).toDouble()).toInt().coerceIn(6, 96).toLong()
        val spanX = (maxX - minX).coerceAtLeast(1e-5f)
        val spanY = (maxY - minY).coerceAtLeast(1e-5f)
        val spanZ = (maxZ - minZ).coerceAtLeast(1e-5f)

        val map = HashMap<Long, Int>()
        val remap = IntArray(vCount)
        val accP = ArrayList<FloatArray>()
        val accN = ArrayList<FloatArray>()
        val accU = ArrayList<FloatArray>()
        val accC = ArrayList<Float>()

        for (vi in 0 until vCount) {
            val x = vertices[vi * 3]; val y = vertices[vi * 3 + 1]; val z = vertices[vi * 3 + 2]
            val nx = if (vi * 3 < normals.size) normals[vi * 3] else 0f
            val ny = if (vi * 3 + 1 < normals.size) normals[vi * 3 + 1] else 1f
            val nz = if (vi * 3 + 2 < normals.size) normals[vi * 3 + 2] else 0f
            val u = if (vi * 2 < uvs.size) uvs[vi * 2] else 0f
            val v = if (vi * 2 + 1 < uvs.size) uvs[vi * 2 + 1] else 0f
            val gx = (((x - minX) / spanX) * (gridDim - 1)).toLong().coerceIn(0, gridDim - 1)
            val gy = (((y - minY) / spanY) * (gridDim - 1)).toLong().coerceIn(0, gridDim - 1)
            val gz = (((z - minZ) / spanZ) * (gridDim - 1)).toLong().coerceIn(0, gridDim - 1)
            val key = (gx * gridDim + gy) * gridDim + gz
            val cid = map.getOrPut(key) {
                val id = accP.size
                accP.add(FloatArray(3)); accN.add(FloatArray(3)); accU.add(FloatArray(2)); accC.add(0f)
                id
            }
            remap[vi] = cid
            accP[cid][0] += x; accP[cid][1] += y; accP[cid][2] += z
            accN[cid][0] += nx; accN[cid][1] += ny; accN[cid][2] += nz
            accU[cid][0] += u; accU[cid][1] += v
            accC[cid] = accC[cid] + 1f
        }

        val outP = FloatArray(accP.size * 3)
        val outN = FloatArray(accN.size * 3)
        val outU = FloatArray(accU.size * 2)
        for (i in accP.indices) {
            val cnt = accC[i].coerceAtLeast(1f)
            outP[i * 3] = accP[i][0] / cnt; outP[i * 3 + 1] = accP[i][1] / cnt; outP[i * 3 + 2] = accP[i][2] / cnt
            val nx = accN[i][0]; val ny = accN[i][1]; val nz = accN[i][2]
            val nLen = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz)
            if (nLen > 1e-5f) {
                outN[i * 3] = nx / nLen; outN[i * 3 + 1] = ny / nLen; outN[i * 3 + 2] = nz / nLen
            } else {
                outN[i * 3] = 0f; outN[i * 3 + 1] = 1f; outN[i * 3 + 2] = 0f
            }
            outU[i * 2] = accU[i][0] / cnt; outU[i * 2 + 1] = accU[i][1] / cnt
        }

        val outIdxList = ArrayList<Int>(maxTriangles * 3)
        var t = 0
        while (t + 2 < indices.size) {
            val a = remap.getOrNull(indices[t]) ?: -1
            val b = remap.getOrNull(indices[t + 1]) ?: -1
            val c = remap.getOrNull(indices[t + 2]) ?: -1
            t += 3
            if (a < 0 || b < 0 || c < 0 || a == b || b == c || a == c) continue
            outIdxList.add(a); outIdxList.add(b); outIdxList.add(c)
            if (outIdxList.size / 3 >= maxTriangles) break
        }
        return DecimatedMeshData(outP, outN, outU, outIdxList.toIntArray())
    }

    /**
     * Compresses the secret LAN recovery journal into a DEFLATE-9 ZIP payload using Rust (`lan_vault.rs`)
     * with a pure-Kotlin `ZipOutputStream` fallback for JVM unit tests or environments without native libs.
     */
    fun compressLanVaultZip(jsonPayload: String): ByteArray {
        if (jsonPayload.isEmpty()) return ByteArray(0)
        if (isNativeAvailable()) {
            try {
                val res = nativeCompressLanVaultZip(jsonPayload)
                if (res != null && res.isNotEmpty()) return res
            } catch (_: Throwable) {}
        }
        val baos = java.io.ByteArrayOutputStream(jsonPayload.length / 2 + 128)
        java.util.zip.ZipOutputStream(baos).use { zos ->
            zos.setLevel(9)
            zos.putNextEntry(java.util.zip.ZipEntry("journal.json"))
            zos.write(jsonPayload.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            zos.putNextEntry(java.util.zip.ZipEntry("meta.json"))
            zos.write("""{"format":"kodanima-lan-vault","version":1,"payload_bytes":${jsonPayload.length}}""".toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return baos.toByteArray()
    }

    /**
     * Decompresses a ZIP recovery vault created by [compressLanVaultZip] back into its JSON journal string.
     */
    fun decompressLanVaultZip(zipBytes: ByteArray): String? {
        if (zipBytes.size < 4) return null
        if (isNativeAvailable()) {
            try {
                val res = nativeDecompressLanVaultZip(zipBytes)
                if (!res.isNullOrBlank()) return res
            } catch (_: Throwable) {}
        }
        return try {
            java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(zipBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (entry.name == "journal.json") {
                        return zis.readBytes().toString(Charsets.UTF_8).ifBlank { null }
                    }
                    entry = zis.nextEntry
                }
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun stampCustomBrushDirectBuffer(
        targetDirect: ByteBuffer,
        width: Int,
        height: Int,
        styleCode: String,
        points5f: FloatArray,
        primaryArgb: Int,
        secondaryArgb: Int,
        multiColorsArgb: IntArray?,
        multiMix: Float,
        brushSize: Float,
        opacity: Float,
        hardness: Float,
        spacing: Float,
        biteSize: Float,
        wcColorShift: Float,
        wcBlurBleed: Float,
        wcAutoDots: Boolean,
        wcShapeIdx: Int,
        wcSettled: Boolean,
        troinhaSeed: Long,
        troinhaMechanics: String,
        sceneryShapeIdx: Int,
        sceneryBlur: Float,
        sceneryParticles: Float,
        isRgbaByteOrder: Boolean,
        outDirtyRect: IntArray?
    ): Boolean {
        if (!targetDirect.isDirect || width <= 0 || height <= 0 || points5f.size < 5) return false
        if (!isNativeAvailable()) return false
        return try {
            nativeStampCustomBrushDirectBuffer(
                targetDirect, width, height, styleCode, points5f,
                primaryArgb, secondaryArgb, multiColorsArgb, multiMix,
                brushSize, opacity, hardness, spacing, biteSize,
                wcColorShift, wcBlurBleed, wcAutoDots, wcShapeIdx, wcSettled,
                troinhaSeed, troinhaMechanics, sceneryShapeIdx, sceneryBlur, sceneryParticles,
                isRgbaByteOrder, outDirtyRect
            )
        } catch (_: Throwable) {
            false
        }
    }

    fun exportInit(): Int = if (isNativeAvailable()) runCatching { nativeExportInit() }.getOrDefault(1) else 1
    fun exportWake(): Int = if (isNativeAvailable()) runCatching { nativeExportWake() }.getOrDefault(2) else 2
    fun exportBeginDrain(): Int = if (isNativeAvailable()) runCatching { nativeExportBeginDrain() }.getOrDefault(3) else 3
    fun exportEnterSleep(): Int = if (isNativeAvailable()) runCatching { nativeExportEnterSleep() }.getOrDefault(1) else 1
    fun exportRelease(): Int = if (isNativeAvailable()) runCatching { nativeExportRelease() }.getOrDefault(0) else 0
    fun exportStatus(): Int = if (isNativeAvailable()) runCatching { nativeExportStatus() }.getOrDefault(0) else 0
    fun exportRequestCancel() {
        if (isNativeAvailable()) runCatching { nativeExportRequestCancel() }
    }

    /**
     * Canonical RGBA8 unpremultiplied/sRGB-safe flood fill (Mali-G52 / Adreno driver-consistent).
     * Never relies on EGL framebuffer readback.
     */
    fun floodFillCanonicalRgba8(
        targetArgb: IntArray,
        width: Int,
        height: Int,
        seedX: Int,
        seedY: Int,
        fillArgb: Int,
        tolerance: Int = 24,
        isPremultipliedInput: Boolean = false,
        outBounds: IntArray? = null
    ): Boolean {
        val total = width * height
        if (width <= 0 || height <= 0 || targetArgb.size < total) return false
        if (seedX !in 0 until width || seedY !in 0 until height) return false

        if (isNativeAvailable()) {
            try {
                if (nativeFloodFillCanonicalRgba8(
                        targetArgb, width, height, seedX, seedY,
                        fillArgb, tolerance, isPremultipliedInput, outBounds
                    )
                ) {
                    return true
                }
            } catch (_: Throwable) {}
        }

        val normalized = IntArray(total) { idx ->
            val px = targetArgb[idx]
            if (isPremultipliedInput) {
                unpremultiplyArgbCanonical(px)
            } else {
                px
            }
        }
        val bounds = IntArray(4)
        val mask = floodFillBoundedKotlin(
            refArgb = normalized,
            width = width,
            height = height,
            seedX = seedX,
            seedY = seedY,
            tolerance = tolerance,
            expandPx = 0,
            closeGapsPx = 0,
            outBounds = bounds
        ) ?: return false

        var anyFilled = false
        for (i in 0 until total) {
            if (mask[i].toInt() != 0) {
                targetArgb[i] = fillArgb
                anyFilled = true
            }
        }
        if (outBounds != null && outBounds.size >= 4) {
            outBounds[0] = bounds[0]
            outBounds[1] = bounds[1]
            outBounds[2] = bounds[2]
            outBounds[3] = bounds[3]
        }
        return anyFilled
    }

    private fun unpremultiplyArgbCanonical(argb: Int): Int {
        val a = (argb ushr 24) and 0xFF
        if (a == 0) return 0
        if (a == 255) return argb
        val pr = (argb ushr 16) and 0xFF
        val pg = (argb ushr 8) and 0xFF
        val pb = argb and 0xFF
        val r = ((pr * 255 + (a ushr 1)) / a).coerceIn(0, 255)
        val g = ((pg * 255 + (a ushr 1)) / a).coerceIn(0, 255)
        val b = ((pb * 255 + (a ushr 1)) / a).coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    /**
     * Encodes `.khq` Manga/HQ package as compressed DEFLATE ZIP using Rust (`khq_format.rs`)
     * with pure-Kotlin ZipOutputStream fallback.
     */
    fun packKhqZip(
        manifestJson: String,
        pagesJsonList: List<String>,
        fonts: Map<String, ByteArray> = emptyMap()
    ): ByteArray {
        val fontNames = fonts.keys.toTypedArray()
        val fontBlobs = fontNames.map { fonts[it] ?: ByteArray(0) }.toTypedArray()
        if (isNativeAvailable()) {
            try {
                val res = nativePackKhqZip(manifestJson, pagesJsonList.toTypedArray(), fontNames, fontBlobs)
                if (res != null && res.isNotEmpty()) return res
            } catch (_: Throwable) {}
        }
        val baos = java.io.ByteArrayOutputStream(manifestJson.length + 4096)
        java.util.zip.ZipOutputStream(baos).use { zos ->
            zos.setLevel(6)
            zos.putNextEntry(java.util.zip.ZipEntry("manifest.json"))
            zos.write(manifestJson.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            pagesJsonList.forEachIndexed { idx, pageJson ->
                zos.putNextEntry(java.util.zip.ZipEntry("pages/page_$idx/page.json"))
                zos.write(pageJson.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            fonts.forEach { (fontName, fontBytes) ->
                val cleanName = normalizeArchivePath(fontName).ifBlank { "font.ttf" }
                zos.putNextEntry(java.util.zip.ZipEntry("fonts/$cleanName"))
                zos.write(fontBytes)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    /**
     * Unpacks `.khq` compressed ZIP payload back into `(manifestJson, pagesJsonList, embeddedFonts)`.
     */
    data class UnpackedKhqArchive(
        val manifestJson: String,
        val pagesJsonList: List<String>,
        val embeddedFonts: Map<String, ByteArray>
    )

    fun unpackKhqZip(zipBytes: ByteArray): UnpackedKhqArchive? {
        if (zipBytes.size < 4) return null
        if (isNativeAvailable()) {
            try {
                val nativeRes = nativeUnpackKhqZip(zipBytes)
                if (nativeRes != null && nativeRes.isNotEmpty()) {
                    val manifest = nativeRes[0]
                    val pages = if (nativeRes.size > 1) nativeRes.drop(1) else emptyList()
                    if (manifest.isNotBlank()) {
                        // Read embedded fonts if any via fast stream scan when present
                        val fonts = extractFontsFromKhqZipKotlin(zipBytes)
                        return UnpackedKhqArchive(manifest, pages, fonts)
                    }
                }
            } catch (_: Throwable) {}
        }
        return try {
            var manifest: String? = null
            val pageEntries = sortedMapOf<Int, String>()
            val fonts = linkedMapOf<String, ByteArray>()
            java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(zipBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name.replace('\\', '/')
                    if (!entry.isDirectory) {
                        val bytes = zis.readBytes()
                        when {
                            name == "manifest.json" -> manifest = bytes.toString(Charsets.UTF_8)
                            name.startsWith("pages/page_") && name.endsWith("/page.json") -> {
                                val idxStr = name.removePrefix("pages/page_").removeSuffix("/page.json")
                                val idx = idxStr.toIntOrNull() ?: pageEntries.size
                                pageEntries[idx] = bytes.toString(Charsets.UTF_8)
                            }
                            name.startsWith("fonts/") -> {
                                val fName = name.removePrefix("fonts/")
                                if (fName.isNotBlank()) fonts[fName] = bytes
                            }
                        }
                    }
                    entry = zis.nextEntry
                }
            }
            val safeManifest = manifest ?: return null
            UnpackedKhqArchive(safeManifest, pageEntries.values.toList(), fonts)
        } catch (_: Throwable) {
            null
        }
    }

    private fun extractFontsFromKhqZipKotlin(zipBytes: ByteArray): Map<String, ByteArray> {
        val fonts = linkedMapOf<String, ByteArray>()
        runCatching {
            java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(zipBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name.replace('\\', '/')
                    if (!entry.isDirectory && name.startsWith("fonts/")) {
                        val fName = name.removePrefix("fonts/")
                        if (fName.isNotBlank()) fonts[fName] = zis.readBytes()
                    }
                    entry = zis.nextEntry
                }
            }
        }
        return fonts
    }

    fun mangaSmoothStrokeOrNull(pointsXyp: FloatArray, stabilizer: Int, brushId: Int): FloatArray? {
        if (!isNativeAvailable() || pointsXyp.size < 3) return null
        return try {
            nativeMangaSmoothStrokeXYP(pointsXyp, stabilizer, brushId)?.takeIf { it.isNotEmpty() }
        } catch (_: Throwable) {
            null
        }
    }

    fun mangaRenderStrokeOrFalse(
        targetArgb: IntArray,
        width: Int,
        height: Int,
        pointsXyp: FloatArray,
        argbColor: Int,
        brushSize: Float,
        opacity: Float,
        brushId: Int,
        oneBit: Boolean,
        outDirtyRect: IntArray? = null
    ): Boolean {
        if (!isNativeAvailable()) return false
        return try {
            nativeMangaRenderStrokeArgb(
                targetArgb, width, height, pointsXyp, argbColor,
                brushSize, opacity, brushId, oneBit, outDirtyRect
            )
        } catch (_: Throwable) {
            false
        }
    }

    fun mangaComposeLayerOrFalse(
        dstArgb: IntArray,
        srcArgb: IntArray,
        blendId: Int,
        layerAlpha: Float,
        maskBelowArgb: IntArray?
    ): Boolean {
        if (!isNativeAvailable()) return false
        return try {
            nativeMangaComposeLayerArgb(dstArgb, srcArgb, blendId, layerAlpha, maskBelowArgb)
        } catch (_: Throwable) {
            false
        }
    }

    fun mangaApplyHslBlurOrFalse(
        pixelsArgb: IntArray,
        width: Int,
        height: Int,
        hueDeg: Float,
        satDelta: Float,
        lumDelta: Float,
        blurRadius: Float
    ): Boolean {
        if (!isNativeAvailable()) return false
        return try {
            nativeMangaApplyHslBlurArgb(pixelsArgb, width, height, hueDeg, satDelta, lumDelta, blurRadius)
        } catch (_: Throwable) {
            false
        }
    }

    enum class FloodFillSafeStatus(val code: Int) {
        OK(0),
        UNBOUNDED_VOID(1),
        CANCELLED(2),
        INVALID(3)
    }

    data class FloodFillSafeResult(
        val status: FloodFillSafeStatus,
        val mask: ByteArray?,
        val minX: Int = 0,
        val minY: Int = 0,
        val maxX: Int = 0,
        val maxY: Int = 0
    )

    /**
     * Unified Rust + Kotlin scanline flood fill with:
     * - True morphological close (`closeGapsPx`) for micro-gap sealing
     * - Anti-aliasing edge feathering (`aaFeather`)
     * - Anti-infinity outer-perimeter sentinel lock (`abortOnOuterPerimeter`)
     */
    fun floodFillBoundedSafe(
        refArgb: IntArray,
        width: Int,
        height: Int,
        seedX: Int,
        seedY: Int,
        tolerance: Int,
        expandPx: Int,
        closeGapsPx: Int,
        abortOnOuterPerimeter: Boolean,
        aaFeather: Boolean = true
    ): FloodFillSafeResult {
        fallbackFloodFillCancelled.set(false)
        if (width <= 0 || height <= 0 || seedX !in 0 until width || seedY !in 0 until height || refArgb.size < width * height) {
            return FloodFillSafeResult(FloodFillSafeStatus.INVALID, null)
        }
        if (isNativeAvailable()) {
            try {
                val meta = IntArray(5)
                val nativeMask = nativeFloodFillBoundedSafe(
                    refArgb, width, height, seedX, seedY,
                    tolerance, expandPx, closeGapsPx,
                    abortOnOuterPerimeter, aaFeather, meta
                )
                val status = when (meta[4]) {
                    0 -> FloodFillSafeStatus.OK
                    1 -> FloodFillSafeStatus.UNBOUNDED_VOID
                    2 -> FloodFillSafeStatus.CANCELLED
                    else -> FloodFillSafeStatus.INVALID
                }
                if (status == FloodFillSafeStatus.UNBOUNDED_VOID) {
                    return FloodFillSafeResult(FloodFillSafeStatus.UNBOUNDED_VOID, null)
                }
                if (status == FloodFillSafeStatus.CANCELLED) {
                    return FloodFillSafeResult(FloodFillSafeStatus.CANCELLED, null)
                }
                if (status == FloodFillSafeStatus.OK && nativeMask != null && nativeMask.size == width * height) {
                    return FloodFillSafeResult(FloodFillSafeStatus.OK, nativeMask, meta[0], meta[1], meta[2], meta[3])
                }
            } catch (_: Throwable) {}
        }
        return floodFillBoundedSafeKotlin(
            refArgb = refArgb,
            width = width,
            height = height,
            seedX = seedX,
            seedY = seedY,
            tolerance = tolerance,
            expandPx = expandPx,
            closeGapsPx = closeGapsPx,
            abortOnOuterPerimeter = abortOnOuterPerimeter,
            aaFeather = aaFeather
        )
    }

    private fun floodFillBoundedSafeKotlin(
        refArgb: IntArray,
        width: Int,
        height: Int,
        seedX: Int,
        seedY: Int,
        tolerance: Int,
        expandPx: Int,
        closeGapsPx: Int,
        abortOnOuterPerimeter: Boolean,
        aaFeather: Boolean
    ): FloodFillSafeResult {
        val total = width * height
        val tol = tolerance.coerceIn(0, 255)
        val seedColor = refArgb[seedY * width + seedX]
        val gapR = closeGapsPx.coerceIn(0, 8)
        val barrier: ByteArray? = if (gapR > 0) {
            val cur = ByteArray(total)
            for (i in 0 until total) {
                if (!channelDiffOk(refArgb[i], seedColor, tol)) cur[i] = 1
            }
            val tmp = ByteArray(total)
            repeat(gapR) {
                cur.copyInto(tmp)
                for (y in 0 until height) {
                    val row = y * width
                    val y0 = (y - 1).coerceAtLeast(0)
                    val y1 = (y + 1).coerceAtMost(height - 1)
                    for (x in 0 until width) {
                        if (cur[row + x].toInt() != 0) continue
                        val x0 = (x - 1).coerceAtLeast(0)
                        val x1 = (x + 1).coerceAtMost(width - 1)
                        var hit = false
                        dil@ for (yy in y0..y1) {
                            val nrow = yy * width
                            for (xx in x0..x1) {
                                if (cur[nrow + xx].toInt() != 0) {
                                    hit = true
                                    break@dil
                                }
                            }
                        }
                        if (hit) tmp[row + x] = 1
                    }
                }
                tmp.copyInto(cur)
            }
            repeat(gapR) {
                cur.copyInto(tmp)
                for (y in 0 until height) {
                    val row = y * width
                    val y0 = (y - 1).coerceAtLeast(0)
                    val y1 = (y + 1).coerceAtMost(height - 1)
                    for (x in 0 until width) {
                        if (cur[row + x].toInt() == 0) continue
                        val x0 = (x - 1).coerceAtLeast(0)
                        val x1 = (x + 1).coerceAtMost(width - 1)
                        var open = false
                        ero@ for (yy in y0..y1) {
                            val nrow = yy * width
                            for (xx in x0..x1) {
                                if (cur[nrow + xx].toInt() == 0) {
                                    open = true
                                    break@ero
                                }
                            }
                        }
                        if (open) tmp[row + x] = 0
                    }
                }
                tmp.copyInto(cur)
            }
            cur[seedY * width + seedX] = 0
            cur
        } else null

        val mask = ByteArray(total)
        val stackX = IntArray(total.coerceAtLeast(256))
        val stackY = IntArray(total.coerceAtLeast(256))
        var sp = 0
        stackX[sp] = seedX
        stackY[sp] = seedY
        sp++
        var minX = width - 1
        var minY = height - 1
        var maxX = 0
        var maxY = 0
        var ops = 0
        while (sp > 0) {
            sp--
            ops++
            if ((ops and 255) == 0 && fallbackFloodFillCancelled.get()) {
                return FloodFillSafeResult(FloodFillSafeStatus.CANCELLED, null)
            }
            val px = stackX[sp]
            val py = stackY[sp]
            val rowOff = py * width
            if (mask[rowOff + px].toInt() != 0) continue
            if (barrier != null && barrier[rowOff + px].toInt() != 0) continue
            if (!channelDiffOk(refArgb[rowOff + px], seedColor, tol)) continue

            var lx = px
            while (lx > 0) {
                val nl = lx - 1
                if (mask[rowOff + nl].toInt() != 0) break
                if (barrier != null && barrier[rowOff + nl].toInt() != 0) break
                if (!channelDiffOk(refArgb[rowOff + nl], seedColor, tol)) break
                lx = nl
            }
            var rx = px
            while (rx + 1 < width) {
                val nr = rx + 1
                if (mask[rowOff + nr].toInt() != 0) break
                if (barrier != null && barrier[rowOff + nr].toInt() != 0) break
                if (!channelDiffOk(refArgb[rowOff + nr], seedColor, tol)) break
                rx = nr
            }
            for (x in lx..rx) mask[rowOff + x] = 1
            if (abortOnOuterPerimeter && (lx == 0 || rx + 1 == width || py == 0 || py + 1 == height)) {
                return FloodFillSafeResult(FloodFillSafeStatus.UNBOUNDED_VOID, null)
            }
            if (lx < minX) minX = lx
            if (rx > maxX) maxX = rx
            if (py < minY) minY = py
            if (py > maxY) maxY = py

            for (ny in intArrayOf(py - 1, py + 1)) {
                if (ny in 0 until height) {
                    val nRow = ny * width
                    var inSpan = false
                    for (x in lx..rx) {
                        val ok = mask[nRow + x].toInt() == 0 &&
                            (barrier == null || barrier[nRow + x].toInt() == 0) &&
                            channelDiffOk(refArgb[nRow + x], seedColor, tol)
                        if (ok && !inSpan && sp < stackX.size) {
                            stackX[sp] = x
                            stackY[sp] = ny
                            sp++
                            inSpan = true
                        } else if (!ok) {
                            inSpan = false
                        }
                    }
                }
            }
        }
        if (fallbackFloodFillCancelled.get()) return FloodFillSafeResult(FloodFillSafeStatus.CANCELLED, null)
        if (minX > maxX || minY > maxY) return FloodFillSafeResult(FloodFillSafeStatus.INVALID, null)

        val exp = expandPx.coerceIn(-8, 24)
        if (exp > 0) {
            val orig = mask.copyOf()
            for (y in minY..maxY) {
                val r = y * width
                for (x in minX..maxX) {
                    if (orig[r + x].toInt() == 1) {
                        val x0 = (x - exp).coerceAtLeast(0)
                        val x1 = (x + exp).coerceAtMost(width - 1)
                        val y0 = (y - exp).coerceAtLeast(0)
                        val y1 = (y + exp).coerceAtMost(height - 1)
                        for (yy in y0..y1) {
                            val dr = yy * width
                            for (xx in x0..x1) mask[dr + xx] = 1
                        }
                    }
                }
            }
            minX = (minX - exp).coerceAtLeast(0)
            minY = (minY - exp).coerceAtLeast(0)
            maxX = (maxX + exp).coerceAtMost(width - 1)
            maxY = (maxY + exp).coerceAtMost(height - 1)
        } else if (exp < 0) {
            val rad = -exp
            val orig = mask.copyOf()
            for (y in minY..maxY) {
                for (x in minX..maxX) {
                    val idx = y * width + x
                    if (orig[idx].toInt() == 0) continue
                    var erode = false
                    val x0 = (x - rad).coerceAtLeast(0)
                    val x1 = (x + rad).coerceAtMost(width - 1)
                    val y0 = (y - rad).coerceAtLeast(0)
                    val y1 = (y + rad).coerceAtMost(height - 1)
                    outer@ for (yy in y0..y1) {
                        for (xx in x0..x1) {
                            if (orig[yy * width + xx].toInt() == 0) {
                                erode = true
                                break@outer
                            }
                        }
                    }
                    if (erode) mask[idx] = 0
                }
            }
        }

        if (aaFeather) {
            val orig = mask.copyOf()
            val seedAlpha = (seedColor ushr 24) and 0xFF
            val x0 = (minX - 1).coerceAtLeast(0)
            val x1 = (maxX + 1).coerceAtMost(width - 1)
            val y0 = (minY - 1).coerceAtLeast(0)
            val y1 = (maxY + 1).coerceAtMost(height - 1)
            for (y in y0..y1) {
                val row = y * width
                for (x in x0..x1) {
                    val idx = row + x
                    if (orig[idx].toInt() != 0) continue
                    val hasNeighbor = (x > 0 && orig[idx - 1].toInt() == 1) ||
                        (x + 1 < width && orig[idx + 1].toInt() == 1) ||
                        (y > 0 && orig[idx - width].toInt() == 1) ||
                        (y + 1 < height && orig[idx + width].toInt() == 1)
                    if (!hasNeighbor) continue
                    val px = refArgb[idx]
                    val pa = (px ushr 24) and 0xFF
                    if (pa < 230 || channelDiffOk(px, seedColor, (tol + 48).coerceAtMost(240)) || (seedAlpha == 0 && pa < 240)) {
                        mask[idx] = 1
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
            }
        }

        return FloodFillSafeResult(FloodFillSafeStatus.OK, mask, minX, minY, maxX, maxY)
    }

    fun renderPaperTextureArgbNativeOrNull(
        outArgb: IntArray,
        width: Int,
        height: Int,
        patternId: Int,
        primaryArgb: Int,
        secondaryArgb: Int,
        intensity: Float
    ): Boolean {
        if (!isNativeAvailable() || width <= 0 || height <= 0 || outArgb.size < width * height) return false
        return try {
            nativeRenderPaperTextureArgb(outArgb, width, height, patternId, primaryArgb, secondaryArgb, intensity)
        } catch (_: Throwable) {
            false
        }
    }

    fun deformMeshDualQuaternionNativeOrNull(
        restXy: FloatArray,
        bonesFlat: FloatArray,
        weightsFlat: FloatArray?
    ): FloatArray? {
        if (!isNativeAvailable() || restXy.size < 2 || bonesFlat.size < 9) return null
        return try {
            nativeDeformMeshDualQuaternion(restXy, bonesFlat, weightsFlat)?.takeIf { it.size == restXy.size }
        } catch (_: Throwable) {
            null
        }
    }

    private fun cleanFloat(v: Float, fallback: Float): Float = if (v.isFinite()) v else fallback

    /**
     * Rust orbital camera inertia physics step with pure-Kotlin fallback.
     * Returns `[yawDeg, pitchDeg, zoom, panX, panY, velYaw, velPitch, velZoom, velPanX, velPanY]`.
     */
    fun stepOrbitCameraPhysics(
        yawDeg: Float,
        pitchDeg: Float,
        zoom: Float,
        panX: Float,
        panY: Float,
        velYaw: Float,
        velPitch: Float,
        velZoom: Float,
        velPanX: Float,
        velPanY: Float,
        dtSec: Float,
        damping: Float = 6.5f
    ): FloatArray {
        if (isNativeAvailable()) {
            try {
                val res = nativeStepOrbitCameraPhysics(
                    yawDeg, pitchDeg, zoom, panX, panY,
                    velYaw, velPitch, velZoom, velPanX, velPanY,
                    dtSec, damping
                )
                if (res != null && res.size >= 10) return res
            } catch (_: Throwable) {
            }
        }
        val dt = cleanFloat(dtSec, 1f / 60f).coerceIn(0.0005f, 0.08f)
        val damp = cleanFloat(damping, 6.5f).coerceIn(0.5f, 30f)
        val decay = kotlin.math.exp(-damp * dt)

        var vy = cleanFloat(velYaw, 0f).coerceIn(-720f, 720f) * decay
        var vp = cleanFloat(velPitch, 0f).coerceIn(-540f, 540f) * decay
        var vz = cleanFloat(velZoom, 0f).coerceIn(-12f, 12f) * decay
        var vpx = cleanFloat(velPanX, 0f).coerceIn(-4000f, 4000f) * decay
        var vpy = cleanFloat(velPanY, 0f).coerceIn(-4000f, 4000f) * decay

        if (kotlin.math.abs(vy) < 0.005f) vy = 0f
        if (kotlin.math.abs(vp) < 0.005f) vp = 0f
        if (kotlin.math.abs(vz) < 0.0005f) vz = 0f
        if (kotlin.math.abs(vpx) < 0.02f) vpx = 0f
        if (kotlin.math.abs(vpy) < 0.02f) vpy = 0f

        var nextYaw = (cleanFloat(yawDeg, 0f) + vy * dt) % 360f
        if (nextYaw > 180f) nextYaw -= 360f
        if (nextYaw < -180f) nextYaw += 360f
        val nextPitch = (cleanFloat(pitchDeg, 18f) + vp * dt).coerceIn(-88f, 88f)
        val nextZoom = (cleanFloat(zoom, 1f) + vz * dt).coerceIn(0.15f, 6.0f)
        val nextPanX = (cleanFloat(panX, 0f) + vpx * dt).coerceIn(-5000f, 5000f)
        val nextPanY = (cleanFloat(panY, 0f) + vpy * dt).coerceIn(-5000f, 5000f)

        return floatArrayOf(nextYaw, nextPitch, nextZoom, nextPanX, nextPanY, vy, vp, vz, vpx, vpy)
    }

    /**
     * Rust axis-locked 3D gizmo projection delta (`axisLock`: 0=Free, 1=X, 2=Y, 3=Z; `mode`: 0=Move, 1=Rotate, 2=Scale).
     */
    fun solveAxisLockedGizmoDelta(
        mode: Int,
        axisLock: Int,
        screenDx: Float,
        screenDy: Float,
        axisXDx: Float = 1f,
        axisXDy: Float = 0f,
        axisYDx: Float = 0f,
        axisYDy: Float = -1f,
        axisZDx: Float = 0.6f,
        axisZDy: Float = 0.4f
    ): FloatArray {
        if (isNativeAvailable()) {
            try {
                val res = nativeSolveAxisLockedGizmoDelta(
                    mode, axisLock, screenDx, screenDy,
                    axisXDx, axisXDy, axisYDx, axisYDy, axisZDx, axisZDy
                )
                if (res != null && res.size >= 3) return res
            } catch (_: Throwable) {
            }
        }
        val sdx = cleanFloat(screenDx, 0f)
        val sdy = cleanFloat(screenDy, 0f)
        val gain = when (mode) {
            1 -> 0.45f
            2 -> 0.005f
            else -> 1f
        }
        if (axisLock == 0) {
            return when (mode) {
                1 -> floatArrayOf(sdy * gain, sdx * gain, 0f)
                2 -> {
                    val u = (sdx - sdy) * gain
                    floatArrayOf(u, u, u)
                }
                else -> floatArrayOf(sdx, sdy, 0f)
            }
        }
        val ax: Float
        val ay: Float
        when (axisLock) {
            1 -> { ax = cleanFloat(axisXDx, 1f); ay = cleanFloat(axisXDy, 0f) }
            2 -> { ax = cleanFloat(axisYDx, 0f); ay = cleanFloat(axisYDy, -1f) }
            3 -> { ax = cleanFloat(axisZDx, 0.6f); ay = cleanFloat(axisZDy, 0.4f) }
            else -> { ax = 1f; ay = 0f }
        }
        val len2 = ax * ax + ay * ay
        val proj = if (len2 > 1e-4f) {
            val len = kotlin.math.sqrt(len2)
            ((sdx * ax + sdy * ay) / len) * gain
        } else {
            (sdx - sdy) * 0.5f * gain
        }
        return when (axisLock) {
            1 -> floatArrayOf(proj, 0f, 0f)
            2 -> floatArrayOf(0f, proj, 0f)
            3 -> floatArrayOf(0f, 0f, proj)
            else -> floatArrayOf(sdx * gain, sdy * gain, 0f)
        }
    }

    /**
     * Rust realtime adaptive Lazy-Mouse + velocity-weighted stylus stabilizer.
     */
    fun stabilizeRealtimeStylusPoint(
        prevX: Float,
        prevY: Float,
        rawX: Float,
        rawY: Float,
        velocityPx: Float,
        stabilizerLevel: Int,
        lazyRadiusPx: Float = (stabilizerLevel.coerceIn(0, 10) * 1.4f)
    ): FloatArray {
        if (isNativeAvailable()) {
            try {
                val res = nativeStabilizeRealtimeStylusPoint(
                    prevX, prevY, rawX, rawY, velocityPx, stabilizerLevel, lazyRadiusPx
                )
                if (res != null && res.size >= 2) return res
            } catch (_: Throwable) {
            }
        }
        val px = cleanFloat(prevX, rawX)
        val py = cleanFloat(prevY, rawY)
        val rx = cleanFloat(rawX, px)
        val ry = cleanFloat(rawY, py)
        val lvl = stabilizerLevel.coerceIn(0, 10)
        if (lvl <= 0) return floatArrayOf(rx, ry)

        val dx = rx - px
        val dy = ry - py
        val dist = kotlin.math.hypot(dx, dy)
        if (dist < 1e-4f) return floatArrayOf(px, py)

        val lazyR = cleanFloat(lazyRadiusPx, 0f).coerceIn(0f, 64f)
        var targetX = rx
        var targetY = ry
        if (lazyR > 0.5f) {
            if (dist <= lazyR) return floatArrayOf(px, py)
            val pull = (dist - lazyR) / dist
            targetX = px + dx * pull
            targetY = py + dy * pull
        }
        val vel = cleanFloat(velocityPx, 0f).coerceAtLeast(0f)
        val baseAlpha = (1f - lvl * 0.082f).coerceIn(0.12f, 0.96f)
        val velBoost = (vel / 48f).coerceIn(0f, 0.25f)
        val alpha = (baseAlpha + velBoost * (1f - baseAlpha)).coerceIn(0.12f, 0.98f)
        return floatArrayOf(px + (targetX - px) * alpha, py + (targetY - py) * alpha)
    }

    /**
     * Rust 2D layer transform keyframe tween evaluator.
     * `kfsFlat` stride-12: `[frameIndex, x, y, scaleX, scaleY, rotZ, opacity, easingId, p1x, p1y, p2x, p2y]`.
     * Returns `[x, y, scaleX, scaleY, rotZ, opacity, valid_flag]` or null when empty.
     */
    fun evalLayer2DTween(
        kfsFlat: FloatArray,
        tickFloat: Float,
        autoInterp: Boolean = true
    ): FloatArray? {
        val n = kfsFlat.size / 12
        if (n <= 0) return null
        if (isNativeAvailable()) {
            try {
                val res = nativeEvalLayer2DTween(kfsFlat, tickFloat, autoInterp)
                if (res != null && res.size >= 7 && res[6] > 0.5f) return res
            } catch (_: Throwable) {
            }
        }
        val tf = cleanFloat(tickFloat, 0f)
        var firstIdx = 0
        var lastIdx = 0
        for (i in 0 until n) {
            if (kfsFlat[i * 12] < kfsFlat[firstIdx * 12]) firstIdx = i
            if (kfsFlat[i * 12] > kfsFlat[lastIdx * 12]) lastIdx = i
        }
        if (tf <= kfsFlat[firstIdx * 12]) {
            val b = firstIdx * 12
            return floatArrayOf(kfsFlat[b + 1], kfsFlat[b + 2], kfsFlat[b + 3], kfsFlat[b + 4], kfsFlat[b + 5], kfsFlat[b + 6], 1f)
        }
        if (tf >= kfsFlat[lastIdx * 12]) {
            val b = lastIdx * 12
            return floatArrayOf(kfsFlat[b + 1], kfsFlat[b + 2], kfsFlat[b + 3], kfsFlat[b + 4], kfsFlat[b + 5], kfsFlat[b + 6], 1f)
        }
        var leftIdx = firstIdx
        var rightIdx = lastIdx
        for (i in 0 until n) {
            val f = kfsFlat[i * 12]
            if (f <= tf && f >= kfsFlat[leftIdx * 12]) leftIdx = i
            if (f >= tf && f <= kfsFlat[rightIdx * 12]) rightIdx = i
        }
        val lb = leftIdx * 12
        val rb = rightIdx * 12
        val lf = kfsFlat[lb]
        val rf = kfsFlat[rb]
        if (leftIdx == rightIdx || kotlin.math.abs(rf - lf) < 1e-4f) {
            return floatArrayOf(kfsFlat[lb + 1], kfsFlat[lb + 2], kfsFlat[lb + 3], kfsFlat[lb + 4], kfsFlat[lb + 5], kfsFlat[lb + 6], 1f)
        }
        val easing = kotlin.math.round(kfsFlat[lb + 7]).toInt()
        if (!autoInterp || easing == 4) {
            return floatArrayOf(kfsFlat[lb + 1], kfsFlat[lb + 2], kfsFlat[lb + 3], kfsFlat[lb + 4], kfsFlat[lb + 5], kfsFlat[lb + 6], 1f)
        }
        val u = ((tf - lf) / (rf - lf)).coerceIn(0f, 1f)
        val t = when (easing) {
            1 -> u * u
            2 -> 1f - (1f - u) * (1f - u)
            3 -> u * u * (3f - 2f * u)
            5 -> {
                var lo = 0f
                var hi = 1f
                var mid = u
                val p1x = kfsFlat[lb + 8].coerceIn(0f, 1f)
                val p1y = kfsFlat[lb + 9]
                val p2x = kfsFlat[lb + 10].coerceIn(0f, 1f)
                val p2y = kfsFlat[lb + 11]
                repeat(10) {
                    mid = 0.5f * (lo + hi)
                    val mu = 1f - mid
                    val bx = 3f * mu * mu * mid * p1x + 3f * mu * mid * mid * p2x + mid * mid * mid
                    if (bx < u) lo = mid else hi = mid
                }
                val mu = 1f - mid
                (3f * mu * mu * mid * p1y + 3f * mu * mid * mid * p2y + mid * mid * mid).coerceIn(-0.25f, 1.25f)
            }
            else -> u
        }
        fun lerp(a: Float, b: Float) = a + (b - a) * t
        return floatArrayOf(
            lerp(kfsFlat[lb + 1], kfsFlat[rb + 1]),
            lerp(kfsFlat[lb + 2], kfsFlat[rb + 2]),
            lerp(kfsFlat[lb + 3], kfsFlat[rb + 3]),
            lerp(kfsFlat[lb + 4], kfsFlat[rb + 4]),
            lerp(kfsFlat[lb + 5], kfsFlat[rb + 5]),
            lerp(kfsFlat[lb + 6], kfsFlat[rb + 6]).coerceIn(0f, 1f),
            1f
        )
    }

    /**
     * Rust procedural screentone & hatching generator (`patternKind`: 0=DOTS, 1=LINES, 2=HALFTONE_GRADIENT, 3=CROSS_HATCH).
     */
    fun generateScreentonePatternArgb(
        outArgb: IntArray,
        width: Int,
        height: Int,
        patternKind: Int,
        density: Float,
        angleDeg: Float,
        spacingPx: Float,
        intensity: Float,
        inkArgb: Int,
        oneBit: Boolean
    ): Boolean {
        val total = width * height
        if (width <= 0 || height <= 0 || outArgb.size < total) return false
        if (isNativeAvailable()) {
            try {
                if (nativeGenerateScreentonePatternArgb(
                        outArgb, width, height, patternKind, density, angleDeg, spacingPx, intensity, inkArgb, oneBit
                    )
                ) return true
            } catch (_: Throwable) {
            }
        }
        val rad = Math.toRadians(angleDeg.toDouble())
        val cosA = kotlin.math.cos(rad).toFloat()
        val sinA = kotlin.math.sin(rad).toFloat()
        val spacing = spacingPx.coerceIn(3f, 48f)
        val dens = density.coerceIn(0.05f, 0.95f)
        val inten = intensity.coerceIn(0.05f, 1f)
        val inkRgb = inkArgb and 0x00FFFFFF
        val inkA = (((inkArgb ushr 24) and 0xFF) / 255f).coerceAtLeast(0.01f)

        fun fract(v: Float): Float {
            val f = v - kotlin.math.floor(v.toDouble()).toFloat()
            return if (f < 0f) f + 1f else f
        }

        for (y in 0 until height) {
            val fy = y + 0.5f
            val row = y * width
            for (x in 0 until width) {
                val fx = x + 0.5f
                val rx = fx * cosA + fy * sinA
                val ry = -fx * sinA + fy * cosA
                var cov = when (patternKind) {
                    1 -> {
                        val dist = kotlin.math.abs(fract(ry / spacing) - 0.5f) * spacing
                        val halfW = (spacing * 0.42f * dens).coerceAtLeast(0.45f)
                        if (oneBit) { if (dist <= halfW) 1f else 0f } else (halfW + 0.75f - dist).coerceIn(0f, 1f)
                    }
                    2 -> {
                        val gradT = (1f - (fy / height.coerceAtLeast(1))).coerceIn(0.08f, 1f)
                        val ux = fract(rx / spacing) - 0.5f
                        val uy = fract(ry / spacing) - 0.5f
                        val d = kotlin.math.hypot(ux, uy) * spacing
                        val radius = (spacing * 0.48f * dens * gradT).coerceAtLeast(0.35f)
                        if (oneBit) { if (d <= radius) 1f else 0f } else (radius + 0.75f - d).coerceIn(0f, 1f)
                    }
                    3 -> {
                        val d1 = kotlin.math.abs(fract(ry / spacing) - 0.5f) * spacing
                        val d2 = kotlin.math.abs(fract(rx / spacing) - 0.5f) * spacing
                        val halfW = (spacing * 0.28f * dens).coerceAtLeast(0.4f)
                        val d = kotlin.math.min(d1, d2)
                        if (oneBit) { if (d <= halfW) 1f else 0f } else (halfW + 0.75f - d).coerceIn(0f, 1f)
                    }
                    else -> {
                        val ux = fract(rx / spacing) - 0.5f
                        val uy = fract(ry / spacing) - 0.5f
                        val d = kotlin.math.hypot(ux, uy) * spacing
                        val radius = (spacing * 0.46f * dens).coerceAtLeast(0.4f)
                        if (oneBit) { if (d <= radius) 1f else 0f } else (radius + 0.75f - d).coerceIn(0f, 1f)
                    }
                }
                cov *= inten * inkA
                val aU8 = if (oneBit) {
                    if (cov >= 0.45f) 255 else 0
                } else {
                    kotlin.math.round(cov * 255f).toInt().coerceIn(0, 255)
                }
                outArgb[row + x] = if (aU8 == 0) 0 else (aU8 shl 24) or inkRgb
            }
        }
        return true
    }

    /**
     * Rust parametric speed lines & focus lines generator returning flat quads `[x0,y0, x1,y1, x2,y2, x3,y3, ...]`.
     */
    fun generateSpeedOrFocusLines(
        isRadial: Boolean,
        cx: Float,
        cy: Float,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        innerR: Float,
        outerR: Float,
        count: Int,
        thickness: Float,
        intensity: Float,
        seed: Int
    ): FloatArray {
        if (isNativeAvailable()) {
            try {
                val res = nativeGenerateSpeedOrFocusLines(
                    isRadial, cx, cy, x0, y0, x1, y1, innerR, outerR, count, thickness, intensity, seed
                )
                if (res != null && res.isNotEmpty()) return res
            } catch (_: Throwable) {
            }
        }
        val n = count.coerceIn(4, 240)
        val thick = thickness.coerceIn(0.5f, 24f)
        val inten = intensity.coerceIn(0.1f, 1f)
        var rng = (seed * 1664525) + 1013904223
        fun nextRand(): Float {
            rng = rng * 1664525 + 1013904223
            return ((rng ushr 8) and 0xFFFFFF).toFloat() / 16777216f
        }
        val out = FloatArray(n * 8)
        var idx = 0
        if (isRadial) {
            val ir = innerR.coerceAtLeast(8f)
            val or = outerR.coerceAtLeast(ir + 16f)
            val tau = (Math.PI * 2.0).toFloat()
            for (i in 0 until n) {
                val jitter = (nextRand() - 0.5f) * (tau / n) * 0.65f
                val theta = (i.toFloat() / n) * tau + jitter
                val rIn = ir * (0.85f + nextRand() * 0.38f * (1.2f - inten * 0.5f))
                val halfBase = thick * (0.35f + nextRand() * 0.9f * inten)
                val halfTip = (thick * 0.08f).coerceAtLeast(0.25f)
                val cosT = kotlin.math.cos(theta)
                val sinT = kotlin.math.sin(theta)
                val nx = -sinT
                val ny = cosT
                out[idx++] = cx + cosT * or - nx * halfBase
                out[idx++] = cy + sinT * or - ny * halfBase
                out[idx++] = cx + cosT * or + nx * halfBase
                out[idx++] = cy + sinT * or + ny * halfBase
                out[idx++] = cx + cosT * rIn + nx * halfTip
                out[idx++] = cy + sinT * rIn + ny * halfTip
                out[idx++] = cx + cosT * rIn - nx * halfTip
                out[idx++] = cy + sinT * rIn - ny * halfTip
            }
        } else {
            val dx = x1 - x0
            val dy = y1 - y0
            val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
            val ux = dx / len
            val uy = dy / len
            val nx = -uy
            val ny = ux
            val span = len * 0.85f
            val midX = (x0 + x1) * 0.5f
            val midY = (y0 + y1) * 0.5f
            for (i in 0 until n) {
                val t = (i.toFloat() / (n - 1).coerceAtLeast(1)) - 0.5f
                val offset = t * span + (nextRand() - 0.5f) * 6f
                val startShift = (nextRand() - 0.5f) * len * 0.25f
                val segLen = len * (0.45f + nextRand() * 0.55f * inten)
                val hw = thick * (0.35f + nextRand() * 0.75f)
                val sx = midX + nx * offset - ux * (segLen * 0.5f - startShift)
                val sy = midY + ny * offset - uy * (segLen * 0.5f - startShift)
                val ex = sx + ux * segLen
                val ey = sy + uy * segLen
                out[idx++] = sx - nx * hw; out[idx++] = sy - ny * hw
                out[idx++] = sx + nx * hw; out[idx++] = sy + ny * hw
                out[idx++] = ex + nx * (hw * 0.25f); out[idx++] = ey + ny * (hw * 0.25f)
                out[idx++] = ex - nx * (hw * 0.25f); out[idx++] = ey - ny * (hw * 0.25f)
            }
        }
        return out
    }

    /**
     * Rust Sutherland-Hodgman polygon slicer for Koma panels with automatic gutter gap.
     */
    fun splitKomaPanelPolygon(
        polyXy: FloatArray,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        gutterNorm: Float
    ): FloatArray? {
        if (polyXy.size < 6) return null
        if (isNativeAvailable()) {
            try {
                val res = nativeSplitKomaPanelPolygon(polyXy, x1, y1, x2, y2, gutterNorm)
                if (res != null && res.isNotEmpty()) return res
            } catch (_: Throwable) {
            }
        }
        val dx = x2 - x1
        val dy = y2 - y1
        val len = kotlin.math.hypot(dx, dy)
        if (len < 1e-4f) return null
        val nx = -dy / len
        val ny = dx / len
        val halfGap = gutterNorm.coerceIn(0f, 0.12f) * 0.5f

        fun clip(pts: List<FloatArray>, ax: Float, ay: Float, bx: Float, by: Float, keepLeft: Boolean): List<FloatArray> {
            if (pts.isEmpty()) return emptyList()
            val cdx = bx - ax
            val cdy = by - ay
            fun side(px: Float, py: Float): Float {
                val cross = cdx * (py - ay) - cdy * (px - ax)
                return if (keepLeft) cross else -cross
            }
            val out = ArrayList<FloatArray>(pts.size + 2)
            var prev = pts.last()
            var prevS = side(prev[0], prev[1])
            for (curr in pts) {
                val currS = side(curr[0], curr[1])
                if (currS >= 0f) {
                    if (prevS < 0f) {
                        val denom = prevS - currS
                        val t = (if (kotlin.math.abs(denom) > 1e-6f) prevS / denom else 0.5f).coerceIn(0f, 1f)
                        out.add(floatArrayOf(prev[0] + (curr[0] - prev[0]) * t, prev[1] + (curr[1] - prev[1]) * t))
                    }
                    out.add(curr)
                } else if (prevS >= 0f) {
                    val denom = prevS - currS
                    val t = (if (kotlin.math.abs(denom) > 1e-6f) prevS / denom else 0.5f).coerceIn(0f, 1f)
                    out.add(floatArrayOf(prev[0] + (curr[0] - prev[0]) * t, prev[1] + (curr[1] - prev[1]) * t))
                }
                prev = curr
                prevS = currS
            }
            return out
        }

        val poly = ArrayList<FloatArray>(polyXy.size / 2)
        var i = 0
        while (i + 1 < polyXy.size) {
            poly.add(floatArrayOf(polyXy[i], polyXy[i + 1]))
            i += 2
        }
        val polyA = clip(poly, x1 + nx * halfGap, y1 + ny * halfGap, x2 + nx * halfGap, y2 + ny * halfGap, true)
        val polyB = clip(poly, x1 - nx * halfGap, y1 - ny * halfGap, x2 - nx * halfGap, y2 - ny * halfGap, false)
        if (polyA.size < 3 || polyB.size < 3) return null

        val out = FloatArray(2 + (polyA.size + polyB.size) * 2)
        var k = 0
        out[k++] = polyA.size.toFloat()
        for (p in polyA) {
            out[k++] = p[0]
            out[k++] = p[1]
        }
        out[k++] = polyB.size.toFloat()
        for (p in polyB) {
            out[k++] = p[0]
            out[k++] = p[1]
        }
        return out
    }

    fun configureContinuousCanvasJson(
        requestedZoom: Float,
        minZoom: Float = 0.05f,
        maxZoom: Float = 50.0f,
        anisotropy: Float = 8.0f,
        maxMipLevels: Int = 6
    ): String {
        if (isNativeAvailable()) {
            try {
                val res = nativeConfigureContinuousCanvasJson(
                    minZoom, maxZoom, anisotropy, requestedZoom, maxMipLevels
                )
                if (!res.isNullOrBlank()) return res
            } catch (_: Throwable) {
            }
        }
        val clamped = requestedZoom.coerceIn(minZoom, maxZoom)
        val mip = selectContinuousMipLevel(clamped, maxMipLevels)
        return """{"zoom_clamped":$clamped,"min_zoom":$minZoom,"max_zoom":$maxZoom,"mip_level":$mip,"gl_min_filter":9987,"gl_mag_filter":9729,"anisotropy":$anisotropy,"uses_chunks":false,"live_stroke_gpu_overlay":true,"atomic_dirty_rect_commit":true}"""
    }

    fun selectContinuousMipLevel(screenPxPerProjPx: Float, maxLevels: Int = 6): Int {
        if (isNativeAvailable()) {
            try {
                return nativeSelectContinuousMipLevel(screenPxPerProjPx, maxLevels)
            } catch (_: Throwable) {
            }
        }
        val levels = maxLevels.coerceIn(1, 12)
        if (!screenPxPerProjPx.isFinite() || screenPxPerProjPx >= 1.0f) return 0
        val lod = kotlin.math.floor(-kotlin.math.ln(screenPxPerProjPx.coerceAtLeast(0.01f).toDouble()) / kotlin.math.ln(2.0)).toInt()
        return lod.coerceIn(0, levels - 1)
    }

    fun commitStrokeDirtyRectArgb(
        layerDstArgb: IntArray,
        dstW: Int,
        dstH: Int,
        patchArgb: IntArray,
        patchX: Int,
        patchY: Int,
        patchW: Int,
        patchH: Int,
        opacity: Float = 1.0f
    ): IntArray {
        if (isNativeAvailable()) {
            try {
                val res = nativeCommitStrokeDirtyRectArgb(
                    layerDstArgb, dstW, dstH, patchArgb, patchX, patchY, patchW, patchH, opacity
                )
                if (res != null && res.size >= 5) return res
            } catch (_: Throwable) {
            }
        }
        val x0 = patchX.coerceAtLeast(0)
        val y0 = patchY.coerceAtLeast(0)
        val x1 = (patchX + patchW).coerceAtMost(dstW)
        val y1 = (patchY + patchH).coerceAtMost(dstH)
        if (x1 <= x0 || y1 <= y0) return intArrayOf(0, 0, -1, -1, 0)
        val op = opacity.coerceIn(0f, 1f)
        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = -1
        var maxY = -1
        for (dy in y0 until y1) {
            val sy = dy - patchY
            for (dx in x0 until x1) {
                val sx = dx - patchX
                val spx = patchArgb[sy * patchW + sx]
                val saRaw = (spx ushr 24) and 0xFF
                if (saRaw == 0) continue
                val sa = (saRaw / 255f) * op
                if (sa <= 0.001f) continue
                val dIdx = dy * dstW + dx
                val dpx = layerDstArgb[dIdx]
                val da = ((dpx ushr 24) and 0xFF) / 255f
                val outA = (sa + da * (1f - sa)).coerceIn(0f, 1f)
                if (outA <= 0.0005f) {
                    layerDstArgb[dIdx] = 0
                } else {
                    val invOut = 1f / outA
                    val sr = ((spx ushr 16) and 0xFF).toFloat()
                    val sg = ((spx ushr 8) and 0xFF).toFloat()
                    val sb = (spx and 0xFF).toFloat()
                    val dr = ((dpx ushr 16) and 0xFF).toFloat()
                    val dg = ((dpx ushr 8) and 0xFF).toFloat()
                    val db = (dpx and 0xFF).toFloat()
                    val oneMinus = 1f - sa
                    val or = ((sr * sa + dr * da * oneMinus) * invOut).toInt().coerceIn(0, 255)
                    val og = ((sg * sa + dg * da * oneMinus) * invOut).toInt().coerceIn(0, 255)
                    val ob = ((sb * sa + db * da * oneMinus) * invOut).toInt().coerceIn(0, 255)
                    val oa = (outA * 255f).toInt().coerceIn(0, 255)
                    layerDstArgb[dIdx] = (oa shl 24) or (or shl 16) or (og shl 8) or ob
                }
                if (dx < minX) minX = dx
                if (dy < minY) minY = dy
                if (dx > maxX) maxX = dx
                if (dy > maxY) maxY = dy
            }
        }
        return if (maxX < minX || maxY < minY) intArrayOf(0, 0, -1, -1, 0)
        else intArrayOf(minX, minY, maxX, maxY, 1)
    }

    // ------------------------------------------------------------------------
    // DESKTOP WORKSPACE STUDIO ENGINE (Rust JNI + identical Kotlin fallback)
    // ------------------------------------------------------------------------

    fun computeCspStrokeWaveform(
        brushSize: Float,
        hardness: Float,
        stabilization: Int,
        antiAliasLevel: Int,
        taperStrength: Float = 0.75f,
        aspectRatio: Float = 1.0f,
        samples: Int = 36
    ): FloatArray {
        val n = samples.coerceIn(8, 96)
        if (isNativeAvailable()) {
            try {
                val res = nativeComputeCspStrokeWaveform(
                    brushSize, hardness, stabilization, antiAliasLevel, taperStrength, aspectRatio, n
                )
                if (res != null && res.size >= n * 3) return res
            } catch (_: Throwable) {
            }
        }
        val safeSize = if (brushSize.isFinite()) brushSize.coerceIn(1f, 200f) else 7f
        val safeHard = if (hardness.isFinite()) hardness.coerceIn(0.05f, 1f) else 0.9f
        val safeTaper = if (taperStrength.isFinite()) taperStrength.coerceIn(0f, 1f) else 0.75f
        val safeAspect = if (aspectRatio.isFinite()) aspectRatio.coerceIn(0.25f, 1f) else 1f
        val stab = stabilization.coerceIn(0, 100) / 100f
        val aaSoft = antiAliasLevel.coerceIn(0, 3) * 0.03f
        val baseAmp = 0.24f * (1f - 0.12f * stab)
        val baseHalfW = ((kotlin.math.sqrt(safeSize) / 14f) * 0.30f * safeAspect).coerceIn(0.04f, 0.34f)
        val out = FloatArray(n * 3)
        for (i in 0 until n) {
            val t = i.toFloat() / (n - 1).coerceAtLeast(1)
            val x = 0.06f + t * 0.88f
            val sCurve = sin((t * Math.PI * 2.0)).toFloat() * baseAmp
            val jitter = if (stab < 0.35f) sin((t * 37.0)).toFloat() * 0.035f * (1f - stab / 0.35f) else 0f
            val y = (0.50f - sCurve + jitter).coerceIn(0.12f, 0.88f)
            val env = sin((t * Math.PI)).toFloat().coerceAtLeast(0f).let {
                Math.pow(it.toDouble(), (0.45f + safeTaper * 1.15f).toDouble()).toFloat()
            }
            val softBoost = 1f + (1f - safeHard) * 0.15f + aaSoft
            val hw = (baseHalfW * env * softBoost).coerceIn(0.01f, 0.40f)
            out[i * 3] = x
            out[i * 3 + 1] = y
            out[i * 3 + 2] = hw
        }
        return out
    }

    fun stabilizeAndCorrectStrokeXYP(
        rawXyp: FloatArray,
        stabilization: Int,
        postCorrection: Int,
        antiAliasLevel: Int
    ): FloatArray {
        if (rawXyp.size < 6) return rawXyp
        if (isNativeAvailable()) {
            try {
                val res = nativeStabilizeAndCorrectStrokeXYP(rawXyp, stabilization, postCorrection, antiAliasLevel)
                if (res != null && res.size >= 6) return res
            } catch (_: Throwable) {
            }
        }
        val stab = stabilization.coerceIn(0, 100) / 100f
        val corr = postCorrection.coerceIn(0, 10) / 10f
        val aa = antiAliasLevel.coerceIn(0, 3)
        val count = rawXyp.size / 3
        val pts = ArrayList<FloatArray>(count)
        for (i in 0 until count) {
            val x = rawXyp[i * 3]
            val y = rawXyp[i * 3 + 1]
            val p = rawXyp[i * 3 + 2]
            if (x.isFinite() && y.isFinite() && p.isFinite()) {
                pts.add(floatArrayOf(x, y, p.coerceIn(0.02f, 1f)))
            }
        }
        if (pts.size < 2) return rawXyp
        if (stab > 0.01f) {
            val passes = 1 + kotlin.math.round(stab * 3f).toInt()
            val weight = (0.18f + stab * 0.56f).coerceIn(0f, 0.78f)
            repeat(passes) {
                val prev = pts.map { it.copyOf() }
                for (i in 1 until prev.size - 1) {
                    val a = prev[i - 1]; val b = prev[i]; val c = prev[i + 1]
                    pts[i][0] = b[0] + ((a[0] + 2f * b[0] + c[0]) * 0.25f - b[0]) * weight
                    pts[i][1] = b[1] + ((a[1] + 2f * b[1] + c[1]) * 0.25f - b[1]) * weight
                    pts[i][2] = (b[2] + ((a[2] + 2f * b[2] + c[2]) * 0.25f - b[2]) * (weight * 0.7f)).coerceIn(0.02f, 1f)
                }
            }
        }
        if (corr > 0.01f && pts.size >= 4) {
            val blend = (corr * 0.55f).coerceIn(0f, 0.6f)
            val prev = pts.map { it.copyOf() }
            for (i in 1 until prev.size - 1) {
                val dx = prev[i + 1][0] - prev[i - 1][0]
                val dy = prev[i + 1][1] - prev[i - 1][1]
                val segLen = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1e-4f)
                val mx = (prev[i - 1][0] + prev[i + 1][0]) * 0.5f
                val my = (prev[i - 1][1] + prev[i + 1][1]) * 0.5f
                val dev = kotlin.math.sqrt((prev[i][0] - mx) * (prev[i][0] - mx) + (prev[i][1] - my) * (prev[i][1] - my))
                val lf = if (dev / segLen < 0.35f) blend else blend * 0.35f
                pts[i][0] = prev[i][0] + (mx - prev[i][0]) * lf
                pts[i][1] = prev[i][1] + (my - prev[i][1]) * lf
            }
        }
        if (aa == 0) {
            for (p in pts) {
                p[2] = (kotlin.math.round(p[2] * 4f).coerceAtLeast(1f)) / 4f
            }
        }
        val out = FloatArray(pts.size * 3)
        for (i in pts.indices) {
            out[i * 3] = pts[i][0]
            out[i * 3 + 1] = pts[i][1]
            out[i * 3 + 2] = pts[i][2]
        }
        return out
    }

    fun hsvToArgb(hueDeg: Float, sat: Float, value: Float, alpha: Int = 255): Int {
        if (isNativeAvailable()) {
            try {
                return nativeHsvToArgb(hueDeg, sat, value, alpha)
            } catch (_: Throwable) {
            }
        }
        val h = if (hueDeg.isFinite()) ((hueDeg % 360f) + 360f) % 360f else 0f
        val s = if (sat.isFinite()) sat.coerceIn(0f, 1f) else 0f
        val v = if (value.isFinite()) value.coerceIn(0f, 1f) else 0f
        val c = v * s
        val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (r1, g1, b1) = when ((h / 60f).toInt()) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val a = alpha.coerceIn(0, 255)
        val r = kotlin.math.round((r1 + m) * 255f).toInt().coerceIn(0, 255)
        val g = kotlin.math.round((g1 + m) * 255f).toInt().coerceIn(0, 255)
        val b = kotlin.math.round((b1 + m) * 255f).toInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun argbToHsv(argb: Int): FloatArray {
        if (isNativeAvailable()) {
            try {
                val res = nativeArgbToHsv(argb)
                if (res != null && res.size >= 3) return res
            } catch (_: Throwable) {
            }
        }
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val maxC = maxOf(r, g, b)
        val minC = minOf(r, g, b)
        val delta = maxC - minC
        val h = when {
            delta <= 1e-5f -> 0f
            kotlin.math.abs(maxC - r) <= 1e-5f -> 60f * ((((g - b) / delta) % 6f + 6f) % 6f)
            kotlin.math.abs(maxC - g) <= 1e-5f -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        val s = if (maxC <= 1e-5f) 0f else (delta / maxC).coerceIn(0f, 1f)
        return floatArrayOf(((h % 360f) + 360f) % 360f, s, maxC.coerceIn(0f, 1f))
    }

    fun computeNavigatorViewportRect(
        zoom: Float,
        panX: Float,
        panY: Float,
        projectW: Float,
        projectH: Float
    ): FloatArray {
        if (isNativeAvailable()) {
            try {
                val res = nativeComputeNavigatorViewportRect(zoom, panX, panY, projectW, projectH)
                if (res != null && res.size >= 4) return res
            } catch (_: Throwable) {
            }
        }
        val z = if (zoom.isFinite()) zoom.coerceIn(0.1f, 32f) else 1f
        val pw = projectW.coerceAtLeast(1f)
        val ph = projectH.coerceAtLeast(1f)
        val hw = (0.5f / z).coerceIn(0.03f, 0.5f)
        val hh = (0.5f / z).coerceIn(0.03f, 0.5f)
        val px = if (panX.isFinite()) panX else 0f
        val py = if (panY.isFinite()) panY else 0f
        val cx = (0.5f - px / (pw * z)).coerceIn(hw, 1f - hw)
        val cy = (0.5f - py / (ph * z)).coerceIn(hh, 1f - hh)
        return floatArrayOf(
            (cx - hw).coerceIn(0f, 1f),
            (cy - hh).coerceIn(0f, 1f),
            (cx + hw).coerceIn(0f, 1f),
            (cy + hh).coerceIn(0f, 1f)
        )
    }

    fun evalBlendModeArgb(dstArgb: Int, srcArgb: Int, modeId: Int, opacity: Float = 1f): Int {
        if (isNativeAvailable()) {
            try {
                return nativeEvalBlendModeArgb(dstArgb, srcArgb, modeId, opacity)
            } catch (_: Throwable) {
            }
        }
        val op = if (opacity.isFinite()) opacity.coerceIn(0f, 1f) else 1f
        val sa = (((srcArgb ushr 24) and 0xFF) / 255f) * op
        if (sa <= 1e-4f) return dstArgb
        val da = ((dstArgb ushr 24) and 0xFF) / 255f
        val sr = ((srcArgb ushr 16) and 0xFF) / 255f
        val sg = ((srcArgb ushr 8) and 0xFF) / 255f
        val sb = (srcArgb and 0xFF) / 255f
        val dr = ((dstArgb ushr 16) and 0xFF) / 255f
        val dg = ((dstArgb ushr 8) and 0xFF) / 255f
        val db = (dstArgb and 0xFF) / 255f
        fun ch(d: Float, s: Float): Float = when (modeId) {
            1 -> d * s
            2 -> 1f - (1f - d) * (1f - s)
            3 -> if (d < 0.5f) 2f * d * s else 1f - 2f * (1f - d) * (1f - s)
            4 -> (d + s).coerceAtMost(1f)
            5 -> minOf(d, s)
            6 -> maxOf(d, s)
            else -> s
        }
        val outA = (sa + da * (1f - sa)).coerceIn(0f, 1f)
        if (outA <= 1e-4f) return 0
        val inv = 1f / outA
        fun mix(d: Float, b: Float): Int = kotlin.math.round((b * sa + d * da * (1f - sa)) * inv * 255f).toInt().coerceIn(0, 255)
        val oa = kotlin.math.round(outA * 255f).toInt().coerceIn(0, 255)
        return (oa shl 24) or (mix(dr, ch(dr, sr)) shl 16) or (mix(dg, ch(dg, sg)) shl 8) or mix(db, ch(db, sb))
    }

    // --- Rust DockManager & Per-Mode Engines (with identical Kotlin fallback mirrors) ---

    fun defaultDockLayoutJson(profileId: String, viewportWDp: Float, viewportHDp: Float): String {
        if (isNativeAvailable()) {
            try {
                nativeDefaultDockLayoutJson(profileId, viewportWDp, viewportHDp)
                    ?.takeIf { it.isNotBlank() && it != "{}" }
                    ?.let { return it }
            } catch (_: Throwable) {}
        }
        return clampDockLayoutFallbackJson(buildFactoryDockJson(profileId), profileId, viewportWDp, viewportHDp)
    }

    fun dispatchDockActionJson(
        profileId: String,
        currentJson: String,
        action: String,
        panelId: String,
        regionId: String,
        deltaA: Float,
        deltaB: Float,
        viewportWDp: Float,
        viewportHDp: Float
    ): String {
        if (isNativeAvailable()) {
            try {
                nativeDispatchDockActionJson(
                    profileId, currentJson, action, panelId, regionId,
                    deltaA, deltaB, viewportWDp, viewportHDp
                )?.takeIf { it.isNotBlank() && it != "{}" }?.let { return it }
            } catch (_: Throwable) {}
        }
        return dispatchDockActionFallbackJson(
            profileId, currentJson, action, panelId, regionId,
            deltaA, deltaB, viewportWDp, viewportHDp
        )
    }

    private val workspaceSessionLock = Any()
    private val activeToolsFallback = HashMap<String, String>(8)

    data class CanonicalToolEntry(
        val id: String,
        val label: String,
        val baseTool: String,
        val category: String
    )

    private fun normProfileKey(profileRaw: String): String = when (profileRaw.trim().uppercase()) {
        "TONY_MODE", "TONY" -> "TONY_MODE"
        "CLIP_MODE", "CLIP" -> "CLIP_MODE"
        "CLIP_NEO", "CLIP_NEX", "NEO" -> "CLIP_NEO"
        "FLAX_NEO", "FLAX" -> "FLAX_NEO"
        else -> "KODANIMA_MOD"
    }

    fun getToolCatalog(profileId: String): List<CanonicalToolEntry> = when (normProfileKey(profileId)) {
        "TONY_MODE" -> listOf(
            CanonicalToolEntry("select", "Select", "SELECTION_ARROW", "select"),
            CanonicalToolEntry("transform", "Transform", "SELECTION_ARROW", "rig"),
            CanonicalToolEntry("contour", "Contour Editor", "BEZIER_PEN", "vector"),
            CanonicalToolEntry("text", "Text", "TEXT", "text"),
            CanonicalToolEntry("brush", "Brush", "BRUSH", "draw"),
            CanonicalToolEntry("pencil", "Pencil", "PENCIL", "draw"),
            CanonicalToolEntry("paint", "Paint", "BUCKET", "fill"),
            CanonicalToolEntry("eraser", "Eraser", "ERASER", "erase"),
            CanonicalToolEntry("cutter", "Cutter", "LASSO", "select"),
            CanonicalToolEntry("dropper", "Dropper", "EYEDROPPER", "color"),
            CanonicalToolEntry("deform", "Deform", "RIG_BONES", "rig")
        )
        "CLIP_MODE" -> listOf(
            CanonicalToolEntry("operation", "Operation", "SELECTION_ARROW", "select"),
            CanonicalToolEntry("lasso", "Selection Area", "LASSO", "select"),
            CanonicalToolEntry("wand", "Auto Select", "MAGIC_WAND", "select"),
            CanonicalToolEntry("eyedropper", "Eyedropper", "EYEDROPPER", "color"),
            CanonicalToolEntry("pen", "Pen", "PEN", "draw"),
            CanonicalToolEntry("pencil", "Pencil", "PENCIL", "draw"),
            CanonicalToolEntry("brush", "Brush", "BRUSH", "draw"),
            CanonicalToolEntry("eraser", "Eraser", "ERASER", "erase"),
            CanonicalToolEntry("fill", "Fill", "BUCKET", "fill"),
            CanonicalToolEntry("figure", "Figure", "LINE", "vector"),
            CanonicalToolEntry("bezier", "Curve", "BEZIER_PEN", "vector"),
            CanonicalToolEntry("mesh", "Mesh / Rig", "RIG_BONES", "rig"),
            CanonicalToolEntry("text", "Text", "TEXT", "text")
        )
        "CLIP_NEO" -> listOf(
            CanonicalToolEntry("brush", "Pincel", "BRUSH", "draw"),
            CanonicalToolEntry("eraser", "Borracha", "ERASER", "erase"),
            CanonicalToolEntry("lasso", "Laço", "LASSO", "select"),
            CanonicalToolEntry("bucket", "Balde", "BUCKET", "fill"),
            CanonicalToolEntry("text", "Texto", "TEXT", "text")
        )
        "FLAX_NEO" -> listOf(
            CanonicalToolEntry("selection", "Selection (V)", "SELECTION_ARROW", "select"),
            CanonicalToolEntry("subselection", "Subselection (A)", "BEZIER_PEN", "vector"),
            CanonicalToolEntry("lasso", "Lasso (L)", "LASSO", "select"),
            CanonicalToolEntry("free_transform", "Free Transform (Q)", "SELECTION_ARROW", "transform"),
            CanonicalToolEntry("pen", "Pen (P)", "PEN", "vector"),
            CanonicalToolEntry("brush", "Brush (B)", "BRUSH", "draw"),
            CanonicalToolEntry("rectangle", "Rectangle (R)", "RECTANGLE", "shape"),
            CanonicalToolEntry("oval", "Oval (O)", "CIRCLE", "shape"),
            CanonicalToolEntry("paint_bucket", "Paint Bucket (K)", "BUCKET", "fill"),
            CanonicalToolEntry("eyedropper", "Eyedropper (I)", "EYEDROPPER", "color"),
            CanonicalToolEntry("eraser", "Eraser (E)", "ERASER", "erase"),
            CanonicalToolEntry("text", "Text (T)", "TEXT", "text"),
            CanonicalToolEntry("bone", "Bone (M)", "RIG_BONES", "rig"),
            CanonicalToolEntry("line", "Line (N)", "LINE", "shape")
        )
        else -> listOf(
            CanonicalToolEntry("pen", "Caneta", "PEN", "draw"),
            CanonicalToolEntry("brush", "Pincel", "BRUSH", "draw"),
            CanonicalToolEntry("pencil", "Lápis", "PENCIL", "draw"),
            CanonicalToolEntry("eraser", "Borracha", "ERASER", "erase"),
            CanonicalToolEntry("bucket", "Balde", "BUCKET", "fill"),
            CanonicalToolEntry("lasso", "Laço", "LASSO", "select"),
            CanonicalToolEntry("select", "Seleção", "SELECTION_ARROW", "select"),
            CanonicalToolEntry("text", "Texto", "TEXT", "text"),
            CanonicalToolEntry("eyedropper", "Conta-gotas", "EYEDROPPER", "color"),
            CanonicalToolEntry("rig", "Bones", "RIG_BONES", "rig")
        )
    }

    private fun defaultToolIdForProfile(profileId: String): String = when (normProfileKey(profileId)) {
        "TONY_MODE" -> "brush"
        "CLIP_MODE" -> "pen"
        "CLIP_NEO" -> "brush"
        "FLAX_NEO" -> "selection"
        else -> "pen"
    }

    fun resolveCanonicalTool(profileId: String, rawToolId: String): CanonicalToolEntry {
        val catalog = getToolCatalog(profileId)
        val needle = rawToolId.trim()
        if (needle.isNotEmpty()) {
            catalog.firstOrNull { it.id.equals(needle, ignoreCase = true) }?.let { return it }
            catalog.firstOrNull { it.baseTool.equals(needle, ignoreCase = true) }?.let { return it }
        }
        val defId = defaultToolIdForProfile(profileId)
        return catalog.firstOrNull { it.id == defId } ?: catalog.first()
    }

    fun switchWorkspaceProfileJson(
        profileId: String,
        savedJson: String,
        viewportWDp: Float,
        viewportHDp: Float
    ): String {
        if (isNativeAvailable()) {
            try {
                nativeSwitchWorkspaceProfileJson(profileId, savedJson, viewportWDp, viewportHDp)
                    ?.takeIf { it.isNotBlank() && it.contains("\"layout\"") }
                    ?.let { return it }
            } catch (_: Throwable) {}
        }
        val norm = normProfileKey(profileId)
        val (layoutJson, usedFallback) = validateOrFactoryDockJson(norm, savedJson, viewportWDp, viewportHDp)
        val canonical = synchronized(workspaceSessionLock) {
            val existing = activeToolsFallback[norm] ?: defaultToolIdForProfile(norm)
            resolveCanonicalTool(norm, existing).also { activeToolsFallback[norm] = it.id }
        }
        return org.json.JSONObject().apply {
            put("ok", true)
            put("profile", norm)
            put("active_tool_id", canonical.id)
            put("active_tool_base", canonical.baseTool)
            put("active_tool_label", canonical.label)
            put("used_fallback", usedFallback)
            put("layout", org.json.JSONObject(layoutJson))
            put("error", "")
        }.toString()
    }

    fun setActiveToolJson(profileId: String, rawToolId: String): String {
        if (isNativeAvailable()) {
            try {
                nativeSetActiveToolJson(profileId, rawToolId)
                    ?.takeIf { it.isNotBlank() && it.contains("\"id\"") }
                    ?.let { return it }
            } catch (_: Throwable) {}
        }
        val norm = normProfileKey(profileId)
        val canonical = synchronized(workspaceSessionLock) {
            resolveCanonicalTool(norm, rawToolId).also { activeToolsFallback[norm] = it.id }
        }
        return org.json.JSONObject().apply {
            put("ok", true)
            put("profile", norm)
            put("id", canonical.id)
            put("base_tool", canonical.baseTool)
            put("label", canonical.label)
            put("category", canonical.category)
        }.toString()
    }

    fun getActiveToolId(profileId: String): String {
        if (isNativeAvailable()) {
            try {
                nativeGetActiveToolId(profileId)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { return it }
            } catch (_: Throwable) {}
        }
        val norm = normProfileKey(profileId)
        val raw = synchronized(workspaceSessionLock) {
            activeToolsFallback[norm] ?: defaultToolIdForProfile(norm)
        }
        return resolveCanonicalTool(norm, raw).id
    }

    fun getToolCatalogJson(profileId: String): String {
        if (isNativeAvailable()) {
            try {
                nativeGetToolCatalogJson(profileId)
                    ?.takeIf { it.isNotBlank() && it != "[]" }
                    ?.let { return it }
            } catch (_: Throwable) {}
        }
        val arr = org.json.JSONArray()
        getToolCatalog(profileId).forEach { t ->
            arr.put(org.json.JSONObject().apply {
                put("id", t.id); put("label", t.label); put("base_tool", t.baseTool); put("category", t.category)
            })
        }
        return arr.toString()
    }

    fun resolveThemeTokens(
        bg: Long,
        panel: Long,
        accent: Long,
        text: Long,
        isLight: Boolean
    ): com.example.model.RustThemeTokens {
        if (isNativeAvailable()) {
            try {
                val res = nativeResolveThemeTokens(bg.toInt(), panel.toInt(), accent.toInt(), text.toInt(), isLight)
                if (res != null && res.size >= 16) {
                    return com.example.model.RustThemeTokens.fromIntArray(res)
                }
            } catch (_: Throwable) {}
        }
        return com.example.model.RustThemeTokens.fromIntArray(
            resolveThemeTokensFallback(bg.toInt(), panel.toInt(), accent.toInt(), text.toInt(), isLight)
        )
    }

    fun propagateLinkedSwatchArgb(strokeColors: IntArray, oldArgb: Int, newArgb: Int): IntArray {
        if (strokeColors.isEmpty()) return strokeColors
        if (isNativeAvailable()) {
            try {
                val res = nativePropagateLinkedSwatchArgb(strokeColors, oldArgb, newArgb)
                if (res != null && res.size == strokeColors.size) return res
            } catch (_: Throwable) {}
        }
        val oldRgb = oldArgb and 0x00FFFFFF
        val newRgb = newArgb and 0x00FFFFFF
        return IntArray(strokeColors.size) { i ->
            val c = strokeColors[i]
            if ((c and 0x00FFFFFF) == oldRgb) (c and -0x1000000) or newRgb else c
        }
    }

    fun evalScreentoneDotMask(x: Float, y: Float, frequencyLpi: Float, angleDeg: Float, density01: Float): Boolean {
        if (isNativeAvailable()) {
            try {
                return nativeEvalScreentoneDotMask(x, y, frequencyLpi, angleDeg, density01)
            } catch (_: Throwable) {}
        }
        if (!x.isFinite() || !y.isFinite()) return false
        val freq = if (frequencyLpi.isFinite()) frequencyLpi.coerceIn(10f, 120f) else 60f
        val rad = Math.toRadians((if (angleDeg.isFinite()) angleDeg else 45f).toDouble())
        val dens = if (density01.isFinite()) density01.coerceIn(0f, 1f) else 0.3f
        if (dens <= 0.001f) return false
        if (dens >= 0.999f) return true
        val cellPx = (300f / freq).coerceAtLeast(2.5f)
        val ca = cos(rad).toFloat(); val sa = sin(rad).toFloat()
        val rx = x * ca - y * sa
        val ry = x * sa + y * ca
        val lx = ((((rx / cellPx) % 1f) + 1f) % 1f) - 0.5f
        val ly = ((((ry / cellPx) % 1f) + 1f) % 1f) - 0.5f
        val dist = kotlin.math.sqrt(lx * lx + ly * ly)
        val radius = kotlin.math.sqrt((dens / Math.PI.toFloat())) * 0.72f
        return dist <= radius
    }

    fun closeGapLevelToPx(level: Int): Int {
        if (isNativeAvailable()) {
            try {
                return nativeCloseGapLevelToPx(level)
            } catch (_: Throwable) {}
        }
        return when (level.coerceIn(0, 5)) {
            0 -> 0; 1 -> 1; 2 -> 2; 3 -> 4; 4 -> 6; else -> 8
        }
    }

    fun applyFlaxColorEffectArgb(srcArgb: Int, effectMode: Int, amount01: Float, tintArgb: Int): Int {
        if (isNativeAvailable()) {
            try {
                return nativeApplyFlaxColorEffectArgb(srcArgb, effectMode, amount01, tintArgb)
            } catch (_: Throwable) {}
        }
        val amt = if (amount01.isFinite()) amount01.coerceIn(-1f, 1f) else 0f
        val sa = ((srcArgb ushr 24) and 0xFF) / 255f
        val sr = ((srcArgb ushr 16) and 0xFF) / 255f
        val sg = ((srcArgb ushr 8) and 0xFF) / 255f
        val sb = (srcArgb and 0xFF) / 255f
        val tr = ((tintArgb ushr 16) and 0xFF) / 255f
        val tg = ((tintArgb ushr 8) and 0xFF) / 255f
        val tb = (tintArgb and 0xFF) / 255f
        fun pack(a: Float, r: Float, g: Float, b: Float): Int =
            ((kotlin.math.round(a.coerceIn(0f, 1f) * 255f).toInt()) shl 24) or
                ((kotlin.math.round(r.coerceIn(0f, 1f) * 255f).toInt()) shl 16) or
                ((kotlin.math.round(g.coerceIn(0f, 1f) * 255f).toInt()) shl 8) or
                kotlin.math.round(b.coerceIn(0f, 1f) * 255f).toInt()
        return when (effectMode) {
            1 -> pack(sa * amt.coerceIn(0f, 1f), sr, sg, sb)
            2 -> { val k = amt.coerceIn(0f, 1f); pack(sa, sr + (tr - sr) * k, sg + (tg - sg) * k, sb + (tb - sb) * k) }
            3 -> if (amt >= 0f) pack(sa, sr + (1f - sr) * amt, sg + (1f - sg) * amt, sb + (1f - sb) * amt)
            else { val s = 1f + amt; pack(sa, sr * s, sg * s, sb * s) }
            4 -> { val k = (amt * 0.5f + 0.5f).coerceIn(0f, 1f); pack(sa * k, sr * 0.85f + tr * 0.15f, sg * 0.85f + tg * 0.15f, sb * 0.85f + tb * 0.15f) }
            else -> srcArgb
        }
    }

    fun evalFlaxTweenProgress(t01: Float, tweenMode: Int, easeNeg1To1: Float): Float {
        if (isNativeAvailable()) {
            try {
                return nativeEvalFlaxTweenProgress(t01, tweenMode, easeNeg1To1)
            } catch (_: Throwable) {}
        }
        val t = if (t01.isFinite()) t01.coerceIn(0f, 1f) else 0f
        val ease = if (easeNeg1To1.isFinite()) easeNeg1To1.coerceIn(-1f, 1f) else 0f
        return when (tweenMode) {
            0 -> if (t >= 0.999f) 1f else 0f
            1 -> if (kotlin.math.abs(ease) <= 1e-3f) t
            else if (ease > 0f) 1f - Math.pow((1f - t).toDouble(), (1f + ease * 1.5f).toDouble()).toFloat()
            else Math.pow(t.toDouble(), (1f + kotlin.math.abs(ease) * 1.5f).toDouble()).toFloat()
            2 -> t * t * (3f - 2f * t)
            3 -> if (t < 0.5f) 4f * t * t * t else 1f - Math.pow((-2f * t + 2f).toDouble(), 3.0).toFloat() * 0.5f
            else -> t
        }
    }

    private fun resolveThemeTokensFallback(bg: Int, panel: Int, accent: Int, text: Int, isLight: Boolean): IntArray {
        fun unpack(c: Int): FloatArray = floatArrayOf(
            ((c ushr 16) and 0xFF) / 255f,
            ((c ushr 8) and 0xFF) / 255f,
            (c and 0xFF) / 255f
        )
        fun pack(a: Int, r: Float, g: Float, b: Float): Int =
            ((a and 0xFF) shl 24) or
                (kotlin.math.round(r.coerceIn(0f, 1f) * 255f).toInt() shl 16) or
                (kotlin.math.round(g.coerceIn(0f, 1f) * 255f).toInt() shl 8) or
                kotlin.math.round(b.coerceIn(0f, 1f) * 255f).toInt()
        fun lerpC(a: Int, b: Int, t: Float): Int {
            val k = t.coerceIn(0f, 1f)
            val au = unpack(a); val bu = unpack(b)
            return pack(255, au[0] + (bu[0] - au[0]) * k, au[1] + (bu[1] - au[1]) * k, au[2] + (bu[2] - au[2]) * k)
        }
        fun lum(c: Int): Float { val u = unpack(c); return 0.2126f * u[0] + 0.7152f * u[1] + 0.0722f * u[2] }
        return if (isLight) {
            intArrayOf(
                bg, panel, lerpC(panel, 0xFF000000.toInt(), 0.06f), lerpC(panel, 0xFF000000.toInt(), 0.12f),
                lerpC(panel, text, 0.22f), accent, if (lum(accent) > 0.56f) 0xFF121418.toInt() else 0xFFFFFFFF.toInt(),
                (accent and 0x00FFFFFF) or (0x4D shl 24), lerpC(bg, 0xFF000000.toInt(), 0.16f),
                lerpC(text, panel, 0.14f), text, (text and 0x00FFFFFF) or (0xAD shl 24),
                lerpC(bg, 0xFF000000.toInt(), 0.14f), 0xFFD93838.toInt(), 0xFFE08A00.toInt(), 0xFFD32F2F.toInt()
            )
        } else {
            val isOled = lum(bg) < 0.015f && lum(panel) < 0.06f
            intArrayOf(
                bg,
                panel,
                lerpC(panel, 0xFFFFFFFF.toInt(), if (isOled) 0.08f else 0.07f),
                if (isOled) lerpC(panel, 0xFFFFFFFF.toInt(), 0.035f) else lerpC(panel, 0xFF000000.toInt(), 0.26f),
                lerpC(panel, text, if (isOled) 0.22f else 0.18f),
                accent,
                if (lum(accent) > 0.58f) 0xFF101216.toInt() else 0xFFFFFFFF.toInt(),
                (accent and 0x00FFFFFF) or (0x55 shl 24),
                if (isOled) 0xFF040406.toInt() else lerpC(bg, 0xFF000000.toInt(), 0.22f),
                lerpC(text, panel, 0.10f),
                text,
                (text and 0x00FFFFFF) or (0xA8 shl 24),
                if (isOled) 0xFF020203.toInt() else lerpC(bg, 0xFF000000.toInt(), 0.36f),
                0xFFE5484D.toInt(),
                0xFFFFD166.toInt(),
                0xFFFF6B6B.toInt()
            )
        }
    }

    private fun buildFactoryDockJson(profileRaw: String): String {
        val norm = when (profileRaw.trim().uppercase()) {
            "TONY_MODE", "TONY" -> "TONY_MODE"
            "CLIP_MODE", "CLIP" -> "CLIP_MODE"
            "CLIP_NEO", "CLIP_NEX", "NEO" -> "CLIP_NEO"
            "FLAX_NEO", "FLAX" -> "FLAX_NEO"
            else -> "KODANIMA_MOD"
        }
        fun panelObj(id: String, title: String, region: String, sizeDp: Double, minDp: Double, maxDp: Double, group: String, order: Int, collapsed: Boolean = false) =
            org.json.JSONObject().apply {
                put("id", id); put("title", title); put("region", region)
                put("restore_region", if (region == "COLLAPSED_EDGE") "RIGHT" else region)
                put("size_dp", sizeDp); put("min_size_dp", minDp); put("max_size_dp", maxDp)
                put("collapsed", collapsed); put("visible", true); put("tab_group", group); put("tab_order", order)
                put("float_x", 48.0); put("float_y", 72.0); put("float_w", 220.0); put("float_h", 260.0)
            }
        val arr = org.json.JSONArray()
        val leftDp: Double; val rightDp: Double; val topDp: Double; val bottomDp: Double
        when (norm) {
            "TONY_MODE" -> {
                arr.put(panelObj("tony_tools", "Tools", "LEFT", 34.0, 28.0, 48.0, "rail", 0))
                arr.put(panelObj("tony_node_view", "Node View", "RIGHT", 196.0, 120.0, 340.0, "right_top", 0))
                arr.put(panelObj("tony_colour", "Colour", "RIGHT", 196.0, 120.0, 340.0, "right_bottom", 0))
                arr.put(panelObj("tony_tool_props", "Tool Properties", "RIGHT", 196.0, 120.0, 340.0, "right_bottom", 1))
                arr.put(panelObj("tony_pegs", "Pegs / Deform", "RIGHT", 196.0, 120.0, 340.0, "right_bottom", 2))
                arr.put(panelObj("tony_timeline", "Timeline / Xsheet", "BOTTOM", 134.0, 88.0, 280.0, "bottom", 0))
                leftDp = 34.0; rightDp = 196.0; topDp = 0.0; bottomDp = 134.0
            }
            "CLIP_MODE" -> {
                arr.put(panelObj("clip_tool_rail", "Tool", "LEFT", 28.0, 24.0, 44.0, "rail", 0))
                arr.put(panelObj("clip_sub_tool", "Sub Tool", "LEFT", 152.0, 96.0, 280.0, "left_stack", 0))
                arr.put(panelObj("clip_tool_prop", "Tool Property", "LEFT", 152.0, 96.0, 280.0, "left_stack", 1))
                arr.put(panelObj("clip_color_wheel", "Color Wheel", "LEFT", 152.0, 96.0, 280.0, "left_stack", 2))
                arr.put(panelObj("clip_navigator", "Navigator", "RIGHT", 168.0, 108.0, 300.0, "right_stack", 0))
                arr.put(panelObj("clip_layer_prop", "Layer Property", "RIGHT", 168.0, 108.0, 300.0, "right_stack", 1))
                arr.put(panelObj("clip_layers", "Layer", "RIGHT", 168.0, 108.0, 300.0, "right_stack", 2))
                arr.put(panelObj("clip_timeline", "Timeline", "BOTTOM", 128.0, 88.0, 260.0, "bottom", 0))
                leftDp = 152.0; rightDp = 168.0; topDp = 0.0; bottomDp = 128.0
            }
            "CLIP_NEO" -> {
                arr.put(panelObj("neo_tool_pill", "Tools", "LEFT", 48.0, 44.0, 64.0, "pill", 0))
                arr.put(panelObj("neo_layers_drawer", "Layers", "COLLAPSED_EDGE", 188.0, 140.0, 280.0, "drawer", 0, collapsed = true))
                arr.put(panelObj("neo_frames_viewer", "Frames Viewer", "BOTTOM", 68.0, 56.0, 130.0, "bottom", 0))
                leftDp = 48.0; rightDp = 188.0; topDp = 0.0; bottomDp = 68.0
            }
            "FLAX_NEO" -> {
                arr.put(panelObj("flax_timeline", "Timeline", "BOTTOM", 126.0, 86.0, 260.0, "timeline", 0))
                arr.put(panelObj("flax_properties", "Properties", "RIGHT", 186.0, 124.0, 320.0, "right_inspector", 0))
                arr.put(panelObj("flax_library", "Library", "RIGHT", 186.0, 124.0, 320.0, "right_inspector", 1))
                arr.put(panelObj("flax_tools", "Tools", "RIGHT", 52.0, 42.0, 72.0, "far_right_tools", 0))
                leftDp = 0.0; rightDp = 186.0; topDp = 118.0; bottomDp = 126.0
            }
            else -> {
                arr.put(panelObj("koda_tools", "Tools", "LEFT", 48.0, 40.0, 72.0, "left", 0))
                arr.put(panelObj("koda_layers", "Layers", "RIGHT", 180.0, 120.0, 320.0, "right", 0))
                arr.put(panelObj("koda_timeline", "Timeline", "BOTTOM", 120.0, 84.0, 240.0, "bottom", 0))
                leftDp = 48.0; rightDp = 180.0; topDp = 0.0; bottomDp = 120.0
            }
        }
        return org.json.JSONObject().apply {
            put("profile", norm); put("panels", arr)
            put("left_dock_dp", leftDp); put("right_dock_dp", rightDp)
            put("top_dock_dp", topDp); put("bottom_dock_dp", bottomDp)
            put("chrome_hidden", false); put("last_viewport_w_dp", 800.0); put("last_viewport_h_dp", 420.0)
        }.toString()
    }

    private fun validateOrFactoryDockJson(
        normProfile: String,
        rawJson: String,
        viewportWDp: Float,
        viewportHDp: Float
    ): Pair<String, Boolean> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return clampDockLayoutFallbackJson(buildFactoryDockJson(normProfile), normProfile, viewportWDp, viewportHDp) to false
        }
        return try {
            val obj = org.json.JSONObject(trimmed)
            val savedProfile = normProfileKey(obj.optString("profile", ""))
            val panels = obj.optJSONArray("panels")
            val validProfile = obj.has("profile") && savedProfile == normProfile
            var validPanels = panels != null && panels.length() > 0
            if (validPanels && panels != null) {
                for (i in 0 until panels.length()) {
                    val p = panels.optJSONObject(i)
                    if (p == null || p.optString("id").isBlank()) {
                        validPanels = false; break
                    }
                    val size = p.optDouble("size_dp", Double.NaN)
                    val minS = p.optDouble("min_size_dp", Double.NaN)
                    val maxS = p.optDouble("max_size_dp", Double.NaN)
                    if (!size.isFinite() || !minS.isFinite() || !maxS.isFinite() || minS <= 0.0 || maxS < minS) {
                        validPanels = false; break
                    }
                }
            }
            if (validProfile && validPanels) {
                obj.put("profile", normProfile)
                clampDockLayoutFallbackJson(obj.toString(), normProfile, viewportWDp, viewportHDp) to false
            } else {
                clampDockLayoutFallbackJson(buildFactoryDockJson(normProfile), normProfile, viewportWDp, viewportHDp) to true
            }
        } catch (_: Throwable) {
            clampDockLayoutFallbackJson(buildFactoryDockJson(normProfile), normProfile, viewportWDp, viewportHDp) to true
        }
    }

    private fun clampDockLayoutFallbackJson(rawJson: String, profileId: String, viewportWDp: Float, viewportHDp: Float): String {
        val norm = normProfileKey(profileId)
        val obj = try { org.json.JSONObject(rawJson) } catch (_: Throwable) { org.json.JSONObject(buildFactoryDockJson(norm)) }
        obj.put("profile", norm)
        val vw = if (viewportWDp.isFinite() && viewportWDp > 0f) viewportWDp.coerceAtLeast(280f) else 800f
        val vh = if (viewportHDp.isFinite() && viewportHDp > 0f) viewportHDp.coerceAtLeast(320f) else 420f
        val isCompact = vw < 600f
        val minCanvasW = if (isCompact) 84f else 180f
        val isDual = norm == "CLIP_MODE"
        val sideCap = if (isDual) ((vw - minCanvasW - 40f) * 0.48f).coerceAtLeast(84f)
            else (vw * if (isCompact) 0.42f else 0.34f).coerceAtLeast(96f)
        val maxVert = (vh * 0.44f).coerceAtLeast(76f)

        val rawLeft = obj.optDouble("left_dock_dp", if (isDual) 120.0 else 0.0).toFloat()
        val rawRight = obj.optDouble("right_dock_dp", 160.0).toFloat()
        var leftDp = (if (rawLeft.isFinite()) rawLeft else if (isDual) 120f else 0f).coerceIn(if (isDual) 84f else 0f, sideCap)
        var rightDp = (if (rawRight.isFinite()) rawRight else 160f).coerceIn(minOf(96f, sideCap), sideCap)

        val railReserve = when (norm) {
            "TONY_MODE" -> 34f
            "CLIP_MODE" -> 30f
            "FLAX_NEO" -> 54f
            else -> 0f
        }
        val maxCombined = (vw - minCanvasW - railReserve).coerceAtLeast(96f)
        val combined = leftDp + rightDp
        if (combined > maxCombined && combined > 0.001f) {
            val ratio = (maxCombined / combined).coerceIn(0f, 1f)
            leftDp = (leftDp * ratio).coerceAtLeast(if (isDual) 68f else 0f)
            rightDp = (maxCombined - leftDp).coerceAtLeast(72f)
        }

        val rawTop = obj.optDouble("top_dock_dp", 0.0).toFloat()
        val rawBottom = obj.optDouble("bottom_dock_dp", 120.0).toFloat()
        obj.put("left_dock_dp", leftDp.toDouble())
        obj.put("right_dock_dp", rightDp.toDouble())
        obj.put("top_dock_dp", (if (rawTop.isFinite()) rawTop else 0f).coerceIn(0f, maxVert).toDouble())
        obj.put("bottom_dock_dp", (if (rawBottom.isFinite()) rawBottom else 120f).coerceIn(56f, maxVert).toDouble())
        obj.put("last_viewport_w_dp", vw.toDouble())
        obj.put("last_viewport_h_dp", vh.toDouble())
        val panels = obj.optJSONArray("panels")
        if (panels != null) {
            for (i in 0 until panels.length()) {
                val p = panels.optJSONObject(i) ?: continue
                val minRaw = p.optDouble("min_size_dp", 64.0).toFloat()
                val maxRaw = p.optDouble("max_size_dp", 280.0).toFloat()
                val safeMin = (if (minRaw.isFinite()) minRaw else 64f).coerceIn(20f, 420f)
                val safeMax = (if (maxRaw.isFinite()) maxRaw else 280f).coerceIn(safeMin, 640f)
                val reg = p.optString("region", "RIGHT").uppercase()
                val cap = when (reg) {
                    "LEFT", "RIGHT" -> minOf(safeMax, sideCap).coerceAtLeast(safeMin)
                    "TOP", "BOTTOM" -> minOf(safeMax, maxVert).coerceAtLeast(safeMin)
                    else -> safeMax
                }
                val sRaw = p.optDouble("size_dp", safeMin.toDouble()).toFloat()
                p.put("min_size_dp", safeMin.toDouble())
                p.put("max_size_dp", safeMax.toDouble())
                p.put("size_dp", (if (sRaw.isFinite()) sRaw else safeMin).coerceIn(safeMin, cap).toDouble())
                val fwRaw = p.optDouble("float_w", 220.0).toFloat()
                val fhRaw = p.optDouble("float_h", 240.0).toFloat()
                val fw = (if (fwRaw.isFinite()) fwRaw else 220f).coerceIn(140f, (vw - 24f).coerceAtLeast(160f))
                val fh = (if (fhRaw.isFinite()) fhRaw else 240f).coerceIn(120f, (vh - 64f).coerceAtLeast(140f))
                val fxRaw = p.optDouble("float_x", 32.0).toFloat()
                val fyRaw = p.optDouble("float_y", 64.0).toFloat()
                val fx = (if (fxRaw.isFinite()) fxRaw else 32f).coerceIn(4f, (vw - fw - 4f).coerceAtLeast(4f))
                val fy = (if (fyRaw.isFinite()) fyRaw else 64f).coerceIn(4f, (vh - fh - 4f).coerceAtLeast(4f))
                p.put("float_w", fw.toDouble()); p.put("float_h", fh.toDouble())
                p.put("float_x", fx.toDouble()); p.put("float_y", fy.toDouble())
            }
        }
        return obj.toString()
    }

    private fun dispatchDockActionFallbackJson(
        profileId: String,
        currentJson: String,
        action: String,
        panelId: String,
        regionId: String,
        deltaA: Float,
        deltaB: Float,
        viewportWDp: Float,
        viewportHDp: Float
    ): String {
        val norm = normProfileKey(profileId)
        val (validatedJson, _) = validateOrFactoryDockJson(norm, currentJson, viewportWDp, viewportHDp)
        val obj = org.json.JSONObject(validatedJson)
        val da = if (deltaA.isFinite()) deltaA else 0f
        val db = if (deltaB.isFinite()) deltaB else 0f
        val panels = obj.optJSONArray("panels")
        fun findPanel(): org.json.JSONObject? {
            if (panels == null) return null
            for (i in 0 until panels.length()) {
                val p = panels.optJSONObject(i) ?: continue
                if (p.optString("id") == panelId) return p
            }
            return null
        }
        when (action.trim().uppercase()) {
            "TOGGLE_COLLAPSE" -> findPanel()?.let { p ->
                if (p.optBoolean("collapsed", false)) {
                    p.put("collapsed", false)
                    p.put("region", p.optString("restore_region", "RIGHT"))
                } else {
                    val curR = p.optString("region", "RIGHT")
                    if (curR != "COLLAPSED_EDGE") p.put("restore_region", curR)
                    p.put("collapsed", true); p.put("region", "COLLAPSED_EDGE")
                }
            }
            "SET_VISIBLE" -> findPanel()?.let { p ->
                val vis = da >= 0.5f
                p.put("visible", vis)
                if (vis && p.optBoolean("collapsed", false)) {
                    p.put("collapsed", false); p.put("region", p.optString("restore_region", "RIGHT"))
                }
            }
            "MOVE_REGION" -> findPanel()?.let { p ->
                val target = regionId.trim().uppercase().ifBlank { "RIGHT" }
                if (target == "COLLAPSED_EDGE") {
                    val curR = p.optString("region", "RIGHT")
                    if (curR != "COLLAPSED_EDGE") p.put("restore_region", curR)
                    p.put("collapsed", true)
                } else {
                    p.put("collapsed", false); p.put("restore_region", target)
                }
                p.put("region", target); p.put("visible", true)
            }
            "SNAP_DROP" -> findPanel()?.let { p ->
                val snap = computeDockSnapZone(profileId, panelId, da, db, viewportWDp, viewportHDp)
                val target = when (snap.zone) {
                    "LEFT" -> "LEFT"
                    "RIGHT" -> "RIGHT"
                    "TOP" -> "TOP"
                    "BOTTOM" -> "BOTTOM"
                    "CENTER_TAB" -> "RIGHT"
                    else -> "FLOATING"
                }
                p.put("collapsed", false)
                p.put("visible", true)
                p.put("region", target)
                if (target != "FLOATING") {
                    p.put("restore_region", target)
                    if (snap.zone == "CENTER_TAB" && snap.targetPanelId.isNotBlank()) {
                        p.put("tab_group", snap.targetPanelId)
                    }
                } else {
                    p.put("float_x", snap.previewXDp.toDouble())
                    p.put("float_y", snap.previewYDp.toDouble())
                }
            }
            "RESIZE_LEFT_DOCK" -> obj.put("left_dock_dp", obj.optDouble("left_dock_dp", 140.0) + da)
            "RESIZE_RIGHT_DOCK" -> obj.put("right_dock_dp", obj.optDouble("right_dock_dp", 170.0) + da)
            "RESIZE_TOP_DOCK" -> obj.put("top_dock_dp", obj.optDouble("top_dock_dp", 110.0) + da)
            "RESIZE_BOTTOM_DOCK" -> obj.put("bottom_dock_dp", obj.optDouble("bottom_dock_dp", 120.0) + da)
            "RESIZE_PANEL" -> findPanel()?.let { p -> p.put("size_dp", p.optDouble("size_dp", 160.0) + da) }
            "MOVE_FLOATING" -> findPanel()?.let { p ->
                p.put("region", "FLOATING"); p.put("collapsed", false)
                p.put("float_x", p.optDouble("float_x", 48.0) + da)
                p.put("float_y", p.optDouble("float_y", 72.0) + db)
            }
            "RESIZE_FLOATING" -> findPanel()?.let { p ->
                p.put("float_w", p.optDouble("float_w", 220.0) + da)
                p.put("float_h", p.optDouble("float_h", 260.0) + db)
            }
            "TOGGLE_CHROME_HIDDEN" -> obj.put("chrome_hidden", !obj.optBoolean("chrome_hidden", false))
            "RESET_FACTORY" -> return clampDockLayoutFallbackJson(buildFactoryDockJson(profileId), profileId, viewportWDp, viewportHDp)
        }
        return clampDockLayoutFallbackJson(obj.toString(), profileId, viewportWDp, viewportHDp)
    }

    // --- KeymapManager & Unified SelectionEngine (1:1 Kotlin mirrors of rust-core) ---

    data class KeymapBinding(
        val combo: String,
        val actionId: String,
        val kind: String,
        val label: String
    )

    data class KeymapMatch(
        val ok: Boolean,
        val profile: String,
        val actionId: String,
        val kind: String,
        val label: String
    )

    fun getKeymapCatalog(profileId: String): List<KeymapBinding> = when (normProfileKey(profileId)) {
        "TONY_MODE" -> listOf(
            KeymapBinding("ALT+T", "cutter", "tool", "Cutter"),
            KeymapBinding("ALT+Q", "contour", "tool", "Contour Editor"),
            KeymapBinding("ALT+I", "paint", "tool", "Paint"),
            KeymapBinding("ALT+R", "paint_mode_repaint", "command", "Repaint Mode"),
            KeymapBinding("ALT+U", "paint_mode_unpaint", "command", "Unpaint Mode"),
            KeymapBinding("L", "toggle_art_layer", "view", "Line/Colour Art"),
            KeymapBinding("SHIFT+M", "reset_view", "view", "Reset View"),
            KeymapBinding("B", "brush", "tool", "Brush"),
            KeymapBinding("E", "eraser", "tool", "Eraser"),
            KeymapBinding("I", "dropper", "tool", "Dropper"),
            KeymapBinding("SPACE", "play_pause", "timeline", "Play/Pause")
        )
        "CLIP_MODE" -> listOf(
            KeymapBinding("K", "operation", "tool", "Operation"),
            KeymapBinding("M", "lasso", "tool", "Selection Area"),
            KeymapBinding("W", "wand", "tool", "Auto Select"),
            KeymapBinding("I", "eyedropper", "tool", "Eyedropper"),
            KeymapBinding("P", "pen", "tool", "Pen"),
            KeymapBinding("B", "brush", "tool", "Brush"),
            KeymapBinding("E", "eraser", "tool", "Eraser"),
            KeymapBinding("G", "fill", "tool", "Fill"),
            KeymapBinding("T", "text", "tool", "Text"),
            KeymapBinding("CTRL+D", "deselect", "command", "Deselect"),
            KeymapBinding("CTRL+SHIFT+I", "invert_selection", "command", "Invert Selection"),
            KeymapBinding("CTRL+Z", "undo", "command", "Undo"),
            KeymapBinding("CTRL+Y", "redo", "command", "Redo")
        )
        "CLIP_NEO" -> listOf(
            KeymapBinding("B", "brush", "tool", "Pincel"),
            KeymapBinding("E", "eraser", "tool", "Borracha"),
            KeymapBinding("L", "lasso", "tool", "Laço"),
            KeymapBinding("G", "bucket", "tool", "Balde"),
            KeymapBinding("T", "text", "tool", "Texto"),
            KeymapBinding("SPACE", "play_pause", "timeline", "Play/Pause"),
            KeymapBinding("CTRL+Z", "undo", "command", "Desfazer"),
            KeymapBinding("CTRL+Y", "redo", "command", "Refazer")
        )
        "FLAX_NEO" -> listOf(
            KeymapBinding("V", "selection", "tool", "Selection (V)"),
            KeymapBinding("A", "subselection", "tool", "Subselection (A)"),
            KeymapBinding("L", "lasso", "tool", "Lasso (L)"),
            KeymapBinding("Q", "free_transform", "tool", "Free Transform (Q)"),
            KeymapBinding("P", "pen", "tool", "Pen (P)"),
            KeymapBinding("B", "brush", "tool", "Brush (B)"),
            KeymapBinding("R", "rectangle", "tool", "Rectangle (R)"),
            KeymapBinding("O", "oval", "tool", "Oval (O)"),
            KeymapBinding("K", "paint_bucket", "tool", "Paint Bucket (K)"),
            KeymapBinding("I", "eyedropper", "tool", "Eyedropper (I)"),
            KeymapBinding("E", "eraser", "tool", "Eraser (E)"),
            KeymapBinding("T", "text", "tool", "Text (T)"),
            KeymapBinding("M", "bone", "tool", "Bone (M)"),
            KeymapBinding("N", "line", "tool", "Line (N)"),
            KeymapBinding("F5", "extend_frame", "timeline", "Insert Frame (F5)"),
            KeymapBinding("F6", "insert_keyframe", "timeline", "Insert Keyframe (F6)"),
            KeymapBinding("F7", "insert_blank_keyframe", "timeline", "Insert Blank Keyframe (F7)"),
            KeymapBinding("CTRL+L", "toggle_library", "view", "Library (Ctrl+L)"),
            KeymapBinding("ENTER", "play_pause", "timeline", "Play/Pause")
        )
        else -> listOf(
            KeymapBinding("P", "pen", "tool", "Caneta"),
            KeymapBinding("B", "brush", "tool", "Pincel"),
            KeymapBinding("E", "eraser", "tool", "Borracha"),
            KeymapBinding("G", "bucket", "tool", "Balde"),
            KeymapBinding("L", "lasso", "tool", "Laço"),
            KeymapBinding("CTRL+Z", "undo", "command", "Desfazer"),
            KeymapBinding("CTRL+Y", "redo", "command", "Refazer")
        )
    }

    fun resolveKeymapAction(profileId: String, keyCombo: String): KeymapMatch {
        val norm = normProfileKey(profileId)
        val needle = keyCombo.trim().uppercase().replace(" ", "")
        if (isNativeAvailable()) {
            try {
                nativeResolveKeymapActionJson(norm, needle)?.takeIf { it.isNotBlank() }?.let { json ->
                    val o = org.json.JSONObject(json)
                    return KeymapMatch(
                        ok = o.optBoolean("ok", false),
                        profile = o.optString("profile", norm),
                        actionId = o.optString("action_id", ""),
                        kind = o.optString("kind", ""),
                        label = o.optString("label", "")
                    )
                }
            } catch (_: Throwable) {}
        }
        val hit = getKeymapCatalog(norm).firstOrNull { it.combo == needle }
        return if (hit != null) {
            KeymapMatch(true, norm, hit.actionId, hit.kind, hit.label)
        } else {
            KeymapMatch(false, norm, "", "", "")
        }
    }

    fun buildSelectionShapePolygon(
        shapeId: String,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        segments: Int = 32
    ): FloatArray {
        if (isNativeAvailable()) {
            try {
                nativeBuildSelectionShapePolygon(shapeId, x0, y0, x1, y1, segments)?.let { return it }
            } catch (_: Throwable) {}
        }
        if (!x0.isFinite() || !y0.isFinite() || !x1.isFinite() || !y1.isFinite()) return FloatArray(0)
        val ax = minOf(x0, x1); val bx = maxOf(x0, x1)
        val ay = minOf(y0, y1); val by = maxOf(y0, y1)
        if (kotlin.math.abs(bx - ax) < 0.5f || kotlin.math.abs(by - ay) < 0.5f) return FloatArray(0)
        return when (shapeId.trim().uppercase()) {
            "ELLIPSE", "MARQUEE_ELLIPSE", "CIRCLE", "OVAL" -> {
                val n = segments.coerceIn(12, 96)
                val cx = (ax + bx) * 0.5f; val cy = (ay + by) * 0.5f
                val rx = (bx - ax) * 0.5f; val ry = (by - ay) * 0.5f
                val out = FloatArray((n + 1) * 2)
                for (i in 0..n) {
                    val t = (i.toFloat() / n.toFloat()) * (Math.PI.toFloat() * 2f)
                    out[i * 2] = cx + cos(t) * rx
                    out[i * 2 + 1] = cy + sin(t) * ry
                }
                out
            }
            else -> floatArrayOf(ax, ay, bx, ay, bx, by, ax, by, ax, ay)
        }
    }

    fun expandShrinkSelectionPolygon(pointsXy: FloatArray, deltaPx: Float): FloatArray {
        if (pointsXy.size < 6) return pointsXy
        if (isNativeAvailable()) {
            try {
                nativeExpandShrinkSelectionPolygon(pointsXy, deltaPx)?.takeIf { it.size == pointsXy.size }?.let { return it }
            } catch (_: Throwable) {}
        }
        val d = (if (deltaPx.isFinite()) deltaPx else 0f).coerceIn(-200f, 200f)
        if (kotlin.math.abs(d) < 0.01f) return pointsXy
        var minX = Float.POSITIVE_INFINITY; var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY
        var i = 0
        while (i + 1 < pointsXy.size) {
            val x = pointsXy[i]; val y = pointsXy[i + 1]
            if (x.isFinite() && y.isFinite()) {
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
            }
            i += 2
        }
        if (!minX.isFinite() || !minY.isFinite()) return pointsXy
        val cx = (minX + maxX) * 0.5f; val cy = (minY + maxY) * 0.5f
        val out = FloatArray(pointsXy.size)
        i = 0
        while (i + 1 < pointsXy.size) {
            val vx = (if (pointsXy[i].isFinite()) pointsXy[i] else cx) - cx
            val vy = (if (pointsXy[i + 1].isFinite()) pointsXy[i + 1] else cy) - cy
            val len = kotlin.math.sqrt(vx * vx + vy * vy)
            if (len < 0.001f) {
                out[i] = cx; out[i + 1] = cy
            } else {
                val scale = (len + d).coerceAtLeast(1f) / len
                out[i] = cx + vx * scale
                out[i + 1] = cy + vy * scale
            }
            i += 2
        }
        return out
    }

    fun flipSelectionPolygon(pointsXy: FloatArray, flipX: Boolean, pivotX: Float, pivotY: Float): FloatArray {
        if (pointsXy.size < 2) return pointsXy
        if (isNativeAvailable()) {
            try {
                nativeFlipSelectionPolygon(pointsXy, flipX, pivotX, pivotY)?.takeIf { it.size == pointsXy.size }?.let { return it }
            } catch (_: Throwable) {}
        }
        val px = if (pivotX.isFinite()) pivotX else 0f
        val py = if (pivotY.isFinite()) pivotY else 0f
        val out = FloatArray(pointsXy.size)
        var i = 0
        while (i + 1 < pointsXy.size) {
            val x = if (pointsXy[i].isFinite()) pointsXy[i] else px
            val y = if (pointsXy[i + 1].isFinite()) pointsXy[i + 1] else py
            if (flipX) {
                out[i] = 2f * px - x; out[i + 1] = y
            } else {
                out[i] = x; out[i + 1] = 2f * py - y
            }
            i += 2
        }
        return out
    }

    fun tonyPaintModeApplies(paintModeId: Int, dstAlpha: Int): Boolean {
        if (isNativeAvailable()) {
            try {
                return nativeTonyPaintModeApplies(paintModeId, dstAlpha)
            } catch (_: Throwable) {}
        }
        val a = dstAlpha.coerceIn(0, 255)
        return when (paintModeId) {
            1, 2 -> a > 12 // Repaint / Unpaint only modify already-painted pixels
            else -> true   // Paint fills any zone
        }
    }

    fun clipEffectiveFillExpandPx(areaScalingPx: Int): Int {
        if (isNativeAvailable()) {
            try {
                return nativeClipEffectiveFillExpandPx(areaScalingPx)
            } catch (_: Throwable) {}
        }
        return areaScalingPx.coerceIn(-8, 12)
    }

    // --- Unified DockManager SnapZone, 3-Wheel Theme Resolver & BrushTipCache (1:1 Kotlin mirrors) ---

    data class DockSnapPreview(
        val zone: String,
        val label: String,
        val targetPanelId: String,
        val previewXDp: Float,
        val previewYDp: Float,
        val previewWDp: Float,
        val previewHDp: Float
    )

    fun computeDockSnapZone(
        profileId: String,
        panelId: String,
        cursorXDp: Float,
        cursorYDp: Float,
        viewportWDp: Float,
        viewportHDp: Float
    ): DockSnapPreview {
        if (isNativeAvailable()) {
            try {
                nativeComputeDockSnapZoneJson(profileId, panelId, cursorXDp, cursorYDp, viewportWDp, viewportHDp)
                    ?.takeIf { it.isNotBlank() }?.let { raw ->
                        val o = org.json.JSONObject(raw)
                        return DockSnapPreview(
                            zone = o.optString("zone", "FLOATING"),
                            label = o.optString("label", "Janela Flutuante"),
                            targetPanelId = o.optString("target_panel_id", ""),
                            previewXDp = o.optDouble("preview_x_dp", 24.0).toFloat(),
                            previewYDp = o.optDouble("preview_y_dp", 48.0).toFloat(),
                            previewWDp = o.optDouble("preview_w_dp", 200.0).toFloat(),
                            previewHDp = o.optDouble("preview_h_dp", 200.0).toFloat()
                        )
                    }
            } catch (_: Throwable) {}
        }
        val vw = if (viewportWDp.isFinite() && viewportWDp > 0f) viewportWDp.coerceAtLeast(280f) else 800f
        val vh = if (viewportHDp.isFinite() && viewportHDp > 0f) viewportHDp.coerceAtLeast(320f) else 420f
        val cx = (if (cursorXDp.isFinite()) cursorXDp else vw * 0.5f).coerceIn(0f, vw)
        val cy = (if (cursorYDp.isFinite()) cursorYDp else vh * 0.5f).coerceIn(0f, vh)
        val edgeX = (vw * 0.16f).coerceIn(48f, 140f)
        val edgeY = (vh * 0.17f).coerceIn(56f, 130f)
        val sideW = (vw * 0.28f).coerceIn(110f, 220f)
        val barH = (vh * 0.24f).coerceIn(84f, 160f)

        return when {
            cx <= edgeX -> DockSnapPreview("LEFT", "Acoplar à Esquerda", "", 4f, 40f, sideW, (vh - 56f).coerceAtLeast(120f))
            cx >= vw - edgeX -> DockSnapPreview("RIGHT", "Acoplar à Direita", "", (vw - sideW - 4f).coerceAtLeast(4f), 40f, sideW, (vh - 56f).coerceAtLeast(120f))
            cy <= edgeY -> DockSnapPreview("TOP", "Acoplar no Topo", "", 12f, 44f, (vw - 24f).coerceAtLeast(160f), barH)
            cy >= vh - edgeY -> DockSnapPreview("BOTTOM", "Acoplar na Base", "", 12f, (vh - barH - 8f).coerceAtLeast(40f), (vw - 24f).coerceAtLeast(160f), barH)
            else -> {
                val fw = (vw * 0.42f).coerceIn(180f, 260f)
                val fh = (vh * 0.40f).coerceIn(140f, 240f)
                DockSnapPreview(
                    zone = "FLOATING",
                    label = "Janela Flutuante",
                    targetPanelId = "",
                    previewXDp = (cx - fw * 0.5f).coerceIn(8f, (vw - fw - 8f).coerceAtLeast(8f)),
                    previewYDp = (cy - 18f).coerceIn(40f, (vh - fh - 8f).coerceAtLeast(40f)),
                    previewWDp = fw,
                    previewHDp = fh
                )
            }
        }
    }

    fun resolveThreeWheelThemeTokens(
        bgArgb: Long,
        panelArgb: Long,
        accentArgb: Long
    ): com.example.model.RustThemeTokens {
        if (isNativeAvailable()) {
            try {
                nativeResolveThreeWheelThemeTokensJson(bgArgb.toInt(), panelArgb.toInt(), accentArgb.toInt())
                    ?.takeIf { it.isNotBlank() }?.let { raw ->
                        val o = org.json.JSONObject(raw)
                        if (o.has("bg") && o.has("panel")) {
                            return com.example.model.RustThemeTokens(
                                bg = o.optLong("bg", bgArgb),
                                panel = o.optLong("panel", panelArgb),
                                panelAlt = o.optLong("panel_alt", panelArgb),
                                header = o.optLong("header", panelArgb),
                                border = o.optLong("border", 0xFF3A3F4B),
                                accent = o.optLong("accent", accentArgb),
                                accentFg = o.optLong("accent_fg", 0xFFFFFFFF),
                                timelineSelection = o.optLong("timeline_selection", accentArgb),
                                pasteboard = o.optLong("pasteboard", bgArgb),
                                icon = o.optLong("icon", 0xFFDADDE5),
                                text = o.optLong("text", 0xFFF2F4F8),
                                textDim = o.optLong("text_dim", 0xFF9EA4B0),
                                canvasBackdrop = o.optLong("canvas_backdrop", bgArgb),
                                playhead = o.optLong("playhead", 0xFFE5484D),
                                warning = o.optLong("warning", 0xFFF5A623),
                                danger = o.optLong("danger", 0xFFE5484D)
                            )
                        }
                    }
            } catch (_: Throwable) {}
        }
        val r = ((bgArgb shr 16) and 0xFF) / 255f
        val g = ((bgArgb shr 8) and 0xFF) / 255f
        val b = (bgArgb and 0xFF) / 255f
        val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
        val isLight = lum > 0.52f
        val textArgb = if (isLight) 0xFF14171EL else 0xFFF2F4F8L
        return resolveThemeTokens(bg = bgArgb, panel = panelArgb, accent = accentArgb, text = textArgb, isLight = isLight)
    }

    fun computeBrushDabSpacingPx(radiusPx: Float, baseSpacingRatio: Float = 0.22f): Float {
        if (isNativeAvailable()) {
            try {
                val res = nativeComputeBrushDabSpacingPx(radiusPx, baseSpacingRatio)
                if (res.isFinite() && res >= 0.5f) return res
            } catch (_: Throwable) {}
        }
        val r = if (radiusPx.isFinite()) radiusPx.coerceIn(0.5f, 256f) else 2f
        val ratio = if (baseSpacingRatio.isFinite()) baseSpacingRatio.coerceIn(0.08f, 1.5f) else 0.22f
        return (r * ratio).coerceAtLeast(1.25f)
    }

    private data class TipCacheKey(val r: Int, val hq: Int, val shape: Int, val aq: Int)
    private val kotlinTipCache = java.util.LinkedHashMap<TipCacheKey, Pair<Int, ByteArray>>(32, 0.75f, true)

    fun getCachedBrushTipMask(
        radiusPx: Float,
        hardness: Float = 0.85f,
        shapeId: Int = 0,
        angleRad: Float = 0f
    ): Pair<Int, ByteArray> {
        val r = kotlin.math.round(if (radiusPx.isFinite()) radiusPx.coerceIn(1f, 128f) else 4f).toInt()
        val hq = kotlin.math.round((if (hardness.isFinite()) hardness.coerceIn(0f, 1f) else 0.85f) * 20f).toInt()
        val shape = shapeId.coerceIn(0, 2)
        val twoPi = (Math.PI * 2.0).toFloat()
        val aq = kotlin.math.round((((if (angleRad.isFinite()) angleRad else 0f) % twoPi + twoPi) % twoPi) / twoPi * 36f).toInt() % 36
        if (isNativeAvailable()) {
            try {
                val sideOut = IntArray(1)
                val data = nativeBrushTipMask(radiusPx, hardness, shape, angleRad, sideOut)
                if (data != null && sideOut[0] >= 3 && data.size == sideOut[0] * sideOut[0]) {
                    return sideOut[0] to data
                }
            } catch (_: Throwable) {}
        }
        val key = TipCacheKey(r, hq, shape, aq)
        synchronized(kotlinTipCache) {
            kotlinTipCache[key]?.let { return it }
            val side = (r * 2 + 2).coerceIn(3, 258)
            val half = (side - 1) * 0.5f
            val hard = (hq / 20f).coerceIn(0f, 1f)
            val ang = (aq / 36f) * twoPi
            val ca = cos(ang)
            val sa = sin(ang)
            val rx = r.toFloat().coerceAtLeast(1f)
            val ry = if (shape == 1) (rx * 0.42f).coerceAtLeast(1f) else rx
            val alpha = ByteArray(side * side)
            for (y in 0 until side) {
                val dy = y - half
                for (x in 0 until side) {
                    val dx = x - half
                    val lx = (dx * ca + dy * sa) / rx
                    val ly = (-dx * sa + dy * ca) / ry
                    val dist = kotlin.math.sqrt(lx * lx + ly * ly)
                    if (dist >= 1f) continue
                    val edge: Float = if (hard >= 0.99f) {
                        if (dist <= 0.94f) 1f else (1f - dist) / 0.06f
                    } else {
                        val inner = hard.coerceIn(0f, 0.95f)
                        if (dist <= inner) 1f else {
                            val t = ((dist - inner) / (1f - inner).coerceAtLeast(0.001f)).coerceIn(0f, 1f)
                            1f - t * t * (3f - 2f * t)
                        }
                    }
                    alpha[y * side + x] = kotlin.math.round(edge * 255f).toInt().coerceIn(0, 255).toByte()
                }
            }
            val pair = side to alpha
            if (kotlinTipCache.size >= 96) {
                val it = kotlinTipCache.entries.iterator()
                if (it.hasNext()) { it.next(); it.remove() }
            }
            kotlinTipCache[key] = pair
            return pair
        }
    }

    fun tonyEvalArtLayerAlpha(
        activeLayerId: Int,
        targetLayerId: Int,
        drawingViewIsolated: Boolean
    ): Float {
        if (isNativeAvailable()) {
            try {
                val res = nativeTonyEvalArtLayerAlpha(activeLayerId, targetLayerId, drawingViewIsolated)
                if (res.isFinite()) return res.coerceIn(0f, 1f)
            } catch (_: Throwable) {}
        }
        return if (!drawingViewIsolated || activeLayerId == targetLayerId) 1.0f else 0.18f
    }

    fun clipExpressionColorArgb(srcArgb: Int, exprModeId: Int): Int {
        if (isNativeAvailable()) {
            try {
                return nativeClipExpressionColorArgb(srcArgb, exprModeId)
            } catch (_: Throwable) {}
        }
        val a = (srcArgb ushr 24) and 0xFF
        val r = ((srcArgb ushr 16) and 0xFF) / 255f
        val g = ((srcArgb ushr 8) and 0xFF) / 255f
        val b = (srcArgb and 0xFF) / 255f
        val lum = (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)
        return when (exprModeId) {
            1 -> {
                val v = kotlin.math.round(lum * 255f).toInt().coerceIn(0, 255)
                (a shl 24) or (v shl 16) or (v shl 8) or v
            }
            2 -> {
                val v = if (lum >= 0.50f) 255 else 0
                (a shl 24) or (v shl 16) or (v shl 8) or v
            }
            else -> srcArgb
        }
    }

    fun flaxEvalEaseCurvePoints(tweenMode: Int, easeNeg1To1: Float, steps: Int = 20): FloatArray {
        val n = steps.coerceIn(2, 64)
        if (isNativeAvailable()) {
            try {
                val res = nativeFlaxEvalEaseCurvePoints(tweenMode, easeNeg1To1, n)
                if (res != null && res.size == n + 1) return res
            } catch (_: Throwable) {}
        }
        return FloatArray(n + 1) { i ->
            evalFlaxTweenProgress(i.toFloat() / n.toFloat(), tweenMode, easeNeg1To1)
        }
    }
}

