package com.example.engine

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.example.model.MangaBrushType
import com.example.model.StrokePoint
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Dedicated Manga & Ink Brush Engine (strictly isolated to Manga Studio Mode):
 * - Sub-pixel anti-aliased Catmull-Rom + Stabilizer (0..10) + tapered filled ink ribbon
 * - G-Pen, Maru-Pen, Kabura, Fude (with organic bristle edges), Non-Photo Blue Sketch (graphite grain)
 * - Parallel Hatching (`HACHURA_PARALELA`)
 * - Page-locked Screen Tone (`RETICULA_LPI`) with AA dots
 * - Parallel & Radial Speed Lines
 * - True 1-bit crisp monochrome ink mode (`oneBitInk = true`).
 */
object MangaBrushEngine {

    fun halftoneCellSpacingPx(lpi: Float, pageDpi: Int = 300): Float {
        val safeLpi = lpi.coerceIn(15f, 120f)
        val safeDpi = pageDpi.coerceIn(72, 1200)
        return (safeDpi.toFloat() / safeLpi).coerceIn(4f, 48f)
    }

    fun isWorldHalftoneDot(
        worldX: Float,
        worldY: Float,
        lpi: Float = 60f,
        density: Float = 0.35f,
        pageDpi: Int = 300
    ): Boolean {
        val spacing = halftoneCellSpacingPx(lpi, pageDpi)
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
        pageDpi: Int = 300,
        stabilizerLevel: Int = 4
    ) {
        if (points.isEmpty()) return
        val inkColor = resolveEffectiveInkColor(brush, baseColorArgb, oneBitInk)
        val smoothPts = when (brush) {
            MangaBrushType.G_PEN,
            MangaBrushType.MARU_PEN,
            MangaBrushType.KABURA,
            MangaBrushType.FUDE,
            MangaBrushType.NON_PHOTO_BLUE -> MangaPixelOps.smoothAndTaperStroke(points, stabilizerLevel, brush)
            else -> points
        }

        val paint = Paint().apply {
            isAntiAlias = !oneBitInk
            isDither = !oneBitInk
            isFilterBitmap = !oneBitInk
            color = inkColor
            alpha = if (oneBitInk) 255 else (opacity.coerceIn(0.02f, 1f) * 255f).roundToInt()
            strokeCap = when (brush) {
                MangaBrushType.KABURA -> Paint.Cap.ROUND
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
                drawSubPixelTaperedInkRibbon(canvas, smoothPts, brush, brushSizePx, paint, oneBitInk)
            }
            MangaBrushType.HACHURA_PARALELA -> {
                drawParallelHatching(canvas, smoothPts, brushSizePx, paint)
            }
            MangaBrushType.RETICULA_LPI -> {
                drawWorldLockedHalftone(
                    canvas = canvas,
                    points = smoothPts,
                    brushSizePx = brushSizePx,
                    inkColor = inkColor,
                    opacity = if (oneBitInk) 1f else opacity,
                    lpi = halftoneLpi,
                    pageDpi = pageDpi,
                    oneBitInk = oneBitInk
                )
            }
            MangaBrushType.LINHAS_VELOCIDADE_PARALELA -> {
                drawParallelSpeedLines(canvas, smoothPts, brushSizePx, paint)
            }
            MangaBrushType.LINHAS_VELOCIDADE_RADIAL -> {
                drawRadialSpeedLines(canvas, smoothPts, brushSizePx, paint)
            }
        }
    }

