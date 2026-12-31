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
import androidx.compose.runtime.mutableIntStateOf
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
import com.kodanima.shared.animation.SharedBone2D
import com.kodanima.shared.animation.SharedColorFilterParams
import com.kodanima.shared.animation.SharedRigAndFilterEngine
import com.kodanima.shared.canvas.SharedCanvasGeometry
import com.kodanima.shared.canvas.SharedLayerBlendMode
import java.util.UUID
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

                Text("Anti-Aliasing (Pós-Processamento)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.text)
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    com.kodanima.shared.platform.SharedAntiAliasingMode.entries.forEach { aa ->
                        val sel = settings.antiAliasing == aa.id
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) palette.accent else palette.panelAlt)
                                .clickable { onSettingsChange(settings.copy(antiAliasing = aa.id)) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(aa.labelPt, fontSize = 10.5.sp, color = if (sel) palette.accentFg else palette.text)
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
    val initHsv = remember(currentColorArgb) { SharedCanvasGeometry.argbToHsv(currentColorArgb) }
    var hue by remember(currentColorArgb) { mutableFloatStateOf(initHsv[0]) }
    var sat by remember(currentColorArgb) { mutableFloatStateOf(initHsv[1]) }
    var valC by remember(currentColorArgb) { mutableFloatStateOf(initHsv[2]) }

    fun emit() {
        onColorChange(SharedCanvasGeometry.hsvToArgb(hue, sat, valC, 1f))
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
    onBlendModeChange: (Int, String) -> Unit = { _, _ -> },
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
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SharedLayerBlendMode.entries.forEach { bm ->
                        val sel = active.blendMode.equals(bm.id, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (sel) palette.accent else palette.panelAlt)
                                .clickable { onBlendModeChange(activeLayerIndex, bm.id) }
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                        ) {
                            Text(bm.labelPt, fontSize = 9.sp, color = if (sel) palette.accentFg else palette.text)
                        }
                    }
                }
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

@Composable
fun ColorFilterModal(
    expressionMode: Int,
    palette: ResolvedPalette,
    onExpressionModeChange: (Int) -> Unit,
    onApplyToActiveLayer: (SharedColorFilterParams) -> Unit,
    onDismiss: () -> Unit
) {
    var localExpr by remember { mutableIntStateOf(expressionMode) }
    var brightness by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(1f) }
    var saturation by remember { mutableFloatStateOf(1f) }
    var sepia by remember { mutableStateOf(false) }
    var invert by remember { mutableStateOf(false) }
    var posterizeLevels by remember { mutableIntStateOf(0) }

    val params = SharedColorFilterParams(
        expressionMode = localExpr,
        brightness = brightness,
        contrast = contrast,
        saturation = saturation,
        invert = invert,
        sepia = sepia,
        posterizeLevels = posterizeLevels
    )
    val previewSwatches = remember {
        listOf(0xFFE53935.toInt(), 0xFF2979FF.toInt(), 0xFF00E676.toInt(), 0xFFFFB74D.toInt(), 0xFF987EDC.toInt(), 0xFF202028.toInt())
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = palette.panel,
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.7f)),
            modifier = Modifier.width(400.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Filtros de Cor & Expressão", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                    Icon(Icons.Default.Close, "Fechar", tint = palette.textDim, modifier = Modifier.size(18.dp).clickable(onClick = onDismiss))
                }
                Text("Modo de Expressão (Clip Mode — Preview em Tempo Real)", fontSize = 11.sp, color = palette.textDim)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Colorido", 1 to "Cinza Rec.709", 2 to "Mono 1-bit").forEach { (id, lbl) ->
                        val sel = localExpr == id
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) palette.accent else palette.panelAlt)
                                .border(1.dp, if (sel) palette.accent else palette.border, RoundedCornerShape(8.dp))
                                .clickable {
                                    localExpr = id
                                    onExpressionModeChange(id)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(lbl, fontSize = 10.5.sp, color = if (sel) palette.accentFg else palette.text)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Prévia:", fontSize = 10.5.sp, color = palette.textDim)
                    previewSwatches.forEach { sw ->
                        val filtered = SharedRigAndFilterEngine.applyColorFilter(sw, params)
                        Box(
                            Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(filtered))
                                .border(1.dp, palette.border, RoundedCornerShape(6.dp))
                        )
                    }
                }
                HorizontalDivider(color = palette.border)
                Text("Brilho: ${(brightness * 100).roundToInt()}%", fontSize = 11.sp, color = palette.text)
                Slider(value = brightness, onValueChange = { brightness = it }, valueRange = -0.8f..0.8f)
                Text("Contraste: ${(contrast * 100).roundToInt()}%", fontSize = 11.sp, color = palette.text)
                Slider(value = contrast, onValueChange = { contrast = it }, valueRange = 0.25f..2.2f)
                Text("Saturação: ${(saturation * 100).roundToInt()}%", fontSize = 11.sp, color = palette.text)
                Slider(value = saturation, onValueChange = { saturation = it }, valueRange = 0f..2f)
                Text("Posterize: ${if (posterizeLevels == 0) "Desligado" else "$posterizeLevels níveis"}", fontSize = 11.sp, color = palette.text)
                Slider(value = posterizeLevels.toFloat(), onValueChange = { v ->
                    val r = v.roundToInt()
                    posterizeLevels = if (r <= 1) 0 else r.coerceIn(2, 8)
                }, valueRange = 0f..8f)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = sepia, onCheckedChange = { sepia = it })
                        Text("Sépia", fontSize = 11.sp, color = palette.text)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = invert, onCheckedChange = { invert = it })
                        Text("Inverter", fontSize = 11.sp, color = palette.text)
                    }
                }
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = {
                        brightness = 0f; contrast = 1f; saturation = 1f; sepia = false; invert = false; posterizeLevels = 0
                    }) { Text("Resetar", fontSize = 11.sp) }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = onDismiss) { Text("Fechar", fontSize = 11.sp) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onApplyToActiveLayer(params) },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)
                    ) { Text("Aplicar na Camada", fontSize = 11.sp) }
                }
            }
        }
    }
}

