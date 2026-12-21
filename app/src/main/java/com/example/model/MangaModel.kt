package com.example.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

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

enum class KomaShapeKind(val id: String) {
    POLYGON("POLYGON"),
    OVAL("OVAL");

    companion object {
        fun fromId(raw: String?): KomaShapeKind =
            entries.firstOrNull { it.id.equals(raw?.trim(), true) } ?: POLYGON
    }
}

enum class KomaDrawTool(val id: String, val labelPt: String) {
    RECT("RECT", "Retângulo"),
    OVAL("OVAL", "Círculo / Oval"),
    POLYGON("POLYGON", "Inclinado"),
    LASSO("LASSO", "Laço Livre")
}

/**
 * Vector Manga Panel Frame supporting arbitrary polygons, ovals, diagonal cuts, clipping & individual lock.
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
    val name: String = "Quadro",
    val isLocked: Boolean = false,
    val shapeKind: KomaShapeKind = KomaShapeKind.POLYGON,
    val zIndex: Int = 0,
    val opaqueBackground: Boolean = true
) {
    val minX: Float get() = pointsX.minOrNull() ?: 0f
    val maxX: Float get() = pointsX.maxOrNull() ?: 0f
    val minY: Float get() = pointsY.minOrNull() ?: 0f
    val maxY: Float get() = pointsY.maxOrNull() ?: 0f

    fun containsPoint(x: Float, y: Float): Boolean {
        if (shapeKind == KomaShapeKind.OVAL) {
            val rx = ((maxX - minX) * 0.5f).coerceAtLeast(1f)
            val ry = ((maxY - minY) * 0.5f).coerceAtLeast(1f)
            val cx = (minX + maxX) * 0.5f
            val cy = (minY + maxY) * 0.5f
            val nx = (x - cx) / rx
            val ny = (y - cy) / ry
            return (nx * nx + ny * ny) <= 1.0f
        }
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
                (x < (xj - xi) * (y - yi) / ((yj - yi).let { if (abs(it) < 1e-5f) 1e-5f else it }) + xi)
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
        put("isLocked", isLocked)
        put("shapeKind", shapeKind.id)
        put("zIndex", zIndex)
        put("opaqueBackground", opaqueBackground)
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
            name: String = "Quadro",
            isLocked: Boolean = false
        ): VectorPanelFrame = VectorPanelFrame(
            pointsX = listOf(left, right, right, left),
            pointsY = listOf(top, top, bottom, bottom),
            gutterX = gutterX,
            gutterY = gutterY,
            borderWidth = borderWidth,
            borderColor = borderColor,
            name = name,
            isLocked = isLocked,
            shapeKind = KomaShapeKind.POLYGON
        )

        fun oval(
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            borderWidth: Float = 5f,
            borderColor: Long = 0xFF101218L,
            name: String = "Quadro Oval",
            isLocked: Boolean = false
        ): VectorPanelFrame {
            val cx = (left + right) * 0.5f
            val cy = (top + bottom) * 0.5f
            val rx = abs(right - left) * 0.5f
            val ry = abs(bottom - top) * 0.5f
            val count = 20
            val px = ArrayList<Float>(count)
            val py = ArrayList<Float>(count)
            for (i in 0 until count) {
                val a = (2.0 * Math.PI * i) / count
                px.add(cx + (cos(a) * rx).toFloat())
                py.add(cy + (sin(a) * ry).toFloat())
            }
            return VectorPanelFrame(
                pointsX = px,
                pointsY = py,
                gutterX = 0f,
                gutterY = 0f,
                borderWidth = borderWidth,
                borderColor = borderColor,
                name = name,
                isLocked = isLocked,
                shapeKind = KomaShapeKind.OVAL
            )
        }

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
                name = obj.optString("name", "Quadro"),
                isLocked = obj.optBoolean("isLocked", false),
                shapeKind = KomaShapeKind.fromId(obj.optString("shapeKind")),
                zIndex = obj.optInt("zIndex", 0),
                opaqueBackground = obj.optBoolean("opaqueBackground", true)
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
    WHISPER("WHISPER", "Sussurro (Tracejado)"),
    BORDERLESS("BORDERLESS", "Sem Borda");

    companion object {
        fun fromId(raw: String?): BalloonShape = entries.firstOrNull { it.id.equals(raw?.trim(), true) } ?: OVAL
    }
}

enum class MangaScreentoneType(val id: String, val labelPt: String, val rustKind: Int) {
    DOTS("DOTS", "Retícula Pontos", 0),
    LINES("LINES", "Linhas Paralelas", 1),
    HALFTONE_GRADIENT("HALFTONE_GRADIENT", "Degradê Retícula", 2),
    CROSS_HATCH("CROSS_HATCH", "Hachura Cruzada", 3);

    companion object {
        fun fromId(raw: String?): MangaScreentoneType =
            entries.firstOrNull { it.id.equals(raw?.trim(), true) } ?: DOTS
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
    val textOutlineColor: Long = 0xFFFFFFFFL,
    val rotationDeg: Float = 0f,
    val tailCurveFactor: Float = 0f,
    val fontHashSha256: String = "",
    val textWarpCurvature: Float = 0f,
    val isLocked: Boolean = false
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
        put("rotationDeg", rotationDeg.toDouble())
        put("tailCurveFactor", tailCurveFactor.toDouble())
        put("fontHashSha256", fontHashSha256)
        put("textWarpCurvature", textWarpCurvature.toDouble())
        put("isLocked", isLocked)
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
            textOutlineColor = obj.optLong("textOutlineColor", 0xFFFFFFFFL),
            rotationDeg = obj.optDouble("rotationDeg", 0.0).toFloat(),
            tailCurveFactor = obj.optDouble("tailCurveFactor", 0.0).toFloat().coerceIn(-1f, 1f),
            fontHashSha256 = obj.optString("fontHashSha256", ""),
            textWarpCurvature = obj.optDouble("textWarpCurvature", 0.0).toFloat().coerceIn(-1f, 1f),
            isLocked = obj.optBoolean("isLocked", false)
        )
    }
}

/**
 * Independent loose SFX / title lettering item with 360° rotation, oval/arch warp & double outline.
 */
