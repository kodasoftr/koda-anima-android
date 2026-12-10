package com.example.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Discriminator between classic Animation projects (`.kodanima` / `.koda2d`)
 * and Clip Studio-style Manga/Comic Studio projects (`.khq`).
 */
enum class ProjectType(val id: String, val extension: String) {
    ANIMATION("ANIMATION", "koda2d"),
    MANGA("MANGA", "khq");

    companion object {
        fun fromId(raw: String?): ProjectType = when (raw?.trim()?.uppercase()) {
            "MANGA", "KHQ", "HQ" -> MANGA
            else -> ANIMATION
        }
    }
}

enum class MangaUnit(val id: String, val label: String) {
    PX("PX", "px"),
    MM("MM", "mm"),
    CM("CM", "cm");

    fun toPixels(value: Float, dpi: Int): Int {
        val safeDpi = dpi.coerceIn(72, 1200)
        return when (this) {
            PX -> value.roundToInt()
            MM -> ((value / 25.4f) * safeDpi).roundToInt()
            CM -> ((value / 2.54f) * safeDpi).roundToInt()
        }.coerceIn(64, 16384)
    }

    fun fromPixels(px: Int, dpi: Int): Float {
        val safeDpi = dpi.coerceIn(72, 1200).toFloat()
        return when (this) {
            PX -> px.toFloat()
            MM -> (px.toFloat() / safeDpi) * 25.4f
            CM -> (px.toFloat() / safeDpi) * 2.54f
        }
    }

    companion object {
        fun fromId(raw: String?): MangaUnit = entries.firstOrNull { it.id.equals(raw?.trim(), true) } ?: MM
    }
}

enum class MangaOrientation(val id: String, val labelPt: String) {
    PORTRAIT("PORTRAIT", "Retrato (Vertical)"),
    LANDSCAPE("LANDSCAPE", "Paisagem (Horizontal)");

    companion object {
        fun fromId(raw: String?): MangaOrientation = entries.firstOrNull { it.id.equals(raw?.trim(), true) } ?: PORTRAIT
    }
}

enum class MangaPageMode(val id: String, val labelPt: String) {
    MULTI_PAGE("MULTI_PAGE", "Múltiplas Páginas (Mangá / HQ)"),
    WEBTOON_LONG("WEBTOON_LONG", "Página Contínua (Manhwa / Webtoon)");

    companion object {
        fun fromId(raw: String?): MangaPageMode = entries.firstOrNull { it.id.equals(raw?.trim(), true) } ?: MULTI_PAGE
    }
}

enum class MangaReadingDirection(val id: String, val labelPt: String) {
    LTR("LTR", "Esquerda → Direita (HQ Ocidental / Webtoon)"),
    RTL_MANGA("RTL_MANGA", "Direita → Esquerda (Mangá Japonês)");

    companion object {
        fun fromId(raw: String?): MangaReadingDirection = entries.firstOrNull { it.id.equals(raw?.trim(), true) } ?: RTL_MANGA
    }
}

enum class MangaPaperStyle(
    val id: String,
    val labelPt: String,
    val paperArgb: Long
) {
    PURE_WHITE("PURE_WHITE", "Branco Puro", 0xFFFFFFFFL),
    CREAM_MANGA("CREAM_MANGA", "Creme Mangá B4", 0xFFFCF8EEL),
    WARM_SEPIA("WARM_SEPIA", "Papel Jornal / Sépia", 0xFFF3E9D2L),
    DARK_INK_BOARD("DARK_INK_BOARD", "Prancha Escura", 0xFF1A1C24L);

    companion object {
        fun fromId(raw: String?): MangaPaperStyle = entries.firstOrNull { it.id.equals(raw?.trim(), true) } ?: PURE_WHITE
    }
}

