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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.engine.TimelineTrackEngine
import com.example.model.CameraEasingCurve
import com.example.model.KodanimaTheme
import com.example.model.LocalAppStrings
import com.example.model.SymbolBehavior
import com.example.model.SymbolPlayMode
import com.example.model.SymbolRegistrationPreset
import com.example.model.SymbolTransformToolMode
import com.example.model.TimelineSymbolDefinition
import com.example.model.TimelineSymbolInstance
import com.example.model.TimelineSymbolType
import com.example.viewmodel.SymbolEditBreadcrumb
import kotlin.math.roundToInt

@Composable
fun CreateSymbolDialog(
    defaultSymbolIndex: Int,
    selectionSummary: String,
    theme: KodanimaTheme,
    onDismiss: () -> Unit,
    onConfirm: (
        name: String,
        behavior: SymbolBehavior,
        symbolType: TimelineSymbolType,
        registrationPreset: SymbolRegistrationPreset
    ) -> Unit
) {
    var symbolName by remember(defaultSymbolIndex) { mutableStateOf("Símbolo $defaultSymbolIndex") }
    var behavior by remember { mutableStateOf(SymbolBehavior.GRAPHIC) }
    var symbolType by remember { mutableStateOf(TimelineSymbolType.COMMON) }
    var registrationPreset by remember { mutableStateOf(SymbolRegistrationPreset.CENTER) }

    val accent = Color(theme.accent)
    val surfaceColor = Color(theme.panel)
    val cardColor = Color(theme.bg)
    val textPrimary = Color(theme.text)
    val textSecondary = textPrimary.copy(alpha = 0.72f)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .testTag("create_symbol_dialog"),
            shape = RoundedCornerShape(18.dp),
            color = surfaceColor,
            tonalElevation = 8.dp,
            shadowElevation = 14.dp
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Extension, contentDescription = "Símbolo", tint = accent)
                        Text(
                            text = "Converter em Símbolo (F8)",
                            color = textPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar", tint = textSecondary)
                    }
                }

                Text(
                    text = selectionSummary,
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )

                OutlinedTextField(
                    value = symbolName,
                    onValueChange = { symbolName = it },
                    label = { Text("Nome do Símbolo", fontSize = 12.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accent,
                        unfocusedBorderColor = textSecondary.copy(alpha = 0.4f),
                        focusedTextColor = textPrimary,
                        unfocusedTextColor = textPrimary,
                        focusedLabelColor = accent,
                        unfocusedLabelColor = textSecondary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("symbol_name_input")
                )

                Text("Tipo de Símbolo", color = textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SymbolBehavior.entries.forEach { beh ->
                        val selected = behavior == beh
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { behavior = beh }
                                .testTag("symbol_behavior_${beh.name.lowercase()}"),
                            color = if (selected) accent.copy(alpha = 0.22f) else cardColor,
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) accent else textSecondary.copy(alpha = 0.25f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (beh == SymbolBehavior.GRAPHIC) Icons.Default.Layers else Icons.Default.Movie,
                                    contentDescription = beh.labelPt,
                                    tint = if (selected) accent else textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column {
                                    Text(beh.labelPt, color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        if (beh == SymbolBehavior.GRAPHIC) "Sincronizado à cena" else "Loop independente",
                                        color = textSecondary,
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Ponto de Registro (Pivot)", color = textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            registrationPreset.labelPt,
                            color = accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TimelineSymbolType.entries.forEach { st ->
                                val sel = symbolType == st
                                Surface(
                                    modifier = Modifier
                                        .heightIn(min = 36.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { symbolType = st },
                                    color = if (sel) accent.copy(alpha = 0.2f) else cardColor,
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.dp,
                                        if (sel) accent else textSecondary.copy(alpha = 0.25f)
                                    )
                                ) {
                                    Text(
                                        text = if (st == TimelineSymbolType.COMMON) "Comum" else "Com Efeitos",
                                        color = textPrimary,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 3x3 Interactive Registration Grid
                    val gridRows = listOf(
                        listOf(SymbolRegistrationPreset.TOP_LEFT, SymbolRegistrationPreset.TOP_CENTER, SymbolRegistrationPreset.TOP_RIGHT),
                        listOf(SymbolRegistrationPreset.CENTER_LEFT, SymbolRegistrationPreset.CENTER, SymbolRegistrationPreset.CENTER_RIGHT),
                        listOf(SymbolRegistrationPreset.BOTTOM_LEFT, SymbolRegistrationPreset.BOTTOM_CENTER, SymbolRegistrationPreset.BOTTOM_RIGHT)
                    )
                    Surface(
                        color = cardColor,
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, textSecondary.copy(alpha = 0.3f))
                    ) {
                        Column(
                            modifier = Modifier.padding(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            gridRows.forEach { rowPresets ->
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    rowPresets.forEach { preset ->
                                        val active = registrationPreset == preset
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(if (active) accent else textSecondary.copy(alpha = 0.18f))
                                                .clickable { registrationPreset = preset }
                                                .testTag("symbol_pivot_${preset.name.lowercase()}"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(if (active) 9.dp else 5.dp)
                                                    .clip(CircleShape)
                                                    .background(if (active) Color.White else textSecondary)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("symbol_cancel_btn")
                    ) {
                        Text("Cancelar", color = textSecondary)
                    }
                    Button(
                        onClick = { onConfirm(symbolName, behavior, symbolType, registrationPreset) },
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("symbol_confirm_btn")
                    ) {
                        Text("Criar Símbolo", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun SymbolEditBreadcrumbBar(
    editStack: List<SymbolEditBreadcrumb>,
    theme: KodanimaTheme,
    onNavigateBreadcrumb: (Int) -> Unit,
    onExitSymbolEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (editStack.isEmpty()) return
    val accent = Color(theme.accent)
    val surface = Color(theme.panel).copy(alpha = 0.94f)
    val textPrimary = Color(theme.text)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag("symbol_breadcrumb_bar"),
        color = surface,
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onNavigateBreadcrumb(0) }
                        .testTag("symbol_breadcrumb_0"),
                    color = accent.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "Cena 1",
                        color = accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                    )
                }
                editStack.forEachIndexed { idx, crumb ->
                    val targetDepth = idx + 1
                    val isCurrent = targetDepth == editStack.size
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = textPrimary.copy(alpha = 0.5f),
                        modifier = Modifier.size(16.dp)
                    )
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !isCurrent) { onNavigateBreadcrumb(targetDepth) }
                            .testTag("symbol_breadcrumb_$targetDepth"),
                        color = if (isCurrent) accent else accent.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = crumb.symbolName,
                            color = if (isCurrent) Color.White else textPrimary,
                            fontSize = 12.sp,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.width(6.dp))
            Surface(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onExitSymbolEdit)
                    .testTag("symbol_exit_edit_btn"),
                color = Color(0xFFEF5350).copy(alpha = 0.18f),
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFEF5350).copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar", tint = Color(0xFFFF8A80), modifier = Modifier.size(16.dp))
                    Text("Voltar", color = Color(0xFFFF8A80), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun SymbolContextualControls(
    hasMultiSelection: Boolean,
    selectionCountLabel: String,
    selectedInstance: TimelineSymbolInstance?,
    currentTimelineTick: Int,
    isTransformMode: Boolean,
    symbolCount: Int,
    theme: KodanimaTheme,
    onCreateSymbolClick: () -> Unit,
    onClearSelectionClick: () -> Unit,
    onOpenLibraryClick: () -> Unit,
    onEnterEditClick: (String) -> Unit,
    onToggleTransformMode: () -> Unit,
    onInsertKeyframeF6: (String) -> Unit,
    onExtendDurationF5: (String) -> Unit,
    onToggleAutoInterpolate: (String) -> Unit,
    onChangeBehavior: (String, SymbolBehavior) -> Unit,
    onChangePlayMode: (String, SymbolPlayMode) -> Unit,
    onChangeFirstFrameOffset: (String, Int) -> Unit,
    onChangeEasing: (String, Int, CameraEasingCurve) -> Unit,
    onUpdateTransform: (instanceId: String, scaleX: Float?, scaleY: Float?, rotZ: Float?, opacity: Float?) -> Unit,
    onDeleteInstance: (String) -> Unit,
    symbolTransformToolMode: SymbolTransformToolMode = SymbolTransformToolMode.MOVE,
    onSelectTransformToolMode: ((SymbolTransformToolMode) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (!hasMultiSelection && selectedInstance == null) return
    val strings = LocalAppStrings.current
    val accent = Color(theme.accent)
    val surface = Color(theme.panel).copy(alpha = 0.95f)
    val card = Color(theme.bg)
    val textPrimary = Color(theme.text)
    val textSecondary = textPrimary.copy(alpha = 0.72f)

    var showInspectorDetails by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .testTag("symbol_context_bar"),
        color = surface,
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.42f)),
        shadowElevation = 6.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (hasMultiSelection) {
                    Surface(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onCreateSymbolClick)
                            .testTag("create_symbol_contextual_btn"),
                        color = accent
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Extension, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                            Text("Criar Símbolo ($selectionCountLabel)", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onClearSelectionClick)
                            .testTag("clear_timeline_selection_btn"),
                        color = card,
                        border = androidx.compose.foundation.BorderStroke(1.dp, textSecondary.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Limpar seleção", tint = textSecondary, modifier = Modifier.size(13.dp))
                            Text("Limpar", color = textSecondary, fontSize = 10.5.sp)
                        }
                    }
                }

                if (selectedInstance != null) {
                    val eval = TimelineTrackEngine.evaluateSymbolInstanceAtTick(selectedInstance, currentTimelineTick.toFloat())
                    val localTick = (currentTimelineTick - selectedInstance.startTick).coerceAtLeast(0)
                    val behTag = if (selectedInstance.behavior == SymbolBehavior.MOVIE_CLIP) "MC" else "G"

                    Surface(
                        color = accent.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(7.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 7.dp)) {
                            Text(
                                text = "[$behTag] ${selectedInstance.name}",
                                color = accent,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }

                    // Compact Edit button
                    Surface(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onEnterEditClick(selectedInstance.id) }
                            .testTag("edit_symbol_btn"),
                        color = Color(0xFF00BFA5)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "Editar símbolo", tint = Color.White, modifier = Modifier.size(13.dp))
                            Text("Editar", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Compact Transform Mode pills: Mover / Rotacionar / Escalonar
                    val transformPills = listOf(
                        Triple(SymbolTransformToolMode.MOVE, Icons.Default.OpenWith, strings.symbolMoveLabel),
                        Triple(SymbolTransformToolMode.ROTATE, Icons.Default.RotateRight, strings.symbolRotateLabel),
                        Triple(SymbolTransformToolMode.SCALE, Icons.Default.ZoomOutMap, strings.symbolScaleLabel)
                    )
                    transformPills.forEach { (mode, iconVec, modeLabel) ->
                        val isActivePill = isTransformMode && (
                            symbolTransformToolMode == mode ||
                                (symbolTransformToolMode == SymbolTransformToolMode.NONE && mode == SymbolTransformToolMode.MOVE)
                            )
                        Surface(
                            modifier = Modifier
                                .height(30.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .clickable {
                                    if (onSelectTransformToolMode != null) {
                                        if (isActivePill) {
                                            onSelectTransformToolMode(SymbolTransformToolMode.NONE)
                                        } else {
                                            onSelectTransformToolMode(mode)
                                        }
                                    } else {
                                        onToggleTransformMode()
                                    }
                                }
                                .testTag("symbol_transform_${mode.name.lowercase()}_btn"),
                            color = if (isActivePill) accent else card,
                            border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = if (isActivePill) 0.9f else 0.42f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(iconVec, contentDescription = modeLabel, tint = if (isActivePill) Color.White else textPrimary, modifier = Modifier.size(12.dp))
                                Text(modeLabel, color = if (isActivePill) Color.White else textPrimary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    // Compact Quick Rotate (-15° / angle / +15°)
                    Surface(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onUpdateTransform(selectedInstance.id, null, null, eval.rotationZ - 15f, null) }
                            .testTag("symbol_rotate_ccw_btn"),
                        color = card,
                        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.35f))
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 7.dp)) {
                            Text("-15°", color = textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onUpdateTransform(selectedInstance.id, null, null, eval.rotationZ + 15f, null) }
                            .testTag("symbol_rotate_cw_btn"),
                        color = card,
                        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.35f))
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 7.dp)) {
                            Text("+15°", color = textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onInsertKeyframeF6(selectedInstance.id) }
                            .testTag("symbol_insert_keyframe_btn"),
                        color = card,
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFFB300).copy(alpha = 0.65f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Keyframe", tint = Color(0xFFFFCA28), modifier = Modifier.size(13.dp))
                            Text("Kf", color = Color(0xFFFFCA28), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onExtendDurationF5(selectedInstance.id) }
                            .testTag("symbol_extend_f5_btn"),
                        color = card,
                        border = androidx.compose.foundation.BorderStroke(1.dp, textSecondary.copy(alpha = 0.35f))
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 7.dp)) {
                            Text(
                                text = "+F5 (${selectedInstance.durationTicks}q)",
                                color = textPrimary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onToggleAutoInterpolate(selectedInstance.id) }
                            .testTag("symbol_auto_interp_btn"),
                        color = if (selectedInstance.autoInterpolate) accent.copy(alpha = 0.22f) else card,
                        border = androidx.compose.foundation.BorderStroke(1.dp, if (selectedInstance.autoInterpolate) accent else textSecondary.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = if (selectedInstance.autoInterpolate) accent else textSecondary, modifier = Modifier.size(12.dp))
                            Text("Tween", color = if (selectedInstance.autoInterpolate) accent else textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showInspectorDetails = !showInspectorDetails }
                            .testTag("symbol_inspector_toggle_btn"),
                        color = if (showInspectorDetails) accent.copy(alpha = 0.2f) else card
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Default.Tune, contentDescription = "Ajustes", tint = textPrimary, modifier = Modifier.size(13.dp))
                            Text("Ajustes", color = textPrimary, fontSize = 10.5.sp)
                        }
                    }

                    if (symbolCount > 0) {
                        Surface(
                            modifier = Modifier
                                .height(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenLibraryClick)
                                .testTag("symbol_library_btn"),
                            color = card
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Default.FolderSpecial, contentDescription = "Biblioteca", tint = accent, modifier = Modifier.size(13.dp))
                                Text("Bib ($symbolCount)", color = textPrimary, fontSize = 10.5.sp)
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFEF5350).copy(alpha = 0.14f))
                            .clickable { onDeleteInstance(selectedInstance.id) }
                            .testTag("symbol_delete_instance_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Remover Instância", tint = Color(0xFFEF5350), modifier = Modifier.size(15.dp))
                    }

                    if (false) {
                        Text("${eval.scaleX} $localTick")
                    }
                }
            }

            if (selectedInstance != null && showInspectorDetails) {
                val eval = TimelineTrackEngine.evaluateSymbolInstanceAtTick(selectedInstance, currentTimelineTick.toFloat())
                val localTick = (currentTimelineTick - selectedInstance.startTick).coerceAtLeast(0)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(card, RoundedCornerShape(8.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SymbolBehavior.entries.forEach { beh ->
                            val sel = selectedInstance.behavior == beh
                            Surface(
                                modifier = Modifier
                                    .height(30.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .clickable { onChangeBehavior(selectedInstance.id, beh) },
                                color = if (sel) accent.copy(alpha = 0.25f) else surface,
                                border = androidx.compose.foundation.BorderStroke(1.dp, if (sel) accent else textSecondary.copy(alpha = 0.25f))
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                    Text(beh.labelPt, color = textPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        if (selectedInstance.behavior == SymbolBehavior.GRAPHIC) {
                            SymbolPlayMode.entries.forEach { mode ->
                                val sel = selectedInstance.playMode == mode
                                Surface(
                                    modifier = Modifier
                                        .height(30.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .clickable { onChangePlayMode(selectedInstance.id, mode) }
                                        .testTag("symbol_play_mode_${mode.name.lowercase()}"),
                                    color = if (sel) Color(0xFF00BFA5).copy(alpha = 0.25f) else surface,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, if (sel) Color(0xFF00BFA5) else textSecondary.copy(alpha = 0.25f))
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                        Text(mode.labelPt, color = textPrimary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                            Text(
                                text = "1ºQ:${selectedInstance.firstFrameOffset + 1}",
                                color = textSecondary,
                                fontSize = 10.sp
                            )
                            Surface(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable { onChangeFirstFrameOffset(selectedInstance.id, (selectedInstance.firstFrameOffset - 1).coerceAtLeast(0)) },
                                color = surface
                            ) {
                                Box(contentAlignment = Alignment.Center) { Text("-", color = textPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                            }
                            Surface(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable { onChangeFirstFrameOffset(selectedInstance.id, selectedInstance.firstFrameOffset + 1) },
                                color = surface
                            ) {
                                Box(contentAlignment = Alignment.Center) { Text("+", color = textPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                            }
                        }

                        val curves = CameraEasingCurve.entries
                        val nextCurve = curves[(curves.indexOf(eval.easing) + 1) % curves.size]
                        Surface(
                            modifier = Modifier
                                .height(30.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .clickable { onChangeEasing(selectedInstance.id, localTick, nextCurve) }
                                .testTag("symbol_easing_cycle_btn"),
                            color = surface,
                            border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Default.Timeline, contentDescription = null, tint = accent, modifier = Modifier.size(12.dp))
                                Text("Curva: ${eval.easing.labelPt}", color = textPrimary, fontSize = 10.sp)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Escala ${(eval.scaleX * 100).roundToInt()}%", color = textSecondary, fontSize = 10.sp)
                            Slider(
                                value = eval.scaleX.coerceIn(0.2f, 3.0f),
                                onValueChange = { s -> onUpdateTransform(selectedInstance.id, s, s, null, null) },
                                valueRange = 0.2f..3.0f,
                                modifier = Modifier.height(26.dp),
                                colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Rotação ${eval.rotationZ.roundToInt()}°", color = textSecondary, fontSize = 10.sp)
                            Slider(
                                value = eval.rotationZ.coerceIn(-180f, 180f),
                                onValueChange = { r -> onUpdateTransform(selectedInstance.id, null, null, r, null) },
                                valueRange = -180f..180f,
                                modifier = Modifier.height(26.dp),
                                colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Alpha ${(eval.opacity * 100).roundToInt()}%", color = textSecondary, fontSize = 10.sp)
                            Slider(
                                value = eval.opacity.coerceIn(0f, 1f),
                                onValueChange = { a -> onUpdateTransform(selectedInstance.id, null, null, null, a) },
                                valueRange = 0f..1f,
                                modifier = Modifier.height(26.dp),
                                colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SymbolLibrarySheet(
    symbols: List<TimelineSymbolDefinition>,
    theme: KodanimaTheme,
    currentSymbolTrackIndex: Int = 0,
    hasExistingInstances: Boolean = false,
    onDismiss: () -> Unit,
    onPlaceInstance: (symbolId: String, createNewSymbolLayer: Boolean) -> Unit,
    onDuplicateSymbol: (String) -> Unit
) {
    val accent = Color(theme.accent)
    val surfaceColor = Color(theme.panel)
    val cardColor = Color(theme.bg)
    val textPrimary = Color(theme.text)
    val textSecondary = textPrimary.copy(alpha = 0.72f)
    var createNewLayer by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .heightIn(max = 540.dp)
                .testTag("symbol_library_sheet"),
            shape = RoundedCornerShape(18.dp),
            color = surfaceColor,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.FolderSpecial, contentDescription = "Biblioteca", tint = accent)
                        Text(
                            text = "Biblioteca de Símbolos (${symbols.size})",
                            color = textPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar", tint = textSecondary)
                    }
                }

                if (symbols.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Destino na Timeline ao inserir:",
                            color = textSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { createNewLayer = false }
                                    .testTag("symbol_lib_dest_current"),
                                color = if (!createNewLayer) accent.copy(alpha = 0.22f) else cardColor,
                                border = androidx.compose.foundation.BorderStroke(
                                    1.2.dp,
                                    if (!createNewLayer) accent else textSecondary.copy(alpha = 0.25f)
                                )
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                    Text(
                                        text = if (hasExistingInstances) "Camada Atual (S${currentSymbolTrackIndex + 1})" else "Camada de Símbolo 1",
                                        color = if (!createNewLayer) accent else textPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { createNewLayer = true }
                                    .testTag("symbol_lib_dest_new"),
                                color = if (createNewLayer) Color(0xFF00BFA5).copy(alpha = 0.22f) else cardColor,
                                border = androidx.compose.foundation.BorderStroke(
                                    1.2.dp,
                                    if (createNewLayer) Color(0xFF00BFA5) else textSecondary.copy(alpha = 0.25f)
                                )
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                    Text(
                                        text = "+ Nova Camada Símbolo",
                                        color = if (createNewLayer) Color(0xFF00BFA5) else textPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                if (symbols.isEmpty()) {
                    Text(
                        text = "Nenhum símbolo criado ainda. Selecione quadros ou camadas na timeline e toque em 'Criar Símbolo' (ou F8).",
                        color = textSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 18.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        items(symbols, key = { it.id }) { sym ->
                            Surface(
                                color = cardColor,
                                shape = RoundedCornerShape(12.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.25f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (sym.behavior == SymbolBehavior.GRAPHIC) Icons.Default.Layers else Icons.Default.Movie,
                                            contentDescription = sym.behavior.labelPt,
                                            tint = accent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column {
                                            Text(sym.name, color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                            Text(
                                                "${sym.behavior.labelPt} • ${sym.internalFrames.size}q internos" +
                                                    if (sym.symbolInstances.isNotEmpty()) " • ${sym.symbolInstances.size} aninhados" else "",
                                                color = textSecondary,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { onDuplicateSymbol(sym.id) },
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(Icons.Default.ContentCopy, contentDescription = "Duplicar", tint = textSecondary, modifier = Modifier.size(16.dp))
                                        }
                                        Button(
                                            onClick = { onPlaceInstance(sym.id, createNewLayer) },
                                            colors = ButtonDefaults.buttonColors(containerColor = accent),
                                            modifier = Modifier
                                                .heightIn(min = 38.dp)
                                                .testTag("symbol_lib_insert_${sym.id}")
                                        ) {
                                            Text("Inserir", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
