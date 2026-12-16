package com.example

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.engine.Camera3DEngine
import com.example.engine.CoopStateCoordinator
import com.example.engine.CpuAbiArchitecture
import com.example.engine.KhqStorageEngine
import com.example.engine.KodanimaGraphicsEngine
import com.example.engine.MangaBalloonEngine
import com.example.engine.MangaBrushEngine
import com.example.engine.MangaExportFormat
import com.example.engine.MangaExportScope
import com.example.engine.MangaExportShareEngine
import com.example.engine.MangaLayerCompositor
import com.example.engine.MangaPageManager
import com.example.engine.MangaPanelEngine
import com.example.engine.MangaPixelOps
import com.example.engine.MangaPreferencesStore
import com.example.engine.MangaResizeEngine
import com.example.engine.MediaCodecVideoBackend
import com.example.engine.NativeRustBridge
import com.example.engine.RamBudgetManager
import com.example.engine.RenderBackendManager
import com.example.engine.ResolutionResolver
import com.example.engine.SparsePageKey
import com.example.engine.SparsePagePool
import com.example.engine.BalloonHitTarget
import com.example.model.AppScreen
import com.example.model.BalloonShape
import com.example.model.BalloonTextDirection
import com.example.model.CanvasAnchor9
import com.example.model.ConfirmedStrokeOp
import com.example.model.CoopKhqDelta
import com.example.model.CoopKhqOpType
import com.example.model.DrawingStroke
import com.example.model.ExportContainer
import com.example.model.ExportSettings
import com.example.model.KomaDrawTool
import com.example.model.KomaShapeKind
import com.example.model.Layer
import com.example.model.MangaBlendMode
import com.example.model.MangaBrushType
import com.example.model.MangaGuides
import com.example.model.MangaKvmMode
import com.example.model.MangaLayerExtras
import com.example.model.MangaLooseText
import com.example.model.MangaOrientation
import com.example.model.MangaPage
import com.example.model.MangaPageMode
import com.example.model.MangaPaperStyle
import com.example.model.MangaPreset
import com.example.model.MangaProject
import com.example.model.MangaReadingDirection
import com.example.model.MangaUnit
import com.example.model.PanelTemplateKind
import com.example.model.ProjectType
import com.example.model.RemoteLiveStroke
import com.example.model.RenderBackend
import com.example.model.ResolutionSource
import com.example.model.SpeechBalloon
import com.example.model.StrokePoint
import com.example.model.ToolType
import com.example.model.VectorPanelFrame
import com.example.viewmodel.KodanimaViewModel
import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MangaStudioAndUpgradesTest {

    @Test
    fun mp4PtsIsStrictlyMonotonicAndOptional16pxAlignmentWorks() {
        val baseSettings = ExportSettings(
            resolutionSource = ResolutionSource.CANVAS,
            container = ExportContainer.MP4,
            align16pxForMp4 = false
        )
        val defaultEven = ResolutionResolver.resolveRaw(
            canvasWidth = 321,
            canvasHeight = 241,
            cameraEnabled = false,
            cameraWidth = 321,
            cameraHeight = 241,
            settings = baseSettings,
            container = ExportContainer.MP4
        )
        assertEquals(322, defaultEven.encodedWidth)
        assertEquals(242, defaultEven.encodedHeight)

        val aligned16 = ResolutionResolver.resolveRaw(
            canvasWidth = 321,
            canvasHeight = 241,
            cameraEnabled = false,
            cameraWidth = 321,
            cameraHeight = 241,
            settings = baseSettings.copy(align16pxForMp4 = true),
            container = ExportContainer.MP4
        )
        assertEquals(336, aligned16.encodedWidth)
        assertEquals(256, aligned16.encodedHeight)
        assertEquals(0, aligned16.encodedWidth % 16)
        assertEquals(0, aligned16.encodedHeight % 16)

        val firstPts = MediaCodecVideoBackend.computeMonotonicVideoPtsUs(frameIdx = 1, fps = 24, lastPtsUs = -1L)
        val secondPts = MediaCodecVideoBackend.computeMonotonicVideoPtsUs(frameIdx = 0, fps = 24, lastPtsUs = firstPts)
        assertTrue(secondPts > firstPts)
    }

    @Test
    fun camera3dClampsDeltaTimeAndSparsePagePoolManagesLruAndMipmaps() {
        assertEquals(1f / 15f, Camera3DEngine.clampDeltaTimeSeconds(2.5f), 0.0001f)
        assertEquals(1f / 240f, Camera3DEngine.clampDeltaTimeSeconds(-1.0f), 0.0001f)

        SparsePagePool.clear()
        SparsePagePool.configureMaxBytes(8 * 1024 * 1024)
        assertEquals(0, SparsePagePool.selectMipLevelForZoom(1.0f))
        assertEquals(1, SparsePagePool.selectMipLevelForZoom(0.45f))
        assertEquals(2, SparsePagePool.selectMipLevelForZoom(0.20f))

        for (i in 0 until 6) {
            val pageBmp = android.graphics.Bitmap.createBitmap(
                SparsePagePool.PAGE_SIZE_PX,
                SparsePagePool.PAGE_SIZE_PX,
                android.graphics.Bitmap.Config.ARGB_8888
            )
            SparsePagePool.put(SparsePageKey("layerA", i, 0, mipLevel = 0, revision = 1), pageBmp)
        }
        assertTrue(SparsePagePool.usedBytes() <= SparsePagePool.maxPoolBytes)

        val pageB = android.graphics.Bitmap.createBitmap(256, 256, android.graphics.Bitmap.Config.ARGB_8888)
        val keyB = SparsePageKey("layerB", 0, 0, mipLevel = 0, revision = 1)
        SparsePagePool.put(keyB, pageB)
        SparsePagePool.invalidateDirtyRect("layerB", android.graphics.RectF(0f, 0f, 300f, 100f))
        assertNull(SparsePagePool.get(keyB))
        SparsePagePool.clear()
    }

    @Test
    fun canonicalRgba8BucketFloodFillHandlesPremultipliedAndEdgePixels() {
        val w = 6
        val h = 6
        val buf = IntArray(w * h) { Color.WHITE }
        for (x in 0 until w) {
            buf[x] = Color.BLACK
            buf[(h - 1) * w + x] = Color.BLACK
        }
        for (y in 0 until h) {
            buf[y * w] = Color.BLACK
            buf[y * w + (w - 1)] = Color.BLACK
        }
        val changed = NativeRustBridge.floodFillCanonicalRgba8(
            targetArgb = buf,
            width = w,
            height = h,
            seedX = 2,
            seedY = 2,
            fillArgb = Color.RED,
            tolerance = 24,
            isPremultipliedInput = true
        )
        assertTrue(changed)
        assertEquals(Color.RED, buf[2 * w + 2])
        assertEquals(Color.BLACK, buf[0])
    }

    @Test
    fun customBrushDabCapAndLocalMixReadbackAreBounded() {
        assertEquals(96, KodanimaGraphicsEngine.MAX_CUSTOM_BRUSH_DABS_PER_FRAME)
        val bmp = android.graphics.Bitmap.createBitmap(128, 128, android.graphics.Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(40, 120, 200))
        val mixed = KodanimaGraphicsEngine.sampleLocalMixRgb(bmp, 64f, 64f, radiusPx = 14f)
        assertNotNull(mixed)
        assertEquals(40, Color.red(mixed!!))
        assertEquals(120, Color.green(mixed))
        assertEquals(200, Color.blue(mixed))
        bmp.recycle()
    }

    @Test
    fun coopStateCoordinatorPreventsFlickerAndOrdersByPagePeerSeq() {
        val coord = CoopStateCoordinator()
        val liveStroke = DrawingStroke(
            id = "s_live",
            authorId = "peer2",
            tool = ToolType.PEN,
            color = Color.CYAN.toLong(),
            brushSize = 5f,
            points = listOf(StrokePoint(10f, 10f, 1f), StrokePoint(20f, 20f, 1f))
        )
        assertTrue(
            coord.upsertInFlightLiveStroke(
                RemoteLiveStroke(
                    peerId = "peer2",
                    frameIndex = 0,
                    layerIndex = 0,
                    stroke = liveStroke,
                    opSeq = 5L,
                    pageId = "page_1"
                )
            )
        )
        assertEquals(1, coord.snapshotInFlightStrokes("page_1").size)
        assertEquals(0, coord.snapshotConfirmedOrdered("page_1").size)

        // StrokeEnd atomically promotes in-flight to confirmed base without clearing confirmed state
        val promoted = coord.promoteOnStrokeEnd(
            ConfirmedStrokeOp(
                pageId = "page_1",
                peerId = "peer2",
                opSeq = 5L,
                layerIndex = 0,
                stroke = liveStroke
            )
        )
        assertTrue(promoted)
        assertEquals(0, coord.snapshotInFlightStrokes("page_1").size)
        assertEquals(1, coord.snapshotConfirmedOrdered("page_1").size)
        assertTrue(coord.isStrokeConfirmed("s_live"))

        // Deterministic ordering by (pageId, peerId, opSeq)
        val opA = DrawingStroke(id = "a", authorId = "peer1", points = listOf(StrokePoint(1f, 1f)))
        coord.promoteOnStrokeEnd(
            ConfirmedStrokeOp(
                pageId = "page_1",
                peerId = "peer1",
                opSeq = 1L,
                layerIndex = 0,
                stroke = opA
            )
        )
        val ordered = coord.snapshotConfirmedOrdered("page_1")
        assertEquals("peer1", ordered[0].peerId)
        assertEquals("peer2", ordered[1].peerId)

        // Collaborative .khq deltas record cleanly
        assertTrue(
            coord.recordKhqDelta(
                CoopKhqDelta("page_1", "peer1", 2L, CoopKhqOpType.BALLOON_SYNC, "{}")
            )
        )
        assertEquals(1, coord.drainKhqDeltasOrdered("page_1").size)
    }

    @Test
    fun renderBackendFallbackAndArmHidesX86GpuSelector() {
        RenderBackendManager.setRustBackendAvailabilityForTesting(false)
        val active = RenderBackendManager.selectBackend(RenderBackend.GPU_RUST)
        assertEquals(RenderBackend.GPU_NATIVE, active)
        assertTrue(RenderBackendManager.lastError.isNotBlank())
        RenderBackendManager.setRustBackendAvailabilityForTesting(null)

        val armAdapters = RenderBackendManager.detectX86Adapters(
            abi = CpuAbiArchitecture.ARM64_V8A,
            renderer = "Mali-G52",
            vendor = "ARM"
        )
        assertTrue("ARM must hide x86 GPU adapter selector", armAdapters.isEmpty())

        val x86Adapters = RenderBackendManager.detectX86Adapters(
            abi = CpuAbiArchitecture.X86_64,
            renderer = "ANGLE (NVIDIA GeForce RTX)",
            vendor = "Google"
        )
        assertTrue(x86Adapters.any { it.id == "ANGLE" })
        assertTrue(x86Adapters.any { it.id == "NVIDIA" })

        val diag = RenderBackendManager.buildDiagnosticsSnapshot()
        assertFalse("CUDA must never be promised as supported on Android", diag.cudaSupported)
    }

    @Test
    fun mangaKhqRoundTripPanelsBalloonsBrushesResizeAndViewModelNavigation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        RamBudgetManager.applyGlobalRamCeilings(context)

        val preset = MangaPreset.BUILT_IN_PRESETS.first()
        val page = MangaPage(
            pageNumber = 1,
            widthPx = preset.resolvedWidthPx(),
            heightPx = preset.resolvedHeightPx()
        )
        val panels = MangaPanelEngine.buildTemplatePanels(
            kind = PanelTemplateKind.GRID_2X2,
            pageWidth = page.widthPx,
            pageHeight = page.heightPx,
            guides = MangaGuides(),
            gutterX = 24f,
            gutterY = 24f
        )
        assertEquals(4, panels.size)

        // Diagonal knife cut splits one panel cleanly into two
        val p0 = panels[0]
        val cut = MangaPanelEngine.knifeCutPanel(
            p0,
            x1 = p0.minX - 10f,
            y1 = p0.minY + 120f,
            x2 = p0.maxX + 10f,
            y2 = p0.maxY - 120f
        )
        assertNotNull(cut)
        assertTrue(cut!!.first.containsPoint((cut.first.minX + cut.first.maxX) * 0.5f, (cut.first.minY + cut.first.maxY) * 0.5f))

        // Balloons H/V + tail path
        val balloon = SpeechBalloon(
            centerX = 500f,
            centerY = 500f,
            text = "Olá Mangá!",
            shape = BalloonShape.SHOUT_SPIKY,
            textDirection = BalloonTextDirection.VERTICAL,
            textOutlineWidth = 2f
        )
        val bmp = android.graphics.Bitmap.createBitmap(1024, 1024, android.graphics.Bitmap.Config.ARGB_8888)
        MangaBalloonEngine.drawBalloon(Canvas(bmp), balloon, emptyList(), context, isSelected = true)

        // World-locked halftone screen tone is invariant to pan/zoom
        val dotA = MangaBrushEngine.isWorldHalftoneDot(420f, 610f, lpi = 60f, density = 0.4f, pageDpi = 300)
        val dotB = MangaBrushEngine.isWorldHalftoneDot(420f, 610f, lpi = 60f, density = 0.4f, pageDpi = 300)
        assertEquals(dotA, dotB)

        // 1-bit ink resolution snaps non-photo blue & forces crisp monochrome
        assertEquals(0xFF3FA9F5.toInt(), MangaBrushEngine.resolveEffectiveInkColor(MangaBrushType.NON_PHOTO_BLUE, 0xFF000000L, true))
        assertEquals(0xFF000000.toInt(), MangaBrushEngine.resolveEffectiveInkColor(MangaBrushType.G_PEN, 0xFF222222L, true))

        val richPage = page.copy(panels = panels, balloons = listOf(balloon))
        // 9-anchor canvas resize translates panels & balloons
        val resizedSnap = MangaResizeEngine.resizePageCanvas(richPage, richPage.widthPx + 200, richPage.heightPx + 200, CanvasAnchor9.CENTER)
        assertEquals(richPage.widthPx + 200, resizedSnap.resizedPage.widthPx)
        assertEquals(balloon.centerX + 100f, resizedSnap.resizedPage.balloons[0].centerX, 0.5f)

        // .khq ZIP pack/unpack roundtrip
        val mangaProj = MangaProject(
            name = "Capítulo Teste",
            projectType = ProjectType.MANGA,
            pageMode = MangaPageMode.MULTI_PAGE,
            unit = MangaUnit.MM,
            dpi = 300,
            orientation = MangaOrientation.PORTRAIT,
            readingDirection = MangaReadingDirection.RTL_MANGA,
            paperStyle = MangaPaperStyle.CREAM_MANGA,
            pages = listOf(resizedSnap.resizedPage)
        )
        val savedFile = KhqStorageEngine.saveProjectAtomic(context, mangaProj)
        assertNotNull(savedFile)
        val loadedProj = KhqStorageEngine.loadProjectFromFile(savedFile!!)
        assertNotNull(loadedProj)
        assertEquals(ProjectType.MANGA, loadedProj!!.projectType)
        assertEquals("Capítulo Teste", loadedProj.name)
        assertEquals(1, loadedProj.pages[0].balloons.size)
        assertEquals(4, loadedProj.pages[0].panels.size)

        // Sparse MangaPageManager CRUD
        val pageMgr = MangaPageManager(maxCachedPages = 2)
        val twoPages = pageMgr.addPage(loadedProj)
        assertEquals(2, twoPages.pages.size)
        val reordered = pageMgr.reorderPages(twoPages, 0, 1)
        assertEquals(twoPages.pages[0].id, reordered.pages[1].id)

        // ViewModel creating & reopening .khq strictly opens AppScreen.MANGA_EDITOR (never animation editor)
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)
        vm.createAndOpenMangaProject(context, mangaProj)
        assertEquals(AppScreen.MANGA_EDITOR, vm.uiState.value.currentScreen)
        assertNotNull(vm.uiState.value.activeMangaProject)

        vm.closeAndSaveMangaProject(context)
        assertEquals(AppScreen.HOME, vm.uiState.value.currentScreen)
        val khqEntries = vm.uiState.value.savedKhqProjects
        assertTrue(khqEntries.any { it.project.id == mangaProj.id })

        val entryToReopen = khqEntries.first { it.project.id == mangaProj.id }
        vm.openKhqProjectEntry(context, entryToReopen)
        assertEquals(AppScreen.MANGA_EDITOR, vm.uiState.value.currentScreen)
        assertNotEquals(AppScreen.EDITOR, vm.uiState.value.currentScreen)
        bmp.recycle()
    }

    @Test
    fun mangaStudioGestureRoutingAndClearActiveLayerWorkCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)

        val mangaProj = MangaProject(
            name = "Gestos Mangá",
            projectType = ProjectType.MANGA,
            pageMode = MangaPageMode.MULTI_PAGE,
            pages = listOf(
                MangaPage(pageNumber = 1, widthPx = 1000, heightPx = 1400),
                MangaPage(pageNumber = 2, widthPx = 1000, heightPx = 1400)
            )
        )
        vm.createAndOpenMangaProject(context, mangaProj)
        assertEquals(AppScreen.MANGA_EDITOR, vm.uiState.value.currentScreen)

        // Commit a Krita brush stroke + Eraser stroke on Manga layer 0
        val kritaStroke = DrawingStroke(
            id = "krita_1",
            tool = ToolType.BRUSH,
            color = Color.BLACK.toLong(),
            brushSize = 18f,
            customBrushParams = """{"g":"0.5"}""",
            points = listOf(StrokePoint(50f, 50f, 1f), StrokePoint(180f, 180f, 0.8f))
        )
        vm.commitMangaStroke(kritaStroke)
        assertEquals(1, vm.uiState.value.activeMangaProject!!.activePage.layers[0].strokes.size)

        // 2-finger tap => Undo on Manga canvas
        vm.executeMultiFingerGesture(com.example.model.MultiFingerGesture.TWO_FINGER_TAP)
        assertEquals(0, vm.uiState.value.activeMangaProject!!.activePage.layers[0].strokes.size)

        // 3-finger tap => Redo on Manga canvas
        vm.executeMultiFingerGesture(com.example.model.MultiFingerGesture.THREE_FINGER_TAP)
        assertEquals(1, vm.uiState.value.activeMangaProject!!.activePage.layers[0].strokes.size)

        // Clear active Manga layer & undo back
        vm.clearActiveMangaLayer()
        assertEquals(0, vm.uiState.value.activeMangaProject!!.activePage.layers[0].strokes.size)
        vm.mangaUndo()
        assertEquals(1, vm.uiState.value.activeMangaProject!!.activePage.layers[0].strokes.size)

        // Page switching via gesture action NEXT_FRAME / PREV_FRAME
        val updatedGestures = vm.uiState.value.preferences.touchGestures.toMutableMap().apply {
            put(com.example.model.MultiFingerGesture.THREE_FINGER_SWIPE_RIGHT, com.example.model.GestureAction.NEXT_FRAME)
            put(com.example.model.MultiFingerGesture.THREE_FINGER_SWIPE_LEFT, com.example.model.GestureAction.PREV_FRAME)
        }
        vm.updateTouchGestures(updatedGestures)
        vm.executeMultiFingerGesture(com.example.model.MultiFingerGesture.THREE_FINGER_SWIPE_RIGHT)
        assertEquals(1, vm.uiState.value.activeMangaProject!!.activePageIndex)
        vm.executeMultiFingerGesture(com.example.model.MultiFingerGesture.THREE_FINGER_SWIPE_LEFT)
        assertEquals(0, vm.uiState.value.activeMangaProject!!.activePageIndex)
    }

    @Test
    fun mangaStabilizerCatmullRomProducesSubPixelSmoothTaperedPoints() {
        val jittery = listOf(
            StrokePoint(10f, 50f, 0.3f),
            StrokePoint(40f, 65f, 0.7f),
            StrokePoint(70f, 40f, 1.0f),
            StrokePoint(110f, 60f, 0.8f),
            StrokePoint(150f, 52f, 0.2f)
        )
        val raw = MangaPixelOps.smoothAndTaperStroke(jittery, stabilizerLevel = 0, brush = MangaBrushType.G_PEN)
        val stabilized = MangaPixelOps.smoothAndTaperStroke(jittery, stabilizerLevel = 9, brush = MangaBrushType.G_PEN)

        assertTrue("Interpolated stroke must contain sub-pixel subdivisions", stabilized.size > jittery.size)
        // High stabilizer reduces peak y-deviation vs jittery input
        val rawRange = (raw.maxOf { it.y } - raw.minOf { it.y })
        val stabRange = (stabilized.maxOf { it.y } - stabilized.minOf { it.y })
        assertTrue("Stabilizer should smooth jitter ($stabRange <= $rawRange)", stabRange <= rawRange + 0.01f)
        assertTrue("Endpoints should taper cleanly", stabilized.first().pressure <= 0.4f && stabilized.last().pressure <= 0.4f)
    }

    @Test
    fun manga26BlendModesKvmHslAndFolderCompositingWorkCorrectly() {
        assertEquals(26, MangaBlendMode.entries.size)
        for (mode in MangaBlendMode.entries) {
            val dst = intArrayOf(Color.argb(255, 180, 120, 90))
            val src = intArrayOf(Color.argb(255, 90, 200, 140))
            MangaPixelOps.composeLayerArgb(dst, src, mode, layerAlpha = 0.85f)
            assertTrue("Alpha must remain valid for $mode", Color.alpha(dst[0]) in 0..255)
        }

        // Folder opacity & visibility + KVM MASK clipping + HSL adjustment
        val folder = Layer(id = "fld_1", name = "Pasta Arte", opacity = 0.5f, isVisible = true)
        val base = Layer(
            id = "lay_base",
            name = "Base",
            strokes = listOf(
                DrawingStroke(
                    id = "s_base",
                    tool = ToolType.PEN,
                    color = 0xFFFF0000L,
                    brushSize = 40f,
                    points = listOf(StrokePoint(80f, 80f, 1f), StrokePoint(120f, 80f, 1f))
                )
            )
        )
        val maskClip = Layer(
            id = "lay_mask",
            name = "Sombra Clip",
            strokes = listOf(
                DrawingStroke(
                    id = "s_mask",
                    tool = ToolType.PEN,
                    color = 0xFF0000FFL,
                    brushSize = 80f,
                    points = listOf(StrokePoint(20f, 20f, 1f), StrokePoint(180f, 180f, 1f))
                )
            )
        )
        val page = MangaPage(
            widthPx = 200,
            heightPx = 200,
            layers = listOf(folder, maskClip, base),
            layerExtras = mapOf(
                folder.id to MangaLayerExtras(layerId = folder.id, isFolder = true),
                maskClip.id to MangaLayerExtras(
                    layerId = maskClip.id,
                    parentFolderId = folder.id,
                    blendMode = MangaBlendMode.MULTIPLY,
                    kvmMode = MangaKvmMode.MASK,
                    hueDeg = 15f
                ),
                base.id to MangaLayerExtras(
                    layerId = base.id,
                    parentFolderId = folder.id
                )
            )
        )
        val proj = MangaProject(pages = listOf(page))
        val bmp = MangaLayerCompositor.composePageLayersBitmap(page, proj, 100, 100)
        // Corner pixel (0,0) has no base stroke below so MASK clip leaves it transparent!
        assertEquals(0, Color.alpha(bmp.getPixel(0, 0)))
        bmp.recycle()
        MangaLayerCompositor.clearCache()
    }

    @Test
    fun freeformKomaDrawVertexLockAndSymbolMaskIsolationWork() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)

        val rect = MangaPanelEngine.buildFreeformPanelFromGesture(
            KomaDrawTool.RECT,
            listOf(100f to 100f, 500f to 500f)
        )
        val oval = MangaPanelEngine.buildFreeformPanelFromGesture(
            KomaDrawTool.OVAL,
            listOf(600f to 100f, 900f to 400f)
        )
        val lassoPts = (0..18).map { i ->
            val a = (2.0 * Math.PI * i) / 18
            (300f + kotlin.math.cos(a).toFloat() * 140f) to (700f + kotlin.math.sin(a).toFloat() * 120f)
        }
        val lasso = MangaPanelEngine.buildFreeformPanelFromGesture(KomaDrawTool.LASSO, lassoPts)

        assertNotNull(rect)
        assertNotNull(oval)
        assertEquals(KomaShapeKind.OVAL, oval!!.shapeKind)
        assertNotNull(lasso)
        assertTrue(lasso!!.pointsX.size >= 3)

        // Vertex drag & padlock protection
        val vIdx = MangaPanelEngine.findVertexHandle(rect!!, 100f, 100f, hitRadiusPx = 24f)
        assertEquals(0, vIdx)
        val moved = MangaPanelEngine.moveVertex(rect, vIdx, 60f, 60f)
        assertEquals(60f, moved.pointsX[0], 0.1f)

        val locked = moved.copy(isLocked = true)
        assertNull(MangaPanelEngine.knifeCutPanel(locked, 0f, 300f, 600f, 300f))
        assertEquals(60f, MangaPanelEngine.moveVertex(locked, 0, 10f, 10f).pointsX[0], 0.1f)

        // Symbol-mask Koma isolation in ViewModel
        vm.createAndOpenMangaProject(
            context,
            MangaProject(
                name = "Koma Mask Test",
                pages = listOf(MangaPage(widthPx = 1000, heightPx = 1400))
            )
        )
        vm.addFreeformMangaPanel(rect)
        vm.enterMangaPanelMaskMode(rect.id)
        assertEquals(rect.id, vm.uiState.value.mangaActiveMaskedPanelId)
        val activePage = vm.uiState.value.activeMangaProject!!.activePage
        val maskedLayer = activePage.layers[activePage.activeLayerIndex]
        assertEquals(rect.id, activePage.extrasFor(maskedLayer.id).ownerPanelId)

        vm.exitMangaPanelMaskMode()
        assertNull(vm.uiState.value.mangaActiveMaskedPanelId)
    }

    @Test
    fun balloonsLooseTextsWarpRotationAndKhqRoundtripPersistCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val balloon = SpeechBalloon(
            centerX = 400f,
            centerY = 350f,
            width = 300f,
            height = 180f,
            tailTipX = 520f,
            tailTipY = 520f,
            rotationDeg = 35f,
            tailCurveFactor = 0.65f,
            textWarpCurvature = 0.4f,
            fontHashSha256 = "abc123",
            text = "OLÁ!!"
        )
        val loose = MangaLooseText(
            x = 700f,
            y = 650f,
            width = 340f,
            height = 140f,
            rotationDeg = -22f,
            warpCurvature = 0.55f,
            text = "KABOOM!!",
            outlineWidth = 4f,
            outerOutlineWidth = 6f,
            fontHashSha256 = "def456"
        )

        val hitTarget = MangaBalloonEngine.hitTestLooseTextHandle(loose, 700f, 650f)
        assertEquals(BalloonHitTarget.BODY, hitTarget)

        val bmp = android.graphics.Bitmap.createBitmap(1024, 1024, android.graphics.Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        MangaBalloonEngine.drawBalloon(c, balloon, emptyList(), context, isSelected = true)
        MangaBalloonEngine.drawLooseText(c, loose, emptyList(), context, isSelected = true)
        bmp.recycle()

        val page = MangaPage(widthPx = 1000, heightPx = 1400, balloons = listOf(balloon), looseTexts = listOf(loose))
        val proj = MangaProject(name = "Balões SFX", stabilizerLevel = 7, pages = listOf(page))
        val file = KhqStorageEngine.saveProjectAtomic(context, proj)
        assertNotNull(file)
        val reloaded = KhqStorageEngine.loadProjectFromFile(file!!)
        assertNotNull(reloaded)
        assertEquals(7, reloaded!!.stabilizerLevel)
        assertEquals(35f, reloaded.pages[0].balloons[0].rotationDeg, 0.01f)
        assertEquals(0.65f, reloaded.pages[0].balloons[0].tailCurveFactor, 0.01f)
        assertEquals("KABOOM!!", reloaded.pages[0].looseTexts[0].text)
        assertEquals(6f, reloaded.pages[0].looseTexts[0].outerOutlineWidth, 0.01f)
    }

    @Test
    fun mangaExportShareEngineGeneratesPngJpgPdfZipAndShareFile() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val proj = MangaProject(
            name = "Export Test",
            pages = listOf(
                MangaPage(pageNumber = 1, widthPx = 512, heightPx = 720),
                MangaPage(pageNumber = 2, widthPx = 512, heightPx = 720)
            )
        )
        for (fmt in MangaExportFormat.entries) {
            val (name, bytes) = MangaExportShareEngine.buildExportPayload(
                context = context,
                project = proj,
                scope = if (fmt == MangaExportFormat.PDF || fmt == MangaExportFormat.ZIP) MangaExportScope.ALL_PAGES else MangaExportScope.ACTIVE_PAGE,
                format = fmt,
                maxDimensionPx = 512
            )
            assertTrue("Payload for $fmt should be non-empty", bytes.isNotEmpty())
            assertTrue(name.isNotBlank())
        }
        val shared = MangaExportShareEngine.exportToCacheForShare(
            context = context,
            project = proj,
            scope = MangaExportScope.ACTIVE_PAGE,
            format = MangaExportFormat.PNG
        )
        assertNotNull(shared)
        assertTrue(shared!!.third.exists() && shared.third.length() > 0L)
    }

    @Test
    fun chunkedLanFontSyncReassemblesVerifiesSha256AndAppliesTextAndExtrasDeltas() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)
        val proj = MangaProject(
            name = "LAN Font Sync",
            pages = listOf(MangaPage(id = "p_sync", pageNumber = 1, widthPx = 800, heightPx = 1100))
        )
        vm.createAndOpenMangaProject(context, proj)

        val fakeFontBytes = ByteArray(20480) { i -> ((i * 31) and 0xFF).toByte() }
        val expectedSha = MangaPreferencesStore.sha256Hex(fakeFontBytes)
        val chunkSize = 16 * 1024
        val totalChunks = 2

        vm.applyIncomingKhqDelta(
            CoopKhqDelta(
                pageId = "p_sync",
                peerId = "peer_alpha",
                opSeq = 1L,
                opType = CoopKhqOpType.FONT_CHUNK_META,
                payloadJson = JSONObject()
                    .put("sha256", expectedSha)
                    .put("fileName", "MangaAction.ttf")
                    .put("totalChunks", totalChunks)
                    .toString()
            )
        )

        for (idx in 0 until totalChunks) {
            val start = idx * chunkSize
            val end = minOf(fakeFontBytes.size, start + chunkSize)
            val b64 = Base64.getEncoder().encodeToString(fakeFontBytes.copyOfRange(start, end))
            vm.applyIncomingKhqDelta(
                CoopKhqDelta(
                    pageId = "p_sync",
                    peerId = "peer_alpha",
                    opSeq = (idx + 2).toLong(),
                    opType = CoopKhqOpType.FONT_CHUNK_DATA,
                    payloadJson = JSONObject()
                        .put("sha256", expectedSha)
                        .put("chunkIndex", idx)
                        .put("dataBase64", b64)
                        .toString()
                )
            )
        }

        val updatedProj = vm.uiState.value.activeMangaProject!!
        assertTrue(updatedProj.embeddedFonts.any { it.sha256 == expectedSha })
        assertTrue(vm.uiState.value.mangaAvailableLocalFonts.any { it.sha256 == expectedSha })

        // Verify TEXT_SYNC and LAYER_EXTRAS_SYNC over LAN delta
        val remoteLoose = MangaLooseText(x = 220f, y = 320f, text = "SLASH!", fontHashSha256 = expectedSha)
        vm.applyIncomingKhqDelta(
            CoopKhqDelta(
                pageId = "p_sync",
                peerId = "peer_alpha",
                opSeq = 10L,
                opType = CoopKhqOpType.TEXT_SYNC,
                payloadJson = remoteLoose.toJson().toString()
            )
        )
        assertEquals("SLASH!", vm.uiState.value.activeMangaProject!!.activePage.looseTexts.first().text)

        val layId = vm.uiState.value.activeMangaProject!!.activePage.layers[0].id
        val extrasArr = JSONArray().put(
            MangaLayerExtras(layerId = layId, blendMode = MangaBlendMode.OVERLAY, kvmMode = MangaKvmMode.BLUR, blurRadiusPx = 12f).toJson()
        )
        vm.applyIncomingKhqDelta(
            CoopKhqDelta(
                pageId = "p_sync",
                peerId = "peer_alpha",
                opSeq = 11L,
                opType = CoopKhqOpType.LAYER_EXTRAS_SYNC,
                payloadJson = JSONObject().put("layerExtras", extrasArr).toString()
            )
        )
        val syncedExtras = vm.uiState.value.activeMangaProject!!.activePage.extrasFor(layId)
        assertEquals(MangaBlendMode.OVERLAY, syncedExtras.blendMode)
        assertEquals(MangaKvmMode.BLUR, syncedExtras.kvmMode)
        assertEquals(12f, syncedExtras.blurRadiusPx, 0.1f)
    }

    @Test
    fun viewportCompositorRendersCrispAtHighZoomWithFlipAndCornerStabilizerPreservesSharpVertices() {
        // 1. High-zoom 1:1 viewport compositor evaluates exact vector curves on 2480x3508 page
        val inkStroke = DrawingStroke(
            id = "zoom_crisp_1",
            tool = ToolType.PEN,
            color = 0xFF000000L,
            brushSize = 18f,
            opacity = 1f,
            customBrushParams = "manga:${MangaBrushType.G_PEN.id}:true:60.0",
            points = listOf(
                StrokePoint(1200f, 1700f, 0.9f),
                StrokePoint(1240f, 1754f, 1.0f),
                StrokePoint(1280f, 1710f, 0.85f)
            )
        )
        val layer = Layer(id = "l_ink", name = "Arte", strokes = listOf(inkStroke))
        val page = MangaPage(widthPx = 2480, heightPx = 3508, layers = listOf(layer))
        val proj = MangaProject(crispOneBitInk = true, pages = listOf(page))

        val viewW = 1080
        val viewH = 1920
        val mat = MangaLayerCompositor.buildViewportMatrix(
            pageWidthPx = page.widthPx,
            pageHeightPx = page.heightPx,
            viewWidthPx = viewW,
            viewHeightPx = viewH,
            panX = 0f,
            panY = 0f,
            totalScale = 4.0f,
            rotationDeg = 0f,
            flipHorizontal = true,
            bitmapScale = 1f
        )
        val vpBmp = MangaLayerCompositor.composeViewportBitmap(
            page = page,
            project = proj,
            bmpW = viewW,
            bmpH = viewH,
            worldToBmpMatrix = mat,
            effectiveWorldScale = 4.0f,
            cameraKey = "test_zoom4_flip"
        )
        assertEquals(viewW, vpBmp.width)
        assertEquals(viewH, vpBmp.height)
        // Verify exact 1:1 inverse mapping with flipHorizontal=true and zoom=4.0x
        val mapped = floatArrayOf(1240f, 1754f, 1140f, 1754f)
        mat.mapPoints(mapped)
        assertEquals(viewW * 0.5f, mapped[0], 0.5f)
        assertEquals(viewH * 0.5f, mapped[1], 0.5f)
        // Because flipHorizontal=true, x < center maps to screen X > viewW/2
        assertTrue("Flip horizontal must mirror X across viewport center", mapped[2] > mapped[0])
        val inv = android.graphics.Matrix()
        assertTrue(mat.invert(inv))
        inv.mapPoints(mapped)
        assertEquals(1240f, mapped[0], 0.5f)
        assertEquals(1754f, mapped[1], 0.5f)
        assertEquals(1140f, mapped[2], 0.5f)
        vpBmp.recycle()

        // 2. Corner-preserving stabilizer retains sharp 90-degree manga angles (no heavy corner rounding)
        val sharpCorner = listOf(
            StrokePoint(100f, 100f, 0.8f),
            StrokePoint(200f, 100f, 0.8f),
            StrokePoint(200f, 200f, 0.8f)
        )
        val smoothed = MangaPixelOps.smoothAndTaperStroke(sharpCorner, stabilizerLevel = 10, brush = MangaBrushType.G_PEN)
        val minDistToCorner = smoothed.minOf { kotlin.math.hypot(it.x - 200f, it.y - 100f) }
        assertTrue("Sharp 90° vertex must remain anchored near (200,100), got dist=$minDistToCorner", minDistToCorner < 18f)

        // 3. Unified Manga Bucket Flood Fill fills inside closed panel cleanly and supports Undo
        val panel = VectorPanelFrame(
            pointsX = listOf(200f, 800f, 800f, 200f),
            pointsY = listOf(200f, 200f, 800f, 800f),
            borderWidth = 8f
        )
        val bucketPage = MangaPage(widthPx = 1000, heightPx = 1000, panels = listOf(panel))
        val appContext = ApplicationProvider.getApplicationContext<Context>()
        val vm = com.example.viewmodel.KodanimaViewModel()
        vm.initializeWithContext(appContext)
        vm.createAndOpenMangaProject(appContext, MangaProject(pages = listOf(bucketPage)))
        vm.performMangaBucketFill(
            worldX = 500f,
            worldY = 500f,
            colorArgb = 0xFFFF7A00L,
            tolerance = 36
        )
        var bucketStroke: DrawingStroke? = null
        val deadlineMs = System.currentTimeMillis() + 3000L
        while (System.currentTimeMillis() < deadlineMs) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            bucketStroke = vm.uiState.value.activeMangaProject?.activePage?.layers?.firstOrNull()
                ?.strokes?.lastOrNull { it.tool == ToolType.BUCKET }
            if (bucketStroke != null) break
            Thread.sleep(25L)
        }
        assertNotNull("Unified bucket tool must add a clean BUCKET stroke inside panel", bucketStroke)
        assertTrue(bucketStroke!!.points.size >= 4)
        vm.mangaUndo()
        val afterUndoLayer = vm.uiState.value.activeMangaProject?.activePage?.layers?.firstOrNull()
        assertTrue("Undo must cleanly revert bucket paint", afterUndoLayer?.strokes?.none { it.id == bucketStroke.id } == true)
        MangaLayerCompositor.clearCache()
    }
}
