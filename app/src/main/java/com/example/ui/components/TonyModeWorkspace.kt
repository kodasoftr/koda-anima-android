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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.example.model.AnimationProject
import com.example.model.DockLayoutState
import com.example.model.DockRegion
import com.example.model.HarmonyNodeType
import com.example.model.HarmonyWorkspaceState
import com.example.model.RustThemeTokens
import com.example.model.ToolType
import com.example.model.TonyArtLayer
import com.example.model.TonyModeState
import com.example.model.TonyPaintMode

/**
 * Dedicated **Tony Mode** workspace (reference: node/cut-out vector studio).
 * Strictly isolated from Clip Mode — zero Clip Mode Sub Tool / Layer Property docks recycled.
 *
 * Layout:
 *  - Top menu bar (`File | Edit | View | Play | Insert | Scene | Drawing | Animation | Windows | Help`)
 *    + compact scene toolbar (`Default`, Play, Loop, Frame, Start/Stop, FPS)
 *  - Far-left vertical tool rail (`Select`, `Transform`, `Contour`, `Text`, `Brush`, `Pencil`,
 *    `Paint`, `Eraser`, `Cutter`, `Eyedropper`, `Deformer`, `Onion`)
 *  - Center viewport with `Drawing | Camera` tabs + Art Layer strip (`O`, `L`, `C`, `U`) on right edge
 *    + bottom camera status bar (`%`, pivot/tool, `Fr`, Art Layer)
 *  - Right dock split: Top `Node View` (+ Cutter/Glow/Blur/Shadow/Colour-Scale/Transparency)
 *    & Bottom tabbed `Colour | Tool Properties | Pegs | Subst`
 *  - Bottom `Timeline | Xsheet`
 */
