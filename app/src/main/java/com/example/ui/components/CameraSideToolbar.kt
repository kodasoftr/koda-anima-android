package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.CenterFocusWeak
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CropLandscape
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.CameraToolAction
import com.example.model.CameraViewportNavTarget
import com.example.model.KodanimaTheme
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.OrangeAccent

/**
 * Barra lateral minimalista do Modo Câmera (2D Plano e Estúdio 3D Espacial).
 * Rail compacto só com ícones (alvos de toque de 48.dp, visual interno enxuto de 34.dp),
 * transições suaves de expansão/seleção/toque e todas as ferramentas acessíveis sem poluição visual.
 */
@Composable
fun CameraSideToolbar(
    selectedAction: CameraToolAction,
    is3DMode: Boolean,
    isSideView3D: Boolean,
    showCaptureFrame: Boolean,
    theme: KodanimaTheme,
    onSelectAction: (CameraToolAction) -> Unit,
    onAddOrUpdateKeyframe: () -> Unit,
    onConnectTwoKeyframes: () -> Unit,
    onToggleCaptureFrame: () -> Unit,
    onToggleSideView3D: () -> Unit,
    onResetCurrentKeyframe: () -> Unit,
    onCloseCameraMode: () -> Unit,
    cameraViewportNavTarget: CameraViewportNavTarget = CameraViewportNavTarget.CAMERA,
    onToggleViewportNavTarget: () -> Unit = {},
    onFocusSelected: () -> Unit = {},
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    isThreeWheels3DOpen: Boolean = false,
    onToggleThreeWheels3D: () -> Unit = {},
    isSplitNodesOpen: Boolean = false,
    onToggleSplitNodes: () -> Unit = {},
    isUvEditorOpen: Boolean = false,
    onOpenUvEditor: () -> Unit = {},
    isOutlinerOpen: Boolean = false,
    onToggleOutliner: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val panelColor = Color(theme.panel)
    val accentColor = Color(theme.accent)
    val textColor = Color(theme.text)
    val modeAccent = if (is3DMode) OrangeAccent else CyanAccent
    val hairline = textColor.copy(alpha = 0.10f)
    var isCollapsed by rememberSaveable { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = modifier
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        val maxDockHeight = (maxHeight - 16.dp).coerceAtLeast(180.dp)

        AnimatedContent(
            targetState = isCollapsed,
            transitionSpec = {
                (fadeIn(tween(180)) + scaleIn(initialScale = 0.90f, animationSpec = tween(200))) togetherWith
                    (fadeOut(tween(140)) + scaleOut(targetScale = 0.92f, animationSpec = tween(150)))
            },
            label = "camera_rail_collapse"
        ) { collapsed ->
            if (collapsed) {
                Surface(
                    color = panelColor.copy(alpha = 0.90f),
                    shape = RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(0.75.dp, modeAccent.copy(alpha = 0.35f)),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { isCollapsed = false }
                        .testTag("camera_side_toolbar_expand")
                        .semantics { contentDescription = "Expandir barra 3D" }
                ) {
                    Column(
                        modifier = Modifier
                            .width(42.dp)
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = modeAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (is3DMode) "3D" else "2D",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = textColor.copy(alpha = 0.9f)
                        )
                    }
                }
            } else {
                Surface(
                    color = panelColor.copy(alpha = 0.90f),
                    shape = RoundedCornerShape(16.dp),
                    border = androidx.compose.foundation.BorderStroke(0.75.dp, textColor.copy(alpha = 0.12f)),
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .heightIn(max = maxDockHeight)
                        .testTag("camera_side_toolbar")
                ) {
                    Column(
                        modifier = Modifier
                            .width(48.dp)
                            .padding(vertical = 4.dp)
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(0.dp)
                    ) {
                        // Compact collapse badge
                        Box(
                            modifier = Modifier
                                .size(width = 48.dp, height = 40.dp)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { isCollapsed = true }
                                .testTag("camera_side_toolbar_collapse")
                                .semantics { contentDescription = "Recolher barra 3D" },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                modifier = Modifier
                                    .width(36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(modeAccent.copy(alpha = 0.14f))
                                    .padding(vertical = 3.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ChevronLeft,
                                    contentDescription = null,
                                    tint = modeAccent,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (isSideView3D) "EST" else if (is3DMode) "3D" else "2D",
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = modeAccent,
                                    lineHeight = 9.sp
                                )
                            }
                        }

                        RailDivider(hairline)

                        // History
                        CameraRailIconBtn(
                            icon = Icons.AutoMirrored.Filled.Undo,
                            label = "Desfazer",
                            isSelected = false,
                            accent = accentColor,
                            textColor = textColor,
                            enabled = canUndo,
                            testTag = "cam_undo_btn",
                            onClick = { if (canUndo) onUndo() }
                        )
                        CameraRailIconBtn(
                            icon = Icons.AutoMirrored.Filled.Redo,
                            label = "Refazer",
                            isSelected = false,
                            accent = accentColor,
                            textColor = textColor,
                            enabled = canRedo,
                            testTag = "cam_redo_btn",
                            onClick = { if (canRedo) onRedo() }
                        )

                        RailDivider(hairline)

                        // Nav / Focus target
                        if (!isSideView3D) {
                            val isCanvasNav = cameraViewportNavTarget == CameraViewportNavTarget.CANVAS
                            CameraRailIconBtn(
                                icon = if (isCanvasNav) Icons.Default.CropLandscape else Icons.Default.CenterFocusWeak,
                                label = if (isCanvasNav) "Alvo: Canvas" else "Alvo: Câmera",
                                isSelected = true,
                                accent = if (isCanvasNav) NeonGreen else OrangeAccent,
                                textColor = textColor,
                                testTag = "cam_tool_nav_target",
                                onClick = onToggleViewportNavTarget
                            )
                        } else {
                            CameraRailIconBtn(
                                icon = Icons.Default.GpsFixed,
                                label = "Focar selecionado",
                                isSelected = false,
                                accent = NeonGreen,
                                textColor = NeonGreen,
                                testTag = "cam_tool_focus",
                                onClick = onFocusSelected
                            )
                        }

                        // Camera transform tools
                        CameraRailIconBtn(
                            icon = Icons.Default.OpenWith,
                            label = "Mover",
                            isSelected = selectedAction == CameraToolAction.PAN_2D,
                            accent = CyanAccent,
                            textColor = textColor,
                            testTag = "cam_tool_pan",
                            onClick = { onSelectAction(CameraToolAction.PAN_2D) }
                        )
                        CameraRailIconBtn(
                            icon = Icons.Default.ZoomIn,
                            label = "Zoom",
                            isSelected = selectedAction == CameraToolAction.ZOOM,
                            accent = CyanAccent,
                            textColor = textColor,
                            testTag = "cam_tool_zoom",
                            onClick = { onSelectAction(CameraToolAction.ZOOM) }
                        )
                        CameraRailIconBtn(
                            icon = Icons.Default.RotateRight,
                            label = "Girar",
                            isSelected = selectedAction == CameraToolAction.ROTATE_Z,
                            accent = CyanAccent,
                            textColor = textColor,
                            testTag = "cam_tool_rotate",
                            onClick = { onSelectAction(CameraToolAction.ROTATE_Z) }
                        )
                        CameraRailIconBtn(
                            icon = Icons.Default.CenterFocusWeak,
                            label = "Lente FOV",
                            isSelected = selectedAction == CameraToolAction.FOV_LENS,
                            accent = accentColor,
                            textColor = textColor,
                            testTag = "cam_tool_fov",
                            onClick = { onSelectAction(CameraToolAction.FOV_LENS) }
                        )

                        if (is3DMode) {
                            CameraRailIconBtn(
                                icon = Icons.Default.Explore,
                                label = "Órbita 3D",
                                isSelected = selectedAction == CameraToolAction.ORBIT_3D,
                                accent = OrangeAccent,
                                textColor = textColor,
                                testTag = "cam_tool_orbit",
                                onClick = { onSelectAction(CameraToolAction.ORBIT_3D) }
                            )

                            RailDivider(hairline)

                            // 3D Studio panels group (icon-only, compact)
                            CameraRailCustomBtn(
                                label = "3 Rodas (Textura, Shader e Pintura UV)",
                                isSelected = isThreeWheels3DOpen,
                                accent = if (isThreeWheels3DOpen) accentColor else OrangeAccent,
                                textColor = textColor,
                                testTag = "cam_three_wheels_btn",
                                onClick = onToggleThreeWheels3D
                            ) {
                                ThreeWheelsIcon(
                                    tint = textColor,
                                    accentColor = if (isThreeWheels3DOpen) accentColor else OrangeAccent,
                                    size = 18.dp
                                )
                            }

                            CameraRailIconBtn(
                                icon = Icons.Default.AccountTree,
                                label = "Editor de Nodes",
                                isSelected = isSplitNodesOpen,
                                accent = CyanAccent,
                                textColor = textColor,
                                testTag = "studio3d_split_nodes_btn",
                                onClick = onToggleSplitNodes
                            )
                            CameraRailIconBtn(
                                icon = Icons.Default.Grain,
                                label = "Malha UV",
                                isSelected = isUvEditorOpen,
                                accent = OrangeAccent,
                                textColor = textColor,
                                testTag = "studio3d_uv_editor_btn",
                                onClick = onOpenUvEditor
                            )
                            CameraRailIconBtn(
                                icon = Icons.Default.Layers,
                                label = "Hierarquia da Cena",
                                isSelected = isOutlinerOpen,
                                accent = NeonGreen,
                                textColor = textColor,
                                testTag = "studio3d_outliner_btn",
                                onClick = onToggleOutliner
                            )
                        }

                        RailDivider(hairline)
                        Spacer(modifier = Modifier.height(2.dp))

                        // Minimalist return-to-draw icon button
                        CameraRailIconBtn(
                            icon = Icons.Default.Edit,
                            label = "Voltar a Desenhar",
                            isSelected = true,
                            accent = NeonGreen,
                            textColor = NeonGreen,
                            testTag = "cam_tool_exit_draw",
                            onClick = onCloseCameraMode
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RailDivider(color: Color) {
    Box(
        modifier = Modifier
            .padding(vertical = 3.dp)
            .width(22.dp)
            .height(0.8.dp)
            .background(color)
    )
}

@Composable
private fun CameraRailIconBtn(
    icon: ImageVector,
    label: String,
    isSelected: Boolean,
    accent: Color,
    textColor: Color,
    enabled: Boolean = true,
    testTag: String,
    onClick: () -> Unit
) {
    val tintTarget = when {
        !enabled -> textColor.copy(alpha = 0.28f)
        isSelected -> accent
        else -> textColor.copy(alpha = 0.82f)
    }
    val tint by animateColorAsState(tintTarget, animationSpec = tween(160), label = "rail_tint")
    CameraRailCustomBtn(
        label = label,
        isSelected = isSelected && enabled,
        accent = accent,
        textColor = textColor,
        enabled = enabled,
        testTag = testTag,
        onClick = onClick
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun CameraRailCustomBtn(
    label: String,
    isSelected: Boolean,
    accent: Color,
    textColor: Color,
    enabled: Boolean = true,
    testTag: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.88f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.65f),
        label = "rail_press_scale"
    )
    val bgTarget = if (isSelected) accent.copy(alpha = 0.20f) else Color.Transparent
    val borderTarget = if (isSelected) accent.copy(alpha = 0.65f) else Color.Transparent
    val bg by animateColorAsState(bgTarget, animationSpec = tween(160), label = "rail_bg")
    val border by animateColorAsState(borderTarget, animationSpec = tween(160), label = "rail_border")

    Box(
        modifier = Modifier
            .size(width = 48.dp, height = 42.dp)
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .testTag(testTag)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(RoundedCornerShape(10.dp))
                .background(bg)
                .border(0.9.dp, border, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}
