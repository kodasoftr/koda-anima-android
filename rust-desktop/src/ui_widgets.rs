//! Shared Kodanima Android-parity UI widgets for Rust Desktop:
//! - Embedded `resvg` RGBA8 SVG icon buttons (`EmbeddedUiAtlas`)
//! - Authentic circular HSV Color Wheel (Hue ring + interactive Saturation/Value square + FG/BG swatches)
//! - Clean slim non-clipping sliders (`slim_slider_f32` / `slim_slider_i32`)
//! - Bandeja Flutuante ("Palheta de Cor") with Eyedropper, Color Theory Dice & X×Y Grid config
//! - Floating Quick Dock / Extra Tools Tray ("Bandeja Flutuante")
//! - Brush Studio Configurator Drawer with live Rust stroke waveform
//! - Non-destructive Filters Modal (HSL, Brightness/Contrast, Sepia, Invert, 1-bit Ink)
//! - Live Rust Modules Orchestrator Panel wired to `kodanima_core::module_orchestrator`

use desktop_ui::{EmbeddedIcon, EmbeddedUiAtlas};
use egui::{
    Align, Align2, Button, Color32, Frame, Layout, Margin, Mesh, Pos2, Rect, RichText, Rounding,
    Sense, Shape, Stroke, Vec2,
};
use kodanima_core::module_orchestrator::{
    self, PowerProfileMode, RustModuleId, ThermalState,
};
use kodanima_core::workspace_studio::{argb_to_hsv, compute_stroke_waveform, hsv_to_argb};

use crate::models::{BrushPreset, PressureCurve, ToolType};
use crate::stylus::draw_pressure_curve_preview;
use crate::theme::{argb_to_color32, color32_to_argb, WorkspaceColors};

/// Maps every drawing tool directly to its embedded `resvg` RGBA8 SVG asset.
pub fn tool_to_embedded_icon(tool: ToolType) -> EmbeddedIcon {
    match tool {
        ToolType::Pen => EmbeddedIcon::ToolPen,
        ToolType::Pencil => EmbeddedIcon::ToolPencil,
        ToolType::BezierPen => EmbeddedIcon::ToolBezier,
        ToolType::Brush => EmbeddedIcon::ToolBrush,
        ToolType::Eraser => EmbeddedIcon::ToolEraser,
        ToolType::Bucket => EmbeddedIcon::ToolBucket,
        ToolType::MagicWand => EmbeddedIcon::ToolWand,
        ToolType::Lasso => EmbeddedIcon::ToolLasso,
        ToolType::Line => EmbeddedIcon::ToolLine,
        ToolType::Rectangle => EmbeddedIcon::ToolRect,
        ToolType::Circle => EmbeddedIcon::ToolCircle,
        ToolType::Eyedropper => EmbeddedIcon::ToolEyedropper,
        ToolType::Text => EmbeddedIcon::ToolText,
        ToolType::RigBones => EmbeddedIcon::ToolRigBones,
        ToolType::SelectionArrow => EmbeddedIcon::ToolSelect,
    }
}

/// Renders a polished icon button backed by the embedded `resvg` RGBA8 atlas with hover highlight.
pub fn icon_button(
    ui: &mut egui::Ui,
    atlas: &EmbeddedUiAtlas,
    icon: EmbeddedIcon,
    size: Vec2,
    selected: bool,
    tooltip: &str,
    colors: &WorkspaceColors,
) -> egui::Response {
    let (rect, resp) = ui.allocate_exact_size(size, Sense::click());
    let bg = if selected {
        colors.accent
    } else if resp.is_pointer_button_down_on() {
        colors.accent.linear_multiply(0.55)
    } else if resp.hovered() {
        colors.accent.linear_multiply(0.24)
    } else {
        Color32::TRANSPARENT
    };
    if bg != Color32::TRANSPARENT {
        ui.painter().rect_filled(rect, Rounding::same(6.0), bg);
    }
    if selected {
        ui.painter()
            .rect_stroke(rect, Rounding::same(6.0), Stroke::new(1.0, colors.accent));
    } else if resp.hovered() {
        ui.painter()
            .rect_stroke(rect, Rounding::same(6.0), Stroke::new(1.0, colors.border));
    }
    let tint = if selected { colors.accent_fg } else { colors.text };
    let pad = (size.x.min(size.y) * 0.20).clamp(3.0, 7.0);
    atlas.draw_tinted_icon(ui, rect.shrink(pad), icon, tint);
    resp.on_hover_text(tooltip)
}

