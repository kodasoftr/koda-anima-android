package com.example.model

import org.json.JSONObject

/**
 * Rendering engine kinds modeled after Krita's paintop presets.
 * Enables both the 12 native Krita presets and user-imported .kpp/.bundle brushes
 * to render identically across Host and Visitor devices.
 */
enum class KritaBrushEngineKind {
    PIXEL_ROUND_SIZE,    // Basic-5 Size (smooth variable pressure size)
    PIXEL_OPACITY,       // Basic-2 Opacity (pressure opacity glaze)
    INK_GPEN,            // Ink-3 G-Pen (tapered comic/anime ink)
    INK_ROUGH,           // Ink-4 Pen Rough (textured organic ink)
    PENCIL_GRAPHITE,     // Pencil-2B (textured graphite grain)
    CHARCOAL_SOFT,       // Charcoal Rock Soft (granular velvety charcoal)
    MARKER_CHISEL,       // Marker Chisel (angled translucent flat nib)
    BRISTLE_DRY,         // Dry Bristles (multi-bristle painterly strokes)
    BRISTLE_GLAZE,       // Bristles Glaze (layered wet-flat painting)
    CHALK_GRAINY,        // Chalk Grainy (porous pastel/chalk texture)
    AIRBRUSH_SOFT,       // Airbrush Soft (soft spray gradient)
    BLENDER_WET_SOFT     // Blender / Wet Soft (soft low-hardness blending halo)
}

/**
 * Portable brush parameters carried inside DrawingStroke.customBrushParams
 * so imported Krita brushes render with identical quality on LAN collaborators.
 */
