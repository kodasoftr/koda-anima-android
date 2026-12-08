use std::sync::atomic::{AtomicBool, Ordering};

/// Specification for a single audio track to be mixed at 48 kHz stereo PCM.
#[derive(Debug, Clone)]
pub struct AudioTrackMixSpec {
    pub track_id: String,
    pub start_sec: f64,
    pub trim_in_sec: f64,
    pub trim_out_sec: f64,
    pub volume_percent: i32,
    pub muted: bool,
    pub solo: bool,
    pub fade_in_sec: f32,
    pub fade_out_sec: f32,
    /// Interleaved 16-bit signed stereo PCM at `sample_rate_hz`.
    pub stereo_pcm_i16: Vec<i16>,
}

/// Mixes multiple timeline audio tracks into a single interleaved 16-bit signed stereo PCM buffer.
/// Handles offset, trim in/out, volume, mute/solo, fade-in/out, soft clipping, and cooperative cancel.
/// Returns an empty vector if cancelled or if `total_duration_sec <= 0.0` or no audible tracks exist.
pub fn mix_tracks_to_stereo_i16(
    tracks: &[AudioTrackMixSpec],
    total_duration_sec: f64,
    sample_rate_hz: u32,
    cancel_flag: &AtomicBool,
) -> Vec<i16> {
    if total_duration_sec <= 0.0 || sample_rate_hz == 0 || tracks.is_empty() {
        return Vec::new();
    }
    if cancel_flag.load(Ordering::Acquire) {
        return Vec::new();
    }

    let rate_f = sample_rate_hz as f64;
    let total_frames_f = (total_duration_sec * rate_f).ceil();
    if !total_frames_f.is_finite() || total_frames_f <= 0.0 {
        return Vec::new();
    }
    // Cap at ~2 hours @ 48kHz to prevent absurd OOM
    let total_frames = (total_frames_f as usize).min((sample_rate_hz as usize).saturating_mul(7200));
    let Some(total_samples) = total_frames.checked_mul(2) else {
        return Vec::new();
    };

    let any_solo = tracks.iter().any(|t| t.solo);
    let mut accum = vec![0.0f32; total_samples];
    let mut has_any_audible = false;

    for track in tracks {
        if cancel_flag.load(Ordering::Acquire) {
            return Vec::new();
        }
        if track.muted || track.volume_percent <= 0 {
            continue;
        }
        if any_solo && !track.solo {
            continue;
        }
        if track.stereo_pcm_i16.len() < 2 {
            continue;
        }

        let src_frames = track.stereo_pcm_i16.len() / 2;
        let trim_in = track.trim_in_sec.max(0.0);
        let src_start_frame = (trim_in * rate_f).round().max(0.0) as usize;
        if src_start_frame >= src_frames {
            continue;
        }
        let max_avail_frames = src_frames - src_start_frame;
        let trim_out_frames = if track.trim_out_sec > trim_in {
            ((track.trim_out_sec - trim_in) * rate_f).round().max(0.0) as usize
        } else {
            max_avail_frames
        };
        let play_frames = max_avail_frames.min(trim_out_frames);
        if play_frames == 0 {
            continue;
        }

        let dst_start_signed = (track.start_sec * rate_f).round() as isize;
        let gain = (track.volume_percent.clamp(0, 200) as f32) / 100.0;
        let fade_in_frames = (track.fade_in_sec.max(0.0) as f64 * rate_f).round() as usize;
        let fade_out_frames = (track.fade_out_sec.max(0.0) as f64 * rate_f).round() as usize;

        has_any_audible = true;

        for local_f in 0..play_frames {
            if (local_f & 4095) == 0 && cancel_flag.load(Ordering::Acquire) {
                return Vec::new();
            }
            let dst_f = dst_start_signed + local_f as isize;
            if dst_f < 0 {
                continue;
            }
            let dst_idx = dst_f as usize;
            if dst_idx >= total_frames {
                break;
            }

            let mut env = gain;
            if fade_in_frames > 0 && local_f < fade_in_frames {
                env *= (local_f as f32) / (fade_in_frames as f32);
            }
            if fade_out_frames > 0 && local_f + fade_out_frames > play_frames {
                let rem = play_frames.saturating_sub(local_f);
                env *= (rem as f32) / (fade_out_frames as f32);
            }

            let s_base = (src_start_frame + local_f) * 2;
            let d_base = dst_idx * 2;
            if let (Some(&sl), Some(&sr)) = (
                track.stereo_pcm_i16.get(s_base),
                track.stereo_pcm_i16.get(s_base + 1),
            ) {
                if let (Some(dl), Some(dr)) = (accum.get_mut(d_base), accum.get_mut(d_base + 1)) {
                    *dl += (sl as f32 / 32768.0) * env;
                    *dr += (sr as f32 / 32768.0) * env;
                }
            }
        }
    }

    if !has_any_audible {
        return vec![0i16; total_samples];
    }

    let mut out = Vec::with_capacity(total_samples);
    for sample in accum {
        // Soft limiter to prevent hard digital wrap clipping
        let limited = if sample.abs() > 0.92 {
            sample.signum() * (0.92 + 0.08 * ((sample.abs() - 0.92) / (1.0 + (sample.abs() - 0.92))))
        } else {
            sample
        };
        let q = (limited.clamp(-1.0, 1.0) * 32767.0).round() as i16;
        out.push(q);
    }
    out
}
