package com.kodanima.shared.animation

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure-Kotlin 2D Rig / Cut-Out Forward Kinematics, Timeline Easing, and Color/Expression Filters.
 * Shared identically by Android (`:app`), Windows, and Linux (`:desktop-app`).
 */
data class SharedBone2D(
    val id: String,
    val name: String,
    val parentId: String? = null,
    val localX: Float = 0f,
    val localY: Float = 0f,
    val length: Float = 80f,
    val localAngleDeg: Float = 0f
)

data class SharedBoneWorldPose(
    val id: String,
    val name: String,
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val worldAngleDeg: Float
)

enum class SharedEaseKind(val id: String, val labelPt: String) {
    LINEAR("LINEAR", "Linear"),
    EASE_IN("EASE_IN", "Ease In"),
    EASE_OUT("EASE_OUT", "Ease Out"),
    EASE_IN_OUT("EASE_IN_OUT", "Ease In-Out")
}

data class SharedColorFilterParams(
    val expressionMode: Int = 0, // 0=Color, 1=Grayscale Rec.709, 2=Mono 1-bit
    val brightness: Float = 0f,  // -1..+1
    val contrast: Float = 1f,    // 0.2..2.5
    val saturation: Float = 1f,  // 0..2.0
    val invert: Boolean = false,
    val sepia: Boolean = false,
    val posterizeLevels: Int = 0 // 0=off, 2..8=levels
)

object SharedRigAndFilterEngine {

    /**
     * Resolves hierarchical Forward Kinematics world transforms for a 2D bone skeleton.
     */
    fun resolveWorldTransforms(bones: List<SharedBone2D>): List<SharedBoneWorldPose> {
        val byId = bones.associateBy { it.id }
        val resolved = LinkedHashMap<String, SharedBoneWorldPose>()

        fun solve(bone: SharedBone2D, depth: Int): SharedBoneWorldPose {
            resolved[bone.id]?.let { return it }
            val parentPose = if (depth < 24 && bone.parentId != null) {
                byId[bone.parentId]?.let { solve(it, depth + 1) }
            } else null

            val startX: Float
            val startY: Float
            val worldAngle: Float
            if (parentPose == null) {
                startX = bone.localX
                startY = bone.localY
                worldAngle = bone.localAngleDeg
            } else {
                val prad = parentPose.worldAngleDeg * (PI / 180.0)
                val cp = cos(prad).toFloat()
                val sp = sin(prad).toFloat()
                startX = parentPose.endX + (bone.localX * cp - bone.localY * sp)
                startY = parentPose.endY + (bone.localX * sp + bone.localY * cp)
                worldAngle = parentPose.worldAngleDeg + bone.localAngleDeg
            }

            val rad = worldAngle * (PI / 180.0)
            val endX = startX + (cos(rad) * bone.length).toFloat()
            val endY = startY + (sin(rad) * bone.length).toFloat()
            val pose = SharedBoneWorldPose(bone.id, bone.name, startX, startY, endX, endY, worldAngle)
            resolved[bone.id] = pose
            return pose
        }

        return bones.map { solve(it, 0) }
    }

    fun evaluateEase(tRaw: Float, ease: SharedEaseKind): Float {
        val t = tRaw.coerceIn(0f, 1f)
        return when (ease) {
            SharedEaseKind.LINEAR -> t
            SharedEaseKind.EASE_IN -> t * t
            SharedEaseKind.EASE_OUT -> 1f - (1f - t) * (1f - t)
            SharedEaseKind.EASE_IN_OUT -> if (t < 0.5f) 2f * t * t else 1f - (-2f * t + 2f).let { it * it } * 0.5f
        }
    }

    /**
     * Exact Clip Mode Expression Color mapping (Color=identity, Gray=Rec.709, Mono=binary threshold).
     */
    fun applyExpressionColorArgb(srcArgb: Int, exprModeId: Int): Int {
        val a = (srcArgb ushr 24) and 0xFF
        val r = ((srcArgb ushr 16) and 0xFF) / 255f
        val g = ((srcArgb ushr 8) and 0xFF) / 255f
        val b = (srcArgb and 0xFF) / 255f
        val lum = (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)
        return when (exprModeId) {
            1 -> {
                val v = (lum * 255f).roundToInt().coerceIn(0, 255)
                (a shl 24) or (v shl 16) or (v shl 8) or v
            }
            2 -> {
                val v = if (lum >= 0.50f) 255 else 0
                (a shl 24) or (v shl 16) or (v shl 8) or v
            }
            else -> srcArgb
        }
    }

    /**
     * Full cross-platform color filter pipeline for strokes, frames, and palette swatches.
     */
    fun applyColorFilter(srcArgb: Int, params: SharedColorFilterParams): Int {
        val a = (srcArgb ushr 24) and 0xFF
        var r = ((srcArgb ushr 16) and 0xFF) / 255f
        var g = ((srcArgb ushr 8) and 0xFF) / 255f
        var b = (srcArgb and 0xFF) / 255f

        // Brightness & contrast
        r = ((r - 0.5f) * params.contrast + 0.5f + params.brightness).coerceIn(0f, 1f)
        g = ((g - 0.5f) * params.contrast + 0.5f + params.brightness).coerceIn(0f, 1f)
        b = ((b - 0.5f) * params.contrast + 0.5f + params.brightness).coerceIn(0f, 1f)

        // Saturation
        val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
        r = (lum + (r - lum) * params.saturation).coerceIn(0f, 1f)
        g = (lum + (g - lum) * params.saturation).coerceIn(0f, 1f)
        b = (lum + (b - lum) * params.saturation).coerceIn(0f, 1f)

        // Sepia
        if (params.sepia) {
            val sr = (r * 0.393f + g * 0.769f + b * 0.189f).coerceIn(0f, 1f)
            val sg = (r * 0.349f + g * 0.686f + b * 0.168f).coerceIn(0f, 1f)
            val sb = (r * 0.272f + g * 0.534f + b * 0.131f).coerceIn(0f, 1f)
            r = sr; g = sg; b = sb
        }

        // Posterize
        if (params.posterizeLevels in 2..12) {
            val n = (params.posterizeLevels - 1).toFloat()
            r = ((r * n).roundToInt() / n).coerceIn(0f, 1f)
            g = ((g * n).roundToInt() / n).coerceIn(0f, 1f)
            b = ((b * n).roundToInt() / n).coerceIn(0f, 1f)
        }

        // Invert
        if (params.invert) {
            r = 1f - r; g = 1f - g; b = 1f - b
        }

        val combined = (a shl 24) or
            ((r * 255f).roundToInt().coerceIn(0, 255) shl 16) or
            ((g * 255f).roundToInt().coerceIn(0, 255) shl 8) or
            (b * 255f).roundToInt().coerceIn(0, 255)

        return applyExpressionColorArgb(combined, params.expressionMode)
    }

    /**
     * Expands frame hold counts into a flat playback index array (exposure sheet).
     */
    fun expandExposureSheet(holdCounts: List<Int>): IntArray {
        val total = holdCounts.sumOf { it.coerceAtLeast(1) }
        val out = IntArray(total)
        var cursor = 0
        holdCounts.forEachIndexed { idx, holds ->
            val count = holds.coerceAtLeast(1)
            repeat(count) {
                out[cursor++] = idx
            }
        }
        return out
    }
}
