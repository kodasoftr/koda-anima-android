//! 1:1 Native Rust Visual Replica of the Android ChromeOS / Tablet Layout (`desktop-ui::chromeos_layout`).
//!
//! Uses direct native `egui` + `resvg` RGBA8 embedded icons + `DejaVuSans` TTF (ZERO heavy runtime translator),
//! preserving exact hex colors, bar heights, corner radii, tool positions, and smooth easing animations
//! across all 5 studio modes:
//! - `Kodanima Mod` (`0xFF0E0D15` / `0xFF171522` / `0xFF9B7BFF`)
//! - `Tony Mode` (`0xFF2B2B2B` / `0xFF383838` / `0xFF4FA3FF`)
//! - `Clip Mode EX` (`0xFF242629` / `0xFF32353A` / `0xFF3FA9F5`)
//! - `Clip Neo` (`0xFF1A1B1E` / `0xFF25262B` / `0xFFFF3B5C`)
//! - `Flax Neo` (`0xFF1E1E1E` / `0xFF2A2A2A` / `0xFF1473E6`)

use egui::{Align, Color32, Frame, Layout, Margin, RichText, Rounding, Sense, Stroke, Vec2};
use serde::Deserialize;

use crate::assets_embedded::{EmbeddedIcon, THEMES_CATALOG_JSON};
use crate::atlas_renderer::EmbeddedUiAtlas;
use crate::easing::ChromeOsUiAnimations;

#[derive(Debug, Clone, Deserialize)]
struct WorkspacePalette {
    id: String,
    name: String,
    bg: u32,
    panel: u32,
    panel_alt: u32,
    accent: u32,
    text: u32,
    border: u32,
}

#[derive(Debug, Clone, Deserialize)]
struct PaletteCatalog {
    workspaces: Vec<WorkspacePalette>,
}

#[derive(Debug, Clone, Copy)]
pub struct ChromeOsTheme {
    pub bg: Color32,
    pub panel: Color32,
    pub panel_alt: Color32,
    pub header: Color32,
    pub border: Color32,
    pub accent: Color32,
    pub text: Color32,
    pub text_dim: Color32,
    pub canvas_backdrop: Color32,
}

fn c32(argb: u32) -> Color32 {
    Color32::from_rgba_unmultiplied(
        ((argb >> 16) & 0xFF) as u8,
        ((argb >> 8) & 0xFF) as u8,
        (argb & 0xFF) as u8,
        ((argb >> 24) & 0xFF) as u8,
    )
}

pub fn resolve_chromeos_theme(workspace_id: &str) -> ChromeOsTheme {
    let cat: PaletteCatalog = serde_json::from_str(THEMES_CATALOG_JSON)
        .expect("assets/themes/kodanima_themes.json válido");
    let ws = cat
        .workspaces
        .iter()
        .find(|w| w.id.eq_ignore_ascii_case(workspace_id))
        .unwrap_or(&cat.workspaces[0]);
    let t = engine_core::mode_engines::resolve_theme_tokens(ws.bg, ws.panel, ws.accent, ws.text, false);
    ChromeOsTheme {
        bg: c32(t[0]),
        panel: c32(t[1]),
        panel_alt: c32(t[2]),
        header: c32(t[3]),
        border: c32(t[4]),
        accent: c32(t[5]),
        text: c32(t[10]),
        text_dim: c32(t[11]),
        canvas_backdrop: c32(t[12]),
    }
}

pub struct ChromeOsShellState {
    pub active_workspace_id: String,
    pub left_dock_open: bool,
    pub right_dock_open: bool,
    pub timeline_expanded: bool,
    pub show_diagnostics: bool,
    pub active_tool: EmbeddedIcon,
    pub is_playing: bool,
    pub dpi_scale: f32,
    pub anim: ChromeOsUiAnimations,
}

impl Default for ChromeOsShellState {
    fn default() -> Self {
        Self {
            active_workspace_id: "CLIP_MODE".to_string(),
            left_dock_open: true,
            right_dock_open: true,
            timeline_expanded: true,
            show_diagnostics: false,
            active_tool: EmbeddedIcon::ToolPen,
            is_playing: false,
            dpi_scale: 1.0,
            anim: ChromeOsUiAnimations::default(),
        }
    }
}

const TOOL_RAIL_ICONS: [EmbeddedIcon; 15] = [
    EmbeddedIcon::ToolPen,
    EmbeddedIcon::ToolPencil,
    EmbeddedIcon::ToolBezier,
    EmbeddedIcon::ToolBrush,
    EmbeddedIcon::ToolEraser,
    EmbeddedIcon::ToolBucket,
    EmbeddedIcon::ToolWand,
    EmbeddedIcon::ToolLasso,
    EmbeddedIcon::ToolLine,
    EmbeddedIcon::ToolRect,
    EmbeddedIcon::ToolCircle,
    EmbeddedIcon::ToolEyedropper,
    EmbeddedIcon::ToolText,
    EmbeddedIcon::ToolRigBones,
    EmbeddedIcon::ToolSelect,
];

