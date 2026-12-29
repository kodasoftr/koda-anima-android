package com.example.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.FileImportExportManager
import com.example.engine.GifEncoder
import com.example.engine.KodanimaGraphicsEngine
import com.example.engine.ProjectStorageManager
import com.example.engine.SampleProjects
import com.example.model.AnimationProject
import com.example.model.AppPreferences
import com.example.model.AppUiMode
import com.example.model.Canvas3DBackgroundRenderMode
import com.example.model.DrawingStroke
import com.example.model.Frame
import com.example.model.Layer
import com.example.model.LayerBlendEffect
import com.example.model.LayerImageAttachment
import com.example.model.OnionSkinSettings
import android.net.Uri
import com.example.engine.MediaAssetManager
import com.example.model.PressureCurve
import com.example.model.PressureMode
import com.example.model.ProjectResolution
import com.example.model.ReferenceImageState
import com.example.model.SelectionRegion
import com.example.model.StrokePoint
import com.example.model.TabletDriverSettings
import com.example.model.ToolType
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

import com.example.engine.BluetoothCoopManager
import com.example.engine.BluetoothPeerItem
import com.example.engine.CursorHelper
import com.example.engine.HardwareCapabilitiesEngine
import com.example.engine.KodanimaBitmapPool
import com.example.engine.KodanimaDispatchers
import com.example.engine.RustKritaBrushEngine
import com.example.engine.LocalServerBridge
import com.example.engine.LocalServerForegroundService
import com.example.engine.BuiltIn3DPrimitive
import com.example.engine.Batch3DImportResult
import com.example.engine.Camera3DEngine
import com.example.engine.Mesh3DImporter
import com.example.engine.MultiplayerStudioEngine
import com.example.engine.NativeRustBridge
import com.example.engine.PreferencesStorageManager
import com.example.model.I18nManager
import com.example.model.RustPowerProfile
import com.example.engine.ProjectCompressionManager
import com.example.engine.SavedProjectEntry
import com.example.engine.SelectionGeometryHelper
import com.example.engine.Studio3DPaintEngine
import com.example.engine.TimelineTrackEngine
import com.example.engine.WifiDirectP2pHelper
import com.example.engine.WifiDirectPeerItem
import com.example.model.BezierNode
import com.example.model.BrushDynamicParams
import com.example.model.BrushPreset
import com.example.model.AppScreen
import com.example.model.BucketFillConfig
import com.example.model.BucketReferenceMode
import com.example.model.Camera3DKeyframe
import com.example.model.Camera3DSettings
import com.example.model.CameraBuiltInEffect
import com.example.model.CameraEasingCurve
import com.example.model.CameraEffectSpan
import com.example.model.CameraMode
import com.example.model.CameraPostEffectSettings
import com.example.model.CameraPresetTemplate
import com.example.model.CameraToolAction
import com.example.model.CameraViewportNavTarget
import com.example.model.CanvasBackgroundSettings
import com.example.model.CanvasBackgroundStyle
import com.example.model.ColorPaletteConfig
import com.example.model.FriendBrushOffer
import com.example.model.GestureAction
import com.example.model.GridRulerSettings
import com.example.model.KeyboardShortcutBinding
import com.example.model.LayerTransformTrack
import com.example.model.MultiFingerGesture
import com.example.model.NetworkTransportMode
import com.example.model.ObjectLightSettings
import com.example.model.ObjectOutlineSettings
import com.example.model.ObjectShaderMode
import com.example.model.ObjectTexturePaintLayer
import com.example.model.ObjectTransformKeyframe
import com.example.model.ObjectUVMapSlot
import com.example.engine.RenderEnhancementEngine
import com.example.engine.SafExportManager
import com.example.model.AntiAliasingMode
import com.example.model.ExportDestinationMode
import com.example.model.RenderEnhancementSettings
import com.example.model.SceneObject3D
import com.example.model.CustomShaderNodePreset
import com.example.model.ShaderNodeGraph
import com.example.model.StageCameraPreset
import com.example.model.StageSelection
import com.example.model.StageShadingMode
import com.example.model.StageTargetType
import com.example.model.BucketFillMode
import com.example.model.BucketGradientPreset
import com.example.model.OnionGhostTransform
import com.example.model.SymbolTransformToolMode
import com.example.model.TransformSpaceMode
import com.example.engine.NativeGL3DEngine
import com.example.model.Estudio3DPaintTool
import com.example.model.Symmetry3DAxis
import com.example.model.UvUnwrapProjection
import com.example.model.PerspectiveRulerSettings
import com.example.model.RemoteLiveStroke
import com.example.model.ShortcutAction
import com.example.model.ShortcutRegistry
import com.example.model.SymbolBehavior
import com.example.model.SymbolInstanceKeyframe
import com.example.model.SymbolPlayMode
import com.example.model.SymbolRegistrationPreset
import com.example.model.TimelineSymbolDefinition
import com.example.model.TimelineSymbolEffectSettings
import com.example.model.TimelineSymbolInstance
import com.example.model.TimelineSymbolType
import com.example.model.TouchGestureRegistry
import com.example.model.sampleCubicBezierNodesToStrokePoints
import com.example.engine.ExportCoordinator
import com.example.engine.ExportParameterCalculator
import com.example.engine.GpuDiagnosticsSnapshot
import com.example.engine.KhqSavedProjectEntry
import com.example.engine.KhqStorageEngine
import com.example.engine.MangaBalloonEngine
import com.example.engine.MangaPageManager
import com.example.engine.MangaPanelEngine
import com.example.engine.MangaResizeEngine
import com.example.engine.NativeModuleManager
import com.example.engine.RamBudgetManager
import com.example.engine.RenderBackendManager
import com.example.engine.ResolutionResolver
import com.example.engine.SparsePagePool
import com.example.model.CanvasAnchor9
import com.example.model.ColorSpaceMode
import com.example.model.CoopKhqDelta
import com.example.model.CoopKhqOpType
import com.example.model.ExportAudioSettings
import com.example.model.ExportCodec
import com.example.model.ExportContainer
import com.example.model.ExportFilterSettings
import com.example.model.ExportMode
import com.example.model.ExportQuality
import com.example.model.ExportSettings
import com.example.model.ExportWebPreset
import com.example.model.FallbackNotice
import android.content.Intent
import com.example.engine.MangaLayerCompositor
import com.example.engine.MangaPreferencesStore
import com.example.model.MangaBlendMode
import com.example.model.MangaBrushType
import com.example.model.MangaScreentoneType
import com.example.model.MangaFontAsset
import com.example.model.MangaKvmMode
import com.example.model.MangaLayerExtras
import com.example.model.MangaLooseText
import com.example.model.MangaPreset
import com.example.model.MangaProject
import com.example.model.NativeModuleState
import com.example.model.PanelTemplateKind
import com.example.model.RenderBackend
import com.example.model.ResolutionSource
import com.example.model.ScaleAlgorithm
import com.example.model.SpeechBalloon
import com.example.model.Toggleable
import com.example.model.VectorPanelFrame
import com.example.model.VideoBackend
import com.example.engine.PaperTextureEngine
import com.example.engine.RigSkinningEngine
import com.example.model.BoneInterpolationCurve
import com.example.model.BoneKeyframe
import com.example.model.BoneTrack
import com.example.model.RigBone
import com.example.model.RigMesh
import com.example.model.RigPin
import com.example.model.RigSetup
import java.util.Base64
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class EditorDialog {
    NONE,
    PROJECT_SETTINGS,
    LAYERS,
    COLOR_PICKER,
    EXPORT,
    NEW_PROJECT,
    PROJECTS_LIST
}

sealed class ExportState {
    object Idle : ExportState()
    data class Progress(val message: String, val percent: Float) : ExportState()
    data class Success(
        val message: String,
        val filename: String,
        val filePath: String = "",
        val mimeType: String = ""
    ) : ExportState()
    data class Error(val error: String) : ExportState()
}

data class SymbolEditBreadcrumb(
    val instanceId: String,
    val symbolId: String,
    val symbolName: String,
    val parentFrames: List<Frame>,
    val parentSymbolInstances: List<TimelineSymbolInstance>,
    val parentFrameIndex: Int = 0,
    val parentTimelineTick: Int = 0,
    val parentLayerIndex: Int = 0,
    val parentLocalLayerIndex: Int = 0,
    val parentIsLocal: Boolean = false
)

data class EditorUiState(
    val currentScreen: AppScreen = AppScreen.HOME,
    val preferences: AppPreferences = AppPreferences(),
    val savedProjects: List<AnimationProject> = emptyList(),
    val savedProjectEntries: List<SavedProjectEntry> = emptyList(),
    val project: AnimationProject = AnimationProject(name = "Novo Projeto"),
    val currentFrameIndex: Int = 0,
    val currentTimelineTick: Int = 0,
    val playbackTimeMs: Long? = null,
    val activeLayerIndex: Int = 0,
    val selectedTool: ToolType = ToolType.PEN,
    val activeBrushPreset: BrushPreset = BrushPreset.ALL_NATIVE_PRESETS[0],
    val currentColor: Long = 0xFF00D2FF, // Kodanima Cyan
    val brushSize: Float = 6f,
    val eraserSize: Float = 14f,
    val brushOpacity: Float = 1.0f,
    val isPlaying: Boolean = false,
    val isLooping: Boolean = true,
    val isStylusOnlyMode: Boolean = false,
    val onionSkinEnabled: Boolean = true,
    val mirrorCanvasHorizontal: Boolean = false,
    val activeDialog: EditorDialog = EditorDialog.NONE,
    val exportState: ExportState = ExportState.Idle,
    val referenceImage: ReferenceImageState = ReferenceImageState(),
    val zoom: Float = 1.0f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val rotation: Float = 0f,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val statusMessage: String? = null,
    val recentColors: List<Long> = listOf(
        0xFF00D2FF, 0xFFFF7A00, 0xFFFF3366, 0xFF00E676,
        0xFFFFFFFF, 0xFF12131A, 0xFFFFD700, 0xFF7C4DFF
    ),
    val activeSelection: com.example.model.SelectionRegion = com.example.model.SelectionRegion(),
    val isZenModeActive: Boolean = false,
    val timelineZoom: Float = 1.0f,
    val importedKritaBrushes: List<BrushPreset> = emptyList(),
    val nativeBrushPresets: List<BrushPreset> = BrushPreset.ALL_NATIVE_PRESETS,
    val isBrushStudioOpen: Boolean = false,
    val bezierNodes: List<BezierNode> = emptyList(),
    val isBezierClosed: Boolean = false,
    val isVideoTransformMode: Boolean = false,
    val activeScrubTimeMs: Long? = null,
    // Multiplayer & Local Server State
    val userAccount: com.example.model.UserAccount = com.example.model.UserAccount(),
    val friendsList: List<com.example.model.FriendEntry> = emptyList(),
    val friendRequests: List<com.example.model.FriendRequest> = emptyList(),
    val multiplayerRole: com.example.model.MultiplayerRole = com.example.model.MultiplayerRole.NONE,
    val connectionStatus: com.example.model.ConnectionStatus = com.example.model.ConnectionStatus.DISCONNECTED,
    val activeRoomInfo: com.example.model.RemoteRoomInfo? = null,
    val discoveredRooms: List<com.example.model.RemoteRoomInfo> = emptyList(),
    val pendingKnockRequest: com.example.model.JoinKnockRequest? = null,
    val remoteCursors: Map<String, com.example.model.RemotePeerCursor> = emptyMap(),
    val remoteLiveStrokes: Map<String, RemoteLiveStroke> = emptyMap(),
    val coopPendingCommitStrokes: List<RemoteLiveStroke> = emptyList(),
    val connectedPeerCount: Int = 1,
    val isLocalServerActive: Boolean = false,
    val connectedFriend: com.example.model.ConnectedFriendInfo? = null,
    val connectedFriends: List<com.example.model.ConnectedFriendInfo> = emptyList(),
    val currentPingMs: Int = 0,
    val incomingFriendRequestModal: com.example.model.FriendRequest? = null,
    val incomingRoomInviteModal: com.example.model.RoomInviteNotification? = null,
    val hostShutdownAlertMessage: String? = null,
    val wifiDirectPeers: List<WifiDirectPeerItem> = emptyList(),
    val bluetoothPeers: List<BluetoothPeerItem> = emptyList(),
    val hotspotActive: Boolean = false,
    val hotspotSsid: String? = null,
    val hotspotPassphrase: String? = null,
    val gridRulerSettings: GridRulerSettings = GridRulerSettings(),
    val perspectiveRulerSettings: PerspectiveRulerSettings = PerspectiveRulerSettings(),
    val pendingFriendBrushOffer: FriendBrushOffer? = null,
    val isQuickGestureMenuOpen: Boolean = false,
    val isFrameLayersPanelOpen: Boolean = false,
    val activeLocalLayerIndex: Int = 0,
    val activeTargetIsFrameLocalLayer: Boolean = false,
    val pendingReferenceImageUri: String? = null,
    val isPaletteTrayOpen: Boolean = false,
    val selectedPaletteSlotIndex: Int = 0,
    val isCameraTimelineOpen: Boolean = false,
    val isCameraSideView3D: Boolean = false,
    val cameraToolAction: CameraToolAction = CameraToolAction.PAN_2D,
    val bucketConfig: BucketFillConfig = BucketFillConfig(),
    val showBucketConfig: Boolean = false,
    val isQuickPaletteOpen: Boolean = false,
    val isQuickPaletteLocked: Boolean = false,
    val pendingReturnToPaletteTray: Boolean = false,
    val toolBeforeEyedropper: ToolType = ToolType.PEN,
    val exportCameraCropOnly: Boolean = true,
    val cameraViewportNavTarget: CameraViewportNavTarget = CameraViewportNavTarget.CAMERA,
    val stageSelection: StageSelection = StageSelection(StageTargetType.CAMERA, "camera"),
    val stageFocusRequestNonce: Int = 0,
    val isStudio3DThreeWheelsOpen: Boolean = false,
    val isStudio3DSplitNodesOpen: Boolean = false,
    val isStudio3DUVUnfoldOpen: Boolean = false,
    val isStudio3DUvPaintScreenOpen: Boolean = false,
    val isStudio3DUvEditorOpen: Boolean = false,
    val studio3DPaintEnabled: Boolean = false,
    val studio3DPaintTool: Estudio3DPaintTool = Estudio3DPaintTool.PINCEL,
    val studio3DPaintSize: Float = 14f,
    val studio3DPaintOpacity: Float = 1.0f,
    val studio3DSymmetryAxis: Symmetry3DAxis = Symmetry3DAxis.NONE,
    val studio3DActiveAxisLock: Int = 0,          // 0=Livre, 1=X, 2=Y, 3=Z
    val studio3DTransformShortcutMode: Int = 0,  // 0=Livre, 1=Mover(G), 2=Girar(R), 3=Escalar(S)
    val studio3DMeshRevision: Int = 0,
    val customShaderNodePresets: List<CustomShaderNodePreset> = emptyList(),
    val isStudio3DOutlinerOpen: Boolean = false,
    val stageCameraPreset: StageCameraPreset = StageCameraPreset.PERSPECTIVE,
    val stageCameraPresetNonce: Int = 0,
    val exportDestinationMode: ExportDestinationMode = ExportDestinationMode.UNIVERSAL,
    // Flash CS3-style Symbol System & Multi-Scope Timeline Selection
    val selectedTimelineFrames: Set<Int> = emptySet(),
    val selectedTimelineLayers: Set<Int> = emptySet(),
    val selectedTimelineCellKeys: Set<Pair<Int, Int>> = emptySet(),
    val isCreateSymbolDialogOpen: Boolean = false,
    val selectedSymbolInstanceId: String? = null,
    val symbolEditStack: List<SymbolEditBreadcrumb> = emptyList(),
    val isSymbolLibraryOpen: Boolean = false,
    val isSymbolTransformMode: Boolean = false,
    val symbolTransformToolMode: SymbolTransformToolMode = SymbolTransformToolMode.MOVE,
    val activeSymbolTrackIndex: Int = 0,
    val rustOrchestratorStatusJson: String = "",
    val troinhaPresets: List<com.example.model.TroinhaCustomPreset> = emptyList(),
    val bobPresets: List<com.example.model.BobCustomPreset> = emptyList(),
    val pendingLanVaultCount: Int = 0,
    val exportSettings: ExportSettings = ExportSettings(),
    val isExportRendering: Boolean = false,
    val exportFallbackNotice: FallbackNotice? = null,
    val nativeRustExportState: NativeModuleState = NativeModuleState.UNLOADED,
    val nativeCppVideoState: NativeModuleState = NativeModuleState.UNLOADED,
    // Manga / HQ (.khq) Studio & GPU Diagnostics
    val activeMangaProject: MangaProject? = null,
    val savedKhqProjects: List<KhqSavedProjectEntry> = emptyList(),
    val mangaCustomPresets: List<MangaPreset> = emptyList(),
    val mangaCanUndo: Boolean = false,
    val mangaCanRedo: Boolean = false,
    val mangaActiveMaskedPanelId: String? = null,
    val mangaSelectedPanelId: String? = null,
    val mangaLassoPoints: List<StrokePoint> = emptyList(),
    val mangaLassoInverted: Boolean = false,
    val mangaSelectedStrokeIds: Set<String> = emptySet(),
    val mangaSelectedBalloonId: String? = null,
    val mangaSelectedLooseTextId: String? = null,
    val animSelectedBalloonId: String? = null,
    val animSelectedLooseTextId: String? = null,
    val selectedRigId: String? = null,
    val selectedBoneId: String? = null,
    val isWeightPaintMode: Boolean = false,
    val weightPaintBrushValue: Float = 1.0f,
    val weightPaintBrushRadius: Float = 64f,
    val mangaAvailableLocalFonts: List<MangaFontAsset> = emptyList(),
    val mangaFontsFolderUri: String? = null,
    val mangaExportFolderUri: String? = null,
    val gpuDiagnostics: GpuDiagnosticsSnapshot = RenderBackendManager.buildDiagnosticsSnapshot()
) {
    val hasTimelineMultiSelection: Boolean
        get() = selectedTimelineFrames.isNotEmpty() ||
            selectedTimelineLayers.isNotEmpty() ||
            selectedTimelineCellKeys.isNotEmpty()
}

class KodanimaViewModel : ViewModel() {

    private sealed class CanvasOp {
        abstract val frameId: String

        data class AddStroke(
            val authorId: String,
            override val frameId: String,
            val layerIndex: Int,
            val stroke: DrawingStroke,
            val isLocalLayer: Boolean = false
        ) : CanvasOp()

        data class RemoveStrokes(
            val authorId: String,
            override val frameId: String,
            val layerIndex: Int,
            val removedStrokes: List<DrawingStroke>,
            val isLocalLayer: Boolean = false
        ) : CanvasOp()

        data class ReplaceStrokes(
            val authorId: String,
            override val frameId: String,
            val layerIndex: Int,
            val oldStrokes: List<DrawingStroke>,
            val newStrokes: List<DrawingStroke>,
            val isLocalLayer: Boolean = false
        ) : CanvasOp()

        data class ClearFrame(
            val authorId: String,
            override val frameId: String,
            val previousLayers: List<Layer>,
            val previousLocalLayers: List<Layer> = emptyList()
        ) : CanvasOp()

        data class FrameSnapshot(
            override val frameId: String,
            val previousFrame: Frame
        ) : CanvasOp()
    }

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private val perFrameUndoOps = mutableMapOf<String, MutableList<CanvasOp>>()
    private val perFrameRedoOps = mutableMapOf<String, MutableList<CanvasOp>>()
    private val perFrameLocalTarget = mutableMapOf<String, Pair<Boolean, Int>>()
    private val camera3DUndoStack = mutableListOf<Camera3DSettings>()
    private val camera3DRedoStack = mutableListOf<Camera3DSettings>()
    private var lastCameraUndoSnapshotMs: Long = 0L
    private val maxHistorySize: Int
        get() = HardwareCapabilitiesEngine.currentProfile.maxUndoHistory

    private var playbackJob: Job? = null
    private var bucketFillJob: Job? = null
    private var debouncedHostSaveJob: Job? = null
    private var debouncedCamera3DSyncJob: Job? = null
    private var debouncedObjTexSyncJob: Job? = null
    private var presenceReaperJob: Job? = null
    private var appContext: Context? = null
    private var clipboardStrokes: List<DrawingStroke> = emptyList()
    private var isContextInitialized = false
    private var autoJoinOnWifiDirectConnect = false
    private val sentBrushFingerprints = mutableSetOf<String>()
    private val dismissedFriendBrushKeys = mutableSetOf<String>()
    private var lastActiveLanRoom: com.example.model.RemoteRoomInfo? = null

    private val multiplayerEngine = com.example.engine.MultiplayerSessionHolder.getOrCreate()
    private var wifiDirectHelper: WifiDirectP2pHelper? = null
    private var bluetoothCoopManager: BluetoothCoopManager? = null
    private var exportCancelFlag = AtomicBoolean(false)
    private var exportRenderJob: Job? = null
    private val mangaPageManager = MangaPageManager(maxCachedPages = 3)
    private val mangaUndoStack = ArrayList<MangaProject>()
    private val mangaRedoStack = ArrayList<MangaProject>()
    private var mangaClipboardStrokes: List<DrawingStroke> = emptyList()

    private data class MangaFontTransferBuffer(
        val sha256: String,
        val fileName: String,
        val totalChunks: Int,
        val chunks: MutableMap<Int, ByteArray> = ConcurrentHashMap()
    )

    private val mangaIncomingFontTransfers = ConcurrentHashMap<String, MangaFontTransferBuffer>()
    private val mangaRequestedFontHashes = ConcurrentHashMap.newKeySet<String>()

    init {
        setupMultiplayerCallbacks()
        LocalServerBridge.onStopCallback = {
            viewModelScope.launch(Dispatchers.Main) {
                stopMultiplayerSession()
            }
        }
        viewModelScope.launch {
            LocalServerBridge.stopRequestedEvents.collect {
                stopMultiplayerSession()
            }
        }
        presenceReaperJob = viewModelScope.launch {
            while (isActive) {
                delay(5_000L)
                val expired = multiplayerEngine.getExpiredKnownPeerIds(ttlMs = 15_000L)
                if (expired.isNotEmpty()) {
                    _uiState.update { state ->
                        val connectedIds = state.connectedFriends.map { it.id }.toSet()
                        var changed = false
                        val updated = state.friendsList.map { f ->
                            if (f.id in expired && f.id !in connectedIds && f.status != com.example.model.FriendStatus.OFFLINE) {
                                changed = true
                                f.copy(status = com.example.model.FriendStatus.OFFLINE, currentRoomId = null)
                            } else f
                        }
                        if (changed) state.copy(friendsList = updated) else state
                    }
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        playbackJob?.cancel()
        exportCancelFlag.set(true)
        NativeRustBridge.exportRequestCancel()
        exportRenderJob?.cancel()
        debouncedHostSaveJob?.cancel()
        debouncedCamera3DSyncJob?.cancel()
        debouncedObjTexSyncJob?.cancel()
        presenceReaperJob?.cancel()
        MediaAssetManager.releaseAll()
        if (multiplayerEngine.isHostingSessionActive()) {
            // Keep LAN server, Wi-Fi Direct group, and foreground notification running across UI/Activity teardown
            multiplayerEngine.clearUiCallbacks()
        } else {
            LocalServerBridge.onStopCallback = null
            wifiDirectHelper?.stop()
            bluetoothCoopManager?.stopAll()
            multiplayerEngine.stopAll()
            appContext?.let { LocalServerForegroundService.stop(it) }
        }
        perFrameUndoOps.clear()
        perFrameRedoOps.clear()
        perFrameLocalTarget.clear()
        camera3DUndoStack.clear()
        camera3DRedoStack.clear()
        KodanimaBitmapPool.clear()
        appContext = null
    }

    private fun saveCurrentFrameTargetPreference(state: EditorUiState) {
        val currFrame = state.project.frames.getOrNull(state.currentFrameIndex) ?: return
        if (state.activeTargetIsFrameLocalLayer && currFrame.localLayers.isNotEmpty()) {
            perFrameLocalTarget[currFrame.id] = true to state.activeLocalLayerIndex.coerceIn(0, currFrame.localLayers.lastIndex)
        } else {
            perFrameLocalTarget[currFrame.id] = false to 0
        }
    }

    private fun resolveTargetStateForFrame(
        targetFrame: Frame?,
        fallbackActiveLocalIdx: Int,
        fallbackIsLocal: Boolean
    ): Pair<Boolean, Int> {
        if (targetFrame == null || targetFrame.localLayers.isEmpty()) return false to 0
        val remembered = perFrameLocalTarget[targetFrame.id]
        return if (remembered != null) {
            val useLocal = remembered.first
            val idx = if (useLocal) remembered.second.coerceIn(0, targetFrame.localLayers.lastIndex) else 0
            useLocal to idx
        } else {
            val safeIdx = fallbackActiveLocalIdx.coerceIn(0, targetFrame.localLayers.lastIndex)
            fallbackIsLocal to safeIdx
        }
    }

    private fun setupMultiplayerCallbacks() {
        multiplayerEngine.onKnockReceived = { req ->
            _uiState.update { it.copy(pendingKnockRequest = req) }
        }
        multiplayerEngine.onDiscoveredRoomsUpdated = { rooms ->
            val myId = _uiState.value.userAccount.id
            val myRoomId = _uiState.value.activeRoomInfo?.roomId
            val filtered = rooms.filterNot { r ->
                r.hostId.equals(myId, ignoreCase = true) ||
                    (!myRoomId.isNullOrBlank() && r.roomId == myRoomId)
            }
            _uiState.update { it.copy(discoveredRooms = filtered) }
        }
        multiplayerEngine.onStrokeReceived = { frameIndex, layerIndex, stroke, isLocalLayer ->
            receiveRemoteStroke(frameIndex, layerIndex, stroke, isLocalLayer)
        }
        multiplayerEngine.onClearFrameReceived = { frameIndex ->
            applyRemoteClearFrame(frameIndex)
        }
        multiplayerEngine.onAddFrameReceived = { insertAt ->
            applyRemoteAddFrame(insertAt)
        }
        multiplayerEngine.onAddLayerReceived = { layerName ->
            applyRemoteAddLayer(layerName)
        }
        multiplayerEngine.onInsertLayerAtReceived = { frameIndex, insertAt, layer, isLocalLayer ->
            applyRemoteInsertLayerAt(frameIndex, insertAt, layer, isLocalLayer)
        }
        multiplayerEngine.onMoveLayerReceived = { fromIndex, toIndex ->
            applyRemoteMoveLayer(fromIndex, toIndex)
        }
        multiplayerEngine.onFrameLocalLayersReceived = { frameIndex, localLayers ->
            applyRemoteFrameLocalLayers(frameIndex, localLayers)
        }
        multiplayerEngine.onRemoteCursorUpdated = { cursor ->
            _uiState.update { state ->
                val updated = state.remoteCursors.toMutableMap()
                updated[cursor.peerId] = cursor
                state.copy(remoteCursors = updated)
            }
        }
        multiplayerEngine.onPeerLeft = { leftPeerId ->
            _uiState.update { state ->
                val updatedCursors = state.remoteCursors.toMutableMap()
                updatedCursors.remove(leftPeerId)
                val updatedLive = state.remoteLiveStrokes.toMutableMap()
                updatedLive.remove(leftPeerId)
                state.copy(
                    remoteCursors = updatedCursors,
                    remoteLiveStrokes = updatedLive
                )
            }
        }
        multiplayerEngine.onRemoteLiveStrokeUpdated = { peerId, frameIndex, layerIndex, stroke, isLocalLayer ->
            _uiState.update { state ->
                val updatedLive = state.remoteLiveStrokes.toMutableMap()
                if (stroke == null || stroke.points.isEmpty()) {
                    updatedLive.remove(peerId)
                } else {
                    updatedLive[peerId] = RemoteLiveStroke(
                        peerId = peerId,
                        frameIndex = frameIndex,
                        layerIndex = layerIndex,
                        stroke = stroke,
                        isLocalLayer = isLocalLayer
                    )
                }
                state.copy(remoteLiveStrokes = updatedLive)
            }
        }
        multiplayerEngine.onRemoteUndoRedoOpReceived = { opType, authorId, frameIndex, layerIndex, strokeIds, strokes, isLocalLayer ->
            applyRemoteUndoRedoOp(opType, authorId, frameIndex, layerIndex, strokeIds, strokes, isLocalLayer)
        }
        multiplayerEngine.onPeerCursorIconUpdated = { peerId, cursorB64 ->
            _uiState.update { state ->
                val updatedFriends = state.connectedFriends.map { friend ->
                    if (friend.id == peerId) friend.copy(customCursorBase64 = cursorB64) else friend
                }
                val updatedPrimary = state.connectedFriend?.let { primary ->
                    if (primary.id == peerId) primary.copy(customCursorBase64 = cursorB64) else primary
                }
                state.copy(
                    connectedFriends = updatedFriends,
                    connectedFriend = updatedPrimary
                )
            }
        }
        multiplayerEngine.onBrushDefinitionReceived = { senderId, senderName, preset ->
            handleIncomingBrushDefinition(senderId, senderName, preset)
        }
        multiplayerEngine.onKhqDeltaReceived = { delta ->
            applyIncomingKhqDelta(delta)
        }
        multiplayerEngine.onCamera3DSyncReceived = { senderId, remoteCam ->
            val myId = _uiState.value.userAccount.id
            if (senderId.isBlank() || senderId != myId) {
                var hostProjToSave: AnimationProject? = null
                _uiState.update { state ->
                    val existingMap = state.project.camera3D.scene3DObjects.associateBy { it.id }
                    val mergedObjects = remoteCam.scene3DObjects.map { incomingObj ->
                        val prev = existingMap[incomingObj.id]
                        if (prev == null) {
                            incomingObj
                        } else {
                            // Preserve heavy local textures when incoming sync omits them for low latency
                            val mergedSlots = incomingObj.uvSlots.mapIndexed { sIdx, slot ->
                                val prevSlot = prev.uvSlots.getOrNull(sIdx)
                                if (slot.textureBase64.isNullOrBlank() && prevSlot != null && !prevSlot.textureBase64.isNullOrBlank()) {
                                    slot.copy(textureBase64 = prevSlot.textureBase64)
                                } else slot
                            }
                            val mergedPaint = incomingObj.paintLayers.map { pl ->
                                val prevPl = prev.paintLayers.firstOrNull { it.id == pl.id }
                                if (pl.pixelsBase64.isNullOrBlank() && prevPl != null && !prevPl.pixelsBase64.isNullOrBlank()) {
                                    pl.copy(pixelsBase64 = prevPl.pixelsBase64)
                                } else pl
                            }
                            val localAssetPath = if (
                                prev.meshAssetPath.isNotBlank() &&
                                !prev.meshAssetPath.startsWith("builtin://") &&
                                java.io.File(prev.meshAssetPath).exists() &&
                                !java.io.File(incomingObj.meshAssetPath).exists()
                            ) {
                                prev.meshAssetPath
                            } else incomingObj.meshAssetPath
                            incomingObj.copy(
                                meshAssetPath = localAssetPath,
                                uvSlots = mergedSlots,
                                paintLayers = mergedPaint,
                                bakedTextureBase64 = incomingObj.bakedTextureBase64 ?: prev.bakedTextureBase64
                            )
                        }
                    }
                    val mergedCam = remoteCam.copy(scene3DObjects = mergedObjects)
                    val updatedProj = state.project.copy(
                        camera3D = mergedCam,
                        updatedAt = System.currentTimeMillis()
                    )
                    multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                    if (state.multiplayerRole == com.example.model.MultiplayerRole.HOST) {
                        hostProjToSave = updatedProj
                    }
                    state.copy(
                        project = updatedProj,
                        studio3DMeshRevision = state.studio3DMeshRevision + 1
                    )
                }
                hostProjToSave?.let { proj ->
                    appContext?.let { ctx -> scheduleDebouncedHostSave(ctx, proj) }
                }
            }
        }
        multiplayerEngine.onObject3DTexSyncReceived = { senderId, objectId, uvSlots, activeUvIdx, paintLayers, activePaintIdx, bakedB64 ->
            val myId = _uiState.value.userAccount.id
            if (senderId.isBlank() || senderId != myId) {
                var hostProjToSave: AnimationProject? = null
                _uiState.update { state ->
                    val cam = state.project.camera3D
                    val objs = cam.scene3DObjects.map { obj ->
                        if (obj.id != objectId) obj
                        else obj.copy(
                            uvSlots = uvSlots,
                            activeUvSlotIndex = activeUvIdx.coerceIn(0, (uvSlots.size - 1).coerceAtLeast(0)),
                            paintLayers = paintLayers,
                            activePaintLayerIndex = activePaintIdx.coerceIn(0, (paintLayers.size - 1).coerceAtLeast(0)),
                            bakedTextureBase64 = bakedB64
                        )
                    }
                    val updatedProj = state.project.copy(
                        camera3D = cam.copy(scene3DObjects = objs),
                        updatedAt = System.currentTimeMillis()
                    )
                    multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                    if (state.multiplayerRole == com.example.model.MultiplayerRole.HOST) {
                        hostProjToSave = updatedProj
                    }
                    state.copy(
                        project = updatedProj,
                        studio3DMeshRevision = state.studio3DMeshRevision + 1
                    )
                }
                hostProjToSave?.let { proj ->
                    appContext?.let { ctx -> scheduleDebouncedHostSave(ctx, proj) }
                }
            }
        }
        multiplayerEngine.onScene3DAssetReceived = { senderId, objectId, fileName, bytesB64 ->
            val myId = _uiState.value.userAccount.id
            val ctx = appContext
            if (ctx != null && (senderId.isBlank() || senderId != myId)) {
                viewModelScope.launch(KodanimaDispatchers.networkIo) {
                    runCatching {
                        val rawBytes = android.util.Base64.decode(bytesB64, android.util.Base64.DEFAULT)
                        val dir = java.io.File(ctx.cacheDir, "shared_3d").apply { mkdirs() }
                        val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                        val outFile = java.io.File(dir, "${objectId}_$safeName")
                        outFile.writeBytes(rawBytes)
                        Mesh3DImporter.getOrLoadMesh(outFile.absolutePath)
                        withContext(Dispatchers.Main) {
                            _uiState.update { state ->
                                val cam = state.project.camera3D
                                val objs = cam.scene3DObjects.map { o ->
                                    if (o.id == objectId) o.copy(meshAssetPath = outFile.absolutePath) else o
                                }
                                val updatedProj = state.project.copy(
                                    camera3D = cam.copy(scene3DObjects = objs),
                                    updatedAt = System.currentTimeMillis()
                                )
                                multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                                state.copy(
                                    project = updatedProj,
                                    studio3DMeshRevision = state.studio3DMeshRevision + 1
                                )
                            }
                        }
                    }
                }
            }
        }
        multiplayerEngine.onProjectSynced = { syncedProj ->
            perFrameUndoOps.clear()
            perFrameRedoOps.clear()
            perFrameLocalTarget.clear()

            val ctx = appContext
            val curState = _uiState.value
            val roomId = curState.activeRoomInfo?.roomId ?: lastActiveLanRoom?.roomId
            val myId = curState.userAccount.id
            val pendingOps = if (ctx != null && !roomId.isNullOrBlank()) {
                com.example.engine.LanRecoveryVaultManager.loadAndDrainVault(ctx, roomId, myId)
            } else emptyList()

            val (mergedProj, appliedOps) = if (pendingOps.isNotEmpty()) {
                com.example.engine.LanRecoveryVaultManager.mergeRecoveredOpsIntoProject(syncedProj, pendingOps)
            } else {
                syncedProj to emptyList()
            }

            _uiState.update {
                it.copy(
                    project = mergedProj,
                    currentFrameIndex = 0,
                    activeLayerIndex = (mergedProj.frames.firstOrNull()?.layers?.size ?: 1) - 1,
                    connectionStatus = com.example.model.ConnectionStatus.CONNECTED,
                    currentScreen = AppScreen.EDITOR,
                    canUndo = false,
                    canRedo = false,
                    remoteCursors = emptyMap(),
                    remoteLiveStrokes = emptyMap(),
                    pendingLanVaultCount = 0,
                    statusMessage = if (appliedOps.isNotEmpty()) {
                        "${appliedOps.size} traço(s) salvos no cofre LAN foram restaurados!"
                    } else {
                        "Projeto sincronizado com a sala!"
                    }
                )
            }
            if (appliedOps.isNotEmpty()) {
                viewModelScope.launch(KodanimaDispatchers.networkIo) {
                    appliedOps.forEach { op ->
                        multiplayerEngine.sendStroke(
                            frameIndex = op.frameIndex,
                            layerIndex = op.layerIndex,
                            stroke = op.stroke,
                            isLocalLayer = op.isLocalLayer
                        )
                    }
                }
            }
            forceShareActiveBrush()
        }
        multiplayerEngine.onConnected = {
            _uiState.update {
                it.copy(
                    connectionStatus = com.example.model.ConnectionStatus.CONNECTED,
                    statusMessage = "Conectado à sala colaborativa!"
                )
            }
            forceShareActiveBrush()
        }
        multiplayerEngine.onConnectionReconnecting = { _, _, msg ->
            _uiState.update {
                it.copy(
                    connectionStatus = com.example.model.ConnectionStatus.RECONNECTING,
                    statusMessage = msg
                )
            }
        }
        multiplayerEngine.onFriendConnected = { friend ->
            _uiState.update { state ->
                val updatedFriends = state.friendsList.map { f ->
                    if (f.id.equals(friend.id, ignoreCase = true)) {
                        f.copy(
                            name = friend.name,
                            avatarUri = friend.avatarUri ?: f.avatarUri,
                            avatarBase64 = friend.avatarBase64 ?: f.avatarBase64,
                            avatarColor = friend.avatarColor,
                            status = com.example.model.FriendStatus.IN_ROOM
                        )
                    } else f
                }
                appContext?.let { ctx -> PreferencesStorageManager.saveFriendsList(ctx, updatedFriends) }
                val existingList = state.connectedFriends.filterNot { it.id == friend.id } + friend
                state.copy(
                    friendsList = updatedFriends,
                    connectedFriend = friend,
                    connectedFriends = existingList,
                    statusMessage = "${friend.name} está conectado no Canvas!"
                )
            }
            forceShareActiveBrush()
        }
        multiplayerEngine.onConnectedPeersUpdated = { peers ->
            _uiState.update { state ->
                val activeIds = peers.map { it.id }.toSet()
                val prunedCursors = if (state.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
                    state.remoteCursors.filterKeys { it in activeIds }
                } else emptyMap()
                val prunedLive = if (state.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
                    state.remoteLiveStrokes.filterKeys { it in activeIds }
                } else emptyMap()
                state.copy(
                    connectedFriends = peers,
                    connectedFriend = peers.firstOrNull(),
                    remoteCursors = prunedCursors,
                    remoteLiveStrokes = prunedLive
                )
            }
        }
        multiplayerEngine.onHostShutdown = { msg ->
            handleHostShutdownOnVisitor(msg)
        }
        multiplayerEngine.onPingUpdated = { ping ->
            _uiState.update { it.copy(currentPingMs = ping) }
        }
        multiplayerEngine.onPeerInfoUpdated = { peer ->
            _uiState.update { state ->
                val exists = state.friendsList.any {
                    it.id.equals(peer.id, ignoreCase = true) ||
                        it.name.equals(peer.name, ignoreCase = true)
                }
                if (!exists) return@update state
                val updatedFriends = state.friendsList.map { existing ->
                    if (existing.id.equals(peer.id, ignoreCase = true) ||
                        existing.name.equals(peer.name, ignoreCase = true)
                    ) {
                        existing.copy(
                            id = peer.id,
                            name = peer.name,
                            avatarUri = peer.avatarUri ?: existing.avatarUri,
                            avatarBase64 = peer.avatarBase64 ?: existing.avatarBase64,
                            avatarColor = peer.avatarColor,
                            status = peer.status,
                            currentRoomId = peer.currentRoomId,
                            lastKnownIp = peer.lastKnownIp ?: existing.lastKnownIp,
                            lastKnownControlPort = if (peer.lastKnownControlPort > 0) peer.lastKnownControlPort else existing.lastKnownControlPort
                        )
                    } else existing
                }
                appContext?.let { ctx -> PreferencesStorageManager.saveFriendsList(ctx, updatedFriends) }
                state.copy(friendsList = updatedFriends)
            }
        }
        multiplayerEngine.onFriendRequestReceived = { req, targetUserId, targetName ->
            val myAccount = _uiState.value.userAccount
            val isForMe = targetUserId.isBlank() || targetUserId.equals(myAccount.id, ignoreCase = true) ||
                (targetName.isNotBlank() && myAccount.name.contains(targetName, ignoreCase = true))
            if (isForMe) {
                _uiState.update { state ->
                    val updated = state.friendRequests.filterNot {
                        it.id == req.id || it.senderId.equals(req.senderId, ignoreCase = true)
                    } + req
                    state.copy(
                        friendRequests = updated,
                        incomingFriendRequestModal = req
                    )
                }
                appContext?.let { ctx ->
                    PreferencesStorageManager.saveFriendRequests(ctx, _uiState.value.friendRequests)
                }
            }
        }
        multiplayerEngine.onFriendAccepted = { friend, targetUserId ->
            val myAccount = _uiState.value.userAccount
            if (targetUserId.isBlank() || targetUserId.equals(myAccount.id, ignoreCase = true)) {
                _uiState.update { state ->
                    val updated = state.friendsList.filterNot {
                        it.id.equals(friend.id, ignoreCase = true) || it.name.equals(friend.name, ignoreCase = true)
                    } + friend
                    state.copy(
                        friendsList = updated,
                        statusMessage = "${friend.name} aceitou sua solicitação de amizade!"
                    )
                }
                appContext?.let { ctx ->
                    PreferencesStorageManager.saveFriendsList(ctx, _uiState.value.friendsList)
                }
            }
        }
        multiplayerEngine.onRoomInviteReceived = { invite, targetUserId, targetName ->
            val myAccount = _uiState.value.userAccount
            val isForMe = targetUserId.isBlank() ||
                targetUserId.equals(myAccount.id, ignoreCase = true) ||
                (targetName.isNotBlank() && myAccount.name.equals(targetName, ignoreCase = true))
            if (isForMe) {
                _uiState.update { state ->
                    state.copy(
                        incomingRoomInviteModal = invite,
                        statusMessage = "${invite.roomInfo.hostName} convidou você para o projeto ${invite.roomInfo.roomName}!"
                    )
                }
            }
        }
        multiplayerEngine.onDisconnected = { reason ->
            sentBrushFingerprints.clear()
            dismissedFriendBrushKeys.clear()
            val ctx = appContext
            val roomId = _uiState.value.activeRoomInfo?.roomId ?: lastActiveLanRoom?.roomId
            val peerId = _uiState.value.userAccount.id
            val vaultCount = if (ctx != null && !roomId.isNullOrBlank()) {
                com.example.engine.LanRecoveryVaultManager.peekPendingCount(ctx, roomId, peerId)
            } else 0
            _uiState.update {
                it.copy(
                    connectionStatus = com.example.model.ConnectionStatus.DISCONNECTED,
                    multiplayerRole = com.example.model.MultiplayerRole.NONE,
                    isLocalServerActive = false,
                    connectedFriend = null,
                    connectedFriends = emptyList(),
                    remoteCursors = emptyMap(),
                    remoteLiveStrokes = emptyMap(),
                    pendingFriendBrushOffer = null,
                    pendingLanVaultCount = vaultCount,
                    currentPingMs = 0,
                    statusMessage = if (vaultCount > 0) {
                        "$reason • $vaultCount traço(s) protegidos no cofre LAN."
                    } else reason
                )
            }
        }
        multiplayerEngine.onPeerCountChanged = { count ->
            _uiState.update { it.copy(connectedPeerCount = count) }
            val state = _uiState.value
            if (state.isLocalServerActive) {
                val room = state.activeRoomInfo
                appContext?.let { ctx ->
                    LocalServerForegroundService.startOrUpdate(
                        ctx,
                        room?.roomId ?: "KD-ROOM",
                        state.project.name,
                        transportLabel(state.preferences.networkTransportMode),
                        count
                    )
                }
            }
        }
    }

    private fun transportLabel(mode: NetworkTransportMode): String = when (mode) {
        NetworkTransportMode.WIFI_LAN -> "Wi-Fi 2.4G / 5G"
        NetworkTransportMode.WIFI_DIRECT -> "Wi-Fi Direct"
        NetworkTransportMode.BLUETOOTH -> "Bluetooth Offline"
    }

    private fun ensureTransportHelpers(ctx: Context) {
        if (wifiDirectHelper == null) {
            wifiDirectHelper = WifiDirectP2pHelper(
                context = ctx,
                onPeersChanged = { peers ->
                    _uiState.update { it.copy(wifiDirectPeers = peers) }
                },
                onP2pConnected = { isGroupOwner, groupOwnerIp ->
                    if (isGroupOwner) {
                        val refreshedIp = multiplayerEngine.refreshHostedHostIp(groupOwnerIp)
                        _uiState.update { state ->
                            state.copy(
                                activeRoomInfo = state.activeRoomInfo?.copy(hostIp = refreshedIp),
                                statusMessage = "Grupo Wi-Fi Direct pronto ($refreshedIp). Aguardando amigo!"
                            )
                        }
                        multiplayerEngine.startDiscovery(_uiState.value.userAccount, forceSubnetScan = false)
                    } else {
                        val shouldAutoJoin = autoJoinOnWifiDirectConnect
                        autoJoinOnWifiDirectConnect = false
                        viewModelScope.launch {
                            multiplayerEngine.exchangePeerHelloOverTcp(
                                groupOwnerIp,
                                MultiplayerStudioEngine.DEFAULT_CONTROL_PORT
                            )
                            multiplayerEngine.startDiscovery(_uiState.value.userAccount, forceSubnetScan = false)
                            if (shouldAutoJoin) {
                                val matchedRoom = _uiState.value.discoveredRooms.firstOrNull {
                                    it.hostIp == groupOwnerIp
                                } ?: com.example.model.RemoteRoomInfo(
                                    roomId = "WFD-$groupOwnerIp",
                                    roomName = "Sala Wi-Fi Direct",
                                    hostId = "WFD_HOST",
                                    hostName = "Parceiro Wi-Fi Direct",
                                    hostAvatarColor = 0xFF00E5FF,
                                    hostIp = groupOwnerIp,
                                    hostPort = MultiplayerStudioEngine.DEFAULT_TCP_PORT
                                )
                                joinRoom(matchedRoom)
                            }
                        }
                    }
                },
                onStatusMessage = { msg ->
                    _uiState.update { it.copy(statusMessage = msg) }
                },
                onHotspotStarted = { ssid, passphrase, hostIp ->
                    val refreshedIp = multiplayerEngine.refreshHostedHostIp(hostIp)
                    _uiState.update { state ->
                        state.copy(
                            hotspotActive = true,
                            hotspotSsid = ssid,
                            hotspotPassphrase = passphrase,
                            activeRoomInfo = state.activeRoomInfo?.copy(hostIp = refreshedIp),
                            statusMessage = "Hotspot Local ativo ($ssid). Conecte o amigo e entre na sala!"
                        )
                    }
                },
                onHotspotStopped = {
                    val refreshedIp = multiplayerEngine.refreshHostedHostIp(null)
                    _uiState.update { state ->
                        state.copy(
                            hotspotActive = false,
                            hotspotSsid = null,
                            hotspotPassphrase = null,
                            activeRoomInfo = state.activeRoomInfo?.copy(hostIp = refreshedIp)
                        )
                    }
                }
            )
        }
        if (bluetoothCoopManager == null) {
            bluetoothCoopManager = BluetoothCoopManager(
                context = ctx,
                scope = viewModelScope,
                onDevicesUpdated = { devices ->
                    _uiState.update { it.copy(bluetoothPeers = devices) }
                },
                onIncomingClientConnected = { input, output, remoteName, closeHandle ->
                    multiplayerEngine.attachExternalHostClientStream(
                        inputStream = input,
                        outputStream = output,
                        remoteLabel = remoteName,
                        remotePort = 0,
                        roomId = _uiState.value.activeRoomInfo?.roomId ?: "BT-ROOM",
                        closeHandle = closeHandle
                    )
                },
                onClientConnectedToHost = { input, output, remoteName, closeHandle ->
                    val account = _uiState.value.userAccount
                    val btRoom = com.example.model.RemoteRoomInfo(
                        roomId = "BT-${remoteName.take(8)}",
                        roomName = "Sala Bluetooth",
                        hostId = "BT_HOST",
                        hostName = remoteName,
                        hostAvatarColor = 0xFF00E5FF,
                        hostIp = "Bluetooth",
                        hostPort = 0
                    )
                    viewModelScope.launch(Dispatchers.Main) {
                        _uiState.update {
                            it.copy(
                                multiplayerRole = com.example.model.MultiplayerRole.CLIENT,
                                connectionStatus = com.example.model.ConnectionStatus.KNOCKING,
                                activeRoomInfo = btRoom,
                                statusMessage = "Conectado via Bluetooth com $remoteName! Aguardando permissão..."
                            )
                        }
                    }
                    multiplayerEngine.connectViaExternalStream(
                        inputStream = input,
                        outputStream = output,
                        user = account,
                        roomId = btRoom.roomId,
                        closeHandle = closeHandle
                    )
                },
                onStatusMessage = { msg ->
                    viewModelScope.launch(Dispatchers.Main) {
                        _uiState.update { it.copy(statusMessage = msg) }
                    }
                }
            )
        }
    }

    fun initializeWithContext(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        multiplayerEngine.bindContext(ctx)
        ensureTransportHelpers(ctx)

        val rawPrefs = if (isContextInitialized) {
            _uiState.value.preferences
        } else {
            PreferencesStorageManager.loadPreferences(ctx)
        }
        val currentPrefs = if (rawPrefs.appLanguage.isBlank()) {
            val detected = I18nManager.detectSystemLanguageCode(java.util.Locale.getDefault())
            val resolvedPrefs = rawPrefs.copy(appLanguage = detected)
            PreferencesStorageManager.savePreferences(ctx, resolvedPrefs)
            resolvedPrefs
        } else {
            NativeRustBridge.resolveLocale(rawPrefs.appLanguage)
            rawPrefs
        }

        val entries = ProjectCompressionManager.listAllSavedProjects(ctx, currentPrefs.customProjectsDirectory)
        val projects = if (entries.isNotEmpty()) entries.map { it.project } else ProjectStorageManager.loadAllProjects(ctx)

        if (isContextInitialized) {
            _uiState.update {
                it.copy(
                    savedProjects = projects,
                    savedProjectEntries = entries
                )
            }
            return
        }
        isContextInitialized = true

        NativeRustBridge.setPowerProfile(currentPrefs.rustPowerProfile.id)
        NativeRustBridge.setPowerSubModeJson(currentPrefs.rustPowerSubMode.id)
        multiplayerEngine.updateAdaptiveLanTickHz(currentPrefs.rustPowerSubMode.lanTickHz)
        NativeRustBridge.setRustModuleEnabled("lan_server", currentPrefs.isMultiplayerEnabled)
        NativeRustBridge.setActiveColor(_uiState.value.currentColor)
        val initialOrchestratorJson = NativeRustBridge.getOrchestratorStatusJson()

        val loadedAccount = PreferencesStorageManager.loadUserAccount(ctx)
        multiplayerEngine.updateLocalUser(loadedAccount)

        val loadedFriends = PreferencesStorageManager.loadFriendsList(ctx).map {
            it.copy(status = com.example.model.FriendStatus.OFFLINE, currentRoomId = null)
        }
        val loadedRequests = PreferencesStorageManager.loadFriendRequests(ctx)
        val loadedKritaBrushes = RustKritaBrushEngine.loadImportedBrushes(ctx)
        val loadedTroinhaPresets = PreferencesStorageManager.loadTroinhaPresets(ctx)
        val loadedBobPresets = PreferencesStorageManager.loadBobPresets(ctx)
        val loadedMangaPresets = PreferencesStorageManager.loadCustomMangaPresets(ctx)
        val loadedKhqEntries = KhqStorageEngine.listSavedKhqProjects(ctx)
        val loadedMangaFonts = MangaPreferencesStore.discoverLocalFonts(ctx)
        val loadedFontsTreeUri = MangaPreferencesStore.getFontsTreeUri(ctx)
        val loadedExportTreeUri = MangaPreferencesStore.getExportTreeUri(ctx)
        RamBudgetManager.applyGlobalRamCeilings(ctx)
        RenderBackendManager.updateSelectedX86Adapter(currentPrefs.selectedX86GpuAdapter)
        RenderBackendManager.selectBackend(currentPrefs.renderBackend)
        val initialDiag = RenderBackendManager.buildDiagnosticsSnapshot()
        val overrides = PreferencesStorageManager.loadBrushOverrides(ctx)
        val effectiveNativePresets = BrushPreset.ALL_NATIVE_PRESETS.map { BrushPreset.applyOverride(it, overrides[it.id]) }
        val activePresetNow = effectiveNativePresets.firstOrNull { it.id == _uiState.value.activeBrushPreset.id }
            ?: _uiState.value.activeBrushPreset
        val activeHostedRoom = multiplayerEngine.getActiveRoomSnapshot().takeIf { multiplayerEngine.isHostingSessionActive() }
        val activeHostedProj = multiplayerEngine.getHostedProjectSnapshot().takeIf { activeHostedRoom != null }
        val activePeers = if (activeHostedRoom != null) multiplayerEngine.getConnectedPeersSnapshot() else emptyList()
        _uiState.update {
            it.copy(
                project = activeHostedProj ?: it.project,
                savedProjects = projects,
                savedProjectEntries = entries,
                savedKhqProjects = loadedKhqEntries,
                mangaCustomPresets = loadedMangaPresets,
                mangaAvailableLocalFonts = loadedMangaFonts,
                mangaFontsFolderUri = loadedFontsTreeUri,
                mangaExportFolderUri = loadedExportTreeUri,
                gpuDiagnostics = initialDiag,
                preferences = currentPrefs,
                userAccount = loadedAccount,
                friendsList = loadedFriends,
                friendRequests = loadedRequests,
                importedKritaBrushes = loadedKritaBrushes,
                nativeBrushPresets = effectiveNativePresets,
                troinhaPresets = loadedTroinhaPresets,
                bobPresets = loadedBobPresets,
                activeBrushPreset = activePresetNow,
                brushSize = activePresetNow.defaultSize,
                brushOpacity = activePresetNow.defaultOpacity,
                rustOrchestratorStatusJson = initialOrchestratorJson,
                multiplayerRole = if (activeHostedRoom != null) com.example.model.MultiplayerRole.HOST else it.multiplayerRole,
                connectionStatus = if (activeHostedRoom != null) com.example.model.ConnectionStatus.CONNECTED else it.connectionStatus,
                activeRoomInfo = activeHostedRoom ?: it.activeRoomInfo,
                isLocalServerActive = activeHostedRoom != null,
                connectedFriends = activePeers,
                exportSettings = it.exportSettings.copy(
                    preferredBackend = currentPrefs.videoBackend,
                    allowCppFallback = currentPrefs.allowCppFallback,
                    align16pxForMp4 = currentPrefs.enable16pxMp4Alignment,
                    fpsOverride = (activeHostedProj ?: it.project).fps.coerceIn(1, 60)
                ),
                nativeRustExportState = NativeModuleManager.rustExportState.value,
                nativeCppVideoState = NativeModuleManager.cppVideoState.value
            )
        }

        if (!loadedAccount.avatarUri.isNullOrBlank() && loadedAccount.avatarBase64.isNullOrBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                val (persistedUri, b64) = com.example.engine.AvatarTransferHelper.prepareLocalAvatar(
                    ctx,
                    loadedAccount.avatarUri
                )
                if (b64 != null) {
                    val syncedAcc = _uiState.value.userAccount.copy(avatarUri = persistedUri, avatarBase64 = b64)
                    PreferencesStorageManager.saveUserAccount(ctx, syncedAcc)
                    multiplayerEngine.updateLocalUser(syncedAcc)
                    withContext(Dispatchers.Main) {
                        _uiState.update { it.copy(userAccount = syncedAcc) }
                    }
                    multiplayerEngine.broadcastAccountPresence(syncedAcc)
                }
            }
        }

        if (!currentPrefs.tabletSettings.customCursorPath.isNullOrBlank() && loadedAccount.customCursorBase64.isNullOrBlank()) {
            val cursorPath = currentPrefs.tabletSettings.customCursorPath
            viewModelScope.launch(Dispatchers.IO) {
                val cursorB64 = CursorHelper.encodeCursorFileToBase64(cursorPath)
                if (cursorB64 != null) {
                    val syncedAcc = _uiState.value.userAccount.copy(customCursorBase64 = cursorB64)
                    PreferencesStorageManager.saveUserAccount(ctx, syncedAcc)
                    multiplayerEngine.updateLocalUser(syncedAcc)
                    withContext(Dispatchers.Main) {
                        _uiState.update { it.copy(userAccount = syncedAcc) }
                    }
                }
            }
        }

        if (currentPrefs.isMultiplayerEnabled) {
            multiplayerEngine.startDiscovery(loadedAccount)
        }
    }

    fun refreshSavedProjects(context: Context) {
        val customPath = _uiState.value.preferences.customProjectsDirectory
        val entries = ProjectCompressionManager.listAllSavedProjects(context, customPath)
        val projects = entries.map { it.project }
        val khqEntries = KhqStorageEngine.listSavedKhqProjects(context)
        _uiState.update {
            it.copy(
                savedProjects = projects,
                savedProjectEntries = entries,
                savedKhqProjects = khqEntries
            )
        }
    }

    // --- Persistent Preferences Helper ---

    private fun updatePreferences(block: (AppPreferences) -> AppPreferences) {
        _uiState.update { state ->
            val newPrefs = block(state.preferences)
            appContext?.let { ctx ->
                PreferencesStorageManager.savePreferences(ctx, newPrefs)
            }
            state.copy(preferences = newPrefs)
        }
    }

    // --- Navigation Screens & Project Lifecycle ---

    fun navigateTo(screen: AppScreen) {
        val state = _uiState.value
        if (state.currentScreen == AppScreen.EDITOR && screen != AppScreen.EDITOR) {
            pausePlayback()
            if (state.multiplayerRole == com.example.model.MultiplayerRole.CLIENT) {
                leaveRemoteSessionAsVisitor(appContext, targetScreen = screen)
                return
            } else {
                appContext?.let { ctx ->
                    closeAndSaveCurrentProject(ctx)
                }
            }
        }
        _uiState.update { it.copy(currentScreen = screen) }
    }

    fun setUiMode(mode: AppUiMode) {
        val inferredOverride = when (mode) {
            AppUiMode.PC -> com.example.model.DeviceInterfaceOverride.DESKTOP
            AppUiMode.MOBILE -> com.example.model.DeviceInterfaceOverride.MOBILE
        }
        updatePreferences { it.copy(uiMode = mode, deviceInterfaceOverride = inferredOverride) }
    }

    fun setDeviceInterfaceOverride(override: com.example.model.DeviceInterfaceOverride) {
        updatePreferences { prefs ->
            val nextMode = when (override) {
                com.example.model.DeviceInterfaceOverride.MOBILE -> AppUiMode.MOBILE
                com.example.model.DeviceInterfaceOverride.DESKTOP,
                com.example.model.DeviceInterfaceOverride.ANDROID_TV -> AppUiMode.PC
                com.example.model.DeviceInterfaceOverride.AUTO,
                com.example.model.DeviceInterfaceOverride.FOLDABLE_DUAL,
                com.example.model.DeviceInterfaceOverride.TABLET -> prefs.uiMode
            }
            prefs.copy(
                deviceInterfaceOverride = override,
                uiMode = nextMode
            )
        }
    }

    fun setUseAutoDeviceScale(enabled: Boolean) {
        updatePreferences { it.copy(useAutoDeviceScale = enabled) }
    }

    fun setWorkspaceUiTheme(workspaceTheme: com.example.model.WorkspaceUiTheme) {
        updatePreferences { it.copy(workspaceUiTheme = workspaceTheme) }
    }

    fun setTheme(theme: com.example.model.KodanimaTheme) {
        updatePreferences { it.copy(theme = theme) }
    }

    fun setTimelineLayoutMode(mode: com.example.model.TimelineLayoutMode) {
        updatePreferences { it.copy(timelineLayoutMode = mode) }
    }

    fun updateTabletSettings(settings: TabletDriverSettings) {
        updatePreferences { it.copy(tabletSettings = settings) }
    }

    fun setUiScale(scale: Float) {
        updatePreferences { it.copy(uiScale = scale.coerceIn(0.55f, 1.30f), useAutoDeviceScale = false) }
    }

    fun updateKeyboardShortcuts(bindings: Map<ShortcutAction, KeyboardShortcutBinding>) {
        val merged = ShortcutRegistry.defaultMap().toMutableMap()
        bindings.forEach { (action, binding) ->
            merged[action] = binding.copy(action = action)
        }
        updatePreferences { it.copy(keyboardShortcuts = merged) }
        _uiState.update { it.copy(statusMessage = "Atalhos de teclado salvos!") }
    }

    fun resetKeyboardShortcutsToFactory(): Map<ShortcutAction, KeyboardShortcutBinding> {
        val defaults = ShortcutRegistry.defaultMap()
        updatePreferences { it.copy(keyboardShortcuts = defaults) }
        _uiState.update { it.copy(statusMessage = "Atalhos redefinidos para o padrão de fábrica.") }
        return defaults
    }

    fun updateTouchGestures(gestures: Map<MultiFingerGesture, GestureAction>) {
        val merged = TouchGestureRegistry.defaultMap().toMutableMap()
        gestures.forEach { (g, act) -> merged[g] = act }
        updatePreferences { it.copy(touchGestures = merged) }
        _uiState.update { it.copy(statusMessage = "Gestos de toque salvos!") }
    }

    fun resetTouchGesturesToFactory(): Map<MultiFingerGesture, GestureAction> {
        val defaults = TouchGestureRegistry.defaultMap()
        updatePreferences { it.copy(touchGestures = defaults) }
        _uiState.update { it.copy(statusMessage = "Gestos redefinidos para o padrão de fábrica.") }
        return defaults
    }

    fun setAutoPromptFriendBrushes(enabled: Boolean) {
        updatePreferences { it.copy(autoPromptFriendBrushes = enabled) }
        if (!enabled) {
            _uiState.update { it.copy(pendingFriendBrushOffer = null) }
        }
    }

    fun executeMultiFingerGesture(
        gesture: MultiFingerGesture,
        onResetMangaView: (() -> Unit)? = null
    ) {
        val state = _uiState.value
        val action = state.preferences.touchGestures[gesture]
            ?: TouchGestureRegistry.defaultMap()[gesture]
            ?: GestureAction.DISABLED
        if (state.currentScreen == AppScreen.MANGA_EDITOR && state.activeMangaProject != null) {
            val proj = state.activeMangaProject
            when (action) {
                GestureAction.UNDO -> mangaUndo()
                GestureAction.REDO -> mangaRedo()
                GestureAction.COPY_PASTE_MENU -> {
                    _uiState.update { it.copy(isQuickGestureMenuOpen = !it.isQuickGestureMenuOpen) }
                }
                GestureAction.CLEAR_ACTIVE_LAYER -> clearActiveMangaLayer()
                GestureAction.TOGGLE_ZEN_FULLSCREEN -> toggleZenMode()
                GestureAction.PREV_FRAME -> {
                    val prevIdx = (proj.activePageIndex - 1).coerceAtLeast(0)
                    selectMangaPage(prevIdx)
                }
                GestureAction.NEXT_FRAME -> {
                    val nextIdx = (proj.activePageIndex + 1).coerceAtMost((proj.pages.size - 1).coerceAtLeast(0))
                    selectMangaPage(nextIdx)
                }
                GestureAction.RESET_CAMERA -> onResetMangaView?.invoke() ?: resetCanvasTransform()
                GestureAction.TOGGLE_GRID_RULER -> toggleGridRuler()
                GestureAction.DISABLED -> Unit
            }
            return
        }
        when (action) {
            GestureAction.UNDO -> undo()
            GestureAction.REDO -> redo()
            GestureAction.COPY_PASTE_MENU -> {
                _uiState.update { it.copy(isQuickGestureMenuOpen = !it.isQuickGestureMenuOpen) }
            }
            GestureAction.CLEAR_ACTIVE_LAYER -> clearActiveLayer()
            GestureAction.TOGGLE_ZEN_FULLSCREEN -> toggleZenMode()
            GestureAction.PREV_FRAME -> prevFrame()
            GestureAction.NEXT_FRAME -> nextFrame()
            GestureAction.RESET_CAMERA -> resetCanvasTransform()
            GestureAction.TOGGLE_GRID_RULER -> toggleGridRuler()
            GestureAction.DISABLED -> Unit
        }
    }

    fun closeQuickGestureMenu() {
        _uiState.update { it.copy(isQuickGestureMenuOpen = false) }
    }

    fun toggleGridRuler() {
        _uiState.update {
            val next = it.gridRulerSettings.copy(isEnabled = !it.gridRulerSettings.isEnabled)
            it.copy(
                gridRulerSettings = next,
                statusMessage = if (next.isEnabled) "Régua quadriculada ativada!" else "Régua quadriculada desativada."
            )
        }
    }

    fun updateGridRulerSettings(settings: GridRulerSettings) {
        _uiState.update {
            it.copy(
                gridRulerSettings = settings.copy(
                    cellSizePx = settings.cellSizePx.coerceIn(12f, 256f),
                    opacity = settings.opacity.coerceIn(0.1f, 1.0f),
                    lineCountX = settings.lineCountX.coerceIn(2, 64),
                    lineCountY = settings.lineCountY.coerceIn(2, 64),
                    lineThicknessDp = settings.lineThicknessDp.coerceIn(0.4f, 6.0f)
                )
            )
        }
    }

    fun togglePerspectiveRuler() {
        _uiState.update {
            val next = it.perspectiveRulerSettings.copy(isEnabled = !it.perspectiveRulerSettings.isEnabled)
            it.copy(
                perspectiveRulerSettings = next,
                statusMessage = if (next.isEnabled) "Régua de perspectiva ativada (${next.vanishingPointsCount} ponto(s))!" else "Régua de perspectiva desativada."
            )
        }
    }

    fun updatePerspectiveRulerSettings(settings: PerspectiveRulerSettings) {
        _uiState.update {
            it.copy(
                perspectiveRulerSettings = settings.copy(
                    vanishingPointsCount = settings.vanishingPointsCount.coerceIn(1, 3),
                    opacity = settings.opacity.coerceIn(0.1f, 1.0f)
                )
            )
        }
    }

    fun updatePerspectiveVanishingPoint(vpIdx: Int, xRatio: Float, yRatio: Float) {
        val cx = xRatio.coerceIn(-0.4f, 1.4f)
        val cy = yRatio.coerceIn(-0.4f, 1.4f)
        _uiState.update { state ->
            val p = state.perspectiveRulerSettings
            val updated = when (vpIdx) {
                0 -> p.copy(vp1XRatio = cx, vp1YRatio = cy)
                1 -> p.copy(vp2XRatio = cx, vp2YRatio = cy)
                else -> p.copy(vp3XRatio = cx, vp3YRatio = cy)
            }
            state.copy(perspectiveRulerSettings = updated)
        }
    }

    internal fun handleIncomingBrushDefinition(senderId: String, senderName: String, preset: BrushPreset) {
        val currState = _uiState.value
        val isFromSelf = senderId.equals(currState.userAccount.id, ignoreCase = true)
        if (!isFromSelf && currState.preferences.autoPromptFriendBrushes) {
            val fp = RustKritaBrushEngine.brushFingerprint(preset)
            val alreadyOwned = currState.importedKritaBrushes.any {
                RustKritaBrushEngine.brushFingerprint(it) == fp
            } || currState.nativeBrushPresets.any {
                RustKritaBrushEngine.brushFingerprint(it) == fp
            }
            val dismissKey = "$senderId|$fp"
            if (!alreadyOwned && dismissKey !in dismissedFriendBrushKeys) {
                _uiState.update {
                    it.copy(
                        pendingFriendBrushOffer = FriendBrushOffer(
                            senderId = senderId,
                            senderName = senderName,
                            brushPreset = preset
                        )
                    )
                }
            }
        }
    }

    fun acceptFriendBrushOffer(context: Context) {
        val offer = _uiState.value.pendingFriendBrushOffer ?: return
        val currentImported = _uiState.value.importedKritaBrushes
        val (updatedList, savedPreset) = RustKritaBrushEngine.saveSingleImportedBrush(context, offer.brushPreset, currentImported)
        _uiState.update { state ->
            state.copy(
                importedKritaBrushes = updatedList,
                pendingFriendBrushOffer = null,
                statusMessage = "Brush '${savedPreset.namePt}' de ${offer.senderName} baixado para seus pincéis!"
            )
        }
    }

    fun declineFriendBrushOffer() {
        val offer = _uiState.value.pendingFriendBrushOffer ?: return
        val fp = RustKritaBrushEngine.brushFingerprint(offer.brushPreset)
        dismissedFriendBrushKeys.add("${offer.senderId}|$fp")
        _uiState.update { it.copy(pendingFriendBrushOffer = null) }
    }

    fun setBezierNodes(nodes: List<BezierNode>) {
        _uiState.update { it.copy(bezierNodes = nodes) }
    }

    fun toggleBezierClosed() {
        _uiState.update { it.copy(isBezierClosed = !it.isBezierClosed) }
    }

    fun undoLastBezierNode() {
        _uiState.update { state ->
            if (state.bezierNodes.isEmpty()) state
            else state.copy(bezierNodes = state.bezierNodes.dropLast(1))
        }
    }

    fun clearBezierNodes() {
        _uiState.update { it.copy(bezierNodes = emptyList(), isBezierClosed = false) }
    }

    fun confirmBezierCurve() {
        val state = _uiState.value
        if (state.bezierNodes.isEmpty()) return
        val sampledPts = sampleCubicBezierNodesToStrokePoints(
            nodes = state.bezierNodes,
            closed = state.isBezierClosed,
            samplesPerSegment = 24
        )
        if (sampledPts.isNotEmpty()) {
            addStrokeToCurrentLayer(
                DrawingStroke(
                    tool = ToolType.BEZIER_PEN,
                    color = state.currentColor,
                    brushSize = state.brushSize,
                    opacity = state.brushOpacity,
                    points = sampledPts,
                    brushPresetId = state.activeBrushPreset.id,
                    customBrushParams = state.activeBrushPreset.dynamicParams.toCompactJson()
                )
            )
        }
        _uiState.update { it.copy(bezierNodes = emptyList(), isBezierClosed = false) }
    }

    fun setCursorColor(color: Long) {
        updatePreferences { it.copy(tabletSettings = it.tabletSettings.copy(cursorColor = color)) }
    }

    fun setChunkCullingEnabled(enabled: Boolean) {
        updatePreferences { it.copy(enableChunkCulling = enabled) }
    }

    fun setGpuAccelerationEnabled(enabled: Boolean) {
        updatePreferences { it.copy(enableGpuAcceleration = enabled) }
    }

    fun setLowPowerMode(enabled: Boolean) {
        val nextProfile = if (enabled) RustPowerProfile.ECO else RustPowerProfile.NORMAL
        val nextSub = com.example.model.RustPowerSubMode.defaultForProfile(nextProfile)
        NativeRustBridge.setPowerSubModeJson(nextSub.id)
        val statusJson = NativeRustBridge.setPowerProfile(nextProfile.id)
        multiplayerEngine.updateAdaptiveLanTickHz(nextSub.lanTickHz)
        updatePreferences {
            it.copy(
                lowPowerMode = enabled,
                rustPowerProfile = nextProfile,
                rustPowerSubMode = nextSub
            )
        }
        _uiState.update { it.copy(rustOrchestratorStatusJson = statusJson) }
    }

    fun setRustPowerProfile(profile: RustPowerProfile) {
        val nextSub = com.example.model.RustPowerSubMode.defaultForProfile(profile)
        NativeRustBridge.setPowerSubModeJson(nextSub.id)
        val statusJson = NativeRustBridge.setPowerProfile(profile.id)
        multiplayerEngine.updateAdaptiveLanTickHz(nextSub.lanTickHz)
        updatePreferences {
            it.copy(
                rustPowerProfile = profile,
                rustPowerSubMode = nextSub,
                lowPowerMode = (profile == RustPowerProfile.ECO)
            )
        }
        _uiState.update { it.copy(rustOrchestratorStatusJson = statusJson) }
    }

    fun setRustPowerSubMode(subMode: com.example.model.RustPowerSubMode) {
        NativeRustBridge.setPowerSubModeJson(subMode.id)
        val statusJson = NativeRustBridge.setPowerProfile(subMode.parentProfile.id)
        multiplayerEngine.updateAdaptiveLanTickHz(subMode.lanTickHz)
        updatePreferences {
            it.copy(
                rustPowerProfile = subMode.parentProfile,
                rustPowerSubMode = subMode,
                lowPowerMode = (subMode.parentProfile == RustPowerProfile.ECO)
            )
        }
        _uiState.update { it.copy(rustOrchestratorStatusJson = statusJson) }
    }

    fun setRustModuleEnabled(moduleId: String, enabled: Boolean) {
        if (moduleId.equals("lan_server", ignoreCase = true)) {
            setMultiplayerEnabled(enabled)
            return
        }
        val statusJson = NativeRustBridge.setRustModuleEnabled(moduleId, enabled)
        _uiState.update { it.copy(rustOrchestratorStatusJson = statusJson) }
    }

    fun setVideoBackend(backend: VideoBackend) {
        updatePreferences { it.copy(videoBackend = backend) }
        _uiState.update {
            it.copy(
                exportSettings = it.exportSettings.copy(preferredBackend = backend),
                statusMessage = "Backend de vídeo definido: ${backend.labelPt}"
            )
        }
    }

    fun setAllowCppFallback(allow: Boolean) {
        updatePreferences { it.copy(allowCppFallback = allow) }
        _uiState.update {
            it.copy(
                exportSettings = it.exportSettings.copy(allowCppFallback = allow)
            )
        }
    }

    fun setEnable16pxMp4Alignment(enabled: Boolean) {
        updatePreferences { it.copy(enable16pxMp4Alignment = enabled) }
        _uiState.update {
            it.copy(
                exportSettings = it.exportSettings.copy(align16pxForMp4 = enabled)
            )
        }
    }

    fun setRenderBackend(backend: RenderBackend) {
        val active = RenderBackendManager.selectBackend(backend)
        updatePreferences { it.copy(renderBackend = backend) }
        _uiState.update {
            it.copy(
                gpuDiagnostics = RenderBackendManager.buildDiagnosticsSnapshot(),
                statusMessage = if (active == backend) {
                    "Backend gráfico alterado para ${active.labelPt}."
                } else {
                    RenderBackendManager.lastError.ifBlank { "Fallback automático para ${active.labelPt}." }
                }
            )
        }
    }

    fun setSelectedX86GpuAdapter(adapterId: String) {
        RenderBackendManager.updateSelectedX86Adapter(adapterId)
        updatePreferences { it.copy(selectedX86GpuAdapter = adapterId) }
        _uiState.update {
            it.copy(gpuDiagnostics = RenderBackendManager.buildDiagnosticsSnapshot())
        }
    }

    fun setThermalStateForRust(thermalCode: String) {
        val statusJson = NativeRustBridge.setThermalState(thermalCode)
        _uiState.update { it.copy(rustOrchestratorStatusJson = statusJson) }
    }

    fun notifyStylusPenUp() {
        NativeRustBridge.notifyPenUp()
        _uiState.update { it.copy(rustOrchestratorStatusJson = NativeRustBridge.getOrchestratorStatusJson()) }
    }

    fun refreshRustOrchestratorStatus() {
        _uiState.update { it.copy(rustOrchestratorStatusJson = NativeRustBridge.getOrchestratorStatusJson()) }
    }

    fun setAppLanguage(langCode: String) {
        val resolved = NativeRustBridge.resolveLocale(langCode)
        runCatching { Locale.setDefault(Locale.forLanguageTag(resolved)) }
        updatePreferences { it.copy(appLanguage = resolved) }
    }

    fun setAutoCompressOnClose(enabled: Boolean) {
        updatePreferences { it.copy(autoCompressOnClose = enabled) }
    }

    fun setCustomProjectsDirectory(path: String) {
        updatePreferences { it.copy(customProjectsDirectory = path) }
    }

    fun compactAllProjectsNow(context: Context): Int {
        val customPath = _uiState.value.preferences.customProjectsDirectory
        val count = ProjectCompressionManager.compactAllWorkingProjects(context, customPath)
        refreshSavedProjects(context)
        return count
    }

    fun selectBrushPreset(preset: BrushPreset) {
        val state = _uiState.value
        val resolved = state.nativeBrushPresets.firstOrNull { it.id == preset.id }
            ?: state.importedKritaBrushes.firstOrNull { it.id == preset.id }
            ?: preset
        _uiState.update {
            it.copy(
                activeBrushPreset = resolved,
                selectedTool = resolved.toolType,
                brushSize = resolved.defaultSize,
                brushOpacity = resolved.defaultOpacity
            )
        }
        shareImportedBrushIfNeeded(resolved)
    }

    private fun shareImportedBrushIfNeeded(preset: BrushPreset) {
        val state = _uiState.value
        if (state.multiplayerRole == com.example.model.MultiplayerRole.NONE) return
        val factoryMatch = BrushPreset.getFactoryNativePresetById(preset.id)
        val isModifiedOrCustom = preset.isImportedKrita ||
            preset.dynamicParams.customBrushStyle.isNotBlank() ||
            factoryMatch == null ||
            RustKritaBrushEngine.brushFingerprint(factoryMatch) != RustKritaBrushEngine.brushFingerprint(preset)
        if (!isModifiedOrCustom) return
        val fp = RustKritaBrushEngine.brushFingerprint(preset)
        if (sentBrushFingerprints.add(fp)) {
            multiplayerEngine.sendBrushDefinition(
                senderId = state.userAccount.id,
                senderName = state.userAccount.name,
                preset = preset
            )
        }
    }

    fun forceShareActiveBrush() {
        val state = _uiState.value
        if (state.multiplayerRole == com.example.model.MultiplayerRole.NONE) return
        val preset = state.activeBrushPreset
        val fp = RustKritaBrushEngine.brushFingerprint(preset)
        sentBrushFingerprints.add(fp)
        multiplayerEngine.sendBrushDefinition(
            senderId = state.userAccount.id,
            senderName = state.userAccount.name,
            preset = preset
        )
        _uiState.update { it.copy(statusMessage = "Pincel '${preset.namePt}' enviado para os amigos na sala!") }
    }

    fun openBrushStudio() {
        _uiState.update { it.copy(selectedTool = ToolType.BRUSH, isBrushStudioOpen = true) }
    }

    fun closeBrushStudio() {
        _uiState.update { it.copy(isBrushStudioOpen = false) }
    }

    fun toggleBrushStudio() {
        _uiState.update {
            val opening = !it.isBrushStudioOpen
            it.copy(
                selectedTool = if (opening) ToolType.BRUSH else it.selectedTool,
                isBrushStudioOpen = opening
            )
        }
    }

    fun saveBrushCustomization(
        context: Context,
        preset: BrushPreset,
        newSize: Float,
        newOpacity: Float,
        newParams: com.example.model.BrushDynamicParams
    ) {
        val clampedSize = newSize.coerceIn(1f, 100f)
        val clampedOpacity = newOpacity.coerceIn(0.05f, 1.0f)
        val updatedPreset = preset.copy(
            defaultSize = clampedSize,
            defaultOpacity = clampedOpacity,
            engineKind = newParams.engineKind,
            dynamicParams = newParams
        )
        if (preset.isImportedKrita) {
            val updatedList = RustKritaBrushEngine.updateImportedBrush(context, updatedPreset)
            _uiState.update { state ->
                val isCurrent = state.activeBrushPreset.id == updatedPreset.id
                state.copy(
                    importedKritaBrushes = updatedList,
                    activeBrushPreset = if (isCurrent) updatedPreset else state.activeBrushPreset,
                    brushSize = if (isCurrent) clampedSize else state.brushSize,
                    brushOpacity = if (isCurrent) clampedOpacity else state.brushOpacity,
                    statusMessage = "Brush '${updatedPreset.namePt}' salvo!"
                )
            }
        } else {
            val override = com.example.model.BrushOverride(
                brushId = preset.id,
                defaultSize = clampedSize,
                defaultOpacity = clampedOpacity,
                dynamicParams = newParams
            )
            val overrides = PreferencesStorageManager.saveBrushOverride(context, override)
            val refreshedNatives = BrushPreset.ALL_NATIVE_PRESETS.map { BrushPreset.applyOverride(it, overrides[it.id]) }
            val finalPreset = refreshedNatives.firstOrNull { it.id == preset.id } ?: updatedPreset
            _uiState.update { state ->
                val isCurrent = state.activeBrushPreset.id == preset.id
                state.copy(
                    nativeBrushPresets = refreshedNatives,
                    activeBrushPreset = if (isCurrent) finalPreset else state.activeBrushPreset,
                    brushSize = if (isCurrent) finalPreset.defaultSize else state.brushSize,
                    brushOpacity = if (isCurrent) finalPreset.defaultOpacity else state.brushOpacity,
                    statusMessage = "Configurações de '${finalPreset.namePt}' salvas!"
                )
            }
        }
    }

    fun resetBrushCustomization(context: Context, preset: BrushPreset): BrushPreset {
        if (preset.isImportedKrita) {
            val (updatedList, restored) = RustKritaBrushEngine.resetImportedBrushToFactory(context, preset.id)
            val finalPreset = restored ?: preset
            _uiState.update { state ->
                val isCurrent = state.activeBrushPreset.id == preset.id
                state.copy(
                    importedKritaBrushes = updatedList,
                    activeBrushPreset = if (isCurrent) finalPreset else state.activeBrushPreset,
                    brushSize = if (isCurrent) finalPreset.defaultSize else state.brushSize,
                    brushOpacity = if (isCurrent) finalPreset.defaultOpacity else state.brushOpacity,
                    statusMessage = "Brush '${finalPreset.namePt}' restaurado ao padrão."
                )
            }
            return finalPreset
        } else {
            val overrides = PreferencesStorageManager.resetBrushOverride(context, preset.id)
            val refreshedNatives = BrushPreset.ALL_NATIVE_PRESETS.map { BrushPreset.applyOverride(it, overrides[it.id]) }
            val factoryPreset = BrushPreset.getFactoryNativePresetById(preset.id) ?: preset
            _uiState.update { state ->
                val isCurrent = state.activeBrushPreset.id == preset.id
                state.copy(
                    nativeBrushPresets = refreshedNatives,
                    activeBrushPreset = if (isCurrent) factoryPreset else state.activeBrushPreset,
                    brushSize = if (isCurrent) factoryPreset.defaultSize else state.brushSize,
                    brushOpacity = if (isCurrent) factoryPreset.defaultOpacity else state.brushOpacity,
                    statusMessage = "'${factoryPreset.namePt}' restaurado ao padrão de fábrica."
                )
            }
            return factoryPreset
        }
    }

    // --- Troinha & Bob Custom Brush Presets (Max 10 each + Dice Randomizer + Exclusive Shortcuts) ---

    fun randomizeTroinhaMechanics(
        currentParams: com.example.model.BrushDynamicParams,
        nextSeed: Long = System.currentTimeMillis()
    ): com.example.model.BrushDynamicParams {
        val pool = listOf("lorico", "bristle", "chisel", "scatter", "dots")
        val r = kotlin.random.Random(nextSeed)
        val first = pool[r.nextInt(pool.size)]
        val second = pool.filter { it != first }.let { it[r.nextInt(it.size)] }
        return currentParams.copy(
            customBrushStyle = "troinha",
            troinhaDiceSeed = nextSeed,
            troinhaMixedMechanics = "$first+$second",
            spacing = (0.07f + r.nextFloat() * 0.16f).coerceIn(0.06f, 0.28f),
            hardness = (0.45f + r.nextFloat() * 0.50f).coerceIn(0.4f, 0.98f)
        )
    }

    fun saveTroinhaPreset(
        context: Context,
        name: String,
        size: Float,
        opacity: Float,
        params: com.example.model.BrushDynamicParams,
        shortcutKeyCode: Int = 0,
        shortcutCtrl: Boolean = false,
        shortcutShift: Boolean = false
    ): Boolean {
        val cleanName = name.trim().ifBlank { "Troinha Preset" }
        val existing = _uiState.value.troinhaPresets.toMutableList()
        val matchIdx = existing.indexOfFirst { it.name.equals(cleanName, ignoreCase = true) }
        if (matchIdx < 0 && existing.size >= com.example.model.TroinhaCustomPreset.MAX_PRESETS) {
            _uiState.update { it.copy(statusMessage = "Limite de 10 presets do Pincel Troinha atingido!") }
            return false
        }
        val item = com.example.model.TroinhaCustomPreset(
            id = if (matchIdx >= 0) existing[matchIdx].id else java.util.UUID.randomUUID().toString(),
            name = cleanName,
            shortcutKeyCode = shortcutKeyCode,
            shortcutCtrl = shortcutCtrl,
            shortcutShift = shortcutShift,
            defaultSize = size.coerceIn(1f, 100f),
            defaultOpacity = opacity.coerceIn(0.05f, 1f),
            dynamicParams = params.copy(customBrushStyle = "troinha")
        )
        if (matchIdx >= 0) existing[matchIdx] = item else existing.add(item)
        PreferencesStorageManager.saveTroinhaPresets(context, existing)
        _uiState.update { it.copy(troinhaPresets = existing, statusMessage = "Preset Troinha '$cleanName' salvo!") }
        return true
    }

    fun deleteTroinhaPreset(context: Context, id: String) {
        val updated = _uiState.value.troinhaPresets.filterNot { it.id == id }
        PreferencesStorageManager.saveTroinhaPresets(context, updated)
        _uiState.update { it.copy(troinhaPresets = updated, statusMessage = "Preset Troinha removido.") }
    }

    fun selectTroinhaPreset(preset: com.example.model.TroinhaCustomPreset) {
        val baseTroinha = _uiState.value.nativeBrushPresets.firstOrNull { it.id == 19 }
            ?: BrushPreset.CUSTOM_STUDIO_6_PRESETS.first { it.id == 19 }
        val resolved = baseTroinha.copy(
            namePt = preset.name,
            shortLabel = preset.name.take(12),
            defaultSize = preset.defaultSize,
            defaultOpacity = preset.defaultOpacity,
            dynamicParams = preset.dynamicParams.copy(customBrushStyle = "troinha")
        )
        _uiState.update {
            it.copy(
                activeBrushPreset = resolved,
                selectedTool = ToolType.BRUSH,
                brushSize = resolved.defaultSize,
                brushOpacity = resolved.defaultOpacity,
                statusMessage = "Troinha: ${preset.name}"
            )
        }
        shareImportedBrushIfNeeded(resolved)
    }

    fun assignTroinhaPresetShortcut(
        context: Context,
        id: String,
        keyCode: Int,
        ctrl: Boolean,
        shift: Boolean
    ) {
        val updated = _uiState.value.troinhaPresets.map {
            if (it.id == id) it.copy(shortcutKeyCode = keyCode, shortcutCtrl = ctrl, shortcutShift = shift) else it
        }
        PreferencesStorageManager.saveTroinhaPresets(context, updated)
        _uiState.update { it.copy(troinhaPresets = updated, statusMessage = "Atalho exclusivo Troinha salvo!") }
    }

    fun saveBobPreset(
        context: Context,
        name: String,
        size: Float,
        opacity: Float,
        params: com.example.model.BrushDynamicParams
    ): Boolean {
        val cleanName = name.trim().ifBlank { "Bob Cenário" }
        val existing = _uiState.value.bobPresets.toMutableList()
        val matchIdx = existing.indexOfFirst { it.name.equals(cleanName, ignoreCase = true) }
        if (matchIdx < 0 && existing.size >= com.example.model.BobCustomPreset.MAX_PRESETS) {
            _uiState.update { it.copy(statusMessage = "Limite de 10 presets do Pincel Bob atingido!") }
            return false
        }
        val item = com.example.model.BobCustomPreset(
            id = if (matchIdx >= 0) existing[matchIdx].id else java.util.UUID.randomUUID().toString(),
            name = cleanName,
            defaultSize = size.coerceIn(1f, 100f),
            defaultOpacity = opacity.coerceIn(0.05f, 1f),
            dynamicParams = params.copy(customBrushStyle = "bob")
        )
        if (matchIdx >= 0) existing[matchIdx] = item else existing.add(item)
        PreferencesStorageManager.saveBobPresets(context, existing)
        _uiState.update { it.copy(bobPresets = existing, statusMessage = "Preset Bob '$cleanName' salvo!") }
        return true
    }

    fun deleteBobPreset(context: Context, id: String) {
        val updated = _uiState.value.bobPresets.filterNot { it.id == id }
        PreferencesStorageManager.saveBobPresets(context, updated)
        _uiState.update { it.copy(bobPresets = updated, statusMessage = "Preset Bob excluído.") }
    }

    fun selectBobPreset(preset: com.example.model.BobCustomPreset) {
        val baseBob = _uiState.value.nativeBrushPresets.firstOrNull { it.id == 20 }
            ?: BrushPreset.CUSTOM_STUDIO_6_PRESETS.first { it.id == 20 }
        val resolved = baseBob.copy(
            namePt = preset.name,
            shortLabel = preset.name.take(12),
            defaultSize = preset.defaultSize,
            defaultOpacity = preset.defaultOpacity,
            dynamicParams = preset.dynamicParams.copy(customBrushStyle = "bob")
        )
        _uiState.update {
            it.copy(
                activeBrushPreset = resolved,
                selectedTool = ToolType.BRUSH,
                brushSize = resolved.defaultSize,
                brushOpacity = resolved.defaultOpacity,
                statusMessage = "Bob: ${preset.name}"
            )
        }
        shareImportedBrushIfNeeded(resolved)
    }

    fun importKritaBrushesFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val imported = withContext(Dispatchers.IO) {
                RustKritaBrushEngine.importFromUri(
                    context,
                    uri,
                    _uiState.value.importedKritaBrushes
                )
            }
            val updatedList = withContext(Dispatchers.IO) {
                RustKritaBrushEngine.loadImportedBrushes(context)
            }
            if (imported.isNotEmpty()) {
                val first = imported.first()
                _uiState.update {
                    it.copy(
                        importedKritaBrushes = updatedList,
                        activeBrushPreset = first,
                        selectedTool = first.toolType,
                        brushSize = first.defaultSize,
                        brushOpacity = first.defaultOpacity,
                        statusMessage = "${imported.size} pincel(is) importado(s): ${first.namePt}!"
                    )
                }
                shareImportedBrushIfNeeded(first)
            } else {
                _uiState.update {
                    it.copy(
                        importedKritaBrushes = updatedList,
                        statusMessage = "Nenhum brush .kpp, .sut, .abr, .gbr, .gih, .pat ou .bundle válido encontrado neste arquivo."
                    )
                }
            }
        }
    }

    fun deleteImportedKritaBrush(context: Context, brushId: Int) {
        val remaining = RustKritaBrushEngine.deleteImportedBrush(context, brushId)
        _uiState.update { state ->
            val fallbackPreset = if (state.activeBrushPreset.id == brushId) BrushPreset.ALL_NATIVE_PRESETS.first() else state.activeBrushPreset
            state.copy(
                importedKritaBrushes = remaining,
                activeBrushPreset = fallbackPreset,
                statusMessage = "Brush removido dos importados."
            )
        }
    }

    fun setShowCanvasCollaboratorsHud(enabled: Boolean) {
        updatePreferences { it.copy(showCanvasCollaboratorsHud = enabled) }
    }

    fun toggleMirrorCanvasHorizontal() {
        _uiState.update { it.copy(mirrorCanvasHorizontal = !it.mirrorCanvasHorizontal) }
    }

    fun dismissHostShutdownAlert() {
        _uiState.update { it.copy(hostShutdownAlertMessage = null) }
    }

    private fun ensureUniqueProjectName(desiredName: String, excludeProjectId: String? = null): String {
        val base = desiredName.trim().ifEmpty { "Sem Título" }
        val existingNames = LinkedHashSet<String>()
        _uiState.value.savedProjects.forEach { p ->
            if (p.id != excludeProjectId) existingNames.add(p.name.trim().lowercase())
        }
        _uiState.value.savedProjectEntries.forEach { entry ->
            if (entry.project.id != excludeProjectId) existingNames.add(entry.project.name.trim().lowercase())
        }
        if (!existingNames.contains(base.lowercase())) return base
        var idx = 2
        while (idx < 1000) {
            val candidate = "$base ($idx)"
            if (!existingNames.contains(candidate.lowercase())) return candidate
            idx++
        }
        return "$base (${System.currentTimeMillis() % 10000})"
    }

    fun loadNewEmptyProject(name: String, resolution: ProjectResolution, fps: Int) {
        pausePlayback()
        perFrameUndoOps.clear()
        perFrameRedoOps.clear()
        perFrameLocalTarget.clear()
        camera3DUndoStack.clear()
        camera3DRedoStack.clear()
        val uniqueName = ensureUniqueProjectName(name)
        val newProj = SampleProjects.createEmptyProject(uniqueName, resolution, fps)
        _uiState.update {
            it.copy(
                project = newProj,
                currentFrameIndex = 0,
                activeLayerIndex = 0,
                activeLocalLayerIndex = 0,
                activeTargetIsFrameLocalLayer = false,
                isFrameLayersPanelOpen = false,
                activeDialog = EditorDialog.NONE,
                bezierNodes = emptyList(),
                isBezierClosed = false,
                activeSelection = SelectionRegion(isActive = false)
            )
        }
        updateUndoRedoAvailability()
    }

    fun openProject(project: AnimationProject) {
        pausePlayback()
        perFrameUndoOps.clear()
        perFrameRedoOps.clear()
        perFrameLocalTarget.clear()
        camera3DUndoStack.clear()
        camera3DRedoStack.clear()
        val initialFrame = project.lastActiveFrameIndex.coerceIn(0, (project.frames.size - 1).coerceAtLeast(0))
        val initialTick = TimelineTrackEngine.computeCelStartTick(project, 0, initialFrame)
        _uiState.update {
            it.copy(
                project = project,
                currentFrameIndex = initialFrame,
                currentTimelineTick = initialTick,
                playbackTimeMs = null,
                activeLayerIndex = 0,
                activeLocalLayerIndex = 0,
                activeTargetIsFrameLocalLayer = false,
                isFrameLayersPanelOpen = false,
                currentScreen = AppScreen.EDITOR,
                activeDialog = EditorDialog.NONE,
                bezierNodes = emptyList(),
                isBezierClosed = false,
                activeSelection = SelectionRegion(isActive = false),
                symbolEditStack = emptyList(),
                selectedSymbolInstanceId = null,
                selectedTimelineFrames = emptySet(),
                selectedTimelineLayers = emptySet(),
                selectedTimelineCellKeys = emptySet(),
                isCreateSymbolDialogOpen = false,
                isSymbolLibraryOpen = false,
                isSymbolTransformMode = false,
                activeSymbolTrackIndex = 0
            )
        }
        updateUndoRedoAvailability()
    }

    fun openProjectEntry(context: Context, entry: SavedProjectEntry) {
        pausePlayback()
        perFrameUndoOps.clear()
        perFrameRedoOps.clear()
        perFrameLocalTarget.clear()
        camera3DUndoStack.clear()
        camera3DRedoStack.clear()
        val loadedProject = if (entry.isCompressed) {
            try {
                ProjectCompressionManager.decompressProject(context, entry.fileOnDisk)
            } catch (e: Exception) {
                entry.project
            }
        } else {
            entry.project
        }
        val initialFrame = loadedProject.lastActiveFrameIndex.coerceIn(0, (loadedProject.frames.size - 1).coerceAtLeast(0))
        _uiState.update {
            it.copy(
                project = loadedProject,
                currentFrameIndex = initialFrame,
                activeLayerIndex = 0,
                activeLocalLayerIndex = 0,
                activeTargetIsFrameLocalLayer = false,
                isFrameLayersPanelOpen = false,
                currentScreen = AppScreen.EDITOR,
                activeDialog = EditorDialog.NONE,
                bezierNodes = emptyList(),
                isBezierClosed = false,
                activeSelection = SelectionRegion(isActive = false),
                symbolEditStack = emptyList(),
                selectedSymbolInstanceId = null,
                selectedTimelineFrames = emptySet(),
                selectedTimelineLayers = emptySet(),
                selectedTimelineCellKeys = emptySet(),
                isCreateSymbolDialogOpen = false,
                isSymbolLibraryOpen = false,
                isSymbolTransformMode = false,
                activeSymbolTrackIndex = 0
            )
        }
        updateUndoRedoAvailability()
    }

    fun importKoda2dFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            try {
                val customPath = _uiState.value.preferences.customProjectsDirectory
                val kodaFile = ProjectCompressionManager.importExternalKoda2d(context, uri, customPath)
                val loadedProject = ProjectCompressionManager.decompressProject(context, kodaFile)
                val uniqueName = ensureUniqueProjectName(loadedProject.name, excludeProjectId = loadedProject.id)
                val finalProj = if (uniqueName != loadedProject.name) {
                    loadedProject.copy(name = uniqueName).also {
                        ProjectCompressionManager.compressAndCloseProject(context, it, customPath)
                    }
                } else loadedProject
                openProject(finalProj)
                refreshSavedProjects(context)
                _uiState.update { it.copy(statusMessage = "Projeto .koda2d importado com sucesso!") }
            } catch (e: Exception) {
                _uiState.update { it.copy(statusMessage = "Erro ao importar: ${e.localizedMessage}") }
            }
        }
    }

    fun createAndOpenNewProject(
        context: Context,
        name: String,
        resolution: ProjectResolution,
        fps: Int,
        canvasBackground: CanvasBackgroundSettings = CanvasBackgroundSettings()
    ) {
        pausePlayback()
        perFrameUndoOps.clear()
        perFrameRedoOps.clear()
        perFrameLocalTarget.clear()
        camera3DUndoStack.clear()
        camera3DRedoStack.clear()
        val uniqueName = ensureUniqueProjectName(name)
        val newProj = SampleProjects.createEmptyProject(uniqueName, resolution, fps)
            .copy(canvasBackground = canvasBackground)
        ProjectCompressionManager.saveWorkingProject(context, newProj)
        ProjectStorageManager.saveProject(context, newProj)
        refreshSavedProjects(context)
        _uiState.update {
            it.copy(
                project = newProj,
                currentFrameIndex = 0,
                activeLayerIndex = 0,
                activeLocalLayerIndex = 0,
                activeTargetIsFrameLocalLayer = false,
                isFrameLayersPanelOpen = false,
                currentScreen = AppScreen.EDITOR,
                activeDialog = EditorDialog.NONE,
                bezierNodes = emptyList(),
                isBezierClosed = false,
                activeSelection = SelectionRegion(isActive = false),
                symbolEditStack = emptyList(),
                selectedSymbolInstanceId = null,
                selectedTimelineFrames = emptySet(),
                selectedTimelineLayers = emptySet(),
                selectedTimelineCellKeys = emptySet(),
                isCreateSymbolDialogOpen = false,
                isSymbolLibraryOpen = false,
                isSymbolTransformMode = false,
                activeSymbolTrackIndex = 0
            )
        }
        updateUndoRedoAvailability()
    }

    /**
     * Saves active project uncompressed to working directory (used during active editing / Ctrl+S / Save button).
     * Strictly skipped for Multiplayer CLIENT visitors: only the Host owns and saves the shared project.
     */
    fun saveCurrentProject(context: Context) {
        if (_uiState.value.multiplayerRole == com.example.model.MultiplayerRole.CLIENT) {
            _uiState.update {
                it.copy(statusMessage = "Modo Visitante: apenas o dono do servidor salva este projeto.")
            }
            return
        }
        val stateNow = _uiState.value
        val canonical = canonicalProject(stateNow)
        val current = canonical.copy(
            lastActiveFrameIndex = if (stateNow.symbolEditStack.isEmpty()) stateNow.currentFrameIndex else stateNow.symbolEditStack.first().parentFrameIndex,
            updatedAt = System.currentTimeMillis()
        )
        ProjectCompressionManager.saveWorkingProject(context, current)
        ProjectStorageManager.saveProject(context, current)
        refreshSavedProjects(context)
        _uiState.update { s ->
            s.copy(
                project = if (s.symbolEditStack.isEmpty()) current else s.project.copy(symbols = current.symbols, updatedAt = current.updatedAt),
                statusMessage = "Projeto salvo com sucesso na pasta de trabalho!"
            )
        }
    }

    /**
     * Closes current project: if autoCompressOnClose is enabled, compacts into .koda2d in the
     * chosen projects folder and deletes the uncompressed working directory to keep storage lightweight.
     * Strictly no-op when running as a remote LAN visitor (CLIENT), and discards untouched default blank shells.
     */
    fun closeAndSaveCurrentProject(context: Context) {
        if (_uiState.value.multiplayerRole == com.example.model.MultiplayerRole.CLIENT) {
            return
        }
        val stateNow = _uiState.value
        val canonical = canonicalProject(stateNow)
        val current = canonical.copy(
            lastActiveFrameIndex = if (stateNow.symbolEditStack.isEmpty()) stateNow.currentFrameIndex else stateNow.symbolEditStack.first().parentFrameIndex,
            updatedAt = System.currentTimeMillis()
        )
        val customPath = _uiState.value.preferences.customProjectsDirectory
        val alreadySaved = _uiState.value.savedProjects.any { it.id == current.id } ||
            _uiState.value.savedProjectEntries.any { it.project.id == current.id }
        val isUntouchedBlankShell = !alreadySaved &&
            current.name == "Novo Projeto" &&
            current.frames.size <= 1 &&
            current.frames.all { frame -> frame.layers.all { layer -> layer.strokes.isEmpty() && layer.imageAttachment == null } && frame.localLayers.isEmpty() } &&
            current.mediaAssets.isEmpty()
        if (isUntouchedBlankShell) {
            ProjectCompressionManager.deleteProjectEntirely(context, current.id, customPath)
            ProjectStorageManager.deleteProject(context, current.id)
            refreshSavedProjects(context)
            return
        }

        if (_uiState.value.preferences.autoCompressOnClose) {
            try {
                ProjectCompressionManager.compressAndCloseProject(context, current, customPath)
            } catch (_: Exception) {
                ProjectCompressionManager.saveWorkingProject(context, current)
            }
        } else {
            ProjectCompressionManager.saveWorkingProject(context, current)
        }
        ProjectStorageManager.saveProject(context, current)
        refreshSavedProjects(context)
    }

    /**
     * Visitor clean exit: leaves the collaborative canvas ONLY for this visitor without writing
     * any host project files to this device.
     */
    fun leaveRemoteSessionAsVisitor(
        context: Context? = appContext,
        targetScreen: AppScreen = AppScreen.HOME
    ) {
        pausePlayback()
        val myId = _uiState.value.userAccount.id
        val roomId = _uiState.value.activeRoomInfo?.roomId ?: lastActiveLanRoom?.roomId
        if (context != null && !roomId.isNullOrBlank()) {
            com.example.engine.LanRecoveryVaultManager.loadAndDrainVault(context, roomId, myId)
        }
        lastActiveLanRoom = null
        viewModelScope.launch(KodanimaDispatchers.networkIo) {
            multiplayerEngine.sendClientLeave(myId)
            withContext(Dispatchers.Main) {
                multiplayerEngine.stopSessionOnly()
                bluetoothCoopManager?.stopServerOnly()
            }
        }
        perFrameUndoOps.clear()
        perFrameRedoOps.clear()
        perFrameLocalTarget.clear()
        val blankFallback = SampleProjects.createEmptyProject("Novo Projeto", ProjectResolution.PRESETS[0], 12)
        val entries = context?.let {
            ProjectCompressionManager.listAllSavedProjects(it, _uiState.value.preferences.customProjectsDirectory)
        }
        _uiState.update { state ->
            state.copy(
                project = blankFallback,
                savedProjects = entries?.map { it.project } ?: state.savedProjects,
                savedProjectEntries = entries ?: state.savedProjectEntries,
                currentFrameIndex = 0,
                activeLayerIndex = 0,
                activeSymbolTrackIndex = 0,
                activeLocalLayerIndex = 0,
                activeTargetIsFrameLocalLayer = false,
                isFrameLayersPanelOpen = false,
                multiplayerRole = com.example.model.MultiplayerRole.NONE,
                connectionStatus = com.example.model.ConnectionStatus.DISCONNECTED,
                activeRoomInfo = null,
                isLocalServerActive = false,
                connectedFriend = null,
                connectedFriends = emptyList(),
                remoteCursors = emptyMap(),
                remoteLiveStrokes = emptyMap(),
                pendingLanVaultCount = 0,
                currentPingMs = 0,
                currentScreen = targetScreen,
                statusMessage = "Você saiu da sala colaborativa."
            )
        }
        updateUndoRedoAvailability()
    }

    private fun handleHostShutdownOnVisitor(message: String) {
        pausePlayback()
        lastActiveLanRoom = null
        multiplayerEngine.stopSessionOnly()
        bluetoothCoopManager?.stopServerOnly()
        perFrameUndoOps.clear()
        perFrameRedoOps.clear()
        perFrameLocalTarget.clear()
        val ctx = appContext
        val entries = ctx?.let {
            ProjectCompressionManager.listAllSavedProjects(it, _uiState.value.preferences.customProjectsDirectory)
        }
        val blankFallback = SampleProjects.createEmptyProject("Novo Projeto", ProjectResolution.PRESETS[0], 12)
        _uiState.update { state ->
            state.copy(
                project = blankFallback,
                savedProjects = entries?.map { it.project } ?: state.savedProjects,
                savedProjectEntries = entries ?: state.savedProjectEntries,
                currentFrameIndex = 0,
                activeLayerIndex = 0,
                activeLocalLayerIndex = 0,
                activeTargetIsFrameLocalLayer = false,
                isFrameLayersPanelOpen = false,
                multiplayerRole = com.example.model.MultiplayerRole.NONE,
                connectionStatus = com.example.model.ConnectionStatus.DISCONNECTED,
                activeRoomInfo = null,
                isLocalServerActive = false,
                connectedFriend = null,
                connectedFriends = emptyList(),
                remoteCursors = emptyMap(),
                remoteLiveStrokes = emptyMap(),
                currentPingMs = 0,
                currentScreen = AppScreen.HOME,
                hostShutdownAlertMessage = message.ifBlank { "o dono da casa saiu :(" }
            )
        }
        updateUndoRedoAvailability()
    }

    fun deleteProject(context: Context, projectId: String) {
        val targetProj = _uiState.value.savedProjects.firstOrNull { it.id == projectId }
            ?: if (_uiState.value.project.id == projectId) _uiState.value.project else null
        targetProj?.mediaAssets?.forEach { asset ->
            MediaAssetManager.deleteMediaFile(asset.uriString)
        }
        val customPath = _uiState.value.preferences.customProjectsDirectory
        ProjectCompressionManager.deleteProjectEntirely(context, projectId, customPath)
        ProjectStorageManager.deleteProject(context, projectId)
        refreshSavedProjects(context)
    }

    fun duplicateProject(context: Context, projectId: String) {
        val original = _uiState.value.savedProjects.firstOrNull { it.id == projectId }
            ?: _uiState.value.savedProjectEntries.firstOrNull { it.project.id == projectId }?.project
        val baseCopyName = ensureUniqueProjectName("${original?.name ?: "Projeto"} (Cópia)")
        val prefs = _uiState.value.preferences
        val duplicated = ProjectCompressionManager.duplicateSavedProject(
            context = context,
            sourceProjectId = projectId,
            newName = baseCopyName,
            customPath = prefs.customProjectsDirectory,
            compressCopy = prefs.autoCompressOnClose
        )
        if (duplicated == null) {
            ProjectStorageManager.duplicateProject(context, projectId, baseCopyName)
        }
        refreshSavedProjects(context)
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    // --- Tablet / Stylus Pressure Curve Mapping ---

    fun computeEffectivePressure(rawPressure: Float): Float {
        val curve = _uiState.value.preferences.tabletSettings.pressureCurve
        val clamped = rawPressure.coerceIn(0.01f, 1.0f)
        return clamped.pow(curve.exponent).coerceIn(0.15f, 2.0f)
    }

    // --- Drawing & Tool Selection ---

    fun selectTool(tool: ToolType) {
        _uiState.update { state ->
            if (tool == ToolType.BUCKET) {
                val alreadyBucket = state.selectedTool == ToolType.BUCKET
                state.copy(
                    selectedTool = ToolType.BUCKET,
                    showBucketConfig = if (alreadyBucket) !state.showBucketConfig else state.showBucketConfig
                )
            } else {
                state.copy(
                    selectedTool = tool,
                    showBucketConfig = false
                )
            }
        }
    }

    fun toggleBucketConfig() {
        _uiState.update { it.copy(selectedTool = ToolType.BUCKET, showBucketConfig = !it.showBucketConfig) }
    }

    fun closeBucketConfig() {
        _uiState.update { it.copy(showBucketConfig = false) }
    }

    fun updateBucketConfig(config: BucketFillConfig) {
        _uiState.update {
            it.copy(
                bucketConfig = config.copy(
                    expandPixels = config.expandPixels.coerceIn(-8, 24),
                    fillOpacity = config.fillOpacity.coerceIn(0.05f, 1.0f),
                    tolerance = config.tolerance.coerceIn(0, 140),
                    meshGridDensity = config.meshGridDensity.coerceIn(2, 4)
                )
            )
        }
    }

    fun setBucketTexturePattern(uriString: String?) {
        _uiState.update { state ->
            val cfg = state.bucketConfig
            val gridN = cfg.meshGridDensity.coerceIn(2, 4)
            val defaultPts = cfg.meshControlPoints.takeIf { it.size == gridN * gridN }
                ?: defaultUniformMeshPoints(gridN)
            state.copy(
                bucketConfig = cfg.copy(
                    fillMode = if (uriString.isNullOrBlank()) cfg.fillMode else BucketFillMode.TEXTURE,
                    texturePatternUri = uriString,
                    meshControlPoints = defaultPts
                )
            )
        }
    }

    fun addBucketGradientPreset(name: String) {
        _uiState.update { state ->
            val cfg = state.bucketConfig
            val preset = BucketGradientPreset(
                name = name.trim().ifBlank { "Degradê ${cfg.savedGradientPresets.size + 1}" },
                type = cfg.gradientType,
                angleDeg = cfg.gradientAngleDeg,
                stops = cfg.gradientStops
            )
            state.copy(
                bucketConfig = cfg.copy(
                    savedGradientPresets = (cfg.savedGradientPresets + preset).takeLast(12)
                )
            )
        }
    }

    fun applyBucketGradientPreset(presetId: String) {
        _uiState.update { state ->
            val cfg = state.bucketConfig
            val found = cfg.savedGradientPresets.firstOrNull { it.id == presetId } ?: return@update state
            state.copy(
                bucketConfig = cfg.copy(
                    fillMode = BucketFillMode.GRADIENT,
                    gradientType = found.type,
                    gradientAngleDeg = found.angleDeg,
                    gradientStops = found.stops
                )
            )
        }
    }

    fun toggleTextureMeshEditMode(active: Boolean? = null) {
        _uiState.update { state ->
            val cfg = state.bucketConfig
            val nextActive = active ?: !cfg.isTextureMeshEditActive
            val gridN = cfg.meshGridDensity.coerceIn(2, 4)
            val pts = if (cfg.meshControlPoints.size == gridN * gridN) {
                cfg.meshControlPoints
            } else {
                defaultUniformMeshPoints(gridN)
            }
            state.copy(
                showBucketConfig = if (nextActive) false else state.showBucketConfig,
                bucketConfig = cfg.copy(
                    isTextureMeshEditActive = nextActive,
                    meshGridDensity = gridN,
                    meshControlPoints = pts
                )
            )
        }
    }

    fun setTextureMeshGridDensity(density: Int) {
        val clamped = density.coerceIn(2, 4)
        _uiState.update { state ->
            val pts = defaultUniformMeshPoints(clamped)
            val nextState = state.copy(
                bucketConfig = state.bucketConfig.copy(
                    meshGridDensity = clamped,
                    meshControlPoints = pts
                )
            )
            applyMeshToLatestBucketStrokeInState(nextState, clamped, pts)
        }
    }

    fun updateTextureMeshControlPoint(index: Int, normX: Float, normY: Float) {
        _uiState.update { state ->
            val cfg = state.bucketConfig
            val gridN = cfg.meshGridDensity.coerceIn(2, 4)
            val pts = (cfg.meshControlPoints.takeIf { it.size == gridN * gridN }
                ?: defaultUniformMeshPoints(gridN)).toMutableList()
            if (index !in pts.indices) return@update state
            pts[index] = pts[index].copy(x = normX.coerceIn(-0.4f, 1.4f), y = normY.coerceIn(-0.4f, 1.4f))
            val nextState = state.copy(
                bucketConfig = cfg.copy(meshControlPoints = pts)
            )
            applyMeshToLatestBucketStrokeInState(nextState, gridN, pts)
        }
    }

    fun resetTextureMesh() {
        _uiState.update { state ->
            val cfg = state.bucketConfig
            val gridN = cfg.meshGridDensity.coerceIn(2, 4)
            val pts = defaultUniformMeshPoints(gridN)
            val nextState = state.copy(
                bucketConfig = cfg.copy(meshControlPoints = pts)
            )
            applyMeshToLatestBucketStrokeInState(nextState, gridN, pts)
        }
    }

    private fun defaultUniformMeshPoints(gridN: Int): List<StrokePoint> {
        val n = gridN.coerceIn(2, 4)
        val out = ArrayList<StrokePoint>(n * n)
        for (row in 0 until n) {
            val v = row.toFloat() / (n - 1).toFloat()
            for (col in 0 until n) {
                val u = col.toFloat() / (n - 1).toFloat()
                out.add(StrokePoint(u, v))
            }
        }
        return out
    }

    private fun applyMeshToLatestBucketStrokeInState(
        state: EditorUiState,
        gridN: Int,
        pts: List<StrokePoint>
    ): EditorUiState {
        // Manga Studio support for live Texture Mesh Warp
        val mangaProj = state.activeMangaProject
        if (state.currentScreen == AppScreen.MANGA_EDITOR && mangaProj != null) {
            val pageIdx = mangaProj.activePageIndex.coerceIn(0, (mangaProj.pages.size - 1).coerceAtLeast(0))
            val page = mangaProj.pages.getOrNull(pageIdx) ?: return state
            val texIdx = page.layers.indexOfLast { l ->
                l.strokes.any { it.tool == ToolType.BUCKET && it.bucketFillModeName == BucketFillMode.TEXTURE.name }
            }
            if (texIdx < 0) return state
            val layer = page.layers[texIdx]
            val sIdx = layer.strokes.indexOfLast {
                it.tool == ToolType.BUCKET && it.bucketFillModeName == BucketFillMode.TEXTURE.name
            }
            if (sIdx < 0) return state
            val updatedStrokes = layer.strokes.toMutableList()
            updatedStrokes[sIdx] = updatedStrokes[sIdx].copy(
                bucketMeshGridDensity = gridN,
                bucketMeshControlPoints = pts
            )
            val updatedLayers = page.layers.toMutableList()
            updatedLayers[texIdx] = layer.copy(strokes = updatedStrokes)
            val updatedPages = mangaProj.pages.toMutableList()
            updatedPages[pageIdx] = page.copy(layers = updatedLayers)
            return state.copy(
                activeMangaProject = mangaProj.copy(pages = updatedPages, updatedAt = System.currentTimeMillis())
            )
        }
        val fIdx = resolveActiveTargetFrameIndex(state)
        val frame = state.project.frames.getOrNull(fIdx) ?: return state
        val texIdx = frame.layers.indexOfLast { l ->
            l.strokes.any { it.tool == ToolType.BUCKET && it.bucketFillModeName == BucketFillMode.TEXTURE.name }
        }
        if (texIdx < 0) return state
        val layer = frame.layers[texIdx]
        val sIdx = layer.strokes.indexOfLast {
            it.tool == ToolType.BUCKET && it.bucketFillModeName == BucketFillMode.TEXTURE.name
        }
        if (sIdx < 0) return state
        val updatedStrokes = layer.strokes.toMutableList()
        updatedStrokes[sIdx] = updatedStrokes[sIdx].copy(
            bucketMeshGridDensity = gridN,
            bucketMeshControlPoints = pts
        )
        val updatedLayers = frame.layers.toMutableList()
        updatedLayers[texIdx] = layer.copy(strokes = updatedStrokes)
        val updatedFrames = state.project.frames.toMutableList()
        updatedFrames[fIdx] = frame.copy(layers = updatedLayers)
        return state.copy(project = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis()))
    }

    fun setColor(color: Long, recordToRecents: Boolean = true) {
        NativeRustBridge.setActiveColor(color)
        _uiState.update { state ->
            val updatedRecents = if (recordToRecents && !state.recentColors.contains(color)) {
                listOf(color) + state.recentColors.take(7)
            } else {
                state.recentColors
            }
            state.copy(currentColor = color, recentColors = updatedRecents)
        }
    }

    fun applyColorFromColorWheel(color: Long) {
        NativeRustBridge.setActiveColor(color)
        _uiState.update { state ->
            val updatedRecents = (listOf(color) + state.recentColors.filter { it != color }).take(8)
            val shouldReturnPalette = state.activeDialog == EditorDialog.COLOR_PICKER && state.pendingReturnToPaletteTray
            val updatedPrefs = if (shouldReturnPalette && state.selectedPaletteSlotIndex in state.preferences.colorPalette.swatches.indices) {
                val nextSwatches = state.preferences.colorPalette.swatches.toMutableList()
                nextSwatches[state.selectedPaletteSlotIndex] = color
                val nextCfg = state.preferences.colorPalette.copy(swatches = nextSwatches)
                val np = state.preferences.copy(colorPalette = nextCfg)
                appContext?.let { ctx -> PreferencesStorageManager.savePreferences(ctx, np) }
                np
            } else {
                state.preferences
            }
            state.copy(
                currentColor = color,
                recentColors = updatedRecents,
                preferences = updatedPrefs,
                activeDialog = EditorDialog.NONE,
                isPaletteTrayOpen = if (shouldReturnPalette) true else state.isPaletteTrayOpen,
                pendingReturnToPaletteTray = if (shouldReturnPalette) false else state.pendingReturnToPaletteTray
            )
        }
    }

    fun recordRecentColor(color: Long) {
        _uiState.update { state ->
            if (state.recentColors.firstOrNull() == color) return@update state
            val updatedRecents = (listOf(color) + state.recentColors.filter { it != color }).take(8)
            state.copy(recentColors = updatedRecents)
        }
    }

    fun setBrushSize(size: Float) {
        _uiState.update { it.copy(brushSize = size.coerceIn(1f, 100f)) }
    }

    fun setEraserSize(size: Float) {
        _uiState.update { it.copy(eraserSize = size.coerceIn(1f, 100f)) }
    }

    fun setBrushOpacity(opacity: Float) {
        _uiState.update { it.copy(brushOpacity = opacity.coerceIn(0.05f, 1.0f)) }
    }

    fun setStylusOnlyMode(enabled: Boolean) {
        _uiState.update { it.copy(isStylusOnlyMode = enabled) }
    }

    fun toggleTimelineSnapAssistant() {
        _uiState.update { state ->
            val next = !state.preferences.timelineSnapAssistant
            val updatedPrefs = state.preferences.copy(timelineSnapAssistant = next)
            appContext?.let { ctx -> PreferencesStorageManager.savePreferences(ctx, updatedPrefs) }
            state.copy(preferences = updatedPrefs)
        }
    }

    fun setEraserUsesPressure(enabled: Boolean) {
        _uiState.update { state ->
            val updatedPrefs = state.preferences.copy(eraserUsesPressure = enabled)
            appContext?.let { ctx -> PreferencesStorageManager.savePreferences(ctx, updatedPrefs) }
            state.copy(preferences = updatedPrefs)
        }
    }

    fun setEraserBrushPresetId(presetId: Int) {
        _uiState.update { state ->
            val updatedPrefs = state.preferences.copy(eraserBrushPresetId = presetId)
            appContext?.let { ctx -> PreferencesStorageManager.savePreferences(ctx, updatedPrefs) }
            state.copy(preferences = updatedPrefs)
        }
    }

    fun toggleOnionSkin() {
        _uiState.update { state ->
            val nextState = !state.onionSkinEnabled
            val updatedProject = state.project.copy(
                onionSkin = state.project.onionSkin.copy(isEnabled = nextState)
            )
            state.copy(
                onionSkinEnabled = nextState,
                project = updatedProject
            )
        }
    }

    fun updateOnionSkinSettings(settings: OnionSkinSettings) {
        _uiState.update {
            it.copy(
                onionSkinEnabled = settings.isEnabled,
                project = it.project.copy(onionSkin = settings)
            )
        }
    }

    fun openDialog(dialog: EditorDialog) {
        if (dialog == EditorDialog.EXPORT) {
            prepareExportDialog()
        }
        _uiState.update { it.copy(activeDialog = dialog) }
    }

    fun prepareExportDialog() {
        // Explicit contract: opening dialog inspects dimensions/prefs WITHOUT waking Rust or C++ encoders.
        NativeModuleManager.prepareIdleWithoutWaking()
        _uiState.update { state ->
            val proj = canonicalProject(state)
            val prefs = state.preferences
            val desiredSource = if (!proj.camera3D.isEnabled && state.exportSettings.resolutionSource == ResolutionSource.CAMERA) {
                ResolutionSource.CANVAS
            } else if (state.exportCameraCropOnly && proj.camera3D.isEnabled) {
                ResolutionSource.CAMERA
            } else {
                state.exportSettings.resolutionSource
            }
            state.copy(
                exportFallbackNotice = null,
                exportSettings = state.exportSettings.copy(
                    resolutionSource = desiredSource,
                    preferredBackend = prefs.videoBackend,
                    allowCppFallback = prefs.allowCppFallback,
                    fpsOverride = if (state.exportSettings.mode == ExportMode.AUTO) proj.fps.coerceIn(1, 60) else state.exportSettings.fpsOverride
                ),
                nativeRustExportState = NativeModuleManager.rustExportState.value,
                nativeCppVideoState = NativeModuleManager.cppVideoState.value
            )
        }
    }

    fun closeDialog() {
        _uiState.update { state ->
            val shouldReturnPalette = state.activeDialog == EditorDialog.COLOR_PICKER && state.pendingReturnToPaletteTray
            state.copy(
                activeDialog = EditorDialog.NONE,
                isPaletteTrayOpen = if (shouldReturnPalette) true else state.isPaletteTrayOpen,
                pendingReturnToPaletteTray = if (shouldReturnPalette) false else state.pendingReturnToPaletteTray
            )
        }
    }

    // --- Keyboard Shortcut Handler (PC Mode & Physical Keyboard) ---

    private fun normalizeShortcutKeyCode(code: Int): Int {
        return when (code) {
            KeyEvent.KEYCODE_NUMPAD_ENTER -> KeyEvent.KEYCODE_ENTER
            KeyEvent.KEYCODE_NUMPAD_ADD -> KeyEvent.KEYCODE_EQUALS
            KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> KeyEvent.KEYCODE_MINUS
            else -> code
        }
    }

    private fun executeShortcutAction(action: ShortcutAction, context: Context): Boolean {
        when (action) {
            ShortcutAction.TOOL_PEN -> selectTool(ToolType.PEN)
            ShortcutAction.TOOL_BRUSH -> selectTool(ToolType.BRUSH)
            ShortcutAction.OPEN_BRUSH_STUDIO -> toggleBrushStudio()
            ShortcutAction.TOOL_PENCIL -> selectTool(ToolType.PENCIL)
            ShortcutAction.TOOL_BEZIER_PEN -> selectTool(ToolType.BEZIER_PEN)
            ShortcutAction.TOOL_ERASER -> selectTool(ToolType.ERASER)
            ShortcutAction.TOOL_BUCKET -> selectTool(ToolType.BUCKET)
            ShortcutAction.TOOL_MAGIC_WAND -> selectTool(ToolType.MAGIC_WAND)
            ShortcutAction.TOOL_LASSO -> selectTool(ToolType.LASSO)
            ShortcutAction.TOOL_EYEDROPPER -> selectTool(ToolType.EYEDROPPER)
            ShortcutAction.TOOL_LINE -> selectTool(ToolType.LINE)
            ShortcutAction.TOOL_RECTANGLE -> selectTool(ToolType.RECTANGLE)
            ShortcutAction.TOOL_CIRCLE -> selectTool(ToolType.CIRCLE)
            ShortcutAction.CONFIRM_BEZIER -> {
                if (_uiState.value.selectedTool == ToolType.BEZIER_PEN && _uiState.value.bezierNodes.isNotEmpty()) {
                    confirmBezierCurve()
                } else {
                    return false
                }
            }
            ShortcutAction.BRUSH_SIZE_DOWN -> {
                if (_uiState.value.selectedTool == ToolType.ERASER) {
                    setEraserSize((_uiState.value.eraserSize - 2f).coerceAtLeast(1f))
                } else {
                    setBrushSize((_uiState.value.brushSize - 2f).coerceAtLeast(1f))
                }
            }
            ShortcutAction.BRUSH_SIZE_UP -> {
                if (_uiState.value.selectedTool == ToolType.ERASER) {
                    setEraserSize((_uiState.value.eraserSize + 2f).coerceAtMost(100f))
                } else {
                    setBrushSize((_uiState.value.brushSize + 2f).coerceAtMost(100f))
                }
            }
            ShortcutAction.TOGGLE_MIRROR -> toggleMirrorCanvasHorizontal()
            ShortcutAction.PLAY_PAUSE -> togglePlayback()
            ShortcutAction.PREV_FRAME -> prevFrame()
            ShortcutAction.NEXT_FRAME -> nextFrame()
            ShortcutAction.TOGGLE_ONION_SKIN -> toggleOnionSkin()
            ShortcutAction.ADD_FRAME -> addFrame()
            ShortcutAction.CLEAR_FRAME -> {
                if (_uiState.value.activeSelection.isActive) deleteSelection()
                else clearCurrentFrame()
            }
            ShortcutAction.UNDO -> undo()
            ShortcutAction.REDO -> redo()
            ShortcutAction.SAVE_PROJECT -> saveCurrentProject(context)
            ShortcutAction.TOGGLE_ZEN -> toggleZenMode()
            ShortcutAction.OPEN_EXPORT -> openDialog(EditorDialog.EXPORT)
            ShortcutAction.TOGGLE_FRAME_LAYERS -> toggleFrameLayersPanel()
            ShortcutAction.TOGGLE_QUICK_PALETTE -> toggleQuickPalette()
            ShortcutAction.CAMERA_TOGGLE_MODE -> {
                val nextMode = if (_uiState.value.project.camera3D.cameraMode == CameraMode.MODE_2D) {
                    CameraMode.MODE_3D
                } else {
                    CameraMode.MODE_2D
                }
                if (!_uiState.value.isCameraTimelineOpen) {
                    toggleCameraTimeline()
                }
                setCameraMode(nextMode)
            }
            ShortcutAction.CAMERA_ADD_KEYFRAME -> addOrUpdateCameraKeyframeAtCurrentFrame()
            ShortcutAction.CAMERA_TOGGLE_AUTO_INTERP -> toggleCameraAutoInterpolate()
            ShortcutAction.CAMERA_TOGGLE_3D_VIEW -> {
                if (!_uiState.value.isCameraTimelineOpen) {
                    toggleCameraTimeline()
                }
                toggleCameraSideView3D()
            }
            ShortcutAction.CAMERA_PAN_TOOL -> {
                if (!_uiState.value.isCameraTimelineOpen) {
                    toggleCameraTimeline()
                }
                setCameraToolAction(CameraToolAction.PAN_2D)
            }
            ShortcutAction.CAMERA_ROTATE_LEFT -> rotateCameraBy(-5f)
            ShortcutAction.CAMERA_ROTATE_RIGHT -> rotateCameraBy(5f)
            ShortcutAction.CAMERA_ZOOM_IN -> zoomCameraBy(1.12f)
            ShortcutAction.CAMERA_ZOOM_OUT -> zoomCameraBy(0.89f)
            ShortcutAction.CAMERA_FOV_WIDE -> adjustCameraFov(5f)
            ShortcutAction.CAMERA_FOV_TELE -> adjustCameraFov(-5f)
            ShortcutAction.CAMERA_RESET -> resetCameraAtCurrentFrame()
            ShortcutAction.STUDIO3D_GRAB -> {
                if (!_uiState.value.isCameraSideView3D) return false
                _uiState.update {
                    val nextMode = if (it.studio3DTransformShortcutMode == 1) 0 else 1
                    it.copy(
                        studio3DTransformShortcutMode = nextMode,
                        cameraToolAction = CameraToolAction.PAN_2D,
                        statusMessage = if (nextMode == 1) "Estúdio 3D: Mover (G) • Pressione X, Y ou Z para travar eixo" else "Estúdio 3D: Livre"
                    )
                }
            }
            ShortcutAction.STUDIO3D_ROTATE -> {
                if (!_uiState.value.isCameraSideView3D) return false
                _uiState.update {
                    val nextMode = if (it.studio3DTransformShortcutMode == 2) 0 else 2
                    it.copy(
                        studio3DTransformShortcutMode = nextMode,
                        cameraToolAction = CameraToolAction.ROTATE_Z,
                        statusMessage = if (nextMode == 2) "Estúdio 3D: Girar (R) • Pressione X, Y ou Z para travar eixo" else "Estúdio 3D: Livre"
                    )
                }
            }
            ShortcutAction.STUDIO3D_SCALE -> {
                if (!_uiState.value.isCameraSideView3D) return false
                _uiState.update {
                    val nextMode = if (it.studio3DTransformShortcutMode == 3) 0 else 3
                    it.copy(
                        studio3DTransformShortcutMode = nextMode,
                        cameraToolAction = CameraToolAction.ZOOM,
                        statusMessage = if (nextMode == 3) "Estúdio 3D: Escalar (S) • Use +/- ou setas" else "Estúdio 3D: Livre"
                    )
                }
            }
            ShortcutAction.STUDIO3D_AXIS_X -> {
                if (!_uiState.value.isCameraSideView3D) return false
                _uiState.update {
                    val nextAxis = if (it.studio3DActiveAxisLock == 1) 0 else 1
                    it.copy(
                        studio3DActiveAxisLock = nextAxis,
                        statusMessage = if (nextAxis == 1) "Eixo X travado" else "Eixo livre"
                    )
                }
            }
            ShortcutAction.STUDIO3D_AXIS_Y -> {
                if (!_uiState.value.isCameraSideView3D) return false
                _uiState.update {
                    val nextAxis = if (it.studio3DActiveAxisLock == 2) 0 else 2
                    it.copy(
                        studio3DActiveAxisLock = nextAxis,
                        statusMessage = if (nextAxis == 2) "Eixo Y travado" else "Eixo livre"
                    )
                }
            }
            ShortcutAction.STUDIO3D_AXIS_Z -> {
                if (!_uiState.value.isCameraSideView3D) return false
                _uiState.update {
                    val nextAxis = if (it.studio3DActiveAxisLock == 3) 0 else 3
                    it.copy(
                        studio3DActiveAxisLock = nextAxis,
                        statusMessage = if (nextAxis == 3) "Eixo Z travado" else "Eixo livre"
                    )
                }
            }
            ShortcutAction.STUDIO3D_FOCUS -> {
                if (!_uiState.value.isCameraSideView3D) return false
                focusSelectedStageTarget()
            }
            ShortcutAction.STUDIO3D_CAMERA_POV -> {
                if (!_uiState.value.isCameraTimelineOpen) {
                    toggleCameraTimeline()
                }
                toggleCameraSideView3D()
            }
            ShortcutAction.STUDIO3D_INSERT_KEY -> {
                if (!_uiState.value.isCameraSideView3D && !_uiState.value.isCameraTimelineOpen) return false
                addOrUpdateSelectedTargetKeyframe()
            }
            ShortcutAction.STUDIO3D_TOGGLE_NODES -> {
                if (!_uiState.value.isCameraTimelineOpen) {
                    toggleCameraTimeline()
                }
                toggleStudio3DSplitNodes()
            }
            ShortcutAction.CREATE_SYMBOL -> {
                openCreateSymbolDialog()
            }
            ShortcutAction.SYMBOL_INSERT_KEYFRAME -> {
                insertSymbolKeyframeAtCurrentTick()
            }
            ShortcutAction.SYMBOL_EXTEND_TIMELINE -> {
                extendSelectedSymbolDuration(1)
            }
        }
        return true
    }

    fun handlePhysicalKeyEvent(event: KeyEvent, context: Context): Boolean {
        if (!_uiState.value.preferences.tabletSettings.keyboardShortcutsEnabled) return false
        if (event.action != KeyEvent.ACTION_DOWN) return false

        val state = _uiState.value
        val isCtrl = event.isCtrlPressed
        val isShift = event.isShiftPressed
        val normKey = normalizeShortcutKeyCode(event.keyCode)

        // Always support standard Ctrl+Z (Undo) and Ctrl+Y / Ctrl+Shift+Z (Redo)
        if (isCtrl && normKey == KeyEvent.KEYCODE_Z) {
            if (isShift) redo() else undo()
            return true
        }
        if (isCtrl && !isShift && normKey == KeyEvent.KEYCODE_Y) {
            redo()
            return true
        }

        // Check exclusive Troinha preset shortcuts before global tool/action bindings
        val matchedTroinha = state.troinhaPresets.firstOrNull { preset ->
            preset.shortcutKeyCode != 0 &&
                normalizeShortcutKeyCode(preset.shortcutKeyCode) == normKey &&
                preset.shortcutCtrl == isCtrl &&
                preset.shortcutShift == isShift
        }
        if (matchedTroinha != null) {
            selectTroinhaPreset(matchedTroinha)
            return true
        }

        // Video Transform Mode physical keyboard shortcuts (Arrows move, +/- scale, [/] rotate, R reset, Enter/Esc exit)
        if (state.isVideoTransformMode) {
            val videoAsset = state.project.mediaAssets.firstOrNull { it.type == "video" || it.type == "gif" }
            if (videoAsset != null) {
                when (normKey) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> { moveVideoAsset(videoAsset.id, -14.0, 0.0); return true }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> { moveVideoAsset(videoAsset.id, 14.0, 0.0); return true }
                    KeyEvent.KEYCODE_DPAD_UP -> { moveVideoAsset(videoAsset.id, 0.0, -14.0); return true }
                    KeyEvent.KEYCODE_DPAD_DOWN -> { moveVideoAsset(videoAsset.id, 0.0, 14.0); return true }
                    KeyEvent.KEYCODE_EQUALS -> { scaleVideoAsset(videoAsset.id, 1.08); return true }
                    KeyEvent.KEYCODE_MINUS -> { scaleVideoAsset(videoAsset.id, 0.92); return true }
                    KeyEvent.KEYCODE_LEFT_BRACKET -> { rotateVideoAsset(videoAsset.id, -5.0); return true }
                    KeyEvent.KEYCODE_RIGHT_BRACKET -> { rotateVideoAsset(videoAsset.id, 5.0); return true }
                    KeyEvent.KEYCODE_R -> { resetVideoTransform(videoAsset.id); return true }
                    KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_ESCAPE -> { setVideoTransformMode(false); return true }
                }
            }
        }

        // Estúdio 3D modal transform nudging when Grab(G) / Rotate(R) / Scale(S) is active
        if (state.isCameraSideView3D && state.studio3DTransformShortcutMode != 0) {
            val dir = when (normKey) {
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_EQUALS -> 1f
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MINUS -> -1f
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_ESCAPE -> {
                    _uiState.update { it.copy(studio3DTransformShortcutMode = 0, studio3DActiveAxisLock = 0, statusMessage = "Transformação confirmada.") }
                    return true
                }
                else -> 0f
            }
            if (dir != 0f) {
                val axis = state.studio3DActiveAxisLock
                when (state.studio3DTransformShortcutMode) {
                    1 -> { // Grab
                        val step = 16f * dir
                        if (state.stageSelection.type == StageTargetType.CAMERA) {
                            when (axis) {
                                2 -> nudgeCameraPan(0f, step)
                                3 -> zoomCameraBy(if (dir > 0f) 1.08f else 0.92f)
                                else -> nudgeCameraPan(step, 0f)
                            }
                        } else {
                            applySelectedStageObjectDelta(
                                dx = if (axis == 0 || axis == 1) step else 0f,
                                dy = if (axis == 2) step else 0f,
                                dz = if (axis == 3) step else 0f
                            )
                        }
                        return true
                    }
                    2 -> { // Rotate
                        val deg = 10f * dir
                        if (state.stageSelection.type == StageTargetType.CAMERA) {
                            when (axis) {
                                1 -> tiltOrbitCameraBy(0f, deg)
                                2 -> tiltOrbitCameraBy(deg, 0f)
                                else -> rotateCameraBy(deg)
                            }
                        } else {
                            applySelectedStageObjectDelta(
                                dRotX = if (axis == 1) deg else 0f,
                                dRotY = if (axis == 0 || axis == 2) deg else 0f,
                                dRotZ = if (axis == 3) deg else 0f
                            )
                        }
                        return true
                    }
                    3 -> { // Scale
                        val sf = if (dir > 0f) 1.1f else 0.9f
                        if (state.stageSelection.type == StageTargetType.CAMERA) {
                            zoomCameraBy(sf)
                        } else {
                            applySelectedStageObjectDelta(scaleFactor = sf)
                        }
                        return true
                    }
                }
            }
        }

        val bindings = state.preferences.keyboardShortcuts.ifEmpty { ShortcutRegistry.defaultMap() }

        // Always allow Enter to confirm an active Caneta Vetorial (Bézier) curve first
        if (state.selectedTool == ToolType.BEZIER_PEN && state.bezierNodes.isNotEmpty()) {
            val confirmBinding = bindings[ShortcutAction.CONFIRM_BEZIER]
            val matchesConfigured = confirmBinding != null &&
                normalizeShortcutKeyCode(confirmBinding.keyCode) == normKey &&
                confirmBinding.ctrl == isCtrl &&
                confirmBinding.shift == isShift
            if (matchesConfigured || (!isCtrl && !isShift && normKey == KeyEvent.KEYCODE_ENTER)) {
                confirmBezierCurve()
                return true
            }
        }

        // Priority 1 in Estúdio 3D: dispatch STUDIO3D_* actions before 2D drawing tools
        if (state.isCameraSideView3D) {
            for (action in ShortcutAction.entries) {
                if (!action.name.startsWith("STUDIO3D_")) continue
                val binding = bindings[action] ?: continue
                if (normalizeShortcutKeyCode(binding.keyCode) == normKey &&
                    binding.ctrl == isCtrl &&
                    binding.shift == isShift
                ) {
                    if (executeShortcutAction(action, context)) {
                        return true
                    }
                }
            }
        }

        // Dispatch remaining user-configurable shortcut table (exact Ctrl + Shift + Key match)
        for (action in ShortcutAction.entries) {
            if (action.name.startsWith("STUDIO3D_") && action != ShortcutAction.STUDIO3D_TOGGLE_NODES && action != ShortcutAction.STUDIO3D_CAMERA_POV) {
                continue
            }
            val binding = bindings[action] ?: continue
            if (normalizeShortcutKeyCode(binding.keyCode) == normKey &&
                binding.ctrl == isCtrl &&
                binding.shift == isShift
            ) {
                if (executeShortcutAction(action, context)) {
                    return true
                }
            }
        }

        // Handle DELETE alias for FORWARD_DEL when user didn't remap CLEAR_FRAME away from Delete
        if (event.keyCode == KeyEvent.KEYCODE_DEL) {
            if (_uiState.value.activeSelection.isActive) {
                deleteSelection()
                return true
            }
            val clearBinding = bindings[ShortcutAction.CLEAR_FRAME]
            if (clearBinding != null &&
                clearBinding.keyCode == KeyEvent.KEYCODE_FORWARD_DEL &&
                clearBinding.ctrl == isCtrl &&
                clearBinding.shift == isShift
            ) {
                clearCurrentFrame()
                return true
            }
        }
        return false
    }

    // --- Zen / Focus Mode (Ocultação de Barras com TAB) & Timeline Zoom ---

    fun toggleZenMode() {
        _uiState.update { it.copy(isZenModeActive = !it.isZenModeActive) }
    }

    fun setZenModeActive(active: Boolean) {
        _uiState.update { it.copy(isZenModeActive = active) }
    }

    fun updateZenModeSettings(settings: com.example.model.ZenModeSettings) {
        _uiState.update {
            it.copy(preferences = it.preferences.copy(zenModeSettings = settings))
        }
        appContext?.let { ctx ->
            PreferencesStorageManager.savePreferences(ctx, _uiState.value.preferences)
        }
    }

    fun setTimelineZoom(zoom: Float) {
        _uiState.update { it.copy(timelineZoom = zoom.coerceIn(0.5f, 3.5f)) }
    }

    fun zoomTimeline(factor: Float) {
        _uiState.update {
            val newZ = (it.timelineZoom * factor).coerceIn(0.5f, 3.5f)
            it.copy(timelineZoom = newZ)
        }
    }

    // --- Frame & Layer Manipulation ---

    fun goToFrame(index: Int) {
        val state = _uiState.value
        val total = state.project.frames.size
        if (total == 0) return
        val clamped = index.coerceIn(0, total - 1)
        val targetTick = TimelineTrackEngine.computeCelStartTick(state.project, state.activeLayerIndex, clamped)
        if (clamped != state.currentFrameIndex ||
            targetTick != state.currentTimelineTick ||
            state.activeScrubTimeMs != null ||
            state.playbackTimeMs != null
        ) {
            _uiState.update { s ->
                saveCurrentFrameTargetPreference(s)
                val targetFrame = s.project.frames[clamped]
                val (nextIsLocal, nextLocalIdx) = resolveTargetStateForFrame(
                    targetFrame = targetFrame,
                    fallbackActiveLocalIdx = s.activeLocalLayerIndex,
                    fallbackIsLocal = s.activeTargetIsFrameLocalLayer
                )
                val resolvedTick = TimelineTrackEngine.computeCelStartTick(s.project, s.activeLayerIndex, clamped)
                s.copy(
                    currentFrameIndex = clamped,
                    currentTimelineTick = resolvedTick,
                    activeScrubTimeMs = null,
                    playbackTimeMs = null,
                    bezierNodes = emptyList(),
                    isBezierClosed = false,
                    activeSelection = SelectionRegion(isActive = false),
                    activeLocalLayerIndex = nextLocalIdx,
                    activeTargetIsFrameLocalLayer = nextIsLocal,
                    project = s.project.copy(lastActiveFrameIndex = clamped, updatedAt = System.currentTimeMillis())
                )
            }
            if (state.isPlaying) {
                val timeMs = TimelineTrackEngine.tickToTimeMs(targetTick, state.project.fps)
                MediaAssetManager.seekAudio(timeMs.toInt())
            }
            updateUndoRedoAvailability()
        }
    }

    /**
     * Seeks the timeline Pinça to an arbitrary timeline [tick] cleanly, keeping every timeline layer's
     * independent cel alignment intact while syncing [currentFrameIndex] to the active layer's cel.
     */
    fun goToTimelineTick(tick: Int) {
        val state = _uiState.value
        if (state.project.frames.isEmpty()) return
        val safeTick = tick.coerceAtLeast(0)
        val preferredFrame = TimelineTrackEngine.resolvePreferredFrameIndexAtTick(
            project = state.project,
            activeLayerIndex = state.activeLayerIndex,
            tick = safeTick,
            fallbackFrameIndex = state.currentFrameIndex
        )
        _uiState.update { s ->
            val nextFrame = TimelineTrackEngine.resolvePreferredFrameIndexAtTick(
                project = s.project,
                activeLayerIndex = s.activeLayerIndex,
                tick = safeTick,
                fallbackFrameIndex = s.currentFrameIndex
            )
            if (nextFrame != s.currentFrameIndex) {
                saveCurrentFrameTargetPreference(s)
            }
            val targetFrame = s.project.frames[nextFrame]
            val (nextIsLocal, nextLocalIdx) = resolveTargetStateForFrame(
                targetFrame = targetFrame,
                fallbackActiveLocalIdx = s.activeLocalLayerIndex,
                fallbackIsLocal = s.activeTargetIsFrameLocalLayer
            )
            val targetChanged = nextFrame != s.currentFrameIndex
            s.copy(
                currentTimelineTick = safeTick,
                currentFrameIndex = nextFrame,
                activeScrubTimeMs = null,
                playbackTimeMs = null,
                bezierNodes = if (targetChanged) emptyList() else s.bezierNodes,
                isBezierClosed = if (targetChanged) false else s.isBezierClosed,
                activeSelection = if (targetChanged) SelectionRegion(isActive = false) else s.activeSelection,
                activeLocalLayerIndex = nextLocalIdx,
                activeTargetIsFrameLocalLayer = nextIsLocal,
                project = s.project.copy(lastActiveFrameIndex = nextFrame, updatedAt = System.currentTimeMillis())
            )
        }
        if (state.isPlaying) {
            val timeMs = TimelineTrackEngine.tickToTimeMs(safeTick, state.project.fps)
            MediaAssetManager.seekAudio(timeMs.toInt())
        }
        if (preferredFrame != state.currentFrameIndex) {
            updateUndoRedoAvailability()
        }
    }

    fun selectLayerCel(layerIndex: Int, frameIndex: Int, tick: Int? = null) {
        val state = _uiState.value
        val frames = state.project.frames
        if (frames.isEmpty()) return
        val safeFrame = frameIndex.coerceIn(0, frames.lastIndex)
        val f = frames[safeFrame]
        val safeLayer = layerIndex.coerceIn(0, (f.layers.size - 1).coerceAtLeast(0))
        val targetTick = tick ?: TimelineTrackEngine.computeCelStartTick(state.project, safeLayer, safeFrame)
        perFrameLocalTarget[f.id] = false to 0
        _uiState.update { s ->
            val targetChanged = safeFrame != s.currentFrameIndex || safeLayer != s.activeLayerIndex || s.activeTargetIsFrameLocalLayer
            if (safeFrame != s.currentFrameIndex) {
                saveCurrentFrameTargetPreference(s)
            }
            s.copy(
                activeLayerIndex = safeLayer,
                activeTargetIsFrameLocalLayer = false,
                currentFrameIndex = safeFrame,
                currentTimelineTick = targetTick.coerceAtLeast(0),
                activeScrubTimeMs = null,
                playbackTimeMs = null,
                bezierNodes = if (safeFrame != s.currentFrameIndex) emptyList() else s.bezierNodes,
                isBezierClosed = if (safeFrame != s.currentFrameIndex) false else s.isBezierClosed,
                activeSelection = if (targetChanged) SelectionRegion(isActive = false) else s.activeSelection,
                project = s.project.copy(lastActiveFrameIndex = safeFrame, updatedAt = System.currentTimeMillis())
            )
        }
        updateUndoRedoAvailability()
    }

    /**
     * Stretches or shrinks ONLY the cel `(layerIndex, frameIndex)` to [holdTicks] without altering any
     * other timeline layer row's timing (PC & Mobile decoupled layer timing).
     */
    fun setLayerCelDuration(layerIndex: Int, frameIndex: Int, holdTicks: Int) {
        _uiState.update { state ->
            val updatedProj = TimelineTrackEngine.setLayerCelDuration(
                project = state.project,
                layerIndex = layerIndex,
                frameIndex = frameIndex,
                newHoldTicks = holdTicks
            )
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(project = updatedProj)
        }
    }

    /**
     * Moves a cel `(layerIndex, frameIndex)` horizontally along its own timeline layer track to [targetTick]
     * without affecting other timeline layers.
     */
    fun moveLayerCelToTick(layerIndex: Int, frameIndex: Int, targetTick: Int) {
        _uiState.update { state ->
            val updatedProj = TimelineTrackEngine.moveLayerCelToTick(
                project = state.project,
                layerIndex = layerIndex,
                frameIndex = frameIndex,
                targetTick = targetTick
            )
            val nextTick = if (state.activeLayerIndex == layerIndex && state.currentFrameIndex == frameIndex) {
                TimelineTrackEngine.computeCelStartTick(updatedProj, layerIndex, frameIndex)
            } else {
                state.currentTimelineTick
            }
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                currentTimelineTick = nextTick,
                statusMessage = "Quadro movido na camada para T${targetTick + 1}."
            )
        }
    }

    fun activateOrAddCelOnLayerAtTick(layerIndex: Int, tick: Int) {
        _uiState.update { state ->
            val (updatedProj, celFrameIdx) = TimelineTrackEngine.ensureCelAtTick(
                project = state.project,
                layerIndex = layerIndex,
                tick = tick
            )
            val safeLayer = layerIndex.coerceIn(0, (updatedProj.frames[celFrameIdx].layers.size - 1).coerceAtLeast(0))
            val targetChanged = celFrameIdx != state.currentFrameIndex || safeLayer != state.activeLayerIndex || state.activeTargetIsFrameLocalLayer
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                activeLayerIndex = safeLayer,
                activeTargetIsFrameLocalLayer = false,
                currentFrameIndex = celFrameIdx,
                currentTimelineTick = tick.coerceAtLeast(0),
                activeScrubTimeMs = null,
                playbackTimeMs = null,
                activeSelection = if (targetChanged) SelectionRegion(isActive = false) else state.activeSelection
            )
        }
        updateUndoRedoAvailability()
    }

    /**
     * Interactive timeline Pinça (Playhead) scrubbing: seeks continuous ticks/frames & triggers real-time audio scrubbing for lip-sync.
     */
    fun scrubToTimelineMs(timeMs: Long) {
        val state = _uiState.value
        if (state.isPlaying) {
            pausePlayback()
        }
        val proj = state.project
        val totalTicks = TimelineTrackEngine.computeTotalTicks(
            proj,
            includeCameraRunway = state.isCameraTimelineOpen || proj.camera3D.isEnabled
        )
        val totalDurationMs = (totalTicks.toLong() * 1000L) / max(1, proj.fps)
        val audioAsset = proj.mediaAssets.firstOrNull { it.type == "audio" }
        val maxMs = max(totalDurationMs, (audioAsset?.durationSeconds?.times(1000.0)?.toLong() ?: 0L)).coerceAtLeast(100L)
        val clampedMs = timeMs.coerceIn(0L, maxMs)
        val tickFloat = TimelineTrackEngine.timeMsToTickFloat(clampedMs, proj.fps)
        val targetTick = tickFloat.toInt().coerceIn(0, (totalTicks - 1).coerceAtLeast(0))
        val targetFrameIdx = TimelineTrackEngine.resolvePreferredFrameIndexAtTick(
            project = proj,
            activeLayerIndex = state.activeLayerIndex,
            tick = targetTick,
            fallbackFrameIndex = state.currentFrameIndex
        )

        val frameChanged = targetFrameIdx != state.currentFrameIndex
        _uiState.update { s ->
            if (frameChanged) {
                saveCurrentFrameTargetPreference(s)
            }
            val targetFrame = s.project.frames[targetFrameIdx]
            val (nextIsLocal, nextLocalIdx) = resolveTargetStateForFrame(
                targetFrame = targetFrame,
                fallbackActiveLocalIdx = s.activeLocalLayerIndex,
                fallbackIsLocal = s.activeTargetIsFrameLocalLayer
            )
            s.copy(
                currentFrameIndex = targetFrameIdx,
                currentTimelineTick = targetTick,
                activeScrubTimeMs = clampedMs,
                playbackTimeMs = null,
                activeLocalLayerIndex = nextLocalIdx,
                activeTargetIsFrameLocalLayer = nextIsLocal,
                project = if (frameChanged) s.project.copy(lastActiveFrameIndex = targetFrameIdx) else s.project
            )
        }
        if (frameChanged) {
            updateUndoRedoAvailability()
        }
        if (audioAsset != null && audioAsset.uriString.isNotBlank()) {
            MediaAssetManager.scrubAudioAtMs(
                filePath = audioAsset.uriString,
                targetMs = clampedMs,
                volumePercent = audioAsset.audioVolumePercent,
                muted = audioAsset.audioMuted
            )
        }
    }

    fun endAudioScrub() {
        MediaAssetManager.endAudioScrub()
        _uiState.update { it.copy(activeScrubTimeMs = null) }
    }

    fun setFrameHoldDuration(frameIndex: Int, holdCount: Int) {
        val clampedHold = holdCount.coerceIn(1, 120)
        _uiState.update { state ->
            val updated = state.project.frames.toMutableList()
            if (frameIndex in updated.indices) {
                val orig = updated[frameIndex]
                val mappedLayers = orig.layers.map { l ->
                    if (l.celHoldTicks != null) l.copy(celHoldTicks = clampedHold) else l
                }
                updated[frameIndex] = orig.copy(holdFrames = clampedHold, layers = mappedLayers)
                state.copy(
                    project = state.project.copy(frames = updated, updatedAt = System.currentTimeMillis())
                )
            } else state
        }
    }

    fun stepCurrentFrameHoldFrames(delta: Int) {
        if (delta == 0) return
        val state = _uiState.value
        val frameIndex = state.currentFrameIndex
        val currFrame = state.project.frames.getOrNull(frameIndex) ?: return
        val activeCel = TimelineTrackEngine.resolveCelAtTick(
            state.project,
            state.activeLayerIndex,
            state.currentTimelineTick
        )
        val baseHold = activeCel?.durationTicks ?: currFrame.holdFrames
        val targetHold = (baseHold + delta).coerceIn(1, 120)
        if (targetHold == baseHold) return
        pushCurrentFrameToUndo()
        if (activeCel != null) {
            setLayerCelDuration(state.activeLayerIndex, activeCel.frameIndex, targetHold)
        } else {
            setFrameHoldDuration(frameIndex, targetHold)
        }
        updateUndoRedoAvailability()
    }

    fun performBucketFill(x: Float, y: Float) {
        val initial = _uiState.value
        val useLocalInit = initial.activeTargetIsFrameLocalLayer &&
            (initial.project.frames.getOrNull(initial.currentFrameIndex)?.localLayers?.isNotEmpty() == true)
        if (!useLocalInit && TimelineTrackEngine.resolveCelAtTick(initial.project, initial.activeLayerIndex, initial.currentTimelineTick) == null) {
            activateOrAddCelOnLayerAtTick(initial.activeLayerIndex, initial.currentTimelineTick)
        }
        val state = _uiState.value
        val proj = state.project
        val frameIndex = state.currentFrameIndex
        val rawCurrFrame = proj.frames.getOrNull(frameIndex) ?: return
        val composedRefFrame = TimelineTrackEngine.composeFrameAtTick(
            project = proj,
            tick = state.currentTimelineTick,
            activeLayerIndex = state.activeLayerIndex,
            fallbackFrameIndex = frameIndex
        )
        val currFrame = rawCurrFrame.copy(layers = composedRefFrame.layers)
        val projW = proj.resolution.width.coerceAtLeast(1)
        val projH = proj.resolution.height.coerceAtLeast(1)

        // Compute working bounds = union of [0..projW, 0..projH] + active/reference strokes AABB + 64px safety margin
        val fillColor = state.currentColor
        val cfg = state.bucketConfig
        val fillOpacity = (state.brushOpacity * cfg.fillOpacity).coerceIn(0.05f, 1.0f)
        val activeSel = state.activeSelection
        val selectionClipPoly = if (activeSel.isActive && activeSel.points.size >= 3) {
            SelectionGeometryHelper.transformSelectionPolygon(activeSel)
        } else null

        val allFrameLayers = currFrame.layers + currFrame.localLayers
        val refLayerIds: Set<String>? = if (cfg.referenceMode == BucketReferenceMode.SELECTED_LAYERS) {
            val chosen = allFrameLayers.filter {
                it.isVisible && (it.isBucketReference || it.id in cfg.selectedReferenceLayerIds)
            }.map { it.id }.toSet()
            if (chosen.isNotEmpty()) chosen else null
        } else {
            null
        }

        var bMinX = 0f
        var bMinY = 0f
        var bMaxX = projW.toFloat()
        var bMaxY = projH.toFloat()
        var hasStrokeOutside = false
        for (layer in allFrameLayers) {
            if (!layer.isVisible) continue
            if (refLayerIds != null && layer.id !in refLayerIds) continue
            for (st in layer.strokes) {
                if (st.points.isEmpty()) continue
                val pad = st.brushSize * 0.6f + 64f
                val sMinX = (if (st.minX != Float.MAX_VALUE) st.minX else st.points.minOf { it.x }) - pad
                val sMinY = (if (st.minY != Float.MAX_VALUE) st.minY else st.points.minOf { it.y }) - pad
                val sMaxX = (if (st.maxX != -Float.MAX_VALUE) st.maxX else st.points.maxOf { it.x }) + pad
                val sMaxY = (if (st.maxY != -Float.MAX_VALUE) st.maxY else st.points.maxOf { it.y }) + pad
                if (sMinX < bMinX) { bMinX = sMinX; hasStrokeOutside = true }
                if (sMinY < bMinY) { bMinY = sMinY; hasStrokeOutside = true }
                if (sMaxX > bMaxX) { bMaxX = sMaxX; hasStrokeOutside = true }
                if (sMaxY > bMaxY) { bMaxY = sMaxY; hasStrokeOutside = true }
            }
        }
        // If user clicked far into unbounded empty void outside canvas + 64px stroke margin, abort immediately!
        if (x < bMinX || x > bMaxX || y < bMinY || y > bMaxY) {
            val msg = I18nManager.stringsFor(state.preferences.appLanguage).bucketOpenAreaAborted
            _uiState.update { it.copy(statusMessage = msg) }
            return
        }
        val winLeft = bMinX - 8f
        val winTop = bMinY - 8f
        val winRight = bMaxX + 8f
        val winBottom = bMaxY + 8f
        val winW = (winRight - winLeft).coerceAtLeast(1f)
        val winH = (winBottom - winTop).coerceAtLeast(1f)
        val isSeedOutsideSheet = (x < 0f || x > projW.toFloat() || y < 0f || y > projH.toFloat())
        val abortOnVoid = isSeedOutsideSheet || hasStrokeOutside

        val stopsJson = if (cfg.fillMode == BucketFillMode.GRADIENT && cfg.gradientStops.size >= 2) {
            org.json.JSONArray().apply {
                cfg.gradientStops.forEach { st ->
                    put(org.json.JSONObject().apply {
                        put("pos", st.position.toDouble())
                        put("argb", st.color)
                    })
                }
            }.toString()
        } else null

        bucketFillJob?.cancel()
        NativeRustBridge.resetFloodFillCancellation()
        bucketFillJob = viewModelScope.launch {
            var abortedOpenVoid = false
            var fillScaleUsed = 1.0f
            val spans = withContext(KodanimaDispatchers.backgroundRender) {
                var bmp: Bitmap? = null
                try {
                    if (!isActive || NativeRustBridge.isFloodFillCancelled()) return@withContext emptyList<StrokePoint>()
                    val maxFloodDim = 2200f
                    val fillScale = if (winW > maxFloodDim || winH > maxFloodDim) {
                        min(maxFloodDim / winW, maxFloodDim / winH)
                    } else 1.0f
                    fillScaleUsed = fillScale
                    val bmpW = (winW * fillScale).toInt().coerceIn(8, 2200)
                    val bmpH = (winH * fillScale).toInt().coerceIn(8, 2200)

                    bmp = KodanimaGraphicsEngine.renderSelectedLayersRegionToBitmap(
                        frame = currFrame,
                        width = bmpW,
                        height = bmpH,
                        selectedLayerIds = refLayerIds,
                        offsetX = winLeft,
                        offsetY = winTop,
                        renderScale = fillScale,
                        projectWidth = projW,
                        projectHeight = projH,
                        backgroundColor = android.graphics.Color.TRANSPARENT
                    )
                    if (!isActive || NativeRustBridge.isFloodFillCancelled()) return@withContext emptyList<StrokePoint>()
                    val px = ((x - winLeft) * fillScale).toInt().coerceIn(0, bmp.width - 1)
                    val py = ((y - winTop) * fillScale).toInt().coerceIn(0, bmp.height - 1)

                    val safeRes = KodanimaGraphicsEngine.createSafeFloodFillSpans(
                        bitmap = bmp,
                        startX = px,
                        startY = py,
                        offsetX = winLeft,
                        offsetY = winTop,
                        worldScale = fillScale,
                        tolerance = cfg.tolerance.coerceIn(0, 140),
                        selectionPoly = selectionClipPoly,
                        isSelectionInverted = activeSel.isInverted,
                        expandPixels = cfg.expandPixels,
                        closeGapsPixels = cfg.closeGapsPixels.coerceIn(0, 6),
                        abortOnOuterPerimeter = abortOnVoid,
                        aaFeather = 0.75f
                    )
                    if (safeRes.isUnboundedVoid) {
                        abortedOpenVoid = true
                        return@withContext emptyList<StrokePoint>()
                    }
                    if (!isActive || NativeRustBridge.isFloodFillCancelled()) return@withContext emptyList<StrokePoint>()
                    safeRes.spans
                } finally {
                    KodanimaBitmapPool.release(bmp)
                }
            }
            if (!isActive || NativeRustBridge.isFloodFillCancelled()) return@launch
            if (abortedOpenVoid) {
                val msg = I18nManager.stringsFor(_uiState.value.preferences.appLanguage).bucketOpenAreaAborted
                _uiState.update { it.copy(statusMessage = msg) }
                return@launch
            }
            if (spans.isNotEmpty()) {
                var sMinX = Float.MAX_VALUE
                var sMinY = Float.MAX_VALUE
                var sMaxX = -Float.MAX_VALUE
                var sMaxY = -Float.MAX_VALUE
                for (pt in spans) {
                    if (pt.x < sMinX) sMinX = pt.x
                    if (pt.y < sMinY) sMinY = pt.y
                    if (pt.x > sMaxX) sMaxX = pt.x
                    if (pt.y > sMaxY) sMaxY = pt.y
                }
                val activeMeshPts = if (cfg.fillMode == BucketFillMode.TEXTURE && cfg.meshControlPoints.size >= 4) {
                    cfg.meshControlPoints
                } else null
                val spanBrushStep = max(1.0f, 1.0f / fillScaleUsed.coerceAtLeast(0.05f))
                val stroke = DrawingStroke(
                    tool = ToolType.BUCKET,
                    color = fillColor,
                    brushSize = spanBrushStep,
                    opacity = fillOpacity,
                    points = spans,
                    isFilled = true,
                    clipPolygon = selectionClipPoly,
                    clipInverted = if (selectionClipPoly != null) activeSel.isInverted else false,
                    clipBoundsWidth = projW.toFloat(),
                    clipBoundsHeight = projH.toFloat(),
                    minX = sMinX,
                    minY = sMinY,
                    maxX = sMaxX,
                    maxY = sMaxY,
                    bucketFillModeName = cfg.fillMode.name,
                    bucketGradientTypeName = cfg.gradientType.name,
                    bucketGradientAngleDeg = cfg.gradientAngleDeg,
                    bucketGradientStopsJson = stopsJson,
                    bucketTextureUri = if (cfg.fillMode == BucketFillMode.TEXTURE) cfg.texturePatternUri else null,
                    bucketTextureScale = cfg.textureScale,
                    bucketTextureRotationDeg = cfg.textureRotationDeg,
                    bucketMeshGridDensity = if (activeMeshPts != null) cfg.meshGridDensity else 0,
                    bucketMeshControlPoints = activeMeshPts
                )
                commitBucketStrokeToDestination(stroke, frameIndex)
            }
        }
    }

    /**
     * Routes a bucket fill stroke either to the active layer or—when [BucketFillConfig.paintUnderneathLineArt]
     * is enabled—to a dedicated [Layer.isBucketLayer] positioned below the line art (reusing any existing
     * bucket layer before creating one).
     */
    private fun commitBucketStrokeToDestination(stroke: DrawingStroke, frameIndex: Int) {
        val stateNow = _uiState.value
        val cfg = stateNow.bucketConfig
        val currFrame = stateNow.project.frames.getOrNull(frameIndex) ?: return
        if (!cfg.paintUnderneathLineArt) {
            addStrokeToCurrentLayer(stroke)
            return
        }

        val useLocal = isUsingLocalLayer(stateNow, currFrame)
        if (useLocal) {
            val locals = currFrame.localLayers
            val explicitIdx = cfg.activeBucketTargetLayerId?.let { targetId ->
                locals.indexOfFirst { it.id == targetId && it.isVisible && !it.isLocked }
            }?.takeIf { it >= 0 }
            val activeIdx = stateNow.activeLocalLayerIndex.coerceIn(0, (locals.size - 1).coerceAtLeast(0))
            val existingBelowIdx = locals.indices.lastOrNull { idx ->
                idx <= activeIdx && locals[idx].isBucketLayer && locals[idx].isVisible && !locals[idx].isLocked
            } ?: locals.indexOfFirst { it.isBucketLayer && it.isVisible && !it.isLocked }.takeIf { it >= 0 }

            var createdLocalLayer: Layer? = null
            var createdInsertAt = 0
            val targetIdx = explicitIdx ?: existingBelowIdx ?: run {
                val newLayer = Layer(
                    name = "Balde ${locals.count { it.isBucketLayer } + 1}",
                    isBucketLayer = true
                )
                val insertAt = activeIdx.coerceIn(0, locals.size)
                createdLocalLayer = newLayer
                createdInsertAt = insertAt
                _uiState.update { st ->
                    val f = st.project.frames.getOrNull(frameIndex) ?: return@update st
                    val mutableLocals = f.localLayers.toMutableList()
                    mutableLocals.add(insertAt, newLayer)
                    val updatedFrames = st.project.frames.toMutableList()
                    updatedFrames[frameIndex] = f.copy(localLayers = mutableLocals)
                    val nextActiveLocal = if (st.activeLocalLayerIndex >= insertAt) st.activeLocalLayerIndex + 1 else st.activeLocalLayerIndex
                    st.copy(
                        project = st.project.copy(frames = updatedFrames),
                        activeLocalLayerIndex = nextActiveLocal,
                        bucketConfig = st.bucketConfig.copy(activeBucketTargetLayerId = newLayer.id)
                    )
                }
                insertAt
            }
            if (createdLocalLayer != null && _uiState.value.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
                multiplayerEngine.sendInsertLayerAt(
                    frameIndex = frameIndex,
                    insertAt = createdInsertAt,
                    layer = createdLocalLayer!!,
                    isLocalLayer = true
                )
            }
            addStrokeToSpecificLayer(stroke, frameIndex, targetIdx, isLocalLayer = true)
        } else {
            val layers = currFrame.layers
            val explicitIdx = cfg.activeBucketTargetLayerId?.let { targetId ->
                layers.indexOfFirst { it.id == targetId && it.isVisible && !it.isLocked }
            }?.takeIf { it >= 0 }
            val activeIdx = stateNow.activeLayerIndex.coerceIn(0, (layers.size - 1).coerceAtLeast(0))
            val existingBelowIdx = layers.indices.lastOrNull { idx ->
                idx <= activeIdx && layers[idx].isBucketLayer && layers[idx].isVisible && !layers[idx].isLocked
            } ?: layers.indexOfFirst { it.isBucketLayer && it.isVisible && !it.isLocked }.takeIf { it >= 0 }

            var createdMainLayer: Layer? = null
            var createdMainInsertAt = 0
            val targetIdx = explicitIdx ?: existingBelowIdx ?: run {
                val newName = "Balde ${layers.count { it.isBucketLayer } + 1}"
                val insertAt = activeIdx.coerceIn(0, layers.size)
                var createdLayerForCurrentFrame: Layer? = null
                _uiState.update { st ->
                    val updatedFrames = st.project.frames.mapIndexed { fIdx, f ->
                        val created = Layer(name = newName, isBucketLayer = true)
                        if (fIdx == frameIndex) createdLayerForCurrentFrame = created
                        val list = f.layers.toMutableList()
                        val safeInsert = insertAt.coerceIn(0, list.size)
                        list.add(safeInsert, created)
                        f.copy(layers = list)
                    }
                    val nextActiveLayer = if (st.activeLayerIndex >= insertAt) st.activeLayerIndex + 1 else st.activeLayerIndex
                    st.copy(
                        project = st.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis()),
                        activeLayerIndex = nextActiveLayer,
                        bucketConfig = st.bucketConfig.copy(activeBucketTargetLayerId = createdLayerForCurrentFrame?.id)
                    )
                }
                createdMainLayer = createdLayerForCurrentFrame
                createdMainInsertAt = insertAt
                insertAt
            }
            if (createdMainLayer != null && _uiState.value.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
                multiplayerEngine.sendInsertLayerAt(
                    frameIndex = frameIndex,
                    insertAt = createdMainInsertAt,
                    layer = createdMainLayer!!,
                    isLocalLayer = false
                )
            }
            addStrokeToSpecificLayer(stroke, frameIndex, targetIdx, isLocalLayer = false)
        }
    }

    private fun resolveActiveTargetFrameIndex(state: EditorUiState): Int {
        val frames = state.project.frames
        if (frames.isEmpty()) return 0
        val fallback = state.currentFrameIndex.coerceIn(0, frames.lastIndex)
        if (state.activeTargetIsFrameLocalLayer && frames[fallback].localLayers.isNotEmpty()) {
            return fallback
        }
        val resolved = TimelineTrackEngine.resolveCelAtTick(
            state.project,
            state.activeLayerIndex,
            state.currentTimelineTick
        )?.frameIndex
        return (resolved ?: fallback).coerceIn(0, frames.lastIndex)
    }

    fun performMagicWand(x: Float, y: Float) {
        val state = _uiState.value
        val proj = state.project
        if (proj.frames.isEmpty()) return
        val targetFrameIdx = resolveActiveTargetFrameIndex(state)
        val currFrame = proj.frames.getOrNull(targetFrameIdx) ?: return
        val useLocal = isUsingLocalLayer(state, currFrame)
        val targetList = if (useLocal) currFrame.localLayers else currFrame.layers
        if (targetList.isEmpty()) return
        val validLayerIdx = (if (useLocal) state.activeLocalLayerIndex else state.activeLayerIndex)
            .coerceIn(0, targetList.lastIndex)
        val targetLayer = targetList[validLayerIdx]
        val layerStrokes = targetLayer.strokes

        // Render ONLY the active editing layer (never Onion Skin, Symbols, or other layers)
        val isolatedLayerFrame = Frame(
            id = currFrame.id,
            layers = listOf(
                targetLayer.copy(
                    isVisible = true,
                    opacity = if (targetLayer.opacity <= 0f) 1f else targetLayer.opacity
                )
            )
        )

        viewModelScope.launch {
            val wandResult = try {
                withContext(KodanimaDispatchers.backgroundRender) {
                    var bmp: Bitmap? = null
                    try {
                        bmp = KodanimaGraphicsEngine.renderFrameToBitmap(
                            isolatedLayerFrame,
                            proj.resolution.width.coerceAtLeast(1),
                            proj.resolution.height.coerceAtLeast(1),
                            android.graphics.Color.WHITE
                        )
                        val px = x.toInt().coerceIn(0, (bmp.width - 1).coerceAtLeast(0))
                        val py = y.toInt().coerceIn(0, (bmp.height - 1).coerceAtLeast(0))
                        KodanimaGraphicsEngine.createMagicWandRegion(bmp, px, py, tolerance = 24)
                    } finally {
                        KodanimaBitmapPool.release(bmp)
                    }
                }
            } catch (_: Throwable) {
                clearSelection()
                return@launch
            }
            val latest = _uiState.value
            if (resolveActiveTargetFrameIndex(latest) != targetFrameIdx) return@launch
            if (wandResult.boundary.size < 3) {
                clearSelection()
                return@launch
            }
            val split = SelectionGeometryHelper.splitStrokesByPolygon(layerStrokes, wandResult.boundary)
            _uiState.update {
                it.copy(
                    activeSelection = SelectionRegion(
                        isActive = true,
                        points = wandResult.boundary,
                        minX = wandResult.minX,
                        minY = wandResult.minY,
                        maxX = wandResult.maxX,
                        maxY = wandResult.maxY,
                        capturedStrokes = split.capturedInside,
                        hiddenSourceStrokeIds = split.affectedOriginalIds,
                        outsideReplacementStrokes = split.stationaryOutside
                    )
                )
            }
        }
    }

    fun setLassoSelection(points: List<StrokePoint>) {
        if (points.size < 3) {
            clearSelection()
            return
        }
        val closed = if (points.first() != points.last()) points + points.first() else points
        val minX = closed.minOf { it.x }
        val minY = closed.minOf { it.y }
        val maxX = closed.maxOf { it.x }
        val maxY = closed.maxOf { it.y }

        val state = _uiState.value
        val frameIdx = resolveActiveTargetFrameIndex(state)
        val currFrame = state.project.frames.getOrNull(frameIdx)
        val useLocal = currFrame != null && state.activeTargetIsFrameLocalLayer && currFrame.localLayers.isNotEmpty()
        val targetList = if (useLocal) currFrame!!.localLayers else (currFrame?.layers ?: emptyList())
        val validLayerIdx = if (targetList.isNotEmpty()) {
            val raw = if (useLocal) state.activeLocalLayerIndex else state.activeLayerIndex
            raw.coerceIn(0, targetList.lastIndex)
        } else 0
        val strokes = targetList.getOrNull(validLayerIdx)?.strokes ?: emptyList()

        // Split strokes cleanly along polygon intersections so only segments INSIDE the active layer/cel are captured
        val projW = state.project.resolution.width.toFloat()
        val projH = state.project.resolution.height.toFloat()
        val split = SelectionGeometryHelper.splitStrokesByPolygon(
            strokes = strokes,
            poly = closed,
            boundsWidth = projW,
            boundsHeight = projH
        )

        _uiState.update {
            it.copy(
                activeSelection = SelectionRegion(
                    isActive = true,
                    points = closed,
                    minX = minX,
                    minY = minY,
                    maxX = maxX,
                    maxY = maxY,
                    capturedStrokes = split.capturedInside,
                    hiddenSourceStrokeIds = split.affectedOriginalIds,
                    outsideReplacementStrokes = split.stationaryOutside,
                    isInverted = false
                )
            )
        }
    }

    fun invertSelection() {
        val state = _uiState.value
        val sel = state.activeSelection
        if (!sel.isActive || sel.points.size < 3) return
        val frameIdx = resolveActiveTargetFrameIndex(state)
        val currFrame = state.project.frames.getOrNull(frameIdx) ?: return
        val useLocal = isUsingLocalLayer(state, currFrame)
        val targetList = if (useLocal) currFrame.localLayers else currFrame.layers
        if (targetList.isEmpty()) return
        val validLayerIdx = (if (useLocal) state.activeLocalLayerIndex else state.activeLayerIndex)
            .coerceIn(0, targetList.lastIndex)
        val strokes = targetList.getOrNull(validLayerIdx)?.strokes ?: emptyList()

        val transformedPoly = SelectionGeometryHelper.transformSelectionPolygon(sel)
        val nextInverted = !sel.isInverted
        val projW = state.project.resolution.width.toFloat()
        val projH = state.project.resolution.height.toFloat()
        val split = SelectionGeometryHelper.splitStrokesBySelection(
            strokes = strokes,
            poly = transformedPoly,
            isInverted = nextInverted,
            boundsWidth = projW,
            boundsHeight = projH
        )
        val minX = transformedPoly.minOf { it.x }
        val minY = transformedPoly.minOf { it.y }
        val maxX = transformedPoly.maxOf { it.x }
        val maxY = transformedPoly.maxOf { it.y }

        _uiState.update {
            it.copy(
                activeSelection = SelectionRegion(
                    isActive = true,
                    points = transformedPoly,
                    minX = minX,
                    minY = minY,
                    maxX = maxX,
                    maxY = maxY,
                    capturedStrokes = split.capturedInside,
                    hiddenSourceStrokeIds = split.affectedOriginalIds,
                    outsideReplacementStrokes = split.stationaryOutside,
                    isInverted = nextInverted
                ),
                statusMessage = if (nextInverted) {
                    "Seleção invertida: área externa editável e interior protegido."
                } else {
                    "Seleção normal restaurada: interior editável."
                }
            )
        }
    }

    private fun ensureSelectionCaptured(state: EditorUiState): SelectionRegion {
        val sel = state.activeSelection
        if (!sel.isActive || sel.points.size < 3) return sel
        if (sel.capturedStrokes.isNotEmpty() || sel.hiddenSourceStrokeIds.isNotEmpty()) return sel
        val frameIdx = resolveActiveTargetFrameIndex(state)
        val currFrame = state.project.frames.getOrNull(frameIdx) ?: return sel
        val useLocal = isUsingLocalLayer(state, currFrame)
        val targetList = if (useLocal) currFrame.localLayers else currFrame.layers
        if (targetList.isEmpty()) return sel
        val validLayerIdx = (if (useLocal) state.activeLocalLayerIndex else state.activeLayerIndex)
            .coerceIn(0, targetList.lastIndex)
        val strokes = targetList[validLayerIdx].strokes
        val poly = SelectionGeometryHelper.transformSelectionPolygon(sel)
        val split = SelectionGeometryHelper.splitStrokesBySelection(
            strokes = strokes,
            poly = poly,
            isInverted = sel.isInverted,
            boundsWidth = state.project.resolution.width.toFloat(),
            boundsHeight = state.project.resolution.height.toFloat()
        )
        return sel.copy(
            points = poly,
            minX = poly.minOf { it.x },
            minY = poly.minOf { it.y },
            maxX = poly.maxOf { it.x },
            maxY = poly.maxOf { it.y },
            offsetX = 0f,
            offsetY = 0f,
            scaleX = 1f,
            scaleY = 1f,
            rotationDegrees = 0f,
            capturedStrokes = split.capturedInside,
            hiddenSourceStrokeIds = split.affectedOriginalIds,
            outsideReplacementStrokes = split.stationaryOutside
        )
    }

    fun flipSelectionH() {
        _uiState.update { state ->
            val sel = ensureSelectionCaptured(state)
            if (!sel.isActive) return@update state
            val cx = sel.centerX + sel.offsetX
            val flippedPts = sel.points.map { it.copy(x = 2 * cx - it.x) }
            val flippedStrokes = sel.capturedStrokes.map { stroke ->
                SelectionGeometryHelper.withRecomputedBounds(
                    stroke.copy(
                        points = stroke.points.map { it.copy(x = 2 * cx - it.x) },
                        clipPolygon = stroke.clipPolygon?.map { it.copy(x = 2 * cx - it.x) }
                    )
                )
            }
            state.copy(
                activeSelection = sel.copy(
                    points = flippedPts,
                    capturedStrokes = flippedStrokes
                )
            )
        }
    }

    fun flipSelectionV() {
        _uiState.update { state ->
            val sel = ensureSelectionCaptured(state)
            if (!sel.isActive) return@update state
            val cy = sel.centerY + sel.offsetY
            val flippedPts = sel.points.map { it.copy(y = 2 * cy - it.y) }
            val flippedStrokes = sel.capturedStrokes.map { stroke ->
                SelectionGeometryHelper.withRecomputedBounds(
                    stroke.copy(
                        points = stroke.points.map { it.copy(y = 2 * cy - it.y) },
                        clipPolygon = stroke.clipPolygon?.map { it.copy(y = 2 * cy - it.y) }
                    )
                )
            }
            state.copy(
                activeSelection = sel.copy(
                    points = flippedPts,
                    capturedStrokes = flippedStrokes
                )
            )
        }
    }

    fun copySelection() {
        val sel = ensureSelectionCaptured(_uiState.value)
        if (sel.isActive && sel.capturedStrokes.isNotEmpty()) {
            clipboardStrokes = sel.capturedStrokes.map { it.copy(id = UUID.randomUUID().toString()) }
            _uiState.update {
                it.copy(
                    activeSelection = sel,
                    statusMessage = "${clipboardStrokes.size} traços copiados!"
                )
            }
        }
    }

    private fun isUsingLocalLayer(state: EditorUiState, frame: Frame): Boolean {
        return state.activeTargetIsFrameLocalLayer && frame.localLayers.isNotEmpty()
    }

    fun pasteSelection() {
        if (clipboardStrokes.isEmpty()) return
        val stateBefore = _uiState.value
        val frameIdx = resolveActiveTargetFrameIndex(stateBefore)
        val currFrameBefore = stateBefore.project.frames.getOrNull(frameIdx) ?: return
        val useLocal = isUsingLocalLayer(stateBefore, currFrameBefore)
        val targetListBefore = if (useLocal) currFrameBefore.localLayers else currFrameBefore.layers
        if (targetListBefore.isEmpty()) return
        val myId = stateBefore.userAccount.id
        val pasted = clipboardStrokes.map { stroke ->
            SelectionGeometryHelper.withRecomputedBounds(
                stroke.copy(
                    id = UUID.randomUUID().toString(),
                    authorId = myId,
                    points = stroke.points.map { it.copy(x = it.x + 24f, y = it.y + 24f) },
                    clipPolygon = stroke.clipPolygon?.map { it.copy(x = it.x + 24f, y = it.y + 24f) }
                )
            )
        }
        var appliedLayerIdx = 0
        _uiState.update { state ->
            val currFrame = state.project.frames.getOrNull(frameIdx) ?: return@update state
            val updatedFrame = if (useLocal && currFrame.localLayers.isNotEmpty()) {
                val validIdx = state.activeLocalLayerIndex.coerceIn(0, currFrame.localLayers.lastIndex)
                appliedLayerIdx = validIdx
                val currLayer = currFrame.localLayers[validIdx]
                val updatedLayers = currFrame.localLayers.toMutableList()
                updatedLayers[validIdx] = currLayer.copy(strokes = currLayer.strokes + pasted)
                currFrame.copy(localLayers = updatedLayers)
            } else if (currFrame.layers.isNotEmpty()) {
                val validIdx = state.activeLayerIndex.coerceIn(0, currFrame.layers.lastIndex)
                appliedLayerIdx = validIdx
                val currLayer = currFrame.layers[validIdx]
                val updatedLayers = currFrame.layers.toMutableList()
                updatedLayers[validIdx] = currLayer.copy(strokes = currLayer.strokes + pasted)
                currFrame.copy(layers = updatedLayers)
            } else return@update state
            val updatedFrames = state.project.frames.toMutableList()
            updatedFrames[frameIdx] = updatedFrame

            val minX = pasted.flatMap { it.points }.minOfOrNull { it.x } ?: 0f
            val minY = pasted.flatMap { it.points }.minOfOrNull { it.y } ?: 0f
            val maxX = pasted.flatMap { it.points }.maxOfOrNull { it.x } ?: 100f
            val maxY = pasted.flatMap { it.points }.maxOfOrNull { it.y } ?: 100f

            val box = listOf(
                StrokePoint(minX, minY),
                StrokePoint(maxX, minY),
                StrokePoint(maxX, maxY),
                StrokePoint(minX, maxY),
                StrokePoint(minX, minY)
            )
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                activeSelection = SelectionRegion(
                    isActive = true,
                    points = box,
                    minX = minX,
                    minY = minY,
                    maxX = maxX,
                    maxY = maxY,
                    capturedStrokes = pasted,
                    hiddenSourceStrokeIds = emptySet(),
                    outsideReplacementStrokes = emptyList()
                )
            )
        }
        pasted.forEach { s ->
            pushUndoOp(CanvasOp.AddStroke(myId, currFrameBefore.id, appliedLayerIdx, s, isLocalLayer = useLocal))
            if (_uiState.value.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
                multiplayerEngine.sendStroke(frameIdx, appliedLayerIdx, s, isLocalLayer = useLocal)
            }
        }
        updateUndoRedoAvailability()
    }

    fun deleteSelection() {
        val stateBefore = _uiState.value
        val sel = ensureSelectionCaptured(stateBefore)
        if (!sel.isActive) return
        val frameIdx = resolveActiveTargetFrameIndex(stateBefore)
        val currFrame = stateBefore.project.frames.getOrNull(frameIdx) ?: return
        val useLocal = isUsingLocalLayer(stateBefore, currFrame)
        val targetList = if (useLocal) currFrame.localLayers else currFrame.layers
        if (targetList.isEmpty()) {
            clearSelection()
            return
        }
        val validLayerIdx = (if (useLocal) stateBefore.activeLocalLayerIndex else stateBefore.activeLayerIndex)
            .coerceIn(0, targetList.lastIndex)
        val currLayer = targetList[validLayerIdx]
        val removeIds = if (sel.hiddenSourceStrokeIds.isNotEmpty()) {
            sel.hiddenSourceStrokeIds
        } else {
            sel.capturedStrokes.map { it.id }.toSet()
        }
        val removedList = currLayer.strokes.filter { it.id in removeIds }
        if (removedList.isEmpty()) {
            clearSelection()
            return
        }
        val myId = stateBefore.userAccount.id
        val outsideKeep = sel.outsideReplacementStrokes
        if (outsideKeep.isEmpty()) {
            pushUndoOp(CanvasOp.RemoveStrokes(myId, currFrame.id, validLayerIdx, removedList, isLocalLayer = useLocal))
        } else {
            pushUndoOp(CanvasOp.ReplaceStrokes(myId, currFrame.id, validLayerIdx, removedList, outsideKeep, isLocalLayer = useLocal))
        }
        _uiState.update { state ->
            val f = state.project.frames.getOrNull(frameIdx) ?: return@update state
            val updatedFrame = if (useLocal && f.localLayers.isNotEmpty()) {
                val validLocal = validLayerIdx.coerceIn(0, f.localLayers.lastIndex)
                val l = f.localLayers[validLocal]
                val remainingStrokes = l.strokes.filter { it.id !in removeIds } + outsideKeep
                val updatedLayers = f.localLayers.toMutableList()
                updatedLayers[validLocal] = l.copy(strokes = remainingStrokes)
                f.copy(localLayers = updatedLayers)
            } else if (f.layers.isNotEmpty()) {
                val validMain = validLayerIdx.coerceIn(0, f.layers.lastIndex)
                val l = f.layers[validMain]
                val remainingStrokes = l.strokes.filter { it.id !in removeIds } + outsideKeep
                val updatedLayers = f.layers.toMutableList()
                updatedLayers[validMain] = l.copy(strokes = remainingStrokes)
                f.copy(layers = updatedLayers)
            } else return@update state
            val updatedFrames = state.project.frames.toMutableList()
            updatedFrames[frameIdx] = updatedFrame
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                activeSelection = SelectionRegion(isActive = false)
            )
        }
        if (_uiState.value.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
            multiplayerEngine.sendUndoRemoveStrokes(myId, frameIdx, validLayerIdx, removedList.map { it.id }, isLocalLayer = useLocal)
            if (outsideKeep.isNotEmpty()) {
                multiplayerEngine.sendRedoRestoreStrokes(myId, frameIdx, validLayerIdx, outsideKeep, isLocalLayer = useLocal)
            }
        }
        updateUndoRedoAvailability()
    }

    /**
     * One-tap "Apagar Fora": deletes everything OUTSIDE the active lasso polygon
     * while keeping ONLY the content strictly INSIDE the selection.
     */
    fun deleteOutsideSelection() {
        val stateBefore = _uiState.value
        val sel = stateBefore.activeSelection
        if (!sel.isActive || sel.points.size < 3) return
        val frameIdx = resolveActiveTargetFrameIndex(stateBefore)
        val currFrame = stateBefore.project.frames.getOrNull(frameIdx) ?: return
        val useLocal = isUsingLocalLayer(stateBefore, currFrame)
        val targetList = if (useLocal) currFrame.localLayers else currFrame.layers
        if (targetList.isEmpty()) {
            clearSelection()
            return
        }
        val validLayerIdx = (if (useLocal) stateBefore.activeLocalLayerIndex else stateBefore.activeLayerIndex)
            .coerceIn(0, targetList.lastIndex)
        val currLayer = targetList[validLayerIdx]
        val poly = SelectionGeometryHelper.transformSelectionPolygon(sel)
        val projW = stateBefore.project.resolution.width.toFloat()
        val projH = stateBefore.project.resolution.height.toFloat()
        val split = SelectionGeometryHelper.splitStrokesBySelection(
            strokes = currLayer.strokes,
            poly = poly,
            isInverted = true,
            boundsWidth = projW,
            boundsHeight = projH
        )
        val removeIds = split.affectedOriginalIds
        val removedList = currLayer.strokes.filter { it.id in removeIds }
        if (removedList.isEmpty()) {
            clearSelection()
            return
        }
        val myId = stateBefore.userAccount.id
        val insideKeep = split.stationaryOutside
        if (insideKeep.isEmpty()) {
            pushUndoOp(CanvasOp.RemoveStrokes(myId, currFrame.id, validLayerIdx, removedList, isLocalLayer = useLocal))
        } else {
            pushUndoOp(CanvasOp.ReplaceStrokes(myId, currFrame.id, validLayerIdx, removedList, insideKeep, isLocalLayer = useLocal))
        }
        _uiState.update { state ->
            val f = state.project.frames.getOrNull(frameIdx) ?: return@update state
            val updatedFrame = if (useLocal && f.localLayers.isNotEmpty()) {
                val validLocal = validLayerIdx.coerceIn(0, f.localLayers.lastIndex)
                val l = f.localLayers[validLocal]
                val remainingStrokes = l.strokes.filter { it.id !in removeIds } + insideKeep
                val updatedLayers = f.localLayers.toMutableList()
                updatedLayers[validLocal] = l.copy(strokes = remainingStrokes)
                f.copy(localLayers = updatedLayers)
            } else if (f.layers.isNotEmpty()) {
                val validMain = validLayerIdx.coerceIn(0, f.layers.lastIndex)
                val l = f.layers[validMain]
                val remainingStrokes = l.strokes.filter { it.id !in removeIds } + insideKeep
                val updatedLayers = f.layers.toMutableList()
                updatedLayers[validMain] = l.copy(strokes = remainingStrokes)
                f.copy(layers = updatedLayers)
            } else return@update state
            val updatedFrames = state.project.frames.toMutableList()
            updatedFrames[frameIdx] = updatedFrame
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                activeSelection = SelectionRegion(isActive = false),
                statusMessage = "Área externa apagada: apenas o interior foi mantido."
            )
        }
        if (_uiState.value.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
            multiplayerEngine.sendUndoRemoveStrokes(myId, frameIdx, validLayerIdx, removedList.map { it.id }, isLocalLayer = useLocal)
            if (insideKeep.isNotEmpty()) {
                multiplayerEngine.sendRedoRestoreStrokes(myId, frameIdx, validLayerIdx, insideKeep, isLocalLayer = useLocal)
            }
        }
        updateUndoRedoAvailability()
    }

    fun fillSelectionWithCurrentColor() {
        val stateBefore = _uiState.value
        val sel = stateBefore.activeSelection
        if (!sel.isActive || sel.points.size < 3) return
        val frameIdx = resolveActiveTargetFrameIndex(stateBefore)
        val currFrame = stateBefore.project.frames.getOrNull(frameIdx) ?: return
        val useLocal = isUsingLocalLayer(stateBefore, currFrame)
        val targetList = if (useLocal) currFrame.localLayers else currFrame.layers
        if (targetList.isEmpty()) return
        val validLayerIdx = (if (useLocal) stateBefore.activeLocalLayerIndex else stateBefore.activeLayerIndex)
            .coerceIn(0, targetList.lastIndex)
        val myId = stateBefore.userAccount.id
        val transformedPoly = SelectionGeometryHelper.transformSelectionPolygon(sel)
        val projW = stateBefore.project.resolution.width.toFloat()
        val projH = stateBefore.project.resolution.height.toFloat()
        val fillStroke = if (sel.isInverted) {
            SelectionGeometryHelper.withRecomputedBounds(
                DrawingStroke(
                    authorId = myId,
                    tool = ToolType.RECTANGLE,
                    color = stateBefore.currentColor,
                    brushSize = 4f,
                    opacity = stateBefore.brushOpacity,
                    points = listOf(StrokePoint(0f, 0f), StrokePoint(projW, projH)),
                    isFilled = true,
                    clipPolygon = transformedPoly,
                    clipInverted = true,
                    clipBoundsWidth = projW,
                    clipBoundsHeight = projH
                )
            )
        } else {
            SelectionGeometryHelper.withRecomputedBounds(
                DrawingStroke(
                    authorId = myId,
                    tool = ToolType.LASSO,
                    color = stateBefore.currentColor,
                    brushSize = 4f,
                    opacity = stateBefore.brushOpacity,
                    points = transformedPoly,
                    isFilled = true
                )
            )
        }
        pushUndoOp(CanvasOp.AddStroke(myId, currFrame.id, validLayerIdx, fillStroke, isLocalLayer = useLocal))
        _uiState.update { state ->
            val f = state.project.frames.getOrNull(frameIdx) ?: return@update state
            val updatedFrame = if (useLocal && f.localLayers.isNotEmpty()) {
                val validLocal = validLayerIdx.coerceIn(0, f.localLayers.lastIndex)
                val l = f.localLayers[validLocal]
                val updatedLayers = f.localLayers.toMutableList()
                updatedLayers[validLocal] = l.copy(strokes = l.strokes + fillStroke)
                f.copy(localLayers = updatedLayers)
            } else if (f.layers.isNotEmpty()) {
                val validMain = validLayerIdx.coerceIn(0, f.layers.lastIndex)
                val l = f.layers[validMain]
                val updatedLayers = f.layers.toMutableList()
                updatedLayers[validMain] = l.copy(strokes = l.strokes + fillStroke)
                f.copy(layers = updatedLayers)
            } else return@update state
            val updatedFrames = state.project.frames.toMutableList()
            updatedFrames[frameIdx] = updatedFrame
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                activeSelection = SelectionRegion(isActive = false)
            )
        }
        if (_uiState.value.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
            multiplayerEngine.sendStroke(frameIdx, validLayerIdx, fillStroke, isLocalLayer = useLocal)
        }
        updateUndoRedoAvailability()
    }

    fun updateSelectionOffset(dx: Float, dy: Float) {
        _uiState.update { state ->
            val sel = ensureSelectionCaptured(state)
            if (!sel.isActive) return@update state
            state.copy(
                activeSelection = sel.copy(
                    offsetX = sel.offsetX + dx,
                    offsetY = sel.offsetY + dy
                )
            )
        }
    }

    fun rotateSelection(degrees: Float) {
        _uiState.update { state ->
            val sel = ensureSelectionCaptured(state)
            if (!sel.isActive) return@update state
            state.copy(activeSelection = sel.copy(rotationDegrees = (sel.rotationDegrees + degrees) % 360f))
        }
    }

    fun scaleSelection(factor: Float) {
        _uiState.update { state ->
            val sel = ensureSelectionCaptured(state)
            if (!sel.isActive) return@update state
            val newX = (sel.scaleX * factor).coerceIn(0.1f, 10f)
            val newY = (sel.scaleY * factor).coerceIn(0.1f, 10f)
            state.copy(activeSelection = sel.copy(scaleX = newX, scaleY = newY))
        }
    }

    fun updateSelectionSkew(skewX: Float, skewY: Float) {
        _uiState.update { state ->
            val sel = ensureSelectionCaptured(state)
            if (!sel.isActive) return@update state
            state.copy(
                activeSelection = sel.copy(
                    skewX = (sel.skewX + skewX).coerceIn(-2.5f, 2.5f),
                    skewY = (sel.skewY + skewY).coerceIn(-2.5f, 2.5f)
                )
            )
        }
    }

    fun updateSelectionOpacity(opacity: Float) {
        _uiState.update { state ->
            val sel = ensureSelectionCaptured(state)
            if (!sel.isActive) return@update state
            state.copy(activeSelection = sel.copy(opacity = opacity.coerceIn(0.05f, 1.0f)))
        }
    }

    fun bringSelectionForward() = reorderActiveSelectionZ(forward = true)
    fun sendSelectionBackward() = reorderActiveSelectionZ(forward = false)

    private fun reorderActiveSelectionZ(forward: Boolean) {
        val stateBefore = _uiState.value
        val frameIdx = resolveActiveTargetFrameIndex(stateBefore)
        val currFrame = stateBefore.project.frames.getOrNull(frameIdx) ?: return
        // 1. Loose text or balloon Z-order
        val selLt = stateBefore.animSelectedLooseTextId
        if (selLt != null) {
            val idx = currFrame.looseTexts.indexOfFirst { it.id == selLt }
            if (idx >= 0) {
                val dst = if (forward) (idx + 1).coerceAtMost(currFrame.looseTexts.lastIndex) else (idx - 1).coerceAtLeast(0)
                if (dst != idx) {
                    pushUndoOp(CanvasOp.FrameSnapshot(currFrame.id, currFrame))
                    val nextList = currFrame.looseTexts.toMutableList().apply { add(dst, removeAt(idx)) }
                    _uiState.update { s ->
                        val frames = s.project.frames.toMutableList()
                        frames[frameIdx] = currFrame.copy(looseTexts = nextList)
                        s.copy(project = s.project.copy(frames = frames, updatedAt = System.currentTimeMillis()), canUndo = true)
                    }
                    syncCurrentFrameIfCoop()
                }
            }
            return
        }
        val selB = stateBefore.animSelectedBalloonId
        if (selB != null) {
            val idx = currFrame.balloons.indexOfFirst { it.id == selB }
            if (idx >= 0) {
                val dst = if (forward) (idx + 1).coerceAtMost(currFrame.balloons.lastIndex) else (idx - 1).coerceAtLeast(0)
                if (dst != idx) {
                    pushUndoOp(CanvasOp.FrameSnapshot(currFrame.id, currFrame))
                    val nextList = currFrame.balloons.toMutableList().apply { add(dst, removeAt(idx)) }
                    _uiState.update { s ->
                        val frames = s.project.frames.toMutableList()
                        frames[frameIdx] = currFrame.copy(balloons = nextList)
                        s.copy(project = s.project.copy(frames = frames, updatedAt = System.currentTimeMillis()), canUndo = true)
                    }
                    syncCurrentFrameIfCoop()
                }
            }
            return
        }
        // 2. Active symbol instance Z-order
        val selSym = stateBefore.selectedSymbolInstanceId
        if (selSym != null) {
            val syms = stateBefore.project.symbolInstances
            val idx = syms.indexOfFirst { it.id == selSym }
            if (idx >= 0) {
                val dst = if (forward) (idx + 1).coerceAtMost(syms.lastIndex) else (idx - 1).coerceAtLeast(0)
                if (dst != idx) {
                    val nextSyms = syms.toMutableList().apply { add(dst, removeAt(idx)) }
                    _uiState.update { s ->
                        s.copy(project = s.project.copy(symbolInstances = nextSyms, updatedAt = System.currentTimeMillis()))
                    }
                }
            }
            return
        }
        // 3. Selected strokes on active layer
        val sel = ensureSelectionCaptured(stateBefore)
        if (!sel.isActive) return
        val ids = sel.hiddenSourceStrokeIds.ifEmpty { sel.capturedStrokes.map { it.id }.toSet() }
        if (ids.isEmpty()) return
        val useLocal = isUsingLocalLayer(stateBefore, currFrame)
        val targetList = if (useLocal) currFrame.localLayers else currFrame.layers
        if (targetList.isEmpty()) return
        val validLayerIdx = (if (useLocal) stateBefore.activeLocalLayerIndex else stateBefore.activeLayerIndex).coerceIn(0, targetList.lastIndex)
        val currLayer = targetList[validLayerIdx]
        val list = currLayer.strokes.toMutableList()
        if (forward) {
            for (i in (list.size - 2) downTo 0) {
                if (list[i].id in ids && list[i + 1].id !in ids) {
                    val tmp = list[i]
                    list[i] = list[i + 1]
                    list[i + 1] = tmp
                }
            }
        } else {
            for (i in 1 until list.size) {
                if (list[i].id in ids && list[i - 1].id !in ids) {
                    val tmp = list[i]
                    list[i] = list[i - 1]
                    list[i - 1] = tmp
                }
            }
        }
        pushUndoOp(CanvasOp.ReplaceStrokes(stateBefore.userAccount.id, currFrame.id, validLayerIdx, currLayer.strokes, list, isLocalLayer = useLocal))
        _uiState.update { s ->
            val f = s.project.frames.getOrNull(frameIdx) ?: return@update s
            val updatedFrame = if (useLocal && f.localLayers.isNotEmpty()) {
                val up = f.localLayers.toMutableList()
                up[validLayerIdx] = up[validLayerIdx].copy(strokes = list)
                f.copy(localLayers = up)
            } else if (f.layers.isNotEmpty()) {
                val up = f.layers.toMutableList()
                up[validLayerIdx] = up[validLayerIdx].copy(strokes = list)
                f.copy(layers = up)
            } else return@update s
            val frames = s.project.frames.toMutableList()
            frames[frameIdx] = updatedFrame
            s.copy(project = s.project.copy(frames = frames, updatedAt = System.currentTimeMillis()), activeSelection = sel)
        }
        updateUndoRedoAvailability()
    }

    fun selectAnimationElementAt(worldX: Float, worldY: Float) {
        val state = _uiState.value
        val frameIdx = resolveActiveTargetFrameIndex(state)
        val currFrame = state.project.frames.getOrNull(frameIdx) ?: return
        // 1. Check loose texts & speech balloons
        val hitLoose = currFrame.looseTexts.asReversed().firstOrNull {
            MangaBalloonEngine.hitTestLooseTextHandle(it, worldX, worldY, 36f) != com.example.engine.BalloonHitTarget.NONE
        }
        if (hitLoose != null) {
            _uiState.update {
                it.copy(
                    animSelectedLooseTextId = hitLoose.id,
                    animSelectedBalloonId = null,
                    selectedSymbolInstanceId = null,
                    activeSelection = SelectionRegion(isActive = false)
                )
            }
            return
        }
        val hitBalloon = currFrame.balloons.asReversed().firstOrNull {
            MangaBalloonEngine.hitTestBalloonHandle(it, worldX, worldY, 36f) != com.example.engine.BalloonHitTarget.NONE
        }
        if (hitBalloon != null) {
            _uiState.update {
                it.copy(
                    animSelectedBalloonId = hitBalloon.id,
                    animSelectedLooseTextId = null,
                    selectedSymbolInstanceId = null,
                    activeSelection = SelectionRegion(isActive = false)
                )
            }
            return
        }
        // 2. Check visible active Symbol instances
        val tickFloat = state.currentTimelineTick.toFloat()
        val hitSym = state.project.symbolInstances.asReversed().firstOrNull { inst ->
            if (!inst.isVisible || state.currentTimelineTick < inst.startTick ||
                state.currentTimelineTick >= inst.startTick + inst.durationTicks.coerceAtLeast(1)
            ) return@firstOrNull false
            val b = KodanimaGraphicsEngine.computeSymbolInstanceWorldBounds(state.project, inst, tickFloat).bounds
            worldX in (b.left - 18f)..(b.right + 18f) && worldY in (b.top - 18f)..(b.bottom + 18f)
        }
        if (hitSym != null) {
            _uiState.update {
                it.copy(
                    selectedSymbolInstanceId = hitSym.id,
                    animSelectedBalloonId = null,
                    animSelectedLooseTextId = null,
                    activeSelection = SelectionRegion(isActive = false)
                )
            }
            return
        }
        // 3. Check strokes / bucket & gradient fills on active layer
        val useLocal = isUsingLocalLayer(state, currFrame)
        val targetList = if (useLocal) currFrame.localLayers else currFrame.layers
        val validLayerIdx = if (targetList.isNotEmpty()) {
            (if (useLocal) state.activeLocalLayerIndex else state.activeLayerIndex).coerceIn(0, targetList.lastIndex)
        } else 0
        val layer = targetList.getOrNull(validLayerIdx)
        val hitStroke = layer?.strokes?.asReversed()?.firstOrNull { isPointHittingStroke(it, worldX, worldY) }
        if (hitStroke != null) {
            val sb = SelectionGeometryHelper.withRecomputedBounds(hitStroke)
            val minX = if (sb.minX < Float.MAX_VALUE) sb.minX - 6f else worldX - 32f
            val minY = if (sb.minY < Float.MAX_VALUE) sb.minY - 6f else worldY - 32f
            val maxX = if (sb.maxX > -Float.MAX_VALUE) sb.maxX + 6f else worldX + 32f
            val maxY = if (sb.maxY > -Float.MAX_VALUE) sb.maxY + 6f else worldY + 32f
            val rectPoly = listOf(
                StrokePoint(minX, minY),
                StrokePoint(maxX, minY),
                StrokePoint(maxX, maxY),
                StrokePoint(minX, maxY)
            )
            _uiState.update {
                it.copy(
                    selectedSymbolInstanceId = null,
                    animSelectedBalloonId = null,
                    animSelectedLooseTextId = null,
                    activeSelection = SelectionRegion(
                        isActive = true,
                        points = rectPoly,
                        minX = minX,
                        minY = minY,
                        maxX = maxX,
                        maxY = maxY,
                        capturedStrokes = listOf(hitStroke),
                        hiddenSourceStrokeIds = setOf(hitStroke.id),
                        outsideReplacementStrokes = emptyList(),
                        isInverted = false
                    )
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    selectedSymbolInstanceId = null,
                    animSelectedBalloonId = null,
                    animSelectedLooseTextId = null,
                    activeSelection = SelectionRegion(isActive = false)
                )
            }
        }
    }

    fun updateSelectedGradientTransform(
        offsetX: Float,
        offsetY: Float,
        angleDeg: Float,
        scale: Float
    ) {
        val safeScale = scale.coerceIn(0.15f, 6.0f)
        _uiState.update { state ->
            val sel = state.activeSelection
            if (!sel.isActive) return@update state
            val hasGrad = sel.capturedStrokes.any { it.tool == ToolType.BUCKET && it.bucketFillModeName == "GRADIENT" }
            if (!hasGrad) return@update state
            val nextCaptured = sel.capturedStrokes.map { st ->
                if (st.tool == ToolType.BUCKET && st.bucketFillModeName == "GRADIENT") {
                    st.copy(
                        bucketGradientOffsetX = offsetX,
                        bucketGradientOffsetY = offsetY,
                        bucketGradientAngleDeg = angleDeg,
                        bucketGradientScale = safeScale
                    )
                } else st
            }
            state.copy(activeSelection = sel.copy(capturedStrokes = nextCaptured))
        }
    }

    fun resetSelectionTransform() {
        _uiState.update { state ->
            val sel = state.activeSelection
            if (!sel.isActive) return@update state
            state.copy(
                activeSelection = sel.copy(
                    offsetX = 0f,
                    offsetY = 0f,
                    scaleX = 1f,
                    scaleY = 1f,
                    rotationDegrees = 0f,
                    skewX = 0f,
                    skewY = 0f,
                    opacity = 1.0f
                )
            )
        }
    }

    fun applySelectionTransform() {
        val stateBefore = _uiState.value
        val sel = stateBefore.activeSelection
        if (!sel.isActive) return
        val hasGradientEdits = sel.capturedStrokes.any { it.tool == ToolType.BUCKET && it.bucketFillModeName == "GRADIENT" }
        if (sel.offsetX != 0f || sel.offsetY != 0f || sel.scaleX != 1f || sel.scaleY != 1f ||
            sel.rotationDegrees != 0f || sel.skewX != 0f || sel.skewY != 0f ||
            abs(sel.opacity - 1.0f) > 0.005f || hasGradientEdits
        ) {
            val frameIdx = resolveActiveTargetFrameIndex(stateBefore)
            val currFrame = stateBefore.project.frames.getOrNull(frameIdx) ?: return
            val useLocal = isUsingLocalLayer(stateBefore, currFrame)
            val targetList = if (useLocal) currFrame.localLayers else currFrame.layers
            if (targetList.isEmpty()) return
            val validLayerIdx = (if (useLocal) stateBefore.activeLocalLayerIndex else stateBefore.activeLayerIndex)
                .coerceIn(0, targetList.lastIndex)
            val currLayer = targetList[validLayerIdx]
            val targetOldIds = if (sel.hiddenSourceStrokeIds.isNotEmpty()) {
                sel.hiddenSourceStrokeIds
            } else {
                sel.capturedStrokes.map { it.id }.toSet()
            }
            val oldStrokes = currLayer.strokes.filter { it.id in targetOldIds }
            val myId = stateBefore.userAccount.id
            val transformed = sel.capturedStrokes.map { stroke ->
                SelectionGeometryHelper.transformStrokeWithSelection(stroke, sel, myId)
            }
            val replacementStrokes = sel.outsideReplacementStrokes + transformed

            if (oldStrokes.isNotEmpty() || replacementStrokes.isNotEmpty()) {
                pushUndoOp(CanvasOp.ReplaceStrokes(myId, currFrame.id, validLayerIdx, oldStrokes, replacementStrokes, isLocalLayer = useLocal))
            }

            _uiState.update { state ->
                val f = state.project.frames.getOrNull(frameIdx) ?: return@update state
                val updatedFrame = if (useLocal && f.localLayers.isNotEmpty()) {
                    val validLocal = validLayerIdx.coerceIn(0, f.localLayers.lastIndex)
                    val l = f.localLayers[validLocal]
                    val otherStrokes = l.strokes.filter { it.id !in targetOldIds }
                    val updatedLayers = f.localLayers.toMutableList()
                    updatedLayers[validLocal] = l.copy(strokes = otherStrokes + replacementStrokes)
                    f.copy(localLayers = updatedLayers)
                } else if (f.layers.isNotEmpty()) {
                    val validMain = validLayerIdx.coerceIn(0, f.layers.lastIndex)
                    val l = f.layers[validMain]
                    val otherStrokes = l.strokes.filter { it.id !in targetOldIds }
                    val updatedLayers = f.layers.toMutableList()
                    updatedLayers[validMain] = l.copy(strokes = otherStrokes + replacementStrokes)
                    f.copy(layers = updatedLayers)
                } else return@update state
                val updatedFrames = state.project.frames.toMutableList()
                updatedFrames[frameIdx] = updatedFrame
                val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
                multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                state.copy(
                    project = updatedProj,
                    activeSelection = SelectionRegion(isActive = false)
                )
            }
            if (_uiState.value.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
                if (oldStrokes.isNotEmpty()) {
                    multiplayerEngine.sendUndoRemoveStrokes(myId, frameIdx, validLayerIdx, oldStrokes.map { it.id }, isLocalLayer = useLocal)
                }
                if (replacementStrokes.isNotEmpty()) {
                    multiplayerEngine.sendRedoRestoreStrokes(myId, frameIdx, validLayerIdx, replacementStrokes, isLocalLayer = useLocal)
                }
            }
            updateUndoRedoAvailability()
        } else {
            clearSelection()
        }
    }

    fun clearSelection() {
        _uiState.update {
            it.copy(activeSelection = SelectionRegion(isActive = false))
        }
    }

    fun expandOrShrinkActiveSelection(deltaPx: Float) {
        val state = _uiState.value
        val sel = state.activeSelection
        if (!sel.isActive || sel.points.size < 3) return
        val flat = FloatArray(sel.points.size * 2)
        sel.points.forEachIndexed { i, p ->
            flat[i * 2] = p.x
            flat[i * 2 + 1] = p.y
        }
        val outFlat = com.example.engine.NativeRustBridge.expandShrinkSelectionPolygon(flat, deltaPx)
        val newPts = ArrayList<StrokePoint>(outFlat.size / 2)
        var i = 0
        while (i + 1 < outFlat.size) {
            newPts.add(StrokePoint(outFlat[i], outFlat[i + 1]))
            i += 2
        }
        if (newPts.size < 3) return
        val minX = newPts.minOf { it.x }
        val minY = newPts.minOf { it.y }
        val maxX = newPts.maxOf { it.x }
        val maxY = newPts.maxOf { it.y }
        _uiState.update {
            it.copy(
                activeSelection = sel.copy(
                    points = newPts,
                    minX = minX,
                    minY = minY,
                    maxX = maxX,
                    maxY = maxY
                ),
                statusMessage = if (deltaPx >= 0f) "Seleção expandida (+${deltaPx.toInt()}px)" else "Seleção reduzida (${deltaPx.toInt()}px)"
            )
        }
    }

    fun pasteSelectionInPlace() {
        if (clipboardStrokes.isEmpty()) return
        val stateBefore = _uiState.value
        val frameIdx = resolveActiveTargetFrameIndex(stateBefore)
        val currFrameBefore = stateBefore.project.frames.getOrNull(frameIdx) ?: return
        val useLocal = isUsingLocalLayer(stateBefore, currFrameBefore)
        val targetListBefore = if (useLocal) currFrameBefore.localLayers else currFrameBefore.layers
        if (targetListBefore.isEmpty()) return
        val myId = stateBefore.userAccount.id
        val pasted = clipboardStrokes.map { stroke ->
            SelectionGeometryHelper.withRecomputedBounds(
                stroke.copy(id = UUID.randomUUID().toString(), authorId = myId)
            )
        }
        var appliedLayerIdx = 0
        _uiState.update { state ->
            val currFrame = state.project.frames.getOrNull(frameIdx) ?: return@update state
            val updatedFrame = if (useLocal && currFrame.localLayers.isNotEmpty()) {
                val validIdx = state.activeLocalLayerIndex.coerceIn(0, currFrame.localLayers.lastIndex)
                appliedLayerIdx = validIdx
                val updatedLayers = currFrame.localLayers.toMutableList()
                updatedLayers[validIdx] = updatedLayers[validIdx].copy(strokes = updatedLayers[validIdx].strokes + pasted)
                currFrame.copy(localLayers = updatedLayers)
            } else if (currFrame.layers.isNotEmpty()) {
                val validIdx = state.activeLayerIndex.coerceIn(0, currFrame.layers.lastIndex)
                appliedLayerIdx = validIdx
                val updatedLayers = currFrame.layers.toMutableList()
                updatedLayers[validIdx] = updatedLayers[validIdx].copy(strokes = updatedLayers[validIdx].strokes + pasted)
                currFrame.copy(layers = updatedLayers)
            } else return@update state
            val updatedFrames = state.project.frames.toMutableList()
            updatedFrames[frameIdx] = updatedFrame
            val minX = pasted.flatMap { it.points }.minOfOrNull { it.x } ?: 0f
            val minY = pasted.flatMap { it.points }.minOfOrNull { it.y } ?: 0f
            val maxX = pasted.flatMap { it.points }.maxOfOrNull { it.x } ?: 100f
            val maxY = pasted.flatMap { it.points }.maxOfOrNull { it.y } ?: 100f
            val box = listOf(
                StrokePoint(minX, minY), StrokePoint(maxX, minY),
                StrokePoint(maxX, maxY), StrokePoint(minX, maxY), StrokePoint(minX, minY)
            )
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                activeSelection = SelectionRegion(
                    isActive = true, points = box,
                    minX = minX, minY = minY, maxX = maxX, maxY = maxY,
                    capturedStrokes = pasted, hiddenSourceStrokeIds = emptySet(),
                    outsideReplacementStrokes = emptyList()
                ),
                statusMessage = "Colado no lugar (${pasted.size} traço(s))"
            )
        }
        pasted.forEach { s ->
            pushUndoOp(CanvasOp.AddStroke(myId, currFrameBefore.id, appliedLayerIdx, s, isLocalLayer = useLocal))
        }
        updateUndoRedoAvailability()
    }

    fun promoteSelectionToNewLayer() {
        val stateBefore = _uiState.value
        val sel = ensureSelectionCaptured(stateBefore)
        if (!sel.isActive || sel.capturedStrokes.isEmpty()) return
        pushCurrentFrameToUndo()
        val frameIdx = resolveActiveTargetFrameIndex(stateBefore)
        val myId = stateBefore.userAccount.id
        val promoted = sel.capturedStrokes.map { s ->
            SelectionGeometryHelper.withRecomputedBounds(
                s.copy(id = UUID.randomUUID().toString(), authorId = myId)
            )
        }
        _uiState.update { state ->
            val currFrame = state.project.frames.getOrNull(frameIdx) ?: return@update state
            val newLayerName = "Seleção ${currFrame.layers.size + 1}"
            val newLayer = Layer(name = newLayerName, strokes = promoted)
            val updatedLayers = currFrame.layers.toMutableList()
            val insertAt = (state.activeLayerIndex + 1).coerceIn(0, updatedLayers.size)
            updatedLayers.add(insertAt, newLayer)
            val updatedFrames = state.project.frames.toMutableList()
            updatedFrames[frameIdx] = currFrame.copy(layers = updatedLayers)
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            state.copy(
                project = updatedProj,
                activeLayerIndex = insertAt,
                activeSelection = SelectionRegion(isActive = false),
                statusMessage = "Camada criada da seleção: $newLayerName"
            )
        }
        updateUndoRedoAvailability()
    }

    fun fillActiveSelection() {
        val sel = _uiState.value.activeSelection
        if (!sel.isActive) return
        performBucketFill(sel.centerX + sel.offsetX, sel.centerY + sel.offsetY)
    }

    fun nextFrame() {
        val nextIdx = (_uiState.value.currentFrameIndex + 1) % _uiState.value.project.frames.size
        goToFrame(nextIdx)
    }

    fun prevFrame() {
        val total = _uiState.value.project.frames.size
        val prevIdx = if (_uiState.value.currentFrameIndex - 1 < 0) total - 1 else _uiState.value.currentFrameIndex - 1
        goToFrame(prevIdx)
    }

    fun addFrame() {
        pushCurrentFrameToUndo()
        var insertedIdx = 0
        _uiState.update { state ->
            saveCurrentFrameTargetPreference(state)
            val templateLayers = state.project.frames.firstOrNull()?.layers ?: listOf(Layer(name = "Camada 1"))
            val hasDecoupledTiming = state.project.frames.any { f ->
                f.layers.any { it.celHoldTicks != null || it.celStartTick != null }
            }
            val newFrameLayers = templateLayers.mapIndexed { idx, layer ->
                layer.copy(
                    id = UUID.randomUUID().toString(),
                    strokes = emptyList(),
                    celHoldTicks = if (hasDecoupledTiming) (if (idx == state.activeLayerIndex) 1 else 0) else null,
                    celStartTick = null
                )
            }
            val newFrame = Frame(layers = newFrameLayers)
            val insertAt = state.currentFrameIndex + 1
            insertedIdx = insertAt
            val updatedFrames = state.project.frames.toMutableList()
            updatedFrames.add(insertAt, newFrame)
            val updatedProject = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            val nextTick = TimelineTrackEngine.computeCelStartTick(updatedProject, state.activeLayerIndex, insertAt)
            multiplayerEngine.updateHostedProjectSnapshot(updatedProject)
            syncActiveSymbolSnapshot(
                state.copy(
                    project = updatedProject,
                    currentFrameIndex = insertAt,
                    currentTimelineTick = nextTick,
                    activeLocalLayerIndex = 0,
                    activeTargetIsFrameLocalLayer = false
                )
            )
        }
        updateUndoRedoAvailability()
        if (_uiState.value.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
            multiplayerEngine.sendAddFrame(insertedIdx)
        }
    }

    fun duplicateCurrentFrame() {
        _uiState.update { state ->
            saveCurrentFrameTargetPreference(state)
            val curr = state.project.frames.getOrNull(state.currentFrameIndex) ?: return@update state
            val duplicatedLayers = curr.layers.map { layer ->
                layer.copy(
                    id = java.util.UUID.randomUUID().toString(),
                    strokes = layer.strokes.map { it.copy(id = java.util.UUID.randomUUID().toString()) },
                    celStartTick = null
                )
            }
            val duplicatedLocalLayers = curr.localLayers.map { layer ->
                layer.copy(
                    id = java.util.UUID.randomUUID().toString(),
                    strokes = layer.strokes.map { it.copy(id = java.util.UUID.randomUUID().toString()) }
                )
            }
            val duplicatedFrame = Frame(
                id = java.util.UUID.randomUUID().toString(),
                layers = duplicatedLayers,
                holdFrames = curr.holdFrames,
                localLayers = duplicatedLocalLayers
            )
            if (duplicatedLocalLayers.isNotEmpty() && state.activeTargetIsFrameLocalLayer) {
                perFrameLocalTarget[duplicatedFrame.id] = true to state.activeLocalLayerIndex.coerceIn(0, duplicatedLocalLayers.lastIndex)
            }
            val insertAt = state.currentFrameIndex + 1
            val updatedFrames = state.project.frames.toMutableList()
            updatedFrames.add(insertAt, duplicatedFrame)
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            val nextTick = TimelineTrackEngine.computeCelStartTick(updatedProj, state.activeLayerIndex, insertAt)
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                currentFrameIndex = insertAt,
                currentTimelineTick = nextTick
            )
        }
        updateUndoRedoAvailability()
    }

    fun deleteCurrentFrame() {
        if (_uiState.value.project.frames.size <= 1) return
        val removedFrameId = _uiState.value.project.frames.getOrNull(_uiState.value.currentFrameIndex)?.id
        if (removedFrameId != null) {
            perFrameUndoOps.remove(removedFrameId)
            perFrameRedoOps.remove(removedFrameId)
            perFrameLocalTarget.remove(removedFrameId)
        }
        _uiState.update { state ->
            val updatedFrames = state.project.frames.toMutableList()
            updatedFrames.removeAt(state.currentFrameIndex)
            val newIndex = min(state.currentFrameIndex, updatedFrames.size - 1)
            val targetFrame = updatedFrames.getOrNull(newIndex)
            val (nextIsLocal, nextLocalIdx) = resolveTargetStateForFrame(
                targetFrame = targetFrame,
                fallbackActiveLocalIdx = state.activeLocalLayerIndex,
                fallbackIsLocal = state.activeTargetIsFrameLocalLayer
            )
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            val nextTick = TimelineTrackEngine.computeCelStartTick(updatedProj, state.activeLayerIndex, newIndex)
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                currentFrameIndex = newIndex,
                currentTimelineTick = nextTick,
                activeLocalLayerIndex = nextLocalIdx,
                activeTargetIsFrameLocalLayer = nextIsLocal
            )
        }
        updateUndoRedoAvailability()
    }

    fun clearCurrentFrame() {
        val stateBefore = _uiState.value
        val clearedIdx = stateBefore.currentFrameIndex
        val currFrameBefore = stateBefore.project.frames.getOrNull(clearedIdx) ?: return
        val myId = stateBefore.userAccount.id
        pushUndoOp(
            CanvasOp.ClearFrame(
                authorId = myId,
                frameId = currFrameBefore.id,
                previousLayers = currFrameBefore.layers,
                previousLocalLayers = currFrameBefore.localLayers
            )
        )
        _uiState.update { state ->
            val currFrame = state.project.frames.getOrNull(state.currentFrameIndex) ?: return@update state
            val clearedLayers = currFrame.layers.map { it.copy(strokes = emptyList()) }
            val clearedLocalLayers = currFrame.localLayers.map { it.copy(strokes = emptyList()) }
            val updatedFrames = state.project.frames.toMutableList()
            updatedFrames[state.currentFrameIndex] = currFrame.copy(
                layers = clearedLayers,
                localLayers = clearedLocalLayers
            )
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(project = updatedProj)
        }
        updateUndoRedoAvailability()
        if (_uiState.value.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
            multiplayerEngine.sendClearFrame(clearedIdx)
        }
    }

    fun addStrokeToCurrentLayer(stroke: DrawingStroke) {
        val initial = _uiState.value
        val initFrameIdx = resolveActiveTargetFrameIndex(initial)
        val initFrame = initial.project.frames.getOrNull(initFrameIdx) ?: return
        val useLocalInit = isUsingLocalLayer(initial, initFrame)
        if (!useLocalInit && TimelineTrackEngine.resolveCelAtTick(initial.project, initial.activeLayerIndex, initial.currentTimelineTick) == null) {
            activateOrAddCelOnLayerAtTick(initial.activeLayerIndex, initial.currentTimelineTick)
        }
        val stateBefore = _uiState.value
        val frameIndex = resolveActiveTargetFrameIndex(stateBefore)
        val currFrame = stateBefore.project.frames.getOrNull(frameIndex) ?: return
        val useLocal = isUsingLocalLayer(stateBefore, currFrame)
        val targetList = if (useLocal) currFrame.localLayers else currFrame.layers
        if (targetList.isEmpty()) return
        val validLayerIndex = (if (useLocal) stateBefore.activeLocalLayerIndex else stateBefore.activeLayerIndex)
            .coerceIn(0, targetList.lastIndex)
        addStrokeToSpecificLayer(stroke, frameIndex, validLayerIndex, useLocal)
    }

    fun getActiveLayerStrokesForPro(): List<DrawingStroke> {
        val state = _uiState.value
        val frameIdx = resolveActiveTargetFrameIndex(state)
        val frame = state.project.frames.getOrNull(frameIdx) ?: return emptyList()
        val useLocal = isUsingLocalLayer(state, frame)
        val list = if (useLocal) frame.localLayers else frame.layers
        if (list.isEmpty()) return emptyList()
        val validIdx = (if (useLocal) state.activeLocalLayerIndex else state.activeLayerIndex)
            .coerceIn(0, list.lastIndex)
        return list[validIdx].strokes
    }

    fun replaceActiveLayerStrokesForPro(newStrokes: List<DrawingStroke>) {
        val stateBefore = _uiState.value
        val frameIndex = resolveActiveTargetFrameIndex(stateBefore)
        val currFrame = stateBefore.project.frames.getOrNull(frameIndex) ?: return
        val useLocal = isUsingLocalLayer(stateBefore, currFrame)
        val targetList = if (useLocal) currFrame.localLayers else currFrame.layers
        if (targetList.isEmpty()) return
        val validLayerIndex = (if (useLocal) stateBefore.activeLocalLayerIndex else stateBefore.activeLayerIndex)
            .coerceIn(0, targetList.lastIndex)
        val targetLayer = targetList[validLayerIndex]
        if (targetLayer.isLocked) return

        val oldStrokes = targetLayer.strokes
        val stampedNew = newStrokes.map { SelectionGeometryHelper.withRecomputedBounds(it) }
        val myId = stateBefore.userAccount.id
        pushUndoOp(
            CanvasOp.ReplaceStrokes(
                authorId = myId,
                frameId = currFrame.id,
                layerIndex = validLayerIndex,
                oldStrokes = oldStrokes,
                newStrokes = stampedNew,
                isLocalLayer = useLocal
            )
        )

        _uiState.update { state ->
            val f = state.project.frames.getOrNull(frameIndex) ?: return@update state
            val updatedFrame = if (useLocal && f.localLayers.isNotEmpty()) {
                val safeIdx = validLayerIndex.coerceIn(0, f.localLayers.lastIndex)
                val updatedLayers = f.localLayers.toMutableList()
                updatedLayers[safeIdx] = f.localLayers[safeIdx].copy(strokes = stampedNew)
                f.copy(localLayers = updatedLayers)
            } else {
                val safeIdx = validLayerIndex.coerceIn(0, f.layers.lastIndex)
                val updatedLayers = f.layers.toMutableList()
                updatedLayers[safeIdx] = f.layers[safeIdx].copy(strokes = stampedNew)
                f.copy(layers = updatedLayers)
            }
            val updatedFrames = state.project.frames.toMutableList()
            updatedFrames[frameIndex] = updatedFrame
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            syncActiveSymbolSnapshot(state.copy(project = updatedProj))
        }
        updateUndoRedoAvailability()
    }

    fun addMultipleStrokesToCurrentLayer(strokes: List<DrawingStroke>) {
        if (strokes.isEmpty()) return
        strokes.forEach { addStrokeToCurrentLayer(it) }
    }

    fun renderFrameForProExport(frameIndex: Int, maxDim: Int = 1024): Bitmap? {
        val state = _uiState.value
        val proj = canonicalProject(state)
        val frame = proj.frames.getOrNull(frameIndex) ?: return null
        val baseW = proj.resolution.width.coerceAtLeast(16)
        val baseH = proj.resolution.height.coerceAtLeast(16)
        val scale = minOf(1f, maxDim.toFloat() / maxOf(baseW, baseH).toFloat())
        val outW = (baseW * scale).toInt().coerceAtLeast(16)
        val outH = (baseH * scale).toInt().coerceAtLeast(16)
        return runCatching {
            renderExportFrameBitmap(
                proj = proj,
                frame = frame,
                frameIndex = frameIndex,
                outW = outW,
                outH = outH,
                cropToCamera = state.exportCameraCropOnly,
                tickFloat = frameIndex.toFloat()
            )
        }.getOrNull()
    }

    private fun addStrokeToSpecificLayer(
        stroke: DrawingStroke,
        frameIndex: Int,
        layerIndex: Int,
        isLocalLayer: Boolean
    ) {
        val stateBefore = _uiState.value
        val currFrame = stateBefore.project.frames.getOrNull(frameIndex) ?: return
        val useLocal = isLocalLayer && currFrame.localLayers.isNotEmpty()
        val targetList = if (useLocal) currFrame.localLayers else currFrame.layers
        if (targetList.isEmpty()) return
        val validLayerIndex = layerIndex.coerceIn(0, targetList.lastIndex)
        val targetLayer = targetList[validLayerIndex]
        val isUnallocatedBlankCel = !targetLayer.isVisible &&
            targetLayer.opacity <= 0f &&
            targetLayer.celHoldTicks == 0 &&
            targetLayer.strokes.isEmpty() &&
            targetLayer.imageAttachment == null &&
            targetLayer.referenceImageUri == null &&
            !targetLayer.isBucketLayer
        if (targetLayer.isLocked) {
            return
        }

        val myId = stateBefore.userAccount.id
        val activeSel = stateBefore.activeSelection
        val selectionClipPoly = if (activeSel.isActive && activeSel.points.size >= 3 && stroke.tool != ToolType.LASSO) {
            SelectionGeometryHelper.transformSelectionPolygon(activeSel)
        } else null
        val appliedClipPoly = stroke.clipPolygon ?: selectionClipPoly
        val appliedClipInverted = if (stroke.clipPolygon != null) stroke.clipInverted else (selectionClipPoly != null && activeSel.isInverted)
        val projW = stateBefore.project.resolution.width.toFloat()
        val projH = stateBefore.project.resolution.height.toFloat()
        val stampedStroke = SelectionGeometryHelper.withRecomputedBounds(
            stroke.copy(
                authorId = stroke.authorId.ifBlank { myId },
                clipPolygon = appliedClipPoly,
                clipInverted = appliedClipInverted,
                clipBoundsWidth = if (stroke.clipBoundsWidth > 0f) stroke.clipBoundsWidth else projW,
                clipBoundsHeight = if (stroke.clipBoundsHeight > 0f) stroke.clipBoundsHeight else projH
            )
        )
        val optimizedStroke = stampedStroke

        // If the user is drawing/erasing with an active selection whose transform was modified,
        // settle those pending captured strokes into the layer first so chronological order & Undo remain exact.
        val hasPendingSelTransform = activeSel.isActive &&
            stroke.tool != ToolType.LASSO &&
            (activeSel.offsetX != 0f || activeSel.offsetY != 0f || activeSel.scaleX != 1f || activeSel.scaleY != 1f || activeSel.rotationDegrees != 0f) &&
            (activeSel.capturedStrokes.isNotEmpty() || activeSel.hiddenSourceStrokeIds.isNotEmpty())
        val targetOldIds = if (hasPendingSelTransform) {
            if (activeSel.hiddenSourceStrokeIds.isNotEmpty()) activeSel.hiddenSourceStrokeIds
            else activeSel.capturedStrokes.map { it.id }.toSet()
        } else emptySet()
        val oldSelStrokes = if (hasPendingSelTransform) {
            targetLayer.strokes.filter { it.id in targetOldIds }
        } else emptyList()
        val settledReplacementStrokes = if (hasPendingSelTransform) {
            activeSel.outsideReplacementStrokes + activeSel.capturedStrokes.map {
                SelectionGeometryHelper.transformStrokeWithSelection(it, activeSel, myId)
            }
        } else emptyList()

        if (hasPendingSelTransform && (oldSelStrokes.isNotEmpty() || settledReplacementStrokes.isNotEmpty())) {
            pushUndoOp(CanvasOp.ReplaceStrokes(myId, currFrame.id, validLayerIndex, oldSelStrokes, settledReplacementStrokes, isLocalLayer = useLocal))
        }
        pushUndoOp(CanvasOp.AddStroke(myId, currFrame.id, validLayerIndex, optimizedStroke, isLocalLayer = useLocal))

        _uiState.update { state ->
            val f = state.project.frames[frameIndex]
            val updatedFrame = if (useLocal && f.localLayers.isNotEmpty()) {
                val safeIdx = validLayerIndex.coerceIn(0, f.localLayers.lastIndex)
                val l = f.localLayers[safeIdx]
                val baseStrokes = if (hasPendingSelTransform) {
                    l.strokes.filter { it.id !in targetOldIds } + settledReplacementStrokes
                } else l.strokes
                val updatedLayers = f.localLayers.toMutableList()
                updatedLayers[safeIdx] = l.copy(
                    isVisible = true,
                    opacity = if (l.opacity <= 0f) 1f else l.opacity,
                    strokes = baseStrokes + optimizedStroke
                )
                f.copy(localLayers = updatedLayers)
            } else {
                val safeIdx = validLayerIndex.coerceIn(0, f.layers.lastIndex)
                val l = f.layers[safeIdx]
                val baseStrokes = if (hasPendingSelTransform) {
                    l.strokes.filter { it.id !in targetOldIds } + settledReplacementStrokes
                } else l.strokes
                val updatedLayers = f.layers.toMutableList()
                updatedLayers[safeIdx] = l.copy(
                    isVisible = true,
                    opacity = if (l.opacity <= 0f) 1f else l.opacity,
                    strokes = baseStrokes + optimizedStroke
                )
                f.copy(layers = updatedLayers)
            }

            val updatedFrames = state.project.frames.toMutableList()
            updatedFrames[frameIndex] = updatedFrame

            val nextSel = if (activeSel.isActive && stroke.tool != ToolType.LASSO && selectionClipPoly != null) {
                activeSel.copy(
                    points = selectionClipPoly,
                    minX = selectionClipPoly.minOf { it.x },
                    minY = selectionClipPoly.minOf { it.y },
                    maxX = selectionClipPoly.maxOf { it.x },
                    maxY = selectionClipPoly.maxOf { it.y },
                    offsetX = 0f,
                    offsetY = 0f,
                    scaleX = 1f,
                    scaleY = 1f,
                    rotationDegrees = 0f,
                    capturedStrokes = emptyList(),
                    hiddenSourceStrokeIds = emptySet(),
                    outsideReplacementStrokes = emptyList()
                )
            } else {
                state.activeSelection
            }

            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            syncActiveSymbolSnapshot(state.copy(project = updatedProj, activeSelection = nextSel))
        }
        updateUndoRedoAvailability()

        // Broadcast committed stroke to multiplayer peers OR persist to zipped LAN recovery vault if disconnected/reconnecting
        val currentMultiState = _uiState.value
        val activeRoomId = currentMultiState.activeRoomInfo?.roomId ?: lastActiveLanRoom?.roomId
        val isOnlineConnected = currentMultiState.multiplayerRole != com.example.model.MultiplayerRole.NONE &&
            currentMultiState.connectionStatus == com.example.model.ConnectionStatus.CONNECTED

        if (isOnlineConnected) {
            shareImportedBrushIfNeeded(currentMultiState.activeBrushPreset)
            if (hasPendingSelTransform) {
                if (oldSelStrokes.isNotEmpty()) {
                    multiplayerEngine.sendUndoRemoveStrokes(myId, frameIndex, validLayerIndex, oldSelStrokes.map { it.id }, isLocalLayer = useLocal)
                }
                if (settledReplacementStrokes.isNotEmpty()) {
                    multiplayerEngine.sendRedoRestoreStrokes(myId, frameIndex, validLayerIndex, settledReplacementStrokes, isLocalLayer = useLocal)
                }
            }
            multiplayerEngine.sendStroke(
                frameIndex = frameIndex,
                layerIndex = validLayerIndex,
                stroke = optimizedStroke,
                isLocalLayer = useLocal
            )
        } else if (!activeRoomId.isNullOrBlank() &&
            (currentMultiState.multiplayerRole == com.example.model.MultiplayerRole.CLIENT || lastActiveLanRoom != null)
        ) {
            appContext?.let { ctx ->
                com.example.engine.LanRecoveryVaultManager.recordOfflineStroke(
                    context = ctx,
                    roomId = activeRoomId,
                    peerId = myId,
                    frameIndex = frameIndex,
                    layerIndex = validLayerIndex,
                    isLocalLayer = useLocal,
                    stroke = optimizedStroke
                )
                val count = com.example.engine.LanRecoveryVaultManager.peekPendingCount(ctx, activeRoomId, myId)
                _uiState.update { it.copy(pendingLanVaultCount = count) }
            }
        }

        // Araçá Temporal Watercolor: 3 seconds after stroke completion, bleed/blur & shift color smoothly
        val aracaDyn = com.example.model.BrushDynamicParams.fromJsonOrNull(optimizedStroke.customBrushParams)
        if (aracaDyn != null && aracaDyn.customBrushStyle == "araca" && !aracaDyn.watercolorSettled) {
            scheduleWatercolorSettle(frameIndex, validLayerIndex, useLocal, optimizedStroke.id)
        }
        NativeRustBridge.notifyPenUp()
    }

    private fun scheduleWatercolorSettle(
        frameIndex: Int,
        layerIndex: Int,
        isLocalLayer: Boolean,
        strokeId: String
    ) {
        viewModelScope.launch {
            kotlinx.coroutines.delay(3_000L)
            settleWatercolorStroke(frameIndex, layerIndex, isLocalLayer, strokeId)
        }
    }

    private fun settleWatercolorStroke(
        frameIndex: Int,
        layerIndex: Int,
        isLocalLayer: Boolean,
        strokeId: String
    ) {
        _uiState.update { state ->
            val f = state.project.frames.getOrNull(frameIndex) ?: return@update state
            var modified = false
            val updatedFrame = if (isLocalLayer && f.localLayers.isNotEmpty()) {
                val safeIdx = layerIndex.coerceIn(0, f.localLayers.lastIndex)
                val l = f.localLayers[safeIdx]
                val nextStrokes = l.strokes.map { s ->
                    if (s.id == strokeId) {
                        val p = com.example.model.BrushDynamicParams.fromJsonOrNull(s.customBrushParams)
                        if (p != null && p.customBrushStyle == "araca" && !p.watercolorSettled) {
                            modified = true
                            s.copy(customBrushParams = p.copy(watercolorSettled = true).toCompactJson())
                        } else s
                    } else s
                }
                if (!modified) return@update state
                val nextLayers = f.localLayers.toMutableList()
                nextLayers[safeIdx] = l.copy(strokes = nextStrokes)
                f.copy(localLayers = nextLayers)
            } else if (f.layers.isNotEmpty()) {
                val safeIdx = layerIndex.coerceIn(0, f.layers.lastIndex)
                val l = f.layers[safeIdx]
                val nextStrokes = l.strokes.map { s ->
                    if (s.id == strokeId) {
                        val p = com.example.model.BrushDynamicParams.fromJsonOrNull(s.customBrushParams)
                        if (p != null && p.customBrushStyle == "araca" && !p.watercolorSettled) {
                            modified = true
                            s.copy(customBrushParams = p.copy(watercolorSettled = true).toCompactJson())
                        } else s
                    } else s
                }
                if (!modified) return@update state
                val nextLayers = f.layers.toMutableList()
                nextLayers[safeIdx] = l.copy(strokes = nextStrokes)
                f.copy(layers = nextLayers)
            } else return@update state
            val updatedFrames = state.project.frames.toMutableList()
            updatedFrames[frameIndex] = updatedFrame
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(project = updatedProj)
        }
    }

    fun clearActiveLayer() {
        val stateBefore = _uiState.value
        val frameIdx = resolveActiveTargetFrameIndex(stateBefore)
        val currFrameBefore = stateBefore.project.frames.getOrNull(frameIdx) ?: return
        val useLocal = isUsingLocalLayer(stateBefore, currFrameBefore)
        val targetList = if (useLocal) currFrameBefore.localLayers else currFrameBefore.layers
        if (targetList.isEmpty()) return
        val validLayerIdx = (if (useLocal) stateBefore.activeLocalLayerIndex else stateBefore.activeLayerIndex)
            .coerceIn(0, targetList.lastIndex)
        val currLayer = targetList[validLayerIdx]
        if (currLayer.isLocked || currLayer.strokes.isEmpty()) return
        val removedList = currLayer.strokes
        val myId = stateBefore.userAccount.id
        pushUndoOp(CanvasOp.RemoveStrokes(myId, currFrameBefore.id, validLayerIdx, removedList, isLocalLayer = useLocal))
        _uiState.update { state ->
            val f = state.project.frames.getOrNull(frameIdx) ?: return@update state
            val updatedFrame = if (useLocal && f.localLayers.isNotEmpty()) {
                val safeLocal = validLayerIdx.coerceIn(0, f.localLayers.lastIndex)
                val l = f.localLayers[safeLocal]
                val updatedLayers = f.localLayers.toMutableList()
                updatedLayers[safeLocal] = l.copy(strokes = emptyList())
                f.copy(localLayers = updatedLayers)
            } else if (f.layers.isNotEmpty()) {
                val safeMain = validLayerIdx.coerceIn(0, f.layers.lastIndex)
                val l = f.layers[safeMain]
                val updatedLayers = f.layers.toMutableList()
                updatedLayers[safeMain] = l.copy(strokes = emptyList())
                f.copy(layers = updatedLayers)
            } else return@update state
            val updatedFrames = state.project.frames.toMutableList()
            updatedFrames[frameIdx] = updatedFrame
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                activeSelection = SelectionRegion(isActive = false),
                statusMessage = "Camada limpa!"
            )
        }
        updateUndoRedoAvailability()
        if (_uiState.value.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
            multiplayerEngine.sendUndoRemoveStrokes(
                myId,
                frameIdx,
                validLayerIdx,
                removedList.map { it.id },
                isLocalLayer = useLocal
            )
        }
    }

    private fun scheduleDebouncedHostSave(ctx: Context, proj: AnimationProject) {
        debouncedHostSaveJob?.cancel()
        debouncedHostSaveJob = viewModelScope.launch(KodanimaDispatchers.networkIo) {
            delay(1200L)
            com.example.engine.ProjectStorageManager.saveProject(ctx, proj)
        }
    }

    fun receiveRemoteStroke(
        frameIndex: Int,
        layerIndex: Int,
        stroke: DrawingStroke,
        isLocalLayer: Boolean = false
    ) {
        var hostProjectToSave: AnimationProject? = null
        _uiState.update { state ->
            if (frameIndex !in state.project.frames.indices) return@update state
            val targetFrame = state.project.frames[frameIndex]
            val updatedFrame = if (isLocalLayer && targetFrame.localLayers.isNotEmpty()) {
                val validIdx = layerIndex.coerceIn(0, targetFrame.localLayers.lastIndex)
                val targetLayer = targetFrame.localLayers[validIdx]
                if (targetLayer.strokes.any { it.id == stroke.id }) return@update state
                val updatedLayers = targetFrame.localLayers.toMutableList()
                updatedLayers[validIdx] = targetLayer.copy(strokes = targetLayer.strokes + stroke)
                targetFrame.copy(localLayers = updatedLayers)
            } else {
                val validIdx = layerIndex.coerceIn(0, targetFrame.layers.lastIndex)
                val targetLayer = targetFrame.layers[validIdx]
                if (targetLayer.strokes.any { it.id == stroke.id }) return@update state
                val updatedLayers = targetFrame.layers.toMutableList()
                updatedLayers[validIdx] = targetLayer.copy(strokes = targetLayer.strokes + stroke)
                targetFrame.copy(layers = updatedLayers)
            }

            val updatedFrames = state.project.frames.toMutableList()
            updatedFrames[frameIndex] = updatedFrame

            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            if (state.multiplayerRole == com.example.model.MultiplayerRole.HOST) {
                hostProjectToSave = updatedProj
            }
            val cleanedLive = if (stroke.authorId.isNotBlank()) {
                state.remoteLiveStrokes - stroke.authorId
            } else {
                state.remoteLiveStrokes
            }
            val liveMatch = if (stroke.authorId.isNotBlank()) {
                state.remoteLiveStrokes[stroke.authorId]
            } else null
            val pendingItem = RemoteLiveStroke(
                peerId = stroke.authorId.ifBlank { "peer_${stroke.id}" },
                frameIndex = frameIndex,
                layerIndex = layerIndex,
                isLocalLayer = isLocalLayer,
                stroke = stroke
            )
            NativeRustBridge.reconcileCoopCommit(pendingItem.peerId, stroke.id, false)
            val nextPending = (state.coopPendingCommitStrokes.filterNot {
                it.stroke.id == stroke.id || (liveMatch != null && it.stroke.id == liveMatch.stroke.id)
            } + pendingItem).takeLast(24)
            state.copy(
                project = updatedProj,
                remoteLiveStrokes = cleanedLive,
                coopPendingCommitStrokes = nextPending
            )
        }
        hostProjectToSave?.let { proj ->
            appContext?.let { ctx -> scheduleDebouncedHostSave(ctx, proj) }
        }
        val remoteAraca = com.example.model.BrushDynamicParams.fromJsonOrNull(stroke.customBrushParams)
        if (remoteAraca != null && remoteAraca.customBrushStyle == "araca" && !remoteAraca.watercolorSettled) {
            scheduleWatercolorSettle(frameIndex, layerIndex, isLocalLayer, stroke.id)
        }
    }

    fun acknowledgeCoopPendingCommits(readyStrokeIds: Set<String>) {
        if (readyStrokeIds.isEmpty()) return
        _uiState.update { state ->
            if (state.coopPendingCommitStrokes.isEmpty()) return@update state
            val kept = state.coopPendingCommitStrokes.filter { pending ->
                val isReady = pending.stroke.id in readyStrokeIds
                if (isReady) {
                    NativeRustBridge.reconcileCoopCommit(pending.peerId, pending.stroke.id, true)
                }
                !isReady
            }
            if (kept.size == state.coopPendingCommitStrokes.size) state
            else state.copy(coopPendingCommitStrokes = kept)
        }
    }

    fun applyRemoteUndoRedoOp(
        opType: String,
        @Suppress("UNUSED_PARAMETER") authorId: String,
        frameIndex: Int,
        layerIndex: Int,
        strokeIds: List<String>,
        strokes: List<DrawingStroke>,
        isLocalLayer: Boolean = false
    ) {
        var hostProjectToSave: AnimationProject? = null
        _uiState.update { state ->
            if (frameIndex !in state.project.frames.indices) return@update state
            val targetFrame = state.project.frames[frameIndex]
            val useLocal = isLocalLayer && targetFrame.localLayers.isNotEmpty()
            val targetList = if (useLocal) targetFrame.localLayers else targetFrame.layers
            if (targetList.isEmpty()) return@update state
            val validLayerIndex = layerIndex.coerceIn(0, targetList.lastIndex)
            val targetLayer = targetList[validLayerIndex]

            val updatedStrokes = when (opType) {
                "UNDO_STROKE" -> {
                    val removeSet = strokeIds.toSet()
                    if (removeSet.isEmpty()) return@update state
                    targetLayer.strokes.filter { it.id !in removeSet }
                }
                "REDO_STROKE" -> {
                    val existingIds = targetLayer.strokes.map { it.id }.toSet()
                    val toAdd = strokes.filter { it.id !in existingIds }
                    if (toAdd.isEmpty()) return@update state
                    targetLayer.strokes + toAdd
                }
                else -> return@update state
            }

            val updatedList = targetList.toMutableList()
            updatedList[validLayerIndex] = targetLayer.copy(strokes = updatedStrokes)
            val updatedFrames = state.project.frames.toMutableList()
            updatedFrames[frameIndex] = if (useLocal) {
                targetFrame.copy(localLayers = updatedList)
            } else {
                targetFrame.copy(layers = updatedList)
            }

            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            if (state.multiplayerRole == com.example.model.MultiplayerRole.HOST) {
                hostProjectToSave = updatedProj
            }
            state.copy(project = updatedProj)
        }
        hostProjectToSave?.let { proj ->
            appContext?.let { ctx -> scheduleDebouncedHostSave(ctx, proj) }
        }
    }

    private fun applyRemoteFrameLocalLayers(frameIndex: Int, localLayers: List<Layer>) {
        var hostProjectToSave: AnimationProject? = null
        _uiState.update { state ->
            if (frameIndex !in state.project.frames.indices) return@update state
            val targetFrame = state.project.frames[frameIndex]
            val updatedFrames = state.project.frames.toMutableList()
            updatedFrames[frameIndex] = targetFrame.copy(localLayers = localLayers)
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            if (state.multiplayerRole == com.example.model.MultiplayerRole.HOST) {
                hostProjectToSave = updatedProj
            }
            val nextActiveLocalIdx = if (frameIndex == state.currentFrameIndex && localLayers.isNotEmpty()) {
                state.activeLocalLayerIndex.coerceIn(0, localLayers.lastIndex)
            } else if (frameIndex == state.currentFrameIndex) {
                0
            } else state.activeLocalLayerIndex
            val nextTargetIsLocal = if (frameIndex == state.currentFrameIndex && localLayers.isEmpty()) {
                false
            } else state.activeTargetIsFrameLocalLayer
            state.copy(
                project = updatedProj,
                activeLocalLayerIndex = nextActiveLocalIdx,
                activeTargetIsFrameLocalLayer = nextTargetIsLocal
            )
        }
        hostProjectToSave?.let { proj ->
            appContext?.let { ctx -> scheduleDebouncedHostSave(ctx, proj) }
        }
    }

    private fun applyRemoteClearFrame(frameIndex: Int) {
        _uiState.update { state ->
            if (frameIndex !in state.project.frames.indices) return@update state
            val targetFrame = state.project.frames[frameIndex]
            val clearedLayers = targetFrame.layers.map { it.copy(strokes = emptyList()) }
            val clearedLocalLayers = targetFrame.localLayers.map { it.copy(strokes = emptyList()) }
            val updatedFrames = state.project.frames.toMutableList()
            updatedFrames[frameIndex] = targetFrame.copy(layers = clearedLayers, localLayers = clearedLocalLayers)
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(project = updatedProj)
        }
    }

    private fun applyRemoteAddFrame(insertAt: Int) {
        _uiState.update { state ->
            val templateLayers = state.project.frames.firstOrNull()?.layers ?: listOf(Layer(name = "Camada 1"))
            val newFrameLayers = templateLayers.map { it.copy(id = UUID.randomUUID().toString(), strokes = emptyList()) }
            val newFrame = Frame(layers = newFrameLayers)
            val updatedFrames = state.project.frames.toMutableList()
            val pos = insertAt.coerceIn(0, updatedFrames.size)
            updatedFrames.add(pos, newFrame)
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(project = updatedProj)
        }
    }

    private fun applyRemoteAddLayer(layerName: String) {
        _uiState.update { state ->
            val updatedFrames = state.project.frames.map { frame ->
                frame.copy(layers = frame.layers + Layer(name = layerName))
            }
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(project = updatedProj)
        }
    }

    fun applyRemoteInsertLayerAt(
        frameIndex: Int,
        insertAt: Int,
        layer: Layer,
        isLocalLayer: Boolean
    ) {
        var hostProjectToSave: AnimationProject? = null
        _uiState.update { state ->
            if (isLocalLayer) {
                val f = state.project.frames.getOrNull(frameIndex) ?: return@update state
                if (f.localLayers.any { it.id == layer.id }) return@update state
                val list = f.localLayers.toMutableList()
                val safeInsert = insertAt.coerceIn(0, list.size)
                list.add(safeInsert, layer.copy(strokes = emptyList()))
                val updatedFrames = state.project.frames.toMutableList()
                updatedFrames[frameIndex] = f.copy(localLayers = list)
                val nextActiveLocal = if (state.currentFrameIndex == frameIndex && state.activeLocalLayerIndex >= safeInsert) {
                    state.activeLocalLayerIndex + 1
                } else state.activeLocalLayerIndex
                val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
                multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                if (state.multiplayerRole == com.example.model.MultiplayerRole.HOST) hostProjectToSave = updatedProj
                state.copy(project = updatedProj, activeLocalLayerIndex = nextActiveLocal)
            } else {
                val targetFrame = state.project.frames.getOrNull(frameIndex)
                if (targetFrame != null && targetFrame.layers.any { it.id == layer.id }) return@update state
                val updatedFrames = state.project.frames.mapIndexed { fIdx, f ->
                    val list = f.layers.toMutableList()
                    val safeInsert = insertAt.coerceIn(0, list.size)
                    val cloned = layer.copy(
                        id = if (fIdx == frameIndex) layer.id else UUID.randomUUID().toString(),
                        strokes = emptyList()
                    )
                    list.add(safeInsert, cloned)
                    f.copy(layers = list)
                }
                val nextActiveLayer = if (state.activeLayerIndex >= insertAt) state.activeLayerIndex + 1 else state.activeLayerIndex
                val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
                multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                if (state.multiplayerRole == com.example.model.MultiplayerRole.HOST) hostProjectToSave = updatedProj
                state.copy(project = updatedProj, activeLayerIndex = nextActiveLayer)
            }
        }
        hostProjectToSave?.let { proj ->
            appContext?.let { ctx -> scheduleDebouncedHostSave(ctx, proj) }
        }
    }

    private fun applyRemoteMoveLayer(fromIndex: Int, toIndex: Int) {
        _uiState.update { state ->
            val totalLayers = state.project.frames.firstOrNull()?.layers?.size ?: 0
            if (fromIndex !in 0 until totalLayers || toIndex !in 0 until totalLayers || fromIndex == toIndex) {
                return@update state
            }
            val updatedFrames = state.project.frames.map { frame ->
                if (fromIndex in frame.layers.indices && toIndex in frame.layers.indices) {
                    val list = frame.layers.toMutableList()
                    val item = list.removeAt(fromIndex)
                    list.add(toIndex, item)
                    frame.copy(layers = list)
                } else frame
            }
            val nextActive = when (state.activeLayerIndex) {
                fromIndex -> toIndex
                toIndex -> fromIndex
                else -> state.activeLayerIndex
            }
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(project = updatedProj, activeLayerIndex = nextActive)
        }
    }

    // --- Multiplayer & Local Server Management ---

    fun updateUserAccount(name: String, avatarUri: String?, avatarColor: Long) {
        val currentAcc = _uiState.value.userAccount
        val ctx = appContext
        val cleanName = name.trim().ifEmpty { currentAcc.name.ifBlank { "Animador" } }

        // 1. Immediately persist basic fields synchronously so returning or switching tabs never loses changes
        val immediateUpdated = currentAcc.copy(
            name = cleanName,
            avatarUri = avatarUri ?: currentAcc.avatarUri,
            avatarBase64 = if (avatarUri == null) null else currentAcc.avatarBase64,
            avatarColor = avatarColor
        )
        ctx?.let { PreferencesStorageManager.saveUserAccount(it, immediateUpdated) }
        multiplayerEngine.updateLocalUser(immediateUpdated)
        _uiState.update { it.copy(userAccount = immediateUpdated) }

        // 2. If a new photo URI was supplied, encode + copy thumbnail to app storage on IO and re-commit
        if (ctx != null && !avatarUri.isNullOrBlank() &&
            (avatarUri != currentAcc.avatarUri || currentAcc.avatarBase64.isNullOrBlank())
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                val (finalUri, finalBase64) = com.example.engine.AvatarTransferHelper.prepareLocalAvatar(ctx, avatarUri)
                val finalAccount = _uiState.value.userAccount.copy(
                    name = cleanName,
                    avatarUri = finalUri ?: avatarUri,
                    avatarBase64 = finalBase64,
                    avatarColor = avatarColor
                )
                PreferencesStorageManager.saveUserAccount(ctx, finalAccount)
                multiplayerEngine.updateLocalUser(finalAccount)
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(userAccount = finalAccount) }
                }
                multiplayerEngine.broadcastAccountPresence(finalAccount)
            }
        } else {
            multiplayerEngine.broadcastAccountPresence(immediateUpdated)
        }
    }

    fun startHostingLocalServer(project: AnimationProject): com.example.model.RemoteRoomInfo {
        val account = _uiState.value.userAccount
        val transport = _uiState.value.preferences.networkTransportMode
        appContext?.let { PreferencesStorageManager.saveUserAccount(it, account) }

        val roomInfo = multiplayerEngine.startHosting(account, project)
        if (transport == NetworkTransportMode.WIFI_DIRECT) {
            wifiDirectHelper?.createGroupForHosting()
        } else if (transport == NetworkTransportMode.BLUETOOTH) {
            bluetoothCoopManager?.startRfcommServer()
        }

        appContext?.let { ctx ->
            LocalServerForegroundService.startOrUpdate(
                context = ctx,
                roomId = roomInfo.roomId,
                projectName = project.name,
                transportLabel = transportLabel(transport),
                peerCount = 1
            )
        }

        _uiState.update {
            it.copy(
                project = project,
                currentFrameIndex = 0,
                multiplayerRole = com.example.model.MultiplayerRole.HOST,
                connectionStatus = com.example.model.ConnectionStatus.CONNECTED,
                activeRoomInfo = roomInfo,
                isLocalServerActive = true,
                statusMessage = "Servidor Local ativo na sala ${roomInfo.roomId} (${transportLabel(transport)})!"
            )
        }
        return roomInfo
    }

    fun stopMultiplayerSession() {
        val wasHost = _uiState.value.multiplayerRole == com.example.model.MultiplayerRole.HOST ||
            _uiState.value.isLocalServerActive
        if (wasHost) {
            multiplayerEngine.shutdownHostAndNotify("o dono da casa saiu :(")
        } else {
            multiplayerEngine.stopSessionOnly()
        }
        lastActiveLanRoom = null
        bluetoothCoopManager?.stopServerOnly()
        appContext?.let { LocalServerForegroundService.stop(it) }
        sentBrushFingerprints.clear()
        dismissedFriendBrushKeys.clear()
        _uiState.update {
            it.copy(
                multiplayerRole = com.example.model.MultiplayerRole.NONE,
                connectionStatus = com.example.model.ConnectionStatus.DISCONNECTED,
                activeRoomInfo = null,
                isLocalServerActive = false,
                pendingKnockRequest = null,
                connectedFriend = null,
                connectedFriends = emptyList(),
                remoteCursors = emptyMap(),
                remoteLiveStrokes = emptyMap(),
                pendingFriendBrushOffer = null,
                pendingLanVaultCount = 0,
                statusMessage = if (wasHost) "Servidor Local encerrado." else "Você saiu da sala colaborativa."
            )
        }
    }

    fun startDiscoveringRooms() {
        if (!_uiState.value.preferences.isMultiplayerEnabled) return
        multiplayerEngine.startDiscovery(_uiState.value.userAccount, forceSubnetScan = true)
    }

    fun stopDiscoveringRooms() {
        // Keep background discovery running while multiplayer is enabled so friend requests & invites never drop.
    }

    fun setNetworkTransportMode(mode: NetworkTransportMode) {
        updatePreferences { it.copy(networkTransportMode = mode) }
        when (mode) {
            NetworkTransportMode.WIFI_LAN -> {
                startDiscoveringRooms()
            }
            NetworkTransportMode.WIFI_DIRECT -> {
                wifiDirectHelper?.createGroupForHosting()
                wifiDirectHelper?.discoverPeers()
            }
            NetworkTransportMode.BLUETOOTH -> {
                bluetoothCoopManager?.refreshPairedAndScan()
                if (_uiState.value.isLocalServerActive) {
                    bluetoothCoopManager?.startRfcommServer()
                }
            }
        }
    }

    fun toggleLocalOnlyHotspot() {
        val helper = wifiDirectHelper ?: return
        if (_uiState.value.hotspotActive) {
            helper.stopLocalOnlyHotspot()
            _uiState.update {
                it.copy(
                    hotspotActive = false,
                    hotspotSsid = null,
                    hotspotPassphrase = null,
                    statusMessage = "Hotspot Local encerrado."
                )
            }
        } else {
            helper.startLocalOnlyHotspot()
        }
    }

    fun markInitialPermissionsPrompted() {
        updatePreferences { it.copy(hasPromptedInitialPermissions = true) }
    }

    fun refreshWifiDirectPeers() {
        wifiDirectHelper?.discoverPeers()
    }

    fun connectWifiDirectPeer(deviceAddress: String) {
        autoJoinOnWifiDirectConnect = true
        wifiDirectHelper?.connectToPeer(deviceAddress)
    }

    fun refreshBluetoothPeers() {
        bluetoothCoopManager?.refreshPairedAndScan()
    }

    fun connectBluetoothHost(deviceAddress: String) {
        _uiState.update {
            it.copy(
                multiplayerRole = com.example.model.MultiplayerRole.CLIENT,
                connectionStatus = com.example.model.ConnectionStatus.KNOCKING,
                statusMessage = "Conectando via Bluetooth..."
            )
        }
        bluetoothCoopManager?.connectToHostDevice(deviceAddress)
    }

    fun joinRoom(room: com.example.model.RemoteRoomInfo) {
        val account = _uiState.value.userAccount
        lastActiveLanRoom = room
        val vaultPending = appContext?.let { ctx ->
            com.example.engine.LanRecoveryVaultManager.peekPendingCount(ctx, room.roomId, account.id)
        } ?: 0
        _uiState.update {
            it.copy(
                multiplayerRole = com.example.model.MultiplayerRole.CLIENT,
                connectionStatus = com.example.model.ConnectionStatus.KNOCKING,
                activeRoomInfo = room,
                pendingLanVaultCount = vaultPending,
                statusMessage = if (vaultPending > 0) {
                    "Conectando a ${room.hostName} ($vaultPending alteração(ões) no cofre LAN)..."
                } else {
                    "Aguardando aprovação de ${room.hostName}..."
                }
            )
        }
        multiplayerEngine.connectToRoom(room.hostIp, room.hostPort, account, room.roomId)
    }

    fun respondToKnock(allow: Boolean) {
        val pending = _uiState.value.pendingKnockRequest ?: return
        val currentProj = _uiState.value.project
        val myAccount = _uiState.value.userAccount
        _uiState.update { state ->
            state.copy(
                pendingKnockRequest = null,
                currentScreen = if (allow) AppScreen.EDITOR else state.currentScreen,
                statusMessage = if (allow) "${pending.user.name} entrou na sala!" else "Entrada recusada"
            )
        }
        multiplayerEngine.answerKnock(pending.connectionId, allow, currentProj, myAccount)
    }

    fun broadcastLocalCursor(x: Float, y: Float, isDrawing: Boolean) {
        val state = _uiState.value
        if (state.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
            multiplayerEngine.sendCursor(
                state.userAccount,
                state.currentFrameIndex,
                x,
                y,
                isDrawing
            )
        }
    }

    fun broadcastLocalLiveStroke(stroke: DrawingStroke?) {
        val state = _uiState.value
        if (state.multiplayerRole == com.example.model.MultiplayerRole.NONE) return
        val frameIdx = state.currentFrameIndex
        val currFrame = state.project.frames.getOrNull(frameIdx) ?: return
        val useLocal = isUsingLocalLayer(state, currFrame)
        val targetList = if (useLocal) currFrame.localLayers else currFrame.layers
        val validLayerIdx = (if (useLocal) state.activeLocalLayerIndex else state.activeLayerIndex)
            .coerceIn(0, targetList.lastIndex)
        val stampedStroke = stroke?.copy(authorId = state.userAccount.id)
        multiplayerEngine.sendLiveStrokePreview(
            peerId = state.userAccount.id,
            frameIndex = frameIdx,
            layerIndex = validLayerIdx,
            stroke = stampedStroke,
            isLocalLayer = useLocal
        )
    }

    // --- Friends, Partnerships & Project Room Invites ---

    fun sendFriendRequest(targetInput: String) {
        val target = targetInput.trim()
        if (target.isEmpty()) return
        val myAccount = _uiState.value.userAccount
        val idMatch = Regex("#?(KD-[A-Z0-9]{2,12})", RegexOption.IGNORE_CASE).find(target)
        val targetId = idMatch?.groupValues?.getOrNull(1)?.uppercase().orEmpty()
        val targetName = if (idMatch != null) {
            target.replace(idMatch.value, "").trim(' ', '-', '#', ',', ';')
        } else {
            target
        }

        multiplayerEngine.triggerActiveSubnetPeerScan()
        multiplayerEngine.broadcastFriendRequest(myAccount, targetId, targetName)

        val displayTarget = when {
            targetName.isNotBlank() && targetId.isNotBlank() -> "$targetName (#$targetId)"
            targetId.isNotBlank() -> "#$targetId"
            else -> targetName
        }
        _uiState.update {
            it.copy(
                statusMessage = "Pedido de amizade transmitido na rede para $displayTarget! Aguardando confirmação."
            )
        }
    }

    fun acceptFriendRequest(requestId: String) {
        val req = _uiState.value.friendRequests.firstOrNull { it.id == requestId } ?: return
        val myAccount = _uiState.value.userAccount

        multiplayerEngine.broadcastFriendAccept(
            acceptor = myAccount,
            targetUserId = req.senderId,
            targetIp = req.senderIp,
            targetControlPort = req.senderControlPort
        )

        val newFriend = com.example.model.FriendEntry(
            id = req.senderId,
            name = req.senderName,
            avatarUri = req.senderAvatarUri,
            avatarBase64 = req.senderAvatarBase64,
            avatarColor = req.senderAvatarColor,
            status = com.example.model.FriendStatus.ONLINE,
            lastKnownIp = req.senderIp,
            lastKnownControlPort = req.senderControlPort
        )
        val updatedRequests = _uiState.value.friendRequests.filter { it.id != requestId }
        val updatedFriends = _uiState.value.friendsList.filterNot { it.id.equals(req.senderId, ignoreCase = true) } + newFriend
        appContext?.let { ctx ->
            PreferencesStorageManager.saveFriendRequests(ctx, updatedRequests)
            PreferencesStorageManager.saveFriendsList(ctx, updatedFriends)
        }
        _uiState.update {
            it.copy(
                friendRequests = updatedRequests,
                friendsList = updatedFriends,
                incomingFriendRequestModal = null,
                statusMessage = "Agora você e ${newFriend.name} são parceiros!"
            )
        }
    }

    fun rejectFriendRequest(requestId: String) {
        val updatedRequests = _uiState.value.friendRequests.filter { it.id != requestId }
        appContext?.let { ctx ->
            PreferencesStorageManager.saveFriendRequests(ctx, updatedRequests)
        }
        _uiState.update {
            it.copy(
                friendRequests = updatedRequests,
                incomingFriendRequestModal = null,
                statusMessage = "Pedido recusado."
            )
        }
    }

    fun dismissIncomingFriendRequest() {
        _uiState.update { it.copy(incomingFriendRequestModal = null) }
    }

    fun inviteFriendToProject(friend: com.example.model.FriendEntry, project: AnimationProject) {
        val state = _uiState.value
        val activeRoom = state.activeRoomInfo
        val roomInfo = if (state.isLocalServerActive && activeRoom != null && state.project.id == project.id) {
            activeRoom
        } else {
            startHostingLocalServer(project)
        }
        multiplayerEngine.sendRoomInvite(_uiState.value.userAccount, roomInfo, friend)
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.EDITOR,
                statusMessage = "Convite para '${project.name}' enviado para ${friend.name}!"
            )
        }
    }

    fun acceptRoomInvite(invite: com.example.model.RoomInviteNotification) {
        _uiState.update { it.copy(incomingRoomInviteModal = null) }
        joinRoom(invite.roomInfo)
    }

    fun dismissIncomingRoomInvite() {
        _uiState.update { it.copy(incomingRoomInviteModal = null) }
    }

    fun removeFriend(friendId: String) {
        val updated = _uiState.value.friendsList.filter { it.id != friendId }
        appContext?.let { ctx ->
            PreferencesStorageManager.saveFriendsList(ctx, updated)
        }
        _uiState.update { it.copy(friendsList = updated) }
    }

    fun setMultiplayerEnabled(enabled: Boolean) {
        updatePreferences { it.copy(isMultiplayerEnabled = enabled) }
        val statusJson = NativeRustBridge.setRustModuleEnabled("lan_server", enabled)
        if (!enabled) {
            if (_uiState.value.multiplayerRole == com.example.model.MultiplayerRole.HOST || _uiState.value.isLocalServerActive) {
                multiplayerEngine.shutdownHostAndNotify("o dono da casa saiu :(")
            }
            wifiDirectHelper?.stop()
            bluetoothCoopManager?.stopAll()
            multiplayerEngine.stopAll()
            appContext?.let { LocalServerForegroundService.stop(it) }
            _uiState.update {
                it.copy(
                    multiplayerRole = com.example.model.MultiplayerRole.NONE,
                    connectionStatus = com.example.model.ConnectionStatus.DISCONNECTED,
                    activeRoomInfo = null,
                    isLocalServerActive = false,
                    pendingKnockRequest = null,
                    connectedFriend = null,
                    connectedFriends = emptyList(),
                    remoteCursors = emptyMap(),
                    remoteLiveStrokes = emptyMap(),
                    discoveredRooms = emptyList(),
                    rustOrchestratorStatusJson = statusJson
                )
            }
        } else {
            _uiState.update { it.copy(rustOrchestratorStatusJson = statusJson) }
            startDiscoveringRooms()
        }
    }

    // --- Layers Management ---

    fun setActiveLayer(index: Int) {
        val state = _uiState.value
        val currFrame = state.project.frames.getOrNull(state.currentFrameIndex) ?: return
        val clamped = index.coerceIn(0, (currFrame.layers.size - 1).coerceAtLeast(0))
        val matchedFrameIdx = TimelineTrackEngine.resolveCelAtTick(state.project, clamped, state.currentTimelineTick)?.frameIndex
            ?: state.currentFrameIndex
        val targetFrame = state.project.frames.getOrNull(matchedFrameIdx) ?: currFrame
        perFrameLocalTarget[targetFrame.id] = false to 0
        _uiState.update {
            val targetChanged = clamped != it.activeLayerIndex || matchedFrameIdx != it.currentFrameIndex || it.activeTargetIsFrameLocalLayer
            it.copy(
                activeLayerIndex = clamped,
                activeTargetIsFrameLocalLayer = false,
                currentFrameIndex = matchedFrameIdx,
                activeSelection = if (targetChanged) SelectionRegion(isActive = false) else it.activeSelection
            )
        }
        if (matchedFrameIdx != state.currentFrameIndex) {
            updateUndoRedoAvailability()
        }
    }

    fun addLayer() {
        pushCurrentFrameToUndo()
        var createdName = "Camada"
        _uiState.update { state ->
            val currLayers = state.project.frames.firstOrNull()?.layers ?: emptyList()
            val newLayerName = "Camada ${currLayers.size + 1}"
            createdName = newLayerName
            val updatedFrames = state.project.frames.map { frame ->
                frame.copy(layers = frame.layers + Layer(name = newLayerName))
            }
            val updatedProj = state.project.copy(frames = updatedFrames)
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            syncActiveSymbolSnapshot(
                state.copy(
                    project = updatedProj,
                    activeLayerIndex = currLayers.size
                )
            )
        }
        updateUndoRedoAvailability()
        if (_uiState.value.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
            multiplayerEngine.sendAddLayer(createdName)
        }
    }

    fun deleteActiveLayer() {
        val currLayers = _uiState.value.project.frames.firstOrNull()?.layers ?: emptyList()
        if (currLayers.size <= 1) return
        pushCurrentFrameToUndo()
        _uiState.update { state ->
            val deleteIdx = state.activeLayerIndex
            val updatedFrames = state.project.frames.map { frame ->
                if (deleteIdx in frame.layers.indices) {
                    val list = frame.layers.toMutableList()
                    list.removeAt(deleteIdx)
                    frame.copy(layers = list)
                } else frame
            }
            val newActiveIndex = min(deleteIdx, (updatedFrames.firstOrNull()?.layers?.size ?: 1) - 1).coerceAtLeast(0)
            state.copy(
                project = state.project.copy(frames = updatedFrames),
                activeLayerIndex = newActiveIndex
            )
        }
        updateUndoRedoAvailability()
    }

    fun toggleLayerVisibility(layerIndex: Int) {
        _uiState.update { state ->
            val currVis = state.project.frames.firstOrNull()?.layers?.getOrNull(layerIndex)?.isVisible ?: true
            val newVis = !currVis
            val updatedFrames = state.project.frames.map { frame ->
                if (layerIndex in frame.layers.indices) {
                    val updatedLayers = frame.layers.mapIndexed { idx, layer ->
                        if (idx == layerIndex) layer.copy(isVisible = newVis) else layer
                    }
                    frame.copy(layers = updatedLayers)
                } else frame
            }
            state.copy(project = state.project.copy(frames = updatedFrames))
        }
    }

    fun toggleLayerLock(layerIndex: Int) {
        _uiState.update { state ->
            val currLock = state.project.frames.firstOrNull()?.layers?.getOrNull(layerIndex)?.isLocked ?: false
            val newLock = !currLock
            val updatedFrames = state.project.frames.map { frame ->
                if (layerIndex in frame.layers.indices) {
                    val updatedLayers = frame.layers.mapIndexed { idx, layer ->
                        if (idx == layerIndex) layer.copy(isLocked = newLock) else layer
                    }
                    frame.copy(layers = updatedLayers)
                } else frame
            }
            state.copy(project = state.project.copy(frames = updatedFrames))
        }
    }

    fun setLayerOpacity(layerIndex: Int, opacity: Float) {
        _uiState.update { state ->
            val clamped = opacity.coerceIn(0f, 1f)
            val updatedFrames = state.project.frames.map { frame ->
                if (layerIndex in frame.layers.indices) {
                    val updatedLayers = frame.layers.mapIndexed { idx, layer ->
                        if (idx == layerIndex) layer.copy(opacity = clamped) else layer
                    }
                    frame.copy(layers = updatedLayers)
                } else frame
            }
            state.copy(project = state.project.copy(frames = updatedFrames))
        }
    }

    fun duplicateLayer(layerIndex: Int) {
        val firstLayers = _uiState.value.project.frames.firstOrNull()?.layers ?: return
        if (layerIndex !in firstLayers.indices) return
        pushCurrentFrameToUndo()
        _uiState.update { state ->
            val updatedFrames = state.project.frames.map { frame ->
                if (layerIndex in frame.layers.indices) {
                    val orig = frame.layers[layerIndex]
                    val clonedStrokes = orig.strokes.map { s ->
                        s.copy(
                            id = java.util.UUID.randomUUID().toString(),
                            points = s.points.toList()
                        )
                    }
                    val cloned = orig.copy(
                        id = java.util.UUID.randomUUID().toString(),
                        name = "${orig.name} (Cópia)",
                        strokes = clonedStrokes
                    )
                    val list = frame.layers.toMutableList()
                    list.add((layerIndex + 1).coerceIn(0, list.size), cloned)
                    frame.copy(layers = list)
                } else frame
            }
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            syncActiveSymbolSnapshot(
                state.copy(
                    project = updatedProj,
                    activeLayerIndex = (layerIndex + 1).coerceAtMost((updatedFrames.firstOrNull()?.layers?.lastIndex ?: 0)),
                    statusMessage = "Camada duplicada."
                )
            )
        }
        updateUndoRedoAvailability()
    }

    fun invertLayersOrder() {
        val currLayers = _uiState.value.project.frames.firstOrNull()?.layers ?: return
        if (currLayers.size < 2) return
        pushCurrentFrameToUndo()
        _uiState.update { state ->
            val total = state.project.frames.firstOrNull()?.layers?.size ?: currLayers.size
            val updatedFrames = state.project.frames.map { frame ->
                frame.copy(layers = frame.layers.reversed())
            }
            val nextActive = (total - 1 - state.activeLayerIndex).coerceIn(0, (total - 1).coerceAtLeast(0))
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            syncActiveSymbolSnapshot(
                state.copy(
                    project = updatedProj,
                    activeLayerIndex = nextActive,
                    statusMessage = "Ordem das camadas invertida."
                )
            )
        }
        updateUndoRedoAvailability()
    }

    fun toggleLayerClippingMask(layerIndex: Int) {
        val currLayer = _uiState.value.project.frames.firstOrNull()?.layers?.getOrNull(layerIndex) ?: return
        pushCurrentFrameToUndo()
        val nextClip = !currLayer.isClippingMask
        _uiState.update { state ->
            val updatedFrames = state.project.frames.map { frame ->
                if (layerIndex in frame.layers.indices) {
                    val updatedLayers = frame.layers.mapIndexed { idx, layer ->
                        if (idx == layerIndex) layer.copy(isClippingMask = nextClip) else layer
                    }
                    frame.copy(layers = updatedLayers)
                } else frame
            }
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                statusMessage = if (nextClip) "Máscara de recorte ativada em ${currLayer.name}." else "Máscara de recorte desativada."
            )
        }
        updateUndoRedoAvailability()
    }

    fun setLayerGroup(layerIndex: Int, groupName: String?) {
        val currLayers = _uiState.value.project.frames.firstOrNull()?.layers ?: return
        if (layerIndex !in currLayers.indices) return
        val cleanName = groupName?.trim()?.takeIf { it.isNotEmpty() }
        val cleanId = cleanName?.lowercase()?.replace(Regex("[^a-z0-9]+"), "_")?.trim('_')?.takeIf { it.isNotEmpty() }
        pushCurrentFrameToUndo()
        _uiState.update { state ->
            val updatedFrames = state.project.frames.map { frame ->
                if (layerIndex in frame.layers.indices) {
                    val updatedLayers = frame.layers.mapIndexed { idx, layer ->
                        if (idx == layerIndex) layer.copy(groupId = cleanId, groupName = cleanName) else layer
                    }
                    frame.copy(layers = updatedLayers)
                } else frame
            }
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                statusMessage = if (cleanName != null) "Camada adicionada ao grupo '$cleanName'." else "Camada removida do grupo."
            )
        }
        updateUndoRedoAvailability()
    }

    fun setLayerBlendEffect(layerIndex: Int, effect: LayerBlendEffect) {
        val currLayers = _uiState.value.project.frames.getOrNull(_uiState.value.currentFrameIndex)?.layers ?: return
        if (layerIndex !in currLayers.indices) return
        pushCurrentFrameToUndo()
        _uiState.update { state ->
            val updatedFrames = state.project.frames.map { frame ->
                if (layerIndex in frame.layers.indices) {
                    val updatedLayers = frame.layers.mapIndexed { idx, layer ->
                        if (idx == layerIndex) layer.copy(blendEffect = effect) else layer
                    }
                    frame.copy(layers = updatedLayers)
                } else frame
            }
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                statusMessage = "Modo de mesclagem: ${effect.labelPt}"
            )
        }
        updateUndoRedoAvailability()
    }

    /**
     * Clip Studio-style Specify Cel: assigns/copies the artwork of a specific source cel (frame)
     * onto the active frame's active layer (or all layers) with full Undo support.
     */
    fun assignSpecifyCelFromFrame(sourceFrameIndex: Int, layerIndex: Int? = null) {
        val snap = _uiState.value
        val srcFrame = snap.project.frames.getOrNull(sourceFrameIndex) ?: return
        val dstIndex = snap.currentFrameIndex
        if (dstIndex !in snap.project.frames.indices || sourceFrameIndex == dstIndex) return
        pushCurrentFrameToUndo()
        _uiState.update { state ->
            val updatedFrames = state.project.frames.mapIndexed { fIdx, frame ->
                if (fIdx != dstIndex) return@mapIndexed frame
                val targetLayerIdx = layerIndex?.coerceIn(0, (frame.layers.size - 1).coerceAtLeast(0))
                val updatedLayers = if (targetLayerIdx != null) {
                    val srcStrokes = srcFrame.layers.getOrNull(targetLayerIdx)?.strokes
                        ?: srcFrame.layers.firstOrNull()?.strokes.orEmpty()
                    frame.layers.mapIndexed { lIdx, layer ->
                        if (lIdx == targetLayerIdx) {
                            layer.copy(strokes = srcStrokes.map { it.copy(id = UUID.randomUUID().toString()) })
                        } else layer
                    }
                } else {
                    frame.layers.mapIndexed { lIdx, layer ->
                        val srcStrokes = srcFrame.layers.getOrNull(lIdx)?.strokes ?: return@mapIndexed layer
                        layer.copy(strokes = srcStrokes.map { it.copy(id = UUID.randomUUID().toString()) })
                    }
                }
                frame.copy(layers = updatedLayers)
            }
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                statusMessage = "Cel ${sourceFrameIndex + 1} atribuído ao quadro ${dstIndex + 1}."
            )
        }
        updateUndoRedoAvailability()
    }

    /**
     * Toon Boom Harmony-style Create Colour Art from Line Art: copies visible line strokes
     * into a dedicated Colour Art layer below the active layer (creating it if missing).
     */
    fun copyLineArtToColourArtLayer() {
        val snap = _uiState.value
        val curFrame = snap.project.frames.getOrNull(snap.currentFrameIndex) ?: return
        val lineLayer = curFrame.layers.getOrNull(snap.activeLayerIndex) ?: return
        pushCurrentFrameToUndo()
        _uiState.update { state ->
            val fIdx = state.currentFrameIndex
            val frame = state.project.frames.getOrNull(fIdx) ?: return@update state
            val existingColourIdx = frame.layers.indexOfFirst {
                it.name.contains("Colour Art", ignoreCase = true) || it.name.contains("Cor", ignoreCase = true)
            }
            val copiedStrokes = lineLayer.strokes.map { st ->
                st.copy(
                    id = UUID.randomUUID().toString(),
                    opacity = (st.opacity * 0.85f).coerceIn(0.25f, 1f)
                )
            }
            val newLayers = frame.layers.toMutableList()
            val targetIdx: Int
            if (existingColourIdx >= 0 && existingColourIdx != state.activeLayerIndex) {
                val existing = newLayers[existingColourIdx]
                newLayers[existingColourIdx] = existing.copy(strokes = existing.strokes + copiedStrokes)
                targetIdx = existingColourIdx
            } else {
                val insertAt = state.activeLayerIndex.coerceIn(0, newLayers.size)
                val created = Layer(
                    name = "Colour Art",
                    strokes = copiedStrokes,
                    groupId = lineLayer.groupId,
                    groupName = lineLayer.groupName
                )
                newLayers.add(insertAt, created)
                targetIdx = insertAt
            }
            val updatedFrames = state.project.frames.mapIndexed { idx, fr ->
                if (idx == fIdx) fr.copy(layers = newLayers) else fr
            }
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                activeLayerIndex = targetIdx,
                statusMessage = "Colour Art criado a partir de ${lineLayer.name} (${copiedStrokes.size} traço(s))."
            )
        }
        updateUndoRedoAvailability()
    }

    /**
     * Global Linked Palette recolor: updates all strokes matching `oldArgb` (or within close RGB)
     * across every frame in the active project when a linked swatch changes.
     */
    fun recolorLinkedSwatchAcrossProject(oldArgb: Long, newArgb: Long): Int {
        val oldR = (oldArgb shr 16) and 0xFFL
        val oldG = (oldArgb shr 8) and 0xFFL
        val oldB = oldArgb and 0xFFL
        var replaced = 0
        pushCurrentFrameToUndo()
        _uiState.update { state ->
            val updatedFrames = state.project.frames.map { frame ->
                frame.copy(
                    layers = frame.layers.map { layer ->
                        val newStrokes = layer.strokes.map { st ->
                            val r = (st.color shr 16) and 0xFFL
                            val g = (st.color shr 8) and 0xFFL
                            val b = st.color and 0xFFL
                            val dr = kotlin.math.abs(r - oldR)
                            val dg = kotlin.math.abs(g - oldG)
                            val db = kotlin.math.abs(b - oldB)
                            if (dr <= 6 && dg <= 6 && db <= 6) {
                                replaced++
                                val alpha = st.color and 0xFF000000L
                                st.copy(color = alpha or (newArgb and 0x00FFFFFFL))
                            } else st
                        }
                        layer.copy(strokes = newStrokes)
                    }
                )
            }
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                currentColor = newArgb,
                statusMessage = if (replaced > 0) "Paleta vinculada atualizou $replaced traço(s)." else "Cor do swatch atualizada."
            )
        }
        updateUndoRedoAvailability()
        return replaced
    }

    /**
     * Reorders frames inside FlipaClip-style Frames Viewer & timelines.
     */
    fun moveFrame(fromIndex: Int, toIndex: Int) {
        val frames = _uiState.value.project.frames
        if (fromIndex !in frames.indices || toIndex !in frames.indices || fromIndex == toIndex) return
        pushCurrentFrameToUndo()
        _uiState.update { state ->
            val mutable = state.project.frames.toMutableList()
            val moved = mutable.removeAt(fromIndex)
            mutable.add(toIndex, moved)
            val updatedProj = state.project.copy(frames = mutable, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                currentFrameIndex = toIndex,
                statusMessage = "Quadro movido para posição ${toIndex + 1}."
            )
        }
        updateUndoRedoAvailability()
    }

    /**
     * Pastes a copied frame's layers into the current frame (FlipaClip Frames Viewer).
     */
    fun copyAndReplaceFrameFrom(sourceFrameIndex: Int) {
        val snap = _uiState.value
        val src = snap.project.frames.getOrNull(sourceFrameIndex) ?: return
        val dstIdx = snap.currentFrameIndex
        if (dstIdx !in snap.project.frames.indices) return
        pushCurrentFrameToUndo()
        _uiState.update { state ->
            val clonedLayers = src.layers.map { l ->
                l.copy(
                    id = UUID.randomUUID().toString(),
                    strokes = l.strokes.map { it.copy(id = UUID.randomUUID().toString()) }
                )
            }
            val updatedFrames = state.project.frames.mapIndexed { idx, f ->
                if (idx == dstIdx) f.copy(layers = clonedLayers) else f
            }
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                activeLayerIndex = state.activeLayerIndex.coerceIn(0, (clonedLayers.size - 1).coerceAtLeast(0)),
                statusMessage = "Quadro ${sourceFrameIndex + 1} colado no quadro ${dstIdx + 1}."
            )
        }
        updateUndoRedoAvailability()
    }

    fun addBucketLayer(insertBelowActive: Boolean = true) {
        pushCurrentFrameToUndo()
        _uiState.update { state ->
            val frameIdx = state.currentFrameIndex
            val currFrame = state.project.frames.getOrNull(frameIdx) ?: return@update state
            val bucketCount = currFrame.layers.count { it.isBucketLayer }
            val newName = "Balde ${bucketCount + 1}"
            val insertAt = if (insertBelowActive) {
                state.activeLayerIndex.coerceIn(0, currFrame.layers.size)
            } else {
                0
            }
            var createdCurrentId: String? = null
            val updatedFrames = state.project.frames.mapIndexed { fIdx, f ->
                val created = Layer(name = newName, isBucketLayer = true)
                if (fIdx == frameIdx) createdCurrentId = created.id
                val list = f.layers.toMutableList()
                list.add(insertAt.coerceIn(0, list.size), created)
                f.copy(layers = list)
            }
            val nextActive = if (state.activeLayerIndex >= insertAt) state.activeLayerIndex + 1 else state.activeLayerIndex
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                activeLayerIndex = nextActive.coerceIn(0, (updatedFrames.firstOrNull()?.layers?.lastIndex ?: 0)),
                bucketConfig = state.bucketConfig.copy(
                    paintUnderneathLineArt = true,
                    activeBucketTargetLayerId = createdCurrentId
                ),
                statusMessage = "Camada '$newName' criada como alvo do Balde!"
            )
        }
        updateUndoRedoAvailability()
    }

    fun setActiveBucketTargetLayer(layerId: String) {
        _uiState.update { state ->
            val currFrame = state.project.frames.getOrNull(state.currentFrameIndex) ?: return@update state
            val targetName = (currFrame.layers + currFrame.localLayers).firstOrNull { it.id == layerId }?.name ?: "Balde"
            state.copy(
                bucketConfig = state.bucketConfig.copy(
                    paintUnderneathLineArt = true,
                    activeBucketTargetLayerId = layerId
                ),
                statusMessage = "Alvo do Balde: $targetName"
            )
        }
    }

    fun toggleTimelineLayerBucketReference(layerIndex: Int) {
        _uiState.update { state ->
            val currFrame = state.project.frames.getOrNull(state.currentFrameIndex) ?: return@update state
            val target = currFrame.layers.getOrNull(layerIndex) ?: return@update state
            val nextRef = !target.isBucketReference
            val updatedFrames = state.project.frames.map { frame ->
                if (layerIndex in frame.layers.indices) {
                    val upd = frame.layers.mapIndexed { idx, l ->
                        if (idx == layerIndex) l.copy(isBucketReference = nextRef) else l
                    }
                    frame.copy(layers = upd)
                } else frame
            }
            val nextIds = if (nextRef) {
                state.bucketConfig.selectedReferenceLayerIds + target.id
            } else {
                state.bucketConfig.selectedReferenceLayerIds - target.id
            }
            state.copy(
                project = state.project.copy(frames = updatedFrames),
                bucketConfig = state.bucketConfig.copy(selectedReferenceLayerIds = nextIds)
            )
        }
    }

    fun toggleFrameLocalLayerBucketReference(localIndex: Int) {
        updateCurrentFrameLocalLayers { locals, _ ->
            if (localIndex !in locals.indices) return@updateCurrentFrameLocalLayers locals to null
            val mutable = locals.toMutableList()
            val prev = mutable[localIndex]
            mutable[localIndex] = prev.copy(isBucketReference = !prev.isBucketReference)
            mutable to null
        }
    }

    fun addFrameLocalBucketLayer(placeBelowFrame: Boolean = true) {
        pushCurrentFrameToUndo()
        var createdLayerId: String? = null
        updateCurrentFrameLocalLayers { locals, _ ->
            val count = locals.count { it.isBucketLayer }
            val created = Layer(
                name = "Sub-Balde ${count + 1}",
                isBucketLayer = true,
                placeBelowFrame = placeBelowFrame
            )
            createdLayerId = created.id
            val insertAt = if (placeBelowFrame) {
                locals.count { it.placeBelowFrame }
            } else {
                locals.size
            }
            val mutable = locals.toMutableList()
            mutable.add(insertAt, created)
            mutable to insertAt
        }
        createdLayerId?.let { id ->
            _uiState.update {
                it.copy(
                    bucketConfig = it.bucketConfig.copy(
                        paintUnderneathLineArt = true,
                        activeBucketTargetLayerId = id
                    )
                )
            }
        }
        updateUndoRedoAvailability()
    }

    // --- Per-Frame Isolated Sub-Layers ("Camadas do Quadro" + Efeitos de Mesclagem + Recorte) ---

    fun toggleFrameLayersPanel() {
        _uiState.update { it.copy(isFrameLayersPanelOpen = !it.isFrameLayersPanelOpen) }
    }

    fun openFrameLayersPanel() {
        _uiState.update { it.copy(isFrameLayersPanelOpen = true) }
    }

    fun closeFrameLayersPanel() {
        _uiState.update { it.copy(isFrameLayersPanelOpen = false) }
    }

    fun selectFrameLocalLayer(localIndex: Int) {
        _uiState.update { state ->
            val currFrame = state.project.frames.getOrNull(state.currentFrameIndex) ?: return@update state
            if (currFrame.localLayers.isEmpty()) {
                perFrameLocalTarget[currFrame.id] = false to 0
                state.copy(activeLocalLayerIndex = 0, activeTargetIsFrameLocalLayer = false)
            } else {
                val clamped = localIndex.coerceIn(0, currFrame.localLayers.lastIndex)
                perFrameLocalTarget[currFrame.id] = true to clamped
                state.copy(activeLocalLayerIndex = clamped, activeTargetIsFrameLocalLayer = true)
            }
        }
    }

    fun useTimelineLayerTarget() {
        _uiState.update { state ->
            state.project.frames.getOrNull(state.currentFrameIndex)?.let { currFrame ->
                perFrameLocalTarget[currFrame.id] = false to 0
            }
            state.copy(activeTargetIsFrameLocalLayer = false)
        }
    }

    private fun updateCurrentFrameLocalLayers(
        transform: (List<Layer>, Int) -> Pair<List<Layer>, Int?>
    ) {
        var syncedFrameIdx = -1
        var syncedLocals: List<Layer>? = null
        var hostProjectToSave: AnimationProject? = null

        _uiState.update { state ->
            val frameIdx = state.currentFrameIndex
            val currFrame = state.project.frames.getOrNull(frameIdx) ?: return@update state
            val (nextLocals, preferredActive) = transform(currFrame.localLayers, state.activeLocalLayerIndex)
            val updatedFrames = state.project.frames.toMutableList()
            updatedFrames[frameIdx] = currFrame.copy(localLayers = nextLocals)
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            if (state.multiplayerRole == com.example.model.MultiplayerRole.HOST) {
                hostProjectToSave = updatedProj
            }
            syncedFrameIdx = frameIdx
            syncedLocals = nextLocals

            val nextActiveIdx = if (nextLocals.isEmpty()) {
                0
            } else {
                (preferredActive ?: state.activeLocalLayerIndex).coerceIn(0, nextLocals.lastIndex)
            }
            val nextTargetIsLocal = when {
                nextLocals.isEmpty() -> false
                preferredActive != null -> true
                else -> state.activeTargetIsFrameLocalLayer
            }
            perFrameLocalTarget[currFrame.id] = nextTargetIsLocal to nextActiveIdx
            state.copy(
                project = updatedProj,
                activeLocalLayerIndex = nextActiveIdx,
                activeTargetIsFrameLocalLayer = nextTargetIsLocal
            )
        }

        if (syncedFrameIdx >= 0 && syncedLocals != null && _uiState.value.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
            multiplayerEngine.sendSyncFrameLocalLayers(syncedFrameIdx, syncedLocals!!)
        }
        hostProjectToSave?.let { proj ->
            appContext?.let { ctx -> scheduleDebouncedHostSave(ctx, proj) }
        }
    }

    fun addFrameLocalLayer(name: String? = null, placeBelowFrame: Boolean = false) {
        pushCurrentFrameToUndo()
        updateCurrentFrameLocalLayers { locals, _ ->
            val layerName = name?.trim()?.takeIf { it.isNotEmpty() } ?: "Subcamada ${locals.size + 1}"
            val created = Layer(name = layerName, placeBelowFrame = placeBelowFrame)
            val insertAt = if (placeBelowFrame) locals.count { it.placeBelowFrame } else locals.size
            val mutable = locals.toMutableList()
            mutable.add(insertAt, created)
            mutable to insertAt
        }
        updateUndoRedoAvailability()
    }

    fun deleteFrameLocalLayer(localIndex: Int) {
        val currFrame = _uiState.value.project.frames.getOrNull(_uiState.value.currentFrameIndex) ?: return
        if (localIndex !in currFrame.localLayers.indices) return
        pushCurrentFrameToUndo()
        updateCurrentFrameLocalLayers { locals, activeIdx ->
            if (localIndex !in locals.indices) return@updateCurrentFrameLocalLayers locals to null
            val mutable = locals.toMutableList()
            mutable.removeAt(localIndex)
            val nextIdx = if (mutable.isEmpty()) null else min(activeIdx, mutable.lastIndex).coerceAtLeast(0)
            mutable to nextIdx
        }
        updateUndoRedoAvailability()
    }

    fun renameFrameLocalLayer(localIndex: Int, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        updateCurrentFrameLocalLayers { locals, _ ->
            if (localIndex !in locals.indices) return@updateCurrentFrameLocalLayers locals to null
            val mutable = locals.toMutableList()
            mutable[localIndex] = mutable[localIndex].copy(name = clean)
            mutable to null
        }
    }

    fun moveFrameLocalLayerUp(localIndex: Int) {
        // Rendered bottom-to-top (higher index is above lower index), UI displays top-most first:
        // moving "up" visually shifts item toward locals.lastIndex.
        updateCurrentFrameLocalLayers { locals, activeIdx ->
            if (localIndex !in locals.indices || localIndex >= locals.lastIndex) {
                return@updateCurrentFrameLocalLayers locals to null
            }
            val mutable = locals.toMutableList()
            val item = mutable.removeAt(localIndex)
            mutable.add(localIndex + 1, item)
            val nextActive = if (activeIdx == localIndex) localIndex + 1 else if (activeIdx == localIndex + 1) localIndex else activeIdx
            mutable to nextActive
        }
    }

    fun moveFrameLocalLayerDown(localIndex: Int) {
        updateCurrentFrameLocalLayers { locals, activeIdx ->
            if (localIndex <= 0 || localIndex !in locals.indices) {
                return@updateCurrentFrameLocalLayers locals to null
            }
            val mutable = locals.toMutableList()
            val item = mutable.removeAt(localIndex)
            mutable.add(localIndex - 1, item)
            val nextActive = if (activeIdx == localIndex) localIndex - 1 else if (activeIdx == localIndex - 1) localIndex else activeIdx
            mutable to nextActive
        }
    }

    fun duplicateFrameLocalLayer(localIndex: Int) {
        val currFrame = _uiState.value.project.frames.getOrNull(_uiState.value.currentFrameIndex) ?: return
        if (localIndex !in currFrame.localLayers.indices) return
        pushCurrentFrameToUndo()
        updateCurrentFrameLocalLayers { locals, _ ->
            if (localIndex !in locals.indices) return@updateCurrentFrameLocalLayers locals to null
            val orig = locals[localIndex]
            val cloned = orig.copy(
                id = java.util.UUID.randomUUID().toString(),
                name = "${orig.name} (Cópia)",
                strokes = orig.strokes.map { s ->
                    s.copy(
                        id = java.util.UUID.randomUUID().toString(),
                        points = s.points.toList()
                    )
                }
            )
            val mutable = locals.toMutableList()
            val insertAt = (localIndex + 1).coerceIn(0, mutable.size)
            mutable.add(insertAt, cloned)
            mutable to insertAt
        }
        updateUndoRedoAvailability()
    }

    fun invertFrameLocalLayersOrder() {
        val currFrame = _uiState.value.project.frames.getOrNull(_uiState.value.currentFrameIndex) ?: return
        if (currFrame.localLayers.size < 2) return
        pushCurrentFrameToUndo()
        updateCurrentFrameLocalLayers { locals, activeIdx ->
            val below = locals.filter { it.placeBelowFrame }.reversed()
            val above = locals.filter { !it.placeBelowFrame }.reversed()
            val reordered = below + above
            val activeId = locals.getOrNull(activeIdx)?.id
            val nextActive = if (activeId != null) reordered.indexOfFirst { it.id == activeId }.coerceAtLeast(0) else 0
            reordered to nextActive
        }
        updateUndoRedoAvailability()
    }

    fun toggleFrameLocalLayerVisibility(localIndex: Int) {
        updateCurrentFrameLocalLayers { locals, _ ->
            if (localIndex !in locals.indices) return@updateCurrentFrameLocalLayers locals to null
            val mutable = locals.toMutableList()
            mutable[localIndex] = mutable[localIndex].copy(isVisible = !mutable[localIndex].isVisible)
            mutable to null
        }
    }

    fun toggleFrameLocalLayerLock(localIndex: Int) {
        updateCurrentFrameLocalLayers { locals, _ ->
            if (localIndex !in locals.indices) return@updateCurrentFrameLocalLayers locals to null
            val mutable = locals.toMutableList()
            mutable[localIndex] = mutable[localIndex].copy(isLocked = !mutable[localIndex].isLocked)
            mutable to null
        }
    }

    fun setFrameLocalLayerOpacity(localIndex: Int, opacity: Float) {
        val clamped = opacity.coerceIn(0f, 1f)
        updateCurrentFrameLocalLayers { locals, _ ->
            if (localIndex !in locals.indices) return@updateCurrentFrameLocalLayers locals to null
            val mutable = locals.toMutableList()
            mutable[localIndex] = mutable[localIndex].copy(opacity = clamped)
            mutable to null
        }
    }

    fun setFrameLocalLayerBlendEffect(localIndex: Int, effect: LayerBlendEffect) {
        updateCurrentFrameLocalLayers { locals, _ ->
            if (localIndex !in locals.indices) return@updateCurrentFrameLocalLayers locals to null
            val mutable = locals.toMutableList()
            mutable[localIndex] = mutable[localIndex].copy(blendEffect = effect)
            mutable to null
        }
    }

    fun toggleFrameLocalLayerClippingMask(localIndex: Int) {
        updateCurrentFrameLocalLayers { locals, _ ->
            if (localIndex !in locals.indices) return@updateCurrentFrameLocalLayers locals to null
            val mutable = locals.toMutableList()
            mutable[localIndex] = mutable[localIndex].copy(isClippingMask = !mutable[localIndex].isClippingMask)
            mutable to null
        }
    }

    /**
     * Moves a frame sub-layer either underneath ([placeBelowFrame] = true) or on top of
     * ([placeBelowFrame] = false) the frame's timeline layers, keeping below/above groups ordered.
     */
    fun setFrameLocalLayerPlacement(localIndex: Int, placeBelowFrame: Boolean) {
        val currFrame = _uiState.value.project.frames.getOrNull(_uiState.value.currentFrameIndex) ?: return
        if (localIndex !in currFrame.localLayers.indices) return
        if (currFrame.localLayers[localIndex].placeBelowFrame == placeBelowFrame) return
        pushCurrentFrameToUndo()
        updateCurrentFrameLocalLayers { locals, _ ->
            if (localIndex !in locals.indices) return@updateCurrentFrameLocalLayers locals to null
            val updatedItem = locals[localIndex].copy(placeBelowFrame = placeBelowFrame)
            val remaining = locals.filterIndexed { idx, _ -> idx != localIndex }
            val below = remaining.filter { it.placeBelowFrame }.toMutableList()
            val above = remaining.filter { !it.placeBelowFrame }.toMutableList()
            val targetIdx: Int
            if (placeBelowFrame) {
                below.add(updatedItem)
                targetIdx = below.lastIndex
            } else {
                above.add(0, updatedItem)
                targetIdx = below.size
            }
            (below + above) to targetIdx
        }
        updateUndoRedoAvailability()
    }

    // --- Per-User Independent Undo / Redo (Synced Over LAN) ---

    private fun pushUndoOp(op: CanvasOp) {
        val list = perFrameUndoOps.getOrPut(op.frameId) { mutableListOf() }
        list.add(op)
        if (list.size > maxHistorySize) {
            list.removeAt(0)
        }
        perFrameRedoOps[op.frameId]?.clear()
    }

    private fun pushCurrentFrameToUndo() {
        val curr = _uiState.value.project.frames.getOrNull(_uiState.value.currentFrameIndex) ?: return
        pushUndoOp(CanvasOp.FrameSnapshot(curr.id, curr))
    }

    private fun pushCamera3DUndoSnapshot(coalesceMs: Long = 0L) {
        val now = System.currentTimeMillis()
        val curCam = _uiState.value.project.camera3D
        if (coalesceMs > 0L && camera3DUndoStack.isNotEmpty() && (now - lastCameraUndoSnapshotMs) < coalesceMs) {
            return
        }
        if (camera3DUndoStack.lastOrNull() == curCam) return
        camera3DUndoStack.add(curCam)
        if (camera3DUndoStack.size > maxHistorySize) {
            camera3DUndoStack.removeAt(0)
        }
        camera3DRedoStack.clear()
        lastCameraUndoSnapshotMs = now
        updateUndoRedoAvailability()
    }

    private fun isInCameraOr3DContext(state: EditorUiState): Boolean {
        return state.isCameraSideView3D ||
            state.isCameraTimelineOpen ||
            state.isStudio3DSplitNodesOpen ||
            state.isStudio3DUvPaintScreenOpen ||
            state.isStudio3DUvEditorOpen
    }

    fun undo() {
        bucketFillJob?.cancel()
        NativeRustBridge.cancelFloodFill()
        val stateBefore = _uiState.value
        if (isInCameraOr3DContext(stateBefore)) {
            val selObjId = if (stateBefore.stageSelection.type == StageTargetType.OBJECT_3D) {
                stateBefore.stageSelection.id
            } else {
                stateBefore.project.camera3D.scene3DObjects.firstOrNull()?.id
            }
            val inPaintFlow = stateBefore.studio3DPaintEnabled ||
                stateBefore.isStudio3DUvPaintScreenOpen ||
                stateBefore.isStudio3DUVUnfoldOpen
            if (inPaintFlow && selObjId != null && Studio3DPaintEngine.hasPaintUndoFor(selObjId)) {
                val targetObj = stateBefore.project.camera3D.scene3DObjects.firstOrNull { it.id == selObjId }
                val undoneObj = targetObj?.let { Studio3DPaintEngine.undoPaintTile(it) }
                if (undoneObj != null) {
                    _uiState.update { st ->
                        val cam = st.project.camera3D
                        val nextObjs = cam.scene3DObjects.map { if (it.id == selObjId) undoneObj else it }
                        val updatedProj = st.project.copy(
                            camera3D = cam.copy(scene3DObjects = nextObjs),
                            updatedAt = System.currentTimeMillis()
                        )
                        multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                        st.copy(
                            project = updatedProj,
                            studio3DMeshRevision = st.studio3DMeshRevision + 1,
                            statusMessage = "Pintura 3D desfeita."
                        )
                    }
                    scheduleObject3DTexSyncIfCoop(selObjId)
                    updateUndoRedoAvailability()
                    return
                }
            }
            if (camera3DUndoStack.isNotEmpty()) {
                val prevCam = camera3DUndoStack.removeAt(camera3DUndoStack.lastIndex)
                camera3DRedoStack.add(stateBefore.project.camera3D)
                if (camera3DRedoStack.size > maxHistorySize) {
                    camera3DRedoStack.removeAt(0)
                }
                _uiState.update { st ->
                    val safeSel = if (st.stageSelection.type == StageTargetType.OBJECT_3D &&
                        prevCam.scene3DObjects.none { it.id == st.stageSelection.id }
                    ) {
                        StageSelection(StageTargetType.CAMERA, "camera")
                    } else st.stageSelection
                    val updatedProj = st.project.copy(camera3D = prevCam, updatedAt = System.currentTimeMillis())
                    multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                    st.copy(
                        project = updatedProj,
                        stageSelection = safeSel,
                        studio3DMeshRevision = st.studio3DMeshRevision + 1,
                        statusMessage = "Ação 3D desfeita."
                    )
                }
                scheduleCamera3DSyncIfCoop(includeTextures = true)
                updateUndoRedoAvailability()
                return
            }
        }
        val frameIdx = stateBefore.currentFrameIndex
        val currFrame = stateBefore.project.frames.getOrNull(frameIdx) ?: return
        val undoStack = perFrameUndoOps[currFrame.id] ?: return
        if (undoStack.isEmpty()) return

        val op = undoStack.removeAt(undoStack.lastIndex)
        val redoStack = perFrameRedoOps.getOrPut(currFrame.id) { mutableListOf() }
        redoStack.add(op)
        if (redoStack.size > maxHistorySize) {
            redoStack.removeAt(0)
        }

        val myId = stateBefore.userAccount.id
        val isCoop = stateBefore.multiplayerRole != com.example.model.MultiplayerRole.NONE

        when (op) {
            is CanvasOp.AddStroke -> {
                _uiState.update { state ->
                    val f = state.project.frames[frameIdx]
                    val updatedFrame = if (op.isLocalLayer && f.localLayers.isNotEmpty()) {
                        val validL = op.layerIndex.coerceIn(0, f.localLayers.lastIndex)
                        val l = f.localLayers[validL]
                        val updatedLayers = f.localLayers.toMutableList()
                        updatedLayers[validL] = l.copy(strokes = l.strokes.filter { it.id != op.stroke.id })
                        f.copy(localLayers = updatedLayers)
                    } else {
                        val validL = op.layerIndex.coerceIn(0, f.layers.lastIndex)
                        val l = f.layers[validL]
                        val updatedLayers = f.layers.toMutableList()
                        updatedLayers[validL] = l.copy(strokes = l.strokes.filter { it.id != op.stroke.id })
                        f.copy(layers = updatedLayers)
                    }
                    val updatedFrames = state.project.frames.toMutableList()
                    updatedFrames[frameIdx] = updatedFrame
                    val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
                    multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                    syncActiveSymbolSnapshot(state.copy(project = updatedProj))
                }
                if (isCoop) {
                    multiplayerEngine.sendUndoRemoveStrokes(myId, frameIdx, op.layerIndex, listOf(op.stroke.id), isLocalLayer = op.isLocalLayer)
                }
            }
            is CanvasOp.RemoveStrokes -> {
                _uiState.update { state ->
                    val f = state.project.frames[frameIdx]
                    val updatedFrame = if (op.isLocalLayer && f.localLayers.isNotEmpty()) {
                        val validL = op.layerIndex.coerceIn(0, f.localLayers.lastIndex)
                        val l = f.localLayers[validL]
                        val existingIds = l.strokes.map { it.id }.toSet()
                        val restored = op.removedStrokes.filter { it.id !in existingIds }
                        val updatedLayers = f.localLayers.toMutableList()
                        updatedLayers[validL] = l.copy(strokes = l.strokes + restored)
                        f.copy(localLayers = updatedLayers)
                    } else {
                        val validL = op.layerIndex.coerceIn(0, f.layers.lastIndex)
                        val l = f.layers[validL]
                        val existingIds = l.strokes.map { it.id }.toSet()
                        val restored = op.removedStrokes.filter { it.id !in existingIds }
                        val updatedLayers = f.layers.toMutableList()
                        updatedLayers[validL] = l.copy(strokes = l.strokes + restored)
                        f.copy(layers = updatedLayers)
                    }
                    val updatedFrames = state.project.frames.toMutableList()
                    updatedFrames[frameIdx] = updatedFrame
                    val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
                    multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                    syncActiveSymbolSnapshot(state.copy(project = updatedProj))
                }
                if (isCoop) {
                    multiplayerEngine.sendRedoRestoreStrokes(myId, frameIdx, op.layerIndex, op.removedStrokes, isLocalLayer = op.isLocalLayer)
                }
            }
            is CanvasOp.ReplaceStrokes -> {
                val newIds = op.newStrokes.map { it.id }.toSet()
                _uiState.update { state ->
                    val f = state.project.frames[frameIdx]
                    val updatedFrame = if (op.isLocalLayer && f.localLayers.isNotEmpty()) {
                        val validL = op.layerIndex.coerceIn(0, f.localLayers.lastIndex)
                        val l = f.localLayers[validL]
                        val filtered = l.strokes.filter { it.id !in newIds }
                        val existingIds = filtered.map { it.id }.toSet()
                        val restoredOld = op.oldStrokes.filter { it.id !in existingIds }
                        val updatedLayers = f.localLayers.toMutableList()
                        updatedLayers[validL] = l.copy(strokes = filtered + restoredOld)
                        f.copy(localLayers = updatedLayers)
                    } else {
                        val validL = op.layerIndex.coerceIn(0, f.layers.lastIndex)
                        val l = f.layers[validL]
                        val filtered = l.strokes.filter { it.id !in newIds }
                        val existingIds = filtered.map { it.id }.toSet()
                        val restoredOld = op.oldStrokes.filter { it.id !in existingIds }
                        val updatedLayers = f.layers.toMutableList()
                        updatedLayers[validL] = l.copy(strokes = filtered + restoredOld)
                        f.copy(layers = updatedLayers)
                    }
                    val updatedFrames = state.project.frames.toMutableList()
                    updatedFrames[frameIdx] = updatedFrame
                    val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
                    multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                    syncActiveSymbolSnapshot(state.copy(project = updatedProj))
                }
                if (isCoop) {
                    multiplayerEngine.sendUndoRemoveStrokes(myId, frameIdx, op.layerIndex, op.newStrokes.map { it.id }, isLocalLayer = op.isLocalLayer)
                    multiplayerEngine.sendRedoRestoreStrokes(myId, frameIdx, op.layerIndex, op.oldStrokes, isLocalLayer = op.isLocalLayer)
                }
            }
            is CanvasOp.ClearFrame -> {
                _uiState.update { state ->
                    val f = state.project.frames[frameIdx]
                    val updatedLayers = f.layers.mapIndexed { idx, layer ->
                        val prevLayer = op.previousLayers.getOrNull(idx)
                        if (prevLayer != null) {
                            val existingIds = layer.strokes.map { it.id }.toSet()
                            val missing = prevLayer.strokes.filter { it.id !in existingIds }
                            layer.copy(strokes = missing + layer.strokes)
                        } else layer
                    }
                    val updatedLocalLayers = f.localLayers.mapIndexed { idx, layer ->
                        val prevLayer = op.previousLocalLayers.getOrNull(idx)
                        if (prevLayer != null) {
                            val existingIds = layer.strokes.map { it.id }.toSet()
                            val missing = prevLayer.strokes.filter { it.id !in existingIds }
                            layer.copy(strokes = missing + layer.strokes)
                        } else layer
                    }
                    val updatedFrames = state.project.frames.toMutableList()
                    updatedFrames[frameIdx] = f.copy(layers = updatedLayers, localLayers = updatedLocalLayers)
                    val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
                    multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                    syncActiveSymbolSnapshot(state.copy(project = updatedProj))
                }
                if (isCoop) {
                    op.previousLayers.forEachIndexed { idx, prevLayer ->
                        if (prevLayer.strokes.isNotEmpty()) {
                            multiplayerEngine.sendRedoRestoreStrokes(myId, frameIdx, idx, prevLayer.strokes, isLocalLayer = false)
                        }
                    }
                    op.previousLocalLayers.forEachIndexed { idx, prevLayer ->
                        if (prevLayer.strokes.isNotEmpty()) {
                            multiplayerEngine.sendRedoRestoreStrokes(myId, frameIdx, idx, prevLayer.strokes, isLocalLayer = true)
                        }
                    }
                }
            }
            is CanvasOp.FrameSnapshot -> {
                redoStack[redoStack.lastIndex] = CanvasOp.FrameSnapshot(currFrame.id, currFrame)
                _uiState.update { state ->
                    val updatedFrames = state.project.frames.toMutableList()
                    updatedFrames[frameIdx] = op.previousFrame
                    val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
                    multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                    syncActiveSymbolSnapshot(state.copy(project = updatedProj))
                }
            }
        }
        updateUndoRedoAvailability()
    }

    fun redo() {
        bucketFillJob?.cancel()
        NativeRustBridge.cancelFloodFill()
        val stateBefore = _uiState.value
        if (isInCameraOr3DContext(stateBefore)) {
            val selObjId = if (stateBefore.stageSelection.type == StageTargetType.OBJECT_3D) {
                stateBefore.stageSelection.id
            } else {
                stateBefore.project.camera3D.scene3DObjects.firstOrNull()?.id
            }
            val inPaintFlow = stateBefore.studio3DPaintEnabled ||
                stateBefore.isStudio3DUvPaintScreenOpen ||
                stateBefore.isStudio3DUVUnfoldOpen
            if (inPaintFlow && selObjId != null && Studio3DPaintEngine.hasPaintRedoFor(selObjId)) {
                val targetObj = stateBefore.project.camera3D.scene3DObjects.firstOrNull { it.id == selObjId }
                val redoneObj = targetObj?.let { Studio3DPaintEngine.redoPaintTile(it) }
                if (redoneObj != null) {
                    _uiState.update { st ->
                        val cam = st.project.camera3D
                        val nextObjs = cam.scene3DObjects.map { if (it.id == selObjId) redoneObj else it }
                        val updatedProj = st.project.copy(
                            camera3D = cam.copy(scene3DObjects = nextObjs),
                            updatedAt = System.currentTimeMillis()
                        )
                        multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                        st.copy(
                            project = updatedProj,
                            studio3DMeshRevision = st.studio3DMeshRevision + 1,
                            statusMessage = "Pintura 3D refeita."
                        )
                    }
                    scheduleObject3DTexSyncIfCoop(selObjId)
                    updateUndoRedoAvailability()
                    return
                }
            }
            if (camera3DRedoStack.isNotEmpty()) {
                val nextCam = camera3DRedoStack.removeAt(camera3DRedoStack.lastIndex)
                camera3DUndoStack.add(stateBefore.project.camera3D)
                if (camera3DUndoStack.size > maxHistorySize) {
                    camera3DUndoStack.removeAt(0)
                }
                _uiState.update { st ->
                    val safeSel = if (st.stageSelection.type == StageTargetType.OBJECT_3D &&
                        nextCam.scene3DObjects.none { it.id == st.stageSelection.id }
                    ) {
                        StageSelection(StageTargetType.CAMERA, "camera")
                    } else st.stageSelection
                    val updatedProj = st.project.copy(camera3D = nextCam, updatedAt = System.currentTimeMillis())
                    multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                    st.copy(
                        project = updatedProj,
                        stageSelection = safeSel,
                        studio3DMeshRevision = st.studio3DMeshRevision + 1,
                        statusMessage = "Ação 3D refeita."
                    )
                }
                scheduleCamera3DSyncIfCoop(includeTextures = true)
                updateUndoRedoAvailability()
                return
            }
        }
        val frameIdx = stateBefore.currentFrameIndex
        val currFrame = stateBefore.project.frames.getOrNull(frameIdx) ?: return
        val redoStack = perFrameRedoOps[currFrame.id] ?: return
        if (redoStack.isEmpty()) return

        val op = redoStack.removeAt(redoStack.lastIndex)
        val undoStack = perFrameUndoOps.getOrPut(currFrame.id) { mutableListOf() }
        undoStack.add(op)
        if (undoStack.size > maxHistorySize) {
            undoStack.removeAt(0)
        }

        val myId = stateBefore.userAccount.id
        val isCoop = stateBefore.multiplayerRole != com.example.model.MultiplayerRole.NONE

        when (op) {
            is CanvasOp.AddStroke -> {
                _uiState.update { state ->
                    val f = state.project.frames[frameIdx]
                    val updatedFrame = if (op.isLocalLayer && f.localLayers.isNotEmpty()) {
                        val validL = op.layerIndex.coerceIn(0, f.localLayers.lastIndex)
                        val l = f.localLayers[validL]
                        val updatedLayers = f.localLayers.toMutableList()
                        val nextStrokes = if (l.strokes.any { it.id == op.stroke.id }) l.strokes else l.strokes + op.stroke
                        updatedLayers[validL] = l.copy(strokes = nextStrokes)
                        f.copy(localLayers = updatedLayers)
                    } else {
                        val validL = op.layerIndex.coerceIn(0, f.layers.lastIndex)
                        val l = f.layers[validL]
                        val updatedLayers = f.layers.toMutableList()
                        val nextStrokes = if (l.strokes.any { it.id == op.stroke.id }) l.strokes else l.strokes + op.stroke
                        updatedLayers[validL] = l.copy(strokes = nextStrokes)
                        f.copy(layers = updatedLayers)
                    }
                    val updatedFrames = state.project.frames.toMutableList()
                    updatedFrames[frameIdx] = updatedFrame
                    val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
                    multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                    syncActiveSymbolSnapshot(state.copy(project = updatedProj))
                }
                if (isCoop) {
                    multiplayerEngine.sendRedoRestoreStrokes(myId, frameIdx, op.layerIndex, listOf(op.stroke), isLocalLayer = op.isLocalLayer)
                }
            }
            is CanvasOp.RemoveStrokes -> {
                val removeIds = op.removedStrokes.map { it.id }.toSet()
                _uiState.update { state ->
                    val f = state.project.frames[frameIdx]
                    val updatedFrame = if (op.isLocalLayer && f.localLayers.isNotEmpty()) {
                        val validL = op.layerIndex.coerceIn(0, f.localLayers.lastIndex)
                        val l = f.localLayers[validL]
                        val updatedLayers = f.localLayers.toMutableList()
                        updatedLayers[validL] = l.copy(strokes = l.strokes.filter { it.id !in removeIds })
                        f.copy(localLayers = updatedLayers)
                    } else {
                        val validL = op.layerIndex.coerceIn(0, f.layers.lastIndex)
                        val l = f.layers[validL]
                        val updatedLayers = f.layers.toMutableList()
                        updatedLayers[validL] = l.copy(strokes = l.strokes.filter { it.id !in removeIds })
                        f.copy(layers = updatedLayers)
                    }
                    val updatedFrames = state.project.frames.toMutableList()
                    updatedFrames[frameIdx] = updatedFrame
                    val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
                    multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                    syncActiveSymbolSnapshot(state.copy(project = updatedProj))
                }
                if (isCoop) {
                    multiplayerEngine.sendUndoRemoveStrokes(myId, frameIdx, op.layerIndex, removeIds.toList(), isLocalLayer = op.isLocalLayer)
                }
            }
            is CanvasOp.ReplaceStrokes -> {
                val oldIds = op.oldStrokes.map { it.id }.toSet()
                _uiState.update { state ->
                    val f = state.project.frames[frameIdx]
                    val updatedFrame = if (op.isLocalLayer && f.localLayers.isNotEmpty()) {
                        val validL = op.layerIndex.coerceIn(0, f.localLayers.lastIndex)
                        val l = f.localLayers[validL]
                        val filtered = l.strokes.filter { it.id !in oldIds }
                        val existingIds = filtered.map { it.id }.toSet()
                        val restoredNew = op.newStrokes.filter { it.id !in existingIds }
                        val updatedLayers = f.localLayers.toMutableList()
                        updatedLayers[validL] = l.copy(strokes = filtered + restoredNew)
                        f.copy(localLayers = updatedLayers)
                    } else {
                        val validL = op.layerIndex.coerceIn(0, f.layers.lastIndex)
                        val l = f.layers[validL]
                        val filtered = l.strokes.filter { it.id !in oldIds }
                        val existingIds = filtered.map { it.id }.toSet()
                        val restoredNew = op.newStrokes.filter { it.id !in existingIds }
                        val updatedLayers = f.layers.toMutableList()
                        updatedLayers[validL] = l.copy(strokes = filtered + restoredNew)
                        f.copy(layers = updatedLayers)
                    }
                    val updatedFrames = state.project.frames.toMutableList()
                    updatedFrames[frameIdx] = updatedFrame
                    val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
                    multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                    syncActiveSymbolSnapshot(state.copy(project = updatedProj))
                }
                if (isCoop) {
                    multiplayerEngine.sendUndoRemoveStrokes(myId, frameIdx, op.layerIndex, oldIds.toList(), isLocalLayer = op.isLocalLayer)
                    multiplayerEngine.sendRedoRestoreStrokes(myId, frameIdx, op.layerIndex, op.newStrokes, isLocalLayer = op.isLocalLayer)
                }
            }
            is CanvasOp.ClearFrame -> {
                _uiState.update { state ->
                    val f = state.project.frames[frameIdx]
                    val clearedLayers = f.layers.map { it.copy(strokes = emptyList()) }
                    val clearedLocalLayers = f.localLayers.map { it.copy(strokes = emptyList()) }
                    val updatedFrames = state.project.frames.toMutableList()
                    updatedFrames[frameIdx] = f.copy(layers = clearedLayers, localLayers = clearedLocalLayers)
                    val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
                    multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                    syncActiveSymbolSnapshot(state.copy(project = updatedProj))
                }
                if (isCoop) {
                    multiplayerEngine.sendClearFrame(frameIdx)
                }
            }
            is CanvasOp.FrameSnapshot -> {
                undoStack[undoStack.lastIndex] = CanvasOp.FrameSnapshot(currFrame.id, currFrame)
                _uiState.update { state ->
                    val updatedFrames = state.project.frames.toMutableList()
                    updatedFrames[frameIdx] = op.previousFrame
                    val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
                    multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                    syncActiveSymbolSnapshot(state.copy(project = updatedProj))
                }
            }
        }
        updateUndoRedoAvailability()
    }

    private fun updateUndoRedoAvailability() {
        _uiState.update { state ->
            val in3D = isInCameraOr3DContext(state)
            val currFrameId = state.project.frames.getOrNull(state.currentFrameIndex)?.id
            val frameHasUndo = currFrameId != null && (perFrameUndoOps[currFrameId]?.isNotEmpty() == true)
            val frameHasRedo = currFrameId != null && (perFrameRedoOps[currFrameId]?.isNotEmpty() == true)
            val selObjId = if (state.stageSelection.type == StageTargetType.OBJECT_3D) {
                state.stageSelection.id
            } else {
                state.project.camera3D.scene3DObjects.firstOrNull()?.id
            }
            val paintHasUndo = selObjId != null && Studio3DPaintEngine.hasPaintUndoFor(selObjId)
            val paintHasRedo = selObjId != null && Studio3DPaintEngine.hasPaintRedoFor(selObjId)
            val camHasUndo = camera3DUndoStack.isNotEmpty() || paintHasUndo
            val camHasRedo = camera3DRedoStack.isNotEmpty() || paintHasRedo
            state.copy(
                canUndo = if (in3D) (camHasUndo || frameHasUndo) else frameHasUndo,
                canRedo = if (in3D) (camHasRedo || frameHasRedo) else frameHasRedo
            )
        }
    }

    // --- Playback & Animation Loop ---

    fun togglePlayback() {
        if (_uiState.value.isPlaying) {
            pausePlayback()
        } else {
            startPlayback()
        }
    }

    fun startPlayback() {
        playbackJob?.cancel()
        MediaAssetManager.endAudioScrub()
        val initialState = _uiState.value
        val initFps = max(1, initialState.project.fps)
        val initTotalTicks = TimelineTrackEngine.computeTotalTicks(
            initialState.project,
            includeCameraRunway = initialState.project.camera3D.isEnabled || initialState.isCameraTimelineOpen
        )
        val totalDurationMs = ((initTotalTicks.toLong() * 1000L) / initFps).coerceAtLeast(1000L / initFps)
        val rawStartMs = TimelineTrackEngine.tickToTimeMs(initialState.currentTimelineTick, initFps)
        val startMs = if (rawStartMs >= totalDurationMs - (1000L / initFps) && !initialState.isLooping) 0L else rawStartMs

        val audioAsset = initialState.project.mediaAssets.firstOrNull { it.type == "audio" }
        if (audioAsset != null && audioAsset.uriString.isNotBlank()) {
            MediaAssetManager.playAudioTrack(
                filePath = audioAsset.uriString,
                startMs = startMs.toInt(),
                isLooping = initialState.isLooping,
                volumePercent = audioAsset.audioVolumePercent,
                muted = audioAsset.audioMuted
            )
        }

        _uiState.update {
            it.copy(
                isPlaying = true,
                activeScrubTimeMs = null,
                playbackTimeMs = startMs
            )
        }
        playbackJob = viewModelScope.launch {
            var lastWallNs = System.nanoTime()
            var remainderNs = 0L
            var simTimeMs = startMs.coerceIn(0L, totalDurationMs)
            while (isActive && _uiState.value.isPlaying) {
                val curState = _uiState.value
                val fps = max(1, curState.project.fps)
                val smoothCamera = curState.project.camera3D.isEnabled && curState.project.camera3D.autoInterpolate
                val targetStepNs = if (smoothCamera) {
                    16_666_667L
                } else {
                    (1_000_000_000L / fps.toLong()).coerceAtLeast(16_000_000L)
                }
                delay((targetStepNs / 1_000_000L).coerceAtLeast(1L))

                if (!isActive || !_uiState.value.isPlaying) break
                val latest = _uiState.value
                val latestFps = max(1, latest.project.fps)
                val curTotalTicks = TimelineTrackEngine.computeTotalTicks(
                    latest.project,
                    includeCameraRunway = latest.project.camera3D.isEnabled || latest.isCameraTimelineOpen
                )
                val curTotalDurationMs = ((curTotalTicks.toLong() * 1000L) / latestFps).coerceAtLeast(1000L / latestFps)
                if (curTotalTicks <= 1 && !latest.isLooping) {
                    pausePlayback()
                    break
                }

                val nowWallNs = System.nanoTime()
                val elapsedNs = (nowWallNs - lastWallNs).coerceIn(1_000_000L, 120_000_000L) + remainderNs
                lastWallNs = nowWallNs
                val elapsedMs = elapsedNs / 1_000_000L
                remainderNs = elapsedNs % 1_000_000L
                simTimeMs += elapsedMs

                if (simTimeMs >= curTotalDurationMs) {
                    if (!latest.isLooping) {
                        val endTick = (curTotalTicks - 1).coerceAtLeast(0)
                        val endFrame = TimelineTrackEngine.resolvePreferredFrameIndexAtTick(
                            latest.project,
                            latest.activeLayerIndex,
                            endTick,
                            latest.currentFrameIndex
                        )
                        _uiState.update { s ->
                            s.copy(
                                currentTimelineTick = endTick,
                                currentFrameIndex = endFrame,
                                playbackTimeMs = null
                            )
                        }
                        pausePlayback()
                        break
                    } else {
                        simTimeMs %= curTotalDurationMs
                        val loopAudio = latest.project.mediaAssets.firstOrNull { it.type == "audio" }
                        if (loopAudio != null && loopAudio.uriString.isNotBlank()) {
                            MediaAssetManager.seekAudio(0)
                        }
                    }
                }

                val nextTick = TimelineTrackEngine.timeMsToTickFloat(simTimeMs, latestFps)
                    .toInt()
                    .coerceIn(0, (curTotalTicks - 1).coerceAtLeast(0))
                val nextFrame = TimelineTrackEngine.resolvePreferredFrameIndexAtTick(
                    latest.project,
                    latest.activeLayerIndex,
                    nextTick,
                    latest.currentFrameIndex
                )
                if (nextTick != latest.currentTimelineTick ||
                    nextFrame != latest.currentFrameIndex ||
                    simTimeMs != latest.playbackTimeMs
                ) {
                    _uiState.update { s ->
                        s.copy(
                            currentTimelineTick = nextTick,
                            currentFrameIndex = nextFrame,
                            playbackTimeMs = simTimeMs
                        )
                    }
                }
            }
        }
    }

    fun pausePlayback() {
        playbackJob?.cancel()
        MediaAssetManager.pauseAudio()
        MediaAssetManager.endAudioScrub()
        _uiState.update { it.copy(isPlaying = false, activeScrubTimeMs = null, playbackTimeMs = null) }
    }

    fun toggleLoop() {
        _uiState.update { it.copy(isLooping = !it.isLooping) }
    }

    fun setFps(fps: Int) {
        val clamped = fps.coerceIn(1, 120)
        _uiState.update { it.copy(project = it.project.copy(fps = clamped)) }
    }

    fun setResolution(res: ProjectResolution) {
        _uiState.update { it.copy(project = it.project.copy(resolution = res)) }
    }

    fun saveCustomResolution(name: String, width: Int, height: Int): ProjectResolution {
        val safeW = width.coerceIn(128, 4096)
        val safeH = height.coerceIn(128, 4096)
        val cleanName = name.trim().ifBlank { "Personalizada ${safeW}x${safeH}" }
        val customRes = ProjectResolution(
            width = safeW,
            height = safeH,
            name = cleanName,
            isCustom = true
        )
        _uiState.update { state ->
            val currentList = state.preferences.savedCustomResolutions
            val filtered = currentList.filterNot {
                it.width == customRes.width &&
                    it.height == customRes.height &&
                    it.name.equals(customRes.name, ignoreCase = true)
            }
            val updatedList = listOf(customRes) + filtered
            val updatedPrefs = state.preferences.copy(savedCustomResolutions = updatedList)
            appContext?.let { ctx -> PreferencesStorageManager.savePreferences(ctx, updatedPrefs) }
            state.copy(
                preferences = updatedPrefs,
                statusMessage = "Resolução '${customRes.name}' (${safeW}x${safeH}) salva!"
            )
        }
        return customRes
    }

    fun deleteCustomResolution(resolution: ProjectResolution) {
        _uiState.update { state ->
            val updatedList = state.preferences.savedCustomResolutions.filterNot {
                it.width == resolution.width &&
                    it.height == resolution.height &&
                    it.name == resolution.name
            }
            val updatedPrefs = state.preferences.copy(savedCustomResolutions = updatedList)
            appContext?.let { ctx -> PreferencesStorageManager.savePreferences(ctx, updatedPrefs) }
            state.copy(
                preferences = updatedPrefs,
                statusMessage = "Resolução '${resolution.name}' removida."
            )
        }
    }

    fun setProjectName(name: String) {
        val currentId = _uiState.value.project.id
        val unique = ensureUniqueProjectName(name.ifBlank { "Sem Título" }, excludeProjectId = currentId)
        _uiState.update { it.copy(project = it.project.copy(name = unique)) }
    }

    // --- Canvas Zoom & Pan ---

    fun updateTransform(zoomChange: Float, panChangeX: Float, panChangeY: Float, rotationChange: Float = 0f) {
        _uiState.update {
            val newZoom = (it.zoom * zoomChange).coerceIn(0.05f, 50.0f)
            it.copy(
                zoom = newZoom,
                panX = it.panX + panChangeX,
                panY = it.panY + panChangeY,
                rotation = (it.rotation + rotationChange) % 360f
            )
        }
    }

    fun resetCanvasTransform() {
        _uiState.update { it.copy(zoom = 1.0f, panX = 0f, panY = 0f, rotation = 0f) }
    }

    fun resetRotation() {
        _uiState.update { it.copy(rotation = 0f) }
    }

    // --- Reference Image (Timeline Layer vs Floating Window) ---

    fun setReferenceImageUri(uriString: String) {
        _uiState.update { it.copy(pendingReferenceImageUri = uriString) }
    }

    fun dismissReferenceImageChoice() {
        _uiState.update { it.copy(pendingReferenceImageUri = null) }
    }

    private fun persistPickedImageToInternalStorage(
        context: Context,
        uriString: String,
        folderName: String
    ): String {
        return try {
            val dir = java.io.File(context.filesDir, folderName).apply { if (!exists()) mkdirs() }
            val outFile = java.io.File(dir, "img_${UUID.randomUUID()}.png")
            val rawBytes: ByteArray? = when {
                uriString.startsWith("/") -> java.io.File(uriString).takeIf { it.exists() }?.readBytes()
                uriString.startsWith("file://") -> java.io.File(uriString.removePrefix("file://")).takeIf { it.exists() }?.readBytes()
                else -> context.contentResolver.openInputStream(Uri.parse(uriString))?.use { it.readBytes() }
            }
            if (rawBytes != null && rawBytes.isNotEmpty()) {
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
                if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                    var inSample = 1
                    val maxDim = 2048
                    while ((bounds.outWidth / inSample) > maxDim || (bounds.outHeight / inSample) > maxDim) {
                        inSample = inSample shl 1
                    }
                    val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = inSample }
                    val bmp = android.graphics.BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)
                    if (bmp != null) {
                        java.io.FileOutputStream(outFile).use { fos ->
                            bmp.compress(Bitmap.CompressFormat.PNG, 95, fos)
                        }
                        bmp.recycle()
                        return outFile.absolutePath
                    }
                }
            }
            uriString
        } catch (_: Exception) {
            uriString
        }
    }

    fun applyPickedImageAsTimelineLayer(context: Context, uriString: String) {
        _uiState.update { it.copy(pendingReferenceImageUri = null) }
        val commitLayer: (String) -> Unit = { resolvedPath ->
            pushCurrentFrameToUndo()
            _uiState.update { state ->
                val currCount = state.project.frames.firstOrNull()?.layers?.size ?: 0
                val layerName = "Imagem ${currCount + 1}"
                val attachment = LayerImageAttachment(uriString = resolvedPath)
                val updatedFrames = state.project.frames.map { frame ->
                    frame.copy(
                        layers = frame.layers + Layer(
                            name = layerName,
                            imageAttachment = attachment
                        )
                    )
                }
                val currFrame = updatedFrames.getOrNull(state.currentFrameIndex)
                currFrame?.let { perFrameLocalTarget[it.id] = false to 0 }
                val updatedProj = state.project.copy(
                    frames = updatedFrames,
                    updatedAt = System.currentTimeMillis()
                )
                multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                state.copy(
                    project = updatedProj,
                    activeLayerIndex = currCount,
                    activeTargetIsFrameLocalLayer = false,
                    statusMessage = "Imagem adicionada como camada da Timeline!"
                )
            }
            updateUndoRedoAvailability()
        }
        val isLocal = uriString.startsWith("/") || uriString.startsWith("file://")
        if (isLocal) {
            commitLayer(persistPickedImageToInternalStorage(context, uriString, "timeline_images"))
        } else {
            viewModelScope.launch(Dispatchers.IO) {
                val savedPath = persistPickedImageToInternalStorage(context, uriString, "timeline_images")
                withContext(Dispatchers.Main) {
                    commitLayer(savedPath)
                }
            }
        }
    }

    fun updateLayerImageTransform(
        layerIndex: Int,
        offsetXDelta: Float = 0f,
        offsetYDelta: Float = 0f,
        scalePercent: Float? = null,
        rotationDegrees: Float? = null
    ) {
        _uiState.update { state ->
            val updatedFrames = state.project.frames.map { frame ->
                if (layerIndex !in frame.layers.indices) return@map frame
                val target = frame.layers[layerIndex]
                val att = target.imageAttachment ?: return@map frame
                val nextAtt = att.copy(
                    offsetX = (att.offsetX + offsetXDelta).coerceIn(-2f, 2f),
                    offsetY = (att.offsetY + offsetYDelta).coerceIn(-2f, 2f),
                    scalePercent = (scalePercent ?: att.normalizedScaleFactor()).coerceIn(0.1f, 5.0f),
                    rotationDegrees = (rotationDegrees ?: att.rotationDegrees).coerceIn(-360f, 360f)
                )
                val updatedLayers = frame.layers.toMutableList()
                updatedLayers[layerIndex] = target.copy(imageAttachment = nextAtt)
                frame.copy(layers = updatedLayers)
            }
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(project = updatedProj)
        }
    }

    fun setLayerImageOpacity(layerIndex: Int, opacity: Float) {
        val clamped = opacity.coerceIn(0.05f, 1.0f)
        _uiState.update { state ->
            val updatedFrames = state.project.frames.map { frame ->
                if (layerIndex !in frame.layers.indices) return@map frame
                val target = frame.layers[layerIndex]
                val att = target.imageAttachment ?: return@map frame
                val updatedLayers = frame.layers.toMutableList()
                updatedLayers[layerIndex] = target.copy(imageAttachment = att.copy(opacity = clamped))
                frame.copy(layers = updatedLayers)
            }
            state.copy(project = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis()))
        }
    }

    fun resetLayerImageTransform(layerIndex: Int) {
        _uiState.update { state ->
            val updatedFrames = state.project.frames.map { frame ->
                if (layerIndex !in frame.layers.indices) return@map frame
                val target = frame.layers[layerIndex]
                val att = target.imageAttachment ?: return@map frame
                val updatedLayers = frame.layers.toMutableList()
                updatedLayers[layerIndex] = target.copy(
                    imageAttachment = att.copy(
                        scalePercent = 1.0f,
                        rotationDegrees = 0f,
                        offsetX = 0f,
                        offsetY = 0f,
                        opacity = 1.0f
                    )
                )
                frame.copy(layers = updatedLayers)
            }
            state.copy(project = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis()))
        }
    }

    fun applyPickedImageAsFloatingWindow(context: Context, uriString: String) {
        _uiState.update { it.copy(pendingReferenceImageUri = null) }
        val commitFloating: (String) -> Unit = { resolvedPath ->
            _uiState.update {
                it.copy(
                    referenceImage = ReferenceImageState(
                        uriString = resolvedPath,
                        isVisible = true,
                        scale = 1.0f,
                        rotationDegrees = 0f,
                        offsetX = 0f,
                        offsetY = 0f,
                        opacity = 0.85f,
                        isLocked = false,
                        renderAboveCanvas = true
                    ),
                    statusMessage = "Janela de referência aberta em todos os quadros (não sai na exportação)."
                )
            }
        }
        val isLocal = uriString.startsWith("/") || uriString.startsWith("file://")
        if (isLocal) {
            commitFloating(persistPickedImageToInternalStorage(context, uriString, "reference_images"))
        } else {
            viewModelScope.launch(Dispatchers.IO) {
                val savedPath = persistPickedImageToInternalStorage(context, uriString, "reference_images")
                withContext(Dispatchers.Main) {
                    commitFloating(savedPath)
                }
            }
        }
    }

    fun updateFloatingReferenceOffset(dx: Float, dy: Float) {
        _uiState.update { state ->
            val ref = state.referenceImage
            if (!ref.isVisible || ref.isLocked) return@update state
            state.copy(
                referenceImage = ref.copy(
                    offsetX = (ref.offsetX + dx).coerceIn(-1200f, 1200f),
                    offsetY = (ref.offsetY + dy).coerceIn(-1200f, 1200f)
                )
            )
        }
    }

    fun updateFloatingReferenceScale(newScale: Float) {
        _uiState.update { state ->
            val ref = state.referenceImage
            if (!ref.isVisible || ref.isLocked) return@update state
            state.copy(referenceImage = ref.copy(scale = newScale.coerceIn(0.2f, 5.0f)))
        }
    }

    fun rotateFloatingReference(deltaDegrees: Float) {
        _uiState.update { state ->
            val ref = state.referenceImage
            if (!ref.isVisible || ref.isLocked) return@update state
            state.copy(
                referenceImage = ref.copy(
                    rotationDegrees = ((ref.rotationDegrees + deltaDegrees) % 360f)
                )
            )
        }
    }

    fun setFloatingReferenceScaleDirect(scale: Float) {
        _uiState.update { state ->
            val ref = state.referenceImage
            if (!ref.isVisible || ref.isLocked) return@update state
            state.copy(referenceImage = ref.copy(scale = scale.coerceIn(0.2f, 5.0f)))
        }
    }

    fun setFloatingReferenceRotationDirect(degrees: Float) {
        _uiState.update { state ->
            val ref = state.referenceImage
            if (!ref.isVisible || ref.isLocked) return@update state
            state.copy(referenceImage = ref.copy(rotationDegrees = degrees.coerceIn(-180f, 180f)))
        }
    }

    fun setFloatingReferenceOpacity(opacity: Float) {
        _uiState.update { state ->
            val ref = state.referenceImage
            if (!ref.isVisible) return@update state
            state.copy(referenceImage = ref.copy(opacity = opacity.coerceIn(0.08f, 1.0f)))
        }
    }

    fun toggleFloatingReferenceLock() {
        _uiState.update { state ->
            val ref = state.referenceImage
            if (!ref.isVisible) return@update state
            state.copy(referenceImage = ref.copy(isLocked = !ref.isLocked))
        }
    }

    fun toggleFloatingReferenceZOrder() {
        _uiState.update { state ->
            val ref = state.referenceImage
            if (!ref.isVisible) return@update state
            val nextAbove = !ref.renderAboveCanvas
            state.copy(
                referenceImage = ref.copy(renderAboveCanvas = nextAbove),
                statusMessage = if (nextAbove) "Janela flutuante acima do canvas" else "Janela flutuante atrás do canvas"
            )
        }
    }

    fun resetFloatingReferenceTransform() {
        _uiState.update { state ->
            val ref = state.referenceImage
            if (!ref.isVisible) return@update state
            state.copy(
                referenceImage = ref.copy(
                    scale = 1.0f,
                    rotationDegrees = 0f,
                    offsetX = 0f,
                    offsetY = 0f,
                    opacity = 0.85f
                )
            )
        }
    }

    fun clearReferenceImage() {
        _uiState.update { it.copy(referenceImage = ReferenceImageState(), pendingReferenceImageUri = null) }
    }

    // --- Import / Demo ---

    fun loadDemoProject() {
        pausePlayback()
        perFrameUndoOps.clear()
        perFrameRedoOps.clear()
        perFrameLocalTarget.clear()
        val uniqueName = ensureUniqueProjectName("Novo Projeto")
        _uiState.update {
            it.copy(
                project = SampleProjects.createEmptyProject(uniqueName, ProjectResolution.PRESETS[0], 12),
                currentFrameIndex = 0,
                activeLayerIndex = 0,
                activeLocalLayerIndex = 0,
                activeTargetIsFrameLocalLayer = false,
                currentScreen = AppScreen.EDITOR,
                activeDialog = EditorDialog.NONE,
                bezierNodes = emptyList(),
                isBezierClosed = false,
                activeSelection = SelectionRegion(isActive = false)
            )
        }
        updateUndoRedoAvailability()
    }

    fun importProjectFromJson(jsonString: String) {
        try {
            val parsedRaw = FileImportExportManager.projectFromJson(jsonString)
            val uniqueName = ensureUniqueProjectName(parsedRaw.name, excludeProjectId = parsedRaw.id)
            val parsed = parsedRaw.copy(name = uniqueName)
            pausePlayback()
            perFrameUndoOps.clear()
            perFrameRedoOps.clear()
            perFrameLocalTarget.clear()
            _uiState.update {
                it.copy(
                    project = parsed,
                    currentFrameIndex = 0,
                    activeLayerIndex = 0,
                    currentScreen = AppScreen.EDITOR,
                    activeDialog = EditorDialog.NONE,
                    bezierNodes = emptyList(),
                    isBezierClosed = false,
                    activeSelection = SelectionRegion(isActive = false)
                )
            }
            updateUndoRedoAvailability()
        } catch (e: Exception) {
            _uiState.update { it.copy(exportState = ExportState.Error("Erro ao importar projeto: ${e.localizedMessage}")) }
        }
    }

    // --- Exporting ---

    fun setExportCameraCropOnly(enabled: Boolean) {
        _uiState.update { state ->
            val nextSource = if (enabled && state.project.camera3D.isEnabled) {
                ResolutionSource.CAMERA
            } else {
                ResolutionSource.CANVAS
            }
            state.copy(
                exportCameraCropOnly = enabled,
                exportSettings = state.exportSettings.copy(resolutionSource = nextSource)
            )
        }
    }

    fun updateExportSettings(transform: (ExportSettings) -> ExportSettings) {
        _uiState.update { state ->
            val updated = transform(state.exportSettings)
            val syncedCrop = when (updated.resolutionSource) {
                ResolutionSource.CAMERA -> state.project.camera3D.isEnabled
                ResolutionSource.CANVAS -> false
            }
            val safeSource = if (updated.resolutionSource == ResolutionSource.CAMERA && !state.project.camera3D.isEnabled) {
                ResolutionSource.CANVAS
            } else {
                updated.resolutionSource
            }
            state.copy(
                exportCameraCropOnly = syncedCrop,
                exportSettings = updated.copy(resolutionSource = safeSource)
            )
        }
    }

    fun applyExportWebPreset(preset: ExportWebPreset) {
        updateExportSettings { current ->
            ExportParameterCalculator.applyWebPresetPreservingResolution(current, preset)
        }
    }

    fun cancelRenderExport() {
        exportCancelFlag.set(true)
        NativeRustBridge.exportRequestCancel()
        _uiState.update {
            it.copy(
                exportState = ExportState.Progress("Cancelando e liberando recursos nativos...", 0.99f)
            )
        }
    }

    fun startRenderExport(context: Context) {
        if (_uiState.value.isExportRendering) return
        exportRenderJob?.cancel()
        exportCancelFlag = AtomicBoolean(false)
        exportRenderJob = viewModelScope.launch {
            val stateNow = _uiState.value
            val proj = canonicalProject(stateNow)
            val settings = stateNow.exportSettings.copy(
                preferredBackend = stateNow.preferences.videoBackend,
                allowCppFallback = stateNow.preferences.allowCppFallback,
                align16pxForMp4 = stateNow.preferences.enable16pxMp4Alignment
            )
            _uiState.update {
                it.copy(
                    isExportRendering = true,
                    exportFallbackNotice = null,
                    exportState = ExportState.Progress("Preparando exportação...", 0.02f)
                )
            }
            try {
                val outcome = ExportCoordinator.export(
                    context = context,
                    project = proj,
                    settings = settings,
                    cancelFlag = exportCancelFlag
                ) { rp ->
                    _uiState.update {
                        it.copy(
                            exportState = ExportState.Progress(rp.message, rp.fraction),
                            exportFallbackNotice = rp.fallbackNotice ?: it.exportFallbackNotice,
                            nativeRustExportState = NativeModuleManager.rustExportState.value,
                            nativeCppVideoState = NativeModuleManager.cppVideoState.value
                        )
                    }
                }
                when (outcome) {
                    is ExportCoordinator.ExportExecutionOutcome.Success -> {
                        val dimsLabel = "${outcome.resolvedDimensions.outputWidth}x${outcome.resolvedDimensions.outputHeight}"
                        val backendLabel = outcome.backendUsed?.labelPt?.let { " • $it" } ?: ""
                        _uiState.update {
                            it.copy(
                                exportFallbackNotice = outcome.fallbackNotice ?: it.exportFallbackNotice,
                                exportState = ExportState.Success(
                                    message = "Exportado ($dimsLabel$backendLabel)",
                                    filename = outcome.outputFile.name,
                                    filePath = outcome.outputFile.absolutePath,
                                    mimeType = outcome.mimeType
                                )
                            )
                        }
                    }
                    is ExportCoordinator.ExportExecutionOutcome.Failure -> {
                        if (outcome.reason is com.example.model.ExportFailureReason.Cancelled) {
                            _uiState.update {
                                it.copy(
                                    exportState = ExportState.Idle,
                                    statusMessage = "Exportação cancelada."
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(exportState = ExportState.Error(outcome.reason.userMessage))
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(exportState = ExportState.Error("Falha na exportação: ${e.localizedMessage ?: e.javaClass.simpleName}"))
                }
            } finally {
                _uiState.update {
                    it.copy(
                        isExportRendering = false,
                        nativeRustExportState = NativeModuleManager.rustExportState.value,
                        nativeCppVideoState = NativeModuleManager.cppVideoState.value
                    )
                }
            }
        }
    }

    private fun renderExportFrameBitmap(
        proj: AnimationProject,
        frame: Frame,
        frameIndex: Int,
        outW: Int,
        outH: Int,
        cropToCamera: Boolean,
        tickFloat: Float = frameIndex.toFloat()
    ): Bitmap {
        val useCam = cropToCamera && proj.camera3D.isEnabled
        val has3DObjects = proj.camera3D.scene3DObjects.any { it.isVisible && it.meshAssetPath.isNotBlank() }
        val smoothFilter = proj.renderEnhancement.antiAliasing != AntiAliasingMode.NONE
        if (useCam || has3DObjects || proj.camera3D.postEffects.hasAnyEffect() || proj.canvasBackground.show3DInCanvas) {
            val bmp = KodanimaBitmapPool.acquire(outW, outH, Bitmap.Config.ARGB_8888, android.graphics.Color.TRANSPARENT)
            Camera3DEngine.renderFrameWithCameraAndEffects(
                frame = frame,
                settings = proj.camera3D,
                frameIndex = frameIndex,
                projectWidth = proj.resolution.width,
                projectHeight = proj.resolution.height,
                targetBitmap = bmp,
                cropToCamera = useCam,
                background = proj.canvasBackground,
                renderTransparentAsSky = false,
                tickFloat = tickFloat,
                fps = proj.fps,
                project = proj,
                applyFilterSmoothing = smoothFilter
            )
            return bmp
        }
        return KodanimaGraphicsEngine.renderFrameToBitmap(
            frame = frame,
            width = outW,
            height = outH,
            background = proj.canvasBackground,
            project = proj,
            tickFloat = tickFloat,
            applyFilterSmoothing = smoothFilter
        )
    }

    fun exportToGif(context: Context) {
        updateExportSettings {
            it.copy(
                container = ExportContainer.GIF,
                webPreset = ExportWebPreset.NONE
            )
        }
        startRenderExport(context)
    }

    fun exportToSpriteSheet(context: Context) {
        viewModelScope.launch {
            _uiState.update { it.copy(exportState = ExportState.Progress("Gerando Sprite Sheet...", 0.3f)) }
            try {
                val stateNow = _uiState.value
                val proj = canonicalProject(stateNow)
                val cropToCam = stateNow.exportCameraCropOnly && proj.camera3D.isEnabled
                val has3DObjects = proj.camera3D.scene3DObjects.any { it.isVisible && it.meshAssetPath.isNotBlank() }
                val baseW = proj.renderEnhancement.width.takeIf { it >= 160 }
                    ?: (if (cropToCam) proj.camera3D.captureWidth else proj.resolution.width)
                val baseH = proj.renderEnhancement.height.takeIf { it >= 160 }
                    ?: (if (cropToCam) proj.camera3D.captureHeight else proj.resolution.height)
                val cellW = min(384, baseW).coerceAtLeast(32)
                val cellH = ((cellW.toLong() * baseH) / baseW.coerceAtLeast(1)).toInt().coerceAtLeast(32)

                val pngBytes = withContext(KodanimaDispatchers.backgroundRender) {
                    var sheetBmp: Bitmap? = null
                    try {
                        sheetBmp = if (!cropToCam && !has3DObjects && !proj.camera3D.postEffects.hasAnyEffect() && !proj.canvasBackground.show3DInCanvas && proj.symbolInstances.isEmpty()) {
                            KodanimaGraphicsEngine.generateSpriteSheet(
                                proj.frames,
                                cellW,
                                cellH,
                                columns = 4,
                                background = proj.canvasBackground
                            )
                        } else {
                            val cols = 4
                            val rows = ((proj.frames.size + cols - 1) / cols).coerceAtLeast(1)
                            val bmp = Bitmap.createBitmap(cellW * cols, cellH * rows, Bitmap.Config.ARGB_8888)
                            val c = android.graphics.Canvas(bmp)
                            if (proj.canvasBackground.style == CanvasBackgroundStyle.TRANSPARENTE && !proj.canvasBackground.show3DInCanvas) {
                                c.drawColor(android.graphics.Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
                            } else {
                                c.drawColor(proj.canvasBackground.primaryColor.toInt())
                            }
                            for (i in proj.frames.indices) {
                                val cellBmp = renderExportFrameBitmap(proj, proj.frames[i], i, cellW, cellH, cropToCam, i.toFloat())
                                val col = i % cols
                                val row = i / cols
                                c.drawBitmap(cellBmp, (col * cellW).toFloat(), (row * cellH).toFloat(), null)
                                KodanimaBitmapPool.release(cellBmp)
                            }
                            bmp
                        }
                        val out = ByteArrayOutputStream()
                        sheetBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                        out.toByteArray()
                    } finally {
                        if (sheetBmp != null && !sheetBmp.isRecycled) sheetBmp.recycle()
                    }
                }

                val safeName = proj.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "kodanima" }
                val filename = "${safeName}_spritesheet.png"
                val outFile = withContext(Dispatchers.IO) {
                    FileImportExportManager.writeExportBytesToCache(context, filename, pngBytes)
                }

                _uiState.update {
                    it.copy(
                        exportState = ExportState.Success(
                            message = "Sprite Sheet renderizada com sucesso!",
                            filename = filename,
                            filePath = outFile.absolutePath,
                            mimeType = "image/png"
                        )
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(exportState = ExportState.Error("Falha ao exportar Sprite Sheet: ${e.localizedMessage}")) }
            }
        }
    }

    fun exportCurrentFramePng(context: Context) {
        viewModelScope.launch {
            _uiState.update { it.copy(exportState = ExportState.Progress("Renderizando quadro PNG...", 0.35f)) }
            try {
                val stateNow = _uiState.value
                val proj = canonicalProject(stateNow)
                val frameIdx = (if (stateNow.symbolEditStack.isEmpty()) stateNow.currentFrameIndex else stateNow.symbolEditStack.first().parentFrameIndex)
                    .coerceIn(0, (proj.frames.size - 1).coerceAtLeast(0))
                val tick = if (stateNow.symbolEditStack.isEmpty()) stateNow.currentTimelineTick else stateNow.symbolEditStack.first().parentTimelineTick
                val curr = TimelineTrackEngine.composeFrameAtTick(proj, tick, stateNow.activeLayerIndex, frameIdx)
                val cropToCam = stateNow.exportCameraCropOnly && proj.camera3D.isEnabled
                val outW = proj.renderEnhancement.width.takeIf { it >= 160 }
                    ?: (if (cropToCam) proj.camera3D.captureWidth else proj.resolution.width)
                val outH = proj.renderEnhancement.height.takeIf { it >= 160 }
                    ?: (if (cropToCam) proj.camera3D.captureHeight else proj.resolution.height)
                val aaMode = proj.renderEnhancement.antiAliasing
                val pngBytes = withContext(KodanimaDispatchers.backgroundRender) {
                    var bmp: Bitmap? = null
                    var aaBmp: Bitmap? = null
                    try {
                        bmp = renderExportFrameBitmap(proj, curr, frameIdx, outW, outH, cropToCam, tick.toFloat())
                        aaBmp = if (aaMode != AntiAliasingMode.NONE) {
                            RenderEnhancementEngine.applyAntiAliasing(bmp, null, aaMode)
                        } else bmp
                        val out = ByteArrayOutputStream()
                        aaBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                        out.toByteArray()
                    } finally {
                        if (aaBmp != null && aaBmp !== bmp) KodanimaBitmapPool.release(aaBmp)
                        KodanimaBitmapPool.release(bmp)
                    }
                }

                val safeName = proj.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "kodanima" }
                val filename = "${safeName}_frame_${frameIdx + 1}.png"
                val outFile = withContext(Dispatchers.IO) {
                    FileImportExportManager.writeExportBytesToCache(context, filename, pngBytes)
                }

                _uiState.update {
                    it.copy(
                        exportState = ExportState.Success(
                            message = "Quadro atual renderizado em PNG!",
                            filename = filename,
                            filePath = outFile.absolutePath,
                            mimeType = "image/png"
                        )
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(exportState = ExportState.Error("Falha ao exportar PNG: ${e.localizedMessage}")) }
            }
        }
    }

    fun exportToMp4(context: Context) {
        updateExportSettings {
            it.copy(
                container = ExportContainer.MP4,
                codec = if (it.codec in ExportContainer.MP4.supportedCodecs) it.codec else ExportCodec.H264,
                webPreset = ExportWebPreset.NONE
            )
        }
        startRenderExport(context)
    }

    fun exportToMov(context: Context) {
        updateExportSettings {
            it.copy(
                container = ExportContainer.MOV,
                codec = if (it.codec in ExportContainer.MOV.supportedCodecs) it.codec else ExportCodec.H264,
                webPreset = ExportWebPreset.NONE
            )
        }
        startRenderExport(context)
    }

    fun exportToWebm(context: Context) {
        updateExportSettings {
            it.copy(
                container = ExportContainer.WEBM,
                codec = if (it.codec in ExportContainer.WEBM.supportedCodecs) it.codec else ExportCodec.VP9,
                webPreset = ExportWebPreset.NONE
            )
        }
        startRenderExport(context)
    }

    fun exportFramePackZip(context: Context, asTiff: Boolean = false) {
        viewModelScope.launch {
            val fmtLabel = if (asTiff) "TIFF" else "PNG"
            _uiState.update { it.copy(exportState = ExportState.Progress("Gerando pacote de quadros $fmtLabel...", 0.05f)) }
            try {
                val stateNow = _uiState.value
                val proj = canonicalProject(stateNow)
                val file = com.example.engine.AndroidVideoRenderer.exportFramePackZip(
                    context = context,
                    project = proj,
                    cropToCamera = stateNow.exportCameraCropOnly,
                    asTiff = asTiff,
                    enhancement = proj.renderEnhancement
                ) { progress, message ->
                    _uiState.update { it.copy(exportState = ExportState.Progress(message, progress)) }
                }
                _uiState.update {
                    it.copy(
                        exportState = ExportState.Success(
                            message = "Pacote de quadros $fmtLabel gerado em ZIP!",
                            filename = file.name,
                            filePath = file.absolutePath,
                            mimeType = "application/zip"
                        )
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(exportState = ExportState.Error("Falha ao exportar pacote ZIP: ${e.localizedMessage}")) }
            }
        }
    }

    // --- Special Media Tracks (Audio & Video/GIF) ---

    fun addAudioTrack(name: String, uriString: String, durationSec: Double = 0.0) {
        val calculatedDuration = if (durationSec > 0.0) durationSec else (_uiState.value.project.frames.size.toDouble() / _uiState.value.project.fps)
        val asset = com.example.model.SpecialMediaAsset(
            name = name,
            uriString = uriString,
            type = "audio",
            startSeconds = 0.0,
            durationSeconds = calculatedDuration,
            audioVolumePercent = 100,
            waveformPeaks = listOf(0.15f, 0.45f, 0.8f, 0.95f, 0.6f, 0.85f, 0.5f, 0.75f, 0.9f, 0.35f, 0.7f, 0.5f)
        )
        _uiState.update {
            it.copy(project = it.project.copy(mediaAssets = it.project.mediaAssets + asset))
        }
    }

    fun addVideoTrack(name: String, uriString: String, durationSec: Double = 0.0) {
        val calculatedDuration = if (durationSec > 0.0) durationSec else (_uiState.value.project.frames.size.toDouble() / _uiState.value.project.fps)
        val asset = com.example.model.SpecialMediaAsset(
            name = name,
            uriString = uriString,
            type = "video",
            startSeconds = 0.0,
            durationSeconds = calculatedDuration,
            opacityPercent = 50,
            scalePercent = 100.0
        )
        _uiState.update {
            it.copy(project = it.project.copy(mediaAssets = it.project.mediaAssets + asset))
        }
    }

    fun toggleAudioMute(assetId: String) {
        _uiState.update { state ->
            var targetAsset: com.example.model.SpecialMediaAsset? = null
            val updated = state.project.mediaAssets.map {
                if (it.id == assetId) {
                    val toggled = it.copy(audioMuted = !it.audioMuted)
                    targetAsset = toggled
                    toggled
                } else it
            }
            targetAsset?.let { MediaAssetManager.updateAudioVolume(it.audioVolumePercent, it.audioMuted) }
            state.copy(project = state.project.copy(mediaAssets = updated))
        }
    }

    fun setAudioVolume(assetId: String, volume: Int) {
        _uiState.update { state ->
            var targetAsset: com.example.model.SpecialMediaAsset? = null
            val updated = state.project.mediaAssets.map {
                if (it.id == assetId) {
                    val changed = it.copy(audioVolumePercent = volume.coerceIn(0, 100))
                    targetAsset = changed
                    changed
                } else it
            }
            targetAsset?.let { MediaAssetManager.updateAudioVolume(it.audioVolumePercent, it.audioMuted) }
            state.copy(project = state.project.copy(mediaAssets = updated))
        }
    }

    fun setVideoOpacity(assetId: String, opacity: Int) {
        _uiState.update { state ->
            val updated = state.project.mediaAssets.map {
                if (it.id == assetId) it.copy(opacityPercent = opacity.coerceIn(0, 100)) else it
            }
            state.copy(project = state.project.copy(mediaAssets = updated))
        }
    }

    fun toggleVideoTransformMode() {
        _uiState.update { state ->
            val hasVideo = state.project.mediaAssets.any { it.type == "video" || it.type == "gif" }
            if (!hasVideo && !state.isVideoTransformMode) {
                state.copy(statusMessage = "Importe um vídeo/GIF primeiro para transformar no canvas.")
            } else {
                state.copy(isVideoTransformMode = !state.isVideoTransformMode)
            }
        }
    }

    fun setVideoTransformMode(enabled: Boolean) {
        _uiState.update { it.copy(isVideoTransformMode = enabled) }
    }

    fun moveVideoAsset(assetId: String, dx: Double, dy: Double) {
        _uiState.update { state ->
            val updated = state.project.mediaAssets.map {
                if (it.id == assetId) it.copy(offsetX = it.offsetX + dx, offsetY = it.offsetY + dy) else it
            }
            state.copy(project = state.project.copy(mediaAssets = updated))
        }
    }

    fun scaleVideoAsset(assetId: String, factor: Double) {
        _uiState.update { state ->
            val updated = state.project.mediaAssets.map {
                if (it.id == assetId) it.copy(scalePercent = (it.scalePercent * factor).coerceIn(10.0, 500.0)) else it
            }
            state.copy(project = state.project.copy(mediaAssets = updated))
        }
    }

    fun rotateVideoAsset(assetId: String, degreesDelta: Double) {
        _uiState.update { state ->
            val updated = state.project.mediaAssets.map {
                if (it.id == assetId) it.copy(rotationDegrees = (it.rotationDegrees + degreesDelta) % 360.0) else it
            }
            state.copy(project = state.project.copy(mediaAssets = updated))
        }
    }

    fun updateVideoAssetTransform(assetId: String, dx: Double, dy: Double, zoomFactor: Double, degreesDelta: Double) {
        _uiState.update { state ->
            val updated = state.project.mediaAssets.map {
                if (it.id == assetId) {
                    it.copy(
                        offsetX = it.offsetX + dx,
                        offsetY = it.offsetY + dy,
                        scalePercent = (it.scalePercent * zoomFactor).coerceIn(10.0, 500.0),
                        rotationDegrees = (it.rotationDegrees + degreesDelta) % 360.0
                    )
                } else it
            }
            state.copy(project = state.project.copy(mediaAssets = updated))
        }
    }

    fun resetVideoTransform(assetId: String) {
        _uiState.update { state ->
            val updated = state.project.mediaAssets.map {
                if (it.id == assetId) {
                    it.copy(scalePercent = 100.0, rotationDegrees = 0.0, offsetX = 0.0, offsetY = 0.0)
                } else it
            }
            state.copy(project = state.project.copy(mediaAssets = updated))
        }
    }

    fun selectLayer(index: Int) = setActiveLayer(index)
    fun deleteLayer(index: Int) = deleteActiveLayer()

    fun moveLayerUp(layerIndex: Int) {
        // layers[0] renders at the bottom (background) and layers.lastIndex renders on top (foreground).
        // Moving "up" visually shifts the layer toward foreground (layerIndex + 1).
        val currLayers = _uiState.value.project.frames.firstOrNull()?.layers ?: emptyList()
        if (layerIndex !in 0 until (currLayers.size - 1)) return
        val targetIdx = layerIndex + 1
        pushCurrentFrameToUndo()
        _uiState.update { state ->
            val updatedFrames = state.project.frames.map { frame ->
                if (layerIndex in frame.layers.indices && targetIdx in frame.layers.indices) {
                    val list = frame.layers.toMutableList()
                    val item = list.removeAt(layerIndex)
                    list.add(targetIdx, item)
                    frame.copy(layers = list)
                } else frame
            }
            val nextActive = when (state.activeLayerIndex) {
                layerIndex -> targetIdx
                targetIdx -> layerIndex
                else -> state.activeLayerIndex
            }
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                activeLayerIndex = nextActive
            )
        }
        updateUndoRedoAvailability()
        if (_uiState.value.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
            multiplayerEngine.sendMoveLayer(layerIndex, targetIdx)
        }
    }

    fun moveLayerDown(layerIndex: Int) {
        // Moving "down" visually shifts the layer toward background (layerIndex - 1).
        val currLayers = _uiState.value.project.frames.firstOrNull()?.layers ?: emptyList()
        if (layerIndex <= 0 || layerIndex >= currLayers.size) return
        val targetIdx = layerIndex - 1
        pushCurrentFrameToUndo()
        _uiState.update { state ->
            val updatedFrames = state.project.frames.map { frame ->
                if (layerIndex in frame.layers.indices && targetIdx in frame.layers.indices) {
                    val list = frame.layers.toMutableList()
                    val item = list.removeAt(layerIndex)
                    list.add(targetIdx, item)
                    frame.copy(layers = list)
                } else frame
            }
            val nextActive = when (state.activeLayerIndex) {
                layerIndex -> targetIdx
                targetIdx -> layerIndex
                else -> state.activeLayerIndex
            }
            val updatedProj = state.project.copy(frames = updatedFrames, updatedAt = System.currentTimeMillis())
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                project = updatedProj,
                activeLayerIndex = nextActive
            )
        }
        updateUndoRedoAvailability()
        if (_uiState.value.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
            multiplayerEngine.sendMoveLayer(layerIndex, targetIdx)
        }
    }

    fun selectFrame(index: Int) = goToFrame(index)
    fun addNewFrame() = addFrame()

    fun insertFrameAtCurrentPosition() {
        pushCurrentFrameToUndo()
        _uiState.update { state ->
            saveCurrentFrameTargetPreference(state)
            val currFrame = state.project.frames.getOrNull(state.currentFrameIndex) ?: return@update state
            val hasDecoupledTiming = state.project.frames.any { f ->
                f.layers.any { it.celHoldTicks != null || it.celStartTick != null }
            }
            val newFrame = Frame(
                layers = currFrame.layers.mapIndexed { idx, l ->
                    l.copy(
                        id = UUID.randomUUID().toString(),
                        strokes = emptyList(),
                        celHoldTicks = if (hasDecoupledTiming) (if (idx == state.activeLayerIndex) 1 else 0) else null,
                        celStartTick = null
                    )
                }
            )
            val updated = state.project.frames.toMutableList()
            val insertIdx = (state.currentFrameIndex + 1).coerceAtMost(updated.size)
            updated.add(insertIdx, newFrame)
            val updatedProj = state.project.copy(frames = updated, updatedAt = System.currentTimeMillis())
            val nextTick = TimelineTrackEngine.computeCelStartTick(updatedProj, state.activeLayerIndex, insertIdx)
            state.copy(
                project = updatedProj,
                currentFrameIndex = insertIdx,
                currentTimelineTick = nextTick,
                activeLocalLayerIndex = 0,
                activeTargetIsFrameLocalLayer = false
            )
        }
        updateUndoRedoAvailability()
    }

    fun setProjectFps(fps: Int) {
        _uiState.update { it.copy(project = it.project.copy(fps = fps.coerceIn(1, 120))) }
    }

    fun setProjectResolution(resolution: ProjectResolution) {
        _uiState.update {
            it.copy(
                project = it.project.copy(
                    resolution = resolution,
                    camera3D = it.project.camera3D.copy(
                        captureWidth = resolution.width,
                        captureHeight = resolution.height
                    )
                )
            )
        }
    }

    fun setOnionSkinOpacity(opacity: Float) {
        val clamped = opacity.coerceIn(0.05f, 1.0f)
        _uiState.update {
            it.copy(project = it.project.copy(onionSkin = it.project.onionSkin.copy(opacity = clamped)))
        }
    }

    fun setOnionSkinSettings(settings: OnionSkinSettings) {
        _uiState.update {
            it.copy(project = it.project.copy(onionSkin = settings))
        }
    }

    fun toggleOnionLampMode(enabled: Boolean? = null) {
        _uiState.update { state ->
            val cur = state.project.onionSkin
            val nextLamp = enabled ?: !cur.isLampModeEnabled
            // Clear temporary ghost offsets automatically when Lamp Mode is switched OFF
            val nextOnion = cur.copy(
                isLampModeEnabled = nextLamp,
                ghostOffsets = if (nextLamp) cur.ghostOffsets else emptyMap()
            )
            state.copy(project = state.project.copy(onionSkin = nextOnion))
        }
    }

    fun updateOnionGhostTransform(
        stepKey: Int,
        dx: Float = 0f,
        dy: Float = 0f,
        dRotDeg: Float = 0f,
        scaleFactor: Float = 1f
    ) {
        _uiState.update { state ->
            val cur = state.project.onionSkin
            if (!cur.isLampModeEnabled) return@update state
            val existing = cur.ghostOffsets[stepKey] ?: OnionGhostTransform()
            val updated = existing.copy(
                offsetX = existing.offsetX + dx,
                offsetY = existing.offsetY + dy,
                rotationDeg = (existing.rotationDeg + dRotDeg) % 360f,
                scale = (existing.scale * scaleFactor).coerceIn(0.2f, 5f)
            )
            val nextMap = cur.ghostOffsets.toMutableMap().apply { put(stepKey, updated) }
            state.copy(project = state.project.copy(onionSkin = cur.copy(ghostOffsets = nextMap)))
        }
    }

    fun resetOnionGhostTransforms() {
        _uiState.update { state ->
            val cur = state.project.onionSkin
            state.copy(project = state.project.copy(onionSkin = cur.copy(ghostOffsets = emptyMap())))
        }
    }

    fun setOnionPrevNextCounts(prevCount: Int, nextCount: Int) {
        _uiState.update { state ->
            val cur = state.project.onionSkin
            state.copy(
                project = state.project.copy(
                    onionSkin = cur.copy(
                        prevFramesCount = prevCount.coerceIn(0, 5),
                        nextFramesCount = nextCount.coerceIn(0, 5)
                    )
                )
            )
        }
    }

    fun setOnionGradualOpacity(gradual: Boolean) {
        _uiState.update { state ->
            val cur = state.project.onionSkin
            state.copy(project = state.project.copy(onionSkin = cur.copy(gradualOpacity = gradual)))
        }
    }

    fun setOnionIndividualOpacity(isPrev: Boolean, stepIndex: Int, alpha: Float) {
        _uiState.update { state ->
            val cur = state.project.onionSkin
            val clamped = alpha.coerceIn(0.05f, 1.0f)
            val baseList = (if (isPrev) cur.prevIndividualOpacities else cur.nextIndividualOpacities).toMutableList()
            while (baseList.size <= stepIndex.coerceIn(0, 4)) {
                baseList.add(0.25f)
            }
            baseList[stepIndex.coerceIn(0, 4)] = clamped
            val nextOnion = if (isPrev) {
                cur.copy(prevIndividualOpacities = baseList)
            } else {
                cur.copy(nextIndividualOpacities = baseList)
            }
            state.copy(project = state.project.copy(onionSkin = nextOnion))
        }
    }

    fun importAudioFile(context: Context, uri: Uri) {
        _uiState.update { it.copy(statusMessage = "Processando forma de onda do áudio...") }
        viewModelScope.launch {
            val bundle = withContext(Dispatchers.IO) {
                MediaAssetManager.importMediaBundle(context, uri, "audio")
            }
            val asset = bundle?.primaryAsset
            if (asset != null) {
                MediaAssetManager.stopAudio()
                _uiState.update { state ->
                    val filtered = state.project.mediaAssets.filter { it.type != "audio" }
                    state.copy(
                        project = state.project.copy(mediaAssets = filtered + asset, updatedAt = System.currentTimeMillis()),
                        statusMessage = "Áudio '${asset.name}' importado (${asset.waveformPeaks.size} picos)!"
                    )
                }
            } else {
                _uiState.update { it.copy(statusMessage = "Não foi possível importar o arquivo de áudio.") }
            }
        }
    }

    fun importVideoFile(context: Context, uri: Uri) {
        _uiState.update { it.copy(statusMessage = "Importando vídeo e extraindo áudio...") }
        viewModelScope.launch {
            val bundle = withContext(Dispatchers.IO) {
                MediaAssetManager.importMediaBundle(context, uri, "video")
            }
            val visualAsset = bundle?.primaryAsset
            if (visualAsset != null) {
                MediaAssetManager.releaseVideoDecoder()
                if (bundle.extractedAudioAsset != null) {
                    MediaAssetManager.stopAudio()
                }
                _uiState.update { state ->
                    var nextAssets = state.project.mediaAssets.filter { it.type != "video" && it.type != "gif" }
                    nextAssets = nextAssets + visualAsset
                    val extractedAudio = bundle.extractedAudioAsset
                    if (extractedAudio != null) {
                        nextAssets = nextAssets.filter { it.type != "audio" } + extractedAudio
                    }
                    state.copy(
                        project = state.project.copy(mediaAssets = nextAssets, updatedAt = System.currentTimeMillis()),
                        statusMessage = if (extractedAudio != null) {
                            "Vídeo '${visualAsset.name}' + áudio separado adicionados!"
                        } else {
                            "Vídeo '${visualAsset.name}' adicionado ao canvas!"
                        }
                    )
                }
            } else {
                _uiState.update { it.copy(statusMessage = "Não foi possível importar o arquivo de vídeo.") }
            }
        }
    }

    fun importAudioUri(uriString: String) {
        val asset = com.example.model.SpecialMediaAsset(
            name = "Áudio da Timeline",
            uriString = uriString,
            type = "audio"
        )
        _uiState.update {
            val filtered = it.project.mediaAssets.filter { a -> a.type != "audio" }
            it.copy(project = it.project.copy(mediaAssets = filtered + asset))
        }
    }

    fun setAllFramesHoldDuration(holdCount: Int) {
        _uiState.update { state ->
            val updatedFrames = state.project.frames.map { it.copy(holdFrames = holdCount.coerceIn(1, 120)) }
            state.copy(project = state.project.copy(frames = updatedFrames))
        }
    }

    fun setVirtualCursorEnabled(enabled: Boolean) {
        updatePreferences { it.copy(tabletSettings = it.tabletSettings.copy(enableVirtualCursor = enabled)) }
    }

    fun setCustomCursorPath(path: String?) {
        updatePreferences { it.copy(tabletSettings = it.tabletSettings.copy(customCursorPath = path)) }
        viewModelScope.launch(Dispatchers.IO) {
            val cursorB64 = CursorHelper.encodeCursorFileToBase64(path)
            val updatedAcc = _uiState.value.userAccount.copy(customCursorBase64 = cursorB64)
            appContext?.let { PreferencesStorageManager.saveUserAccount(it, updatedAcc) }
            multiplayerEngine.updateLocalUser(updatedAcc)
            withContext(Dispatchers.Main) {
                _uiState.update { it.copy(userAccount = updatedAcc) }
            }
            multiplayerEngine.sendCursorIconUpdate(updatedAcc)
        }
    }

    fun setInvertX(invert: Boolean) {
        updatePreferences { it.copy(tabletSettings = it.tabletSettings.copy(invertX = invert)) }
    }

    fun setInvertY(invert: Boolean) {
        updatePreferences { it.copy(tabletSettings = it.tabletSettings.copy(invertY = invert)) }
    }

    fun setPressureMode(mode: PressureMode, customLevels: Int = 8192) {
        updatePreferences {
            it.copy(
                tabletSettings = it.tabletSettings.copy(
                    pressureMode = mode,
                    customPressureLevels = customLevels
                )
            )
        }
    }

    fun setPressureCurve(curve: PressureCurve) {
        updatePreferences { it.copy(tabletSettings = it.tabletSettings.copy(pressureCurve = curve)) }
    }

    fun exportSingleFrame(context: Context, frameIndex: Int) {
        viewModelScope.launch {
            try {
                val proj = canonicalProject(_uiState.value)
                val clamped = frameIndex.coerceIn(0, proj.frames.size - 1)
                val curr = proj.frames[clamped]
                val pngBytes = withContext(KodanimaDispatchers.backgroundRender) {
                    var bmp: Bitmap? = null
                    try {
                        bmp = KodanimaGraphicsEngine.renderFrameToBitmap(
                            curr,
                            proj.resolution.width,
                            proj.resolution.height,
                            android.graphics.Color.WHITE,
                            project = proj,
                            tickFloat = clamped.toFloat()
                        )
                        val out = ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                        out.toByteArray()
                    } finally {
                        KodanimaBitmapPool.release(bmp)
                    }
                }

                val safeName = proj.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "kodanima" }
                val filename = "${safeName}_quadro_${clamped + 1}.png"
                val outFile = withContext(Dispatchers.IO) {
                    FileImportExportManager.writeExportBytesToCache(context, filename, pngBytes)
                }

                _uiState.update {
                    it.copy(
                        exportState = ExportState.Success(
                            message = "Quadro ${clamped + 1} renderizado em PNG!",
                            filename = filename,
                            filePath = outFile.absolutePath,
                            mimeType = "image/png"
                        )
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(exportState = ExportState.Error("Falha ao exportar quadro: ${e.localizedMessage}")) }
            }
        }
    }

    fun exportProjectToJson(context: Context) = exportProjectFile(context)

    fun updateSpecialAssetScale(assetId: String, scalePercent: Double) {
        _uiState.update { state ->
            val updated = state.project.mediaAssets.map {
                if (it.id == assetId) it.copy(scalePercent = scalePercent) else it
            }
            state.copy(project = state.project.copy(mediaAssets = updated))
        }
    }

    fun updateSpecialAssetOpacity(assetId: String, opacity: Double) {
        _uiState.update { state ->
            val updated = state.project.mediaAssets.map {
                if (it.id == assetId) it.copy(opacityPercent = (opacity * 100).toInt()) else it
            }
            state.copy(project = state.project.copy(mediaAssets = updated))
        }
    }

    fun resetSpecialAssetTransform(assetId: String) {
        resetVideoTransform(assetId)
    }

    fun deleteMediaAsset(assetId: String) {
        val asset = _uiState.value.project.mediaAssets.firstOrNull { it.id == assetId }
        if (asset != null) {
            MediaAssetManager.deleteMediaFile(asset.uriString)
        }
        _uiState.update { state ->
            val updated = state.project.mediaAssets.filter { it.id != assetId }
            val stillHasVideo = updated.any { it.type == "video" || it.type == "gif" }
            state.copy(
                project = state.project.copy(mediaAssets = updated),
                isVideoTransformMode = if (!stillHasVideo) false else state.isVideoTransformMode
            )
        }
    }

    fun exportProjectFile(context: Context) {
        viewModelScope.launch {
            try {
                val proj = canonicalProject(_uiState.value)
                val safeName = proj.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "kodanima" }
                val filename = "$safeName.kodanima"
                val outFile = withContext(Dispatchers.IO) {
                    val jsonString = FileImportExportManager.projectToJson(proj)
                    FileImportExportManager.writeExportBytesToCache(
                        context,
                        filename,
                        jsonString.toByteArray(Charsets.UTF_8)
                    )
                }

                _uiState.update {
                    it.copy(
                        exportState = ExportState.Success(
                            message = "Projeto Kodanima preparado!",
                            filename = filename,
                            filePath = outFile.absolutePath,
                            mimeType = "application/json"
                        )
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(exportState = ExportState.Error("Falha ao exportar projeto: ${e.localizedMessage}")) }
            }
        }
    }

    fun applyRenderEnhancement(
        width: Int,
        height: Int,
        antiAliasing: AntiAliasingMode,
        fpsInterpolationEnabled: Boolean,
        targetFps: Int = 24
    ) {
        val w = width.coerceIn(160, 4096)
        val h = height.coerceIn(160, 4096)
        val fps = targetFps.coerceIn(12, 60)
        _uiState.update { state ->
            val updatedProj = state.project.copy(
                renderEnhancement = RenderEnhancementSettings(
                    width = w,
                    height = h,
                    antiAliasing = antiAliasing,
                    fpsInterpolationEnabled = fpsInterpolationEnabled,
                    targetFps = fps
                ),
                updatedAt = System.currentTimeMillis()
            )
            val useCustomScale = w != updatedProj.resolution.width || h != updatedProj.resolution.height
            state.copy(
                project = updatedProj,
                exportSettings = state.exportSettings.copy(
                    fpsInterpolationEnabled = fpsInterpolationEnabled,
                    fpsOverride = if (fpsInterpolationEnabled) fps else state.exportSettings.fpsOverride,
                    filters = state.exportSettings.filters.copy(
                        antiAliasing = if (antiAliasing != AntiAliasingMode.NONE) {
                            Toggleable.Enabled(antiAliasing)
                        } else Toggleable.Disabled,
                        scale = if (useCustomScale) {
                            Toggleable.Enabled(ScaleAlgorithm.BICUBIC to (w to h))
                        } else Toggleable.Disabled
                    )
                ),
                statusMessage = "Aprimoramento aplicado: ${w}x${h}, ${antiAliasing.labelPt}"
            )
        }
    }

    fun resetRenderEnhancement() {
        _uiState.update { state ->
            val proj = state.project
            val updatedProj = proj.copy(
                renderEnhancement = RenderEnhancementSettings(
                    width = proj.resolution.width,
                    height = proj.resolution.height,
                    antiAliasing = AntiAliasingMode.NONE,
                    fpsInterpolationEnabled = false,
                    targetFps = (proj.fps * 2).coerceIn(12, 60)
                ),
                updatedAt = System.currentTimeMillis()
            )
            state.copy(
                project = updatedProj,
                exportSettings = state.exportSettings.copy(
                    fpsInterpolationEnabled = false,
                    filters = ExportFilterSettings()
                ),
                statusMessage = "Aprimoramento redefinido para o padrão do projeto (sem filtros)."
            )
        }
    }

    fun setExportDestinationMode(mode: ExportDestinationMode) {
        _uiState.update { it.copy(exportDestinationMode = mode) }
    }

    fun setUniversalExportDirectoryUri(context: Context, uri: android.net.Uri) {
        SafExportManager.persistTreePermission(context, uri)
        updatePreferences { it.copy(universalExportTreeUri = uri.toString()) }
        _uiState.update { it.copy(statusMessage = "Diretório Universal de exportação atualizado.") }
    }

    fun setProjectExportDirectoryUri(context: Context, uri: android.net.Uri) {
        SafExportManager.persistTreePermission(context, uri)
        _uiState.update { state ->
            state.copy(
                project = state.project.copy(
                    exportDirectoryUri = uri.toString(),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = "Diretório específico deste projeto atualizado."
            )
        }
    }

    fun saveExportedFileToSafDirectory(
        context: Context,
        filePath: String,
        mimeType: String,
        mode: ExportDestinationMode
    ): Boolean {
        val state = _uiState.value
        val treeUri = when (mode) {
            ExportDestinationMode.UNIVERSAL -> state.preferences.universalExportTreeUri
            ExportDestinationMode.PROJECT -> state.project.exportDirectoryUri
        }
        if (treeUri.isBlank() || filePath.isBlank()) {
            _uiState.update { it.copy(statusMessage = "Selecione uma pasta de destino antes de salvar.") }
            return false
        }
        val file = java.io.File(filePath)
        val savedUri = SafExportManager.saveFileToSafTree(context, file, mimeType.ifBlank { "*/*" }, treeUri)
        return if (savedUri != null) {
            _uiState.update { it.copy(statusMessage = "Salvo com sucesso: ${file.name}") }
            true
        } else {
            _uiState.update { it.copy(statusMessage = "Não foi possível gravar na pasta selecionada.") }
            false
        }
    }

    fun shareExportedFile(context: Context, filePath: String, mimeType: String) {
        if (filePath.isBlank()) return
        val file = java.io.File(filePath)
        SafExportManager.shareFileViaFileProvider(context, file, mimeType.ifBlank { "*/*" })
    }

    fun dismissExportState() {
        _uiState.update { it.copy(exportState = ExportState.Idle) }
    }

    // --- Color Palette Tray ("Palheta de cor") & Quick Floating Palette ---

    fun openPaletteTray() {
        _uiState.update { it.copy(isPaletteTrayOpen = true, pendingReturnToPaletteTray = false) }
    }

    fun closePaletteTray() {
        _uiState.update { it.copy(isPaletteTrayOpen = false) }
    }

    fun toggleQuickPalette() {
        _uiState.update { it.copy(isQuickPaletteOpen = !it.isQuickPaletteOpen) }
    }

    fun closeQuickPalette() {
        _uiState.update { it.copy(isQuickPaletteOpen = false) }
    }

    fun toggleQuickPaletteLock() {
        _uiState.update { it.copy(isQuickPaletteLocked = !it.isQuickPaletteLocked) }
    }

    fun openColorWheelFromPaletteTray() {
        _uiState.update {
            it.copy(
                isPaletteTrayOpen = false,
                pendingReturnToPaletteTray = true,
                activeDialog = EditorDialog.COLOR_PICKER
            )
        }
    }

    fun startEyedropperFromPaletteTray() {
        _uiState.update { state ->
            state.copy(
                toolBeforeEyedropper = if (state.selectedTool == ToolType.EYEDROPPER) ToolType.PEN else state.selectedTool,
                isPaletteTrayOpen = false,
                pendingReturnToPaletteTray = true,
                selectedTool = ToolType.EYEDROPPER,
                statusMessage = "Toque no canvas para capturar a cor e voltar à palheta"
            )
        }
    }

    fun completeEyedropperColorPick(pickedColor: Long) {
        _uiState.update { state ->
            val updatedRecents = if (!state.recentColors.contains(pickedColor)) {
                listOf(pickedColor) + state.recentColors.take(7)
            } else state.recentColors
            val returnToPalette = state.pendingReturnToPaletteTray
            state.copy(
                currentColor = pickedColor,
                recentColors = updatedRecents,
                pendingReturnToPaletteTray = false,
                isPaletteTrayOpen = if (returnToPalette) true else state.isPaletteTrayOpen,
                selectedTool = if (returnToPalette) state.toolBeforeEyedropper else state.selectedTool
            )
        }
    }

    fun selectPaletteSlot(index: Int) {
        val cfg = _uiState.value.preferences.colorPalette
        val maxSlots = cfg.maxSlots
        val clamped = index.coerceIn(0, (maxSlots - 1).coerceAtLeast(0))
        val slotColor = cfg.swatches.getOrNull(clamped)
        _uiState.update { state ->
            state.copy(
                selectedPaletteSlotIndex = clamped,
                currentColor = if (slotColor != null && slotColor != 0L) slotColor else state.currentColor
            )
        }
    }

    fun saveCurrentColorToPaletteSlot(slotIndex: Int = _uiState.value.selectedPaletteSlotIndex) {
        val colorToSave = _uiState.value.currentColor
        val cfg = _uiState.value.preferences.colorPalette
        val maxSlots = cfg.maxSlots
        val clamped = slotIndex.coerceIn(0, (maxSlots - 1).coerceAtLeast(0))
        val mutable = MutableList(maxSlots) { i -> cfg.swatches.getOrElse(i) { 0L } }
        mutable[clamped] = colorToSave
        updatePreferences { prefs ->
            prefs.copy(colorPalette = prefs.colorPalette.copy(swatches = mutable))
        }
        _uiState.update {
            it.copy(
                selectedPaletteSlotIndex = clamped,
                statusMessage = "Cor salva na palheta (espaço ${clamped + 1})!"
            )
        }
    }

    fun removePaletteSlot(slotIndex: Int = _uiState.value.selectedPaletteSlotIndex) {
        val cfg = _uiState.value.preferences.colorPalette
        val maxSlots = cfg.maxSlots
        val clamped = slotIndex.coerceIn(0, (maxSlots - 1).coerceAtLeast(0))
        val mutable = MutableList(maxSlots) { i -> cfg.swatches.getOrElse(i) { 0L } }
        mutable[clamped] = 0L
        updatePreferences { prefs ->
            prefs.copy(colorPalette = prefs.colorPalette.copy(swatches = mutable))
        }
        _uiState.update {
            it.copy(
                selectedPaletteSlotIndex = clamped,
                statusMessage = "Cor removida da palheta."
            )
        }
    }

    fun setPaletteGridSize(cols: Int, rows: Int) {
        val c = cols.coerceIn(2, 12)
        val r = rows.coerceIn(1, 8)
        val total = c * r
        updatePreferences { prefs ->
            val oldSwatches = prefs.colorPalette.swatches
            val resized = List(total) { i -> oldSwatches.getOrElse(i) { 0L } }
            prefs.copy(colorPalette = ColorPaletteConfig(cols = c, rows = r, swatches = resized))
        }
        _uiState.update { state ->
            state.copy(selectedPaletteSlotIndex = state.selectedPaletteSlotIndex.coerceIn(0, (total - 1).coerceAtLeast(0)))
        }
    }

    fun generateColorTheoryPaletteRow(): String {
        val cfg = _uiState.value.preferences.colorPalette
        val cols = cfg.cols.coerceIn(2, 12)
        val rows = cfg.rows.coerceIn(1, 8)
        val total = cols * rows
        val activeSlot = _uiState.value.selectedPaletteSlotIndex.coerceIn(0, total - 1)
        val targetRow = (activeSlot / cols).coerceIn(0, rows - 1)

        val baseColorInt = _uiState.value.currentColor.toInt()
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(baseColorInt, hsv)
        val baseHue = if (hsv[1] < 0.08f) ((0..359).random()).toFloat() else hsv[0]
        val baseSat = if (hsv[1] < 0.15f) 0.78f else hsv[1].coerceIn(0.35f, 0.98f)
        val baseVal = if (hsv[2] < 0.25f) 0.88f else hsv[2].coerceIn(0.42f, 0.98f)

        val rules = listOf(
            "Complementar",
            "Análoga",
            "Tríade",
            "Complementar Dividida",
            "Tetrádica",
            "Monocromática"
        )
        val chosenRule = rules.random()
        val rowColors = List(cols) { colIdx ->
            val frac = if (cols <= 1) 0f else colIdx.toFloat() / (cols - 1).toFloat()
            var h = baseHue
            var s = baseSat
            var v = baseVal
            when (chosenRule) {
                "Complementar" -> {
                    val isComp = colIdx >= cols / 2
                    h = if (isComp) (baseHue + 180f) % 360f else baseHue
                    val halfPos = if (isComp) colIdx - cols / 2 else colIdx
                    val halfSpan = max(1, (cols / 2) - 1).toFloat()
                    val t = (halfPos / halfSpan).coerceIn(0f, 1f)
                    v = (0.48f + 0.48f * t).coerceIn(0.25f, 1f)
                    s = (baseSat * (1.05f - 0.30f * t)).coerceIn(0.25f, 1f)
                }
                "Análoga" -> {
                    h = (baseHue + (frac - 0.5f) * 68f + 360f) % 360f
                    s = (baseSat * (0.85f + 0.15f * kotlin.math.sin(frac * Math.PI).toFloat())).coerceIn(0.3f, 1f)
                    v = (0.62f + 0.34f * frac).coerceIn(0.3f, 1f)
                }
                "Tríade" -> {
                    val group = (colIdx * 3) / cols
                    h = (baseHue + group * 120f) % 360f
                    v = if (colIdx % 2 == 0) baseVal else (baseVal * 0.72f).coerceIn(0.35f, 0.98f)
                }
                "Complementar Dividida" -> {
                    val offsets = floatArrayOf(0f, 150f, 210f)
                    h = (baseHue + offsets[colIdx % 3]) % 360f
                    s = (baseSat * (0.75f + 0.25f * frac)).coerceIn(0.3f, 1f)
                }
                "Tetrádica" -> {
                    val offsets = floatArrayOf(0f, 90f, 180f, 270f)
                    h = (baseHue + offsets[colIdx % 4]) % 360f
                    v = (0.58f + 0.38f * ((colIdx / 4f).coerceIn(0f, 1f))).coerceIn(0.35f, 1f)
                }
                else -> { // Monocromática
                    h = baseHue
                    s = (baseSat * (1.0f - 0.55f * frac)).coerceIn(0.15f, 1f)
                    v = (0.34f + 0.64f * frac).coerceIn(0.25f, 1f)
                }
            }
            val rgb = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v))
            rgb.toLong() and 0xFFFFFFFFL or 0xFF000000L
        }

        val mutable = MutableList(total) { i -> cfg.swatches.getOrElse(i) { 0L } }
        val rowStart = targetRow * cols
        for (c in 0 until cols) {
            mutable[rowStart + c] = rowColors[c]
        }
        updatePreferences { prefs ->
            prefs.copy(colorPalette = prefs.colorPalette.copy(swatches = mutable))
        }
        _uiState.update {
            it.copy(
                currentColor = rowColors[0],
                selectedPaletteSlotIndex = rowStart,
                statusMessage = "Palheta $chosenRule gerada na linha ${targetRow + 1}!"
            )
        }
        return chosenRule
    }

    // --- 3D Camera Timeline, Automatic Keyframes, Pasta Animada & After Effects Post-Effects ---

    fun toggleCameraTimeline() {
        _uiState.update { state ->
            val opening = !state.isCameraTimelineOpen
            state.copy(
                isCameraTimelineOpen = opening,
                isCameraSideView3D = if (opening) state.isCameraSideView3D else false
            )
        }
        updateUndoRedoAvailability()
    }

    fun closeCameraTimeline() {
        _uiState.update {
            it.copy(
                isCameraTimelineOpen = false,
                isCameraSideView3D = false,
                isStudio3DSplitNodesOpen = false,
                isStudio3DUvPaintScreenOpen = false,
                isStudio3DUvEditorOpen = false
            )
        }
        updateUndoRedoAvailability()
    }

    fun toggleCameraEnabled() {
        _uiState.update { state ->
            val cam = state.project.camera3D
            val nextEnabled = !cam.isEnabled
            val ensureKfs = if (cam.keyframes.isEmpty()) {
                listOf(Camera3DKeyframe(frameIndex = 0, depthSeparation = cam.layerDepthSpacing))
            } else cam.keyframes
            val updatedCam = cam.copy(isEnabled = nextEnabled, keyframes = ensureKfs)
            state.copy(
                project = state.project.copy(camera3D = updatedCam, updatedAt = System.currentTimeMillis()),
                statusMessage = if (nextEnabled) "Câmera 3D ativada na animação!" else "Câmera 3D desativada."
            )
        }
    }

    fun toggleCameraSideView3D() {
        _uiState.update { state ->
            val next = !state.isCameraSideView3D
            state.copy(
                isCameraSideView3D = next,
                statusMessage = if (next) "Visão 3D lateral (eixo Z das camadas) ativada!" else "Visão frontal do canvas restaurada."
            )
        }
        updateUndoRedoAvailability()
    }

    fun toggleCameraAutoInterpolate() {
        _uiState.update { state ->
            val cam = state.project.camera3D
            val nextAuto = !cam.autoInterpolate
            state.copy(
                project = state.project.copy(
                    camera3D = cam.copy(autoInterpolate = nextAuto),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = if (nextAuto) "Interpolação automática entre keyframes ativada." else "Modo degrau manual ativado."
            )
        }
    }

    fun toggleCameraShowCaptureFrame() {
        _uiState.update { state ->
            val cam = state.project.camera3D
            state.copy(
                project = state.project.copy(
                    camera3D = cam.copy(showCaptureFrame = !cam.showCaptureFrame),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun setCameraToolAction(action: CameraToolAction) {
        _uiState.update { it.copy(cameraToolAction = action) }
    }

    fun updateCanvasBackground(bg: CanvasBackgroundSettings) {
        _uiState.update { state ->
            state.copy(
                project = state.project.copy(
                    canvasBackground = bg,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun updateMangaPaperBackground(bg: CanvasBackgroundSettings) {
        updateMangaWithHistory(recordUndo = true) { proj ->
            proj.copy(paperBackground = bg)
        }
    }

    fun importPickedBackgroundImage(
        context: Context,
        uri: Uri,
        isManga: Boolean
    ): CanvasBackgroundSettings? {
        val copiedUri = PaperTextureEngine.copyPickedBackgroundToInternalStorage(context, uri)
            ?: return null
        val baseBg = if (isManga) {
            _uiState.value.activeMangaProject?.effectivePaperBackground() ?: CanvasBackgroundSettings()
        } else {
            _uiState.value.project.canvasBackground
        }
        val nextBg = baseBg.copy(
            style = CanvasBackgroundStyle.IMAGEM,
            backgroundImageUri = copiedUri
        )
        if (isManga) {
            updateMangaPaperBackground(nextBg)
        } else {
            updateCanvasBackground(nextBg)
        }
        return nextBg
    }

    fun toggleShow3DInCanvas() {
        _uiState.update { state ->
            val curBg = state.project.canvasBackground
            val nextEnabled = !curBg.show3DInCanvas
            val modeLabel = curBg.canvas3DRenderMode.labelPt
            state.copy(
                project = state.project.copy(
                    canvasBackground = curBg.copy(show3DInCanvas = nextEnabled),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = if (nextEnabled) {
                    "Fundo 3D no Canvas ativado ($modeLabel)."
                } else {
                    "Fundo 3D no Canvas desativado."
                }
            )
        }
    }

    fun setCanvas3DBackgroundRenderMode(mode: Canvas3DBackgroundRenderMode) {
        _uiState.update { state ->
            val curBg = state.project.canvasBackground
            state.copy(
                project = state.project.copy(
                    canvasBackground = curBg.copy(
                        show3DInCanvas = true,
                        canvas3DRenderMode = mode
                    ),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = "Modo 3D no Canvas: ${mode.labelPt} — ${mode.descPt}"
            )
        }
    }

    fun updateCameraAtCurrentFrame(transform: (Camera3DKeyframe) -> Camera3DKeyframe) {
        pushCamera3DUndoSnapshot(coalesceMs = 650L)
        _uiState.update { state ->
            val tickIdx = state.currentTimelineTick.coerceAtLeast(0)
            val cam = state.project.camera3D
            val baseKf = Camera3DEngine.evaluateCameraAtFrame(cam, tickIdx).copy(frameIndex = tickIdx)
            val editedKf = transform(baseKf).let {
                it.copy(
                    frameIndex = tickIdx,
                    zoom = it.zoom.coerceIn(0.25f, 6.0f),
                    pitchX = it.pitchX.coerceIn(-45f, 45f),
                    yawY = it.yawY.coerceIn(-45f, 45f),
                    rotationZ = it.rotationZ.coerceIn(-180f, 180f),
                    depthSeparation = it.depthSeparation.coerceIn(0f, 140f),
                    fovDegrees = it.fovDegrees.coerceIn(18f, 120f),
                    holdTicks = it.holdTicks.coerceIn(1, 240)
                )
            }
            val updatedList = (cam.keyframes.filterNot { it.frameIndex == tickIdx } + editedKf)
                .sortedBy { it.frameIndex }
            state.copy(
                project = state.project.copy(
                    camera3D = cam.copy(isEnabled = true, keyframes = updatedList),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        scheduleCamera3DSyncIfCoop()
    }

    fun addOrUpdateCameraKeyframeAtCurrentFrame(easing: CameraEasingCurve? = null) {
        updateCameraAtCurrentFrame { kf ->
            if (easing != null) kf.copy(easing = easing) else kf
        }
        val tickNum = _uiState.value.currentTimelineTick + 1
        _uiState.update { it.copy(statusMessage = "Keyframe de câmera salvo em T$tickNum!") }
    }

    fun setCameraFov(fovDegrees: Float) {
        updateCameraAtCurrentFrame { it.copy(fovDegrees = fovDegrees.coerceIn(18f, 120f)) }
    }

    fun adjustCameraFov(deltaDegrees: Float) {
        updateCameraAtCurrentFrame { it.copy(fovDegrees = (it.fovDegrees + deltaDegrees).coerceIn(18f, 120f)) }
    }

    fun nudgeCameraPan(dx: Float, dy: Float) {
        updateCameraAtCurrentFrame { it.copy(x = it.x + dx, y = it.y + dy) }
    }

    fun zoomCameraBy(factor: Float) {
        updateCameraAtCurrentFrame { it.copy(zoom = (it.zoom * factor).coerceIn(0.25f, 6.0f)) }
    }

    fun rotateCameraBy(deltaDeg: Float) {
        updateCameraAtCurrentFrame {
            var nextRot = it.rotationZ + deltaDeg
            while (nextRot > 180f) nextRot -= 360f
            while (nextRot < -180f) nextRot += 360f
            it.copy(rotationZ = nextRot)
        }
    }

    fun tiltOrbitCameraBy(dYaw: Float, dPitch: Float) {
        updateCameraAtCurrentFrame {
            it.copy(
                yawY = (it.yawY + dYaw).coerceIn(-45f, 45f),
                pitchX = (it.pitchX + dPitch).coerceIn(-45f, 45f)
            )
        }
    }

    fun resetCameraAtCurrentFrame() {
        updateCameraAtCurrentFrame { kf ->
            kf.copy(
                x = 0f,
                y = 0f,
                zoom = 1.0f,
                rotationZ = 0f,
                pitchX = 0f,
                yawY = 0f,
                fovDegrees = 50f
            )
        }
        _uiState.update { it.copy(statusMessage = "Câmera zerada neste ponto da linha do tempo.") }
    }

    fun connectTwoCameraKeyframes() {
        _uiState.update { state ->
            val proj = state.project
            val totalTicks = max(TimelineTrackEngine.computeTotalTicks(proj, includeCameraRunway = true), proj.frames.size).coerceAtLeast(2)
            val cam = proj.camera3D
            val cur = state.currentTimelineTick.coerceIn(0, totalTicks - 1)
            val sorted = cam.keyframes.sortedBy { it.frameIndex }.toMutableList()
            if (sorted.isEmpty()) {
                sorted.add(Camera3DKeyframe(frameIndex = 0, depthSeparation = cam.layerDepthSpacing))
            }
            if (sorted.none { it.frameIndex == cur }) {
                val evalCur = Camera3DEngine.evaluateCameraAtFrame(cam, cur).copy(frameIndex = cur)
                sorted.add(evalCur)
            }
            if (sorted.size < 2) {
                val targetEnd = if (cur == 0) totalTicks - 1 else 0
                val baseFirst = sorted.first()
                sorted.add(
                    baseFirst.copy(
                        frameIndex = targetEnd,
                        zoom = if (targetEnd > baseFirst.frameIndex) (baseFirst.zoom * 1.25f).coerceAtMost(4f) else 1.0f
                    )
                )
            }
            val finalKfs = sorted.distinctBy { it.frameIndex }.sortedBy { it.frameIndex }
            state.copy(
                project = proj.copy(
                    camera3D = cam.copy(
                        isEnabled = true,
                        autoInterpolate = true,
                        keyframes = finalKfs
                    ),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = "${finalKfs.size} keyframes conectados com interpolação suave!"
            )
        }
    }

    /**
     * Applies (or removes via [CameraEasingCurve.DEGRAU]) an interpolation curve directly between
     * two timeline points [tickA] and [tickB] on the currently selected stage target (Camera, Layer, or 3D Object).
     * Automatically ensures anchor keyframes exist at both endpoints without losing evaluated framing.
     */
    fun applyTweenBetweenTwoPoints(tickA: Int, tickB: Int, easing: CameraEasingCurve) {
        val safeA = min(tickA, tickB).coerceAtLeast(0)
        val safeB = max(tickA, tickB).coerceAtLeast(safeA)
        if (safeA == safeB) {
            goToTimelineTick(safeA)
            addOrUpdateSelectedTargetKeyframe(easing)
            return
        }
        _uiState.update { state ->
            val proj = state.project
            val cam = proj.camera3D
            val sel = state.stageSelection
            val nextCam = when (sel.type) {
                StageTargetType.CAMERA -> {
                    val startBase = cam.keyframes.firstOrNull { it.frameIndex == safeA }
                        ?: Camera3DEngine.evaluateCameraAtTick(cam, safeA.toFloat()).copy(frameIndex = safeA)
                    val endBase = cam.keyframes.firstOrNull { it.frameIndex == safeB }
                        ?: Camera3DEngine.evaluateCameraAtTick(cam, safeB.toFloat()).copy(frameIndex = safeB)
                    val startUpdated = startBase.copy(
                        frameIndex = safeA,
                        easing = easing,
                        holdTicks = if (easing == CameraEasingCurve.DEGRAU) startBase.holdTicks else 1
                    )
                    val endUpdated = endBase.copy(frameIndex = safeB)
                    val merged = (cam.keyframes.filterNot { it.frameIndex == safeA || it.frameIndex == safeB } +
                        startUpdated + endUpdated).sortedBy { it.frameIndex }
                    cam.copy(
                        isEnabled = true,
                        autoInterpolate = true,
                        keyframes = merged
                    )
                }
                StageTargetType.OBJECT_3D -> {
                    val updatedObjs = cam.scene3DObjects.map { obj ->
                        if (obj.id != sel.id) obj
                        else {
                            val startBase = obj.keyframes.firstOrNull { it.frameIndex == safeA }
                                ?: Camera3DEngine.evaluateObjectTransformAtTick(obj.keyframes, safeA.toFloat(), cam.autoInterpolate)
                                    .copy(frameIndex = safeA)
                            val endBase = obj.keyframes.firstOrNull { it.frameIndex == safeB }
                                ?: Camera3DEngine.evaluateObjectTransformAtTick(obj.keyframes, safeB.toFloat(), cam.autoInterpolate)
                                    .copy(frameIndex = safeB)
                            val startUpdated = startBase.copy(
                                frameIndex = safeA,
                                easing = easing,
                                holdTicks = if (easing == CameraEasingCurve.DEGRAU) startBase.holdTicks else 1
                            )
                            val endUpdated = endBase.copy(frameIndex = safeB)
                            val merged = (obj.keyframes.filterNot { it.frameIndex == safeA || it.frameIndex == safeB } +
                                startUpdated + endUpdated).sortedBy { it.frameIndex }
                            obj.copy(keyframes = merged)
                        }
                    }
                    cam.copy(isEnabled = true, autoInterpolate = true, scene3DObjects = updatedObjs)
                }
                StageTargetType.LAYER -> {
                    val curKfs = cam.layerTransformTracks.firstOrNull { it.layerId == sel.id }?.keyframes ?: emptyList()
                    val startBase = curKfs.firstOrNull { it.frameIndex == safeA }
                        ?: Camera3DEngine.evaluateObjectTransformAtTick(curKfs, safeA.toFloat(), cam.autoInterpolate)
                            .copy(frameIndex = safeA)
                    val endBase = curKfs.firstOrNull { it.frameIndex == safeB }
                        ?: Camera3DEngine.evaluateObjectTransformAtTick(curKfs, safeB.toFloat(), cam.autoInterpolate)
                            .copy(frameIndex = safeB)
                    val startUpdated = startBase.copy(
                        frameIndex = safeA,
                        easing = easing,
                        holdTicks = if (easing == CameraEasingCurve.DEGRAU) startBase.holdTicks else 1
                    )
                    val endUpdated = endBase.copy(frameIndex = safeB)
                    val merged = (curKfs.filterNot { it.frameIndex == safeA || it.frameIndex == safeB } +
                        startUpdated + endUpdated).sortedBy { it.frameIndex }
                    val updatedTrack = LayerTransformTrack(layerId = sel.id, keyframes = merged)
                    val updatedTracks = cam.layerTransformTracks.filterNot { it.layerId == sel.id } + updatedTrack
                    cam.copy(isEnabled = true, autoInterpolate = true, layerTransformTracks = updatedTracks)
                }
            }
            val msg = if (easing == CameraEasingCurve.DEGRAU) {
                "Interpolação removida entre T${safeA + 1} e T${safeB + 1}."
            } else {
                "Interpolação '${easing.labelPt}' entre T${safeA + 1} e T${safeB + 1}!"
            }
            state.copy(
                project = proj.copy(camera3D = nextCam, updatedAt = System.currentTimeMillis()),
                statusMessage = msg
            )
        }
        scheduleCamera3DSyncIfCoop()
    }

    fun addSelectedTargetKeyframeAtTick(tick: Int, easing: CameraEasingCurve? = null) {
        goToTimelineTick(tick.coerceAtLeast(0))
        addOrUpdateSelectedTargetKeyframe(easing)
    }

    fun jumpToPrevCameraKeyframe() {
        val state = _uiState.value
        val cur = state.currentTimelineTick
        val sel = state.stageSelection
        val keys = when (sel.type) {
            StageTargetType.CAMERA -> state.project.camera3D.keyframes.map { it.frameIndex }
            StageTargetType.OBJECT_3D -> state.project.camera3D.scene3DObjects.firstOrNull { it.id == sel.id }?.keyframes?.map { it.frameIndex } ?: emptyList()
            StageTargetType.LAYER -> state.project.camera3D.layerTransformTracks.firstOrNull { it.layerId == sel.id }?.keyframes?.map { it.frameIndex } ?: emptyList()
        }
        val prev = keys.filter { it < cur }.maxOrNull()
        if (prev != null) goToTimelineTick(prev)
    }

    fun jumpToNextCameraKeyframe() {
        val state = _uiState.value
        val cur = state.currentTimelineTick
        val sel = state.stageSelection
        val keys = when (sel.type) {
            StageTargetType.CAMERA -> state.project.camera3D.keyframes.map { it.frameIndex }
            StageTargetType.OBJECT_3D -> state.project.camera3D.scene3DObjects.firstOrNull { it.id == sel.id }?.keyframes?.map { it.frameIndex } ?: emptyList()
            StageTargetType.LAYER -> state.project.camera3D.layerTransformTracks.firstOrNull { it.layerId == sel.id }?.keyframes?.map { it.frameIndex } ?: emptyList()
        }
        val next = keys.filter { it > cur }.minOrNull()
        if (next != null) goToTimelineTick(next)
    }

    fun deleteCameraKeyframeAt(frameIndex: Int) {
        _uiState.update { state ->
            val cam = state.project.camera3D
            val remaining = cam.keyframes.filterNot { it.frameIndex == frameIndex }
            state.copy(
                project = state.project.copy(
                    camera3D = cam.copy(keyframes = remaining),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = "Keyframe removido de T${frameIndex + 1}."
            )
        }
    }

    fun applyCameraBuiltInEffect(effect: CameraBuiltInEffect) {
        _uiState.update { state ->
            val proj = state.project
            val cam = proj.camera3D
            val totalTicks = TimelineTrackEngine.computeTotalTicks(proj, includeCameraRunway = true).coerceAtLeast(2)
            val generated = Camera3DEngine.buildBuiltInEffectKeyframes(
                effect = effect,
                totalFrames = totalTicks,
                projectWidth = proj.resolution.width,
                projectHeight = proj.resolution.height,
                depthSpacing = cam.layerDepthSpacing
            )
            state.copy(
                project = proj.copy(
                    camera3D = cam.copy(
                        isEnabled = true,
                        autoInterpolate = true,
                        keyframes = generated
                    ),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = "Efeito de câmera '${effect.labelPt}' aplicado!"
            )
        }
    }

    fun setCameraResolution(width: Int, height: Int) {
        val safeW = width.coerceIn(160, 3840)
        val safeH = height.coerceIn(160, 3840)
        _uiState.update { state ->
            val cam = state.project.camera3D
            state.copy(
                project = state.project.copy(
                    camera3D = cam.copy(captureWidth = safeW, captureHeight = safeH),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = "Resolução da câmera definida para ${safeW}×${safeH}."
            )
        }
    }

    fun setCameraLayerDepthSpacing(spacing: Float) {
        val clamped = spacing.coerceIn(0f, 140f)
        _uiState.update { state ->
            val cam = state.project.camera3D
            state.copy(
                project = state.project.copy(
                    camera3D = cam.copy(
                        layerDepthSpacing = clamped,
                        keyframes = cam.keyframes.map { it.copy(depthSeparation = clamped) }
                    ),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun updateCameraPostEffects(effects: CameraPostEffectSettings) {
        _uiState.update { state ->
            val cam = state.project.camera3D
            state.copy(
                project = state.project.copy(
                    camera3D = cam.copy(postEffects = effects),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun resetCameraPostEffects() {
        updateCameraPostEffects(CameraPostEffectSettings())
        _uiState.update { it.copy(statusMessage = "Pós-efeitos de câmera zerados.") }
    }

    fun resetCameraKeyframesToDefault() {
        _uiState.update { state ->
            val cam = state.project.camera3D
            state.copy(
                project = state.project.copy(
                    camera3D = cam.copy(keyframes = listOf(Camera3DKeyframe(frameIndex = 0, depthSeparation = cam.layerDepthSpacing))),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = "Movimento da câmera redefinido."
            )
        }
    }

    fun saveCameraTemplateToFolder(templateName: String) {
        val state = _uiState.value
        val cam = state.project.camera3D
        val cleanName = templateName.trim().ifBlank {
            "Câmera ${state.preferences.savedCameraTemplates.size + 1}"
        }
        val tpl = CameraPresetTemplate(
            name = cleanName,
            keyframes = cam.keyframes.ifEmpty { listOf(Camera3DKeyframe(frameIndex = 0)) },
            postEffects = cam.postEffects,
            captureWidth = cam.captureWidth,
            captureHeight = cam.captureHeight
        )
        updatePreferences { prefs ->
            prefs.copy(savedCameraTemplates = listOf(tpl) + prefs.savedCameraTemplates)
        }
        _uiState.update {
            it.copy(statusMessage = "Configuração '$cleanName' salva na Pasta Animada!")
        }
    }

    fun applyCameraTemplateFromFolder(template: CameraPresetTemplate) {
        _uiState.update { state ->
            val proj = state.project
            val maxIdx = max(proj.frames.lastIndex, TimelineTrackEngine.computeTotalTicks(proj, true) - 1).coerceAtLeast(1)
            val remappedKfs = if (template.keyframes.isEmpty()) {
                listOf(Camera3DKeyframe(frameIndex = 0))
            } else {
                template.keyframes.map { kf ->
                    kf.copy(frameIndex = kf.frameIndex.coerceIn(0, maxIdx))
                }.distinctBy { it.frameIndex }.sortedBy { it.frameIndex }
            }
            val updatedCam = proj.camera3D.copy(
                isEnabled = true,
                autoInterpolate = true,
                captureWidth = template.captureWidth,
                captureHeight = template.captureHeight,
                keyframes = remappedKfs,
                postEffects = template.postEffects
            )
            state.copy(
                project = proj.copy(camera3D = updatedCam, updatedAt = System.currentTimeMillis()),
                statusMessage = "Pasta '${template.name}' aplicada à animação!"
            )
        }
    }

    fun setCameraMode(mode: CameraMode) {
        _uiState.update { state ->
            val cam = state.project.camera3D
            val nextSide3D = if (mode == CameraMode.MODE_2D) false else state.isCameraSideView3D
            state.copy(
                isCameraSideView3D = nextSide3D,
                project = state.project.copy(
                    camera3D = cam.copy(cameraMode = mode, isEnabled = true),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = "Modo de Câmera: ${mode.labelPt}"
            )
        }
    }

    fun updateKeyframeBezierHandles(
        frameIndex: Int,
        p1x: Float,
        p1y: Float,
        p2x: Float,
        p2y: Float
    ) {
        _uiState.update { state ->
            val cam = state.project.camera3D
            val baseKf = cam.keyframes.firstOrNull { it.frameIndex == frameIndex }
                ?: Camera3DEngine.evaluateCameraAtFrame(cam, frameIndex).copy(frameIndex = frameIndex)
            val updatedKf = baseKf.copy(
                easing = CameraEasingCurve.BEZIER_GRAFICO,
                bezierP1X = p1x.coerceIn(0.01f, 0.99f),
                bezierP1Y = p1y.coerceIn(-0.4f, 1.4f),
                bezierP2X = p2x.coerceIn(0.01f, 0.99f),
                bezierP2Y = p2y.coerceIn(-0.4f, 1.4f)
            )
            val nextKfs = (cam.keyframes.filterNot { it.frameIndex == frameIndex } + updatedKf)
                .sortedBy { it.frameIndex }
            state.copy(
                project = state.project.copy(
                    camera3D = cam.copy(isEnabled = true, autoInterpolate = true, keyframes = nextKfs),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun applyCameraEffectInRange(
        effect: CameraBuiltInEffect,
        startFrame: Int,
        endFrame: Int,
        intensity: Float = 1.0f
    ) {
        _uiState.update { state ->
            val proj = state.project
            val maxIdx = max(proj.frames.lastIndex, TimelineTrackEngine.computeTotalTicks(proj, true) - 1).coerceAtLeast(1)
            val sF = min(startFrame, endFrame).coerceIn(0, maxIdx)
            val eF = max(startFrame, endFrame).coerceIn(0, maxIdx).let {
                if (it <= sF) (sF + 1).coerceAtMost(maxIdx) else it
            }
            val cam = proj.camera3D
            val span = CameraEffectSpan(
                effect = effect,
                startFrame = sF,
                endFrame = eF,
                intensity = intensity.coerceIn(0.2f, 2.5f)
            )
            val cleaned = cam.effectSpans.filterNot {
                it.startFrame == span.startFrame && it.endFrame == span.endFrame && it.effect == span.effect
            } + span
            // Ensure anchor keyframes exist around the span so Dope Sheet marks them visibly
            val existingFrames = cam.keyframes.map { it.frameIndex }.toSet()
            val extraAnchors = mutableListOf<Camera3DKeyframe>()
            if (sF !in existingFrames) {
                extraAnchors.add(Camera3DEngine.evaluateCameraAtFrame(cam, sF).copy(frameIndex = sF))
            }
            if (eF !in existingFrames && eF != sF) {
                extraAnchors.add(Camera3DEngine.evaluateCameraAtFrame(cam, eF).copy(frameIndex = eF))
            }
            val nextKfs = (cam.keyframes + extraAnchors).distinctBy { it.frameIndex }.sortedBy { it.frameIndex }
            state.copy(
                project = proj.copy(
                    camera3D = cam.copy(
                        isEnabled = true,
                        autoInterpolate = true,
                        keyframes = nextKfs,
                        effectSpans = cleaned
                    ),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = "Efeito '${effect.labelPt}' aplicado de T${sF + 1} até T${eF + 1}!"
            )
        }
    }

    fun removeCameraEffectSpan(spanId: String) {
        _uiState.update { state ->
            val cam = state.project.camera3D
            state.copy(
                project = state.project.copy(
                    camera3D = cam.copy(effectSpans = cam.effectSpans.filterNot { it.id == spanId }),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = "Efeito de câmera removido do intervalo."
            )
        }
    }

    fun deleteCameraTemplate(templateId: String) {
        updatePreferences { prefs ->
            prefs.copy(savedCameraTemplates = prefs.savedCameraTemplates.filterNot { it.id == templateId })
        }
        _uiState.update { it.copy(statusMessage = "Predefinição removida da Pasta Animada.") }
    }

    fun setCameraViewportNavTarget(target: CameraViewportNavTarget) {
        _uiState.update {
            it.copy(
                cameraViewportNavTarget = target,
                statusMessage = if (target == CameraViewportNavTarget.CAMERA) {
                    "Modo 2D: movimentando Câmera"
                } else {
                    "Modo 2D: navegando livremente pelo Canvas"
                }
            )
        }
    }

    fun toggleCameraViewportNavTarget() {
        val next = if (_uiState.value.cameraViewportNavTarget == CameraViewportNavTarget.CAMERA) {
            CameraViewportNavTarget.CANVAS
        } else {
            CameraViewportNavTarget.CAMERA
        }
        setCameraViewportNavTarget(next)
    }

    fun selectStageTarget(selection: StageSelection) {
        _uiState.update { it.copy(stageSelection = selection) }
    }

    fun focusSelectedStageTarget() {
        _uiState.update {
            it.copy(
                stageFocusRequestNonce = it.stageFocusRequestNonce + 1,
                statusMessage = "Focando elemento selecionado no Palco 3D."
            )
        }
    }

    fun setCameraKeyframeHold(tickIndex: Int, holdTicks: Int) {
        val safeHold = holdTicks.coerceIn(1, 240)
        _uiState.update { state ->
            val cam = state.project.camera3D
            val existing = cam.keyframes.firstOrNull { it.frameIndex == tickIndex } ?: return@update state
            val updated = (cam.keyframes.filterNot { it.frameIndex == tickIndex } + existing.copy(holdTicks = safeHold))
                .sortedBy { it.frameIndex }
            state.copy(
                project = state.project.copy(
                    camera3D = cam.copy(keyframes = updated),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun setSelectedTargetKeyframeHold(tickIndex: Int, holdTicks: Int) {
        val sel = _uiState.value.stageSelection
        if (sel.type == StageTargetType.CAMERA) {
            setCameraKeyframeHold(tickIndex, holdTicks)
            return
        }
        val safeHold = holdTicks.coerceIn(1, 240)
        _uiState.update { state ->
            val cam = state.project.camera3D
            val nextCam = when (sel.type) {
                StageTargetType.OBJECT_3D -> {
                    val objs = cam.scene3DObjects.map { obj ->
                        if (obj.id != sel.id) obj
                        else {
                            val src = obj.keyframes.firstOrNull { it.frameIndex == tickIndex } ?: return@map obj
                            val nextKfs = (obj.keyframes.filterNot { it.frameIndex == tickIndex } + src.copy(holdTicks = safeHold))
                                .sortedBy { it.frameIndex }
                            obj.copy(keyframes = nextKfs)
                        }
                    }
                    cam.copy(scene3DObjects = objs)
                }
                StageTargetType.LAYER -> {
                    val tracks = cam.layerTransformTracks.map { tr ->
                        if (tr.layerId != sel.id) tr
                        else {
                            val src = tr.keyframes.firstOrNull { it.frameIndex == tickIndex } ?: return@map tr
                            val nextKfs = (tr.keyframes.filterNot { it.frameIndex == tickIndex } + src.copy(holdTicks = safeHold))
                                .sortedBy { it.frameIndex }
                            tr.copy(keyframes = nextKfs)
                        }
                    }
                    cam.copy(layerTransformTracks = tracks)
                }
                StageTargetType.CAMERA -> cam
            }
            state.copy(project = state.project.copy(camera3D = nextCam, updatedAt = System.currentTimeMillis()))
        }
    }

    fun moveCameraKeyframe(fromFrame: Int, toFrame: Int) {
        if (fromFrame == toFrame) return
        _uiState.update { state ->
            val maxTick = maxOf(
                state.project.frames.lastIndex,
                TimelineTrackEngine.computeTotalTicks(state.project, includeCameraRunway = true) + 48,
                toFrame
            ).coerceAtLeast(0)
            val safeTo = toFrame.coerceIn(0, maxTick)
            if (safeTo == fromFrame) return@update state
            val cam = state.project.camera3D
            val source = cam.keyframes.firstOrNull { it.frameIndex == fromFrame } ?: return@update state
            val moved = source.copy(frameIndex = safeTo)
            val updated = (cam.keyframes.filterNot { it.frameIndex == fromFrame || it.frameIndex == safeTo } + moved)
                .sortedBy { it.frameIndex }
            val syncedFrame = TimelineTrackEngine.resolvePreferredFrameIndexAtTick(
                state.project,
                state.activeLayerIndex,
                safeTo,
                state.currentFrameIndex
            )
            state.copy(
                currentTimelineTick = safeTo,
                currentFrameIndex = syncedFrame,
                project = state.project.copy(
                    camera3D = cam.copy(keyframes = updated),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = "Chave movida de T${fromFrame + 1} para T${safeTo + 1}."
            )
        }
    }

    fun moveSelectedTargetKeyframe(fromFrame: Int, toFrame: Int) {
        val sel = _uiState.value.stageSelection
        if (sel.type == StageTargetType.CAMERA) {
            moveCameraKeyframe(fromFrame, toFrame)
            return
        }
        if (fromFrame == toFrame) return
        _uiState.update { state ->
            val maxTick = maxOf(
                state.project.frames.lastIndex,
                TimelineTrackEngine.computeTotalTicks(state.project, includeCameraRunway = true) + 48,
                toFrame
            ).coerceAtLeast(0)
            val safeTo = toFrame.coerceIn(0, maxTick)
            if (safeTo == fromFrame) return@update state
            val cam = state.project.camera3D
            val nextCam = when (sel.type) {
                StageTargetType.OBJECT_3D -> {
                    val objs = cam.scene3DObjects.map { obj ->
                        if (obj.id != sel.id) obj
                        else {
                            val src = obj.keyframes.firstOrNull { it.frameIndex == fromFrame } ?: return@map obj
                            val nextKfs = (obj.keyframes.filterNot { it.frameIndex == fromFrame || it.frameIndex == safeTo } + src.copy(frameIndex = safeTo))
                                .sortedBy { it.frameIndex }
                            obj.copy(keyframes = nextKfs)
                        }
                    }
                    cam.copy(scene3DObjects = objs)
                }
                StageTargetType.LAYER -> {
                    val tracks = cam.layerTransformTracks.map { tr ->
                        if (tr.layerId != sel.id) tr
                        else {
                            val src = tr.keyframes.firstOrNull { it.frameIndex == fromFrame } ?: return@map tr
                            val nextKfs = (tr.keyframes.filterNot { it.frameIndex == fromFrame || it.frameIndex == safeTo } + src.copy(frameIndex = safeTo))
                                .sortedBy { it.frameIndex }
                            tr.copy(keyframes = nextKfs)
                        }
                    }
                    cam.copy(layerTransformTracks = tracks)
                }
                StageTargetType.CAMERA -> cam
            }
            val syncedFrame = TimelineTrackEngine.resolvePreferredFrameIndexAtTick(
                state.project,
                state.activeLayerIndex,
                safeTo,
                state.currentFrameIndex
            )
            state.copy(
                currentTimelineTick = safeTo,
                currentFrameIndex = syncedFrame,
                project = state.project.copy(camera3D = nextCam, updatedAt = System.currentTimeMillis()),
                statusMessage = "Chave do elemento movida de T${fromFrame + 1} para T${safeTo + 1}."
            )
        }
    }

    fun updateSelectedObjectTransform(transform: (ObjectTransformKeyframe) -> ObjectTransformKeyframe) {
        val sel = _uiState.value.stageSelection
        if (sel.type == StageTargetType.CAMERA) return
        if (sel.type == StageTargetType.OBJECT_3D) {
            val lockedObj = _uiState.value.project.camera3D.scene3DObjects.firstOrNull { it.id == sel.id }
            if (lockedObj?.isLocked == true) {
                _uiState.update { it.copy(statusMessage = "Objeto '${lockedObj.name}' está travado na Hierarquia.") }
                return
            }
        }
        pushCamera3DUndoSnapshot(coalesceMs = 650L)
        _uiState.update { state ->
            val tickIdx = state.currentTimelineTick.coerceAtLeast(0)
            val cam = state.project.camera3D
            val nextCam = when (sel.type) {
                StageTargetType.OBJECT_3D -> {
                    val updatedObjs = cam.scene3DObjects.map { obj ->
                        if (obj.id != sel.id || obj.isLocked) obj
                        else {
                            val base = Camera3DEngine.evaluateObjectTransformAtFrame(obj.keyframes, tickIdx, cam.autoInterpolate)
                                .copy(frameIndex = tickIdx)
                            val edited = transform(base).let {
                                it.copy(
                                    frameIndex = tickIdx,
                                    scaleX = it.scaleX.coerceIn(0.05f, 20f),
                                    scaleY = it.scaleY.coerceIn(0.05f, 20f),
                                    scaleZ = it.scaleZ.coerceIn(0.05f, 20f),
                                    opacity = it.opacity.coerceIn(0f, 1f),
                                    holdTicks = it.holdTicks.coerceIn(1, 240)
                                )
                            }
                            val kfs = (obj.keyframes.filterNot { it.frameIndex == tickIdx } + edited)
                                .sortedBy { it.frameIndex }
                            obj.copy(keyframes = kfs)
                        }
                    }
                    cam.copy(isEnabled = true, scene3DObjects = updatedObjs)
                }
                StageTargetType.LAYER -> {
                    val existingTrack = cam.layerTransformTracks.firstOrNull { it.layerId == sel.id }
                    val curKfs = existingTrack?.keyframes ?: emptyList()
                    val base = Camera3DEngine.evaluateObjectTransformAtFrame(curKfs, tickIdx, cam.autoInterpolate)
                        .copy(frameIndex = tickIdx)
                    val edited = transform(base).let {
                        it.copy(
                            frameIndex = tickIdx,
                            scaleX = it.scaleX.coerceIn(0.05f, 20f),
                            scaleY = it.scaleY.coerceIn(0.05f, 20f),
                            scaleZ = it.scaleZ.coerceIn(0.05f, 20f),
                            opacity = it.opacity.coerceIn(0f, 1f),
                            holdTicks = it.holdTicks.coerceIn(1, 240)
                        )
                    }
                    val nextKfs = (curKfs.filterNot { it.frameIndex == tickIdx } + edited)
                        .sortedBy { it.frameIndex }
                    val updatedTrack = LayerTransformTrack(layerId = sel.id, keyframes = nextKfs)
                    val updatedTracks = (cam.layerTransformTracks.filterNot { it.layerId == sel.id } + updatedTrack)
                    cam.copy(isEnabled = true, layerTransformTracks = updatedTracks)
                }
                StageTargetType.CAMERA -> cam
            }
            state.copy(
                project = state.project.copy(
                    camera3D = nextCam,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        scheduleCamera3DSyncIfCoop()
    }

    fun applySelectedStageObjectDelta(
        dx: Float = 0f,
        dy: Float = 0f,
        dz: Float = 0f,
        dRotX: Float = 0f,
        dRotY: Float = 0f,
        dRotZ: Float = 0f,
        scaleFactor: Float = 1f
    ) {
        val sel = _uiState.value.stageSelection
        if (sel.type == StageTargetType.CAMERA) return
        if (sel.type == StageTargetType.OBJECT_3D) {
            val targetObj = _uiState.value.project.camera3D.scene3DObjects.firstOrNull { it.id == sel.id }
            if (targetObj?.isLocked == true) {
                _uiState.update { it.copy(statusMessage = "Objeto '${targetObj.name}' travado — desbloqueie para mover.") }
                return
            }
        }
        val useLocalAxis = _uiState.value.project.camera3D.transformSpace == TransformSpaceMode.LOCAL
        updateSelectedObjectTransform { cur ->
            val nextS = if (kotlin.math.abs(scaleFactor - 1f) > 0.0005f) {
                (cur.scaleX * scaleFactor).coerceIn(0.1f, 12f)
            } else cur.scaleX
            val sRatio = if (cur.scaleX > 0.001f) nextS / cur.scaleX else 1f
            val (nextRx, nextRy, nextRz) = if (useLocalAxis && (dRotX != 0f || dRotY != 0f || dRotZ != 0f)) {
                Camera3DEngine.composeLocalAxisRotationEuler(
                    cur.rotX, cur.rotY, cur.rotZ,
                    dRotX, dRotY, dRotZ
                )
            } else {
                Triple(cur.rotX + dRotX, cur.rotY + dRotY, cur.rotZ + dRotZ)
            }
            cur.copy(
                x = (cur.x + dx).coerceIn(-2400f, 2400f),
                y = (cur.y + dy).coerceIn(-2400f, 2400f),
                z = (cur.z + dz).coerceIn(-2400f, 2400f),
                rotX = nextRx,
                rotY = nextRy,
                rotZ = nextRz,
                scaleX = (cur.scaleX * sRatio).coerceIn(0.1f, 12f),
                scaleY = (cur.scaleY * sRatio).coerceIn(0.1f, 12f),
                scaleZ = (cur.scaleZ * sRatio).coerceIn(0.1f, 12f)
            )
        }
        // Propagate translation to unlocked descendant objects parented to sel.id
        if (sel.type == StageTargetType.OBJECT_3D && (dx != 0f || dy != 0f || dz != 0f)) {
            _uiState.update { state ->
                val cam = state.project.camera3D
                val allObjs = cam.scene3DObjects
                val descendantIds = mutableSetOf<String>()
                var frontier = setOf(sel.id)
                var guard = 0
                while (frontier.isNotEmpty() && guard < 12) {
                    guard++
                    val children = allObjs.filter { it.parentId in frontier && it.id !in descendantIds && it.id != sel.id }.map { it.id }
                    if (children.isEmpty()) break
                    descendantIds.addAll(children)
                    frontier = children.toSet()
                }
                if (descendantIds.isEmpty()) return@update state
                val tickIdx = state.currentTimelineTick.coerceAtLeast(0)
                val updatedObjs = allObjs.map { obj ->
                    if (obj.id !in descendantIds || obj.isLocked) obj
                    else {
                        val base = Camera3DEngine.evaluateObjectTransformAtFrame(obj.keyframes, tickIdx, cam.autoInterpolate)
                            .copy(frameIndex = tickIdx)
                        val moved = base.copy(
                            x = (base.x + dx).coerceIn(-2400f, 2400f),
                            y = (base.y + dy).coerceIn(-2400f, 2400f),
                            z = (base.z + dz).coerceIn(-2400f, 2400f)
                        )
                        val kfs = (obj.keyframes.filterNot { it.frameIndex == tickIdx } + moved).sortedBy { it.frameIndex }
                        obj.copy(keyframes = kfs)
                    }
                }
                state.copy(
                    project = state.project.copy(
                        camera3D = cam.copy(scene3DObjects = updatedObjs),
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    fun addOrUpdateSelectedTargetKeyframe(easing: CameraEasingCurve? = null) {
        val sel = _uiState.value.stageSelection
        if (sel.type == StageTargetType.CAMERA) {
            addOrUpdateCameraKeyframeAtCurrentFrame(easing)
            return
        }
        updateSelectedObjectTransform { cur ->
            if (easing != null) cur.copy(easing = easing) else cur
        }
        val tickNum = _uiState.value.currentTimelineTick + 1
        _uiState.update { it.copy(statusMessage = "Chave de transformação salva em T$tickNum!") }
    }

    fun deleteSelectedTargetKeyframe(frameIndex: Int) {
        val sel = _uiState.value.stageSelection
        if (sel.type == StageTargetType.CAMERA) {
            deleteCameraKeyframeAt(frameIndex)
            return
        }
        _uiState.update { state ->
            val cam = state.project.camera3D
            val nextCam = when (sel.type) {
                StageTargetType.OBJECT_3D -> {
                    val objs = cam.scene3DObjects.map { obj ->
                        if (obj.id != sel.id) obj
                        else obj.copy(keyframes = obj.keyframes.filterNot { it.frameIndex == frameIndex })
                    }
                    cam.copy(scene3DObjects = objs)
                }
                StageTargetType.LAYER -> {
                    val tracks = cam.layerTransformTracks.map { tr ->
                        if (tr.layerId != sel.id) tr
                        else tr.copy(keyframes = tr.keyframes.filterNot { it.frameIndex == frameIndex })
                    }
                    cam.copy(layerTransformTracks = tracks)
                }
                StageTargetType.CAMERA -> cam
            }
            state.copy(
                project = state.project.copy(camera3D = nextCam, updatedAt = System.currentTimeMillis()),
                statusMessage = "Chave do elemento removida de T${frameIndex + 1}."
            )
        }
    }

    fun resetSelectedObjectTransformAtCurrentFrame() {
        val sel = _uiState.value.stageSelection
        if (sel.type == StageTargetType.CAMERA) {
            resetCameraAtCurrentFrame()
            return
        }
        updateSelectedObjectTransform { cur ->
            ObjectTransformKeyframe(frameIndex = cur.frameIndex, easing = cur.easing)
        }
        _uiState.update { it.copy(statusMessage = "Transformação do elemento zerada neste ponto.") }
    }

    fun addBuiltIn3DPrimitive(primitive: BuiltIn3DPrimitive) {
        pushCamera3DUndoSnapshot(coalesceMs = 0L)
        val (assetPath, sceneData) = Mesh3DImporter.createBuiltInSceneAsset(primitive)
        val obj = SceneObject3D(
            name = sceneData.name,
            meshAssetPath = assetPath,
            formatTag = "3D",
            keyframes = listOf(ObjectTransformKeyframe(frameIndex = 0, z = -40f))
        )
        _uiState.update { state ->
            val cam = state.project.camera3D
            state.copy(
                stageSelection = StageSelection(StageTargetType.OBJECT_3D, obj.id),
                stageFocusRequestNonce = state.stageFocusRequestNonce + 1,
                project = state.project.copy(
                    camera3D = cam.copy(
                        isEnabled = true,
                        cameraMode = CameraMode.MODE_3D,
                        scene3DObjects = cam.scene3DObjects + obj
                    ),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = "${sceneData.name} adicionado à cena 3D!"
            )
        }
        scheduleCamera3DSyncIfCoop()
    }

    fun importMultiple3DScenesFromUris(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (uris.size == 1) {
            import3DSceneFromUri(context, uris.first())
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(statusMessage = "Extraindo lote de ${uris.size} pacotes 3D (.zip/.rar) e texturas...") }
            val result = withContext(KodanimaDispatchers.networkIo) {
                runCatching { Mesh3DImporter.importMultipleFromUris(context, uris) }
                    .getOrElse { Batch3DImportResult.Error(it.localizedMessage ?: "Erro na importação em lote") }
            }
            val records = when (result) {
                is Batch3DImportResult.Success -> result.items
                is Batch3DImportResult.PartialSuccess -> result.items
                is Batch3DImportResult.Error -> {
                    _uiState.update { it.copy(statusMessage = result.message) }
                    return@launch
                }
            }
            if (records.isEmpty()) return@launch
            pushCamera3DUndoSnapshot(coalesceMs = 0L)
            val createdObjects = records.mapIndexed { idx, rec ->
                val fmt = rec.assetPath.substringAfterLast('.', "3D").uppercase().take(6)
                val xOffset = if (records.size > 1) (idx - (records.size - 1) * 0.5f) * 90f else 0f
                SceneObject3D(
                    name = rec.sceneData.name.ifBlank { "Objeto 3D ${idx + 1}" },
                    meshAssetPath = rec.assetPath,
                    formatTag = fmt,
                    keyframes = listOf(ObjectTransformKeyframe(frameIndex = 0, x = xOffset, z = -40f))
                )
            }
            val lastObj = createdObjects.last()
            val warnSuffix = if (result is Batch3DImportResult.PartialSuccess) {
                " (${result.failures.size} ignorado(s))"
            } else ""
            _uiState.update { state ->
                val cam = state.project.camera3D
                state.copy(
                    isCameraSideView3D = true,
                    stageSelection = StageSelection(StageTargetType.OBJECT_3D, lastObj.id),
                    stageFocusRequestNonce = state.stageFocusRequestNonce + 1,
                    project = state.project.copy(
                        camera3D = cam.copy(
                            isEnabled = true,
                            cameraMode = CameraMode.MODE_3D,
                            scene3DObjects = cam.scene3DObjects + createdObjects
                        ),
                        updatedAt = System.currentTimeMillis()
                    ),
                    statusMessage = "${createdObjects.size} objeto(s) 3D importado(s) em lote!$warnSuffix"
                )
            }
            scheduleCamera3DSyncIfCoop(includeTextures = true)
        }
    }

    fun import3DSceneFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(statusMessage = "Importando cena 3D e texturas UV...") }
            val result = withContext(KodanimaDispatchers.networkIo) {
                runCatching { Mesh3DImporter.importMultipleFromUris(context, listOf(uri)) }
                    .getOrElse { Batch3DImportResult.Error(it.localizedMessage ?: "Falha na leitura") }
            }
            val records = when (result) {
                is Batch3DImportResult.Success -> result.items
                is Batch3DImportResult.PartialSuccess -> result.items
                is Batch3DImportResult.Error -> {
                    _uiState.update {
                        it.copy(statusMessage = "Não foi possível ler a cena 3D: ${result.message}")
                    }
                    return@launch
                }
            }
            pushCamera3DUndoSnapshot(coalesceMs = 0L)
            val createdObjects = records.mapIndexed { idx, rec ->
                val fmt = rec.assetPath.substringAfterLast('.', "3D").uppercase().take(6)
                val xOffset = if (records.size > 1) (idx - (records.size - 1) * 0.5f) * 90f else 0f
                SceneObject3D(
                    name = rec.sceneData.name.ifBlank { "Objeto 3D" },
                    meshAssetPath = rec.assetPath,
                    formatTag = fmt,
                    keyframes = listOf(ObjectTransformKeyframe(frameIndex = 0, x = xOffset, z = -40f))
                )
            }
            val primaryRecord = records.first()
            val primaryObj = createdObjects.first()
            val sceneData = primaryRecord.sceneData
            _uiState.update { state ->
                val cam = state.project.camera3D
                state.copy(
                    isCameraSideView3D = true,
                    stageSelection = StageSelection(StageTargetType.OBJECT_3D, primaryObj.id),
                    stageFocusRequestNonce = state.stageFocusRequestNonce + 1,
                    project = state.project.copy(
                        camera3D = cam.copy(
                            isEnabled = true,
                            cameraMode = CameraMode.MODE_3D,
                            scene3DObjects = cam.scene3DObjects + createdObjects
                        ),
                        updatedAt = System.currentTimeMillis()
                    ),
                    statusMessage = buildString {
                        if (createdObjects.size > 1) {
                            append("${createdObjects.size} objetos do pacote '${primaryObj.name}' importados!")
                        } else {
                            append("Cena 3D '${primaryObj.name}' (${sceneData.totalTriangles} triângulos")
                            if (sceneData.hasBones) append(" • ${sceneData.bones.size} ossos")
                            if (sceneData.hasAnimations) append(" • ${sceneData.animData?.clips?.size ?: 1} anim.")
                            append(") importada!")
                        }
                    }
                )
            }
            scheduleCamera3DSyncIfCoop(includeTextures = true)
            if (_uiState.value.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
                withContext(KodanimaDispatchers.networkIo) {
                    runCatching {
                        val f = java.io.File(primaryRecord.assetPath)
                        if (f.exists() && f.length() in 1L..(6L * 1024L * 1024L)) {
                            multiplayerEngine.sendScene3DAsset(
                                senderId = _uiState.value.userAccount.id,
                                objectId = primaryObj.id,
                                fileName = f.name,
                                rawBytes = f.readBytes()
                            )
                        }
                    }
                }
            }
        }
    }

    fun toggleSceneObject3DVisibility(objectId: String) {
        _uiState.update { state ->
            val cam = state.project.camera3D
            val objs = cam.scene3DObjects.map { if (it.id == objectId) it.copy(isVisible = !it.isVisible) else it }
            state.copy(
                project = state.project.copy(
                    camera3D = cam.copy(scene3DObjects = objs),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        scheduleCamera3DSyncIfCoop()
    }

    fun deleteSceneObject3D(objectId: String) {
        pushCamera3DUndoSnapshot(coalesceMs = 0L)
        _uiState.update { state ->
            val cam = state.project.camera3D
            val objs = cam.scene3DObjects.filterNot { it.id == objectId }
            val nextSel = if (state.stageSelection.type == StageTargetType.OBJECT_3D && state.stageSelection.id == objectId) {
                StageSelection(StageTargetType.CAMERA, "camera")
            } else state.stageSelection
            state.copy(
                stageSelection = nextSel,
                project = state.project.copy(
                    camera3D = cam.copy(scene3DObjects = objs),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = "Objeto 3D removido da cena."
            )
        }
        scheduleCamera3DSyncIfCoop()
    }

    fun setSceneObject3DTint(objectId: String, colorArgb: Long) {
        _uiState.update { state ->
            val cam = state.project.camera3D
            val objs = cam.scene3DObjects.map { if (it.id == objectId) it.copy(colorTint = colorArgb) else it }
            state.copy(
                project = state.project.copy(
                    camera3D = cam.copy(scene3DObjects = objs),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        scheduleCamera3DSyncIfCoop()
    }

    // --- Estúdio 3D: 3 Rodas (UVs, Shader, Iluminação, Nodes & Pintura 3D) ---

    fun toggleStudio3DThreeWheels() {
        _uiState.update { state ->
            val nextOpen = !state.isStudio3DThreeWheelsOpen
            val fallbackObjId = state.project.camera3D.scene3DObjects.firstOrNull()?.id
            val nextSel = if (nextOpen && state.stageSelection.type != StageTargetType.OBJECT_3D && fallbackObjId != null) {
                StageSelection(StageTargetType.OBJECT_3D, fallbackObjId)
            } else state.stageSelection
            state.copy(
                isStudio3DThreeWheelsOpen = nextOpen,
                stageSelection = nextSel
            )
        }
    }

    fun closeStudio3DThreeWheels() {
        _uiState.update { it.copy(isStudio3DThreeWheelsOpen = false) }
    }

    fun toggleStudio3DOutliner() {
        _uiState.update { it.copy(isStudio3DOutlinerOpen = !it.isStudio3DOutlinerOpen) }
    }

    fun closeStudio3DOutliner() {
        _uiState.update { it.copy(isStudio3DOutlinerOpen = false) }
    }

    fun selectStageCameraPreset(preset: StageCameraPreset) {
        _uiState.update {
            it.copy(
                stageCameraPreset = preset,
                stageCameraPresetNonce = it.stageCameraPresetNonce + 1,
                statusMessage = if (preset == StageCameraPreset.SCENE_CAMERA) {
                    "Câmera 3D: Alinhada à Câmera da Cena"
                } else {
                    "Câmera 3D: ${preset.labelPt}"
                }
            )
        }
    }

    fun toggleSceneObjectLock(objectId: String) {
        pushCamera3DUndoSnapshot(coalesceMs = 0L)
        _uiState.update { state ->
            val cam = state.project.camera3D
            var lockedNow = false
            var objName = "Objeto 3D"
            val objs = cam.scene3DObjects.map { obj ->
                if (obj.id != objectId) obj
                else {
                    lockedNow = !obj.isLocked
                    objName = obj.name
                    obj.copy(isLocked = lockedNow)
                }
            }
            state.copy(
                project = state.project.copy(
                    camera3D = cam.copy(scene3DObjects = objs),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = if (lockedNow) "Objeto '$objName' travado." else "Objeto '$objName' destravado."
            )
        }
        scheduleCamera3DSyncIfCoop()
    }

    fun setSceneObjectParent(objectId: String, parentId: String?) {
        val cleanParent = parentId?.takeIf { it.isNotBlank() && it != objectId }
        pushCamera3DUndoSnapshot(coalesceMs = 0L)
        _uiState.update { state ->
            val cam = state.project.camera3D
            val objs = cam.scene3DObjects
            // Prevent circular parenting cycles
            if (cleanParent != null) {
                var walker: String? = cleanParent
                var depth = 0
                while (walker != null && depth < 16) {
                    if (walker == objectId) {
                        return@update state.copy(statusMessage = "Hierarquia circular ignorada.")
                    }
                    walker = objs.firstOrNull { it.id == walker }?.parentId
                    depth++
                }
            }
            val nextObjs = objs.map { obj ->
                if (obj.id == objectId) obj.copy(parentId = cleanParent) else obj
            }
            val parentName = nextObjs.firstOrNull { it.id == cleanParent }?.name
            state.copy(
                project = state.project.copy(
                    camera3D = cam.copy(scene3DObjects = nextObjs),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = if (parentName != null) "Parenteado a '$parentName'" else "Parenting removido."
            )
        }
        scheduleCamera3DSyncIfCoop()
    }

    fun toggleStageOrbitInertia() {
        _uiState.update { state ->
            val cam = state.project.camera3D
            val next = !cam.orbitInertiaEnabled
            state.copy(
                project = state.project.copy(
                    camera3D = cam.copy(orbitInertiaEnabled = next),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = if (next) "Inércia orbital ativada" else "Inércia orbital desativada"
            )
        }
    }

    fun updateStageLighting(
        ambientIntensity: Float? = null,
        directionalIntensity: Float? = null,
        azimuthDeg: Float? = null,
        elevationDeg: Float? = null
    ) {
        _uiState.update { state ->
            val cam = state.project.camera3D
            val nextCam = cam.copy(
                ambientLightIntensity = (ambientIntensity ?: cam.ambientLightIntensity).coerceIn(0f, 1.5f),
                directionalLightIntensity = (directionalIntensity ?: cam.directionalLightIntensity).coerceIn(0f, 3.0f),
                directionalLightAzimuthDeg = azimuthDeg ?: cam.directionalLightAzimuthDeg,
                directionalLightElevationDeg = (elevationDeg ?: cam.directionalLightElevationDeg).coerceIn(-89f, 89f)
            )
            state.copy(
                project = state.project.copy(
                    camera3D = nextCam,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun updateActiveCameraFov(fovDeg: Float) {
        val clamped = fovDeg.coerceIn(18f, 120f)
        pushCamera3DUndoSnapshot(coalesceMs = 450L)
        _uiState.update { state ->
            val tickIdx = state.currentTimelineTick.coerceAtLeast(0)
            val cam = state.project.camera3D
            val base = Camera3DEngine.evaluateCameraAtFrame(cam, tickIdx)
                .copy(frameIndex = tickIdx, fovDegrees = clamped)
            val nextKfs = (cam.keyframes.filterNot { it.frameIndex == tickIdx } + base).sortedBy { it.frameIndex }
            state.copy(
                project = state.project.copy(
                    camera3D = cam.copy(isEnabled = true, keyframes = nextKfs),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        scheduleCamera3DSyncIfCoop()
    }

    fun setStudio3DTransformGizmoMode(mode: Int) {
        val toolAction = when (mode) {
            1 -> CameraToolAction.PAN_2D
            2 -> CameraToolAction.ROTATE_Z
            3 -> CameraToolAction.ZOOM
            else -> CameraToolAction.ORBIT_3D
        }
        _uiState.update {
            it.copy(
                studio3DTransformShortcutMode = mode.coerceIn(0, 3),
                cameraToolAction = toolAction
            )
        }
    }

    fun setStudio3DAxisLock(axis: Int) {
        _uiState.update { it.copy(studio3DActiveAxisLock = axis.coerceIn(0, 3)) }
    }

    fun toggleStudio3DSplitNodes() {
        _uiState.update { state ->
            val nextOpen = !state.isStudio3DSplitNodesOpen
            val fallbackObjId = state.project.camera3D.scene3DObjects.firstOrNull()?.id
            val nextSel = if (nextOpen && state.stageSelection.type != StageTargetType.OBJECT_3D && fallbackObjId != null) {
                StageSelection(StageTargetType.OBJECT_3D, fallbackObjId)
            } else state.stageSelection
            state.copy(
                isStudio3DSplitNodesOpen = nextOpen,
                isStudio3DUvPaintScreenOpen = if (nextOpen) false else state.isStudio3DUvPaintScreenOpen,
                isStudio3DUvEditorOpen = if (nextOpen) false else state.isStudio3DUvEditorOpen,
                isCameraSideView3D = if (nextOpen) true else state.isCameraSideView3D,
                stageSelection = nextSel
            )
        }
        updateUndoRedoAvailability()
    }

    fun closeStudio3DSplitNodes() {
        _uiState.update { it.copy(isStudio3DSplitNodesOpen = false) }
        updateUndoRedoAvailability()
    }

    fun openStudio3DUvPaintScreen() {
        _uiState.update { state ->
            val fallbackObjId = state.project.camera3D.scene3DObjects.firstOrNull()?.id
            val nextSel = if (state.stageSelection.type != StageTargetType.OBJECT_3D && fallbackObjId != null) {
                StageSelection(StageTargetType.OBJECT_3D, fallbackObjId)
            } else state.stageSelection
            state.copy(
                isStudio3DUvPaintScreenOpen = true,
                isStudio3DThreeWheelsOpen = false,
                isStudio3DSplitNodesOpen = false,
                isStudio3DUvEditorOpen = false,
                studio3DPaintEnabled = true,
                stageSelection = nextSel
            )
        }
        updateUndoRedoAvailability()
    }

    fun closeStudio3DUvPaintScreen() {
        _uiState.update { it.copy(isStudio3DUvPaintScreenOpen = false) }
        updateUndoRedoAvailability()
    }

    fun openStudio3DUvEditor() {
        _uiState.update { state ->
            val fallbackObjId = state.project.camera3D.scene3DObjects.firstOrNull()?.id
            val nextSel = if (state.stageSelection.type != StageTargetType.OBJECT_3D && fallbackObjId != null) {
                StageSelection(StageTargetType.OBJECT_3D, fallbackObjId)
            } else state.stageSelection
            state.copy(
                isStudio3DUvEditorOpen = true,
                isStudio3DThreeWheelsOpen = false,
                isStudio3DSplitNodesOpen = false,
                isStudio3DUvPaintScreenOpen = false,
                stageSelection = nextSel
            )
        }
        updateUndoRedoAvailability()
    }

    fun closeStudio3DUvEditor() {
        _uiState.update { it.copy(isStudio3DUvEditorOpen = false) }
        updateUndoRedoAvailability()
    }

    fun updateSceneObjectUvVertices(
        objectId: String,
        updatedFlatUvs: List<Float>,
        coalesceMs: Long = 350L
    ) {
        pushCamera3DUndoSnapshot(coalesceMs = coalesceMs)
        _uiState.update { state ->
            val cam = state.project.camera3D
            val objs = cam.scene3DObjects.map { obj ->
                if (obj.id != objectId) obj
                else {
                    val slots = obj.uvSlots.ifEmpty { listOf(ObjectUVMapSlot()) }.toMutableList()
                    val idx = obj.activeUvSlotIndex.coerceIn(0, slots.lastIndex)
                    slots[idx] = slots[idx].copy(customUvs = updatedFlatUvs)
                    obj.copy(uvSlots = slots, activeUvSlotIndex = idx)
                }
            }
            val updatedProj = state.project.copy(
                camera3D = cam.copy(scene3DObjects = objs),
                updatedAt = System.currentTimeMillis()
            )
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                studio3DMeshRevision = state.studio3DMeshRevision + 1,
                project = updatedProj
            )
        }
        scheduleCamera3DSyncIfCoop()
    }

    fun resetSceneObjectCustomUvs(objectId: String) {
        pushCamera3DUndoSnapshot(coalesceMs = 0L)
        _uiState.update { state ->
            val cam = state.project.camera3D
            val objs = cam.scene3DObjects.map { obj ->
                if (obj.id != objectId) obj
                else {
                    val slots = obj.uvSlots.ifEmpty { listOf(ObjectUVMapSlot()) }.toMutableList()
                    val idx = obj.activeUvSlotIndex.coerceIn(0, slots.lastIndex)
                    slots[idx] = slots[idx].copy(customUvs = emptyList())
                    obj.copy(uvSlots = slots, activeUvSlotIndex = idx)
                }
            }
            val updatedProj = state.project.copy(
                camera3D = cam.copy(scene3DObjects = objs),
                updatedAt = System.currentTimeMillis()
            )
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                studio3DMeshRevision = state.studio3DMeshRevision + 1,
                project = updatedProj,
                statusMessage = "Malha UV restaurada para a projeção padrão."
            )
        }
        scheduleCamera3DSyncIfCoop()
    }

    fun setStageShadingMode(mode: StageShadingMode) {
        pushCamera3DUndoSnapshot(coalesceMs = 0L)
        _uiState.update { state ->
            val cam = state.project.camera3D
            state.copy(
                project = state.project.copy(
                    camera3D = cam.copy(shadingMode = mode),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = "Visualização 3D: ${mode.labelPt}"
            )
        }
        scheduleCamera3DSyncIfCoop()
    }

    fun toggleStageFloorGrid() {
        pushCamera3DUndoSnapshot(coalesceMs = 0L)
        _uiState.update { state ->
            val cam = state.project.camera3D
            val nextGrid = !cam.showFloorGrid
            state.copy(
                project = state.project.copy(
                    camera3D = cam.copy(showFloorGrid = nextGrid),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = if (nextGrid) "Grade do chão visível" else "Grade do chão oculta (limpa para render)"
            )
        }
        scheduleCamera3DSyncIfCoop()
    }

    fun setStageTransformSpace(space: TransformSpaceMode) {
        pushCamera3DUndoSnapshot(coalesceMs = 0L)
        _uiState.update { state ->
            val cam = state.project.camera3D
            state.copy(
                project = state.project.copy(
                    camera3D = cam.copy(transformSpace = space),
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = "Eixo de rotação: ${space.labelPt}"
            )
        }
    }

    fun saveCustomShaderNodePreset(name: String, graph: ShaderNodeGraph) {
        val cleanName = name.trim().ifBlank { "Meu Node ${_uiState.value.customShaderNodePresets.size + 1}" }
        val preset = CustomShaderNodePreset(name = cleanName, graph = graph.copy(enabled = true, presetName = cleanName))
        _uiState.update {
            it.copy(
                customShaderNodePresets = listOf(preset) + it.customShaderNodePresets,
                statusMessage = "Node próprio '$cleanName' salvo!"
            )
        }
    }

    fun applyCustomShaderNodePreset(objectId: String, preset: CustomShaderNodePreset) {
        updateSceneObject3D(objectId) { obj ->
            obj.copy(nodeGraph = preset.graph.copy(enabled = true, presetName = preset.name))
        }
        _uiState.update { it.copy(statusMessage = "Node próprio '${preset.name}' aplicado!") }
    }

    fun deleteCustomShaderNodePreset(presetId: String) {
        _uiState.update {
            it.copy(customShaderNodePresets = it.customShaderNodePresets.filterNot { p -> p.id == presetId })
        }
    }

    fun exportSelected3DObjectToUri(context: Context, objectId: String, uri: Uri) {
        val obj = _uiState.value.project.camera3D.scene3DObjects.firstOrNull { it.id == objectId }
        if (obj == null) {
            _uiState.update { it.copy(statusMessage = "Selecione um objeto 3D para exportar.") }
            return
        }
        val meshData = Mesh3DImporter.getOrLoadMesh(obj.meshAssetPath)
        if (meshData == null) {
            _uiState.update { it.copy(statusMessage = "Malha 3D não encontrada para exportar.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(statusMessage = "Exportando objeto 3D + UV em ZIP...") }
            val ok = withContext(KodanimaDispatchers.networkIo) {
                runCatching {
                    val zipBytes = Mesh3DImporter.exportSceneObject3DAsObjZipBytes(obj, meshData)
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(zipBytes)
                        out.flush()
                    }
                    true
                }.getOrDefault(false)
            }
            _uiState.update {
                it.copy(
                    statusMessage = if (ok) "Objeto '${obj.name}' (.obj + .mtl + textura UV) exportado!"
                    else "Falha ao exportar objeto 3D."
                )
            }
        }
    }

    fun toggleStudio3DUVUnfold() {
        _uiState.update { it.copy(isStudio3DUVUnfoldOpen = !it.isStudio3DUVUnfoldOpen) }
    }

    fun setStudio3DPaintEnabled(enabled: Boolean) {
        _uiState.update { state ->
            val fallbackObjId = state.project.camera3D.scene3DObjects.firstOrNull()?.id
            val nextSel = if (enabled && state.stageSelection.type != StageTargetType.OBJECT_3D && fallbackObjId != null) {
                StageSelection(StageTargetType.OBJECT_3D, fallbackObjId)
            } else state.stageSelection
            state.copy(
                studio3DPaintEnabled = enabled,
                stageSelection = nextSel,
                statusMessage = if (enabled) "Pintura 3D ativada — toque no objeto ou no UV!" else "Pintura 3D pausada"
            )
        }
    }

    fun setStudio3DPaintTool(tool: Estudio3DPaintTool) {
        _uiState.update { it.copy(studio3DPaintTool = tool) }
    }

    fun setStudio3DPaintSize(size: Float) {
        _uiState.update { it.copy(studio3DPaintSize = size.coerceIn(2f, 96f)) }
    }

    fun setStudio3DPaintOpacity(opacity: Float) {
        _uiState.update { it.copy(studio3DPaintOpacity = opacity.coerceIn(0.05f, 1f)) }
    }

    fun setStudio3DSymmetryAxis(axis: Symmetry3DAxis) {
        _uiState.update {
            it.copy(
                studio3DSymmetryAxis = axis,
                statusMessage = if (axis == Symmetry3DAxis.NONE) "Simetria 3D desativada" else "Simetria 3D: ${axis.labelPt}"
            )
        }
    }

    fun applyUvSeamPaddingToSelectedObject(objectId: String? = null, radiusPx: Int = 4) {
        val stateNow = _uiState.value
        val targetId = objectId
            ?: stateNow.stageSelection.id.takeIf { stateNow.stageSelection.type == StageTargetType.OBJECT_3D }
            ?: stateNow.project.camera3D.scene3DObjects.firstOrNull()?.id
            ?: return
        var syncedObj: SceneObject3D? = null
        _uiState.update { state ->
            val cam = state.project.camera3D
            val objs = cam.scene3DObjects.map { obj ->
                if (obj.id != targetId) obj
                else {
                    val flushed = Studio3DPaintEngine.flushActivePaintSession(obj)
                    val layers = flushed.paintLayers
                    if (layers.isEmpty()) flushed
                    else {
                        val idx = flushed.activePaintLayerIndex.coerceIn(0, layers.lastIndex)
                        val padded = Studio3DPaintEngine.applyUvSeamPaddingToLayer(layers[idx], radiusPx)
                        val nextLayers = layers.toMutableList().apply { set(idx, padded) }
                        flushed.copy(paintLayers = nextLayers).also { syncedObj = it }
                    }
                }
            }
            val updatedProj = state.project.copy(
                camera3D = cam.copy(scene3DObjects = objs),
                updatedAt = System.currentTimeMillis()
            )
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                studio3DMeshRevision = state.studio3DMeshRevision + 1,
                project = updatedProj,
                statusMessage = "Sangria UV (${radiusPx}px) aplicada nas costuras!"
            )
        }
        if (syncedObj != null) {
            scheduleObject3DTexSyncIfCoop(targetId)
        }
    }

    fun updateSceneObject3D(objectId: String, bumpRevision: Boolean = true, transform: (SceneObject3D) -> SceneObject3D) {
        pushCamera3DUndoSnapshot(coalesceMs = 600L)
        _uiState.update { state ->
            val cam = state.project.camera3D
            val objs = cam.scene3DObjects.map { if (it.id == objectId) transform(it) else it }
            state.copy(
                studio3DMeshRevision = if (bumpRevision) state.studio3DMeshRevision + 1 else state.studio3DMeshRevision,
                project = state.project.copy(
                    camera3D = cam.copy(scene3DObjects = objs),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        scheduleCamera3DSyncIfCoop()
    }

    fun paintSceneObjectSurfaceSegment(
        objectId: String,
        u0: Float,
        v0: Float,
        u1: Float,
        v1: Float,
        hitWorldX: Float? = null,
        hitWorldY: Float? = null,
        hitWorldZ: Float? = null,
        hitSubMeshIndex: Int = -1
    ) {
        var needsFlushSync = false
        _uiState.update { state ->
            val cam = state.project.camera3D
            val preset = state.activeBrushPreset
            val customParams = if (preset.id !in 1..12 || preset.dynamicParams != BrushDynamicParams()) {
                preset.dynamicParams.toCompactJson()
            } else null

            var sampledColor: Int? = null
            val objs = cam.scene3DObjects.map { obj ->
                if (obj.id != objectId) obj
                else {
                    val outcome = Studio3DPaintEngine.paintStrokeLive(
                        obj = obj,
                        u0 = u0,
                        v0 = v0,
                        u1 = u1,
                        v1 = v1,
                        tool = state.studio3DPaintTool,
                        colorArgb = state.currentColor,
                        brushSizePx = state.studio3DPaintSize,
                        opacity = state.studio3DPaintOpacity,
                        brushPresetId = preset.id,
                        customBrushParams = customParams,
                        symmetryAxis = state.studio3DSymmetryAxis,
                        hitWorldX = hitWorldX,
                        hitWorldY = hitWorldY,
                        hitWorldZ = hitWorldZ,
                        hitSubMeshIndex = hitSubMeshIndex
                    )
                    if (outcome.pickedColorArgb != null) {
                        sampledColor = outcome.pickedColorArgb
                    }
                    if (outcome.requiresImmediateFlush) {
                        needsFlushSync = true
                    }
                    outcome.updatedObject
                }
            }

            val eyedropColor = sampledColor
            if (eyedropColor != null) {
                state.copy(
                    currentColor = eyedropColor.toLong() and 0xFFFFFFFFL,
                    statusMessage = "Cor capturada da superfície 3D!"
                )
            } else {
                val updatedProj = state.project.copy(
                    camera3D = cam.copy(scene3DObjects = objs),
                    updatedAt = System.currentTimeMillis()
                )
                multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                state.copy(
                    studio3DMeshRevision = state.studio3DMeshRevision + 1,
                    project = updatedProj
                )
            }
        }
        if (needsFlushSync) {
            scheduleObject3DTexSyncIfCoop(objectId)
            updateUndoRedoAvailability()
        }
    }

    fun finishStudio3DPaintStroke(objectId: String? = null) {
        val stNow = _uiState.value
        val targetId = objectId
            ?: stNow.stageSelection.id.takeIf { stNow.stageSelection.type == StageTargetType.OBJECT_3D }
            ?: stNow.project.camera3D.scene3DObjects.firstOrNull()?.id
            ?: return
        _uiState.update { state ->
            val cam = state.project.camera3D
            val objs = cam.scene3DObjects.map { obj ->
                if (obj.id != targetId) obj else Studio3DPaintEngine.flushActivePaintSession(obj)
            }
            val updatedProj = state.project.copy(
                camera3D = cam.copy(scene3DObjects = objs),
                updatedAt = System.currentTimeMillis()
            )
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                studio3DMeshRevision = state.studio3DMeshRevision + 1,
                project = updatedProj
            )
        }
        scheduleObject3DTexSyncIfCoop(targetId)
        updateUndoRedoAvailability()
    }

    fun mergeSceneObjectPaintLayers(objectId: String) {
        pushCamera3DUndoSnapshot(coalesceMs = 0L)
        var syncedObj: SceneObject3D? = null
        val tierTexPx = HardwareCapabilitiesEngine.currentProfile.max3DPaintTexturePx
        _uiState.update { state ->
            val cam = state.project.camera3D
            val objs = cam.scene3DObjects.map { obj ->
                if (obj.id != objectId) obj
                else {
                    val firstSm = Mesh3DImporter.getOrLoadMesh(obj.meshAssetPath)?.subMeshes?.firstOrNull()
                    val mergedB64 = Studio3DPaintEngine.mergePaintLayersIntoSingleUv(obj, firstSm, texSize = tierTexPx)
                    val activeSlot = obj.uvSlots.getOrNull(obj.activeUvSlotIndex) ?: obj.uvSlots.firstOrNull() ?: ObjectUVMapSlot()
                    val mergedSlot = activeSlot.copy(
                        name = "UV Mesclado",
                        textureBase64 = mergedB64
                    )
                    val nextObj = obj.copy(
                        uvSlots = listOf(mergedSlot),
                        activeUvSlotIndex = 0,
                        paintLayers = emptyList(),
                        activePaintLayerIndex = 0,
                        bakedTextureBase64 = mergedB64
                    )
                    syncedObj = nextObj
                    nextObj
                }
            }
            val updatedProj = state.project.copy(
                camera3D = cam.copy(scene3DObjects = objs),
                updatedAt = System.currentTimeMillis()
            )
            multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
            state.copy(
                studio3DMeshRevision = state.studio3DMeshRevision + 1,
                project = updatedProj,
                statusMessage = "Camadas mescladas em 1 UV só!"
            )
        }
        syncedObj?.let { obj ->
            if (_uiState.value.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
                multiplayerEngine.sendObject3DTextureSync(_uiState.value.userAccount.id, obj)
            }
        }
    }

    fun applySceneObjectSlotTextureUri(context: Context, objectId: String, slotIndex: Int, uri: Uri) {
        viewModelScope.launch {
            val encodedB64 = withContext(KodanimaDispatchers.networkIo) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val decoded = android.graphics.BitmapFactory.decodeStream(stream) ?: return@use null
                        val maxDim = 512
                        val w = decoded.width.coerceAtLeast(1)
                        val h = decoded.height.coerceAtLeast(1)
                        val scaled = if (w > maxDim || h > maxDim) {
                            val ratio = maxDim.toFloat() / max(w, h).toFloat()
                            val tw = (w * ratio).roundToInt().coerceAtLeast(1)
                            val th = (h * ratio).roundToInt().coerceAtLeast(1)
                            android.graphics.Bitmap.createScaledBitmap(decoded, tw, th, true).also {
                                if (it !== decoded && !decoded.isRecycled) decoded.recycle()
                            }
                        } else decoded
                        val b64 = Studio3DPaintEngine.encodeBitmapToPngBase64(scaled)
                        if (!scaled.isRecycled) scaled.recycle()
                        b64
                    }
                }.getOrNull()
            }
            if (encodedB64.isNullOrBlank()) {
                _uiState.update { it.copy(statusMessage = "Não foi possível carregar a textura selecionada.") }
                return@launch
            }
            var syncedObj: SceneObject3D? = null
            _uiState.update { state ->
                val cam = state.project.camera3D
                val objs = cam.scene3DObjects.map { obj ->
                    if (obj.id != objectId) obj
                    else {
                        val slots = obj.uvSlots.ifEmpty { listOf(ObjectUVMapSlot()) }.toMutableList()
                        val idx = slotIndex.coerceIn(0, slots.lastIndex)
                        slots[idx] = slots[idx].copy(textureBase64 = encodedB64, textureUri = uri.toString())
                        val nextObj = obj.copy(
                            uvSlots = slots,
                            activeUvSlotIndex = idx,
                            bakedTextureBase64 = null
                        )
                        syncedObj = nextObj
                        nextObj
                    }
                }
                val updatedProj = state.project.copy(
                    camera3D = cam.copy(scene3DObjects = objs),
                    updatedAt = System.currentTimeMillis()
                )
                multiplayerEngine.updateHostedProjectSnapshot(updatedProj)
                state.copy(
                    studio3DMeshRevision = state.studio3DMeshRevision + 1,
                    project = updatedProj,
                    statusMessage = "Textura aplicada ao UVMap!"
                )
            }
            syncedObj?.let { obj ->
                if (_uiState.value.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
                    multiplayerEngine.sendObject3DTextureSync(_uiState.value.userAccount.id, obj)
                }
            }
        }
    }

    private fun scheduleCamera3DSyncIfCoop(includeTextures: Boolean = false) {
        val role = _uiState.value.multiplayerRole
        if (role == com.example.model.MultiplayerRole.NONE) return
        multiplayerEngine.updateHostedProjectSnapshot(_uiState.value.project)
        debouncedCamera3DSyncJob?.cancel()
        debouncedCamera3DSyncJob = viewModelScope.launch(KodanimaDispatchers.networkIo) {
            delay(90L)
            val snap = _uiState.value
            if (snap.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
                multiplayerEngine.sendCamera3DSync(snap.userAccount.id, snap.project.camera3D, includeTextures = includeTextures)
            }
        }
    }

    private fun scheduleObject3DTexSyncIfCoop(objectId: String) {
        val role = _uiState.value.multiplayerRole
        if (role == com.example.model.MultiplayerRole.NONE) return
        debouncedObjTexSyncJob?.cancel()
        debouncedObjTexSyncJob = viewModelScope.launch(KodanimaDispatchers.networkIo) {
            delay(180L)
            val snap = _uiState.value
            val obj = snap.project.camera3D.scene3DObjects.firstOrNull { it.id == objectId } ?: return@launch
            if (snap.multiplayerRole != com.example.model.MultiplayerRole.NONE) {
                multiplayerEngine.sendObject3DTextureSync(snap.userAccount.id, obj)
            }
        }
    }

    // ============================================================================================
    // FLASH CS3-STYLE SYMBOL SYSTEM (MASTER / INSTANCE / NESTING / EDIT-IN-PLACE / 3D TWEENING)
    // ============================================================================================

    fun canonicalProject(state: EditorUiState = _uiState.value): AnimationProject {
        val stack = state.symbolEditStack
        if (stack.isEmpty()) return state.project
        val symMap = state.project.symbols.associateBy { it.id }.toMutableMap()
        val top = stack.last()
        symMap[top.symbolId]?.let { existing ->
            val computedTicks = max(1, TimelineTrackEngine.computeTotalTicks(state.project))
            symMap[top.symbolId] = existing.copy(
                internalFrames = state.project.frames,
                totalInternalTicks = computedTicks,
                symbolInstances = state.project.symbolInstances
            )
        }
        for (i in stack.lastIndex - 1 downTo 0) {
            val childCrumb = stack[i + 1]
            val crumb = stack[i]
            symMap[crumb.symbolId]?.let { existing ->
                val tempProj = state.project.copy(
                    frames = childCrumb.parentFrames,
                    symbolInstances = childCrumb.parentSymbolInstances
                )
                symMap[crumb.symbolId] = existing.copy(
                    internalFrames = childCrumb.parentFrames,
                    totalInternalTicks = max(1, TimelineTrackEngine.computeTotalTicks(tempProj)),
                    symbolInstances = childCrumb.parentSymbolInstances
                )
            }
        }
        val orderedSymbols = state.project.symbols.map { symMap[it.id] ?: it }
        val rootCrumb = stack.first()
        return state.project.copy(
            frames = rootCrumb.parentFrames,
            symbolInstances = rootCrumb.parentSymbolInstances,
            symbols = orderedSymbols
        )
    }

    fun activeSymbolDefinition(state: EditorUiState = _uiState.value): TimelineSymbolDefinition? {
        val top = state.symbolEditStack.lastOrNull() ?: return null
        return state.project.symbols.firstOrNull { it.id == top.symbolId }
    }

    private fun syncActiveSymbolSnapshot(state: EditorUiState): EditorUiState {
        if (state.symbolEditStack.isEmpty()) return state
        val top = state.symbolEditStack.last()
        val computedTicks = max(1, TimelineTrackEngine.computeTotalTicks(state.project))
        val updatedSymbols = state.project.symbols.map { sym ->
            if (sym.id == top.symbolId) {
                sym.copy(
                    internalFrames = state.project.frames,
                    totalInternalTicks = computedTicks,
                    symbolInstances = state.project.symbolInstances
                )
            } else sym
        }
        return state.copy(project = state.project.copy(symbols = updatedSymbols))
    }

    fun toggleTimelineFrameSelection(frameIndex: Int, additive: Boolean = true) {
        _uiState.update { state ->
            val maxIdx = (state.project.frames.size - 1).coerceAtLeast(0)
            val safe = frameIndex.coerceIn(0, maxIdx)
            val next = if (!additive) {
                if (state.selectedTimelineFrames == setOf(safe)) emptySet() else setOf(safe)
            } else {
                if (safe in state.selectedTimelineFrames) state.selectedTimelineFrames - safe
                else state.selectedTimelineFrames + safe
            }
            state.copy(selectedTimelineFrames = next)
        }
    }

    fun toggleTimelineLayerSelection(layerIndex: Int, additive: Boolean = true) {
        _uiState.update { state ->
            val maxLayer = ((state.project.frames.maxOfOrNull { it.layers.size } ?: 1) - 1).coerceAtLeast(0)
            val safe = layerIndex.coerceIn(0, maxLayer)
            val next = if (!additive) {
                if (state.selectedTimelineLayers == setOf(safe)) emptySet() else setOf(safe)
            } else {
                if (safe in state.selectedTimelineLayers) state.selectedTimelineLayers - safe
                else state.selectedTimelineLayers + safe
            }
            state.copy(selectedTimelineLayers = next)
        }
    }

    fun toggleTimelineCellSelection(layerIndex: Int, frameIndex: Int, additive: Boolean = true) {
        _uiState.update { state ->
            val maxFrame = (state.project.frames.size - 1).coerceAtLeast(0)
            val maxLayer = ((state.project.frames.maxOfOrNull { it.layers.size } ?: 1) - 1).coerceAtLeast(0)
            val key = layerIndex.coerceIn(0, maxLayer) to frameIndex.coerceIn(0, maxFrame)
            val next = if (!additive) {
                if (state.selectedTimelineCellKeys == setOf(key)) emptySet() else setOf(key)
            } else {
                if (key in state.selectedTimelineCellKeys) state.selectedTimelineCellKeys - key
                else state.selectedTimelineCellKeys + key
            }
            state.copy(selectedTimelineCellKeys = next)
        }
    }

    fun selectTimelineCellRange(startLayer: Int, endLayer: Int, startFrame: Int, endFrame: Int) {
        _uiState.update { state ->
            val maxFrame = (state.project.frames.size - 1).coerceAtLeast(0)
            val maxLayer = ((state.project.frames.maxOfOrNull { it.layers.size } ?: 1) - 1).coerceAtLeast(0)
            val l0 = min(startLayer, endLayer).coerceIn(0, maxLayer)
            val l1 = max(startLayer, endLayer).coerceIn(0, maxLayer)
            val f0 = min(startFrame, endFrame).coerceIn(0, maxFrame)
            val f1 = max(startFrame, endFrame).coerceIn(0, maxFrame)
            val keys = buildSet {
                for (l in l0..l1) {
                    for (f in f0..f1) {
                        add(l to f)
                    }
                }
            }
            state.copy(selectedTimelineCellKeys = keys)
        }
    }

    fun clearTimelineSelection() {
        _uiState.update {
            it.copy(
                selectedTimelineFrames = emptySet(),
                selectedTimelineLayers = emptySet(),
                selectedTimelineCellKeys = emptySet()
            )
        }
    }

    fun openCreateSymbolDialog() {
        _uiState.update { it.copy(isCreateSymbolDialogOpen = true) }
    }

    fun dismissCreateSymbolDialog() {
        _uiState.update { it.copy(isCreateSymbolDialogOpen = false) }
    }

    fun convertSelectionToSymbol(
        name: String = "",
        behavior: SymbolBehavior = SymbolBehavior.GRAPHIC,
        symbolType: TimelineSymbolType = TimelineSymbolType.COMMON,
        registrationPreset: SymbolRegistrationPreset = SymbolRegistrationPreset.CENTER
    ) {
        _uiState.update { state ->
            val frames = state.project.frames
            if (frames.isEmpty()) return@update state.copy(isCreateSymbolDialogOpen = false)
            val maxLayerCount = frames.maxOfOrNull { it.layers.size }?.coerceAtLeast(1) ?: 1

            val selCells = state.selectedTimelineCellKeys
            val selFrames = state.selectedTimelineFrames
            val selLayers = state.selectedTimelineLayers

            val targetFrames: List<Int>
            val targetLayers: List<Int>
            val useCellMask: Boolean
            when {
                selCells.isNotEmpty() -> {
                    targetFrames = selCells.map { it.second.coerceIn(0, frames.lastIndex) }.distinct().sorted()
                    targetLayers = selCells.map { it.first.coerceIn(0, maxLayerCount - 1) }.distinct().sorted()
                    useCellMask = true
                }
                selFrames.isNotEmpty() && selLayers.isNotEmpty() -> {
                    targetFrames = selFrames.map { it.coerceIn(0, frames.lastIndex) }.distinct().sorted()
                    targetLayers = selLayers.map { it.coerceIn(0, maxLayerCount - 1) }.distinct().sorted()
                    useCellMask = false
                }
                selFrames.isNotEmpty() -> {
                    targetFrames = selFrames.map { it.coerceIn(0, frames.lastIndex) }.distinct().sorted()
                    targetLayers = (0 until maxLayerCount).toList()
                    useCellMask = false
                }
                selLayers.isNotEmpty() -> {
                    targetFrames = frames.indices.toList()
                    targetLayers = selLayers.map { it.coerceIn(0, maxLayerCount - 1) }.distinct().sorted()
                    useCellMask = false
                }
                else -> {
                    val fIdx = state.currentFrameIndex.coerceIn(0, frames.lastIndex)
                    val lIdx = state.activeLayerIndex.coerceIn(0, (frames[fIdx].layers.size - 1).coerceAtLeast(0))
                    targetFrames = listOf(fIdx)
                    targetLayers = listOf(lIdx)
                    useCellMask = false
                }
            }

            if (targetFrames.isEmpty() || targetLayers.isEmpty()) {
                return@update state.copy(isCreateSymbolDialogOpen = false)
            }

            val symbolName = name.trim().ifBlank { "Símbolo ${state.project.symbols.size + 1}" }
            val firstFrame = targetFrames.first()
            val firstLayer = targetLayers.first()
            val startTick = if (selFrames.isNotEmpty() && selLayers.isEmpty() && selCells.isEmpty()) {
                MediaAssetManager.computeFrameStartTick(frames, firstFrame).coerceAtLeast(0)
            } else {
                TimelineTrackEngine.computeCelStartTick(state.project, firstLayer, firstFrame).coerceAtLeast(0)
            }

            val captureAllLayers = !useCellMask && targetLayers.size >= maxLayerCount
            val internalFrames = targetFrames.map { fIdx ->
                val srcFrame = frames[fIdx]
                val capturedLayers = targetLayers.mapNotNull { lIdx ->
                    val srcLayer = srcFrame.layers.getOrNull(lIdx) ?: return@mapNotNull null
                    val included = !useCellMask || ((lIdx to fIdx) in selCells)
                    if (included) {
                        srcLayer.copy(
                            id = UUID.randomUUID().toString(),
                            celStartTick = null
                        )
                    } else {
                        srcLayer.copy(
                            id = UUID.randomUUID().toString(),
                            strokes = emptyList(),
                            imageAttachment = null,
                            referenceImageUri = null,
                            celStartTick = null
                        )
                    }
                }.ifEmpty { listOf(Layer(name = "Camada 1")) }
                srcFrame.copy(
                    id = UUID.randomUUID().toString(),
                    layers = capturedLayers,
                    localLayers = if (captureAllLayers) srcFrame.localLayers else emptyList()
                )
            }

            val framesDurationTicks = max(1, internalFrames.sumOf { max(1, it.holdFrames) })
            val endTickExclusive = startTick + framesDurationTicks

            // Also encapsulate nested SymbolInstances that fall within the captured layers & tick window
            val capturedNestedInstances = ArrayList<TimelineSymbolInstance>()
            val remainingParentInstances = ArrayList<TimelineSymbolInstance>()
            for (inst in state.project.symbolInstances) {
                val layerMatches = captureAllLayers || (inst.layerIndex in targetLayers)
                val tickMatches = inst.startTick in startTick until endTickExclusive
                if (layerMatches && tickMatches) {
                    val mappedLayer = targetLayers.indexOf(inst.layerIndex).coerceAtLeast(0)
                    capturedNestedInstances.add(
                        inst.copy(
                            startTick = (inst.startTick - startTick).coerceAtLeast(0),
                            layerIndex = mappedLayer
                        )
                    )
                } else {
                    remainingParentInstances.add(inst)
                }
            }

            // Compute stroke/nested bounding box for exact 3x3 Registration Point (Pivot)
            var minX = Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE
            for (f in internalFrames) {
                for (l in KodanimaGraphicsEngine.composeOrderedFrameLayers(f)) {
                    for (st in l.strokes) {
                        for (pt in st.points) {
                            if (pt.x < minX) minX = pt.x
                            if (pt.y < minY) minY = pt.y
                            if (pt.x > maxX) maxX = pt.x
                            if (pt.y > maxY) maxY = pt.y
                        }
                    }
                }
            }
            if (capturedNestedInstances.isNotEmpty()) {
                val tempProj = state.project.copy(symbolInstances = capturedNestedInstances)
                for (childInst in capturedNestedInstances) {
                    val childProj = KodanimaGraphicsEngine.computeSymbolInstanceWorldBounds(
                        project = tempProj,
                        instance = childInst,
                        tickFloat = childInst.startTick.toFloat()
                    )
                    if (childProj.bounds.left < minX) minX = childProj.bounds.left
                    if (childProj.bounds.top < minY) minY = childProj.bounds.top
                    if (childProj.bounds.right > maxX) maxX = childProj.bounds.right
                    if (childProj.bounds.bottom > maxY) maxY = childProj.bounds.bottom
                }
            }
            val projW = state.project.resolution.width.toFloat().coerceAtLeast(1f)
            val projH = state.project.resolution.height.toFloat().coerceAtLeast(1f)
            if (minX == Float.MAX_VALUE || maxX <= minX) {
                minX = projW * 0.35f
                maxX = projW * 0.65f
                minY = projH * 0.35f
                maxY = projH * 0.65f
            }
            val srcW = (maxX - minX).coerceAtLeast(24f)
            val srcH = (maxY - minY).coerceAtLeast(24f)
            val pivotX = minX + srcW * registrationPreset.normX
            val pivotY = minY + srcH * registrationPreset.normY

            // Cut converted frames/cels out of the source Layer(s) so they move INTO the Symbol instead of duplicating
            val collapseWholeLayers = !useCellMask && targetLayers.size > 1 && targetFrames.size == frames.size
            val dropLayerSet = if (collapseWholeLayers) targetLayers.drop(1).toSet() else emptySet()
            val targetFrameSet = targetFrames.toSet()

            val cleanedFrames: List<Frame> = if (captureAllLayers) {
                // Record original timeline start ticks BEFORE cutting so trailing frames keep their
                // true timeline positions and never collapse onto the newly created SymbolInstance.
                var runningTick = 0
                val origStartTicks = frames.map { f ->
                    val tick = runningTick
                    runningTick += max(1, f.holdFrames)
                    tick
                }
                val lastCutIndex = targetFrames.lastOrNull() ?: -1
                val remainingFrames = frames.mapIndexedNotNull { fIdx, frame ->
                    if (fIdx in targetFrameSet) {
                        null
                    } else if (fIdx > lastCutIndex) {
                        val origTick = origStartTicks[fIdx]
                        frame.copy(
                            layers = frame.layers.map { l ->
                                if (l.celStartTick == null) l.copy(celStartTick = origTick) else l
                            }
                        )
                    } else {
                        frame
                    }
                }
                if (remainingFrames.isNotEmpty()) {
                    remainingFrames
                } else {
                    val templateLayers = frames.firstOrNull()?.layers?.mapIndexedNotNull { lIdx, l ->
                        if (lIdx in dropLayerSet) null
                        else l.copy(
                            name = if (lIdx == firstLayer) symbolName else l.name,
                            strokes = emptyList(),
                            imageAttachment = null,
                            referenceImageUri = null,
                            celStartTick = null,
                            celHoldTicks = 0
                        )
                    }?.ifEmpty { listOf(Layer(name = symbolName)) } ?: listOf(Layer(name = symbolName))
                    listOf(Frame(layers = templateLayers, holdFrames = 1))
                }
            } else {
                val mappedFrames = frames.mapIndexedNotNull { fIdx, frame ->
                    val isTargetFrame = fIdx in targetFrameSet
                    val updatedLayers = frame.layers.mapIndexedNotNull { lIdx, layer ->
                        if (lIdx in dropLayerSet) {
                            null
                        } else {
                            val shouldClear = isTargetFrame && (lIdx in targetLayers) && (!useCellMask || ((lIdx to fIdx) in selCells))
                            when {
                                collapseWholeLayers && lIdx == firstLayer -> layer.copy(
                                    name = symbolName,
                                    strokes = emptyList(),
                                    imageAttachment = null,
                                    referenceImageUri = null,
                                    celStartTick = null,
                                    celHoldTicks = 0
                                )
                                shouldClear -> layer.copy(
                                    strokes = emptyList(),
                                    imageAttachment = null,
                                    referenceImageUri = null,
                                    celStartTick = null,
                                    celHoldTicks = 0
                                )
                                else -> layer
                            }
                        }
                    }.ifEmpty { listOf(Layer(name = symbolName)) }
                    val nextLocal = if (isTargetFrame && captureAllLayers) emptyList() else frame.localLayers
                    val frameCompletelyEmptyAfterCut = isTargetFrame &&
                        updatedLayers.all { it.strokes.isEmpty() && it.imageAttachment == null && it.referenceImageUri == null } &&
                        nextLocal.isEmpty()
                    if (frameCompletelyEmptyAfterCut && frames.size > 1) {
                        null
                    } else {
                        frame.copy(layers = updatedLayers, localLayers = nextLocal)
                    }
                }
                if (mappedFrames.isNotEmpty()) {
                    mappedFrames
                } else {
                    val fallbackLayer = Layer(name = symbolName)
                    listOf(Frame(layers = listOf(fallbackLayer), holdFrames = 1))
                }
            }

            val totalDurationTicks = maxOf(
                1,
                framesDurationTicks,
                capturedNestedInstances.maxOfOrNull { it.startTick + max(1, it.durationTicks) } ?: 0
            )
            val newSymDef = TimelineSymbolDefinition(
                id = UUID.randomUUID().toString(),
                name = symbolName,
                type = symbolType,
                behavior = behavior,
                internalFrames = internalFrames,
                totalInternalTicks = totalDurationTicks,
                loopInternalAnimation = true,
                pivotX = pivotX,
                pivotY = pivotY,
                hasCustomPivot = true,
                sourceWidth = srcW,
                sourceHeight = srcH,
                symbolInstances = capturedNestedInstances
            )
            val endNewTick = startTick + totalDurationTicks
            var targetSymbolTrack = state.activeSymbolTrackIndex.coerceAtLeast(0)
            while (remainingParentInstances.any { existing ->
                    existing.layerIndex.coerceAtLeast(0) == targetSymbolTrack &&
                        startTick < existing.startTick + max(1, existing.durationTicks) &&
                        endNewTick > existing.startTick
                }
            ) {
                targetSymbolTrack++
            }
            val newInstance = TimelineSymbolInstance(
                id = UUID.randomUUID().toString(),
                symbolId = newSymDef.id,
                name = symbolName,
                startTick = startTick,
                durationTicks = totalDurationTicks,
                autoInterpolate = true,
                isVisible = true,
                behavior = behavior,
                playMode = SymbolPlayMode.LOOP,
                firstFrameOffset = 0,
                pivotX = pivotX,
                pivotY = pivotY,
                hasCustomPivot = true,
                layerIndex = targetSymbolTrack,
                keyframes = listOf(SymbolInstanceKeyframe(frameIndex = 0))
            )

            val safeNextFrameIdx = firstFrame.coerceIn(0, (cleanedFrames.size - 1).coerceAtLeast(0))
            val safeNextLayerIdx = firstLayer.coerceIn(0, (cleanedFrames[safeNextFrameIdx].layers.size - 1).coerceAtLeast(0))

            val updatedProject = state.project.copy(
                frames = cleanedFrames,
                symbols = state.project.symbols + newSymDef,
                symbolInstances = remainingParentInstances + newInstance,
                updatedAt = System.currentTimeMillis()
            )
            val nextState = syncActiveSymbolSnapshot(
                state.copy(
                    project = updatedProject,
                    currentFrameIndex = safeNextFrameIdx,
                    currentTimelineTick = startTick,
                    activeLayerIndex = safeNextLayerIdx,
                    activeSymbolTrackIndex = targetSymbolTrack,
                    isCreateSymbolDialogOpen = false,
                    selectedTimelineFrames = emptySet(),
                    selectedTimelineLayers = emptySet(),
                    selectedTimelineCellKeys = emptySet(),
                    selectedSymbolInstanceId = newInstance.id,
                    activeSelection = SelectionRegion(isActive = false),
                    statusMessage = "Símbolo '${newSymDef.name}' (${behavior.labelPt}) criado e quadros movidos para dentro!"
                )
            )
            multiplayerEngine.updateHostedProjectSnapshot(canonicalProject(nextState))
            nextState
        }
    }

    fun toggleSymbolLibrary() {
        _uiState.update { it.copy(isSymbolLibraryOpen = !it.isSymbolLibraryOpen) }
    }

    fun setSymbolLibraryOpen(open: Boolean) {
        _uiState.update { it.copy(isSymbolLibraryOpen = open) }
    }

    fun selectSymbolTrackIndex(trackIndex: Int) {
        _uiState.update { it.copy(activeSymbolTrackIndex = trackIndex.coerceAtLeast(0)) }
    }

    fun placeSymbolInstanceFromLibrary(
        symbolId: String,
        startTick: Int? = null,
        createNewSymbolLayer: Boolean = false
    ) {
        _uiState.update { state ->
            val sym = state.project.symbols.firstOrNull { it.id == symbolId } ?: return@update state
            // Guard against direct self-recursion when placing inside an edited symbol
            if (state.symbolEditStack.any { it.symbolId == symbolId }) {
                return@update state.copy(statusMessage = "Um símbolo não pode conter uma instância de si mesmo.")
            }
            val instanceCount = state.project.symbolInstances.count { it.symbolId == symbolId }
            val maxExistingTrack = state.project.symbolInstances.maxOfOrNull { it.layerIndex.coerceAtLeast(0) } ?: -1
            val targetTrack = if (createNewSymbolLayer) {
                if (state.project.symbolInstances.isEmpty()) 0 else maxExistingTrack + 1
            } else {
                state.activeSymbolTrackIndex.coerceAtLeast(0)
            }
            val desiredStart = (startTick ?: state.currentTimelineTick).coerceAtLeast(0)
            val newInst = TimelineSymbolInstance(
                id = UUID.randomUUID().toString(),
                symbolId = sym.id,
                name = if (instanceCount == 0) sym.name else "${sym.name} (${instanceCount + 1})",
                startTick = desiredStart,
                durationTicks = max(1, sym.totalInternalTicks),
                autoInterpolate = true,
                isVisible = true,
                behavior = sym.behavior,
                playMode = SymbolPlayMode.LOOP,
                firstFrameOffset = 0,
                pivotX = sym.pivotX,
                pivotY = sym.pivotY,
                hasCustomPivot = sym.hasCustomPivot,
                layerIndex = targetTrack,
                keyframes = listOf(SymbolInstanceKeyframe(frameIndex = 0))
            )
            val updatedProj = state.project.copy(
                symbolInstances = state.project.symbolInstances + newInst,
                updatedAt = System.currentTimeMillis()
            )
            val next = syncActiveSymbolSnapshot(
                state.copy(
                    project = updatedProj,
                    activeSymbolTrackIndex = targetTrack,
                    selectedSymbolInstanceId = newInst.id,
                    isSymbolTransformMode = true,
                    isSymbolLibraryOpen = false,
                    statusMessage = "Instância de '${sym.name}' inserida na Camada de Símbolo S${targetTrack + 1} (Q${newInst.startTick + 1})."
                )
            )
            multiplayerEngine.updateHostedProjectSnapshot(canonicalProject(next))
            next
        }
    }

    fun duplicateSymbolDefinition(symbolId: String) {
        _uiState.update { state ->
            val src = state.project.symbols.firstOrNull { it.id == symbolId } ?: return@update state
            val copyDef = src.copy(
                id = UUID.randomUUID().toString(),
                name = "${src.name} Cópia",
                createdAt = System.currentTimeMillis()
            )
            val next = state.copy(
                project = state.project.copy(
                    symbols = state.project.symbols + copyDef,
                    updatedAt = System.currentTimeMillis()
                ),
                statusMessage = "Símbolo '${copyDef.name}' duplicado na Biblioteca."
            )
            multiplayerEngine.updateHostedProjectSnapshot(canonicalProject(next))
            next
        }
    }

    fun deleteSymbolInstance(instanceId: String) {
        _uiState.update { state ->
            val updated = state.project.symbolInstances.filterNot { it.id == instanceId }
            val next = syncActiveSymbolSnapshot(
                state.copy(
                    project = state.project.copy(symbolInstances = updated, updatedAt = System.currentTimeMillis()),
                    selectedSymbolInstanceId = if (state.selectedSymbolInstanceId == instanceId) null else state.selectedSymbolInstanceId,
                    statusMessage = "Instância de símbolo removida da timeline."
                )
            )
            multiplayerEngine.updateHostedProjectSnapshot(canonicalProject(next))
            next
        }
    }

    fun selectSymbolInstance(instanceId: String?) {
        _uiState.update { state ->
            state.copy(
                selectedSymbolInstanceId = instanceId,
                isSymbolTransformMode = if (instanceId == null) false else state.isSymbolTransformMode
            )
        }
    }

    fun setSymbolTransformMode(enabled: Boolean) {
        _uiState.update {
            it.copy(
                isSymbolTransformMode = enabled,
                symbolTransformToolMode = if (enabled && it.symbolTransformToolMode == SymbolTransformToolMode.NONE) {
                    SymbolTransformToolMode.MOVE
                } else if (!enabled) {
                    SymbolTransformToolMode.MOVE
                } else {
                    it.symbolTransformToolMode
                }
            )
        }
    }

    fun setSymbolTransformToolMode(mode: SymbolTransformToolMode) {
        _uiState.update {
            it.copy(
                symbolTransformToolMode = mode,
                isSymbolTransformMode = mode != SymbolTransformToolMode.NONE
            )
        }
    }

    fun enterSymbolEdit(instanceId: String) {
        pausePlayback()
        _uiState.update { state ->
            val inst = state.project.symbolInstances.firstOrNull { it.id == instanceId } ?: return@update state
            val sym = state.project.symbols.firstOrNull { it.id == inst.symbolId } ?: return@update state
            // Sync current level if already editing a symbol before pushing nested child
            val syncedCurrent = syncActiveSymbolSnapshot(state)
            val crumb = SymbolEditBreadcrumb(
                instanceId = inst.id,
                symbolId = sym.id,
                symbolName = sym.name,
                parentFrames = syncedCurrent.project.frames,
                parentSymbolInstances = syncedCurrent.project.symbolInstances,
                parentFrameIndex = syncedCurrent.currentFrameIndex,
                parentTimelineTick = syncedCurrent.currentTimelineTick,
                parentLayerIndex = syncedCurrent.activeLayerIndex,
                parentLocalLayerIndex = syncedCurrent.activeLocalLayerIndex,
                parentIsLocal = syncedCurrent.activeTargetIsFrameLocalLayer
            )
            val targetInternalFrames = sym.internalFrames.ifEmpty { listOf(Frame()) }
            val next = syncedCurrent.copy(
                project = syncedCurrent.project.copy(
                    frames = targetInternalFrames,
                    symbolInstances = sym.symbolInstances
                ),
                symbolEditStack = syncedCurrent.symbolEditStack + crumb,
                selectedSymbolInstanceId = null,
                isSymbolTransformMode = false,
                activeSymbolTrackIndex = 0,
                selectedTimelineFrames = emptySet(),
                selectedTimelineLayers = emptySet(),
                selectedTimelineCellKeys = emptySet(),
                currentFrameIndex = 0,
                currentTimelineTick = 0,
                activeLayerIndex = 0,
                activeLocalLayerIndex = 0,
                activeTargetIsFrameLocalLayer = false,
                bezierNodes = emptyList(),
                isBezierClosed = false,
                activeSelection = SelectionRegion(isActive = false),
                statusMessage = "Editando símbolo '${sym.name}' (Edição no Local)"
            )
            next
        }
        updateUndoRedoAvailability()
    }

    fun navigateSymbolBreadcrumb(depth: Int) {
        pausePlayback()
        _uiState.update { state ->
            val stack = state.symbolEditStack
            if (stack.isEmpty()) return@update state
            val targetDepth = depth.coerceIn(0, stack.size)
            if (targetDepth == stack.size) return@update state

            val symMap = state.project.symbols.associateBy { it.id }.toMutableMap()
            val top = stack.last()
            symMap[top.symbolId]?.let { existing ->
                symMap[top.symbolId] = existing.copy(
                    internalFrames = state.project.frames,
                    totalInternalTicks = max(1, TimelineTrackEngine.computeTotalTicks(state.project)),
                    symbolInstances = state.project.symbolInstances
                )
            }
            for (i in stack.lastIndex - 1 downTo targetDepth) {
                val childCrumb = stack[i + 1]
                val crumb = stack[i]
                symMap[crumb.symbolId]?.let { existing ->
                    val tempProj = state.project.copy(
                        frames = childCrumb.parentFrames,
                        symbolInstances = childCrumb.parentSymbolInstances
                    )
                    symMap[crumb.symbolId] = existing.copy(
                        internalFrames = childCrumb.parentFrames,
                        totalInternalTicks = max(1, TimelineTrackEngine.computeTotalTicks(tempProj)),
                        symbolInstances = childCrumb.parentSymbolInstances
                    )
                }
            }
            val orderedSymbols = state.project.symbols.map { symMap[it.id] ?: it }
            val restoreCrumb = stack[targetDepth]
            val remainingStack = stack.take(targetDepth)
            val restoredProject = state.project.copy(
                frames = restoreCrumb.parentFrames,
                symbolInstances = restoreCrumb.parentSymbolInstances,
                symbols = orderedSymbols,
                updatedAt = System.currentTimeMillis()
            )
            val next = state.copy(
                project = restoredProject,
                symbolEditStack = remainingStack,
                selectedSymbolInstanceId = restoreCrumb.instanceId,
                isSymbolTransformMode = false,
                activeSymbolTrackIndex = 0,
                selectedTimelineFrames = emptySet(),
                selectedTimelineLayers = emptySet(),
                selectedTimelineCellKeys = emptySet(),
                currentFrameIndex = restoreCrumb.parentFrameIndex.coerceIn(0, (restoreCrumb.parentFrames.size - 1).coerceAtLeast(0)),
                currentTimelineTick = restoreCrumb.parentTimelineTick.coerceAtLeast(0),
                activeLayerIndex = restoreCrumb.parentLayerIndex.coerceAtLeast(0),
                activeLocalLayerIndex = restoreCrumb.parentLocalLayerIndex.coerceAtLeast(0),
                activeTargetIsFrameLocalLayer = restoreCrumb.parentIsLocal,
                bezierNodes = emptyList(),
                isBezierClosed = false,
                activeSelection = SelectionRegion(isActive = false),
                statusMessage = if (remainingStack.isEmpty()) "De volta à Cena Principal (Edição em cascata aplicada)." else "Editando '${remainingStack.last().symbolName}'."
            )
            multiplayerEngine.updateHostedProjectSnapshot(canonicalProject(next))
            next
        }
        updateUndoRedoAvailability()
    }

    fun exitSymbolEdit() {
        val currentDepth = _uiState.value.symbolEditStack.size
        if (currentDepth <= 0) return
        navigateSymbolBreadcrumb(currentDepth - 1)
    }

    fun resizeSymbolInstanceDuration(instanceId: String, newDurationTicks: Int) {
        val clamped = newDurationTicks.coerceIn(1, 2000)
        _uiState.update { state ->
            val updated = state.project.symbolInstances.map { inst ->
                if (inst.id == instanceId) inst.copy(durationTicks = clamped) else inst
            }
            val next = syncActiveSymbolSnapshot(
                state.copy(
                    project = state.project.copy(symbolInstances = updated, updatedAt = System.currentTimeMillis())
                )
            )
            multiplayerEngine.updateHostedProjectSnapshot(canonicalProject(next))
            next
        }
    }

    fun extendSelectedSymbolDuration(deltaTicks: Int = 1) {
        val state = _uiState.value
        val targetId = state.selectedSymbolInstanceId
            ?: state.project.symbolInstances.firstOrNull {
                state.currentTimelineTick in it.startTick until (it.startTick + max(1, it.durationTicks))
            }?.id
        if (targetId != null) {
            val inst = state.project.symbolInstances.firstOrNull { it.id == targetId } ?: return
            resizeSymbolInstanceDuration(targetId, (inst.durationTicks + deltaTicks).coerceAtLeast(1))
            _uiState.update { it.copy(statusMessage = "Duração do símbolo ajustada para ${max(1, inst.durationTicks + deltaTicks)}q (F5).") }
        } else {
            val fIdx = state.currentFrameIndex
            val lIdx = state.activeLayerIndex
            val currDur = state.project.frames.getOrNull(fIdx)?.layers?.getOrNull(lIdx)?.celHoldTicks
                ?: state.project.frames.getOrNull(fIdx)?.holdFrames ?: 1
            setLayerCelDuration(lIdx, fIdx, (currDur + deltaTicks).coerceAtLeast(1))
            _uiState.update { it.copy(statusMessage = "Duração do quadro estendida para ${max(1, currDur + deltaTicks)}q (F5).") }
        }
    }

    fun moveSymbolInstanceStart(instanceId: String, newStartTick: Int) {
        val safeStart = newStartTick.coerceAtLeast(0)
        _uiState.update { state ->
            val updated = state.project.symbolInstances.map { inst ->
                if (inst.id == instanceId) inst.copy(startTick = safeStart) else inst
            }
            val next = syncActiveSymbolSnapshot(
                state.copy(
                    project = state.project.copy(symbolInstances = updated, updatedAt = System.currentTimeMillis())
                )
            )
            multiplayerEngine.updateHostedProjectSnapshot(canonicalProject(next))
            next
        }
    }

    fun setSymbolInstanceBehavior(instanceId: String, behavior: SymbolBehavior) {
        _uiState.update { state ->
            val updated = state.project.symbolInstances.map { inst ->
                if (inst.id == instanceId) inst.copy(behavior = behavior) else inst
            }
            val next = syncActiveSymbolSnapshot(
                state.copy(
                    project = state.project.copy(symbolInstances = updated, updatedAt = System.currentTimeMillis()),
                    statusMessage = "Tipo da instância: ${behavior.labelPt}"
                )
            )
            multiplayerEngine.updateHostedProjectSnapshot(canonicalProject(next))
            next
        }
    }

    fun setSymbolInstancePlayMode(instanceId: String, playMode: SymbolPlayMode) {
        _uiState.update { state ->
            val updated = state.project.symbolInstances.map { inst ->
                if (inst.id == instanceId) inst.copy(playMode = playMode) else inst
            }
            val next = syncActiveSymbolSnapshot(
                state.copy(
                    project = state.project.copy(symbolInstances = updated, updatedAt = System.currentTimeMillis()),
                    statusMessage = "Reprodução: ${playMode.labelPt}"
                )
            )
            multiplayerEngine.updateHostedProjectSnapshot(canonicalProject(next))
            next
        }
    }

    fun setSymbolInstanceFirstFrameOffset(instanceId: String, offset: Int) {
        val safeOffset = offset.coerceAtLeast(0)
        _uiState.update { state ->
            val updated = state.project.symbolInstances.map { inst ->
                if (inst.id == instanceId) inst.copy(firstFrameOffset = safeOffset) else inst
            }
            val next = syncActiveSymbolSnapshot(
                state.copy(
                    project = state.project.copy(symbolInstances = updated, updatedAt = System.currentTimeMillis())
                )
            )
            multiplayerEngine.updateHostedProjectSnapshot(canonicalProject(next))
            next
        }
    }

    fun setSymbolInstanceRegistrationPreset(instanceId: String, preset: SymbolRegistrationPreset) {
        _uiState.update { state ->
            val inst = state.project.symbolInstances.firstOrNull { it.id == instanceId } ?: return@update state
            val sym = state.project.symbols.firstOrNull { it.id == inst.symbolId }
            var minX = Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE
            if (sym != null) {
                for (f in sym.internalFrames) {
                    for (l in KodanimaGraphicsEngine.composeOrderedFrameLayers(f)) {
                        for (st in l.strokes) {
                            for (pt in st.points) {
                                if (pt.x < minX) minX = pt.x
                                if (pt.y < minY) minY = pt.y
                                if (pt.x > maxX) maxX = pt.x
                                if (pt.y > maxY) maxY = pt.y
                            }
                        }
                    }
                }
            }
            val projW = state.project.resolution.width.toFloat().coerceAtLeast(1f)
            val projH = state.project.resolution.height.toFloat().coerceAtLeast(1f)
            if (minX == Float.MAX_VALUE || maxX <= minX) {
                minX = projW * 0.35f; maxX = projW * 0.65f
                minY = projH * 0.35f; maxY = projH * 0.65f
            }
            val px = minX + (maxX - minX) * preset.normX
            val py = minY + (maxY - minY) * preset.normY
            val updated = state.project.symbolInstances.map { cur ->
                if (cur.id == instanceId) cur.copy(pivotX = px, pivotY = py, hasCustomPivot = true) else cur
            }
            val next = syncActiveSymbolSnapshot(
                state.copy(
                    project = state.project.copy(symbolInstances = updated, updatedAt = System.currentTimeMillis()),
                    statusMessage = "Ponto de Registro: ${preset.labelPt}"
                )
            )
            multiplayerEngine.updateHostedProjectSnapshot(canonicalProject(next))
            next
        }
    }

    fun setSymbolInstanceEffects(instanceId: String, effects: TimelineSymbolEffectSettings) {
        _uiState.update { state ->
            val updated = state.project.symbolInstances.map { inst ->
                if (inst.id == instanceId) inst.copy(effects = effects) else inst
            }
            val next = syncActiveSymbolSnapshot(
                state.copy(
                    project = state.project.copy(symbolInstances = updated, updatedAt = System.currentTimeMillis())
                )
            )
            multiplayerEngine.updateHostedProjectSnapshot(canonicalProject(next))
            next
        }
    }

    fun toggleSymbolAutoInterpolate(instanceId: String) {
        _uiState.update { state ->
            var enabledNow = true
            val updated = state.project.symbolInstances.map { inst ->
                if (inst.id == instanceId) {
                    enabledNow = !inst.autoInterpolate
                    inst.copy(autoInterpolate = enabledNow)
                } else inst
            }
            val next = syncActiveSymbolSnapshot(
                state.copy(
                    project = state.project.copy(symbolInstances = updated, updatedAt = System.currentTimeMillis()),
                    statusMessage = if (enabledNow) "Interpolação automática do símbolo ativada." else "Interpolação automática pausada (modo Degrau)."
                )
            )
            multiplayerEngine.updateHostedProjectSnapshot(canonicalProject(next))
            next
        }
    }

    fun insertSymbolKeyframeAtCurrentTick(
        instanceId: String? = null,
        easing: CameraEasingCurve? = null
    ) {
        _uiState.update { state ->
            val targetId = instanceId ?: state.selectedSymbolInstanceId
                ?: state.project.symbolInstances.firstOrNull {
                    state.currentTimelineTick in it.startTick until (it.startTick + max(1, it.durationTicks))
                }?.id
                ?: return@update state
            val updated = state.project.symbolInstances.map { inst ->
                if (inst.id != targetId) inst
                else {
                    val localTick = (state.currentTimelineTick - inst.startTick).coerceAtLeast(0)
                    val eval = TimelineTrackEngine.evaluateSymbolInstanceAtTick(inst, state.currentTimelineTick.toFloat())
                    val existingIdx = inst.keyframes.indexOfFirst { it.frameIndex == localTick }
                    val newKf = if (existingIdx >= 0) {
                        val old = inst.keyframes[existingIdx]
                        old.copy(easing = easing ?: old.easing)
                    } else {
                        SymbolInstanceKeyframe(
                            frameIndex = localTick,
                            x = eval.x,
                            y = eval.y,
                            scaleX = eval.scaleX,
                            scaleY = eval.scaleY,
                            rotationZ = eval.rotationZ,
                            opacity = eval.opacity,
                            glowRadius = eval.glowRadius,
                            blurRadius = eval.blurRadius,
                            easing = easing ?: eval.easing
                        )
                    }
                    val nextList = if (existingIdx >= 0) {
                        inst.keyframes.toMutableList().apply { set(existingIdx, newKf) }
                    } else {
                        (inst.keyframes + newKf).sortedBy { it.frameIndex }
                    }
                    val nextDur = max(inst.durationTicks, localTick + 1)
                    inst.copy(keyframes = nextList, durationTicks = nextDur)
                }
            }
            val next = syncActiveSymbolSnapshot(
                state.copy(
                    project = state.project.copy(symbolInstances = updated, updatedAt = System.currentTimeMillis()),
                    selectedSymbolInstanceId = targetId,
                    statusMessage = "Keyframe inserido no quadro ${state.currentTimelineTick + 1} (F6)."
                )
            )
            multiplayerEngine.updateHostedProjectSnapshot(canonicalProject(next))
            next
        }
    }

    fun deleteSymbolKeyframeAt(instanceId: String, localTick: Int) {
        _uiState.update { state ->
            val updated = state.project.symbolInstances.map { inst ->
                if (inst.id != instanceId || inst.keyframes.size <= 1) inst
                else {
                    val filtered = inst.keyframes.filterNot { it.frameIndex == localTick }
                    inst.copy(keyframes = filtered.ifEmpty { inst.keyframes })
                }
            }
            val next = syncActiveSymbolSnapshot(
                state.copy(
                    project = state.project.copy(symbolInstances = updated, updatedAt = System.currentTimeMillis())
                )
            )
            multiplayerEngine.updateHostedProjectSnapshot(canonicalProject(next))
            next
        }
    }

    fun updateSymbolKeyframeEasing(
        instanceId: String,
        localTick: Int,
        easing: CameraEasingCurve,
        p1x: Float = 0.25f,
        p1y: Float = 0.1f,
        p2x: Float = 0.25f,
        p2y: Float = 1.0f
    ) {
        _uiState.update { state ->
            val updated = state.project.symbolInstances.map { inst ->
                if (inst.id != instanceId) inst
                else {
                    val targetKfTick = inst.keyframes.lastOrNull { it.frameIndex <= localTick }?.frameIndex
                        ?: inst.keyframes.firstOrNull()?.frameIndex ?: 0
                    val nextKfs = inst.keyframes.map { kf ->
                        if (kf.frameIndex == targetKfTick) {
                            kf.copy(
                                easing = easing,
                                bezierP1X = p1x.coerceIn(0f, 1f),
                                bezierP1Y = p1y.coerceIn(-0.5f, 1.5f),
                                bezierP2X = p2x.coerceIn(0f, 1f),
                                bezierP2Y = p2y.coerceIn(-0.5f, 1.5f)
                            )
                        } else kf
                    }
                    inst.copy(keyframes = nextKfs)
                }
            }
            val next = syncActiveSymbolSnapshot(
                state.copy(
                    project = state.project.copy(symbolInstances = updated, updatedAt = System.currentTimeMillis()),
                    statusMessage = "Curva de Interpolação: ${easing.labelPt}"
                )
            )
            multiplayerEngine.updateHostedProjectSnapshot(canonicalProject(next))
            next
        }
    }

    fun updateSymbolInstanceTransform(
        instanceId: String,
        dx: Float = 0f,
        dy: Float = 0f,
        scaleX: Float? = null,
        scaleY: Float? = null,
        dRotZ: Float = 0f,
        opacity: Float? = null,
        glowRadius: Float? = null,
        blurRadius: Float? = null,
        absoluteX: Float? = null,
        absoluteY: Float? = null,
        absoluteRotZ: Float? = null
    ) {
        _uiState.update { state ->
            val updated = state.project.symbolInstances.map { inst ->
                if (inst.id != instanceId) inst
                else {
                    val localTick = (state.currentTimelineTick - inst.startTick).coerceAtLeast(0)
                    val eval = TimelineTrackEngine.evaluateSymbolInstanceAtTick(inst, state.currentTimelineTick.toFloat())
                    val nextX = absoluteX ?: (eval.x + dx)
                    val nextY = absoluteY ?: (eval.y + dy)
                    val nextSx = (scaleX ?: eval.scaleX).coerceIn(0.05f, 12f)
                    val nextSy = (scaleY ?: eval.scaleY).coerceIn(0.05f, 12f)
                    val nextRot = absoluteRotZ ?: (eval.rotationZ + dRotZ)
                    val nextOp = (opacity ?: eval.opacity).coerceIn(0f, 1f)
                    val nextGlow = (glowRadius ?: eval.glowRadius).coerceAtLeast(0f)
                    val nextBlur = (blurRadius ?: eval.blurRadius).coerceAtLeast(0f)

                    val sorted = inst.keyframes.sortedBy { it.frameIndex }
                    val existingIdx = sorted.indexOfFirst { it.frameIndex == localTick }
                    val targetIdx = if (existingIdx >= 0) existingIdx
                    else if (!inst.autoInterpolate) {
                        val prior = sorted.indexOfLast { it.frameIndex <= localTick }
                        if (prior >= 0) prior else 0
                    } else -1

                    val nextKfs = if (targetIdx >= 0 && targetIdx in sorted.indices) {
                        sorted.mapIndexed { idx, kf ->
                            if (idx == targetIdx) {
                                kf.copy(
                                    x = nextX,
                                    y = nextY,
                                    scaleX = nextSx,
                                    scaleY = nextSy,
                                    rotationZ = nextRot,
                                    opacity = nextOp,
                                    glowRadius = nextGlow,
                                    blurRadius = nextBlur
                                )
                            } else kf
                        }
                    } else {
                        val template = sorted.lastOrNull { it.frameIndex < localTick } ?: sorted.firstOrNull() ?: SymbolInstanceKeyframe()
                        val newKf = SymbolInstanceKeyframe(
                            frameIndex = localTick,
                            x = nextX,
                            y = nextY,
                            scaleX = nextSx,
                            scaleY = nextSy,
                            rotationZ = nextRot,
                            opacity = nextOp,
                            glowRadius = nextGlow,
                            blurRadius = nextBlur,
                            easing = template.easing,
                            bezierP1X = template.bezierP1X,
                            bezierP1Y = template.bezierP1Y,
                            bezierP2X = template.bezierP2X,
                            bezierP2Y = template.bezierP2Y
                        )
                        (sorted + newKf).sortedBy { it.frameIndex }
                    }
                    val nextDur = max(inst.durationTicks, localTick + 1)
                    inst.copy(keyframes = nextKfs, durationTicks = nextDur)
                }
            }
            val next = syncActiveSymbolSnapshot(
                state.copy(
                    project = state.project.copy(symbolInstances = updated, updatedAt = System.currentTimeMillis())
                )
            )
            multiplayerEngine.updateHostedProjectSnapshot(canonicalProject(next))
            next
        }
    }

    // ============================================================================================
    // UNIVERSAL LIFECYCLE, MEMORY & THERMAL HOOKS
    // ============================================================================================

    fun onAppPaused() {
        val activeObjId = _uiState.value.stageSelection.id
            .takeIf { _uiState.value.stageSelection.type == StageTargetType.OBJECT_3D }
            ?: _uiState.value.project.camera3D.scene3DObjects.firstOrNull()?.id
        if (activeObjId != null) {
            finishStudio3DPaintStroke(activeObjId)
        }
        NativeModuleManager.onAppPaused()
        NativeRustBridge.onLifecyclePause()
        NativeGL3DEngine.releaseGlResourcesOnPause()
        _uiState.update {
            it.copy(
                nativeRustExportState = NativeModuleManager.rustExportState.value,
                nativeCppVideoState = NativeModuleManager.cppVideoState.value
            )
        }
    }

    fun onAppResumed(context: Context) {
        NativeRustBridge.onLifecycleResume()
        val maxHz = HardwareCapabilitiesEngine.probeDisplayMaxHz(context)
        val profile = HardwareCapabilitiesEngine.currentProfile
        NativeRustBridge.setDisplayAndRamMetrics(maxHz, profile.supportsFrontBufferExt)
        val policyCode = when (profile.gpuTier) {
            com.example.engine.GpuTier.HIGH_FLAGSHIP -> "TURBO"
            com.example.engine.GpuTier.LOW_ENTRY -> "ECO"
            com.example.engine.GpuTier.MID -> "NORMAL"
        }
        NativeRustBridge.applyThreadAffinityBestEffort(policyCode)
    }

    fun onAppTrimMemory(level: Int) {
        NativeModuleManager.onAppTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
        ) {
            MediaAssetManager.releaseVideoDecoder()
        }
        KodanimaBitmapPool.trimMemory(level)
        SparsePagePool.trimMemory(level)
        mangaPageManager.clear()
        MangaLayerCompositor.clearCache()
        MangaBalloonEngine.clearCaches()
        Studio3DPaintEngine.trimMemory(level)
        Mesh3DImporter.trimMemory(level)
        NativeGL3DEngine.trimMemory(level)
        Camera3DEngine.trimMemory(level)
        _uiState.update {
            it.copy(
                nativeRustExportState = NativeModuleManager.rustExportState.value,
                nativeCppVideoState = NativeModuleManager.cppVideoState.value
            )
        }
    }

    // ============================================================================================
    // MANGA / COMIC STUDIO (.KHQ) LIFECYCLE, PAGES, PANELS, BALLOONS & COLLABORATION
    // ============================================================================================

    fun saveCustomMangaPreset(context: Context, preset: MangaPreset) {
        val updated = PreferencesStorageManager.saveCustomMangaPreset(context, preset)
        _uiState.update { it.copy(mangaCustomPresets = updated, statusMessage = "Preset '${preset.name}' salvo!") }
    }

    fun deleteCustomMangaPreset(context: Context, presetId: String) {
        val updated = PreferencesStorageManager.deleteCustomMangaPreset(context, presetId)
        _uiState.update { it.copy(mangaCustomPresets = updated) }
    }

    fun refreshMangaFonts(context: Context) {
        val embedded = _uiState.value.activeMangaProject?.embeddedFonts ?: emptyList()
        val discovered = MangaPreferencesStore.discoverLocalFonts(context, embedded)
        _uiState.update { it.copy(mangaAvailableLocalFonts = discovered) }
    }

    fun setMangaFontsFolderUri(context: Context, uri: Uri?) {
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        val raw = uri?.toString()
        MangaPreferencesStore.setFontsTreeUri(context, raw)
        val embedded = _uiState.value.activeMangaProject?.embeddedFonts ?: emptyList()
        val discovered = MangaPreferencesStore.discoverLocalFonts(context, embedded)
        _uiState.update {
            it.copy(
                mangaFontsFolderUri = raw,
                mangaAvailableLocalFonts = discovered,
                statusMessage = if (raw != null) "Pasta de fontes configurada (${discovered.size} fontes)." else "Usando pasta padrão do app."
            )
        }
    }

    fun setMangaExportFolderUri(context: Context, uri: Uri?) {
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
        }
        val raw = uri?.toString()
        MangaPreferencesStore.setExportTreeUri(context, raw)
        _uiState.update { it.copy(mangaExportFolderUri = raw) }
    }

    fun createAndOpenMangaProject(context: Context, mangaProject: MangaProject) {
        pausePlayback()
        mangaUndoStack.clear()
        mangaRedoStack.clear()
        val withType = mangaProject.copy(
            projectType = com.example.model.ProjectType.MANGA,
            updatedAt = System.currentTimeMillis()
        )
        KhqStorageEngine.saveProjectAtomic(context, withType)
        val khqEntries = KhqStorageEngine.listSavedKhqProjects(context)
        val discoveredFonts = MangaPreferencesStore.discoverLocalFonts(context, withType.embeddedFonts)
        _uiState.update {
            it.copy(
                activeMangaProject = withType,
                savedKhqProjects = khqEntries,
                mangaAvailableLocalFonts = discoveredFonts,
                mangaActiveMaskedPanelId = null,
                mangaSelectedPanelId = null,
                currentScreen = AppScreen.MANGA_EDITOR,
                activeDialog = EditorDialog.NONE,
                mangaCanUndo = false,
                mangaCanRedo = false,
                statusMessage = "Projeto Mangá '${withType.name}' criado (.khq)."
            )
        }
    }

    fun openKhqProjectEntry(context: Context, entry: KhqSavedProjectEntry) {
        pausePlayback()
        mangaUndoStack.clear()
        mangaRedoStack.clear()
        val reloaded = KhqStorageEngine.loadProjectFromFile(entry.file) ?: entry.project
        val prepared = mangaPageManager.navigateToPage(reloaded, reloaded.activePageIndex)
        val discoveredFonts = MangaPreferencesStore.discoverLocalFonts(context, prepared.embeddedFonts)
        _uiState.update {
            it.copy(
                activeMangaProject = prepared,
                mangaAvailableLocalFonts = discoveredFonts,
                mangaActiveMaskedPanelId = null,
                mangaSelectedPanelId = null,
                currentScreen = AppScreen.MANGA_EDITOR,
                activeDialog = EditorDialog.NONE,
                mangaCanUndo = false,
                mangaCanRedo = false
            )
        }
    }

    fun importKhqFromUri(context: Context, uri: Uri) {
        val imported = tryImportKhqFromUriSync(context, uri)
        if (imported == null) {
            _uiState.update { it.copy(statusMessage = "Arquivo .khq inválido.") }
        }
    }

    fun tryImportKhqFromUriSync(context: Context, uri: Uri): MangaProject? {
        val imported = KhqStorageEngine.importKhqFromUri(context, uri) ?: return null
        mangaUndoStack.clear()
        mangaRedoStack.clear()
        val khqEntries = KhqStorageEngine.listSavedKhqProjects(context)
        val discoveredFonts = MangaPreferencesStore.discoverLocalFonts(context, imported.embeddedFonts)
        _uiState.update {
            it.copy(
                activeMangaProject = imported,
                savedKhqProjects = khqEntries,
                mangaAvailableLocalFonts = discoveredFonts,
                mangaActiveMaskedPanelId = null,
                mangaSelectedPanelId = null,
                currentScreen = AppScreen.MANGA_EDITOR,
                activeDialog = EditorDialog.NONE,
                mangaCanUndo = false,
                mangaCanRedo = false,
                statusMessage = "Mangá '${imported.name}' aberto (.khq)."
            )
        }
        return imported
    }

    fun saveMangaProject(context: Context) {
        val current = _uiState.value.activeMangaProject ?: return
        KhqStorageEngine.saveProjectAtomic(context, current)
        val khqEntries = KhqStorageEngine.listSavedKhqProjects(context)
        _uiState.update { it.copy(savedKhqProjects = khqEntries, statusMessage = "Mangá salvo (.khq)!") }
    }

    fun closeAndSaveMangaProject(context: Context) {
        val current = _uiState.value.activeMangaProject
        if (current != null) {
            KhqStorageEngine.saveProjectAtomic(context, current)
        }
        mangaPageManager.clear()
        MangaLayerCompositor.clearCache()
        MangaBalloonEngine.clearCaches()
        val khqEntries = KhqStorageEngine.listSavedKhqProjects(context)
        _uiState.update {
            it.copy(
                activeMangaProject = null,
                savedKhqProjects = khqEntries,
                mangaActiveMaskedPanelId = null,
                mangaSelectedPanelId = null,
                currentScreen = AppScreen.HOME,
                mangaCanUndo = false,
                mangaCanRedo = false
            )
        }
    }

    fun deleteKhqProject(context: Context, projectId: String) {
        KhqStorageEngine.deleteKhqProject(context, projectId)
        val khqEntries = KhqStorageEngine.listSavedKhqProjects(context)
        _uiState.update { it.copy(savedKhqProjects = khqEntries) }
    }

    fun duplicateKhqProject(context: Context, projectId: String) {
        val file = KhqStorageEngine.resolveProjectFile(context, projectId)
        val original = KhqStorageEngine.loadProjectFromFile(file) ?: return
        val dup = original.copy(
            id = UUID.randomUUID().toString(),
            name = "${original.name} (Cópia)",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        KhqStorageEngine.saveProjectAtomic(context, dup)
        val khqEntries = KhqStorageEngine.listSavedKhqProjects(context)
        _uiState.update { it.copy(savedKhqProjects = khqEntries) }
    }

    private fun updateMangaWithHistory(
        recordUndo: Boolean = true,
        transform: (MangaProject) -> MangaProject
    ) {
        _uiState.update { state ->
            val current = state.activeMangaProject ?: return@update state
            if (recordUndo) {
                mangaUndoStack.add(current)
                if (mangaUndoStack.size > 40) mangaUndoStack.removeAt(0)
                mangaRedoStack.clear()
            }
            val next = transform(current).copy(updatedAt = System.currentTimeMillis())
            state.copy(
                activeMangaProject = next,
                mangaCanUndo = mangaUndoStack.isNotEmpty(),
                mangaCanRedo = mangaRedoStack.isNotEmpty()
            )
        }
    }

    private fun updateActiveMangaPage(
        recordUndo: Boolean = true,
        transform: (com.example.model.MangaPage, MangaProject) -> com.example.model.MangaPage
    ) {
        updateMangaWithHistory(recordUndo) { project ->
            val idx = project.activePageIndex.coerceIn(0, (project.pages.size - 1).coerceAtLeast(0))
            val curPage = project.pages.getOrNull(idx) ?: return@updateMangaWithHistory project
            val updatedPage = transform(curPage, project)
            val newPages = project.pages.toMutableList()
            if (idx in newPages.indices) newPages[idx] = updatedPage
            project.copy(pages = newPages)
        }
    }

    fun mangaUndo() {
        val prev = mangaUndoStack.removeLastOrNull() ?: return
        _uiState.update { state ->
            state.activeMangaProject?.let { mangaRedoStack.add(it) }
            state.copy(
                activeMangaProject = prev,
                mangaCanUndo = mangaUndoStack.isNotEmpty(),
                mangaCanRedo = mangaRedoStack.isNotEmpty()
            )
        }
    }

    fun mangaRedo() {
        val next = mangaRedoStack.removeLastOrNull() ?: return
        _uiState.update { state ->
            state.activeMangaProject?.let { mangaUndoStack.add(it) }
            state.copy(
                activeMangaProject = next,
                mangaCanUndo = mangaUndoStack.isNotEmpty(),
                mangaCanRedo = mangaRedoStack.isNotEmpty()
            )
        }
    }

    fun selectMangaPage(index: Int) {
        _uiState.update { it.copy(mangaActiveMaskedPanelId = null, mangaSelectedPanelId = null) }
        updateMangaWithHistory(recordUndo = false) { project ->
            mangaPageManager.navigateToPage(project, index)
        }
    }

    fun addMangaPage(context: Context) {
        _uiState.update { it.copy(mangaActiveMaskedPanelId = null, mangaSelectedPanelId = null) }
        updateMangaWithHistory { project -> mangaPageManager.addPage(project) }
        _uiState.value.activeMangaProject?.let { KhqStorageEngine.saveProjectAtomic(context, it) }
    }

    fun duplicateActiveMangaPage(context: Context) {
        _uiState.update { it.copy(mangaActiveMaskedPanelId = null, mangaSelectedPanelId = null) }
        updateMangaWithHistory { project ->
            mangaPageManager.duplicatePage(project, project.activePageIndex)
        }
        _uiState.value.activeMangaProject?.let { KhqStorageEngine.saveProjectAtomic(context, it) }
    }

    fun deleteActiveMangaPage(context: Context) {
        _uiState.update { it.copy(mangaActiveMaskedPanelId = null, mangaSelectedPanelId = null) }
        updateMangaWithHistory { project ->
            mangaPageManager.deletePage(project, project.activePageIndex)
        }
        _uiState.value.activeMangaProject?.let { KhqStorageEngine.saveProjectAtomic(context, it) }
    }

    fun selectMangaBrush(brush: MangaBrushType) {
        updateMangaWithHistory(recordUndo = false) { project ->
            project.copy(activeMangaBrush = brush)
        }
    }

    fun toggleMangaOneBitInk() {
        updateMangaWithHistory(recordUndo = false) { project ->
            project.copy(crispOneBitInk = !project.crispOneBitInk)
        }
    }

    fun setMangaStabilizerLevel(level: Int) {
        updateMangaWithHistory(recordUndo = false) { project ->
            project.copy(stabilizerLevel = level.coerceIn(0, 10))
        }
    }

    fun setAnimationStabilizerLevel(level: Int) {
        val clamped = level.coerceIn(0, 10)
        _uiState.update { state ->
            val updated = state.project.copy(
                stabilizerLevel = clamped,
                updatedAt = System.currentTimeMillis()
            )
            multiplayerEngine.updateHostedProjectSnapshot(updated)
            state.copy(project = updated)
        }
    }

    fun setMangaHalftoneLpi(lpi: Float) {
        updateMangaWithHistory(recordUndo = false) { project ->
            project.copy(halftoneLpi = lpi.coerceIn(15f, 120f))
        }
    }

    fun setMangaScreentoneType(type: MangaScreentoneType) {
        updateMangaWithHistory(recordUndo = false) { project ->
            project.copy(screentoneType = type)
        }
    }

    fun setMangaScreentoneDensity(density: Float) {
        updateMangaWithHistory(recordUndo = false) { project ->
            project.copy(screentoneDensity = density.coerceIn(0.05f, 0.95f))
        }
    }

    fun setMangaScreentoneAngle(angleDeg: Float) {
        updateMangaWithHistory(recordUndo = false) { project ->
            project.copy(screentoneAngleDeg = angleDeg.coerceIn(0f, 180f))
        }
    }

    fun setMangaScreentoneIntensity(intensity: Float) {
        updateMangaWithHistory(recordUndo = false) { project ->
            project.copy(screentoneIntensity = intensity.coerceIn(0.05f, 1f))
        }
    }

    fun setMangaSpeedLineCount(count: Int) {
        updateMangaWithHistory(recordUndo = false) { project ->
            project.copy(speedLineCount = count.coerceIn(8, 180))
        }
    }

    fun setMangaSpeedLineThickness(thicknessPx: Float) {
        updateMangaWithHistory(recordUndo = false) { project ->
            project.copy(speedLineThicknessPx = thicknessPx.coerceIn(0.8f, 16f))
        }
    }

    fun setMangaSpeedLineIntensity(intensity: Float) {
        updateMangaWithHistory(recordUndo = false) { project ->
            project.copy(speedLineIntensity = intensity.coerceIn(0.1f, 1f))
        }
    }

    fun setMangaGuidesVisible(visible: Boolean) {
        updateMangaWithHistory(recordUndo = false) { project ->
            project.copy(guides = project.guides.copy(showGuides = visible))
        }
    }

    fun clearActiveMangaLayer() {
        updateActiveMangaPage { page, _ ->
            val idx = page.activeLayerIndex.coerceIn(0, (page.layers.size - 1).coerceAtLeast(0))
            val layers = page.layers.toMutableList()
            val target = layers.getOrNull(idx) ?: return@updateActiveMangaPage page
            if (target.isLocked || page.extrasFor(target.id).isFolder || target.strokes.isEmpty()) return@updateActiveMangaPage page
            layers[idx] = target.copy(strokes = emptyList())
            page.copy(layers = layers)
        }
    }

    fun commitMangaStroke(stroke: DrawingStroke, targetLayerIndexOverride: Int? = null) {
        val currentPage = _uiState.value.activeMangaProject?.activePage ?: return
        val activePageId = currentPage.id
        val maskedPanelId = _uiState.value.mangaActiveMaskedPanelId
        val sortedPanels = MangaLayerCompositor.orderedPanels(currentPage.panels)
        val enclosingPanel = maskedPanelId?.let { pid -> sortedPanels.firstOrNull { it.id == pid } }
            ?: stroke.points.firstOrNull()?.let { pt ->
                sortedPanels.lastOrNull { it.clipStrokesInside && it.containsPoint(pt.x, pt.y) }
            }
        if (enclosingPanel?.isLocked == true) {
            _uiState.update { it.copy(statusMessage = "Quadro \"${enclosingPanel.name}\" está travado!") }
            return
        }
        val stateSnapshot = _uiState.value
        val activeLasso = stateSnapshot.mangaLassoPoints
        val effectiveStroke = if (activeLasso.size >= 3 &&
            stroke.tool != ToolType.LASSO &&
            stroke.tool != ToolType.EYEDROPPER &&
            stroke.tool != ToolType.MAGIC_WAND &&
            stroke.clipPolygon == null
        ) {
            SelectionGeometryHelper.withRecomputedBounds(
                stroke.copy(
                    clipPolygon = activeLasso,
                    clipInverted = stateSnapshot.mangaLassoInverted,
                    clipBoundsWidth = currentPage.widthPx.toFloat(),
                    clipBoundsHeight = currentPage.heightPx.toFloat()
                )
            )
        } else {
            SelectionGeometryHelper.withRecomputedBounds(stroke)
        }
        var committedLayerIdx = targetLayerIndexOverride ?: currentPage.activeLayerIndex
        var didCommit = false
        updateActiveMangaPage { page, _ ->
            var idx = (targetLayerIndexOverride ?: page.activeLayerIndex).coerceIn(0, (page.layers.size - 1).coerceAtLeast(0))
            val layers = page.layers.toMutableList()
            val currentTarget = layers.getOrNull(idx)
            if (currentTarget == null || page.extrasFor(currentTarget.id).isFolder) {
                idx = layers.indexOfFirst { !page.extrasFor(it.id).isFolder }.takeIf { it >= 0 } ?: 0
            }
            val target = layers.getOrNull(idx) ?: return@updateActiveMangaPage page
            if (target.isLocked) return@updateActiveMangaPage page
            committedLayerIdx = idx
            didCommit = true
            layers[idx] = target.copy(strokes = target.strokes + effectiveStroke)
            val nextExtras = if (maskedPanelId != null && page.extrasFor(target.id).ownerPanelId == null) {
                page.layerExtras + (target.id to page.extrasFor(target.id).copy(ownerPanelId = maskedPanelId))
            } else page.layerExtras
            val nextActive = if (targetLayerIndexOverride != null) page.activeLayerIndex else idx
            page.copy(layers = layers, activeLayerIndex = nextActive, layerExtras = nextExtras)
        }
        if (!didCommit) return
        if (_uiState.value.connectionStatus == com.example.model.ConnectionStatus.CONNECTED) {
            val payload = org.json.JSONObject().apply {
                put("layerIndex", committedLayerIdx)
                put("stroke", multiplayerEngine.strokeToJson(stroke))
            }.toString()
            multiplayerEngine.sendKhqDelta(
                CoopKhqDelta(
                    pageId = activePageId,
                    peerId = _uiState.value.userAccount.id.ifBlank { "peer" },
                    opSeq = multiplayerEngine.coopStateCoordinator.nextLocalOpSeq(),
                    opType = CoopKhqOpType.STROKE_END,
                    payloadJson = payload
                )
            )
        }
    }

    // --- Koma Vector Panels (Templates, Freeform Draw, Vertex Edit, Lock, Symbol-Mask Isolation) ---

    fun selectMangaPanel(panelId: String?) {
        _uiState.update { it.copy(mangaSelectedPanelId = panelId) }
    }

    fun applyMangaPanelTemplate(kind: PanelTemplateKind, gutterX: Float, gutterY: Float) {
        val proj = _uiState.value.activeMangaProject ?: return
        val panels = MangaPanelEngine.buildTemplatePanels(
            kind = kind,
            pageWidth = proj.activePage.widthPx,
            pageHeight = proj.activePage.heightPx,
            guides = proj.guides,
            gutterX = gutterX,
            gutterY = gutterY
        )
        _uiState.update { it.copy(mangaSelectedPanelId = panels.firstOrNull()?.id, mangaActiveMaskedPanelId = null) }
        updateActiveMangaPage { page, _ -> page.copy(panels = panels) }
        broadcastPanelsKhqDelta(proj.activePage.id, panels)
    }

    fun addFreeformMangaPanel(panel: VectorPanelFrame) {
        val pageId = _uiState.value.activeMangaProject?.activePage?.id ?: return
        var addedId = panel.id
        updateActiveMangaPage { page, _ ->
            val nextZ = (page.panels.maxOfOrNull { it.zIndex } ?: -1) + 1
            val withZ = panel.copy(zIndex = nextZ)
            addedId = withZ.id
            page.copy(panels = page.panels + withZ)
        }
        _uiState.update { it.copy(mangaSelectedPanelId = addedId) }
        val updatedPanels = _uiState.value.activeMangaProject?.activePage?.panels ?: return
        broadcastPanelsKhqDelta(pageId, updatedPanels)
    }

    fun updateMangaPanel(panel: VectorPanelFrame, recordUndo: Boolean = true) {
        val pageId = _uiState.value.activeMangaProject?.activePage?.id ?: return
        updateActiveMangaPage(recordUndo = recordUndo) { page, _ ->
            val updated = page.panels.map { existing ->
                if (existing.id == panel.id) {
                    val onlyLockChanged = existing.isLocked != panel.isLocked &&
                        existing.pointsX == panel.pointsX &&
                        existing.pointsY == panel.pointsY
                    if (existing.isLocked && !onlyLockChanged) existing else panel
                } else existing
            }
            page.copy(panels = updated)
        }
        val updatedPanels = _uiState.value.activeMangaProject?.activePage?.panels ?: return
        broadcastPanelsKhqDelta(pageId, updatedPanels)
    }

    fun applyBorderStyleToAllMangaPanels(borderWidth: Float, borderColor: Long? = null) {
        val pageId = _uiState.value.activeMangaProject?.activePage?.id ?: return
        val safeW = borderWidth.coerceIn(1f, 32f)
        updateActiveMangaPage(recordUndo = true) { page, _ ->
            page.copy(
                panels = page.panels.map { p ->
                    if (p.isLocked) p else p.copy(
                        borderWidth = safeW,
                        borderColor = borderColor ?: p.borderColor
                    )
                }
            )
        }
        val updatedPanels = _uiState.value.activeMangaProject?.activePage?.panels ?: return
        broadcastPanelsKhqDelta(pageId, updatedPanels)
        _uiState.update { it.copy(statusMessage = "Espessura ${safeW.toInt()}px aplicada aos quadros destravados!") }
    }

    fun toggleMangaPanelOpaqueBackground(panelId: String) {
        val page = _uiState.value.activeMangaProject?.activePage ?: return
        val target = page.panels.firstOrNull { it.id == panelId } ?: return
        if (target.isLocked) {
            _uiState.update { it.copy(statusMessage = "Quadro \"${target.name}\" está travado!") }
            return
        }
        updateMangaPanel(target.copy(opaqueBackground = !target.opaqueBackground), recordUndo = true)
    }

    private fun reorderMangaPanelZ(panelId: String, mode: String) {
        val page = _uiState.value.activeMangaProject?.activePage ?: return
        val target = page.panels.firstOrNull { it.id == panelId } ?: return
        if (target.isLocked) {
            _uiState.update { it.copy(statusMessage = "Quadro \"${target.name}\" está travado!") }
            return
        }
        val sorted = MangaLayerCompositor.orderedPanels(page.panels).toMutableList()
        val idx = sorted.indexOfFirst { it.id == panelId }
        if (idx < 0 || sorted.size <= 1) return
        val dst = when (mode) {
            "FRONT" -> sorted.lastIndex
            "FORWARD" -> (idx + 1).coerceAtMost(sorted.lastIndex)
            "BACKWARD" -> (idx - 1).coerceAtLeast(0)
            "BACK" -> 0
            else -> idx
        }
        if (dst == idx) return
        val item = sorted.removeAt(idx)
        sorted.add(dst, item)
        val normalized = sorted.mapIndexed { i, p -> p.copy(zIndex = i) }
        updateActiveMangaPage(recordUndo = true) { p, _ -> p.copy(panels = normalized) }
        broadcastPanelsKhqDelta(page.id, normalized)
    }

    fun bringMangaPanelToFront(panelId: String) = reorderMangaPanelZ(panelId, "FRONT")
    fun bringMangaPanelForward(panelId: String) = reorderMangaPanelZ(panelId, "FORWARD")
    fun sendMangaPanelBackward(panelId: String) = reorderMangaPanelZ(panelId, "BACKWARD")
    fun sendMangaPanelToBack(panelId: String) = reorderMangaPanelZ(panelId, "BACK")

    fun toggleMangaPanelLock(panelId: String) {
        val pageId = _uiState.value.activeMangaProject?.activePage?.id ?: return
        updateActiveMangaPage(recordUndo = false) { page, _ ->
            page.copy(panels = page.panels.map { if (it.id == panelId) it.copy(isLocked = !it.isLocked) else it })
        }
        val updatedPanels = _uiState.value.activeMangaProject?.activePage?.panels ?: return
        broadcastPanelsKhqDelta(pageId, updatedPanels)
    }

    /**
     * Clears interior & owned strokes, balloons, and loose texts of [panelId]
     * while preserving the VectorPanelFrame border intact. Blocked if locked.
     */
    fun clearMangaPanelContent(panelId: String) {
        val page = _uiState.value.activeMangaProject?.activePage ?: return
        val target = page.panels.firstOrNull { it.id == panelId } ?: return
        if (target.isLocked) {
            _uiState.update { it.copy(statusMessage = "Quadro \"${target.name}\" está travado!") }
            return
        }
        val sortedPanels = MangaLayerCompositor.orderedPanels(page.panels)
        updateActiveMangaPage(recordUndo = true) { p, _ ->
            val nextLayers = p.layers.map { layer ->
                if (layer.isLocked) layer else {
                    val extras = p.extrasFor(layer.id)
                    if (extras.ownerPanelId == panelId) {
                        layer.copy(strokes = emptyList())
                    } else {
                        layer.copy(strokes = layer.strokes.filterNot { st ->
                            MangaLayerCompositor.resolveStrokePanelId(st, extras, sortedPanels) == panelId
                        })
                    }
                }
            }
            val nextBalloons = p.balloons.filterNot { b ->
                !b.isLocked && target.containsPoint(b.centerX, b.centerY)
            }
            val nextLoose = p.looseTexts.filterNot { lt ->
                !lt.isLocked && target.containsPoint(lt.x, lt.y)
            }
            p.copy(layers = nextLayers, balloons = nextBalloons, looseTexts = nextLoose)
        }
        _uiState.update { it.copy(statusMessage = "Conteúdo do ${target.name} limpo!") }
        val updatedPage = _uiState.value.activeMangaProject?.activePage ?: return
        broadcastPanelsKhqDelta(updatedPage.id, updatedPage.panels)
        broadcastLayerExtrasKhqDelta(updatedPage)
    }

    /**
     * Deletes the Koma frame [panelId] AND all exclusive owned layers and interior strokes,
     * balloons, and loose texts. Blocked if locked. Fully undoable.
     */
    fun deleteMangaPanelFull(panelId: String) {
        val page = _uiState.value.activeMangaProject?.activePage ?: return
        val target = page.panels.firstOrNull { it.id == panelId } ?: return
        if (target.isLocked) {
            _uiState.update { it.copy(statusMessage = "Quadro \"${target.name}\" está travado!") }
            return
        }
        val sortedPanels = MangaLayerCompositor.orderedPanels(page.panels)
        updateActiveMangaPage(recordUndo = true) { p, _ ->
            val keptLayers = ArrayList<Layer>(p.layers.size)
            val removedLayerIds = HashSet<String>()
            for (layer in p.layers) {
                val extras = p.extrasFor(layer.id)
                if (extras.ownerPanelId == panelId && !extras.isFolder && p.layers.size - removedLayerIds.size > 1) {
                    removedLayerIds.add(layer.id)
                } else {
                    val cleanedStrokes = if (layer.isLocked) layer.strokes else {
                        layer.strokes.filterNot { st ->
                            MangaLayerCompositor.resolveStrokePanelId(st, extras, sortedPanels) == panelId
                        }
                    }
                    keptLayers.add(layer.copy(strokes = cleanedStrokes))
                }
            }
            val safeLayers = if (keptLayers.isEmpty()) listOf(Layer(name = "Arte-Final")) else keptLayers
            val cleanedExtras = p.layerExtras.filterKeys { it !in removedLayerIds }
                .mapValues { (_, ex) -> if (ex.ownerPanelId == panelId) ex.copy(ownerPanelId = null) else ex }
            val nextPanels = MangaLayerCompositor.orderedPanels(p.panels.filterNot { it.id == panelId })
                .mapIndexed { idx, frame -> frame.copy(zIndex = idx) }
            val nextBalloons = p.balloons.filterNot { b -> !b.isLocked && target.containsPoint(b.centerX, b.centerY) }
            val nextLoose = p.looseTexts.filterNot { lt -> !lt.isLocked && target.containsPoint(lt.x, lt.y) }
            p.copy(
                panels = nextPanels,
                layers = safeLayers,
                activeLayerIndex = p.activeLayerIndex.coerceIn(0, safeLayers.lastIndex),
                layerExtras = cleanedExtras,
                balloons = nextBalloons,
                looseTexts = nextLoose
            )
        }
        _uiState.update { st ->
            st.copy(
                mangaSelectedPanelId = if (st.mangaSelectedPanelId == panelId) null else st.mangaSelectedPanelId,
                mangaActiveMaskedPanelId = if (st.mangaActiveMaskedPanelId == panelId) null else st.mangaActiveMaskedPanelId,
                statusMessage = "Quadro ${target.name} excluído completamente!"
            )
        }
        val updatedPage = _uiState.value.activeMangaProject?.activePage ?: return
        broadcastPanelsKhqDelta(updatedPage.id, updatedPage.panels)
        broadcastLayerExtrasKhqDelta(updatedPage)
    }

    fun deleteMangaPanel(panelId: String) = deleteMangaPanelFull(panelId)

    fun clearMangaPanels() {
        val pageId = _uiState.value.activeMangaProject?.activePage?.id ?: return
        updateActiveMangaPage { page, _ ->
            val unlockedRemain = page.panels.filter { it.isLocked }
            if (unlockedRemain.size == page.panels.size) page else page.copy(panels = unlockedRemain)
        }
        _uiState.update { it.copy(mangaActiveMaskedPanelId = null, mangaSelectedPanelId = null) }
        val updatedPanels = _uiState.value.activeMangaProject?.activePage?.panels ?: return
        broadcastPanelsKhqDelta(pageId, updatedPanels)
    }

    fun knifeCutMangaPanels(x1: Float, y1: Float, x2: Float, y2: Float) {
        val page = _uiState.value.activeMangaProject?.activePage ?: return
        val nextPanels = ArrayList<VectorPanelFrame>()
        var didCut = false
        for (panel in page.panels) {
            val split = MangaPanelEngine.knifeCutPanel(panel, x1, y1, x2, y2)
            if (split != null) {
                nextPanels.add(split.first)
                nextPanels.add(split.second)
                didCut = true
            } else {
                nextPanels.add(panel)
            }
        }
        if (didCut) {
            updateActiveMangaPage { p, _ -> p.copy(panels = nextPanels) }
            broadcastPanelsKhqDelta(page.id, nextPanels)
        }
    }

    fun quickSplitActiveMangaPanel(preset: String, gutterPx: Float = 24f): Boolean {
        val state = _uiState.value
        val page = state.activeMangaProject?.activePage ?: return false
        val target = state.mangaSelectedPanelId?.let { id ->
            page.panels.firstOrNull { it.id == id && !it.isLocked }
        } ?: page.panels.firstOrNull { !it.isLocked } ?: return false
        val split = MangaPanelEngine.quickSplitPanel(target, preset, gutterPx) ?: return false
        val nextPanels = ArrayList<VectorPanelFrame>(page.panels.size + 1)
        for (p in page.panels) {
            if (p.id == target.id) {
                nextPanels.add(split.first)
                nextPanels.add(split.second)
            } else {
                nextPanels.add(p)
            }
        }
        updateActiveMangaPage { p, _ -> p.copy(panels = nextPanels) }
        _uiState.update { st ->
            st.copy(
                mangaSelectedPanelId = split.first.id,
                mangaActiveMaskedPanelId = if (st.mangaActiveMaskedPanelId == target.id) null else st.mangaActiveMaskedPanelId
            )
        }
        broadcastPanelsKhqDelta(page.id, nextPanels)
        return true
    }

    fun enterMangaPanelMaskMode(panelId: String) {
        val page = _uiState.value.activeMangaProject?.activePage ?: return
        val panel = page.panels.firstOrNull { it.id == panelId } ?: return
        var createdLayer: Layer? = null
        updateActiveMangaPage(recordUndo = false) { p, _ ->
            val existingIdx = p.layers.indexOfFirst { layer ->
                !p.extrasFor(layer.id).isFolder && p.extrasFor(layer.id).ownerPanelId == panelId
            }
            if (existingIdx >= 0) {
                p.copy(activeLayerIndex = existingIdx)
            } else {
                val newLayer = Layer(name = "Arte ${panel.name}")
                createdLayer = newLayer
                val newExtras = p.layerExtras + (newLayer.id to MangaLayerExtras(layerId = newLayer.id, ownerPanelId = panelId))
                p.copy(
                    layers = listOf(newLayer) + p.layers,
                    activeLayerIndex = 0,
                    layerExtras = newExtras
                )
            }
        }
        _uiState.update {
            it.copy(
                mangaActiveMaskedPanelId = panelId,
                mangaSelectedPanelId = panelId,
                statusMessage = "Editando dentro do ${panel.name} (Máscara Koma)"
            )
        }
        if (_uiState.value.connectionStatus == com.example.model.ConnectionStatus.CONNECTED) {
            createdLayer?.let { layer ->
                multiplayerEngine.sendKhqDelta(
                    CoopKhqDelta(
                        pageId = page.id,
                        peerId = _uiState.value.userAccount.id.ifBlank { "peer" },
                        opSeq = multiplayerEngine.coopStateCoordinator.nextLocalOpSeq(),
                        opType = CoopKhqOpType.LAYER_SYNC,
                        payloadJson = FileImportExportManager.layerToJson(layer).toString()
                    )
                )
            }
            _uiState.value.activeMangaProject?.activePage?.let { broadcastLayerExtrasKhqDelta(it) }
        }
    }

    fun exitMangaPanelMaskMode() {
        _uiState.update {
            it.copy(
                mangaActiveMaskedPanelId = null,
                mangaSelectedStrokeIds = emptySet(),
                mangaLassoPoints = emptyList()
            )
        }
    }

    // --- Unified Manga Bucket Engine (100% Parity with Animation 2D BucketFillConfig + Mesh + Koma Mask) ---

    fun performMangaBucketFill(
        worldX: Float,
        worldY: Float,
        colorArgb: Long,
        tolerance: Int? = null,
        closeGapsPixels: Int? = null,
        expandPixels: Int? = null
    ) {
        val state = _uiState.value
        val proj = state.activeMangaProject ?: return
        val page = proj.activePage
        val pageW = page.widthPx.coerceAtLeast(1)
        val pageH = page.heightPx.coerceAtLeast(1)
        val cfg = state.bucketConfig
        val effTolerance = (tolerance ?: cfg.tolerance).coerceIn(0, 140)
        val effCloseGaps = (closeGapsPixels ?: cfg.closeGapsPixels).coerceIn(0, 6)
        val effExpand = (expandPixels ?: cfg.expandPixels).coerceIn(-8, 24)
        val fillOpacity = (state.brushOpacity * cfg.fillOpacity).coerceIn(0.05f, 1.0f)

        val sortedPanels = MangaLayerCompositor.orderedPanels(page.panels)
        val maskedPanel = state.mangaActiveMaskedPanelId?.let { id ->
            sortedPanels.firstOrNull { it.id == id }
        } ?: sortedPanels.lastOrNull { MangaPanelEngine.isPointInsidePanel(it, worldX, worldY) }

        if (maskedPanel?.isLocked == true) {
            _uiState.update { it.copy(statusMessage = "Quadro \"${maskedPanel.name}\" está travado!") }
            return
        }
        if (state.mangaActiveMaskedPanelId != null && maskedPanel != null &&
            !MangaPanelEngine.isPointInsidePanel(maskedPanel, worldX, worldY)
        ) {
            return
        }

        val clipPoly: List<StrokePoint>? = maskedPanel?.let { panel ->
            if (panel.shapeKind == com.example.model.KomaShapeKind.OVAL) {
                val cx = (panel.minX + panel.maxX) * 0.5f
                val cy = (panel.minY + panel.maxY) * 0.5f
                val rx = ((panel.maxX - panel.minX) * 0.5f).coerceAtLeast(4f)
                val ry = ((panel.maxY - panel.minY) * 0.5f).coerceAtLeast(4f)
                (0 until 32).map { i ->
                    val a = (i.toDouble() / 32.0) * Math.PI * 2.0
                    StrokePoint(cx + (kotlin.math.cos(a) * rx).toFloat(), cy + (kotlin.math.sin(a) * ry).toFloat())
                }
            } else {
                val n = minOf(panel.pointsX.size, panel.pointsY.size)
                (0 until n).map { i -> StrokePoint(panel.pointsX[i], panel.pointsY[i]) }
            }
        }?.takeIf { it.size >= 3 }

        val refLayerIds: Set<String>? = if (cfg.referenceMode == BucketReferenceMode.SELECTED_LAYERS) {
            val chosen = page.layers.filter {
                it.isVisible && !page.extrasFor(it.id).isFolder &&
                    (it.isBucketReference || it.id in cfg.selectedReferenceLayerIds)
            }.map { it.id }.toSet()
            if (chosen.isNotEmpty()) chosen else null
        } else null

        val targetLayers = page.layers.filter { layer ->
            if (!layer.isVisible || page.extrasFor(layer.id).isFolder) return@filter false
            if (refLayerIds != null && layer.id !in refLayerIds) return@filter false
            val ownerId = page.extrasFor(layer.id).ownerPanelId
            maskedPanel == null || ownerId == null || ownerId == maskedPanel.id
        }

        val isOutsideSheet = worldX < 0f || worldX > pageW || worldY < 0f || worldY > pageH
        var bMinX = if (maskedPanel != null && !isOutsideSheet) (maskedPanel.minX - 16f).coerceAtLeast(0f) else 0f
        var bMinY = if (maskedPanel != null && !isOutsideSheet) (maskedPanel.minY - 16f).coerceAtLeast(0f) else 0f
        var bMaxX = if (maskedPanel != null && !isOutsideSheet) (maskedPanel.maxX + 16f).coerceAtMost(pageW.toFloat()) else pageW.toFloat()
        var bMaxY = if (maskedPanel != null && !isOutsideSheet) (maskedPanel.maxY + 16f).coerceAtMost(pageH.toFloat()) else pageH.toFloat()
        for (layer in targetLayers) {
            val ownerId = page.extrasFor(layer.id).ownerPanelId
            val shouldExpandFromLayer = maskedPanel == null || ownerId == maskedPanel.id || isOutsideSheet
            if (!shouldExpandFromLayer) continue
            for (st in layer.strokes) {
                if (st.points.isEmpty()) continue
                val pad = st.brushSize * 0.6f + 64f
                val sMinX = (if (st.minX != Float.MAX_VALUE) st.minX else st.points.minOf { it.x }) - pad
                val sMinY = (if (st.minY != Float.MAX_VALUE) st.minY else st.points.minOf { it.y }) - pad
                val sMaxX = (if (st.maxX != -Float.MAX_VALUE) st.maxX else st.points.maxOf { it.x }) + pad
                val sMaxY = (if (st.maxY != -Float.MAX_VALUE) st.maxY else st.points.maxOf { it.y }) + pad
                if (sMinX < bMinX) bMinX = sMinX
                if (sMinY < bMinY) bMinY = sMinY
                if (sMaxX > bMaxX) bMaxX = sMaxX
                if (sMaxY > bMaxY) bMaxY = sMaxY
            }
        }
        if (worldX < bMinX || worldX > bMaxX || worldY < bMinY || worldY > bMaxY) {
            val msg = I18nManager.stringsFor(state.preferences.appLanguage).bucketOpenAreaAborted
            _uiState.update { it.copy(statusMessage = msg) }
            return
        }

        val winLeft = bMinX - 8f
        val winTop = bMinY - 8f
        val winW = (bMaxX + 8f - winLeft).coerceAtLeast(1f)
        val winH = (bMaxY + 8f - winTop).coerceAtLeast(1f)
        val mangaStopsJson = if (cfg.fillMode == BucketFillMode.GRADIENT && cfg.gradientStops.size >= 2) {
            org.json.JSONArray().apply {
                cfg.gradientStops.forEach { st ->
                    put(org.json.JSONObject().apply {
                        put("pos", st.position.toDouble())
                        put("argb", st.color)
                    })
                }
            }.toString()
        } else null
        val activeMeshPts = if (cfg.fillMode == BucketFillMode.TEXTURE && cfg.meshControlPoints.size >= 4) {
            cfg.meshControlPoints
        } else null

        bucketFillJob?.cancel()
        NativeRustBridge.resetFloodFillCancellation()
        bucketFillJob = viewModelScope.launch {
            var abortedVoid = false
            var fillScaleUsed = 1.0f
            val spans = withContext(KodanimaDispatchers.backgroundRender) {
                var bmp: Bitmap? = null
                try {
                    val maxDim = 2200f
                    val fillScale = if (winW > maxDim || winH > maxDim) {
                        min(maxDim / winW, maxDim / winH)
                    } else 1.0f
                    fillScaleUsed = fillScale
                    val bmpW = (winW * fillScale).toInt().coerceIn(8, 2200)
                    val bmpH = (winH * fillScale).toInt().coerceIn(8, 2200)

                    bmp = KodanimaBitmapPool.acquire(bmpW, bmpH, Bitmap.Config.ARGB_8888, android.graphics.Color.TRANSPARENT)
                    val canvas = android.graphics.Canvas(bmp)
                    val vpMat = android.graphics.Matrix().apply {
                        postTranslate(-winLeft, -winTop)
                        postScale(fillScale, fillScale)
                    }
                    KodanimaGraphicsEngine.drawLayersStackToCanvas(
                        layers = targetLayers,
                        canvas = canvas,
                        targetWidth = pageW,
                        targetHeight = pageH,
                        allowOutOfBounds = true,
                        viewportMatrix = vpMat,
                        viewportWidth = bmpW,
                        viewportHeight = bmpH
                    )
                    if (sortedPanels.isNotEmpty()) {
                        canvas.save()
                        canvas.concat(vpMat)
                        val pPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            style = android.graphics.Paint.Style.STROKE
                            color = android.graphics.Color.BLACK
                        }
                        for (panel in sortedPanels) {
                            pPaint.strokeWidth = panel.borderWidth.coerceAtLeast(3f)
                            canvas.drawPath(MangaPanelEngine.buildPanelPath(panel), pPaint)
                        }
                        canvas.restore()
                    }
                    val px = ((worldX - winLeft) * fillScale).toInt().coerceIn(0, bmpW - 1)
                    val py = ((worldY - winTop) * fillScale).toInt().coerceIn(0, bmpH - 1)
                    val res = KodanimaGraphicsEngine.createSafeFloodFillSpans(
                        bitmap = bmp,
                        startX = px,
                        startY = py,
                        offsetX = winLeft,
                        offsetY = winTop,
                        worldScale = fillScale,
                        tolerance = effTolerance,
                        selectionPoly = clipPoly,
                        isSelectionInverted = false,
                        expandPixels = effExpand,
                        closeGapsPixels = effCloseGaps,
                        abortOnOuterPerimeter = isOutsideSheet || maskedPanel == null,
                        aaFeather = 0.75f
                    )
                    if (res.isUnboundedVoid) {
                        abortedVoid = true
                        emptyList()
                    } else {
                        res.spans
                    }
                } finally {
                    KodanimaBitmapPool.release(bmp)
                }
            }
            if (abortedVoid) {
                val msg = I18nManager.stringsFor(_uiState.value.preferences.appLanguage).bucketOpenAreaAborted
                _uiState.update { it.copy(statusMessage = msg) }
                return@launch
            }
            if (spans.isNotEmpty()) {
                var sMinX = Float.MAX_VALUE; var sMinY = Float.MAX_VALUE
                var sMaxX = -Float.MAX_VALUE; var sMaxY = -Float.MAX_VALUE
                for (pt in spans) {
                    if (pt.x < sMinX) sMinX = pt.x
                    if (pt.y < sMinY) sMinY = pt.y
                    if (pt.x > sMaxX) sMaxX = pt.x
                    if (pt.y > sMaxY) sMaxY = pt.y
                }
                val step = max(1f, 1f / fillScaleUsed.coerceAtLeast(0.05f))
                val bucketStroke = DrawingStroke(
                    tool = ToolType.BUCKET,
                    color = colorArgb,
                    brushSize = step,
                    opacity = fillOpacity,
                    points = spans,
                    isFilled = true,
                    clipPolygon = clipPoly,
                    clipInverted = false,
                    clipBoundsWidth = pageW.toFloat(),
                    clipBoundsHeight = pageH.toFloat(),
                    minX = sMinX,
                    minY = sMinY,
                    maxX = sMaxX,
                    maxY = sMaxY,
                    bucketFillModeName = cfg.fillMode.name,
                    bucketGradientTypeName = cfg.gradientType.name,
                    bucketGradientAngleDeg = cfg.gradientAngleDeg,
                    bucketGradientStopsJson = mangaStopsJson,
                    bucketTextureUri = if (cfg.fillMode == BucketFillMode.TEXTURE) cfg.texturePatternUri else null,
                    bucketTextureScale = cfg.textureScale,
                    bucketTextureRotationDeg = cfg.textureRotationDeg,
                    bucketMeshGridDensity = if (activeMeshPts != null) cfg.meshGridDensity else 0,
                    bucketMeshControlPoints = activeMeshPts
                )
                commitMangaBucketStrokeToDestination(bucketStroke, enclosingPanelId = maskedPanel?.id)
            }
        }
    }

    private fun commitMangaBucketStrokeToDestination(stroke: DrawingStroke, enclosingPanelId: String?) {
        val stateNow = _uiState.value
        val cfg = stateNow.bucketConfig
        val page = stateNow.activeMangaProject?.activePage ?: return
        if (!cfg.paintUnderneathLineArt) {
            commitMangaStroke(stroke)
            return
        }
        val layers = page.layers
        val activeIdx = page.activeLayerIndex.coerceIn(0, (layers.size - 1).coerceAtLeast(0))
        val explicitIdx = cfg.activeBucketTargetLayerId?.let { targetId ->
            layers.indexOfFirst { it.id == targetId && it.isVisible && !it.isLocked && !page.extrasFor(it.id).isFolder }
        }?.takeIf { it >= 0 }
        // Manga layers are top-to-bottom (index 0 = top), so underneath line art = index > activeIdx
        val existingBelowIdx = ((activeIdx + 1)..layers.lastIndex).firstOrNull { idx ->
            val l = layers[idx]
            l.isBucketLayer && l.isVisible && !l.isLocked && !page.extrasFor(l.id).isFolder
        } ?: layers.indexOfFirst { l ->
            l.isBucketLayer && l.isVisible && !l.isLocked && !page.extrasFor(l.id).isFolder
        }.takeIf { it >= 0 }

        val targetIdx = explicitIdx ?: existingBelowIdx ?: run {
            val newLayer = Layer(
                name = "Balde ${layers.count { it.isBucketLayer } + 1}",
                isBucketLayer = true
            )
            val insertAt = (activeIdx + 1).coerceIn(0, layers.size)
            updateActiveMangaPage(recordUndo = false) { p, _ ->
                val list = p.layers.toMutableList()
                list.add(insertAt.coerceIn(0, list.size), newLayer)
                val nextExtras = if (enclosingPanelId != null) {
                    p.layerExtras + (newLayer.id to MangaLayerExtras(layerId = newLayer.id, ownerPanelId = enclosingPanelId))
                } else p.layerExtras
                p.copy(layers = list, layerExtras = nextExtras)
            }
            _uiState.update { st ->
                st.copy(bucketConfig = st.bucketConfig.copy(activeBucketTargetLayerId = newLayer.id))
            }
            insertAt
        }
        commitMangaStroke(stroke, targetLayerIndexOverride = targetIdx)
    }

    fun toggleMangaLayerBucketReference(index: Int) {
        val page = _uiState.value.activeMangaProject?.activePage ?: return
        val target = page.layers.getOrNull(index) ?: return
        val nextRef = !target.isBucketReference
        updateActiveMangaPage(recordUndo = false) { p, _ ->
            p.copy(layers = p.layers.mapIndexed { i, l -> if (i == index) l.copy(isBucketReference = nextRef) else l })
        }
        _uiState.update { st ->
            val nextIds = if (nextRef) st.bucketConfig.selectedReferenceLayerIds + target.id
            else st.bucketConfig.selectedReferenceLayerIds - target.id
            st.copy(bucketConfig = st.bucketConfig.copy(selectedReferenceLayerIds = nextIds))
        }
    }

    fun addMangaBucketLayer() {
        val page = _uiState.value.activeMangaProject?.activePage ?: return
        val activeIdx = page.activeLayerIndex.coerceIn(0, (page.layers.size - 1).coerceAtLeast(0))
        val newLayer = Layer(name = "Balde ${page.layers.count { it.isBucketLayer } + 1}", isBucketLayer = true)
        val insertAt = (activeIdx + 1).coerceIn(0, page.layers.size)
        updateActiveMangaPage(recordUndo = true) { p, _ ->
            val list = p.layers.toMutableList()
            list.add(insertAt.coerceIn(0, list.size), newLayer)
            val panelId = _uiState.value.mangaActiveMaskedPanelId
            val nextExtras = if (panelId != null) {
                p.layerExtras + (newLayer.id to MangaLayerExtras(layerId = newLayer.id, ownerPanelId = panelId))
            } else p.layerExtras
            p.copy(layers = list, layerExtras = nextExtras)
        }
        _uiState.update { st ->
            st.copy(
                bucketConfig = st.bucketConfig.copy(
                    paintUnderneathLineArt = true,
                    activeBucketTargetLayerId = newLayer.id
                ),
                statusMessage = "Camada de Balde criada abaixo da Line Art!"
            )
        }
    }

    fun copySelectedMangaElements() {
        val state = _uiState.value
        val page = state.activeMangaProject?.activePage ?: return
        val selIds = state.mangaSelectedStrokeIds
        if (selIds.isEmpty()) return
        mangaClipboardStrokes = page.layers.flatMap { it.strokes }.filter { it.id in selIds }
        if (mangaClipboardStrokes.isNotEmpty()) {
            _uiState.update { it.copy(statusMessage = "${mangaClipboardStrokes.size} traço(s) copiado(s)!") }
        }
    }

    fun cutSelectedMangaElements() {
        copySelectedMangaElements()
        if (_uiState.value.mangaSelectedStrokeIds.isNotEmpty()) {
            deleteSelectedMangaElements()
        }
    }

    fun pasteMangaClipboardElements() {
        if (mangaClipboardStrokes.isEmpty()) return
        val pastedIds = HashSet<String>()
        val offset = 28f
        updateActiveMangaPage(recordUndo = true) { page, _ ->
            val idx = page.activeLayerIndex.coerceIn(0, (page.layers.size - 1).coerceAtLeast(0))
            val target = page.layers.getOrNull(idx) ?: return@updateActiveMangaPage page
            if (target.isLocked || page.extrasFor(target.id).isFolder) return@updateActiveMangaPage page
            val clones = mangaClipboardStrokes.map { st ->
                val newId = UUID.randomUUID().toString()
                pastedIds.add(newId)
                SelectionGeometryHelper.withRecomputedBounds(
                    st.copy(id = newId, points = st.points.map { it.copy(x = it.x + offset, y = it.y + offset) })
                )
            }
            val list = page.layers.toMutableList()
            list[idx] = target.copy(strokes = target.strokes + clones)
            page.copy(layers = list)
        }
        if (pastedIds.isNotEmpty()) {
            _uiState.update { it.copy(mangaSelectedStrokeIds = pastedIds, statusMessage = "Colado!") }
        }
    }

    // --- Manga Studio Selection Arrow & Lasso (Isolated inside active Koma mask when entered) ---

    fun setMangaLassoPoints(points: List<StrokePoint>) {
        val closed = if (points.size >= 3 && points.first() != points.last()) points + points.first() else points
        _uiState.update { it.copy(mangaLassoPoints = closed, mangaLassoInverted = false) }
    }

    fun invertMangaSelection() {
        val state = _uiState.value
        if (state.mangaLassoPoints.size < 3) return
        val nextInv = !state.mangaLassoInverted
        _uiState.update {
            it.copy(
                mangaLassoInverted = nextInv,
                statusMessage = if (nextInv) {
                    "Laço invertido: área externa selecionada e interior protegido."
                } else {
                    "Laço normal restaurado: interior selecionado."
                }
            )
        }
        selectMangaElementsInLasso()
    }

    fun selectMangaBalloon(id: String?) {
        _uiState.update { it.copy(mangaSelectedBalloonId = id, mangaSelectedLooseTextId = if (id != null) null else it.mangaSelectedLooseTextId) }
    }

    fun selectMangaLooseText(id: String?) {
        _uiState.update { it.copy(mangaSelectedLooseTextId = id, mangaSelectedBalloonId = if (id != null) null else it.mangaSelectedBalloonId) }
    }

    fun clearMangaSelection() {
        _uiState.update {
            it.copy(
                mangaLassoPoints = emptyList(),
                mangaLassoInverted = false,
                mangaSelectedStrokeIds = emptySet(),
                mangaSelectedBalloonId = null,
                mangaSelectedLooseTextId = null,
                mangaSelectedPanelId = null
            )
        }
    }

    fun selectMangaElementsInLasso() {
        val state = _uiState.value
        val page = state.activeMangaProject?.activePage ?: return
        val poly = state.mangaLassoPoints
        if (poly.size < 3) return
        val inverted = state.mangaLassoInverted
        val maskedPanel = state.mangaActiveMaskedPanelId?.let { id -> page.panels.firstOrNull { it.id == id } }
        val selectedIds = LinkedHashSet<String>()
        for (layer in page.layers) {
            if (!layer.isVisible || layer.isLocked) continue
            val ownerId = page.extrasFor(layer.id).ownerPanelId
            if (maskedPanel != null && ownerId != null && ownerId != maskedPanel.id) continue
            val eligible = if (maskedPanel == null) layer.strokes else layer.strokes.filter { st ->
                st.points.any { pt -> MangaPanelEngine.isPointInsidePanel(maskedPanel, pt.x, pt.y) }
            }
            val split = SelectionGeometryHelper.splitStrokesBySelection(
                strokes = eligible,
                poly = poly,
                isInverted = inverted,
                boundsWidth = page.widthPx.toFloat(),
                boundsHeight = page.heightPx.toFloat()
            )
            selectedIds.addAll(split.affectedOriginalIds)
        }
        val bMatch = page.balloons.firstOrNull { b ->
            val inPoly = SelectionGeometryHelper.isPointInPolygon(b.centerX, b.centerY, poly)
            (if (inverted) !inPoly else inPoly) &&
                (maskedPanel == null || MangaPanelEngine.isPointInsidePanel(maskedPanel, b.centerX, b.centerY))
        }
        val ltMatch = page.looseTexts.firstOrNull { lt ->
            val inPoly = SelectionGeometryHelper.isPointInPolygon(lt.x, lt.y, poly)
            (if (inverted) !inPoly else inPoly) &&
                (maskedPanel == null || MangaPanelEngine.isPointInsidePanel(maskedPanel, lt.x, lt.y))
        }
        _uiState.update {
            it.copy(
                mangaSelectedStrokeIds = selectedIds,
                mangaSelectedBalloonId = bMatch?.id ?: it.mangaSelectedBalloonId,
                mangaSelectedLooseTextId = ltMatch?.id ?: it.mangaSelectedLooseTextId
            )
        }
    }

    private fun isPointHittingStroke(st: DrawingStroke, worldX: Float, worldY: Float): Boolean {
        if (st.points.isEmpty()) return false
        if (st.tool == ToolType.BUCKET) {
            val step = st.brushSize.coerceAtLeast(1f)
            val pairCount = (st.points.size / 2) * 2
            var i = 0
            while (i < pairCount) {
                val p0 = st.points[i]
                val p1 = st.points[i + 1]
                val x0 = min(p0.x, p1.x) - 6f
                val x1 = max(p0.x, p1.x) + step + 6f
                val y0 = p0.y - 6f
                val y1 = p0.y + step + 6f
                if (worldX in x0..x1 && worldY in y0..y1) return true
                i += 2
            }
            return false
        }
        return st.points.any { pt -> hypot(pt.x - worldX, pt.y - worldY) <= max(24f, st.brushSize * 1.6f) }
    }

    fun selectMangaStrokeAt(worldX: Float, worldY: Float): String? {
        val state = _uiState.value
        val page = state.activeMangaProject?.activePage ?: return null
        val maskedPanel = state.mangaActiveMaskedPanelId?.let { id -> page.panels.firstOrNull { it.id == id } }
        if (maskedPanel != null && !MangaPanelEngine.isPointInsidePanel(maskedPanel, worldX, worldY)) {
            return null
        }
        for (layer in page.layers.asReversed()) {
            if (!layer.isVisible || layer.isLocked) continue
            val ownerId = page.extrasFor(layer.id).ownerPanelId
            if (maskedPanel != null && ownerId != null && ownerId != maskedPanel.id) continue
            for (st in layer.strokes.asReversed()) {
                if (isPointHittingStroke(st, worldX, worldY)) {
                    _uiState.update { it.copy(mangaSelectedStrokeIds = setOf(st.id)) }
                    return st.id
                }
            }
        }
        return null
    }

    fun updateSelectedMangaGradientTransform(
        offsetX: Float,
        offsetY: Float,
        angleDeg: Float,
        scale: Float
    ) {
        val selStrokes = _uiState.value.mangaSelectedStrokeIds
        if (selStrokes.isEmpty()) return
        val safeScale = scale.coerceIn(0.15f, 6.0f)
        updateActiveMangaPage(recordUndo = false) { page, _ ->
            page.copy(
                layers = page.layers.map { layer ->
                    if (layer.isLocked) layer else layer.copy(
                        strokes = layer.strokes.map { st ->
                            if (st.id in selStrokes && st.tool == ToolType.BUCKET && st.bucketFillModeName == "GRADIENT") {
                                st.copy(
                                    bucketGradientOffsetX = offsetX,
                                    bucketGradientOffsetY = offsetY,
                                    bucketGradientAngleDeg = angleDeg,
                                    bucketGradientScale = safeScale
                                )
                            } else st
                        }
                    )
                }
            )
        }
    }

    fun transformSelectedMangaStrokes(
        scaleFactor: Float = 1f,
        rotationDegDelta: Float = 0f,
        skewXDelta: Float = 0f,
        skewYDelta: Float = 0f,
        opacityOverride: Float? = null
    ) {
        val state = _uiState.value
        val selStrokes = state.mangaSelectedStrokeIds
        if (selStrokes.isEmpty()) return
        val page = state.activeMangaProject?.activePage ?: return
        val targets = page.layers.flatMap { it.strokes }.filter { it.id in selStrokes }
        if (targets.isEmpty()) return
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for (st in targets) {
            for (pt in st.points) {
                if (pt.x < minX) minX = pt.x
                if (pt.y < minY) minY = pt.y
                if (pt.x > maxX) maxX = pt.x
                if (pt.y > maxY) maxY = pt.y
            }
        }
        if (minX > maxX) return
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val rad = Math.toRadians(rotationDegDelta.toDouble())
        val cosR = kotlin.math.cos(rad).toFloat()
        val sinR = kotlin.math.sin(rad).toFloat()
        updateActiveMangaPage(recordUndo = true) { curPage, _ ->
            curPage.copy(
                layers = curPage.layers.map { layer ->
                    if (layer.isLocked) layer else layer.copy(
                        strokes = layer.strokes.map { st ->
                            if (st.id !in selStrokes) st else {
                                val newPts = st.points.map { pt ->
                                    val dx0 = pt.x - cx
                                    val dy0 = pt.y - cy
                                    val sx = (dx0 + dy0 * skewXDelta) * scaleFactor
                                    val sy = (dy0 + dx0 * skewYDelta) * scaleFactor
                                    val rx = sx * cosR - sy * sinR
                                    val ry = sx * sinR + sy * cosR
                                    pt.copy(x = rx + cx, y = ry + cy)
                                }
                                val nextOp = opacityOverride?.coerceIn(0.05f, 1.0f) ?: st.opacity
                                SelectionGeometryHelper.withRecomputedBounds(
                                    st.copy(points = newPts, opacity = nextOp)
                                )
                            }
                        }
                    )
                }
            )
        }
    }

    fun bringSelectedMangaForward() = reorderMangaSelectedZ(forward = true)
    fun sendSelectedMangaBackward() = reorderMangaSelectedZ(forward = false)

    private fun reorderMangaSelectedZ(forward: Boolean) {
        val state = _uiState.value
        val selStrokes = state.mangaSelectedStrokeIds
        val selB = state.mangaSelectedBalloonId
        val selLt = state.mangaSelectedLooseTextId
        if (selStrokes.isEmpty() && selB == null && selLt == null) return
        updateActiveMangaPage(recordUndo = true) { page, _ ->
            var nextB = page.balloons
            if (selB != null) {
                val idx = nextB.indexOfFirst { it.id == selB }
                if (idx >= 0) {
                    val dst = if (forward) (idx + 1).coerceAtMost(nextB.lastIndex) else (idx - 1).coerceAtLeast(0)
                    if (dst != idx) nextB = nextB.toMutableList().apply { add(dst, removeAt(idx)) }
                }
            }
            var nextL = page.looseTexts
            if (selLt != null) {
                val idx = nextL.indexOfFirst { it.id == selLt }
                if (idx >= 0) {
                    val dst = if (forward) (idx + 1).coerceAtMost(nextL.lastIndex) else (idx - 1).coerceAtLeast(0)
                    if (dst != idx) nextL = nextL.toMutableList().apply { add(dst, removeAt(idx)) }
                }
            }
            val nextLayers = if (selStrokes.isEmpty()) page.layers else page.layers.map { l ->
                if (l.isLocked) l else {
                    val list = l.strokes.toMutableList()
                    if (forward) {
                        for (i in (list.size - 2) downTo 0) {
                            if (list[i].id in selStrokes && list[i + 1].id !in selStrokes) {
                                val tmp = list[i]; list[i] = list[i + 1]; list[i + 1] = tmp
                            }
                        }
                    } else {
                        for (i in 1 until list.size) {
                            if (list[i].id in selStrokes && list[i - 1].id !in selStrokes) {
                                val tmp = list[i]; list[i] = list[i - 1]; list[i - 1] = tmp
                            }
                        }
                    }
                    l.copy(strokes = list)
                }
            }
            page.copy(layers = nextLayers, balloons = nextB, looseTexts = nextL)
        }
    }

    fun createMangaFreeLooseTextQuick(worldX: Float, worldY: Float, defaultText: String = "Texto"): MangaLooseText {
        val colorNow = _uiState.value.currentColor
        val item = MangaLooseText(
            text = defaultText,
            x = worldX,
            y = worldY,
            width = 320f,
            height = 110f,
            fontSizeSp = 40f,
            textColor = if (colorNow == 0xFFFFFFFFL) 0xFF101218L else colorNow,
            outlineWidth = 2.5f,
            outlineColor = 0xFFFFFFFFL
        )
        addMangaLooseText(item)
        return item
    }

    fun moveSelectedMangaElements(dx: Float, dy: Float) {
        val state = _uiState.value
        val selStrokes = state.mangaSelectedStrokeIds
        val selB = state.mangaSelectedBalloonId
        val selLt = state.mangaSelectedLooseTextId
        val selPanel = if (state.mangaActiveMaskedPanelId == null) state.mangaSelectedPanelId else null
        if (selStrokes.isEmpty() && selB == null && selLt == null && selPanel == null) return
        val nextPoly = if (state.mangaLassoPoints.isNotEmpty()) {
            state.mangaLassoPoints.map { it.copy(x = it.x + dx, y = it.y + dy) }
        } else state.mangaLassoPoints

        updateActiveMangaPage(recordUndo = false) { page, _ ->
            val nextLayers = if (selStrokes.isEmpty()) page.layers else page.layers.map { layer ->
                if (layer.isLocked) layer else layer.copy(
                    strokes = layer.strokes.map { st ->
                        if (st.id !in selStrokes) st else st.copy(
                            points = st.points.map { it.copy(x = it.x + dx, y = it.y + dy) },
                            minX = if (st.minX != Float.MAX_VALUE) st.minX + dx else st.minX,
                            minY = if (st.minY != Float.MAX_VALUE) st.minY + dy else st.minY,
                            maxX = if (st.maxX != -Float.MAX_VALUE) st.maxX + dx else st.maxX,
                            maxY = if (st.maxY != -Float.MAX_VALUE) st.maxY + dy else st.maxY
                        )
                    }
                )
            }
            val nextBalloons = if (selB == null) page.balloons else page.balloons.map { b ->
                if (b.id == selB && !b.isLocked) {
                    b.copy(centerX = b.centerX + dx, centerY = b.centerY + dy, tailTipX = b.tailTipX + dx, tailTipY = b.tailTipY + dy)
                } else b
            }
            val nextLoose = if (selLt == null) page.looseTexts else page.looseTexts.map { lt ->
                if (lt.id == selLt && !lt.isLocked) lt.copy(x = lt.x + dx, y = lt.y + dy) else lt
            }
            val nextPanels = if (selPanel == null) page.panels else page.panels.map { p ->
                if (p.id == selPanel && !p.isLocked) MangaPanelEngine.translatePanel(p, dx, dy) else p
            }
            page.copy(layers = nextLayers, balloons = nextBalloons, looseTexts = nextLoose, panels = nextPanels)
        }
        _uiState.update { it.copy(mangaLassoPoints = nextPoly) }
    }

    fun deleteSelectedMangaElements() {
        val state = _uiState.value
        if (state.mangaLassoPoints.size >= 3) {
            deleteMangaSelectionByPolygon(eraseOutside = state.mangaLassoInverted)
            return
        }
        val selStrokes = state.mangaSelectedStrokeIds
        val selB = state.mangaSelectedBalloonId
        val selLt = state.mangaSelectedLooseTextId
        if (selStrokes.isEmpty() && selB == null && selLt == null) return
        updateActiveMangaPage(recordUndo = true) { page, _ ->
            page.copy(
                layers = if (selStrokes.isEmpty()) page.layers else page.layers.map { l ->
                    if (l.isLocked) l else l.copy(strokes = l.strokes.filterNot { it.id in selStrokes })
                },
                balloons = if (selB == null) page.balloons else page.balloons.filterNot { it.id == selB && !it.isLocked },
                looseTexts = if (selLt == null) page.looseTexts else page.looseTexts.filterNot { it.id == selLt && !it.isLocked }
            )
        }
        clearMangaSelection()
    }

    fun deleteMangaSelectionInside() = deleteMangaSelectionByPolygon(eraseOutside = false)

    fun deleteMangaSelectionOutside() = deleteMangaSelectionByPolygon(eraseOutside = true)

    private fun deleteMangaSelectionByPolygon(eraseOutside: Boolean) {
        val state = _uiState.value
        val poly = state.mangaLassoPoints
        if (poly.size < 3) return
        val maskedPanelId = state.mangaActiveMaskedPanelId
        var didChange = false
        updateActiveMangaPage(recordUndo = true) { page, _ ->
            val maskedPanel = maskedPanelId?.let { id -> page.panels.firstOrNull { it.id == id } }
            val nextLayers = page.layers.map { layer ->
                if (!layer.isVisible || layer.isLocked || page.extrasFor(layer.id).isFolder) return@map layer
                val ownerId = page.extrasFor(layer.id).ownerPanelId
                if (maskedPanel != null && ownerId != null && ownerId != maskedPanel.id) return@map layer
                val split = SelectionGeometryHelper.splitStrokesBySelection(
                    strokes = layer.strokes,
                    poly = poly,
                    isInverted = eraseOutside,
                    boundsWidth = page.widthPx.toFloat(),
                    boundsHeight = page.heightPx.toFloat()
                )
                if (split.affectedOriginalIds.isEmpty()) {
                    layer
                } else {
                    didChange = true
                    val remaining = layer.strokes.filterNot { it.id in split.affectedOriginalIds } + split.stationaryOutside
                    layer.copy(strokes = remaining)
                }
            }
            val nextBalloons = page.balloons.filterNot { b ->
                !b.isLocked &&
                    (maskedPanel == null || MangaPanelEngine.isPointInsidePanel(maskedPanel, b.centerX, b.centerY)) &&
                    run {
                        val inside = SelectionGeometryHelper.isPointInPolygon(b.centerX, b.centerY, poly)
                        if (eraseOutside) !inside else inside
                    }
            }
            val nextLoose = page.looseTexts.filterNot { lt ->
                !lt.isLocked &&
                    (maskedPanel == null || MangaPanelEngine.isPointInsidePanel(maskedPanel, lt.x, lt.y)) &&
                    run {
                        val inside = SelectionGeometryHelper.isPointInPolygon(lt.x, lt.y, poly)
                        if (eraseOutside) !inside else inside
                    }
            }
            if (nextBalloons.size != page.balloons.size || nextLoose.size != page.looseTexts.size) didChange = true
            page.copy(layers = nextLayers, balloons = nextBalloons, looseTexts = nextLoose)
        }
        clearMangaSelection()
        if (didChange) {
            _uiState.update {
                it.copy(
                    statusMessage = if (eraseOutside) {
                        "Área externa apagada: apenas o interior do laço foi mantido."
                    } else {
                        "Conteúdo interno do laço apagado."
                    }
                )
            }
        }
    }

    private fun broadcastPanelsKhqDelta(pageId: String, panels: List<VectorPanelFrame>) {
        if (_uiState.value.connectionStatus != com.example.model.ConnectionStatus.CONNECTED) return
        val arr = org.json.JSONArray()
        panels.forEach { arr.put(it.toJson()) }
        multiplayerEngine.sendKhqDelta(
            CoopKhqDelta(
                pageId = pageId,
                peerId = _uiState.value.userAccount.id.ifBlank { "peer" },
                opSeq = multiplayerEngine.coopStateCoordinator.nextLocalOpSeq(),
                opType = CoopKhqOpType.PANEL_SYNC,
                payloadJson = org.json.JSONObject().put("panels", arr).toString()
            )
        )
    }

    // --- Balloons & Independent Loose SFX Texts (CRUD + Rotate + Warp + Lock + LAN Sync) ---

    fun addMangaBalloon(balloon: SpeechBalloon) {
        val pageId = _uiState.value.activeMangaProject?.activePage?.id ?: return
        updateActiveMangaPage { page, _ ->
            page.copy(balloons = page.balloons + balloon)
        }
        broadcastBalloonKhqDelta(pageId, balloon)
    }

    fun updateMangaBalloon(balloon: SpeechBalloon, recordUndo: Boolean = true) {
        val pageId = _uiState.value.activeMangaProject?.activePage?.id ?: return
        updateActiveMangaPage(recordUndo = recordUndo) { page, _ ->
            page.copy(
                balloons = page.balloons.map { existing ->
                    if (existing.id == balloon.id) {
                        if (existing.isLocked && balloon.isLocked) existing else balloon
                    } else existing
                }
            )
        }
        broadcastBalloonKhqDelta(pageId, balloon)
    }

    fun toggleMangaBalloonLock(balloonId: String) {
        val page = _uiState.value.activeMangaProject?.activePage ?: return
        val target = page.balloons.firstOrNull { it.id == balloonId } ?: return
        updateMangaBalloon(target.copy(isLocked = !target.isLocked), recordUndo = false)
    }

    fun deleteMangaBalloon(balloonId: String) {
        val page = _uiState.value.activeMangaProject?.activePage ?: return
        val target = page.balloons.firstOrNull { it.id == balloonId } ?: return
        if (target.isLocked) return
        updateActiveMangaPage { p, _ ->
            p.copy(balloons = p.balloons.filterNot { it.id == balloonId })
        }
        if (_uiState.value.connectionStatus == com.example.model.ConnectionStatus.CONNECTED) {
            val payload = org.json.JSONObject().apply {
                put("action", "delete")
                put("id", balloonId)
            }.toString()
            multiplayerEngine.sendKhqDelta(
                CoopKhqDelta(
                    pageId = page.id,
                    peerId = _uiState.value.userAccount.id.ifBlank { "peer" },
                    opSeq = multiplayerEngine.coopStateCoordinator.nextLocalOpSeq(),
                    opType = CoopKhqOpType.BALLOON_SYNC,
                    payloadJson = payload
                )
            )
        }
    }

    fun moveMangaBalloon(balloonId: String, dx: Float, dy: Float) {
        updateActiveMangaPage(recordUndo = false) { page, _ ->
            page.copy(
                balloons = page.balloons.map { b ->
                    if (b.id == balloonId && !b.isLocked) {
                        b.copy(
                            centerX = b.centerX + dx,
                            centerY = b.centerY + dy,
                            tailTipX = b.tailTipX + dx,
                            tailTipY = b.tailTipY + dy
                        )
                    } else b
                }
            )
        }
    }

    private fun broadcastBalloonKhqDelta(pageId: String, balloon: SpeechBalloon) {
        if (_uiState.value.connectionStatus != com.example.model.ConnectionStatus.CONNECTED) return
        multiplayerEngine.sendKhqDelta(
            CoopKhqDelta(
                pageId = pageId,
                peerId = _uiState.value.userAccount.id.ifBlank { "peer" },
                opSeq = multiplayerEngine.coopStateCoordinator.nextLocalOpSeq(),
                opType = CoopKhqOpType.BALLOON_SYNC,
                payloadJson = balloon.toJson().toString()
            )
        )
    }

    fun addMangaLooseText(item: MangaLooseText) {
        val pageId = _uiState.value.activeMangaProject?.activePage?.id ?: return
        updateActiveMangaPage { page, _ ->
            page.copy(looseTexts = page.looseTexts + item)
        }
        broadcastLooseTextKhqDelta(pageId, item, isDelete = false)
    }

    fun updateMangaLooseText(item: MangaLooseText, recordUndo: Boolean = true) {
        val pageId = _uiState.value.activeMangaProject?.activePage?.id ?: return
        updateActiveMangaPage(recordUndo = recordUndo) { page, _ ->
            page.copy(
                looseTexts = page.looseTexts.map { existing ->
                    if (existing.id == item.id) {
                        if (existing.isLocked && item.isLocked) existing else item
                    } else existing
                }
            )
        }
        broadcastLooseTextKhqDelta(pageId, item, isDelete = false)
    }

    fun toggleMangaLooseTextLock(id: String) {
        val page = _uiState.value.activeMangaProject?.activePage ?: return
        val target = page.looseTexts.firstOrNull { it.id == id } ?: return
        updateMangaLooseText(target.copy(isLocked = !target.isLocked), recordUndo = false)
    }

    fun deleteMangaLooseText(id: String) {
        val page = _uiState.value.activeMangaProject?.activePage ?: return
        val target = page.looseTexts.firstOrNull { it.id == id } ?: return
        if (target.isLocked) return
        updateActiveMangaPage { p, _ ->
            p.copy(looseTexts = p.looseTexts.filterNot { it.id == id })
        }
        broadcastLooseTextKhqDelta(page.id, target, isDelete = true)
    }

    fun moveMangaLooseText(id: String, dx: Float, dy: Float) {
        updateActiveMangaPage(recordUndo = false) { page, _ ->
            page.copy(
                looseTexts = page.looseTexts.map { lt ->
                    if (lt.id == id && !lt.isLocked) lt.copy(x = lt.x + dx, y = lt.y + dy) else lt
                }
            )
        }
    }

    private fun broadcastLooseTextKhqDelta(pageId: String, item: MangaLooseText, isDelete: Boolean) {
        if (_uiState.value.connectionStatus != com.example.model.ConnectionStatus.CONNECTED) return
        val payload = if (isDelete) {
            org.json.JSONObject().apply {
                put("action", "delete")
                put("id", item.id)
            }.toString()
        } else {
            item.toJson().toString()
        }
        multiplayerEngine.sendKhqDelta(
            CoopKhqDelta(
                pageId = pageId,
                peerId = _uiState.value.userAccount.id.ifBlank { "peer" },
                opSeq = multiplayerEngine.coopStateCoordinator.nextLocalOpSeq(),
                opType = CoopKhqOpType.TEXT_SYNC,
                payloadJson = payload
            )
        )
    }

    fun importMangaFont(context: Context, uri: Uri) {
        val font = MangaBalloonEngine.importFontFromUri(context, uri)
        if (font != null) {
            updateMangaWithHistory(recordUndo = false) { proj ->
                val withoutDup = proj.embeddedFonts.filterNot {
                    it.sha256.isNotBlank() && it.sha256 == font.sha256
                }
                proj.copy(embeddedFonts = withoutDup + font)
            }
            val discovered = MangaPreferencesStore.discoverLocalFonts(
                context,
                _uiState.value.activeMangaProject?.embeddedFonts ?: emptyList()
            )
            _uiState.update {
                it.copy(
                    mangaAvailableLocalFonts = discovered,
                    statusMessage = "Fonte '${font.name}' incorporada ao .khq!"
                )
            }
        } else {
            _uiState.update { it.copy(statusMessage = "Não foi possível ler o arquivo de fonte.") }
        }
    }

    fun resizeActiveMangaPage(newWidthPx: Int, newHeightPx: Int, anchor: CanvasAnchor9) {
        updateActiveMangaPage { page, _ ->
            MangaResizeEngine.resizePageCanvas(page, newWidthPx, newHeightPx, anchor).resizedPage
        }
    }

    // --- Compact Small UI Manga Layers, Folders, 26 Blend Modes, KVM (Normal/Mask/Blur) & HSL ---

    fun selectMangaLayer(index: Int) {
        updateActiveMangaPage(recordUndo = false) { page, _ ->
            page.copy(activeLayerIndex = index.coerceIn(0, (page.layers.size - 1).coerceAtLeast(0)))
        }
    }

    fun addMangaLayer(parentFolderId: String? = null) {
        val pageId = _uiState.value.activeMangaProject?.activePage?.id ?: return
        var created: Layer? = null
        updateActiveMangaPage { page, _ ->
            val newLayer = Layer(name = "Camada ${page.layers.size + 1}")
            created = newLayer
            val nextLayers = listOf(newLayer) + page.layers
            val nextExtras = if (parentFolderId != null || _uiState.value.mangaActiveMaskedPanelId != null) {
                page.layerExtras + (newLayer.id to MangaLayerExtras(
                    layerId = newLayer.id,
                    parentFolderId = parentFolderId,
                    ownerPanelId = _uiState.value.mangaActiveMaskedPanelId
                ))
            } else page.layerExtras
            page.copy(layers = nextLayers, activeLayerIndex = 0, layerExtras = nextExtras)
        }
        if (_uiState.value.connectionStatus == com.example.model.ConnectionStatus.CONNECTED) {
            created?.let { layer ->
                multiplayerEngine.sendKhqDelta(
                    CoopKhqDelta(
                        pageId = pageId,
                        peerId = _uiState.value.userAccount.id.ifBlank { "peer" },
                        opSeq = multiplayerEngine.coopStateCoordinator.nextLocalOpSeq(),
                        opType = CoopKhqOpType.LAYER_SYNC,
                        payloadJson = FileImportExportManager.layerToJson(layer).toString()
                    )
                )
            }
            _uiState.value.activeMangaProject?.activePage?.let { broadcastLayerExtrasKhqDelta(it) }
        }
    }

    fun createMangaLayerFolder() {
        val pageId = _uiState.value.activeMangaProject?.activePage?.id ?: return
        var createdFolder: Layer? = null
        updateActiveMangaPage { page, _ ->
            val folderCount = page.layers.count { page.extrasFor(it.id).isFolder }
            val folderLayer = Layer(name = "Pasta ${folderCount + 1}")
            createdFolder = folderLayer
            val nextExtras = page.layerExtras + (folderLayer.id to MangaLayerExtras(
                layerId = folderLayer.id,
                isFolder = true,
                isExpanded = true
            ))
            page.copy(
                layers = listOf(folderLayer) + page.layers,
                activeLayerIndex = 0,
                layerExtras = nextExtras
            )
        }
        if (_uiState.value.connectionStatus == com.example.model.ConnectionStatus.CONNECTED) {
            createdFolder?.let { folder ->
                multiplayerEngine.sendKhqDelta(
                    CoopKhqDelta(
                        pageId = pageId,
                        peerId = _uiState.value.userAccount.id.ifBlank { "peer" },
                        opSeq = multiplayerEngine.coopStateCoordinator.nextLocalOpSeq(),
                        opType = CoopKhqOpType.LAYER_SYNC,
                        payloadJson = FileImportExportManager.layerToJson(folder).toString()
                    )
                )
            }
            _uiState.value.activeMangaProject?.activePage?.let { broadcastLayerExtrasKhqDelta(it) }
        }
    }

    fun toggleMangaFolderExpanded(layerId: String) {
        updateActiveMangaPage(recordUndo = false) { page, _ ->
            val cur = page.extrasFor(layerId)
            page.copy(layerExtras = page.layerExtras + (layerId to cur.copy(isExpanded = !cur.isExpanded)))
        }
    }

    fun assignMangaLayerParentFolder(layerId: String, folderId: String?) {
        if (layerId == folderId) return
        updateActiveMangaPage { page, _ ->
            val cur = page.extrasFor(layerId)
            if (cur.isFolder) return@updateActiveMangaPage page
            page.copy(layerExtras = page.layerExtras + (layerId to cur.copy(parentFolderId = folderId)))
        }
        _uiState.value.activeMangaProject?.activePage?.let { broadcastLayerExtrasKhqDelta(it) }
    }

    fun setMangaLayerMangaBlend(layerId: String, mode: MangaBlendMode) {
        updateActiveMangaPage { page, _ ->
            val cur = page.extrasFor(layerId)
            val legacyBlend = when (mode) {
                MangaBlendMode.MULTIPLY -> LayerBlendEffect.MULTIPLY
                MangaBlendMode.SCREEN -> LayerBlendEffect.SCREEN
                MangaBlendMode.ADD, MangaBlendMode.ADD_GLOW -> LayerBlendEffect.ADD
                else -> LayerBlendEffect.NORMAL
            }
            val updatedLayers = page.layers.map { if (it.id == layerId) it.copy(blendEffect = legacyBlend) else it }
            page.copy(
                layers = updatedLayers,
                layerExtras = page.layerExtras + (layerId to cur.copy(blendMode = mode))
            )
        }
        _uiState.value.activeMangaProject?.activePage?.let { broadcastLayerExtrasKhqDelta(it) }
    }

    fun setMangaLayerKvm(layerId: String, kvm: MangaKvmMode, blurRadiusPx: Float? = null) {
        updateActiveMangaPage { page, _ ->
            val cur = page.extrasFor(layerId)
            val updated = cur.copy(
                kvmMode = kvm,
                blurRadiusPx = (blurRadiusPx ?: cur.blurRadiusPx).coerceIn(0f, 32f)
            )
            page.copy(layerExtras = page.layerExtras + (layerId to updated))
        }
        _uiState.value.activeMangaProject?.activePage?.let { broadcastLayerExtrasKhqDelta(it) }
    }

    fun setMangaLayerHsl(layerId: String, hueDeg: Float, satDelta: Float, lumDelta: Float) {
        updateActiveMangaPage(recordUndo = false) { page, _ ->
            val cur = page.extrasFor(layerId)
            val updated = cur.copy(
                hueDeg = hueDeg.coerceIn(-180f, 180f),
                satDelta = satDelta.coerceIn(-100f, 100f),
                lumDelta = lumDelta.coerceIn(-100f, 100f)
            )
            page.copy(layerExtras = page.layerExtras + (layerId to updated))
        }
        _uiState.value.activeMangaProject?.activePage?.let { broadcastLayerExtrasKhqDelta(it) }
    }

    fun renameMangaLayer(layerId: String, name: String) {
        val clean = name.trim().ifBlank { return }
        updateActiveMangaPage { page, _ ->
            page.copy(layers = page.layers.map { if (it.id == layerId) it.copy(name = clean) else it })
        }
    }

    private fun broadcastLayerExtrasKhqDelta(page: com.example.model.MangaPage) {
        if (_uiState.value.connectionStatus != com.example.model.ConnectionStatus.CONNECTED) return
        val arr = org.json.JSONArray()
        page.layerExtras.values.forEach { arr.put(it.toJson()) }
        multiplayerEngine.sendKhqDelta(
            CoopKhqDelta(
                pageId = page.id,
                peerId = _uiState.value.userAccount.id.ifBlank { "peer" },
                opSeq = multiplayerEngine.coopStateCoordinator.nextLocalOpSeq(),
                opType = CoopKhqOpType.LAYER_EXTRAS_SYNC,
                payloadJson = org.json.JSONObject().put("layerExtras", arr).toString()
            )
        )
    }

    fun toggleMangaLayerVisibility(index: Int) {
        updateActiveMangaPage(recordUndo = false) { page, _ ->
            val layers = page.layers.mapIndexed { i, l -> if (i == index) l.copy(isVisible = !l.isVisible) else l }
            page.copy(layers = layers)
        }
    }

    fun toggleMangaLayerLock(index: Int) {
        updateActiveMangaPage(recordUndo = false) { page, _ ->
            val layers = page.layers.mapIndexed { i, l -> if (i == index) l.copy(isLocked = !l.isLocked) else l }
            page.copy(layers = layers)
        }
    }

    fun setMangaLayerOpacity(index: Int, opacity: Float) {
        updateActiveMangaPage(recordUndo = false) { page, _ ->
            val layers = page.layers.mapIndexed { i, l -> if (i == index) l.copy(opacity = opacity.coerceIn(0f, 1f)) else l }
            page.copy(layers = layers)
        }
    }

    fun setMangaLayerBlend(index: Int, blend: LayerBlendEffect) {
        val layerId = _uiState.value.activeMangaProject?.activePage?.layers?.getOrNull(index)?.id ?: return
        setMangaLayerMangaBlend(layerId, MangaBlendMode.fromLayerBlendEffect(blend))
    }

    fun moveMangaLayer(fromIndex: Int, toIndex: Int) {
        updateActiveMangaPage { page, _ ->
            if (fromIndex !in page.layers.indices || toIndex !in page.layers.indices) return@updateActiveMangaPage page
            val list = page.layers.toMutableList()
            val moved = list.removeAt(fromIndex)
            list.add(toIndex, moved)
            page.copy(layers = list, activeLayerIndex = toIndex)
        }
    }

    fun deleteMangaLayer(index: Int) {
        updateActiveMangaPage { page, _ ->
            if (page.layers.size <= 1 || index !in page.layers.indices) return@updateActiveMangaPage page
            val list = page.layers.toMutableList()
            val removed = list.removeAt(index)
            val cleanedExtras = HashMap<String, MangaLayerExtras>(page.layerExtras.size)
            for ((k, v) in page.layerExtras) {
                if (k == removed.id) continue
                cleanedExtras[k] = if (v.parentFolderId == removed.id) v.copy(parentFolderId = null) else v
            }
            page.copy(
                layers = list,
                activeLayerIndex = page.activeLayerIndex.coerceIn(0, list.lastIndex),
                layerExtras = cleanedExtras
            )
        }
    }

    // --- Automatic Chunked Background LAN Font Sync ---

    private fun ensureLocalFontOrRequestLan(
        pageId: String,
        fontAssetPath: String,
        fontHashSha256: String
    ) {
        if (fontHashSha256.isBlank()) return
        if (_uiState.value.connectionStatus != com.example.model.ConnectionStatus.CONNECTED) return
        val proj = _uiState.value.activeMangaProject
        val alreadyHas = (proj?.embeddedFonts?.any { it.sha256 == fontHashSha256 } == true) ||
            _uiState.value.mangaAvailableLocalFonts.any { it.sha256 == fontHashSha256 } ||
            MangaBalloonEngine.extractFontBytes(appContext, fontAssetPath, fontHashSha256, proj?.embeddedFonts ?: emptyList()) != null
        if (alreadyHas) return
        if (!mangaRequestedFontHashes.add(fontHashSha256)) return

        val payload = org.json.JSONObject().apply {
            put("sha256", fontHashSha256)
            put("fontAssetPath", fontAssetPath)
        }.toString()
        multiplayerEngine.sendKhqDelta(
            CoopKhqDelta(
                pageId = pageId.ifBlank { "global_manga" },
                peerId = _uiState.value.userAccount.id.ifBlank { "peer" },
                opSeq = multiplayerEngine.coopStateCoordinator.nextLocalOpSeq(),
                opType = CoopKhqOpType.FONT_REQUEST,
                payloadJson = payload
            )
        )
    }

    private fun handleIncomingFontRequest(pageId: String, payloadJson: String) {
        val obj = runCatching { org.json.JSONObject(payloadJson) }.getOrNull() ?: return
        val sha = obj.optString("sha256", "")
        val path = obj.optString("fontAssetPath", "")
        if (sha.isBlank() && path.isBlank()) return
        val embedded = _uiState.value.activeMangaProject?.embeddedFonts ?: emptyList()
        val found = MangaBalloonEngine.extractFontBytes(appContext, path, sha, embedded) ?: return
        val (fileName, bytes) = found
        val resolvedSha = sha.ifBlank { MangaPreferencesStore.sha256Hex(bytes) }
        val peerId = _uiState.value.userAccount.id.ifBlank { "peer" }
        val safePageId = pageId.ifBlank { "global_manga" }

        viewModelScope.launch(Dispatchers.IO) {
            val chunkSize = 16 * 1024
            val totalChunks = ((bytes.size + chunkSize - 1) / chunkSize).coerceAtLeast(1)
            val metaPayload = org.json.JSONObject().apply {
                put("sha256", resolvedSha)
                put("fileName", fileName)
                put("totalChunks", totalChunks)
                put("totalBytes", bytes.size)
            }.toString()
            multiplayerEngine.sendKhqDelta(
                CoopKhqDelta(
                    pageId = safePageId,
                    peerId = peerId,
                    opSeq = multiplayerEngine.coopStateCoordinator.nextLocalOpSeq(),
                    opType = CoopKhqOpType.FONT_CHUNK_META,
                    payloadJson = metaPayload
                )
            )
            for (cIdx in 0 until totalChunks) {
                val start = cIdx * chunkSize
                val end = minOf(bytes.size, start + chunkSize)
                val slice = bytes.copyOfRange(start, end)
                val b64 = Base64.getEncoder().encodeToString(slice)
                val dataPayload = org.json.JSONObject().apply {
                    put("sha256", resolvedSha)
                    put("chunkIndex", cIdx)
                    put("dataBase64", b64)
                }.toString()
                multiplayerEngine.sendKhqDelta(
                    CoopKhqDelta(
                        pageId = safePageId,
                        peerId = peerId,
                        opSeq = multiplayerEngine.coopStateCoordinator.nextLocalOpSeq(),
                        opType = CoopKhqOpType.FONT_CHUNK_DATA,
                        payloadJson = dataPayload
                    )
                )
            }
        }
    }

    private fun handleIncomingFontChunkMeta(payloadJson: String) {
        val obj = runCatching { org.json.JSONObject(payloadJson) }.getOrNull() ?: return
        val sha = obj.optString("sha256", "").trim()
        val fileName = obj.optString("fileName", "synced_font.ttf")
        val totalChunks = obj.optInt("totalChunks", 0)
        if (sha.isBlank() || totalChunks <= 0) return
        mangaIncomingFontTransfers.putIfAbsent(
            sha,
            MangaFontTransferBuffer(sha256 = sha, fileName = fileName, totalChunks = totalChunks)
        )
    }

    private fun handleIncomingFontChunkData(payloadJson: String) {
        val obj = runCatching { org.json.JSONObject(payloadJson) }.getOrNull() ?: return
        val sha = obj.optString("sha256", "").trim()
        val chunkIndex = obj.optInt("chunkIndex", -1)
        val b64 = obj.optString("dataBase64", "")
        if (sha.isBlank() || chunkIndex < 0 || b64.isBlank()) return
        val buf = mangaIncomingFontTransfers[sha] ?: return
        val decoded = runCatching { Base64.getDecoder().decode(b64) }.getOrNull() ?: return
        buf.chunks[chunkIndex] = decoded
        if (buf.chunks.size >= buf.totalChunks) {
            val removed = mangaIncomingFontTransfers.remove(sha) ?: return
            val baos = ByteArrayOutputStream()
            for (i in 0 until removed.totalChunks) {
                val part = removed.chunks[i] ?: return
                baos.write(part)
            }
            val fullBytes = baos.toByteArray()
            if (MangaPreferencesStore.sha256Hex(fullBytes) != sha) {
                mangaRequestedFontHashes.remove(sha)
                return
            }
            val ctx = appContext
            val persisted = if (ctx != null) {
                MangaPreferencesStore.persistSyncedFont(ctx, removed.fileName, fullBytes)
            } else {
                MangaFontAsset(
                    name = removed.fileName.substringBeforeLast('.'),
                    entryName = "fonts/${removed.fileName}",
                    base64Bytes = Base64.getEncoder().encodeToString(fullBytes),
                    sha256 = sha
                )
            } ?: return
            MangaBalloonEngine.invalidateTypeface(sha)
            MangaBalloonEngine.invalidateTypeface(persisted.entryName)
            _uiState.update { state ->
                val proj = state.activeMangaProject
                val updatedProj = proj?.let { p ->
                    val filtered = p.embeddedFonts.filterNot { it.sha256 == sha }
                    p.copy(embeddedFonts = filtered + persisted, updatedAt = System.currentTimeMillis())
                }
                val updatedFonts = (state.mangaAvailableLocalFonts.filterNot { it.sha256 == sha }) + persisted
                state.copy(
                    activeMangaProject = updatedProj,
                    mangaAvailableLocalFonts = updatedFonts.sortedBy { it.name.lowercase() },
                    statusMessage = "Fonte LAN sincronizada: ${persisted.name}"
                )
            }
        }
    }

    internal fun applyIncomingKhqDelta(delta: CoopKhqDelta) {
        when (delta.opType) {
            CoopKhqOpType.FONT_REQUEST -> {
                handleIncomingFontRequest(delta.pageId, delta.payloadJson)
                return
            }
            CoopKhqOpType.FONT_CHUNK_META -> {
                handleIncomingFontChunkMeta(delta.payloadJson)
                return
            }
            CoopKhqOpType.FONT_CHUNK_DATA -> {
                handleIncomingFontChunkData(delta.payloadJson)
                return
            }
            else -> Unit
        }

        val fontsToRequest = ArrayList<Pair<String, String>>()
        _uiState.update { state ->
            val proj = state.activeMangaProject ?: return@update state
            val pageIdx = proj.pages.indexOfFirst { it.id == delta.pageId }
            if (pageIdx < 0) return@update state
            val targetPage = proj.pages[pageIdx]
            val updatedPage = when (delta.opType) {
                CoopKhqOpType.STROKE_END -> {
                    val obj = runCatching { org.json.JSONObject(delta.payloadJson) }.getOrNull() ?: return@update state
                    val lIdx = obj.optInt("layerIndex", 0).coerceIn(0, (targetPage.layers.size - 1).coerceAtLeast(0))
                    val strokeObj = obj.optJSONObject("stroke") ?: return@update state
                    val st = multiplayerEngine.parseStrokeFromJson(strokeObj)
                    val layers = targetPage.layers.toMutableList()
                    val layer = layers[lIdx]
                    if (layer.strokes.any { it.id == st.id }) targetPage else {
                        layers[lIdx] = layer.copy(strokes = layer.strokes + st)
                        targetPage.copy(layers = layers)
                    }
                }
                CoopKhqOpType.PANEL_SYNC -> {
                    val obj = runCatching { org.json.JSONObject(delta.payloadJson) }.getOrNull() ?: return@update state
                    val arr = obj.optJSONArray("panels") ?: return@update state
                    val panels = (0 until arr.length()).mapNotNull { i ->
                        arr.optJSONObject(i)?.let { VectorPanelFrame.fromJson(it) }
                    }
                    targetPage.copy(panels = panels)
                }
                CoopKhqOpType.BALLOON_SYNC -> {
                    val obj = runCatching { org.json.JSONObject(delta.payloadJson) }.getOrNull() ?: return@update state
                    if (obj.optString("action") == "delete") {
                        val delId = obj.optString("id", "")
                        targetPage.copy(balloons = targetPage.balloons.filterNot { it.id == delId })
                    } else {
                        val b = SpeechBalloon.fromJson(obj)
                        if (b.fontHashSha256.isNotBlank()) fontsToRequest.add(b.fontAssetPath to b.fontHashSha256)
                        val exists = targetPage.balloons.any { it.id == b.id }
                        targetPage.copy(
                            balloons = if (exists) targetPage.balloons.map { if (it.id == b.id) b else it }
                            else targetPage.balloons + b
                        )
                    }
                }
                CoopKhqOpType.TEXT_SYNC -> {
                    val obj = runCatching { org.json.JSONObject(delta.payloadJson) }.getOrNull() ?: return@update state
                    if (obj.optString("action") == "delete") {
                        val delId = obj.optString("id", "")
                        targetPage.copy(looseTexts = targetPage.looseTexts.filterNot { it.id == delId })
                    } else {
                        val lt = MangaLooseText.fromJson(obj)
                        if (lt.fontHashSha256.isNotBlank()) fontsToRequest.add(lt.fontAssetPath to lt.fontHashSha256)
                        val exists = targetPage.looseTexts.any { it.id == lt.id }
                        targetPage.copy(
                            looseTexts = if (exists) targetPage.looseTexts.map { if (it.id == lt.id) lt else it }
                            else targetPage.looseTexts + lt
                        )
                    }
                }
                CoopKhqOpType.LAYER_SYNC -> {
                    val obj = runCatching { org.json.JSONObject(delta.payloadJson) }.getOrNull() ?: return@update state
                    val layer = FileImportExportManager.jsonToLayer(obj, 0, "Camada")
                    if (targetPage.layers.any { it.id == layer.id }) targetPage else {
                        targetPage.copy(layers = listOf(layer) + targetPage.layers)
                    }
                }
                CoopKhqOpType.LAYER_EXTRAS_SYNC -> {
                    val obj = runCatching { org.json.JSONObject(delta.payloadJson) }.getOrNull() ?: return@update state
                    val arr = obj.optJSONArray("layerExtras") ?: return@update state
                    val map = LinkedHashMap<String, MangaLayerExtras>()
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { jo ->
                            val ex = MangaLayerExtras.fromJson(jo)
                            if (ex.layerId.isNotBlank()) map[ex.layerId] = ex
                        }
                    }
                    targetPage.copy(layerExtras = map)
                }
                CoopKhqOpType.PAGE_SNAPSHOT -> {
                    val snap = KhqStorageEngine.jsonToPage(delta.payloadJson, pageIdx)
                    snap.balloons.forEach { if (it.fontHashSha256.isNotBlank()) fontsToRequest.add(it.fontAssetPath to it.fontHashSha256) }
                    snap.looseTexts.forEach { if (it.fontHashSha256.isNotBlank()) fontsToRequest.add(it.fontAssetPath to it.fontHashSha256) }
                    snap
                }
                CoopKhqOpType.FONT_REQUEST, CoopKhqOpType.FONT_CHUNK_META, CoopKhqOpType.FONT_CHUNK_DATA -> targetPage
            }
            val nextPages = proj.pages.toMutableList()
            nextPages[pageIdx] = updatedPage
            state.copy(activeMangaProject = proj.copy(pages = nextPages, updatedAt = System.currentTimeMillis()))
        }

        for ((path, hash) in fontsToRequest) {
            ensureLocalFontOrRequestLan(delta.pageId, path, hash)
        }
    }

    // --- Animation 2D Speech Balloons, Loose SFX Texts & Embedded Fonts ---

    fun selectAnimationBalloon(id: String?) {
        _uiState.update { it.copy(animSelectedBalloonId = id, animSelectedLooseTextId = if (id != null) null else it.animSelectedLooseTextId) }
    }

    fun selectAnimationLooseText(id: String?) {
        _uiState.update { it.copy(animSelectedLooseTextId = id, animSelectedBalloonId = if (id != null) null else it.animSelectedBalloonId) }
    }

    fun addAnimationBalloon(balloon: SpeechBalloon) {
        val state = _uiState.value
        val fIdx = state.currentFrameIndex
        val frame = state.project.frames.getOrNull(fIdx) ?: return
        pushUndoOp(CanvasOp.FrameSnapshot(frame.id, frame))
        _uiState.update { s ->
            val frames = s.project.frames.toMutableList()
            val cur = frames.getOrNull(fIdx) ?: return@update s
            frames[fIdx] = cur.copy(balloons = cur.balloons + balloon)
            s.copy(
                project = s.project.copy(frames = frames, updatedAt = System.currentTimeMillis()),
                animSelectedBalloonId = balloon.id,
                animSelectedLooseTextId = null,
                canUndo = true
            )
        }
        syncCurrentFrameIfCoop()
    }

    fun updateAnimationBalloon(balloon: SpeechBalloon, recordUndo: Boolean = true) {
        val state = _uiState.value
        val fIdx = state.currentFrameIndex
        val frame = state.project.frames.getOrNull(fIdx) ?: return
        if (recordUndo) pushUndoOp(CanvasOp.FrameSnapshot(frame.id, frame))
        _uiState.update { s ->
            val frames = s.project.frames.toMutableList()
            val cur = frames.getOrNull(fIdx) ?: return@update s
            frames[fIdx] = cur.copy(balloons = cur.balloons.map { if (it.id == balloon.id) balloon else it })
            s.copy(
                project = s.project.copy(frames = frames, updatedAt = System.currentTimeMillis())
            )
        }
        updateUndoRedoAvailability()
        syncCurrentFrameIfCoop()
    }

    fun deleteAnimationBalloon(balloonId: String) {
        val state = _uiState.value
        val fIdx = state.currentFrameIndex
        val frame = state.project.frames.getOrNull(fIdx) ?: return
        val target = frame.balloons.firstOrNull { it.id == balloonId } ?: return
        if (target.isLocked) return
        pushUndoOp(CanvasOp.FrameSnapshot(frame.id, frame))
        _uiState.update { s ->
            val frames = s.project.frames.toMutableList()
            val cur = frames.getOrNull(fIdx) ?: return@update s
            frames[fIdx] = cur.copy(balloons = cur.balloons.filterNot { it.id == balloonId })
            s.copy(
                project = s.project.copy(frames = frames, updatedAt = System.currentTimeMillis()),
                animSelectedBalloonId = if (s.animSelectedBalloonId == balloonId) null else s.animSelectedBalloonId,
                canUndo = true
            )
        }
        syncCurrentFrameIfCoop()
    }

    fun addAnimationLooseText(item: MangaLooseText) {
        val state = _uiState.value
        val fIdx = state.currentFrameIndex
        val frame = state.project.frames.getOrNull(fIdx) ?: return
        pushUndoOp(CanvasOp.FrameSnapshot(frame.id, frame))
        _uiState.update { s ->
            val frames = s.project.frames.toMutableList()
            val cur = frames.getOrNull(fIdx) ?: return@update s
            frames[fIdx] = cur.copy(looseTexts = cur.looseTexts + item)
            s.copy(
                project = s.project.copy(frames = frames, updatedAt = System.currentTimeMillis()),
                animSelectedLooseTextId = item.id,
                animSelectedBalloonId = null,
                canUndo = true
            )
        }
        syncCurrentFrameIfCoop()
    }

    fun createAnimationFreeLooseTextQuick(worldX: Float, worldY: Float, defaultText: String = "Texto"): MangaLooseText {
        val colorNow = _uiState.value.currentColor
        val item = MangaLooseText(
            text = defaultText,
            x = worldX,
            y = worldY,
            width = 320f,
            height = 110f,
            fontSizeSp = 40f,
            textColor = if (colorNow == 0xFFFFFFFFL) 0xFF101218L else colorNow,
            outlineWidth = 2.5f,
            outlineColor = 0xFFFFFFFFL
        )
        addAnimationLooseText(item)
        return item
    }

    fun updateAnimationLooseText(item: MangaLooseText, recordUndo: Boolean = true) {
        val state = _uiState.value
        val fIdx = state.currentFrameIndex
        val frame = state.project.frames.getOrNull(fIdx) ?: return
        if (recordUndo) pushUndoOp(CanvasOp.FrameSnapshot(frame.id, frame))
        _uiState.update { s ->
            val frames = s.project.frames.toMutableList()
            val cur = frames.getOrNull(fIdx) ?: return@update s
            frames[fIdx] = cur.copy(looseTexts = cur.looseTexts.map { if (it.id == item.id) item else it })
            s.copy(
                project = s.project.copy(frames = frames, updatedAt = System.currentTimeMillis())
            )
        }
        updateUndoRedoAvailability()
        syncCurrentFrameIfCoop()
    }

    fun deleteAnimationLooseText(id: String) {
        val state = _uiState.value
        val fIdx = state.currentFrameIndex
        val frame = state.project.frames.getOrNull(fIdx) ?: return
        val target = frame.looseTexts.firstOrNull { it.id == id } ?: return
        if (target.isLocked) return
        pushUndoOp(CanvasOp.FrameSnapshot(frame.id, frame))
        _uiState.update { s ->
            val frames = s.project.frames.toMutableList()
            val cur = frames.getOrNull(fIdx) ?: return@update s
            frames[fIdx] = cur.copy(looseTexts = cur.looseTexts.filterNot { it.id == id })
            s.copy(
                project = s.project.copy(frames = frames, updatedAt = System.currentTimeMillis()),
                animSelectedLooseTextId = if (s.animSelectedLooseTextId == id) null else s.animSelectedLooseTextId,
                canUndo = true
            )
        }
        syncCurrentFrameIfCoop()
    }

    fun importAnimationFont(context: Context, uri: Uri) {
        val font = MangaBalloonEngine.importFontFromUri(context, uri) ?: return
        _uiState.update { s ->
            val withoutDup = s.project.embeddedFonts.filterNot { it.sha256.isNotBlank() && it.sha256 == font.sha256 }
            val nextFonts = withoutDup + font
            val discovered = MangaPreferencesStore.discoverLocalFonts(context, nextFonts)
            s.copy(
                project = s.project.copy(embeddedFonts = nextFonts, updatedAt = System.currentTimeMillis()),
                mangaAvailableLocalFonts = discovered
            )
        }
    }

    private fun syncCurrentFrameIfCoop() {
        val st = _uiState.value
        if (st.connectionStatus == com.example.model.ConnectionStatus.CONNECTED) {
            multiplayerEngine.updateHostedProjectSnapshot(canonicalProject(st))
        }
    }

    // --- 2D Rigging, Bendy-Bone ("Ossos Manipuláveis"), Weight Painting Heatmap & Symbol Swapping ---

    fun selectRig(rigId: String?) {
        _uiState.update { it.copy(selectedRigId = rigId) }
    }

    fun selectBone(boneId: String?) {
        _uiState.update { it.copy(selectedBoneId = boneId) }
    }

    fun setWeightPaintMode(enabled: Boolean) {
        _uiState.update { it.copy(isWeightPaintMode = enabled) }
    }

    fun setWeightPaintBrush(value: Float, radius: Float) {
        _uiState.update {
            it.copy(
                weightPaintBrushValue = value.coerceIn(0f, 1f),
                weightPaintBrushRadius = radius.coerceIn(16f, 220f)
            )
        }
    }

    fun createAutoMeshForTarget(
        ownerLayerId: String? = null,
        ownerSymbolInstanceId: String? = null,
        cols: Int = 6,
        rows: Int = 6
    ): String {
        val state = _uiState.value
        val proj = state.project
        val frame = proj.frames.getOrNull(state.currentFrameIndex)
        val layer = if (ownerLayerId != null) {
            frame?.layers?.firstOrNull { it.id == ownerLayerId }
                ?: frame?.localLayers?.firstOrNull { it.id == ownerLayerId }
        } else if (ownerSymbolInstanceId == null) {
            frame?.layers?.getOrNull(state.activeLayerIndex)
        } else null

        var minX = proj.resolution.width * 0.15f
        var minY = proj.resolution.height * 0.15f
        var maxX = proj.resolution.width * 0.85f
        var maxY = proj.resolution.height * 0.85f

        if (layer != null && layer.strokes.isNotEmpty()) {
            var sMinX = Float.MAX_VALUE; var sMinY = Float.MAX_VALUE
            var sMaxX = -Float.MAX_VALUE; var sMaxY = -Float.MAX_VALUE
            for (st in layer.strokes) {
                for (pt in st.points) {
                    if (pt.x < sMinX) sMinX = pt.x
                    if (pt.y < sMinY) sMinY = pt.y
                    if (pt.x > sMaxX) sMaxX = pt.x
                    if (pt.y > sMaxY) sMaxY = pt.y
                }
            }
            if (sMaxX > sMinX && sMaxY > sMinY) {
                minX = sMinX - 24f; minY = sMinY - 24f
                maxX = sMaxX + 24f; maxY = sMaxY + 24f
            }
        } else if (ownerSymbolInstanceId != null) {
            proj.symbolInstances.firstOrNull { it.id == ownerSymbolInstanceId }?.let { inst ->
                val projBounds = KodanimaGraphicsEngine.computeSymbolInstanceWorldBounds(proj, inst, state.currentTimelineTick.toFloat()).bounds
                if (projBounds.width() > 8f && projBounds.height() > 8f) {
                    minX = projBounds.left - 16f; minY = projBounds.top - 16f
                    maxX = projBounds.right + 16f; maxY = projBounds.bottom + 16f
                }
            }
        }

        val resolvedLayerId = if (ownerSymbolInstanceId == null) (ownerLayerId ?: layer?.id) else null
        val mesh = RigSkinningEngine.buildTriangulatedGridMesh(
            minX = minX,
            minY = minY,
            maxX = maxX,
            maxY = maxY,
            cols = cols,
            rows = rows,
            ownerLayerId = resolvedLayerId,
            ownerSymbolInstanceId = ownerSymbolInstanceId
        )

        val cx = (minX + maxX) * 0.5f
        val rootBone = RigBone(
            name = "Osso Raiz",
            headX = cx,
            headY = minY + (maxY - minY) * 0.2f,
            tailX = cx,
            tailY = minY + (maxY - minY) * 0.8f,
            attachedLayerId = resolvedLayerId,
            attachedSymbolInstanceId = ownerSymbolInstanceId
        )

        val newRig = RigSetup(
            name = "Rig ${proj.rigSetups.size + 1}",
            bones = listOf(rootBone),
            meshes = listOf(mesh)
        )
        _uiState.update { s ->
            s.copy(
                project = s.project.copy(rigSetups = s.project.rigSetups + newRig, updatedAt = System.currentTimeMillis()),
                selectedRigId = newRig.id,
                selectedBoneId = rootBone.id,
                selectedTool = ToolType.RIG_BONES
            )
        }
        return newRig.id
    }

    fun addRigBone(
        rigId: String,
        name: String,
        headX: Float,
        headY: Float,
        tailX: Float,
        tailY: Float,
        parentBoneId: String? = null,
        attachedLayerId: String? = null,
        attachedSymbolInstanceId: String? = null
    ) {
        val newBone = RigBone(
            name = name,
            parentBoneId = parentBoneId,
            headX = headX,
            headY = headY,
            tailX = tailX,
            tailY = tailY,
            attachedLayerId = attachedLayerId,
            attachedSymbolInstanceId = attachedSymbolInstanceId
        )
        updateRigById(rigId) { rig ->
            rig.copy(bones = rig.bones + newBone)
        }
        _uiState.update { it.copy(selectedBoneId = newBone.id) }
    }

    fun setBoneParent(rigId: String, boneId: String, parentBoneId: String?) {
        if (boneId == parentBoneId) return
        updateRigById(rigId) { rig ->
            rig.copy(bones = rig.bones.map { if (it.id == boneId) it.copy(parentBoneId = parentBoneId) else it })
        }
    }

    fun addRigPin(rigId: String, meshId: String, x: Float, y: Float) {
        val pin = RigPin(x = x, y = y, targetX = x, targetY = y)
        updateRigById(rigId) { rig ->
            rig.copy(meshes = rig.meshes.map { m -> if (m.id == meshId) m.copy(pins = m.pins + pin) else m })
        }
    }

    fun moveRigPin(rigId: String, meshId: String, pinId: String, targetX: Float, targetY: Float) {
        updateRigById(rigId) { rig ->
            rig.copy(meshes = rig.meshes.map { m ->
                if (m.id == meshId) {
                    m.copy(pins = m.pins.map { p -> if (p.id == pinId) p.copy(targetX = targetX, targetY = targetY) else p })
                } else m
            })
        }
    }

    fun setBoneCurvature(rigId: String, boneId: String, curvature: Float, tick: Int = _uiState.value.currentTimelineTick) {
        updateRigById(rigId) { rig ->
            val updatedBones = rig.bones.map { if (it.id == boneId) it.copy(curvature = curvature) else it }
            val existingTrack = rig.tracks.firstOrNull { it.boneId == boneId }
            val baseKfs = existingTrack?.keyframes.orEmpty().toMutableList()
            val idx = baseKfs.indexOfFirst { it.tick == tick }
            if (idx >= 0) {
                baseKfs[idx] = baseKfs[idx].copy(curvature = curvature)
            } else {
                baseKfs.add(BoneKeyframe(tick = tick, curvature = curvature))
            }
            val nextTrack = BoneTrack(boneId = boneId, keyframes = baseKfs.sortedBy { it.tick })
            val nextTracks = rig.tracks.filterNot { it.boneId == boneId } + nextTrack
            rig.copy(bones = updatedBones, tracks = nextTracks)
        }
    }

    fun moveOrPoseBoneAtTick(
        rigId: String,
        boneId: String,
        tick: Int,
        offsetX: Float,
        offsetY: Float,
        rotationDeg: Float,
        curvature: Float,
        curveType: BoneInterpolationCurve = BoneInterpolationCurve.EASE_IN_OUT
    ) {
        updateRigById(rigId) { rig ->
            val existingTrack = rig.tracks.firstOrNull { it.boneId == boneId }
            val kfs = existingTrack?.keyframes.orEmpty().toMutableList()
            val idx = kfs.indexOfFirst { it.tick == tick }
            val prevOverride = if (idx >= 0) kfs[idx].attachedSymbolIdOverride else null
            val updatedKf = BoneKeyframe(
                tick = tick.coerceAtLeast(0),
                offsetX = offsetX,
                offsetY = offsetY,
                rotationDeg = rotationDeg,
                curvature = curvature,
                attachedSymbolIdOverride = prevOverride,
                curveType = curveType
            )
            if (idx >= 0) kfs[idx] = updatedKf else kfs.add(updatedKf)
            val nextTrack = BoneTrack(boneId = boneId, keyframes = kfs.sortedBy { it.tick })
            rig.copy(tracks = rig.tracks.filterNot { it.boneId == boneId } + nextTrack)
        }
    }

    /**
     * Swaps the rendered CS3 Symbol Definition at [tick] for [boneId] while preserving exact bone transforms,
     * curvature, and hierarchical pose (no skeleton re-rigging needed).
     */
    fun swapBoneSymbolAtFrame(rigId: String, boneId: String, tick: Int, newSymbolId: String?) {
        updateRigById(rigId) { rig ->
            val existingTrack = rig.tracks.firstOrNull { it.boneId == boneId }
            val kfs = existingTrack?.keyframes.orEmpty().toMutableList()
            val idx = kfs.indexOfFirst { it.tick == tick }
            if (idx >= 0) {
                kfs[idx] = kfs[idx].copy(attachedSymbolIdOverride = newSymbolId)
            } else {
                val eval = RigSkinningEngine.evaluateRigPoseAtTick(rig, tick.toFloat()).firstOrNull { it.bone.id == boneId }
                kfs.add(
                    BoneKeyframe(
                        tick = tick.coerceAtLeast(0),
                        curvature = eval?.curvature ?: 0f,
                        attachedSymbolIdOverride = newSymbolId
                    )
                )
            }
            val nextTrack = BoneTrack(boneId = boneId, keyframes = kfs.sortedBy { it.tick })
            rig.copy(tracks = rig.tracks.filterNot { it.boneId == boneId } + nextTrack)
        }
    }

    fun paintBoneVertexWeight(
        rigId: String,
        meshId: String,
        boneId: String,
        worldX: Float,
        worldY: Float,
        brushRadius: Float,
        paintValue: Float
    ) {
        updateRigById(rigId) { rig ->
            rig.copy(meshes = rig.meshes.map { mesh ->
                if (mesh.id != meshId) mesh else {
                    val nextWeights = mesh.weightsByVertexId.toMutableMap()
                    val radius = brushRadius.coerceAtLeast(12f)
                    for (v in mesh.vertices) {
                        val d = hypot(v.x - worldX, v.y - worldY)
                        if (d <= radius) {
                            val falloff = 1f - (d / radius)
                            val curMap = (nextWeights[v.id] ?: emptyMap()).toMutableMap()
                            val prev = curMap[boneId] ?: 0f
                            val updated = (prev + (paintValue.coerceIn(0f, 1f) - prev) * falloff).coerceIn(0f, 1f)
                            curMap[boneId] = updated
                            nextWeights[v.id] = curMap
                        }
                    }
                    mesh.copy(weightsByVertexId = nextWeights)
                }
            })
        }
    }

    fun resetBoneWeightsToAuto(rigId: String, meshId: String) {
        updateRigById(rigId) { rig ->
            rig.copy(meshes = rig.meshes.map { mesh ->
                if (mesh.id == meshId) mesh.copy(weightsByVertexId = emptyMap()) else mesh
            })
        }
    }

    private fun updateRigById(rigId: String, transform: (RigSetup) -> RigSetup) {
        _uiState.update { state ->
            val updated = state.project.rigSetups.map { if (it.id == rigId) transform(it) else it }
            state.copy(
                project = state.project.copy(rigSetups = updated, updatedAt = System.currentTimeMillis())
            )
        }
    }
}
