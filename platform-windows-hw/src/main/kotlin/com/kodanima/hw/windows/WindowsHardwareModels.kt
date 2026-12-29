package com.kodanima.hw.windows

import com.kodanima.shared.RenderBackendKind

/**
 * Windows CPU instruction-set capabilities and GPU adapter telemetry.
 */
data class WindowsCpuInfo(
    val vendor: String,
    val modelName: String,
    val logicalCores: Int,
    val architecture: String,
    val supportsAvx2: Boolean,
    val supportsSse42: Boolean
)

enum class WindowsGpuVendor {
    NVIDIA,
    AMD,
    INTEL,
    MICROSOFT_WARP,
    UNKNOWN
}

data class WindowsGpuAdapter(
    val name: String,
    val vendor: WindowsGpuVendor,
    val driverVersion: String,
    val dedicatedVramMb: Long,
    val isHardwareAccelerated: Boolean,
    val supportsVulkan: Boolean,
    val supportsDirect3D11: Boolean,
    val supportsOpenGl: Boolean,
    val supportsDirect3D12: Boolean = false,
    val supportsDirect3D10: Boolean = false,
    val supportsDirect3D9: Boolean = false,
    val fallbackChain: List<String> = emptyList()
)

data class WindowsHardwareReport(
    val cpu: WindowsCpuInfo,
    val adapters: List<WindowsGpuAdapter>,
    val primaryAdapter: WindowsGpuAdapter?,
    val selectedBackend: RenderBackendKind,
    val jvmProperties: Map<String, String>,
    val warnings: List<String> = emptyList(),
    val fallbackChain: List<String> = primaryAdapter?.fallbackChain.orEmpty()
)
