package com.example

import com.example.engine.NativeRustBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DesktopStudioRustParamsTest {

    @Test
    fun strokeWaveformIsNormalizedAndTapered() {
        val wave = NativeRustBridge.computeCspStrokeWaveform(
            brushSize = 12f,
            hardness = 0.85f,
            stabilization = 40,
            antiAliasLevel = 2,
            taperStrength = 0.8f,
            aspectRatio = 1.0f,
            samples = 24
        )
        assertEquals(24 * 3, wave.size)
        val firstHw = wave[2]
        val midHw = wave[(12 * 3) + 2]
        val lastHw = wave[(23 * 3) + 2]
        assertTrue("Expected thicker mid-stroke than endpoints", midHw > firstHw && midHw > lastHw)
        for (i in 0 until 24) {
            assertTrue(wave[i * 3] in 0f..1f)
            assertTrue(wave[i * 3 + 1] in 0f..1f)
        }
    }

    @Test
    fun stabilizeAndCorrectSmoothsInteriorAndPinsEndpoints() {
        val raw = floatArrayOf(
            0f, 0f, 0.5f,
            10f, 20f, 0.6f,
            20f, -18f, 0.7f,
            30f, 18f, 0.8f,
            40f, 0f, 0.5f
        )
        val smoothed = NativeRustBridge.stabilizeAndCorrectStrokeXYP(raw, stabilization = 80, postCorrection = 6, antiAliasLevel = 2)
        assertEquals(raw.size, smoothed.size)
        // Endpoints stay pinned
        assertEquals(0f, smoothed[0], 0.001f)
        assertEquals(0f, smoothed[1], 0.001f)
        assertEquals(40f, smoothed[12], 0.001f)
        assertEquals(0f, smoothed[13], 0.001f)
        // Interior oscillation amplitude drops significantly
        assertTrue(abs(smoothed[4]) < abs(raw[4]))
        assertTrue(abs(smoothed[7]) < abs(raw[7]))
    }

    @Test
    fun hsvRoundTripMatchesOriginalRgb() {
        val colors = listOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFF3FA9F5.toInt())
        for (orig in colors) {
            val hsv = NativeRustBridge.argbToHsv(orig)
            val rebuilt = NativeRustBridge.hsvToArgb(hsv[0], hsv[1], hsv[2], 255)
            assertTrue(abs(((orig ushr 16) and 0xFF) - ((rebuilt ushr 16) and 0xFF)) <= 2)
            assertTrue(abs(((orig ushr 8) and 0xFF) - ((rebuilt ushr 8) and 0xFF)) <= 2)
            assertTrue(abs((orig and 0xFF) - (rebuilt and 0xFF)) <= 2)
        }
    }

    @Test
    fun navigatorViewportRectScalesWithZoom() {
        val full = NativeRustBridge.computeNavigatorViewportRect(1f, 0f, 0f, 1920f, 1080f)
        assertEquals(0f, full[0], 0.01f)
        assertEquals(1f, full[2], 0.01f)

        val zoomed = NativeRustBridge.computeNavigatorViewportRect(4f, 0f, 0f, 1920f, 1080f)
        val width = zoomed[2] - zoomed[0]
        assertEquals(0.25f, width, 0.02f)
    }

    @Test
    fun blendModesComputeExpectedOutput() {
        val white = 0xFFFFFFFF.toInt()
        val midGray = 0xFF808080.toInt()
        // Multiply white x gray = gray
        assertEquals(midGray, NativeRustBridge.evalBlendModeArgb(white, midGray, 1, 1f))
        // Screen black x gray = gray
        val black = 0xFF000000.toInt()
        assertEquals(midGray, NativeRustBridge.evalBlendModeArgb(black, midGray, 2, 1f))
        // Add gray + gray clamps to white
        assertEquals(0xFFFFFFFF.toInt(), NativeRustBridge.evalBlendModeArgb(midGray, midGray, 4, 1f))
        // Darken white vs gray = gray
        assertEquals(midGray, NativeRustBridge.evalBlendModeArgb(white, midGray, 5, 1f))
        // Lighten black vs gray = gray
        assertEquals(midGray, NativeRustBridge.evalBlendModeArgb(black, midGray, 6, 1f))
    }
}
