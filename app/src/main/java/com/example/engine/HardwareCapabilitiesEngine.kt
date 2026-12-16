package com.example.engine

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLES30
import android.os.Build
import android.os.PowerManager
import android.view.Display
import android.view.WindowManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Multi-core bounded dispatchers tuned to mobile big.LITTLE CPU topology
 * to maximize throughput while preventing UI starvation and battery overheating.
 */
object KodanimaDispatchers {
    private val cpuCores: Int = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)

    @OptIn(ExperimentalCoroutinesApi::class)
    val backgroundRender: CoroutineDispatcher =
        Dispatchers.Default.limitedParallelism(max(2, min(4, cpuCores / 2)))

    val networkIo: CoroutineDispatcher = Dispatchers.IO
}

enum class CpuAbiArchitecture(val labelPt: String, val is64Bit: Boolean) {
    ARM64_V8A("ARM64-v8a (64-bit • 31 regs + ASIMD NEON)", true),
    ARMEABI_V7A("ARMv7-a (32-bit • Thumb-2 + NEON)", false),
    X86_64("x86_64 (64-bit SIMD)", true),
    X86("x86 (32-bit)", false),
    UNKNOWN("ARM Genérico", false)
}

enum class GpuVendorFamily(val displayName: String, val isTileBasedDeferred: Boolean) {
    MALI_VALHALL("ARM Mali Valhall (TBDR • AFBC)", true),
    MALI_BIFROST_MIDGARD("ARM Mali Bifrost/Midgard (TBDR)", true),
    IMMORTALIS("ARM Immortalis (TBDR + Ray)", true),
    ADRENO("Qualcomm Adreno (FlexRender)", true),
    POWERVR("Imagination PowerVR (TBDR)", true),
    XCLIPSE("Samsung Xclipse (RDNA)", false),
    SOFTWARE_OR_EMU("Renderizador Padrão / Emulador", false)
}

enum class GpuTier(
    val labelPt: String,
    val maxFboDim: Int,
    val max3DTriangleBudget: Int,
    val max3DPaintTexturePx: Int
) {
    LOW_ENTRY("Entrada (Compatibilidade Máxima)", 1024, 15_000, 1024),
    MID("Intermediário (Balanceado)", 2048, 45_000, 1024),
    HIGH_FLAGSHIP("Flagship (Alta Fidelidade)", 4096, 120_000, 2048)
}

data class HardwareRenderProfile(
    val cpuAbi: CpuAbiArchitecture = CpuAbiArchitecture.ARM64_V8A,
    val cpuCoreCount: Int = 4,
    val totalRamMb: Long = 4096L,
    val isLowRamDevice: Boolean = false,
    val gpuRenderer: String = "Hardware GPU (Skia)",
    val gpuVendor: String = "Android",
    val gpuVersion: String = "OpenGL ES 3.x",
    val gpuFamily: GpuVendorFamily = GpuVendorFamily.ADRENO,
    val supportsVulkan: Boolean = false,
    val vulkanVersionString: String = "N/A",
    val bitmapPoolMaxBytes: Int = 32 * 1024 * 1024,
    val maxCacheDimensionPx: Int = 1920,
    val particleDensityMultiplier: Float = 1.0f,
    val maxUndoHistory: Int = 30,
    val preferTightSaveLayerBounds: Boolean = true,
    val avoidShadowLayerOnActiveCanvas: Boolean = true,
    val supportsRenderNode: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
    val supportsNativeOpenGLES3D: Boolean = false,
    val availableRamMb: Long = 2048L,
    val displayMaxHz: Int = 60,
    val glesMajorVersion: Int = 3,
    val maxGlTextureSize: Int = 4096,
    val maxColorAttachments: Int = 4,
    val supportsFloatFbo: Boolean = false,
    val supportsFrontBufferExt: Boolean = false,
    val gpuTier: GpuTier = GpuTier.MID,
    val msaaSamples: Int = 0,
    val max3DPaintTexturePx: Int = 1024,
    val cpuModel: String = Build.MODEL ?: Build.HARDWARE ?: "ARM CPU",
    val glExtensionsSummary: String = "GLES3"
)

