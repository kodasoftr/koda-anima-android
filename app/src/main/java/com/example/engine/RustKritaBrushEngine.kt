package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.example.model.BrushDynamicParams
import com.example.model.BrushPreset
import com.example.model.DrawingStroke
import com.example.model.KritaBrushEngineKind
import com.example.model.ToolType
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.Inflater
import java.util.zip.ZipInputStream
import kotlin.math.max

sealed class KritaBrushParseResult {
    data class Success(val presets: List<BrushPreset>) : KritaBrushParseResult()
    data class Error(val message: String) : KritaBrushParseResult()
}

/**
 * Brand-new Rust-backed Krita Brush Engine & Vault Manager.
 *
 * Delegates `.kpp` (PNG chunk XML + icon), `.bundle` (ZIP preset + tips), `.gbr` (GIMP v1/v2),
 * `.gih` (Image Hose), `.pat` (Pattern), and raw `.xml`/`.json` parsing plus dab dynamics
 * conversion & ARGB stroke stamping to the Rust `krita_brush_engine` core via [NativeRustBridge],
 * with a clean Kotlin fallback when `.so` native libraries are absent in JVM test environments.
 */
object RustKritaBrushEngine {

    private const val TAG = "RustKritaBrushEngine"
    private const val VAULT_DIR = "krita_brushes"
    private const val TIPS_DIR = "tips"
    private const val VAULT_FILE = "imported_brushes.json"
    private const val FACTORY_FILE = "imported_brushes_factory.json"

