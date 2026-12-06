package com.example

import android.view.KeyEvent
import com.example.engine.LanRecoveryVaultManager
import com.example.engine.MultiplayerSessionHolder
import com.example.engine.NativeRustBridge
import com.example.engine.RustKritaBrushEngine
import com.example.model.AnimationProject
import com.example.model.BobCustomPreset
import com.example.model.BrushDynamicParams
import com.example.model.BrushPreset
import com.example.model.BucketFillConfig
import com.example.model.BucketFillMode
import com.example.model.BucketGradientType
import com.example.model.DrawingStroke
import com.example.model.Frame
import com.example.model.GradientColorStop
import com.example.model.Layer
import com.example.model.MultiFingerGesture
import com.example.model.RustPowerProfile
import com.example.model.RustPowerSubMode
import com.example.model.ShortcutAction
import com.example.model.ShortcutRegistry
import com.example.model.StrokePoint
import com.example.model.ToolType
import com.example.model.TroinhaCustomPreset
import com.example.ui.components.MultiFingerGestureMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CoreUpgradesJvmTest {

    @Test
    fun rustCoreAudit_hasZeroPanicsAcrossAllModulesAndSubModes() {
        val rustSrcDir = listOf(
            File("rust-core/src"),
            File("../rust-core/src")
        ).firstOrNull { it.isDirectory }
        assertNotNull("rust-core/src directory should exist", rustSrcDir)

        val rsFiles = rustSrcDir!!.listFiles { f -> f.isFile && f.extension == "rs" }.orEmpty()
        assertTrue("Expected at least 18 Rust modules, found ${rsFiles.size}", rsFiles.size >= 18)

        val forbiddenRegex = Regex("""\.(unwrap|expect)\(|panic!|unreachable!|todo!|unimplemented!""")
        rsFiles.forEach { file ->
            val content = file.readText()
            assertFalse("Zero-panic violation in ${file.name}", forbiddenRegex.containsMatchIn(content))
        }

        val powerPerf = File(rustSrcDir, "power_perf.rs").readText()
        RustPowerSubMode.entries.forEach { sub ->
            assertTrue("power_perf.rs should handle ${sub.id}", powerPerf.contains(sub.id))
        }

        val jniBridge = File(rustSrcDir, "jni_bridge.rs").readText()
        assertTrue(jniBridge.contains("nativeSetPowerSubModeJson"))
        assertTrue(jniBridge.contains("nativeGetPowerPolicyJson"))
        assertTrue(jniBridge.contains("nativeIngestStylusDirectBuffer"))
        assertTrue(jniBridge.contains("nativePlanViewportChunksJson"))
        assertTrue(jniBridge.contains("nativeStageChunkBackAndTrySwap"))
        assertTrue(jniBridge.contains("nativePushCoopJitterAndSmooth"))
        assertTrue(jniBridge.contains("nativeComputePlayProjection"))
    }

    @Test
    fun powerSubModes_cover12OptionsAndMapping() {
        assertEquals(12, RustPowerSubMode.entries.size)
        assertEquals(4, RustPowerSubMode.forProfile(RustPowerProfile.ECO).size)
        assertEquals(4, RustPowerSubMode.forProfile(RustPowerProfile.NORMAL).size)
        assertEquals(4, RustPowerSubMode.forProfile(RustPowerProfile.TURBO).size)

        assertEquals(RustPowerSubMode.ECO_AUTO, RustPowerSubMode.defaultForProfile(RustPowerProfile.ECO))
        assertEquals(RustPowerSubMode.NORMAL_AUTO_BALANCED, RustPowerSubMode.defaultForProfile(RustPowerProfile.NORMAL))
        assertEquals(RustPowerSubMode.TURBO_AUTO_THERMAL_GUARD, RustPowerSubMode.defaultForProfile(RustPowerProfile.TURBO))

        assertEquals(24, RustPowerSubMode.ECO_MIN_24HZ.fpsCap)
        assertEquals(120, RustPowerSubMode.TURBO_120HZ_FRONTBUF.fpsCap)
        assertEquals(240, RustPowerSubMode.TURBO_UNLIMITED.fpsCap)
        assertEquals(RustPowerSubMode.ECO_MAX_60HZ, RustPowerSubMode.fromId("eco_max_60hz"))
    }

    @Test
    fun playProjection_scalesProportionallyWithoutCropping() {
        val proj = NativeRustBridge.computePlayProjection(
            bufW = 640,
            bufH = 360,
            projW = 1280f,
            projH = 720f
        )
        assertEquals(4, proj.size)
        assertEquals(0.5f, proj[0], 0.001f)
        assertEquals(0.5f, proj[1], 0.001f)
        assertEquals(1280f, proj[2], 0.01f)
        assertEquals(720f, proj[3], 0.01f)

        val portrait = NativeRustBridge.computePlayProjection(540, 960, 1080f, 1920f)
        assertEquals(0.5f, portrait[0], 0.001f)
        assertEquals(0.5f, portrait[1], 0.001f)
    }

    @Test
    fun coopSmoothingAndChunkSwapAndStylusPredictionWorkCleanly() {
        // Co-op jitter + Catmull-Rom smoothing
        val rawPts = floatArrayOf(0f, 0f, 0.5f, 12f, 24f, 0.7f, 28f, 14f, 0.85f)
        val smoothed = NativeRustBridge.pushCoopJitterAndSmooth("peer_1", 1, "s_1", rawPts, flush = false)
        assertTrue(smoothed.size >= rawPts.size)

        // Chunk back-buffer staging & front swap
        val swapped = NativeRustBridge.stageChunkBackAndTrySwap(
            sliceId = 10L,
            generation = 2L,
            lodLevel = 0,
            cx = 0,
            cy = 0,
            chunkSpan = 512f,
            trySwap = true
        )
        assertTrue(swapped)

        // Stylus DirectByteBuffer ingestion & lookahead
        NativeRustBridge.resetStylusPredictionHistory()
        val p1 = NativeRustBridge.ingestStylusSampleDirect(100f, 100f, 0.5f, timestampMs = 1000L)
        val p2 = NativeRustBridge.ingestStylusSampleDirect(112f, 104f, 0.6f, timestampMs = 1008L)
        assertEquals(3, p1.size)
        assertEquals(3, p2.size)
        assertTrue("Predicted X should advance smoothly along stroke", p2[0] >= 112f)
        NativeRustBridge.resetStylusPredictionHistory()
    }

    @Test
    fun multiplayerSessionHolder_isSingletonAndPreservesBucketModels() {
        val engineA = MultiplayerSessionHolder.getOrCreate()
        val engineB = MultiplayerSessionHolder.getOrCreate()
        assertSame(engineA, engineB)
        engineA.updateAdaptiveLanTickHz(90)
        assertEquals(90, engineB.adaptiveLanTickHz)
        assertFalse(engineA.isHostingSessionActive())

        val cfg = BucketFillConfig(
            fillMode = BucketFillMode.GRADIENT,
            gradientType = BucketGradientType.SWEEP,
            gradientAngleDeg = 90f,
            gradientStops = listOf(
                GradientColorStop(0f, 0xFF00D2FFL, "s0"),
                GradientColorStop(0.5f, 0xFF00E676L, "s1"),
                GradientColorStop(1f, 0xFFFF3366L, "s2")
            )
        )
        assertEquals(BucketGradientType.SWEEP, cfg.gradientType)
        assertEquals(3, cfg.gradientStops.size)

        val stroke = DrawingStroke(
            tool = ToolType.BUCKET,
            points = listOf(StrokePoint(50f, 50f)),
            bucketOpacity = 0.75f,
            bucketFillModeName = BucketFillMode.GRADIENT.name,
            bucketGradientTypeName = BucketGradientType.SWEEP.name
        )
        assertEquals("SWEEP", stroke.bucketGradientTypeName)
        assertEquals(0.75f, stroke.bucketOpacity, 0.001f)
    }

    @Test
    fun rustJniExports_areAllWrappedInCatchUnwind() {
        val rustSrcDir = listOf(
            File("rust-core/src"),
            File("../rust-core/src")
        ).firstOrNull { it.isDirectory }
        assertNotNull("rust-core/src directory should exist", rustSrcDir)

        val jniFiles = listOf("jni_bridge.rs", "lib.rs").map { File(rustSrcDir!!, it) }
        val fnRegex = Regex("""pub\s+extern\s+"system"\s+fn\s+(Java_[A-Za-z0-9_]+)(?:<'[^>]+>)?\s*\(""")
        var checkedExports = 0
        for (f in jniFiles) {
            val txt = f.readText()
            val matches = fnRegex.findAll(txt).toList()
            for (i in matches.indices) {
                checkedExports++
                val start = matches[i].range.first
                val end = if (i + 1 < matches.size) matches[i + 1].range.first else txt.length
                val fnSlice = txt.substring(start, end)
                assertTrue(
                    "JNI export ${matches[i].groupValues[1]} in ${f.name} must use jni_catch / catch_unwind",
                    fnSlice.contains("jni_catch(") || fnSlice.contains("catch_unwind(")
                )
            }
        }
        assertTrue("Expected at least 30 JNI exports audited, got $checkedExports", checkedExports >= 30)
    }

    @Test
    fun gpuTierClassification_mapsEntryMidFlagshipCorrectly() {
        assertEquals(
            com.example.engine.GpuTier.LOW_ENTRY,
            com.example.engine.HardwareCapabilitiesEngine.classifyGpuTier(
                supportsVulkan = false,
                glesMajor = 2,
                gpuRenderer = "PowerVR Rogue GE8320",
                maxTextureSize = 2048,
                totalRamMb = 1800L,
                isLowRamDevice = true
            )
        )
        assertEquals(
            com.example.engine.GpuTier.MID,
            com.example.engine.HardwareCapabilitiesEngine.classifyGpuTier(
                supportsVulkan = true,
                glesMajor = 3,
                gpuRenderer = "Mali-G57 MC2",
                maxTextureSize = 4096,
                totalRamMb = 4096L,
                isLowRamDevice = false
            )
        )
        assertEquals(
            com.example.engine.GpuTier.HIGH_FLAGSHIP,
            com.example.engine.HardwareCapabilitiesEngine.classifyGpuTier(
                supportsVulkan = true,
                glesMajor = 3,
                gpuRenderer = "Adreno (TM) 740",
                maxTextureSize = 8192,
                totalRamMb = 8192L,
                isLowRamDevice = false
            )
        )
    }

    @Test
    fun studio3DTools_raycastSphericalSymmetryPaddingBucketDecimateWorkCleanly() {
        // Simple quad mesh on Z=0 plane from [-1,-1] to [1,1]
        val vertices = floatArrayOf(
            -1f, -1f, 0f,
            1f, -1f, 0f,
            1f, 1f, 0f,
            -1f, 1f, 0f
        )
        val uvs = floatArrayOf(
            0f, 0f,
            1f, 0f,
            1f, 1f,
            0f, 1f
        )
        val normals = floatArrayOf(
            0f, 0f, 1f,
            0f, 0f, 1f,
            0f, 0f, 1f,
            0f, 0f, 1f
        )
        val indices = intArrayOf(0, 1, 2, 0, 2, 3)

        val rayHit = NativeRustBridge.raycastMeshBvh(
            vertices = vertices,
            uvs = uvs,
            indices = indices,
            ox = 0.25f, oy = 0.25f, oz = 2f,
            dx = 0f, dy = 0f, dz = -1f
        )
        assertNotNull("BVH raycast should hit quad", rayHit)
        assertEquals(0.25f, rayHit!!.worldX, 0.02f)
        assertEquals(0.25f, rayHit.worldY, 0.02f)

        val w = 32
        val h = 32
        val argb = IntArray(w * h)
        val dirty = IntArray(4) { -1 }
        val painted = NativeRustBridge.paint3DSphericalArgb(
            targetArgb = argb,
            texW = w,
            texH = h,
            vertices = vertices,
            uvs = uvs,
            indices = indices,
            hitX = 0.6f,
            hitY = 0f,
            hitZ = 0f,
            worldRadius = 0.35f,
            argbColor = 0xFFFF0000.toInt(),
            opacity = 1f,
            hardness = 0.9f,
            isEraser = false,
            symMask = 1, // X symmetry mirrors hit at x = -0.6 too
            outDirtyRect = dirty
        )
        assertTrue("3D spherical paint should modify texels", painted)
        assertTrue("Right side near u=0.8 should be painted", (argb[16 * w + 25] ushr 24) > 0)
        assertTrue("Symmetric left side near u=0.2 should be painted", (argb[16 * w + 6] ushr 24) > 0)

        val padded = NativeRustBridge.applyUvSeamPaddingArgb(argb, w, h, radiusPx = 2)
        assertTrue("Seam padding should dilate border pixels", padded > 0)

        val fillBuf = IntArray(16 * 16) { 0xFF000000.toInt() }
        val filled = NativeRustBridge.bucketFillUvArgb(fillBuf, 16, 16, 4, 4, 0xFF00FF00.toInt(), tolerance = 10)
        assertTrue("UV bucket fill should fill region", filled)
        assertEquals(0xFF00FF00.toInt(), fillBuf[0])

        val gridVerts = FloatArray(100 * 3) { idx -> (idx % 10).toFloat() }
        val gridNrm = FloatArray(100 * 3) { idx -> if (idx % 3 == 2) 1f else 0f }
        val gridUv = FloatArray(100 * 2) { 0.5f }
        val gridIdx = IntArray(162 * 3) { i -> (i % 99) }
        val decimated = NativeRustBridge.decimateMeshForTier(gridVerts, gridNrm, gridUv, gridIdx, maxTriangles = 40)
        assertTrue("Decimated triangle count should respect budget", decimated.indices.size / 3 <= 40)
    }

    @Test
    fun threeFingerGestureMath_preventsAccidentalSwipeDownOnQuickTap() {
        val density = 3.0f
        // Slight 18px downward tremor during a fast 3-finger tap must classify as TAP, NOT SWIPE_DOWN
        val tapResult = MultiFingerGestureMath.classifyRelease(
            maxPointers = 3,
            elapsedMs = 190L,
            peakCentroidDxPx = 4f,
            peakCentroidDyPx = 22f,
            density = density
        )
        assertEquals(MultiFingerGesture.THREE_FINGER_TAP, tapResult)

        // Deliberate 3-finger swipe down (90dp * 3 = 270px over 240ms) classifies as SWIPE_DOWN
        val swipeResult = MultiFingerGestureMath.classifyRelease(
            maxPointers = 3,
            elapsedMs = 240L,
            peakCentroidDxPx = 8f,
            peakCentroidDyPx = 270f,
            density = density
        )
        assertEquals(MultiFingerGesture.THREE_FINGER_SWIPE_DOWN, swipeResult)

        // 2-finger tap
        val twoTap = MultiFingerGestureMath.classifyRelease(
            maxPointers = 2,
            elapsedMs = 150L,
            peakCentroidDxPx = 6f,
            peakCentroidDyPx = -9f,
            density = density
        )
        assertEquals(MultiFingerGesture.TWO_FINGER_TAP, twoTap)
    }

    @Test
    fun lanRecoveryVaultZip_compressesRoundtripAndDeduplicatesMergedStrokes() {
        val rawPayload = """{"hello":"kodanima","count":2}"""
        val zipped = NativeRustBridge.compressLanVaultZip(rawPayload)
        assertTrue("Zipped vault bytes should be non-empty", zipped.isNotEmpty())
        val unzipped = NativeRustBridge.decompressLanVaultZip(zipped)
        assertEquals(rawPayload, unzipped)

        val dupStroke = DrawingStroke(
            id = "stroke_dup",
            authorId = "peer_9",
            tool = ToolType.BRUSH,
            color = 0xFFFF3366L,
            brushSize = 14f,
            opacity = 0.9f,
            brushPresetId = 17,
            points = listOf(StrokePoint(10f, 12f, 0.7f, tiltX = 0.15f, orientationRad = 0.5f))
        )
        val newStroke = DrawingStroke(
            id = "stroke_new",
            authorId = "peer_9",
            tool = ToolType.BRUSH,
            color = 0xFF00E5FFL,
            brushSize = 20f,
            opacity = 0.85f,
            brushPresetId = 18,
            points = listOf(StrokePoint(30f, 40f, 0.9f))
        )

        val pendingOps = listOf(
            LanRecoveryVaultManager.PendingLanStrokeOp(frameIndex = 0, layerIndex = 0, isLocalLayer = false, stroke = dupStroke),
            LanRecoveryVaultManager.PendingLanStrokeOp(frameIndex = 0, layerIndex = 0, isLocalLayer = false, stroke = newStroke)
        )
        val hostProject = AnimationProject(
            name = "Coop Sync",
            frames = listOf(
                Frame(layers = listOf(Layer(strokes = listOf(dupStroke))))
            )
        )
        val (merged, applied) = LanRecoveryVaultManager.mergeRecoveredOpsIntoProject(hostProject, pendingOps)
        assertEquals(1, applied.size)
        assertEquals("stroke_new", applied[0].stroke.id)
        assertEquals(2, merged.frames[0].layers[0].strokes.size)
    }

    @Test
    fun customSixBrushes_andTroinhaBobModelsValidateCleanly() {
        assertEquals(20, BrushPreset.ALL_NATIVE_PRESETS.size)
        assertEquals(6, BrushPreset.CUSTOM_STUDIO_6_PRESETS.size)
        assertEquals(
            listOf("lorico", "tratico", "goiaba", "araca", "troinha", "bob"),
            BrushPreset.CUSTOM_STUDIO_6_PRESETS.map { it.dynamicParams.customBrushStyle }
        )
        assertEquals(8, BrushPreset.ARACA_WATERCOLOR_SHAPES.size)
        assertEquals(10, BrushPreset.BOB_SCENERY_SHAPES.size)

        val lorico = BrushPreset.findById(15)
        val tratico = BrushPreset.findById(16)
        val goiaba = BrushPreset.findById(17)
        val araca = BrushPreset.findById(18)
        val troinhaBase = BrushPreset.findById(19)
        val bobBase = BrushPreset.findById(20)
        assertEquals("lorico", lorico.dynamicParams.customBrushStyle)
        assertEquals("tratico", tratico.dynamicParams.customBrushStyle)
        assertEquals("goiaba", goiaba.dynamicParams.customBrushStyle)
        assertTrue(goiaba.dynamicParams.dualColorEnabled)
        assertEquals("araca", araca.dynamicParams.customBrushStyle)
        assertTrue(araca.dynamicParams.watercolorAutoDots)
        assertEquals("troinha", troinhaBase.dynamicParams.customBrushStyle)
        assertEquals("bob", bobBase.dynamicParams.customBrushStyle)

        val troinha = TroinhaCustomPreset(
            id = "t1",
            name = "Mix Arco-Íris",
            shortcutKeyCode = KeyEvent.KEYCODE_F9,
            shortcutCtrl = false,
            shortcutShift = true,
            dynamicParams = BrushDynamicParams(
                customBrushStyle = "troinha",
                multiColors = listOf(0xFFFF3366L, 0xFFFFD700L, 0xFF00E5FFL, 0xFF00E676L),
                multiColorMix = 0.72f,
                troinhaDiceSeed = 123456L,
                troinhaMixedMechanics = "lorico+dots"
            )
        )
        assertEquals(10, TroinhaCustomPreset.MAX_PRESETS)
        assertEquals("Shift+F9", troinha.formatShortcut())
        assertEquals(4, troinha.dynamicParams.multiColors.size)
        assertEquals("lorico+dots", troinha.dynamicParams.troinhaMixedMechanics)

        val bob = BobCustomPreset(
            id = "b1",
            name = "Pinheiro Neblina",
            dynamicParams = BrushDynamicParams(
                customBrushStyle = "bob",
                sceneryShapeIndex = 1,
                sceneryBlur = 0.4f,
                sceneryParticles = 0.7f
            )
        )
        assertEquals(10, BobCustomPreset.MAX_PRESETS)
        assertEquals(1, bob.dynamicParams.sceneryShapeIndex)

        val basic5 = BrushPreset.findById(1)
        val gPen = BrushPreset.findById(3)
        assertNotEquals(
            RustKritaBrushEngine.brushFingerprint(basic5),
            RustKritaBrushEngine.brushFingerprint(gPen)
        )
    }

    @Test
    fun shortcutRegistry_includesNewBrushStudioAndFunctionKeys() {
        val defaults = ShortcutRegistry.defaultMap()
        assertTrue(defaults.containsKey(ShortcutAction.TOOL_BRUSH))
        assertTrue(defaults.containsKey(ShortcutAction.OPEN_BRUSH_STUDIO))
        assertEquals(KeyEvent.KEYCODE_F4, defaults[ShortcutAction.OPEN_BRUSH_STUDIO]!!.keyCode)
        val codes = ShortcutRegistry.selectableQuickKeys.map { it.first }.toSet()
        assertTrue(codes.contains(KeyEvent.KEYCODE_F1))
        assertTrue(codes.contains(KeyEvent.KEYCODE_F4))
        assertTrue(codes.contains(KeyEvent.KEYCODE_F11))
        assertTrue(codes.contains(KeyEvent.KEYCODE_J))
        assertTrue(codes.contains(KeyEvent.KEYCODE_9))
    }
}
