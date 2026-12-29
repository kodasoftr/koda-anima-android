package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.engine.NativeRustBridge
import com.example.model.AnimationProject
import com.example.model.BrushPreset
import com.example.model.ClipBorderMode
import com.example.model.ClipExpressionColor
import com.example.model.ClipModeState
import com.example.model.ClipSelectionSubTool
import com.example.model.ClipVectorEraserMode
import com.example.model.DockLayoutState
import com.example.model.DockRegion
import com.example.model.RustThemeTokens
import com.example.model.ToolType

/**
 * Dedicated **Clip Mode** workspace (reference: illustration & cel animation studio, image #2).
 *
 * Authentic 4-column layout:
 *  1. Narrow vertical `Tool` strip on far left
 *  2. Resizable Left Dock: `Sub Tool` (with category tabs + Rust waveforms), `Tool Property`
 *     (`Brush Size`, `Opacity`, `Anti-aliasing` 4 levels, `Stabilization`, `Close Gap`, `Vector Eraser`),
 *     and `Color Wheel | Color Set | Color Slider`
 *  3. Center clipped Canvas with document tab strip + bottom status bar
 *  4. Resizable Right Dock: `Navigator` (+ Sub View), `Layer Property` (`Border Effect`, `Tone`
 *     screentone, `Expression Color`), and `Layer` (`Animation Folder`, Blend Mode, Opacity,
 *     `Reference Layer`, `Mask`, thumbnails)
 *  5. Bottom `Timeline | All sides view` (`Animation Folder` / `Animation Cel` matrix + `Light Table`)
 */
