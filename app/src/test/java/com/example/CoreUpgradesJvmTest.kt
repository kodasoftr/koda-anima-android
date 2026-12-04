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
}
