package com.example

import com.example.engine.ProAnimationEngine
import com.example.engine.VoiceAndLipSyncEngine
import com.example.model.CanvasDeformTool
import com.example.model.DrawingStroke
import com.example.model.GraphCurveState
import com.example.model.LipSyncViseme
import com.example.model.MotionPathCurve
import com.example.model.MotionPathPoint
import com.example.model.StrokePoint
import com.example.model.Symmetry2DMode
import com.example.model.ToolType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProAnimationSuiteTest {

    @Test
    fun lipSyncAnalyzer_detectsSilenceVowelAndFricative() {
        val sampleRate = 22050
        val fps = 12
        val samplesPerFrame = sampleRate / fps
        val pcm = ShortArray(samplesPerFrame * 6)

        // Frame 0-1: silence
        // Frame 2-3: loud low-frequency sine wave (vowel open)
        for (i in (samplesPerFrame * 2) until (samplesPerFrame * 4)) {
            val t = i.toDouble() / sampleRate
            pcm[i] = (sin(2.0 * PI * 220.0 * t) * 20000.0).toInt().toShort()
        }
        // Frame 4-5: moderate amplitude high-frequency alternating signal (fricative/teeth)
        for (i in (samplesPerFrame * 4) until (samplesPerFrame * 6)) {
            pcm[i] = if (i % 2 == 0) 7000 else -7000
        }

        val cues = VoiceAndLipSyncEngine.analyzePcmSamplesToLipSyncCues(
            samples = pcm,
            sampleRateHz = sampleRate,
            fps = fps
        )
        assertTrue("Expected non-empty lip-sync cues", cues.isNotEmpty())
        val firstSilent = cues.firstOrNull { it.frameIndex == 0 }?.viseme
        assertEquals(LipSyncViseme.SILENT, firstSilent)
        val hasVowel = cues.any { it.viseme == LipSyncViseme.A || it.viseme == LipSyncViseme.E || it.viseme == LipSyncViseme.O }
        assertTrue("Expected vowel viseme for loud low-freq wave, got: $cues", hasVowel)
        val hasConsonant = cues.any { it.viseme == LipSyncViseme.F || it.viseme == LipSyncViseme.L || it.viseme == LipSyncViseme.M || it.viseme == LipSyncViseme.I }
        assertTrue("Expected consonant/fricative viseme for high-ZCR signal, got: $cues", hasConsonant)
    }

    @Test
    fun symmetry2D_mirrorsHorizontalVerticalQuadAndRadial() {
        val pts = listOf(StrokePoint(x = 120f, y = 80f), StrokePoint(x = 150f, y = 90f))
        val cx = 200f
        val cy = 200f

        val hBranches = ProAnimationEngine.mirrorStrokePoints(pts, Symmetry2DMode.HORIZONTAL, 6, cx, cy)
        assertEquals(1, hBranches.size)
        assertEquals(280f, hBranches[0][0].x, 0.01f)
        assertEquals(80f, hBranches[0][0].y, 0.01f)

        val vBranches = ProAnimationEngine.mirrorStrokePoints(pts, Symmetry2DMode.VERTICAL, 6, cx, cy)
        assertEquals(1, vBranches.size)
        assertEquals(120f, vBranches[0][0].x, 0.01f)
        assertEquals(320f, vBranches[0][0].y, 0.01f)

        val qBranches = ProAnimationEngine.mirrorStrokePoints(pts, Symmetry2DMode.QUAD, 6, cx, cy)
        assertEquals(3, qBranches.size)

        val rBranches = ProAnimationEngine.mirrorStrokePoints(pts, Symmetry2DMode.RADIAL, 6, cx, cy)
        assertEquals(5, rBranches.size)
        val baseDist = hypot(pts[0].x - cx, pts[0].y - cy)
        rBranches.forEach { branch ->
            val d = hypot(branch[0].x - cx, branch[0].y - cy)
            assertEquals(baseDist, d, 0.05f)
        }
    }

    @Test
    fun twoBoneIk_preservesSegmentLengthsAndFlipsBendPole() {
        val len1 = 100f
        val len2 = 80f
        val solA = ProAnimationEngine.solveTwoBoneIk(0f, 0f, len1, len2, 120f, 40f, flipBend = false)
        val solB = ProAnimationEngine.solveTwoBoneIk(0f, 0f, len1, len2, 120f, 40f, flipBend = true)

        assertEquals(len1, hypot(solA.jointX, solA.jointY), 0.1f)
        assertEquals(len2, hypot(solA.endX - solA.jointX, solA.endY - solA.jointY), 0.1f)
        assertEquals(120f, solA.endX, 0.1f)
        assertEquals(40f, solA.endY, 0.1f)
        assertNotEquals("Flipping bend pole should move joint", solA.jointY, solB.jointY)

        // Over-extended target clamps gracefully within max reach
        val clamped = ProAnimationEngine.solveTwoBoneIk(0f, 0f, len1, len2, 400f, 0f, flipBend = false)
        val totalDist = hypot(clamped.endX, clamped.endY)
        assertTrue("Clamped reach should not exceed len1+len2", totalDist <= len1 + len2 + 0.1f)
    }

    @Test
    fun cubicBezierGraphAndMotionPath_evaluateEndpointsAndMidpoint() {
        val ease = GraphCurveState(p1X = 0.42f, p1Y = 0f, p2X = 0.58f, p2Y = 1f)
        assertEquals(0f, ProAnimationEngine.evalCubicBezierY(0f, ease), 0.001f)
        assertEquals(1f, ProAnimationEngine.evalCubicBezierY(1f, ease), 0.001f)
        assertEquals(0.5f, ProAnimationEngine.evalCubicBezierY(0.5f, ease), 0.02f)

        val linear = GraphCurveState(p1X = 0.33f, p1Y = 0.33f, p2X = 0.67f, p2Y = 0.67f)
        val path = MotionPathCurve(
            startFrame = 0,
            endFrame = 10,
            points = listOf(MotionPathPoint(0f, 0f), MotionPathPoint(100f, 0f))
        )
        val mid = ProAnimationEngine.sampleMotionPath(path, frameIndex = 5, curve = linear)
        assertEquals(50f, mid.xNorm, 1.0f)
        assertEquals(0f, mid.yNorm, 0.1f)
        assertEquals(0f, mid.tangentDeg, 0.5f)
    }

    @Test
    fun liquifyTools_modifyPointsWithinRadiusAndBlurReducesOpacity() {
        val stroke = DrawingStroke(
            id = "s1",
            tool = ToolType.PEN,
            color = 0xFF000000L,
            brushSize = 4f,
            opacity = 1f,
            points = listOf(
                StrokePoint(100f, 100f),
                StrokePoint(120f, 100f),
                StrokePoint(400f, 400f)
            )
        )

        val pushed = ProAnimationEngine.applyLiquifyToStrokes(
            strokes = listOf(stroke),
            tool = CanvasDeformTool.LIQUIFY_PUSH,
            fromX = 100f,
            fromY = 100f,
            toX = 130f,
            toY = 100f,
            radiusPx = 80f,
            strength = 0.8f
        )[0]
        assertTrue("Point inside radius should move right", pushed.points[0].x > 100f)
        assertEquals("Point outside radius must not move", 400f, pushed.points[2].x, 0.001f)

        val bloated = ProAnimationEngine.applyLiquifyToStrokes(
            strokes = listOf(stroke),
            tool = CanvasDeformTool.LIQUIFY_BLOAT,
            fromX = 100f,
            fromY = 100f,
            toX = 100f,
            toY = 100f,
            radiusPx = 80f,
            strength = 0.8f
        )[0]
        assertTrue("Point near center should expand outward", bloated.points[1].x > 120f)

        val pinched = ProAnimationEngine.applyLiquifyToStrokes(
            strokes = listOf(stroke),
            tool = CanvasDeformTool.LIQUIFY_PINCH,
            fromX = 100f,
            fromY = 100f,
            toX = 100f,
            toY = 100f,
            radiusPx = 80f,
            strength = 0.8f
        )[0]
        assertTrue("Point near center should pull inward", pinched.points[1].x < 120f)

        val blurred = ProAnimationEngine.applyLiquifyToStrokes(
            strokes = listOf(stroke),
            tool = CanvasDeformTool.BLUR,
            fromX = 100f,
            fromY = 100f,
            toX = 100f,
            toY = 100f,
            radiusPx = 80f,
            strength = 0.8f
        )[0]
        assertTrue("Blur tool should soften stroke opacity", blurred.opacity < stroke.opacity)
        assertTrue("Opacity remains clamped safely", abs(blurred.opacity) >= 0.15f)
    }
}