data class MangaGuides(
    val showGuides: Boolean = true,
    val trimMarginPx: Int = 90,
    val bleedMarginPx: Int = 36,
    val safeMarginPx: Int = 150
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("showGuides", showGuides)
        put("trimMarginPx", trimMarginPx)
        put("bleedMarginPx", bleedMarginPx)
        put("safeMarginPx", safeMarginPx)
    }

    companion object {
        fun fromJson(obj: JSONObject?): MangaGuides {
            if (obj == null) return MangaGuides()
            return MangaGuides(
                showGuides = obj.optBoolean("showGuides", true),
                trimMarginPx = obj.optInt("trimMarginPx", 90).coerceAtLeast(0),
                bleedMarginPx = obj.optInt("bleedMarginPx", 36).coerceAtLeast(0),
                safeMarginPx = obj.optInt("safeMarginPx", 150).coerceAtLeast(0)
            )
        }
    }
}

data class MangaPreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val unit: MangaUnit,
    val widthValue: Float,
    val heightValue: Float,
    val dpi: Int,
    val orientation: MangaOrientation,
    val pageMode: MangaPageMode,
    val readingDirection: MangaReadingDirection,
    val paperStyle: MangaPaperStyle,
    val trimMarginPx: Int,
    val bleedMarginPx: Int,
    val safeMarginPx: Int,
    val isBuiltIn: Boolean = false
) {
    fun resolvedWidthPx(): Int {
        val w = unit.toPixels(widthValue, dpi)
        val h = unit.toPixels(heightValue, dpi)
        return if (orientation == MangaOrientation.LANDSCAPE) maxOf(w, h) else minOf(w, h)
    }

    fun resolvedHeightPx(): Int {
        val w = unit.toPixels(widthValue, dpi)
        val h = unit.toPixels(heightValue, dpi)
        return if (orientation == MangaOrientation.LANDSCAPE) minOf(w, h) else maxOf(w, h)
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("unit", unit.id)
        put("widthValue", widthValue.toDouble())
        put("heightValue", heightValue.toDouble())
        put("dpi", dpi)
        put("orientation", orientation.id)
        put("pageMode", pageMode.id)
        put("readingDirection", readingDirection.id)
        put("paperStyle", paperStyle.id)
        put("trimMarginPx", trimMarginPx)
        put("bleedMarginPx", bleedMarginPx)
        put("safeMarginPx", safeMarginPx)
        put("isBuiltIn", isBuiltIn)
    }

    companion object {
        fun fromJson(obj: JSONObject): MangaPreset = MangaPreset(
            id = obj.optString("id", UUID.randomUUID().toString()),
            name = obj.optString("name", "Preset HQ"),
            unit = MangaUnit.fromId(obj.optString("unit")),
            widthValue = obj.optDouble("widthValue", 210.0).toFloat(),
            heightValue = obj.optDouble("heightValue", 297.0).toFloat(),
            dpi = obj.optInt("dpi", 300).coerceIn(72, 1200),
            orientation = MangaOrientation.fromId(obj.optString("orientation")),
            pageMode = MangaPageMode.fromId(obj.optString("pageMode")),
            readingDirection = MangaReadingDirection.fromId(obj.optString("readingDirection")),
            paperStyle = MangaPaperStyle.fromId(obj.optString("paperStyle")),
            trimMarginPx = obj.optInt("trimMarginPx", 90),
            bleedMarginPx = obj.optInt("bleedMarginPx", 36),
            safeMarginPx = obj.optInt("safeMarginPx", 150),
            isBuiltIn = obj.optBoolean("isBuiltIn", false)
        )

        val BUILT_IN_PRESETS: List<MangaPreset> = listOf(
            MangaPreset(
                id = "preset_manga_b4_300",
                name = "Mangá B4 / A4 (RTL)",
                unit = MangaUnit.MM,
                widthValue = 210f,
                heightValue = 297f,
                dpi = 300,
                orientation = MangaOrientation.PORTRAIT,
                pageMode = MangaPageMode.MULTI_PAGE,
                readingDirection = MangaReadingDirection.RTL_MANGA,
                paperStyle = MangaPaperStyle.PURE_WHITE,
                trimMarginPx = 110,
                bleedMarginPx = 42,
                safeMarginPx = 180,
                isBuiltIn = true
            ),
            MangaPreset(
                id = "preset_hq_american_300",
                name = "HQ Americana (LTR)",
                unit = MangaUnit.MM,
                widthValue = 170f,
                heightValue = 260f,
                dpi = 300,
                orientation = MangaOrientation.PORTRAIT,
                pageMode = MangaPageMode.MULTI_PAGE,
                readingDirection = MangaReadingDirection.LTR,
                paperStyle = MangaPaperStyle.PURE_WHITE,
                trimMarginPx = 90,
                bleedMarginPx = 36,
                safeMarginPx = 150,
                isBuiltIn = true
            ),
            MangaPreset(
                id = "preset_oneshot_600",
                name = "One-Shot 600 DPI",
                unit = MangaUnit.MM,
                widthValue = 182f,
                heightValue = 257f,
                dpi = 600,
                orientation = MangaOrientation.PORTRAIT,
                pageMode = MangaPageMode.MULTI_PAGE,
                readingDirection = MangaReadingDirection.RTL_MANGA,
                paperStyle = MangaPaperStyle.CREAM_MANGA,
                trimMarginPx = 140,
                bleedMarginPx = 60,
                safeMarginPx = 220,
                isBuiltIn = true
            ),
            MangaPreset(
                id = "preset_manhwa_scroll",
                name = "Manhwa / Webtoon Rolagem",
                unit = MangaUnit.PX,
                widthValue = 800f,
                heightValue = 6400f,
                dpi = 150,
                orientation = MangaOrientation.PORTRAIT,
                pageMode = MangaPageMode.WEBTOON_LONG,
                readingDirection = MangaReadingDirection.LTR,
                paperStyle = MangaPaperStyle.PURE_WHITE,
                trimMarginPx = 0,
                bleedMarginPx = 0,
                safeMarginPx = 40,
                isBuiltIn = true
            )
        )
    }
}

