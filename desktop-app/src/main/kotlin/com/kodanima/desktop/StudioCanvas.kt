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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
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
import com.kodanima.shared.animation.SharedPaperTextureKind
import com.kodanima.shared.animation.SharedRigAndFilterEngine
import com.kodanima.shared.canvas.SharedCanvasGeometry
import com.kodanima.shared.canvas.SharedCanvasViewport
import com.kodanima.shared.canvas.SharedLayerBlendMode
import com.kodanima.shared.canvas.SharedPoint2D
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Cross-platform Kotlin Compose + Skia Canvas backed directly by [SharedCanvasGeometry]
 * (the exact same pure-Kotlin math compiled into Android `:app`):
 * - Shared zoom/pan/rotation coordinate transform (`screenToCanvas`, `zoomAroundPivot`)
 * - Shared stroke stabilizer (`stabilizePoint`), mirror X (`mirrorPointX`), proportional shapes
 * - Shared eraser segment-splitting & exact polygon lasso clipping
 * - Shared layer blend modes (`Normal`, `Multiply`, `Screen`, `Overlay`, `Darken`, `Lighten`, `Add`)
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
    stabilizer: Float = 0.25f,
    onionSkin: Boolean,
    onionSkinAlpha: Float = 0.35f,
    mirrorX: Boolean,
    showRulers: Boolean,
    eraseOutsideLasso: Boolean,
    spaceHeld: Boolean,
    zoom: Float,
    pan: Offset,
    rotationDeg: Float = 0f,
    expressionMode: Int = 0,
    showBones: Boolean = false,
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
    val sizeHolder = remember { CanvasSizeHolder(Size(1280f, 720f)) }
    val reusablePath = remember { Path() }
    var shiftHeld by remember { mutableStateOf(false) }

    val latestTool by rememberUpdatedState(activeTool)
    val latestColor by rememberUpdatedState(activeColorArgb)
    val latestBrush by rememberUpdatedState(brushSize)
    val latestEraser by rememberUpdatedState(eraserSize)
    val latestOpacity by rememberUpdatedState(opacity)
    val latestStabilizer by rememberUpdatedState(stabilizer)
    val latestMirror by rememberUpdatedState(mirrorX)
    val latestEraseOut by rememberUpdatedState(eraseOutsideLasso)
    val latestSpace by rememberUpdatedState(spaceHeld)
    val latestZoom by rememberUpdatedState(zoom)
    val latestPan by rememberUpdatedState(pan)
    val latestRotation by rememberUpdatedState(rotationDeg)
    val latestFrameIdx by rememberUpdatedState(frameIndex)
    val latestLayerIdx by rememberUpdatedState(activeLayerIndex)

    fun currentViewport(): SharedCanvasViewport = SharedCanvasViewport(
        zoom = latestZoom,
        panX = latestPan.x,
        panY = latestPan.y,
        rotationDeg = latestRotation,
        mirrorHorizontal = latestMirror
    )

    fun toCanvasCoords(screenPos: Offset, clampToBounds: Boolean): Offset {
        val pt = SharedCanvasGeometry.screenToCanvas(
            screenX = screenPos.x,
            screenY = screenPos.y,
            viewportW = sizeHolder.size.width,
            viewportH = sizeHolder.size.height,
            docW = project.width,
            docH = project.height,
            viewport = currentViewport()
        )
        return if (clampToBounds) {
            Offset(pt.x.coerceIn(0f, project.width.toFloat()), pt.y.coerceIn(0f, project.height.toFloat()))
        } else {
            Offset(pt.x.coerceIn(-40f, project.width + 40f), pt.y.coerceIn(-40f, project.height + 40f))
        }
    }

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
                val factor = (1f - delta * 0.12f).coerceIn(0.6f, 1.5f)
                val (nextZ, nextPx, nextPy) = SharedCanvasGeometry.zoomAroundPivot(
                    pivotX = cursor.x,
                    pivotY = cursor.y,
                    viewportCenterX = sizeHolder.size.width * 0.5f,
                    viewportCenterY = sizeHolder.size.height * 0.5f,
                    currentZoom = latestZoom,
                    currentPanX = latestPan.x,
                    currentPanY = latestPan.y,
                    factor = factor
                )
                onZoomPanChange(nextZ, Offset(nextPx, nextPy))
            }
            .onPointerEvent(PointerEventType.Press) { evt ->
                if (evt.button == PointerButton.Secondary) {
                    evt.changes.firstOrNull()?.position?.let(onRightClick)
                }
            }
            .pointerInput(project.id) {
                detectTapGestures { pos ->
                    val cPos = toCanvasCoords(pos, clampToBounds = true)
                    val cx = cPos.x
                    val cy = cPos.y
                    val frame = project.frames.getOrNull(latestFrameIdx) ?: return@detectTapGestures
                    val layer = frame.layers.getOrNull(latestLayerIdx)
                    when (latestTool) {
                        ToolType.EYEDROPPER -> {
                            val hit = frame.layers.asReversed()
                                .filter { it.visible && !it.isFolder }
                                .firstNotNullOfOrNull { l ->
                                    l.strokes.asReversed().firstOrNull { s ->
                                        SharedCanvasGeometry.hitTestPolyline(
                                            s.points.map { SharedPoint2D(it.x, it.y, it.pressure) },
                                            cx,
                                            cy,
                                            tolerance = max(16f, s.brushSize * 0.8f)
                                        )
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
                            if (layer != null && layer.visible && !layer.locked && !layer.isFolder &&
                                latestTool != ToolType.SELECTION_ARROW && latestTool != ToolType.ERASER && latestTool != ToolType.LASSO
                            ) {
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
                        val cPos = toCanvasCoords(start, clampToBounds = true)
                        val cx = cPos.x
                        val cy = cPos.y
                        val layer = project.frames.getOrNull(latestFrameIdx)?.layers?.getOrNull(latestLayerIdx)
                        if (layer == null || !layer.visible || layer.locked || layer.isFolder) {
                            onNotify("Camada oculta, bloqueada ou pasta!")
                            return@detectDragGestures
                        }
                        if (latestTool == ToolType.SELECTION_ARROW) {
                            moveStrokeIdx = layer.strokes.indexOfLast { s ->
                                SharedCanvasGeometry.hitTestPolyline(
                                    s.points.map { SharedPoint2D(it.x, it.y, it.pressure) },
                                    cx,
                                    cy,
                                    tolerance = max(24f, s.brushSize)
                                )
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
                        val cPos = toCanvasCoords(change.position, clampToBounds = false)
                        val cx = cPos.x
                        val cy = cPos.y

                        if (latestTool == ToolType.SELECTION_ARROW) {
                            val idx = moveStrokeIdx
                            val prev = lastCanvasDrag
                            if (idx != null && prev != null) {
                                val dx = cx - prev.x
                                val dy = cy - prev.y
                                project.frames.getOrNull(latestFrameIdx)?.layers?.getOrNull(latestLayerIdx)?.strokes?.getOrNull(idx)?.let { s ->
                                    val moved = SharedCanvasGeometry.transformPointsAffine2D(
                                        points = s.points.map { SharedPoint2D(it.x, it.y, it.pressure) },
                                        pivotX = 0f,
                                        pivotY = 0f,
                                        offsetX = dx,
                                        offsetY = dy
                                    )
                                    s.points.clear()
                                    moved.forEach { s.points.add(StrokePoint(it.x, it.y, it.pressure)) }
                                }
                                lastCanvasDrag = Offset(cx, cy)
                            } else {
                                onZoomPanChange(latestZoom, latestPan + dragAmount)
                            }
                            return@detectDragGestures
                        }

                        val cur = activeStroke ?: return@detectDragGestures
                        val pRaw = change.pressure.let { if (it in 0.01f..1f) it else 0.85f }
                        val rawPt = SharedPoint2D(cx, cy, pRaw)
                        val updated = cur.points.toMutableList()
                        when (latestTool) {
                            ToolType.LINE, ToolType.RECTANGLE, ToolType.CIRCLE -> {
                                val constrained = if (shiftHeld && updated.isNotEmpty()) {
                                    GeometryOps.constrainShapePoint(updated.first(), StrokePoint(cx, cy, pRaw), latestTool)
                                } else {
                                    StrokePoint(cx, cy, pRaw)
                                }
                                if (updated.size >= 2) updated[1] = constrained else updated.add(constrained)
                            }
                            ToolType.ERASER, ToolType.LASSO -> {
                                val last = updated.lastOrNull()
                                if (last == null || hypot(last.x - cx, last.y - cy) >= 1.5f) {
                                    updated.add(StrokePoint(cx, cy, pRaw))
                                }
                            }
                            else -> {
                                val last = updated.lastOrNull()
                                val nextPt = if (last != null) {
                                    SharedCanvasGeometry.stabilizePoint(
                                        SharedPoint2D(last.x, last.y, last.pressure),
                                        rawPt,
                                        latestStabilizer
                                    )
                                } else rawPt
                                if (last == null || hypot(last.x - nextPt.x, last.y - nextPt.y) >= 1.1f) {
                                    updated.add(StrokePoint(nextPt.x, nextPt.y, nextPt.pressure))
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
                                    m.points.replaceAll { sp ->
                                        val mp = SharedCanvasGeometry.mirrorPointX(SharedPoint2D(sp.x, sp.y, sp.pressure), project.width)
                                        StrokePoint(mp.x, mp.y, mp.pressure)
                                    }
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
            sizeHolder.size = size
            val paper = SharedCanvasGeometry.computePaperFitRect(size.width, size.height, project.width, project.height)
            val topLeft = Offset(paper.left, paper.top)
            val pSize = Size(paper.width, paper.height)
            val sx = pSize.width / max(1, project.width)
            val sy = pSize.height / max(1, project.height)
            val pivot = Offset(size.width * 0.5f, size.height * 0.5f)
            val onionA = onionSkinAlpha.coerceIn(0.08f, 0.80f)

            translate(left = pan.x, top = pan.y) {
                scale(scale = zoom.coerceAtLeast(SharedCanvasGeometry.MIN_ZOOM), pivot = pivot) {
                    rotate(degrees = rotationDeg, pivot = pivot) {
                        // Crisp soft drop shadow around paper
                        drawRect(
                            color = Color.Black.copy(alpha = 0.45f),
                            topLeft = topLeft + Offset(6f / zoom.coerceAtLeast(0.5f), 6f / zoom.coerceAtLeast(0.5f)),
                            size = pSize
                        )
                        // Paper sheet background
                        val paperColor = Color(SharedRigAndFilterEngine.applyExpressionColorArgb(project.backgroundArgb, expressionMode))
                        drawRect(color = paperColor, topLeft = topLeft, size = pSize)
                        drawRect(color = palette.border, topLeft = topLeft, size = pSize, style = Stroke(width = 1.2f / zoom.coerceAtLeast(0.5f)))

                        clipRect(topLeft.x, topLeft.y, topLeft.x + pSize.width, topLeft.y + pSize.height) {
                            if (onionSkin) {
                                if (frameIndex > 0) {
                                    drawFrameStrokes(project.frames[frameIndex - 1], topLeft, sx, sy, textMeasurer, Color(0xFFFF4B4B).copy(alpha = onionA), expressionMode, reusablePath)
                                }
                                if (frameIndex + 1 < project.frames.size) {
                                    drawFrameStrokes(project.frames[frameIndex + 1], topLeft, sx, sy, textMeasurer, Color(0xFF38B6FF).copy(alpha = onionA * 0.85f), expressionMode, reusablePath)
                                }
                            }

                            project.frames.getOrNull(frameIndex)?.let { f ->
                                drawFrameStrokes(f, topLeft, sx, sy, textMeasurer, null, expressionMode, reusablePath)
                            }

                            activeStroke?.let { ds ->
                                val tint = when (ds.tool) {
                                    ToolType.ERASER.name -> Color(0x88FF5E7E)
                                    ToolType.LASSO.name -> palette.accent.copy(alpha = 0.85f)
                                    else -> null
                                }
                                drawComposeStroke(ds, topLeft, sx, sy, 1f, BlendMode.SrcOver, textMeasurer, tint, expressionMode, reusablePath)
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

                            val texKind = SharedPaperTextureKind.entries.firstOrNull { it.id == project.paperTextureKind } ?: SharedPaperTextureKind.NONE
                            if (texKind != SharedPaperTextureKind.NONE) {
                                val texA = project.paperTextureOpacity.coerceIn(0.05f, 0.75f)
                                val texCol = Color(0xFF455068).copy(alpha = texA)
                                val step = 28f
                                when (texKind) {
                                    SharedPaperTextureKind.DOT_GRID -> {
                                        var gy = topLeft.y + step * 0.5f
                                        while (gy < topLeft.y + pSize.height) {
                                            var gx = topLeft.x + step * 0.5f
                                            while (gx < topLeft.x + pSize.width) {
                                                drawCircle(texCol, 1.4f, Offset(gx, gy))
                                                gx += step
                                            }
                                            gy += step
                                        }
                                    }
                                    SharedPaperTextureKind.BLUEPRINT -> {
                                        val bp = Color(0xFF2B6CB0).copy(alpha = texA)
                                        var gx = topLeft.x
                                        while (gx < topLeft.x + pSize.width) { drawLine(bp, Offset(gx, topLeft.y), Offset(gx, topLeft.y + pSize.height), 0.9f); gx += step }
                                        var gy = topLeft.y
                                        while (gy < topLeft.y + pSize.height) { drawLine(bp, Offset(topLeft.x, gy), Offset(topLeft.x + pSize.width, gy), 0.9f); gy += step }
                                    }
                                    SharedPaperTextureKind.ISOMETRIC -> {
                                        var d = -pSize.height
                                        while (d < pSize.width + pSize.height) {
                                            drawLine(texCol, Offset(topLeft.x + d, topLeft.y), Offset(topLeft.x + d - pSize.height * 0.58f, topLeft.y + pSize.height), 0.8f)
                                            drawLine(texCol, Offset(topLeft.x + d - pSize.height * 0.58f, topLeft.y), Offset(topLeft.x + d, topLeft.y + pSize.height), 0.8f)
                                            d += step * 1.4f
                                        }
                                    }
                                    SharedPaperTextureKind.CANVAS_WEAVE -> {
                                        var gx = topLeft.x
                                        while (gx < topLeft.x + pSize.width) { drawLine(texCol.copy(alpha = texA * 0.45f), Offset(gx, topLeft.y), Offset(gx, topLeft.y + pSize.height), 1f); gx += 12f }
                                        var gy = topLeft.y
                                        while (gy < topLeft.y + pSize.height) { drawLine(texCol.copy(alpha = texA * 0.45f), Offset(topLeft.x, gy), Offset(topLeft.x + pSize.width, gy), 1f); gy += 12f }
                                    }
                                    SharedPaperTextureKind.COLD_PRESS, SharedPaperTextureKind.GRAIN -> {
                                        val baseStep = if (texKind == SharedPaperTextureKind.GRAIN) 14f else 20f
                                        val gStep = max(baseStep, max(pSize.width, pSize.height) / 56f)
                                        var row = 0
                                        var gy = topLeft.y + 4f
                                        while (gy < topLeft.y + pSize.height) {
                                            var colIdx = 0
                                            var gx = topLeft.x + 4f
                                            while (gx < topLeft.x + pSize.width) {
                                                if ((row * 31 + colIdx * 17) % 3 == 0) {
                                                    drawCircle(texCol.copy(alpha = texA * 0.45f), if (texKind == SharedPaperTextureKind.GRAIN) 1f else 2.2f, Offset(gx, gy))
                                                }
                                                gx += gStep; colIdx++
                                            }
                                            gy += gStep; row++
                                        }
                                    }
                                    else -> Unit
                                }
                            }

                            if (showBones && project.bones.isNotEmpty()) {
                                val poses = SharedRigAndFilterEngine.resolveWorldTransforms(project.bones)
                                poses.forEach { pose ->
                                    val a = Offset(topLeft.x + pose.startX * sx, topLeft.y + pose.startY * sy)
                                    val b = Offset(topLeft.x + pose.endX * sx, topLeft.y + pose.endY * sy)
                                    drawLine(Color(0xFF00E5FF), a, b, strokeWidth = max(2.2f, 3.2f / zoom.coerceAtLeast(0.5f)), cap = StrokeCap.Round)
                                    drawCircle(Color(0xFFFFB74D), radius = max(3.5f, 5f / zoom.coerceAtLeast(0.5f)), center = a)
                                    drawCircle(Color(0xFF00E5FF), radius = max(2.5f, 3.5f / zoom.coerceAtLeast(0.5f)), center = b)
                                }
                            }
                        }
                    }
                }
            }

            // Dynamic hollow brush cursor ring (in screen space)
            hoverPos?.let { hp ->
                val ringCol = when (activeTool) {
                    ToolType.ERASER -> Color(0xFFFF5E7E)
                    ToolType.LASSO -> palette.accent
                    else -> Color(0xAAFFFFFF)
                }
                val sz = if (activeTool == ToolType.ERASER) eraserSize else brushSize
                drawCircle(ringCol, radius = max(3f, sz * sx * zoom * 0.5f), center = hp, style = Stroke(width = 1.2f))
            }
        }
    }
}

private fun toComposeBlendMode(id: String): BlendMode = when (SharedLayerBlendMode.fromId(id)) {
    SharedLayerBlendMode.NORMAL -> BlendMode.SrcOver
    SharedLayerBlendMode.MULTIPLY -> BlendMode.Multiply
    SharedLayerBlendMode.SCREEN -> BlendMode.Screen
    SharedLayerBlendMode.OVERLAY -> BlendMode.Overlay
    SharedLayerBlendMode.DARKEN -> BlendMode.Darken
    SharedLayerBlendMode.LIGHTEN -> BlendMode.Lighten
    SharedLayerBlendMode.ADD -> BlendMode.Plus
}

private class CanvasSizeHolder(var size: Size)

private fun DrawScope.drawFrameStrokes(
    frame: AnimationFrame,
    origin: Offset,
    sx: Float,
    sy: Float,
    textMeasurer: TextMeasurer,
    tint: Color?,
    expressionMode: Int,
    reusablePath: Path
) {
    for (layer in frame.layers) {
        if (!layer.visible || layer.isFolder || layer.opacity <= 0.01f) continue
        val bm = if (tint != null) BlendMode.SrcOver else toComposeBlendMode(layer.blendMode)
        for (ds in layer.strokes) {
            drawComposeStroke(ds, origin, sx, sy, layer.opacity, bm, textMeasurer, tint, expressionMode, reusablePath)
        }
    }
}

private fun DrawScope.drawComposeStroke(
    ds: DrawingStroke,
    origin: Offset,
    sx: Float,
    sy: Float,
    layerOpacity: Float,
    blendMode: BlendMode,
    textMeasurer: TextMeasurer,
    tint: Color?,
    expressionMode: Int,
    reusablePath: Path
) {
    if (ds.points.isEmpty()) return
    val base = tint ?: Color(SharedRigAndFilterEngine.applyExpressionColorArgb(ds.colorArgb, expressionMode))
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
            drawLine(col, Offset(origin.x + a.x * sx, origin.y + a.y * sy), Offset(origin.x + z.x * sx, origin.y + z.y * sy), width, cap = StrokeCap.Round, blendMode = blendMode)
        }
        ToolType.RECTANGLE.name -> if (ds.points.size >= 2) {
            val a = ds.points.first()
            val z = ds.points.last()
            drawRect(
                color = col,
                topLeft = Offset(origin.x + min(a.x, z.x) * sx, origin.y + min(a.y, z.y) * sy),
                size = Size(abs(z.x - a.x) * sx, abs(z.y - a.y) * sy),
                style = Stroke(width = width, join = StrokeJoin.Round),
                blendMode = blendMode
            )
        }
        ToolType.CIRCLE.name -> if (ds.points.size >= 2) {
            val a = ds.points.first()
            val z = ds.points.last()
            val rad = hypot((z.x - a.x) * sx, (z.y - a.y) * sy)
            drawCircle(col, radius = rad, center = Offset(origin.x + a.x * sx, origin.y + a.y * sy), style = Stroke(width = width), blendMode = blendMode)
        }
        else -> {
            if (ds.points.size == 1) {
                val p = ds.points.first()
                drawCircle(col, radius = max(1f, width * 0.5f), center = Offset(origin.x + p.x * sx, origin.y + p.y * sy), blendMode = blendMode)
            } else {
                reusablePath.reset()
                reusablePath.moveTo(origin.x + ds.points[0].x * sx, origin.y + ds.points[0].y * sy)
                for (i in 1 until ds.points.size) {
                    val prev = ds.points[i - 1]
                    val cur = ds.points[i]
                    val midX = (prev.x + cur.x) * 0.5f
                    val midY = (prev.y + cur.y) * 0.5f
                    reusablePath.quadraticTo(origin.x + prev.x * sx, origin.y + prev.y * sy, origin.x + midX * sx, origin.y + midY * sy)
                }
                val last = ds.points.last()
                reusablePath.lineTo(origin.x + last.x * sx, origin.y + last.y * sy)
                drawPath(reusablePath, col, style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = blendMode)
            }
        }
    }
}
