package com.kodanima.shared.platform

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Shared cross-platform API contracts & pure-Kotlin engines replacing
 * Android-exclusive APIs (AudioRecord, RenderEnhancementEngine, KhqStorageEngine,
 * SafExportManager) so Android, Windows, and Linux execute identical logic.
 */

enum class SharedAntiAliasingMode(val id: String, val labelPt: String) {
    NONE("NONE", "Desligado"),
    FXAA("FXAA", "FXAA (Rápido)"),
    SMAA("SMAA", "SMAA (Bordas Suaves)"),
    TAA("TAA", "TAA (Temporal)")
}

data class SharedPlatformCapabilities(
    val platform: String,
    val liveMicRecording: Boolean,
    val audioPlayback: Boolean,
    val realWaveformExtraction: Boolean,
    val atomicKhqZip: Boolean,
    val tiffExport: Boolean,
    val postProcessAntiAliasing: Boolean,
    val frameInterpolation: Boolean,
    val nativeFileDialogs: Boolean,
    val systemClipboard: Boolean,
    val fileManagerReveal: Boolean,
    val lanCoopTcpUdp: Boolean,
    val hardwareVideoEncodeHint: String
)

/**
 * Pure-Kotlin RIFF/WAV 16-bit PCM codec & waveform peak extractor.
 * Identical on Android, Windows, and Linux (zero android.* / java.io.* deps).
 */
object SharedWavCodec {
    const val DEFAULT_SAMPLE_RATE = 22_050

