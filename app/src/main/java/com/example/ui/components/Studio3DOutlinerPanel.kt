package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.runtime.mutableIntStateOf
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
 * Organized into 3 clean tabs: Cena (hierarchy & shading), Câmera (angles, FOV, lights),
 * and Gizmo (transform tools & axis locks), keeping every control reachable in 1 tap.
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
    var activeTab by remember { mutableIntStateOf(0) } // 0=Cena, 1=Câmera & Luz, 2=Gizmo
    val selectedObj = sceneObjects.firstOrNull {
        stageSelection.type == StageTargetType.OBJECT_3D && it.id == stageSelection.id
    }

    Surface(
        modifier = modifier
            .widthIn(min = 256.dp, max = 312.dp)
            .heightIn(max = 480.dp)
            .shadow(10.dp, RoundedCornerShape(16.dp))
            .testTag("studio3d_outliner_panel"),
        color = panelColor.copy(alpha = 0.96f),
        tonalElevation = 4.dp,
        border = BorderStroke(0.8.dp, textColor.copy(alpha = 0.14f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            // Compact Header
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
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Hierarquia 3D",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = textColor
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(40.dp)
                        .testTag("studio3d_outliner_close")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Fechar Hierarquia", tint = mutedColor, modifier = Modifier.size(17.dp))
                }
            }

            // Sleek 3-Tab Segmented Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(bgColor.copy(alpha = 0.55f))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                val tabs = listOf(0 to "Cena", 1 to "Câmera", 2 to "Gizmo")
                tabs.forEach { (idx, label) ->
                    val sel = activeTab == idx
                    val tabBg by animateColorAsState(
                        if (sel) accent.copy(alpha = 0.22f) else Color.Transparent,
                        animationSpec = tween(150),
                        label = "outliner_tab_bg"
                    )
                    val tabFg by animateColorAsState(
                        if (sel) accent else textColor.copy(alpha = 0.78f),
                        animationSpec = tween(150),
                        label = "outliner_tab_fg"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(tabBg)
                            .clickable { activeTab = idx }
                            .padding(vertical = 6.dp)
                            .testTag("outliner_tab_$idx"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontSize = 10.5.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            color = tabFg,
                            maxLines = 1
                        )
                    }
                }
            }

            // Tab Content (scrollable + animated)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = { fadeIn(tween(170)) togetherWith fadeOut(tween(120)) },
                    label = "outliner_tab_content"
                ) { currentTab ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        when (currentTab) {
                    0 -> {
                        // TAB 0: CENA (Hierarchy + 2D layers + Shading + Selected Object Light)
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

                        // 2D Layers in 3D Stage Space
                        if (layers2D.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "CAMADAS 2D NO PALCO (${layers2D.size})",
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

                        // Selected Object Inspector Light
                        if (selectedObj != null) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(bgColor.copy(alpha = 0.5f))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Default.LightMode, contentDescription = null, tint = OrangeAccent, modifier = Modifier.size(14.dp))
                                    Text(
                                        text = "Luz do Objeto (${selectedObj.name})",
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
                                    colors = SliderDefaults.colors(thumbColor = OrangeAccent, activeTrackColor = OrangeAccent)
                                )
                                Slider(
                                    value = selectedObj.light.ambient.coerceIn(0.05f, 0.9f),
                                    onValueChange = { v ->
                                        onUpdateObject(selectedObj.id, false) { o ->
                                            o.copy(light = o.light.copy(ambient = v))
                                        }
                                    },
                                    valueRange = 0.05f..0.9f,
                                    colors = SliderDefaults.colors(thumbColor = CyanAccent, activeTrackColor = CyanAccent)
                                )
                            }
                        }
                    }

                    1 -> {
                        // TAB 1: CÂMERA & LUZ
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "ÂNGULOS RÁPIDOS (7 PRESETS)",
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

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(bgColor.copy(alpha = 0.45f))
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
                                    fontSize = 11.sp,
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
                                modifier = Modifier.testTag("outliner_fov_slider")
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

                        // Scene Global Lighting
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(bgColor.copy(alpha = 0.45f))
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
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = textColor
                                )
                            }
                            Slider(
                                value = cameraSettings.directionalLightIntensity.coerceIn(0f, 3f),
                                onValueChange = { onUpdateStageLighting(null, it, null, null) },
                                valueRange = 0f..3f,
                                colors = SliderDefaults.colors(thumbColor = OrangeAccent, activeTrackColor = OrangeAccent),
                                modifier = Modifier.testTag("outliner_scene_dir_light_slider")
                            )
                            Slider(
                                value = cameraSettings.ambientLightIntensity.coerceIn(0f, 1.5f),
                                onValueChange = { onUpdateStageLighting(it, null, null, null) },
                                valueRange = 0f..1.5f,
                                colors = SliderDefaults.colors(thumbColor = CyanAccent, activeTrackColor = CyanAccent),
                                modifier = Modifier.testTag("outliner_scene_amb_light_slider")
                            )
                        }
                    }

                    else -> {
                        // TAB 2: GIZMO & TRAVA DE EIXO
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "FERRAMENTA DE TRANSFORMAÇÃO",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = mutedColor
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinerChip(
                                    label = "Mover",
                                    selected = activeGizmoMode == 1,
                                    accent = OrangeAccent,
                                    textColor = textColor,
                                    bgColor = bgColor,
                                    testTag = "outliner_gizmo_move",
                                    onClick = { onSelectGizmoMode(if (activeGizmoMode == 1) 0 else 1) },
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinerChip(
                                    label = "Girar",
                                    selected = activeGizmoMode == 2,
                                    accent = OrangeAccent,
                                    textColor = textColor,
                                    bgColor = bgColor,
                                    testTag = "outliner_gizmo_rotate",
                                    onClick = { onSelectGizmoMode(if (activeGizmoMode == 2) 0 else 2) },
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinerChip(
                                    label = "Escalar",
                                    selected = activeGizmoMode == 3,
                                    accent = OrangeAccent,
                                    textColor = textColor,
                                    bgColor = bgColor,
                                    testTag = "outliner_gizmo_scale",
                                    onClick = { onSelectGizmoMode(if (activeGizmoMode == 3) 0 else 3) },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Text(
                                text = "TRAVA DE EIXO",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = mutedColor
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                                        onClick = { onSelectAxisLock(axisId) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            Text(
                                text = "Dica: toque em um objeto na aba Cena para mover, girar ou escalar usando os eixos coloridos (X vermelho, Y verde, Z azul).",
                                fontSize = 10.sp,
                                color = mutedColor,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bgColor.copy(alpha = 0.4f))
                                    .padding(10.dp)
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

@Composable
private fun OutlinerChip(
    label: String,
    selected: Boolean,
    accent: Color,
    textColor: Color,
    bgColor: Color,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val chipBg by animateColorAsState(
        if (selected) accent.copy(alpha = 0.22f) else bgColor.copy(alpha = 0.48f),
        animationSpec = tween(150),
        label = "outliner_chip_bg"
    )
    val chipFg by animateColorAsState(
        if (selected) accent else textColor.copy(alpha = 0.9f),
        animationSpec = tween(150),
        label = "outliner_chip_fg"
    )
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(chipBg)
            .clickable { onClick() }
            .padding(horizontal = 9.dp, vertical = 5.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = chipFg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
