package com.kodanima.hw.linux

import com.kodanima.shared.RenderBackendKind

data class LinuxCpuInfo(
    val vendor: String,
    val modelName: String,
    val logicalCores: Int,
    val architecture: String,
    val flags: Set<String>
)

enum class LinuxGpuVendor {
    AMD,
    INTEL,
    NVIDIA,
    SOFTWARE_LLVMPIPE,
    UNKNOWN
}

data class LinuxGpuInfo(
    val name: String,
    val vendor: LinuxGpuVendor,
    val drmNodes: List<String>,
    val mesaVersion: String?,
    val mesaDriver: String?,
    val vulkanIcds: List<String>,
    val vulkanDeviceName: String?,
    val supportsVulkan: Boolean,
    val supportsOpenGlMesa: Boolean
)

data class LinuxHardwareReport(
    val cpu: LinuxCpuInfo,
    val gpu: LinuxGpuInfo,
    val selectedBackend: RenderBackendKind,
    val recommendedEnv: Map<String, String>,
    val jvmProperties: Map<String, String>,
    val warnings: List<String> = emptyList()
)
