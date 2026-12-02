package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import com.example.engine.KodanimaBitmapPool
import com.example.engine.KodanimaGraphicsEngine
import com.example.engine.KritaBrushParseResult
import com.example.engine.PreferencesStorageManager
import com.example.engine.ProjectCompressionManager
import com.example.engine.ProjectStorageManager
import com.example.engine.RustKritaBrushEngine
import com.example.engine.SelectionGeometryHelper
import com.example.engine.SplashAudioEngine
import com.example.model.AnimationProject
import com.example.model.BezierNode
import com.example.model.BrushDynamicParams
import com.example.model.DrawingStroke
import com.example.model.Frame
import com.example.model.KeyboardShortcutBinding
import com.example.model.KritaBrushEngineKind
import com.example.model.Layer
import com.example.model.ProjectResolution
import com.example.model.ShortcutAction
import com.example.model.ShortcutRegistry
import com.example.model.StrokePoint
import com.example.model.SymbolBehavior
import com.example.model.ToolType
import com.example.viewmodel.KodanimaViewModel
import android.graphics.BitmapFactory
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.robolectric.Shadows
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WorkflowFixesTest {

    @After
    fun tearDown() {
        KodanimaBitmapPool.clear()
    }

    @Test
    fun `splash audio volume is capped around 50 percent and all 5 harmonies are distinct`() {
        val sampleCount = 44100 * 2
        val waveforms = (1..5).map { variant ->
            val pcm = SplashAudioEngine.synthesizePs2ChordPcm(variant, sampleCount)
            val maxPeak = pcm.maxOf { abs(it.toInt()) }
            assertTrue("Variant $variant should be clearly audible (peak=$maxPeak)", maxPeak > 1500)
            assertTrue("Variant $variant peak $maxPeak must respect ~50% ceiling (<= 16500)", maxPeak <= 16500)
            pcm
        }

        // Verify pairwise waveform divergence across all 5 chord harmonies
        for (i in waveforms.indices) {
            for (j in i + 1 until waveforms.size) {
                var diffEnergy = 0L
                val a = waveforms[i]
                val b = waveforms[j]
                for (k in 0 until minOf(a.size, b.size) step 32) {
                    diffEnergy += abs(a[k].toInt() - b[k].toInt())
                }
                assertTrue(
                    "Variants ${i + 1} and ${j + 1} must sound distinctly different",
                    diffEnergy > 500_000L
                )
            }
        }
    }

    @Test
    fun `project compression deduplicates renamed archives and skips blank Novo Projeto shell`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val original = AnimationProject(
            id = "proj-dedup-1",
            name = "Minha Animacao",
            frames = listOf(Frame(layers = listOf(Layer(name = "Base"))))
        )
        ProjectCompressionManager.compressAndCloseProject(context, original, null)
        val renamed = original.copy(name = "Minha Animacao Editada")
        ProjectCompressionManager.compressAndCloseProject(context, renamed, null)

        val listed = ProjectCompressionManager.listAllSavedProjects(context, null)
            .filter { it.project.id == "proj-dedup-1" }
        assertEquals("Renamed project must not create duplicate entries for the same ID", 1, listed.size)
        assertEquals("Minha Animacao Editada", listed[0].project.name)

        // Blank "Novo Projeto" must NOT be persisted when closed untouched
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)
        val beforeCount = vm.uiState.value.savedProjects.size
        vm.loadNewEmptyProject("Novo Projeto", ProjectResolution.PRESETS[0], 12)
        // Force untouched blank name without auto-suffix if one doesn't exist
        val untouchedId = vm.uiState.value.project.id
        vm.closeAndSaveCurrentProject(context)
        val afterIds = ProjectCompressionManager.listAllSavedProjects(context, null).map { it.project.id }
        assertFalse("Untouched blank Novo Projeto shell must not pollute saved projects", untouchedId in afterIds)
        assertTrue(vm.uiState.value.savedProjects.size <= beforeCount + 1)

        // Clean up test file
        ProjectCompressionManager.deleteProjectEntirely(context, "proj-dedup-1", null)
        ProjectStorageManager.deleteProject(context, "proj-dedup-1")
    }

    @Test
    fun `loadNewEmptyProject ensures unique names and duplicateProject creates single copy`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)

        vm.loadNewEmptyProject("Cena Unica", ProjectResolution.PRESETS[0], 12)
        val firstProj = vm.uiState.value.project.copy(
            frames = listOf(
                Frame(
                    layers = listOf(
                        Layer(
                            strokes = listOf(
                                DrawingStroke(
                                    tool = ToolType.PEN,
                                    points = listOf(StrokePoint(10f, 10f), StrokePoint(40f, 40f))
                                )
                            )
                        )
                    )
                )
            )
        )
        vm.openProject(firstProj)
        vm.closeAndSaveCurrentProject(context)

        // Creating another project with same desired name auto-suffixes to avoid duplicate name
        vm.loadNewEmptyProject("Cena Unica", ProjectResolution.PRESETS[0], 12)
        assertEquals("Cena Unica (2)", vm.uiState.value.project.name)

        // Duplicating creates exactly one distinct copy
        val countBeforeDup = vm.uiState.value.savedProjects.size
        vm.duplicateProject(context, firstProj.id)
        val matches = vm.uiState.value.savedProjects.filter { it.name.startsWith("Cena Unica") }
        assertEquals(countBeforeDup + 1, vm.uiState.value.savedProjects.size)
        assertEquals(2, matches.size)
        assertNotEquals(matches[0].id, matches[1].id)

        matches.forEach {
            ProjectCompressionManager.deleteProjectEntirely(context, it.id, null)
            ProjectStorageManager.deleteProject(context, it.id)
        }
    }

    @Test
    fun `keyboard shortcuts persist save and reset to factory defaults`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)

        val customized = ShortcutRegistry.defaultMap().toMutableMap()
        customized[ShortcutAction.TOOL_BEZIER_PEN] = KeyboardShortcutBinding(
            action = ShortcutAction.TOOL_BEZIER_PEN,
            keyCode = KeyEvent.KEYCODE_K,
            ctrl = true,
            shift = false
        )
        vm.updateKeyboardShortcuts(customized)

        val reloadedPrefs = PreferencesStorageManager.loadPreferences(context)
        val savedBinding = reloadedPrefs.keyboardShortcuts[ShortcutAction.TOOL_BEZIER_PEN]!!
        assertEquals(KeyEvent.KEYCODE_K, savedBinding.keyCode)
        assertTrue(savedBinding.ctrl)

        val restored = vm.resetKeyboardShortcutsToFactory()
        assertEquals(KeyEvent.KEYCODE_V, restored[ShortcutAction.TOOL_BEZIER_PEN]!!.keyCode)
        assertFalse(restored[ShortcutAction.TOOL_BEZIER_PEN]!!.ctrl)

        val reloadedAfterReset = PreferencesStorageManager.loadPreferences(context)
        assertEquals(
            KeyEvent.KEYCODE_V,
            reloadedAfterReset.keyboardShortcuts[ShortcutAction.TOOL_BEZIER_PEN]!!.keyCode
        )
    }

    @Test
    fun `bezier pen confirms curve on Enter key in PC mode`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)
        vm.loadNewEmptyProject("Teste Bezier", ProjectResolution.PRESETS[0], 12)
        vm.selectTool(ToolType.BEZIER_PEN)
        vm.setBezierNodes(
            listOf(
                BezierNode(anchorX = 20f, anchorY = 30f, handleOutX = 50f, handleOutY = 10f),
                BezierNode(anchorX = 140f, anchorY = 80f, handleInX = 110f, handleInY = 100f)
            )
        )
        assertEquals(2, vm.uiState.value.bezierNodes.size)

        val handled = vm.handlePhysicalKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER), context)
        assertTrue("Enter key must be handled when Bezier curve has >= 2 nodes", handled)
        assertTrue("Bezier nodes must clear after confirmation", vm.uiState.value.bezierNodes.isEmpty())

        val layer = vm.uiState.value.project.frames[0].layers[vm.uiState.value.activeLayerIndex]
        assertTrue(
            "Confirmed Bezier curve must commit a DrawingStroke with ToolType.BEZIER_PEN",
            layer.strokes.any { it.tool == ToolType.BEZIER_PEN && it.points.size >= 10 }
        )
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `magic wand extracts ordered single square perimeter and splits strokes without leaving duplicates`() {
        // 1. Verify ordered square perimeter extraction
        val bmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        val canvas = Canvas(bmp)
        val paint = android.graphics.Paint().apply { color = Color.RED }
        canvas.drawRect(30f, 30f, 80f, 80f, paint)

        val wand = KodanimaGraphicsEngine.createMagicWandRegion(bmp, 55, 55, tolerance = 16)
        bmp.recycle()

        assertTrue("Magic wand boundary must contain >= 4 perimeter points", wand.boundary.size >= 4)
        assertEquals(30f, wand.minX, 1.5f)
        assertEquals(30f, wand.minY, 1.5f)
        assertEquals(79f, wand.maxX, 1.5f)
        assertEquals(79f, wand.maxY, 1.5f)
        // Perimeter steps around a pure rectangle must be orthogonal (no crisscrossing diagonals)
        for (i in 0 until wand.boundary.size - 1) {
            val a = wand.boundary[i]
            val b = wand.boundary[i + 1]
            val isAxisAligned = abs(a.x - b.x) < 0.01f || abs(a.y - b.y) < 0.01f
            assertTrue("Square perimeter segment $a -> $b must be cleanly ordered", isAxisAligned)
        }

        // 2. Verify stroke splitting + move/delete only affects inside portion
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)
        vm.loadNewEmptyProject("Teste Selecao", ProjectResolution.PRESETS[0], 12)
        val crossingStroke = DrawingStroke(
            id = "cross-1",
            tool = ToolType.PEN,
            color = 0xFFFF0000L,
            brushSize = 6f,
            points = listOf(StrokePoint(0f, 50f), StrokePoint(200f, 50f))
        )
        vm.addStrokeToCurrentLayer(crossingStroke)

        val box = listOf(
            StrokePoint(50f, 20f),
            StrokePoint(150f, 20f),
            StrokePoint(150f, 80f),
            StrokePoint(50f, 80f)
        )
        vm.setLassoSelection(box)
        val sel = vm.uiState.value.activeSelection
        assertTrue(sel.isActive)
        assertTrue("Original crossing stroke ID must be hidden from Layer 1", "cross-1" in sel.hiddenSourceStrokeIds)
        assertTrue("Captured inside segment must exist", sel.capturedStrokes.isNotEmpty())
        assertEquals("Two outside segments [0..50] and [150..200] must stay stationary", 2, sel.outsideReplacementStrokes.size)

        vm.updateSelectionOffset(0f, 40f)
        vm.applySelectionTransform()

        val layerIdx = vm.uiState.value.activeLayerIndex
        val finalStrokes = vm.uiState.value.project.frames[0].layers[layerIdx].strokes
        assertFalse("Original unsplit stroke must not remain underneath as a duplicate", finalStrokes.any { it.id == "cross-1" })
        assertTrue("Outside segments stay at y=50", finalStrokes.any { st -> st.points.all { abs(it.y - 50f) < 0.5f } })
        assertTrue("Inside segment moved to y=90", finalStrokes.any { st -> st.points.all { abs(it.y - 90f) < 0.5f } })
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `selection clipPolygon strictly blocks painting and bucket fill outside selection boundary`() {
        val clipSquare = listOf(
            StrokePoint(40f, 40f),
            StrokePoint(80f, 40f),
            StrokePoint(80f, 80f),
            StrokePoint(40f, 80f)
        )

        // 1. Stroke drawing clipped to clipSquare
        val bmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        val canvas = Canvas(bmp)
        val clippedStroke = DrawingStroke(
            tool = ToolType.PEN,
            color = 0xFF0000FFL,
            brushSize = 12f,
            opacity = 1.0f,
            points = listOf(StrokePoint(10f, 60f), StrokePoint(110f, 60f)),
            clipPolygon = clipSquare
        )
        KodanimaGraphicsEngine.drawStrokeToCanvas(clippedStroke, canvas)

        assertEquals("Outside-left pixel (20,60) must stay WHITE", Color.WHITE, bmp.getPixel(20, 60))
        assertEquals("Outside-right pixel (100,60) must stay WHITE", Color.WHITE, bmp.getPixel(100, 60))
        assertNotEquals("Inside-center pixel (60,60) must be painted", Color.WHITE, bmp.getPixel(60, 60))

        // 2. Flood fill confined inside selectionPoly
        val fillBmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        fillBmp.eraseColor(Color.WHITE)
        val spans = KodanimaGraphicsEngine.createFloodFillSpans(
            bitmap = fillBmp,
            startX = 60,
            startY = 60,
            tolerance = 20,
            selectionPoly = clipSquare
        )
        assertTrue("Flood fill inside selection must emit spans", spans.isNotEmpty())
        assertTrue(
            "Every flood fill span coordinate must lie inside clipSquare [40..80]",
            spans.all { it.x in 39.9f..80.1f && it.y in 39.9f..80.1f }
        )

        // Flood fill attempt outside selection must return empty
        val blockedSpans = KodanimaGraphicsEngine.createFloodFillSpans(
            bitmap = fillBmp,
            startX = 10,
            startY = 10,
            tolerance = 20,
            selectionPoly = clipSquare
        )
        assertTrue("Flood fill started outside selection must produce no spans", blockedSpans.isEmpty())

        bmp.recycle()
        fillBmp.recycle()
    }

    @Test
    fun `lasso deleteSelection and KEYCODE_DEL only affect active cel and never corrupt adjacent frames`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)
        vm.loadNewEmptyProject("Teste Isolamento", ProjectResolution.PRESETS[0], 12)
        vm.addFrame()
        vm.addFrame() // 3 frames: 0, 1, 2

        val s0 = DrawingStroke(id = "f0-stroke", tool = ToolType.PEN, color = 0xFFFF0000L, brushSize = 6f, points = listOf(StrokePoint(40f, 40f), StrokePoint(80f, 80f)))
        val s1 = DrawingStroke(id = "f1-stroke", tool = ToolType.PEN, color = 0xFF00FF00L, brushSize = 6f, points = listOf(StrokePoint(40f, 40f), StrokePoint(80f, 80f)))
        val s2 = DrawingStroke(id = "f2-stroke", tool = ToolType.PEN, color = 0xFF0000FFL, brushSize = 6f, points = listOf(StrokePoint(40f, 40f), StrokePoint(80f, 80f)))

        vm.goToFrame(0)
        vm.addStrokeToCurrentLayer(s0)
        vm.goToFrame(1)
        vm.addStrokeToCurrentLayer(s1)
        vm.goToFrame(2)
        vm.addStrokeToCurrentLayer(s2)

        // Select and delete on frame 1 via KEYCODE_DEL
        vm.goToFrame(1)
        vm.setLassoSelection(
            listOf(
                StrokePoint(20f, 20f),
                StrokePoint(100f, 20f),
                StrokePoint(100f, 100f),
                StrokePoint(20f, 100f)
            )
        )
        assertTrue(vm.uiState.value.activeSelection.isActive)
        val handled = vm.handlePhysicalKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL), context)
        assertTrue("KEYCODE_DEL with active selection must delete selection", handled)

        val frames = vm.uiState.value.project.frames
        assertEquals(3, frames.size)
        assertEquals("Frame 0 stroke must remain intact", listOf("f0-stroke"), frames[0].layers[0].strokes.map { it.id })
        assertTrue("Frame 1 stroke must be deleted", frames[1].layers[0].strokes.isEmpty())
        assertEquals("Frame 2 stroke must remain intact", listOf("f2-stroke"), frames[2].layers[0].strokes.map { it.id })

        // Switching frame clears any active selection
        vm.goToFrame(0)
        vm.setLassoSelection(
            listOf(
                StrokePoint(20f, 20f),
                StrokePoint(100f, 20f),
                StrokePoint(100f, 100f),
                StrokePoint(20f, 100f)
            )
        )
        assertTrue(vm.uiState.value.activeSelection.isActive)
        vm.goToFrame(2)
        assertFalse("Switching frames must clear activeSelection", vm.uiState.value.activeSelection.isActive)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `magic wand isolates active layer and ignores onion skin and sibling layers`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)
        vm.loadNewEmptyProject("Teste Varinha", ProjectResolution(200, 200, "200x200"), 12)
        vm.addFrame()
        vm.goToFrame(0)
        // Onion skin stroke on frame 0
        vm.addStrokeToCurrentLayer(
            DrawingStroke(
                id = "onion-0",
                tool = ToolType.PEN,
                color = 0xFFFF0000L,
                brushSize = 18f,
                points = listOf(StrokePoint(30f, 100f), StrokePoint(170f, 100f))
            )
        )
        vm.goToFrame(1)
        if (!vm.uiState.value.onionSkinEnabled) vm.toggleOnionSkin()
        // Layer 0 stroke on frame 1 (crosses center)
        vm.addStrokeToCurrentLayer(
            DrawingStroke(
                id = "layer0-s",
                tool = ToolType.PEN,
                color = 0xFF000000L,
                brushSize = 16f,
                points = listOf(StrokePoint(100f, 20f), StrokePoint(100f, 180f))
            )
        )
        // Layer 1 empty at first, draw small closed square in corner (20..60, 20..60)
        vm.addLayer()
        vm.setActiveLayer(1)
        vm.addStrokeToCurrentLayer(
            DrawingStroke(
                id = "layer1-box",
                tool = ToolType.PEN,
                color = 0xFF00AA00L,
                brushSize = 6f,
                points = listOf(
                    StrokePoint(20f, 20f),
                    StrokePoint(60f, 20f),
                    StrokePoint(60f, 60f),
                    StrokePoint(20f, 60f),
                    StrokePoint(20f, 20f)
                )
            )
        )

        // Click inside the square at (40, 40): because Layer 1 only has the 20..60 square,
        // the wand should select just the interior of the square and never split/capture layer0 or onion skin
        vm.performMagicWand(40f, 40f)
        val deadline = System.currentTimeMillis() + 3000L
        while (!vm.uiState.value.activeSelection.isActive && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val sel = vm.uiState.value.activeSelection
        assertTrue("Magic wand should activate selection inside Layer 1 square", sel.isActive)
        assertTrue("Magic wand maxX should stay bounded inside Layer 1 square (<= 68f), got ${sel.maxX}", sel.maxX <= 68f)
        assertTrue("Magic wand maxY should stay bounded inside Layer 1 square (<= 68f), got ${sel.maxY}", sel.maxY <= 68f)
        assertFalse("Layer 0 stroke must never be captured", "layer0-s" in sel.hiddenSourceStrokeIds)
        assertFalse("Onion skin stroke must never be captured", "onion-0" in sel.hiddenSourceStrokeIds)
    }

    @Test
    fun `eraser size and pencil brush size are configured independently`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)
        vm.loadNewEmptyProject("Teste Borracha", ProjectResolution.PRESETS[0], 12)

        vm.setBrushSize(14f)
        vm.setEraserSize(52f)
        assertEquals(14f, vm.uiState.value.brushSize, 0.01f)
        assertEquals(52f, vm.uiState.value.eraserSize, 0.01f)

        vm.selectTool(ToolType.ERASER)
        vm.setEraserSize(76f)
        assertEquals("Changing eraser size must not alter pencil brushSize", 14f, vm.uiState.value.brushSize, 0.01f)
        assertEquals(76f, vm.uiState.value.eraserSize, 0.01f)

        vm.selectTool(ToolType.PEN)
        vm.setBrushSize(9f)
        assertEquals(9f, vm.uiState.value.brushSize, 0.01f)
        assertEquals("Changing pencil brushSize must not alter eraserSize", 76f, vm.uiState.value.eraserSize, 0.01f)
    }

    @Test
    fun `convertSelectionToSymbol cuts converted frames out of Layer 1 instead of copying`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)
        vm.loadNewEmptyProject("Teste Corte Simbolo", ProjectResolution.PRESETS[0], 12)
        vm.addFrame()
        vm.addFrame() // 3 frames: 0, 1, 2

        listOf("s0", "s1", "s2").forEachIndexed { idx, id ->
            vm.goToFrame(idx)
            vm.addStrokeToCurrentLayer(
                DrawingStroke(id = id, tool = ToolType.PEN, color = 0xFFFF0000L, brushSize = 8f, points = listOf(StrokePoint(30f, 30f), StrokePoint(70f, 70f)))
            )
            vm.toggleTimelineFrameSelection(idx, additive = true)
        }

        vm.convertSelectionToSymbol(name = "MeuClip", behavior = SymbolBehavior.MOVIE_CLIP)

        val state = vm.uiState.value
        assertEquals(1, state.project.symbols.size)
        assertEquals(3, state.project.symbols.first().internalFrames.size)
        // All 3 frames were cut out of Layer 1 -> only 1 clean empty host frame remains on the parent timeline
        assertEquals("Layer 1 frames must be cut into Symbol leaving 1 clean host frame", 1, state.project.frames.size)
        assertTrue(
            "Remaining host frame must have no duplicate strokes left behind",
            state.project.frames[0].layers.all { it.strokes.isEmpty() }
        )
    }

    @Test
    fun `placeSymbolInstanceFromLibrary supports placing on current symbol track or creating new symbol track`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)
        vm.loadNewEmptyProject("Teste Camadas Simbolo", ProjectResolution.PRESETS[0], 12)

        vm.addStrokeToCurrentLayer(
            DrawingStroke(id = "base", tool = ToolType.PEN, color = 0xFF123456L, brushSize = 6f, points = listOf(StrokePoint(20f, 20f), StrokePoint(50f, 50f)))
        )
        vm.toggleTimelineFrameSelection(0, additive = true)
        vm.convertSelectionToSymbol("Estrela", SymbolBehavior.GRAPHIC)

        val symId = vm.uiState.value.project.symbols.first().id
        assertEquals(1, vm.uiState.value.project.symbolInstances.size)
        assertEquals(0, vm.uiState.value.project.symbolInstances[0].layerIndex)

        // Place another instance onto CURRENT symbol track (0) at tick 4
        vm.selectSymbolTrackIndex(0)
        vm.placeSymbolInstanceFromLibrary(symId, startTick = 4, createNewSymbolLayer = false)
        assertEquals(2, vm.uiState.value.project.symbolInstances.size)
        assertEquals(0, vm.uiState.value.project.symbolInstances[1].layerIndex)
        assertEquals(4, vm.uiState.value.project.symbolInstances[1].startTick)

        // Place another instance onto NEW symbol track (1)
        vm.placeSymbolInstanceFromLibrary(symId, startTick = 0, createNewSymbolLayer = true)
        assertEquals(3, vm.uiState.value.project.symbolInstances.size)
        assertEquals(1, vm.uiState.value.project.symbolInstances[2].layerIndex)
        assertEquals(1, vm.uiState.value.activeSymbolTrackIndex)
        assertTrue(vm.uiState.value.isSymbolTransformMode)
    }

    @Test
    fun `convertSelectionToSymbol cuts subset frames and preserves trailing frame tick anchor`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)
        vm.loadNewEmptyProject("Teste Corte Parcial", ProjectResolution.PRESETS[0], 12)
        vm.addFrame()
        vm.addFrame()
        vm.addFrame() // 4 frames: 0, 1, 2, 3

        listOf("f0", "f1", "f2", "f3").forEachIndexed { idx, id ->
            vm.goToFrame(idx)
            vm.addStrokeToCurrentLayer(
                DrawingStroke(id = id, tool = ToolType.PEN, color = 0xFF0000FFL, brushSize = 6f, points = listOf(StrokePoint(20f, 20f), StrokePoint(40f, 40f)))
            )
        }
        vm.toggleTimelineFrameSelection(1, additive = false)
        vm.toggleTimelineFrameSelection(2, additive = true)
        vm.convertSelectionToSymbol(name = "MiddleClip", behavior = SymbolBehavior.MOVIE_CLIP)

        val state = vm.uiState.value
        assertEquals(1, state.project.symbols.size)
        assertEquals(2, state.project.symbols.first().internalFrames.size)
        assertEquals(1, state.project.symbolInstances.first().startTick)
        assertEquals(2, state.project.symbolInstances.first().durationTicks)
        assertEquals("Only frames 0 and 3 should remain on parent timeline", 2, state.project.frames.size)
        assertEquals("f0", state.project.frames[0].layers[0].strokes.first().id)
        assertEquals("f3", state.project.frames[1].layers[0].strokes.first().id)
        assertEquals("Trailing frame must preserve its original tick 3", 3, state.project.frames[1].layers[0].celStartTick)
    }

    @Test
    fun `gbr bpp 2 and 3 and abr v1 sampled brushes parse without distortion`() {
        // 1) GBR bpp=2 (16-bit grayscale 8x8)
        val hdrSize = 32
        val gbr2 = ByteArray(hdrSize + 8 * 8 * 2)
        ByteBuffer.wrap(gbr2).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(0, hdrSize)
            putInt(4, 2)
            putInt(8, 8)
            putInt(12, 8)
            putInt(16, 2)
            putInt(24, 15)
        }
        "GIMP".toByteArray(Charsets.US_ASCII).copyInto(gbr2, 20)
        "Gbr16".toByteArray(Charsets.US_ASCII).copyInto(gbr2, 28)
        // center pixel high alpha = 0xFF00
        val centerOff2 = hdrSize + (4 * 8 + 4) * 2
        gbr2[centerOff2] = 0xFF.toByte()
        gbr2[centerOff2 + 1] = 0x00.toByte()

        val parsedGbr2 = RustKritaBrushEngine.parseGbrBytes(gbr2, "mask16.gbr", 1001)
        assertTrue("GBR bpp=2 must parse successfully", parsedGbr2 != null)
        assertTrue("GBR bpp=2 must produce tipStampBase64", !parsedGbr2?.dynamicParams?.tipStampBase64.isNullOrBlank())

        // 2) ABR v1 sampled brush (raw 6x6)
        val abrOut = ByteArrayOutputStream()
        abrOut.write(byteArrayOf(0x00, 0x01, 0x00, 0x01)) // v1, count=1
        // type = 2 (sampled), block size = 4 + 2 + 19 + 36 = 61
        val blockSize = 61
        abrOut.write(byteArrayOf(0x00, 0x02))
        abrOut.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(blockSize).array())
        abrOut.write(ByteArray(4)) // misc
        abrOut.write(byteArrayOf(0x00, 0x19)) // spacing 25%
        abrOut.write(ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN).putInt(0).putInt(0).putInt(6).putInt(6).array()) // rect 6x6
        abrOut.write(byteArrayOf(0x00, 0x08)) // depth = 8
        abrOut.write(0) // compression = raw
        val mask = ByteArray(36) { idx -> if (idx in listOf(14, 15, 20, 21)) 0xE0.toByte() else 0x00 }
        abrOut.write(mask)

        val abrList = RustKritaBrushEngine.parseAbrBytes(abrOut.toByteArray(), "ink_set.abr", 1010)
        assertEquals("ABR v1 must yield 1 sampled brush", 1, abrList.size)
        assertTrue(!abrList[0].dynamicParams.tipStampBase64.isNullOrBlank())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `kpp iTXt XML parses brush_definition CDATA and PNG alpha tip preserves opaque white center`() {
        // Build an 8x8 white-on-transparent PNG brush tip with alpha=255 at center
        val srcBmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val inside = x in 2..5 && y in 2..5
                srcBmp.setPixel(x, y, if (inside) Color.argb(255, 255, 255, 255) else Color.argb(0, 0, 0, 0))
            }
        }
        val pngBaos = ByteArrayOutputStream()
        srcBmp.compress(Bitmap.CompressFormat.PNG, 100, pngBaos)
        srcBmp.recycle()
        val pngBytes = pngBaos.toByteArray()

        // 1) Pure PNG tip must NOT invert white center into transparent hole
        val tipPreset = RustKritaBrushEngine.parsePngTipPresetBytes(pngBytes, "soft_circle.png", 1005)
        assertTrue(tipPreset != null)
        val decodedTip = Base64.decode(tipPreset!!.dynamicParams.tipStampBase64!!, Base64.DEFAULT)
        val decodedBmp = BitmapFactory.decodeByteArray(decodedTip, 0, decodedTip.size)
        val centerAlpha = Color.alpha(decodedBmp.getPixel(decodedBmp.width / 2, decodedBmp.height / 2))
        decodedBmp.recycle()
        assertTrue("Opaque white center inside transparent PNG tip must stay opaque (alpha=$centerAlpha)", centerAlpha > 200)

        // 2) Inject Krita iTXt chunk into PNG bytes to build a valid `.kpp` and verify CDATA brush_definition parsing
        val presetXml = """<Preset name="Krita ITXtBrush" paintopid="paintbrush"><param name="opacityValue" value="0.40"/><param name="flowValue" value="0.25"/><param name="brush_definition"><![CDATA[<Brush type="auto_brush" spacing="0.18"><MaskGenerator diameter="32" ratio="0.6" spikes="2" softness="0.5"/></Brush>]]></param></Preset>"""
        val kwBytes = "preset".toByteArray(Charsets.ISO_8859_1)
        val xmlBytes = presetXml.toByteArray(Charsets.UTF_8)
        val payload = ByteArrayOutputStream().apply {
            write(kwBytes)
            write(0) // nul after keyword
            write(0) // compression flag = 0
            write(0) // compression method = 0
            write(0) // empty language tag nul
            write(0) // empty translated keyword nul
            write(xmlBytes)
        }.toByteArray()
        val itxtChunk = ByteArrayOutputStream().apply {
            write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(payload.size).array())
            write("iTXt".toByteArray(Charsets.US_ASCII))
            write(payload)
            write(ByteArray(4)) // dummy CRC (ignored by chunk scanner)
        }.toByteArray()
        // Insert before IEND (last 12 bytes of PNG)
        val kppBytes = pngBytes.copyOfRange(0, pngBytes.size - 12) + itxtChunk + pngBytes.copyOfRange(pngBytes.size - 12, pngBytes.size)
        val kppRes = RustKritaBrushEngine.parsePackageResult(kppBytes, "my_brush.kpp", 1020)
        assertTrue("KPP with iTXt XML must succeed", kppRes is KritaBrushParseResult.Success)
        val kppPreset = (kppRes as KritaBrushParseResult.Success).presets.first()
        assertEquals("Krita ITXtBrush", kppPreset.namePt)
        assertEquals(32f, kppPreset.defaultSize, 0.01f)
        assertEquals(0.40f, kppPreset.defaultOpacity, 0.01f)
        assertEquals(0.25f, kppPreset.dynamicParams.flow, 0.01f)
        assertEquals(0.6f, kppPreset.dynamicParams.aspectRatio, 0.01f)

        // 3) `.kpp` WITHOUT XML chunk must NOT fall back to turning preview thumbnail into a tip
        val badKppRes = RustKritaBrushEngine.parsePackageResult(pngBytes, "broken_preview.kpp", 1030)
        assertTrue("KPP without XML must return Error instead of thumbnail fallback", badKppRes is KritaBrushParseResult.Error)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `overlapping semi-transparent brush stroke honors stroke opacity ceiling instead of saturating`() {
        val bmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val dyn = BrushDynamicParams(
            engineKind = KritaBrushEngineKind.PIXEL_ROUND_SIZE,
            spacing = 0.08f,
            hardness = 0.9f,
            flow = 0.25f,
            opacityScale = 0.5f,
            shapeKind = "circle"
        )
        // Heavy overlapping stroke: 15 points over the exact same spot with stroke opacity 0.6 * opacityScale 0.5 = 0.30 ceiling (~76/255)
        val pts = (0 until 15).map { idx -> StrokePoint(30f + idx * 2f, 60f, 1.0f) }
        val stroke = DrawingStroke(
            id = "semi-op",
            tool = ToolType.BRUSH,
            color = 0xFFFF0000L,
            brushSize = 24f,
            opacity = 0.6f,
            points = pts,
            customBrushParams = dyn.toCompactJson()
        )
        KodanimaGraphicsEngine.drawStrokeToCanvas(stroke, canvas, alphaMultiplier = 1.0f, colorFilterOverride = null, densityMultiplier = 1.0f)

        var maxAlpha = 0
        for (x in 30..58) {
            val a = Color.alpha(bmp.getPixel(x, 60))
            if (a > maxAlpha) maxAlpha = a
        }
        bmp.recycle()
        assertTrue("Stroke must be visible (maxAlpha=$maxAlpha)", maxAlpha >= 40)
        assertTrue("Overlapping stroke must respect total opacity ceiling (~76/255), got maxAlpha=$maxAlpha", maxAlpha <= 92)
    }

    @Test
    fun `rust power profile switches between Eco Normal Turbo and shuts down idle LAN sockets`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(ctx)

        vm.setRustPowerProfile(com.example.model.RustPowerProfile.ECO)
        assertEquals(com.example.model.RustPowerProfile.ECO, vm.uiState.value.preferences.rustPowerProfile)
        assertTrue("Eco profile should enable lowPowerMode", vm.uiState.value.preferences.lowPowerMode)

        val ecoJson = org.json.JSONObject(vm.uiState.value.rustOrchestratorStatusJson)
        assertEquals("ECO", ecoJson.optString("power_profile"))
        assertEquals(60, ecoJson.optInt("fps_cap"))
        assertTrue(ecoJson.optBoolean("strict_dirty_rects"))

        vm.setRustModuleEnabled("lan_server", false)
        assertFalse("Disabling lan_server must disable multiplayer", vm.uiState.value.preferences.isMultiplayerEnabled)
        val lanOffJson = org.json.JSONObject(vm.uiState.value.rustOrchestratorStatusJson)
        assertEquals(0, lanOffJson.optInt("lan_active_threads"))
        assertEquals(0, lanOffJson.optInt("lan_active_sockets"))

        vm.setRustPowerProfile(com.example.model.RustPowerProfile.TURBO)
        val reloaded = PreferencesStorageManager.loadPreferences(ctx)
        assertEquals(com.example.model.RustPowerProfile.TURBO, reloaded.rustPowerProfile)
        assertFalse(reloaded.lowPowerMode)

        val beforePenUp = com.example.engine.NativeRustBridge.getFallbackPenUpCountForTest()
        vm.notifyStylusPenUp()
        assertTrue(com.example.engine.NativeRustBridge.getFallbackPenUpCountForTest() > beforePenUp)
    }

    @Test
    fun `color wheel Aplicar button commits active color to ViewModel NativeRustBridge and returns to palette tray`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(ctx)

        vm.openColorWheelFromPaletteTray()
        assertEquals(com.example.viewmodel.EditorDialog.COLOR_PICKER, vm.uiState.value.activeDialog)
        assertTrue(vm.uiState.value.pendingReturnToPaletteTray)

        val appliedColor = 0xFFFF4081L
        vm.applyColorFromColorWheel(appliedColor)

        assertEquals(appliedColor, vm.uiState.value.currentColor)
        assertEquals(appliedColor, vm.uiState.value.recentColors.first())
        assertEquals(appliedColor, com.example.engine.NativeRustBridge.getActiveColor())
        assertEquals(com.example.viewmodel.EditorDialog.NONE, vm.uiState.value.activeDialog)
        assertTrue("Should return cleanly to palette tray after Aplicar", vm.uiState.value.isPaletteTrayOpen)
        assertFalse(vm.uiState.value.pendingReturnToPaletteTray)
        assertEquals(appliedColor, vm.uiState.value.preferences.colorPalette.swatches[0])
    }

    @Test
    fun `i18n auto-detects OS locale for 12 languages with en fallback and switches without restart`() {
        assertEquals("pt", com.example.model.I18nManager.detectSystemLanguageCode(java.util.Locale.forLanguageTag("pt-BR")))
        assertEquals("en", com.example.model.I18nManager.detectSystemLanguageCode(java.util.Locale.forLanguageTag("en-US")))
        assertEquals("es", com.example.model.I18nManager.detectSystemLanguageCode(java.util.Locale.forLanguageTag("es-MX")))
        assertEquals("ja", com.example.model.I18nManager.detectSystemLanguageCode(java.util.Locale.forLanguageTag("ja-JP")))
        assertEquals("ko", com.example.model.I18nManager.detectSystemLanguageCode(java.util.Locale.forLanguageTag("ko-KR")))
        assertEquals("zh", com.example.model.I18nManager.detectSystemLanguageCode(java.util.Locale.forLanguageTag("zh-CN")))
        assertEquals("en", com.example.model.I18nManager.detectSystemLanguageCode(java.util.Locale.forLanguageTag("zz-ZZ")))

        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(ctx)
        vm.setAppLanguage("ja")
        assertEquals("ja", vm.uiState.value.preferences.appLanguage)
        assertEquals("適用", com.example.model.I18nManager.stringsFor(vm.uiState.value.preferences.appLanguage).apply)
        vm.setAppLanguage("pt")
        assertEquals("Aplicar", com.example.model.I18nManager.stringsFor(vm.uiState.value.preferences.appLanguage).apply)
    }

    @Test
    fun `bundle parser excludes previews and thumbnails directories from brush tips and defaults dual blend to mask`() {
        val baos = ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(baos).use { zos ->
            // Fake 3-stroke preview strip PNG inside previews/ must NEVER become a brush preset/tip
            zos.putNextEntry(java.util.zip.ZipEntry("previews/three_strokes_preview.png"))
            zos.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
            zos.closeEntry()

            val xml = """<Preset name="DualMaskInk" paintopid="paintbrush"><param name="brush_definition"><![CDATA[<Brush type="auto_brush" spacing="0.14"><MaskGenerator diameter="24"/></Brush>]]></param></Preset>"""
            zos.putNextEntry(java.util.zip.ZipEntry("paintoppresets/dual_mask.xml"))
            zos.write(xml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        val parsed = RustKritaBrushEngine.parseBundleBytes(baos.toByteArray(), 1200)
        assertEquals("Bundle must yield only the real preset and skip previews/ strip", 1, parsed.size)
        assertEquals("DualMaskInk", parsed[0].namePt)
        assertEquals("mask", parsed[0].dynamicParams.dualShapeBlendMode)
    }
}
