use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, Serialize, Deserialize)]
pub struct GradientStop {
    pub pos: f32,
    pub argb: u32,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum GlobalGradientKind {
    Linear,
    Radial,
    Sweep,
}

impl GlobalGradientKind {
    pub fn from_str_lossy(raw: &str) -> Self {
        match raw.trim().to_ascii_uppercase().as_str() {
            "RADIAL" => GlobalGradientKind::Radial,
            "SWEEP" | "CONIC" => GlobalGradientKind::Sweep,
            _ => GlobalGradientKind::Linear,
        }
    }
}

/// Evaluates gradient stops smoothly at a normalized parameter `t` in `[0.0, 1.0]`.
#[inline]
pub fn sample_gradient_stops(stops: &[GradientStop], t: f32) -> u32 {
    if stops.is_empty() {
        return 0xFF00D2FF;
    }
    let Some(first) = stops.first() else {
        return 0xFF00D2FF;
    };
    let Some(last) = stops.last() else {
        return first.argb;
    };
    let tc = t.clamp(0.0, 1.0);
    if tc <= first.pos {
        return first.argb;
    }
    if tc >= last.pos {
        return last.argb;
    }
    for win in stops.windows(2) {
        let a = win[0];
        let b = win[1];
        if tc <= b.pos {
            let span = (b.pos - a.pos).max(1e-5);
            let u = ((tc - a.pos) / span).clamp(0.0, 1.0);
            return lerp_argb(a.argb, b.argb, u);
        }
    }
    last.argb
}

#[inline(always)]
pub fn lerp_argb(c0: u32, c1: u32, t: f32) -> u32 {
    let a0 = ((c0 >> 24) & 0xFF) as f32;
    let r0 = ((c0 >> 16) & 0xFF) as f32;
    let g0 = ((c0 >> 8) & 0xFF) as f32;
    let b0 = (c0 & 0xFF) as f32;

    let a1 = ((c1 >> 24) & 0xFF) as f32;
    let r1 = ((c1 >> 16) & 0xFF) as f32;
    let g1 = ((c1 >> 8) & 0xFF) as f32;
    let b1 = (c1 & 0xFF) as f32;

    let a = (a0 + (a1 - a0) * t).round().clamp(0.0, 255.0) as u32;
    let r = (r0 + (r1 - r0) * t).round().clamp(0.0, 255.0) as u32;
    let g = (g0 + (g1 - g0) * t).round().clamp(0.0, 255.0) as u32;
    let b = (b0 + (b1 - b0) * t).round().clamp(0.0, 255.0) as u32;
    (a << 24) | (r << 16) | (g << 8) | b
}

/// Evaluates a gradient pixel strictly in **Global World Canvas Coordinates** `(world_x, world_y)`
/// against the fill's global bounding box `(min_x..max_x, min_y..max_y)`, guaranteeing zero seams across 256x256 chunks.
#[inline]
pub fn evaluate_world_gradient_pixel(
    world_x: f32,
    world_y: f32,
    min_x: f32,
    min_y: f32,
    max_x: f32,
    max_y: f32,
    angle_deg: f32,
    kind: GlobalGradientKind,
    stops: &[GradientStop],
    alpha_mul: f32,
) -> u32 {
    let w = (max_x - min_x).max(2.0);
    let h = (max_y - min_y).max(2.0);
    let cx = (min_x + max_x) * 0.5;
    let cy = (min_y + max_y) * 0.5;

    let t = match kind {
        GlobalGradientKind::Radial => {
            let rad = (w.max(h) * 0.55).max(1.0);
            let dx = world_x - cx;
            let dy = world_y - cy;
            ((dx * dx + dy * dy).sqrt() / rad).clamp(0.0, 1.0)
        }
        GlobalGradientKind::Sweep => {
            let dx = world_x - cx;
            let dy = world_y - cy;
            let base = dy.atan2(dx).to_degrees() - angle_deg;
            let wrapped = ((base % 360.0) + 360.0) % 360.0;
            (wrapped / 360.0).clamp(0.0, 1.0)
        }
        GlobalGradientKind::Linear => {
            let rad = angle_deg.to_radians();
            let dir_x = rad.cos();
            let dir_y = rad.sin();
            let half_diag = (dir_x * (w * 0.5)).abs() + (dir_y * (h * 0.5)).abs();
            let inv_span = 1.0 / (2.0 * half_diag.max(1.0));
            let proj = (world_x - cx) * dir_x + (world_y - cy) * dir_y;
            (0.5 + proj * inv_span).clamp(0.0, 1.0)
        }
    };

    let base_argb = sample_gradient_stops(stops, t);
    let a = ((((base_argb >> 24) & 0xFF) as f32) * alpha_mul.clamp(0.0, 1.0))
        .round()
        .clamp(0.0, 255.0) as u32;
    (a << 24) | (base_argb & 0x00FF_FFFF)
}

/// Fills a chunk pixel buffer (`chunk_w x chunk_h`) with a global world-space gradient
/// inside an optional coverage mask, using zero chunk-local coordinate reset.
pub fn fill_chunk_world_gradient(
    dst_argb: &mut [u32],
    chunk_w: usize,
    chunk_h: usize,
    chunk_world_x0: f32,
    chunk_world_y0: f32,
    world_units_per_px: f32,
    global_bounds: [f32; 4],
    angle_deg: f32,
    kind: GlobalGradientKind,
    stops: &[GradientStop],
    alpha_mul: f32,
    mask: Option<&[u8]>,
) {
    let total = chunk_w.saturating_mul(chunk_h);
    if dst_argb.len() < total || chunk_w == 0 || chunk_h == 0 {
        return;
    }
    let mut sorted_stops = stops.to_vec();
    sorted_stops.sort_by(|a, b| a.pos.total_cmp(&b.pos));

    for py in 0..chunk_h {
        let wy = chunk_world_y0 + (py as f32 + 0.5) * world_units_per_px;
        let row_off = py * chunk_w;
        for px in 0..chunk_w {
            let idx = row_off + px;
            if let Some(m) = mask {
                if m.get(idx).copied().unwrap_or(0) == 0 {
                    continue;
                }
            }
            let wx = chunk_world_x0 + (px as f32 + 0.5) * world_units_per_px;
            let src = evaluate_world_gradient_pixel(
                wx,
                wy,
                global_bounds[0],
                global_bounds[1],
                global_bounds[2],
                global_bounds[3],
                angle_deg,
                kind,
                &sorted_stops,
                alpha_mul,
            );
            blend_src_over_pixel(&mut dst_argb[idx], src);
        }
    }
}

/// Porter-Duff `SRC_OVER` pixel blend for straight ARGB u32 pixels.
#[inline(always)]
pub fn blend_src_over_pixel(dst: &mut u32, src: u32) {
    let sa = (src >> 24) & 0xFF;
    if sa == 0 {
        return;
    }
    if sa == 255 {
        *dst = src;
        return;
    }
    let da = (*dst >> 24) & 0xFF;
    if da == 0 {
        *dst = src;
        return;
    }
    let sa_f = sa as f32 * (1.0 / 255.0);
    let da_f = da as f32 * (1.0 / 255.0);
    let inv_s = 1.0 - sa_f;
    let out_a = (sa_f + da_f * inv_s).clamp(1e-4, 1.0);

    let sr = ((src >> 16) & 0xFF) as f32;
    let sg = ((src >> 8) & 0xFF) as f32;
    let sb = (src & 0xFF) as f32;
    let dr = ((*dst >> 16) & 0xFF) as f32;
    let dg = ((*dst >> 8) & 0xFF) as f32;
    let db = (*dst & 0xFF) as f32;

    let inv_oa = 1.0 / out_a;
    let or = ((sr * sa_f + dr * da_f * inv_s) * inv_oa).round().clamp(0.0, 255.0) as u32;
    let og = ((sg * sa_f + dg * da_f * inv_s) * inv_oa).round().clamp(0.0, 255.0) as u32;
    let ob = ((sb * sa_f + db * da_f * inv_s) * inv_oa).round().clamp(0.0, 255.0) as u32;
    let oa = (out_a * 255.0).round().clamp(0.0, 255.0) as u32;
    *dst = (oa << 24) | (or << 16) | (og << 8) | ob;
}

/// Clears or fills a tile buffer cleanly (word-aligned loop vectorizes automatically on NEON/AVX2).
#[inline]
pub fn simd_fill_argb(buf: &mut [u32], color: u32) {
    buf.fill(color);
}

/// Porter-Duff `SRC_OVER` row blend with global opacity multiplier (dispatches SIMD lanes cleanly).
pub fn blend_argb_row_over(dst: &mut [u32], src: &[u32], opacity: f32) {
    let count = dst.len().min(src.len());
    if count == 0 || opacity <= 0.001 {
        return;
    }
    let op = opacity.clamp(0.0, 1.0);
    if (op - 1.0).abs() <= 0.001 {
        for i in 0..count {
            blend_src_over_pixel(&mut dst[i], src[i]);
        }
    } else {
        for i in 0..count {
            let s = src[i];
            let a = ((((s >> 24) & 0xFF) as f32) * op).round().clamp(0.0, 255.0) as u32;
            if a > 0 {
                blend_src_over_pixel(&mut dst[i], (a << 24) | (s & 0x00FF_FFFF));
            }
        }
    }
}

/// Applies a 2D affine matrix transform around `(pivot_x, pivot_y)` onto packed `[x0, y0, ...]` vertices.
pub fn transform_xy_affine_2d(
    points_xy: &mut [f32],
    pivot_x: f32,
    pivot_y: f32,
    dx: f32,
    dy: f32,
    scale_x: f32,
    scale_y: f32,
    rot_deg: f32,
) {
    let rad = rot_deg.to_radians();
    let c = rad.cos();
    let s = rad.sin();
    let mut i = 0usize;
    while i + 1 < points_xy.len() {
        let lx = (points_xy[i] - pivot_x) * scale_x;
        let ly = (points_xy[i + 1] - pivot_y) * scale_y;
        points_xy[i] = pivot_x + dx + (lx * c - ly * s);
        points_xy[i + 1] = pivot_y + dy + (lx * s + ly * c);
        i += 2;
    }
}
