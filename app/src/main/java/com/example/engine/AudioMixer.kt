package com.example.engine

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.example.model.AnimationProject
import com.example.model.ExportAudioSettings
import com.example.model.SpecialMediaAsset
import java.io.File
import java.nio.ByteOrder
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Decodes project timeline audio assets via MediaExtractor + MediaCodec into 48 kHz stereo PCM
 * and delegates mixing (offset, trim, volume, mute/solo, fade, soft limiting) to Rust (`audio_mixer.rs`)
 * with an identical pure-Kotlin fallback when native `.so` is absent.
 */
object AudioMixer {

    const val DEFAULT_SAMPLE_RATE_HZ = 48_000
    const val STEREO_CHANNELS = 2

    data class DecodedAudioTrack(
        val trackId: String,
        val startSec: Double,
        val trimInSec: Double,
        val trimOutSec: Double,
        val volumePercent: Int,
        val muted: Boolean,
        val solo: Boolean,
        val fadeInSec: Float,
        val fadeOutSec: Float,
        val stereoPcmI16: ShortArray
    )

    data class MixedAudioResult(
        val sampleRateHz: Int,
        val channels: Int,
        val stereoPcmI16: ShortArray,
        val hasAudibleContent: Boolean
    )

    fun mixProjectAudio(
        context: Context,
        project: AnimationProject,
        audioSettings: ExportAudioSettings,
        totalDurationSec: Double,
        isCancelled: () -> Boolean
    ): MixedAudioResult {
        if (!audioSettings.enabled || totalDurationSec <= 0.0) {
            return MixedAudioResult(audioSettings.sampleRateHz, STEREO_CHANNELS, ShortArray(0), false)
        }
        val audioAssets = project.mediaAssets.filter { it.type.equals("audio", ignoreCase = true) }
        if (audioAssets.isEmpty()) {
            return MixedAudioResult(audioSettings.sampleRateHz, STEREO_CHANNELS, ShortArray(0), false)
        }

        val decodedTracks = ArrayList<DecodedAudioTrack>(audioAssets.size)
        for (asset in audioAssets) {
            if (isCancelled()) return MixedAudioResult(audioSettings.sampleRateHz, STEREO_CHANNELS, ShortArray(0), false)
            if (asset.audioMuted || asset.audioVolumePercent <= 0) continue
            val isSolo = audioSettings.soloTrackId != null && audioSettings.soloTrackId == asset.id
            if (audioSettings.soloTrackId != null && !isSolo) continue

            val pcm = decodeUriToStereoPcm(context, asset, audioSettings.sampleRateHz, isCancelled)
            if (pcm.isNotEmpty()) {
                decodedTracks.add(
                    DecodedAudioTrack(
                        trackId = asset.id,
                        startSec = asset.startSeconds,
                        trimInSec = 0.0,
                        trimOutSec = asset.durationSeconds.takeIf { it > 0.0 } ?: 0.0,
                        volumePercent = asset.audioVolumePercent,
                        muted = asset.audioMuted,
                        solo = isSolo,
                        fadeInSec = audioSettings.fadeInSec,
                        fadeOutSec = audioSettings.fadeOutSec,
                        stereoPcmI16 = pcm
                    )
                )
            }
        }

        return mixDecodedTracks(
            tracks = decodedTracks,
            totalDurationSec = totalDurationSec,
            sampleRateHz = audioSettings.sampleRateHz,
            isCancelled = isCancelled
        )
    }

