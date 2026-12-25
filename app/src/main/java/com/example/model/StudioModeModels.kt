package com.example.model

import androidx.compose.ui.graphics.Color
import com.example.ui.components.WorkspacePalette

/**
 * Full 16-slot semantic theme tokens resolved by Rust (`mode_engines::resolve_theme_tokens`)
 * from the user's active `KodanimaTheme` so every workspace mode keeps crisp contrast
 * without hardcoded gray/white colors breaking light or custom themes.
 */
data class RustThemeTokens(
    val bg: Long,
    val panel: Long,
    val panelAlt: Long,
    val header: Long,
    val border: Long,
    val accent: Long,
    val accentFg: Long,
    val timelineSelection: Long,
    val pasteboard: Long,
    val icon: Long,
    val text: Long,
    val textDim: Long,
    val canvasBackdrop: Long,
    val playhead: Long,
    val warning: Long,
    val danger: Long
) {
    fun toWorkspacePalette(): WorkspacePalette = WorkspacePalette(
        bg = Color(bg),
        panel = Color(panel),
        panelAlt = Color(panelAlt),
        header = Color(header),
        accent = Color(accent),
        text = Color(text),
        textDim = Color(textDim),
        border = Color(border),
        canvasBackdrop = Color(canvasBackdrop)
    )

    val accentFgColor: Color get() = Color(accentFg)
    val timelineSelectionColor: Color get() = Color(timelineSelection)
    val pasteboardColor: Color get() = Color(pasteboard)
    val iconColor: Color get() = Color(icon)
    val playheadColor: Color get() = Color(playhead)
    val warningColor: Color get() = Color(warning)
    val dangerColor: Color get() = Color(danger)

    companion object {
        fun fromIntArray(arr: IntArray): RustThemeTokens {
            fun at(i: Int, fallback: Long): Long = if (i < arr.size) arr[i].toLong() and 0xFFFFFFFFL else fallback
            return RustThemeTokens(
                bg = at(0, 0xFF1C1C1EL),
                panel = at(1, 0xFF28282BL),
                panelAlt = at(2, 0xFF333337L),
                header = at(3, 0xFF1F1F22L),
                border = at(4, 0xFF4A4A50L),
                accent = at(5, 0xFF4FA3FFL),
                accentFg = at(6, 0xFFFFFFFFL),
                timelineSelection = at(7, 0x554FA3FFL),
                pasteboard = at(8, 0xFF141416L),
                icon = at(9, 0xFFE5E5EAL),
                text = at(10, 0xFFF2F2F7L),
                textDim = at(11, 0xA8F2F2F7L),
                canvasBackdrop = at(12, 0xFF111113L),
                playhead = at(13, 0xFFE5484DL),
                warning = at(14, 0xFFFFD166L),
                danger = at(15, 0xFFFF6B6BL)
            )
        }
    }
}

// ----------------------------------------------------------------------------
// RUST DOCK MANAGER MIRROR MODELS
// ----------------------------------------------------------------------------

enum class DockRegion(val id: String, val labelPt: String) {
    LEFT("LEFT", "Esquerda"),
    RIGHT("RIGHT", "Direita"),
    TOP("TOP", "Topo"),
    BOTTOM("BOTTOM", "Base"),
    FLOATING("FLOATING", "Flutuante"),
    COLLAPSED_EDGE("COLLAPSED_EDGE", "Recolhido");

    companion object {
        fun fromId(raw: String?): DockRegion =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: RIGHT
    }
}

data class DockPanelState(
    val id: String,
    val title: String,
    val region: DockRegion,
    val restoreRegion: DockRegion,
    val sizeDp: Float,
    val minSizeDp: Float,
    val maxSizeDp: Float,
    val collapsed: Boolean,
    val visible: Boolean,
    val tabGroup: String,
    val tabOrder: Int,
    val floatX: Float,
    val floatY: Float,
    val floatW: Float,
    val floatH: Float
)

data class DockLayoutState(
    val profileId: String,
    val panels: List<DockPanelState>,
    val leftDockDp: Float,
    val rightDockDp: Float,
    val topDockDp: Float,
    val bottomDockDp: Float,
    val chromeHidden: Boolean,
    val lastViewportWDp: Float,
    val lastViewportHDp: Float
) {
    fun panel(id: String): DockPanelState? = panels.firstOrNull { it.id == id }
    fun collapsedPanels(): List<DockPanelState> = panels.filter { it.visible && it.collapsed }
    fun floatingPanels(): List<DockPanelState> = panels.filter { it.visible && !it.collapsed && it.region == DockRegion.FLOATING }
}

// ----------------------------------------------------------------------------
// 1. TONY MODE MODELS (Art Layers, Linked Colour Palette, Node View)
// ----------------------------------------------------------------------------

enum class TonyArtLayer(val code: String, val labelPt: String) {
    OVERLAY("O", "Overlay"),
    LINE_ART("L", "Line Art"),
    COLOUR_ART("C", "Colour Art"),
    UNDERLAY("U", "Underlay")
}

