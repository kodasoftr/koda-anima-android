use crate::chunk_engine::{ChunkCommitPlan, ChunkEngine, WorldBounds};
use crate::continuous_canvas::{
    plan_continuous_viewport, ContinuousViewportPlan, TextureFilterConfig,
};
use crate::hardware_backend::{probe_hardware_report, HardwareCapabilitiesReport};
use crate::power_perf::{PowerAndPerfManager, PowerPerfPolicySnapshot, PowerSubMode, ThermalGuardState};
use serde::{Deserialize, Serialize};
use std::collections::VecDeque;
use std::sync::{Mutex, OnceLock};

#[derive(Debug, Clone, Copy, Serialize, Deserialize)]
pub struct StylusSample {
    pub x: f32,
    pub y: f32,
    pub pressure: f32,
    pub tilt_x: f32,
    pub tilt_y: f32,
    pub timestamp_ms: u64,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize)]
pub struct DirtyRectEvent {
    pub min_x: f32,
    pub min_y: f32,
    pub max_x: f32,
    pub max_y: f32,
    pub generation: u64,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize)]
pub struct PlayProjectionParams {
    pub buffer_width: i32,
    pub buffer_height: i32,
    pub proj_width: f32,
    pub proj_height: f32,
    pub scale_x: f32,
    pub scale_y: f32,
    pub allow_out_of_bounds: bool,
}

/// Computes exact Play double-buffer projection matrix scales so frames fit 100% cleanly
/// into `(buffer_w, buffer_h)` with zero cropping or clipping.
pub fn compute_play_projection(
    buffer_w: i32,
    buffer_h: i32,
    proj_w: f32,
    proj_h: f32,
) -> PlayProjectionParams {
    let bw = buffer_w.max(1);
    let bh = buffer_h.max(1);
    let pw = proj_w.max(1.0);
    let ph = proj_h.max(1.0);
    PlayProjectionParams {
        buffer_width: bw,
        buffer_height: bh,
        proj_width: pw,
        proj_height: ph,
        scale_x: bw as f32 / pw,
        scale_y: bh as f32 / ph,
        allow_out_of_bounds: true,
    }
}

/// 1-frame linear + velocity damped quadratic stylus predictor.
/// Keeps latency near-zero without overshooting corners on sharp turns.
pub fn predict_next_stylus_point(samples: &[StylusSample], lookahead_ms: f32) -> Option<[f32; 3]> {
    let n = samples.len();
    if n < 2 {
        return samples.last().map(|s| [s.x, s.y, s.pressure]);
    }
    let last = samples[n - 1];
    let prev = samples[n - 2];
    let dt = (last.timestamp_ms.saturating_sub(prev.timestamp_ms)).clamp(2, 40) as f32;
    let factor = (lookahead_ms.clamp(2.0, 14.0) / dt).clamp(0.15, 0.75);

    let vx = last.x - prev.x;
    let vy = last.y - prev.y;

    let (ax, ay) = if n >= 3 {
        let p2 = samples[n - 3];
        let v0x = prev.x - p2.x;
        let v0y = prev.y - p2.y;
        ((vx - v0x) * 0.25, (vy - v0y) * 0.25)
    } else {
        (0.0, 0.0)
    };

    let pred_x = last.x + (vx + ax) * factor;
    let pred_y = last.y + (vy + ay) * factor;
    let pred_p = last.pressure.clamp(0.05, 1.5);
    Some([pred_x, pred_y, pred_p])
}

/// Centralized Native Render Engine Core (`EngineCore` / `AppState`).
/// Owns bounded coalesced dirty-rect queue, chunk manager, power manager, and stylus predictor.
pub struct EngineCore {
    pub hardware: HardwareCapabilitiesReport,
    pub power: PowerAndPerfManager,
    pub chunks: ChunkEngine,
    pub continuous_filter: TextureFilterConfig,
    dirty_queue: VecDeque<DirtyRectEvent>,
    dirty_queue_cap: usize,
    stylus_ring: VecDeque<StylusSample>,
    generation_counter: u64,
}

impl EngineCore {
    pub fn new(supports_vulkan: bool, gles_major: i32, gpu_hint: &str) -> Self {
        Self {
            hardware: probe_hardware_report(supports_vulkan, gles_major, gpu_hint),
            power: PowerAndPerfManager::new(),
            chunks: ChunkEngine::new(1024),
            continuous_filter: TextureFilterConfig::default(),
            dirty_queue: VecDeque::with_capacity(64),
            dirty_queue_cap: 64,
            stylus_ring: VecDeque::with_capacity(8),
            generation_counter: 1,
        }
    }