@Composable
fun TonyModeWorkspace(
    project: AnimationProject,
    currentFrameIndex: Int,
    activeLayerIndex: Int,
    selectedTool: ToolType,
    activeToolId: String = tonyState.activeToolId,
    brushSize: Float,
    brushOpacity: Float,
    zoom: Float,
    isPlaying: Boolean,
    onionSkinEnabled: Boolean,
    harmonyState: HarmonyWorkspaceState,
    tonyState: TonyModeState,
    showXsheet: Boolean,
    dockLayout: DockLayoutState,
    tokens: RustThemeTokens,
    density: Float,
    canvasStage: @Composable (Modifier) -> Unit,
    onUpdateTony: (TonyModeState) -> Unit,
    onUpdateHarmony: (HarmonyWorkspaceState) -> Unit,
    onSelectTool: (ToolType) -> Unit,
    onSelectCanonicalTool: (rawId: String, mappedTool: ToolType) -> Unit = { _, t -> onSelectTool(t) },
    onChangeBrushSize: (Float) -> Unit,
    onChangeBrushOpacity: (Float) -> Unit,
    onSelectColor: (Long) -> Unit,
    onEditLinkedSwatch: (swatchId: String, newArgb: Long) -> Unit,
    onSelectFrame: (Int) -> Unit,
    onSelectLayer: (Int) -> Unit,
    onToggleLayerVis: (Int) -> Unit,
    onToggleLayerLock: (Int) -> Unit,
    onTogglePlay: () -> Unit,
    onPrevFrame: () -> Unit,
    onNextFrame: () -> Unit,
    onAddFrame: () -> Unit,
    onDuplicateFrame: () -> Unit,
    onDeleteFrame: () -> Unit,
    onAddPeg: () -> Unit,
    onToggleOnion: () -> Unit,
    onToggleXsheet: () -> Unit,
    onSetHold: (Int, Int) -> Unit,
    onChangeFps: (Int) -> Unit,
    onDockAction: (action: String, panelId: String, region: DockRegion, da: Float, db: Float) -> Unit,
    onHeaderDragStart: ((panelId: String, title: String, rootXDp: Float, rootYDp: Float) -> Unit)? = null,
    onHeaderDragMove: ((panelId: String, rootXDp: Float, rootYDp: Float) -> Unit)? = null,
    onHeaderDragEnd: ((panelId: String, rootXDp: Float, rootYDp: Float) -> Unit)? = null,
    onHeaderDragCancel: (() -> Unit)? = null,
    onCreateColourArtFromLineArt: () -> Unit = {},
    onRequestImportBrush: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = tokens.toWorkspacePalette()
    val rawLeftDockW = dockLayout.leftDockDp.coerceIn(112f, 280f)
    val rawRightDockW = dockLayout.rightDockDp.coerceIn(112f, 340f)
    val bottomDockH = dockLayout.bottomDockDp.coerceIn(88f, 260f)
    val rightNodePanel = dockLayout.panel("tony_node_view")
    val timelinePanel = dockLayout.panel("tony_timeline")
    val showRightNode = rightNodePanel?.let { !it.collapsed && it.region == DockRegion.RIGHT } ?: true
    val nodeOnLeft = rightNodePanel?.let { !it.collapsed && it.region == DockRegion.LEFT } ?: false
    val nodeOnTop = rightNodePanel?.let { !it.collapsed && it.region == DockRegion.TOP } ?: false
    val nodeOnBottom = rightNodePanel?.let { !it.collapsed && it.region == DockRegion.BOTTOM } ?: false
    val showRightColumn = showRightNode ||
        dockLayout.panels.any { it.tabGroup == "right_bottom" && !it.collapsed && it.region == DockRegion.RIGHT } ||
        (timelinePanel?.let { !it.collapsed && it.region == DockRegion.RIGHT } ?: false)
    val timelineOnBottom = timelinePanel?.let { !it.collapsed && it.region == DockRegion.BOTTOM } ?: true
    val timelineOnTop = timelinePanel?.let { !it.collapsed && it.region == DockRegion.TOP } ?: false
    val timelineOnLeft = timelinePanel?.let { !it.collapsed && it.region == DockRegion.LEFT } ?: false
    val timelineOnRight = timelinePanel?.let { !it.collapsed && it.region == DockRegion.RIGHT } ?: false

    Column(modifier = modifier.fillMaxSize().background(Color(tokens.bg))) {
        // Tony Mode authentic compact scene toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .zIndex(3f)
                .background(Color(tokens.panelAlt))
                .border(0.4.dp, Color(tokens.border))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(tokens.panel))
                    .border(0.6.dp, Color(tokens.border), RoundedCornerShape(2.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text("Default Cut-Out", color = Color(tokens.text), fontSize = 8.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(
                Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (isPlaying) Color(tokens.accent) else Color(tokens.panel))
                    .clickable(onClick = onTogglePlay),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = "Play",
                    tint = if (isPlaying) tokens.accentFgColor else Color(tokens.accent),
                    modifier = Modifier.size(13.dp)
                )
            }
            Box(
                Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (tonyState.loopEnabled) Color(tokens.accent).copy(alpha = 0.24f) else Color(tokens.panel))
                    .border(0.5.dp, if (tonyState.loopEnabled) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(2.dp))
                    .clickable { onUpdateTony(tonyState.copy(loopEnabled = !tonyState.loopEnabled)) }
                    .testTag("tony_loop_btn"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Repeat, contentDescription = "Loop", tint = if (tonyState.loopEnabled) Color(tokens.accent) else Color(tokens.textDim), modifier = Modifier.size(13.dp))
            }
            val effectiveStop = if (tonyState.playStopFrame >= 0) tonyState.playStopFrame else (project.frames.size - 1).coerceAtLeast(0)
            TonyToolbarReadout("Frame", "${currentFrameIndex + 1}", tokens)
            Box(
                modifier = Modifier.clickable {
                    val nextStart = if (tonyState.playStartFrame == currentFrameIndex) 0 else currentFrameIndex
                    onUpdateTony(tonyState.copy(playStartFrame = nextStart.coerceAtMost(effectiveStop)))
                }
            ) { TonyToolbarReadout("Start", "${tonyState.playStartFrame + 1}", tokens) }
            Box(
                modifier = Modifier.clickable {
                    val last = (project.frames.size - 1).coerceAtLeast(0)
                    val nextStop = if (tonyState.playStopFrame == currentFrameIndex) -1 else currentFrameIndex.coerceAtLeast(tonyState.playStartFrame).coerceAtMost(last)
                    onUpdateTony(tonyState.copy(playStopFrame = nextStop))
                }
            ) { TonyToolbarReadout("Stop", "${effectiveStop + 1}", tokens) }
            EditableFpsInput(
                fps = project.fps,
                onChangeFps = onChangeFps,
                accentColor = Color(tokens.accent),
                bgColor = Color(tokens.panel),
                borderColor = Color(tokens.border),
                textColor = Color(tokens.text),
                dimTextColor = Color(tokens.textDim),
                testTag = "tony_fps_input"
            )
            Box(
                Modifier
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (tonyState.stopMotionKeyframes) tokens.dangerColor.copy(0.24f) else Color(tokens.panel))
                    .border(0.5.dp, if (tonyState.stopMotionKeyframes) tokens.dangerColor else Color(tokens.border), RoundedCornerShape(2.dp))
                    .clickable { onUpdateTony(tonyState.copy(stopMotionKeyframes = !tonyState.stopMotionKeyframes)) }
                    .padding(horizontal = 5.dp, vertical = 2.dp)
                    .testTag("tony_stop_motion_btn")
            ) {
                Text(
                    if (tonyState.stopMotionKeyframes) "SM Key" else "Tween",
                    color = if (tonyState.stopMotionKeyframes) tokens.dangerColor else Color(tokens.text),
                    fontSize = 7.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (tonyState.pivotLocked) Color(tokens.accent).copy(0.22f) else Color(tokens.panel))
                    .border(0.5.dp, if (tonyState.pivotLocked) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(2.dp))
                    .clickable { onUpdateTony(tonyState.copy(pivotLocked = !tonyState.pivotLocked)) }
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(if (tonyState.pivotLocked) "Pivot ON" else "Pivot Free", color = Color(tokens.text), fontSize = 7.5.sp)
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (tonyState.safeFrameEnabled) Color(tokens.accent).copy(0.22f) else Color(tokens.panel))
                    .border(0.5.dp, if (tonyState.safeFrameEnabled) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(2.dp))
                    .clickable { onUpdateTony(tonyState.copy(safeFrameEnabled = !tonyState.safeFrameEnabled)) }
                    .padding(horizontal = 5.dp, vertical = 2.dp)
                    .testTag("tony_safe_frame_btn")
            ) {
                Text("Safe", color = if (tonyState.safeFrameEnabled) Color(tokens.accent) else Color(tokens.textDim), fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (onionSkinEnabled) tokens.warningColor.copy(0.22f) else Color(tokens.panel))
                    .border(0.5.dp, if (onionSkinEnabled) tokens.warningColor else Color(tokens.border), RoundedCornerShape(2.dp))
                    .clickable(onClick = onToggleOnion)
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text("Onion", color = if (onionSkinEnabled) tokens.warningColor else Color(tokens.textDim), fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (tonyState.shiftAndTraceEnabled) Color(tokens.accent).copy(0.26f) else Color(tokens.panel))
                    .border(0.5.dp, if (tonyState.shiftAndTraceEnabled) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(2.dp))
                    .clickable { onUpdateTony(tonyState.copy(shiftAndTraceEnabled = !tonyState.shiftAndTraceEnabled)) }
                    .padding(horizontal = 5.dp, vertical = 2.dp)
                    .testTag("tony_shift_trace_btn")
            ) {
                Text(
                    "Shift & Trace",
                    color = if (tonyState.shiftAndTraceEnabled) Color(tokens.accent) else Color(tokens.textDim),
                    fontSize = 7.4.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (showXsheet) Color(tokens.accent) else Color(tokens.panel))
                    .border(0.5.dp, if (showXsheet) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(2.dp))
                    .clickable(onClick = onToggleXsheet)
                    .padding(horizontal = 5.dp, vertical = 2.dp)
                    .testTag("tony_xsheet_toggle")
            ) {
                Text("Xsheet", color = if (showXsheet) tokens.accentFgColor else Color(tokens.textDim), fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Shift & Trace registration strip (temp onion-skin offset/rotation/alpha without altering real coords)
        if (tonyState.shiftAndTraceEnabled) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(tokens.header))
                    .border(0.5.dp, Color(tokens.accent).copy(0.5f))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Shift & Trace", color = Color(tokens.accent), fontSize = 7.4.sp, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("X:${tonyState.shiftOffsetX.toInt()}", color = Color(tokens.text), fontSize = 7.2.sp)
                    StudioThinSlider(
                        value = tonyState.shiftOffsetX.coerceIn(-120f, 120f),
                        onValueChange = { onUpdateTony(tonyState.copy(shiftOffsetX = it)) },
                        valueRange = -120f..120f,
                        accentColor = Color(tokens.accent),
                        trackColor = Color(tokens.bg),
                        thumbColor = Color(tokens.text),
                        modifier = Modifier.width(64.dp),
                        barHeightDp = 3f
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Y:${tonyState.shiftOffsetY.toInt()}", color = Color(tokens.text), fontSize = 7.2.sp)
                    StudioThinSlider(
                        value = tonyState.shiftOffsetY.coerceIn(-120f, 120f),
                        onValueChange = { onUpdateTony(tonyState.copy(shiftOffsetY = it)) },
                        valueRange = -120f..120f,
                        accentColor = Color(tokens.accent),
                        trackColor = Color(tokens.bg),
                        thumbColor = Color(tokens.text),
                        modifier = Modifier.width(64.dp),
                        barHeightDp = 3f
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Rot:${tonyState.shiftRotationDeg.toInt()}°", color = Color(tokens.text), fontSize = 7.2.sp)
                    StudioThinSlider(
                        value = tonyState.shiftRotationDeg.coerceIn(-45f, 45f),
                        onValueChange = { onUpdateTony(tonyState.copy(shiftRotationDeg = it)) },
                        valueRange = -45f..45f,
                        accentColor = Color(tokens.accent),
                        trackColor = Color(tokens.bg),
                        thumbColor = Color(tokens.text),
                        modifier = Modifier.width(56.dp),
                        barHeightDp = 3f
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("α:${(tonyState.shiftPrevAlpha * 100).toInt()}%", color = Color(tokens.text), fontSize = 7.2.sp)
                    StudioThinSlider(
                        value = tonyState.shiftPrevAlpha.coerceIn(0.1f, 0.9f),
                        onValueChange = { onUpdateTony(tonyState.copy(shiftPrevAlpha = it)) },
                        valueRange = 0.1f..0.9f,
                        accentColor = Color(tokens.accent),
                        trackColor = Color(tokens.bg),
                        thumbColor = Color(tokens.text),
                        modifier = Modifier.width(52.dp),
                        barHeightDp = 3f
                    )
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(tokens.panelAlt))
                        .border(0.4.dp, Color(tokens.border), RoundedCornerShape(2.dp))
                        .clickable {
                            onUpdateTony(tonyState.copy(shiftOffsetX = 0f, shiftOffsetY = 0f, shiftRotationDeg = 0f, shiftPrevAlpha = 0.35f))
                        }
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) { Text("Reset", color = Color(tokens.textDim), fontSize = 7.sp, fontWeight = FontWeight.Bold) }
            }
        }

        // Main row: responsive BoxWithConstraints prevents squeezed canvas on narrow portrait phones
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val totalW = maxWidth.value.coerceAtLeast(300f)
            val isNarrow = totalW < 560f
            val leftDockW = if (isNarrow) rawLeftDockW.coerceAtMost((totalW * 0.25f).coerceAtLeast(88f)) else rawLeftDockW
            val rightDockW = if (isNarrow) rawRightDockW.coerceAtMost((totalW * 0.30f).coerceAtLeast(108f)) else rawRightDockW
        Row(modifier = Modifier.fillMaxSize()) {
            // 1. Far-left vertical tool rail (elevated above splitters & canvas stage)
            Column(
                modifier = Modifier
                    .width(38.dp)
                    .fillMaxHeight()
                    .zIndex(8f)
                    .clipToBounds()
                    .background(Color(tokens.panel))
                    .border(0.5.dp, Color(tokens.border))
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                val railItems = listOf(
                    Triple("select", Icons.Default.NearMe, ToolType.SELECTION_ARROW),
                    Triple("transform", Icons.Default.OpenWith, ToolType.SELECTION_ARROW),
                    Triple("contour", Icons.Default.Timeline, ToolType.BEZIER_PEN),
                    Triple("text", Icons.Default.TextFields, ToolType.TEXT),
                    Triple("brush", Icons.Default.Brush, ToolType.BRUSH),
                    Triple("pencil", Icons.Default.Create, ToolType.PENCIL),
                    Triple("paint", Icons.Default.FormatColorFill, ToolType.BUCKET),
                    Triple("eraser", Icons.Default.Gesture, ToolType.ERASER),
                    Triple("cutter", Icons.Default.ContentCut, ToolType.LASSO),
                    Triple("dropper", Icons.Default.Colorize, ToolType.EYEDROPPER),
                    Triple("deform", Icons.Default.Hub, ToolType.RIG_BONES)
                )
                railItems.forEach { (id, icon, mappedTool) ->
                    val active = activeToolId.equals(id, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (active) Color(tokens.accent) else Color.Transparent)
                            .border(if (active) 1.dp else 0.dp, Color(tokens.accent), RoundedCornerShape(4.dp))
                            .clickable {
                                onUpdateTony(tonyState.copy(activeToolId = id))
                                onSelectCanonicalTool(id, mappedTool)
                            }
                            .testTag("tony_tool_$id"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            icon,
                            contentDescription = id,
                            tint = if (active) tokens.accentFgColor else tokens.iconColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (onionSkinEnabled) Color(tokens.warning).copy(alpha = 0.28f) else Color.Transparent)
                        .clickable(onClick = onToggleOnion)
                        .testTag("tony_tool_onion"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Visibility,
                        contentDescription = "Onion Skin",
                        tint = if (onionSkinEnabled) tokens.warningColor else Color(tokens.textDim),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Dynamic LEFT slot if Node View or Timeline is snapped left
            if (nodeOnLeft || timelineOnLeft) {
                Column(modifier = Modifier.width(leftDockW.dp).fillMaxHeight().zIndex(2f).clipToBounds().background(Color(tokens.panel)).border(0.5.dp, Color(tokens.border))) {
                    if (nodeOnLeft) {
                        StudioDockPanelHeader(
                            title = "Node View",
                            panelId = "tony_node_view",
                            tokens = tokens,
                            onCollapse = { onDockAction("TOGGLE_COLLAPSE", it, DockRegion.COLLAPSED_EDGE, 0f, 0f) },
                            onMoveRegion = { pid, reg -> onDockAction("MOVE_REGION", pid, reg, 0f, 0f) },
                            onHeaderDragStart = onHeaderDragStart,
                            onHeaderDragMove = onHeaderDragMove,
                            onHeaderDragEnd = onHeaderDragEnd,
                            onHeaderDragCancel = onHeaderDragCancel
                        )
                        HarmonyNodeViewPanel(harmonyState, Color(tokens.panel), Color(tokens.accent), Color(tokens.text), onUpdateHarmony, Modifier.weight(1f).fillMaxWidth())
                    }
                    if (timelineOnLeft) {
                        StudioDockPanelHeader(
                            title = if (showXsheet) "Xsheet" else "Timeline",
                            panelId = "tony_timeline",
                            tokens = tokens,
                            onCollapse = { onDockAction("TOGGLE_COLLAPSE", it, DockRegion.COLLAPSED_EDGE, 0f, 0f) },
                            onMoveRegion = { pid, reg -> onDockAction("MOVE_REGION", pid, reg, 0f, 0f) },
                            onHeaderDragStart = onHeaderDragStart,
                            onHeaderDragMove = onHeaderDragMove,
                            onHeaderDragEnd = onHeaderDragEnd,
                            onHeaderDragCancel = onHeaderDragCancel
                        )
                        HarmonyAuthenticTimeline(
                            project, currentFrameIndex, activeLayerIndex, isPlaying, onionSkinEnabled, showXsheet, palette,
                            onSelectFrame, onSelectLayer, onToggleLayerVis, onToggleLayerLock, onTogglePlay, onPrevFrame, onNextFrame,
                            onAddFrame, onDuplicateFrame, onDeleteFrame, onAddPeg, onToggleOnion, onToggleXsheet, onSetHold, onChangeFps,
                            Modifier.weight(1f).fillMaxWidth()
                        )
                    }
                }
                DockSplitterVertical(Color(tokens.border), Color(tokens.accent)) { dx ->
                    onDockAction("RESIZE_LEFT_DOCK", "", DockRegion.LEFT, dx / density, 0f)
                }
            }

            // 2. Central Camera / Drawing viewport + Art Layers strip (O / L / C / U)
            Column(modifier = Modifier.weight(1f).fillMaxHeight().zIndex(0f).clipToBounds()) {
                if (nodeOnTop || timelineOnTop) {
                    Column(modifier = Modifier.fillMaxWidth().height(120.dp).zIndex(2f).background(Color(tokens.panel)).border(0.5.dp, Color(tokens.border))) {
                        if (nodeOnTop) {
                            StudioDockPanelHeader(
                                title = "Node View",
                                panelId = "tony_node_view",
                                tokens = tokens,
                                onCollapse = { onDockAction("TOGGLE_COLLAPSE", it, DockRegion.COLLAPSED_EDGE, 0f, 0f) },
                                onMoveRegion = { pid, reg -> onDockAction("MOVE_REGION", pid, reg, 0f, 0f) },
                                onHeaderDragStart = onHeaderDragStart,
                                onHeaderDragMove = onHeaderDragMove,
                                onHeaderDragEnd = onHeaderDragEnd,
                                onHeaderDragCancel = onHeaderDragCancel
                            )
                            HarmonyNodeViewPanel(harmonyState, Color(tokens.panel), Color(tokens.accent), Color(tokens.text), onUpdateHarmony, Modifier.weight(1f).fillMaxWidth())
                        }
                        if (timelineOnTop) {
                            StudioDockPanelHeader(
                                title = if (showXsheet) "Xsheet" else "Timeline",
                                panelId = "tony_timeline",
                                tokens = tokens,
                                onCollapse = { onDockAction("TOGGLE_COLLAPSE", it, DockRegion.COLLAPSED_EDGE, 0f, 0f) },
                                onMoveRegion = { pid, reg -> onDockAction("MOVE_REGION", pid, reg, 0f, 0f) },
                                onHeaderDragStart = onHeaderDragStart,
                                onHeaderDragMove = onHeaderDragMove,
                                onHeaderDragEnd = onHeaderDragEnd,
                                onHeaderDragCancel = onHeaderDragCancel
                            )
                            HarmonyAuthenticTimeline(
                                project, currentFrameIndex, activeLayerIndex, isPlaying, onionSkinEnabled, showXsheet, palette,
                                onSelectFrame, onSelectLayer, onToggleLayerVis, onToggleLayerLock, onTogglePlay, onPrevFrame, onNextFrame,
                                onAddFrame, onDuplicateFrame, onDeleteFrame, onAddPeg, onToggleOnion, onToggleXsheet, onSetHold, onChangeFps,
                                Modifier.weight(1f).fillMaxWidth()
                            )
                        }
                    }
                }
                // View tabs: Drawing | Camera
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(21.dp)
                        .background(Color(tokens.header))
                        .border(0.4.dp, Color(tokens.border))
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    listOf("Camera", "Drawing").forEachIndexed { idx, lbl ->
                        val sel = tonyState.viewTab == idx
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .background(if (sel) Color(tokens.panelAlt) else Color.Transparent)
                                .border(0.4.dp, if (sel) Color(tokens.accent) else Color.Transparent)
                                .clickable { onUpdateTony(tonyState.copy(viewTab = idx)) }
                                .padding(horizontal = 10.dp)
                                .testTag("tony_view_tab_${lbl.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(lbl, color = if (sel) Color(tokens.accent) else Color(tokens.textDim), fontSize = 8.2.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (tonyState.viewTab == 1) "Drawing View (Isolado)" else "Camera View",
                        color = Color(tokens.textDim),
                        fontSize = 7.5.sp
                    )
                }

                // Live canvas + optional TV/HD Safe Frame gate + Right Art Layer strip (Overlay, Line Art, Colour Art, Underlay)
                Row(modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                    Box(modifier = Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
                        canvasStage(Modifier.fillMaxSize().clipToBounds())
                        if (tonyState.safeFrameEnabled && tonyState.viewTab == 0) {
                            androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                                val actionM = 0.05f
                                val titleM = 0.10f
                                val safeColor = Color(tokens.accent).copy(alpha = 0.65f)
                                drawRect(
                                    color = safeColor,
                                    topLeft = androidx.compose.ui.geometry.Offset(size.width * actionM, size.height * actionM),
                                    size = androidx.compose.ui.geometry.Size(size.width * (1f - 2f * actionM), size.height * (1f - 2f * actionM)),
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f)
                                )
                                drawRect(
                                    color = Color(tokens.warning).copy(alpha = 0.55f),
                                    topLeft = androidx.compose.ui.geometry.Offset(size.width * titleM, size.height * titleM),
                                    size = androidx.compose.ui.geometry.Size(size.width * (1f - 2f * titleM), size.height * (1f - 2f * titleM)),
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f)
                                )
                                // Center crosshair
                                val cx = size.width * 0.5f
                                val cy = size.height * 0.5f
                                drawLine(safeColor, androidx.compose.ui.geometry.Offset(cx - 10f, cy), androidx.compose.ui.geometry.Offset(cx + 10f, cy), 1f)
                                drawLine(safeColor, androidx.compose.ui.geometry.Offset(cx, cy - 10f), androidx.compose.ui.geometry.Offset(cx, cy + 10f), 1f)
                            }
                        }
                    }
                    Column(
                        modifier = Modifier
                            .width(26.dp)
                            .fillMaxHeight()
                            .zIndex(2f)
                            .background(Color(tokens.panel))
                            .border(0.5.dp, Color(tokens.border))
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("ART", color = Color(tokens.textDim), fontSize = 6.2.sp, fontWeight = FontWeight.Bold)
                        val drawingIsolated = tonyState.viewTab == 1
                        TonyArtLayer.entries.forEach { al ->
                            val isAct = tonyState.activeArtLayer == al
                            val isVis = al in tonyState.visibleArtLayers
                            val effectiveAlpha = com.example.engine.NativeRustBridge.tonyEvalArtLayerAlpha(
                                activeLayerId = tonyState.activeArtLayer.ordinal,
                                targetLayerId = al.ordinal,
                                drawingViewIsolated = drawingIsolated
                            ).let { if (it.isFinite()) it.coerceIn(0.20f, 1f) else 1f }
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(19.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(
                                            when {
                                                isAct -> Color(tokens.accent)
                                                isVis -> Color(tokens.panelAlt).copy(alpha = effectiveAlpha)
                                                else -> Color.Transparent
                                            }
                                        )
                                        .border(0.6.dp, if (isAct) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(3.dp))
                                        .clickable { onUpdateTony(tonyState.copy(activeArtLayer = al, visibleArtLayers = tonyState.visibleArtLayers + al)) }
                                        .testTag("tony_art_layer_${al.code}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        al.code,
                                        color = if (isAct) tokens.accentFgColor else if (isVis) Color(tokens.text).copy(alpha = effectiveAlpha) else Color(tokens.textDim),
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (isVis) Color(tokens.accent).copy(alpha = effectiveAlpha) else Color(tokens.border))
                                        .clickable {
                                            val next = if (isVis && tonyState.visibleArtLayers.size > 1) {
                                                tonyState.visibleArtLayers - al
                                            } else {
                                                tonyState.visibleArtLayers + al
                                            }
                                            onUpdateTony(tonyState.copy(visibleArtLayers = next))
                                        }
                                        .testTag("tony_art_vis_${al.code}")
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        // Classic Toon Boom "Create Colour Art from Line Art" shortcut
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(tokens.panelAlt))
                                .border(0.5.dp, Color(tokens.accent).copy(0.65f), RoundedCornerShape(3.dp))
                                .clickable {
                                    onCreateColourArtFromLineArt()
                                    onUpdateTony(
                                        tonyState.copy(
                                            activeArtLayer = TonyArtLayer.COLOUR_ART,
                                            visibleArtLayers = tonyState.visibleArtLayers + TonyArtLayer.LINE_ART + TonyArtLayer.COLOUR_ART
                                        )
                                    )
                                }
                                .padding(horizontal = 2.dp, vertical = 3.dp)
                                .testTag("tony_line_to_colour_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("L→C", color = Color(tokens.accent), fontSize = 5.6.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Camera bottom status readout
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                        .background(Color(tokens.header))
                        .border(0.4.dp, Color(tokens.border))
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("${(zoom * 100f).toInt()}%", color = Color(tokens.accent), fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
                    Text("Tool: $activeToolId", color = Color(tokens.textDim), fontSize = 7.5.sp)
                    Text("Fr ${currentFrameIndex + 1}", color = Color(tokens.text), fontSize = 7.5.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text(tonyState.activeArtLayer.labelPt, color = Color(tokens.accent), fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
                }
            }

            // 3. Right split dock: Top Node View | Bottom Colour / Tool Properties / Pegs / Subst
            if (showRightColumn) {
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
                    if (showRightNode) {
                        StudioDockPanelHeader(
                            title = "Node View",
                            panelId = "tony_node_view",
                            tokens = tokens,
                            onCollapse = { onDockAction("TOGGLE_COLLAPSE", it, DockRegion.COLLAPSED_EDGE, 0f, 0f) },
                            onMoveRegion = { pid, reg -> onDockAction("MOVE_REGION", pid, reg, 0f, 0f) },
                            onHeaderDragStart = onHeaderDragStart,
                            onHeaderDragMove = onHeaderDragMove,
                            onHeaderDragEnd = onHeaderDragEnd,
                            onHeaderDragCancel = onHeaderDragCancel
                        )
                        HarmonyNodeViewPanel(
                            state = harmonyState,
                            panelColor = Color(tokens.panel),
                            accentColor = Color(tokens.accent),
                            textColor = Color(tokens.text),
                            onUpdateState = onUpdateHarmony,
                            modifier = Modifier.weight(0.52f).fillMaxWidth()
                        )
                    }
                    if (timelineOnRight) {
                        StudioDockPanelHeader(
                            title = if (showXsheet) "Xsheet" else "Timeline",
                            panelId = "tony_timeline",
                            tokens = tokens,
                            onCollapse = { onDockAction("TOGGLE_COLLAPSE", it, DockRegion.COLLAPSED_EDGE, 0f, 0f) },
                            onMoveRegion = { pid, reg -> onDockAction("MOVE_REGION", pid, reg, 0f, 0f) },
                            onHeaderDragStart = onHeaderDragStart,
                            onHeaderDragMove = onHeaderDragMove,
                            onHeaderDragEnd = onHeaderDragEnd,
                            onHeaderDragCancel = onHeaderDragCancel
                        )
                        HarmonyAuthenticTimeline(
                            project, currentFrameIndex, activeLayerIndex, isPlaying, onionSkinEnabled, showXsheet, palette,
                            onSelectFrame, onSelectLayer, onToggleLayerVis, onToggleLayerLock, onTogglePlay, onPrevFrame, onNextFrame,
                            onAddFrame, onDuplicateFrame, onDeleteFrame, onAddPeg, onToggleOnion, onToggleXsheet, onSetHold, onChangeFps,
                            Modifier.weight(0.45f).fillMaxWidth()
                        )
                    }

                    // Bottom tabbed panel: Colour (linked swatches!) | Tool Properties | Pegs | Subst
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(21.dp)
                            .background(Color(tokens.header))
                            .border(0.4.dp, Color(tokens.border)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf("Colour", "Props", "Pegs", "Subst").forEachIndexed { idx, lbl ->
                            val sel = tonyState.rightBottomTab == idx
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(if (sel) Color(tokens.accent) else Color.Transparent)
                                    .clickable { onUpdateTony(tonyState.copy(rightBottomTab = idx)) }
                                    .testTag("tony_right_tab_${lbl.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    lbl,
                                    color = if (sel) tokens.accentFgColor else Color(tokens.textDim),
                                    fontSize = 7.2.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(0.48f).fillMaxWidth().clipToBounds()) {
                        AnimatedContent(
                            targetState = tonyState.rightBottomTab,
                            transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(100)) },
                            label = "tony_inspector_tab"
                        ) { rbTab ->
                        when (rbTab) {
                            0 -> TonyLinkedColourPanel(
                                tonyState = tonyState,
                                tokens = tokens,
                                onSelectSwatch = { sw ->
                                    onUpdateTony(tonyState.copy(selectedSwatchId = sw.id))
                                    onSelectColor(sw.argb)
                                },
                                onEditSwatchColor = onEditLinkedSwatch,
                                onAddSwatch = { name, argb ->
                                    val newId = "sw_${System.currentTimeMillis() % 100000}"
                                    val sw = com.example.model.LinkedColourSwatch(newId, name, argb)
                                    onUpdateTony(
                                        tonyState.copy(
                                            linkedPalette = tonyState.linkedPalette + sw,
                                            selectedSwatchId = newId
                                        )
                                    )
                                    onSelectColor(argb)
                                }
                            )
                            1 -> Column(
                                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(6.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text("Tool Properties ($activeToolId)", color = Color(tokens.accent), fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
                                Text("Tamanho: ${brushSize.toInt()} px", color = Color(tokens.text), fontSize = 8.sp)
                                StudioThinSlider(
                                    value = brushSize.coerceIn(1f, 120f),
                                    onValueChange = onChangeBrushSize,
                                    valueRange = 1f..120f,
                                    accentColor = Color(tokens.accent),
                                    trackColor = Color(tokens.bg),
                                    thumbColor = Color(tokens.text),
                                    barHeightDp = 3f
                                )
                                Text("Opacidade: ${(brushOpacity * 100).toInt()}%", color = Color(tokens.text), fontSize = 8.sp)
                                StudioThinSlider(
                                    value = brushOpacity.coerceIn(0.05f, 1f),
                                    onValueChange = onChangeBrushOpacity,
                                    valueRange = 0.05f..1f,
                                    accentColor = Color(tokens.accent),
                                    trackColor = Color(tokens.bg),
                                    thumbColor = Color(tokens.text),
                                    barHeightDp = 3f
                                )
                                Text("Paint Mode", color = Color(tokens.textDim), fontSize = 7.4.sp, fontWeight = FontWeight.Bold)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    TonyPaintMode.entries.forEach { pm ->
                                        val sel = tonyState.paintMode == pm
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(if (sel) Color(tokens.accent) else Color(tokens.panelAlt))
                                                .border(0.5.dp, if (sel) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(3.dp))
                                                .clickable { onUpdateTony(tonyState.copy(paintMode = pm)) }
                                                .padding(vertical = 3.dp)
                                                .testTag("tony_paint_mode_${pm.name.lowercase()}"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(pm.labelPt, color = if (sel) tokens.accentFgColor else Color(tokens.text), fontSize = 6.8.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                Text("Art Layer: ${tonyState.activeArtLayer.labelPt}", color = Color(tokens.textDim), fontSize = 7.6.sp)
                                Text("Adicionar Nó de Efeito:", color = Color(tokens.textDim), fontSize = 7.2.sp, fontWeight = FontWeight.Bold)
                                val effectPresets = listOf(
                                    "Cutter" to HarmonyNodeType.CUTTER,
                                    "Composite" to HarmonyNodeType.COMPOSITE,
                                    "Blur" to HarmonyNodeType.EFFECT_BLUR,
                                    "Glow" to HarmonyNodeType.EFFECT_GLOW,
                                    "Shadow" to HarmonyNodeType.EFFECT_SHADOW,
                                    "Colour-Scale" to HarmonyNodeType.COLOUR_SCALE,
                                    "Transp." to HarmonyNodeType.TRANSPARENCY
                                )
                                effectPresets.chunked(2).forEach { pair ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        pair.forEach { (label, nodeType) ->
                                            Box(
                                                Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(3.dp))
                                                    .background(Color(tokens.panelAlt))
                                                    .border(0.5.dp, Color(tokens.accent).copy(0.7f), RoundedCornerShape(3.dp))
                                                    .clickable {
                                                        val idxOffset = (harmonyState.nodes.size % 5) * 0.06f
                                                        val node = com.example.model.HarmonyNode(
                                                            label = label,
                                                            type = nodeType,
                                                            x = (0.34f + idxOffset).coerceIn(0.15f, 0.85f),
                                                            y = (0.36f + ((harmonyState.nodes.size / 5) % 4) * 0.12f).coerceIn(0.15f, 0.85f)
                                                        )
                                                        onUpdateHarmony(harmonyState.copy(nodes = harmonyState.nodes + node))
                                                    }
                                                    .padding(vertical = 3.dp)
                                                    .testTag("tony_add_node_${label.lowercase()}"),
                                                contentAlignment = Alignment.Center
                                            ) { Text("+ $label", color = Color(tokens.accent), fontSize = 6.8.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                                        }
                                    }
                                }
                            }
                            2 -> HarmonyPegsAndDeformersPanel(harmonyState, Color(tokens.panel), Color(tokens.accent), Color(tokens.text), onUpdateHarmony)
                            else -> HarmonySubstitutionsAndMasterPanel(harmonyState, Color(tokens.panel), Color(tokens.accent), Color(tokens.text), onUpdateHarmony)
                        }
                        }
                    }
                }
            }
        }
        }

        // 4. Bottom full-width Timeline / Xsheet (and Node View if snapped bottom)
        if (timelineOnBottom || nodeOnBottom) {
            DockSplitterHorizontal(Color(tokens.border), Color(tokens.accent)) { dy ->
                onDockAction("RESIZE_BOTTOM_DOCK", "", DockRegion.BOTTOM, 0f, -dy / density)
            }
            Column(modifier = Modifier.fillMaxWidth().height(bottomDockH.dp).zIndex(2f).clipToBounds()) {
                if (nodeOnBottom) {
                    StudioDockPanelHeader(
                        title = "Node View",
                        panelId = "tony_node_view",
                        tokens = tokens,
                        onCollapse = { onDockAction("TOGGLE_COLLAPSE", it, DockRegion.COLLAPSED_EDGE, 0f, 0f) },
                        onMoveRegion = { pid, reg -> onDockAction("MOVE_REGION", pid, reg, 0f, 0f) },
                        onHeaderDragStart = onHeaderDragStart,
                        onHeaderDragMove = onHeaderDragMove,
                        onHeaderDragEnd = onHeaderDragEnd,
                        onHeaderDragCancel = onHeaderDragCancel
                    )
                    HarmonyNodeViewPanel(harmonyState, Color(tokens.panel), Color(tokens.accent), Color(tokens.text), onUpdateHarmony, Modifier.weight(1f).fillMaxWidth())
                }
                if (timelineOnBottom) {
                    StudioDockPanelHeader(
                        title = if (showXsheet) "Xsheet (Exposure Sheet)" else "Timeline",
                        panelId = "tony_timeline",
                        tokens = tokens,
                        onCollapse = { onDockAction("TOGGLE_COLLAPSE", it, DockRegion.COLLAPSED_EDGE, 0f, 0f) },
                        onMoveRegion = { pid, reg -> onDockAction("MOVE_REGION", pid, reg, 0f, 0f) },
                        onHeaderDragStart = onHeaderDragStart,
                        onHeaderDragMove = onHeaderDragMove,
                        onHeaderDragEnd = onHeaderDragEnd,
                        onHeaderDragCancel = onHeaderDragCancel
                    )
                if (showXsheet) {
                    HarmonyXsheetPanel(
                        project, harmonyState, currentFrameIndex,
                        Color(tokens.panel), Color(tokens.accent), Color(tokens.text),
                        onSelectFrame, onSetHold, Modifier.weight(1f).fillMaxWidth()
                    )
                } else {
                    HarmonyAuthenticTimeline(
                        project = project,
                        currentFrameIndex = currentFrameIndex,
                        activeLayerIndex = activeLayerIndex,
                        isPlaying = isPlaying,
                        onionSkinEnabled = onionSkinEnabled,
                        showXsheet = showXsheet,
                        palette = palette,
                        onSelectFrame = onSelectFrame,
                        onSelectLayer = onSelectLayer,
                        onToggleLayerVis = onToggleLayerVis,
                        onToggleLayerLock = onToggleLayerLock,
                        onTogglePlay = onTogglePlay,
                        onPrevFrame = onPrevFrame,
                        onNextFrame = onNextFrame,
                        onAddFrame = onAddFrame,
                        onDuplicateFrame = onDuplicateFrame,
                        onDeleteFrame = onDeleteFrame,
                        onAddPeg = onAddPeg,
                        onToggleOnion = onToggleOnion,
                        onToggleXsheet = onToggleXsheet,
                        onSetHold = onSetHold,
                        onChangeFps = onChangeFps,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                }
                }
            }
        }
    }
}

@Composable
private fun TonyToolbarReadout(label: String, value: String, tokens: RustThemeTokens) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = Color(tokens.textDim), fontSize = 7.2.sp)
        Box(
            Modifier
                .clip(RoundedCornerShape(2.dp))
                .background(Color(tokens.panel))
                .border(0.4.dp, Color(tokens.border), RoundedCornerShape(2.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp)
        ) {
            Text(value, color = Color(tokens.text), fontSize = 7.6.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun TonyLinkedColourPanel(
    tonyState: TonyModeState,
    tokens: RustThemeTokens,
    onSelectSwatch: (com.example.model.LinkedColourSwatch) -> Unit,
    onEditSwatchColor: (swatchId: String, newArgb: Long) -> Unit,
    onAddSwatch: (name: String, argb: Long) -> Unit
) {
    val quickEdits = listOf(0xFFE5484DL, 0xFFFFB224L, 0xFF30A46CL, 0xFF0090FFL, 0xFF8E4EC6L, 0xFF1C2024L)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(5.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Linked Palette", color = Color(tokens.textDim), fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(tokens.panelAlt))
                        .border(0.5.dp, Color(tokens.accent).copy(0.6f), RoundedCornerShape(2.dp))
                        .clickable {
                            val active = tonyState.linkedPalette.firstOrNull { it.id == tonyState.selectedSwatchId }
                            onAddSwatch("${active?.name ?: "Cor"} Copy", active?.argb ?: tokens.accent)
                        }
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                        .testTag("tony_clone_swatch_btn")
                ) { Text("Clone", color = Color(tokens.text), fontSize = 6.2.sp, fontWeight = FontWeight.Bold) }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(tokens.accent))
                        .clickable {
                            val nextIdx = tonyState.linkedPalette.size + 1
                            onAddSwatch("Swatch $nextIdx", quickEdits[nextIdx % quickEdits.size])
                        }
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                        .testTag("tony_add_swatch_btn")
                ) { Text("+ Cor", color = tokens.accentFgColor, fontSize = 6.2.sp, fontWeight = FontWeight.Bold) }
            }
        }
        tonyState.linkedPalette.forEach { sw ->
            val sel = sw.id == tonyState.selectedSwatchId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (sel) tokens.timelineSelectionColor else Color(tokens.panelAlt))
                    .border(if (sel) 0.8.dp else 0.3.dp, if (sel) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(3.dp))
                    .clickable { onSelectSwatch(sw) }
                    .padding(horizontal = 4.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(Modifier.size(13.dp).clip(RoundedCornerShape(2.dp)).background(Color(sw.argb)).border(0.6.dp, Color(tokens.border), RoundedCornerShape(2.dp)))
                Text(sw.name, color = Color(tokens.text), fontSize = 8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
        }
        Text("Recolorir swatch vinculado:", color = Color(tokens.textDim), fontSize = 7.sp)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            quickEdits.forEach { c ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(15.dp)
                        .clip(CircleShape)
                        .background(Color(c))
                        .border(0.5.dp, Color(tokens.border), CircleShape)
                        .clickable { onEditSwatchColor(tonyState.selectedSwatchId, c) }
                )
            }
        }
    }
}