@Composable
fun RigBonesDialog(
    project: AnimationProject,
    showBones: Boolean,
    palette: ResolvedPalette,
    onToggleShowBones: (Boolean) -> Unit,
    onBonesChanged: () -> Unit,
    onDismiss: () -> Unit
) {
    var tick by remember { mutableIntStateOf(0) }
    var selectedId by remember { mutableStateOf(project.bones.firstOrNull()?.id) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = palette.panel,
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.7f)),
            modifier = Modifier.width(420.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Rig 2D — Esqueleto FK", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                    Icon(Icons.Default.Close, "Fechar", tint = palette.textDim, modifier = Modifier.size(18.dp).clickable(onClick = onDismiss))
                }
                val _t = tick
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = showBones, onCheckedChange = { onToggleShowBones(it); onBonesChanged() })
                    Text("Mostrar overlay dos bones no canvas", fontSize = 11.5.sp, color = palette.text)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = {
                        val b = SharedBone2D(
                            id = UUID.randomUUID().toString(),
                            name = "Bone Raiz ${project.bones.size + 1}",
                            parentId = null,
                            localX = project.width * 0.5f,
                            localY = project.height * 0.45f,
                            length = 95f,
                            localAngleDeg = -90f
                        )
                        project.bones.add(b)
                        selectedId = b.id
                        tick++; onBonesChanged()
                    }) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Raiz", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        enabled = project.bones.isNotEmpty(),
                        onClick = {
                            val parent = project.bones.firstOrNull { it.id == selectedId } ?: project.bones.lastOrNull() ?: return@OutlinedButton
                            val b = SharedBone2D(
                                id = UUID.randomUUID().toString(),
                                name = "Osso Filho ${project.bones.size + 1}",
                                parentId = parent.id,
                                localX = 0f,
                                localY = 0f,
                                length = 75f,
                                localAngleDeg = 25f
                            )
                            project.bones.add(b)
                            selectedId = b.id
                            tick++; onBonesChanged()
                        }
                    ) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Filho FK", fontSize = 11.sp)
                    }
                }
                HorizontalDivider(color = palette.border)
                if (project.bones.isEmpty()) {
                    Text("Nenhum osso criado. Adicione um Bone Raiz para iniciar o esqueleto FK.", fontSize = 11.sp, color = palette.textDim)
                } else {
                    project.bones.forEachIndexed { idx, bone ->
                        val sel = bone.id == selectedId
                        Surface(
                            color = if (sel) palette.accent.copy(alpha = 0.22f) else palette.panelAlt,
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, if (sel) palette.accent else palette.border),
                            modifier = Modifier.fillMaxWidth().clickable { selectedId = bone.id }
                        ) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "${bone.name}${if (bone.parentId != null) " (filho)" else " (raiz)"} • ${bone.localAngleDeg.roundToInt()}°",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.text,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(Icons.Default.Delete, "Excluir", tint = palette.danger, modifier = Modifier.size(16.dp).clickable {
                                        val removedId = bone.id
                                        project.bones.removeAll { it.id == removedId || it.parentId == removedId }
                                        if (selectedId == removedId) selectedId = project.bones.firstOrNull()?.id
                                        tick++; onBonesChanged()
                                    })
                                }
                                if (sel) {
                                    Text("Ângulo local: ${bone.localAngleDeg.roundToInt()}°", fontSize = 10.sp, color = palette.textDim)
                                    Slider(
                                        value = bone.localAngleDeg,
                                        onValueChange = { ang ->
                                            project.bones[idx] = bone.copy(localAngleDeg = ang)
                                            tick++; onBonesChanged()
                                        },
                                        valueRange = -180f..180f
                                    )
                                    Text("Comprimento: ${bone.length.roundToInt()} px", fontSize = 10.sp, color = palette.textDim)
                                    Slider(
                                        value = bone.length,
                                        onValueChange = { len ->
                                            project.bones[idx] = bone.copy(length = len)
                                            tick++; onBonesChanged()
                                        },
                                        valueRange = 20f..260f
                                    )
                                }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)
                    ) { Text("Concluir", fontSize = 11.sp) }
                }
            }
        }
    }
}

