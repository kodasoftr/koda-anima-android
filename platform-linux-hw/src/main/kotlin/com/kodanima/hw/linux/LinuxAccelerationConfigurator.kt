package com.kodanima.hw.linux

import com.kodanima.shared.RenderBackendKind

/**
 * Selects optimal Linux rendering backend:
 *   VULKAN -> OPENGL_MESA (radeonsi / iris / zink / proprietary GL) -> SOFTWARE_LLVMPIPE
 * and builds Mesa / Vulkan / NVIDIA PRIME environment variables & Skiko JVM properties.
 */
object LinuxAccelerationConfigurator {

    fun chooseBackend(
        gpu: LinuxGpuInfo,
        preferVulkan: Boolean = System.getProperty("skiko.renderApi")?.equals("VULKAN", ignoreCase = true) == true
    ): RenderBackendKind {
        return when {
            preferVulkan && gpu.supportsVulkan -> RenderBackendKind.VULKAN
            gpu.supportsOpenGlMesa -> RenderBackendKind.OPENGL_MESA
            else -> RenderBackendKind.SOFTWARE_LLVMPIPE
        }
    }

    fun buildRecommendedEnv(
        backend: RenderBackendKind,
        gpu: LinuxGpuInfo
    ): Map<String, String> = buildMap {
        when (backend) {
            RenderBackendKind.VULKAN -> {
                val preferredIcd = pickBestVulkanIcd(gpu)
                if (preferredIcd != null) put("VK_ICD_FILENAMES", preferredIcd)
                if (gpu.vendor == LinuxGpuVendor.NVIDIA) {
                    put("__NV_PRIME_RENDER_OFFLOAD", "1")
                    put("__VK_LAYER_NV_optimus", "NVIDIA_only")
                }
            }
            RenderBackendKind.OPENGL_MESA -> {
                if (gpu.vendor == LinuxGpuVendor.NVIDIA) {
                    put("__NV_PRIME_RENDER_OFFLOAD", "1")
                    put("__GLX_VENDOR_LIBRARY_NAME", "nvidia")
                } else if (!gpu.mesaDriver.isNullOrBlank()) {
                    put("MESA_LOADER_DRIVER_OVERRIDE", gpu.mesaDriver)
                }
                put("vblank_mode", "1")
            }
            else -> {
                put("LIBGL_ALWAYS_SOFTWARE", "1")
                put("GALLIUM_DRIVER", "llvmpipe")
            }
        }
    }

    fun buildJvmProperties(
        backend: RenderBackendKind,
        gpu: LinuxGpuInfo
    ): Map<String, String> {
        val skikoApi = when (backend) {
            RenderBackendKind.VULKAN -> "VULKAN"
            RenderBackendKind.OPENGL_MESA, RenderBackendKind.OPENGL -> "OPENGL"
            else -> "SOFTWARE"
        }
        return buildMap {
            put("skiko.renderApi", skikoApi)
            put("skiko.vsync.enabled", "true")
            put("sun.java2d.opengl", if (backend == RenderBackendKind.OPENGL_MESA || backend == RenderBackendKind.OPENGL) "true" else "false")
            put("kodanima.gpu.name", gpu.vulkanDeviceName ?: gpu.name)
            put("kodanima.gpu.vendor", gpu.vendor.name)
            gpu.mesaDriver?.let { put("kodanima.mesa.driver", it) }
        }
    }

    fun applySystemProperties(report: LinuxHardwareReport = LinuxHardwareDetector.detect()): LinuxHardwareReport {
        report.jvmProperties.forEach { (k, v) ->
            if (System.getProperty(k).isNullOrBlank()) {
                System.setProperty(k, v)
            }
        }
        return report
    }

    private fun pickBestVulkanIcd(gpu: LinuxGpuInfo): String? {
        if (gpu.vulkanIcds.isEmpty()) return null
        return when (gpu.vendor) {
            LinuxGpuVendor.NVIDIA -> gpu.vulkanIcds.firstOrNull { it.contains("nvidia", true) }
            LinuxGpuVendor.AMD -> gpu.vulkanIcds.firstOrNull { it.contains("radeon", true) || it.contains("amd", true) }
            LinuxGpuVendor.INTEL -> gpu.vulkanIcds.firstOrNull { it.contains("intel", true) }
            else -> null
        } ?: gpu.vulkanIcds.firstOrNull { !it.contains("lvp", true) } ?: gpu.vulkanIcds.first()
    }
}
