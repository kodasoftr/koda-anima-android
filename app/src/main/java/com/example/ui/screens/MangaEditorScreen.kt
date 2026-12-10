package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.net.Uri
import android.os.SystemClock
import android.util.LruCache
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoNotTouch
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.HardwareCapabilitiesEngine
import com.example.engine.KodanimaGraphicsEngine
import com.example.engine.MangaBalloonEngine
import com.example.engine.MangaBrushEngine
import com.example.engine.MangaPanelEngine
import com.example.model.DrawingStroke
import com.example.viewmodel.EditorDialog
import com.example.model.Layer
import com.example.model.LayerBlendEffect
import com.example.model.MangaBrushType
import com.example.model.MangaPage
import com.example.model.MangaProject
import com.example.model.MultiplayerRole
import com.example.model.SpeechBalloon
import com.example.model.StrokePoint
import com.example.model.ToolType
import com.example.ui.components.BrushStudioDrawer
import com.example.ui.components.CollaboratorHorizontalStrip
import com.example.ui.components.ColorPaletteTrayModal
import com.example.ui.components.ColorPickerDialog
import com.example.ui.components.EraserVectorIcon
import com.example.ui.components.KritaBrushStrokeWaveformPreview
import com.example.ui.components.MangaBalloonDialog
import com.example.ui.components.MangaExtraToolsMenu
import com.example.ui.components.MangaPagesPopover
import com.example.ui.components.MangaPanelsTemplateDialog
import com.example.ui.components.MangaQuickSizePopover
import com.example.ui.components.MangaResizeCanvasDialog
import com.example.ui.components.MultiFingerGestureMath
import com.example.ui.components.ProcreateBrushPickerSheet
import com.example.ui.components.QuickCopyPasteGestureMenu
import com.example.ui.components.QuickPaletteFloatingWindow
import com.example.ui.components.SketchBookLayersSheet
import com.example.ui.components.ThreeWheelsIcon
import com.example.ui.components.TouchGesturesDialog
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonPink
import com.example.ui.theme.OrangeAccent
import com.example.viewmodel.KodanimaViewModel
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class MangaToolMode {
    INK_BRUSH,
    ERASER,
    PANEL_KNIFE,
    BALLOON_EDIT
}

private val mangaLayerBitmapCache = object : LruCache<String, Bitmap>(10) {
    override fun entryRemoved(evicted: Boolean, key: String?, oldValue: Bitmap?, newValue: Bitmap?) {
        if (evicted && oldValue != null && !oldValue.isRecycled) {
            oldValue.recycle()
        }
    }
}

