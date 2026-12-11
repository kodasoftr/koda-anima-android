package com.example.engine

import com.example.model.CanvasAnchor9
import com.example.model.MangaPage
import com.example.model.StrokePoint

data class MangaResizeSnapshot(
    val previousPage: MangaPage,
    val resizedPage: MangaPage
)

/**
 * In-editor Clip Studio-style Canvas Resize & Border Expand Engine for Manga pages.
 * Uses 9-point anchor alignment (`CanvasAnchor9`), preserves existing sparse artwork,
 * translates strokes, vector panel polygons, and speech balloons + tail coordinates accurately,
 * and returns a reversible snapshot for Undo/Redo.
 */
object MangaResizeEngine {

    fun computeAnchorOffset(
        oldWidth: Int,
        oldHeight: Int,
        newWidth: Int,
        newHeight: Int,
        anchor: CanvasAnchor9
    ): Pair<Float, Float> = anchor.computeOffset(oldWidth, oldHeight, newWidth, newHeight)

    fun resizePageCanvas(
        page: MangaPage,
        newWidthPx: Int,
        newHeightPx: Int,
        anchor: CanvasAnchor9
    ): MangaResizeSnapshot {
        val safeW = newWidthPx.coerceIn(256, 8192)
        val safeH = newHeightPx.coerceIn(256, 16384)
        val (dx, dy) = computeAnchorOffset(page.widthPx, page.heightPx, safeW, safeH, anchor)

        val translatedLayers = page.layers.map { layer ->
            layer.copy(
                strokes = layer.strokes.map { stroke ->
                    stroke.copy(
                        points = stroke.points.map { pt ->
                            StrokePoint(
                                x = pt.x + dx,
                                y = pt.y + dy,
                                pressure = pt.pressure
                            )
                        },
                        clipPolygon = stroke.clipPolygon?.map { cp ->
                            StrokePoint(x = cp.x + dx, y = cp.y + dy, pressure = cp.pressure)
                        },
                        minX = if (stroke.minX != Float.MAX_VALUE) stroke.minX + dx else stroke.minX,
                        maxX = if (stroke.maxX != -Float.MAX_VALUE) stroke.maxX + dx else stroke.maxX,
                        minY = if (stroke.minY != Float.MAX_VALUE) stroke.minY + dy else stroke.minY,
                        maxY = if (stroke.maxY != -Float.MAX_VALUE) stroke.maxY + dy else stroke.maxY
                    )
                }
            )
        }

        val translatedPanels = page.panels.map { panel ->
            panel.copy(
                pointsX = panel.pointsX.map { it + dx },
                pointsY = panel.pointsY.map { it + dy }
            )
        }

        val translatedBalloons = page.balloons.map { balloon ->
            balloon.copy(
                centerX = balloon.centerX + dx,
                centerY = balloon.centerY + dy,
                tailTipX = balloon.tailTipX + dx,
                tailTipY = balloon.tailTipY + dy
            )
        }

        val translatedLooseTexts = page.looseTexts.map { lt ->
            lt.copy(
                x = lt.x + dx,
                y = lt.y + dy
            )
        }

        val updatedPage = page.copy(
            widthPx = safeW,
            heightPx = safeH,
            layers = translatedLayers,
            panels = translatedPanels,
            balloons = translatedBalloons,
            looseTexts = translatedLooseTexts
        )
        return MangaResizeSnapshot(
            previousPage = page,
            resizedPage = updatedPage
        )
    }
}
