//! Windows HAL implementation (Win32 / MSVC):
//! - GPU: DirectX 12 -> Vulkan -> DirectX 11 -> OpenGL -> WARP Software
//! - Tablet/Stylus: simultaneous Windows Ink (`WM_POINTER`) + Wintab32 detection (Wacom/Huion/XP-Pen/UGEE/Gaomon)
//! - Storage: `%APPDATA%\Kodanima` and `%USERPROFILE%\Documents\Kodanima` + native `rfd` file dialogs
//! - Audio: WASAPI
//! - Video Export: FFmpeg (`mp4`, `mov`, `webm`, `gif`)

use std::path::{Path, PathBuf};
use std::process::Command;

use crate::{
    run_ffmpeg_export, GpuBackendKind, GpuCapabilities, PlatformAudio, PlatformGpu, PlatformKind,
    PlatformStorage, PlatformTabletInput, PlatformVideoExporter, PlatformWindow, StoragePaths,
    TabletBackendKind, TabletEvent, VideoExportSpec,
};

pub struct WindowsHal {
    pub title: String,
    pub dpi_scale: f32,
    pending_events: Vec<TabletEvent>,
}

impl Default for WindowsHal {
    fn default() -> Self {
        Self {
            title: "Kodanima 2D/3D Studio (Windows Native)".to_string(),
            dpi_scale: 1.0,
            pending_events: Vec::new(),
        }
    }
}

impl WindowsHal {
    /// Checks if `Wintab32.dll` is installed (Wacom, Huion, XP-Pen, UGEE, Gaomon drivers).
    pub fn has_wintab32() -> bool {
        let sys_root = std::env::var("SystemRoot").unwrap_or_else(|_| "C:\\Windows".to_string());
        Path::new(&format!("{}\\System32\\Wintab32.dll", sys_root)).exists()
    }

