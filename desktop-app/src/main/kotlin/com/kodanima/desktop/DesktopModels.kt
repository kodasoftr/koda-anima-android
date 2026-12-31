package com.kodanima.desktop

import androidx.compose.ui.graphics.Color
import com.kodanima.shared.animation.SharedBone2D
import com.kodanima.shared.animation.SharedBrushStudioParams
import com.kodanima.shared.animation.SharedCamera2DKeyframe
import com.kodanima.shared.animation.SharedLipSyncCue
import com.kodanima.shared.animation.SharedPaperTextureKind
import com.kodanima.shared.animation.SharedSymbolDef
import com.kodanima.shared.canvas.SharedAppLanguage
import com.kodanima.shared.canvas.SharedBrushPreset
import com.kodanima.shared.canvas.SharedLayerBlendMode
import com.kodanima.shared.canvas.SharedThemeCatalog
import com.kodanima.shared.manga.SharedMangaBalloonStyle
import com.kodanima.shared.manga.SharedMangaFontKind
import com.kodanima.shared.manga.SharedMangaTonePattern
import com.kodanima.shared.studio3d.Shared3DPrimitiveKind
import com.kodanima.shared.studio3d.SharedMaterialNodeGraph
import java.util.UUID

enum class AppScreen {
    HOME,
    EDITOR,
    MANGA_EDITOR,
    STUDIO_3D,
    SETTINGS,
    NETWORK_STUDIO
}

enum class WorkspaceMode(val id: String, val labelPt: String, val subtitlePt: String) {
    KODANIMA_MOD("KODANIMA_MOD", "Kodanima Mod", "Minimalista fiel ao mobile (barras flutuantes)"),
    CLIP_MODE("CLIP_MODE", "Clip Mode EX", "Estilo Clip Studio Paint EX (Sub Tool, Navigator, Cels)"),
    CLIP_NEO("CLIP_NEO", "Clip Neo", "Clip Studio limpo e compacto");

    companion object {
        fun fromId(raw: String?): WorkspaceMode {
            val key = raw?.trim()?.uppercase()
            return entries.firstOrNull { it.name == key || it.id == key } ?: KODANIMA_MOD
        }
    }
}

enum class TimelineLayoutMode(val id: Int, val labelPt: String, val descPt: String) {
    HERITAGE_JUNIOR(0, "Heritage Junior", "Compacta e minimalista com bolinhas de keyframe"),
    HERITAGE_PROFISSIONAL(1, "Heritage Profissional", "Ponta a ponta com camadas, Música e Vídeo/Ref")
}

enum class ToolType(val labelPt: String, val shortcut: String) {
    PEN("Caneta / Lápis", "P"),
    BEZIER_PEN("Caneta Bézier", "C"),
    ERASER("Borracha", "E"),
    BUCKET("Balde de Tinta", "G"),
    MAGIC_WAND("Varinha Mágica", "W"),
    SELECTION_ARROW("Seleção / Mover", "V"),
    LASSO("Laço", "L"),
    EYEDROPPER("Conta-Gotas", "I"),
    TEXT("Texto", "T"),
    RIG_BONES("Ossos / Rig", "K"),
    LINE("Linha", "U"),
    RECTANGLE("Retângulo", "R"),
    CIRCLE("Círculo", "O")
}

