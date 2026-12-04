package com.example

import com.example.engine.MultiplayerSessionHolder
import com.example.engine.NativeRustBridge
import com.example.model.BucketFillConfig
import com.example.model.BucketFillMode
import com.example.model.BucketGradientType
import com.example.model.DrawingStroke
import com.example.model.GradientColorStop
import com.example.model.RustPowerProfile
import com.example.model.RustPowerSubMode
import com.example.model.StrokePoint
import com.example.model.ToolType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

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
}
