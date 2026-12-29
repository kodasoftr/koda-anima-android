//! Linux Debian HAL implementation (X11 + Wayland):
//! - GPU: Vulkan (Mesa RADV/ANV / NVIDIA) -> OpenGL (Mesa radeonsi/iris/nouveau) -> llvmpipe
//! - Tablet/Stylus: XInput2 (X11/Xorg) & Wayland Tablet Protocol (`zwp_tablet_v2`) detection
//! - Storage: XDG `~/.config/kodanima` and `~/.local/share/kodanima` + native GTK/Portal `rfd` dialogs
//! - Audio: PipeWire / ALSA
//! - Video Export: FFmpeg (`mp4`, `mov`, `webm`, `gif`)

use std::fs;
use std::path::{Path, PathBuf};
use std::process::Command;

use crate::{
    run_ffmpeg_export, GpuBackendKind, GpuCapabilities, PlatformAudio, PlatformGpu, PlatformKind,
    PlatformStorage, PlatformTabletInput, PlatformVideoExporter, PlatformWindow, StoragePaths,
    TabletBackendKind, TabletEvent, VideoExportSpec,
};

pub struct LinuxDebianHal {
    pub title: String,
    pub dpi_scale: f32,
    pending_events: Vec<TabletEvent>,
}

impl Default for LinuxDebianHal {
    fn default() -> Self {
        Self {
            title: "Kodanima 2D/3D Studio (Linux Debian)".to_string(),
            dpi_scale: 1.0,
            pending_events: Vec::new(),
        }
    }
}

impl LinuxDebianHal {
    pub fn is_wayland_session() -> bool {
        std::env::var("XDG_SESSION_TYPE").map(|s| s.eq_ignore_ascii_case("wayland")).unwrap_or(false)
            || std::env::var_os("WAYLAND_DISPLAY").is_some()
    }

    pub fn push_tablet_event(&mut self, ev: TabletEvent) {
        self.pending_events.push(ev);
    }
}

fn cmd_out(program: &str, args: &[&str]) -> Option<String> {
    let out = Command::new(program).args(args).output().ok()?;
    if !out.status.success() {
        return None;
    }
    let s = String::from_utf8_lossy(&out.stdout).trim().to_string();
    if s.is_empty() { None } else { Some(s) }
}

fn read_cpu_name() -> String {
    if let Ok(text) = fs::read_to_string("/proc/cpuinfo") {
        for line in text.lines() {
            if let Some(rest) = line.strip_prefix("model name") {
                if let Some(val) = rest.split(':').nth(1) {
                    let t = val.trim();
                    if !t.is_empty() { return t.to_string(); }
                }
            }
        }
    }
    std::env::consts::ARCH.to_string()
}

fn read_ram_mb() -> u64 {
    fs::read_to_string("/proc/meminfo")
        .ok()
        .and_then(|c| {
            c.lines()
                .find(|l| l.starts_with("MemTotal:"))
                .and_then(|l| l.split_whitespace().nth(1))
                .and_then(|n| n.parse::<u64>().ok())
                .map(|kb| kb / 1024)
        })
        .unwrap_or(0)
}

fn find_vulkan_icd(vendor: &str) -> Option<String> {
    let needle = match vendor {
        "AMD" => "radeon",
        "INTEL" => "intel",
        "NVIDIA" => "nvidia",
        _ => "lvp",
    };
    let mut all = Vec::new();
    for dir in ["/usr/share/vulkan/icd.d", "/etc/vulkan/icd.d"] {
        if let Ok(entries) = fs::read_dir(dir) {
            for e in entries.flatten() {
                let p = e.path();
                if p.extension().and_then(|s| s.to_str()) == Some("json") {
                    all.push(p.to_string_lossy().to_string());
                }
            }
        }
    }
    all.iter()
        .find(|p| p.to_ascii_lowercase().contains(needle))
        .cloned()
        .or_else(|| all.into_iter().next())
}

impl PlatformWindow for LinuxDebianHal {
    fn title(&self) -> &str { &self.title }
    fn dpi_scale_factor(&self) -> f32 { self.dpi_scale }
    fn apply_dpi_awareness(&self) {}
}