data class MangaLooseText(
    val id: String = UUID.randomUUID().toString(),
    val x: Float,
    val y: Float,
    val width: Float = 380f,
    val height: Float = 160f,
    val rotationDeg: Float = 0f,
    val warpCurvature: Float = 0f,
    val text: String = "DOOM!!",
    val textDirection: BalloonTextDirection = BalloonTextDirection.HORIZONTAL,
    val fontName: String = "Sans-Serif Bold",
    val fontAssetPath: String = "",
    val fontHashSha256: String = "",
    val fontSizeSp: Float = 46f,
    val textColor: Long = 0xFF101218L,
    val outlineWidth: Float = 4f,
    val outlineColor: Long = 0xFFFFFFFFL,
    val outerOutlineWidth: Float = 0f,
    val outerOutlineColor: Long = 0xFF101218L,
    val isLocked: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("x", x.toDouble())
        put("y", y.toDouble())
        put("width", width.toDouble())
        put("height", height.toDouble())
        put("rotationDeg", rotationDeg.toDouble())
        put("warpCurvature", warpCurvature.toDouble())
        put("text", text)
        put("textDirection", textDirection.id)
        put("fontName", fontName)
        put("fontAssetPath", fontAssetPath)
        put("fontHashSha256", fontHashSha256)
        put("fontSizeSp", fontSizeSp.toDouble())
        put("textColor", textColor)
        put("outlineWidth", outlineWidth.toDouble())
        put("outlineColor", outlineColor)
        put("outerOutlineWidth", outerOutlineWidth.toDouble())
        put("outerOutlineColor", outerOutlineColor)
        put("isLocked", isLocked)
    }

    companion object {
        fun fromJson(obj: JSONObject): MangaLooseText = MangaLooseText(
            id = obj.optString("id", UUID.randomUUID().toString()),
            x = obj.optDouble("x", 400.0).toFloat(),
            y = obj.optDouble("y", 400.0).toFloat(),
            width = obj.optDouble("width", 380.0).toFloat().coerceAtLeast(48f),
            height = obj.optDouble("height", 160.0).toFloat().coerceAtLeast(48f),
            rotationDeg = obj.optDouble("rotationDeg", 0.0).toFloat(),
            warpCurvature = obj.optDouble("warpCurvature", 0.0).toFloat().coerceIn(-1f, 1f),
            text = obj.optString("text", "SFX"),
            textDirection = BalloonTextDirection.fromId(obj.optString("textDirection")),
            fontName = obj.optString("fontName", "Sans-Serif Bold"),
            fontAssetPath = obj.optString("fontAssetPath", ""),
            fontHashSha256 = obj.optString("fontHashSha256", ""),
            fontSizeSp = obj.optDouble("fontSizeSp", 46.0).toFloat().coerceIn(10f, 180f),
            textColor = obj.optLong("textColor", 0xFF101218L),
            outlineWidth = obj.optDouble("outlineWidth", 4.0).toFloat().coerceAtLeast(0f),
            outlineColor = obj.optLong("outlineColor", 0xFFFFFFFFL),
            outerOutlineWidth = obj.optDouble("outerOutlineWidth", 0.0).toFloat().coerceAtLeast(0f),
            outerOutlineColor = obj.optLong("outerOutlineColor", 0xFF101218L),
            isLocked = obj.optBoolean("isLocked", false)
        )
    }
}

