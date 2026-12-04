use crate::lan_network;
use crate::power_perf::{self, PowerMode, ThermalGuardState};
use serde::{Deserialize, Serialize};
use std::sync::{Mutex, OnceLock};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum PowerProfileMode {
    Eco,
    Normal,
    Turbo,
}

impl PowerProfileMode {
    pub fn from_str_lossy(raw: &str) -> Self {
        match raw.trim().to_ascii_uppercase().as_str() {
            "ECO" | "EFFICIENCY" | "EFICIENCIA" => PowerProfileMode::Eco,
            "TURBO" | "PERFORMANCE" => PowerProfileMode::Turbo,
            _ => PowerProfileMode::Normal,
        }
    }

    pub fn as_str(&self) -> &'static str {
        match self {
            PowerProfileMode::Eco => "ECO",
            PowerProfileMode::Normal => "NORMAL",
            PowerProfileMode::Turbo => "TURBO",
        }
    }

    pub fn to_power_mode(&self) -> PowerMode {
        match self {
            PowerProfileMode::Eco => PowerMode::Eco,
            PowerProfileMode::Normal => PowerMode::Normal,
            PowerProfileMode::Turbo => PowerMode::Turbo,
        }
    }

    pub fn target_fps_cap(&self) -> u32 {
        match self {
            PowerProfileMode::Eco => 60,
            PowerProfileMode::Normal => 60,
            PowerProfileMode::Turbo => 120,
        }
    }

    pub fn worker_thread_cap(&self, total_cores: usize, thermal: ThermalState) -> usize {
        let safe_cores = total_cores.max(1);
        let base = match self {
            PowerProfileMode::Eco => safe_cores.min(2),
            PowerProfileMode::Normal => (safe_cores / 2).clamp(1, 4),
            PowerProfileMode::Turbo => safe_cores.clamp(2, 6),
        };
        match thermal {
            ThermalState::Cool => base,
            ThermalState::Warm => base.min(3).max(1),
            ThermalState::Throttled => base.min(2).max(1),
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum ThermalState {
    Cool,
    Warm,
    Throttled,
}

impl ThermalState {
    pub fn from_celsius(temp_c: f32) -> Self {
        if temp_c >= 43.0 {
            ThermalState::Throttled
        } else if temp_c >= 38.0 {
            ThermalState::Warm
        } else {
            ThermalState::Cool
        }
    }

    pub fn from_str_lossy(raw: &str) -> Self {
        match raw.trim().to_ascii_uppercase().as_str() {
            "THROTTLED" | "CRITICAL" | "SEVERE" => ThermalState::Throttled,
            "WARM" | "MODERATE" => ThermalState::Warm,
            _ => ThermalState::Cool,
        }
    }

    pub fn to_guard_state(&self) -> ThermalGuardState {
        match self {
            ThermalState::Cool => ThermalGuardState::Cool,
            ThermalState::Warm => ThermalGuardState::Warm,
            ThermalState::Throttled => ThermalGuardState::Throttled,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum RustModuleId {
    CanvasRenderer,
    Stage3D,
    LanServer,
    VideoExport,
    BrushParser,
    AudioSynth,
    FrameInterp,
}

impl RustModuleId {
    pub fn from_str_lossy(raw: &str) -> Option<Self> {
        match raw.trim().to_ascii_lowercase().as_str() {
            "canvas_renderer" | "canvas" => Some(RustModuleId::CanvasRenderer),
            "stage_3d" | "stage3d" => Some(RustModuleId::Stage3D),
            "lan_server" | "lan" | "multiplayer" => Some(RustModuleId::LanServer),
            "video_export" | "export" => Some(RustModuleId::VideoExport),
            "brush_parser" | "brushes" => Some(RustModuleId::BrushParser),
            "audio_synth" | "audio" => Some(RustModuleId::AudioSynth),
            "frame_interp" | "interp" => Some(RustModuleId::FrameInterp),
            _ => None,
        }
    }

    pub fn id_str(&self) -> &'static str {
        match self {
            RustModuleId::CanvasRenderer => "canvas_renderer",
            RustModuleId::Stage3D => "stage_3d",
            RustModuleId::LanServer => "lan_server",
            RustModuleId::VideoExport => "video_export",
            RustModuleId::BrushParser => "brush_parser",
            RustModuleId::AudioSynth => "audio_synth",
            RustModuleId::FrameInterp => "frame_interp",
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ModuleRuntimeStatus {
    pub module_id: String,
    pub enabled: bool,
    pub is_parked: bool,
    pub active_threads: usize,
    pub open_sockets: usize,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct OrchestratorSnapshot {
    pub power_profile: PowerProfileMode,
    pub thermal_state: ThermalState,
    pub fps_cap: u32,
    pub strict_dirty_rects: bool,
    pub active_worker_cap: usize,
    pub workers_parked: bool,
    pub pen_up_count: u64,
    pub modules: Vec<ModuleRuntimeStatus>,
}

struct OrchestratorState {
    profile: PowerProfileMode,
    thermal: ThermalState,
    workers_parked: bool,
    pen_up_count: u64,
    canvas_renderer_on: bool,
    stage_3d_on: bool,
    lan_server_on: bool,
    video_export_on: bool,
    brush_parser_on: bool,
    audio_synth_on: bool,
    frame_interp_on: bool,
}

impl Default for OrchestratorState {
    fn default() -> Self {
        Self {
            profile: PowerProfileMode::Normal,
            thermal: ThermalState::Cool,
            workers_parked: true,
            pen_up_count: 0,
            canvas_renderer_on: true,
            stage_3d_on: false,
            lan_server_on: false,
            video_export_on: false,
            brush_parser_on: false,
            audio_synth_on: false,
            frame_interp_on: false,
        }
    }
}

static ORCHESTRATOR: OnceLock<Mutex<OrchestratorState>> = OnceLock::new();

fn orchestrator_lock() -> &'static Mutex<OrchestratorState> {
    ORCHESTRATOR.get_or_init(|| Mutex::new(OrchestratorState::default()))
}

pub fn set_power_profile(mode: PowerProfileMode) -> OrchestratorSnapshot {
    if let Ok(mut st) = orchestrator_lock().lock() {
        st.profile = mode;
        if mode == PowerProfileMode::Eco {
            // Eco mode keeps only essential drawing modules active when others aren't actively exporting.
            st.stage_3d_on = false;
            st.frame_interp_on = false;
            st.audio_synth_on = false;
        }
    }
    if let Ok(mut mgr) = power_perf::global_power_perf().lock() {
        mgr.set_main_mode(mode.to_power_mode());
    }
    get_snapshot()
}

pub fn get_power_profile() -> PowerProfileMode {
    orchestrator_lock()
        .lock()
        .map(|st| st.profile)
        .unwrap_or(PowerProfileMode::Normal)
}

pub fn set_thermal_state(thermal: ThermalState) -> OrchestratorSnapshot {
    if let Ok(mut st) = orchestrator_lock().lock() {
        st.thermal = thermal;
    }
    if let Ok(mut mgr) = power_perf::global_power_perf().lock() {
        mgr.set_thermal(thermal.to_guard_state());
    }
    get_snapshot()
}

/// Enables or completely shuts down a Rust subsystem. When turned off, no background polling,
/// worker threads, or network sockets remain alive for that subsystem.
pub fn set_module_enabled(module_id: RustModuleId, enabled: bool) -> OrchestratorSnapshot {
    let mut should_shutdown_lan = false;
    if let Ok(mut st) = orchestrator_lock().lock() {
        match module_id {
            RustModuleId::CanvasRenderer => st.canvas_renderer_on = enabled,
            RustModuleId::Stage3D => st.stage_3d_on = enabled,
            RustModuleId::LanServer => {
                st.lan_server_on = enabled;
                if !enabled {
                    should_shutdown_lan = true;
                }
            }
            RustModuleId::VideoExport => st.video_export_on = enabled,
            RustModuleId::BrushParser => st.brush_parser_on = enabled,
            RustModuleId::AudioSynth => st.audio_synth_on = enabled,
            RustModuleId::FrameInterp => st.frame_interp_on = enabled,
        }
    }
    if should_shutdown_lan {
        lan_network::shutdown_lan_completely();
    }
    get_snapshot()
}

pub fn mark_stroke_started() {
    if let Ok(mut st) = orchestrator_lock().lock() {
        st.workers_parked = false;
        st.canvas_renderer_on = true;
    }
}

/// Immediately parks background rendering workers when the stylus/finger lifts (`ACTION_UP`),
/// dropping idle CPU wakeups to zero between strokes in Eco/Normal modes.
pub fn record_pen_up() {
    if let Ok(mut st) = orchestrator_lock().lock() {
        st.pen_up_count = st.pen_up_count.saturating_add(1);
        st.workers_parked = true;
    }
}

pub fn on_lifecycle_pause() -> OrchestratorSnapshot {
    if let Ok(mut st) = orchestrator_lock().lock() {
        st.workers_parked = true;
    }
    power_perf::set_app_paused(true);
    get_snapshot()
}

pub fn on_lifecycle_resume() -> OrchestratorSnapshot {
    power_perf::set_app_paused(false);
    get_snapshot()
}

pub fn effective_worker_cap() -> usize {
    let total_cores = crate::hardware_backend::parse_online_cpu_cores();
    orchestrator_lock()
        .lock()
        .map(|st| st.profile.worker_thread_cap(total_cores, st.thermal))
        .unwrap_or(2)
}

pub fn get_snapshot() -> OrchestratorSnapshot {
    let total_cores = crate::hardware_backend::parse_online_cpu_cores();
    let guard = orchestrator_lock().lock();
    let st = match guard.as_ref() {
        Ok(s) => s,
        Err(_) => {
            return OrchestratorSnapshot {
                power_profile: PowerProfileMode::Normal,
                thermal_state: ThermalState::Cool,
                fps_cap: 60,
                strict_dirty_rects: true,
                active_worker_cap: 2,
                workers_parked: true,
                pen_up_count: 0,
                modules: Vec::new(),
            };
        }
    };

    let worker_cap = st.profile.worker_thread_cap(total_cores, st.thermal);
    let active_draw_threads = if st.canvas_renderer_on && !st.workers_parked {
        worker_cap
    } else {
        0
    };
    let lan_active = st.lan_server_on && lan_network::is_lan_running();

    let modules = vec![
        ModuleRuntimeStatus {
            module_id: RustModuleId::CanvasRenderer.id_str().to_string(),
            enabled: st.canvas_renderer_on,
            is_parked: !st.canvas_renderer_on || st.workers_parked,
            active_threads: active_draw_threads,
            open_sockets: 0,
        },
        ModuleRuntimeStatus {
            module_id: RustModuleId::Stage3D.id_str().to_string(),
            enabled: st.stage_3d_on,
            is_parked: !st.stage_3d_on,
            active_threads: if st.stage_3d_on { 1 } else { 0 },
            open_sockets: 0,
        },
        ModuleRuntimeStatus {
            module_id: RustModuleId::LanServer.id_str().to_string(),
            enabled: st.lan_server_on,
            is_parked: !st.lan_server_on,
            active_threads: if lan_active { 1 } else { 0 },
            open_sockets: if lan_active { 1 } else { 0 },
        },
        ModuleRuntimeStatus {
            module_id: RustModuleId::VideoExport.id_str().to_string(),
            enabled: st.video_export_on,
            is_parked: !st.video_export_on,
            active_threads: if st.video_export_on { worker_cap } else { 0 },
            open_sockets: 0,
        },
        ModuleRuntimeStatus {
            module_id: RustModuleId::BrushParser.id_str().to_string(),
            enabled: st.brush_parser_on,
            is_parked: !st.brush_parser_on,
            active_threads: 0,
            open_sockets: 0,
        },
        ModuleRuntimeStatus {
            module_id: RustModuleId::AudioSynth.id_str().to_string(),
            enabled: st.audio_synth_on,
            is_parked: !st.audio_synth_on,
            active_threads: 0,
            open_sockets: 0,
        },
        ModuleRuntimeStatus {
            module_id: RustModuleId::FrameInterp.id_str().to_string(),
            enabled: st.frame_interp_on,
            is_parked: !st.frame_interp_on,
            active_threads: if st.frame_interp_on { worker_cap } else { 0 },
            open_sockets: 0,
        },
    ];

    OrchestratorSnapshot {
        power_profile: st.profile,
        thermal_state: st.thermal,
        fps_cap: if st.thermal == ThermalState::Throttled {
            60
        } else {
            st.profile.target_fps_cap()
        },
        strict_dirty_rects: st.profile != PowerProfileMode::Turbo || st.thermal != ThermalState::Cool,
        active_worker_cap: worker_cap,
        workers_parked: st.workers_parked,
        pen_up_count: st.pen_up_count,
        modules,
    }
}