enum class PanelTemplateKind(val id: String, val labelPt: String) {
    GRID_2X2("GRID_2X2", "Grade 2×2"),
    THREE_STRIP("THREE_STRIP", "3 Tiras Horizontais"),
    MANGA_5_PANELS("MANGA_5_PANELS", "Mangá 5 Quadros"),
    ACTION_SPLIT("ACTION_SPLIT", "Corte Diagonal Ação")
}

/**
 * Vector Manga Panel Frame supporting arbitrary polygon cuts (diagonal knife cuts) + clipping + gutters.
 * Coordinates are stored in page pixel space.
 */
data class VectorPanelFrame(
    val id: String = UUID.randomUUID().toString(),
    val pointsX: List<Float>,
    val pointsY: List<Float>,
    val gutterX: Float = 24f,
    val gutterY: Float = 24f,
    val borderWidth: Float = 5f,
    val borderColor: Long = 0xFF101218L,
    val clipStrokesInside: Boolean = true,
    val name: String = "Quadro"
) {
    val minX: Float get() = pointsX.minOrNull() ?: 0f
    val maxX: Float get() = pointsX.maxOrNull() ?: 0f
    val minY: Float get() = pointsY.minOrNull() ?: 0f
    val maxY: Float get() = pointsY.maxOrNull() ?: 0f

    fun containsPoint(x: Float, y: Float): Boolean {
        val n = minOf(pointsX.size, pointsY.size)
        if (n < 3) return false
        var inside = false
        var j = n - 1
        for (i in 0 until n) {
            val xi = pointsX[i]
            val yi = pointsY[i]
            val xj = pointsX[j]
            val yj = pointsY[j]
            val intersect = ((yi > y) != (yj > y)) &&
                (x < (xj - xi) * (y - yi) / ((yj - yi).let { if (kotlin.math.abs(it) < 1e-5f) 1e-5f else it }) + xi)
            if (intersect) inside = !inside
            j = i
        }
        return inside
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("pointsX", JSONArray(pointsX.map { it.toDouble() }))
        put("pointsY", JSONArray(pointsY.map { it.toDouble() }))
        put("gutterX", gutterX.toDouble())
        put("gutterY", gutterY.toDouble())
        put("borderWidth", borderWidth.toDouble())
        put("borderColor", borderColor)
        put("clipStrokesInside", clipStrokesInside)
        put("name", name)
    }

    companion object {
        fun rect(
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            gutterX: Float = 24f,
            gutterY: Float = 24f,
            borderWidth: Float = 5f,
            borderColor: Long = 0xFF101218L,
            name: String = "Quadro"
        ): VectorPanelFrame = VectorPanelFrame(
            pointsX = listOf(left, right, right, left),
            pointsY = listOf(top, top, bottom, bottom),
            gutterX = gutterX,
            gutterY = gutterY,
            borderWidth = borderWidth,
            borderColor = borderColor,
            name = name
        )

        fun fromJson(obj: JSONObject): VectorPanelFrame {
            val pxArr = obj.optJSONArray("pointsX")
            val pyArr = obj.optJSONArray("pointsY")
            val px = mutableListOf<Float>()
            val py = mutableListOf<Float>()
            if (pxArr != null && pyArr != null) {
                val len = minOf(pxArr.length(), pyArr.length())
                for (i in 0 until len) {
                    px.add(pxArr.optDouble(i, 0.0).toFloat())
                    py.add(pyArr.optDouble(i, 0.0).toFloat())
                }
            }
            return VectorPanelFrame(
                id = obj.optString("id", UUID.randomUUID().toString()),
                pointsX = px,
                pointsY = py,
                gutterX = obj.optDouble("gutterX", 24.0).toFloat(),
                gutterY = obj.optDouble("gutterY", 24.0).toFloat(),
                borderWidth = obj.optDouble("borderWidth", 5.0).toFloat(),
                borderColor = obj.optLong("borderColor", 0xFF101218L),
                clipStrokesInside = obj.optBoolean("clipStrokesInside", true),
                name = obj.optString("name", "Quadro")
            )
        }
    }
}

