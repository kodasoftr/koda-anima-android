package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.BalloonShape
import com.example.model.BalloonTextDirection
import com.example.model.MangaFontAsset
import com.example.model.SpeechBalloon
import java.io.File
import java.io.FileOutputStream
import java.util.Base64
import java.util.UUID
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Speech Balloon & Lettering Engine for Kodanima Manga Studio:
 * - Builds vector paths for Oval, Rectangle, Cloud, Shout/Spiky, Narration, and Borderless balloons
 * - Renders editable pointer tails seamlessly merged into balloon shapes
 * - Supports `.ttf`/`.otf` font loading via SAF & embedding into `.khq`
 * - Horizontal & Vertical Japanese/Manga column lettering with text outline & bounded LRU Bitmap cache.
 */
object MangaBalloonEngine {

    private const val MAX_RENDERED_BALLOON_CACHE = 24
    private const val MAX_TYPEFACE_CACHE = 16

    private val balloonBitmapCache = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean {
            if (size > MAX_RENDERED_BALLOON_CACHE && eldest != null) {
                eldest.value.recycle()
                return true
            }
            return false
        }
    }

    private val typefaceCache = object : LinkedHashMap<String, Typeface>(8, 0.75f, true) {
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
            FileOutputStream(outFile).use { fos -> fos.write(fontBytes) }
            val tf = Typeface.createFromFile(outFile)
            val entryName = "fonts/$fileName"
            synchronized(this) {
                typefaceCache[entryName] = tf
            }
            MangaFontAsset(
                name = cleanBase,
                entryName = entryName,
                base64Bytes = Base64.getEncoder().encodeToString(fontBytes)
            )
        } catch (_: Exception) {
            runCatching { outFile.delete() }
            null
        }
    }

    @Synchronized
    fun resolveTypeface(
        context: Context?,
        fontAssetPath: String,
        embeddedFonts: List<MangaFontAsset>
    ): Typeface {
        if (fontAssetPath.isBlank()) return Typeface.DEFAULT_BOLD
        typefaceCache[fontAssetPath]?.let { return it }
        val asset = embeddedFonts.firstOrNull {
            it.entryName == fontAssetPath || it.name == fontAssetPath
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
                    typefaceCache[fontAssetPath] = loaded
                    return loaded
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
            BalloonShape.OVAL -> path.addOval(rect, Path.Direction.CW)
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
            tailPath.moveTo(p1x, p1y)
            tailPath.lineTo(balloon.tailTipX, balloon.tailTipY)
            tailPath.lineTo(p2x, p2y)
            tailPath.close()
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
                }
                canvas.drawPath(bodyPath, strokePaint)
            }
        }

        drawBalloonText(canvas, balloon, embeddedFonts, context)

        if (isSelected) {
            val selPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3f
                color = 0xFF00D2FF.toInt()
            }
            canvas.drawPath(bodyPath, selPaint)
            if (balloon.hasTail) {
                val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = 0xFFFF7A00.toInt()
                }
                canvas.drawCircle(balloon.tailTipX, balloon.tailTipY, 12f, handlePaint)
            }
        }
    }

    fun drawBalloonText(
        canvas: Canvas,
        balloon: SpeechBalloon,
        embeddedFonts: List<MangaFontAsset>,
        context: Context? = null
    ) {
        if (balloon.text.isBlank()) return
        val typeface = resolveTypeface(context, balloon.fontAssetPath, embeddedFonts)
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

        when (balloon.textDirection) {
            BalloonTextDirection.HORIZONTAL -> {
                val maxLineWidth = (balloon.width * 0.78f).coerceAtLeast(32f)
                val lines = wrapHorizontalLines(balloon.text, fillPaint, maxLineWidth)
                val lineHeight = textSizePx * 1.2f
                val startY = balloon.centerY - ((lines.size - 1) * lineHeight * 0.5f) + textSizePx * 0.34f
                for ((idx, line) in lines.withIndex()) {
                    val y = startY + idx * lineHeight
                    outlinePaint?.let { canvas.drawText(line, balloon.centerX, y, it) }
                    canvas.drawText(line, balloon.centerX, y, fillPaint)
                }
            }
            BalloonTextDirection.VERTICAL -> {
                val chars = balloon.text.replace("\r", "").toCharArray()
                val usableHeight = (balloon.height * 0.78f).coerceAtLeast(textSizePx * 1.5f)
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
                val rightMostX = balloon.centerX + totalColsWidth * 0.5f
                for ((cIdx, col) in columns.withIndex()) {
                    val cx = rightMostX - cIdx * colSpacing
                    val topY = balloon.centerY - ((col.size - 1) * stepY * 0.5f) + textSizePx * 0.34f
                    for ((rIdx, ch) in col.withIndex()) {
                        val s = ch.toString()
                        val cy = topY + rIdx * stepY
                        outlinePaint?.let { canvas.drawText(s, cx, cy, it) }
                        canvas.drawText(s, cx, cy, fillPaint)
                    }
                }
            }
        }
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
