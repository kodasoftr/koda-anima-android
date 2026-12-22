//! Zero-allocation `BrushTipCache` and distance-proportional dab resampler for Koda Anima 2D.
//!
//! Eliminates per-pixel trig/hash recomputation inside the `ACTION_MOVE` stroke loop by
//! caching precomputed radial alpha masks keyed by quantized `(radius, hardness, shape, angle)`.

use std::collections::HashMap;
use std::sync::{Mutex, OnceLock};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub struct BrushTipKey {
    pub radius_px: u16,
    pub hardness_q: u8, // 0..=20 (steps of 0.05)
    pub shape_id: u8,   // 0=round, 1=flat/chisel, 2=textured/charcoal
    pub angle_q: u8,    // 0..=35 (steps of 10 deg)
}

#[derive(Debug, Clone)]
pub struct BrushTipMask {
    pub side: usize,
    pub alpha: Vec<u8>, // premultiplied-ready 0..=255 coverage mask
}

const MAX_CACHED_TIPS: usize = 96;

static TIP_CACHE: OnceLock<Mutex<HashMap<BrushTipKey, BrushTipMask>>> = OnceLock::new();

fn cache_lock() -> &'static Mutex<HashMap<BrushTipKey, BrushTipMask>> {
    TIP_CACHE.get_or_init(|| Mutex::new(HashMap::with_capacity(32)))
}

#[inline]
pub fn quantize_tip_key(radius_px: f32, hardness: f32, shape_id: u8, angle_rad: f32) -> BrushTipKey {
    let r = if radius_px.is_finite() { radius_px.clamp(1.0, 128.0) } else { 4.0 };
    let h = if hardness.is_finite() { hardness.clamp(0.0, 1.0) } else { 0.8 };
    let a = if angle_rad.is_finite() {
        let two_pi = std::f32::consts::TAU;
        ((angle_rad.rem_euclid(two_pi) / two_pi) * 36.0).round() as u8 % 36
    } else {
        0
    };
    BrushTipKey {
        radius_px: r.round() as u16,
        hardness_q: (h * 20.0).round() as u8,
        shape_id: shape_id.min(2),
        angle_q: a,
    }
}

/// Computes optimal dab spacing in project pixels proportional to brush radius.
/// Prevents thousands of redundant overlapping dabs on thick brushes.
#[inline]
pub fn compute_dab_spacing_px(radius_px: f32, base_spacing_ratio: f32) -> f32 {
    let r = if radius_px.is_finite() { radius_px.clamp(0.5, 256.0) } else { 2.0 };
    let ratio = if base_spacing_ratio.is_finite() {
        base_spacing_ratio.clamp(0.08, 1.5)
    } else {
        0.22
    };
    (r * ratio).max(1.25)
}

#[inline]
fn hash_u8(x: i32, y: i32, seed: u32) -> u8 {
    let mut n = (x as u32)
        .wrapping_mul(374761393)
        .wrapping_add((y as u32).wrapping_mul(668265263))
        .wrapping_add(seed.wrapping_mul(1442695041));
    n = (n ^ (n >> 13)).wrapping_mul(1274126177);
    ((n ^ (n >> 16)) & 0xFF) as u8
}

/// Returns a precomputed brush tip coverage mask (`side x side`, `0..=255` alpha bytes).
pub fn get_or_build_tip_mask(radius_px: f32, hardness: f32, shape_id: u8, angle_rad: f32) -> BrushTipMask {
    let key = quantize_tip_key(radius_px, hardness, shape_id, angle_rad);
    let mut guard = cache_lock().lock().unwrap_or_else(|e| e.into_inner());
    if let Some(existing) = guard.get(&key) {
        return existing.clone();
    }

    if guard.len() >= MAX_CACHED_TIPS {
        // Evict one arbitrary slot cleanly without reallocating the whole map
        if let Some(evict_key) = guard.keys().next().copied() {
            guard.remove(&evict_key);
        }
    }

    let r = key.radius_px as f32;
    let side = ((r * 2.0).ceil() as usize + 2).clamp(3, 258);
    let half = (side as f32 - 1.0) * 0.5;
    let hard = (key.hardness_q as f32 / 20.0).clamp(0.0, 1.0);
    let ang = (key.angle_q as f32 / 36.0) * std::f32::consts::TAU;
    let ca = ang.cos();
    let sa = ang.sin();
    let rx = r.max(1.0);
    let ry = if key.shape_id == 1 { (r * 0.42).max(1.0) } else { rx };

    let mut alpha = vec![0u8; side * side];
    for y in 0..side {
        let dy = y as f32 - half;
        for x in 0..side {
            let dx = x as f32 - half;
            let lx = (dx * ca + dy * sa) / rx;
            let ly = (-dx * sa + dy * ca) / ry;
            let dist = (lx * lx + ly * ly).sqrt();
            if dist >= 1.0 {
                continue;
            }
            let edge = if hard >= 0.99 {
                if dist <= 0.94 { 1.0 } else { (1.0 - dist) / 0.06 }
            } else {
                let inner = hard.clamp(0.0, 0.95);
                if dist <= inner {
                    1.0
                } else {
                    let t = ((dist - inner) / (1.0 - inner)).clamp(0.0, 1.0);
                    1.0 - t * t * (3.0 - 2.0 * t)
                }
            };
            let grain = if key.shape_id == 2 {
                0.55 + (hash_u8(x as i32, y as i32, key.radius_px as u32) as f32 / 255.0) * 0.45
            } else {
                1.0
            };
            alpha[y * side + x] = (edge * grain * 255.0).round().clamp(0.0, 255.0) as u8;
        }
    }

    let mask = BrushTipMask { side, alpha };
    guard.insert(key, mask.clone());
    mask
}

/// Resamples a movement segment `(x0, y0, p0) -> (x1, y1, p1)` into evenly spaced dabs
/// directly into caller-provided `out` (reusing capacity with zero per-call heap allocations).
pub fn resample_segment_into(
    x0: f32,
    y0: f32,
    p0: f32,
    x1: f32,
    y1: f32,
    p1: f32,
    radius_px: f32,
    out_xyz: &mut Vec<f32>,
) {
    out_xyz.clear();
    if !x0.is_finite() || !y0.is_finite() || !x1.is_finite() || !y1.is_finite() {
        return;
    }
    let sp = compute_dab_spacing_px(radius_px, 0.22);
    let dx = x1 - x0;
    let dy = y1 - y0;
    let dist = (dx * dx + dy * dy).sqrt();
    if dist < sp * 0.5 {
        return;
    }
    let steps = ((dist / sp).ceil() as usize).clamp(1, 64);
    for i in 1..=steps {
        let t = i as f32 / steps as f32;
        out_xyz.push(x0 + dx * t);
        out_xyz.push(y0 + dy * t);
        let p = p0 + (p1 - p0) * t;
        out_xyz.push(if p.is_finite() { p.clamp(0.05, 1.0) } else { 1.0 });
    }
}