@Composable
fun ClipModeWorkspace(
    project: AnimationProject,
    currentFrameIndex: Int,
    activeLayerIndex: Int,
    selectedTool: ToolType,
    activeToolId: String = "pen",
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
    lightTableEnabled: Boolean,
    mirrorHorizontal: Boolean,
    studioParams: DesktopStudioParams,
    clipState: ClipModeState,
    dockLayout: DockLayoutState,
    tokens: RustThemeTokens,
    density: Float,
    canvasStage: @Composable (Modifier) -> Unit,
    onUpdateClip: (ClipModeState) -> Unit,
    onUpdateStudioParams: (DesktopStudioParams) -> Unit,
    onSelectTool: (ToolType) -> Unit,
    onSelectCanonicalTool: (rawId: String, mappedTool: ToolType) -> Unit = { _, t -> onSelectTool(t) },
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
    onAddCel: () -> Unit,
    onDuplicateCel: () -> Unit,
    onDeleteCel: () -> Unit,
    onToggleOnion: () -> Unit,
    onToggleLightTable: () -> Unit,
    onDockAction: (action: String, panelId: String, region: DockRegion, da: Float, db: Float) -> Unit,
    hasActiveSelection: Boolean = false,
    onToggleClippingMask: (Int) -> Unit = {},
    onSelDeselect: () -> Unit = {},
    onSelInvert: () -> Unit = {},
    onSelExpand: () -> Unit = {},
    onSelShrink: () -> Unit = {},
    onSelCut: () -> Unit = {},
    onSelCopy: () -> Unit = {},
    onSelPasteInPlace: () -> Unit = {},
    onSelFill: () -> Unit = {},
    onSelFlipH: () -> Unit = {},
    onSelRotate90: () -> Unit = {},
    onSelNewLayer: () -> Unit = {},
    onSelDelete: () -> Unit = {},
    onSelDeleteOutside: () -> Unit = {},
    onHeaderDragStart: ((panelId: String, title: String, rootXDp: Float, rootYDp: Float) -> Unit)? = null,
    onHeaderDragMove: ((panelId: String, rootXDp: Float, rootYDp: Float) -> Unit)? = null,
    onHeaderDragEnd: ((panelId: String, rootXDp: Float, rootYDp: Float) -> Unit)? = null,
    onHeaderDragCancel: (() -> Unit)? = null,
    importedBrushes: List<BrushPreset> = emptyList(),
    onRequestImportBrush: () -> Unit = {},
    onAssignLayerFolder: (Int, String?) -> Unit = { _, _ -> },
    onMoveLayerUp: (Int) -> Unit = {},
    onMoveLayerDown: (Int) -> Unit = {},
    onToggleCameraEnabled: () -> Unit = {},
    onAddCameraKeyframe: () -> Unit = {},
    onDeleteCameraKeyframe: (Int) -> Unit = {},
    onNudgeCamera: (Float, Float) -> Unit = { _, _ -> },
    onZoomCamera: (Float) -> Unit = {},
    onRotateCamera: (Float) -> Unit = {},
    onResetCamera: () -> Unit = {},
    onToggleLoopPlayback: () -> Unit = {},
    onChangeFps: (Int) -> Unit = {},
    onOpenFilterDialog: () -> Unit = {},
    onSpecifyCelFromFrame: (Int) -> Unit = {},
    onChangeLayerBlendMode: (Int, Int) -> Unit = { _, _ -> },
    onUpdateLightTableOpacity: (Float) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = tokens.toWorkspacePalette()
    val rawLeftDockW = dockLayout.leftDockDp.coerceIn(92f, 280f)
    val rawRightDockW = dockLayout.rightDockDp.coerceIn(108f, 300f)
    val bottomDockH = dockLayout.bottomDockDp.coerceIn(88f, 260f)

    val showLeftDock = studioParams.showSubTool || studioParams.showToolProperty || studioParams.showColorWheel
    val showRightDock = studioParams.showNavigator || studioParams.showLayers
    val timelinePanel = dockLayout.panel("clip_timeline")
    val showBottomTimeline = studioParams.showTimeline &&
        (timelinePanel?.let { !it.collapsed && it.region == DockRegion.BOTTOM } ?: true)
    val showTopTimeline = studioParams.showTimeline &&
        (timelinePanel?.let { !it.collapsed && it.region == DockRegion.TOP } ?: false)

    val cam = project.camera3D
    val camKeyframes = cam.keyframes.map { it.frameIndex }.toSet()

    Column(modifier = modifier.fillMaxSize().background(Color(tokens.bg))) {
        if (showTopTimeline) {
            Column(modifier = Modifier.fillMaxWidth().height(bottomDockH.dp).zIndex(2f).clipToBounds()) {
                StudioDockPanelHeader(
                    title = if (clipState.timelineTab == 0) "Timeline" else "All sides view",
                    panelId = "clip_timeline",
                    tokens = tokens,
                    onCollapse = { onDockAction("TOGGLE_COLLAPSE", it, DockRegion.COLLAPSED_EDGE, 0f, 0f) },
                    onMoveRegion = { pid, reg -> onDockAction("MOVE_REGION", pid, reg, 0f, 0f) },
                    onHeaderDragStart = onHeaderDragStart,
                    onHeaderDragMove = onHeaderDragMove,
                    onHeaderDragEnd = onHeaderDragEnd,
                    onHeaderDragCancel = onHeaderDragCancel
                )
                ClipStudioAuthenticTimeline(
                    project = project,
                    currentFrameIndex = currentFrameIndex,
                    activeLayerIndex = activeLayerIndex,
                    isPlaying = isPlaying,
                    onionSkinEnabled = onionSkinEnabled,
                    lightTableEnabled = lightTableEnabled,
                    palette = palette,
                    onSelectFrame = onSelectFrame,
                    onSelectLayer = onSelectLayer,
                    onToggleLayerVis = onToggleLayerVis,
                    onTogglePlay = onTogglePlay,
                    onPrevFrame = onPrevFrame,
                    onNextFrame = onNextFrame,
                    onAddCel = onAddCel,
                    onDuplicateCel = onDuplicateCel,
                    onDeleteCel = onDeleteCel,
                    onToggleOnion = onToggleOnion,
                    onToggleLightTable = onToggleLightTable,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    loopPlayback = clipState.loopPlayback,
                    onToggleLoop = onToggleLoopPlayback,
                    collapsedFolderIds = clipState.collapsedFolderIds,
                    onToggleFolderCollapse = { fId ->
                        val next = if (fId in clipState.collapsedFolderIds) clipState.collapsedFolderIds - fId else clipState.collapsedFolderIds + fId
                        onUpdateClip(clipState.copy(collapsedFolderIds = next))
                    },
                    onCreateFolder = { onAssignLayerFolder(activeLayerIndex, "Pasta ${currentFrameIndex + 1}") },
                    camera2DEnabled = cam.isEnabled,
                    camera2DKeyFrames = camKeyframes,
                    onToggleCamera2D = onToggleCameraEnabled,
                    onAddCameraKeyframe = onAddCameraKeyframe,
                    onDeleteCameraKeyframe = onDeleteCameraKeyframe,
                    onChangeFps = onChangeFps,
                    onOpenSpecifyCel = { onUpdateClip(clipState.copy(specifyCelDialogOpen = true)) },
                    layerKeyframesEnabled = activeLayerIndex in clipState.keyframeLayerIndices,
                    onToggleLayerKeyframes = {
                        val next = if (activeLayerIndex in clipState.keyframeLayerIndices) {
                            clipState.keyframeLayerIndices - activeLayerIndex
                        } else {
                            clipState.keyframeLayerIndices + activeLayerIndex
                        }
                        onUpdateClip(clipState.copy(keyframeLayerIndices = next))
                    }
                )
            }
            DockSplitterHorizontal(Color(tokens.border), Color(tokens.accent)) { dy ->
                onDockAction("RESIZE_TOP_DOCK", "", DockRegion.TOP, 0f, dy / density)
            }
        }
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val isNarrowPortrait = maxWidth < 600.dp
            val toolStripW = if (isNarrowPortrait) 28.dp else 36.dp
            val availW = maxWidth.value
            // On compact portrait screens cap side docks so center canvas always stays spacious and usable
            val leftDockW = if (isNarrowPortrait && showLeftDock) {
                rawLeftDockW.coerceIn(82f, if (showRightDock) (availW * 0.27f).coerceAtLeast(86f) else (availW * 0.38f).coerceAtLeast(96f))
            } else {
                rawLeftDockW
            }
            val rightDockW = if (isNarrowPortrait && showRightDock) {
                rawRightDockW.coerceIn(86f, if (showLeftDock) (availW * 0.28f).coerceAtLeast(90f) else (availW * 0.40f).coerceAtLeast(100f))
            } else {
                rawRightDockW
            }

            Row(modifier = Modifier.fillMaxSize()) {
                // 1. Far-left Tool icon strip (elevated above splitters & canvas stage)
                Column(
                    modifier = Modifier
                        .width(toolStripW)
                    .fillMaxHeight()
                    .zIndex(8f)
                    .clipToBounds()
                    .background(Color(tokens.panel))
                    .border(0.5.dp, Color(tokens.border))
                    .padding(vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val clipTools = listOf(
                    Triple("operation", Icons.Default.NearMe, ToolType.SELECTION_ARROW),
                    Triple("lasso", Icons.Default.SelectAll, ToolType.LASSO),
                    Triple("wand", Icons.Default.AutoFixHigh, ToolType.MAGIC_WAND),
                    Triple("eyedropper", Icons.Default.Colorize, ToolType.EYEDROPPER),
                    Triple("pen", Icons.Default.Create, ToolType.PEN),
                    Triple("pencil", Icons.Default.Edit, ToolType.PENCIL),
                    Triple("brush", Icons.Default.Brush, ToolType.BRUSH),
                    Triple("eraser", Icons.Default.Gesture, ToolType.ERASER),
                    Triple("fill", Icons.Default.FormatColorFill, ToolType.BUCKET),
                    Triple("figure", Icons.Default.HorizontalRule, ToolType.LINE),
                    Triple("bezier", Icons.Default.Timeline, ToolType.BEZIER_PEN),
                    Triple("mesh", Icons.Default.Hub, ToolType.RIG_BONES),
                    Triple("text", Icons.Default.TextFields, ToolType.TEXT)
                )
                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    clipTools.forEach { (id, icon, tool) ->
                        val active = activeToolId.equals(id, ignoreCase = true) ||
                            (activeToolId.isBlank() && selectedTool == tool)
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (active) Color(tokens.accent) else Color.Transparent)
                                .border(if (active) 1.dp else 0.dp, Color(tokens.accent), RoundedCornerShape(4.dp))
                                .clickable {
                                    val cat = when (id) {
                                        "pen" -> "Pen"
                                        "pencil" -> "Pencil"
                                        "brush" -> "Brush"
                                        "eraser" -> "Eraser"
                                        else -> clipState.toolCategory
                                    }
                                    onUpdateClip(clipState.copy(toolCategory = cat))
                                    onSelectCanonicalTool(id, tool)
                                }
                                .testTag("clip_tool_$id"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                icon,
                                contentDescription = tool.labelPt,
                                tint = if (active) tokens.accentFgColor else tokens.iconColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .padding(top = 3.dp)
                        .size(26.dp)
                        .clickable(onClick = onSwapColors)
                        .testTag("clip_swap_colors")
                ) {
                    Box(Modifier.size(13.dp).align(Alignment.BottomEnd).background(Color(studioParams.secondaryColor)).border(0.6.dp, Color(tokens.border)))
                    Box(Modifier.size(13.dp).align(Alignment.TopStart).background(Color(currentColor)).border(0.9.dp, Color(tokens.text)))
                }
            }

            // 2. Left Dock: Sub Tool / Tool Property / Color Wheel | Color Set | Color Slider
            if (showLeftDock) {
                Column(
                    modifier = Modifier
                        .width(leftDockW.dp)
                        .fillMaxHeight()
                        .zIndex(2f)
                        .clipToBounds()
                        .background(Color(tokens.panel))
                        .border(0.5.dp, Color(tokens.border))
                        .verticalScroll(rememberScrollState())
                        .padding(3.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (studioParams.showSubTool) {
                        StudioDockPanelHeader(
                            title = "Sub Tool [${clipState.toolCategory}]",
                            panelId = "clip_sub_tool",
                            tokens = tokens,
                            onCollapse = { onDockAction("TOGGLE_COLLAPSE", it, DockRegion.COLLAPSED_EDGE, 0f, 0f) },
                            onMoveRegion = { pid, reg -> onDockAction("MOVE_REGION", pid, reg, 0f, 0f) },
                            onHeaderDragStart = onHeaderDragStart,
                            onHeaderDragMove = onHeaderDragMove,
                            onHeaderDragEnd = onHeaderDragEnd,
                            onHeaderDragCancel = onHeaderDragCancel,
                            trailing = {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(Color(tokens.accent).copy(alpha = 0.22f))
                                        .clickable(onClick = onRequestImportBrush)
                                        .padding(horizontal = 3.dp, vertical = 1.dp)
                                        .testTag("clip_import_brush_btn"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(1.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "Importar pincel", tint = Color(tokens.accent), modifier = Modifier.size(9.dp))
                                    Text("Imp", color = Color(tokens.accent), fontSize = 6.2.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        )
                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            listOf("Pen", "Pencil", "Marker", "Brush", "Airbrush", "Eraser", "Import").forEach { cat ->
                                val sel = clipState.toolCategory == cat
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(if (sel) Color(tokens.accent) else Color(tokens.panelAlt))
                                        .clickable { onUpdateClip(clipState.copy(toolCategory = cat)) }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        if (cat == "Import" && importedBrushes.isNotEmpty()) "Imp(${importedBrushes.size})" else cat,
                                        color = if (sel) tokens.accentFgColor else Color(tokens.textDim),
                                        fontSize = 6.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth().background(Color(tokens.bg).copy(0.45f)).border(0.5.dp, Color(tokens.border)).padding(2.dp),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            val allBrushes = BrushPreset.ALL_NATIVE_PRESETS + importedBrushes
                            val catPresets = when (clipState.toolCategory) {
                                "Pen" -> allBrushes.filter {
                                    it.toolType == ToolType.PEN || it.shortLabel.contains("Pen", true) || it.shortLabel.contains("Ink", true)
                                }
                                "Pencil" -> allBrushes.filter {
                                    it.toolType == ToolType.PENCIL || it.shortLabel.contains("Pencil", true) || it.shortLabel.contains("Charcoal", true) || it.shortLabel.contains("Chalk", true)
                                }
                                "Marker" -> allBrushes.filter {
                                    it.shortLabel.contains("Marker", true) || it.shortLabel.contains("Chalk", true) || it.shortLabel.contains("Basic", true) || it.shortLabel.contains("Flat", true)
                                }
                                "Airbrush" -> allBrushes.filter {
                                    it.shortLabel.contains("Airbrush", true) || it.shortLabel.contains("Soft", true) || it.shortLabel.contains("Glow", true)
                                }
                                "Eraser" -> allBrushes.filter {
                                    it.toolType == ToolType.ERASER || it.shortLabel.contains("Airbrush", true) || it.shortLabel.contains("Wet", true) || it.shortLabel.contains("Basic", true)
                                }
                                "Import" -> importedBrushes
                                else -> allBrushes.filter {
                                    it.toolType == ToolType.BRUSH || it.shortLabel.contains("Peaches", true) || it.shortLabel.contains("Dry", true) || it.shortLabel.contains("Glaze", true)
                                }
                            }.let { if (clipState.toolCategory == "Import") it else it.ifEmpty { BrushPreset.ALL_NATIVE_PRESETS } }.take(18)

                            if (clipState.toolCategory == "Import" && catPresets.isEmpty()) {
                                Text(
                                    "Use o botão + Imp acima (.kpp / .sut / .abr / .bundle)",
                                    color = Color(tokens.textDim),
                                    fontSize = 6.6.sp,
                                    modifier = Modifier.padding(4.dp)
                                )
                            } else {
                                catPresets.forEach { preset ->
                                    val sel = preset.id == activePresetId
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(20.dp)
                                            .background(if (sel) tokens.timelineSelectionColor else Color.Transparent)
                                            .clickable { onSelectBrushPreset(preset.id) }
                                            .padding(horizontal = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        CspStrokeWaveformPreview(
                                            preset = preset,
                                            brushSize = preset.defaultSize.coerceIn(4f, 18f),
                                            stabilization = studioParams.stabilization,
                                            antiAliasLevel = studioParams.antiAliasingLevel,
                                            inkColor = if (sel) Color(tokens.accent) else Color(tokens.text),
                                            modifier = Modifier.width(28.dp).height(13.dp)
                                        )
                                        Text(
                                            preset.shortLabel,
                                            color = if (sel) Color(tokens.accent) else Color(tokens.text),
                                            fontSize = 7.4.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (preset.isImportedKrita) {
                                            Text(
                                                preset.textureSymbol.take(1),
                                                color = Color(tokens.accent),
                                                fontSize = 6.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (studioParams.showToolProperty) {
                        StudioDockPanelHeader(
                            title = "Tool Property [${activeToolId}]",
                            panelId = "clip_tool_prop",
                            tokens = tokens,
                            onCollapse = { onDockAction("TOGGLE_COLLAPSE", it, DockRegion.COLLAPSED_EDGE, 0f, 0f) },
                            onMoveRegion = { pid, reg -> onDockAction("MOVE_REGION", pid, reg, 0f, 0f) },
                            onHeaderDragStart = onHeaderDragStart,
                            onHeaderDragMove = onHeaderDragMove,
                            onHeaderDragEnd = onHeaderDragEnd,
                            onHeaderDragCancel = onHeaderDragCancel
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth().background(Color(tokens.bg).copy(0.35f)).border(0.5.dp, Color(tokens.border)).padding(4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            ClipSliderRow("Brush Size", "${brushSize.toInt()} px", brushSize.coerceIn(1f, 120f), 1f..120f, tokens, onChangeBrushSize)
                            ClipSliderRow("Opacity", "${(brushOpacity * 100).toInt()}%", brushOpacity.coerceIn(0.05f, 1f), 0.05f..1f, tokens, onChangeBrushOpacity)
                            ClipSliderRow("Stabilization", "${studioParams.stabilization}", studioParams.stabilization.toFloat(), 0f..100f, tokens) {
                                onUpdateStudioParams(studioParams.copy(stabilization = it.toInt()))
                            }
                            ClipSliderRow("Post Correction", "L${clipState.postCorrection}", clipState.postCorrection.toFloat(), 0f..5f, tokens) {
                                onUpdateClip(clipState.copy(postCorrection = it.toInt()))
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Anti-alias", color = Color(tokens.textDim), fontSize = 7.2.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    listOf("∅", "W", "M", "S").forEachIndexed { lvl, sym ->
                                        val sel = studioParams.antiAliasingLevel == lvl
                                        Box(
                                            Modifier.size(15.dp).clip(RoundedCornerShape(2.dp)).background(if (sel) Color(tokens.accent) else Color(tokens.panelAlt))
                                                .clickable { onUpdateStudioParams(studioParams.copy(antiAliasingLevel = lvl)) },
                                            contentAlignment = Alignment.Center
                                        ) { Text(sym, color = if (sel) tokens.accentFgColor else Color(tokens.text), fontSize = 7.sp, fontWeight = FontWeight.Bold) }
                                    }
                                }
                            }
                            ClipSliderRow(
                                "Close Gap (${NativeRustBridge.closeGapLevelToPx(clipState.closeGapLevel)}px)",
                                "L${clipState.closeGapLevel}",
                                clipState.closeGapLevel.toFloat(),
                                0f..5f,
                                tokens
                            ) { onUpdateClip(clipState.copy(closeGapLevel = it.toInt())) }
                            ClipSliderRow(
                                "Area Scaling",
                                "${NativeRustBridge.clipEffectiveFillExpandPx(clipState.areaScalingPx)}px",
                                clipState.areaScalingPx.toFloat(),
                                -8f..12f,
                                tokens
                            ) { onUpdateClip(clipState.copy(areaScalingPx = it.toInt())) }
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                ClipSelectionSubTool.entries.forEach { st ->
                                    val sel = clipState.selectionSubTool == st
                                    Box(
                                        Modifier
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(if (sel) Color(tokens.accent) else Color(tokens.panelAlt))
                                            .clickable {
                                                onUpdateClip(clipState.copy(selectionSubTool = st))
                                                val mapped = if (st == ClipSelectionSubTool.WAND) ToolType.MAGIC_WAND else ToolType.LASSO
                                                onSelectCanonicalTool(if (st == ClipSelectionSubTool.WAND) "wand" else "lasso", mapped)
                                            }
                                            .padding(horizontal = 4.dp, vertical = 1.dp)
                                            .testTag("clip_sel_sub_${st.id}")
                                    ) { Text(st.labelPt, color = if (sel) tokens.accentFgColor else Color(tokens.textDim), fontSize = 6.2.sp, fontWeight = FontWeight.Bold) }
                                }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Vec Eraser", color = Color(tokens.textDim), fontSize = 7.sp)
                                Box(
                                    Modifier.clip(RoundedCornerShape(2.dp)).background(Color(tokens.panelAlt)).border(0.4.dp, Color(tokens.border), RoundedCornerShape(2.dp))
                                        .clickable {
                                            val all = ClipVectorEraserMode.entries
                                            val next = all[(all.indexOf(clipState.vectorEraserMode) + 1) % all.size]
                                            onUpdateClip(clipState.copy(vectorEraserMode = next))
                                        }.padding(horizontal = 4.dp, vertical = 1.dp)
                                ) { Text(clipState.vectorEraserMode.labelPt, color = Color(tokens.accent), fontSize = 6.8.sp, fontWeight = FontWeight.Bold) }
                            }
                        }
                    }

                    if (studioParams.showColorWheel) {
                        StudioDockPanelHeader(
                            title = "Color",
                            panelId = "clip_color_wheel",
                            tokens = tokens,
                            onCollapse = { onDockAction("TOGGLE_COLLAPSE", it, DockRegion.COLLAPSED_EDGE, 0f, 0f) },
                            onMoveRegion = { pid, reg -> onDockAction("MOVE_REGION", pid, reg, 0f, 0f) },
                            onHeaderDragStart = onHeaderDragStart,
                            onHeaderDragMove = onHeaderDragMove,
                            onHeaderDragEnd = onHeaderDragEnd,
                            onHeaderDragCancel = onHeaderDragCancel
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            listOf("Wheel", "Set", "Slider").forEachIndexed { idx, lbl ->
                                val sel = clipState.colorTab == idx
                                Box(
                                    Modifier.weight(1f).background(if (sel) Color(tokens.accent) else Color(tokens.panelAlt))
                                        .clickable { onUpdateClip(clipState.copy(colorTab = idx)) }.padding(vertical = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) { Text(lbl, color = if (sel) tokens.accentFgColor else Color(tokens.textDim), fontSize = 6.8.sp, fontWeight = FontWeight.Bold) }
                            }
                        }
                        AnimatedContent(
                            targetState = clipState.colorTab,
                            transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(100)) },
                            label = "clip_color_tab"
                        ) { colorTab ->
                        when (colorTab) {
                            0 -> CspColorWheelWidget(currentColor, studioParams.secondaryColor, palette, onSelectColor, onSwapColors)
                            1 -> {
                                val set = listOf(0xFF000000L, 0xFF333333L, 0xFF888888L, 0xFFFFFFFFL, 0xFFFF3B5CL, 0xFF3FA9F5L, 0xFF4CD964L, 0xFFFFCC00L, 0xFF9B7BFFL, 0xFFFF7A00L, 0xFF795548L, 0xFFE91E63L)
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(2.dp)) {
                                    set.chunked(4).forEach { r ->
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                            r.forEach { argb ->
                                                Box(
                                                    Modifier.weight(1f).height(16.dp).background(Color(argb))
                                                        .border(if (currentColor == argb) 1.5.dp else 0.4.dp, if (currentColor == argb) Color(tokens.accent) else Color(tokens.border))
                                                        .clickable { onSelectColor(argb) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            else -> {
                                val hsv = NativeRustBridge.argbToHsv(currentColor.toInt())
                                Column(Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    ClipSliderRow("H", "${hsv[0].toInt()}°", hsv[0], 0f..360f, tokens) {
                                        onSelectColor(NativeRustBridge.hsvToArgb(it, hsv[1], hsv[2], 255).toLong() and 0xFFFFFFFFL)
                                    }
                                    ClipSliderRow("S", "${(hsv[1] * 100).toInt()}%", hsv[1], 0f..1f, tokens) {
                                        onSelectColor(NativeRustBridge.hsvToArgb(hsv[0], it, hsv[2], 255).toLong() and 0xFFFFFFFFL)
                                    }
                                    ClipSliderRow("V", "${(hsv[2] * 100).toInt()}%", hsv[2], 0f..1f, tokens) {
                                        onSelectColor(NativeRustBridge.hsvToArgb(hsv[0], hsv[1], it, 255).toLong() and 0xFFFFFFFFL)
                                    }
                                }
                            }
                        }
                        }
                    }
                }
                DockSplitterVertical(Color(tokens.border), Color(tokens.accent)) { dx ->
                    onDockAction("RESIZE_LEFT_DOCK", "", DockRegion.LEFT, dx / density, 0f)
                }
            }

            // 3. Center clipped Canvas + document tab strip + status bar
            Column(modifier = Modifier.weight(1f).fillMaxHeight().zIndex(0f).clipToBounds()) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(19.dp).background(Color(tokens.header)).border(0.4.dp, Color(tokens.border)).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.background(Color(tokens.panelAlt)).border(0.4.dp, Color(tokens.accent)).padding(horizontal = 6.dp, vertical = 1.dp)
                    ) { Text("${project.name}*", color = Color(tokens.text), fontSize = 7.6.sp, fontWeight = FontWeight.SemiBold) }
                    Spacer(Modifier.weight(1f))
                    Text("${project.resolution.width}×${project.resolution.height}px", color = Color(tokens.textDim), fontSize = 7.2.sp)
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                    canvasStage(Modifier.fillMaxSize().clipToBounds())
                    // Subtle Clip Studio EX inner blue frame guide (matches reference screenshot)
                    androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                        val insetX = size.width * 0.08f
                        val insetY = size.height * 0.10f
                        drawRect(
                            color = Color(0xFF5A6EC8).copy(alpha = 0.45f),
                            topLeft = androidx.compose.ui.geometry.Offset(insetX, insetY),
                            size = androidx.compose.ui.geometry.Size(
                                (size.width - insetX * 2f).coerceAtLeast(1f),
                                (size.height - insetY * 2f).coerceAtLeast(1f)
                            ),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f)
                        )
                    }
                    if (hasActiveSelection) {
                        SelectionLauncherBar(
                            tokens = tokens,
                            onDeselect = onSelDeselect,
                            onInvert = onSelInvert,
                            onExpand = onSelExpand,
                            onShrink = onSelShrink,
                            onCut = onSelCut,
                            onCopy = onSelCopy,
                            onPasteInPlace = onSelPasteInPlace,
                            onFill = onSelFill,
                            onFlipH = onSelFlipH,
                            onRotate90 = onSelRotate90,
                            onNewLayerFromSelection = onSelNewLayer,
                            onDelete = onSelDelete,
                            onDeleteOutside = onSelDeleteOutside,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 8.dp, start = 6.dp, end = 6.dp)
                                .zIndex(6f)
                        )
                    }
                }
                DesktopCanvasStatusBar(
                    zoom = zoom,
                    rotation = rotation,
                    onionSkinEnabled = onionSkinEnabled,
                    mirrorHorizontal = mirrorHorizontal,
                    stabilization = studioParams.stabilization,
                    palette = palette,
                    onResetView = onResetView,
                    onToggleFlipH = onFlipH,
                    onToggleOnion = onToggleOnion
                )
            }

            // 4. Right Column: Navigator + Layer Property (Border Effect, Tone, Expression Color) + Layer
            if (showRightDock) {
                DockSplitterVertical(Color(tokens.border), Color(tokens.accent)) { dx ->
                    onDockAction("RESIZE_RIGHT_DOCK", "", DockRegion.RIGHT, -dx / density, 0f)
                }
                Column(
                    modifier = Modifier
                        .width(rightDockW.dp)
                        .fillMaxHeight()
                        .zIndex(2f)
                        .clipToBounds()
                        .background(Color(tokens.panel))
                        .border(0.5.dp, Color(tokens.border))
                ) {
                    if (studioParams.showNavigator) {
                        StudioDockPanelHeader(
                            title = if (clipState.subViewOpen) "Sub View" else "Navigator",
                            panelId = "clip_navigator",
                            tokens = tokens,
                            onCollapse = { onDockAction("TOGGLE_COLLAPSE", it, DockRegion.COLLAPSED_EDGE, 0f, 0f) },
                            onMoveRegion = { pid, reg -> onDockAction("MOVE_REGION", pid, reg, 0f, 0f) },
                            onHeaderDragStart = onHeaderDragStart,
                            onHeaderDragMove = onHeaderDragMove,
                            onHeaderDragEnd = onHeaderDragEnd,
                            onHeaderDragCancel = onHeaderDragCancel,
                            trailing = {
                                Text(
                                    if (clipState.subViewOpen) "Nav" else "Sub",
                                    color = Color(tokens.accent),
                                    fontSize = 6.8.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { onUpdateClip(clipState.copy(subViewOpen = !clipState.subViewOpen)) }.padding(horizontal = 3.dp)
                                )
                            }
                        )
                        AnimatedContent(
                            targetState = clipState.subViewOpen,
                            transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(110)) },
                            label = "clip_subview_nav"
                        ) { showSub ->
                        if (showSub) {
                            CspSubViewWidget(
                                project = project,
                                currentFrameIndex = currentFrameIndex,
                                currentColor = currentColor,
                                flippedH = clipState.subViewFlipH,
                                tokens = tokens,
                                onToggleFlipH = { onUpdateClip(clipState.copy(subViewFlipH = !clipState.subViewFlipH)) },
                                onSelectFrame = onSelectFrame,
                                onPickColor = onSelectColor
                            )
                        } else {
                            CspNavigatorWidget(project, currentFrameIndex, zoom, panX, panY, rotation, palette, onSetZoom, onSetRotation, onFlipH, onResetView)
                        }
                        }
                    }

                    // Layer Property (Border Effect, Tone screentone, Expression Color, Reference Layer)
                    StudioDockPanelHeader(
                        title = "Layer Property",
                        panelId = "clip_layer_prop",
                        tokens = tokens,
                        onCollapse = { onDockAction("TOGGLE_COLLAPSE", it, DockRegion.COLLAPSED_EDGE, 0f, 0f) },
                        onMoveRegion = { pid, reg -> onDockAction("MOVE_REGION", pid, reg, 0f, 0f) },
                        onHeaderDragStart = onHeaderDragStart,
                        onHeaderDragMove = onHeaderDragMove,
                        onHeaderDragEnd = onHeaderDragEnd,
                        onHeaderDragCancel = onHeaderDragCancel
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth().background(Color(tokens.bg).copy(0.32f)).border(0.4.dp, Color(tokens.border)).padding(4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Border", color = Color(tokens.textDim), fontSize = 7.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                ClipBorderMode.entries.forEach { bm ->
                                    val sel = clipState.borderMode == bm
                                    Box(
                                        Modifier.clip(RoundedCornerShape(2.dp)).background(if (sel) Color(tokens.accent) else Color(tokens.panelAlt))
                                            .clickable { onUpdateClip(clipState.copy(borderMode = bm)) }.padding(horizontal = 4.dp, vertical = 1.dp)
                                    ) { Text(bm.labelPt, color = if (sel) tokens.accentFgColor else Color(tokens.text), fontSize = 6.5.sp, fontWeight = FontWeight.Bold) }
                                }
                            }
                        }
                        if (clipState.borderMode != ClipBorderMode.NONE) {
                            ClipSliderRow("Thickness", "${clipState.borderThicknessPx.toInt()}px", clipState.borderThicknessPx, 1f..20f, tokens) {
                                onUpdateClip(clipState.copy(borderThicknessPx = it))
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Edge", color = Color(tokens.textDim), fontSize = 6.5.sp)
                                listOf(0xFFFFFFFFL, 0xFF000000L, 0xFF3FA9F5L, 0xFFFF3B5CL, 0xFFFFD166L).forEach { ec ->
                                    Box(
                                        Modifier
                                            .size(12.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(Color(ec))
                                            .border(if (clipState.borderColorArgb == ec) 1.4.dp else 0.5.dp, if (clipState.borderColorArgb == ec) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(2.dp))
                                            .clickable { onUpdateClip(clipState.copy(borderColorArgb = ec)) }
                                    )
                                }
                            }
                        }
                        if (clipState.toneEnabled) {
                            ClipSliderRow("Frequency", "${clipState.toneFrequencyLpi.toInt()} LPI", clipState.toneFrequencyLpi, 20f..120f, tokens) {
                                onUpdateClip(clipState.copy(toneFrequencyLpi = it))
                            }
                            ClipSliderRow("Density", "${(clipState.toneDensity * 100f).toInt()}%", clipState.toneDensity, 0.05f..0.95f, tokens) {
                                onUpdateClip(clipState.copy(toneDensity = it))
                            }
                            ClipSliderRow("Angle", "${clipState.toneAngleDeg.toInt()}°", clipState.toneAngleDeg, 0f..90f, tokens) {
                                onUpdateClip(clipState.copy(toneAngleDeg = it))
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.clip(RoundedCornerShape(2.dp)).background(if (clipState.toneEnabled) Color(tokens.accent) else Color(tokens.panelAlt))
                                    .clickable { onUpdateClip(clipState.copy(toneEnabled = !clipState.toneEnabled)) }.padding(horizontal = 5.dp, vertical = 2.dp)
                            ) { Text("Tone", color = if (clipState.toneEnabled) tokens.accentFgColor else Color(tokens.text), fontSize = 6.6.sp, fontWeight = FontWeight.Bold) }
                            val isRef = activeLayerIndex in clipState.referenceLayerIndices
                            Row(
                                Modifier.clip(RoundedCornerShape(2.dp)).background(if (isRef) tokens.warningColor.copy(0.28f) else Color(tokens.panelAlt))
                                    .clickable {
                                        val next = if (isRef) clipState.referenceLayerIndices - activeLayerIndex else clipState.referenceLayerIndices + activeLayerIndex
                                        onUpdateClip(clipState.copy(referenceLayerIndices = next))
                                    }.padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(Icons.Default.Star, contentDescription = "Reference Layer", tint = if (isRef) tokens.warningColor else Color(tokens.textDim), modifier = Modifier.size(9.dp))
                                Text("Ref", color = Color(tokens.text), fontSize = 6.4.sp, fontWeight = FontWeight.Bold)
                            }
                            val isMasked = activeLayerIndex in clipState.maskedLayerIndices
                            Box(
                                Modifier.clip(RoundedCornerShape(2.dp)).background(if (isMasked) Color(tokens.accent).copy(0.26f) else Color(tokens.panelAlt))
                                    .clickable {
                                        val next = if (isMasked) clipState.maskedLayerIndices - activeLayerIndex else clipState.maskedLayerIndices + activeLayerIndex
                                        onUpdateClip(clipState.copy(maskedLayerIndices = next))
                                    }.padding(horizontal = 4.dp, vertical = 2.dp)
                                    .testTag("clip_layer_mask_toggle")
                            ) { Text("Mask", color = if (isMasked) Color(tokens.accent) else Color(tokens.text), fontSize = 6.4.sp, fontWeight = FontWeight.Bold) }
                            Box(
                                Modifier.clip(RoundedCornerShape(2.dp)).background(Color(tokens.panelAlt))
                                    .clickable { onToggleClippingMask(activeLayerIndex) }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                                    .testTag("clip_layer_clip_below")
                            ) { Text("Clip", color = Color(tokens.accent), fontSize = 6.4.sp, fontWeight = FontWeight.Bold) }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            val exprPreview = NativeRustBridge.clipExpressionColorArgb(currentColor.toInt(), clipState.expressionColor.ordinal)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                Box(Modifier.size(9.dp).background(Color(exprPreview.toLong() and 0xFFFFFFFFL)).border(0.5.dp, Color(tokens.border)))
                                Text("Expr.", color = Color(tokens.textDim), fontSize = 6.8.sp)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                ClipExpressionColor.entries.forEach { ec ->
                                    val sel = clipState.expressionColor == ec
                                    Box(
                                        Modifier.clip(RoundedCornerShape(2.dp)).background(if (sel) Color(tokens.accent) else Color(tokens.panelAlt))
                                            .clickable { onUpdateClip(clipState.copy(expressionColor = ec)) }.padding(horizontal = 4.dp, vertical = 1.dp)
                                    ) { Text(ec.labelPt, color = if (sel) tokens.accentFgColor else Color(tokens.text), fontSize = 6.4.sp) }
                                }
                            }
                        }
                        // Compact 2D Camera & Filter quick controls
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 1.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                Modifier
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(if (cam.isEnabled) Color(tokens.accent).copy(0.24f) else Color(tokens.panelAlt))
                                    .border(0.4.dp, if (cam.isEnabled) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(2.dp))
                                    .clickable {
                                        onUpdateClip(clipState.copy(camera2DFolderOpen = !clipState.camera2DFolderOpen))
                                    }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                                    .testTag("clip_camera2d_toggle"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(Icons.Default.Videocam, contentDescription = "Camera 2D", tint = if (cam.isEnabled) Color(tokens.accent) else Color(tokens.textDim), modifier = Modifier.size(9.dp))
                                Text("Cam", color = if (cam.isEnabled) Color(tokens.accent) else Color(tokens.text), fontSize = 6.2.sp, fontWeight = FontWeight.Bold)
                            }
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(if (currentFrameIndex in camKeyframes) Color(tokens.accent) else Color(tokens.panelAlt))
                                    .clickable { onAddCameraKeyframe() }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                                    .testTag("clip_camera_key_btn")
                            ) {
                                Text("◆", color = if (currentFrameIndex in camKeyframes) tokens.accentFgColor else Color(tokens.text), fontSize = 6.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color(tokens.panelAlt))
                                    .border(0.4.dp, Color(tokens.border), RoundedCornerShape(2.dp))
                                    .clickable(onClick = onOpenFilterDialog)
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                                    .testTag("clip_open_filters_btn")
                            ) {
                                Text("FX", color = Color(tokens.accent), fontSize = 6.2.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        if (clipState.camera2DFolderOpen) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(tokens.panelAlt).copy(0.45f))
                                    .border(0.4.dp, Color(tokens.border))
                                    .padding(3.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(if (cam.isEnabled) "Cam 2D: ON" else "Cam 2D: OFF", color = if (cam.isEnabled) Color(tokens.accent) else Color(tokens.textDim), fontSize = 6.4.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onToggleCameraEnabled))
                                    Text("Reset", color = Color(tokens.textDim), fontSize = 6.2.sp, modifier = Modifier.clickable(onClick = onResetCamera))
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    listOf(
                                        "←" to { onNudgeCamera(-18f, 0f) },
                                        "→" to { onNudgeCamera(18f, 0f) },
                                        "↑" to { onNudgeCamera(0f, -18f) },
                                        "↓" to { onNudgeCamera(0f, 18f) },
                                        "Z+" to { onZoomCamera(1.12f) },
                                        "Z-" to { onZoomCamera(0.89f) },
                                        "↻" to { onRotateCamera(5f) }
                                    ).forEach { (lbl, act) ->
                                        Box(
                                            Modifier.weight(1f).clip(RoundedCornerShape(2.dp)).background(Color(tokens.panel)).border(0.4.dp, Color(tokens.border), RoundedCornerShape(2.dp))
                                                .clickable(onClick = act).padding(vertical = 2.dp),
                                            contentAlignment = Alignment.Center
                                        ) { Text(lbl, color = Color(tokens.text), fontSize = 6.1.sp, fontWeight = FontWeight.Bold) }
                                    }
                                }
                            }
                        }
                    }

                    if (studioParams.showLayers) {
                        StudioDockPanelHeader(
                            title = "Layer",
                            panelId = "clip_layers",
                            tokens = tokens,
                            onCollapse = { onDockAction("TOGGLE_COLLAPSE", it, DockRegion.COLLAPSED_EDGE, 0f, 0f) },
                            onMoveRegion = { pid, reg -> onDockAction("MOVE_REGION", pid, reg, 0f, 0f) },
                            onHeaderDragStart = onHeaderDragStart,
                            onHeaderDragMove = onHeaderDragMove,
                            onHeaderDragEnd = onHeaderDragEnd,
                            onHeaderDragCancel = onHeaderDragCancel
                        )
                        CspLayerInspectorDock(
                            project = project,
                            currentFrameIndex = currentFrameIndex,
                            activeLayerIndex = activeLayerIndex,
                            studioParams = studioParams,
                            palette = palette,
                            onSelectLayer = onSelectLayer,
                            onAddLayer = onAddLayer,
                            onDuplicateLayer = onDuplicateLayer,
                            onDeleteLayer = onDeleteLayer,
                            onToggleVisibility = onToggleLayerVis,
                            onToggleLock = onToggleLayerLock,
                            onChangeOpacity = onChangeLayerOpacity,
                            onChangeBlendMode = { idx, modeId ->
                                onUpdateStudioParams(studioParams.copy(layerBlendModes = studioParams.layerBlendModes + (idx to modeId)))
                                onChangeLayerBlendMode(idx, modeId)
                            },
                            onOpenFullLayers = onOpenFullLayers,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            tokens = tokens,
                            collapsedFolderIds = clipState.collapsedFolderIds,
                            onToggleFolderCollapse = { fId ->
                                val next = if (fId in clipState.collapsedFolderIds) clipState.collapsedFolderIds - fId else clipState.collapsedFolderIds + fId
                                onUpdateClip(clipState.copy(collapsedFolderIds = next))
                            },
                            onAssignLayerFolder = onAssignLayerFolder,
                            onMoveLayerUp = onMoveLayerUp,
                            onMoveLayerDown = onMoveLayerDown,
                            camera2DEnabled = cam.isEnabled,
                            camera2DKeyCount = cam.keyframes.size,
                            onToggleCamera2D = onToggleCameraEnabled
                        )
                    }
                }
            }
        }
        }

        // 5. Bottom Animation Timeline / All sides view
        if (showBottomTimeline) {
            DockSplitterHorizontal(Color(tokens.border), Color(tokens.accent)) { dy ->
                onDockAction("RESIZE_BOTTOM_DOCK", "", DockRegion.BOTTOM, 0f, -dy / density)
            }
            Column(modifier = Modifier.fillMaxWidth().height(bottomDockH.dp).zIndex(2f).clipToBounds()) {
                StudioDockPanelHeader(
                    title = if (clipState.timelineTab == 0) "Timeline" else "All sides view",
                    panelId = "clip_timeline",
                    tokens = tokens,
                    onCollapse = { onDockAction("TOGGLE_COLLAPSE", it, DockRegion.COLLAPSED_EDGE, 0f, 0f) },
                    onMoveRegion = { pid, reg -> onDockAction("MOVE_REGION", pid, reg, 0f, 0f) },
                    onHeaderDragStart = onHeaderDragStart,
                    onHeaderDragMove = onHeaderDragMove,
                    onHeaderDragEnd = onHeaderDragEnd,
                    onHeaderDragCancel = onHeaderDragCancel,
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            listOf("Timeline", "All sides view").forEachIndexed { idx, lbl ->
                                val sel = clipState.timelineTab == idx
                                Text(
                                    lbl,
                                    color = if (sel) Color(tokens.accent) else Color(tokens.textDim),
                                    fontSize = 6.8.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { onUpdateClip(clipState.copy(timelineTab = idx)) }.padding(horizontal = 4.dp)
                                )
                            }
                        }
                    }
                )
                if (clipState.timelineTab == 1) {
                    CspAllSidesViewPanel(
                        project = project,
                        currentFrameIndex = currentFrameIndex,
                        lightTableEnabled = lightTableEnabled,
                        tokens = tokens,
                        onSelectFrame = onSelectFrame,
                        onToggleLightTable = onToggleLightTable,
                        onAddCel = onAddCel,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                } else {
                    ClipStudioAuthenticTimeline(
                        project = project,
                        currentFrameIndex = currentFrameIndex,
                        activeLayerIndex = activeLayerIndex,
                        isPlaying = isPlaying,
                        onionSkinEnabled = onionSkinEnabled,
                        lightTableEnabled = lightTableEnabled,
                        palette = palette,
                        onSelectFrame = onSelectFrame,
                        onSelectLayer = onSelectLayer,
                        onToggleLayerVis = onToggleLayerVis,
                        onTogglePlay = onTogglePlay,
                        onPrevFrame = onPrevFrame,
                        onNextFrame = onNextFrame,
                        onAddCel = onAddCel,
                        onDuplicateCel = onDuplicateCel,
                        onDeleteCel = onDeleteCel,
                        onToggleOnion = onToggleOnion,
                        onToggleLightTable = onToggleLightTable,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        loopPlayback = clipState.loopPlayback,
                        onToggleLoop = onToggleLoopPlayback,
                        collapsedFolderIds = clipState.collapsedFolderIds,
                        onToggleFolderCollapse = { fId ->
                            val next = if (fId in clipState.collapsedFolderIds) clipState.collapsedFolderIds - fId else clipState.collapsedFolderIds + fId
                            onUpdateClip(clipState.copy(collapsedFolderIds = next))
                        },
                        onCreateFolder = { onAssignLayerFolder(activeLayerIndex, "Pasta ${currentFrameIndex + 1}") },
                        camera2DEnabled = cam.isEnabled,
                        camera2DKeyFrames = camKeyframes,
                        onToggleCamera2D = onToggleCameraEnabled,
                        onAddCameraKeyframe = onAddCameraKeyframe,
                        onDeleteCameraKeyframe = onDeleteCameraKeyframe,
                        onChangeFps = onChangeFps,
                        onOpenSpecifyCel = { onUpdateClip(clipState.copy(specifyCelDialogOpen = true)) },
                        layerKeyframesEnabled = activeLayerIndex in clipState.keyframeLayerIndices,
                        onToggleLayerKeyframes = {
                            val next = if (activeLayerIndex in clipState.keyframeLayerIndices) {
                                clipState.keyframeLayerIndices - activeLayerIndex
                            } else {
                                clipState.keyframeLayerIndices + activeLayerIndex
                            }
                            onUpdateClip(clipState.copy(keyframeLayerIndices = next))
                        }
                    )
                }
            }
        }

        // Compact Light Table opacity strip when enabled
        if (lightTableEnabled) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(tokens.header))
                    .border(0.4.dp, Color(tokens.accent).copy(0.55f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Light Table", color = tokens.warningColor, fontSize = 6.8.sp, fontWeight = FontWeight.Bold)
                StudioThinSlider(
                    value = clipState.lightTableOpacity.coerceIn(0.1f, 0.9f),
                    onValueChange = {
                        onUpdateClip(clipState.copy(lightTableOpacity = it))
                        onUpdateLightTableOpacity(it)
                    },
                    valueRange = 0.1f..0.9f,
                    accentColor = tokens.warningColor,
                    trackColor = Color(tokens.bg),
                    thumbColor = Color(tokens.text),
                    modifier = Modifier.weight(1f),
                    barHeightDp = 3f
                )
                Text("${(clipState.lightTableOpacity * 100).toInt()}%", color = Color(tokens.text), fontSize = 6.8.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Specify Cel modal picker dialog (Clip Studio-style cel reuse/assignment)
        if (clipState.specifyCelDialogOpen) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { onUpdateClip(clipState.copy(specifyCelDialogOpen = false)) },
                containerColor = Color(tokens.panel),
                title = {
                    Text(
                        "Especificar Cel → Quadro ${currentFrameIndex + 1}",
                        color = Color(tokens.text),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            "Selecione um cel existente para atribuir ao quadro atual (com Desfazer):",
                            color = Color(tokens.textDim),
                            fontSize = 9.5.sp
                        )
                        project.frames.chunked(3).forEachIndexed { rowIdx, rowFrames ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                rowFrames.forEachIndexed { colIdx, frame ->
                                    val srcIdx = rowIdx * 3 + colIdx
                                    val isCur = srcIdx == currentFrameIndex
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(if (isCur) tokens.timelineSelectionColor else Color(tokens.panelAlt))
                                            .border(if (isCur) 1.2.dp else 0.5.dp, if (isCur) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(4.dp))
                                            .clickable(enabled = !isCur) {
                                                onSpecifyCelFromFrame(srcIdx)
                                                onUpdateClip(clipState.copy(specifyCelDialogOpen = false))
                                            }
                                            .padding(3.dp)
                                            .testTag("csp_specify_cel_item_$srcIdx"),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Box(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(2.dp))) {
                                            FrameMiniThumbnail(
                                                frame = frame,
                                                projectWidth = project.resolution.width,
                                                projectHeight = project.resolution.height,
                                                paperColor = Color(project.canvasBackground.primaryColor),
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                        Text(
                                            if (isCur) "Atual (${srcIdx + 1})" else "Cel ${srcIdx + 1}",
                                            color = if (isCur) Color(tokens.accent) else Color(tokens.text),
                                            fontSize = 7.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                repeat(3 - rowFrames.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(
                        onClick = { onUpdateClip(clipState.copy(specifyCelDialogOpen = false)) }
                    ) { Text("Fechar", color = Color(tokens.accent)) }
                }
            )
        }
    }
}

@Composable
private fun ClipSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    tokens: RustThemeTokens,
    onChange: (Float) -> Unit
) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color(tokens.textDim), fontSize = 6.6.sp)
            Text(valueText, color = Color(tokens.accent), fontSize = 6.6.sp, fontWeight = FontWeight.Bold)
        }
        StudioThinSlider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            accentColor = Color(tokens.accent),
            trackColor = Color(tokens.bg).copy(alpha = 0.85f),
            thumbColor = Color(tokens.text),
            barHeightDp = 3f
        )
    }
}

