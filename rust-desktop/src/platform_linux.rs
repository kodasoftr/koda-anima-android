//! Linux Debian platform integration: CPU/RAM/GPU detection, Mesa driver discovery,
//! Vulkan ICD lookup, OpenGL/Vulkan hardware acceleration bootstrap, and LAN IPv4 helper.

use serde::{Deserialize, Serialize};
use std::fs;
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

fn read_cpu_name() -> String {
    if let Ok(content) = fs::read_to_string("/proc/cpuinfo") {
        for line in content.lines() {
            if let Some(rest) = line.strip_prefix("model name") {
                if let Some(val) = rest.split(':').nth(1) {
                    let trimmed = val.trim();
                    if !trimmed.is_empty() {
                        return trimmed.to_string();
                    }
                }
            }
        }
    }
    std::env::consts::ARCH.to_string()
}

fn read_ram_mb() -> u64 {
    if let Ok(content) = fs::read_to_string("/proc/meminfo") {
        for line in content.lines() {
            if let Some(rest) = line.strip_prefix("MemTotal:") {
                if let Some(kb_str) = rest.split_whitespace().next() {
                    if let Ok(kb) = kb_str.parse::<u64>() {
                        return kb / 1024;
                    }
                }
            }
        }
    }
    0
}

fn read_gpu_name_and_driver() -> (String, String) {
    if let Some(out) = run_cmd_trimmed("lspci", &["-nn"]) {
        for line in out.lines() {
            let lower = line.to_ascii_lowercase();
            if lower.contains("vga compatible controller")
                || lower.contains("3d controller")
                || lower.contains("display controller")
            {
                let name = line.split(':').skip(2).collect::<Vec<_>>().join(":").trim().to_string();
                if !name.is_empty() {
                    let vendor = detect_vendor(&name);
                    return (name, vendor);
                }
            }
        }
    }
    // Fallback to DRM sysfs vendor IDs
    for idx in 0..4 {
        let vp = format!("/sys/class/drm/card{}/device/vendor", idx);
        if let Ok(v) = fs::read_to_string(&vp) {
            let code = v.trim().to_ascii_lowercase();
            let (name, vendor) = match code.as_str() {
                "0x1002" => ("AMD Radeon GPU (DRM)".to_string(), "AMD".to_string()),
                "0x8086" => ("Intel Graphics GPU (DRM)".to_string(), "INTEL".to_string()),
                "0x10de" => ("NVIDIA GPU (DRM)".to_string(), "NVIDIA".to_string()),
                _ => (format!("Linux DRM GPU ({})", code), "UNKNOWN".to_string()),
            };
            return (name, vendor);
        }
    }
    ("Mesa Software / llvmpipe".to_string(), "MESA_SOFTWARE".to_string())
}

fn detect_vendor(gpu_name: &str) -> String {
    let u = gpu_name.to_ascii_uppercase();
    if u.contains("NVIDIA") {
        "NVIDIA"
    } else if u.contains("AMD") || u.contains("RADEON") || u.contains("ATI") {
        "AMD"
    } else if u.contains("INTEL") || u.contains("UHD") || u.contains("IRIS") || u.contains("ARC") {
        "INTEL"
    } else if u.contains("LLVMPIPE") || u.contains("SOFTWARE") || u.contains("VIRTIO") {
        "MESA_SOFTWARE"
    } else {
        "UNKNOWN"
    }
    .to_string()
}

fn find_vulkan_icd(vendor: &str) -> Option<String> {
    let dirs = ["/usr/share/vulkan/icd.d", "/etc/vulkan/icd.d"];
    let mut all_icds = Vec::new();
    for d in dirs {
        if let Ok(entries) = fs::read_dir(d) {
            for e in entries.flatten() {
                let p = e.path();
                if p.extension().and_then(|s| s.to_str()) == Some("json") {
                    all_icds.push(p.to_string_lossy().to_string());
                }
            }
        }
    }
    let needle = match vendor {
        "AMD" => "radeon",
        "INTEL" => "intel",
        "NVIDIA" => "nvidia",
        _ => "lvp",
    };
    all_icds
        .iter()
        .find(|p| p.to_ascii_lowercase().contains(needle))
        .cloned()
        .or_else(|| all_icds.into_iter().next())
}

fn detect_mesa_driver(vendor: &str, gpu_name: &str) -> String {
    match vendor {
        "AMD" => "radeonsi / radv (Mesa)".to_string(),
        "INTEL" => {
            if gpu_name.to_ascii_uppercase().contains("GEN9") {
                "iris / anv (Mesa)".to_string()
            } else {
                "iris / anv (Mesa Intel)".to_string()
            }
        }
        "NVIDIA" => {
            if Path::new("/proc/driver/nvidia/version").exists() {
                "nvidia proprietary".to_string()
            } else {
                "nouveau / zink (Mesa)".to_string()
            }
        }
        _ => "llvmpipe (Mesa Software)".to_string(),
    }
}

