package com.example.engine

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import com.example.model.MangaPreset
import com.example.model.RenderBackend
import org.json.JSONArray
import java.io.File
import java.util.Locale
import kotlin.math.max

enum class AdapterKind(val labelPt: String) {
    AUTO("Automático (Melhor Adaptador)"),
    INTEGRATED("GPU Integrada"),
    DISCRETE_EXTERNAL("GPU Dedicada / Externa"),
    VIRTUALIZED("GPU Virtualizada / Tradução")
}

data class GpuAdapterInfo(
    val id: String,
    val name: String,
    val vendor: String,
    val kind: AdapterKind,
    val driverHint: String = ""
)

data class GlobalRamBudget(
    val totalRamMb: Long,
    val availableRamMb: Long,
    val isLowMemory: Boolean,
    val bitmapPoolMaxBytes: Int,
    val tileCacheMaxBytes: Int,
    val sparsePagePoolMaxBytes: Int,
    val mangaPageLruMaxBytes: Int
)

object RamBudgetManager {
    fun computeGlobalBudget(context: Context? = null): GlobalRamBudget {
        var totalMb = HardwareCapabilitiesEngine.currentProfile.totalRamMb.coerceAtLeast(1024L)
        var availMb = HardwareCapabilitiesEngine.currentProfile.availableRamMb.coerceAtLeast(256L)
        var lowMem = HardwareCapabilitiesEngine.currentProfile.isLowRamDevice

        if (context != null) {
            runCatching {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                if (am != null) {
                    val info = ActivityManager.MemoryInfo()
                    am.getMemoryInfo(info)
                    totalMb = (info.totalMem / (1024L * 1024L)).coerceAtLeast(512L)
                    availMb = (info.availMem / (1024L * 1024L)).coerceAtLeast(128L)
                    lowMem = info.lowMemory || am.isLowRamDevice
                }
            }
        }

        // Dynamic ceiling calibrated by available RAM and JVM maxMemory so low-RAM/TV boxes stay light
        val heapMaxMb = (Runtime.getRuntime().maxMemory() / (1024L * 1024L)).coerceAtLeast(96L)
        val constrainedHeap = lowMem || heapMaxMb <= 192L
        val safeFractionMb = max(16L, minOf(availMb / 6L, heapMaxMb / 3L))
        val scale = when {
            lowMem -> 0.45f
            constrainedHeap -> 0.65f
            else -> 1.0f
        }

        val minBitmapMb = if (constrainedHeap) 6 else 12
        val minTileMb = if (constrainedHeap) 6 else 10
        val minSparseMb = if (constrainedHeap) 8 else 16
        val minMangaMb = if (constrainedHeap) 6 else 12

        val bitmapPoolBytes = ((safeFractionMb * 0.40f * scale).toInt().coerceIn(minBitmapMb, 96)) * 1024 * 1024
        val tileCacheBytes = ((safeFractionMb * 0.35f * scale).toInt().coerceIn(minTileMb, 72)) * 1024 * 1024
        val sparsePageBytes = ((safeFractionMb * 0.45f * scale).toInt().coerceIn(minSparseMb, 128)) * 1024 * 1024
        val mangaPageBytes = ((safeFractionMb * 0.30f * scale).toInt().coerceIn(minMangaMb, 96)) * 1024 * 1024

        return GlobalRamBudget(
            totalRamMb = totalMb,
            availableRamMb = availMb,
            isLowMemory = lowMem,
            bitmapPoolMaxBytes = bitmapPoolBytes,
            tileCacheMaxBytes = tileCacheBytes,
            sparsePagePoolMaxBytes = sparsePageBytes,
            mangaPageLruMaxBytes = mangaPageBytes
        )
    }

    fun applyGlobalRamCeilings(context: Context? = null): GlobalRamBudget {
        val budget = computeGlobalBudget(context)
        KodanimaBitmapPool.configureMaxBytes(budget.bitmapPoolMaxBytes)
        CanvasTileEngine.configureCacheBudget(budget.tileCacheMaxBytes)
        SparsePagePool.configureMaxBytes(budget.sparsePagePoolMaxBytes)
        return budget
    }
}

