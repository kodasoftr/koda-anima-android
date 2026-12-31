package com.kodanima.desktop

import com.kodanima.shared.platform.SharedAntiAliasingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.image.BufferedImage
import java.io.BufferedOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageTypeSpecifier
import javax.imageio.metadata.IIOMetadataNode
import javax.imageio.stream.FileImageOutputStream

data class FfmpegProbeReport(
    val ffmpegPath: String?,
    val versionLine: String?,
    val availableEncoders: List<VideoExportEncoder>
) {
    val isAvailable: Boolean get() = ffmpegPath != null
}

/**
 * Real cross-platform Video Export Module for Windows & Linux:
 * - Detects `ffmpeg` / `ffmpeg.exe` and probes real hardware encoders (`NVENC`, `AMF`, `QSV`, `VA-API`, `x264`).
 * - Streams raw RGBA frames directly into FFmpeg stdin (no slow temp PNG clutter!).
 * - Supports optional audio muxing from the project's `Música` track.
 * - Includes built-in pure-JVM fallbacks for Animated GIF and PNG Sequence even without FFmpeg.
 */
object VideoExporterDesktop {

    @Volatile
    private var cachedProbe: FfmpegProbeReport? = null

    fun isWindows(): Boolean = System.getProperty("os.name").lowercase().contains("win")

    private fun runProbeCommand(cmd: List<String>, timeoutMs: Long = 2500L, maxChars: Int = 262_144): String? = runCatching {
        val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
        val sb = StringBuilder()
        val reader = Thread({
            runCatching {
                proc.inputStream.bufferedReader().use { br ->
                    val buf = CharArray(2048)
                    var total = 0
                    while (true) {
                        val n = br.read(buf)
                        if (n <= 0) break
                        if (total < maxChars) {
                            val keep = minOf(n, maxChars - total)
                            sb.append(buf, 0, keep)
                            total += keep
                        }
                    }
                }
            }
        }, "kodanima-ffmpeg-probe").apply { isDaemon = true; start() }

        if (!proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
            proc.destroyForcibly()
            runCatching { proc.inputStream.close() }
            reader.join(200L)
            return null
        }
        reader.join(500L)
        if (proc.exitValue() == 0) sb.toString() else null
    }.getOrNull()

    fun probeFfmpeg(forceRefresh: Boolean = false): FfmpegProbeReport {
        if (!forceRefresh) cachedProbe?.let { return it }

        val exe = if (isWindows()) "ffmpeg.exe" else "ffmpeg"
        val candidates = buildList {
            val userDir = System.getProperty("user.dir") ?: "."
            add(File(userDir, exe).absolutePath)
            add(File(userDir, "bin/$exe").absolutePath)
            add(File(userDir, "ffmpeg/$exe").absolutePath)
            val appDir = System.getProperty("compose.application.resources.dir")
            if (!appDir.isNullOrBlank()) add(File(appDir, exe).absolutePath)
            if (isWindows()) {
                add("C:\\ffmpeg\\bin\\ffmpeg.exe")
                add("C:\\Program Files\\ffmpeg\\bin\\ffmpeg.exe")
            } else {
                add("/usr/bin/ffmpeg")
                add("/usr/local/bin/ffmpeg")
                add("/snap/bin/ffmpeg")
            }
            add(exe) // PATH lookup
        }

        var foundPath: String? = null
        var versionLine: String? = null
        for (cand in candidates) {
            if (cand != exe && !File(cand).exists()) continue
            val out = runProbeCommand(listOf(cand, "-version"), timeoutMs = 2500L, maxChars = 4096)
            val line = out?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
            if (!line.isNullOrBlank()) {
                foundPath = cand
                versionLine = line
                break
            }
        }

        val encoders = mutableListOf(VideoExportEncoder.AUTO)
        if (foundPath != null) {
            val encText = runProbeCommand(listOf(foundPath, "-hide_banner", "-encoders"), timeoutMs = 3000L) ?: ""
            if (encText.contains("h264_nvenc")) encoders.add(VideoExportEncoder.NVIDIA_NVENC)
            if (encText.contains("h264_amf")) encoders.add(VideoExportEncoder.AMD_AMF)
            if (encText.contains("h264_qsv")) encoders.add(VideoExportEncoder.INTEL_QSV)
            if (encText.contains("h264_vaapi")) encoders.add(VideoExportEncoder.LINUX_VAAPI)
            if (encText.contains("libx264")) encoders.add(VideoExportEncoder.SOFTWARE_X264)
        }

        val report = FfmpegProbeReport(foundPath, versionLine, encoders)
        cachedProbe = report
        return report
    }

