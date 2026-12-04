use serde::{Deserialize, Serialize};
use std::fmt;

/// Errors returned by the Rust Timeline & Symbol engine (zero-panic, Result-based).
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum TimelineError {
    EmptyTimeline,
    InvalidFrameSelection,
    InvalidLayerIndex(usize),
    SelfRecursiveSymbol(String),
    InvalidSymbolName,
    SerializationFailed(String),
}

impl fmt::Display for TimelineError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            TimelineError::EmptyTimeline => write!(f, "Timeline has no frames"),
            TimelineError::InvalidFrameSelection => write!(f, "No valid frame indices selected"),
            TimelineError::InvalidLayerIndex(idx) => write!(f, "Invalid layer index: {}", idx),
            TimelineError::SelfRecursiveSymbol(id) => {
                write!(f, "Cannot nest symbol {} inside itself", id)
            }
            TimelineError::InvalidSymbolName => write!(f, "Symbol name cannot be empty"),
            TimelineError::SerializationFailed(msg) => {
                write!(f, "Timeline serialization failed: {}", msg)
            }
        }
    }
}

impl std::error::Error for TimelineError {}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum SymbolBehavior {
    Graphic,
    MovieClip,
}

impl Default for SymbolBehavior {
    fn default() -> Self {
        SymbolBehavior::Graphic
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TimelineLayer {
    pub id: String,
    pub name: String,
    #[serde(default = "default_true")]
    pub is_visible: bool,
    #[serde(default = "default_one_f32")]
    pub opacity: f32,
    #[serde(default)]
    pub cel_start_tick: Option<u32>,
    #[serde(default)]
    pub cel_hold_ticks: Option<u32>,
    #[serde(default)]
    pub payload_json: serde_json::Value,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TimelineFrame {
    pub id: String,
    #[serde(default = "default_one_u32")]
    pub hold_frames: u32,
    #[serde(default)]
    pub layers: Vec<TimelineLayer>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Symbol {
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub behavior: SymbolBehavior,
    pub pivot_x: f32,
    pub pivot_y: f32,
    pub internal_frames: Vec<TimelineFrame>,
    pub total_internal_ticks: u32,
    #[serde(default)]
    pub nested_instances: Vec<SymbolInstance>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SymbolInstance {
    pub id: String,
    pub symbol_id: String,
    pub name: String,
    pub behavior: SymbolBehavior,
    pub start_tick: u32,
    pub duration_ticks: u32,
    pub layer_index: usize,
    pub pivot_x: f32,
    pub pivot_y: f32,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Timeline {
    #[serde(default = "default_fps")]
    pub fps: u32,
    #[serde(default)]
    pub frames: Vec<TimelineFrame>,
    #[serde(default)]
    pub symbols: Vec<Symbol>,
    #[serde(default)]
    pub symbol_instances: Vec<SymbolInstance>,
}

fn default_true() -> bool {
    true
}
fn default_one_f32() -> f32 {
    1.0
}
fn default_one_u32() -> u32 {
    1
}
fn default_fps() -> u32 {
    12
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CreateSymbolRequest {
    pub symbol_id: String,
    pub instance_id: String,
    pub name: String,
    #[serde(default)]
    pub behavior: SymbolBehavior,
    pub selected_frame_indices: Vec<usize>,
    #[serde(default)]
    pub selected_layer_indices: Vec<usize>,
    #[serde(default)]
    pub preferred_symbol_track: usize,
    #[serde(default)]
    pub pivot_x: f32,
    #[serde(default)]
    pub pivot_y: f32,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CreateSymbolResponse {
    pub timeline: Timeline,
    pub created_symbol: Symbol,
    pub created_instance: SymbolInstance,
}

impl Timeline {
    /// Computes the timeline start tick of `frame_idx` based on preceding `hold_frames`.
    pub fn frame_start_tick(&self, frame_idx: usize) -> u32 {
        let mut tick = 0u32;
        for f in self.frames.iter().take(frame_idx) {
            tick = tick.saturating_add(f.hold_frames.max(1));
        }
        tick
    }

    /// Converts selected frames (and optional layer subset) into a reusable `Symbol`,
    /// **transferring ownership** (removing/cutting the frames or cels out of the parent timeline)
    /// and replacing that interval with a single `SymbolInstance`.
    pub fn create_symbol(
        &mut self,
        req: CreateSymbolRequest,
    ) -> Result<(Symbol, SymbolInstance), TimelineError> {
        if self.frames.is_empty() {
            return Err(TimelineError::EmptyTimeline);
        }
        let clean_name = req.name.trim();
        if clean_name.is_empty() {
            return Err(TimelineError::InvalidSymbolName);
        }

        let mut frame_indices: Vec<usize> = req
            .selected_frame_indices
            .into_iter()
            .filter(|&idx| idx < self.frames.len())
            .collect();
        frame_indices.sort_unstable();
        frame_indices.dedup();
        if frame_indices.is_empty() {
            return Err(TimelineError::InvalidFrameSelection);
        }

        let max_layers = self
            .frames
            .iter()
            .map(|f| f.layers.len())
            .max()
            .unwrap_or(1)
            .max(1);

        let mut layer_indices: Vec<usize> = if req.selected_layer_indices.is_empty() {
            (0..max_layers).collect()
        } else {
            let mut v = req.selected_layer_indices;
            v.sort_unstable();
            v.dedup();
            for &l in &v {
                if l >= max_layers {
                    return Err(TimelineError::InvalidLayerIndex(l));
                }
            }
            v
        };
        if layer_indices.is_empty() {
            layer_indices.push(0);
        }

        let Some(&first_frame_idx) = frame_indices.first() else {
            return Err(TimelineError::InvalidFrameSelection);
        };
        let start_tick = self.frame_start_tick(first_frame_idx);
        let cut_all_layers = layer_indices.len() >= max_layers;

        // Precompute original start ticks before mutating `self.frames` so remaining frames
        // after a cut gap keep their exact temporal placement.
        let orig_ticks: Vec<u32> = (0..self.frames.len())
            .map(|idx| self.frame_start_tick(idx))
            .collect();

        let mut transferred_frames: Vec<TimelineFrame> = Vec::with_capacity(frame_indices.len());

        if cut_all_layers {
            // Transfer full frames in reverse-safe order, then reverse back so ordering is preserved.
            // Ownership of layers/strokes moves directly into `transferred_frames`.
            let mut extracted: Vec<TimelineFrame> = Vec::with_capacity(frame_indices.len());
            for &f_idx in frame_indices.iter().rev() {
                let mut frame = self.frames.remove(f_idx);
                for layer in &mut frame.layers {
                    layer.cel_start_tick = None;
                }
                extracted.push(frame);
            }
            extracted.reverse();
            transferred_frames = extracted;

            // Preserve original tick anchor on the first frame that originally came after the cut range.
            if let Some(&last_cut) = frame_indices.last() {
                let remaining_after_cut_idx = first_frame_idx;
                if let Some(next_frame) = self.frames.get_mut(remaining_after_cut_idx) {
                    if let Some(&orig_t) = orig_ticks.get(last_cut + 1) {
                        for layer in &mut next_frame.layers {
                            if layer.cel_start_tick.is_none() {
                                layer.cel_start_tick = Some(orig_t);
                            }
                        }
                    }
                }
            }

            // Keep one clean empty host frame if the user cut every single frame from the timeline.
            if self.frames.is_empty() {
                self.frames.push(TimelineFrame {
                    id: format!("{}_host", req.symbol_id),
                    hold_frames: 1,
                    layers: vec![TimelineLayer {
                        id: format!("{}_host_l0", req.symbol_id),
                        name: clean_name.to_string(),
                        is_visible: true,
                        opacity: 1.0,
                        cel_start_tick: None,
                        cel_hold_ticks: None,
                        payload_json: serde_json::Value::Null,
                    }],
                });
            }
        } else {
            // Transfer only the selected layers from each selected frame and clear them on parent.
            for &f_idx in &frame_indices {
                if let Some(src_frame) = self.frames.get_mut(f_idx) {
                    let mut captured_layers = Vec::with_capacity(layer_indices.len());
                    for &l_idx in &layer_indices {
                        if let Some(src_layer) = src_frame.layers.get_mut(l_idx) {
                            let mut moved_layer = src_layer.clone();
                            moved_layer.cel_start_tick = None;
                            // Clear original payload & hide blank cel in parent layer
                            src_layer.payload_json = serde_json::Value::Null;
                            src_layer.cel_start_tick = None;
                            src_layer.cel_hold_ticks = Some(0);
                            captured_layers.push(moved_layer);
                        }
                    }
                    transferred_frames.push(TimelineFrame {
                        id: format!("{}_sf_{}", req.symbol_id, f_idx),
                        hold_frames: src_frame.hold_frames.max(1),
                        layers: captured_layers,
                    });
                }
            }

            // Drop parent frames that became completely empty across all layers (unless only 1 frame remains).
            let mut idx_keep = 0usize;
            let orig_len = self.frames.len();
            let mut remaining_count = orig_len;
            self.frames.retain(|f| {
                let all_empty = f.layers.iter().all(|l| l.payload_json.is_null() && l.cel_hold_ticks == Some(0));
                let should_drop = all_empty && remaining_count > 1;
                if should_drop {
                    remaining_count -= 1;
                }
                idx_keep += 1;
                !should_drop
            });
        }

        let frames_dur: u32 = transferred_frames
            .iter()
            .map(|f| f.hold_frames.max(1))
            .sum::<u32>()
            .max(1);
        let end_tick_exclusive = start_tick.saturating_add(frames_dur);

        // Move any existing parent symbol instances inside the cut window into nested_instances.
        let mut nested = Vec::new();
        let mut kept_instances = Vec::with_capacity(self.symbol_instances.len());
        for inst in self.symbol_instances.drain(..) {
            if inst.symbol_id == req.symbol_id {
                return Err(TimelineError::SelfRecursiveSymbol(req.symbol_id));
            }
            let layer_ok = cut_all_layers || layer_indices.contains(&inst.layer_index);
            let tick_ok = inst.start_tick >= start_tick && inst.start_tick < end_tick_exclusive;
            if layer_ok && tick_ok {
                let mut child = inst;
                child.start_tick = child.start_tick.saturating_sub(start_tick);
                nested.push(child);
            } else {
                kept_instances.push(inst);
            }
        }
        self.symbol_instances = kept_instances;

        let nested_dur = nested
            .iter()
            .map(|i| i.start_tick.saturating_add(i.duration_ticks.max(1)))
            .max()
            .unwrap_or(0);
        let total_internal_ticks = frames_dur.max(nested_dur).max(1);

        // Pick a non-overlapping symbol track index starting at preferred_symbol_track.
        let mut track_idx = req.preferred_symbol_track;
        let new_end = start_tick.saturating_add(total_internal_ticks);
        while self.symbol_instances.iter().any(|existing| {
            existing.layer_index == track_idx
                && start_tick < existing.start_tick.saturating_add(existing.duration_ticks.max(1))
                && new_end > existing.start_tick
        }) {
            track_idx += 1;
        }

        let symbol = Symbol {
            id: req.symbol_id.clone(),
            name: clean_name.to_string(),
            behavior: req.behavior,
            pivot_x: req.pivot_x,
            pivot_y: req.pivot_y,
            internal_frames: transferred_frames,
            total_internal_ticks,
            nested_instances: nested,
        };

        let instance = SymbolInstance {
            id: req.instance_id,
            symbol_id: req.symbol_id,
            name: clean_name.to_string(),
            behavior: req.behavior,
            start_tick,
            duration_ticks: total_internal_ticks,
            layer_index: track_idx,
            pivot_x: req.pivot_x,
            pivot_y: req.pivot_y,
        };

        self.symbols.push(symbol.clone());
        self.symbol_instances.push(instance.clone());

        Ok((symbol, instance))
    }
}

pub fn create_symbol_from_json(timeline_json: &str, request_json: &str) -> Result<String, TimelineError> {
    let mut timeline: Timeline = serde_json::from_str(timeline_json)
        .map_err(|e| TimelineError::SerializationFailed(e.to_string()))?;
    let req: CreateSymbolRequest = serde_json::from_str(request_json)
        .map_err(|e| TimelineError::SerializationFailed(e.to_string()))?;

    let (created_symbol, created_instance) = timeline.create_symbol(req)?;
    let resp = CreateSymbolResponse {
        timeline,
        created_symbol,
        created_instance,
    };
    serde_json::to_string(&resp).map_err(|e| TimelineError::SerializationFailed(e.to_string()))
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SymbolRenderCullInput {
    pub instance_id: String,
    pub symbol_id: String,
    pub internal_tick: u32,
    pub min_x: f32,
    pub min_y: f32,
    pub max_x: f32,
    pub max_y: f32,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SymbolRenderCullOutput {
    pub visible_instance_ids: Vec<String>,
    pub culled_count: usize,
    pub shared_master_keys: Vec<String>,
}

/// Flyweight + Viewport Frustum Culling pass for Symbols:
/// - Skips off-screen symbol instances outside `[vp_left..vp_right, vp_top..vp_bottom]`
/// - Deduplicates `(symbol_id, internal_tick)` master keys so repeated instances share 1 raster cache.
pub fn plan_symbol_flyweight_and_cull(
    items: &[SymbolRenderCullInput],
    vp_left: f32,
    vp_top: f32,
    vp_right: f32,
    vp_bottom: f32,
) -> SymbolRenderCullOutput {
    let mut visible_ids = Vec::with_capacity(items.len());
    let mut master_keys = Vec::with_capacity(items.len());
    let mut culled_count = 0usize;

    for item in items {
        let intersects = item.max_x >= vp_left
            && item.min_x <= vp_right
            && item.max_y >= vp_top
            && item.min_y <= vp_bottom;
        if intersects {
            visible_ids.push(item.instance_id.clone());
            let key = format!("{}#{}", item.symbol_id, item.internal_tick);
            if !master_keys.contains(&key) {
                master_keys.push(key);
            }
        } else {
            culled_count += 1;
        }
    }

    SymbolRenderCullOutput {
        visible_instance_ids: visible_ids,
        culled_count,
        shared_master_keys: master_keys,
    }
}


#[cfg(test)]
mod tests {
    use super::*;

    fn sample_frame(id: &str, stroke_marker: &str) -> TimelineFrame {
        TimelineFrame {
            id: id.to_string(),
            hold_frames: 1,
            layers: vec![TimelineLayer {
                id: format!("{}_l0", id),
                name: "Camada 1".to_string(),
                is_visible: true,
                opacity: 1.0,
                cel_start_tick: None,
                cel_hold_ticks: None,
                payload_json: serde_json::json!({ "stroke": stroke_marker }),
            }],
        }
    }

    #[test]
    fn create_symbol_transfers_frames_without_leaving_duplicates() {
        let mut tl = Timeline {
            fps: 12,
            frames: vec![
                sample_frame("f0", "s0"),
                sample_frame("f1", "s1"),
                sample_frame("f2", "s2"),
            ],
            symbols: Vec::new(),
            symbol_instances: Vec::new(),
        };

        let req = CreateSymbolRequest {
            symbol_id: "sym_1".to_string(),
            instance_id: "inst_1".to_string(),
            name: "WalkCycle".to_string(),
            behavior: SymbolBehavior::MovieClip,
            selected_frame_indices: vec![0, 1, 2],
            selected_layer_indices: vec![],
            preferred_symbol_track: 0,
            pivot_x: 100.0,
            pivot_y: 100.0,
        };

        let (sym, inst) = match tl.create_symbol(req) {
            Ok(v) => v,
            Err(e) => {
                assert!(false, "create_symbol failed: {e}");
                return;
            }
        };
        assert_eq!(sym.internal_frames.len(), 3);
        assert_eq!(inst.start_tick, 0);
        assert_eq!(inst.duration_ticks, 3);
        assert_eq!(tl.frames.len(), 1);
        assert!(tl.frames[0].layers[0].payload_json.is_null());
    }

    #[test]
    fn create_symbol_subset_cuts_only_selected_and_preserves_trailing_tick() {
        let mut tl = Timeline {
            fps: 12,
            frames: vec![
                sample_frame("f0", "s0"),
                sample_frame("f1", "s1"),
                sample_frame("f2", "s2"),
                sample_frame("f3", "s3"),
            ],
            symbols: Vec::new(),
            symbol_instances: Vec::new(),
        };

        let req = CreateSymbolRequest {
            symbol_id: "sym_2".to_string(),
            instance_id: "inst_2".to_string(),
            name: "Blink".to_string(),
            behavior: SymbolBehavior::Graphic,
            selected_frame_indices: vec![1, 2],
            selected_layer_indices: vec![],
            preferred_symbol_track: 0,
            pivot_x: 50.0,
            pivot_y: 50.0,
        };

        let (sym, inst) = match tl.create_symbol(req) {
            Ok(v) => v,
            Err(e) => {
                assert!(false, "subset create_symbol failed: {e}");
                return;
            }
        };
        assert_eq!(sym.internal_frames.len(), 2);
        assert_eq!(inst.start_tick, 1);
        assert_eq!(inst.duration_ticks, 2);
        assert_eq!(tl.frames.len(), 2);
        assert_eq!(tl.frames[0].id, "f0");
        assert_eq!(tl.frames[1].id, "f3");
        assert_eq!(tl.frames[1].layers[0].cel_start_tick, Some(3));
    }
}
