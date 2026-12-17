package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.BalloonShape
import com.example.model.BalloonTextDirection
import com.example.model.MangaFontAsset
import com.example.model.MangaLooseText
import com.example.model.SpeechBalloon
import java.io.File
import java.io.FileOutputStream
import java.util.Base64
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class BalloonHitTarget {
    NONE,
    BODY,
    RESIZE_CORNER,
    ROTATE_HANDLE,
    TAIL_TIP
}

/**
 * Speech Balloon & Loose SFX Lettering Engine for Kodanima Manga Studio:
 * - 360° rotation, curved quadratic-Bezier tails (`tailCurveFactor`), oval/arch warp (`drawTextOnPath`)
 * - Independent loose SFX texts (`MangaLooseText`) with double outlines
 * - SHA-256 font caching & raw byte extraction for automatic LAN peer font synchronization.
 */
object MangaBalloonEngine {

    private const val MAX_RENDERED_BALLOON_CACHE = 24
    private const val MAX_TYPEFACE_CACHE = 32

    private val balloonBitmapCache = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean {
            if (size > MAX_RENDERED_BALLOON_CACHE && eldest != null) {
                eldest.value.recycle()
                return true
            }
            return false
        }
    }

    private val typefaceCache = object : LinkedHashMap<String, Typeface>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Typeface>?): Boolean {
            return size > MAX_TYPEFACE_CACHE
        }
    }

    @Synchronized
    fun clearCaches() {
        balloonBitmapCache.values.forEach { if (!it.isRecycled) it.recycle() }
        balloonBitmapCache.clear()
        typefaceCache.clear()
    }

    @Synchronized
    fun invalidateTypeface(key: String) {
        typefaceCache.remove(key)
    }

    fun importFontFromUri(context: Context, uri: Uri): MangaFontAsset? {
        val rawName = resolveFileName(context, uri) ?: "manga_font_${System.currentTimeMillis()}.ttf"
        val lower = rawName.lowercase()
        val ext = when {
            lower.endsWith(".otf") -> ".otf"
            lower.endsWith(".ttf") -> ".ttf"
            else -> ".ttf"
        }
        val cleanBase = rawName.removeSuffix(".ttf").removeSuffix(".otf")
            .replace(Regex("[^A-Za-z0-9_ -]"), "_").trim().ifBlank { "MangaFont" }
        val fileName = "${cleanBase}_${UUID.randomUUID().toString().take(6)}$ext"
        val dir = KhqStorageEngine.getFontCacheDirectory(context)
        val outFile = File(dir, fileName)
        return try {
            val fontBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            if (fontBytes.isEmpty()) return null
            val sha256 = MangaPreferencesStore.sha256Hex(fontBytes)
            FileOutputStream(outFile).use { fos -> fos.write(fontBytes) }
            val tf = Typeface.createFromFile(outFile)
            val entryName = "fonts/$fileName"
            synchronized(this) {
                typefaceCache[entryName] = tf
                typefaceCache[sha256] = tf
            }
            MangaFontAsset(
                name = cleanBase,
                entryName = entryName,
                base64Bytes = Base64.getEncoder().encodeToString(fontBytes),
                sha256 = sha256,
                sourceUri = uri.toString()
            )
        } catch (_: Exception) {
            runCatching { outFile.delete() }
            null
        }
    }

    fun extractFontBytes(
        context: Context?,
        fontAssetPath: String,
        fontHashSha256: String,
        embeddedFonts: List<MangaFontAsset>
    ): Pair<String, ByteArray>? {
        val asset = embeddedFonts.firstOrNull {
            (fontHashSha256.isNotBlank() && it.sha256 == fontHashSha256) ||
                (fontAssetPath.isNotBlank() && (it.entryName == fontAssetPath || it.name == fontAssetPath))
        }
        if (asset != null && asset.base64Bytes.isNotBlank()) {
            val decoded = runCatching { Base64.getDecoder().decode(asset.base64Bytes) }.getOrNull()
            if (decoded != null && decoded.isNotEmpty()) {
                val fName = asset.entryName.removePrefix("fonts/").ifBlank { "${asset.name}.ttf" }
                return fName to decoded
            }
        }
        if (context != null) {
            val dir = KhqStorageEngine.getFontCacheDirectory(context)
            val shortName = fontAssetPath.removePrefix("fonts/")
            if (shortName.isNotBlank()) {
                val f = File(dir, shortName)
                if (f.exists() && f.isFile) {
                    val bytes = runCatching { f.readBytes() }.getOrNull()
                    if (bytes != null && bytes.isNotEmpty()) return f.name to bytes
                }
            }
            if (fontHashSha256.isNotBlank()) {
                dir.listFiles { f -> f.isFile }?.forEach { file ->
                    val bytes = runCatching { file.readBytes() }.getOrNull() ?: return@forEach
                    if (bytes.isNotEmpty() && MangaPreferencesStore.sha256Hex(bytes) == fontHashSha256) {
                        return file.name to bytes
                    }
                }
            }
        }
        return null
    }

    @Synchronized
    fun resolveTypeface(
        context: Context?,
        fontAssetPath: String,
        embeddedFonts: List<MangaFontAsset>,
        fontHashSha256: String = ""
    ): Typeface {
        val cacheKey = fontHashSha256.ifBlank { fontAssetPath }
        if (cacheKey.isBlank()) return Typeface.DEFAULT_BOLD
        typefaceCache[cacheKey]?.let { return it }

        val asset = embeddedFonts.firstOrNull {
            (fontHashSha256.isNotBlank() && it.sha256 == fontHashSha256) ||
                (fontAssetPath.isNotBlank() && (it.entryName == fontAssetPath || it.name == fontAssetPath))
        }
        if (asset != null && context != null) {
            val file = File(KhqStorageEngine.getFontCacheDirectory(context), asset.entryName.removePrefix("fonts/"))
            if (!file.exists() && asset.base64Bytes.isNotBlank()) {
                runCatching {
                    val decoded = Base64.getDecoder().decode(asset.base64Bytes)
                    FileOutputStream(file).use { it.write(decoded) }
                }
            }
            if (file.exists() && file.isFile) {
                val loaded = runCatching { Typeface.createFromFile(file) }.getOrNull()
                if (loaded != null) {
                    typefaceCache[cacheKey] = loaded
                    return loaded
                }
            }
        }
        if (context != null) {
            val dir = KhqStorageEngine.getFontCacheDirectory(context)
            val directFile = File(dir, fontAssetPath.removePrefix("fonts/"))
            if (directFile.exists() && directFile.isFile) {
                val loaded = runCatching { Typeface.createFromFile(directFile) }.getOrNull()
                if (loaded != null) {
                    typefaceCache[cacheKey] = loaded
                    return loaded
                }
            }
            if (fontHashSha256.isNotBlank()) {
                dir.listFiles { f -> f.isFile }?.forEach { file ->
                    val bytes = runCatching { file.readBytes() }.getOrNull() ?: return@forEach
                    if (MangaPreferencesStore.sha256Hex(bytes) == fontHashSha256) {
                        val loaded = runCatching { Typeface.createFromFile(file) }.getOrNull()
                        if (loaded != null) {
                            typefaceCache[cacheKey] = loaded
                            return loaded
                        }
                    }
                }
            }
        }
        return Typeface.DEFAULT_BOLD
    }

    fun buildBalloonBodyPath(balloon: SpeechBalloon): Path {
        val left = balloon.centerX - balloon.width * 0.5f
        val top = balloon.centerY - balloon.height * 0.5f
        val right = balloon.centerX + balloon.width * 0.5f
        val bottom = balloon.centerY + balloon.height * 0.5f
        val rect = RectF(left, top, right, bottom)
        val path = Path()

        when (balloon.shape) {
            BalloonShape.OVAL, BalloonShape.WHISPER -> path.addOval(rect, Path.Direction.CW)
            BalloonShape.RECTANGLE, BalloonShape.NARRATION_BOX -> path.addRoundRect(rect, 18f, 18f, Path.Direction.CW)
            BalloonShape.BORDERLESS -> path.addRect(rect, Path.Direction.CW)
            BalloonShape.CLOUD -> {
                val puffs = 14
                val rx = balloon.width * 0.44f
                val ry = balloon.height * 0.44f
                val puffR = (balloon.width.coerceAtMost(balloon.height) * 0.16f).coerceAtLeast(10f)
                path.addOval(
                    RectF(
                        balloon.centerX - rx * 0.78f,
                        balloon.centerY - ry * 0.78f,
                        balloon.centerX + rx * 0.78f,
                        balloon.centerY + ry * 0.78f
                    ),
                    Path.Direction.CW
                )
                for (i in 0 until puffs) {
                    val ang = (2.0 * PI * i) / puffs
                    val cx = balloon.centerX + (cos(ang) * rx).toFloat()
                    val cy = balloon.centerY + (sin(ang) * ry).toFloat()
                    path.addCircle(cx, cy, puffR, Path.Direction.CW)
                }
            }
            BalloonShape.SHOUT_SPIKY -> {
                val spikes = 20
                val rxOuter = balloon.width * 0.56f
                val ryOuter = balloon.height * 0.56f
                val rxInner = balloon.width * 0.38f
                val ryInner = balloon.height * 0.38f
                for (i in 0 until spikes) {
                    val ang = (2.0 * PI * i) / spikes
                    val isPeak = (i % 2 == 0)
                    val rx = if (isPeak) rxOuter else rxInner
                    val ry = if (isPeak) ryOuter else ryInner
                    val px = balloon.centerX + (cos(ang) * rx).toFloat()
                    val py = balloon.centerY + (sin(ang) * ry).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
        }

        if (balloon.hasTail &&
            balloon.shape != BalloonShape.NARRATION_BOX &&
            balloon.shape != BalloonShape.BORDERLESS
        ) {
            val tailPath = Path()
            val angle = atan2(
                balloon.tailTipY - balloon.centerY,
                balloon.tailTipX - balloon.centerX
            )
            val perpAngle = angle + (PI.toFloat() * 0.5f)
            val baseHalfWidth = (balloon.width.coerceAtMost(balloon.height) * 0.12f).coerceIn(10f, 32f)
            val bx = balloon.centerX + cos(angle) * (balloon.width * 0.25f)
            val by = balloon.centerY + sin(angle) * (balloon.height * 0.25f)
            val p1x = bx + cos(perpAngle) * baseHalfWidth
            val p1y = by + sin(perpAngle) * baseHalfWidth
            val p2x = bx - cos(perpAngle) * baseHalfWidth
            val p2y = by - sin(perpAngle) * baseHalfWidth

            val curve = balloon.tailCurveFactor.coerceIn(-1f, 1f)
            if (abs(curve) < 0.05f) {
                tailPath.moveTo(p1x, p1y)
                tailPath.lineTo(balloon.tailTipX, balloon.tailTipY)
                tailPath.lineTo(p2x, p2y)
                tailPath.close()
            } else {
                val tailLen = hypot(balloon.tailTipX - bx, balloon.tailTipY - by).coerceAtLeast(24f)
                val bendDist = tailLen * 0.42f * curve
                val nx = cos(perpAngle) * bendDist
                val ny = sin(perpAngle) * bendDist
                val mid1X = (p1x + balloon.tailTipX) * 0.5f + nx
                val mid1Y = (p1y + balloon.tailTipY) * 0.5f + ny
                val mid2X = (p2x + balloon.tailTipX) * 0.5f + nx * 0.72f
                val mid2Y = (p2y + balloon.tailTipY) * 0.5f + ny * 0.72f
                tailPath.moveTo(p1x, p1y)
                tailPath.quadTo(mid1X, mid1Y, balloon.tailTipX, balloon.tailTipY)
                tailPath.quadTo(mid2X, mid2Y, p2x, p2y)
                tailPath.close()
            }
            path.op(tailPath, Path.Op.UNION)
        }
        return path
    }

    fun drawBalloon(
        canvas: Canvas,
        balloon: SpeechBalloon,
        embeddedFonts: List<MangaFontAsset>,
        context: Context? = null,
        isSelected: Boolean = false
    ) {
        val bodyPath = buildBalloonBodyPath(balloon)
        canvas.save()
        if (abs(balloon.rotationDeg) > 0.1f) {
            canvas.rotate(balloon.rotationDeg, balloon.centerX, balloon.centerY)
        }

        if (balloon.shape != BalloonShape.BORDERLESS) {
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = balloon.fillColor.toInt()
            }
            canvas.drawPath(bodyPath, fillPaint)

            if (balloon.borderWidth > 0f) {
                val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = balloon.borderWidth
                    strokeJoin = Paint.Join.ROUND
                    color = balloon.borderColor.toInt()
                    if (balloon.shape == BalloonShape.WHISPER) {
                        pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
                    }
                }
                canvas.drawPath(bodyPath, strokePaint)
            }
        }

        drawBalloonText(canvas, balloon, embeddedFonts, context)

        if (isSelected) {
            drawSelectionFrameAndHandles(
                canvas = canvas,
                cx = balloon.centerX,
                cy = balloon.centerY,
                w = balloon.width,
                h = balloon.height,
                isLocked = balloon.isLocked,
                tailTip = if (balloon.hasTail) (balloon.tailTipX to balloon.tailTipY) else null
            )
        }
        canvas.restore()
    }

    fun drawBalloonText(
        canvas: Canvas,
        balloon: SpeechBalloon,
        embeddedFonts: List<MangaFontAsset>,
        context: Context? = null
    ) {
        if (balloon.text.isBlank()) return
        val typeface = resolveTypeface(context, balloon.fontAssetPath, embeddedFonts, balloon.fontHashSha256)
        val textSizePx = (balloon.fontSizeSp * 1.4f).coerceIn(14f, 96f)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = textSizePx
            color = balloon.textColor.toInt()
            textAlign = Paint.Align.CENTER
        }
        val outlinePaint = if (balloon.textOutlineWidth > 0.2f) {
            Paint(fillPaint).apply {
                style = Paint.Style.STROKE
                strokeWidth = balloon.textOutlineWidth * 2f
                strokeJoin = Paint.Join.ROUND
                color = balloon.textOutlineColor.toInt()
            }
        } else null

        drawStyledTextBlock(
            canvas = canvas,
            text = balloon.text,
            cx = balloon.centerX,
            cy = balloon.centerY,
            width = balloon.width,
            height = balloon.height,
            textSizePx = textSizePx,
            direction = balloon.textDirection,
            warpCurvature = balloon.textWarpCurvature,
            fillPaint = fillPaint,
            innerOutlinePaint = outlinePaint,
            outerOutlinePaint = null
        )
    }

    fun drawLooseText(
        canvas: Canvas,
        item: MangaLooseText,
        embeddedFonts: List<MangaFontAsset>,
        context: Context? = null,
        isSelected: Boolean = false
    ) {
        val typeface = resolveTypeface(context, item.fontAssetPath, embeddedFonts, item.fontHashSha256)
        val textSizePx = (item.fontSizeSp * 1.4f).coerceIn(14f, 160f)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = textSizePx
            color = item.textColor.toInt()
            textAlign = Paint.Align.CENTER
        }
        val innerOutline = if (item.outlineWidth > 0.2f) {
            Paint(fillPaint).apply {
                style = Paint.Style.STROKE
                strokeWidth = item.outlineWidth * 2f
                strokeJoin = Paint.Join.ROUND
                color = item.outlineColor.toInt()
            }
        } else null
        val outerOutline = if (item.outerOutlineWidth > 0.2f) {
            Paint(fillPaint).apply {
                style = Paint.Style.STROKE
                strokeWidth = (item.outlineWidth + item.outerOutlineWidth) * 2.2f
                strokeJoin = Paint.Join.ROUND
                color = item.outerOutlineColor.toInt()
            }
        } else null

        canvas.save()
        if (abs(item.rotationDeg) > 0.1f) {
            canvas.rotate(item.rotationDeg, item.x, item.y)
        }
        if (item.text.isNotBlank()) {
            drawStyledTextBlock(
                canvas = canvas,
                text = item.text,
                cx = item.x,
                cy = item.y,
                width = item.width,
                height = item.height,
                textSizePx = textSizePx,
                direction = item.textDirection,
                warpCurvature = item.warpCurvature,
                fillPaint = fillPaint,
                innerOutlinePaint = innerOutline,
                outerOutlinePaint = outerOutline
            )
        }
        if (isSelected) {
            drawSelectionFrameAndHandles(
                canvas = canvas,
                cx = item.x,
                cy = item.y,
                w = item.width,
                h = item.height,
                isLocked = item.isLocked,
                tailTip = null
            )
        }
        canvas.restore()
    }

    private fun drawStyledTextBlock(
        canvas: Canvas,
        text: String,
        cx: Float,
        cy: Float,
        width: Float,
        height: Float,
        textSizePx: Float,
        direction: BalloonTextDirection,
        warpCurvature: Float,
        fillPaint: Paint,
        innerOutlinePaint: Paint?,
        outerOutlinePaint: Paint?
    ) {
        when (direction) {
            BalloonTextDirection.HORIZONTAL -> {
                val maxLineWidth = (width * 0.82f).coerceAtLeast(36f)
                val lines = wrapHorizontalLines(text, fillPaint, maxLineWidth)
                val lineHeight = textSizePx * 1.2f
                val startY = cy - ((lines.size - 1) * lineHeight * 0.5f) + textSizePx * 0.34f
                val archOffset = warpCurvature.coerceIn(-1f, 1f) * (height * 0.42f).coerceAtLeast(24f)

                for ((idx, line) in lines.withIndex()) {
                    val y = startY + idx * lineHeight
                    if (abs(warpCurvature) > 0.04f) {
                        val arcPath = Path().apply {
                            moveTo(cx - maxLineWidth * 0.52f, y)
                            quadTo(cx, y - archOffset, cx + maxLineWidth * 0.52f, y)
                        }
                        outerOutlinePaint?.let { canvas.drawTextOnPath(line, arcPath, 0f, 0f, it) }
                        innerOutlinePaint?.let { canvas.drawTextOnPath(line, arcPath, 0f, 0f, it) }
                        canvas.drawTextOnPath(line, arcPath, 0f, 0f, fillPaint)
                    } else {
                        outerOutlinePaint?.let { canvas.drawText(line, cx, y, it) }
                        innerOutlinePaint?.let { canvas.drawText(line, cx, y, it) }
                        canvas.drawText(line, cx, y, fillPaint)
                    }
                }
            }
            BalloonTextDirection.VERTICAL -> {
                val chars = text.replace("\r", "").toCharArray()
                val usableHeight = (height * 0.80f).coerceAtLeast(textSizePx * 1.5f)
                val stepY = textSizePx * 1.08f
                val maxCharsPerCol = (usableHeight / stepY).toInt().coerceAtLeast(1)
                val columns = ArrayList<List<Char>>()
                var current = ArrayList<Char>()
                for (c in chars) {
                    if (c == '\n') {
                        columns.add(current)
                        current = ArrayList()
                    } else {
                        current.add(c)
                        if (current.size >= maxCharsPerCol) {
                            columns.add(current)
                            current = ArrayList()
                        }
                    }
                }
                if (current.isNotEmpty()) columns.add(current)
                val colSpacing = textSizePx * 1.22f
                val totalColsWidth = (columns.size - 1) * colSpacing
                val rightMostX = cx + totalColsWidth * 0.5f
                val archX = warpCurvature.coerceIn(-1f, 1f) * (width * 0.18f)
                for ((cIdx, col) in columns.withIndex()) {
                    val baseX = rightMostX - cIdx * colSpacing
                    val topY = cy - ((col.size - 1) * stepY * 0.5f) + textSizePx * 0.34f
                    for ((rIdx, ch) in col.withIndex()) {
                        val s = ch.toString()
                        val cyChar = topY + rIdx * stepY
                        val normY = if (col.size <= 1) 0f else (rIdx.toFloat() / (col.size - 1)) * 2f - 1f
                        val charX = baseX + (1f - normY * normY) * archX
                        outerOutlinePaint?.let { canvas.drawText(s, charX, cyChar, it) }
                        innerOutlinePaint?.let { canvas.drawText(s, charX, cyChar, it) }
                        canvas.drawText(s, charX, cyChar, fillPaint)
                    }
                }
            }
        }
    }

    private fun drawSelectionFrameAndHandles(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        w: Float,
        h: Float,
        isLocked: Boolean,
        tailTip: Pair<Float, Float>?
    ) {
        val left = cx - w * 0.5f
        val top = cy - h * 0.5f
        val right = cx + w * 0.5f
        val bottom = cy + h * 0.5f

        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = if (isLocked) 0xFFFF5252.toInt() else 0xFF00D2FF.toInt()
        }
        canvas.drawRect(left, top, right, bottom, boxPaint)

        if (!isLocked) {
            val resizePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = 0xFF00D2FF.toInt()
            }
            canvas.drawCircle(right, bottom, 13f, resizePaint)

            // 360-degree rotation handle above top-center
            val rotY = top - 38f
            canvas.drawLine(cx, top, cx, rotY, boxPaint)
            val rotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = 0xFF00E676.toInt()
            }
            canvas.drawCircle(cx, rotY, 13f, rotPaint)

            if (tailTip != null) {
                val tailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = 0xFFFF7A00.toInt()
                }
                canvas.drawCircle(tailTip.first, tailTip.second, 13f, tailPaint)
            }
        }
    }

    private fun toLocalCoords(wx: Float, wy: Float, cx: Float, cy: Float, rotationDeg: Float): Pair<Float, Float> {
        val rad = Math.toRadians((-rotationDeg).toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val dx = wx - cx
        val dy = wy - cy
        return (dx * cosA - dy * sinA) to (dx * sinA + dy * cosA)
    }

    fun hitTestBalloonHandle(
        balloon: SpeechBalloon,
        wx: Float,
        wy: Float,
        handleRadius: Float = 36f
    ): BalloonHitTarget {
        val (lx, ly) = toLocalCoords(wx, wy, balloon.centerX, balloon.centerY, balloon.rotationDeg)
        val halfW = balloon.width * 0.5f
        val halfH = balloon.height * 0.5f
        if (!balloon.isLocked) {
            if (balloon.hasTail && hypot(lx - (balloon.tailTipX - balloon.centerX), ly - (balloon.tailTipY - balloon.centerY)) <= handleRadius) {
                return BalloonHitTarget.TAIL_TIP
            }
            if (hypot(lx, ly - (-halfH - 38f)) <= handleRadius) {
                return BalloonHitTarget.ROTATE_HANDLE
            }
            if (hypot(lx - halfW, ly - halfH) <= handleRadius) {
                return BalloonHitTarget.RESIZE_CORNER
            }
        }
        if (abs(lx) <= halfW + 18f && abs(ly) <= halfH + 18f) {
            return BalloonHitTarget.BODY
        }
        return BalloonHitTarget.NONE
    }

    fun hitTestLooseTextHandle(
        item: MangaLooseText,
        wx: Float,
        wy: Float,
        handleRadius: Float = 36f
    ): BalloonHitTarget {
        val (lx, ly) = toLocalCoords(wx, wy, item.x, item.y, item.rotationDeg)
        val halfW = item.width * 0.5f
        val halfH = item.height * 0.5f
        if (!item.isLocked) {
            if (hypot(lx, ly - (-halfH - 38f)) <= handleRadius) {
                return BalloonHitTarget.ROTATE_HANDLE
            }
            if (hypot(lx - halfW, ly - halfH) <= handleRadius) {
                return BalloonHitTarget.RESIZE_CORNER
            }
        }
        if (abs(lx) <= halfW + 18f && abs(ly) <= halfH + 18f) {
            return BalloonHitTarget.BODY
        }
        return BalloonHitTarget.NONE
    }

    private fun wrapHorizontalLines(text: String, paint: Paint, maxWidth: Float): List<String> {
        val result = ArrayList<String>()
        for (paragraph in text.split('\n')) {
            val words = paragraph.split(' ')
            var current = StringBuilder()
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) <= maxWidth || current.isEmpty()) {
                    current = StringBuilder(candidate)
                } else {
                    result.add(current.toString())
                    current = StringBuilder(word)
                }
            }
            result.add(current.toString())
        }
        return result
    }

    private fun resolveFileName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull()
    }
}