data class LivePerformanceSnapshot(
    val cpuModel: String,
    val cpuAbiLabel: String,
    val cpuCores: Int,
    val gpuRenderer: String,
    val gpuVendor: String,
    val graphicsApi: String,
    val extensionsSummary: String,
    val usedRamMb: Long,
    val totalRamMb: Long,
    val availRamMb: Long,
    val apiLevel: Int,
    val androidRelease: String,
    val displayHz: Int,
    val thermalState: String
)

private data class GlProbeSnapshot(
    val renderer: String,
    val vendor: String,
    val version: String,
    val glesMajor: Int,
    val maxTexSize: Int,
    val maxColorAttachments: Int,
    val supportsFloatFbo: Boolean,
    val supportsFrontBufferExt: Boolean,
    val extensionsSummary: String
)

/**
 * Hardware Capabilities & Architecture Optimizer for Kodanima Studio 2D/3D.
 *
 * Inspects real ARM/x86 CPU architecture, RAM headroom, display refresh rate, thermal status,
 * Vulkan support, GLES extensions (`GL_MAX_TEXTURE_SIZE`, `EXT_color_buffer_float`,
 * `EGL_ANDROID_front_buffer_render`), and GPU family to configure safe adaptive budgets.
 */
object HardwareCapabilitiesEngine {

    @Volatile
    var currentProfile: HardwareRenderProfile = buildFallbackProfile()
        private set

    @Volatile
    var currentThermalState: String = "COOL"
        private set

    @Volatile
    private var initialized = false

    private val thermalListenerRegistered = AtomicBoolean(false)

    fun initialize(context: Context) {
        if (!initialized) {
            synchronized(this) {
                if (!initialized) {
                    val appCtx = context.applicationContext
                    currentProfile = probeDeviceHardware(appCtx)
                    KodanimaBitmapPool.configureMaxBytes(currentProfile.bitmapPoolMaxBytes)
                    initialized = true
                    runCatching {
                        NativeRustBridge.setDisplayAndRamMetrics(
                            displayMaxHz = currentProfile.displayMaxHz,
                            frontBufferSupported = currentProfile.supportsFrontBufferExt
                        )
                    }
                }
            }
        }
        registerThermalListener(context.applicationContext)
    }

    fun classifyGpuTier(
        supportsVulkan: Boolean,
        glesMajor: Int,
        gpuRenderer: String,
        maxTextureSize: Int,
        totalRamMb: Long,
        isLowRamDevice: Boolean
    ): GpuTier {
        val lower = gpuRenderer.lowercase(Locale.ROOT)
        val isLegacyTbdr = lower.contains("powervr") ||
            lower.contains("mali-400") ||
            lower.contains("mali-t") ||
            lower.contains("adreno (tm) 3") ||
            lower.contains("adreno 3") ||
            lower.contains("adreno (tm) 4") ||
            lower.contains("adreno 4") ||
            lower.contains("swiftshader")
        return when {
            isLowRamDevice || isLegacyTbdr || glesMajor < 3 || maxTextureSize < 2048 || totalRamMb < 2200L ->
                GpuTier.LOW_ENTRY
            supportsVulkan && maxTextureSize >= 4096 && totalRamMb >= 5000L &&
                !lower.contains("mali-g5") ->
                GpuTier.HIGH_FLAGSHIP
            else -> GpuTier.MID
        }
    }

    fun queryAvailableRamMb(context: Context?): Long {
        if (context != null) {
            try {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                if (am != null) {
                    val info = ActivityManager.MemoryInfo()
                    am.getMemoryInfo(info)
                    return (info.availMem / (1024L * 1024L)).coerceAtLeast(64L)
                }
            } catch (_: Throwable) {}
        }
        val rt = Runtime.getRuntime()
        val maxHeap = rt.maxMemory()
        val usedHeap = rt.totalMemory() - rt.freeMemory()
        return ((maxHeap - usedHeap).coerceAtLeast(64L * 1024L * 1024L)) / (1024L * 1024L)
    }

