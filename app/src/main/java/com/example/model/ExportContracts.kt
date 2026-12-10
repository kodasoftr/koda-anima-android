package com.example.model

/**
 * Single source of truth for logical export frame resolution (used identically by Video & GIF).
 * Never derived from screen density, WindowMetrics, or UI View bounds.
 */
enum class ResolutionSource(val labelPt: String, val descPt: String) {
    CANVAS(
        labelPt = "Canvas",
        descPt = "Área integral lógica do projeto (canvasWidth x canvasHeight)"
    ),
    CAMERA(
        labelPt = "Câmera",
        descPt = "Enquadramento lógico da câmera (posição, zoom, rotação e captura)"
    )
}

/**
 * Selectable video encoder backend configured in App Settings.
 */
enum class VideoBackend(val id: String, val labelPt: String, val descPt: String) {
    ANDROID_MEDIACODEC(
        id = "ANDROID_MEDIACODEC",
        labelPt = "MediaCodec (Hardware Android — Padrão)",
        descPt = "Codificador nativo por hardware do Android (rápido e econômico). Recomendado."
    ),
    CPP_MEDIA_VIDEO(
        id = "CPP_MEDIA_VIDEO",
        labelPt = "Módulo C++ Mídia Vídeo (Fallback)",
        descPt = "Motor C++20/NDK isolado por software para compatibilidade. Mais lento e consome mais bateria/calor."
    );

    companion object {
        fun fromId(raw: String?): VideoBackend {
            return entries.firstOrNull { it.id == raw?.trim()?.uppercase() || it.name == raw?.trim()?.uppercase() }
                ?: ANDROID_MEDIACODEC
        }
    }
}

/**
 * Explicit runtime activation state for heavyweight native modules (Rust export & C++20 video).
 * Must remain UNLOADED or IDLE_SLEEP while opening export dialogs/settings; only transitions
 * to ACTIVE on explicit "Renderizar" action and MUST transition DRAINING -> IDLE_SLEEP after finish/error/cancel.
 */
enum class NativeModuleState {
    UNLOADED,
    IDLE_SLEEP,
    ACTIVE,
    DRAINING
}

/**
 * Strict opt-in wrapper ensuring filters/AA cannot leak defaults into pixel-art output.
 */
sealed interface Toggleable<out T> {
    data object Disabled : Toggleable<Nothing>
    data class Enabled<T>(val value: T) : Toggleable<T>

    val isEnabled: Boolean
        get() = this is Enabled<*>

    fun getOrNull(): T? = when (this) {
        Disabled -> null
        is Enabled -> value
    }
}

enum class ExportMode(val labelPt: String, val descPt: String) {
    AUTO("Automático", "Ajuste inteligente para o formato/destino mantendo filtros desligados"),
    DEFAULT("Padrão", "Fidelidade pura ao projeto original (sem AA nem filtros)"),
    CUSTOM("Personalizado", "Controle manual completo de container, codec, bitrate, FPS e filtros")
}

enum class ExportContainer(
    val labelPt: String,
    val extension: String,
    val mimeType: String,
    val isVideo: Boolean
) {
    MP4("MP4", "mp4", "video/mp4", true),
    MOV("MOV", "mov", "video/quicktime", true),
    WEBM("WebM", "webm", "video/webm", true),
    GIF("GIF", "gif", "image/gif", false);

    val supportedCodecs: List<ExportCodec>
        get() = when (this) {
            MP4 -> listOf(ExportCodec.H264, ExportCodec.HEVC, ExportCodec.AV1)
            MOV -> listOf(ExportCodec.H264, ExportCodec.HEVC, ExportCodec.CPP_RAW_MP4)
            WEBM -> listOf(ExportCodec.VP9, ExportCodec.VP8, ExportCodec.AV1)
            GIF -> emptyList()
        }
}

enum class ExportCodec(val labelPt: String, val mimeType: String) {
    H264("H.264 (AVC)", "video/avc"),
    HEVC("H.265 (HEVC)", "video/hevc"),
    VP9("VP9", "video/x-vnd.on2.vp9"),
    VP8("VP8", "video/x-vnd.on2.vp8"),
    AV1("AV1", "video/av01"),
    CPP_RAW_MP4("C++ Fallback AVC/MPEG4", "video/mp4"),
    GIF89A("GIF89a LZW", "image/gif"),
    NONE("Nenhum", "application/octet-stream")
}

enum class ExportWebPreset(
    val labelPt: String,
    val container: ExportContainer,
    val codec: ExportCodec,
    val suggestedBitrateKbps: Int,
    val suggestedFps: Int
) {
    NONE("Sem predefinição Web", ExportContainer.MP4, ExportCodec.H264, 10_000, 0),
    MP4_H264_STREAMING("MP4 H.264 Streaming", ExportContainer.MP4, ExportCodec.H264, 8_000, 30),
    REELS_SHORTS_TIKTOK("Reels / Shorts / TikTok", ExportContainer.MP4, ExportCodec.H264, 14_000, 60),
    YOUTUBE("YouTube", ExportContainer.MP4, ExportCodec.H264, 20_000, 60)
}

enum class ExportQuality(val labelPt: String, val bitrateScale: Float) {
    LOW("Compacto", 0.55f),
    MEDIUM("Equilibrado", 1.0f),
    HIGH("Alta Qualidade", 1.5f),
    ULTRA("Máxima", 2.2f)
}