/**
 * Minimalist, edge-to-edge Clip Studio-style Manga / Comic / Webtoon Studio (`.khq`).
 * - Zero top/bottom rectangular toolbars — floating translucent micro-pills & Mobile Brush Picker.
 * - Full multi-touch gestures (2-finger pinch/pan/rotate anytime + 2/3/4-finger tap & swipe shortcuts).
 * - Supports ALL Mobile Krita brushes + 9 Manga ink/halftone brushes + Eraser + Vector Koma panels + Balloons.
 * - Strictly mounts zero Timeline / Frames / Play / FPS / Onion Skin controls.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MangaEditorScreen(
    viewModel: KodanimaViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val density = LocalDensity.current
    val currentTheme = uiState.preferences.theme

    val bgColor = Color(currentTheme.bg)
    val panelColor = Color(currentTheme.panel)
    val accentColor = Color(currentTheme.accent)
    val textColor = Color(currentTheme.text)
    val borderCol = accentColor.copy(alpha = 0.36f)

    val project = uiState.activeMangaProject ?: MangaProject()
    val page = project.activePage

    var toolMode by remember { mutableStateOf(MangaToolMode.INK_BRUSH) }
    var useMangaInkEngine by remember { mutableStateOf(true) }
    var activeShapeTool by remember { mutableStateOf<ToolType?>(null) }

    var showMobileBrushSheet by remember { mutableStateOf(false) }
    var showQuickSizePopover by remember { mutableStateOf(false) }
    var showPagesPopover by remember { mutableStateOf(false) }
    var showExtraMenu by remember { mutableStateOf(false) }
    var showLayersSheet by remember { mutableStateOf(false) }
    var showResizeDialog by remember { mutableStateOf(false) }
    var showPanelsSheet by remember { mutableStateOf(false) }
    var showBalloonDialog by remember { mutableStateOf(false) }
    var showTouchGesturesDialog by remember { mutableStateOf(false) }
    var selectedBalloonId by remember { mutableStateOf<String?>(null) }

    // Camera viewport transform (panned/zoomed/rotated seamlessly with 2 fingers at any time)
    var panX by remember(page.id) { mutableFloatStateOf(0f) }
    var panY by remember(page.id) { mutableFloatStateOf(0f) }
    var zoom by remember(page.id) { mutableFloatStateOf(1f) }
    var rotation by remember(page.id) { mutableFloatStateOf(0f) }

    // Canvas container dimensions measured via Canvas DrawScope
    var canvasWidthPx by remember { mutableFloatStateOf(1080f) }
    var canvasHeightPx by remember { mutableFloatStateOf(1920f) }

    val activeStrokePoints = remember { mutableStateListOf<StrokePoint>() }
    var strokeRenderNonce by remember { mutableIntStateOf(0) }
    var knifeStart by remember { mutableStateOf<Offset?>(null) }
    var knifeEnd by remember { mutableStateOf<Offset?>(null) }

    // Multi-touch gesture tracking state
    var isTransforming by remember { mutableStateOf(false) }
    var waitingForFullRelease by remember { mutableStateOf(false) }
    var gestureSessionActive by remember { mutableStateOf(false) }
    var gestureMaxPointers by remember { mutableIntStateOf(0) }
    var gestureDownTimeMs by remember { mutableLongStateOf(0L) }
    var gestureStartCenter by remember { mutableStateOf(Offset.Zero) }
    var gestureLastCenter by remember { mutableStateOf(Offset.Zero) }
    var gestureStartDist by remember { mutableFloatStateOf(0f) }
    var gestureStartAngle by remember { mutableFloatStateOf(0f) }
    var didTransformMove by remember { mutableStateOf(false) }
    var lastCenter by remember { mutableStateOf(Offset.Zero) }
    var lastDistance by remember { mutableFloatStateOf(0f) }
    var lastAngle by remember { mutableFloatStateOf(0f) }
    var isDrawingActive by remember { mutableStateOf(false) }
    var isDraggingBalloon by remember { mutableStateOf(false) }
    var lastDragWorldPos by remember { mutableStateOf(Offset.Zero) }

    val activeBrushSizePx = if (toolMode == MangaToolMode.ERASER) uiState.eraserSize else uiState.brushSize

    val fontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importMangaFont(context, uri)
        }
    }

    val kritaBrushPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importKritaBrushesFromUri(context, uri)
            Toast.makeText(context, "Importando brush do Krita...", Toast.LENGTH_SHORT).show()
        }
    }

    DisposableEffect(project.id) {
        onDispose {
            mangaLayerBitmapCache.evictAll()
        }
    }

    BackHandler {
        when {
            showMobileBrushSheet -> showMobileBrushSheet = false
            uiState.isBrushStudioOpen -> viewModel.closeBrushStudio()
            showExtraMenu -> showExtraMenu = false
            showPagesPopover -> showPagesPopover = false
            showQuickSizePopover -> showQuickSizePopover = false
            uiState.isZenModeActive -> viewModel.setZenModeActive(false)
            else -> viewModel.closeAndSaveMangaProject(context)
        }
    }

    fun screenToPage(sx: Float, sy: Float): Offset {
        val fitScale = min(
            (canvasWidthPx * 0.88f) / page.widthPx.toFloat().coerceAtLeast(1f),
            (canvasHeightPx * 0.88f) / page.heightPx.toFloat().coerceAtLeast(1f)
        ).coerceAtLeast(0.05f)
        val totalScale = fitScale * zoom
        val cx = canvasWidthPx * 0.5f + panX
        val cy = canvasHeightPx * 0.5f + panY
        val dx = (sx - cx) / totalScale
        val dy = (sy - cy) / totalScale
        val rad = Math.toRadians((-rotation).toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val wx = dx * cosA - dy * sinA + page.widthPx * 0.5f
        val wy = dx * sinA + dy * cosA + page.heightPx * 0.5f
        return Offset(wx, wy)
    }

    fun resetMangaViewport() {
        panX = 0f
        panY = 0f
        zoom = 1f
        rotation = 0f
    }

    fun buildCurrentDrawingStroke(points: List<StrokePoint>): DrawingStroke {
        val isEraser = toolMode == MangaToolMode.ERASER
        val resolvedTool = when {
            isEraser -> ToolType.ERASER
            activeShapeTool != null -> activeShapeTool!!
            useMangaInkEngine -> ToolType.PEN
            else -> ToolType.BRUSH
        }
        val paramsJson = if (!isEraser && !useMangaInkEngine) {
            uiState.activeBrushPreset.dynamicParams.toCompactJson()
        } else if (!isEraser) {
            "manga:${project.activeMangaBrush.id}:${project.crispOneBitInk}:${project.halftoneLpi}"
        } else {
            null
        }
        return DrawingStroke(
            id = UUID.randomUUID().toString(),
            authorId = uiState.userAccount.id,
            tool = resolvedTool,
            color = uiState.currentColor,
            brushSize = activeBrushSizePx,
            opacity = uiState.brushOpacity,
            brushPresetId = if (isEraser) uiState.preferences.eraserBrushPresetId else uiState.activeBrushPreset.id,
            customBrushParams = paramsJson,
            points = points
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .testTag("manga_editor_screen")
    ) {
        // 1. Edge-to-Edge Fullscreen Manga Canvas with High-FPS Layer Caching & Multi-Touch Gestures
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .testTag("manga_canvas")
                .pointerInteropFilter { motionEvent ->
                    val pointerCount = motionEvent.pointerCount
                    val densityScale = density.density.coerceAtLeast(1f)
                    val touchSlopScaled = 8f * densityScale

                    if (pointerCount >= 2) {
                        // Cancel accidental 1-finger ink dot if a 2nd finger drops within touch slop
                        if (isDrawingActive) {
                            isDrawingActive = false
                            activeStrokePoints.clear()
                            strokeRenderNonce++
                        }
                        isDraggingBalloon = false
                        knifeStart = null
                        knifeEnd = null
                        waitingForFullRelease = true

                        var sumX = 0f
                        var sumY = 0f
                        for (pi in 0 until pointerCount) {
                            sumX += motionEvent.getX(pi)
                            sumY += motionEvent.getY(pi)
                        }
                        val allCentroid = Offset(sumX / pointerCount, sumY / pointerCount)
                        val p0x = motionEvent.getX(0)
                        val p0y = motionEvent.getY(0)
                        val p1x = motionEvent.getX(1)
                        val p1y = motionEvent.getY(1)
                        val currentCenter = Offset((p0x + p1x) * 0.5f, (p0y + p1y) * 0.5f)
                        val currentDist = hypot(p1x - p0x, p1y - p0y).coerceAtLeast(10f)
                        val currentAngle = Math.toDegrees(
                            atan2((p1y - p0y).toDouble(), (p1x - p0x).toDouble())
                        ).toFloat()

                        when (motionEvent.actionMasked) {
                            MotionEvent.ACTION_POINTER_DOWN -> {
                                val prevMax = gestureMaxPointers
                                isTransforming = true
                                lastCenter = currentCenter
                                lastDistance = currentDist
                                lastAngle = currentAngle
                                if (!gestureSessionActive) {
                                    gestureSessionActive = true
                                    gestureMaxPointers = pointerCount
                                    gestureDownTimeMs = SystemClock.uptimeMillis()
                                    gestureStartCenter = allCentroid
                                    gestureLastCenter = allCentroid
                                    gestureStartDist = currentDist
                                    gestureStartAngle = currentAngle
                                    didTransformMove = false
                                } else {
                                    gestureMaxPointers = max(gestureMaxPointers, pointerCount)
                                    if (prevMax < 3 && pointerCount >= 3 &&
                                        abs(currentDist - gestureStartDist) < 48f * densityScale
                                    ) {
                                        didTransformMove = false
                                    }
                                    if (pointerCount >= gestureMaxPointers) {
                                        gestureStartCenter = allCentroid
                                        gestureLastCenter = allCentroid
                                        gestureStartDist = currentDist
                                        gestureStartAngle = currentAngle
                                    }
                                }
                            }
                            MotionEvent.ACTION_MOVE -> {
                                val prevMax = gestureMaxPointers
                                gestureMaxPointers = max(gestureMaxPointers, pointerCount)
                                if (pointerCount > prevMax) {
                                    gestureStartCenter = allCentroid
                                    gestureLastCenter = allCentroid
                                } else if (pointerCount == gestureMaxPointers) {
                                    gestureLastCenter = allCentroid
                                }

                                if (pointerCount == 2 && (gestureMaxPointers == 2 || didTransformMove)) {
                                    var angleFromStart = currentAngle - gestureStartAngle
                                    while (angleFromStart > 180f) angleFromStart -= 360f
                                    while (angleFromStart < -180f) angleFromStart += 360f
                                    val movedFromStart = hypot(
                                        allCentroid.x - gestureStartCenter.x,
                                        allCentroid.y - gestureStartCenter.y
                                    )
                                    val distDelta = abs(currentDist - gestureStartDist)
                                    if (!didTransformMove && (
                                            movedFromStart > touchSlopScaled ||
                                                distDelta > touchSlopScaled ||
                                                abs(angleFromStart) > 3.0f
                                            )
                                    ) {
                                        didTransformMove = true
                                        lastCenter = currentCenter
                                        lastDistance = currentDist
                                        lastAngle = currentAngle
                                    }
                                    if (didTransformMove && isTransforming && lastDistance > 0f) {
                                        val rawZoomFactor = (currentDist / lastDistance).coerceIn(0.65f, 1.55f)
                                        val panDelta = currentCenter - lastCenter
                                        var angleDiff = currentAngle - lastAngle
                                        while (angleDiff > 180f) angleDiff -= 360f
                                        while (angleDiff < -180f) angleDiff += 360f

                                        val curZoom = zoom.coerceAtLeast(0.15f)
                                        val targetZoom = (curZoom * rawZoomFactor).coerceIn(0.25f, 8.0f)
                                        val effZoom = targetZoom / curZoom
                                        val vx = lastCenter.x - (canvasWidthPx * 0.5f + panX)
                                        val vy = lastCenter.y - (canvasHeightPx * 0.5f + panY)
                                        val rad = Math.toRadians(angleDiff.toDouble())
                                        val cosA = cos(rad).toFloat()
                                        val sinA = sin(rad).toFloat()
                                        val rotScaledVx = (vx * cosA - vy * sinA) * effZoom
                                        val rotScaledVy = (vx * sinA + vy * cosA) * effZoom
                                        panX += (vx - rotScaledVx) + panDelta.x
                                        panY += (vy - rotScaledVy) + panDelta.y
                                        zoom = targetZoom
                                        rotation += angleDiff

                                        lastCenter = currentCenter
                                        lastDistance = currentDist
                                        lastAngle = currentAngle
                                    }
                                }
                            }
                            MotionEvent.ACTION_POINTER_UP -> {
                                waitingForFullRelease = true
                                isTransforming = false
                            }
                            MotionEvent.ACTION_CANCEL -> {
                                waitingForFullRelease = false
                                isTransforming = false
                                gestureSessionActive = false
                                gestureMaxPointers = 0
                                didTransformMove = false
                            }
                        }
                        return@pointerInteropFilter true
                    }

                    // Single pointer handling (respecting Stylus-Only mode & Multi-Finger Release Classification)
                    if (pointerCount == 1) {
                        if (motionEvent.actionMasked == MotionEvent.ACTION_DOWN) {
                            waitingForFullRelease = false
                            isTransforming = false
                            gestureSessionActive = false
                            gestureMaxPointers = 1
                            didTransformMove = false
                            // Dismiss open popovers smoothly when user starts drawing
                            if (showQuickSizePopover) showQuickSizePopover = false
                            if (showPagesPopover) showPagesPopover = false
                            if (showExtraMenu) showExtraMenu = false
                        }

                        if (waitingForFullRelease) {
                            if (motionEvent.actionMasked == MotionEvent.ACTION_UP ||
                                motionEvent.actionMasked == MotionEvent.ACTION_CANCEL
                            ) {
                                if (motionEvent.actionMasked == MotionEvent.ACTION_UP &&
                                    gestureSessionActive &&
                                    !didTransformMove
                                ) {
                                    val elapsed = SystemClock.uptimeMillis() - gestureDownTimeMs
                                    val dx = gestureLastCenter.x - gestureStartCenter.x
                                    val dy = gestureLastCenter.y - gestureStartCenter.y
                                    val detected = MultiFingerGestureMath.classifyRelease(
                                        maxPointers = gestureMaxPointers,
                                        elapsedMs = elapsed,
                                        peakCentroidDxPx = dx,
                                        peakCentroidDyPx = dy,
                                        density = density.density
                                    )
                                    if (detected != null) {
                                        viewModel.executeMultiFingerGesture(
                                            gesture = detected,
                                            onResetMangaView = { resetMangaViewport() }
                                        )
                                    }
                                }
                                waitingForFullRelease = false
                                isTransforming = false
                                gestureSessionActive = false
                                gestureMaxPointers = 0
                                didTransformMove = false
                                isDrawingActive = false
                                isDraggingBalloon = false
                                activeStrokePoints.clear()
                                strokeRenderNonce++
                            }
                            return@pointerInteropFilter true
                        }

                        val isStylus = motionEvent.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS ||
                            motionEvent.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER
                        if (uiState.isStylusOnlyMode && !isStylus) {
                            return@pointerInteropFilter false
                        }

                        val ptWorld = screenToPage(motionEvent.x, motionEvent.y)
                        val pressure = if (motionEvent.pressure > 0.01f) {
                            motionEvent.pressure.coerceIn(0.15f, 1.5f)
                        } else {
                            1.0f
                        }

                        when (motionEvent.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                when (toolMode) {
                                    MangaToolMode.INK_BRUSH, MangaToolMode.ERASER -> {
                                        isDrawingActive = true
                                        activeStrokePoints.clear()
                                        activeStrokePoints.add(StrokePoint(ptWorld.x, ptWorld.y, pressure))
                                        strokeRenderNonce++
                                    }
                                    MangaToolMode.PANEL_KNIFE -> {
                                        knifeStart = ptWorld
                                        knifeEnd = ptWorld
                                    }
                                    MangaToolMode.BALLOON_EDIT -> {
                                        val hit = page.balloons.lastOrNull { b ->
                                            abs(ptWorld.x - b.centerX) <= b.width * 0.6f &&
                                                abs(ptWorld.y - b.centerY) <= b.height * 0.6f
                                        }
                                        selectedBalloonId = hit?.id
                                        isDraggingBalloon = hit != null
                                        lastDragWorldPos = ptWorld
                                    }
                                }
                            }
                            MotionEvent.ACTION_MOVE -> {
                                when (toolMode) {
                                    MangaToolMode.INK_BRUSH, MangaToolMode.ERASER -> {
                                        if (isDrawingActive) {
                                            if (activeShapeTool != null && activeStrokePoints.size >= 1) {
                                                val first = activeStrokePoints.first()
                                                activeStrokePoints.clear()
                                                activeStrokePoints.add(first)
                                                activeStrokePoints.add(StrokePoint(ptWorld.x, ptWorld.y, 1.0f))
                                            } else {
                                                for (h in 0 until motionEvent.historySize) {
                                                    val hx = motionEvent.getHistoricalX(h)
                                                    val hy = motionEvent.getHistoricalY(h)
                                                    val hp = motionEvent.getHistoricalPressure(h).let {
                                                        if (it > 0.01f) it.coerceIn(0.15f, 1.5f) else 1.0f
                                                    }
                                                    val hw = screenToPage(hx, hy)
                                                    activeStrokePoints.add(StrokePoint(hw.x, hw.y, hp))
                                                }
                                                activeStrokePoints.add(StrokePoint(ptWorld.x, ptWorld.y, pressure))
                                            }
                                            strokeRenderNonce++
                                        }
                                    }
                                    MangaToolMode.PANEL_KNIFE -> {
                                        knifeEnd = ptWorld
                                    }
                                    MangaToolMode.BALLOON_EDIT -> {
                                        val bid = selectedBalloonId
                                        if (isDraggingBalloon && bid != null) {
                                            viewModel.moveMangaBalloon(
                                                bid,
                                                ptWorld.x - lastDragWorldPos.x,
                                                ptWorld.y - lastDragWorldPos.y
                                            )
                                            lastDragWorldPos = ptWorld
                                        }
                                    }
                                }
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                when (toolMode) {
                                    MangaToolMode.INK_BRUSH, MangaToolMode.ERASER -> {
                                        if (isDrawingActive && activeStrokePoints.isNotEmpty()) {
                                            viewModel.commitMangaStroke(buildCurrentDrawingStroke(activeStrokePoints.toList()))
                                        }
                                        isDrawingActive = false
                                        activeStrokePoints.clear()
                                        strokeRenderNonce++
                                    }
                                    MangaToolMode.PANEL_KNIFE -> {
                                        val ks = knifeStart
                                        val ke = knifeEnd
                                        if (ks != null && ke != null && hypot(ke.x - ks.x, ke.y - ks.y) > 8f) {
                                            viewModel.knifeCutMangaPanels(ks.x, ks.y, ke.x, ke.y)
                                        }
                                        knifeStart = null
                                        knifeEnd = null
                                    }
                                    MangaToolMode.BALLOON_EDIT -> {
                                        isDraggingBalloon = false
                                    }
                                }
                            }
                        }
                    }
                    true
                }
        ) {
            canvasWidthPx = size.width
            canvasHeightPx = size.height
            // Observe live stroke nonce so Compose invalidates cleanly on move
            @Suppress("UNUSED_VARIABLE")
            val liveTick = strokeRenderNonce

            val fitScale = min(
                (size.width * 0.88f) / page.widthPx.toFloat().coerceAtLeast(1f),
                (size.height * 0.88f) / page.heightPx.toFloat().coerceAtLeast(1f)
            ).coerceAtLeast(0.05f)
            val totalScale = fitScale * zoom

            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                nc.save()
                nc.translate(size.width * 0.5f + panX, size.height * 0.5f + panY)
                nc.rotate(rotation)
                nc.scale(totalScale, totalScale)
                nc.translate(-page.widthPx * 0.5f, -page.heightPx * 0.5f)

                // Soft page drop shadow
                val shadowPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                    color = 0x55000000
                    style = AndroidPaint.Style.FILL
                }
                val sPad = 14f / totalScale.coerceAtLeast(0.2f)
                nc.drawRect(sPad, sPad, page.widthPx + sPad, page.heightPx + sPad, shadowPaint)

                // Paper Fill
                val paperPaint = AndroidPaint().apply {
                    color = project.paperStyle.paperArgb.toInt()
                    style = AndroidPaint.Style.FILL
                }
                nc.drawRect(0f, 0f, page.widthPx.toFloat(), page.heightPx.toFloat(), paperPaint)

                // Grid Ruler overlay (optional)
                if (uiState.gridRulerSettings.isEnabled) {
                    val step = uiState.gridRulerSettings.cellSizePx.coerceIn(16f, 256f)
                    val gridPaint = AndroidPaint().apply {
                        color = 0x3300D2FF
                        strokeWidth = 1.2f / totalScale.coerceAtLeast(0.15f)
                    }
                    var gx = step
                    while (gx < page.widthPx) {
                        nc.drawLine(gx, 0f, gx, page.heightPx.toFloat(), gridPaint)
                        gx += step
                    }
                    var gy = step
                    while (gy < page.heightPx) {
                        nc.drawLine(0f, gy, page.widthPx.toFloat(), gy, gridPaint)
                        gy += step
                    }
                }

                // Print Guides (Bleed / Trim / Safe)
                if (project.guides.showGuides) {
                    val guidePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                        style = AndroidPaint.Style.STROKE
                        strokeWidth = 2f / totalScale.coerceAtLeast(0.15f)
                    }
                    val bleed = project.guides.bleedMarginPx.toFloat()
                    val trim = project.guides.trimMarginPx.toFloat()
                    val safe = project.guides.safeMarginPx.toFloat()
                    if (bleed > 0f) {
                        guidePaint.color = 0x70FF4081.toInt()
                        nc.drawRect(bleed, bleed, page.widthPx - bleed, page.heightPx - bleed, guidePaint)
                    }
                    if (trim > 0f) {
                        guidePaint.color = 0x9900D2FF.toInt()
                        nc.drawRect(trim, trim, page.widthPx - trim, page.heightPx - trim, guidePaint)
                    }
                    if (safe > 0f) {
                        guidePaint.color = 0x8800E676.toInt()
                        nc.drawRect(safe, safe, page.widthPx - safe, page.heightPx - safe, guidePaint)
                    }
                }

                // Cached Layer Bitmaps + Blend Modes + Active Ephemeral Stroke
                val maxCacheDim = if (HardwareCapabilitiesEngine.currentProfile.isLowRamDevice) 1440f else 2048f
                val maxPageSide = max(page.widthPx, page.heightPx).toFloat().coerceAtLeast(1f)
                val cacheScale = (maxCacheDim / maxPageSide).coerceAtMost(1f)

                for ((revIndex, layer) in page.layers.asReversed().withIndex()) {
                    if (!layer.isVisible) continue
                    val actualLayerIdx = page.layers.lastIndex - revIndex
                    val isActiveLayer = actualLayerIdx == page.activeLayerIndex

                    val layerBmp = getOrRenderCachedMangaLayerBitmap(
                        layer = layer,
                        page = page,
                        project = project,
                        cacheScale = cacheScale
                    )
                    val compPaint = AndroidPaint(AndroidPaint.FILTER_BITMAP_FLAG).apply {
                        alpha = (layer.opacity * 255f).roundToInt().coerceIn(0, 255)
                        xfermode = when (layer.blendEffect) {
                            LayerBlendEffect.MULTIPLY -> PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
                            LayerBlendEffect.SCREEN -> PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                            LayerBlendEffect.ADD -> PorterDuffXfermode(PorterDuff.Mode.ADD)
                            else -> null
                        }
                    }

                    if (layerBmp != null && !layerBmp.isRecycled) {
                        nc.save()
                        nc.scale(1f / cacheScale, 1f / cacheScale)
                        nc.drawBitmap(layerBmp, 0f, 0f, compPaint)
                        nc.restore()
                    }

                    // Draw live ephemeral active stroke directly on top of its target layer
                    if (isActiveLayer && activeStrokePoints.isNotEmpty()) {
                        val previewStroke = buildCurrentDrawingStroke(activeStrokePoints)
                        renderMangaOrKritaStroke(
                            canvas = nc,
                            stroke = previewStroke,
                            project = project,
                            panels = page.panels
                        )
                    }
                }

                // Vector Panel Borders
                for (panel in page.panels) {
                    val path = MangaPanelEngine.buildPanelPath(panel)
                    val pPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                        style = AndroidPaint.Style.STROKE
                        strokeWidth = panel.borderWidth
                        strokeJoin = AndroidPaint.Join.MITER
                        color = panel.borderColor.toInt()
                    }
                    nc.drawPath(path, pPaint)
                }

                // Speech Balloons & Text
                for (balloon in page.balloons) {
                    MangaBalloonEngine.drawBalloon(
                        canvas = nc,
                        balloon = balloon,
                        embeddedFonts = project.embeddedFonts,
                        context = context,
                        isSelected = balloon.id == selectedBalloonId
                    )
                }

                // Knife Cut Preview
                val ks = knifeStart
                val ke = knifeEnd
                if (ks != null && ke != null) {
                    val kPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                        color = 0xFFFF7A00.toInt()
                        strokeWidth = 4f / totalScale.coerceAtLeast(0.15f)
                    }
                    nc.drawLine(ks.x, ks.y, ke.x, ke.y, kPaint)
                }

                nc.restore()
            }
        }

        // 2. Top Minimal Floating HUD (ZERO top rectangular bar — only floating translucent pills!)
        if (!uiState.isZenModeActive) {
            // Top-Left Pill: Back + Pages Carousel Trigger
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(top = 8.dp, start = 10.dp)
                    .shadow(6.dp, RoundedCornerShape(999.dp))
                    .clip(RoundedCornerShape(999.dp))
                    .border(1.dp, borderCol, RoundedCornerShape(999.dp)),
                color = panelColor.copy(alpha = 0.90f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    IconButton(
                        onClick = { viewModel.closeAndSaveMangaProject(context) },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("manga_back_home_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Voltar",
                            tint = textColor,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                showPagesPopover = !showPagesPopover
                                showQuickSizePopover = false
                                showExtraMenu = false
                            }
                            .testTag("manga_pages_pill"),
                        color = if (showPagesPopover) accentColor.copy(alpha = 0.22f) else textColor.copy(alpha = 0.08f)
                    ) {
                        Text(
                            text = "Pág ${project.activePageIndex + 1}/${project.pages.size}",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (showPagesPopover) accentColor else textColor,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // Top-Center Floating Mobile Mode Brush Pill + Coop Strip + Rotation Reset Chip
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 8.dp, start = 106.dp, end = 90.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CollaboratorHorizontalStrip(
                    connectedFriends = uiState.connectedFriends,
                    showHud = uiState.preferences.showCanvasCollaboratorsHud,
                    fallbackPingMs = uiState.currentPingMs,
                    theme = currentTheme
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Exact Mobile Mode Procreate Brush Pill
                    Surface(
                        modifier = Modifier
                            .shadow(6.dp, RoundedCornerShape(999.dp))
                            .clip(RoundedCornerShape(999.dp))
                            .border(
                                1.dp,
                                if (showMobileBrushSheet) accentColor else borderCol,
                                RoundedCornerShape(999.dp)
                            )
                            .clickable {
                                showMobileBrushSheet = !showMobileBrushSheet
                                showPagesPopover = false
                                showQuickSizePopover = false
                                showExtraMenu = false
                            }
                            .testTag("manga_procreate_brush_trigger"),
                        color = panelColor.copy(alpha = 0.92f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            if (useMangaInkEngine) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (project.activeMangaBrush == MangaBrushType.NON_PHOTO_BLUE) Color(0xFF3FA9F5)
                                            else OrangeAccent
                                        )
                                )
                            } else {
                                KritaBrushStrokeWaveformPreview(
                                    preset = uiState.activeBrushPreset,
                                    strokeColor = accentColor,
                                    modifier = Modifier
                                        .width(30.dp)
                                        .height(13.dp)
                                )
                            }
                            val activeLabel = when {
                                toolMode == MangaToolMode.ERASER -> "Borracha"
                                activeShapeTool != null -> activeShapeTool!!.labelPt
                                useMangaInkEngine -> project.activeMangaBrush.labelPt
                                else -> uiState.activeBrushPreset.shortLabel
                            }
                            Text(
                                text = "$activeLabel • ${activeBrushSizePx.roundToInt()}px",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            ThreeWheelsIcon(
                                tint = textColor,
                                accentColor = accentColor,
                                size = 14.dp
                            )
                        }
                    }

                    // Optional subtle Rotation Reset chip
                    if (abs(rotation) > 0.5f) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .border(1.dp, OrangeAccent, RoundedCornerShape(999.dp))
                                .clickable { rotation = 0f },
                            color = panelColor.copy(alpha = 0.92f)
                        ) {
                            Text(
                                text = "${rotation.roundToInt()}° ×",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = OrangeAccent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            // Top-Right Pill: SketchBook Layers + Save .khq
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 8.dp, end = 10.dp)
                    .shadow(6.dp, RoundedCornerShape(999.dp))
                    .clip(RoundedCornerShape(999.dp))
                    .border(1.dp, borderCol, RoundedCornerShape(999.dp)),
                color = panelColor.copy(alpha = 0.90f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    IconButton(
                        onClick = { showLayersSheet = true },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("manga_layers_button")
                    ) {
                        Icon(
                            Icons.Default.Layers,
                            contentDescription = "Camadas",
                            tint = textColor,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    IconButton(
                        onClick = { viewModel.saveMangaProject(context) },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("manga_save_button")
                    ) {
                        Icon(
                            Icons.Default.Save,
                            contentDescription = "Salvar .khq",
                            tint = NeonGreen,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            // Selected Balloon Quick Contextual Action Pill (only when a balloon is selected)
            val selBalloon = page.balloons.firstOrNull { it.id == selectedBalloonId }
            if (selBalloon != null && toolMode == MangaToolMode.BALLOON_EDIT) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 14.dp)
                        .shadow(10.dp, RoundedCornerShape(999.dp))
                        .border(1.dp, OrangeAccent, RoundedCornerShape(999.dp)),
                    shape = RoundedCornerShape(999.dp),
                    color = panelColor.copy(alpha = 0.94f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Arraste para mover balão", fontSize = 10.sp, color = textColor.copy(alpha = 0.85f))
                        IconButton(
                            onClick = {
                                viewModel.deleteMangaBalloon(selBalloon.id)
                                selectedBalloonId = null
                            },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Excluir Balão", tint = NeonPink, modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = { selectedBalloonId = null },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Desmarcar", tint = textColor, modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
        } else {
            // Zen / Focus Mode Exit Pill
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 10.dp, end = 12.dp)
                    .minimumInteractiveComponentSize()
                    .shadow(8.dp, RoundedCornerShape(999.dp))
                    .clip(RoundedCornerShape(999.dp))
                    .border(1.dp, accentColor, RoundedCornerShape(999.dp))
                    .clickable { viewModel.setZenModeActive(false) }
                    .testTag("manga_zen_exit_btn"),
                color = panelColor.copy(alpha = 0.92f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Default.FullscreenExit, contentDescription = "Sair do Foco", tint = accentColor, modifier = Modifier.size(16.dp))
                    Text("Sair do Foco", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = accentColor)
                }
            }
        }

        // 3. Minimal Left Vertical Floating Dock (Mobile-mode ergonomics)
        if (!uiState.isZenModeActive) {
            Surface(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(start = 8.dp, top = 56.dp, bottom = 8.dp)
                    .shadow(10.dp, RoundedCornerShape(16.dp))
                    .border(1.dp, borderCol, RoundedCornerShape(16.dp)),
                shape = RoundedCornerShape(16.dp),
                color = panelColor.copy(alpha = 0.92f)
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 6.dp, horizontal = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Color Swatch
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .border(2.dp, accentColor, CircleShape)
                            .background(Color(uiState.currentColor))
                            .clickable { viewModel.openDialog(EditorDialog.COLOR_PICKER) }
                            .testTag("manga_color_picker_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.25f))
                        )
                    }

                    // Quick Size/Opacity/1-bit Toggle
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (showQuickSizePopover) accentColor.copy(alpha = 0.24f) else bgColor.copy(alpha = 0.55f))
                            .clickable {
                                showQuickSizePopover = !showQuickSizePopover
                                showExtraMenu = false
                                showPagesPopover = false
                            }
                            .testTag("manga_size_popover_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size((activeBrushSizePx / 4.5f).coerceIn(4f, 13f).dp)
                                    .clip(CircleShape)
                                    .background(if (toolMode == MangaToolMode.ERASER) NeonPink else accentColor)
                            )
                            Text(
                                text = "${activeBrushSizePx.roundToInt()}px",
                                fontSize = 7.5.sp,
                                color = if (toolMode == MangaToolMode.ERASER) NeonPink else textColor.copy(alpha = 0.85f)
                            )
                        }
                    }

                    Box(modifier = Modifier.width(22.dp).height(1.dp).background(borderCol))

                    // Ink Brush
                    DockToolIcon(
                        selected = toolMode == MangaToolMode.INK_BRUSH,
                        accentColor = accentColor,
                        bgColor = bgColor,
                        textColor = textColor,
                        tag = "manga_tool_ink",
                        onClick = {
                            activeShapeTool = null
                            toolMode = MangaToolMode.INK_BRUSH
                        }
                    ) { tint ->
                        Icon(Icons.Default.Brush, contentDescription = "Pincel", tint = tint, modifier = Modifier.size(18.dp))
                    }

                    // Eraser
                    DockToolIcon(
                        selected = toolMode == MangaToolMode.ERASER,
                        accentColor = NeonPink,
                        bgColor = bgColor,
                        textColor = textColor,
                        tag = "manga_tool_eraser",
                        onClick = { toolMode = MangaToolMode.ERASER }
                    ) { tint ->
                        EraserVectorIcon(tint = tint, modifier = Modifier.size(18.dp))
                    }

                    // Panel Knife Cut
                    DockToolIcon(
                        selected = toolMode == MangaToolMode.PANEL_KNIFE,
                        accentColor = OrangeAccent,
                        bgColor = bgColor,
                        textColor = textColor,
                        tag = "manga_tool_knife",
                        onClick = { toolMode = MangaToolMode.PANEL_KNIFE }
                    ) { tint ->
                        Icon(Icons.Default.ContentCut, contentDescription = "Cortar Quadro", tint = tint, modifier = Modifier.size(18.dp))
                    }

                    // Panel Templates
                    DockToolIcon(
                        selected = showPanelsSheet,
                        accentColor = accentColor,
                        bgColor = bgColor,
                        textColor = textColor,
                        tag = "manga_tool_panels",
                        onClick = { showPanelsSheet = true }
                    ) { tint ->
                        Icon(Icons.Default.GridView, contentDescription = "Quadros", tint = tint, modifier = Modifier.size(18.dp))
                    }

                    // Speech Balloon
                    DockToolIcon(
                        selected = toolMode == MangaToolMode.BALLOON_EDIT,
                        accentColor = OrangeAccent,
                        bgColor = bgColor,
                        textColor = textColor,
                        tag = "manga_tool_balloon",
                        onClick = {
                            if (toolMode == MangaToolMode.BALLOON_EDIT || page.balloons.isEmpty()) {
                                showBalloonDialog = true
                            }
                            toolMode = MangaToolMode.BALLOON_EDIT
                        }
                    ) { tint ->
                        Icon(Icons.Default.ChatBubbleOutline, contentDescription = "Balão & Texto", tint = tint, modifier = Modifier.size(18.dp))
                    }

                    Box(modifier = Modifier.width(22.dp).height(1.dp).background(borderCol))

                    // Undo / Redo
                    IconButton(
                        onClick = { viewModel.mangaUndo() },
                        enabled = uiState.mangaCanUndo,
                        modifier = Modifier.size(32.dp).testTag("manga_undo_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Undo,
                            contentDescription = "Desfazer",
                            tint = if (uiState.mangaCanUndo) textColor else textColor.copy(alpha = 0.28f),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    IconButton(
                        onClick = { viewModel.mangaRedo() },
                        enabled = uiState.mangaCanRedo,
                        modifier = Modifier.size(32.dp).testTag("manga_redo_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Redo,
                            contentDescription = "Refazer",
                            tint = if (uiState.mangaCanRedo) textColor else textColor.copy(alpha = 0.28f),
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    // Stylus / Palm Rejection Toggle
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (uiState.isStylusOnlyMode) OrangeAccent.copy(alpha = 0.24f) else Color.Transparent)
                            .clickable { viewModel.setStylusOnlyMode(!uiState.isStylusOnlyMode) }
                            .testTag("manga_stylus_toggle"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (uiState.isStylusOnlyMode) Icons.Default.DoNotTouch else Icons.Default.TouchApp,
                            contentDescription = "Rejeição de Palma",
                            tint = if (uiState.isStylusOnlyMode) OrangeAccent else textColor.copy(alpha = 0.7f),
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    // 3 Overlapping Wheels Extra Menu
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (showExtraMenu) accentColor.copy(alpha = 0.26f) else bgColor.copy(alpha = 0.65f))
                            .border(1.dp, if (showExtraMenu) accentColor else borderCol, RoundedCornerShape(10.dp))
                            .clickable {
                                showExtraMenu = !showExtraMenu
                                showQuickSizePopover = false
                                showPagesPopover = false
                            }
                            .testTag("manga_three_wheels_menu_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        ThreeWheelsIcon(tint = textColor, accentColor = accentColor, size = 18.dp)
                    }
                }
            }
        }

        // 4. Floating Popovers & Mobile Brush Sheet / Studio Drawer
        MangaPagesPopover(
            visible = showPagesPopover && !uiState.isZenModeActive,
            project = project,
            theme = currentTheme,
            onSelectPage = { viewModel.selectMangaPage(it) },
            onAddPage = { viewModel.addMangaPage(context) },
            onDuplicatePage = { viewModel.duplicateActiveMangaPage(context) },
            onDeletePage = { viewModel.deleteActiveMangaPage(context) },
            onDismiss = { showPagesPopover = false },
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(top = 52.dp, start = 10.dp)
        )

        MangaQuickSizePopover(
            visible = showQuickSizePopover && !uiState.isZenModeActive,
            isEraser = toolMode == MangaToolMode.ERASER,
            sizePx = activeBrushSizePx,
            opacity = uiState.brushOpacity,
            oneBitInk = project.crispOneBitInk,
            theme = currentTheme,
            onChangeSize = { sz ->
                if (toolMode == MangaToolMode.ERASER) viewModel.setEraserSize(sz)
                else viewModel.setBrushSize(sz)
            },
            onChangeOpacity = { viewModel.setBrushOpacity(it) },
            onToggleOneBit = { viewModel.toggleMangaOneBitInk() },
            onDismiss = { showQuickSizePopover = false },
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 58.dp)
        )

        MangaExtraToolsMenu(
            visible = showExtraMenu && !uiState.isZenModeActive,
            project = project,
            guidesVisible = project.guides.showGuides,
            gridRulerEnabled = uiState.gridRulerSettings.isEnabled,
            isQuickPaletteOpen = uiState.isQuickPaletteOpen,
            theme = currentTheme,
            onOpenBrushStudio = {
                useMangaInkEngine = false
                activeShapeTool = null
                toolMode = MangaToolMode.INK_BRUSH
                viewModel.toggleBrushStudio()
            },
            onToggleGuides = { viewModel.setMangaGuidesVisible(!project.guides.showGuides) },
            onChangeHalftoneLpi = { viewModel.setMangaHalftoneLpi(it) },
            onOpenResizeCanvas = { showResizeDialog = true },
            onToggleGridRuler = { viewModel.toggleGridRuler() },
            onToggleQuickPalette = { viewModel.toggleQuickPalette() },
            onOpenTouchGestures = { showTouchGesturesDialog = true },
            onResetView = { resetMangaViewport() },
            onToggleZenMode = { viewModel.toggleZenMode() },
            onClearPanels = { viewModel.clearMangaPanels() },
            onSaveProject = { viewModel.saveMangaProject(context) },
            onDismiss = { showExtraMenu = false },
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 58.dp)
        )

        // Exact Mobile Mode Procreate Brush Sheet (with Native Krita + .kpp + .bundle + Manga 9 Ink/Tone tab!)
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 52.dp)
        ) {
            ProcreateBrushPickerSheet(
                visible = showMobileBrushSheet && !uiState.isZenModeActive,
                activePreset = uiState.activeBrushPreset,
                brushSize = activeBrushSizePx,
                brushOpacity = uiState.brushOpacity,
                importedBrushes = uiState.importedKritaBrushes,
                theme = currentTheme,
                onSelectPreset = { preset ->
                    useMangaInkEngine = false
                    activeShapeTool = null
                    toolMode = MangaToolMode.INK_BRUSH
                    viewModel.selectBrushPreset(preset)
                },
                onChangeSize = { sz ->
                    if (toolMode == MangaToolMode.ERASER) viewModel.setEraserSize(sz)
                    else viewModel.setBrushSize(sz)
                },
                onChangeOpacity = { viewModel.setBrushOpacity(it) },
                onRequestImportKrita = { kritaBrushPicker.launch(arrayOf("*/*")) },
                onDeleteImportedBrush = { viewModel.deleteImportedKritaBrush(context, it) },
                onDismiss = { showMobileBrushSheet = false },
                onOpenBrushStudio = {
                    useMangaInkEngine = false
                    activeShapeTool = null
                    toolMode = MangaToolMode.INK_BRUSH
                    viewModel.toggleBrushStudio()
                    showMobileBrushSheet = false
                },
                selectedTool = activeShapeTool ?: if (toolMode == MangaToolMode.ERASER) ToolType.ERASER else ToolType.BRUSH,
                onSelectTool = { shape ->
                    activeShapeTool = shape
                    useMangaInkEngine = false
                    toolMode = MangaToolMode.INK_BRUSH
                },
                nativeBrushes = uiState.nativeBrushPresets,
                isMultiplayerActive = uiState.multiplayerRole != MultiplayerRole.NONE,
                onShareActiveBrushLan = { viewModel.forceShareActiveBrush() },
                mangaBrushes = MangaBrushType.entries,
                activeMangaBrush = project.activeMangaBrush,
                isUsingMangaInk = useMangaInkEngine && activeShapeTool == null && toolMode != MangaToolMode.ERASER,
                onSelectMangaBrush = { mBrush ->
                    useMangaInkEngine = true
                    activeShapeTool = null
                    toolMode = MangaToolMode.INK_BRUSH
                    viewModel.selectMangaBrush(mBrush)
                },
                crispOneBitInk = project.crispOneBitInk,
                onToggleCrispOneBitInk = { viewModel.toggleMangaOneBitInk() }
            )
        }

        // Exact Mobile Mode Brush Studio Configurator Drawer
        BrushStudioDrawer(
            visible = uiState.isBrushStudioOpen && !showExtraMenu && !uiState.isZenModeActive,
            activePreset = uiState.activeBrushPreset,
            nativePresets = uiState.nativeBrushPresets,
            importedPresets = uiState.importedKritaBrushes,
            theme = currentTheme,
            onSelectPreset = { preset ->
                useMangaInkEngine = false
                activeShapeTool = null
                toolMode = MangaToolMode.INK_BRUSH
                viewModel.selectBrushPreset(preset)
            },
            onSaveBrushCustomization = { preset, sz, op, params ->
                viewModel.saveBrushCustomization(context, preset, sz, op, params)
            },
            onResetBrushCustomization = { preset ->
                viewModel.resetBrushCustomization(context, preset)
            },
            onRequestImportKrita = { kritaBrushPicker.launch(arrayOf("*/*")) },
            onClose = { viewModel.closeBrushStudio() },
            currentPrimaryColor = uiState.currentColor,
            onChangePrimaryColor = { viewModel.setColor(it) },
            troinhaPresets = uiState.troinhaPresets,
            bobPresets = uiState.bobPresets,
            onSaveTroinhaPreset = { name, sz, op, params, keyCode, ctrl, shift ->
                if (!viewModel.saveTroinhaPreset(context, name, sz, op, params, keyCode, ctrl, shift)) {
                    Toast.makeText(context, "Limite de 10 presets Troinha atingido!", Toast.LENGTH_SHORT).show()
                }
            },
            onDeleteTroinhaPreset = { id -> viewModel.deleteTroinhaPreset(context, id) },
            onSelectTroinhaPreset = { p ->
                useMangaInkEngine = false
                viewModel.selectTroinhaPreset(p)
            },
            onSaveBobPreset = { name, sz, op, params ->
                if (!viewModel.saveBobPreset(context, name, sz, op, params)) {
                    Toast.makeText(context, "Limite de 10 presets Bob atingido!", Toast.LENGTH_SHORT).show()
                }
            },
            onDeleteBobPreset = { id -> viewModel.deleteBobPreset(context, id) },
            onSelectBobPreset = { p ->
                useMangaInkEngine = false
                viewModel.selectBobPreset(p)
            },
            onRandomizeTroinha = { p -> viewModel.randomizeTroinhaMechanics(p) },
            isMultiplayerActive = uiState.multiplayerRole != MultiplayerRole.NONE,
            onShareBrushLan = { viewModel.forceShareActiveBrush() },
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 58.dp)
        )

        if (uiState.isQuickPaletteOpen && !uiState.isZenModeActive) {
            QuickPaletteFloatingWindow(
                swatches = uiState.preferences.colorPalette.swatches,
                currentColor = uiState.currentColor,
                isLocked = uiState.isQuickPaletteLocked,
                panelColor = panelColor,
                accentColor = accentColor,
                textColor = textColor,
                onSelectColor = { viewModel.setColor(it) },
                onOpenFullPaletteTray = { viewModel.openPaletteTray() },
                onToggleLock = { viewModel.toggleQuickPaletteLock() },
                onClose = { viewModel.closeQuickPalette() },
                modifier = Modifier.align(Alignment.TopEnd)
            )
        }
    }

    // 5. Supporting Modals & Dialogs
    QuickCopyPasteGestureMenu(
        visible = uiState.isQuickGestureMenuOpen,
        theme = currentTheme,
        hasActiveSelection = false,
        onDismiss = { viewModel.closeQuickGestureMenu() },
        onCopySelection = {},
        onCutSelection = {},
        onPasteSelection = {},
        onClearLayer = { viewModel.clearActiveMangaLayer() },
        onUndo = { viewModel.mangaUndo() },
        onRedo = { viewModel.mangaRedo() }
    )

    if (uiState.activeDialog == EditorDialog.COLOR_PICKER) {
        ColorPickerDialog(
            initialColor = uiState.currentColor,
            recentColors = uiState.recentColors,
            onColorSelected = { viewModel.setColor(it, recordToRecents = false) },
            onApplyColor = { viewModel.applyColorFromColorWheel(it) },
            onDismiss = {
                viewModel.recordRecentColor(uiState.currentColor)
                viewModel.closeDialog()
            }
        )
    }

    if (uiState.isPaletteTrayOpen) {
        ColorPaletteTrayModal(
            paletteConfig = uiState.preferences.colorPalette,
            currentColor = uiState.currentColor,
            selectedSlotIndex = uiState.selectedPaletteSlotIndex,
            theme = currentTheme,
            onSelectSlot = { viewModel.selectPaletteSlot(it) },
            onSaveToSlot = { viewModel.saveCurrentColorToPaletteSlot(it) },
            onRemoveSlot = { viewModel.removePaletteSlot(it) },
            onRollColorTheoryDice = { viewModel.generateColorTheoryPaletteRow() },
            onChangeGridSize = { cols, rows -> viewModel.setPaletteGridSize(cols, rows) },
            onActivateEyedropper = { viewModel.closePaletteTray() },
            onOpenColorWheel = { viewModel.openColorWheelFromPaletteTray() },
            onDismiss = { viewModel.closePaletteTray() }
        )
    }

    if (showPanelsSheet) {
        MangaPanelsTemplateDialog(
            onApplyTemplate = { kind, gx, gy ->
                viewModel.applyMangaPanelTemplate(kind, gx, gy)
                showPanelsSheet = false
            },
            onDismiss = { showPanelsSheet = false }
        )
    }

    if (showBalloonDialog) {
        MangaBalloonDialog(
            embeddedFonts = project.embeddedFonts,
            onPickFont = { fontPickerLauncher.launch(arrayOf("*/*")) },
            onAddBalloon = { shape, text, direction, fontPath, outlineW ->
                viewModel.addMangaBalloon(
                    SpeechBalloon(
                        centerX = page.widthPx * 0.5f,
                        centerY = page.heightPx * 0.35f,
                        text = text,
                        shape = shape,
                        textDirection = direction,
                        fontAssetPath = fontPath,
                        textOutlineWidth = outlineW
                    )
                )
                showBalloonDialog = false
            },
            onDismiss = { showBalloonDialog = false }
        )
    }

    if (showResizeDialog) {
        MangaResizeCanvasDialog(
            currentPage = page,
            onConfirmResize = { newW, newH, anchor ->
                viewModel.resizeActiveMangaPage(newW, newH, anchor)
                showResizeDialog = false
            },
            onDismiss = { showResizeDialog = false }
        )
    }

    if (showLayersSheet) {
        SketchBookLayersSheet(
            page = page,
            project = project,
            onSelectLayer = { viewModel.selectMangaLayer(it) },
            onAddLayer = { viewModel.addMangaLayer() },
            onToggleVisibility = { viewModel.toggleMangaLayerVisibility(it) },
            onToggleLock = { viewModel.toggleMangaLayerLock(it) },
            onChangeOpacity = { idx, op -> viewModel.setMangaLayerOpacity(idx, op) },
            onChangeBlend = { idx, blend -> viewModel.setMangaLayerBlend(idx, blend) },
            onMoveLayer = { from, to -> viewModel.moveMangaLayer(from, to) },
            onDeleteLayer = { viewModel.deleteMangaLayer(it) },
            onDismiss = { showLayersSheet = false }
        )
    }

    if (showTouchGesturesDialog) {
        TouchGesturesDialog(
            initialGestures = uiState.preferences.touchGestures,
            onSave = { updated ->
                viewModel.updateTouchGestures(updated)
                Toast.makeText(context, "Gestos de toque salvos!", Toast.LENGTH_SHORT).show()
            },
            onResetFactory = {
                val restored = viewModel.resetTouchGesturesToFactory()
                Toast.makeText(context, "Gestos restaurados!", Toast.LENGTH_SHORT).show()
                restored
            },
            onDismiss = { showTouchGesturesDialog = false }
        )
    }
}