data class LinkedColourSwatch(
    val id: String,
    val name: String,
    val argb: Long
)

enum class TonyPaintMode(val id: Int, val labelPt: String) {
    PAINT(0, "Paint"),
    REPAINT(1, "Repaint"),
    UNPAINT(2, "Unpaint")
}

data class TonyModeState(
    val viewTab: Int = 0, // 0 = Camera, 1 = Drawing
    val activeArtLayer: TonyArtLayer = TonyArtLayer.LINE_ART,
    val visibleArtLayers: Set<TonyArtLayer> = TonyArtLayer.entries.toSet(),
    val activeToolId: String = "transform",
    val paintMode: TonyPaintMode = TonyPaintMode.PAINT,
    val linkedPalette: List<LinkedColourSwatch> = listOf(
        LinkedColourSwatch("sw_ink", "Line Black", 0xFF141418L),
        LinkedColourSwatch("sw_skin", "Skin Base", 0xFFF2C6A0L),
        LinkedColourSwatch("sw_cloth", "Jacket Blue", 0xFF3E6BA8L),
        LinkedColourSwatch("sw_hair", "Hair Warm", 0xFF6B4226L),
        LinkedColourSwatch("sw_accent", "Eye Cyan", 0xFF4FA3FFL),
        LinkedColourSwatch("sw_shadow", "Shadow Tone", 0xFF565874L)
    ),
    val selectedSwatchId: String = "sw_ink",
    val pivotLocked: Boolean = true,
    val rightBottomTab: Int = 0, // 0=Colour, 1=Tool Properties, 2=Pegs/Deform, 3=Subst
    val loopEnabled: Boolean = true,
    val safeFrameEnabled: Boolean = false,
    val stopMotionKeyframes: Boolean = false,
    val playStartFrame: Int = 0,
    val playStopFrame: Int = -1, // -1 = last project frame
    val shiftAndTraceEnabled: Boolean = false,
    val shiftOffsetX: Float = 0f,
    val shiftOffsetY: Float = 0f,
    val shiftRotationDeg: Float = 0f,
    val shiftPrevAlpha: Float = 0.35f,
    val lightTableEnabled: Boolean = false
)

// ----------------------------------------------------------------------------
// 2. CLIP MODE MODELS (Sub Tool, Layer Property, Reference Layer, Close Gap)
// ----------------------------------------------------------------------------

enum class ClipBorderMode(val id: Int, val labelPt: String) {
    NONE(0, "Off"),
    EDGE(1, "Edge"),
    WATERCOLOR(2, "Watercolor")
}

enum class ClipExpressionColor(val labelPt: String) {
    COLOR("Color"),
    GRAY("Gray"),
    MONO("Mono")
}

enum class ClipVectorEraserMode(val labelPt: String) {
    TOUCH("Touch"),
    INTERSECTION("To Intersect"),
    WHOLE("Whole Line")
}

enum class ClipSelectionSubTool(val id: String, val labelPt: String) {
    LASSO("lasso", "Lasso"),
    RECT("marquee_rect", "Rect"),
    ELLIPSE("marquee_ellipse", "Ellipse"),
    POLYLINE("polyline", "Polyline"),
    WAND("wand", "Auto Select")
}

data class ClipModeState(
    val toolCategory: String = "Pen",
    val selectionSubTool: ClipSelectionSubTool = ClipSelectionSubTool.LASSO,
    val borderMode: ClipBorderMode = ClipBorderMode.NONE,
    val borderThicknessPx: Float = 4f,
    val borderColorArgb: Long = 0xFFFFFFFFL,
    val toneEnabled: Boolean = false,
    val toneFrequencyLpi: Float = 60f,
    val toneAngleDeg: Float = 45f,
    val toneDensity: Float = 0.25f,
    val expressionColor: ClipExpressionColor = ClipExpressionColor.COLOR,
    val referenceLayerIndices: Set<Int> = emptySet(),
    val maskedLayerIndices: Set<Int> = emptySet(),
    val closeGapLevel: Int = 2,
    val areaScalingPx: Int = 1,
    val vectorEraserMode: ClipVectorEraserMode = ClipVectorEraserMode.INTERSECTION,
    val colorTab: Int = 0, // 0=Wheel, 1=Color Set, 2=Color Slider
    val timelineTab: Int = 0, // 0=Timeline, 1=All sides view
    val subViewOpen: Boolean = false,
    val postCorrection: Int = 2,
    val subViewFlipH: Boolean = false,
    val collapsedFolderIds: Set<String> = emptySet(),
    val camera2DFolderOpen: Boolean = false,
    val camera2DTrackVisible: Boolean = true,
    val loopPlayback: Boolean = true,
    val keyframeLayerIndices: Set<Int> = emptySet(),
    val selectedFolderName: String = "Anim. Folder",
    val showFilterDialog: Boolean = false,
    val specifyCelDialogOpen: Boolean = false,
    val lightTableOpen: Boolean = false,
    val lightTableOpacity: Float = 0.4f
)

