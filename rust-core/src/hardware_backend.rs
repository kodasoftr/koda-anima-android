use serde::{Deserialize, Serialize};
use std::ffi::c_void;
use std::os::raw::{c_char, c_int};
use std::sync::OnceLock;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum GpuBackendKind {
    Vulkan,
    OpenGlEs3,
    OpenGlEs2,
    Dx12,
    Dx11,
    OpenGlDesktop,
    SoftwareFallback,
}

impl GpuBackendKind {
    pub fn as_str(&self) -> &'static str {
        match self {
            GpuBackendKind::Vulkan => "VULKAN",
            GpuBackendKind::OpenGlEs3 => "OPENGL_ES_3",
            GpuBackendKind::OpenGlEs2 => "OPENGL_ES_2",
            GpuBackendKind::Dx12 => "DX12",
            GpuBackendKind::Dx11 => "DX11",
            GpuBackendKind::OpenGlDesktop => "OPENGL_DESKTOP",
            GpuBackendKind::SoftwareFallback => "SOFTWARE_FALLBACK",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum CpuSimdLevel {
    Aarch64DotProd,
    Aarch64Neon,
    ArmV7Neon,
    X86Avx2,
    X86Sse42,
    X86Sse41,
    Scalar,
}

impl CpuSimdLevel {
    pub fn as_str(&self) -> &'static str {
        match self {
            CpuSimdLevel::Aarch64DotProd => "AARCH64_DOTPROD",
            CpuSimdLevel::Aarch64Neon => "AARCH64_NEON",
            CpuSimdLevel::ArmV7Neon => "ARMV7_NEON",
            CpuSimdLevel::X86Avx2 => "X86_64_AVX2",
            CpuSimdLevel::X86Sse42 => "X86_64_SSE4_2",
            CpuSimdLevel::X86Sse41 => "X86_64_SSE4_1",
            CpuSimdLevel::Scalar => "SCALAR",
        }
    }

    pub fn lane_width(&self) -> usize {
        match self {
            CpuSimdLevel::X86Avx2 => 8,
            CpuSimdLevel::Aarch64DotProd
            | CpuSimdLevel::Aarch64Neon
            | CpuSimdLevel::ArmV7Neon
            | CpuSimdLevel::X86Sse42
            | CpuSimdLevel::X86Sse41 => 4,
            CpuSimdLevel::Scalar => 1,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum GpuTier {
    LowEntry,
    Mid,
    HighFlagship,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct HardwareCapabilitiesReport {
    pub target_os: String,
    pub target_arch: String,
    pub cpu_cores: usize,
    pub simd_level: CpuSimdLevel,
    pub simd_lanes: usize,
    pub active_gpu_backend: GpuBackendKind,
    pub fallback_chain: Vec<GpuBackendKind>,
    pub zero_copy_native_window: bool,
    pub gpu_vendor_hint: String,
    pub gpu_tier: GpuTier,
    pub max_texture_size: u32,
    pub max_fbo_resolution: u32,
    pub max_color_attachments: u32,
    pub msaa_samples: u32,
    pub supports_float_fbo: bool,
    pub supports_front_buffer_ext: bool,
    pub available_ram_mb: u32,
    pub display_max_hz: u32,
}

/// Parses Linux `/sys/devices/system/cpu/online` (e.g. `"0-7"` or `"0-3,6-7"`) cleanly without panics.
pub fn parse_online_cpu_cores() -> usize {
    if let Ok(raw) = std::fs::read_to_string("/sys/devices/system/cpu/online") {
        let mut count = 0usize;
        for part in raw.trim().split(',') {
            let trimmed = part.trim();
            if trimmed.is_empty() {
                continue;
            }
            if let Some((a, b)) = trimmed.split_once('-') {
                if let (Ok(start), Ok(end)) = (a.trim().parse::<usize>(), b.trim().parse::<usize>()) {
                    if end >= start {
                        count = count.saturating_add(end - start + 1);
                    }
                }
            } else if trimmed.parse::<usize>().is_ok() {
                count = count.saturating_add(1);
            }
        }
        if count > 0 {
            return count;
        }
    }
    std::thread::available_parallelism()
        .map(|n| n.get())
        .unwrap_or(2)
        .max(1)
}

/// Best-effort thread affinity binding for current worker thread.
/// Ignores EPERM / SELinux denials gracefully and returns `false` on unsupported paths.
pub fn apply_thread_affinity_best_effort(policy_code: &str) -> bool {
    #[cfg(target_os = "android")]
    {
        #[repr(C)]
        struct CpuSet([u64; 16]);
        extern "C" {
            fn sched_setaffinity(pid: c_int, cpusetsize: usize, mask: *const CpuSet) -> c_int;
        }
        let cores = parse_online_cpu_cores().clamp(1, 64);
        if cores <= 1 {
            return false;
        }
        let upper = policy_code.trim().to_ascii_uppercase();
        let mut mask_bits: u64 = 0;
        match upper.as_str() {
            "LITTLE_CORES_ONLY" | "ECO" => {
                let little_n = (cores / 2).max(1);
                for i in 0..little_n {
                    mask_bits |= 1u64 << i;
                }
            }
            "BIG_CORES_PREFERRED" | "TURBO" => {
                let big_start = cores / 2;
                for i in big_start..cores {
                    mask_bits |= 1u64 << i;
                }
            }
            _ => {
                for i in 0..cores {
                    mask_bits |= 1u64 << i;
                }
            }
        }
        if mask_bits == 0 {
            return false;
        }
        let mut set = CpuSet([0u64; 16]);
        set.0[0] = mask_bits;
        // SAFETY: `set` is stack-allocated 128-byte cpu_set_t passing valid size and current thread (`pid=0`).
        let rc = unsafe { sched_setaffinity(0, std::mem::size_of::<CpuSet>(), &set as *const CpuSet) };
        rc == 0
    }
    #[cfg(not(target_os = "android"))]
    {
        let _ = policy_code;
        false
    }
}

/// Detects the active CPU SIMD vector capability at runtime with zero panics.
pub fn detect_cpu_simd() -> CpuSimdLevel {
    #[cfg(target_arch = "aarch64")]
    {
        if std::arch::is_aarch64_feature_detected!("dotprod") {
            return CpuSimdLevel::Aarch64DotProd;
        }
        if std::arch::is_aarch64_feature_detected!("neon") {
            return CpuSimdLevel::Aarch64Neon;
        }
        return CpuSimdLevel::Scalar;
    }
    #[cfg(target_arch = "x86_64")]
    {
        if std::arch::is_x86_feature_detected!("avx2") {
            return CpuSimdLevel::X86Avx2;
        }
        if std::arch::is_x86_feature_detected!("sse4.2") {
            return CpuSimdLevel::X86Sse42;
        }
        if std::arch::is_x86_feature_detected!("sse4.1") {
            return CpuSimdLevel::X86Sse41;
        }
        return CpuSimdLevel::Scalar;
    }
    #[cfg(target_arch = "arm")]
    {
        if let Ok(info) = std::fs::read_to_string("/proc/cpuinfo") {
            let lower = info.to_ascii_lowercase();
            if lower.contains("neon") || lower.contains("asimd") {
                return CpuSimdLevel::ArmV7Neon;
            }
        }
        return CpuSimdLevel::Scalar;
    }
    #[allow(unreachable_code)]
    CpuSimdLevel::Scalar
}

/// Resolves the universal GPU backend priority chain and selects the primary backend.
/// - Android: Vulkan (Adreno/Mali/Xclipse) -> OpenGL ES 3.0 -> OpenGL ES 2.0 -> Software
/// - Desktop x86_64 (Intel HD/UHD/Iris/Arc, AMD Vega/RDNA, NVIDIA): Vulkan -> DX12 -> DX11 -> OpenGL -> Software
pub fn select_gpu_backend_chain(
    supports_vulkan: bool,
    gles_major: i32,
    gpu_renderer_hint: &str,
) -> (GpuBackendKind, Vec<GpuBackendKind>) {
    let lower = gpu_renderer_hint.to_ascii_lowercase();
    let is_emulator_sw =
        lower.contains("swiftshader") || lower.contains("llvmpipe") || lower.contains("lavapipe");

    #[cfg(target_os = "android")]
    {
        let chain = vec![
            GpuBackendKind::Vulkan,
            GpuBackendKind::OpenGlEs3,
            GpuBackendKind::OpenGlEs2,
            GpuBackendKind::SoftwareFallback,
        ];
        let active = if is_emulator_sw && !supports_vulkan {
            GpuBackendKind::SoftwareFallback
        } else if supports_vulkan {
            GpuBackendKind::Vulkan
        } else if gles_major >= 3 {
            GpuBackendKind::OpenGlEs3
        } else if gles_major >= 2 {
            GpuBackendKind::OpenGlEs2
        } else {
            GpuBackendKind::SoftwareFallback
        };
        return (active, chain);
    }

    #[cfg(not(target_os = "android"))]
    {
        let chain = vec![
            GpuBackendKind::Vulkan,
            GpuBackendKind::Dx12,
            GpuBackendKind::Dx11,
            GpuBackendKind::OpenGlDesktop,
            GpuBackendKind::SoftwareFallback,
        ];
        let active = if is_emulator_sw && !supports_vulkan {
            GpuBackendKind::SoftwareFallback
        } else if supports_vulkan {
            GpuBackendKind::Vulkan
        } else if cfg!(target_os = "windows") && gles_major >= 3 {
            GpuBackendKind::Dx12
        } else if cfg!(target_os = "windows") {
            GpuBackendKind::Dx11
        } else if gles_major >= 2 {
            GpuBackendKind::OpenGlDesktop
        } else {
            GpuBackendKind::SoftwareFallback
        };
        (active, chain)
    }
}

pub fn classify_gpu_tier(
    supports_vulkan: bool,
    gles_major: i32,
    gpu_renderer_hint: &str,
    max_texture_size: u32,
    available_ram_mb: u32,
) -> GpuTier {
    let lower = gpu_renderer_hint.to_ascii_lowercase();
    let is_legacy_tbdr = lower.contains("powervr")
        || lower.contains("mali-400")
        || lower.contains("mali-t")
        || lower.contains("adreno (tm) 3")
        || lower.contains("adreno 3")
        || lower.contains("adreno (tm) 4")
        || lower.contains("adreno 4")
        || lower.contains("swiftshader");

    if is_legacy_tbdr || gles_major < 3 || max_texture_size < 2048 || available_ram_mb < 900 {
        GpuTier::LowEntry
    } else if supports_vulkan
        && max_texture_size >= 4096
        && available_ram_mb >= 2048
        && !lower.contains("mali-g5")
    {
        GpuTier::HighFlagship
    } else {
        GpuTier::Mid
    }
}

pub fn probe_hardware_report(
    supports_vulkan: bool,
    gles_major: i32,
    gpu_renderer_hint: &str,
) -> HardwareCapabilitiesReport {
    probe_hardware_report_extended(
        supports_vulkan,
        gles_major,
        gpu_renderer_hint,
        4096,
        4,
        false,
        false,
        2048,
        60,
    )
}

#[allow(clippy::too_many_arguments)]
pub fn probe_hardware_report_extended(
    supports_vulkan: bool,
    gles_major: i32,
    gpu_renderer_hint: &str,
    max_texture_size: u32,
    max_color_attachments: u32,
    supports_float_fbo: bool,
    supports_front_buffer_ext: bool,
    available_ram_mb: u32,
    display_max_hz: u32,
) -> HardwareCapabilitiesReport {
    let simd = detect_cpu_simd();
    let cores = parse_online_cpu_cores();
    let (active_gpu, chain) =
        select_gpu_backend_chain(supports_vulkan, gles_major, gpu_renderer_hint);
    let safe_max_tex = max_texture_size.clamp(512, 16384);
    let tier = classify_gpu_tier(
        supports_vulkan,
        gles_major,
        gpu_renderer_hint,
        safe_max_tex,
        available_ram_mb,
    );
    let max_fbo_resolution = match tier {
        GpuTier::LowEntry => safe_max_tex.min(1024),
        GpuTier::Mid => safe_max_tex.min(2048),
        GpuTier::HighFlagship => safe_max_tex.min(4096),
    };
    let msaa_samples = match tier {
        GpuTier::LowEntry | GpuTier::Mid => 0,
        GpuTier::HighFlagship => 4,
    };

    HardwareCapabilitiesReport {
        target_os: std::env::consts::OS.to_string(),
        target_arch: std::env::consts::ARCH.to_string(),
        cpu_cores: cores,
        simd_level: simd,
        simd_lanes: simd.lane_width(),
        active_gpu_backend: active_gpu,
        fallback_chain: chain,
        zero_copy_native_window: has_ndk_native_window_support(),
        gpu_vendor_hint: gpu_renderer_hint.to_string(),
        gpu_tier: tier,
        max_texture_size: safe_max_tex,
        max_fbo_resolution,
        max_color_attachments: max_color_attachments.max(1),
        msaa_samples,
        supports_float_fbo,
        supports_front_buffer_ext,
        available_ram_mb,
        display_max_hz: display_max_hz.clamp(24, 240),
    }
}

/// Premultiplied Porter-Duff `SRC_OVER` row compositor dispatched dynamically across
/// ARM64 NEON, x86_64 AVX2/SSE4.2, or safe bounds-checked scalar lanes with zero heap allocations.
#[inline]
pub fn composite_premultiplied_row_simd(
    cov_row: &[f32],
    row_pixels: &mut [u32],
    base_color_argb: u32,
    max_stroke_opacity: f32,
) {
    let count = cov_row.len().min(row_pixels.len());
    if count == 0 || max_stroke_opacity <= 0.001 {
        return;
    }

    #[cfg(target_arch = "x86_64")]
    {
        if count >= 8 && std::arch::is_x86_feature_detected!("avx2") {
            // SAFETY: AVX2 availability verified via `is_x86_feature_detected!("avx2")`,
            // slice lengths clamped to `count` before indexing via exact chunks.
            unsafe {
                composite_row_avx2(
                    &cov_row[..count],
                    &mut row_pixels[..count],
                    base_color_argb,
                    max_stroke_opacity,
                );
            }
            return;
        }
        if count >= 4 && std::arch::is_x86_feature_detected!("sse4.1") {
            // SAFETY: SSE4.1 availability verified at runtime; lengths clamped to `count`.
            unsafe {
                composite_row_sse41(
                    &cov_row[..count],
                    &mut row_pixels[..count],
                    base_color_argb,
                    max_stroke_opacity,
                );
            }
            return;
        }
    }

    #[cfg(target_arch = "aarch64")]
    {
        if count >= 4 && std::arch::is_aarch64_feature_detected!("neon") {
            // SAFETY: NEON runtime feature detected and lengths are bounded by `count`.
            unsafe {
                composite_row_neon(
                    &cov_row[..count],
                    &mut row_pixels[..count],
                    base_color_argb,
                    max_stroke_opacity,
                );
            }
            return;
        }
    }

    composite_row_scalar(&cov_row[..count], &mut row_pixels[..count], base_color_argb, max_stroke_opacity);
}

#[inline(always)]
fn composite_pixel_scalar(
    dst_px: &mut u32,
    cov: f32,
    base_r: f32,
    base_g: f32,
    base_b: f32,
    max_stroke_opacity: f32,
) {
    if cov <= 0.001 {
        return;
    }
    let src_a = (cov * max_stroke_opacity).clamp(0.0, 1.0);
    if src_a <= 0.001 {
        return;
    }
    let dst = *dst_px;
    let dst_a = ((dst >> 24) & 0xFF) as f32 * (1.0 / 255.0);
    let dst_r = ((dst >> 16) & 0xFF) as f32;
    let dst_g = ((dst >> 8) & 0xFF) as f32;
    let dst_b = (dst & 0xFF) as f32;

    let inv_src = 1.0 - src_a;
    let out_a = (src_a + dst_a * inv_src).clamp(0.0, 1.0);
    let out_r_pm = base_r * src_a + (dst_r * dst_a) * inv_src;
    let out_g_pm = base_g * src_a + (dst_g * dst_a) * inv_src;
    let out_b_pm = base_b * src_a + (dst_b * dst_a) * inv_src;

    let inv_out = if out_a > 1e-4 { 1.0 / out_a } else { 0.0 };
    let out_r = (out_r_pm * inv_out).round().clamp(0.0, 255.0) as u32;
    let out_g = (out_g_pm * inv_out).round().clamp(0.0, 255.0) as u32;
    let out_b = (out_b_pm * inv_out).round().clamp(0.0, 255.0) as u32;
    let out_a_u8 = (out_a * 255.0).round().clamp(0.0, 255.0) as u32;
    *dst_px = (out_a_u8 << 24) | (out_r << 16) | (out_g << 8) | out_b;
}

fn composite_row_scalar(
    cov_row: &[f32],
    row_pixels: &mut [u32],
    base_color_argb: u32,
    max_stroke_opacity: f32,
) {
    let base_r = ((base_color_argb >> 16) & 0xFF) as f32;
    let base_g = ((base_color_argb >> 8) & 0xFF) as f32;
    let base_b = (base_color_argb & 0xFF) as f32;
    for (dst_px, &cov) in row_pixels.iter_mut().zip(cov_row.iter()) {
        composite_pixel_scalar(dst_px, cov, base_r, base_g, base_b, max_stroke_opacity);
    }
}

#[cfg(target_arch = "aarch64")]
#[target_feature(enable = "neon")]
unsafe fn composite_row_neon(
    cov_row: &[f32],
    row_pixels: &mut [u32],
    base_color_argb: u32,
    max_stroke_opacity: f32,
) {
    use std::arch::aarch64::*;
    let base_r = ((base_color_argb >> 16) & 0xFF) as f32;
    let base_g = ((base_color_argb >> 8) & 0xFF) as f32;
    let base_b = (base_color_argb & 0xFF) as f32;

    let v_max_op = vdupq_n_f32(max_stroke_opacity);
    let v_zero = vdupq_n_f32(0.0);
    let v_one = vdupq_n_f32(1.0);
    let v_255 = vdupq_n_f32(255.0);
    let v_inv_255 = vdupq_n_f32(1.0 / 255.0);
    let v_eps = vdupq_n_f32(1e-4);
    let v_base_r = vdupq_n_f32(base_r);
    let v_base_g = vdupq_n_f32(base_g);
    let v_base_b = vdupq_n_f32(base_b);

    let mut cov_chunks = cov_row.chunks_exact(4);
    let mut px_chunks = row_pixels.chunks_exact_mut(4);
    for (c4, p4) in (&mut cov_chunks).zip(&mut px_chunks) {
        if c4[0] <= 0.001 && c4[1] <= 0.001 && c4[2] <= 0.001 && c4[3] <= 0.001 {
            continue;
        }
        let v_cov = vld1q_f32(c4.as_ptr());
        let v_src_a = vminq_f32(vmaxq_f32(vmulq_f32(v_cov, v_max_op), v_zero), v_one);
        let v_inv_src = vsubq_f32(v_one, v_src_a);

        let dst_a_arr = [
            ((p4[0] >> 24) & 0xFF) as f32,
            ((p4[1] >> 24) & 0xFF) as f32,
            ((p4[2] >> 24) & 0xFF) as f32,
            ((p4[3] >> 24) & 0xFF) as f32,
        ];
        let dst_r_arr = [
            ((p4[0] >> 16) & 0xFF) as f32,
            ((p4[1] >> 16) & 0xFF) as f32,
            ((p4[2] >> 16) & 0xFF) as f32,
            ((p4[3] >> 16) & 0xFF) as f32,
        ];
        let dst_g_arr = [
            ((p4[0] >> 8) & 0xFF) as f32,
            ((p4[1] >> 8) & 0xFF) as f32,
            ((p4[2] >> 8) & 0xFF) as f32,
            ((p4[3] >> 8) & 0xFF) as f32,
        ];
        let dst_b_arr = [
            (p4[0] & 0xFF) as f32,
            (p4[1] & 0xFF) as f32,
            (p4[2] & 0xFF) as f32,
            (p4[3] & 0xFF) as f32,
        ];

        let v_dst_a = vmulq_f32(vld1q_f32(dst_a_arr.as_ptr()), v_inv_255);
        let v_dst_r = vld1q_f32(dst_r_arr.as_ptr());
        let v_dst_g = vld1q_f32(dst_g_arr.as_ptr());
        let v_dst_b = vld1q_f32(dst_b_arr.as_ptr());

        let v_dst_pm_factor = vmulq_f32(v_dst_a, v_inv_src);
        let v_out_a = vminq_f32(vmaxq_f32(vaddq_f32(v_src_a, v_dst_pm_factor), v_zero), v_one);

        let v_out_r_pm = vaddq_f32(vmulq_f32(v_base_r, v_src_a), vmulq_f32(v_dst_r, v_dst_pm_factor));
        let v_out_g_pm = vaddq_f32(vmulq_f32(v_base_g, v_src_a), vmulq_f32(v_dst_g, v_dst_pm_factor));
        let v_out_b_pm = vaddq_f32(vmulq_f32(v_base_b, v_src_a), vmulq_f32(v_dst_b, v_dst_pm_factor));

        let safe_a = vmaxq_f32(v_out_a, v_eps);
        let v_inv_out = vdivq_f32(v_one, safe_a);
        let mask_nz = vcgtq_f32(v_out_a, v_eps);

        let r_un = vminq_f32(vmaxq_f32(vmulq_f32(v_out_r_pm, v_inv_out), v_zero), v_255);
        let g_un = vminq_f32(vmaxq_f32(vmulq_f32(v_out_g_pm, v_inv_out), v_zero), v_255);
        let b_un = vminq_f32(vmaxq_f32(vmulq_f32(v_out_b_pm, v_inv_out), v_zero), v_255);
        let a_un = vminq_f32(vmaxq_f32(vmulq_f32(v_out_a, v_255), v_zero), v_255);

        let r_u32 = vcvtq_u32_f32(vrndnq_f32(vbslq_f32(mask_nz, r_un, v_zero)));
        let g_u32 = vcvtq_u32_f32(vrndnq_f32(vbslq_f32(mask_nz, g_un, v_zero)));
        let b_u32 = vcvtq_u32_f32(vrndnq_f32(vbslq_f32(mask_nz, b_un, v_zero)));
        let a_u32 = vcvtq_u32_f32(vrndnq_f32(a_un));

        let mut r_out = [0u32; 4];
        let mut g_out = [0u32; 4];
        let mut b_out = [0u32; 4];
        let mut a_out = [0u32; 4];
        vst1q_u32(r_out.as_mut_ptr(), r_u32);
        vst1q_u32(g_out.as_mut_ptr(), g_u32);
        vst1q_u32(b_out.as_mut_ptr(), b_u32);
        vst1q_u32(a_out.as_mut_ptr(), a_u32);

        for lane in 0..4 {
            if c4[lane] > 0.001 {
                p4[lane] = (a_out[lane] << 24)
                    | (r_out[lane] << 16)
                    | (g_out[lane] << 8)
                    | b_out[lane];
            }
        }
    }

    for (dst_px, &cov) in px_chunks.into_remainder().iter_mut().zip(cov_chunks.remainder().iter()) {
        composite_pixel_scalar(dst_px, cov, base_r, base_g, base_b, max_stroke_opacity);
    }
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2")]
unsafe fn composite_row_avx2(
    cov_row: &[f32],
    row_pixels: &mut [u32],
    base_color_argb: u32,
    max_stroke_opacity: f32,
) {
    use std::arch::x86_64::*;
    let base_r = ((base_color_argb >> 16) & 0xFF) as f32;
    let base_g = ((base_color_argb >> 8) & 0xFF) as f32;
    let base_b = (base_color_argb & 0xFF) as f32;

    let v_max_op = _mm256_set1_ps(max_stroke_opacity);
    let v_zero = _mm256_setzero_ps();
    let v_one = _mm256_set1_ps(1.0);
    let v_255 = _mm256_set1_ps(255.0);
    let v_inv_255 = _mm256_set1_ps(1.0 / 255.0);
    let v_eps = _mm256_set1_ps(1e-4);
    let v_base_r = _mm256_set1_ps(base_r);
    let v_base_g = _mm256_set1_ps(base_g);
    let v_base_b = _mm256_set1_ps(base_b);
    let mask_ff = _mm256_set1_epi32(0xFF);

    let mut cov_chunks = cov_row.chunks_exact(8);
    let mut px_chunks = row_pixels.chunks_exact_mut(8);
    for (c8, p8) in (&mut cov_chunks).zip(&mut px_chunks) {
        if c8.iter().all(|&c| c <= 0.001) {
            continue;
        }
        let v_cov = _mm256_loadu_ps(c8.as_ptr());
        let v_src_a = _mm256_min_ps(_mm256_max_ps(_mm256_mul_ps(v_cov, v_max_op), v_zero), v_one);
        let v_inv_src = _mm256_sub_ps(v_one, v_src_a);

        let v_px = _mm256_loadu_si256(p8.as_ptr() as *const __m256i);
        let v_dst_a = _mm256_mul_ps(
            _mm256_cvtepi32_ps(_mm256_and_si256(_mm256_srli_epi32(v_px, 24), mask_ff)),
            v_inv_255,
        );
        let v_dst_r = _mm256_cvtepi32_ps(_mm256_and_si256(_mm256_srli_epi32(v_px, 16), mask_ff));
        let v_dst_g = _mm256_cvtepi32_ps(_mm256_and_si256(_mm256_srli_epi32(v_px, 8), mask_ff));
        let v_dst_b = _mm256_cvtepi32_ps(_mm256_and_si256(v_px, mask_ff));

        let v_dst_pm_factor = _mm256_mul_ps(v_dst_a, v_inv_src);
        let v_out_a = _mm256_min_ps(_mm256_max_ps(_mm256_add_ps(v_src_a, v_dst_pm_factor), v_zero), v_one);

        let v_out_r_pm = _mm256_add_ps(_mm256_mul_ps(v_base_r, v_src_a), _mm256_mul_ps(v_dst_r, v_dst_pm_factor));
        let v_out_g_pm = _mm256_add_ps(_mm256_mul_ps(v_base_g, v_src_a), _mm256_mul_ps(v_dst_g, v_dst_pm_factor));
        let v_out_b_pm = _mm256_add_ps(_mm256_mul_ps(v_base_b, v_src_a), _mm256_mul_ps(v_dst_b, v_dst_pm_factor));

        let mask_nz = _mm256_cmp_ps(v_out_a, v_eps, _CMP_GT_OQ);
        let v_inv_out = _mm256_and_ps(mask_nz, _mm256_div_ps(v_one, _mm256_max_ps(v_out_a, v_eps)));

        let r_i = _mm256_cvtps_epi32(_mm256_min_ps(_mm256_max_ps(_mm256_mul_ps(v_out_r_pm, v_inv_out), v_zero), v_255));
        let g_i = _mm256_cvtps_epi32(_mm256_min_ps(_mm256_max_ps(_mm256_mul_ps(v_out_g_pm, v_inv_out), v_zero), v_255));
        let b_i = _mm256_cvtps_epi32(_mm256_min_ps(_mm256_max_ps(_mm256_mul_ps(v_out_b_pm, v_inv_out), v_zero), v_255));
        let a_i = _mm256_cvtps_epi32(_mm256_min_ps(_mm256_max_ps(_mm256_mul_ps(v_out_a, v_255), v_zero), v_255));

        let packed = _mm256_or_si256(
            _mm256_or_si256(_mm256_slli_epi32(a_i, 24), _mm256_slli_epi32(r_i, 16)),
            _mm256_or_si256(_mm256_slli_epi32(g_i, 8), b_i),
        );
        let mut out8 = [0u32; 8];
        _mm256_storeu_si256(out8.as_mut_ptr() as *mut __m256i, packed);
        for (dst_px, (&cov, &new_px)) in p8.iter_mut().zip(c8.iter().zip(out8.iter())) {
            if cov > 0.001 {
                *dst_px = new_px;
            }
        }
    }

    for (dst_px, &cov) in px_chunks.into_remainder().iter_mut().zip(cov_chunks.remainder().iter()) {
        composite_pixel_scalar(dst_px, cov, base_r, base_g, base_b, max_stroke_opacity);
    }
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "sse4.1")]
unsafe fn composite_row_sse41(
    cov_row: &[f32],
    row_pixels: &mut [u32],
    base_color_argb: u32,
    max_stroke_opacity: f32,
) {
    use std::arch::x86_64::*;
    let base_r = ((base_color_argb >> 16) & 0xFF) as f32;
    let base_g = ((base_color_argb >> 8) & 0xFF) as f32;
    let base_b = (base_color_argb & 0xFF) as f32;

    let v_max_op = _mm_set1_ps(max_stroke_opacity);
    let v_zero = _mm_setzero_ps();
    let v_one = _mm_set1_ps(1.0);
    let v_255 = _mm_set1_ps(255.0);
    let v_inv_255 = _mm_set1_ps(1.0 / 255.0);
    let v_eps = _mm_set1_ps(1e-4);
    let v_base_r = _mm_set1_ps(base_r);
    let v_base_g = _mm_set1_ps(base_g);
    let v_base_b = _mm_set1_ps(base_b);
    let mask_ff = _mm_set1_epi32(0xFF);

    let mut cov_chunks = cov_row.chunks_exact(4);
    let mut px_chunks = row_pixels.chunks_exact_mut(4);
    for (c4, p4) in (&mut cov_chunks).zip(&mut px_chunks) {
        if c4.iter().all(|&c| c <= 0.001) {
            continue;
        }
        let v_cov = _mm_loadu_ps(c4.as_ptr());
        let v_src_a = _mm_min_ps(_mm_max_ps(_mm_mul_ps(v_cov, v_max_op), v_zero), v_one);
        let v_inv_src = _mm_sub_ps(v_one, v_src_a);

        let v_px = _mm_loadu_si128(p4.as_ptr() as *const __m128i);
        let v_dst_a = _mm_mul_ps(
            _mm_cvtepi32_ps(_mm_and_si128(_mm_srli_epi32(v_px, 24), mask_ff)),
            v_inv_255,
        );
        let v_dst_r = _mm_cvtepi32_ps(_mm_and_si128(_mm_srli_epi32(v_px, 16), mask_ff));
        let v_dst_g = _mm_cvtepi32_ps(_mm_and_si128(_mm_srli_epi32(v_px, 8), mask_ff));
        let v_dst_b = _mm_cvtepi32_ps(_mm_and_si128(v_px, mask_ff));

        let v_dst_pm_factor = _mm_mul_ps(v_dst_a, v_inv_src);
        let v_out_a = _mm_min_ps(_mm_max_ps(_mm_add_ps(v_src_a, v_dst_pm_factor), v_zero), v_one);

        let v_out_r_pm = _mm_add_ps(_mm_mul_ps(v_base_r, v_src_a), _mm_mul_ps(v_dst_r, v_dst_pm_factor));
        let v_out_g_pm = _mm_add_ps(_mm_mul_ps(v_base_g, v_src_a), _mm_mul_ps(v_dst_g, v_dst_pm_factor));
        let v_out_b_pm = _mm_add_ps(_mm_mul_ps(v_base_b, v_src_a), _mm_mul_ps(v_dst_b, v_dst_pm_factor));

        let mask_nz = _mm_cmpgt_ps(v_out_a, v_eps);
        let v_inv_out = _mm_and_ps(mask_nz, _mm_div_ps(v_one, _mm_max_ps(v_out_a, v_eps)));

        let r_i = _mm_cvtps_epi32(_mm_min_ps(_mm_max_ps(_mm_mul_ps(v_out_r_pm, v_inv_out), v_zero), v_255));
        let g_i = _mm_cvtps_epi32(_mm_min_ps(_mm_max_ps(_mm_mul_ps(v_out_g_pm, v_inv_out), v_zero), v_255));
        let b_i = _mm_cvtps_epi32(_mm_min_ps(_mm_max_ps(_mm_mul_ps(v_out_b_pm, v_inv_out), v_zero), v_255));
        let a_i = _mm_cvtps_epi32(_mm_min_ps(_mm_max_ps(_mm_mul_ps(v_out_a, v_255), v_zero), v_255));

        let packed = _mm_or_si128(
            _mm_or_si128(_mm_slli_epi32(a_i, 24), _mm_slli_epi32(r_i, 16)),
            _mm_or_si128(_mm_slli_epi32(g_i, 8), b_i),
        );
        let mut out4 = [0u32; 4];
        _mm_storeu_si128(out4.as_mut_ptr() as *mut __m128i, packed);
        for (dst_px, (&cov, &new_px)) in p4.iter_mut().zip(c4.iter().zip(out4.iter())) {
            if cov > 0.001 {
                *dst_px = new_px;
            }
        }
    }

    for (dst_px, &cov) in px_chunks.into_remainder().iter_mut().zip(cov_chunks.remainder().iter()) {
        composite_pixel_scalar(dst_px, cov, base_r, base_g, base_b, max_stroke_opacity);
    }
}

// --- Zero-Copy Android NDK ANativeWindow Dirty-Rect Surface Bridge ---

#[repr(C)]
struct NativeWindowBuffer {
    width: i32,
    height: i32,
    stride: i32,
    format: i32,
    bits: *mut c_void,
    reserved: [u32; 6],
}

#[repr(C)]
struct NativeRect {
    left: i32,
    top: i32,
    right: i32,
    bottom: i32,
}

#[cfg(target_os = "android")]
struct NdkWindowApi {
    from_surface: unsafe extern "C" fn(*mut c_void, *mut c_void) -> *mut c_void,
    release: unsafe extern "C" fn(*mut c_void),
    lock: unsafe extern "C" fn(*mut c_void, *mut NativeWindowBuffer, *mut NativeRect) -> c_int,
    unlock_and_post: unsafe extern "C" fn(*mut c_void) -> c_int,
    set_buffers_geometry: unsafe extern "C" fn(*mut c_void, i32, i32, i32) -> c_int,
}

#[cfg(target_os = "android")]
unsafe impl Send for NdkWindowApi {}
#[cfg(target_os = "android")]
unsafe impl Sync for NdkWindowApi {}

#[cfg(target_os = "android")]
extern "C" {
    fn dlopen(filename: *const c_char, flags: c_int) -> *mut c_void;
    fn dlsym(handle: *mut c_void, symbol: *const c_char) -> *mut c_void;
}

#[cfg(target_os = "android")]
fn resolve_ndk_window_api() -> Option<&'static NdkWindowApi> {
    static API: OnceLock<Option<NdkWindowApi>> = OnceLock::new();
    API.get_or_init(|| unsafe {
        const RTLD_LAZY: c_int = 1;
        let handle = dlopen(b"libandroid.so\0".as_ptr() as *const c_char, RTLD_LAZY);
        if handle.is_null() {
            return None;
        }
        let p_from = dlsym(handle, b"ANativeWindow_fromSurface\0".as_ptr() as *const c_char);
        let p_rel = dlsym(handle, b"ANativeWindow_release\0".as_ptr() as *const c_char);
        let p_lock = dlsym(handle, b"ANativeWindow_lock\0".as_ptr() as *const c_char);
        let p_unlock = dlsym(handle, b"ANativeWindow_unlockAndPost\0".as_ptr() as *const c_char);
        let p_geom = dlsym(handle, b"ANativeWindow_setBuffersGeometry\0".as_ptr() as *const c_char);
        if p_from.is_null() || p_rel.is_null() || p_lock.is_null() || p_unlock.is_null() || p_geom.is_null() {
            return None;
        }
        Some(NdkWindowApi {
            from_surface: std::mem::transmute(p_from),
            release: std::mem::transmute(p_rel),
            lock: std::mem::transmute(p_lock),
            unlock_and_post: std::mem::transmute(p_unlock),
            set_buffers_geometry: std::mem::transmute(p_geom),
        })
    })
    .as_ref()
}

pub fn has_ndk_native_window_support() -> bool {
    #[cfg(target_os = "android")]
    {
        return resolve_ndk_window_api().is_some();
    }
    #[cfg(not(target_os = "android"))]
    {
        false
    }
}

/// Blits only the modified dirty rectangle from `src_rgba` directly into an Android `Surface`
/// via NDK `ANativeWindow_lock` + `ANativeWindow_unlockAndPost` with zero intermediate heap allocations.
///
/// # Safety
/// `jni_env_ptr` and `surface_jobject` must be valid JNI pointers for an `android.view.Surface`
/// during the active call frame.
pub unsafe fn blit_dirty_rect_to_android_surface(
    jni_env_ptr: *mut c_void,
    surface_jobject: *mut c_void,
    src_rgba: &[u32],
    src_w: usize,
    src_h: usize,
    min_x: usize,
    min_y: usize,
    max_x: usize,
    max_y: usize,
) -> bool {
    #[cfg(not(target_os = "android"))]
    {
        let _ = (jni_env_ptr, surface_jobject, src_rgba, src_w, src_h, min_x, min_y, max_x, max_y);
        false
    }
    #[cfg(target_os = "android")]
    {
        const WINDOW_FORMAT_RGBA_8888: i32 = 1;
        const WINDOW_FORMAT_RGBX_8888: i32 = 2;
        if jni_env_ptr.is_null()
            || surface_jobject.is_null()
            || src_w == 0
            || src_h == 0
            || src_w > i32::MAX as usize
            || src_h > i32::MAX as usize
        {
            return false;
        }
        let Some(src_pixels) = src_w.checked_mul(src_h) else {
            return false;
        };
        if src_rgba.len() < src_pixels {
            return false;
        }
        let Some(api) = resolve_ndk_window_api() else {
            return false;
        };
        let win = (api.from_surface)(jni_env_ptr, surface_jobject);
        if win.is_null() {
            return false;
        }
        let geom_rc = (api.set_buffers_geometry)(win, src_w as i32, src_h as i32, WINDOW_FORMAT_RGBA_8888);
        if geom_rc != 0 {
            // Still attempt lock only if existing buffer format is verified RGBA_8888/RGBX_8888 below.
        }

        let rx0 = min_x.min(src_w.saturating_sub(1));
        let ry0 = min_y.min(src_h.saturating_sub(1));
        let rx1 = max_x.clamp(rx0, src_w.saturating_sub(1));
        let ry1 = max_y.clamp(ry0, src_h.saturating_sub(1));

        let mut rect = NativeRect {
            left: rx0.min(i32::MAX as usize) as i32,
            top: ry0.min(i32::MAX as usize) as i32,
            right: rx1.saturating_add(1).min(i32::MAX as usize) as i32,
            bottom: ry1.saturating_add(1).min(i32::MAX as usize) as i32,
        };
        let mut buf = NativeWindowBuffer {
            width: 0,
            height: 0,
            stride: 0,
            format: 0,
            bits: std::ptr::null_mut(),
            reserved: [0; 6],
        };
        let locked = (api.lock)(win, &mut buf, &mut rect);
        let format_ok = buf.format == WINDOW_FORMAT_RGBA_8888 || buf.format == WINDOW_FORMAT_RGBX_8888;
        let ptr_aligned = !buf.bits.is_null() && (buf.bits as usize) % std::mem::align_of::<u32>() == 0;
        if locked != 0
            || !format_ok
            || !ptr_aligned
            || buf.stride <= 0
            || buf.width <= 0
            || buf.height <= 0
            || buf.stride < buf.width
        {
            if locked == 0 {
                let _ = (api.unlock_and_post)(win);
            }
            (api.release)(win);
            return false;
        }

        let dst_stride = buf.stride as usize;
        let dst_h = buf.height as usize;
        let dst_w = buf.width as usize;
        let Some(total_dst) = dst_stride.checked_mul(dst_h) else {
            let _ = (api.unlock_and_post)(win);
            (api.release)(win);
            return false;
        };
        let safe_rx0 = rx0.min(dst_w.saturating_sub(1));
        let safe_ry0 = ry0.min(dst_h.saturating_sub(1));
        let safe_rx1 = rx1.min(dst_w.saturating_sub(1));
        let safe_ry1 = ry1.min(dst_h.saturating_sub(1));
        let dst_slice = std::slice::from_raw_parts_mut(buf.bits as *mut u32, total_dst);

        if safe_rx1 >= safe_rx0 && safe_ry1 >= safe_ry0 {
            let copy_w = safe_rx1 - safe_rx0 + 1;
            for y in safe_ry0..=safe_ry1 {
                let Some(s_off) = y.checked_mul(src_w).and_then(|o| o.checked_add(safe_rx0)) else {
                    break;
                };
                let Some(d_off) = y.checked_mul(dst_stride).and_then(|o| o.checked_add(safe_rx0)) else {
                    break;
                };
                let (Some(s_end), Some(d_end)) = (s_off.checked_add(copy_w), d_off.checked_add(copy_w)) else {
                    break;
                };
                if let (Some(src_row), Some(dst_row)) = (
                    src_rgba.get(s_off..s_end),
                    dst_slice.get_mut(d_off..d_end),
                ) {
                    dst_row.copy_from_slice(src_row);
                }
            }
        }

        let ok = (api.unlock_and_post)(win) == 0;
        (api.release)(win);
        ok
    }
}