@Composable
private fun DockToolIcon(
    selected: Boolean,
    accentColor: Color,
    bgColor: Color,
    textColor: Color,
    tag: String,
    onClick: () -> Unit,
    iconContent: @Composable (Color) -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) accentColor else Color.Transparent)
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        iconContent(if (selected) bgColor else textColor.copy(alpha = 0.9f))
    }
}

private fun getOrRenderCachedMangaLayerBitmap(
    layer: Layer,
    page: MangaPage,
    project: MangaProject,
    cacheScale: Float
): Bitmap? {
    val bmpW = (page.widthPx * cacheScale).roundToInt().coerceIn(64, 2048)
    val bmpH = (page.heightPx * cacheScale).roundToInt().coerceIn(64, 2048)
    val lastId = layer.strokes.lastOrNull()?.id ?: ""
    val key = "${page.id}:${layer.id}:${layer.strokes.size}:$lastId:${bmpW}x${bmpH}:${project.crispOneBitInk}:${project.halftoneLpi}:${page.panels.size}"

    mangaLayerBitmapCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }

    val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(AndroidColor.TRANSPARENT)
    val c = AndroidCanvas(bmp)
    c.scale(cacheScale, cacheScale)
    for (st in layer.strokes) {
        renderMangaOrKritaStroke(c, st, project, page.panels)
    }
    mangaLayerBitmapCache.put(key, bmp)
    return bmp
}