enum class KodanimaThemePreset(
    val id: Int,
    val namePt: String,
    val bgHex: Long,
    val panelHex: Long,
    val accentHex: Long,
    val textHex: Long,
    val secondaryHex: Long,
    val isLight: Boolean = false
) {
    ROXO_BLACK(0, SharedThemeCatalog.PRESETS[0].namePt, SharedThemeCatalog.PRESETS[0].bgArgb, SharedThemeCatalog.PRESETS[0].panelArgb, SharedThemeCatalog.PRESETS[0].accentArgb, SharedThemeCatalog.PRESETS[0].textArgb, SharedThemeCatalog.PRESETS[0].secondaryAccentArgb, SharedThemeCatalog.PRESETS[0].isLight),
    PINK_VINHO(1, SharedThemeCatalog.PRESETS[1].namePt, SharedThemeCatalog.PRESETS[1].bgArgb, SharedThemeCatalog.PRESETS[1].panelArgb, SharedThemeCatalog.PRESETS[1].accentArgb, SharedThemeCatalog.PRESETS[1].textArgb, SharedThemeCatalog.PRESETS[1].secondaryAccentArgb, SharedThemeCatalog.PRESETS[1].isLight),
    BRANCO_CINZA(2, SharedThemeCatalog.PRESETS[2].namePt, SharedThemeCatalog.PRESETS[2].bgArgb, SharedThemeCatalog.PRESETS[2].panelArgb, SharedThemeCatalog.PRESETS[2].accentArgb, SharedThemeCatalog.PRESETS[2].textArgb, SharedThemeCatalog.PRESETS[2].secondaryAccentArgb, SharedThemeCatalog.PRESETS[2].isLight),
    LARANJA_AMADEIRADO(3, SharedThemeCatalog.PRESETS[3].namePt, SharedThemeCatalog.PRESETS[3].bgArgb, SharedThemeCatalog.PRESETS[3].panelArgb, SharedThemeCatalog.PRESETS[3].accentArgb, SharedThemeCatalog.PRESETS[3].textArgb, SharedThemeCatalog.PRESETS[3].secondaryAccentArgb, SharedThemeCatalog.PRESETS[3].isLight),
    CIANO_CYBER(4, SharedThemeCatalog.PRESETS[4].namePt, SharedThemeCatalog.PRESETS[4].bgArgb, SharedThemeCatalog.PRESETS[4].panelArgb, SharedThemeCatalog.PRESETS[4].accentArgb, SharedThemeCatalog.PRESETS[4].textArgb, SharedThemeCatalog.PRESETS[4].secondaryAccentArgb, SharedThemeCatalog.PRESETS[4].isLight),
    ESMERALDA_STUDIO(5, SharedThemeCatalog.PRESETS[5].namePt, SharedThemeCatalog.PRESETS[5].bgArgb, SharedThemeCatalog.PRESETS[5].panelArgb, SharedThemeCatalog.PRESETS[5].accentArgb, SharedThemeCatalog.PRESETS[5].textArgb, SharedThemeCatalog.PRESETS[5].secondaryAccentArgb, SharedThemeCatalog.PRESETS[5].isLight),
    AZUL_MEIA_NOITE(6, SharedThemeCatalog.PRESETS[6].namePt, SharedThemeCatalog.PRESETS[6].bgArgb, SharedThemeCatalog.PRESETS[6].panelArgb, SharedThemeCatalog.PRESETS[6].accentArgb, SharedThemeCatalog.PRESETS[6].textArgb, SharedThemeCatalog.PRESETS[6].secondaryAccentArgb, SharedThemeCatalog.PRESETS[6].isLight),
    PAPEL_AQUARELA(7, SharedThemeCatalog.PRESETS[7].namePt, SharedThemeCatalog.PRESETS[7].bgArgb, SharedThemeCatalog.PRESETS[7].panelArgb, SharedThemeCatalog.PRESETS[7].accentArgb, SharedThemeCatalog.PRESETS[7].textArgb, SharedThemeCatalog.PRESETS[7].secondaryAccentArgb, SharedThemeCatalog.PRESETS[7].isLight),
    CARMIM_SAKURA(8, SharedThemeCatalog.PRESETS[8].namePt, SharedThemeCatalog.PRESETS[8].bgArgb, SharedThemeCatalog.PRESETS[8].panelArgb, SharedThemeCatalog.PRESETS[8].accentArgb, SharedThemeCatalog.PRESETS[8].textArgb, SharedThemeCatalog.PRESETS[8].secondaryAccentArgb, SharedThemeCatalog.PRESETS[8].isLight),
    GRAFITE_PRO(9, SharedThemeCatalog.PRESETS[9].namePt, SharedThemeCatalog.PRESETS[9].bgArgb, SharedThemeCatalog.PRESETS[9].panelArgb, SharedThemeCatalog.PRESETS[9].accentArgb, SharedThemeCatalog.PRESETS[9].textArgb, SharedThemeCatalog.PRESETS[9].secondaryAccentArgb, SharedThemeCatalog.PRESETS[9].isLight),
    PRETO_OLED(10, SharedThemeCatalog.PRESETS[10].namePt, SharedThemeCatalog.PRESETS[10].bgArgb, SharedThemeCatalog.PRESETS[10].panelArgb, SharedThemeCatalog.PRESETS[10].accentArgb, SharedThemeCatalog.PRESETS[10].textArgb, SharedThemeCatalog.PRESETS[10].secondaryAccentArgb, SharedThemeCatalog.PRESETS[10].isLight),
    CINZA_CLARO_PC(11, SharedThemeCatalog.PRESETS[11].namePt, SharedThemeCatalog.PRESETS[11].bgArgb, SharedThemeCatalog.PRESETS[11].panelArgb, SharedThemeCatalog.PRESETS[11].accentArgb, SharedThemeCatalog.PRESETS[11].textArgb, SharedThemeCatalog.PRESETS[11].secondaryAccentArgb, SharedThemeCatalog.PRESETS[11].isLight);

    companion object {
        fun fromId(id: Int): KodanimaThemePreset = entries.firstOrNull { it.id == id } ?: ROXO_BLACK
    }
}

