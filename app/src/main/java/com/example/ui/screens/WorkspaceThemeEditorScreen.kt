package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.engine.KodanimaBitmapPool
import com.example.engine.NativeRustBridge
import com.example.engine.ProAnimationEngine
import com.example.engine.WorkspaceAndCutOutEngine
import com.example.engine.WorkspaceDockController
import com.example.model.AppScreen
import com.example.model.BrushPreset
import com.example.model.CanvasBackgroundStyle
import com.example.model.CanvasDeformTool
import com.example.model.CanvasTexturePattern
import com.example.model.ClipModeState
import com.example.model.ClipNeoBgMode
import com.example.model.ClipNeoRulerMode
import com.example.model.ClipNeoState
import com.example.model.CutOutPegNode
import com.example.model.CutOutTweenType
import com.example.model.DeformToolSettings
import com.example.model.DockLayoutState
import com.example.model.DockPanelState
import com.example.model.DockRegion
import com.example.model.FlaxFilterKind
import com.example.model.FlaxNeoState
import com.example.model.HarmonyNode
import com.example.model.HarmonyNodeType
import com.example.model.HarmonyWorkspaceState
import com.example.model.LayerBlendEffect
import com.example.model.LipSyncViseme
import com.example.model.ProAnimationBundle
import com.example.model.ProStudioTab
import com.example.model.ReusableAssetItem
import com.example.model.StrokePoint
import com.example.model.Symmetry2DMode
import com.example.model.ToolType
import com.example.model.TonyModeState
import com.example.model.WorkspaceUiTheme
import com.example.ui.components.CanvasView
import com.example.ui.components.ClipModeWorkspace
import com.example.ui.components.ClipNeoWorkspace
import com.example.ui.components.ClipStudioAuthenticTimeline
import com.example.ui.components.CspAuthenticLeftDock
import com.example.ui.components.CspLayerInspectorDock
import com.example.ui.components.CspNavigatorWidget
import com.example.ui.components.DesktopCommandBar
import com.example.ui.components.DesktopCommandPaletteDialog
import com.example.ui.components.DesktopDocumentTitleBar
import com.example.ui.components.DesktopStudioParams
import com.example.ui.components.DesktopWindowsMenuBar
import com.example.ui.components.ActiveDockDrag
import com.example.ui.components.DockCollapsedStrip
import com.example.ui.components.DockSnapPreviewOverlay
import com.example.ui.components.ExportDialog
import com.example.ui.components.ExtraToolsFloatingMenu
import com.example.ui.components.FlaxNeoWorkspace
import com.example.ui.components.HarmonyAuthenticTimeline
import com.example.ui.components.HarmonyNodeViewPanel
import com.example.ui.components.HarmonyPegsAndDeformersPanel
import com.example.ui.components.HarmonySubstitutionsAndMasterPanel
import com.example.ui.components.HarmonyXsheetPanel
import com.example.ui.components.LayersBottomSheet
import com.example.ui.components.ProAnimationStudioSheet
import com.example.ui.components.ProCanvasLiveOverlay
import com.example.ui.components.ProQuickSearchAndGuideDialog
import com.example.ui.components.ProjectSettingsDialog
import com.example.ui.components.StudioFilterDialog
import com.example.ui.components.StudioFloatingDockWindow
import com.example.ui.components.CreateSymbolDialog
import com.example.ui.components.SymbolLibrarySheet
import com.example.ui.components.ThreeWheelCustomTheme
import com.example.ui.components.ThreeWheelThemePickerDialog
import com.example.ui.components.TonyModeWorkspace
import com.example.ui.components.WorkspaceThemeSwitcherDialog
import com.example.ui.components.buildDesktopMenusForTheme
import com.example.viewmodel.EditorDialog
import com.example.viewmodel.KodanimaViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Isolated workspace host powered by Rust `DockManager` and semantic theme tokens.
 * Each mode mounts ONLY its own dedicated workspace layout — zero recycling of Clip Mode's
 * docks or Command Bar into Tony Mode, Clip Neo, or Flax Neo:
 *  - `TONY_MODE`  → `TonyModeWorkspace` (Camera/Drawing + Art Layers + Node View/Colour + Timeline/Xsheet)
 *  - `CLIP_MODE`  → `ClipModeWorkspace` (Command Bar + Tool/Sub Tool/Tool Property/Color + Navigator/Layer Property/Layer + Timeline)
 *  - `CLIP_NEX`   → `ClipNeoWorkspace` (minimal top bar + floating pill dock + collapsible Layers drawer + Frames Viewer)
 *  - `FLAX_NEO`   → `FlaxNeoWorkspace` (Scene breadcrumb + Pasteboard/Stage + Timeline/Output + Properties/Library + 2-col Tools)
 *
 * Strictly clips `CanvasView` inside its layout bounds (`.clipToBounds()` + `.zIndex(0f)`).
 */
