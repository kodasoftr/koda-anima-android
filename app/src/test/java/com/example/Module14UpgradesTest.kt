package com.example

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.engine.FileImportExportManager
import com.example.engine.MultiplayerSessionHolder
import com.example.engine.MultiplayerStudioEngine
import com.example.engine.NativeRustBridge
import com.example.engine.PreferencesStorageManager
import com.example.model.AppLanguage
import com.example.model.AppPreferences
import com.example.model.BrushPreset
import com.example.model.BucketFillMode
import com.example.model.BucketGradientType
import com.example.model.DrawingStroke
import com.example.model.GradientColorStop
import com.example.model.I18nManager
import com.example.model.Layer
import com.example.model.RustPowerProfile
import com.example.model.RustPowerSubMode
import com.example.model.StrokePoint
import com.example.model.SymbolTransformToolMode
import com.example.model.ToolType
import com.example.viewmodel.KodanimaViewModel
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Module14UpgradesTest {

    @Test
    fun rustCoreHasZeroPanicsAndPreservesAllPowerProfiles() {
        val rustSrcDir = listOf(
            File("rust-core/src"),
            File("../rust-core/src")
        ).firstOrNull { it.isDirectory }
        assertNotNull("rust-core/src directory should exist", rustSrcDir)
        val rsFiles = rustSrcDir!!.listFiles { f -> f.isFile && f.extension == "rs" }.orEmpty()
        assertTrue("Expected Rust source files in rust-core/src", rsFiles.size >= 15)

        val forbiddenRegex = Regex("""\.(unwrap|expect)\(|panic!|unreachable!|todo!|unimplemented!""")
        rsFiles.forEach { file ->
            val text = file.readText()
            assertFalse(
                "Zero-panic violation in ${file.name}",
                forbiddenRegex.containsMatchIn(text)
            )
        }

        val orchestratorText = File(rustSrcDir, "module_orchestrator.rs").readText()
        assertTrue(orchestratorText.contains("PowerProfileMode::Eco"))
        assertTrue(orchestratorText.contains("PowerProfileMode::Normal"))
        assertTrue(orchestratorText.contains("PowerProfileMode::Turbo"))
    }

    @Test
    fun brushPresetsRetainLegacy12AndExpose14NativeWithPeachesHsv() {
        assertEquals(12, BrushPreset.ALL_12_PRESETS.size)
        assertTrue(BrushPreset.ALL_NATIVE_PRESETS.size >= 14)
        val peaches = BrushPreset.ALL_NATIVE_PRESETS.filter { it.id in 13..14 }
        assertEquals(2, peaches.size)
        assertTrue(peaches.any { it.dynamicParams.hueJitter > 0.05f })
    }

    @Test
    fun colorJitterArgbIsDeterministicAndRespectsZero() {
        val base = Color.argb(255, 220, 80, 60)
        assertEquals(
            base,
            NativeRustBridge.applyColorJitterArgb(base, 3, 42, 0f, 0f, 0f)
        )
        val a = NativeRustBridge.applyColorJitterArgb(base, 3, 42, 0.45f, 0.3f, 0.25f)
        val b = NativeRustBridge.applyColorJitterArgb(base, 3, 42, 0.45f, 0.3f, 0.25f)
        val c = NativeRustBridge.applyColorJitterArgb(base, 4, 42, 0.45f, 0.3f, 0.25f)
        assertEquals(a, b)
        assertEquals(255, Color.alpha(a))
        assertNotEquals(a, c)
    }

    @Test
    fun floodFillBoundedMaskClampsToRegionAndSupportsCancel() {
        val w = 32
        val h = 32
        val argb = IntArray(w * h) { Color.TRANSPARENT }
        // Draw closed square barrier x in 8..23, y in 8..23
        for (i in 8..23) {
            argb[8 * w + i] = Color.BLACK
            argb[23 * w + i] = Color.BLACK
            argb[i * w + 8] = Color.BLACK
            argb[i * w + 23] = Color.BLACK
        }
        val bounds = IntArray(4)
        val mask = NativeRustBridge.floodFillBoundedMaskOrNull(
            refArgb = argb,
            width = w,
            height = h,
            seedX = 15,
            seedY = 15,
            tolerance = 20,
            expandPx = 1,
            closeGapsPx = 0,
            outBounds = bounds
        )
        assertNotNull(mask)
        assertEquals(8, bounds[0])
        assertEquals(8, bounds[1])
        assertEquals(23, bounds[2])
        assertEquals(23, bounds[3])
        assertEquals(1.toByte(), mask!![15 * w + 15])
        assertEquals(0.toByte(), mask[2 * w + 2])

        // Out-of-bounds seed must safely return null
        assertNull(
            NativeRustBridge.floodFillBoundedMaskOrNull(
                argb, w, h, -1, 10, 20, 0, 0, IntArray(4)
            )
        )
    }

    @Test
    fun transformPointsAffine2DRotatesAndTranslatesAroundPivot() {
        val pts = floatArrayOf(110f, 100f)
        val out = NativeRustBridge.transformPointsAffine2D(
            pointsXy = pts,
            pivotX = 100f,
            pivotY = 100f,
            dx = 5f,
            dy = -5f,
            scaleX = 2f,
            scaleY = 2f,
            rotDeg = 90f
        )
        assertEquals(2, out.size)
        // (110-100)*2 = 20 along X rotated +90 deg -> (0, +20), plus pivot(100,100) + delta(5,-5) -> (105, 115)
        assertEquals(105f, out[0], 0.05f)
        assertEquals(115f, out[1], 0.05f)
    }

    @Test
    fun meshWarpArgbWorksAcross2x2To4x4Grids() {
        val src = IntArray(8 * 8) { Color.RED }
        for (gridN in listOf(2, 3, 4)) {
            val ctrl = FloatArray(gridN * gridN * 2)
            for (r in 0 until gridN) {
                for (c in 0 until gridN) {
                    val idx = (r * gridN + c) * 2
                    ctrl[idx] = (c.toFloat() / (gridN - 1)) * 16f
                    ctrl[idx + 1] = (r.toFloat() / (gridN - 1)) * 16f
                }
            }
            val warped = NativeRustBridge.meshWarpArgb(src, 8, 8, 16, 16, gridN, ctrl)
            assertNotNull("Expected warped buffer for ${gridN}x${gridN}", warped)
            assertEquals(16 * 16, warped!!.size)
            assertEquals(Color.RED, warped[8 * 16 + 8])
        }
    }

    @Test
    fun coopDoubleBufferStagingHoldsUntilTilesReady() {
        val author = "peer-1"
        val stroke = "stroke-abc"
        assertTrue(NativeRustBridge.reconcileCoopCommit(author, stroke, tilesReady = false))
        assertFalse(NativeRustBridge.reconcileCoopCommit(author, stroke, tilesReady = true))
    }

    @Test
    fun symbolFlyweightSharesMasterKeysAndCullsOffscreenInstances() {
        val items = listOf(
            NativeRustBridge.SymbolBoundsItem("inst_1", "sym_hero", 2, 100f, 100f, 220f, 220f),
            NativeRustBridge.SymbolBoundsItem("inst_2", "sym_hero", 2, 150f, 120f, 250f, 240f),
            NativeRustBridge.SymbolBoundsItem("inst_far", "sym_cloud", 0, 2400f, 2400f, 2600f, 2600f)
        )
        val plan = NativeRustBridge.planSymbolFlyweightAndCull(items, 0f, 0f, 1280f, 720f)
        assertEquals(setOf("inst_1", "inst_2"), plan.visibleInstanceIds)
        assertEquals(setOf("sym_hero#2"), plan.sharedMasterKeys)
        assertEquals(1, plan.culledCount)
    }

    @Test
    fun i18nCoversAll12LanguagesWithLocalizedModuleStrings() {
        AppLanguage.entries.forEach { lang ->
            val s = I18nManager.stringsFor(lang.code)
            assertEquals(lang.code, s.code)
            assertTrue(s.bucketConfigTitle.isNotBlank())
            assertTrue(s.brushesNativeTab.isNotBlank())
            assertTrue(s.onionLampModeLabel.isNotBlank())
            assertTrue(s.symbolMoveLabel.isNotBlank())
            assertTrue(s.meshDoneLabel.isNotBlank())
        }
        assertNotEquals(
            I18nManager.stringsFor("pt").bucketGradientLabel,
            I18nManager.stringsFor("en").bucketGradientLabel
        )
        assertNotEquals(
            I18nManager.stringsFor("en").onionLampModeLabel,
            I18nManager.stringsFor("ja").onionLampModeLabel
        )
    }

    @Test
    fun viewModelSupportsBucketModesMeshOnionLampAndSymbolModes() {
        val ctx: Context = ApplicationProvider.getApplicationContext()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(ctx)

        // Bucket Texture + Mesh 3x3 -> 4x4 -> Update Control Point -> Reset
        vm.setBucketTexturePattern("content://media/tex_01")
        assertEquals(BucketFillMode.TEXTURE, vm.uiState.value.bucketConfig.fillMode)
        vm.toggleTextureMeshEditMode(true)
        assertTrue(vm.uiState.value.bucketConfig.isTextureMeshEditActive)
        vm.setTextureMeshGridDensity(4)
        assertEquals(16, vm.uiState.value.bucketConfig.meshControlPoints.size)
        vm.updateTextureMeshControlPoint(5, 0.42f, 0.58f)
        assertEquals(0.42f, vm.uiState.value.bucketConfig.meshControlPoints[5].x, 0.001f)
        vm.resetTextureMesh()
        assertEquals(1f / 3f, vm.uiState.value.bucketConfig.meshControlPoints[5].x, 0.01f)
        vm.toggleTextureMeshEditMode(false)

        // Gradient Preset save + apply
        vm.updateBucketConfig(
            vm.uiState.value.bucketConfig.copy(
                fillMode = BucketFillMode.GRADIENT,
                gradientType = BucketGradientType.RADIAL,
                gradientAngleDeg = 45f
            )
        )
        vm.addBucketGradientPreset("Neon")
        val preset = vm.uiState.value.bucketConfig.savedGradientPresets.last()
        vm.updateBucketConfig(vm.uiState.value.bucketConfig.copy(fillMode = BucketFillMode.SOLID))
        vm.applyBucketGradientPreset(preset.id)
        assertEquals(BucketFillMode.GRADIENT, vm.uiState.value.bucketConfig.fillMode)
        assertEquals(BucketGradientType.RADIAL, vm.uiState.value.bucketConfig.gradientType)

        // Onion Lamp Mode (Out-of-Pegs) + counts + gradual toggle
        vm.toggleOnionLampMode(true)
        vm.updateOnionGhostTransform(-1, dx = 25f, dy = -12f, dRotDeg = 10f, scaleFactor = 1.2f)
        val ghost = vm.uiState.value.project.onionSkin.ghostOffsets[-1]
        assertNotNull(ghost)
        assertEquals(25f, ghost!!.offsetX, 0.01f)
        vm.toggleOnionLampMode(false)
        assertTrue(vm.uiState.value.project.onionSkin.ghostOffsets.isEmpty())
        vm.setOnionPrevNextCounts(4, 3)
        assertEquals(4, vm.uiState.value.project.onionSkin.prevFramesCount)
        assertEquals(3, vm.uiState.value.project.onionSkin.nextFramesCount)
        vm.setOnionGradualOpacity(false)
        vm.setOnionIndividualOpacity(true, 1, 0.65f)
        assertFalse(vm.uiState.value.project.onionSkin.gradualOpacity)
        assertEquals(0.65f, vm.uiState.value.project.onionSkin.prevIndividualOpacities[1], 0.01f)

        // Symbol transform tool mode
        vm.setSymbolTransformToolMode(SymbolTransformToolMode.ROTATE)
        assertTrue(vm.uiState.value.isSymbolTransformMode)
        assertEquals(SymbolTransformToolMode.ROTATE, vm.uiState.value.symbolTransformToolMode)
        vm.setSymbolTransformToolMode(SymbolTransformToolMode.NONE)
        assertFalse(vm.uiState.value.isSymbolTransformMode)

        // Eraser + Lasso selection clearing
        vm.addStrokeToCurrentLayer(
            DrawingStroke(
                tool = ToolType.PEN,
                points = listOf(StrokePoint(50f, 50f), StrokePoint(120f, 120f))
            )
        )
        vm.setLassoSelection(
            listOf(
                StrokePoint(20f, 20f),
                StrokePoint(160f, 20f),
                StrokePoint(160f, 160f),
                StrokePoint(20f, 160f)
            )
        )
        assertTrue(vm.uiState.value.activeSelection.isActive)
        vm.clearSelection()
        assertFalse(vm.uiState.value.activeSelection.isActive)
    }

    @Test
    fun powerSubModesCoverAll12OptionsThermalGuardAndPersistInPreferences() {
        assertEquals(12, RustPowerSubMode.entries.size)
        assertEquals(4, RustPowerSubMode.forProfile(RustPowerProfile.ECO).size)
        assertEquals(4, RustPowerSubMode.forProfile(RustPowerProfile.NORMAL).size)
        assertEquals(4, RustPowerSubMode.forProfile(RustPowerProfile.TURBO).size)

        // Verify thermal state throttle downgrade
        NativeRustBridge.setThermalState("COOL")
        val turboCool = JSONObject(NativeRustBridge.setPowerSubModeJson(RustPowerSubMode.TURBO_120HZ_FRONTBUF.id))
        assertEquals("TURBO", turboCool.getString("main_mode"))
        assertEquals("TURBO_120HZ_FRONTBUF", turboCool.getString("sub_mode"))
        assertEquals(120, turboCool.getInt("effective_fps_cap"))
        assertTrue(turboCool.getBoolean("front_buffer_enabled"))

        NativeRustBridge.setThermalState("CRITICAL")
        val turboCritical = JSONObject(NativeRustBridge.getPowerPolicyJson())
        assertEquals("CRITICAL", turboCritical.getString("thermal_state"))
        assertTrue(turboCritical.getInt("effective_fps_cap") <= 30)
        assertEquals("LITTLE_CORES_ONLY", turboCritical.getString("cpu_affinity"))
        assertFalse(turboCritical.getBoolean("front_buffer_enabled"))
        NativeRustBridge.setThermalState("COOL")

        // Verify PreferencesStorageManager persists rustPowerSubMode
        val ctx: Context = ApplicationProvider.getApplicationContext()
        val prefs = AppPreferences(
            rustPowerProfile = RustPowerProfile.ECO,
            rustPowerSubMode = RustPowerSubMode.ECO_MIN_24HZ
        )
        PreferencesStorageManager.savePreferences(ctx, prefs)
        val loaded = PreferencesStorageManager.loadPreferences(ctx)
        assertEquals(RustPowerSubMode.ECO_MIN_24HZ, loaded.rustPowerSubMode)
        assertEquals(RustPowerProfile.ECO, loaded.rustPowerProfile)
    }

    @Test
    fun bucketGradientSweepTextureAndMeshSerializeCleanlyInFileAndCoop() {
        val stopsArr = org.json.JSONArray().apply {
            put(JSONObject().apply { put("position", 0.0); put("color", 0xFF00D2FFL); put("id", "s0") })
            put(JSONObject().apply { put("position", 0.5); put("color", 0xFF00E676L); put("id", "s1") })
            put(JSONObject().apply { put("position", 1.0); put("color", 0xFFFF3366L); put("id", "s2") })
        }
        val bucketStroke = DrawingStroke(
            id = "bucket_test_1",
            tool = ToolType.BUCKET,
            color = 0xFF00D2FFL,
            brushSize = 1f,
            opacity = 1.0f,
            points = listOf(StrokePoint(200f, 150f)),
            bucketOpacity = 0.85f,
            bucketFillModeName = BucketFillMode.GRADIENT.name,
            bucketGradientTypeName = BucketGradientType.SWEEP.name,
            bucketGradientAngleDeg = 135f,
            bucketGradientStopsJson = stopsArr.toString(),
            bucketTextureUri = "content://media/custom_paper.png",
            bucketTextureScale = 1.45f,
            bucketTextureRotationDeg = 27.5f,
            bucketMeshGridDensity = 3,
            bucketMeshControlPoints = listOf(
                StrokePoint(0.1f, 0.1f),
                StrokePoint(0.5f, 0.15f),
                StrokePoint(0.9f, 0.1f)
            )
        )
        val layer = Layer(
            id = "layer_bucket_1",
            name = "Balde 1",
            isBucketLayer = true,
            strokes = listOf(bucketStroke)
        )

        // File JSON round-trip
        val layerJson = FileImportExportManager.layerToJson(layer)
        val parsedLayer = FileImportExportManager.jsonToLayer(layerJson)
        val parsedFileStroke = parsedLayer.strokes.first()
        assertEquals(0.85f, parsedFileStroke.bucketOpacity, 0.01f)
        assertEquals(BucketFillMode.GRADIENT.name, parsedFileStroke.bucketFillModeName)
        assertEquals(BucketGradientType.SWEEP.name, parsedFileStroke.bucketGradientTypeName)
        assertEquals(135f, parsedFileStroke.bucketGradientAngleDeg, 0.01f)
        val parsedFileStops = org.json.JSONArray(parsedFileStroke.bucketGradientStopsJson!!)
        assertEquals(3, parsedFileStops.length())
        assertEquals(0xFF00E676L, parsedFileStops.getJSONObject(1).getLong("color"))
        assertEquals("content://media/custom_paper.png", parsedFileStroke.bucketTextureUri)
        assertEquals(1.45f, parsedFileStroke.bucketTextureScale, 0.01f)
        assertEquals(27.5f, parsedFileStroke.bucketTextureRotationDeg, 0.01f)
        assertEquals(3, parsedFileStroke.bucketMeshGridDensity)
        assertEquals(3, parsedFileStroke.bucketMeshControlPoints?.size)
        assertEquals(0.5f, parsedFileStroke.bucketMeshControlPoints!![1].x, 0.001f)

        // Co-op JSON round-trip
        val engine = MultiplayerSessionHolder.getOrCreate()
        val coopJson = engine.strokeToJson(bucketStroke)
        val parsedCoopStroke = engine.parseStrokeFromJson(coopJson)
        assertEquals(0.85f, parsedCoopStroke.bucketOpacity, 0.01f)
        assertEquals(BucketFillMode.GRADIENT.name, parsedCoopStroke.bucketFillModeName)
        assertEquals(BucketGradientType.SWEEP.name, parsedCoopStroke.bucketGradientTypeName)
        assertEquals(135f, parsedCoopStroke.bucketGradientAngleDeg, 0.01f)
        val parsedCoopStops = org.json.JSONArray(parsedCoopStroke.bucketGradientStopsJson!!)
        assertEquals(3, parsedCoopStops.length())
        assertEquals("content://media/custom_paper.png", parsedCoopStroke.bucketTextureUri)
        assertEquals(3, parsedCoopStroke.bucketMeshGridDensity)
        assertEquals(3, parsedCoopStroke.bucketMeshControlPoints?.size)
    }

    @Test
    fun remoteInsertLayerAtPlacesBucketBelowLineArtAndPreservesPlayAndCoop() {
        val ctx: Context = ApplicationProvider.getApplicationContext()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(ctx)

        val initialLayerCount = vm.uiState.value.project.frames[0].layers.size
        val bucketLayer = Layer(
            id = "remote_bucket_layer",
            name = "Balde",
            isBucketLayer = true
        )
        vm.applyRemoteInsertLayerAt(
            frameIndex = 0,
            insertAt = 0,
            layer = bucketLayer,
            isLocalLayer = false
        )
        val layersAfter = vm.uiState.value.project.frames[0].layers
        assertEquals(initialLayerCount + 1, layersAfter.size)
        assertEquals("remote_bucket_layer", layersAfter[0].id)
        assertTrue(layersAfter[0].isBucketLayer)

        // Play buffer projection never crops project dimensions
        val playProj = NativeRustBridge.computePlayProjection(640, 360, 1280f, 720f)
        assertEquals(4, playProj.size)
        assertEquals(0.5f, playProj[0], 0.001f)
        assertEquals(0.5f, playProj[1], 0.001f)
        assertEquals(1280f, playProj[2], 0.01f)
        assertEquals(720f, playProj[3], 0.01f)

        // Co-op Catmull-Rom smoothing produces smooth interpolated points
        val rawPts = floatArrayOf(0f, 0f, 0.5f, 10f, 20f, 0.6f, 20f, 10f, 0.8f)
        val smoothed = NativeRustBridge.pushCoopJitterAndSmooth("peer_a", 1, "s_1", rawPts, flush = false)
        assertTrue("Smoothed spline should have more points than raw", smoothed.size >= rawPts.size)

        // Singleton MultiplayerSessionHolder keeps host engine alive across ViewModel lifecycles
        assertSame(MultiplayerSessionHolder.getOrCreate(), MultiplayerSessionHolder.getOrCreate())
    }
}
