package com.kodanima.desktop

import androidx.compose.ui.graphics.Color
import java.util.UUID

enum class AppScreen {
    HOME,
    EDITOR,
    MANGA_EDITOR,
    SETTINGS,
    NETWORK_STUDIO
}

enum class WorkspaceMode(val id: String, val labelPt: String, val subtitlePt: String) {
    KODANIMA_MOD("KODANIMA_MOD", "Kodanima Mod", "Minimalista fiel ao mobile (barras flutuantes)"),
    TONY_MODE("TONY_MODE", "Tony Mode", "Estilo Toon Boom Harmony (XSheet, Pegs, Nós)"),
    CLIP_MODE("CLIP_MODE", "Clip Mode EX", "Estilo Clip Studio Paint EX (Sub Tool, Navigator, Cels)"),
    CLIP_NEO("CLIP_NEO", "Clip Neo", "Clip Studio limpo e compacto"),
    FLAX_NEO("FLAX_NEO", "Flax Neo", "Estilo Animate / Flash (Stage, F5/F6/F7)")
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
    ROXO_BLACK(0, "Roxo Black (Padrão)", 0xFF0A0614, 0xFF171127, 0xFF987EDC, 0xFFEDE7F8, 0xFF00E5FF, false),
    PINK_VINHO(1, "Pink Vinho", 0xFF26121F, 0xFF341C2B, 0xFFE26CA8, 0xFFF8E8F1, 0xFFFFB74D, false),
    BRANCO_CINZA(2, "Branco Gelo Azulado", 0xFFECEFF6, 0xFFFFFFFF, 0xFF3E63B3, 0xFF1B2230, 0xFFE65100, true),
    LARANJA_AMADEIRADO(3, "Laranja Amadeirado", 0xFF231912, 0xFF33251B, 0xFFE8964F, 0xFFF9ECDC, 0xFFFFD54F, false),
    CIANO_CYBER(4, "Ciano Cyber Neon", 0xFF0A1017, 0xFF121C28, 0xFF00E5FF, 0xFFE4F6FF, 0xFFFF4081, false),
    ESMERALDA_STUDIO(5, "Esmeralda Brasil", 0xFF0C1A13, 0xFF14271E, 0xFF00E676, 0xFFE4F7EC, 0xFFFFD600, false),
    AZUL_MEIA_NOITE(6, "Azul Meia-Noite", 0xFF0A1124, 0xFF131D3A, 0xFF5C9DFF, 0xFFE5EEFF, 0xFF64FFDA, false),
    PAPEL_AQUARELA(7, "Papel Aquarela", 0xFFF5EFE4, 0xFFFFFDF8, 0xFFB85D3B, 0xFF2A211B, 0xFF2E7D6F, true),
    CARMIM_SAKURA(8, "Carmim Sakura", 0xFF200D14, 0xFF2E141E, 0xFFFF5E7E, 0xFFFDECEF, 0xFFFFB74D, false),
    GRAFITE_PRO(9, "Grafite Estúdio Pro", 0xFF15171C, 0xFF20232A, 0xFF4DA6FF, 0xFFE8EBF0, 0xFFA6E22E, false),
    PRETO_OLED(10, "Preto OLED", 0xFF000000, 0xFF0D0D12, 0xFF4FA3FF, 0xFFF4F6FA, 0xFF00E5FF, false),
    CINZA_CLARO_PC(11, "Cinza Claro PC", 0xFFD6D8DC, 0xFFE6E8EC, 0xFF1473E6, 0xFF1A1D21, 0xFFE65100, true);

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
    val preset = KodanimaThemePreset.fromId(themeId)
    val bgHex = customBg ?: preset.bgHex
    val panelHex = customPanel ?: preset.panelHex
    val accentHex = customAccent ?: preset.accentHex
    val bg = Color(bgHex)
    val panel = Color(panelHex)
    val accent = Color(accentHex)
    val luma = bg.red * 0.299f + bg.green * 0.587f + bg.blue * 0.114f
    val isLight = luma > 0.55f
    val panelAlt = if (isLight) Color(0x14000000).compositeOverSimple(panel) else Color(0x1AFFFFFF).compositeOverSimple(panel)
    val border = if (isLight) Color(0x26000000) else Color(0x28FFFFFF)
    val accentLuma = accent.red * 0.299f + accent.green * 0.587f + accent.blue * 0.114f
    val accentFg = if (accentLuma > 0.58f) Color(0xFF0A0A10) else Color.White
    val text = if (isLight) Color(0xFF191C24) else Color(preset.textHex)
    val textDim = if (isLight) Color(0xFF565E70) else text.copy(alpha = 0.62f)
    return ResolvedPalette(
        bg = bg,
        panel = panel,
        panelAlt = panelAlt,
        border = border,
        accent = accent,
        accentFg = accentFg,
        secondary = Color(preset.secondaryHex),
        text = text,
        textDim = textDim,
        danger = Color(0xFFFF4F6D),
        isLight = isLight
    )
}

