package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.FormatPaint
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AppScreen
import com.example.model.AppUiMode
import com.example.model.BoneInterpolationCurve
import com.example.model.BrushPreset
import com.example.model.CameraMode
import com.example.model.ExportDestinationMode
import com.example.model.LocalAppStrings
import com.example.model.MultiplayerRole
import com.example.model.StageSelection
import com.example.model.StageTargetType
import com.example.model.ToolType
import com.example.ui.components.BrushStudioDrawer
import com.example.ui.components.BucketConfigPopover
import com.example.ui.components.CameraSideToolbar
import com.example.ui.components.CameraTimelinePanel
import com.example.ui.components.CanvasView
import com.example.ui.components.CollaboratorHorizontalStrip
import com.example.ui.components.ColorPaletteTrayModal
import com.example.ui.components.ColorPickerDialog
import com.example.ui.components.EraserVectorIcon
import com.example.ui.components.ExportDialog
import com.example.ui.components.ExtraToolsFloatingMenu
import com.example.ui.components.FloatingReferenceControlsBar
import com.example.ui.components.FrameLayersFloatingPanel
import com.example.ui.components.FriendBrushOfferBanner
import com.example.ui.components.InlineNumericPxInput
import com.example.ui.components.KritaBrushStrokeWaveformPreview
import com.example.ui.components.LayersBottomSheet
import com.example.ui.components.MangaTextAndFontsDialog
import com.example.ui.components.PaperBackgroundDialog
import com.example.ui.components.PostRenderExportModal
import com.example.ui.components.ProcreateBrushPickerSheet
import com.example.ui.components.ProjectSettingsDialog
import com.example.ui.components.ProjectsListDialog
import com.example.ui.components.QuickCopyPasteGestureMenu
import com.example.ui.components.QuickPaletteFloatingWindow
import com.example.ui.components.ReferenceImageChoiceDialog
import com.example.ui.components.RigInspectorOverlay
import com.example.model.SceneObject3D
import com.example.ui.components.Studio3DOutlinerPanel
import com.example.ui.components.Studio3DSplitNodesOverlay
import com.example.ui.components.Studio3DThreeWheelsSheet
import com.example.ui.components.Studio3DUvEditorScreen
import com.example.ui.components.Studio3DUvPaintScreen
import com.example.ui.components.CreateSymbolDialog
import com.example.ui.components.SymbolContextualControls
import com.example.ui.components.SymbolEditBreadcrumbBar
import com.example.ui.components.SymbolLibrarySheet
import com.example.ui.components.TextureMeshWarpToolbar
import com.example.ui.components.ThreeWheelsIcon
import com.example.ui.components.TimelineBar
import com.example.ui.components.TimelineLayerImageTransformHud
import com.example.ui.components.ToolboxPalette
import com.example.ui.components.UvUnfoldWindowOverlay
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonPink
import com.example.ui.theme.OrangeAccent
import com.example.model.KodanimaTheme
import com.example.viewmodel.EditorDialog
import com.example.viewmodel.EditorUiState
import com.example.viewmodel.ExportState
import com.example.viewmodel.KodanimaViewModel
import androidx.compose.runtime.rememberCoroutineScope
import com.example.engine.ProAnimationEngine
import com.example.model.DeformToolSettings
import com.example.model.LipSyncViseme
import com.example.model.ProAnimationBundle
import com.example.model.ProStudioTab
import com.example.model.Symmetry2DMode
import com.example.ui.components.ProAnimationStudioSheet
import com.example.ui.components.ProCanvasLiveOverlay
import com.example.ui.components.ProQuickSearchAndGuideDialog
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun AnimationEditorScreen(
    viewModel: KodanimaViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val currentTheme = uiState.preferences.theme

    val bgColor = Color(currentTheme.bg)
    val panelColor = Color(currentTheme.panel)
    val accentColor = Color(currentTheme.accent)
    val textColor = Color(currentTheme.text)
    val borderCol = accentColor.copy(alpha = 0.35f)

    val strings = LocalAppStrings.current
    var showProcreateBrushes by remember { mutableStateOf(false) }
    var showExtraToolsMenu by remember { mutableStateOf(false) }
    var showWorkspaceThemeDialog by remember { mutableStateOf(false) }
    var showPaperBgDialog by remember { mutableStateOf(false) }
    var showAnimTextDialog by remember { mutableStateOf(false) }
    var pendingAnimTextCenter by remember {
        mutableStateOf(Pair(uiState.project.resolution.width * 0.5f, uiState.project.resolution.height * 0.35f))
    }
    val proScope = rememberCoroutineScope()
    var proBundle by remember(uiState.project.id) { mutableStateOf(ProAnimationBundle()) }
    var proAssets by remember { mutableStateOf(emptyList<com.example.model.ReusableAssetItem>()) }
    var deformSettings by remember { mutableStateOf(DeformToolSettings()) }
    var showProStudioSheet by remember { mutableStateOf(false) }
    var proStudioInitialTab by remember { mutableStateOf(ProStudioTab.AUDIO_LIPSYNC) }
    var showProQuickSearch by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.project.id) {
        proBundle = withContext(Dispatchers.IO) { ProAnimationEngine.loadBundle(context, uiState.project.id) }
        proAssets = withContext(Dispatchers.IO) { ProAnimationEngine.loadAssets(context) }
    }
    val activeProViseme = remember(proBundle.lipSyncCues, uiState.currentFrameIndex) {
        proBundle.lipSyncCues
            .filter { it.frameIndex <= uiState.currentFrameIndex }
            .maxByOrNull { it.frameIndex }
            ?.viseme
            ?.takeIf { it != LipSyncViseme.SILENT }
    }
    val mobileFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { mobileFocusRequester.requestFocus() }
    }

    BackHandler {
        if (uiState.symbolEditStack.isNotEmpty()) {
            viewModel.exitSymbolEdit()
        } else if (uiState.multiplayerRole == MultiplayerRole.CLIENT) {
            viewModel.leaveRemoteSessionAsVisitor(context, AppScreen.HOME)
        } else {
            viewModel.navigateTo(AppScreen.HOME)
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

    val animFontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importAnimationFont(context, uri)
            Toast.makeText(context, "Fonte importada!", Toast.LENGTH_SHORT).show()
        }
    }

    val animFontsFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.setMangaFontsFolderUri(context, uri)
        }
    }

    val scene3DPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.importMultiple3DScenesFromUris(context, uris)
        }
    }

    var pendingTexObjId by remember { mutableStateOf<String?>(null) }
    var pendingTexSlotIdx by remember { mutableIntStateOf(0) }
    val studio3DTexturePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        val objId = pendingTexObjId
        if (uri != null && objId != null) {
            viewModel.applySceneObjectSlotTextureUri(context, objId, pendingTexSlotIdx, uri)
        }
    }

    val bucketTexturePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.setBucketTexturePattern(uri.toString())
        }
    }

    var pendingExportObjId by remember { mutableStateOf<String?>(null) }
    val export3DObjLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        val objId = pendingExportObjId
        if (uri != null && objId != null) {
            viewModel.exportSelected3DObjectToUri(context, objId, uri)
        }
    }

    var pendingSafDestMode by remember { mutableStateOf(ExportDestinationMode.UNIVERSAL) }
    var pendingSafSaveAfterPick by remember { mutableStateOf<Triple<ExportDestinationMode, String, String>?>(null) }
    val safExportTreePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            if (pendingSafDestMode == ExportDestinationMode.UNIVERSAL) {
                viewModel.setUniversalExportDirectoryUri(context, uri)
            } else {
                viewModel.setProjectExportDirectoryUri(context, uri)
            }
            val autoSave = pendingSafSaveAfterPick
            pendingSafSaveAfterPick = null
            if (autoSave != null && autoSave.first == pendingSafDestMode && autoSave.second.isNotBlank()) {
                viewModel.saveExportedFileToSafDirectory(context, autoSave.second, autoSave.third, autoSave.first)
            }
        } else {
            pendingSafSaveAfterPick = null
        }
    }

    // File picker for .kodanima project files
    val projectFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val isKoda2d = uri.toString().endsWith(".koda2d", ignoreCase = true) ||
                    (context.contentResolver.getType(uri)?.contains("zip") == true)
                if (isKoda2d) {
                    viewModel.importKoda2dFromUri(context, uri)
                    Toast.makeText(context, "Pacote .koda2d importado com sucesso!", Toast.LENGTH_SHORT).show()
                } else {
                    val jsonText = context.contentResolver.openInputStream(uri)?.use { inputStream ->
                        BufferedReader(InputStreamReader(inputStream)).use { it.readText() }
                    } ?: ""
                    if (jsonText.isBlank()) throw IllegalArgumentException("Arquivo vazio")
                    viewModel.importProjectFromJson(jsonText)
                    Toast.makeText(context, "Projeto carregado com sucesso!", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                try {
                    viewModel.importKoda2dFromUri(context, uri)
                    Toast.makeText(context, "Pacote .koda2d importado com sucesso!", Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                    Toast.makeText(context, "Erro ao carregar arquivo: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    // Media picker for reference images
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.setReferenceImageUri(uri.toString())
        }
    }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importAudioFile(context, uri)
            Toast.makeText(context, "Áudio importado com sucesso!", Toast.LENGTH_SHORT).show()
        }
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importVideoFile(context, uri)
            Toast.makeText(context, "Vídeo de referência importado!", Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .focusRequester(mobileFocusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN) {
                    viewModel.handlePhysicalKeyEvent(keyEvent.nativeKeyEvent, context)
                } else {
                    false
                }
            },
        containerColor = bgColor,
        bottomBar = {
            val hideTimelineForFullscreenStudio = uiState.isStudio3DSplitNodesOpen || uiState.isStudio3DUvPaintScreenOpen || uiState.isStudio3DUvEditorOpen
            if ((!uiState.isZenModeActive || !uiState.preferences.zenModeSettings.hideTimeline) && !hideTimelineForFullscreenStudio) {
                Column {
                    val selectedInst = remember(uiState.project.symbolInstances, uiState.selectedSymbolInstanceId) {
                        uiState.project.symbolInstances.firstOrNull { it.id == uiState.selectedSymbolInstanceId }
                    }
                    val selLabel = remember(uiState.selectedTimelineFrames, uiState.selectedTimelineLayers, uiState.selectedTimelineCellKeys) {
                        buildList {
                            if (uiState.selectedTimelineFrames.isNotEmpty()) add("${uiState.selectedTimelineFrames.size}q")
                            if (uiState.selectedTimelineLayers.isNotEmpty()) add("${uiState.selectedTimelineLayers.size}c")
                            if (uiState.selectedTimelineCellKeys.isNotEmpty()) add("${uiState.selectedTimelineCellKeys.size} cel")
                        }.joinToString(" + ").ifBlank { "1q" }
                    }
                    SymbolContextualControls(
                        hasMultiSelection = uiState.hasTimelineMultiSelection,
                        selectionCountLabel = selLabel,
                        selectedInstance = selectedInst,
                        currentTimelineTick = uiState.currentTimelineTick,
                        isTransformMode = uiState.isSymbolTransformMode,
                        symbolCount = uiState.project.symbols.size,
                        theme = currentTheme,
                        onCreateSymbolClick = { viewModel.openCreateSymbolDialog() },
                        onClearSelectionClick = { viewModel.clearTimelineSelection() },
                        onOpenLibraryClick = { viewModel.setSymbolLibraryOpen(true) },
                        onEnterEditClick = { viewModel.enterSymbolEdit(it) },
                        onToggleTransformMode = { viewModel.setSymbolTransformMode(!uiState.isSymbolTransformMode) },
                        onInsertKeyframeF6 = { viewModel.insertSymbolKeyframeAtCurrentTick(it) },
                        onExtendDurationF5 = { viewModel.extendSelectedSymbolDuration(1) },
                        onToggleAutoInterpolate = { viewModel.toggleSymbolAutoInterpolate(it) },
                        onChangeBehavior = { id, beh -> viewModel.setSymbolInstanceBehavior(id, beh) },
                        onChangePlayMode = { id, mode -> viewModel.setSymbolInstancePlayMode(id, mode) },
                        onChangeFirstFrameOffset = { id, off -> viewModel.setSymbolInstanceFirstFrameOffset(id, off) },
                        onChangeEasing = { id, tick, curve -> viewModel.updateSymbolKeyframeEasing(id, tick, curve) },
                        onUpdateTransform = { id, sx, sy, rotZ, alpha ->
                            viewModel.updateSymbolInstanceTransform(
                                instanceId = id,
                                scaleX = sx,
                                scaleY = sy,
                                opacity = alpha,
                                absoluteRotZ = rotZ
                            )
                        },
                        onDeleteInstance = { viewModel.deleteSymbolInstance(it) },
                        symbolTransformToolMode = uiState.symbolTransformToolMode,
                        onSelectTransformToolMode = { viewModel.setSymbolTransformToolMode(it) }
                    )

                    if (uiState.isCameraTimelineOpen) {
                        CameraTimelinePanel(
                            cameraSettings = uiState.project.camera3D,
                            currentFrameIndex = uiState.currentFrameIndex,
                            totalFrames = uiState.project.frames.size,
                            isPlaying = uiState.isPlaying,
                            isSideView3D = uiState.isCameraSideView3D,
                            savedTemplates = uiState.preferences.savedCameraTemplates,
                            theme = currentTheme,
                            onSelectFrame = { viewModel.goToFrame(it) },
                            onTogglePlay = { viewModel.togglePlayback() },
                            onToggleCameraEnabled = { viewModel.toggleCameraEnabled() },
                            onToggleSideView3D = { viewModel.toggleCameraSideView3D() },
                            onToggleAutoInterpolate = { viewModel.toggleCameraAutoInterpolate() },
                            onToggleCaptureFrameOverlay = { viewModel.toggleCameraShowCaptureFrame() },
                            onUpdateCurrentCamera = { viewModel.updateCameraAtCurrentFrame(it) },
                            onAddOrUpdateKeyframe = { viewModel.addOrUpdateCameraKeyframeAtCurrentFrame(it) },
                            onDeleteKeyframeAt = { viewModel.deleteCameraKeyframeAt(it) },
                            onResetKeyframes = { viewModel.resetCameraKeyframesToDefault() },
                            onSetCameraResolution = { w, h -> viewModel.setCameraResolution(w, h) },
                            onSetLayerDepthSpacing = { viewModel.setCameraLayerDepthSpacing(it) },
                            onApplyBuiltInEffect = { viewModel.applyCameraBuiltInEffect(it) },
                            onSaveTemplateToFolder = { viewModel.saveCameraTemplateToFolder(it) },
                            onApplyTemplateFromFolder = { viewModel.applyCameraTemplateFromFolder(it) },
                            onDeleteTemplate = { viewModel.deleteCameraTemplate(it) },
                            onUpdatePostEffects = { viewModel.updateCameraPostEffects(it) },
                            onResetPostEffects = { viewModel.resetCameraPostEffects() },
                            onCloseCameraTimeline = { viewModel.closeCameraTimeline() },
                            onSetCameraMode = { viewModel.setCameraMode(it) },
                            onUpdateBezierHandles = { fIdx, p1x, p1y, p2x, p2y ->
                                viewModel.updateKeyframeBezierHandles(fIdx, p1x, p1y, p2x, p2y)
                            },
                            onApplyEffectInRange = { eff, sf, ef, inten ->
                                viewModel.applyCameraEffectInRange(eff, sf, ef, inten)
                            },
                            onRemoveEffectSpan = { viewModel.removeCameraEffectSpan(it) },
                            canvasBackground = uiState.project.canvasBackground,
                            onUpdateCanvasBackground = { viewModel.updateCanvasBackground(it) },
                            onConnectTwoKeyframes = { viewModel.connectTwoCameraKeyframes() },
                            onPrevKeyframe = { viewModel.jumpToPrevCameraKeyframe() },
                            onNextKeyframe = { viewModel.jumpToNextCameraKeyframe() },
                            onResetCurrentKeyframe = { viewModel.resetCameraAtCurrentFrame() },
                            onSetCameraFov = { viewModel.setCameraFov(it) },
                            onNudgeCameraPan = { dx, dy -> viewModel.nudgeCameraPan(dx, dy) },
                            onZoomCameraBy = { viewModel.zoomCameraBy(it) },
                            onRotateCameraBy = { viewModel.rotateCameraBy(it) },
                            onTiltOrbitCameraBy = { dYaw, dPitch -> viewModel.tiltOrbitCameraBy(dYaw, dPitch) },
                            onAddFrame = { viewModel.addFrame() },
                            layers = uiState.project.frames.getOrNull(uiState.currentFrameIndex)?.layers ?: emptyList(),
                            stageSelection = uiState.stageSelection,
                            onSelectStageTarget = { viewModel.selectStageTarget(it) },
                            onFocusStageTarget = { viewModel.focusSelectedStageTarget() },
                            onMoveKeyframe = { fromFrame, toFrame -> viewModel.moveSelectedTargetKeyframe(fromFrame, toFrame) },
                            onUpdateSelectedObjectTransform = { viewModel.updateSelectedObjectTransform(it) },
                            onAddOrUpdateSelectedKeyframe = { viewModel.addOrUpdateSelectedTargetKeyframe(it) },
                            onDeleteSelectedKeyframeAt = { viewModel.deleteSelectedTargetKeyframe(it) },
                            onResetSelectedTarget = { viewModel.resetSelectedObjectTransformAtCurrentFrame() },
                            onImport3DSceneClick = { scene3DPicker.launch(arrayOf("*/*")) },
                            onAddBuiltIn3DPrimitive = { viewModel.addBuiltIn3DPrimitive(it) },
                            onToggle3DObjectVisibility = { viewModel.toggleSceneObject3DVisibility(it) },
                            onDelete3DObject = { viewModel.deleteSceneObject3D(it) },
                            onSet3DObjectTint = { id, tint -> viewModel.setSceneObject3DTint(id, tint) },
                            projectFrames = uiState.project.frames,
                            fps = uiState.project.fps,
                            activeLayerIndex = uiState.activeLayerIndex,
                            currentTimelineTick = uiState.currentTimelineTick,
                            activeScrubTimeMs = uiState.activeScrubTimeMs,
                            playbackTimeMs = uiState.playbackTimeMs,
                            onSelectTick = { viewModel.goToTimelineTick(it) },
                            onScrubToMs = { viewModel.scrubToTimelineMs(it) },
                            onEndScrub = { viewModel.endAudioScrub() },
                            onSetLayerCelHold = { lIdx, fIdx, h -> viewModel.setLayerCelDuration(lIdx, fIdx, h) },
                            onMoveLayerCel = { lIdx, fIdx, tick -> viewModel.moveLayerCelToTick(lIdx, fIdx, tick) },
                            onAddCelAtTick = { lIdx, tick -> viewModel.activateOrAddCelOnLayerAtTick(lIdx, tick) },
                            onSetKeyframeHold = { tickIdx, hold -> viewModel.setSelectedTargetKeyframeHold(tickIdx, hold) },
                            onApplyTweenBetween = { tickA, tickB, curve -> viewModel.applyTweenBetweenTwoPoints(tickA, tickB, curve) },
                            onAddKeyframeAtTick = { tick -> viewModel.addSelectedTargetKeyframeAtTick(tick) },
                            onSetTransformSpace = { viewModel.setStageTransformSpace(it) }
                        )
                    } else {
                        TimelineBar(
                            frames = uiState.project.frames,
                            currentFrameIndex = uiState.currentFrameIndex,
                            isPlaying = uiState.isPlaying,
                            onionSkinEnabled = uiState.onionSkinEnabled,
                            layerCount = uiState.project.frames.getOrNull(uiState.currentFrameIndex)?.layers?.size ?: 1,
                            fps = uiState.project.fps,
                            onSelectFrame = { viewModel.goToFrame(it) },
                            onTogglePlay = { viewModel.togglePlayback() },
                            onNextFrame = { viewModel.nextFrame() },
                            onPrevFrame = { viewModel.prevFrame() },
                            onAddFrame = { viewModel.addFrame() },
                            onDuplicateFrame = { viewModel.duplicateCurrentFrame() },
                            onDeleteFrame = { viewModel.deleteCurrentFrame() },
                            onToggleOnionSkin = { viewModel.toggleOnionSkin() },
                            onOpenLayers = { viewModel.openDialog(EditorDialog.LAYERS) },
                            onOpenSettings = { viewModel.openDialog(EditorDialog.PROJECT_SETTINGS) },
                            theme = currentTheme,
                            mediaAssets = uiState.project.mediaAssets,
                            activeScrubTimeMs = uiState.activeScrubTimeMs,
                            onSetFrameHold = { idx, hold -> viewModel.setFrameHoldDuration(idx, hold) },
                            onScrubToMs = { viewModel.scrubToTimelineMs(it) },
                            onEndScrub = { viewModel.endAudioScrub() },
                            onionSkinOpacity = uiState.project.onionSkin.opacity,
                            onChangeOnionSkinOpacity = { viewModel.setOnionSkinOpacity(it) },
                            layers = uiState.project.frames.firstOrNull()?.layers ?: emptyList(),
                            activeLayerIndex = uiState.activeLayerIndex,
                            currentTimelineTick = uiState.currentTimelineTick,
                            playbackTimeMs = uiState.playbackTimeMs,
                            onSelectLayerCel = { lIdx, fIdx, tick -> viewModel.selectLayerCel(lIdx, fIdx, tick) },
                            onSetLayerCelHold = { lIdx, fIdx, hold -> viewModel.setLayerCelDuration(lIdx, fIdx, hold) },
                            onMoveLayerCel = { lIdx, fIdx, tick -> viewModel.moveLayerCelToTick(lIdx, fIdx, tick) },
                            onAddCelAtTick = { lIdx, tick -> viewModel.activateOrAddCelOnLayerAtTick(lIdx, tick) },
                            onSelectTick = { viewModel.goToTimelineTick(it) },
                            selectedTimelineFrames = uiState.selectedTimelineFrames,
                            symbolInstances = uiState.project.symbolInstances,
                            selectedSymbolInstanceId = uiState.selectedSymbolInstanceId,
                            hasTimelineMultiSelection = uiState.hasTimelineMultiSelection,
                            onToggleFrameSelection = { fIdx -> viewModel.toggleTimelineFrameSelection(fIdx, additive = true) },
                            onOpenCreateSymbol = { viewModel.openCreateSymbolDialog() },
                            onOpenSymbolLibrary = { viewModel.setSymbolLibraryOpen(true) },
                            onSelectSymbolInstance = { viewModel.selectSymbolInstance(it) },
                            onEnterSymbolEdit = { viewModel.enterSymbolEdit(it) },
                            onResizeSymbolDuration = { id, dur -> viewModel.resizeSymbolInstanceDuration(id, dur) },
                            activeSymbolTrackIndex = uiState.activeSymbolTrackIndex,
                            onSelectSymbolTrack = { viewModel.selectSymbolTrackIndex(it) },
                            onMoveSymbolStart = { id, tick -> viewModel.moveSymbolInstanceStart(id, tick) },
                            onionSkinSettings = uiState.project.onionSkin,
                            onToggleOnionLampMode = { viewModel.toggleOnionLampMode() },
                            onResetOnionGhostTransforms = { viewModel.resetOnionGhostTransforms() },
                            onChangeOnionPrevNext = { prevCnt, nextCnt -> viewModel.setOnionPrevNextCounts(prevCnt, nextCnt) },
                            onToggleOnionGradualOpacity = { viewModel.setOnionGradualOpacity(!uiState.project.onionSkin.gradualOpacity) },
                            rigSetups = uiState.project.rigSetups,
                            onStepHoldFrames = { delta -> viewModel.stepCurrentFrameHoldFrames(delta) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        val activeBrushParamsJson = remember(uiState.activeBrushPreset) {
            uiState.activeBrushPreset.dynamicParams.toCompactJson()
        }
        val isFloatingRefBelow = uiState.referenceImage.isVisible && !uiState.referenceImage.renderAboveCanvas

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {

            // Main Hardware-Accelerated Animation Canvas (Hardware Accel, Stylus & Virtual Cursor)
            CanvasView(
                project = uiState.project,
                currentFrameIndex = uiState.currentFrameIndex,
                selectedTool = uiState.selectedTool,
                currentColor = uiState.currentColor,
                brushSize = uiState.brushSize,
                brushOpacity = uiState.brushOpacity,
                brushPresetId = uiState.activeBrushPreset.id,
                activeLayerIndex = uiState.activeLayerIndex,
                activeLocalLayerIndex = uiState.activeLocalLayerIndex,
                activeTargetIsFrameLocalLayer = uiState.activeTargetIsFrameLocalLayer,
                onionSkinEnabled = uiState.onionSkinEnabled,
                isStylusOnlyMode = uiState.isStylusOnlyMode,
                zoom = uiState.zoom,
                panX = uiState.panX,
                panY = uiState.panY,
                rotation = uiState.rotation,
                activeSelection = uiState.activeSelection,
                tabletSettings = uiState.preferences.tabletSettings,
                themeAccentColor = currentTheme.accent,
                onFocusActive = {
                    runCatching { mobileFocusRequester.requestFocus() }
                },
                onTransformChange = { z, px, py, r ->
                    viewModel.updateTransform(z, px, py, r)
                },
                onStrokeCompleted = { stroke ->
                    viewModel.addStrokeToCurrentLayer(stroke)
                    val sym = proBundle.symmetry
                    if (sym.mode != Symmetry2DMode.OFF && stroke.tool != ToolType.LASSO && stroke.tool != ToolType.BUCKET && stroke.tool != ToolType.EYEDROPPER && stroke.tool != ToolType.MAGIC_WAND && stroke.tool != ToolType.SELECTION_ARROW && stroke.points.size >= 2) {
                        val cx = uiState.project.resolution.width * sym.centerXNorm
                        val cy = uiState.project.resolution.height * sym.centerYNorm
                        val mirroredBranches = ProAnimationEngine.mirrorStrokePoints(
                            points = stroke.points,
                            mode = sym.mode,
                            radialCount = sym.radialCount,
                            centerX = cx,
                            centerY = cy
                        )
                        if (mirroredBranches.isNotEmpty()) {
                            val mirroredStrokes = mirroredBranches.map { pts ->
                                stroke.copy(
                                    id = UUID.randomUUID().toString(),
                                    points = pts
                                )
                            }
                            viewModel.addMultipleStrokesToCurrentLayer(mirroredStrokes)
                        }
                    }
                },
                onEyedropperColorPicked = { pickedColor ->
                    viewModel.completeEyedropperColorPick(pickedColor)
                    Toast.makeText(context, "Cor capturada!", Toast.LENGTH_SHORT).show()
                },
                onBucketFill = { x, y ->
                    viewModel.performBucketFill(x, y)
                },
                onMagicWand = { x, y ->
                    viewModel.performMagicWand(x, y)
                },
                onLassoCompleted = { lassoPoints ->
                    viewModel.setLassoSelection(lassoPoints)
                },
                onSelectionOffsetChange = { dx, dy ->
                    viewModel.updateSelectionOffset(dx, dy)
                },
                remoteCursors = uiState.remoteCursors,
                pendingKnockRequest = uiState.pendingKnockRequest,
                onRespondToKnock = { viewModel.respondToKnock(it) },
                onLocalCursorMoved = { x, y, isDrawing ->
                    viewModel.broadcastLocalCursor(x, y, isDrawing)
                },
                connectedFriend = uiState.connectedFriend,
                connectedFriends = uiState.connectedFriends,
                remoteLiveStrokes = uiState.remoteLiveStrokes,
                onLiveStrokePreview = { viewModel.broadcastLocalLiveStroke(it) },
                currentPingMs = uiState.currentPingMs,
                lowPowerMode = uiState.preferences.lowPowerMode,
                enableChunkCulling = uiState.preferences.enableChunkCulling,
                eraserUsesPressure = uiState.preferences.eraserUsesPressure,
                eraserBrushPresetId = uiState.preferences.eraserBrushPresetId,
                activeBrushParamsJson = activeBrushParamsJson,
                mirrorHorizontal = uiState.mirrorCanvasHorizontal,
                activeScrubTimeMs = uiState.activeScrubTimeMs,
                isVideoTransformMode = uiState.isVideoTransformMode,
                onVideoTransformChange = { dx, dy, scaleFactor, rotDelta ->
                    val vAsset = uiState.project.mediaAssets.firstOrNull { it.type == "video" || it.type == "gif" }
                    if (vAsset != null) {
                        viewModel.updateVideoAssetTransform(vAsset.id, dx, dy, scaleFactor, rotDelta)
                    }
                },
                bezierNodes = uiState.bezierNodes,
                isBezierClosed = uiState.isBezierClosed,
                showFloatingBezierBar = true,
                onBezierNodesChange = { viewModel.setBezierNodes(it) },
                onToggleBezierClosed = { viewModel.toggleBezierClosed() },
                onUndoBezierNode = { viewModel.undoLastBezierNode() },
                onClearBezierNodes = { viewModel.clearBezierNodes() },
                onConfirmBezierCurve = { viewModel.confirmBezierCurve() },
                gridRulerSettings = uiState.gridRulerSettings,
                perspectiveRulerSettings = uiState.perspectiveRulerSettings,
                onPerspectiveVanishingPointDrag = { vpIdx, rx, ry ->
                    viewModel.updatePerspectiveVanishingPoint(vpIdx, rx, ry)
                },
                onMultiFingerGesture = { gesture ->
                    viewModel.executeMultiFingerGesture(gesture)
                },
                isFloatingRefBelowCanvas = isFloatingRefBelow,
                eraserSize = uiState.eraserSize,
                referenceImage = uiState.referenceImage,
                onFloatingRefTransformDelta = { dx, dy, zoomDelta, rotDelta ->
                    viewModel.updateFloatingReferenceOffset(dx, dy)
                    if (abs(zoomDelta - 1f) > 0.002f) {
                        viewModel.updateFloatingReferenceScale(uiState.referenceImage.scale * zoomDelta)
                    }
                    if (abs(rotDelta) > 0.1f) {
                        viewModel.rotateFloatingReference(rotDelta)
                    }
                },
                isCameraSideView3D = uiState.isCameraSideView3D,
                isCameraModeActive = uiState.isCameraTimelineOpen,
                cameraToolAction = uiState.cameraToolAction,
                onCameraTransformDelta = { dx, dy, zoomFactor, rotDelta, fovDelta, dYaw, dPitch ->
                    if (abs(dx) > 0.01f || abs(dy) > 0.01f) viewModel.nudgeCameraPan(dx, dy)
                    if (abs(zoomFactor - 1f) > 0.001f) viewModel.zoomCameraBy(zoomFactor)
                    if (abs(rotDelta) > 0.01f) viewModel.rotateCameraBy(rotDelta)
                    if (abs(fovDelta) > 0.01f) viewModel.adjustCameraFov(fovDelta)
                    if (abs(dYaw) > 0.01f || abs(dPitch) > 0.01f) viewModel.tiltOrbitCameraBy(dYaw, dPitch)
                },
                cameraViewportNavTarget = uiState.cameraViewportNavTarget,
                stageSelection = uiState.stageSelection,
                stageFocusNonce = uiState.stageFocusRequestNonce,
                stageCameraPreset = uiState.stageCameraPreset,
                stageCameraPresetNonce = uiState.stageCameraPresetNonce,
                onStageTargetSelected = { viewModel.selectStageTarget(it) },
                onSelectedStageObjectDelta = { dx, dy, dz, rx, ry, rz, sf ->
                    viewModel.applySelectedStageObjectDelta(dx, dy, dz, rx, ry, rz, sf)
                },
                studio3DPaintEnabled = uiState.studio3DPaintEnabled && uiState.isCameraTimelineOpen,
                onPaintSceneObjectUV = { objId, u0, v0, u1, v1 ->
                    viewModel.paintSceneObjectSurfaceSegment(objId, u0, v0, u1, v1)
                },
                onPaintSceneObjectUVFinished = { objId ->
                    viewModel.finishStudio3DPaintStroke(objId)
                },
                currentTimelineTick = uiState.currentTimelineTick,
                playbackTimeMs = uiState.playbackTimeMs,
                isPlaying = uiState.isPlaying,
                selectedSymbolInstanceId = uiState.selectedSymbolInstanceId,
                isSymbolTransformMode = uiState.isSymbolTransformMode,
                dimmedParentSceneProject = if (uiState.symbolEditStack.isNotEmpty()) viewModel.canonicalProject(uiState) else null,
                editInPlaceRootInstanceId = uiState.symbolEditStack.firstOrNull()?.instanceId,
                onSelectSymbolInstance = { viewModel.selectSymbolInstance(it) },
                onEnterSymbolEdit = { viewModel.enterSymbolEdit(it) },
                onTransformSymbolInstance = { id, dx, dy, sx, sy, dRotZ ->
                    viewModel.updateSymbolInstanceTransform(
                        instanceId = id,
                        dx = dx,
                        dy = dy,
                        scaleX = sx,
                        scaleY = sy,
                        dRotZ = dRotZ
                    )
                },
                coopPendingCommitStrokes = uiState.coopPendingCommitStrokes,
                onAcknowledgeCoopCommits = { viewModel.acknowledgeCoopPendingCommits(it) },
                onClearSelection = { viewModel.clearSelection() },
                symbolTransformToolMode = uiState.symbolTransformToolMode,
                onionSkinSettings = uiState.project.onionSkin,
                onUpdateOnionGhostTransform = { stepKey, dx, dy, dRotDeg, scaleFactor ->
                    viewModel.updateOnionGhostTransform(stepKey, dx, dy, dRotDeg, scaleFactor)
                },
                bucketConfig = uiState.bucketConfig,
                onUpdateTextureMeshControlPoint = { idx, nx, ny ->
                    viewModel.updateTextureMeshControlPoint(idx, nx, ny)
                },
                selectedAnimBalloonId = uiState.animSelectedBalloonId,
                selectedAnimLooseTextId = uiState.animSelectedLooseTextId,
                onSelectAnimBalloon = { viewModel.selectAnimationBalloon(it) },
                onSelectAnimLooseText = { viewModel.selectAnimationLooseText(it) },
                onMoveAnimBalloon = { id, dx, dy ->
                    val curF = uiState.project.frames.getOrNull(uiState.currentFrameIndex)
                    val curB = curF?.balloons?.firstOrNull { it.id == id }
                    if (curB != null) {
                        viewModel.updateAnimationBalloon(
                            curB.copy(
                                centerX = curB.centerX + dx,
                                centerY = curB.centerY + dy,
                                tailTipX = curB.tailTipX + dx,
                                tailTipY = curB.tailTipY + dy
                            ),
                            recordUndo = false
                        )
                    }
                },
                onMoveAnimLooseText = { id, dx, dy ->
                    val curF = uiState.project.frames.getOrNull(uiState.currentFrameIndex)
                    val curT = curF?.looseTexts?.firstOrNull { it.id == id }
                    if (curT != null) {
                        viewModel.updateAnimationLooseText(
                            curT.copy(x = curT.x + dx, y = curT.y + dy),
                            recordUndo = false
                        )
                    }
                },
                onOpenAnimTextEditor = { wx, wy ->
                    pendingAnimTextCenter = Pair(wx, wy)
                    showAnimTextDialog = true
                },
                onSelectionArrowTap = { wx, wy ->
                    viewModel.selectAnimationElementAt(wx, wy)
                },
                onRotateSelection = { dDeg ->
                    viewModel.rotateSelection(dDeg)
                },
                onScaleSelection = { factor ->
                    viewModel.scaleSelection(factor)
                },
                onSkewSelection = { sx, sy ->
                    viewModel.updateSelectionSkew(sx, sy)
                },
                onGradientTransform = { ox, oy, ang, sc ->
                    viewModel.updateSelectedGradientTransform(ox, oy, ang, sc)
                },
                onResizeAnimText = { kind, id, newW, newH ->
                    val curF = uiState.project.frames.getOrNull(uiState.currentFrameIndex)
                    if (kind == 1) {
                        curF?.balloons?.firstOrNull { it.id == id && !it.isLocked }?.let { b ->
                            viewModel.updateAnimationBalloon(b.copy(width = newW, height = newH), recordUndo = false)
                        }
                    } else {
                        curF?.looseTexts?.firstOrNull { it.id == id && !it.isLocked }?.let { lt ->
                            viewModel.updateAnimationLooseText(lt.copy(width = newW, height = newH), recordUndo = false)
                        }
                    }
                },
                onRotateAnimText = { kind, id, deg ->
                    val curF = uiState.project.frames.getOrNull(uiState.currentFrameIndex)
                    if (kind == 1) {
                        curF?.balloons?.firstOrNull { it.id == id && !it.isLocked }?.let { b ->
                            viewModel.updateAnimationBalloon(b.copy(rotationDeg = deg), recordUndo = false)
                        }
                    } else {
                        curF?.looseTexts?.firstOrNull { it.id == id && !it.isLocked }?.let { lt ->
                            viewModel.updateAnimationLooseText(lt.copy(rotationDeg = deg), recordUndo = false)
                        }
                    }
                },
                selectedRigId = uiState.selectedRigId,
                selectedBoneId = uiState.selectedBoneId,
                isWeightPaintMode = uiState.isWeightPaintMode,
                weightPaintBrushRadius = uiState.weightPaintBrushRadius,
                weightPaintBrushValue = uiState.weightPaintBrushValue,
                onSelectRigBone = { rId, bId ->
                    viewModel.selectRig(rId)
                    viewModel.selectBone(bId)
                },
                onPoseRigBoneDelta = { rId, bId, dOffX, dOffY, dRotDeg ->
                    val rig = uiState.project.rigSetups.firstOrNull { it.id == rId }
                    val bone = rig?.bones?.firstOrNull { it.id == bId }
                    val kf = rig?.tracks?.firstOrNull { it.boneId == bId }
                        ?.keyframes?.firstOrNull { it.tick == uiState.currentTimelineTick }
                    viewModel.moveOrPoseBoneAtTick(
                        rigId = rId,
                        boneId = bId,
                        tick = uiState.currentTimelineTick,
                        offsetX = (kf?.offsetX ?: 0f) + dOffX,
                        offsetY = (kf?.offsetY ?: 0f) + dOffY,
                        rotationDeg = (kf?.rotationDeg ?: 0f) + dRotDeg,
                        curvature = kf?.curvature ?: bone?.curvature ?: 0f,
                        curveType = kf?.curveType ?: BoneInterpolationCurve.EASE_IN_OUT
                    )
                },
                onDragRigBoneCurvature = { rId, bId, curv ->
                    viewModel.setBoneCurvature(rId, bId, curv, uiState.currentTimelineTick)
                },
                onMoveRigPin = { rId, mId, pId, wx, wy ->
                    viewModel.moveRigPin(rId, mId, pId, wx, wy)
                },
                onPaintRigWeight = { rId, mId, bId, wx, wy ->
                    viewModel.paintBoneVertexWeight(
                        rigId = rId,
                        meshId = mId,
                        boneId = bId,
                        worldX = wx,
                        worldY = wy,
                        brushRadius = uiState.weightPaintBrushRadius,
                        paintValue = uiState.weightPaintBrushValue
                    )
                },
                theme = currentTheme
            )

            // Non-intercepting Pro live overlays (2D Symmetry guide axes, Post-FX vignette, active Lip-Sync viseme)
            if (!uiState.isCameraTimelineOpen) {
                ProCanvasLiveOverlay(
                    symmetry = proBundle.symmetry,
                    postFx = proBundle.postFx,
                    activeViseme = activeProViseme,
                    accentColor = accentColor
                )
            }

            // Unobstructed Top HUD Stack (Breadcrumbs + Collaborators + Procreate Brush Trigger — zero top bar clutter)
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 8.dp, start = 58.dp, end = 58.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SymbolEditBreadcrumbBar(
                    editStack = uiState.symbolEditStack,
                    theme = currentTheme,
                    onNavigateBreadcrumb = { viewModel.navigateSymbolBreadcrumb(it) },
                    onExitSymbolEdit = { viewModel.exitSymbolEdit() }
                )

                // Horizontal Compact Collaborators Strip (Never covered by toolbars, hidden during Zen Mode)
                if (!uiState.isZenModeActive) {
                    CollaboratorHorizontalStrip(
                        connectedFriends = uiState.connectedFriends,
                        showHud = uiState.preferences.showCanvasCollaboratorsHud,
                        fallbackPingMs = uiState.currentPingMs,
                        theme = currentTheme
                    )
                }

                if (!uiState.isCameraTimelineOpen && (!uiState.isZenModeActive || !uiState.preferences.zenModeSettings.hideBrushBar)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Procreate-Style Active Krita Brush Pill (exact same compact size, clears status bar)
                        Surface(
                            modifier = Modifier
                                .shadow(6.dp, RoundedCornerShape(999.dp))
                                .clip(RoundedCornerShape(999.dp))
                                .border(
                                    1.dp,
                                    if (showProcreateBrushes) accentColor else borderCol,
                                    RoundedCornerShape(999.dp)
                                )
                                .clickable { showProcreateBrushes = !showProcreateBrushes }
                                .testTag("mobile_procreate_brush_trigger"),
                            color = panelColor.copy(alpha = 0.95f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                KritaBrushStrokeWaveformPreview(
                                    preset = uiState.activeBrushPreset,
                                    strokeColor = accentColor,
                                    modifier = Modifier
                                        .width(34.dp)
                                        .height(14.dp)
                                )
                                Text(
                                    text = "${uiState.activeBrushPreset.shortLabel} • ${(if (uiState.selectedTool == ToolType.ERASER) uiState.eraserSize else uiState.brushSize).toInt()}px",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = textColor,
                                    maxLines = 1
                                )
                                ThreeWheelsIcon(
                                    tint = textColor,
                                    accentColor = accentColor,
                                    size = 15.dp
                                )
                            }
                        }

                        // Subtle optional Rotation Reset chip (replaces rotated angle badge moved out of removed top bar)
                        if (!uiState.isZenModeActive && abs(uiState.rotation) > 0.5f) {
                            val rotDeg = uiState.rotation.roundToInt()
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .border(1.dp, OrangeAccent, RoundedCornerShape(999.dp))
                                    .clickable {
                                        viewModel.resetRotation()
                                        Toast.makeText(context, "Giro zerado (0°)", Toast.LENGTH_SHORT).show()
                                    },
                                color = panelColor.copy(alpha = 0.92f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        Icons.Default.RestartAlt,
                                        contentDescription = "Zerar giro",
                                        tint = OrangeAccent,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Text(
                                        text = "${rotDeg}°",
                                        color = OrangeAccent,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                if (!uiState.isZenModeActive) {
                    FriendBrushOfferBanner(
                        offer = uiState.pendingFriendBrushOffer,
                        theme = currentTheme,
                        onAccept = {
                            viewModel.acceptFriendBrushOffer(context)
                            Toast.makeText(context, "Brush baixado para seus Importados!", Toast.LENGTH_SHORT).show()
                        },
                        onDecline = { viewModel.declineFriendBrushOffer() }
                    )
                }

                // Floating Mobile Eraser Options Toolbar (when ToolType.ERASER is active)
                if (!uiState.isCameraTimelineOpen && uiState.selectedTool == ToolType.ERASER && !uiState.isZenModeActive) {
                    Surface(
                        modifier = Modifier
                            .shadow(6.dp, RoundedCornerShape(12.dp))
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, NeonPink.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
                            .testTag("mobile_eraser_options_bar"),
                        color = panelColor.copy(alpha = 0.96f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            EraserVectorIcon(
                                tint = NeonPink,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Borracha",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = NeonPink
                            )

                            BrushPreset.ALL_NATIVE_PRESETS.take(4).forEach { preset ->
                                val isChosen = uiState.preferences.eraserBrushPresetId == preset.id
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .clickable { viewModel.setEraserBrushPresetId(preset.id) }
                                        .border(
                                            width = if (isChosen) 1.dp else 0.5.dp,
                                            color = if (isChosen) NeonPink else textColor.copy(alpha = 0.24f),
                                            shape = RoundedCornerShape(4.dp)
                                        ),
                                    color = if (isChosen) NeonPink.copy(alpha = 0.25f) else Color.Transparent
                                ) {
                                    Text(
                                        text = preset.shortLabel,
                                        fontSize = 8.5.sp,
                                        fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isChosen) NeonPink else textColor.copy(alpha = 0.8f),
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }

                            InlineNumericPxInput(
                                valuePx = uiState.eraserSize,
                                minPx = 2f,
                                maxPx = 120f,
                                accentColor = NeonPink,
                                textColor = textColor,
                                panelBgColor = panelColor,
                                testTag = "mobile_eraser_px_input",
                                onCommitValue = { viewModel.setEraserSize(it) }
                            )
                            Slider(
                                value = uiState.eraserSize,
                                onValueChange = { viewModel.setEraserSize(it) },
                                valueRange = 2f..80f,
                                modifier = Modifier
                                    .width(55.dp)
                                    .height(18.dp),
                                colors = SliderDefaults.colors(
                                    thumbColor = NeonPink,
                                    activeTrackColor = NeonPink
                                )
                            )

                            val hasPressure = uiState.preferences.eraserUsesPressure
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable { viewModel.setEraserUsesPressure(!hasPressure) }
                                    .border(
                                        1.dp,
                                        if (hasPressure) NeonPink else textColor.copy(alpha = 0.24f),
                                        RoundedCornerShape(4.dp)
                                    ),
                                color = if (hasPressure) NeonPink.copy(alpha = 0.25f) else Color.Transparent
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Gesture,
                                        contentDescription = null,
                                        tint = if (hasPressure) NeonPink else textColor.copy(alpha = 0.4f),
                                        modifier = Modifier.size(10.dp)
                                    )
                                    Text(
                                        text = if (hasPressure) "Pressão" else "Fixo",
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (hasPressure) NeonPink else textColor.copy(alpha = 0.4f)
                                    )
                                }
                            }
                        }
                    }
                }

                // Quick Config. Balde chip when Bucket tool is selected
                if (!uiState.isCameraTimelineOpen && uiState.selectedTool == ToolType.BUCKET && !uiState.isZenModeActive) {
                    Surface(
                        modifier = Modifier
                            .shadow(6.dp, RoundedCornerShape(999.dp))
                            .clip(RoundedCornerShape(999.dp))
                            .border(1.dp, accentColor, RoundedCornerShape(999.dp))
                            .clickable { viewModel.toggleBucketConfig() }
                            .testTag("mobile_bucket_config_chip"),
                        color = panelColor.copy(alpha = 0.96f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Default.FormatPaint, contentDescription = null, tint = accentColor, modifier = Modifier.size(13.dp))
                            Text(
                                text = "Config. Balde (+${uiState.bucketConfig.expandPixels}px)",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = textColor
                            )
                        }
                    }
                }

                // Floating FlipaClip-style Selection Actions Toolbar
                if (!uiState.isCameraTimelineOpen && uiState.activeSelection.isActive && !uiState.isZenModeActive) {
                    Surface(
                        modifier = Modifier
                            .shadow(10.dp, RoundedCornerShape(20.dp))
                            .clip(RoundedCornerShape(20.dp))
                            .border(1.5.dp, accentColor, RoundedCornerShape(20.dp))
                            .testTag("mobile_flipaclip_selection_toolbar"),
                        color = panelColor.copy(alpha = 0.96f)
                    ) {
                        Row(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { viewModel.invertSelection() }
                                    .border(
                                        1.dp,
                                        if (uiState.activeSelection.isInverted) OrangeAccent else textColor.copy(alpha = 0.25f),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .testTag("mobile_invert_selection_btn"),
                                color = if (uiState.activeSelection.isInverted) OrangeAccent.copy(alpha = 0.25f) else Color.Transparent
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        Icons.Default.CompareArrows,
                                        contentDescription = "Inverter Seleção",
                                        tint = if (uiState.activeSelection.isInverted) OrangeAccent else textColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Inverter",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (uiState.activeSelection.isInverted) OrangeAccent else textColor
                                    )
                                }
                            }
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { viewModel.deleteOutsideSelection() }
                                    .border(1.dp, OrangeAccent.copy(alpha = 0.75f), RoundedCornerShape(8.dp))
                                    .testTag("mobile_delete_outside_btn"),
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
                            IconButton(onClick = { viewModel.flipSelectionH() }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.SwapHoriz, contentDescription = "Espelhar H", tint = textColor, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { viewModel.flipSelectionV() }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.SwapVert, contentDescription = "Espelhar V", tint = textColor, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { viewModel.rotateSelection(-15f) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.RotateLeft, contentDescription = "Girar -15°", tint = textColor, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { viewModel.rotateSelection(15f) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.RotateRight, contentDescription = "Girar +15°", tint = textColor, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { viewModel.scaleSelection(0.85f) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.ZoomOut, contentDescription = "Reduzir Escala", tint = textColor, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { viewModel.scaleSelection(1.15f) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.ZoomIn, contentDescription = "Aumentar Escala", tint = textColor, modifier = Modifier.size(18.dp))
                            }
                            Text(
                                text = "Incl-",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = textColor,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { viewModel.updateSelectionSkew(-0.12f, 0f) }
                                    .padding(horizontal = 6.dp, vertical = 6.dp)
                            )
                            Text(
                                text = "Incl+",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = textColor,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { viewModel.updateSelectionSkew(0.12f, 0f) }
                                    .padding(horizontal = 6.dp, vertical = 6.dp)
                            )
                            Text(
                                text = "${(uiState.activeSelection.opacity * 100f).roundToInt()}%",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = accentColor,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        val nextOp = when {
                                            uiState.activeSelection.opacity > 0.85f -> 0.70f
                                            uiState.activeSelection.opacity > 0.50f -> 0.40f
                                            else -> 1.0f
                                        }
                                        viewModel.updateSelectionOpacity(nextOp)
                                    }
                                    .padding(horizontal = 6.dp, vertical = 6.dp)
                            )
                            IconButton(onClick = { viewModel.bringSelectionForward() }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Trazer para Frente", tint = textColor, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { viewModel.sendSelectionBackward() }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Enviar para Trás", tint = textColor, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = {
                                viewModel.copySelection()
                                Toast.makeText(context, "Seleção copiada!", Toast.LENGTH_SHORT).show()
                            }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copiar", tint = textColor, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = {
                                viewModel.pasteSelection()
                                Toast.makeText(context, "Colado!", Toast.LENGTH_SHORT).show()
                            }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.ContentPaste, contentDescription = "Colar", tint = textColor, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { viewModel.fillSelectionWithCurrentColor() }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.FormatPaint, contentDescription = "Preencher", tint = accentColor, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { viewModel.deleteSelection() }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "Apagar Dentro", tint = NeonPink, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { viewModel.applySelectionTransform() }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Check, contentDescription = "Concluir", tint = NeonGreen, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                // Floating Mobile Video Transform HUD (when Transformar Vídeo mode is active)
                val activeVideoAsset = uiState.project.mediaAssets.firstOrNull { it.type == "video" || it.type == "gif" }
                if (!uiState.isCameraTimelineOpen && uiState.isVideoTransformMode && activeVideoAsset != null && !uiState.isZenModeActive) {
                    Surface(
                        modifier = Modifier
                            .shadow(8.dp, RoundedCornerShape(14.dp))
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.5.dp, OrangeAccent, RoundedCornerShape(14.dp))
                            .testTag("mobile_video_transform_hud"),
                        color = panelColor.copy(alpha = 0.96f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Default.OpenWith, contentDescription = null, tint = OrangeAccent, modifier = Modifier.size(14.dp))
                            IconButton(onClick = { viewModel.scaleVideoAsset(activeVideoAsset.id, 0.9) }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Default.ZoomOut, contentDescription = "Reduzir", tint = textColor, modifier = Modifier.size(15.dp))
                            }
                            Text(
                                text = "${activeVideoAsset.scalePercent.toInt()}%",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = textColor
                            )
                            IconButton(onClick = { viewModel.scaleVideoAsset(activeVideoAsset.id, 1.1) }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Default.ZoomIn, contentDescription = "Ampliar", tint = textColor, modifier = Modifier.size(15.dp))
                            }
                            IconButton(onClick = { viewModel.rotateVideoAsset(activeVideoAsset.id, -5.0) }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Default.RotateLeft, contentDescription = "Girar -5°", tint = textColor, modifier = Modifier.size(15.dp))
                            }
                            Text(
                                text = "${activeVideoAsset.rotationDegrees.roundToInt()}°",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = textColor
                            )
                            IconButton(onClick = { viewModel.rotateVideoAsset(activeVideoAsset.id, 5.0) }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Default.RotateRight, contentDescription = "Girar +5°", tint = textColor, modifier = Modifier.size(15.dp))
                            }
                            IconButton(onClick = { viewModel.resetVideoTransform(activeVideoAsset.id) }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Default.RestartAlt, contentDescription = "Resetar", tint = textColor, modifier = Modifier.size(15.dp))
                            }
                            IconButton(onClick = { viewModel.setVideoTransformMode(false) }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Default.Check, contentDescription = "Concluir", tint = NeonGreen, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                val activeLayerImageTarget = if (!uiState.activeTargetIsFrameLocalLayer) {
                    uiState.project.frames.getOrNull(uiState.currentFrameIndex)?.layers?.getOrNull(uiState.activeLayerIndex)
                } else null
                val activeLayerImgAttachment = activeLayerImageTarget?.imageAttachment
                if (!uiState.isCameraTimelineOpen && activeLayerImageTarget != null && activeLayerImgAttachment != null && !uiState.isZenModeActive) {
                    TimelineLayerImageTransformHud(
                        layerName = activeLayerImageTarget.name,
                        attachment = activeLayerImgAttachment,
                        theme = currentTheme,
                        onNudge = { dx, dy ->
                            viewModel.updateLayerImageTransform(uiState.activeLayerIndex, offsetXDelta = dx, offsetYDelta = dy)
                        },
                        onScaleChange = { sc ->
                            viewModel.updateLayerImageTransform(uiState.activeLayerIndex, scalePercent = sc)
                        },
                        onRotationChange = { rot ->
                            viewModel.updateLayerImageTransform(uiState.activeLayerIndex, rotationDegrees = rot)
                        },
                        onOpacityChange = { op ->
                            viewModel.setLayerImageOpacity(uiState.activeLayerIndex, op)
                        },
                        onReset = {
                            viewModel.resetLayerImageTransform(uiState.activeLayerIndex)
                        }
                    )
                }

                if (uiState.referenceImage.isVisible && !uiState.isZenModeActive) {
                    FloatingReferenceControlsBar(
                        refState = uiState.referenceImage,
                        theme = currentTheme,
                        onToggleLock = { viewModel.toggleFloatingReferenceLock() },
                        onToggleZOrder = { viewModel.toggleFloatingReferenceZOrder() },
                        onChangeOpacity = { viewModel.setFloatingReferenceOpacity(it) },
                        onZoomStep = { step ->
                            viewModel.updateFloatingReferenceScale(uiState.referenceImage.scale + step)
                        },
                        onRotateStep = { deg -> viewModel.rotateFloatingReference(deg) },
                        onScaleChange = { viewModel.setFloatingReferenceScaleDirect(it) },
                        onRotationChange = { viewModel.setFloatingReferenceRotationDirect(it) },
                        onResetTransform = { viewModel.resetFloatingReferenceTransform() },
                        onDeleteWindow = { viewModel.clearReferenceImage() }
                    )
                }

                // Procreate-style Krita Brush Library Drawer (12 Native + Imported .kpp/.bundle)
                ProcreateBrushPickerSheet(
                    visible = showProcreateBrushes && !uiState.isZenModeActive && !uiState.isCameraTimelineOpen,
                    activePreset = uiState.activeBrushPreset,
                    brushSize = if (uiState.selectedTool == ToolType.ERASER) uiState.eraserSize else uiState.brushSize,
                    brushOpacity = uiState.brushOpacity,
                    importedBrushes = uiState.importedKritaBrushes,
                    theme = currentTheme,
                    onSelectPreset = { viewModel.selectBrushPreset(it) },
                    onChangeSize = { size ->
                        if (uiState.selectedTool == ToolType.ERASER) viewModel.setEraserSize(size)
                        else viewModel.setBrushSize(size)
                    },
                    onChangeOpacity = { viewModel.setBrushOpacity(it) },
                    onRequestImportKrita = { kritaBrushPicker.launch(arrayOf("*/*")) },
                    onDeleteImportedBrush = { viewModel.deleteImportedKritaBrush(context, it) },
                    onDismiss = { showProcreateBrushes = false },
                    onOpenBrushStudio = {
                        viewModel.toggleBrushStudio()
                        showProcreateBrushes = false
                    },
                    selectedTool = uiState.selectedTool,
                    onSelectTool = { viewModel.selectTool(it) },
                    nativeBrushes = uiState.nativeBrushPresets,
                    isMultiplayerActive = uiState.multiplayerRole != com.example.model.MultiplayerRole.NONE,
                    onShareActiveBrushLan = { viewModel.forceShareActiveBrush() }
                )
            }

            // Floating Left Toolbox Palette OR Camera Mode Dedicated Toolbar
            if ((!uiState.isZenModeActive || !uiState.preferences.zenModeSettings.hideToolbar) &&
                !uiState.isStudio3DSplitNodesOpen && !uiState.isStudio3DUvPaintScreenOpen && !uiState.isStudio3DUvEditorOpen
            ) {
                if (uiState.isCameraTimelineOpen) {
                    CameraSideToolbar(
                        selectedAction = uiState.cameraToolAction,
                        is3DMode = uiState.project.camera3D.cameraMode == CameraMode.MODE_3D,
                        isSideView3D = uiState.isCameraSideView3D,
                        showCaptureFrame = uiState.project.camera3D.showCaptureFrame,
                        theme = currentTheme,
                        onSelectAction = { viewModel.setCameraToolAction(it) },
                        onAddOrUpdateKeyframe = { viewModel.addOrUpdateCameraKeyframeAtCurrentFrame(null) },
                        onConnectTwoKeyframes = { viewModel.connectTwoCameraKeyframes() },
                        onToggleCaptureFrame = { viewModel.toggleCameraShowCaptureFrame() },
                        onToggleSideView3D = { viewModel.toggleCameraSideView3D() },
                        onResetCurrentKeyframe = { viewModel.resetCameraAtCurrentFrame() },
                        onCloseCameraMode = { viewModel.closeCameraTimeline() },
                        cameraViewportNavTarget = uiState.cameraViewportNavTarget,
                        onToggleViewportNavTarget = { viewModel.toggleCameraViewportNavTarget() },
                        onFocusSelected = { viewModel.focusSelectedStageTarget() },
                        canUndo = uiState.canUndo,
                        canRedo = uiState.canRedo,
                        onUndo = { viewModel.undo() },
                        onRedo = { viewModel.redo() },
                        isThreeWheels3DOpen = uiState.isStudio3DThreeWheelsOpen,
                        onToggleThreeWheels3D = { viewModel.toggleStudio3DThreeWheels() },
                        isSplitNodesOpen = uiState.isStudio3DSplitNodesOpen,
                        onToggleSplitNodes = { viewModel.toggleStudio3DSplitNodes() },
                        isUvEditorOpen = uiState.isStudio3DUvEditorOpen,
                        onOpenUvEditor = { viewModel.openStudio3DUvEditor() },
                        isOutlinerOpen = uiState.isStudio3DOutlinerOpen,
                        onToggleOutliner = { viewModel.toggleStudio3DOutliner() },
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 8.dp)
                    )
                } else {
                    ToolboxPalette(
                        selectedTool = uiState.selectedTool,
                        currentColor = uiState.currentColor,
                        brushSize = uiState.brushSize,
                        isStylusOnlyMode = uiState.isStylusOnlyMode,
                        canUndo = uiState.canUndo,
                        canRedo = uiState.canRedo,
                        onSelectTool = { viewModel.selectTool(it) },
                        onChangeBrushSize = { viewModel.setBrushSize(it) },
                        onOpenColorPicker = { viewModel.openDialog(EditorDialog.COLOR_PICKER) },
                        onToggleStylusOnly = { viewModel.setStylusOnlyMode(!uiState.isStylusOnlyMode) },
                        onUndo = { viewModel.undo() },
                        onRedo = { viewModel.redo() },
                        onResetZoom = { viewModel.resetCanvasTransform() },
                        theme = currentTheme,
                        eraserUsesPressure = uiState.preferences.eraserUsesPressure,
                        onToggleEraserPressure = { viewModel.setEraserUsesPressure(!uiState.preferences.eraserUsesPressure) },
                        eraserPresetId = uiState.preferences.eraserBrushPresetId,
                        onSelectEraserPreset = { viewModel.setEraserBrushPresetId(it) },
                        isExtraToolsOpen = showExtraToolsMenu,
                        onToggleExtraTools = { showExtraToolsMenu = !showExtraToolsMenu },
                        onOpenBrushStudio = { viewModel.toggleBrushStudio() },
                        eraserSize = uiState.eraserSize,
                        onChangeEraserSize = { viewModel.setEraserSize(it) },
                        stabilizerLevel = uiState.project.stabilizerLevel,
                        onChangeStabilizerLevel = { viewModel.setAnimationStabilizerLevel(it) },
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 8.dp)
                    )
                }
            }

            // Floating Mobile Brush Studio Configurator Drawer
            BrushStudioDrawer(
                visible = uiState.isBrushStudioOpen && !showExtraToolsMenu && !uiState.isZenModeActive && !uiState.isCameraTimelineOpen,
                activePreset = uiState.activeBrushPreset,
                nativePresets = uiState.nativeBrushPresets,
                importedPresets = uiState.importedKritaBrushes,
                theme = currentTheme,
                onSelectPreset = { viewModel.selectBrushPreset(it) },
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
                stabilizerLevel = uiState.project.stabilizerLevel,
                onChangeStabilizerLevel = { viewModel.setAnimationStabilizerLevel(it) },
                troinhaPresets = uiState.troinhaPresets,
                bobPresets = uiState.bobPresets,
                onSaveTroinhaPreset = { name, sz, op, params, keyCode, ctrl, shift ->
                    val saved = viewModel.saveTroinhaPreset(context, name, sz, op, params, keyCode, ctrl, shift)
                    if (!saved) {
                        android.widget.Toast.makeText(context, "Limite de 10 presets Troinha atingido!", android.widget.Toast.LENGTH_SHORT).show()
                    }
                },
                onDeleteTroinhaPreset = { id -> viewModel.deleteTroinhaPreset(context, id) },
                onSelectTroinhaPreset = { p -> viewModel.selectTroinhaPreset(p) },
                onSaveBobPreset = { name, sz, op, params ->
                    val saved = viewModel.saveBobPreset(context, name, sz, op, params)
                    if (!saved) {
                        android.widget.Toast.makeText(context, "Limite de 10 presets Bob atingido!", android.widget.Toast.LENGTH_SHORT).show()
                    }
                },
                onDeleteBobPreset = { id -> viewModel.deleteBobPreset(context, id) },
                onSelectBobPreset = { p -> viewModel.selectBobPreset(p) },
                onRandomizeTroinha = { p -> viewModel.randomizeTroinhaMechanics(p) },
                isMultiplayerActive = uiState.multiplayerRole != com.example.model.MultiplayerRole.NONE,
                onShareBrushLan = { viewModel.forceShareActiveBrush() },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 58.dp)
            )

            // Extra Tools Floating Menu anchored cleanly next to the Left Toolbox Palette (houses migrated Top Bar actions)
            ExtraToolsFloatingMenu(
                visible = showExtraToolsMenu,
                onionSkinEnabled = uiState.onionSkinEnabled,
                mirrorHorizontal = uiState.mirrorCanvasHorizontal,
                isStylusOnlyMode = uiState.isStylusOnlyMode,
                theme = currentTheme,
                onDismiss = { showExtraToolsMenu = false },
                onOpenLayers = { viewModel.openDialog(EditorDialog.LAYERS) },
                onOpenFrameLayers = { viewModel.openFrameLayersPanel() },
                onToggleOnionSkin = { viewModel.toggleOnionSkin() },
                onToggleMirror = { viewModel.toggleMirrorCanvasHorizontal() },
                onPickReferenceImage = { imagePicker.launch("image/*") },
                onCopySelection = { viewModel.copySelection() },
                onPasteSelection = { viewModel.pasteSelection() },
                onToggleStylusOnly = { viewModel.setStylusOnlyMode(!uiState.isStylusOnlyMode) },
                onResetCamera = { viewModel.resetCanvasTransform() },
                onClearFrame = { viewModel.clearCurrentFrame() },
                onOpenProjectSettings = { viewModel.openDialog(EditorDialog.PROJECT_SETTINGS) },
                isVideoTransformMode = uiState.isVideoTransformMode,
                onToggleVideoTransformMode = { viewModel.toggleVideoTransformMode() },
                isZenModeActive = uiState.isZenModeActive,
                onToggleZenMode = { viewModel.toggleZenMode() },
                onSaveProject = {
                    if (uiState.multiplayerRole == MultiplayerRole.CLIENT) {
                        Toast.makeText(context, "Visitante: arquivo salvo apenas no dono da sala!", Toast.LENGTH_SHORT).show()
                    } else {
                        viewModel.saveCurrentProject(context)
                        Toast.makeText(context, "Projeto Salvo!", Toast.LENGTH_SHORT).show()
                    }
                },
                onExportProject = { viewModel.openDialog(EditorDialog.EXPORT) },
                onOpenNetworkStudio = { viewModel.navigateTo(AppScreen.NETWORK_STUDIO) },
                onSwitchUiMode = { viewModel.setUiMode(AppUiMode.PC) },
                switchUiModeLabel = "Modo PC Desktop",
                switchUiModeIcon = Icons.Default.DesktopWindows,
                onOpenAppSettings = { viewModel.navigateTo(AppScreen.SETTINGS) },
                onNavigateBackHome = {
                    if (uiState.multiplayerRole == MultiplayerRole.CLIENT) {
                        viewModel.leaveRemoteSessionAsVisitor(context, AppScreen.HOME)
                    } else {
                        viewModel.navigateTo(AppScreen.HOME)
                    }
                },
                gridRulerSettings = uiState.gridRulerSettings,
                onToggleGridRuler = { viewModel.toggleGridRuler() },
                onUpdateGridRulerSettings = { viewModel.updateGridRulerSettings(it) },
                perspectiveRulerSettings = uiState.perspectiveRulerSettings,
                onTogglePerspectiveRuler = { viewModel.togglePerspectiveRuler() },
                onUpdatePerspectiveRulerSettings = { viewModel.updatePerspectiveRulerSettings(it) },
                onionSkinOpacity = uiState.project.onionSkin.opacity,
                onChangeOnionSkinOpacity = { viewModel.setOnionSkinOpacity(it) },
                onOpenPaletteTray = { viewModel.openPaletteTray() },
                isQuickPaletteOpen = uiState.isQuickPaletteOpen,
                onToggleQuickPalette = { viewModel.toggleQuickPalette() },
                onOpenCameraTimeline = { viewModel.toggleCameraTimeline() },
                isCameraTimelineOpen = uiState.isCameraTimelineOpen,
                show3DInCanvas = uiState.project.canvasBackground.show3DInCanvas,
                canvas3DRenderMode = uiState.project.canvasBackground.canvas3DRenderMode,
                onToggleShow3DInCanvas = { viewModel.toggleShow3DInCanvas() },
                onSelectCanvas3DRenderMode = { viewModel.setCanvas3DBackgroundRenderMode(it) },
                symbolCount = uiState.project.symbols.size,
                onOpenSymbolLibrary = { viewModel.setSymbolLibraryOpen(true) },
                isProStudioActive = showProStudioSheet || proBundle.symmetry.mode != Symmetry2DMode.OFF,
                onOpenProStudio = { showProStudioSheet = true },
                onOpenProQuickSearch = { showProQuickSearch = true },
                onOpenWorkspaceTheme = { showWorkspaceThemeDialog = true },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 58.dp)
            )

            // Popover Flutuante Config. Balde (Expandir px + Pintar por baixo + Camadas Referência)
            if (!uiState.isCameraTimelineOpen && uiState.showBucketConfig && !uiState.isZenModeActive) {
                val currFrameBucket = uiState.project.frames.getOrNull(uiState.currentFrameIndex)
                BucketConfigPopover(
                    config = uiState.bucketConfig,
                    frameLayers = currFrameBucket?.layers ?: emptyList(),
                    localLayers = currFrameBucket?.localLayers ?: emptyList(),
                    panelColor = panelColor,
                    accentColor = accentColor,
                    textColor = textColor,
                    onUpdateConfig = { viewModel.updateBucketConfig(it) },
                    onToggleTimelineLayerReference = { viewModel.toggleTimelineLayerBucketReference(it) },
                    onToggleLocalLayerReference = { viewModel.toggleFrameLocalLayerBucketReference(it) },
                    onCreateBucketLayer = { viewModel.addBucketLayer(insertBelowActive = true) },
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

            if (!uiState.isCameraTimelineOpen && uiState.bucketConfig.isTextureMeshEditActive && !uiState.isZenModeActive) {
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
                        .padding(bottom = 12.dp)
                )
            }

            // Clean quick trigger for Animation 2D Free Text & Speech Balloons (no cluttered bars)
            val hasSelectedAnimText = uiState.animSelectedBalloonId != null || uiState.animSelectedLooseTextId != null
            if (!uiState.isCameraTimelineOpen && !uiState.isZenModeActive &&
                (uiState.selectedTool == ToolType.TEXT || (uiState.selectedTool == ToolType.SELECTION_ARROW && hasSelectedAnimText))
            ) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!hasSelectedAnimText) {
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(22.dp))
                                .clickable {
                                    viewModel.createAnimationFreeLooseTextQuick(
                                        uiState.project.resolution.width * 0.5f,
                                        uiState.project.resolution.height * 0.35f
                                    )
                                }
                                .border(1.2.dp, OrangeAccent, RoundedCornerShape(22.dp))
                                .shadow(8.dp, RoundedCornerShape(22.dp))
                                .testTag("anim_quick_free_text_btn"),
                            color = panelColor.copy(alpha = 0.95f)
                        ) {
                            Text(
                                text = "+ Texto Livre",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = OrangeAccent,
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp)
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(22.dp))
                            .clickable {
                                pendingAnimTextCenter = Pair(
                                    uiState.project.resolution.width * 0.5f,
                                    uiState.project.resolution.height * 0.35f
                                )
                                showAnimTextDialog = true
                            }
                            .border(1.2.dp, accentColor, RoundedCornerShape(22.dp))
                            .shadow(8.dp, RoundedCornerShape(22.dp))
                            .testTag("anim_open_text_editor_btn"),
                        color = panelColor.copy(alpha = 0.95f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.TextFields,
                                contentDescription = strings.toolTextLabel,
                                tint = accentColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (hasSelectedAnimText) "Editar Texto" else "Configurar ${strings.toolTextLabel}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = textColor
                            )
                        }
                    }
                }
            }

            // Floating 2D Skeletal Rigging / Bendy-Bones / Weight Paint Heatmap Inspector
            if (!uiState.isCameraTimelineOpen && uiState.selectedTool == ToolType.RIG_BONES && !uiState.isZenModeActive) {
                RigInspectorOverlay(
                    rigSetups = uiState.project.rigSetups,
                    selectedRigId = uiState.selectedRigId,
                    selectedBoneId = uiState.selectedBoneId,
                    currentTick = uiState.currentTimelineTick,
                    symbols = uiState.project.symbols,
                    selectedSymbolInstanceId = uiState.selectedSymbolInstanceId,
                    isWeightPaintMode = uiState.isWeightPaintMode,
                    weightBrushValue = uiState.weightPaintBrushValue,
                    weightBrushRadius = uiState.weightPaintBrushRadius,
                    theme = currentTheme,
                    onSelectRig = { viewModel.selectRig(it) },
                    onCreateAutoMesh = {
                        viewModel.createAutoMeshForTarget(
                            ownerSymbolInstanceId = uiState.selectedSymbolInstanceId
                        )
                    },
                    onAddChildBone = { rigId, parentBone ->
                        val hX = parentBone?.tailX ?: (uiState.project.resolution.width * 0.5f)
                        val hY = parentBone?.tailY ?: (uiState.project.resolution.height * 0.45f)
                        val rigCount = uiState.project.rigSetups.firstOrNull { it.id == rigId }?.bones?.size ?: 1
                        viewModel.addRigBone(
                            rigId = rigId,
                            name = "Osso ${rigCount + 1}",
                            headX = hX,
                            headY = hY,
                            tailX = hX + 90f,
                            tailY = hY + 45f,
                            parentBoneId = parentBone?.id,
                            attachedLayerId = parentBone?.attachedLayerId,
                            attachedSymbolInstanceId = parentBone?.attachedSymbolInstanceId
                        )
                    },
                    onAddPin = { rigId, meshId ->
                        val mesh = uiState.project.rigSetups.firstOrNull { it.id == rigId }
                            ?.meshes?.firstOrNull { it.id == meshId }
                        val cx = mesh?.vertices?.map { it.x }?.average()?.toFloat()
                            ?: (uiState.project.resolution.width * 0.5f)
                        val cy = mesh?.vertices?.map { it.y }?.average()?.toFloat()
                            ?: (uiState.project.resolution.height * 0.5f)
                        val offset = (mesh?.pins?.size ?: 0) * 24f
                        viewModel.addRigPin(rigId, meshId, cx + offset, cy)
                    },
                    onSetCurvature = { rigId, boneId, curv ->
                        viewModel.setBoneCurvature(rigId, boneId, curv, uiState.currentTimelineTick)
                    },
                    onSetInterpolationCurve = { rigId, boneId, curve ->
                        val rig = uiState.project.rigSetups.firstOrNull { it.id == rigId }
                        val bone = rig?.bones?.firstOrNull { it.id == boneId }
                        val kf = rig?.tracks?.firstOrNull { it.boneId == boneId }
                            ?.keyframes?.firstOrNull { it.tick == uiState.currentTimelineTick }
                        viewModel.moveOrPoseBoneAtTick(
                            rigId = rigId,
                            boneId = boneId,
                            tick = uiState.currentTimelineTick,
                            offsetX = kf?.offsetX ?: 0f,
                            offsetY = kf?.offsetY ?: 0f,
                            rotationDeg = kf?.rotationDeg ?: 0f,
                            curvature = kf?.curvature ?: bone?.curvature ?: 0f,
                            curveType = curve
                        )
                    },
                    onToggleWeightPaint = { viewModel.setWeightPaintMode(it) },
                    onChangeWeightBrush = { v, r -> viewModel.setWeightPaintBrush(v, r) },
                    onResetWeights = { rigId, meshId -> viewModel.resetBoneWeightsToAuto(rigId, meshId) },
                    onSwapBoneSymbol = { rigId, boneId, symId ->
                        viewModel.swapBoneSymbolAtFrame(rigId, boneId, uiState.currentTimelineTick, symId)
                    },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 10.dp)
                )
            }

            // Janela Flutuante de Palheta Rápida (Já Escolhida, Arrastável e com Cadeado)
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

            // Painel Flutuante de Subcamadas Isoladas por Quadro ("Camadas do Quadro")
            val currFrameObj = uiState.project.frames.getOrNull(uiState.currentFrameIndex)
            val activeTimelineLayerName = currFrameObj?.layers?.getOrNull(uiState.activeLayerIndex)?.name ?: "Camada Principal"
            FrameLayersFloatingPanel(
                visible = uiState.isFrameLayersPanelOpen && !uiState.isZenModeActive,
                currentFrameIndex = uiState.currentFrameIndex,
                localLayers = currFrameObj?.localLayers ?: emptyList(),
                activeLocalLayerIndex = uiState.activeLocalLayerIndex,
                activeTargetIsFrameLocalLayer = uiState.activeTargetIsFrameLocalLayer,
                activeTimelineLayerName = activeTimelineLayerName,
                theme = currentTheme,
                onClose = { viewModel.closeFrameLayersPanel() },
                onSelectLocalLayer = { viewModel.selectFrameLocalLayer(it) },
                onUseTimelineLayerTarget = { viewModel.useTimelineLayerTarget() },
                onAddLocalLayer = { viewModel.addFrameLocalLayer() },
                onDeleteLocalLayer = { viewModel.deleteFrameLocalLayer(it) },
                onRenameLocalLayer = { idx, newName -> viewModel.renameFrameLocalLayer(idx, newName) },
                onMoveLocalLayerUp = { viewModel.moveFrameLocalLayerUp(it) },
                onMoveLocalLayerDown = { viewModel.moveFrameLocalLayerDown(it) },
                onToggleVisibility = { viewModel.toggleFrameLocalLayerVisibility(it) },
                onToggleLock = { viewModel.toggleFrameLocalLayerLock(it) },
                onChangeOpacity = { idx, op -> viewModel.setFrameLocalLayerOpacity(idx, op) },
                onChangeBlendEffect = { idx, eff -> viewModel.setFrameLocalLayerBlendEffect(idx, eff) },
                onToggleClippingMask = { viewModel.toggleFrameLocalLayerClippingMask(it) },
                onAddBucketLayer = { viewModel.addFrameLocalBucketLayer() },
                onToggleBucketReference = { viewModel.toggleFrameLocalLayerBucketReference(it) },
                onSelectBucketTargetLayer = { viewModel.setActiveBucketTargetLayer(it) },
                onSetLocalLayerPlacement = { idx, below -> viewModel.setFrameLocalLayerPlacement(idx, below) },
                onDuplicateLocalLayer = { viewModel.duplicateFrameLocalLayer(it) },
                onInvertLocalLayersOrder = { viewModel.invertFrameLocalLayersOrder() },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 10.dp)
            )


            // Floating Mobile Zen / Focus Mode Exit Pill
            if (uiState.isZenModeActive) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 10.dp, end = 12.dp)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { viewModel.setZenModeActive(false) }
                        .border(1.dp, accentColor, RoundedCornerShape(20.dp))
                        .shadow(8.dp, RoundedCornerShape(20.dp))
                        .testTag("mobile_exit_zen_btn"),
                    color = panelColor.copy(alpha = 0.94f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.FullscreenExit,
                            contentDescription = "Sair do Modo Foco",
                            tint = accentColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Sair do Foco",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                    }
                }
            }
            // Estúdio 3D: 3 Rodas (Textura & UV, Shader & Luz, Pintura 3D), Outliner, Janela UV & Nodes Split-Screen
            if (uiState.isCameraTimelineOpen && !uiState.isZenModeActive) {
                AnimationEditorStudio3DOverlays(
                    uiState = uiState,
                    viewModel = viewModel,
                    currentTheme = currentTheme,
                    panelColor = panelColor,
                    textColor = textColor,
                    activeBrushParamsJson = activeBrushParamsJson,
                    onPickTextureImage = { objId, slotIdx ->
                        pendingTexObjId = objId
                        pendingTexSlotIdx = slotIdx
                        studio3DTexturePicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onRequestImport3D = { scene3DPicker.launch(arrayOf("*/*")) },
                    onExportObjectZip = { obj ->
                        pendingExportObjId = obj.id
                        export3DObjLauncher.launch("${obj.name.ifBlank { "modelo_3d" }}.zip")
                    },
                    onRequestImportKrita = { kritaBrushPicker.launch(arrayOf("*/*")) }
                )
            }
        }
    }

    QuickCopyPasteGestureMenu(
        visible = uiState.isQuickGestureMenuOpen,
        theme = currentTheme,
        hasActiveSelection = uiState.activeSelection.isActive,
        onDismiss = { viewModel.closeQuickGestureMenu() },
        onCopySelection = { viewModel.copySelection() },
        onCutSelection = {
            viewModel.copySelection()
            viewModel.deleteSelection()
        },
        onPasteSelection = { viewModel.pasteSelection() },
        onClearLayer = { viewModel.clearActiveLayer() },
        onUndo = { viewModel.undo() },
        onRedo = { viewModel.redo() }
    )

    // Modal Dialogs
    when (uiState.activeDialog) {
        EditorDialog.LAYERS -> {
            LayersBottomSheet(
                layers = uiState.project.frames.getOrNull(uiState.currentFrameIndex)?.layers ?: emptyList(),
                activeLayerIndex = uiState.activeLayerIndex,
                mediaAssets = uiState.project.mediaAssets,
                onSelectLayer = { viewModel.setActiveLayer(it) },
                onAddLayer = { viewModel.addLayer() },
                onDeleteActiveLayer = { viewModel.deleteActiveLayer() },
                onToggleVisibility = { viewModel.toggleLayerVisibility(it) },
                onToggleLock = { viewModel.toggleLayerLock(it) },
                onChangeOpacity = { idx, op -> viewModel.setLayerOpacity(idx, op) },
                onImportAudio = { audioPicker.launch("audio/*") },
                onImportVideo = { videoPicker.launch("video/*") },
                onRemoveAsset = { viewModel.deleteMediaAsset(it) },
                onToggleAudioMute = { viewModel.toggleAudioMute(it) },
                onSetAudioVolume = { id, vol -> viewModel.setAudioVolume(id, vol) },
                onUpdateAssetOpacity = { id, op -> viewModel.updateSpecialAssetOpacity(id, op) },
                onUpdateAssetScale = { id, sc -> viewModel.updateSpecialAssetScale(id, sc) },
                onResetAssetTransform = { viewModel.resetSpecialAssetTransform(it) },
                onToggleVideoTransformMode = { viewModel.toggleVideoTransformMode() },
                onMoveLayerUp = { viewModel.moveLayerUp(it) },
                onMoveLayerDown = { viewModel.moveLayerDown(it) },
                onAddBucketLayer = { viewModel.addBucketLayer(insertBelowActive = true) },
                onSelectBucketTargetLayer = { viewModel.setActiveBucketTargetLayer(it) },
                onToggleBucketReference = { viewModel.toggleTimelineLayerBucketReference(it) },
                onDuplicateLayer = { viewModel.duplicateLayer(it) },
                onInvertLayersOrder = { viewModel.invertLayersOrder() },
                onToggleClippingMask = { viewModel.toggleLayerClippingMask(it) },
                onSetLayerGroup = { idx, name -> viewModel.setLayerGroup(idx, name) },
                onOpenPaperBackground = {
                    viewModel.closeDialog()
                    showPaperBgDialog = true
                },
                onDismiss = { viewModel.closeDialog() }
            )
        }
        EditorDialog.COLOR_PICKER -> {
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
        EditorDialog.EXPORT -> {
            ExportDialog(
                exportState = uiState.exportState,
                onExportMp4 = { viewModel.exportToMp4(context) },
                onExportWebm = { viewModel.exportToWebm(context) },
                onExportGif = { viewModel.exportToGif(context) },
                onExportSpriteSheet = { viewModel.exportToSpriteSheet(context) },
                onExportPngFrame = { viewModel.exportCurrentFramePng(context) },
                onExportFramePackZip = { viewModel.exportFramePackZip(context) },
                onExportTiffPackZip = { viewModel.exportFramePackZip(context, asTiff = true) },
                onExportProjectFile = { viewModel.exportProjectFile(context) },
                onDismissState = { viewModel.dismissExportState() },
                onClose = {
                    viewModel.dismissExportState()
                    viewModel.closeDialog()
                },
                cameraEnabled = uiState.project.camera3D.isEnabled,
                cameraCropOnly = uiState.exportCameraCropOnly,
                onToggleCameraCropOnly = { viewModel.setExportCameraCropOnly(it) },
                renderEnhancement = uiState.project.renderEnhancement,
                onApplyRenderEnhancement = { w, h, aa, interp ->
                    viewModel.applyRenderEnhancement(w, h, aa, interp)
                },
                onResetRenderEnhancement = { viewModel.resetRenderEnhancement() },
                exportSettings = uiState.exportSettings,
                projectWidth = uiState.project.resolution.width,
                projectHeight = uiState.project.resolution.height,
                cameraWidth = uiState.project.camera3D.captureWidth,
                cameraHeight = uiState.project.camera3D.captureHeight,
                projectFps = uiState.project.fps,
                hasAudioTracks = uiState.project.mediaAssets.any { it.type == "audio" },
                isExportRendering = uiState.isExportRendering,
                fallbackNotice = uiState.exportFallbackNotice,
                onUpdateExportSettings = { viewModel.updateExportSettings(it) },
                onApplyWebPreset = { viewModel.applyExportWebPreset(it) },
                onRenderExport = { viewModel.startRenderExport(context) },
                onCancelExport = { viewModel.cancelRenderExport() }
            )
        }
        EditorDialog.PROJECT_SETTINGS -> {
            ProjectSettingsDialog(
                project = uiState.project,
                savedCustomResolutions = uiState.preferences.savedCustomResolutions,
                onSaveCustomResolution = { n, w, h -> viewModel.saveCustomResolution(n, w, h) },
                onDeleteCustomResolution = { viewModel.deleteCustomResolution(it) },
                onUpdateProjectName = { viewModel.setProjectName(it) },
                onUpdateResolution = { viewModel.setResolution(it) },
                onUpdateFps = { viewModel.setFps(it) },
                onUpdateOnionSkin = { viewModel.updateOnionSkinSettings(it) },
                onClose = { viewModel.closeDialog() }
            )
        }
        EditorDialog.PROJECTS_LIST -> {
            ProjectsListDialog(
                savedCustomResolutions = uiState.preferences.savedCustomResolutions,
                onSaveCustomResolution = { n, w, h -> viewModel.saveCustomResolution(n, w, h) },
                onDeleteCustomResolution = { viewModel.deleteCustomResolution(it) },
                onNewProject = { name, res, fps ->
                    viewModel.loadNewEmptyProject(name, res, fps)
                },
                onLoadDemo = {
                    viewModel.loadDemoProject()
                },
                onPickProjectFile = {
                    projectFilePicker.launch(arrayOf("application/json", "*/*"))
                },
                onPickReferenceImage = {
                    imagePicker.launch("image/*")
                },
                onClose = { viewModel.closeDialog() }
            )
        }
        else -> { /* No dialog active */ }
    }

    ReferenceImageChoiceDialog(
        pendingUri = uiState.pendingReferenceImageUri,
        theme = currentTheme,
        onChooseTimelineLayer = { uri ->
            viewModel.applyPickedImageAsTimelineLayer(context, uri)
        },
        onChooseFloatingWindow = { uri ->
            viewModel.applyPickedImageAsFloatingWindow(context, uri)
        },
        onDismiss = { viewModel.dismissReferenceImageChoice() }
    )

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
                viewModel.startEyedropperFromPaletteTray()
            },
            onOpenColorWheel = {
                viewModel.openColorWheelFromPaletteTray()
            },
            onDismiss = { viewModel.closePaletteTray() }
        )
    }

    if (uiState.isCreateSymbolDialogOpen) {
        val summary = remember(uiState.selectedTimelineFrames, uiState.selectedTimelineLayers, uiState.selectedTimelineCellKeys, uiState.currentFrameIndex) {
            when {
                uiState.selectedTimelineCellKeys.isNotEmpty() -> "${uiState.selectedTimelineCellKeys.size} células selecionadas"
                uiState.selectedTimelineFrames.isNotEmpty() -> "${uiState.selectedTimelineFrames.size} quadro(s) selecionado(s)"
                uiState.selectedTimelineLayers.isNotEmpty() -> "${uiState.selectedTimelineLayers.size} camada(s) inteira(s)"
                else -> "Quadro ${uiState.currentFrameIndex + 1} (camada ativa)"
            }
        }
        CreateSymbolDialog(
            defaultSymbolIndex = uiState.project.symbols.size + 1,
            selectionSummary = summary,
            theme = currentTheme,
            onDismiss = { viewModel.dismissCreateSymbolDialog() },
            onConfirm = { name, behavior, symbolType, regPreset ->
                viewModel.convertSelectionToSymbol(
                    name = name,
                    behavior = behavior,
                    symbolType = symbolType,
                    registrationPreset = regPreset
                )
            }
        )
    }

    if (uiState.isSymbolLibraryOpen) {
        SymbolLibrarySheet(
            symbols = uiState.project.symbols,
            theme = currentTheme,
            currentSymbolTrackIndex = uiState.activeSymbolTrackIndex,
            hasExistingInstances = uiState.project.symbolInstances.isNotEmpty(),
            onDismiss = { viewModel.setSymbolLibraryOpen(false) },
            onPlaceInstance = { symbolId, createNew ->
                viewModel.placeSymbolInstanceFromLibrary(symbolId, createNewSymbolLayer = createNew)
            },
            onDuplicateSymbol = { viewModel.duplicateSymbolDefinition(it) }
        )
    }

    val exportSuccess = uiState.exportState as? ExportState.Success
    if (exportSuccess != null && exportSuccess.filePath.isNotBlank()) {
        PostRenderExportModal(
            filename = exportSuccess.filename,
            message = exportSuccess.message,
            mimeType = exportSuccess.mimeType,
            destinationMode = uiState.exportDestinationMode,
            universalTreeUri = uiState.preferences.universalExportTreeUri,
            projectTreeUri = uiState.project.exportDirectoryUri,
            onSelectDestinationMode = { viewModel.setExportDestinationMode(it) },
            onRequestPickDirectory = { mode ->
                val activeUri = if (mode == ExportDestinationMode.UNIVERSAL) {
                    uiState.preferences.universalExportTreeUri
                } else {
                    uiState.project.exportDirectoryUri
                }
                pendingSafDestMode = mode
                pendingSafSaveAfterPick = if (activeUri.isBlank()) {
                    Triple(mode, exportSuccess.filePath, exportSuccess.mimeType)
                } else {
                    null
                }
                safExportTreePicker.launch(null)
            },
            onSaveToSelectedDirectory = { mode ->
                viewModel.saveExportedFileToSafDirectory(
                    context = context,
                    filePath = exportSuccess.filePath,
                    mimeType = exportSuccess.mimeType,
                    mode = mode
                )
            },
            onShareFile = {
                viewModel.shareExportedFile(context, exportSuccess.filePath, exportSuccess.mimeType)
            },
            onClose = { viewModel.dismissExportState() }
        )
    }

    if (showPaperBgDialog) {
        PaperBackgroundDialog(
            initialBackground = uiState.project.canvasBackground,
            onApply = { updatedBg -> viewModel.updateCanvasBackground(updatedBg) },
            onPickImageUri = { uri -> viewModel.importPickedBackgroundImage(context, uri, isManga = false) },
            onDismiss = { showPaperBgDialog = false }
        )
    }

    if (showAnimTextDialog) {
        val activeFrame = uiState.project.frames.getOrNull(uiState.currentFrameIndex)
        val editingBalloon = activeFrame?.balloons?.firstOrNull { it.id == uiState.animSelectedBalloonId }
        val editingLoose = activeFrame?.looseTexts?.firstOrNull { it.id == uiState.animSelectedLooseTextId }
        MangaTextAndFontsDialog(
            initialBalloon = editingBalloon,
            initialLooseText = editingLoose,
            defaultCenterX = pendingAnimTextCenter.first,
            defaultCenterY = pendingAnimTextCenter.second,
            availableFonts = uiState.mangaAvailableLocalFonts,
            embeddedFonts = uiState.project.embeddedFonts,
            fontsFolderUri = uiState.mangaFontsFolderUri,
            theme = currentTheme,
            onPickFontFile = { animFontPickerLauncher.launch(arrayOf("*/*")) },
            onPickFontsFolder = { animFontsFolderPicker.launch(null) },
            onResetDefaultFontsFolder = { viewModel.setMangaFontsFolderUri(context, null) },
            onSaveBalloon = { balloon ->
                if (editingBalloon != null) {
                    viewModel.updateAnimationBalloon(balloon)
                } else {
                    viewModel.addAnimationBalloon(balloon)
                }
                showAnimTextDialog = false
            },
            onSaveLooseText = { loose ->
                if (editingLoose != null) {
                    viewModel.updateAnimationLooseText(loose)
                } else {
                    viewModel.addAnimationLooseText(loose)
                }
                showAnimTextDialog = false
            },
            onDeleteExisting = if (editingBalloon != null || editingLoose != null) {
                {
                    editingBalloon?.let { viewModel.deleteAnimationBalloon(it.id) }
                    editingLoose?.let { viewModel.deleteAnimationLooseText(it.id) }
                    showAnimTextDialog = false
                }
            } else null,
            onDismiss = { showAnimTextDialog = false }
        )
    }

    if (showProStudioSheet) {
        ProAnimationStudioSheet(
            initialTab = proStudioInitialTab,
            bundle = proBundle,
            deformSettings = deformSettings,
            currentFrameIndex = uiState.currentFrameIndex,
            totalFrames = uiState.project.frames.size.coerceAtLeast(1),
            fps = uiState.project.fps.coerceAtLeast(1),
            assets = proAssets,
            panelColor = panelColor,
            accentColor = accentColor,
            textColor = textColor,
            onUpdateBundle = { updated ->
                proBundle = updated
                val pid = uiState.project.id
                proScope.launch(Dispatchers.IO) {
                    ProAnimationEngine.saveBundle(context, pid, updated)
                }
            },
            onUpdateDeform = { deformSettings = it },
            onApplyLiquifyDemoPass = { tool ->
                val activeStrokes = viewModel.getActiveLayerStrokesForPro()
                if (activeStrokes.isEmpty()) {
                    Toast.makeText(context, "Desenhe traços na camada ativa antes de aplicar $tool.", Toast.LENGTH_SHORT).show()
                } else {
                    val cx = uiState.project.resolution.width * 0.5f
                    val cy = uiState.project.resolution.height * 0.5f
                    val dx = if (tool == com.example.model.CanvasDeformTool.LIQUIFY_PUSH || tool == com.example.model.CanvasDeformTool.SMUDGE) deformSettings.radiusPx * 0.35f else 0f
                    val deformed = ProAnimationEngine.applyLiquifyToStrokes(
                        strokes = activeStrokes,
                        tool = tool,
                        fromX = cx,
                        fromY = cy,
                        toX = cx + dx,
                        toY = cy,
                        radiusPx = deformSettings.radiusPx,
                        strength = deformSettings.strength
                    )
                    viewModel.replaceActiveLayerStrokesForPro(deformed)
                    Toast.makeText(context, "${tool.labelPt} aplicado na camada ativa (Desfazer disponível).", Toast.LENGTH_SHORT).show()
                }
            },
            onRecordedWavReady = { wavFile, cues ->
                viewModel.importAudioFile(context, Uri.fromFile(wavFile))
                val updated = proBundle.copy(lipSyncCues = cues)
                proBundle = updated
                val pid = uiState.project.id
                proScope.launch(Dispatchers.IO) {
                    ProAnimationEngine.saveBundle(context, pid, updated)
                }
                Toast.makeText(context, "Áudio gravado e ${cues.size} visemas aplicados!", Toast.LENGTH_SHORT).show()
            },
            onJumpToFrame = { idx ->
                viewModel.goToFrame(idx.coerceIn(0, (uiState.project.frames.size - 1).coerceAtLeast(0)))
            },
            onSaveCurrentFrameAsAsset = { name, category ->
                val strokes = viewModel.getActiveLayerStrokesForPro()
                if (strokes.isEmpty()) {
                    Toast.makeText(context, "A camada ativa não possui traços para salvar.", Toast.LENGTH_SHORT).show()
                } else {
                    proScope.launch(Dispatchers.IO) {
                        val updated = ProAnimationEngine.saveAsset(context, name, category, strokes)
                        withContext(Dispatchers.Main) {
                            proAssets = updated
                            Toast.makeText(context, "Asset '$name' salvo na biblioteca global!", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            },
            onInsertAssetIntoFrame = { item ->
                val strokes = ProAnimationEngine.deserializeStrokesCompact(item.strokesJson)
                if (strokes.isNotEmpty()) {
                    viewModel.addMultipleStrokesToCurrentLayer(strokes)
                    Toast.makeText(context, "Asset '${item.name}' inserido (${strokes.size} traços).", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Asset vazio ou inválido.", Toast.LENGTH_SHORT).show()
                }
            },
            onDeleteAsset = { assetId ->
                proScope.launch(Dispatchers.IO) {
                    val updated = ProAnimationEngine.deleteAsset(context, assetId)
                    withContext(Dispatchers.Main) {
                        proAssets = updated
                        Toast.makeText(context, "Asset removido.", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onExportSvg = {
                val proj = uiState.project
                val frameIdx = uiState.currentFrameIndex
                proScope.launch(Dispatchers.IO) {
                    val exportDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "exports").apply { mkdirs() }
                    val safeName = proj.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "koda" }
                    val outFile = File(exportDir, "${safeName}_f${frameIdx + 1}.svg")
                    val ok = ProAnimationEngine.exportFrameToSvg(proj, frameIdx, outFile)
                    withContext(Dispatchers.Main) {
                        if (ok) {
                            Toast.makeText(context, "SVG salvo: ${outFile.name}", Toast.LENGTH_LONG).show()
                            viewModel.shareExportedFile(context, outFile.absolutePath, "image/svg+xml")
                        } else {
                            Toast.makeText(context, "Falha ao exportar SVG.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            },
            onExportApng = {
                val proj = uiState.project
                val totalCount = proj.frames.size.coerceAtMost(120)
                val targetFps = proj.fps.coerceIn(1, 60)
                Toast.makeText(context, "Gerando APNG ($totalCount quadros)...", Toast.LENGTH_SHORT).show()
                proScope.launch(Dispatchers.IO) {
                    val rendered = ArrayList<android.graphics.Bitmap>(totalCount)
                    try {
                        for (idx in 0 until totalCount) {
                            viewModel.renderFrameForProExport(idx, maxDim = 960)?.let { rendered.add(it) }
                        }
                        val exportDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "exports").apply { mkdirs() }
                        val safeName = proj.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "koda" }
                        val outFile = File(exportDir, "${safeName}.apng")
                        val ok = ProAnimationEngine.exportFramesToApng(rendered, targetFps, outFile)
                        withContext(Dispatchers.Main) {
                            if (ok) {
                                Toast.makeText(context, "APNG salvo: ${outFile.name}", Toast.LENGTH_LONG).show()
                                viewModel.shareExportedFile(context, outFile.absolutePath, "image/apng")
                            } else {
                                Toast.makeText(context, "Falha ao exportar APNG.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    } finally {
                        rendered.forEach { bmp ->
                            runCatching { com.example.engine.KodanimaBitmapPool.release(bmp) }
                        }
                    }
                }
            },
            onExportBackupZip = {
                val proj = uiState.project
                val snapshot = proBundle
                proScope.launch(Dispatchers.IO) {
                    val exportDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "exports").apply { mkdirs() }
                    val safeName = proj.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "koda" }
                    val outFile = File(exportDir, "${safeName}_backup_pro.zip")
                    val ok = ProAnimationEngine.exportLocalBackupZip(
                        context = context,
                        projectName = proj.name,
                        projectId = proj.id,
                        bundle = snapshot,
                        outFile = outFile
                    )
                    withContext(Dispatchers.Main) {
                        if (ok) {
                            Toast.makeText(context, "Backup ZIP salvo: ${outFile.name}", Toast.LENGTH_LONG).show()
                            viewModel.shareExportedFile(context, outFile.absolutePath, "application/zip")
                        } else {
                            Toast.makeText(context, "Falha ao gerar backup ZIP.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            },
            onRestoreBackupZip = { uri ->
                val pid = uiState.project.id
                proScope.launch(Dispatchers.IO) {
                    val restored = ProAnimationEngine.restoreLocalBackupZip(context, uri)
                    val refreshedAssets = ProAnimationEngine.loadAssets(context)
                    if (restored != null) {
                        ProAnimationEngine.saveBundle(context, pid, restored)
                    }
                    withContext(Dispatchers.Main) {
                        proAssets = refreshedAssets
                        if (restored != null) {
                            proBundle = restored
                            Toast.makeText(context, "Backup ZIP restaurado com sucesso!", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Arquivo ZIP inválido ou sem dados Pro.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            },
            onOpenQuickSearch = {
                showProStudioSheet = false
                showProQuickSearch = true
            },
            onDismiss = { showProStudioSheet = false }
        )
    }

    if (showProQuickSearch) {
        ProQuickSearchAndGuideDialog(
            panelColor = panelColor,
            accentColor = accentColor,
            textColor = textColor,
            onJumpToTab = { tab ->
                proStudioInitialTab = tab
                showProStudioSheet = true
            },
            onDismiss = { showProQuickSearch = false }
        )
    }

    if (showWorkspaceThemeDialog) {
        com.example.ui.components.WorkspaceThemeSwitcherDialog(
            currentTheme = uiState.preferences.workspaceUiTheme,
            onSelectTheme = { viewModel.setWorkspaceUiTheme(it) },
            onDismiss = { showWorkspaceThemeDialog = false }
        )
    }
}

@Composable
private fun BoxScope.AnimationEditorStudio3DOverlays(
    uiState: EditorUiState,
    viewModel: KodanimaViewModel,
    currentTheme: KodanimaTheme,
    panelColor: Color,
    textColor: Color,
    activeBrushParamsJson: String?,
    onPickTextureImage: (String, Int) -> Unit,
    onRequestImport3D: () -> Unit,
    onExportObjectZip: (SceneObject3D) -> Unit,
    onRequestImportKrita: () -> Unit
) {
    val context = LocalContext.current
    val studio3DObjs = uiState.project.camera3D.scene3DObjects
    val selectedStudio3DObj = if (uiState.stageSelection.type == StageTargetType.OBJECT_3D) {
        studio3DObjs.firstOrNull { it.id == uiState.stageSelection.id } ?: studio3DObjs.firstOrNull()
    } else {
        studio3DObjs.firstOrNull()
    }

    if (uiState.isStudio3DThreeWheelsOpen) {
        Studio3DThreeWheelsSheet(
            sceneObjects = studio3DObjs,
            selectedObjectId = selectedStudio3DObj?.id,
            onSelectObject = { viewModel.selectStageTarget(StageSelection(StageTargetType.OBJECT_3D, it)) },
            onUpdateObject = { id, bump, tf -> viewModel.updateSceneObject3D(id, bump, tf) },
            onPickTextureImage = onPickTextureImage,
            isUvUnfoldOpen = uiState.isStudio3DUVUnfoldOpen,
            onToggleUvUnfold = { viewModel.toggleStudio3DUVUnfold() },
            onOpenUvVertexEditor = { viewModel.openStudio3DUvEditor() },
            onOpenSplitNodes = {
                viewModel.closeStudio3DThreeWheels()
                viewModel.toggleStudio3DSplitNodes()
            },
            onOpenFullscreenUvPaint = { viewModel.openStudio3DUvPaintScreen() },
            onRequestImport3D = onRequestImport3D,
            onExportObjectZip = onExportObjectZip,
            shadingMode = uiState.project.camera3D.shadingMode,
            onSelectShadingMode = { viewModel.setStageShadingMode(it) },
            showFloorGrid = uiState.project.camera3D.showFloorGrid,
            onToggleFloorGrid = { viewModel.toggleStageFloorGrid() },
            studio3DPaintEnabled = uiState.studio3DPaintEnabled,
            onToggleStudio3DPaint = { viewModel.setStudio3DPaintEnabled(it) },
            paintTool = uiState.studio3DPaintTool,
            onSelectPaintTool = { viewModel.setStudio3DPaintTool(it) },
            paintSize = uiState.studio3DPaintSize,
            onChangePaintSize = { viewModel.setStudio3DPaintSize(it) },
            paintOpacity = uiState.studio3DPaintOpacity,
            onChangePaintOpacity = { viewModel.setStudio3DPaintOpacity(it) },
            activeBrushId = uiState.activeBrushPreset.id,
            importedBrushes = uiState.importedKritaBrushes,
            onSelectBrushPreset = { viewModel.selectBrushPreset(it) },
            currentColorArgb = uiState.currentColor,
            onMergePaintLayers = { viewModel.mergeSceneObjectPaintLayers(it) },
            onClose = { viewModel.closeStudio3DThreeWheels() },
            bgColor = panelColor,
            textColor = textColor,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 56.dp, end = 10.dp, bottom = 8.dp)
        )
    }

    if (uiState.isStudio3DOutlinerOpen && !uiState.isStudio3DSplitNodesOpen && !uiState.isStudio3DUvPaintScreenOpen && !uiState.isStudio3DUvEditorOpen) {
        val curLayers2D = uiState.project.frames.getOrNull(uiState.currentFrameIndex)?.layers ?: emptyList()
        val evalFov = remember(uiState.project.camera3D, uiState.currentTimelineTick) {
            com.example.engine.Camera3DEngine.evaluateCameraAtFrame(
                uiState.project.camera3D,
                uiState.currentTimelineTick
            ).fovDegrees
        }
        Studio3DOutlinerPanel(
            sceneObjects = studio3DObjs,
            stageSelection = uiState.stageSelection,
            shadingMode = uiState.project.camera3D.shadingMode,
            activeGizmoMode = uiState.studio3DTransformShortcutMode,
            activeAxisLock = uiState.studio3DActiveAxisLock,
            theme = currentTheme,
            onSelectTarget = { viewModel.selectStageTarget(it) },
            onToggleObjectVisibility = { objId ->
                viewModel.updateSceneObject3D(objId) { obj -> obj.copy(isVisible = !obj.isVisible) }
            },
            onUpdateObject = { id, bump, tf -> viewModel.updateSceneObject3D(id, bump, tf) },
            onSelectShadingMode = { viewModel.setStageShadingMode(it) },
            onSelectCameraPreset = { viewModel.selectStageCameraPreset(it) },
            onSelectGizmoMode = { viewModel.setStudio3DTransformGizmoMode(it) },
            onSelectAxisLock = { viewModel.setStudio3DAxisLock(it) },
            onClose = { viewModel.closeStudio3DOutliner() },
            layers2D = curLayers2D,
            cameraSettings = uiState.project.camera3D,
            activeCameraFov = evalFov,
            onChangeCameraFov = { viewModel.updateActiveCameraFov(it) },
            onToggleOrbitInertia = { viewModel.toggleStageOrbitInertia() },
            onToggleFloorGrid = { viewModel.toggleStageFloorGrid() },
            onUpdateStageLighting = { amb, dir, az, el -> viewModel.updateStageLighting(amb, dir, az, el) },
            onToggleObjectLock = { viewModel.toggleSceneObjectLock(it) },
            onSetObjectParent = { id, pId -> viewModel.setSceneObjectParent(id, pId) },
            onAddCameraKeyframe = { viewModel.addOrUpdateCameraKeyframeAtCurrentFrame(null) },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 50.dp, end = 10.dp)
        )
    }

    if (uiState.isStudio3DUVUnfoldOpen && selectedStudio3DObj != null && !uiState.isStudio3DUvPaintScreenOpen && !uiState.isStudio3DUvEditorOpen) {
        UvUnfoldWindowOverlay(
            selectedObject = selectedStudio3DObj,
            paintTool = uiState.studio3DPaintTool,
            paintSize = uiState.studio3DPaintSize,
            paintOpacity = uiState.studio3DPaintOpacity,
            activeBrushId = uiState.activeBrushPreset.id,
            activeBrushParamsJson = activeBrushParamsJson,
            currentColorArgb = uiState.currentColor,
            onPaintUVSegment = { objId, u0, v0, u1, v1 ->
                viewModel.paintSceneObjectSurfaceSegment(objId, u0, v0, u1, v1)
            },
            onPaintUVStrokeFinished = { objId ->
                viewModel.finishStudio3DPaintStroke(objId)
            },
            onOpenUvVertexEditor = { viewModel.openStudio3DUvEditor() },
            onClose = { viewModel.toggleStudio3DUVUnfold() },
            bgColor = panelColor,
            textColor = textColor,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 50.dp, end = 10.dp)
        )
    }

    if (uiState.isStudio3DSplitNodesOpen) {
        BackHandler {
            viewModel.closeStudio3DSplitNodes()
        }
        Studio3DSplitNodesOverlay(
            selectedObject = selectedStudio3DObj,
            onUpdateObject = { id, bump, tf -> viewModel.updateSceneObject3D(id, bump, tf) },
            customPresets = uiState.customShaderNodePresets,
            onSaveCustomPreset = { name, graph -> viewModel.saveCustomShaderNodePreset(name, graph) },
            onApplyCustomPreset = { objId, preset -> viewModel.applyCustomShaderNodePreset(objId, preset) },
            onDeleteCustomPreset = { presetId -> viewModel.deleteCustomShaderNodePreset(presetId) },
            onClose = { viewModel.closeStudio3DSplitNodes() },
            bgColor = panelColor,
            textColor = textColor,
            modifier = Modifier.fillMaxSize()
        )
    }

    if (uiState.isStudio3DUvPaintScreenOpen) {
        Studio3DUvPaintScreen(
            sceneObjects = studio3DObjs,
            selectedObjectId = selectedStudio3DObj?.id,
            onSelectObject = { viewModel.selectStageTarget(StageSelection(StageTargetType.OBJECT_3D, it)) },
            onUpdateObject = { id, bump, tf -> viewModel.updateSceneObject3D(id, bump, tf) },
            onPaintUVSegment = { objId, u0, v0, u1, v1 ->
                viewModel.paintSceneObjectSurfaceSegment(objId, u0, v0, u1, v1)
            },
            onPaintUVStrokeFinished = { objId ->
                viewModel.finishStudio3DPaintStroke(objId)
            },
            onMergePaintLayers = { viewModel.mergeSceneObjectPaintLayers(it) },
            onApplyUvSeamPadding = { viewModel.applyUvSeamPaddingToSelectedObject(it) },
            onExportObjectZip = onExportObjectZip,
            paintTool = uiState.studio3DPaintTool,
            onSelectPaintTool = { viewModel.setStudio3DPaintTool(it) },
            symmetryAxis = uiState.studio3DSymmetryAxis,
            onSelectSymmetryAxis = { viewModel.setStudio3DSymmetryAxis(it) },
            paintSize = uiState.studio3DPaintSize,
            onChangePaintSize = { viewModel.setStudio3DPaintSize(it) },
            paintOpacity = uiState.studio3DPaintOpacity,
            onChangePaintOpacity = { viewModel.setStudio3DPaintOpacity(it) },
            activeBrushPreset = uiState.activeBrushPreset,
            nativeBrushPresets = uiState.nativeBrushPresets,
            importedBrushes = uiState.importedKritaBrushes,
            onSelectBrushPreset = { viewModel.selectBrushPreset(it) },
            onSaveBrushCustomization = { preset, sz, op, params ->
                viewModel.saveBrushCustomization(context, preset, sz, op, params)
            },
            onResetBrushCustomization = { preset ->
                viewModel.resetBrushCustomization(context, preset)
            },
            onRequestImportKrita = onRequestImportKrita,
            onDeleteImportedBrush = { viewModel.deleteImportedKritaBrush(context, it) },
            currentColorArgb = uiState.currentColor,
            onOpenColorPicker = { viewModel.openDialog(EditorDialog.COLOR_PICKER) },
            canUndo = uiState.canUndo,
            canRedo = uiState.canRedo,
            onUndo = { viewModel.undo() },
            onRedo = { viewModel.redo() },
            onOpenUvVertexEditor = { viewModel.openStudio3DUvEditor() },
            theme = currentTheme,
            onClose = { viewModel.closeStudio3DUvPaintScreen() },
            modifier = Modifier.fillMaxSize()
        )
    }

    if (uiState.isStudio3DUvEditorOpen) {
        Studio3DUvEditorScreen(
            sceneObjects = studio3DObjs,
            selectedObjectId = selectedStudio3DObj?.id,
            onSelectObject = { viewModel.selectStageTarget(StageSelection(StageTargetType.OBJECT_3D, it)) },
            onUpdateObject = { id, bump, tf -> viewModel.updateSceneObject3D(id, bump, tf) },
            onCommitCustomUvs = { objId, flatUvs, coalesce -> viewModel.updateSceneObjectUvVertices(objId, flatUvs, coalesce) },
            onResetCustomUvs = { objId -> viewModel.resetSceneObjectCustomUvs(objId) },
            onExportObjectZip = onExportObjectZip,
            canUndo = uiState.canUndo,
            canRedo = uiState.canRedo,
            onUndo = { viewModel.undo() },
            onRedo = { viewModel.redo() },
            theme = currentTheme,
            onClose = { viewModel.closeStudio3DUvEditor() },
            modifier = Modifier.fillMaxSize()
        )
    }
}