enum class ScaleAlgorithm(val labelPt: String) {
    NONE("Nenhuma (1:1)"),
    NEAREST("Vizinho Mais Próximo (Pixel Art)"),
    BICUBIC("Bicúbica"),
    LANCZOS("Lanczos")
}

enum class ColorSpaceMode(val labelPt: String) {
    PASSTHROUGH("Passthrough (Original)"),
    SRGB("sRGB"),
    REC709("Rec. 709 (Vídeo HD)")
}

data class ExportAudioSettings(
    val enabled: Boolean = false,
    val sampleRateHz: Int = 48_000,
    val fadeInSec: Float = 0f,
    val fadeOutSec: Float = 0f,
    val soloTrackId: String? = null
)

data class ExportFilterSettings(
    val antiAliasing: Toggleable<AntiAliasingMode> = Toggleable.Disabled,
    val sharpen: Toggleable<Float> = Toggleable.Disabled,
    val ditherDeband: Toggleable<Boolean> = Toggleable.Disabled,
    val scale: Toggleable<Pair<ScaleAlgorithm, Pair<Int, Int>>> = Toggleable.Disabled,
    val colorSpace: Toggleable<ColorSpaceMode> = Toggleable.Disabled
) {
    fun hasAnyVisualFilter(): Boolean =
        (antiAliasing is Toggleable.Enabled && antiAliasing.value != AntiAliasingMode.NONE) ||
            (sharpen is Toggleable.Enabled && sharpen.value > 0.01f) ||
            (ditherDeband is Toggleable.Enabled && ditherDeband.value) ||
            (scale is Toggleable.Enabled && scale.value.first != ScaleAlgorithm.NONE) ||
            (colorSpace is Toggleable.Enabled && colorSpace.value != ColorSpaceMode.PASSTHROUGH)
}

data class ExportSettings(
    val resolutionSource: ResolutionSource = ResolutionSource.CANVAS,
    val mode: ExportMode = ExportMode.DEFAULT,
    val container: ExportContainer = ExportContainer.MP4,
    val codec: ExportCodec = ExportCodec.H264,
    val webPreset: ExportWebPreset = ExportWebPreset.NONE,
    val quality: ExportQuality = ExportQuality.HIGH,
    val customBitrateKbps: Int = 0, // 0 = auto from dimensions/fps/quality
    val fpsOverride: Int = 0,       // 0 = use project.fps
    val fpsInterpolationEnabled: Boolean = false,
    val filters: ExportFilterSettings = ExportFilterSettings(),
    val audio: ExportAudioSettings = ExportAudioSettings(),
    val preferredBackend: VideoBackend = VideoBackend.ANDROID_MEDIACODEC,
    val allowCppFallback: Boolean = true,
    val align16pxForMp4: Boolean = false
) {
    companion object {
        fun safeDefaultsForProject(
            cameraEnabled: Boolean,
            preferredBackend: VideoBackend = VideoBackend.ANDROID_MEDIACODEC,
            allowCppFallback: Boolean = true
        ): ExportSettings = ExportSettings(
            resolutionSource = if (cameraEnabled) ResolutionSource.CAMERA else ResolutionSource.CANVAS,
            mode = ExportMode.DEFAULT,
            container = ExportContainer.MP4,
            codec = ExportCodec.H264,
            webPreset = ExportWebPreset.NONE,
            quality = ExportQuality.HIGH,
            customBitrateKbps = 0,
            fpsOverride = 0,
            fpsInterpolationEnabled = false,
            filters = ExportFilterSettings(),
            audio = ExportAudioSettings(enabled = false),
            preferredBackend = preferredBackend,
            allowCppFallback = allowCppFallback
        )
    }
}

data class ResolvedExportDimensions(
    val source: ResolutionSource,
    val logicalWidth: Int,
    val logicalHeight: Int,
    val outputWidth: Int,
    val outputHeight: Int,
    val encodedWidth: Int,
    val encodedHeight: Int,
    val cameraActive: Boolean,
    val fellBackToCanvas: Boolean,
    val paddedForYuv420: Boolean,
    val padRightPx: Int,
    val padBottomPx: Int,
    val warningMessage: String? = null
)

data class FallbackNotice(
    val fromBackend: VideoBackend,
    val toBackend: VideoBackend,
    val reason: String
)

data class RenderProgress(
    val fraction: Float,
    val currentFrame: Int,
    val totalFrames: Int,
    val message: String,
    val thermalThrottled: Boolean = false,
    val fallbackNotice: FallbackNotice? = null
)

sealed class ExportFailureReason(open val userMessage: String) {
    data class CameraUnavailable(override val userMessage: String) : ExportFailureReason(userMessage)
    data class CodecUnsupported(
        val codec: ExportCodec,
        val container: ExportContainer,
        override val userMessage: String
    ) : ExportFailureReason(userMessage)
    data class MuxerError(override val userMessage: String) : ExportFailureReason(userMessage)
    data class BackendUnavailable(val backend: VideoBackend, override val userMessage: String) : ExportFailureReason(userMessage)
    data class Cancelled(override val userMessage: String = "Renderização cancelada pelo usuário.") : ExportFailureReason(userMessage)
    data class IoFailure(override val userMessage: String) : ExportFailureReason(userMessage)
}
