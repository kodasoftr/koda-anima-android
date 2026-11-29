use rayon::prelude::*;

#[inline]
fn luma(argb: u32) -> f32 {
    let r = ((argb >> 16) & 0xFF) as f32;
    let g = ((argb >> 8) & 0xFF) as f32;
    let b = (argb & 0xFF) as f32;
    0.299 * r + 0.587 * g + 0.114 * b
}

#[inline]
fn lerp_argb(c0: u32, c1: u32, t: f32) -> u32 {
    let inv = 1.0 - t;
    let a = (((c0 >> 24) & 0xFF) as f32 * inv + ((c1 >> 24) & 0xFF) as f32 * t).round() as u32;
    let r = (((c0 >> 16) & 0xFF) as f32 * inv + ((c1 >> 16) & 0xFF) as f32 * t).round() as u32;
    let g = (((c0 >> 8) & 0xFF) as f32 * inv + ((c1 >> 8) & 0xFF) as f32 * t).round() as u32;
    let b = ((c0 & 0xFF) as f32 * inv + (c1 & 0xFF) as f32 * t).round() as u32;
    (a.min(255) << 24) | (r.min(255) << 16) | (g.min(255) << 8) | b.min(255)
}

/// Applies QLV Anti-Aliasing (0=None, 1=FXAA, 2=SMAA, 3=TAA) across ARGB rows in parallel.
pub fn apply_aa_argb(
    src: &[u32],
    prev: Option<&[u32]>,
    w: usize,
    h: usize,
    mode_id: i32,
) -> Vec<u32> {
    if mode_id == 0 || w < 3 || h < 3 {
        return src.to_vec();
    }
    let threshold = if mode_id == 2 { 14.0f32 } else { 20.0f32 };
    let blend_cap = if mode_id == 2 { 0.65f32 } else { 0.52f32 };
    let mut out = vec![0u32; w * h];

    out.par_chunks_mut(w).enumerate().for_each(|(y, row)| {
        for x in 0..w {
            let idx = y * w + x;
            let c = src[idx];
            if x == 0 || y == 0 || x + 1 == w || y + 1 == h {
                row[x] = c;
                continue;
            }
            let lc = luma(c);
            let ln = luma(src[(y - 1) * w + x]);
            let ls = luma(src[(y + 1) * w + x]);
            let lw = luma(src[y * w + x - 1]);
            let le = luma(src[y * w + x + 1]);
            let lmin = lc.min(ln.min(ls).min(lw.min(le)));
            let lmax = lc.max(ln.max(ls).max(lw.max(le)));
            let range = lmax - lmin;

            let mut filtered = if range >= threshold {
                let horiz = (lw - le).abs();
                let vert = (ln - ls).abs();
                let neighbor = if horiz >= vert {
                    lerp_argb(src[(y - 1) * w + x], src[(y + 1) * w + x], 0.5)
                } else {
                    lerp_argb(src[y * w + x - 1], src[y * w + x + 1], 0.5)
                };
                let t = ((range - threshold) / 140.0).clamp(0.0, blend_cap);
                lerp_argb(c, neighbor, t)
            } else {
                c
            };

            if mode_id == 3 {
                if let Some(p) = prev {
                    if p.len() == src.len() {
                        filtered = lerp_argb(filtered, p[idx], 0.25);
                    }
                }
            }
            row[x] = filtered;
        }
    });
    out
}

pub fn blend_motion_compensated(prev: &[u32], next: &[u32], w: usize, h: usize, alpha: f32) -> Vec<u32> {
    let len = w * h;
    let mut out = vec![0u32; len];
    out.par_iter_mut().enumerate().for_each(|(i, dst)| {
        *dst = lerp_argb(prev[i], next[i], alpha);
    });
    out
}
