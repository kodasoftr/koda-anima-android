//! Multiplatform Hardware Abstraction Layer (`platform-hal`).
//! Unifies Window, GPU, Stylus/Tablet, Storage, Audio, and Video Export traits across:
//! - Android (Vulkan / GLES 3.0+, JNI Stylus/Touch, Scoped Storage / SAF, MediaCodec)
//! - Windows (DirectX 12/11 / Vulkan / OpenGL / WARP, Windows Ink WM_POINTER + Wintab32, %APPDATA%, FFmpeg)
//! - Linux Debian (Mesa / OpenGL / Vulkan, XInput2 + Wayland Tablet zwp_tablet_v2, XDG, FFmpeg)

use serde::{Deserialize, Serialize};
use std::path::PathBuf;

#[cfg(target_os = "android")]
pub mod android;
#[cfg(target_os = "windows")]
pub mod windows;
#[cfg(all(not(target_os = "android"), not(target_os = "windows")))]
pub mod linux;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum PlatformKind {
    Android,
    Windows,
    LinuxDebian,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum GpuBackendKind {
    Vulkan,
    DirectX12,
    DirectX11,
    DirectX10,
    DirectX9,
    OpenGlDesktop,
    OpenGlEs3,
    WarpSoftware,
    MesaSoftware,
}

impl GpuBackendKind {
    pub fn as_str(&self) -> &'static str {
        match self {
            Self::Vulkan => "Vulkan",
            Self::DirectX12 => "DirectX 12",
            Self::DirectX11 => "DirectX 11",
            Self::DirectX10 => "DirectX 10",
            Self::DirectX9 => "DirectX 9",
            Self::OpenGlDesktop => "OpenGL Desktop",
            Self::OpenGlEs3 => "OpenGL ES 3.0+",
            Self::WarpSoftware => "WARP Software",
            Self::MesaSoftware => "Mesa llvmpipe (SW)",
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct GpuCapabilities {
    pub platform: PlatformKind,
    pub os_name: String,
    pub arch: String,
    pub cpu_name: String,
    pub cpu_cores: usize,
    pub ram_mb: u64,
    pub gpu_name: String,
    pub gpu_vendor: String,
    pub selected_backend: GpuBackendKind,
    pub available_backends: Vec<GpuBackendKind>,
    pub mesa_driver: Option<String>,
    pub vulkan_icd: Option<String>,
    pub dpi_scale: f32,
    pub notes: Vec<String>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum TabletBackendKind {
    AndroidMotionEvent,
    WindowsInkWmPointer,
    WindowsWintab32,
    LinuxXInput2,
    LinuxWaylandTabletV2,
    MouseFallback,
}

#[derive(Debug, Clone, Copy, PartialEq, Serialize, Deserialize)]
pub struct TabletEvent {
    pub backend: TabletBackendKind,
    pub pointer_id: u32,
    pub x: f32,
    pub y: f32,
    /// Normalized pressure `0.0..=1.0` derived from up to 8192 hardware levels.
    pub pressure: f32,
    pub raw_pressure_levels: u32,
    pub tilt_x_deg: f32,
    pub tilt_y_deg: f32,
    pub barrel_rotation_deg: f32,
    pub is_eraser_tip: bool,
    pub button_primary: bool,
    pub button_secondary: bool,
}

impl TabletEvent {
    pub fn normalize_pressure(raw: u32, max_levels: u32) -> f32 {
        if max_levels == 0 {
            return 1.0;
        }
        (raw as f32 / max_levels as f32).clamp(0.0, 1.0)
    }

    /// Maps hardware pressure through the chosen curve (`Linear`, `Soft`, `Hard`).
    pub fn apply_curve(&self, curve: &str) -> f32 {
        let p = self.pressure.clamp(0.0, 1.0);
        match curve {
            "Soft" => p.powf(0.65),
            "Hard" => p.powf(1.55),
            _ => p,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StoragePaths {
    pub config_dir: PathBuf,
    pub data_dir: PathBuf,
    pub projects_dir: PathBuf,
    pub brushes_dir: PathBuf,
    pub exports_dir: PathBuf,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum VideoContainer {
    Mp4H264,
    Mp4H265,
    Mov,
    WebM,
    Gif,
}

impl VideoContainer {
    pub fn extension(&self) -> &'static str {
        match self {
            Self::Mp4H264 | Self::Mp4H265 => "mp4",
            Self::Mov => "mov",
            Self::WebM => "webm",
            Self::Gif => "gif",
        }
    }

    pub fn ffmpeg_codec_args(&self) -> &'static [&'static str] {
        match self {
            Self::Mp4H264 => &["-c:v", "libx264", "-pix_fmt", "yuv420p", "-movflags", "+faststart"],
            Self::Mp4H265 => &["-c:v", "libx265", "-pix_fmt", "yuv420p", "-tag:v", "hvc1"],
            Self::Mov => &["-c:v", "prores_ks", "-profile:v", "3"],
            Self::WebM => &["-c:v", "libvpx-vp9", "-pix_fmt", "yuva420p"],
            Self::Gif => &["-vf", "split[s0][s1];[s0]palettegen[p];[s1][p]paletteuse"],
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct VideoExportSpec {
    pub width: u32,
    pub height: u32,
    pub fps: u32,
    pub container: VideoContainer,
    pub output_path: PathBuf,
    pub audio_path: Option<PathBuf>,
}

// -----------------------------------------------------------------------------
// Core HAL Traits
// -----------------------------------------------------------------------------

pub trait PlatformWindow {
    fn title(&self) -> &str;
    fn dpi_scale_factor(&self) -> f32;
    fn apply_dpi_awareness(&self);
}

pub trait PlatformGpu {
    fn probe_capabilities(&self) -> GpuCapabilities;
    fn apply_backend_env(&self, preferred: &str, caps: &GpuCapabilities);
}

pub trait PlatformTabletInput {
    fn active_backends(&self) -> Vec<TabletBackendKind>;
    fn max_pressure_levels(&self) -> u32 {
        8192
    }
    fn poll_events(&mut self) -> Vec<TabletEvent>;
}

pub trait PlatformStorage {
    fn resolve_paths(&self) -> StoragePaths;
    fn pick_open_file(&self, title: &str, extensions: &[&str]) -> Option<PathBuf>;
    fn pick_save_file(&self, title: &str, default_name: &str, extensions: &[&str]) -> Option<PathBuf>;
}

pub trait PlatformAudio {
    fn backend_name(&self) -> &'static str;
    fn default_sample_rate_hz(&self) -> u32 {
        48_000
    }
}

pub trait PlatformVideoExporter {
    fn backend_name(&self) -> &'static str;
    fn is_available(&self) -> bool;
    fn export_from_frames(&self, frames_dir: &PathBuf, spec: &VideoExportSpec) -> Result<PathBuf, String>;
}

/// Shared helper executing FFmpeg when available on Windows or Linux Debian.
#[cfg(not(target_os = "android"))]
pub fn run_ffmpeg_export(frames_dir: &PathBuf, spec: &VideoExportSpec) -> Result<PathBuf, String> {
    let pattern = frames_dir.join("frame_%05d.png");
    let mut cmd = std::process::Command::new("ffmpeg");
    cmd.arg("-y")
        .arg("-framerate")
        .arg(spec.fps.clamp(1, 120).to_string())
        .arg("-i")
        .arg(&pattern);
    if let Some(ref audio) = spec.audio_path {
        cmd.arg("-i").arg(audio).arg("-shortest");
    }
    for arg in spec.container.ffmpeg_codec_args() {
        cmd.arg(arg);
    }
    cmd.arg("-s")
        .arg(format!("{}x{}", spec.width.max(16), spec.height.max(16)))
        .arg(&spec.output_path);

    let out = cmd
        .output()
        .map_err(|e| format!("FFmpeg não encontrado no PATH ({}). Instale ffmpeg para exportar vídeo.", e))?;
    if !out.status.success() {
        let stderr = String::from_utf8_lossy(&out.stderr);
        return Err(format!("Falha ao codificar vídeo via FFmpeg: {}", stderr.trim()));
    }
    Ok(spec.output_path.clone())
}

pub fn active_platform_kind() -> PlatformKind {
    #[cfg(target_os = "android")]
    { PlatformKind::Android }
    #[cfg(target_os = "windows")]
    { PlatformKind::Windows }
    #[cfg(all(not(target_os = "android"), not(target_os = "windows")))]
    { PlatformKind::LinuxDebian }
}
