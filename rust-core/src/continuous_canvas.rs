use serde::{Deserialize, Serialize};

/// OpenGL ES texture filtering constants matching GL_LINEAR_MIPMAP_LINEAR and GL_LINEAR.
pub const GL_LINEAR_FILTER: u32 = 0x2601;
pub const GL_LINEAR_MIPMAP_LINEAR_FILTER: u32 = 0x2703;

pub const DEFAULT_MIN_ZOOM: f32 = 0.05;
pub const DEFAULT_MAX_ZOOM: f32 = 50.0;
pub const DEFAULT_ANISOTROPY: f32 = 8.0;

#[derive(Debug, Clone, Copy, Serialize, Deserialize)]
pub struct TextureFilterConfig {
    pub gl_min_filter: u32,
    pub gl_mag_filter: u32,
    pub anisotropy: f32,
    pub zoom_min: f32,
    pub zoom_max: f32,
    pub continuous_mipmap_enabled: bool,
    pub chunk_pipeline_enabled: bool,
}

impl Default for TextureFilterConfig {
    fn default() -> Self {
        Self {
            gl_min_filter: GL_LINEAR_MIPMAP_LINEAR_FILTER,
            gl_mag_filter: GL_LINEAR_FILTER,
            anisotropy: DEFAULT_ANISOTROPY,
            zoom_min: DEFAULT_MIN_ZOOM,
            zoom_max: DEFAULT_MAX_ZOOM,
            continuous_mipmap_enabled: true,
            chunk_pipeline_enabled: false,
        }
    }
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
pub struct DirtyRectI32 {
    pub min_x: i32,
    pub min_y: i32,
    pub max_x: i32,
    pub max_y: i32,
    pub valid: bool,
}

impl DirtyRectI32 {
    pub fn empty() -> Self {
        Self {
            min_x: 0,
            min_y: 0,
            max_x: -1,
            max_y: -1,
            valid: false,
        }
    }