    private fun resolveVideoCodec(settings: VideoExportSettings, probe: FfmpegProbeReport): String {
        return when (settings.format) {
            VideoExportFormat.WEBM_VP9 -> "libvpx-vp9"
            VideoExportFormat.WEBM_VP8 -> "libvpx"
            VideoExportFormat.MP4_HEVC -> {
                if (settings.encoder == VideoExportEncoder.NVIDIA_NVENC && probe.availableEncoders.contains(VideoExportEncoder.NVIDIA_NVENC)) {
                    "hevc_nvenc"
                } else "libx265"
            }
            VideoExportFormat.MP4_H264, VideoExportFormat.MOV_H264 -> when (settings.encoder) {
                VideoExportEncoder.NVIDIA_NVENC -> "h264_nvenc"
                VideoExportEncoder.AMD_AMF -> "h264_amf"
                VideoExportEncoder.INTEL_QSV -> "h264_qsv"
                VideoExportEncoder.LINUX_VAAPI -> "h264_vaapi"
                VideoExportEncoder.SOFTWARE_X264 -> "libx264"
                VideoExportEncoder.AUTO -> when {
                    probe.availableEncoders.contains(VideoExportEncoder.NVIDIA_NVENC) -> "h264_nvenc"
                    isWindows() && probe.availableEncoders.contains(VideoExportEncoder.AMD_AMF) -> "h264_amf"
                    probe.availableEncoders.contains(VideoExportEncoder.INTEL_QSV) -> "h264_qsv"
                    !isWindows() && probe.availableEncoders.contains(VideoExportEncoder.LINUX_VAAPI) && File("/dev/dri/renderD128").exists() -> "h264_vaapi"
                    else -> "libx264"
                }
            }
            else -> "libx264"
        }
    }