@Composable
fun ProjectPropertiesDialog(
    project: AnimationProject,
    palette: ResolvedPalette,
    onApply: (name: String, width: Int, height: Int, fps: Int) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(project.name) }
    var width by remember { mutableIntStateOf(project.width) }
    var height by remember { mutableIntStateOf(project.height) }
    var fpsText by remember { mutableStateOf(project.fps.toString()) }
    val presets = listOf(
        Triple("HD 1280×720", 1280, 720),
        Triple("FHD 1920×1080", 1920, 1080),
        Triple("Vertical 1080×1920", 1080, 1920),
        Triple("Quadrado 1080×1080", 1080, 1080),
        Triple("4K 3840×2160", 3840, 2160)
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = palette.panel,
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.7f)),
            modifier = Modifier.width(380.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Propriedades do Projeto", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                    Icon(Icons.Default.Close, "Fechar", tint = palette.textDim, modifier = Modifier.size(18.dp).clickable(onClick = onDismiss))
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nome") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Resolução do Canvas", fontSize = 11.sp, color = palette.textDim)
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { (lbl, w, h) ->
                        val sel = width == w && height == h
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) palette.accent else palette.panelAlt)
                                .border(1.dp, if (sel) palette.accent else palette.border, RoundedCornerShape(8.dp))
                                .clickable { width = w; height = h }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Text(lbl, fontSize = 10.sp, color = if (sel) palette.accentFg else palette.text)
                        }
                    }
                }
                Text("Atual: ${width}×${height}", fontSize = 11.sp, color = palette.textDim)
                OutlinedTextField(value = fpsText, onValueChange = { fpsText = it }, label = { Text("FPS (1 a 120)") }, singleLine = true, modifier = Modifier.width(130.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val clean = name.trim().ifEmpty { project.name }
                            val fps = fpsText.trim().toIntOrNull()?.coerceIn(1, 120) ?: project.fps
                            onApply(clean, width, height, fps)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)
                    ) { Text("Salvar") }
                }
            }
        }
    }
}
