use std::cell::RefCell;

struct MangaScratchBuffers {
    pts: Vec<[f32; 3]>,
    smoothed: Vec<[f32; 3]>,
    blur_tmp: Vec<[f32; 4]>,
    kernel: Vec<f32>,
}

impl MangaScratchBuffers {
    fn new() -> Self {
        Self {
            pts: Vec::with_capacity(256),
            smoothed: Vec::with_capacity(1024),
            blur_tmp: Vec::new(),
            kernel: Vec::with_capacity(65),
        }
    }
}

thread_local! {
    static MANGA_SCRATCH: RefCell<MangaScratchBuffers> = RefCell::new(MangaScratchBuffers::new());
}

#[inline]
fn hash_u32(mut x: u32) -> u32 {
    x ^= x >> 16;
    x = x.wrapping_mul(0x7feb_352d);
    x ^= x >> 15;
    x = x.wrapping_mul(0x846c_a68b);
    x ^= x >> 16;
    x
}

#[inline]
fn hash_to_unit(x: u32, y: u32, seed: u32) -> f32 {
    let h = hash_u32(x.wrapping_mul(73856093) ^ y.wrapping_mul(19349663) ^ seed);
    (h & 0xFFFF) as f32 / 65535.0
}

#[inline]
fn catmull_rom(p0: f32, p1: f32, p2: f32, p3: f32, t: f32) -> f32 {
    let t2 = t * t;
    let t3 = t2 * t;
    0.5 * ((2.0 * p1)
        + (-p0 + p2) * t
        + (2.0 * p0 - 5.0 * p1 + 4.0 * p2 - p3) * t2
        + (-p0 + 3.0 * p1 - 3.0 * p2 + p3) * t3)
}

/// Smooths flat `[x, y, p, ...]` manga stroke points using stabilizer (0..10), Catmull-Rom
/// interpolation, and velocity/endpoint tapering tailored for Manga brushes (`brush_id` 0..4).
pub fn smooth_and_taper_manga_stroke(xyp: &[f32], stabilizer: i32, brush_id: i32) -> Vec<f32> {
    if xyp.len() < 3 {
        return Vec::new();
    }
    MANGA_SCRATCH.with(|cell| {
        let Ok(mut scratch) = cell.try_borrow_mut() else {
            return xyp.to_vec();
        };
        let MangaScratchBuffers { pts, smoothed, .. } = &mut *scratch;
        pts.clear();
        for chunk in xyp.chunks_exact(3) {
            pts.push([chunk[0], chunk[1], chunk[2].clamp(0.05, 1.6)]);
        }
        let n = pts.len();
        if n == 0 {
            return Vec::new();
        }
        if n == 1 {
            return vec![pts[0][0], pts[0][1], pts[0][2]];
        }

        // 1. Corner-preserving Stabilizer moving-window smoothing (0..10)
        let stab = stabilizer.clamp(0, 10);
        if stab > 0 && n >= 3 {
            let radius = (stab as usize + 1) / 2;
            smoothed.clear();
            let base_blend = (stab as f32 / 10.0) * 0.78;
            for i in 0..n {
                if i == 0 || i + 1 == n {
                    smoothed.push(pts[i]);
                    continue;
                }
                // Preserve intentional sharp corners (e.g. nose/chin/star vertices)
                let v1x = pts[i][0] - pts[i - 1][0];
                let v1y = pts[i][1] - pts[i - 1][1];
                let v2x = pts[i + 1][0] - pts[i][0];
                let v2y = pts[i + 1][1] - pts[i][1];
                let l1 = (v1x * v1x + v1y * v1y).sqrt();
                let l2 = (v2x * v2x + v2y * v2y).sqrt();
                let mut corner_atten = 1.0f32;
                if l1 > 1.5 && l2 > 1.5 {
                    let cos_ang = ((v1x * v2x + v1y * v2y) / (l1 * l2)).clamp(-1.0, 1.0);
                    if cos_ang < 0.42 {
                        // Angle >= ~65 deg: sharply reduce smoothing to keep crisp manga vertex
                        corner_atten = ((cos_ang + 1.0) * 0.18).clamp(0.05, 0.35);
                    }
                }
                let blend = base_blend * corner_atten;

                let start = i.saturating_sub(radius);
                let end = (i + radius).min(n - 1);
                let mut sx = 0.0f32;
                let mut sy = 0.0f32;
                let mut sp = 0.0f32;
                let mut wsum = 0.0f32;
                for (j, item) in pts[start..=end].iter().enumerate() {
                    let dist = ((start + j) as isize - i as isize).unsigned_abs() as f32;
                    let w = 1.0 / (1.0 + dist * 0.6);
                    sx += item[0] * w;
                    sy += item[1] * w;
                    sp += item[2] * w;
                    wsum += w;
                }
                let avg_x = sx / wsum.max(1e-5);
                let avg_y = sy / wsum.max(1e-5);
                let avg_p = sp / wsum.max(1e-5);
                smoothed.push([
                    pts[i][0] + (avg_x - pts[i][0]) * blend,
                    pts[i][1] + (avg_y - pts[i][1]) * blend,
                    pts[i][2] + (avg_p - pts[i][2]) * blend,
                ]);
            }
            pts.clear();
            pts.extend_from_slice(smoothed);
        }

        // 2. Catmull-Rom adaptive subdivision + velocity/endpoint tapering
        smoothed.clear();
        let taper_tail = matches!(brush_id, 0 | 1 | 3); // G-Pen, Maru-Pen, Fude
        let max_seg_samples = 16usize;

        for i in 0..(n - 1) {
            let p0 = if i == 0 { pts[0] } else { pts[i - 1] };
            let p1 = pts[i];
            let p2 = pts[i + 1];
            let p3 = if i + 2 < n { pts[i + 2] } else { pts[n - 1] };

            let dx = p2[0] - p1[0];
            let dy = p2[1] - p1[1];
            let seg_len = (dx * dx + dy * dy).sqrt();
            let steps = ((seg_len / 2.0).ceil() as usize).clamp(2, max_seg_samples);

            // Fast motion thins nib slightly for organic ink response
            let speed_factor = match brush_id {
                0 => (1.0 - (seg_len / 90.0).min(0.32)).max(0.68), // G-Pen
                1 => (1.0 - (seg_len / 110.0).min(0.24)).max(0.76), // Maru-Pen
                3 => (1.0 + (1.0 - (seg_len / 55.0).min(1.0)) * 0.18).min(1.2), // Fude
                _ => 1.0,
            };

            for s in 0..steps {
                let t = s as f32 / steps as f32;
                let x = catmull_rom(p0[0], p1[0], p2[0], p3[0], t);
                let y = catmull_rom(p0[1], p1[1], p2[1], p3[1], t);
                let mut p = (p1[2] + (p2[2] - p1[2]) * t) * speed_factor;
                if taper_tail {
                    let global_t = (i as f32 + t) / ((n - 1) as f32).max(1.0);
                    if global_t < 0.08 {
                        p *= 0.42 + (global_t / 0.08) * 0.58;
                    } else if global_t > 0.88 {
                        let tail = ((1.0 - global_t) / 0.12).clamp(0.0, 1.0);
                        p *= 0.25 + tail * 0.75;
                    }
                }
                smoothed.push([x, y, p.clamp(0.06, 1.6)]);
            }
        }
        let last = pts[n - 1];
        let end_p = if taper_tail { (last[2] * 0.25).max(0.08) } else { last[2] };
        smoothed.push([last[0], last[1], end_p]);

        let mut out = Vec::with_capacity(smoothed.len() * 3);
        for item in smoothed.iter() {
            out.push(item[0]);
            out.push(item[1]);
            out.push(item[2]);
        }
        out
    })
}