    pub fn ingest_stylus_sample(&mut self, sample: StylusSample, brush_radius: f32) -> [f32; 3] {
        self.power.set_interacting(true);
        if self.stylus_ring.len() >= 8 {
            self.stylus_ring.pop_front();
        }
        self.stylus_ring.push_back(sample);

        let policy = self.power.compute_policy();
        let pred = if policy.stylus_prediction_enabled && self.stylus_ring.len() >= 2 {
            let slice: Vec<StylusSample> = self.stylus_ring.iter().copied().collect();
            predict_next_stylus_point(&slice, 6.5).unwrap_or([sample.x, sample.y, sample.pressure])
        } else {
            [sample.x, sample.y, sample.pressure]
        };

        let r = brush_radius.max(4.0);
        self.push_dirty_coalesced(DirtyRectEvent {
            min_x: sample.x.min(pred[0]) - r,
            min_y: sample.y.min(pred[1]) - r,
            max_x: sample.x.max(pred[0]) + r,
            max_y: sample.y.max(pred[1]) + r,
            generation: self.generation_counter,
        });
        pred
    }

    pub fn end_stylus_stroke(&mut self) {
        self.stylus_ring.clear();
        self.power.set_interacting(false);
    }

    /// Bounded event queue with spatial coalescing: avoids backlog & drops stale full-queue entries safely.
    pub fn push_dirty_coalesced(&mut self, ev: DirtyRectEvent) {
        if let Some(tail) = self.dirty_queue.back_mut() {
            if tail.generation == ev.generation {
                tail.min_x = tail.min_x.min(ev.min_x);
                tail.min_y = tail.min_y.min(ev.min_y);
                tail.max_x = tail.max_x.max(ev.max_x);
                tail.max_y = tail.max_y.max(ev.max_y);
                return;
            }
        }
        if self.dirty_queue.len() >= self.dirty_queue_cap {
            self.dirty_queue.pop_front();
        }
        self.dirty_queue.push_back(ev);
    }

    pub fn drain_dirty_union(&mut self) -> Option<DirtyRectEvent> {
        let first = self.dirty_queue.pop_front()?;
        let mut union = first;
        while let Some(next) = self.dirty_queue.pop_front() {
            union.min_x = union.min_x.min(next.min_x);
            union.min_y = union.min_y.min(next.min_y);
            union.max_x = union.max_x.max(next.max_x);
            union.max_y = union.max_y.max(next.max_y);
            union.generation = union.generation.max(next.generation);
        }
        Some(union)
    }

    pub fn set_power_sub_mode(&mut self, sub_mode: PowerSubMode) -> PowerPerfPolicySnapshot {
        self.power.set_sub_mode(sub_mode);
        self.power.compute_policy()
    }

    pub fn set_thermal(&mut self, thermal: ThermalGuardState) -> PowerPerfPolicySnapshot {
        self.power.set_thermal(thermal);
        self.power.compute_policy()
    }

    pub fn plan_chunks(
        &mut self,
        slice_id: u64,
        gen: u64,
        vp_bounds: WorldBounds,
        screen_px_per_world_px: f32,
        brush_radius: f32,
        overscan_world: f32,
    ) -> ChunkCommitPlan {
        self.generation_counter = self.generation_counter.max(gen);
        self.chunks.plan_viewport_and_cull(
            slice_id,
            gen,
            vp_bounds,
            screen_px_per_world_px,
            brush_radius,
            overscan_world,
        )
    }

    pub fn plan_continuous(
        &mut self,
        requested_zoom: f32,
        max_mip_levels: i32,
    ) -> ContinuousViewportPlan {
        self.generation_counter = self.generation_counter.saturating_add(1);
        plan_continuous_viewport(requested_zoom, self.continuous_filter, max_mip_levels)
    }
}

static GLOBAL_ENGINE_CORE: OnceLock<Mutex<EngineCore>> = OnceLock::new();

pub fn global_engine_core() -> &'static Mutex<EngineCore> {
    GLOBAL_ENGINE_CORE.get_or_init(|| Mutex::new(EngineCore::new(true, 3, "Adreno/Mali")))
}
