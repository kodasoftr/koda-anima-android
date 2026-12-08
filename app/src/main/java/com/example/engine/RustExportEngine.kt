package com.example.engine

import com.example.model.ColorSpaceMode
import com.example.model.ExportFilterSettings
import com.example.model.ScaleAlgorithm
import com.example.model.Toggleable
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.PI

/**
 * Facade delegating heavy per-frame pixel filter passes, YUV420 odd-padded conversion,
 * and streaming GIF89a encoding to Rust (`rust-core/src/export_engine.rs`) when native
 * `.so` is loaded, with identical pure-Kotlin fallbacks for JVM unit tests / no-NDK containers.
 */
object RustExportEngine {

    /**
     * Deterministic presentation timestamp from frame index and FPS (never wall-clock).
     */
    fun computeDeterministicPtsUs(frameIndex: Int, fps: Int): Long {
        val safeFps = fps.coerceAtLeast(1).toLong()
        return (frameIndex.toLong().coerceAtLeast(0L) * 1_000_000L) / safeFps
    }

    /**
     * Converts packed Android `ARGB_8888` IntArray to packed `RGBA_8888` ByteArray without allocating
     * intermediate objects when [dstRgbaBytes] is reused.
     */
    fun argbToRgbaBytes(srcArgb: IntArray, pixelCount: Int, dstRgbaBytes: ByteArray) {
        val count = minOf(pixelCount, srcArgb.size, dstRgbaBytes.size / 4)
        var d = 0
        for (i in 0 until count) {
            val px = srcArgb[i]
            dstRgbaBytes[d] = ((px ushr 16) and 0xFF).toByte()     // R
            dstRgbaBytes[d + 1] = ((px ushr 8) and 0xFF).toByte()  // G
            dstRgbaBytes[d + 2] = (px and 0xFF).toByte()           // B
            dstRgbaBytes[d + 3] = ((px ushr 24) and 0xFF).toByte() // A
            d += 4
        }
    }

    /**
     * Applies opt-in visual filters onto ARGB pixels.
     * When all filters are [Toggleable.Disabled] and `srcW == dstW && srcH == dstH`,
     * executes a **TRUE BYPASS** returning the exact source pixels unaltered (0% pixel drift).
     */
    fun processPixelsArgb(
        srcArgb: IntArray,
        srcW: Int,
        srcH: Int,
        dstW: Int,
        dstH: Int,
        filters: ExportFilterSettings
    ): IntArray {
        if (srcW <= 0 || srcH <= 0 || srcArgb.isEmpty()) return srcArgb

        val sharpen = when (val s = filters.sharpen) {
            is Toggleable.Enabled -> s.value.coerceIn(0f, 1f)
            Toggleable.Disabled -> 0f
        }
        val dither = when (val d = filters.ditherDeband) {
            is Toggleable.Enabled -> d.value
            Toggleable.Disabled -> false
        }
        val scaleAlgo = when (val sc = filters.scale) {
            is Toggleable.Enabled -> sc.value.first
            Toggleable.Disabled -> ScaleAlgorithm.NONE
        }
        val colorSpace = when (val cs = filters.colorSpace) {
            is Toggleable.Enabled -> cs.value
            Toggleable.Disabled -> ColorSpaceMode.PASSTHROUGH
        }

        val isBypass = sharpen <= 0.001f &&
            !dither &&
            colorSpace == ColorSpaceMode.PASSTHROUGH &&
            (scaleAlgo == ScaleAlgorithm.NONE || (srcW == dstW && srcH == dstH))

        if (isBypass) {
            return srcArgb
        }

        if (NativeRustBridge.isNativeAvailable()) {
            val res = runCatching {
                NativeRustBridge.nativeExportProcessFrameArgb(
                    srcArgb = srcArgb,
                    srcW = srcW,
                    srcH = srcH,
                    dstW = dstW,
                    dstH = dstH,
                    sharpenAmount = sharpen,
                    ditherDeband = dither,
                    scaleAlgo = scaleAlgo.ordinal,
                    colorSpace = colorSpace.ordinal
                )
            }.getOrNull()
            if (res != null && res.size == dstW * dstH) {
                return res
            }
        }

        // Pure-Kotlin parity fallback
        var work = if (srcW != dstW || srcH != dstH) {
            when (scaleAlgo) {
                ScaleAlgorithm.NONE, ScaleAlgorithm.NEAREST -> scaleNearest(srcArgb, srcW, srcH, dstW, dstH)
                ScaleAlgorithm.BICUBIC -> scaleBicubic(srcArgb, srcW, srcH, dstW, dstH)
                ScaleAlgorithm.LANCZOS -> scaleLanczos(srcArgb, srcW, srcH, dstW, dstH)
            }
        } else {
            srcArgb.copyOf()
        }

        if (sharpen > 0.01f) {
            work = applySharpen(work, dstW, dstH, sharpen)
        }
        if (colorSpace == ColorSpaceMode.REC709) {
            applyRec709InPlace(work)
        }
        if (dither) {
            applyDebandDitherInPlace(work, dstW, dstH)
        }
        return work
    }