/**
 * 26 Clip Studio Paint Blend Modes strictly isolated to Manga Studio Mode.
 */
enum class MangaBlendMode(val id: String, val labelPt: String, val rustBlendId: Int) {
    NORMAL("NORMAL", "Normal", 0),
    DARKEN("DARKEN", "Escurecer", 1),
    MULTIPLY("MULTIPLY", "Multiplicar", 2),
    COLOR_BURN("COLOR_BURN", "Superexp. Cor", 3),
    LINEAR_BURN("LINEAR_BURN", "Queima Linear", 4),
    SUBTRACT("SUBTRACT", "Subtrair", 5),
    LIGHTEN("LIGHTEN", "Clarear", 6),
    SCREEN("SCREEN", "Tela (Divisão)", 7),
    COLOR_DODGE("COLOR_DODGE", "Subexp. Cor", 8),
    GLOW_DODGE("GLOW_DODGE", "Subexp. Brilho", 9),
    ADD("ADD", "Adicionar", 10),
    ADD_GLOW("ADD_GLOW", "Adicionar (Brilho)", 11),
    OVERLAY("OVERLAY", "Sobrepor", 12),
    SOFT_LIGHT("SOFT_LIGHT", "Luz Suave", 13),
    HARD_LIGHT("HARD_LIGHT", "Luz Dura", 14),
    DIFFERENCE("DIFFERENCE", "Diferença", 15),
    VIVID_LIGHT("VIVID_LIGHT", "Luz Vívida", 16),
    LINEAR_LIGHT("LINEAR_LIGHT", "Luz Linear", 17),
    PIN_LIGHT("PIN_LIGHT", "Luz Direta", 18),
    HARD_MIX("HARD_MIX", "Mistura Sólida", 19),
    EXCLUSION("EXCLUSION", "Exclusão", 20),
    DIVIDE("DIVIDE", "Dividir", 21),
    HUE("HUE", "Matiz", 22),
    SATURATION("SATURATION", "Saturação", 23),
    COLOR("COLOR", "Cor", 24),
    LUMINOSITY("LUMINOSITY", "Luminosidade", 25);

    companion object {
        fun fromId(raw: String?): MangaBlendMode =
            entries.firstOrNull { it.id.equals(raw?.trim(), true) } ?: NORMAL

        fun fromLayerBlendEffect(effect: LayerBlendEffect): MangaBlendMode = when (effect) {
            LayerBlendEffect.MULTIPLY -> MULTIPLY
            LayerBlendEffect.SCREEN -> SCREEN
            LayerBlendEffect.ADD -> ADD
            else -> NORMAL
        }
    }
}

enum class MangaKvmMode(val id: String, val shortLabel: String, val labelPt: String) {
    NORMAL("NORMAL", "N", "Normal"),
    MASK("MASK", "M", "Máscara (Clip Abaixo)"),
    BLUR("BLUR", "B", "Desfoque (Blur)");

    companion object {
        fun fromId(raw: String?): MangaKvmMode =
            entries.firstOrNull { it.id.equals(raw?.trim(), true) } ?: NORMAL
    }
}

