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
            direct3DAvailable = gpu?.let {
                it.supportsDirect3D12 || it.supportsDirect3D11 || it.supportsDirect3D10 || it.supportsDirect3D9
            } == true,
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
        if (isWindows && model == "Unknown x86 CPU") {
            val out = runCmd(
                listOf("powershell", "-NoProfile", "-Command", "(Get-CimInstance Win32_Processor | Select-Object -First 1 Name,Manufacturer) -join '|'"),
                timeoutMs = 1800L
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
        val sysRoot = System.getenv("SystemRoot") ?: "C:\\Windows"
        fun hasSysDll(name: String): Boolean = File(sysRoot, "System32\\$name").exists()

        val dx12Present = hasSysDll("d3d12.dll")
        val dx11Present = hasSysDll("d3d11.dll")
        val dx10Present = hasSysDll("d3d10_1.dll") || hasSysDll("d3d10.dll")
        val dx9Present = hasSysDll("d3d9.dll")
        val vulkanPresent = hasSysDll("vulkan-1.dll")
        val openGlPresent = hasSysDll("opengl32.dll")

        val chain = buildList {
            if (dx12Present) add("DirectX 12")
            if (dx11Present) add("DirectX 11")
            if (dx10Present) add("DirectX 10")
            if (openGlPresent) add("OpenGL")
            if (vulkanPresent) add("Vulkan")
            if (dx9Present) add("DirectX 9")
            add("WARP Software")
        }

        val psScript = "Get-CimInstance Win32_VideoController | ForEach-Object { \"\$(\$_.Name)|\$(\$_.DriverVersion)|\$(\$_.AdapterRAM)\" }"
        val raw = runCmd(listOf("powershell", "-NoProfile", "-Command", psScript), timeoutMs = 2000L)
        if (raw.isNullOrBlank()) {
            warnings += "Sem resposta de Win32_VideoController; aplicando fallback direto via DLLs DirectX/OpenGL."
            val fastAccel = dx11Present || dx12Present || openGlPresent
            return if (fastAccel) {
                listOf(
                    WindowsGpuAdapter(
                        name = "Windows GPU (DirectX/OpenGL)",
                        vendor = WindowsGpuVendor.UNKNOWN,
                        driverVersion = "system",
                        dedicatedVramMb = 0L,
                        isHardwareAccelerated = true,
                        supportsVulkan = false,
                        supportsDirect3D11 = dx11Present,
                        supportsOpenGl = openGlPresent,
                        supportsDirect3D12 = dx12Present,
                        supportsDirect3D10 = dx10Present,
                        supportsDirect3D9 = dx9Present,
                        fallbackChain = chain
                    )
                )
            } else {
                emptyList()
            }
        }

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
                    supportsDirect3D11 = isHw && dx11Present,
                    supportsOpenGl = isHw && openGlPresent,
                    supportsDirect3D12 = isHw && dx12Present,
                    supportsDirect3D10 = isHw && dx10Present,
                    supportsDirect3D9 = isHw && dx9Present,
                    fallbackChain = if (isHw) chain else listOf("WARP Software")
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
        val sb = StringBuilder()
        val reader = Thread({
            runCatching {
                BufferedReader(InputStreamReader(process.inputStream)).use { br ->
                    val buf = CharArray(2048)
                    var total = 0
                    while (true) {
                        val n = br.read(buf)
                        if (n <= 0) break
                        if (total < 65_536) {
                            val keep = minOf(n, 65_536 - total)
                            sb.append(buf, 0, keep)
                            total += keep
                        }
                    }
                }
            }
        }, "kodanima-win-probe").apply { isDaemon = true; start() }

        val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        if (!finished) {
            process.destroyForcibly()
            runCatching { process.inputStream.close() }
            reader.join(200L)
            return null
        }
        reader.join(500L)
        val output = sb.toString()
        output.takeIf { process.exitValue() == 0 && it.isNotBlank() }
    }.getOrNull()
}
