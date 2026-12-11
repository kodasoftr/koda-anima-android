package com.example.engine

import android.graphics.Path
import android.graphics.RectF
import com.example.model.KomaDrawTool
import com.example.model.KomaShapeKind
import com.example.model.MangaGuides
import com.example.model.PanelTemplateKind
import com.example.model.VectorPanelFrame
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Vector Panel Frame Engine (Koma / Quadros Vetoriais):
 * - Template generators respecting trim/safe guides & configurable gutter X/Y
 * - Freeform panel drawing on canvas: RECT, OVAL, slanted POLYGON, RDP-simplified LASSO
 * - Anytime vertex handle dragging, translation, lock enforcement, and diagonal knife cutting
 * - Exact point-in-panel & Android `Path` clipping (including ovals).
 */
object MangaPanelEngine {

    fun buildTemplatePanels(
        kind: PanelTemplateKind,
        pageWidth: Int,
        pageHeight: Int,
        guides: MangaGuides,
        gutterX: Float = 24f,
        gutterY: Float = 28f
    ): List<VectorPanelFrame> {
        val left = guides.safeMarginPx.toFloat().coerceIn(24f, pageWidth * 0.25f)
        val top = guides.safeMarginPx.toFloat().coerceIn(24f, pageHeight * 0.25f)
        val right = (pageWidth - left).coerceAtLeast(left + 64f)
        val bottom = (pageHeight - top).coerceAtLeast(top + 64f)
        val w = right - left
        val h = bottom - top
        val gx = gutterX.coerceAtLeast(0f)
        val gy = gutterY.coerceAtLeast(0f)

        return when (kind) {
            PanelTemplateKind.GRID_2X2 -> {
                val midX = left + w * 0.5f
                val midY = top + h * 0.5f
                listOf(
                    VectorPanelFrame.rect(left, top, midX - gx * 0.5f, midY - gy * 0.5f, gx, gy, name = "Quadro 1"),
                    VectorPanelFrame.rect(midX + gx * 0.5f, top, right, midY - gy * 0.5f, gx, gy, name = "Quadro 2"),
                    VectorPanelFrame.rect(left, midY + gy * 0.5f, midX - gx * 0.5f, bottom, gx, gy, name = "Quadro 3"),
                    VectorPanelFrame.rect(midX + gx * 0.5f, midY + gy * 0.5f, right, bottom, gx, gy, name = "Quadro 4")
                )
            }
            PanelTemplateKind.THREE_STRIP -> {
                val rowH = (h - gy * 2f) / 3f
                listOf(
                    VectorPanelFrame.rect(left, top, right, top + rowH, gx, gy, name = "Faixa 1"),
                    VectorPanelFrame.rect(left, top + rowH + gy, right, top + rowH * 2f + gy, gx, gy, name = "Faixa 2"),
                    VectorPanelFrame.rect(left, top + (rowH + gy) * 2f, right, bottom, gx, gy, name = "Faixa 3")
                )
            }
            PanelTemplateKind.MANGA_5_PANELS -> {
                val r1End = top + h * 0.28f
                val r2Start = r1End + gy
                val r2End = top + h * 0.64f
                val r3Start = r2End + gy
                val colSplit1 = left + w * 0.45f
                val colSplit2 = left + w * 0.55f
                listOf(
                    VectorPanelFrame.rect(left, top, right, r1End, gx, gy, name = "Mangá 1"),
                    VectorPanelFrame.rect(left, r2Start, colSplit1 - gx * 0.5f, r2End, gx, gy, name = "Mangá 2"),
                    VectorPanelFrame.rect(colSplit1 + gx * 0.5f, r2Start, right, r2End, gx, gy, name = "Mangá 3"),
                    VectorPanelFrame.rect(left, r3Start, colSplit2 - gx * 0.5f, bottom, gx, gy, name = "Mangá 4"),
                    VectorPanelFrame.rect(colSplit2 + gx * 0.5f, r3Start, right, bottom, gx, gy, name = "Mangá 5")
                )
            }
            PanelTemplateKind.ACTION_SPLIT -> {
                val slantOffset = w * 0.14f
                val midY = top + h * 0.5f
                val topX = listOf(left, right, right, left)
                val topY = listOf(top, top, midY - slantOffset * 0.5f - gy * 0.5f, midY + slantOffset * 0.5f - gy * 0.5f)
                val botX = listOf(left, right, right, left)
                val botY = listOf(midY + slantOffset * 0.5f + gy * 0.5f, midY - slantOffset * 0.5f + gy * 0.5f, bottom, bottom)
                listOf(
                    VectorPanelFrame(pointsX = topX, pointsY = topY, gutterX = gx, gutterY = gy, name = "Ação 1"),
                    VectorPanelFrame(pointsX = botX, pointsY = botY, gutterX = gx, gutterY = gy, name = "Ação 2")
                )
            }
        }
    }