/// Non-clipping slim labeled slider: label on top-left, exact value badge on top-right,
/// full-width track below. Eliminates the truncated `Tam`/`Opa`/`Stab`/`Cor`/`Zoom` bug!
pub fn slim_slider_f32(
    ui: &mut egui::Ui,
    label: &str,
    value: &mut f32,
    range: std::ops::RangeInclusive<f32>,
    value_fmt: &str,
    colors: &WorkspaceColors,
) -> bool {
    let w = ui.available_width().max(80.0);
    let mut changed = false;
    ui.vertical(|ui| {
        ui.set_width(w);
        ui.horizontal(|ui| {
            ui.label(RichText::new(label).size(10.5).color(colors.text_dim));
            ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                ui.label(RichText::new(value_fmt).size(10.5).strong().color(colors.text));
            });
        });
        let prev = ui.spacing().slider_width;
        ui.spacing_mut().slider_width = (w - 4.0).max(60.0);
        let r = ui.add(egui::Slider::new(value, range).show_value(false));
        ui.spacing_mut().slider_width = prev;
        changed = r.changed();
    });
    ui.add_space(2.0);
    changed
}

pub fn slim_slider_i32(
    ui: &mut egui::Ui,
    label: &str,
    value: &mut i32,
    range: std::ops::RangeInclusive<i32>,
    colors: &WorkspaceColors,
) -> bool {
    let mut f = *value as f32;
    let txt = format!("{}", *value);
    let ch = slim_slider_f32(
        ui,
        label,
        &mut f,
        (*range.start() as f32)..=(*range.end() as f32),
        &txt,
        colors,
    );
    if ch {
        *value = f.round() as i32;
    }
    ch
}

