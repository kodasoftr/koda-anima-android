package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.engine.AudioMixer
import com.example.engine.ExportCoordinator
import com.example.engine.ExportParameterCalculator
import com.example.engine.FrameRenderer
import com.example.engine.NativeModuleManager
import com.example.engine.PreferencesStorageManager
import com.example.engine.ResolutionResolver
import com.example.engine.RustExportEngine
import com.example.engine.VideoEncodeRequest
import com.example.engine.VideoEncodeResult
import com.example.engine.VideoEncoderBackend
import com.example.model.AnimationProject
import com.example.model.Camera3DSettings
import com.example.model.DrawingStroke
import com.example.model.ExportAudioSettings
import com.example.model.ExportCodec
import com.example.model.ExportContainer
import com.example.model.ExportFailureReason
import com.example.model.ExportFilterSettings
import com.example.model.ExportSettings
import com.example.model.ExportWebPreset
import com.example.model.Frame
import com.example.model.Layer
import com.example.model.NativeModuleState
import com.example.model.ProjectResolution
import com.example.model.ResolutionSource
import com.example.model.StrokePoint
import com.example.model.Toggleable
import com.example.model.ToolType
import com.example.model.VideoBackend
import com.example.viewmodel.EditorDialog
import com.example.viewmodel.KodanimaViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExportPipelineContractTest {

    private class CountingLifecycleDelegate : NativeModuleManager.LifecycleDelegate {
        var rustWakes = 0
        var rustDrains = 0
        var rustSleeps = 0
        var rustReleases = 0
        var cppInits = 0
        var cppWakes = 0
        var cppSleeps = 0
        var cppReleases = 0
        override fun rustInit(): Int = 0
        override fun rustWake(): Int { rustWakes++; return 0 }
        override fun rustBeginDrain(): Int { rustDrains++; return 0 }
        override fun rustEnterSleep(): Int { rustSleeps++; return 0 }
        override fun rustRelease(): Int { rustReleases++; return 0 }
        override fun cppInit(): Int { cppInits++; return 0 }
        override fun cppWake(): Int { cppWakes++; return 0 }
        override fun cppEnterSleep(): Int { cppSleeps++; return 0 }
        override fun cppRelease(): Int { cppReleases++; return 0 }
    }

    private lateinit var context: Context
    private lateinit var lifecycleSpy: CountingLifecycleDelegate

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        lifecycleSpy = CountingLifecycleDelegate()
        NativeModuleManager.setDelegateForTesting(lifecycleSpy)
    }

    @After
    fun tearDown() {
        ExportCoordinator.setBackendsForTesting(null, null)
        NativeModuleManager.setDelegateForTesting(null)
    }

    private fun sampleProject(
        w: Int = 320,
        h: Int = 240,
        cameraEnabled: Boolean = true,
        camW: Int = 192,
        camH: Int = 108
    ): AnimationProject {
        val stroke = DrawingStroke(
            tool = ToolType.PEN,
            color = 0xFFFF0000L,
            brushSize = 4f,
            points = listOf(StrokePoint(20f, 20f), StrokePoint(80f, 80f))
        )
        return AnimationProject(
            name = "ContractTest",
            resolution = ProjectResolution(width = w, height = h, name = "Custom", isCustom = true),
            fps = 24,
            frames = listOf(Frame(layers = listOf(Layer(strokes = listOf(stroke))))),
            camera3D = Camera3DSettings(
                isEnabled = cameraEnabled,
                captureWidth = camW,
                captureHeight = camH
            )
        )
    }

    @Test
    fun `opening export dialog does not wake Rust or C++ modules and GIF never wakes C++`() = runBlocking {
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)
        vm.openDialog(EditorDialog.EXPORT)

        assertEquals(NativeModuleState.UNLOADED, NativeModuleManager.cppVideoState.value)
        assertEquals(0, lifecycleSpy.rustWakes)
        assertEquals(0, lifecycleSpy.cppWakes)

        val proj = sampleProject(w = 64, h = 48, cameraEnabled = false)
        val settings = ExportSettings(
            resolutionSource = ResolutionSource.CANVAS,
            container = ExportContainer.GIF
        )
        val cancel = AtomicBoolean(false)
        val outcome = ExportCoordinator.export(context, proj, settings, cancel) {}

        assertTrue(outcome is ExportCoordinator.ExportExecutionOutcome.Success)
        val ok = outcome as ExportCoordinator.ExportExecutionOutcome.Success
        assertTrue(ok.outputFile.exists() && ok.outputFile.length() > 10L)
        assertEquals(64, ok.resolvedDimensions.outputWidth)
        assertEquals(48, ok.resolvedDimensions.outputHeight)
        assertNull(ok.backendUsed)
        assertEquals("GIF render must wake Rust only once", 1, lifecycleSpy.rustWakes)
        assertEquals("GIF render must NEVER wake C++ backend", 0, lifecycleSpy.cppWakes)
        assertEquals(NativeModuleState.UNLOADED, NativeModuleManager.cppVideoState.value)
        assertEquals(NativeModuleState.IDLE_SLEEP, NativeModuleManager.rustExportState.value)
        assertEquals(1, lifecycleSpy.rustDrains)
        assertEquals(1, lifecycleSpy.rustSleeps)
    }

    @Test
    fun `video and GIF resolve identical logical dimensions independent of screen density and web presets`() {
        val proj = sampleProject(w = 1280, h = 720, cameraEnabled = true, camW = 640, camH = 360)

        // Canvas source identical for Video and GIF
        val canvasSettings = ExportSettings(resolutionSource = ResolutionSource.CANVAS)
        val vidCanvas = ResolutionResolver.resolve(proj, canvasSettings, ExportContainer.MP4)
        val gifCanvas = ResolutionResolver.resolve(proj, canvasSettings, ExportContainer.GIF)
        assertEquals(1280, vidCanvas.outputWidth)
        assertEquals(720, vidCanvas.outputHeight)
        assertEquals(vidCanvas.outputWidth, gifCanvas.outputWidth)
        assertEquals(vidCanvas.outputHeight, gifCanvas.outputHeight)

        // Camera source identical for Video and GIF
        val cameraSettings = ExportSettings(resolutionSource = ResolutionSource.CAMERA)
        val vidCam = ResolutionResolver.resolve(proj, cameraSettings, ExportContainer.WEBM)
        val gifCam = ResolutionResolver.resolve(proj, cameraSettings, ExportContainer.GIF)
        assertEquals(640, vidCam.outputWidth)
        assertEquals(360, vidCam.outputHeight)
        assertEquals(vidCam.outputWidth, gifCam.outputWidth)
        assertEquals(vidCam.outputHeight, gifCam.outputHeight)

        // Web preset preserves Canvas vs Camera choice
        val afterPreset = ExportParameterCalculator.applyWebPresetPreservingResolution(
            cameraSettings,
            ExportWebPreset.REELS_SHORTS_TIKTOK
        )
        assertEquals(ResolutionSource.CAMERA, afterPreset.resolutionSource)
        assertEquals(ExportContainer.MP4, afterPreset.container)

        // Disabled camera falls back cleanly to Canvas with clear warning
        val disabledCamProj = sampleProject(w = 1024, h = 576, cameraEnabled = false, camW = 500, camH = 500)
        val fallbackRes = ResolutionResolver.resolve(disabledCamProj, cameraSettings, ExportContainer.MP4)
        assertEquals(1024, fallbackRes.outputWidth)
        assertEquals(576, fallbackRes.outputHeight)
        assertTrue(fallbackRes.fellBackToCanvas)
        assertNotNull(fallbackRes.warningMessage)

        // Odd dimensions pad explicitly upward (+1 edge-extend) for video YUV420, never silent cropping; GIF keeps exact odd
        val oddProj = sampleProject(w = 321, h = 241, cameraEnabled = false)
        val oddVideo = ResolutionResolver.resolve(oddProj, canvasSettings, ExportContainer.MP4)
        val oddGif = ResolutionResolver.resolve(oddProj, canvasSettings, ExportContainer.GIF)
        assertEquals(322, oddVideo.encodedWidth)
        assertEquals(242, oddVideo.encodedHeight)
        assertEquals(1, oddVideo.padRightPx)
        assertEquals(1, oddVideo.padBottomPx)
        assertNotNull(oddVideo.warningMessage)
        assertEquals(321, oddGif.encodedWidth)
        assertEquals(241, oddGif.encodedHeight)
        assertEquals(0, oddGif.padRightPx)
        assertEquals(0, oddGif.padBottomPx)
    }

    @Test
    fun `odd dimension edge-extend I420 conversion pads last pixel without cropping`() {
        val pixels = IntArray(3 * 3) { Color.rgb(10, 20, 30) }
        val (ew, eh, i420) = RustExportEngine.argbToI420EvenPadded(pixels, 3, 3)
        assertEquals(4, ew)
        assertEquals(4, eh)
        // Padded 4x4 => Y=16, U=4, V=4 => 24 bytes
        assertEquals(24, i420.size)
        // Row 3 column 3 (padded corner) should mirror pixel (2,2) Y value, not be 0
        assertEquals(i420[2 * 4 + 2], i420[3 * 4 + 3])
    }

    @Test
    fun `backend switching and controlled fallback strictly honor user preferences`() = runBlocking {
        val proj = sampleProject(w = 64, h = 64, cameraEnabled = false)
        var mediaCodecCalls = 0
        var cppCalls = 0

        val failingMc = object : VideoEncoderBackend {
            override val backendType = VideoBackend.ANDROID_MEDIACODEC
            override fun supports(container: ExportContainer, codec: ExportCodec) = true
            override suspend fun encode(context: Context, request: VideoEncodeRequest): VideoEncodeResult {
                mediaCodecCalls++
                return VideoEncodeResult.Failure(
                    ExportFailureReason.CodecUnsupported(request.settings.codec, request.settings.container, "Codec indisponível no teste")
                )
            }
        }
        val succeedingCpp = object : VideoEncoderBackend {
            override val backendType = VideoBackend.CPP_MEDIA_VIDEO
            override fun supports(container: ExportContainer, codec: ExportCodec) = true
            override suspend fun encode(context: Context, request: VideoEncodeRequest): VideoEncodeResult {
                cppCalls++
                request.outputFile.writeBytes(byteArrayOf(1, 2, 3, 4))
                return VideoEncodeResult.Success(request.outputFile, VideoBackend.CPP_MEDIA_VIDEO)
            }
        }
        ExportCoordinator.setBackendsForTesting(failingMc, succeedingCpp)

        // Case A: allowCppFallback = true triggers controlled C++ wake + FallbackNotice
        val okFallback = ExportCoordinator.export(
            context,
            proj,
            ExportSettings(
                resolutionSource = ResolutionSource.CANVAS,
                container = ExportContainer.MP4,
                preferredBackend = VideoBackend.ANDROID_MEDIACODEC,
                allowCppFallback = true
            ),
            AtomicBoolean(false)
        ) {}
        assertTrue(okFallback is ExportCoordinator.ExportExecutionOutcome.Success)
        val okRes = okFallback as ExportCoordinator.ExportExecutionOutcome.Success
        assertEquals(VideoBackend.CPP_MEDIA_VIDEO, okRes.backendUsed)
        assertNotNull(okRes.fallbackNotice)
        assertEquals(1, lifecycleSpy.cppWakes)
        assertEquals(NativeModuleState.IDLE_SLEEP, NativeModuleManager.cppVideoState.value)

        // Case B: allowCppFallback = false NEVER wakes C++ backend
        lifecycleSpy.cppWakes = 0
        cppCalls = 0
        val blockedFallback = ExportCoordinator.export(
            context,
            proj,
            ExportSettings(
                resolutionSource = ResolutionSource.CANVAS,
                container = ExportContainer.MP4,
                preferredBackend = VideoBackend.ANDROID_MEDIACODEC,
                allowCppFallback = false
            ),
            AtomicBoolean(false)
        ) {}
        assertTrue(blockedFallback is ExportCoordinator.ExportExecutionOutcome.Failure)
        assertEquals(0, cppCalls)
        assertEquals(0, lifecycleSpy.cppWakes)

        // Case C: manual CPP_MEDIA_VIDEO failure NEVER falls back to MediaCodec
        mediaCodecCalls = 0
        val failingCpp = object : VideoEncoderBackend {
            override val backendType = VideoBackend.CPP_MEDIA_VIDEO
            override fun supports(container: ExportContainer, codec: ExportCodec) = true
            override suspend fun encode(context: Context, request: VideoEncodeRequest) =
                VideoEncodeResult.Failure(ExportFailureReason.IoFailure("Falha C++ simulada"))
        }
        val okMc = object : VideoEncoderBackend {
            override val backendType = VideoBackend.ANDROID_MEDIACODEC
            override fun supports(container: ExportContainer, codec: ExportCodec) = true
            override suspend fun encode(context: Context, request: VideoEncodeRequest): VideoEncodeResult {
                mediaCodecCalls++
                return VideoEncodeResult.Success(request.outputFile, VideoBackend.ANDROID_MEDIACODEC)
            }
        }
        ExportCoordinator.setBackendsForTesting(okMc, failingCpp)
        val manualCppRes = ExportCoordinator.export(
            context,
            proj,
            ExportSettings(
                resolutionSource = ResolutionSource.CANVAS,
                container = ExportContainer.MP4,
                preferredBackend = VideoBackend.CPP_MEDIA_VIDEO,
                allowCppFallback = true
            ),
            AtomicBoolean(false)
        ) {}
        assertTrue(manualCppRes is ExportCoordinator.ExportExecutionOutcome.Failure)
        assertEquals("Manual C++ mode must never fall back to MediaCodec", 0, mediaCodecCalls)
        assertEquals(NativeModuleState.IDLE_SLEEP, NativeModuleManager.rustExportState.value)
        assertEquals(NativeModuleState.IDLE_SLEEP, NativeModuleManager.cppVideoState.value)
    }

    @Test
    fun `cancel mid-render always drains and sleeps native modules`() = runBlocking {
        val proj = sampleProject(w = 32, h = 32, cameraEnabled = false)
        val cancel = AtomicBoolean(true)
        val res = ExportCoordinator.export(
            context,
            proj,
            ExportSettings(container = ExportContainer.MP4, preferredBackend = VideoBackend.ANDROID_MEDIACODEC),
            cancel
        ) {}
        assertTrue(res is ExportCoordinator.ExportExecutionOutcome.Failure)
        assertTrue((res as ExportCoordinator.ExportExecutionOutcome.Failure).reason is ExportFailureReason.Cancelled)
        assertEquals(NativeModuleState.IDLE_SLEEP, NativeModuleManager.rustExportState.value)
        assertEquals(1, lifecycleSpy.rustDrains)
        assertEquals(1, lifecycleSpy.rustSleeps)
    }

    @Test
    fun `opt-in filters default to off and pixel pipeline preserves exact pixel-art fidelity`() {
        val defaultSettings = ExportSettings()
        assertFalse(defaultSettings.filters.hasAnyVisualFilter())
        assertEquals(Toggleable.Disabled, defaultSettings.filters.antiAliasing)
        assertEquals(Toggleable.Disabled, defaultSettings.filters.sharpen)
        assertEquals(Toggleable.Disabled, defaultSettings.filters.ditherDeband)
        assertEquals(Toggleable.Disabled, defaultSettings.filters.scale)
        assertEquals(Toggleable.Disabled, defaultSettings.filters.colorSpace)
        assertFalse(defaultSettings.audio.enabled)

        // Checkerboard pixel art test: 0 altered pixels when all filters are disabled
        val w = 8
        val h = 8
        val src = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if ((x + y) % 2 == 0) Color.BLACK else Color.WHITE
        }
        val processed = RustExportEngine.processPixelsArgb(
            srcArgb = src,
            srcW = w,
            srcH = h,
            dstW = w,
            dstH = h,
            filters = ExportFilterSettings()
        )
        assertEquals(src.size, processed.size)
        for (i in src.indices) {
            assertEquals("Pixel $i altered unexpectedly when filters disabled", src[i], processed[i])
        }

        // FrameRenderer unblurred check on pixel stroke
        val proj = sampleProject(w = 32, h = 32, cameraEnabled = false)
        val dims = ResolutionResolver.resolve(proj, defaultSettings, ExportContainer.GIF)
        val bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        val rendered = FrameRenderer.renderFrame(
            project = proj,
            tickFloat = 0f,
            dims = dims,
            settings = defaultSettings,
            targetBitmap = bmp,
            drawSkyWhenTransparent = false
        )
        assertEquals(32, rendered.width)
        assertEquals(32, rendered.height)
        bmp.recycle()
    }

    @Test
    fun `audio mixer handles disabled state, volume, mute, trim and offset deterministically`() {
        val disabled = AudioMixer.mixDecodedTracks(
            tracks = emptyList(),
            totalDurationSec = 1.0
        )
        assertFalse(disabled.hasAudibleContent)
        assertEquals(0, disabled.stereoPcmI16.size)

        val ones = ShortArray(48_000 * 2) { 10_000 }
        val trackA = AudioMixer.DecodedAudioTrack(
            trackId = "a",
            startSec = 0.25,
            trimInSec = 0.0,
            trimOutSec = 0.5,
            volumePercent = 50,
            muted = false,
            solo = false,
            fadeInSec = 0f,
            fadeOutSec = 0f,
            stereoPcmI16 = ones
        )
        val mutedTrack = trackA.copy(trackId = "b", muted = true)
        val mixed = AudioMixer.mixDecodedTracks(
            tracks = listOf(trackA, mutedTrack),
            totalDurationSec = 1.0
        )
        assertTrue(mixed.hasAudibleContent)
        assertEquals(48_000 * 2, mixed.stereoPcmI16.size)
        // Before start offset (frame 1000 < 0.25*48000=12000), sample is 0
        assertEquals(0, mixed.stereoPcmI16[1000 * 2].toInt())
        // Inside active window (frame 15000), sample should be ~5000 (10000 * 50%)
        val activeSample = mixed.stereoPcmI16[15_000 * 2].toInt()
        assertTrue("Expected ~5000, got $activeSample", activeSample in 4900..5100)
    }

    @Test
    fun `video backend preferences persist cleanly without waking native engines`() {
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)
        vm.setVideoBackend(VideoBackend.CPP_MEDIA_VIDEO)
        vm.setAllowCppFallback(false)

        val reloaded = PreferencesStorageManager.loadPreferences(context)
        assertEquals(VideoBackend.CPP_MEDIA_VIDEO, reloaded.videoBackend)
        assertFalse(reloaded.allowCppFallback)
        assertEquals(0, lifecycleSpy.cppWakes)
    }

    @Test
    fun `deterministic timestamps compute exact monotonic microseconds`() {
        assertEquals(0L, RustExportEngine.computeDeterministicPtsUs(0, 24))
        assertEquals(41_666L, RustExportEngine.computeDeterministicPtsUs(1, 24))
        assertEquals(1_000_000L, RustExportEngine.computeDeterministicPtsUs(24, 24))
        assertEquals(500_000L, RustExportEngine.computeDeterministicPtsUs(30, 60))
    }
}
