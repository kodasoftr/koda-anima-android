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
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.engine.NativeRustBridge
import com.example.model.AnimationProject
import com.example.model.DockLayoutState
import com.example.model.DockRegion
import com.example.model.FlaxColorEffectMode
import com.example.model.FlaxFilterKind
import com.example.model.FlaxLayerKind
import com.example.model.FlaxLayerMeta
import com.example.model.FlaxNeoState
import com.example.model.FlaxTweenMode
import com.example.model.RustThemeTokens
import com.example.model.ToolType
import kotlin.math.max

/**
 * Dedicated **Flax Neo** workspace (reference: Stage + Pasteboard + Properties/Library + far-right Tools, image #4).
 * Strictly isolated from Clip Mode — ZERO Clip Mode docks recycled.
 *
 * Layout:
 *  - Top document tab + `Scene 1` breadcrumb (clickable symbol editing stack) + zoom pill
 *  - Central `Pasteboard` surrounding framed `Stage` (live `CanvasView` strictly clipped inside Stage!)
 *  - Bottom-left `Timeline | Output` (`Normal`, `Mask`, `Guide`, `Motion Guide`, `Keyframe` solid dot,
 *    `Blank Keyframe` hollow circle, `Span`, F5/F6/F7, `Classic`/`Shape`/`Motion` Tween, red playhead)
 *  - Right docked `Properties | Library` contextual inspector (`Color Effects`: Alpha/Tint/Brightness/Advanced
 *    & `Filters`: Blur/Drop Shadow/Glow; `Library`: Graphic/Movie Clip/Button symbols)
 *  - Far-right 2-column vertical `Tools` bar with Fill/Stroke swatches at bottom!
 */
