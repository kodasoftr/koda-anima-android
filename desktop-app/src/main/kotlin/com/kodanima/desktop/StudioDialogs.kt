package com.kodanima.desktop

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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlin.math.roundToInt

private val QUICK_SWATCHES: List<Int> = listOf(
    0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFF987EDC.toInt(), 0xFF00E5FF.toInt(),
    0xFFFF5E7E.toInt(), 0xFFFFB74D.toInt(), 0xFF00E676.toInt(), 0xFF2979FF.toInt(),
    0xFFE53935.toInt(), 0xFF8E24AA.toInt(), 0xFF6D4C41.toInt(), 0xFF607D8B.toInt()
)

@Composable
fun VideoExportDialog(
    project: AnimationProject,
    settings: VideoExportSettings,
    progress: VideoExportProgress,
    statusMessage: String,
    probe: FfmpegProbeReport,
    palette: ResolvedPalette,
    onSettingsChange: (VideoExportSettings) -> Unit,
    onRefreshFfmpeg: () -> Unit,
    onStartExport: () -> Unit,
    onCancelExport: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = { if (!progress.running) onDismiss() }) {
        Surface(
            color = palette.panel,
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.7f)),
            modifier = Modifier.width(470.dp)
        ) {
            Column(modifier = Modifier.padding(18.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Movie, null, tint = palette.accent, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Exportar Vídeo / GIF / PNG", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                    if (!progress.running) {
                        Icon(Icons.Default.Close, "Fechar", tint = palette.textDim, modifier = Modifier.size(20.dp).clickable(onClick = onDismiss))
                    }
                }

                // FFmpeg Detection Status Card
                Surface(
                    color = palette.panelAlt,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (probe.isAvailable) "FFmpeg detectado (${probe.availableEncoders.size - 1} encoders)" else "FFmpeg não encontrado (GIF e PNG funcionam nativamente)",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (probe.isAvailable) Color(0xFF00E676) else Color(0xFFFFB74D)
                            )
                            Text(
                                probe.versionLine ?: if (VideoExporterDesktop.isWindows()) "Windows: winget install Gyan.FFmpeg" else "Linux: sudo apt install ffmpeg",
                                fontSize = 10.sp,
                                color = palette.textDim,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(onClick = onRefreshFfmpeg) {
                            Text("Verificar", fontSize = 10.sp)
                        }
                    }
                }

                Text("Formato", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.text)
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    VideoExportFormat.entries.forEach { fmt ->
                        val sel = settings.format == fmt
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) palette.accent else palette.panelAlt)
                                .border(1.dp, if (sel) palette.accent else palette.border, RoundedCornerShape(8.dp))
                                .clickable { onSettingsChange(settings.copy(format = fmt)) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(fmt.labelPt, fontSize = 10.5.sp, color = if (sel) palette.accentFg else palette.text)
                        }
                    }
                }

                if (settings.format.needsFfmpeg) {
                    Text("Encoder de Hardware / CPU", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.text)
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val encs = if (probe.isAvailable) probe.availableEncoders else listOf(VideoExportEncoder.AUTO)
                        encs.forEach { enc ->
                            val sel = settings.encoder == enc
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (sel) palette.accent else palette.panelAlt)
                                    .clickable { onSettingsChange(settings.copy(encoder = enc)) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(enc.labelPt, fontSize = 10.5.sp, color = if (sel) palette.accentFg else palette.text)
                            }
                        }
                    }
                }

                Text("Qualidade", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.text)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    VideoExportQuality.entries.forEach { q ->
                        val sel = settings.quality == q
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) palette.accent else palette.panelAlt)
                                .clickable { onSettingsChange(settings.copy(quality = q)) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(q.labelPt, fontSize = 10.5.sp, color = if (sel) palette.accentFg else palette.text)
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    val fpsEff = if (settings.fpsOverride > 0) settings.fpsOverride else project.fps
                    Text("FPS: $fpsEff", fontSize = 12.sp, color = palette.text, modifier = Modifier.width(68.dp))
                    Slider(
                        value = fpsEff.toFloat(),
                        onValueChange = { onSettingsChange(settings.copy(fpsOverride = it.roundToInt().coerceIn(1, 60))) },
                        valueRange = 1f..60f,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (settings.format.needsFfmpeg && project.audioTrack.filePath != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = settings.includeAudio,
                            onCheckedChange = { onSettingsChange(settings.copy(includeAudio = it)) }
                        )
                        Text("Incluir trilha Música (${project.audioTrack.name})", fontSize = 11.5.sp, color = palette.text)
                    }
                }
                if (settings.format == VideoExportFormat.GIF_ANIMATED) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = settings.loopGif,
                            onCheckedChange = { onSettingsChange(settings.copy(loopGif = it)) }
                        )
                        Text("Loop infinito no GIF", fontSize = 11.5.sp, color = palette.text)
                    }
                }

                Text(
                    "Saída: ${project.width}×${project.height} • ${project.frames.sumOf { it.holdCount.coerceAtLeast(1) }} quadros totais",
                    fontSize = 11.sp,
                    color = palette.textDim
                )

                if (progress.running) {
                    LinearProgressIndicator(progress = { progress.fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    Text(progress.message, fontSize = 11.sp, color = palette.secondary)
                } else if (statusMessage.isNotBlank()) {
                    Text(statusMessage, fontSize = 11.sp, color = if (statusMessage.startsWith("Falha") || statusMessage.contains("não encontrado")) palette.danger else Color(0xFF00E676))
                }

                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    if (progress.running) {
                        OutlinedButton(onClick = onCancelExport) { Text("Cancelar") }
                    } else {
                        OutlinedButton(onClick = onDismiss) { Text("Fechar") }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = onStartExport,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)
                        ) {
                            Text("Renderizar")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FloatingColorPickerModal(
    currentColorArgb: Int,
    palette: ResolvedPalette,
    onColorChange: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val awt = java.awt.Color(currentColorArgb, true)
    val initHsv = FloatArray(3)
    java.awt.Color.RGBtoHSB(awt.red, awt.green, awt.blue, initHsv)
    var hue by remember(currentColorArgb) { mutableFloatStateOf(initHsv[0] * 360f) }
    var sat by remember(currentColorArgb) { mutableFloatStateOf(initHsv[1]) }
    var valC by remember(currentColorArgb) { mutableFloatStateOf(initHsv[2]) }

    fun emit() {
        val rgb = java.awt.Color.HSBtoRGB(hue / 360f, sat.coerceIn(0f, 1f), valC.coerceIn(0f, 1f))
        onColorChange(rgb or 0xFF000000.toInt())
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = palette.panel,
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.65f)),
            modifier = Modifier.width(300.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(26.dp).clip(CircleShape).background(Color(currentColorArgb)).border(1.5.dp, palette.text, CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text("Seletor de Cor (HSV)", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = palette.text, modifier = Modifier.weight(1f))
                    Icon(Icons.Default.Close, "Fechar", tint = palette.textDim, modifier = Modifier.size(18.dp).clickable(onClick = onDismiss))
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(16.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Brush.horizontalGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)))
                )
                Slider(value = hue, onValueChange = { hue = it; emit() }, valueRange = 0f..360f)
                Text("Saturação: ${(sat * 100).roundToInt()}%", fontSize = 11.sp, color = palette.textDim)
                Slider(value = sat, onValueChange = { sat = it; emit() }, valueRange = 0f..1f)
                Text("Brilho: ${(valC * 100).roundToInt()}%", fontSize = 11.sp, color = palette.textDim)
                Slider(value = valC, onValueChange = { valC = it; emit() }, valueRange = 0f..1f)
                HorizontalDivider(color = palette.border)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    QUICK_SWATCHES.forEach { sw ->
                        Box(
                            Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(sw))
                                .border(1.dp, palette.border, CircleShape)
                                .clickable { onColorChange(sw) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FloatingQuickPalette(
    activeColorArgb: Int,
    palette: ResolvedPalette,
    onPickColor: (Int) -> Unit,
    onClose: () -> Unit
) {
    var offsetX by remember { mutableFloatStateOf(100f) }
    var offsetY by remember { mutableFloatStateOf(90f) }

    Surface(
        color = palette.panel.copy(alpha = 0.95f),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.7f)),
        modifier = Modifier
            .padding(start = offsetX.coerceAtLeast(0f).dp, top = offsetY.coerceAtLeast(0f).dp)
            .width(176.dp)
    ) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectDragGestures { _, drag ->
                            offsetX = (offsetX + drag.x * 0.55f).coerceIn(0f, 900f)
                            offsetY = (offsetY + drag.y * 0.55f).coerceIn(0f, 520f)
                        }
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Palheta Rápida (Q)", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                Icon(Icons.Default.Close, "Fechar", tint = palette.textDim, modifier = Modifier.size(16.dp).clickable(onClick = onClose))
            }
            for (row in QUICK_SWATCHES.chunked(4)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { sw ->
                        val sel = sw == activeColorArgb
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(sw))
                                .border(if (sel) 2.dp else 1.dp, if (sel) palette.accent else palette.border, RoundedCornerShape(8.dp))
                                .clickable { onPickColor(sw) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FloatingLayersPanel(
    frame: AnimationFrame,
    activeLayerIndex: Int,
    palette: ResolvedPalette,
    onSelectLayer: (Int) -> Unit,
    onAddLayer: () -> Unit,
    onDuplicateLayer: (Int) -> Unit,
    onDeleteLayer: (Int) -> Unit,
    onToggleVis: (Int) -> Unit,
    onToggleLock: (Int) -> Unit,
    onOpacityChange: (Int, Float) -> Unit,
    onClose: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        color = palette.panel.copy(alpha = 0.96f),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.6f)),
        modifier = modifier.width(236.dp)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Camadas", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                Icon(Icons.Default.Add, "Nova Camada", tint = palette.accent, modifier = Modifier.size(18.dp).clickable(onClick = onAddLayer))
                if (onClose != null) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Default.Close, "Fechar", tint = palette.textDim, modifier = Modifier.size(16.dp).clickable(onClick = onClose))
                }
            }
            frame.layers.getOrNull(activeLayerIndex)?.let { active ->
                Text("Opacidade: ${(active.opacity * 100).roundToInt()}%", fontSize = 10.sp, color = palette.textDim)
                Slider(value = active.opacity, onValueChange = { onOpacityChange(activeLayerIndex, it) }, valueRange = 0f..1f)
            }
            HorizontalDivider(color = palette.border)
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                frame.layers.indices.reversed().forEach { li ->
                    val l = frame.layers[li]
                    val sel = li == activeLayerIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) palette.accent.copy(alpha = 0.28f) else palette.panelAlt)
                            .border(1.dp, if (sel) palette.accent else Color.Transparent, RoundedCornerShape(8.dp))
                            .clickable { onSelectLayer(li) }
                            .padding(horizontal = 6.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(if (l.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff, null, tint = palette.text, modifier = Modifier.size(15.dp).clickable { onToggleVis(li) })
                        Text(l.name, fontSize = 11.sp, color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Icon(if (l.locked) Icons.Default.Lock else Icons.Default.LockOpen, null, tint = if (l.locked) palette.accent else palette.textDim, modifier = Modifier.size(14.dp).clickable { onToggleLock(li) })
                        Icon(Icons.Default.ContentCopy, null, tint = palette.textDim, modifier = Modifier.size(14.dp).clickable { onDuplicateLayer(li) })
                        Icon(Icons.Default.Delete, null, tint = palette.danger, modifier = Modifier.size(14.dp).clickable { onDeleteLayer(li) })
                    }
                }
            }
        }
    }
}

@Composable
fun TextInputOverlayDialog(
    initialText: String,
    palette: ResolvedPalette,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(initialText) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(color = palette.panel, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.2.dp, palette.accent)) {
            Column(modifier = Modifier.padding(16.dp).width(300.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Inserir Texto no Quadro", fontWeight = FontWeight.Bold, color = palette.text)
                OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, placeholder = { Text("Digite o texto...") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { if (text.isNotBlank()) onConfirm(text.trim()) else onDismiss() },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)
                    ) { Text("Inserir") }
                }
            }
        }
    }
}