enum class BalloonShape(val id: String, val labelPt: String) {
    OVAL("OVAL", "Oval Clássico"),
    RECTANGLE("RECTANGLE", "Retangular"),
    CLOUD("CLOUD", "Nuvem Pensamento"),
    SHOUT_SPIKY("SHOUT_SPIKY", "Grito / Explosão"),
    NARRATION_BOX("NARRATION_BOX", "Narração"),
    BORDERLESS("BORDERLESS", "Sem Borda");

    companion object {
        fun fromId(raw: String?): BalloonShape = entries.firstOrNull { it.id.equals(raw?.trim(), true) } ?: OVAL
    }
}

enum class BalloonTextDirection(val id: String, val labelPt: String) {
    HORIZONTAL("HORIZONTAL", "Horizontal"),
    VERTICAL("VERTICAL", "Vertical (Mangá)");

    companion object {
        fun fromId(raw: String?): BalloonTextDirection = entries.firstOrNull { it.id.equals(raw?.trim(), true) } ?: HORIZONTAL
    }
}

data class SpeechBalloon(
    val id: String = UUID.randomUUID().toString(),
    val centerX: Float,
    val centerY: Float,
    val width: Float = 360f,
    val height: Float = 220f,
    val hasTail: Boolean = true,
    val tailTipX: Float = centerX + 120f,
    val tailTipY: Float = centerY + 170f,
    val text: String = "Fala do personagem...",
    val shape: BalloonShape = BalloonShape.OVAL,
    val textDirection: BalloonTextDirection = BalloonTextDirection.HORIZONTAL,
    val fontName: String = "Sans-Serif Bold",
    val fontAssetPath: String = "",
    val fontSizeSp: Float = 32f,
    val textColor: Long = 0xFF101218L,
    val fillColor: Long = 0xFFFFFFFFL,
    val borderColor: Long = 0xFF101218L,
    val borderWidth: Float = 4f,
    val textOutlineWidth: Float = 0f,
    val textOutlineColor: Long = 0xFFFFFFFFL
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("centerX", centerX.toDouble())
        put("centerY", centerY.toDouble())
        put("width", width.toDouble())
        put("height", height.toDouble())
        put("hasTail", hasTail)
        put("tailTipX", tailTipX.toDouble())
        put("tailTipY", tailTipY.toDouble())
        put("text", text)
        put("shape", shape.id)
        put("textDirection", textDirection.id)
        put("fontName", fontName)
        put("fontAssetPath", fontAssetPath)
        put("fontSizeSp", fontSizeSp.toDouble())
        put("textColor", textColor)
        put("fillColor", fillColor)
        put("borderColor", borderColor)
        put("borderWidth", borderWidth.toDouble())
        put("textOutlineWidth", textOutlineWidth.toDouble())
        put("textOutlineColor", textOutlineColor)
    }

    companion object {
        fun fromJson(obj: JSONObject): SpeechBalloon = SpeechBalloon(
            id = obj.optString("id", UUID.randomUUID().toString()),
            centerX = obj.optDouble("centerX", 400.0).toFloat(),
            centerY = obj.optDouble("centerY", 400.0).toFloat(),
            width = obj.optDouble("width", 360.0).toFloat().coerceAtLeast(48f),
            height = obj.optDouble("height", 220.0).toFloat().coerceAtLeast(48f),
            hasTail = obj.optBoolean("hasTail", true),
            tailTipX = obj.optDouble("tailTipX", 520.0).toFloat(),
            tailTipY = obj.optDouble("tailTipY", 570.0).toFloat(),
            text = obj.optString("text", ""),
            shape = BalloonShape.fromId(obj.optString("shape")),
            textDirection = BalloonTextDirection.fromId(obj.optString("textDirection")),
            fontName = obj.optString("fontName", "Sans-Serif Bold"),
            fontAssetPath = obj.optString("fontAssetPath", ""),
            fontSizeSp = obj.optDouble("fontSizeSp", 32.0).toFloat().coerceIn(8f, 160f),
            textColor = obj.optLong("textColor", 0xFF101218L),
            fillColor = obj.optLong("fillColor", 0xFFFFFFFFL),
            borderColor = obj.optLong("borderColor", 0xFF101218L),
            borderWidth = obj.optDouble("borderWidth", 4.0).toFloat(),
            textOutlineWidth = obj.optDouble("textOutlineWidth", 0.0).toFloat(),
            textOutlineColor = obj.optLong("textOutlineColor", 0xFFFFFFFFL)
        )
    }
}