/// Renders a smoothed Manga brush stroke directly onto an ARGB8888 slice using sub-pixel
/// anti-aliased distance falloff (or crisp 1-bit thresholding when `one_bit == true`).
#[allow(clippy::too_many_arguments)]
pub fn render_manga_stroke_argb(
    target: &mut [u32],
    width: usize,
    height: usize,
    xyp: &[f32],
    argb_color: u32,
    brush_size: f32,
    opacity: f32,
    brush_id: i32,
    one_bit: bool,
    out_dirty: &mut [i32; 5],
) -> bool {
    let Some(total) = width.checked_mul(height) else {
        return false;
    };
    if total == 0 || target.len() < total || xyp.len() < 3 {
        return false;
    }

    let op = if one_bit { 1.0 } else { opacity.clamp(0.02, 1.0) };
    let sr = ((argb_color >> 16) & 0xFF) as f32;
    let sg = ((argb_color >> 8) & 0xFF) as f32;
    let sb = (argb_color & 0xFF) as f32;

    let max_scale = match brush_id {
        1 => 0.65, // Maru-Pen
        3 => 1.65, // Fude
        4 => 0.85, // Sketch Azul
        _ => 1.0,
    };
    let min_factor = match brush_id {
        0 => 0.12,
        1 => 0.08,
        2 => 0.45,
        3 => 0.18,
        _ => 0.52,
    };

    let mut min_x = width as i32;
    let mut min_y = height as i32;
    let mut max_x = -1i32;
    let mut max_y = -1i32;
    let mut any_dirty = false;

    let mut stamp_dab = |cx: f32, cy: f32, p: f32| {
        let diam = (brush_size * max_scale * p.clamp(min_factor, 1.6)).max(if one_bit { 1.0 } else { 0.8 });
        let rad = diam * 0.5;
        let aa_pad = if one_bit { 0.3 } else if brush_id == 4 { 1.4 } else { 1.1 };
        let outer = rad + aa_pad;

        let x0 = ((cx - outer).floor() as i32).max(0);
        let y0 = ((cy - outer).floor() as i32).max(0);
        let x1 = ((cx + outer).ceil() as i32).min(width as i32 - 1);
        let y1 = ((cy + outer).ceil() as i32).min(height as i32 - 1);
        if x0 > x1 || y0 > y1 {
            return;
        }

        min_x = min_x.min(x0);
        min_y = min_y.min(y0);
        max_x = max_x.max(x1);
        max_y = max_y.max(y1);
        any_dirty = true;

        for py in y0..=y1 {
            let dy = (py as f32 + 0.5) - cy;
            let row = py as usize * width;
            for px in x0..=x1 {
                let dx = (px as f32 + 0.5) - cx;
                let dist = (dx * dx + dy * dy).sqrt();
                let mut cov = if one_bit {
                    if dist <= rad { 1.0 } else { 0.0 }
                } else {
                    ((rad + 0.75 - dist) / 1.5).clamp(0.0, 1.0)
                };
                if cov <= 0.001 {
                    continue;
                }
                if !one_bit && brush_id == 4 {
                    // Graphite/pencil subtle grain for Non-Photo Blue Sketch
                    let grain = 0.62 + 0.38 * hash_to_unit(px as u32, py as u32, 0x9E37_79B9);
                    cov *= grain;
                } else if !one_bit && brush_id == 3 && dist > rad * 0.68 {
                    // Subtle Fude dry-brush bristle edge
                    let bristle = 0.5 + 0.5 * hash_to_unit(px as u32, py as u32, 0x517C_C1B7);
                    cov *= bristle;
                }

                let src_a = (cov * op).clamp(0.0, 1.0);
                if src_a <= 0.002 {
                    continue;
                }
                let idx = row + px as usize;
                let dst = target[idx];
                let da = ((dst >> 24) & 0xFF) as f32 / 255.0;
                let dr = ((dst >> 16) & 0xFF) as f32;
                let dg = ((dst >> 8) & 0xFF) as f32;
                let db = (dst & 0xFF) as f32;

                let inv_sa = 1.0 - src_a;
                let out_a = src_a + da * inv_sa;
                if out_a <= 1e-4 {
                    continue;
                }
                let out_r = ((sr * src_a + dr * da * inv_sa) / out_a).round().clamp(0.0, 255.0) as u32;
                let out_g = ((sg * src_a + dg * da * inv_sa) / out_a).round().clamp(0.0, 255.0) as u32;
                let out_b = ((sb * src_a + db * da * inv_sa) / out_a).round().clamp(0.0, 255.0) as u32;
                let out_ai = if one_bit {
                    255
                } else {
                    (out_a * 255.0).round().clamp(0.0, 255.0) as u32
                };
                target[idx] = (out_ai << 24) | (out_r << 16) | (out_g << 8) | out_b;
            }
        }
    };

    let pts_count = xyp.len() / 3;
    if pts_count == 1 {
        stamp_dab(xyp[0], xyp[1], xyp[2]);
    } else {
        for i in 1..pts_count {
            let a = [xyp[(i - 1) * 3], xyp[(i - 1) * 3 + 1], xyp[(i - 1) * 3 + 2]];
            let b = [xyp[i * 3], xyp[i * 3 + 1], xyp[i * 3 + 2]];
            let dist = ((b[0] - a[0]).powi(2) + (b[1] - a[1]).powi(2)).sqrt();
            let avg_rad = (brush_size * max_scale * ((a[2] + b[2]) * 0.5)).max(1.0);
            let spacing = (avg_rad * 0.22).clamp(0.65, 6.0);
            let steps = (dist / spacing).ceil().max(1.0) as usize;
            let capped_steps = steps.min(64);
            for s in 0..=capped_steps {
                let t = s as f32 / capped_steps as f32;
                stamp_dab(
                    a[0] + (b[0] - a[0]) * t,
                    a[1] + (b[1] - a[1]) * t,
                    a[2] + (b[2] - a[2]) * t,
                );
            }
        }
    }

    if any_dirty {
        out_dirty[0] = min_x;
        out_dirty[1] = min_y;
        out_dirty[2] = max_x;
        out_dirty[3] = max_y;
        out_dirty[4] = 1;
    } else {
        out_dirty[4] = 0;
    }
    any_dirty
}