@Composable
fun FlaxNeoWorkspace(
    project: AnimationProject,
    currentFrameIndex: Int,
    activeLayerIndex: Int,
    selectedTool: ToolType,
    activeToolId: String = "selection",
    currentColor: Long,
    isPlaying: Boolean,
    onionSkinEnabled: Boolean,
    flaxState: FlaxNeoState,
    dockLayout: DockLayoutState,
    tokens: RustThemeTokens,
    density: Float,
    canvasStage: @Composable (Modifier) -> Unit,
    onUpdateFlax: (FlaxNeoState) -> Unit,
    onSelectTool: (ToolType) -> Unit,
    onSelectCanonicalTool: (rawId: String, mappedTool: ToolType) -> Unit = { _, t -> onSelectTool(t) },
    onSelectColor: (Long) -> Unit,
    onSelectFrame: (Int) -> Unit,
    onSelectLayer: (Int) -> Unit,
    onToggleLayerVis: (Int) -> Unit,
    onToggleLayerLock: (Int) -> Unit,
    onInsertKeyframeF6: () -> Unit,
    onInsertBlankF7: () -> Unit,
    onExtendFrameF5: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrevFrame: () -> Unit,
    onNextFrame: () -> Unit,
    onToggleOnion: () -> Unit,
    onChangeFps: (Int) -> Unit,
    onSetZoom: (Float) -> Unit,
    onOpenSymbolLibrary: () -> Unit,
    onDockAction: (action: String, panelId: String, region: DockRegion, da: Float, db: Float) -> Unit,
    onHeaderDragStart: ((panelId: String, title: String, rootXDp: Float, rootYDp: Float) -> Unit)? = null,
    onHeaderDragMove: ((panelId: String, rootXDp: Float, rootYDp: Float) -> Unit)? = null,
    onHeaderDragEnd: ((panelId: String, rootXDp: Float, rootYDp: Float) -> Unit)? = null,
    onHeaderDragCancel: (() -> Unit)? = null,
    onSyncFiltersToPostEffects: (Set<FlaxFilterKind>) -> Unit = {},
    onPlaceRealSymbol: (String) -> Unit = {},
    onOpenCreateRealSymbol: () -> Unit = {},
    onRequestImportBrush: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val rawLeftDockW = dockLayout.leftDockDp.coerceIn(110f, 240f)
    val rawRightDockW = dockLayout.rightDockDp.coerceIn(118f, 220f)
    val topDockH = dockLayout.topDockDp.coerceIn(88f, 220f)
    val bottomDockH = dockLayout.bottomDockDp.coerceIn(88f, 240f)

    val propPanel = dockLayout.panel("flax_properties")
    val timelinePanel = dockLayout.panel("flax_timeline")
    val toolsPanel = dockLayout.panel("flax_tools")

    val isPropActive = propPanel?.let { !it.collapsed } ?: true
    val propRegion = propPanel?.region ?: DockRegion.RIGHT
    val isTimelineActive = timelinePanel?.let { !it.collapsed } ?: true
    val timelineRegion = timelinePanel?.region ?: DockRegion.BOTTOM
    val isToolsActive = toolsPanel?.let { !it.collapsed } ?: true
    // Adobe Animate CC 2019 authenticity: Tools bar lives on the far-RIGHT edge unless user floats/moves to top/bottom
    val toolsRegion = toolsPanel?.region?.let { if (it == DockRegion.LEFT) DockRegion.RIGHT else it } ?: DockRegion.RIGHT

    val propOnLeft = isPropActive && propRegion == DockRegion.LEFT
    val propOnRight = isPropActive && propRegion == DockRegion.RIGHT
    val propOnTop = isPropActive && propRegion == DockRegion.TOP
    val propOnBottom = isPropActive && propRegion == DockRegion.BOTTOM

    val timelineOnBottom = isTimelineActive && timelineRegion == DockRegion.BOTTOM
    val timelineOnTop = isTimelineActive && timelineRegion == DockRegion.TOP
    val timelineOnLeft = isTimelineActive && timelineRegion == DockRegion.LEFT
    val timelineOnRight = isTimelineActive && timelineRegion == DockRegion.RIGHT

    val toolsOnLeft = false
    val toolsOnRight = isToolsActive && (toolsRegion == DockRegion.RIGHT || toolsRegion == DockRegion.LEFT)
    val toolsOnTop = isToolsActive && toolsRegion == DockRegion.TOP
    val toolsOnBottom = isToolsActive && toolsRegion == DockRegion.BOTTOM

    val renderInspectorContent: @Composable (Modifier) -> Unit = { inspMod ->
        Column(modifier = inspMod.background(Color(tokens.panel)).border(0.5.dp, Color(tokens.border))) {
            StudioDockPanelHeader(
                title = if (flaxState.rightInspectorTab == 0) "Properties" else "Library",
                panelId = "flax_properties",
                tokens = tokens,
                onCollapse = { onDockAction("TOGGLE_COLLAPSE", it, DockRegion.COLLAPSED_EDGE, 0f, 0f) },
                onMoveRegion = { pid, reg -> onDockAction("MOVE_REGION", pid, reg, 0f, 0f) },
                onHeaderDragStart = onHeaderDragStart,
                onHeaderDragMove = onHeaderDragMove,
                onHeaderDragEnd = onHeaderDragEnd,
                onHeaderDragCancel = onHeaderDragCancel
            )
            Row(
                modifier = Modifier.fillMaxWidth().height(22.dp).background(Color(tokens.header)).border(0.4.dp, Color(tokens.border))
            ) {
                listOf("Properties", "Library").forEachIndexed { idx, lbl ->
                    val sel = flaxState.rightInspectorTab == idx
                    Box(
                        Modifier.weight(1f).fillMaxHeight().background(if (sel) Color(tokens.panelAlt) else Color.Transparent)
                            .border(0.5.dp, if (sel) Color(tokens.accent) else Color.Transparent)
                            .clickable { onUpdateFlax(flaxState.copy(rightInspectorTab = idx)) }
                            .testTag("flax_tab_${lbl.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(lbl, color = if (sel) Color(tokens.accent) else Color(tokens.textDim), fontSize = 7.8.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (flaxState.rightInspectorTab == 0) {
                    FlaxSectionLabel("ACTIVE TOOL", tokens)
                    Text(
                        text = NativeRustBridge.resolveCanonicalTool("FLAX_NEO", activeToolId).label,
                        color = Color(tokens.text),
                        fontSize = 8.2.sp,
                        fontWeight = FontWeight.Bold
                    )
                    FlaxSectionLabel("DOCUMENT / STAGE", tokens)
                    Text("${project.name} (${project.resolution.width} × ${project.resolution.height}px)", color = Color(tokens.text), fontSize = 8.sp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("FPS:", color = Color(tokens.textDim), fontSize = 7.4.sp, fontWeight = FontWeight.Bold)
                        EditableFpsInput(
                            fps = project.fps,
                            onChangeFps = onChangeFps,
                            accentColor = Color(tokens.accent),
                            bgColor = Color(tokens.bg),
                            borderColor = Color(tokens.border),
                            textColor = Color(tokens.text),
                            dimTextColor = Color(tokens.textDim),
                            testTag = "flax_fps_input"
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        listOf(12, 24, 30, 60).forEach { f ->
                            val sel = project.fps == f
                            Box(
                                Modifier.clip(RoundedCornerShape(2.dp)).background(if (sel) Color(tokens.accent) else Color(tokens.panelAlt))
                                    .clickable { onChangeFps(f) }.padding(horizontal = 4.dp, vertical = 1.5.dp)
                            ) { Text("$f", color = if (sel) tokens.accentFgColor else Color(tokens.text), fontSize = 6.8.sp, fontWeight = FontWeight.Bold) }
                        }
                    }

                    FlaxSectionLabel("TWEENING", tokens)
                    FlaxTweenMode.entries.forEach { tm ->
                        val sel = flaxState.tweenMode == tm
                        Box(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(2.dp))
                                .background(if (sel) tokens.timelineSelectionColor else Color(tokens.panelAlt))
                                .border(if (sel) 0.8.dp else 0.3.dp, if (sel) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(2.dp))
                                .clickable { onUpdateFlax(flaxState.copy(tweenMode = tm)) }
                                .padding(horizontal = 5.dp, vertical = 3.dp)
                        ) {
                            Text(tm.labelPt, color = Color(tokens.text), fontSize = 7.6.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                    Text("Ease: ${(flaxState.tweenEase * 100).toInt()}%", color = Color(tokens.textDim), fontSize = 7.sp)
                    StudioThinSlider(
                        value = flaxState.tweenEase,
                        onValueChange = { onUpdateFlax(flaxState.copy(tweenEase = it)) },
                        valueRange = -1f..1f,
                        accentColor = Color(tokens.accent),
                        trackColor = Color(tokens.bg),
                        thumbColor = Color(tokens.text),
                        barHeightDp = 3f
                    )
                    // Live easing curve preview powered by aligned Rust/Kotlin helper
                    val curveSamples = NativeRustBridge.flaxEvalEaseCurvePoints(flaxState.tweenMode.id, flaxState.tweenEase, 20)
                    androidx.compose.foundation.Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .background(Color(tokens.bg).copy(alpha = 0.55f), RoundedCornerShape(3.dp))
                            .border(0.5.dp, Color(tokens.border), RoundedCornerShape(3.dp))
                            .padding(3.dp)
                    ) {
                        val w = size.width
                        val h = size.height
                        // Linear reference diagonal
                        drawLine(
                            color = Color(tokens.textDim).copy(alpha = 0.35f),
                            start = androidx.compose.ui.geometry.Offset(0f, h),
                            end = androidx.compose.ui.geometry.Offset(w, 0f),
                            strokeWidth = 1f
                        )
                        val step = if (curveSamples.size > 1) w / (curveSamples.size - 1) else w
                        for (i in 0 until curveSamples.lastIndex) {
                            val x1 = i * step
                            val y1 = h * (1f - curveSamples[i].coerceIn(0f, 1f))
                            val x2 = (i + 1) * step
                            val y2 = h * (1f - curveSamples[i + 1].coerceIn(0f, 1f))
                            drawLine(
                                color = Color(tokens.accent),
                                start = androidx.compose.ui.geometry.Offset(x1, y1),
                                end = androidx.compose.ui.geometry.Offset(x2, y2),
                                strokeWidth = 2f
                            )
                        }
                    }

                    FlaxSectionLabel("COLOR EFFECTS", tokens)
                    val previewTint = NativeRustBridge.applyFlaxColorEffectArgb(
                        currentColor.toInt(),
                        flaxState.colorEffectMode.id,
                        flaxState.colorEffectAmount,
                        tokens.accent.toInt()
                    )
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.size(16.dp).background(Color(previewTint)).border(0.6.dp, Color(tokens.border)))
                        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            FlaxColorEffectMode.entries.forEach { cem ->
                                val sel = flaxState.colorEffectMode == cem
                                Box(
                                    Modifier.clip(RoundedCornerShape(2.dp)).background(if (sel) Color(tokens.accent) else Color(tokens.panelAlt))
                                        .clickable { onUpdateFlax(flaxState.copy(colorEffectMode = cem)) }.padding(horizontal = 4.dp, vertical = 2.dp)
                                ) { Text(cem.labelPt, color = if (sel) tokens.accentFgColor else Color(tokens.text), fontSize = 6.5.sp) }
                            }
                        }
                    }
                    if (flaxState.colorEffectMode != FlaxColorEffectMode.NONE) {
                        StudioThinSlider(
                            value = flaxState.colorEffectAmount,
                            onValueChange = { onUpdateFlax(flaxState.copy(colorEffectAmount = it)) },
                            valueRange = -1f..1f,
                            accentColor = Color(tokens.accent),
                            trackColor = Color(tokens.bg),
                            thumbColor = Color(tokens.text),
                            barHeightDp = 3f
                        )
                    }

                    FlaxSectionLabel("FILTERS", tokens)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        FlaxFilterKind.entries.forEach { fk ->
                            val active = fk in flaxState.activeFilters
                            Box(
                                Modifier.weight(1f).clip(RoundedCornerShape(2.dp))
                                    .background(if (active) Color(tokens.accent) else Color(tokens.panelAlt))
                                    .clickable {
                                        val next = if (active) flaxState.activeFilters - fk else flaxState.activeFilters + fk
                                        onUpdateFlax(flaxState.copy(activeFilters = next))
                                        onSyncFiltersToPostEffects(next)
                                    }.padding(vertical = 3.dp),
                                contentAlignment = Alignment.Center
                            ) { Text(fk.labelPt.take(6), color = if (active) tokens.accentFgColor else Color(tokens.text), fontSize = 6.6.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                } else {
                    FlaxSectionLabel("LIBRARY (${flaxState.customSymbols.size + project.symbols.size})", tokens)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        com.example.model.FlaxSymbolKind.entries.forEach { sk ->
                            Box(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color(tokens.panelAlt))
                                    .border(0.5.dp, Color(tokens.accent).copy(0.6f), RoundedCornerShape(2.dp))
                                    .clickable {
                                        val id = "sym_${flaxState.customSymbols.size + 1}"
                                        val entry = com.example.model.FlaxSymbolEntry(
                                            id = id,
                                            name = "${sk.labelPt.replace(" ", "_")}_${flaxState.customSymbols.size + 1}",
                                            kind = sk
                                        )
                                        onUpdateFlax(
                                            flaxState.copy(
                                                customSymbols = flaxState.customSymbols + entry,
                                                outputLog = flaxState.outputLog + "Symbol created: ${entry.name} (${sk.labelPt})"
                                            )
                                        )
                                    }
                                    .padding(vertical = 3.dp)
                                    .testTag("flax_add_sym_${sk.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("+ ${sk.labelPt.take(5)}", color = Color(tokens.accent), fontSize = 6.3.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(3.dp)).background(Color(tokens.accent))
                                .clickable(onClick = onOpenSymbolLibrary).padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) { Text("Biblioteca", color = tokens.accentFgColor, fontSize = 7.2.sp, fontWeight = FontWeight.Bold) }
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(3.dp)).background(Color(tokens.panelAlt))
                                .border(0.5.dp, Color(tokens.accent), RoundedCornerShape(3.dp))
                                .clickable(onClick = onOpenCreateRealSymbol).padding(vertical = 4.dp)
                                .testTag("flax_convert_real_symbol_btn"),
                            contentAlignment = Alignment.Center
                        ) { Text("+ Converter", color = Color(tokens.accent), fontSize = 7.2.sp, fontWeight = FontWeight.Bold) }
                    }
                    flaxState.customSymbols.forEach { sym ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(3.dp)).background(Color(tokens.panelAlt)).border(0.4.dp, Color(tokens.border), RoundedCornerShape(3.dp))
                                .clickable {
                                    onUpdateFlax(flaxState.copy(sceneBreadcrumb = flaxState.sceneBreadcrumb + sym.name))
                                }.padding(horizontal = 5.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(sym.name, color = Color(tokens.text), fontSize = 7.8.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(sym.kind.labelPt, color = Color(tokens.accent), fontSize = 6.4.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    project.symbols.forEach { s ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(3.dp)).background(Color(tokens.panelAlt)).border(0.4.dp, Color(tokens.accent).copy(0.45f), RoundedCornerShape(3.dp))
                                .clickable { onPlaceRealSymbol(s.id) }
                                .padding(horizontal = 5.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("▸ ${s.name}", color = Color(tokens.text), fontSize = 7.6.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text("Inserir", color = Color(tokens.accent), fontSize = 6.4.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    val renderTimelineDock: @Composable (Modifier) -> Unit = { tlMod ->
        Column(modifier = tlMod.clipToBounds()) {
            StudioDockPanelHeader(
                title = if (flaxState.bottomTab == 0) "Timeline" else "Output",
                panelId = "flax_timeline",
                tokens = tokens,
                onCollapse = { onDockAction("TOGGLE_COLLAPSE", it, DockRegion.COLLAPSED_EDGE, 0f, 0f) },
                onMoveRegion = { pid, reg -> onDockAction("MOVE_REGION", pid, reg, 0f, 0f) },
                onHeaderDragStart = onHeaderDragStart,
                onHeaderDragMove = onHeaderDragMove,
                onHeaderDragEnd = onHeaderDragEnd,
                onHeaderDragCancel = onHeaderDragCancel,
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        listOf("Timeline", "Output").forEachIndexed { idx, lbl ->
                            Text(
                                lbl,
                                color = if (flaxState.bottomTab == idx) Color(tokens.accent) else Color(tokens.textDim),
                                fontSize = 7.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { onUpdateFlax(flaxState.copy(bottomTab = idx)) }.padding(horizontal = 4.dp)
                            )
                        }
                    }
                }
            )
            AnimatedContent(
                targetState = flaxState.bottomTab,
                transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(100)) },
                label = "flax_bottom_tab",
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) { bTab ->
            if (bTab == 0) {
                FlaxRichTimeline(
                    project = project,
                    currentFrameIndex = currentFrameIndex,
                    activeLayerIndex = activeLayerIndex,
                    isPlaying = isPlaying,
                    onionSkinEnabled = onionSkinEnabled,
                    flaxState = flaxState,
                    tokens = tokens,
                    onSelectFrame = onSelectFrame,
                    onSelectLayer = onSelectLayer,
                    onToggleLayerVis = onToggleLayerVis,
                    onToggleLayerLock = onToggleLayerLock,
                    onCycleLayerKind = { lIdx ->
                        val cur = flaxState.layerMeta[lIdx] ?: FlaxLayerMeta()
                        val all = FlaxLayerKind.entries
                        val next = all[(all.indexOf(cur.kind) + 1) % all.size]
                        onUpdateFlax(flaxState.copy(layerMeta = flaxState.layerMeta + (lIdx to cur.copy(kind = next))))
                    },
                    onToggleLayerOutline = { lIdx ->
                        val cur = flaxState.layerMeta[lIdx] ?: FlaxLayerMeta()
                        onUpdateFlax(flaxState.copy(layerMeta = flaxState.layerMeta + (lIdx to cur.copy(outlineOnly = !cur.outlineOnly))))
                    },
                    onToggleOnionOutlines = {
                        onUpdateFlax(flaxState.copy(onionOutlines = !flaxState.onionOutlines))
                    },
                    onToggleEditMultipleFrames = {
                        onUpdateFlax(flaxState.copy(editMultipleFrames = !flaxState.editMultipleFrames))
                    },
                    onInsertKeyframeF6 = onInsertKeyframeF6,
                    onInsertBlankF7 = onInsertBlankF7,
                    onExtendFrameF5 = onExtendFrameF5,
                    onTogglePlay = onTogglePlay,
                    onPrevFrame = onPrevFrame,
                    onNextFrame = onNextFrame,
                    onToggleOnion = onToggleOnion,
                    onCycleTween = {
                        val all = FlaxTweenMode.entries
                        val next = all[(all.indexOf(flaxState.tweenMode) + 1) % all.size]
                        onUpdateFlax(flaxState.copy(tweenMode = next))
                    },
                    onChangeFps = onChangeFps,
                    onSelectShortcutTool = onSelectCanonicalTool,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().background(Color(tokens.panel)).padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("OUTPUT (${flaxState.outputLog.size})", color = Color(tokens.textDim), fontSize = 7.2.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Validar",
                                color = tokens.warningColor,
                                fontSize = 7.2.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clickable {
                                        val emptyFrames = project.frames.count { fr -> fr.layers.all { it.strokes.isEmpty() } }
                                        val lockedLayers = project.frames.getOrNull(currentFrameIndex)?.layers?.count { it.isLocked } ?: 0
                                        val msg = "Publish Check: ${project.frames.size} quadros ($emptyFrames vazios), $lockedLayers camada(s) travada(s) • ${project.fps} fps."
                                        onUpdateFlax(flaxState.copy(outputLog = flaxState.outputLog + msg))
                                    }
                                    .testTag("flax_validate_stage_btn")
                            )
                            Text(
                                "Limpar",
                                color = Color(tokens.accent),
                                fontSize = 7.2.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    onUpdateFlax(flaxState.copy(outputLog = listOf("Output limpo • ${project.fps} fps")))
                                }
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        flaxState.outputLog.forEach { line ->
                            Text(line, color = Color(tokens.text), fontSize = 8.sp)
                        }
                    }
                }
            }
            }
        }
    }

    val gridTools = listOf(
        Triple("selection", Icons.Default.NearMe, ToolType.SELECTION_ARROW),
        Triple("subselection", Icons.Default.Timeline, ToolType.BEZIER_PEN),
        Triple("lasso", Icons.Default.SelectAll, ToolType.LASSO),
        Triple("free_transform", Icons.Default.OpenWith, ToolType.SELECTION_ARROW),
        Triple("pen", Icons.Default.Create, ToolType.PEN),
        Triple("brush", Icons.Default.Brush, ToolType.BRUSH),
        Triple("rectangle", Icons.Default.CropSquare, ToolType.RECTANGLE),
        Triple("oval", Icons.Default.Circle, ToolType.CIRCLE),
        Triple("paint_bucket", Icons.Default.FormatColorFill, ToolType.BUCKET),
        Triple("eyedropper", Icons.Default.Colorize, ToolType.EYEDROPPER),
        Triple("eraser", Icons.Default.Gesture, ToolType.ERASER),
        Triple("text", Icons.Default.TextFields, ToolType.TEXT),
        Triple("bone", Icons.Default.Hub, ToolType.RIG_BONES),
        Triple("line", Icons.Default.HorizontalRule, ToolType.LINE)
    )

    val renderToolsVertical: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .width(48.dp)
                .fillMaxHeight()
                .zIndex(8f)
                .clipToBounds()
                .background(Color(tokens.panelAlt))
                .border(0.5.dp, Color(tokens.border)),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .background(Color(tokens.header))
                    .border(0.4.dp, Color(tokens.border)),
                contentAlignment = Alignment.Center
            ) {
                Text("»", color = Color(tokens.textDim), fontSize = 8.sp, fontWeight = FontWeight.Bold)
            }
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 2.dp, horizontal = 2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                gridTools.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        pair.forEach { (id, icon, tool) ->
                            val active = activeToolId.equals(id, ignoreCase = true)
                            Box(
                                Modifier
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(if (active) Color(tokens.accent) else Color(tokens.panel))
                                    .border(if (active) 1.dp else 0.4.dp, if (active) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(2.dp))
                                    .clickable { onSelectCanonicalTool(id, tool) }
                                    .testTag("flax_tool_$id"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    icon,
                                    contentDescription = tool.labelPt,
                                    tint = if (active) tokens.accentFgColor else tokens.iconColor,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }
                }
            }
            Column(
                modifier = Modifier.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Box(Modifier.size(28.dp).clickable { onSelectColor(flaxState.strokeColorArgb) }) {
                    Box(Modifier.size(16.dp).align(Alignment.BottomEnd).background(Color(currentColor)).border(0.9.dp, Color(tokens.text)))
                    Box(Modifier.size(16.dp).align(Alignment.TopStart).background(Color.Transparent).border(2.5.dp, Color(flaxState.strokeColorArgb)))
                }
            }
        }
    }

    val renderToolsHorizontal: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(8f)
                .background(Color(tokens.panelAlt))
                .border(0.5.dp, Color(tokens.border))
        ) {
            StudioDockPanelHeader(
                title = "Tools",
                panelId = "flax_tools",
                tokens = tokens,
                onCollapse = { onDockAction("TOGGLE_COLLAPSE", it, DockRegion.COLLAPSED_EDGE, 0f, 0f) },
                onMoveRegion = { pid, reg -> onDockAction("MOVE_REGION", pid, reg, 0f, 0f) },
                onHeaderDragStart = onHeaderDragStart,
                onHeaderDragMove = onHeaderDragMove,
                onHeaderDragEnd = onHeaderDragEnd,
                onHeaderDragCancel = onHeaderDragCancel
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                gridTools.forEach { (id, icon, tool) ->
                    val active = activeToolId.equals(id, ignoreCase = true)
                    Box(
                        Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (active) Color(tokens.accent) else Color(tokens.panel))
                            .border(if (active) 1.dp else 0.4.dp, if (active) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(3.dp))
                            .clickable { onSelectCanonicalTool(id, tool) }
                            .testTag("flax_tool_$id"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            icon,
                            contentDescription = tool.labelPt,
                            tint = if (active) tokens.accentFgColor else tokens.iconColor,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().background(Color(tokens.bg))) {
        val totalW = maxWidth.value.coerceAtLeast(300f)
        val isNarrow = totalW < 560f
        val leftDockW = if (isNarrow) rawLeftDockW.coerceAtMost((totalW * 0.28f).coerceAtLeast(92f)) else rawLeftDockW
        val rightDockW = if (isNarrow) rawRightDockW.coerceAtMost((totalW * 0.30f).coerceAtLeast(108f)) else rawRightDockW
    Row(modifier = Modifier.fillMaxSize()) {
        // Dynamic LEFT slot (Tools / Properties / Timeline when snapped left)
        if (toolsOnLeft) {
            renderToolsVertical()
        }
        if (propOnLeft || timelineOnLeft) {
            Column(
                modifier = Modifier
                    .width(leftDockW.dp)
                    .fillMaxHeight()
                    .zIndex(2f)
                    .clipToBounds()
            ) {
                if (propOnLeft) renderInspectorContent(Modifier.weight(1f).fillMaxWidth())
                if (timelineOnLeft) renderTimelineDock(Modifier.weight(1f).fillMaxWidth())
            }
            DockSplitterVertical(Color(tokens.border), Color(tokens.accent)) { dx ->
                onDockAction("RESIZE_LEFT_DOCK", "", DockRegion.LEFT, dx / density, 0f)
            }
        }

        // Center area: Document/Scene Bar + optional TOP dock + Pasteboard/Stage + optional BOTTOM dock
        Column(modifier = Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
            // Scene Breadcrumb bar (Scene 1 › Symbol...) + Stage zoom selector
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .zIndex(3f)
                    .background(Color(tokens.panel))
                    .border(0.4.dp, Color(tokens.border))
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(Icons.Default.Movie, contentDescription = null, tint = Color(tokens.accent), modifier = Modifier.size(12.dp))
                flaxState.sceneBreadcrumb.forEachIndexed { idx, crumb ->
                    if (idx > 0) Text("›", color = Color(tokens.textDim), fontSize = 9.sp)
                    Text(
                        crumb,
                        color = if (idx == flaxState.sceneBreadcrumb.lastIndex) Color(tokens.text) else Color(tokens.accent),
                        fontSize = 8.2.sp,
                        fontWeight = if (idx == flaxState.sceneBreadcrumb.lastIndex) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.clickable {
                            onUpdateFlax(flaxState.copy(sceneBreadcrumb = flaxState.sceneBreadcrumb.take(idx + 1)))
                        }
                    )
                }
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (isPlaying) Color(tokens.accent) else Color(tokens.panelAlt))
                        .border(0.5.dp, Color(tokens.accent).copy(0.7f), RoundedCornerShape(2.dp))
                        .clickable {
                            onUpdateFlax(
                                flaxState.copy(
                                    outputLog = flaxState.outputLog + "Test Movie • ${project.frames.size} frames @ ${project.fps} fps"
                                )
                            )
                            onTogglePlay()
                        }
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                        .testTag("flax_test_movie_btn")
                ) {
                    Text(if (isPlaying) "■ Stop" else "▶ Test", color = if (isPlaying) tokens.accentFgColor else Color(tokens.accent), fontSize = 7.2.sp, fontWeight = FontWeight.Bold)
                }
                listOf(50, 100, 150).forEach { z ->
                    val sel = flaxState.stageZoomPct == z
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (sel) Color(tokens.accent) else Color(tokens.panelAlt))
                            .clickable {
                                onUpdateFlax(flaxState.copy(stageZoomPct = z))
                                onSetZoom(z / 100f)
                            }
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text("$z%", color = if (sel) tokens.accentFgColor else Color(tokens.text), fontSize = 7.2.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (isPropActive) Color(tokens.accent).copy(0.22f) else Color(tokens.panelAlt))
                        .border(0.4.dp, Color(tokens.border), RoundedCornerShape(2.dp))
                        .clickable { onDockAction("TOGGLE_COLLAPSE", "flax_properties", DockRegion.COLLAPSED_EDGE, 0f, 0f) }
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                        .testTag("flax_toggle_props_btn")
                ) {
                    Text(if (isPropActive) "Props ▸" else "◂ Props", color = Color(tokens.text), fontSize = 7.sp, fontWeight = FontWeight.Bold)
                }
            }

            // Dynamic TOP slot (Tools / Timeline / Properties when snapped to Top)
            if (toolsOnTop) renderToolsHorizontal()
            if (timelineOnTop || propOnTop) {
                Column(modifier = Modifier.fillMaxWidth().height(topDockH.dp).zIndex(2f).clipToBounds()) {
                    if (timelineOnTop) renderTimelineDock(Modifier.weight(1f).fillMaxWidth())
                    if (propOnTop) renderInspectorContent(Modifier.weight(1f).fillMaxWidth())
                }
                DockSplitterHorizontal(Color(tokens.border), Color(tokens.accent)) { dy ->
                    onDockAction("RESIZE_TOP_DOCK", "", DockRegion.TOP, 0f, dy / density)
                }
            }

            // Spacious Stage surrounded by tight Adobe Animate CC 2019 pasteboard
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .zIndex(0f)
                    .clipToBounds()
                    .background(tokens.pasteboardColor)
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .shadow(4.dp)
                        .border(0.8.dp, Color(tokens.border))
                        .clipToBounds()
                ) {
                    canvasStage(Modifier.fillMaxSize().clipToBounds())
                }
            }

            // Dynamic BOTTOM slot (Timeline / Output / Properties / Tools when snapped to Bottom)
            if (timelineOnBottom || propOnBottom) {
                DockSplitterHorizontal(Color(tokens.border), Color(tokens.accent)) { dy ->
                    onDockAction("RESIZE_BOTTOM_DOCK", "", DockRegion.BOTTOM, 0f, -dy / density)
                }
                Column(modifier = Modifier.fillMaxWidth().height(bottomDockH.dp).zIndex(2f).clipToBounds()) {
                    if (timelineOnBottom) renderTimelineDock(Modifier.weight(1f).fillMaxWidth())
                    if (propOnBottom) renderInspectorContent(Modifier.weight(1f).fillMaxWidth())
                }
            }
            if (toolsOnBottom) renderToolsHorizontal()
        }

        // Dynamic RIGHT slot (Properties | Library / Timeline when snapped to Right)
        if (propOnRight || timelineOnRight) {
            DockSplitterVertical(Color(tokens.border), Color(tokens.accent)) { dx ->
                onDockAction("RESIZE_RIGHT_DOCK", "", DockRegion.RIGHT, -dx / density, 0f)
            }
            Column(
                modifier = Modifier
                    .width(rightDockW.dp)
                    .fillMaxHeight()
                    .zIndex(2f)
                    .clipToBounds()
            ) {
                if (propOnRight) renderInspectorContent(Modifier.weight(1f).fillMaxWidth())
                if (timelineOnRight) renderTimelineDock(Modifier.weight(1f).fillMaxWidth())
            }
        }

        // Far-right 2-column classic vertical Tools bar (default dock region = RIGHT)
        if (toolsOnRight) {
            renderToolsVertical()
        }
    }
    }
}

