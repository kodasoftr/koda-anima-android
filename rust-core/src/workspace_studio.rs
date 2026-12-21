//! Native Rust studio parameters & geometry utilities backing Clip Mode (CSP EX),
//! Tony Mode (Toon Boom Harmony), Flax Neo (Adobe Animate), and Clip Nex (FlipaClip).
//!
//! All functions are panic-free, validate bounds rigorously, and avoid allocations on
//! malformed inputs so they are safe across the JNI boundary.

/// Computes a smooth tapered S-curve waveform describing a brush Sub-Tool preview.
///
/// Returns flattened `[x, y, half_width, ...]` tuples normalized in `[0..1]` along X and Y,
/// where `half_width` is normalized relative to preview box height (`0.0..0.45`).
pub fn compute_stroke_waveform(
    brush_size: f32,
    hardness: f32,
    stabilization: i32,
    anti_alias_level: i32,
    taper_strength: f32,
    aspect_ratio: f32,
    samples: usize,
) -> Vec<f32> {
    let n = samples.clamp(8, 96);
    let safe_size = if brush_size.is_finite() { brush_size.clamp(1.0, 200.0) } else { 7.0 };
    let safe_hard = if hardness.is_finite() { hardness.clamp(0.05, 1.0) } else { 0.9 };
    let safe_taper = if taper_strength.is_finite() { taper_strength.clamp(0.0, 1.0) } else { 0.75 };
    let safe_aspect = if aspect_ratio.is_finite() { aspect_ratio.clamp(0.25, 1.0) } else { 1.0 };
    let stab = stabilization.clamp(0, 100) as f32 / 100.0;
    let aa_soft = (anti_alias_level.clamp(0, 3) as f32) * 0.03;

    // Slight amplitude wobble when stabilization is low, crisp S-curve when high
    let base_amp = 0.24 * (1.0 - 0.12 * stab);
    let base_half_w = ((safe_size.sqrt() / 14.0) * 0.30 * safe_aspect).clamp(0.04, 0.34);

    let mut out = Vec::with_capacity(n * 3);
    for i in 0..n {
        let t = i as f32 / (n - 1).max(1) as f32;
        let x = 0.06 + t * 0.88;
        let s_curve = (t * std::f32::consts::TAU).sin() * base_amp;
        let micro_jitter = if stab < 0.35 {
            ((t * 37.0).sin() * 0.035) * (1.0 - stab / 0.35)
        } else {
            0.0
        };
        let y = (0.50 - s_curve + micro_jitter).clamp(0.12, 0.88);

        // Smooth taper envelope mimicking real G-Pen / Mapping Pen / Turnip Pen entry & exit
        let env = (t * std::f32::consts::PI).sin().max(0.0).powf(0.45 + safe_taper * 1.15);
        let soft_boost = 1.0 + (1.0 - safe_hard) * 0.15 + aa_soft;
        let hw = (base_half_w * env * soft_boost).clamp(0.01, 0.40);

        out.push(x);
        out.push(y);
        out.push(hw);
    }
    out
}