#[inline]
fn lum_f32(r: f32, g: f32, b: f32) -> f32 {
    0.299 * r + 0.587 * g + 0.114 * b
}

#[inline]
fn set_lum(mut r: f32, mut g: f32, mut b: f32, l: f32) -> (f32, f32, f32) {
    let d = l - lum_f32(r, g, b);
    r += d;
    g += d;
    b += d;
    let cur_l = lum_f32(r, g, b);
    let min_c = r.min(g).min(b);
    let max_c = r.max(g).max(b);
    if min_c < 0.0 && (cur_l - min_c).abs() > 1e-5 {
        let k = cur_l / (cur_l - min_c);
        r = cur_l + (r - cur_l) * k;
        g = cur_l + (g - cur_l) * k;
        b = cur_l + (b - cur_l) * k;
    }
    if max_c > 1.0 && (max_c - cur_l).abs() > 1e-5 {
        let k = (1.0 - cur_l) / (max_c - cur_l);
        r = cur_l + (r - cur_l) * k;
        g = cur_l + (g - cur_l) * k;
        b = cur_l + (b - cur_l) * k;
    }
    (r.clamp(0.0, 1.0), g.clamp(0.0, 1.0), b.clamp(0.0, 1.0))
}

#[inline]
fn sat_f32(r: f32, g: f32, b: f32) -> f32 {
    r.max(g).max(b) - r.min(g).min(b)
}