    fun mixDecodedTracks(
        tracks: List<DecodedAudioTrack>,
        totalDurationSec: Double,
        sampleRateHz: Int = DEFAULT_SAMPLE_RATE_HZ,
        isCancelled: () -> Boolean = { false }
    ): MixedAudioResult {
        if (totalDurationSec <= 0.0 || sampleRateHz <= 0 || tracks.isEmpty() || isCancelled()) {
            return MixedAudioResult(sampleRateHz, STEREO_CHANNELS, ShortArray(0), false)
        }

        // Single-track Rust fast path when native library is loaded
        if (tracks.size == 1 && NativeRustBridge.isNativeAvailable()) {
            val t = tracks[0]
            val nativeRes = runCatching {
                NativeRustBridge.nativeMixAudioTrackStereo(
                    pcmSamples = t.stereoPcmI16,
                    startSec = t.startSec,
                    trimInSec = t.trimInSec,
                    trimOutSec = t.trimOutSec,
                    volumePercent = t.volumePercent,
                    muted = t.muted,
                    solo = t.solo,
                    fadeInSec = t.fadeInSec,
                    fadeOutSec = t.fadeOutSec,
                    totalDurationSec = totalDurationSec,
                    sampleRateHz = sampleRateHz
                )
            }.getOrNull()
            if (nativeRes != null && nativeRes.isNotEmpty()) {
                val hasAudio = nativeRes.any { it != 0.toShort() }
                return MixedAudioResult(sampleRateHz, STEREO_CHANNELS, nativeRes, hasAudio)
            }
        }

        val totalFrames = ceil(totalDurationSec * sampleRateHz).toInt().coerceIn(0, sampleRateHz * 7200)
        val totalSamples = totalFrames * STEREO_CHANNELS
        if (totalSamples == 0) return MixedAudioResult(sampleRateHz, STEREO_CHANNELS, ShortArray(0), false)

        val anySolo = tracks.any { it.solo }
        val accum = FloatArray(totalSamples)
        var anyAudible = false

        for (track in tracks) {
            if (isCancelled()) return MixedAudioResult(sampleRateHz, STEREO_CHANNELS, ShortArray(0), false)
            if (track.muted || track.volumePercent <= 0) continue
            if (anySolo && !track.solo) continue
            if (track.stereoPcmI16.size < 2) continue

            val srcFrames = track.stereoPcmI16.size / 2
            val trimIn = track.trimInSec.coerceAtLeast(0.0)
            val srcStartFrame = (trimIn * sampleRateHz).roundToInt().coerceAtLeast(0)
            if (srcStartFrame >= srcFrames) continue

            val availFrames = srcFrames - srcStartFrame
            val trimOutFrames = if (track.trimOutSec > trimIn) {
                ((track.trimOutSec - trimIn) * sampleRateHz).roundToInt().coerceAtLeast(0)
            } else {
                availFrames
            }
            val playFrames = minOf(availFrames, trimOutFrames)
            if (playFrames <= 0) continue

            val dstStart = (track.startSec * sampleRateHz).roundToInt()
            val gain = track.volumePercent.coerceIn(0, 200) / 100f
            val fadeInFrames = (track.fadeInSec.coerceAtLeast(0f) * sampleRateHz).roundToInt()
            val fadeOutFrames = (track.fadeOutSec.coerceAtLeast(0f) * sampleRateHz).roundToInt()

            anyAudible = true
            for (localF in 0 until playFrames) {
                if ((localF and 4095) == 0 && isCancelled()) {
                    return MixedAudioResult(sampleRateHz, STEREO_CHANNELS, ShortArray(0), false)
                }
                val dstF = dstStart + localF
                if (dstF < 0) continue
                if (dstF >= totalFrames) break

                var env = gain
                if (fadeInFrames > 0 && localF < fadeInFrames) {
                    env *= localF.toFloat() / fadeInFrames.toFloat()
                }
                if (fadeOutFrames > 0 && localF + fadeOutFrames > playFrames) {
                    val rem = playFrames - localF
                    env *= rem.toFloat() / fadeOutFrames.toFloat()
                }

                val sBase = (srcStartFrame + localF) * 2
                val dBase = dstF * 2
                accum[dBase] += (track.stereoPcmI16[sBase] / 32768f) * env
                accum[dBase + 1] += (track.stereoPcmI16[sBase + 1] / 32768f) * env
            }
        }

        if (!anyAudible) {
            return MixedAudioResult(sampleRateHz, STEREO_CHANNELS, ShortArray(0), false)
        }

        val out = ShortArray(totalSamples)
        for (i in accum.indices) {
            val s = accum[i]
            val absS = kotlin.math.abs(s)
            val limited = if (absS > 0.92f) {
                val sign = if (s >= 0f) 1f else -1f
                sign * (0.92f + 0.08f * ((absS - 0.92f) / (1f + (absS - 0.92f))))
            } else {
                s
            }
            out[i] = (limited.coerceIn(-1f, 1f) * 32767f).roundToInt().toShort()
        }
        return MixedAudioResult(sampleRateHz, STEREO_CHANNELS, out, true)
    }

    private fun decodeUriToStereoPcm(
        context: Context,
        asset: SpecialMediaAsset,
        targetSampleRateHz: Int,
        isCancelled: () -> Boolean
    ): ShortArray {
        if (asset.uriString.isBlank()) return ShortArray(0)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            val uri = Uri.parse(asset.uriString)
            if (uri.scheme.isNullOrBlank() || uri.scheme == "file") {
                val f = File(uri.path ?: asset.uriString)
                if (!f.exists()) return ShortArray(0)
                extractor.setDataSource(f.absolutePath)
            } else {
                extractor.setDataSource(context, uri, null)
            }

            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }
            val fmt = audioFormat ?: return ShortArray(0)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return ShortArray(0)
            extractor.selectTrack(audioTrackIndex)

            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(fmt, null, null, 0)
                start()
            }

            var srcRate = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else targetSampleRateHz
            var srcChannels = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
            val collected = ArrayList<Short>()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone && !isCancelled()) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val size = extractor.readSampleData(inBuf, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 5_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            srcRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            srcChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val sb = outBuf.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val temp = ShortArray(sb.remaining())
                            sb.get(temp)
                            for (s in temp) collected.add(s)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            normalizeChannelsAndRate(collected, srcChannels.coerceAtLeast(1), srcRate.coerceAtLeast(8000), targetSampleRateHz)
        } catch (_: Throwable) {
            ShortArray(0)
        } finally {
            try { codec?.stop() } catch (_: Throwable) {}
            try { codec?.release() } catch (_: Throwable) {}
            try { extractor.release() } catch (_: Throwable) {}
        }
    }

    private fun normalizeChannelsAndRate(
        raw: List<Short>,
        srcChannels: Int,
        srcRate: Int,
        dstRate: Int
    ): ShortArray {
        val srcFrames = raw.size / srcChannels
        if (srcFrames <= 0) return ShortArray(0)
        val dstFrames = if (srcRate == dstRate) {
            srcFrames
        } else {
            ((srcFrames.toLong() * dstRate) / srcRate).toInt().coerceAtLeast(1)
        }
        val out = ShortArray(dstFrames * STEREO_CHANNELS)
        for (df in 0 until dstFrames) {
            val sf = if (srcRate == dstRate) df else ((df.toLong() * srcRate) / dstRate).toInt().coerceIn(0, srcFrames - 1)
            val base = sf * srcChannels
            val l = raw[base]
            val r = if (srcChannels >= 2) raw[base + 1] else l
            out[df * 2] = l
            out[df * 2 + 1] = r
        }
        return out
    }
}
