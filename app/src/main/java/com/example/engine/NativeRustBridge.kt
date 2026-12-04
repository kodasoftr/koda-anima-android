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
        if (refArgb.size < width * height) return null
        if (isNativeAvailable()) {
            try {
                val res = nativeFloodFillBounded(
                    refArgb, width, height, seedX, seedY,
                    tolerance, expandPx, closeGapsPx, outBounds
                )
                if (res != null && res.size == width * height) return res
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
        val gapR = closeGapsPx.coerceIn(0, 8)
        val barrier = if (gapR > 0) ByteArray(total) else null
        if (barrier != null) {
            for (y in 0 until height) {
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
}
