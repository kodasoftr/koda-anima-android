package com.example.engine

import com.example.model.DrawingStroke
import com.example.model.SelectionRegion
import com.example.model.StrokePoint
import com.example.model.ToolType
import com.kodanima.shared.canvas.SharedCanvasGeometry
import com.kodanima.shared.canvas.SharedPoint2D
import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class SelectionSplitResult(
    val capturedInside: List<DrawingStroke>,
    val stationaryOutside: List<DrawingStroke>,
    val affectedOriginalIds: Set<String>
)

/**
 * Exact 2D polygon-clipping and stroke-splitting geometry engine for Lasso & Magic Wand tools.
 * Splits strokes cleanly at polygon boundaries so moving/transforming/deleting a selection
 * moves ONLY the content inside the selection boundary without leaving duplicates underneath
 * or pulling stroke segments outside the boundary.
 */
object SelectionGeometryHelper {

    private fun List<StrokePoint>.toShared(): List<SharedPoint2D> =
        map { SharedPoint2D(it.x, it.y, it.pressure) }

    fun isPointInPolygon(x: Float, y: Float, poly: List<StrokePoint>): Boolean =
        SharedCanvasGeometry.isPointInPolygon(x, y, poly.toShared())

    fun computePolygonRowIntersections(y: Float, poly: List<StrokePoint>): List<Float> =
        SharedCanvasGeometry.computePolygonRowIntersections(y, poly.toShared())

    private fun computeBounds(points: List<StrokePoint>): FloatArray =
        SharedCanvasGeometry.computeStrokeBounds(points.toShared())

    fun withRecomputedBounds(stroke: DrawingStroke): DrawingStroke {
        val b = computeBounds(stroke.points)
        return stroke.copy(minX = b[0], minY = b[1], maxX = b[2], maxY = b[3])
    }

    fun transformSelectionPolygon(sel: SelectionRegion): List<StrokePoint> {
        if (sel.points.isEmpty()) return emptyList()
        if (sel.offsetX == 0f && sel.offsetY == 0f && sel.scaleX == 1f && sel.scaleY == 1f &&
            sel.rotationDegrees == 0f && sel.skewX == 0f && sel.skewY == 0f
        ) {
            return sel.points
        }
        val cx = sel.centerX
        val cy = sel.centerY
        val rad = Math.toRadians(sel.rotationDegrees.toDouble())
        val cosR = cos(rad).toFloat()
        val sinR = sin(rad).toFloat()
        return sel.points.map { pt ->
            val dx0 = pt.x - cx
            val dy0 = pt.y - cy
            val sx = (dx0 + dy0 * sel.skewX) * sel.scaleX
            val sy = (dy0 + dx0 * sel.skewY) * sel.scaleY
            val rx = sx * cosR - sy * sinR
            val ry = sx * sinR + sy * cosR
            pt.copy(x = rx + cx + sel.offsetX, y = ry + cy + sel.offsetY)
        }
    }

