package com.kodanima.hw.linux

import com.kodanima.shared.HardwareAccelerationProfile
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * Probes Linux CPU (/proc/cpuinfo), DRM GPUs (/sys/class/drm, lspci),
 * Mesa DRI/OpenGL (glxinfo), and Vulkan ICDs (/usr/share/vulkan/icd.d, vulkaninfo).
 */
object LinuxHardwareDetector {

    fun detect(): LinuxHardwareReport {
        val warnings = mutableListOf<String>()
        val isLinux = System.getProperty("os.name").orEmpty().contains("linux", ignoreCase = true)
        val cpu = probeCpu(isLinux)
        val gpu = if (isLinux) probeGpu(warnings) else LinuxGpuInfo(
            name = "Fallback Software Rasterizer",
            vendor = LinuxGpuVendor.UNKNOWN,
            drmNodes = emptyList(),
            mesaVersion = null,
            mesaDriver = null,
            vulkanIcds = emptyList(),
            vulkanDeviceName = null,
            supportsVulkan = false,
            supportsOpenGlMesa = false
        )
        if (!isLinux) {
            warnings += "Host atual não é Linux; usando fallback seguro."
        }
        val backend = LinuxAccelerationConfigurator.chooseBackend(gpu)
        val env = LinuxAccelerationConfigurator.buildRecommendedEnv(backend, gpu)
        val jvmProps = LinuxAccelerationConfigurator.buildJvmProperties(backend, gpu)
        return LinuxHardwareReport(
            cpu = cpu,
            gpu = gpu,
            selectedBackend = backend,
            recommendedEnv = env,
            jvmProperties = jvmProps,
            warnings = warnings
        )
    }

    fun toSharedProfile(report: LinuxHardwareReport = detect()): HardwareAccelerationProfile {
        val gpu = report.gpu
        return HardwareAccelerationProfile(
            platform = "linux",
            cpuName = report.cpu.modelName,
            cpuCores = report.cpu.logicalCores,
            gpuName = gpu.vulkanDeviceName ?: gpu.name,
            gpuVendor = gpu.vendor.name,
            vramMb = 0L,
            backend = report.selectedBackend,
            hardwareAccelerated = gpu.vendor != LinuxGpuVendor.SOFTWARE_LLVMPIPE &&
                (gpu.supportsVulkan || gpu.supportsOpenGlMesa),
            vulkanAvailable = gpu.supportsVulkan,
            openGlAvailable = gpu.supportsOpenGlMesa,
            direct3DAvailable = false,
            mesaDriver = gpu.mesaDriver
        )
    }

    private fun probeCpu(isLinux: Boolean): LinuxCpuInfo {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val arch = System.getProperty("os.arch").orEmpty().ifBlank { "x86_64" }
        var vendor = "Unknown"
        var model = "Unknown CPU"
        val flags = mutableSetOf<String>()

        if (isLinux) {
            val cpuInfo = File("/proc/cpuinfo")
            if (cpuInfo.canRead()) {
                cpuInfo.useLines { seq ->
                    for (line in seq) {
                        val idx = line.indexOf(':')
                        if (idx <= 0) continue
                        val key = line.substring(0, idx).trim()
                        val value = line.substring(idx + 1).trim()
                        when (key) {
                            "vendor_id" -> if (vendor == "Unknown" && value.isNotEmpty()) vendor = value
                            "model name" -> if (model == "Unknown CPU" && value.isNotEmpty()) model = value
                            "Hardware" -> if (model == "Unknown CPU" && value.isNotEmpty()) model = value
                            "flags", "Features" -> if (flags.isEmpty() && value.isNotEmpty()) {
                                flags.addAll(value.split(Regex("""\s+""")))
                            }
                        }
                    }
                }
            }
        }
        return LinuxCpuInfo(
            vendor = vendor,
            modelName = model,
            logicalCores = cores,
            architecture = arch,
            flags = flags
        )
    }

