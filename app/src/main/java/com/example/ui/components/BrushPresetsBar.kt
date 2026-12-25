package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BrushPreset
import com.example.model.KodanimaTheme
import com.example.model.LocalAppStrings
import com.example.model.ToolType
import com.example.ui.theme.NeonPink

/**
 * Horizontal Krita Brush Bar for Kodanima 2D:
 * - Houses Importar .kpp and Ferramentas Prontas (Linha/Retângulo/Círculo)
 * - Shows the 12 Most-Used Krita Native Brushes by default or Imported Krita brushes via the 3-wheels toggle.
 */
@Composable
fun BrushPresetsBar(
    activePreset: BrushPreset,
    onSelectPreset: (BrushPreset) -> Unit,
    theme: KodanimaTheme,
    nativeBrushes: List<BrushPreset> = BrushPreset.ALL_NATIVE_PRESETS,
    importedBrushes: List<BrushPreset> = emptyList(),
    onRequestImportKrita: (() -> Unit)? = null,
    onDeleteImportedBrush: ((Int) -> Unit)? = null,
    onOpenBrushStudio: (() -> Unit)? = null,
    selectedTool: ToolType? = null,
    onSelectTool: ((ToolType) -> Unit)? = null,
    modifier: Modifier = Modifier,
    isCompact: Boolean = false
) {
    val strings = LocalAppStrings.current
    // 0 = Native, 1 = Imported (.kpp), 2 = Bundles (.bundle)
    var activeTab by remember { mutableIntStateOf(0) }
    var isSearchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showReadyShapesMenu by remember { mutableStateOf(false) }

    val accentColor = Color(theme.accent)
    val secondaryAccent = Color(theme.secondaryAccent)
    val onAccentColor = if (theme.isLight) Color.White else Color(theme.bg)
    val panelColor = Color(theme.panel)
    val textColor = Color(theme.text)
    val kppBrushes = remember(importedBrushes) {
        importedBrushes.filter { !it.isBundleBrush && it.bundleName.isBlank() }
    }
    val bundleBrushes = remember(importedBrushes) {
        importedBrushes.filter { it.isBundleBrush || it.bundleName.isNotBlank() }
    }
    val baseDisplayList = when (activeTab) {
        1 -> kppBrushes
        2 -> bundleBrushes
        else -> nativeBrushes
    }
    val displayList = remember(baseDisplayList, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) baseDisplayList else baseDisplayList.filter {
            it.namePt.contains(q, ignoreCase = true) ||
                it.shortLabel.contains(q, ignoreCase = true) ||
                it.textureNamePt.contains(q, ignoreCase = true) ||
                it.bundleName.contains(q, ignoreCase = true)
        }
    }

    val readyShapeTools = listOf(
        Triple(ToolType.LINE, Icons.Default.HorizontalRule, "Linha"),
        Triple(ToolType.RECTANGLE, Icons.Default.CropSquare, "Retângulo"),
        Triple(ToolType.CIRCLE, Icons.Default.Circle, "Círculo")
    )
    val isShapeSelected = selectedTool in listOf(ToolType.LINE, ToolType.RECTANGLE, ToolType.CIRCLE)

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
            .testTag("brush_presets_bar"),
        color = panelColor.copy(alpha = 0.95f),
        tonalElevation = 4.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = if (isCompact) 2.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (activeTab != 0 && onRequestImportKrita != null) {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onRequestImportKrita() }
                            .testTag("pc_import_krita_button"),
                        color = secondaryAccent.copy(alpha = 0.14f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, secondaryAccent)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = if (isCompact) 3.dp else 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Importar pincel (.kpp / .sut / .abr)", tint = secondaryAccent, modifier = Modifier.size(13.dp))
                            Text(
                                text = "Importar",
                                fontSize = if (isCompact) 9.sp else 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = secondaryAccent
                            )
                        }
                    }
                }

                if (onSelectTool != null) {
                    Box {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { showReadyShapesMenu = !showReadyShapesMenu }
                                .testTag("pc_ready_shapes_btn"),
                            color = if (isShapeSelected) accentColor.copy(alpha = 0.25f) else textColor.copy(alpha = 0.08f),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isShapeSelected) accentColor else textColor.copy(alpha = 0.28f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = if (isCompact) 3.dp else 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                val shapeIcon = readyShapeTools.firstOrNull { it.first == selectedTool }?.second ?: Icons.Default.Category
                                val shapeLabel = readyShapeTools.firstOrNull { it.first == selectedTool }?.third ?: "Ferr. Prontas"
                                Icon(shapeIcon, contentDescription = "Ferramentas Prontas", tint = if (isShapeSelected) accentColor else textColor, modifier = Modifier.size(13.dp))
                                Text(
                                    text = shapeLabel,
                                    fontSize = if (isCompact) 9.sp else 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isShapeSelected) accentColor else textColor
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = showReadyShapesMenu,
                            onDismissRequest = { showReadyShapesMenu = false }
                        ) {
                            readyShapeTools.forEach { (shapeTool, shapeIcon, shapeLabel) ->
                                DropdownMenuItem(
                                    text = { Text(shapeLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                    leadingIcon = { Icon(shapeIcon, contentDescription = shapeLabel, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("tool_${shapeTool.name.lowercase()}"),
                                    onClick = {
                                        onSelectTool(shapeTool)
                                        showReadyShapesMenu = false
                                    }
                                )
                            }
                        }
                    }
                }

                if (activeTab != 0 && displayList.isEmpty()) {
                    Text(
                        text = if (activeTab == 2) "Nenhum pacote (.bundle) importado" else "Importe .kpp, .sut ou .abr",
                        fontSize = 10.sp,
                        color = textColor.copy(alpha = 0.65f),
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }

                displayList.forEachIndexed { idx, preset ->
                    val isSelected = preset.id == activePreset.id

                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onSelectPreset(preset) }
                            .testTag("brush_preset_${preset.id}"),
                        color = if (isSelected) accentColor.copy(alpha = 0.24f) else Color.Transparent,
                        border = androidx.compose.foundation.BorderStroke(
                            width = if (isSelected) 1.5.dp else 0.5.dp,
                            color = if (isSelected) accentColor else textColor.copy(alpha = 0.22f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = if (isCompact) 3.dp else 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(if (isCompact) 14.dp else 16.dp)
                                    .clip(CircleShape)
                                    .background(if (isSelected) accentColor else textColor.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    fontSize = if (isCompact) 8.sp else 9.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (isSelected) onAccentColor else textColor.copy(alpha = 0.85f)
                                )
                            }

                            Text(
                                text = preset.shortLabel,
                                fontSize = if (isCompact) 10.sp else 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) accentColor else textColor.copy(alpha = 0.9f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            KritaBrushStrokeWaveformPreview(
                                preset = preset,
                                strokeColor = if (isSelected) accentColor else textColor.copy(alpha = 0.82f),
                                modifier = Modifier
                                    .width(if (isCompact) 22.dp else 30.dp)
                                    .height(if (isCompact) 10.dp else 13.dp)
                            )

                            if (activeTab != 0 && preset.isImportedKrita && onDeleteImportedBrush != null) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Remover Brush",
                                    tint = NeonPink,
                                    modifier = Modifier
                                        .size(13.dp)
                                        .clickable { onDeleteImportedBrush(preset.id) }
                                )
                            }
                        }
                    }
                }
            }

            if (isSearchOpen) {
                Row(
                    modifier = Modifier
                        .width(120.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(textColor.copy(alpha = 0.08f))
                        .border(1.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(strings.searchBrushesHint, fontSize = 9.5.sp, color = textColor.copy(alpha = 0.45f), maxLines = 1)
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(color = textColor, fontSize = 10.sp),
                            cursorBrush = SolidColor(accentColor),
                            modifier = Modifier.testTag("brush_bar_search_input")
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Limpar",
                            tint = textColor.copy(alpha = 0.7f),
                            modifier = Modifier.size(12.dp).clickable { searchQuery = "" }
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(if (isCompact) 24.dp else 28.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isSearchOpen) accentColor.copy(alpha = 0.22f) else textColor.copy(alpha = 0.08f))
                    .clickable {
                        isSearchOpen = !isSearchOpen
                        if (!isSearchOpen) searchQuery = ""
                    }
                    .testTag("brush_bar_search_btn"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Search, contentDescription = strings.searchBrushesHint, tint = if (isSearchOpen) accentColor else textColor, modifier = Modifier.size(14.dp))
            }

            // 3-Overlapping-Wheels button -> cycles Nativos (14) <-> Importados (.kpp) <-> Pacotes (.bundle)
            val nextTabLabel = when (activeTab) {
                0 -> "${strings.brushesNativeTab} (${nativeBrushes.size})"
                1 -> "${strings.brushesKppTab} (${kppBrushes.size})"
                else -> "${strings.brushesBundlesTab} (${bundleBrushes.size})"
            }
            val isImportedActive = activeTab != 0
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { activeTab = (activeTab + 1) % 3 }
                    .testTag("brush_bar_three_wheels_button"),
                color = if (isImportedActive) NeonPink.copy(alpha = 0.22f) else accentColor.copy(alpha = 0.14f),
                border = androidx.compose.foundation.BorderStroke(
                    width = 1.dp,
                    color = if (isImportedActive) NeonPink else accentColor.copy(alpha = 0.6f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = if (isCompact) 3.dp else 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ThreeWheelsIcon(
                        tint = textColor,
                        accentColor = if (isImportedActive) NeonPink else accentColor,
                        size = if (isCompact) 16.dp else 18.dp
                    )
                    Text(
                        text = nextTabLabel,
                        fontSize = if (isCompact) 9.sp else 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isImportedActive) NeonPink else accentColor
                    )
                }
            }
        }
    }
}

