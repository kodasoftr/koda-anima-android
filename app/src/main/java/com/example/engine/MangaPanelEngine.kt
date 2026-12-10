package com.example.engine

import android.graphics.Path
import com.example.model.MangaGuides
import com.example.model.PanelTemplateKind
import com.example.model.VectorPanelFrame
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Vector Panel Frame Engine (Koma / Quadros Vetoriais):
 * - Template generators respecting trim/safe guides & configurable gutter X/Y
 * - Horizontal, Vertical, and Diagonal knife cutting splitting any convex polygon into 2 child panels
 * - Exact point-in-polygon & Android `Path` clipping so strokes drawn inside a panel stay clipped cleanly.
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

    /**
     * Cuts a convex panel polygon along arbitrary line `(x1, y1) -> (x2, y2)` (H/V/Diagonal),
     * creating two child polygons separated by configurable gutter width along the cut normal.
     */
    fun knifeCutPanel(
        panel: VectorPanelFrame,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        gutterOverride: Float? = null
    ): Pair<VectorPanelFrame, VectorPanelFrame>? {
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
            pointsX = polyPos.map { it.first },
            pointsY = polyPos.map { it.second }
        )
        val second = panel.copy(
            id = UUID.randomUUID().toString(),
            name = "${panel.name} B",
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