/// Authentic circular HSV Color Wheel (Clip Studio / Kodanima style):
/// outer Hue Ring + inner interactive Saturation/Value square + FG/BG swatches & Swap.
pub fn draw_hsv_color_wheel(
    ui: &mut egui::Ui,
    hue: &mut f32,
    sat: &mut f32,
    val: &mut f32,
    bg_argb: &mut u32,
    diameter: f32,
    colors: &WorkspaceColors,
) -> bool {
    let mut changed = false;
    let d = diameter.clamp(112.0, 220.0);
    let (rect, resp) = ui.allocate_exact_size(Vec2::new(d, d), Sense::click_and_drag());
    let center = rect.center();
    let outer_r = d * 0.48;
    let ring_w = (d * 0.115).clamp(11.0, 20.0);
    let inner_r = outer_r - ring_w;

    // Inner SV square inscribed inside the Hue ring
    let half_sq = (inner_r * 0.67).max(20.0);
    let sq = Rect::from_center_size(center, Vec2::splat(half_sq * 2.0));

    // Handle drag on either the Hue ring or the SV square (lock mode per drag)
    let id_mode = ui.id().with("hsv_wheel_mode");
    let mut mode: u8 = ui.data(|data| data.get_temp(id_mode).unwrap_or(0));
    if resp.drag_started() || resp.clicked() {
        if let Some(p) = resp.interact_pointer_pos() {
            if sq.contains(p) {
                mode = 2; // SV square
            } else if p.distance(center) >= inner_r - 4.0 && p.distance(center) <= outer_r + 6.0 {
                mode = 1; // Hue ring
            } else {
                mode = 0;
            }
            ui.data_mut(|data| data.insert_temp(id_mode, mode));
        }
    }
    if resp.drag_stopped() {
        ui.data_mut(|data| data.insert_temp(id_mode, 0u8));
    }

    if (resp.dragged() || resp.clicked()) && mode > 0 {
        if let Some(p) = resp.interact_pointer_pos() {
            if mode == 1 {
                let dx = p.x - center.x;
                let dy = p.y - center.y;
                *hue = dy.atan2(dx).to_degrees().rem_euclid(360.0);
                changed = true;
            } else if mode == 2 {
                *sat = ((p.x - sq.left()) / sq.width()).clamp(0.0, 1.0);
                *val = (1.0 - (p.y - sq.top()) / sq.height()).clamp(0.0, 1.0);
                changed = true;
            }
        }
    }

    let painter = ui.painter();

    // 1. Hue Ring via smooth triangle strip mesh
    let segs = 72usize;
    let mut ring_mesh = Mesh::default();
    for i in 0..=segs {
        let deg = (i as f32 / segs as f32) * 360.0;
        let rad = deg.to_radians();
        let c = argb_to_color32(hsv_to_argb(deg, 1.0, 1.0, 255));
        let cos = rad.cos();
        let sin = rad.sin();
        ring_mesh.colored_vertex(Pos2::new(center.x + cos * outer_r, center.y + sin * outer_r), c);
        ring_mesh.colored_vertex(Pos2::new(center.x + cos * inner_r, center.y + sin * inner_r), c);
    }
    for i in 0..segs {
        let base = (i * 2) as u32;
        ring_mesh.add_triangle(base, base + 1, base + 2);
        ring_mesh.add_triangle(base + 1, base + 3, base + 2);
    }
    painter.add(Shape::mesh(ring_mesh));
    painter.circle_stroke(center, outer_r, Stroke::new(1.0, colors.border));
    painter.circle_stroke(center, inner_r, Stroke::new(1.0, colors.border));

    // Hue selector indicator dot
    let h_rad = hue.to_radians();
    let h_mid_r = (outer_r + inner_r) * 0.5;
    let h_pos = Pos2::new(center.x + h_rad.cos() * h_mid_r, center.y + h_rad.sin() * h_mid_r);
    painter.circle_stroke(h_pos, ring_w * 0.42, Stroke::new(2.0, Color32::WHITE));
    painter.circle_stroke(h_pos, ring_w * 0.42 + 1.0, Stroke::new(1.0, Color32::BLACK));

    // 2. Saturation / Value Square via bilinear quad mesh
    let pure_hue = argb_to_color32(hsv_to_argb(*hue, 1.0, 1.0, 255));
    let mut sv_mesh = Mesh::default();
    sv_mesh.colored_vertex(sq.left_top(), Color32::WHITE);
    sv_mesh.colored_vertex(sq.right_top(), pure_hue);
    sv_mesh.colored_vertex(sq.right_bottom(), Color32::BLACK);
    sv_mesh.colored_vertex(sq.left_bottom(), Color32::BLACK);
    sv_mesh.add_triangle(0, 1, 2);
    sv_mesh.add_triangle(0, 2, 3);
    painter.add(Shape::mesh(sv_mesh));
    painter.rect_stroke(sq, Rounding::ZERO, Stroke::new(1.0, colors.border));

    // SV indicator dot
    let sv_pos = Pos2::new(
        sq.left() + sat.clamp(0.0, 1.0) * sq.width(),
        sq.top() + (1.0 - val.clamp(0.0, 1.0)) * sq.height(),
    );
    painter.circle_stroke(sv_pos, 5.0, Stroke::new(2.0, Color32::WHITE));
    painter.circle_stroke(sv_pos, 6.0, Stroke::new(1.0, Color32::BLACK));

    // 3. Foreground / Background Swatch Row + Hex + Swap
    let fg_argb = hsv_to_argb(*hue, *sat, *val, 255);
    let fg_col = argb_to_color32(fg_argb);
    let bg_col = argb_to_color32(*bg_argb);
    ui.add_space(4.0);
    ui.horizontal(|ui| {
        let (sw_rect, sw_resp) = ui.allocate_exact_size(Vec2::new(40.0, 26.0), Sense::click());
        let bg_box = Rect::from_min_size(sw_rect.min + Vec2::new(14.0, 8.0), Vec2::splat(18.0));
        let fg_box = Rect::from_min_size(sw_rect.min + Vec2::new(2.0, 1.0), Vec2::splat(18.0));
        ui.painter().rect_filled(bg_box, Rounding::same(3.0), bg_col);
        ui.painter().rect_stroke(bg_box, Rounding::same(3.0), Stroke::new(1.0, colors.border));
        ui.painter().rect_filled(fg_box, Rounding::same(3.0), fg_col);
        ui.painter().rect_stroke(fg_box, Rounding::same(3.0), Stroke::new(1.5, colors.text));
        if sw_resp.on_hover_text("Trocar cor primária/secundária (X)").clicked() {
            let [nh, ns, nv] = argb_to_hsv(*bg_argb);
            *bg_argb = fg_argb;
            *hue = nh;
            *sat = ns;
            *val = nv;
            changed = true;
        }
        ui.vertical(|ui| {
            ui.label(
                RichText::new(format!("#{:06X}", fg_argb & 0x00FF_FFFF))
                    .size(10.5)
                    .monospace()
                    .strong()
                    .color(colors.text),
            );
            ui.label(
                RichText::new(format!("H{:.0} S{:.0} V{:.0}", *hue, *sat * 100.0, *val * 100.0))
                    .size(9.5)
                    .color(colors.text_dim),
            );
        });
    });

    changed
}

