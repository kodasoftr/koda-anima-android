package com.kodanima.shared.canvas

/**
 * Pure-Kotlin cross-platform canvas models shared identically by Android (`:app`),
 * Windows, and Linux (`:desktop-app`).
 * Zero `android.*` / `java.awt.*` dependencies.
 */
enum class SharedToolKind(val labelPt: String, val shortcut: String) {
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
    CIRCLE("Círculo", "O");

    companion object {
        fun fromId(raw: String?): SharedToolKind =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: PEN
    }
}

enum class SharedLayerBlendMode(val id: String, val labelPt: String) {
    NORMAL("Normal", "Normal"),
    MULTIPLY("Multiply", "Multiplicar"),
    SCREEN("Screen", "Tela"),
    OVERLAY("Overlay", "Sobrepor"),
    DARKEN("Darken", "Escurecer"),
    LIGHTEN("Lighten", "Clarear"),
    ADD("Add", "Adicionar (Glow)");

    companion object {
        fun fromId(raw: String?): SharedLayerBlendMode =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: NORMAL
    }
}

data class SharedPoint2D(
    val x: Float,
    val y: Float,
    val pressure: Float = 1f
)

data class SharedRect2D(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
}

data class SharedCanvasViewport(
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val rotationDeg: Float = 0f,
    val mirrorHorizontal: Boolean = false
)

data class SharedOnionSkinConfig(
    val enabled: Boolean = false,
    val prevFrames: Int = 1,
    val nextFrames: Int = 1,
    val prevAlpha: Float = 0.35f,
    val nextAlpha: Float = 0.30f,
    val prevTintArgb: Int = 0xFFFF4B4B.toInt(),
    val nextTintArgb: Int = 0xFF38B6FF.toInt()
)

data class SharedBrushPreset(
    val id: String,
    val name: String,
    val category: String,
    val defaultSize: Float,
    val defaultOpacity: Float,
    val stabilizer: Float,
    val pressureSensitivity: Float,
    val hardEdge: Boolean = true,
    val flow: Float = 1f
) {
    companion object {
        val BUILT_IN: List<SharedBrushPreset> = listOf(
            SharedBrushPreset("basic_5", "Basic-5", "Caneta", 5f, 1.0f, 0.25f, 0.75f, true, 1.0f),
            SharedBrushPreset("basic_2", "Basic-2", "Caneta", 2.5f, 1.0f, 0.30f, 0.65f, true, 1.0f),
            SharedBrushPreset("g_pen", "G-Pen", "Arte-Final", 7f, 1.0f, 0.35f, 0.90f, true, 1.0f),
            SharedBrushPreset("mapping_pen", "Mapping Pen", "Arte-Final", 3.5f, 1.0f, 0.40f, 0.95f, true, 1.0f),
            SharedBrushPreset("pencil_2b", "Lápis 2B", "Rascunho", 4.5f, 0.72f, 0.15f, 0.85f, false, 0.82f),
            SharedBrushPreset("marker_flat", "Marcador Flat", "Pintura", 18f, 0.80f, 0.20f, 0.35f, false, 0.90f),
            SharedBrushPreset("airbrush_soft", "Aerógrafo", "Pintura", 36f, 0.38f, 0.10f, 0.50f, false, 0.45f),
            SharedBrushPreset("ink_rough", "Nanquim Áspero", "Arte-Final", 8f, 0.96f, 0.28f, 0.88f, true, 1.0f)
        )
    }
}

enum class SharedMultiFingerGesture {
    TWO_FINGER_TAP,
    THREE_FINGER_TAP,
    FOUR_FINGER_TAP,
    THREE_FINGER_SWIPE_UP,
    THREE_FINGER_SWIPE_DOWN,
    THREE_FINGER_SWIPE_LEFT,
    THREE_FINGER_SWIPE_RIGHT
}

data class SharedSplitPointsResult(
    val insideRuns: List<List<SharedPoint2D>>,
    val outsideRuns: List<List<SharedPoint2D>>
)