data class ResolvedPalette(
    val bg: Color,
    val panel: Color,
    val panelAlt: Color,
    val border: Color,
    val accent: Color,
    val accentFg: Color,
    val secondary: Color,
    val text: Color,
    val textDim: Color,
    val danger: Color,
    val isLight: Boolean
)

fun resolvePalette(themeId: Int, customBg: Long? = null, customPanel: Long? = null, customAccent: Long? = null): ResolvedPalette {
    val t = SharedThemeCatalog.resolveTokens(themeId, customBg, customPanel, customAccent)
    return ResolvedPalette(
        bg = Color(t.bgArgb),
        panel = Color(t.panelArgb),
        panelAlt = Color(t.panelAltArgb),
        border = Color(t.borderArgb),
        accent = Color(t.accentArgb),
        accentFg = Color(t.accentFgArgb),
        secondary = Color(t.secondaryArgb),
        text = Color(t.textArgb),
        textDim = Color(t.textDimArgb),
        danger = Color(t.dangerArgb),
        isLight = t.isLight
    )
}

fun availableLayerBlendModes(): List<SharedLayerBlendMode> = SharedLayerBlendMode.entries

data class StrokePoint(
    var x: Float = 0f,
    var y: Float = 0f,
    var pressure: Float = 1f
)

data class DrawingStroke(
    val id: String = UUID.randomUUID().toString(),
    val authorId: String = "local",
    val tool: String = ToolType.PEN.name,
    var colorArgb: Int = 0xFF111111.toInt(),
    var brushSize: Float = 7f,
    var opacity: Float = 1f,
    var text: String? = null,
    val points: MutableList<StrokePoint> = mutableListOf()
) {
    fun deepCopy(): DrawingStroke = DrawingStroke(
        id = id,
        authorId = authorId,
        tool = tool,
        colorArgb = colorArgb,
        brushSize = brushSize,
        opacity = opacity,
        text = text,
        points = points.map { it.copy() }.toMutableList()
    )
}

data class Layer(
    val id: String = UUID.randomUUID().toString(),
    var name: String = "Camada 1",
    var visible: Boolean = true,
    var locked: Boolean = false,
    var isFolder: Boolean = false,
    var opacity: Float = 1f,
    var blendMode: String = "Normal",
    val strokes: MutableList<DrawingStroke> = mutableListOf()
) {
    fun deepCopy(): Layer = Layer(
        id = id,
        name = name,
        visible = visible,
        locked = locked,
        isFolder = isFolder,
        opacity = opacity,
        blendMode = blendMode,
        strokes = strokes.map { it.deepCopy() }.toMutableList()
    )
}