@Composable
private fun CspSubViewWidget(
    project: AnimationProject,
    currentFrameIndex: Int,
    currentColor: Long,
    flippedH: Boolean,
    tokens: RustThemeTokens,
    onToggleFlipH: () -> Unit,
    onSelectFrame: (Int) -> Unit,
    onPickColor: (Long) -> Unit
) {
    val activeFrame = project.frames.getOrNull(currentFrameIndex)
    val usedColors = androidx.compose.runtime.remember(activeFrame?.id, activeFrame?.layers?.sumOf { it.strokes.size }) {
        activeFrame?.layers
            ?.asSequence()
            ?.flatMap { it.strokes.asSequence() }
            ?.map { it.color }
            ?.distinct()
            ?.take(8)
            ?.toList()
            ?.ifEmpty { listOf(currentColor) }
            ?: listOf(currentColor)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(tokens.bg).copy(0.4f))
            .border(0.4.dp, Color(tokens.border))
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            listOf(currentFrameIndex - 1, currentFrameIndex, currentFrameIndex + 1).forEach { idx ->
                val valid = idx in project.frames.indices
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(tokens.panelAlt))
                        .border(if (idx == currentFrameIndex) 1.dp else 0.4.dp, if (idx == currentFrameIndex) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(3.dp))
                        .clickable(enabled = valid) { onSelectFrame(idx) },
                    contentAlignment = Alignment.Center
                ) {
                    if (valid) {
                        FrameMiniThumbnail(
                            frame = project.frames[idx],
                            projectWidth = project.resolution.width,
                            projectHeight = project.resolution.height,
                            paperColor = Color(project.canvasBackground.primaryColor),
                            modifier = Modifier.fillMaxSize()
                        )
                        Text(
                            "${idx + 1}",
                            color = Color(tokens.text),
                            fontSize = 6.2.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.align(Alignment.TopEnd).background(Color(tokens.header).copy(0.85f)).padding(horizontal = 2.dp)
                        )
                    } else {
                        Text("—", color = Color(tokens.textDim), fontSize = 7.sp)
                    }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Cores do Cel", color = Color(tokens.textDim), fontSize = 6.3.sp, fontWeight = FontWeight.Bold)
            Text(
                if (flippedH) "Flip H: ON" else "Flip H",
                color = if (flippedH) Color(tokens.accent) else Color(tokens.textDim),
                fontSize = 6.3.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = onToggleFlipH)
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            usedColors.forEach { argb ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(12.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(argb))
                        .border(if (argb == currentColor) 1.dp else 0.4.dp, if (argb == currentColor) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(2.dp))
                        .clickable { onPickColor(argb) }
                )
            }
        }
    }
}