pub fn detect_hardware() -> HardwareReport {
    let cpu_cores = std::thread::available_parallelism()
        .map(|n| n.get())
        .unwrap_or(4);
    let cpu_name = read_cpu_name();
    let ram_mb = read_ram_mb();
    let (gpu_name, gpu_vendor) = read_gpu_name_and_driver();
    let mesa_driver = detect_mesa_driver(&gpu_vendor, &gpu_name);
    let vulkan_icd = find_vulkan_icd(&gpu_vendor);
    let vk_avail = vulkan_icd.is_some()
        || Path::new("/usr/lib/x86_64-linux-gnu/libvulkan.so.1").exists()
        || Path::new("/usr/lib/aarch64-linux-gnu/libvulkan.so.1").exists();
    let gl_avail = Path::new("/usr/lib/x86_64-linux-gnu/libGL.so.1").exists()
        || Path::new("/usr/lib/x86_64-linux-gnu/libEGL.so.1").exists()
        || Path::new("/usr/lib/aarch64-linux-gnu/libGL.so.1").exists()
        || true;

    let active_backend = if vk_avail && gpu_vendor != "MESA_SOFTWARE" {
        "VULKAN (MESA/ICD)"
    } else if gl_avail && gpu_vendor != "MESA_SOFTWARE" {
        "OPENGL / MESA"
    } else {
        "MESA LLVMPIPE (SW)"
    }
    .to_string();

    let lan_ip = detect_lan_ipv4();
    let os_pretty = fs::read_to_string("/etc/os-release")
        .ok()
        .and_then(|c| {
            c.lines()
                .find(|l| l.starts_with("PRETTY_NAME="))
                .map(|l| l.trim_start_matches("PRETTY_NAME=").trim_matches('"').to_string())
        })
        .unwrap_or_else(|| "Linux (Debian)".to_string());

    let mut notes = Vec::new();
    notes.push(format!("Mesa driver: {}", mesa_driver));
    if let Some(ref icd) = vulkan_icd {
        notes.push(format!("Vulkan ICD: {}", icd));
    } else {
        notes.push("Dica Debian: sudo apt install mesa-vulkan-drivers vulkan-tools mesa-utils".to_string());
    }
    notes.push(format!("Rede local coop: {} (TCP 8765/8767 • UDP 8766 • mDNS)", lan_ip));

    let core_report = kodanima_core::probe_desktop_hardware_summary(vk_avail, if gl_avail { 3 } else { 0 }, &gpu_name);
    notes.push(format!(
        "SIMD: {} ({} lanes) • Tier: {:?}",
        core_report.simd_level.as_str(),
        core_report.simd_lanes,
        core_report.gpu_tier
    ));

    HardwareReport {
        os_name: os_pretty,
        arch: std::env::consts::ARCH.to_string(),
        cpu_name,
        cpu_cores,
        ram_mb,
        gpu_name,
        gpu_vendor,
        active_backend,
        fallback_chain: vec!["Vulkan (Mesa/ICD)".to_string(), "OpenGL (Mesa)".to_string(), "llvmpipe (SW)".to_string()],
        directx12_available: false,
        directx11_available: false,
        directx10_available: false,
        directx9_available: false,
        vulkan_available: vk_avail,
        opengl_available: gl_avail,
        mesa_driver: Some(mesa_driver),
        vulkan_icd,
        lan_ip,
        notes,
    }
}

/// Applies Mesa / Vulkan / OpenGL / PRIME environment variables before eframe creates its wgpu device.
pub fn apply_graphics_acceleration(preferred: &str, report: &HardwareReport) {
    if std::env::var_os("WGPU_BACKEND").is_none() {
        let choice = match preferred.to_ascii_uppercase().as_str() {
            "VULKAN" => "vulkan,gl",
            "GL" | "OPENGL" | "MESA" => "gl",
            _ => {
                if report.vulkan_available && report.gpu_vendor != "MESA_SOFTWARE" {
                    "vulkan,gl"
                } else {
                    "gl"
                }
            }
        };
        std::env::set_var("WGPU_BACKEND", choice);
    }

    if report.gpu_vendor == "NVIDIA" && Path::new("/proc/driver/nvidia/version").exists() {
        std::env::set_var("__NV_PRIME_RENDER_OFFLOAD", "1");
        std::env::set_var("__GLX_VENDOR_LIBRARY_NAME", "nvidia");
    } else if std::env::var_os("MESA_LOADER_DRIVER_OVERRIDE").is_none() {
        match report.gpu_vendor.as_str() {
            "AMD" => std::env::set_var("MESA_LOADER_DRIVER_OVERRIDE", "radeonsi"),
            "INTEL" => std::env::set_var("MESA_LOADER_DRIVER_OVERRIDE", "iris"),
            _ => {}
        }
    }

    if std::env::var_os("VK_ICD_FILENAMES").is_none() {
        if let Some(ref icd) = report.vulkan_icd {
            std::env::set_var("VK_ICD_FILENAMES", icd);
        }
    }
    std::env::set_var("WGPU_POWER_PREF", "high");
}
