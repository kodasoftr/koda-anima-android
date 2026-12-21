package com.example.engine

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.example.model.LipSyncCue
import com.example.model.LipSyncViseme
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * On-demand PCM 16-bit mono voiceover recorder (writes standard RIFF/WAV files)
 * and waveform-based automatic Lip-Sync viseme analyzer.
 */
object VoiceAndLipSyncEngine {

    private const val SAMPLE_RATE = 22_050
    private val recordingFlag = AtomicBoolean(false)
    @Volatile
    private var workerThread: Thread? = null
    @Volatile
    private var currentOutputFile: File? = null

    fun isRecording(): Boolean = recordingFlag.get()

    @SuppressLint("MissingPermission")
    fun startRecording(
        context: Context,
        onLevelChanged: (Float) -> Unit,
        onError: (String) -> Unit
    ): File? {
        if (!recordingFlag.compareAndSet(false, true)) return currentOutputFile
        val dir = File(context.filesDir, "recordings").apply { mkdirs() }
        val outFile = File(dir, "dub_${System.currentTimeMillis()}.wav")
        currentOutputFile = outFile

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val t = Thread({
            var recorder: AudioRecord? = null
            var raf: RandomAccessFile? = null
            var totalPcmBytes = 0L
            try {
                recorder = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    recordingFlag.set(false)
                    onError("Microfone indisponível neste dispositivo.")
                    return@Thread
                }
                raf = RandomAccessFile(outFile, "rw")
                raf.write(ByteArray(44)) // Placeholder WAV header finalized on stop

                val pcmShorts = ShortArray(1024)
                val pcmBytes = ByteArray(pcmShorts.size * 2)
                val byteWrap = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)

                recorder.startRecording()
                while (recordingFlag.get()) {
                    val read = recorder.read(pcmShorts, 0, pcmShorts.size)
                    if (read > 0) {
                        var sumSq = 0.0
                        byteWrap.clear()
                        for (i in 0 until read) {
                            val s = pcmShorts[i]
                            sumSq += (s.toDouble() * s.toDouble())
                            byteWrap.putShort(s)
                        }
                        val rms = sqrt(sumSq / read) / Short.MAX_VALUE
                        onLevelChanged((rms.toFloat() * 3.2f).coerceIn(0f, 1f))
                        val bytesWritten = read * 2
                        raf.write(pcmBytes, 0, bytesWritten)
                        totalPcmBytes += bytesWritten.toLong()
                    }
                }
                writeWavHeader(raf, totalPcmBytes, SAMPLE_RATE, 1, 16)
            } catch (e: Throwable) {
                recordingFlag.set(false)
                onError("Falha ao gravar áudio: ${e.localizedMessage ?: e.javaClass.simpleName}")
            } finally {
                recordingFlag.set(false)
                onLevelChanged(0f)
                runCatching { recorder?.stop() }
                runCatching { recorder?.release() }
                runCatching { raf?.close() }
            }
        }, "Kodanima-VoiceRec").apply { isDaemon = true }

        workerThread = t
        t.start()
        return outFile
    }

    fun stopRecording(): File? {
        recordingFlag.set(false)
        runCatching { workerThread?.join(1500L) }
        workerThread = null
        val file = currentOutputFile
        return if (file != null && file.exists() && file.length() > 44L) file else null
    }

    private fun writeWavHeader(
        raf: RandomAccessFile,
        totalPcmBytes: Long,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ) {
        val byteRate = sampleRate * channels * (bitsPerSample / 8)
        val blockAlign = channels * (bitsPerSample / 8)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt((totalPcmBytes + 36L).toInt())
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1) // PCM
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(totalPcmBytes.toInt())
        }.array()
        raf.seek(0L)
        raf.write(header)
    }

    /**
     * Pure PCM waveform analyzer producing frame-accurate Lip-Sync visemes
     * using RMS energy + zero-crossing rate (callable directly in JVM tests).
     */
    fun analyzePcmSamplesToLipSyncCues(
        samples: ShortArray,
        sampleRateHz: Int,
        fps: Int,
        silenceThreshold: Float = 0.035f
    ): List<LipSyncCue> {
        if (samples.isEmpty() || sampleRateHz <= 0 || fps <= 0) return emptyList()
        val samplesPerFrame = (sampleRateHz / fps.coerceIn(1, 120)).coerceAtLeast(1)
        val frameCount = ((samples.size + samplesPerFrame - 1) / samplesPerFrame).coerceAtLeast(1)
        val cues = ArrayList<LipSyncCue>(frameCount)
        var prevViseme: LipSyncViseme? = null

        for (f in 0 until frameCount) {
            val start = f * samplesPerFrame
            val end = minOf(samples.size, start + samplesPerFrame)
            val len = (end - start).coerceAtLeast(1)
            var sumSq = 0.0
            var zcr = 0
            var prevSign = samples[start] >= 0
            for (i in start until end) {
                val s = samples[i]
                sumSq += s.toDouble() * s.toDouble()
                val curSign = s >= 0
                if (curSign != prevSign) zcr++
                prevSign = curSign
            }
            val rms = (sqrt(sumSq / len) / Short.MAX_VALUE).toFloat()
            val zcrRatio = zcr.toFloat() / len.toFloat()
            val viseme = classifyViseme(rms, zcrRatio, silenceThreshold)
            if (viseme != prevViseme || f == 0) {
                cues.add(
                    LipSyncCue(
                        frameIndex = f,
                        viseme = viseme,
                        intensity = (rms * 4.0f).coerceIn(0.15f, 1.0f)
                    )
                )
                prevViseme = viseme
            }
        }
        return cues
    }

    private fun classifyViseme(rms: Float, zcrRatio: Float, silenceThreshold: Float): LipSyncViseme {
        if (rms < silenceThreshold) return LipSyncViseme.SILENT
        return when {
            zcrRatio > 0.28f -> LipSyncViseme.F
            zcrRatio > 0.20f && rms < 0.16f -> LipSyncViseme.I
            rms > 0.24f && zcrRatio < 0.12f -> LipSyncViseme.A
            rms > 0.16f && zcrRatio < 0.15f -> LipSyncViseme.O
            rms > 0.12f && zcrRatio in 0.15f..0.22f -> LipSyncViseme.E
            rms > 0.08f && zcrRatio < 0.09f -> LipSyncViseme.U
            rms <= 0.08f -> LipSyncViseme.M
            else -> LipSyncViseme.L
        }
    }

    fun analyzeWavFileToLipSyncCues(wavFile: File, fps: Int): List<LipSyncCue> {
        if (!wavFile.exists() || wavFile.length() <= 44L) return emptyList()
        return runCatching {
            val bytes = wavFile.readBytes()
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val sr = if (bytes.size >= 28) bb.getInt(24).coerceIn(8_000, 96_000) else SAMPLE_RATE
            val pcmStart = 44
            val sampleCount = (bytes.size - pcmStart) / 2
            if (sampleCount <= 0) return emptyList()
            val shorts = ShortArray(sampleCount)
            bb.position(pcmStart)
            bb.asShortBuffer().get(shorts)
            analyzePcmSamplesToLipSyncCues(shorts, sr, fps)
        }.getOrDefault(emptyList())
    }
}