    fun isLowMemoryPressure(context: Context? = null, minRequiredMb: Long = 180L): Boolean {
        if (context != null) {
            try {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                if (am != null) {
                    val info = ActivityManager.MemoryInfo()
                    am.getMemoryInfo(info)
                    val availMb = info.availMem / (1024L * 1024L)
                    if (info.lowMemory || availMb < minRequiredMb) return true
                }
            } catch (_: Throwable) {}
        }
        val rt = Runtime.getRuntime()
        val freeHeadroomMb = (rt.maxMemory() - (rt.totalMemory() - rt.freeMemory())) / (1024L * 1024L)
        return freeHeadroomMb < 64L
    }

    fun registerThermalListener(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        if (!thermalListenerRegistered.compareAndSet(false, true)) return
        try {
            val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                ?: return
            val mapStatus: (Int) -> String = { status ->
                when (status) {
                    PowerManager.THERMAL_STATUS_NONE,
                    PowerManager.THERMAL_STATUS_LIGHT -> "COOL"
                    PowerManager.THERMAL_STATUS_MODERATE -> "WARM"
                    PowerManager.THERMAL_STATUS_SEVERE -> "THROTTLED"
                    PowerManager.THERMAL_STATUS_CRITICAL,
                    PowerManager.THERMAL_STATUS_EMERGENCY,
                    PowerManager.THERMAL_STATUS_SHUTDOWN -> "CRITICAL"
                    else -> "COOL"
                }
            }
            val initialCode = mapStatus(pm.currentThermalStatus)
            currentThermalState = initialCode
            NativeRustBridge.setThermalState(initialCode)

            pm.addThermalStatusListener { status ->
                val code = mapStatus(status)
                if (code != currentThermalState) {
                    currentThermalState = code
                    NativeRustBridge.setThermalState(code)
                }
            }
        } catch (_: Throwable) {
            thermalListenerRegistered.set(false)
        }
    }

    @Suppress("DEPRECATION")
    fun probeDisplayMaxHz(context: Context): Int {
        return try {
            val display: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching { context.display }.getOrNull()
                    ?: (context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)
                        ?.getDisplay(Display.DEFAULT_DISPLAY)
            } else {
                (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay
            }
            val modes = display?.supportedModes
            val maxModeHz = modes?.maxOfOrNull { it.refreshRate } ?: display?.refreshRate ?: 60f
            maxModeHz.roundToInt().coerceIn(24, 240)
        } catch (_: Throwable) {
            60
        }
    }

    private fun buildFallbackProfile(): HardwareRenderProfile {
        val abi = detectCpuAbi()
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        val tier = if (abi.is64Bit) GpuTier.MID else GpuTier.LOW_ENTRY
        return HardwareRenderProfile(
            cpuAbi = abi,
            cpuCoreCount = cores,
            bitmapPoolMaxBytes = if (abi.is64Bit) 40 * 1024 * 1024 else 20 * 1024 * 1024,
            maxCacheDimensionPx = if (abi.is64Bit) 1920 else 1280,
            particleDensityMultiplier = if (abi.is64Bit) 0.9f else 0.7f,
            maxUndoHistory = if (abi.is64Bit) 30 else 16,
            gpuTier = tier,
            max3DPaintTexturePx = tier.max3DPaintTexturePx,
            cpuModel = detectCpuModel(),
            glExtensionsSummary = "GLES3"
        )
    }

