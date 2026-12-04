use serde::{Deserialize, Serialize};
use std::collections::{HashMap, HashSet};
use std::sync::{Mutex, OnceLock};

pub const CHUNK_TILE_SIZE_PX: usize = 256;
pub const MIN_CHUNK_PADDING_PX: f32 = 48.0;
pub const MAX_CHUNK_PADDING_PX: f32 = 420.0;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
pub struct ChunkCoord {
    pub slice_hash: u64,
    pub lod_level: i32,
    pub cx: i32,
    pub cy: i32,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize)]
pub struct WorldBounds {
    pub min_x: f32,
    pub min_y: f32,
    pub max_x: f32,
    pub max_y: f32,
}

impl WorldBounds {
    pub fn empty() -> Self {
        Self {
            min_x: 0.0,
            min_y: 0.0,
            max_x: 0.0,
            max_y: 0.0,
        }
    }

    pub fn from_points_and_brush(points_xy: &[f32], brush_radius_px: f32) -> Self {
        if points_xy.len() < 2 {
            return Self::empty();
        }
        let mut min_x = f32::INFINITY;
        let mut min_y = f32::INFINITY;
        let mut max_x = f32::NEG_INFINITY;
        let mut max_y = f32::NEG_INFINITY;
        let mut i = 0usize;
        while i + 1 < points_xy.len() {
            let x = points_xy[i];
            let y = points_xy[i + 1];
            if x < min_x {
                min_x = x;
            }
            if x > max_x {
                max_x = x;
            }
            if y < min_y {
                min_y = y;
            }
            if y > max_y {
                max_y = y;
            }
            i += 2;
        }
        let pad = (brush_radius_px * 2.5 + MIN_CHUNK_PADDING_PX)
            .clamp(MIN_CHUNK_PADDING_PX, MAX_CHUNK_PADDING_PX);
        Self {
            min_x: min_x - pad,
            min_y: min_y - pad,
            max_x: max_x + pad,
            max_y: max_y + pad,
        }
    }

    pub fn intersects(&self, other: &WorldBounds) -> bool {
        self.max_x >= other.min_x
            && self.min_x <= other.max_x
            && self.max_y >= other.min_y
            && self.min_y <= other.max_y
    }

