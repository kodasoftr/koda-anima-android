package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.engine.ProAnimationEngine
import com.example.engine.VoiceAndLipSyncEngine
import com.example.model.AssetLibraryCategory
import com.example.model.CanvasDeformTool
import com.example.model.DeformToolSettings
import com.example.model.GraphCurveState
import com.example.model.LipSyncCue
import com.example.model.LipSyncViseme
import com.example.model.MotionPathCurve
import com.example.model.PostFxSettings
import com.example.model.ProAnimationBundle
import com.example.model.ProStudioTab
import com.example.model.ReusableAssetItem
import com.example.model.SceneTake
import com.example.model.SceneTransitionType
import com.example.model.Symmetry2DMode
import java.io.File
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Unified Pro Animation Studio Hub sheet housing Voice Recording + Auto Lip-Sync,
 * Interactive Cubic Bezier Graph Editor, 2D Symmetry + Liquify/Deform controls,
 * 2-Bone Analytical IK + Motion Paths, Multi-Scene Organizer + Post-FX,
 * Reusable Asset Library, SVG/APNG export, and Local ZIP Backup/Restore.
 */
@Composable
fun ProAnimationStudioSheet(
    initialTab: ProStudioTab,
    bundle: ProAnimationBundle,
    deformSettings: DeformToolSettings,
    currentFrameIndex: Int,
    totalFrames: Int,
    fps: Int,
    assets: List<ReusableAssetItem>,
    panelColor: Color,
    accentColor: Color,
    textColor: Color,
    onUpdateBundle: (ProAnimationBundle) -> Unit,
    onUpdateDeform: (DeformToolSettings) -> Unit,
    onApplyLiquifyDemoPass: (CanvasDeformTool) -> Unit,
    onRecordedWavReady: (File, List<LipSyncCue>) -> Unit,
    onJumpToFrame: (Int) -> Unit,
    onSaveCurrentFrameAsAsset: (String, AssetLibraryCategory) -> Unit,
    onInsertAssetIntoFrame: (ReusableAssetItem) -> Unit,
    onDeleteAsset: (String) -> Unit,
    onExportSvg: () -> Unit,
    onExportApng: () -> Unit,
    onExportBackupZip: () -> Unit,
    onRestoreBackupZip: (Uri) -> Unit,
    onOpenQuickSearch: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }

    val restoreZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) onRestoreBackupZip(uri)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 18.dp)
                .navigationBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pro_animation_studio_sheet"),
                shape = RoundedCornerShape(24.dp),
                color = panelColor,
                tonalElevation = 10.dp,
                border = androidx.compose.foundation.BorderStroke(1.dp, accentColor.copy(alpha = 0.28f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = accentColor)
                            Text(
                                "Estúdio Pro de Animação",
                                color = textColor,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onOpenQuickSearch,
                                modifier = Modifier.testTag("pro_studio_help_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = "Guia e Busca", tint = accentColor)
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("pro_studio_close_button")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Fechar", tint = textColor.copy(alpha = 0.8f))
                            }
                        }
                    }

                    // Pill Tabs
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ProStudioTab.entries.forEach { tab ->
                            val selected = tab == activeTab
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) accentColor else textColor.copy(alpha = 0.08f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { activeTab = tab }
                                    .testTag("pro_tab_${tab.id}")
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        tab.labelPt,
                                        color = if (selected) Color(0xFF0A101A) else textColor,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }

                    // Content Area
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(380.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        when (activeTab) {
                            ProStudioTab.AUDIO_LIPSYNC -> AudioLipSyncTabContent(
                                bundle = bundle,
                                currentFrameIndex = currentFrameIndex,
                                fps = fps,
                                accentColor = accentColor,
                                textColor = textColor,
                                onUpdateBundle = onUpdateBundle,
                                onRecordedWavReady = onRecordedWavReady,
                                onJumpToFrame = onJumpToFrame
                            )
                            ProStudioTab.GRAPH -> GraphEditorTabContent(
                                bundle = bundle,
                                accentColor = accentColor,
                                textColor = textColor,
                                onUpdateBundle = onUpdateBundle
                            )
                            ProStudioTab.SYMMETRY_DEFORM -> SymmetryDeformTabContent(
                                bundle = bundle,
                                deformSettings = deformSettings,
                                accentColor = accentColor,
                                textColor = textColor,
                                onUpdateBundle = onUpdateBundle,
                                onUpdateDeform = onUpdateDeform,
                                onApplyLiquifyDemoPass = onApplyLiquifyDemoPass
                            )
                            ProStudioTab.IK_PATHS -> IkAndPathsTabContent(
                                bundle = bundle,
                                currentFrameIndex = currentFrameIndex,
                                totalFrames = totalFrames,
                                accentColor = accentColor,
                                textColor = textColor,
                                onUpdateBundle = onUpdateBundle
                            )
                            ProStudioTab.SCENES_FX -> ScenesAndFxTabContent(
                                bundle = bundle,
                                currentFrameIndex = currentFrameIndex,
                                totalFrames = totalFrames,
                                accentColor = accentColor,
                                textColor = textColor,
                                onUpdateBundle = onUpdateBundle,
                                onJumpToFrame = onJumpToFrame
                            )
                            ProStudioTab.ASSETS_EXPORT -> AssetsAndExportTabContent(
                                assets = assets,
                                accentColor = accentColor,
                                textColor = textColor,
                                onSaveCurrentFrameAsAsset = onSaveCurrentFrameAsAsset,
                                onInsertAssetIntoFrame = onInsertAssetIntoFrame,
                                onDeleteAsset = onDeleteAsset,
                                onExportSvg = onExportSvg,
                                onExportApng = onExportApng,
                                onExportBackupZip = onExportBackupZip,
                                onTriggerRestoreZip = {
                                    restoreZipLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioLipSyncTabContent(
    bundle: ProAnimationBundle,
    currentFrameIndex: Int,
    fps: Int,
    accentColor: Color,
    textColor: Color,
    onUpdateBundle: (ProAnimationBundle) -> Unit,
    onRecordedWavReady: (File, List<LipSyncCue>) -> Unit,
    onJumpToFrame: (Int) -> Unit
) {
    val context = LocalContext.current
    var isRecording by remember { mutableStateOf(VoiceAndLipSyncEngine.isRecording()) }
    var micLevel by remember { mutableFloatStateOf(0f) }
    var statusText by remember { mutableStateOf("Pronto para gravar dublagem WAV.") }

    fun beginCapture() {
        val out = VoiceAndLipSyncEngine.startRecording(
            context = context,
            onLevelChanged = { lv -> micLevel = lv },
            onError = { msg -> statusText = msg; isRecording = false }
        )
        if (out != null) {
            isRecording = true
            statusText = "Gravando voz... toque em Parar para gerar Lip-Sync."
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            beginCapture()
        } else {
            statusText = "Permissão de microfone negada."
            Toast.makeText(context, "Ative o microfone para gravar voz.", Toast.LENGTH_SHORT).show()
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Button(
            onClick = {
                if (isRecording) {
                    isRecording = false
                    val wav = VoiceAndLipSyncEngine.stopRecording()
                    if (wav != null) {
                        val cues = VoiceAndLipSyncEngine.analyzeWavFileToLipSyncCues(wav, fps)
                        onUpdateBundle(bundle.copy(lipSyncCues = cues))
                        onRecordedWavReady(wav, cues)
                        statusText = "Salvo! ${cues.size} marcas de Lip-Sync criadas."
                    } else {
                        statusText = "Gravação muito curta ou vazia."
                    }
                } else {
                    val hasPerm = ContextCompat.checkSelfPermission(
                        context, Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasPerm) beginCapture() else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isRecording) Color(0xFFE53935) else accentColor,
                contentColor = if (isRecording) Color.White else Color(0xFF0A101A)
            ),
            modifier = Modifier.testTag("pro_record_voice_button")
        ) {
            Icon(if (isRecording) Icons.Default.Stop else Icons.Default.Mic, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text(if (isRecording) "Parar & Analisar" else "Gravar Voz")
        }

        // Live RMS bar
        Box(
            modifier = Modifier
                .weight(1f)
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(textColor.copy(alpha = 0.12f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(micLevel.coerceIn(0.02f, 1f))
                    .height(14.dp)
                    .background(if (isRecording) Color(0xFFFF5252) else accentColor.copy(alpha = 0.6f))
            )
        }
    }

    Text(statusText, color = textColor.copy(alpha = 0.78f), fontSize = 11.sp)

    Text("Adicionar visema manual no quadro #${currentFrameIndex + 1}", color = textColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        LipSyncViseme.entries.forEach { vis ->
            FilterChip(
                selected = bundle.lipSyncCues.any { it.frameIndex == currentFrameIndex && it.viseme == vis },
                onClick = {
                    val others = bundle.lipSyncCues.filterNot { it.frameIndex == currentFrameIndex }
                    val updated = (others + LipSyncCue(frameIndex = currentFrameIndex, viseme = vis))
                        .sortedBy { it.frameIndex }
                    onUpdateBundle(bundle.copy(lipSyncCues = updated))
                },
                label = { Text("${vis.code} · ${vis.labelPt}", fontSize = 11.sp) }
            )
        }
    }

    if (bundle.lipSyncCues.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.GraphicEq, contentDescription = null, tint = accentColor, modifier = Modifier.size(16.dp))
                Text("Faixa de Lip-Sync (${bundle.lipSyncCues.size})", color = textColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(onClick = { onUpdateBundle(bundle.copy(lipSyncCues = emptyList())) }) {
                Text("Limpar", fontSize = 11.sp)
            }
        }
        bundle.lipSyncCues.take(40).forEach { cue ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(textColor.copy(alpha = 0.06f))
                    .clickable { onJumpToFrame(cue.frameIndex) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Q${cue.frameIndex + 1}  •  ${cue.viseme.code} (${cue.viseme.labelPt})", color = textColor, fontSize = 12.sp)
                Text("${(cue.intensity * 100).roundToInt()}%", color = accentColor, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun GraphEditorTabContent(
    bundle: ProAnimationBundle,
    accentColor: Color,
    textColor: Color,
    onUpdateBundle: (ProAnimationBundle) -> Unit
) {
    val curve = bundle.graphCurve
    var animT by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var lastNs = 0L
        while (true) {
            withFrameNanos { ns ->
                if (lastNs != 0L) {
                    val dt = ((ns - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    animT = (animT + dt * 0.65f) % 1f
                }
                lastNs = ns
            }
        }
    }

    Text("Curva Bézier de Aceleração (${curve.presetName})", color = textColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        GraphCurveState.PRESETS.forEach { preset ->
            FilterChip(
                selected = curve.presetName == preset.presetName,
                onClick = { onUpdateBundle(bundle.copy(graphCurve = preset)) },
                label = { Text(preset.presetName, fontSize = 11.sp) }
            )
        }
    }

    var draggingIdx by remember { mutableStateOf(-1) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF0D111A))
            .border(1.dp, textColor.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
            .testTag("pro_graph_editor_canvas")
            .pointerInput(curve) {
                detectDragGestures(
                    onDragStart = { off ->
                        val pad = 28f
                        val w = (size.width - pad * 2).coerceAtLeast(1f)
                        val h = (size.height - pad * 2).coerceAtLeast(1f)
                        val p1 = Offset(pad + curve.p1X * w, pad + (1f - curve.p1Y.coerceIn(-0.4f, 1.4f)) * h)
                        val p2 = Offset(pad + curve.p2X * w, pad + (1f - curve.p2Y.coerceIn(-0.4f, 1.4f)) * h)
                        val d1 = hypot(off.x - p1.x, off.y - p1.y)
                        val d2 = hypot(off.x - p2.x, off.y - p2.y)
                        draggingIdx = when {
                            d1 < 64f && d1 <= d2 -> 1
                            d2 < 64f -> 2
                            else -> -1
                        }
                    },
                    onDragEnd = { draggingIdx = -1 },
                    onDragCancel = { draggingIdx = -1 },
                    onDrag = { change, _ ->
                        if (draggingIdx == -1) return@detectDragGestures
                        change.consume()
                        val pad = 28f
                        val w = (size.width - pad * 2).coerceAtLeast(1f)
                        val h = (size.height - pad * 2).coerceAtLeast(1f)
                        val nx = ((change.position.x - pad) / w).coerceIn(0f, 1f)
                        val ny = (1f - (change.position.y - pad) / h).coerceIn(-0.4f, 1.4f)
                        val updated = if (draggingIdx == 1) {
                            curve.copy(p1X = nx, p1Y = ny, presetName = "Custom")
                        } else {
                            curve.copy(p2X = nx, p2Y = ny, presetName = "Custom")
                        }
                        onUpdateBundle(bundle.copy(graphCurve = updated))
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(210.dp)) {
            val pad = 28f
            val w = (size.width - pad * 2).coerceAtLeast(1f)
            val h = (size.height - pad * 2).coerceAtLeast(1f)
            val start = Offset(pad, pad + h)
            val end = Offset(pad + w, pad)
            val p1 = Offset(pad + curve.p1X * w, pad + (1f - curve.p1Y.coerceIn(-0.4f, 1.4f)) * h)
            val p2 = Offset(pad + curve.p2X * w, pad + (1f - curve.p2Y.coerceIn(-0.4f, 1.4f)) * h)

            // Subtle grid
            for (g in 0..4) {
                val gx = pad + w * g / 4f
                val gy = pad + h * g / 4f
                drawLine(Color.White.copy(alpha = 0.08f), Offset(gx, pad), Offset(gx, pad + h), 1.5f)
                drawLine(Color.White.copy(alpha = 0.08f), Offset(pad, gy), Offset(pad + w, gy), 1.5f)
            }
            // Handle lines
            drawLine(accentColor.copy(alpha = 0.65f), start, p1, 3f)
            drawLine(Color(0xFFFF80AB).copy(alpha = 0.65f), end, p2, 3f)

            val path = Path().apply {
                moveTo(start.x, start.y)
                cubicTo(p1.x, p1.y, p2.x, p2.y, end.x, end.y)
            }
            drawPath(path, accentColor, style = Stroke(width = 5f, cap = StrokeCap.Round))

            // Animated easing sample ball
            val easedY = ProAnimationEngine.evalCubicBezierY(animT, curve)
            drawCircle(
                color = Color(0xFFFFD740),
                radius = 8f,
                center = Offset(pad + animT * w, pad + (1f - easedY.coerceIn(-0.4f, 1.4f)) * h)
            )
            // Draggable control points
            drawCircle(accentColor, 12f, p1)
            drawCircle(Color.White, 6f, p1)
            drawCircle(Color(0xFFFF80AB), 12f, p2)
            drawCircle(Color.White, 6f, p2)
        }
    }

    Text(
        "P1(${"%.2f".format(curve.p1X)}, ${"%.2f".format(curve.p1Y)})  •  P2(${"%.2f".format(curve.p2X)}, ${"%.2f".format(curve.p2Y)})",
        color = textColor.copy(alpha = 0.72f),
        fontSize = 11.sp
    )
}

@Composable
private fun SymmetryDeformTabContent(
    bundle: ProAnimationBundle,
    deformSettings: DeformToolSettings,
    accentColor: Color,
    textColor: Color,
    onUpdateBundle: (ProAnimationBundle) -> Unit,
    onUpdateDeform: (DeformToolSettings) -> Unit,
    onApplyLiquifyDemoPass: (CanvasDeformTool) -> Unit
) {
    val sym = bundle.symmetry
    Text("Simetria 2D no Canvas", color = textColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Symmetry2DMode.entries.forEach { m ->
            FilterChip(
                selected = sym.mode == m,
                onClick = { onUpdateBundle(bundle.copy(symmetry = sym.copy(mode = m))) },
                label = { Text(m.labelPt, fontSize = 11.sp) },
                modifier = Modifier.testTag("symmetry_mode_${m.id}")
            )
        }
    }

    if (sym.mode == Symmetry2DMode.RADIAL) {
        Text("Eixos Radiais: ${sym.radialCount}", color = textColor.copy(alpha = 0.85f), fontSize = 12.sp)
        Slider(
            value = sym.radialCount.toFloat(),
            onValueChange = { v -> onUpdateBundle(bundle.copy(symmetry = sym.copy(radialCount = v.roundToInt().coerceIn(3, 12)))) },
            valueRange = 3f..12f,
            steps = 8,
            colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor)
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Mostrar linhas-guia", color = textColor, fontSize = 12.sp)
        Switch(
            checked = sym.showGuideLines,
            onCheckedChange = { onUpdateBundle(bundle.copy(symmetry = sym.copy(showGuideLines = it))) }
        )
    }

    Spacer(Modifier.height(6.dp))
    Text("Liquify / Deformar / Esfumar / Borrar", color = textColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        CanvasDeformTool.entries.forEach { tool ->
            FilterChip(
                selected = deformSettings.activeTool == tool,
                onClick = { onUpdateDeform(deformSettings.copy(activeTool = tool)) },
                label = { Text(tool.labelPt, fontSize = 11.sp) }
            )
        }
    }

    Text("Raio: ${deformSettings.radiusPx.roundToInt()} px  •  Força: ${(deformSettings.strength * 100).roundToInt()}%", color = textColor.copy(alpha = 0.8f), fontSize = 11.sp)
    Slider(
        value = deformSettings.radiusPx,
        onValueChange = { onUpdateDeform(deformSettings.copy(radiusPx = it)) },
        valueRange = 20f..260f,
        colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor)
    )
    Slider(
        value = deformSettings.strength,
        onValueChange = { onUpdateDeform(deformSettings.copy(strength = it)) },
        valueRange = 0.1f..1f,
        colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor)
    )

    if (deformSettings.activeTool != CanvasDeformTool.NONE) {
        Button(
            onClick = { onApplyLiquifyDemoPass(deformSettings.activeTool) },
            colors = ButtonDefaults.buttonColors(containerColor = accentColor, contentColor = Color(0xFF0A101A)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Aplicar ${deformSettings.activeTool.labelPt} no centro do quadro")
        }
    }
}

@Composable
private fun IkAndPathsTabContent(
    bundle: ProAnimationBundle,
    currentFrameIndex: Int,
    totalFrames: Int,
    accentColor: Color,
    textColor: Color,
    onUpdateBundle: (ProAnimationBundle) -> Unit
) {
    var targetNormX by remember { mutableFloatStateOf(0.72f) }
    var targetNormY by remember { mutableFloatStateOf(0.55f) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Solucionador IK (2 Ossos) ao vivo", color = textColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        FilterChip(
            selected = bundle.ikFlipBend,
            onClick = { onUpdateBundle(bundle.copy(ikFlipBend = !bundle.ikFlipBend)) },
            label = { Text(if (bundle.ikFlipBend) "Polo -" else "Polo +", fontSize = 11.sp) }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF0D111A))
            .border(1.dp, textColor.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    targetNormX = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
                    targetNormY = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(180.dp)) {
            val root = Offset(size.width * 0.25f, size.height * 0.55f)
            val tgt = Offset(size.width * targetNormX, size.height * targetNormY)
            val res = ProAnimationEngine.solveTwoBoneIk(
                rootX = root.x,
                rootY = root.y,
                len1 = size.height * 0.42f,
                len2 = size.height * 0.38f,
                targetX = tgt.x,
                targetY = tgt.y,
                flipBend = bundle.ikFlipBend
            )
            val joint = Offset(res.jointX, res.jointY)
            val end = Offset(res.endX, res.endY)
            drawLine(accentColor, root, joint, strokeWidth = 10f, cap = StrokeCap.Round)
            drawLine(Color(0xFFFFD740), joint, end, strokeWidth = 8f, cap = StrokeCap.Round)
            drawCircle(Color.White, 10f, root)
            drawCircle(accentColor, 9f, joint)
            drawCircle(Color(0xFFFF5252), 11f, tgt)
            drawCircle(Color.White, 5f, end)
        }
    }
    Text("Arraste o alvo vermelho para testar flexão de cotovelo/joelho.", color = textColor.copy(alpha = 0.7f), fontSize = 11.sp)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Rotas de Movimento (${bundle.motionPaths.size})", color = textColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Button(
            onClick = {
                val newPath = MotionPathCurve(
                    name = "Rota ${bundle.motionPaths.size + 1}",
                    startFrame = currentFrameIndex,
                    endFrame = (currentFrameIndex + 12).coerceAtLeast(totalFrames)
                )
                onUpdateBundle(bundle.copy(motionPaths = bundle.motionPaths + newPath))
            },
            colors = ButtonDefaults.buttonColors(containerColor = accentColor, contentColor = Color(0xFF0A101A))
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Nova Rota", fontSize = 11.sp)
        }
    }

    bundle.motionPaths.forEach { mp ->
        val sample = ProAnimationEngine.sampleMotionPath(mp, currentFrameIndex, bundle.graphCurve)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(textColor.copy(alpha = 0.06f))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("${mp.name} (Q${mp.startFrame + 1}→Q${mp.endFrame + 1})", color = textColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Posição Q${currentFrameIndex + 1}: ${(sample.xNorm * 100).roundToInt()}%, ${(sample.yNorm * 100).roundToInt()}% · ${sample.tangentDeg.roundToInt()}°",
                    color = accentColor,
                    fontSize = 10.sp
                )
            }
            IconButton(onClick = { onUpdateBundle(bundle.copy(motionPaths = bundle.motionPaths.filterNot { it.id == mp.id })) }) {
                Icon(Icons.Default.Delete, contentDescription = "Excluir rota", tint = Color(0xFFFF6B6B))
            }
        }
    }
}

@Composable
private fun ScenesAndFxTabContent(
    bundle: ProAnimationBundle,
    currentFrameIndex: Int,
    totalFrames: Int,
    accentColor: Color,
    textColor: Color,
    onUpdateBundle: (ProAnimationBundle) -> Unit,
    onJumpToFrame: (Int) -> Unit
) {
    val fx = bundle.postFx
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Pós-Processamento (FX)", color = textColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Switch(
            checked = fx.enabled,
            onCheckedChange = { onUpdateBundle(bundle.copy(postFx = fx.copy(enabled = it))) }
        )
    }

    if (fx.enabled) {
        FxSliderRow("Brilho", fx.brightness, -1f..1f, accentColor, textColor) {
            onUpdateBundle(bundle.copy(postFx = fx.copy(brightness = it)))
        }
        FxSliderRow("Contraste", fx.contrast, 0.5f..1.8f, accentColor, textColor) {
            onUpdateBundle(bundle.copy(postFx = fx.copy(contrast = it)))
        }
        FxSliderRow("Saturação", fx.saturation, 0f..2f, accentColor, textColor) {
            onUpdateBundle(bundle.copy(postFx = fx.copy(saturation = it)))
        }
        FxSliderRow("Vinheta", fx.vignette, 0f..1f, accentColor, textColor) {
            onUpdateBundle(bundle.copy(postFx = fx.copy(vignette = it)))
        }
        FxSliderRow("Grão de Filme", fx.filmGrain, 0f..1f, accentColor, textColor) {
            onUpdateBundle(bundle.copy(postFx = fx.copy(filmGrain = it)))
        }
        FxSliderRow("Aberração Cromática", fx.chromaticAberration, 0f..1f, accentColor, textColor) {
            onUpdateBundle(bundle.copy(postFx = fx.copy(chromaticAberration = it)))
        }
        FxSliderRow("Camera Shake", fx.shakeIntensity, 0f..1f, accentColor, textColor) {
            onUpdateBundle(bundle.copy(postFx = fx.copy(shakeIntensity = it)))
        }
    }

    Spacer(Modifier.height(4.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Default.MovieCreation, contentDescription = null, tint = accentColor, modifier = Modifier.size(16.dp))
            Text("Cenas & Animatic (${bundle.scenes.size})", color = textColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Button(
            onClick = {
                val scene = SceneTake(
                    name = "Cena ${bundle.scenes.size + 1}",
                    startFrame = currentFrameIndex,
                    endFrame = (currentFrameIndex + 5).coerceAtMost((totalFrames - 1).coerceAtLeast(currentFrameIndex)),
                    transitionType = SceneTransitionType.FADE_BLACK
                )
                onUpdateBundle(bundle.copy(scenes = bundle.scenes + scene))
            },
            colors = ButtonDefaults.buttonColors(containerColor = accentColor, contentColor = Color(0xFF0A101A))
        ) {
            Text("+ Cena", fontSize = 11.sp)
        }
    }

    bundle.scenes.forEach { sc ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(textColor.copy(alpha = 0.06f))
                .clickable { onJumpToFrame(sc.startFrame) }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("${sc.name}  (Q${sc.startFrame + 1}–Q${sc.endFrame + 1})", color = textColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text("Transição: ${sc.transitionType.labelPt}", color = accentColor, fontSize = 10.sp)
            }
            IconButton(onClick = { onUpdateBundle(bundle.copy(scenes = bundle.scenes.filterNot { it.id == sc.id })) }) {
                Icon(Icons.Default.Delete, contentDescription = "Remover cena", tint = Color(0xFFFF6B6B))
            }
        }
    }
}

@Composable
private fun FxSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accentColor: Color,
    textColor: Color,
    onChange: (Float) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = textColor.copy(alpha = 0.85f), fontSize = 11.sp)
            Text("%.2f".format(value), color = accentColor, fontSize = 11.sp)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor)
        )
    }
}

