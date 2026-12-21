package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.net.Uri
import com.example.model.AnimationProject
import com.example.model.AssetLibraryCategory
import com.example.model.CanvasDeformTool
import com.example.model.DrawingStroke
import com.example.model.GraphCurveState
import com.example.model.MotionPathCurve
import com.example.model.PostFxSettings
import com.example.model.ProAnimationBundle
import com.example.model.ReusableAssetItem
import com.example.model.StrokePoint
import com.example.model.Symmetry2DMode
import com.example.model.ToolType
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

data class TwoBoneIkResult(
    val jointX: Float,
    val jointY: Float,
    val endX: Float,
    val endY: Float,
    val rootAngleDeg: Float,
    val jointAngleDeg: Float
)

data class MotionPathSample(
    val xNorm: Float,
    val yNorm: Float,
    val tangentDeg: Float
)

/**
 * Pure math & persistence engine for Koda Anima Pro Animation features:
 * 2D Symmetry, 2-Bone Analytical IK, Cubic Bezier Graph Curves, Motion Paths,
 * Liquify/Deform stroke warps, Post-FX color matrices, Reusable Assets,
 * SVG vector export, APNG alpha animation export, and local ZIP Backup/Restore.
 */
object ProAnimationEngine {

    // ------------------------------------------------------------------------
    // 1. 2D SYMMETRY STROKE MIRRORING (HORIZONTAL / VERTICAL / QUAD / RADIAL)
    // ------------------------------------------------------------------------