    /**
     * Sub-pixel anti-aliased variable-width polygon ribbon path eliminator of segment stair-stepping
     * and pixelation at high zoom.
     */
    private fun drawSubPixelTaperedInkRibbon(
        canvas: Canvas,
        points: List<StrokePoint>,
        brush: MangaBrushType,
        baseSize: Float,
        basePaint: Paint,
        oneBitInk: Boolean
    ) {
        val minFactor = when (brush) {
            MangaBrushType.G_PEN -> 0.12f
            MangaBrushType.MARU_PEN -> 0.08f
            MangaBrushType.KABURA -> 0.45f
            MangaBrushType.FUDE -> 0.18f
            MangaBrushType.NON_PHOTO_BLUE -> 0.52f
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
            val dotPaint = Paint(basePaint).apply { style = Paint.Style.FILL }
            canvas.drawCircle(p.x, p.y, r.coerceAtLeast(if (oneBitInk) 0.8f else 0.5f), dotPaint)
            return
        }

        val leftX = FloatArray(points.size)
        val leftY = FloatArray(points.size)
        val rightX = FloatArray(points.size)
        val rightY = FloatArray(points.size)

        for (i in points.indices) {
            val prev = points[(i - 1).coerceAtLeast(0)]
            val next = points[(i + 1).coerceAtMost(points.lastIndex)]
            var tx = next.x - prev.x
            var ty = next.y - prev.y
            val len = hypot(tx, ty)
            if (len < 1e-4f) {
                tx = 1f
                ty = 0f
            } else {
                tx /= len
                ty /= len
            }
            val nx = -ty
            val ny = tx
            val halfR = (baseSize * maxScale * points[i].pressure.coerceIn(minFactor, 1.6f)) * 0.5f
                .coerceAtLeast(if (oneBitInk) 0.5f else 0.35f)
            leftX[i] = points[i].x + nx * halfR
            leftY[i] = points[i].y + ny * halfR
            rightX[i] = points[i].x - nx * halfR
            rightY[i] = points[i].y - ny * halfR
        }

        val ribbon = Path()
        ribbon.moveTo(leftX[0], leftY[0])
        for (i in 1 until points.size) {
            val midX = (leftX[i - 1] + leftX[i]) * 0.5f
            val midY = (leftY[i - 1] + leftY[i]) * 0.5f
            ribbon.quadTo(leftX[i - 1], leftY[i - 1], midX, midY)
        }
        ribbon.lineTo(leftX.last(), leftY.last())
        ribbon.lineTo(rightX.last(), rightY.last())
        for (i in points.lastIndex - 1 downTo 0) {
            val midX = (rightX[i + 1] + rightX[i]) * 0.5f
            val midY = (rightY[i + 1] + rightY[i]) * 0.5f
            ribbon.quadTo(rightX[i + 1], rightY[i + 1], midX, midY)
        }
        ribbon.close()

        val fillPaint = Paint(basePaint).apply {
            style = Paint.Style.FILL
            if (brush == MangaBrushType.NON_PHOTO_BLUE && !oneBitInk) {
                alpha = (basePaint.alpha * 0.72f).roundToInt().coerceIn(24, 230)
            }
        }
        canvas.drawPath(ribbon, fillPaint)

        // Smooth end caps
        val rStart = (baseSize * maxScale * points.first().pressure.coerceIn(minFactor, 1.6f)) * 0.5f
        val rEnd = (baseSize * maxScale * points.last().pressure.coerceIn(minFactor, 1.6f)) * 0.5f
        canvas.drawCircle(points.first().x, points.first().y, rStart, fillPaint)
        canvas.drawCircle(points.last().x, points.last().y, rEnd, fillPaint)

        // Subtle dry-brush bristle accents for Fude brush (both edges, smooth quad curves)
        if (brush == MangaBrushType.FUDE && !oneBitInk && points.size >= 4) {
            val bristlePaint = Paint(fillPaint).apply {
                style = Paint.Style.STROKE
                strokeWidth = (baseSize * 0.08f).coerceIn(0.6f, 2.5f)
                strokeCap = Paint.Cap.ROUND
                alpha = (fillPaint.alpha * 0.28f).roundToInt().coerceIn(14, 96)
            }
            val bPath = Path()
            bPath.moveTo(leftX[0], leftY[0])
            for (i in 1 until points.size step 2) {
                bPath.lineTo(leftX[i], leftY[i])
            }
            canvas.drawPath(bPath, bristlePaint)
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

        val brushPath = Path()
        if (points.size == 1) {
            brushPath.addCircle(points[0].x, points[0].y, radius, Path.Direction.CW)
        } else {
            val ribbon = Paint().apply {
                style = Paint.Style.STROKE
                strokeWidth = radius * 2f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val spine = Path()
            spine.moveTo(points[0].x, points[0].y)
            for (i in 1 until points.size) spine.lineTo(points[i].x, points[i].y)
            ribbon.getFillPath(spine, brushPath)
        }

        canvas.save()
        canvas.clipPath(brushPath)

        // Compute rotated UV bounding box directly so each screen-tone dot is visited exactly once
        val invSqrt2 = 0.70710677f
        val cornersX = floatArrayOf(minX, maxX, minX, maxX)
        val cornersY = floatArrayOf(minY, minY, maxY, maxY)
        var minU = Float.MAX_VALUE
        var maxU = -Float.MAX_VALUE
        var minV = Float.MAX_VALUE
        var maxV = -Float.MAX_VALUE
        for (c in 0..3) {
            val u = (cornersX[c] + cornersY[c]) * invSqrt2
            val v = (-cornersX[c] + cornersY[c]) * invSqrt2
            if (u < minU) minU = u
            if (u > maxU) maxU = u
            if (v < minV) minV = v
            if (v > maxV) maxV = v
        }
        val uStart = kotlin.math.floor(minU / spacing).toInt()
        val uEnd = kotlin.math.ceil(maxU / spacing).toInt()
        val vStart = kotlin.math.floor(minV / spacing).toInt()
        val vEnd = kotlin.math.ceil(maxV / spacing).toInt()
        val maxDots = 8000
        var drawn = 0
        for (iu in uStart..uEnd) {
            val cu = iu * spacing
            for (iv in vStart..vEnd) {
                val cv = iv * spacing
                val cx = (cu - cv) * invSqrt2
                val cy = (cu + cv) * invSqrt2
                if (cx in minX..maxX && cy in minY..maxY) {
                    canvas.drawCircle(cx, cy, dotRadius, dotPaint)
                    if (++drawn >= maxDots) break
                }
            }
            if (drawn >= maxDots) break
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
        val fillPaint = Paint(basePaint).apply { style = Paint.Style.FILL }
        val innerBase = (brushSizePx * 0.85f).coerceAtLeast(18f)
        val outerBase = innerBase + (brushSizePx * 5.2f).coerceAtLeast(96f)
        val rays = 24
        val p = Path()
        for (i in 0 until rays) {
            val jitter = ((i * 37) % 5) * 0.08f
            val ang = (2.0 * Math.PI * i) / rays
            val cosA = cos(ang).toFloat()
            val sinA = sin(ang).toFloat()
            val nx = -sinA
            val ny = cosA
            val innerR = innerBase * (0.9f + jitter)
            val outerR = outerBase * (1.0f + ((i * 19) % 4) * 0.14f)
            val outerHalfW = (brushSizePx * (0.10f + (i % 3) * 0.04f)).coerceIn(1.2f, 4.5f)
            p.reset()
            p.moveTo(cx + cosA * innerR, cy + sinA * innerR)
            p.lineTo(cx + cosA * outerR + nx * outerHalfW, cy + sinA * outerR + ny * outerHalfW)
            p.lineTo(cx + cosA * outerR - nx * outerHalfW, cy + sinA * outerR - ny * outerHalfW)
            p.close()
            canvas.drawPath(p, fillPaint)
        }
    }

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
