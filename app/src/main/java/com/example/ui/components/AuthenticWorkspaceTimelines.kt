package com.example.ui.components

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AnimationProject
import com.example.model.CutOutTweenType
import com.example.model.Frame
import kotlin.math.max
import kotlin.math.min

/**
 * Shared theme-aware palette resolved from the user's selected KodanimaTheme
 * so every single workspace mode dynamically honors color theme changes.
 */
data class WorkspacePalette(
    val bg: Color,
    val panel: Color,
    val panelAlt: Color,
    val header: Color,
    val accent: Color,
    val text: Color,
    val textDim: Color,
    val border: Color,
    val canvasBackdrop: Color
) {
    val isDark: Boolean
        get() = (bg.red * 0.299f + bg.green * 0.587f + bg.blue * 0.114f) < 0.5f
}

@Composable
private fun MiniBarBtn(
    onClick: () -> Unit,
    bg: Color = Color.Transparent,
    border: Color = Color.Transparent,
    tag: String? = null,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .height(24.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(bg)
            .border(0.8.dp, border, RoundedCornerShape(3.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier),
        contentAlignment = Alignment.Center
    ) { content() }
}

/**
 * Real miniature stroke preview renderer used by FlipaClip Filmstrip cards
 * and Clip Studio Cel thumbnails so frames show actual drawings.
 */
@Composable
fun FrameMiniThumbnail(
    frame: Frame,
    projectWidth: Int,
    projectHeight: Int,
    paperColor: Color,
    modifier: Modifier = Modifier
) {
    val sig = androidx.compose.runtime.remember(frame.id, frame.layers.size, paperColor) {
        var h = frame.id.hashCode() * 31 + paperColor.hashCode()
        frame.layers.forEach { layer ->
            h = h * 31 + (if (layer.isVisible) 1 else 0)
            h = h * 31 + layer.strokes.size
            layer.strokes.take(40).forEach { st ->
                h = h * 31 + st.points.size
                h = h * 31 + st.color.hashCode()
            }
        }
        h
    }
    val thumbBmp = androidx.compose.runtime.remember(sig, projectWidth, projectHeight) {
        val tw = 132
        val th = 92
        val paperInt = android.graphics.Color.argb(
            (paperColor.alpha * 255f).toInt().coerceIn(0, 255),
            (paperColor.red * 255f).toInt().coerceIn(0, 255),
            (paperColor.green * 255f).toInt().coerceIn(0, 255),
            (paperColor.blue * 255f).toInt().coerceIn(0, 255)
        )
        val bmp = android.graphics.Bitmap.createBitmap(tw, th, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        c.drawColor(paperInt)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
            strokeJoin = android.graphics.Paint.Join.ROUND
        }
        val path = android.graphics.Path()
        val sx = tw / projectWidth.coerceAtLeast(1).toFloat()
        val sy = th / projectHeight.coerceAtLeast(1).toFloat()
        val scale = min(sx, sy)
        val offX = (tw - projectWidth * scale) * 0.5f
        val offY = (th - projectHeight * scale) * 0.5f
        frame.layers.forEach { layer ->
            if (!layer.isVisible) return@forEach
            layer.strokes.take(40).forEach { st ->
                if (st.points.size < 2) return@forEach
                path.reset()
                st.points.forEachIndexed { i, pt ->
                    val px = offX + pt.x * scale
                    val py = offY + pt.y * scale
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                val baseColor = st.color.toInt()
                val baseAlpha = android.graphics.Color.alpha(baseColor) / 255f
                val effAlpha = ((baseAlpha * layer.opacity * st.opacity).coerceIn(0.15f, 1f) * 255f).toInt()
                paint.color = baseColor
                paint.alpha = effAlpha
                paint.strokeWidth = max(1.0f, st.brushSize * scale * 1.3f)
                c.drawPath(path, paint)
            }
        }
        bmp
    }
    androidx.compose.foundation.Image(
        bitmap = thumbBmp.asImageBitmap(),
        contentDescription = null,
        modifier = modifier.background(paperColor)
    )
}

// ============================================================================
// 1. TOON BOOM HARMONY AUTHENTIC TIMELINE (TONY MODE)
// ============================================================================

@Composable
fun HarmonyAuthenticTimeline(
    project: AnimationProject,
    currentFrameIndex: Int,
    activeLayerIndex: Int,
    isPlaying: Boolean,
    onionSkinEnabled: Boolean,
    showXsheet: Boolean,
    palette: WorkspacePalette,
    onSelectFrame: (Int) -> Unit,
    onSelectLayer: (Int) -> Unit,
    onToggleLayerVis: (Int) -> Unit,
    onToggleLayerLock: (Int) -> Unit,
    onTogglePlay: () -> Unit,
    onPrevFrame: () -> Unit,
    onNextFrame: () -> Unit,
    onAddFrame: () -> Unit,
    onDuplicateFrame: () -> Unit,
    onDeleteFrame: () -> Unit,
    onAddPeg: () -> Unit,
    onToggleOnion: () -> Unit,
    onToggleXsheet: () -> Unit,
    onSetHold: (Int, Int) -> Unit,
    onChangeFps: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeFrame = project.frames.getOrNull(currentFrameIndex)
    val layers = activeFrame?.layers ?: emptyList()
    val hScroll = rememberScrollState()
    val cellW = 20.dp
    val rowH = 22.dp
    val leftW = 104.dp
    val totalCols = max(project.frames.size + 6, 24)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.panel)
            .border(0.8.dp, palette.border)
    ) {
        // Harmony compact toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .background(palette.header)
                .border(0.5.dp, palette.border)
                .padding(horizontal = 4.dp)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            MiniBarBtn(onClick = onPrevFrame) { Icon(Icons.Default.SkipPrevious, contentDescription = "Anterior", tint = palette.text, modifier = Modifier.size(14.dp)) }
            MiniBarBtn(
                onClick = onTogglePlay,
                bg = if (isPlaying) palette.accent else palette.panelAlt,
                border = palette.accent,
                tag = "harmony_tl_play"
            ) { Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "Play", tint = if (isPlaying) Color.Black else palette.text, modifier = Modifier.size(14.dp)) }
            MiniBarBtn(onClick = onNextFrame) { Icon(Icons.Default.SkipNext, contentDescription = "Próximo", tint = palette.text, modifier = Modifier.size(14.dp)) }
            Box(Modifier.width(1.dp).height(16.dp).background(palette.border))
            MiniBarBtn(onClick = onAddFrame, bg = palette.panelAlt, border = palette.border) {
                Text("+ KF", color = palette.text, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            MiniBarBtn(onClick = onDuplicateFrame, bg = palette.panelAlt, border = palette.border) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Duplicar", tint = palette.text, modifier = Modifier.size(12.dp))
            }
            MiniBarBtn(onClick = onDeleteFrame, bg = palette.panelAlt, border = palette.border) {
                Icon(Icons.Default.Delete, contentDescription = "Excluir", tint = Color(0xFFFF6B6B), modifier = Modifier.size(12.dp))
            }
            MiniBarBtn(onClick = onAddPeg, bg = Color(0xFF285F5E), border = Color(0xFF47C1BF)) {
                Text("+ Peg", color = Color(0xFF7BE8E5), fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            MiniBarBtn(
                onClick = onToggleOnion,
                bg = if (onionSkinEnabled) palette.accent.copy(alpha = 0.28f) else palette.panelAlt,
                border = if (onionSkinEnabled) palette.accent else palette.border
            ) { Text("Onion", color = if (onionSkinEnabled) palette.accent else palette.textDim, fontSize = 8.5.sp, fontWeight = FontWeight.Bold) }
            MiniBarBtn(
                onClick = { onChangeFps(if (project.fps >= 24) 12 else if (project.fps == 12) 15 else 24) },
                bg = palette.panelAlt,
                border = palette.border
            ) { Text("${project.fps} fps", color = palette.text, fontSize = 8.5.sp, fontWeight = FontWeight.SemiBold) }
            MiniBarBtn(
                onClick = { onSetHold(currentFrameIndex, ((activeFrame?.holdFrames ?: 1) % 3) + 1) },
                bg = palette.panelAlt,
                border = palette.border
            ) { Text("${activeFrame?.holdFrames ?: 1}s", color = palette.accent, fontSize = 8.5.sp, fontWeight = FontWeight.Bold) }
            MiniBarBtn(
                onClick = onToggleXsheet,
                bg = if (showXsheet) palette.accent else palette.panelAlt,
                border = palette.accent
            ) { Text(if (showXsheet) "Timeline" else "Xsheet", color = if (showXsheet) Color.Black else palette.text, fontSize = 8.5.sp, fontWeight = FontWeight.Bold) }
        }

        // Ruler + Tracks Grid
        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // Left Layer/Peg column
            Column(
                modifier = Modifier
                    .width(leftW)
                    .fillMaxHeight()
                    .background(palette.panelAlt)
                    .border(0.5.dp, palette.border)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                        .background(palette.header)
                        .border(0.5.dp, palette.border)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text("Layers / Pegs", color = palette.textDim, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                }
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    layers.forEachIndexed { lIdx, layer ->
                        val sel = lIdx == activeLayerIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(rowH)
                                .background(if (sel) palette.accent.copy(alpha = 0.25f) else Color.Transparent)
                                .border(0.4.dp, palette.border.copy(alpha = 0.5f))
                                .clickable { onSelectLayer(lIdx) }
                                .padding(horizontal = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                if (layer.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = "Visibilidade",
                                tint = if (layer.isVisible) palette.text else palette.textDim,
                                modifier = Modifier.size(11.dp).clickable { onToggleLayerVis(lIdx) }
                            )
                            Icon(
                                if (layer.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = "Travar",
                                tint = if (layer.isLocked) Color(0xFFFFD166) else palette.textDim,
                                modifier = Modifier.size(10.dp).clickable { onToggleLayerLock(lIdx) }
                            )
                            Text(
                                layer.name,
                                color = palette.text,
                                fontSize = 8.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Right scrollable Exposure Grid
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .horizontalScroll(hScroll)
            ) {
                // Ruler
                Row(
                    modifier = Modifier
                        .height(18.dp)
                        .background(palette.header)
                        .border(0.5.dp, palette.border)
                ) {
                    for (c in 0 until totalCols) {
                        val isCur = c == currentFrameIndex
                        Box(
                            modifier = Modifier
                                .width(cellW)
                                .fillMaxHeight()
                                .background(if (isCur) Color(0xFFD93838) else Color.Transparent)
                                .border(0.3.dp, palette.border.copy(alpha = 0.45f))
                                .clickable { if (c < project.frames.size) onSelectFrame(c) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (c == 0 || (c + 1) % 5 == 0 || isCur) {
                                Text(
                                    "${c + 1}",
                                    color = if (isCur) Color.White else palette.textDim,
                                    fontSize = 7.5.sp,
                                    fontWeight = if (isCur) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }

                // Track Exposure Rows
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    layers.forEachIndexed { lIdx, _ ->
                        Row(modifier = Modifier.height(rowH)) {
                            for (c in 0 until totalCols) {
                                val f = project.frames.getOrNull(c)
                                val hasDrawing = (f?.layers?.getOrNull(lIdx)?.strokes?.isNotEmpty()) == true
                                val isCur = c == currentFrameIndex
                                val bgCol = when {
                                    isCur -> Color(0xFFD93838).copy(alpha = 0.25f)
                                    c >= project.frames.size -> palette.bg.copy(alpha = 0.6f)
                                    hasDrawing -> palette.accent.copy(alpha = 0.32f)
                                    c % 5 == 4 -> palette.panelAlt.copy(alpha = 0.7f)
                                    else -> Color.Transparent
                                }
                                Box(
                                    modifier = Modifier
                                        .width(cellW)
                                        .fillMaxHeight()
                                        .background(bgCol)
                                        .border(0.3.dp, palette.border.copy(alpha = 0.45f))
                                        .clickable { if (c < project.frames.size) onSelectFrame(c) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (hasDrawing) {
                                        // Harmony-style exposure diamond keyframe marker
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .background(if (isCur) Color(0xFFFFD166) else palette.accent, RoundedCornerShape(1.dp))
                                        )
                                    }
                                    if (isCur) {
                                        Box(Modifier.width(1.5.dp).fillMaxHeight().background(Color(0xFFD93838)))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 2. CLIP STUDIO PAINT EX AUTHENTIC TIMELINE (CLIP MODE)
// ============================================================================

@Composable
fun ClipStudioAuthenticTimeline(
    project: AnimationProject,
    currentFrameIndex: Int,
    activeLayerIndex: Int,
    isPlaying: Boolean,
    onionSkinEnabled: Boolean,
    lightTableEnabled: Boolean,
    palette: WorkspacePalette,
    onSelectFrame: (Int) -> Unit,
    onSelectLayer: (Int) -> Unit,
    onToggleLayerVis: (Int) -> Unit,
    onTogglePlay: () -> Unit,
    onPrevFrame: () -> Unit,
    onNextFrame: () -> Unit,
    onAddCel: () -> Unit,
    onDuplicateCel: () -> Unit,
    onDeleteCel: () -> Unit,
    onToggleOnion: () -> Unit,
    onToggleLightTable: () -> Unit,
    modifier: Modifier = Modifier,
    loopPlayback: Boolean = true,
    onToggleLoop: () -> Unit = {},
    collapsedFolderIds: Set<String> = emptySet(),
    onToggleFolderCollapse: (String) -> Unit = {},
    onCreateFolder: () -> Unit = {},
    camera2DEnabled: Boolean = false,
    camera2DKeyFrames: Set<Int> = emptySet(),
    onToggleCamera2D: () -> Unit = {},
    onAddCameraKeyframe: () -> Unit = {},
    onDeleteCameraKeyframe: (Int) -> Unit = {},
    onChangeFps: (Int) -> Unit = {},
    onOpenSpecifyCel: () -> Unit = {},
    layerKeyframesEnabled: Boolean = false,
    onToggleLayerKeyframes: () -> Unit = {}
) {
    val activeFrame = project.frames.getOrNull(currentFrameIndex)
    val layers = activeFrame?.layers ?: emptyList()
    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()
    val cellW = 24.dp
    val rowH = 21.dp
    val leftW = 104.dp
    val totalCols = max(project.frames.size + 6, 20)

    // Build collapsible folder tree matching CspLayerInspectorDock
    val treeRows = androidx.compose.runtime.remember(layers, collapsedFolderIds) {
        val out = mutableListOf<Triple<String, Int, String?>>()
        val seen = HashSet<String>()
        for (idx in layers.indices.reversed()) {
            val l = layers[idx]
            val fName = l.groupName?.trim()?.takeIf { it.isNotEmpty() }
            val fId = l.groupId?.takeIf { it.isNotEmpty() }
                ?: fName?.lowercase()?.replace(Regex("[^a-z0-9]+"), "_")?.trim('_')
            if (fName != null && fId != null) {
                if (seen.add(fId)) {
                    out.add(Triple("folder:$fId", idx, fName))
                }
                if (fId !in collapsedFolderIds) {
                    out.add(Triple("layer:$fId", idx, fName))
                }
            } else {
                out.add(Triple("layer:", idx, null))
            }
        }
        out
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.panel)
            .border(0.8.dp, palette.border)
    ) {
        // Timeline command strip (Prev, Play, Next, Loop, +Folder, +Cel, Dup, Del, Key, Cam2D, Onion, Light Table, FPS)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .background(palette.header)
                .border(0.5.dp, palette.border)
                .padding(horizontal = 4.dp)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            MiniBarBtn(onClick = onPrevFrame) { Icon(Icons.Default.FastRewind, contentDescription = "Anterior", tint = palette.text, modifier = Modifier.size(12.dp)) }
            MiniBarBtn(
                onClick = onTogglePlay,
                bg = if (isPlaying) palette.accent else palette.panelAlt,
                border = palette.accent,
                tag = "csp_tl_play"
            ) { Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "Play", tint = if (isPlaying) Color.Black else palette.text, modifier = Modifier.size(13.dp)) }
            MiniBarBtn(onClick = onNextFrame) { Icon(Icons.Default.FastForward, contentDescription = "Próximo", tint = palette.text, modifier = Modifier.size(12.dp)) }
            MiniBarBtn(
                onClick = onToggleLoop,
                bg = if (loopPlayback) palette.accent.copy(alpha = 0.24f) else palette.panelAlt,
                border = if (loopPlayback) palette.accent else palette.border,
                tag = "csp_tl_loop"
            ) { Icon(Icons.Default.Loop, contentDescription = "Loop", tint = if (loopPlayback) palette.accent else palette.textDim, modifier = Modifier.size(12.dp)) }
            Box(Modifier.width(1.dp).height(15.dp).background(palette.border))
            MiniBarBtn(onClick = onCreateFolder, bg = palette.panelAlt, border = palette.border, tag = "csp_tl_add_folder") {
                Icon(Icons.Default.CreateNewFolder, contentDescription = "Nova pasta", tint = palette.accent, modifier = Modifier.size(12.dp))
            }
            MiniBarBtn(onClick = onAddCel, bg = palette.accent.copy(alpha = 0.22f), border = palette.accent) {
                Text("+ Cel", color = palette.accent, fontSize = 8.4.sp, fontWeight = FontWeight.Bold)
            }
            MiniBarBtn(
                onClick = onOpenSpecifyCel,
                bg = palette.panelAlt,
                border = palette.accent.copy(alpha = 0.65f),
                tag = "csp_tl_specify_cel"
            ) {
                Text("Cel#", color = palette.accent, fontSize = 7.8.sp, fontWeight = FontWeight.Bold)
            }
            MiniBarBtn(onClick = onDuplicateCel, bg = palette.panelAlt, border = palette.border) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Duplicar Cel", tint = palette.text, modifier = Modifier.size(11.dp))
            }
            MiniBarBtn(onClick = onDeleteCel, bg = palette.panelAlt, border = palette.border) {
                Icon(Icons.Default.Delete, contentDescription = "Remover Cel", tint = Color(0xFFFF6B6B), modifier = Modifier.size(11.dp))
            }
            MiniBarBtn(
                onClick = onToggleLayerKeyframes,
                bg = if (layerKeyframesEnabled) palette.accent.copy(alpha = 0.28f) else palette.panelAlt,
                border = if (layerKeyframesEnabled) palette.accent else palette.border,
                tag = "csp_tl_layer_kf_toggle"
            ) {
                Text("Kf", color = if (layerKeyframesEnabled) palette.accent else palette.textDim, fontSize = 7.6.sp, fontWeight = FontWeight.Bold)
            }
            Box(Modifier.width(1.dp).height(15.dp).background(palette.border))
            MiniBarBtn(
                onClick = onToggleCamera2D,
                bg = if (camera2DEnabled) palette.accent.copy(alpha = 0.28f) else palette.panelAlt,
                border = if (camera2DEnabled) palette.accent else palette.border,
                tag = "csp_tl_cam2d"
            ) { Icon(Icons.Default.Videocam, contentDescription = "Camera 2D", tint = if (camera2DEnabled) palette.accent else palette.textDim, modifier = Modifier.size(12.dp)) }
            MiniBarBtn(
                onClick = {
                    if (currentFrameIndex in camera2DKeyFrames) onDeleteCameraKeyframe(currentFrameIndex)
                    else onAddCameraKeyframe()
                },
                bg = if (currentFrameIndex in camera2DKeyFrames) palette.accent.copy(alpha = 0.34f) else palette.panelAlt,
                border = if (currentFrameIndex in camera2DKeyFrames) palette.accent else palette.border,
                tag = "csp_tl_keyframe"
            ) {
                Text(
                    if (currentFrameIndex in camera2DKeyFrames) "◆" else "◇",
                    color = if (currentFrameIndex in camera2DKeyFrames) palette.accent else palette.text,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            MiniBarBtn(
                onClick = onToggleOnion,
                bg = if (onionSkinEnabled) palette.accent.copy(alpha = 0.28f) else palette.panelAlt,
                border = if (onionSkinEnabled) palette.accent else palette.border
            ) { Icon(Icons.Default.Visibility, contentDescription = "Onion Skin", tint = if (onionSkinEnabled) palette.accent else palette.textDim, modifier = Modifier.size(11.dp)) }
            MiniBarBtn(
                onClick = onToggleLightTable,
                bg = if (lightTableEnabled) Color(0xFF47C1BF).copy(alpha = 0.28f) else palette.panelAlt,
                border = if (lightTableEnabled) Color(0xFF47C1BF) else palette.border
            ) { Icon(Icons.Default.Lightbulb, contentDescription = "Light Table", tint = if (lightTableEnabled) Color(0xFF47C1BF) else palette.textDim, modifier = Modifier.size(11.dp)) }
            EditableFpsInput(
                fps = project.fps,
                onChangeFps = onChangeFps,
                accentColor = palette.accent,
                bgColor = palette.panelAlt,
                borderColor = palette.border,
                textColor = palette.text,
                dimTextColor = palette.textDim,
                testTag = "csp_tl_fps"
            )
            Spacer(Modifier.width(4.dp))
            Text(
                "${currentFrameIndex + 1} / 1 / ${max(project.frames.size, 120)}",
                color = palette.textDim,
                fontSize = 7.4.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        // Cel Timeline Matrix (left tree headers + synchronized scrollable grid)
        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .width(leftW)
                    .fillMaxHeight()
                    .background(palette.panelAlt)
                    .border(0.5.dp, palette.border)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(17.dp)
                        .background(palette.header)
                        .border(0.5.dp, palette.border)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text("Track / Folder", color = palette.textDim, fontSize = 7.4.sp, fontWeight = FontWeight.Bold)
                }
                Column(modifier = Modifier.verticalScroll(vScroll)) {
                    // Dedicated Camera 2D track row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(rowH)
                            .background(if (camera2DEnabled) palette.accent.copy(alpha = 0.16f) else Color.Transparent)
                            .border(0.4.dp, palette.border.copy(alpha = 0.6f))
                            .clickable(onClick = onToggleCamera2D)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            Icons.Default.Videocam,
                            contentDescription = "Camera 2D",
                            tint = if (camera2DEnabled) palette.accent else palette.textDim,
                            modifier = Modifier.size(10.dp)
                        )
                        Text(
                            "Camera 2D",
                            color = if (camera2DEnabled) palette.accent else palette.textDim,
                            fontSize = 7.6.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    treeRows.forEach { (kind, payload, folderName) ->
                        if (kind.startsWith("folder:")) {
                            val fId = kind.removePrefix("folder:")
                            val collapsed = fId in collapsedFolderIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(rowH)
                                    .background(palette.header.copy(alpha = 0.85f))
                                    .border(0.4.dp, palette.border)
                                    .clickable { onToggleFolderCollapse(fId) }
                                    .padding(horizontal = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    if (collapsed) Icons.Default.ChevronRight else Icons.Default.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = palette.textDim,
                                    modifier = Modifier.size(10.dp)
                                )
                                Icon(
                                    if (collapsed) Icons.Default.Folder else Icons.Default.FolderOpen,
                                    contentDescription = folderName,
                                    tint = palette.accent,
                                    modifier = Modifier.size(10.dp)
                                )
                                Text(
                                    folderName ?: "Pasta",
                                    color = palette.text,
                                    fontSize = 7.6.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            val lIdx = payload
                            val layer = layers.getOrNull(lIdx) ?: return@forEach
                            val sel = lIdx == activeLayerIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(rowH)
                                    .background(if (sel) palette.accent.copy(alpha = 0.22f) else Color.Transparent)
                                    .border(0.4.dp, palette.border.copy(alpha = 0.5f))
                                    .clickable { onSelectLayer(lIdx) }
                                    .padding(start = if (folderName != null) 12.dp else 4.dp, end = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    if (layer.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = "Vis",
                                    tint = if (layer.isVisible) palette.text else palette.textDim,
                                    modifier = Modifier.size(10.dp).clickable { onToggleLayerVis(lIdx) }
                                )
                                Text(layer.name, color = palette.text, fontSize = 7.8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .horizontalScroll(hScroll)
            ) {
                // Frame numbers ruler with crisp playhead bar
                Row(
                    modifier = Modifier
                        .height(17.dp)
                        .background(palette.header)
                        .border(0.5.dp, palette.border)
                ) {
                    for (c in 0 until totalCols) {
                        val isCur = c == currentFrameIndex
                        val inRange = c < project.frames.size
                        Box(
                            modifier = Modifier
                                .width(cellW)
                                .fillMaxHeight()
                                .background(if (isCur) palette.accent else Color.Transparent)
                                .border(0.3.dp, palette.border.copy(alpha = 0.4f))
                                .clickable { if (inRange) onSelectFrame(c) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "${c + 1}",
                                color = if (isCur) Color.Black else if (inRange) palette.text else palette.textDim.copy(alpha = 0.45f),
                                fontSize = 7.2.sp,
                                fontWeight = if (isCur) FontWeight.Bold else FontWeight.Normal
                            )
                            if (inRange && !isCur) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .height(2.dp)
                                        .background(palette.accent.copy(alpha = 0.65f))
                                )
                            }
                        }
                    }
                }

                // Synchronized vertical scroll for Camera 2D + folders + cel cells
                Column(modifier = Modifier.verticalScroll(vScroll)) {
                    // Camera 2D keyframe diamonds row
                    Row(modifier = Modifier.height(rowH)) {
                        for (c in 0 until totalCols) {
                            val isCur = c == currentFrameIndex
                            val hasKf = c in camera2DKeyFrames
                            Box(
                                modifier = Modifier
                                    .width(cellW)
                                    .fillMaxHeight()
                                    .background(if (isCur) Color(0xFFD93838).copy(alpha = 0.14f) else palette.accent.copy(alpha = 0.04f))
                                    .border(0.3.dp, palette.border.copy(alpha = 0.4f))
                                    .clickable {
                                        if (c < project.frames.size) {
                                            onSelectFrame(c)
                                            if (!hasKf) onAddCameraKeyframe()
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (hasKf) {
                                    Text(
                                        "◆",
                                        color = if (isCur) Color(0xFFFFD166) else palette.accent,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                if (isCur) {
                                    Box(Modifier.width(1.2.dp).fillMaxHeight().background(Color(0xFFD93838)))
                                }
                            }
                        }
                    }

                    treeRows.forEach { (kind, payload, _) ->
                        if (kind.startsWith("folder:")) {
                            Row(
                                modifier = Modifier
                                    .height(rowH)
                                    .background(palette.header.copy(alpha = 0.35f))
                            ) {
                                for (c in 0 until totalCols) {
                                    val isCur = c == currentFrameIndex
                                    Box(
                                        modifier = Modifier
                                            .width(cellW)
                                            .fillMaxHeight()
                                            .border(0.3.dp, palette.border.copy(alpha = 0.3f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isCur) {
                                            Box(Modifier.width(1.2.dp).fillMaxHeight().background(Color(0xFFD93838)))
                                        }
                                    }
                                }
                            }
                        } else {
                            val lIdx = payload
                            Row(modifier = Modifier.height(rowH)) {
                                for (c in 0 until totalCols) {
                                    val f = project.frames.getOrNull(c)
                                    val hasCel = f != null && (f.layers.getOrNull(lIdx)?.strokes?.isNotEmpty() == true)
                                    val isCur = c == currentFrameIndex
                                    Box(
                                        modifier = Modifier
                                            .width(cellW)
                                            .fillMaxHeight()
                                            .padding(1.dp)
                                            .background(
                                                when {
                                                    isCur && hasCel -> palette.accent.copy(alpha = 0.55f)
                                                    hasCel -> palette.panelAlt
                                                    isCur -> Color(0xFFD93838).copy(alpha = 0.16f)
                                                    else -> Color.Transparent
                                                },
                                                RoundedCornerShape(2.dp)
                                            )
                                            .border(
                                                width = if (isCur) 1.dp else if (hasCel) 0.6.dp else 0.3.dp,
                                                color = if (isCur) Color(0xFFD93838) else if (hasCel) palette.textDim else palette.border.copy(alpha = 0.3f),
                                                shape = RoundedCornerShape(2.dp)
                                            )
                                            .clickable { if (c < project.frames.size) onSelectFrame(c) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (hasCel) {
                                            Text("${c + 1}", color = palette.text, fontSize = 7.6.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 3. ADOBE ANIMATE AUTHENTIC TIMELINE (FLAX NEO)
// ============================================================================

@Composable
fun FlaxAnimateAuthenticTimeline(
    project: AnimationProject,
    currentFrameIndex: Int,
    activeLayerIndex: Int,
    isPlaying: Boolean,
    onionSkinEnabled: Boolean,
    tweenType: CutOutTweenType,
    palette: WorkspacePalette,
    onSelectFrame: (Int) -> Unit,
    onSelectLayer: (Int) -> Unit,
    onToggleLayerVis: (Int) -> Unit,
    onToggleLayerLock: (Int) -> Unit,
    onTogglePlay: () -> Unit,
    onPrevFrame: () -> Unit,
    onNextFrame: () -> Unit,
    onInsertKeyframeF6: () -> Unit,
    onInsertBlankF7: () -> Unit,
    onExtendFrameF5: () -> Unit,
    onToggleOnion: () -> Unit,
    onCycleTween: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeFrame = project.frames.getOrNull(currentFrameIndex)
    val layers = activeFrame?.layers ?: emptyList()
    val hScroll = rememberScrollState()
    val cellW = 16.dp
    val rowH = 21.dp
    val leftW = 98.dp
    val totalCols = max(project.frames.size + 10, 26)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.panel)
            .border(0.8.dp, palette.border)
    ) {
        // Animate classic compact footer/header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .background(palette.header)
                .border(0.5.dp, palette.border)
                .padding(horizontal = 4.dp)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            MiniBarBtn(onClick = onPrevFrame) { Icon(Icons.Default.SkipPrevious, contentDescription = "Anterior", tint = palette.text, modifier = Modifier.size(13.dp)) }
            MiniBarBtn(
                onClick = onTogglePlay,
                bg = if (isPlaying) palette.accent else palette.panelAlt,
                border = palette.accent,
                tag = "flax_tl_play"
            ) { Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "Play", tint = if (isPlaying) Color.White else palette.text, modifier = Modifier.size(13.dp)) }
            MiniBarBtn(onClick = onNextFrame) { Icon(Icons.Default.SkipNext, contentDescription = "Próximo", tint = palette.text, modifier = Modifier.size(13.dp)) }
            Box(Modifier.width(1.dp).height(16.dp).background(palette.border))
            MiniBarBtn(onClick = onExtendFrameF5, bg = palette.panelAlt, border = palette.border) {
                Text("F5", color = palette.text, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
            }
            MiniBarBtn(onClick = onInsertKeyframeF6, bg = palette.panelAlt, border = palette.border) {
                Text("● F6", color = palette.text, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
            }
            MiniBarBtn(onClick = onInsertBlankF7, bg = palette.panelAlt, border = palette.border) {
                Text("○ F7", color = palette.text, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
            }
            MiniBarBtn(
                onClick = onCycleTween,
                bg = if (tweenType != CutOutTweenType.STOP_MOTION) Color(0xFF6B4EFF).copy(alpha = 0.3f) else palette.panelAlt,
                border = if (tweenType != CutOutTweenType.STOP_MOTION) Color(0xFF9E8CFF) else palette.border
            ) { Text(tweenType.labelPt, color = palette.text, fontSize = 8.5.sp, fontWeight = FontWeight.Bold) }
            MiniBarBtn(
                onClick = onToggleOnion,
                bg = if (onionSkinEnabled) palette.accent.copy(alpha = 0.25f) else palette.panelAlt,
                border = if (onionSkinEnabled) palette.accent else palette.border
            ) { Text("Onion", color = if (onionSkinEnabled) palette.accent else palette.textDim, fontSize = 8.5.sp, fontWeight = FontWeight.Bold) }
            Text(" ${currentFrameIndex + 1} / ${project.frames.size}  ${project.fps}fps", color = palette.textDim, fontSize = 8.5.sp)
        }

        // Layer rows + Animate dot/tween grid
        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .width(leftW)
                    .fillMaxHeight()
                    .background(palette.panelAlt)
                    .border(0.5.dp, palette.border)
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(17.dp).background(palette.header).border(0.5.dp, palette.border).padding(horizontal = 4.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text("Layers", color = palette.textDim, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                }
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    layers.forEachIndexed { lIdx, layer ->
                        val sel = lIdx == activeLayerIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(rowH)
                                .background(if (sel) palette.accent.copy(alpha = 0.28f) else Color.Transparent)
                                .border(0.4.dp, palette.border.copy(alpha = 0.45f))
                                .clickable { onSelectLayer(lIdx) }
                                .padding(horizontal = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(if (lIdx % 2 == 0) palette.accent else Color(0xFF47C1BF)))
                            Text(layer.name, color = palette.text, fontSize = 8.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Icon(
                                if (layer.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = "Vis",
                                tint = palette.textDim,
                                modifier = Modifier.size(10.dp).clickable { onToggleLayerVis(lIdx) }
                            )
                            Icon(
                                if (layer.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = "Lock",
                                tint = if (layer.isLocked) Color(0xFFFFD166) else palette.textDim,
                                modifier = Modifier.size(10.dp).clickable { onToggleLayerLock(lIdx) }
                            )
                        }
                    }
                }
            }

            Column(modifier = Modifier.weight(1f).fillMaxHeight().horizontalScroll(hScroll)) {
                Row(modifier = Modifier.height(17.dp).background(palette.header).border(0.5.dp, palette.border)) {
                    for (c in 0 until totalCols) {
                        val isCur = c == currentFrameIndex
                        Box(
                            modifier = Modifier
                                .width(cellW)
                                .fillMaxHeight()
                                .background(if (isCur) palette.accent else Color.Transparent)
                                .border(0.3.dp, palette.border.copy(alpha = 0.4f))
                                .clickable { if (c < project.frames.size) onSelectFrame(c) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (c == 0 || (c + 1) % 5 == 0 || isCur) {
                                Text("${c + 1}", color = if (isCur) Color.White else palette.textDim, fontSize = 7.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    layers.forEachIndexed { lIdx, _ ->
                        Row(modifier = Modifier.height(rowH)) {
                            for (c in 0 until totalCols) {
                                val f = project.frames.getOrNull(c)
                                val hasArt = f?.layers?.getOrNull(lIdx)?.strokes?.isNotEmpty() == true
                                val isCur = c == currentFrameIndex
                                val inTween = f != null && tweenType != CutOutTweenType.STOP_MOTION && c < project.frames.lastIndex
                                Box(
                                    modifier = Modifier
                                        .width(cellW)
                                        .fillMaxHeight()
                                        .background(
                                            when {
                                                inTween -> Color(0xFF6B4EFF).copy(alpha = 0.25f)
                                                f != null && c % 5 == 4 -> palette.panelAlt.copy(alpha = 0.85f)
                                                f != null -> palette.panelAlt.copy(alpha = 0.4f)
                                                else -> Color.Transparent
                                            }
                                        )
                                        .border(0.3.dp, palette.border.copy(alpha = 0.45f))
                                        .clickable { if (c < project.frames.size) onSelectFrame(c) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (f != null) {
                                        if (hasArt) {
                                            Box(Modifier.size(6.dp).clip(CircleShape).background(palette.text))
                                        } else {
                                            Box(Modifier.size(5.dp).border(1.dp, palette.textDim, CircleShape))
                                        }
                                    }
                                    if (isCur) {
                                        Box(Modifier.width(1.5.dp).fillMaxHeight().background(palette.accent))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 4. FLIPACLIP AUTHENTIC FILMSTRIP (CLIP NEX) WITH REAL THUMBNAIL DRAWINGS
// ============================================================================

@Composable
fun ClipNexAuthenticFilmstrip(
    project: AnimationProject,
    currentFrameIndex: Int,
    isPlaying: Boolean,
    onionSkinEnabled: Boolean,
    palette: WorkspacePalette,
    onSelectFrame: (Int) -> Unit,
    onAddFrame: () -> Unit,
    onTogglePlay: () -> Unit,
    onToggleOnion: () -> Unit,
    onOpenAudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp)
            .background(palette.panel)
            .border(0.8.dp, palette.border)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(palette.panelAlt)
                    .clickable(onClick = onOpenAudio),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.VolumeUp, contentDescription = "Áudio", tint = palette.text, modifier = Modifier.size(15.dp))
            }
            Text("${project.fps}fps", color = palette.textDim, fontSize = 8.sp, fontWeight = FontWeight.Bold)
        }

        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(if (onionSkinEnabled) palette.accent.copy(alpha = 0.28f) else palette.panelAlt)
                .clickable(onClick = onToggleOnion),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Visibility, contentDescription = "Onion Skin", tint = if (onionSkinEnabled) palette.accent else palette.textDim, modifier = Modifier.size(15.dp))
        }

        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            itemsIndexed(project.frames) { idx, frame ->
                val sel = idx == currentFrameIndex
                Box(
                    modifier = Modifier
                        .width(66.dp)
                        .height(48.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .border(if (sel) 2.5.dp else 1.dp, if (sel) palette.accent else palette.border, RoundedCornerShape(7.dp))
                        .clickable { onSelectFrame(idx) }
                        .testTag("clip_nex_frame_$idx")
                ) {
                    FrameMiniThumbnail(
                        frame = frame,
                        projectWidth = project.resolution.width,
                        projectHeight = project.resolution.height,
                        paperColor = Color(0xFFFFFFFF),
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(2.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (sel) palette.accent else Color.Black.copy(alpha = 0.62f))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text("${idx + 1}", color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            item {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.panelAlt)
                        .border(1.2.dp, palette.accent.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                        .clickable(onClick = onAddFrame)
                        .testTag("clip_nex_add_frame_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Adicionar quadro", tint = palette.accent, modifier = Modifier.size(20.dp))
                }
            }
        }

        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(palette.accent)
                .clickable(onClick = onTogglePlay)
                .testTag("clip_nex_play_btn"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (isPlaying) "Pausar" else "Play",
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