data class GpuDiagnosticsSnapshot(
    val abiName: String,
    val isX86: Boolean,
    val requestedBackend: RenderBackend,
    val activeBackend: RenderBackend,
    val gpuVendor: String,
    val gpuRenderer: String,
    val gpuFamilyLabel: String,
    val graphicsApi: String,
    val driverVersion: String,
    val lastError: String,
    val x86Adapters: List<GpuAdapterInfo>,
    val selectedX86Adapter: String,
    val hybridComputeSupported: Boolean,
    val hybridComputeNotice: String,
    val cudaSupported: Boolean = false,
    val ramBudgetMb: Int
)

/**
 * Runtime CPU/GPU capability & RenderBackend orchestrator.
 * - Manages GPU_RUST vs GPU_NATIVE switching with automatic fallback to GPU_NATIVE
 *   capturing [lastError].
 * - Detects ARM GPUs (Mali, Adreno, PowerVR, Xclipse, Immortalis) and x86/x86_64
 *   adapters (ANGLE, VirGL, SwiftShader, Intel, AMD, NVIDIA).
 * - Exposes x86 GPU Adapter selection ONLY on x86/x86_64 architectures.
 */
object RenderBackendManager {

    @Volatile
    var requestedBackend: RenderBackend = RenderBackend.GPU_NATIVE
        private set

    @Volatile
    var activeBackend: RenderBackend = RenderBackend.GPU_NATIVE
        private set

    @Volatile
    var lastError: String = ""
        private set

    @Volatile
    var selectedX86Adapter: String = "AUTO"
        private set

    @Volatile
    private var testingRustBackendUnavailable: Boolean? = null

    fun setRustBackendAvailabilityForTesting(available: Boolean?) {
        testingRustBackendUnavailable = available?.let { !it }
    }

    fun isX86Architecture(abi: CpuAbiArchitecture = detectEffectiveAbi()): Boolean {
        return abi == CpuAbiArchitecture.X86 || abi == CpuAbiArchitecture.X86_64
    }

    fun detectEffectiveAbi(): CpuAbiArchitecture {
        val primary = Build.SUPPORTED_ABIS?.firstOrNull()?.lowercase(Locale.ROOT)
        if (!primary.isNullOrBlank()) {
            return when {
                primary.contains("x86_64") -> CpuAbiArchitecture.X86_64
                primary == "x86" -> CpuAbiArchitecture.X86
                primary.contains("arm64") -> CpuAbiArchitecture.ARM64_V8A
                primary.contains("armeabi") -> CpuAbiArchitecture.ARMEABI_V7A
                else -> HardwareCapabilitiesEngine.currentProfile.cpuAbi
            }
        }
        return HardwareCapabilitiesEngine.currentProfile.cpuAbi
    }

    fun selectBackend(
        requested: RenderBackend,
        rustProbe: (() -> Boolean)? = null
    ): RenderBackend {
        requestedBackend = requested
        if (requested == RenderBackend.GPU_NATIVE) {
            activeBackend = RenderBackend.GPU_NATIVE
            return activeBackend
        }
        val probeOk = runCatching {
            val forceFail = testingRustBackendUnavailable
            if (forceFail == true) {
                false
            } else {
                rustProbe?.invoke() ?: NativeRustBridge.isNativeAvailable()
            }
        }.getOrElse { err ->
            lastError = "GPU Rust falhou (${err.localizedMessage ?: err.javaClass.simpleName}); fallback automático para GPU Native."
            false
        }

        return if (probeOk) {
            activeBackend = RenderBackend.GPU_RUST
            lastError = ""
            RenderBackend.GPU_RUST
        } else {
            if (lastError.isBlank()) {
                lastError = "Backend GPU Rust indisponível neste dispositivo/build; fallback automático ativo para GPU Native."
            }
            activeBackend = RenderBackend.GPU_NATIVE
            RenderBackend.GPU_NATIVE
        }
    }

    fun recordBackendFailureAndFallback(reason: String): RenderBackend {
        lastError = reason.ifBlank { "Erro desconhecido no backend GPU Rust; fallback para GPU Native." }
        activeBackend = RenderBackend.GPU_NATIVE
        return activeBackend
    }

    fun updateSelectedX86Adapter(adapterId: String) {
        selectedX86Adapter = adapterId.ifBlank { "AUTO" }
    }

