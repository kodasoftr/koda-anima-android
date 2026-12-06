package com.example.ui.components

import com.example.model.MultiFingerGesture
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Calibrated multi-finger gesture classifier designed to prevent accidental 3-finger swipe triggers
 * during quick 3-finger taps (e.g. staggered lift-off or slight downward finger pad roll).
 */
object MultiFingerGestureMath {
    const val TWO_FINGER_TAP_MAX_DISP_DP = 32f
    const val TWO_FINGER_TAP_MAX_MS = 460L

    const val THREE_FINGER_TAP_MAX_DISP_DP = 42f
    const val THREE_FINGER_TAP_MAX_MS = 580L

    const val THREE_FINGER_SWIPE_MIN_DISP_DP = 76f
    const val THREE_FINGER_SWIPE_MIN_ELAPSED_MS = 75L
    const val THREE_FINGER_SWIPE_DOMINANCE_RATIO = 1.45f

    const val FOUR_FINGER_TAP_MAX_DISP_DP = 38f
    const val FOUR_FINGER_TAP_MAX_MS = 600L

    fun classifyRelease(
        maxPointers: Int,
        elapsedMs: Long,
        peakCentroidDxPx: Float,
        peakCentroidDyPx: Float,
        density: Float
    ): MultiFingerGesture? {
        val dScale = density.coerceAtLeast(1f)
        val dispPx = hypot(peakCentroidDxPx, peakCentroidDyPx)
        val absDx = abs(peakCentroidDxPx)
        val absDy = abs(peakCentroidDyPx)

        return when {
            maxPointers == 2 &&
                elapsedMs <= TWO_FINGER_TAP_MAX_MS &&
                dispPx <= TWO_FINGER_TAP_MAX_DISP_DP * dScale ->
                MultiFingerGesture.TWO_FINGER_TAP

            maxPointers == 3 &&
                elapsedMs <= THREE_FINGER_TAP_MAX_MS &&
                dispPx <= THREE_FINGER_TAP_MAX_DISP_DP * dScale ->
                MultiFingerGesture.THREE_FINGER_TAP

            maxPointers == 3 &&
                elapsedMs >= THREE_FINGER_SWIPE_MIN_ELAPSED_MS &&
                dispPx >= THREE_FINGER_SWIPE_MIN_DISP_DP * dScale -> {
                val verticalDominant = absDy >= absDx * THREE_FINGER_SWIPE_DOMINANCE_RATIO
                val horizontalDominant = absDx >= absDy * THREE_FINGER_SWIPE_DOMINANCE_RATIO
                when {
                    verticalDominant && peakCentroidDyPx < 0f -> MultiFingerGesture.THREE_FINGER_SWIPE_UP
                    verticalDominant && peakCentroidDyPx > 0f -> MultiFingerGesture.THREE_FINGER_SWIPE_DOWN
                    horizontalDominant && peakCentroidDxPx < 0f -> MultiFingerGesture.THREE_FINGER_SWIPE_LEFT
                    horizontalDominant && peakCentroidDxPx > 0f -> MultiFingerGesture.THREE_FINGER_SWIPE_RIGHT
                    else -> null
                }
            }

            maxPointers >= 4 &&
                elapsedMs <= FOUR_FINGER_TAP_MAX_MS &&
                dispPx <= FOUR_FINGER_TAP_MAX_DISP_DP * dScale ->
                MultiFingerGesture.FOUR_FINGER_TAP

            else -> null
        }
    }
}
