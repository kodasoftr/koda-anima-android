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

    fun setPowerProfile(profileCode: String): String {
        val norm = when (profileCode.trim().uppercase()) {
            "ECO" -> "ECO"
            "TURBO" -> "TURBO"
            else -> "NORMAL"
        }
        fallbackPowerProfile = norm
        if (norm == "ECO") {
            fallbackModuleStates["stage_3d"] = false
            fallbackModuleStates["video_export"] = false
            fallbackModuleStates["audio_synth"] = false
            fallbackModuleStates["frame_interp"] = false
        }
        if (isNativeAvailable()) {
            try {
                nativeSetPowerProfile(norm)?.takeIf { it.isNotBlank() }?.let { return it }
            } catch (_: Throwable) {}
        }
        return buildFallbackOrchestratorJson()
    }

    fun setThermalState(thermalCode: String): String {
        val norm = when (thermalCode.trim().uppercase()) {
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
}