    fun detectArmGpuLabel(renderer: String, vendor: String): String {
        val raw = "$vendor $renderer".lowercase(Locale.ROOT)
        return when {
            raw.contains("immortalis") -> "ARM Immortalis"
            raw.contains("mali-g") || raw.contains("mali valhall") -> "ARM Mali (Valhall/Bifrost)"
            raw.contains("mali") -> "ARM Mali"
            raw.contains("adreno") -> "Qualcomm Adreno"
            raw.contains("powervr") -> "Imagination PowerVR"
            raw.contains("xclipse") -> "Samsung Xclipse (RDNA)"
            else -> vendor.ifBlank { "GPU ARM" }
        }
    }

    /**
     * Detects x86/x86_64 adapters cleanly (ANGLE, VirGL, SwiftShader, Intel, AMD, NVIDIA).
     * Strictly returns an empty list on ARM ABIs so UI hides the selector automatically.
     */
    fun detectX86Adapters(
        abi: CpuAbiArchitecture = detectEffectiveAbi(),
        renderer: String = HardwareCapabilitiesEngine.currentProfile.gpuRenderer,
        vendor: String = HardwareCapabilitiesEngine.currentProfile.gpuVendor
    ): List<GpuAdapterInfo> {
        if (!isX86Architecture(abi)) return emptyList()

        val adapters = mutableListOf(
            GpuAdapterInfo(
                id = "AUTO",
                name = "Seleção Automática",
                vendor = vendor,
                kind = AdapterKind.AUTO,
                driverHint = "Usa o adaptador principal ativo do driver"
            )
        )

        val combined = "$vendor $renderer".lowercase(Locale.ROOT)
        if (combined.contains("angle")) {
            adapters.add(GpuAdapterInfo("ANGLE", "Google ANGLE ($renderer)", "Google", AdapterKind.VIRTUALIZED, "GL sobre Vulkan/D3D"))
        }
        if (combined.contains("virgl") || combined.contains("virtio")) {
            adapters.add(GpuAdapterInfo("VIRGL", "VirGL / VirtIO-GPU", "Mesa/VirGL", AdapterKind.VIRTUALIZED, "Aceleração QEMU/VM"))
        }
        if (combined.contains("swiftshader") || combined.contains("llvmpipe")) {
            adapters.add(GpuAdapterInfo("SWIFTSHADER", "SwiftShader CPU Vulkan/GL", "Google", AdapterKind.VIRTUALIZED, "Rasterização CPU segura"))
        }
        if (combined.contains("intel")) {
            adapters.add(GpuAdapterInfo("INTEL", "Intel Graphics ($renderer)", "Intel", AdapterKind.INTEGRATED, "GPU Integrada x86"))
        }
        if (combined.contains("amd") || combined.contains("radeon")) {
            adapters.add(GpuAdapterInfo("AMD", "AMD Radeon ($renderer)", "AMD", AdapterKind.DISCRETE_EXTERNAL, "GPU Dedicada/APU"))
        }
        if (combined.contains("nvidia") || combined.contains("geforce") || combined.contains("rtx")) {
            adapters.add(GpuAdapterInfo("NVIDIA", "NVIDIA Graphics ($renderer)", "NVIDIA", AdapterKind.DISCRETE_EXTERNAL, "OpenGL/Vulkan apenas (sem CUDA Android)"))
        }

        // Probe Linux DRM vendor sysfs when accessible on Android x86 / ChromeOS containers
        runCatching {
            val drmDir = File("/sys/class/drm")
            if (drmDir.exists() && drmDir.isDirectory) {
                drmDir.listFiles()?.forEach { card ->
                    val vendorFile = File(card, "device/vendor")
                    if (vendorFile.exists() && vendorFile.canRead()) {
                        val hex = vendorFile.readText().trim().lowercase(Locale.ROOT)
                        when (hex) {
                            "0x8086" -> if (adapters.none { it.id == "INTEL" }) {
                                adapters.add(GpuAdapterInfo("INTEL", "Intel GPU (${card.name})", "Intel", AdapterKind.INTEGRATED, "DRM PCI 0x8086"))
                            }
                            "0x1002" -> if (adapters.none { it.id == "AMD" }) {
                                adapters.add(GpuAdapterInfo("AMD", "AMD Radeon (${card.name})", "AMD", AdapterKind.DISCRETE_EXTERNAL, "DRM PCI 0x1002"))
                            }
                            "0x10de" -> if (adapters.none { it.id == "NVIDIA" }) {
                                adapters.add(GpuAdapterInfo("NVIDIA", "NVIDIA GPU (${card.name})", "NVIDIA", AdapterKind.DISCRETE_EXTERNAL, "DRM PCI 0x10DE (sem CUDA Android)"))
                            }
                        }
                    }
                }
            }
        }

        if (adapters.size == 1) {
            adapters.add(
                GpuAdapterInfo(
                    id = "PRIMARY_GL",
                    name = renderer.ifBlank { "Adaptador OpenGL ES x86" },
                    vendor = vendor.ifBlank { "x86" },
                    kind = AdapterKind.INTEGRATED,
                    driverHint = "Driver ativo OpenGL ES"
                )
            )
        }
        return adapters
    }

