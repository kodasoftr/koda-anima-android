//! Exact transcription of all 12 Android KodanimaTheme palettes and all 5
//! WorkspaceUiTheme studio palettes, wired into kodanima_core::mode_engines::resolve_theme_tokens.

use egui::{Color32, Rounding, Stroke, Visuals};
use kodanima_core::mode_engines::resolve_theme_tokens;

use crate::models::WorkspaceUiTheme;

#[derive(Debug, Clone, Copy)]
pub struct KodanimaThemePalette {
    pub index: usize,
    pub name: &'static str,
    pub bg: u32,
    pub panel: u32,
    pub accent: u32,
    pub text: u32,
    pub secondary: u32,
    pub is_light: bool,
}

/// Exact 12 themes transcribed 1:1 from Android `SettingsModel.kt`.
pub const KODANIMA_THEMES: [KodanimaThemePalette; 12] = [
    KodanimaThemePalette { index: 0, name: "Roxo Black", bg: 0xFF120A1E, panel: 0xFF1C152C, accent: 0xFF987EDC, text: 0xFFEDE7F8, secondary: 0xFF00E5FF, is_light: false },
    KodanimaThemePalette { index: 1, name: "Pink Vinho", bg: 0xFF26121F, panel: 0xFF341C2B, accent: 0xFFE26CA8, text: 0xFFF8E8F1, secondary: 0xFFFFB74D, is_light: false },
    KodanimaThemePalette { index: 2, name: "Branco Gelo Azulado", bg: 0xFFECEFF6, panel: 0xFFFFFFFF, accent: 0xFF3E63B3, text: 0xFF1B2230, secondary: 0xFFE65100, is_light: true },
    KodanimaThemePalette { index: 3, name: "Laranja Amadeirado", bg: 0xFF231912, panel: 0xFF33251B, accent: 0xFFE8964F, text: 0xFFF9ECDC, secondary: 0xFFFFD54F, is_light: false },
    KodanimaThemePalette { index: 4, name: "Ciano Cyber Neon", bg: 0xFF0A1017, panel: 0xFF121C28, accent: 0xFF00E5FF, text: 0xFFE4F6FF, secondary: 0xFFFF4081, is_light: false },
    KodanimaThemePalette { index: 5, name: "Esmeralda Brasil", bg: 0xFF0C1A13, panel: 0xFF14271E, accent: 0xFF00E676, text: 0xFFE4F7EC, secondary: 0xFFFFD600, is_light: false },
    KodanimaThemePalette { index: 6, name: "Azul Meia-Noite", bg: 0xFF0A1124, panel: 0xFF131D3A, accent: 0xFF5C9DFF, text: 0xFFE5EEFF, secondary: 0xFF64FFDA, is_light: false },
    KodanimaThemePalette { index: 7, name: "Papel Aquarela", bg: 0xFFF5EFE4, panel: 0xFFFFFDF8, accent: 0xFFB85D3B, text: 0xFF2A211B, secondary: 0xFF2E7D6F, is_light: true },
    KodanimaThemePalette { index: 8, name: "Carmim Sakura", bg: 0xFF200D14, panel: 0xFF2E141E, accent: 0xFFFF5E7E, text: 0xFFFDECEF, secondary: 0xFFFFB74D, is_light: false },
    KodanimaThemePalette { index: 9, name: "Grafite Estúdio Pro", bg: 0xFF15171C, panel: 0xFF20232A, accent: 0xFF4DA6FF, text: 0xFFE8EBF0, secondary: 0xFFA6E22E, is_light: false },
    KodanimaThemePalette { index: 10, name: "Preto OLED (PC)", bg: 0xFF000000, panel: 0xFF0B0B0E, accent: 0xFF4FA3FF, text: 0xFFF4F6FA, secondary: 0xFF00E5FF, is_light: false },
    KodanimaThemePalette { index: 11, name: "Cinza Claro (PC Padrão)", bg: 0xFFD6D8DC, panel: 0xFFE6E8EC, accent: 0xFF1473E6, text: 0xFF1A1D21, secondary: 0xFFE65100, is_light: true },
];

#[derive(Debug, Clone, Copy)]
pub struct WorkspaceColors {
    pub bg: Color32,
    pub panel: Color32,
    pub panel_alt: Color32,
    pub header: Color32,
    pub border: Color32,
    pub accent: Color32,
    pub accent_fg: Color32,
    pub timeline_sel: Color32,
    pub pasteboard: Color32,
    pub text: Color32,
    pub text_dim: Color32,
    pub canvas_backdrop: Color32,
    pub playhead: Color32,
    pub warning: Color32,
    pub danger: Color32,
    pub is_light: bool,
}

pub fn argb_to_color32(argb: u32) -> Color32 {
    let a = ((argb >> 24) & 0xFF) as u8;
    let r = ((argb >> 16) & 0xFF) as u8;
    let g = ((argb >> 8) & 0xFF) as u8;
    let b = (argb & 0xFF) as u8;
    Color32::from_rgba_unmultiplied(r, g, b, a)
}

pub fn color32_to_argb(c: Color32) -> u32 {
    let [r, g, b, a] = c.to_srgba_unmultiplied();
    ((a as u32) << 24) | ((r as u32) << 16) | ((g as u32) << 8) | (b as u32)
}