data class MangaFontAsset(
    val name: String,
    val entryName: String,
    val base64Bytes: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("entryName", entryName)
        put("base64Bytes", base64Bytes)
    }

    companion object {
        fun fromJson(obj: JSONObject): MangaFontAsset = MangaFontAsset(
            name = obj.optString("name", "Custom Font"),
            entryName = obj.optString("entryName", "fonts/custom.ttf"),
            base64Bytes = obj.optString("base64Bytes", "")
        )
    }
}

enum class CanvasAnchor9(val row: Int, val col: Int, val labelPt: String) {
    TOP_LEFT(0, 0, "Sup. Esq."),
    TOP_CENTER(0, 1, "Topo"),
    TOP_RIGHT(0, 2, "Sup. Dir."),
    CENTER_LEFT(1, 0, "Esquerda"),
    CENTER(1, 1, "Centro"),
    CENTER_RIGHT(1, 2, "Direita"),
    BOTTOM_LEFT(2, 0, "Inf. Esq."),
    BOTTOM_CENTER(2, 1, "Base"),
    BOTTOM_RIGHT(2, 2, "Inf. Dir.");

    fun computeOffset(oldW: Int, oldH: Int, newW: Int, newH: Int): Pair<Float, Float> {
        val dx = when (col) {
            0 -> 0f
            1 -> (newW - oldW) * 0.5f
            else -> (newW - oldW).toFloat()
        }
        val dy = when (row) {
            0 -> 0f
            1 -> (newH - oldH) * 0.5f
            else -> (newH - oldH).toFloat()
        }
        return dx to dy
    }
}