#[inline]
fn set_sat(r: f32, g: f32, b: f32, s: f32) -> (f32, f32, f32) {
    let mut vals = [(0usize, r), (1usize, g), (2usize, b)];
    if vals[0].1 > vals[1].1 { vals.swap(0, 1); }
    if vals[1].1 > vals[2].1 { vals.swap(1, 2); }
    if vals[0].1 > vals[1].1 { vals.swap(0, 1); }
    let min_v = vals[0].1;
    let mid_v = vals[1].1;
    let max_v = vals[2].1;
    if max_v > min_v + 1e-5 {
        vals[1].1 = ((mid_v - min_v) * s) / (max_v - min_v);
        vals[2].1 = s;
    } else {
        vals[1].1 = 0.0;
        vals[2].1 = 0.0;
    }
    vals[0].1 = 0.0;
    let mut out = [0.0f32; 3];
    for (idx, val) in vals {
        out[idx] = val.clamp(0.0, 1.0);
    }
    (out[0], out[1], out[2])
}

#[inline]
fn blend_channel(b: f32, s: f32, blend_id: i32) -> f32 {
    match blend_id {
        0 => s,                                                                 // Normal
        1 => b.min(s),                                                          // Darken
        2 => b * s,                                                             // Multiply
        3 => if s <= 1e-4 { 0.0 } else { (1.0 - (1.0 - b) / s).clamp(0.0, 1.0) }, // Color Burn
        4 => (b + s - 1.0).clamp(0.0, 1.0),                                     // Linear Burn
        5 => (b - s).clamp(0.0, 1.0),                                           // Subtract
        6 => b.max(s),                                                          // Lighten
        7 => 1.0 - (1.0 - b) * (1.0 - s),                                       // Screen
        8 => if s >= 0.9999 { 1.0 } else { (b / (1.0 - s)).clamp(0.0, 1.0) },   // Color Dodge
        9 => if s >= 0.9999 { 1.0 } else { (b / (1.0 - s) * 1.12).clamp(0.0, 1.0) }, // Glow Dodge
        10 => (b + s).clamp(0.0, 1.0),                                          // Add
        11 => (b + s * 1.15).clamp(0.0, 1.0),                                   // Add (Glow)
        12 => if b < 0.5 { 2.0 * b * s } else { 1.0 - 2.0 * (1.0 - b) * (1.0 - s) }, // Overlay
        13 => {                                                                 // Soft Light
            if s <= 0.5 {
                b - (1.0 - 2.0 * s) * b * (1.0 - b)
            } else {
                let d = if b <= 0.25 { ((16.0 * b - 12.0) * b + 4.0) * b } else { b.sqrt() };
                b + (2.0 * s - 1.0) * (d - b)
            }
        }
        14 => if s < 0.5 { 2.0 * b * s } else { 1.0 - 2.0 * (1.0 - b) * (1.0 - s) }, // Hard Light
        15 => (b - s).abs(),                                                    // Difference
        16 => {                                                                 // Vivid Light
            if s <= 0.5 {
                let s2 = (2.0 * s).max(1e-4);
                (1.0 - (1.0 - b) / s2).clamp(0.0, 1.0)
            } else {
                let denom = (2.0 * (1.0 - s)).max(1e-4);
                (b / denom).clamp(0.0, 1.0)
            }
        }
        17 => (b + 2.0 * s - 1.0).clamp(0.0, 1.0),                              // Linear Light
        18 => {                                                                 // Pin Light
            if s < 0.5 { b.min(2.0 * s) } else { b.max(2.0 * s - 1.0) }
        }
        19 => if b + s >= 1.0 { 1.0 } else { 0.0 },                             // Hard Mix
        20 => b + s - 2.0 * b * s,                                              // Exclusion
        21 => if s <= 1e-4 { 1.0 } else { (b / s).clamp(0.0, 1.0) },            // Divide
        _ => s,
    }
}

