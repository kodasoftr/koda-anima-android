package com.example.engine

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.LruCache
import com.example.model.MangaBrushType
import com.example.model.MangaScreentoneType
import com.example.model.StrokePoint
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

    private val screentoneTileCache = object : LruCache<String, Bitmap>(24) {
        override fun entryRemoved(evicted: Boolean, key: String?, oldValue: Bitmap?, newValue: Bitmap?) {
            if (evicted && oldValue != null && !oldValue.isRecycled) {
                oldValue.recycle()
            }
        }
    }

    fun clearScreentoneCache() {
        screentoneTileCache.evictAll()
    }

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
        stabilizerLevel: Int = 4,
        screentoneType: MangaScreentoneType = MangaScreentoneType.DOTS,
        screentoneDensity: Float = 0.45f,
        screentoneAngleDeg: Float = 45f,
        screentoneIntensity: Float = 0.85f,
        speedLineCount: Int = 36,
        speedLineThickness: Float = 3.2f,
        speedLineIntensity: Float = 0.85f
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
            strokeCap = Paint.Cap.ROUND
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
                drawWorldLockedHalftone(
                    canvas = canvas,
                    points = smoothPts,
                    brushSizePx = brushSizePx,
                    inkColor = inkColor,
                    opacity = if (oneBitInk) 1f else opacity,
                    lpi = halftoneLpi,
                    pageDpi = pageDpi,
                    oneBitInk = oneBitInk,
                    screentoneType = MangaScreentoneType.CROSS_HATCH,
                    density = screentoneDensity,
                    angleDeg = screentoneAngleDeg,
                    intensity = screentoneIntensity
                )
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
                    oneBitInk = oneBitInk,
                    screentoneType = screentoneType,
                    density = screentoneDensity,
                    angleDeg = screentoneAngleDeg,
                    intensity = screentoneIntensity
                )
            }
            MangaBrushType.LINHAS_VELOCIDADE_PARALELA -> {
                drawParallelSpeedLines(
                    canvas = canvas,
                    points = smoothPts,
                    brushSizePx = brushSizePx,
                    basePaint = paint,
                    count = speedLineCount,
                    thickness = speedLineThickness,
                    intensity = speedLineIntensity
                )
            }
            MangaBrushType.LINHAS_VELOCIDADE_RADIAL -> {
                drawRadialSpeedLines(
                    canvas = canvas,
                    points = smoothPts,
                    brushSizePx = brushSizePx,
                    basePaint = paint,
                    count = speedLineCount,
                    thickness = speedLineThickness,
                    intensity = speedLineIntensity
                )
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
            val halfR = ((baseSize * maxScale * points[i].pressure.coerceIn(minFactor, 1.6f)) * 0.5f)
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

    private fun getOrCreateScreentoneTile(
        screentoneType: MangaScreentoneType,
        spacingPx: Float,
        density: Float,
        angleDeg: Float,
        intensity: Float,
        inkColor: Int,
        oneBitInk: Boolean
    ): Bitmap {
        val tileSize = if (screentoneType == MangaScreentoneType.HALFTONE_GRADIENT) 128 else 64
        val key = "${screentoneType.id}:${(spacingPx * 10f).roundToInt()}:${(density * 100f).roundToInt()}:" +
            "${angleDeg.roundToInt()}:${(intensity * 100f).roundToInt()}:$inkColor:$oneBitInk"
        screentoneTileCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }

        val pixels = IntArray(tileSize * tileSize)
        NativeRustBridge.generateScreentonePatternArgb(
            outArgb = pixels,
            width = tileSize,
            height = tileSize,
            patternKind = screentoneType.rustKind,
            density = density,
            angleDeg = angleDeg,
            spacingPx = spacingPx,
            intensity = intensity,
            inkArgb = inkColor,
            oneBit = oneBitInk
        )
        val bmp = Bitmap.createBitmap(tileSize, tileSize, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, tileSize, 0, 0, tileSize, tileSize)
        screentoneTileCache.put(key, bmp)
        return bmp
    }

    private fun drawWorldLockedHalftone(
        canvas: Canvas,
        points: List<StrokePoint>,
        brushSizePx: Float,
        inkColor: Int,
        opacity: Float,
        lpi: Float,
        pageDpi: Int,
        oneBitInk: Boolean,
        screentoneType: MangaScreentoneType = MangaScreentoneType.DOTS,
        density: Float = 0.45f,
        angleDeg: Float = 45f,
        intensity: Float = 0.85f
    ) {
        val spacing = halftoneCellSpacingPx(lpi, pageDpi)
        val radius = (brushSizePx * 0.75f).coerceAtLeast(6f)
        val tile = getOrCreateScreentoneTile(
            screentoneType = screentoneType,
            spacingPx = spacing,
            density = density,
            angleDeg = angleDeg,
            intensity = intensity,
            inkColor = inkColor,
            oneBitInk = oneBitInk
        )

        val tonePaint = Paint().apply {
            isAntiAlias = !oneBitInk
            isFilterBitmap = !oneBitInk
            style = Paint.Style.FILL
            shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            alpha = if (oneBitInk) 255 else (opacity.coerceIn(0.10f, 1f) * 255f).roundToInt()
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

        canvas.drawPath(brushPath, tonePaint)
    }

    private fun drawQuadsFromRustSpeedLines(canvas: Canvas, quads: FloatArray, fillPaint: Paint) {
        val p = Path()
        var i = 0
        while (i + 7 < quads.size) {
            p.reset()
            p.moveTo(quads[i], quads[i + 1])
            p.lineTo(quads[i + 2], quads[i + 3])
            p.lineTo(quads[i + 4], quads[i + 5])
            p.lineTo(quads[i + 6], quads[i + 7])
            p.close()
            canvas.drawPath(p, fillPaint)
            i += 8
        }
    }

    private fun drawParallelSpeedLines(
        canvas: Canvas,
        points: List<StrokePoint>,
        brushSizePx: Float,
        basePaint: Paint,
        count: Int = 36,
        thickness: Float = 3.2f,
        intensity: Float = 0.85f
    ) {
        if (points.size < 2) return
        val first = points.first()
        val last = points.last()
        val fillPaint = Paint(basePaint).apply { style = Paint.Style.FILL }
        val seed = (first.x * 31f + first.y * 17f).roundToInt()
        val quads = NativeRustBridge.generateSpeedOrFocusLines(
            isRadial = false,
            cx = (first.x + last.x) * 0.5f,
            cy = (first.y + last.y) * 0.5f,
            x0 = first.x,
            y0 = first.y,
            x1 = last.x,
            y1 = last.y,
            innerR = 0f,
            outerR = 0f,
            count = count.coerceIn(6, 120),
            thickness = maxOf(thickness, brushSizePx * 0.12f).coerceIn(0.8f, 18f),
            intensity = intensity,
            seed = seed
        )
        drawQuadsFromRustSpeedLines(canvas, quads, fillPaint)
    }

    private fun drawRadialSpeedLines(
        canvas: Canvas,
        points: List<StrokePoint>,
        brushSizePx: Float,
        basePaint: Paint,
        count: Int = 36,
        thickness: Float = 3.2f,
        intensity: Float = 0.85f
    ) {
        val cx = points.sumOf { it.x.toDouble() }.toFloat() / points.size
        val cy = points.sumOf { it.y.toDouble() }.toFloat() / points.size
        val fillPaint = Paint(basePaint).apply { style = Paint.Style.FILL }
        val innerBase = (brushSizePx * 0.85f).coerceAtLeast(18f)
        val outerBase = innerBase + (brushSizePx * 5.2f).coerceAtLeast(96f)
        val seed = (cx * 19f + cy * 37f).roundToInt()
        val quads = NativeRustBridge.generateSpeedOrFocusLines(
            isRadial = true,
            cx = cx,
            cy = cy,
            x0 = cx,
            y0 = cy,
            x1 = cx + outerBase,
            y1 = cy,
            innerR = innerBase,
            outerR = outerBase,
            count = count.coerceIn(8, 240),
            thickness = maxOf(thickness, brushSizePx * 0.14f).coerceIn(0.8f, 20f),
            intensity = intensity,
            seed = seed
        )
        drawQuadsFromRustSpeedLines(canvas, quads, fillPaint)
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
