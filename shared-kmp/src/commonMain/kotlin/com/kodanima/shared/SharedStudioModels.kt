package com.kodanima.shared

import com.kodanima.shared.platform.SharedPlatformCapabilities

/**
 * Shared cross-platform hardware acceleration, brush format, FPS validation,
 * and workspace mode definitions reused across Android, Windows, and Linux.
 */
enum class RenderBackendKind {
    VULKAN,
    DIRECT3D11,
    OPENGL_MESA,
    OPENGL,
    SOFTWARE_WARP,
    SOFTWARE_LLVMPIPE
}

data class HardwareAccelerationProfile(
    val platform: String,
    val cpuName: String,
    val cpuCores: Int,
    val gpuName: String,
    val gpuVendor: String,
    val vramMb: Long,
    val backend: RenderBackendKind,
    val hardwareAccelerated: Boolean,
    val vulkanAvailable: Boolean,
    val openGlAvailable: Boolean,
    val direct3DAvailable: Boolean,
    val mesaDriver: String? = null
)

enum class SharedStudioMode(val id: String, val displayName: String) {
    MOBILE("MOBILE", "Kodanima Mobile"),
    PC("PC", "Kodanima PC"),
    KODANIMA_MOD("KODANIMA_MOD", "Kodanima Mod"),
    CLIP_MODE("CLIP_MODE", "Clip Mode EX"),
    CLIP_NEO("CLIP_NEO", "Clip Neo")
}

object FpsValidator {
    const val MIN_FPS = 1
    const val MAX_FPS = 120
    const val DEFAULT_FPS = 12

    fun clamp(fps: Int): Int = fps.coerceIn(MIN_FPS, MAX_FPS)

    fun parseOrNull(raw: String): Int? {
        val digits = raw.trim()
        if (digits.isEmpty()) return null
        val value = digits.toIntOrNull() ?: return null
        return clamp(value)
    }
}

object BrushFormatSupport {
    val SUPPORTED_EXTENSIONS: Set<String> = setOf("kpp", "bundle", "sut", "abr", "gbr", "gih", "pat")

    fun isSupportedFilename(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in SUPPORTED_EXTENSIONS
    }
}

data class SharedWorkspaceState(
    val mode: SharedStudioMode = SharedStudioMode.CLIP_MODE,
    val projectName: String = "Untitled",
    val canvasWidth: Int = 1280,
    val canvasHeight: Int = 720,
    val fps: Int = FpsValidator.DEFAULT_FPS,
    val activeToolId: String = "pen",
    val brushSize: Float = 8f,
    val brushOpacity: Float = 1f,
    val currentFrameIndex: Int = 0,
    val totalFrames: Int = 24
)

expect fun detectPlatformName(): String
expect fun detectPlatformCapabilities(): SharedPlatformCapabilities