data class AudioTrackInfo(
    var name: String = "",
    var filePath: String? = null,
    var muted: Boolean = false,
    var volume: Float = 1f
)

data class ReferenceTrackInfo(
    var name: String = "",
    var filePath: String? = null,
    var visible: Boolean = true
)

data class AnimationFrame(
    val id: String = UUID.randomUUID().toString(),
    var label: String = "1",
    var holdCount: Int = 1,
    val layers: MutableList<Layer> = mutableListOf(Layer(name = "Camada 1"))
) {
    fun deepCopy(): AnimationFrame = AnimationFrame(
        id = id,
        label = label,
        holdCount = holdCount,
        layers = layers.map { it.deepCopy() }.toMutableList()
    )
}

data class AnimationProject(
    val id: String = UUID.randomUUID().toString(),
    var name: String = "Animação 1",
    var width: Int = 1280,
    var height: Int = 720,
    var fps: Int = 12,
    var backgroundArgb: Int = 0xFFFFFFFF.toInt(),
    val frames: MutableList<AnimationFrame> = mutableListOf(
        AnimationFrame(label = "1", layers = mutableListOf(Layer(name = "Camada 1")))
    ),
    var audioTrack: AudioTrackInfo = AudioTrackInfo(),
    var referenceTrack: ReferenceTrackInfo = ReferenceTrackInfo(),
    val bones: MutableList<SharedBone2D> = mutableListOf(),
    val cameraKeyframes: MutableList<SharedCamera2DKeyframe> = mutableListOf(),
    val lipSyncCues: MutableList<SharedLipSyncCue> = mutableListOf(),
    var paperTextureKind: String = SharedPaperTextureKind.NONE.id,
    var paperTextureOpacity: Float = 0.22f
)

data class KomaPanel(
    val id: String = UUID.randomUUID().toString(),
    var x: Float = 0.05f,
    var y: Float = 0.05f,
    var w: Float = 0.9f,
    var h: Float = 0.42f,
    var screentoneEnabled: Boolean = false,
    var screentoneDensity: Float = 0.25f,
    var tonePattern: String = SharedMangaTonePattern.DOTS.id
)

data class SpeechBalloon(
    val id: String = UUID.randomUUID().toString(),
    var x: Float = 0.65f,
    var y: Float = 0.2f,
    var w: Float = 0.26f,
    var h: Float = 0.14f,
    var text: String = "Kodanima!",
    var style: String = SharedMangaBalloonStyle.OVAL.id,
    var tailDir: Int = 1, // -1=left, 0=none, 1=right
    var fontFamily: String = SharedMangaFontKind.SANS.id,
    var fontSizeScale: Float = 1f
)

data class MangaPage(
    val id: String = UUID.randomUUID().toString(),
    var title: String = "Página 1",
    val panels: MutableList<KomaPanel> = mutableListOf(
        KomaPanel(x = 0.05f, y = 0.05f, w = 0.90f, h = 0.42f),
        KomaPanel(x = 0.05f, y = 0.50f, w = 0.43f, h = 0.44f, screentoneEnabled = true, tonePattern = SharedMangaTonePattern.DOTS.id),
        KomaPanel(x = 0.52f, y = 0.50f, w = 0.43f, h = 0.44f)
    ),
    val balloons: MutableList<SpeechBalloon> = mutableListOf(SpeechBalloon()),
    val layers: MutableList<Layer> = mutableListOf(
        Layer(name = "Rascunho", opacity = 0.6f),
        Layer(name = "Arte-Final", opacity = 1f)
    ),
    val strokes: MutableList<DrawingStroke> = mutableListOf(),
    var focusLinesEnabled: Boolean = false,
    var focusLinesCount: Int = 56
)