/// Composites `src` over `dst` in-place using all 26 Clip Studio Paint blend modes (`0..=25`),
/// scaling source alpha by `layer_alpha` and optionally clipping alpha against `mask_below` (KVM MASK).
pub fn compose_manga_layer_argb(
    dst: &mut [u32],
    src: &[u32],
    blend_id: i32,
    layer_alpha: f32,
    mask_below: Option<&[u32]>,
) {
    let len = dst.len().min(src.len());
    let la = layer_alpha.clamp(0.0, 1.0);
    if la <= 0.001 || len == 0 {
        return;
    }

    for i in 0..len {
        let spx = src[i];
        let mut sa = (((spx >> 24) & 0xFF) as f32 / 255.0) * la;
        if let Some(mask) = mask_below {
            if i < mask.len() {
                let ma = ((mask[i] >> 24) & 0xFF) as f32 / 255.0;
                sa *= ma;
            }
        }
        if sa <= 0.001 {
            continue;
        }
        let dpx = dst[i];
        let da = ((dpx >> 24) & 0xFF) as f32 / 255.0;

        let sr = ((spx >> 16) & 0xFF) as f32 / 255.0;
        let sg = ((spx >> 8) & 0xFF) as f32 / 255.0;
        let sb = (spx & 0xFF) as f32 / 255.0;

        let dr = ((dpx >> 16) & 0xFF) as f32 / 255.0;
        let dg = ((dpx >> 8) & 0xFF) as f32 / 255.0;
        let db = (dpx & 0xFF) as f32 / 255.0;

        let (br, bg, bb) = match blend_id {
            22 => {
                // Hue
                let (r1, g1, b1) = set_sat(sr, sg, sb, sat_f32(dr, dg, db));
                set_lum(r1, g1, b1, lum_f32(dr, dg, db))
            }
            23 => {
                // Saturation
                let (r1, g1, b1) = set_sat(dr, dg, db, sat_f32(sr, sg, sb));
                set_lum(r1, g1, b1, lum_f32(dr, dg, db))
            }
            24 => {
                // Color
                set_lum(sr, sg, sb, lum_f32(dr, dg, db))
            }
            25 => {
                // Luminosity
                set_lum(dr, dg, db, lum_f32(sr, sg, sb))
            }
            _ => (
                blend_channel(dr, sr, blend_id),
                blend_channel(dg, sg, blend_id),
                blend_channel(db, sb, blend_id),
            ),
        };

        // Standard Porter-Duff SrcOver with blended RGB weighted by destination alpha
        let out_a = sa + da * (1.0 - sa);
        if out_a <= 1e-4 {
            dst[i] = 0;
            continue;
        }
        let cr = ((1.0 - da) * sr + da * br) * sa + dr * da * (1.0 - sa);
        let cg = ((1.0 - da) * sg + da * bg) * sa + dg * da * (1.0 - sa);
        let cb = ((1.0 - da) * sb + da * bb) * sa + db * da * (1.0 - sa);

        let oi = (out_a * 255.0).round().clamp(0.0, 255.0) as u32;
        let or = ((cr / out_a) * 255.0).round().clamp(0.0, 255.0) as u32;
        let og = ((cg / out_a) * 255.0).round().clamp(0.0, 255.0) as u32;
        let ob = ((cb / out_a) * 255.0).round().clamp(0.0, 255.0) as u32;
        dst[i] = (oi << 24) | (or << 16) | (og << 8) | ob;
    }
}

#[inline]
fn rgb_to_hsl(r: f32, g: f32, b: f32) -> (f32, f32, f32) {
    let max = r.max(g).max(b);
    let min = r.min(g).min(b);
    let l = (max + min) * 0.5;
    let d = max - min;
    if d <= 1e-5 {
        return (0.0, 0.0, l);
    }
    let s = if l > 0.5 { d / (2.0 - max - min) } else { d / (max + min) };
    let mut h = if (max - r).abs() < 1e-5 {
        (g - b) / d + if g < b { 6.0 } else { 0.0 }
    } else if (max - g).abs() < 1e-5 {
        (b - r) / d + 2.0
    } else {
        (r - g) / d + 4.0
    };
    h /= 6.0;
    (h, s, l)
}

#[inline]
fn hue_to_rgb(p: f32, q: f32, mut t: f32) -> f32 {
    if t < 0.0 { t += 1.0; }
    if t > 1.0 { t -= 1.0; }
    if t < 1.0 / 6.0 { return p + (q - p) * 6.0 * t; }
    if t < 0.5 { return q; }
    if t < 2.0 / 3.0 { return p + (q - p) * (2.0 / 3.0 - t) * 6.0; }
    p
}

#[inline]
fn hsl_to_rgb(h: f32, s: f32, l: f32) -> (f32, f32, f32) {
    if s <= 1e-5 {
        return (l, l, l);
    }
    let q = if l < 0.5 { l * (1.0 + s) } else { l + s - l * s };
    let p = 2.0 * l - q;
    (
        hue_to_rgb(p, q, h + 1.0 / 3.0),
        hue_to_rgb(p, q, h),
        hue_to_rgb(p, q, h - 1.0 / 3.0),
    )
}

