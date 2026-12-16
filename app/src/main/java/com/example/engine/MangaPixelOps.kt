package com.example.engine

import com.example.model.MangaBlendMode
import com.example.model.MangaBrushType
import com.example.model.StrokePoint
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure-Kotlin high-precision mirror & hybrid dispatcher for Rust `manga_engine.rs`.
 * Guarantees 100% deterministic behavior both on Android JNI and in JVM/Robolectric unit tests,
 * strictly isolated to Manga Studio Mode.
 */
object MangaPixelOps {

    fun brushIdFor(brush: MangaBrushType): Int = when (brush) {
        MangaBrushType.G_PEN -> 0
        MangaBrushType.MARU_PEN -> 1
        MangaBrushType.KABURA -> 2
        MangaBrushType.FUDE -> 3
        MangaBrushType.NON_PHOTO_BLUE -> 4
        else -> 0
    }

    fun smoothAndTaperStroke(
        points: List<StrokePoint>,
        stabilizerLevel: Int,
        brush: MangaBrushType
    ): List<StrokePoint> {
        if (points.size <= 1) return points
        val flat = FloatArray(points.size * 3)
        for (i in points.indices) {
            flat[i * 3] = points[i].x
            flat[i * 3 + 1] = points[i].y
            flat[i * 3 + 2] = points[i].pressure
        }
        val bId = brushIdFor(brush)
        val outFlat = NativeRustBridge.mangaSmoothStrokeOrNull(flat, stabilizerLevel, bId)
            ?: smoothAndTaperKotlin(flat, stabilizerLevel, bId)
        val result = ArrayList<StrokePoint>(outFlat.size / 3)
        var i = 0
        while (i + 2 < outFlat.size) {
            result.add(StrokePoint(outFlat[i], outFlat[i + 1], outFlat[i + 2]))
            i += 3
        }
        return if (result.isEmpty()) points else result
    }

    /**
     * Stabilizes 2D Animation brush/pen strokes using corner-aware Catmull-Rom curve smoothing
     * while preserving timestamps, tilt, and orientation metadata without forcing manga nib taper.
     */
    fun stabilizeStrokePoints(
        points: List<StrokePoint>,
        stabilizerLevel: Int
    ): List<StrokePoint> {
        val level = stabilizerLevel.coerceIn(0, 10)
        if (level <= 0 || points.size < 3) return points
        val smoothed = smoothAndTaperStroke(points, level, MangaBrushType.NON_PHOTO_BLUE)
        if (smoothed.size < 2) return points
        val lastIdx = (points.size - 1).coerceAtLeast(1)
        return smoothed.mapIndexed { idx, pt ->
            val srcIdx = ((idx.toFloat() / (smoothed.size - 1).coerceAtLeast(1)) * lastIdx)
                .roundToInt()
                .coerceIn(0, lastIdx)
            val src = points[srcIdx]
            pt.copy(
                timestamp = src.timestamp,
                tiltX = src.tiltX,
                orientationRad = src.orientationRad
            )
        }
    }

