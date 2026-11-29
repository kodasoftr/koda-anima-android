package com.example.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.Inflater
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

data class DecodedTextureRgba(
    val pixels: IntArray,
    val width: Int,
    val height: Int,
    val hasAlpha: Boolean
)

/**
 * Universal image/texture decoder for Kodanima 3D Studio.
 * Delegates to Rust JNI (`kodanima_core`) when available and provides full pure-Kotlin
 * fallback decoders for TIFF/TIF (Uncompressed, PackBits, LZW, Deflate, 8/16-bit, Strips/Tiles),
 * TGA (raw & RLE), BMP, HDR (Radiance RGBE), DDS (DXT1/DXT3/DXT5 & raw), and PNG/JPG/WEBP.
 */
object UniversalTextureDecoder {

    private const val MAX_DIM = 1024

    fun decodeToRgba8(bytes: ByteArray, fileNameHint: String = ""): DecodedTextureRgba? {
        if (bytes.size < 4) return null
        val ext = fileNameHint.substringAfterLast('.', "").lowercase(Locale.ROOT)
        NativeRustBridge.decodeTextureOrNull(bytes, ext)?.let { return downsampleIfNeeded(it) }

        val decoded = when {
            isTiff(bytes) -> decodeTiff(bytes)
            isRadianceHdr(bytes) -> decodeHdr(bytes)
            isDds(bytes) -> decodeDds(bytes)
            isBmp(bytes) -> decodeBmpOrPlatform(bytes)
            ext == "tga" || isLikelyTga(bytes, ext) -> decodeTga(bytes)
            else -> decodeWithBitmapFactory(bytes) ?: decodeTga(bytes)
        } ?: return null

        return downsampleIfNeeded(decoded)
    }

    private fun downsampleIfNeeded(tex: DecodedTextureRgba): DecodedTextureRgba {
        val w = tex.width
        val h = tex.height
        if (w <= MAX_DIM && h <= MAX_DIM) return tex
        val scale = MAX_DIM.toFloat() / max(w, h).toFloat()
        val nw = (w * scale).roundToInt().coerceAtLeast(1)
        val nh = (h * scale).roundToInt().coerceAtLeast(1)
        val out = IntArray(nw * nh)
        for (ny in 0 until nh) {
            val sy = ((ny.toLong() * h) / nh).toInt().coerceIn(0, h - 1)
            val srcRow = sy * w
            val dstRow = ny * nw
            for (nx in 0 until nw) {
                val sx = ((nx.toLong() * w) / nw).toInt().coerceIn(0, w - 1)
                out[dstRow + nx] = tex.pixels[srcRow + sx]
            }
        }
        return DecodedTextureRgba(out, nw, nh, tex.hasAlpha)
    }

