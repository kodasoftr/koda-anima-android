package com.kodanima.shared.canvas

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Single source of truth for Kodanima's 2D Canvas math & stroke algorithms.
 * Shared directly by Android (`:app`) and Windows/Linux (`:desktop-app`) so drawing,
 * stabilizer, mirror X, shapes, eraser splitting, lasso clipping, affine selection transforms,
 * zoom/pan/rotation coordinate mapping, HSV color wheel, and gesture classification behave
 * identically on every OS.
 *
 * Pure Kotlin — zero `android.*` / `java.awt.*` dependencies.
 */
object SharedCanvasGeometry {

    const val MIN_ZOOM = 0.15f
    const val MAX_ZOOM = 16.0f

    // ------------------------------------------------------------------------
    // Viewport & coordinate transforms (identical across Android / Win / Linux)
    // ------------------------------------------------------------------------

    fun computePaperFitRect(
        viewportW: Float,
        viewportH: Float,
        docW: Int,
        docH: Int,
        paddingRatio: Float = 0.90f
    ): SharedRect2D {
        if (viewportW <= 1f || viewportH <= 1f || docW <= 0 || docH <= 0) {
            return SharedRect2D(0f, 0f, max(1f, docW.toFloat()), max(1f, docH.toFloat()))
        }
        val safeW = docW.toFloat()
        val safeH = docH.toFloat()
        val fitScale = min(viewportW * paddingRatio / safeW, viewportH * paddingRatio / safeH)
        val drawW = safeW * fitScale
        val drawH = safeH * fitScale
        val left = (viewportW - drawW) * 0.5f
        val top = (viewportH - drawH) * 0.5f
        return SharedRect2D(left, top, left + drawW, top + drawH)
    }

