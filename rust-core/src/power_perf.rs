use serde::{Deserialize, Serialize};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Condvar, Mutex, OnceLock};
use std::time::Duration;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum PowerMode {
    Eco,
    Normal,
    Turbo,
}

impl PowerMode {
    pub fn from_str_lossy(raw: &str) -> Self {
        match raw.trim().to_ascii_uppercase().as_str() {
            "ECO" | "EFFICIENCY" | "EFICIENCIA" => PowerMode::Eco,
            "TURBO" | "PERFORMANCE" => PowerMode::Turbo,
            _ => PowerMode::Normal,
        }
    }

    pub fn as_str(&self) -> &'static str {
        match self {
            PowerMode::Eco => "ECO",
            PowerMode::Normal => "NORMAL",
            PowerMode::Turbo => "TURBO",
        }
    }
}

/// 12 deterministic power & thermal sub-modes (3 Main Modes × 4 Sub-options).
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum PowerSubMode {
    // Mode 1: Eco (Eficiência)
    EcoMin24Hz,
    EcoMed30Hz,
    EcoMax60Hz,
    EcoAuto,
    // Mode 2: Normal (Balanceado)
    NormalStable60Hz,
    NormalFluid90Hz,
    NormalDynamicOnDemand,
    NormalAutoBalanced,
    // Mode 3: Turbo (Performance)
    Turbo90Hz,
    Turbo120HzFrontBuf,
    TurboUnlimited,
    TurboAutoThermalGuard,
}

impl PowerSubMode {
    pub fn parent_mode(&self) -> PowerMode {
        match self {
            PowerSubMode::EcoMin24Hz
            | PowerSubMode::EcoMed30Hz
            | PowerSubMode::EcoMax60Hz
            | PowerSubMode::EcoAuto => PowerMode::Eco,
            PowerSubMode::NormalStable60Hz
            | PowerSubMode::NormalFluid90Hz
            | PowerSubMode::NormalDynamicOnDemand
            | PowerSubMode::NormalAutoBalanced => PowerMode::Normal,
            PowerSubMode::Turbo90Hz
            | PowerSubMode::Turbo120HzFrontBuf
            | PowerSubMode::TurboUnlimited
            | PowerSubMode::TurboAutoThermalGuard => PowerMode::Turbo,
        }
    }

    pub fn default_for_mode(mode: PowerMode) -> Self {
        match mode {
            PowerMode::Eco => PowerSubMode::EcoAuto,
            PowerMode::Normal => PowerSubMode::NormalAutoBalanced,
            PowerMode::Turbo => PowerSubMode::TurboAutoThermalGuard,
        }
    }

    pub fn from_str_lossy(raw: &str) -> Self {
        match raw.trim().to_ascii_uppercase().as_str() {
            "ECO_MIN_24HZ" => PowerSubMode::EcoMin24Hz,
            "ECO_MED_30HZ" => PowerSubMode::EcoMed30Hz,
            "ECO_MAX_60HZ" => PowerSubMode::EcoMax60Hz,
            "ECO_AUTO" | "ECO" => PowerSubMode::EcoAuto,
            "NORMAL_STABLE_60HZ" => PowerSubMode::NormalStable60Hz,
            "NORMAL_FLUID_90HZ" => PowerSubMode::NormalFluid90Hz,
            "NORMAL_DYNAMIC_ON_DEMAND" => PowerSubMode::NormalDynamicOnDemand,
            "NORMAL_AUTO_BALANCED" | "NORMAL" => PowerSubMode::NormalAutoBalanced,
            "TURBO_90HZ" => PowerSubMode::Turbo90Hz,
            "TURBO_120HZ_FRONTBUF" => PowerSubMode::Turbo120HzFrontBuf,
            "TURBO_UNLIMITED" => PowerSubMode::TurboUnlimited,
            "TURBO_AUTO_THERMAL_GUARD" | "TURBO" => PowerSubMode::TurboAutoThermalGuard,
            _ => PowerSubMode::NormalAutoBalanced,
        }
    }

