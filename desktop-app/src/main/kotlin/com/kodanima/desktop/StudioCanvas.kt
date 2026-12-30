package com.kodanima.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * High-performance Kotlin Compose + Skia Canvas matching Android Kodanima `CanvasView.kt`:
 * - Full-bleed dark backdrop with crisp shadow paper sheet
 * - Variable-width smooth rounded ink strokes, Shapes (with Shift constrain), Text
 * - Eraser segment-splitting, Lasso inside/outside erasing, Mirror X, Onion Skin
 * - Cursor-centered mouse wheel zoom, Space/Middle drag pan, dynamic hollow brush ring
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun StudioCanvas(
    project: AnimationProject,
    frameIndex: Int,
    activeLayerIndex: Int,
    activeTool: ToolType,
    activeColorArgb: Int,
    brushSize: Float,
    eraserSize: Float,
    opacity: Float,
    onionSkin: Boolean,
    mirrorX: Boolean,
    showRulers: Boolean,
    eraseOutsideLasso: Boolean,
    spaceHeld: Boolean,
    zoom: Float,
    pan: Offset,
    palette: ResolvedPalette,
    onZoomPanChange: (Float, Offset) -> Unit,
    onPickColor: (Int) -> Unit,
    onBucketFill: (Int) -> Unit,
    onRequestText: (canvasPos: Offset, screenPos: Offset) -> Unit,
    onCommitEntry: (UndoEntry, List<DrawingStroke>?) -> Unit,
    onRightClick: (Offset) -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    var activeStroke by remember { mutableStateOf<DrawingStroke?>(null) }
    var hoverPos by remember { mutableStateOf<Offset?>(null) }
    var moveStrokeIdx by remember { mutableStateOf<Int?>(null) }
    var moveBeforeSnapshot by remember { mutableStateOf<List<DrawingStroke>?>(null) }
    var lastCanvasDrag by remember { mutableStateOf<Offset?>(null) }

    val latestTool by rememberUpdatedState(activeTool)
    val latestColor by rememberUpdatedState(activeColorArgb)
    val latestBrush by rememberUpdatedState(brushSize)
    val latestEraser by rememberUpdatedState(eraserSize)
    val latestOpacity by rememberUpdatedState(opacity)
    val latestMirror by rememberUpdatedState(mirrorX)
    val latestEraseOut by rememberUpdatedState(eraseOutsideLasso)
    val latestSpace by rememberUpdatedState(spaceHeld)
    val latestZoom by rememberUpdatedState(zoom)
    val latestPan by rememberUpdatedState(pan)
    val latestFrameIdx by rememberUpdatedState(frameIndex)
    val latestLayerIdx by rememberUpdatedState(activeLayerIndex)

    fun paperRectFor(canvasSize: Size): Pair<Offset, Size> {
        val aspect = project.width.coerceAtLeast(1).toFloat() / project.height.coerceAtLeast(1).toFloat()
        val availW = (canvasSize.width - 140f).coerceAtLeast(160f)
        val availH = (canvasSize.height - 190f).coerceAtLeast(140f)
        val fitH = min(availH, availW / aspect)
        val fitW = fitH * aspect
        val w = fitW * latestZoom
        val h = w / aspect
        val center = Offset(canvasSize.width * 0.5f, canvasSize.height * 0.46f) + latestPan
        return Pair(Offset(center.x - w * 0.5f, center.y - h * 0.5f), Size(w, h))
    }

    var measuredSize by remember { mutableStateOf(Size(1280f, 720f)) }
    var shiftHeld by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bg)
            .onPointerEvent(PointerEventType.Move) { evt ->
                shiftHeld = evt.keyboardModifiers.isShiftPressed
                hoverPos = evt.changes.firstOrNull()?.position
            }
            .onPointerEvent(PointerEventType.Exit) {
                hoverPos = null
            }
            .onPointerEvent(PointerEventType.Scroll) { evt ->
                val delta = evt.changes.firstOrNull()?.scrollDelta?.y ?: return@onPointerEvent
                val cursor = evt.changes.firstOrNull()?.position ?: return@onPointerEvent
                val oldZoom = latestZoom
                val newZoom = (oldZoom * (1f - delta * 0.12f)).coerceIn(0.25f, 8f)
                val (topLeft, pSize) = paperRectFor(measuredSize)
                val pCenter = Offset(topLeft.x + pSize.width * 0.5f, topLeft.y + pSize.height * 0.5f)
                val factor = newZoom / oldZoom
                val newPan = latestPan - (cursor - pCenter) * (factor - 1f)
                onZoomPanChange(newZoom, newPan)
            }
            .onPointerEvent(PointerEventType.Press) { evt ->
                if (evt.button == PointerButton.Secondary) {
                    evt.changes.firstOrNull()?.position?.let(onRightClick)
                }
            }
            .pointerInput(project.id) {
                detectTapGestures { pos ->
                    val (topLeft, pSize) = paperRectFor(measuredSize)
                    val sx = pSize.width / max(1, project.width)
                    val sy = pSize.height / max(1, project.height)
                    val cx = ((pos.x - topLeft.x) / sx).coerceIn(0f, project.width.toFloat())
                    val cy = ((pos.y - topLeft.y) / sy).coerceIn(0f, project.height.toFloat())
                    val frame = project.frames.getOrNull(latestFrameIdx) ?: return@detectTapGestures
                    val layer = frame.layers.getOrNull(latestLayerIdx)
                    when (latestTool) {
                        ToolType.EYEDROPPER -> {
                            val hit = frame.layers.asReversed()
                                .filter { it.visible && !it.isFolder }
                                .firstNotNullOfOrNull { l ->
                                    l.strokes.asReversed().firstOrNull { s ->
                                        s.points.any { hypot(it.x - cx, it.y - cy) < 22f }
                                    }
                                }
                            val picked = hit?.colorArgb ?: project.backgroundArgb
                            onPickColor(picked)
                            onNotify("Cor capturada: #${Integer.toHexString(picked and 0xFFFFFF).uppercase().padStart(6, '0')}")
                        }
                        ToolType.BUCKET -> onBucketFill(latestColor)
                        ToolType.TEXT -> {
                            if (layer == null || !layer.visible || layer.locked || layer.isFolder) {
                                onNotify("Camada oculta, bloqueada ou pasta!")
                            } else {
                                onRequestText(Offset(cx, cy), pos)
                            }
                        }
                        else -> {
                            if (layer != null && layer.visible && !layer.locked && !layer.isFolder && latestTool != ToolType.SELECTION_ARROW && latestTool != ToolType.ERASER && latestTool != ToolType.LASSO) {
                                val dot = DrawingStroke(
                                    tool = latestTool.name,
                                    colorArgb = latestColor,
                                    brushSize = latestBrush,
                                    opacity = latestOpacity,
                                    points = mutableListOf(StrokePoint(cx, cy, 1f))
                                )
                                layer.strokes.add(dot)
                                onCommitEntry(UndoEntry.AddStrokes(latestFrameIdx, latestLayerIdx, listOf(dot)), listOf(dot))
                            }
                        }
                    }
                }
            }
            .pointerInput(project.id) {
                detectDragGestures(
                    onDragStart = { start ->
                        if (latestSpace) {
                            lastCanvasDrag = start
                            return@detectDragGestures
                        }
                        val (topLeft, pSize) = paperRectFor(measuredSize)
                        val sx = pSize.width / max(1, project.width)
                        val sy = pSize.height / max(1, project.height)
                        val cx = ((start.x - topLeft.x) / sx).coerceIn(0f, project.width.toFloat())
                        val cy = ((start.y - topLeft.y) / sy).coerceIn(0f, project.height.toFloat())
                        val layer = project.frames.getOrNull(latestFrameIdx)?.layers?.getOrNull(latestLayerIdx)
                        if (layer == null || !layer.visible || layer.locked || layer.isFolder) {
                            onNotify("Camada oculta, bloqueada ou pasta!")
                            return@detectDragGestures
                        }
                        if (latestTool == ToolType.SELECTION_ARROW) {
                            moveStrokeIdx = layer.strokes.indexOfLast { s ->
                                s.points.any { hypot(it.x - cx, it.y - cy) < 28f }
                            }.takeIf { it >= 0 }
                            moveBeforeSnapshot = moveStrokeIdx?.let { layer.strokes.map { s -> s.deepCopy() } }
                            lastCanvasDrag = Offset(cx, cy)
                            return@detectDragGestures
                        }
                        val sz = if (latestTool == ToolType.ERASER) latestEraser else latestBrush
                        val col = if (latestTool == ToolType.ERASER) 0xFFFF5E7E.toInt() else latestColor
                        activeStroke = DrawingStroke(
                            tool = latestTool.name,
                            colorArgb = col,
                            brushSize = sz,
                            opacity = latestOpacity,
                            points = mutableListOf(StrokePoint(cx, cy, 1f))
                        )
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        if (latestSpace) {
                            onZoomPanChange(latestZoom, latestPan + dragAmount)
                            return@detectDragGestures
                        }
                        val (topLeft, pSize) = paperRectFor(measuredSize)
                        val sx = pSize.width / max(1, project.width)
                        val sy = pSize.height / max(1, project.height)
                        val cx = ((change.position.x - topLeft.x) / sx).coerceIn(-20f, project.width + 20f)
                        val cy = ((change.position.y - topLeft.y) / sy).coerceIn(-20f, project.height + 20f)

                        if (latestTool == ToolType.SELECTION_ARROW) {
                            val idx = moveStrokeIdx
                            val prev = lastCanvasDrag
                            if (idx != null && prev != null) {
                                val dx = cx - prev.x
                                val dy = cy - prev.y
                                project.frames.getOrNull(latestFrameIdx)?.layers?.getOrNull(latestLayerIdx)?.strokes?.getOrNull(idx)?.let { s ->
                                    s.points.forEach { it.x += dx; it.y += dy }
                                }
                                lastCanvasDrag = Offset(cx, cy)
                            } else {
                                onZoomPanChange(latestZoom, latestPan + dragAmount)
                            }
                            return@detectDragGestures
                        }

                        val cur = activeStroke ?: return@detectDragGestures
                        val pRaw = change.pressure.let { if (it in 0.01f..1f) it else 0.85f }
                        var pt = StrokePoint(cx, cy, pRaw)
                        val updated = cur.points.toMutableList()
                        when (latestTool) {
                            ToolType.LINE, ToolType.RECTANGLE, ToolType.CIRCLE -> {
                                if (shiftHeld && updated.isNotEmpty()) {
                                    pt = GeometryOps.constrainShapePoint(updated.first(), pt, latestTool)
                                }
                                if (updated.size >= 2) updated[1] = pt else updated.add(pt)
                            }
                            else -> {
                                val last = updated.lastOrNull()
                                if (last == null || hypot(last.x - cx, last.y - cy) >= 1.2f) {
                                    updated.add(pt)
                                }
                            }
                        }
                        activeStroke = cur.copy(points = updated)
                    },
                    onDragEnd = {
                        val beforeMove = moveBeforeSnapshot
                        moveBeforeSnapshot = null
                        val movedIdx = moveStrokeIdx
                        moveStrokeIdx = null
                        lastCanvasDrag = null

                        val layer = project.frames.getOrNull(latestFrameIdx)?.layers?.getOrNull(latestLayerIdx)
                        if (movedIdx != null && beforeMove != null && layer != null) {
                            val after = layer.strokes.map { it.deepCopy() }
                            onCommitEntry(UndoEntry.ReplaceLayer(latestFrameIdx, latestLayerIdx, beforeMove, after), null)
                            return@detectDragGestures
                        }

                        val ds = activeStroke ?: return@detectDragGestures
                        activeStroke = null
                        if (layer == null || ds.points.isEmpty()) return@detectDragGestures

                        when (ds.tool) {
                            ToolType.ERASER.name -> {
                                val before = layer.strokes.map { it.deepCopy() }
                                val r = max(6f, ds.brushSize * 0.65f)
                                val next = mutableListOf<DrawingStroke>()
                                layer.strokes.forEach { s -> next.addAll(GeometryOps.splitStrokeByEraser(s, ds.points, r)) }
                                layer.strokes.clear()
                                layer.strokes.addAll(next)
                                onCommitEntry(UndoEntry.ReplaceLayer(latestFrameIdx, latestLayerIdx, before, next.map { it.deepCopy() }), null)
                            }
                            ToolType.LASSO.name -> {
                                if (ds.points.size >= 3) {
                                    val before = layer.strokes.map { it.deepCopy() }
                                    val next = mutableListOf<DrawingStroke>()
                                    layer.strokes.forEach { s -> next.addAll(GeometryOps.splitStrokeByLasso(s, ds.points, latestEraseOut)) }
                                    layer.strokes.clear()
                                    layer.strokes.addAll(next)
                                    onCommitEntry(UndoEntry.ReplaceLayer(latestFrameIdx, latestLayerIdx, before, next.map { it.deepCopy() }), null)
                                    onNotify(if (latestEraseOut) "Laço: apagado FORA" else "Laço: apagado DENTRO")
                                }
                            }
                            else -> {
                                val committed = mutableListOf(ds)
                                layer.strokes.add(ds)
                                if (latestMirror) {
                                    val m = ds.deepCopy().copy(id = java.util.UUID.randomUUID().toString())
                                    m.points.forEach { it.x = project.width - it.x }
                                    layer.strokes.add(m)
                                    committed.add(m)
                                }
                                onCommitEntry(UndoEntry.AddStrokes(latestFrameIdx, latestLayerIdx, committed.map { it.deepCopy() }), committed)
                            }
                        }
                    },
                    onDragCancel = {
                        activeStroke = null
                        moveStrokeIdx = null
                        moveBeforeSnapshot = null
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            measuredSize = size
            val (topLeft, pSize) = paperRectFor(size)
            val sx = pSize.width / max(1, project.width)
            val sy = pSize.height / max(1, project.height)

            // Crisp soft drop shadow around paper
            drawRect(
                color = Color.Black.copy(alpha = 0.45f),
                topLeft = topLeft + Offset(6f, 6f),
                size = pSize
            )
            // Paper sheet background
            drawRect(
                color = Color(project.backgroundArgb),
                topLeft = topLeft,
                size = pSize
            )
            drawRect(
                color = palette.border,
                topLeft = topLeft,
                size = pSize,
                style = Stroke(width = 1.2f)
            )

            clipRect(topLeft.x, topLeft.y, topLeft.x + pSize.width, topLeft.y + pSize.height) {
                if (onionSkin) {
                    if (frameIndex > 0) {
                        drawFrameStrokes(project.frames[frameIndex - 1], topLeft, sx, sy, textMeasurer, Color(0x55FF4B4B))
                    }
                    if (frameIndex + 1 < project.frames.size) {
                        drawFrameStrokes(project.frames[frameIndex + 1], topLeft, sx, sy, textMeasurer, Color(0x5538B6FF))
                    }
                }

                project.frames.getOrNull(frameIndex)?.let { f ->
                    drawFrameStrokes(f, topLeft, sx, sy, textMeasurer, null)
                }

                activeStroke?.let { ds ->
                    val tint = when (ds.tool) {
                        ToolType.ERASER.name -> Color(0x88FF5E7E)
                        ToolType.LASSO.name -> palette.accent.copy(alpha = 0.85f)
                        else -> null
                    }
                    drawComposeStroke(ds, topLeft, sx, sy, 1f, textMeasurer, tint)
                }

                if (showRulers) {
                    val guide = palette.accent.copy(alpha = 0.42f)
                    for (f in listOf(1f / 3f, 2f / 3f)) {
                        val gx = topLeft.x + pSize.width * f
                        val gy = topLeft.y + pSize.height * f
                        drawLine(guide, Offset(gx, topLeft.y), Offset(gx, topLeft.y + pSize.height), 1f)
                        drawLine(guide, Offset(topLeft.x, gy), Offset(topLeft.x + pSize.width, gy), 1f)
                    }
                }

                if (mirrorX) {
                    val cx = topLeft.x + pSize.width * 0.5f
                    drawLine(palette.secondary.copy(alpha = 0.65f), Offset(cx, topLeft.y), Offset(cx, topLeft.y + pSize.height), 1.4f)
                }
            }

            // Dynamic hollow brush cursor ring
            hoverPos?.let { hp ->
                val ringCol = when (activeTool) {
                    ToolType.ERASER -> Color(0xFFFF5E7E)
                    ToolType.LASSO -> palette.accent
                    else -> Color(0xAAFFFFFF)
                }
                val sz = if (activeTool == ToolType.ERASER) eraserSize else brushSize
                drawCircle(ringCol, radius = max(3f, sz * sx * 0.5f), center = hp, style = Stroke(width = 1.2f))
            }
        }
    }
}

