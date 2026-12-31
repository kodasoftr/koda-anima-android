package com.kodanima.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FilterNone
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val OnionNeonPink = Color(0xFFFF3366)

/**
 * Exact 3 Overlapping Wheels ("3 Rodas") icon ported 1:1 from Android `ThreeWheelsIcon`
 * so Windows/Linux matches Android's unmistakable bottom toolbar & brush bar button.
 */
@Composable
fun DesktopThreeWheelsIcon(
    tint: Color,
    accentColor: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeW = (w * 0.09f).coerceAtLeast(1.4f)
        val r = w * 0.23f
        val centers = listOf(
            Offset(w * 0.36f, h * 0.62f),
            Offset(w * 0.66f, h * 0.62f),
            Offset(w * 0.51f, h * 0.34f)
        )
        val colors = listOf(
            tint.copy(alpha = 0.85f),
            tint.copy(alpha = 0.92f),
            accentColor
        )
        centers.forEachIndexed { idx, c ->
            val col = colors[idx]
            drawCircle(color = col.copy(alpha = 0.22f), radius = r, center = c)
            drawCircle(color = col, radius = r, center = c, style = Stroke(width = strokeW))
            drawCircle(color = col, radius = strokeW * 0.75f, center = c)
            for (s in 0 until 4) {
                val ang = s * (PI.toFloat() * 0.5f)
                drawLine(
                    color = col.copy(alpha = 0.85f),
                    start = c,
                    end = Offset(c.x + cos(ang) * r * 0.85f, c.y + sin(ang) * r * 0.85f),
                    strokeWidth = strokeW * 0.6f
                )
            }
        }
    }
}

@Composable
private fun BrushWaveformPreview(
    preset: BrushPreset,
    strokeColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val p = Path()
        val w = size.width
        val h = size.height
        val midY = h * 0.5f
        val amp = h * 0.34f
        val steps = 14
        p.moveTo(0f, midY)
        for (i in 1..steps) {
            val t = i.toFloat() / steps
            val x = t * w
            val y = midY + sin(t * PI.toFloat() * 2f) * amp * (if (preset.hardness > 0.7f) 0.9f else 0.65f)
            p.lineTo(x, y)
        }
        val strokeW = (preset.defaultSize * 0.14f).coerceIn(1.3f, 3.2f)
        drawPath(
            path = p,
            color = strokeColor.copy(alpha = if (preset.hardness > 0.7f) 0.95f else 0.7f),
            style = Stroke(width = strokeW, cap = StrokeCap.Round)
        )
    }
}

/**
 * 1:1 Android `BrushPresetsBar` for Kodanima Mod on Windows & Linux:
 * - `[←]` back to Home
 * - `Ferr. Prontas` dropdown (`Linha`, `Retângulo`, `Círculo`)
 * - Numbered brush chips (`1 Basic-5 ~`, `2 Basic-2 ~`, ...) with live waveform preview
 * - Search icon + inline filter input
 * - 3-Wheels (`DesktopThreeWheelsIcon`) category toggle (`Nativos` ↔ `Canetas` ↔ `Pintura`)
 * - Compact `Brush Studio`, Workspace Mode switcher, Export, and Save icons
 */
