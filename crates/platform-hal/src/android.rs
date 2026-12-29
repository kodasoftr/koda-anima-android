//! Android HAL implementation descriptors (compiled ONLY when targeting Android).
//! Preserves 100% of existing Kotlin/JNI pipelines:
//! - ABIs: arm64-v8a, armeabi-v7a, x86_64
//! - GPU: Vulkan / OpenGL ES 3.0+ (Mali, Adreno, PowerVR optimizations)
//! - Storage: Scoped Storage / SAF
//! - Video Export: MediaCodec + MediaMuxer handled on Kotlin side

use std::path::PathBuf;

use crate::{
    GpuBackendKind, GpuCapabilities, PlatformAudio, PlatformGpu, PlatformKind, PlatformStorage,
    PlatformTabletInput, PlatformVideoExporter, PlatformWindow, StoragePaths, TabletBackendKind,
    TabletEvent, VideoExportSpec,
};

pub struct AndroidHal {
    pub internal_files_dir: PathBuf,
    pub dpi_scale: f32,
}

impl Default for AndroidHal {
    fn default() -> Self {
        Self {
            internal_files_dir: PathBuf::from("/data/user/0/com.kodanima.app/files"),
            dpi_scale: 2.0,
        }
    }
}

impl PlatformWindow for AndroidHal {
    fn title(&self) -> &str { "Kodanima 2D Studio (Android)" }
    fn dpi_scale_factor(&self) -> f32 { self.dpi_scale }
    fn apply_dpi_awareness(&self) {}
}

impl PlatformGpu for AndroidHal {
    fn probe_capabilities(&self) -> GpuCapabilities {
        GpuCapabilities {
            platform: PlatformKind::Android,
            os_name: "Android".to_string(),
            arch: std::env::consts::ARCH.to_string(),
            cpu_name: std::env::consts::ARCH.to_string(),
            cpu_cores: std::thread::available_parallelism().map(|n| n.get()).unwrap_or(4),
            ram_mb: 0,
            gpu_name: "Mobile GPU (Adreno/Mali/PowerVR)".to_string(),
            gpu_vendor: "MOBILE".to_string(),
            selected_backend: GpuBackendKind::Vulkan,
            available_backends: vec![GpuBackendKind::Vulkan, GpuBackendKind::OpenGlEs3],
            mesa_driver: None,
            vulkan_icd: None,
            dpi_scale: self.dpi_scale,
            notes: vec!["Pipeline nativo JNI + GPU Rust / OpenGL ES 3.0+ preservado.".to_string()],
        }
    }

    fn apply_backend_env(&self, _preferred: &str, _caps: &GpuCapabilities) {}
}

impl PlatformTabletInput for AndroidHal {
    fn active_backends(&self) -> Vec<TabletBackendKind> {
        vec![TabletBackendKind::AndroidMotionEvent]
    }
    fn poll_events(&mut self) -> Vec<TabletEvent> { Vec::new() }
}

impl PlatformStorage for AndroidHal {
    fn resolve_paths(&self) -> StoragePaths {
        let b = &self.internal_files_dir;
        StoragePaths {
            config_dir: b.join("config"),
            data_dir: b.clone(),
            projects_dir: b.join("projects"),
            brushes_dir: b.join("brushes"),
            exports_dir: b.join("exports"),
        }
    }
    fn pick_open_file(&self, _title: &str, _extensions: &[&str]) -> Option<PathBuf> { None }
    fn pick_save_file(&self, _title: &str, _default_name: &str, _extensions: &[&str]) -> Option<PathBuf> { None }
}

impl PlatformAudio for AndroidHal {
    fn backend_name(&self) -> &'static str { "AAudio / OpenSL ES" }
}

impl PlatformVideoExporter for AndroidHal {
    fn backend_name(&self) -> &'static str { "Android MediaCodec + MediaMuxer (Kotlin JNI)" }
    fn is_available(&self) -> bool { true }
    fn export_from_frames(&self, _frames_dir: &PathBuf, _spec: &VideoExportSpec) -> Result<PathBuf, String> {
        Err("Exportação Android executada pelo MediaCodec nativo no módulo Kotlin :app.".to_string())
    }
}