    private fun probeGpu(warnings: MutableList<String>): LinuxGpuInfo {
        val drmDir = File("/sys/class/drm")
        val drmNodes = if (drmDir.isDirectory) {
            drmDir.listFiles()
                ?.map { it.name }
                ?.filter { it.startsWith("renderD") || Regex("""^card\d+$""").matches(it) }
                ?.sorted()
                .orEmpty()
        } else emptyList()

        val pciLine = runCmd(listOf("lspci", "-nn"), timeoutMs = 1500L)
            ?.lineSequence()
            ?.firstOrNull { it.contains("VGA", true) || it.contains("3D controller", true) || it.contains("Display controller", true) }
            ?.trim()
            .orEmpty()

        val glxOut = runCmd(listOf("glxinfo", "-B"), timeoutMs = 1500L)
        val mesaVersion = glxOut?.lineSequence()
            ?.firstOrNull { it.contains("OpenGL version string", true) }
            ?.substringAfter(':')
            ?.trim()
        val glRenderer = glxOut?.lineSequence()
            ?.firstOrNull { it.contains("OpenGL renderer string", true) }
            ?.substringAfter(':')
            ?.trim()
        val isLlvmPipe = glRenderer?.contains("llvmpipe", true) == true ||
            glRenderer?.contains("softpipe", true) == true

        val icdDir = File("/usr/share/vulkan/icd.d")
        val icds = if (icdDir.isDirectory) {
            icdDir.listFiles()
                ?.filter { it.isFile && it.extension == "json" }
                ?.map { it.absolutePath }
                ?.sorted()
                .orEmpty()
        } else emptyList()

        val wantVulkan = System.getProperty("skiko.renderApi")?.equals("VULKAN", ignoreCase = true) == true
        val vkOut = if (wantVulkan) runCmd(listOf("vulkaninfo", "--summary"), timeoutMs = 1800L) else null
        val vkDevice = vkOut?.lineSequence()
            ?.firstOrNull { it.contains("deviceName", true) }
            ?.substringAfter('=')
            ?.trim()

        val combinedName = glRenderer?.ifBlank { null }
            ?: vkDevice?.ifBlank { null }
            ?: pciLine.ifBlank { "Linux Graphics Device" }

        val vendor = when {
            isLlvmPipe -> LinuxGpuVendor.SOFTWARE_LLVMPIPE
            combinedName.contains("AMD", true) || combinedName.contains("Radeon", true) || pciLine.contains("1002:") -> LinuxGpuVendor.AMD
            combinedName.contains("Intel", true) || combinedName.contains("Iris", true) || combinedName.contains("Arc", true) || pciLine.contains("8086:") -> LinuxGpuVendor.INTEL
            combinedName.contains("NVIDIA", true) || combinedName.contains("GeForce", true) || pciLine.contains("10de:") -> LinuxGpuVendor.NVIDIA
            else -> LinuxGpuVendor.UNKNOWN
        }

        val mesaDriver = when (vendor) {
            LinuxGpuVendor.AMD -> "radeonsi"
            LinuxGpuVendor.INTEL -> "iris"
            LinuxGpuVendor.NVIDIA -> "zink"
            LinuxGpuVendor.SOFTWARE_LLVMPIPE -> "llvmpipe"
            LinuxGpuVendor.UNKNOWN -> null
        }

        val supportsVulkan = (icds.isNotEmpty() || vkDevice != null) && vendor != LinuxGpuVendor.SOFTWARE_LLVMPIPE
        val supportsOpenGlMesa = drmNodes.isNotEmpty() && !isLlvmPipe
        if (!supportsVulkan && !supportsOpenGlMesa) {
            warnings += "GPU acelerada/Vulkan não detectada; usando renderizador Mesa llvmpipe."
        }

        return LinuxGpuInfo(
            name = combinedName,
            vendor = vendor,
            drmNodes = drmNodes,
            mesaVersion = mesaVersion,
            mesaDriver = mesaDriver,
            vulkanIcds = icds,
            vulkanDeviceName = vkDevice,
            supportsVulkan = supportsVulkan,
            supportsOpenGlMesa = supportsOpenGlMesa
        )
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
        }, "kodanima-linux-probe").apply { isDaemon = true; start() }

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