    fun buildFreeformPanelFromGesture(
        drawTool: KomaDrawTool,
        points: List<Pair<Float, Float>>,
        borderWidth: Float = 5f,
        borderColor: Long = 0xFF101218L,
        namePrefix: String = "Koma"
    ): VectorPanelFrame? {
        if (points.size < 2) return null
        val first = points.first()
        val last = points.last()
        val minX = min(first.first, last.first)
        val maxX = max(first.first, last.first)
        val minY = min(first.second, last.second)
        val maxY = max(first.second, last.second)

        return when (drawTool) {
            KomaDrawTool.RECT -> {
                if (maxX - minX < 36f || maxY - minY < 36f) return null
                VectorPanelFrame.rect(
                    left = minX,
                    top = minY,
                    right = maxX,
                    bottom = maxY,
                    borderWidth = borderWidth,
                    borderColor = borderColor,
                    name = "$namePrefix Ret"
                )
            }
            KomaDrawTool.OVAL -> {
                if (maxX - minX < 36f || maxY - minY < 36f) return null
                VectorPanelFrame.oval(
                    left = minX,
                    top = minY,
                    right = maxX,
                    bottom = maxY,
                    borderWidth = borderWidth,
                    borderColor = borderColor,
                    name = "$namePrefix Oval"
                )
            }
            KomaDrawTool.POLYGON -> {
                if (maxX - minX < 36f || maxY - minY < 36f) return null
                val slant = (maxX - minX) * 0.14f
                VectorPanelFrame(
                    pointsX = listOf(minX + slant, maxX, maxX - slant, minX),
                    pointsY = listOf(minY, minY, maxY, maxY),
                    borderWidth = borderWidth,
                    borderColor = borderColor,
                    name = "$namePrefix Inclinado"
                )
            }
            KomaDrawTool.LASSO -> {
                val simplified = simplifyPolygonRdp(points, epsilon = 14f)
                if (simplified.size < 3 || polygonArea(simplified) < 900f) return null
                VectorPanelFrame(
                    pointsX = simplified.map { it.first },
                    pointsY = simplified.map { it.second },
                    borderWidth = borderWidth,
                    borderColor = borderColor,
                    name = "$namePrefix Laço"
                )
            }
        }
    }