@Composable
private fun AssetsAndExportTabContent(
    assets: List<ReusableAssetItem>,
    accentColor: Color,
    textColor: Color,
    onSaveCurrentFrameAsAsset: (String, AssetLibraryCategory) -> Unit,
    onInsertAssetIntoFrame: (ReusableAssetItem) -> Unit,
    onDeleteAsset: (String) -> Unit,
    onExportSvg: () -> Unit,
    onExportApng: () -> Unit,
    onExportBackupZip: () -> Unit,
    onTriggerRestoreZip: () -> Unit
) {
    var assetName by remember { mutableStateOf("") }
    var selectedCat by remember { mutableStateOf(AssetLibraryCategory.POSE) }

    Text("Exportação Vetorial, Transparência & Backup", color = textColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onExportSvg, modifier = Modifier.weight(1f).testTag("pro_export_svg_button")) {
            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("SVG", fontSize = 11.sp)
        }
        OutlinedButton(onClick = onExportApng, modifier = Modifier.weight(1f).testTag("pro_export_apng_button")) {
            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("APNG α", fontSize = 11.sp)
        }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = onExportBackupZip,
            modifier = Modifier.weight(1f).testTag("pro_backup_zip_button"),
            colors = ButtonDefaults.buttonColors(containerColor = accentColor, contentColor = Color(0xFF0A101A))
        ) {
            Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Backup ZIP", fontSize = 11.sp)
        }
        OutlinedButton(
            onClick = onTriggerRestoreZip,
            modifier = Modifier.weight(1f).testTag("pro_restore_zip_button")
        ) {
            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Restaurar", fontSize = 11.sp)
        }
    }

    Spacer(Modifier.height(4.dp))
    Text("Biblioteca Global de Assets", color = textColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    OutlinedTextField(
        value = assetName,
        onValueChange = { assetName = it },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text("Nome do asset (ex: Mão Aberta, Rosto Feliz)", fontSize = 11.sp) }
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AssetLibraryCategory.entries.forEach { cat ->
            FilterChip(
                selected = selectedCat == cat,
                onClick = { selectedCat = cat },
                label = { Text(cat.labelPt, fontSize = 11.sp) }
            )
        }
    }
    Button(
        onClick = {
            onSaveCurrentFrameAsAsset(assetName.trim(), selectedCat)
            assetName = ""
        },
        colors = ButtonDefaults.buttonColors(containerColor = accentColor, contentColor = Color(0xFF0A101A)),
        modifier = Modifier.fillMaxWidth().testTag("pro_save_asset_button")
    ) {
        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("Salvar camada atual na Biblioteca")
    }

    if (assets.isEmpty()) {
        Text("Nenhum asset salvo ainda. Salve uma pose, mão ou expressão acima.", color = textColor.copy(alpha = 0.65f), fontSize = 11.sp)
    } else {
        assets.forEach { item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(textColor.copy(alpha = 0.06f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.name, color = textColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("${item.category.labelPt} · ${item.strokeCount} traços", color = accentColor, fontSize = 10.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { onInsertAssetIntoFrame(item) }) {
                        Text("Inserir", fontSize = 11.sp)
                    }
                    IconButton(onClick = { onDeleteAsset(item.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Excluir asset", tint = Color(0xFFFF6B6B))
                    }
                }
            }
        }
    }
}
