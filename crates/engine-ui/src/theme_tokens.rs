//! Shared Theme Tokens loaded directly from `assets/themes/kodanima_themes.json`
//! and resolved via `engine_core::mode_engines::resolve_theme_tokens`.

use egui::{Color32, Rounding, Stroke, Visuals};
use engine_core::mode_engines::resolve_theme_tokens;
use serde::Deserialize;

const THEMES_JSON: &str = include_str!("../../../assets/themes/kodanima_themes.json");

#[derive(Debug, Clone, Deserialize)]
pub struct ThemeCatalogFile {
    pub version: String,
    pub themes: Vec<ThemeEntry>,
    pub workspaces: Vec<WorkspaceEntry>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct ThemeEntry {
    pub index: usize,
    pub name: String,
    pub bg: u32,
    pub panel: u32,
    pub accent: u32,
    pub text: u32,
    pub secondary: u32,
    pub is_light: bool,
}

#[derive(Debug, Clone, Deserialize)]
pub struct WorkspaceEntry {
    pub id: String,
    pub name: String,
    pub bg: u32,
    pub panel: u32,
    pub panel_alt: u32,
    pub accent: u32,
    pub text: u32,
    pub border: u32,
}

#[derive(Debug, Clone, Copy)]
pub struct ResolvedUiColors {
    pub bg: Color32,
    pub panel: Color32,
    pub panel_alt: Color32,
    pub header: Color32,
    pub border: Color32,
    pub accent: Color32,
    pub accent_fg: Color32,
    pub text: Color32,
    pub text_dim: Color32,
    pub canvas_backdrop: Color32,
    pub playhead: Color32,
    pub danger: Color32,
    pub is_light: bool,
}

pub fn load_theme_catalog() -> ThemeCatalogFile {
    serde_json::from_str(THEMES_JSON).expect("assets/themes/kodanima_themes.json must be valid JSON")
}

pub fn argb_to_color32(argb: u32) -> Color32 {
    Color32::from_rgba_unmultiplied(
        ((argb >> 16) & 0xFF) as u8,
        ((argb >> 8) & 0xFF) as u8,
        (argb & 0xFF) as u8,
        ((argb >> 24) & 0xFF) as u8,
    )
}

pub fn resolve_colors(theme_index: usize, workspace_id: Option<&str>) -> ResolvedUiColors {
    let cat = load_theme_catalog();
    let kt = cat.themes.get(theme_index).or_else(|| cat.themes.first()).expect("non-empty themes");
    let (bg, panel, accent, text, is_light) = if let Some(wid) = workspace_id {
        if let Some(ws) = cat.workspaces.iter().find(|w| w.id == wid) {
            if kt.is_light {
                (kt.bg, kt.panel, kt.accent, kt.text, true)
            } else {
                (ws.bg, ws.panel, kt.accent, ws.text, false)
            }
        } else {
            (kt.bg, kt.panel, kt.accent, kt.text, kt.is_light)
        }
    } else {
        (kt.bg, kt.panel, kt.accent, kt.text, kt.is_light)
    };

    let t = resolve_theme_tokens(bg, panel, accent, text, is_light);
    ResolvedUiColors {
        bg: argb_to_color32(t[0]),
        panel: argb_to_color32(t[1]),
        panel_alt: argb_to_color32(t[2]),
        header: argb_to_color32(t[3]),
        border: argb_to_color32(t[4]),
        accent: argb_to_color32(t[5]),
        accent_fg: argb_to_color32(t[6]),
        text: argb_to_color32(t[10]),
        text_dim: argb_to_color32(t[11]),
        canvas_backdrop: argb_to_color32(t[12]),
        playhead: argb_to_color32(t[13]),
        danger: argb_to_color32(t[15]),
        is_light,
    }
}

pub fn apply_dpi_theme(ctx: &egui::Context, c: &ResolvedUiColors, dpi_scale: f32) {
    let mut v = if c.is_light { Visuals::light() } else { Visuals::dark() };
    v.panel_fill = c.panel;
    v.window_fill = c.panel;
    v.faint_bg_color = c.panel_alt;
    v.extreme_bg_color = c.canvas_backdrop;
    v.override_text_color = Some(c.text);
    v.selection.bg_fill = c.accent;
    v.selection.stroke = Stroke::new(1.0, c.accent_fg);
    v.window_stroke = Stroke::new(1.0, c.border);
    v.window_rounding = Rounding::same(8.0);
    v.widgets.inactive.bg_fill = c.panel_alt;
    v.widgets.inactive.bg_stroke = Stroke::new(1.0, c.border);
    v.widgets.hovered.bg_fill = c.accent.linear_multiply(0.32);
    v.widgets.hovered.bg_stroke = Stroke::new(1.0, c.accent);
    v.widgets.active.bg_fill = c.accent;
    ctx.set_visuals(v);
    ctx.set_pixels_per_point(dpi_scale.clamp(0.58, 2.0));
}
