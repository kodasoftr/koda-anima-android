use crate::module_orchestrator::{self, RustModuleId};
use std::collections::HashMap;
use std::sync::atomic::{AtomicBool, AtomicI32, AtomicU64, Ordering};
use std::sync::{Mutex, OnceLock};

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(i32)]
pub enum ExportLifecycleState {
    Unloaded = 0,
    IdleSleep = 1,
    Active = 2,
    Draining = 3,
}

impl ExportLifecycleState {
    pub fn from_i32(v: i32) -> Self {
        match v {
            1 => ExportLifecycleState::IdleSleep,
            2 => ExportLifecycleState::Active,
            3 => ExportLifecycleState::Draining,
            _ => ExportLifecycleState::Unloaded,
        }
    }
}

static EXPORT_STATE: AtomicI32 = AtomicI32::new(ExportLifecycleState::Unloaded as i32);
static EXPORT_CANCEL_FLAG: AtomicBool = AtomicBool::new(false);
static NEXT_GIF_HANDLE: AtomicU64 = AtomicU64::new(1);

#[derive(Default)]
pub struct ExportArena {
    pub work_rgba: Vec<u32>,
    pub tmp_rgba: Vec<u32>,
    pub yuv_i420: Vec<u8>,
}

impl ExportArena {
    pub fn clear_and_shrink(&mut self) {
        self.work_rgba.clear();
        self.work_rgba.shrink_to_fit();
        self.tmp_rgba.clear();
        self.tmp_rgba.shrink_to_fit();
        self.yuv_i420.clear();
        self.yuv_i420.shrink_to_fit();
    }
}

static EXPORT_ARENA: OnceLock<Mutex<ExportArena>> = OnceLock::new();

fn arena_lock() -> &'static Mutex<ExportArena> {
    EXPORT_ARENA.get_or_init(|| Mutex::new(ExportArena::default()))
}

// ============================================================================
// MINIMAL C ABI LIFECYCLE HOOKS
// ============================================================================

#[no_mangle]
pub extern "C" fn rust_export_init() -> i32 {
    std::panic::catch_unwind(|| {
        let cur = EXPORT_STATE.load(Ordering::Acquire);
        if cur == ExportLifecycleState::Unloaded as i32 {
            EXPORT_STATE.store(ExportLifecycleState::IdleSleep as i32, Ordering::Release);
        }
        EXPORT_STATE.load(Ordering::Acquire)
    })
    .unwrap_or(ExportLifecycleState::Unloaded as i32)
}

#[no_mangle]
pub extern "C" fn rust_export_wake() -> i32 {
    std::panic::catch_unwind(|| {
        EXPORT_CANCEL_FLAG.store(false, Ordering::Release);
        EXPORT_STATE.store(ExportLifecycleState::Active as i32, Ordering::Release);
        let _ = module_orchestrator::set_module_enabled(RustModuleId::VideoExport, true);
        ExportLifecycleState::Active as i32
    })
    .unwrap_or(ExportLifecycleState::IdleSleep as i32)
}

#[no_mangle]
pub extern "C" fn rust_export_begin_drain() -> i32 {
    std::panic::catch_unwind(|| {
        EXPORT_STATE.store(ExportLifecycleState::Draining as i32, Ordering::Release);
        ExportLifecycleState::Draining as i32
    })
    .unwrap_or(ExportLifecycleState::Draining as i32)
}

#[no_mangle]
pub extern "C" fn rust_export_enter_sleep() -> i32 {
    std::panic::catch_unwind(|| {
        let _ = module_orchestrator::set_module_enabled(RustModuleId::VideoExport, false);
        let _ = module_orchestrator::set_module_enabled(RustModuleId::AudioSynth, false);
        if let Ok(mut arena) = arena_lock().lock() {
            arena.clear_and_shrink();
        }
        if let Ok(mut gifs) = gif_sessions_lock().lock() {
            gifs.clear();
        }
        EXPORT_CANCEL_FLAG.store(false, Ordering::Release);
        EXPORT_STATE.store(ExportLifecycleState::IdleSleep as i32, Ordering::Release);
        ExportLifecycleState::IdleSleep as i32
    })
    .unwrap_or(ExportLifecycleState::IdleSleep as i32)
}

