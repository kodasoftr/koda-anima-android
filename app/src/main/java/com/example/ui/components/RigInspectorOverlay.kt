package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesomeMosaic
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BoneInterpolationCurve
import com.example.model.KodanimaTheme
import com.example.model.LocalAppStrings
import com.example.model.RigBone
import com.example.model.RigSetup
import com.example.model.TimelineSymbolDefinition
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.OrangeAccent
import kotlin.math.roundToInt

/**
 * Floating 2D Rigging Inspector shared across Mobile & PC Animation 2D Editors.
 * Controls Auto-Mesh generation, Parent-Child bone hierarchy, Control Pins,
 * Rubber-Hose curvature, Dual-Quaternion Weight Painting Heatmap, and CS3 Symbol Swapping.
 */
@Composable
fun RigInspectorOverlay(
    rigSetups: List<RigSetup>,
    selectedRigId: String?,
    selectedBoneId: String?,
    currentTick: Int,
    symbols: List<TimelineSymbolDefinition>,
    selectedSymbolInstanceId: String?,
    isWeightPaintMode: Boolean,
    weightBrushValue: Float,
    weightBrushRadius: Float,
    theme: KodanimaTheme,
    onSelectRig: (String) -> Unit,
    onCreateAutoMesh: () -> Unit,
    onAddChildBone: (rigId: String, parentBone: RigBone?) -> Unit,
    onAddPin: (rigId: String, meshId: String) -> Unit,
    onSetCurvature: (rigId: String, boneId: String, curvature: Float) -> Unit,
    onSetInterpolationCurve: (rigId: String, boneId: String, curve: BoneInterpolationCurve) -> Unit,
    onToggleWeightPaint: (Boolean) -> Unit,
    onChangeWeightBrush: (value: Float, radius: Float) -> Unit,
    onResetWeights: (rigId: String, meshId: String) -> Unit,
    onSwapBoneSymbol: (rigId: String, boneId: String, symbolId: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val panelColor = Color(theme.panel)
    val textColor = Color(theme.text)
    val accentColor = Color(theme.accent)
    val activeRig = rigSetups.firstOrNull { it.id == selectedRigId } ?: rigSetups.firstOrNull()
    val activeBone = activeRig?.bones?.firstOrNull { it.id == selectedBoneId } ?: activeRig?.bones?.firstOrNull()
    val activeMesh = activeRig?.meshes?.firstOrNull()
    val activeTrackKf = remember(activeRig, activeBone, currentTick) {
        if (activeRig == null || activeBone == null) null
        else activeRig.tracks.firstOrNull { it.boneId == activeBone.id }
            ?.keyframes?.firstOrNull { it.tick == currentTick }
    }
    val curCurvature = activeTrackKf?.curvature ?: activeBone?.curvature ?: 0f
    val curCurveType = activeTrackKf?.curveType ?: BoneInterpolationCurve.EASE_IN_OUT
    val curSwapSymbolId = activeTrackKf?.attachedSymbolIdOverride
    var showSymbolSwapMenu by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .widthIn(min = 240.dp, max = 310.dp)
            .heightIn(max = 420.dp)
            .testTag("rig_inspector_panel"),
        shape = RoundedCornerShape(16.dp),
        color = panelColor.copy(alpha = 0.95f),
        border = BorderStroke(1.2.dp, accentColor.copy(alpha = 0.45f)),
        tonalElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .padding(10.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Hub,
                        contentDescription = null,
                        tint = CyanAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = strings.toolRigBonesLabel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "T${currentTick + 1}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = CyanAccent
                )
            }

            if (rigSetups.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rigSetups.forEachIndexed { idx, rig ->
                        val isSel = rig.id == activeRig?.id
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSel) accentColor.copy(alpha = 0.25f) else textColor.copy(alpha = 0.08f))
                                .border(1.dp, if (isSel) accentColor else textColor.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                                .clickable { onSelectRig(rig.id) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = rig.name.ifBlank { "Rig ${idx + 1}" },
                                fontSize = 11.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSel) accentColor else textColor
                            )
                        }
                    }
                }
            }

            Button(
                onClick = onCreateAutoMesh,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("rig_auto_mesh_btn"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyanAccent.copy(alpha = 0.2f),
                    contentColor = CyanAccent
                ),
                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.6f))
            ) {
                Icon(Icons.Default.AutoAwesomeMosaic, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (selectedSymbolInstanceId != null) "${strings.rigCreateAutoMeshLabel} (CS3)" else strings.rigCreateAutoMeshLabel,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (activeRig != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = { onAddChildBone(activeRig.id, activeBone) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("rig_add_child_bone_btn"),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = textColor, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = strings.rigAddChildBoneLabel,
                            fontSize = 11.sp,
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (activeMesh != null) {
                        OutlinedButton(
                            onClick = { onAddPin(activeRig.id, activeMesh.id) },
                            modifier = Modifier
                                .weight(0.8f)
                                .heightIn(min = 48.dp)
                                .testTag("rig_add_pin_btn"),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, OrangeAccent.copy(alpha = 0.6f))
                        ) {
                            Icon(Icons.Default.PushPin, contentDescription = null, tint = OrangeAccent, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "+ Pino",
                                fontSize = 11.sp,
                                color = OrangeAccent,
                                maxLines = 1
                            )
                        }
                    }
                }

                if (activeBone != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${strings.rigCurvatureLabel} (${activeBone.name})",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${curCurvature.roundToInt()}px",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = CyanAccent
                            )
                        }
                        Slider(
                            value = curCurvature.coerceIn(-220f, 220f),
                            onValueChange = { valCurv ->
                                onSetCurvature(activeRig.id, activeBone.id, valCurv)
                            },
                            valueRange = -220f..220f,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("rig_curvature_slider"),
                            colors = SliderDefaults.colors(
                                thumbColor = CyanAccent,
                                activeTrackColor = CyanAccent
                            )
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = strings.rigInterpolationLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = textColor.copy(alpha = 0.85f)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            BoneInterpolationCurve.entries.forEach { curve ->
                                val isSel = curve == curCurveType
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSel) NeonGreen.copy(alpha = 0.22f) else textColor.copy(alpha = 0.08f))
                                        .border(1.dp, if (isSel) NeonGreen else textColor.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
                                        .clickable { onSetInterpolationCurve(activeRig.id, activeBone.id, curve) }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                        .testTag("rig_curve_chip_${curve.id.lowercase()}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = curve.labelPt,
                                        fontSize = 10.sp,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSel) NeonGreen else textColor
                                    )
                                }
                            }
                        }
                    }

                    if (symbols.isNotEmpty()) {
                        Box {
                            val currentSwapName = symbols.firstOrNull { it.id == curSwapSymbolId }?.name ?: "Padrão"
                            OutlinedButton(
                                onClick = { showSymbolSwapMenu = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("rig_swap_symbol_btn"),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f))
                            ) {
                                Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = accentColor, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "${strings.rigSwapSymbolLabel}: $currentSwapName",
                                    fontSize = 11.sp,
                                    color = textColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            DropdownMenu(
                                expanded = showSymbolSwapMenu,
                                onDismissRequest = { showSymbolSwapMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Padrão (Original)") },
                                    onClick = {
                                        showSymbolSwapMenu = false
                                        onSwapBoneSymbol(activeRig.id, activeBone.id, null)
                                    }
                                )
                                symbols.forEach { sym ->
                                    DropdownMenuItem(
                                        text = { Text(sym.name) },
                                        onClick = {
                                            showSymbolSwapMenu = false
                                            onSwapBoneSymbol(activeRig.id, activeBone.id, sym.id)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                if (activeMesh != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Brush, contentDescription = null, tint = OrangeAccent, modifier = Modifier.size(16.dp))
                            Text(
                                text = strings.rigWeightPaintLabel,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = isWeightPaintMode,
                            onCheckedChange = onToggleWeightPaint,
                            modifier = Modifier.testTag("rig_weight_paint_toggle")
                        )
                    }

                    if (isWeightPaintMode) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Peso: ${(weightBrushValue * 100).roundToInt()}%", fontSize = 10.sp, color = textColor.copy(alpha = 0.85f))
                                Text("Raio: ${weightBrushRadius.roundToInt()}px", fontSize = 10.sp, color = textColor.copy(alpha = 0.85f))
                            }
                            Slider(
                                value = weightBrushValue.coerceIn(0f, 1f),
                                onValueChange = { onChangeWeightBrush(it, weightBrushRadius) },
                                valueRange = 0f..1f,
                                colors = SliderDefaults.colors(thumbColor = OrangeAccent, activeTrackColor = OrangeAccent)
                            )
                            Slider(
                                value = weightBrushRadius.coerceIn(16f, 200f),
                                onValueChange = { onChangeWeightBrush(weightBrushValue, it) },
                                valueRange = 16f..200f,
                                colors = SliderDefaults.colors(thumbColor = CyanAccent, activeTrackColor = CyanAccent)
                            )
                            OutlinedButton(
                                onClick = { onResetWeights(activeRig.id, activeMesh.id) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("rig_reset_weights_btn"),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.RestartAlt, contentDescription = null, tint = textColor, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.rigResetWeightsLabel, fontSize = 11.sp, color = textColor)
                            }
                        }
                    }
                }
            }
        }
    }
}
