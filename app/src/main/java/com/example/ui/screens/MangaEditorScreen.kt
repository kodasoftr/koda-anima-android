package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Matrix as AndroidMatrix
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.net.Uri
import android.os.SystemClock
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.animation.animateColorAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoNotTouch
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatPaint
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import com.example.engine.BalloonHitTarget
import com.example.engine.HardwareCapabilitiesEngine
import com.example.engine.MangaBalloonEngine
import com.example.engine.MangaLayerCompositor
import com.example.engine.MangaPanelEngine
import com.example.engine.PaperTextureEngine
import com.example.engine.SelectionGeometryHelper
import com.example.model.DrawingStroke
import com.example.model.KomaDrawTool
import com.example.model.MangaBrushType
import com.example.model.MangaLooseText
import com.example.model.MangaPage
import com.example.model.MangaProject
import com.example.model.MultiplayerRole
import com.example.model.SpeechBalloon
import com.example.model.StrokePoint
import com.example.model.ToolType
import com.example.ui.components.BrushStudioDrawer
import com.example.ui.components.BucketConfigPopover
import com.example.ui.components.CollaboratorHorizontalStrip
import com.example.ui.components.ColorPaletteTrayModal
import com.example.ui.components.ColorPickerDialog
import com.example.ui.components.EraserVectorIcon
import com.example.ui.components.KOMA_BORDER_COLORS
import com.example.ui.components.KritaBrushStrokeWaveformPreview
import com.example.ui.components.LassoVectorIcon
import com.example.ui.components.MangaCompactLayersSheet
import com.example.ui.components.MangaExtraToolsMenu
import com.example.ui.components.MangaPagesPopover
import com.example.ui.components.MangaPanelSelectionPill
import com.example.ui.components.MangaPanelsControlDialog
import com.example.ui.components.MangaQuickSizePopover
import com.example.ui.components.MangaResizeCanvasDialog
import com.example.ui.components.MangaSaveAndShareModal
import com.example.ui.components.MangaTextAndFontsDialog
import com.example.ui.components.MultiFingerGestureMath
import com.example.ui.components.PaperBackgroundDialog
import com.example.ui.components.ProcreateBrushPickerSheet
import com.example.ui.components.QuickCopyPasteGestureMenu
import com.example.ui.components.QuickPaletteFloatingWindow
import com.example.ui.components.TextureMeshWarpToolbar
import com.example.ui.components.ThreeWheelsIcon
import com.example.ui.components.TouchGesturesDialog
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonPink
import com.example.ui.theme.OrangeAccent
import com.example.viewmodel.EditorDialog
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
    SELECTION_ARROW,
    INK_BRUSH,
    ERASER,
    BUCKET,
    LASSO,
    EYEDROPPER,
    PANEL_DRAW,
    PANEL_KNIFE,
    BALLOON_EDIT
}

private class MangaViewportSnapshotHolder {
    var bitmap: Bitmap? = null
    var renderKey: String = ""
    var panX: Float = 0f
    var panY: Float = 0f
    var fitScale: Float = 1f
    var zoom: Float = 1f
    var rotation: Float = 0f
    var flipHorizontal: Boolean = false
    var bitmapScale: Float = 1f
    var viewW: Int = 0
    var viewH: Int = 0
    var pageW: Int = 0
    var pageH: Int = 0
}

