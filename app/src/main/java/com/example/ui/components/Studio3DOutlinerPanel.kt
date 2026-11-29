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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.Mesh3DImporter
import com.example.model.KodanimaTheme
import com.example.model.SceneObject3D
import com.example.model.StageCameraPreset
import com.example.model.StageSelection
import com.example.model.StageShadingMode
import com.example.model.StageTargetType
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.OrangeAccent
import kotlin.math.roundToInt

/**
 * Blender-inspired Outliner / Scene Hierarchy panel for Kodanima 3D Studio.
 * Lists Scene Camera, Quick Camera Presets (Frente/Topo/Lado/Perspectiva),
 * Transform Gizmo modes (Mover/Girar/Escalar + Eixo X/Y/Z), Shading modes,
 * imported 3D Objects, sub-meshes/PBR materials, visibility toggles, and lighting sliders.
 */
@Composable
fun Studio3DOutlinerPanel(
    sceneObjects: List<SceneObject3D>,
    stageSelection: StageSelection,
    shadingMode: StageShadingMode,
    activeGizmoMode: Int,
    activeAxisLock: Int,
    theme: KodanimaTheme,
    onSelectTarget: (StageSelection) -> Unit,
    onToggleObjectVisibility: (String) -> Unit,
    onUpdateObject: (String, Boolean, (SceneObject3D) -> SceneObject3D) -> Unit,
    onSelectShadingMode: (StageShadingMode) -> Unit,
    onSelectCameraPreset: (StageCameraPreset) -> Unit,
    onSelectGizmoMode: (Int) -> Unit,
    onSelectAxisLock: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val panelColor = Color(theme.panel)
    val bgColor = Color(theme.bg)
    val accent = Color(theme.accent)
    val textColor = Color(theme.text)
    val mutedColor = textColor.copy(alpha = 0.65f)
    val selectedObj = sceneObjects.firstOrNull {
        stageSelection.type == StageTargetType.OBJECT_3D && it.id == stageSelection.id
    }

    Surface(
        modifier = modifier
            .widthIn(min = 250.dp, max = 310.dp)
            .heightIn(max = 480.dp)
            .shadow(14.dp, RoundedCornerShape(16.dp))
            .testTag("studio3d_outliner_panel"),
        color = panelColor.copy(alpha = 0.96f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        imageVector = Icons.Default.AccountTree,
                        contentDescription = "Outliner 3D",
                        tint = CyanAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Hierarquia da Cena",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = textColor
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("studio3d_outliner_close")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Fechar Hierarquia", tint = mutedColor)
                }
            }

            // Quick Camera Views (Frente, Topo, Lado, Perspectiva)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "CÂMERA RÁPIDA",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = mutedColor
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    StageCameraPreset.entries.forEach { preset ->
                        OutlinerChip(
                            label = preset.labelPt,
                            selected = false,
                            accent = CyanAccent,
                            textColor = textColor,
                            bgColor = bgColor,
                            testTag = "cam_preset_${preset.name.lowercase()}",
                            onClick = { onSelectCameraPreset(preset) }
                        )
                    }
                }
            }

            // Transform Gizmos (Mover, Girar, Escalar) + Axis Locks
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "GIZMO 3D & EIXO",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = mutedColor
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    OutlinerChip(
                        label = "Mover",
                        selected = activeGizmoMode == 1,
                        accent = OrangeAccent,
                        textColor = textColor,
                        bgColor = bgColor,
                        testTag = "outliner_gizmo_move",
                        onClick = { onSelectGizmoMode(if (activeGizmoMode == 1) 0 else 1) }
                    )
                    OutlinerChip(
                        label = "Girar",
                        selected = activeGizmoMode == 2,
                        accent = OrangeAccent,
                        textColor = textColor,
                        bgColor = bgColor,
                        testTag = "outliner_gizmo_rotate",
                        onClick = { onSelectGizmoMode(if (activeGizmoMode == 2) 0 else 2) }
                    )
                    OutlinerChip(
                        label = "Escalar",
                        selected = activeGizmoMode == 3,
                        accent = OrangeAccent,
                        textColor = textColor,
                        bgColor = bgColor,
                        testTag = "outliner_gizmo_scale",
                        onClick = { onSelectGizmoMode(if (activeGizmoMode == 3) 0 else 3) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    listOf(0 to "Livre", 1 to "X", 2 to "Y", 3 to "Z").forEach { (axisId, label) ->
                        val axisColor = when (axisId) {
                            1 -> Color(0xFFFF5252)
                            2 -> NeonGreen
                            3 -> CyanAccent
                            else -> accent
                        }
                        OutlinerChip(
                            label = label,
                            selected = activeAxisLock == axisId,
                            accent = axisColor,
                            textColor = textColor,
                            bgColor = bgColor,
                            testTag = "outliner_axis_$axisId",
                            onClick = { onSelectAxisLock(axisId) }
                        )
                    }
                }
            }

            // Shading Modes
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "SHADING",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = mutedColor
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    StageShadingMode.entries.forEach { mode ->
                        OutlinerChip(
                            label = mode.labelPt,
                            selected = shadingMode == mode,
                            accent = NeonGreen,
                            textColor = textColor,
                            bgColor = bgColor,
                            testTag = "outliner_shading_${mode.name.lowercase()}",
                            onClick = { onSelectShadingMode(mode) }
                        )
                    }
                }
            }

            // Scene Hierarchy Items (Camera + Objects & Sub-meshes)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "OBJETOS & CÂMERA (${sceneObjects.size})",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = mutedColor
                )

                val camSelected = stageSelection.type == StageTargetType.CAMERA
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (camSelected) CyanAccent.copy(alpha = 0.2f) else bgColor.copy(alpha = 0.45f))
                        .border(
                            1.dp,
                            if (camSelected) CyanAccent else textColor.copy(alpha = 0.14f),
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelectTarget(StageSelection(StageTargetType.CAMERA, "camera")) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("outliner_camera_item"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Videocam, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Câmera Principal",
                        fontSize = 11.5.sp,
                        fontWeight = if (camSelected) FontWeight.Bold else FontWeight.Medium,
                        color = textColor,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (sceneObjects.isEmpty()) {
                    Text(
                        text = "Nenhum modelo 3D na cena.",
                        fontSize = 11.sp,
                        color = mutedColor,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                } else {
                    sceneObjects.forEach { obj ->
                        val isSelected = stageSelection.type == StageTargetType.OBJECT_3D && stageSelection.id == obj.id
                        val cachedScene = Mesh3DImporter.getOrLoadMesh(obj.meshAssetPath)
                        val subCount = cachedScene?.subMeshes?.size ?: 1
                        val hasPbr = cachedScene?.subMeshes?.any {
                            it.normalPixels != null || it.roughnessPixels != null || it.metallicPixels != null
                        } == true
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) OrangeAccent.copy(alpha = 0.18f) else bgColor.copy(alpha = 0.45f))
                                .border(
                                    1.dp,
                                    if (isSelected) OrangeAccent else textColor.copy(alpha = 0.14f),
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { onSelectTarget(StageSelection(StageTargetType.OBJECT_3D, obj.id)) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("outliner_obj_${obj.id}")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.ViewInAr,
                                    contentDescription = null,
                                    tint = if (isSelected) OrangeAccent else textColor.copy(alpha = 0.8f),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = obj.name.ifBlank { "Objeto 3D" },
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = textColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$subCount malha(s) • ${obj.shaderMode.labelPt}" + if (hasPbr) " • PBR" else "",
                                        fontSize = 9.sp,
                                        color = mutedColor,
                                        maxLines = 1
                                    )
                                }
                                IconButton(
                                    onClick = { onToggleObjectVisibility(obj.id) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("outliner_vis_${obj.id}")
                                ) {
                                    Icon(
                                        imageVector = if (obj.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                        contentDescription = if (obj.isVisible) "Ocultar objeto" else "Exibir objeto",
                                        tint = if (obj.isVisible) NeonGreen else mutedColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Studio Light Quick Controls for Selected Object
            if (selectedObj != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(bgColor.copy(alpha = 0.5f))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Default.LightMode, contentDescription = null, tint = OrangeAccent, modifier = Modifier.size(14.dp))
                        Text(
                            text = "Iluminação (${selectedObj.name})",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = textColor
                        )
                    }
                    Text(
                        text = "Intensidade: ${(selectedObj.light.intensity * 100).roundToInt()}%  •  Ambiente: ${(selectedObj.light.ambient * 100).roundToInt()}%",
                        fontSize = 9.5.sp,
                        color = mutedColor
                    )
                    Slider(
                        value = selectedObj.light.intensity.coerceIn(0.1f, 3.0f),
                        onValueChange = { v ->
                            onUpdateObject(selectedObj.id, false) { o ->
                                o.copy(light = o.light.copy(intensity = v))
                            }
                        },
                        valueRange = 0.1f..3.0f,
                        colors = SliderDefaults.colors(thumbColor = OrangeAccent, activeTrackColor = OrangeAccent),
                        modifier = Modifier.height(28.dp)
                    )
                    Slider(
                        value = selectedObj.light.ambient.coerceIn(0.05f, 0.9f),
                        onValueChange = { v ->
                            onUpdateObject(selectedObj.id, false) { o ->
                                o.copy(light = o.light.copy(ambient = v))
                            }
                        },
                        valueRange = 0.05f..0.9f,
                        colors = SliderDefaults.colors(thumbColor = CyanAccent, activeTrackColor = CyanAccent),
                        modifier = Modifier.height(28.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun OutlinerChip(
    label: String,
    selected: Boolean,
    accent: Color,
    textColor: Color,
    bgColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) accent.copy(alpha = 0.24f) else bgColor.copy(alpha = 0.45f))
            .border(
                width = if (selected) 1.2.dp else 0.7.dp,
                color = if (selected) accent else textColor.copy(alpha = 0.18f),
                shape = RoundedCornerShape(8.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 9.dp, vertical = 6.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) accent else textColor
        )
    }
}