@Composable
fun WorkspaceThemeEditorScreen(
    viewModel: KodanimaViewModel,
    workspaceTheme: WorkspaceUiTheme
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density.coerceAtLeast(1f)

    // Resolve all 16 semantic color tokens via Rust (`mode_engines::resolve_theme_tokens` or 3-wheel custom theme)
    val baseTheme = uiState.preferences.theme
    var customThreeWheelTheme by remember {
        mutableStateOf(WorkspaceDockController.loadCustomTheme(context, baseTheme))
    }
    val tokens = remember(baseTheme, customThreeWheelTheme) {
        if (customThreeWheelTheme.enabled) {
            NativeRustBridge.resolveThreeWheelThemeTokens(
                bgArgb = customThreeWheelTheme.bgArgb,
                panelArgb = customThreeWheelTheme.panelArgb,
                accentArgb = customThreeWheelTheme.accentArgb
            )
        } else {
            NativeRustBridge.resolveThemeTokens(
                bg = baseTheme.bg,
                panel = baseTheme.panel,
                accent = baseTheme.accent,
                text = baseTheme.text,
                isLight = baseTheme.isLight
            )
        }
    }
    val palette = remember(tokens) { tokens.toWorkspacePalette() }

    var studioParams by remember { mutableStateOf(DesktopStudioParams()) }
    var harmonyState by remember(uiState.project.id) { mutableStateOf(HarmonyWorkspaceState()) }
    var tonyState by remember(uiState.project.id) { mutableStateOf(TonyModeState()) }
    var clipState by remember(uiState.project.id) { mutableStateOf(ClipModeState()) }
    var neoState by remember(uiState.project.id) { mutableStateOf(ClipNeoState()) }
    var flaxState by remember(uiState.project.id) { mutableStateOf(FlaxNeoState()) }

    var proBundle by remember(uiState.project.id) { mutableStateOf(ProAnimationBundle()) }
    var proAssets by remember { mutableStateOf(emptyList<ReusableAssetItem>()) }
    var deformSettings by remember { mutableStateOf(DeformToolSettings()) }

    var showThemeSwitcher by remember { mutableStateOf(false) }
    var showColorThemePicker by remember { mutableStateOf(false) }
    var showThreeWheelsMenu by remember { mutableStateOf(false) }
    var showProStudioSheet by remember { mutableStateOf(false) }
    var proStudioInitialTab by remember { mutableStateOf(ProStudioTab.AUDIO_LIPSYNC) }
    var showProQuickSearch by remember { mutableStateOf(false) }
    var showCommandPalette by remember { mutableStateOf(false) }
    var recentCommandLabels by remember { mutableStateOf(emptyList<String>()) }
    var tonyShowXsheet by remember { mutableStateOf(false) }
    var showAnimTextDialog by remember { mutableStateOf(false) }
    var pendingAnimTextPos by remember { mutableStateOf(0f to 0f) }
    var animTextDraft by remember { mutableStateOf("") }

    // Unified brush import launcher (.kpp, .bundle, .sut, .abr, .gbr, .gih, .pat) across all themes
    val brushImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importKritaBrushesFromUri(context, uri)
            Toast.makeText(context, "Importando pincel…", Toast.LENGTH_SHORT).show()
        }
    }
    val onRequestImportBrush: () -> Unit = {
        runCatching { brushImportLauncher.launch(arrayOf("*/*")) }
            .onFailure { Toast.makeText(context, "Não foi possível abrir o seletor.", Toast.LENGTH_SHORT).show() }
    }

    // Real active-layer stroke filters (Invert, Grayscale, Sepia, Remove Dust, Boost Opacity)
    val applyStrokeFilterToActiveLayer: (String) -> Unit = { kind ->
        val frame = uiState.project.frames.getOrNull(uiState.currentFrameIndex)
        val layer = frame?.layers?.getOrNull(uiState.activeLayerIndex)
        if (layer == null || layer.strokes.isEmpty()) {
            Toast.makeText(context, "Camada sem traços para filtrar.", Toast.LENGTH_SHORT).show()
        } else {
            val transformed = when (kind) {
                "INVERT" -> layer.strokes.map { st ->
                    val a = st.color and 0xFF000000L
                    val r = 255L - ((st.color ushr 16) and 0xFFL)
                    val g = 255L - ((st.color ushr 8) and 0xFFL)
                    val b = 255L - (st.color and 0xFFL)
                    st.copy(color = a or (r shl 16) or (g shl 8) or b)
                }
                "GRAYSCALE" -> layer.strokes.map { st ->
                    val a = st.color and 0xFF000000L
                    val r = ((st.color ushr 16) and 0xFFL).toInt()
                    val g = ((st.color ushr 8) and 0xFFL).toInt()
                    val b = (st.color and 0xFFL).toInt()
                    val lum = ((r * 77 + g * 150 + b * 29) ushr 8).coerceIn(0, 255).toLong()
                    st.copy(color = a or (lum shl 16) or (lum shl 8) or lum)
                }
                "SEPIA_TINT" -> layer.strokes.map { st ->
                    val a = st.color and 0xFF000000L
                    val r = ((st.color ushr 16) and 0xFFL).toFloat()
                    val g = ((st.color ushr 8) and 0xFFL).toFloat()
                    val b = (st.color and 0xFFL).toFloat()
                    val nr = (r * 0.393f + g * 0.769f + b * 0.189f).toInt().coerceIn(0, 255).toLong()
                    val ng = (r * 0.349f + g * 0.686f + b * 0.168f).toInt().coerceIn(0, 255).toLong()
                    val nb = (r * 0.272f + g * 0.534f + b * 0.131f).toInt().coerceIn(0, 255).toLong()
                    st.copy(color = a or (nr shl 16) or (ng shl 8) or nb)
                }
                "REMOVE_DUST" -> layer.strokes.filter { it.points.size >= 2 }
                "BOOST_OPACITY" -> layer.strokes.map { st ->
                    st.copy(opacity = (st.opacity * 1.25f).coerceIn(0.05f, 1f))
                }
                else -> layer.strokes
            }
            viewModel.replaceActiveLayerStrokesForPro(transformed)
            Toast.makeText(context, "Filtro aplicado na camada ativa!", Toast.LENGTH_SHORT).show()
        }
    }

    val applyQuickPostEffect: (String) -> Unit = { kind ->
        val cur = uiState.project.camera3D.postEffects
        val next = when (kind) {
            "BLUR" -> cur.copy(radialBlur = if (cur.radialBlur > 0.05f) 0f else 0.35f)
            "BLOOM" -> cur.copy(bloom = if (cur.bloom > 0.05f) 0f else 0.4f)
            "VIGNETTE" -> cur.copy(vignette = if (cur.vignette > 0.05f) 0f else 0.45f)
            "CHROMATIC" -> cur.copy(chromaticAberration = if (cur.chromaticAberration > 0.05f) 0f else 0.35f)
            "GRAIN" -> cur.copy(filmGrain = if (cur.filmGrain > 0.05f) 0f else 0.32f)
            "SEPIA" -> cur.copy(sepia = if (cur.sepia > 0.05f) 0f else 0.6f)
            "CONTRAST" -> cur.copy(contrastBoost = if (cur.contrastBoost > 0.05f) 0f else 0.25f)
            else -> cur
        }
        viewModel.updateCameraPostEffects(next)
        Toast.makeText(context, "Efeito $kind alternado!", Toast.LENGTH_SHORT).show()
    }

    // Canonical Rust-synced active tool ID for the current WorkspaceProfile
    var activeToolId by remember(workspaceTheme) {
        mutableStateOf(NativeRustBridge.getActiveToolId(workspaceTheme.id))
    }
    val onSelectCanonicalTool: (String, ToolType) -> Unit = { rawId, fallbackBase ->
        val json = NativeRustBridge.setActiveToolJson(workspaceTheme.id, rawId)
        val parsed = runCatching { org.json.JSONObject(json) }.getOrNull()
        val resolvedId = parsed?.optString("id")?.takeIf { it.isNotBlank() } ?: rawId
        val resolvedBaseName = parsed?.optString("base_tool")?.takeIf { it.isNotBlank() } ?: fallbackBase.name
        val resolvedBase = ToolType.entries.firstOrNull { it.name.equals(resolvedBaseName, ignoreCase = true) } ?: fallbackBase
        activeToolId = resolvedId
        if (workspaceTheme == WorkspaceUiTheme.TONY_MODE) {
            tonyState = tonyState.copy(activeToolId = resolvedId)
        }
        viewModel.selectTool(resolvedBase)
    }

    // Keep base ToolType selection mirrored into canonical activeToolId if changed outside sidebar
    LaunchedEffect(workspaceTheme, uiState.selectedTool) {
        val currentCat = NativeRustBridge.resolveCanonicalTool(workspaceTheme.id, activeToolId)
        if (!currentCat.baseTool.equals(uiState.selectedTool.name, ignoreCase = true)) {
            val synced = NativeRustBridge.resolveCanonicalTool(workspaceTheme.id, uiState.selectedTool.name)
            NativeRustBridge.setActiveToolJson(workspaceTheme.id, synced.id)
            activeToolId = synced.id
            if (workspaceTheme == WorkspaceUiTheme.TONY_MODE) {
                tonyState = tonyState.copy(activeToolId = synced.id)
            }
        }
    }

    LaunchedEffect(uiState.project.id) {
        harmonyState = withContext(Dispatchers.IO) { WorkspaceAndCutOutEngine.loadState(context, uiState.project) }
        proBundle = withContext(Dispatchers.IO) { ProAnimationEngine.loadBundle(context, uiState.project.id) }
        proAssets = withContext(Dispatchers.IO) { ProAnimationEngine.loadAssets(context) }
    }

    val updateHarmony: (HarmonyWorkspaceState) -> Unit = { next ->
        harmonyState = next
        val pid = uiState.project.id
        scope.launch(Dispatchers.IO) { WorkspaceAndCutOutEngine.saveState(context, pid, next) }
    }

    val addQuickPeg: () -> Unit = {
        val nextNum = harmonyState.pegs.size + 1
        val newPeg = CutOutPegNode(
            name = "Peg_$nextNum-P",
            parentId = harmonyState.pegs.firstOrNull()?.id,
            linkedLayerIndex = uiState.activeLayerIndex
        )
        val newNode = HarmonyNode(
            label = newPeg.name,
            type = HarmonyNodeType.PEG,
            x = (0.18f + ((harmonyState.nodes.size % 5) * 0.14f)).coerceIn(0.1f, 0.9f),
            y = 0.22f,
            linkedPegId = newPeg.id
        )
        updateHarmony(harmonyState.copy(pegs = harmonyState.pegs + newPeg, nodes = harmonyState.nodes + newNode))
        Toast.makeText(context, "${newPeg.name} criado", Toast.LENGTH_SHORT).show()
    }

    val swapFgBgColor: () -> Unit = {
        val oldFg = uiState.currentColor
        viewModel.setColor(studioParams.secondaryColor)
        studioParams = studioParams.copy(secondaryColor = oldFg)
    }

    val setZoomAbsolute: (Float) -> Unit = { target ->
        val safeCur = uiState.zoom.coerceAtLeast(0.05f)
        viewModel.updateTransform(target / safeCur, 0f, 0f, 0f)
    }

    val setRotationAbsolute: (Float) -> Unit = { target ->
        viewModel.updateTransform(1f, 0f, 0f, target - uiState.rotation)
    }

    val cycleCutOutTween: () -> Unit = {
        val vals = CutOutTweenType.entries
        val next = vals[(vals.indexOf(harmonyState.tweenType) + 1) % vals.size]
        updateHarmony(harmonyState.copy(tweenType = next))
    }

    // Tony Mode linked colour palette propagation across ALL frames in project
    val editLinkedSwatch: (String, Long) -> Unit = { swatchId, newArgb ->
        val targetSwatch = tonyState.linkedPalette.firstOrNull { it.id == swatchId }
        if (targetSwatch != null) {
            val oldArgb = targetSwatch.argb
            val updatedPalette = tonyState.linkedPalette.map { sw ->
                if (sw.id == swatchId) sw.copy(argb = newArgb) else sw
            }
            tonyState = tonyState.copy(linkedPalette = updatedPalette)
            val changedCount = viewModel.recolorLinkedSwatchAcrossProject(oldArgb, newArgb)
            if (changedCount > 0) {
                Toast.makeText(context, "$changedCount traço(s) atualizado(s) no projeto (Linked Palette)", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val activeProViseme = remember(proBundle.lipSyncCues, uiState.currentFrameIndex) {
        proBundle.lipSyncCues
            .filter { it.frameIndex <= uiState.currentFrameIndex }
            .maxByOrNull { it.frameIndex }
            ?.viseme
            ?.takeIf { it != LipSyncViseme.SILENT }
    }

    BackHandler { viewModel.navigateTo(AppScreen.HOME) }

    // Latest references so the single movable CanvasView never captures stale state across mode switches
    val latestUiState by rememberUpdatedState(uiState)
    val latestBaseTheme by rememberUpdatedState(baseTheme)
    val latestPalette by rememberUpdatedState(palette)
    val latestStudioParams by rememberUpdatedState(studioParams)
    val latestHarmonyState by rememberUpdatedState(harmonyState)
    val latestProBundle by rememberUpdatedState(proBundle)
    val latestActiveProViseme by rememberUpdatedState(activeProViseme)

    // Single movable CanvasView instance preserved across TonyMode / ClipMode / ClipNeo / FlaxNeo switches
    // (prevents disposal & recycled-bitmap races when switching workspace modes!)
    val liveCanvasStage = remember {
        movableContentOf<Modifier> { mod ->
            val curUi = latestUiState
            val curBaseTheme = latestBaseTheme
            val curPalette = latestPalette
            val curParams = latestStudioParams
            val curHarmony = latestHarmonyState
            val curBundle = latestProBundle
            val curViseme = latestActiveProViseme
            Box(modifier = mod.zIndex(0f).clipToBounds().background(curPalette.canvasBackdrop)) {
                CanvasView(
                    project = curUi.project,
                    currentFrameIndex = curUi.currentFrameIndex,
                    selectedTool = curUi.selectedTool,
                    currentColor = curUi.currentColor,
                    brushSize = curUi.brushSize,
                    brushOpacity = curUi.brushOpacity,
                    brushPresetId = curUi.activeBrushPreset.id,
                    activeBrushParamsJson = curUi.activeBrushPreset.dynamicParams.toCompactJson(),
                    activeLayerIndex = curUi.activeLayerIndex,
                    activeLocalLayerIndex = curUi.activeLocalLayerIndex,
                    activeTargetIsFrameLocalLayer = curUi.activeTargetIsFrameLocalLayer,
                    onionSkinEnabled = curUi.onionSkinEnabled || curHarmony.lightTableEnabled,
                    isStylusOnlyMode = curUi.isStylusOnlyMode,
                    zoom = curUi.zoom,
                    panX = curUi.panX,
                    panY = curUi.panY,
                    rotation = curUi.rotation,
                    activeSelection = curUi.activeSelection,
                    tabletSettings = curUi.preferences.tabletSettings,
                    themeAccentColor = curBaseTheme.accent,
                    onTransformChange = { z, px, py, r -> viewModel.updateTransform(z, px, py, r) },
                    onStrokeCompleted = { rawStroke ->
                        val stroke = if (
                            rawStroke.points.size >= 4 &&
                            (curParams.stabilization > 0 || curParams.postCorrection > 0) &&
                            rawStroke.tool in listOf(ToolType.PEN, ToolType.ERASER)
                        ) {
                            runCatching {
                                val flat = FloatArray(rawStroke.points.size * 3)
                                rawStroke.points.forEachIndexed { i, p ->
                                    flat[i * 3] = if (p.x.isFinite()) p.x else 0f
                                    flat[i * 3 + 1] = if (p.y.isFinite()) p.y else 0f
                                    flat[i * 3 + 2] = if (p.pressure.isFinite()) p.pressure.coerceIn(0.05f, 1.5f) else 0.65f
                                }
                                val corrected = NativeRustBridge.stabilizeAndCorrectStrokeXYP(
                                    rawXyp = flat,
                                    stabilization = curParams.stabilization,
                                    postCorrection = curParams.postCorrection,
                                    antiAliasLevel = curParams.antiAliasingLevel
                                )
                                val newPts = rawStroke.points.mapIndexed { i, orig ->
                                    val base = i * 3
                                    if (base + 2 < corrected.size &&
                                        corrected[base].isFinite() &&
                                        corrected[base + 1].isFinite() &&
                                        corrected[base + 2].isFinite()
                                    ) {
                                        StrokePoint(
                                            corrected[base],
                                            corrected[base + 1],
                                            corrected[base + 2].coerceIn(0.05f, 1.5f),
                                            orig.timestamp,
                                            orig.tiltX,
                                            orig.orientationRad
                                        )
                                    } else orig
                                }
                                rawStroke.copy(points = newPts)
                            }.getOrDefault(rawStroke)
                        } else rawStroke

                        viewModel.addStrokeToCurrentLayer(stroke)
                        val sym = curBundle.symmetry
                        if (
                            sym.mode != Symmetry2DMode.OFF &&
                            stroke.tool !in listOf(ToolType.LASSO, ToolType.BUCKET, ToolType.EYEDROPPER, ToolType.MAGIC_WAND, ToolType.SELECTION_ARROW) &&
                            stroke.points.size >= 2
                        ) {
                            val cx = curUi.project.resolution.width * sym.centerXNorm
                            val cy = curUi.project.resolution.height * sym.centerYNorm
                            val mirrored = ProAnimationEngine.mirrorStrokePoints(stroke.points, sym.mode, sym.radialCount, cx, cy)
                            if (mirrored.isNotEmpty()) {
                                viewModel.addMultipleStrokesToCurrentLayer(mirrored.map { pts -> stroke.copy(id = UUID.randomUUID().toString(), points = pts) })
                            }
                        }
                    },
                    onEyedropperColorPicked = { picked ->
                        viewModel.completeEyedropperColorPick(picked)
                        Toast.makeText(context, "Cor capturada!", Toast.LENGTH_SHORT).show()
                    },
                    onBucketFill = { x, y -> viewModel.performBucketFill(x, y) },
                    onMagicWand = { x, y -> viewModel.performMagicWand(x, y) },
                    onLassoCompleted = { pts -> viewModel.setLassoSelection(pts) },
                    onSelectionOffsetChange = { dx, dy -> viewModel.updateSelectionOffset(dx, dy) },
                    onClearSelection = { viewModel.clearSelection() },
                    onSelectionArrowTap = { wx, wy -> viewModel.selectAnimationElementAt(wx, wy) },
                    bezierNodes = curUi.bezierNodes,
                    isBezierClosed = curUi.isBezierClosed,
                    showFloatingBezierBar = true,
                    onBezierNodesChange = { viewModel.setBezierNodes(it) },
                    onToggleBezierClosed = { viewModel.toggleBezierClosed() },
                    onUndoBezierNode = { viewModel.undoLastBezierNode() },
                    onClearBezierNodes = { viewModel.clearBezierNodes() },
                    onConfirmBezierCurve = { viewModel.confirmBezierCurve() },
                    onOpenAnimTextEditor = { wx, wy ->
                        pendingAnimTextPos = wx to wy
                        animTextDraft = ""
                        showAnimTextDialog = true
                    },
                    selectedRigId = curUi.selectedRigId,
                    selectedBoneId = curUi.selectedBoneId,
                    onSelectRigBone = { rId, bId ->
                        viewModel.selectRig(rId)
                        viewModel.selectBone(bId)
                    },
                    eraserSize = curUi.eraserSize,
                    eraserUsesPressure = curUi.preferences.eraserUsesPressure,
                    eraserBrushPresetId = curUi.preferences.eraserBrushPresetId,
                    mirrorHorizontal = curUi.mirrorCanvasHorizontal,
                    gridRulerSettings = curUi.gridRulerSettings,
                    perspectiveRulerSettings = curUi.perspectiveRulerSettings,
                    currentTimelineTick = curUi.currentTimelineTick,
                    playbackTimeMs = curUi.playbackTimeMs,
                    isPlaying = curUi.isPlaying,
                    onionSkinSettings = curUi.project.onionSkin,
                    bucketConfig = curUi.bucketConfig,
                    theme = curBaseTheme
                )
                ProCanvasLiveOverlay(
                    symmetry = curBundle.symmetry,
                    postFx = curBundle.postFx,
                    activeViseme = curViseme,
                    accentColor = curPalette.accent
                )
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(tokens.bg))
            .navigationBarsPadding()
    ) {
        val hasMeasuredViewport = maxWidth.value.isFinite() && maxWidth.value > 0f &&
            maxHeight.value.isFinite() && maxHeight.value > 0f
        val vpW = if (hasMeasuredViewport) maxWidth.value.coerceAtLeast(280f) else 800f
        val vpH = if (hasMeasuredViewport) maxHeight.value.coerceAtLeast(320f) else 420f

        // Atomic per-profile switch routed through Rust DockManager with strict JSON validation & fallback
        var dockLayout by remember(workspaceTheme) {
            val res = WorkspaceDockController.switchProfile(context, workspaceTheme, vpW, vpH)
            mutableStateOf(res.layout)
        }

        // Only re-clamp & persist after real viewport measurement completes
        LaunchedEffect(workspaceTheme, hasMeasuredViewport, vpW.toInt(), vpH.toInt()) {
            if (!hasMeasuredViewport) return@LaunchedEffect
            dockLayout = WorkspaceDockController.applyAndSave(
                context = context,
                theme = workspaceTheme,
                current = dockLayout,
                action = "CLAMP",
                viewportWDp = vpW,
                viewportHDp = vpH
            )
        }

        val onDockAction: (String, String, DockRegion, Float, Float) -> Unit = { action, panelId, region, da, db ->
            dockLayout = WorkspaceDockController.applyAndSave(
                context = context,
                theme = workspaceTheme,
                current = dockLayout,
                action = action,
                panelId = panelId,
                regionId = region.id,
                deltaA = da,
                deltaB = db,
                viewportWDp = vpW,
                viewportHDp = vpH
            )
        }

        // Unified magnetic snap-zone drag state shared by all 4 studio modes
        var activeDockDrag by remember { mutableStateOf<ActiveDockDrag?>(null) }
        val onHeaderDragStart: (String, String, Float, Float) -> Unit = { panelId, title, rx, ry ->
            val preview = NativeRustBridge.computeDockSnapZone(workspaceTheme.id, panelId, rx, ry, vpW, vpH)
            activeDockDrag = ActiveDockDrag(panelId, title, rx, ry, preview)
        }
        val onHeaderDragMove: (String, Float, Float) -> Unit = { panelId, rx, ry ->
            val curTitle = activeDockDrag?.title ?: dockLayout.panel(panelId)?.title ?: panelId
            val preview = NativeRustBridge.computeDockSnapZone(workspaceTheme.id, panelId, rx, ry, vpW, vpH)
            activeDockDrag = ActiveDockDrag(panelId, curTitle, rx, ry, preview)
        }
        val onHeaderDragEnd: (String, Float, Float) -> Unit = { panelId, rx, ry ->
            onDockAction("SNAP_DROP", panelId, DockRegion.FLOATING, rx, ry)
            activeDockDrag = null
        }
        val onHeaderDragCancel: () -> Unit = { activeDockDrag = null }

        val hasActiveSelectionNow = uiState.activeSelection.isActive
        val hasMultipleLayersNow = (uiState.project.frames.getOrNull(uiState.currentFrameIndex)?.layers?.size ?: 1) > 1
        val recordRecentCommand: (String) -> Unit = { label ->
            if (label.isNotBlank()) {
                recentCommandLabels = (listOf(label) + recentCommandLabels.filter { it != label }).take(6)
            }
        }
        val desktopMenus = remember(
            workspaceTheme, studioParams, uiState.onionSkinEnabled, harmonyState.lightTableEnabled,
            uiState.mirrorCanvasHorizontal, uiState.gridRulerSettings.isEnabled, harmonyState.flaxTimelineOnTop,
            tonyShowXsheet, uiState.canUndo, uiState.canRedo, uiState.project.fps, harmonyState.tweenType,
            dockLayout.profileId, hasActiveSelectionNow, hasMultipleLayersNow,
            clipState.toneEnabled, clipState.borderMode, clipState.referenceLayerIndices, uiState.activeLayerIndex,
            uiState.project.camera3D.isEnabled, uiState.importedKritaBrushes.size
        ) {
            buildDesktopMenusForTheme(
                workspaceTheme = workspaceTheme,
                studioParams = studioParams,
                onionSkinEnabled = uiState.onionSkinEnabled,
                lightTableEnabled = harmonyState.lightTableEnabled,
                mirrorHorizontal = uiState.mirrorCanvasHorizontal,
                gridEnabled = uiState.gridRulerSettings.isEnabled,
                flaxTimelineOnTop = harmonyState.flaxTimelineOnTop,
                tonyShowXsheet = tonyShowXsheet,
                canUndo = uiState.canUndo,
                canRedo = uiState.canRedo,
                fps = uiState.project.fps,
                tweenType = harmonyState.tweenType,
                onUpdateStudio = { studioParams = it },
                onNewFrame = { viewModel.addFrame() },
                onDuplicateFrame = { viewModel.duplicateCurrentFrame() },
                onDeleteFrame = { viewModel.deleteCurrentFrame() },
                onClearFrame = { viewModel.clearCurrentFrame() },
                onSave = {
                    viewModel.saveCurrentProject(context)
                    Toast.makeText(context, "Projeto salvo!", Toast.LENGTH_SHORT).show()
                },
                onExport = { viewModel.openDialog(EditorDialog.EXPORT) },
                onOpenProjectSettings = { viewModel.openDialog(EditorDialog.PROJECT_SETTINGS) },
                onUndo = { viewModel.undo() },
                onRedo = { viewModel.redo() },
                onCutSelection = {
                    viewModel.copySelection()
                    viewModel.clearSelection()
                    Toast.makeText(context, "Seleção copiada e limpa", Toast.LENGTH_SHORT).show()
                },
                onCopySelection = {
                    viewModel.copySelection()
                    Toast.makeText(context, "Seleção copiada", Toast.LENGTH_SHORT).show()
                },
                onPasteSelection = {
                    viewModel.pasteSelection()
                    Toast.makeText(context, "Seleção colada", Toast.LENGTH_SHORT).show()
                },
                onFlipSelectionH = { viewModel.flipSelectionH() },
                onFlipSelectionV = { viewModel.flipSelectionV() },
                onAddLayer = { viewModel.addLayer() },
                onDuplicateLayer = { viewModel.duplicateLayer(uiState.activeLayerIndex) },
                onClearLayer = { viewModel.clearActiveLayer() },
                onDeleteLayer = { viewModel.deleteActiveLayer() },
                onOpenLayersDialog = { viewModel.openDialog(EditorDialog.LAYERS) },
                onClearSelection = { viewModel.clearSelection() },
                onResetZoom = { viewModel.resetCanvasTransform() },
                onToggleFlipH = { viewModel.toggleMirrorCanvasHorizontal() },
                onToggleGrid = { viewModel.toggleGridRuler() },
                onToggleOnion = { viewModel.toggleOnionSkin() },
                onToggleLightTable = { updateHarmony(harmonyState.copy(lightTableEnabled = !harmonyState.lightTableEnabled)) },
                onTogglePlay = { viewModel.togglePlayback() },
                onSetFps = { viewModel.setFps(it) },
                onAddPeg = addQuickPeg,
                onToggleXsheet = { tonyShowXsheet = !tonyShowXsheet },
                onToggleFlaxTimelineTop = { updateHarmony(harmonyState.copy(flaxTimelineOnTop = !harmonyState.flaxTimelineOnTop)) },
                onCycleTween = cycleCutOutTween,
                onOpenSymbols = { viewModel.setSymbolLibraryOpen(true) },
                onOpenProStudio = { showProStudioSheet = true },
                onOpenColorTheme = { showColorThemePicker = true },
                onOpenLayoutSwitcher = { showThemeSwitcher = true },
                onBackHome = { viewModel.navigateTo(AppScreen.HOME) },
                onResetDockLayout = {
                    dockLayout = WorkspaceDockController.applyAndSave(
                        context = context,
                        theme = workspaceTheme,
                        current = dockLayout,
                        action = "RESET_FACTORY",
                        viewportWDp = vpW,
                        viewportHDp = vpH
                    )
                    Toast.makeText(context, "Painéis restaurados!", Toast.LENGTH_SHORT).show()
                },
                hasActiveSelection = hasActiveSelectionNow,
                hasMultipleLayers = hasMultipleLayersNow,
                onInsertBlankKeyframe = { viewModel.addFrame() },
                onExtendFrameSpan = {
                    val curHold = uiState.project.frames.getOrNull(uiState.currentFrameIndex)?.holdFrames ?: 1
                    viewModel.setFrameHoldDuration(uiState.currentFrameIndex, (curHold + 1).coerceAtMost(24))
                },
                onAddEffectNode = { nodeKind ->
                    val type = when (nodeKind) {
                        "CUTTER" -> HarmonyNodeType.CUTTER
                        "COMPOSITE" -> HarmonyNodeType.COMPOSITE
                        "BLUR" -> HarmonyNodeType.EFFECT_BLUR
                        "GLOW" -> HarmonyNodeType.EFFECT_GLOW
                        "SHADOW" -> HarmonyNodeType.EFFECT_SHADOW
                        "COLOUR_SCALE" -> HarmonyNodeType.COLOUR_SCALE
                        else -> HarmonyNodeType.TRANSPARENCY
                    }
                    val node = HarmonyNode(label = nodeKind.replace('_', ' '), type = type, x = 0.5f, y = 0.5f)
                    updateHarmony(harmonyState.copy(nodes = harmonyState.nodes + node))
                    Toast.makeText(context, "Nó $nodeKind adicionado", Toast.LENGTH_SHORT).show()
                },
                onToggleTone = { clipState = clipState.copy(toneEnabled = !clipState.toneEnabled) },
                onCycleBorderEffect = {
                    val modes = com.example.model.ClipBorderMode.entries
                    val next = modes[(modes.indexOf(clipState.borderMode) + 1) % modes.size]
                    clipState = clipState.copy(borderMode = next)
                },
                onToggleReferenceLayer = {
                    val idx = uiState.activeLayerIndex
                    val next = if (idx in clipState.referenceLayerIndices) {
                        clipState.referenceLayerIndices - idx
                    } else {
                        clipState.referenceLayerIndices + idx
                    }
                    clipState = clipState.copy(referenceLayerIndices = next)
                },
                isTouchDensity = studioParams.touchDensity,
                onToggleDenseTouch = { studioParams = studioParams.copy(touchDensity = !studioParams.touchDensity) },
                onImportBrushes = onRequestImportBrush,
                onOpenFilterDialog = { clipState = clipState.copy(showFilterDialog = true) },
                onApplyStrokeFilter = applyStrokeFilterToActiveLayer,
                onApplyQuickPostEffect = applyQuickPostEffect,
                onToggleCamera2D = { viewModel.toggleCameraEnabled() },
                onAddCameraKeyframe = { viewModel.addOrUpdateCameraKeyframeAtCurrentFrame() },
                onResetCamera = { viewModel.resetCameraAtCurrentFrame() },
                onCreateLayerFolder = {
                    val count = uiState.project.frames.getOrNull(uiState.currentFrameIndex)?.layers
                        ?.mapNotNull { it.groupName }?.distinct()?.size ?: 0
                    viewModel.setLayerGroup(uiState.activeLayerIndex, "Pasta ${count + 1}")
                },
                camera2DEnabled = uiState.project.camera3D.isEnabled
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // Classic Windows Title + Menu Bar for desktop studio modes ONLY (NOT Clip Neo!)
            if (workspaceTheme != WorkspaceUiTheme.CLIP_NEX && workspaceTheme != WorkspaceUiTheme.KODANIMA_MOD) {
                val badge = when (workspaceTheme) {
                    WorkspaceUiTheme.CLIP_MODE -> "CLIP MODE"
                    WorkspaceUiTheme.TONY_MODE -> "TONY MODE"
                    WorkspaceUiTheme.FLAX_NEO -> "FLAX NEO"
                    else -> "KODA ANIMA"
                }
                Column(modifier = Modifier.fillMaxWidth().zIndex(3f).statusBarsPadding()) {
                    DesktopDocumentTitleBar(
                        projectName = uiState.project.name,
                        widthPx = uiState.project.resolution.width,
                        heightPx = uiState.project.resolution.height,
                        zoom = uiState.zoom,
                        modeBadge = badge,
                        palette = palette,
                        onBack = { viewModel.navigateTo(AppScreen.HOME) },
                        onSwitchLayout = { showThemeSwitcher = true },
                        onSwitchColorTheme = { showColorThemePicker = true },
                        onOpenThreeWheels = { showThreeWheelsMenu = true },
                        workspaceMode = workspaceTheme,
                        isTouchDensity = studioParams.touchDensity,
                        onToggleTouchDensity = { studioParams = studioParams.copy(touchDensity = !studioParams.touchDensity) }
                    )
                    DesktopWindowsMenuBar(
                        menus = desktopMenus,
                        palette = palette,
                        isTouchDensity = studioParams.touchDensity,
                        onOpenCommandPalette = { showCommandPalette = true },
                        onCommandInvoked = { item -> recordRecentCommand(item.label) }
                    )
                    if (showCommandPalette) {
                        DesktopCommandPaletteDialog(
                            menus = desktopMenus,
                            recentLabels = recentCommandLabels,
                            tokens = tokens,
                            modeLabel = workspaceTheme.labelPt,
                            onInvoke = { item ->
                                recordRecentCommand(item.label)
                                item.onClick()
                            },
                            onDismiss = { showCommandPalette = false }
                        )
                    }
                    // Command Bar belongs exclusively to Clip Mode
                    if (workspaceTheme == WorkspaceUiTheme.CLIP_MODE && studioParams.showCommandBar) {
                        DesktopCommandBar(
                            canUndo = uiState.canUndo,
                            canRedo = uiState.canRedo,
                            onionSkinEnabled = uiState.onionSkinEnabled,
                            lightTableEnabled = harmonyState.lightTableEnabled,
                            mirrorHorizontal = uiState.mirrorCanvasHorizontal,
                            palette = palette,
                            onNewFrame = { viewModel.addFrame() },
                            onSave = {
                                viewModel.saveCurrentProject(context)
                                Toast.makeText(context, "Projeto salvo!", Toast.LENGTH_SHORT).show()
                            },
                            onUndo = { viewModel.undo() },
                            onRedo = { viewModel.redo() },
                            onClearSelection = { viewModel.clearSelection() },
                            onToggleOnion = { viewModel.toggleOnionSkin() },
                            onToggleLightTable = { updateHarmony(harmonyState.copy(lightTableEnabled = !harmonyState.lightTableEnabled)) },
                            onResetZoom = { viewModel.resetCanvasTransform() },
                            onToggleFlipH = { viewModel.toggleMirrorCanvasHorizontal() },
                            onOpenProStudio = { showProStudioSheet = true },
                            onOpenExport = { viewModel.openDialog(EditorDialog.EXPORT) },
                            onOpenColorTheme = { showColorThemePicker = true },
                            onOpenLayoutSwitcher = { showThemeSwitcher = true }
                        )
                    }
                }
            }

            // Route STRICTLY to each mode's own dedicated workspace layout
            when (workspaceTheme) {
                WorkspaceUiTheme.TONY_MODE -> TonyModeWorkspace(
                    project = uiState.project,
                    currentFrameIndex = uiState.currentFrameIndex,
                    activeLayerIndex = uiState.activeLayerIndex,
                    selectedTool = uiState.selectedTool,
                    activeToolId = activeToolId,
                    brushSize = uiState.brushSize,
                    brushOpacity = uiState.brushOpacity,
                    zoom = uiState.zoom,
                    isPlaying = uiState.isPlaying,
                    onionSkinEnabled = uiState.onionSkinEnabled,
                    harmonyState = harmonyState,
                    tonyState = tonyState,
                    showXsheet = tonyShowXsheet,
                    dockLayout = dockLayout,
                    tokens = tokens,
                    density = density,
                    canvasStage = liveCanvasStage,
                    onUpdateTony = { tonyState = it },
                    onUpdateHarmony = updateHarmony,
                    onSelectTool = { viewModel.selectTool(it) },
                    onSelectCanonicalTool = onSelectCanonicalTool,
                    onChangeBrushSize = { viewModel.setBrushSize(it) },
                    onChangeBrushOpacity = { viewModel.setBrushOpacity(it) },
                    onSelectColor = { viewModel.setColor(it) },
                    onEditLinkedSwatch = editLinkedSwatch,
                    onSelectFrame = { viewModel.goToFrame(it) },
                    onSelectLayer = { viewModel.setActiveLayer(it) },
                    onToggleLayerVis = { viewModel.toggleLayerVisibility(it) },
                    onToggleLayerLock = { viewModel.toggleLayerLock(it) },
                    onTogglePlay = { viewModel.togglePlayback() },
                    onPrevFrame = { viewModel.prevFrame() },
                    onNextFrame = { viewModel.nextFrame() },
                    onAddFrame = { viewModel.addFrame() },
                    onDuplicateFrame = { viewModel.duplicateCurrentFrame() },
                    onDeleteFrame = { viewModel.deleteCurrentFrame() },
                    onAddPeg = addQuickPeg,
                    onToggleOnion = { viewModel.toggleOnionSkin() },
                    onToggleXsheet = { tonyShowXsheet = !tonyShowXsheet },
                    onSetHold = { fi, h -> viewModel.setFrameHoldDuration(fi, h) },
                    onChangeFps = { viewModel.setFps(it) },
                    onDockAction = onDockAction,
                    onHeaderDragStart = onHeaderDragStart,
                    onHeaderDragMove = onHeaderDragMove,
                    onHeaderDragEnd = onHeaderDragEnd,
                    onHeaderDragCancel = onHeaderDragCancel,
                    onCreateColourArtFromLineArt = { viewModel.copyLineArtToColourArtLayer() },
                    onRequestImportBrush = onRequestImportBrush,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )

                WorkspaceUiTheme.CLIP_MODE -> ClipModeWorkspace(
                    project = uiState.project,
                    currentFrameIndex = uiState.currentFrameIndex,
                    activeLayerIndex = uiState.activeLayerIndex,
                    selectedTool = uiState.selectedTool,
                    activeToolId = activeToolId,
                    brushSize = uiState.brushSize,
                    brushOpacity = uiState.brushOpacity,
                    activePresetId = uiState.activeBrushPreset.id,
                    currentColor = uiState.currentColor,
                    zoom = uiState.zoom,
                    panX = uiState.panX,
                    panY = uiState.panY,
                    rotation = uiState.rotation,
                    isPlaying = uiState.isPlaying,
                    onionSkinEnabled = uiState.onionSkinEnabled,
                    lightTableEnabled = harmonyState.lightTableEnabled,
                    mirrorHorizontal = uiState.mirrorCanvasHorizontal,
                    studioParams = studioParams,
                    clipState = clipState,
                    dockLayout = dockLayout,
                    tokens = tokens,
                    density = density,
                    canvasStage = liveCanvasStage,
                    onUpdateClip = { clipState = it },
                    onUpdateStudioParams = { studioParams = it },
                    onSelectTool = { viewModel.selectTool(it) },
                    onSelectCanonicalTool = onSelectCanonicalTool,
                    onSelectBrushPreset = { id ->
                        (BrushPreset.ALL_NATIVE_PRESETS + uiState.importedKritaBrushes)
                            .firstOrNull { it.id == id }
                            ?.let { viewModel.selectBrushPreset(it) }
                    },
                    onChangeBrushSize = { viewModel.setBrushSize(it) },
                    onChangeBrushOpacity = { viewModel.setBrushOpacity(it) },
                    onSelectColor = { viewModel.setColor(it) },
                    onSwapColors = swapFgBgColor,
                    onSetZoom = setZoomAbsolute,
                    onSetRotation = setRotationAbsolute,
                    onFlipH = { viewModel.toggleMirrorCanvasHorizontal() },
                    onResetView = { viewModel.resetCanvasTransform() },
                    onSelectLayer = { viewModel.setActiveLayer(it) },
                    onAddLayer = { viewModel.addLayer() },
                    onDuplicateLayer = { viewModel.duplicateLayer(it) },
                    onDeleteLayer = { viewModel.deleteActiveLayer() },
                    onToggleLayerVis = { viewModel.toggleLayerVisibility(it) },
                    onToggleLayerLock = { viewModel.toggleLayerLock(it) },
                    onChangeLayerOpacity = { idx, op -> viewModel.setLayerOpacity(idx, op) },
                    onOpenFullLayers = { viewModel.openDialog(EditorDialog.LAYERS) },
                    onSelectFrame = { viewModel.goToFrame(it) },
                    onTogglePlay = { viewModel.togglePlayback() },
                    onPrevFrame = { viewModel.prevFrame() },
                    onNextFrame = { viewModel.nextFrame() },
                    onAddCel = { viewModel.addFrame() },
                    onDuplicateCel = { viewModel.duplicateCurrentFrame() },
                    onDeleteCel = { viewModel.deleteCurrentFrame() },
                    onToggleOnion = { viewModel.toggleOnionSkin() },
                    onToggleLightTable = { updateHarmony(harmonyState.copy(lightTableEnabled = !harmonyState.lightTableEnabled)) },
                    onDockAction = onDockAction,
                    hasActiveSelection = uiState.activeSelection.isActive,
                    onToggleClippingMask = { viewModel.toggleLayerClippingMask(it) },
                    onSelDeselect = { viewModel.clearSelection() },
                    onSelInvert = { viewModel.invertSelection() },
                    onSelExpand = { viewModel.expandOrShrinkActiveSelection(4f) },
                    onSelShrink = { viewModel.expandOrShrinkActiveSelection(-4f) },
                    onSelCut = { viewModel.copySelection(); viewModel.deleteSelection() },
                    onSelCopy = { viewModel.copySelection() },
                    onSelPasteInPlace = { viewModel.pasteSelectionInPlace() },
                    onSelFill = { viewModel.fillActiveSelection() },
                    onSelFlipH = { viewModel.flipSelectionH() },
                    onSelRotate90 = { viewModel.rotateSelection(90f) },
                    onSelNewLayer = { viewModel.promoteSelectionToNewLayer() },
                    onSelDelete = { viewModel.deleteSelection() },
                    onSelDeleteOutside = { viewModel.deleteOutsideSelection() },
                    onHeaderDragStart = onHeaderDragStart,
                    onHeaderDragMove = onHeaderDragMove,
                    onHeaderDragEnd = onHeaderDragEnd,
                    onHeaderDragCancel = onHeaderDragCancel,
                    importedBrushes = uiState.importedKritaBrushes,
                    onRequestImportBrush = onRequestImportBrush,
                    onAssignLayerFolder = { layerIdx, name -> viewModel.setLayerGroup(layerIdx, name) },
                    onMoveLayerUp = { viewModel.moveLayerUp(it) },
                    onMoveLayerDown = { viewModel.moveLayerDown(it) },
                    onToggleCameraEnabled = { viewModel.toggleCameraEnabled() },
                    onAddCameraKeyframe = { viewModel.addOrUpdateCameraKeyframeAtCurrentFrame() },
                    onDeleteCameraKeyframe = { viewModel.deleteCameraKeyframeAt(it) },
                    onNudgeCamera = { dx, dy -> viewModel.nudgeCameraPan(dx, dy) },
                    onZoomCamera = { f -> viewModel.zoomCameraBy(f) },
                    onRotateCamera = { deg -> viewModel.rotateCameraBy(deg) },
                    onResetCamera = { viewModel.resetCameraAtCurrentFrame() },
                    onToggleLoopPlayback = { clipState = clipState.copy(loopPlayback = !clipState.loopPlayback) },
                    onChangeFps = { viewModel.setFps(it) },
                    onOpenFilterDialog = { clipState = clipState.copy(showFilterDialog = true) },
                    onSpecifyCelFromFrame = { srcIdx -> viewModel.assignSpecifyCelFromFrame(srcIdx, uiState.activeLayerIndex) },
                    onChangeLayerBlendMode = { layerIdx, modeId ->
                        val eff = when (modeId) {
                            1 -> LayerBlendEffect.MULTIPLY
                            2 -> LayerBlendEffect.SCREEN
                            3 -> LayerBlendEffect.OVERLAY
                            4 -> LayerBlendEffect.ADD
                            5 -> LayerBlendEffect.DARKEN
                            6 -> LayerBlendEffect.LIGHTEN
                            else -> LayerBlendEffect.NORMAL
                        }
                        viewModel.setLayerBlendEffect(layerIdx, eff)
                    },
                    onUpdateLightTableOpacity = { op ->
                        viewModel.updateOnionSkinSettings(uiState.project.onionSkin.copy(opacity = op))
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )

                WorkspaceUiTheme.CLIP_NEX -> ClipNeoWorkspace(
                    project = uiState.project,
                    currentFrameIndex = uiState.currentFrameIndex,
                    activeLayerIndex = uiState.activeLayerIndex,
                    selectedTool = uiState.selectedTool,
                    activeToolId = activeToolId,
                    canUndo = uiState.canUndo,
                    canRedo = uiState.canRedo,
                    isPlaying = uiState.isPlaying,
                    onionSkinEnabled = uiState.onionSkinEnabled,
                    neoState = neoState,
                    tokens = tokens,
                    canvasStage = liveCanvasStage,
                    onUpdateNeo = { neoState = it },
                    onBack = { viewModel.navigateTo(AppScreen.HOME) },
                    onSelectTool = { viewModel.selectTool(it) },
                    onSelectCanonicalTool = onSelectCanonicalTool,
                    onUndo = { viewModel.undo() },
                    onRedo = { viewModel.redo() },
                    onCopyFrame = {
                        viewModel.copySelection()
                        Toast.makeText(context, "Copiado", Toast.LENGTH_SHORT).show()
                    },
                    onPasteFrame = {
                        viewModel.pasteSelection()
                        Toast.makeText(context, "Colado", Toast.LENGTH_SHORT).show()
                    },
                    onSelectFrame = { viewModel.goToFrame(it) },
                    onAddFrame = { viewModel.addFrame() },
                    onPrevFrame = { viewModel.prevFrame() },
                    onNextFrame = { viewModel.nextFrame() },
                    onTogglePlay = { viewModel.togglePlayback() },
                    onToggleOnion = { viewModel.toggleOnionSkin() },
                    onToggleRuler = { rm ->
                        neoState = neoState.copy(rulerMode = rm)
                        if (rm != ClipNeoRulerMode.NONE && !uiState.gridRulerSettings.isEnabled) {
                            viewModel.toggleGridRuler()
                        } else if (rm == ClipNeoRulerMode.NONE && uiState.gridRulerSettings.isEnabled) {
                            viewModel.toggleGridRuler()
                        }
                    },
                    onSelectLayer = { viewModel.setActiveLayer(it) },
                    onAddLayer = { viewModel.addLayer() },
                    onToggleLayerVis = { viewModel.toggleLayerVisibility(it) },
                    onToggleLayerLock = { viewModel.toggleLayerLock(it) },
                    onChangeLayerOpacity = { idx, op -> viewModel.setLayerOpacity(idx, op) },
                    onDuplicateLayer = { viewModel.duplicateLayer(it) },
                    onOpenAudio = {
                        proStudioInitialTab = ProStudioTab.AUDIO_LIPSYNC
                        showProStudioSheet = true
                    },
                    onOpenExport = { viewModel.openDialog(EditorDialog.EXPORT) },
                    onOpenColorTheme = { showColorThemePicker = true },
                    onOpenLayoutSwitcher = { showThemeSwitcher = true },
                    onMoveLayerUp = { viewModel.moveLayerUp(it) },
                    onMoveLayerDown = { viewModel.moveLayerDown(it) },
                    audioTrackCount = uiState.project.mediaAssets.count { it.type == "audio" },
                    onOpenThreeWheels = { showThreeWheelsMenu = true },
                    onDuplicateFrame = { viewModel.duplicateCurrentFrame() },
                    onDeleteFrame = { viewModel.deleteCurrentFrame() },
                    onChangeFps = { viewModel.setFps(it) },
                    onDockAction = onDockAction,
                    onHeaderDragStart = onHeaderDragStart,
                    onHeaderDragMove = onHeaderDragMove,
                    onHeaderDragEnd = onHeaderDragEnd,
                    onHeaderDragCancel = onHeaderDragCancel,
                    onChangeLayerBlend = { layerIdx, blendName ->
                        val eff = when (blendName.lowercase()) {
                            "multiply" -> LayerBlendEffect.MULTIPLY
                            "screen" -> LayerBlendEffect.SCREEN
                            "overlay" -> LayerBlendEffect.OVERLAY
                            else -> LayerBlendEffect.NORMAL
                        }
                        viewModel.setLayerBlendEffect(layerIdx, eff)
                    },
                    onUpdateBgMode = { bgm ->
                        val cur = uiState.project.canvasBackground
                        val next = when (bgm) {
                            ClipNeoBgMode.SOLID -> cur.copy(style = CanvasBackgroundStyle.SOLIDO)
                            ClipNeoBgMode.PAPER -> cur.copy(style = CanvasBackgroundStyle.PAPEL, texturePattern = CanvasTexturePattern.PAPEL_GRANULADO)
                            ClipNeoBgMode.IMAGE -> cur.copy(style = CanvasBackgroundStyle.IMAGEM)
                        }
                        viewModel.updateCanvasBackground(next)
                    },
                    onUpdateBgColor = { bgc ->
                        viewModel.updateCanvasBackground(uiState.project.canvasBackground.copy(style = CanvasBackgroundStyle.SOLIDO, primaryColor = bgc))
                    },
                    onUpdateOnionSettings = { before, after, alpha ->
                        viewModel.updateOnionSkinSettings(
                            uiState.project.onionSkin.copy(prevFramesCount = before, nextFramesCount = after, opacity = alpha)
                        )
                    },
                    onTogglePaperGrid = { visible ->
                        viewModel.updateGridRulerSettings(uiState.gridRulerSettings.copy(isEnabled = visible))
                    },
                    onMoveFrame = { from, to -> viewModel.moveFrame(from, to) },
                    onCopyAndPasteFrameFrom = { srcIdx -> viewModel.copyAndReplaceFrameFrom(srcIdx) },
                    onRequestImportBrush = onRequestImportBrush,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )

                WorkspaceUiTheme.FLAX_NEO -> FlaxNeoWorkspace(
                    project = uiState.project,
                    currentFrameIndex = uiState.currentFrameIndex,
                    activeLayerIndex = uiState.activeLayerIndex,
                    selectedTool = uiState.selectedTool,
                    activeToolId = activeToolId,
                    currentColor = uiState.currentColor,
                    isPlaying = uiState.isPlaying,
                    onionSkinEnabled = uiState.onionSkinEnabled,
                    flaxState = flaxState,
                    dockLayout = dockLayout,
                    tokens = tokens,
                    density = density,
                    canvasStage = liveCanvasStage,
                    onUpdateFlax = { flaxState = it },
                    onSelectTool = { viewModel.selectTool(it) },
                    onSelectCanonicalTool = onSelectCanonicalTool,
                    onSelectColor = { viewModel.setColor(it) },
                    onSelectFrame = { viewModel.goToFrame(it) },
                    onSelectLayer = { viewModel.setActiveLayer(it) },
                    onToggleLayerVis = { viewModel.toggleLayerVisibility(it) },
                    onToggleLayerLock = { viewModel.toggleLayerLock(it) },
                    onInsertKeyframeF6 = { viewModel.duplicateCurrentFrame() },
                    onInsertBlankF7 = { viewModel.addFrame() },
                    onExtendFrameF5 = {
                        val curHold = uiState.project.frames.getOrNull(uiState.currentFrameIndex)?.holdFrames ?: 1
                        viewModel.setFrameHoldDuration(uiState.currentFrameIndex, (curHold + 1).coerceAtMost(8))
                    },
                    onTogglePlay = { viewModel.togglePlayback() },
                    onPrevFrame = { viewModel.prevFrame() },
                    onNextFrame = { viewModel.nextFrame() },
                    onToggleOnion = { viewModel.toggleOnionSkin() },
                    onChangeFps = { viewModel.setFps(it) },
                    onSetZoom = setZoomAbsolute,
                    onOpenSymbolLibrary = { viewModel.setSymbolLibraryOpen(true) },
                    onDockAction = onDockAction,
                    onHeaderDragStart = onHeaderDragStart,
                    onHeaderDragMove = onHeaderDragMove,
                    onHeaderDragEnd = onHeaderDragEnd,
                    onHeaderDragCancel = onHeaderDragCancel,
                    onSyncFiltersToPostEffects = { activeSet ->
                        val cur = uiState.project.camera3D.postEffects
                        viewModel.updateCameraPostEffects(
                            cur.copy(
                                radialBlur = if (FlaxFilterKind.BLUR in activeSet) flaxState.activeFilterBlur else 0f,
                                bloom = if (FlaxFilterKind.GLOW in activeSet) flaxState.activeFilterGlow else 0f,
                                vignette = if (FlaxFilterKind.DROP_SHADOW in activeSet) flaxState.activeFilterShadow else 0f
                            )
                        )
                    },
                    onPlaceRealSymbol = { symId ->
                        viewModel.placeSymbolInstanceFromLibrary(symbolId = symId, createNewSymbolLayer = false)
                        Toast.makeText(context, "Instância de símbolo inserida no palco!", Toast.LENGTH_SHORT).show()
                    },
                    onOpenCreateRealSymbol = { viewModel.openCreateSymbolDialog() },
                    onRequestImportBrush = onRequestImportBrush,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )

                WorkspaceUiTheme.KODANIMA_MOD -> Unit
            }

            // Collapsed panel restore strip across ALL 4 modes (in Clip Neo, skip default drawer unless user collapsed more)
            val collapsedPanels = dockLayout.collapsedPanels()
            val showCollapsedStrip = when (workspaceTheme) {
                WorkspaceUiTheme.CLIP_NEX -> collapsedPanels.any { it.id != "neo_layers_drawer" }
                WorkspaceUiTheme.KODANIMA_MOD -> false
                else -> collapsedPanels.isNotEmpty()
            }
            if (showCollapsedStrip) {
                DockCollapsedStrip(
                    collapsedPanels = collapsedPanels,
                    tokens = tokens,
                    onRestorePanel = { pid -> onDockAction("TOGGLE_COLLAPSE", pid, DockRegion.RIGHT, 0f, 0f) },
                    onResetLayout = { onDockAction("RESET_FACTORY", "", DockRegion.RIGHT, 0f, 0f) },
                    modifier = Modifier.zIndex(4f)
                )
            }
        }

        // Translucent magnetic snap-zone overlay computed in Rust (active theme accent)
        activeDockDrag?.let { drag ->
            DockSnapPreviewOverlay(drag = drag, tokens = tokens)
        }

        // Draggable / resizable floating dock windows managed by Rust DockManager across ALL 4 modes
        dockLayout.floatingPanels().forEach { panel ->
            StudioFloatingDockWindow(
                panel = panel,
                density = density,
                tokens = tokens,
                onMoveDeltaDp = { dx, dy -> onDockAction("MOVE_FLOATING", panel.id, DockRegion.FLOATING, dx, dy) },
                onResizeDeltaDp = { dw, dh -> onDockAction("RESIZE_FLOATING", panel.id, DockRegion.FLOATING, dw, dh) },
                onDockBack = {
                    val target = when {
                        panel.id.contains("timeline") -> DockRegion.BOTTOM
                        panel.id.contains("sub_tool") || panel.id.contains("tool_prop") || panel.id.contains("color_wheel") -> DockRegion.LEFT
                        else -> DockRegion.RIGHT
                    }
                    onDockAction("MOVE_REGION", panel.id, target, 0f, 0f)
                },
                onCloseCollapse = { onDockAction("TOGGLE_COLLAPSE", panel.id, DockRegion.COLLAPSED_EDGE, 0f, 0f) },
                onFloatDragMove = { cx, cy -> onHeaderDragMove(panel.id, cx, cy) },
                onFloatDragEnd = { cx, cy -> onHeaderDragEnd(panel.id, cx, cy) },
                onFloatDragCancel = onHeaderDragCancel
            ) {
                    RenderFloatingPanelContent(
                        panel = panel,
                        workspaceTheme = workspaceTheme,
                        project = uiState.project,
                        currentFrameIndex = uiState.currentFrameIndex,
                        activeLayerIndex = uiState.activeLayerIndex,
                        brushSize = uiState.brushSize,
                        brushOpacity = uiState.brushOpacity,
                        activePresetId = uiState.activeBrushPreset.id,
                        currentColor = uiState.currentColor,
                        zoom = uiState.zoom,
                        panX = uiState.panX,
                        panY = uiState.panY,
                        rotation = uiState.rotation,
                        isPlaying = uiState.isPlaying,
                        onionSkinEnabled = uiState.onionSkinEnabled,
                        studioParams = studioParams,
                        harmonyState = harmonyState,
                        tonyShowXsheet = tonyShowXsheet,
                        palette = palette,
                        tokens = tokens,
                        onUpdateHarmony = updateHarmony,
                        onUpdateStudioParams = { studioParams = it },
                        onSelectBrushPreset = { id ->
                            BrushPreset.ALL_NATIVE_PRESETS.firstOrNull { it.id == id }?.let { viewModel.selectBrushPreset(it) }
                        },
                        onChangeBrushSize = { viewModel.setBrushSize(it) },
                        onChangeBrushOpacity = { viewModel.setBrushOpacity(it) },
                        onSelectColor = { viewModel.setColor(it) },
                        onSwapColors = swapFgBgColor,
                        onSetZoom = setZoomAbsolute,
                        onSetRotation = setRotationAbsolute,
                        onFlipH = { viewModel.toggleMirrorCanvasHorizontal() },
                        onResetView = { viewModel.resetCanvasTransform() },
                        onSelectLayer = { viewModel.setActiveLayer(it) },
                        onAddLayer = { viewModel.addLayer() },
                        onDuplicateLayer = { viewModel.duplicateLayer(it) },
                        onDeleteLayer = { viewModel.deleteActiveLayer() },
                        onToggleLayerVis = { viewModel.toggleLayerVisibility(it) },
                        onToggleLayerLock = { viewModel.toggleLayerLock(it) },
                        onChangeLayerOpacity = { idx, op -> viewModel.setLayerOpacity(idx, op) },
                        onOpenFullLayers = { viewModel.openDialog(EditorDialog.LAYERS) },
                        onSelectFrame = { viewModel.goToFrame(it) },
                        onTogglePlay = { viewModel.togglePlayback() },
                        onPrevFrame = { viewModel.prevFrame() },
                        onNextFrame = { viewModel.nextFrame() },
                        onAddFrame = { viewModel.addFrame() },
                        onDuplicateFrame = { viewModel.duplicateCurrentFrame() },
                        onDeleteFrame = { viewModel.deleteCurrentFrame() },
                        onAddPeg = addQuickPeg,
                        onToggleOnion = { viewModel.toggleOnionSkin() },
                        onToggleLightTable = { updateHarmony(harmonyState.copy(lightTableEnabled = !harmonyState.lightTableEnabled)) },
                        onToggleXsheet = { tonyShowXsheet = !tonyShowXsheet },
                        onSetHold = { fi, h -> viewModel.setFrameHoldDuration(fi, h) },
                        onChangeFps = { viewModel.setFps(it) }
                    )
            }
        }

        // Floating 3-Wheels ("Mais Ferramentas") extras menu accessible in ALL 4 modes
        if (showThreeWheelsMenu) {
            Box(
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.TopEnd)
                    .padding(top = 56.dp, end = 8.dp)
                    .zIndex(50f)
            ) {
                ExtraToolsFloatingMenu(
                    visible = true,
                    onionSkinEnabled = uiState.onionSkinEnabled,
                    mirrorHorizontal = uiState.mirrorCanvasHorizontal,
                    isStylusOnlyMode = uiState.isStylusOnlyMode,
                    theme = baseTheme,
                    onDismiss = { showThreeWheelsMenu = false },
                    onOpenLayers = { viewModel.openDialog(EditorDialog.LAYERS) },
                    onToggleOnionSkin = { viewModel.toggleOnionSkin() },
                    onToggleMirror = { viewModel.toggleMirrorCanvasHorizontal() },
                    onPickReferenceImage = {
                        showThreeWheelsMenu = false
                        Toast.makeText(context, "Use o menu Camadas para importar imagem de referência.", Toast.LENGTH_SHORT).show()
                    },
                    onCopySelection = { viewModel.copySelection() },
                    onPasteSelection = { viewModel.pasteSelection() },
                    onToggleStylusOnly = { viewModel.setStylusOnlyMode(!uiState.isStylusOnlyMode) },
                    onResetCamera = { viewModel.resetCanvasTransform() },
                    onClearFrame = { viewModel.clearCurrentFrame() },
                    onOpenProjectSettings = { viewModel.openDialog(EditorDialog.PROJECT_SETTINGS) },
                    onSaveProject = {
                        viewModel.saveCurrentProject(context)
                        Toast.makeText(context, "Projeto salvo!", Toast.LENGTH_SHORT).show()
                    },
                    onExportProject = { viewModel.openDialog(EditorDialog.EXPORT) },
                    onNavigateBackHome = { viewModel.navigateTo(AppScreen.HOME) },
                    onOpenProStudio = { showProStudioSheet = true },
                    onOpenProQuickSearch = { showProQuickSearch = true },
                    onOpenWorkspaceTheme = { showColorThemePicker = true },
                    onSwitchUiMode = { showThemeSwitcher = true },
                    switchUiModeLabel = "Trocar Modo de Interface (${workspaceTheme.labelPt})"
                )
            }
        }
    }

    // Shared Dialogs
    if (showThemeSwitcher) {
        WorkspaceThemeSwitcherDialog(
            currentTheme = workspaceTheme,
            onSelectTheme = { viewModel.setWorkspaceUiTheme(it) },
            onDismiss = { showThemeSwitcher = false }
        )
    }

    if (showColorThemePicker) {
        ThreeWheelThemePickerDialog(
            currentTheme = baseTheme,
            customTheme = customThreeWheelTheme,
            palette = palette,
            onSelectPreset = { preset ->
                viewModel.setTheme(preset)
                val synced = ThreeWheelCustomTheme(false, preset.bg, preset.panel, preset.accent)
                customThreeWheelTheme = synced
                WorkspaceDockController.saveCustomTheme(context, synced)
            },
            onApplyThreeWheels = { custom ->
                customThreeWheelTheme = custom
                WorkspaceDockController.saveCustomTheme(context, custom)
            },
            onResetDefault = {
                val reset = ThreeWheelCustomTheme(false, baseTheme.bg, baseTheme.panel, baseTheme.accent)
                customThreeWheelTheme = reset
                WorkspaceDockController.saveCustomTheme(context, reset)
            },
            onOpenThreeWheelsExtras = { showThreeWheelsMenu = true },
            onDismiss = { showColorThemePicker = false }
        )
    }

    if (uiState.activeDialog == EditorDialog.PROJECT_SETTINGS) {
        ProjectSettingsDialog(
            project = uiState.project,
            savedCustomResolutions = uiState.preferences.savedCustomResolutions,
            onSaveCustomResolution = { n, w, h -> viewModel.saveCustomResolution(n, w, h) },
            onDeleteCustomResolution = { viewModel.deleteCustomResolution(it) },
            onUpdateProjectName = { viewModel.setProjectName(it) },
            onUpdateResolution = { viewModel.setResolution(it) },
            onUpdateFps = { viewModel.setFps(it) },
            onUpdateOnionSkin = { viewModel.updateOnionSkinSettings(it) },
            onClose = { viewModel.closeDialog() }
        )
    }

    if (uiState.activeDialog == EditorDialog.LAYERS) {
        LayersBottomSheet(
            layers = uiState.project.frames.getOrNull(uiState.currentFrameIndex)?.layers ?: emptyList(),
            activeLayerIndex = uiState.activeLayerIndex,
            mediaAssets = uiState.project.mediaAssets,
            onSelectLayer = { viewModel.setActiveLayer(it) },
            onAddLayer = { viewModel.addLayer() },
            onDeleteActiveLayer = { viewModel.deleteActiveLayer() },
            onToggleVisibility = { viewModel.toggleLayerVisibility(it) },
            onToggleLock = { viewModel.toggleLayerLock(it) },
            onChangeOpacity = { idx, op -> viewModel.setLayerOpacity(idx, op) },
            onMoveLayerUp = { viewModel.moveLayerUp(it) },
            onMoveLayerDown = { viewModel.moveLayerDown(it) },
            onDuplicateLayer = { viewModel.duplicateLayer(it) },
            onToggleClippingMask = { viewModel.toggleLayerClippingMask(it) },
            onDismiss = { viewModel.closeDialog() }
        )
    }

    if (uiState.activeDialog == EditorDialog.EXPORT) {
        ExportDialog(
            exportState = uiState.exportState,
            onExportMp4 = { viewModel.exportToMp4(context) },
            onExportWebm = { viewModel.exportToWebm(context) },
            onExportGif = { viewModel.exportToGif(context) },
            onExportSpriteSheet = { viewModel.exportToSpriteSheet(context) },
            onExportPngFrame = { viewModel.exportCurrentFramePng(context) },
            onExportFramePackZip = { viewModel.exportFramePackZip(context) },
            onExportTiffPackZip = { viewModel.exportFramePackZip(context, asTiff = true) },
            onExportProjectFile = { viewModel.exportProjectFile(context) },
            onDismissState = { viewModel.dismissExportState() },
            onClose = { viewModel.dismissExportState(); viewModel.closeDialog() },
            cameraEnabled = uiState.project.camera3D.isEnabled,
            cameraCropOnly = uiState.exportCameraCropOnly,
            onToggleCameraCropOnly = { viewModel.setExportCameraCropOnly(it) },
            renderEnhancement = uiState.project.renderEnhancement,
            onApplyRenderEnhancement = { w, h, aa, interp -> viewModel.applyRenderEnhancement(w, h, aa, interp) },
            onResetRenderEnhancement = { viewModel.resetRenderEnhancement() },
            exportSettings = uiState.exportSettings,
            projectWidth = uiState.project.resolution.width,
            projectHeight = uiState.project.resolution.height,
            projectFps = uiState.project.fps
        )
    }

    if (uiState.isCreateSymbolDialogOpen) {
        CreateSymbolDialog(
            defaultSymbolIndex = uiState.project.symbols.size + 1,
            selectionSummary = "Quadro ${uiState.currentFrameIndex + 1} (camada ativa)",
            theme = baseTheme,
            onDismiss = { viewModel.dismissCreateSymbolDialog() },
            onConfirm = { name, behavior, symbolType, regPreset ->
                viewModel.convertSelectionToSymbol(
                    name = name,
                    behavior = behavior,
                    symbolType = symbolType,
                    registrationPreset = regPreset
                )
                Toast.makeText(context, "Símbolo '$name' criado!", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (uiState.isSymbolLibraryOpen) {
        SymbolLibrarySheet(
            symbols = uiState.project.symbols,
            theme = baseTheme,
            currentSymbolTrackIndex = uiState.activeSymbolTrackIndex,
            hasExistingInstances = uiState.project.symbolInstances.isNotEmpty(),
            onDismiss = { viewModel.setSymbolLibraryOpen(false) },
            onPlaceInstance = { symId, newTrack ->
                viewModel.placeSymbolInstanceFromLibrary(symbolId = symId, createNewSymbolLayer = newTrack)
                viewModel.setSymbolLibraryOpen(false)
            },
            onDuplicateSymbol = { symId -> viewModel.duplicateSymbolDefinition(symId) }
        )
    }

    if (showProStudioSheet) {
        ProAnimationStudioSheet(
            initialTab = proStudioInitialTab,
            bundle = proBundle,
            deformSettings = deformSettings,
            currentFrameIndex = uiState.currentFrameIndex,
            totalFrames = uiState.project.frames.size.coerceAtLeast(1),
            fps = uiState.project.fps.coerceAtLeast(1),
            assets = proAssets,
            panelColor = palette.panel,
            accentColor = palette.accent,
            textColor = palette.text,
            onUpdateBundle = { updated ->
                proBundle = updated
                val pid = uiState.project.id
                scope.launch(Dispatchers.IO) { ProAnimationEngine.saveBundle(context, pid, updated) }
            },
            onUpdateDeform = { deformSettings = it },
            onApplyLiquifyDemoPass = { tool ->
                val strokes = viewModel.getActiveLayerStrokesForPro()
                if (strokes.isNotEmpty()) {
                    val cx = uiState.project.resolution.width * 0.5f
                    val cy = uiState.project.resolution.height * 0.5f
                    val dx = if (tool == CanvasDeformTool.LIQUIFY_PUSH || tool == CanvasDeformTool.SMUDGE) deformSettings.radiusPx * 0.35f else 0f
                    viewModel.replaceActiveLayerStrokesForPro(
                        ProAnimationEngine.applyLiquifyToStrokes(strokes, tool, cx, cy, cx + dx, cy, deformSettings.radiusPx, deformSettings.strength)
                    )
                }
            },
            onRecordedWavReady = { wavFile, cues ->
                viewModel.importAudioFile(context, Uri.fromFile(wavFile))
                val updated = proBundle.copy(lipSyncCues = cues)
                proBundle = updated
                scope.launch(Dispatchers.IO) { ProAnimationEngine.saveBundle(context, uiState.project.id, updated) }
            },
            onJumpToFrame = { idx -> viewModel.goToFrame(idx.coerceIn(0, (uiState.project.frames.size - 1).coerceAtLeast(0))) },
            onSaveCurrentFrameAsAsset = { name, cat ->
                val strokes = viewModel.getActiveLayerStrokesForPro()
                if (strokes.isNotEmpty()) {
                    scope.launch(Dispatchers.IO) {
                        val updated = ProAnimationEngine.saveAsset(context, name, cat, strokes)
                        withContext(Dispatchers.Main) { proAssets = updated }
                    }
                }
            },
            onInsertAssetIntoFrame = { item ->
                val strokes = ProAnimationEngine.deserializeStrokesCompact(item.strokesJson)
                if (strokes.isNotEmpty()) viewModel.addMultipleStrokesToCurrentLayer(strokes)
            },
            onDeleteAsset = { id ->
                scope.launch(Dispatchers.IO) {
                    val updated = ProAnimationEngine.deleteAsset(context, id)
                    withContext(Dispatchers.Main) { proAssets = updated }
                }
            },
            onExportSvg = {
                val proj = uiState.project
                val fi = uiState.currentFrameIndex
                scope.launch(Dispatchers.IO) {
                    val outDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "exports").apply { mkdirs() }
                    val out = File(outDir, "frame_${fi + 1}.svg")
                    val ok = ProAnimationEngine.exportFrameToSvg(proj, fi, out)
                    withContext(Dispatchers.Main) { Toast.makeText(context, if (ok) "SVG salvo: ${out.name}" else "Erro ao exportar SVG", Toast.LENGTH_SHORT).show() }
                }
            },
            onExportApng = {
                val proj = uiState.project
                val count = proj.frames.size.coerceAtMost(120)
                scope.launch(Dispatchers.IO) {
                    val list = ArrayList<android.graphics.Bitmap>(count)
                    try {
                        for (i in 0 until count) viewModel.renderFrameForProExport(i, 960)?.let { list.add(it) }
                        val outDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "exports").apply { mkdirs() }
                        val out = File(outDir, "animation.apng")
                        val ok = ProAnimationEngine.exportFramesToApng(list, proj.fps.coerceIn(1, 60), out)
                        withContext(Dispatchers.Main) { Toast.makeText(context, if (ok) "APNG salvo: ${out.name}" else "Erro ao exportar APNG", Toast.LENGTH_SHORT).show() }
                    } finally {
                        list.forEach { runCatching { KodanimaBitmapPool.release(it) } }
                    }
                }
            },
            onExportBackupZip = {
                val proj = uiState.project
                val snap = proBundle
                scope.launch(Dispatchers.IO) {
                    val outDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "exports").apply { mkdirs() }
                    val out = File(outDir, "${proj.name.replace(Regex("[^a-zA-Z0-9_-]"), "_")}_backup.zip")
                    val ok = ProAnimationEngine.exportLocalBackupZip(context, proj.name, proj.id, snap, out)
                    withContext(Dispatchers.Main) { Toast.makeText(context, if (ok) "Backup ZIP salvo: ${out.name}" else "Erro no backup ZIP", Toast.LENGTH_SHORT).show() }
                }
            },
            onRestoreBackupZip = { uri ->
                scope.launch(Dispatchers.IO) {
                    val restored = ProAnimationEngine.restoreLocalBackupZip(context, uri)
                    val refreshed = ProAnimationEngine.loadAssets(context)
                    if (restored != null) ProAnimationEngine.saveBundle(context, uiState.project.id, restored)
                    withContext(Dispatchers.Main) {
                        proAssets = refreshed
                        if (restored != null) proBundle = restored
                    }
                }
            },
            onOpenQuickSearch = { showProStudioSheet = false; showProQuickSearch = true },
            onDismiss = { showProStudioSheet = false }
        )
    }

    if (showProQuickSearch) {
        ProQuickSearchAndGuideDialog(
            panelColor = palette.panel,
            accentColor = palette.accent,
            textColor = palette.text,
            onJumpToTab = { tab -> proStudioInitialTab = tab; showProStudioSheet = true },
            onDismiss = { showProQuickSearch = false }
        )
    }

    if (showAnimTextDialog) {
        AlertDialog(
            onDismissRequest = { showAnimTextDialog = false },
            containerColor = palette.panel,
            title = { Text("Adicionar Texto", color = palette.text, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = animTextDraft,
                    onValueChange = { animTextDraft = it },
                    label = { Text("Texto") },
                    singleLine = false,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val content = animTextDraft.trim().ifEmpty { "Texto" }
                    viewModel.createAnimationFreeLooseTextQuick(
                        pendingAnimTextPos.first,
                        pendingAnimTextPos.second,
                        content
                    )
                    showAnimTextDialog = false
                }) {
                    Text("Inserir")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAnimTextDialog = false }) {
                    Text("Cancelar", color = palette.textDim)
                }
            }
        )
    }

    if (clipState.showFilterDialog) {
        StudioFilterDialog(
            effects = uiState.project.camera3D.postEffects,
            cameraEnabled = uiState.project.camera3D.isEnabled,
            tokens = tokens,
            onUpdateEffects = { viewModel.updateCameraPostEffects(it) },
            onResetEffects = { viewModel.resetCameraPostEffects() },
            onApplyStrokeFilter = applyStrokeFilterToActiveLayer,
            onApplyCameraPreset = { viewModel.applyCameraBuiltInEffect(it) },
            onToggleCamera = { viewModel.toggleCameraEnabled() },
            onDismiss = { clipState = clipState.copy(showFilterDialog = false) }
        )
    }
}

@Composable
private fun RenderFloatingPanelContent(
    panel: DockPanelState,
    workspaceTheme: WorkspaceUiTheme,
    project: com.example.model.AnimationProject,
    currentFrameIndex: Int,
    activeLayerIndex: Int,
    brushSize: Float,
    brushOpacity: Float,
    activePresetId: Int,
    currentColor: Long,
    zoom: Float,
    panX: Float,
    panY: Float,
    rotation: Float,
    isPlaying: Boolean,
    onionSkinEnabled: Boolean,
    studioParams: DesktopStudioParams,
    harmonyState: HarmonyWorkspaceState,
    tonyShowXsheet: Boolean,
    palette: com.example.ui.components.WorkspacePalette,
    tokens: com.example.model.RustThemeTokens,
    onUpdateHarmony: (HarmonyWorkspaceState) -> Unit,
    onUpdateStudioParams: (DesktopStudioParams) -> Unit,
    onSelectBrushPreset: (Int) -> Unit,
    onChangeBrushSize: (Float) -> Unit,
    onChangeBrushOpacity: (Float) -> Unit,
    onSelectColor: (Long) -> Unit,
    onSwapColors: () -> Unit,
    onSetZoom: (Float) -> Unit,
    onSetRotation: (Float) -> Unit,
    onFlipH: () -> Unit,
    onResetView: () -> Unit,
    onSelectLayer: (Int) -> Unit,
    onAddLayer: () -> Unit,
    onDuplicateLayer: (Int) -> Unit,
    onDeleteLayer: () -> Unit,
    onToggleLayerVis: (Int) -> Unit,
    onToggleLayerLock: (Int) -> Unit,
    onChangeLayerOpacity: (Int, Float) -> Unit,
    onOpenFullLayers: () -> Unit,
    onSelectFrame: (Int) -> Unit,
    onTogglePlay: () -> Unit,
    onPrevFrame: () -> Unit,
    onNextFrame: () -> Unit,
    onAddFrame: () -> Unit,
    onDuplicateFrame: () -> Unit,
    onDeleteFrame: () -> Unit,
    onAddPeg: () -> Unit,
    onToggleOnion: () -> Unit,
    onToggleLightTable: () -> Unit,
    onToggleXsheet: () -> Unit,
    onSetHold: (Int, Int) -> Unit,
    onChangeFps: (Int) -> Unit
) {
    when (panel.id) {
        "tony_node_view" -> HarmonyNodeViewPanel(harmonyState, Color(tokens.panel), Color(tokens.accent), Color(tokens.text), onUpdateHarmony, Modifier.fillMaxSize())
        "tony_pegs" -> HarmonyPegsAndDeformersPanel(harmonyState, Color(tokens.panel), Color(tokens.accent), Color(tokens.text), onUpdateHarmony, Modifier.fillMaxSize())
        "tony_timeline" -> if (tonyShowXsheet) {
            HarmonyXsheetPanel(project, harmonyState, currentFrameIndex, Color(tokens.panel), Color(tokens.accent), Color(tokens.text), onSelectFrame, onSetHold, Modifier.fillMaxSize())
        } else {
            HarmonyAuthenticTimeline(
                project, currentFrameIndex, activeLayerIndex, isPlaying, onionSkinEnabled, tonyShowXsheet, palette,
                onSelectFrame, onSelectLayer, onToggleLayerVis, onToggleLayerLock, onTogglePlay, onPrevFrame, onNextFrame,
                onAddFrame, onDuplicateFrame, onDeleteFrame, onAddPeg, onToggleOnion, onToggleXsheet, onSetHold, onChangeFps,
                Modifier.fillMaxSize()
            )
        }
        "clip_sub_tool", "clip_tool_prop", "clip_color_wheel" -> CspAuthenticLeftDock(
            brushSize, brushOpacity, activePresetId, currentColor, studioParams, palette,
            onSelectBrushPreset, onChangeBrushSize, onChangeBrushOpacity, onUpdateStudioParams, onSelectColor, onSwapColors,
            Modifier.fillMaxSize()
        )
        "clip_navigator" -> CspNavigatorWidget(project, currentFrameIndex, zoom, panX, panY, rotation, palette, onSetZoom, onSetRotation, onFlipH, onResetView, Modifier.fillMaxSize())
        "clip_layers" -> CspLayerInspectorDock(
            project, currentFrameIndex, activeLayerIndex, studioParams, palette,
            onSelectLayer, onAddLayer, onDuplicateLayer, onDeleteLayer, onToggleLayerVis, onToggleLayerLock,
            onChangeLayerOpacity, { idx, m -> onUpdateStudioParams(studioParams.copy(layerBlendModes = studioParams.layerBlendModes + (idx to m))) },
            onOpenFullLayers, Modifier.fillMaxSize(), tokens
        )
        "clip_timeline" -> ClipStudioAuthenticTimeline(
            project, currentFrameIndex, activeLayerIndex, isPlaying, onionSkinEnabled, harmonyState.lightTableEnabled, palette,
            onSelectFrame, onSelectLayer, onToggleLayerVis, onTogglePlay, onPrevFrame, onNextFrame,
            onAddFrame, onDuplicateFrame, onDeleteFrame, onToggleOnion, onToggleLightTable, Modifier.fillMaxSize()
        )
        "flax_properties", "flax_library", "flax_timeline" -> Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(panel.title, color = Color(tokens.accent), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text("Use o botão ↩ para acoplar novamente no ${workspaceTheme.labelPt}.", color = Color(tokens.textDim), fontSize = 8.5.sp)
        }
        else -> Box(modifier = Modifier.fillMaxSize().border(0.4.dp, Color(tokens.border)).padding(8.dp)) {
            if (workspaceTheme == WorkspaceUiTheme.TONY_MODE) {
                HarmonySubstitutionsAndMasterPanel(harmonyState, Color(tokens.panel), Color(tokens.accent), Color(tokens.text), onUpdateHarmony, Modifier.fillMaxSize())
            } else {
                Text(panel.title, color = Color(tokens.text), fontSize = 9.sp)
            }
        }
    }
}
