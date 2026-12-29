//! Stylus / Graphics Tablet Pressure & Variable-Width Stroke Engine.
//!
//! Captures hardware pen pressure reported via `egui::Event::Touch { force: Some(f), .. }`
//! (populated by Windows Ink `WM_POINTER`, Wintab32 adapters, Linux `XInput2`, and Wayland
//! `zwp_tablet_v2`), applies user quantization (`2048`/`4096`/`8192`/`16384`) and pressure curve
//! (`Linear` / `Soft` / `Hard`), and smoothly falls back to velocity-based dynamic taper when
//! drawing with a regular mouse.

use egui::{Color32, Painter, Pos2, Rect, Stroke, Vec2};

use crate::models::{DrawingStroke, PressureCurve, StrokePoint, ToolType};
use crate::theme::argb_to_color32;

#[derive(Debug, Clone)]
pub struct StylusTracker {
    pub active_pressure: f32,
    pub last_pos: Option<Pos2>,
    pub last_time_sec: f64,
    pub is_hardware_stylus: bool,
    pub last_source_label: &'static str,
    pub smoothed_velocity: f32,
}

impl Default for StylusTracker {
    fn default() -> Self {
        Self {
            active_pressure: 0.72,
            last_pos: None,
            last_time_sec: 0.0,
            is_hardware_stylus: false,
            last_source_label: "MOUSE",
            smoothed_velocity: 0.0,
        }
    }
}

impl StylusTracker {
    /// Call once per frame while interacting with a drawing canvas.
    /// Reads hardware pen `force` when present; otherwise computes natural velocity-assisted pressure.
    pub fn sample_pressure(
        &mut self,
        ctx: &egui::Context,
        pos: Pos2,
        curve: PressureCurve,
        levels: u32,
        is_start: bool,
    ) -> f32 {
        let now = ctx.input(|i| i.time);
        let mut hw_force: Option<f32> = None;

        ctx.input(|i| {
            for ev in &i.events {
                if let egui::Event::Touch { force, .. } = ev {
                    if let Some(f) = force {
                        if f.is_finite() && *f > 0.001 {
                            hw_force = Some(f.clamp(0.02, 1.0));
                        }
                    }
                }
            }
        });

        let raw_p = if let Some(f) = hw_force {
            self.is_hardware_stylus = true;
            self.last_source_label = "STYLUS";
            f
        } else {
            self.is_hardware_stylus = false;
            self.last_source_label = "MOUSE";
            if is_start {
                self.smoothed_velocity = 0.0;
                0.48
            } else if let Some(prev) = self.last_pos {
                let dt = (now - self.last_time_sec).max(0.004) as f32;
                let dist = prev.distance(pos);
                let vel = (dist / dt).clamp(0.0, 2600.0);
                self.smoothed_velocity = self.smoothed_velocity * 0.68 + vel * 0.32;
                // Natural G-Pen dynamic: slower = slightly thicker, faster flick = tapered thin line
                let dyn_p = 1.0 - (self.smoothed_velocity / 1900.0) * 0.62;
                dyn_p.clamp(0.24, 1.0)
            } else {
                0.78
            }
        };

        self.last_pos = Some(pos);
        self.last_time_sec = now;

        let lvl = levels.clamp(256, 16384) as f32;
        let quantized = ((raw_p * lvl).round() / lvl).clamp(0.05, 1.0);
        let curved = apply_pressure_curve(quantized, curve);
        self.active_pressure = self.active_pressure * 0.35 + curved * 0.65;
        self.active_pressure.clamp(0.05, 1.0)
    }

    pub fn on_pen_up(&mut self) {
        self.last_pos = None;
        self.smoothed_velocity = 0.0;
    }
}

pub fn apply_pressure_curve(p: f32, curve: PressureCurve) -> f32 {
    let x = p.clamp(0.02, 1.0);
    match curve {
        PressureCurve::Linear => x,
        PressureCurve::Soft => x.powf(0.65),
        PressureCurve::Hard => x.powf(1.55),
    }
}