    fun transformStrokeWithSelection(
        stroke: DrawingStroke,
        sel: SelectionRegion,
        authorIdOverride: String? = null
    ): DrawingStroke {
        val cx = sel.centerX
        val cy = sel.centerY
        val hasSkew = abs(sel.skewX) > 1e-4f || abs(sel.skewY) > 1e-4f

        fun mapPointsRust(pts: List<StrokePoint>): List<StrokePoint> {
            if (pts.isEmpty()) return pts
            if (hasSkew) {
                val rad = Math.toRadians(sel.rotationDegrees.toDouble())
                val cosR = cos(rad).toFloat()
                val sinR = sin(rad).toFloat()
                return pts.map { orig ->
                    val dx0 = orig.x - cx
                    val dy0 = orig.y - cy
                    val sx = (dx0 + dy0 * sel.skewX) * sel.scaleX
                    val sy = (dy0 + dx0 * sel.skewY) * sel.scaleY
                    val rx = sx * cosR - sy * sinR
                    val ry = sx * sinR + sy * cosR
                    orig.copy(x = rx + cx + sel.offsetX, y = ry + cy + sel.offsetY)
                }
            }
            val flat = FloatArray(pts.size * 2)
            for (i in pts.indices) {
                flat[i * 2] = pts[i].x
                flat[i * 2 + 1] = pts[i].y
            }
            val transformed = NativeRustBridge.transformPointsAffine2D(
                pointsXy = flat,
                pivotX = cx,
                pivotY = cy,
                dx = sel.offsetX,
                dy = sel.offsetY,
                scaleX = sel.scaleX,
                scaleY = sel.scaleY,
                rotDeg = sel.rotationDegrees
            )
            return pts.mapIndexed { idx, orig ->
                orig.copy(x = transformed[idx * 2], y = transformed[idx * 2 + 1])
            }
        }

        val newPts = mapPointsRust(stroke.points)
        val newClip = stroke.clipPolygon?.let { mapPointsRust(it) }
        val newOpacity = (stroke.opacity * sel.opacity).coerceIn(0.05f, 1.0f)
        return withRecomputedBounds(
            stroke.copy(
                id = UUID.randomUUID().toString(),
                authorId = authorIdOverride ?: stroke.authorId,
                points = newPts,
                opacity = newOpacity,
                clipPolygon = newClip
            )
        )
    }

    /**
     * Splits a polyline cleanly at all polygon boundary intersections.
     * Returns Pair(insidePolylines, outsidePolylines).
     */
    fun clipPolylineByPolygon(
        points: List<StrokePoint>,
        poly: List<StrokePoint>
    ): Pair<List<List<StrokePoint>>, List<List<StrokePoint>>> {
        val result = SharedCanvasGeometry.clipPolylineByPolygon(points.toShared(), poly.toShared())
        return Pair(
            result.insideRuns.map { run -> run.map { StrokePoint(it.x, it.y, it.pressure) } },
            result.outsideRuns.map { run -> run.map { StrokePoint(it.x, it.y, it.pressure) } }
        )
    }

    private fun expandShapeOutlineToPolyline(stroke: DrawingStroke): List<StrokePoint> {
        if (stroke.points.size < 2) return stroke.points
        val first = stroke.points.first()
        val last = stroke.points.last()
        return when (stroke.tool) {
            ToolType.LINE -> listOf(first, last)
            ToolType.RECTANGLE -> listOf(
                StrokePoint(min(first.x, last.x), min(first.y, last.y), first.pressure),
                StrokePoint(max(first.x, last.x), min(first.y, last.y), first.pressure),
                StrokePoint(max(first.x, last.x), max(first.y, last.y), last.pressure),
                StrokePoint(min(first.x, last.x), max(first.y, last.y), last.pressure),
                StrokePoint(min(first.x, last.x), min(first.y, last.y), first.pressure)
            )
            ToolType.CIRCLE -> {
                val left = min(first.x, last.x)
                val top = min(first.y, last.y)
                val right = max(first.x, last.x)
                val bottom = max(first.y, last.y)
                val cx = (left + right) * 0.5f
                val cy = (top + bottom) * 0.5f
                val rx = (right - left) * 0.5f
                val ry = (bottom - top) * 0.5f
                List(37) { idx ->
                    val ang = idx * (2.0 * Math.PI / 36.0)
                    StrokePoint(
                        x = cx + (rx * cos(ang)).toFloat(),
                        y = cy + (ry * sin(ang)).toFloat(),
                        pressure = first.pressure
                    )
                }
            }
            else -> stroke.points
        }
    }

