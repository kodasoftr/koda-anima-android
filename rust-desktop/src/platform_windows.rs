//! Windows platform integration: CPU/GPU detection, automatic best-API selection across
//! DirectX 12 / 11 / 10 / 9 + Vulkan + OpenGL + WARP, and Winsock/LAN IPv4 discovery.

use serde::{Deserialize, Serialize};
use std::path::Path;
use std::process::Command;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct HardwareReport {
    pub os_name: String,
    pub arch: String,
    pub cpu_name: String,
    pub cpu_cores: usize,
    pub ram_mb: u64,
    pub gpu_name: String,
    pub gpu_vendor: String,
    pub active_backend: String,
    pub fallback_chain: Vec<String>,
    pub directx12_available: bool,
    pub directx11_available: bool,
    pub directx10_available: bool,
    pub directx9_available: bool,
    pub vulkan_available: bool,
    pub opengl_available: bool,
    pub mesa_driver: Option<String>,
    pub vulkan_icd: Option<String>,
    pub lan_ip: String,
    pub notes: Vec<String>,
}

fn run_cmd_trimmed(program: &str, args: &[&str]) -> Option<String> {
    let out = Command::new(program).args(args).output().ok()?;
    if !out.status.success() {
        return None;
    }
    let s = String::from_utf8_lossy(&out.stdout).trim().to_string();
    if s.is_empty() { None } else { Some(s) }
}

pub fn detect_lan_ipv4() -> String {
    if let Ok(sock) = std::net::UdpSocket::bind("0.0.0.0:0") {
        if sock.connect("8.8.8.8:80").is_ok() {
            if let Ok(addr) = sock.local_addr() {
                if let std::net::IpAddr::V4(ip) = addr.ip() {
                    if !ip.is_loopback() && !ip.is_unspecified() {
                        return ip.to_string();
                    }
                }
            }
        }
    }
    "127.0.0.1".to_string()
}

pub fn detect_hardware() -> HardwareReport {
    let cpu_cores = std::thread::available_parallelism()
        .map(|n| n.get())
        .unwrap_or(4);

    let mut cpu_name = std::env::var("PROCESSOR_IDENTIFIER")
        .unwrap_or_else(|_| "x86_64 CPU".to_string());
    let mut gpu_name = "GPU Windows".to_string();
    let mut ram_mb = 0u64;
    let mut notes = Vec::new();

    #[cfg(target_os = "windows")]
    {
        if let Some(out) = run_cmd_trimmed(
            "powershell",
            &["-NoProfile", "-Command", "(Get-CimInstance Win32_Processor | Select-Object -First 1 -ExpandProperty Name)"],
        ) {
            cpu_name = out.lines().next().unwrap_or(&cpu_name).trim().to_string();
        }
        if let Some(out) = run_cmd_trimmed(
            "powershell",
            &["-NoProfile", "-Command", "(Get-CimInstance Win32_VideoController | Select-Object -First 1 -ExpandProperty Name)"],
        ) {
            gpu_name = out.lines().next().unwrap_or(&gpu_name).trim().to_string();
        }
        if let Some(out) = run_cmd_trimmed(
            "powershell",
            &["-NoProfile", "-Command", "[math]::Round((Get-CimInstance Win32_ComputerSystem).TotalPhysicalMemory / 1MB)"],
        ) {
            ram_mb = out.trim().parse::<u64>().unwrap_or(0);
        }
    }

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

    let mut fallback_chain = Vec::new();
    if dx12 { fallback_chain.push("DirectX 12".to_string()); }
    if vk { fallback_chain.push("Vulkan".to_string()); }
    if dx11 { fallback_chain.push("DirectX 11".to_string()); }
    if dx10 { fallback_chain.push("DirectX 10".to_string()); }
    if gl { fallback_chain.push("OpenGL".to_string()); }
    if dx9 { fallback_chain.push("DirectX 9".to_string()); }
    fallback_chain.push("WARP Software".to_string());

    let is_hw = gpu_vendor != "MICROSOFT_WARP";
    let active_backend = if is_hw && dx12 {
        "DIRECTX 12 (WGPU)"
    } else if is_hw && vk {
        "VULKAN (WGPU)"
    } else if is_hw && dx11 {
        "DIRECTX 11 (ANGLE/GL)"
    } else if is_hw && dx10 {
        "DIRECTX 10 (ANGLE/FL10)"
    } else if is_hw && gl {
        "OPENGL (WGPU)"
    } else if is_hw && dx9 {
        "DIRECTX 9 (ANGLE/D3D9)"
    } else {
        "WARP SOFTWARE"
    }
    .to_string();

    let lan_ip = detect_lan_ipv4();
    notes.push(format!("Cadeia automática: {}", fallback_chain.join(" → ")));
    notes.push(format!("Shader compiler DX12: {}", if has_dxc { "DXC" } else { "FXC (compatível)" }));
    notes.push("Windows Firewall: libere TCP 8765/8767 e UDP 8766 para coop com Android.".to_string());
    notes.push(format!("Backend escolhido: {} • Rede local: {}", active_backend, lan_ip));

    let core_report = kodanima_core::probe_desktop_hardware_summary(vk, if gl { 3 } else { 0 }, &gpu_name);
    notes.push(format!(
        "SIMD: {} ({} lanes) • Tier: {:?}",
        core_report.simd_level.as_str(),
        core_report.simd_lanes,
        core_report.gpu_tier
    ));

    HardwareReport {
        os_name: "Windows".to_string(),
        arch: std::env::consts::ARCH.to_string(),
        cpu_name,
        cpu_cores,
        ram_mb,
        gpu_name,
        gpu_vendor,
        active_backend,
        fallback_chain,
        directx12_available: dx12,
        directx11_available: dx11,
        directx10_available: dx10,
        directx9_available: dx9,
        vulkan_available: vk,
        opengl_available: gl,
        mesa_driver: None,
        vulkan_icd: None,
        lan_ip,
        notes,
    }
}

