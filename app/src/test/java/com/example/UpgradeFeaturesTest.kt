package com.example

import android.content.Context
import android.graphics.Color as AndroidColor
import androidx.test.core.app.ApplicationProvider
import com.example.engine.Camera3DEngine
import com.example.engine.HardwareCapabilitiesEngine
import com.example.engine.MangaPixelOps
import com.example.engine.NativeRustBridge
import com.example.engine.SplashAudioEngine
import com.example.engine.UnifiedRenderEngine
import com.example.model.AnimationProject
import com.example.model.AppUiMode
import com.example.model.Camera3DSettings
import com.example.model.DrawingStroke
import com.example.model.Frame
import com.example.model.Layer
import com.example.model.MangaProject
import com.example.model.ProjectResolution
import com.example.model.StrokePoint
import com.example.model.SymbolInstanceKeyframe
import com.example.model.TimelineSymbolDefinition
import com.example.model.TimelineSymbolInstance
import com.example.model.ToolType
import com.example.ui.components.Android2DAnimState
import com.example.ui.components.Android2DEra
import com.example.ui.components.Android2DMascotController
import com.example.ui.components.buildCachedPs2BackdropBitmap
import com.example.ui.components.computeStabilizedPointer
import com.example.ui.components.shouldUseUnclippedPlayViewport
import com.example.viewmodel.KodanimaViewModel
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpgradeFeaturesTest {

    @Test
    fun `free loose text creates independent text in Animation 2D and Manga Studio`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)

        val animCreated = vm.createAnimationFreeLooseTextQuick(420f, 310f, "Cena 01")
        assertEquals("Cena 01", animCreated.text)
        val activeFrame = vm.uiState.value.project.frames[vm.uiState.value.currentFrameIndex]
        assertTrue(activeFrame.looseTexts.any { it.id == animCreated.id && it.text == "Cena 01" })

        vm.createAndOpenMangaProject(
            context,
            MangaProject(name = "Mangá Teste")
        )
        val mangaCreated = vm.createMangaFreeLooseTextQuick(250f, 180f, "SFX")
        assertEquals("SFX", mangaCreated.text)
        val currPage = vm.uiState.value.activeMangaProject?.activePage
        assertNotNull(currPage)
        assertTrue(currPage!!.looseTexts.any { it.id == mangaCreated.id && it.text == "SFX" })
    }

    @Test
    fun `manga anti-aliased bucket fill handles closed boundary cleanly without checker artifacts`() {
        val w = 48
        val h = 48
        val argb = IntArray(w * h) { AndroidColor.TRANSPARENT }
        // Draw solid closed black rectangle [8..39] x [8..39]
        for (y in 8..39) {
            for (x in 8..39) {
                if (x == 8 || x == 39 || y == 8 || y == 39) {
                    argb[y * w + x] = AndroidColor.BLACK
                }
            }
        }
        // Soft anti-aliased inner ring (partially translucent black)
        for (y in 9..38) {
            for (x in 9..38) {
                if (x == 9 || x == 38 || y == 9 || y == 38) {
                    argb[y * w + x] = AndroidColor.argb(60, 0, 0, 0)
                }
            }
        }

        val res = NativeRustBridge.floodFillBoundedSafe(
            refArgb = argb,
            width = w,
            height = h,
            seedX = 24,
            seedY = 24,
            tolerance = 40,
            expandPx = 1,
            closeGapsPx = 1,
            abortOnOuterPerimeter = true,
            aaFeather = true
        )
        assertEquals(NativeRustBridge.FloodFillSafeStatus.OK, res.status)
        val mask = res.mask
        assertNotNull(mask)
        // Interior pixels must all be solidly marked (1), zero checker gaps
        for (y in 12..35) {
            for (x in 12..35) {
                assertEquals("Interior ($x,$y) must be solidly filled", 1, mask!![y * w + x].toInt() and 0xFF)
            }
        }
        // Clicking open outside void aborts cleanly
        val voidRes = NativeRustBridge.floodFillBoundedSafe(
            refArgb = argb,
            width = w,
            height = h,
            seedX = 2,
            seedY = 2,
            tolerance = 32,
            expandPx = 1,
            closeGapsPx = 1,
            abortOnOuterPerimeter = true,
            aaFeather = true
        )
        assertEquals(NativeRustBridge.FloodFillSafeStatus.UNBOUNDED_VOID, voidRes.status)
    }

    @Test
    fun `unified selection arrow supports gradient handles, skew, opacity, and z-order`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)
        vm.selectTool(ToolType.SELECTION_ARROW)
        assertEquals(ToolType.SELECTION_ARROW, vm.uiState.value.selectedTool)

        val gradStroke = DrawingStroke(
            id = "grad_fill_1",
            tool = ToolType.BUCKET,
            bucketFillModeName = "GRADIENT",
            points = listOf(
                StrokePoint(100f, 140f), StrokePoint(220f, 140f),
                StrokePoint(100f, 160f), StrokePoint(220f, 160f)
            ),
            minX = 100f, minY = 140f, maxX = 220f, maxY = 160f,
            opacity = 1.0f
        )
        val inkStroke = DrawingStroke(
            id = "ink_1",
            tool = ToolType.PEN,
            points = listOf(StrokePoint(120f, 120f), StrokePoint(180f, 180f)),
            minX = 120f, minY = 120f, maxX = 180f, maxY = 180f
        )
        vm.addStrokeToCurrentLayer(gradStroke)
        vm.addStrokeToCurrentLayer(inkStroke)
        vm.setLassoSelection(
            listOf(
                StrokePoint(80f, 80f),
                StrokePoint(250f, 80f),
                StrokePoint(250f, 250f),
                StrokePoint(80f, 250f)
            )
        )
        vm.updateSelectionSkew(0.28f, -0.15f)
        assertEquals(0.28f, vm.uiState.value.activeSelection.skewX, 0.01f)
        assertEquals(-0.15f, vm.uiState.value.activeSelection.skewY, 0.01f)

        vm.updateSelectionOpacity(0.55f)
        assertEquals(0.55f, vm.uiState.value.activeSelection.opacity, 0.01f)

        vm.updateSelectedGradientTransform(offsetX = 45f, offsetY = -30f, angleDeg = 35f, scale = 1.6f)
        val updatedGrad = vm.uiState.value.activeSelection.capturedStrokes.first {
            it.tool == ToolType.BUCKET && it.bucketFillModeName == "GRADIENT"
        }
        assertEquals(45f, updatedGrad.bucketGradientOffsetX, 0.01f)
        assertEquals(-30f, updatedGrad.bucketGradientOffsetY, 0.01f)
        assertEquals(35f, updatedGrad.bucketGradientAngleDeg, 0.01f)
        assertEquals(1.6f, updatedGrad.bucketGradientScale, 0.01f)
    }

    @Test
    fun `3D Studio bounds capture off-canvas symbols and keep background strictly behind layers`() {
        val symDef = TimelineSymbolDefinition(
            id = "sym_hero",
            name = "Hero",
            internalFrames = listOf(
                Frame(
                    layers = listOf(
                        Layer(
                            strokes = listOf(
                                DrawingStroke(
                                    points = listOf(StrokePoint(-120f, 200f), StrokePoint(80f, 400f)),
                                    minX = -120f, minY = 200f, maxX = 80f, maxY = 400f
                                )
                            )
                        )
                    )
                )
            )
        )
        val symInst = TimelineSymbolInstance(
            id = "inst_1",
            symbolId = "sym_hero",
            keyframes = listOf(SymbolInstanceKeyframe(frameIndex = 0, x = -900f, y = -450f, scaleX = 1.2f, scaleY = 1.2f))
        )
        val project = AnimationProject(
            resolution = ProjectResolution(1280, 720, "HD"),
            symbols = listOf(symDef),
            symbolInstances = listOf(symInst)
        )
        val bounds = UnifiedRenderEngine.computeUnifiedSymbolsWorldBounds(project, 1280f, 720f)
        assertTrue("Symbol extending outside canvas should flag hasOffCanvas", bounds.hasOffCanvas)
        assertTrue("minX should extend left past 0f", bounds.minX < 0f)
        assertTrue("minY should extend up past 0f", bounds.minY < 0f)

        val sorted = Camera3DEngine.sort3DPlanesSafeBackgroundFirst(
            listOf(
                Triple("fg_layer", -5f, false),
                Triple("bg_plane", 99f, true),
                Triple("mid_layer", 2f, false)
            )
        )
        assertEquals("bg_plane", sorted.first())
    }

    @Test
    fun `Play viewport renders full unclipped world when camera disabled and stabilizer smooths pointer`() {
        assertTrue(shouldUseUnclippedPlayViewport(isCameraModeActive = false, camSettings = Camera3DSettings(isEnabled = false)))
        assertFalse(shouldUseUnclippedPlayViewport(isCameraModeActive = true, camSettings = Camera3DSettings(isEnabled = false)))
        assertFalse(shouldUseUnclippedPlayViewport(isCameraModeActive = false, camSettings = Camera3DSettings(isEnabled = true)))

        val vm = KodanimaViewModel()
        vm.setAnimationStabilizerLevel(8)
        assertEquals(8, vm.uiState.value.project.stabilizerLevel)

        val rawNext = computeStabilizedPointer(prevX = 100f, prevY = 100f, rawX = 200f, rawY = 200f, stabilizerLevel = 8)
        assertTrue("High stabilizer lags behind abrupt jump for silkier lines", rawNext.x in 110f..160f)

        val jittered = listOf(
            StrokePoint(0f, 0f, 1f),
            StrokePoint(25f, 12f, 1f),
            StrokePoint(50f, -10f, 1f),
            StrokePoint(75f, 8f, 1f),
            StrokePoint(100f, 0f, 1f)
        )
        val smoothed = MangaPixelOps.stabilizeStrokePoints(jittered, stabilizerLevel = 9)
        assertTrue(smoothed.size >= jittered.size)
        val maxAbsYAfter = smoothed.map { abs(it.y) }.maxOrNull() ?: 99f
        assertTrue("Stabilizer should attenuate y jitter (maxAfter=$maxAbsYAfter)", maxAbsYAfter <= 12f)
    }

    @Test
    fun `Home UI mode toggle, live perf monitor, PS2 code synth, and 3D Android mascots work end-to-end`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)
        vm.setUiMode(AppUiMode.PC)
        assertEquals(AppUiMode.PC, vm.uiState.value.preferences.uiMode)
        vm.setUiMode(AppUiMode.MOBILE)
        assertEquals(AppUiMode.MOBILE, vm.uiState.value.preferences.uiMode)

        val snap = HardwareCapabilitiesEngine.captureLivePerformanceSnapshot(context)
        assertTrue(snap.cpuModel.isNotBlank())
        assertTrue(snap.cpuCores >= 1)
        assertTrue(snap.totalRamMb >= 256L)
        assertTrue(snap.graphicsApi.contains("OpenGL ES"))

        val ambientPcm = SplashAudioEngine.generatePs2AboutAmbientSamples(sampleCount = 11025, sampleRate = 22050)
        assertEquals(11025, ambientPcm.size)
        assertTrue("PS2 synth must output audible waveform", ambientPcm.any { abs(it.toInt()) > 500 })

        val mascotCtrl = Android2DMascotController(createdAtMs = 1_000L)
        assertEquals(8, mascotCtrl.currentSlots().size)
        assertTrue(Android2DEra.entries.any { it.shortBadge == "2.0" })
        assertTrue(Android2DEra.entries.any { it.shortBadge == "4.4" })
        assertTrue(Android2DEra.entries.any { it.shortBadge == "14–16+" })
        val firstEra = mascotCtrl.currentMascot().era
        mascotCtrl.nextEra(animTimeSec = 1.0f, nowMs = 10_000L)
        assertTrue("nextEra must switch to next Android 2D mascot", mascotCtrl.currentMascot().era != firstEra)
        mascotCtrl.prevEra(animTimeSec = 1.5f, nowMs = 11_000L)
        assertEquals(firstEra, mascotCtrl.currentMascot().era)
        assertTrue(mascotCtrl.tickIdleBehavior(animTimeSec = 6.0f, nowMs = 16_000L))
        assertEquals(8, Android2DEra.entries.size)
        assertEquals(6, Android2DAnimState.entries.size)
        for (anim in Android2DAnimState.entries) {
            val pose = Android2DMascotController.evaluate2DPose(anim, timeSec = 1.25f, enterProgress = 0.8f)
            assertFalse(pose.offsetY.isNaN())
            assertFalse(pose.rightArmDeg.isNaN())
            assertFalse(pose.scaleX.isNaN())
        }
        val cachedBg = buildCachedPs2BackdropBitmap(1080, 1920, savedDrawingsCount = 18)
        assertTrue("Cached backdrop should cap largest side <= 640px", cachedBg.width <= 640 && cachedBg.height <= 640)
    }
}