// ----------------------------------------------------------------------------
// 3. CLIP NEO MODELS (Compact Drawer, Frames Viewer, Background, Ruler)
// ----------------------------------------------------------------------------

enum class ClipNeoBgMode(val labelPt: String) {
    SOLID("Cor Sólida"),
    PAPER("Papel / Textura"),
    IMAGE("Imagem")
}

enum class ClipNeoRulerMode(val labelPt: String) {
    NONE("Sem Régua"),
    LINE("Linha"),
    CIRCLE("Círculo"),
    SQUARE("Quadrado")
}

data class ClipNeoState(
    val drawerExpanded: Boolean = false,
    val chromeHidden: Boolean = false,
    val bgMode: ClipNeoBgMode = ClipNeoBgMode.SOLID,
    val bgColorArgb: Long = 0xFFFFFFFFL,
    val bgImageLabel: String = "",
    val rulerMode: ClipNeoRulerMode = ClipNeoRulerMode.NONE,
    val onionBefore: Int = 1,
    val onionAfter: Int = 1,
    val onionAlpha: Float = 0.35f,
    val layerBlendLabels: Map<Int, String> = emptyMap(),
    val moreMenuExpanded: Boolean = false,
    val paperGridVisible: Boolean = false,
    val stageSettingsOpen: Boolean = false,
    val framesViewerOpen: Boolean = false,
    val copiedFrameIndex: Int? = null
)

// ----------------------------------------------------------------------------
// 4. FLAX NEO MODELS (Stage/Pasteboard, Mask/Guide/Motion Guide, Symbols, FX)
// ----------------------------------------------------------------------------

enum class FlaxLayerKind(val labelPt: String, val badge: String) {
    NORMAL("Normal", "N"),
    MASK("Mask", "M"),
    GUIDE("Guide", "G"),
    MOTION_GUIDE("Motion Guide", "MG"),
    FOLDER("Folder", "F")
}

enum class FlaxTweenMode(val id: Int, val labelPt: String) {
    NONE(0, "None"),
    CLASSIC(1, "Classic Tween"),
    SHAPE(2, "Shape Tween"),
    MOTION(3, "Motion Tween")
}

enum class FlaxSymbolKind(val labelPt: String) {
    GRAPHIC("Graphic"),
    MOVIE_CLIP("Movie Clip"),
    BUTTON("Button")
}

enum class FlaxColorEffectMode(val id: Int, val labelPt: String) {
    NONE(0, "None"),
    ALPHA(1, "Alpha"),
    TINT(2, "Tint"),
    BRIGHTNESS(3, "Brightness"),
    ADVANCED(4, "Advanced")
}

enum class FlaxFilterKind(val labelPt: String) {
    BLUR("Blur"),
    DROP_SHADOW("Drop Shadow"),
    GLOW("Glow")
}

data class FlaxLayerMeta(
    val kind: FlaxLayerKind = FlaxLayerKind.NORMAL,
    val outlineOnly: Boolean = false
)

data class FlaxSymbolEntry(
    val id: String,
    val name: String,
    val kind: FlaxSymbolKind
)

data class FlaxNeoState(
    val sceneBreadcrumb: List<String> = listOf("Scene 1"),
    val stageZoomPct: Int = 100,
    val layerMeta: Map<Int, FlaxLayerMeta> = emptyMap(),
    val tweenMode: FlaxTweenMode = FlaxTweenMode.CLASSIC,
    val tweenEase: Float = 0f,
    val rightInspectorTab: Int = 0, // 0 = Properties, 1 = Library
    val bottomTab: Int = 0,         // 0 = Timeline, 1 = Output
    val strokeColorArgb: Long = 0xFF000000L,
    val colorEffectMode: FlaxColorEffectMode = FlaxColorEffectMode.NONE,
    val colorEffectAmount: Float = 0.5f,
    val activeFilters: Set<FlaxFilterKind> = emptySet(),
    val customSymbols: List<FlaxSymbolEntry> = listOf(
        FlaxSymbolEntry("sym_hero", "Hero_Rig", FlaxSymbolKind.GRAPHIC),
        FlaxSymbolEntry("sym_fx", "Spark_Loop", FlaxSymbolKind.MOVIE_CLIP),
        FlaxSymbolEntry("sym_btn", "Start_Btn", FlaxSymbolKind.BUTTON)
    ),
    val outputLog: List<String> = listOf("Stage ready • 24.0 fps • No errors."),
    val onionOutlines: Boolean = false,
    val editMultipleFrames: Boolean = false,
    val activeFilterBlur: Float = 0.35f,
    val activeFilterGlow: Float = 0.4f,
    val activeFilterShadow: Float = 0.35f
)