/// Renders a stroke with authentic variable width driven by each point's stylus/velocity pressure.
pub fn draw_variable_width_stroke(
    painter: &Painter,
    ds: &DrawingStroke,
    paper_rect: Rect,
    sx: f32,
    sy: f32,
    tint: Option<Color32>,
) {
    if ds.points.is_empty() {
        return;
    }
    let col = tint.unwrap_or_else(|| {
        let base = argb_to_color32(ds.color_argb);
        Color32::from_rgba_unmultiplied(
            base.r(),
            base.g(),
            base.b(),
            ((base.a() as f32) * ds.opacity.clamp(0.05, 1.0)) as u8,
        )
    });
    let base_w = (ds.brush_size * sx).max(1.0);
    let to_pos = |p: &StrokePoint| {
        Pos2::new(paper_rect.left() + p.x * sx, paper_rect.top() + p.y * sy)
    };

    match ds.tool {
        ToolType::Line if ds.points.len() >= 2 => {
            painter.line_segment(
                [to_pos(&ds.points[0]), to_pos(&ds.points[ds.points.len() - 1])],
                Stroke::new(base_w, col),
            );
        }
        ToolType::Rectangle if ds.points.len() >= 2 => {
            let r = Rect::from_two_pos(
                to_pos(&ds.points[0]),
                to_pos(&ds.points[ds.points.len() - 1]),
            );
            painter.rect_stroke(r, egui::Rounding::ZERO, Stroke::new(base_w, col));
        }
        ToolType::Circle if ds.points.len() >= 2 => {
            let a = to_pos(&ds.points[0]);
            let b = to_pos(&ds.points[ds.points.len() - 1]);
            painter.circle_stroke(a, a.distance(b), Stroke::new(base_w, col));
        }
        ToolType::Lasso => {
            if ds.points.len() >= 2 {
                let pts: Vec<Pos2> = ds.points.iter().map(to_pos).collect();
                painter.add(egui::Shape::line(pts, Stroke::new(1.8, col)));
            }
        }
        _ => {
            if ds.points.len() == 1 {
                let r = (base_w * ds.points[0].pressure.clamp(0.18, 1.25) * 0.5).max(0.8);
                painter.circle_filled(to_pos(&ds.points[0]), r, col);
            } else {
                let n = ds.points.len();
                for i in 0..(n - 1) {
                    let a = &ds.points[i];
                    let b = &ds.points[i + 1];
                    let pa = to_pos(a);
                    let pb = to_pos(b);
                    let avg_p = ((a.pressure + b.pressure) * 0.5).clamp(0.12, 1.35);
                    let seg_w = (base_w * avg_p).max(0.9);
                    painter.line_segment([pa, pb], Stroke::new(seg_w, col));
                    if seg_w >= 2.2 {
                        painter.circle_filled(pb, seg_w * 0.48, col);
                    }
                }
            }
        }
    }
}

/// Draws a live pressure-curve preview graph for Settings & Brush Studio.
pub fn draw_pressure_curve_preview(
    ui: &mut egui::Ui,
    curve: PressureCurve,
    active_p: f32,
    accent: Color32,
    bg: Color32,
    border: Color32,
) {
    let (rect, _) = ui.allocate_exact_size(Vec2::new(ui.available_width().max(120.0), 68.0), egui::Sense::hover());
    let p = ui.painter();
    p.rect_filled(rect, egui::Rounding::same(6.0), bg);
    p.rect_stroke(rect, egui::Rounding::same(6.0), Stroke::new(1.0, border));

    // Grid diagonal
    p.line_segment(
        [rect.left_bottom() + Vec2::new(6.0, -6.0), rect.right_top() + Vec2::new(-6.0, 6.0)],
        Stroke::new(1.0, border.linear_multiply(0.5)),
    );

    let mut pts = Vec::with_capacity(24);
    for i in 0..=23 {
        let t = i as f32 / 23.0;
        let y = apply_pressure_curve(t, curve);
        let px = rect.left() + 6.0 + t * (rect.width() - 12.0);
        let py = rect.bottom() - 6.0 - y * (rect.height() - 12.0);
        pts.push(Pos2::new(px, py));
    }
    p.add(egui::Shape::line(pts, Stroke::new(2.0, accent)));

    let dot_x = rect.left() + 6.0 + active_p.clamp(0.0, 1.0) * (rect.width() - 12.0);
    let dot_y = rect.bottom() - 6.0 - apply_pressure_curve(active_p, curve) * (rect.height() - 12.0);
    p.circle_filled(Pos2::new(dot_x, dot_y), 4.0, Color32::WHITE);
}
