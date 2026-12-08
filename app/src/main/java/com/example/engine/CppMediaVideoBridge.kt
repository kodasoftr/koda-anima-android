package com.example.engine

/**
 * Lazy thin JNI bridge to the isolated C++20 NDK video module (`libkodanima_cpp_video.so`).
 * NEVER loads `.so` during app startup or when opening ExportDialog/Settings;
 * loads ONLY when explicitly woken via [wake] / [openSession].
 */
object CppMediaVideoBridge {

    @Volatile
    private var loadAttempted: Boolean = false

    @Volatile
    private var nativeAvailable: Boolean = false

    @Synchronized
    fun isLibraryAvailable(): Boolean {
        if (!loadAttempted) {
            loadAttempted = true
            nativeAvailable = try {
                System.loadLibrary("kodanima_cpp_video")
                true
            } catch (_: UnsatisfiedLinkError) {
                false
            } catch (_: Throwable) {
                false
            }
        }
        return nativeAvailable
    }

    /**
     * Allows unit tests or custom instrumentation to query whether native C++ library loaded without triggering load.
     */
    fun isLoadedWithoutTriggering(): Boolean = loadAttempted && nativeAvailable

    @JvmStatic
    external fun nativeInit(): Int

    @JvmStatic
    external fun nativeWake(): Int

    @JvmStatic
    external fun nativeEnterSleep(): Int

    @JvmStatic
    external fun nativeRelease(): Int

    @JvmStatic
    external fun nativeStatus(): Int

    @JvmStatic
    external fun nativeOpenSession(
        outputPath: String,
        width: Int,
        height: Int,
        fps: Int,
        bitrateKbps: Int,
        containerId: Int,
        audioSampleRateHz: Int,
        audioChannels: Int,
        audioEnabled: Boolean
    ): Long

    @JvmStatic
    external fun nativePushRgbaFrame(
        handle: Long,
        rgbaBytes: ByteArray,
        width: Int,
        height: Int,
        ptsUs: Long
    ): Int

    @JvmStatic
    external fun nativePushAudioPcm(
        handle: Long,
        pcmSamples: ShortArray,
        ptsUs: Long
    ): Int

    @JvmStatic
    external fun nativeRequestCancel(handle: Long)

    @JvmStatic
    external fun nativeFinishAndMux(handle: Long): Int

    @JvmStatic
    external fun nativeDestroySession(handle: Long)

    fun init(): Int = if (isLibraryAvailable()) runCatching { nativeInit() }.getOrDefault(1) else 0
    fun wake(): Int = if (isLibraryAvailable()) runCatching { nativeWake() }.getOrDefault(2) else 0
    fun enterSleep(): Int = if (loadAttempted && nativeAvailable) runCatching { nativeEnterSleep() }.getOrDefault(1) else 1
    fun release(): Int = if (loadAttempted && nativeAvailable) runCatching { nativeRelease() }.getOrDefault(0) else 0
    fun status(): Int = if (loadAttempted && nativeAvailable) runCatching { nativeStatus() }.getOrDefault(0) else 0
}
