package com.example

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.engine.FileImportExportManager
import com.example.engine.KodanimaGraphicsEngine
import com.example.engine.TimelineTrackEngine
import com.example.model.CameraEasingCurve
import com.example.model.DrawingStroke
import com.example.model.ProjectResolution
import com.example.model.StrokePoint
import com.example.model.SymbolBehavior
import com.example.model.SymbolPlayMode
import com.example.model.SymbolRegistrationPreset
import com.example.model.TimelineSymbolType
import com.example.model.ToolType
import com.example.viewmodel.KodanimaViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class SymbolSystemTest {

    private fun newTestVm(name: String = "SymbolProj"): KodanimaViewModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return KodanimaViewModel().apply {
            initializeWithContext(context)
            loadNewEmptyProject(name, ProjectResolution(320, 240, "320x240"), 12)
        }
    }

    private fun makeStroke(
        id: String,
        colorArgb: Long,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float
    ): DrawingStroke = DrawingStroke(
        id = id,
        tool = ToolType.PEN,
        color = colorArgb,
        brushSize = 18f,
        points = listOf(StrokePoint(x0, y0, 1f), StrokePoint(x1, y1, 1f))
    )

    @Test
    fun multiFrameAndMultiLayerConversion_createsSymbolAssetAndCascadeUpdatesInstances() {
        val vm = newTestVm("CascadeTest")
        vm.addFrame() // now 2 frames: 0, 1

        // Draw red stroke on Frame 0 and green stroke on Frame 1
        vm.goToFrame(0)
        vm.addStrokeToCurrentLayer(makeStroke("r0", Color.RED.toLong() and 0xFFFFFFFFL, 40f, 40f, 120f, 120f))
        vm.goToFrame(1)
        vm.addStrokeToCurrentLayer(makeStroke("g1", Color.GREEN.toLong() and 0xFFFFFFFFL, 140f, 60f, 220f, 160f))

        // Multi-select frames 0 and 1, convert into a Graphic Symbol with CENTER pivot
        vm.toggleTimelineFrameSelection(0, additive = true)
        vm.toggleTimelineFrameSelection(1, additive = true)
        vm.convertSelectionToSymbol(
            name = "OlhoPiscando",
            behavior = SymbolBehavior.GRAPHIC,
            symbolType = TimelineSymbolType.COMMON,
            registrationPreset = SymbolRegistrationPreset.CENTER
        )

        val stateAfterCreate = vm.uiState.value
        assertEquals(1, stateAfterCreate.project.symbols.size)
        val symDef = stateAfterCreate.project.symbols.first()
        assertEquals("OlhoPiscando", symDef.name)
        assertEquals(2, symDef.internalFrames.size)
        assertTrue("Symbol pivot should be initialized", symDef.hasCustomPivot)
        assertEquals(1, stateAfterCreate.project.symbolInstances.size)

        // Place a second instance from library at different X offset
        vm.placeSymbolInstanceFromLibrary(symDef.id)
        val instances = vm.uiState.value.project.symbolInstances
        assertEquals(2, instances.size)
        val instA = instances[0]
        val instB = instances[1]
        vm.updateSymbolInstanceTransform(instB.id, dx = 80f, dy = 0f)

        // Enter Edit-in-Place on instA and add a BLUE stroke inside internal frame 0
        vm.enterSymbolEdit(instA.id)
        assertEquals(1, vm.uiState.value.symbolEditStack.size)
        vm.goToFrame(0)
        vm.addStrokeToCurrentLayer(makeStroke("b_cascade", Color.BLUE.toLong() and 0xFFFFFFFFL, 70f, 70f, 90f, 90f))
        vm.exitSymbolEdit()
        assertEquals(0, vm.uiState.value.symbolEditStack.size)

        // Both instances reference the updated Master SymbolAsset (cascade edit!)
        val updatedDef = vm.uiState.value.project.symbols.first { it.id == symDef.id }
        assertTrue(updatedDef.internalFrames[0].layers.first().strokes.any { it.id == "b_cascade" })

        val bmp = KodanimaGraphicsEngine.renderFrameToBitmap(
            frame = vm.uiState.value.project.frames[0],
            width = 320,
            height = 240,
            project = vm.uiState.value.project,
            tickFloat = 0f
        )
        // Instance A around (80,80) and Instance B shifted +80 -> (160,80) should both show BLUE pixels
        assertEquals(Color.BLUE, bmp.getPixel(80, 80))
        assertEquals(Color.BLUE, bmp.getPixel(160, 80))
        bmp.recycle()
    }

    @Test
    fun recursiveNesting_andBreadcrumbsPreserveCanonicalProject() {
        val vm = newTestVm("NestedHierarchy")
        // Create inner symbol: Olhos
        vm.addStrokeToCurrentLayer(makeStroke("eye", Color.CYAN.toLong() and 0xFFFFFFFFL, 100f, 100f, 120f, 100f))
        vm.toggleTimelineFrameSelection(0, additive = true)
        vm.convertSelectionToSymbol("Olhos", SymbolBehavior.GRAPHIC)
        val eyesInstId = vm.uiState.value.project.symbolInstances.first().id

        // Convert layer/frame containing Olhos into outer symbol: Cabeca
        vm.toggleTimelineFrameSelection(0, additive = true)
        vm.convertSelectionToSymbol("Cabeca", SymbolBehavior.GRAPHIC)
        val headInst = vm.uiState.value.project.symbolInstances.first()
        val headDef = vm.uiState.value.project.symbols.first { it.id == headInst.symbolId }
        assertEquals("Cabeca should encapsulate nested Olhos instance", 1, headDef.symbolInstances.size)
        assertEquals(eyesInstId, headDef.symbolInstances.first().id)

        // Drill down: Cena 1 -> Cabeca -> Olhos
        vm.enterSymbolEdit(headInst.id)
        assertEquals(1, vm.uiState.value.symbolEditStack.size)
        vm.enterSymbolEdit(eyesInstId)
        assertEquals(2, vm.uiState.value.symbolEditStack.size)
        assertEquals("Olhos", vm.uiState.value.symbolEditStack.last().symbolName)

        // Canonical project still exposes root scene & symbols while editing deep level
        val canonical = vm.canonicalProject()
        assertEquals(2, canonical.symbols.size)
        assertEquals(1, canonical.symbolInstances.size)

        // Breadcrumb jump directly back to Cena 1 (depth 0)
        vm.navigateSymbolBreadcrumb(0)
        assertTrue(vm.uiState.value.symbolEditStack.isEmpty())
    }

    @Test
    fun cs3PlaybackModes_andMovieClipContinuousLoopPlusTweeningRoundTrip() {
        val vm = newTestVm("PlaybackAndTween")
        vm.addFrame()
        vm.addFrame() // 3 frames: 0, 1, 2
        vm.goToFrame(0)
        vm.addStrokeToCurrentLayer(makeStroke("f0", Color.RED.toLong() and 0xFFFFFFFFL, 30f, 30f, 60f, 30f))
        vm.goToFrame(1)
        vm.addStrokeToCurrentLayer(makeStroke("f1", Color.GREEN.toLong() and 0xFFFFFFFFL, 30f, 30f, 60f, 30f))
        vm.goToFrame(2)
        vm.addStrokeToCurrentLayer(makeStroke("f2", Color.BLUE.toLong() and 0xFFFFFFFFL, 30f, 30f, 60f, 30f))

        vm.toggleTimelineFrameSelection(0, additive = true)
        vm.toggleTimelineFrameSelection(1, additive = true)
        vm.toggleTimelineFrameSelection(2, additive = true)
        vm.convertSelectionToSymbol("Ciclo3Q", SymbolBehavior.GRAPHIC)

        val proj = vm.uiState.value.project
        val def = proj.symbols.first()
        val inst = proj.symbolInstances.first()

        // Graphic LOOP with firstFrameOffset=1: at parent tick 0 -> internal index 1; tick 2 -> (1+2)%3 = 0
        val loopInst = inst.copy(playMode = SymbolPlayMode.LOOP, firstFrameOffset = 1, durationTicks = 6)
        assertEquals(1, TimelineTrackEngine.resolveSymbolInternalTickIndex(def, loopInst, 0f, 0f))
        assertEquals(0, TimelineTrackEngine.resolveSymbolInternalTickIndex(def, loopInst, 2f, 0f))

        // Graphic PLAY_ONCE: clamps at last internal frame (2)
        val onceInst = inst.copy(playMode = SymbolPlayMode.PLAY_ONCE, firstFrameOffset = 0, durationTicks = 6)
        assertEquals(2, TimelineTrackEngine.resolveSymbolInternalTickIndex(def, onceInst, 5f, 0f))

        // Graphic SINGLE_FRAME: locked on firstFrameOffset (1) regardless of parent tick
        val singleInst = inst.copy(playMode = SymbolPlayMode.SINGLE_FRAME, firstFrameOffset = 1, durationTicks = 6)
        assertEquals(1, TimelineTrackEngine.resolveSymbolInternalTickIndex(def, singleInst, 4f, 0f))

        // MOVIE_CLIP: uses continuous movieClipElapsedTicks even when parent timeline tick stays at 0
        val mcInst = inst.copy(behavior = SymbolBehavior.MOVIE_CLIP, durationTicks = 6)
        assertEquals(2, TimelineTrackEngine.resolveSymbolInternalTickIndex(def, mcInst, 0f, movieClipElapsedTicks = 5f))

        // Keyframe (F6) + Extend (F5) + Bezier Easing interpolation
        vm.selectSymbolInstance(inst.id)
        vm.goToTimelineTick(0)
        vm.updateSymbolInstanceTransform(inst.id, absoluteX = 0f, absoluteY = 0f)
        vm.goToTimelineTick(4)
        vm.insertSymbolKeyframeAtCurrentTick(inst.id, easing = CameraEasingCurve.BEZIER_SUAVE)
        vm.updateSymbolInstanceTransform(inst.id, absoluteX = 100f, absoluteY = 40f, scaleX = 2.0f, absoluteRotZ = null)
        vm.extendSelectedSymbolDuration(2) // durationTicks >= 7

        val tweenInst = vm.uiState.value.project.symbolInstances.first()
        assertTrue(tweenInst.durationTicks >= 7)
        val midEval = TimelineTrackEngine.evaluateSymbolInstanceAtTick(tweenInst, 2f)
        assertTrue("Interpolated X at midpoint should be between 0 and 100", midEval.x in 10f..90f)
        assertTrue("Interpolated scaleX should be between 1.0 and 2.0", midEval.scaleX in 1.1f..1.9f)

        // JSON serialization round-trip preserves Symbols, Keyframes, Pivot, and Behavior
        val json = FileImportExportManager.projectToJson(vm.canonicalProject())
        val restored = FileImportExportManager.projectFromJson(json)
        assertNotNull(restored)
        assertEquals(1, restored.symbols.size)
        assertEquals(1, restored.symbolInstances.size)
        assertEquals(tweenInst.keyframes.size, restored.symbolInstances.first().keyframes.size)
        assertNotEquals("", restored.symbols.first().id)
        assertFalse(restored.symbolInstances.first().keyframes.isEmpty())
    }
}
