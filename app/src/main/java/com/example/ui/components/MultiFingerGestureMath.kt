package com.example.ui.components

import com.example.model.MultiFingerGesture
import com.kodanima.shared.canvas.SharedCanvasGeometry
import com.kodanima.shared.canvas.SharedMultiFingerGesture

/**
 * Calibrated multi-finger gesture classifier backed by the shared cross-platform
 * [SharedCanvasGeometry.classifyMultiFingerRelease] implementation used on Android, Windows, and Linux.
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
    ): MultiFingerGesture? = when (
        SharedCanvasGeometry.classifyMultiFingerRelease(
            maxPointers = maxPointers,
            elapsedMs = elapsedMs,
            peakCentroidDxPx = peakCentroidDxPx,
            peakCentroidDyPx = peakCentroidDyPx,
            density = density
        )
    ) {
        SharedMultiFingerGesture.TWO_FINGER_TAP -> MultiFingerGesture.TWO_FINGER_TAP
        SharedMultiFingerGesture.THREE_FINGER_TAP -> MultiFingerGesture.THREE_FINGER_TAP
        SharedMultiFingerGesture.FOUR_FINGER_TAP -> MultiFingerGesture.FOUR_FINGER_TAP
        SharedMultiFingerGesture.THREE_FINGER_SWIPE_UP -> MultiFingerGesture.THREE_FINGER_SWIPE_UP
        SharedMultiFingerGesture.THREE_FINGER_SWIPE_DOWN -> MultiFingerGesture.THREE_FINGER_SWIPE_DOWN
        SharedMultiFingerGesture.THREE_FINGER_SWIPE_LEFT -> MultiFingerGesture.THREE_FINGER_SWIPE_LEFT
        SharedMultiFingerGesture.THREE_FINGER_SWIPE_RIGHT -> MultiFingerGesture.THREE_FINGER_SWIPE_RIGHT
        null -> null
    }
}