    /**
     * Checks hybrid compute support honestly: Android does NOT provide native CUDA runtime,
     * so CUDA is always false. Hybrid compute requires real hardware GLES >= 3.1 / Vulkan
     * and non-SwiftShader driver.
     */
    fun evaluateHybridCompute(profile: HardwareRenderProfile): Pair<Boolean, String> {
        val rendererLower = profile.gpuRenderer.lowercase(Locale.ROOT)
        if (rendererLower.contains("swiftshader")) {
            return false to "CUDA nativo indisponível no Android; SwiftShader em modo software (fallback CPU ativo)."
        }
        val supportsCompute = profile.supportsVulkan || profile.glesMajorVersion >= 3
        return if (supportsCompute) {
            true to "Compute híbrido via ${if (profile.supportsVulkan) "Vulkan/GLES" else "GLES ${profile.glesMajorVersion}.x"} ativo (sem CUDA nativo no Android)."
        } else {
            false to "Driver sem suporte a Compute; usando fallback seguro GPU Native/CPU."
        }
    }

    fun buildDiagnosticsSnapshot(
        context: Context? = null,
        abiOverride: CpuAbiArchitecture? = null
    ): GpuDiagnosticsSnapshot {
        val profile = HardwareCapabilitiesEngine.currentProfile
        val abi = abiOverride ?: detectEffectiveAbi()
        val isX86 = isX86Architecture(abi)
        val x86List = if (isX86) detectX86Adapters(abi, profile.gpuRenderer, profile.gpuVendor) else emptyList()
        val (hybridOk, hybridNotice) = evaluateHybridCompute(profile)
        val ramBudget = RamBudgetManager.computeGlobalBudget(context)

        val apiStr = buildString {
            append("OpenGL ES ${profile.glesMajorVersion}.x")
            if (profile.supportsVulkan) append(" / ${profile.vulkanVersionString}")
        }

        return GpuDiagnosticsSnapshot(
            abiName = abi.name,
            isX86 = isX86,
            requestedBackend = requestedBackend,
            activeBackend = activeBackend,
            gpuVendor = profile.gpuVendor,
            gpuRenderer = profile.gpuRenderer,
            gpuFamilyLabel = if (isX86) "x86 / ${profile.gpuFamily.displayName}" else detectArmGpuLabel(profile.gpuRenderer, profile.gpuVendor),
            graphicsApi = apiStr,
            driverVersion = profile.gpuVersion,
            lastError = lastError,
            x86Adapters = x86List,
            selectedX86Adapter = selectedX86Adapter,
            hybridComputeSupported = hybridOk,
            hybridComputeNotice = hybridNotice,
            cudaSupported = false,
            ramBudgetMb = ramBudget.bitmapPoolMaxBytes / (1024 * 1024)
        )
    }

    fun loadSavedMangaPresets(context: Context): List<MangaPreset> {
        val custom = PreferencesStorageManager.loadCustomMangaPresets(context)
        return MangaPreset.BUILT_IN_PRESETS + custom
    }
}

/**
 * Helper for JSON serialization of custom Manga presets stored in preferences.
 */
object MangaPresetStorageHelper {
    fun encodePresetsJson(presets: List<MangaPreset>): String {
        val arr = JSONArray()
        presets.filter { !it.isBuiltIn }.forEach { arr.put(it.toJson()) }
        return arr.toString()
    }

    fun decodePresetsJson(raw: String?): List<MangaPreset> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { MangaPreset.fromJson(it) }
            }
        }.getOrDefault(emptyList())
    }
}
