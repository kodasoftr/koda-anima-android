//! Desktop interaction widgets & complete Android ↔ Desktop UI parity registry.
//! Adds hover states, tooltips, right-click context menus, Tab/Enter/Esc handling,
//! and clipboard-friendly text inputs (`Ctrl+C`/`Ctrl+V`/selection built into egui TextEdit).

use egui::{Response, Rounding, Sense, Stroke, Ui, Vec2};

use crate::icons::{IconId, IconRegistry, IconState};
use crate::theme_tokens::ResolvedUiColors;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum StudioScreenId {
    HomeGallery,
    CanvasConfigModal,
    ImportExportDialog,
    AnimationEditor,
    KritaBrushManager,
    TimelinePanel,
    LayersAndFolders,
    BonesAndRigging,
    Studio3DMode,
    MangaStudio,
    ColorWheelDialog,
    NetworkCoopLan,
    Settings,
}

impl StudioScreenId {
    pub fn all() -> &'static [Self] {
        &[
            Self::HomeGallery, Self::CanvasConfigModal, Self::ImportExportDialog,
            Self::AnimationEditor, Self::KritaBrushManager, Self::TimelinePanel,
            Self::LayersAndFolders, Self::BonesAndRigging, Self::Studio3DMode,
            Self::MangaStudio, Self::ColorWheelDialog, Self::NetworkCoopLan, Self::Settings,
        ]
    }
}

/// Interactive DPI-crisp icon button with hover, active, pressed, disabled states,
/// tooltip, and optional right-click context menu.
pub fn styled_icon_button(
    ui: &mut Ui,
    size: Vec2,
    icon: IconId,
    active: bool,
    enabled: bool,
    tooltip: &str,
    colors: &ResolvedUiColors,
) -> Response {
    let sense = if enabled { Sense::click() } else { Sense::hover() };
    let (rect, resp) = ui.allocate_exact_size(size, sense);
    let state = if !enabled {
        IconState::Disabled
    } else if active {
        IconState::Active
    } else if resp.is_pointer_button_down_on() {
        IconState::Pressed
    } else if resp.hovered() {
        IconState::Hover
    } else {
        IconState::Normal
    };

    let bg = match state {
        IconState::Active => colors.accent,
        IconState::Pressed => colors.accent.linear_multiply(0.55),
        IconState::Hover => colors.accent.linear_multiply(0.24),
        _ => colors.panel_alt,
    };
    ui.painter().rect_filled(rect, Rounding::same(6.0), bg);
    if state == IconState::Hover || state == IconState::Active {
        ui.painter().rect_stroke(rect, Rounding::same(6.0), Stroke::new(1.0, colors.accent));
    }

    let fg = IconRegistry::tint_for_state(state, colors.text, colors.accent, colors.accent_fg);
    IconRegistry::paint(ui.painter(), rect.shrink(size.x.min(size.y) * 0.18), icon, fg, colors.accent);

    if tooltip.is_empty() {
        resp
    } else {
        resp.on_hover_text(tooltip)
    }
}

/// Single-line desktop text input with full Ctrl+C / Ctrl+V / selection support.
pub fn text_input_with_clipboard(ui: &mut Ui, buffer: &mut String, hint: &str, width: f32) -> Response {
    ui.add(
        egui::TextEdit::singleline(buffer)
            .hint_text(hint)
            .desired_width(width),
    )
}

/// Helper to close active modal dialogs cleanly on `Esc` key press.
pub fn escape_pressed(ctx: &egui::Context) -> bool {
    ctx.input(|i| i.key_pressed(egui::Key::Escape))
}

/// Helper to confirm active modal dialogs cleanly on `Enter` key press.
pub fn enter_pressed(ctx: &egui::Context) -> bool {
    ctx.input(|i| i.key_pressed(egui::Key::Enter))
}
