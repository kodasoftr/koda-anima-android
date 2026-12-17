package com.example

import com.example.engine.MangaPanelEngine
import com.example.engine.NativeRustBridge
import com.example.model.BalloonShape
import com.example.model.Camera3DKeyframe
import com.example.model.Layer
import com.example.model.MangaBrushType
import com.example.model.MangaPage
import com.example.model.MangaProject
import com.example.model.MangaScreentoneType
import com.example.model.SceneObject3D
import com.example.model.VectorPanelFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AuditEvolutionAndFixesTest {

    @Test
    fun `rust core exports all audit jni symbols with zero panics`() {
        val rustSrcDir = listOf(
            File("rust-core/src"),
            File("../rust-core/src")
        ).firstOrNull { it.isDirectory }
        assertNotNull("rust-core/src directory should exist", rustSrcDir)

        val rsFiles = rustSrcDir!!.listFiles { f -> f.isFile && f.extension == "rs" }.orEmpty()
        val forbiddenRegex = Regex("""\.(unwrap|expect)\(|panic!|unreachable!|todo!|unimplemented!""")
        rsFiles.forEach { file ->
            assertFalse("Zero-panic violation in ${file.name}", forbiddenRegex.containsMatchIn(file.readText()))
        }

        val libRs = File(rustSrcDir, "lib.rs").readText()
        listOf(
            "nativeStepOrbitCameraPhysics",
            "nativeSolveAxisLockedGizmoDelta",
            "nativeStabilizeRealtimeStylusPoint",
            "nativeEvalLayer2DTween",
            "nativeGenerateScreentonePatternArgb",
            "nativeGenerateSpeedOrFocusLines",
            "nativeSplitKomaPanelPolygon"
        ).forEach { symbol ->
            assertTrue("Missing JNI symbol $symbol in lib.rs", libRs.contains(symbol))
        }
        assertTrue(File(rustSrcDir, "camera_physics.rs").isFile)
        assertTrue(File(rustSrcDir, "manga_engine.rs").isFile)
    }

    @Test
    fun `rust camera inertia stabilizer tween and gizmo axis lock behave deterministically`() {
        val step = NativeRustBridge.stepOrbitCameraPhysics(
            yawDeg = 10f,
            pitchDeg = 20f,
            zoom = 1.2f,
            panX = 0f,
            panY = 0f,
            velYaw = 120f,
            velPitch = -60f,
            velZoom = 1.5f,
            velPanX = 100f,
            velPanY = -50f,
            dtSec = 1f / 60f,
            damping = 6.5f
        )
        assertEquals(10, step.size)
        assertTrue("Yaw should advance positively", step[0] > 10f)
        assertTrue("Pitch should advance negatively", step[1] < 20f)
        assertTrue("Velocity should decay", step[5] < 120f && step[5] > 0f)

        val nanStep = NativeRustBridge.stepOrbitCameraPhysics(
            yawDeg = Float.NaN,
            pitchDeg = 999f,
            zoom = -5f,
            panX = Float.POSITIVE_INFINITY,
            panY = 0f,
            velYaw = Float.NaN,
            velPitch = 0f,
            velZoom = 0f,
            velPanX = 0f,
            velPanY = 0f,
            dtSec = 0.016f,
            damping = 6.5f
        )
        assertTrue(nanStep.all { it.isFinite() })
        assertTrue(nanStep[1] in -88f..88f)
        assertTrue(nanStep[2] in 0.15f..6.0f)

        // Axis lock Y isolates only Y component
        val deltaY = NativeRustBridge.solveAxisLockedGizmoDelta(
            mode = 0,
            axisLock = 2,
            screenDx = 24f,
            screenDy = -40f,
            axisXDx = 1f,
            axisXDy = 0f,
            axisYDx = 0f,
            axisYDy = -1f,
            axisZDx = 0.5f,
            axisZDy = 0.5f
        )
        assertEquals(0f, deltaY[0], 0.001f)
        assertEquals(40f, deltaY[1], 0.001f)
        assertEquals(0f, deltaY[2], 0.001f)

        // Realtime stylus stabilizer: level 0 passes through; level 8 smooths & respects lazy radius
        val rawPass = NativeRustBridge.stabilizeRealtimeStylusPoint(0f, 0f, 15f, 20f, 10f, 0)
        assertEquals(15f, rawPass[0], 0.001f)
        assertEquals(20f, rawPass[1], 0.001f)

        val deadZoneHold = NativeRustBridge.stabilizeRealtimeStylusPoint(100f, 100f, 103f, 104f, 2f, 8, lazyRadiusPx = 10f)
        assertEquals(100f, deadZoneHold[0], 0.001f)
        assertEquals(100f, deadZoneHold[1], 0.001f)

        val smoothed = NativeRustBridge.stabilizeRealtimeStylusPoint(100f, 100f, 140f, 100f, 12f, 8, lazyRadiusPx = 8f)
        assertTrue("Smoothed point should trail target", smoothed[0] > 100f && smoothed[0] < 140f)

        // 2D Keyframe tween evaluator (linear 0 -> 10 & hold mode)
        val kfs = floatArrayOf(
            0f, 0f, 0f, 1f, 1f, 0f, 1f, 0f, 0.25f, 0.1f, 0.25f, 1f,
            10f, 100f, 200f, 2f, 2f, 90f, 0.5f, 0f, 0.25f, 0.1f, 0.25f, 1f
        )
        val midTween = NativeRustBridge.evalLayer2DTween(kfs, 5f, autoInterp = true)
        assertNotNull(midTween)
        assertEquals(50f, midTween!![0], 0.5f)
        assertEquals(100f, midTween[1], 0.5f)
        assertEquals(1.5f, midTween[2], 0.05f)
        assertEquals(45f, midTween[4], 0.5f)

        val holdTween = NativeRustBridge.evalLayer2DTween(kfs, 5f, autoInterp = false)
        assertNotNull(holdTween)
        assertEquals(0f, holdTween!![0], 0.001f)
    }

    @Test
    fun `rust screentone speedlines and sutherland hodgman koma split generate valid geometry`() {
        for (type in MangaScreentoneType.entries) {
            val tile = IntArray(64 * 64)
            val ok = NativeRustBridge.generateScreentonePatternArgb(
                outArgb = tile,
                width = 64,
                height = 64,
                patternKind = type.rustKind,
                density = 0.55f,
                angleDeg = 45f,
                spacingPx = 12f,
                intensity = 0.9f,
                inkArgb = 0xFF000000.toInt(),
                oneBit = type == MangaScreentoneType.LINES
            )
            assertTrue("Screentone ${type.id} must succeed", ok)
            val nonZero = tile.count { it != 0 }
            assertTrue("Screentone ${type.id} should draw visible ink pixels", nonZero in 10 until tile.size)
            if (type == MangaScreentoneType.LINES) {
                assertTrue(
                    "1-bit screentone must emit only 0 or 255 alpha",
                    tile.all { px ->
                        val a = (px ushr 24) and 0xFF
                        a == 0 || a == 255
                    }
                )
            }
        }

        val parallelQuads = NativeRustBridge.generateSpeedOrFocusLines(
            isRadial = false,
            cx = 500f,
            cy = 500f,
            x0 = 100f,
            y0 = 100f,
            x1 = 600f,
            y1 = 100f,
            innerR = 80f,
            outerR = 600f,
            count = 24,
            thickness = 3.5f,
            intensity = 0.85f,
            seed = 42
        )
        assertEquals(24 * 8, parallelQuads.size)
        assertTrue(parallelQuads.all { it.isFinite() })

        val radialQuads = NativeRustBridge.generateSpeedOrFocusLines(
            isRadial = true,
            cx = 500f,
            cy = 500f,
            x0 = 500f,
            y0 = 500f,
            x1 = 700f,
            y1 = 700f,
            innerR = 90f,
            outerR = 450f,
            count = 32,
            thickness = 4f,
            intensity = 0.9f,
            seed = 99
        )
        assertEquals(32 * 8, radialQuads.size)
        assertTrue(radialQuads.all { it.isFinite() })

        val panel = VectorPanelFrame.rect(100f, 100f, 900f, 1100f, gutterX = 24f, gutterY = 24f, name = "Koma 1")
        for (preset in listOf("HORIZONTAL", "VERTICAL", "DIAGONAL_TL_BR", "DIAGONAL_BL_TR")) {
            val split = MangaPanelEngine.quickSplitPanel(panel, preset, gutterPx = 28f)
            assertNotNull("Koma split $preset must succeed", split)
            assertTrue(split!!.first.pointsX.size >= 3)
            assertTrue(split.second.pointsX.size >= 3)
        }
        val lockedSplit = MangaPanelEngine.quickSplitPanel(panel.copy(isLocked = true), "VERTICAL", 24f)
        assertNull("Locked panel must not split", lockedSplit)

        assertTrue(BalloonShape.entries.contains(BalloonShape.WHISPER))
    }

    @Test
    fun `studio 3d hierarchy animation 2d layer models and manga controls evaluate cleanly`() {
        // 1. Studio 3D: Parenting & Lock invariants + Camera3DEngine FOV/Transform evaluation
        val objParent = SceneObject3D(
            id = "obj_p",
            name = "Mesa",
            meshAssetPath = "builtin://cube",
            isLocked = false
        )
        val objChild = SceneObject3D(
            id = "obj_c",
            name = "Caneca",
            meshAssetPath = "builtin://cube",
            isLocked = true,
            parentId = objParent.id
        )
        assertEquals("obj_p", objChild.parentId)
        assertTrue(objChild.isLocked)

        val camSettings = com.example.model.Camera3DSettings(
            isEnabled = true,
            keyframes = listOf(Camera3DKeyframe(frameIndex = 0, fovDegrees = 68f)),
            scene3DObjects = listOf(objParent, objChild)
        )
        assertEquals(68f, com.example.engine.Camera3DEngine.evaluateCameraAtFrame(camSettings, 0).fovDegrees, 0.01f)

        // 2. Animation 2D: Layer grouping, clipping mask, duplication & hold-frame invariants
        val baseLayer = Layer(
            name = "Lineart",
            isClippingMask = true,
            groupId = "grp_char",
            groupName = "Personagem"
        )
        val dupLayer = baseLayer.copy(id = "dup-1", name = "${baseLayer.name} (Cópia)")
        val frame = com.example.model.Frame(holdFrames = 3, layers = listOf(baseLayer, dupLayer))
        assertEquals(3, frame.holdFrames)
        assertEquals(2, frame.layers.size)
        assertTrue(frame.layers[0].isClippingMask)
        assertEquals("Personagem", frame.layers[0].groupName)
        assertEquals(listOf(dupLayer, baseLayer), frame.layers.reversed())

        // 3. Manga Screentone & Speed-Line model/enum validation
        val customManga = MangaProject(
            name = "Mangá Teste",
            activeMangaBrush = MangaBrushType.RETICULA_LPI,
            screentoneType = MangaScreentoneType.HALFTONE_GRADIENT,
            screentoneDensity = 0.72f,
            screentoneAngleDeg = 15f,
            screentoneIntensity = 0.92f,
            speedLineCount = 72,
            speedLineThicknessPx = 6.0f,
            speedLineIntensity = 0.95f,
            pages = listOf(
                MangaPage(
                    layers = listOf(Layer(name = "Arte", groupName = "Cena")),
                    panels = listOf(VectorPanelFrame.rect(100f, 100f, 900f, 1300f, name = "Q1"))
                )
            )
        )
        assertEquals(MangaScreentoneType.HALFTONE_GRADIENT, customManga.screentoneType)
        assertEquals(72, customManga.speedLineCount)
        val splitPanels = MangaPanelEngine.quickSplitPanel(customManga.activePage.panels[0], "VERTICAL", 24f)
        assertNotNull(splitPanels)
    }
}
