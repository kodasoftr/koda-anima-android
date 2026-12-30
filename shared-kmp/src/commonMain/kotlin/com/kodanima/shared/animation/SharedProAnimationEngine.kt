package com.kodanima.shared.animation

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin Pro Animation Suite shared identically across Android (`:app`), Windows, and Linux (`:desktop-app`):
 * - Voice / Lip-Sync RMS + Zero-Crossing viseme analyzer & WAV PCM parser
 * - 2D Camera Keyframe track evaluator (pan/zoom/rotation with easing)
 * - Reusable Cut-Out / Symbol Library data types
 * - Brush Studio parameter engine (hardness, flow, spacing, scatter, pressure curve)
 * - Procedural Paper Texture catalog
 */
enum class SharedLipSyncViseme(val code: String, val labelPt: String, val mouthOpen: Float) {
    SILENT("REST", "Silêncio", 0.0f),
    M("MBP", "M / B / P", 0.08f),
    A("AI", "A / I", 0.90f),
    E("E", "E", 0.55f),
    I("I", "I", 0.35f),
    O("O", "O", 0.80f),
    U("WQ", "U / W / Q", 0.45f),
    F("FV", "F / V", 0.25f),
    L("L", "L / T / D", 0.40f)
}

data class SharedLipSyncCue(
    val frameIndex: Int,
    val viseme: SharedLipSyncViseme,
    val intensity: Float
)

data class SharedWavData(
    val sampleRateHz: Int,
    val samples: ShortArray
)

data class SharedCamera2DKeyframe(
    val frameIndex: Int,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val zoom: Float = 1f,
    val rotationDeg: Float = 0f,
    val ease: SharedEaseKind = SharedEaseKind.EASE_IN_OUT
)

data class SharedCamera2DPose(
    val panX: Float,
    val panY: Float,
    val zoom: Float,
    val rotationDeg: Float
)

data class SharedSymbolPoint(val x: Float, val y: Float, val pressure: Float = 1f)

data class SharedSymbolStroke(
    val tool: String,
    val colorArgb: Int,
    val brushSize: Float,
    val opacity: Float,
    val points: List<SharedSymbolPoint>,
    val text: String? = null
)

data class SharedSymbolDef(
    val id: String,
    val name: String,
    val pivotX: Float = 0f,
    val pivotY: Float = 0f,
    val strokes: List<SharedSymbolStroke> = emptyList()
)

data class SharedBrushStudioParams(
    val size: Float = 8f,
    val opacity: Float = 1f,
    val hardness: Float = 0.85f,
    val flow: Float = 1f,
    val spacing: Float = 0.12f,
    val scatter: Float = 0f,
    val stabilizer: Float = 0.25f,
    val pressureGamma: Float = 1f // <1 softer, >1 firmer
)

enum class SharedPaperTextureKind(val id: String, val labelPt: String) {
    NONE("NONE", "Liso (Sem textura)"),
    COLD_PRESS("COLD_PRESS", "Papel Aquarela (Cold Press)"),
    GRAIN("GRAIN", "Grão / Sketchbook"),
    CANVAS_WEAVE("CANVAS", "Tela de Pintura"),
    BLUEPRINT("BLUEPRINT", "Blueprint Técnico"),
    DOT_GRID("DOT_GRID", "Grade Pontilhada"),
    ISOMETRIC("ISOMETRIC", "Grade Isométrica")
}

object SharedProAnimationEngine {

