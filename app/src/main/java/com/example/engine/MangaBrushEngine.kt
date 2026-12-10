package com.example.engine

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.example.model.MangaBrushType
import com.example.model.StrokePoint
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Dedicated Manga & Ink Brush Engine:
 * - G-Pen, Maru-Pen, Kabura, Fude
 * - Non-Photo Blue Sketch Pencil
 * - Parallel Hatching (`HACHURA_PARALELA`)
 * - Page-locked Screen Tone (`RETICULA_LPI`): dots computed on deterministic page-world coordinates
 *   so halftone patterns NEVER swim when panning or zooming the canvas!
 * - Parallel & Radial Speed Lines (`LINHAS_VELOCIDADE_PARALELA`, `LINHAS_VELOCIDADE_RADIAL`)
 * - True 1-bit crisp monochrome ink mode (`oneBitInk = true` disables AA and snaps color/alpha).
 */
object MangaBrushEngine {

    /**
     * Resolves deterministic world-locked halftone dot spacing in page pixels from LPI & DPI.
     */
    fun halftoneCellSpacingPx(lpi: Float, pageDpi: Int = 300): Float {
        val safeLpi = lpi.coerceIn(15f, 120f)
        val safeDpi = pageDpi.coerceIn(72, 1200)
        return (safeDpi.toFloat() / safeLpi).coerceIn(4f, 48f)
    }

    /**
     * Checks whether a page-space point `(worldX, worldY)` hits a page-locked 45-degree rotated
     * halftone screen tone dot with given density `[0.05..0.95]`.
     * Pure deterministic world math: immune to camera zoom or pan!
     */
    fun isWorldHalftoneDot(
        worldX: Float,
        worldY: Float,
        lpi: Float = 60f,
        density: Float = 0.35f,
        pageDpi: Int = 300
    ): Boolean {
        val spacing = halftoneCellSpacingPx(lpi, pageDpi)
        // Rotate by 45 deg into screen-tone lattice coordinates
        val invSqrt2 = 0.70710677f
        val u = (worldX + worldY) * invSqrt2
        val v = (-worldX + worldY) * invSqrt2
        val cellU = (u / spacing).roundToInt() * spacing
        val cellV = (v / spacing).roundToInt() * spacing
        val dist = hypot(u - cellU, v - cellV)
        val dotRadius = spacing * 0.56f * density.coerceIn(0.05f, 0.95f)
        return dist <= dotRadius
    }

    fun resolveEffectiveInkColor(
        brush: MangaBrushType,
        baseColorArgb: Long,
        oneBitInk: Boolean
    ): Int {
        if (brush == MangaBrushType.NON_PHOTO_BLUE) {
            return 0xFF3FA9F5.toInt()
        }
        val raw = baseColorArgb.toInt()
        if (!oneBitInk) return raw
        val r = Color.red(raw)
        val g = Color.green(raw)
        val b = Color.blue(raw)
        val lum = (0.299f * r + 0.587f * g + 0.114f * b)
        val a = if (Color.alpha(raw) >= 128) 255 else 0
        return if (lum < 128f) Color.argb(a, 0, 0, 0) else Color.argb(a, 255, 255, 255)
    }

    fun renderMangaStroke(
        canvas: Canvas,
        points: List<StrokePoint>,
        brush: MangaBrushType,
        baseColorArgb: Long,
        brushSizePx: Float,
        opacity: Float,
        oneBitInk: Boolean = false,
        halftoneLpi: Float = 60f,
        pageDpi: Int = 300
    ) {
        if (points.isEmpty()) return
        val inkColor = resolveEffectiveInkColor(brush, baseColorArgb, oneBitInk)
        val paint = Paint().apply {
            isAntiAlias = !oneBitInk && brush != MangaBrushType.RETICULA_LPI
            isDither = !oneBitInk
            color = inkColor
            alpha = if (oneBitInk) 255 else (opacity.coerceIn(0.02f, 1f) * 255f).roundToInt()
            strokeCap = when (brush) {
                MangaBrushType.KABURA -> Paint.Cap.SQUARE
                else -> Paint.Cap.ROUND
            }
            strokeJoin = Paint.Join.ROUND
            style = Paint.Style.STROKE
        }

        when (brush) {
            MangaBrushType.G_PEN,
            MangaBrushType.MARU_PEN,
            MangaBrushType.KABURA,
            MangaBrushType.FUDE,
            MangaBrushType.NON_PHOTO_BLUE -> {
                drawPressureInkStroke(canvas, points, brush, brushSizePx, paint, oneBitInk)
            }
            MangaBrushType.HACHURA_PARALELA -> {
                drawParallelHatching(canvas, points, brushSizePx, paint)
            }
            MangaBrushType.RETICULA_LPI -> {
                drawWorldLockedHalftone(
                    canvas = canvas,
                    points = points,
                    brushSizePx = brushSizePx,
                    inkColor = inkColor,
                    opacity = if (oneBitInk) 1f else opacity,
                    lpi = halftoneLpi,
                    pageDpi = pageDpi,
                    oneBitInk = oneBitInk
                )
            }
            MangaBrushType.LINHAS_VELOCIDADE_PARALELA -> {
                drawParallelSpeedLines(canvas, points, brushSizePx, paint)
            }
            MangaBrushType.LINHAS_VELOCIDADE_RADIAL -> {
                drawRadialSpeedLines(canvas, points, brushSizePx, paint)
            }
        }
    }

