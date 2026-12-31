package com.kodanima.desktop

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.kodanima.shared.animation.SharedBrushStudioParams
import com.kodanima.shared.animation.SharedCamera2DKeyframe
import com.kodanima.shared.animation.SharedEaseKind
import com.kodanima.shared.animation.SharedPaperTextureKind
import com.kodanima.shared.animation.SharedProAnimationEngine
import com.kodanima.shared.animation.SharedSymbolDef
import com.kodanima.shared.animation.SharedSymbolPoint
import com.kodanima.shared.animation.SharedSymbolStroke
import com.kodanima.shared.canvas.SharedCommandItem
import com.kodanima.shared.canvas.SharedThreeWheelTheme
import com.kodanima.shared.canvas.SharedWorkspaceExtras
import java.util.UUID
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun BrushStudioDialog(
    initial: SharedBrushStudioParams,
    activeColorArgb: Int,
    palette: ResolvedPalette,
    onApply: (SharedBrushStudioParams) -> Unit,
    onDismiss: () -> Unit
) {
    var p by remember { mutableStateOf(initial) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = palette.panel,
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.7f)),
            modifier = Modifier.width(420.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Brush Studio", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                    Icon(Icons.Default.Close, "Fechar", tint = palette.textDim, modifier = Modifier.size(18.dp).clickable(onClick = onDismiss))
                }
                // Live stroke preview canvas
                Canvas(
                    modifier = Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(10.dp))
                        .background(Color.White).border(1.dp, palette.border, RoundedCornerShape(10.dp))
                ) {
                    val col = Color(activeColorArgb).copy(alpha = (p.opacity * p.flow).coerceIn(0.08f, 1f))
                    val steps = 42
                    for (i in 0 until steps) {
                        val t = i.toFloat() / steps
                        val x = 20f + t * (size.width - 40f)
                        val y = size.height * 0.5f + sin(t * 6.28f).toFloat() * 18f
                        val pressure = (sin(t * 3.14159f).toFloat()).coerceIn(0.1f, 1f)
                        val (dx, dy) = SharedProAnimationEngine.scatterOffset(i, p.scatter, p.size)
                        val r = SharedProAnimationEngine.evaluatePressureWidth(p.size, pressure, p.pressureGamma) * 0.5f
                        drawCircle(col, radius = r.coerceAtLeast(1f), center = Offset(x + dx, y + dy))
                    }
                }
                Text("Tamanho: ${p.size.roundToInt()} px", fontSize = 11.sp, color = palette.text)
                Slider(value = p.size, onValueChange = { p = p.copy(size = it) }, valueRange = 1f..120f)
                Text("Opacidade: ${(p.opacity * 100).roundToInt()}%", fontSize = 11.sp, color = palette.text)
                Slider(value = p.opacity, onValueChange = { p = p.copy(opacity = it) }, valueRange = 0.05f..1f)
                Text("Fluxo (Flow): ${(p.flow * 100).roundToInt()}%", fontSize = 11.sp, color = palette.text)
                Slider(value = p.flow, onValueChange = { p = p.copy(flow = it) }, valueRange = 0.1f..1f)
                Text("Dureza: ${(p.hardness * 100).roundToInt()}%", fontSize = 11.sp, color = palette.text)
                Slider(value = p.hardness, onValueChange = { p = p.copy(hardness = it) }, valueRange = 0.05f..1f)
                Text("Dispersão (Scatter): ${(p.scatter * 100).roundToInt()}%", fontSize = 11.sp, color = palette.text)
                Slider(value = p.scatter, onValueChange = { p = p.copy(scatter = it) }, valueRange = 0f..1f)
                Text("Estabilizador: ${(p.stabilizer * 100).roundToInt()}%", fontSize = 11.sp, color = palette.text)
                Slider(value = p.stabilizer, onValueChange = { p = p.copy(stabilizer = it) }, valueRange = 0f..0.92f)
                Text("Curva de Pressão (Mesa/Stylus): ${"%.2f".format(p.pressureGamma)}", fontSize = 11.sp, color = palette.text)
                Slider(value = p.pressureGamma, onValueChange = { p = p.copy(pressureGamma = it) }, valueRange = 0.35f..2.6f)
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onApply(p) },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)
                    ) { Text("Aplicar") }
                }
            }
        }
    }
}