/// Renders the 1:1 Android ChromeOS/Tablet studio frame with smooth eased panel transitions
/// and 100% embedded `resvg` RGBA8 icons + `DejaVuSans` fonts.
pub fn render_chromeos_shell(
    ctx: &egui::Context,
    atlas: &mut EmbeddedUiAtlas,
    st: &mut ChromeOsShellState,
    dt_sec: f32,
) {
    // CRITICAL: Always register embedded fonts & regenerate RGBA8 icon atlas on DPI change first!
    atlas.ensure_ready(ctx, st.dpi_scale);

    st.anim.left_dock.set_target(if st.left_dock_open { 1.0 } else { 0.0 });
    st.anim.right_dock.set_target(if st.right_dock_open { 1.0 } else { 0.0 });
    st.anim.timeline_open.set_target(if st.timeline_expanded { 1.0 } else { 0.0 });
    st.anim.modal_fade.set_target(if st.show_diagnostics { 1.0 } else { 0.0 });
    st.anim.tick_all(dt_sec, ctx);

    let th = resolve_chromeos_theme(&st.active_workspace_id);
    let is_flax = st.active_workspace_id == "FLAX_NEO";
    let is_clip = st.active_workspace_id == "CLIP_MODE";
    let top_h = if is_clip { 28.0 } else { 34.0 };

    // 1. Top Studio Header Bar (exact Android/ChromeOS placement)
    egui::TopBottomPanel::top("chromeos_top_bar")
        .exact_height(top_h)
        .frame(Frame::none().fill(th.header).inner_margin(Margin::symmetric(8.0, 2.0)).stroke(Stroke::new(1.0, th.border)))
        .show(ctx, |ui| {
            ui.horizontal_centered(|ui| {
                let (logo_r, _) = ui.allocate_exact_size(Vec2::splat(22.0), Sense::hover());
                atlas.draw_logo(ui, logo_r, th.accent, Color32::WHITE);
                ui.add_space(6.0);
                ui.label(RichText::new("Kodanima Studio").strong().size(12.5).color(th.text));
                ui.separator();

                for (id, label) in [
                    ("KODANIMA_MOD", "Kodanima"),
                    ("TONY_MODE", "Tony"),
                    ("CLIP_MODE", "Clip EX"),
                    ("CLIP_NEX", "Clip Neo"),
                    ("FLAX_NEO", "Flax Neo"),
                ] {
                    let sel = st.active_workspace_id == id;
                    if ui.selectable_label(sel, RichText::new(label).size(11.5).color(if sel { th.accent } else { th.text })).clicked() {
                        st.active_workspace_id = id.to_string();
                    }
                }

                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    if icon_btn(ui, atlas, EmbeddedIcon::NavSettings, st.show_diagnostics, "Diagnóstico Atlas / DPI", &th).clicked() {
                        st.show_diagnostics = !st.show_diagnostics;
                    }
                    if ui.small_button(RichText::new(format!("{:.0}%", st.dpi_scale * 100.0)).color(th.text)).on_hover_text("Alternar DPI").clicked() {
                        st.dpi_scale = match (st.dpi_scale * 100.0).round() as i32 {
                            100 => 1.25,
                            125 => 1.5,
                            150 => 2.0,
                            _ => 1.0,
                        };
                    }
                    if icon_btn(ui, atlas, EmbeddedIcon::LayerItem, st.right_dock_open, "Alternar Camadas", &th).clicked() {
                        st.right_dock_open = !st.right_dock_open;
                    }
                    if icon_btn(ui, atlas, EmbeddedIcon::ToolBrush, st.left_dock_open, "Alternar Sub-Tools", &th).clicked() {
                        st.left_dock_open = !st.left_dock_open;
                    }
                });
            });
        });

    // 2. Thin Tool Rail (Right side in Flax Neo, Left side in all other ChromeOS/Android modes)
    if is_flax {
        egui::SidePanel::right("chromeos_tool_rail_right")
            .exact_width(36.0)
            .frame(Frame::none().fill(th.panel).inner_margin(Margin::symmetric(3.0, 4.0)).stroke(Stroke::new(1.0, th.border)))
            .show(ctx, |ui| draw_tool_rail(ui, atlas, st, &th));
    } else {
        egui::SidePanel::left("chromeos_tool_rail_left")
            .exact_width(36.0)
            .frame(Frame::none().fill(th.panel).inner_margin(Margin::symmetric(3.0, 4.0)).stroke(Stroke::new(1.0, th.border)))
            .show(ctx, |ui| draw_tool_rail(ui, atlas, st, &th));
    }

    // 3. Smoothly Animated Left Sub-Tool / Property Dock
    let left_w = 196.0 * st.anim.left_dock.current;
    if left_w > 4.0 && !is_flax {
        egui::SidePanel::left("chromeos_left_dock")
            .exact_width(left_w)
            .frame(Frame::none().fill(th.panel).inner_margin(Margin::same(6.0)).stroke(Stroke::new(1.0, th.border)))
            .show(ctx, |ui| {
                ui.label(RichText::new("Sub Tool & Propriedades").strong().size(11.5).color(th.text));
                ui.label(RichText::new(format!("Ativa: {}", st.active_tool.key())).size(11.0).color(th.text_dim));
                ui.separator();
                ui.label(RichText::new("Acentos UTF-8: áéíóú âêô ãõ ç").size(11.0).color(th.text));
            });
    }

    // 4. Smoothly Animated Right Navigator / Layers & Folders Dock
    let right_w = 204.0 * st.anim.right_dock.current;
    if right_w > 4.0 {
        egui::SidePanel::right("chromeos_right_dock")
            .exact_width(right_w)
            .frame(Frame::none().fill(th.panel).inner_margin(Margin::same(6.0)).stroke(Stroke::new(1.0, th.border)))
            .show(ctx, |ui| {
                ui.horizontal(|ui| {
                    let (r, _) = ui.allocate_exact_size(Vec2::splat(16.0), Sense::hover());
                    atlas.draw_tinted_icon(ui, r, EmbeddedIcon::LayerFolder, th.accent);
                    ui.label(RichText::new("Camadas & Pastas").strong().size(11.5).color(th.text));
                });
                ui.separator();
                ui.label(RichText::new("📁 Pasta de Animação").size(11.5).color(th.text));
                ui.label(RichText::new("   ↳ Camada 1 (Normal 100%)").size(11.0).color(th.text_dim));
            });
    }

    // 5. Smoothly Animated Collapsible Bottom Timeline
    let tl_h = 28.0 + 78.0 * st.anim.timeline_open.current;
    egui::TopBottomPanel::bottom("chromeos_timeline")
        .exact_height(tl_h)
        .frame(Frame::none().fill(th.panel).inner_margin(Margin::symmetric(8.0, 4.0)).stroke(Stroke::new(1.0, th.border)))
        .show(ctx, |ui| {
            ui.horizontal(|ui| {
                let play_ic = if st.is_playing { EmbeddedIcon::TlPause } else { EmbeddedIcon::TlPlay };
                if icon_btn(ui, atlas, play_ic, st.is_playing, "Play/Pause (Espaço)", &th).clicked() {
                    st.is_playing = !st.is_playing;
                }
                if icon_btn(ui, atlas, EmbeddedIcon::TlOnion, false, "Onion Skin", &th).clicked() {}
                if icon_btn(ui, atlas, EmbeddedIcon::CanvasMirror, false, "Espelhar X", &th).clicked() {}
                if ui.small_button(if st.timeline_expanded { "Recolher Timeline" } else { "Expandir Timeline" }).clicked() {
                    st.timeline_expanded = !st.timeline_expanded;
                }
            });
        });

    // 6. Central Canvas Stage
    egui::CentralPanel::default()
        .frame(Frame::none().fill(th.canvas_backdrop))
        .show(ctx, |ui| {
            let rect = ui.available_rect_before_wrap();
            let paper = egui::Rect::from_center_size(rect.center(), Vec2::new((rect.width() * 0.78).max(160.0), (rect.height() * 0.78).max(120.0)));
            ui.painter().rect_filled(paper, Rounding::ZERO, Color32::WHITE);
            ui.painter().rect_stroke(paper, Rounding::ZERO, Stroke::new(1.0, th.border));
        });

    // Diagnostics overlay confirming zero missing fonts/icons & RGBA8Unorm alpha blending
    if st.anim.modal_fade.current > 0.02 {
        egui::Window::new("Diagnóstico de Textos, Ícones & Alpha Blending")
            .collapsible(false)
            .show(ctx, |ui| {
                for line in &atlas.diagnostics {
                    ui.label(RichText::new(line).size(11.0).color(th.text));
                }
                if ui.button("Fechar").clicked() {
                    st.show_diagnostics = false;
                }
            });
    }
}