/**
 * Minimalist "Small UI" Edge-to-Edge Manga / Comic / Webtoon Studio (`.khq`).
 * - Vector/sub-pixel Catmull-Rom + Stabilizer brush rendering (zero pixelization)
 * - Freeform Koma draw (`RECT`, `OVAL`, `POLYGON`, `LASSO`), vertex dragging, padlock, and Symbol-Mask draw-inside mode
 * - Compact Layers with Folders, 26 CSP Blend Modes, KVM (Normal/Mask/Blur), HSL adjustments
 * - Multiple Speech Balloons & Loose SFX Texts with 360° rotation, oval/arch warp, SAF Fontes tab & auto LAN font sync
 * - Save-to-Folder & Share Sheet export (PNG, JPG, PDF, ZIP).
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
    var toolBeforeEyedropper by remember { mutableStateOf(MangaToolMode.INK_BRUSH) }
    var useMangaInkEngine by remember { mutableStateOf(true) }
    var activeShapeTool by remember { mutableStateOf<ToolType?>(null) }
    var activeKomaDrawTool by remember { mutableStateOf(KomaDrawTool.RECT) }
    var defaultKomaBorderWidth by remember { mutableFloatStateOf(5f) }
    var defaultKomaBorderColor by remember { mutableLongStateOf(0xFF101218L) }
    var activeMeshDragIdx by remember { mutableIntStateOf(-1) }
    var lastBucketDragWorldPos by remember { mutableStateOf<Offset?>(null) }
    var lastBucketDragTimeMs by remember { mutableLongStateOf(0L) }
    var eyedropperPreviewColor by remember { mutableStateOf<Long?>(null) }

    var showMobileBrushSheet by remember { mutableStateOf(false) }
    var showQuickSizePopover by remember { mutableStateOf(false) }
    var showPagesPopover by remember { mutableStateOf(false) }
    var showExtraMenu by remember { mutableStateOf(false) }
    var showLayersSheet by remember { mutableStateOf(false) }
    var showPaperBgDialog by remember { mutableStateOf(false) }
    var showResizeDialog by remember { mutableStateOf(false) }
    var showPanelsSheet by remember { mutableStateOf(false) }
    var showTextModal by remember { mutableStateOf(false) }
    var showSaveShareModal by remember { mutableStateOf(false) }
    var showTouchGesturesDialog by remember { mutableStateOf(false) }

    var selectedBalloonId by remember { mutableStateOf<String?>(null) }
    var selectedLooseTextId by remember { mutableStateOf<String?>(null) }
    var editingBalloonSnapshot by remember { mutableStateOf<SpeechBalloon?>(null) }
    var editingLooseTextSnapshot by remember { mutableStateOf<MangaLooseText?>(null) }

    // Camera viewport transform (2-finger pinch/pan/rotate + horizontal flip anytime)
    var panX by remember(page.id) { mutableFloatStateOf(0f) }
    var panY by remember(page.id) { mutableFloatStateOf(0f) }
    var zoom by remember(page.id) { mutableFloatStateOf(1f) }
    var rotation by remember(page.id) { mutableFloatStateOf(0f) }
    var flipHorizontal by remember(page.id) { mutableStateOf(false) }

    var canvasWidthPx by remember { mutableFloatStateOf(1080f) }
    var canvasHeightPx by remember { mutableFloatStateOf(1920f) }
    val viewportSnapshot = remember(page.id) { MangaViewportSnapshotHolder() }

    val activeStrokePoints = remember { mutableStateListOf<StrokePoint>() }
    val livePanelDrawPoints = remember { mutableStateListOf<Pair<Float, Float>>() }
    val liveLassoPoints = remember { mutableStateListOf<StrokePoint>() }
    var isDraggingMangaSelection by remember { mutableStateOf(false) }
    var mangaGradHandleDragMode by remember { mutableIntStateOf(0) } // 0=none, 1=origin, 2=angleScale
    var lastGradDragWorldPos by remember { mutableStateOf(Offset.Zero) }
    var mangaSelOpacityPresetIdx by remember { mutableIntStateOf(0) }
    var strokeRenderNonce by remember { mutableIntStateOf(0) }
    var knifeStart by remember { mutableStateOf<Offset?>(null) }
    var knifeEnd by remember { mutableStateOf<Offset?>(null) }

    // Koma vertex drag & double-tap mask entry tracking
    var draggingVertexPanelId by remember { mutableStateOf<String?>(null) }
    var draggingVertexIndex by remember { mutableIntStateOf(-1) }
    var lastPanelTapTimeMs by remember { mutableLongStateOf(0L) }
    var lastPanelTapId by remember { mutableStateOf<String?>(null) }

    // Balloon / Loose text manipulation handle tracking
    var activeTextHitTarget by remember { mutableStateOf(BalloonHitTarget.NONE) }
    var lastTextTapTimeMs by remember { mutableLongStateOf(0L) }
    var lastTextTapId by remember { mutableStateOf<String?>(null) }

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
    var lastDragWorldPos by remember { mutableStateOf(Offset.Zero) }

    val activeBrushSizePx = if (toolMode == MangaToolMode.ERASER) uiState.eraserSize else uiState.brushSize

    val fontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importMangaFont(context, uri)
        }
    }

    val fontsFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.setMangaFontsFolderUri(context, uri)
        }
    }

    val exportFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.setMangaExportFolderUri(context, uri)
            Toast.makeText(context, "Pasta de exportação configurada!", Toast.LENGTH_SHORT).show()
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

    val bucketTexturePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.setBucketTexturePattern(uri.toString())
            Toast.makeText(context, "Textura do Balde carregada!", Toast.LENGTH_SHORT).show()
        }
    }

    DisposableEffect(project.id) {
        onDispose {
            viewportSnapshot.bitmap = null
            MangaLayerCompositor.clearCache()
        }
    }

    BackHandler {
        when {
            showSaveShareModal -> showSaveShareModal = false
            showTextModal -> showTextModal = false
            showLayersSheet -> showLayersSheet = false
            showPanelsSheet -> showPanelsSheet = false
            showMobileBrushSheet -> showMobileBrushSheet = false
            uiState.isBrushStudioOpen -> viewModel.closeBrushStudio()
            showExtraMenu -> showExtraMenu = false
            showPagesPopover -> showPagesPopover = false
            showQuickSizePopover -> showQuickSizePopover = false
            uiState.mangaActiveMaskedPanelId != null -> viewModel.exitMangaPanelMaskMode()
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
        val rx = sx - (canvasWidthPx * 0.5f + panX)
        val ry = sy - (canvasHeightPx * 0.5f + panY)
        val rad = Math.toRadians((-rotation).toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val ux = rx * cosA - ry * sinA
        val uy = rx * sinA + ry * cosA
        val scaleX = if (flipHorizontal) -totalScale else totalScale
        val wx = (ux / scaleX) + page.widthPx * 0.5f
        val wy = (uy / totalScale) + page.heightPx * 0.5f
        return Offset(wx, wy)
    }

    fun sampleViewportColorAt(sx: Float, sy: Float): Long {
        val paperArgb = project.paperStyle.paperArgb.toInt()
        val snap = viewportSnapshot.bitmap
        val bmpScale = viewportSnapshot.bitmapScale.coerceAtLeast(0.1f)
        if (snap != null && !snap.isRecycled) {
            val bx = (sx * bmpScale).roundToInt()
            val by = (sy * bmpScale).roundToInt()
            if (bx in 0 until snap.width && by in 0 until snap.height) {
                val px = snap.getPixel(bx, by)
                val a = (px ushr 24) and 0xFF
                if (a >= 16) {
                    val af = a / 255f
                    val pr = (paperArgb ushr 16) and 0xFF
                    val pg = (paperArgb ushr 8) and 0xFF
                    val pb = paperArgb and 0xFF
                    val sr = (px ushr 16) and 0xFF
                    val sg = (px ushr 8) and 0xFF
                    val sb = px and 0xFF
                    val outR = (sr + pr * (1f - af)).roundToInt().coerceIn(0, 255)
                    val outG = (sg + pg * (1f - af)).roundToInt().coerceIn(0, 255)
                    val outB = (sb + pb * (1f - af)).roundToInt().coerceIn(0, 255)
                    return (0xFF000000L or (outR.toLong() shl 16) or (outG.toLong() shl 8) or outB.toLong())
                }
            }
        }
        val ptW = screenToPage(sx, sy)
        return if (ptW.x in 0f..page.widthPx.toFloat() && ptW.y in 0f..page.heightPx.toFloat()) {
            project.effectivePaperBackground().primaryColor
        } else {
            currentTheme.bg
        }
    }

    fun isActiveMangaLayerLocked(): Boolean {
        val layer = page.layers.getOrNull(page.activeLayerIndex) ?: return false
        if (layer.isLocked) return true
        val parentId = page.extrasFor(layer.id).parentFolderId
        val parentLocked = parentId?.let { pid -> page.layers.firstOrNull { it.id == pid }?.isLocked } == true
        return parentLocked
    }

    fun resetMangaViewport() {
        panX = 0f
        panY = 0f
        zoom = 1f
        rotation = 0f
        flipHorizontal = false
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
            points = points,
            mangaScreentoneTypeName = project.screentoneType.id,
            mangaScreentoneDensity = project.screentoneDensity,
            mangaScreentoneAngleDeg = project.screentoneAngleDeg,
            mangaScreentoneIntensity = project.screentoneIntensity,
            mangaSpeedLineCount = project.speedLineCount,
            mangaSpeedLineThickness = project.speedLineThicknessPx,
            mangaSpeedLineIntensity = project.speedLineIntensity
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .testTag("manga_editor_screen")
    ) {
        // 1. Edge-to-Edge Fullscreen Manga Canvas
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .testTag("manga_canvas")
                .pointerInteropFilter { motionEvent ->
                    if (motionEvent.actionMasked == MotionEvent.ACTION_SCROLL) {
                        val vScroll = motionEvent.getAxisValue(MotionEvent.AXIS_VSCROLL)
                        if (abs(vScroll) > 0.001f) {
                            val curZoom = zoom.coerceAtLeast(0.05f)
                            val factor = if (vScroll > 0f) 1.15f else (1f / 1.15f)
                            val targetZoom = (curZoom * factor).coerceIn(0.05f, 50.0f)
                            val effZoom = targetZoom / curZoom
                            val vx = motionEvent.x - (canvasWidthPx * 0.5f + panX)
                            val vy = motionEvent.y - (canvasHeightPx * 0.5f + panY)
                            panX += vx * (1f - effZoom)
                            panY += vy * (1f - effZoom)
                            zoom = targetZoom
                        }
                        return@pointerInteropFilter true
                    }
                    val pointerCount = motionEvent.pointerCount
                    val densityScale = density.density.coerceAtLeast(1f)
                    val touchSlopScaled = 8f * densityScale

                    if (pointerCount >= 2) {
                        if (isDrawingActive) {
                            isDrawingActive = false
                            activeStrokePoints.clear()
                            strokeRenderNonce++
                        }
                        livePanelDrawPoints.clear()
                        draggingVertexPanelId = null
                        draggingVertexIndex = -1
                        activeTextHitTarget = BalloonHitTarget.NONE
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

                                        val curZoom = zoom.coerceAtLeast(0.05f)
                                        val targetZoom = (curZoom * rawZoomFactor).coerceIn(0.05f, 50.0f)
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

                    // Single pointer handling
                    if (pointerCount == 1) {
                        if (motionEvent.actionMasked == MotionEvent.ACTION_DOWN) {
                            waitingForFullRelease = false
                            isTransforming = false
                            gestureSessionActive = false
                            gestureMaxPointers = 1
                            didTransformMove = false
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
                                draggingVertexPanelId = null
                                draggingVertexIndex = -1
                                activeTextHitTarget = BalloonHitTarget.NONE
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
                                val sortedPanelsAsc = MangaLayerCompositor.orderedPanels(page.panels)
                                val hitPanelAtDown = sortedPanelsAsc.lastOrNull {
                                    MangaPanelEngine.isPointInsidePanel(it, ptWorld.x, ptWorld.y)
                                }
                                val maskedPanelGuard = uiState.mangaActiveMaskedPanelId?.let { pid ->
                                    sortedPanelsAsc.firstOrNull { it.id == pid }
                                }
                                val curBucketCfg = uiState.bucketConfig
                                if (curBucketCfg.isTextureMeshEditActive && curBucketCfg.meshControlPoints.isNotEmpty()) {
                                    val fitS = min(
                                        (canvasWidthPx * 0.88f) / page.widthPx.toFloat().coerceAtLeast(1f),
                                        (canvasHeightPx * 0.88f) / page.heightPx.toFloat().coerceAtLeast(1f)
                                    ).coerceAtLeast(0.05f)
                                    val meshHitR = (42f / (fitS * zoom).coerceAtLeast(0.05f)).coerceIn(22f, 520f)
                                    val meshHitRSq = meshHitR * meshHitR
                                    var bestIdx = -1
                                    var bestDistSq = Float.MAX_VALUE
                                    curBucketCfg.meshControlPoints.forEachIndexed { idx, pt ->
                                        val px = pt.x * page.widthPx
                                        val py = pt.y * page.heightPx
                                        val dSq = (ptWorld.x - px) * (ptWorld.x - px) + (ptWorld.y - py) * (ptWorld.y - py)
                                        if (dSq <= meshHitRSq && dSq < bestDistSq) {
                                            bestDistSq = dSq
                                            bestIdx = idx
                                        }
                                    }
                                    if (bestIdx >= 0) {
                                        activeMeshDragIdx = bestIdx
                                    }
                                    return@pointerInteropFilter true
                                }
                                val zoomScaledHandleR = (42f / zoom.coerceAtLeast(0.05f)).coerceIn(20f, 420f)
                                fun findKomaVertexAt(onlySelected: Boolean = false): Triple<String, Int, Boolean>? {
                                    val fitS = min(
                                        (canvasWidthPx * 0.88f) / page.widthPx.toFloat().coerceAtLeast(1f),
                                        (canvasHeightPx * 0.88f) / page.heightPx.toFloat().coerceAtLeast(1f)
                                    ).coerceAtLeast(0.05f)
                                    val totalS = (fitS * zoom).coerceAtLeast(0.05f)
                                    val vertexHitR = ((34f * densityScale) / totalS).coerceIn(28f, 640f)
                                    val selId = uiState.mangaSelectedPanelId
                                    if (selId != null) {
                                        val selPanel = sortedPanelsAsc.firstOrNull { it.id == selId }
                                        if (selPanel != null) {
                                            val vIdx = MangaPanelEngine.findVertexHandle(selPanel, ptWorld.x, ptWorld.y, hitRadiusPx = vertexHitR)
                                            if (vIdx >= 0) return Triple(selPanel.id, vIdx, selPanel.isLocked)
                                        }
                                    }
                                    if (onlySelected) return null
                                    for (p in sortedPanelsAsc.asReversed()) {
                                        if (p.id == selId) continue
                                        val vIdx = MangaPanelEngine.findVertexHandle(p, ptWorld.x, ptWorld.y, hitRadiusPx = vertexHitR)
                                        if (vIdx >= 0) return Triple(p.id, vIdx, p.isLocked)
                                    }
                                    return null
                                }
                                when (toolMode) {
                                    MangaToolMode.SELECTION_ARROW -> {
                                        lastDragWorldPos = ptWorld
                                        isDraggingMangaSelection = false
                                        draggingVertexPanelId = null
                                        draggingVertexIndex = -1
                                        mangaGradHandleDragMode = 0
                                        activeTextHitTarget = BalloonHitTarget.NONE

                                        val hitRWorld = (36f / zoom.coerceAtLeast(0.05f)).coerceIn(18f, 420f)
                                        val selectedGradStroke = if (uiState.mangaSelectedStrokeIds.isNotEmpty()) {
                                            page.layers.asSequence()
                                                .flatMap { it.strokes.asSequence() }
                                                .firstOrNull { it.id in uiState.mangaSelectedStrokeIds && it.tool == ToolType.BUCKET && it.bucketFillModeName == "GRADIENT" }
                                        } else null
                                        if (selectedGradStroke != null) {
                                            val gb = SelectionGeometryHelper.withRecomputedBounds(selectedGradStroke)
                                            val gcx = if (gb.minX < Float.MAX_VALUE) (gb.minX + gb.maxX) * 0.5f else page.widthPx * 0.5f
                                            val gcy = if (gb.minY < Float.MAX_VALUE) (gb.minY + gb.maxY) * 0.5f else page.heightPx * 0.5f
                                            val baseR = (if (gb.minX < Float.MAX_VALUE) max(gb.maxX - gb.minX, gb.maxY - gb.minY) * 0.45f else 120f).coerceAtLeast(60f)
                                            val ox = gcx + selectedGradStroke.bucketGradientOffsetX
                                            val oy = gcy + selectedGradStroke.bucketGradientOffsetY
                                            val angRad = Math.toRadians(selectedGradStroke.bucketGradientAngleDeg.toDouble())
                                            val len = baseR * selectedGradStroke.bucketGradientScale.coerceIn(0.15f, 6.0f)
                                            val tx = ox + cos(angRad).toFloat() * len
                                            val ty = oy + sin(angRad).toFloat() * len
                                            if (hypot(ptWorld.x - tx, ptWorld.y - ty) <= hitRWorld) {
                                                mangaGradHandleDragMode = 2
                                                isDraggingMangaSelection = true
                                                return@pointerInteropFilter true
                                            }
                                            if (hypot(ptWorld.x - ox, ptWorld.y - oy) <= hitRWorld) {
                                                mangaGradHandleDragMode = 1
                                                lastGradDragWorldPos = ptWorld
                                                isDraggingMangaSelection = true
                                                return@pointerInteropFilter true
                                            }
                                        }

                                        // Check selected Koma vertex handles first so visible corner points are always grabbable
                                        if (uiState.mangaActiveMaskedPanelId == null) {
                                            val selVertexHit = findKomaVertexAt(onlySelected = true)
                                            if (selVertexHit != null) {
                                                val (vPid, vIdx, isLocked) = selVertexHit
                                                if (isLocked) {
                                                    val pName = sortedPanelsAsc.firstOrNull { it.id == vPid }?.name ?: "Koma"
                                                    Toast.makeText(context, "Quadro \"$pName\" está travado!", Toast.LENGTH_SHORT).show()
                                                    return@pointerInteropFilter true
                                                }
                                                draggingVertexPanelId = vPid
                                                draggingVertexIndex = vIdx
                                                strokeRenderNonce++
                                                return@pointerInteropFilter true
                                            }
                                        }

                                        // Check inside existing lasso selection first to allow dragging multi-selection
                                        val hasLassoDrag = uiState.mangaLassoPoints.size >= 3 &&
                                            SelectionGeometryHelper.isPointInPolygon(ptWorld.x, ptWorld.y, uiState.mangaLassoPoints) &&
                                            (uiState.mangaSelectedStrokeIds.isNotEmpty() || uiState.mangaSelectedBalloonId != null || uiState.mangaSelectedLooseTextId != null)
                                        if (hasLassoDrag) {
                                            isDraggingMangaSelection = true
                                        } else {
                                            var matchedLoose: Pair<MangaLooseText, BalloonHitTarget>? = null
                                            for (lt in page.looseTexts.asReversed()) {
                                                if (maskedPanelGuard != null && !MangaPanelEngine.isPointInsidePanel(maskedPanelGuard, lt.x, lt.y)) continue
                                                val ht = MangaBalloonEngine.hitTestLooseTextHandle(lt, ptWorld.x, ptWorld.y, handleRadius = zoomScaledHandleR)
                                                if (ht != BalloonHitTarget.NONE) {
                                                    matchedLoose = lt to ht
                                                    break
                                                }
                                            }
                                            if (matchedLoose != null) {
                                                val (lt, ht) = matchedLoose
                                                selectedLooseTextId = lt.id
                                                selectedBalloonId = null
                                                viewModel.selectMangaLooseText(lt.id)
                                                activeTextHitTarget = ht
                                                isDraggingMangaSelection = true
                                                val now = SystemClock.uptimeMillis()
                                                if (ht == BalloonHitTarget.BODY && lastTextTapId == lt.id && now - lastTextTapTimeMs <= 340L) {
                                                    editingLooseTextSnapshot = lt
                                                    editingBalloonSnapshot = null
                                                    showTextModal = true
                                                    activeTextHitTarget = BalloonHitTarget.NONE
                                                    isDraggingMangaSelection = false
                                                }
                                                lastTextTapId = lt.id
                                                lastTextTapTimeMs = now
                                            } else {
                                                var matchedBalloon: Pair<SpeechBalloon, BalloonHitTarget>? = null
                                                for (b in page.balloons.asReversed()) {
                                                    if (maskedPanelGuard != null && !MangaPanelEngine.isPointInsidePanel(maskedPanelGuard, b.centerX, b.centerY)) continue
                                                    val ht = MangaBalloonEngine.hitTestBalloonHandle(b, ptWorld.x, ptWorld.y, handleRadius = zoomScaledHandleR)
                                                    if (ht != BalloonHitTarget.NONE) {
                                                        matchedBalloon = b to ht
                                                        break
                                                    }
                                                }
                                                if (matchedBalloon != null) {
                                                    val (b, ht) = matchedBalloon
                                                    selectedBalloonId = b.id
                                                    selectedLooseTextId = null
                                                    viewModel.selectMangaBalloon(b.id)
                                                    activeTextHitTarget = ht
                                                    isDraggingMangaSelection = true
                                                    val now = SystemClock.uptimeMillis()
                                                    if (ht == BalloonHitTarget.BODY && lastTextTapId == b.id && now - lastTextTapTimeMs <= 340L) {
                                                        editingBalloonSnapshot = b
                                                        editingLooseTextSnapshot = null
                                                        showTextModal = true
                                                        activeTextHitTarget = BalloonHitTarget.NONE
                                                        isDraggingMangaSelection = false
                                                    }
                                                    lastTextTapId = b.id
                                                    lastTextTapTimeMs = now
                                                } else {
                                                    val hitStrokeId = viewModel.selectMangaStrokeAt(ptWorld.x, ptWorld.y)
                                                    if (hitStrokeId != null) {
                                                        selectedBalloonId = null
                                                        selectedLooseTextId = null
                                                        isDraggingMangaSelection = true
                                                    } else {
                                                        val anyVertexHit = if (uiState.mangaActiveMaskedPanelId == null) {
                                                            findKomaVertexAt(onlySelected = false)
                                                        } else null
                                                        if (anyVertexHit != null) {
                                                            val (vPid, vIdx, isLocked) = anyVertexHit
                                                            viewModel.selectMangaPanel(vPid)
                                                            if (isLocked) {
                                                                val pName = sortedPanelsAsc.firstOrNull { it.id == vPid }?.name ?: "Koma"
                                                                Toast.makeText(context, "Quadro \"$pName\" está travado!", Toast.LENGTH_SHORT).show()
                                                                return@pointerInteropFilter true
                                                            }
                                                            draggingVertexPanelId = vPid
                                                            draggingVertexIndex = vIdx
                                                            strokeRenderNonce++
                                                            return@pointerInteropFilter true
                                                        }
                                                        val hitPanel = sortedPanelsAsc.lastOrNull { it.containsPoint(ptWorld.x, ptWorld.y) }
                                                        if (hitPanel != null) {
                                                            val now = SystemClock.uptimeMillis()
                                                            if (lastPanelTapId == hitPanel.id && now - lastPanelTapTimeMs <= 340L) {
                                                                if (uiState.mangaActiveMaskedPanelId == hitPanel.id) {
                                                                    viewModel.exitMangaPanelMaskMode()
                                                                } else {
                                                                    viewModel.enterMangaPanelMaskMode(hitPanel.id)
                                                                }
                                                                lastPanelTapId = null
                                                            } else {
                                                                lastPanelTapId = hitPanel.id
                                                                lastPanelTapTimeMs = now
                                                                if (uiState.mangaActiveMaskedPanelId == null) {
                                                                    viewModel.selectMangaPanel(hitPanel.id)
                                                                    isDraggingMangaSelection = true
                                                                }
                                                            }
                                                        } else {
                                                            selectedBalloonId = null
                                                            selectedLooseTextId = null
                                                            viewModel.clearMangaSelection()
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    MangaToolMode.LASSO -> {
                                        if (maskedPanelGuard != null && !MangaPanelEngine.isPointInsidePanel(maskedPanelGuard, ptWorld.x, ptWorld.y)) {
                                            return@pointerInteropFilter true
                                        }
                                        val lockCheckPanel = maskedPanelGuard ?: hitPanelAtDown
                                        if (lockCheckPanel?.isLocked == true) {
                                            Toast.makeText(context, "Quadro \"${lockCheckPanel.name}\" está travado!", Toast.LENGTH_SHORT).show()
                                            return@pointerInteropFilter true
                                        }
                                        liveLassoPoints.clear()
                                        liveLassoPoints.add(StrokePoint(ptWorld.x, ptWorld.y, 1.0f))
                                        strokeRenderNonce++
                                    }
                                    MangaToolMode.INK_BRUSH, MangaToolMode.ERASER -> {
                                        if (isActiveMangaLayerLocked()) {
                                            val lname = page.layers.getOrNull(page.activeLayerIndex)?.name ?: "Atual"
                                            Toast.makeText(context, "Camada \"$lname\" está travada!", Toast.LENGTH_SHORT).show()
                                            return@pointerInteropFilter true
                                        }
                                        val lockCheckPanel = maskedPanelGuard ?: hitPanelAtDown
                                        if (lockCheckPanel?.isLocked == true) {
                                            Toast.makeText(context, "Quadro \"${lockCheckPanel.name}\" está travado!", Toast.LENGTH_SHORT).show()
                                            return@pointerInteropFilter true
                                        }
                                        isDrawingActive = true
                                        activeStrokePoints.clear()
                                        activeStrokePoints.add(StrokePoint(ptWorld.x, ptWorld.y, pressure))
                                        strokeRenderNonce++
                                    }
                                    MangaToolMode.EYEDROPPER -> {
                                        eyedropperPreviewColor = sampleViewportColorAt(motionEvent.x, motionEvent.y)
                                    }
                                    MangaToolMode.BUCKET -> {
                                        if (isActiveMangaLayerLocked()) {
                                            val lname = page.layers.getOrNull(page.activeLayerIndex)?.name ?: "Atual"
                                            Toast.makeText(context, "Camada \"$lname\" está travada!", Toast.LENGTH_SHORT).show()
                                            return@pointerInteropFilter true
                                        }
                                        val lockCheckPanel = maskedPanelGuard ?: hitPanelAtDown
                                        if (lockCheckPanel?.isLocked == true) {
                                            Toast.makeText(context, "Quadro \"${lockCheckPanel.name}\" está travado!", Toast.LENGTH_SHORT).show()
                                            return@pointerInteropFilter true
                                        }
                                        lastBucketDragWorldPos = ptWorld
                                        lastBucketDragTimeMs = SystemClock.uptimeMillis()
                                        viewModel.performMangaBucketFill(
                                            worldX = ptWorld.x,
                                            worldY = ptWorld.y,
                                            colorArgb = uiState.currentColor
                                        )
                                    }
                                    MangaToolMode.PANEL_DRAW -> {
                                        val vertexHit = findKomaVertexAt(onlySelected = false)
                                        if (vertexHit != null) {
                                            val (vPid, vIdx, isLocked) = vertexHit
                                            viewModel.selectMangaPanel(vPid)
                                            if (isLocked) {
                                                val pName = sortedPanelsAsc.firstOrNull { it.id == vPid }?.name ?: "Koma"
                                                Toast.makeText(context, "Quadro \"$pName\" está travado!", Toast.LENGTH_SHORT).show()
                                                return@pointerInteropFilter true
                                            }
                                            draggingVertexPanelId = vPid
                                            draggingVertexIndex = vIdx
                                            livePanelDrawPoints.clear()
                                            strokeRenderNonce++
                                            return@pointerInteropFilter true
                                        }
                                        draggingVertexPanelId = null
                                        draggingVertexIndex = -1
                                        livePanelDrawPoints.clear()
                                        livePanelDrawPoints.add(ptWorld.x to ptWorld.y)
                                        strokeRenderNonce++
                                    }
                                    MangaToolMode.PANEL_KNIFE -> {
                                        val vertexHit = findKomaVertexAt(onlySelected = false)
                                        if (vertexHit != null) {
                                            val (vPid, vIdx, isLocked) = vertexHit
                                            if (isLocked) {
                                                val pName = sortedPanelsAsc.firstOrNull { it.id == vPid }?.name ?: "Koma"
                                                Toast.makeText(context, "Quadro \"$pName\" está travado!", Toast.LENGTH_SHORT).show()
                                                return@pointerInteropFilter true
                                            }
                                            draggingVertexPanelId = vPid
                                            draggingVertexIndex = vIdx
                                            viewModel.selectMangaPanel(vPid)
                                            strokeRenderNonce++
                                        } else {
                                            draggingVertexPanelId = null
                                            draggingVertexIndex = -1
                                            val hitPanel = sortedPanelsAsc.lastOrNull { it.containsPoint(ptWorld.x, ptWorld.y) }
                                            if (hitPanel != null) {
                                                viewModel.selectMangaPanel(hitPanel.id)
                                                val now = SystemClock.uptimeMillis()
                                                if (lastPanelTapId == hitPanel.id && now - lastPanelTapTimeMs <= 340L) {
                                                    viewModel.enterMangaPanelMaskMode(hitPanel.id)
                                                    lastPanelTapId = null
                                                    knifeStart = null
                                                    knifeEnd = null
                                                    return@pointerInteropFilter true
                                                }
                                                lastPanelTapId = hitPanel.id
                                                lastPanelTapTimeMs = now
                                                if (hitPanel.isLocked) {
                                                    Toast.makeText(context, "Quadro \"${hitPanel.name}\" está travado!", Toast.LENGTH_SHORT).show()
                                                    return@pointerInteropFilter true
                                                }
                                            }
                                            knifeStart = ptWorld
                                            knifeEnd = ptWorld
                                        }
                                    }
                                    MangaToolMode.BALLOON_EDIT -> {
                                        var matchedLoose: Pair<MangaLooseText, BalloonHitTarget>? = null
                                        for (lt in page.looseTexts.asReversed()) {
                                            val ht = MangaBalloonEngine.hitTestLooseTextHandle(lt, ptWorld.x, ptWorld.y, handleRadius = zoomScaledHandleR)
                                            if (ht != BalloonHitTarget.NONE) {
                                                matchedLoose = lt to ht
                                                break
                                            }
                                        }
                                        if (matchedLoose != null) {
                                            val (lt, ht) = matchedLoose
                                            selectedLooseTextId = lt.id
                                            selectedBalloonId = null
                                            activeTextHitTarget = ht
                                            lastDragWorldPos = ptWorld
                                            val now = SystemClock.uptimeMillis()
                                            if (ht == BalloonHitTarget.BODY && lastTextTapId == lt.id && now - lastTextTapTimeMs <= 340L) {
                                                editingLooseTextSnapshot = lt
                                                editingBalloonSnapshot = null
                                                showTextModal = true
                                                activeTextHitTarget = BalloonHitTarget.NONE
                                            }
                                            lastTextTapId = lt.id
                                            lastTextTapTimeMs = now
                                        } else {
                                            var matchedBalloon: Pair<SpeechBalloon, BalloonHitTarget>? = null
                                            for (b in page.balloons.asReversed()) {
                                                val ht = MangaBalloonEngine.hitTestBalloonHandle(b, ptWorld.x, ptWorld.y, handleRadius = zoomScaledHandleR)
                                                if (ht != BalloonHitTarget.NONE) {
                                                    matchedBalloon = b to ht
                                                    break
                                                }
                                            }
                                            if (matchedBalloon != null) {
                                                val (b, ht) = matchedBalloon
                                                selectedBalloonId = b.id
                                                selectedLooseTextId = null
                                                activeTextHitTarget = ht
                                                lastDragWorldPos = ptWorld
                                                val now = SystemClock.uptimeMillis()
                                                if (ht == BalloonHitTarget.BODY && lastTextTapId == b.id && now - lastTextTapTimeMs <= 340L) {
                                                    editingBalloonSnapshot = b
                                                    editingLooseTextSnapshot = null
                                                    showTextModal = true
                                                    activeTextHitTarget = BalloonHitTarget.NONE
                                                }
                                                lastTextTapId = b.id
                                                lastTextTapTimeMs = now
                                            } else {
                                                selectedBalloonId = null
                                                selectedLooseTextId = null
                                                activeTextHitTarget = BalloonHitTarget.NONE
                                            }
                                        }
                                    }
                                }
                            }
                            MotionEvent.ACTION_MOVE -> {
                                if (activeMeshDragIdx >= 0 && uiState.bucketConfig.isTextureMeshEditActive) {
                                    val nx = (ptWorld.x / page.widthPx.toFloat().coerceAtLeast(1f)).coerceIn(-0.5f, 1.5f)
                                    val ny = (ptWorld.y / page.heightPx.toFloat().coerceAtLeast(1f)).coerceIn(-0.5f, 1.5f)
                                    viewModel.updateTextureMeshControlPoint(activeMeshDragIdx, nx, ny)
                                    return@pointerInteropFilter true
                                }
                                val activeVPanelId = draggingVertexPanelId
                                val activeVIdx = draggingVertexIndex
                                if (activeVPanelId != null && activeVIdx >= 0) {
                                    val curPanel = page.panels.firstOrNull { it.id == activeVPanelId }
                                    if (curPanel != null && !curPanel.isLocked) {
                                        val moved = MangaPanelEngine.moveVertex(curPanel, activeVIdx, ptWorld.x, ptWorld.y)
                                        viewModel.updateMangaPanel(moved, recordUndo = false)
                                        strokeRenderNonce++
                                    }
                                    return@pointerInteropFilter true
                                }
                                when (toolMode) {
                                    MangaToolMode.SELECTION_ARROW -> {
                                        if (isDraggingMangaSelection) {
                                            if (mangaGradHandleDragMode != 0) {
                                                val gradStroke = page.layers.asSequence()
                                                    .flatMap { it.strokes.asSequence() }
                                                    .firstOrNull { it.id in uiState.mangaSelectedStrokeIds && it.tool == ToolType.BUCKET && it.bucketFillModeName == "GRADIENT" }
                                                if (gradStroke != null) {
                                                    val gb = SelectionGeometryHelper.withRecomputedBounds(gradStroke)
                                                    val gcx = if (gb.minX < Float.MAX_VALUE) (gb.minX + gb.maxX) * 0.5f else page.widthPx * 0.5f
                                                    val gcy = if (gb.minY < Float.MAX_VALUE) (gb.minY + gb.maxY) * 0.5f else page.heightPx * 0.5f
                                                    val baseR = (if (gb.minX < Float.MAX_VALUE) max(gb.maxX - gb.minX, gb.maxY - gb.minY) * 0.45f else 120f).coerceAtLeast(60f)
                                                    if (mangaGradHandleDragMode == 1) {
                                                        val dx = ptWorld.x - lastGradDragWorldPos.x
                                                        val dy = ptWorld.y - lastGradDragWorldPos.y
                                                        viewModel.updateSelectedMangaGradientTransform(
                                                            offsetX = gradStroke.bucketGradientOffsetX + dx,
                                                            offsetY = gradStroke.bucketGradientOffsetY + dy,
                                                            angleDeg = gradStroke.bucketGradientAngleDeg,
                                                            scale = gradStroke.bucketGradientScale
                                                        )
                                                        lastGradDragWorldPos = ptWorld
                                                    } else if (mangaGradHandleDragMode == 2) {
                                                        val ox = gcx + gradStroke.bucketGradientOffsetX
                                                        val oy = gcy + gradStroke.bucketGradientOffsetY
                                                        val angDeg = Math.toDegrees(atan2((ptWorld.y - oy).toDouble(), (ptWorld.x - ox).toDouble())).toFloat()
                                                        val dist = hypot(ptWorld.x - ox, ptWorld.y - oy).coerceAtLeast(12f)
                                                        viewModel.updateSelectedMangaGradientTransform(
                                                            offsetX = gradStroke.bucketGradientOffsetX,
                                                            offsetY = gradStroke.bucketGradientOffsetY,
                                                            angleDeg = angDeg,
                                                            scale = (dist / baseR).coerceIn(0.15f, 6.0f)
                                                        )
                                                    }
                                                }
                                                lastDragWorldPos = ptWorld
                                                return@pointerInteropFilter true
                                            }
                                            val ht = activeTextHitTarget
                                            val bid = selectedBalloonId
                                            val lid = selectedLooseTextId
                                            if (ht != BalloonHitTarget.NONE && ht != BalloonHitTarget.BODY && (bid != null || lid != null)) {
                                                if (bid != null) {
                                                    page.balloons.firstOrNull { it.id == bid && !it.isLocked }?.let { b ->
                                                        when (ht) {
                                                            BalloonHitTarget.TAIL_TIP -> viewModel.updateMangaBalloon(b.copy(tailTipX = ptWorld.x, tailTipY = ptWorld.y), recordUndo = false)
                                                            BalloonHitTarget.ROTATE_HANDLE -> {
                                                                val deg = Math.toDegrees(atan2((ptWorld.y - b.centerY).toDouble(), (ptWorld.x - b.centerX).toDouble())).toFloat() + 90f
                                                                viewModel.updateMangaBalloon(b.copy(rotationDeg = deg), recordUndo = false)
                                                            }
                                                            BalloonHitTarget.RESIZE_CORNER -> {
                                                                val newW = (abs(ptWorld.x - b.centerX) * 2f).coerceIn(80f, 1800f)
                                                                val newH = (abs(ptWorld.y - b.centerY) * 2f).coerceIn(60f, 1800f)
                                                                viewModel.updateMangaBalloon(b.copy(width = newW, height = newH), recordUndo = false)
                                                            }
                                                            else -> Unit
                                                        }
                                                    }
                                                } else if (lid != null) {
                                                    page.looseTexts.firstOrNull { it.id == lid && !it.isLocked }?.let { lt ->
                                                        when (ht) {
                                                            BalloonHitTarget.ROTATE_HANDLE -> {
                                                                val deg = Math.toDegrees(atan2((ptWorld.y - lt.y).toDouble(), (ptWorld.x - lt.x).toDouble())).toFloat() + 90f
                                                                viewModel.updateMangaLooseText(lt.copy(rotationDeg = deg), recordUndo = false)
                                                            }
                                                            BalloonHitTarget.RESIZE_CORNER -> {
                                                                val newW = (abs(ptWorld.x - lt.x) * 2f).coerceIn(80f, 1800f)
                                                                val newH = (abs(ptWorld.y - lt.y) * 2f).coerceIn(50f, 1400f)
                                                                viewModel.updateMangaLooseText(lt.copy(width = newW, height = newH), recordUndo = false)
                                                            }
                                                            else -> Unit
                                                        }
                                                    }
                                                }
                                            } else {
                                                val dx = ptWorld.x - lastDragWorldPos.x
                                                val dy = ptWorld.y - lastDragWorldPos.y
                                                if (abs(dx) > 0.1f || abs(dy) > 0.1f) {
                                                    viewModel.moveSelectedMangaElements(dx, dy)
                                                }
                                            }
                                            lastDragWorldPos = ptWorld
                                        }
                                    }
                                    MangaToolMode.LASSO -> {
                                        if (liveLassoPoints.isNotEmpty()) {
                                            val prev = liveLassoPoints.last()
                                            if (hypot(ptWorld.x - prev.x, ptWorld.y - prev.y) >= 10f) {
                                                liveLassoPoints.add(StrokePoint(ptWorld.x, ptWorld.y, 1.0f))
                                                strokeRenderNonce++
                                            }
                                        }
                                    }
                                    MangaToolMode.INK_BRUSH, MangaToolMode.ERASER -> {
                                        if (isDrawingActive) {
                                            if (activeShapeTool != null && activeStrokePoints.isNotEmpty()) {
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
                                    MangaToolMode.EYEDROPPER -> {
                                        eyedropperPreviewColor = sampleViewportColorAt(motionEvent.x, motionEvent.y)
                                    }
                                    MangaToolMode.BUCKET -> {
                                        val now = SystemClock.uptimeMillis()
                                        val prev = lastBucketDragWorldPos
                                        val movedDist = if (prev != null) hypot(ptWorld.x - prev.x, ptWorld.y - prev.y) else Float.MAX_VALUE
                                        if (movedDist >= 22f && now - lastBucketDragTimeMs >= 95L && !isActiveMangaLayerLocked()) {
                                            lastBucketDragWorldPos = ptWorld
                                            lastBucketDragTimeMs = now
                                            viewModel.performMangaBucketFill(
                                                worldX = ptWorld.x,
                                                worldY = ptWorld.y,
                                                colorArgb = uiState.currentColor
                                            )
                                        }
                                    }
                                    MangaToolMode.PANEL_DRAW -> {
                                        if (livePanelDrawPoints.isNotEmpty()) {
                                            if (activeKomaDrawTool == KomaDrawTool.LASSO) {
                                                val prev = livePanelDrawPoints.last()
                                                if (hypot(ptWorld.x - prev.first, ptWorld.y - prev.second) >= 10f) {
                                                    livePanelDrawPoints.add(ptWorld.x to ptWorld.y)
                                                }
                                            } else {
                                                val first = livePanelDrawPoints.first()
                                                livePanelDrawPoints.clear()
                                                livePanelDrawPoints.add(first)
                                                livePanelDrawPoints.add(ptWorld.x to ptWorld.y)
                                            }
                                            strokeRenderNonce++
                                        }
                                    }
                                    MangaToolMode.PANEL_KNIFE -> {
                                        val vPanelId = draggingVertexPanelId
                                        val vIdx = draggingVertexIndex
                                        if (vPanelId != null && vIdx >= 0) {
                                            val curPanel = page.panels.firstOrNull { it.id == vPanelId }
                                            if (curPanel != null && !curPanel.isLocked) {
                                                val moved = MangaPanelEngine.moveVertex(curPanel, vIdx, ptWorld.x, ptWorld.y)
                                                viewModel.updateMangaPanel(moved, recordUndo = false)
                                            }
                                        } else {
                                            knifeEnd = ptWorld
                                        }
                                    }
                                    MangaToolMode.BALLOON_EDIT -> {
                                        val ht = activeTextHitTarget
                                        if (ht != BalloonHitTarget.NONE) {
                                            val bid = selectedBalloonId
                                            val lid = selectedLooseTextId
                                            if (bid != null) {
                                                val b = page.balloons.firstOrNull { it.id == bid }
                                                if (b != null && !b.isLocked) {
                                                    when (ht) {
                                                        BalloonHitTarget.BODY -> viewModel.moveMangaBalloon(bid, ptWorld.x - lastDragWorldPos.x, ptWorld.y - lastDragWorldPos.y)
                                                        BalloonHitTarget.TAIL_TIP -> viewModel.updateMangaBalloon(b.copy(tailTipX = ptWorld.x, tailTipY = ptWorld.y), recordUndo = false)
                                                        BalloonHitTarget.ROTATE_HANDLE -> {
                                                            val deg = Math.toDegrees(atan2((ptWorld.y - b.centerY).toDouble(), (ptWorld.x - b.centerX).toDouble())).toFloat() + 90f
                                                            viewModel.updateMangaBalloon(b.copy(rotationDeg = deg), recordUndo = false)
                                                        }
                                                        BalloonHitTarget.RESIZE_CORNER -> {
                                                            val newW = (abs(ptWorld.x - b.centerX) * 2f).coerceIn(80f, 1800f)
                                                            val newH = (abs(ptWorld.y - b.centerY) * 2f).coerceIn(60f, 1800f)
                                                            viewModel.updateMangaBalloon(b.copy(width = newW, height = newH), recordUndo = false)
                                                        }
                                                        else -> Unit
                                                    }
                                                }
                                            } else if (lid != null) {
                                                val lt = page.looseTexts.firstOrNull { it.id == lid }
                                                if (lt != null && !lt.isLocked) {
                                                    when (ht) {
                                                        BalloonHitTarget.BODY -> viewModel.moveMangaLooseText(lid, ptWorld.x - lastDragWorldPos.x, ptWorld.y - lastDragWorldPos.y)
                                                        BalloonHitTarget.ROTATE_HANDLE -> {
                                                            val deg = Math.toDegrees(atan2((ptWorld.y - lt.y).toDouble(), (ptWorld.x - lt.x).toDouble())).toFloat() + 90f
                                                            viewModel.updateMangaLooseText(lt.copy(rotationDeg = deg), recordUndo = false)
                                                        }
                                                        BalloonHitTarget.RESIZE_CORNER -> {
                                                            val newW = (abs(ptWorld.x - lt.x) * 2f).coerceIn(80f, 1800f)
                                                            val newH = (abs(ptWorld.y - lt.y) * 2f).coerceIn(50f, 1400f)
                                                            viewModel.updateMangaLooseText(lt.copy(width = newW, height = newH), recordUndo = false)
                                                        }
                                                        else -> Unit
                                                    }
                                                }
                                            }
                                            lastDragWorldPos = ptWorld
                                        }
                                    }
                                }
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                if (activeMeshDragIdx >= 0) {
                                    activeMeshDragIdx = -1
                                    return@pointerInteropFilter true
                                }
                                val endedVPanelId = draggingVertexPanelId
                                if (endedVPanelId != null) {
                                    if (motionEvent.actionMasked == MotionEvent.ACTION_UP) {
                                        page.panels.firstOrNull { it.id == endedVPanelId }?.let {
                                            viewModel.updateMangaPanel(it, recordUndo = true)
                                        }
                                    }
                                    draggingVertexPanelId = null
                                    draggingVertexIndex = -1
                                    strokeRenderNonce++
                                    return@pointerInteropFilter true
                                }
                                when (toolMode) {
                                    MangaToolMode.SELECTION_ARROW -> {
                                        if (activeTextHitTarget != BalloonHitTarget.NONE) {
                                            selectedBalloonId?.let { bid ->
                                                page.balloons.firstOrNull { it.id == bid }?.let {
                                                    viewModel.updateMangaBalloon(it, recordUndo = false)
                                                }
                                            }
                                            selectedLooseTextId?.let { lid ->
                                                page.looseTexts.firstOrNull { it.id == lid }?.let {
                                                    viewModel.updateMangaLooseText(it, recordUndo = false)
                                                }
                                            }
                                        }
                                        isDraggingMangaSelection = false
                                        mangaGradHandleDragMode = 0
                                        activeTextHitTarget = BalloonHitTarget.NONE
                                    }
                                    MangaToolMode.LASSO -> {
                                        if (liveLassoPoints.size >= 3) {
                                            viewModel.setMangaLassoPoints(liveLassoPoints.toList())
                                            viewModel.selectMangaElementsInLasso()
                                        } else {
                                            viewModel.clearMangaSelection()
                                        }
                                        liveLassoPoints.clear()
                                        strokeRenderNonce++
                                    }
                                    MangaToolMode.INK_BRUSH, MangaToolMode.ERASER -> {
                                        if (isDrawingActive && activeStrokePoints.isNotEmpty()) {
                                            viewModel.commitMangaStroke(buildCurrentDrawingStroke(activeStrokePoints.toList()))
                                        }
                                        isDrawingActive = false
                                        activeStrokePoints.clear()
                                        strokeRenderNonce++
                                    }
                                    MangaToolMode.EYEDROPPER -> {
                                        val picked = eyedropperPreviewColor ?: sampleViewportColorAt(motionEvent.x, motionEvent.y)
                                        eyedropperPreviewColor = null
                                        viewModel.completeEyedropperColorPick(picked)
                                        toolMode = if (toolBeforeEyedropper == MangaToolMode.EYEDROPPER) {
                                            MangaToolMode.INK_BRUSH
                                        } else {
                                            toolBeforeEyedropper
                                        }
                                    }
                                    MangaToolMode.BUCKET -> {
                                        lastBucketDragWorldPos = null
                                        lastBucketDragTimeMs = 0L
                                    }
                                    MangaToolMode.PANEL_DRAW -> {
                                        if (livePanelDrawPoints.size >= 2) {
                                            val newPanel = MangaPanelEngine.buildFreeformPanelFromGesture(
                                                drawTool = activeKomaDrawTool,
                                                points = livePanelDrawPoints.toList(),
                                                borderWidth = defaultKomaBorderWidth,
                                                borderColor = defaultKomaBorderColor
                                            )
                                            if (newPanel != null) {
                                                viewModel.addFreeformMangaPanel(newPanel)
                                            }
                                        }
                                        livePanelDrawPoints.clear()
                                        strokeRenderNonce++
                                    }
                                    MangaToolMode.PANEL_KNIFE -> {
                                        val vPanelId = draggingVertexPanelId
                                        if (vPanelId != null) {
                                            page.panels.firstOrNull { it.id == vPanelId }?.let {
                                                viewModel.updateMangaPanel(it, recordUndo = true)
                                            }
                                            draggingVertexPanelId = null
                                            draggingVertexIndex = -1
                                        } else {
                                            val ks = knifeStart
                                            val ke = knifeEnd
                                            if (ks != null && ke != null && hypot(ke.x - ks.x, ke.y - ks.y) > 24f) {
                                                viewModel.knifeCutMangaPanels(ks.x, ks.y, ke.x, ke.y)
                                            }
                                        }
                                        knifeStart = null
                                        knifeEnd = null
                                    }
                                    MangaToolMode.BALLOON_EDIT -> {
                                        if (activeTextHitTarget != BalloonHitTarget.NONE) {
                                            selectedBalloonId?.let { bid ->
                                                page.balloons.firstOrNull { it.id == bid }?.let {
                                                    viewModel.updateMangaBalloon(it, recordUndo = false)
                                                }
                                            }
                                            selectedLooseTextId?.let { lid ->
                                                page.looseTexts.firstOrNull { it.id == lid }?.let {
                                                    viewModel.updateMangaLooseText(it, recordUndo = false)
                                                }
                                            }
                                        }
                                        activeTextHitTarget = BalloonHitTarget.NONE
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
            @Suppress("UNUSED_VARIABLE")
            val liveTick = strokeRenderNonce

            val fitScale = min(
                (size.width * 0.88f) / page.widthPx.toFloat().coerceAtLeast(1f),
                (size.height * 0.88f) / page.heightPx.toFloat().coerceAtLeast(1f)
            ).coerceAtLeast(0.05f)
            val totalScale = fitScale * zoom

            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                // Pass 1: Paper background, grid & print guides in logical page space
                nc.save()
                nc.translate(size.width * 0.5f + panX, size.height * 0.5f + panY)
                nc.rotate(rotation)
                nc.scale(if (flipHorizontal) -totalScale else totalScale, totalScale)
                nc.translate(-page.widthPx * 0.5f, -page.heightPx * 0.5f)

                // Soft page drop shadow
                val shadowPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                    color = 0x55000000
                    style = AndroidPaint.Style.FILL
                }
                val sPad = 14f / totalScale.coerceAtLeast(0.05f)
                nc.drawRect(sPad, sPad, page.widthPx + sPad, page.heightPx + sPad, shadowPaint)

                // Unified Paper / Background Fill (Solid, Transparent Checkerboard, Gradient, Procedural Paper, Image)
                PaperTextureEngine.drawBackgroundSettingsToCanvas(
                    canvas = nc,
                    width = page.widthPx.toFloat(),
                    height = page.heightPx.toFloat(),
                    bg = project.effectivePaperBackground(),
                    drawCheckerboardWhenTransparent = true
                )

                // Grid Ruler overlay
                if (uiState.gridRulerSettings.isEnabled) {
                    val step = uiState.gridRulerSettings.cellSizePx.coerceIn(16f, 256f)
                    val gridPaint = AndroidPaint().apply {
                        color = 0x3300D2FF
                        strokeWidth = 1.2f / totalScale.coerceAtLeast(0.05f)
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
                        strokeWidth = 2f / totalScale.coerceAtLeast(0.05f)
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
                nc.restore()

                // Pass 2: 1:1 Viewport Vector Compositor in Canvas-local space (zero zoom pixelation)
                val hasVisibleStrokes = page.layers.any { it.isVisible && it.strokes.isNotEmpty() }
                if (hasVisibleStrokes || page.panels.isNotEmpty()) {
                    val maxViewportDim = if (HardwareCapabilitiesEngine.currentProfile.isLowRamDevice) 1600f else 2400f
                    val viewWInt = size.width.roundToInt().coerceAtLeast(16)
                    val viewHInt = size.height.roundToInt().coerceAtLeast(16)
                    val maxSide = max(viewWInt, viewHInt).toFloat().coerceAtLeast(1f)
                    val bmpScale = (maxViewportDim / maxSide).coerceAtMost(1f)
                    val bmpW = (viewWInt * bmpScale).roundToInt().coerceAtLeast(16)
                    val bmpH = (viewHInt * bmpScale).roundToInt().coerceAtLeast(16)

                    val snapBmp = viewportSnapshot.bitmap
                    if (isTransforming && snapBmp != null && !snapBmp.isRecycled) {
                        // Fast GPU delta matrix blit during active pinch/pan/rotate (60/120 FPS)
                        val oldMat = MangaLayerCompositor.buildViewportMatrix(
                            pageWidthPx = viewportSnapshot.pageW,
                            pageHeightPx = viewportSnapshot.pageH,
                            viewWidthPx = viewportSnapshot.viewW,
                            viewHeightPx = viewportSnapshot.viewH,
                            panX = viewportSnapshot.panX,
                            panY = viewportSnapshot.panY,
                            totalScale = viewportSnapshot.fitScale * viewportSnapshot.zoom,
                            rotationDeg = viewportSnapshot.rotation,
                            flipHorizontal = viewportSnapshot.flipHorizontal,
                            bitmapScale = viewportSnapshot.bitmapScale
                        )
                        val newMat = MangaLayerCompositor.buildViewportMatrix(
                            pageWidthPx = page.widthPx,
                            pageHeightPx = page.heightPx,
                            viewWidthPx = viewWInt,
                            viewHeightPx = viewHInt,
                            panX = panX,
                            panY = panY,
                            totalScale = totalScale,
                            rotationDeg = rotation,
                            flipHorizontal = flipHorizontal,
                            bitmapScale = 1f
                        )
                        val invOld = AndroidMatrix()
                        if (oldMat.invert(invOld)) {
                            val delta = AndroidMatrix(newMat)
                            delta.preConcat(invOld)
                            nc.drawBitmap(snapBmp, delta, AndroidPaint(AndroidPaint.FILTER_BITMAP_FLAG))
                        }
                    } else {
                        val layersSig = page.layers.joinToString("|") { l ->
                            val ex = page.extrasFor(l.id)
                            val lHash = com.example.engine.KodanimaGraphicsEngine.computeLayerContentHash(l)
                            "${l.id}:${l.isVisible}:${l.opacity}:${l.blendEffect.name}:$lHash:" +
                                "${ex.isFolder}:${ex.parentFolderId.orEmpty()}:${ex.ownerPanelId.orEmpty()}:${ex.blendMode.id}:" +
                                "${ex.kvmMode.id}:${ex.blurRadiusPx}:${ex.hueDeg}:${ex.satDelta}:${ex.lumDelta}"
                        }
                        val panelsSig = page.panels.joinToString(";") { p ->
                            val vx = p.pointsX.joinToString(",") { it.roundToInt().toString() }
                            val vy = p.pointsY.joinToString(",") { it.roundToInt().toString() }
                            "${p.id}:${p.shapeKind.name}:${p.isLocked}:${p.zIndex}:${(p.borderWidth * 10f).roundToInt()}:${p.borderColor}:${p.opaqueBackground}:${p.clipStrokesInside}:$vx|$vy"
                        }
                        val cameraKey = "${viewWInt}x${viewHInt}:${panX.roundToInt()},${panY.roundToInt()}:${(zoom * 1000f).roundToInt()}:${(rotation * 10f).roundToInt()}:$flipHorizontal"
                        val renderKey = "${page.id}:$cameraKey:${project.crispOneBitInk}:${project.halftoneLpi}:${project.stabilizerLevel}:$layersSig:$panelsSig"

                        if (viewportSnapshot.bitmap == null || viewportSnapshot.bitmap?.isRecycled == true || viewportSnapshot.renderKey != renderKey) {
                            val worldToBmp = MangaLayerCompositor.buildViewportMatrix(
                                pageWidthPx = page.widthPx,
                                pageHeightPx = page.heightPx,
                                viewWidthPx = viewWInt,
                                viewHeightPx = viewHInt,
                                panX = panX,
                                panY = panY,
                                totalScale = totalScale,
                                rotationDeg = rotation,
                                flipHorizontal = flipHorizontal,
                                bitmapScale = bmpScale
                            )
                            val composed = MangaLayerCompositor.composeViewportBitmap(
                                page = page,
                                project = project,
                                bmpW = bmpW,
                                bmpH = bmpH,
                                worldToBmpMatrix = worldToBmp,
                                effectiveWorldScale = totalScale * bmpScale,
                                cameraKey = cameraKey
                            )
                            viewportSnapshot.bitmap = composed
                            viewportSnapshot.renderKey = renderKey
                            viewportSnapshot.panX = panX
                            viewportSnapshot.panY = panY
                            viewportSnapshot.fitScale = fitScale
                            viewportSnapshot.zoom = zoom
                            viewportSnapshot.rotation = rotation
                            viewportSnapshot.flipHorizontal = flipHorizontal
                            viewportSnapshot.bitmapScale = bmpScale
                            viewportSnapshot.viewW = viewWInt
                            viewportSnapshot.viewH = viewHInt
                            viewportSnapshot.pageW = page.widthPx
                            viewportSnapshot.pageH = page.heightPx
                        }

                        val readyBmp = viewportSnapshot.bitmap
                        if (readyBmp != null && !readyBmp.isRecycled) {
                            if (abs(bmpScale - 1f) > 0.001f) {
                                nc.save()
                                nc.scale(1f / bmpScale, 1f / bmpScale)
                                nc.drawBitmap(readyBmp, 0f, 0f, null)
                                nc.restore()
                            } else {
                                nc.drawBitmap(readyBmp, 0f, 0f, null)
                            }
                        }
                    }
                } else {
                    viewportSnapshot.bitmap = null
                    viewportSnapshot.renderKey = ""
                }

                // Pass 3: Live active stroke, Koma frames, Speech Balloons, Loose SFX Texts & Knife overlay in page space
                nc.save()
                nc.translate(size.width * 0.5f + panX, size.height * 0.5f + panY)
                nc.rotate(rotation)
                nc.scale(if (flipHorizontal) -totalScale else totalScale, totalScale)
                nc.translate(-page.widthPx * 0.5f, -page.heightPx * 0.5f)


                // Ephemeral active live stroke on top (0 lag 60/120 FPS, clipped identically to committed layers & lasso)
                if (activeStrokePoints.isNotEmpty()) {
                    val rawPreview = buildCurrentDrawingStroke(activeStrokePoints)
                    val activeLasso = uiState.mangaLassoPoints
                    val hasLassoClip = activeLasso.size >= 3 && rawPreview.tool != ToolType.LASSO
                    nc.save()
                    nc.clipRect(0f, 0f, page.widthPx.toFloat(), page.heightPx.toFloat())
                    if (hasLassoClip) {
                        val lassoClipPath = AndroidPath().apply {
                            moveTo(activeLasso.first().x, activeLasso.first().y)
                            for (i in 1 until activeLasso.size) lineTo(activeLasso[i].x, activeLasso[i].y)
                            close()
                        }
                        if (uiState.mangaLassoInverted) {
                            val invPath = AndroidPath().apply {
                                fillType = AndroidPath.FillType.EVEN_ODD
                                addRect(0f, 0f, page.widthPx.toFloat(), page.heightPx.toFloat(), AndroidPath.Direction.CW)
                                addPath(lassoClipPath)
                            }
                            nc.clipPath(invPath)
                        } else {
                            nc.clipPath(lassoClipPath)
                        }
                    }
                    if (rawPreview.tool == ToolType.ERASER) {
                        // Never paint opaque paper color on top of borders/other layers!
                        // Draw a crisp translucent dashed erase-path preview + dual-ring cursor matching CanvasView.
                        val invS = 1f / totalScale.coerceAtLeast(0.05f)
                        val trailPath = AndroidPath().apply {
                            val first = activeStrokePoints.first()
                            moveTo(first.x, first.y)
                            for (i in 1 until activeStrokePoints.size) {
                                lineTo(activeStrokePoints[i].x, activeStrokePoints[i].y)
                            }
                        }
                        val trailFillPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                            style = AndroidPaint.Style.STROKE
                            strokeCap = AndroidPaint.Cap.ROUND
                            strokeJoin = AndroidPaint.Join.ROUND
                            strokeWidth = rawPreview.brushSize.coerceAtLeast(2f)
                            color = 0x55FF6E40
                        }
                        nc.drawPath(trailPath, trailFillPaint)
                        val lastPt = activeStrokePoints.last()
                        val radius = (rawPreview.brushSize * 0.5f).coerceAtLeast(2f)
                        val ringDark = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                            style = AndroidPaint.Style.STROKE
                            strokeWidth = 2.2f * invS
                            color = 0xDD111111.toInt()
                        }
                        val ringLight = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                            style = AndroidPaint.Style.STROKE
                            strokeWidth = 1.2f * invS
                            color = 0xEEFFFFFF.toInt()
                        }
                        nc.drawCircle(lastPt.x, lastPt.y, radius, ringDark)
                        nc.drawCircle(lastPt.x, lastPt.y, radius, ringLight)
                    } else {
                        MangaLayerCompositor.renderStrokeToCanvas(
                            canvas = nc,
                            stroke = rawPreview,
                            project = project,
                            panels = page.panels,
                            forcedPanelId = uiState.mangaActiveMaskedPanelId
                        )
                    }
                    nc.restore()
                }

                // Koma Symbol-Mask soft dim outside active Koma
                val maskedPanel = uiState.mangaActiveMaskedPanelId?.let { pid ->
                    page.panels.firstOrNull { it.id == pid }
                }
                if (maskedPanel != null) {
                    val dimPath = AndroidPath().apply {
                        fillType = AndroidPath.FillType.EVEN_ODD
                        addRect(0f, 0f, page.widthPx.toFloat(), page.heightPx.toFloat(), AndroidPath.Direction.CW)
                        addPath(MangaPanelEngine.buildPanelPath(maskedPanel))
                    }
                    val dimPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                        color = 0x66000000
                        style = AndroidPaint.Style.FILL
                    }
                    nc.drawPath(dimPath, dimPaint)
                }

                // Vector Panel Selection/Mask Highlights & Crisp Outlined Vertex Handles (Z-ordered borders rendered in Pass 2!)
                val invScale = 1f / totalScale.coerceAtLeast(0.05f)
                val sortedPanelsOverlay = MangaLayerCompositor.orderedPanels(page.panels)
                for (panel in sortedPanelsOverlay) {
                    val isSelected = panel.id == uiState.mangaSelectedPanelId
                    val isMasked = panel.id == uiState.mangaActiveMaskedPanelId
                    if (isSelected || isMasked) {
                        val path = MangaPanelEngine.buildPanelPath(panel)
                        val hiPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                            style = AndroidPaint.Style.STROKE
                            strokeWidth = (panel.borderWidth + 4f * invScale).coerceAtLeast(4f * invScale)
                            strokeJoin = AndroidPaint.Join.MITER
                            color = if (isMasked) 0xFF00D2FF.toInt() else if (panel.isLocked) 0xFFFF9800.toInt() else 0xFF00E5FF.toInt()
                            pathEffect = if (isSelected && !isMasked) {
                                android.graphics.DashPathEffect(floatArrayOf(12f * invScale, 6f * invScale), 0f)
                            } else null
                        }
                        nc.drawPath(path, hiPaint)
                    }

                    val showVertexHandles = (
                        (toolMode == MangaToolMode.PANEL_KNIFE || toolMode == MangaToolMode.PANEL_DRAW) &&
                            (isSelected || !panel.isLocked)
                        ) || (toolMode == MangaToolMode.SELECTION_ARROW && isSelected)
                    if (showVertexHandles) {
                        val isDraggingThisPanel = draggingVertexPanelId == panel.id
                        val fillPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                            style = AndroidPaint.Style.FILL
                            color = when {
                                panel.isLocked -> 0xFFFF5252.toInt()
                                isSelected -> 0xFF00D2FF.toInt()
                                else -> 0xEEFF7A00.toInt()
                            }
                        }
                        val activeFillPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                            style = AndroidPaint.Style.FILL
                            color = 0xFFFFD740.toInt()
                        }
                        val ringPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                            style = AndroidPaint.Style.STROKE
                            strokeWidth = 2.6f * invScale
                            color = 0xFFFFFFFF.toInt()
                        }
                        val baseHandleR = if (isSelected) 13f * invScale else 10.5f * invScale
                        val activeHandleR = 16.5f * invScale
                        if (panel.shapeKind == com.example.model.KomaShapeKind.OVAL) {
                            val cxList = listOf(panel.minX, panel.maxX, panel.maxX, panel.minX)
                            val cyList = listOf(panel.minY, panel.minY, panel.maxY, panel.maxY)
                            for (i in 0..3) {
                                val isActive = isDraggingThisPanel && draggingVertexIndex == i
                                val r = if (isActive) activeHandleR else baseHandleR
                                nc.drawCircle(cxList[i], cyList[i], r, if (isActive) activeFillPaint else fillPaint)
                                nc.drawCircle(cxList[i], cyList[i], r, ringPaint)
                            }
                        } else {
                            val n = minOf(panel.pointsX.size, panel.pointsY.size)
                            for (i in 0 until n) {
                                val isActive = isDraggingThisPanel && draggingVertexIndex == i
                                val r = if (isActive) activeHandleR else baseHandleR
                                nc.drawCircle(panel.pointsX[i], panel.pointsY[i], r, if (isActive) activeFillPaint else fillPaint)
                                nc.drawCircle(panel.pointsX[i], panel.pointsY[i], r, ringPaint)
                            }
                        }
                    }
                }

                // Live freeform Koma draw preview (shows actual chosen border thickness!)
                if (toolMode == MangaToolMode.PANEL_DRAW && livePanelDrawPoints.size >= 2) {
                    val previewPanel = MangaPanelEngine.buildFreeformPanelFromGesture(
                        drawTool = activeKomaDrawTool,
                        points = livePanelDrawPoints.toList(),
                        borderWidth = defaultKomaBorderWidth,
                        borderColor = 0xFFFF7A00L
                    )
                    val previewPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                        style = AndroidPaint.Style.STROKE
                        strokeWidth = defaultKomaBorderWidth.coerceIn(1f, 32f)
                        color = 0xFFFF7A00.toInt()
                    }
                    if (previewPanel != null) {
                        nc.drawPath(MangaPanelEngine.buildPanelPath(previewPanel), previewPaint)
                    } else if (activeKomaDrawTool == KomaDrawTool.LASSO) {
                        val p = AndroidPath()
                        p.moveTo(livePanelDrawPoints.first().first, livePanelDrawPoints.first().second)
                        for (pt in livePanelDrawPoints.drop(1)) p.lineTo(pt.first, pt.second)
                        nc.drawPath(p, previewPaint)
                    }
                }

                // Interactive Bucket Texture Mesh Warp Control Grid Overlay
                val meshCfg = uiState.bucketConfig
                if (meshCfg.isTextureMeshEditActive && meshCfg.meshGridDensity >= 2 &&
                    meshCfg.meshControlPoints.size == meshCfg.meshGridDensity * meshCfg.meshGridDensity
                ) {
                    val gridN = meshCfg.meshGridDensity
                    val pts = meshCfg.meshControlPoints
                    val meshLinePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                        style = AndroidPaint.Style.STROKE
                        strokeWidth = 2f * invScale
                        color = 0xCC00E5FF.toInt()
                    }
                    val meshRingPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                        style = AndroidPaint.Style.STROKE
                        strokeWidth = 2.4f * invScale
                        color = 0xFF00D2FF.toInt()
                    }
                    val meshFillPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                        style = AndroidPaint.Style.FILL
                    }
                    for (r in 0 until gridN) {
                        for (c in 0 until gridN) {
                            val p = pts[r * gridN + c]
                            val px = p.x * page.widthPx
                            val py = p.y * page.heightPx
                            if (c + 1 < gridN) {
                                val pr = pts[r * gridN + (c + 1)]
                                nc.drawLine(px, py, pr.x * page.widthPx, pr.y * page.heightPx, meshLinePaint)
                            }
                            if (r + 1 < gridN) {
                                val pd = pts[(r + 1) * gridN + c]
                                nc.drawLine(px, py, pd.x * page.widthPx, pd.y * page.heightPx, meshLinePaint)
                            }
                        }
                    }
                    pts.forEachIndexed { idx, p ->
                        val px = p.x * page.widthPx
                        val py = p.y * page.heightPx
                        val isDragged = idx == activeMeshDragIdx
                        meshFillPaint.color = if (isDragged) 0xFF00E5FF.toInt() else 0xFFFFFFFF.toInt()
                        val mr = (if (isDragged) 13f else 10f) * invScale
                        nc.drawCircle(px, py, mr, meshFillPaint)
                        nc.drawCircle(px, py, mr, meshRingPaint)
                    }
                }

                // Speech Balloons
                for (balloon in page.balloons) {
                    MangaBalloonEngine.drawBalloon(
                        canvas = nc,
                        balloon = balloon,
                        embeddedFonts = project.embeddedFonts,
                        context = context,
                        isSelected = (balloon.id == selectedBalloonId || balloon.id == uiState.mangaSelectedBalloonId) &&
                            (toolMode == MangaToolMode.BALLOON_EDIT || toolMode == MangaToolMode.SELECTION_ARROW)
                    )
                }

                // Independent Loose SFX Texts
                for (lt in page.looseTexts) {
                    MangaBalloonEngine.drawLooseText(
                        canvas = nc,
                        item = lt,
                        embeddedFonts = project.embeddedFonts,
                        context = context,
                        isSelected = (lt.id == selectedLooseTextId || lt.id == uiState.mangaSelectedLooseTextId) &&
                            (toolMode == MangaToolMode.BALLOON_EDIT || toolMode == MangaToolMode.SELECTION_ARROW)
                    )
                }

                // Selected strokes bounding box + Interactive Gradient Handles
                if (uiState.mangaSelectedStrokeIds.isNotEmpty() &&
                    (toolMode == MangaToolMode.SELECTION_ARROW || toolMode == MangaToolMode.LASSO)
                ) {
                    var sMinX = Float.MAX_VALUE; var sMinY = Float.MAX_VALUE
                    var sMaxX = -Float.MAX_VALUE; var sMaxY = -Float.MAX_VALUE
                    var selGradStroke: DrawingStroke? = null
                    for (layer in page.layers) {
                        for (st in layer.strokes) {
                            if (st.id !in uiState.mangaSelectedStrokeIds) continue
                            val sb = SelectionGeometryHelper.withRecomputedBounds(st)
                            if (sb.minX < sMinX) sMinX = sb.minX
                            if (sb.minY < sMinY) sMinY = sb.minY
                            if (sb.maxX > sMaxX) sMaxX = sb.maxX
                            if (sb.maxY > sMaxY) sMaxY = sb.maxY
                            if (selGradStroke == null && st.tool == ToolType.BUCKET && st.bucketFillModeName == "GRADIENT") {
                                selGradStroke = sb
                            }
                        }
                    }
                    if (sMinX <= sMaxX) {
                        val selBoxPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                            style = AndroidPaint.Style.STROKE
                            strokeWidth = 2.4f * invScale
                            color = 0xFF00D2FF.toInt()
                            pathEffect = android.graphics.DashPathEffect(floatArrayOf(10f * invScale, 6f * invScale), 0f)
                        }
                        nc.drawRect(sMinX - 4f, sMinY - 4f, sMaxX + 4f, sMaxY + 4f, selBoxPaint)
                    }
                    if (selGradStroke != null) {
                        val gcx = if (selGradStroke.minX < Float.MAX_VALUE) (selGradStroke.minX + selGradStroke.maxX) * 0.5f else page.widthPx * 0.5f
                        val gcy = if (selGradStroke.minY < Float.MAX_VALUE) (selGradStroke.minY + selGradStroke.maxY) * 0.5f else page.heightPx * 0.5f
                        val baseR = (if (selGradStroke.minX < Float.MAX_VALUE) max(selGradStroke.maxX - selGradStroke.minX, selGradStroke.maxY - selGradStroke.minY) * 0.45f else 120f).coerceAtLeast(60f)
                        val ox = gcx + selGradStroke.bucketGradientOffsetX
                        val oy = gcy + selGradStroke.bucketGradientOffsetY
                        val angRad = Math.toRadians(selGradStroke.bucketGradientAngleDeg.toDouble())
                        val len = baseR * selGradStroke.bucketGradientScale.coerceIn(0.15f, 6.0f)
                        val tx = ox + cos(angRad).toFloat() * len
                        val ty = oy + sin(angRad).toFloat() * len
                        val gLinePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                            style = AndroidPaint.Style.STROKE
                            strokeWidth = 2.6f * invScale
                            color = 0xFFFFD740.toInt()
                            pathEffect = android.graphics.DashPathEffect(floatArrayOf(10f * invScale, 6f * invScale), 0f)
                        }
                        nc.drawLine(ox, oy, tx, ty, gLinePaint)
                        val gOriginPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                            style = AndroidPaint.Style.FILL
                            color = 0xFF00D2FF.toInt()
                        }
                        val gTipPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                            style = AndroidPaint.Style.FILL
                            color = 0xFFFFD740.toInt()
                        }
                        nc.drawCircle(ox, oy, 11f * invScale, gOriginPaint)
                        nc.drawCircle(tx, ty, 11f * invScale, gTipPaint)
                    }
                }

                // Lasso Marquee Overlay (live or committed)
                val lassoDrawPts = if (liveLassoPoints.size >= 2) liveLassoPoints else uiState.mangaLassoPoints
                if (lassoDrawPts.size >= 2) {
                    val lassoPath = AndroidPath().apply {
                        moveTo(lassoDrawPts.first().x, lassoDrawPts.first().y)
                        for (pt in lassoDrawPts.drop(1)) lineTo(pt.x, pt.y)
                        if (liveLassoPoints.isEmpty()) close()
                    }
                    val lassoPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                        style = AndroidPaint.Style.STROKE
                        strokeWidth = 3f * invScale
                        color = if (liveLassoPoints.isEmpty() && uiState.mangaLassoInverted) {
                            0xFFFF6E40.toInt()
                        } else {
                            0xFF00D2FF.toInt()
                        }
                        pathEffect = android.graphics.DashPathEffect(floatArrayOf(12f * invScale, 8f * invScale), 0f)
                    }
                    nc.drawPath(lassoPath, lassoPaint)
                }

                // Knife Cut Preview
                val ks = knifeStart
                val ke = knifeEnd
                if (ks != null && ke != null) {
                    val kPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                        color = 0xFFFF7A00.toInt()
                        strokeWidth = 4f * invScale
                    }
                    nc.drawLine(ks.x, ks.y, ke.x, ke.y, kPaint)
                }

                nc.restore()
            }
        }

        // 2. Top Minimal Floating HUD (ZERO rectangular bar — sleek floating micro-pills)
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

            // Top-Center Floating Mobile Brush Pill + Coop Strip + Symbol Mask Breadcrumb + Rotation Reset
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
                                    modifier = Modifier.width(30.dp).height(13.dp)
                                )
                            }
                            val activeLabel = when {
                                toolMode == MangaToolMode.SELECTION_ARROW -> "Seta de Seleção"
                                toolMode == MangaToolMode.LASSO -> "Laço"
                                toolMode == MangaToolMode.ERASER -> "Borracha"
                                toolMode == MangaToolMode.BUCKET -> "Balde"
                                toolMode == MangaToolMode.EYEDROPPER -> "Conta-gotas"
                                toolMode == MangaToolMode.PANEL_DRAW -> "Koma: ${activeKomaDrawTool.labelPt}"
                                toolMode == MangaToolMode.PANEL_KNIFE -> "Cortar Koma"
                                toolMode == MangaToolMode.BALLOON_EDIT -> "Balão & SFX"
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
                            ThreeWheelsIcon(tint = textColor, accentColor = accentColor, size = 14.dp)
                        }
                    }

                    val hasViewTransform = abs(rotation) > 0.5f ||
                        abs(zoom - 1f) > 0.05f ||
                        flipHorizontal ||
                        abs(panX) > 35f ||
                        abs(panY) > 35f
                    if (hasViewTransform) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .border(1.dp, OrangeAccent, RoundedCornerShape(999.dp))
                                .clickable { resetMangaViewport() }
                                .testTag("manga_reset_view_pill"),
                            color = panelColor.copy(alpha = 0.92f)
                        ) {
                            val pct = (zoom * 100f).roundToInt()
                            val rotPart = if (abs(rotation) > 0.5f) " • ${rotation.roundToInt()}°" else ""
                            val flipPart = if (flipHorizontal) " • Esp." else ""
                            Text(
                                text = "$pct%$rotPart$flipPart ↺",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = OrangeAccent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                // Contextual Micro-Ribbon for active Koma / Bucket / Eyedropper / Balloon mode
                when (toolMode) {
                    MangaToolMode.PANEL_DRAW, MangaToolMode.PANEL_KNIFE -> {
                        Surface(
                            modifier = Modifier
                                .shadow(6.dp, RoundedCornerShape(18.dp))
                                .border(1.dp, borderCol, RoundedCornerShape(18.dp)),
                            shape = RoundedCornerShape(18.dp),
                            color = panelColor.copy(alpha = 0.94f)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (toolMode == MangaToolMode.PANEL_DRAW) {
                                        KomaDrawTool.entries.forEach { kd ->
                                            val isSel = activeKomaDrawTool == kd
                                            Surface(
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .clickable { activeKomaDrawTool = kd },
                                                color = if (isSel) OrangeAccent else Color.Transparent
                                            ) {
                                                Text(
                                                    text = kd.labelPt,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isSel) Color.Black else textColor.copy(alpha = 0.85f),
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                                )
                                            }
                                        }
                                    } else {
                                        Text(
                                            text = "Arraste vértices ou corte",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = OrangeAccent,
                                            modifier = Modifier.padding(horizontal = 6.dp)
                                        )
                                    }
                                    Surface(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable { showPanelsSheet = true }
                                            .testTag("manga_ribbon_open_panels_dialog"),
                                        color = accentColor.copy(alpha = 0.18f),
                                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f))
                                    ) {
                                        Text(
                                            text = "Quadros",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = accentColor,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Janela ${defaultKomaBorderWidth.roundToInt()}px",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = textColor
                                    )
                                    Slider(
                                        value = defaultKomaBorderWidth.coerceIn(1f, 32f),
                                        onValueChange = { defaultKomaBorderWidth = it },
                                        valueRange = 1f..32f,
                                        colors = SliderDefaults.colors(thumbColor = OrangeAccent, activeTrackColor = OrangeAccent),
                                        modifier = Modifier
                                            .width(96.dp)
                                            .height(24.dp)
                                            .testTag("manga_ribbon_border_slider")
                                    )
                                    listOf(2f, 5f, 10f, 16f).forEach { px ->
                                        val isSel = abs(defaultKomaBorderWidth - px) < 0.8f
                                        Surface(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { defaultKomaBorderWidth = px },
                                            color = if (isSel) OrangeAccent.copy(alpha = 0.28f) else textColor.copy(alpha = 0.08f)
                                        ) {
                                            Text(
                                                text = "${px.toInt()}",
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSel) OrangeAccent else textColor,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    if (page.panels.isNotEmpty()) {
                                        Surface(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable {
                                                    viewModel.applyBorderStyleToAllMangaPanels(defaultKomaBorderWidth, defaultKomaBorderColor)
                                                    Toast.makeText(context, "Grossura aplicada a todos os quadros!", Toast.LENGTH_SHORT).show()
                                                }
                                                .testTag("manga_ribbon_apply_all_borders"),
                                            color = OrangeAccent.copy(alpha = 0.16f),
                                            border = BorderStroke(1.dp, OrangeAccent.copy(alpha = 0.55f))
                                        ) {
                                            Text(
                                                text = "Todos",
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = OrangeAccent,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    MangaToolMode.BUCKET -> {
                        val bCfg = uiState.bucketConfig
                        Surface(
                            modifier = Modifier
                                .shadow(6.dp, RoundedCornerShape(999.dp))
                                .border(1.dp, borderCol, RoundedCornerShape(999.dp)),
                            shape = RoundedCornerShape(999.dp),
                            color = panelColor.copy(alpha = 0.94f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Tol ${bCfg.tolerance} • Exp ${bCfg.expandPixels}px • Fresta ${bCfg.closeGapsPixels}px",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = textColor
                                )
                                Surface(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable { viewModel.toggleBucketConfig() }
                                        .testTag("manga_bucket_config_btn"),
                                    color = if (uiState.showBucketConfig) accentColor else accentColor.copy(alpha = 0.18f),
                                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.7f))
                                ) {
                                    Text(
                                        text = if (uiState.showBucketConfig) "Fechar Config" else "Config Balde",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (uiState.showBucketConfig) bgColor else accentColor,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                    MangaToolMode.EYEDROPPER -> {
                        val previewCol = eyedropperPreviewColor ?: uiState.currentColor
                        Surface(
                            modifier = Modifier
                                .shadow(6.dp, RoundedCornerShape(999.dp))
                                .border(1.dp, accentColor, RoundedCornerShape(999.dp)),
                            shape = RoundedCornerShape(999.dp),
                            color = panelColor.copy(alpha = 0.94f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(13.dp)
                                        .clip(CircleShape)
                                        .background(Color(previewCol))
                                        .border(1.dp, textColor, CircleShape)
                                )
                                Text(
                                    text = "Arraste na página para capturar cor",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = accentColor
                                )
                            }
                        }
                    }
                    MangaToolMode.BALLOON_EDIT -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                modifier = Modifier
                                    .shadow(6.dp, RoundedCornerShape(999.dp))
                                    .clip(RoundedCornerShape(999.dp))
                                    .border(1.dp, accentColor.copy(alpha = 0.75f), RoundedCornerShape(999.dp))
                                    .clickable {
                                        val created = viewModel.createMangaFreeLooseTextQuick(
                                            worldX = page.widthPx * 0.5f,
                                            worldY = page.heightPx * 0.35f
                                        )
                                        selectedLooseTextId = created.id
                                        selectedBalloonId = null
                                    }
                                    .testTag("manga_quick_add_free_text_chip"),
                                color = panelColor.copy(alpha = 0.93f)
                            ) {
                                Text(
                                    text = "+ Texto Livre",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = accentColor,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Surface(
                                modifier = Modifier
                                    .shadow(6.dp, RoundedCornerShape(999.dp))
                                    .clip(RoundedCornerShape(999.dp))
                                    .border(1.dp, OrangeAccent.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                                    .clickable {
                                        editingBalloonSnapshot = null
                                        editingLooseTextSnapshot = null
                                        showTextModal = true
                                    }
                                    .testTag("manga_quick_add_balloon_chip"),
                                color = panelColor.copy(alpha = 0.93f)
                            ) {
                                Text(
                                    text = "+ Balão / Texto",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OrangeAccent,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    else -> Unit
                }

                // Koma Symbol-Mask Breadcrumb Pill
                val maskedPanelObj = uiState.mangaActiveMaskedPanelId?.let { pid ->
                    page.panels.firstOrNull { it.id == pid }
                }
                if (maskedPanelObj != null) {
                    Surface(
                        modifier = Modifier
                            .shadow(6.dp, RoundedCornerShape(999.dp))
                            .clip(RoundedCornerShape(999.dp))
                            .border(1.dp, accentColor, RoundedCornerShape(999.dp))
                            .clickable { viewModel.exitMangaPanelMaskMode() }
                            .testTag("manga_koma_mask_exit_pill"),
                        color = panelColor.copy(alpha = 0.94f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Editando Koma: ${maskedPanelObj.name}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = accentColor
                            )
                            Text(
                                text = "• Sair",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = OrangeAccent
                            )
                        }
                    }
                }
            }

            // Top-Right Pill: Compact Layers + Save & Share Modal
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
                        modifier = Modifier.size(34.dp).testTag("manga_layers_button")
                    ) {
                        Icon(Icons.Default.Layers, contentDescription = "Camadas", tint = textColor, modifier = Modifier.size(17.dp))
                    }
                    IconButton(
                        onClick = { showSaveShareModal = true },
                        modifier = Modifier.size(34.dp).testTag("manga_save_button")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = "Salvar & Exportar", tint = NeonGreen, modifier = Modifier.size(17.dp))
                    }
                }
            }

            // Selected Lasso / Selection Arrow Contextual Pill
            val hasStrokeOrTextSelection = uiState.mangaSelectedStrokeIds.isNotEmpty() ||
                uiState.mangaSelectedBalloonId != null ||
                uiState.mangaSelectedLooseTextId != null ||
                uiState.mangaLassoPoints.size >= 3
            val selectedPanelObj = page.panels.firstOrNull { it.id == uiState.mangaSelectedPanelId }
            if (selectedPanelObj != null && !hasStrokeOrTextSelection &&
                (toolMode == MangaToolMode.SELECTION_ARROW || toolMode == MangaToolMode.PANEL_KNIFE || toolMode == MangaToolMode.PANEL_DRAW)
            ) {
                MangaPanelSelectionPill(
                    panel = selectedPanelObj,
                    panelColor = panelColor,
                    accentColor = accentColor,
                    textColor = textColor,
                    borderColors = KOMA_BORDER_COLORS,
                    onChangeBorderWidth = { bw ->
                        defaultKomaBorderWidth = bw
                        viewModel.updateMangaPanel(selectedPanelObj.copy(borderWidth = bw), recordUndo = false)
                    },
                    onChangeBorderColor = { col ->
                        defaultKomaBorderColor = col
                        viewModel.updateMangaPanel(selectedPanelObj.copy(borderColor = col))
                    },
                    onApplyBorderToAll = {
                        viewModel.applyBorderStyleToAllMangaPanels(selectedPanelObj.borderWidth, selectedPanelObj.borderColor)
                        Toast.makeText(context, "Estilo aplicado a todos os quadros!", Toast.LENGTH_SHORT).show()
                    },
                    onToggleOpaque = { viewModel.toggleMangaPanelOpaqueBackground(selectedPanelObj.id) },
                    onBringToFront = { viewModel.bringMangaPanelToFront(selectedPanelObj.id) },
                    onBringForward = { viewModel.bringMangaPanelForward(selectedPanelObj.id) },
                    onSendBackward = { viewModel.sendMangaPanelBackward(selectedPanelObj.id) },
                    onSendToBack = { viewModel.sendMangaPanelToBack(selectedPanelObj.id) },
                    onToggleLock = { viewModel.updateMangaPanel(selectedPanelObj.copy(isLocked = !selectedPanelObj.isLocked)) },
                    onEnterEditInside = {
                        viewModel.enterMangaPanelMaskMode(selectedPanelObj.id)
                        toolMode = MangaToolMode.INK_BRUSH
                    },
                    onClearContent = { viewModel.clearMangaPanelContent(selectedPanelObj.id) },
                    onDeleteFullPanel = { viewModel.deleteMangaPanelFull(selectedPanelObj.id) },
                    onDismiss = { viewModel.clearMangaSelection() },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
            if (hasStrokeOrTextSelection && (toolMode == MangaToolMode.LASSO || toolMode == MangaToolMode.SELECTION_ARROW)) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 14.dp, start = 12.dp, end = 12.dp)
                        .shadow(10.dp, RoundedCornerShape(999.dp))
                        .border(1.dp, accentColor, RoundedCornerShape(999.dp))
                        .testTag("manga_selection_action_pill"),
                    shape = RoundedCornerShape(999.dp),
                    color = panelColor.copy(alpha = 0.94f)
                ) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = { toolMode = MangaToolMode.SELECTION_ARROW },
                            modifier = Modifier.size(32.dp).testTag("manga_selection_move_btn")
                        ) {
                            Icon(Icons.Default.OpenWith, contentDescription = "Mover Seleção", tint = accentColor, modifier = Modifier.size(16.dp))
                        }
                        if (uiState.mangaSelectedStrokeIds.isNotEmpty()) {
                            IconButton(
                                onClick = { viewModel.transformSelectedMangaStrokes(rotationDegDelta = -15f) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Default.RotateLeft, contentDescription = "Girar -15°", tint = textColor, modifier = Modifier.size(16.dp))
                            }
                            IconButton(
                                onClick = { viewModel.transformSelectedMangaStrokes(rotationDegDelta = 15f) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Default.RotateRight, contentDescription = "Girar +15°", tint = textColor, modifier = Modifier.size(16.dp))
                            }
                            IconButton(
                                onClick = { viewModel.transformSelectedMangaStrokes(scaleFactor = 0.88f) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Default.ZoomOut, contentDescription = "Reduzir", tint = textColor, modifier = Modifier.size(16.dp))
                            }
                            IconButton(
                                onClick = { viewModel.transformSelectedMangaStrokes(scaleFactor = 1.14f) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Default.ZoomIn, contentDescription = "Ampliar", tint = textColor, modifier = Modifier.size(16.dp))
                            }
                            Text(
                                text = "Incl-",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = textColor,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { viewModel.transformSelectedMangaStrokes(skewXDelta = -0.12f) }
                                    .padding(horizontal = 5.dp, vertical = 5.dp)
                            )
                            Text(
                                text = "Incl+",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = textColor,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { viewModel.transformSelectedMangaStrokes(skewXDelta = 0.12f) }
                                    .padding(horizontal = 5.dp, vertical = 5.dp)
                            )
                            val opacityStops = listOf(1.0f, 0.70f, 0.40f)
                            Text(
                                text = "Opac",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = accentColor,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        mangaSelOpacityPresetIdx = (mangaSelOpacityPresetIdx + 1) % opacityStops.size
                                        viewModel.transformSelectedMangaStrokes(opacityOverride = opacityStops[mangaSelOpacityPresetIdx])
                                    }
                                    .padding(horizontal = 5.dp, vertical = 5.dp)
                            )
                        }
                        IconButton(
                            onClick = { viewModel.bringSelectedMangaForward() },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Trazer para Frente", tint = textColor, modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = { viewModel.sendSelectedMangaBackward() },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Enviar para Trás", tint = textColor, modifier = Modifier.size(16.dp))
                        }
                        if (uiState.mangaLassoPoints.size >= 3) {
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { viewModel.invertMangaSelection() }
                                    .border(
                                        1.dp,
                                        if (uiState.mangaLassoInverted) OrangeAccent else textColor.copy(alpha = 0.25f),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .testTag("manga_selection_invert_btn"),
                                color = if (uiState.mangaLassoInverted) OrangeAccent.copy(alpha = 0.25f) else Color.Transparent
                            ) {
                                Text(
                                    text = "Inverter",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (uiState.mangaLassoInverted) OrangeAccent else textColor,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp)
                                )
                            }
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { viewModel.deleteMangaSelectionInside() }
                                    .border(1.dp, NeonPink.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                                    .testTag("manga_selection_delete_inside_btn"),
                                color = NeonPink.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = "Apagar Dentro",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NeonPink,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp)
                                )
                            }
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { viewModel.deleteMangaSelectionOutside() }
                                    .border(1.dp, OrangeAccent.copy(alpha = 0.75f), RoundedCornerShape(8.dp))
                                    .testTag("manga_selection_delete_outside_btn"),
                                color = OrangeAccent.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "Apagar Fora",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OrangeAccent,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = { viewModel.deleteSelectedMangaElements() },
                            modifier = Modifier.size(32.dp).testTag("manga_selection_delete_btn")
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Excluir Seleção", tint = NeonPink, modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = { viewModel.clearMangaSelection() },
                            modifier = Modifier.size(32.dp).testTag("manga_selection_clear_btn")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Limpar Seleção", tint = textColor, modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }

            // Selected Balloon or Loose Text Quick Contextual Pill
            val selBalloon = page.balloons.firstOrNull { it.id == selectedBalloonId }
            val selLoose = page.looseTexts.firstOrNull { it.id == selectedLooseTextId }
            if ((selBalloon != null || selLoose != null) && toolMode == MangaToolMode.BALLOON_EDIT) {
                val isLocked = selBalloon?.isLocked ?: selLoose?.isLocked ?: false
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
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = {
                                editingBalloonSnapshot = selBalloon
                                editingLooseTextSnapshot = selLoose
                                showTextModal = true
                            },
                            modifier = Modifier.size(30.dp).testTag("manga_edit_selected_text_btn")
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "Editar", tint = accentColor, modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = {
                                selBalloon?.let { viewModel.toggleMangaBalloonLock(it.id) }
                                selLoose?.let { viewModel.toggleMangaLooseTextLock(it.id) }
                            },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                if (isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = "Travar",
                                tint = if (isLocked) OrangeAccent else textColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        if (!isLocked) {
                            IconButton(
                                onClick = {
                                    selBalloon?.let { viewModel.deleteMangaBalloon(it.id) }
                                    selLoose?.let { viewModel.deleteMangaLooseText(it.id) }
                                    selectedBalloonId = null
                                    selectedLooseTextId = null
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Excluir", tint = NeonPink, modifier = Modifier.size(16.dp))
                            }
                        }
                        IconButton(
                            onClick = {
                                selectedBalloonId = null
                                selectedLooseTextId = null
                            },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Desmarcar", tint = textColor, modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
        } else {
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

        // 3. Left Floating Dock aligned visually with ToolboxPalette (Animation 2D minus Timeline/Onion Skin)
        if (!uiState.isZenModeActive) {
            Surface(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(start = 8.dp, top = 56.dp, bottom = 8.dp),
                shape = RoundedCornerShape(14.dp),
                color = panelColor.copy(alpha = 0.95f),
                shadowElevation = 10.dp,
                border = BorderStroke(1.dp, borderCol)
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    // Color Swatch
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .border(2.dp, accentColor, CircleShape)
                            .background(Color(uiState.currentColor))
                            .clickable { viewModel.openDialog(EditorDialog.COLOR_PICKER) }
                            .testTag("manga_color_picker_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)))
                    }

                    // Quick Size/Opacity/Stabilizer/1-Bit Toggle
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (showQuickSizePopover) accentColor.copy(alpha = 0.25f) else bgColor.copy(alpha = 0.6f))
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
                                    .size((activeBrushSizePx / 4.5f).coerceIn(4f, 14f).dp)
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

                    Box(modifier = Modifier.width(24.dp).height(1.dp).background(borderCol))

                    DockToolIcon(
                        selected = toolMode == MangaToolMode.SELECTION_ARROW,
                        accentColor = accentColor,
                        bgColor = bgColor,
                        textColor = textColor,
                        tag = "manga_tool_selection_arrow",
                        onClick = { toolMode = MangaToolMode.SELECTION_ARROW }
                    ) { tint ->
                        Icon(Icons.Default.NearMe, contentDescription = "Seta de Seleção", tint = tint, modifier = Modifier.size(18.dp))
                    }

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
                        Icon(Icons.Default.Edit, contentDescription = "Pincel", tint = tint, modifier = Modifier.size(18.dp))
                    }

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

                    DockToolIcon(
                        selected = toolMode == MangaToolMode.BUCKET,
                        accentColor = accentColor,
                        bgColor = bgColor,
                        textColor = textColor,
                        tag = "manga_tool_bucket",
                        onClick = { toolMode = MangaToolMode.BUCKET }
                    ) { tint ->
                        Icon(Icons.Default.FormatPaint, contentDescription = "Balde de Tinta", tint = tint, modifier = Modifier.size(18.dp))
                    }

                    DockToolIcon(
                        selected = toolMode == MangaToolMode.LASSO,
                        accentColor = accentColor,
                        bgColor = bgColor,
                        textColor = textColor,
                        tag = "manga_tool_lasso",
                        onClick = { toolMode = MangaToolMode.LASSO }
                    ) { tint ->
                        LassoVectorIcon(tint = tint, modifier = Modifier.size(18.dp))
                    }

                    DockToolIcon(
                        selected = toolMode == MangaToolMode.EYEDROPPER,
                        accentColor = accentColor,
                        bgColor = bgColor,
                        textColor = textColor,
                        tag = "manga_tool_eyedropper",
                        onClick = {
                            if (toolMode != MangaToolMode.EYEDROPPER) {
                                toolBeforeEyedropper = toolMode
                                toolMode = MangaToolMode.EYEDROPPER
                            } else {
                                toolMode = toolBeforeEyedropper
                            }
                        }
                    ) { tint ->
                        Icon(Icons.Default.Colorize, contentDescription = "Conta-gotas", tint = tint, modifier = Modifier.size(18.dp))
                    }

                    DockToolIcon(
                        selected = toolMode == MangaToolMode.PANEL_DRAW,
                        accentColor = OrangeAccent,
                        bgColor = bgColor,
                        textColor = textColor,
                        tag = "manga_tool_draw_koma",
                        onClick = { toolMode = MangaToolMode.PANEL_DRAW }
                    ) { tint ->
                        Icon(Icons.Default.CropFree, contentDescription = "Desenhar Koma", tint = tint, modifier = Modifier.size(18.dp))
                    }

                    DockToolIcon(
                        selected = toolMode == MangaToolMode.PANEL_KNIFE,
                        accentColor = OrangeAccent,
                        bgColor = bgColor,
                        textColor = textColor,
                        tag = "manga_tool_knife",
                        onClick = { toolMode = MangaToolMode.PANEL_KNIFE }
                    ) { tint ->
                        Icon(Icons.Default.ContentCut, contentDescription = "Cortar & Vértices Koma", tint = tint, modifier = Modifier.size(18.dp))
                    }

                    DockToolIcon(
                        selected = showPanelsSheet,
                        accentColor = accentColor,
                        bgColor = bgColor,
                        textColor = textColor,
                        tag = "manga_tool_panels",
                        onClick = { showPanelsSheet = true }
                    ) { tint ->
                        Icon(Icons.Default.GridView, contentDescription = "Quadros Koma", tint = tint, modifier = Modifier.size(18.dp))
                    }

                    DockToolIcon(
                        selected = toolMode == MangaToolMode.BALLOON_EDIT,
                        accentColor = OrangeAccent,
                        bgColor = bgColor,
                        textColor = textColor,
                        tag = "manga_tool_balloon",
                        onClick = {
                            if (toolMode == MangaToolMode.BALLOON_EDIT || (page.balloons.isEmpty() && page.looseTexts.isEmpty())) {
                                editingBalloonSnapshot = null
                                editingLooseTextSnapshot = null
                                showTextModal = true
                            }
                            toolMode = MangaToolMode.BALLOON_EDIT
                        }
                    ) { tint ->
                        Icon(Icons.Default.ChatBubbleOutline, contentDescription = "Balão & Texto SFX", tint = tint, modifier = Modifier.size(18.dp))
                    }

                    Box(modifier = Modifier.width(22.dp).height(1.dp).background(borderCol))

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
            stabilizerLevel = project.stabilizerLevel,
            theme = currentTheme,
            onChangeSize = { sz ->
                if (toolMode == MangaToolMode.ERASER) viewModel.setEraserSize(sz)
                else viewModel.setBrushSize(sz)
            },
            onChangeOpacity = { viewModel.setBrushOpacity(it) },
            onChangeStabilizer = { viewModel.setMangaStabilizerLevel(it) },
            onToggleOneBit = { viewModel.toggleMangaOneBitInk() },
            onDismiss = { showQuickSizePopover = false },
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 58.dp)
        )

        MangaExtraToolsMenu(
            visible = showExtraMenu && !uiState.isZenModeActive,
            project = project,
            guidesVisible = project.guides.showGuides,
            gridRulerEnabled = uiState.gridRulerSettings.isEnabled,
            isQuickPaletteOpen = uiState.isQuickPaletteOpen,
            isFlipHorizontal = flipHorizontal,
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
            onActivateEyedropper = {
                toolBeforeEyedropper = toolMode
                toolMode = MangaToolMode.EYEDROPPER
            },
            onToggleFlipHorizontal = { flipHorizontal = !flipHorizontal },
            onClearActiveLayer = { viewModel.clearActiveMangaLayer() },
            onOpenTouchGestures = { showTouchGesturesDialog = true },
            onResetView = { resetMangaViewport() },
            onToggleZenMode = { viewModel.toggleZenMode() },
            onClearPanels = { viewModel.clearMangaPanels() },
            onSaveProject = { viewModel.saveMangaProject(context) },
            onOpenSaveShare = { showSaveShareModal = true },
            onDismiss = { showExtraMenu = false },
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 58.dp),
            onChangeScreentoneType = { viewModel.setMangaScreentoneType(it) },
            onChangeScreentoneDensity = { viewModel.setMangaScreentoneDensity(it) },
            onChangeScreentoneAngle = { viewModel.setMangaScreentoneAngle(it) },
            onChangeScreentoneIntensity = { viewModel.setMangaScreentoneIntensity(it) },
            onChangeSpeedLineCount = { viewModel.setMangaSpeedLineCount(it) },
            onChangeSpeedLineThickness = { viewModel.setMangaSpeedLineThickness(it) },
            onChangeSpeedLineIntensity = { viewModel.setMangaSpeedLineIntensity(it) }
        )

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
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 58.dp)
        )

        if (uiState.showBucketConfig && !uiState.isZenModeActive) {
            BucketConfigPopover(
                config = uiState.bucketConfig,
                frameLayers = page.layers,
                localLayers = emptyList(),
                panelColor = panelColor,
                accentColor = accentColor,
                textColor = textColor,
                onUpdateConfig = { viewModel.updateBucketConfig(it) },
                onToggleTimelineLayerReference = { viewModel.toggleMangaLayerBucketReference(it) },
                onToggleLocalLayerReference = {},
                onCreateBucketLayer = { viewModel.addMangaBucketLayer() },
                onSelectBucketTargetLayer = { viewModel.setActiveBucketTargetLayer(it) },
                onDismiss = { viewModel.closeBucketConfig() },
                currentBrushColor = uiState.currentColor,
                recentColors = uiState.recentColors,
                onPickTextureImage = {
                    bucketTexturePicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onSaveGradientPreset = { name -> viewModel.addBucketGradientPreset(name) },
                onApplyGradientPreset = { preset -> viewModel.applyBucketGradientPreset(preset.id) },
                onOpenTextureMeshEditor = { viewModel.toggleTextureMeshEditMode(true) },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 58.dp)
            )
        }

        if (uiState.bucketConfig.isTextureMeshEditActive && !uiState.isZenModeActive) {
            TextureMeshWarpToolbar(
                config = uiState.bucketConfig,
                panelColor = panelColor,
                accentColor = accentColor,
                textColor = textColor,
                onSelectGridDensity = { viewModel.setTextureMeshGridDensity(it) },
                onResetMesh = { viewModel.resetTextureMesh() },
                onDone = { viewModel.toggleTextureMeshEditMode(false) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp)
            )
        }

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
        hasActiveSelection = uiState.mangaSelectedStrokeIds.isNotEmpty(),
        onDismiss = { viewModel.closeQuickGestureMenu() },
        onCopySelection = { viewModel.copySelectedMangaElements() },
        onCutSelection = { viewModel.cutSelectedMangaElements() },
        onPasteSelection = { viewModel.pasteMangaClipboardElements() },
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
            onActivateEyedropper = {
                toolBeforeEyedropper = if (toolMode == MangaToolMode.EYEDROPPER) MangaToolMode.INK_BRUSH else toolMode
                toolMode = MangaToolMode.EYEDROPPER
                viewModel.startEyedropperFromPaletteTray()
            },
            onOpenColorWheel = { viewModel.openColorWheelFromPaletteTray() },
            onDismiss = { viewModel.closePaletteTray() }
        )
    }

    if (showPanelsSheet) {
        val selectedPanel = page.panels.firstOrNull { it.id == uiState.mangaSelectedPanelId }
        MangaPanelsControlDialog(
            selectedPanel = selectedPanel,
            activeDrawTool = activeKomaDrawTool,
            theme = currentTheme,
            onSelectDrawTool = { tool ->
                activeKomaDrawTool = tool
                toolMode = MangaToolMode.PANEL_DRAW
                showPanelsSheet = false
            },
            onApplyTemplate = { kind, gx, gy ->
                viewModel.applyMangaPanelTemplate(kind, gx, gy)
                showPanelsSheet = false
            },
            onUpdatePanel = { updated -> viewModel.updateMangaPanel(updated) },
            onEnterPanelMaskMode = { pid ->
                viewModel.enterMangaPanelMaskMode(pid)
                toolMode = MangaToolMode.INK_BRUSH
                showPanelsSheet = false
            },
            onDeletePanel = { pid ->
                viewModel.deleteMangaPanel(pid)
                showPanelsSheet = false
            },
            onDismiss = { showPanelsSheet = false },
            onQuickSplitPanel = { preset, gutterPx ->
                viewModel.quickSplitActiveMangaPanel(preset, gutterPx)
            },
            hasAnyPanels = page.panels.isNotEmpty(),
            defaultBorderWidth = defaultKomaBorderWidth,
            onChangeDefaultBorderWidth = { defaultKomaBorderWidth = it },
            onApplyBorderToAll = { bw, color ->
                viewModel.applyBorderStyleToAllMangaPanels(bw, color)
                Toast.makeText(context, "Grossura aplicada a todos os quadros!", Toast.LENGTH_SHORT).show()
            },
            onClearPanelContent = { pid -> viewModel.clearMangaPanelContent(pid) },
            onDeletePanelFull = { pid ->
                viewModel.deleteMangaPanelFull(pid)
                showPanelsSheet = false
            }
        )
    }

    if (showTextModal) {
        MangaTextAndFontsDialog(
            initialBalloon = editingBalloonSnapshot,
            initialLooseText = editingLooseTextSnapshot,
            defaultCenterX = page.widthPx * 0.5f,
            defaultCenterY = page.heightPx * 0.35f,
            availableFonts = uiState.mangaAvailableLocalFonts,
            embeddedFonts = project.embeddedFonts,
            fontsFolderUri = uiState.mangaFontsFolderUri,
            theme = currentTheme,
            onPickFontFile = { fontPickerLauncher.launch(arrayOf("*/*")) },
            onPickFontsFolder = { fontsFolderPicker.launch(null) },
            onResetDefaultFontsFolder = { viewModel.setMangaFontsFolderUri(context, null) },
            onSaveBalloon = { balloon ->
                if (editingBalloonSnapshot != null) {
                    viewModel.updateMangaBalloon(balloon)
                } else {
                    viewModel.addMangaBalloon(balloon)
                }
                selectedBalloonId = balloon.id
                selectedLooseTextId = null
                showTextModal = false
            },
            onSaveLooseText = { loose ->
                if (editingLooseTextSnapshot != null) {
                    viewModel.updateMangaLooseText(loose)
                } else {
                    viewModel.addMangaLooseText(loose)
                }
                selectedLooseTextId = loose.id
                selectedBalloonId = null
                showTextModal = false
            },
            onDeleteExisting = if (editingBalloonSnapshot != null || editingLooseTextSnapshot != null) {
                {
                    editingBalloonSnapshot?.let { viewModel.deleteMangaBalloon(it.id) }
                    editingLooseTextSnapshot?.let { viewModel.deleteMangaLooseText(it.id) }
                    selectedBalloonId = null
                    selectedLooseTextId = null
                    showTextModal = false
                }
            } else null,
            onDismiss = { showTextModal = false }
        )
    }

    if (showSaveShareModal) {
        MangaSaveAndShareModal(
            project = project,
            exportFolderUri = uiState.mangaExportFolderUri,
            theme = currentTheme,
            onPickExportFolder = { exportFolderPicker.launch(null) },
            onSaveKhqProject = { viewModel.saveMangaProject(context) },
            onDismiss = { showSaveShareModal = false }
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
        MangaCompactLayersSheet(
            page = page,
            project = project,
            theme = currentTheme,
            onSelectLayer = { viewModel.selectMangaLayer(it) },
            onAddLayer = { parentFolderId -> viewModel.addMangaLayer(parentFolderId) },
            onCreateFolder = { viewModel.createMangaLayerFolder() },
            onToggleFolderExpanded = { id -> viewModel.toggleMangaFolderExpanded(id) },
            onAssignParentFolder = { layerId, folderId -> viewModel.assignMangaLayerParentFolder(layerId, folderId) },
            onToggleVisibility = { viewModel.toggleMangaLayerVisibility(it) },
            onToggleLock = { viewModel.toggleMangaLayerLock(it) },
            onChangeOpacity = { idx, op -> viewModel.setMangaLayerOpacity(idx, op) },
            onChangeMangaBlend = { layerId, mode -> viewModel.setMangaLayerMangaBlend(layerId, mode) },
            onChangeKvm = { layerId, kvm, blurR -> viewModel.setMangaLayerKvm(layerId, kvm, blurR) },
            onChangeHsl = { layerId, h, s, l -> viewModel.setMangaLayerHsl(layerId, h, s, l) },
            onRenameLayer = { layerId, name -> viewModel.renameMangaLayer(layerId, name) },
            onMoveLayer = { from, to -> viewModel.moveMangaLayer(from, to) },
            onDeleteLayer = { viewModel.deleteMangaLayer(it) },
            onOpenPaperBackground = { showPaperBgDialog = true },
            onToggleBucketReference = { viewModel.toggleMangaLayerBucketReference(it) },
            onAddBucketLayer = { viewModel.addMangaBucketLayer() },
            onDismiss = { showLayersSheet = false }
        )
    }

    if (showPaperBgDialog) {
        PaperBackgroundDialog(
            initialBackground = project.effectivePaperBackground(),
            onApply = { updatedBg -> viewModel.updateMangaPaperBackground(updatedBg) },
            onPickImageUri = { uri -> viewModel.importPickedBackgroundImage(context, uri, isManga = true) },
            onDismiss = { showPaperBgDialog = false }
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
    val btnBg by animateColorAsState(
        targetValue = if (selected) accentColor else Color.Transparent,
        label = "mangaToolBg"
    )
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(btnBg)
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        iconContent(if (selected) bgColor else textColor.copy(alpha = 0.9f))
    }
}