/// Applies HSL tonal adjustment (`hue_deg` -180..+180, `sat_delta` -100..+100, `lum_delta` -100..+100)
/// and separable premultiplied Gaussian blur (`blur_radius` > 0.25 px) in-place.
pub fn apply_hsl_and_blur_argb(
    pixels: &mut [u32],
    width: usize,
    height: usize,
    hue_deg: f32,
    sat_delta: f32,
    lum_delta: f32,
    blur_radius: f32,
) {
    let Some(total) = width.checked_mul(height) else {
        return;
    };
    if total == 0 || pixels.len() < total {
        return;
    }

    let has_hsl = hue_deg.abs() > 0.5 || sat_delta.abs() > 0.5 || lum_delta.abs() > 0.5;
    if has_hsl {
        let h_shift = hue_deg / 360.0;
        let s_shift = sat_delta / 100.0;
        let l_shift = lum_delta / 100.0;
        for px in pixels[..total].iter_mut() {
            let a = (*px >> 24) & 0xFF;
            if a == 0 {
                continue;
            }
            let r = ((*px >> 16) & 0xFF) as f32 / 255.0;
            let g = ((*px >> 8) & 0xFF) as f32 / 255.0;
            let b = (*px & 0xFF) as f32 / 255.0;
            let (h, s, l) = rgb_to_hsl(r, g, b);
            let nh = (h + h_shift).rem_euclid(1.0);
            let ns = (s + s_shift).clamp(0.0, 1.0);
            let nl = (l + l_shift * 0.5).clamp(0.0, 1.0);
            let (nr, ng, nb) = hsl_to_rgb(nh, ns, nl);
            let ri = (nr * 255.0).round().clamp(0.0, 255.0) as u32;
            let gi = (ng * 255.0).round().clamp(0.0, 255.0) as u32;
            let bi = (nb * 255.0).round().clamp(0.0, 255.0) as u32;
            *px = (a << 24) | (ri << 16) | (gi << 8) | bi;
        }
    }

    let rad = blur_radius.clamp(0.0, 32.0).round() as usize;
    if rad == 0 {
        return;
    }

    MANGA_SCRATCH.with(|cell| {
        let Ok(mut scratch) = cell.try_borrow_mut() else {
            return;
        };
        let MangaScratchBuffers { blur_tmp, kernel, .. } = &mut *scratch;
        kernel.clear();
        let sigma = (rad as f32 * 0.5).max(0.8);
        let two_s2 = 2.0 * sigma * sigma;
        let mut ksum = 0.0f32;
        for d in -(rad as isize)..=(rad as isize) {
            let v = (-(d * d) as f32 / two_s2).exp();
            kernel.push(v);
            ksum += v;
        }
        for v in kernel.iter_mut() {
            *v /= ksum.max(1e-6);
        }

        blur_tmp.resize(total, [0.0; 4]);
        let r_i = rad as isize;

        // Horizontal pass (premultiplied RGBA)
        for y in 0..height {
            let row = y * width;
            for x in 0..width {
                let mut ar = 0.0f32;
                let mut ag = 0.0f32;
                let mut ab = 0.0f32;
                let mut aa = 0.0f32;
                for (k_idx, d) in (-r_i..=r_i).enumerate() {
                    let sx = (x as isize + d).clamp(0, width as isize - 1) as usize;
                    let px = pixels[row + sx];
                    let a = ((px >> 24) & 0xFF) as f32 / 255.0;
                    let w = kernel[k_idx];
                    aa += a * w;
                    ar += (((px >> 16) & 0xFF) as f32 * a) * w;
                    ag += (((px >> 8) & 0xFF) as f32 * a) * w;
                    ab += ((px & 0xFF) as f32 * a) * w;
                }
                blur_tmp[row + x] = [ar, ag, ab, aa];
            }
        }

        // Vertical pass & unpremultiply
        for y in 0..height {
            let row = y * width;
            for x in 0..width {
                let mut ar = 0.0f32;
                let mut ag = 0.0f32;
                let mut ab = 0.0f32;
                let mut aa = 0.0f32;
                for (k_idx, d) in (-r_i..=r_i).enumerate() {
                    let sy = (y as isize + d).clamp(0, height as isize - 1) as usize;
                    let sample = blur_tmp[sy * width + x];
                    let w = kernel[k_idx];
                    ar += sample[0] * w;
                    ag += sample[1] * w;
                    ab += sample[2] * w;
                    aa += sample[3] * w;
                }
                if aa <= 1e-4 {
                    pixels[row + x] = 0;
                } else {
                    let ai = (aa * 255.0).round().clamp(0.0, 255.0) as u32;
                    let ri = (ar / aa).round().clamp(0.0, 255.0) as u32;
                    let gi = (ag / aa).round().clamp(0.0, 255.0) as u32;
                    let bi = (ab / aa).round().clamp(0.0, 255.0) as u32;
                    pixels[row + x] = (ai << 24) | (ri << 16) | (gi << 8) | bi;
                }
            }
        }
    });
}

