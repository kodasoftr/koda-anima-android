package com.kodanima.hw.windows

import com.kodanima.shared.RenderBackendKind

/**
 * Selects optimal hardware-accelerated rendering backend for Windows desktop
 * (DirectX 12 -> Vulkan -> DirectX 11 -> DirectX 10 -> OpenGL -> DirectX 9 -> WARP)
 * and applies Skiko / JVM flags without altering the shared RenderBackendKind enum.
 */
object WindowsAccelerationConfigurator {

    fun chooseBackend(adapter: WindowsGpuAdapter?, preferVulkan: Boolean = false): RenderBackendKind {
        if (adapter == null || !adapter.isHardwareAccelerated) {
            return RenderBackendKind.SOFTWARE_WARP
        }
        return when {
            preferVulkan && adapter.supportsVulkan -> RenderBackendKind.VULKAN
            adapter.supportsDirect3D12 -> RenderBackendKind.DIRECT3D11
            adapter.supportsVulkan -> RenderBackendKind.VULKAN
            adapter.supportsDirect3D11 || adapter.supportsDirect3D10 -> RenderBackendKind.DIRECT3D11
            adapter.supportsOpenGl -> RenderBackendKind.OPENGL
            adapter.supportsDirect3D9 -> RenderBackendKind.DIRECT3D11
            else -> RenderBackendKind.SOFTWARE_WARP
        }
    }

    fun chooseDirectXLevel(adapter: WindowsGpuAdapter?): String? {
        if (adapter == null || !adapter.isHardwareAccelerated) return null
        return when {
            adapter.supportsDirect3D12 -> "12"
            adapter.supportsDirect3D11 -> "11"
            adapter.supportsDirect3D10 -> "10"
            adapter.supportsDirect3D9 -> "9"
            else -> null
        }
    }

    fun buildJvmProperties(
        backend: RenderBackendKind,
        adapter: WindowsGpuAdapter?
    ): Map<String, String> {
        val dxLevel = chooseDirectXLevel(adapter)
        val skikoApi = when (backend) {
            RenderBackendKind.VULKAN -> "VULKAN"
            RenderBackendKind.DIRECT3D11 -> "DIRECT3D"
            RenderBackendKind.OPENGL, RenderBackendKind.OPENGL_MESA -> "OPENGL"
            RenderBackendKind.SOFTWARE_WARP, RenderBackendKind.SOFTWARE_LLVMPIPE -> "SOFTWARE"
        }
        return buildMap {
            put("skiko.renderApi", skikoApi)
            put("skiko.vsync.enabled", "true")
            put("sun.java2d.d3d", if (backend == RenderBackendKind.DIRECT3D11) "true" else "false")
            put("sun.java2d.opengl", if (backend == RenderBackendKind.OPENGL) "true" else "false")
            if (dxLevel != null) {
                put("kodanima.gpu.directxLevel", dxLevel)
            }
            if (adapter != null) {
                put("kodanima.gpu.name", adapter.name)
                put("kodanima.gpu.vendor", adapter.vendor.name)
                if (adapter.fallbackChain.isNotEmpty()) {
                    put("kodanima.gpu.fallbackChain", adapter.fallbackChain.joinToString(" -> "))
                }
            }
        }
    }

    /**
     * Call BEFORE initializing any AWT / Compose Multiplatform Window on Windows.
     */
    fun applySystemProperties(report: WindowsHardwareReport = WindowsHardwareDetector.detect()): WindowsHardwareReport {
        report.jvmProperties.forEach { (k, v) ->
            if (System.getProperty(k).isNullOrBlank()) {
                System.setProperty(k, v)
            }
        }
        return report
    }
}