@Composable
private fun CspAllSidesViewPanel(
    project: AnimationProject,
    currentFrameIndex: Int,
    lightTableEnabled: Boolean,
    tokens: RustThemeTokens,
    onSelectFrame: (Int) -> Unit,
    onToggleLightTable: () -> Unit,
    onAddCel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(Color(tokens.panel))
            .border(0.5.dp, Color(tokens.border))
            .padding(5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Folha de Contato (${project.frames.size} cels)", color = Color(tokens.text), fontSize = 7.8.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (lightTableEnabled) tokens.warningColor.copy(0.24f) else Color(tokens.panelAlt))
                        .border(0.5.dp, if (lightTableEnabled) tokens.warningColor else Color(tokens.border), RoundedCornerShape(3.dp))
                        .clickable(onClick = onToggleLightTable)
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) { Text("Light Table", color = if (lightTableEnabled) tokens.warningColor else Color(tokens.textDim), fontSize = 6.8.sp, fontWeight = FontWeight.Bold) }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(tokens.accent))
                        .clickable(onClick = onAddCel)
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) { Text("+ Cel", color = tokens.accentFgColor, fontSize = 6.8.sp, fontWeight = FontWeight.Bold) }
            }
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            project.frames.forEachIndexed { idx, frame ->
                val sel = idx == currentFrameIndex
                val strokeCount = frame.layers.sumOf { it.strokes.size }
                Column(
                    modifier = Modifier
                        .width(86.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (sel) tokens.timelineSelectionColor else Color(tokens.panelAlt))
                        .border(if (sel) 1.5.dp else 0.6.dp, if (sel) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(4.dp))
                        .clickable { onSelectFrame(idx) }
                        .padding(3.dp)
                        .testTag("clip_all_sides_cel_$idx"),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(2.dp))) {
                        FrameMiniThumbnail(
                            frame = frame,
                            projectWidth = project.resolution.width,
                            projectHeight = project.resolution.height,
                            paperColor = Color(project.canvasBackground.primaryColor),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Cel ${idx + 1}", color = if (sel) Color(tokens.accent) else Color(tokens.text), fontSize = 6.8.sp, fontWeight = FontWeight.Bold)
                        Text("x${frame.holdFrames} • $strokeCount", color = Color(tokens.textDim), fontSize = 6.4.sp)
                    }
                }
            }
        }
    }
}