    /**
     * Converts ARGB pixels (`srcW x srcH`) into even-padded I420 bytes with explicit edge-extend padding.
     */
    fun argbToI420EvenPadded(srcArgb: IntArray, srcW: Int, srcH: Int): Triple<Int, Int, ByteArray> {
        if (NativeRustBridge.isNativeAvailable()) {
            val dims = IntArray(2)
            val bytes = runCatching {
                NativeRustBridge.nativeExportArgbToI420Padded(srcArgb, srcW, srcH, dims)
            }.getOrNull()
            if (bytes != null && bytes.isNotEmpty() && dims[0] > 0 && dims[1] > 0) {
                return Triple(dims[0], dims[1], bytes)
            }
        }
        val ew = (srcW + 1) and 1.inv()
        val eh = (srcH + 1) and 1.inv()
        val yLen = ew * eh
        val uvLen = (ew / 2) * (eh / 2)
        val out = ByteArray(yLen + uvLen * 2)
        for (y in 0 until eh) {
            val sy = y.coerceAtMost(srcH - 1)
            val sRow = sy * srcW
            val dRow = y * ew
            for (x in 0 until ew) {
                val sx = x.coerceAtMost(srcW - 1)
                val p = srcArgb[sRow + sx]
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                out[dRow + x] = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255).toByte()
                if ((y and 1) == 0 && (x and 1) == 0) {
                    val uvIdx = (y ushr 1) * (ew ushr 1) + (x ushr 1)
                    out[yLen + uvIdx] = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255).toByte()
                    out[yLen + uvLen + uvIdx] = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255).toByte()
                }
            }
        }
        return Triple(ew, eh, out)
    }

    private fun scaleNearest(src: IntArray, sw: Int, sh: Int, dw: Int, dh: Int): IntArray {
        val out = IntArray(dw * dh)
        for (y in 0 until dh) {
            val sy = ((y.toLong() * sh) / dw.coerceAtLeast(1).let { _ -> dh.coerceAtLeast(1) }).toInt().coerceIn(0, sh - 1)
            val sRow = sy * sw
            val dRow = y * dw
            for (x in 0 until dw) {
                val sx = ((x.toLong() * sw) / dw.coerceAtLeast(1)).toInt().coerceIn(0, sw - 1)
                out[dRow + x] = src[sRow + sx]
            }
        }
        return out
    }

    private fun cubicWeight(x: Float): Float {
        val a = -0.5f
        val ax = abs(x)
        return when {
            ax <= 1f -> (a + 2f) * ax * ax * ax - (a + 3f) * ax * ax + 1f
            ax < 2f -> a * ax * ax * ax - 5f * a * ax * ax + 8f * a * ax - 4f * a
            else -> 0f
        }
    }

    private fun scaleBicubic(src: IntArray, sw: Int, sh: Int, dw: Int, dh: Int): IntArray {
        val out = IntArray(dw * dh)
        val sxRatio = sw.toFloat() / dw.coerceAtLeast(1)
        val syRatio = sh.toFloat() / dh.coerceAtLeast(1)
        for (dy in 0 until dh) {
            val gy = (dy + 0.5f) * syRatio - 0.5f
            val iy = kotlin.math.floor(gy.toDouble()).toInt()
            val fy = gy - iy
            for (dx in 0 until dw) {
                val gx = (dx + 0.5f) * sxRatio - 0.5f
                val ix = kotlin.math.floor(gx.toDouble()).toInt()
                val fx = gx - ix
                var accA = 0f; var accR = 0f; var accG = 0f; var accB = 0f; var wSum = 0f
                for (ky in -1..2) {
                    val wy = cubicWeight(fy - ky)
                    val sy = (iy + ky).coerceIn(0, sh - 1)
                    val row = sy * sw
                    for (kx in -1..2) {
                        val w = wy * cubicWeight(fx - kx)
                        val sx = (ix + kx).coerceIn(0, sw - 1)
                        val p = src[row + sx]
                        accA += ((p ushr 24) and 0xFF) * w
                        accR += ((p ushr 16) and 0xFF) * w
                        accG += ((p ushr 8) and 0xFF) * w
                        accB += (p and 0xFF) * w
                        wSum += w
                    }
                }
                val inv = if (abs(wSum) > 1e-5f) 1f / wSum else 1f
                val a = (accA * inv + 0.5f).toInt().coerceIn(0, 255)
                val r = (accR * inv + 0.5f).toInt().coerceIn(0, 255)
                val g = (accG * inv + 0.5f).toInt().coerceIn(0, 255)
                val b = (accB * inv + 0.5f).toInt().coerceIn(0, 255)
                out[dy * dw + dx] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }

    private fun lanczos3(x: Float): Float {
        val ax = abs(x)
        if (ax < 1e-5f) return 1f
        if (ax >= 3f) return 0f
        val piX = (PI * ax).toFloat()
        return (sin(piX) / piX) * (sin(piX / 3f) / (piX / 3f))
    }

    private fun scaleLanczos(src: IntArray, sw: Int, sh: Int, dw: Int, dh: Int): IntArray {
        val out = IntArray(dw * dh)
        val sxRatio = sw.toFloat() / dw.coerceAtLeast(1)
        val syRatio = sh.toFloat() / dh.coerceAtLeast(1)
        for (dy in 0 until dh) {
            val gy = (dy + 0.5f) * syRatio - 0.5f
            val iy = kotlin.math.floor(gy.toDouble()).toInt()
            val fy = gy - iy
            for (dx in 0 until dw) {
                val gx = (dx + 0.5f) * sxRatio - 0.5f
                val ix = kotlin.math.floor(gx.toDouble()).toInt()
                val fx = gx - ix
                var accA = 0f; var accR = 0f; var accG = 0f; var accB = 0f; var wSum = 0f
                for (ky in -2..3) {
                    val wy = lanczos3(fy - ky)
                    if (abs(wy) < 1e-6f) continue
                    val sy = (iy + ky).coerceIn(0, sh - 1)
                    val row = sy * sw
                    for (kx in -2..3) {
                        val w = wy * lanczos3(fx - kx)
                        val sx = (ix + kx).coerceIn(0, sw - 1)
                        val p = src[row + sx]
                        accA += ((p ushr 24) and 0xFF) * w
                        accR += ((p ushr 16) and 0xFF) * w
                        accG += ((p ushr 8) and 0xFF) * w
                        accB += (p and 0xFF) * w
                        wSum += w
                    }
                }
                val inv = if (abs(wSum) > 1e-5f) 1f / wSum else 1f
                val a = (accA * inv + 0.5f).toInt().coerceIn(0, 255)
                val r = (accR * inv + 0.5f).toInt().coerceIn(0, 255)
                val g = (accG * inv + 0.5f).toInt().coerceIn(0, 255)
                val b = (accB * inv + 0.5f).toInt().coerceIn(0, 255)
                out[dy * dw + dx] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }

    private fun applySharpen(src: IntArray, w: Int, h: Int, amount: Float): IntArray {
        if (w < 3 || h < 3) return src
        val out = src.copyOf()
        val k = amount * 0.85f
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val c = src[row + x]
                val n = src[row - w + x]
                val s = src[row + w + x]
                val e = src[row + x + 1]
                val wp = src[row + x - 1]
                val ca = (c ushr 24) and 0xFF
                fun ch(shift: Int): Int {
                    val vc = ((c ushr shift) and 0xFF).toFloat()
                    val avg = (((n ushr shift) and 0xFF) + ((s ushr shift) and 0xFF) + ((e ushr shift) and 0xFF) + ((wp ushr shift) and 0xFF)) * 0.25f
                    return (vc + k * (vc - avg) + 0.5f).toInt().coerceIn(0, 255)
                }
                out[row + x] = (ca shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
            }
        }
        return out
    }

    private fun applyRec709InPlace(pixels: IntArray) {
        for (i in pixels.indices) {
            val p = pixels[i]
            val a = (p ushr 24) and 0xFF
            val r = (16 + (((p ushr 16) and 0xFF) * 219) / 255).coerceIn(16, 235)
            val g = (16 + (((p ushr 8) and 0xFF) * 219) / 255).coerceIn(16, 235)
            val b = (16 + ((p and 0xFF) * 219) / 255).coerceIn(16, 235)
            pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    private fun applyDebandDitherInPlace(pixels: IntArray, w: Int, h: Int) {
        val bayer4 = intArrayOf(-4, 0, -3, 1, 2, -2, 3, -1, -2, 2, -4, 0, 3, -1, 2, -2)
        for (y in 0 until h) {
            val row = y * w
            val bRow = (y and 3) shl 2
            for (x in 0 until w) {
                val idx = row + x
                val d = bayer4[bRow + (x and 3)]
                val p = pixels[idx]
                val a = (p ushr 24) and 0xFF
                val r = (((p ushr 16) and 0xFF) + d).coerceIn(0, 255)
                val g = (((p ushr 8) and 0xFF) + d).coerceIn(0, 255)
                val b = ((p and 0xFF) + d).coerceIn(0, 255)
                pixels[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }
}