    fun detectCpuModel(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val soc = runCatching { Build.SOC_MODEL }.getOrNull().orEmpty().trim()
            if (soc.isNotEmpty() && !soc.equals("unknown", ignoreCase = true)) {
                val mfg = runCatching { Build.SOC_MANUFACTURER }.getOrNull().orEmpty().trim()
                return if (mfg.isNotEmpty() && !mfg.equals("unknown", ignoreCase = true) && !soc.contains(mfg, ignoreCase = true)) {
                    "$mfg $soc"
                } else soc
            }
        }
        val procHw = runCatching {
            java.io.File("/proc/cpuinfo").takeIf { it.canRead() }?.useLines { lines ->
                lines.firstOrNull {
                    it.startsWith("Hardware", ignoreCase = true) ||
                        it.startsWith("model name", ignoreCase = true)
                }?.substringAfter(':')?.trim()
            }
        }.getOrNull().orEmpty()
        if (procHw.isNotEmpty() && !procHw.equals("unknown", ignoreCase = true)) {
            return procHw
        }
        val hw = Build.HARDWARE?.takeIf { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
        val board = Build.BOARD?.takeIf { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
        return listOfNotNull(hw, board, Build.MODEL).distinct().joinToString(" • ").ifBlank { "Android CPU" }
    }

    fun captureLivePerformanceSnapshot(context: Context?): LivePerformanceSnapshot {
        if (context != null && !initialized) {
            runCatching { initialize(context) }
        }
        val p = currentProfile
        var totalRamMb = p.totalRamMb.coerceAtLeast(512L)
        var availRamMb = p.availableRamMb.coerceIn(64L, totalRamMb)
        if (context != null) {
            runCatching {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                if (am != null) {
                    val info = ActivityManager.MemoryInfo()
                    am.getMemoryInfo(info)
                    totalRamMb = (info.totalMem / (1024L * 1024L)).coerceAtLeast(512L)
                    availRamMb = (info.availMem / (1024L * 1024L)).coerceIn(32L, totalRamMb)
                }
            }
        } else {
            val rt = Runtime.getRuntime()
            val maxMb = (rt.maxMemory() / (1024L * 1024L)).coerceAtLeast(256L)
            val usedHeapMb = ((rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)).coerceAtLeast(16L)
            totalRamMb = maxOf(totalRamMb, maxMb)
            availRamMb = (totalRamMb - usedHeapMb).coerceAtLeast(32L)
        }
        val usedRamMb = (totalRamMb - availRamMb).coerceAtLeast(0L)
        val graphicsApi = buildString {
            append("OpenGL ES ${p.glesMajorVersion}.0")
            if (p.supportsVulkan) append(" / ${p.vulkanVersionString}")
        }
        val hz = if (context != null) probeDisplayMaxHz(context) else p.displayMaxHz
        return LivePerformanceSnapshot(
            cpuModel = p.cpuModel,
            cpuAbiLabel = p.cpuAbi.labelPt,
            cpuCores = p.cpuCoreCount,
            gpuRenderer = p.gpuRenderer,
            gpuVendor = p.gpuVendor,
            graphicsApi = graphicsApi,
            extensionsSummary = p.glExtensionsSummary,
            usedRamMb = usedRamMb,
            totalRamMb = totalRamMb,
            availRamMb = availRamMb,
            apiLevel = Build.VERSION.SDK_INT,
            androidRelease = Build.VERSION.RELEASE ?: "14",
            displayHz = hz,
            thermalState = currentThermalState
        )
    }

    private fun detectCpuAbi(): CpuAbiArchitecture {
        @Suppress("UNCHECKED_CAST")
        val abis = Build.SUPPORTED_ABIS as? Array<String>
        val primaryAbi = abis?.firstOrNull()?.lowercase(Locale.ROOT) ?: ""
        @Suppress("UNCHECKED_CAST")
        val abis64 = Build.SUPPORTED_64_BIT_ABIS as? Array<String>
        return when {
            primaryAbi.contains("arm64") -> CpuAbiArchitecture.ARM64_V8A
            primaryAbi.contains("armeabi-v7a") || primaryAbi.contains("armeabi") -> CpuAbiArchitecture.ARMEABI_V7A
            primaryAbi.contains("x86_64") -> CpuAbiArchitecture.X86_64
            primaryAbi.contains("x86") -> CpuAbiArchitecture.X86
            else -> if (!abis64.isNullOrEmpty()) CpuAbiArchitecture.ARM64_V8A else CpuAbiArchitecture.ARMEABI_V7A
        }
    }

    private fun probeDeviceHardware(context: Context): HardwareRenderProfile {
        val abi = detectCpuAbi()
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)

        var totalRamMb = 4096L
        var availRamMb = 2048L
        var isLowRam = false
        try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am != null) {
                val memInfo = ActivityManager.MemoryInfo()
                am.getMemoryInfo(memInfo)
                totalRamMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(512L)
                availRamMb = (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(128L)
                isLowRam = am.isLowRamDevice || totalRamMb <= 2200L
            }
        } catch (_: Throwable) {}

