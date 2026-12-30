package com.example.engine

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.example.model.LipSyncCue
import com.example.model.LipSyncViseme
import com.kodanima.shared.animation.SharedLipSyncViseme
import com.kodanima.shared.animation.SharedProAnimationEngine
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
    ): List<LipSyncCue> = SharedProAnimationEngine.analyzePcmToVisemes(
        samples = samples,
        sampleRateHz = sampleRateHz,
        fps = fps,
        silenceThreshold = silenceThreshold
    ).map { cue ->
        LipSyncCue(
            frameIndex = cue.frameIndex,
            viseme = when (cue.viseme) {
                SharedLipSyncViseme.SILENT -> LipSyncViseme.SILENT
                SharedLipSyncViseme.M -> LipSyncViseme.M
                SharedLipSyncViseme.A -> LipSyncViseme.A
                SharedLipSyncViseme.E -> LipSyncViseme.E
                SharedLipSyncViseme.I -> LipSyncViseme.I
                SharedLipSyncViseme.O -> LipSyncViseme.O
                SharedLipSyncViseme.U -> LipSyncViseme.U
                SharedLipSyncViseme.F -> LipSyncViseme.F
                SharedLipSyncViseme.L -> LipSyncViseme.L
            },
            intensity = cue.intensity
        )
    }

    fun analyzeWavFileToLipSyncCues(wavFile: File, fps: Int): List<LipSyncCue> {
        if (!wavFile.exists() || wavFile.length() <= 44L) return emptyList()
        return runCatching {
            val wav = SharedProAnimationEngine.parseWavPcm16(wavFile.readBytes()) ?: return emptyList()
            analyzePcmSamplesToLipSyncCues(wav.samples, wav.sampleRateHz, fps)
        }.getOrDefault(emptyList())
    }
}