/// Applies the best available DirectX (12/11/10/9) / Vulkan / OpenGL environment hints
/// before `eframe` initializes its `wgpu` device.
pub fn apply_graphics_acceleration(preferred: &str, report: &HardwareReport) {
    let sys_root = std::env::var("SystemRoot").unwrap_or_else(|_| "C:\\Windows".to_string());
    let has_dxc = Path::new(&format!("{}\\System32\\dxcompiler.dll", sys_root)).exists();
    if std::env::var_os("WGPU_DX12_COMPILER").is_none() {
        std::env::set_var("WGPU_DX12_COMPILER", if has_dxc { "dxc" } else { "fxc" });
    }
    if std::env::var_os("WGPU_BACKEND").is_some() {
        return;
    }

    let choice = match preferred.to_ascii_uppercase().as_str() {
        "DX12" if report.directx12_available => "dx12,vulkan,gl",
        "VULKAN" if report.vulkan_available => "vulkan,dx12,gl",
        "DX11" if report.directx11_available => {
            std::env::set_var("ANGLE_DEFAULT_PLATFORM", "d3d11");
            "gl,dx12"
        }
        "DX10" if report.directx10_available => {
            std::env::set_var("ANGLE_DEFAULT_PLATFORM", "d3d11");
            "gl"
        }
        "DX9" if report.directx9_available => {
            std::env::set_var("ANGLE_DEFAULT_PLATFORM", "d3d9");
            "gl"
        }
        "GL" | "OPENGL" if report.opengl_available => {
            std::env::set_var("ANGLE_DEFAULT_PLATFORM", "gl");
            "gl"
        }
        _ => {
            // AUTO: pick highest-capability available hardware API
            let is_hw = report.gpu_vendor != "MICROSOFT_WARP";
            if is_hw && report.directx12_available {
                "dx12,vulkan,gl"
            } else if is_hw && report.vulkan_available {
                "vulkan,dx12,gl"
            } else if is_hw && (report.directx11_available || report.directx10_available) {
                std::env::set_var("ANGLE_DEFAULT_PLATFORM", "d3d11");
                "gl,dx12"
            } else if is_hw && report.opengl_available {
                std::env::set_var("ANGLE_DEFAULT_PLATFORM", "gl");
                "gl"
            } else if is_hw && report.directx9_available {
                std::env::set_var("ANGLE_DEFAULT_PLATFORM", "d3d9");
                "gl"
            } else {
                "gl,dx12"
            }
        }
    };
    std::env::set_var("WGPU_BACKEND", choice);
    std::env::set_var("WGPU_POWER_PREF", "high");
}