impl PlatformGpu for LinuxDebianHal {
    fn probe_capabilities(&self) -> GpuCapabilities {
        let mut gpu_name = "Mesa Software (llvmpipe)".to_string();
        if let Some(out) = cmd_out("lspci", &["-nn"]) {
            for line in out.lines() {
                let l = line.to_ascii_lowercase();
                if l.contains("vga compatible controller") || l.contains("3d controller") || l.contains("display controller") {
                    let parsed = line.split(':').skip(2).collect::<Vec<_>>().join(":").trim().to_string();
                    if !parsed.is_empty() {
                        gpu_name = parsed;
                        break;
                    }
                }
            }
        }
        let u = gpu_name.to_ascii_uppercase();
        let gpu_vendor = if u.contains("NVIDIA") {
            "NVIDIA"
        } else if u.contains("AMD") || u.contains("RADEON") {
            "AMD"
        } else if u.contains("INTEL") || u.contains("IRIS") || u.contains("UHD") || u.contains("ARC") {
            "INTEL"
        } else {
            "MESA_SOFTWARE"
        }
        .to_string();

        let mesa_driver = match gpu_vendor.as_str() {
            "AMD" => "radeonsi / radv (Mesa)",
            "INTEL" => "iris / anv (Mesa)",
            "NVIDIA" if Path::new("/proc/driver/nvidia/version").exists() => "nvidia proprietary",
            "NVIDIA" => "nouveau / zink (Mesa)",
            _ => "llvmpipe (Mesa Software)",
        }
        .to_string();

        let icd = find_vulkan_icd(&gpu_vendor);
        let vk_avail = icd.is_some()
            || Path::new("/usr/lib/x86_64-linux-gnu/libvulkan.so.1").exists()
            || Path::new("/usr/lib/aarch64-linux-gnu/libvulkan.so.1").exists();
        let gl_avail = Path::new("/usr/lib/x86_64-linux-gnu/libGL.so.1").exists()
            || Path::new("/usr/lib/x86_64-linux-gnu/libEGL.so.1").exists();

        let mut avail = Vec::new();
        if vk_avail { avail.push(GpuBackendKind::Vulkan); }
        if gl_avail { avail.push(GpuBackendKind::OpenGlDesktop); }
        avail.push(GpuBackendKind::MesaSoftware);

        let selected = if vk_avail && gpu_vendor != "MESA_SOFTWARE" {
            GpuBackendKind::Vulkan
        } else if gl_avail && gpu_vendor != "MESA_SOFTWARE" {
            GpuBackendKind::OpenGlDesktop
        } else {
            GpuBackendKind::MesaSoftware
        };

        let os_name = fs::read_to_string("/etc/os-release")
            .ok()
            .and_then(|c| {
                c.lines()
                    .find(|l| l.starts_with("PRETTY_NAME="))
                    .map(|l| l.trim_start_matches("PRETTY_NAME=").trim_matches('"').to_string())
            })
            .unwrap_or_else(|| "Linux (Debian)".to_string());

        let session = if Self::is_wayland_session() { "Wayland (zwp_tablet_v2)" } else { "X11 (XInput2)" };
        let notes = vec![
            format!("Sessão gráfica: {}", session),
            format!("Driver Mesa: {}", mesa_driver),
            "Coop LAN/Internet: TCP 8765/8767 • UDP 8766 • mDNS _kodanima._tcp.local.".to_string(),
        ];

        GpuCapabilities {
            platform: PlatformKind::LinuxDebian,
            os_name,
            arch: std::env::consts::ARCH.to_string(),
            cpu_name: read_cpu_name(),
            cpu_cores: std::thread::available_parallelism().map(|n| n.get()).unwrap_or(4),
            ram_mb: read_ram_mb(),
            gpu_name,
            gpu_vendor,
            selected_backend: selected,
            available_backends: avail,
            mesa_driver: Some(mesa_driver),
            vulkan_icd: icd,
            dpi_scale: self.dpi_scale,
            notes,
        }
    }

