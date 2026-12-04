use crate::chunk_engine::WorldBounds;
use serde::{Deserialize, Serialize};
use std::collections::HashMap;

#[derive(Debug, Clone, Copy, Serialize, Deserialize)]
pub struct Mat2D {
    pub a: f32,
    pub b: f32,
    pub c: f32,
    pub d: f32,
    pub tx: f32,
    pub ty: f32,
}

impl Mat2D {
    pub fn identity() -> Self {
        Self {
            a: 1.0,
            b: 0.0,
            c: 0.0,
            d: 1.0,
            tx: 0.0,
            ty: 0.0,
        }
    }

    /// Builds sanitized transform `T(pos + pivot) * R(rot_deg) * S(sx, sy) * T(-pivot)`.
    pub fn from_instance(
        pos_x: f32,
        pos_y: f32,
        pivot_x: f32,
        pivot_y: f32,
        scale_x: f32,
        scale_y: f32,
        rot_deg: f32,
    ) -> Self {
        let sx = if scale_x.is_finite() { scale_x.clamp(-32.0, 32.0) } else { 1.0 };
        let sy = if scale_y.is_finite() { scale_y.clamp(-32.0, 32.0) } else { 1.0 };
        let px = if pivot_x.is_finite() { pivot_x } else { 0.0 };
        let py = if pivot_y.is_finite() { pivot_y } else { 0.0 };
        let dx = if pos_x.is_finite() { pos_x } else { 0.0 };
        let dy = if pos_y.is_finite() { pos_y } else { 0.0 };
        let r = if rot_deg.is_finite() { rot_deg.to_radians() } else { 0.0 };

        let cos_r = r.cos();
        let sin_r = r.sin();
        let a = sx * cos_r;
        let b = sx * sin_r;
        let c = -sy * sin_r;
        let d = sy * cos_r;
        let cx = px + dx;
        let cy = py + dy;
        Self {
            a,
            b,
            c,
            d,
            tx: cx - (a * px + c * py),
            ty: cy - (b * px + d * py),
        }
    }

    pub fn transform_point(&self, x: f32, y: f32) -> [f32; 2] {
        [self.a * x + self.c * y + self.tx, self.b * x + self.d * y + self.ty]
    }

    pub fn transform_bounds(&self, local: WorldBounds) -> WorldBounds {
        let corners = [
            self.transform_point(local.min_x, local.min_y),
            self.transform_point(local.max_x, local.min_y),
            self.transform_point(local.max_x, local.max_y),
            self.transform_point(local.min_x, local.max_y),
        ];
        let mut min_x = f32::INFINITY;
        let mut min_y = f32::INFINITY;
        let mut max_x = f32::NEG_INFINITY;
        let mut max_y = f32::NEG_INFINITY;
        for [px, py] in corners {
            if px < min_x {
                min_x = px;
            }
            if px > max_x {
                max_x = px;
            }
            if py < min_y {
                min_y = py;
            }
            if py > max_y {
                max_y = py;
            }
        }
        WorldBounds {
            min_x,
            min_y,
            max_x,
            max_y,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SymbolInstanceInput {
    pub instance_id: String,
    pub symbol_id: String,
    pub internal_tick: u32,
    pub pos_x: f32,
    pub pos_y: f32,
    pub pivot_x: f32,
    pub pivot_y: f32,
    pub scale_x: f32,
    pub scale_y: f32,
    pub rot_deg: f32,
    pub local_min_x: f32,
    pub local_min_y: f32,
    pub local_max_x: f32,
    pub local_max_y: f32,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SymbolDrawInstanceItem {
    pub instance_id: String,
    pub matrix: Mat2D,
    pub world_bounds: WorldBounds,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SymbolGpuInstancedBatch {
    pub master_key: String,
    pub symbol_id: String,
    pub internal_tick: u32,
    pub instances: Vec<SymbolDrawInstanceItem>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SymbolInstancingPlan {
    pub batches: Vec<SymbolGpuInstancedBatch>,
    pub visible_count: usize,
    pub culled_count: usize,
}

/// Hardened Module 3: builds validated 2D affine transforms, groups repeated instances
/// into GPU-instancing draw batches per `(symbol_id, internal_tick)` master, and frustum-culls offscreen symbols.
pub fn build_gpu_instanced_symbol_batches(
    inputs: &[SymbolInstanceInput],
    vp_bounds: WorldBounds,
) -> SymbolInstancingPlan {
    let mut grouped: HashMap<(String, u32), Vec<SymbolDrawInstanceItem>> = HashMap::new();
    let mut visible_count = 0usize;
    let mut culled_count = 0usize;

    for inp in inputs {
        let mat = Mat2D::from_instance(
            inp.pos_x,
            inp.pos_y,
            inp.pivot_x,
            inp.pivot_y,
            inp.scale_x,
            inp.scale_y,
            inp.rot_deg,
        );
        let local = WorldBounds {
            min_x: inp.local_min_x.min(inp.local_max_x),
            min_y: inp.local_min_y.min(inp.local_max_y),
            max_x: inp.local_min_x.max(inp.local_max_x),
            max_y: inp.local_min_y.max(inp.local_max_y),
        };
        let world = mat.transform_bounds(local);
        if world.intersects(&vp_bounds) {
            visible_count += 1;
            grouped
                .entry((inp.symbol_id.clone(), inp.internal_tick))
                .or_default()
                .push(SymbolDrawInstanceItem {
                    instance_id: inp.instance_id.clone(),
                    matrix: mat,
                    world_bounds: world,
                });
        } else {
            culled_count += 1;
        }
    }

    let mut batches: Vec<SymbolGpuInstancedBatch> = grouped
        .into_iter()
        .map(|((symbol_id, internal_tick), instances)| SymbolGpuInstancedBatch {
            master_key: format!("{}#{}", symbol_id, internal_tick),
            symbol_id,
            internal_tick,
            instances,
        })
        .collect();
    batches.sort_by(|a, b| a.master_key.cmp(&b.master_key));

    SymbolInstancingPlan {
        batches,
        visible_count,
        culled_count,
    }
}
