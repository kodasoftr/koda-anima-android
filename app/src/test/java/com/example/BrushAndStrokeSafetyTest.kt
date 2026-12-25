package com.example

import com.example.model.BrushDynamicParams
import com.example.model.BrushPreset
import com.example.model.DrawingStroke
import com.example.model.StrokePoint
import com.example.model.ToolType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BrushAndStrokeSafetyTest {

    @Test
    fun allNativeBrushPresets_roundTripCompactJson_withFiniteParams() {
        val presets = BrushPreset.ALL_NATIVE_PRESETS
        assertTrue("Expected native brush presets", presets.isNotEmpty())
        presets.forEach { preset ->
            val json = preset.dynamicParams.toCompactJson()
            assertTrue("Empty JSON for ${preset.shortLabel}", json.isNotBlank())
            val parsed = BrushDynamicParams.fromJsonOrNull(json)
            assertNotNull("Failed to parse JSON for ${preset.shortLabel}", parsed)
            val p = parsed!!
            assertTrue("${preset.shortLabel} hardness finite", p.hardness.isFinite())
            assertTrue("${preset.shortLabel} spacing finite", p.spacing.isFinite())
            assertTrue("${preset.shortLabel} flow finite", p.flow.isFinite())
            assertTrue("${preset.shortLabel} sizeScale finite", p.sizeScale.isFinite())
            assertTrue("${preset.shortLabel} opacityScale finite", p.opacityScale.isFinite())
            assertEquals("${preset.shortLabel} engineKind round-trip", preset.dynamicParams.engineKind, p.engineKind)
        }
    }

    @Test
    fun drawingStrokeIntersects_handlesNonFiniteAndEmptySafely() {
        val empty = DrawingStroke(tool = ToolType.PEN, points = emptyList())
        assertFalse(empty.intersects(0f, 0f, 100f, 100f))

        val nanOnly = DrawingStroke(
            tool = ToolType.BRUSH,
            brushSize = Float.NaN,
            points = listOf(StrokePoint(Float.NaN, Float.POSITIVE_INFINITY, Float.NaN))
        )
        assertFalse(nanOnly.intersects(0f, 0f, 100f, 100f))

        val mixed = DrawingStroke(
            tool = ToolType.BRUSH,
            brushSize = 20f,
            points = listOf(
                StrokePoint(Float.NaN, 10f, 0.5f),
                StrokePoint(50f, 50f, 0.8f)
            )
        )
        assertTrue(mixed.intersects(0f, 0f, 100f, 100f))
        assertTrue("Scatter stroke should intersect near boundary", mixed.intersects(115f, 115f, 160f, 160f))
        assertFalse(mixed.intersects(500f, 500f, 600f, 600f))
    }
}