private fun renderMangaOrKritaStroke(
    canvas: AndroidCanvas,
    stroke: DrawingStroke,
    project: MangaProject,
    panels: List<com.example.model.VectorPanelFrame>
) {
    val enclosingPanel = panels.firstOrNull { p ->
        p.clipStrokesInside && stroke.points.firstOrNull()?.let { pt -> p.containsPoint(pt.x, pt.y) } == true
    }
    if (enclosingPanel != null) {
        canvas.save()
        canvas.clipPath(MangaPanelEngine.buildPanelPath(enclosingPanel))
    }
    try {
        val raw = stroke.customBrushParams
        if (raw != null && raw.startsWith("manga:") && stroke.tool != ToolType.ERASER) {
            val brushType = MangaBrushType.fromId(raw.split(':').getOrNull(1))
            val oneBit = raw.contains(":true:") || project.crispOneBitInk
            MangaBrushEngine.renderMangaStroke(
                canvas = canvas,
                points = stroke.points,
                brush = brushType,
                baseColorArgb = stroke.color,
                brushSizePx = stroke.brushSize,
                opacity = stroke.opacity,
                oneBitInk = oneBit,
                halftoneLpi = project.halftoneLpi,
                pageDpi = project.dpi
            )
        } else {
            KodanimaGraphicsEngine.drawStrokeToCanvas(stroke, canvas)
        }
    } finally {
        if (enclosingPanel != null) {
            canvas.restore()
        }
    }
}
