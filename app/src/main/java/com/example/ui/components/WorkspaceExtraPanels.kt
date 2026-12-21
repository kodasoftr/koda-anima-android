package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.model.AnimationProject
import com.example.model.BrushPreset
import com.example.model.CutOutTweenType
import com.example.model.HarmonyWorkspaceState
import com.example.model.ToolType
import com.example.model.WorkspaceUiTheme

/**
 * Picker dialog allowing instant switching across all 5 full UI redistribution themes:
 * Kodanima Mod, Tony Mode (Harmony), Clip Mode (CSP EX), Clip Nex (FlipaClip), Flax Neo (Adobe Animate).
 */
@Composable
fun WorkspaceThemeSwitcherDialog(
    currentTheme: WorkspaceUiTheme,
    onSelectTheme: (WorkspaceUiTheme) -> Unit,
    onDismiss: () -> Unit
) {
    val hostView = LocalView.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("workspace_theme_switcher_dialog"),
            shape = RoundedCornerShape(20.dp),
            color = Color(currentTheme.panelArgb),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(currentTheme.accentArgb).copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Tema da Interface Gráfica",
                        color = Color(currentTheme.textArgb),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar", tint = Color(currentTheme.textArgb))
                    }
                }
                WorkspaceUiTheme.entries.forEach { mode ->
                    val selected = mode == currentTheme
                    val accent = Color(mode.accentArgb)
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) accent else Color(mode.borderArgb),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                onDismiss()
                                hostView.post { onSelectTheme(mode) }
                            }
                            .testTag("workspace_theme_option_${mode.id}"),
                        color = Color(mode.bgArgb)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(mode.panelArgb))
                                    .border(2.dp, accent, RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(accent)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(mode.labelPt, color = Color(mode.textArgb), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text(mode.referencePt, color = accent, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Text(mode.descriptionPt, color = Color(mode.textArgb).copy(alpha = 0.72f), fontSize = 10.sp, lineHeight = 13.sp)
                            }
                            if (selected) {
                                Icon(Icons.Default.CheckCircle, contentDescription = "Ativo", tint = accent, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Clip Studio Paint EX-style Sub-Tool, Tool Property, Swatches, Light Table & Auto Actions panel.
 */
@Composable
fun ClipSubToolAndPropertiesPanel(
    brushSize: Float,
    brushOpacity: Float,
    activePresetId: Int,
    currentColor: Long,
    lightTableEnabled: Boolean,
    autoActions: List<String>,
    panelColor: Color,
    accentColor: Color,
    textColor: Color,
    onSelectBrushPreset: (Int) -> Unit,
    onChangeBrushSize: (Float) -> Unit,
    onChangeBrushOpacity: (Float) -> Unit,
    onSelectColor: (Long) -> Unit,
    onToggleLightTable: (Boolean) -> Unit,
    onRunAutoAction: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val swatches = listOf(0xFF000000L, 0xFFFFFFFFL, 0xFFFF3B5CL, 0xFF3FA9F5L, 0xFF4CD964L, 0xFFFFCC00L, 0xFF9B7BFFL, 0xFFFF7A00L)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(panelColor)
            .verticalScroll(rememberScrollState())
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Sub-Tool (Pincéis)", color = accentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        BrushPreset.ALL_NATIVE_PRESETS.take(6).forEach { preset ->
            val sel = preset.id == activePresetId
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (sel) accentColor.copy(alpha = 0.25f) else textColor.copy(alpha = 0.05f))
                    .border(if (sel) 1.dp else 0.dp, accentColor, RoundedCornerShape(6.dp))
                    .clickable { onSelectBrushPreset(preset.id) }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text(preset.shortLabel, color = textColor, fontSize = 10.5.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
            }
        }

        Text("Tool Property", color = accentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Text("Tamanho: ${brushSize.toInt()} px", color = textColor, fontSize = 10.sp)
        Slider(
            value = brushSize.coerceIn(1f, 120f),
            onValueChange = onChangeBrushSize,
            valueRange = 1f..120f,
            modifier = Modifier.height(22.dp),
            colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor)
        )
        Text("Opacidade: ${(brushOpacity * 100).toInt()}%", color = textColor, fontSize = 10.sp)
        Slider(
            value = brushOpacity.coerceIn(0.05f, 1f),
            onValueChange = onChangeBrushOpacity,
            valueRange = 0.05f..1f,
            modifier = Modifier.height(22.dp),
            colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor)
        )

        Text("Color Swatches", color = accentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            swatches.forEach { argb ->
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(argb))
                        .border(if (currentColor == argb) 2.dp else 1.dp, if (currentColor == argb) accentColor else Color.Gray, RoundedCornerShape(6.dp))
                        .clickable { onSelectColor(argb) }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(Icons.Default.Lightbulb, contentDescription = null, tint = accentColor, modifier = Modifier.size(16.dp))
                Text("Light Table", color = textColor, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
            }
            Switch(checked = lightTableEnabled, onCheckedChange = onToggleLightTable)
        }

        Text("Auto Actions", color = accentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        listOf("Duplicar Cel", "Centralizar Câmera", "Limpar Seleção").forEach { action ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(textColor.copy(alpha = 0.07f))
                    .clickable { onRunAutoAction(action) }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text("▶ $action", color = textColor, fontSize = 10.sp)
            }
        }
        if (autoActions.isNotEmpty()) {
            Text("Última: ${autoActions.first()}", color = textColor.copy(alpha = 0.6f), fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Adobe Animate-style Properties, Library/Symbols, Swatches & Classic Tween panel.
 */
@Composable
fun FlaxPropertiesLibraryPanel(
    project: AnimationProject,
    harmonyState: HarmonyWorkspaceState,
    currentColor: Long,
    selectedTool: ToolType,
    panelColor: Color,
    accentColor: Color,
    textColor: Color,
    onSelectTweenType: (CutOutTweenType) -> Unit,
    onToggleTimelinePosition: (Boolean) -> Unit,
    onSelectColor: (Long) -> Unit,
    onOpenSymbolLibrary: () -> Unit,
    onSelectTool: (ToolType) -> Unit,
    modifier: Modifier = Modifier
) {
    var tabIdx by remember { mutableStateOf(0) }
    val tabs = listOf("Properties", "Library", "Swatches")

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(panelColor)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            tabs.forEachIndexed { idx, label ->
                val sel = tabIdx == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (sel) accentColor else textColor.copy(alpha = 0.08f))
                        .clickable { tabIdx = idx }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(label, color = if (sel) Color.White else textColor, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }

        when (tabIdx) {
            0 -> {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("DOCUMENT", color = accentColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text("FPS: ${project.fps}  •  ${project.resolution.width}×${project.resolution.height}", color = textColor, fontSize = 10.5.sp)
                    Text("Ferramenta: ${selectedTool.name}", color = textColor.copy(alpha = 0.85f), fontSize = 10.sp)

                    Spacer(modifier = Modifier.height(4.dp))
                    Text("TWEENING", color = accentColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    CutOutTweenType.entries.forEach { tw ->
                        val sel = harmonyState.tweenType == tw
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (sel) accentColor.copy(alpha = 0.25f) else textColor.copy(alpha = 0.05f))
                                .border(if (sel) 1.dp else 0.dp, accentColor, RoundedCornerShape(6.dp))
                                .clickable { onSelectTweenType(tw) }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text(tw.labelPt, color = textColor, fontSize = 10.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Timeline no Topo", color = textColor, fontSize = 10.sp)
                        Switch(checked = harmonyState.flaxTimelineOnTop, onCheckedChange = onToggleTimelinePosition)
                    }
                }
            }
            1 -> {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Símbolos (${project.symbols.size})", color = accentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Button(
                        onClick = onOpenSymbolLibrary,
                        colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Abrir Biblioteca Completa", fontSize = 10.5.sp)
                    }
                    project.symbols.take(8).forEach { sym ->
                        Text("• ${sym.name}", color = textColor, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("Atalho rápido de palco:", color = textColor.copy(alpha = 0.7f), fontSize = 9.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(ToolType.SELECTION_ARROW, ToolType.PEN, ToolType.TEXT).forEach { t ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(textColor.copy(alpha = 0.09f))
                                    .clickable { onSelectTool(t) }
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                            ) { Text(t.name.take(6), color = textColor, fontSize = 9.sp) }
                        }
                    }
                }
            }
            else -> {
                val swatches = listOf(
                    0xFF000000L, 0xFF4A4A4AL, 0xFFFFFFFFL, 0xFF1473E6L,
                    0xFFFF3B5CL, 0xFF00C853L, 0xFFFFAB00L, 0xFFAA00FFL,
                    0xFF00B8D4L, 0xFFFF6D00L, 0xFF795548L, 0xFFF48FB1L
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Paleta de Swatches", color = accentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    swatches.chunked(4).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { argb ->
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(argb))
                                        .border(if (currentColor == argb) 2.dp else 1.dp, if (currentColor == argb) accentColor else Color.Gray, RoundedCornerShape(6.dp))
                                        .clickable { onSelectColor(argb) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * FlipaClip-style ultra-clean bottom Filmstrip carousel (Clip Nex mode).
 */
@Composable
fun ClipNexFilmstripBar(
    project: AnimationProject,
    currentFrameIndex: Int,
    isPlaying: Boolean,
    onionSkinEnabled: Boolean,
    panelColor: Color,
    accentColor: Color,
    textColor: Color,
    onSelectFrame: (Int) -> Unit,
    onAddFrame: () -> Unit,
    onTogglePlay: () -> Unit,
    onToggleOnion: () -> Unit,
    onOpenAudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, textColor.copy(alpha = 0.08f)),
        color = panelColor
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(onClick = onOpenAudio) {
                Icon(Icons.Default.VolumeUp, contentDescription = "Áudio", tint = textColor)
            }
            IconButton(onClick = onToggleOnion) {
                Icon(Icons.Default.Visibility, contentDescription = "Onion Skin", tint = if (onionSkinEnabled) accentColor else textColor.copy(alpha = 0.55f))
            }

            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                itemsIndexed(project.frames) { idx, frame ->
                    val selected = idx == currentFrameIndex
                    val strokeCnt = frame.layers.sumOf { it.strokes.size } + frame.localLayers.sumOf { it.strokes.size }
                    Box(
                        modifier = Modifier
                            .width(58.dp)
                            .height(42.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = if (selected) 0.96f else 0.78f))
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) accentColor else Color.Gray.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable { onSelectFrame(idx) }
                            .testTag("clip_nex_frame_$idx"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${idx + 1}", color = Color(0xFF1A1B1E), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text("${strokeCnt}tr", color = Color(0xFF555555), fontSize = 8.5.sp)
                        }
                    }
                }
                item {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(accentColor.copy(alpha = 0.2f))
                            .border(1.dp, accentColor, RoundedCornerShape(8.dp))
                            .clickable { onAddFrame() }
                            .testTag("clip_nex_add_frame_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Novo quadro", tint = accentColor)
                    }
                }
            }

            IconButton(
                onClick = onTogglePlay,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(accentColor)
                    .testTag("clip_nex_play_btn")
            ) {
                Icon(
                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Pausar" else "Reproduzir",
                    tint = Color.White
                )
            }
        }
    }
}