    pub fn expanded(&self, pad: f32) -> Self {
        let p = pad.max(0.0);
        Self {
            min_x: self.min_x - p,
            min_y: self.min_y - p,
            max_x: self.max_x + p,
            max_y: self.max_y + p,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ChunkCommitPlan {
    pub lod_level: i32,
    pub lod_scale: f32,
    pub chunk_world_span: f32,
    pub visible_coords: Vec<[i32; 2]>,
    pub culled_offscreen_count: usize,
    pub atomic_swap_ready: bool,
    pub padding_world_px: f32,
    pub active_generation: u64,
}

#[derive(Debug, Clone)]
struct ChunkSurfaceEntry {
    generation: u64,
    bounds: WorldBounds,
    last_used_seq: u64,
}

/// From-scratch Rust World-Space Chunk Manager:
/// - Tracks chunks purely in Global Canvas World Coordinates (never chunk-local gradient space).
/// - Uses double-buffered Front/Back generation maps so ongoing renders never clear visible tiles mid-draw;
///   swaps atomically only when all visible viewport chunks for the target generation are ready.
/// - Evicts offscreen chunks strictly outside the viewport frustum (desrenderizacao total fora da viewport).
/// - Expands dirty bounds by brush radius padding across chunk borders to prevent clipped strokes/seams.
pub struct ChunkEngine {
    front_chunks: HashMap<(u64, i32, i32, i32), ChunkSurfaceEntry>,
    back_chunks: HashMap<(u64, i32, i32, i32), ChunkSurfaceEntry>,
    front_generations: HashMap<u64, u64>,
    pending_generations: HashMap<u64, u64>,
    access_seq: u64,
    max_resident_chunks: usize,
}

impl ChunkEngine {
    pub fn new(max_resident_chunks: usize) -> Self {
        Self {
            front_chunks: HashMap::with_capacity(256),
            back_chunks: HashMap::with_capacity(256),
            front_generations: HashMap::new(),
            pending_generations: HashMap::new(),
            access_seq: 0,
            max_resident_chunks: max_resident_chunks.max(32),
        }
    }

    pub fn select_lod(screen_px_per_world_px: f32) -> (i32, f32) {
        let safe = screen_px_per_world_px.clamp(0.05, 16.0);
        let lod = (safe * 0.85).log2().ceil().clamp(-3.0, 2.0) as i32;
        let scale = 2.0f32.powi(lod);
        (lod, scale)
    }

    pub fn plan_viewport_and_cull(
        &mut self,
        slice_id: u64,
        target_generation: u64,
        vp_bounds: WorldBounds,
        screen_px_per_world_px: f32,
        brush_radius_px: f32,
        overscan_world: f32,
    ) -> ChunkCommitPlan {
        let (lod, scale) = Self::select_lod(screen_px_per_world_px);
        let chunk_span = (CHUNK_TILE_SIZE_PX as f32 / scale).max(1.0);
        let expanded_vp = vp_bounds.expanded(overscan_world);

        let min_cx = (expanded_vp.min_x / chunk_span).floor() as i32;
        let max_cx = ((expanded_vp.max_x - 0.001) / chunk_span).floor().max(min_cx as f32) as i32;
        let min_cy = (expanded_vp.min_y / chunk_span).floor() as i32;
        let max_cy = ((expanded_vp.max_y - 0.001) / chunk_span).floor().max(min_cy as f32) as i32;

        // Strictly unrender / cull any chunk outside the viewport frustum
        let before_front = self.front_chunks.len();
        self.front_chunks
            .retain(|k, entry| k.0 != slice_id || entry.bounds.intersects(&expanded_vp));
        let before_back = self.back_chunks.len();
        self.back_chunks
            .retain(|k, entry| k.0 != slice_id || entry.bounds.intersects(&expanded_vp));
        let culled = before_front
            .saturating_sub(self.front_chunks.len())
            .saturating_add(before_back.saturating_sub(self.back_chunks.len()));

        let mut visible = Vec::new();
        let span_x = (max_cx - min_cx).clamp(0, 28);
        let span_y = (max_cy - min_cy).clamp(0, 28);
        let capped_max_cx = min_cx + span_x;
        let capped_max_cy = min_cy + span_y;

        self.pending_generations.insert(slice_id, target_generation);

        let mut all_back_ready = true;
        for cy in min_cy..=capped_max_cy {
            for cx in min_cx..=capped_max_cx {
                visible.push([cx, cy]);
                let key = (slice_id, lod, cx, cy);
                let back_ready = self
                    .back_chunks
                    .get(&key)
                    .map(|e| e.generation == target_generation)
                    .unwrap_or(false);
                let front_ready = self
                    .front_chunks
                    .get(&key)
                    .map(|e| e.generation == target_generation)
                    .unwrap_or(false);
                if !back_ready && !front_ready {
                    all_back_ready = false;
                }
            }
        }

        if all_back_ready {
            self.commit_atomic_swap(slice_id, target_generation, lod, &visible);
        }

        let padding_world_px =
            ((brush_radius_px * 2.5 + MIN_CHUNK_PADDING_PX) / scale).clamp(48.0, MAX_CHUNK_PADDING_PX);

        let active_gen = self
            .front_generations
            .get(&slice_id)
            .copied()
            .unwrap_or(target_generation);

        ChunkCommitPlan {
            lod_level: lod,
            lod_scale: scale,
            chunk_world_span: chunk_span,
            visible_coords: visible,
            culled_offscreen_count: culled,
            atomic_swap_ready: all_back_ready,
            padding_world_px,
            active_generation: active_gen,
        }
    }

    /// Stages one rendered chunk into the back-buffer generation without disturbing `front_chunks`.
    pub fn stage_back_chunk(
        &mut self,
        slice_id: u64,
        generation: u64,
        lod_level: i32,
        cx: i32,
        cy: i32,
        chunk_span: f32,
    ) {
        self.access_seq = self.access_seq.saturating_add(1);
        let bounds = WorldBounds {
            min_x: cx as f32 * chunk_span,
            min_y: cy as f32 * chunk_span,
            max_x: (cx + 1) as f32 * chunk_span,
            max_y: (cy + 1) as f32 * chunk_span,
        };
        self.back_chunks.insert(
            (slice_id, lod_level, cx, cy),
            ChunkSurfaceEntry {
                generation,
                bounds,
                last_used_seq: self.access_seq,
            },
        );
        self.enforce_budget();
    }

    /// Commits back-buffer chunks into `front_chunks` atomically once every visible chunk is complete.
    pub fn commit_atomic_swap(
        &mut self,
        slice_id: u64,
        generation: u64,
        lod_level: i32,
        visible_coords: &[[i32; 2]],
    ) -> bool {
        let mut ready_set = HashSet::with_capacity(visible_coords.len());
        for &[cx, cy] in visible_coords {
            let key = (slice_id, lod_level, cx, cy);
            let ok = self
                .back_chunks
                .get(&key)
                .map(|e| e.generation == generation)
                .unwrap_or(false)
                || self
                    .front_chunks
                    .get(&key)
                    .map(|e| e.generation == generation)
                    .unwrap_or(false);
            if !ok {
                return false;
            }
            ready_set.insert(key);
        }

        for key in ready_set {
            if let Some(entry) = self.back_chunks.remove(&key) {
                self.front_chunks.insert(key, entry);
            }
        }
        self.front_generations.insert(slice_id, generation);
        true
    }

    /// Computes padded chunk coordinates touched by a stroke/bucket dirty rect across borders.
    pub fn dirty_chunks_for_bounds(
        bounds: WorldBounds,
        lod_scale: f32,
        brush_radius_px: f32,
    ) -> Vec<[i32; 2]> {
        let chunk_span = (CHUNK_TILE_SIZE_PX as f32 / lod_scale.max(0.05)).max(1.0);
        let pad = ((brush_radius_px * 2.5 + MIN_CHUNK_PADDING_PX) / lod_scale.max(0.05))
            .clamp(MIN_CHUNK_PADDING_PX, MAX_CHUNK_PADDING_PX);
        let padded = bounds.expanded(pad);
        let min_cx = (padded.min_x / chunk_span).floor() as i32;
        let max_cx = ((padded.max_x - 0.001) / chunk_span).floor().max(min_cx as f32) as i32;
        let min_cy = (padded.min_y / chunk_span).floor() as i32;
        let max_cy = ((padded.max_y - 0.001) / chunk_span).floor().max(min_cy as f32) as i32;

        let mut out = Vec::new();
        for cy in min_cy..=max_cy {
            for cx in min_cx..=max_cx {
                out.push([cx, cy]);
                if out.len() >= 128 {
                    return out;
                }
            }
        }
        out
    }

    fn enforce_budget(&mut self) {
        if self.front_chunks.len() + self.back_chunks.len() <= self.max_resident_chunks {
            return;
        }
        while self.back_chunks.len() > self.max_resident_chunks / 2 {
            let oldest = self
                .back_chunks
                .iter()
                .min_by_key(|(_, e)| e.last_used_seq)
                .map(|(k, _)| *k);
            if let Some(k) = oldest {
                self.back_chunks.remove(&k);
            } else {
                break;
            }
        }
        while self.front_chunks.len() + self.back_chunks.len() > self.max_resident_chunks {
            let oldest = self
                .front_chunks
                .iter()
                .min_by_key(|(_, e)| e.last_used_seq)
                .map(|(k, _)| *k);
            if let Some(k) = oldest {
                self.front_chunks.remove(&k);
            } else {
                break;
            }
        }
    }

    pub fn resident_chunk_count(&self) -> usize {
        self.front_chunks.len() + self.back_chunks.len()
    }
}

static GLOBAL_CHUNK_ENGINE: OnceLock<Mutex<ChunkEngine>> = OnceLock::new();

pub fn global_chunk_engine() -> &'static Mutex<ChunkEngine> {
    GLOBAL_CHUNK_ENGINE.get_or_init(|| Mutex::new(ChunkEngine::new(1024)))
}