    private fun drawPressureInkStroke(
        canvas: Canvas,
        points: List<StrokePoint>,
        brush: MangaBrushType,
        baseSize: Float,
        paint: Paint,
        oneBitInk: Boolean
    ) {
        val minFactor = when (brush) {
            MangaBrushType.G_PEN -> 0.12f
            MangaBrushType.MARU_PEN -> 0.08f
            MangaBrushType.KABURA -> 0.45f
            MangaBrushType.FUDE -> 0.18f
            MangaBrushType.NON_PHOTO_BLUE -> 0.55f
            else -> 0.35f
        }
        val maxScale = when (brush) {
            MangaBrushType.MARU_PEN -> 0.65f
            MangaBrushType.FUDE -> 1.65f
            MangaBrushType.NON_PHOTO_BLUE -> 0.85f
            else -> 1.0f
        }
        if (points.size == 1) {
            val p = points[0]
            val r = (baseSize * maxScale * p.pressure.coerceIn(minFactor, 1.5f)) * 0.5f
            val dotPaint = Paint(paint).apply { style = Paint.Style.FILL }
            canvas.drawCircle(p.x, p.y, r.coerceAtLeast(if (oneBitInk) 1f else 0.6f), dotPaint)
            return
        }
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            val avgP = ((a.pressure + b.pressure) * 0.5f).coerceIn(minFactor, 1.6f)
            val width = (baseSize * maxScale * avgP).coerceAtLeast(if (oneBitInk) 1f else 0.5f)
            paint.strokeWidth = width
            canvas.drawLine(a.x, a.y, b.x, b.y, paint)
        }
    }

    private fun drawParallelHatching(
        canvas: Canvas,
        points: List<StrokePoint>,
        brushSizePx: Float,
        basePaint: Paint
    ) {
        val hatchPaint = Paint(basePaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = (brushSizePx * 0.14f).coerceIn(1f, 3.5f)
        }
        val halfLen = (brushSizePx * 0.75f).coerceAtLeast(8f)
        val stepSpacing = (brushSizePx * 0.32f).coerceIn(4f, 18f)
        var acc = stepSpacing
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            val segLen = hypot(b.x - a.x, b.y - a.y)
            if (segLen < 0.5f) continue
            val angle = atan2(b.y - a.y, b.x - a.x)
            val hatchAngle = angle + Math.PI.toFloat() * 0.38f
            val hx = cos(hatchAngle) * halfLen
            val hy = sin(hatchAngle) * halfLen
            var traveled = 0f
            while (traveled <= segLen) {
                val rem = stepSpacing - acc
                if (traveled + rem <= segLen) {
                    traveled += rem
                    val t = traveled / segLen
                    val cx = a.x + (b.x - a.x) * t
                    val cy = a.y + (b.y - a.y) * t
                    canvas.drawLine(cx - hx, cy - hy, cx + hx, cy + hy, hatchPaint)
                    acc = 0f
                } else {
                    acc += segLen - traveled
                    break
                }
            }
        }
    }

    private fun drawWorldLockedHalftone(
        canvas: Canvas,
        points: List<StrokePoint>,
        brushSizePx: Float,
        inkColor: Int,
        opacity: Float,
        lpi: Float,
        pageDpi: Int,
        oneBitInk: Boolean
    ) {
        val spacing = halftoneCellSpacingPx(lpi, pageDpi)
        val dotRadius = (spacing * 0.28f * opacity.coerceIn(0.25f, 1f)).coerceAtLeast(1f)
        val radius = (brushSizePx * 0.75f).coerceAtLeast(6f)
        val minX = points.minOf { it.x } - radius
        val maxX = points.maxOf { it.x } + radius
        val minY = points.minOf { it.y } - radius
        val maxY = points.maxOf { it.y } + radius

        val dotPaint = Paint().apply {
            isAntiAlias = !oneBitInk
            style = Paint.Style.FILL
            color = inkColor
            alpha = if (oneBitInk) 255 else (opacity.coerceIn(0.15f, 1f) * 255f).roundToInt()
        }

        val invSqrt2 = 0.70710677f
        val brushPath = Path()
        if (points.size == 1) {
            brushPath.addCircle(points[0].x, points[0].y, radius, Path.Direction.CW)
        } else {
            for (p in points) {
                brushPath.addCircle(p.x, p.y, radius, Path.Direction.CW)
            }
        }

        canvas.save()
        canvas.clipPath(brushPath)

        // Step across world-locked 45-deg halftone lattice intersecting stroke bounding box
        val step = spacing * 0.9f
        var wx = (minX / step).toInt() * step
        while (wx <= maxX + step) {
            var wy = (minY / step).toInt() * step
            while (wy <= maxY + step) {
                if (isWorldHalftoneDot(wx, wy, lpi = lpi, density = 0.42f, pageDpi = pageDpi)) {
                    // Draw dot centered at exact lattice center in world coordinates
                    val u = (wx + wy) * invSqrt2
                    val v = (-wx + wy) * invSqrt2
                    val cu = (u / spacing).roundToInt() * spacing
                    val cv = (v / spacing).roundToInt() * spacing
                    val cx = (cu - cv) * invSqrt2
                    val cy = (cu + cv) * invSqrt2
                    if (abs(cx - wx) <= step && abs(cy - wy) <= step) {
                        canvas.drawCircle(cx, cy, dotRadius, dotPaint)
                    }
                }
                wy += step
            }
            wx += step
        }
        canvas.restore()
    }

    private fun drawParallelSpeedLines(
        canvas: Canvas,
        points: List<StrokePoint>,
        brushSizePx: Float,
        basePaint: Paint
    ) {
        if (points.size < 2) return
        val linePaint = Paint(basePaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = (brushSizePx * 0.12f).coerceIn(1f, 3f)
        }
        val spread = (brushSizePx * 1.1f).coerceAtLeast(14f)
        val angle = atan2(points.last().y - points.first().y, points.last().x - points.first().x)
        val nx = -sin(angle)
        val ny = cos(angle)
        val offsets = floatArrayOf(-spread, -spread * 0.5f, 0f, spread * 0.5f, spread)
        for ((idx, off) in offsets.withIndex()) {
            val path = Path()
            val inset = (idx % 2) * (points.size / 6).coerceAtLeast(0)
            val start = inset.coerceIn(0, points.lastIndex)
            val end = (points.lastIndex - inset).coerceIn(start, points.lastIndex)
            path.moveTo(points[start].x + nx * off, points[start].y + ny * off)
            for (i in (start + 1)..end) {
                path.lineTo(points[i].x + nx * off, points[i].y + ny * off)
            }
            canvas.drawPath(path, linePaint)
        }
    }

    private fun drawRadialSpeedLines(
        canvas: Canvas,
        points: List<StrokePoint>,
        brushSizePx: Float,
        basePaint: Paint
    ) {
        val cx = points.sumOf { it.x.toDouble() }.toFloat() / points.size
        val cy = points.sumOf { it.y.toDouble() }.toFloat() / points.size
        val linePaint = Paint(basePaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = (brushSizePx * 0.12f).coerceIn(1f, 3.2f)
        }
        val innerR = (brushSizePx * 0.8f).coerceAtLeast(16f)
        val outerR = innerR + (brushSizePx * 4.5f).coerceAtLeast(80f)
        val rays = 16
        for (i in 0 until rays) {
            val ang = (2.0 * Math.PI * i) / rays
            val x1 = cx + (cos(ang) * innerR).toFloat()
            val y1 = cy + (sin(ang) * innerR).toFloat()
            val x2 = cx + (cos(ang) * outerR).toFloat()
            val y2 = cy + (sin(ang) * outerR).toFloat()
            canvas.drawLine(x1, y1, x2, y2, linePaint)
        }
    }

    /**
     * Converts any ARGB pixel buffer to crisp 1-bit monochrome ink (black/white + binary alpha)
     * for clean manga print export.
     */
    fun applyOneBitMonochromeFilter(argbPixels: IntArray) {
        for (i in argbPixels.indices) {
            val px = argbPixels[i]
            val a = Color.alpha(px)
            if (a < 128) {
                argbPixels[i] = 0
            } else {
                val lum = (0.299f * Color.red(px) + 0.587f * Color.green(px) + 0.114f * Color.blue(px))
                argbPixels[i] = if (lum < 140f) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
        }
    }
}
