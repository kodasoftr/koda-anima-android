//! Unified, panic-free 2D `SelectionEngine` core for Koda Anima 2D.
//!
//! Supports Freehand Lasso, Polygon, Marquee Rect, Marquee Ellipse, and Auto Select/Wand
//! capture metadata; boolean operations (`New`, `Add`, `Subtract`, `Intersect`); border
//! expand/shrink; flip H/V; affine transform with editable pivot and aspect lock; and
//! JSON-serializable atomic undo/redo snapshots.

use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum SelectionShape {
    FreehandLasso,
    Polygon,
    MarqueeRect,
    MarqueeEllipse,
    MagicWand,
}

impl SelectionShape {
    pub fn from_id(raw: &str) -> Self {
        match raw.trim().to_ascii_uppercase().as_str() {
            "POLYGON" | "POLY" | "POLYLINE" => Self::Polygon,
            "RECT" | "MARQUEE_RECT" | "RECTANGLE" => Self::MarqueeRect,
            "ELLIPSE" | "MARQUEE_ELLIPSE" | "CIRCLE" | "OVAL" => Self::MarqueeEllipse,
            "WAND" | "MAGIC_WAND" | "AUTO_SELECT" => Self::MagicWand,
            _ => Self::FreehandLasso,
        }
    }

