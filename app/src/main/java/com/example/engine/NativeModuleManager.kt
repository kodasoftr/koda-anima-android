package com.example.engine

import android.content.ComponentCallbacks2
import com.example.model.ExportContainer
import com.example.model.NativeModuleState
import com.example.model.VideoBackend
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Collections

/**
 * Single Source of Truth for on-demand lifecycle activation and guaranteed teardown
 * of heavyweight native export engines (Rust export & C++20 media video).
 *
 * Guarantees:
 * 1. Opening ExportDialog or Settings leaves both engines UNLOADED or IDLE_SLEEP.
 * 2. Only explicit "Renderizar" invokes [wakeForExport].
 * 3. GIF exports and clean ANDROID_MEDIACODEC exports NEVER wake CPP_MEDIA_VIDEO.
 * 4. Every export path finishes via [beginDrain] -> [shutdownToSleep] inside `finally`.
 */
object NativeModuleManager {

    interface LifecycleDelegate {
        fun rustInit(): Int
        fun rustWake(): Int
        fun rustBeginDrain(): Int
        fun rustEnterSleep(): Int
        fun rustRelease(): Int
        fun cppInit(): Int
        fun cppWake(): Int
        fun cppEnterSleep(): Int
        fun cppRelease(): Int
    }

    object DefaultDelegate : LifecycleDelegate {
        override fun rustInit(): Int = NativeRustBridge.exportInit()
        override fun rustWake(): Int = NativeRustBridge.exportWake()
        override fun rustBeginDrain(): Int = NativeRustBridge.exportBeginDrain()
        override fun rustEnterSleep(): Int = NativeRustBridge.exportEnterSleep()
        override fun rustRelease(): Int = NativeRustBridge.exportRelease()
        override fun cppInit(): Int = CppMediaVideoBridge.init()
        override fun cppWake(): Int = CppMediaVideoBridge.wake()
        override fun cppEnterSleep(): Int = CppMediaVideoBridge.enterSleep()
        override fun cppRelease(): Int = CppMediaVideoBridge.release()
    }

    @Volatile
    private var delegate: LifecycleDelegate = DefaultDelegate

    private val _rustExportState = MutableStateFlow(NativeModuleState.UNLOADED)
    val rustExportState: StateFlow<NativeModuleState> = _rustExportState.asStateFlow()

    private val _cppVideoState = MutableStateFlow(NativeModuleState.UNLOADED)
    val cppVideoState: StateFlow<NativeModuleState> = _cppVideoState.asStateFlow()

    private val _activeBackend = MutableStateFlow<VideoBackend?>(null)
    val activeBackend: StateFlow<VideoBackend?> = _activeBackend.asStateFlow()

    private val transitionLog: MutableList<String> = Collections.synchronizedList(mutableListOf())

    fun setDelegateForTesting(customDelegate: LifecycleDelegate?) {
        delegate = customDelegate ?: DefaultDelegate
        resetTrackingForTesting()
    }

    fun resetTrackingForTesting() {
        _rustExportState.value = NativeModuleState.UNLOADED
        _cppVideoState.value = NativeModuleState.UNLOADED
        _activeBackend.value = null
        transitionLog.clear()
    }

    fun getTransitionHistory(): List<String> = synchronized(transitionLog) { transitionLog.toList() }

    private fun record(entry: String) {
        synchronized(transitionLog) {
            if (transitionLog.size > 128) transitionLog.removeAt(0)
            transitionLog.add(entry)
        }
    }

    /**
     * Called when ExportDialog or Settings opens.
     * MUST NOT wake Rust export threads/arenas or load/wake C++20 video module.
     */
    @Synchronized
    fun prepareIdleWithoutWaking() {
        if (_rustExportState.value == NativeModuleState.ACTIVE ||
            _rustExportState.value == NativeModuleState.DRAINING
        ) {
            return
        }
        record("prepareIdle:rust=${_rustExportState.value},cpp=${_cppVideoState.value}")
    }