    fn apply_backend_env(&self, preferred: &str, caps: &GpuCapabilities) {
        if std::env::var_os("WGPU_BACKEND").is_none() {
            let val = match preferred.to_ascii_uppercase().as_str() {
                "VULKAN" => "vulkan,gl",
                "GL" | "OPENGL" | "MESA" => "gl",
                _ => match caps.selected_backend {
                    GpuBackendKind::Vulkan => "vulkan,gl",
                    _ => "gl",
                },
            };
            std::env::set_var("WGPU_BACKEND", val);
        }
        if caps.gpu_vendor == "NVIDIA" && Path::new("/proc/driver/nvidia/version").exists() {
            std::env::set_var("__NV_PRIME_RENDER_OFFLOAD", "1");
            std::env::set_var("__GLX_VENDOR_LIBRARY_NAME", "nvidia");
        } else if std::env::var_os("MESA_LOADER_DRIVER_OVERRIDE").is_none() {
            match caps.gpu_vendor.as_str() {
                "AMD" => std::env::set_var("MESA_LOADER_DRIVER_OVERRIDE", "radeonsi"),
                "INTEL" => std::env::set_var("MESA_LOADER_DRIVER_OVERRIDE", "iris"),
                _ => {}
            }
        }
        if std::env::var_os("VK_ICD_FILENAMES").is_none() {
            if let Some(ref icd) = caps.vulkan_icd {
                std::env::set_var("VK_ICD_FILENAMES", icd);
            }
        }
        std::env::set_var("WGPU_POWER_PREF", "high");
    }
}

impl PlatformTabletInput for LinuxDebianHal {
    fn active_backends(&self) -> Vec<TabletBackendKind> {
        if Self::is_wayland_session() {
            vec![TabletBackendKind::LinuxWaylandTabletV2, TabletBackendKind::LinuxXInput2, TabletBackendKind::MouseFallback]
        } else {
            vec![TabletBackendKind::LinuxXInput2, TabletBackendKind::MouseFallback]
        }
    }

    fn poll_events(&mut self) -> Vec<TabletEvent> {
        std::mem::take(&mut self.pending_events)
    }
}

impl PlatformStorage for LinuxDebianHal {
    fn resolve_paths(&self) -> StoragePaths {
        let home = std::env::var_os("HOME").map(PathBuf::from).unwrap_or_else(|| PathBuf::from("."));
        let cfg = std::env::var_os("XDG_CONFIG_HOME")
            .map(PathBuf::from)
            .unwrap_or_else(|| home.join(".config"))
            .join("kodanima");
        let data = std::env::var_os("XDG_DATA_HOME")
            .map(PathBuf::from)
            .unwrap_or_else(|| home.join(".local/share"))
            .join("kodanima");
        let _ = fs::create_dir_all(&cfg);
        let _ = fs::create_dir_all(data.join("projects"));
        let _ = fs::create_dir_all(data.join("brushes"));
        let _ = fs::create_dir_all(data.join("exports"));
        StoragePaths {
            config_dir: cfg,
            data_dir: data.clone(),
            projects_dir: data.join("projects"),
            brushes_dir: data.join("brushes"),
            exports_dir: data.join("exports"),
        }
    }

    fn pick_open_file(&self, title: &str, extensions: &[&str]) -> Option<PathBuf> {
        rfd::FileDialog::new()
            .set_title(title)
            .add_filter("Arquivos", extensions)
            .pick_file()
    }

    fn pick_save_file(&self, title: &str, default_name: &str, extensions: &[&str]) -> Option<PathBuf> {
        rfd::FileDialog::new()
            .set_title(title)
            .set_file_name(default_name)
            .add_filter("Arquivos", extensions)
            .save_file()
    }
}

impl PlatformAudio for LinuxDebianHal {
    fn backend_name(&self) -> &'static str { "PipeWire / ALSA" }
}

impl PlatformVideoExporter for LinuxDebianHal {
    fn backend_name(&self) -> &'static str { "FFmpeg (H.264/H.265/MOV/WebM/GIF)" }
    fn is_available(&self) -> bool {
        Command::new("ffmpeg").arg("-version").output().map(|o| o.status.success()).unwrap_or(false)
    }
    fn export_from_frames(&self, frames_dir: &PathBuf, spec: &VideoExportSpec) -> Result<PathBuf, String> {
        run_ffmpeg_export(frames_dir, spec)
    }
}