@Composable
private fun FlaxSectionLabel(title: String, tokens: RustThemeTokens) {
    Text(
        text = title,
        color = Color(tokens.accent),
        fontSize = 6.8.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.4.sp,
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(tokens.header))
            .padding(horizontal = 4.dp, vertical = 2.dp)
    )
}

@Composable
private fun FlaxRichTimeline(
    project: AnimationProject,
    currentFrameIndex: Int,
    activeLayerIndex: Int,
    isPlaying: Boolean,
    onionSkinEnabled: Boolean,
    flaxState: FlaxNeoState,
    tokens: RustThemeTokens,
    onSelectFrame: (Int) -> Unit,
    onSelectLayer: (Int) -> Unit,
    onToggleLayerVis: (Int) -> Unit,
    onToggleLayerLock: (Int) -> Unit,
    onCycleLayerKind: (Int) -> Unit,
    onToggleLayerOutline: (Int) -> Unit,
    onToggleOnionOutlines: () -> Unit,
    onToggleEditMultipleFrames: () -> Unit,
    onInsertKeyframeF6: () -> Unit,
    onInsertBlankF7: () -> Unit,
    onExtendFrameF5: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrevFrame: () -> Unit,
    onNextFrame: () -> Unit,
    onToggleOnion: () -> Unit,
    onCycleTween: () -> Unit,
    onChangeFps: (Int) -> Unit,
    onSelectShortcutTool: (rawId: String, mappedTool: ToolType) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeFrame = project.frames.getOrNull(currentFrameIndex)
    val layers = activeFrame?.layers ?: emptyList()
    val hScroll = rememberScrollState()
    val cellW = 16.dp
    val rowH = 21.dp
    val leftW = 112.dp
    val totalCols = max(project.frames.size + 12, 28)

    Column(modifier = modifier.fillMaxWidth().background(Color(tokens.panel)).border(0.6.dp, Color(tokens.border))) {
        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // Left Layer header column (with Mask / Guide / Motion Guide badges + eye / lock)
            Column(modifier = Modifier.width(leftW).fillMaxHeight().background(Color(tokens.panelAlt)).border(0.5.dp, Color(tokens.border))) {
                Box(Modifier.fillMaxWidth().height(17.dp).background(Color(tokens.header)).padding(horizontal = 4.dp), contentAlignment = Alignment.CenterStart) {
                    Text("Layers  •  Kind", color = Color(tokens.textDim), fontSize = 7.2.sp, fontWeight = FontWeight.Bold)
                }
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    layers.forEachIndexed { lIdx, layer ->
                        val sel = lIdx == activeLayerIndex
                        val meta = flaxState.layerMeta[lIdx] ?: FlaxLayerMeta()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(rowH)
                                .background(if (sel) tokens.timelineSelectionColor else Color.Transparent)
                                .border(0.3.dp, Color(tokens.border))
                                .clickable { onSelectLayer(lIdx) }
                                .padding(horizontal = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Box(
                                Modifier.clip(RoundedCornerShape(2.dp)).background(Color(tokens.accent).copy(0.22f))
                                    .clickable { onCycleLayerKind(lIdx) }.padding(horizontal = 3.dp, vertical = 1.dp)
                            ) { Text(meta.kind.badge, color = Color(tokens.accent), fontSize = 6.2.sp, fontWeight = FontWeight.Bold) }
                            Text(layer.name, color = Color(tokens.text), fontSize = 8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Icon(
                                if (layer.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = "Vis",
                                tint = Color(tokens.textDim),
                                modifier = Modifier.size(10.dp).clickable { onToggleLayerVis(lIdx) }
                            )
                            Icon(
                                if (layer.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = "Lock",
                                tint = if (layer.isLocked) tokens.warningColor else Color(tokens.textDim),
                                modifier = Modifier.size(10.dp).clickable { onToggleLayerLock(lIdx) }
                            )
                            // Classic Adobe Animate colored wireframe outline-only toggle square
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .background(if (meta.outlineOnly) Color.Transparent else Color(tokens.accent))
                                    .border(1.dp, Color(tokens.accent))
                                    .clickable { onToggleLayerOutline(lIdx) }
                                    .testTag("flax_layer_outline_$lIdx")
                            )
                        }
                    }
                }
            }

            // Right scrollable Frame grid (solid dot = Keyframe, hollow circle = Blank Keyframe, tinted span = Tween)
            Column(modifier = Modifier.weight(1f).fillMaxHeight().horizontalScroll(hScroll)) {
                Row(modifier = Modifier.height(17.dp).background(Color(tokens.header)).border(0.4.dp, Color(tokens.border))) {
                    for (c in 0 until totalCols) {
                        val isCur = c == currentFrameIndex
                        Box(
                            modifier = Modifier
                                .width(cellW)
                                .fillMaxHeight()
                                .background(if (isCur) tokens.playheadColor else Color.Transparent)
                                .border(0.3.dp, Color(tokens.border).copy(0.4f))
                                .clickable { if (c < project.frames.size) onSelectFrame(c) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (c == 0 || (c + 1) % 5 == 0 || isCur) {
                                Text("${c + 1}", color = if (isCur) contrastOnAccent(tokens.playheadColor) else Color(tokens.textDim), fontSize = 6.8.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    layers.forEachIndexed { lIdx, _ ->
                        Row(modifier = Modifier.height(rowH)) {
                            for (c in 0 until totalCols) {
                                val f = project.frames.getOrNull(c)
                                val hasArt = f?.layers?.getOrNull(lIdx)?.strokes?.isNotEmpty() == true
                                val isCur = c == currentFrameIndex
                                val inTween = f != null && flaxState.tweenMode != FlaxTweenMode.NONE && c < project.frames.lastIndex
                                Box(
                                    modifier = Modifier
                                        .width(cellW)
                                        .fillMaxHeight()
                                        .background(
                                            when {
                                                inTween -> Color(tokens.accent).copy(alpha = 0.22f)
                                                f != null && c % 5 == 4 -> Color(tokens.panelAlt).copy(alpha = 0.85f)
                                                f != null -> Color(tokens.panelAlt).copy(alpha = 0.45f)
                                                else -> Color.Transparent
                                            }
                                        )
                                        .border(0.3.dp, Color(tokens.border).copy(0.4f))
                                        .clickable { if (c < project.frames.size) onSelectFrame(c) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (f != null) {
                                        if (hasArt) {
                                            Box(Modifier.size(5.5.dp).clip(CircleShape).background(Color(tokens.text)))
                                        } else {
                                            Box(Modifier.size(5.dp).border(0.9.dp, Color(tokens.textDim), CircleShape))
                                        }
                                    }
                                    if (isCur) {
                                        Box(Modifier.width(1.5.dp).fillMaxHeight().background(tokens.playheadColor))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Timeline transport + F5/F6/F7 + Onion Skin footer (matches reference image #4!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .background(Color(tokens.header))
                .border(0.4.dp, Color(tokens.border))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(Icons.Default.SkipPrevious, contentDescription = "Anterior", tint = Color(tokens.text), modifier = Modifier.size(13.dp).clickable(onClick = onPrevFrame))
            Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "Play", tint = Color(tokens.accent), modifier = Modifier.size(15.dp).clickable(onClick = onTogglePlay))
            Icon(Icons.Default.SkipNext, contentDescription = "Próximo", tint = Color(tokens.text), modifier = Modifier.size(13.dp).clickable(onClick = onNextFrame))
            Box(Modifier.width(1.dp).height(12.dp).background(Color(tokens.border)))
            Text("F5", color = Color(tokens.text), fontSize = 7.8.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onExtendFrameF5).padding(horizontal = 4.dp))
            Text("●F6", color = Color(tokens.text), fontSize = 7.8.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onInsertKeyframeF6).padding(horizontal = 4.dp))
            Text("○F7", color = Color(tokens.text), fontSize = 7.8.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onInsertBlankF7).padding(horizontal = 4.dp))
            Text(flaxState.tweenMode.labelPt, color = Color(tokens.accent), fontSize = 7.6.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onCycleTween).padding(horizontal = 4.dp))
            Text(
                if (onionSkinEnabled) "Onion ON" else "Onion",
                color = if (onionSkinEnabled) Color(tokens.accent) else Color(tokens.textDim),
                fontSize = 7.6.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = onToggleOnion).padding(horizontal = 4.dp)
            )
            Text(
                "Outl",
                color = if (flaxState.onionOutlines) Color(tokens.accent) else Color(tokens.textDim),
                fontSize = 7.2.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (flaxState.onionOutlines) Color(tokens.accent).copy(0.2f) else Color.Transparent)
                    .clickable(onClick = onToggleOnionOutlines)
                    .padding(horizontal = 3.dp, vertical = 1.dp)
                    .testTag("flax_onion_outlines_btn")
            )
            Text(
                "EMF",
                color = if (flaxState.editMultipleFrames) tokens.warningColor else Color(tokens.textDim),
                fontSize = 7.2.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (flaxState.editMultipleFrames) tokens.warningColor.copy(0.2f) else Color.Transparent)
                    .clickable(onClick = onToggleEditMultipleFrames)
                    .padding(horizontal = 3.dp, vertical = 1.dp)
                    .testTag("flax_edit_multiple_frames_btn")
            )
            Text("${currentFrameIndex + 1} / ${project.frames.size}", color = Color(tokens.textDim), fontSize = 7.4.sp)
            EditableFpsInput(
                fps = project.fps,
                onChangeFps = onChangeFps,
                accentColor = Color(tokens.accent),
                bgColor = Color(tokens.bg),
                borderColor = Color(tokens.border),
                textColor = Color(tokens.text),
                dimTextColor = Color(tokens.textDim),
                testTag = "flax_tl_fps_input"
            )
            Box(Modifier.width(1.dp).height(12.dp).background(Color(tokens.border)))
            listOf("V", "A", "Q", "P", "B", "K", "M").forEach { key ->
                val resolved = NativeRustBridge.resolveKeymapAction("FLAX_NEO", key)
                if (resolved.ok) {
                    Text(
                        key,
                        color = Color(tokens.accent),
                        fontSize = 7.2.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(tokens.panelAlt))
                            .clickable {
                                val tool = when (resolved.actionId) {
                                    "selection", "free_transform" -> ToolType.SELECTION_ARROW
                                    "subselection" -> ToolType.BEZIER_PEN
                                    "pen" -> ToolType.PEN
                                    "brush" -> ToolType.BRUSH
                                    "paint_bucket" -> ToolType.BUCKET
                                    "bone" -> ToolType.RIG_BONES
                                    else -> ToolType.SELECTION_ARROW
                                }
                                onSelectShortcutTool(resolved.actionId, tool)
                            }
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                            .testTag("flax_key_$key")
                    )
                }
            }
        }
    }
}