    private fun strokeIntersectsPolyBounds(
        stroke: DrawingStroke,
        pMinX: Float,
        pMinY: Float,
        pMaxX: Float,
        pMaxY: Float
    ): Boolean {
        if (stroke.points.isEmpty()) return false
        val pad = max(2f, stroke.brushSize * 1.2f + 4f)
        val hasValidBounds = stroke.minX <= stroke.maxX && stroke.minY <= stroke.maxY &&
            stroke.minX != Float.MAX_VALUE && stroke.minY != Float.MAX_VALUE &&
            stroke.minX.isFinite() && stroke.maxX.isFinite() &&
            stroke.minY.isFinite() && stroke.maxY.isFinite()
        val sBounds = if (hasValidBounds) {
            floatArrayOf(stroke.minX, stroke.minY, stroke.maxX, stroke.maxY)
        } else {
            computeBounds(stroke.points)
        }
        return (sBounds[2] + pad) >= pMinX &&
            (sBounds[0] - pad) <= pMaxX &&
            (sBounds[3] + pad) >= pMinY &&
            (sBounds[1] - pad) <= pMaxY
    }

    private fun effectiveStrokeBounds(stroke: DrawingStroke): FloatArray {
        val hasValid = stroke.minX <= stroke.maxX && stroke.minY <= stroke.maxY &&
            stroke.minX != Float.MAX_VALUE && stroke.minY != Float.MAX_VALUE &&
            stroke.minX.isFinite() && stroke.maxX.isFinite() &&
            stroke.minY.isFinite() && stroke.maxY.isFinite()
        return if (hasValid) {
            floatArrayOf(stroke.minX, stroke.minY, stroke.maxX, stroke.maxY)
        } else {
            computeBounds(stroke.points)
        }
    }

