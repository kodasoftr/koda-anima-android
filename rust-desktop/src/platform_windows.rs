//! Windows platform integration: CPU/GPU detection, DirectX 12 / DirectX 11 / Vulkan / OpenGL / WARP
//! acceleration configuration, and Winsock/LAN IPv4 discovery for Android coop pairing.

use serde::{Deserialize, Serialize};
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
    pub directx12_available: bool,
    pub directx11_available: bool,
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
    let dx12 = std::path::Path::new(&format!("{}\\d3d12.dll", sys32)).exists() || cfg!(target_os = "windows");
    let dx11 = std::path::Path::new(&format!("{}\\d3d11.dll", sys32)).exists() || cfg!(target_os = "windows");
    let vk = std::path::Path::new(&format!("{}\\vulkan-1.dll", sys32)).exists();
    let gl = std::path::Path::new(&format!("{}\\opengl32.dll", sys32)).exists();

    let active_backend = if dx12 && gpu_vendor != "MICROSOFT_WARP" {
        "DIRECTX 12 (WGPU)"
    } else if vk {
        "VULKAN (WGPU)"
    } else if dx11 {
        "DIRECTX 11 (WGPU)"
    } else if gl {
        "OPENGL (WGPU)"
    } else {
        "WARP SOFTWARE"
    }
    .to_string();

    let lan_ip = detect_lan_ipv4();
    notes.push("Windows Firewall: libere TCP 8765/8767 e UDP 8766 para coop com Android.".to_string());
    notes.push(format!("Backend preferencial: {} • Rede local: {}", active_backend, lan_ip));

    // Reuse kodanima_core's unified hardware probe for SIMD / tier metrics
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
        directx12_available: dx12,
        directx11_available: dx11,
        vulkan_available: vk,
        opengl_available: gl,
        mesa_driver: None,
        vulkan_icd: None,
        lan_ip,
        notes,
    }
}

/// Applies DirectX / Vulkan / OpenGL environment hints before eframe creates its wgpu device.
pub fn apply_graphics_acceleration(preferred: &str, report: &HardwareReport) {
    if std::env::var_os("WGPU_BACKEND").is_some() {
        return;
    }
    let choice = match preferred.to_ascii_uppercase().as_str() {
        "DX12" => "dx12",
        "DX11" => "dx12,gl",
        "VULKAN" => "vulkan",
        "GL" | "OPENGL" => "gl",
        _ => {
            if report.directx12_available && report.gpu_vendor != "MICROSOFT_WARP" {
                "dx12,vulkan,gl"
            } else if report.vulkan_available {
                "vulkan,dx12,gl"
            } else {
                "gl"
            }
        }
    };
    std::env::set_var("WGPU_BACKEND", choice);
    std::env::set_var("WGPU_POWER_PREF", "high");
}