#[no_mangle]
pub extern "C" fn rust_export_release() -> i32 {
    std::panic::catch_unwind(|| {
        let _ = rust_export_enter_sleep();
        EXPORT_STATE.store(ExportLifecycleState::Unloaded as i32, Ordering::Release);
        ExportLifecycleState::Unloaded as i32
    })
    .unwrap_or(ExportLifecycleState::Unloaded as i32)
}

#[no_mangle]
pub extern "C" fn rust_export_status() -> i32 {
    std::panic::catch_unwind(|| EXPORT_STATE.load(Ordering::Acquire))
        .unwrap_or(ExportLifecycleState::Unloaded as i32)
}

pub fn request_export_cancel() {
    EXPORT_CANCEL_FLAG.store(true, Ordering::Release);
}

pub fn is_export_cancelled() -> bool {
    EXPORT_CANCEL_FLAG.load(Ordering::Acquire)
}

pub fn export_cancel_flag() -> &'static AtomicBool {
    &EXPORT_CANCEL_FLAG
}

/// Deterministic microsecond timestamp from exact frame index and FPS (never wall clock).
#[inline]
pub fn compute_deterministic_pts_us(frame_index: u64, fps: u32) -> i64 {
    let safe_fps = fps.max(1) as u128;
    ((frame_index as u128 * 1_000_000u128) / safe_fps) as i64
}

// ============================================================================
// OPT-IN FILTER PIPELINE (STRICT BYPASS WHEN ALL FILTERS OFF)
// ============================================================================

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum RustScaleAlgo {
    None = 0,
    Nearest = 1,
    Bicubic = 2,
    Lanczos = 3,
}