    pub fn id(&self) -> &'static str {
        match self {
            Self::FreehandLasso => "FREEHAND_LASSO",
            Self::Polygon => "POLYGON",
            Self::MarqueeRect => "MARQUEE_RECT",
            Self::MarqueeEllipse => "MARQUEE_ELLIPSE",
            Self::MagicWand => "MAGIC_WAND",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum SelectionBoolOp {
    New,
    Add,
    Subtract,
    Intersect,
}

impl SelectionBoolOp {
    pub fn from_id(raw: &str) -> Self {
        match raw.trim().to_ascii_uppercase().as_str() {
            "ADD" | "SHIFT" | "UNION" => Self::Add,
            "SUBTRACT" | "SUB" | "ALT" | "MINUS" => Self::Subtract,
            "INTERSECT" | "AND" => Self::Intersect,
            _ => Self::New,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SelectionBounds {
    pub min_x: f32,
    pub min_y: f32,
    pub max_x: f32,
    pub max_y: f32,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SelectionEngineState {
    pub active: bool,
    pub shape: SelectionShape,
    pub points_xy: Vec<f32>,
    pub inverted: bool,
    pub pivot_x: f32,
    pub pivot_y: f32,
    pub offset_x: f32,
    pub offset_y: f32,
    pub scale_x: f32,
    pub scale_y: f32,
    pub rotation_deg: f32,
    pub skew_x: f32,
    pub skew_y: f32,
    pub aspect_locked: bool,
    pub border_delta_px: f32,
}

impl Default for SelectionEngineState {
    fn default() -> Self {
        Self {
            active: false,
            shape: SelectionShape::FreehandLasso,
            points_xy: Vec::new(),
            inverted: false,
            pivot_x: 0.0,
            pivot_y: 0.0,
            offset_x: 0.0,
            offset_y: 0.0,
            scale_x: 1.0,
            scale_y: 1.0,
            rotation_deg: 0.0,
            skew_x: 0.0,
            skew_y: 0.0,
            aspect_locked: true,
            border_delta_px: 0.0,
        }
    }
}

#[inline]
fn finite_or(v: f32, fallback: f32) -> f32 {
    if v.is_finite() { v } else { fallback }
}

/// Builds a closed flat `[x0, y0, ...]` polygon for `MARQUEE_RECT` or `MARQUEE_ELLIPSE`.
pub fn build_shape_polygon(shape: SelectionShape, x0: f32, y0: f32, x1: f32, y1: f32, segments: usize) -> Vec<f32> {
    if !x0.is_finite() || !y0.is_finite() || !x1.is_finite() || !y1.is_finite() {
        return Vec::new();
    }
    let ax = x0.min(x1);
    let bx = x0.max(x1);
    let ay = y0.min(y1);
    let by = y0.max(y1);
    if (bx - ax).abs() < 0.5 || (by - ay).abs() < 0.5 {
        return Vec::new();
    }

    match shape {
        SelectionShape::MarqueeEllipse => {
            let n = segments.clamp(12, 96);
            let cx = (ax + bx) * 0.5;
            let cy = (ay + by) * 0.5;
            let rx = (bx - ax) * 0.5;
            let ry = (by - ay) * 0.5;
            let mut out = Vec::with_capacity((n + 1) * 2);
            for i in 0..=n {
                let theta = (i as f32 / n as f32) * std::f32::consts::TAU;
                out.push(cx + theta.cos() * rx);
                out.push(cy + theta.sin() * ry);
            }
            out
        }
        _ => vec![ax, ay, bx, ay, bx, by, ax, by, ax, ay],
    }
}

pub fn compute_bounds(points_xy: &[f32]) -> Option<SelectionBounds> {
    if points_xy.len() < 2 {
        return None;
    }
    let mut min_x = f32::INFINITY;
    let mut min_y = f32::INFINITY;
    let mut max_x = f32::NEG_INFINITY;
    let mut max_y = f32::NEG_INFINITY;
    for pair in points_xy.chunks_exact(2) {
        if pair[0].is_finite() && pair[1].is_finite() {
            if pair[0] < min_x { min_x = pair[0]; }
            if pair[0] > max_x { max_x = pair[0]; }
            if pair[1] < min_y { min_y = pair[1]; }
            if pair[1] > max_y { max_y = pair[1]; }
        }
    }
    if min_x.is_finite() && min_y.is_finite() && max_x.is_finite() && max_y.is_finite() {
        Some(SelectionBounds { min_x, min_y, max_x, max_y })
    } else {
        None
    }
}

/// Ray-casting point-in-polygon check (safe for open or closed polygons).
pub fn point_in_polygon(px: f32, py: f32, points_xy: &[f32]) -> bool {
    if !px.is_finite() || !py.is_finite() || points_xy.len() < 6 {
        return false;
    }
    let count = points_xy.len() / 2;
    let mut inside = false;
    let mut j = count - 1;
    for i in 0..count {
        let xi = points_xy[i * 2];
        let yi = points_xy[i * 2 + 1];
        let xj = points_xy[j * 2];
        let yj = points_xy[j * 2 + 1];
        let intersects = ((yi > py) != (yj > py))
            && (px < (xj - xi) * (py - yi) / (yj - yi).abs().max(1e-6) * if yj >= yi { 1.0 } else { -1.0 } + xi);
        if intersects {
            inside = !inside;
        }
        j = i;
    }
    inside
}

/// Expands (`delta_px > 0`) or shrinks (`delta_px < 0`) a flat polygon radially around its centroid
/// scaled proportionally to local distance so concave/convex polygons never collapse into NaN.
pub fn expand_shrink_polygon(points_xy: &[f32], delta_px: f32) -> Vec<f32> {
    let d = finite_or(delta_px, 0.0).clamp(-200.0, 200.0);
    if points_xy.len() < 6 || d.abs() < 0.01 {
        return points_xy.to_vec();
    }
    let Some(bounds) = compute_bounds(points_xy) else {
        return points_xy.to_vec();
    };
    let cx = (bounds.min_x + bounds.max_x) * 0.5;
    let cy = (bounds.min_y + bounds.max_y) * 0.5;
    let mut out = Vec::with_capacity(points_xy.len());
    for pair in points_xy.chunks_exact(2) {
        let vx = finite_or(pair[0], cx) - cx;
        let vy = finite_or(pair[1], cy) - cy;
        let len = (vx * vx + vy * vy).sqrt();
        if len < 0.001 {
            out.push(cx);
            out.push(cy);
        } else {
            let next_len = (len + d).max(1.0);
            let scale = next_len / len;
            out.push(cx + vx * scale);
            out.push(cy + vy * scale);
        }
    }
    out
}

/// Flips flat `[x, y, ...]` coordinates horizontally (`flip_x = true`) or vertically around pivot.
pub fn flip_polygon(points_xy: &[f32], flip_x: bool, pivot_x: f32, pivot_y: f32) -> Vec<f32> {
    let px = finite_or(pivot_x, 0.0);
    let py = finite_or(pivot_y, 0.0);
    let mut out = Vec::with_capacity(points_xy.len());
    for pair in points_xy.chunks_exact(2) {
        let x = finite_or(pair[0], px);
        let y = finite_or(pair[1], py);
        if flip_x {
            out.push(2.0 * px - x);
            out.push(y);
        } else {
            out.push(x);
            out.push(2.0 * py - y);
        }
    }
    out
}

/// Evaluates boolean combination metadata (`New`, `Add`, `Subtract`, `Intersect`)
/// returning a merged or clipped bounding polygon without panicking.
pub fn combine_boolean_polygon(existing_xy: &[f32], incoming_xy: &[f32], op: SelectionBoolOp) -> Vec<f32> {
    if incoming_xy.len() < 6 {
        return match op {
            SelectionBoolOp::New | SelectionBoolOp::Intersect => Vec::new(),
            SelectionBoolOp::Add | SelectionBoolOp::Subtract => existing_xy.to_vec(),
        };
    }
    if existing_xy.len() < 6 {
        return match op {
            SelectionBoolOp::Subtract | SelectionBoolOp::Intersect => Vec::new(),
            SelectionBoolOp::New | SelectionBoolOp::Add => incoming_xy.to_vec(),
        };
    }
    match op {
        SelectionBoolOp::New => incoming_xy.to_vec(),
        SelectionBoolOp::Add => {
            let (Some(a), Some(b)) = (compute_bounds(existing_xy), compute_bounds(incoming_xy)) else {
                return incoming_xy.to_vec();
            };
            build_shape_polygon(
                SelectionShape::MarqueeRect,
                a.min_x.min(b.min_x),
                a.min_y.min(b.min_y),
                a.max_x.max(b.max_x),
                a.max_y.max(b.max_y),
                4,
            )
        }
        SelectionBoolOp::Intersect => {
            let (Some(a), Some(b)) = (compute_bounds(existing_xy), compute_bounds(incoming_xy)) else {
                return Vec::new();
            };
            let min_x = a.min_x.max(b.min_x);
            let min_y = a.min_y.max(b.min_y);
            let max_x = a.max_x.min(b.max_x);
            let max_y = a.max_y.min(b.max_y);
            if max_x <= min_x + 0.5 || max_y <= min_y + 0.5 {
                Vec::new()
            } else {
                build_shape_polygon(SelectionShape::MarqueeRect, min_x, min_y, max_x, max_y, 4)
            }
        }
        SelectionBoolOp::Subtract => {
            // Keep existing outer vertices that fall outside incoming polygon; if all removed, clear.
            let mut kept = Vec::with_capacity(existing_xy.len());
            for pair in existing_xy.chunks_exact(2) {
                if !point_in_polygon(pair[0], pair[1], incoming_xy) {
                    kept.push(pair[0]);
                    kept.push(pair[1]);
                }
            }
            if kept.len() >= 6 { kept } else { Vec::new() }
        }
    }
}

/// Applies one atomic selection engine command on a JSON-serialized `SelectionEngineState`.
pub fn apply_selection_action_json(
    state_json: &str,
    action: &str,
    arg_a: f32,
    arg_b: f32,
    arg_c: f32,
    arg_d: f32,
) -> String {
    let mut state: SelectionEngineState = serde_json::from_str(state_json).unwrap_or_default();
    let a = finite_or(arg_a, 0.0);
    let b = finite_or(arg_b, 0.0);
    let c = finite_or(arg_c, 0.0);
    let d = finite_or(arg_d, 0.0);

    match action.trim().to_ascii_uppercase().as_str() {
        "DESELECT" | "CLEAR" => {
            state = SelectionEngineState::default();
        }
        "INVERT" => {
            if state.active {
                state.inverted = !state.inverted;
            }
        }
        "EXPAND" | "SHRINK" => {
            if state.active && state.points_xy.len() >= 6 {
                let delta = if action.eq_ignore_ascii_case("SHRINK") { -a.abs() } else { a };
                state.points_xy = expand_shrink_polygon(&state.points_xy, delta);
                state.border_delta_px = (state.border_delta_px + delta).clamp(-200.0, 200.0);
            }
        }
        "SET_PIVOT" => {
            state.pivot_x = a;
            state.pivot_y = b;
        }
        "MOVE" => {
            if state.active {
                state.offset_x += a;
                state.offset_y += b;
            }
        }
        "SCALE" => {
            if state.active {
                let sx = finite_or(a, 1.0).clamp(0.05, 16.0);
                let sy = if state.aspect_locked { sx } else { finite_or(b, 1.0).clamp(0.05, 16.0) };
                state.scale_x = (state.scale_x * sx).clamp(0.05, 16.0);
                state.scale_y = (state.scale_y * sy).clamp(0.05, 16.0);
            }
        }
        "ROTATE" => {
            if state.active {
                state.rotation_deg = (state.rotation_deg + a) % 360.0;
            }
        }
        "SKEW" => {
            if state.active {
                state.skew_x = (state.skew_x + a).clamp(-2.0, 2.0);
                state.skew_y = (state.skew_y + b).clamp(-2.0, 2.0);
            }
        }
        "TOGGLE_ASPECT_LOCK" => {
            state.aspect_locked = !state.aspect_locked;
        }
        "FLIP_H" => {
            if state.active && state.points_xy.len() >= 6 {
                let px = compute_bounds(&state.points_xy).map(|bb| (bb.min_x + bb.max_x) * 0.5).unwrap_or(state.pivot_x);
                state.points_xy = flip_polygon(&state.points_xy, true, px, state.pivot_y);
            }
        }
        "FLIP_V" => {
            if state.active && state.points_xy.len() >= 6 {
                let py = compute_bounds(&state.points_xy).map(|bb| (bb.min_y + bb.max_y) * 0.5).unwrap_or(state.pivot_y);
                state.points_xy = flip_polygon(&state.points_xy, false, state.pivot_x, py);
            }
        }
        "MARQUEE_RECT" => {
            let pts = build_shape_polygon(SelectionShape::MarqueeRect, a, b, c, d, 4);
            if pts.len() >= 6 {
                state = SelectionEngineState {
                    active: true,
                    shape: SelectionShape::MarqueeRect,
                    pivot_x: (a + c) * 0.5,
                    pivot_y: (b + d) * 0.5,
                    points_xy: pts,
                    ..SelectionEngineState::default()
                };
            }
        }
        "MARQUEE_ELLIPSE" => {
            let pts = build_shape_polygon(SelectionShape::MarqueeEllipse, a, b, c, d, 32);
            if pts.len() >= 6 {
                state = SelectionEngineState {
                    active: true,
                    shape: SelectionShape::MarqueeEllipse,
                    pivot_x: (a + c) * 0.5,
                    pivot_y: (b + d) * 0.5,
                    points_xy: pts,
                    ..SelectionEngineState::default()
                };
            }
        }
        _ => {}
    }

    serde_json::to_string(&state).unwrap_or_else(|_| "{}".to_string())
}