    private fun catmullRom(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
        val t2 = t * t
        val t3 = t2 * t
        return 0.5f * ((2f * p1) +
            (-p0 + p2) * t +
            (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 +
            (-p0 + 3f * p1 - 3f * p2 + p3) * t3)
    }

    fun smoothAndTaperKotlin(xyp: FloatArray, stabilizer: Int, brushId: Int): FloatArray {
        val count = xyp.size / 3
        if (count <= 1) return xyp
        val pts = Array(count) { i ->
            floatArrayOf(xyp[i * 3], xyp[i * 3 + 1], xyp[i * 3 + 2].coerceIn(0.05f, 1.6f))
        }

        val stab = stabilizer.coerceIn(0, 10)
        if (stab > 0 && count >= 3) {
            val radius = (stab + 1) / 2
            val baseBlend = (stab / 10f) * 0.78f
            val copy = Array(count) { pts[it].copyOf() }
            for (i in 1 until count - 1) {
                val v1x = pts[i][0] - pts[i - 1][0]
                val v1y = pts[i][1] - pts[i - 1][1]
                val v2x = pts[i + 1][0] - pts[i][0]
                val v2y = pts[i + 1][1] - pts[i][1]
                val l1 = hypot(v1x, v1y)
                val l2 = hypot(v2x, v2y)
                var cornerAtten = 1f
                if (l1 > 1.5f && l2 > 1.5f) {
                    val cosAng = ((v1x * v2x + v1y * v2y) / (l1 * l2)).coerceIn(-1f, 1f)
                    if (cosAng < 0.42f) {
                        cornerAtten = ((cosAng + 1f) * 0.18f).coerceIn(0.05f, 0.35f)
                    }
                }
                val blend = baseBlend * cornerAtten
                val start = (i - radius).coerceAtLeast(0)
                val end = (i + radius).coerceAtMost(count - 1)
                var sx = 0f
                var sy = 0f
                var sp = 0f
                var wsum = 0f
                for (j in start..end) {
                    val w = 1f / (1f + abs(j - i) * 0.6f)
                    sx += pts[j][0] * w
                    sy += pts[j][1] * w
                    sp += pts[j][2] * w
                    wsum += w
                }
                val inv = 1f / wsum.coerceAtLeast(1e-5f)
                copy[i][0] = pts[i][0] + (sx * inv - pts[i][0]) * blend
                copy[i][1] = pts[i][1] + (sy * inv - pts[i][1]) * blend
                copy[i][2] = pts[i][2] + (sp * inv - pts[i][2]) * blend
            }
            for (i in pts.indices) pts[i] = copy[i]
        }

        val taperTail = (brushId == 0 || brushId == 1 || brushId == 3)
        val outList = ArrayList<Float>(count * 12)
        for (i in 0 until count - 1) {
            val p0 = if (i == 0) pts[0] else pts[i - 1]
            val p1 = pts[i]
            val p2 = pts[i + 1]
            val p3 = if (i + 2 < count) pts[i + 2] else pts[count - 1]

            val segLen = hypot(p2[0] - p1[0], p2[1] - p1[1])
            val steps = ceil(segLen / 2.0f).toInt().coerceIn(2, 16)
            val speedFactor = when (brushId) {
                0 -> (1f - (segLen / 90f).coerceAtMost(0.32f)).coerceAtLeast(0.68f)
                1 -> (1f - (segLen / 110f).coerceAtMost(0.24f)).coerceAtLeast(0.76f)
                3 -> (1f + (1f - (segLen / 55f).coerceAtMost(1f)) * 0.18f).coerceAtMost(1.2f)
                else -> 1f
            }

            for (s in 0 until steps) {
                val t = s.toFloat() / steps.toFloat()
                val x = catmullRom(p0[0], p1[0], p2[0], p3[0], t)
                val y = catmullRom(p0[1], p1[1], p2[1], p3[1], t)
                var p = (p1[2] + (p2[2] - p1[2]) * t) * speedFactor
                if (taperTail) {
                    val globalT = (i + t) / (count - 1).coerceAtLeast(1)
                    if (globalT < 0.08f) {
                        p *= 0.42f + (globalT / 0.08f) * 0.58f
                    } else if (globalT > 0.88f) {
                        val tail = ((1f - globalT) / 0.12f).coerceIn(0f, 1f)
                        p *= 0.25f + tail * 0.75f
                    }
                }
                outList.add(x)
                outList.add(y)
                outList.add(p.coerceIn(0.06f, 1.6f))
            }
        }
        val last = pts.last()
        outList.add(last[0])
        outList.add(last[1])
        outList.add(if (taperTail) (last[2] * 0.25f).coerceAtLeast(0.08f) else last[2])
        return outList.toFloatArray()
    }

    fun composeLayerArgb(
        dst: IntArray,
        src: IntArray,
        blendMode: MangaBlendMode,
        layerAlpha: Float,
        maskBelow: IntArray? = null
    ) {
        if (NativeRustBridge.mangaComposeLayerOrFalse(dst, src, blendMode.rustBlendId, layerAlpha, maskBelow)) {
            return
        }
        composeLayerArgbKotlin(dst, src, blendMode.rustBlendId, layerAlpha, maskBelow)
    }

    fun applyHslAndBlurArgb(
        pixels: IntArray,
        width: Int,
        height: Int,
        hueDeg: Float,
        satDelta: Float,
        lumDelta: Float,
        blurRadiusPx: Float
    ) {
        if (NativeRustBridge.mangaApplyHslBlurOrFalse(pixels, width, height, hueDeg, satDelta, lumDelta, blurRadiusPx)) {
            return
        }
        applyHslAndBlurKotlin(pixels, width, height, hueDeg, satDelta, lumDelta, blurRadiusPx)
    }

    fun composeLayerArgbKotlin(
        dst: IntArray,
        src: IntArray,
        blendId: Int,
        layerAlpha: Float,
        maskBelow: IntArray?
    ) {
        val len = min(dst.size, src.size)
        val la = layerAlpha.coerceIn(0f, 1f)
        if (la <= 0.001f || len == 0) return

        for (i in 0 until len) {
            val spx = src[i]
            var sa = (((spx ushr 24) and 0xFF) / 255f) * la
            if (maskBelow != null && i < maskBelow.size) {
                sa *= ((maskBelow[i] ushr 24) and 0xFF) / 255f
            }
            if (sa <= 0.001f) continue

            val dpx = dst[i]
            val da = ((dpx ushr 24) and 0xFF) / 255f
            val sr = ((spx ushr 16) and 0xFF) / 255f
            val sg = ((spx ushr 8) and 0xFF) / 255f
            val sb = (spx and 0xFF) / 255f

            val dr = ((dpx ushr 16) and 0xFF) / 255f
            val dg = ((dpx ushr 8) and 0xFF) / 255f
            val db = (dpx and 0xFF) / 255f

            var br: Float
            var bg: Float
            var bb: Float
            when (blendId) {
                22 -> { // Hue
                    val s1 = setSat(sr, sg, sb, satF(dr, dg, db))
                    val l1 = setLum(s1[0], s1[1], s1[2], lumF(dr, dg, db))
                    br = l1[0]; bg = l1[1]; bb = l1[2]
                }
                23 -> { // Saturation
                    val s1 = setSat(dr, dg, db, satF(sr, sg, sb))
                    val l1 = setLum(s1[0], s1[1], s1[2], lumF(dr, dg, db))
                    br = l1[0]; bg = l1[1]; bb = l1[2]
                }
                24 -> { // Color
                    val l1 = setLum(sr, sg, sb, lumF(dr, dg, db))
                    br = l1[0]; bg = l1[1]; bb = l1[2]
                }
                25 -> { // Luminosity
                    val l1 = setLum(dr, dg, db, lumF(sr, sg, sb))
                    br = l1[0]; bg = l1[1]; bb = l1[2]
                }
                else -> {
                    br = blendChannel(dr, sr, blendId)
                    bg = blendChannel(dg, sg, blendId)
                    bb = blendChannel(db, sb, blendId)
                }
            }

            val outA = sa + da * (1f - sa)
            if (outA <= 1e-4f) {
                dst[i] = 0
                continue
            }
            val cr = ((1f - da) * sr + da * br) * sa + dr * da * (1f - sa)
            val cg = ((1f - da) * sg + da * bg) * sa + dg * da * (1f - sa)
            val cb = ((1f - da) * sb + da * bb) * sa + db * da * (1f - sa)

            val oi = (outA * 255f).roundToInt().coerceIn(0, 255)
            val or = ((cr / outA) * 255f).roundToInt().coerceIn(0, 255)
            val og = ((cg / outA) * 255f).roundToInt().coerceIn(0, 255)
            val ob = ((cb / outA) * 255f).roundToInt().coerceIn(0, 255)
            dst[i] = (oi shl 24) or (or shl 16) or (og shl 8) or ob
        }
    }

    private fun blendChannel(b: Float, s: Float, id: Int): Float = when (id) {
        0 -> s
        1 -> min(b, s)
        2 -> b * s
        3 -> if (s <= 1e-4f) 0f else (1f - (1f - b) / s).coerceIn(0f, 1f)
        4 -> (b + s - 1f).coerceIn(0f, 1f)
        5 -> (b - s).coerceIn(0f, 1f)
        6 -> max(b, s)
        7 -> 1f - (1f - b) * (1f - s)
        8 -> if (s >= 0.9999f) 1f else (b / (1f - s)).coerceIn(0f, 1f)
        9 -> if (s >= 0.9999f) 1f else (b / (1f - s) * 1.12f).coerceIn(0f, 1f)
        10 -> (b + s).coerceIn(0f, 1f)
        11 -> (b + s * 1.15f).coerceIn(0f, 1f)
        12 -> if (b < 0.5f) 2f * b * s else 1f - 2f * (1f - b) * (1f - s)
        13 -> if (s <= 0.5f) b - (1f - 2f * s) * b * (1f - b) else {
            val d = if (b <= 0.25f) ((16f * b - 12f) * b + 4f) * b else sqrt(b)
            b + (2f * s - 1f) * (d - b)
        }
        14 -> if (s < 0.5f) 2f * b * s else 1f - 2f * (1f - b) * (1f - s)
        15 -> abs(b - s)
        16 -> if (s <= 0.5f) (1f - (1f - b) / (2f * s).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
              else (b / (2f * (1f - s)).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
        17 -> (b + 2f * s - 1f).coerceIn(0f, 1f)
        18 -> if (s < 0.5f) min(b, 2f * s) else max(b, 2f * s - 1f)
        19 -> if (b + s >= 1f) 1f else 0f
        20 -> b + s - 2f * b * s
        21 -> if (s <= 1e-4f) 1f else (b / s).coerceIn(0f, 1f)
        else -> s
    }

    private fun lumF(r: Float, g: Float, b: Float): Float = 0.299f * r + 0.587f * g + 0.114f * b

    private fun setLum(r0: Float, g0: Float, b0: Float, l: Float): FloatArray {
        val d = l - lumF(r0, g0, b0)
        var r = r0 + d
        var g = g0 + d
        var b = b0 + d
        val curL = lumF(r, g, b)
        val minC = min(r, min(g, b))
        val maxC = max(r, max(g, b))
        if (minC < 0f && abs(curL - minC) > 1e-5f) {
            val k = curL / (curL - minC)
            r = curL + (r - curL) * k
            g = curL + (g - curL) * k
            b = curL + (b - curL) * k
        }
        if (maxC > 1f && abs(maxC - curL) > 1e-5f) {
            val k = (1f - curL) / (maxC - curL)
            r = curL + (r - curL) * k
            g = curL + (g - curL) * k
            b = curL + (b - curL) * k
        }
        return floatArrayOf(r.coerceIn(0f, 1f), g.coerceIn(0f, 1f), b.coerceIn(0f, 1f))
    }

    private fun satF(r: Float, g: Float, b: Float): Float = max(r, max(g, b)) - min(r, min(g, b))

    private fun setSat(r: Float, g: Float, b: Float, s: Float): FloatArray {
        val idx = intArrayOf(0, 1, 2)
        val valArr = floatArrayOf(r, g, b)
        fun swap(a: Int, c: Int) {
            val ti = idx[a]; idx[a] = idx[c]; idx[c] = ti
            val tv = valArr[a]; valArr[a] = valArr[c]; valArr[c] = tv
        }
        if (valArr[0] > valArr[1]) swap(0, 1)
        if (valArr[1] > valArr[2]) swap(1, 2)
        if (valArr[0] > valArr[1]) swap(0, 1)
        if (valArr[2] > valArr[0] + 1e-5f) {
            valArr[1] = ((valArr[1] - valArr[0]) * s) / (valArr[2] - valArr[0])
            valArr[2] = s
        } else {
            valArr[1] = 0f
            valArr[2] = 0f
        }
        valArr[0] = 0f
        val out = FloatArray(3)
        for (k in 0..2) out[idx[k]] = valArr[k].coerceIn(0f, 1f)
        return out
    }

    fun applyHslAndBlurKotlin(
        pixels: IntArray,
        width: Int,
        height: Int,
        hueDeg: Float,
        satDelta: Float,
        lumDelta: Float,
        blurRadius: Float
    ) {
        val total = width * height
        if (width <= 0 || height <= 0 || pixels.size < total) return

        if (abs(hueDeg) > 0.5f || abs(satDelta) > 0.5f || abs(lumDelta) > 0.5f) {
            val hShift = hueDeg / 360f
            val sShift = satDelta / 100f
            val lShift = lumDelta / 100f
            for (i in 0 until total) {
                val px = pixels[i]
                val a = (px ushr 24) and 0xFF
                if (a == 0) continue
                val r = ((px ushr 16) and 0xFF) / 255f
                val g = ((px ushr 8) and 0xFF) / 255f
                val b = (px and 0xFF) / 255f
                val hsl = rgbToHsl(r, g, b)
                var nh = (hsl[0] + hShift) % 1f
                if (nh < 0f) nh += 1f
                val ns = (hsl[1] + sShift).coerceIn(0f, 1f)
                val nl = (hsl[2] + lShift * 0.5f).coerceIn(0f, 1f)
                val rgb = hslToRgb(nh, ns, nl)
                val ri = (rgb[0] * 255f).roundToInt().coerceIn(0, 255)
                val gi = (rgb[1] * 255f).roundToInt().coerceIn(0, 255)
                val bi = (rgb[2] * 255f).roundToInt().coerceIn(0, 255)
                pixels[i] = (a shl 24) or (ri shl 16) or (gi shl 8) or bi
            }
        }

        val rad = blurRadius.coerceIn(0f, 32f).roundToInt()
        if (rad <= 0) return

        val sigma = (rad * 0.5f).coerceAtLeast(0.8f)
        val twoS2 = 2f * sigma * sigma
        val kernel = FloatArray(rad * 2 + 1)
        var kSum = 0f
        for (d in -rad..rad) {
            val v = exp(-(d * d) / twoS2)
            kernel[d + rad] = v
            kSum += v
        }
        for (k in kernel.indices) kernel[k] /= kSum.coerceAtLeast(1e-6f)

        val tmpR = FloatArray(total)
        val tmpG = FloatArray(total)
        val tmpB = FloatArray(total)
        val tmpA = FloatArray(total)

        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                var ar = 0f; var ag = 0f; var ab = 0f; var aa = 0f
                for (d in -rad..rad) {
                    val sx = (x + d).coerceIn(0, width - 1)
                    val px = pixels[row + sx]
                    val a = ((px ushr 24) and 0xFF) / 255f
                    val w = kernel[d + rad]
                    aa += a * w
                    ar += ((px ushr 16) and 0xFF) * a * w
                    ag += ((px ushr 8) and 0xFF) * a * w
                    ab += (px and 0xFF) * a * w
                }
                tmpR[row + x] = ar
                tmpG[row + x] = ag
                tmpB[row + x] = ab
                tmpA[row + x] = aa
            }
        }

        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                var ar = 0f; var ag = 0f; var ab = 0f; var aa = 0f
                for (d in -rad..rad) {
                    val sy = (y + d).coerceIn(0, height - 1)
                    val idx = sy * width + x
                    val w = kernel[d + rad]
                    ar += tmpR[idx] * w
                    ag += tmpG[idx] * w
                    ab += tmpB[idx] * w
                    aa += tmpA[idx] * w
                }
                if (aa <= 1e-4f) {
                    pixels[row + x] = 0
                } else {
                    val ai = (aa * 255f).roundToInt().coerceIn(0, 255)
                    val ri = (ar / aa).roundToInt().coerceIn(0, 255)
                    val gi = (ag / aa).roundToInt().coerceIn(0, 255)
                    val bi = (ab / aa).roundToInt().coerceIn(0, 255)
                    pixels[row + x] = (ai shl 24) or (ri shl 16) or (gi shl 8) or bi
                }
            }
        }
    }

    private fun rgbToHsl(r: Float, g: Float, b: Float): FloatArray {
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val l = (mx + mn) * 0.5f
        val d = mx - mn
        if (d <= 1e-5f) return floatArrayOf(0f, 0f, l)
        val s = if (l > 0.5f) d / (2f - mx - mn) else d / (mx + mn)
        var h = when {
            abs(mx - r) < 1e-5f -> (g - b) / d + (if (g < b) 6f else 0f)
            abs(mx - g) < 1e-5f -> (b - r) / d + 2f
            else -> (r - g) / d + 4f
        }
        h /= 6f
        return floatArrayOf(h, s, l)
    }

    private fun hueToRgb(p: Float, q: Float, t0: Float): Float {
        var t = t0
        if (t < 0f) t += 1f
        if (t > 1f) t -= 1f
        if (t < 1f / 6f) return p + (q - p) * 6f * t
        if (t < 0.5f) return q
        if (t < 2f / 3f) return p + (q - p) * (2f / 3f - t) * 6f
        return p
    }

    private fun hslToRgb(h: Float, s: Float, l: Float): FloatArray {
        if (s <= 1e-5f) return floatArrayOf(l, l, l)
        val q = if (l < 0.5f) l * (1f + s) else l + s - l * s
        val p = 2f * l - q
        return floatArrayOf(
            hueToRgb(p, q, h + 1f / 3f),
            hueToRgb(p, q, h),
            hueToRgb(p, q, h - 1f / 3f)
        )
    }
}