/// Applies Clip Studio-style Stabilization (0..100), Anti-Aliasing softening hint,
/// and Post-Correction (0..10) to a flattened `[x, y, pressure, ...]` stroke buffer.
pub fn stabilize_and_correct_stroke_xyp(
    raw_xyp: &[f32],
    stabilization: i32,
    post_correction: i32,
    anti_alias_level: i32,
) -> Vec<f32> {
    let count = raw_xyp.len() / 3;
    if count < 2 {
        return raw_xyp.to_vec();
    }

    let stab = stabilization.clamp(0, 100) as f32 / 100.0;
    let corr = post_correction.clamp(0, 10) as f32 / 10.0;
    let aa = anti_alias_level.clamp(0, 3);

    // Filter non-finite coordinates first
    let mut pts: Vec<[f32; 3]> = Vec::with_capacity(count);
    for chunk in raw_xyp.chunks_exact(3) {
        if chunk[0].is_finite() && chunk[1].is_finite() && chunk[2].is_finite() {
            pts.push([chunk[0], chunk[1], chunk[2].clamp(0.02, 1.0)]);
        }
    }
    if pts.len() < 2 {
        return raw_xyp.to_vec();
    }

    // Pass 1: Real-time stabilization weighted lag filter (keeps endpoints pinned!)
    let mut cur = pts.clone();
    if stab > 0.01 {
        let passes = 1 + (stab * 3.0).round() as usize;
        let weight = (0.18 + stab * 0.56).clamp(0.0, 0.78);
        for _ in 0..passes {
            let prev = cur.clone();
            for i in 1..(prev.len() - 1) {
                let a = prev[i - 1];
                let b = prev[i];
                let c = prev[i + 1];
                let avg_x = (a[0] + 2.0 * b[0] + c[0]) * 0.25;
                let avg_y = (a[1] + 2.0 * b[1] + c[1]) * 0.25;
                let avg_p = (a[2] + 2.0 * b[2] + c[2]) * 0.25;
                cur[i][0] = b[0] + (avg_x - b[0]) * weight;
                cur[i][1] = b[1] + (avg_y - b[1]) * weight;
                cur[i][2] = (b[2] + (avg_p - b[2]) * (weight * 0.7)).clamp(0.02, 1.0);
            }
        }
    }

    // Pass 2: Post-correction (Chaikin-inspired corner relaxation for clean ink arcs)
    if corr > 0.01 && cur.len() >= 4 {
        let blend = (corr * 0.55).clamp(0.0, 0.6);
        let prev = cur.clone();
        for i in 1..(prev.len() - 1) {
            let dx = prev[i + 1][0] - prev[i - 1][0];
            let dy = prev[i + 1][1] - prev[i - 1][1];
            let seg_len = (dx * dx + dy * dy).sqrt().max(1e-4);
            let mid_x = (prev[i - 1][0] + prev[i + 1][0]) * 0.5;
            let mid_y = (prev[i - 1][1] + prev[i + 1][1]) * 0.5;
            let deviation = ((prev[i][0] - mid_x).powi(2) + (prev[i][1] - mid_y).powi(2)).sqrt();
            // Smooth stronger on small jitters relative to segment span
            let local_factor = if deviation / seg_len < 0.35 { blend } else { blend * 0.35 };
            cur[i][0] = prev[i][0] + (mid_x - prev[i][0]) * local_factor;
            cur[i][1] = prev[i][1] + (mid_y - prev[i][1]) * local_factor;
        }
    }

    // Pass 3: Anti-alias pressure micro-snap (0 = None binary-like ink edge)
    if aa == 0 {
        for p in cur.iter_mut() {
            p[2] = (p[2] * 4.0).round().max(1.0) / 4.0;
        }
    }

    let mut out = Vec::with_capacity(cur.len() * 3);
    for p in cur {
        out.push(p[0]);
        out.push(p[1]);
        out.push(p[2]);
    }
    out
}

/// Converts HSV (`hue_deg` 0..360, `sat` 0..1, `val` 0..1) + `alpha` (0..255) to ARGB u32.
pub fn hsv_to_argb(hue_deg: f32, sat: f32, val: f32, alpha: u8) -> u32 {
    let h = if hue_deg.is_finite() { hue_deg.rem_euclid(360.0) } else { 0.0 };
    let s = if sat.is_finite() { sat.clamp(0.0, 1.0) } else { 0.0 };
    let v = if val.is_finite() { val.clamp(0.0, 1.0) } else { 0.0 };

    let c = v * s;
    let x = c * (1.0 - ((h / 60.0) % 2.0 - 1.0).abs());
    let m = v - c;
    let (r1, g1, b1) = match (h / 60.0) as i32 {
        0 => (c, x, 0.0),
        1 => (x, c, 0.0),
        2 => (0.0, c, x),
        3 => (0.0, x, c),
        4 => (x, 0.0, c),
        _ => (c, 0.0, x),
    };
    let r = ((r1 + m) * 255.0).round().clamp(0.0, 255.0) as u32;
    let g = ((g1 + m) * 255.0).round().clamp(0.0, 255.0) as u32;
    let b = ((b1 + m) * 255.0).round().clamp(0.0, 255.0) as u32;
    ((alpha as u32) << 24) | (r << 16) | (g << 8) | b
}