    fun mirrorStrokePoints(
        points: List<StrokePoint>,
        mode: Symmetry2DMode,
        radialCount: Int,
        centerX: Float,
        centerY: Float
    ): List<List<StrokePoint>> {
        if (points.isEmpty() || mode == Symmetry2DMode.OFF) return emptyList()
        return when (mode) {
            Symmetry2DMode.OFF -> emptyList()
            Symmetry2DMode.HORIZONTAL -> listOf(
                points.map { it.copy(x = 2f * centerX - it.x) }
            )
            Symmetry2DMode.VERTICAL -> listOf(
                points.map { it.copy(y = 2f * centerY - it.y) }
            )
            Symmetry2DMode.QUAD -> listOf(
                points.map { it.copy(x = 2f * centerX - it.x) },
                points.map { it.copy(y = 2f * centerY - it.y) },
                points.map { it.copy(x = 2f * centerX - it.x, y = 2f * centerY - it.y) }
            )
            Symmetry2DMode.RADIAL -> {
                val n = radialCount.coerceIn(3, 12)
                val step = (2.0 * PI) / n
                (1 until n).map { k ->
                    val ang = step * k
                    val ca = cos(ang).toFloat()
                    val sa = sin(ang).toFloat()
                    points.map { pt ->
                        val dx = pt.x - centerX
                        val dy = pt.y - centerY
                        pt.copy(
                            x = centerX + dx * ca - dy * sa,
                            y = centerY + dx * sa + dy * ca
                        )
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------------
    // 2. TWO-BONE ANALYTICAL INVERSE KINEMATICS (LAW OF COSINES)
    // ------------------------------------------------------------------------

    fun solveTwoBoneIk(
        rootX: Float,
        rootY: Float,
        len1: Float,
        len2: Float,
        targetX: Float,
        targetY: Float,
        flipBend: Boolean = false
    ): TwoBoneIkResult {
        val safeL1 = len1.coerceAtLeast(1f)
        val safeL2 = len2.coerceAtLeast(1f)
        val dx = targetX - rootX
        val dy = targetY - rootY
        val rawDist = hypot(dx, dy).coerceAtLeast(0.001f)
        val minReach = kotlin.math.abs(safeL1 - safeL2) + 0.5f
        val maxReach = (safeL1 + safeL2 - 0.5f).coerceAtLeast(minReach)
        val d = rawDist.coerceIn(minReach, maxReach)

        val baseAngle = atan2(dy, dx)
        val cosA = ((safeL1 * safeL1 + d * d - safeL2 * safeL2) / (2f * safeL1 * d)).coerceIn(-1f, 1f)
        val angleA = acos(cosA)
        val dirSign = if (flipBend) -1f else 1f
        val rootAngle = baseAngle + dirSign * angleA

        val jx = rootX + cos(rootAngle) * safeL1
        val jy = rootY + sin(rootAngle) * safeL1
        val ex = rootX + (dx / rawDist) * d
        val ey = rootY + (dy / rawDist) * d
        val jointAngle = atan2(ey - jy, ex - jx)

        return TwoBoneIkResult(
            jointX = jx,
            jointY = jy,
            endX = ex,
            endY = ey,
            rootAngleDeg = Math.toDegrees(rootAngle.toDouble()).toFloat(),
            jointAngleDeg = Math.toDegrees(jointAngle.toDouble()).toFloat()
        )
    }

    // ------------------------------------------------------------------------
    // 3. CUBIC BEZIER GRAPH CURVE & MOTION PATH SAMPLING
    // ------------------------------------------------------------------------

    fun evalCubicBezierY(tInput: Float, curve: GraphCurveState): Float {
        val t = tInput.coerceIn(0f, 1f)
        // Solve x(u) = t via fast binary search for monotonic curves
        var lo = 0f
        var hi = 1f
        var u = t
        repeat(12) {
            u = (lo + hi) * 0.5f
            val x = cubic1D(u, curve.p1X, curve.p2X)
            if (x < t) lo = u else hi = u
        }
        return cubic1D(u, curve.p1Y, curve.p2Y)
    }

    private fun cubic1D(u: Float, p1: Float, p2: Float): Float {
        val inv = 1f - u
        return 3f * inv * inv * u * p1 + 3f * inv * u * u * p2 + u * u * u
    }

    fun sampleMotionPath(
        path: MotionPathCurve,
        frameIndex: Int,
        curve: GraphCurveState
    ): MotionPathSample {
        if (path.points.isEmpty()) return MotionPathSample(0.5f, 0.5f, 0f)
        if (path.points.size == 1) return MotionPathSample(path.points[0].x, path.points[0].y, 0f)
        val span = (path.endFrame - path.startFrame).coerceAtLeast(1).toFloat()
        val rawT = ((frameIndex - path.startFrame) / span).coerceIn(0f, 1f)
        val easedT = evalCubicBezierY(rawT, curve).coerceIn(0f, 1f)

        val segCount = path.points.size - 1
        val scaled = easedT * segCount
        val idx = scaled.toInt().coerceIn(0, segCount - 1)
        val localT = (scaled - idx).coerceIn(0f, 1f)
        val a = path.points[idx]
        val b = path.points[idx + 1]
        val x = a.x + (b.x - a.x) * localT
        val y = a.y + (b.y - a.y) * localT
        val tangent = Math.toDegrees(atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble())).toFloat()
        return MotionPathSample(x, y, tangent)
    }

    // ------------------------------------------------------------------------
    // 4. LIQUIFY / DEFORM STROKE WARPING (PUSH / BLOAT / PINCH / SMUDGE)
    // ------------------------------------------------------------------------

    fun applyLiquifyToStrokes(
        strokes: List<DrawingStroke>,
        tool: CanvasDeformTool,
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
        radiusPx: Float,
        strength: Float
    ): List<DrawingStroke> {
        if (tool == CanvasDeformTool.NONE || strokes.isEmpty()) return strokes
        val r = radiusPx.coerceAtLeast(12f)
        val rSq = r * r
        val s = strength.coerceIn(0.05f, 1.0f)
        val pushDx = toX - fromX
        val pushDy = toY - fromY

        return strokes.map { stroke ->
            var changed = false
            val newPts = stroke.points.map { pt ->
                val dx = pt.x - toX
                val dy = pt.y - toY
                val dSq = dx * dx + dy * dy
                if (dSq >= rSq) {
                    pt
                } else {
                    val dist = sqrt(dSq).coerceAtLeast(0.001f)
                    val falloff = (1f - dist / r)
                    val w = falloff * falloff * s
                    changed = true
                    when (tool) {
                        CanvasDeformTool.LIQUIFY_PUSH,
                        CanvasDeformTool.SMUDGE -> pt.copy(
                            x = pt.x + pushDx * w * 0.85f,
                            y = pt.y + pushDy * w * 0.85f
                        )
                        CanvasDeformTool.LIQUIFY_BLOAT -> pt.copy(
                            x = pt.x + (dx / dist) * r * 0.16f * w,
                            y = pt.y + (dy / dist) * r * 0.16f * w
                        )
                        CanvasDeformTool.LIQUIFY_PINCH -> pt.copy(
                            x = pt.x - (dx / dist) * dist * 0.35f * w,
                            y = pt.y - (dy / dist) * dist * 0.35f * w
                        )
                        CanvasDeformTool.BLUR -> {
                            pt // Handled smoothly via stroke width softening below
                        }
                        CanvasDeformTool.NONE -> pt
                    }
                }
            }
            if (!changed) {
                stroke
            } else if (tool == CanvasDeformTool.BLUR) {
                stroke.copy(opacity = (stroke.opacity * (1f - s * 0.12f)).coerceIn(0.15f, 1f))
            } else {
                SelectionGeometryHelper.withRecomputedBounds(stroke.copy(points = newPts))
            }
        }
    }

    fun buildPostFxColorMatrix(fx: PostFxSettings): ColorMatrix {
        val out = ColorMatrix()
        if (!fx.enabled) return out
        val sat = ColorMatrix().apply { setSaturation(fx.saturation.coerceIn(0f, 2f)) }
        val c = fx.contrast.coerceIn(0.5f, 1.8f)
        val b = fx.brightness.coerceIn(-1f, 1f) * 120f + (1f - c) * 128f
        val bc = ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, b,
                0f, c, 0f, 0f, b,
                0f, 0f, c, 0f, b,
                0f, 0f, 0f, 1f, 0f
            )
        )
        out.postConcat(sat)
        out.postConcat(bc)
        return out
    }

    // ------------------------------------------------------------------------
    // 5. PROJECT PRO BUNDLE & GLOBAL REUSABLE ASSET LIBRARY PERSISTENCE
    // ------------------------------------------------------------------------

    fun saveBundle(context: Context, projectId: String, bundle: ProAnimationBundle) {
        runCatching {
            val dir = File(context.filesDir, "pro_anim").apply { mkdirs() }
            val safeId = projectId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            File(dir, "$safeId.json").writeText(bundle.toJson().toString())
        }
    }

    fun loadBundle(context: Context, projectId: String): ProAnimationBundle {
        return runCatching {
            val safeId = projectId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val file = File(File(context.filesDir, "pro_anim"), "$safeId.json")
            if (!file.exists()) ProAnimationBundle()
            else ProAnimationBundle.fromJson(JSONObject(file.readText()))
        }.getOrDefault(ProAnimationBundle())
    }

    fun serializeStrokesCompact(strokes: List<DrawingStroke>): String {
        val arr = JSONArray()
        strokes.forEach { st ->
            arr.put(JSONObject().apply {
                put("id", st.id)
                put("tool", st.tool.name)
                put("color", st.color)
                put("size", st.brushSize.toDouble())
                put("opacity", st.opacity.toDouble())
                val pts = JSONArray()
                st.points.forEach { p ->
                    pts.put(p.x.toDouble())
                    pts.put(p.y.toDouble())
                    pts.put(p.pressure.toDouble())
                }
                put("pts", pts)
            })
        }
        return arr.toString()
    }

    fun deserializeStrokesCompact(json: String): List<DrawingStroke> {
        return runCatching {
            val arr = JSONArray(json)
            val list = ArrayList<DrawingStroke>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val ptsArr = obj.optJSONArray("pts") ?: continue
                val pts = ArrayList<StrokePoint>(ptsArr.length() / 3)
                var j = 0
                while (j + 2 < ptsArr.length()) {
                    pts.add(
                        StrokePoint(
                            x = ptsArr.optDouble(j, 0.0).toFloat(),
                            y = ptsArr.optDouble(j + 1, 0.0).toFloat(),
                            pressure = ptsArr.optDouble(j + 2, 1.0).toFloat().coerceIn(0.1f, 1.5f)
                        )
                    )
                    j += 3
                }
                val tool = ToolType.entries.firstOrNull { it.name == obj.optString("tool") } ?: ToolType.PEN
                list.add(
                    SelectionGeometryHelper.withRecomputedBounds(
                        DrawingStroke(
                            id = UUID.randomUUID().toString(),
                            tool = tool,
                            color = obj.optLong("color", 0xFF000000L),
                            brushSize = obj.optDouble("size", 5.0).toFloat().coerceAtLeast(1f),
                            opacity = obj.optDouble("opacity", 1.0).toFloat().coerceIn(0.05f, 1f),
                            points = pts
                        )
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    fun loadAssets(context: Context): List<ReusableAssetItem> {
        return runCatching {
            val file = File(File(context.filesDir, "pro_assets"), "assets.json")
            if (!file.exists()) return emptyList()
            val arr = JSONArray(file.readText())
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(ReusableAssetItem::fromJson) }
        }.getOrDefault(emptyList())
    }

    fun saveAsset(context: Context, name: String, category: AssetLibraryCategory, strokes: List<DrawingStroke>): List<ReusableAssetItem> {
        val current = loadAssets(context).toMutableList()
        val item = ReusableAssetItem(
            name = name.ifBlank { "Asset ${current.size + 1}" },
            category = category,
            strokeCount = strokes.size,
            strokesJson = serializeStrokesCompact(strokes)
        )
        current.add(0, item)
        persistAssets(context, current)
        return current
    }

    fun deleteAsset(context: Context, assetId: String): List<ReusableAssetItem> {
        val updated = loadAssets(context).filterNot { it.id == assetId }
        persistAssets(context, updated)
        return updated
    }

    private fun persistAssets(context: Context, items: List<ReusableAssetItem>) {
        runCatching {
            val dir = File(context.filesDir, "pro_assets").apply { mkdirs() }
            val arr = JSONArray()
            items.forEach { arr.put(it.toJson()) }
            File(dir, "assets.json").writeText(arr.toString())
        }
    }

    // ------------------------------------------------------------------------
    // 6. REAL SVG VECTOR EXPORT, APNG ALPHA ANIMATION & LOCAL ZIP BACKUP
    // ------------------------------------------------------------------------

    fun exportFrameToSvg(project: AnimationProject, frameIndex: Int, outFile: File): Boolean {
        return runCatching {
            val frame = project.frames.getOrNull(frameIndex) ?: return false
            val w = project.resolution.width.coerceAtLeast(1)
            val h = project.resolution.height.coerceAtLeast(1)
            val sb = StringBuilder(4096)
            sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
            sb.append("""<svg xmlns="http://www.w3.org/2000/svg" width="$w" height="$h" viewBox="0 0 $w $h">""").append('\n')
            frame.layers.filter { it.isVisible }.forEach { layer ->
                sb.append("""  <g opacity="${"%.3f".format(java.util.Locale.US, layer.opacity)}">""").append('\n')
                layer.strokes.forEach { st ->
                    if (st.points.size >= 2 && st.tool != ToolType.ERASER) {
                        val rgb = st.color and 0x00FFFFFFL
                        val hex = String.format(java.util.Locale.US, "#%06X", rgb)
                        val alpha = ((st.color ushr 24) and 0xFFL) / 255.0 * st.opacity
                        sb.append("""    <path fill="none" stroke="$hex" stroke-opacity="${"%.3f".format(java.util.Locale.US, alpha)}" stroke-width="${"%.2f".format(java.util.Locale.US, st.brushSize)}" stroke-linecap="round" stroke-linejoin="round" d="""")
                        st.points.forEachIndexed { idx, p ->
                            sb.append(if (idx == 0) "M " else " L ")
                            sb.append(String.format(java.util.Locale.US, "%.1f %.1f", p.x, p.y))
                        }
                        sb.append("\"/>\n")
                    }
                }
                sb.append("  </g>\n")
            }
            sb.append("</svg>\n")
            outFile.parentFile?.mkdirs()
            outFile.writeText(sb.toString(), Charsets.UTF_8)
            true
        }.getOrDefault(false)
    }

    /**
     * Exports a sequence of ARGB Bitmaps as a real standards-compliant Animated PNG (APNG)
     * with full alpha transparency (`acTL` + `fcTL` + `fdAT` chunks + CRC32 checksums).
     */
    fun exportFramesToApng(bitmaps: List<Bitmap>, fps: Int, outFile: File): Boolean {
        if (bitmaps.isEmpty()) return false
        return runCatching {
            val firstPngBytes = ByteArrayOutputStream().use { bos ->
                bitmaps[0].compress(Bitmap.CompressFormat.PNG, 100, bos)
                bos.toByteArray()
            }
            val pngSig = byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10)
            val delayDen = fps.coerceIn(1, 120).toShort()
            val delayNum: Short = 1
            val w = bitmaps[0].width
            val h = bitmaps[0].height

            outFile.parentFile?.mkdirs()
            FileOutputStream(outFile).use { fos ->
                fos.write(pngSig)
                var seq = 0
                val chunks = parsePngChunks(firstPngBytes)
                var wroteAcTl = false
                for ((type, data) in chunks) {
                    if (type == "IDAT" && !wroteAcTl) {
                        val acTl = ByteBuffer.allocate(8).apply {
                            putInt(bitmaps.size)
                            putInt(0) // infinite loop
                        }.array()
                        writePngChunk(fos, "acTL", acTl)
                        writePngChunk(fos, "fcTL", buildFcTl(seq++, w, h, delayNum, delayDen))
                        wroteAcTl = true
                    }
                    if (type == "IEND") {
                        for (idx in 1 until bitmaps.size) {
                            val nextPng = ByteArrayOutputStream().use { bos ->
                                bitmaps[idx].compress(Bitmap.CompressFormat.PNG, 100, bos)
                                bos.toByteArray()
                            }
                            writePngChunk(fos, "fcTL", buildFcTl(seq++, w, h, delayNum, delayDen))
                            for ((nt, nd) in parsePngChunks(nextPng)) {
                                if (nt == "IDAT") {
                                    val fdAt = ByteBuffer.allocate(4 + nd.size).apply {
                                        putInt(seq++)
                                        put(nd)
                                    }.array()
                                    writePngChunk(fos, "fdAT", fdAt)
                                }
                            }
                        }
                    }
                    writePngChunk(fos, type, data)
                }
            }
            true
        }.getOrDefault(false)
    }

    private fun buildFcTl(seq: Int, w: Int, h: Int, delayNum: Short, delayDen: Short): ByteArray {
        return ByteBuffer.allocate(26).apply {
            putInt(seq)
            putInt(w)
            putInt(h)
            putInt(0) // x_offset
            putInt(0) // y_offset
            putShort(delayNum)
            putShort(delayDen)
            put(1.toByte()) // APNG_DISPOSE_OP_BACKGROUND
            put(0.toByte()) // APNG_BLEND_OP_SOURCE
        }.array()
    }

    private fun parsePngChunks(pngBytes: ByteArray): List<Pair<String, ByteArray>> {
        val out = mutableListOf<Pair<String, ByteArray>>()
        var pos = 8
        while (pos + 12 <= pngBytes.size) {
            val len = ByteBuffer.wrap(pngBytes, pos, 4).int
            if (len < 0 || pos + 12 + len > pngBytes.size) break
            val type = String(pngBytes, pos + 4, 4, Charsets.US_ASCII)
            val data = pngBytes.copyOfRange(pos + 8, pos + 8 + len)
            out.add(type to data)
            pos += 12 + len
        }
        return out
    }

    private fun writePngChunk(out: FileOutputStream, type: String, data: ByteArray) {
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        val crc = CRC32().apply {
            update(typeBytes)
            update(data)
        }.value.toInt()
        out.write(ByteBuffer.allocate(4).putInt(data.size).array())
        out.write(typeBytes)
        out.write(data)
        out.write(ByteBuffer.allocate(4).putInt(crc).array())
    }

    /** Creates a local offline `.zip` backup containing project metadata, pro animation data & assets. */
    fun exportLocalBackupZip(
        context: Context,
        projectName: String,
        projectId: String,
        bundle: ProAnimationBundle,
        outFile: File
    ): Boolean {
        return runCatching {
            outFile.parentFile?.mkdirs()
            ZipOutputStream(FileOutputStream(outFile)).use { zos ->
                zos.putNextEntry(ZipEntry("manifest.json"))
                val manifest = JSONObject().apply {
                    put("app", "Koda Anima")
                    put("projectId", projectId)
                    put("projectName", projectName)
                    put("createdAtMs", System.currentTimeMillis())
                }.toString()
                zos.write(manifest.toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("pro_bundle.json"))
                zos.write(bundle.toJson().toString().toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                val assetsFile = File(File(context.filesDir, "pro_assets"), "assets.json")
                if (assetsFile.exists()) {
                    zos.putNextEntry(ZipEntry("assets.json"))
                    zos.write(assetsFile.readBytes())
                    zos.closeEntry()
                }
            }
            true
        }.getOrDefault(false)
    }

    /** Safely reads a local `.zip` backup (rejects path traversal entries). */
    fun restoreLocalBackupZip(context: Context, uri: Uri): ProAnimationBundle? {
        return runCatching {
            var restoredBundle: ProAnimationBundle? = null
            context.contentResolver.openInputStream(uri)?.use { input ->
                ZipInputStream(input).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val name = entry.name
                        if (!entry.isDirectory && !name.contains("..") && !name.startsWith("/")) {
                            val bytes = zis.readBytes()
                            when (name) {
                                "pro_bundle.json" -> {
                                    restoredBundle = ProAnimationBundle.fromJson(
                                        JSONObject(String(bytes, Charsets.UTF_8))
                                    )
                                }
                                "assets.json" -> {
                                    val dir = File(context.filesDir, "pro_assets").apply { mkdirs() }
                                    File(dir, "assets.json").writeBytes(bytes)
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
            restoredBundle
        }.getOrNull()
    }
}
