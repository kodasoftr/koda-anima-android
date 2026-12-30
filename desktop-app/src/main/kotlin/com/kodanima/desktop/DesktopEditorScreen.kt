package com.kodanima.desktop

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatPaint
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

private fun toolIcon(tool: ToolType): ImageVector = when (tool) {
    ToolType.PEN -> Icons.Default.Edit
    ToolType.BEZIER_PEN -> Icons.Default.Gesture
    ToolType.ERASER -> Icons.Default.Brush
    ToolType.BUCKET -> Icons.Default.FormatPaint
    ToolType.MAGIC_WAND -> Icons.Default.AutoFixHigh
    ToolType.SELECTION_ARROW -> Icons.Default.NearMe
    ToolType.LASSO -> Icons.Default.Category
    ToolType.EYEDROPPER -> Icons.Default.Colorize
    ToolType.TEXT -> Icons.Default.TextFields
    ToolType.RIG_BONES -> Icons.Default.Hub
    ToolType.LINE -> Icons.Default.HorizontalRule
    ToolType.RECTANGLE -> Icons.Default.CropSquare
    ToolType.CIRCLE -> Icons.Default.Circle
}

/**
 * 1:1 Android Mobile `Kodanima Mod` Editor (matching screenshots `image_5e52cb6c.png` & `image_79dfdd41.png`)
 * plus authentic `Tony Mode`, `Clip Mode EX`, `Clip Neo`, and `Flax Neo` workspace modes!
 */