@Composable
fun DesktopBrushPresetsBar(
    brushes: List<BrushPreset>,
    activeBrushIdx: Int,
    activeTool: ToolType,
    workspaceMode: WorkspaceMode,
    palette: ResolvedPalette,
    onSelectBrush: (Int, BrushPreset) -> Unit,
    onSelectTool: (ToolType) -> Unit,
    onOpenBrushStudio: () -> Unit,
    onChangeWorkspaceMode: (WorkspaceMode) -> Unit,
    onSave: () -> Unit,
    onOpenExport: () -> Unit,
    onBackHome: () -> Unit,
    onSearchOpenChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    // 0 = Nativos (all), 1 = Canetas/Arte-Final/Rascunho, 2 = Pintura/Borracha
    var activeTab by remember { mutableIntStateOf(0) }
    var isSearchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var shapesMenuOpen by remember { mutableStateOf(false) }
    var modeMenuOpen by remember { mutableStateOf(false) }

    val indexedAll = remember(brushes) { brushes.mapIndexed { i, b -> i to b } }
    val filteredByTab = remember(indexedAll, activeTab) {
        when (activeTab) {
            1 -> indexedAll.filter { it.second.category in listOf("Caneta", "Arte-Final", "Rascunho") }
            2 -> indexedAll.filter { it.second.category in listOf("Pintura", "Eraser") }
            else -> indexedAll
        }
    }
    val displayList = remember(filteredByTab, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) filteredByTab else filteredByTab.filter {
            it.second.name.contains(q, ignoreCase = true) || it.second.category.contains(q, ignoreCase = true)
        }
    }

    val readyShapes = listOf(
        Triple(ToolType.LINE, Icons.Default.HorizontalRule, "Linha"),
        Triple(ToolType.RECTANGLE, Icons.Default.CropSquare, "Retângulo"),
        Triple(ToolType.CIRCLE, Icons.Default.Circle, "Círculo")
    )
    val isShapeSelected = activeTool in listOf(ToolType.LINE, ToolType.RECTANGLE, ToolType.CIRCLE)

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, palette.accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
        color = palette.panel.copy(alpha = 0.95f),
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                "Voltar",
                tint = palette.text,
                modifier = Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onBackHome)
                    .padding(3.dp)
            )

            // Ready shapes dropdown ("Ferr. Prontas")
            Box {
                val shapeIcon = readyShapes.firstOrNull { it.first == activeTool }?.second ?: Icons.Default.Category
                val shapeLabel = readyShapes.firstOrNull { it.first == activeTool }?.third ?: "Ferr. Prontas"
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { shapesMenuOpen = !shapesMenuOpen },
                    color = if (isShapeSelected) palette.accent.copy(alpha = 0.25f) else palette.text.copy(alpha = 0.08f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, if (isShapeSelected) palette.accent else palette.border)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(shapeIcon, "Ferramentas Prontas", tint = if (isShapeSelected) palette.accent else palette.text, modifier = Modifier.size(13.dp))
                        Text(shapeLabel, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (isShapeSelected) palette.accent else palette.text)
                    }
                }
                DropdownMenu(expanded = shapesMenuOpen, onDismissRequest = { shapesMenuOpen = false }) {
                    readyShapes.forEach { (st, ic, lbl) ->
                        DropdownMenuItem(
                            text = { Text(lbl, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                            leadingIcon = { Icon(ic, lbl, modifier = Modifier.size(16.dp)) },
                            onClick = { onSelectTool(st); shapesMenuOpen = false }
                        )
                    }
                }
            }

            // Scrollable numbered brush chips with waveform preview
            Row(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                displayList.forEachIndexed { visualIdx, (origIdx, preset) ->
                    val sel = origIdx == activeBrushIdx
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onSelectBrush(origIdx, preset) },
                        color = if (sel) palette.accent.copy(alpha = 0.25f) else Color.Transparent,
                        border = androidx.compose.foundation.BorderStroke(
                            if (sel) 1.4.dp else 0.7.dp,
                            if (sel) palette.accent else palette.border.copy(alpha = 0.75f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(15.dp)
                                    .clip(CircleShape)
                                    .background(if (sel) palette.accent else palette.text.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "${visualIdx + 1}",
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (sel) palette.accentFg else palette.text
                                )
                            }
                            Text(
                                preset.name,
                                fontSize = 10.5.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                color = if (sel) palette.accent else palette.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            BrushWaveformPreview(
                                preset = preset,
                                strokeColor = if (sel) palette.accent else palette.text.copy(alpha = 0.8f),
                                modifier = Modifier.width(24.dp).height(12.dp)
                            )
                        }
                    }
                }
            }

            // Inline Brush Search
            if (isSearchOpen) {
                Row(
                    modifier = Modifier
                        .width(120.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.panelAlt)
                        .border(1.dp, palette.accent.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text("Buscar brush...", fontSize = 9.5.sp, color = palette.textDim, maxLines = 1)
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(color = palette.text, fontSize = 10.sp),
                            cursorBrush = SolidColor(palette.accent)
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            Icons.Default.Close,
                            "Limpar",
                            tint = palette.textDim,
                            modifier = Modifier.size(12.dp).clickable { searchQuery = "" }
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isSearchOpen) palette.accent.copy(alpha = 0.24f) else palette.panelAlt)
                    .clickable {
                        isSearchOpen = !isSearchOpen
                        if (!isSearchOpen) searchQuery = ""
                        onSearchOpenChanged(isSearchOpen)
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Search, "Buscar Pincéis", tint = if (isSearchOpen) palette.accent else palette.text, modifier = Modifier.size(14.dp))
            }

            // 3-Wheels category toggle button matching Android (`Nativos` / `Canetas` / `Pintura`)
            val tabLabel = when (activeTab) {
                1 -> "Canetas (${filteredByTab.size})"
                2 -> "Pintura (${filteredByTab.size})"
                else -> "Nativos (${brushes.size})"
            }
            val isFiltered = activeTab != 0
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { activeTab = (activeTab + 1) % 3 },
                color = if (isFiltered) OnionNeonPink.copy(alpha = 0.2f) else palette.accent.copy(alpha = 0.14f),
                border = androidx.compose.foundation.BorderStroke(1.dp, if (isFiltered) OnionNeonPink else palette.accent.copy(alpha = 0.6f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DesktopThreeWheelsIcon(
                        tint = palette.text,
                        accentColor = if (isFiltered) OnionNeonPink else palette.accent,
                        size = 16.dp
                    )
                    Text(tabLabel, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = if (isFiltered) OnionNeonPink else palette.accent)
                }
            }

            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.panelAlt)
                    .clickable(onClick = onOpenBrushStudio),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Tune, "Configurar Pincel (Brush Studio)", tint = palette.text, modifier = Modifier.size(14.dp))
            }

            // Workspace mode switcher + Save + Export
            Box {
                Text(
                    "${workspaceMode.labelPt} ▾",
                    fontSize = 10.sp,
                    color = palette.accent,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.panelAlt)
                        .clickable { modeMenuOpen = true }
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                )
                DropdownMenu(expanded = modeMenuOpen, onDismissRequest = { modeMenuOpen = false }) {
                    WorkspaceMode.entries.forEach { m ->
                        DropdownMenuItem(
                            text = { Text("${m.labelPt} — ${m.subtitlePt}", fontSize = 11.5.sp) },
                            onClick = { onChangeWorkspaceMode(m); modeMenuOpen = false }
                        )
                    }
                }
            }

            Icon(Icons.Default.Movie, "Exportar Vídeo", tint = palette.secondary, modifier = Modifier.size(18.dp).clickable(onClick = onOpenExport))
            Icon(Icons.Default.Save, "Salvar", tint = palette.text, modifier = Modifier.size(17.dp).clickable(onClick = onSave))
        }
    }
}

