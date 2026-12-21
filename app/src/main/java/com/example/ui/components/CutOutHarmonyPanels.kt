package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.WorkspaceAndCutOutEngine
import com.example.model.AnimationProject
import com.example.model.CutOutDeformerType
import com.example.model.HarmonyNodeType
import com.example.model.HarmonyWorkspaceState
import kotlin.math.roundToInt

/**
 * Interactive Toon Boom Harmony-style Node View compositor graph.
 * Users can drag nodes freely, toggle enabled/disabled, add Peg/Effect/Cutter/Composite nodes,
 * and wire source -> target cables visually.
 */
@Composable
fun HarmonyNodeViewPanel(
    state: HarmonyWorkspaceState,
    panelColor: Color,
    accentColor: Color,
    textColor: Color,
    onUpdateState: (HarmonyWorkspaceState) -> Unit,
    modifier: Modifier = Modifier
) {
    var connectSourceId by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(panelColor)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Node View", color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(
                text = if (connectSourceId != null) "Toque no destino" else "${state.nodes.size} nós",
                color = if (connectSourceId != null) Color(0xFFFFD166) else textColor.copy(alpha = 0.65f),
                fontSize = 10.sp
            )
        }

        // Quick Add Node bar (Peg, Cutter, Glow, Blur, Colour-Card, Composite)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                HarmonyNodeType.PEG,
                HarmonyNodeType.CUTTER,
                HarmonyNodeType.EFFECT_GLOW,
                HarmonyNodeType.EFFECT_BLUR,
                HarmonyNodeType.COLOUR_CARD,
                HarmonyNodeType.COMPOSITE
            ).forEach { nodeType ->
                val chipColor = Color(nodeType.colorArgb)
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(6.dp))
                        .background(chipColor.copy(alpha = 0.2f))
                        .border(1.dp, chipColor.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                        .clickable { onUpdateState(WorkspaceAndCutOutEngine.addNode(state, nodeType)) }
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                        .testTag("harmony_add_node_${nodeType.id}")
                ) {
                    Text("+ ${nodeType.shortLabel}", color = chipColor, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF1E1E1E))
                .border(1.dp, Color(0xFF4B4B4B), RoundedCornerShape(10.dp))
        ) {
            val density = LocalDensity.current
            val areaW = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
            val areaH = with(density) { maxHeight.toPx().coerceAtLeast(1f) }

            // Subtle grid & bezier connection cables
            Canvas(modifier = Modifier.fillMaxSize()) {
                val step = 32f
                var gx = step
                while (gx < size.width) {
                    drawLine(Color.White.copy(alpha = 0.04f), Offset(gx, 0f), Offset(gx, size.height), 1f)
                    gx += step
                }
                var gy = step
                while (gy < size.height) {
                    drawLine(Color.White.copy(alpha = 0.04f), Offset(0f, gy), Offset(size.width, gy), 1f)
                    gy += step
                }
                val byId = state.nodes.associateBy { it.id }
                state.nodes.forEach { target ->
                    val tx = target.x * size.width
                    val ty = target.y * size.height - 14f
                    target.inputNodeIds.forEach { srcId ->
                        val src = byId[srcId] ?: return@forEach
                        val sx = src.x * size.width
                        val sy = src.y * size.height + 14f
                        val midY = (sy + ty) * 0.5f
                        val path = Path().apply {
                            moveTo(sx, sy)
                            cubicTo(sx, midY, tx, midY, tx, ty)
                        }
                        val wireColor = if (src.enabled && target.enabled) Color(src.type.colorArgb) else Color.Gray.copy(alpha = 0.45f)
                        drawPath(path, color = wireColor, style = Stroke(width = 2.5f))
                    }
                }
            }

            // Draggable Node pills
            state.nodes.forEach { node ->
                val nodeColor = Color(node.type.colorArgb)
                val isSource = connectSourceId == node.id
                val px = (node.x * areaW).roundToInt() - 48
                val py = (node.y * areaH).roundToInt() - 18
                var dragX by remember(node.id, node.x) { mutableFloatStateOf(node.x) }
                var dragY by remember(node.id, node.y) { mutableFloatStateOf(node.y) }

                Surface(
                    modifier = Modifier
                        .offset { IntOffset(px.coerceAtLeast(0), py.coerceAtLeast(0)) }
                        .pointerInput(node.id, areaW, areaH) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                dragX = (dragX + dragAmount.x / areaW).coerceIn(0.08f, 0.92f)
                                dragY = (dragY + dragAmount.y / areaH).coerceIn(0.08f, 0.92f)
                                onUpdateState(WorkspaceAndCutOutEngine.moveNode(state, node.id, dragX, dragY))
                            }
                        }
                        .clip(RoundedCornerShape(6.dp))
                        .border(
                            width = if (isSource) 2.dp else 1.2.dp,
                            color = if (isSource) Color(0xFFFFD166) else nodeColor.copy(alpha = if (node.enabled) 0.9f else 0.35f),
                            shape = RoundedCornerShape(6.dp)
                        )
                        .clickable {
                            val src = connectSourceId
                            if (src == null) {
                                onUpdateState(WorkspaceAndCutOutEngine.toggleNodeEnabled(state, node.id))
                            } else {
                                onUpdateState(WorkspaceAndCutOutEngine.connectNodes(state, src, node.id))
                                connectSourceId = null
                            }
                        },
                    color = if (node.enabled) Color(0xFF2F2F2F) else Color(0xFF222222)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (node.enabled) nodeColor else Color.Gray)
                        )
                        Text(
                            text = node.label,
                            color = if (node.enabled) Color.White else Color.Gray,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            Icons.Default.Link,
                            contentDescription = "Conectar nó",
                            tint = if (isSource) Color(0xFFFFD166) else Color.White.copy(alpha = 0.6f),
                            modifier = Modifier
                                .size(13.dp)
                                .clickable {
                                    connectSourceId = if (connectSourceId == node.id) null else node.id
                                }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Toon Boom Harmony-style Exposure Sheet (Xsheet) showing frame index, drawing name,
 * hold count adjustment, active Drawing Substitution, and stroke count.
 */
@Composable
fun HarmonyXsheetPanel(
    project: AnimationProject,
    state: HarmonyWorkspaceState,
    currentFrameIndex: Int,
    panelColor: Color,
    accentColor: Color,
    textColor: Color,
    onSelectFrame: (Int) -> Unit,
    onSetHoldFrames: (Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = remember(project.frames, state.substitutions) {
        WorkspaceAndCutOutEngine.buildXsheetRows(project, state)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(panelColor)
            .padding(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(accentColor.copy(alpha = 0.16f), RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Q#", color = accentColor, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(30.dp))
            Text("Desenho", color = accentColor, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("Subst.", color = accentColor, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(64.dp))
            Text("Hold", color = accentColor, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(74.dp))
        }
        Spacer(modifier = Modifier.height(4.dp))
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            items(rows, key = { it.frameIndex }) { row ->
                val selected = row.frameIndex == currentFrameIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (selected) accentColor.copy(alpha = 0.25f) else textColor.copy(alpha = 0.04f))
                        .border(
                            width = if (selected) 1.dp else 0.dp,
                            color = if (selected) accentColor else Color.Transparent,
                            shape = RoundedCornerShape(6.dp)
                        )
                        .clickable { onSelectFrame(row.frameIndex) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${row.frameIndex + 1}", color = textColor, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(30.dp))
                    Text("${row.exposureLabel} (${row.strokeCount})", color = textColor.copy(alpha = 0.9f), fontSize = 10.sp, modifier = Modifier.weight(1f), maxLines = 1)
                    Text(row.substitutionCode, color = accentColor, fontSize = 9.5.sp, modifier = Modifier.width(64.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(
                        modifier = Modifier.width(74.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(textColor.copy(alpha = 0.1f))
                                .clickable { onSetHoldFrames(row.frameIndex, (row.holdCount - 1).coerceAtLeast(1)) },
                            contentAlignment = Alignment.Center
                        ) { Text("-", color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        Text("${row.holdCount}s", color = textColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(textColor.copy(alpha = 0.1f))
                                .clickable { onSetHoldFrames(row.frameIndex, (row.holdCount + 1).coerceAtMost(12)) },
                            contentAlignment = Alignment.Center
                        ) { Text("+", color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}

/**
 * Toon Boom Harmony Pegs Hierarchy & Deformers panel (Add Peg, Reset Transform,
 * Offset/Rotation/Scale/Z-Depth, and Bone/Curve/Envelope/Mesh deformers).
 */
@Composable
fun HarmonyPegsAndDeformersPanel(
    state: HarmonyWorkspaceState,
    panelColor: Color,
    accentColor: Color,
    textColor: Color,
    onUpdateState: (HarmonyWorkspaceState) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedPegId by remember(state.pegs.size) {
        mutableStateOf(state.pegs.firstOrNull()?.id)
    }
    val selectedPeg = state.pegs.firstOrNull { it.id == selectedPegId } ?: state.pegs.firstOrNull()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(panelColor)
            .verticalScroll(rememberScrollState())
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Pegs (Ctrl+P)", color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Button(
                onClick = {
                    val updated = WorkspaceAndCutOutEngine.addPeg(state, "Peg_${state.pegs.size + 1}-P", selectedPeg?.id)
                    onUpdateState(updated)
                    selectedPegId = updated.pegs.lastOrNull()?.id
                },
                colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                modifier = Modifier.height(34.dp).testTag("harmony_add_peg_btn")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(3.dp))
                Text("Peg", fontSize = 10.sp)
            }
        }

        // Peg hierarchy list
        state.pegs.forEach { peg ->
            val depth = if (peg.parentId == null) 0 else 1
            val isSel = peg.id == selectedPeg?.id
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = (depth * 14).dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isSel) accentColor.copy(alpha = 0.25f) else textColor.copy(alpha = 0.05f))
                    .border(if (isSel) 1.dp else 0.dp, accentColor, RoundedCornerShape(6.dp))
                    .clickable { selectedPegId = peg.id }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(peg.name, color = textColor, fontSize = 11.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal)
                IconButton(
                    onClick = { onUpdateState(WorkspaceAndCutOutEngine.resetPegTransform(state, peg.id)) }
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = "Resetar Peg", tint = accentColor, modifier = Modifier.size(16.dp))
                }
            }
        }

        if (selectedPeg != null) {
            Text("Transform: ${selectedPeg.name}", color = accentColor, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            LabeledMiniSlider("Pos X (${selectedPeg.offsetX.roundToInt()})", selectedPeg.offsetX, -200f..200f, accentColor, textColor) {
                onUpdateState(WorkspaceAndCutOutEngine.updatePeg(state, selectedPeg.id) { p -> p.copy(offsetX = it) })
            }
            LabeledMiniSlider("Pos Y (${selectedPeg.offsetY.roundToInt()})", selectedPeg.offsetY, -200f..200f, accentColor, textColor) {
                onUpdateState(WorkspaceAndCutOutEngine.updatePeg(state, selectedPeg.id) { p -> p.copy(offsetY = it) })
            }
            LabeledMiniSlider("Giro (${selectedPeg.rotationDeg.roundToInt()}°)", selectedPeg.rotationDeg, -180f..180f, accentColor, textColor) {
                onUpdateState(WorkspaceAndCutOutEngine.updatePeg(state, selectedPeg.id) { p -> p.copy(rotationDeg = it) })
            }
            LabeledMiniSlider("Escala (${String.format("%.2f", selectedPeg.scaleX)}x)", selectedPeg.scaleX, 0.25f..2.5f, accentColor, textColor) {
                onUpdateState(WorkspaceAndCutOutEngine.updatePeg(state, selectedPeg.id) { p -> p.copy(scaleX = it, scaleY = it) })
            }
            LabeledMiniSlider("Z-Depth (${String.format("%.1f", selectedPeg.zDepth)})", selectedPeg.zDepth, -10f..10f, accentColor, textColor) {
                onUpdateState(WorkspaceAndCutOutEngine.updatePeg(state, selectedPeg.id) { p -> p.copy(zDepth = it) })
            }
        }

        Text("Deformadores Cut-Out", color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CutOutDeformerType.entries.forEach { dType ->
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(6.dp))
                        .background(accentColor.copy(alpha = 0.16f))
                        .clickable {
                            onUpdateState(WorkspaceAndCutOutEngine.addDeformer(state, dType, dType.labelPt, selectedPeg?.id))
                        }
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                ) {
                    Text("+ ${dType.labelPt}", color = accentColor, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        state.deformers.forEach { def ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(textColor.copy(alpha = 0.05f))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(def.name, color = textColor, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                    Text("${def.type.labelPt} • ${def.pointsCount} pts", color = textColor.copy(alpha = 0.65f), fontSize = 9.sp)
                }
                IconButton(
                    onClick = { onUpdateState(WorkspaceAndCutOutEngine.toggleDeformer(state, def.id)) }
                ) {
                    Icon(
                        if (def.isEnabled) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        contentDescription = "Alternar deformador",
                        tint = if (def.isEnabled) accentColor else textColor.copy(alpha = 0.4f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * Drawing Substitutions switcher & Master Controller Pose Blender (Toon Boom Harmony).
 */
@Composable
fun HarmonySubstitutionsAndMasterPanel(
    state: HarmonyWorkspaceState,
    panelColor: Color,
    accentColor: Color,
    textColor: Color,
    onUpdateState: (HarmonyWorkspaceState) -> Unit,
    modifier: Modifier = Modifier
) {
    var poseName by remember { mutableStateOf("") }
    val poseA = state.masterPoses.getOrNull(0)
    val poseB = state.masterPoses.getOrNull(1)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(panelColor)
            .verticalScroll(rememberScrollState())
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Drawing Substitutions", color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        state.substitutions.forEach { slot ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(textColor.copy(alpha = 0.06f))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(slot.name, color = textColor, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    Text(slot.activeLabel, color = accentColor, fontSize = 10.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { onUpdateState(WorkspaceAndCutOutEngine.cycleSubstitution(state, slot.id, -1)) }
                    ) { Icon(Icons.Default.ChevronLeft, contentDescription = "Anterior", tint = textColor) }
                    Text("${slot.activeIndex + 1}/${slot.variants.size}", color = textColor.copy(alpha = 0.8f), fontSize = 9.5.sp)
                    IconButton(
                        onClick = { onUpdateState(WorkspaceAndCutOutEngine.cycleSubstitution(state, slot.id, 1)) }
                    ) { Icon(Icons.Default.ChevronRight, contentDescription = "Próximo", tint = textColor) }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text("Master Controller (Blend de Poses)", color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        if (poseA != null && poseB != null) {
            Text("${poseA.name}  ⟷  ${poseB.name} (${(state.masterBlendValue * 100).roundToInt()}%)", color = accentColor, fontSize = 10.sp)
            Slider(
                value = state.masterBlendValue,
                onValueChange = { t ->
                    onUpdateState(WorkspaceAndCutOutEngine.blendMasterPoses(state, poseA, poseB, t))
                },
                colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = poseName,
                onValueChange = { poseName = it },
                singleLine = true,
                placeholder = { Text("Nova pose", fontSize = 10.sp) },
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    onUpdateState(WorkspaceAndCutOutEngine.saveMasterPose(state, poseName))
                    poseName = ""
                },
                colors = ButtonDefaults.buttonColors(containerColor = accentColor)
            ) {
                Text("Salvar", fontSize = 10.sp)
            }
        }
        Text("${state.masterPoses.size} poses salvas no Rig.", color = textColor.copy(alpha = 0.65f), fontSize = 9.5.sp)
    }
}

@Composable
private fun LabeledMiniSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accentColor: Color,
    textColor: Color,
    onChange: (Float) -> Unit
) {
    Column {
        Text(label, color = textColor.copy(alpha = 0.85f), fontSize = 9.5.sp)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.height(24.dp),
            colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor)
        )
    }
}
