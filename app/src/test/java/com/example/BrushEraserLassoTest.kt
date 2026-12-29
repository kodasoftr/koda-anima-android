package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.example.engine.KodanimaGraphicsEngine
import com.example.engine.MangaLayerCompositor
import com.example.engine.SelectionGeometryHelper
import com.example.model.BrushPreset
import com.example.model.DrawingStroke
import com.example.model.Layer
import com.example.model.MangaPage
import com.example.model.MangaProject
import com.example.model.StrokePoint
import com.example.model.ToolType
import com.example.model.VectorPanelFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BrushEraserLassoTest {

    private fun countNonTransparentPixels(bmp: Bitmap): Int {
        var count = 0
        val pixels = IntArray(bmp.width * bmp.height)
        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        for (px in pixels) {
            if (Color.alpha(px) > 0) count++
        }
        return count
    }

    @Test
    fun allNativeBrushPresets_renderVisiblePixels_singleAndMultiPoint() {
        val presets = BrushPreset.ALL_NATIVE_PRESETS
        assertTrue("Expected native presets", presets.isNotEmpty())
        val bmp = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        for (preset in presets) {
            val json = preset.dynamicParams.toCompactJson()
            val multiStroke = SelectionGeometryHelper.withRecomputedBounds(
                DrawingStroke(
                    tool = ToolType.BRUSH,
                    color = 0xFF102030L,
                    brushSize = 24f,
                    opacity = 1.0f,
                    brushPresetId = preset.id,
                    customBrushParams = json,
                    points = listOf(
                        StrokePoint(30f, 80f, 0.7f),
                        StrokePoint(65f, 70f, 0.9f),
                        StrokePoint(100f, 85f, 1.0f),
                        StrokePoint(130f, 78f, 0.6f)
                    )
                )
            )
            bmp.eraseColor(Color.TRANSPARENT)
            KodanimaGraphicsEngine.drawStrokeToCanvas(multiStroke, canvas)
            val multiCount = countNonTransparentPixels(bmp)
            assertTrue(
                "Preset '${preset.shortLabel}' (id=${preset.id}, engine=${preset.dynamicParams.engineKind}) rendered 0 pixels (multi-point)",
                multiCount > 0
            )

            val singleStroke = multiStroke.copy(points = listOf(StrokePoint(80f, 80f, 0.9f)))
            bmp.eraseColor(Color.TRANSPARENT)
            KodanimaGraphicsEngine.drawStrokeToCanvas(singleStroke, canvas)
            val singleCount = countNonTransparentPixels(bmp)
            assertTrue(
                "Preset '${preset.shortLabel}' (id=${preset.id}, engine=${preset.dynamicParams.engineKind}) rendered 0 pixels (single-point)",
                singleCount > 0
            )
        }
        bmp.recycle()
    }

    @Test
    fun eraser_clearsPixelsCleanly_evenWithTranslucentPresetId() {
        val bmp = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val paintStroke = SelectionGeometryHelper.withRecomputedBounds(
            DrawingStroke(
                tool = ToolType.BRUSH,
                color = 0xFF000000L,
                brushSize = 40f,
                opacity = 1.0f,
                points = listOf(StrokePoint(20f, 80f, 1f), StrokePoint(140f, 80f, 1f))
            )
        )
        // Pick an eraser preset ID (even one that maps to a lower opacityScale in brush library)
        val translucentPresetId = BrushPreset.ALL_NATIVE_PRESETS
            .minByOrNull { it.dynamicParams.opacityScale }?.id ?: 0
        val eraserStroke = SelectionGeometryHelper.withRecomputedBounds(
            DrawingStroke(
                tool = ToolType.ERASER,
                color = 0xFFFFFFFFL,
                brushSize = 36f,
                opacity = 1.0f,
                brushPresetId = translucentPresetId,
                points = listOf(StrokePoint(80f, 40f, 1f), StrokePoint(80f, 120f, 1f))
            )
        )
        val layer = Layer(name = "Ink", strokes = listOf(paintStroke, eraserStroke))
        bmp.eraseColor(Color.TRANSPARENT)
        KodanimaGraphicsEngine.drawLayerToCanvas(layer, canvas, 160, 160)

        // Center pixel was painted then erased -> alpha must be 0
        assertEquals("Erased center pixel should be fully transparent", 0, Color.alpha(bmp.getPixel(80, 80)))
        // Left & right sides outside eraser must remain opaque
        assertTrue("Left ink should remain", Color.alpha(bmp.getPixel(35, 80)) > 200)
        assertTrue("Right ink should remain", Color.alpha(bmp.getPixel(125, 80)) > 200)
        bmp.recycle()
    }

    @Test
    fun mangaCompositor_eraserStartedOutsidePanel_erasesInsidePanel() {
        MangaLayerCompositor.clearCache()
        val panel = VectorPanelFrame(
            id = "p1",
            pointsX = listOf(60f, 200f, 200f, 60f),
            pointsY = listOf(40f, 40f, 180f, 180f),
            borderWidth = 4f,
            borderColor = 0xFF000000L,
            clipStrokesInside = true,
            opaqueBackground = false
        )
        val ink = SelectionGeometryHelper.withRecomputedBounds(
            DrawingStroke(
                tool = ToolType.BRUSH,
                color = 0xFFFF0000L,
                brushSize = 40f,
                opacity = 1.0f,
                points = listOf(StrokePoint(80f, 110f, 1f), StrokePoint(180f, 110f, 1f))
            )
        )
        // Eraser starts OUTSIDE the panel (x=20) and drags right through the ink inside (x=130)
        val eraserCrossing = SelectionGeometryHelper.withRecomputedBounds(
            DrawingStroke(
                tool = ToolType.ERASER,
                color = 0xFFFFFFFFL,
                brushSize = 36f,
                opacity = 1.0f,
                points = listOf(StrokePoint(20f, 110f, 1f), StrokePoint(130f, 110f, 1f))
            )
        )
        val page = MangaPage(
            widthPx = 240,
            heightPx = 220,
            panels = listOf(panel),
            layers = listOf(Layer(name = "Ink", strokes = listOf(ink, eraserCrossing)))
        )
        val project = MangaProject(name = "Test", pages = listOf(page))

        val composed = MangaLayerCompositor.composePageLayersBitmap(
            page = page,
            project = project,
            targetW = 240,
            targetH = 220
        )
        // At (110, 110) inside panel & inside eraser path -> alpha should be cleared
        assertEquals("Pixel crossed by outside-started eraser inside panel must be erased", 0, Color.alpha(composed.getPixel(110, 110)))
        // At (175, 110) inside panel & beyond eraser end -> ink must still exist
        assertTrue("Pixel outside eraser path inside panel must remain", Color.alpha(composed.getPixel(175, 110)) > 180)
        composed.recycle()
    }

    @Test
    fun lassoSplit_filledShape_preservesOutsideOnInsideDelete_andPreservesInsideOnOutsideDelete() {
        val poly = listOf(
            StrokePoint(50f, 50f),
            StrokePoint(100f, 50f),
            StrokePoint(100f, 100f),
            StrokePoint(50f, 100f),
            StrokePoint(50f, 50f)
        )
        val filledRect = DrawingStroke(
            id = "rect-1",
            tool = ToolType.RECTANGLE,
            color = 0xFF00AAFFL,
            isFilled = true,
            points = listOf(StrokePoint(20f, 20f), StrokePoint(150f, 150f))
            // Intentionally unset bounds (Float.MAX_VALUE) to also verify fallback bound computation
        )

        // Normal split (delete inside, keep outside)
        val insideSplit = SelectionGeometryHelper.splitStrokesBySelection(
            strokes = listOf(filledRect),
            poly = poly,
            isInverted = false,
            boundsWidth = 200f,
            boundsHeight = 200f
        )
        assertTrue(insideSplit.affectedOriginalIds.contains("rect-1"))
        assertEquals(1, insideSplit.capturedInside.size)
        assertFalse(insideSplit.capturedInside[0].clipInverted)
        assertEquals("Outside remainder must be preserved on inside delete", 1, insideSplit.stationaryOutside.size)
        assertTrue(insideSplit.stationaryOutside[0].clipInverted)

        // Inverted split (delete outside, keep inside)
        val outsideSplit = SelectionGeometryHelper.splitStrokesBySelection(
            strokes = listOf(filledRect),
            poly = poly,
            isInverted = true,
            boundsWidth = 200f,
            boundsHeight = 200f
        )
        assertTrue(outsideSplit.affectedOriginalIds.contains("rect-1"))
        assertEquals(1, outsideSplit.capturedInside.size)
        assertTrue(outsideSplit.capturedInside[0].clipInverted)
        assertEquals("Inside portion must be protected on outside delete", 1, outsideSplit.stationaryOutside.size)
        assertFalse(outsideSplit.stationaryOutside[0].clipInverted)
    }

    @Test
    fun lassoSplit_polylineAndBucket_keepCorrectHalf() {
        val poly = listOf(
            StrokePoint(40f, 0f),
            StrokePoint(80f, 0f),
            StrokePoint(80f, 100f),
            StrokePoint(40f, 100f),
            StrokePoint(40f, 0f)
        )
        val line = DrawingStroke(
            id = "line-1",
            tool = ToolType.PEN,
            brushSize = 6f,
            points = listOf(StrokePoint(0f, 50f), StrokePoint(120f, 50f))
        )
        val bucket = DrawingStroke(
            id = "bucket-1",
            tool = ToolType.BUCKET,
            brushSize = 4f,
            points = listOf(StrokePoint(0f, 50f), StrokePoint(116f, 50f))
        )

        val insideDel = SelectionGeometryHelper.splitStrokesBySelection(
            strokes = listOf(line, bucket),
            poly = poly,
            isInverted = false
        )
        assertEquals(2, insideDel.affectedOriginalIds.size)
        // Line splits into 2 outside runs; Bucket stores both outside spans in 1 stroke -> 3 strokes total
        assertEquals(3, insideDel.stationaryOutside.size)
        val outLineRuns = insideDel.stationaryOutside.filter { it.tool == ToolType.PEN }
        val outBuckets = insideDel.stationaryOutside.filter { it.tool == ToolType.BUCKET }
        assertEquals(2, outLineRuns.size)
        assertEquals(1, outBuckets.size)
        assertEquals(4, outBuckets[0].points.size)
        assertTrue(insideDel.stationaryOutside.all { s ->
            s.points.all { p -> p.x <= 40.1f || p.x >= 79.9f }
        })

        val outsideDel = SelectionGeometryHelper.splitStrokesBySelection(
            strokes = listOf(line, bucket),
            poly = poly,
            isInverted = true
        )
        assertEquals(2, outsideDel.affectedOriginalIds.size)
        // Each stroke keeps strictly its middle inside piece (40..80)
        assertEquals(2, outsideDel.stationaryOutside.size)
        assertTrue(outsideDel.stationaryOutside.all { s ->
            s.points.all { p -> p.x >= 39.9f && p.x <= 80.1f }
        })
    }

    @Test
    fun computeStrokeContentHash_matchesOptimisticAndStampedStroke() {
        val pts = listOf(StrokePoint(10f, 20f, 0.5f), StrokePoint(50f, 60f, 0.8f), StrokePoint(90f, 40f, 0.6f))
        val optimistic = DrawingStroke(
            id = "stroke-abc",
            authorId = "",
            tool = ToolType.BRUSH,
            brushSize = 16f,
            opacity = 0.9f,
            points = pts
        )
        val stamped = SelectionGeometryHelper.withRecomputedBounds(
            optimistic.copy(authorId = "author-xyz")
        )
        assertEquals(
            "Optimistic CanvasView stroke hash must match ViewModel-stamped stroke hash",
            KodanimaGraphicsEngine.computeStrokeContentHash(optimistic),
            KodanimaGraphicsEngine.computeStrokeContentHash(stamped)
        )
    }
}
