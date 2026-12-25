package com.kodanima.hw.windows

import com.kodanima.shared.HardwareAccelerationProfile
import com.kodanima.shared.RenderBackendKind
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * Probes Windows CPU/GPU capabilities via JVM environment + PowerShell CIM/WMI
 * (gracefully degrading when running on non-Windows hosts or restricted environments).
 */
object WindowsHardwareDetector {

    fun detect(): WindowsHardwareReport {
        val warnings = mutableListOf<String>()
        val isWindows = System.getProperty("os.name").orEmpty().contains("win", ignoreCase = true)
        val cpu = probeCpu(isWindows, warnings)
        val adapters = if (isWindows) probeGpuAdapters(warnings) else emptyList()
        if (!isWindows) {
            warnings += "Host atual não é Windows; usando perfil de fallback seguro."
        }
        val primary = adapters.firstOrNull { it.isHardwareAccelerated } ?: adapters.firstOrNull()
        val backend = WindowsAccelerationConfigurator.chooseBackend(primary)
        val jvmProps = WindowsAccelerationConfigurator.buildJvmProperties(backend, primary)

        return WindowsHardwareReport(
            cpu = cpu,
            adapters = adapters,
            primaryAdapter = primary,
            selectedBackend = backend,
            jvmProperties = jvmProps,
            warnings = warnings
        )
    }

    fun toSharedProfile(report: WindowsHardwareReport = detect()): HardwareAccelerationProfile {
        val gpu = report.primaryAdapter
        return HardwareAccelerationProfile(
            platform = "windows",
            cpuName = report.cpu.modelName,
            cpuCores = report.cpu.logicalCores,
            gpuName = gpu?.name ?: "Microsoft Basic Render Driver",
            gpuVendor = gpu?.vendor?.name ?: "UNKNOWN",
            vramMb = gpu?.dedicatedVramMb ?: 0L,
            backend = report.selectedBackend,
            hardwareAccelerated = gpu?.isHardwareAccelerated == true,
            vulkanAvailable = gpu?.supportsVulkan == true,
            openGlAvailable = gpu?.supportsOpenGl == true,
            direct3DAvailable = gpu?.supportsDirect3D11 == true,
            mesaDriver = null
        )
    }

    private fun probeCpu(isWindows: Boolean, warnings: MutableList<String>): WindowsCpuInfo {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val arch = System.getProperty("os.arch").orEmpty().ifBlank { "x86_64" }
        var model = System.getenv("PROCESSOR_IDENTIFIER").orEmpty().ifBlank { "Unknown x86 CPU" }
        var vendor = when {
            model.contains("AuthenticAMD", true) || model.contains("AMD", true) -> "AMD"
            model.contains("GenuineIntel", true) || model.contains("Intel", true) -> "Intel"
            arch.contains("aarch64", true) || arch.contains("arm64", true) -> "ARM64"
            else -> "Unknown"
        }
        if (isWindows) {
            val out = runCmd(
                listOf("powershell", "-NoProfile", "-Command", "(Get-CimInstance Win32_Processor | Select-Object -First 1 Name,Manufacturer) -join '|'"),
                timeoutMs = 3000L
            )
            if (!out.isNullOrBlank()) {
                val nameMatch = Regex("""Name=([^;\}|]+)""").find(out)?.groupValues?.getOrNull(1)?.trim()
                val mfgMatch = Regex("""Manufacturer=([^;\}|]+)""").find(out)?.groupValues?.getOrNull(1)?.trim()
                if (!nameMatch.isNullOrBlank()) model = nameMatch
                if (!mfgMatch.isNullOrBlank()) vendor = mfgMatch
            } else {
                warnings += "Não foi possível consultar Win32_Processor via PowerShell."
            }
        }
        val isX64 = arch.contains("64") && !arch.contains("arm", true)
        return WindowsCpuInfo(
            vendor = vendor,
            modelName = model,
            logicalCores = cores,
            architecture = arch,
            supportsAvx2 = isX64,
            supportsSse42 = isX64
        )
    }

    private fun probeGpuAdapters(warnings: MutableList<String>): List<WindowsGpuAdapter> {
        val psScript = "Get-CimInstance Win32_VideoController | ForEach-Object { \"\$(\$_.Name)|\$(\$_.DriverVersion)|\$(\$_.AdapterRAM)\" }"
        val raw = runCmd(listOf("powershell", "-NoProfile", "-Command", psScript), timeoutMs = 4000L)
        if (raw.isNullOrBlank()) {
            warnings += "Sem resposta de Win32_VideoController; aplicando fallback Direct3D11/OpenGL."
            return emptyList()
        }
        val vulkanPresent = File(System.getenv("SystemRoot") ?: "C:\\Windows", "System32\\vulkan-1.dll").exists()
        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.contains('|') }
            .mapNotNull { line ->
                val parts = line.split('|')
                val name = parts.getOrNull(0)?.trim().orEmpty()
                if (name.isEmpty()) return@mapNotNull null
                val driver = parts.getOrNull(1)?.trim().orEmpty().ifBlank { "unknown" }
                val ramBytes = parts.getOrNull(2)?.trim()?.toLongOrNull() ?: 0L
                val vramMb = if (ramBytes > 0L) ramBytes / (1024L * 1024L) else 0L
                val vendor = classifyVendor(name)
                val isHw = vendor != WindowsGpuVendor.MICROSOFT_WARP &&
                    !name.contains("Basic Display", ignoreCase = true) &&
                    !name.contains("Remote", ignoreCase = true)
                WindowsGpuAdapter(
                    name = name,
                    vendor = vendor,
                    driverVersion = driver,
                    dedicatedVramMb = vramMb,
                    isHardwareAccelerated = isHw,
                    supportsVulkan = isHw && vulkanPresent,
                    supportsDirect3D11 = isHw,
                    supportsOpenGl = isHw
                )
            }
            .toList()
    }

    internal fun classifyVendor(name: String): WindowsGpuVendor = when {
        name.contains("NVIDIA", true) || name.contains("GeForce", true) || name.contains("RTX", true) || name.contains("GTX", true) -> WindowsGpuVendor.NVIDIA
        name.contains("AMD", true) || name.contains("Radeon", true) -> WindowsGpuVendor.AMD
        name.contains("Intel", true) || name.contains("Arc", true) || name.contains("Iris", true) || name.contains("UHD", true) -> WindowsGpuVendor.INTEL
        name.contains("Microsoft Basic", true) || name.contains("WARP", true) -> WindowsGpuVendor.MICROSOFT_WARP
        else -> WindowsGpuVendor.UNKNOWN
    }

    private fun runCmd(command: List<String>, timeoutMs: Long): String? = runCatching {
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        val output = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
        if (!process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
            process.destroyForcibly()
            return null
        }
        output.takeIf { process.exitValue() == 0 && it.isNotBlank() }
    }.getOrNull()
}