    suspend fun exportProject(
        project: AnimationProject,
        settings: VideoExportSettings,
        target: File,
        cancelFlag: AtomicBoolean,
        onProgress: (VideoExportProgress) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val fps = if (settings.fpsOverride > 0) settings.fpsOverride.coerceIn(1, 120) else project.fps.coerceIn(1, 120)
            val expanded = mutableListOf<AnimationFrame>()
            for (f in project.frames) {
                repeat(f.holdCount.coerceIn(1, 60)) { expanded.add(f) }
            }
            if (expanded.isEmpty()) error("O projeto não possui quadros para exportar.")

            val aaMode = SharedAntiAliasingMode.entries.firstOrNull { it.id == settings.antiAliasing } ?: SharedAntiAliasingMode.NONE
            when (settings.format) {
                VideoExportFormat.PNG_SEQUENCE -> exportPngSequence(project, expanded, target, aaMode, cancelFlag, onProgress)
                VideoExportFormat.TIFF_SEQUENCE -> exportTiffSequence(project, expanded, target, aaMode, cancelFlag, onProgress)
                VideoExportFormat.GIF_ANIMATED -> exportGifAnimated(project, expanded, fps, settings.loopGif, aaMode, target, cancelFlag, onProgress)
                else -> exportViaFfmpeg(project, expanded, fps, settings, aaMode, target, cancelFlag, onProgress)
            }
        }
    }

    private fun exportPngSequence(
        project: AnimationProject,
        frames: List<AnimationFrame>,
        dir: File,
        aaMode: SharedAntiAliasingMode,
        cancelFlag: AtomicBoolean,
        onProgress: (VideoExportProgress) -> Unit
    ): String {
        dir.mkdirs()
        var prevPx: IntArray? = null
        frames.forEachIndexed { idx, frame ->
            if (cancelFlag.get()) error("Exportação cancelada pelo usuário.")
            val raw = GeometryOps.renderFrameToBufferedImage(project, frame, project.width, project.height)
            val (img, px) = DesktopImageExportPort.applyAntiAliasing(raw, prevPx, aaMode)
            prevPx = px
            val outFile = File(dir, String.format("frame_%04d.png", idx + 1))
            ImageIO.write(img, "PNG", outFile)
            onProgress(
                VideoExportProgress(
                    fraction = (idx + 1).toFloat() / frames.size,
                    currentFrame = idx + 1,
                    totalFrames = frames.size,
                    message = "Salvando ${outFile.name}...",
                    running = true
                )
            )
        }
        return "Sequência PNG salva (${frames.size} quadros) em: ${dir.absolutePath}"
    }

    private fun exportTiffSequence(
        project: AnimationProject,
        frames: List<AnimationFrame>,
        dir: File,
        aaMode: SharedAntiAliasingMode,
        cancelFlag: AtomicBoolean,
        onProgress: (VideoExportProgress) -> Unit
    ): String {
        dir.mkdirs()
        var prevPx: IntArray? = null
        frames.forEachIndexed { idx, frame ->
            if (cancelFlag.get()) error("Exportação cancelada pelo usuário.")
            val raw = GeometryOps.renderFrameToBufferedImage(project, frame, project.width, project.height)
            val (img, px) = DesktopImageExportPort.applyAntiAliasing(raw, prevPx, aaMode)
            prevPx = px
            val outFile = File(dir, String.format("frame_%04d.tiff", idx + 1))
            if (!DesktopImageExportPort.writeTiff(img, outFile)) error("Falha ao gravar ${outFile.name}.")
            onProgress(
                VideoExportProgress(
                    fraction = (idx + 1).toFloat() / frames.size,
                    currentFrame = idx + 1,
                    totalFrames = frames.size,
                    message = "Salvando TIFF ${outFile.name}...",
                    running = true
                )
            )
        }
        return "Sequência TIFF salva (${frames.size} quadros) em: ${dir.absolutePath}"
    }

    private fun exportGifAnimated(
        project: AnimationProject,
        frames: List<AnimationFrame>,
        fps: Int,
        loop: Boolean,
        aaMode: SharedAntiAliasingMode,
        outputFile: File,
        cancelFlag: AtomicBoolean,
        onProgress: (VideoExportProgress) -> Unit
    ): String {
        val writers = ImageIO.getImageWritersByFormatName("gif")
        if (!writers.hasNext()) error("Writer GIF nativo indisponível nesta JVM.")
        val writer = writers.next()
        val delayCs = (100f / fps.coerceIn(1, 50)).toInt().coerceAtLeast(2)

        FileImageOutputStream(outputFile).use { ios ->
            writer.output = ios
            val params = writer.defaultWriteParam
            val typeSpec = ImageTypeSpecifier.createFromBufferedImageType(BufferedImage.TYPE_INT_ARGB)
            val meta = writer.getDefaultImageMetadata(typeSpec, params)
            val metaName = meta.nativeMetadataFormatName
            val root = meta.getAsTree(metaName) as IIOMetadataNode

            val gce = IIOMetadataNode("GraphicControlExtension")
            gce.setAttribute("disposalMethod", "none")
            gce.setAttribute("userInputFlag", "FALSE")
            gce.setAttribute("transparentColorFlag", "FALSE")
            gce.setAttribute("delayTime", delayCs.toString())
            gce.setAttribute("transparentColorIndex", "0")
            root.appendChild(gce)

            if (loop) {
                val appExts = IIOMetadataNode("ApplicationExtensions")
                val appExt = IIOMetadataNode("ApplicationExtension")
                appExt.setAttribute("applicationID", "NETSCAPE")
                appExt.setAttribute("authenticationCode", "2.0")
                appExt.userObject = byteArrayOf(0x1, 0x0, 0x0)
                appExts.appendChild(appExt)
                root.appendChild(appExts)
            }
            meta.setFromTree(metaName, root)

            writer.prepareWriteSequence(null)
            try {
                var prevPx: IntArray? = null
                frames.forEachIndexed { idx, frame ->
                    if (cancelFlag.get()) {
                        outputFile.delete()
                        error("Exportação cancelada pelo usuário.")
                    }
                    val raw = GeometryOps.renderFrameToBufferedImage(project, frame, project.width, project.height)
                    val (img, px) = DesktopImageExportPort.applyAntiAliasing(raw, prevPx, aaMode)
                    prevPx = if (aaMode == SharedAntiAliasingMode.TAA) px else null
                    writer.writeToSequence(IIOImage(img, null, meta), params)
                    onProgress(
                        VideoExportProgress(
                            fraction = (idx + 1).toFloat() / frames.size,
                            currentFrame = idx + 1,
                            totalFrames = frames.size,
                            message = "Codificando GIF quadro ${idx + 1}/${frames.size}...",
                            running = true
                        )
                    )
                }
                writer.endWriteSequence()
            } finally {
                runCatching { writer.dispose() }
            }
        }
        return "GIF salvo (${frames.size} quadros, ${fps} FPS): ${outputFile.absolutePath}"
    }

    private fun exportViaFfmpeg(
        project: AnimationProject,
        frames: List<AnimationFrame>,
        fps: Int,
        settings: VideoExportSettings,
        aaMode: SharedAntiAliasingMode,
        outputFile: File,
        cancelFlag: AtomicBoolean,
        onProgress: (VideoExportProgress) -> Unit
    ): String {
        val probe = probeFfmpeg()
        val ffmpeg = probe.ffmpegPath ?: error(
            if (isWindows()) {
                "FFmpeg não encontrado! Instale ffmpeg.exe no PATH (ex.: winget install Gyan.FFmpeg) ou coloque ffmpeg.exe na pasta do Kodanima. Enquanto isso você pode exportar GIF Animado ou Sequência PNG."
            } else {
                "FFmpeg não encontrado! Instale com: sudo apt install ffmpeg. Enquanto isso você pode exportar GIF Animado ou Sequência PNG."
            }
        )

        // Even dimensions required by YUV420p codecs
        val w = (project.width + 1) and 1.inv()
        val h = (project.height + 1) and 1.inv()
        val codec = resolveVideoCodec(settings, probe)
        val audioFile = if (settings.includeAudio && !project.audioTrack.muted) {
            project.audioTrack.filePath?.let { File(it) }?.takeIf { it.exists() }
        } else null

        val cmd = mutableListOf(
            ffmpeg,
            "-y",
            "-hide_banner",
            "-loglevel", "error"
        )
        if (codec == "h264_vaapi") {
            val driNode = File("/dev/dri").listFiles()
                ?.firstOrNull { it.name.startsWith("renderD") }
                ?.absolutePath
                ?: "/dev/dri/renderD128"
            cmd.addAll(listOf("-vaapi_device", driNode))
        }
        cmd.addAll(
            listOf(
                "-f", "rawvideo",
                "-vcodec", "rawvideo",
                "-pix_fmt", "rgba",
                "-s", "${w}x${h}",
                "-r", fps.toString(),
                "-i", "-"
            )
        )

        if (audioFile != null) {
            cmd.addAll(listOf("-i", audioFile.absolutePath))
        }

        if (codec == "h264_vaapi") {
            cmd.addAll(listOf("-vf", "format=nv12,hwupload"))
        } else {
            cmd.addAll(listOf("-pix_fmt", "yuv420p"))
        }

        cmd.addAll(listOf("-c:v", codec))

        when {
            codec.startsWith("libx264") || codec.startsWith("libx265") -> {
                cmd.addAll(listOf("-crf", settings.quality.crf.toString(), "-preset", "medium"))
            }
            codec == "libvpx-vp9" -> {
                cmd.addAll(listOf("-b:v", "0", "-crf", settings.quality.crf.toString()))
            }
            codec == "libvpx" -> {
                cmd.addAll(listOf("-b:v", "${settings.quality.bitrateKbps}k"))
            }
            else -> {
                cmd.addAll(listOf("-b:v", "${settings.quality.bitrateKbps}k"))
            }
        }

        if (audioFile != null) {
            val acodec = if (settings.format == VideoExportFormat.WEBM_VP8 || settings.format == VideoExportFormat.WEBM_VP9) "libopus" else "aac"
            cmd.addAll(listOf("-c:a", acodec, "-b:a", "192k", "-shortest"))
        } else {
            cmd.add("-an")
        }

        if (settings.format == VideoExportFormat.MP4_H264 || settings.format == VideoExportFormat.MP4_HEVC || settings.format == VideoExportFormat.MOV_H264) {
            cmd.addAll(listOf("-movflags", "+faststart"))
        }
        cmd.add(outputFile.absolutePath)

        val proc = ProcessBuilder(cmd).start()
        val errBuf = StringBuilder()
        val errThread = Thread {
            runCatching {
                proc.errorStream.bufferedReader().use { br ->
                    br.forEachLine { line ->
                        if (errBuf.length < 16_384) errBuf.appendLine(line)
                    }
                }
            }
        }.apply { isDaemon = true; name = "kodanima-ffmpeg-stderr"; start() }

        val argbRow = IntArray(w)
        val rgbaBuf = ByteArray(w * h * 4)

        BufferedOutputStream(proc.outputStream, 1024 * 512).use { out ->
            var prevPx: IntArray? = null
            frames.forEachIndexed { idx, frame ->
                if (cancelFlag.get()) {
                    proc.destroyForcibly()
                    outputFile.delete()
                    error("Exportação cancelada pelo usuário.")
                }
                val raw = GeometryOps.renderFrameToBufferedImage(project, frame, w, h)
                val (img, px) = DesktopImageExportPort.applyAntiAliasing(raw, prevPx, aaMode)
                prevPx = if (aaMode == SharedAntiAliasingMode.TAA) px else null
                var d = 0
                for (y in 0 until h) {
                    img.getRGB(0, y, w, 1, argbRow, 0, w)
                    for (x in 0 until w) {
                        val c = argbRow[x]
                        rgbaBuf[d] = ((c ushr 16) and 0xFF).toByte()
                        rgbaBuf[d + 1] = ((c ushr 8) and 0xFF).toByte()
                        rgbaBuf[d + 2] = (c and 0xFF).toByte()
                        rgbaBuf[d + 3] = ((c ushr 24) and 0xFF).toByte()
                        d += 4
                    }
                }
                out.write(rgbaBuf)
                onProgress(
                    VideoExportProgress(
                        fraction = (idx + 1).toFloat() / frames.size,
                        currentFrame = idx + 1,
                        totalFrames = frames.size,
                        message = "Codificando ${codec} quadro ${idx + 1}/${frames.size}...",
                        running = true
                    )
                )
            }
            out.flush()
        }

        val exitCode = proc.waitFor()
        errThread.join(1000)
        if (exitCode != 0) {
            outputFile.delete()
            error("FFmpeg falhou (código $exitCode, encoder $codec): ${errBuf.toString().trim().take(360)}")
        }
        return "Vídeo exportado (${codec}, ${fps} FPS, ${frames.size} quadros): ${outputFile.absolutePath}"
    }
}
