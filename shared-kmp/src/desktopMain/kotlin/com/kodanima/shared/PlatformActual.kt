package com.kodanima.shared

import com.kodanima.shared.platform.SharedPlatformCapabilities
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import javax.sound.sampled.DataLine
import javax.sound.sampled.TargetDataLine

actual fun detectPlatformName(): String {
    val os = System.getProperty("os.name").orEmpty().lowercase()
    return when {
        os.contains("win") -> "windows"
        os.contains("linux") -> "linux"
        os.contains("mac") -> "macos"
        else -> "jvm"
    }
}

actual fun detectPlatformCapabilities(): SharedPlatformCapabilities {
    val platform = detectPlatformName()
    val testFmt = AudioFormat(22_050f, 16, 1, true, false)
    val micOk = runCatching {
        AudioSystem.isLineSupported(DataLine.Info(TargetDataLine::class.java, testFmt))
    }.getOrDefault(false)
    val playbackOk = runCatching {
        AudioSystem.isLineSupported(DataLine.Info(Clip::class.java, testFmt))
    }.getOrDefault(false)
    val clipboardOk = runCatching {
        !java.awt.GraphicsEnvironment.isHeadless()
    }.getOrDefault(false)
    val encodeHint = when (platform) {
        "windows" -> "FFmpeg (NVENC/AMF/QSV/x264) + GIF/PNG/TIFF"
        "linux" -> "FFmpeg (VA-API/NVENC/QSV/x264) + GIF/PNG/TIFF"
        else -> "FFmpeg / GIF / PNG / TIFF"
    }
    return SharedPlatformCapabilities(
        platform = platform,
        liveMicRecording = micOk,
        audioPlayback = playbackOk,
        realWaveformExtraction = true,
        atomicKhqZip = true,
        tiffExport = true,
        postProcessAntiAliasing = true,
        frameInterpolation = true,
        nativeFileDialogs = clipboardOk,
        systemClipboard = clipboardOk,
        fileManagerReveal = clipboardOk,
        lanCoopTcpUdp = true,
        hardwareVideoEncodeHint = encodeHint
    )
}
