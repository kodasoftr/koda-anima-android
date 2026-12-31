package com.kodanima.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

private val TimelineNeonPink = Color(0xFFFF3366)
private val FPS_PRESETS = listOf(6, 8, 12, 15, 24, 30, 60)

@Composable
private fun CompactTlIconBtn(
    onClick: () -> Unit,
    active: Boolean = false,
    palette: ResolvedPalette,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) palette.accent.copy(alpha = 0.28f) else Color.Transparent)
            .border(0.8.dp, if (active) palette.accent else Color.Transparent, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

@Composable
private fun CompactTlPill(
    label: String,
    active: Boolean = false,
    accentOverride: Color? = null,
    palette: ResolvedPalette,
    onClick: () -> Unit
) {
    val bg = when {
        active && accentOverride != null -> accentOverride.copy(alpha = 0.26f)
        active -> palette.accent
        else -> palette.panelAlt
    }
    val border = when {
        active && accentOverride != null -> accentOverride
        active -> palette.accent
        else -> palette.border
    }
    val fg = when {
        active && accentOverride != null -> accentOverride
        active -> palette.accentFg
        else -> palette.text
    }
    Box(
        modifier = Modifier
            .height(24.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(0.8.dp, border, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = fg)
    }
}

@Composable
private fun TimelineZoomControls(
    frameWidthDp: Float,
    palette: ResolvedPalette,
    onResizeFrameWidth: (Float) -> Unit
) {
    val pct = ((frameWidthDp / 52f) * 100f).roundToInt()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        CompactTlIconBtn(
            onClick = { onResizeFrameWidth((frameWidthDp - 10f).coerceIn(20f, 140f)) },
            palette = palette
        ) {
            Icon(Icons.Default.ZoomOut, "Diminuir Zoom da Timeline", tint = palette.text, modifier = Modifier.size(15.dp))
        }
        Text(
            "${pct}%",
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            color = palette.accent,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .clickable { onResizeFrameWidth(52f) }
                .padding(horizontal = 3.dp, vertical = 2.dp)
        )
        CompactTlIconBtn(
            onClick = { onResizeFrameWidth((frameWidthDp + 10f).coerceIn(20f, 140f)) },
            palette = palette
        ) {
            Icon(Icons.Default.ZoomIn, "Aumentar Zoom da Timeline", tint = palette.text, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
private fun TimecodeRulerStrip(
    frames: List<AnimationFrame>,
    fps: Int,
    activeFrame: Int,
    cellWidthDp: Float,
    playheadColor: Color,
    palette: ResolvedPalette,
    onSelectFrame: (Int) -> Unit
) {
    val safeFps = max(1, fps)
    val cellW = cellWidthDp.coerceIn(20f, 140f).dp
    var elapsedFrames = 0
    Row(modifier = Modifier.fillMaxHeight()) {
        frames.forEachIndexed { fi, f ->
            val isCur = fi == activeFrame
            val sec = elapsedFrames.toFloat() / safeFps
            val isSecondMark = (elapsedFrames % safeFps == 0)
            val isHalfSecond = !isSecondMark && safeFps >= 8 && (elapsedFrames % (safeFps / 2) == 0)
            val showSecLabel = isSecondMark || (cellWidthDp >= 64f && isHalfSecond) || (fi == 0)
            elapsedFrames += max(1, f.holdCount)

            Box(
                modifier = Modifier
                    .width(cellW)
                    .fillMaxHeight()
                    .background(if (isCur) playheadColor.copy(alpha = 0.22f) else Color.Transparent)
                    .clickable { onSelectFrame(fi) }
            ) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    val tickH = when {
                        isSecondMark -> size.height * 0.62f
                        isHalfSecond -> size.height * 0.40f
                        else -> size.height * 0.24f
                    }
                    val tickColor = when {
                        isCur -> playheadColor
                        isSecondMark -> palette.accent.copy(alpha = 0.9f)
                        else -> palette.textDim.copy(alpha = 0.45f)
                    }
                    drawLine(
                        color = tickColor,
                        start = Offset(0f, size.height - tickH),
                        end = Offset(0f, size.height),
                        strokeWidth = if (isSecondMark || isCur) 1.6f else 0.9f
                    )
                    if (isCur) {
                        val needle = Path().apply {
                            moveTo(size.width * 0.5f - 4f, 0f)
                            lineTo(size.width * 0.5f + 4f, 0f)
                            lineTo(size.width * 0.5f, 6f)
                            close()
                        }
                        drawPath(needle, playheadColor)
                    }
                }
                if (showSecLabel) {
                    Text(
                        if (isSecondMark || fi == 0) "${sec.roundToInt()}s" else "${"%.1f".format(sec)}s",
                        fontSize = 8.sp,
                        fontWeight = if (isSecondMark || isCur) FontWeight.Bold else FontWeight.Normal,
                        color = if (isCur) playheadColor else if (isSecondMark) palette.accent else palette.textDim,
                        maxLines = 1,
                        modifier = Modifier.align(Alignment.TopStart).padding(start = 3.dp, top = 1.dp)
                    )
                }
            }
        }
    }
}

private fun formatTimecode(frameIdx: Int, frames: List<AnimationFrame>, fps: Int): String {
    val safeFps = max(1, fps)
    var acc = 0
    for (i in 0 until minOf(frameIdx, frames.size)) {
        acc += max(1, frames[i].holdCount)
    }
    val sec = acc.toFloat() / safeFps
    return "${"%.2f".format(sec)}s"
}

/**
 * 1:1 Android Mobile `Heritage Profissional` Timeline:
 * - Action bar: +, Trash, Up/Down, Eye, Color Dot, FPS picker, Lâmpada + %, Play, Loop, -1q, + Quadro, Inser, Zoom (- % +), Export
 * - Inline expandable `Opac. Cebola` slider tray when Onion Skin is active
 * - Real **Timecode Ruler** row with seconds ticks, playhead needle, click-to-scrub & scroll/Ctrl+Scroll zoom!
 * - `CAMADAS / ORDEM` track table with cyan playhead & keyframe bolinhas
 * - Dedicated `Música` audio track with waveform indicator + `Vídeo / Ref` track
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun HeritageProfissionalTimeline(
    project: AnimationProject,
    activeFrame: Int,
    activeLayer: Int,
    isPlaying: Boolean,
    loopEnabled: Boolean,
    onionSkin: Boolean,
    onionSkinAlpha: Float = 0.35f,
    activeColorArgb: Int,
    timelineHeightDp: Float,
    frameWidthDp: Float,
    palette: ResolvedPalette,
    onResizeHeight: (Float) -> Unit,
    onResizeFrameWidth: (Float) -> Unit,
    onChangeOnionAlpha: (Float) -> Unit = {},
    onChangeFps: (Int) -> Unit = {},
    onSelectFrame: (Int) -> Unit,
    onSelectLayer: (Int) -> Unit,
    onAddLayer: () -> Unit,
    onDeleteLayer: () -> Unit,
    onMoveLayerUp: () -> Unit,
    onMoveLayerDown: () -> Unit,
    onToggleLayerVis: (Int) -> Unit,
    onToggleLayerLock: (Int) -> Unit,
    onToggleOnion: () -> Unit,
    onTogglePlay: () -> Unit,
    onToggleLoop: () -> Unit,
    onAddFrame: () -> Unit,
    onDuplicateFrame: () -> Unit,
    onDeleteFrame: () -> Unit = {},
    onAttachAudio: () -> Unit,
    onToggleAudioMute: () -> Unit,
    onAttachReference: () -> Unit,
    onOpenColorPicker: () -> Unit,
    onOpenExport: () -> Unit,
    modifier: Modifier = Modifier
) {
    val frame = project.frames.getOrNull(activeFrame)
    val layers = frame?.layers ?: emptyList()
    val hScroll = rememberScrollState()
    val cellW = frameWidthDp.coerceIn(20f, 140f).dp
    val playheadColor = palette.secondary
    var fpsMenuOpen by remember { mutableStateOf(false) }
    var showOnionTray by remember { mutableStateOf(false) }
    val curTimecode = formatTimecode(activeFrame, project.frames, project.fps)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(timelineHeightDp.coerceIn(136f, 340f).dp)
            .onPointerEvent(PointerEventType.Scroll) { evt ->
                val dy = evt.changes.firstOrNull()?.scrollDelta?.y ?: return@onPointerEvent
                if (evt.keyboardModifiers.isCtrlPressed) {
                    val factor = if (dy < 0f) 1.14f else 0.88f
                    onResizeFrameWidth((frameWidthDp * factor).coerceIn(20f, 140f))
                    evt.changes.forEach { it.consume() }
                }
            },
        color = palette.panel.copy(alpha = 0.96f),
        shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Draggable top resize handle
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures { _, dragY ->
                            onResizeHeight((timelineHeightDp - dragY * 0.7f).coerceIn(136f, 340f))
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .width(44.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(palette.border)
                )
            }

            // Mobile-parity top action bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CompactTlIconBtn(onClick = onAddLayer, palette = palette) {
                    Icon(Icons.Default.Add, "Nova Camada", tint = palette.text, modifier = Modifier.size(16.dp))
                }
                CompactTlIconBtn(onClick = onDeleteLayer, palette = palette) {
                    Icon(Icons.Default.Delete, "Excluir Camada", tint = palette.textDim, modifier = Modifier.size(15.dp))
                }
                CompactTlIconBtn(onClick = onMoveLayerUp, palette = palette) {
                    Icon(Icons.Default.KeyboardArrowUp, "Mover acima", tint = palette.text, modifier = Modifier.size(16.dp))
                }
                CompactTlIconBtn(onClick = onMoveLayerDown, palette = palette) {
                    Icon(Icons.Default.KeyboardArrowDown, "Mover abaixo", tint = palette.text, modifier = Modifier.size(16.dp))
                }
                CompactTlIconBtn(onClick = { onToggleLayerVis(activeLayer) }, palette = palette) {
                    val vis = layers.getOrNull(activeLayer)?.visible ?: true
                    Icon(if (vis) Icons.Default.Visibility else Icons.Default.VisibilityOff, "Visibilidade", tint = palette.text, modifier = Modifier.size(15.dp))
                }
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color(activeColorArgb))
                        .border(1.5.dp, palette.text, CircleShape)
                        .clickable(onClick = onOpenColorPicker)
                )
                Spacer(Modifier.width(4.dp))
                // Live timecode & frame counter
                Text(
                    "${activeFrame + 1}/${max(1, project.frames.size)} • $curTimecode",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.secondary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                // Clickable FPS selector
                Box {
                    CompactTlPill(label = "${project.fps} FPS ▾", palette = palette, onClick = { fpsMenuOpen = true })
                    DropdownMenu(expanded = fpsMenuOpen, onDismissRequest = { fpsMenuOpen = false }) {
                        FPS_PRESETS.forEach { presetFps ->
                            DropdownMenuItem(
                                text = { Text("$presetFps FPS", fontSize = 11.5.sp, fontWeight = if (presetFps == project.fps) FontWeight.Bold else FontWeight.Normal) },
                                onClick = { onChangeFps(presetFps); fpsMenuOpen = false }
                            )
                        }
                    }
                }
                // Onion Skin % + Lâmpada toggle (exact Android style)
                if (onionSkin) {
                    CompactTlPill(
                        label = "% ${(onionSkinAlpha * 100).roundToInt()}",
                        active = true,
                        accentOverride = TimelineNeonPink,
                        palette = palette,
                        onClick = { showOnionTray = !showOnionTray }
                    )
                }
                CompactTlPill(
                    label = "Lâmpada",
                    active = onionSkin,
                    palette = palette,
                    onClick = {
                        onToggleOnion()
                        if (!onionSkin) showOnionTray = true
                    }
                )
                CompactTlIconBtn(onClick = onTogglePlay, active = isPlaying, palette = palette) {
                    Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Play", tint = if (isPlaying) palette.accent else palette.text, modifier = Modifier.size(18.dp))
                }
                CompactTlIconBtn(onClick = onToggleLoop, active = loopEnabled, palette = palette) {
                    Icon(Icons.Default.Loop, "Loop", tint = if (loopEnabled) palette.accent else palette.textDim, modifier = Modifier.size(15.dp))
                }
                CompactTlPill(label = "-1q", palette = palette, onClick = onDeleteFrame)
                CompactTlPill(label = "+ Quadro", active = true, palette = palette, onClick = onAddFrame)
                CompactTlPill(label = "Inser", palette = palette, onClick = onDuplicateFrame)
                CompactTlIconBtn(onClick = onOpenExport, palette = palette) {
                    Icon(Icons.Default.Movie, "Exportar Vídeo", tint = palette.secondary, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(4.dp))
                // Real Timeline Zoom (- % +) + P/M/G quick sizes
                TimelineZoomControls(frameWidthDp, palette, onResizeFrameWidth)
                for ((lbl, w) in listOf("P" to 32f, "M" to 52f, "G" to 82f)) {
                    CompactTlPill(lbl, abs(frameWidthDp - w) < 5f, palette = palette) { onResizeFrameWidth(w) }
                }
            }

            // Inline Onion Skin Opacity Slider Tray (matching Android TimelineBar.kt!)
            if (onionSkin && showOnionTray) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 2.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.bg.copy(alpha = 0.88f))
                        .border(1.dp, TimelineNeonPink.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Opac. Cebola", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TimelineNeonPink)
                    Slider(
                        value = onionSkinAlpha.coerceIn(0.05f, 1f),
                        onValueChange = onChangeOnionAlpha,
                        valueRange = 0.05f..1f,
                        modifier = Modifier.weight(1f).height(18.dp),
                        colors = SliderDefaults.colors(thumbColor = TimelineNeonPink, activeTrackColor = TimelineNeonPink)
                    )
                    Text("${(onionSkinAlpha.coerceIn(0.05f, 1f) * 100).roundToInt()}%", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TimelineNeonPink)
                    Icon(Icons.Default.Close, "Fechar", tint = palette.textDim, modifier = Modifier.size(15.dp).clickable { showOnionTray = false })
                }
            }

            // Track table header + Timecode Ruler + scrollable layer/audio/video rows
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
            ) {
                // === TIME CODE RULER ROW (Scroll directly on ruler to zoom!) ===
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                        .background(palette.bg.copy(alpha = 0.72f))
                        .border(0.5.dp, palette.border.copy(alpha = 0.6f))
                        .onPointerEvent(PointerEventType.Scroll) { evt ->
                            val dy = evt.changes.firstOrNull()?.scrollDelta?.y ?: return@onPointerEvent
                            val factor = if (dy < 0f) 1.15f else 0.87f
                            onResizeFrameWidth((frameWidthDp * factor).coerceIn(20f, 140f))
                            evt.changes.forEach { it.consume() }
                        }
                ) {
                    Box(
                        modifier = Modifier.width(142.dp).fillMaxHeight().padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text("TEMPO (${project.fps}fps) • Ctrl+Scroll", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = palette.accent, maxLines = 1)
                    }
                    Row(modifier = Modifier.weight(1f).horizontalScroll(hScroll).fillMaxHeight()) {
                        TimecodeRulerStrip(project.frames, project.fps, activeFrame, frameWidthDp, playheadColor, palette, onSelectFrame)
                    }
                }

                // Frame Numbers Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(20.dp)
                        .background(palette.panelAlt)
                        .border(0.5.dp, palette.border)
                ) {
                    Box(
                        modifier = Modifier.width(142.dp).fillMaxHeight().padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text("CAMADAS / ORDEM", fontSize = 8.8.sp, fontWeight = FontWeight.Bold, color = palette.textDim)
                    }
                    Row(modifier = Modifier.weight(1f).horizontalScroll(hScroll).fillMaxHeight()) {
                        project.frames.forEachIndexed { fi, f ->
                            val isCur = fi == activeFrame
                            Box(
                                modifier = Modifier
                                    .width(cellW)
                                    .fillMaxHeight()
                                    .background(if (isCur) playheadColor.copy(alpha = 0.28f) else Color.Transparent)
                                    .border(0.5.dp, if (isCur) playheadColor else palette.border.copy(alpha = 0.45f))
                                    .clickable { onSelectFrame(fi) },
                                contentAlignment = Alignment.Center
                            ) {
                                val lbl = if (f.holdCount > 1) "${fi + 1} (${f.holdCount}x)" else "${fi + 1}"
                                Text(lbl, fontSize = 9.sp, color = if (isCur) playheadColor else palette.textDim, fontWeight = if (isCur) FontWeight.Bold else FontWeight.Normal)
                            }
                        }
                    }
                }

                // Layer tracks with keyframe bolinha assist!
                layers.indices.reversed().forEach { li ->
                    val layer = layers[li]
                    val isSel = li == activeLayer
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(26.dp)
                            .background(if (isSel) palette.accent.copy(alpha = 0.16f) else Color.Transparent)
                            .border(0.5.dp, palette.border.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier
                                .width(142.dp)
                                .fillMaxHeight()
                                .clickable { onSelectLayer(li) }
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                if (layer.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                null,
                                tint = if (layer.visible) palette.text else palette.textDim,
                                modifier = Modifier.size(13.dp).clickable { onToggleLayerVis(li) }
                            )
                            Icon(
                                if (layer.locked) Icons.Default.Lock else Icons.Default.LockOpen,
                                null,
                                tint = if (layer.locked) palette.accent else palette.textDim,
                                modifier = Modifier.size(12.dp).clickable { onToggleLayerLock(li) }
                            )
                            Text(
                                layer.name,
                                fontSize = 10.sp,
                                color = if (isSel) palette.text else palette.textDim,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(modifier = Modifier.weight(1f).horizontalScroll(hScroll).fillMaxHeight()) {
                            project.frames.forEachIndexed { fi, f ->
                                val hasArt = f.layers.getOrNull(li)?.strokes?.isNotEmpty() == true
                                val isCur = fi == activeFrame
                                Box(
                                    modifier = Modifier
                                        .width(cellW)
                                        .fillMaxHeight()
                                        .background(if (isCur && isSel) palette.accent.copy(alpha = 0.25f) else Color.Transparent)
                                        .border(0.5.dp, if (isCur) playheadColor.copy(alpha = 0.7f) else palette.border.copy(alpha = 0.3f))
                                        .clickable {
                                            onSelectFrame(fi)
                                            onSelectLayer(li)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isCur) {
                                        Box(Modifier.width(1.6.dp).fillMaxHeight().background(playheadColor))
                                    }
                                    if (hasArt) {
                                        Box(
                                            Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(if (isSel) palette.accent else palette.text)
                                        )
                                    } else {
                                        Box(
                                            Modifier
                                                .size(5.dp)
                                                .clip(CircleShape)
                                                .border(0.9.dp, palette.textDim.copy(alpha = 0.4f), CircleShape)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Dedicated `Música` audio track (with waveform indicator when loaded!)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .border(0.5.dp, palette.border.copy(alpha = 0.45f))
                        .clickable(onClick = onAttachAudio),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.width(142.dp).padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.Audiotrack, null, tint = palette.secondary, modifier = Modifier.size(13.dp))
                        Text("Música", fontSize = 10.sp, color = palette.text, modifier = Modifier.weight(1f))
                        Icon(
                            if (project.audioTrack.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            null,
                            tint = palette.textDim,
                            modifier = Modifier.size(13.dp).clickable(onClick = onToggleAudioMute)
                        )
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                        if (project.audioTrack.name.isNotBlank() && !project.audioTrack.muted) {
                            val peaks = remember(project.audioTrack.filePath) {
                                DesktopVoiceAndAudioEngine.getWaveformPeaks(project.audioTrack.filePath, buckets = 160)
                            }
                            Canvas(modifier = Modifier.matchParentSize().padding(vertical = 3.dp, horizontal = 4.dp)) {
                                if (peaks.isNotEmpty()) {
                                    val barW = (size.width / peaks.size).coerceAtLeast(1.5f)
                                    peaks.forEachIndexed { idx, amp ->
                                        val x = idx * barW
                                        val hh = size.height * amp * 0.46f
                                        drawLine(palette.secondary.copy(alpha = 0.45f), Offset(x, size.height * 0.5f - hh), Offset(x, size.height * 0.5f + hh), (barW * 0.7f).coerceAtLeast(1.2f))
                                    }
                                } else {
                                    val step = 5f
                                    var x = 0f
                                    var i = 0
                                    while (x < size.width) {
                                        val amp = (abs(sin(i * 0.45)) * 0.35 + 0.12).toFloat()
                                        val hh = size.height * amp * 0.45f
                                        drawLine(palette.secondary.copy(alpha = 0.2f), Offset(x, size.height * 0.5f - hh), Offset(x, size.height * 0.5f + hh), 1.5f)
                                        x += step; i++
                                    }
                                }
                            }
                        }
                        Text(
                            if (project.audioTrack.name.isBlank()) "Clique para carregar trilha de áudio (.wav/.mp3/.ogg)"
                            else "${project.audioTrack.name}${if (project.audioTrack.muted) " (mudo)" else " — incluída no vídeo"}",
                            fontSize = 9.5.sp,
                            color = if (project.audioTrack.name.isBlank()) palette.textDim else palette.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                }

                // Dedicated `Vídeo / Referência` track
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .border(0.5.dp, palette.border.copy(alpha = 0.45f))
                        .clickable(onClick = onAttachReference),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.width(142.dp).padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.Videocam, null, tint = palette.accent, modifier = Modifier.size(13.dp))
                        Text("Vídeo / Ref", fontSize = 10.sp, color = palette.text)
                    }
                    Text(
                        if (project.referenceTrack.name.isBlank()) "Nenhuma mídia de vídeo/referência carregada"
                        else project.referenceTrack.name,
                        fontSize = 9.5.sp,
                        color = palette.textDim,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }
        }
    }
}

/**
 * 1:1 Android Mobile `Heritage Junior` Compact Timeline with Timecode Ruler & Scroll Zoom.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun HeritageJuniorTimeline(
    project: AnimationProject,
    activeFrame: Int,
    activeLayer: Int,
    isPlaying: Boolean,
    onionSkin: Boolean,
    onionSkinAlpha: Float = 0.35f,
    frameWidthDp: Float = 36f,
    palette: ResolvedPalette,
    onResizeFrameWidth: (Float) -> Unit = {},
    onChangeOnionAlpha: (Float) -> Unit = {},
    onChangeFps: (Int) -> Unit = {},
    onSelectFrame: (Int) -> Unit,
    onSelectLayer: (Int) -> Unit,
    onTogglePlay: () -> Unit,
    onPrevFrame: () -> Unit,
    onNextFrame: () -> Unit,
    onAddFrame: () -> Unit,
    onDeleteFrame: () -> Unit,
    onToggleOnion: () -> Unit,
    onOpenLayers: () -> Unit,
    onOpenExport: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalFrames = max(1, project.frames.size)
    val timeStr = formatTimecode(activeFrame, project.frames, project.fps)
    val playheadColor = palette.secondary
    val hScroll = rememberScrollState()
    val cellW = frameWidthDp.coerceIn(22f, 120f).dp
    var fpsMenuOpen by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .onPointerEvent(PointerEventType.Scroll) { evt ->
                val dy = evt.changes.firstOrNull()?.scrollDelta?.y ?: return@onPointerEvent
                if (evt.keyboardModifiers.isCtrlPressed) {
                    onResizeFrameWidth((frameWidthDp * if (dy < 0f) 1.15f else 0.87f).coerceIn(22f, 120f))
                    evt.changes.forEach { it.consume() }
                }
            },
        color = palette.panel.copy(alpha = 0.96f),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, palette.accent.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            ) {
                CompactTlIconBtn(onClick = onPrevFrame, palette = palette) {
                    Icon(Icons.Default.SkipPrevious, "Anterior", tint = palette.text, modifier = Modifier.size(16.dp))
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(palette.accent)
                        .clickable(onClick = onTogglePlay),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        "Play",
                        tint = palette.accentFg,
                        modifier = Modifier.size(18.dp)
                    )
                }
                CompactTlIconBtn(onClick = onNextFrame, palette = palette) {
                    Icon(Icons.Default.SkipNext, "Próximo", tint = palette.text, modifier = Modifier.size(16.dp))
                }
                Text(
                    "${activeFrame + 1}/$totalFrames • $timeStr",
                    fontSize = 10.5.sp,
                    color = palette.text,
                    fontWeight = FontWeight.Medium
                )
                Box {
                    CompactTlPill("${project.fps}fps ▾", false, palette = palette) { fpsMenuOpen = true }
                    DropdownMenu(expanded = fpsMenuOpen, onDismissRequest = { fpsMenuOpen = false }) {
                        FPS_PRESETS.forEach { pf ->
                            DropdownMenuItem(text = { Text("$pf FPS", fontSize = 11.5.sp) }, onClick = { onChangeFps(pf); fpsMenuOpen = false })
                        }
                    }
                }
                CompactTlPill("-1q", false, palette = palette, onClick = onDeleteFrame)
                CompactTlPill("+1q", true, palette = palette, onClick = onAddFrame)
                CompactTlIconBtn(onClick = onToggleOnion, active = onionSkin, palette = palette) {
                    Icon(Icons.Default.Lightbulb, "Onion (${(onionSkinAlpha * 100).roundToInt()}%)", tint = if (onionSkin) TimelineNeonPink else palette.textDim, modifier = Modifier.size(15.dp))
                }
                if (onionSkin) {
                    Slider(
                        value = onionSkinAlpha.coerceIn(0.05f, 1f),
                        onValueChange = onChangeOnionAlpha,
                        valueRange = 0.05f..1f,
                        modifier = Modifier.width(68.dp).height(18.dp),
                        colors = SliderDefaults.colors(thumbColor = TimelineNeonPink, activeTrackColor = TimelineNeonPink)
                    )
                }
                CompactTlIconBtn(onClick = onOpenLayers, palette = palette) {
                    Icon(Icons.Default.Folder, "Camadas", tint = palette.text, modifier = Modifier.size(15.dp))
                }
                CompactTlIconBtn(onClick = onOpenExport, palette = palette) {
                    Icon(Icons.Default.Videocam, "Exportar Vídeo", tint = palette.secondary, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(4.dp))
                TimelineZoomControls(frameWidthDp, palette, onResizeFrameWidth)
            }

            Spacer(Modifier.height(4.dp))

            // Timecode ruler above compact frames
            Row(modifier = Modifier.fillMaxWidth().height(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("TEMPO", fontSize = 8.sp, color = palette.accent, fontWeight = FontWeight.Bold, modifier = Modifier.width(68.dp))
                Row(modifier = Modifier.weight(1f).horizontalScroll(hScroll).fillMaxHeight()) {
                    TimecodeRulerStrip(project.frames, project.fps, activeFrame, frameWidthDp.coerceIn(22f, 120f), playheadColor, palette, onSelectFrame)
                }
            }

            // Compact T1 ruler + active layer track with bolinhas
            Row(modifier = Modifier.fillMaxWidth().height(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("T1", fontSize = 9.5.sp, color = palette.textDim, modifier = Modifier.width(68.dp))
                Row(modifier = Modifier.weight(1f).horizontalScroll(hScroll)) {
                    project.frames.forEachIndexed { fi, _ ->
                        val isCur = fi == activeFrame
                        Box(
                            modifier = Modifier
                                .width(cellW)
                                .height(16.dp)
                                .padding(end = 2.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (isCur) playheadColor.copy(alpha = 0.28f) else palette.panelAlt)
                                .clickable { onSelectFrame(fi) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${fi + 1}", fontSize = 9.sp, color = if (isCur) playheadColor else palette.textDim)
                        }
                    }
                }
            }

            val layers = project.frames.getOrNull(activeFrame)?.layers ?: emptyList()
            val curLayer = layers.getOrNull(activeLayer)
            Row(modifier = Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    curLayer?.name ?: "Camada 1",
                    fontSize = 9.5.sp,
                    color = palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(68.dp).clickable(onClick = onOpenLayers)
                )
                Row(modifier = Modifier.weight(1f).horizontalScroll(hScroll)) {
                    project.frames.forEachIndexed { fi, f ->
                        val isCur = fi == activeFrame
                        val hasArt = f.layers.getOrNull(activeLayer)?.strokes?.isNotEmpty() == true
                        Box(
                            modifier = Modifier
                                .width(cellW)
                                .height(20.dp)
                                .padding(end = 2.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (isCur) palette.accent.copy(alpha = 0.25f) else palette.panelAlt)
                                .border(if (isCur) 1.dp else 0.dp, if (isCur) playheadColor else Color.Transparent, RoundedCornerShape(3.dp))
                                .clickable { onSelectFrame(fi); onSelectLayer(activeLayer) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (hasArt) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(playheadColor))
                            } else {
                                Box(Modifier.size(4.5.dp).clip(CircleShape).border(0.8.dp, palette.textDim.copy(alpha = 0.45f), CircleShape))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Authentic mini stroke preview thumbnail for `Clip Mode EX` Cel tracks & Home cards.
 */
@Composable
fun FrameThumbnailCanvas(
    project: AnimationProject,
    frame: AnimationFrame,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.background(Color(project.backgroundArgb))) {
        val sx = size.width / max(1, project.width)
        val sy = size.height / max(1, project.height)
        for (l in frame.layers) {
            if (!l.visible || l.isFolder) continue
            for (ds in l.strokes) {
                if (ds.points.size < 2) continue
                val p = Path()
                p.moveTo(ds.points[0].x * sx, ds.points[0].y * sy)
                for (i in 1 until ds.points.size) {
                    p.lineTo(ds.points[i].x * sx, ds.points[i].y * sy)
                }
                drawPath(p, Color(ds.colorArgb), style = Stroke(width = max(1f, ds.brushSize * sx), cap = StrokeCap.Round))
            }
        }
    }
}

/**
 * Mode-Specific `Clip Mode EX` Cel Filmstrip Timeline with Timecode Ruler & Scroll Zoom.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ClipModeCelTimeline(
    project: AnimationProject,
    activeFrame: Int,
    isPlaying: Boolean,
    onionSkin: Boolean,
    frameWidthDp: Float = 86f,
    palette: ResolvedPalette,
    onResizeFrameWidth: (Float) -> Unit = {},
    onChangeFps: (Int) -> Unit = {},
    onSelectFrame: (Int) -> Unit,
    onTogglePlay: () -> Unit,
    onToggleOnion: () -> Unit,
    onAddFrame: () -> Unit,
    onDuplicateFrame: () -> Unit,
    onDeleteFrame: () -> Unit,
    onOpenExport: () -> Unit
) {
    val hScroll = rememberScrollState()
    val celW = frameWidthDp.coerceIn(52f, 150f).dp
    val timeStr = formatTimecode(activeFrame, project.frames, project.fps)
    var fpsMenuOpen by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(142.dp)
            .onPointerEvent(PointerEventType.Scroll) { evt ->
                val dy = evt.changes.firstOrNull()?.scrollDelta?.y ?: return@onPointerEvent
                if (evt.keyboardModifiers.isCtrlPressed) {
                    onResizeFrameWidth((frameWidthDp * if (dy < 0f) 1.14f else 0.88f).coerceIn(52f, 150f))
                    evt.changes.forEach { it.consume() }
                }
            },
        color = palette.panel,
        border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            ) {
                Text("CLIP TIMELINE", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                Text("${activeFrame + 1}/${max(1, project.frames.size)} • $timeStr", fontSize = 9.5.sp, color = palette.secondary, fontWeight = FontWeight.Bold)
                Box {
                    CompactTlPill("${project.fps} FPS ▾", false, palette = palette) { fpsMenuOpen = true }
                    DropdownMenu(expanded = fpsMenuOpen, onDismissRequest = { fpsMenuOpen = false }) {
                        FPS_PRESETS.forEach { pf ->
                            DropdownMenuItem(text = { Text("$pf FPS", fontSize = 11.5.sp) }, onClick = { onChangeFps(pf); fpsMenuOpen = false })
                        }
                    }
                }
                CompactTlIconBtn(onClick = onTogglePlay, active = isPlaying, palette = palette) {
                    Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Play", tint = palette.text, modifier = Modifier.size(16.dp))
                }
                CompactTlIconBtn(onClick = onToggleOnion, active = onionSkin, palette = palette) {
                    Icon(Icons.Default.Lightbulb, "Onion", tint = if (onionSkin) palette.accent else palette.textDim, modifier = Modifier.size(15.dp))
                }
                CompactTlPill("+ Cel", true, palette = palette, onClick = onAddFrame)
                CompactTlPill("Duplicar", false, palette = palette, onClick = onDuplicateFrame)
                CompactTlIconBtn(onClick = onDeleteFrame, palette = palette) {
                    Icon(Icons.Default.Delete, "Excluir", tint = palette.textDim, modifier = Modifier.size(14.dp))
                }
                CompactTlIconBtn(onClick = onOpenExport, palette = palette) {
                    Icon(Icons.Default.Movie, "Exportar Vídeo", tint = palette.secondary, modifier = Modifier.size(15.dp))
                }
                Spacer(Modifier.weight(1f))
                TimelineZoomControls(frameWidthDp.coerceIn(52f, 150f), palette, onResizeFrameWidth)
            }
            Spacer(Modifier.height(4.dp))
            Box(modifier = Modifier.fillMaxWidth().height(16.dp).horizontalScroll(hScroll)) {
                TimecodeRulerStrip(project.frames, project.fps, activeFrame, frameWidthDp.coerceIn(52f, 150f), palette.secondary, palette, onSelectFrame)
            }
            Spacer(Modifier.height(3.dp))
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(hScroll)) {
                project.frames.forEachIndexed { fi, f ->
                    val sel = fi == activeFrame
                    Box(
                        modifier = Modifier
                            .width(celW)
                            .height(66.dp)
                            .padding(end = 4.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .border(if (sel) 2.2.dp else 1.dp, if (sel) palette.accent else palette.border, RoundedCornerShape(6.dp))
                            .clickable { onSelectFrame(fi) }
                    ) {
                        FrameThumbnailCanvas(project, f, Modifier.matchParentSize())
                        Box(
                            Modifier
                                .align(Alignment.TopStart)
                                .padding(3.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (sel) palette.accent else Color.Black.copy(alpha = 0.65f))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text("${fi + 1}", fontSize = 9.sp, color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