    fun splitStrokesByPolygon(
        strokes: List<DrawingStroke>,
        poly: List<StrokePoint>,
        boundsWidth: Float = 1920f,
        boundsHeight: Float = 1080f
    ): SelectionSplitResult {
        if (strokes.isEmpty() || poly.size < 3) {
            return SelectionSplitResult(emptyList(), emptyList(), emptySet())
        }
        val polyBounds = computeBounds(poly)
        val pMinX = polyBounds[0]
        val pMinY = polyBounds[1]
        val pMaxX = polyBounds[2]
        val pMaxY = polyBounds[3]

        val capturedInside = ArrayList<DrawingStroke>()
        val stationaryOutside = ArrayList<DrawingStroke>()
        val affectedIds = LinkedHashSet<String>()

        for (stroke in strokes) {
            if (!strokeIntersectsPolyBounds(stroke, pMinX, pMinY, pMaxX, pMaxY)) {
                continue
            }

            if (stroke.tool == ToolType.BUCKET) {
                val step = stroke.brushSize.coerceAtLeast(1f)
                val inSpans = ArrayList<StrokePoint>()
                val outSpans = ArrayList<StrokePoint>()
                val pairCount = (stroke.points.size / 2) * 2
                var i = 0
                while (i < pairCount) {
                    val p0 = stroke.points[i]
                    val p1 = stroke.points[i + 1]
                    val y = p0.y
                    val left = min(p0.x, p1.x)
                    val right = max(p0.x, p1.x) + step
                    if (y + step < pMinY || y > pMaxY || right < pMinX || left > pMaxX) {
                        outSpans.add(p0)
                        outSpans.add(p1)
                    } else {
                        val crossings = computePolygonRowIntersections(y, poly)
                        val cuts = ArrayList<Float>(crossings.size + 2)
                        cuts.add(left)
                        for (cx in crossings) {
                            if (cx > left + 0.05f && cx < right - 0.05f) cuts.add(cx)
                        }
                        cuts.add(right)
                        for (cIdx in 0 until cuts.lastIndex) {
                            val sx = cuts[cIdx]
                            val ex = cuts[cIdx + 1]
                            if (ex - sx < 0.001f) continue
                            val midX = (sx + ex) * 0.5f
                            if (isPointInPolygon(midX, y, poly)) {
                                inSpans.add(StrokePoint(sx, y, p0.pressure))
                                inSpans.add(StrokePoint(ex, y, p1.pressure))
                            } else {
                                outSpans.add(StrokePoint(sx, y, p0.pressure))
                                outSpans.add(StrokePoint(ex, y, p1.pressure))
                            }
                        }
                    }
                    i += 2
                }
                if (inSpans.isNotEmpty()) {
                    affectedIds.add(stroke.id)
                    capturedInside.add(
                        withRecomputedBounds(stroke.copy(id = UUID.randomUUID().toString(), points = inSpans))
                    )
                    if (outSpans.isNotEmpty()) {
                        stationaryOutside.add(
                            withRecomputedBounds(stroke.copy(id = UUID.randomUUID().toString(), points = outSpans))
                        )
                    }
                }
                continue
            }

            if ((stroke.tool == ToolType.RECTANGLE || stroke.tool == ToolType.CIRCLE || stroke.tool == ToolType.LASSO) && stroke.isFilled) {
                val sb = effectiveStrokeBounds(stroke)
                val shapeCorners = listOf(
                    StrokePoint(sb[0], sb[1]),
                    StrokePoint(sb[2], sb[1]),
                    StrokePoint(sb[2], sb[3]),
                    StrokePoint(sb[0], sb[3])
                )
                val polyCenterHit = stroke.points.any { isPointInPolygon(it.x, it.y, poly) } ||
                    shapeCorners.any { isPointInPolygon(it.x, it.y, poly) } ||
                    poly.any { it.x in sb[0]..sb[2] && it.y in sb[1]..sb[3] }
                if (polyCenterHit) {
                    val allInside = stroke.points.isNotEmpty() &&
                        stroke.points.all { isPointInPolygon(it.x, it.y, poly) } &&
                        shapeCorners.all { isPointInPolygon(it.x, it.y, poly) }
                    affectedIds.add(stroke.id)
                    if (allInside) {
                        capturedInside.add(withRecomputedBounds(stroke.copy(id = UUID.randomUUID().toString())))
                    } else {
                        capturedInside.add(
                            withRecomputedBounds(
                                stroke.copy(
                                    id = UUID.randomUUID().toString(),
                                    clipPolygon = poly,
                                    clipInverted = false,
                                    clipBoundsWidth = boundsWidth,
                                    clipBoundsHeight = boundsHeight
                                )
                            )
                        )
                        // Preserve the outside portion of the filled shape so deleting inside keeps outside intact.
                        stationaryOutside.add(
                            withRecomputedBounds(
                                stroke.copy(
                                    id = UUID.randomUUID().toString(),
                                    clipPolygon = poly,
                                    clipInverted = true,
                                    clipBoundsWidth = boundsWidth,
                                    clipBoundsHeight = boundsHeight
                                )
                            )
                        )
                    }
                }
                continue
            }

            val sourcePts = when (stroke.tool) {
                ToolType.LINE, ToolType.RECTANGLE, ToolType.CIRCLE -> expandShapeOutlineToPolyline(stroke)
                else -> stroke.points
            }
            val effectiveTool = when (stroke.tool) {
                ToolType.LINE, ToolType.RECTANGLE, ToolType.CIRCLE -> ToolType.PEN
                else -> stroke.tool
            }

            val (insideRuns, outsideRuns) = clipPolylineByPolygon(sourcePts, poly)
            if (insideRuns.isEmpty()) {
                continue
            }

            affectedIds.add(stroke.id)
            if (outsideRuns.isEmpty() && stroke.tool !in listOf(ToolType.LINE, ToolType.RECTANGLE, ToolType.CIRCLE)) {
                capturedInside.add(withRecomputedBounds(stroke.copy(id = UUID.randomUUID().toString())))
            } else {
                for (run in insideRuns) {
                    capturedInside.add(
                        withRecomputedBounds(
                            stroke.copy(
                                id = UUID.randomUUID().toString(),
                                tool = effectiveTool,
                                points = run
                            )
                        )
                    )
                }
                for (run in outsideRuns) {
                    stationaryOutside.add(
                        withRecomputedBounds(
                            stroke.copy(
                                id = UUID.randomUUID().toString(),
                                tool = effectiveTool,
                                points = run
                            )
                        )
                    )
                }
            }
        }

        return SelectionSplitResult(
            capturedInside = capturedInside,
            stationaryOutside = stationaryOutside,
            affectedOriginalIds = affectedIds
        )
    }

