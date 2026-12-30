package com.kodanima.shared.manga

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure-Kotlin Manga layout generator, Koma splitter, screentone & speed-line geometry,
 * and 1-bit ink thresholding shared across Android (`:app`), Windows, and Linux (`:desktop-app`).
 */
object SharedMangaEngine {

    fun generateKomaTemplate(
        template: SharedMangaKomaTemplate,
        margin: Float = 0.05f,
        gutter: Float = 0.025f
    ): List<SharedKomaRect> {
        val m = margin.coerceIn(0.01f, 0.12f)
        val g = gutter.coerceIn(0.005f, 0.06f)
        val uw = 1f - m * 2f
        val uh = 1f - m * 2f
        return when (template) {
            SharedMangaKomaTemplate.SINGLE_SPLASH -> listOf(
                SharedKomaRect(m, m, uw, uh)
            )
            SharedMangaKomaTemplate.TWO_HORIZONTAL -> {
                val ph = (uh - g) * 0.5f
                listOf(
                    SharedKomaRect(m, m, uw, ph),
                    SharedKomaRect(m, m + ph + g, uw, ph)
                )
            }
            SharedMangaKomaTemplate.THREE_CLASSIC -> {
                val topH = (uh - g) * 0.44f
                val botH = uh - g - topH
                val halfW = (uw - g) * 0.5f
                listOf(
                    SharedKomaRect(m, m, uw, topH),
                    SharedKomaRect(m, m + topH + g, halfW, botH, SharedMangaTonePattern.DOTS.id, 0.28f),
                    SharedKomaRect(m + halfW + g, m + topH + g, halfW, botH)
                )
            }
            SharedMangaKomaTemplate.FOUR_YONKOMA -> {
                val ph = (uh - g * 3f) / 4f
                List(4) { i -> SharedKomaRect(m, m + i * (ph + g), uw, ph) }
            }
            SharedMangaKomaTemplate.FIVE_ACTION -> {
                val r1H = (uh - g * 2f) * 0.28f
                val r2H = (uh - g * 2f) * 0.38f
                val r3H = uh - g * 2f - r1H - r2H
                val wHalf = (uw - g) * 0.5f
                val wWide = (uw - g) * 0.62f
                val wNarrow = uw - g - wWide
                listOf(
                    SharedKomaRect(m, m, wWide, r1H),
                    SharedKomaRect(m + wWide + g, m, wNarrow, r1H, SharedMangaTonePattern.SPEED_LINES.id, 0.35f),
                    SharedKomaRect(m, m + r1H + g, uw, r2H),
                    SharedKomaRect(m, m + r1H + r2H + g * 2f, wHalf, r3H, SharedMangaTonePattern.DOTS.id, 0.25f),
                    SharedKomaRect(m + wHalf + g, m + r1H + r2H + g * 2f, wHalf, r3H)
                )
            }
            SharedMangaKomaTemplate.SIX_GRID -> {
                val pw = (uw - g) * 0.5f
                val ph = (uh - g * 2f) / 3f
                val out = ArrayList<SharedKomaRect>(6)
                for (r in 0 until 3) {
                    for (c in 0 until 2) {
                        out.add(SharedKomaRect(m + c * (pw + g), m + r * (ph + g), pw, ph))
                    }
                }
                out
            }
        }
    }

    fun splitPanelHorizontally(panel: SharedKomaRect, gutter: Float = 0.02f): Pair<SharedKomaRect, SharedKomaRect> {
        val g = gutter.coerceIn(0.004f, panel.h * 0.25f)
        val topH = (panel.h - g) * 0.5f
        return Pair(
            panel.copy(h = topH),
            panel.copy(y = panel.y + topH + g, h = topH)
        )
    }

    fun splitPanelVertically(panel: SharedKomaRect, gutter: Float = 0.02f): Pair<SharedKomaRect, SharedKomaRect> {
        val g = gutter.coerceIn(0.004f, panel.w * 0.25f)
        val leftW = (panel.w - g) * 0.5f
        return Pair(
            panel.copy(w = leftW),
            panel.copy(x = panel.x + leftW + g, w = leftW)
        )
    }

    /**
     * Generates radial speed-line segments inside a normalized rectangle (cx,cy -> rim).
     */
    fun computeSpeedLineSegments(
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        density: Float
    ): List<FloatArray> {
        val count = (16 + (density.coerceIn(0.05f, 1f) * 32f).toInt()).coerceIn(12, 64)
        val cx = x + w * 0.5f
        val cy = y + h * 0.5f
        val innerR = min(w, h) * 0.26f
        val outerR = maxOf(w, h) * 0.72f
        val out = ArrayList<FloatArray>(count)
        for (i in 0 until count) {
            val ang = (i.toDouble() / count.toDouble()) * PI * 2.0
            val jitter = if (i % 2 == 0) 0.88f else 1.04f
            val ca = cos(ang).toFloat()
            val sa = sin(ang).toFloat()
            val x0 = (cx + ca * innerR * jitter).coerceIn(x, x + w)
            val y0 = (cy + sa * innerR * jitter).coerceIn(y, y + h)
            val x1 = (cx + ca * outerR).coerceIn(x, x + w)
            val y1 = (cy + sa * outerR).coerceIn(y, y + h)
            out.add(floatArrayOf(x0, y0, x1, y1))
        }
        return out
    }

    /**
     * Converts any ARGB color to crisp 1-bit manga ink (black or white) using Rec.709 luminance.
     */
    fun threshold1BitInk(argb: Int, threshold: Float = 0.55f): Int {
        val a = (argb ushr 24) and 0xFF
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
        return if (lum >= threshold) (a shl 24) or 0x00FFFFFF else (a shl 24)
    }

    /**
     * Computes polygon outline vertices for burst/shout speech balloons.
     */
    fun computeBurstBalloonPoints(
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        spikes: Int = 14
    ): List<Pair<Float, Float>> {
        val total = spikes * 2
        return List(total) { i ->
            val ang = (i.toDouble() / total.toDouble()) * PI * 2.0
            val scale = if (i % 2 == 0) 1.0f else 0.76f
            Pair(cx + (cos(ang) * rx * scale).toFloat(), cy + (sin(ang) * ry * scale).toFloat())
        }
    }
}