        var supportsVulkan = false
        var vulkanVerStr = "OpenGL ES"
        try {
            val pm = context.packageManager
            val hasVulkanFeature = pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION) ||
                pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)
            if (hasVulkanFeature) {
                supportsVulkan = true
                val sysFeatures = pm.systemAvailableFeatures
                val vkFeature = sysFeatures.firstOrNull {
                    it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION
                }
                if (vkFeature != null && vkFeature.version != 0) {
                    val major = (vkFeature.version ushr 22) and 0x3FF
                    val minor = (vkFeature.version ushr 12) and 0x3FF
                    vulkanVerStr = "Vulkan $major.$minor"
                } else {
                    vulkanVerStr = "Vulkan 1.x"
                }
            }
        } catch (_: Throwable) {}

        val glInfo = probeOpenGlRendererSafely()
        val renderer = glInfo.renderer
        val vendor = glInfo.vendor
        val version = glInfo.version
        val gpuFamily = classifyGpuFamily(renderer, vendor)
        val displayMaxHz = probeDisplayMaxHz(context)
        val tier = classifyGpuTier(
            supportsVulkan = supportsVulkan,
            glesMajor = glInfo.glesMajor,
            gpuRenderer = renderer,
            maxTextureSize = glInfo.maxTexSize,
            totalRamMb = totalRamMb,
            isLowRamDevice = isLowRam
        )

        val poolMb = when {
            isLowRam || !abi.is64Bit -> 18
            totalRamMb >= 7500L -> 64
            totalRamMb >= 5000L -> 48
            else -> 32
        }

        val particleMult = when {
            isLowRam -> 0.55f
            gpuFamily == GpuVendorFamily.MALI_VALHALL -> if (abi.is64Bit) 0.85f else 0.70f
            gpuFamily == GpuVendorFamily.MALI_BIFROST_MIDGARD -> 0.65f
            gpuFamily == GpuVendorFamily.POWERVR -> 0.65f
            gpuFamily == GpuVendorFamily.ADRENO -> if (abi.is64Bit) 0.95f else 0.75f
            gpuFamily == GpuVendorFamily.IMMORTALIS || gpuFamily == GpuVendorFamily.XCLIPSE -> 1.0f
            !abi.is64Bit -> 0.70f
            else -> 0.90f
        }

        val maxCacheDim = when {
            isLowRam -> 1024
            !abi.is64Bit -> 1440
            totalRamMb >= 5500L -> min(2560, glInfo.maxTexSize)
            totalRamMb >= 3800L -> min(2048, glInfo.maxTexSize)
            else -> min(1920, glInfo.maxTexSize)
        }

        val maxUndo = when {
            isLowRam -> 12
            !abi.is64Bit -> 18
            else -> 30
        }

        val msaaSamples = if (tier == GpuTier.HIGH_FLAGSHIP && !gpuFamily.isTileBasedDeferred) 4 else 0

        return HardwareRenderProfile(
            cpuAbi = abi,
            cpuCoreCount = cores,
            totalRamMb = totalRamMb,
            isLowRamDevice = isLowRam,
            gpuRenderer = renderer,
            gpuVendor = vendor,
            gpuVersion = version,
            gpuFamily = gpuFamily,
            supportsVulkan = supportsVulkan,
            vulkanVersionString = vulkanVerStr,
            bitmapPoolMaxBytes = poolMb * 1024 * 1024,
            maxCacheDimensionPx = maxCacheDim,
            particleDensityMultiplier = particleMult,
            maxUndoHistory = maxUndo,
            preferTightSaveLayerBounds = true,
            avoidShadowLayerOnActiveCanvas = gpuFamily.isTileBasedDeferred || isLowRam,
            supportsRenderNode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
            supportsNativeOpenGLES3D = NativeGL3DEngine.isHardwareAvailable(),
            availableRamMb = availRamMb,
            displayMaxHz = displayMaxHz,
            glesMajorVersion = glInfo.glesMajor,
            maxGlTextureSize = glInfo.maxTexSize,
            maxColorAttachments = glInfo.maxColorAttachments,
            supportsFloatFbo = glInfo.supportsFloatFbo,
            supportsFrontBufferExt = glInfo.supportsFrontBufferExt,
            gpuTier = tier,
            msaaSamples = msaaSamples,
            max3DPaintTexturePx = min(tier.max3DPaintTexturePx, glInfo.maxTexSize),
            cpuModel = detectCpuModel(),
            glExtensionsSummary = glInfo.extensionsSummary
        )
    }

    fun classifyGpuFamily(rendererRaw: String, vendorRaw: String): GpuVendorFamily {
        val r = rendererRaw.lowercase(Locale.ROOT)
        val v = vendorRaw.lowercase(Locale.ROOT)
        return when {
            r.contains("immortalis") -> GpuVendorFamily.IMMORTALIS
            r.contains("mali-g57") || r.contains("mali-g68") || r.contains("mali-g77") ||
                r.contains("mali-g78") || r.contains("mali-g310") || r.contains("mali-g510") ||
                r.contains("mali-g610") || r.contains("mali-g710") || r.contains("mali-g715") ||
                r.contains("mali-g720") || r.contains("valhall") -> GpuVendorFamily.MALI_VALHALL
            r.contains("mali") -> GpuVendorFamily.MALI_BIFROST_MIDGARD
            r.contains("adreno") || v.contains("qualcomm") -> GpuVendorFamily.ADRENO
            r.contains("powervr") || v.contains("imagination") -> GpuVendorFamily.POWERVR
            r.contains("xclipse") || (v.contains("samsung") && r.contains("rdna")) -> GpuVendorFamily.XCLIPSE
            r.contains("swiftshader") || r.contains("llvmpipe") || r.contains("android emulator") ->
                GpuVendorFamily.SOFTWARE_OR_EMU
            else -> GpuVendorFamily.ADRENO
        }
    }

    /**
     * Safely probes GL_RENDERER/GL_VENDOR/GL_VERSION, GL_MAX_TEXTURE_SIZE, GL_MAX_COLOR_ATTACHMENTS,
     * and extensions with a 1x1 offscreen EGL pbuffer and tears down every EGL handle in `finally`.
     */
    private fun probeOpenGlRendererSafely(): GlProbeSnapshot {
        val fallback = GlProbeSnapshot(
            renderer = "Skia Hardware GPU",
            vendor = "Android",
            version = "OpenGL ES 3.x",
            glesMajor = 3,
            maxTexSize = 4096,
            maxColorAttachments = 4,
            supportsFloatFbo = false,
            supportsFrontBufferExt = false,
            extensionsSummary = "GLES3"
        )
        var display: EGLDisplay? = null
        var context: EGLContext? = null
        var surface: EGLSurface? = null
        try {
            val noDisplay = EGL14.EGL_NO_DISPLAY
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == null || display == noDisplay) return fallback
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) return fallback

            val configAttribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfig = IntArray(1)
            if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfig, 0) ||
                numConfig[0] <= 0 || configs[0] == null
            ) return fallback

            val pbufferAttribs = intArrayOf(
                EGL14.EGL_WIDTH, 1,
                EGL14.EGL_HEIGHT, 1,
                EGL14.EGL_NONE
            )
            val noSurface = EGL14.EGL_NO_SURFACE
            surface = EGL14.eglCreatePbufferSurface(display, configs[0], pbufferAttribs, 0)
            if (surface == null || surface == noSurface) return fallback

            val noContext = EGL14.EGL_NO_CONTEXT
            var glesMajor = 3
            val ctxAttribs = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 3,
                EGL14.EGL_NONE
            )
            context = EGL14.eglCreateContext(display, configs[0], noContext, ctxAttribs, 0)
            if (context == null || context == noContext) {
                glesMajor = 2
                val ctxAttribs2 = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
                context = EGL14.eglCreateContext(display, configs[0], noContext, ctxAttribs2, 0)
            }
            if (context == null || context == noContext) return fallback
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) return fallback

            val glRenderer = GLES20.glGetString(GLES20.GL_RENDERER)?.takeIf { it.isNotBlank() } ?: "Skia Hardware GPU"
            val glVendor = GLES20.glGetString(GLES20.GL_VENDOR)?.takeIf { it.isNotBlank() } ?: "Android"
            val glVersion = GLES20.glGetString(GLES20.GL_VERSION)?.takeIf { it.isNotBlank() } ?: "OpenGL ES 3.x"

            val maxTexArr = IntArray(1)
            GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxTexArr, 0)
            val maxTexSize = maxTexArr[0].coerceIn(1024, 16384)

            var maxColorAtt = 1
            if (glesMajor >= 3) {
                val attArr = IntArray(1)
                GLES30.glGetIntegerv(GLES30.GL_MAX_COLOR_ATTACHMENTS, attArr, 0)
                maxColorAtt = attArr[0].coerceAtLeast(1)
            }

            val glExts = GLES20.glGetString(GLES20.GL_EXTENSIONS).orEmpty()
            val eglExts = EGL14.eglQueryString(display, EGL14.EGL_EXTENSIONS).orEmpty()
            val supportsFloatFbo = glesMajor >= 3 || glExts.contains("EXT_color_buffer_float", ignoreCase = true)
            val supportsFrontBuf = eglExts.contains("EGL_ANDROID_front_buffer_render", ignoreCase = true) ||
                eglExts.contains("EGL_KHR_mutable_render_buffer", ignoreCase = true)

            val extTokens = buildList {
                add("MaxTex ${maxTexSize}px")
                if (supportsFloatFbo) add("FloatFBO")
                if (supportsFrontBuf) add("FrontBuffer")
                if (glExts.contains("GL_OES_texture_npot", ignoreCase = true) || glesMajor >= 3) add("NPOT")
                if (glExts.contains("GL_EXT_multisampled_render_to_texture", ignoreCase = true)) add("MSAA_RTT")
                if (glExts.contains("GL_ARM_shader_framebuffer_fetch", ignoreCase = true) ||
                    glExts.contains("GL_EXT_shader_framebuffer_fetch", ignoreCase = true)) add("FB_Fetch")
                if (glExts.contains("GL_KHR_debug", ignoreCase = true)) add("KHR_debug")
            }

            return GlProbeSnapshot(
                renderer = glRenderer,
                vendor = glVendor,
                version = glVersion,
                glesMajor = glesMajor,
                maxTexSize = maxTexSize,
                maxColorAttachments = maxColorAtt,
                supportsFloatFbo = supportsFloatFbo,
                supportsFrontBufferExt = supportsFrontBuf,
                extensionsSummary = extTokens.joinToString(" • ").ifBlank { "GLES$glesMajor" }
            )
        } catch (_: Throwable) {
            return fallback
        } finally {
            try {
                if (display != null && display != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    if (surface != null && surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
                    if (context != null && context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
                    EGL14.eglTerminate(display)
                }
            } catch (_: Throwable) {}
        }
    }
}