    /**
     * Pure-Kotlin PCM 16-bit WAV reader supporting standard RIFF headers and arbitrary chunk ordering.
     */
    fun parseWavPcm16(bytes: ByteArray): SharedWavData? {
        if (bytes.size < 44) return null
        if (bytes[0] != 'R'.code.toByte() || bytes[1] != 'I'.code.toByte() ||
            bytes[2] != 'F'.code.toByte() || bytes[3] != 'F'.code.toByte()
        ) return null

        fun u16(off: Int): Int =
            ((bytes[off].toInt() and 0xFF) or ((bytes[off + 1].toInt() and 0xFF) shl 8))

        fun s16(off: Int): Short = u16(off).toShort()

        fun u32(off: Int): Int =
            (bytes[off].toInt() and 0xFF) or
                ((bytes[off + 1].toInt() and 0xFF) shl 8) or
                ((bytes[off + 2].toInt() and 0xFF) shl 16) or
                ((bytes[off + 3].toInt() and 0xFF) shl 24)

        var pos = 12
        var sampleRate = 22_050
        var channels = 1
        var bitsPerSample = 16
        var dataStart = -1
        var dataLen = 0
        while (pos + 8 <= bytes.size) {
            val id = bytes.copyOfRange(pos, pos + 4).decodeToString()
            val chunkSize = u32(pos + 4).coerceAtLeast(0)
            val body = pos + 8
            if (id == "fmt " && body + 16 <= bytes.size) {
                channels = u16(body + 2).coerceIn(1, 8)
                sampleRate = u32(body + 4).coerceIn(8_000, 96_000)
                bitsPerSample = u16(body + 14)
            } else if (id == "data") {
                dataStart = body
                dataLen = minOf(chunkSize, bytes.size - body)
                break
            }
            pos = body + chunkSize + (chunkSize and 1)
        }
        if (dataStart < 0 || bitsPerSample != 16 || dataLen < 2) return null
        val frameBytes = 2 * channels
        val sampleCount = dataLen / frameBytes
        if (sampleCount <= 0) return null
        val mono = ShortArray(sampleCount)
        for (i in 0 until sampleCount) {
            var sum = 0
            val base = dataStart + i * frameBytes
            for (c in 0 until channels) {
                sum += s16(base + c * 2).toInt()
            }
            mono[i] = (sum / channels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return SharedWavData(sampleRate, mono)
    }

    /**
     * Pure PCM waveform analyzer producing frame-accurate Lip-Sync visemes
     * using RMS energy + zero-crossing rate. Shared by Android, Windows, and Linux.
     */
    fun analyzePcmToVisemes(
        samples: ShortArray,
        sampleRateHz: Int,
        fps: Int,
        silenceThreshold: Float = 0.035f
    ): List<SharedLipSyncCue> {
        if (samples.isEmpty() || sampleRateHz <= 0 || fps <= 0) return emptyList()
        val samplesPerFrame = (sampleRateHz / fps.coerceIn(1, 120)).coerceAtLeast(1)
        val frameCount = ((samples.size + samplesPerFrame - 1) / samplesPerFrame).coerceAtLeast(1)
        val cues = ArrayList<SharedLipSyncCue>(frameCount)
        var prevViseme: SharedLipSyncViseme? = null

        for (f in 0 until frameCount) {
            val start = f * samplesPerFrame
            val end = minOf(samples.size, start + samplesPerFrame)
            val len = (end - start).coerceAtLeast(1)
            var sumSq = 0.0
            var zcr = 0
            var prevSign = samples[start] >= 0
            for (i in start until end) {
                val s = samples[i]
                sumSq += s.toDouble() * s.toDouble()
                val curSign = s >= 0
                if (curSign != prevSign) zcr++
                prevSign = curSign
            }
            val rms = (sqrt(sumSq / len) / Short.MAX_VALUE).toFloat()
            val zcrRatio = zcr.toFloat() / len.toFloat()
            val viseme = classifyViseme(rms, zcrRatio, silenceThreshold)
            if (viseme != prevViseme || f == 0) {
                cues.add(
                    SharedLipSyncCue(
                        frameIndex = f,
                        viseme = viseme,
                        intensity = (rms * 4.0f).coerceIn(0.15f, 1.0f)
                    )
                )
                prevViseme = viseme
            }
        }
        return cues
    }

    private fun classifyViseme(rms: Float, zcrRatio: Float, silenceThreshold: Float): SharedLipSyncViseme {
        if (rms < silenceThreshold) return SharedLipSyncViseme.SILENT
        return when {
            zcrRatio > 0.28f -> SharedLipSyncViseme.F
            zcrRatio > 0.20f && rms < 0.16f -> SharedLipSyncViseme.I
            rms > 0.24f && zcrRatio < 0.12f -> SharedLipSyncViseme.A
            rms > 0.16f && zcrRatio < 0.15f -> SharedLipSyncViseme.O
            rms > 0.12f && zcrRatio in 0.15f..0.22f -> SharedLipSyncViseme.E
            rms > 0.08f && zcrRatio < 0.09f -> SharedLipSyncViseme.U
            rms <= 0.08f -> SharedLipSyncViseme.M
            else -> SharedLipSyncViseme.L
        }
    }

    /**
     * Evaluates an interpolated 2D camera pose at any frame index using eased keyframes.
     */
    fun evaluateCameraAtFrame(keyframes: List<SharedCamera2DKeyframe>, frameIndex: Int): SharedCamera2DPose {
        if (keyframes.isEmpty()) return SharedCamera2DPose(0f, 0f, 1f, 0f)
        val sorted = keyframes.sortedBy { it.frameIndex }
        if (frameIndex <= sorted.first().frameIndex) {
            val k = sorted.first()
            return SharedCamera2DPose(k.panX, k.panY, k.zoom, k.rotationDeg)
        }
        if (frameIndex >= sorted.last().frameIndex) {
            val k = sorted.last()
            return SharedCamera2DPose(k.panX, k.panY, k.zoom, k.rotationDeg)
        }
        val prev = sorted.last { it.frameIndex <= frameIndex }
        val next = sorted.first { it.frameIndex >= frameIndex }
        if (prev.frameIndex == next.frameIndex) {
            return SharedCamera2DPose(prev.panX, prev.panY, prev.zoom, prev.rotationDeg)
        }
        val tRaw = (frameIndex - prev.frameIndex).toFloat() / (next.frameIndex - prev.frameIndex).toFloat()
        val t = SharedRigAndFilterEngine.evaluateEase(tRaw, prev.ease)
        return SharedCamera2DPose(
            panX = prev.panX + (next.panX - prev.panX) * t,
            panY = prev.panY + (next.panY - prev.panY) * t,
            zoom = prev.zoom + (next.zoom - prev.zoom) * t,
            rotationDeg = prev.rotationDeg + (next.rotationDeg - prev.rotationDeg) * t
        )
    }

    /**
     * Brush Studio pressure response curve (compatible with Wacom/XPPen/Huion/Android Stylus).
     */
    fun evaluatePressureWidth(baseSize: Float, pressure: Float, gamma: Float): Float {
        val p = pressure.coerceIn(0.05f, 1f).toDouble().pow(gamma.coerceIn(0.3f, 3.0f).toDouble()).toFloat()
        return max(0.8f, baseSize * (0.22f + 0.78f * p))
    }

    /**
     * Generates deterministic scatter offsets along a stroke for Brush Studio preview and stamping.
     */
    fun scatterOffset(stepIndex: Int, scatter: Float, brushSize: Float): Pair<Float, Float> {
        if (scatter <= 0.001f) return 0f to 0f
        val angle = ((stepIndex * 137.508f) % 360f) * (PI / 180.0)
        val radius = scatter.coerceIn(0f, 1f) * brushSize * 1.35f * (0.35f + 0.65f * ((stepIndex * 37 % 100) / 100f))
        return (cos(angle) * radius).toFloat() to (sin(angle) * radius).toFloat()
    }
}