    pub fn push_pointer_event(&mut self, ev: TabletEvent) {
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

impl PlatformWindow for WindowsHal {
    fn title(&self) -> &str { &self.title }
    fn dpi_scale_factor(&self) -> f32 { self.dpi_scale }
    fn apply_dpi_awareness(&self) {
        // Per-Monitor V2 DPI awareness is embedded via `platforms/windows/kodanima.manifest`.
    }
}

impl PlatformGpu for WindowsHal {
    fn probe_capabilities(&self) -> GpuCapabilities {
        let sys_root = std::env::var("SystemRoot").unwrap_or_else(|_| "C:\\Windows".to_string());
        let sys32 = format!("{}\\System32", sys_root);
        let dx12 = Path::new(&format!("{}\\d3d12.dll", sys32)).exists();
        let dx11 = Path::new(&format!("{}\\d3d11.dll", sys32)).exists();
        let dx10 = Path::new(&format!("{}\\d3d10_1.dll", sys32)).exists()
            || Path::new(&format!("{}\\d3d10.dll", sys32)).exists();
        let dx9 = Path::new(&format!("{}\\d3d9.dll", sys32)).exists();
        let vk = Path::new(&format!("{}\\vulkan-1.dll", sys32)).exists();
        let gl = Path::new(&format!("{}\\opengl32.dll", sys32)).exists();
        let has_dxc = Path::new(&format!("{}\\dxcompiler.dll", sys32)).exists();

        let cpu_name = cmd_out("powershell", &["-NoProfile", "-Command", "(Get-CimInstance Win32_Processor | Select-Object -First 1 -ExpandProperty Name)"])
            .unwrap_or_else(|| std::env::var("PROCESSOR_IDENTIFIER").unwrap_or_else(|_| "x86_64 CPU".to_string()));
        let gpu_name = cmd_out("powershell", &["-NoProfile", "-Command", "(Get-CimInstance Win32_VideoController | Select-Object -First 1 -ExpandProperty Name)"])
            .unwrap_or_else(|| "Windows GPU".to_string());
        let ram_mb = cmd_out("powershell", &["-NoProfile", "-Command", "[math]::Round((Get-CimInstance Win32_ComputerSystem).TotalPhysicalMemory / 1MB)"])
            .and_then(|s| s.parse::<u64>().ok())
            .unwrap_or(0);

        let upper = gpu_name.to_ascii_uppercase();
        let gpu_vendor = if upper.contains("NVIDIA") {
            "NVIDIA"
        } else if upper.contains("AMD") || upper.contains("RADEON") {
            "AMD"
        } else if upper.contains("INTEL") {
            "INTEL"
        } else if upper.contains("BASIC") || upper.contains("WARP") {
            "MICROSOFT_WARP"
        } else {
            "UNKNOWN"
        }
        .to_string();

        // Ordered best-to-legacy fallback chain across all DirectX generations + Vulkan + OpenGL
        let mut avail = Vec::new();
        if dx12 { avail.push(GpuBackendKind::DirectX12); }
        if vk { avail.push(GpuBackendKind::Vulkan); }
        if dx11 { avail.push(GpuBackendKind::DirectX11); }
        if dx10 { avail.push(GpuBackendKind::DirectX10); }
        if gl { avail.push(GpuBackendKind::OpenGlDesktop); }
        if dx9 { avail.push(GpuBackendKind::DirectX9); }
        avail.push(GpuBackendKind::WarpSoftware);

        let is_hw = gpu_vendor != "MICROSOFT_WARP";
        let selected = if is_hw && dx12 {
            GpuBackendKind::DirectX12
        } else if is_hw && vk {
            GpuBackendKind::Vulkan
        } else if is_hw && dx11 {
            GpuBackendKind::DirectX11
        } else if is_hw && dx10 {
            GpuBackendKind::DirectX10
        } else if is_hw && gl {
            GpuBackendKind::OpenGlDesktop
        } else if is_hw && dx9 {
            GpuBackendKind::DirectX9
        } else {
            GpuBackendKind::WarpSoftware
        };

        let chain_label = avail.iter().map(|b| b.as_str()).collect::<Vec<_>>().join(" → ");
        let mut notes = vec![
            format!("Ordem automática de APIs: {}", chain_label),
            format!("Compilador DX12: {}", if has_dxc { "DXC (moderno)" } else { "FXC (legado/compatível)" }),
            "Windows Ink (WM_POINTER): ativo".to_string(),
            format!("Wintab32.dll (Wacom/Huion/XP-Pen): {}", if Self::has_wintab32() { "detectado" } else { "não instalado" }),
            "Firewall: libere TCP 8765/8767 e UDP 8766 para coop com Android/Linux.".to_string(),
        ];
        if !is_hw {
            notes.push("Adaptador básico detectado — ativando fallback seguro (WARP/OpenGL).".to_string());
        }

        GpuCapabilities {
            platform: PlatformKind::Windows,
            os_name: "Windows".to_string(),
            arch: std::env::consts::ARCH.to_string(),
            cpu_name: cpu_name.lines().next().unwrap_or("x86_64").trim().to_string(),
            cpu_cores: std::thread::available_parallelism().map(|n| n.get()).unwrap_or(4),
            ram_mb,
            gpu_name: gpu_name.lines().next().unwrap_or("Windows GPU").trim().to_string(),
            gpu_vendor,
            selected_backend: selected,
            available_backends: avail,
            mesa_driver: None,
            vulkan_icd: None,
            dpi_scale: self.dpi_scale,
            notes,
        }
    }

    fn apply_backend_env(&self, preferred: &str, caps: &GpuCapabilities) {
        let sys_root = std::env::var("SystemRoot").unwrap_or_else(|_| "C:\\Windows".to_string());
        let has_dxc = Path::new(&format!("{}\\System32\\dxcompiler.dll", sys_root)).exists();
        if std::env::var_os("WGPU_DX12_COMPILER").is_none() {
            std::env::set_var("WGPU_DX12_COMPILER", if has_dxc { "dxc" } else { "fxc" });
        }

        if std::env::var_os("WGPU_BACKEND").is_some() {
            return;
        }

        let has = |k: GpuBackendKind| caps.available_backends.contains(&k);
        let choice = match preferred.to_ascii_uppercase().as_str() {
            "DX12" if has(GpuBackendKind::DirectX12) => {
                "dx12,vulkan,gl"
            }
            "VULKAN" if has(GpuBackendKind::Vulkan) => {
                "vulkan,dx12,gl"
            }
            "DX11" if has(GpuBackendKind::DirectX11) => {
                // ANGLE maps D3D11 cleanly for wgpu GLES backend on GPUs without DX12/Vulkan
                std::env::set_var("ANGLE_DEFAULT_PLATFORM", "d3d11");
                "gl,dx12"
            }
            "DX10" if has(GpuBackendKind::DirectX10) => {
                // DirectX 10 uses ANGLE D3D11 (Feature Level 10_0/10_1) or desktop OpenGL fallback
                std::env::set_var("ANGLE_DEFAULT_PLATFORM", "d3d11");
                "gl"
            }
            "DX9" if has(GpuBackendKind::DirectX9) => {
                // Legacy DirectX 9 GPUs route via ANGLE D3D9 or OpenGL fallback
                std::env::set_var("ANGLE_DEFAULT_PLATFORM", "d3d9");
                "gl"
            }
            "GL" | "OPENGL" if has(GpuBackendKind::OpenGlDesktop) => {
                std::env::set_var("ANGLE_DEFAULT_PLATFORM", "gl");
                "gl"
            }
            _ => match caps.selected_backend {
                GpuBackendKind::DirectX12 => "dx12,vulkan,gl",
                GpuBackendKind::Vulkan => "vulkan,dx12,gl",
                GpuBackendKind::DirectX11 | GpuBackendKind::DirectX10 => {
                    std::env::set_var("ANGLE_DEFAULT_PLATFORM", "d3d11");
                    "gl,dx12"
                }
                GpuBackendKind::DirectX9 => {
                    std::env::set_var("ANGLE_DEFAULT_PLATFORM", "d3d9");
                    "gl"
                }
                GpuBackendKind::OpenGlDesktop => "gl",
                _ => "gl,dx12",
            },
        };

        std::env::set_var("WGPU_BACKEND", choice);
        std::env::set_var("WGPU_POWER_PREF", "high");
    }
}

impl PlatformTabletInput for WindowsHal {
    fn active_backends(&self) -> Vec<TabletBackendKind> {
        let mut v = vec![TabletBackendKind::WindowsInkWmPointer];
        if Self::has_wintab32() {
            v.push(TabletBackendKind::WindowsWintab32);
        }
        v.push(TabletBackendKind::MouseFallback);
        v
    }

    fn poll_events(&mut self) -> Vec<TabletEvent> {
        std::mem::take(&mut self.pending_events)
    }
}

impl PlatformStorage for WindowsHal {
    fn resolve_paths(&self) -> StoragePaths {
        let appdata = std::env::var_os("APPDATA")
            .map(PathBuf::from)
            .unwrap_or_else(|| PathBuf::from("."));
        let docs = std::env::var_os("USERPROFILE")
            .map(|h| PathBuf::from(h).join("Documents"))
            .unwrap_or_else(|| appdata.clone());
        let cfg = appdata.join("Kodanima");
        let data = docs.join("Kodanima");
        let _ = std::fs::create_dir_all(&cfg);
        let _ = std::fs::create_dir_all(data.join("projects"));
        let _ = std::fs::create_dir_all(data.join("brushes"));
        let _ = std::fs::create_dir_all(data.join("exports"));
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

impl PlatformAudio for WindowsHal {
    fn backend_name(&self) -> &'static str { "WASAPI (Windows Audio)" }
}

impl PlatformVideoExporter for WindowsHal {
    fn backend_name(&self) -> &'static str { "FFmpeg (H.264/H.265/MOV/WebM/GIF)" }
    fn is_available(&self) -> bool {
        Command::new("ffmpeg").arg("-version").output().map(|o| o.status.success()).unwrap_or(false)
    }
    fn export_from_frames(&self, frames_dir: &PathBuf, spec: &VideoExportSpec) -> Result<PathBuf, String> {
        run_ffmpeg_export(frames_dir, spec)
    }
}