/// Persistent state for Kodanima's Bandeja Flutuante ("Palheta de Cor") matching Android `ColorPaletteTrayModal.kt`.
#[derive(Debug, Clone)]
pub struct PaletteTrayState {
    pub open: bool,
    pub cols: usize,
    pub rows: usize,
    pub selected_slot: usize,
    pub swatches: Vec<u32>,
    pub last_harmony_name: String,
    pub dice_seed: u32,
}

impl Default for PaletteTrayState {
    fn default() -> Self {
        let swatches = vec![
            0xFF1A1D24, 0xFFFFFFFF, 0xFFE53935, 0xFFFF7043, 0xFFFFCA28, 0xFF66BB6A,
            0xFF26C6DA, 0xFF42A5F5, 0xFF5C6BC0, 0xFFAB47BC, 0xFFEC407A, 0xFF8D6E63,
            0xFFFFE0BD, 0xFFF1C27D, 0xFFC68642, 0xFF8D5524, 0xFF3E2723, 0xFF607D8B,
            0xFFB0BEC5, 0xFFCFD8DC, 0xFF00E5FF, 0xFF987EDC, 0xFFFF3B5C, 0xFF1473E6,
        ];
        Self {
            open: false,
            cols: 6,
            rows: 4,
            selected_slot: 0,
            swatches,
            last_harmony_name: "Padrão Kodanima".to_string(),
            dice_seed: 1,
        }
    }
}

impl PaletteTrayState {
    pub fn ensure_size(&mut self) {
        let target = (self.cols * self.rows).clamp(2, 72);
        while self.swatches.len() < target {
            self.swatches.push(0xFF4A4E59);
        }
    }

    pub fn roll_color_theory(&mut self, base_hue: f32, base_sat: f32, base_val: f32) {
        self.dice_seed = self.dice_seed.wrapping_add(1);
        let rules: [(&str, &[f32]); 6] = [
            ("Análoga", &[-30.0, -15.0, 0.0, 15.0, 30.0, 45.0]),
            ("Complementar", &[0.0, 10.0, -10.0, 180.0, 190.0, 170.0]),
            ("Triádica", &[0.0, 15.0, 120.0, 135.0, 240.0, 255.0]),
            ("Split-Comp", &[0.0, 150.0, 210.0, 12.0, 162.0, 222.0]),
            ("Tetrádica", &[0.0, 90.0, 180.0, 270.0, 45.0, 225.0]),
            ("Monocromática", &[0.0, 0.0, 0.0, 0.0, 0.0, 0.0]),
        ];
        let (name, offsets) = rules[(self.dice_seed as usize) % rules.len()];
        self.last_harmony_name = name.to_string();
        self.ensure_size();
        let row_start = (self.selected_slot / self.cols.max(1)) * self.cols;
        for i in 0..self.cols {
            let idx = row_start + i;
            if idx < self.swatches.len() {
                let h = (base_hue + offsets[i % offsets.len()] + (self.dice_seed as f32 * 7.0)).rem_euclid(360.0);
                let s = if name == "Monocromática" {
                    (0.20 + i as f32 * 0.14).clamp(0.1, 0.95)
                } else {
                    (base_sat * 0.8 + 0.18).clamp(0.25, 0.95)
                };
                let v = if name == "Monocromática" {
                    (0.95 - i as f32 * 0.13).clamp(0.18, 0.96)
                } else {
                    (base_val.max(0.45) - (i % 2) as f32 * 0.12).clamp(0.25, 0.96)
                };
                self.swatches[idx] = hsv_to_argb(h, s, v, 255);
            }
        }
    }
}

pub enum PaletteTrayAction {
    PickColor(u32),
    ActivateEyedropper,
}