@Composable
fun DesktopEditorScreen(
    project: AnimationProject,
    prefs: DesktopPreferences,
    palette: ResolvedPalette,
    coop: DesktopCoopNetwork,
    onSave: () -> Unit,
    onNavigate: (AppScreen) -> Unit,
    onPrefsChanged: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val brushes = remember { BrushPreset.defaults() }

    var workspaceMode by remember {
        mutableStateOf(WorkspaceMode.entries.firstOrNull { it.name == prefs.workspaceMode } ?: WorkspaceMode.KODANIMA_MOD)
    }
    var timelineLayout by remember {
        mutableStateOf(TimelineLayoutMode.entries.firstOrNull { it.name == prefs.timelineLayout } ?: TimelineLayoutMode.HERITAGE_PROFISSIONAL)
    }
    var activeFrame by remember { mutableIntStateOf(0) }
    var activeLayer by remember { mutableIntStateOf(0) }
    var activeTool by remember { mutableStateOf(ToolType.PEN) }
    var activeBrushIdx by remember { mutableIntStateOf(0) }
    var activeColorArgb by remember { mutableIntStateOf(0xFF111111.toInt()) }
    var brushSize by remember { mutableFloatStateOf(prefs.brushSize) }
    var eraserSize by remember { mutableFloatStateOf(prefs.eraserSize) }
    var opacity by remember { mutableFloatStateOf(1f) }
    var onionSkin by remember { mutableStateOf(prefs.onionSkin) }
    var mirrorX by remember { mutableStateOf(prefs.mirrorX) }
    var showRulers by remember { mutableStateOf(prefs.showRulers) }
    var eraseOutsideLasso by remember { mutableStateOf(false) }
    var timelineHeightDp by remember { mutableFloatStateOf(prefs.timelineHeightDp) }
    var frameWidthDp by remember { mutableFloatStateOf(prefs.timelineFrameWidthDp) }
    var isPlaying by remember { mutableStateOf(false) }
    var loopPlayback by remember { mutableStateOf(true) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var spaceHeld by remember { mutableStateOf(false) }
    var zenMode by remember { mutableStateOf(false) }
    var canvasTick by remember { mutableIntStateOf(0) }

    // Floating overlays state
    var extraMenuOpen by remember { mutableStateOf(false) }
    var colorPickerOpen by remember { mutableStateOf(false) }
    var layersOpen by remember { mutableStateOf(false) }
    var quickPaletteOpen by remember { mutableStateOf(false) }
    var modeMenuOpen by remember { mutableStateOf(false) }
    var exportDialogOpen by remember { mutableStateOf(false) }
    var pendingTextPos by remember { mutableStateOf<Offset?>(null) }
    var toast by remember { mutableStateOf("") }

    // Video export state
    var exportSettings by remember { mutableStateOf(VideoExportSettings()) }
    var exportProgress by remember { mutableStateOf(VideoExportProgress()) }
    var exportStatus by remember { mutableStateOf("") }
    var ffmpegProbe by remember { mutableStateOf(VideoExporterDesktop.probeFfmpeg()) }
    val exportCancel = remember { AtomicBoolean(false) }

    val undoStack = remember { mutableStateListOf<UndoEntry>() }
    val redoStack = remember { mutableStateListOf<UndoEntry>() }

    fun notify(msg: String) {
        toast = msg
    }

    LaunchedEffect(toast) {
        if (toast.isNotBlank()) {
            delay(2600)
            toast = ""
        }
    }

    LaunchedEffect(isPlaying, project.fps, project.frames.size) {
        if (isPlaying && project.frames.size > 1) {
            val ms = (1000L / project.fps.coerceIn(1, 60))
            while (isPlaying) {
                delay(ms)
                if (activeFrame + 1 < project.frames.size) {
                    activeFrame++
                } else if (loopPlayback) {
                    activeFrame = 0
                } else {
                    isPlaying = false
                }
            }
        }
    }

    fun applyUndo() {
        val entry = undoStack.removeLastOrNull() ?: return
        when (entry) {
            is UndoEntry.AddStrokes -> {
                project.frames.getOrNull(entry.frameIdx)?.layers?.getOrNull(entry.layerIdx)?.strokes?.let { list ->
                    val ids = entry.strokes.map { it.id }.toSet()
                    list.removeAll { it.id in ids }
                    ids.forEach { coop.sendUndo(it) }
                }
            }
            is UndoEntry.ReplaceLayer -> {
                project.frames.getOrNull(entry.frameIdx)?.layers?.getOrNull(entry.layerIdx)?.let { l ->
                    l.strokes.clear()
                    l.strokes.addAll(entry.before.map { it.deepCopy() })
                }
            }
            is UndoEntry.ReplaceFrame -> {
                project.frames.getOrNull(entry.frameIdx)?.let { f ->
                    f.layers.clear()
                    f.layers.addAll(entry.before.map { it.deepCopy() })
                }
            }
            is UndoEntry.SetBackground -> project.backgroundArgb = entry.before
        }
        redoStack.add(entry)
        canvasTick++
    }

    fun applyRedo() {
        val entry = redoStack.removeLastOrNull() ?: return
        when (entry) {
            is UndoEntry.AddStrokes -> {
                project.frames.getOrNull(entry.frameIdx)?.layers?.getOrNull(entry.layerIdx)?.strokes?.addAll(entry.strokes.map { it.deepCopy() })
            }
            is UndoEntry.ReplaceLayer -> {
                project.frames.getOrNull(entry.frameIdx)?.layers?.getOrNull(entry.layerIdx)?.let { l ->
                    l.strokes.clear()
                    l.strokes.addAll(entry.after.map { it.deepCopy() })
                }
            }
            is UndoEntry.ReplaceFrame -> {
                project.frames.getOrNull(entry.frameIdx)?.let { f ->
                    f.layers.clear()
                    f.layers.addAll(entry.after.map { it.deepCopy() })
                }
            }
            is UndoEntry.SetBackground -> project.backgroundArgb = entry.after
        }
        undoStack.add(entry)
        canvasTick++
    }

    fun addFrame(duplicate: Boolean = false) {
        val pos = (activeFrame + 1).coerceIn(0, project.frames.size)
        val nf = if (duplicate && project.frames.isNotEmpty()) {
            project.frames[activeFrame].deepCopy().copy(id = java.util.UUID.randomUUID().toString(), label = "${project.frames.size + 1}")
        } else {
            AnimationFrame(label = "${project.frames.size + 1}")
        }
        project.frames.add(pos, nf)
        activeFrame = pos
        coop.sendAddFrame(pos)
        canvasTick++
    }

    fun deleteFrame() {
        if (project.frames.size <= 1) return
        project.frames.removeAt(activeFrame)
        if (activeFrame >= project.frames.size) activeFrame = project.frames.lastIndex
        canvasTick++
    }

    fun addLayer() {
        val f = project.frames.getOrNull(activeFrame) ?: return
        f.layers.add(Layer(name = "Camada ${f.layers.size + 1}"))
        activeLayer = f.layers.lastIndex
        canvasTick++
    }

    fun duplicateLayer(idx: Int) {
        val f = project.frames.getOrNull(activeFrame) ?: return
        val src = f.layers.getOrNull(idx) ?: return
        f.layers.add(idx + 1, src.deepCopy().copy(id = java.util.UUID.randomUUID().toString(), name = "${src.name} (Cópia)"))
        activeLayer = idx + 1
        canvasTick++
    }

    fun deleteLayer(idx: Int) {
        val f = project.frames.getOrNull(activeFrame) ?: return
        if (f.layers.size <= 1 || idx !in f.layers.indices) return
        f.layers.removeAt(idx)
        if (activeLayer >= f.layers.size) activeLayer = f.layers.lastIndex
        canvasTick++
    }

    val isKodanimaMod = workspaceMode == WorkspaceMode.KODANIMA_MOD
    val isFlax = workspaceMode == WorkspaceMode.FLAX_NEO
    val isClip = workspaceMode == WorkspaceMode.CLIP_MODE
    val isTony = workspaceMode == WorkspaceMode.TONY_MODE

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .onPreviewKeyEvent { evt ->
                if (evt.key == Key.Spacebar) {
                    spaceHeld = evt.type == KeyEventType.KeyDown
                }
                if (evt.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    evt.isCtrlPressed && evt.isShiftPressed && evt.key == Key.Z -> { applyRedo(); true }
                    evt.isCtrlPressed && evt.key == Key.Z -> { applyUndo(); true }
                    evt.isCtrlPressed && evt.key == Key.Y -> { applyRedo(); true }
                    evt.isCtrlPressed && evt.key == Key.S -> { onSave(); notify("Projeto salvo!"); true }
                    evt.key == Key.Tab -> { zenMode = !zenMode; true }
                    evt.key == Key.Q -> { quickPaletteOpen = !quickPaletteOpen; true }
                    evt.key == Key.P -> { activeTool = ToolType.PEN; true }
                    evt.key == Key.C -> { activeTool = ToolType.BEZIER_PEN; true }
                    evt.key == Key.E -> { activeTool = ToolType.ERASER; true }
                    evt.key == Key.G -> { activeTool = ToolType.BUCKET; true }
                    evt.key == Key.W -> { activeTool = ToolType.MAGIC_WAND; true }
                    evt.key == Key.V -> { activeTool = ToolType.SELECTION_ARROW; true }
                    evt.key == Key.L -> { activeTool = ToolType.LASSO; true }
                    evt.key == Key.I -> { activeTool = ToolType.EYEDROPPER; true }
                    evt.key == Key.T -> { activeTool = ToolType.TEXT; true }
                    evt.key == Key.K -> { activeTool = ToolType.RIG_BONES; true }
                    evt.key == Key.U -> { activeTool = ToolType.LINE; true }
                    evt.key == Key.R -> { activeTool = ToolType.RECTANGLE; true }
                    evt.key == Key.O -> { activeTool = ToolType.CIRCLE; true }
                    evt.key == Key.Zero -> { zoom = 1f; pan = Offset.Zero; true }
                    evt.key == Key.F5 -> { project.frames.getOrNull(activeFrame)?.let { it.holdCount = (it.holdCount + 1).coerceAtMost(60); canvasTick++ }; true }
                    evt.key == Key.F6 -> { addFrame(duplicate = true); true }
                    evt.key == Key.F7 -> { addFrame(duplicate = false); true }
                    evt.key == Key.F12 -> { exportDialogOpen = true; true }
                    evt.key == Key.LeftBracket -> {
                        if (activeTool == ToolType.ERASER) eraserSize = (eraserSize - 2f).coerceAtLeast(2f)
                        else brushSize = (brushSize - 1.5f).coerceAtLeast(1f)
                        true
                    }
                    evt.key == Key.RightBracket -> {
                        if (activeTool == ToolType.ERASER) eraserSize = (eraserSize + 2f).coerceAtMost(160f)
                        else brushSize = (brushSize + 1.5f).coerceAtMost(140f)
                        true
                    }
                    else -> false
                }
            }
    ) {
        // 1) MAIN LAYOUT: Full-bleed open canvas for Kodanima Mod; docked panels for Clip / Tony / Flax!
        Column(modifier = Modifier.fillMaxSize()) {
            // Non-KodanimaMod workspaces get a clean single slim header bar
            if (!isKodanimaMod && !zenMode) {
                Surface(color = palette.panel, border = androidx.compose.foundation.BorderStroke(1.dp, palette.border), modifier = Modifier.fillMaxWidth().height(38.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Home", tint = palette.text, modifier = Modifier.size(20.dp).clickable { onSave(); onNavigate(AppScreen.HOME) })
                        Text(project.name, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = palette.text)
                        Box {
                            Text(
                                "${workspaceMode.labelPt} ▾",
                                fontSize = 11.5.sp,
                                color = palette.accent,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(palette.panelAlt).clickable { modeMenuOpen = true }.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                            DropdownMenu(expanded = modeMenuOpen, onDismissRequest = { modeMenuOpen = false }) {
                                WorkspaceMode.entries.forEach { m ->
                                    DropdownMenuItem(text = { Text("${m.labelPt} — ${m.subtitlePt}", fontSize = 11.5.sp) }, onClick = {
                                        workspaceMode = m; prefs.workspaceMode = m.name; onPrefsChanged(); modeMenuOpen = false
                                    })
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Icon(Icons.AutoMirrored.Filled.Undo, "Desfazer", tint = palette.text, modifier = Modifier.size(18.dp).clickable { applyUndo() })
                        Icon(Icons.AutoMirrored.Filled.Redo, "Refazer", tint = palette.text, modifier = Modifier.size(18.dp).clickable { applyRedo() })
                        Icon(Icons.Default.Save, "Salvar", tint = palette.text, modifier = Modifier.size(18.dp).clickable { onSave(); notify("Projeto salvo!") })
                        Icon(Icons.Default.Movie, "Exportar Vídeo", tint = palette.secondary, modifier = Modifier.size(18.dp).clickable { exportDialogOpen = true })
                        Icon(Icons.Default.Wifi, "LAN", tint = if (coop.isConnected) Color(0xFF00E676) else palette.text, modifier = Modifier.size(18.dp).clickable { onNavigate(AppScreen.NETWORK_STUDIO) })
                        Icon(Icons.Default.Settings, "Configurações", tint = palette.text, modifier = Modifier.size(18.dp).clickable { onNavigate(AppScreen.SETTINGS) })
                    }
                }
            }

            // Middle workspace row
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (isClip && !zenMode) {
                    // Clip Mode EX Left Sub-Tool & Color Dock
                    Surface(color = palette.panel, border = androidx.compose.foundation.BorderStroke(1.dp, palette.border), modifier = Modifier.width(196.dp).fillMaxHeight()) {
                        Column(modifier = Modifier.padding(10.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Sub Tool", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                            brushes.forEachIndexed { idx, b ->
                                val sel = idx == activeBrushIdx
                                Row(
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                                        .background(if (sel) palette.accent.copy(alpha = 0.25f) else palette.panelAlt)
                                        .clickable {
                                            activeBrushIdx = idx
                                            if (b.category == "Eraser") { activeTool = ToolType.ERASER; eraserSize = b.defaultSize }
                                            else { brushSize = b.defaultSize; activeTool = ToolType.PEN }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                ) {
                                    Text("${b.name} • ${b.defaultSize.roundToInt()}px", fontSize = 11.sp, color = palette.text)
                                }
                            }
                            HorizontalDivider(color = palette.border)
                            Text("Tamanho: ${(if (activeTool == ToolType.ERASER) eraserSize else brushSize).roundToInt()}px", fontSize = 11.sp, color = palette.text)
                            Slider(
                                value = if (activeTool == ToolType.ERASER) eraserSize else brushSize,
                                onValueChange = { if (activeTool == ToolType.ERASER) eraserSize = it else brushSize = it },
                                valueRange = 1f..140f
                            )
                            Text("Opacidade: ${(opacity * 100).roundToInt()}%", fontSize = 11.sp, color = palette.text)
                            Slider(value = opacity, onValueChange = { opacity = it }, valueRange = 0.05f..1f)
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { colorPickerOpen = true }) {
                                Box(Modifier.size(26.dp).clip(CircleShape).background(Color(activeColorArgb)).border(1.5.dp, palette.text, CircleShape))
                                Spacer(Modifier.width(8.dp))
                                Text("Abrir Roda HSV", fontSize = 11.sp, color = palette.text)
                            }
                        }
                    }
                }

                // Force recomposition cleanly when strokes change outside Compose state
                val _tick = canvasTick
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    StudioCanvas(
                        project = project,
                        frameIndex = activeFrame,
                        activeLayerIndex = activeLayer,
                        activeTool = activeTool,
                        activeColorArgb = activeColorArgb,
                        brushSize = brushSize,
                        eraserSize = eraserSize,
                        opacity = opacity,
                        onionSkin = onionSkin,
                        mirrorX = mirrorX,
                        showRulers = showRulers,
                        eraseOutsideLasso = eraseOutsideLasso,
                        spaceHeld = spaceHeld,
                        zoom = zoom,
                        pan = pan,
                        palette = palette,
                        onZoomPanChange = { z, p -> zoom = z; pan = p },
                        onPickColor = { activeColorArgb = it },
                        onBucketFill = { col ->
                            val before = project.backgroundArgb
                            if (before != col) {
                                project.backgroundArgb = col
                                undoStack.add(UndoEntry.SetBackground(before, col))
                                redoStack.clear()
                                canvasTick++
                                notify("Fundo preenchido!")
                            }
                        },
                        onRequestText = { cPos, _ -> pendingTextPos = cPos },
                        onCommitEntry = { entry, committedStrokes ->
                            undoStack.add(entry)
                            if (undoStack.size > 64) undoStack.removeAt(0)
                            redoStack.clear()
                            committedStrokes?.forEach { ds -> coop.sendStroke(activeFrame, activeLayer, ds) }
                            canvasTick++
                        },
                        onRightClick = { extraMenuOpen = true },
                        onNotify = { notify(it) }
                    )

                    // === KODANIMA MOD: 1:1 MOBILE FLOATING PILLS (ZERO UGLY MENU BARS!) ===
                    if (isKodanimaMod && !zenMode) {
                        // Top Floating Brush Pill Bar (matching `image_5e52cb6c.png` / `image_79dfdd41.png`)
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 10.dp)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = palette.panel.copy(alpha = 0.92f),
                                shape = RoundedCornerShape(18.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, palette.accent.copy(alpha = 0.55f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar", tint = palette.text, modifier = Modifier.size(16.dp).clickable { onSave(); onNavigate(AppScreen.HOME) })
                                    Text(
                                        "${brushes[activeBrushIdx].name} • ${brushSize.roundToInt()}px",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.text,
                                        modifier = Modifier.clickable {
                                            activeBrushIdx = (activeBrushIdx + 1) % brushes.size
                                            val b = brushes[activeBrushIdx]
                                            if (b.category == "Eraser") { activeTool = ToolType.ERASER; eraserSize = b.defaultSize }
                                            else { activeTool = ToolType.PEN; brushSize = b.defaultSize }
                                        }
                                    )
                                    Box {
                                        Text(
                                            workspaceMode.labelPt,
                                            fontSize = 10.sp,
                                            color = palette.accent,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.clickable { modeMenuOpen = true }
                                        )
                                        DropdownMenu(expanded = modeMenuOpen, onDismissRequest = { modeMenuOpen = false }) {
                                            WorkspaceMode.entries.forEach { m ->
                                                DropdownMenuItem(text = { Text("${m.labelPt} — ${m.subtitlePt}", fontSize = 11.5.sp) }, onClick = {
                                                    workspaceMode = m; prefs.workspaceMode = m.name; onPrefsChanged(); modeMenuOpen = false
                                                })
                                            }
                                        }
                                    }
                                    Icon(Icons.Default.Movie, "Exportar Vídeo", tint = palette.secondary, modifier = Modifier.size(16.dp).clickable { exportDialogOpen = true })
                                    Icon(Icons.Default.Save, "Salvar", tint = palette.text, modifier = Modifier.size(15.dp).clickable { onSave(); notify("Salvo!") })
                                }
                            }
                        }

                        // Floating Left Vertical Rounded Toolbar Pill (EXACT order from Android screenshots!)
                        Surface(
                            color = palette.panel.copy(alpha = 0.94f),
                            shape = RoundedCornerShape(18.dp),
                            border = androidx.compose.foundation.BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 10.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp).verticalScroll(rememberScrollState()),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                // Top Color Circle Dot (matching `image_79dfdd41.png`)
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(Color(activeColorArgb))
                                        .border(1.8.dp, palette.secondary, CircleShape)
                                        .clickable { colorPickerOpen = true }
                                )
                                // Tiny numeric `px` pill (click to cycle, or `[` / `]`)
                                val sz = if (activeTool == ToolType.ERASER) eraserSize else brushSize
                                Text(
                                    "${sz.roundToInt()}px",
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (activeTool == ToolType.ERASER) palette.danger else palette.accent,
                                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable {
                                        if (activeTool == ToolType.ERASER) eraserSize = if (eraserSize >= 48f) 8f else eraserSize + 8f
                                        else brushSize = if (brushSize >= 28f) 3f else brushSize + 4f
                                    }.padding(horizontal = 3.dp, vertical = 1.dp)
                                )
                                listOf(
                                    ToolType.PEN,
                                    ToolType.BEZIER_PEN,
                                    ToolType.ERASER,
                                    ToolType.BUCKET,
                                    ToolType.MAGIC_WAND,
                                    ToolType.SELECTION_ARROW,
                                    ToolType.LASSO,
                                    ToolType.EYEDROPPER,
                                    ToolType.TEXT,
                                    ToolType.RIG_BONES
                                ).forEach { t ->
                                    val sel = activeTool == t
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (sel) palette.accent.copy(alpha = 0.34f) else Color.Transparent)
                                            .border(if (sel) 1.dp else 0.dp, if (sel) palette.accent else Color.Transparent, RoundedCornerShape(8.dp))
                                            .clickable { activeTool = t },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(toolIcon(t), "${t.labelPt} (${t.shortcut})", tint = if (sel) palette.accent else palette.text, modifier = Modifier.size(16.dp))
                                    }
                                }
                                Icon(Icons.AutoMirrored.Filled.Undo, "Undo", tint = palette.textDim, modifier = Modifier.size(16.dp).clickable { applyUndo() })
                                Icon(Icons.AutoMirrored.Filled.Redo, "Redo", tint = palette.textDim, modifier = Modifier.size(16.dp).clickable { applyRedo() })
                                // 3 Rodas / Extra Menu trigger
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(if (extraMenuOpen) palette.accent else palette.panelAlt)
                                        .clickable { extraMenuOpen = !extraMenuOpen },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Palette, "Mais Ferramentas (3 Rodas)", tint = if (extraMenuOpen) palette.accentFg else palette.secondary, modifier = Modifier.size(16.dp))
                                }
                            }
                        }

                        // Floating Extra Tools Menu beside the pill
                        if (extraMenuOpen) {
                            Surface(
                                color = palette.panel.copy(alpha = 0.96f),
                                shape = RoundedCornerShape(14.dp),
                                border = androidx.compose.foundation.BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.7f)),
                                modifier = Modifier.align(Alignment.CenterStart).padding(start = 54.dp).width(214.dp)
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                        Text("Ferramentas Extras", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                                        Icon(Icons.Default.Close, "Fechar", tint = palette.textDim, modifier = Modifier.size(16.dp).clickable { extraMenuOpen = false })
                                    }
                                    HorizontalDivider(color = palette.border)
                                    Text("Camadas", fontSize = 11.sp, color = palette.text, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { layersOpen = !layersOpen; extraMenuOpen = false }.padding(6.dp))
                                    Text("Palheta Rápida (Q)", fontSize = 11.sp, color = palette.text, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { quickPaletteOpen = !quickPaletteOpen; extraMenuOpen = false }.padding(6.dp))
                                    Text(
                                        if (timelineLayout == TimelineLayoutMode.HERITAGE_PROFISSIONAL) "Timeline: Mudar p/ Heritage Junior" else "Timeline: Mudar p/ Heritage Profissional",
                                        fontSize = 11.sp,
                                        color = palette.accent,
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable {
                                            timelineLayout = if (timelineLayout == TimelineLayoutMode.HERITAGE_PROFISSIONAL) TimelineLayoutMode.HERITAGE_JUNIOR else TimelineLayoutMode.HERITAGE_PROFISSIONAL
                                            prefs.timelineLayout = timelineLayout.name
                                            onPrefsChanged()
                                            extraMenuOpen = false
                                        }.padding(6.dp)
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(onionSkin, { onionSkin = it }); Text("Onion Skin", fontSize = 11.sp, color = palette.text) }
                                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(mirrorX, { mirrorX = it }); Text("Espelho Horizontal", fontSize = 11.sp, color = palette.text) }
                                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(showRulers, { showRulers = it }); Text("Guias / Terços", fontSize = 11.sp, color = palette.text) }
                                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(eraseOutsideLasso, { eraseOutsideLasso = it }); Text("Laço apaga FORA", fontSize = 11.sp, color = palette.text) }
                                    HorizontalDivider(color = palette.border)
                                    Text("Exportar Vídeo / GIF / PNG (F12)", fontSize = 11.sp, color = palette.secondary, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { exportDialogOpen = true; extraMenuOpen = false }.padding(6.dp))
                                    Text("Rede LAN / Coop Android", fontSize = 11.sp, color = palette.text, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { onNavigate(AppScreen.NETWORK_STUDIO) }.padding(6.dp))
                                    Text("Configurações (12 Temas / Vídeo)", fontSize = 11.sp, color = palette.text, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { onNavigate(AppScreen.SETTINGS) }.padding(6.dp))
                                }
                            }
                        }

                        if (layersOpen) {
                            project.frames.getOrNull(activeFrame)?.let { f ->
                                FloatingLayersPanel(
                                    frame = f,
                                    activeLayerIndex = activeLayer,
                                    palette = palette,
                                    onSelectLayer = { activeLayer = it },
                                    onAddLayer = { addLayer() },
                                    onDuplicateLayer = { duplicateLayer(it) },
                                    onDeleteLayer = { deleteLayer(it) },
                                    onToggleVis = { i -> f.layers.getOrNull(i)?.let { it.visible = !it.visible; canvasTick++ } },
                                    onToggleLock = { i -> f.layers.getOrNull(i)?.let { it.locked = !it.locked; canvasTick++ } },
                                    onOpacityChange = { i, op -> f.layers.getOrNull(i)?.let { it.opacity = op; canvasTick++ } },
                                    onClose = { layersOpen = false },
                                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 56.dp, end = 12.dp)
                                )
                            }
                        }
                    }

                    if (quickPaletteOpen) {
                        FloatingQuickPalette(
                            activeColorArgb = activeColorArgb,
                            palette = palette,
                            onPickColor = { activeColorArgb = it },
                            onClose = { quickPaletteOpen = false }
                        )
                    }

                    // Toast Notification
                    if (toast.isNotBlank()) {
                        Surface(
                            color = palette.accent,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = if (isKodanimaMod) 54.dp else 14.dp)
                        ) {
                            Text(toast, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentFg, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                        }
                    }

                    if (zenMode) {
                        Text(
                            "Sair do Zen (TAB)",
                            fontSize = 10.5.sp,
                            color = palette.text,
                            modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).clip(RoundedCornerShape(8.dp)).background(palette.panel.copy(alpha = 0.85f)).clickable { zenMode = false }.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                // Right Layers Dock for Clip / Tony / Flax
                if (!isKodanimaMod && !zenMode && (isClip || isTony || isFlax)) {
                    project.frames.getOrNull(activeFrame)?.let { f ->
                        Surface(color = palette.panel, border = androidx.compose.foundation.BorderStroke(1.dp, palette.border), modifier = Modifier.width(244.dp).fillMaxHeight()) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (isTony) {
                                    Text("Node / Peg Inspector (Tony Mode)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                                    Text("FPS: ${project.fps} • Quadro ${activeFrame + 1}/${project.frames.size}", fontSize = 10.sp, color = palette.textDim)
                                }
                                FloatingLayersPanel(
                                    frame = f,
                                    activeLayerIndex = activeLayer,
                                    palette = palette,
                                    onSelectLayer = { activeLayer = it },
                                    onAddLayer = { addLayer() },
                                    onDuplicateLayer = { duplicateLayer(it) },
                                    onDeleteLayer = { deleteLayer(it) },
                                    onToggleVis = { i -> f.layers.getOrNull(i)?.let { it.visible = !it.visible; canvasTick++ } },
                                    onToggleLock = { i -> f.layers.getOrNull(i)?.let { it.locked = !it.locked; canvasTick++ } },
                                    onOpacityChange = { i, op -> f.layers.getOrNull(i)?.let { it.opacity = op; canvasTick++ } },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            // 2) TIMELINE SECTION: Authentic per workspace mode!
            if (!zenMode) {
                when {
                    isClip -> ClipModeCelTimeline(
                        project = project,
                        activeFrame = activeFrame,
                        isPlaying = isPlaying,
                        onionSkin = onionSkin,
                        palette = palette,
                        onSelectFrame = { activeFrame = it },
                        onTogglePlay = { isPlaying = !isPlaying },
                        onToggleOnion = { onionSkin = !onionSkin },
                        onAddFrame = { addFrame(false) },
                        onDuplicateFrame = { addFrame(true) },
                        onDeleteFrame = { deleteFrame() },
                        onOpenExport = { exportDialogOpen = true }
                    )
                    isFlax -> FlaxNeoTimeline(
                        project = project,
                        activeFrame = activeFrame,
                        activeLayer = activeLayer,
                        isPlaying = isPlaying,
                        palette = palette,
                        onSelectFrame = { activeFrame = it },
                        onTogglePlay = { isPlaying = !isPlaying },
                        onExtendHoldF5 = { project.frames.getOrNull(activeFrame)?.let { it.holdCount = (it.holdCount + 1).coerceAtMost(60); canvasTick++ } },
                        onInsertKeyframeF6 = { addFrame(true) },
                        onInsertBlankF7 = { addFrame(false) },
                        onOpenExport = { exportDialogOpen = true }
                    )
                    timelineLayout == TimelineLayoutMode.HERITAGE_JUNIOR -> HeritageJuniorTimeline(
                        project = project,
                        activeFrame = activeFrame,
                        activeLayer = activeLayer,
                        isPlaying = isPlaying,
                        onionSkin = onionSkin,
                        palette = palette,
                        onSelectFrame = { activeFrame = it },
                        onSelectLayer = { activeLayer = it },
                        onTogglePlay = { isPlaying = !isPlaying },
                        onPrevFrame = { if (activeFrame > 0) activeFrame-- },
                        onNextFrame = { if (activeFrame + 1 < project.frames.size) activeFrame++ },
                        onAddFrame = { addFrame(false) },
                        onDeleteFrame = { deleteFrame() },
                        onToggleOnion = { onionSkin = !onionSkin },
                        onOpenLayers = { layersOpen = !layersOpen },
                        onOpenExport = { exportDialogOpen = true }
                    )
                    else -> HeritageProfissionalTimeline(
                        project = project,
                        activeFrame = activeFrame,
                        activeLayer = activeLayer,
                        isPlaying = isPlaying,
                        loopEnabled = loopPlayback,
                        onionSkin = onionSkin,
                        activeColorArgb = activeColorArgb,
                        timelineHeightDp = timelineHeightDp,
                        frameWidthDp = frameWidthDp,
                        palette = palette,
                        onResizeHeight = { timelineHeightDp = it; prefs.timelineHeightDp = it },
                        onResizeFrameWidth = { frameWidthDp = it; prefs.timelineFrameWidthDp = it },
                        onSelectFrame = { activeFrame = it },
                        onSelectLayer = { activeLayer = it },
                        onAddLayer = { addLayer() },
                        onDeleteLayer = { deleteLayer(activeLayer) },
                        onMoveLayerUp = {
                            project.frames.getOrNull(activeFrame)?.let { f ->
                                if (activeLayer + 1 < f.layers.size) {
                                    val tmp = f.layers[activeLayer]
                                    f.layers[activeLayer] = f.layers[activeLayer + 1]
                                    f.layers[activeLayer + 1] = tmp
                                    activeLayer++
                                    canvasTick++
                                }
                            }
                        },
                        onMoveLayerDown = {
                            project.frames.getOrNull(activeFrame)?.let { f ->
                                if (activeLayer > 0) {
                                    val tmp = f.layers[activeLayer]
                                    f.layers[activeLayer] = f.layers[activeLayer - 1]
                                    f.layers[activeLayer - 1] = tmp
                                    activeLayer--
                                    canvasTick++
                                }
                            }
                        },
                        onToggleLayerVis = { li -> project.frames.getOrNull(activeFrame)?.layers?.getOrNull(li)?.let { it.visible = !it.visible; canvasTick++ } },
                        onToggleLayerLock = { li -> project.frames.getOrNull(activeFrame)?.layers?.getOrNull(li)?.let { it.locked = !it.locked; canvasTick++ } },
                        onToggleOnion = { onionSkin = !onionSkin },
                        onTogglePlay = { isPlaying = !isPlaying },
                        onToggleLoop = { loopPlayback = !loopPlayback },
                        onAddFrame = { addFrame(false) },
                        onDuplicateFrame = { addFrame(true) },
                        onAttachAudio = {
                            DesktopStorage.chooseOpenFile("Selecionar Trilha de Áudio", "wav", "mp3", "ogg", "m4a")?.let { f ->
                                project.audioTrack = AudioTrackInfo(name = f.name, filePath = f.absolutePath, muted = false)
                                canvasTick++
                                notify("Áudio carregado: ${f.name}")
                            }
                        },
                        onToggleAudioMute = { project.audioTrack.muted = !project.audioTrack.muted; canvasTick++ },
                        onAttachReference = {
                            DesktopStorage.chooseOpenFile("Selecionar Vídeo / Referência", "mp4", "mov", "webm", "png", "jpg")?.let { f ->
                                project.referenceTrack = ReferenceTrackInfo(name = f.name, filePath = f.absolutePath)
                                canvasTick++
                                notify("Referência vinculada: ${f.name}")
                            }
                        },
                        onOpenColorPicker = { colorPickerOpen = true },
                        onOpenExport = { exportDialogOpen = true }
                    )
                }
            }
        }
    }

    if (colorPickerOpen) {
        FloatingColorPickerModal(
            currentColorArgb = activeColorArgb,
            palette = palette,
            onColorChange = { activeColorArgb = it },
            onDismiss = { colorPickerOpen = false }
        )
    }

    pendingTextPos?.let { pos ->
        TextInputOverlayDialog(
            initialText = "",
            palette = palette,
            onConfirm = { txt ->
                project.frames.getOrNull(activeFrame)?.layers?.getOrNull(activeLayer)?.let { layer ->
                    val ds = DrawingStroke(
                        tool = ToolType.TEXT.name,
                        colorArgb = activeColorArgb,
                        brushSize = brushSize.coerceAtLeast(8f),
                        opacity = opacity,
                        text = txt,
                        points = mutableListOf(StrokePoint(pos.x, pos.y, 1f))
                    )
                    layer.strokes.add(ds)
                    undoStack.add(UndoEntry.AddStrokes(activeFrame, activeLayer, listOf(ds)))
                    redoStack.clear()
                    coop.sendStroke(activeFrame, activeLayer, ds)
                    canvasTick++
                }
                pendingTextPos = null
            },
            onDismiss = { pendingTextPos = null }
        )
    }

    if (exportDialogOpen) {
        VideoExportDialog(
            project = project,
            settings = exportSettings,
            progress = exportProgress,
            statusMessage = exportStatus,
            probe = ffmpegProbe,
            palette = palette,
            onSettingsChange = { exportSettings = it },
            onRefreshFfmpeg = { ffmpegProbe = VideoExporterDesktop.probeFfmpeg(forceRefresh = true) },
            onStartExport = {
                val target: File? = if (exportSettings.format == VideoExportFormat.PNG_SEQUENCE) {
                    DesktopStorage.chooseDirectory("Escolher pasta para Sequência PNG")
                } else {
                    val safe = project.name.replace(Regex("[^a-zA-Z0-9_-]"), "_")
                    DesktopStorage.chooseSaveFile(
                        "Exportar ${exportSettings.format.labelPt}",
                        "${safe}.${exportSettings.format.ext}",
                        exportSettings.format.ext
                    )
                }
                if (target != null) {
                    exportCancel.set(false)
                    exportStatus = ""
                    exportProgress = VideoExportProgress(0f, 0, project.frames.size, "Iniciando exportação...", true)
                    scope.launch {
                        val res = VideoExporterDesktop.exportProject(project, exportSettings, target, exportCancel) { p ->
                            exportProgress = p
                        }
                        exportProgress = VideoExportProgress(running = false)
                        res.onSuccess { msg -> exportStatus = msg; notify("Exportação concluída!") }
                            .onFailure { err -> exportStatus = "Falha: ${err.message}" }
                    }
                }
            },
            onCancelExport = { exportCancel.set(true) },
            onDismiss = { exportDialogOpen = false }
        )
    }
}
