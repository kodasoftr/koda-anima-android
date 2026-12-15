package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.util.LruCache
import com.example.model.BackgroundImageFitMode
import com.example.model.CanvasBackgroundSettings
import com.example.model.CanvasBackgroundStyle
import com.example.model.CanvasTexturePattern
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Unified Procedural Paper & Background Texture Engine for both Animation 2D and Manga Studio.
 * Delegates procedural noise rasterization to Rust (`paper_textures.rs`) when loaded and mirrors
 * identically in Kotlin so preview, PNG/JPG/PDF/MP4/GIF exports, and Robolectric tests match.
 */
object PaperTextureEngine {

    private data class PaperCacheKey(
        val w: Int,
        val h: Int,
        val pattern: CanvasTexturePattern,
        val primary: Long,
        val secondary: Long,
        val intensityQuant: Int
    )

    private val textureCache = object : LruCache<PaperCacheKey, Bitmap>(12) {
        override fun entryRemoved(evicted: Boolean, key: PaperCacheKey?, oldValue: Bitmap?, newValue: Bitmap?) {
            if (evicted && oldValue != null && !oldValue.isRecycled) {
                oldValue.recycle()
            }
        }
    }

    private val imageCache = object : LruCache<String, Bitmap>(8) {
        override fun entryRemoved(evicted: Boolean, key: String?, oldValue: Bitmap?, newValue: Bitmap?) {
            if (evicted && oldValue != null && !oldValue.isRecycled) {
                oldValue.recycle()
            }
        }
    }

    fun clearCaches() {
        textureCache.evictAll()
        imageCache.evictAll()
    }

    /**
     * Copies a user-selected Photo Picker URI (`PickVisualMedia`) into app-internal persistent
     * storage (`filesDir/project_backgrounds/`) so permissions never expire across restarts/exports.
     */
    fun copyPickedBackgroundToInternalStorage(context: Context, uri: Uri): String? {
        return try {
            val dir = File(context.filesDir, "project_backgrounds")
            if (!dir.exists()) dir.mkdirs()
            val outFile = File(dir, "bg_${System.currentTimeMillis()}.png")
            context.contentResolver.openInputStream(uri)?.use { input ->
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                val bytes = input.readBytes()
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
                val maxSide = max(boundsOpts.outWidth, boundsOpts.outHeight).coerceAtLeast(1)
                val sample = if (maxSide > 2560) (maxSide / 2560).coerceAtLeast(1) else 1
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                    ?: return null
                FileOutputStream(outFile).use { fos ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
                }
                bmp.recycle()
            }
            if (outFile.exists() && outFile.length() > 0L) Uri.fromFile(outFile).toString() else null
        } catch (_: Throwable) {
            null
        }
    }

    fun drawCheckerboard(
        canvas: Canvas,
        width: Float,
        height: Float,
        cellPx: Float = 20f
    ) {
        if (width <= 0f || height <= 0f) return
        val step = cellPx.coerceIn(10f, 64f)
        val lightPaint = Paint().apply { color = 0xFFFFFFFF.toInt(); style = Paint.Style.FILL }
        val darkPaint = Paint().apply { color = 0xFFD9DFE8.toInt(); style = Paint.Style.FILL }
        canvas.drawRect(0f, 0f, width, height, lightPaint)
        val cols = (width / step).toInt() + 1
        val rows = (height / step).toInt() + 1
        for (r in 0 until rows) {
            val y0 = r * step
            val y1 = min(height, y0 + step)
            for (c in 0 until cols) {
                if (((r + c) and 1) == 1) {
                    val x0 = c * step
                    val x1 = min(width, x0 + step)
                    canvas.drawRect(x0, y0, x1, y1, darkPaint)
                }
            }
        }
    }

    fun renderPaperPatternBitmap(
        width: Int,
        height: Int,
        pattern: CanvasTexturePattern,
        primaryArgb: Long,
        secondaryArgb: Long,
        intensity: Float
    ): Bitmap {
        val w = width.coerceIn(16, 1536)
        val h = height.coerceIn(16, 1536)
        val qInten = (intensity.coerceIn(0f, 1f) * 100f).roundToInt()
        val key = PaperCacheKey(w, h, pattern, primaryArgb, secondaryArgb, qInten)
        textureCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }

        val pixels = IntArray(w * h)
        val renderedByRust = NativeRustBridge.renderPaperTextureArgbNativeOrNull(
            outArgb = pixels,
            width = w,
            height = h,
            patternId = pattern.rustId,
            primaryArgb = primaryArgb.toInt(),
            secondaryArgb = secondaryArgb.toInt(),
            intensity = intensity.coerceIn(0f, 1f)
        )
        if (!renderedByRust) {
            renderPaperTextureKotlin(
                outArgb = pixels,
                width = w,
                height = h,
                pattern = pattern,
                primaryArgb = primaryArgb.toInt(),
                secondaryArgb = secondaryArgb.toInt(),
                intensity = intensity.coerceIn(0f, 1f)
            )
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        textureCache.put(key, bmp)
        return bmp
    }

