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
            KritaBrushParseResult.Error("Nenhum brush .kpp, .bundle, .sut, .gbr, .gih, .abr ou .pat válido encontrado.")
        } else {
            KritaBrushParseResult.Success(list)
        }
    }

    private val directStrokeBufferThreadLocal = ThreadLocal<ByteBuffer>()

    private fun borrowDirectRgbaBuffer(requiredBytes: Int): ByteBuffer {
        val existing = directStrokeBufferThreadLocal.get()
        if (existing != null && existing.capacity() >= requiredBytes) {
            existing.clear()
            return existing
        }
        val alloc = ByteBuffer.allocateDirect(requiredBytes).order(ByteOrder.nativeOrder())
        directStrokeBufferThreadLocal.set(alloc)
        return alloc
    }

    /**
     * Renders a Krita brush stroke directly into an ARGB Bitmap via the zero-copy Rust
     * `nativeStampKritaStrokeDirectBuffer` engine when native libraries are loaded,
     * separating `strokeOpacity` from per-dab `flow`, or falls back cleanly to Android 2D Canvas.
     */
    fun stampStrokeOntoBitmap(
        targetBitmap: Bitmap,
        stroke: DrawingStroke,
        params: BrushDynamicParams
    ) {
        if (targetBitmap.isRecycled || stroke.points.isEmpty()) return
        if (NativeRustBridge.isNativeAvailable() &&
            stroke.tool != ToolType.ERASER &&
            params.customBrushStyle.isNotBlank() &&
            targetBitmap.config == Bitmap.Config.ARGB_8888
        ) {
            val w = targetBitmap.width
            val h = targetBitmap.height
            val byteCount = w * h * 4
            if (byteCount > 0) {
                val flat5f = FloatArray(stroke.points.size * 5)
                stroke.points.forEachIndexed { i, pt ->
                    flat5f[i * 5] = pt.x
                    flat5f[i * 5 + 1] = pt.y
                    flat5f[i * 5 + 2] = pt.pressure
                    flat5f[i * 5 + 3] = pt.tiltX
                    flat5f[i * 5 + 4] = pt.orientationRad
                }
                val directBuf = borrowDirectRgbaBuffer(byteCount)
                directBuf.clear()
                targetBitmap.copyPixelsToBuffer(directBuf)
                directBuf.rewind()
                val dirtyRect = IntArray(5)
                val multiCols = params.multiColors.take(5).map { it.toInt() }.toIntArray()
                val strokeOpacity = (params.opacityScale * stroke.opacity).coerceIn(0.02f, 1f)
                val stampedCustom = NativeRustBridge.stampCustomBrushDirectBuffer(
                    targetDirect = directBuf,
                    width = w,
                    height = h,
                    styleCode = params.customBrushStyle,
                    points5f = flat5f,
                    primaryArgb = stroke.color.toInt(),
                    secondaryArgb = params.secondaryColor.toInt(),
                    multiColorsArgb = multiCols,
                    multiMix = params.multiColorMix,
                    brushSize = stroke.brushSize * params.sizeScale,
                    opacity = strokeOpacity,
                    hardness = params.hardness,
                    spacing = params.spacing,
                    biteSize = params.biteSize,
                    wcColorShift = params.watercolorColorShift,
                    wcBlurBleed = params.watercolorBlurBleed,
                    wcAutoDots = params.watercolorAutoDots,
                    wcShapeIdx = params.watercolorShapeIndex,
                    wcSettled = params.watercolorSettled,
                    troinhaSeed = params.troinhaDiceSeed,
                    troinhaMechanics = params.troinhaMixedMechanics,
                    sceneryShapeIdx = params.sceneryShapeIndex,
                    sceneryBlur = params.sceneryBlur,
                    sceneryParticles = params.sceneryParticles,
                    isRgbaByteOrder = true,
                    outDirtyRect = dirtyRect
                )
                if (stampedCustom) {
                    directBuf.rewind()
                    targetBitmap.copyPixelsFromBuffer(directBuf)
                    return
                }
            }
        }
        if (NativeRustBridge.isNativeAvailable() &&
            stroke.tool != ToolType.ERASER &&
            !params.dualShapeEnabled &&
            !params.dualColorEnabled &&
            !params.innerDotsEnabled
        ) {
            val w = targetBitmap.width
            val h = targetBitmap.height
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
            val strokeOpacity = (params.opacityScale * stroke.opacity).coerceIn(0f, 1f)
            val byteCount = w * h * 4
            if (targetBitmap.config == Bitmap.Config.ARGB_8888 && byteCount > 0) {
                val directBuf = borrowDirectRgbaBuffer(byteCount)
                directBuf.clear()
                targetBitmap.copyPixelsToBuffer(directBuf)
                directBuf.rewind()
                val dirtyRect = IntArray(5)
                val stampedDirect = NativeRustBridge.stampKritaStrokeDirectBufferNative(
                    targetDirect = directBuf,
                    width = w,
                    height = h,
                    pointsXypFlat = flatPts,
                    argbColor = stroke.color.toInt(),
                    brushSize = stroke.brushSize * params.sizeScale,
                    spacing = params.spacing,
                    hardness = params.hardness,
                    strokeOpacity = strokeOpacity,
                    flow = params.flow,
                    angleDeg = params.angleDeg,
                    aspectRatio = params.aspectRatio,
                    tipAlpha = tipAlpha,
                    tipW = tipW,
                    tipH = tipH,
                    isRgbaByteOrder = true,
                    outDirtyRect = dirtyRect
                )
                if (stampedDirect) {
                    directBuf.rewind()
                    targetBitmap.copyPixelsFromBuffer(directBuf)
                    return
                }
            }
            val buf = IntArray(w * h)
            targetBitmap.getPixels(buf, 0, w, 0, 0, w, h)
            val colorWithStrokeOpacity = (((((stroke.color.toInt() ushr 24) and 0xFF) * strokeOpacity).toInt().coerceIn(0, 255)) shl 24) or
                (stroke.color.toInt() and 0x00FFFFFF)
            val stamped = NativeRustBridge.stampKritaStrokeArgbNative(
                targetArgb = buf,
                width = w,
                height = h,
                pointsXypFlat = flatPts,
                argbColor = colorWithStrokeOpacity,
                brushSize = stroke.brushSize * params.sizeScale,
                spacing = params.spacing,
                hardness = params.hardness,
                flow = params.flow,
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
                    dualShapeBlendMode = dyn.optString("dual_shape_blend_mode", "mask").ifBlank { "mask" },
                    hueJitter = dyn.optDouble("hue_jitter", 0.0).toFloat().coerceIn(0f, 1f),
                    satJitter = dyn.optDouble("sat_jitter", 0.0).toFloat().coerceIn(0f, 1f),
                    valJitter = dyn.optDouble("val_jitter", 0.0).toFloat().coerceIn(0f, 1f)
                )
                val isBundleFromRust = item.optBoolean("is_bundle", fileName.endsWith(".bundle", ignoreCase = true) || fileName.endsWith(".zip", ignoreCase = true))
                val bundleNameFromRust = item.optString("bundle_name", "").ifBlank {
                    if (isBundleFromRust) fileName.substringBeforeLast('.').ifBlank { "Bundle" } else ""
                }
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
                        kritaPaintOpId = paintOp,
                        isBundleBrush = isBundleFromRust,
                        bundleName = bundleNameFromRust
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
        val isKppExt = displayName.endsWith(".kpp", ignoreCase = true)
        val bundleLabel = displayName.substringBeforeLast('.').replace('_', ' ').ifBlank { "Bundle" }
        return when {
            isZipSignature(rawBytes) -> parseBundleBytes(rawBytes, startingId, sharedTips, collectedTipsOut, bundleLabel)
            isPngSignature(rawBytes) -> {
                val kpp = parseKppBytes(rawBytes, displayName, startingId, externalBrushTips = sharedTips)
                if (kpp != null) listOf(kpp)
                else if (isKppExt) {
                    // Never turn a `.kpp` preview thumbnail (e.g. 3 sample strokes) into a brush tip
                    emptyList()
                } else {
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
            displayName.endsWith(".abr", ignoreCase = true) || isAbrSignature(rawBytes) ->
                parseAbrBytes(rawBytes, displayName, startingId)
            displayName.endsWith(".sut", ignoreCase = true) || isSqliteSignature(rawBytes) ->
                parseSutBytes(rawBytes, displayName, startingId)
            isRawXmlPreset(rawBytes) -> listOfNotNull(parseRawPresetXmlBytes(rawBytes, displayName, startingId, sharedTips))
            isJsonContent(rawBytes) -> parseJsonPresetBytes(rawBytes, startingId)
            displayName.endsWith(".bundle", ignoreCase = true) || displayName.endsWith(".zip", ignoreCase = true) ->
                parseBundleBytes(rawBytes, startingId, sharedTips, collectedTipsOut, bundleLabel)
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
                    ?: (if (!isKppExt) parsePngTipPresetBytes(rawBytes, displayName, startingId) else null)
            ).ifEmpty {
                parseAbrBytes(rawBytes, displayName, startingId)
                    .ifEmpty { parseSutBytes(rawBytes, displayName, startingId) }
            }
        }
    }

    fun parseBundleBytes(
        rawBytes: ByteArray,
        startingId: Int = 1001,
        externalTipsIn: Map<String, ByteArray> = emptyMap(),
        collectedTipsOut: MutableMap<String, ByteArray>? = null,
        bundleDisplayName: String = "Bundle"
    ): List<BrushPreset> {
        parseViaNativeRustOrNull(rawBytes, "$bundleDisplayName.bundle", startingId)?.let { list ->
            return list.map { it.copy(isBundleBrush = true, bundleName = it.bundleName.ifBlank { bundleDisplayName }) }
        }
        val results = mutableListOf<BrushPreset>()
        var currentId = startingId
        val kppEntries = mutableListOf<Pair<String, ByteArray>>()
        val xmlEntries = mutableListOf<Pair<String, ByteArray>>()
        val jsonEntries = mutableListOf<Pair<String, ByteArray>>()
        val abrEntries = mutableListOf<Pair<String, ByteArray>>()
        val sutEntries = mutableListOf<Pair<String, ByteArray>>()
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
                                lower.endsWith(".abr") -> abrEntries.add(name to zis.readBytes())
                                lower.endsWith(".sut") -> sutEntries.add(name to zis.readBytes())
                                lower.endsWith(".json") && !lower.endsWith("manifest.json") -> jsonEntries.add(name to zis.readBytes())
                                lower.endsWith(".xml") && !lower.endsWith("manifest.xml") -> {
                                    val b = zis.readBytes()
                                    if (isRawXmlPreset(b)) xmlEntries.add(name to b)
                                }
                                lower.endsWith(".gbr") || lower.endsWith(".gih") || lower.endsWith(".png") || lower.endsWith(".pat") -> {
                                    val b = zis.readBytes()
                                    val isPreviewStrip = lower.contains("previews/") ||
                                        lower.contains("thumbnails/") ||
                                        lower.contains("meta-inf/")
                                    if (!lower.contains("paintoppresets/") && !isPreviewStrip) {
                                        indexTip(brushTipMap, lower, b)
                                        val tipBase = urlDecodeSafe(name.replace('\\', '/')).substringAfterLast('/')
                                        if (tipBase.isNotEmpty()) collectedTipsOut?.put(tipBase, b)
                                        tipEntries.add(name to b)
                                    } else if (!isPreviewStrip && isPngSignature(b) && extractKritaPresetXmlFromPng(b) != null) {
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
            for ((name, bytes) in abrEntries) {
                val parsedAbr = parseAbrBytes(bytes, name.substringAfterLast('/'), currentId)
                results.addAll(parsedAbr)
                currentId += parsedAbr.size
            }
            for ((name, bytes) in sutEntries) {
                val parsedSut = parseSutBytes(bytes, name.substringAfterLast('/'), currentId)
                results.addAll(parsedSut)
                currentId += parsedSut.size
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
        return results.map {
            it.copy(
                isBundleBrush = true,
                bundleName = it.bundleName.ifBlank { bundleDisplayName }
            )
        }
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
        Regex("""<param\b([^>]*?)\s*/?>""", RegexOption.IGNORE_CASE).findAll(clean).forEach { m ->
            val attrs = m.groupValues[1]
            val n = Regex("""\bname\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.getOrNull(1)
            val v = Regex("""\bvalue\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.getOrNull(1)
            if (!n.isNullOrBlank() && v != null) {
                paramsMap[n.lowercase(Locale.ROOT)] = unwrapCdata(unescapeXmlEntities(v))
            }
        }
        Regex("""<param\b((?:[^>"']|"[^"]*"|'[^']*')*?)(?<!/)>(.*?)</param>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).findAll(clean).forEach { m ->
            val attrs = m.groupValues[1]
            val n = Regex("""\bname\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.getOrNull(1)
            if (!n.isNullOrBlank()) {
                val body = unwrapCdata(unescapeXmlEntities(m.groupValues[2]))
                if (body.isNotBlank()) paramsMap[n.lowercase(Locale.ROOT)] = body
            }
        }

        val brushDefXml = unwrapCdata(unescapeXmlEntities(paramsMap["brush_definition"] ?: clean))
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
        val opacity = (if (rawOp > 1.5f) rawOp / 100f else rawOp).coerceIn(0.01f, 1f)
        val rawFlow = paramsMap["flowvalue"]?.toFloatOrNull() ?: paramsMap["flow"]?.toFloatOrNull() ?: 1f
        val flow = (if (rawFlow > 1.5f) rawFlow / 100f else rawFlow).coerceIn(0.01f, 1f)
        val ratio = (parseXmlFloatAttr(brushDefXml, "ratio") ?: 1f).coerceIn(0.08f, 1f)
        val spikes = (parseXmlFloatAttr(brushDefXml, "spikes")?.toInt() ?: 2).coerceIn(2, 12)
        val scatter = (paramsMap["scatter"]?.toFloatOrNull()
            ?: paramsMap["scatteramount"]?.toFloatOrNull()
            ?: 0f).coerceIn(0f, 2f)
        val rotationParam = paramsMap["rotation"]?.toFloatOrNull()
        val angleDeg = (paramsMap["angle"]?.toFloatOrNull()
            ?: parseXmlFloatAttr(brushDefXml, "angle")
            ?: parseXmlFloatAttr(clean, "angle")
            ?: rotationParam?.takeIf { kotlin.math.abs(it) > 1f }
            ?: 0f).coerceIn(-180f, 180f)
        val angularJitter = (paramsMap["angularjitter"]?.toFloatOrNull()
            ?: paramsMap["rotationjitter"]?.toFloatOrNull()
            ?: rotationParam?.takeIf { kotlin.math.abs(it) <= 1f }
            ?: 0f).coerceIn(0f, 1f)
        val hueJitter = (paramsMap["hue"]?.toFloatOrNull()
            ?: paramsMap["huejitter"]?.toFloatOrNull()
            ?: paramsMap["h/strength"]?.toFloatOrNull()
            ?: 0f).let { if (it > 1.5f) it / 100f else it }.coerceIn(0f, 1f)
        val satJitter = (paramsMap["saturation"]?.toFloatOrNull()
            ?: paramsMap["saturationjitter"]?.toFloatOrNull()
            ?: paramsMap["s/strength"]?.toFloatOrNull()
            ?: 0f).let { if (it > 1.5f) it / 100f else it }.coerceIn(0f, 1f)
        val valJitter = (paramsMap["value"]?.toFloatOrNull()
            ?: paramsMap["valuejitter"]?.toFloatOrNull()
            ?: paramsMap["v/strength"]?.toFloatOrNull()
            ?: 0f).let { if (it > 1.5f) it / 100f else it }.coerceIn(0f, 1f)

        val maskEnabledRaw = paramsMap["maskingbrush/enabled"]?.trim()?.lowercase(Locale.ROOT)
        val dualShapeEnabled = maskEnabledRaw == "true" || maskEnabledRaw == "1"
        val maskCompOp = paramsMap["maskingbrush/compositeop"]?.trim()?.lowercase(Locale.ROOT) ?: ""
        val dualShapeBlendMode = if (
            maskCompOp.contains("combine") ||
            maskCompOp.contains("addition") ||
            maskCompOp == "normal" ||
            maskCompOp == "over"
        ) "combine" else "mask"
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
                dualShapeBlendMode = dualShapeBlendMode,
                hueJitter = hueJitter,
                satJitter = satJitter,
                valJitter = valJitter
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
        val magic = "GIMP".toByteArray(Charsets.US_ASCII)
        var searchFrom = 0
        var sub: BrushPreset? = null
        while (searchFrom <= rawBytes.size - 4) {
            val gimpIdx = indexOfMagic(rawBytes, magic, searchFrom)
            if (gimpIdx < 0) break
            searchFrom = gimpIdx + 1
            if (gimpIdx < 20) continue
            val candidate = gimpIdx - 20
            val avail = rawBytes.size - candidate
            if (avail < 28) continue
            val hdrSize = readI32Be(rawBytes, candidate) ?: continue
            val version = readI32Be(rawBytes, candidate + 4) ?: continue
            val w = readI32Be(rawBytes, candidate + 8) ?: continue
            val h = readI32Be(rawBytes, candidate + 12) ?: continue
            val bpp = readI32Be(rawBytes, candidate + 16) ?: continue
            if (version == 2 && hdrSize in 28..avail && w in 1..4096 && h in 1..4096 && bpp in 1..4) {
                val parsed = parseGbrBytes(rawBytes.copyOfRange(candidate, rawBytes.size), fileName, presetId)
                if (parsed != null) {
                    sub = parsed
                    break
                }
            }
        }
        val resolvedSub = sub ?: return null
        val firstLine = rawBytes.toString(Charsets.US_ASCII).lineSequence().firstOrNull()?.trim().orEmpty()
        val name = if (firstLine.isNotBlank() && firstLine.length < 80) firstLine else resolvedSub.namePt
        return resolvedSub.copy(
            namePt = name,
            shortLabel = name.take(12),
            kritaPaintOpId = "gih_hose",
            dynamicParams = resolvedSub.dynamicParams.copy(angularJitter = 0.25f)
        )
    }

    /**
     * Parses Adobe Photoshop `.abr` sampled brushes (v1/v2 and v6+ `8BIMsamp` with PackBits RLE or raw masks).
     */
    fun parseAbrBytes(rawBytes: ByteArray, fileName: String, startingId: Int = 1001): List<BrushPreset> {
        if (rawBytes.size < 8) return emptyList()
        val version = readU16Be(rawBytes, 0) ?: return emptyList()
        val baseName = fileName.substringBeforeLast('.').replace('_', ' ').ifBlank { "Brush ABR" }
        val results = mutableListOf<BrushPreset>()
        var nextId = startingId

        if (version == 1 || version == 2) {
            val count = (readU16Be(rawBytes, 2) ?: 0).coerceAtMost(128)
            var pos = 4
            for (idx in 0 until count) {
                val brushType = readU16Be(rawBytes, pos) ?: break
                val brushSize = readU32Be(rawBytes, pos + 2)?.toInt() ?: break
                val blockStart = pos + 6
                val blockEnd = blockStart + brushSize
                if (brushSize <= 0 || blockEnd > rawBytes.size) break
                if (brushType == 2) {
                    val metaOff = blockStart + 4
                    val spacingRaw = readU16Be(rawBytes, metaOff) ?: 25
                    val rectOff = if (version == 2) {
                        var p = metaOff + 3
                        val nlen = readU32Be(rawBytes, p)?.toInt() ?: 0
                        p += 4 + (nlen * 2).coerceIn(0, 256)
                        p
                    } else {
                        blockStart + 6
                    }
                    if (rectOff + 19 < blockEnd) {
                        val top = readI32Be(rawBytes, rectOff) ?: 0
                        val left = readI32Be(rawBytes, rectOff + 4) ?: 0
                        val bottom = readI32Be(rawBytes, rectOff + 8) ?: 0
                        val right = readI32Be(rawBytes, rectOff + 12) ?: 0
                        val depth = readU16Be(rawBytes, rectOff + 16) ?: 8
                        val comp = rawBytes[rectOff + 18].toInt() and 0xFF
                        val pixOff = rectOff + 19
                        val w = (right - left).coerceIn(0, 512)
                        val h = (bottom - top).coerceIn(0, 512)
                        if (w > 0 && h > 0 && pixOff < blockEnd) {
                            decodeAbrMask(rawBytes, pixOff, blockEnd, w, h, depth, comp)?.let { alpha ->
                                buildAbrPreset(nextId++, "$baseName #${idx + 1}", w, h, (spacingRaw / 100f).coerceIn(0.04f, 1f), alpha)
                                    ?.let { results.add(it) }
                            }
                        }
                    }
                }
                pos = blockEnd
            }
        } else if (version >= 6) {
            val subVer = readU16Be(rawBytes, 2) ?: 1
            var pos = 4
            while (pos + 12 <= rawBytes.size) {
                if (String(rawBytes, pos, 4, Charsets.US_ASCII) != "8BIM") break
                val tag = String(rawBytes, pos + 4, 4, Charsets.US_ASCII)
                val secLen = readU32Be(rawBytes, pos + 8)?.toInt() ?: break
                val secStart = pos + 12
                val secEnd = secStart + secLen
                if (secLen < 0 || secEnd > rawBytes.size) break
                if (tag == "samp") {
                    var sp = secStart
                    var idx = 0
                    while (sp + 4 <= secEnd && results.size < 128) {
                        val recLen = readU32Be(rawBytes, sp)?.toInt() ?: break
                        val recStart = sp + 4
                        val recEnd = recStart + recLen
                        if (recLen <= 0 || recEnd > secEnd) break
                        val idLen = rawBytes.getOrNull(recStart)?.toInt()?.and(0xFF) ?: 0
                        val afterId = if (subVer == 1) recStart + 1 + idLen + 10 else recStart + 1 + idLen + 10
                        val hdrCand = if (afterId + 19 <= recEnd) afterId else recStart + 47
                        if (hdrCand + 19 < recEnd) {
                            val top = readI32Be(rawBytes, hdrCand) ?: 0
                            val left = readI32Be(rawBytes, hdrCand + 4) ?: 0
                            val bottom = readI32Be(rawBytes, hdrCand + 8) ?: 0
                            val right = readI32Be(rawBytes, hdrCand + 12) ?: 0
                            val depth = readU16Be(rawBytes, hdrCand + 16) ?: 8
                            val comp = rawBytes[hdrCand + 18].toInt() and 0xFF
                            val pixOff = hdrCand + 19
                            val w = (right - left).coerceIn(0, 512)
                            val h = (bottom - top).coerceIn(0, 512)
                            if (w > 0 && h > 0 && pixOff < recEnd) {
                                decodeAbrMask(rawBytes, pixOff, recEnd, w, h, depth, comp)?.let { alpha ->
                                    buildAbrPreset(nextId++, "$baseName #${++idx}", w, h, 0.12f, alpha)
                                        ?.let { results.add(it) }
                                }
                            }
                        }
                        val padded = (recLen + 3) and 3.inv()
                        sp = recStart + padded
                    }
                }
                pos = secEnd
            }
        }
        return results
    }

    private fun buildAbrPreset(
        id: Int,
        name: String,
        w: Int,
        h: Int,
        spacing: Float,
        alphaBytes: ByteArray
    ): BrushPreset? {
        if (alphaBytes.size != w * h) return null
        val pixels = IntArray(w * h) { i -> ((alphaBytes[i].toInt() and 0xFF) shl 24) or 0x00FFFFFF }
        val tipB64 = encodeArgbMaskPngBase64(pixels, w, h) ?: return null
        return BrushPreset(
            id = id,
            namePt = name,
            shortLabel = name.take(12),
            defaultSize = max(w, h).toFloat().coerceIn(8f, 96f),
            defaultOpacity = 1f,
            toolType = ToolType.BRUSH,
            textureNamePt = "Ponta ABR",
            textureSymbol = "A",
            descriptionPt = "Brush .abr ($w×$h)",
            engineKind = KritaBrushEngineKind.BRISTLE_DRY,
            dynamicParams = BrushDynamicParams(
                engineKind = KritaBrushEngineKind.BRISTLE_DRY,
                spacing = spacing,
                shapeKind = "predefined",
                tipStampBase64 = tipB64
            ),
            isImportedKrita = true,
            kritaPaintOpId = "abr_sampled"
        )
    }

    private fun decodeAbrMask(
        src: ByteArray,
        start: Int,
        end: Int,
        w: Int,
        h: Int,
        depthBits: Int,
        compression: Int
    ): ByteArray? {
        val bps = if (depthBits == 16) 2 else 1
        val rowBytes = w * bps
        val expected = rowBytes * h
        if (expected <= 0 || start >= end) return null
        val raw = ByteArray(expected)
        if (compression == 0) {
            if (end - start < expected) return null
            System.arraycopy(src, start, raw, 0, expected)
        } else if (compression == 1) {
            val tableBytes = h * 2
            if (end - start < tableBytes) return null
            var pos = start + tableBytes
            for (row in 0 until h) {
                val rowLen = readU16Be(src, start + row * 2) ?: 0
                val rowEnd = (pos + rowLen).coerceAtMost(end)
                var rpos = pos
                var outIdx = row * rowBytes
                val rowTarget = outIdx + rowBytes
                while (rpos < rowEnd && outIdx < rowTarget) {
                    val n = src[rpos++].toInt()
                    if (n >= 0) {
                        val lit = n + 1
                        val take = minOf(lit, rowEnd - rpos, rowTarget - outIdx)
                        if (take > 0) {
                            System.arraycopy(src, rpos, raw, outIdx, take)
                            outIdx += take
                        }
                        rpos += lit
                    } else if (n != -128) {
                        val rep = (-n) + 1
                        if (rpos < rowEnd) {
                            val v = src[rpos++]
                            val take = minOf(rep, rowTarget - outIdx)
                            for (k in 0 until take) raw[outIdx++] = v
                        } else break
                    }
                }
                pos = rowEnd
            }
        } else {
            return null
        }
        return if (depthBits == 16) {
            ByteArray(w * h) { i -> raw[i * 2] }
        } else raw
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
        put("isBundleBrush", preset.isBundleBrush)
        if (preset.bundleName.isNotBlank()) put("bundleName", preset.bundleName)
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
                iconBase64 = obj.optString("iconBase64", "").ifBlank { null },
                isBundleBrush = obj.optBoolean("isBundleBrush", false),
                bundleName = obj.optString("bundleName", "")
            )
        } catch (_: Exception) {
            null
        }
    }

    fun brushFingerprint(p: BrushPreset): String {
        val d = p.dynamicParams
        val customHash = if (d.customBrushStyle.isNotBlank() || d.dualColorEnabled || d.dualShapeEnabled || d.innerDotsEnabled) {
            d.toCompactJson().hashCode()
        } else 0
        return "${p.namePt.lowercase(Locale.ROOT)}|${p.engineKind.name}|${p.toolType.name}|" +
            "${(d.spacing * 1000).toInt()}|${(d.hardness * 1000).toInt()}|${d.shapeKind}|" +
            "${d.tipStampBase64?.hashCode() ?: 0}|${d.customBrushStyle}|$customHash"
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

    private fun isSqliteSignature(b: ByteArray): Boolean {
        if (b.size < 16) return false
        val magic = "SQLite format 3\u0000"
        return String(b, 0, 16, Charsets.US_ASCII) == magic
    }

    /**
     * Parses Clip Studio `.sut` (SQLite 3 sub-tool) brush files in read-only mode.
     * Deletes the temporary copy in `finally` and provides a safe byte-scan fallback
     * when running on pure JVM unit tests without Android SQLite.
     */
    fun parseSutBytes(rawBytes: ByteArray, fileName: String, startingId: Int = 1001): List<BrushPreset> {
        if (!isSqliteSignature(rawBytes) && !fileName.endsWith(".sut", ignoreCase = true)) {
            return emptyList()
        }
        val fallbackName = urlDecodeSafe(fileName).substringBeforeLast('.')
            .replace('_', ' ')
            .trim()
            .ifBlank { "Sub Tool #$startingId" }

        var parsedName = fallbackName
        var brushSize = 14f
        var opacity = 1f
        var spacing = 0.08f
        var hardness = 0.85f
        var flow = 1f
        var pressureSize = true
        var pressureOpacity = false
        var readFromSqlite = false

        val tmpFile = try {
            File.createTempFile("sut_import_", ".sut").apply { writeBytes(rawBytes) }
        } catch (_: Exception) {
            null
        }

        if (tmpFile != null) {
            var db: android.database.sqlite.SQLiteDatabase? = null
            try {
                db = android.database.sqlite.SQLiteDatabase.openDatabase(
                    tmpFile.absolutePath,
                    null,
                    android.database.sqlite.SQLiteDatabase.OPEN_READONLY
                )
                // Read Node name
                try {
                    db.rawQuery("SELECT NodeName FROM Node WHERE NodeName IS NOT NULL AND length(NodeName) > 0 LIMIT 1", null).use { c ->
                        if (c.moveToFirst()) {
                            val n = c.getString(0)?.trim()
                            if (!n.isNullOrBlank()) {
                                parsedName = n
                                readFromSqlite = true
                            }
                        }
                    }
                } catch (_: Exception) {}

                // Read Variant parameters if table exists
                try {
                    db.rawQuery("SELECT * FROM Variant LIMIT 1", null).use { c ->
                        if (c.moveToFirst()) {
                            readFromSqlite = true
                            val cols = c.columnNames
                            fun doubleCol(vararg names: String): Double? {
                                for (target in names) {
                                    val idx = cols.indexOfFirst { it.equals(target, ignoreCase = true) }
                                    if (idx >= 0 && !c.isNull(idx)) {
                                        return try { c.getDouble(idx) } catch (_: Exception) { null }
                                    }
                                }
                                return null
                            }
                            fun intCol(vararg names: String): Int? {
                                for (target in names) {
                                    val idx = cols.indexOfFirst { it.equals(target, ignoreCase = true) }
                                    if (idx >= 0 && !c.isNull(idx)) {
                                        return try { c.getInt(idx) } catch (_: Exception) { null }
                                    }
                                }
                                return null
                            }
                            doubleCol("BrushSize", "Size")?.let {
                                if (it.isFinite() && it > 0.2) brushSize = it.toFloat().coerceIn(1f, 120f)
                            }
                            intCol("Opacity", "BrushOpacity")?.let {
                                opacity = (if (it > 1) it / 100f else it.toFloat()).coerceIn(0.05f, 1f)
                            }
                            doubleCol("BrushInterval", "Interval")?.let {
                                spacing = (if (it > 1.0) (it / 100.0).toFloat() else it.toFloat()).coerceIn(0.01f, 1.5f)
                            }
                            intCol("BrushHardness", "Hardness")?.let {
                                hardness = (it / 100f).coerceIn(0.05f, 1f)
                            }
                            intCol("BrushFlow", "Flow")?.let {
                                flow = (if (it > 1) it / 100f else it.toFloat()).coerceIn(0.05f, 1f)
                            }
                            intCol("BrushUseSize", "UsePressureSize")?.let { pressureSize = it != 0 }
                            intCol("BrushUseOpacity", "UsePressureOpacity")?.let { pressureOpacity = it != 0 }
                        }
                    }
                } catch (_: Exception) {}
            } catch (_: Throwable) {
                // Pure JVM unit test or invalid SQLite container; fallback scan below.
            } finally {
                try { db?.close() } catch (_: Exception) {}
                try { tmpFile.delete() } catch (_: Exception) {}
            }
        }

        if (!readFromSqlite && isSqliteSignature(rawBytes)) {
            // Safe lightweight metadata inference from SQLite pages
            val ascii = String(rawBytes, 0, minOf(rawBytes.size, 65536), Charsets.ISO_8859_1)
            val lower = ascii.lowercase(Locale.ROOT)
            if (lower.contains("eraser") || lower.contains("borracha")) {
                hardness = 0.9f
            } else if (lower.contains("airbrush") || lower.contains("aerog")) {
                hardness = 0.18f
                opacity = 0.55f
            } else if (lower.contains("pencil") || lower.contains("lapis")) {
                hardness = 0.72f
                opacity = 0.85f
            }
        }

        val lowerName = parsedName.lowercase(Locale.ROOT)
        val toolType = when {
            lowerName.contains("eraser") || lowerName.contains("borracha") -> ToolType.ERASER
            lowerName.contains("pencil") || lowerName.contains("lápis") || lowerName.contains("lapis") -> ToolType.PENCIL
            lowerName.contains("pen") || lowerName.contains("ink") || lowerName.contains("nanquim") -> ToolType.PEN
            else -> ToolType.BRUSH
        }
        val engineKind = when {
            lowerName.contains("airbrush") || hardness < 0.3f -> KritaBrushEngineKind.AIRBRUSH_SOFT
            lowerName.contains("water") || lowerName.contains("blend") || lowerName.contains("aquarela") -> KritaBrushEngineKind.BLENDER_WET_SOFT
            lowerName.contains("pencil") || lowerName.contains("charcoal") || lowerName.contains("chalk") -> KritaBrushEngineKind.CHALK_GRAINY
            lowerName.contains("pen") || lowerName.contains("ink") || lowerName.contains("g-pen") -> KritaBrushEngineKind.INK_GPEN
            else -> KritaBrushEngineKind.PIXEL_ROUND_SIZE
        }

        val params = BrushDynamicParams(
            engineKind = engineKind,
            spacing = spacing,
            hardness = hardness,
            flow = flow,
            opacityScale = if (pressureOpacity) 0.85f else 1f,
            taperStrength = if (toolType == ToolType.PEN && pressureSize) 0.65f else if (pressureSize) 0.25f else 0f
        )

        return listOf(
            BrushPreset(
                id = startingId,
                namePt = parsedName,
                shortLabel = parsedName.take(12),
                defaultSize = brushSize,
                defaultOpacity = opacity,
                toolType = toolType,
                textureNamePt = "Sub Tool (.sut)",
                textureSymbol = "S",
                descriptionPt = "Pincel importado (.sut)",
                engineKind = engineKind,
                dynamicParams = params,
                isImportedKrita = true,
                kritaPaintOpId = "sut_subtool"
            )
        )
    }

    private fun isAbrSignature(b: ByteArray): Boolean {
        if (b.size < 16) return false
        val ver = readU16Be(b, 0) ?: return false
        return if (ver == 1 || ver == 2) {
            val count = readU16Be(b, 2) ?: 0
            count in 1..2048
        } else if (ver >= 6 && ver <= 12) {
            String(b, 4, 4, Charsets.US_ASCII) == "8BIM"
        } else false
    }

    private fun readU16Be(b: ByteArray, off: Int): Int? =
        if (off + 2 <= b.size) ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF) else null

    private fun readI32Be(b: ByteArray, off: Int): Int? =
        if (off + 4 <= b.size) ByteBuffer.wrap(b, off, 4).order(ByteOrder.BIG_ENDIAN).getInt() else null

    private fun readU32Be(b: ByteArray, off: Int): Long? =
        readI32Be(b, off)?.let { it.toLong() and 0xFFFFFFFFL }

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
                if (kw.equals("preset", ignoreCase = true) || kw.equals("krita_preset", ignoreCase = true)) {
                    when (type) {
                        "tEXt" -> if (nul + 1 < end) return String(bytes, nul + 1, end - (nul + 1), Charsets.UTF_8)
                        "zTXt" -> if (nul + 2 < end) return decompressZlib(bytes, nul + 2, end - (nul + 2))
                        "iTXt" -> {
                            // keyword \0 comp_flag(1) comp_method(1) lang \0 translated_kw \0 text
                            if (nul + 3 < end) {
                                val compFlag = bytes[nul + 1].toInt() and 0xFF
                                var p = nul + 3
                                while (p < end && bytes[p] != 0.toByte()) p++ // skip lang tag
                                p++ // skip nul
                                while (p < end && bytes[p] != 0.toByte()) p++ // skip translated kw
                                p++ // skip nul
                                if (p < end) {
                                    return if (compFlag == 1) decompressZlib(bytes, p, end - p)
                                    else String(bytes, p, end - p, Charsets.UTF_8)
                                }
                            }
                        }
                    }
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

    private fun extractGbrTipBase64(bytes: ByteArray, w: Int, h: Int, declaredBpp: Int, hdr: Int): String? {
        val count = w * h
        val avail = bytes.size - hdr
        if (count <= 0 || avail < count) return null
        val bpp = if (avail >= count * declaredBpp) declaredBpp else 1
        val pixels = IntArray(count)
        when (bpp) {
            1 -> {
                for (i in 0 until count) {
                    val a = bytes[hdr + i].toInt() and 0xFF
                    pixels[i] = (a shl 24) or 0x00FFFFFF
                }
            }
            2 -> {
                for (i in 0 until count) {
                    val off = hdr + i * 2
                    val hi = bytes[off].toInt() and 0xFF
                    pixels[i] = (hi shl 24) or 0x00FFFFFF
                }
            }
            3 -> {
                val corners = intArrayOf(0, (w - 1).coerceAtLeast(0), (count - w).coerceAtLeast(0), count - 1)
                var cornerSum = 0
                for (ci in corners) {
                    val off = hdr + ci * 3
                    val r = bytes[off].toInt() and 0xFF
                    val g = bytes[off + 1].toInt() and 0xFF
                    val b = bytes[off + 2].toInt() and 0xFF
                    cornerSum += (r * 77 + g * 150 + b * 29) ushr 8
                }
                val lightBg = (cornerSum / 4) > 127
                for (i in 0 until count) {
                    val off = hdr + i * 3
                    val r = bytes[off].toInt() and 0xFF
                    val g = bytes[off + 1].toInt() and 0xFF
                    val b = bytes[off + 2].toInt() and 0xFF
                    val lum = (r * 77 + g * 150 + b * 29) ushr 8
                    val a = (if (lightBg) 255 - lum else lum).coerceIn(0, 255)
                    pixels[i] = (a shl 24) or 0x00FFFFFF
                }
            }
            else -> {
                val hasAlpha = (0 until count).any { i -> (bytes[hdr + i * 4 + 3].toInt() and 0xFF) < 250 }
                if (hasAlpha) {
                    for (i in 0 until count) {
                        val a = bytes[hdr + i * 4 + 3].toInt() and 0xFF
                        pixels[i] = (a shl 24) or 0x00FFFFFF
                    }
                } else {
                    val corners = intArrayOf(0, (w - 1).coerceAtLeast(0), (count - w).coerceAtLeast(0), count - 1)
                    var cornerSum = 0
                    for (ci in corners) {
                        val off = hdr + ci * 4
                        val r = bytes[off].toInt() and 0xFF
                        val g = bytes[off + 1].toInt() and 0xFF
                        val b = bytes[off + 2].toInt() and 0xFF
                        cornerSum += (r * 77 + g * 150 + b * 29) ushr 8
                    }
                    val lightBg = (cornerSum / 4) > 127
                    for (i in 0 until count) {
                        val off = hdr + i * 4
                        val r = bytes[off].toInt() and 0xFF
                        val g = bytes[off + 1].toInt() and 0xFF
                        val b = bytes[off + 2].toInt() and 0xFF
                        val lum = (r * 77 + g * 150 + b * 29) ushr 8
                        val a = (if (lightBg) 255 - lum else lum).coerceIn(0, 255)
                        pixels[i] = (a shl 24) or 0x00FFFFFF
                    }
                }
            }
        }
        return encodeArgbMaskPngBase64(pixels, w, h)
    }

    private fun extractPngAlphaMaskBase64(bytes: ByteArray): String? {
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val maxDim = 64
        val scale = if (max(bmp.width, bmp.height) > maxDim) {
            maxDim.toFloat() / max(bmp.width, bmp.height).toFloat()
        } else 1f
        val w = (bmp.width * scale).toInt().coerceAtLeast(1)
        val h = (bmp.height * scale).toInt().coerceAtLeast(1)
        val scaled = if (bmp.width != w || bmp.height != h) Bitmap.createScaledBitmap(bmp, w, h, true).also { bmp.recycle() } else bmp
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        scaled.recycle()

        val hasMeaningfulAlpha = pixels.any { ((it ushr 24) and 0xFF) < 250 }
        if (hasMeaningfulAlpha) {
            for (i in pixels.indices) {
                val a = (pixels[i] ushr 24) and 0xFF
                pixels[i] = (a shl 24) or 0x00FFFFFF
            }
        } else {
            val count = w * h
            val corners = intArrayOf(0, (w - 1).coerceAtLeast(0), (count - w).coerceAtLeast(0), (count - 1).coerceAtLeast(0))
            var cornerSum = 0
            for (ci in corners) {
                val p = pixels[ci]
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                cornerSum += (r * 77 + g * 150 + b * 29) ushr 8
            }
            val lightBg = (cornerSum / 4) > 127
            for (i in pixels.indices) {
                val p = pixels[i]
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                val lum = (r * 77 + g * 150 + b * 29) ushr 8
                val maskA = (if (lightBg) 255 - lum else lum).coerceIn(0, 255)
                pixels[i] = (maskA shl 24) or 0x00FFFFFF
            }
        }
        return encodeArgbMaskPngBase64(pixels, w, h)
    }

    private fun encodeArgbMaskPngBase64(pixels: IntArray, w: Int, h: Int): String? {
        return try {
            val bmp = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
            val maxDim = 64
            val scaled = if (max(w, h) > maxDim) {
                val sc = maxDim.toFloat() / max(w, h).toFloat()
                val nw = (w * sc).toInt().coerceAtLeast(1)
                val nh = (h * sc).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(bmp, nw, nh, true).also { bmp.recycle() }
            } else bmp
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
        if (t.startsWith("<![CDATA[")) {
            val end = t.lastIndexOf("]]>")
            if (end > 9) return t.substring(9, end)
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

    private fun indexOfMagic(haystack: ByteArray, needle: ByteArray, startIndex: Int = 0): Int {
        val start = startIndex.coerceAtLeast(0)
        outer@ for (i in start..haystack.size - needle.size) {
            for (j in needle.indices) if (haystack[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }
}