/// Converts ARGB u32 to `[hue_deg (0..360), sat (0..1), val (0..1)]`.
pub fn argb_to_hsv(argb: u32) -> [f32; 3] {
    let r = ((argb >> 16) & 0xFF) as f32 / 255.0;
    let g = ((argb >> 8) & 0xFF) as f32 / 255.0;
    let b = (argb & 0xFF) as f32 / 255.0;

    let max_c = r.max(g).max(b);
    let min_c = r.min(g).min(b);
    let delta = max_c - min_c;

    let h = if delta <= 1e-5 {
        0.0
    } else if (max_c - r).abs() <= 1e-5 {
        60.0 * (((g - b) / delta).rem_euclid(6.0))
    } else if (max_c - g).abs() <= 1e-5 {
        60.0 * (((b - r) / delta) + 2.0)
    } else {
        60.0 * (((r - g) / delta) + 4.0)
    };
    let s = if max_c <= 1e-5 { 0.0 } else { (delta / max_c).clamp(0.0, 1.0) };
    [h.rem_euclid(360.0), s, max_c.clamp(0.0, 1.0)]
}

/// Computes normalized `[left, top, right, bottom]` red viewport indicator inside the Navigator.
pub fn compute_navigator_viewport_rect(
    zoom: f32,
    pan_x: f32,
    pan_y: f32,
    project_w: f32,
    project_h: f32,
) -> [f32; 4] {
    let z = if zoom.is_finite() { zoom.clamp(0.1, 32.0) } else { 1.0 };
    let pw = project_w.max(1.0);
    let ph = project_h.max(1.0);
    let half_w = (0.5 / z).clamp(0.03, 0.5);
    let half_h = (0.5 / z).clamp(0.03, 0.5);
    let cx = (0.5 - (if pan_x.is_finite() { pan_x } else { 0.0 }) / (pw * z)).clamp(half_w, 1.0 - half_w);
    let cy = (0.5 - (if pan_y.is_finite() { pan_y } else { 0.0 }) / (ph * z)).clamp(half_h, 1.0 - half_h);
    [
        (cx - half_w).clamp(0.0, 1.0),
        (cy - half_h).clamp(0.0, 1.0),
        (cx + half_w).clamp(0.0, 1.0),
        (cy + half_h).clamp(0.0, 1.0),
    ]
}

/// Evaluates layer blend mode compositing (`src` over `dst`) across desktop studio blend IDs:
/// `0 = Normal, 1 = Multiply, 2 = Screen, 3 = Overlay, 4 = Add, 5 = Darken, 6 = Lighten`.
pub fn eval_blend_mode_argb(dst: u32, src: u32, mode_id: i32, opacity: f32) -> u32 {
    let op = if opacity.is_finite() { opacity.clamp(0.0, 1.0) } else { 1.0 };
    let sa = (((src >> 24) & 0xFF) as f32 / 255.0) * op;
    if sa <= 1e-4 {
        return dst;
    }
    let da = ((dst >> 24) & 0xFF) as f32 / 255.0;
    let sr = ((src >> 16) & 0xFF) as f32 / 255.0;
    let sg = ((src >> 8) & 0xFF) as f32 / 255.0;
    let sb = (src & 0xFF) as f32 / 255.0;
    let dr = ((dst >> 16) & 0xFF) as f32 / 255.0;
    let dg = ((dst >> 8) & 0xFF) as f32 / 255.0;
    let db = (dst & 0xFF) as f32 / 255.0;

    let blend = |d: f32, s: f32| -> f32 {
        match mode_id {
            1 => d * s,                                                 // Multiply
            2 => 1.0 - (1.0 - d) * (1.0 - s),                           // Screen
            3 => if d < 0.5 { 2.0 * d * s } else { 1.0 - 2.0 * (1.0 - d) * (1.0 - s) }, // Overlay
            4 => (d + s).min(1.0),                                      // Add
            5 => d.min(s),                                              // Darken
            6 => d.max(s),                                              // Lighten
            _ => s,                                                     // Normal
        }
    };

    let br = blend(dr, sr);
    let bg = blend(dg, sg);
    let bb = blend(db, sb);

    let out_a = (sa + da * (1.0 - sa)).clamp(0.0, 1.0);
    if out_a <= 1e-4 {
        return 0;
    }
    let inv_a = 1.0 / out_a;
    let mix = |d: f32, b: f32| -> u32 {
        let v = (b * sa + d * da * (1.0 - sa)) * inv_a;
        (v * 255.0).round().clamp(0.0, 255.0) as u32
    };
    let oa = (out_a * 255.0).round().clamp(0.0, 255.0) as u32;
    (oa << 24) | (mix(dr, br) << 16) | (mix(dg, bg) << 8) | mix(db, bb)
}