    /**
     * Single wake entry point triggered exclusively on "Renderizar" click.
     * Selectively wakes only what the chosen format & backend require.
     */
    @Synchronized
    fun wakeForExport(
        container: ExportContainer,
        backend: VideoBackend,
        audioEnabled: Boolean
    ) {
        delegate.rustInit()
        delegate.rustWake()
        _rustExportState.value = NativeModuleState.ACTIVE
        if (NativeRustBridge.isNativeAvailable()) {
            runCatching { NativeRustBridge.setRustModuleEnabled("video_export", true) }
            if (audioEnabled) {
                runCatching { NativeRustBridge.setRustModuleEnabled("audio_synth", true) }
            }
        }
        record("wakeRust:container=${container.name},audio=$audioEnabled")

        if (container.isVideo && backend == VideoBackend.CPP_MEDIA_VIDEO) {
            delegate.cppInit()
            delegate.cppWake()
            _cppVideoState.value = NativeModuleState.ACTIVE
            _activeBackend.value = VideoBackend.CPP_MEDIA_VIDEO
            record("wakeCpp:manual")
        } else if (container.isVideo) {
            _activeBackend.value = VideoBackend.ANDROID_MEDIACODEC
        } else {
            _activeBackend.value = null
        }
    }

    /**
     * Transparent fallback wake when ANDROID_MEDIACODEC fails or cannot handle the container.
     */
    @Synchronized
    fun wakeCppFallbackOnDemand(reason: String) {
        delegate.cppInit()
        delegate.cppWake()
        _cppVideoState.value = NativeModuleState.ACTIVE
        _activeBackend.value = VideoBackend.CPP_MEDIA_VIDEO
        record("wakeCpp:fallback:$reason")
    }

    @Synchronized
    fun beginDrain() {
        if (_rustExportState.value == NativeModuleState.ACTIVE) {
            delegate.rustBeginDrain()
            _rustExportState.value = NativeModuleState.DRAINING
            record("drain:rust")
        }
        if (_cppVideoState.value == NativeModuleState.ACTIVE) {
            _cppVideoState.value = NativeModuleState.DRAINING
            record("drain:cpp")
        }
    }

    /**
     * Guaranteed teardown called in `finally` after export completion/save confirmation,
     * cancellation, or failure. Preserves all user settings while releasing heavy buffers.
     */
    @Synchronized
    fun shutdownToSleep(unloadCompletely: Boolean = false) {
        if (_rustExportState.value == NativeModuleState.ACTIVE) {
            delegate.rustBeginDrain()
            _rustExportState.value = NativeModuleState.DRAINING
        }
        if (_rustExportState.value != NativeModuleState.UNLOADED) {
            if (unloadCompletely) {
                delegate.rustRelease()
                _rustExportState.value = NativeModuleState.UNLOADED
            } else {
                delegate.rustEnterSleep()
                _rustExportState.value = NativeModuleState.IDLE_SLEEP
            }
            if (NativeRustBridge.isNativeAvailable()) {
                runCatching { NativeRustBridge.setRustModuleEnabled("video_export", false) }
                runCatching { NativeRustBridge.setRustModuleEnabled("audio_synth", false) }
            }
            record("sleep:rust:unload=$unloadCompletely")
        }

        if (_cppVideoState.value != NativeModuleState.UNLOADED) {
            if (unloadCompletely) {
                delegate.cppRelease()
                _cppVideoState.value = NativeModuleState.UNLOADED
            } else {
                delegate.cppEnterSleep()
                _cppVideoState.value = NativeModuleState.IDLE_SLEEP
            }
            record("sleep:cpp:unload=$unloadCompletely")
        }
        _activeBackend.value = null
    }

    @Synchronized
    fun onAppPaused() {
        if (_rustExportState.value == NativeModuleState.IDLE_SLEEP ||
            _cppVideoState.value == NativeModuleState.IDLE_SLEEP
        ) {
            record("onAppPaused:keepSleepOrRelease")
        }
    }

    @Synchronized
    fun onAppTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        ) {
            // Release dormant buffers aggressively under memory pressure when not actively rendering
            if (_rustExportState.value == NativeModuleState.IDLE_SLEEP) {
                delegate.rustRelease()
                _rustExportState.value = NativeModuleState.UNLOADED
                record("trim:rustRelease")
            }
            if (_cppVideoState.value == NativeModuleState.IDLE_SLEEP) {
                delegate.cppRelease()
                _cppVideoState.value = NativeModuleState.UNLOADED
                record("trim:cppRelease")
            }
        }
    }
}
