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
import androidx.compose.material.icons.filled.ContentCopy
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min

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
    palette: ResolvedPalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(24.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) palette.accent else palette.panelAlt)
            .border(0.8.dp, if (active) palette.accent else palette.border, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = if (active) palette.accentFg else palette.text)
    }
}

/**
 * 1:1 Android Mobile `Heritage Profissional` Timeline (matching screenshot `image_5e52cb6c.png`):
 * - Control bar: +, Trash, Up/Down, Eye, Color Dot, Lâmpada (Onion Skin), Play, Loop, + Quadro, Inser
 * - Track Table: `CAMADAS / ORDEM` sidebar + `Camada N` cel tracks with cyan playhead & keyframe bolinhas
 * - Dedicated `Música` audio track (real file picker + mute toggle + muxes into Video Export!)
 * - Dedicated `Vídeo / Referência` track
 */
@Composable
fun HeritageProfissionalTimeline(
    project: AnimationProject,
    activeFrame: Int,
    activeLayer: Int,
    isPlaying: Boolean,
    loopEnabled: Boolean,
    onionSkin: Boolean,
    activeColorArgb: Int,
    timelineHeightDp: Float,
    frameWidthDp: Float,
    palette: ResolvedPalette,
    onResizeHeight: (Float) -> Unit,
    onResizeFrameWidth: (Float) -> Unit,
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
    val cellW = frameWidthDp.coerceIn(28f, 92f).dp
    val playheadColor = palette.secondary

    Surface(
        modifier = modifier.fillMaxWidth().height(timelineHeightDp.coerceIn(124f, 290f).dp),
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
                            onResizeHeight((timelineHeightDp - dragY * 0.7f).coerceIn(124f, 290f))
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

            // Mobile-parity top action bar (`+`, Trash, Up, Down, Eye, Color, Lâmpada, Play, Loop, + Quadro, Inser)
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
                // Color dot shortcut
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color(activeColorArgb))
                        .border(1.5.dp, palette.text, CircleShape)
                        .clickable(onClick = onOpenColorPicker)
                )
                Spacer(Modifier.width(4.dp))
                // FPS / Duration chip
                CompactTlPill(label = "${project.fps} FPS", palette = palette, onClick = {})
                CompactTlPill(
                    label = "Lâmpada",
                    active = onionSkin,
                    palette = palette,
                    onClick = onToggleOnion
                )
                CompactTlIconBtn(onClick = onTogglePlay, active = isPlaying, palette = palette) {
                    Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Play", tint = if (isPlaying) palette.accent else palette.text, modifier = Modifier.size(18.dp))
                }
                CompactTlIconBtn(onClick = onToggleLoop, active = loopEnabled, palette = palette) {
                    Icon(Icons.Default.Loop, "Loop", tint = if (loopEnabled) palette.accent else palette.textDim, modifier = Modifier.size(15.dp))
                }
                CompactTlPill(label = "+ Quadro", active = true, palette = palette, onClick = onAddFrame)
                CompactTlPill(label = "Inser", palette = palette, onClick = onDuplicateFrame)
                CompactTlIconBtn(onClick = onOpenExport, palette = palette) {
                    Icon(Icons.Default.Movie, "Exportar Vídeo", tint = palette.secondary, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(6.dp))
                for ((lbl, w) in listOf("P" to 34f, "M" to 52f, "G" to 76f)) {
                    CompactTlPill(lbl, kotlin.math.abs(frameWidthDp - w) < 4f, palette) { onResizeFrameWidth(w) }
                }
            }

            // Track table header + scrollable layer/audio/video rows
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                        .background(palette.panelAlt)
                        .border(0.5.dp, palette.border)
                ) {
                    Box(
                        modifier = Modifier.width(136.dp).fillMaxHeight().padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text("CAMADAS / ORDEM", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = palette.textDim)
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
                                .width(136.dp)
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
                                    // Vertical cyan playhead line
                                    if (isCur) {
                                        Box(Modifier.width(1.6.dp).fillMaxHeight().background(playheadColor))
                                    }
                                    // Keyframe dot ("bolinha assist"!) matching mobile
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

                // Dedicated `Música` audio track (muxes directly into Windows/Linux Video Export!)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .border(0.5.dp, palette.border.copy(alpha = 0.45f))
                        .clickable(onClick = onAttachAudio),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.width(136.dp).padding(horizontal = 6.dp),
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
                        modifier = Modifier.width(136.dp).padding(horizontal = 6.dp),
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
 * 1:1 Android Mobile `Heritage Junior` Compact Timeline (matching screenshot `image_79dfdd41.png`):
 * - Clean single control row: Prev, Play/Pause circle, Next, `1/N • 0.00s`, `12fps`, `-1q`, `+1q (1q)`, Folder, Camera/Render
 * - Ultra-compact T1 + Layer tracks with cyan playhead & keyframe bolinhas!
 */
@Composable
fun HeritageJuniorTimeline(
    project: AnimationProject,
    activeFrame: Int,
    activeLayer: Int,
    isPlaying: Boolean,
    onionSkin: Boolean,
    palette: ResolvedPalette,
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
    val sec = activeFrame.toFloat() / max(1, project.fps)
    val playheadColor = palette.secondary
    val hScroll = rememberScrollState()

    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        color = palette.panel.copy(alpha = 0.96f),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, palette.accent.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                    "${activeFrame + 1}/$totalFrames • ${"%.2f".format(sec)}s",
                    fontSize = 10.5.sp,
                    color = palette.text,
                    fontWeight = FontWeight.Medium
                )
                CompactTlPill("${project.fps}fps", false, palette) {}
                CompactTlPill("-1q", false, palette, onDeleteFrame)
                CompactTlPill("+1q", true, palette, onAddFrame)
                CompactTlIconBtn(onClick = onToggleOnion, active = onionSkin, palette = palette) {
                    Icon(Icons.Default.Lightbulb, "Onion", tint = if (onionSkin) palette.secondary else palette.textDim, modifier = Modifier.size(15.dp))
                }
                CompactTlIconBtn(onClick = onOpenLayers, palette = palette) {
                    Icon(Icons.Default.Folder, "Camadas", tint = palette.text, modifier = Modifier.size(15.dp))
                }
                CompactTlIconBtn(onClick = onOpenExport, palette = palette) {
                    Icon(Icons.Default.Videocam, "Exportar Vídeo", tint = palette.secondary, modifier = Modifier.size(16.dp))
                }
            }

            Spacer(Modifier.height(4.dp))

            // Compact T1 ruler + active layer track with bolinhas
            Row(modifier = Modifier.fillMaxWidth().height(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("T1", fontSize = 9.5.sp, color = palette.textDim, modifier = Modifier.width(68.dp))
                Row(modifier = Modifier.weight(1f).horizontalScroll(hScroll), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    project.frames.forEachIndexed { fi, _ ->
                        val isCur = fi == activeFrame
                        Box(
                            modifier = Modifier
                                .width(26.dp)
                                .height(16.dp)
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
                Row(modifier = Modifier.weight(1f).horizontalScroll(hScroll), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    project.frames.forEachIndexed { fi, f ->
                        val isCur = fi == activeFrame
                        val hasArt = f.layers.getOrNull(activeLayer)?.strokes?.isNotEmpty() == true
                        Box(
                            modifier = Modifier
                                .width(26.dp)
                                .height(20.dp)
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
 * Mode-Specific `Clip Mode EX` Cel Filmstrip Timeline (CSP-style with miniature thumbnails).
 */
@Composable
fun ClipModeCelTimeline(
    project: AnimationProject,
    activeFrame: Int,
    isPlaying: Boolean,
    onionSkin: Boolean,
    palette: ResolvedPalette,
    onSelectFrame: (Int) -> Unit,
    onTogglePlay: () -> Unit,
    onToggleOnion: () -> Unit,
    onAddFrame: () -> Unit,
    onDuplicateFrame: () -> Unit,
    onDeleteFrame: () -> Unit,
    onOpenExport: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().height(126.dp),
        color = palette.panel,
        border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("CLIP TIMELINE", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                CompactTlIconBtn(onClick = onTogglePlay, active = isPlaying, palette = palette) {
                    Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Play", tint = palette.text, modifier = Modifier.size(16.dp))
                }
                CompactTlIconBtn(onClick = onToggleOnion, active = onionSkin, palette = palette) {
                    Icon(Icons.Default.Lightbulb, "Onion", tint = if (onionSkin) palette.accent else palette.textDim, modifier = Modifier.size(15.dp))
                }
                CompactTlPill("+ Cel", true, palette, onAddFrame)
                CompactTlPill("Duplicar", false, palette, onDuplicateFrame)
                CompactTlIconBtn(onClick = onDeleteFrame, palette = palette) {
                    Icon(Icons.Default.Delete, "Excluir", tint = palette.textDim, modifier = Modifier.size(14.dp))
                }
                CompactTlIconBtn(onClick = onOpenExport, palette = palette) {
                    Icon(Icons.Default.Movie, "Exportar Vídeo", tint = palette.secondary, modifier = Modifier.size(15.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                project.frames.forEachIndexed { fi, f ->
                    val sel = fi == activeFrame
                    Box(
                        modifier = Modifier
                            .width(86.dp)
                            .height(68.dp)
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

/**
 * Mode-Specific `Flax Neo` Timeline (Adobe Animate / Flash style with F5 / F6 / F7 keyframe dots).
 */
@Composable
fun FlaxNeoTimeline(
    project: AnimationProject,
    activeFrame: Int,
    activeLayer: Int,
    isPlaying: Boolean,
    palette: ResolvedPalette,
    onSelectFrame: (Int) -> Unit,
    onTogglePlay: () -> Unit,
    onExtendHoldF5: () -> Unit,
    onInsertKeyframeF6: () -> Unit,
    onInsertBlankF7: () -> Unit,
    onOpenExport: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().height(118.dp),
        color = palette.panel,
        border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("FLAX NEO", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                CompactTlIconBtn(onClick = onTogglePlay, active = isPlaying, palette = palette) {
                    Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Play", tint = palette.text, modifier = Modifier.size(16.dp))
                }
                CompactTlPill("F5 +Hold", false, palette, onExtendHoldF5)
                CompactTlPill("F6 Keyframe", true, palette, onInsertKeyframeF6)
                CompactTlPill("F7 Blank", false, palette, onInsertBlankF7)
                CompactTlPill("${project.fps} FPS", false, palette) {}
                CompactTlIconBtn(onClick = onOpenExport, palette = palette) {
                    Icon(Icons.Default.Movie, "Exportar Vídeo", tint = palette.secondary, modifier = Modifier.size(15.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                project.frames.forEachIndexed { fi, f ->
                    val sel = fi == activeFrame
                    val hasArt = f.layers.getOrNull(activeLayer)?.strokes?.isNotEmpty() == true
                    Column(
                        modifier = Modifier
                            .width(max(24f, 18f + f.holdCount * 6f).dp)
                            .height(54.dp)
                            .background(if (sel) palette.accent.copy(alpha = 0.25f) else palette.panelAlt)
                            .border(0.8.dp, if (sel) palette.accent else palette.border)
                            .clickable { onSelectFrame(fi) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${fi + 1}", fontSize = 8.5.sp, color = if (sel) palette.accent else palette.textDim, modifier = Modifier.padding(top = 2.dp))
                        if (hasArt) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(palette.text))
                        } else {
                            Box(Modifier.size(7.dp).clip(CircleShape).border(1.dp, palette.textDim, CircleShape))
                        }
                        if (f.holdCount > 1) {
                            Text("${f.holdCount}x", fontSize = 8.sp, color = palette.secondary, modifier = Modifier.padding(bottom = 2.dp))
                        } else {
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                }
            }
        }
    }
}
