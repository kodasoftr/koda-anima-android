package com.kodanima.shared.manga

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure-Kotlin Manga Studio Pro extras shared across Android (`:app`), Windows, and Linux (`:desktop-app`):
 * - Radial Focus Lines (Shūchūsen) & Parallel Action Lines
 * - Balloon Tail triangle geometry
 * - Manga Font family presets
 */
enum class SharedMangaFontKind(val id: String, val labelPt: String) {
    SANS("SansSerif", "Mangá Clean (Sans)"),
    SERIF("Serif", "Narração Clássica (Serif)"),
    MONO("Monospaced", "SFX / Máquina (Mono)")
}

object SharedMangaExtras {

    /**
     * Computes radial focus lines converging around `(centerX, centerY)` in normalized 0..1 page coordinates.
     */
    fun computeRadialFocusLines(
        centerX: Float = 0.5f,
        centerY: Float = 0.5f,
        count: Int = 56,
        innerRadius: Float = 0.18f,
        outerRadius: Float = 0.78f
    ): List<FloatArray> {
        val safeCount = count.coerceIn(12, 160)
        val out = ArrayList<FloatArray>(safeCount)
        for (i in 0 until safeCount) {
            val angle = (i.toFloat() / safeCount) * (PI.toFloat() * 2f)
            val jitter = ((i * 19 % 11) - 5) * 0.015f
            val r0 = (innerRadius + jitter).coerceIn(0.06f, outerRadius - 0.05f)
            val r1 = outerRadius
            out.add(
                floatArrayOf(
                    centerX + cos(angle) * r0,
                    centerY + sin(angle) * r0,
                    centerX + cos(angle) * r1,
                    centerY + sin(angle) * r1
                )
            )
        }
        return out
    }

    /**
     * Computes balloon pointer tail triangle `(ax, ay, bx, by, tipX, tipY)` for left/right tails.
     */
    fun computeBalloonTailPoints(
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        tailDir: Int
    ): List<Pair<Float, Float>> {
        if (tailDir == 0) return emptyList()
        val cy = y + h * 0.85f
        val tipY = y + h + h * 0.34f
        return if (tailDir < 0) {
            listOf(x + w * 0.24f to cy, x + w * 0.42f to cy, x + w * 0.14f to tipY)
        } else {
            listOf(x + w * 0.58f to cy, x + w * 0.76f to cy, x + w * 0.86f to tipY)
        }
    }
}