fn draw_tool_rail(ui: &mut egui::Ui, atlas: &EmbeddedUiAtlas, st: &mut ChromeOsShellState, th: &ChromeOsTheme) {
    egui::ScrollArea::vertical().show(ui, |ui| {
        ui.vertical_centered(|ui| {
            for icon in TOOL_RAIL_ICONS {
                let active = st.active_tool == icon;
                if icon_btn(ui, atlas, icon, active, icon.key(), th).clicked() {
                    st.active_tool = icon;
                }
                ui.add_space(2.0);
            }
        });
    });
}

fn icon_btn(
    ui: &mut egui::Ui,
    atlas: &EmbeddedUiAtlas,
    icon: EmbeddedIcon,
    active: bool,
    tooltip: &str,
    th: &ChromeOsTheme,
) -> egui::Response {
    let (rect, resp) = ui.allocate_exact_size(Vec2::splat(26.0), Sense::click());
    let bg = if active {
        th.accent
    } else if resp.hovered() {
        th.accent.linear_multiply(0.28)
    } else {
        th.panel_alt
    };
    ui.painter().rect_filled(rect, Rounding::same(5.0), bg);
    let tint = if active { Color32::WHITE } else { th.text };
    atlas.draw_tinted_icon(ui, rect.shrink(4.0), icon, tint);
    resp.on_hover_text(tooltip)
}