/// Renders the floating "Bandeja Flutuante — Palheta de Cor" modal from Android `ColorPaletteTrayModal.kt`.
pub fn show_color_palette_tray(
    ctx: &egui::Context,
    tray: &mut PaletteTrayState,
    hue: f32,
    sat: f32,
    val: f32,
    atlas: &EmbeddedUiAtlas,
    colors: &WorkspaceColors,
) -> Option<PaletteTrayAction> {
    if !tray.open {
        return None;
    }
    tray.ensure_size();
    let active_argb = hsv_to_argb(hue, sat, val, 255);
    let mut act = None;
    let mut keep_open = tray.open;

    egui::Window::new("Bandeja Flutuante — Palheta de Cor")
        .open(&mut keep_open)
        .resizable(false)
        .collapsible(false)
        .default_pos(Pos2::new(260.0, 96.0))
        .frame(
            Frame::none()
                .fill(colors.panel)
                .stroke(Stroke::new(1.5, colors.accent.linear_multiply(0.75)))
                .rounding(Rounding::same(14.0))
                .inner_margin(Margin::same(12.0)),
        )
        .show(ctx, |ui| {
            ui.set_width(308.0);
            ui.horizontal(|ui| {
                if icon_button(
                    ui,
                    atlas,
                    EmbeddedIcon::ToolEyedropper,
                    Vec2::splat(30.0),
                    false,
                    "Capturar cor do desenho (I)",
                    colors,
                )
                .clicked()
                {
                    act = Some(PaletteTrayAction::ActivateEyedropper);
                }
                if ui
                    .add(
                        Button::new(RichText::new("Dado Harmônico").size(11.5).color(colors.accent_fg))
                            .fill(colors.accent)
                            .rounding(Rounding::same(7.0)),
                    )
                    .clicked()
                {
                    tray.roll_color_theory(hue, sat, val);
                }
                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    ui.label(RichText::new(&tray.last_harmony_name).size(10.5).color(colors.text_dim));
                });
            });

            ui.add_space(6.0);
            ui.horizontal(|ui| {
                ui.label(RichText::new("Grade:").size(10.5).color(colors.text_dim));
                if ui.small_button("-").clicked() { tray.cols = tray.cols.saturating_sub(1).max(3); }
                ui.label(RichText::new(format!("{}×{}", tray.cols, tray.rows)).size(11.0).strong().color(colors.text));
                if ui.small_button("+").clicked() { tray.cols = (tray.cols + 1).min(8); }
                ui.label(RichText::new("lin:").size(10.5).color(colors.text_dim));
                if ui.small_button("−").clicked() { tray.rows = tray.rows.saturating_sub(1).max(1); }
                if ui.small_button("＋").clicked() { tray.rows = (tray.rows + 1).min(6); }
                tray.ensure_size();
            });

            ui.add_space(6.0);
            let cell = ((ui.available_width() - (tray.cols.saturating_sub(1) as f32) * 5.0) / tray.cols as f32).clamp(24.0, 44.0);
            for r in 0..tray.rows {
                ui.horizontal(|ui| {
                    ui.spacing_mut().item_spacing = Vec2::splat(5.0);
                    for c in 0..tray.cols {
                        let idx = r * tray.cols + c;
                        let col = argb_to_color32(tray.swatches[idx]);
                        let sel = idx == tray.selected_slot;
                        let (rect, resp) = ui.allocate_exact_size(Vec2::splat(cell), Sense::click());
                        ui.painter().rect_filled(rect, Rounding::same(8.0), col);
                        ui.painter().rect_stroke(
                            rect,
                            Rounding::same(8.0),
                            Stroke::new(if sel { 2.2 } else { 1.0 }, if sel { colors.accent } else { colors.border }),
                        );
                        if resp.clicked() {
                            tray.selected_slot = idx;
                            act = Some(PaletteTrayAction::PickColor(tray.swatches[idx]));
                        }
                    }
                });
                ui.add_space(4.0);
            }

            ui.separator();
            ui.horizontal(|ui| {
                if ui
                    .add(Button::new(RichText::new("Salvar cor atual").size(11.0).color(colors.accent_fg)).fill(colors.accent))
                    .clicked()
                {
                    if let Some(s) = tray.swatches.get_mut(tray.selected_slot) {
                        *s = active_argb;
                    }
                }
                if ui.small_button("Limpar slot").clicked() {
                    if let Some(s) = tray.swatches.get_mut(tray.selected_slot) {
                        *s = 0xFF3A3E48;
                    }
                }
            });
        });

    tray.open = keep_open;
    act
}

/// Persistent floating extra-tools dock ("Bandeja Flutuante") shown inside the Canvas!
pub struct FloatingQuickDockState {
    pub visible: bool,
    pub collapsed: bool,
    pub brush_studio_open: bool,
    pub filter_modal_open: bool,
    pub modules_modal_open: bool,
}

impl Default for FloatingQuickDockState {
    fn default() -> Self {
        Self {
            visible: true,
            collapsed: false,
            brush_studio_open: false,
            filter_modal_open: false,
            modules_modal_open: false,
        }
    }
}