private fun DrawScope.drawFrameStrokes(
    frame: AnimationFrame,
    origin: Offset,
    sx: Float,
    sy: Float,
    textMeasurer: TextMeasurer,
    tint: Color?
) {
    for (layer in frame.layers) {
        if (!layer.visible || layer.isFolder || layer.opacity <= 0.01f) continue
        for (ds in layer.strokes) {
            drawComposeStroke(ds, origin, sx, sy, layer.opacity, textMeasurer, tint)
        }
    }
}

private fun DrawScope.drawComposeStroke(
    ds: DrawingStroke,
    origin: Offset,
    sx: Float,
    sy: Float,
    layerOpacity: Float,
    textMeasurer: TextMeasurer,
    tint: Color?
) {
    if (ds.points.isEmpty()) return
    val base = tint ?: Color(ds.colorArgb)
    val col = base.copy(alpha = (base.alpha * ds.opacity * layerOpacity).coerceIn(0f, 1f))
    val width = max(1f, ds.brushSize * sx)
    when (ds.tool) {
        ToolType.TEXT.name -> {
            val txt = ds.text ?: return
            val p = ds.points.first()
            val layout = textMeasurer.measure(
                text = txt,
                style = TextStyle(color = col, fontSize = max(11f, ds.brushSize * 2.2f * sx).sp, fontWeight = FontWeight.Bold)
            )
            drawText(layout, topLeft = Offset(origin.x + p.x * sx, origin.y + p.y * sy))
        }
        ToolType.LINE.name -> if (ds.points.size >= 2) {
            val a = ds.points.first()
            val z = ds.points.last()
            drawLine(col, Offset(origin.x + a.x * sx, origin.y + a.y * sy), Offset(origin.x + z.x * sx, origin.y + z.y * sy), width, cap = StrokeCap.Round)
        }
        ToolType.RECTANGLE.name -> if (ds.points.size >= 2) {
            val a = ds.points.first()
            val z = ds.points.last()
            drawRect(
                color = col,
                topLeft = Offset(origin.x + min(a.x, z.x) * sx, origin.y + min(a.y, z.y) * sy),
                size = Size(abs(z.x - a.x) * sx, abs(z.y - a.y) * sy),
                style = Stroke(width = width, join = StrokeJoin.Round)
            )
        }
        ToolType.CIRCLE.name -> if (ds.points.size >= 2) {
            val a = ds.points.first()
            val z = ds.points.last()
            val rad = hypot((z.x - a.x) * sx, (z.y - a.y) * sy)
            drawCircle(col, radius = rad, center = Offset(origin.x + a.x * sx, origin.y + a.y * sy), style = Stroke(width = width))
        }
        else -> {
            if (ds.points.size == 1) {
                val p = ds.points.first()
                drawCircle(col, radius = max(1f, width * 0.5f), center = Offset(origin.x + p.x * sx, origin.y + p.y * sy))
            } else {
                val path = Path()
                path.moveTo(origin.x + ds.points[0].x * sx, origin.y + ds.points[0].y * sy)
                for (i in 1 until ds.points.size) {
                    val prev = ds.points[i - 1]
                    val cur = ds.points[i]
                    val midX = (prev.x + cur.x) * 0.5f
                    val midY = (prev.y + cur.y) * 0.5f
                    path.quadraticTo(origin.x + prev.x * sx, origin.y + prev.y * sy, origin.x + midX * sx, origin.y + midY * sy)
                }
                val last = ds.points.last()
                path.lineTo(origin.x + last.x * sx, origin.y + last.y * sy)
                drawPath(path, col, style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}