data class MangaLayerExtras(
    val layerId: String,
    val isFolder: Boolean = false,
    val parentFolderId: String? = null,
    val isExpanded: Boolean = true,
    val ownerPanelId: String? = null,
    val blendMode: MangaBlendMode = MangaBlendMode.NORMAL,
    val kvmMode: MangaKvmMode = MangaKvmMode.NORMAL,
    val blurRadiusPx: Float = 8f,
    val hueDeg: Float = 0f,
    val satDelta: Float = 0f,
    val lumDelta: Float = 0f
) {
    fun hasTonalOrBlurEffect(): Boolean =
        kvmMode == MangaKvmMode.BLUR ||
            abs(hueDeg) > 0.5f ||
            abs(satDelta) > 0.5f ||
            abs(lumDelta) > 0.5f

    fun toJson(): JSONObject = JSONObject().apply {
        put("layerId", layerId)
        put("isFolder", isFolder)
        put("parentFolderId", parentFolderId ?: "")
        put("isExpanded", isExpanded)
        put("ownerPanelId", ownerPanelId ?: "")
        put("blendMode", blendMode.id)
        put("kvmMode", kvmMode.id)
        put("blurRadiusPx", blurRadiusPx.toDouble())
        put("hueDeg", hueDeg.toDouble())
        put("satDelta", satDelta.toDouble())
        put("lumDelta", lumDelta.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject): MangaLayerExtras = MangaLayerExtras(
            layerId = obj.optString("layerId", ""),
            isFolder = obj.optBoolean("isFolder", false),
            parentFolderId = obj.optString("parentFolderId", "").ifBlank { null },
            isExpanded = obj.optBoolean("isExpanded", true),
            ownerPanelId = obj.optString("ownerPanelId", "").ifBlank { null },
            blendMode = MangaBlendMode.fromId(obj.optString("blendMode")),
            kvmMode = MangaKvmMode.fromId(obj.optString("kvmMode")),
            blurRadiusPx = obj.optDouble("blurRadiusPx", 8.0).toFloat().coerceIn(0f, 32f),
            hueDeg = obj.optDouble("hueDeg", 0.0).toFloat().coerceIn(-180f, 180f),
            satDelta = obj.optDouble("satDelta", 0.0).toFloat().coerceIn(-100f, 100f),
            lumDelta = obj.optDouble("lumDelta", 0.0).toFloat().coerceIn(-100f, 100f)
        )
    }
}

data class MangaFontAsset(
    val name: String,
    val entryName: String,
    val base64Bytes: String = "",
    val sha256: String = "",
    val sourceUri: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("entryName", entryName)
        put("base64Bytes", base64Bytes)
        put("sha256", sha256)
        put("sourceUri", sourceUri)
    }

    companion object {
        fun fromJson(obj: JSONObject): MangaFontAsset = MangaFontAsset(
            name = obj.optString("name", "Custom Font"),
            entryName = obj.optString("entryName", "fonts/custom.ttf"),
            base64Bytes = obj.optString("base64Bytes", ""),
            sha256 = obj.optString("sha256", ""),
            sourceUri = obj.optString("sourceUri", "")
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
    val activeLayerIndex: Int = 0,
    val looseTexts: List<MangaLooseText> = emptyList(),
    val layerExtras: Map<String, MangaLayerExtras> = emptyMap()
) {
    fun extrasFor(layerId: String): MangaLayerExtras =
        layerExtras[layerId] ?: MangaLayerExtras(layerId = layerId)
}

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
    val paperBackground: CanvasBackgroundSettings? = null,
    val activePageIndex: Int = 0,
    val pages: List<MangaPage> = listOf(MangaPage()),
    val embeddedFonts: List<MangaFontAsset> = emptyList(),
    val activeMangaBrush: MangaBrushType = MangaBrushType.G_PEN,
    val crispOneBitInk: Boolean = false,
    val halftoneLpi: Float = 60f,
    val hatchSpacingPx: Float = 10f,
    val speedLineCenterX: Float = 0.5f,
    val speedLineCenterY: Float = 0.5f,
    val stabilizerLevel: Int = 4,
    val screentoneType: MangaScreentoneType = MangaScreentoneType.DOTS,
    val screentoneDensity: Float = 0.45f,
    val screentoneAngleDeg: Float = 45f,
    val screentoneIntensity: Float = 0.85f,
    val speedLineCount: Int = 36,
    val speedLineThicknessPx: Float = 3.2f,
    val speedLineIntensity: Float = 0.85f,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val activePage: MangaPage
        get() = pages.getOrElse(activePageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))) {
            MangaPage()
        }

    fun effectivePaperBackground(): CanvasBackgroundSettings =
        paperBackground ?: CanvasBackgroundSettings(
            style = CanvasBackgroundStyle.SOLIDO,
            primaryColor = paperStyle.paperArgb,
            secondaryColor = paperStyle.paperArgb
        )
}