/// Procedural screentone & hatching generator (`pattern_kind`: 0=DOTS, 1=LINES, 2=HALFTONE_GRADIENT, 3=CROSS_HATCH).
pub fn generate_screentone_pattern_argb(
    out: &mut [u32],
    width: usize,
    height: usize,
    pattern_kind: i32,
    density: f32,
    angle_deg: f32,
    spacing_px: f32,
    intensity: f32,
    ink_argb: u32,
    one_bit: bool,
) -> bool {
    let Some(total) = width.checked_mul(height) else {
        return false;
    };
    if total == 0 || out.len() < total {
        return false;
    }

    let rad = angle_deg.to_radians();
    let cos_a = rad.cos();
    let sin_a = rad.sin();
    let spacing = spacing_px.clamp(3.0, 48.0);
    let dens = density.clamp(0.05, 0.95);
    let inten = intensity.clamp(0.05, 1.0);
    let ink_rgb = ink_argb & 0x00FF_FFFF;
    let ink_a = (((ink_argb >> 24) & 0xFF) as f32 / 255.0).max(0.01);

    for y in 0..height {
        let fy = y as f32 + 0.5;
        let row = y * width;
        for x in 0..width {
            let fx = x as f32 + 0.5;
            let rx = fx * cos_a + fy * sin_a;
            let ry = -fx * sin_a + fy * cos_a;

            let mut cov = match pattern_kind {
                1 => {
                    // Parallel hatching lines
                    let dist = ((ry / spacing).fract().abs() - 0.5).abs() * spacing;
                    let half_w = (spacing * 0.42 * dens).max(0.45);
                    if one_bit {
                        if dist <= half_w { 1.0 } else { 0.0 }
                    } else {
                        (half_w + 0.75 - dist).clamp(0.0, 1.0)
                    }
                }
                2 => {
                    // Halftone gradient modulated smoothly top->bottom
                    let grad_t = (1.0 - (fy / height.max(1) as f32)).clamp(0.08, 1.0);
                    let gx = (rx / spacing).fract();
                    let gy = (ry / spacing).fract();
                    let ux = (if gx < 0.0 { gx + 1.0 } else { gx }) - 0.5;
                    let uy = (if gy < 0.0 { gy + 1.0 } else { gy }) - 0.5;
                    let d = (ux * ux + uy * uy).sqrt() * spacing;
                    let radius = (spacing * 0.48 * dens * grad_t).max(0.35);
                    if one_bit {
                        if d <= radius { 1.0 } else { 0.0 }
                    } else {
                        (radius + 0.75 - d).clamp(0.0, 1.0)
                    }
                }
                3 => {
                    // Cross hatch (orthogonal line grids)
                    let d1 = ((ry / spacing).fract().abs() - 0.5).abs() * spacing;
                    let d2 = ((rx / spacing).fract().abs() - 0.5).abs() * spacing;
                    let half_w = (spacing * 0.28 * dens).max(0.4);
                    let d = d1.min(d2);
                    if one_bit {
                        if d <= half_w { 1.0 } else { 0.0 }
                    } else {
                        (half_w + 0.75 - d).clamp(0.0, 1.0)
                    }
                }
                _ => {
                    // Classic screentone dot screen
                    let gx = (rx / spacing).fract();
                    let gy = (ry / spacing).fract();
                    let ux = (if gx < 0.0 { gx + 1.0 } else { gx }) - 0.5;
                    let uy = (if gy < 0.0 { gy + 1.0 } else { gy }) - 0.5;
                    let d = (ux * ux + uy * uy).sqrt() * spacing;
                    let radius = (spacing * 0.46 * dens).max(0.4);
                    if one_bit {
                        if d <= radius { 1.0 } else { 0.0 }
                    } else {
                        (radius + 0.75 - d).clamp(0.0, 1.0)
                    }
                }
            };

            cov *= inten * ink_a;
            let a_u8 = if one_bit {
                if cov >= 0.45 { 255 } else { 0 }
            } else {
                (cov * 255.0).round().clamp(0.0, 255.0) as u32
            };
            out[row + x] = if a_u8 == 0 { 0 } else { (a_u8 << 24) | ink_rgb };
        }
    }
    true
}

/// Parametric speed lines (parallel) & focus lines (radial tapered quads).
/// Returns flat quad vertices `[x0, y0, x1, y1, x2, y2, x3, y3, ...]`.
pub fn generate_speed_or_focus_lines(
    is_radial: bool,
    cx: f32,
    cy: f32,
    x0: f32,
    y0: f32,
    x1: f32,
    y1: f32,
    inner_r: f32,
    outer_r: f32,
    count: i32,
    thickness: f32,
    intensity: f32,
    seed: i32,
) -> Vec<f32> {
    let n = count.clamp(4, 240) as usize;
    let thick = thickness.clamp(0.5, 24.0);
    let inten = intensity.clamp(0.1, 1.0);
    let mut rng = (seed as u32).wrapping_mul(1664525).wrapping_add(1013904223);
    let mut next_rand = || -> f32 {
        rng = rng.wrapping_mul(1664525).wrapping_add(1013904223);
        ((rng >> 8) as f32) / 16777216.0
    };

    let mut quads = Vec::with_capacity(n * 8);
    if is_radial {
        let ir = inner_r.max(8.0);
        let or = outer_r.max(ir + 16.0);
        let tau = std::f32::consts::PI * 2.0;
        for i in 0..n {
            let jitter = (next_rand() - 0.5) * (tau / n as f32) * 0.65;
            let theta = (i as f32 / n as f32) * tau + jitter;
            let r_in = ir * (0.85 + next_rand() * 0.38 * (1.2 - inten * 0.5));
            let r_out = or;
            let half_base = thick * (0.35 + next_rand() * 0.9 * inten);
            let half_tip = (thick * 0.08).max(0.25);

            let cos_t = theta.cos();
            let sin_t = theta.sin();
            let nx = -sin_t;
            let ny = cos_t;

            let p0x = cx + cos_t * r_out - nx * half_base;
            let p0y = cy + sin_t * r_out - ny * half_base;
            let p1x = cx + cos_t * r_out + nx * half_base;
            let p1y = cy + sin_t * r_out + ny * half_base;
            let p2x = cx + cos_t * r_in + nx * half_tip;
            let p2y = cy + sin_t * r_in + ny * half_tip;
            let p3x = cx + cos_t * r_in - nx * half_tip;
            let p3y = cy + sin_t * r_in - ny * half_tip;

            quads.extend_from_slice(&[p0x, p0y, p1x, p1y, p2x, p2y, p3x, p3y]);
        }
    } else {
        let dx = x1 - x0;
        let dy = y1 - y0;
        let len = (dx * dx + dy * dy).sqrt().max(1.0);
        let ux = dx / len;
        let uy = dy / len;
        let nx = -uy;
        let ny = ux;
        let span = len * 0.85;
        let mid_x = (x0 + x1) * 0.5;
        let mid_y = (y0 + y1) * 0.5;
        for i in 0..n {
            let t = (i as f32 / (n - 1).max(1) as f32) - 0.5;
            let offset = t * span + (next_rand() - 0.5) * 6.0;
            let start_shift = (next_rand() - 0.5) * len * 0.25;
            let seg_len = len * (0.45 + next_rand() * 0.55 * inten);
            let hw = thick * (0.35 + next_rand() * 0.75);

            let sx = mid_x + nx * offset - ux * (seg_len * 0.5 - start_shift);
            let sy = mid_y + ny * offset - uy * (seg_len * 0.5 - start_shift);
            let ex = sx + ux * seg_len;
            let ey = sy + uy * seg_len;

            quads.extend_from_slice(&[
                sx - nx * hw, sy - ny * hw,
                sx + nx * hw, sy + ny * hw,
                ex + nx * (hw * 0.25), ey + ny * (hw * 0.25),
                ex - nx * (hw * 0.25), ey - ny * (hw * 0.25),
            ]);
        }
    }
    quads
}

