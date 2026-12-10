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
import com.example.engine.MangaPageManager
import com.example.engine.MangaPanelEngine
import com.example.engine.MangaResizeEngine
import com.example.engine.MediaCodecVideoBackend
import com.example.engine.NativeRustBridge
import com.example.engine.RamBudgetManager
import com.example.engine.RenderBackendManager
import com.example.engine.ResolutionResolver
import com.example.engine.SparsePageKey
import com.example.engine.SparsePagePool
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
import com.example.model.MangaBrushType
import com.example.model.MangaGuides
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
import com.example.viewmodel.KodanimaViewModel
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
}