data class MangaProject(
    val id: String = UUID.randomUUID().toString(),
    var name: String = "Mangá 1",
    var width: Int = 1240,
    var height: Int = 1754,
    var dpi: Int = 300,
    var paperArgb: Int = 0xFFFFFFFF.toInt(),
    var paperTextureKind: String = SharedPaperTextureKind.NONE.id,
    val pages: MutableList<MangaPage> = mutableListOf(MangaPage())
)

data class Saved3DObjectState(
    val id: String = UUID.randomUUID().toString(),
    var name: String = "Cubo 1",
    var primitiveKind: String = Shared3DPrimitiveKind.CUBE.id,
    var customObjText: String? = null,
    var posX: Float = 0f,
    var posY: Float = 0.8f,
    var posZ: Float = 0f,
    var rotXDeg: Float = 0f,
    var rotYDeg: Float = 0f,
    var rotZDeg: Float = 0f,
    var scaleX: Float = 1f,
    var scaleY: Float = 1f,
    var scaleZ: Float = 1f,
    var colorArgb: Int = 0xFF987EDC.toInt(),
    var metallic: Float = 0.2f,
    var roughness: Float = 0.42f,
    var visible: Boolean = true,
    var shaderGraph: SharedMaterialNodeGraph = SharedMaterialNodeGraph(),
    var uvTextureBase64: String? = null
)

data class Studio3DProject(
    val id: String = UUID.randomUUID().toString(),
    var name: String = "Cena 3D 1",
    val objects: MutableList<Saved3DObjectState> = mutableListOf(
        Saved3DObjectState(name = "Cubo Central", primitiveKind = Shared3DPrimitiveKind.CUBE.id, posY = 0.8f, colorArgb = 0xFF987EDC.toInt()),
        Saved3DObjectState(name = "Esfera Lateral", primitiveKind = Shared3DPrimitiveKind.SPHERE.id, posX = 2.4f, posY = 1.0f, colorArgb = 0xFF00E5FF.toInt())
    )
)

data class BrushPreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val category: String,
    val defaultSize: Float,
    val hardness: Float,
    val stabilization: Int
) {
    companion object {
        fun defaults(): List<BrushPreset> = SharedBrushPreset.BUILT_IN.map { p ->
            BrushPreset(
                id = p.id,
                name = p.name,
                category = p.category,
                defaultSize = p.defaultSize,
                hardness = if (p.hardEdge) 0.92f else 0.40f,
                stabilization = (p.stabilizer * 100f).toInt().coerceIn(0, 95)
            )
        } + listOf(
            BrushPreset(id = "eraser_soft", name = "Borracha Macia", category = "Eraser", defaultSize = 24f, hardness = 0.45f, stabilization = 10)
        )
    }
}

data class DesktopPreferences(
    var themeId: Int = KodanimaThemePreset.ROXO_BLACK.id,
    var workspaceMode: String = WorkspaceMode.KODANIMA_MOD.name,
    var timelineLayout: String = TimelineLayoutMode.HERITAGE_PROFISSIONAL.name,
    var timelineHeightDp: Float = 152f,
    var timelineFrameWidthDp: Float = 56f,
    var onionSkin: Boolean = false,
    var onionSkinAlpha: Float = 0.35f,
    var mirrorX: Boolean = false,
    var showRulers: Boolean = false,
    var stabilizer: Float = 0.25f,
    var canvasRotationDeg: Float = 0f,
    var brushSize: Float = 7f,
    var eraserSize: Float = 24f,
    var artistName: String = "Artista Kodanima",
    var artistId: String = UUID.randomUUID().toString().take(8),
    var artistAvatarColorHex: Long = 0xFF987EDC,
    var preferredTransport: String = "WIFI_LAN",
    var preferredVideoEncoder: String = VideoExportEncoder.AUTO.name,
    var customBgHex: Long? = null,
    var customPanelHex: Long? = null,
    var customAccentHex: Long? = null,
    var languageCode: String = SharedAppLanguage.PT_BR.code,
    var brushParams: SharedBrushStudioParams = SharedBrushStudioParams()
)