private fun Color.compositeOverSimple(dst: Color): Color {
    val inv = 1f - alpha
    return Color(
        red = red * alpha + dst.red * inv,
        green = green * alpha + dst.green * inv,
        blue = blue * alpha + dst.blue * inv,
        alpha = 1f
    )
}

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
    var referenceTrack: ReferenceTrackInfo = ReferenceTrackInfo()
)

data class KomaPanel(
    val id: String = UUID.randomUUID().toString(),
    var x: Float = 0.05f,
    var y: Float = 0.05f,
    var w: Float = 0.9f,
    var h: Float = 0.42f,
    var screentoneEnabled: Boolean = false,
    var screentoneDensity: Float = 0.25f
)

data class SpeechBalloon(
    val id: String = UUID.randomUUID().toString(),
    var x: Float = 0.65f,
    var y: Float = 0.2f,
    var w: Float = 0.26f,
    var h: Float = 0.14f,
    var text: String = "Kodanima!"
)

data class MangaPage(
    val id: String = UUID.randomUUID().toString(),
    var title: String = "Página 1",
    val panels: MutableList<KomaPanel> = mutableListOf(
        KomaPanel(x = 0.05f, y = 0.05f, w = 0.90f, h = 0.42f),
        KomaPanel(x = 0.05f, y = 0.50f, w = 0.43f, h = 0.44f, screentoneEnabled = true),
        KomaPanel(x = 0.52f, y = 0.50f, w = 0.43f, h = 0.44f)
    ),
    val balloons: MutableList<SpeechBalloon> = mutableListOf(SpeechBalloon()),
    val strokes: MutableList<DrawingStroke> = mutableListOf()
)

data class MangaProject(
    val id: String = UUID.randomUUID().toString(),
    var name: String = "Mangá 1",
    var width: Int = 1240,
    var height: Int = 1754,
    var dpi: Int = 300,
    val pages: MutableList<MangaPage> = mutableListOf(MangaPage())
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
        fun defaults(): List<BrushPreset> = listOf(
            BrushPreset(name = "Basic-5", category = "Pen", defaultSize = 7f, hardness = 0.95f, stabilization = 18),
            BrushPreset(name = "Basic-2", category = "Pen", defaultSize = 3f, hardness = 0.95f, stabilization = 12),
            BrushPreset(name = "G-Pen", category = "Pen", defaultSize = 6f, hardness = 0.92f, stabilization = 22),
            BrushPreset(name = "Mapping Pen", category = "Pen", defaultSize = 4f, hardness = 0.90f, stabilization = 20),
            BrushPreset(name = "Ink Rough", category = "Pen", defaultSize = 9f, hardness = 0.78f, stabilization = 10),
            BrushPreset(name = "Aquarela", category = "Brush", defaultSize = 18f, hardness = 0.35f, stabilization = 16),
            BrushPreset(name = "Marcador", category = "Marker", defaultSize = 16f, hardness = 0.85f, stabilization = 8),
            BrushPreset(name = "Borracha Macia", category = "Eraser", defaultSize = 24f, hardness = 0.45f, stabilization = 6)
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
    var mirrorX: Boolean = false,
    var showRulers: Boolean = false,
    var brushSize: Float = 7f,
    var eraserSize: Float = 24f,
    var artistName: String = "Artista Kodanima",
    var artistId: String = UUID.randomUUID().toString().take(8),
    var preferredVideoEncoder: String = VideoExportEncoder.AUTO.name,
    var customBgHex: Long? = null,
    var customPanelHex: Long? = null,
    var customAccentHex: Long? = null
)

data class SavedDesktopWorkspace(
    val prefs: DesktopPreferences = DesktopPreferences(),
    val animProjects: MutableList<AnimationProject> = mutableListOf(AnimationProject()),
    val mangaProjects: MutableList<MangaProject> = mutableListOf(MangaProject())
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
    PNG_SEQUENCE("Sequência de PNGs", "png", false)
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