    pub fn include_circle(&mut self, cx: f32, cy: f32, radius: f32, max_w: i32, max_h: i32) {
        if !cx.is_finite() || !cy.is_finite() || max_w <= 0 || max_h <= 0 {
            return;
        }
        let r = radius.max(1.0) + 4.0;
        let x0 = ((cx - r).floor() as i32).clamp(0, max_w - 1);
        let y0 = ((cy - r).floor() as i32).clamp(0, max_h - 1);
        let x1 = ((cx + r).ceil() as i32).clamp(0, max_w - 1);
        let y1 = ((cy + r).ceil() as i32).clamp(0, max_h - 1);
        if !self.valid {
            self.min_x = x0;
            self.min_y = y0;
            self.max_x = x1;
            self.max_y = y1;
            self.valid = x1 >= x0 && y1 >= y0;
        } else {
            self.min_x = self.min_x.min(x0);
            self.min_y = self.min_y.min(y0);
            self.max_x = self.max_x.max(x1);
            self.max_y = self.max_y.max(y1);
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ContinuousViewportPlan {
    pub zoom_clamped: f32,
    pub min_zoom: f32,
    pub max_zoom: f32,
    pub mip_level: i32,
    pub mip_blend_frac: f32,
    pub gl_min_filter: u32,
    pub gl_mag_filter: u32,
    pub anisotropy: f32,
    pub uses_chunks: bool,
    pub live_stroke_gpu_overlay: bool,
    pub atomic_dirty_rect_commit: bool,
}

pub fn plan_continuous_viewport(
    requested_zoom: f32,
    cfg: TextureFilterConfig,
    max_mip_levels: i32,
) -> ContinuousViewportPlan {
    let min_z = cfg.zoom_min.clamp(0.01, 1.0);
    let max_z = cfg.zoom_max.clamp(1.0, 100.0);
    let zoom = if requested_zoom.is_finite() {
        requested_zoom.clamp(min_z, max_z)
    } else {
        1.0
    };
    let max_levels = max_mip_levels.clamp(1, 12);
    let raw_lod = if zoom < 1.0 {
        (-zoom.log2()).max(0.0)
    } else {
        0.0
    };
    let clamped_lod = raw_lod.min((max_levels - 1) as f32);
    let mip_level = (clamped_lod.floor() as i32).clamp(0, max_levels - 1);
    let mip_blend_frac = (clamped_lod - clamped_lod.floor()).clamp(0.0, 1.0);

    ContinuousViewportPlan {
        zoom_clamped: zoom,
        min_zoom: min_z,
        max_zoom: max_z,
        mip_level,
        mip_blend_frac,
        gl_min_filter: cfg.gl_min_filter,
        gl_mag_filter: cfg.gl_mag_filter,
        anisotropy: cfg.anisotropy.clamp(1.0, 16.0),
        uses_chunks: false,
        live_stroke_gpu_overlay: true,
        atomic_dirty_rect_commit: true,
    }
}

#[inline]
pub fn select_mip_level_for_scale(screen_px_per_proj_px: f32, max_levels: i32) -> i32 {
    let levels = max_levels.clamp(1, 12);
    if !screen_px_per_proj_px.is_finite() || screen_px_per_proj_px >= 1.0 {
        return 0;
    }
    let s = screen_px_per_proj_px.max(0.01);
    let lod = (-s.log2()).floor() as i32;
    lod.clamp(0, levels - 1)
}

/// Blends an ARGB patch atomically into `layer_dst` inside its clipped dirty rectangle only.
/// Returns `[min_x, min_y, max_x, max_y, validFlag]`.
pub fn commit_patch_dirty_rect_argb(
    layer_dst: &mut [u32],
    dst_w: usize,
    dst_h: usize,
    patch_src: &[u32],
    patch_x: i32,
    patch_y: i32,
    patch_w: usize,
    patch_h: usize,
    opacity: f32,
) -> [i32; 5] {
    if dst_w == 0 || dst_h == 0 || patch_w == 0 || patch_h == 0 {
        return [0, 0, -1, -1, 0];
    }
    let Some(dst_total) = dst_w.checked_mul(dst_h) else {
        return [0, 0, -1, -1, 0];
    };
    let Some(patch_total) = patch_w.checked_mul(patch_h) else {
        return [0, 0, -1, -1, 0];
    };
    if layer_dst.len() < dst_total || patch_src.len() < patch_total {
        return [0, 0, -1, -1, 0];
    }

    let op = if opacity.is_finite() {
        opacity.clamp(0.0, 1.0)
    } else {
        1.0
    };
    if op <= 0.0001 {
        return [0, 0, -1, -1, 0];
    }

    let x0 = patch_x.max(0);
    let y0 = patch_y.max(0);
    let x1_excl = (patch_x.saturating_add(patch_w as i32)).min(dst_w as i32);
    let y1_excl = (patch_y.saturating_add(patch_h as i32)).min(dst_h as i32);
    if x1_excl <= x0 || y1_excl <= y0 {
        return [0, 0, -1, -1, 0];
    }

    let mut dirty_min_x = i32::MAX;
    let mut dirty_min_y = i32::MAX;
    let mut dirty_max_x = -1i32;
    let mut dirty_max_y = -1i32;

    for dy in y0..y1_excl {
        let sy = (dy - patch_y) as usize;
        let dst_row_off = (dy as usize) * dst_w;
        let src_row_off = sy * patch_w;
        for dx in x0..x1_excl {
            let sx = (dx - patch_x) as usize;
            let src_px = patch_src[src_row_off + sx];
            let sa_raw = (src_px >> 24) & 0xFF;
            if sa_raw == 0 {
                continue;
            }
            let sa = (sa_raw as f32 / 255.0) * op;
            if sa <= 0.001 {
                continue;
            }

            let dst_idx = dst_row_off + (dx as usize);
            let dst_px = layer_dst[dst_idx];

            let sr = ((src_px >> 16) & 0xFF) as f32;
            let sg = ((src_px >> 8) & 0xFF) as f32;
            let sb = (src_px & 0xFF) as f32;

            let da = ((dst_px >> 24) & 0xFF) as f32 / 255.0;
            let dr = ((dst_px >> 16) & 0xFF) as f32;
            let dg = ((dst_px >> 8) & 0xFF) as f32;
            let db = (dst_px & 0xFF) as f32;

            let out_a = (sa + da * (1.0 - sa)).clamp(0.0, 1.0);
            let blended = if out_a <= 0.0005 {
                0u32
            } else {
                let inv_out = 1.0 / out_a;
                let one_minus_sa = 1.0 - sa;
                let or = ((sr * sa + dr * da * one_minus_sa) * inv_out)
                    .round()
                    .clamp(0.0, 255.0) as u32;
                let og = ((sg * sa + dg * da * one_minus_sa) * inv_out)
                    .round()
                    .clamp(0.0, 255.0) as u32;
                let ob = ((sb * sa + db * da * one_minus_sa) * inv_out)
                    .round()
                    .clamp(0.0, 255.0) as u32;
                let oa = (out_a * 255.0).round().clamp(0.0, 255.0) as u32;
                (oa << 24) | (or << 16) | (og << 8) | ob
            };

            layer_dst[dst_idx] = blended;
            dirty_min_x = dirty_min_x.min(dx);
            dirty_min_y = dirty_min_y.min(dy);
            dirty_max_x = dirty_max_x.max(dx);
            dirty_max_y = dirty_max_y.max(dy);
        }
    }

    if dirty_max_x < dirty_min_x || dirty_max_y < dirty_min_y {
        [0, 0, -1, -1, 0]
    } else {
        [dirty_min_x, dirty_min_y, dirty_max_x, dirty_max_y, 1]
    }
}

/// Generates a 2x downsampled mipmap level using premultiplied-alpha box averaging
/// to eliminate dark fringes around anti-aliased ink strokes when zoomed out.
pub fn generate_mip_level_argb(src: &[u32], src_w: usize, src_h: usize) -> (Vec<u32>, usize, usize) {
    if src_w == 0 || src_h == 0 {
        return (Vec::new(), 0, 0);
    }
    let Some(total) = src_w.checked_mul(src_h) else {
        return (Vec::new(), 0, 0);
    };
    if src.len() < total {
        return (Vec::new(), 0, 0);
    }

    let dst_w = (src_w / 2).max(1);
    let dst_h = (src_h / 2).max(1);
    let mut dst = vec![0u32; dst_w * dst_h];

    for y in 0..dst_h {
        let sy0 = (y * 2).min(src_h - 1);
        let sy1 = (sy0 + 1).min(src_h - 1);
        for x in 0..dst_w {
            let sx0 = (x * 2).min(src_w - 1);
            let sx1 = (sx0 + 1).min(src_w - 1);
            let p00 = src[sy0 * src_w + sx0];
            let p10 = src[sy0 * src_w + sx1];
            let p01 = src[sy1 * src_w + sx0];
            let p11 = src[sy1 * src_w + sx1];

            let samples = [p00, p10, p01, p11];
            let mut sum_a = 0u32;
            let mut sum_pr = 0u32;
            let mut sum_pg = 0u32;
            let mut sum_pb = 0u32;
            for px in samples {
                let a = (px >> 24) & 0xFF;
                let r = (px >> 16) & 0xFF;
                let g = (px >> 8) & 0xFF;
                let b = px & 0xFF;
                sum_a += a;
                sum_pr += r * a;
                sum_pg += g * a;
                sum_pb += b * a;
            }
            let avg_a = (sum_a + 2) / 4;
            if avg_a == 0 || sum_a == 0 {
                dst[y * dst_w + x] = 0;
            } else {
                let out_r = ((sum_pr + sum_a / 2) / sum_a).min(255);
                let out_g = ((sum_pg + sum_a / 2) / sum_a).min(255);
                let out_b = ((sum_pb + sum_a / 2) / sum_a).min(255);
                dst[y * dst_w + x] = (avg_a << 24) | (out_r << 16) | (out_g << 8) | out_b;
            }
        }
    }

    (dst, dst_w, dst_h)
}

#[derive(Debug, Clone)]
pub struct ContinuousLayerSurface {
    pub width: usize,
    pub height: usize,
    pub base_argb: Vec<u32>,
    pub mipmaps: Vec<(usize, usize, Vec<u32>)>,
}

impl ContinuousLayerSurface {
    pub fn new(width: usize, height: usize) -> Option<Self> {
        let total = width.checked_mul(height)?;
        if total == 0 {
            return None;
        }
        Some(Self {
            width,
            height,
            base_argb: vec![0u32; total],
            mipmaps: Vec::new(),
        })
    }

    pub fn rebuild_mipmaps(&mut self, max_levels: usize) {
        self.mipmaps.clear();
        let mut cur_w = self.width;
        let mut cur_h = self.height;
        let mut cur_buf = self.base_argb.clone();
        for _ in 1..max_levels.clamp(1, 8) {
            if cur_w <= 1 && cur_h <= 1 {
                break;
            }
            let (next_buf, nw, nh) = generate_mip_level_argb(&cur_buf, cur_w, cur_h);
            if next_buf.is_empty() {
                break;
            }
            cur_w = nw;
            cur_h = nh;
            cur_buf = next_buf.clone();
            self.mipmaps.push((nw, nh, next_buf));
        }
    }

    pub fn commit_patch(&mut self, patch: &[u32], px: i32, py: i32, pw: usize, ph: usize, opacity: f32) -> [i32; 5] {
        let res = commit_patch_dirty_rect_argb(
            &mut self.base_argb,
            self.width,
            self.height,
            patch,
            px,
            py,
            pw,
            ph,
            opacity,
        );
        if res[4] == 1 && !self.mipmaps.is_empty() {
            self.rebuild_mipmaps(self.mipmaps.len() + 1);
        }
        res
    }
}