    pub fn as_str(&self) -> &'static str {
        match self {
            PowerSubMode::EcoMin24Hz => "ECO_MIN_24HZ",
            PowerSubMode::EcoMed30Hz => "ECO_MED_30HZ",
            PowerSubMode::EcoMax60Hz => "ECO_MAX_60HZ",
            PowerSubMode::EcoAuto => "ECO_AUTO",
            PowerSubMode::NormalStable60Hz => "NORMAL_STABLE_60HZ",
            PowerSubMode::NormalFluid90Hz => "NORMAL_FLUID_90HZ",
            PowerSubMode::NormalDynamicOnDemand => "NORMAL_DYNAMIC_ON_DEMAND",
            PowerSubMode::NormalAutoBalanced => "NORMAL_AUTO_BALANCED",
            PowerSubMode::Turbo90Hz => "TURBO_90HZ",
            PowerSubMode::Turbo120HzFrontBuf => "TURBO_120HZ_FRONTBUF",
            PowerSubMode::TurboUnlimited => "TURBO_UNLIMITED",
            PowerSubMode::TurboAutoThermalGuard => "TURBO_AUTO_THERMAL_GUARD",
        }
    }

    pub fn nominal_fps_cap(&self, display_max_hz: u32, is_interacting: bool, heavy_scene: bool) -> u32 {
        let cap_hw = display_max_hz.clamp(24, 240);
        match self {
            PowerSubMode::EcoMin24Hz => 24,
            PowerSubMode::EcoMed30Hz => 30,
            PowerSubMode::EcoMax60Hz => 60.min(cap_hw),
            PowerSubMode::EcoAuto => if is_interacting { 45.min(cap_hw) } else { 24 },
            PowerSubMode::NormalStable60Hz => 60.min(cap_hw),
            PowerSubMode::NormalFluid90Hz => 90.min(cap_hw),
            PowerSubMode::NormalDynamicOnDemand => if is_interacting { 90.min(cap_hw) } else { 0 },
            PowerSubMode::NormalAutoBalanced => {
                if !is_interacting {
                    0
                } else if heavy_scene {
                    60.min(cap_hw)
                } else {
                    90.min(cap_hw)
                }
            }
            PowerSubMode::Turbo90Hz => 90.min(cap_hw),
            PowerSubMode::Turbo120HzFrontBuf => 120.min(cap_hw),
            PowerSubMode::TurboUnlimited => cap_hw,
            PowerSubMode::TurboAutoThermalGuard => 120.min(cap_hw),
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum ThermalGuardState {
    Cool,
    Warm,
    Throttled,
    Critical,
}

impl ThermalGuardState {
    pub fn from_celsius(temp_c: f32) -> Self {
        if temp_c >= 45.0 {
            ThermalGuardState::Critical
        } else if temp_c >= 42.0 {
            ThermalGuardState::Throttled
        } else if temp_c >= 38.0 {
            ThermalGuardState::Warm
        } else {
            ThermalGuardState::Cool
        }
    }

    pub fn from_str_lossy(raw: &str) -> Self {
        match raw.trim().to_ascii_uppercase().as_str() {
            "CRITICAL" | "EMERGENCY" => ThermalGuardState::Critical,
            "THROTTLED" | "SEVERE" => ThermalGuardState::Throttled,
            "WARM" | "MODERATE" | "LIGHT" => ThermalGuardState::Warm,
            _ => ThermalGuardState::Cool,
        }
    }

    pub fn as_str(&self) -> &'static str {
        match self {
            ThermalGuardState::Cool => "COOL",
            ThermalGuardState::Warm => "WARM",
            ThermalGuardState::Throttled => "THROTTLED",
            ThermalGuardState::Critical => "CRITICAL",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum CpuAffinityPolicy {
    LittleCoresOnly,
    AdaptiveBalanced,
    BigCoresPreferred,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PowerPerfPolicySnapshot {
    pub main_mode: PowerMode,
    pub sub_mode: PowerSubMode,
    pub thermal_state: ThermalGuardState,
    pub cpu_affinity: CpuAffinityPolicy,
    pub effective_fps_cap: u32,
    pub idle_fps_zero: bool,
    pub active_workers: usize,
    pub lan_tick_hz: u32,
    pub front_buffer_enabled: bool,
    pub strict_dirty_rects: bool,
    pub stylus_prediction_enabled: bool,
    pub wake_count: u64,
}

#[derive(Debug, Clone)]
pub struct WorkloadMetrics {
    pub total_cores: usize,
    pub display_max_hz: u32,
    pub is_interacting: bool,
    pub active_layers: usize,
    pub active_symbols: usize,
    pub brush_radius_px: f32,
    pub front_buffer_supported: bool,
}

impl Default for WorkloadMetrics {
    fn default() -> Self {
        Self {
            total_cores: std::thread::available_parallelism()
                .map(|n| n.get())
                .unwrap_or(4)
                .max(2),
            display_max_hz: 120,
            is_interacting: false,
            active_layers: 1,
            active_symbols: 0,
            brush_radius_px: 12.0,
            front_buffer_supported: true,
        }
    }
}

pub struct PowerAndPerfManager {
    sub_mode: PowerSubMode,
    thermal: ThermalGuardState,
    metrics: WorkloadMetrics,
    wake_flag: AtomicBool,
    wake_counter: AtomicU64,
    idle_lock: Mutex<bool>,
    idle_cond: Condvar,
}

impl PowerAndPerfManager {
    pub fn new() -> Self {
        Self {
            sub_mode: PowerSubMode::NormalAutoBalanced,
            thermal: ThermalGuardState::Cool,
            metrics: WorkloadMetrics::default(),
            wake_flag: AtomicBool::new(false),
            wake_counter: AtomicU64::new(0),
            idle_lock: Mutex::new(false),
            idle_cond: Condvar::new(),
        }
    }

    pub fn set_sub_mode(&mut self, sub_mode: PowerSubMode) {
        self.sub_mode = sub_mode;
    }

    pub fn set_main_mode(&mut self, mode: PowerMode) {
        if self.sub_mode.parent_mode() != mode {
            self.sub_mode = PowerSubMode::default_for_mode(mode);
        }
    }

    pub fn set_thermal(&mut self, thermal: ThermalGuardState) {
        self.thermal = thermal;
    }

    pub fn update_workload(&mut self, metrics: WorkloadMetrics) {
        self.metrics = metrics;
    }

    pub fn set_interacting(&mut self, interacting: bool) {
        self.metrics.is_interacting = interacting;
        if interacting {
            self.signal_wake();
        }
    }

    /// Event-driven worker wake (< 1ms) with zero busy-wait polling.
    pub fn signal_wake(&self) {
        self.wake_flag.store(true, Ordering::Release);
        self.wake_counter.fetch_add(1, Ordering::Relaxed);
        if let Ok(mut pending) = self.idle_lock.lock() {
            *pending = true;
            self.idle_cond.notify_all();
        }
    }

    /// Parks a background thread until an input/dirty-rect event arrives or timeout elapses.
    pub fn wait_for_work_timeout(&self, max_wait: Duration) -> bool {
        if self.wake_flag.swap(false, Ordering::AcqRel) {
            return true;
        }
        let Ok(mut pending) = self.idle_lock.lock() else {
            return false;
        };
        if !*pending {
            let Ok((guard, _)) = self.idle_cond.wait_timeout(pending, max_wait) else {
                return false;
            };
            pending = guard;
        }
        let woke = *pending;
        *pending = false;
        woke
    }

    pub fn compute_policy(&self) -> PowerPerfPolicySnapshot {
        if self.wake_flag.load(Ordering::Acquire) == false && !self.metrics.is_interacting {
            // Normal idle evaluation falls through below
        }
        let mode = self.sub_mode.parent_mode();
        let heavy_scene = self.metrics.active_layers >= 6
            || self.metrics.active_symbols >= 4
            || self.metrics.brush_radius_px >= 64.0;

        let base_fps = self.sub_mode.nominal_fps_cap(
            self.metrics.display_max_hz,
            self.metrics.is_interacting,
            heavy_scene,
        );

        // Thermal Guard stepdown: 120Hz -> 90Hz -> 60Hz -> 30Hz (no sudden frame drops).
        let effective_fps_cap = if self.metrics.display_max_hz == 0 {
            0
        } else if base_fps == 0 {
            0
        } else {
            match self.thermal {
                ThermalGuardState::Cool => base_fps,
                ThermalGuardState::Warm => base_fps.min(90),
                ThermalGuardState::Throttled => base_fps.min(60),
                ThermalGuardState::Critical => base_fps.min(30),
            }
        };

        let cores = self.metrics.total_cores.max(1);
        let raw_workers = match mode {
            PowerMode::Eco => 1,
            PowerMode::Normal => {
                if heavy_scene && self.metrics.is_interacting {
                    (cores / 2).clamp(2, 4)
                } else {
                    2.min(cores)
                }
            }
            PowerMode::Turbo => {
                if heavy_scene {
                    cores.clamp(2, 6)
                } else {
                    cores.clamp(2, 4)
                }
            }
        };

        let active_workers = match self.thermal {
            ThermalGuardState::Cool => raw_workers,
            ThermalGuardState::Warm => raw_workers.min(3).max(1),
            ThermalGuardState::Throttled => raw_workers.min(2).max(1),
            ThermalGuardState::Critical => 1,
        };

        let cpu_affinity = match (mode, self.thermal) {
            (PowerMode::Eco, _) | (_, ThermalGuardState::Critical) => CpuAffinityPolicy::LittleCoresOnly,
            (PowerMode::Turbo, ThermalGuardState::Cool) => CpuAffinityPolicy::BigCoresPreferred,
            _ => CpuAffinityPolicy::AdaptiveBalanced,
        };

        let lan_tick_hz = match (mode, self.thermal) {
            (PowerMode::Eco, _) | (_, ThermalGuardState::Critical) => 30,
            (PowerMode::Turbo, ThermalGuardState::Cool) => 120,
            (PowerMode::Turbo, ThermalGuardState::Warm) => 90,
            _ => 60,
        };

        let front_buffer_enabled = self.metrics.front_buffer_supported
            && matches!(
                self.sub_mode,
                PowerSubMode::Turbo120HzFrontBuf | PowerSubMode::TurboUnlimited | PowerSubMode::TurboAutoThermalGuard
            )
            && self.thermal == ThermalGuardState::Cool;

        let strict_dirty_rects = mode == PowerMode::Eco
            || self.sub_mode == PowerSubMode::NormalDynamicOnDemand
            || self.thermal != ThermalGuardState::Cool;

        let stylus_prediction_enabled =
            mode != PowerMode::Eco && self.thermal != ThermalGuardState::Critical;

        PowerPerfPolicySnapshot {
            main_mode: mode,
            sub_mode: self.sub_mode,
            thermal_state: self.thermal,
            cpu_affinity,
            effective_fps_cap,
            idle_fps_zero: !self.metrics.is_interacting
                && (mode == PowerMode::Eco
                    || matches!(
                        self.sub_mode,
                        PowerSubMode::NormalDynamicOnDemand | PowerSubMode::NormalAutoBalanced
                    )),
            active_workers,
            lan_tick_hz,
            front_buffer_enabled,
            strict_dirty_rects,
            stylus_prediction_enabled,
            wake_count: self.wake_counter.load(Ordering::Relaxed),
        }
    }
}

static GLOBAL_POWER_PERF: OnceLock<Mutex<PowerAndPerfManager>> = OnceLock::new();
static SAVED_DISPLAY_HZ: std::sync::atomic::AtomicU32 = std::sync::atomic::AtomicU32::new(60);

pub fn global_power_perf() -> &'static Mutex<PowerAndPerfManager> {
    GLOBAL_POWER_PERF.get_or_init(|| Mutex::new(PowerAndPerfManager::new()))
}

pub fn set_power_sub_mode_code(code: &str) -> PowerPerfPolicySnapshot {
    if let Ok(mut mgr) = global_power_perf().lock() {
        mgr.set_sub_mode(PowerSubMode::from_str_lossy(code));
        return mgr.compute_policy();
    }
    PowerAndPerfManager::new().compute_policy()
}

pub fn set_power_thermal_code(code: &str) -> PowerPerfPolicySnapshot {
    if let Ok(mut mgr) = global_power_perf().lock() {
        mgr.set_thermal(ThermalGuardState::from_str_lossy(code));
        return mgr.compute_policy();
    }
    PowerAndPerfManager::new().compute_policy()
}

pub fn set_power_interacting(interacting: bool) -> PowerPerfPolicySnapshot {
    if let Ok(mut mgr) = global_power_perf().lock() {
        mgr.set_interacting(interacting);
        return mgr.compute_policy();
    }
    PowerAndPerfManager::new().compute_policy()
}

pub fn update_display_and_hw_metrics(display_max_hz: u32, front_buffer_supported: bool) -> PowerPerfPolicySnapshot {
    let clamped_hz = display_max_hz.clamp(24, 240);
    SAVED_DISPLAY_HZ.store(clamped_hz, Ordering::Relaxed);
    if let Ok(mut mgr) = global_power_perf().lock() {
        mgr.metrics.display_max_hz = clamped_hz;
        mgr.metrics.front_buffer_supported = front_buffer_supported;
        return mgr.compute_policy();
    }
    PowerAndPerfManager::new().compute_policy()
}

pub fn set_app_paused(paused: bool) -> PowerPerfPolicySnapshot {
    if let Ok(mut mgr) = global_power_perf().lock() {
        mgr.metrics.is_interacting = false;
        if paused {
            mgr.metrics.display_max_hz = 0;
        } else {
            let restored = SAVED_DISPLAY_HZ.load(Ordering::Relaxed).clamp(24, 240);
            mgr.metrics.display_max_hz = restored;
            mgr.signal_wake();
        }
        return mgr.compute_policy();
    }
    PowerAndPerfManager::new().compute_policy()
}

pub fn current_power_policy() -> PowerPerfPolicySnapshot {
    if let Ok(mgr) = global_power_perf().lock() {
        return mgr.compute_policy();
    }
    PowerAndPerfManager::new().compute_policy()
}