    private fun decodeWithBitmapFactory(bytes: ByteArray): DecodedTextureRgba? {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
            val maxDim = max(opts.outWidth, opts.outHeight)
            var sample = 1
            while (maxDim / sample > MAX_DIM) sample *= 2
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
            val w = bmp.width.coerceAtLeast(1)
            val h = bmp.height.coerceAtLeast(1)
            val pixels = IntArray(w * h)
            bmp.getPixels(pixels, 0, w, 0, 0, w, h)
            val hasAlpha = bmp.hasAlpha()
            bmp.recycle()
            DecodedTextureRgba(pixels, w, h, hasAlpha)
        } catch (_: Throwable) {
            null
        }
    }

    private fun isTiff(b: ByteArray): Boolean = b.size >= 8 && (
        (b[0] == 0x49.toByte() && b[1] == 0x49.toByte() && b[2] == 0x2A.toByte() && b[3] == 0x00.toByte()) ||
            (b[0] == 0x4D.toByte() && b[1] == 0x4D.toByte() && b[2] == 0x00.toByte() && b[3] == 0x2A.toByte())
        )

    private fun isBmp(b: ByteArray): Boolean = b.size >= 26 && b[0] == 'B'.code.toByte() && b[1] == 'M'.code.toByte()

    private fun isDds(b: ByteArray): Boolean =
        b.size >= 128 && b[0] == 'D'.code.toByte() && b[1] == 'D'.code.toByte() && b[2] == 'S'.code.toByte() && b[3] == ' '.code.toByte()

    private fun isRadianceHdr(b: ByteArray): Boolean {
        val head = b.decodeToString(0, min(b.size, 32))
        return head.startsWith("#?RADIANCE") || head.startsWith("#?RGBE")
    }

    private fun isLikelyTga(b: ByteArray, ext: String): Boolean {
        if (ext == "tga") return true
        if (b.size < 18) return false
        val imgType = b[2].toInt() and 0xFF
        val bpp = b[16].toInt() and 0xFF
        val w = (b[12].toInt() and 0xFF) or ((b[13].toInt() and 0xFF) shl 8)
        val h = (b[14].toInt() and 0xFF) or ((b[15].toInt() and 0xFF) shl 8)
        return (imgType == 2 || imgType == 3 || imgType == 10 || imgType == 11) &&
            (bpp == 8 || bpp == 24 || bpp == 32) && w in 1..8192 && h in 1..8192
    }

    // =========================================================================
    // TIFF / TIF Decoder (II/MM, 8/16-bit, Uncompressed/PackBits/LZW/Deflate)
    // =========================================================================
    private fun decodeTiff(bytes: ByteArray): DecodedTextureRgba? {
        if (!isTiff(bytes)) return null
        val order = if (bytes[0] == 0x49.toByte()) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
        val bb = ByteBuffer.wrap(bytes).order(order)
        val ifdOffset = bb.getInt(4)
        if (ifdOffset < 8 || ifdOffset + 2 > bytes.size) return null

        val entryCount = bb.getShort(ifdOffset).toInt() and 0xFFFF
        var width = 0; var height = 0; var compression = 1; var photometric = 2
        var samplesPerPixel = 1; var rowsPerStrip = Int.MAX_VALUE; var planarConfig = 1
        var predictor = 1; var tileWidth = 0; var tileHeight = 0
        var bitsPerSample = intArrayOf(8)
        var stripOffsets = IntArray(0); var stripCounts = IntArray(0)
        var tileOffsets = IntArray(0); var tileCounts = IntArray(0)
        var colorMap = IntArray(0)

        fun typeSize(type: Int) = when (type) { 1, 2, 6, 7 -> 1; 3, 8 -> 2; 4, 9, 11 -> 4; 5, 10, 12 -> 8; else -> 1 }
        fun readIntArray(type: Int, count: Int, valOff: Int): IntArray {
            val byteLen = count * typeSize(type)
            val base = if (byteLen <= 4) valOff else bb.getInt(valOff)
            if (base < 0 || base + byteLen > bytes.size) return IntArray(0)
            return IntArray(count) { i ->
                when (type) {
                    1 -> bytes[base + i].toInt() and 0xFF
                    3 -> bb.getShort(base + i * 2).toInt() and 0xFFFF
                    4 -> bb.getInt(base + i * 4)
                    else -> bb.getInt(base + i * 4)
                }
            }
        }

        for (e in 0 until entryCount) {
            val pos = ifdOffset + 2 + e * 12
            if (pos + 12 > bytes.size) break
            val tag = bb.getShort(pos).toInt() and 0xFFFF
            val type = bb.getShort(pos + 2).toInt() and 0xFFFF
            val count = bb.getInt(pos + 4).coerceAtLeast(0)
            val valOff = pos + 8
            val first by lazy { readIntArray(type, min(count, 1), valOff).firstOrNull() ?: 0 }
            when (tag) {
                256 -> width = first
                257 -> height = first
                258 -> bitsPerSample = readIntArray(type, count, valOff)
                259 -> compression = first
                262 -> photometric = first
                273 -> stripOffsets = readIntArray(type, count, valOff)
                277 -> samplesPerPixel = first.coerceIn(1, 4)
                278 -> rowsPerStrip = first.coerceAtLeast(1)
                279 -> stripCounts = readIntArray(type, count, valOff)
                284 -> planarConfig = first
                317 -> predictor = first
                320 -> colorMap = readIntArray(type, count, valOff)
                322 -> tileWidth = first
                323 -> tileHeight = first
                324 -> tileOffsets = readIntArray(type, count, valOff)
                325 -> tileCounts = readIntArray(type, count, valOff)
            }
        }
        if (width <= 0 || height <= 0 || width > 8192 || height > 8192) return null
        val bps = bitsPerSample.firstOrNull() ?: 8
        if (bps != 8 && bps != 16) return null
        val bytesPerSample = bps / 8
        val pixels = IntArray(width * height)
        val hasAlpha = samplesPerPixel >= 4 || (samplesPerPixel == 2 && photometric <= 1)

        fun decodeBlock(rawOff: Int, rawLen: Int, expectedLen: Int): ByteArray? {
            if (rawOff < 0 || rawOff >= bytes.size) return null
            val safeLen = min(rawLen.coerceAtLeast(0), bytes.size - rawOff)
            return when (compression) {
                1 -> bytes.copyOfRange(rawOff, rawOff + min(safeLen, expectedLen))
                32773 -> decodePackBits(bytes, rawOff, safeLen, expectedLen)
                8, 32946 -> decodeDeflate(bytes, rawOff, safeLen, expectedLen)
                5 -> decodeTiffLzw(bytes, rawOff, safeLen, expectedLen)
                else -> null
            }
        }

        fun applyHorizontalPredictor(buf: ByteArray, w: Int, h: Int, spp: Int) {
            if (predictor != 2) return
            val rowStride = w * spp * bytesPerSample
            for (y in 0 until h) {
                val rBase = y * rowStride
                if (rBase + rowStride > buf.size) break
                if (bytesPerSample == 1) {
                    for (x in spp until w * spp) {
                        val idx = rBase + x
                        buf[idx] = ((buf[idx].toInt() and 0xFF) + (buf[idx - spp].toInt() and 0xFF)).toByte()
                    }
                } else {
                    for (x in spp until w * spp) {
                        val idx = rBase + x * 2
                        val prev = rBase + (x - spp) * 2
                        val curV = if (order == ByteOrder.LITTLE_ENDIAN)
                            ((buf[idx].toInt() and 0xFF) or ((buf[idx + 1].toInt() and 0xFF) shl 8))
                        else (((buf[idx].toInt() and 0xFF) shl 8) or (buf[idx + 1].toInt() and 0xFF))
                        val prevV = if (order == ByteOrder.LITTLE_ENDIAN)
                            ((buf[prev].toInt() and 0xFF) or ((buf[prev + 1].toInt() and 0xFF) shl 8))
                        else (((buf[prev].toInt() and 0xFF) shl 8) or (buf[prev + 1].toInt() and 0xFF))
                        val sum = (curV + prevV) and 0xFFFF
                        if (order == ByteOrder.LITTLE_ENDIAN) {
                            buf[idx] = (sum and 0xFF).toByte(); buf[idx + 1] = ((sum ushr 8) and 0xFF).toByte()
                        } else {
                            buf[idx] = ((sum ushr 8) and 0xFF).toByte(); buf[idx + 1] = (sum and 0xFF).toByte()
                        }
                    }
                }
            }
        }

        fun readSample8(buf: ByteArray, idxBytes: Int): Int {
            if (idxBytes + bytesPerSample > buf.size) return 0
            return if (bytesPerSample == 1) {
                buf[idxBytes].toInt() and 0xFF
            } else {
                val u16 = if (order == ByteOrder.LITTLE_ENDIAN) {
                    (buf[idxBytes].toInt() and 0xFF) or ((buf[idxBytes + 1].toInt() and 0xFF) shl 8)
                } else {
                    ((buf[idxBytes].toInt() and 0xFF) shl 8) or (buf[idxBytes + 1].toInt() and 0xFF)
                }
                (u16 ushr 8) and 0xFF
            }
        }

        fun pixelFromSamples(r: Int, g: Int, b: Int, a: Int): Int {
            return when {
                photometric == 3 && colorMap.size >= 768 -> {
                    val cIdx = r.coerceIn(0, 255)
                    val cr = (colorMap[cIdx] ushr 8) and 0xFF
                    val cg = (colorMap[256 + cIdx] ushr 8) and 0xFF
                    val cb = (colorMap[512 + cIdx] ushr 8) and 0xFF
                    (0xFF shl 24) or (cr shl 16) or (cg shl 8) or cb
                }
                photometric == 0 -> {
                    val lum = 255 - r
                    (a shl 24) or (lum shl 16) or (lum shl 8) or lum
                }
                photometric == 1 || samplesPerPixel <= 2 -> {
                    (a shl 24) or (r shl 16) or (r shl 8) or r
                }
                else -> (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }

        if (tileWidth > 0 && tileHeight > 0 && tileOffsets.isNotEmpty()) {
            val tilesX = (width + tileWidth - 1) / tileWidth
            val sppInTile = if (planarConfig == 2) 1 else samplesPerPixel
            val expectedTileBytes = tileWidth * tileHeight * sppInTile * bytesPerSample
            for (tIdx in tileOffsets.indices) {
                val tx = (tIdx % tilesX) * tileWidth
                val ty = (tIdx / tilesX) * tileHeight
                if (ty >= height) continue
                val rawLen = tileCounts.getOrElse(tIdx) { expectedTileBytes }
                val raw = decodeBlock(tileOffsets[tIdx], rawLen, expectedTileBytes) ?: continue
                applyHorizontalPredictor(raw, tileWidth, tileHeight, sppInTile)
                for (ly in 0 until tileHeight) {
                    val py = ty + ly
                    if (py >= height) break
                    for (lx in 0 until tileWidth) {
                        val px = tx + lx
                        if (px >= width) break
                        val base = (ly * tileWidth + lx) * sppInTile * bytesPerSample
                        val r = readSample8(raw, base)
                        val g = if (sppInTile >= 3) readSample8(raw, base + bytesPerSample) else r
                        val b = if (sppInTile >= 3) readSample8(raw, base + 2 * bytesPerSample) else r
                        val a = when {
                            sppInTile >= 4 -> readSample8(raw, base + 3 * bytesPerSample)
                            sppInTile == 2 -> readSample8(raw, base + bytesPerSample)
                            else -> 255
                        }
                        pixels[py * width + px] = pixelFromSamples(r, g, b, a)
                    }
                }
            }
            return DecodedTextureRgba(pixels, width, height, hasAlpha)
        }

        if (stripOffsets.isEmpty()) return null
        val rps = rowsPerStrip.coerceAtMost(height)
        val stripsPerPlane = (height + rps - 1) / rps
        if (planarConfig == 2 && samplesPerPixel >= 3) {
            val planeBufs = Array(samplesPerPixel) { ByteArray(width * height * bytesPerSample) }
            for (p in 0 until samplesPerPixel) {
                for (s in 0 until stripsPerPlane) {
                    val idx = p * stripsPerPlane + s
                    if (idx >= stripOffsets.size) break
                    val yStart = s * rps
                    val rows = min(rps, height - yStart)
                    val exp = width * rows * bytesPerSample
                    val dec = decodeBlock(stripOffsets[idx], stripCounts.getOrElse(idx) { exp }, exp) ?: continue
                    applyHorizontalPredictor(dec, width, rows, 1)
                    System.arraycopy(dec, 0, planeBufs[p], yStart * width * bytesPerSample, min(dec.size, exp))
                }
            }
            for (i in 0 until width * height) {
                val o = i * bytesPerSample
                val r = readSample8(planeBufs[0], o)
                val g = readSample8(planeBufs[1], o)
                val b = readSample8(planeBufs[2], o)
                val a = if (samplesPerPixel >= 4) readSample8(planeBufs[3], o) else 255
                pixels[i] = pixelFromSamples(r, g, b, a)
            }
            return DecodedTextureRgba(pixels, width, height, hasAlpha)
        }

        for (s in 0 until min(stripOffsets.size, stripsPerPlane)) {
            val yStart = s * rps
            val rows = min(rps, height - yStart)
            val exp = width * rows * samplesPerPixel * bytesPerSample
            val dec = decodeBlock(stripOffsets[s], stripCounts.getOrElse(s) { exp }, exp) ?: continue
            applyHorizontalPredictor(dec, width, rows, samplesPerPixel)
            for (ly in 0 until rows) {
                val py = yStart + ly
                for (px in 0 until width) {
                    val base = (ly * width + px) * samplesPerPixel * bytesPerSample
                    val r = readSample8(dec, base)
                    val g = if (samplesPerPixel >= 3) readSample8(dec, base + bytesPerSample) else r
                    val b = if (samplesPerPixel >= 3) readSample8(dec, base + 2 * bytesPerSample) else r
                    val a = when {
                        samplesPerPixel >= 4 -> readSample8(dec, base + 3 * bytesPerSample)
                        samplesPerPixel == 2 -> readSample8(dec, base + bytesPerSample)
                        else -> 255
                    }
                    pixels[py * width + px] = pixelFromSamples(r, g, b, a)
                }
            }
        }
        return DecodedTextureRgba(pixels, width, height, hasAlpha)
    }

    private fun decodePackBits(src: ByteArray, offset: Int, len: Int, expected: Int): ByteArray {
        val out = ByteArrayOutputStream(expected)
        var i = offset
        val end = offset + len
        while (i < end && out.size() < expected) {
            val n = src[i++].toInt()
            when {
                n >= 0 -> {
                    val count = min(n + 1, end - i)
                    out.write(src, i, count)
                    i += count
                }
                n != -128 -> {
                    if (i >= end) break
                    val rep = -n + 1
                    val v = src[i++].toInt() and 0xFF
                    repeat(rep) { if (out.size() < expected) out.write(v) }
                }
            }
        }
        return out.toByteArray()
    }

    private fun decodeDeflate(src: ByteArray, offset: Int, len: Int, expected: Int): ByteArray {
        val out = ByteArray(expected)
        val inflater = Inflater()
        return try {
            inflater.setInput(src, offset, len)
            var total = 0
            while (!inflater.finished() && total < expected) {
                val n = inflater.inflate(out, total, expected - total)
                if (n <= 0) break
                total += n
            }
            if (total == out.size) out else out.copyOf(total)
        } catch (_: Throwable) {
            ByteArray(0)
        } finally {
            inflater.end()
        }
    }

    private fun decodeTiffLzw(src: ByteArray, offset: Int, len: Int, expected: Int): ByteArray {
        val out = ByteArrayOutputStream(expected)
        val end = offset + len
        var bytePos = offset
        var bitBuf = 0
        var bitCount = 0
        var codeSize = 9
        val dict = ArrayList<ByteArray>(4096)

        fun resetDict() {
            dict.clear()
            for (i in 0 until 256) dict.add(byteArrayOf(i.toByte()))
            dict.add(ByteArray(0)) // 256: Clear
            dict.add(ByteArray(0)) // 257: EOI
            codeSize = 9
        }
        fun nextCode(): Int {
            while (bitCount < codeSize) {
                if (bytePos >= end) return 257
                bitBuf = (bitBuf shl 8) or (src[bytePos++].toInt() and 0xFF)
                bitCount += 8
            }
            bitCount -= codeSize
            return (bitBuf ushr bitCount) and ((1 shl codeSize) - 1)
        }

        resetDict()
        var prevEntry: ByteArray? = null
        while (out.size() < expected) {
            val code = nextCode()
            if (code == 257) break
            if (code == 256) {
                resetDict()
                prevEntry = null
                continue
            }
            val entry = when {
                code < dict.size -> dict[code]
                code == dict.size && prevEntry != null -> prevEntry + prevEntry[0]
                else -> break
            }
            out.write(entry)
            if (prevEntry != null && dict.size < 4096) {
                dict.add(prevEntry + entry[0])
                when (dict.size) {
                    511 -> codeSize = 10
                    1023 -> codeSize = 11
                    2047 -> codeSize = 12
                }
            }
            prevEntry = entry
        }
        return out.toByteArray()
    }

    // =========================================================================
    // TGA, BMP, HDR (Radiance RGBE), DDS (DXT1/3/5) Decoders
    // =========================================================================
    private fun decodeBmpOrPlatform(bytes: ByteArray): DecodedTextureRgba? {
        decodeWithBitmapFactory(bytes)?.let { return it }
        if (!isBmp(bytes)) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val dataOff = bb.getInt(10)
        val w = bb.getInt(18)
        val rawH = bb.getInt(22)
        val h = kotlin.math.abs(rawH)
        val bpp = bb.getShort(28).toInt() and 0xFFFF
        if (w <= 0 || h <= 0 || w > 8192 || h > 8192 || (bpp != 24 && bpp != 32)) return null
        val topDown = rawH < 0
        val rowBytes = ((w * bpp + 31) / 32) * 4
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val srcY = if (topDown) y else (h - 1 - y)
            val rowStart = dataOff + srcY * rowBytes
            if (rowStart + w * (bpp / 8) > bytes.size) continue
            for (x in 0 until w) {
                val p = rowStart + x * (bpp / 8)
                val b = bytes[p].toInt() and 0xFF
                val g = bytes[p + 1].toInt() and 0xFF
                val r = bytes[p + 2].toInt() and 0xFF
                val a = if (bpp == 32) (bytes[p + 3].toInt() and 0xFF) else 255
                pixels[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return DecodedTextureRgba(pixels, w, h, bpp == 32)
    }

    private fun decodeTga(bytes: ByteArray): DecodedTextureRgba? {
        if (bytes.size < 18) return null
        val idLen = bytes[0].toInt() and 0xFF
        val imgType = bytes[2].toInt() and 0xFF
        val w = (bytes[12].toInt() and 0xFF) or ((bytes[13].toInt() and 0xFF) shl 8)
        val h = (bytes[14].toInt() and 0xFF) or ((bytes[15].toInt() and 0xFF) shl 8)
        val bpp = bytes[16].toInt() and 0xFF
        val topOrigin = (bytes[17].toInt() and 0x20) != 0
        if (w <= 0 || h <= 0 || w > 8192 || h > 8192 || bpp !in setOf(8, 24, 32)) return null
        if (imgType !in setOf(2, 3, 10, 11)) return null
        val bytesPerPx = bpp / 8
        var pos = 18 + idLen
        val pixels = IntArray(w * h)
        val total = w * h
        var i = 0
        fun readPx(): Int {
            if (pos + bytesPerPx > bytes.size) return 0xFF000000.toInt()
            val argb = when (bytesPerPx) {
                1 -> { val v = bytes[pos++].toInt() and 0xFF; (0xFF shl 24) or (v shl 16) or (v shl 8) or v }
                3 -> {
                    val b = bytes[pos++].toInt() and 0xFF; val g = bytes[pos++].toInt() and 0xFF; val r = bytes[pos++].toInt() and 0xFF
                    (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
                else -> {
                    val b = bytes[pos++].toInt() and 0xFF; val g = bytes[pos++].toInt() and 0xFF
                    val r = bytes[pos++].toInt() and 0xFF; val a = bytes[pos++].toInt() and 0xFF
                    (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            return argb
        }
        val isRle = imgType == 10 || imgType == 11
        while (i < total && pos < bytes.size) {
            if (!isRle) {
                val x = i % w; val yRaw = i / w
                val y = if (topOrigin) yRaw else (h - 1 - yRaw)
                pixels[y * w + x] = readPx(); i++
            } else {
                val hdr = bytes[pos++].toInt() and 0xFF
                val count = (hdr and 0x7F) + 1
                if ((hdr and 0x80) != 0) {
                    val c = readPx()
                    repeat(count) {
                        if (i < total) {
                            val y = if (topOrigin) (i / w) else (h - 1 - i / w)
                            pixels[y * w + (i % w)] = c; i++
                        }
                    }
                } else {
                    repeat(count) {
                        if (i < total) {
                            val y = if (topOrigin) (i / w) else (h - 1 - i / w)
                            pixels[y * w + (i % w)] = readPx(); i++
                        }
                    }
                }
            }
        }
        return DecodedTextureRgba(pixels, w, h, bpp == 32)
    }

    private fun decodeHdr(bytes: ByteArray): DecodedTextureRgba? {
        var idx = 0
        while (idx + 1 < bytes.size) {
            if (bytes[idx] == '\n'.code.toByte() && bytes[idx + 1] == '\n'.code.toByte()) { idx += 2; break }
            idx++
        }
        if (idx >= bytes.size) return null
        val resStart = idx
        while (idx < bytes.size && bytes[idx] != '\n'.code.toByte()) idx++
        val resLine = bytes.decodeToString(resStart, idx).trim()
        idx++
        val match = Regex("-Y\\s+(\\d+)\\s+\\+X\\s+(\\d+)").find(resLine) ?: return null
        val h = match.groupValues[1].toIntOrNull() ?: return null
        val w = match.groupValues[2].toIntOrNull() ?: return null
        if (w <= 0 || h <= 0 || w > 8192 || h > 8192) return null
        val pixels = IntArray(w * h)
        val scan = ByteArray(w * 4)
        for (y in 0 until h) {
            if (idx + 4 > bytes.size) break
            val b0 = bytes[idx].toInt() and 0xFF; val b1 = bytes[idx + 1].toInt() and 0xFF
            val lenHi = bytes[idx + 2].toInt() and 0xFF; val lenLo = bytes[idx + 3].toInt() and 0xFF
            if (b0 == 2 && b1 == 2 && ((lenHi shl 8) or lenLo) == w) {
                idx += 4
                for (ch in 0 until 4) {
                    var x = 0
                    while (x < w && idx < bytes.size) {
                        val code = bytes[idx++].toInt() and 0xFF
                        if (code > 128) {
                            val run = code - 128
                            val v = bytes[idx++]
                            for (k in 0 until run) if (x < w) scan[ch * w + x++] = v
                        } else {
                            for (k in 0 until code) if (x < w && idx < bytes.size) scan[ch * w + x++] = bytes[idx++]
                        }
                    }
                }
                for (x in 0 until w) {
                    pixels[y * w + x] = rgbeToArgb(
                        scan[x].toInt() and 0xFF, scan[w + x].toInt() and 0xFF,
                        scan[2 * w + x].toInt() and 0xFF, scan[3 * w + x].toInt() and 0xFF
                    )
                }
            } else {
                for (x in 0 until w) {
                    if (idx + 4 > bytes.size) break
                    pixels[y * w + x] = rgbeToArgb(
                        bytes[idx++].toInt() and 0xFF, bytes[idx++].toInt() and 0xFF,
                        bytes[idx++].toInt() and 0xFF, bytes[idx++].toInt() and 0xFF
                    )
                }
            }
        }
        return DecodedTextureRgba(pixels, w, h, false)
    }

    private fun rgbeToArgb(r: Int, g: Int, b: Int, e: Int): Int {
        if (e == 0) return 0xFF000000.toInt()
        val f = 2.0.pow(e - 136).toFloat()
        fun tone(v: Int): Int {
            val hdr = (v + 0.5f) * f
            val mapped = hdr / (1f + hdr)
            return (mapped.pow(1f / 2.2f).coerceIn(0f, 1f) * 255f).roundToInt()
        }
        return (0xFF shl 24) or (tone(r) shl 16) or (tone(g) shl 8) or tone(b)
    }

    private fun decodeDds(bytes: ByteArray): DecodedTextureRgba? {
        if (!isDds(bytes)) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val h = bb.getInt(12); val w = bb.getInt(16)
        if (w <= 0 || h <= 0 || w > 8192 || h > 8192) return null
        val pfFlags = bb.getInt(80)
        val fourCc = bb.getInt(84)
        var dataOff = 128
        if (fourCc == 0x30315844 && bytes.size >= 148) dataOff = 148 // "DX10"
        val pixels = IntArray(w * h)
        val hasAlpha = (pfFlags and 0x1) != 0 || fourCc == 0x33545844 || fourCc == 0x35545844
        when (fourCc) {
            0x31545844 -> decodeDxtBlocks(bytes, dataOff, w, h, pixels, dxtMode = 1) // DXT1
            0x33545844 -> decodeDxtBlocks(bytes, dataOff, w, h, pixels, dxtMode = 3) // DXT3
            0x35545844 -> decodeDxtBlocks(bytes, dataOff, w, h, pixels, dxtMode = 5) // DXT5
            else -> {
                val bpp = bb.getInt(88).coerceIn(24, 32) / 8
                val rMask = bb.getInt(92)
                val bgr = (rMask == 0x00FF0000)
                for (i in 0 until w * h) {
                    val p = dataOff + i * bpp
                    if (p + bpp > bytes.size) break
                    val c0 = bytes[p].toInt() and 0xFF
                    val c1 = bytes[p + 1].toInt() and 0xFF
                    val c2 = bytes[p + 2].toInt() and 0xFF
                    val a = if (bpp == 4) (bytes[p + 3].toInt() and 0xFF) else 255
                    val r = if (bgr) c2 else c0; val b = if (bgr) c0 else c2
                    pixels[i] = (a shl 24) or (r shl 16) or (c1 shl 8) or b
                }
            }
        }
        return DecodedTextureRgba(pixels, w, h, hasAlpha)
    }

    private fun decodeDxtBlocks(bytes: ByteArray, start: Int, w: Int, h: Int, out: IntArray, dxtMode: Int) {
        val bxCount = (w + 3) / 4; val byCount = (h + 3) / 4
        val blockBytes = if (dxtMode == 1) 8 else 16
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        fun unpack565(c: Int): IntArray {
            val r = (((c ushr 11) and 0x1F) * 255 + 15) / 31
            val g = (((c ushr 5) and 0x3F) * 255 + 31) / 63
            val b = ((c and 0x1F) * 255 + 15) / 31
            return intArrayOf(r, g, b)
        }
        for (by in 0 until byCount) {
            for (bx in 0 until bxCount) {
                val pos = start + (by * bxCount + bx) * blockBytes
                if (pos + blockBytes > bytes.size) return
                val colorOff = if (dxtMode == 1) pos else pos + 8
                val c0Raw = bb.getShort(colorOff).toInt() and 0xFFFF
                val c1Raw = bb.getShort(colorOff + 2).toInt() and 0xFFFF
                val rgb0 = unpack565(c0Raw); val rgb1 = unpack565(c1Raw)
                val lut = Array(4) { IntArray(4) }
                lut[0] = intArrayOf(rgb0[0], rgb0[1], rgb0[2], 255)
                lut[1] = intArrayOf(rgb1[0], rgb1[1], rgb1[2], 255)
                if (c0Raw > c1Raw || dxtMode != 1) {
                    lut[2] = intArrayOf((2 * rgb0[0] + rgb1[0]) / 3, (2 * rgb0[1] + rgb1[1]) / 3, (2 * rgb0[2] + rgb1[2]) / 3, 255)
                    lut[3] = intArrayOf((rgb0[0] + 2 * rgb1[0]) / 3, (rgb0[1] + 2 * rgb1[1]) / 3, (rgb0[2] + 2 * rgb1[2]) / 3, 255)
                } else {
                    lut[2] = intArrayOf((rgb0[0] + rgb1[0]) / 2, (rgb0[1] + rgb1[1]) / 2, (rgb0[2] + rgb1[2]) / 2, 255)
                    lut[3] = intArrayOf(0, 0, 0, 0)
                }
                val bits = bb.getInt(colorOff + 4)
                val a0 = if (dxtMode == 5) (bytes[pos].toInt() and 0xFF) else 255
                val a1 = if (dxtMode == 5) (bytes[pos + 1].toInt() and 0xFF) else 255
                var alphaBits48 = 0L
                if (dxtMode == 5) {
                    for (k in 0 until 6) alphaBits48 = alphaBits48 or ((bytes[pos + 2 + k].toLong() and 0xFFL) shl (k * 8))
                }
                for (py in 0 until 4) {
                    val gy = by * 4 + py; if (gy >= h) continue
                    for (px in 0 until 4) {
                        val gx = bx * 4 + px; if (gx >= w) continue
                        val pIdx = py * 4 + px
                        val cIdx = (bits ushr (pIdx * 2)) and 0x3
                        val c = lut[cIdx]
                        val alpha = when (dxtMode) {
                            1 -> c[3]
                            3 -> {
                                val nibble = (bytes[pos + pIdx / 2].toInt() ushr ((pIdx and 1) * 4)) and 0xF
                                (nibble * 255) / 15
                            }
                            else -> {
                                val ac = ((alphaBits48 ushr (pIdx * 3)) and 0x7L).toInt()
                                when {
                                    ac == 0 -> a0
                                    ac == 1 -> a1
                                    a0 > a1 -> ((8 - ac) * a0 + (ac - 1) * a1) / 7
                                    ac == 6 -> 0
                                    ac == 7 -> 255
                                    else -> ((6 - ac) * a0 + (ac - 1) * a1) / 5
                                }
                            }
                        }
                        out[gy * w + gx] = (alpha shl 24) or (c[0] shl 16) or (c[1] shl 8) or c[2]
                    }
                }
            }
        }
    }
}