    fun drawBackgroundSettingsToCanvas(
        canvas: Canvas,
        width: Float,
        height: Float,
        bg: CanvasBackgroundSettings,
        drawCheckerboardWhenTransparent: Boolean = true
    ) {
        if (width <= 0f || height <= 0f) return
        when (bg.style) {
            CanvasBackgroundStyle.TRANSPARENTE -> {
                if (drawCheckerboardWhenTransparent && bg.showTransparencyCheckerboard) {
                    drawCheckerboard(canvas, width, height)
                }
                return
            }
            CanvasBackgroundStyle.IMAGEM -> {
                val basePaint = Paint().apply { color = bg.primaryColor.toInt(); style = Paint.Style.FILL }
                canvas.drawRect(0f, 0f, width, height, basePaint)
                val imgBmp = loadImageBitmapCached(bg.backgroundImageUri)
                if (imgBmp != null && !imgBmp.isRecycled) {
                    drawFittedImage(canvas, imgBmp, width, height, bg.backgroundImageFitMode, bg.backgroundImageOpacity)
                }
            }
            CanvasBackgroundStyle.PAPEL, CanvasBackgroundStyle.TEXTURA -> {
                val effectivePattern = if (bg.texturePattern == CanvasTexturePattern.NENHUMA) {
                    CanvasTexturePattern.SULFITE
                } else {
                    bg.texturePattern
                }
                val aspect = (width / height).coerceIn(0.15f, 6f)
                val maxTexSide = 640
                val texW: Int
                val texH: Int
                if (width >= height) {
                    texW = min(width.roundToInt().coerceAtLeast(64), maxTexSide)
                    texH = (texW / aspect).roundToInt().coerceIn(64, maxTexSide)
                } else {
                    texH = min(height.roundToInt().coerceAtLeast(64), maxTexSide)
                    texW = (texH * aspect).roundToInt().coerceIn(64, maxTexSide)
                }
                val paperBmp = renderPaperPatternBitmap(
                    width = texW,
                    height = texH,
                    pattern = effectivePattern,
                    primaryArgb = bg.primaryColor,
                    secondaryArgb = bg.secondaryColor,
                    intensity = bg.textureIntensity
                )
                val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(paperBmp, null, RectF(0f, 0f, width, height), paint)
                return
            }
            CanvasBackgroundStyle.DEGRADE -> {
                val c1 = bg.primaryColor.toInt()
                val c2 = bg.secondaryColor.toInt()
                val rad = Math.toRadians(bg.gradientAngleDeg.toDouble())
                val dx = cos(rad).toFloat() * width * 0.5f
                val dy = sin(rad).toFloat() * height * 0.5f
                val cx = width * 0.5f
                val cy = height * 0.5f
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = android.graphics.LinearGradient(
                        cx - dx, cy - dy, cx + dx, cy + dy,
                        intArrayOf(c1, c2), null, Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, width, height, p)
            }
            CanvasBackgroundStyle.SOLIDO -> {
                val p = Paint().apply { color = bg.primaryColor.toInt(); style = Paint.Style.FILL }
                canvas.drawRect(0f, 0f, width, height, p)
            }
        }

        if (bg.texturePattern != CanvasTexturePattern.NENHUMA &&
            bg.style != CanvasBackgroundStyle.PAPEL &&
            bg.style != CanvasBackgroundStyle.TEXTURA &&
            bg.textureIntensity > 0.01f
        ) {
            val paperBmp = renderPaperPatternBitmap(
                width = min(width.roundToInt().coerceAtLeast(64), 512),
                height = min(height.roundToInt().coerceAtLeast(64), 512),
                pattern = bg.texturePattern,
                primaryArgb = 0x00FFFFFFL,
                secondaryArgb = bg.secondaryColor,
                intensity = bg.textureIntensity
            )
            val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                alpha = (bg.textureIntensity.coerceIn(0f, 1f) * 140f).roundToInt().coerceIn(10, 180)
            }
            canvas.drawBitmap(paperBmp, null, RectF(0f, 0f, width, height), paint)
        }
    }

    private fun loadImageBitmapCached(uriString: String): Bitmap? {
        if (uriString.isBlank()) return null
        imageCache.get(uriString)?.takeIf { !it.isRecycled }?.let { return it }
        val bmp = try {
            val path = if (uriString.startsWith("file://")) Uri.parse(uriString).path else uriString
            if (!path.isNullOrBlank() && File(path).exists()) {
                BitmapFactory.decodeFile(path)
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
        if (bmp != null) {
            imageCache.put(uriString, bmp)
        }
        return bmp
    }

    private fun drawFittedImage(
        canvas: Canvas,
        bmp: Bitmap,
        dstW: Float,
        dstH: Float,
        fitMode: BackgroundImageFitMode,
        opacity: Float
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        }
        val bw = bmp.width.toFloat().coerceAtLeast(1f)
        val bh = bmp.height.toFloat().coerceAtLeast(1f)
        when (fitMode) {
            BackgroundImageFitMode.STRETCH -> {
                canvas.drawBitmap(bmp, null, RectF(0f, 0f, dstW, dstH), paint)
            }
            BackgroundImageFitMode.CONTAIN -> {
                val scale = min(dstW / bw, dstH / bh)
                val w = bw * scale
                val h = bh * scale
                val l = (dstW - w) * 0.5f
                val t = (dstH - h) * 0.5f
                canvas.drawBitmap(bmp, null, RectF(l, t, l + w, t + h), paint)
            }
            BackgroundImageFitMode.COVER -> {
                val scale = max(dstW / bw, dstH / bh)
                val w = bw * scale
                val h = bh * scale
                val l = (dstW - w) * 0.5f
                val t = (dstH - h) * 0.5f
                canvas.save()
                canvas.clipRect(0f, 0f, dstW, dstH)
                canvas.drawBitmap(bmp, null, RectF(l, t, l + w, t + h), paint)
                canvas.restore()
            }
            BackgroundImageFitMode.TILE -> {
                val shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                val m = Matrix()
                val tileScale = (min(dstW, dstH) * 0.35f / max(bw, bh)).coerceIn(0.25f, 2f)
                m.setScale(tileScale, tileScale)
                shader.setLocalMatrix(m)
                paint.shader = shader
                canvas.drawRect(0f, 0f, dstW, dstH, paint)
            }
        }
    }

    private fun hash2(x: Int, y: Int, seed: Long): Float {
        var h = (x.toLong() * 374761393L + y.toLong() * 668265263L + seed * 2246822519L) and 0xFFFFFFFFL
        h = ((h xor (h ushr 13)) * 1274126177L) and 0xFFFFFFFFL
        h = h xor (h ushr 16)
        return (h and 0x00FFFFFFL).toFloat() / 16777215f
    }

    private fun valueNoise(x: Float, y: Float, seed: Long): Float {
        val xi = floor(x.toDouble()).toInt()
        val yi = floor(y.toDouble()).toInt()
        val xf = x - xi
        val yf = y - yi
        val u = xf * xf * (3f - 2f * xf)
        val v = yf * yf * (3f - 2f * yf)
        val n00 = hash2(xi, yi, seed)
        val n10 = hash2(xi + 1, yi, seed)
        val n01 = hash2(xi, yi + 1, seed)
        val n11 = hash2(xi + 1, yi + 1, seed)
        val nx0 = n00 + (n10 - n00) * u
        val nx1 = n01 + (n11 - n01) * u
        return nx0 + (nx1 - nx0) * v
    }

    private fun blendCh(c: Int, delta: Float): Int =
        (c + delta).roundToInt().coerceIn(0, 255)

    private fun renderPaperTextureKotlin(
        outArgb: IntArray,
        width: Int,
        height: Int,
        pattern: CanvasTexturePattern,
        primaryArgb: Int,
        secondaryArgb: Int,
        intensity: Float
    ) {
        val inten = intensity.coerceIn(0f, 1f)
        val pr = (primaryArgb ushr 16) and 0xFF
        val pg = (primaryArgb ushr 8) and 0xFF
        val pb = primaryArgb and 0xFF

        val sr = (secondaryArgb ushr 16) and 0xFF
        val sg = (secondaryArgb ushr 8) and 0xFF
        val sb = secondaryArgb and 0xFF

        val step = (min(width, height).toFloat() / 22f).coerceAtLeast(14f)

        for (y in 0 until height) {
            val fy = y.toFloat()
            val row = y * width
            for (x in 0 until width) {
                val fx = x.toFloat()
                var r = pr
                var g = pg
                var b = pb
                when (pattern) {
                    CanvasTexturePattern.SULFITE -> {
                        val fine = (hash2(x, y, 17L) - 0.5f) * 9f * inten
                        val broad = (valueNoise(fx * 0.04f, fy * 0.04f, 53L) - 0.5f) * 5f * inten
                        val d = fine + broad
                        r = blendCh(pr, d); g = blendCh(pg, d); b = blendCh(pb, d)
                    }
                    CanvasTexturePattern.AQUARELA -> {
                        val n1 = valueNoise(fx * 0.09f, fy * 0.09f, 101L)
                        val n2 = valueNoise(fx * 0.27f, fy * 0.27f, 211L)
                        val n3 = hash2(x, y, 307L)
                        val d = ((n1 * 0.55f + n2 * 0.30f + n3 * 0.15f) - 0.5f) * 38f * inten
                        r = blendCh(pr, d); g = blendCh(pg, d * 0.96f); b = blendCh(pb, d * 0.90f)
                    }
                    CanvasTexturePattern.CANSON_GRAO_FINO -> {
                        val tooth = valueNoise(fx * 0.45f, fy * 0.45f, 409L) - 0.5f
                        val weave = (sin((fx * 0.7f).toDouble()) * cos((fy * 0.7f).toDouble())).toFloat() * 0.175f
                        val d = (tooth * 28f + weave * 14f) * inten
                        r = blendCh(pr, d); g = blendCh(pg, d); b = blendCh(pb, d)
                    }
                    CanvasTexturePattern.KRAFT -> {
                        val br = pr.coerceIn(165, 226)
                        val bg = pg.coerceIn(132, 198)
                        val bb = pb.coerceIn(94, 156)
                        val grain = (valueNoise(fx * 0.18f, fy * 0.06f, 521L) - 0.5f) * 26f * inten
                        val speck = hash2(x, y, 613L)
                        val fiber = if (speck > 0.985f) -38f * inten else if (speck < 0.015f) 22f * inten else 0f
                        val d = grain + fiber
                        r = blendCh(br, d); g = blendCh(bg, d * 0.92f); b = blendCh(bb, d * 0.80f)
                    }
                    CanvasTexturePattern.ENVELHECIDO -> {
                        val nx = (fx / width.toFloat()) * 2f - 1f
                        val ny = (fy / height.toFloat()) * 2f - 1f
                        val dist2 = (nx * nx + ny * ny).coerceIn(0f, 2f)
                        val vig = -dist2 * 26f * inten
                        val cloud = (valueNoise(fx * 0.035f, fy * 0.035f, 733L) - 0.5f) * 24f * inten
                        val speck = if (hash2(x, y, 811L) > 0.994f) -32f * inten else 0f
                        val d = vig + cloud + speck
                        r = blendCh(pr, d * 0.78f); g = blendCh(pg, d * 0.95f); b = blendCh(pb, d * 1.18f)
                    }
                    CanvasTexturePattern.PAPEL_GRANULADO -> {
                        val d = (hash2(x, y, 919L) - 0.5f) * 24f * inten
                        r = blendCh(pr, d); g = blendCh(pg, d); b = blendCh(pb, d)
                    }
                    CanvasTexturePattern.GRADE_FINA -> {
                        if ((fx % step) < 1.2f || (fy % step) < 1.2f) {
                            val mix = inten * 0.55f
                            r = (pr * (1f - mix) + sr * mix).roundToInt().coerceIn(0, 255)
                            g = (pg * (1f - mix) + sg * mix).roundToInt().coerceIn(0, 255)
                            b = (pb * (1f - mix) + sb * mix).roundToInt().coerceIn(0, 255)
                        }
                    }
                    CanvasTexturePattern.PONTILHADO -> {
                        val cx = (fx % step) - step * 0.5f
                        val cy = (fy % step) - step * 0.5f
                        val rad = (step * 0.085f).coerceAtLeast(1.2f)
                        if (cx * cx + cy * cy <= rad * rad) {
                            val mix = inten * 0.65f
                            r = (pr * (1f - mix) + sr * mix).roundToInt().coerceIn(0, 255)
                            g = (pg * (1f - mix) + sg * mix).roundToInt().coerceIn(0, 255)
                            b = (pb * (1f - mix) + sb * mix).roundToInt().coerceIn(0, 255)
                        }
                    }
                    CanvasTexturePattern.LINHAS_CADERNO -> {
                        val marginX = width * 0.11f
                        if (kotlin.math.abs(fx - marginX) < 1.3f) {
                            val mix = inten * 0.65f
                            r = (pr * (1f - mix) + 229f * mix).roundToInt().coerceIn(0, 255)
                            g = (pg * (1f - mix) + 115f * mix).roundToInt().coerceIn(0, 255)
                            b = (pb * (1f - mix) + 115f * mix).roundToInt().coerceIn(0, 255)
                        } else if ((fy % step) < 1.2f) {
                            val mix = inten * 0.55f
                            r = (pr * (1f - mix) + sr * mix).roundToInt().coerceIn(0, 255)
                            g = (pg * (1f - mix) + sg * mix).roundToInt().coerceIn(0, 255)
                            b = (pb * (1f - mix) + sb * mix).roundToInt().coerceIn(0, 255)
                        }
                    }
                    CanvasTexturePattern.NENHUMA -> Unit
                }
                outArgb[row + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }
}
