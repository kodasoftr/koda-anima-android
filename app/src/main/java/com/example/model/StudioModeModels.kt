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