pub struct FilterDialogState {
    pub brightness: f32,
    pub saturation: f32,
    pub hue_shift: f32,
    pub sepia: bool,
    pub invert: bool,
    pub monochrome_1bit: bool,
}

impl Default for FilterDialogState {
    fn default() -> Self {
        Self {
            brightness: 0.0,
            saturation: 1.0,
            hue_shift: 0.0,
            sepia: false,
            invert: false,
            monochrome_1bit: false,
        }
    }
}

/// Applies non-destructive color filters directly to a slice of stroke ARGB colors.
pub fn apply_filter_to_argb(argb: u32, flt: &FilterDialogState) -> u32 {
    let a = (argb >> 24) & 0xFF;
    let [mut h, mut s, mut v] = argb_to_hsv(argb);
    h = (h + flt.hue_shift).rem_euclid(360.0);
    s = (s * flt.saturation).clamp(0.0, 1.0);
    v = (v + flt.brightness).clamp(0.0, 1.0);
    let mut out = hsv_to_argb(h, s, v, a as u8);
    let mut r = ((out >> 16) & 0xFF) as f32;
    let mut g = ((out >> 8) & 0xFF) as f32;
    let mut b = (out & 0xFF) as f32;
    if flt.sepia {
        let nr = (r * 0.393 + g * 0.769 + b * 0.189).min(255.0);
        let ng = (r * 0.349 + g * 0.686 + b * 0.168).min(255.0);
        let nb = (r * 0.272 + g * 0.534 + b * 0.131).min(255.0);
        r = nr; g = ng; b = nb;
    }
    if flt.monochrome_1bit {
        let lum = 0.2126 * r + 0.7152 * g + 0.0722 * b;
        let bw = if lum > 132.0 { 255.0 } else { 0.0 };
        r = bw; g = bw; b = bw;
    }
    if flt.invert {
        r = 255.0 - r; g = 255.0 - g; b = 255.0 - b;
    }
    out = (a << 24) | ((r as u32) << 16) | ((g as u32) << 8) | (b as u32);
    out
}

/// Floating Brush Studio Configurator Drawer (`BrushStudioDrawer.kt` parity).
pub fn show_brush_studio_drawer(
    ctx: &egui::Context,
    open: &mut bool,
    brushes: &mut [BrushPreset],
    active_brush_idx: usize,
    brush_size: &mut f32,
    opacity: &mut f32,
    stabilization: &mut i32,
    post_correction: &mut i32,
    anti_alias: &mut i32,
    pressure_curve: &mut PressureCurve,
    active_pressure: f32,
    colors: &WorkspaceColors,
) -> bool {
    if !*open {
        return false;
    }
    let mut import_clicked = false;
    let mut keep_open = *open;

    egui::Window::new("Brush Studio — Pincel & Dinâmica")
        .open(&mut keep_open)
        .resizable(false)
        .default_pos(Pos2::new(260.0, 120.0))
        .frame(
            Frame::none()
                .fill(colors.panel)
                .stroke(Stroke::new(1.5, colors.accent.linear_multiply(0.75)))
                .rounding(Rounding::same(14.0))
                .inner_margin(Margin::same(12.0)),
        )
        .show(ctx, |ui| {
            ui.set_width(290.0);
            if let Some(br) = brushes.get_mut(active_brush_idx) {
                ui.label(RichText::new(format!("{} ({})", br.name, br.source_format)).strong().color(colors.text));
                // Live waveform preview box from kodanima_core
                let (wf_rect, _) = ui.allocate_exact_size(Vec2::new(ui.available_width(), 54.0), Sense::hover());
                ui.painter().rect_filled(wf_rect, Rounding::same(8.0), Color32::WHITE);
                ui.painter().rect_stroke(wf_rect, Rounding::same(8.0), Stroke::new(1.0, colors.border));
                let wf = compute_stroke_waveform(*brush_size, br.hardness, *stabilization, *anti_alias, br.taper, 1.0, 32);
                let pts: Vec<Pos2> = wf
                    .chunks_exact(3)
                    .map(|c| Pos2::new(wf_rect.left() + c[0] * wf_rect.width(), wf_rect.top() + c[1] * wf_rect.height()))
                    .collect();
                for pair in pts.windows(2) {
                    ui.painter().line_segment([pair[0], pair[1]], Stroke::new((*brush_size * 0.22).clamp(1.2, 8.0), Color32::BLACK));
                }
                ui.add_space(6.0);
                slim_slider_f32(ui, "Tamanho", brush_size, 1.0..=140.0, &format!("{:.1} px", *brush_size), colors);
                slim_slider_f32(ui, "Opacidade", opacity, 0.05..=1.0, &format!("{:.0}%", *opacity * 100.0), colors);
                slim_slider_f32(ui, "Dureza", &mut br.hardness, 0.05..=1.0, &format!("{:.0}%", br.hardness * 100.0), colors);
                slim_slider_f32(ui, "Afinamento (Taper)", &mut br.taper, 0.0..=1.0, &format!("{:.0}%", br.taper * 100.0), colors);
                slim_slider_i32(ui, "Estabilização", stabilization, 0..=100, colors);
                slim_slider_i32(ui, "Pós-correção", post_correction, 0..=10, colors);
                slim_slider_i32(ui, "Anti-Alias", anti_alias, 0..=3, colors);
                br.size = *brush_size;
                br.stabilization = *stabilization;
                br.anti_alias = *anti_alias;
            }
            ui.separator();
            ui.label(RichText::new("Curva de Pressão da Mesa").size(11.0).strong().color(colors.text));
            ui.horizontal(|ui| {
                ui.selectable_value(pressure_curve, PressureCurve::Linear, "Linear");
                ui.selectable_value(pressure_curve, PressureCurve::Soft, "Suave");
                ui.selectable_value(pressure_curve, PressureCurve::Hard, "Firme");
            });
            draw_pressure_curve_preview(ui, *pressure_curve, active_pressure, colors.accent, colors.canvas_backdrop, colors.border);
            ui.add_space(6.0);
            if ui
                .add(Button::new(RichText::new("Importar Pincel (.kpp / .sut / .abr)").color(colors.accent_fg)).fill(colors.accent).min_size(Vec2::new(ui.available_width(), 30.0)))
                .clicked()
            {
                import_clicked = true;
            }
        });

    *open = keep_open;
    import_clicked
}

