package com.kodanima.desktop

import com.kodanima.shared.animation.SharedProAnimationEngine
import com.kodanima.shared.platform.SharedWavCodec
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import javax.sound.sampled.DataLine
import javax.sound.sampled.FloatControl
import javax.sound.sampled.TargetDataLine
import kotlin.math.log10

/**
 * Windows & Linux JVM port of Android's `VoiceAndLipSyncEngine` (`AudioRecord`)
 * and `AudioMixer` (`MediaPlayer`/`AudioTrack`):
 * - Live microphone capture via `javax.sound.sampled.TargetDataLine`
 *   (WASAPI/DirectSound on Windows, ALSA/PulseAudio/PipeWire on Linux).
 * - Standard RIFF/WAV PCM 16-bit mono writing using shared `SharedWavCodec`.
 * - Real WAV playback synced to timeline Play/Pause/Stop + volume/mute.
 * - Cached real audio waveform peaks for authentic timeline visualization.
 */
object DesktopVoiceAndAudioEngine {

    private val recordingFlag = AtomicBoolean(false)
    @Volatile
    private var recordThread: Thread? = null
    @Volatile
    private var currentOutputFile: File? = null
    @Volatile
    private var activeClip: Clip? = null
    @Volatile
    private var activeClipPath: String? = null
    @Volatile
    private var currentDeviceError: String = ""

    private val waveformCache = ConcurrentHashMap<String, FloatArray>()

    private fun recordingsDir(): File {
        val home = System.getProperty("user.home") ?: "."
        return File(home, ".kodanima_desktop/recordings").apply { mkdirs() }
    }

    private fun monoPcmFormat(sampleRate: Int = SharedWavCodec.DEFAULT_SAMPLE_RATE): AudioFormat =
        AudioFormat(sampleRate.toFloat(), 16, 1, true, false)

    fun isMicAvailable(): Boolean = runCatching {
        AudioSystem.isLineSupported(DataLine.Info(TargetDataLine::class.java, monoPcmFormat()))
    }.getOrDefault(false)

    fun isRecording(): Boolean = recordingFlag.get()

    fun lastError(): String = currentDeviceError

    fun startRecording(
        onLevelChanged: (Float) -> Unit,
        onError: (String) -> Unit
    ): File? {
        if (!recordingFlag.compareAndSet(false, true)) return currentOutputFile
        currentDeviceError = ""
        val outFile = File(recordingsDir(), "dub_${System.currentTimeMillis()}.wav")
        currentOutputFile = outFile

        val fmt = monoPcmFormat()
        val info = DataLine.Info(TargetDataLine::class.java, fmt)
        if (!AudioSystem.isLineSupported(info)) {
            recordingFlag.set(false)
            val msg = "Microfone PCM indisponível neste dispositivo (verifique permissões de áudio do SO)."
            currentDeviceError = msg
            onError(msg)
            return null
        }

        val t = Thread({
            var line: TargetDataLine? = null
            var raf: RandomAccessFile? = null
            var totalPcmBytes = 0L
            try {
                line = AudioSystem.getLine(info) as TargetDataLine
                line.open(fmt, 8192)
                line.start()

                raf = RandomAccessFile(outFile, "rw")
                raf.write(ByteArray(44)) // Placeholder finalized on stop

                val byteBuf = ByteArray(2048)
                val shortBuf = ShortArray(byteBuf.size / 2)
                while (recordingFlag.get()) {
                    val read = line.read(byteBuf, 0, byteBuf.size)
                    if (read > 0) {
                        val validBytes = read and 1.inv()
                        if (validBytes > 0) {
                            val pairs = validBytes / 2
                            val wrap = ByteBuffer.wrap(byteBuf, 0, validBytes).order(ByteOrder.LITTLE_ENDIAN)
                            for (i in 0 until pairs) {
                                shortBuf[i] = wrap.short
                            }
                            val level = SharedWavCodec.computeNormalizedRmsLevel(shortBuf, pairs)
                            onLevelChanged(level)
                            raf.write(byteBuf, 0, validBytes)
                            totalPcmBytes += validBytes.toLong()
                        }
                    }
                }
                raf.seek(0L)
                raf.write(SharedWavCodec.buildWavHeader(totalPcmBytes, SharedWavCodec.DEFAULT_SAMPLE_RATE, 1, 16))
            } catch (e: Throwable) {
                recordingFlag.set(false)
                val msg = "Falha na gravação de voz: ${e.message ?: e.javaClass.simpleName}"
                currentDeviceError = msg
                onError(msg)
            } finally {
                recordingFlag.set(false)
                onLevelChanged(0f)
                runCatching { line?.stop() }
                runCatching { line?.close() }
                runCatching { raf?.close() }
            }
        }, "Kodanima-DesktopMic").apply { isDaemon = true }

        recordThread = t
        t.start()
        return outFile
    }

