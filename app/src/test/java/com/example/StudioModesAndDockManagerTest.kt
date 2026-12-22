package com.example

import com.example.engine.NativeRustBridge
import com.example.engine.WorkspaceDockController
import com.example.model.DockRegion
import com.example.model.WorkspaceUiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StudioModesAndDockManagerTest {

    @Test
    fun factoryProfiles_areStrictlyIsolated_noClipPanelsLeaked() {
        val tony = WorkspaceDockController.parseLayout(
            "TONY_MODE",
            NativeRustBridge.defaultDockLayoutJson("TONY_MODE", 1280f, 720f)
        )
        val clip = WorkspaceDockController.parseLayout(
            "CLIP_MODE",
            NativeRustBridge.defaultDockLayoutJson("CLIP_MODE", 1280f, 720f)
        )
        val neo = WorkspaceDockController.parseLayout(
            "CLIP_NEX",
            NativeRustBridge.defaultDockLayoutJson("CLIP_NEX", 800f, 420f)
        )
        val flax = WorkspaceDockController.parseLayout(
            "FLAX_NEO",
            NativeRustBridge.defaultDockLayoutJson("FLAX_NEO", 1280f, 720f)
        )

        val clipIds = clip.panels.map { it.id }.toSet()
        assertTrue(tony.panels.none { it.id in clipIds })
        assertTrue(neo.panels.none { it.id in clipIds })
        assertTrue(flax.panels.none { it.id in clipIds })

        assertTrue(tony.panels.any { it.id == "tony_node_view" })
        assertTrue(clip.panels.any { it.id == "clip_layer_prop" })
        assertTrue(neo.panels.any { it.id == "neo_frames_viewer" })
        assertTrue(neo.panel("neo_layers_drawer")?.collapsed == true)
        assertTrue(flax.panels.any { it.id == "flax_properties" })
        assertEquals("Clip Neo", WorkspaceUiTheme.CLIP_NEX.labelPt)
    }

    @Test
    fun dockClamping_respectsPhoneTabletAndDesktopBounds() {
        listOf(360f to 640f, 800f to 600f, 1280f to 720f).forEach { (vw, vh) ->
            listOf("TONY_MODE", "CLIP_MODE", "CLIP_NEX", "FLAX_NEO").forEach { pid ->
                val raw = NativeRustBridge.defaultDockLayoutJson(pid, vw, vh)
                val layout = WorkspaceDockController.parseLayout(pid, raw)
                assertTrue("$pid left=${layout.leftDockDp} vw=$vw", layout.leftDockDp <= vw * 0.5f)
                assertTrue("$pid right=${layout.rightDockDp} vw=$vw", layout.rightDockDp <= vw * 0.5f)
                assertTrue("$pid bottom=${layout.bottomDockDp} vh=$vh", layout.bottomDockDp <= vh * 0.5f)
                layout.panels.forEach { p ->
                    assertTrue(p.floatX >= 4f)
                    assertTrue(p.floatY >= 4f)
                    assertTrue(p.floatW >= 140f)
                    assertTrue(p.floatH >= 120f)
                }
            }
        }
    }

    @Test
    fun dockMutations_collapseFloatResizeAndResetFactory() {
        val initialJson = NativeRustBridge.defaultDockLayoutJson("TONY_MODE", 1000f, 600f)

        val collapsedJson = NativeRustBridge.dispatchDockActionJson(
            "TONY_MODE", initialJson, "TOGGLE_COLLAPSE", "tony_node_view", "", 0f, 0f, 1000f, 600f
        )
        val collapsed = WorkspaceDockController.parseLayout("TONY_MODE", collapsedJson)
        assertTrue(collapsed.panel("tony_node_view")?.collapsed == true)
        assertEquals(DockRegion.COLLAPSED_EDGE, collapsed.panel("tony_node_view")?.region)

        val restoredJson = NativeRustBridge.dispatchDockActionJson(
            "TONY_MODE", collapsedJson, "TOGGLE_COLLAPSE", "tony_node_view", "", 0f, 0f, 1000f, 600f
        )
        val restored = WorkspaceDockController.parseLayout("TONY_MODE", restoredJson)
        assertFalse(restored.panel("tony_node_view")?.collapsed == true)
        assertEquals(DockRegion.RIGHT, restored.panel("tony_node_view")?.region)

        val floatedJson = NativeRustBridge.dispatchDockActionJson(
            "TONY_MODE", restoredJson, "MOVE_REGION", "tony_node_view", "FLOATING", 0f, 0f, 1000f, 600f
        )
        val movedFloatJson = NativeRustBridge.dispatchDockActionJson(
            "TONY_MODE", floatedJson, "MOVE_FLOATING", "tony_node_view", "FLOATING", 40f, 25f, 1000f, 600f
        )
        val resizedJson = NativeRustBridge.dispatchDockActionJson(
            "TONY_MODE", movedFloatJson, "RESIZE_RIGHT_DOCK", "", "RIGHT", 30f, 0f, 1000f, 600f
        )
        val resized = WorkspaceDockController.parseLayout("TONY_MODE", resizedJson)
        assertEquals(DockRegion.FLOATING, resized.panel("tony_node_view")?.region)
        assertTrue(resized.rightDockDp > restored.rightDockDp)

        val resetJson = NativeRustBridge.dispatchDockActionJson(
            "TONY_MODE", resizedJson, "RESET_FACTORY", "", "", 0f, 0f, 1000f, 600f
        )
        val reset = WorkspaceDockController.parseLayout("TONY_MODE", resetJson)
        assertEquals(DockRegion.RIGHT, reset.panel("tony_node_view")?.region)
    }

    @Test
    fun themeTokens_produceAccessibleContrastForLightAndDarkThemes() {
        val brightAccentTokens = NativeRustBridge.resolveThemeTokens(
            bg = 0xFF14161AL,
            panel = 0xFF22252BL,
            accent = 0xFFFFD166L,
            text = 0xFFF2F2F7L,
            isLight = false
        )
        assertEquals(0xFF101216L, brightAccentTokens.accentFg)

        val darkAccentLightTheme = NativeRustBridge.resolveThemeTokens(
            bg = 0xFFF0F2F5L,
            panel = 0xFFFFFFFFL,
            accent = 0xFF1E3A8AL,
            text = 0xFF14161AL,
            isLight = true
        )
        assertEquals(0xFFFFFFFFL, darkAccentLightTheme.accentFg)
        assertNotEquals(darkAccentLightTheme.bg, darkAccentLightTheme.panel)
    }

    @Test
    fun modeEngines_linkedSwatchScreentoneCloseGapFlaxEffectsAndTweens() {
        // 1. Linked palette preserves alpha while replacing matching RGB
        val colors = intArrayOf(0x803E6BA8.toInt(), 0xFF141418.toInt())
        val updated = NativeRustBridge.propagateLinkedSwatchArgb(
            strokeColors = colors,
            oldArgb = 0xFF3E6BA8.toInt(),
            newArgb = 0xFFE5484D.toInt()
        )
        assertEquals(0x80E5484D.toInt(), updated[0])
        assertEquals(0xFF141418.toInt(), updated[1])

        // 2. Screentone dot mask respects density bounds
        assertFalse(NativeRustBridge.evalScreentoneDotMask(10f, 10f, 60f, 45f, 0f))
        assertTrue(NativeRustBridge.evalScreentoneDotMask(10f, 10f, 60f, 45f, 1f))
        assertFalse(NativeRustBridge.evalScreentoneDotMask(Float.NaN, 10f, 60f, 45f, 0.5f))

        // 3. Close gap mapping monotonically clamped
        assertEquals(0, NativeRustBridge.closeGapLevelToPx(-3))
        assertEquals(0, NativeRustBridge.closeGapLevelToPx(0))
        assertTrue(NativeRustBridge.closeGapLevelToPx(5) > NativeRustBridge.closeGapLevelToPx(2))

        // 4. Flax Color Effects (Alpha / Tint / Brightness) & Tween easing safety
        val alphaFx = NativeRustBridge.applyFlaxColorEffectArgb(0xFFFF0000.toInt(), 1, 0.5f, 0xFF0000FF.toInt())
        assertEquals(0x80, (alphaFx ushr 24) and 0xFF)
        val tintFx = NativeRustBridge.applyFlaxColorEffectArgb(0xFFFF0000.toInt(), 2, 1f, 0xFF00FF00.toInt())
        assertEquals(0x00FF00, tintFx and 0x00FFFFFF)
        val ease = NativeRustBridge.evalFlaxTweenProgress(0.5f, 2, 0.2f)
        assertTrue(ease in 0f..1f)
        assertEquals(0f, NativeRustBridge.evalFlaxTweenProgress(Float.NaN, 1, 0f), 1e-4f)
    }

    @Test
    fun rapidModeSwitchCycle_withCorruptMismatchedAndZeroViewports_neverFails() {
        val sequence = listOf("TONY_MODE", "CLIP_MODE", "CLIP_NEX", "FLAX_NEO", "KODANIMA_MOD", "TONY_MODE")
        val clipFactoryJson = NativeRustBridge.defaultDockLayoutJson("CLIP_MODE", 1280f, 720f)
        val badInputs = listOf(
            "",
            "{not-valid-json",
            """{"profile":"TONY_MODE","panels":[]}""",
            """{"profile":"TONY_MODE","panels":[{"id":"x","size_dp":-5,"min_size_dp":0,"max_size_dp":100}]}""",
            clipFactoryJson // profile mismatch when switching to non-CLIP_MODE
        )
        val viewports = listOf(0f to 0f, -10f to -20f, Float.NaN to 400f, 360f to 640f, 1280f to 720f)

        repeat(5) { round ->
            sequence.forEachIndexed { idx, pid ->
                val raw = badInputs[(round + idx) % badInputs.size]
                val (vw, vh) = viewports[(round + idx) % viewports.size]
                val respJson = NativeRustBridge.switchWorkspaceProfileJson(pid, raw, vw, vh)
                val resp = org.json.JSONObject(respJson)
                assertTrue("ok must be true for $pid", resp.optBoolean("ok"))
                val layoutObj = resp.getJSONObject("layout")
                val layout = WorkspaceDockController.parseLayout(pid, layoutObj.toString())
                assertTrue("panels must be non-empty for $pid", layout.panels.isNotEmpty())
                if (raw == clipFactoryJson && pid != "CLIP_MODE") {
                    assertTrue("mismatched profile must fallback for $pid", resp.optBoolean("used_fallback"))
                    assertTrue("must not leak clip panels into $pid", layout.panels.none { it.id.startsWith("clip_") })
                }
                if (raw.startsWith("{not") || raw.contains("panels\":[]") || raw.contains("size_dp\":-5")) {
                    assertTrue("corrupt JSON must fallback for $pid", resp.optBoolean("used_fallback"))
                }
                // Theme tokens remain finite/valid during every switch
                val tokens = NativeRustBridge.resolveThemeTokens(0xFF1A1C20L, 0xFF262930L, 0xFF4FA3FFL, 0xFFF2F2F7L, false)
                assertNotEquals(tokens.bg, tokens.accent)
            }
        }
    }

    @Test
    fun compactViewport_enforcesCombinedSideDockSumCap() {
        val vw = 360f
        val vh = 640f
        listOf(
            "TONY_MODE" to 34f,
            "CLIP_MODE" to 30f,
            "FLAX_NEO" to 54f
        ).forEach { (pid, railReserve) ->
            val inflatedJson = NativeRustBridge.dispatchDockActionJson(
                pid,
                NativeRustBridge.defaultDockLayoutJson(pid, vw, vh),
                "RESIZE_RIGHT_DOCK",
                "",
                "RIGHT",
                500f,
                0f,
                vw,
                vh
            )
            val layout = WorkspaceDockController.parseLayout(pid, inflatedJson)
            val remainingCanvas = vw - layout.leftDockDp - layout.rightDockDp - railReserve
            assertTrue(
                "$pid remainingCanvas=$remainingCanvas (left=${layout.leftDockDp}, right=${layout.rightDockDp})",
                remainingCanvas >= 80f
            )
        }
    }

    @Test
    fun canonicalTools_areUniquePerProfile_andMapToRealToolTypes() {
        val validBaseTools = com.example.model.ToolType.entries.map { it.name }.toSet()
        listOf("TONY_MODE", "CLIP_MODE", "CLIP_NEX", "FLAX_NEO").forEach { pid ->
            val catalog = NativeRustBridge.getToolCatalog(pid)
            assertTrue("$pid catalog non-empty", catalog.isNotEmpty())
            assertEquals("$pid tool ids must be unique", catalog.size, catalog.map { it.id }.toSet().size)
            catalog.forEach { entry ->
                assertTrue("$pid/${entry.id} -> ${entry.baseTool} missing in ToolType", entry.baseTool in validBaseTools)
                val setJson = org.json.JSONObject(NativeRustBridge.setActiveToolJson(pid, entry.id))
                assertTrue(setJson.optBoolean("ok"))
                assertEquals(entry.id, setJson.optString("id"))
                assertEquals(entry.id, NativeRustBridge.getActiveToolId(pid))
            }
            // Invalid foreign tool falls back cleanly to a tool in this profile
            val fb = org.json.JSONObject(NativeRustBridge.setActiveToolJson(pid, "nonexistent_foreign_tool"))
            assertTrue(fb.optString("id") in catalog.map { it.id }.toSet())
        }

        // Verify per-profile isolation: setting Flax's "oval" does not affect Clip Mode or Tony Mode
        NativeRustBridge.setActiveToolJson("CLIP_MODE", "fill")
        NativeRustBridge.setActiveToolJson("TONY_MODE", "contour")
        NativeRustBridge.setActiveToolJson("FLAX_NEO", "oval")
        assertEquals("fill", NativeRustBridge.getActiveToolId("CLIP_MODE"))
        assertEquals("contour", NativeRustBridge.getActiveToolId("TONY_MODE"))
        assertEquals("oval", NativeRustBridge.getActiveToolId("FLAX_NEO"))
    }

    @Test
    fun keymapManager_isIsolatedPerProfile_andMatchesOfficialShortcuts() {
        val tonyCutter = NativeRustBridge.resolveKeymapAction("TONY_MODE", "ALT+T")
        assertTrue(tonyCutter.ok)
        assertEquals("cutter", tonyCutter.actionId)

        val tonyForeign = NativeRustBridge.resolveKeymapAction("TONY_MODE", "F6")
        assertFalse("F6 must not leak into TONY_MODE", tonyForeign.ok)

        val clipDeselect = NativeRustBridge.resolveKeymapAction("CLIP_MODE", "CTRL+D")
        assertTrue(clipDeselect.ok)
        assertEquals("deselect", clipDeselect.actionId)

        val clipInvert = NativeRustBridge.resolveKeymapAction("CLIP_MODE", "CTRL+SHIFT+I")
        assertTrue(clipInvert.ok)
        assertEquals("invert_selection", clipInvert.actionId)

        val neoPlay = NativeRustBridge.resolveKeymapAction("CLIP_NEX", "SPACE")
        assertTrue(neoPlay.ok)
        assertEquals("play_pause", neoPlay.actionId)

        val flaxF5 = NativeRustBridge.resolveKeymapAction("FLAX_NEO", "F5")
        val flaxF6 = NativeRustBridge.resolveKeymapAction("FLAX_NEO", "F6")
        val flaxF7 = NativeRustBridge.resolveKeymapAction("FLAX_NEO", "F7")
        val flaxQ = NativeRustBridge.resolveKeymapAction("FLAX_NEO", "Q")
        val flaxM = NativeRustBridge.resolveKeymapAction("FLAX_NEO", "M")
        assertTrue(flaxF5.ok)
        assertTrue(flaxF6.ok)
        assertTrue(flaxF7.ok)
        assertTrue(flaxQ.ok)
        assertTrue(flaxM.ok)
        assertFalse("CTRL+SHIFT+I must not leak into CLIP_NEX", NativeRustBridge.resolveKeymapAction("CLIP_NEX", "CTRL+SHIFT+I").ok)
    }

    @Test
    fun selectionEngine_shapesExpandShrinkFlipAndNanSafety() {
        val rect = NativeRustBridge.buildSelectionShapePolygon("RECT", 10f, 20f, 110f, 80f, 12)
        assertEquals(10, rect.size) // closed 4-vertex rect + closing vertex * (x, y)

        val ellipse = NativeRustBridge.buildSelectionShapePolygon("ELLIPSE", 0f, 0f, 100f, 60f, 16)
        assertEquals(34, ellipse.size) // closed 16-segment ellipse (17 * 2)

        // Degenerate zero-size and NaN inputs return empty safely
        assertEquals(0, NativeRustBridge.buildSelectionShapePolygon("RECT", 10f, 10f, 10f, 10f, 8).size)
        assertEquals(0, NativeRustBridge.buildSelectionShapePolygon("ELLIPSE", Float.NaN, 0f, 50f, 50f, 12).size)

        // Expand increases span, shrink decreases span without collapsing below 1px radius
        val spanX = { pts: FloatArray ->
            val xs = (pts.indices step 2).map { pts[it] }
            (xs.maxOrNull() ?: 0f) - (xs.minOrNull() ?: 0f)
        }
        val origSpan = spanX(rect)
        val expanded = NativeRustBridge.expandShrinkSelectionPolygon(rect, 6f)
        assertTrue("expanded span must exceed original", spanX(expanded) > origSpan + 5f)
        val shrunk = NativeRustBridge.expandShrinkSelectionPolygon(rect, -8f)
        assertTrue("shrunk span must be smaller than original", spanX(shrunk) < origSpan - 5f)
        val ultraShrunk = NativeRustBridge.expandShrinkSelectionPolygon(rect, -500f)
        assertTrue("ultra-shrunk polygon must keep non-zero radius", spanX(ultraShrunk) >= 1.5f)

        // Flip H & V preserve symmetry around centroid (60, 50)
        val flippedH = NativeRustBridge.flipSelectionPolygon(rect, flipX = true, pivotX = 60f, pivotY = 50f)
        assertEquals(rect[0], flippedH[2], 0.01f)
        assertEquals(rect[2], flippedH[0], 0.01f)
        val flippedV = NativeRustBridge.flipSelectionPolygon(rect, flipX = false, pivotX = 60f, pivotY = 50f)
        assertEquals(rect[1], flippedV[5], 0.01f)
        assertEquals(rect[5], flippedV[1], 0.01f)
    }

    @Test
    fun modeEngineHelpers_tonyPaintModesAndClipAreaScaling() {
        // Tony Paint (0) applies always; Repaint (1) and Unpaint (2) require existing fill alpha > 12
        assertTrue(NativeRustBridge.tonyPaintModeApplies(0, 0))
        assertTrue(NativeRustBridge.tonyPaintModeApplies(0, 255))
        assertFalse(NativeRustBridge.tonyPaintModeApplies(1, 0))
        assertFalse(NativeRustBridge.tonyPaintModeApplies(1, 12))
        assertTrue(NativeRustBridge.tonyPaintModeApplies(1, 13))
        assertFalse(NativeRustBridge.tonyPaintModeApplies(2, 5))
        assertTrue(NativeRustBridge.tonyPaintModeApplies(2, 200))

        // Clip Area Scaling clamped to [-8, 12]
        assertEquals(-8, NativeRustBridge.clipEffectiveFillExpandPx(-25))
        assertEquals(0, NativeRustBridge.clipEffectiveFillExpandPx(0))
        assertEquals(4, NativeRustBridge.clipEffectiveFillExpandPx(4))
        assertEquals(12, NativeRustBridge.clipEffectiveFillExpandPx(99))
    }

    @Test
    fun dockSnapZones_computeEdgesAndClampedBounds_acrossViewports() {
        val viewports = listOf(360f to 640f, 800f to 420f, 1280f to 720f)
        viewports.forEach { (vw, vh) ->
            val left = NativeRustBridge.computeDockSnapZone("FLAX_NEO", "flax_properties", 12f, vh * 0.5f, vw, vh)
            val right = NativeRustBridge.computeDockSnapZone("FLAX_NEO", "flax_properties", vw - 12f, vh * 0.5f, vw, vh)
            val top = NativeRustBridge.computeDockSnapZone("FLAX_NEO", "flax_timeline", vw * 0.5f, 20f, vw, vh)
            val bottom = NativeRustBridge.computeDockSnapZone("FLAX_NEO", "flax_timeline", vw * 0.5f, vh - 12f, vw, vh)
            val center = NativeRustBridge.computeDockSnapZone("FLAX_NEO", "flax_properties", vw * 0.5f, vh * 0.5f, vw, vh)

            assertEquals("LEFT", left.zone)
            assertEquals("RIGHT", right.zone)
            assertEquals("TOP", top.zone)
            assertEquals("BOTTOM", bottom.zone)
            assertEquals("FLOATING", center.zone)

            listOf(left, right, top, bottom, center).forEach { snap ->
                assertTrue("previewW=${snap.previewWDp} must be > 0", snap.previewWDp > 0f)
                assertTrue("previewH=${snap.previewHDp} must be > 0", snap.previewHDp > 0f)
                assertTrue("previewX=${snap.previewXDp} must be >= 0", snap.previewXDp >= 0f)
                assertTrue("previewY=${snap.previewYDp} must be >= 0", snap.previewYDp >= 0f)
                assertTrue("previewX+W must fit viewport", snap.previewXDp + snap.previewWDp <= vw + 2f)
                assertTrue("previewY+H must fit viewport", snap.previewYDp + snap.previewHDp <= vh + 2f)
            }
        }
    }

    @Test
    fun dockSnapDrop_worksIdenticallyAcrossAllFourModes_includingFlaxNeo() {
        val targets = listOf(
            "TONY_MODE" to "tony_node_view",
            "CLIP_MODE" to "clip_layers",
            "CLIP_NEX" to "neo_layers_drawer",
            "FLAX_NEO" to "flax_properties"
        )
        val vw = 1000f
        val vh = 600f
        targets.forEach { (profileId, panelId) ->
            var json = NativeRustBridge.defaultDockLayoutJson(profileId, vw, vh)

            // Snap LEFT
            json = NativeRustBridge.dispatchDockActionJson(profileId, json, "SNAP_DROP", panelId, "FLOATING", 10f, vh * 0.5f, vw, vh)
            assertEquals("$profileId/$panelId LEFT", DockRegion.LEFT, WorkspaceDockController.parseLayout(profileId, json).panel(panelId)?.region)

            // Snap TOP
            json = NativeRustBridge.dispatchDockActionJson(profileId, json, "SNAP_DROP", panelId, "FLOATING", vw * 0.5f, 16f, vw, vh)
            assertEquals("$profileId/$panelId TOP", DockRegion.TOP, WorkspaceDockController.parseLayout(profileId, json).panel(panelId)?.region)

            // Snap BOTTOM
            json = NativeRustBridge.dispatchDockActionJson(profileId, json, "SNAP_DROP", panelId, "FLOATING", vw * 0.5f, vh - 12f, vw, vh)
            assertEquals("$profileId/$panelId BOTTOM", DockRegion.BOTTOM, WorkspaceDockController.parseLayout(profileId, json).panel(panelId)?.region)

            // Snap FLOATING (center)
            json = NativeRustBridge.dispatchDockActionJson(profileId, json, "SNAP_DROP", panelId, "FLOATING", vw * 0.5f, vh * 0.5f, vw, vh)
            assertEquals("$profileId/$panelId FLOATING", DockRegion.FLOATING, WorkspaceDockController.parseLayout(profileId, json).panel(panelId)?.region)

            // Snap RIGHT
            json = NativeRustBridge.dispatchDockActionJson(profileId, json, "SNAP_DROP", panelId, "FLOATING", vw - 10f, vh * 0.5f, vw, vh)
            assertEquals("$profileId/$panelId RIGHT", DockRegion.RIGHT, WorkspaceDockController.parseLayout(profileId, json).panel(panelId)?.region)
        }
    }

    @Test
    fun threeWheelThemeTokens_produceAccessibleContrast_forDarkAndLight() {
        val dark = NativeRustBridge.resolveThreeWheelThemeTokens(
            bgArgb = 0xFF12141AL,
            panelArgb = 0xFF1D2028L,
            accentArgb = 0xFFFFC857L
        )
        assertEquals(0xFF101216L, dark.accentFg)
        assertEquals(0xFF12141AL, dark.bg)
        assertEquals(0xFF1D2028L, dark.panel)
        assertEquals(0xFFF2F4F8L, dark.text)

        val light = NativeRustBridge.resolveThreeWheelThemeTokens(
            bgArgb = 0xFFF4F6FAL,
            panelArgb = 0xFFFFFFFFL,
            accentArgb = 0xFF1D4ED8L
        )
        assertEquals(0xFFFFFFFFL, light.accentFg)
        assertEquals(0xFF14171EL, light.text)
        assertNotEquals(light.text, light.bg)
    }

    @Test
    fun brushTipCache_scalesSpacingProportionally_andCachesSquareMasks() {
        val tiny = NativeRustBridge.computeBrushDabSpacingPx(1f, 0.22f)
        val medium = NativeRustBridge.computeBrushDabSpacingPx(16f, 0.22f)
        val large = NativeRustBridge.computeBrushDabSpacingPx(64f, 0.22f)
        assertTrue("tiny spacing must clamp >= 1.25f", tiny >= 1.25f)
        assertTrue("spacing must scale monotonically", large > medium && medium > tiny)
        assertTrue("NaN radius must fall back cleanly", NativeRustBridge.computeBrushDabSpacingPx(Float.NaN, 0.22f) >= 1.25f)

        val (side1, mask1) = NativeRustBridge.getCachedBrushTipMask(radiusPx = 8f, hardness = 0.8f, shapeId = 0, angleRad = 0f)
        val (side2, mask2) = NativeRustBridge.getCachedBrushTipMask(radiusPx = 8f, hardness = 0.8f, shapeId = 0, angleRad = 0f)
        assertTrue(side1 >= 3)
        assertEquals(side1 * side1, mask1.size)
        assertEquals(side1, side2)
        // Cached hit returns identical backing instance in fallback mirror
        assertTrue(mask1 === mask2)
        // Center pixel is opaque, corner pixel is transparent
        val center = (side1 / 2) * side1 + (side1 / 2)
        assertTrue((mask1[center].toInt() and 0xFF) > 200)
        assertEquals(0, mask1[0].toInt() and 0xFF)
    }

    @Test
    fun newPcThemes_pretoOledAndCinzaClaro_resolveDistinctAccessibleTokens() {
        val oled = com.example.model.KodanimaTheme.PRETO_OLED
        val oledTokens = NativeRustBridge.resolveThemeTokens(
            bg = oled.bg,
            panel = oled.panel,
            accent = oled.accent,
            text = oled.text,
            isLight = oled.isLight
        )
        assertEquals(0xFF000000L, oledTokens.bg)
        assertNotEquals(0xFF000000L, oledTokens.header)
        assertNotEquals(0xFF000000L, oledTokens.panelAlt)
        assertNotEquals(0xFF000000L, oledTokens.border)
        assertNotEquals(oledTokens.bg, oledTokens.accent)

        val gray = com.example.model.KodanimaTheme.CINZA_CLARO_PC
        assertTrue("CINZA_CLARO_PC must be marked light", gray.isLight)
        val grayTokens = NativeRustBridge.resolveThemeTokens(
            bg = gray.bg,
            panel = gray.panel,
            accent = gray.accent,
            text = gray.text,
            isLight = gray.isLight
        )
        assertEquals(0xFFFFFFFFL, grayTokens.accentFg)
        assertNotEquals(grayTokens.bg, grayTokens.panel)
        assertNotEquals(grayTokens.text, grayTokens.bg)
    }

    @Test
    fun desktopMenus_matchAuthenticStructurePerMode() {
        fun buildFor(mode: WorkspaceUiTheme) = com.example.ui.components.buildDesktopMenusForTheme(
            workspaceTheme = mode,
            studioParams = com.example.ui.components.DesktopStudioParams(),
            onionSkinEnabled = false,
            lightTableEnabled = false,
            mirrorHorizontal = false,
            gridEnabled = false,
            flaxTimelineOnTop = false,
            tonyShowXsheet = false,
            canUndo = false,
            canRedo = true,
            fps = 24,
            tweenType = com.example.model.CutOutTweenType.CLASSIC,
            onUpdateStudio = {},
            onNewFrame = {},
            onDuplicateFrame = {},
            onDeleteFrame = {},
            onClearFrame = {},
            onSave = {},
            onExport = {},
            onOpenProjectSettings = {},
            onUndo = {},
            onRedo = {},
            onCutSelection = {},
            onCopySelection = {},
            onPasteSelection = {},
            onFlipSelectionH = {},
            onFlipSelectionV = {},
            onAddLayer = {},
            onDuplicateLayer = {},
            onClearLayer = {},
            onDeleteLayer = {},
            onOpenLayersDialog = {},
            onClearSelection = {},
            onResetZoom = {},
            onToggleFlipH = {},
            onToggleGrid = {},
            onToggleOnion = {},
            onToggleLightTable = {},
            onTogglePlay = {},
            onSetFps = {},
            onAddPeg = {},
            onToggleXsheet = {},
            onToggleFlaxTimelineTop = {},
            onCycleTween = {},
            onOpenSymbols = {},
            onOpenProStudio = {},
            onOpenColorTheme = {},
            onOpenLayoutSwitcher = {},
            onBackHome = {},
            hasActiveSelection = false,
            hasMultipleLayers = false
        )

        val flaxTitles = buildFor(WorkspaceUiTheme.FLAX_NEO).map { it.title }
        assertTrue("Flax Neo must include Insert", "Insert" in flaxTitles)
        assertTrue("Flax Neo must include Modify", "Modify" in flaxTitles)
        assertFalse("Flax Neo must not leak Story(P)", "Story(P)" in flaxTitles)

        val tonyTitles = buildFor(WorkspaceUiTheme.TONY_MODE).map { it.title }
        assertTrue("Tony Mode must include Play", "Play" in tonyTitles)
        assertTrue("Tony Mode must include Insert", "Insert" in tonyTitles)
        assertTrue("Tony Mode must include Scene", "Scene" in tonyTitles)
        assertTrue("Tony Mode must include Drawing", "Drawing" in tonyTitles)
        assertTrue("Tony Mode must include Windows", "Windows" in tonyTitles)

        val clipMenus = buildFor(WorkspaceUiTheme.CLIP_MODE)
        val clipTitles = clipMenus.map { it.title }
        assertTrue("Clip Mode must include Story(P)", "Story(P)" in clipTitles)
        assertTrue("Clip Mode must include Layer", "Layer" in clipTitles)
        val editMenu = clipMenus.first { it.title == "Edit" }
        assertFalse("Undo should be disabled when canUndo=false", editMenu.items.first { it.label == "Desfazer" }.enabled)
        assertTrue("Redo should be enabled when canRedo=true", editMenu.items.first { it.label == "Refazer" }.enabled)
    }

    @Test
    fun continuousCanvasEngine_buildPlan_producesStableLongCameraKey() {
        val engine = com.example.engine.ContinuousCanvasEngine()
        val m1 = android.graphics.Matrix().apply { postScale(1.5f, 1.5f); postTranslate(20f, 30f) }
        val m2 = android.graphics.Matrix().apply { postScale(1.5f, 1.5f); postTranslate(20f, 30f) }
        val m3 = android.graphics.Matrix().apply { postScale(2.5f, 2.5f); postTranslate(20f, 30f) }

        val p1 = engine.buildPlan(m1, 800f, 600f, 1.5f, 2048)!!
        val p2 = engine.buildPlan(m2, 800f, 600f, 1.5f, 2048)!!
        val p3 = engine.buildPlan(m3, 800f, 600f, 2.5f, 2048)!!

        assertEquals(p1.cameraKey, p2.cameraKey)
        assertNotEquals(p1.cameraKey, p3.cameraKey)
    }

    @Test
    fun alignedModeEngineHelpers_tonyAlpha_clipExpression_flaxEaseCurve() {
        // Tony Mode Drawing View isolation attenuates inactive Art Layers to 0.18
        assertEquals(1.0f, NativeRustBridge.tonyEvalArtLayerAlpha(1, 1, true), 0.001f)
        assertEquals(0.18f, NativeRustBridge.tonyEvalArtLayerAlpha(1, 2, true), 0.001f)
        assertEquals(1.0f, NativeRustBridge.tonyEvalArtLayerAlpha(1, 2, false), 0.001f)

        // Clip Mode Expression Color: Color=identity, Gray=Rec.709, Mono=binary threshold
        val redHalfAlpha = 0x80FF0000.toInt()
        assertEquals(redHalfAlpha, NativeRustBridge.clipExpressionColorArgb(redHalfAlpha, 0))
        val gray = NativeRustBridge.clipExpressionColorArgb(0xFFFF0000.toInt(), 1)
        val gr = (gray ushr 16) and 0xFF
        val gg = (gray ushr 8) and 0xFF
        val gb = gray and 0xFF
        assertEquals(gr, gg)
        assertEquals(gg, gb)
        assertTrue("Red Rec.709 luminance should sit near 54", gr in 50..60)
        val monoDark = NativeRustBridge.clipExpressionColorArgb(0xFFFF0000.toInt(), 2)
        val monoLight = NativeRustBridge.clipExpressionColorArgb(0xFFFFFF00.toInt(), 2)
        assertEquals(0xFF000000.toInt(), monoDark)
        assertEquals(0xFFFFFFFF.toInt(), monoLight)

        // Flax Neo ease curve samples clamped & monotonic endpoints
        val pts = NativeRustBridge.flaxEvalEaseCurvePoints(tweenMode = 3, easeNeg1To1 = 0.5f, steps = 16)
        assertEquals(17, pts.size)
        assertEquals(0f, pts.first(), 0.001f)
        assertEquals(1f, pts.last(), 0.001f)
        assertTrue("All samples must remain within 0..1", pts.all { it.isFinite() && it in 0f..1f })
        val clampedSmall = NativeRustBridge.flaxEvalEaseCurvePoints(tweenMode = 1, easeNeg1To1 = 0f, steps = 1)
        assertEquals(3, clampedSmall.size) // steps clamped >= 2 -> 3 samples
    }
}