/// Live Rust Core Modules Orchestrator Panel — exposes ALL 7 real `kodanima_core` subsystems!
pub fn show_rust_modules_modal(
    ctx: &egui::Context,
    open: &mut bool,
    atlas_diagnostics: &[String],
    colors: &WorkspaceColors,
) {
    if !*open {
        return;
    }
    let mut keep_open = *open;
    let snap = module_orchestrator::get_snapshot();

    egui::Window::new("Módulos Rust — Orquestrador Nativo")
        .open(&mut keep_open)
        .resizable(false)
        .default_pos(Pos2::new(280.0, 110.0))
        .frame(
            Frame::none()
                .fill(colors.panel)
                .stroke(Stroke::new(1.5, colors.accent.linear_multiply(0.75)))
                .rounding(Rounding::same(14.0))
                .inner_margin(Margin::same(14.0)),
        )
        .show(ctx, |ui| {
            ui.set_width(390.0);
            ui.horizontal(|ui| {
                ui.label(RichText::new("Perfil de Energia:").strong().color(colors.text));
                for (mode, lbl) in [
                    (PowerProfileMode::Eco, "ECO (60Hz)"),
                    (PowerProfileMode::Normal, "NORMAL"),
                    (PowerProfileMode::Turbo, "TURBO (120Hz)"),
                ] {
                    if ui.selectable_label(snap.power_profile == mode, lbl).clicked() {
                        module_orchestrator::set_power_profile(mode);
                    }
                }
            });
            ui.label(
                RichText::new(format!(
                    "Cap FPS: {} • Threads worker: {} • Térmico: {:?} • Pen-up parks: {}",
                    snap.fps_cap, snap.active_worker_cap, snap.thermal_state, snap.pen_up_count
                ))
                .size(11.0)
                .color(colors.text_dim),
            );
            ui.horizontal(|ui| {
                ui.label(RichText::new("Térmico:").size(11.0).color(colors.text_dim));
                for (th, lbl) in [
                    (ThermalState::Cool, "Frio"),
                    (ThermalState::Warm, "Morno"),
                    (ThermalState::Throttled, "Proteção"),
                ] {
                    if ui.selectable_label(snap.thermal_state == th, lbl).clicked() {
                        module_orchestrator::set_thermal_state(th);
                    }
                }
            });
            ui.separator();

            for m in &snap.modules {
                let mut enabled = m.enabled;
                let friendly = match m.module_id.as_str() {
                    "canvas_renderer" => "Canvas Renderer (SIMD/GPU)",
                    "stage_3d" => "Studio 3D Stage",
                    "lan_server" => "Servidor LAN/Coop (TCP 8765)",
                    "video_export" => "Exportador de Vídeo",
                    "brush_parser" => "Parser Pincéis (.kpp/.sut/.abr)",
                    "audio_synth" => "Mixer / Síntese de Áudio",
                    "frame_interp" => "Interpolação de Quadros",
                    other => other,
                };
                Frame::none()
                    .fill(colors.panel_alt)
                    .rounding(Rounding::same(6.0))
                    .inner_margin(Margin::symmetric(8.0, 5.0))
                    .show(ui, |ui| {
                        ui.horizontal(|ui| {
                            if ui.checkbox(&mut enabled, RichText::new(friendly).size(11.5).color(colors.text)).changed() {
                                if let Some(mid) = RustModuleId::from_str_lossy(&m.module_id) {
                                    module_orchestrator::set_module_enabled(mid, enabled);
                                }
                            }
                            ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                                let status_txt = if !m.enabled {
                                    ("DESLIGADO", colors.text_dim)
                                } else if m.is_parked {
                                    ("STANDBY", colors.warning)
                                } else {
                                    ("ATIVO", colors.accent)
                                };
                                ui.label(RichText::new(status_txt.0).size(10.0).strong().color(status_txt.1));
                            });
                        });
                    });
                ui.add_space(3.0);
            }

            if !atlas_diagnostics.is_empty() {
                ui.separator();
                ui.label(RichText::new("Atlas GPU / Shader / DPI:").size(11.0).strong().color(colors.text));
                for d in atlas_diagnostics.iter().rev().take(4) {
                    ui.label(RichText::new(format!("• {}", d)).size(10.0).color(colors.text_dim));
                }
            }
        });

    *open = keep_open;
}