@Composable
fun PaperTextureDialog(
    currentKind: String,
    currentOpacity: Float,
    palette: ResolvedPalette,
    onApply: (kindId: String, opacity: Float) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by remember { mutableStateOf(currentKind) }
    var opacity by remember { mutableFloatStateOf(currentOpacity) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = palette.panel,
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.7f)),
            modifier = Modifier.width(380.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Textura de Papel & Grades", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                    Icon(Icons.Default.Close, "Fechar", tint = palette.textDim, modifier = Modifier.size(18.dp).clickable(onClick = onDismiss))
                }
                SharedPaperTextureKind.entries.forEach { kind ->
                    val sel = selected == kind.id
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .background(if (sel) palette.accent.copy(alpha = 0.25f) else palette.panelAlt)
                            .border(1.dp, if (sel) palette.accent else palette.border, RoundedCornerShape(8.dp))
                            .clickable { selected = kind.id }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Text(kind.labelPt, fontSize = 11.5.sp, color = palette.text, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
                Text("Intensidade: ${(opacity * 100).roundToInt()}%", fontSize = 11.sp, color = palette.textDim)
                Slider(value = opacity, onValueChange = { opacity = it }, valueRange = 0.05f..0.75f)
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onDismiss) { Text("Fechar") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onApply(selected, opacity) },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)
                    ) { Text("Aplicar") }
                }
            }
        }
    }
}

@Composable
fun ThreeWheelThemeDialog(
    palette: ResolvedPalette,
    onApply: (bgHex: Long, panelHex: Long, accentHex: Long) -> Unit,
    onResetPreset: () -> Unit,
    onDismiss: () -> Unit
) {
    var w by remember { mutableStateOf(SharedThreeWheelTheme()) }
    val bgHex = w.bgHex()
    val panelHex = w.panelHex()
    val accentHex = w.accentHex()

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = palette.panel,
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.7f)),
            modifier = Modifier.width(420.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Editor de Tema (3 Rodas)", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                    Icon(Icons.Default.Close, "Fechar", tint = palette.textDim, modifier = Modifier.size(18.dp).clickable(onClick = onDismiss))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("Fundo" to bgHex, "Painel" to panelHex, "Acento" to accentHex).forEach { (lbl, hx) ->
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(38.dp).clip(CircleShape).background(Color(hx)).border(1.5.dp, palette.text, CircleShape))
                            Text(lbl, fontSize = 10.sp, color = palette.textDim)
                        }
                    }
                }
                HorizontalDivider(color = palette.border)
                Text("Roda 1 — Fundo (Matiz: ${w.bgHue.roundToInt()}° / Brilho: ${(w.bgVal * 100).roundToInt()}%)", fontSize = 10.5.sp, color = palette.text)
                Slider(value = w.bgHue, onValueChange = { w = w.copy(bgHue = it) }, valueRange = 0f..360f)
                Slider(value = w.bgVal, onValueChange = { w = w.copy(bgVal = it) }, valueRange = 0.02f..0.98f)
                Text("Roda 2 — Painel (Matiz: ${w.panelHue.roundToInt()}° / Brilho: ${(w.panelVal * 100).roundToInt()}%)", fontSize = 10.5.sp, color = palette.text)
                Slider(value = w.panelHue, onValueChange = { w = w.copy(panelHue = it) }, valueRange = 0f..360f)
                Slider(value = w.panelVal, onValueChange = { w = w.copy(panelVal = it) }, valueRange = 0.05f..1f)
                Text("Roda 3 — Acento (Matiz: ${w.accentHue.roundToInt()}° / Saturação: ${(w.accentSat * 100).roundToInt()}%)", fontSize = 10.5.sp, color = palette.text)
                Slider(value = w.accentHue, onValueChange = { w = w.copy(accentHue = it) }, valueRange = 0f..360f)
                Slider(value = w.accentSat, onValueChange = { w = w.copy(accentSat = it) }, valueRange = 0.1f..1f)
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onResetPreset) { Text("Preset Padrão", fontSize = 10.5.sp) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onApply(bgHex, panelHex, accentHex) },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)
                    ) { Text("Aplicar Tema", fontSize = 10.5.sp) }
                }
            }
        }
    }
}

