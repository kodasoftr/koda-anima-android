package com.example

import com.example.engine.ContinuousCanvasEngine
import com.example.engine.MangaLayerCompositor
import com.example.engine.MangaPanelEngine
import com.example.engine.NativeRustBridge
import com.example.model.DrawingStroke
import com.example.model.KomaDrawTool
import com.example.model.MangaLayerExtras
import com.example.model.StrokePoint
import com.example.model.ToolType
import com.example.model.VectorPanelFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ContinuousEngineAndMangaUpgradesTest {

    private fun resolveRepoFile(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("../$relativePath"))
        return candidates.firstOrNull { it.exists() } ?: File(relativePath)
    }

    @Test
    fun rustContinuousCanvas_hasZeroPanicsAndJniCatchExports() {
        val rustSrcDir = resolveRepoFile("rust-core/src")
        assertTrue("rust-core/src should exist", rustSrcDir.isDirectory)

        val rsFiles = rustSrcDir.listFiles { f -> f.isFile && f.extension == "rs" }.orEmpty()
        assertTrue("Expected continuous_canvas.rs in rust-core/src", rsFiles.any { it.name == "continuous_canvas.rs" })

        val forbiddenRegex = Regex("""\.(unwrap|expect)\(|panic!|unreachable!|todo!|unimplemented!""")
        rsFiles.forEach { file ->
            val content = file.readText()
            assertFalse("Zero-panic violation in ${file.name}", forbiddenRegex.containsMatchIn(content))
        }

        val jniBridge = File(rustSrcDir, "jni_bridge.rs").readText()
        listOf(
            "nativeConfigureContinuousCanvasJson",
            "nativeSelectContinuousMipLevel",
            "nativeCommitStrokeDirtyRectArgb"
        ).forEach { exportName ->
            assertTrue("Missing JNI export $exportName", jniBridge.contains(exportName))
        }
        assertTrue("JNI bridge must wrap exports with jni_catch or catch_unwind",
            jniBridge.contains("jni_catch(") || jniBridge.contains("catch_unwind("))
    }

    @Test
    fun canvasView_eliminatesChunkTileEngineAndUsesContinuousEngine() {
        val canvasView = resolveRepoFile("app/src/main/java/com/example/ui/components/CanvasView.kt").readText()
        assertFalse("CanvasView must not reference legacy CanvasTileEngine", canvasView.contains("CanvasTileEngine"))
        assertTrue("CanvasView must use ContinuousCanvasEngine", canvasView.contains("ContinuousCanvasEngine"))
        assertEquals(0.05f, ContinuousCanvasEngine.MIN_ZOOM_2D, 0.0001f)
        assertEquals(50.0f, ContinuousCanvasEngine.MAX_ZOOM_2D, 0.0001f)
    }

    @Test
    fun nativeRustBridge_continuousCanvasConfigMipAndDirtyRectCommit() {
        val cfgLow = NativeRustBridge.configureContinuousCanvasJson(requestedZoom = 0.01f)
        assertTrue("Low zoom should clamp to 0.05", cfgLow.contains("\"zoom_clamped\":0.05"))
        assertTrue("Should disable chunks", cfgLow.contains("\"uses_chunks\":false"))
        assertTrue("Should use GL_LINEAR_MIPMAP_LINEAR (9987)", cfgLow.contains("\"gl_min_filter\":9987"))

        val cfgHigh = NativeRustBridge.configureContinuousCanvasJson(requestedZoom = 999f)
        assertTrue("High zoom should clamp to 50.0", cfgHigh.contains("\"zoom_clamped\":50.0"))

        assertEquals(0, NativeRustBridge.selectContinuousMipLevel(1.0f, 6))
        assertEquals(0, NativeRustBridge.selectContinuousMipLevel(8.0f, 6))
        assertEquals(1, NativeRustBridge.selectContinuousMipLevel(0.5f, 6))
        assertEquals(2, NativeRustBridge.selectContinuousMipLevel(0.25f, 6))
        assertEquals(4, NativeRustBridge.selectContinuousMipLevel(0.05f, 6))

        // Verify atomic dirty-rect blit only modifies pixels inside the dirty rectangle
        val dst = IntArray(8 * 8) { 0xFF112233.toInt() }
        val patch = IntArray(2 * 2) { 0xFFFF0000.toInt() }
        val dirty = NativeRustBridge.commitStrokeDirtyRectArgb(
            layerDstArgb = dst,
            dstW = 8,
            dstH = 8,
            patchArgb = patch,
            patchX = 3,
            patchY = 4,
            patchW = 2,
            patchH = 2,
            opacity = 1.0f
        )
        assertTrue("Dirty rect result should report >= 5 ints", dirty.size >= 5)
        assertEquals(0xFFFF0000.toInt(), dst[4 * 8 + 3])
        assertEquals(0xFFFF0000.toInt(), dst[5 * 8 + 4])
        assertEquals("Outside dirty rect must remain untouched", 0xFF112233.toInt(), dst[0])
        assertEquals("Outside dirty rect must remain untouched", 0xFF112233.toInt(), dst[7 * 8 + 7])
    }

    @Test
    fun vectorPanelFrame_zOrderAndOpaqueBackingDefaultsAndSerializationFields() {
        val panel = VectorPanelFrame(
            id = "p_top",
            name = "Topo",
            pointsX = listOf(10f, 210f, 210f, 10f),
            pointsY = listOf(10f, 10f, 210f, 210f)
        )
        assertEquals(0, panel.zIndex)
        assertTrue(panel.opaqueBackground)

        val mangaModel = resolveRepoFile("app/src/main/java/com/example/model/MangaModel.kt").readText()
        assertTrue("MangaModel must persist zIndex", mangaModel.contains("\"zIndex\""))
        assertTrue("MangaModel must persist opaqueBackground", mangaModel.contains("\"opaqueBackground\""))
    }

    @Test
    fun mangaLayerCompositor_ordersPanelsAndTopmostOverlappingPanelWins() {
        val lower = VectorPanelFrame(
            id = "p_low",
            name = "Baixo",
            zIndex = 1,
            opaqueBackground = true,
            pointsX = listOf(0f, 300f, 300f, 0f),
            pointsY = listOf(0f, 0f, 300f, 300f),
            clipStrokesInside = true
        )
        val upper = VectorPanelFrame(
            id = "p_high",
            name = "Alto",
            zIndex = 5,
            opaqueBackground = true,
            pointsX = listOf(100f, 400f, 400f, 100f),
            pointsY = listOf(100f, 100f, 400f, 400f),
            clipStrokesInside = true
        )

        val ordered = MangaLayerCompositor.orderedPanels(listOf(upper, lower))
        assertEquals(listOf("p_low", "p_high"), ordered.map { it.id })

        val overlapStroke = DrawingStroke(
            id = "s_overlap",
            tool = ToolType.PEN,
            color = 0xFF000000L,
            brushSize = 4f,
            points = listOf(StrokePoint(150f, 150f, 1f))
        )
        assertEquals(
            "p_high",
            MangaLayerCompositor.resolveStrokePanelId(overlapStroke, MangaLayerExtras(layerId = "layer_test"), ordered)
        )

        val outsideStroke = DrawingStroke(
            id = "s_out",
            tool = ToolType.PEN,
            color = 0xFF000000L,
            brushSize = 4f,
            points = listOf(StrokePoint(900f, 900f, 1f))
        )
        assertNull(
            MangaLayerCompositor.resolveStrokePanelId(outsideStroke, MangaLayerExtras(layerId = "layer_test"), ordered)
        )
    }

    @Test
    fun mangaPanelEngine_preservesCustomBorderWidthAndZOrderOnVertexMove() {
        val created = MangaPanelEngine.buildFreeformPanelFromGesture(
            drawTool = KomaDrawTool.RECT,
            points = listOf(20f to 20f, 220f to 180f),
            borderWidth = 16f,
            borderColor = 0xFFE53935L
        )
        assertNotNull(created)
        val panel = created!!.copy(zIndex = 7, opaqueBackground = false)
        assertEquals(16f, panel.borderWidth, 0.01f)
        assertEquals(0xFFE53935L, panel.borderColor)

        val moved = MangaPanelEngine.moveVertex(panel, 0, 50f, 40f)
        assertEquals(7, moved.zIndex)
        assertFalse(moved.opaqueBackground)
        assertEquals(16f, moved.borderWidth, 0.01f)
    }

    @Test
    fun mangaPanelVertexDrag_movesAllCornersAndMangaEditorSupportsLiveEditingInAllTools() {
        val rect = VectorPanelFrame.rect(
            left = 100f,
            top = 100f,
            right = 500f,
            bottom = 400f,
            borderWidth = 8f,
            borderColor = 0xFF000000L
        )
        for (idx in 0..3) {
            val targetX = rect.pointsX[idx] + (idx + 1) * 25f
            val targetY = rect.pointsY[idx] + (idx + 1) * 15f
            val moved = MangaPanelEngine.moveVertex(rect, idx, targetX, targetY)
            assertEquals(targetX, moved.pointsX[idx], 0.01f)
            assertEquals(targetY, moved.pointsY[idx], 0.01f)
        }

        val oval = VectorPanelFrame.oval(left = 50f, top = 60f, right = 350f, bottom = 260f)
        assertEquals(2, MangaPanelEngine.findVertexHandle(oval, 350f, 260f, hitRadiusPx = 40f))
        val movedOval = MangaPanelEngine.moveVertex(oval, 2, 420f, 340f)
        assertEquals(420f, movedOval.maxX, 0.01f)
        assertEquals(340f, movedOval.maxY, 0.01f)

        val locked = rect.copy(isLocked = true)
        assertEquals(-1, MangaPanelEngine.findVertexHandle(locked, 100f, 100f, hitRadiusPx = 80f))

        val editorSrc = resolveRepoFile("app/src/main/java/com/example/ui/screens/MangaEditorScreen.kt").readText()
        assertTrue(
            "panelsSig must hash all vertex X/Y coordinates so dragging vertices 1/2/3 redraws live",
            editorSrc.contains("p.pointsX.joinToString(\",\")") && editorSrc.contains("p.pointsY.joinToString(\",\")")
        )
        assertFalse(
            "panelsSig must not only hash firstOrNull()",
            editorSrc.contains("p.pointsX.firstOrNull()") || editorSrc.contains("p.pointsY.firstOrNull()")
        )
        assertTrue(
            "SELECTION_ARROW must display vertex handles for selected Koma",
            editorSrc.contains("(toolMode == MangaToolMode.SELECTION_ARROW && isSelected)")
        )
        assertTrue(
            "MangaEditorScreen must use unified findKomaVertexAt across tools",
            editorSrc.contains("fun findKomaVertexAt(") && editorSrc.contains("findKomaVertexAt(onlySelected = true)")
        )
    }

    @Test
    fun stabilityAudit_ffiGuardsNativeWindowChecksAndZeroAllocFixesArePresent() {
        val exportRs = resolveRepoFile("rust-core/src/export_engine.rs").readText()
        assertTrue("extern C export lifecycle hooks must use catch_unwind", exportRs.contains("catch_unwind"))

        val hwRs = resolveRepoFile("rust-core/src/hardware_backend.rs").readText()
        assertTrue("ANativeWindow blit must validate pixel format", hwRs.contains("WINDOW_FORMAT_RGBX_8888"))
        assertTrue("ANativeWindow blit must validate pointer alignment", hwRs.contains("align_of::<u32>()"))
        assertTrue("ANativeWindow blit must check stride >= width", hwRs.contains("buf.stride < buf.width"))

        val toolsRs = resolveRepoFile("rust-core/src/canvas_tools.rs").readText()
        assertTrue("Flood fill must bound stack and ops", toolsRs.contains("max_stack_len") && toolsRs.contains("max_flood_ops"))
        assertTrue("Flood fill must use compact bbox snapshots", toolsRs.contains("orig_bbox"))

        val glKt = resolveRepoFile("app/src/main/java/com/example/engine/NativeGL3DEngine.kt").readText()
        assertTrue("GL3D mesh indices must unmask Short with 0xFFFF", glKt.contains("and 0xFFFF"))

        val poolKt = resolveRepoFile("app/src/main/java/com/example/engine/KodanimaBitmapPool.kt").readText()
        assertFalse("KodanimaBitmapPool must not call blocking System.gc()", poolKt.contains("System.gc()"))

        val audioKt = resolveRepoFile("app/src/main/java/com/example/engine/SplashAudioEngine.kt").readText()
        assertTrue("SplashAudioEngine must reuse buffer via fillPs2AboutAmbientSamples", audioKt.contains("fillPs2AboutAmbientSamples"))
        assertFalse("SplashAudioEngine must not use focusRequest!!", audioKt.contains("focusRequest!!"))
    }
}