impl RustScaleAlgo {
    pub fn from_i32(v: i32) -> Self {
        match v {
            1 => RustScaleAlgo::Nearest,
            2 => RustScaleAlgo::Bicubic,
            3 => RustScaleAlgo::Lanczos,
            _ => RustScaleAlgo::None,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum RustColorSpace {
    Passthrough = 0,
    Srgb = 1,
    Rec709 = 2,
}

impl RustColorSpace {
    pub fn from_i32(v: i32) -> Self {
        match v {
            1 => RustColorSpace::Srgb,
            2 => RustColorSpace::Rec709,
            _ => RustColorSpace::Passthrough,
        }
    }
}

#[derive(Debug, Clone, Copy)]
pub struct FilterPipelineConfig {
    pub sharpen_amount: f32,
    pub dither_deband: bool,
    pub scale_algo: RustScaleAlgo,
    pub dst_width: usize,
    pub dst_height: usize,
    pub color_space: RustColorSpace,
}

impl FilterPipelineConfig {
    pub fn is_pure_bypass(&self, src_w: usize, src_h: usize) -> bool {
        self.sharpen_amount <= 0.001
            && !self.dither_deband
            && self.color_space == RustColorSpace::Passthrough
            && (self.scale_algo == RustScaleAlgo::None
                || (self.dst_width == src_w && self.dst_height == src_h))
    }
}

/// Processes ARGB pixels strictly respecting opt-in flags.
/// When all filters are disabled and dimensions match, performs exact pixel-for-pixel bypass.
pub fn process_frame_argb(
    src_argb: &[u32],
    src_w: usize,
    src_h: usize,
    cfg: &FilterPipelineConfig,
) -> Vec<u32> {
    if src_w == 0 || src_h == 0 {
        return Vec::new();
    }
    let Some(src_len) = src_w.checked_mul(src_h) else {
        return Vec::new();
    };
    if src_argb.len() < src_len {
        return Vec::new();
    }

    if cfg.is_pure_bypass(src_w, src_h) {
        return src_argb[..src_len].to_vec();
    }

    let dw = if cfg.dst_width > 0 { cfg.dst_width } else { src_w };
    let dh = if cfg.dst_height > 0 { cfg.dst_height } else { src_h };

    // Stage 1: Scale if needed
    let mut work = if dw != src_w || dh != src_h {
        match cfg.scale_algo {
            RustScaleAlgo::None | RustScaleAlgo::Nearest => scale_nearest_argb(src_argb, src_w, src_h, dw, dh),
            RustScaleAlgo::Bicubic => scale_bicubic_argb(src_argb, src_w, src_h, dw, dh),
            RustScaleAlgo::Lanczos => scale_lanczos_argb(src_argb, src_w, src_h, dw, dh),
        }
    } else {
        src_argb[..src_len].to_vec()
    };

    // Stage 2: Opt-in unsharp mask sharpen
    if cfg.sharpen_amount > 0.01 {
        work = apply_sharpen_argb(&work, dw, dh, cfg.sharpen_amount.clamp(0.0, 1.0));
    }

    // Stage 3: Opt-in color space mapping
    if cfg.color_space != RustColorSpace::Passthrough {
        apply_colorspace_inplace(&mut work, cfg.color_space);
    }

    // Stage 4: Opt-in 4x4 Bayer deband dither
    if cfg.dither_deband {
        apply_deband_dither_inplace(&mut work, dw, dh);
    }

    work
}

fn scale_nearest_argb(src: &[u32], sw: usize, sh: usize, dw: usize, dh: usize) -> Vec<u32> {
    let Some(total) = dw.checked_mul(dh) else {
        return Vec::new();
    };
    let mut out = Vec::with_capacity(total);
    for y in 0..dh {
        let sy = ((y as u64 * sh as u64) / dh.max(1) as u64) as usize;
        let row = sy.min(sh - 1) * sw;
        for x in 0..dw {
            let sx = ((x as u64 * sw as u64) / dw.max(1) as u64) as usize;
            let px = src.get(row + sx.min(sw - 1)).copied().unwrap_or(0);
            out.push(px);
        }
    }
    out
}

#[inline]
fn cubic_weight(x: f32) -> f32 {
    let a = -0.5f32;
    let ax = x.abs();
    if ax <= 1.0 {
        (a + 2.0) * ax * ax * ax - (a + 3.0) * ax * ax + 1.0
    } else if ax < 2.0 {
        a * ax * ax * ax - 5.0 * a * ax * ax + 8.0 * a * ax - 4.0 * a
    } else {
        0.0
    }
}

fn scale_bicubic_argb(src: &[u32], sw: usize, sh: usize, dw: usize, dh: usize) -> Vec<u32> {
    let Some(total) = dw.checked_mul(dh) else {
        return Vec::new();
    };
    let mut out = vec![0u32; total];
    let sx_ratio = sw as f32 / dw.max(1) as f32;
    let sy_ratio = sh as f32 / dh.max(1) as f32;
    for dy in 0..dh {
        let gy = (dy as f32 + 0.5) * sy_ratio - 0.5;
        let iy = gy.floor() as isize;
        let fy = gy - iy as f32;
        for dx in 0..dw {
            let gx = (dx as f32 + 0.5) * sx_ratio - 0.5;
            let ix = gx.floor() as isize;
            let fx = gx - ix as f32;
            let mut acc_a = 0.0f32;
            let mut acc_r = 0.0f32;
            let mut acc_g = 0.0f32;
            let mut acc_b = 0.0f32;
            let mut w_sum = 0.0f32;
            for ky in -1..=2 {
                let wy = cubic_weight(fy - ky as f32);
                let sy = (iy + ky).clamp(0, sh as isize - 1) as usize;
                let row = sy * sw;
                for kx in -1..=2 {
                    let w = wy * cubic_weight(fx - kx as f32);
                    let sx = (ix + kx).clamp(0, sw as isize - 1) as usize;
                    let p = src[row + sx];
                    acc_a += ((p >> 24) & 0xFF) as f32 * w;
                    acc_r += ((p >> 16) & 0xFF) as f32 * w;
                    acc_g += ((p >> 8) & 0xFF) as f32 * w;
                    acc_b += (p & 0xFF) as f32 * w;
                    w_sum += w;
                }
            }
            let inv = if w_sum.abs() > 1e-5 { 1.0 / w_sum } else { 1.0 };
            let a = (acc_a * inv).round().clamp(0.0, 255.0) as u32;
            let r = (acc_r * inv).round().clamp(0.0, 255.0) as u32;
            let g = (acc_g * inv).round().clamp(0.0, 255.0) as u32;
            let b = (acc_b * inv).round().clamp(0.0, 255.0) as u32;
            out[dy * dw + dx] = (a << 24) | (r << 16) | (g << 8) | b;
        }
    }
    out
}

#[inline]
fn lanczos3_weight(x: f32) -> f32 {
    let ax = x.abs();
    if ax < 1e-5 {
        return 1.0;
    }
    if ax >= 3.0 {
        return 0.0;
    }
    let pi_x = std::f32::consts::PI * ax;
    let pi_x3 = pi_x / 3.0;
    (pi_x.sin() / pi_x) * (pi_x3.sin() / pi_x3)
}

fn scale_lanczos_argb(src: &[u32], sw: usize, sh: usize, dw: usize, dh: usize) -> Vec<u32> {
    let Some(total) = dw.checked_mul(dh) else {
        return Vec::new();
    };
    let mut out = vec![0u32; total];
    let sx_ratio = sw as f32 / dw.max(1) as f32;
    let sy_ratio = sh as f32 / dh.max(1) as f32;
    for dy in 0..dh {
        let gy = (dy as f32 + 0.5) * sy_ratio - 0.5;
        let iy = gy.floor() as isize;
        let fy = gy - iy as f32;
        for dx in 0..dw {
            let gx = (dx as f32 + 0.5) * sx_ratio - 0.5;
            let ix = gx.floor() as isize;
            let fx = gx - ix as f32;
            let mut acc_a = 0.0f32;
            let mut acc_r = 0.0f32;
            let mut acc_g = 0.0f32;
            let mut acc_b = 0.0f32;
            let mut w_sum = 0.0f32;
            for ky in -2..=3 {
                let wy = lanczos3_weight(fy - ky as f32);
                if wy.abs() < 1e-6 {
                    continue;
                }
                let sy = (iy + ky).clamp(0, sh as isize - 1) as usize;
                let row = sy * sw;
                for kx in -2..=3 {
                    let w = wy * lanczos3_weight(fx - kx as f32);
                    let sx = (ix + kx).clamp(0, sw as isize - 1) as usize;
                    let p = src[row + sx];
                    acc_a += ((p >> 24) & 0xFF) as f32 * w;
                    acc_r += ((p >> 16) & 0xFF) as f32 * w;
                    acc_g += ((p >> 8) & 0xFF) as f32 * w;
                    acc_b += (p & 0xFF) as f32 * w;
                    w_sum += w;
                }
            }
            let inv = if w_sum.abs() > 1e-5 { 1.0 / w_sum } else { 1.0 };
            let a = (acc_a * inv).round().clamp(0.0, 255.0) as u32;
            let r = (acc_r * inv).round().clamp(0.0, 255.0) as u32;
            let g = (acc_g * inv).round().clamp(0.0, 255.0) as u32;
            let b = (acc_b * inv).round().clamp(0.0, 255.0) as u32;
            out[dy * dw + dx] = (a << 24) | (r << 16) | (g << 8) | b;
        }
    }
    out
}

fn apply_sharpen_argb(src: &[u32], w: usize, h: usize, amount: f32) -> Vec<u32> {
    if w < 3 || h < 3 {
        return src.to_vec();
    }
    let mut out = src.to_vec();
    let k = amount * 0.85;
    for y in 1..(h - 1) {
        let row = y * w;
        for x in 1..(w - 1) {
            let c = src[row + x];
            let n = src[row - w + x];
            let s = src[row + w + x];
            let e = src[row + x + 1];
            let wp = src[row + x - 1];
            let ca = (c >> 24) & 0xFF;
            let sharp_ch = |shift: u32| -> u32 {
                let vc = ((c >> shift) & 0xFF) as f32;
                let avg = (((n >> shift) & 0xFF)
                    + ((s >> shift) & 0xFF)
                    + ((e >> shift) & 0xFF)
                    + ((wp >> shift) & 0xFF)) as f32
                    * 0.25;
                (vc + k * (vc - avg)).round().clamp(0.0, 255.0) as u32
            };
            out[row + x] = (ca << 24) | (sharp_ch(16) << 16) | (sharp_ch(8) << 8) | sharp_ch(0);
        }
    }
    out
}

fn apply_colorspace_inplace(pixels: &mut [u32], space: RustColorSpace) {
    if space != RustColorSpace::Rec709 {
        return;
    }
    // Slight Rec.709 broadcast contrast/gamma normalization curve for video encoders
    for px in pixels.iter_mut() {
        let a = (*px >> 24) & 0xFF;
        let map_c = |c: u32| -> u32 {
            let norm = c as f32 / 255.0;
            let studio = (16.0 + norm * 219.0).round().clamp(16.0, 235.0) as u32;
            studio
        };
        let r = map_c((*px >> 16) & 0xFF);
        let g = map_c((*px >> 8) & 0xFF);
        let b = map_c(*px & 0xFF);
        *px = (a << 24) | (r << 16) | (g << 8) | b;
    }
}

fn apply_deband_dither_inplace(pixels: &mut [u32], w: usize, h: usize) {
    const BAYER4: [i32; 16] = [-4, 0, -3, 1, 2, -2, 3, -1, -2, 2, -4, 0, 3, -1, 2, -2];
    for y in 0..h {
        let row = y * w;
        let brow = (y & 3) << 2;
        for x in 0..w {
            if let Some(px) = pixels.get_mut(row + x) {
                let d = BAYER4[brow + (x & 3)];
                let a = (*px >> 24) & 0xFF;
                let r = ((((*px >> 16) & 0xFF) as i32) + d).clamp(0, 255) as u32;
                let g = ((((*px >> 8) & 0xFF) as i32) + d).clamp(0, 255) as u32;
                let b = (((*px & 0xFF) as i32) + d).clamp(0, 255) as u32;
                *px = (a << 24) | (r << 16) | (g << 8) | b;
            }
        }
    }
}

// ============================================================================
// ARGB -> EVEN-PADDED I420 (YUV420p) CONVERSION WITH EXPLICIT EDGE PADDING
// ============================================================================

/// Converts ARGB_8888 (`src_w x src_h`) into planar I420 (BT.601/709), explicitly extending
/// right/bottom boundary pixels to even dimensions instead of silently cropping odd art.
pub fn argb_to_i420_even_padded(src_argb: &[u32], src_w: usize, src_h: usize) -> (usize, usize, Vec<u8>) {
    if src_w == 0 || src_h == 0 {
        return (0, 0, Vec::new());
    }
    let ew = (src_w + 1) & !1;
    let eh = (src_h + 1) & !1;
    let Some(y_len) = ew.checked_mul(eh) else {
        return (0, 0, Vec::new());
    };
    let uv_len = (ew / 2) * (eh / 2);
    let mut yuv = vec![0u8; y_len + uv_len * 2];
    let (y_plane, uv_rest) = yuv.split_at_mut(y_len);
    let (u_plane, v_plane) = uv_rest.split_at_mut(uv_len);

    for y in 0..eh {
        let sy = y.min(src_h - 1);
        let s_row = sy * src_w;
        let d_row = y * ew;
        for x in 0..ew {
            let sx = x.min(src_w - 1);
            let p = src_argb.get(s_row + sx).copied().unwrap_or(0xFFFFFFFF);
            let r = ((p >> 16) & 0xFF) as i32;
            let g = ((p >> 8) & 0xFF) as i32;
            let b = (p & 0xFF) as i32;
            let y_val = ((66 * r + 129 * g + 25 * b + 128) >> 8) + 16;
            y_plane[d_row + x] = y_val.clamp(0, 255) as u8;
            if (y & 1) == 0 && (x & 1) == 0 {
                let u_val = ((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128;
                let v_val = ((112 * r - 94 * g - 18 * b + 128) >> 8) + 128;
                let uv_idx = (y >> 1) * (ew >> 1) + (x >> 1);
                u_plane[uv_idx] = u_val.clamp(0, 255) as u8;
                v_plane[uv_idx] = v_val.clamp(0, 255) as u8;
            }
        }
    }
    (ew, eh, yuv)
}

// ============================================================================
// PURE-RUST STREAMING GIF89a ENCODER (ZERO EXTRA CRATES)
// ============================================================================

struct GifStreamSession {
    width: u16,
    height: u16,
    dither: bool,
    is_first: bool,
    out: Vec<u8>,
}

static GIF_SESSIONS: OnceLock<Mutex<HashMap<u64, GifStreamSession>>> = OnceLock::new();

fn gif_sessions_lock() -> &'static Mutex<HashMap<u64, GifStreamSession>> {
    GIF_SESSIONS.get_or_init(|| Mutex::new(HashMap::new()))
}

pub fn gif_stream_begin(width: u16, height: u16, repeat_count: u16, dither: bool) -> u64 {
    let id = NEXT_GIF_HANDLE.fetch_add(1, Ordering::AcqRel);
    let mut out = Vec::with_capacity(65536);
    out.extend_from_slice(b"GIF89a");
    out.push((width & 0xFF) as u8);
    out.push((width >> 8) as u8);
    out.push((height & 0xFF) as u8);
    out.push((height >> 8) as u8);
    out.push(0x70);
    out.push(0);
    out.push(0);
    // NETSCAPE2.0 loop extension
    out.extend_from_slice(&[0x21, 0xFF, 11]);
    out.extend_from_slice(b"NETSCAPE2.0");
    out.extend_from_slice(&[3, 1, (repeat_count & 0xFF) as u8, (repeat_count >> 8) as u8, 0]);

    if let Ok(mut map) = gif_sessions_lock().lock() {
        map.insert(
            id,
            GifStreamSession {
                width,
                height,
                dither,
                is_first: true,
                out,
            },
        );
    }
    id
}

pub fn gif_stream_push_frame(handle: u64, pixels_argb: &[u32], delay_cs: u16) -> bool {
    if EXPORT_CANCEL_FLAG.load(Ordering::Acquire) {
        return false;
    }
    let Ok(mut map) = gif_sessions_lock().lock() else {
        return false;
    };
    let Some(sess) = map.get_mut(&handle) else {
        return false;
    };
    let w = sess.width as usize;
    let h = sess.height as usize;
    let Some(px_count) = w.checked_mul(h) else {
        return false;
    };
    if pixels_argb.len() < px_count || px_count == 0 {
        return false;
    }

    let (palette_rgb, transparent_idx, indexed) = quantize_argb_for_gif(&pixels_argb[..px_count], w, h, sess.dither);

    // Graphic Control Extension
    sess.out.push(0x21);
    sess.out.push(0xF9);
    sess.out.push(4);
    let packed = if transparent_idx >= 0 { 0x05u8 } else { 0x04u8 };
    sess.out.push(packed);
    let d = delay_cs.max(1);
    sess.out.push((d & 0xFF) as u8);
    sess.out.push((d >> 8) as u8);
    sess.out.push(if transparent_idx >= 0 { transparent_idx as u8 } else { 0 });
    sess.out.push(0);

    // Image Descriptor + Local Color Table (256 entries)
    sess.out.push(0x2C);
    sess.out.extend_from_slice(&[0, 0, 0, 0]);
    sess.out.push((sess.width & 0xFF) as u8);
    sess.out.push((sess.width >> 8) as u8);
    sess.out.push((sess.height & 0xFF) as u8);
    sess.out.push((sess.height >> 8) as u8);
    sess.out.push(0x87);
    sess.out.extend_from_slice(&palette_rgb);

    // LZW stream (8-bit min code size)
    sess.out.push(8);
    write_gif_lzw(&indexed, 8, &mut sess.out);
    sess.out.push(0);
    sess.is_first = false;
    true
}

pub fn gif_stream_finish(handle: u64) -> Vec<u8> {
    let Ok(mut map) = gif_sessions_lock().lock() else {
        return Vec::new();
    };
    let Some(mut sess) = map.remove(&handle) else {
        return Vec::new();
    };
    sess.out.push(0x3B);
    sess.out
}

fn quantize_argb_for_gif(pixels: &[u32], w: usize, h: usize, dither: bool) -> (Vec<u8>, i32, Vec<u8>) {
    let mut hist_cnt = vec![0u32; 32768];
    let mut hist_r = vec![0u64; 32768];
    let mut hist_g = vec![0u64; 32768];
    let mut hist_b = vec![0u64; 32768];

    let mut has_trans = false;
    let mut non_zero = 0usize;
    let step = (pixels.len() / 40_000).max(1);
    let mut i = 0;
    while i < pixels.len() {
        let p = pixels[i];
        if ((p >> 24) & 0xFF) < 128 {
            has_trans = true;
        } else {
            let r = (p >> 16) & 0xFF;
            let g = (p >> 8) & 0xFF;
            let b = p & 0xFF;
            let key = (((r >> 3) << 10) | ((g >> 3) << 5) | (b >> 3)) as usize;
            if hist_cnt[key] == 0 {
                non_zero += 1;
            }
            hist_cnt[key] = hist_cnt[key].saturating_add(1);
            hist_r[key] += r as u64;
            hist_g[key] += g as u64;
            hist_b[key] += b as u64;
        }
        i += step;
    }
    if !has_trans {
        for &p in pixels {
            if ((p >> 24) & 0xFF) < 128 {
                has_trans = true;
                break;
            }
        }
    }

    let start_idx = if has_trans { 1usize } else { 0usize };
    let trans_idx = if has_trans { 0i32 } else { -1i32 };
    let max_colors = 256 - start_idx;
    let mut palette = Vec::with_capacity(256);

    if non_zero == 0 {
        palette.push([255u8, 255u8, 255u8]);
    } else if non_zero <= max_colors {
        for k in 0..32768 {
            let cnt = hist_cnt[k];
            if cnt > 0 {
                palette.push([
                    (hist_r[k] / cnt as u64).min(255) as u8,
                    (hist_g[k] / cnt as u64).min(255) as u8,
                    (hist_b[k] / cnt as u64).min(255) as u8,
                ]);
            }
        }
    } else {
        let mut keys: Vec<usize> = (0..32768).filter(|&k| hist_cnt[k] > 0).collect();
        keys.sort_by(|&a, &b| hist_cnt[b].cmp(&hist_cnt[a]));
        let mut used_coarse = vec![false; 4096];
        for &k in &keys {
            if palette.len() >= max_colors {
                break;
            }
            let r4 = (k >> 11) & 0x0F;
            let g4 = (k >> 6) & 0x0F;
            let b4 = (k >> 1) & 0x0F;
            let ck = (r4 << 8) | (g4 << 4) | b4;
            if !used_coarse[ck] {
                used_coarse[ck] = true;
                let cnt = hist_cnt[k] as u64;
                palette.push([
                    (hist_r[k] / cnt).min(255) as u8,
                    (hist_g[k] / cnt).min(255) as u8,
                    (hist_b[k] / cnt).min(255) as u8,
                ]);
            }
        }
        if palette.len() < max_colors {
            for &k in &keys {
                if palette.len() >= max_colors {
                    break;
                }
                let cnt = hist_cnt[k] as u64;
                let rgb = [
                    (hist_r[k] / cnt).min(255) as u8,
                    (hist_g[k] / cnt).min(255) as u8,
                    (hist_b[k] / cnt).min(255) as u8,
                ];
                if !palette.iter().any(|e| {
                    let dr = rgb[0] as i32 - e[0] as i32;
                    let dg = rgb[1] as i32 - e[1] as i32;
                    let db = rgb[2] as i32 - e[2] as i32;
                    dr * dr + dg * dg + db * db < 48
                }) {
                    palette.push(rgb);
                }
            }
        }
    }

    let mut color_table = vec![0u8; 256 * 3];
    for (idx, rgb) in palette.iter().enumerate() {
        let base = (idx + start_idx) * 3;
        color_table[base] = rgb[0];
        color_table[base + 1] = rgb[1];
        color_table[base + 2] = rgb[2];
    }

    const BAYER4: [i32; 16] = [-8, 0, -6, 2, 4, -4, 6, -2, -5, 3, -7, 1, 7, -1, 5, -3];
    let mut lut = vec![-1i32; 32768];
    let end_idx = start_idx + palette.len().max(1);
    let mut indexed = vec![0u8; pixels.len()];

    for y in 0..h {
        let row = y * w;
        let brow = (y & 3) << 2;
        for x in 0..w {
            let pidx = row + x;
            let p = pixels[pidx];
            if has_trans && ((p >> 24) & 0xFF) < 128 {
                indexed[pidx] = 0;
                continue;
            }
            let d = if dither { BAYER4[brow + (x & 3)] } else { 0 };
            let r = ((((p >> 16) & 0xFF) as i32) + d).clamp(0, 255);
            let g = ((((p >> 8) & 0xFF) as i32) + d).clamp(0, 255);
            let b = (((p & 0xFF) as i32) + d).clamp(0, 255);
            let key = (((r >> 3) << 10) | ((g >> 3) << 5) | (b >> 3)) as usize;
            let mapped = if lut[key] >= 0 {
                lut[key]
            } else {
                let mut best_dist = i32::MAX;
                let mut best_idx = start_idx as i32;
                for cidx in start_idx..end_idx {
                    let tb = cidx * 3;
                    let dr = r - color_table[tb] as i32;
                    let dg = g - color_table[tb + 1] as i32;
                    let db = b - color_table[tb + 2] as i32;
                    let dist = dr * dr + dg * dg + db * db;
                    if dist < best_dist {
                        best_dist = dist;
                        best_idx = cidx as i32;
                        if dist == 0 {
                            break;
                        }
                    }
                }
                lut[key] = best_idx;
                best_idx
            };
            indexed[pidx] = mapped as u8;
        }
    }

    (color_table, trans_idx, indexed)
}

fn write_gif_lzw(pixels: &[u8], init_code_size: u8, out: &mut Vec<u8>) {
    let clear_code: i32 = 1 << init_code_size;
    let eof_code = clear_code + 1;
    let mut free_ent = clear_code + 2;
    let mut clear_flag = false;
    let mut code_size = (init_code_size + 1) as i32;
    let mut max_code = (1 << code_size) - 1;

    let mut htab = [-1i32; 5003];
    let mut codetab = [0i32; 5003];
    let mut pkt = [0u8; 256];
    let mut pkt_len = 0usize;
    let mut cur_accum: u32 = 0;
    let mut cur_bits: i32 = 0;

    let flush_pkt = |out_vec: &mut Vec<u8>, p: &[u8; 256], len: &mut usize| {
        if *len > 0 {
            out_vec.push(*len as u8);
            out_vec.extend_from_slice(&p[..*len]);
            *len = 0;
        }
    };

    let char_out = |b: u8, out_vec: &mut Vec<u8>, p: &mut [u8; 256], len: &mut usize| {
        p[*len] = b;
        *len += 1;
        if *len >= 254 {
            flush_pkt(out_vec, p, len);
        }
    };

    macro_rules! emit_code {
        ($code:expr) => {{
            cur_accum |= ($code as u32) << cur_bits;
            cur_bits += code_size;
            while cur_bits >= 8 {
                char_out((cur_accum & 0xFF) as u8, out, &mut pkt, &mut pkt_len);
                cur_accum >>= 8;
                cur_bits -= 8;
            }
            if free_ent > max_code || clear_flag {
                if clear_flag {
                    code_size = (init_code_size + 1) as i32;
                    max_code = (1 << code_size) - 1;
                    clear_flag = false;
                } else {
                    code_size += 1;
                    max_code = if code_size == 12 { 4096 } else { (1 << code_size) - 1 };
                }
            }
        }};
    }

    emit_code!(clear_code);
    if pixels.is_empty() {
        emit_code!(eof_code);
        if cur_bits > 0 {
            char_out((cur_accum & 0xFF) as u8, out, &mut pkt, &mut pkt_len);
        }
        flush_pkt(out, &pkt, &mut pkt_len);
        return;
    }

    let mut ent = pixels[0] as i32;
    for &raw_c in &pixels[1..] {
        let c = raw_c as i32;
        let fcode = (c << 12) + ent;
        let mut idx = ((c << 4) ^ ent) as usize % 5003;
        if htab[idx] == fcode {
            ent = codetab[idx];
            continue;
        } else if htab[idx] >= 0 {
            let disp = if idx == 0 { 1 } else { 5003 - idx };
            let mut found = false;
            loop {
                idx = if idx >= disp { idx - disp } else { idx + 5003 - disp };
                if htab[idx] == fcode {
                    ent = codetab[idx];
                    found = true;
                    break;
                }
                if htab[idx] < 0 {
                    break;
                }
            }
            if found {
                continue;
            }
        }
        emit_code!(ent);
        ent = c;
        if free_ent < 4096 {
            codetab[idx] = free_ent;
            free_ent += 1;
            htab[idx] = fcode;
        } else {
            htab.fill(-1);
            free_ent = clear_code + 2;
            clear_flag = true;
            emit_code!(clear_code);
        }
    }

    emit_code!(ent);
    emit_code!(eof_code);
    if cur_bits > 0 {
        char_out((cur_accum & 0xFF) as u8, out, &mut pkt, &mut pkt_len);
    }
    flush_pkt(out, &pkt, &mut pkt_len);
}