    fun clampZoom(zoom: Float): Float = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)

    /**
     * Adjusts pan offset so zooming by [factor] keeps the document point under [pivotX]/[pivotY] pinned.
     */
    fun zoomAroundPivot(
        pivotX: Float,
        pivotY: Float,
        viewportCenterX: Float,
        viewportCenterY: Float,
        currentZoom: Float,
        currentPanX: Float,
        currentPanY: Float,
        factor: Float
    ): Triple<Float, Float, Float> {
        val nextZoom = clampZoom(currentZoom * factor)
        if (currentZoom <= 1e-4f || abs(nextZoom - currentZoom) < 1e-5f) {
            return Triple(nextZoom, currentPanX, currentPanY)
        }
        val ratio = nextZoom / currentZoom
        val relX = pivotX - viewportCenterX - currentPanX
        val relY = pivotY - viewportCenterY - currentPanY
        val nextPanX = currentPanX - relX * (ratio - 1f)
        val nextPanY = currentPanY - relY * (ratio - 1f)
        return Triple(nextZoom, nextPanX, nextPanY)
    }

    fun screenToCanvas(
        screenX: Float,
        screenY: Float,
        viewportW: Float,
        viewportH: Float,
        docW: Int,
        docH: Int,
        viewport: SharedCanvasViewport
    ): SharedPoint2D {
        val cx = viewportW * 0.5f
        val cy = viewportH * 0.5f
        val dx = (screenX - cx - viewport.panX) / viewport.zoom.coerceAtLeast(MIN_ZOOM)
        val dy = (screenY - cy - viewport.panY) / viewport.zoom.coerceAtLeast(MIN_ZOOM)

        val unrotX: Float
        val unrotY: Float
        if (abs(viewport.rotationDeg) > 1e-3f) {
            val rad = -viewport.rotationDeg * (PI / 180.0)
            val c = cos(rad).toFloat()
            val s = sin(rad).toFloat()
            unrotX = dx * c - dy * s
            unrotY = dx * s + dy * c
        } else {
            unrotX = dx
            unrotY = dy
        }

        val paper = computePaperFitRect(viewportW, viewportH, docW, docH)
        val localX = (unrotX + cx - paper.left) * (docW.toFloat() / paper.width.coerceAtLeast(1f))
        val localY = (unrotY + cy - paper.top) * (docH.toFloat() / paper.height.coerceAtLeast(1f))
        return SharedPoint2D(localX, localY, 1f)
    }

    fun mirrorPointX(point: SharedPoint2D, docW: Int): SharedPoint2D =
        SharedPoint2D(docW.toFloat() - point.x, point.y, point.pressure)

    // ------------------------------------------------------------------------
    // Stabilizer, smoothing & proportional shape constraint
    // ------------------------------------------------------------------------

    /**
     * Weighted exponential moving stabilizer identical in feel across mobile touch & desktop pen/mouse.
     * [stabilizer] in 0f..1f (0 = raw direct input, 0.9 = heavy silky ink stabilization).
     */
    fun stabilizePoint(
        previous: SharedPoint2D,
        raw: SharedPoint2D,
        stabilizer: Float
    ): SharedPoint2D {
        val s = stabilizer.coerceIn(0f, 0.95f)
        if (s <= 0.01f) return raw
        val alpha = 1f - s * 0.85f
        return SharedPoint2D(
            x = previous.x + (raw.x - previous.x) * alpha,
            y = previous.y + (raw.y - previous.y) * alpha,
            pressure = previous.pressure + (raw.pressure - previous.pressure) * alpha
        )
    }

    /**
     * Generates smooth quadratic Bézier midpoint samples from raw input points.
     */
    fun smoothQuadraticChain(points: List<SharedPoint2D>): List<SharedPoint2D> {
        if (points.size < 3) return points
        val out = ArrayList<SharedPoint2D>(points.size * 2)
        out.add(points.first())
        for (i in 1 until points.lastIndex) {
            val cur = points[i]
            val next = points[i + 1]
            val midX = (cur.x + next.x) * 0.5f
            val midY = (cur.y + next.y) * 0.5f
            val midP = (cur.pressure + next.pressure) * 0.5f
            out.add(SharedPoint2D(midX, midY, midP))
        }
        out.add(points.last())
        return out
    }

    fun constrainShapePoint(
        tool: SharedToolKind,
        start: SharedPoint2D,
        end: SharedPoint2D,
        shiftHeld: Boolean
    ): SharedPoint2D {
        if (!shiftHeld) return end
        val dx = end.x - start.x
        val dy = end.y - start.y
        return when (tool) {
            SharedToolKind.RECTANGLE, SharedToolKind.CIRCLE -> {
                val m = max(abs(dx), abs(dy))
                SharedPoint2D(
                    start.x + if (dx >= 0f) m else -m,
                    start.y + if (dy >= 0f) m else -m,
                    end.pressure
                )
            }
            SharedToolKind.LINE -> {
                val len = hypot(dx, dy)
                val step = PI / 4.0 // 45-degree snapping
                val snapped = (atan2(dy.toDouble(), dx.toDouble()) / step).roundToInt() * step
                SharedPoint2D(
                    start.x + (cos(snapped) * len).toFloat(),
                    start.y + (sin(snapped) * len).toFloat(),
                    end.pressure
                )
            }
            else -> end
        }
    }

    // ------------------------------------------------------------------------
    // Bounds, hit-testing & affine selection transforms
    // ------------------------------------------------------------------------

    fun computeStrokeBounds(points: List<SharedPoint2D>): FloatArray {
        if (points.isEmpty()) return floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (p in points) {
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y
            if (p.y > maxY) maxY = p.y
        }
        return floatArrayOf(minX, minY, maxX, maxY)
    }

    fun pointToSegmentDistance(
        px: Float,
        py: Float,
        ax: Float,
        ay: Float,
        bx: Float,
        by: Float
    ): Float {
        val abx = bx - ax
        val aby = by - ay
        val lenSq = abx * abx + aby * aby
        if (lenSq <= 1e-6f) return hypot(px - ax, py - ay)
        val t = (((px - ax) * abx + (py - ay) * aby) / lenSq).coerceIn(0f, 1f)
        return hypot(px - (ax + abx * t), py - (ay + aby * t))
    }

    fun hitTestPolyline(
        points: List<SharedPoint2D>,
        x: Float,
        y: Float,
        tolerance: Float
    ): Boolean {
        if (points.isEmpty()) return false
        if (points.size == 1) return hypot(x - points[0].x, y - points[0].y) <= tolerance
        for (i in 0 until points.lastIndex) {
            val a = points[i]
            val b = points[i + 1]
            if (pointToSegmentDistance(x, y, a.x, a.y, b.x, b.y) <= tolerance) return true
        }
        return false
    }

    fun transformPointsAffine2D(
        points: List<SharedPoint2D>,
        pivotX: Float,
        pivotY: Float,
        offsetX: Float,
        offsetY: Float,
        scaleX: Float = 1f,
        scaleY: Float = 1f,
        rotationDeg: Float = 0f,
        skewX: Float = 0f,
        skewY: Float = 0f
    ): List<SharedPoint2D> {
        if (points.isEmpty()) return points
        val rad = rotationDeg * (PI / 180.0)
        val cosR = cos(rad).toFloat()
        val sinR = sin(rad).toFloat()
        return points.map { pt ->
            val dx0 = pt.x - pivotX
            val dy0 = pt.y - pivotY
            val sx = (dx0 + dy0 * skewX) * scaleX
            val sy = (dy0 + dx0 * skewY) * scaleY
            val rx = sx * cosR - sy * sinR
            val ry = sx * sinR + sy * cosR
            SharedPoint2D(rx + pivotX + offsetX, ry + pivotY + offsetY, pt.pressure)
        }
    }

    // ------------------------------------------------------------------------
    // Polygon clipping, lasso splitting & eraser segment splitting
    // (ported cleanly from mobile SelectionGeometryHelper.kt)
    // ------------------------------------------------------------------------

    fun isPointInPolygon(x: Float, y: Float, poly: List<SharedPoint2D>): Boolean {
        if (poly.size < 3) return false
        var inside = false
        var j = poly.size - 1
        for (i in poly.indices) {
            val pi = poly[i]
            val pj = poly[j]
            if ((pi.y > y) != (pj.y > y)) {
                val denom = pj.y - pi.y
                val xCross = (pj.x - pi.x) * (y - pi.y) / (if (abs(denom) < 1e-5f) 1e-5f else denom) + pi.x
                if (x < xCross) inside = !inside
            }
            j = i
        }
        return inside
    }

    fun computePolygonRowIntersections(y: Float, poly: List<SharedPoint2D>): List<Float> {
        if (poly.size < 3) return emptyList()
        val xs = ArrayList<Float>(8)
        var j = poly.size - 1
        for (i in poly.indices) {
            val pi = poly[i]
            val pj = poly[j]
            if ((pi.y > y) != (pj.y > y)) {
                val denom = pj.y - pi.y
                if (abs(denom) > 1e-6f) {
                    xs.add((pj.x - pi.x) * (y - pi.y) / denom + pi.x)
                }
            }
            j = i
        }
        xs.sort()
        return xs
    }

    fun expandShapeOutlineToPolyline(tool: SharedToolKind, points: List<SharedPoint2D>): List<SharedPoint2D> {
        if (points.size < 2) return points
        val first = points.first()
        val last = points.last()
        return when (tool) {
            SharedToolKind.LINE -> listOf(first, last)
            SharedToolKind.RECTANGLE -> listOf(
                SharedPoint2D(min(first.x, last.x), min(first.y, last.y), first.pressure),
                SharedPoint2D(max(first.x, last.x), min(first.y, last.y), first.pressure),
                SharedPoint2D(max(first.x, last.x), max(first.y, last.y), last.pressure),
                SharedPoint2D(min(first.x, last.x), max(first.y, last.y), last.pressure),
                SharedPoint2D(min(first.x, last.x), min(first.y, last.y), first.pressure)
            )
            SharedToolKind.CIRCLE -> {
                val left = min(first.x, last.x)
                val top = min(first.y, last.y)
                val right = max(first.x, last.x)
                val bottom = max(first.y, last.y)
                val cx = (left + right) * 0.5f
                val cy = (top + bottom) * 0.5f
                val rx = (right - left) * 0.5f
                val ry = (bottom - top) * 0.5f
                List(37) { idx ->
                    val ang = idx * (2.0 * PI / 36.0)
                    SharedPoint2D(
                        x = cx + (rx * cos(ang)).toFloat(),
                        y = cy + (ry * sin(ang)).toFloat(),
                        pressure = first.pressure
                    )
                }
            }
            else -> points
        }
    }

    fun clipPolylineByPolygon(
        points: List<SharedPoint2D>,
        poly: List<SharedPoint2D>
    ): SharedSplitPointsResult {
        if (points.isEmpty() || poly.size < 3) return SharedSplitPointsResult(emptyList(), emptyList())
        if (points.size == 1) {
            val p = points[0]
            return if (isPointInPolygon(p.x, p.y, poly)) {
                SharedSplitPointsResult(listOf(points), emptyList())
            } else {
                SharedSplitPointsResult(emptyList(), listOf(points))
            }
        }

        val insideRuns = ArrayList<List<SharedPoint2D>>()
        val outsideRuns = ArrayList<List<SharedPoint2D>>()
        var curIn = ArrayList<SharedPoint2D>()
        var curOut = ArrayList<SharedPoint2D>()

        fun flushIn() {
            if (curIn.size >= 2) insideRuns.add(curIn)
            curIn = ArrayList()
        }

        fun flushOut() {
            if (curOut.size >= 2) outsideRuns.add(curOut)
            curOut = ArrayList()
        }

        fun appendToRun(run: ArrayList<SharedPoint2D>, a: SharedPoint2D, b: SharedPoint2D, isInside: Boolean) {
            if (run.isEmpty()) {
                run.add(a)
                run.add(b)
            } else {
                val last = run.last()
                if (abs(last.x - a.x) > 0.05f || abs(last.y - a.y) > 0.05f) {
                    if (isInside) {
                        flushIn(); curIn.add(a); curIn.add(b)
                    } else {
                        flushOut(); curOut.add(a); curOut.add(b)
                    }
                } else {
                    run.add(b)
                }
            }
        }

        val tBuf = ArrayList<Float>(16)
        for (i in 0 until points.lastIndex) {
            val p0 = points[i]
            val p1 = points[i + 1]
            val dx = p1.x - p0.x
            val dy = p1.y - p0.y
            tBuf.clear()
            tBuf.add(0f)
            tBuf.add(1f)

            var pjIdx = poly.lastIndex
            for (piIdx in poly.indices) {
                val a = poly[piIdx]
                val b = poly[pjIdx]
                val ex = b.x - a.x
                val ey = b.y - a.y
                val denom = dx * ey - dy * ex
                if (abs(denom) > 1e-6f) {
                    val rx = a.x - p0.x
                    val ry = a.y - p0.y
                    val t = (rx * ey - ry * ex) / denom
                    val u = (rx * dy - ry * dx) / denom
                    if (t > 1e-4f && t < 1f - 1e-4f && u >= -1e-4f && u <= 1f + 1e-4f) {
                        tBuf.add(t)
                    }
                }
                pjIdx = piIdx
            }

            tBuf.sort()
            var prevT = tBuf[0]
            for (k in 1 until tBuf.size) {
                val nextT = tBuf[k]
                if (nextT - prevT < 1e-4f) continue
                val midT = (prevT + nextT) * 0.5f
                val mx = p0.x + dx * midT
                val my = p0.y + dy * midT
                val sa = SharedPoint2D(
                    p0.x + dx * prevT,
                    p0.y + dy * prevT,
                    p0.pressure + (p1.pressure - p0.pressure) * prevT
                )
                val sb = SharedPoint2D(
                    p0.x + dx * nextT,
                    p0.y + dy * nextT,
                    p0.pressure + (p1.pressure - p0.pressure) * nextT
                )
                if (isPointInPolygon(mx, my, poly)) {
                    flushOut()
                    appendToRun(curIn, sa, sb, isInside = true)
                } else {
                    flushIn()
                    appendToRun(curOut, sa, sb, isInside = false)
                }
                prevT = nextT
            }
        }
        flushIn()
        flushOut()
        return SharedSplitPointsResult(insideRuns, outsideRuns)
    }

    /**
     * Exact segment-splitting eraser: returns remaining polyline runs outside [eraserRadius] of [cx], [cy].
     */
    fun splitPolylineByEraser(
        points: List<SharedPoint2D>,
        cx: Float,
        cy: Float,
        eraserRadius: Float
    ): List<List<SharedPoint2D>> {
        if (points.isEmpty()) return emptyList()
        val rSq = eraserRadius * eraserRadius
        if (points.size == 1) {
            val dx = points[0].x - cx
            val dy = points[0].y - cy
            return if (dx * dx + dy * dy <= rSq) emptyList() else listOf(points)
        }
        val kept = ArrayList<List<SharedPoint2D>>()
        var run = ArrayList<SharedPoint2D>()

        fun flush() {
            if (run.size >= 2) kept.add(run)
            run = ArrayList()
        }

        for (i in 0 until points.lastIndex) {
            val a = points[i]
            val b = points[i + 1]
            val hit = pointToSegmentDistance(cx, cy, a.x, a.y, b.x, b.y) <= eraserRadius
            if (hit) {
                flush()
            } else {
                if (run.isEmpty()) run.add(a)
                run.add(b)
            }
        }
        flush()
        return kept
    }

    // ------------------------------------------------------------------------
    // Cross-platform HSV color wheel math
    // ------------------------------------------------------------------------

    fun hsvToArgb(h: Float, s: Float, v: Float, alpha: Float = 1f): Int {
        val hh = ((h % 360f) + 360f) % 360f
        val ss = s.coerceIn(0f, 1f)
        val vv = v.coerceIn(0f, 1f)
        val c = vv * ss
        val x = c * (1f - abs((hh / 60f) % 2f - 1f))
        val m = vv - c
        val (r1, g1, b1) = when {
            hh < 60f -> Triple(c, x, 0f)
            hh < 120f -> Triple(x, c, 0f)
            hh < 180f -> Triple(0f, c, x)
            hh < 240f -> Triple(0f, x, c)
            hh < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun argbToHsv(argb: Int): FloatArray {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val h = when {
            delta < 1e-5f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }
        val s = if (maxC < 1e-5f) 0f else delta / maxC
        return floatArrayOf(h, s, maxC)
    }

    // ------------------------------------------------------------------------
    // Shared multi-finger gesture classifier (identical to mobile)
    // ------------------------------------------------------------------------

    fun classifyMultiFingerRelease(
        maxPointers: Int,
        elapsedMs: Long,
        peakCentroidDxPx: Float,
        peakCentroidDyPx: Float,
        density: Float
    ): SharedMultiFingerGesture? {
        val dScale = density.coerceAtLeast(1f)
        val dispPx = hypot(peakCentroidDxPx, peakCentroidDyPx)
        val absDx = abs(peakCentroidDxPx)
        val absDy = abs(peakCentroidDyPx)
        return when {
            maxPointers == 2 && elapsedMs <= 460L && dispPx <= 32f * dScale ->
                SharedMultiFingerGesture.TWO_FINGER_TAP
            maxPointers == 3 && elapsedMs <= 580L && dispPx <= 42f * dScale ->
                SharedMultiFingerGesture.THREE_FINGER_TAP
            maxPointers == 3 && elapsedMs >= 75L && dispPx >= 76f * dScale -> {
                val verticalDominant = absDy >= absDx * 1.45f
                val horizontalDominant = absDx >= absDy * 1.45f
                when {
                    verticalDominant && peakCentroidDyPx < 0f -> SharedMultiFingerGesture.THREE_FINGER_SWIPE_UP
                    verticalDominant && peakCentroidDyPx > 0f -> SharedMultiFingerGesture.THREE_FINGER_SWIPE_DOWN
                    horizontalDominant && peakCentroidDxPx < 0f -> SharedMultiFingerGesture.THREE_FINGER_SWIPE_LEFT
                    horizontalDominant && peakCentroidDxPx > 0f -> SharedMultiFingerGesture.THREE_FINGER_SWIPE_RIGHT
                    else -> null
                }
            }
            maxPointers >= 4 && elapsedMs <= 600L && dispPx <= 38f * dScale ->
                SharedMultiFingerGesture.FOUR_FINGER_TAP
            else -> null
        }
    }

    fun isSafeFinite(v: Float): Boolean = v.isFinite() && abs(v) < 1e7f
}