    private fun simplifyPolygonRdp(pts: List<Pair<Float, Float>>, epsilon: Float): List<Pair<Float, Float>> {
        if (pts.size <= 4) return pts
        var maxDist = 0f
        var index = 0
        val start = pts.first()
        val end = pts.last()
        for (i in 1 until pts.lastIndex) {
            val d = pointLineDist(pts[i], start, end)
            if (d > maxDist) {
                maxDist = d
                index = i
            }
        }
        return if (maxDist > epsilon) {
            val left = simplifyPolygonRdp(pts.subList(0, index + 1), epsilon)
            val right = simplifyPolygonRdp(pts.subList(index, pts.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(start, end)
        }
    }

    private fun pointLineDist(p: Pair<Float, Float>, a: Pair<Float, Float>, b: Pair<Float, Float>): Float {
        val dx = b.first - a.first
        val dy = b.second - a.second
        val len = hypot(dx, dy)
        if (len < 1e-4f) return hypot(p.first - a.first, p.second - a.second)
        return abs(dy * p.first - dx * p.second + b.first * a.second - b.second * a.first) / len
    }

    fun findVertexHandle(
        panel: VectorPanelFrame,
        worldX: Float,
        worldY: Float,
        hitRadiusPx: Float = 36f
    ): Int {
        if (panel.isLocked) return -1
        if (panel.shapeKind == KomaShapeKind.OVAL) {
            val cornersX = listOf(panel.minX, panel.maxX, panel.maxX, panel.minX)
            val cornersY = listOf(panel.minY, panel.minY, panel.maxY, panel.maxY)
            for (i in 0..3) {
                if (hypot(worldX - cornersX[i], worldY - cornersY[i]) <= hitRadiusPx) return i
            }
            return -1
        }
        val n = minOf(panel.pointsX.size, panel.pointsY.size)
        var bestIdx = -1
        var bestDist = hitRadiusPx
        for (i in 0 until n) {
            val d = hypot(worldX - panel.pointsX[i], worldY - panel.pointsY[i])
            if (d <= bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        return bestIdx
    }

    fun moveVertex(
        panel: VectorPanelFrame,
        vertexIndex: Int,
        newX: Float,
        newY: Float
    ): VectorPanelFrame {
        if (panel.isLocked) return panel
        if (panel.shapeKind == KomaShapeKind.OVAL) {
            var left = panel.minX
            var top = panel.minY
            var right = panel.maxX
            var bottom = panel.maxY
            when (vertexIndex) {
                0 -> { left = min(newX, right - 40f); top = min(newY, bottom - 40f) }
                1 -> { right = max(newX, left + 40f); top = min(newY, bottom - 40f) }
                2 -> { right = max(newX, left + 40f); bottom = max(newY, top + 40f) }
                3 -> { left = min(newX, right - 40f); bottom = max(newY, top + 40f) }
                else -> return panel
            }
            return VectorPanelFrame.oval(
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                borderWidth = panel.borderWidth,
                borderColor = panel.borderColor,
                name = panel.name,
                isLocked = panel.isLocked
            ).copy(id = panel.id, clipStrokesInside = panel.clipStrokesInside)
        }
        if (vertexIndex !in panel.pointsX.indices || vertexIndex !in panel.pointsY.indices) return panel
        val nx = panel.pointsX.toMutableList()
        val ny = panel.pointsY.toMutableList()
        nx[vertexIndex] = newX
        ny[vertexIndex] = newY
        return panel.copy(pointsX = nx, pointsY = ny)
    }

    fun translatePanel(panel: VectorPanelFrame, dx: Float, dy: Float): VectorPanelFrame {
        if (panel.isLocked) return panel
        return panel.copy(
            pointsX = panel.pointsX.map { it + dx },
            pointsY = panel.pointsY.map { it + dy }
        )
    }

    fun knifeCutPanel(
        panel: VectorPanelFrame,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        gutterOverride: Float? = null
    ): Pair<VectorPanelFrame, VectorPanelFrame>? {
        if (panel.isLocked) return null
        val count = minOf(panel.pointsX.size, panel.pointsY.size)
        if (count < 3) return null
        val dx = x2 - x1
        val dy = y2 - y1
        val len = hypot(dx, dy)
        if (len < 8f) return null

        val nx = -dy / len
        val ny = dx / len
        val effectiveGutter = (gutterOverride ?: ((abs(nx) * panel.gutterX) + (abs(ny) * panel.gutterY)))
            .coerceIn(0f, 120f)
        val halfGap = effectiveGutter * 0.5f

        val pts = (0 until count).map { i -> panel.pointsX[i] to panel.pointsY[i] }

        val polyPos = clipPolygonHalfPlane(
            polygon = pts,
            lineX = x1 + nx * halfGap,
            lineY = y1 + ny * halfGap,
            nx = nx,
            ny = ny
        )
        val polyNeg = clipPolygonHalfPlane(
            polygon = pts,
            lineX = x1 - nx * halfGap,
            lineY = y1 - ny * halfGap,
            nx = -nx,
            ny = -ny
        )

        if (polyPos.size < 3 || polyNeg.size < 3) return null
        if (polygonArea(polyPos) < 150f || polygonArea(polyNeg) < 150f) return null

        val first = panel.copy(
            id = UUID.randomUUID().toString(),
            name = "${panel.name} A",
            shapeKind = KomaShapeKind.POLYGON,
            pointsX = polyPos.map { it.first },
            pointsY = polyPos.map { it.second }
        )
        val second = panel.copy(
            id = UUID.randomUUID().toString(),
            name = "${panel.name} B",
            shapeKind = KomaShapeKind.POLYGON,
            pointsX = polyNeg.map { it.first },
            pointsY = polyNeg.map { it.second }
        )
        return first to second
    }

    private fun clipPolygonHalfPlane(
        polygon: List<Pair<Float, Float>>,
        lineX: Float,
        lineY: Float,
        nx: Float,
        ny: Float
    ): List<Pair<Float, Float>> {
        if (polygon.isEmpty()) return emptyList()
        val output = ArrayList<Pair<Float, Float>>(polygon.size + 2)
        for (i in polygon.indices) {
            val curr = polygon[i]
            val prev = polygon[(i + polygon.size - 1) % polygon.size]
            val currSide = (curr.first - lineX) * nx + (curr.second - lineY) * ny
            val prevSide = (prev.first - lineX) * nx + (prev.second - lineY) * ny
            val currInside = currSide >= 0f
            val prevInside = prevSide >= 0f

            if (currInside != prevInside) {
                val denom = prevSide - currSide
                val t = if (abs(denom) > 1e-6f) (prevSide / denom).coerceIn(0f, 1f) else 0.5f
                output.add(
                    (prev.first + (curr.first - prev.first) * t) to
                        (prev.second + (curr.second - prev.second) * t)
                )
            }
            if (currInside) {
                output.add(curr)
            }
        }
        return output
    }

    fun polygonArea(polygon: List<Pair<Float, Float>>): Float {
        if (polygon.size < 3) return 0f
        var area2 = 0f
        for (i in polygon.indices) {
            val a = polygon[i]
            val b = polygon[(i + 1) % polygon.size]
            area2 += (a.first * b.second - b.first * a.second)
        }
        return abs(area2) * 0.5f
    }

    fun isPointInsidePanel(panel: VectorPanelFrame, x: Float, y: Float): Boolean =
        panel.containsPoint(x, y)

    fun buildPanelPath(panel: VectorPanelFrame): Path {
        val path = Path()
        if (panel.shapeKind == KomaShapeKind.OVAL) {
            path.addOval(RectF(panel.minX, panel.minY, panel.maxX, panel.maxY), Path.Direction.CW)
            return path
        }
        val n = minOf(panel.pointsX.size, panel.pointsY.size)
        if (n == 0) return path
        path.moveTo(panel.pointsX[0], panel.pointsY[0])
        for (i in 1 until n) {
            path.lineTo(panel.pointsX[i], panel.pointsY[i])
        }
        path.close()
        return path
    }
}