    fun stopRecording(): File? {
        recordingFlag.set(false)
        runCatching { recordThread?.join(1500L) }
        recordThread = null
        val file = currentOutputFile
        return if (file != null && file.exists() && file.length() > 44L) {
            val prefix = "${file.absolutePath}#"
            waveformCache.keys.removeIf { it.startsWith(prefix) }
            file
        } else null
    }

    fun getWaveformPeaks(filePath: String?, buckets: Int = 128): FloatArray {
        if (filePath.isNullOrBlank()) return FloatArray(0)
        val cacheKey = "$filePath#$buckets"
        waveformCache[cacheKey]?.let { return it }
        val f = File(filePath)
        if (!f.exists() || !f.isFile || !f.name.lowercase().endsWith(".wav")) return FloatArray(0)
        if (f.length() > 32L * 1024L * 1024L) return FloatArray(0)
        val peaks = runCatching {
            val wav = SharedProAnimationEngine.parseWavPcm16(f.readBytes()) ?: return@runCatching FloatArray(0)
            SharedWavCodec.extractWaveformPeaks(wav.samples, buckets)
        }.getOrDefault(FloatArray(0))
        if (peaks.isNotEmpty()) {
            if (waveformCache.size >= 8) {
                waveformCache.keys.firstOrNull()?.let { waveformCache.remove(it) }
            }
            waveformCache[cacheKey] = peaks
        }
        return peaks
    }

    fun syncPlayback(
        audioPath: String?,
        muted: Boolean,
        volume: Float,
        isPlaying: Boolean,
        currentFrame: Int,
        fps: Int
    ) {
        if (!isPlaying || muted || audioPath.isNullOrBlank()) {
            stopPlayback()
            return
        }
        val file = File(audioPath)
        if (!file.exists() || !file.name.lowercase().endsWith(".wav")) {
            stopPlayback()
            return
        }
        runCatching {
            var clip = activeClip
            if (clip == null || !clip.isOpen || activeClipPath != audioPath) {
                stopPlayback()
                val newClip = AudioSystem.getAudioInputStream(file).use { ais ->
                    AudioSystem.getClip().also { it.open(ais) }
                }
                activeClip = newClip
                activeClipPath = audioPath
                clip = newClip
            }
            applyClipVolume(clip, volume)
            val safeFps = fps.coerceIn(1, 120)
            val targetUs = ((currentFrame.toLong() * 1_000_000L) / safeFps).coerceIn(0L, clip.microsecondLength)
            if (!clip.isRunning) {
                clip.microsecondPosition = targetUs
                clip.start()
            } else {
                val driftUs = kotlin.math.abs(clip.microsecondPosition - targetUs)
                if (driftUs > 350_000L) {
                    clip.microsecondPosition = targetUs
                }
            }
        }
    }

    fun stopPlayback() {
        runCatching {
            activeClip?.stop()
            activeClip?.close()
        }
        activeClip = null
        activeClipPath = null
    }

    private fun applyClipVolume(clip: Clip, volume: Float) {
        runCatching {
            if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                val gain = clip.getControl(FloatControl.Type.MASTER_GAIN) as FloatControl
                val v = volume.coerceIn(0.001f, 1f)
                val db = (20.0 * log10(v.toDouble())).toFloat().coerceIn(gain.minimum, gain.maximum)
                gain.value = db
            }
        }
    }
}