    /**
     * Splits strokes according to active selection polarity.
     * When [isInverted] is false, captures strokes inside [poly].
     * When [isInverted] is true, protects content inside [poly] and captures everything outside [poly].
     */
    fun splitStrokesBySelection(
        strokes: List<DrawingStroke>,
        poly: List<StrokePoint>,
        isInverted: Boolean,
        boundsWidth: Float = 1920f,
        boundsHeight: Float = 1080f
    ): SelectionSplitResult {
        if (!isInverted) return splitStrokesByPolygon(strokes, poly, boundsWidth, boundsHeight)
        if (strokes.isEmpty() || poly.size < 3) {
            return SelectionSplitResult(emptyList(), emptyList(), emptySet())
        }

        val polyBounds = computeBounds(poly)
        val pMinX = polyBounds[0]
        val pMinY = polyBounds[1]
        val pMaxX = polyBounds[2]
        val pMaxY = polyBounds[3]

        val capturedSelected = ArrayList<DrawingStroke>()
        val stationaryProtected = ArrayList<DrawingStroke>()
        val affectedIds = LinkedHashSet<String>()

        for (stroke in strokes) {
            if (stroke.points.isEmpty()) continue
            if (!strokeIntersectsPolyBounds(stroke, pMinX, pMinY, pMaxX, pMaxY)) {
                // Entire stroke is outside the polygon -> belongs to inverted selection!
                affectedIds.add(stroke.id)
                capturedSelected.add(withRecomputedBounds(stroke.copy(id = UUID.randomUUID().toString())))
                continue
            }

            if (stroke.tool == ToolType.BUCKET) {
                val step = stroke.brushSize.coerceAtLeast(1f)
                val inSpans = ArrayList<StrokePoint>()
                val outSpans = ArrayList<StrokePoint>()
                val pairCount = (stroke.points.size / 2) * 2
                var i = 0
                while (i < pairCount) {
                    val p0 = stroke.points[i]
                    val p1 = stroke.points[i + 1]
                    val y = p0.y
                    val left = min(p0.x, p1.x)
                    val right = max(p0.x, p1.x) + step
                    if (y + step < pMinY || y > pMaxY || right < pMinX || left > pMaxX) {
                        outSpans.add(p0)
                        outSpans.add(p1)
                    } else {
                        val crossings = computePolygonRowIntersections(y, poly)
                        val cuts = ArrayList<Float>(crossings.size + 2)
                        cuts.add(left)
                        for (cx in crossings) {
                            if (cx > left + 0.05f && cx < right - 0.05f) cuts.add(cx)
                        }
                        cuts.add(right)
                        for (cIdx in 0 until cuts.lastIndex) {
                            val sx = cuts[cIdx]
                            val ex = cuts[cIdx + 1]
                            if (ex - sx < 0.001f) continue
                            val midX = (sx + ex) * 0.5f
                            if (isPointInPolygon(midX, y, poly)) {
                                inSpans.add(StrokePoint(sx, y, p0.pressure))
                                inSpans.add(StrokePoint(ex, y, p1.pressure))
                            } else {
                                outSpans.add(StrokePoint(sx, y, p0.pressure))
                                outSpans.add(StrokePoint(ex, y, p1.pressure))
                            }
                        }
                    }
                    i += 2
                }
                if (outSpans.isNotEmpty()) {
                    affectedIds.add(stroke.id)
                    capturedSelected.add(
                        withRecomputedBounds(stroke.copy(id = UUID.randomUUID().toString(), points = outSpans))
                    )
                    if (inSpans.isNotEmpty()) {
                        stationaryProtected.add(
                            withRecomputedBounds(stroke.copy(id = UUID.randomUUID().toString(), points = inSpans))
                        )
                    }
                }
                continue
            }

            if ((stroke.tool == ToolType.RECTANGLE || stroke.tool == ToolType.CIRCLE || stroke.tool == ToolType.LASSO) && stroke.isFilled) {
                val sb = effectiveStrokeBounds(stroke)
                val shapeCorners = listOf(
                    StrokePoint(sb[0], sb[1]),
                    StrokePoint(sb[2], sb[1]),
                    StrokePoint(sb[2], sb[3]),
                    StrokePoint(sb[0], sb[3])
                )
                val allInside = stroke.points.isNotEmpty() &&
                    stroke.points.all { isPointInPolygon(it.x, it.y, poly) } &&
                    shapeCorners.all { isPointInPolygon(it.x, it.y, poly) }
                if (!allInside) {
                    affectedIds.add(stroke.id)
                    capturedSelected.add(
                        withRecomputedBounds(
                            stroke.copy(
                                id = UUID.randomUUID().toString(),
                                clipPolygon = poly,
                                clipInverted = true,
                                clipBoundsWidth = boundsWidth,
                                clipBoundsHeight = boundsHeight
                            )
                        )
                    )
                    // Protect the inside portion of the filled shape so deleting outside keeps inside intact!
                    val anyOverlap = stroke.points.any { isPointInPolygon(it.x, it.y, poly) } ||
                        shapeCorners.any { isPointInPolygon(it.x, it.y, poly) } ||
                        poly.any { it.x in sb[0]..sb[2] && it.y in sb[1]..sb[3] }
                    if (anyOverlap) {
                        stationaryProtected.add(
                            withRecomputedBounds(
                                stroke.copy(
                                    id = UUID.randomUUID().toString(),
                                    clipPolygon = poly,
                                    clipInverted = false,
                                    clipBoundsWidth = boundsWidth,
                                    clipBoundsHeight = boundsHeight
                                )
                            )
                        )
                    }
                }
                continue
            }

            val sourcePts = when (stroke.tool) {
                ToolType.LINE, ToolType.RECTANGLE, ToolType.CIRCLE -> expandShapeOutlineToPolyline(stroke)
                else -> stroke.points
            }
            val effectiveTool = when (stroke.tool) {
                ToolType.LINE, ToolType.RECTANGLE, ToolType.CIRCLE -> ToolType.PEN
                else -> stroke.tool
            }

            val (insideRuns, outsideRuns) = clipPolylineByPolygon(sourcePts, poly)
            if (outsideRuns.isEmpty()) {
                continue
            }

            affectedIds.add(stroke.id)
            if (insideRuns.isEmpty() && stroke.tool !in listOf(ToolType.LINE, ToolType.RECTANGLE, ToolType.CIRCLE)) {
                capturedSelected.add(withRecomputedBounds(stroke.copy(id = UUID.randomUUID().toString())))
            } else {
                for (run in outsideRuns) {
                    capturedSelected.add(
                        withRecomputedBounds(
                            stroke.copy(
                                id = UUID.randomUUID().toString(),
                                tool = effectiveTool,
                                points = run
                            )
                        )
                    )
                }
                for (run in insideRuns) {
                    stationaryProtected.add(
                        withRecomputedBounds(
                            stroke.copy(
                                id = UUID.randomUUID().toString(),
                                tool = effectiveTool,
                                points = run
                            )
                        )
                    )
                }
            }
        }

        return SelectionSplitResult(
            capturedInside = capturedSelected,
            stationaryOutside = stationaryProtected,
            affectedOriginalIds = affectedIds
        )
    }
}