enum class MangaBrushType(
    val id: String,
    val labelPt: String,
    val presetName: String
) {
    G_PEN("G_PEN", "G-Pen", "G-Pen (Mangá HQ)"),
    MARU_PEN("MARU_PEN", "Maru-Pen", "Maru-Pen (Fino)"),
    KABURA("KABURA", "Kabura", "Kabura Pen"),
    FUDE("FUDE", "Pincel Fude", "Fude Brush"),
    NON_PHOTO_BLUE("NON_PHOTO_BLUE", "Rascunho Azul", "Rascunho Azul Non-Photo"),
    HACHURA_PARALELA("HACHURA_PARALELA", "Hachura Paralela", "Hachura Paralela"),
    RETICULA_LPI("RETICULA_LPI", "Retícula Travada", "Retícula Travada (LPI)"),
    LINHAS_VELOCIDADE_PARALELA("LINHAS_VELOCIDADE_PARALELA", "Velocidade Paralela", "Linhas Velocidade Paralela"),
    LINHAS_VELOCIDADE_RADIAL("LINHAS_VELOCIDADE_RADIAL", "Velocidade Radial", "Linhas Velocidade Radial");

    companion object {
        fun fromId(raw: String?): MangaBrushType = entries.firstOrNull { it.id.equals(raw?.trim(), true) } ?: G_PEN
    }
}

data class MangaPage(
    val id: String = UUID.randomUUID().toString(),
    val pageNumber: Int = 1,
    val widthPx: Int = 2480,
    val heightPx: Int = 3508,
    val layers: List<Layer> = listOf(
        Layer(name = "Balões / Arte-Final", opacity = 1.0f),
        Layer(name = "Rascunho", opacity = 0.85f)
    ),
    val panels: List<VectorPanelFrame> = emptyList(),
    val balloons: List<SpeechBalloon> = emptyList(),
    val activeLayerIndex: Int = 0
)

data class MangaProject(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Novo Mangá",
    val projectType: ProjectType = ProjectType.MANGA,
    val pageMode: MangaPageMode = MangaPageMode.MULTI_PAGE,
    val unit: MangaUnit = MangaUnit.MM,
    val dpi: Int = 300,
    val orientation: MangaOrientation = MangaOrientation.PORTRAIT,
    val readingDirection: MangaReadingDirection = MangaReadingDirection.RTL_MANGA,
    val paperStyle: MangaPaperStyle = MangaPaperStyle.PURE_WHITE,
    val guides: MangaGuides = MangaGuides(),
    val activePageIndex: Int = 0,
    val pages: List<MangaPage> = listOf(MangaPage()),
    val embeddedFonts: List<MangaFontAsset> = emptyList(),
    val activeMangaBrush: MangaBrushType = MangaBrushType.G_PEN,
    val crispOneBitInk: Boolean = false,
    val halftoneLpi: Float = 60f,
    val hatchSpacingPx: Float = 10f,
    val speedLineCenterX: Float = 0.5f,
    val speedLineCenterY: Float = 0.5f,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val activePage: MangaPage
        get() = pages.getOrElse(activePageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))) {
            MangaPage()
        }
}