    private val PNG_SIG = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )

    fun importFromUri(context: Context, uri: Uri, existing: List<BrushPreset>): List<BrushPreset> {
        val rawBytes = try {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } catch (e: Exception) {
            Log.e(TAG, "Error reading brush uri: ${e.message}")
            null
        } ?: return emptyList()

        val displayName = resolveDisplayName(context, uri)
        val nextId = ((existing.maxOfOrNull { it.id } ?: 1000).coerceAtLeast(1000)) + 1
        val sharedTips = loadSharedTipMap(context)
        val newlyCollectedTips = HashMap<String, ByteArray>()

        // 1. Primary path: Rust native parser (`krita_brush_engine.rs`)
        val nativeParsed = parseViaNativeRustOrNull(rawBytes, displayName, nextId)
        val imported = nativeParsed ?: parseFallbackPackage(
            rawBytes = rawBytes,
            displayName = displayName,
            startingId = nextId,
            sharedTips = sharedTips,
            collectedTipsOut = newlyCollectedTips
        )

        if (newlyCollectedTips.isNotEmpty()) {
            saveSharedTips(context, newlyCollectedTips)
        }

        val added = mutableListOf<BrushPreset>()
        if (imported.isNotEmpty()) {
            val updated = existing.toMutableList()
            val factoryList = loadFactorySnapshots(context).toMutableList()
            var runningId = ((updated.maxOfOrNull { it.id } ?: 1000).coerceAtLeast(1000)) + 1
            for (rawPreset in imported) {
                var candidateName = rawPreset.namePt.ifBlank { "Brush Krita #$runningId" }
                var suffix = 2
                while (updated.any { it.namePt.equals(candidateName, ignoreCase = true) }) {
                    candidateName = "${rawPreset.namePt} ($suffix)"
                    suffix++
                }
                val finalPreset = rawPreset.copy(
                    id = runningId,
                    namePt = candidateName,
                    shortLabel = candidateName.take(12)
                )
                runningId++
                updated.add(finalPreset)
                factoryList.removeAll { it.id == finalPreset.id }
                factoryList.add(finalPreset)
                added.add(finalPreset)
            }
            saveImportedBrushes(context, updated)
            saveFactorySnapshots(context, factoryList)
        }
        return added
    }

    fun parsePackageResult(rawBytes: ByteArray, fileName: String, startingId: Int = 1001): KritaBrushParseResult {
        if (rawBytes.isEmpty()) return KritaBrushParseResult.Error("Arquivo de brush vazio.")
        val list = parseViaNativeRustOrNull(rawBytes, fileName, startingId)
            ?: parseFallbackPackage(rawBytes, fileName, startingId, emptyMap(), null)
        return if (list.isEmpty()) {
            KritaBrushParseResult.Error("Nenhum brush .kpp, .bundle, .gbr, .gih ou .pat válido encontrado.")
        } else {
            KritaBrushParseResult.Success(list)
        }
    }

    /**
     * Renders a Krita brush stroke directly into an ARGB Bitmap via the Rust `stamp_krita_stroke_onto_argb`
     * engine when native libraries are loaded, or falls back cleanly to the Android 2D Canvas engine.
     */
    fun stampStrokeOntoBitmap(
        targetBitmap: Bitmap,
        stroke: DrawingStroke,
        params: BrushDynamicParams
    ) {
        if (targetBitmap.isRecycled || stroke.points.isEmpty()) return
        if (NativeRustBridge.isNativeAvailable() &&
            stroke.tool != ToolType.ERASER &&
            !params.dualShapeEnabled &&
            !params.dualColorEnabled
        ) {
            val w = targetBitmap.width
            val h = targetBitmap.height
            val buf = IntArray(w * h)
            targetBitmap.getPixels(buf, 0, w, 0, 0, w, h)
            val flatPts = FloatArray(stroke.points.size * 3)
            stroke.points.forEachIndexed { i, pt ->
                flatPts[i * 3] = pt.x
                flatPts[i * 3 + 1] = pt.y
                flatPts[i * 3 + 2] = pt.pressure
            }
            var tipAlpha: ByteArray? = null
            var tipW = 0
            var tipH = 0
            if (!params.tipStampBase64.isNullOrBlank()) {
                decodeTipAlphaFromBase64(params.tipStampBase64)?.let { (a, tw, th) ->
                    tipAlpha = a; tipW = tw; tipH = th
                }
            }
            val stamped = NativeRustBridge.stampKritaStrokeArgbNative(
                targetArgb = buf,
                width = w,
                height = h,
                pointsXypFlat = flatPts,
                argbColor = (stroke.color.toInt()),
                brushSize = stroke.brushSize * params.sizeScale,
                spacing = params.spacing,
                hardness = params.hardness,
                flow = params.flow * params.opacityScale * stroke.opacity,
                tipAlpha = tipAlpha,
                tipW = tipW,
                tipH = tipH
            )
            if (stamped) {
                targetBitmap.setPixels(buf, 0, w, 0, 0, w, h)
                return
            }
        }
        val c = android.graphics.Canvas(targetBitmap)
        KodanimaGraphicsEngine.drawStrokeToCanvas(stroke, c, 1.0f, null, 1.0f)
    }

    private fun decodeTipAlphaFromBase64(b64: String): Triple<ByteArray, Int, Int>? {
        return try {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            val w = bmp.width
            val h = bmp.height
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            bmp.recycle()
            val alpha = ByteArray(px.size) { i -> ((px[i] ushr 24) and 0xFF).toByte() }
            Triple(alpha, w, h)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseViaNativeRustOrNull(
        rawBytes: ByteArray,
        fileName: String,
        startingId: Int
    ): List<BrushPreset>? {
        val jsonStr = NativeRustBridge.parseKritaBrushPackageJsonOrNull(rawBytes, fileName) ?: return null
        return try {
            val arr = JSONArray(jsonStr)
            val out = ArrayList<BrushPreset>(arr.length())
            var runningId = startingId
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                val name = item.optString("name", "Brush Krita #$runningId")
                val paintOp = item.optString("paintop_id", "paintbrush")
                val toolStr = item.optString("tool_type", "BRUSH")
                val toolType = runCatching { ToolType.valueOf(toolStr) }.getOrDefault(ToolType.BRUSH)
                val dyn = item.optJSONObject("dynamics") ?: JSONObject()
                val engStr = dyn.optString("engine_kind", KritaBrushEngineKind.PIXEL_ROUND_SIZE.name)
                val engineKind = runCatching { KritaBrushEngineKind.valueOf(engStr) }
                    .getOrDefault(KritaBrushEngineKind.PIXEL_ROUND_SIZE)

                val tw = item.optInt("tip_rgba_width", 0)
                val th = item.optInt("tip_rgba_height", 0)
                val alphaArr = item.optJSONArray("tip_alpha_bytes")
                val tipB64 = if (tw > 0 && th > 0 && alphaArr != null && alphaArr.length() == tw * th) {
                    val pixels = IntArray(tw * th)
                    for (p in pixels.indices) {
                        val a = alphaArr.optInt(p, 0).coerceIn(0, 255)
                        pixels[p] = (a shl 24) or 0x00FFFFFF
                    }
                    encodeArgbMaskPngBase64(pixels, tw, th)
                } else null

                val params = BrushDynamicParams(
                    engineKind = engineKind,
                    hardness = dyn.optDouble("hardness", 0.85).toFloat().coerceIn(0.05f, 1f),
                    spacing = dyn.optDouble("spacing", 0.12).toFloat().coerceIn(0.02f, 1f),
                    flow = dyn.optDouble("flow", 1.0).toFloat().coerceIn(0.05f, 1f),
                    grainAmount = dyn.optDouble("grain_amount", 0.0).toFloat().coerceIn(0f, 1f),
                    taperStrength = dyn.optDouble("taper_strength", 0.0).toFloat().coerceIn(0f, 1f),
                    aspectRatio = dyn.optDouble("aspect_ratio", 1.0).toFloat().coerceIn(0.08f, 1f),
                    angleDeg = dyn.optDouble("angle_deg", 0.0).toFloat().coerceIn(-180f, 180f),
                    scatter = dyn.optDouble("scatter", 0.0).toFloat().coerceIn(0f, 2f),
                    angularJitter = dyn.optDouble("angular_jitter", 0.0).toFloat().coerceIn(0f, 1f),
                    followStrokeAngle = dyn.optBoolean("follow_stroke_angle", false),
                    smudgeRate = dyn.optDouble("smudge_rate", 0.0).toFloat().coerceIn(0f, 1f),
                    spikes = dyn.optInt("spikes", 2).coerceIn(2, 12),
                    shapeKind = if (tipB64 != null) "predefined" else dyn.optString("shape_kind", "circle"),
                    tipStampBase64 = tipB64,
                    dualColorEnabled = dyn.optBoolean("dual_color_enabled", false),
                    innerDotsEnabled = dyn.optBoolean("inner_dots_enabled", false),
                    dualShapeEnabled = dyn.optBoolean("dual_shape_enabled", false),
                    secondaryShapeKind = dyn.optString("secondary_shape_kind", "circle").ifBlank { "circle" },
                    dualShapeScale = dyn.optDouble("dual_shape_scale", 0.68).toFloat().coerceIn(0.2f, 1.5f),
                    dualShapeBlendMode = dyn.optString("dual_shape_blend_mode", "combine").ifBlank { "combine" }
                )
                out.add(
                    BrushPreset(
                        id = runningId++,
                        namePt = name,
                        shortLabel = name.take(12),
                        defaultSize = dyn.optDouble("default_size", 16.0).toFloat().coerceIn(2f, 100f),
                        defaultOpacity = dyn.optDouble("default_opacity", 1.0).toFloat().coerceIn(0.05f, 1f),
                        toolType = toolType,
                        textureNamePt = "Krita Rust ($paintOp)",
                        textureSymbol = "K",
                        descriptionPt = "Motor Krita Rust ($paintOp)",
                        engineKind = engineKind,
                        dynamicParams = params,
                        isImportedKrita = true,
                        kritaPaintOpId = paintOp
                    )
                )
            }
            out.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseFallbackPackage(
        rawBytes: ByteArray,
        displayName: String,
        startingId: Int,
        sharedTips: Map<String, ByteArray>,
        collectedTipsOut: MutableMap<String, ByteArray>?
    ): List<BrushPreset> {
        return when {
            isZipSignature(rawBytes) -> parseBundleBytes(rawBytes, startingId, sharedTips, collectedTipsOut)
            isPngSignature(rawBytes) -> {
                val kpp = parseKppBytes(rawBytes, displayName, startingId, externalBrushTips = sharedTips)
                if (kpp != null) listOf(kpp)
                else {
                    val pt = parsePngTipPresetBytes(rawBytes, displayName, startingId)
                    if (pt != null) collectedTipsOut?.put(displayName, rawBytes)
                    listOfNotNull(pt)
                }
            }
            isGimpBrushSignature(rawBytes) -> {
                collectedTipsOut?.put(displayName, rawBytes)
                listOfNotNull(parseGbrBytes(rawBytes, displayName, startingId) ?: parseGihPresetBytes(rawBytes, displayName, startingId))
            }
            isGimpPatternSignature(rawBytes) -> {
                collectedTipsOut?.put(displayName, rawBytes)
                listOfNotNull(parsePatPresetBytes(rawBytes, displayName, startingId))
            }
            isRawXmlPreset(rawBytes) -> listOfNotNull(parseRawPresetXmlBytes(rawBytes, displayName, startingId, sharedTips))
            isJsonContent(rawBytes) -> parseJsonPresetBytes(rawBytes, startingId)
            displayName.endsWith(".bundle", ignoreCase = true) || displayName.endsWith(".zip", ignoreCase = true) ->
                parseBundleBytes(rawBytes, startingId, sharedTips, collectedTipsOut)
            displayName.endsWith(".gbr", ignoreCase = true) -> {
                collectedTipsOut?.put(displayName, rawBytes)
                listOfNotNull(parseGbrBytes(rawBytes, displayName, startingId))
            }
            displayName.endsWith(".gih", ignoreCase = true) -> {
                collectedTipsOut?.put(displayName, rawBytes)
                listOfNotNull(parseGihPresetBytes(rawBytes, displayName, startingId))
            }
            displayName.endsWith(".pat", ignoreCase = true) -> {
                collectedTipsOut?.put(displayName, rawBytes)
                listOfNotNull(parsePatPresetBytes(rawBytes, displayName, startingId))
            }
            else -> listOfNotNull(
                parseKppBytes(rawBytes, displayName, startingId, sharedTips)
                    ?: parseRawPresetXmlBytes(rawBytes, displayName, startingId, sharedTips)
                    ?: parseGbrBytes(rawBytes, displayName, startingId)
                    ?: parseGihPresetBytes(rawBytes, displayName, startingId)
                    ?: parsePatPresetBytes(rawBytes, displayName, startingId)
                    ?: parsePngTipPresetBytes(rawBytes, displayName, startingId)
            )
        }
    }

    fun parseBundleBytes(
        rawBytes: ByteArray,
        startingId: Int = 1001,
        externalTipsIn: Map<String, ByteArray> = emptyMap(),
        collectedTipsOut: MutableMap<String, ByteArray>? = null
    ): List<BrushPreset> {
        parseViaNativeRustOrNull(rawBytes, "bundle.bundle", startingId)?.let { return it }
        val results = mutableListOf<BrushPreset>()
        var currentId = startingId
        val kppEntries = mutableListOf<Pair<String, ByteArray>>()
        val xmlEntries = mutableListOf<Pair<String, ByteArray>>()
        val jsonEntries = mutableListOf<Pair<String, ByteArray>>()
        val tipEntries = mutableListOf<Pair<String, ByteArray>>()
        val brushTipMap = HashMap<String, ByteArray>(externalTipsIn)

        try {
            ZipInputStream(ByteArrayInputStream(rawBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name
                    if (!entry.isDirectory) {
                        val lower = name.replace('\\', '/').lowercase(Locale.ROOT)
                        try {
                            when {
                                lower.endsWith(".kpp") -> kppEntries.add(name to zis.readBytes())
                                lower.endsWith(".json") && !lower.endsWith("manifest.json") -> jsonEntries.add(name to zis.readBytes())
                                lower.endsWith(".xml") && !lower.endsWith("manifest.xml") -> {
                                    val b = zis.readBytes()
                                    if (isRawXmlPreset(b)) xmlEntries.add(name to b)
                                }
                                lower.endsWith(".gbr") || lower.endsWith(".gih") || lower.endsWith(".png") || lower.endsWith(".pat") -> {
                                    val b = zis.readBytes()
                                    if (!lower.contains("paintoppresets/")) {
                                        indexTip(brushTipMap, lower, b)
                                        val tipBase = urlDecodeSafe(name.replace('\\', '/')).substringAfterLast('/')
                                        if (tipBase.isNotEmpty()) collectedTipsOut?.put(tipBase, b)
                                        tipEntries.add(name to b)
                                    } else if (isPngSignature(b) && extractKritaPresetXmlFromPng(b) != null) {
                                        kppEntries.add(name to b)
                                    }
                                }
                            }
                        } catch (_: Exception) {}
                    }
                    try { zis.closeEntry() } catch (_: Exception) {}
                    entry = zis.nextEntry
                }
            }
            for ((name, bytes) in kppEntries) {
                val fname = name.substringAfterLast('/')
                val p = if (isRawXmlPreset(bytes)) parseRawPresetXmlBytes(bytes, fname, currentId, brushTipMap)
                else parseKppBytes(bytes, fname, currentId, brushTipMap)
                if (p != null) { results.add(p); currentId++ }
            }
            for ((name, bytes) in xmlEntries) {
                val p = parseRawPresetXmlBytes(bytes, name.substringAfterLast('/'), currentId, brushTipMap)
                if (p != null) { results.add(p); currentId++ }
            }
            for ((_, bytes) in jsonEntries) {
                for (p in parseJsonPresetBytes(bytes, currentId)) {
                    results.add(p.copy(id = currentId++))
                }
            }
            if (results.isEmpty()) {
                for ((name, bytes) in tipEntries) {
                    val fname = name.substringAfterLast('/')
                    val p = parseGbrBytes(bytes, fname, currentId)
                        ?: parseGihPresetBytes(bytes, fname, currentId)
                        ?: parsePatPresetBytes(bytes, fname, currentId)
                        ?: parsePngTipPresetBytes(bytes, fname, currentId)
                    if (p != null) { results.add(p); currentId++ }
                }
            }
        } catch (_: Exception) {}
        return results
    }

    fun parseKppBytes(
        rawBytes: ByteArray,
        fileName: String,
        presetId: Int = 1001,
        externalBrushTips: Map<String, ByteArray> = emptyMap()
    ): BrushPreset? {
        if (!isPngSignature(rawBytes)) {
            return if (isRawXmlPreset(rawBytes)) parseRawPresetXmlBytes(rawBytes, fileName, presetId, externalBrushTips) else null
        }
        val xml = extractKritaPresetXmlFromPng(rawBytes) ?: return null
        val iconB64 = extractPngIconBase64(rawBytes)
        return parseXmlStringToPreset(xml, fileName, presetId, iconB64, externalBrushTips)
    }

    fun parseRawPresetXmlBytes(
        rawBytes: ByteArray,
        fileName: String,
        presetId: Int = 1001,
        externalBrushTips: Map<String, ByteArray> = emptyMap()
    ): BrushPreset? {
        val text = rawBytes.toString(Charsets.UTF_8)
        if (!text.contains("<Preset", ignoreCase = true) && !text.contains("<Brush", ignoreCase = true)) return null
        return parseXmlStringToPreset(text, fileName, presetId, null, externalBrushTips)
    }

    private fun parseXmlStringToPreset(
        rawXml: String,
        fileName: String,
        presetId: Int,
        iconB64: String?,
        externalBrushTips: Map<String, ByteArray>
    ): BrushPreset? {
        val clean = unwrapCdata(rawXml)
        val fallbackName = urlDecodeSafe(fileName).substringBeforeLast('.').replace('_', ' ').ifBlank { "Brush #$presetId" }
        val rawNameAttr = Regex("""<Preset[^>]*\bname\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(clean)?.groupValues?.getOrNull(1)
        val decodedName = unescapeXmlEntities(rawNameAttr ?: fallbackName).ifBlank { fallbackName }
        val paintOpId = Regex("""<Preset[^>]*\bpaintopid\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(clean)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT) ?: "paintbrush"

        val paramsMap = HashMap<String, String>()
        Regex("""<param[^>]*\bname\s*=\s*["']([^"']+)["'][^>]*\bvalue\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
            .findAll(clean).forEach { m -> paramsMap[m.groupValues[1].lowercase(Locale.ROOT)] = unwrapCdata(unescapeXmlEntities(m.groupValues[2])) }
        Regex("""<param[^>]*\bname\s*=\s*["']([^"']+)["'][^>]*>(.*?)</param>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .findAll(clean).forEach { m -> paramsMap[m.groupValues[1].lowercase(Locale.ROOT)] = unwrapCdata(unescapeXmlEntities(m.groupValues[2])) }

        val brushDefXml = paramsMap["brush_definition"] ?: clean
        val radius = parseXmlFloatAttr(brushDefXml, "radius") ?: parseXmlFloatAttr(clean, "radius")
        val diameter = parseXmlFloatAttr(brushDefXml, "diameter")
            ?: paramsMap["diameter"]?.toFloatOrNull()
            ?: radius?.times(2f)
            ?: 16f
        val fade = parseXmlFloatAttr(brushDefXml, "fade")
        val softness = parseXmlFloatAttr(brushDefXml, "softness")
            ?: fade?.let { (1f - it * 2.5f).coerceIn(0.15f, 0.9f) }
        val hardness = softness?.let { (1f - it).coerceIn(0.05f, 1f) } ?: 0.85f
        val spacing = (parseXmlFloatAttr(brushDefXml, "spacing") ?: paramsMap["spacing"]?.toFloatOrNull() ?: 0.12f).coerceIn(0.02f, 1f)
        val rawOp = paramsMap["opacityvalue"]?.toFloatOrNull() ?: paramsMap["opacity"]?.toFloatOrNull() ?: 1f
        val opacity = (if (rawOp > 1.5f) rawOp / 100f else rawOp).coerceIn(0.05f, 1f)
        val rawFlow = paramsMap["flowvalue"]?.toFloatOrNull() ?: paramsMap["flow"]?.toFloatOrNull() ?: 1f
        val flow = (if (rawFlow > 1.5f) rawFlow / 100f else rawFlow).coerceIn(0.05f, 1f)
        val ratio = (parseXmlFloatAttr(brushDefXml, "ratio") ?: 1f).coerceIn(0.08f, 1f)
        val spikes = (parseXmlFloatAttr(brushDefXml, "spikes")?.toInt() ?: 2).coerceIn(2, 12)
        val scatter = (paramsMap["scatter"]?.toFloatOrNull()
            ?: paramsMap["scatteramount"]?.toFloatOrNull()
            ?: 0f).coerceIn(0f, 2f)
        val angleDeg = (paramsMap["rotation"]?.toFloatOrNull()
            ?: paramsMap["angle"]?.toFloatOrNull()
            ?: parseXmlFloatAttr(brushDefXml, "angle")
            ?: 0f).coerceIn(-180f, 180f)
        val angularJitter = (paramsMap["angularjitter"]?.toFloatOrNull()
            ?: paramsMap["rotationjitter"]?.toFloatOrNull()
            ?: 0f).coerceIn(0f, 1f)

        val maskEnabledRaw = paramsMap["maskingbrush/enabled"]?.trim()?.lowercase(Locale.ROOT)
        val dualShapeEnabled = maskEnabledRaw == "true" || maskEnabledRaw == "1"
        val maskCompOp = paramsMap["maskingbrush/compositeop"]?.trim()?.lowercase(Locale.ROOT) ?: ""
        val dualShapeBlendMode = if (
            maskCompOp.contains("multiply") ||
            maskCompOp.contains("subtract") ||
            maskCompOp.contains("mask") ||
            maskCompOp.contains("alphadarken")
        ) "mask" else "combine"
        val dualShapeScale = (paramsMap["maskingbrush/mastersize"]?.toFloatOrNull() ?: 0.68f).coerceIn(0.2f, 1.5f)
        val maskDefXml = (paramsMap["maskingbrush/brush_definition"] ?: "").lowercase(Locale.ROOT)
        val secondaryShapeKind = when {
            maskDefXml.contains("rect") -> "rect"
            maskDefXml.contains("gauss") -> "gauss"
            maskDefXml.contains("soft") -> "soft"
            else -> "circle"
        }

        val colorSourceType = paramsMap["colorsource/type"]?.trim()?.lowercase(Locale.ROOT) ?: ""
        val dualColorEnabled = colorSourceType.contains("gradient") ||
            colorSourceType.contains("pattern") ||
            colorSourceType.contains("uniform_random")

        val particleCount = paramsMap["sprayarea/particlecount"]?.trim()?.toFloatOrNull()
            ?: paramsMap["spray/particlecount"]?.trim()?.toFloatOrNull()
            ?: paramsMap["particlecount"]?.trim()?.toFloatOrNull()
            ?: 0f
        val innerDotsEnabled = particleCount > 0f

        val tipFilename = Regex("""\bfilename\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(brushDefXml)?.groupValues?.getOrNull(1)
            ?.let { urlDecodeSafe(it).replace('\\', '/').substringAfterLast('/').lowercase(Locale.ROOT) }

        val resolvedTipBytes = tipFilename?.let { fn ->
            externalBrushTips[fn] ?: externalBrushTips.entries.firstOrNull { (k, _) ->
                k.substringAfterLast('/').equals(fn, ignoreCase = true)
            }?.value
        }
        val tipB64 = resolvedTipBytes?.let { extractTipStampBase64(it, tipFilename ?: "tip") }
        val shapeKind = if (tipB64 != null) "predefined" else {
            val idStr = Regex("""<MaskGenerator[^>]*(?:id|type)\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(clean)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT) ?: ""
            when {
                idStr.contains("rect") -> "rect"
                idStr.contains("gauss") -> "gauss"
                idStr.contains("soft") -> "soft"
                else -> "circle"
            }
        }

        val (engineKind, toolType) = when {
            paintOpId.contains("eraser") || decodedName.contains("eraser", true) -> KritaBrushEngineKind.PIXEL_ROUND_SIZE to ToolType.ERASER
            paintOpId.contains("colorsmudge") || paintOpId.contains("smudge") -> KritaBrushEngineKind.BLENDER_WET_SOFT to ToolType.BRUSH
            paintOpId.contains("ink") || decodedName.contains("g-pen", true) || decodedName.contains("gpen", true) -> KritaBrushEngineKind.INK_GPEN to ToolType.PEN
            paintOpId.contains("sketch") || decodedName.contains("pencil", true) -> KritaBrushEngineKind.PENCIL_GRAPHITE to ToolType.PENCIL
            decodedName.contains("charcoal", true) || decodedName.contains("carvão", true) -> KritaBrushEngineKind.CHARCOAL_SOFT to ToolType.PENCIL
            hardness < 0.35f -> KritaBrushEngineKind.AIRBRUSH_SOFT to ToolType.BRUSH
            else -> KritaBrushEngineKind.PIXEL_ROUND_SIZE to ToolType.BRUSH
        }

        return BrushPreset(
            id = presetId,
            namePt = decodedName,
            shortLabel = decodedName.take(12),
            defaultSize = diameter.coerceIn(2f, 100f),
            defaultOpacity = opacity,
            toolType = toolType,
            textureNamePt = "Krita ($paintOpId)",
            textureSymbol = "K",
            descriptionPt = "Motor Krita Rust ($paintOpId)",
            engineKind = engineKind,
            dynamicParams = BrushDynamicParams(
                engineKind = engineKind,
                hardness = hardness,
                spacing = spacing,
                flow = flow,
                aspectRatio = ratio,
                angleDeg = angleDeg,
                scatter = scatter,
                angularJitter = angularJitter,
                spikes = spikes,
                shapeKind = shapeKind,
                tipStampBase64 = tipB64,
                dualColorEnabled = dualColorEnabled,
                innerDotsEnabled = innerDotsEnabled,
                dualShapeEnabled = dualShapeEnabled,
                secondaryShapeKind = secondaryShapeKind,
                dualShapeScale = dualShapeScale,
                dualShapeBlendMode = dualShapeBlendMode
            ),
            isImportedKrita = true,
            kritaPaintOpId = paintOpId,
            iconBase64 = iconB64
        )
    }

    fun parseGbrBytes(rawBytes: ByteArray, fileName: String, presetId: Int = 1001): BrushPreset? {
        if (!isGimpBrushSignature(rawBytes)) return null
        val bb = ByteBuffer.wrap(rawBytes).order(ByteOrder.BIG_ENDIAN)
        val hdrSize = bb.getInt(0).coerceIn(28, rawBytes.size)
        val w = bb.getInt(8).coerceIn(1, 512)
        val h = bb.getInt(12).coerceIn(1, 512)
        val bpp = bb.getInt(16).coerceIn(1, 4)
        val spacing = (bb.getInt(24) / 100f).coerceIn(0.04f, 1f)
        val rawName = String(rawBytes, 28, (hdrSize - 28).coerceAtLeast(0), Charsets.UTF_8).substringBefore('\u0000').trim()
        val finalName = rawName.ifBlank { fileName.substringBeforeLast('.') }
        val tipB64 = extractGbrTipBase64(rawBytes, w, h, bpp, hdrSize) ?: return null
        return BrushPreset(
            id = presetId,
            namePt = finalName,
            shortLabel = finalName.take(12),
            defaultSize = max(w, h).toFloat().coerceIn(8f, 96f),
            defaultOpacity = 1f,
            toolType = ToolType.BRUSH,
            textureNamePt = "Ponta GBR",
            textureSymbol = "G",
            descriptionPt = "Ponta .gbr ($w×$h)",
            engineKind = KritaBrushEngineKind.BRISTLE_DRY,
            dynamicParams = BrushDynamicParams(
                engineKind = KritaBrushEngineKind.BRISTLE_DRY,
                spacing = spacing,
                shapeKind = "predefined",
                tipStampBase64 = tipB64
            ),
            isImportedKrita = true,
            kritaPaintOpId = "gbr_tip"
        )
    }

    fun parseGihPresetBytes(rawBytes: ByteArray, fileName: String, presetId: Int = 1001): BrushPreset? {
        val gimpIdx = indexOfMagic(rawBytes, "GIMP".toByteArray(Charsets.US_ASCII))
        if (gimpIdx < 20) return null
        val sub = parseGbrBytes(rawBytes.copyOfRange(gimpIdx - 20, rawBytes.size), fileName, presetId) ?: return null
        val firstLine = rawBytes.toString(Charsets.US_ASCII).lineSequence().firstOrNull()?.trim().orEmpty()
        val name = if (firstLine.isNotBlank() && firstLine.length < 80) firstLine else sub.namePt
        return sub.copy(
            namePt = name,
            shortLabel = name.take(12),
            kritaPaintOpId = "gih_hose",
            dynamicParams = sub.dynamicParams.copy(angularJitter = 0.25f)
        )
    }

    fun parsePatPresetBytes(rawBytes: ByteArray, fileName: String, presetId: Int = 1001): BrushPreset? {
        if (!isGimpPatternSignature(rawBytes)) return null
        val bb = ByteBuffer.wrap(rawBytes).order(ByteOrder.BIG_ENDIAN)
        val hdrSize = bb.getInt(0).coerceIn(24, rawBytes.size)
        val w = bb.getInt(8).coerceIn(1, 256)
        val h = bb.getInt(12).coerceIn(1, 256)
        val bpp = bb.getInt(16).coerceIn(1, 4)
        val name = String(rawBytes, 24, (hdrSize - 24).coerceAtLeast(0), Charsets.UTF_8).substringBefore('\u0000').trim()
            .ifBlank { fileName.substringBeforeLast('.') }
        val tipB64 = extractGbrTipBase64(rawBytes, w, h, bpp, hdrSize) ?: return null
        return BrushPreset(
            id = presetId,
            namePt = name,
            shortLabel = name.take(12),
            defaultSize = max(w, h).toFloat().coerceIn(8f, 96f),
            defaultOpacity = 1f,
            toolType = ToolType.BRUSH,
            textureNamePt = "Padrão PAT",
            textureSymbol = "P",
            descriptionPt = "Textura .pat ($w×$h)",
            engineKind = KritaBrushEngineKind.CHALK_GRAINY,
            dynamicParams = BrushDynamicParams(
                engineKind = KritaBrushEngineKind.CHALK_GRAINY,
                grainAmount = 0.65f,
                shapeKind = "predefined",
                tipStampBase64 = tipB64
            ),
            isImportedKrita = true,
            kritaPaintOpId = "pat_texture"
        )
    }

    fun parsePngTipPresetBytes(rawBytes: ByteArray, fileName: String, presetId: Int = 1001): BrushPreset? {
        val tipB64 = extractPngAlphaMaskBase64(rawBytes) ?: return null
        val name = fileName.substringBeforeLast('.').replace('_', ' ').ifBlank { "Tip #$presetId" }
        return BrushPreset(
            id = presetId,
            namePt = name,
            shortLabel = name.take(12),
            defaultSize = 24f,
            defaultOpacity = 1f,
            toolType = ToolType.BRUSH,
            textureNamePt = "Ponta PNG",
            textureSymbol = "T",
            descriptionPt = "Ponta PNG importada",
            engineKind = KritaBrushEngineKind.PIXEL_ROUND_SIZE,
            dynamicParams = BrushDynamicParams(
                engineKind = KritaBrushEngineKind.PIXEL_ROUND_SIZE,
                shapeKind = "predefined",
                tipStampBase64 = tipB64
            ),
            isImportedKrita = true,
            kritaPaintOpId = "png_tip"
        )
    }

    fun parseJsonPresetBytes(rawBytes: ByteArray, startingId: Int = 1001): List<BrushPreset> {
        return try {
            val txt = rawBytes.toString(Charsets.UTF_8).trim()
            if (txt.startsWith("[")) {
                val arr = JSONArray(txt)
                (0 until arr.length()).mapNotNull { i ->
                    jsonToBrushPreset(arr.getJSONObject(i))?.copy(id = startingId + i, isImportedKrita = true)
                }
            } else {
                listOfNotNull(jsonToBrushPreset(JSONObject(txt))?.copy(id = startingId, isImportedKrita = true))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    // -------------------------------------------------------------------------
    // Vault Persistence & Deduplication + Serialization
    // -------------------------------------------------------------------------

    fun saveSingleImportedBrush(
        context: Context,
        preset: BrushPreset,
        currentImported: List<BrushPreset>
    ): Pair<List<BrushPreset>, BrushPreset> {
        val fp = brushFingerprint(preset)
        val existing = currentImported.firstOrNull { brushFingerprint(it) == fp }
        if (existing != null) return currentImported to existing

        var candidate = preset.namePt.ifBlank { "Brush" }
        var suffix = 2
        while (currentImported.any { it.namePt.equals(candidate, ignoreCase = true) }) {
            candidate = "${preset.namePt} ($suffix)"
            suffix++
        }
        val nextId = ((currentImported.maxOfOrNull { it.id } ?: 1000).coerceAtLeast(1000)) + 1
        val saved = preset.copy(id = nextId, namePt = candidate, shortLabel = candidate.take(12), isImportedKrita = true)
        val updated = currentImported + saved
        saveImportedBrushes(context, updated)
        val factories = loadFactorySnapshots(context).toMutableList().apply { add(saved) }
        saveFactorySnapshots(context, factories)
        return updated to saved
    }

    fun updateImportedBrush(context: Context, updatedPreset: BrushPreset): List<BrushPreset> {
        val list = loadImportedBrushes(context).map { if (it.id == updatedPreset.id) updatedPreset else it }
        saveImportedBrushes(context, list)
        return list
    }

    fun resetImportedBrushToFactory(context: Context, brushId: Int): Pair<List<BrushPreset>, BrushPreset?> {
        val factory = loadFactorySnapshots(context).firstOrNull { it.id == brushId } ?: return loadImportedBrushes(context) to null
        val updated = loadImportedBrushes(context).map { if (it.id == brushId) factory else it }
        saveImportedBrushes(context, updated)
        return updated to factory
    }

    fun deleteImportedBrush(context: Context, brushId: Int): List<BrushPreset> {
        val remaining = loadImportedBrushes(context).filterNot { it.id == brushId }
        saveImportedBrushes(context, remaining)
        val factories = loadFactorySnapshots(context).filterNot { it.id == brushId }
        saveFactorySnapshots(context, factories)
        return remaining
    }

    fun loadImportedBrushes(context: Context): List<BrushPreset> {
        val f = File(File(context.filesDir, VAULT_DIR), VAULT_FILE)
        if (!f.exists()) return emptyList()
        return try {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).mapNotNull { jsonToBrushPreset(arr.getJSONObject(it)) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveImportedBrushes(context: Context, list: List<BrushPreset>) {
        val dir = File(context.filesDir, VAULT_DIR).apply { mkdirs() }
        val arr = JSONArray()
        list.forEach { arr.put(brushPresetToJson(it)) }
        File(dir, VAULT_FILE).writeText(arr.toString())
    }

    private fun loadFactorySnapshots(context: Context): List<BrushPreset> {
        val f = File(File(context.filesDir, VAULT_DIR), FACTORY_FILE)
        if (!f.exists()) return emptyList()
        return try {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).mapNotNull { jsonToBrushPreset(arr.getJSONObject(it)) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveFactorySnapshots(context: Context, list: List<BrushPreset>) {
        val dir = File(context.filesDir, VAULT_DIR).apply { mkdirs() }
        val arr = JSONArray()
        list.forEach { arr.put(brushPresetToJson(it)) }
        File(dir, FACTORY_FILE).writeText(arr.toString())
    }

    fun saveSharedTips(context: Context, tips: Map<String, ByteArray>) {
        val dir = File(File(context.filesDir, VAULT_DIR), TIPS_DIR).apply { mkdirs() }
        tips.forEach { (k, bytes) ->
            val clean = k.replace('\\', '/').substringAfterLast('/')
            if (clean.isNotBlank()) File(dir, clean).writeBytes(bytes)
        }
    }

    fun loadSharedTipMap(context: Context): Map<String, ByteArray> {
        val dir = File(File(context.filesDir, VAULT_DIR), TIPS_DIR)
        if (!dir.exists()) return emptyMap()
        val out = HashMap<String, ByteArray>()
        dir.listFiles()?.filter { it.isFile }?.forEach { f ->
            out[f.name.lowercase(Locale.ROOT)] = f.readBytes()
            out[f.name] = f.readBytes()
        }
        return out
    }

    fun brushPresetToJson(preset: BrushPreset): JSONObject = JSONObject().apply {
        put("id", preset.id)
        put("namePt", preset.namePt)
        put("shortLabel", preset.shortLabel)
        put("defaultSize", preset.defaultSize.toDouble())
        put("defaultOpacity", preset.defaultOpacity.toDouble())
        put("toolType", preset.toolType.name)
        put("textureNamePt", preset.textureNamePt)
        put("textureSymbol", preset.textureSymbol)
        put("descriptionPt", preset.descriptionPt)
        put("engineKind", preset.engineKind.name)
        put("dynamicParams", preset.dynamicParams.toCompactJson())
        put("isImportedKrita", preset.isImportedKrita)
        put("kritaPaintOpId", preset.kritaPaintOpId)
        if (!preset.iconBase64.isNullOrBlank()) put("iconBase64", preset.iconBase64)
    }

    fun jsonToBrushPreset(obj: JSONObject): BrushPreset? {
        return try {
            val eng = runCatching { KritaBrushEngineKind.valueOf(obj.optString("engineKind", "PIXEL_ROUND_SIZE")) }
                .getOrDefault(KritaBrushEngineKind.PIXEL_ROUND_SIZE)
            val tool = runCatching { ToolType.valueOf(obj.optString("toolType", "BRUSH")) }
                .getOrDefault(ToolType.BRUSH)
            val dyn = BrushDynamicParams.fromJsonOrNull(obj.optString("dynamicParams", ""))
                ?: BrushDynamicParams(engineKind = eng)
            BrushPreset(
                id = obj.optInt("id", 1001),
                namePt = obj.optString("namePt", "Brush"),
                shortLabel = obj.optString("shortLabel", "Brush"),
                defaultSize = obj.optDouble("defaultSize", 16.0).toFloat(),
                defaultOpacity = obj.optDouble("defaultOpacity", 1.0).toFloat(),
                toolType = tool,
                textureNamePt = obj.optString("textureNamePt", "Krita"),
                textureSymbol = obj.optString("textureSymbol", "K"),
                descriptionPt = obj.optString("descriptionPt", ""),
                engineKind = eng,
                dynamicParams = dyn,
                isImportedKrita = obj.optBoolean("isImportedKrita", true),
                kritaPaintOpId = obj.optString("kritaPaintOpId", "paintbrush"),
                iconBase64 = obj.optString("iconBase64", "").ifBlank { null }
            )
        } catch (_: Exception) {
            null
        }
    }

    fun brushFingerprint(p: BrushPreset): String {
        val d = p.dynamicParams
        return "${p.namePt.lowercase(Locale.ROOT)}|${p.engineKind.name}|${p.toolType.name}|" +
            "${(d.spacing * 1000).toInt()}|${(d.hardness * 1000).toInt()}|${d.shapeKind}|${d.tipStampBase64?.hashCode() ?: 0}"
    }

    // -------------------------------------------------------------------------
    // Internal Binary / XML Helpers
    // -------------------------------------------------------------------------

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        try {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx) ?: "brush"
                }
            }
        } catch (_: Exception) {}
        return uri.lastPathSegment?.substringAfterLast('/') ?: "brush"
    }

    private fun isZipSignature(b: ByteArray) = b.size >= 4 && b[0] == 0x50.toByte() && b[1] == 0x4B.toByte()
    private fun isPngSignature(b: ByteArray) = b.size >= 8 && (0 until 8).all { b[it] == PNG_SIG[it] }
    private fun isGimpBrushSignature(b: ByteArray) = b.size >= 28 && String(b, 20, 4, Charsets.US_ASCII) == "GIMP"
    private fun isGimpPatternSignature(b: ByteArray) = b.size >= 24 && String(b, 20, 4, Charsets.US_ASCII) == "GPAT"
    private fun isRawXmlPreset(b: ByteArray): Boolean {
        val head = String(b, 0, minOf(b.size, 512), Charsets.UTF_8)
        return head.contains("<Preset", ignoreCase = true) || head.contains("<Brush", ignoreCase = true)
    }
    private fun isJsonContent(b: ByteArray): Boolean {
        val s = String(b, 0, minOf(b.size, 32), Charsets.UTF_8).trimStart()
        return s.startsWith("{") || s.startsWith("[")
    }

    private fun extractKritaPresetXmlFromPng(bytes: ByteArray): String? {
        var pos = 8
        while (pos + 12 <= bytes.size) {
            val len = ByteBuffer.wrap(bytes, pos, 4).order(ByteOrder.BIG_ENDIAN).getInt()
            val type = String(bytes, pos + 4, 4, Charsets.US_ASCII)
            val start = pos + 8
            val end = start + len
            if (len < 0 || end + 4 > bytes.size) break
            if (type == "tEXt" || type == "zTXt" || type == "iTXt") {
                var nul = start
                while (nul < end && bytes[nul] != 0.toByte()) nul++
                val kw = String(bytes, start, nul - start, Charsets.ISO_8859_1)
                if (kw.equals("preset", ignoreCase = true)) {
                    if (type == "tEXt" && nul + 1 < end) return String(bytes, nul + 1, end - (nul + 1), Charsets.UTF_8)
                    if (type == "zTXt" && nul + 2 < end) return decompressZlib(bytes, nul + 2, end - (nul + 2))
                }
            }
            if (type == "IEND") break
            pos = end + 4
        }
        return null
    }

    private fun decompressZlib(bytes: ByteArray, off: Int, len: Int): String? {
        return try {
            val inf = Inflater()
            inf.setInput(bytes, off, len)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(1024)
            while (!inf.finished()) {
                val n = inf.inflate(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
            }
            inf.end()
            out.toString("UTF-8")
        } catch (_: Exception) { null }
    }

    private fun extractPngIconBase64(bytes: ByteArray): String? {
        return try {
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            val scaled = Bitmap.createScaledBitmap(bmp, 48, 48, true)
            if (scaled !== bmp) bmp.recycle()
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.PNG, 90, out)
            scaled.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (_: Exception) { null }
    }

    private fun extractTipStampBase64(bytes: ByteArray, lowerName: String): String? {
        if (isGimpBrushSignature(bytes) || lowerName.endsWith(".gbr")) {
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            val hdr = bb.getInt(0).coerceIn(28, bytes.size)
            val w = bb.getInt(8).coerceIn(1, 512)
            val h = bb.getInt(12).coerceIn(1, 512)
            val bpp = bb.getInt(16).coerceIn(1, 4)
            return extractGbrTipBase64(bytes, w, h, bpp, hdr)
        }
        if (isPngSignature(bytes)) return extractPngAlphaMaskBase64(bytes)
        return null
    }

    private fun extractGbrTipBase64(bytes: ByteArray, w: Int, h: Int, bpp: Int, hdr: Int): String? {
        val pixels = IntArray(w * h)
        for (i in 0 until w * h) {
            val off = hdr + i * bpp
            val alpha = when (bpp) {
                1 -> bytes.getOrNull(off)?.toInt()?.and(0xFF) ?: 0
                3 -> {
                    val r = bytes.getOrNull(off)?.toInt()?.and(0xFF) ?: 255
                    val g = bytes.getOrNull(off + 1)?.toInt()?.and(0xFF) ?: 255
                    val b = bytes.getOrNull(off + 2)?.toInt()?.and(0xFF) ?: 255
                    255 - ((r * 77 + g * 150 + b * 29) ushr 8)
                }
                4 -> bytes.getOrNull(off + 3)?.toInt()?.and(0xFF) ?: 0
                else -> 0
            }
            pixels[i] = (alpha.coerceIn(0, 255) shl 24) or 0x00FFFFFF
        }
        return encodeArgbMaskPngBase64(pixels, w, h)
    }

    private fun extractPngAlphaMaskBase64(bytes: ByteArray): String? {
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val w = bmp.width.coerceAtMost(48)
        val h = bmp.height.coerceAtMost(48)
        val scaled = if (bmp.width != w || bmp.height != h) Bitmap.createScaledBitmap(bmp, w, h, true).also { bmp.recycle() } else bmp
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        scaled.recycle()
        for (i in pixels.indices) {
            val p = pixels[i]
            val a = (p ushr 24) and 0xFF
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            val maskA = if (a < 245) a else (255 - ((r * 77 + g * 150 + b * 29) ushr 8))
            pixels[i] = (maskA.coerceIn(0, 255) shl 24) or 0x00FFFFFF
        }
        return encodeArgbMaskPngBase64(pixels, w, h)
    }

    private fun encodeArgbMaskPngBase64(pixels: IntArray, w: Int, h: Int): String? {
        return try {
            val bmp = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
            val scaled = if (w != 40 || h != 40) Bitmap.createScaledBitmap(bmp, 40, 40, true).also { bmp.recycle() } else bmp
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.PNG, 90, out)
            scaled.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (_: Exception) { null }
    }

    private fun indexTip(map: MutableMap<String, ByteArray>, lowerPath: String, b: ByteArray) {
        map[lowerPath] = b
        val base = urlDecodeSafe(lowerPath).substringAfterLast('/')
        if (base.isNotEmpty()) map[base] = b
    }

    private fun parseXmlFloatAttr(xml: String, attr: String): Float? {
        val v = Regex("""\b$attr\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(xml)?.groupValues?.getOrNull(1)
        return v?.toFloatOrNull()
    }

    private fun unwrapCdata(s: String): String {
        val t = s.trim()
        val idx = t.indexOf("<![CDATA[")
        if (idx >= 0) {
            val end = t.lastIndexOf("]]>")
            if (end > idx + 9) return t.substring(idx + 9, end)
        }
        return t
    }

    private fun unescapeXmlEntities(s: String): String = s
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")

    private fun urlDecodeSafe(s: String): String = try { URLDecoder.decode(s, "UTF-8") } catch (_: Exception) { s }

    private fun indexOfMagic(haystack: ByteArray, needle: ByteArray): Int {
        outer@ for (i in 0..haystack.size - needle.size) {
            for (j in needle.indices) if (haystack[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }
}