@Composable
private fun MaisFerramentasRow(
    icon: ImageVector,
    label: String,
    isActive: Boolean,
    palette: ResolvedPalette,
    trailing: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidthCompat()
            .clip(RoundedCornerShape(8.dp))
            .background(if (isActive) palette.accent.copy(alpha = 0.24f) else palette.text.copy(alpha = 0.05f))
            .border(0.8.dp, if (isActive) palette.accent.copy(alpha = 0.7f) else Color.Transparent, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, label, tint = if (isActive) palette.accent else palette.text, modifier = Modifier.size(15.dp))
        Text(label, fontSize = 11.sp, color = if (isActive) palette.accent else palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Text(
                trailing,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = if (isActive) palette.accent else palette.textDim,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.panelAlt)
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            )
        }
    }
}

private fun Modifier.fillMaxWidthCompat(): Modifier = this.then(Modifier.width(218.dp))

/**
 * 1:1 Android "Mais Ferramentas" (3 Rodas) floating popup menu with inline Onion Skin opacity slider,
 * exact Android row order, and desktop power actions.
 */
@Composable
fun DesktopMaisFerramentasMenu(
    palette: ResolvedPalette,
    onionSkin: Boolean,
    onionSkinAlpha: Float,
    stabilizer: Float,
    rotationDeg: Float,
    mirrorX: Boolean,
    showRulers: Boolean,
    eraseOutsideLasso: Boolean,
    expressionMode: Int,
    timelineLayout: TimelineLayoutMode,
    symbolCount: Int,
    backgroundArgb: Int,
    onToggleLayers: () -> Unit,
    onAddFrame: () -> Unit,
    onToggleOnion: (Boolean) -> Unit,
    onChangeOnionAlpha: (Float) -> Unit,
    onChangeStabilizer: (Float) -> Unit,
    onChangeRotation: (Float) -> Unit,
    onSetPaperColor: (Int) -> Unit,
    onOpenColorPicker: () -> Unit,
    onToggleQuickPalette: () -> Unit,
    onOpenSymbols: () -> Unit,
    onOpenLipSyncCamera: () -> Unit,
    onOpenCommandPalette: () -> Unit,
    onOpenThreeWheelTheme: () -> Unit,
    onOpenStudio3D: () -> Unit,
    onToggleMirror: (Boolean) -> Unit,
    onToggleRulers: (Boolean) -> Unit,
    onToggleEraseOutsideLasso: (Boolean) -> Unit,
    onOpenFilters: () -> Unit,
    onCycleExpression: () -> Unit,
    onOpenBrushStudio: () -> Unit,
    onOpenPaperTexture: () -> Unit,
    onOpenRig: () -> Unit,
    onToggleTimelineLayout: () -> Unit,
    onOpenProjectProps: () -> Unit,
    onOpenShortcuts: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenManga: () -> Unit,
    onOpenNetwork: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = palette.panel.copy(alpha = 0.97f),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.65f)),
        shadowElevation = 12.dp,
        modifier = modifier.width(240.dp).heightIn(max = 470.dp)
    ) {
        Column(
            modifier = Modifier.padding(10.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.padding(bottom = 3.dp).width(218.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DesktopThreeWheelsIcon(tint = palette.text, accentColor = palette.accent, size = 16.dp)
                    Text("Mais Ferramentas", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                }
                Text(
                    "Fechar",
                    fontSize = 10.sp,
                    color = palette.textDim,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable(onClick = onDismiss).padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }

            MaisFerramentasRow(Icons.Default.Layers, "Camadas", false, palette) { onToggleLayers(); onDismiss() }
            MaisFerramentasRow(Icons.Default.FilterNone, "Novo Quadro", false, palette, "F7") { onAddFrame(); onDismiss() }
            MaisFerramentasRow(Icons.Default.Visibility, "Onion Skin (Cebola)", onionSkin, palette) { onToggleOnion(!onionSkin) }
            if (onionSkin) {
                Row(
                    modifier = Modifier
                        .width(218.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.text.copy(alpha = 0.06f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Opac. Cebola", fontSize = 9.sp, color = palette.textDim)
                    Slider(
                        value = onionSkinAlpha.coerceIn(0.05f, 1f),
                        onValueChange = onChangeOnionAlpha,
                        valueRange = 0.05f..1f,
                        modifier = Modifier.weight(1f).height(20.dp),
                        colors = SliderDefaults.colors(thumbColor = OnionNeonPink, activeTrackColor = OnionNeonPink)
                    )
                    Text("${(onionSkinAlpha.coerceIn(0.05f, 1f) * 100).roundToInt()}%", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = OnionNeonPink)
                }
            }
            MaisFerramentasRow(Icons.Default.Palette, "Paleta de Cor", false, palette) { onOpenColorPicker(); onDismiss() }
            MaisFerramentasRow(Icons.Default.Palette, "Palheta Rápida", false, palette, "Q") { onToggleQuickPalette(); onDismiss() }
            MaisFerramentasRow(
                Icons.Default.Extension,
                if (symbolCount > 0) "Biblioteca de Símbolos ($symbolCount)" else "Biblioteca de Símbolos",
                false,
                palette
            ) { onOpenSymbols(); onDismiss() }
            MaisFerramentasRow(Icons.Default.AutoAwesome, "Estúdio Pro (Lip-Sync, Câmera)", false, palette, "Pro") { onOpenLipSyncCamera(); onDismiss() }
            MaisFerramentasRow(Icons.Default.Search, "Guia & Busca Rápida", false, palette, "Ctrl+K") { onOpenCommandPalette(); onDismiss() }
            MaisFerramentasRow(Icons.Default.DashboardCustomize, "Tema de Interface (3 Rodas)", false, palette) { onOpenThreeWheelTheme(); onDismiss() }
            MaisFerramentasRow(Icons.Default.ViewInAr, "Studio 3D", false, palette) { onOpenStudio3D(); onDismiss() }
            MaisFerramentasRow(Icons.Default.Flip, "Espelhar Visualização", mirrorX, palette) { onToggleMirror(!mirrorX) }
            MaisFerramentasRow(Icons.Default.GridOn, if (showRulers) "Régua Quadriculada (Ativa)" else "Régua Quadriculada", showRulers, palette) { onToggleRulers(!showRulers) }
            MaisFerramentasRow(Icons.Default.Category, if (eraseOutsideLasso) "Laço apaga FORA" else "Laço apaga DENTRO", eraseOutsideLasso, palette) { onToggleEraseOutsideLasso(!eraseOutsideLasso) }

            HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 2.dp))
            Text("Estabilizador: ${(stabilizer * 100).roundToInt()}%", fontSize = 9.5.sp, color = palette.textDim)
            Slider(value = stabilizer, onValueChange = onChangeStabilizer, valueRange = 0f..0.9f, modifier = Modifier.width(218.dp).height(20.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.width(218.dp)) {
                Text("Giro: ${rotationDeg.roundToInt()}°", fontSize = 9.5.sp, color = palette.textDim, modifier = Modifier.weight(1f))
                Text("-15°", fontSize = 9.5.sp, color = palette.accent, modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(palette.panelAlt).clickable { onChangeRotation(rotationDeg - 15f) }.padding(horizontal = 5.dp, vertical = 2.dp))
                Text("0°", fontSize = 9.5.sp, color = palette.accent, modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(palette.panelAlt).clickable { onChangeRotation(0f) }.padding(horizontal = 5.dp, vertical = 2.dp))
                Text("+15°", fontSize = 9.5.sp, color = palette.accent, modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(palette.panelAlt).clickable { onChangeRotation(rotationDeg + 15f) }.padding(horizontal = 5.dp, vertical = 2.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.width(218.dp).padding(vertical = 2.dp)) {
                Text("Papel:", fontSize = 9.5.sp, color = palette.textDim)
                listOf(0xFFFFFFFF.toInt(), 0xFFF5EFE4.toInt(), 0xFFE6E8EC.toInt(), 0xFF1F222A.toInt()).forEach { bgCol ->
                    Box(
                        Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(Color(bgCol))
                            .border(if (backgroundArgb == bgCol) 2.dp else 1.dp, if (backgroundArgb == bgCol) palette.accent else palette.border, CircleShape)
                            .clickable { onSetPaperColor(bgCol) }
                    )
                }
            }

            HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 2.dp))
            MaisFerramentasRow(Icons.Default.Tune, "Filtros de Cor (Camada)", false, palette) { onOpenFilters(); onDismiss() }
            MaisFerramentasRow(
                Icons.Default.Visibility,
                "Expressão: ${when (expressionMode) { 1 -> "Cinza Rec.709"; 2 -> "Mono 1-bit"; else -> "Colorido" }}",
                expressionMode != 0,
                palette
            ) { onCycleExpression() }
            MaisFerramentasRow(Icons.Default.Brush, "Brush Studio", false, palette, "B") { onOpenBrushStudio(); onDismiss() }
            MaisFerramentasRow(Icons.Default.GridOn, "Textura de Papel / Grades", false, palette) { onOpenPaperTexture(); onDismiss() }
            MaisFerramentasRow(Icons.Default.Hub, "Rig 2D (Bones FK)", false, palette) { onOpenRig(); onDismiss() }
            MaisFerramentasRow(
                Icons.Default.Layers,
                if (timelineLayout == TimelineLayoutMode.HERITAGE_PROFISSIONAL) "Timeline: Heritage Junior" else "Timeline: Heritage Profissional",
                false,
                palette
            ) { onToggleTimelineLayout(); onDismiss() }
            MaisFerramentasRow(Icons.Default.Settings, "Propriedades do Projeto", false, palette) { onOpenProjectProps(); onDismiss() }
            MaisFerramentasRow(Icons.Default.Keyboard, "Atalhos de Teclado", false, palette) { onOpenShortcuts(); onDismiss() }

            HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 2.dp))
            MaisFerramentasRow(Icons.Default.Movie, "Exportar Vídeo / GIF / PNG", false, palette, "F12") { onOpenExport(); onDismiss() }
            MaisFerramentasRow(Icons.Default.MenuBook, "Abrir Manga Studio Pro", false, palette) { onOpenManga(); onDismiss() }
            MaisFerramentasRow(Icons.Default.Wifi, "Rede LAN / Coop Android", false, palette) { onOpenNetwork(); onDismiss() }
            MaisFerramentasRow(Icons.Default.Settings, "Configurações (Temas / Vídeo)", false, palette) { onOpenSettings(); onDismiss() }
        }
    }
}
