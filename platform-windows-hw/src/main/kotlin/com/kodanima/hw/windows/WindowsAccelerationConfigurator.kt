package com.kodanima.hw.windows

import com.kodanima.shared.RenderBackendKind

/**
 * Selects optimal hardware-accelerated rendering backend for Windows desktop
 * (Vulkan -> Direct3D11 -> OpenGL -> Software WARP) and applies Skiko / JVM flags.
 */
object WindowsAccelerationConfigurator {

    fun chooseBackend(adapter: WindowsGpuAdapter?, preferVulkan: Boolean = true): RenderBackendKind {
        if (adapter == null || !adapter.isHardwareAccelerated) {
            return RenderBackendKind.SOFTWARE_WARP
        }
        return when {
            preferVulkan && adapter.supportsVulkan -> RenderBackendKind.VULKAN
            adapter.supportsDirect3D11 -> RenderBackendKind.DIRECT3D11
            adapter.supportsOpenGl -> RenderBackendKind.OPENGL
            else -> RenderBackendKind.SOFTWARE_WARP
        }
    }

    fun buildJvmProperties(
        backend: RenderBackendKind,
        adapter: WindowsGpuAdapter?
    ): Map<String, String> {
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
            if (adapter != null) {
                put("kodanima.gpu.name", adapter.name)
                put("kodanima.gpu.vendor", adapter.vendor.name)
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