@Composable
fun CommandPaletteDialog(
    palette: ResolvedPalette,
    onExecute: (SharedCommandItem) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query) {
        if (query.isBlank()) SharedWorkspaceExtras.DEFAULT_COMMANDS
        else SharedWorkspaceExtras.DEFAULT_COMMANDS.filter {
            it.labelPt.contains(query, ignoreCase = true) || it.categoryPt.contains(query, ignoreCase = true)
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = palette.panel,
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.3.dp, palette.accent),
            modifier = Modifier.width(460.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Search, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Paleta de Comandos (Ctrl+K)", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                    Icon(Icons.Default.Close, "Fechar", tint = palette.textDim, modifier = Modifier.size(18.dp).clickable(onClick = onDismiss))
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Buscar ferramenta, módulo, efeito...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Column(modifier = Modifier.height(290.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    filtered.forEach { cmd ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(palette.panelAlt)
                                .clickable { onExecute(cmd); onDismiss() }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(cmd.categoryPt, fontSize = 9.5.sp, color = palette.accent, fontWeight = FontWeight.Bold, modifier = Modifier.width(74.dp))
                            Text(cmd.labelPt, fontSize = 11.5.sp, color = palette.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (cmd.shortcut.isNotBlank()) {
                                Text(cmd.shortcut, fontSize = 9.5.sp, color = palette.textDim)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun KeyboardShortcutsDialog(
    palette: ResolvedPalette,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = palette.panel,
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.7f)),
            modifier = Modifier.width(440.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Atalhos de Teclado & Mouse", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                    Icon(Icons.Default.Close, "Fechar", tint = palette.textDim, modifier = Modifier.size(18.dp).clickable(onClick = onDismiss))
                }
                Column(modifier = Modifier.height(340.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SharedWorkspaceExtras.DEFAULT_SHORTCUTS.forEach { s ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(palette.panelAlt).padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(s.keys, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = palette.accent, modifier = Modifier.width(126.dp))
                            Text(s.labelPt, fontSize = 11.sp, color = palette.text, modifier = Modifier.weight(1f))
                            Text(s.categoryPt, fontSize = 9.5.sp, color = palette.textDim)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LipSyncAndCameraDialog(
    project: AnimationProject,
    activeFrame: Int,
    currentZoom: Float,
    currentPanX: Float,
    currentPanY: Float,
    currentRotationDeg: Float,
    palette: ResolvedPalette,
    onJumpToFrame: (Int) -> Unit,
    onChanged: () -> Unit,
    onDismiss: () -> Unit
) {
    var tab by remember { mutableIntStateOf(0) } // 0=Lip-Sync, 1=Câmera 2D
    var tick by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("") }
    var recording by remember { mutableStateOf(DesktopVoiceAndAudioEngine.isRecording()) }
    var micLevel by remember { mutableFloatStateOf(0f) }

    Dialog(onDismissRequest = {
        if (recording) DesktopVoiceAndAudioEngine.stopRecording()
        onDismiss()
    }) {
        Surface(
            color = palette.panel,
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.7f)),
            modifier = Modifier.width(460.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val _t = tick
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Lip-Sync & Câmera 2D", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                    Icon(Icons.Default.Close, "Fechar", tint = palette.textDim, modifier = Modifier.size(18.dp).clickable {
                        if (recording) DesktopVoiceAndAudioEngine.stopRecording()
                        onDismiss()
                    })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Lip-Sync (Voz / WAV)" to 0, "Câmera 2D Keyframes" to 1).forEach { (lbl, idx) ->
                        val sel = tab == idx
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (sel) palette.accent else palette.panelAlt).clickable { tab = idx }.padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                            Text(lbl, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (sel) palette.accentFg else palette.text)
                        }
                    }
                }
                if (tab == 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                if (!recording) {
                                    val started = DesktopVoiceAndAudioEngine.startRecording(
                                        onLevelChanged = { lvl -> micLevel = lvl },
                                        onError = { msg -> status = msg; recording = false; micLevel = 0f }
                                    )
                                    if (started != null) {
                                        recording = true
                                        status = "Gravando voz pelo microfone... Fale e clique Parar."
                                    }
                                } else {
                                    recording = false
                                    micLevel = 0f
                                    val wavFile = DesktopVoiceAndAudioEngine.stopRecording()
                                    if (wavFile != null) {
                                        val wav = SharedProAnimationEngine.parseWavPcm16(wavFile.readBytes())
                                        if (wav != null) {
                                            project.audioTrack = AudioTrackInfo(name = wavFile.name, filePath = wavFile.absolutePath, muted = false)
                                            val cues = SharedProAnimationEngine.analyzePcmToVisemes(wav.samples, wav.sampleRateHz, project.fps)
                                            project.lipSyncCues.clear()
                                            project.lipSyncCues.addAll(cues)
                                            status = "Gravação salva (${wavFile.name}): ${cues.size} visemas!"
                                            tick++; onChanged()
                                        }
                                    } else {
                                        status = "Nenhum áudio capturado."
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (recording) palette.danger else Color(0xFFEC407A),
                                contentColor = Color.White
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Mic, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(if (recording) "Parar & Analisar" else "Gravar Voz", fontSize = 10.5.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                DesktopStorage.chooseOpenFile("Selecionar Áudio WAV (PCM 16-bit)", "wav")?.let { f ->
                                    val wav = SharedProAnimationEngine.parseWavPcm16(f.readBytes())
                                    if (wav != null) {
                                        project.audioTrack = AudioTrackInfo(name = f.name, filePath = f.absolutePath, muted = false)
                                        val cues = SharedProAnimationEngine.analyzePcmToVisemes(wav.samples, wav.sampleRateHz, project.fps)
                                        project.lipSyncCues.clear()
                                        project.lipSyncCues.addAll(cues)
                                        status = "${cues.size} visemas detectados em ${wav.sampleRateHz} Hz!"
                                        tick++; onChanged()
                                    } else {
                                        status = "Formato inválido. Use WAV PCM 16-bit."
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Abrir WAV", fontSize = 10.5.sp)
                        }
                    }
                    if (recording) {
                        Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(palette.panelAlt)) {
                            Box(Modifier.fillMaxWidth(micLevel.coerceIn(0.02f, 1f)).height(10.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFF00E676)))
                        }
                    }
                    if (status.isNotBlank()) Text(status, fontSize = 10.5.sp, color = Color(0xFF00E676))
                    Column(modifier = Modifier.height(210.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        if (project.lipSyncCues.isEmpty()) {
                            Text("Nenhum visema analisado ainda.", fontSize = 11.sp, color = palette.textDim)
                        } else {
                            project.lipSyncCues.forEach { cue ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(palette.panelAlt)
                                        .clickable { onJumpToFrame(cue.frameIndex.coerceIn(0, (project.frames.size - 1).coerceAtLeast(0))) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Q${cue.frameIndex + 1}", fontSize = 10.5.sp, color = palette.accent, fontWeight = FontWeight.Bold, modifier = Modifier.width(44.dp))
                                    Text("${cue.viseme.code} — ${cue.viseme.labelPt}", fontSize = 11.sp, color = palette.text, modifier = Modifier.weight(1f))
                                    Box(Modifier.width((cue.intensity * 64f).dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(palette.secondary))
                                }
                            }
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = {
                                project.cameraKeyframes.removeAll { it.frameIndex == activeFrame }
                                project.cameraKeyframes.add(
                                    SharedCamera2DKeyframe(
                                        frameIndex = activeFrame,
                                        panX = currentPanX,
                                        panY = currentPanY,
                                        zoom = currentZoom,
                                        rotationDeg = currentRotationDeg,
                                        ease = SharedEaseKind.EASE_IN_OUT
                                    )
                                )
                                project.cameraKeyframes.sortBy { it.frameIndex }
                                status = "Keyframe salvo no quadro ${activeFrame + 1}!"
                                tick++; onChanged()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)
                        ) {
                            Icon(Icons.Default.Add, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Gravar Keyframe (Q${activeFrame + 1})", fontSize = 10.5.sp)
                        }
                    }
                    if (status.isNotBlank()) Text(status, fontSize = 10.5.sp, color = Color(0xFF00E676))
                    Column(modifier = Modifier.height(210.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (project.cameraKeyframes.isEmpty()) {
                            Text("Sem keyframes de câmera. Posicione o zoom/pan e grave no quadro atual.", fontSize = 11.sp, color = palette.textDim)
                        } else {
                            project.cameraKeyframes.forEach { kf ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(palette.panelAlt)
                                        .clickable { onJumpToFrame(kf.frameIndex) }
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Q${kf.frameIndex + 1}", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = palette.accent, modifier = Modifier.width(42.dp))
                                    Text("Zoom ${(kf.zoom * 100).roundToInt()}% • Giro ${kf.rotationDeg.roundToInt()}° • ${kf.ease.labelPt}", fontSize = 10.5.sp, color = palette.text, modifier = Modifier.weight(1f))
                                    Icon(Icons.Default.Delete, "Excluir", tint = palette.danger, modifier = Modifier.size(15.dp).clickable {
                                        project.cameraKeyframes.removeAll { it.frameIndex == kf.frameIndex }
                                        tick++; onChanged()
                                    })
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
fun SymbolLibraryDialog(
    symbols: MutableList<SharedSymbolDef>,
    activeLayer: Layer?,
    palette: ResolvedPalette,
    onInsertSymbol: (SharedSymbolDef) -> Unit,
    onChanged: () -> Unit,
    onDismiss: () -> Unit
) {
    var nameDraft by remember { mutableStateOf("Símbolo ${symbols.size + 1}") }
    var tick by remember { mutableIntStateOf(0) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = palette.panel,
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.7f)),
            modifier = Modifier.width(400.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val _t = tick
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Biblioteca de Símbolos / Cut-Out", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                    Icon(Icons.Default.Close, "Fechar", tint = palette.textDim, modifier = Modifier.size(18.dp).clickable(onClick = onDismiss))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = nameDraft, onValueChange = { nameDraft = it }, singleLine = true, label = { Text("Nome") }, modifier = Modifier.weight(1f))
                    Button(
                        enabled = activeLayer != null && activeLayer.strokes.isNotEmpty(),
                        onClick = {
                            val layer = activeLayer ?: return@Button
                            val def = SharedSymbolDef(
                                id = UUID.randomUUID().toString(),
                                name = nameDraft.trim().ifEmpty { "Símbolo" },
                                strokes = layer.strokes.map { s ->
                                    SharedSymbolStroke(
                                        tool = s.tool,
                                        colorArgb = s.colorArgb,
                                        brushSize = s.brushSize,
                                        opacity = s.opacity,
                                        text = s.text,
                                        points = s.points.map { SharedSymbolPoint(it.x, it.y, it.pressure) }
                                    )
                                }
                            )
                            symbols.add(def)
                            nameDraft = "Símbolo ${symbols.size + 1}"
                            tick++; onChanged()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)
                    ) { Text("Salvar Camada", fontSize = 10.5.sp) }
                }
                HorizontalDivider(color = palette.border)
                Column(modifier = Modifier.height(220.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (symbols.isEmpty()) {
                        Text("Desenhe na camada atual e salve como Símbolo reutilizável para Cut-Out.", fontSize = 11.sp, color = palette.textDim)
                    } else {
                        symbols.forEach { sym ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(palette.panelAlt).padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${sym.name} (${sym.strokes.size} traços)", fontSize = 11.sp, color = palette.text, modifier = Modifier.weight(1f))
                                OutlinedButton(onClick = { onInsertSymbol(sym); onDismiss() }) { Text("Inserir", fontSize = 10.sp) }
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.Default.Delete, "Excluir", tint = palette.danger, modifier = Modifier.size(16.dp).clickable {
                                    symbols.removeAll { it.id == sym.id }
                                    tick++; onChanged()
                                })
                            }
                        }
                    }
                }
            }
        }
    }
}