fn clip_polygon_half_plane(poly: &[[f32; 2]], ax: f32, ay: f32, bx: f32, by: f32, keep_left: bool) -> Vec<[f32; 2]> {
    if poly.is_empty() {
        return Vec::new();
    }
    let dx = bx - ax;
    let dy = by - ay;
    let side = |px: f32, py: f32| -> f32 {
        let cross = dx * (py - ay) - dy * (px - ax);
        if keep_left { cross } else { -cross }
    };
    let mut out = Vec::with_capacity(poly.len() + 2);
    let mut prev = poly[poly.len() - 1];
    let mut prev_s = side(prev[0], prev[1]);
    for &curr in poly {
        let curr_s = side(curr[0], curr[1]);
        if curr_s >= 0.0 {
            if prev_s < 0.0 {
                let denom = prev_s - curr_s;
                let t = if denom.abs() > 1e-6 { prev_s / denom } else { 0.5 }.clamp(0.0, 1.0);
                out.push([prev[0] + (curr[0] - prev[0]) * t, prev[1] + (curr[1] - prev[1]) * t]);
            }
            out.push(curr);
        } else if prev_s >= 0.0 {
            let denom = prev_s - curr_s;
            let t = if denom.abs() > 1e-6 { prev_s / denom } else { 0.5 }.clamp(0.0, 1.0);
            out.push([prev[0] + (curr[0] - prev[0]) * t, prev[1] + (curr[1] - prev[1]) * t]);
        }
        prev = curr;
        prev_s = curr_s;
    }
    out
}

/// Sutherland-Hodgman polygon slicer for Koma panels with automatic gutter gap.
/// Returns `[countA, ax0, ay0, ..., countB, bx0, by0, ...]`.
pub fn split_koma_panel_polygon(
    poly_xy: &[f32],
    x1: f32,
    y1: f32,
    x2: f32,
    y2: f32,
    gutter_px: f32,
) -> Vec<f32> {
    if poly_xy.len() < 6 {
        return Vec::new();
    }
    let dx = x2 - x1;
    let dy = y2 - y1;
    let len = (dx * dx + dy * dy).sqrt();
    if len < 2.0 {
        return Vec::new();
    }
    let nx = -dy / len;
    let ny = dx / len;
    let half_gap = gutter_px.clamp(0.0, 0.12) * 0.5;

    let mut poly = Vec::with_capacity(poly_xy.len() / 2);
    for c in poly_xy.chunks_exact(2) {
        poly.push([c[0], c[1]]);
    }

    let poly_a = clip_polygon_half_plane(
        &poly,
        x1 + nx * half_gap, y1 + ny * half_gap,
        x2 + nx * half_gap, y2 + ny * half_gap,
        true,
    );
    let poly_b = clip_polygon_half_plane(
        &poly,
        x1 - nx * half_gap, y1 - ny * half_gap,
        x2 - nx * half_gap, y2 - ny * half_gap,
        false,
    );

    if poly_a.len() < 3 || poly_b.len() < 3 {
        return Vec::new();
    }

    let mut result = Vec::with_capacity(2 + (poly_a.len() + poly_b.len()) * 2);
    result.push(poly_a.len() as f32);
    for p in poly_a {
        result.push(p[0]);
        result.push(p[1]);
    }
    result.push(poly_b.len() as f32);
    for p in poly_b {
        result.push(p[0]);
        result.push(p[1]);
    }
    result
}

