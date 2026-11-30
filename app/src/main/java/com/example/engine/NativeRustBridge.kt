package com.example.engine

import com.example.model.AntiAliasingMode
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
}