/// Non-destructive Filters Modal (returns `true` when user clicks Apply).
pub fn show_filter_modal(
    ctx: &egui::Context,
    open: &mut bool,
    flt: &mut FilterDialogState,
    colors: &WorkspaceColors,
) -> bool {
    if !*open {
        return false;
    }
    let mut apply = false;
    let mut keep_open = *open;

    egui::Window::new("Filtros & Efeitos")
        .open(&mut keep_open)
        .resizable(false)
        .anchor(Align2::CENTER_CENTER, Vec2::ZERO)
        .frame(
            Frame::none()
                .fill(colors.panel)
                .stroke(Stroke::new(1.5, colors.accent.linear_multiply(0.75)))
                .rounding(Rounding::same(14.0))
                .inner_margin(Margin::same(14.0)),
        )
        .show(ctx, |ui| {
            ui.set_width(290.0);
            slim_slider_f32(ui, "Brilho", &mut flt.brightness, -0.5..=0.5, &format!("{:+.0}%", flt.brightness * 100.0), colors);
            slim_slider_f32(ui, "Saturação", &mut flt.saturation, 0.0..=2.0, &format!("{:.0}%", flt.saturation * 100.0), colors);
            slim_slider_f32(ui, "Matiz (Hue)", &mut flt.hue_shift, -180.0..=180.0, &format!("{:+.0}°", flt.hue_shift), colors);
            ui.checkbox(&mut flt.sepia, "Sépia");
            ui.checkbox(&mut flt.invert, "Inverter cores");
            ui.checkbox(&mut flt.monochrome_1bit, "Tinta 1-bit (Preto/Branco)");
            ui.add_space(6.0);
            let sample_out = argb_to_color32(apply_filter_to_argb(0xFF4FA3FF, flt));
            let (pv, _) = ui.allocate_exact_size(Vec2::new(ui.available_width(), 18.0), Sense::hover());
            ui.painter().rect_filled(pv, Rounding::same(4.0), sample_out);
            ui.add_space(8.0);
            ui.horizontal(|ui| {
                if ui.button("Resetar").clicked() {
                    *flt = FilterDialogState::default();
                }
                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    if ui.add(Button::new(RichText::new("Aplicar na Camada").color(colors.accent_fg)).fill(colors.accent)).clicked() {
                        apply = true;
                        keep_open = false;
                    }
                });
            });
        });

    *open = keep_open;
    apply
}

/// Helper to safely convert an `egui::Color32` swatch for quick inline comparison.
pub fn swatch_matches(a: Color32, argb: u32) -> bool {
    color32_to_argb(a) & 0x00FF_FFFF == argb & 0x00FF_FFFF
}
