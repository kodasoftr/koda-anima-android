package com.example.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.Mesh3DImporter
import com.example.model.Camera3DSettings
import com.example.model.KodanimaTheme
import com.example.model.Layer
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
 * Lists Scene Camera, 7 Quick Camera Presets (Frente/Costas/Esq/Dir/Topo/Persp/Câmera),
 * FOV & Orbit Inertia, Scene Ambient/Directional Lights, Gizmos & Axis Locks, Shading,
 * 2D Layers in 3D space, and 3D Objects with Lock, Parenting, Visibility & Material Lights.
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
    layers2D: List<Layer> = emptyList(),
    cameraSettings: Camera3DSettings = Camera3DSettings(),
    activeCameraFov: Float = 50f,
    onChangeCameraFov: (Float) -> Unit = {},
    onToggleOrbitInertia: () -> Unit = {},
    onToggleFloorGrid: () -> Unit = {},
    onUpdateStageLighting: (ambient: Float?, directional: Float?, azimuth: Float?, elevation: Float?) -> Unit = { _, _, _, _ -> },
    onToggleObjectLock: (String) -> Unit = {},
    onSetObjectParent: (String, String?) -> Unit = { _, _ -> },
    onAddCameraKeyframe: () -> Unit = {},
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
            .widthIn(min = 264.dp, max = 324.dp)
            .heightIn(max = 520.dp)
            .shadow(16.dp, RoundedCornerShape(20.dp))
            .testTag("studio3d_outliner_panel"),
        color = panelColor.copy(alpha = 0.94f),
        tonalElevation = 6.dp,
        shape = RoundedCornerShape(20.dp)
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
                        text = "Estúdio 3D & Hierarquia",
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

            // Quick Camera Views (7 presets: Frente, Costas, Esq, Dir, Topo, Persp, Câmera)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "CÂMERA RÁPIDA (7 ÂNGULOS)",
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

            // Camera Lens FOV, Orbit Inertia, Floor Grid & Keyframe
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(bgColor.copy(alpha = 0.42f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Lente FOV: ${activeCameraFov.roundToInt()}°",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = textColor
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinerChip(
                            label = if (cameraSettings.showFloorGrid) "Grade On" else "Grade Off",
                            selected = cameraSettings.showFloorGrid,
                            accent = CyanAccent,
                            textColor = textColor,
                            bgColor = panelColor,
                            testTag = "outliner_floor_grid_toggle",
                            onClick = onToggleFloorGrid
                        )
                        OutlinerChip(
                            label = "+ Chave",
                            selected = true,
                            accent = NeonGreen,
                            textColor = textColor,
                            bgColor = panelColor,
                            testTag = "outliner_add_cam_kf",
                            onClick = onAddCameraKeyframe
                        )
                    }
                }
                Slider(
                    value = activeCameraFov.coerceIn(18f, 120f),
                    onValueChange = onChangeCameraFov,
                    valueRange = 18f..120f,
                    colors = SliderDefaults.colors(thumbColor = CyanAccent, activeTrackColor = CyanAccent),
                    modifier = Modifier
                        .height(28.dp)
                        .testTag("outliner_fov_slider")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Inércia Orbital Suave",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = textColor
                    )
                    Switch(
                        checked = cameraSettings.orbitInertiaEnabled,
                        onCheckedChange = { onToggleOrbitInertia() },
                        colors = SwitchDefaults.colors(checkedThumbColor = NeonGreen, checkedTrackColor = NeonGreen.copy(alpha = 0.35f)),
                        modifier = Modifier.testTag("outliner_orbit_inertia_switch")
                    )
                }
            }

            // Transform Gizmos (Mover, Girar, Escalar) + Axis Locks
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "GIZMO 3D & TRAVA DE EIXO",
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

            // Scene Global Lighting (Ambient & Directional)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(bgColor.copy(alpha = 0.42f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Default.LightMode, contentDescription = null, tint = OrangeAccent, modifier = Modifier.size(14.dp))
                    Text(
                        text = "Luz da Cena: Sol ${(cameraSettings.directionalLightIntensity * 100).roundToInt()}% • Amb ${(cameraSettings.ambientLightIntensity * 100).roundToInt()}%",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = textColor
                    )
                }
                Slider(
                    value = cameraSettings.directionalLightIntensity.coerceIn(0f, 3f),
                    onValueChange = { onUpdateStageLighting(null, it, null, null) },
                    valueRange = 0f..3f,
                    colors = SliderDefaults.colors(thumbColor = OrangeAccent, activeTrackColor = OrangeAccent),
                    modifier = Modifier
                        .height(26.dp)
                        .testTag("outliner_scene_dir_light_slider")
                )
                Slider(
                    value = cameraSettings.ambientLightIntensity.coerceIn(0f, 1.5f),
                    onValueChange = { onUpdateStageLighting(it, null, null, null) },
                    valueRange = 0f..1.5f,
                    colors = SliderDefaults.colors(thumbColor = CyanAccent, activeTrackColor = CyanAccent),
                    modifier = Modifier
                        .height(26.dp)
                        .testTag("outliner_scene_amb_light_slider")
                )
            }

            // Scene Hierarchy Items (Camera + 3D Objects with Lock/Parenting + 2D Layers in 3D space)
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
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (camSelected) CyanAccent.copy(alpha = 0.22f) else bgColor.copy(alpha = 0.45f))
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
                        val parentName = sceneObjects.firstOrNull { it.id == obj.parentId }?.name
                        var showParentMenu by remember(obj.id) { mutableStateOf(false) }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSelected) OrangeAccent.copy(alpha = 0.20f) else bgColor.copy(alpha = 0.45f))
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
                                        text = buildString {
                                            append("$subCount malha(s) • ${obj.shaderMode.labelPt}")
                                            if (hasPbr) append(" • PBR")
                                            if (!parentName.isNullOrBlank()) append(" • Pai: $parentName")
                                        },
                                        fontSize = 9.sp,
                                        color = mutedColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Box {
                                    IconButton(
                                        onClick = { showParentMenu = true },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("outliner_parent_${obj.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Link,
                                            contentDescription = "Definir objeto pai",
                                            tint = if (obj.parentId != null) CyanAccent else mutedColor,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showParentMenu,
                                        onDismissRequest = { showParentMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Sem Pai (Raiz)") },
                                            onClick = {
                                                showParentMenu = false
                                                onSetObjectParent(obj.id, null)
                                            }
                                        )
                                        sceneObjects.filter { it.id != obj.id }.forEach { candidate ->
                                            DropdownMenuItem(
                                                text = { Text("Pai: ${candidate.name}") },
                                                onClick = {
                                                    showParentMenu = false
                                                    onSetObjectParent(obj.id, candidate.id)
                                                }
                                            )
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = { onToggleObjectLock(obj.id) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("outliner_lock_${obj.id}")
                                ) {
                                    Icon(
                                        imageVector = if (obj.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                        contentDescription = if (obj.isLocked) "Destravar objeto" else "Travar objeto",
                                        tint = if (obj.isLocked) OrangeAccent else mutedColor,
                                        modifier = Modifier.size(16.dp)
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

            // 2D Layers in 3D Stage Space
            if (layers2D.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "CAMADAS 2D NO PALCO 3D (${layers2D.size})",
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
                        layers2D.forEach { layer ->
                            val isLayerSel = stageSelection.type == StageTargetType.LAYER && stageSelection.id == layer.id
                            OutlinerChip(
                                label = layer.name.ifBlank { "Camada" },
                                selected = isLayerSel,
                                accent = CyanAccent,
                                textColor = textColor,
                                bgColor = bgColor,
                                testTag = "outliner_layer_${layer.id}",
                                onClick = { onSelectTarget(StageSelection(StageTargetType.LAYER, layer.id)) }
                            )
                        }
                    }
                }
            }

            // Studio Light Quick Controls for Selected Object
            if (selectedObj != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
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
            .minimumInteractiveComponentSize()
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) accent.copy(alpha = 0.24f) else bgColor.copy(alpha = 0.48f))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) accent else textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