data class SavedFriendEntry(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Artista",
    val address: String = "",
    val transport: String = "WIFI_LAN"
)

data class SavedDesktopWorkspace(
    val prefs: DesktopPreferences = DesktopPreferences(),
    val animProjects: MutableList<AnimationProject> = mutableListOf(AnimationProject()),
    val mangaProjects: MutableList<MangaProject> = mutableListOf(MangaProject()),
    val scene3dProjects: MutableList<Studio3DProject> = mutableListOf(Studio3DProject()),
    val symbols: MutableList<SharedSymbolDef> = mutableListOf(),
    val friends: MutableList<SavedFriendEntry> = mutableListOf()
)

sealed class UndoEntry {
    data class AddStrokes(val frameIdx: Int, val layerIdx: Int, val strokes: List<DrawingStroke>) : UndoEntry()
    data class ReplaceLayer(val frameIdx: Int, val layerIdx: Int, val before: List<DrawingStroke>, val after: List<DrawingStroke>) : UndoEntry()
    data class ReplaceFrame(val frameIdx: Int, val before: List<Layer>, val after: List<Layer>) : UndoEntry()
    data class SetBackground(val before: Int, val after: Int) : UndoEntry()
}

enum class VideoExportFormat(val labelPt: String, val ext: String, val needsFfmpeg: Boolean) {
    MP4_H264("MP4 (H.264 / AVC)", "mp4", true),
    MP4_HEVC("MP4 (H.265 / HEVC)", "mp4", true),
    MOV_H264("MOV (QuickTime H.264)", "mov", true),
    WEBM_VP9("WebM (VP9)", "webm", true),
    WEBM_VP8("WebM (VP8)", "webm", true),
    GIF_ANIMATED("GIF Animado (LZW)", "gif", false),
    PNG_SEQUENCE("Sequência de PNGs", "png", false),
    TIFF_SEQUENCE("Sequência de TIFFs", "tiff", false)
}

enum class VideoExportEncoder(val id: String, val labelPt: String) {
    AUTO("AUTO", "Automático (GPU se disponível)"),
    NVIDIA_NVENC("h264_nvenc", "NVIDIA NVENC (Hardware)"),
    AMD_AMF("h264_amf", "AMD AMF (Hardware Windows)"),
    INTEL_QSV("h264_qsv", "Intel QuickSync (Hardware)"),
    LINUX_VAAPI("h264_vaapi", "Linux VA-API (Intel/AMD Mesa)"),
    SOFTWARE_X264("libx264", "x264 (Software CPU)")
}

enum class VideoExportQuality(val labelPt: String, val crf: Int, val bitrateKbps: Int) {
    LOW("Compacto", 28, 3500),
    MEDIUM("Equilibrado", 23, 7000),
    HIGH("Alta Qualidade", 18, 12000),
    ULTRA("Máxima", 14, 22000)
}

data class VideoExportSettings(
    val format: VideoExportFormat = VideoExportFormat.MP4_H264,
    val encoder: VideoExportEncoder = VideoExportEncoder.AUTO,
    val quality: VideoExportQuality = VideoExportQuality.HIGH,
    val antiAliasing: String = "NONE",
    val fpsOverride: Int = 0, // 0 = project.fps
    val includeAudio: Boolean = true,
    val loopGif: Boolean = true
)

data class VideoExportProgress(
    val fraction: Float = 0f,
    val currentFrame: Int = 0,
    val totalFrames: Int = 0,
    val message: String = "",
    val running: Boolean = false
)

data class ConnectedPeer(
    val id: String,
    val name: String,
    val isHost: Boolean = false,
    val colorArgb: Int = 0xFF00E5FF.toInt(),
    val cursorFrame: Int = 0,
    val cursorX: Float = 0f,
    val cursorY: Float = 0f,
    val isDrawing: Boolean = false
)

data class DiscoveredRoom(
    val roomId: String,
    val roomName: String,
    val hostName: String,
    val hostIp: String,
    val hostPort: Int,
    val fps: Int,
    val frameCount: Int
)