/// Exact transcription of Android `WorkspaceAndCutOutModel.kt` studio mode palettes.
pub fn workspace_base_argb(ws: WorkspaceUiTheme) -> (u32, u32, u32, u32, u32, u32, bool) {
    // Returns (bg, panel, panel_alt, accent, text, border, is_light)
    match ws {
        WorkspaceUiTheme::KodanimaMod => (0xFF0E0D15, 0xFF171522, 0xFF211E30, 0xFF9B7BFF, 0xFFF2F0FA, 0xFF332E4A, false),
        WorkspaceUiTheme::TonyMode => (0xFF2B2B2B, 0xFF383838, 0xFF444444, 0xFF4FA3FF, 0xFFEAEAEA, 0xFF565656, false),
        WorkspaceUiTheme::ClipMode => (0xFF242629, 0xFF32353A, 0xFF3D4148, 0xFF3FA9F5, 0xFFE6E9EE, 0xFF4F545E, false),
        WorkspaceUiTheme::ClipNex => (0xFF1A1B1E, 0xFF25262B, 0xFF303238, 0xFFFF3B5C, 0xFFF5F6FA, 0xFF3D4049, false),
        WorkspaceUiTheme::FlaxNeo => (0xFF1E1E1E, 0xFF2A2A2A, 0xFF353535, 0xFF1473E6, 0xFFECECEC, 0xFF484848, false),
    }
}

pub fn resolve_active_colors(
    theme_index: usize,
    ws: WorkspaceUiTheme,
    use_workspace_palette: bool,
    three_wheels: Option<[u32; 3]>,
) -> WorkspaceColors {
    let (bg, panel, accent, text, is_light) = if let Some([w_bg, w_panel, w_accent]) = three_wheels {
        let r = ((w_bg >> 16) & 0xFF) as f32 / 255.0;
        let g = ((w_bg >> 8) & 0xFF) as f32 / 255.0;
        let b = (w_bg & 0xFF) as f32 / 255.0;
        let light = 0.2126 * r + 0.7152 * g + 0.0722 * b > 0.52;
        let txt = if light { 0xFF14171E } else { 0xFFF2F4F8 };
        (w_bg, w_panel, w_accent, txt, light)
    } else if use_workspace_palette {
        let (wbg, wp, _wa, wacc, wt, _wb, wl) = workspace_base_argb(ws);
        let kt = &KODANIMA_THEMES[theme_index.min(KODANIMA_THEMES.len() - 1)];
        // Preserve user's chosen Kodanima accent & light/dark vibe while honoring studio surface contrast
        if kt.is_light {
            (kt.bg, kt.panel, kt.accent, kt.text, true)
        } else {
            let _ = wacc;
            (wbg, wp, kt.accent, wt, wl)
        }
    } else {
        let kt = &KODANIMA_THEMES[theme_index.min(KODANIMA_THEMES.len() - 1)];
        (kt.bg, kt.panel, kt.accent, kt.text, kt.is_light)
    };

    let t = resolve_theme_tokens(bg, panel, accent, text, is_light);
    WorkspaceColors {
        bg: argb_to_color32(t[0]),
        panel: argb_to_color32(t[1]),
        panel_alt: argb_to_color32(t[2]),
        header: argb_to_color32(t[3]),
        border: argb_to_color32(t[4]),
        accent: argb_to_color32(t[5]),
        accent_fg: argb_to_color32(t[6]),
        timeline_sel: argb_to_color32(t[7]),
        pasteboard: argb_to_color32(t[8]),
        text: argb_to_color32(t[10]),
        text_dim: argb_to_color32(t[11]),
        canvas_backdrop: argb_to_color32(t[12]),
        playhead: argb_to_color32(t[13]),
        warning: argb_to_color32(t[14]),
        danger: argb_to_color32(t[15]),
        is_light,
    }
}

pub fn apply_egui_theme(ctx: &egui::Context, c: &WorkspaceColors, ui_scale: f32) {
    let mut visuals = if c.is_light { Visuals::light() } else { Visuals::dark() };
    visuals.panel_fill = c.panel;
    visuals.window_fill = c.panel;
    visuals.faint_bg_color = c.panel_alt;
    visuals.extreme_bg_color = c.canvas_backdrop;
    visuals.override_text_color = Some(c.text);
    visuals.selection.bg_fill = c.accent;
    visuals.selection.stroke = Stroke::new(1.0, c.accent_fg);
    visuals.window_stroke = Stroke::new(1.0, c.border);
    visuals.window_rounding = Rounding::same(8.0);
    visuals.menu_rounding = Rounding::same(6.0);

    visuals.widgets.noninteractive.bg_fill = c.panel;
    visuals.widgets.noninteractive.fg_stroke = Stroke::new(1.0, c.text);
    visuals.widgets.noninteractive.bg_stroke = Stroke::new(1.0, c.border);
    visuals.widgets.noninteractive.rounding = Rounding::same(5.0);

    visuals.widgets.inactive.bg_fill = c.panel_alt;
    visuals.widgets.inactive.fg_stroke = Stroke::new(1.0, c.text);
    visuals.widgets.inactive.bg_stroke = Stroke::new(1.0, c.border);
    visuals.widgets.inactive.rounding = Rounding::same(5.0);

    visuals.widgets.hovered.bg_fill = c.accent.linear_multiply(0.32);
    visuals.widgets.hovered.fg_stroke = Stroke::new(1.0, c.text);
    visuals.widgets.hovered.bg_stroke = Stroke::new(1.0, c.accent);
    visuals.widgets.hovered.rounding = Rounding::same(5.0);

    visuals.widgets.active.bg_fill = c.accent;
    visuals.widgets.active.fg_stroke = Stroke::new(1.0, c.accent_fg);
    visuals.widgets.active.bg_stroke = Stroke::new(1.0, c.accent);
    visuals.widgets.active.rounding = Rounding::same(5.0);

    ctx.set_visuals(visuals);
    ctx.set_pixels_per_point(ui_scale.clamp(0.58, 1.50));
}