    fun buildWavHeader(
        totalPcmBytes: Long,
        sampleRate: Int = DEFAULT_SAMPLE_RATE,
        channels: Int = 1,
        bitsPerSample: Int = 16
    ): ByteArray {
        val byteRate = sampleRate * channels * (bitsPerSample / 8)
        val blockAlign = channels * (bitsPerSample / 8)
        val h = ByteArray(44)

        fun putAscii(offset: Int, s: String) {
            for (i in s.indices) h[offset + i] = s[i].code.toByte()
        }
        fun putIntLE(offset: Int, v: Int) {
            h[offset] = (v and 0xFF).toByte()
            h[offset + 1] = ((v ushr 8) and 0xFF).toByte()
            h[offset + 2] = ((v ushr 16) and 0xFF).toByte()
            h[offset + 3] = ((v ushr 24) and 0xFF).toByte()
        }
        fun putShortLE(offset: Int, v: Int) {
            h[offset] = (v and 0xFF).toByte()
            h[offset + 1] = ((v ushr 8) and 0xFF).toByte()
        }

        putAscii(0, "RIFF")
        putIntLE(4, (totalPcmBytes + 36L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        putAscii(8, "WAVE")
        putAscii(12, "fmt ")
        putIntLE(16, 16) // PCM chunk size
        putShortLE(20, 1) // AudioFormat = PCM
        putShortLE(22, channels)
        putIntLE(24, sampleRate)
        putIntLE(28, byteRate)
        putShortLE(32, blockAlign)
        putShortLE(34, bitsPerSample)
        putAscii(36, "data")
        putIntLE(40, totalPcmBytes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        return h
    }

    fun computeNormalizedRmsLevel(pcmSamples: ShortArray, count: Int = pcmSamples.size): Float {
        val n = min(count, pcmSamples.size)
        if (n <= 0) return 0f
        var sumSq = 0.0
        for (i in 0 until n) {
            val s = pcmSamples[i].toDouble()
            sumSq += s * s
        }
        val rms = sqrt(sumSq / n) / Short.MAX_VALUE
        return (rms.toFloat() * 3.2f).coerceIn(0f, 1f)
    }

    fun decodeLittleEndianPcm16(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset): ShortArray {
        val pairs = (length / 2).coerceAtLeast(0)
        val out = ShortArray(pairs)
        for (i in 0 until pairs) {
            val base = offset + i * 2
            val lo = bytes[base].toInt() and 0xFF
            val hi = bytes[base + 1].toInt()
            out[i] = ((hi shl 8) or lo).toShort()
        }
        return out
    }

    /**
     * Extracts normalized waveform peaks [0f..1f] across [buckets] columns
     * for authentic timeline waveform rendering on every OS.
     */
    fun extractWaveformPeaks(samples: ShortArray, buckets: Int = 128): FloatArray {
        val bCount = buckets.coerceIn(16, 512)
        if (samples.isEmpty()) return FloatArray(0)
        val peaks = FloatArray(bCount)
        val step = max(1f, samples.size.toFloat() / bCount)
        var maxPeak = 0.001f
        for (b in 0 until bCount) {
            val start = (b * step).toInt().coerceIn(0, samples.lastIndex)
            val end = ((b + 1) * step).toInt().coerceIn(start + 1, samples.size)
            var peak = 0f
            for (i in start until end) {
                val v = abs(samples[i].toInt()) / 32768f
                if (v > peak) peak = v
            }
            peaks[b] = peak
            if (peak > maxPeak) maxPeak = peak
        }
        // Gentle normalization so quiet voiceovers remain readable on the timeline
        val scale = if (maxPeak > 0.05f) 1f / maxPeak else 1f
        for (b in peaks.indices) {
            peaks[b] = (peaks[b] * scale).coerceIn(0.04f, 1f)
        }
        return peaks
    }
}

/**
 * Pure-Kotlin port of Android's RenderEnhancementEngine:
 * FXAA, SMAA, TAA post-processing anti-aliasing, frame interpolation,
 * and Little-Endian uncompressed RGBA TIFF encoding.
 */
object SharedImageEnhancer {

    fun applyAntiAliasing(
        srcPixels: IntArray,
        prevFramePixels: IntArray?,
        width: Int,
        height: Int,
        mode: SharedAntiAliasingMode
    ): IntArray {
        if (mode == SharedAntiAliasingMode.NONE || width <= 2 || height <= 2) return srcPixels
        if (srcPixels.size < width * height) return srcPixels
        val validPrev = if (prevFramePixels != null && prevFramePixels.size >= width * height) prevFramePixels else null
        return when (mode) {
            SharedAntiAliasingMode.NONE -> srcPixels
            SharedAntiAliasingMode.FXAA -> applyFxaa(srcPixels, width, height)
            SharedAntiAliasingMode.SMAA -> applySmaa(srcPixels, width, height)
            SharedAntiAliasingMode.TAA -> applyTaa(srcPixels, validPrev, width, height)
        }
    }

    fun interpolateFrames(prevPixels: IntArray, nextPixels: IntArray, alpha: Float): IntArray {
        val count = min(prevPixels.size, nextPixels.size)
        val t = alpha.coerceIn(0f, 1f)
        return IntArray(count) { i -> lerpArgb(prevPixels[i], nextPixels[i], t) }
    }

    fun encodeArgbToTiffBytes(pixels: IntArray, width: Int, height: Int): ByteArray {
        val w = width.coerceAtLeast(1)
        val h = height.coerceAtLeast(1)
        val stripBytes = w * h * 4
        val ifdOffset = 8
        val entryCount = 11
        val ifdSize = 2 + entryCount * 12 + 4
        val bpsOffset = ifdOffset + ifdSize
        val pixelOffset = bpsOffset + 8
        val totalSize = pixelOffset + stripBytes
        val out = ByteArray(totalSize)

        var pos = 0
        fun putByte(v: Int) { out[pos++] = (v and 0xFF).toByte() }
        fun putShortLE(v: Int) {
            out[pos++] = (v and 0xFF).toByte()
            out[pos++] = ((v ushr 8) and 0xFF).toByte()
        }
        fun putIntLE(v: Int) {
            out[pos++] = (v and 0xFF).toByte()
            out[pos++] = ((v ushr 8) and 0xFF).toByte()
            out[pos++] = ((v ushr 16) and 0xFF).toByte()
            out[pos++] = ((v ushr 24) and 0xFF).toByte()
        }
        fun putTag(tag: Int, type: Int, count: Int, valueOrOffset: Int) {
            putShortLE(tag)
            putShortLE(type)
            putIntLE(count)
            putIntLE(valueOrOffset)
        }

        // TIFF Header (Little-Endian 'II', magic 42)
        putByte('I'.code)
        putByte('I'.code)
        putShortLE(42)
        putIntLE(ifdOffset)

        // IFD
        pos = ifdOffset
        putShortLE(entryCount)
        putTag(256, 4, 1, w)           // ImageWidth
        putTag(257, 4, 1, h)           // ImageLength
        putTag(258, 3, 4, bpsOffset)   // BitsPerSample (8,8,8,8)
        putTag(259, 3, 1, 1)           // Compression = Uncompressed
        putTag(262, 3, 1, 2)           // PhotometricInterpretation = RGB
        putTag(273, 4, 1, pixelOffset) // StripOffsets
        putTag(277, 3, 1, 4)           // SamplesPerPixel = RGBA
        putTag(278, 4, 1, h)           // RowsPerStrip
        putTag(279, 4, 1, stripBytes)  // StripByteCounts
        putTag(284, 3, 1, 1)           // PlanarConfiguration = Chunky
        putTag(338, 3, 1, 2)           // ExtraSamples = Unassociated Alpha
        putIntLE(0)                    // Next IFD = 0

        // BitsPerSample
        pos = bpsOffset
        repeat(4) { putShortLE(8) }

        // RGBA pixels
        pos = pixelOffset
        val count = min(pixels.size, w * h)
        for (i in 0 until count) {
            val px = pixels[i]
            putByte(px ushr 16) // R
            putByte(px ushr 8)  // G
            putByte(px)         // B
            putByte(px ushr 24) // A
        }
        return out
    }

    private fun luma(argb: Int): Float {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        return 0.299f * r + 0.587f * g + 0.114f * b
    }

    private fun lerpArgb(c0: Int, c1: Int, t: Float): Int {
        val inv = 1f - t
        val a = (((c0 ushr 24) and 0xFF) * inv + ((c1 ushr 24) and 0xFF) * t).roundToInt().coerceIn(0, 255)
        val r = (((c0 ushr 16) and 0xFF) * inv + ((c1 ushr 16) and 0xFF) * t).roundToInt().coerceIn(0, 255)
        val g = (((c0 ushr 8) and 0xFF) * inv + ((c1 ushr 8) and 0xFF) * t).roundToInt().coerceIn(0, 255)
        val b = ((c0 and 0xFF) * inv + (c1 and 0xFF) * t).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun applyFxaa(src: IntArray, w: Int, h: Int): IntArray {
        val out = src.copyOf()
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val c = src[row + x]
                val n = src[row - w + x]
                val s = src[row + w + x]
                val e = src[row + x + 1]
                val wPx = src[row + x - 1]
                val lC = luma(c)
                val lN = luma(n); val lS = luma(s); val lE = luma(e); val lW = luma(wPx)
                val lMin = min(lC, min(min(lN, lS), min(lE, lW)))
                val lMax = max(lC, max(max(lN, lS), max(lE, lW)))
                val contrast = lMax - lMin
                if (contrast < max(0.06f, lMax * 0.14f)) continue
                val horizEdge = abs((lN + lS) - 2f * lC) >= abs((lE + lW) - 2f * lC)
                val neighbor = if (horizEdge) {
                    if (abs(lN - lC) > abs(lS - lC)) n else s
                } else {
                    if (abs(lW - lC) > abs(lE - lC)) wPx else e
                }
                val blend = min(0.55f, contrast * 0.7f)
                out[row + x] = lerpArgb(c, neighbor, blend)
            }
        }
        return out
    }

    private fun applySmaa(src: IntArray, w: Int, h: Int): IntArray {
        val out = src.copyOf()
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val c = src[row + x]
                val lN = luma(src[row - w + x])
                val lS = luma(src[row + w + x])
                val lE = luma(src[row + x + 1])
                val lW = luma(src[row + x - 1])
                val dx = abs(lE - lW)
                val dy = abs(lN - lS)
                if (max(dx, dy) < 0.08f) continue
                val crossAvg = lerpArgb(
                    lerpArgb(src[row - w + x], src[row + w + x], 0.5f),
                    lerpArgb(src[row + x - 1], src[row + x + 1], 0.5f),
                    0.5f
                )
                val diagAvg = lerpArgb(
                    lerpArgb(src[row - w + x - 1], src[row - w + x + 1], 0.5f),
                    lerpArgb(src[row + w + x - 1], src[row + w + x + 1], 0.5f),
                    0.5f
                )
                val target = lerpArgb(crossAvg, diagAvg, 0.35f)
                val weight = min(0.65f, max(dx, dy) * 0.85f)
                out[row + x] = lerpArgb(c, target, weight)
            }
        }
        return out
    }

    private fun applyTaa(src: IntArray, prev: IntArray?, w: Int, h: Int): IntArray {
        val spatial = applySmaa(src, w, h)
        if (prev == null || prev.size < w * h) return spatial
        val out = IntArray(w * h)
        for (i in 0 until w * h) {
            val diff = abs(luma(spatial[i]) - luma(prev[i]))
            val alpha = if (diff < 0.14f) 0.28f else 0.05f
            out[i] = lerpArgb(spatial[i], prev[i], alpha)
        }
        return out
    }
}

/**
 * Shared `.khq` ZIP archive contract aligned with Android `KhqStorageEngine`.
 */
object SharedKhqZipSpec {
    const val EXTENSION = ".khq"
    const val MANIFEST_ENTRY = "manifest.json"
    const val DESKTOP_PROJECT_ENTRY = "desktop_project.json"
    const val PAGES_DIR = "pages/"
    const val FONTS_DIR = "fonts/"
    const val SCHEMA_VERSION = 1

    fun pageEntryName(index: Int): String = "${PAGES_DIR}page_${(index + 1).toString().padStart(4, '0')}.json"
}
