package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.model.AnimationProject
import com.example.model.ClipNeoBgMode
import com.example.model.ClipNeoRulerMode
import com.example.model.ClipNeoState
import com.example.model.RustThemeTokens
import com.example.model.ToolType

/**
 * Dedicated **Clip Neo** workspace (reference: minimalist paper studio, image #3).
 * Clean canvas first: NO Windows menu bar, NO Clip Mode docks.
 *
 * Layout:
 *  - Minimal top bar (`×`, project badge, `HIDE`/focus toggle, Export, `⋮` menu)
 *  - Floating compact left vertical pill dock (`Brush`, `Eraser`, `Lasso`, `Bucket`, `Text`, `⋯`/Ruler)
 *  - Right-edge collapsible `Layers` drawer tab (`<`) opening the sleek Layers Drawer
 *  - Bottom horizontal strip (`AUDIO`, `UNDO`, `REDO`, `COPY`, `PASTE` | `Frames Viewer` + `+` | prev/play/next | `LAYER` count badge)
 */
@Composable
fun ClipNeoWorkspace(
    project: AnimationProject,
    currentFrameIndex: Int,
    activeLayerIndex: Int,
    selectedTool: ToolType,
    activeToolId: String = "brush",
    canUndo: Boolean,
    canRedo: Boolean,
    isPlaying: Boolean,
    onionSkinEnabled: Boolean,
    neoState: ClipNeoState,
    tokens: RustThemeTokens,
    canvasStage: @Composable (Modifier) -> Unit,
    onUpdateNeo: (ClipNeoState) -> Unit,
    onBack: () -> Unit,
    onSelectTool: (ToolType) -> Unit,
    onSelectCanonicalTool: (rawId: String, mappedTool: ToolType) -> Unit = { _, t -> onSelectTool(t) },
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onCopyFrame: () -> Unit,
    onPasteFrame: () -> Unit,
    onSelectFrame: (Int) -> Unit,
    onAddFrame: () -> Unit,
    onPrevFrame: () -> Unit,
    onNextFrame: () -> Unit,
    onTogglePlay: () -> Unit,
    onToggleOnion: () -> Unit,
    onToggleRuler: (ClipNeoRulerMode) -> Unit,
    onSelectLayer: (Int) -> Unit,
    onAddLayer: () -> Unit,
    onToggleLayerVis: (Int) -> Unit,
    onToggleLayerLock: (Int) -> Unit,
    onChangeLayerOpacity: (Int, Float) -> Unit,
    onDuplicateLayer: (Int) -> Unit,
    onOpenAudio: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenColorTheme: () -> Unit,
    onOpenLayoutSwitcher: () -> Unit,
    onMoveLayerUp: (Int) -> Unit = {},
    onMoveLayerDown: (Int) -> Unit = {},
    audioTrackCount: Int = 0,
    onOpenThreeWheels: (() -> Unit)? = null,
    onDuplicateFrame: () -> Unit = {},
    onDeleteFrame: () -> Unit = {},
    onChangeFps: (Int) -> Unit = {},
    onDockAction: ((action: String, panelId: String, region: com.example.model.DockRegion, da: Float, db: Float) -> Unit)? = null,
    onHeaderDragStart: ((panelId: String, title: String, rootXDp: Float, rootYDp: Float) -> Unit)? = null,
    onHeaderDragMove: ((panelId: String, rootXDp: Float, rootYDp: Float) -> Unit)? = null,
    onHeaderDragEnd: ((panelId: String, rootXDp: Float, rootYDp: Float) -> Unit)? = null,
    onHeaderDragCancel: (() -> Unit)? = null,
    onChangeLayerBlend: (Int, String) -> Unit = { _, _ -> },
    onUpdateBgMode: (ClipNeoBgMode) -> Unit = {},
    onUpdateBgColor: (Long) -> Unit = {},
    onUpdateOnionSettings: (Int, Int, Float) -> Unit = { _, _, _ -> },
    onTogglePaperGrid: (Boolean) -> Unit = {},
    onMoveFrame: (Int, Int) -> Unit = { _, _ -> },
    onCopyAndPasteFrameFrom: (Int) -> Unit = {},
    onRequestImportBrush: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var topOverflowOpen by remember { mutableStateOf(false) }
    var rulerPopupOpen by remember { mutableStateOf(false) }
    val activeFrame = project.frames.getOrNull(currentFrameIndex)
    val layers = activeFrame?.layers ?: emptyList()

    Box(modifier = modifier.fillMaxSize().background(Color(tokens.bg))) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Minimal top bar (hidden when user activates HIDE focus mode)
            if (!neoState.chromeHidden) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(3f)
                        .background(Color(tokens.header))
                        .statusBarsPadding()
                        .height(40.dp)
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onBack)
                                .testTag("clip_neo_back_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Sair", tint = Color(tokens.text), modifier = Modifier.size(18.dp))
                        }
                        WorkspaceModeIcon(
                            mode = com.example.model.WorkspaceUiTheme.CLIP_NEX,
                            size = 22.dp
                        )
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(tokens.accent).copy(alpha = 0.16f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text("CLIP NEO", color = Color(tokens.accent), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Center HIDE toggle pill (matches reference image!)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onUpdateNeo(neoState.copy(chromeHidden = true)) }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("clip_neo_hide_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("HIDE", color = Color(tokens.text), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (neoState.stageSettingsOpen) Color(tokens.accent) else Color(tokens.panelAlt))
                                .border(0.5.dp, if (neoState.stageSettingsOpen) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(6.dp))
                                .clickable { onUpdateNeo(neoState.copy(stageSettingsOpen = !neoState.stageSettingsOpen)) }
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                                .testTag("clip_neo_fps_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${project.fps}fps", color = if (neoState.stageSettingsOpen) tokens.accentFgColor else Color(tokens.text), fontSize = 8.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (onionSkinEnabled) Color(tokens.accent).copy(alpha = 0.22f) else Color(tokens.panelAlt))
                                .border(0.5.dp, if (onionSkinEnabled) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(6.dp))
                                .clickable(onClick = onToggleOnion)
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                                .testTag("clip_neo_onion_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Visibility,
                                contentDescription = "Onion Skin",
                                tint = if (onionSkinEnabled) Color(tokens.accent) else Color(tokens.textDim),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        if (onOpenThreeWheels != null) {
                            Box(
                                Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onOpenThreeWheels)
                                    .testTag("clip_neo_three_wheels_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                ThreeWheelsIcon(
                                    tint = Color(tokens.text),
                                    accentColor = Color(tokens.accent),
                                    size = 18.dp
                                )
                            }
                        }
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onOpenExport),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.IosShare, contentDescription = "Exportar", tint = Color(tokens.accent), modifier = Modifier.size(17.dp))
                        }
                        Box {
                            Box(
                                Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable { topOverflowOpen = true },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.MoreVert, contentDescription = "Menu", tint = Color(tokens.text), modifier = Modifier.size(18.dp))
                            }
                            DropdownMenu(
                                expanded = topOverflowOpen,
                                onDismissRequest = { topOverflowOpen = false },
                                modifier = Modifier.background(Color(tokens.panel)).border(0.8.dp, Color(tokens.border))
                            ) {
                                DropdownMenuItem(
                                    onClick = { topOverflowOpen = false; onToggleOnion() },
                                    text = { Text(if (onionSkinEnabled) "✓ Onion Skin (${neoState.onionBefore}/${neoState.onionAfter})" else "Onion Skin", color = Color(tokens.text), fontSize = 11.sp) }
                                )
                                DropdownMenuItem(
                                    onClick = {
                                        val next = (neoState.onionBefore % 3) + 1
                                        onUpdateNeo(neoState.copy(onionBefore = next, onionAfter = next))
                                    },
                                    text = { Text("Quadros Fantasma: ${neoState.onionBefore} antes / ${neoState.onionAfter} depois", color = Color(tokens.textDim), fontSize = 10.sp) }
                                )
                                ClipNeoBgMode.entries.forEach { bgm ->
                                    DropdownMenuItem(
                                        onClick = {
                                            topOverflowOpen = false
                                            onUpdateNeo(neoState.copy(bgMode = bgm))
                                            onUpdateBgMode(bgm)
                                        },
                                        text = { Text("Fundo: ${bgm.labelPt}", color = if (neoState.bgMode == bgm) Color(tokens.accent) else Color(tokens.text), fontSize = 11.sp) }
                                    )
                                }
                                DropdownMenuItem(
                                    onClick = { topOverflowOpen = false; onUpdateNeo(neoState.copy(framesViewerOpen = true)) },
                                    text = { Text("Visualizador de Quadros…", color = Color(tokens.accent), fontSize = 11.sp) }
                                )
                                DropdownMenuItem(
                                    onClick = { topOverflowOpen = false; onRequestImportBrush() },
                                    text = { Text("Importar Pincel (.kpp/.sut/.abr)…", color = Color(tokens.text), fontSize = 11.sp) }
                                )
                                DropdownMenuItem(
                                    onClick = { topOverflowOpen = false; onOpenColorTheme() },
                                    text = { Text("Tema de Cores…", color = Color(tokens.accent), fontSize = 11.sp) }
                                )
                                DropdownMenuItem(
                                    onClick = { topOverflowOpen = false; onOpenLayoutSwitcher() },
                                    text = { Text("Trocar Modo de Interface…", color = Color(tokens.text), fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                }
            }

            // Full-bleed paper canvas with floating left pill dock & right-edge Layers drawer
            Box(modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                canvasStage(Modifier.fillMaxSize().clipToBounds())

                if (neoState.chromeHidden) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(top = 6.dp)
                            .clickable { onUpdateNeo(neoState.copy(chromeHidden = false)) },
                        shape = RoundedCornerShape(16.dp),
                        color = Color(tokens.panel).copy(alpha = 0.85f)
                    ) {
                        Text("SHOW UI", color = Color(tokens.accent), fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
                    }
                } else {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = neoState.rulerMode != ClipNeoRulerMode.NONE,
                        enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.92f, animationSpec = tween(170)),
                        exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.92f, animationSpec = tween(130)),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp)
                            .zIndex(7f)
                    ) {
                        Surface(
                            modifier = Modifier
                                .clickable { onToggleRuler(ClipNeoRulerMode.NONE) }
                                .testTag("clip_neo_active_ruler_chip"),
                            shape = RoundedCornerShape(12.dp),
                            color = Color(tokens.panel).copy(alpha = 0.92f),
                            border = androidx.compose.foundation.BorderStroke(0.8.dp, Color(tokens.accent))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Default.Straighten, contentDescription = null, tint = Color(tokens.accent), modifier = Modifier.size(13.dp))
                                Text("Régua: ${neoState.rulerMode.labelPt}  ×", color = Color(tokens.text), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = neoState.stageSettingsOpen,
                        enter = fadeIn(tween(170)) + scaleIn(initialScale = 0.92f, animationSpec = tween(180)),
                        exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.92f, animationSpec = tween(130)),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 6.dp, end = 8.dp)
                            .zIndex(12f)
                    ) {
                        Surface(
                            modifier = Modifier
                                .width(214.dp)
                                .shadow(10.dp, RoundedCornerShape(12.dp))
                                .testTag("clip_neo_stage_settings"),
                            shape = RoundedCornerShape(12.dp),
                            color = Color(tokens.panel),
                            border = androidx.compose.foundation.BorderStroke(0.8.dp, Color(tokens.border))
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Ajustes do Palco", color = Color(tokens.text), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                    Text("×", color = Color(tokens.textDim), fontSize = 13.sp, modifier = Modifier.clickable { onUpdateNeo(neoState.copy(stageSettingsOpen = false)) })
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    listOf(6, 12, 15, 24).forEach { f ->
                                        val sel = project.fps == f
                                        Box(
                                            Modifier.weight(1f).clip(RoundedCornerShape(6.dp))
                                                .background(if (sel) Color(tokens.accent) else Color(tokens.panelAlt))
                                                .clickable { onChangeFps(f) }.padding(vertical = 3.dp),
                                            contentAlignment = Alignment.Center
                                        ) { Text("${f}", color = if (sel) tokens.accentFgColor else Color(tokens.text), fontSize = 8.5.sp, fontWeight = FontWeight.Bold) }
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Onion Antes: ${neoState.onionBefore}", color = Color(tokens.textDim), fontSize = 8.5.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("−", color = Color(tokens.accent), fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                                            val v = (neoState.onionBefore - 1).coerceAtLeast(0)
                                            onUpdateNeo(neoState.copy(onionBefore = v))
                                            onUpdateOnionSettings(v, neoState.onionAfter, neoState.onionAlpha)
                                        }.padding(horizontal = 5.dp))
                                        Text("+", color = Color(tokens.accent), fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                                            val v = (neoState.onionBefore + 1).coerceAtMost(5)
                                            onUpdateNeo(neoState.copy(onionBefore = v))
                                            onUpdateOnionSettings(v, neoState.onionAfter, neoState.onionAlpha)
                                        }.padding(horizontal = 5.dp))
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Onion Depois: ${neoState.onionAfter}", color = Color(tokens.textDim), fontSize = 8.5.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("−", color = Color(tokens.accent), fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                                            val v = (neoState.onionAfter - 1).coerceAtLeast(0)
                                            onUpdateNeo(neoState.copy(onionAfter = v))
                                            onUpdateOnionSettings(neoState.onionBefore, v, neoState.onionAlpha)
                                        }.padding(horizontal = 5.dp))
                                        Text("+", color = Color(tokens.accent), fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                                            val v = (neoState.onionAfter + 1).coerceAtMost(5)
                                            onUpdateNeo(neoState.copy(onionAfter = v))
                                            onUpdateOnionSettings(neoState.onionBefore, v, neoState.onionAlpha)
                                        }.padding(horizontal = 5.dp))
                                    }
                                }
                                Text("Opacidade Onion: ${(neoState.onionAlpha * 100).toInt()}%", color = Color(tokens.textDim), fontSize = 8.sp)
                                StudioThinSlider(
                                    value = neoState.onionAlpha.coerceIn(0.1f, 0.9f),
                                    onValueChange = {
                                        onUpdateNeo(neoState.copy(onionAlpha = it))
                                        onUpdateOnionSettings(neoState.onionBefore, neoState.onionAfter, it)
                                    },
                                    valueRange = 0.1f..0.9f,
                                    accentColor = Color(tokens.accent),
                                    trackColor = Color(tokens.bg),
                                    thumbColor = Color(tokens.text),
                                    barHeightDp = 3f
                                )
                                Box(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                                        .background(if (neoState.paperGridVisible) Color(tokens.accent).copy(0.22f) else Color(tokens.panelAlt))
                                        .border(0.5.dp, if (neoState.paperGridVisible) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(6.dp))
                                        .clickable {
                                            val next = !neoState.paperGridVisible
                                            onUpdateNeo(neoState.copy(paperGridVisible = next))
                                            onTogglePaperGrid(next)
                                        }
                                        .padding(vertical = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        if (neoState.paperGridVisible) "✓ Grade de Papel Ativa" else "Grade de Papel",
                                        color = if (neoState.paperGridVisible) Color(tokens.accent) else Color(tokens.text),
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                // Floating compact vertical pill dock on the left (matches reference image #3!)
                if (!neoState.chromeHidden) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 10.dp)
                            .zIndex(8f)
                            .shadow(8.dp, RoundedCornerShape(16.dp)),
                        shape = RoundedCornerShape(16.dp),
                        color = Color(tokens.panel).copy(alpha = 0.96f),
                        border = androidx.compose.foundation.BorderStroke(0.8.dp, Color(tokens.border))
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.DragHandle, contentDescription = null, tint = Color(tokens.textDim), modifier = Modifier.size(14.dp))
                            val pills = listOf(
                                Triple("brush", Icons.Default.Brush, ToolType.BRUSH),
                                Triple("eraser", Icons.Default.Gesture, ToolType.ERASER),
                                Triple("lasso", Icons.Default.SelectAll, ToolType.LASSO),
                                Triple("bucket", Icons.Default.FormatColorFill, ToolType.BUCKET),
                                Triple("text", Icons.Default.TextFields, ToolType.TEXT)
                            )
                            pills.forEach { (id, icon, tool) ->
                                val active = activeToolId.equals(id, ignoreCase = true) || selectedTool == tool
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(if (active) Color(tokens.accent) else Color.Transparent)
                                        .clickable { onSelectCanonicalTool(id, tool) }
                                        .testTag("clip_neo_tool_$id"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        icon,
                                        contentDescription = tool.labelPt,
                                        tint = if (active) tokens.accentFgColor else tokens.iconColor,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                            Box {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(if (neoState.rulerMode != ClipNeoRulerMode.NONE) Color(tokens.accent).copy(0.25f) else Color.Transparent)
                                        .clickable { rulerPopupOpen = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.MoreHoriz, contentDescription = "Régua e mais", tint = Color(tokens.text), modifier = Modifier.size(18.dp))
                                }
                                DropdownMenu(
                                    expanded = rulerPopupOpen,
                                    onDismissRequest = { rulerPopupOpen = false },
                                    modifier = Modifier.background(Color(tokens.panel)).border(0.8.dp, Color(tokens.border))
                                ) {
                                    ClipNeoRulerMode.entries.forEach { rm ->
                                        DropdownMenuItem(
                                            onClick = { rulerPopupOpen = false; onToggleRuler(rm) },
                                            text = { Text("Régua: ${rm.labelPt}", color = if (neoState.rulerMode == rm) Color(tokens.accent) else Color(tokens.text), fontSize = 11.sp) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Collapsible right-edge Layers drawer + handle chevron
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .zIndex(8f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier
                                .clickable { onUpdateNeo(neoState.copy(drawerExpanded = !neoState.drawerExpanded)) }
                                .testTag("clip_neo_drawer_toggle"),
                            shape = RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp),
                            color = Color(tokens.panel),
                            border = androidx.compose.foundation.BorderStroke(0.8.dp, Color(tokens.border))
                        ) {
                            Icon(
                                if (neoState.drawerExpanded) Icons.Default.ChevronRight else Icons.Default.ChevronLeft,
                                contentDescription = "Camadas",
                                tint = Color(tokens.text),
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp).size(16.dp)
                            )
                        }
                        AnimatedVisibility(
                            visible = neoState.drawerExpanded,
                            enter = fadeIn(tween(170)) + slideInHorizontally(tween(200)) { it / 2 },
                            exit = fadeOut(tween(130)) + slideOutHorizontally(tween(150)) { it / 2 }
                        ) {
                            Surface(
                                modifier = Modifier
                                    .width(196.dp)
                                    .padding(end = 6.dp)
                                    .shadow(8.dp, RoundedCornerShape(12.dp)),
                                shape = RoundedCornerShape(12.dp),
                                color = Color(tokens.panel),
                                border = androidx.compose.foundation.BorderStroke(0.8.dp, Color(tokens.border))
                            ) {
                                Column(
                                    modifier = Modifier.padding(bottom = 8.dp).verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (onDockAction != null) {
                                        StudioDockPanelHeader(
                                            title = "Layers (${layers.size})",
                                            panelId = "neo_layers_drawer",
                                            tokens = tokens,
                                            onCollapse = { onUpdateNeo(neoState.copy(drawerExpanded = false)) },
                                            onMoveRegion = { pid, reg -> onDockAction("MOVE_REGION", pid, reg, 0f, 0f) },
                                            onHeaderDragStart = onHeaderDragStart,
                                            onHeaderDragMove = onHeaderDragMove,
                                            onHeaderDragEnd = onHeaderDragEnd,
                                            onHeaderDragCancel = onHeaderDragCancel
                                        )
                                    }
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("Camadas (${layers.size})", color = Color(tokens.text), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        Box(
                                            Modifier.clip(RoundedCornerShape(6.dp)).background(Color(tokens.accent)).clickable(onClick = onAddLayer).padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) { Text("+ Nova", color = tokens.accentFgColor, fontSize = 9.sp, fontWeight = FontWeight.Bold) }
                                    }
                                    layers.forEachIndexed { idx, layer ->
                                        val sel = idx == activeLayerIndex
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (sel) tokens.timelineSelectionColor else Color(tokens.panelAlt))
                                                .border(if (sel) 1.dp else 0.4.dp, if (sel) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(8.dp))
                                                .clickable { onSelectLayer(idx) }
                                                .padding(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Icon(
                                                    if (layer.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                                    contentDescription = "Visibilidade",
                                                    tint = if (layer.isVisible) Color(tokens.text) else Color(tokens.textDim),
                                                    modifier = Modifier.size(14.dp).clickable { onToggleLayerVis(idx) }
                                                )
                                                Text(layer.name, color = Color(tokens.text), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                                Icon(Icons.Default.ContentCopy, contentDescription = "Duplicar", tint = Color(tokens.textDim), modifier = Modifier.size(12.dp).clickable { onDuplicateLayer(idx) })
                                                Icon(
                                                    if (layer.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                                    contentDescription = "Travar",
                                                    tint = if (layer.isLocked) tokens.warningColor else Color(tokens.textDim),
                                                    modifier = Modifier.size(12.dp).clickable { onToggleLayerLock(idx) }
                                                )
                                            }
                                            if (sel) {
                                                val blends = listOf("Normal", "Multiply", "Screen", "Overlay")
                                                val curBlend = neoState.layerBlendLabels[idx] ?: "Normal"
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Box(
                                                        Modifier
                                                            .clip(RoundedCornerShape(4.dp))
                                                            .background(Color(tokens.panel))
                                                            .border(0.4.dp, Color(tokens.border), RoundedCornerShape(4.dp))
                                                            .clickable {
                                                                val next = blends[(blends.indexOf(curBlend) + 1) % blends.size]
                                                                onUpdateNeo(neoState.copy(layerBlendLabels = neoState.layerBlendLabels + (idx to next)))
                                                                onChangeLayerBlend(idx, next)
                                                            }
                                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                                    ) { Text(curBlend, color = Color(tokens.accent), fontSize = 8.sp, fontWeight = FontWeight.Bold) }
                                                    Spacer(Modifier.weight(1f))
                                                    Text("↑", color = Color(tokens.text), fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                                        modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { onMoveLayerUp(idx) }.padding(horizontal = 5.dp, vertical = 1.dp))
                                                    Text("↓", color = Color(tokens.text), fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                                        modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { onMoveLayerDown(idx) }.padding(horizontal = 5.dp, vertical = 1.dp))
                                                }
                                                StudioThinSlider(
                                                    value = layer.opacity.coerceIn(0.05f, 1f),
                                                    onValueChange = { onChangeLayerOpacity(idx, it) },
                                                    valueRange = 0.05f..1f,
                                                    accentColor = Color(tokens.accent),
                                                    trackColor = Color(tokens.bg),
                                                    thumbColor = Color(tokens.text),
                                                    barHeightDp = 3f
                                                )
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        ClipNeoBgMode.entries.forEach { bgm ->
                                            val sel = neoState.bgMode == bgm
                                            Box(
                                                Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(5.dp))
                                                    .background(if (sel) Color(tokens.accent) else Color(tokens.panelAlt))
                                                    .clickable {
                                                        onUpdateNeo(neoState.copy(bgMode = bgm))
                                                        onUpdateBgMode(bgm)
                                                    }
                                                    .padding(vertical = 3.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    when (bgm) {
                                                        ClipNeoBgMode.SOLID -> "Cor"
                                                        ClipNeoBgMode.PAPER -> "Papel"
                                                        ClipNeoBgMode.IMAGE -> "Img"
                                                    },
                                                    color = if (sel) tokens.accentFgColor else Color(tokens.textDim),
                                                    fontSize = 8.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                    if (neoState.bgMode == ClipNeoBgMode.SOLID) {
                                        val bgSwatches = listOf(0xFFFFFFFFL, 0xFFF7F0E2L, 0xFF23262BL, 0xFF1A3A5CL, 0xFF00B140L)
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            bgSwatches.forEach { bgc ->
                                                Box(
                                                    Modifier
                                                        .weight(1f)
                                                        .height(16.dp)
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(Color(bgc))
                                                        .border(if (neoState.bgColorArgb == bgc) 1.5.dp else 0.6.dp, if (neoState.bgColorArgb == bgc) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(4.dp))
                                                        .clickable {
                                                            onUpdateNeo(neoState.copy(bgColorArgb = bgc))
                                                            onUpdateBgColor(bgc)
                                                        }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Frames Viewer bar (exact reference image #3!)
            if (!neoState.chromeHidden) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(66.dp)
                        .zIndex(3f)
                        .background(Color(tokens.header))
                        .border(0.5.dp, Color(tokens.border))
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NeoBottomAction(Icons.Default.VolumeUp, "AUDIO", true, tokens, onOpenAudio)
                    NeoBottomAction(Icons.AutoMirrored.Filled.Undo, "UNDO", canUndo, tokens, onUndo)
                    NeoBottomAction(Icons.AutoMirrored.Filled.Redo, "REDO", canRedo, tokens, onRedo)
                    NeoBottomAction(Icons.Default.ContentCopy, "COPY", true, tokens, onCopyFrame)
                    NeoBottomAction(Icons.Default.ContentPaste, "PASTE", true, tokens, onPasteFrame)

                    LazyRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        itemsIndexed(project.frames) { idx, frame ->
                            val sel = idx == currentFrameIndex
                            Box(
                                modifier = Modifier
                                    .width(66.dp)
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(if (sel) 2.5.dp else 1.dp, if (sel) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(8.dp))
                                    .clickable { onSelectFrame(idx) }
                                    .testTag("clip_neo_frame_$idx")
                            ) {
                                FrameMiniThumbnail(
                                    frame = frame,
                                    projectWidth = project.resolution.width,
                                    projectHeight = project.resolution.height,
                                    paperColor = Color(neoState.bgColorArgb),
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(2.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (sel) Color(tokens.accent) else Color(tokens.header).copy(alpha = 0.88f))
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                ) {
                                    Text("${idx + 1}", color = if (sel) tokens.accentFgColor else Color(tokens.text), fontSize = 8.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .width(50.dp)
                                        .height(46.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(tokens.panelAlt))
                                        .border(1.dp, Color(tokens.border), RoundedCornerShape(8.dp))
                                        .clickable(onClick = onAddFrame)
                                        .testTag("clip_neo_add_frame_btn"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "Adicionar quadro", tint = Color(tokens.text), modifier = Modifier.size(20.dp))
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Box(
                                        Modifier.clip(RoundedCornerShape(5.dp)).background(Color(tokens.panelAlt))
                                            .border(0.6.dp, Color(tokens.border), RoundedCornerShape(5.dp))
                                            .clickable(onClick = onDuplicateFrame)
                                            .padding(horizontal = 5.dp, vertical = 3.dp)
                                            .testTag("clip_neo_dup_frame_btn")
                                    ) { Text("Dup", color = Color(tokens.accent), fontSize = 7.sp, fontWeight = FontWeight.Bold) }
                                    Box(
                                        Modifier.clip(RoundedCornerShape(5.dp)).background(Color(tokens.panelAlt))
                                            .border(0.6.dp, Color(tokens.border), RoundedCornerShape(5.dp))
                                            .clickable(enabled = project.frames.size > 1, onClick = onDeleteFrame)
                                            .padding(horizontal = 5.dp, vertical = 3.dp)
                                            .testTag("clip_neo_del_frame_btn")
                                    ) { Text("Del", color = if (project.frames.size > 1) tokens.dangerColor else Color(tokens.textDim).copy(0.4f), fontSize = 7.sp, fontWeight = FontWeight.Bold) }
                                }
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = "Anterior", tint = Color(tokens.text), modifier = Modifier.size(18.dp).clickable(onClick = onPrevFrame))
                        Icon(
                            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play",
                            tint = Color(tokens.accent),
                            modifier = Modifier.size(24.dp).clickable(onClick = onTogglePlay)
                        )
                        Icon(Icons.Default.SkipNext, contentDescription = "Próximo", tint = Color(tokens.text), modifier = Modifier.size(18.dp).clickable(onClick = onNextFrame))
                    }

                    NeoBottomAction(Icons.Default.DashboardCustomize, "GRID", true, tokens) {
                        onUpdateNeo(neoState.copy(framesViewerOpen = true))
                    }
                    NeoBottomAction(Icons.Default.Layers, "${layers.size}", true, tokens) {
                        onUpdateNeo(neoState.copy(drawerExpanded = !neoState.drawerExpanded))
                    }
                }
                // Synchronized compact Audio Track strip right below Frames Viewer
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                        .zIndex(3f)
                        .background(Color(tokens.panel))
                        .border(0.4.dp, Color(tokens.border))
                        .clickable(onClick = onOpenAudio)
                        .padding(horizontal = 8.dp)
                        .testTag("clip_neo_audio_strip"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.VolumeUp, contentDescription = "Faixas de Áudio", tint = Color(tokens.accent), modifier = Modifier.size(12.dp))
                    Text(
                        if (audioTrackCount > 0) "Áudio sincronizado • $audioTrackCount faixa(s)" else "Toque para adicionar faixa de áudio",
                        color = if (audioTrackCount > 0) Color(tokens.text) else Color(tokens.textDim),
                        fontSize = 8.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text("+ Faixa", color = Color(tokens.accent), fontSize = 7.8.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Full Frames Viewer grid modal (duplicate, copy, paste, reorder left/right, delete, +)
        if (neoState.framesViewerOpen) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { onUpdateNeo(neoState.copy(framesViewerOpen = false)) },
                containerColor = Color(tokens.panel),
                title = {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Visualizador de Quadros (${project.frames.size})", color = Color(tokens.text), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Box(
                            Modifier.clip(RoundedCornerShape(6.dp)).background(Color(tokens.accent))
                                .clickable(onClick = onAddFrame).padding(horizontal = 8.dp, vertical = 3.dp)
                        ) { Text("+ Quadro", color = tokens.accentFgColor, fontSize = 8.5.sp, fontWeight = FontWeight.Bold) }
                    }
                },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        project.frames.chunked(3).forEachIndexed { rIdx, rowFrames ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                rowFrames.forEachIndexed { cIdx, frame ->
                                    val idx = rIdx * 3 + cIdx
                                    val sel = idx == currentFrameIndex
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (sel) tokens.timelineSelectionColor else Color(tokens.panelAlt))
                                            .border(if (sel) 1.5.dp else 0.5.dp, if (sel) Color(tokens.accent) else Color(tokens.border), RoundedCornerShape(6.dp))
                                            .clickable { onSelectFrame(idx) }
                                            .padding(4.dp)
                                            .testTag("clip_neo_fv_frame_$idx"),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Box(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(4.dp))) {
                                            FrameMiniThumbnail(
                                                frame = frame,
                                                projectWidth = project.resolution.width,
                                                projectHeight = project.resolution.height,
                                                paperColor = Color(neoState.bgColorArgb),
                                                modifier = Modifier.fillMaxSize()
                                            )
                                            Box(
                                                Modifier.align(Alignment.TopEnd).padding(2.dp).clip(RoundedCornerShape(3.dp))
                                                    .background(if (sel) Color(tokens.accent) else Color(tokens.header).copy(0.85f))
                                                    .padding(horizontal = 3.dp, vertical = 1.dp)
                                            ) {
                                                Text("${idx + 1}", color = if (sel) tokens.accentFgColor else Color(tokens.text), fontSize = 7.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("◀", color = if (idx > 0) Color(tokens.text) else Color(tokens.textDim).copy(0.3f), fontSize = 9.sp,
                                                modifier = Modifier.clickable(enabled = idx > 0) { onMoveFrame(idx, idx - 1) }.padding(horizontal = 3.dp))
                                            Text("CP", color = if (neoState.copiedFrameIndex == idx) Color(tokens.accent) else Color(tokens.textDim), fontSize = 7.sp, fontWeight = FontWeight.Bold,
                                                modifier = Modifier.clickable { onUpdateNeo(neoState.copy(copiedFrameIndex = idx)) }.padding(horizontal = 2.dp))
                                            Text("PST", color = if (neoState.copiedFrameIndex != null) Color(tokens.accent) else Color(tokens.textDim).copy(0.3f), fontSize = 7.sp, fontWeight = FontWeight.Bold,
                                                modifier = Modifier.clickable(enabled = neoState.copiedFrameIndex != null) {
                                                    val src = neoState.copiedFrameIndex ?: return@clickable
                                                    onSelectFrame(idx)
                                                    onCopyAndPasteFrameFrom(src)
                                                }.padding(horizontal = 2.dp))
                                            Text("▶", color = if (idx < project.frames.lastIndex) Color(tokens.text) else Color(tokens.textDim).copy(0.3f), fontSize = 9.sp,
                                                modifier = Modifier.clickable(enabled = idx < project.frames.lastIndex) { onMoveFrame(idx, idx + 1) }.padding(horizontal = 3.dp))
                                        }
                                    }
                                }
                                repeat(3 - rowFrames.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).background(Color(tokens.panelAlt))
                                    .border(0.5.dp, Color(tokens.border), RoundedCornerShape(6.dp))
                                    .clickable(onClick = onDuplicateFrame).padding(vertical = 5.dp),
                                contentAlignment = Alignment.Center
                            ) { Text("Duplicar Atual", color = Color(tokens.accent), fontSize = 8.5.sp, fontWeight = FontWeight.Bold) }
                            Box(
                                Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).background(Color(tokens.panelAlt))
                                    .border(0.5.dp, Color(tokens.border), RoundedCornerShape(6.dp))
                                    .clickable(enabled = project.frames.size > 1, onClick = onDeleteFrame).padding(vertical = 5.dp),
                                contentAlignment = Alignment.Center
                            ) { Text("Excluir Atual", color = if (project.frames.size > 1) tokens.dangerColor else Color(tokens.textDim).copy(0.4f), fontSize = 8.5.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(
                        onClick = { onUpdateNeo(neoState.copy(framesViewerOpen = false)) }
                    ) { Text("Fechar", color = Color(tokens.accent)) }
                }
            )
        }
    }
}

@Composable
private fun NeoBottomAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    tokens: RustThemeTokens,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Icon(icon, contentDescription = label, tint = if (enabled) Color(tokens.text) else Color(tokens.textDim).copy(0.4f), modifier = Modifier.size(15.dp))
        Text(label, color = if (enabled) Color(tokens.textDim) else Color(tokens.textDim).copy(0.4f), fontSize = 6.5.sp, fontWeight = FontWeight.Bold)
    }
}