data class BrushDynamicParams(
    val engineKind: KritaBrushEngineKind = KritaBrushEngineKind.PIXEL_ROUND_SIZE,
    val hardness: Float = 0.85f,       // 0.05..1.0
    val spacing: Float = 0.12f,        // 0.02..1.0
    val flow: Float = 1.0f,            // 0.05..1.0
    val grainAmount: Float = 0.0f,     // 0.0..1.0
    val bristleCount: Int = 5,         // 3..9
    val taperStrength: Float = 0.0f,   // 0.0..1.0
    val sizeScale: Float = 1.0f,       // 0.4..2.0
    val opacityScale: Float = 1.0f,    // 0.1..1.0
    val aspectRatio: Float = 1.0f,     // 0.08..1.0 (Krita MaskGenerator ratio / tip H:W)
    val angleDeg: Float = 0.0f,        // -180..180 deg
    val scatter: Float = 0.0f,         // 0.0..2.0
    val angularJitter: Float = 0.0f,   // 0.0..1.0
    val followStrokeAngle: Boolean = false,
    val smudgeRate: Float = 0.0f,      // 0.0..1.0 (colorsmudge/wet blend)
    val spikes: Int = 2,               // 2..12 (Krita MaskGenerator spikes)
    val shapeKind: String = "circle",  // "circle", "rect", "gauss", "soft", "predefined"
    val tipStampBase64: String? = null, // Compact 40x40 PNG alpha mask from .gbr/.gih/.png
    // 2 Colors per brush (Krita ColorSource / gradient / edge / alternating)
    val dualColorEnabled: Boolean = false,
    val secondaryColor: Long = 0xFFFFFFFFL,
    val secondaryColorMix: Float = 0.5f,   // 0.05..1.0
    val dualColorMode: String = "gradient", // "gradient", "edge", "alternating"
    // Internal special dots / speckles ("pontinhos especiais dentro do brush")
    val innerDotsEnabled: Boolean = false,
    val innerDotsDensity: Float = 0.45f,   // 0.1..1.0
    val innerDotsSize: Float = 0.22f,      // 0.08..0.6
    val innerDotsUseSecondaryColor: Boolean = true,
    // Multiple formats / shapes inside the same brush (Krita Masked/Dual brush)
    val dualShapeEnabled: Boolean = false,
    val secondaryShapeKind: String = "circle", // "circle", "rect", "gauss", "predefined"
    val secondaryTipStampBase64: String? = null,
    val dualShapeScale: Float = 0.68f,         // 0.2..1.5
    val dualShapeBlendMode: String = "combine", // "combine", "mask"
    // Peaches painterly color jitter (per-dab HSV jitter + paper grain)
    val hueJitter: Float = 0.0f,               // 0.0..1.0
    val satJitter: Float = 0.0f,               // 0.0..1.0
    val valJitter: Float = 0.0f,               // 0.0..1.0
    // 6 Custom Studio Brushes ("lorico", "tratico", "goiaba", "araca", "troinha", "bob")
    val customBrushStyle: String = "",
    // Goiaba cutout
    val biteSize: Float = 0.42f,
    // Araçá temporal watercolor (softens/bleeds & shifts color 3s after stroke completion)
    val watercolorColorShift: Float = 0.35f,
    val watercolorBlurBleed: Float = 0.55f,
    val watercolorAutoDots: Boolean = true,
    val watercolorShapeIndex: Int = 0,         // 0..7 (8 watercolor formats)
    val watercolorSettled: Boolean = false,
    // Troinha multi-color (2..5) + dice randomizer
    val multiColors: List<Long> = listOf(0xFFFF3366L, 0xFF00E5FFL),
    val multiColorMix: Float = 0.55f,
    val troinhaDiceSeed: Long = 0L,
    val troinhaMixedMechanics: String = "",
    // Bob scenery (10 shapes)
    val sceneryShapeIndex: Int = 0,            // 0..9 (10 scenery shapes)
    val sceneryBlur: Float = 0.25f,
    val sceneryParticles: Float = 0.45f
) {
    fun hasCustomKritaShapeOrTip(): Boolean {
        return customBrushStyle.isNotBlank() ||
            !tipStampBase64.isNullOrBlank() ||
            scatter > 0.02f ||
            aspectRatio < 0.94f ||
            kotlin.math.abs(angleDeg) > 1.0f ||
            followStrokeAngle ||
            angularJitter > 0.03f ||
            spikes > 2 ||
            shapeKind == "rect" ||
            shapeKind == "gauss" ||
            dualColorEnabled ||
            innerDotsEnabled ||
            dualShapeEnabled ||
            hueJitter > 0.01f ||
            satJitter > 0.01f ||
            valJitter > 0.01f ||
            !secondaryTipStampBase64.isNullOrBlank()
    }

    fun toCompactJson(): String = JSONObject().apply {
        put("eng", engineKind.name)
        put("hard", hardness.toDouble())
        put("spac", spacing.toDouble())
        put("flow", flow.toDouble())
        put("grain", grainAmount.toDouble())
        put("bris", bristleCount)
        put("taper", taperStrength.toDouble())
        put("sSc", sizeScale.toDouble())
        put("oSc", opacityScale.toDouble())
        if (aspectRatio < 0.99f) put("asp", aspectRatio.toDouble())
        if (kotlin.math.abs(angleDeg) > 0.05f) put("ang", angleDeg.toDouble())
        if (scatter > 0.005f) put("scat", scatter.toDouble())
        if (angularJitter > 0.005f) put("aj", angularJitter.toDouble())
        if (followStrokeAngle) put("fAng", true)
        if (smudgeRate > 0.005f) put("smud", smudgeRate.toDouble())
        if (spikes != 2) put("spk", spikes)
        if (shapeKind != "circle") put("shp", shapeKind)
        if (!tipStampBase64.isNullOrBlank()) put("tip", tipStampBase64)
        if (dualColorEnabled) {
            put("dcOn", true)
            put("dcCol", secondaryColor)
            put("dcMix", secondaryColorMix.toDouble())
            if (dualColorMode != "gradient") put("dcMod", dualColorMode)
        }
        if (innerDotsEnabled) {
            put("idOn", true)
            put("idDen", innerDotsDensity.toDouble())
            put("idSz", innerDotsSize.toDouble())
            if (!innerDotsUseSecondaryColor) put("idSec", false)
        }
        if (dualShapeEnabled) {
            put("dsOn", true)
            if (secondaryShapeKind != "circle") put("dsShp", secondaryShapeKind)
            if (!secondaryTipStampBase64.isNullOrBlank()) put("dsTip", secondaryTipStampBase64)
            put("dsSc", dualShapeScale.toDouble())
            if (dualShapeBlendMode != "combine") put("dsMod", dualShapeBlendMode)
        }
        if (hueJitter > 0.005f) put("hj", hueJitter.toDouble())
        if (satJitter > 0.005f) put("sj", satJitter.toDouble())
        if (valJitter > 0.005f) put("vj", valJitter.toDouble())
        if (customBrushStyle.isNotBlank()) {
            put("cSty", customBrushStyle)
            put("bite", biteSize.toDouble())
            put("wcCs", watercolorColorShift.toDouble())
            put("wcBb", watercolorBlurBleed.toDouble())
            put("wcDots", watercolorAutoDots)
            put("wcShp", watercolorShapeIndex)
            if (watercolorSettled) put("wcSet", true)
            val mcArr = org.json.JSONArray()
            multiColors.take(5).forEach { mcArr.put(it) }
            put("mc", mcArr)
            put("mcMix", multiColorMix.toDouble())
            if (troinhaDiceSeed != 0L) put("tSeed", troinhaDiceSeed)
            if (troinhaMixedMechanics.isNotBlank()) put("tMech", troinhaMixedMechanics)
            put("scShp", sceneryShapeIndex)
            put("scBl", sceneryBlur.toDouble())
            put("scPt", sceneryParticles.toDouble())
        }
    }.toString()

    companion object {
        fun fromJsonOrNull(jsonStr: String?): BrushDynamicParams? {
            if (jsonStr.isNullOrBlank()) return null
            return try {
                val obj = JSONObject(jsonStr)
                val engName = obj.optString("eng", KritaBrushEngineKind.PIXEL_ROUND_SIZE.name)
                val engine = try {
                    KritaBrushEngineKind.valueOf(engName)
                } catch (_: Exception) {
                    KritaBrushEngineKind.PIXEL_ROUND_SIZE
                }
                val mcList = ArrayList<Long>()
                val mcArr = obj.optJSONArray("mc")
                if (mcArr != null) {
                    for (i in 0 until mcArr.length().coerceAtMost(5)) {
                        mcList.add(mcArr.optLong(i, 0xFFFF3366L))
                    }
                }
                BrushDynamicParams(
                    engineKind = engine,
                    hardness = obj.optDouble("hard", 0.85).toFloat().coerceIn(0.05f, 1.0f),
                    spacing = obj.optDouble("spac", 0.12).toFloat().coerceIn(0.02f, 1.0f),
                    flow = obj.optDouble("flow", 1.0).toFloat().coerceIn(0.05f, 1.0f),
                    grainAmount = obj.optDouble("grain", 0.0).toFloat().coerceIn(0f, 1f),
                    bristleCount = obj.optInt("bris", 5).coerceIn(3, 9),
                    taperStrength = obj.optDouble("taper", 0.0).toFloat().coerceIn(0f, 1f),
                    sizeScale = obj.optDouble("sSc", 1.0).toFloat().coerceIn(0.3f, 2.5f),
                    opacityScale = obj.optDouble("oSc", 1.0).toFloat().coerceIn(0.1f, 1.0f),
                    aspectRatio = obj.optDouble("asp", 1.0).toFloat().coerceIn(0.08f, 1.0f),
                    angleDeg = obj.optDouble("ang", 0.0).toFloat().coerceIn(-180f, 180f),
                    scatter = obj.optDouble("scat", 0.0).toFloat().coerceIn(0f, 2.0f),
                    angularJitter = obj.optDouble("aj", 0.0).toFloat().coerceIn(0f, 1.0f),
                    followStrokeAngle = obj.optBoolean("fAng", false),
                    smudgeRate = obj.optDouble("smud", 0.0).toFloat().coerceIn(0f, 1.0f),
                    spikes = obj.optInt("spk", 2).coerceIn(2, 12),
                    shapeKind = obj.optString("shp", "circle").ifBlank { "circle" },
                    tipStampBase64 = if (obj.has("tip") && !obj.isNull("tip")) {
                        obj.optString("tip", "").ifBlank { null }
                    } else null,
                    dualColorEnabled = obj.optBoolean("dcOn", false),
                    secondaryColor = obj.optLong("dcCol", 0xFFFFFFFFL),
                    secondaryColorMix = obj.optDouble("dcMix", 0.5).toFloat().coerceIn(0.05f, 1.0f),
                    dualColorMode = obj.optString("dcMod", "gradient").ifBlank { "gradient" },
                    innerDotsEnabled = obj.optBoolean("idOn", false),
                    innerDotsDensity = obj.optDouble("idDen", 0.45).toFloat().coerceIn(0.1f, 1.0f),
                    innerDotsSize = obj.optDouble("idSz", 0.22).toFloat().coerceIn(0.08f, 0.6f),
                    innerDotsUseSecondaryColor = obj.optBoolean("idSec", true),
                    dualShapeEnabled = obj.optBoolean("dsOn", false),
                    secondaryShapeKind = obj.optString("dsShp", "circle").ifBlank { "circle" },
                    secondaryTipStampBase64 = if (obj.has("dsTip") && !obj.isNull("dsTip")) {
                        obj.optString("dsTip", "").ifBlank { null }
                    } else null,
                    dualShapeScale = obj.optDouble("dsSc", 0.68).toFloat().coerceIn(0.2f, 1.5f),
                    dualShapeBlendMode = obj.optString("dsMod", "combine").ifBlank { "combine" },
                    hueJitter = obj.optDouble("hj", 0.0).toFloat().coerceIn(0f, 1f),
                    satJitter = obj.optDouble("sj", 0.0).toFloat().coerceIn(0f, 1f),
                    valJitter = obj.optDouble("vj", 0.0).toFloat().coerceIn(0f, 1f),
                    customBrushStyle = obj.optString("cSty", ""),
                    biteSize = obj.optDouble("bite", 0.42).toFloat().coerceIn(0.15f, 0.78f),
                    watercolorColorShift = obj.optDouble("wcCs", 0.35).toFloat().coerceIn(0f, 1f),
                    watercolorBlurBleed = obj.optDouble("wcBb", 0.55).toFloat().coerceIn(0f, 1f),
                    watercolorAutoDots = obj.optBoolean("wcDots", true),
                    watercolorShapeIndex = obj.optInt("wcShp", 0).coerceIn(0, 7),
                    watercolorSettled = obj.optBoolean("wcSet", false),
                    multiColors = if (mcList.size >= 2) mcList else listOf(0xFFFF3366L, 0xFF00E5FFL),
                    multiColorMix = obj.optDouble("mcMix", 0.55).toFloat().coerceIn(0f, 1f),
                    troinhaDiceSeed = obj.optLong("tSeed", 0L),
                    troinhaMixedMechanics = obj.optString("tMech", ""),
                    sceneryShapeIndex = obj.optInt("scShp", 0).coerceIn(0, 9),
                    sceneryBlur = obj.optDouble("scBl", 0.25).toFloat().coerceIn(0f, 1f),
                    sceneryParticles = obj.optDouble("scPt", 0.45).toFloat().coerceIn(0f, 1f)
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

/**
 * 12 Most-Used Krita Brush Presets (native) + Peaches Painterly presets + support for .kpp / .bundle imported presets.
 */
data class BrushPreset(
    val id: Int,
    val namePt: String,
    val shortLabel: String,
    val defaultSize: Float,
    val defaultOpacity: Float,
    val toolType: ToolType = ToolType.PEN,
    val textureNamePt: String,
    val textureSymbol: String,
    val descriptionPt: String,
    val engineKind: KritaBrushEngineKind = KritaBrushEngineKind.PIXEL_ROUND_SIZE,
    val dynamicParams: BrushDynamicParams = BrushDynamicParams(engineKind = engineKind),
    val isImportedKrita: Boolean = false,
    val kritaPaintOpId: String = "paintbrush",
    val iconBase64: String? = null,
    val isBundleBrush: Boolean = false,
    val bundleName: String = ""
) {
    companion object {
        val ALL_12_PRESETS = listOf(
            BrushPreset(
                id = 1,
                namePt = "b) Basic-5 Size",
                shortLabel = "Basic-5",
                defaultSize = 7f,
                defaultOpacity = 1.0f,
                toolType = ToolType.PEN,
                textureNamePt = "Krita Basic-5 (Tamanho/Pressão)",
                textureSymbol = "●",
                descriptionPt = "Pincel redondo clássico do Krita com controle suave de espessura por pressão.",
                engineKind = KritaBrushEngineKind.PIXEL_ROUND_SIZE,
                dynamicParams = BrushDynamicParams(
                    engineKind = KritaBrushEngineKind.PIXEL_ROUND_SIZE,
                    hardness = 0.92f,
                    spacing = 0.08f,
                    flow = 1.0f,
                    taperStrength = 0.12f
                )
            ),
            BrushPreset(
                id = 2,
                namePt = "b) Basic-2 Opacity",
                shortLabel = "Basic-2",
                defaultSize = 14f,
                defaultOpacity = 0.78f,
                toolType = ToolType.BRUSH,
                textureNamePt = "Krita Basic-2 (Fluxo/Opacidade)",
                textureSymbol = "◐",
                descriptionPt = "Pintura em camadas suaves com variação dinâmica de opacidade por pressão.",
                engineKind = KritaBrushEngineKind.PIXEL_OPACITY,
                dynamicParams = BrushDynamicParams(
                    engineKind = KritaBrushEngineKind.PIXEL_OPACITY,
                    hardness = 0.72f,
                    spacing = 0.10f,
                    flow = 0.70f,
                    opacityScale = 0.85f
                )
            ),
            BrushPreset(
                id = 3,
                namePt = "g) Ink-3 G-Pen",
                shortLabel = "G-Pen",
                defaultSize = 6f,
                defaultOpacity = 1.0f,
                toolType = ToolType.PEN,
                textureNamePt = "Krita Ink-3 G-Pen (Arte-Final)",
                textureSymbol = "✒",
                descriptionPt = "Bico de pena japonês do Krita com pontas afiadas e alta nitidez para lineart.",
                engineKind = KritaBrushEngineKind.INK_GPEN,
                dynamicParams = BrushDynamicParams(
                    engineKind = KritaBrushEngineKind.INK_GPEN,
                    hardness = 1.0f,
                    spacing = 0.06f,
                    flow = 1.0f,
                    taperStrength = 0.75f
                )
            ),
            BrushPreset(
                id = 4,
                namePt = "g) Ink-4 Pen Rough",
                shortLabel = "Ink Rough",
                defaultSize = 6.5f,
                defaultOpacity = 1.0f,
                toolType = ToolType.PEN,
                textureNamePt = "Krita Ink-4 Rough (Nanquim Orgânico)",
                textureSymbol = "〰",
                descriptionPt = "Caneta nanquim com borda levemente texturizada de papel para estilo HQs.",
                engineKind = KritaBrushEngineKind.INK_ROUGH,
                dynamicParams = BrushDynamicParams(
                    engineKind = KritaBrushEngineKind.INK_ROUGH,
                    hardness = 0.90f,
                    spacing = 0.09f,
                    flow = 0.96f,
                    grainAmount = 0.35f,
                    taperStrength = 0.35f
                )
            ),
            BrushPreset(
                id = 5,
                namePt = "d) Pencil-2B",
                shortLabel = "Pencil-2B",
                defaultSize = 4.5f,
                defaultOpacity = 0.88f,
                toolType = ToolType.PENCIL,
                textureNamePt = "Krita Pencil-2B (Grafite Realista)",
                textureSymbol = "✏",
                descriptionPt = "Lápis grafite 2B do Krita com grão natural para rascunho e animatic.",
                engineKind = KritaBrushEngineKind.PENCIL_GRAPHITE,
                dynamicParams = BrushDynamicParams(
                    engineKind = KritaBrushEngineKind.PENCIL_GRAPHITE,
                    hardness = 0.68f,
                    spacing = 0.12f,
                    flow = 0.82f,
                    grainAmount = 0.55f
                )
            ),
            BrushPreset(
                id = 6,
                namePt = "e) Charcoal Rock Soft",
                shortLabel = "Charcoal",
                defaultSize = 16f,
                defaultOpacity = 0.86f,
                toolType = ToolType.BRUSH,
                textureNamePt = "Krita Charcoal Rock Soft (Carvão)",
                textureSymbol = "▓",
                descriptionPt = "Carvão mineral macio com textura porosa rica para sombreamento e cenários.",
                engineKind = KritaBrushEngineKind.CHARCOAL_SOFT,
                dynamicParams = BrushDynamicParams(
                    engineKind = KritaBrushEngineKind.CHARCOAL_SOFT,
                    hardness = 0.50f,
                    spacing = 0.14f,
                    flow = 0.84f,
                    grainAmount = 0.72f
                )
            ),
            BrushPreset(
                id = 7,
                namePt = "f) Marker Chisel",
                shortLabel = "Marker",
                defaultSize = 18f,
                defaultOpacity = 0.65f,
                toolType = ToolType.BRUSH,
                textureNamePt = "Krita Marker Chisel (Chanfrado)",
                textureSymbol = "▰",
                descriptionPt = "Marcador chanfrado translúcido estilo Copic para bloqueio de sombras e luzes.",
                engineKind = KritaBrushEngineKind.MARKER_CHISEL,
                dynamicParams = BrushDynamicParams(
                    engineKind = KritaBrushEngineKind.MARKER_CHISEL,
                    hardness = 0.90f,
                    spacing = 0.08f,
                    flow = 0.65f
                )
            ),
            BrushPreset(
                id = 8,
                namePt = "f) Dry Bristles",
                shortLabel = "Dry Brist.",
                defaultSize = 20f,
                defaultOpacity = 0.90f,
                toolType = ToolType.BRUSH,
                textureNamePt = "Pincel Cerdas Secas (Pintura)",
                textureSymbol = "≣",
                descriptionPt = "Pincel de cerdas secas orgânicas com falha de pigmento para pintura tradicional.",
                engineKind = KritaBrushEngineKind.BRISTLE_DRY,
                dynamicParams = BrushDynamicParams(
                    engineKind = KritaBrushEngineKind.BRISTLE_DRY,
                    hardness = 0.80f,
                    spacing = 0.08f,
                    flow = 0.88f,
                    bristleCount = 9,
                    grainAmount = 0.35f,
                    taperStrength = 0.35f
                )
            ),
            BrushPreset(
                id = 9,
                namePt = "f) Bristles Glaze",
                shortLabel = "Glaze",
                defaultSize = 22f,
                defaultOpacity = 0.72f,
                toolType = ToolType.BRUSH,
                textureNamePt = "Veladura Plana Suave",
                textureSymbol = "▀",
                descriptionPt = "Pincelada larga, sedosa e translúcida sem emendas para fundos e pintura atmosférica.",
                engineKind = KritaBrushEngineKind.BRISTLE_GLAZE,
                dynamicParams = BrushDynamicParams(
                    engineKind = KritaBrushEngineKind.BRISTLE_GLAZE,
                    hardness = 0.72f,
                    spacing = 0.08f,
                    flow = 0.72f,
                    bristleCount = 7
                )
            ),
            BrushPreset(
                id = 10,
                namePt = "e) Chalk Grainy",
                shortLabel = "Chalk",
                defaultSize = 15f,
                defaultOpacity = 0.84f,
                toolType = ToolType.BRUSH,
                textureNamePt = "Giz Pastel Texturizado",
                textureSymbol = "▒",
                descriptionPt = "Giz pastel cremoso com granulação orgânica de papel para sombreamento rico.",
                engineKind = KritaBrushEngineKind.CHALK_GRAINY,
                dynamicParams = BrushDynamicParams(
                    engineKind = KritaBrushEngineKind.CHALK_GRAINY,
                    hardness = 0.62f,
                    spacing = 0.09f,
                    flow = 0.82f,
                    grainAmount = 0.78f
                )
            ),
            BrushPreset(
                id = 11,
                namePt = "a) Airbrush Soft",
                shortLabel = "Airbrush",
                defaultSize = 32f,
                defaultOpacity = 0.42f,
                toolType = ToolType.BRUSH,
                textureNamePt = "Aerógrafo Suave Gaussiano",
                textureSymbol = "∴",
                descriptionPt = "Aerógrafo aveludado contínuo para gradientes, brilho luminoso e sombras difusas.",
                engineKind = KritaBrushEngineKind.AIRBRUSH_SOFT,
                dynamicParams = BrushDynamicParams(
                    engineKind = KritaBrushEngineKind.AIRBRUSH_SOFT,
                    hardness = 0.14f,
                    spacing = 0.07f,
                    flow = 0.45f
                )
            ),
            BrushPreset(
                id = 12,
                namePt = "k) Wet Soft Aquarela",
                shortLabel = "Wet Soft",
                defaultSize = 24f,
                defaultOpacity = 0.56f,
                toolType = ToolType.BRUSH,
                textureNamePt = "Pincel Úmido Aquarelado",
                textureSymbol = "◈",
                descriptionPt = "Pincel úmido suave com borda orgânica aquarelada e transição cremosa de tons.",
                engineKind = KritaBrushEngineKind.BLENDER_WET_SOFT,
                dynamicParams = BrushDynamicParams(
                    engineKind = KritaBrushEngineKind.BLENDER_WET_SOFT,
                    hardness = 0.24f,
                    spacing = 0.07f,
                    flow = 0.58f,
                    opacityScale = 0.76f
                )
            )
        )

        val PEACHES_PAINTERLY_PRESETS = listOf(
            BrushPreset(
                id = 13,
                namePt = "p) Peaches Color Jitter",
                shortLabel = "Peaches Jitter",
                defaultSize = 24f,
                defaultOpacity = 0.88f,
                toolType = ToolType.BRUSH,
                textureNamePt = "Peaches Painterly (HSV Jitter + Grão)",
                textureSymbol = "✿",
                descriptionPt = "Pincel estilo Peaches com variação orgânica de matiz/saturação e textura pictórica.",
                engineKind = KritaBrushEngineKind.PIXEL_ROUND_SIZE,
                dynamicParams = BrushDynamicParams(
                    engineKind = KritaBrushEngineKind.PIXEL_ROUND_SIZE,
                    hardness = 0.72f,
                    spacing = 0.14f,
                    flow = 0.88f,
                    grainAmount = 0.52f,
                    aspectRatio = 0.68f,
                    followStrokeAngle = true,
                    angularJitter = 0.18f,
                    hueJitter = 0.08f,
                    satJitter = 0.18f,
                    valJitter = 0.16f
                )
            ),
            BrushPreset(
                id = 14,
                namePt = "p) Peaches Texture Grain",
                shortLabel = "Peaches Grain",
                defaultSize = 20f,
                defaultOpacity = 0.84f,
                toolType = ToolType.BRUSH,
                textureNamePt = "Peaches Textura Papel (Grão Suave)",
                textureSymbol = "▒",
                descriptionPt = "Pincel texturizado estilo Peaches para blocos orgânicos e folhagens pictóricas.",
                engineKind = KritaBrushEngineKind.CHALK_GRAINY,
                dynamicParams = BrushDynamicParams(
                    engineKind = KritaBrushEngineKind.CHALK_GRAINY,
                    hardness = 0.65f,
                    spacing = 0.12f,
                    flow = 0.82f,
                    grainAmount = 0.68f,
                    scatter = 0.22f,
                    angularJitter = 0.35f,
                    hueJitter = 0.05f,
                    satJitter = 0.12f,
                    valJitter = 0.18f
                )
            )
        )

        val CUSTOM_STUDIO_6_PRESETS = listOf(
            BrushPreset(
                id = 15,
                namePt = "k) Pincel Lorico",
                shortLabel = "Lorico",
                defaultSize = 18f,
                defaultOpacity = 0.94f,
                toolType = ToolType.BRUSH,
                textureNamePt = "Retângulo Irregular + Pontilhado",
                textureSymbol = "▥",
                descriptionPt = "Pincel retangular com bordas orgânicas irregulares e textura pontilhada interna.",
                engineKind = KritaBrushEngineKind.PIXEL_ROUND_SIZE,
                dynamicParams = BrushDynamicParams(
                    engineKind = KritaBrushEngineKind.PIXEL_ROUND_SIZE,
                    hardness = 0.86f,
                    spacing = 0.14f,
                    flow = 0.94f,
                    shapeKind = "rect",
                    followStrokeAngle = true,
                    innerDotsEnabled = true,
                    innerDotsDensity = 0.55f,
                    customBrushStyle = "lorico"
                )
            ),
            BrushPreset(
                id = 16,
                namePt = "k) Pincel Trático",
                shortLabel = "Trático",
                defaultSize = 14f,
                defaultOpacity = 1.0f,
                toolType = ToolType.PEN,
                textureNamePt = "Caneta Dinâmica (Pressão/Inclinação/Velocidade)",
                textureSymbol = "✒",
                descriptionPt = "Adapta espessura, achatamento e ângulo à pressão, inclinação (tilt) e velocidade do traço.",
                engineKind = KritaBrushEngineKind.INK_GPEN,
                dynamicParams = BrushDynamicParams(
                    engineKind = KritaBrushEngineKind.INK_GPEN,
                    hardness = 0.96f,
                    spacing = 0.06f,
                    flow = 1.0f,
                    taperStrength = 0.72f,
                    followStrokeAngle = true,
                    customBrushStyle = "tratico"
                )
            ),
            BrushPreset(
                id = 17,
                namePt = "k) Pincel Goiaba",
                shortLabel = "Goiaba",
                defaultSize = 26f,
                defaultOpacity = 0.96f,
                toolType = ToolType.BRUSH,
                textureNamePt = "Redondo Mordido • 2 Camadas & 2 Cores",
                textureSymbol = "◐",
                descriptionPt = "Formato redondo com mordida circular em 2 camadas simultâneas (mordida maior em cima, menor embaixo) e 2 cores.",
                engineKind = KritaBrushEngineKind.PIXEL_ROUND_SIZE,
                dynamicParams = BrushDynamicParams(
                    engineKind = KritaBrushEngineKind.PIXEL_ROUND_SIZE,
                    hardness = 0.92f,
                    spacing = 0.16f,
                    flow = 0.96f,
                    dualColorEnabled = true,
                    secondaryColor = 0xFF00E676L,
                    customBrushStyle = "goiaba",
                    biteSize = 0.44f
                )
            ),
            BrushPreset(
                id = 18,
                namePt = "k) Pincel Araçá",
                shortLabel = "Araçá",
                defaultSize = 28f,
                defaultOpacity = 0.72f,
                toolType = ToolType.BRUSH,
                textureNamePt = "Aquarela Temporal (3s Pós-Traço) • 8 Formatos",
                textureSymbol = "💧",
                descriptionPt = "Após 3s de pintar, o pigmento borra, expande e transiciona de cor como aquarela real. Inclui 8 pontas e pontinhos.",
                engineKind = KritaBrushEngineKind.BLENDER_WET_SOFT,
                dynamicParams = BrushDynamicParams(
                    engineKind = KritaBrushEngineKind.BLENDER_WET_SOFT,
                    hardness = 0.45f,
                    spacing = 0.10f,
                    flow = 0.75f,
                    customBrushStyle = "araca",
                    watercolorColorShift = 0.42f,
                    watercolorBlurBleed = 0.62f,
                    watercolorAutoDots = true,
                    watercolorShapeIndex = 0
                )
            ),
            BrushPreset(
                id = 19,
                namePt = "k) Pincel Troinha",
                shortLabel = "Troinha",
                defaultSize = 22f,
                defaultOpacity = 0.92f,
                toolType = ToolType.BRUSH,
                textureNamePt = "Multicor (2-5 Cores) + Dado Aleatório",
                textureSymbol = "🎲",
                descriptionPt = "Pintura com 2 a 5 cores simultâneas na roda, mistura ajustável, botão Dado que combina mecânicas e até 10 presets.",
                engineKind = KritaBrushEngineKind.PIXEL_ROUND_SIZE,
                dynamicParams = BrushDynamicParams(
                    engineKind = KritaBrushEngineKind.PIXEL_ROUND_SIZE,
                    hardness = 0.80f,
                    spacing = 0.12f,
                    flow = 0.92f,
                    customBrushStyle = "troinha",
                    multiColors = listOf(0xFFFF3366L, 0xFFFFD700L, 0xFF00E5FFL),
                    multiColorMix = 0.58f
                )
            ),
            BrushPreset(
                id = 20,
                namePt = "k) Pincel Bob",
                shortLabel = "Bob",
                defaultSize = 34f,
                defaultOpacity = 0.90f,
                toolType = ToolType.BRUSH,
                textureNamePt = "Cenários & Ambientes • 10 Formas",
                textureSymbol = "🌲",
                descriptionPt = "10 formatos de cenários (folhagem, pinheiro, nuvem, rocha, grama, onda, brilho) com dureza, mistura, blur e partículas.",
                engineKind = KritaBrushEngineKind.CHALK_GRAINY,
                dynamicParams = BrushDynamicParams(
                    engineKind = KritaBrushEngineKind.CHALK_GRAINY,
                    hardness = 0.72f,
                    spacing = 0.24f,
                    flow = 0.90f,
                    secondaryColor = 0xFF2E7D32L,
                    customBrushStyle = "bob",
                    sceneryShapeIndex = 0,
                    multiColorMix = 0.48f,
                    sceneryBlur = 0.22f,
                    sceneryParticles = 0.45f
                )
            )
        )

        val ALL_NATIVE_PRESETS = ALL_12_PRESETS + PEACHES_PAINTERLY_PRESETS + CUSTOM_STUDIO_6_PRESETS

        val ARACA_WATERCOLOR_SHAPES = listOf(
            "Mop Redondo", "Lavagem Chata", "Língua de Gato", "Leque",
            "Rigger Fino", "Esponja Natural", "Pena Larga", "Ponta Dupla"
        )

        val BOB_SCENERY_SHAPES = listOf(
            "Folhagem", "Pinheiro", "Nuvem", "Arbusto", "Montanha",
            "Grama", "Pedra", "Onda Água", "Brilho/Estrela", "Galhos"
        )

        fun findById(id: Int, importedBrushes: List<BrushPreset> = emptyList()): BrushPreset {
            return importedBrushes.firstOrNull { it.id == id }
                ?: ALL_NATIVE_PRESETS.firstOrNull { it.id == id }
                ?: ALL_12_PRESETS.first()
        }

        fun applyOverride(preset: BrushPreset, override: BrushOverride?): BrushPreset {
            if (override == null || override.brushId != preset.id) return preset
            return preset.copy(
                defaultSize = override.defaultSize.coerceIn(1f, 100f),
                defaultOpacity = override.defaultOpacity.coerceIn(0.05f, 1.0f),
                engineKind = override.dynamicParams.engineKind,
                dynamicParams = override.dynamicParams
            )
        }

        fun getFactoryNativePresetById(id: Int): BrushPreset? {
            return ALL_NATIVE_PRESETS.firstOrNull { it.id == id }
        }
    }
}

data class TroinhaCustomPreset(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val shortcutKeyCode: Int = 0,
    val shortcutCtrl: Boolean = false,
    val shortcutShift: Boolean = false,
    val defaultSize: Float = 22f,
    val defaultOpacity: Float = 0.92f,
    val dynamicParams: BrushDynamicParams = BrushDynamicParams(customBrushStyle = "troinha")
) {
    fun formatShortcut(): String =
        if (shortcutKeyCode == 0) "Sem atalho" else ShortcutRegistry.formatBinding(shortcutKeyCode, shortcutCtrl, shortcutShift)

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("keyCode", shortcutKeyCode)
        put("ctrl", shortcutCtrl)
        put("shift", shortcutShift)
        put("size", defaultSize.toDouble())
        put("opacity", defaultOpacity.toDouble())
        put("dyn", dynamicParams.toCompactJson())
    }

    companion object {
        const val MAX_PRESETS = 10

        fun fromJsonOrNull(obj: JSONObject): TroinhaCustomPreset? = try {
            TroinhaCustomPreset(
                id = obj.optString("id", java.util.UUID.randomUUID().toString()),
                name = obj.optString("name", "Troinha"),
                shortcutKeyCode = obj.optInt("keyCode", 0),
                shortcutCtrl = obj.optBoolean("ctrl", false),
                shortcutShift = obj.optBoolean("shift", false),
                defaultSize = obj.optDouble("size", 22.0).toFloat().coerceIn(1f, 100f),
                defaultOpacity = obj.optDouble("opacity", 0.92).toFloat().coerceIn(0.05f, 1f),
                dynamicParams = BrushDynamicParams.fromJsonOrNull(obj.optString("dyn", ""))
                    ?: BrushDynamicParams(customBrushStyle = "troinha")
            )
        } catch (_: Exception) {
            null
        }
    }
}

data class BobCustomPreset(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val defaultSize: Float = 34f,
    val defaultOpacity: Float = 0.90f,
    val dynamicParams: BrushDynamicParams = BrushDynamicParams(customBrushStyle = "bob")
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("size", defaultSize.toDouble())
        put("opacity", defaultOpacity.toDouble())
        put("dyn", dynamicParams.toCompactJson())
    }

    companion object {
        const val MAX_PRESETS = 10

        fun fromJsonOrNull(obj: JSONObject): BobCustomPreset? = try {
            BobCustomPreset(
                id = obj.optString("id", java.util.UUID.randomUUID().toString()),
                name = obj.optString("name", "Bob Cenário"),
                defaultSize = obj.optDouble("size", 34.0).toFloat().coerceIn(1f, 100f),
                defaultOpacity = obj.optDouble("opacity", 0.90).toFloat().coerceIn(0.05f, 1f),
                dynamicParams = BrushDynamicParams.fromJsonOrNull(obj.optString("dyn", ""))
                    ?: BrushDynamicParams(customBrushStyle = "bob")
            )
        } catch (_: Exception) {
            null
        }
    }
}

data class BrushOverride(
    val brushId: Int,
    val defaultSize: Float,
    val defaultOpacity: Float,
    val dynamicParams: BrushDynamicParams
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", brushId)
        put("size", defaultSize.toDouble())
        put("opacity", defaultOpacity.toDouble())
        put("dyn", dynamicParams.toCompactJson())
    }

    companion object {
        fun fromJsonOrNull(obj: JSONObject): BrushOverride? {
            return try {
                val id = obj.getInt("id")
                val size = obj.optDouble("size", 8.0).toFloat().coerceIn(1f, 100f)
                val opacity = obj.optDouble("opacity", 1.0).toFloat().coerceIn(0.05f, 1.0f)
                val dyn = BrushDynamicParams.fromJsonOrNull(obj.optString("dyn", ""))
                    ?: BrushDynamicParams()
                BrushOverride(brushId = id, defaultSize = size, defaultOpacity = opacity, dynamicParams = dyn)
            } catch (_: Exception) {
                null
            }
        }
    }
}

