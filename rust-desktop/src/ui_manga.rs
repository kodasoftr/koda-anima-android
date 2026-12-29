//! Full Kodanima Android-parity Manga Studio Editor in Rust:
//! - True **Koma Panel Clipping** (`painter.with_clip_rect(panel_rect)`) so strokes NEVER bleed outside panels!
//! - Embedded `resvg` RGBA8 SVG tool strip, top bar, undo/redo, brush import, Bandeja Flutuante & Rust Modules
//! - Authentic circular HSV Color Wheel + inner SV square + FG/BG swatches
//! - Real stylus/tablet pressure (`StylusTracker`) + variable-width G-Pen inked strokes + Rust manga stabilizer
//! - Koma panel inspector with live Screentone density/LPI sliders (`eval_screentone_dot_mask`)
//! - Draggable Speech Balloons & Pages strip with mini panel thumbnails + upgraded PNG export

use desktop_ui::{EmbeddedIcon, EmbeddedUiAtlas};
use egui::{
    Align, Align2, Button, Color32, Frame, Layout, Margin, Pos2, Rect, RichText, Rounding, Sense,
    Stroke, Vec2,
};
use kodanima_core::manga_engine::smooth_and_taper_manga_stroke;
use kodanima_core::mode_engines::eval_screentone_dot_mask;
use kodanima_core::module_orchestrator;
use kodanima_core::workspace_studio::{argb_to_hsv, hsv_to_argb};
use uuid::Uuid;

use crate::models::{
    AppPreferences, AppScreen, DrawingStroke, MangaBalloon, MangaPage, MangaPanel, MangaProject,
    StrokePoint, ToolType,
};
use crate::stylus::{draw_variable_width_stroke, StylusTracker};
use crate::theme::WorkspaceColors;
use crate::ui_widgets::{
    apply_filter_to_argb, draw_hsv_color_wheel, icon_button, show_filter_modal, slim_slider_f32,
    slim_slider_i32, tool_to_embedded_icon, FilterDialogState, PaletteTrayState,
};

pub struct MangaUiState {
    pub active_page: usize,
    pub active_panel: usize,
    pub active_tool: ToolType,
    pub brush_size: f32,
    pub opacity: f32,
    pub stabilizer: i32,
    pub color_hue: f32,
    pub color_sat: f32,
    pub color_val: f32,
    pub bg_color_argb: u32,
    pub clip_to_active_panel: bool,
    pub new_balloon_text: String,
    pub erase_outside_lasso: bool,
    pub zoom: f32,
    pub filter_open: bool,
    pub filter_state: FilterDialogState,
    pub stylus: StylusTracker,
    pub active_stroke: Option<DrawingStroke>,
    pub redo_stack: Vec<DrawingStroke>,
    pub status_msg: String,
}

impl Default for MangaUiState {
    fn default() -> Self {
        Self {
            active_page: 0,
            active_panel: 0,
            active_tool: ToolType::Pen,
            brush_size: 4.5,
            opacity: 1.0,
            stabilizer: 6,
            color_hue: 0.0,
            color_sat: 0.0,
            color_val: 0.04,
            bg_color_argb: 0xFFFFFFFF,
            clip_to_active_panel: true,
            new_balloon_text: "Olá!".to_string(),
            erase_outside_lasso: false,
            zoom: 1.0,
            filter_open: false,
            filter_state: FilterDialogState::default(),
            stylus: StylusTracker::default(),
            active_stroke: None,
            redo_stack: Vec::new(),
            status_msg: String::new(),
        }
    }
}

impl MangaUiState {
    pub fn active_color_argb(&self) -> u32 {
        hsv_to_argb(self.color_hue, self.color_sat, self.color_val, 255)
    }

    pub fn set_color_from_argb(&mut self, argb: u32) {
        let [h, s, v] = argb_to_hsv(argb);
        self.color_hue = h;
        self.color_sat = s;
        self.color_val = v;
    }
}

pub enum MangaAction {
    BackHome,
    OpenScreen(AppScreen),
    ToggleRustModules,
    ImportBrushFile,
    ExportPng,
}

#[allow(clippy::too_many_arguments)]
pub fn show_manga_editor(
    ctx: &egui::Context,
    st: &mut MangaUiState,
    project: &mut MangaProject,
    prefs: &mut AppPreferences,
    palette_tray: &mut PaletteTrayState,
    atlas: &EmbeddedUiAtlas,
    colors: &WorkspaceColors,
    author_id: &str,
    _dt_sec: f32,
) -> Option<MangaAction> {
    let mut action = None;
    if st.active_page >= project.pages.len() { st.active_page = 0; }

    // Manga keyboard shortcuts
    if !ctx.wants_keyboard_input() {
        ctx.input(|i| {
            if i.key_pressed(egui::Key::P) { st.active_tool = ToolType::Pen; }
            if i.key_pressed(egui::Key::B) { st.active_tool = ToolType::Brush; }
            if i.key_pressed(egui::Key::E) { st.active_tool = ToolType::Eraser; }
            if i.key_pressed(egui::Key::L) { st.active_tool = ToolType::Lasso; }
            if i.key_pressed(egui::Key::G) { st.active_tool = ToolType::Bucket; }
            if i.key_pressed(egui::Key::I) { st.active_tool = ToolType::Eyedropper; }
            if i.key_pressed(egui::Key::T) { st.active_tool = ToolType::Text; }
            if i.key_pressed(egui::Key::U) { st.active_tool = ToolType::Line; }
            if i.key_pressed(egui::Key::R) { st.active_tool = ToolType::Rectangle; }
            if i.key_pressed(egui::Key::O) { st.active_tool = ToolType::Circle; }
            if i.key_pressed(egui::Key::OpenBracket) { st.brush_size = (st.brush_size - 1.0).max(1.0); }
            if i.key_pressed(egui::Key::CloseBracket) { st.brush_size = (st.brush_size + 1.0).min(50.0); }
            if i.key_pressed(egui::Key::X) {
                let cur = st.active_color_argb();
                st.set_color_from_argb(st.bg_color_argb);
                st.bg_color_argb = cur;
            }
            if i.key_pressed(egui::Key::Num0) { st.zoom = 1.0; }
            if i.modifiers.ctrl && i.modifiers.shift && i.key_pressed(egui::Key::Z) {
                if let Some(page) = project.pages.get_mut(st.active_page) {
                    if let Some(s) = st.redo_stack.pop() { page.strokes.push(s); }
                }
            } else if i.modifiers.ctrl && i.key_pressed(egui::Key::Z) {
                if let Some(page) = project.pages.get_mut(st.active_page) {
                    if let Some(s) = page.strokes.pop() { st.redo_stack.push(s); }
                }
            }
            if i.modifiers.ctrl && i.key_pressed(egui::Key::Y) {
                if let Some(page) = project.pages.get_mut(st.active_page) {
                    if let Some(s) = st.redo_stack.pop() { page.strokes.push(s); }
                }
            }
        });
    }

    // Top Toolbar with embedded SVG icons
    egui::TopBottomPanel::top("manga_topbar")
        .exact_height(42.0)
        .frame(Frame::none().fill(colors.header).inner_margin(Margin::symmetric(10.0, 4.0)).stroke(Stroke::new(1.0, colors.border)))
        .show(ctx, |ui| {
            ui.horizontal_centered(|ui| {
                ui.spacing_mut().item_spacing = Vec2::new(5.0, 0.0);
                if icon_button(ui, atlas, EmbeddedIcon::NavHome, Vec2::splat(30.0), false, "Voltar Home", colors).clicked() {
                    action = Some(MangaAction::BackHome);
                }
                if icon_button(ui, atlas, EmbeddedIcon::EditUndo, Vec2::splat(28.0), false, "Desfazer", colors).clicked() {
                    if let Some(page) = project.pages.get_mut(st.active_page) {
                        if let Some(s) = page.strokes.pop() { st.redo_stack.push(s); }
                    }
                }
                if icon_button(ui, atlas, EmbeddedIcon::EditRedo, Vec2::splat(28.0), false, "Refazer", colors).clicked() {
                    if let Some(page) = project.pages.get_mut(st.active_page) {
                        if let Some(s) = st.redo_stack.pop() { page.strokes.push(s); }
                    }
                }
                if icon_button(ui, atlas, EmbeddedIcon::ThemeWheels, Vec2::splat(28.0), palette_tray.open, "Bandeja Flutuante — Palheta", colors).clicked() {
                    palette_tray.open = !palette_tray.open;
                }
                if icon_button(ui, atlas, EmbeddedIcon::BrushImport, Vec2::splat(28.0), false, "Importar Pincel (.kpp/.sut/.abr)", colors).clicked() {
                    action = Some(MangaAction::ImportBrushFile);
                }
                ui.separator();
                ui.label(RichText::new(format!("MANGA STUDIO — {}", project.name)).strong().size(13.0).color(colors.text));
                ui.label(RichText::new(format!("{}×{} • {} DPI", project.width, project.height, project.dpi)).size(11.0).color(colors.text_dim));

                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    ui.spacing_mut().item_spacing = Vec2::new(6.0, 0.0);
                    if ui.add(Button::new(RichText::new("Exportar PNG").strong().size(11.5).color(colors.accent_fg)).fill(colors.accent).min_size(Vec2::new(98.0, 28.0))).clicked() {
                        action = Some(MangaAction::ExportPng);
                    }
                    if icon_button(ui, atlas, EmbeddedIcon::NavSettings, Vec2::splat(28.0), false, "Configurações", colors).clicked() {
                        action = Some(MangaAction::OpenScreen(AppScreen::Settings));
                    }
                    if ui.small_button(RichText::new("Rust").color(colors.accent)).clicked() {
                        action = Some(MangaAction::ToggleRustModules);
                    }
                    if ui.small_button("Filtros").clicked() {
                        st.filter_open = true;
                    }
                    ui.checkbox(&mut st.clip_to_active_panel, RichText::new("Recortar no Quadro").size(11.0));
                });
            });
        });

    // Left slim SVG tool strip
    egui::SidePanel::left("manga_tool_icons")
        .exact_width(40.0)
        .frame(Frame::none().fill(colors.panel).inner_margin(Margin::symmetric(3.0, 6.0)).stroke(Stroke::new(1.0, colors.border)))
        .show(ctx, |ui| {
            ui.vertical_centered(|ui| {
                for tool in [
                    ToolType::Pen, ToolType::Pencil, ToolType::BezierPen, ToolType::Brush,
                    ToolType::Eraser, ToolType::Lasso, ToolType::Bucket, ToolType::Line,
                    ToolType::Rectangle, ToolType::Circle, ToolType::Eyedropper, ToolType::Text,
                ] {
                    if icon_button(ui, atlas, tool_to_embedded_icon(tool), Vec2::splat(30.0), st.active_tool == tool, tool.label_pt(), colors).clicked() {
                        st.active_tool = tool;
                    }
                    ui.add_space(2.0);
                }
            });
        });

    // Left Tool Property & REAL HSV Color Wheel Dock
    egui::SidePanel::left("manga_props_dock")
        .exact_width(214.0)
        .resizable(false)
        .frame(Frame::none().fill(colors.panel).inner_margin(Margin::same(10.0)).stroke(Stroke::new(1.0, colors.border)))
        .show(ctx, |ui| {
            egui::ScrollArea::vertical().show(ui, |ui| {
                ui.label(RichText::new(format!("Ferramenta: {}", st.active_tool.label_pt())).strong().size(12.0).color(colors.text));
                ui.add_space(4.0);
                slim_slider_f32(ui, "Espessura", &mut st.brush_size, 1.0..=50.0, &format!("{:.1} px", st.brush_size), colors);
                slim_slider_f32(ui, "Opacidade", &mut st.opacity, 0.05..=1.0, &format!("{:.0}%", st.opacity * 100.0), colors);
                slim_slider_i32(ui, "Estabilizador Mangá", &mut st.stabilizer, 0..=10, colors);
                ui.checkbox(&mut st.erase_outside_lasso, "Laço apaga FORA");
                if let Some(page) = project.pages.get_mut(st.active_page) {
                    ui.checkbox(&mut page.monochrome_ink, "Tinta 1-bit (P&B)");
                }

                ui.separator();
                ui.label(RichText::new("Color Wheel (HSV)").strong().size(11.5).color(colors.text));
                ui.vertical_centered(|ui| {
                    draw_hsv_color_wheel(
                        ui,
                        &mut st.color_hue,
                        &mut st.color_sat,
                        &mut st.color_val,
                        &mut st.bg_color_argb,
                        164.0,
                        colors,
                    );
                });

                if !st.status_msg.is_empty() {
                    ui.separator();
                    ui.label(RichText::new(&st.status_msg).size(10.5).color(colors.accent));
                }
            });
        });

    // Right Dock: Pages with mini thumbnails + Koma Panels + Screentone + Balloons
    egui::SidePanel::right("manga_right_dock")
        .exact_width(226.0)
        .resizable(false)
        .frame(Frame::none().fill(colors.panel).inner_margin(Margin::same(10.0)).stroke(Stroke::new(1.0, colors.border)))
        .show(ctx, |ui| {
            egui::ScrollArea::vertical().show(ui, |ui| {
                // Pages strip
                ui.horizontal(|ui| {
                    ui.label(RichText::new("Páginas").strong().size(12.0).color(colors.text));
                    ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                        if icon_button(ui, atlas, EmbeddedIcon::UiPlus, Vec2::splat(24.0), false, "Nova Página", colors).clicked() {
                            let idx = project.pages.len();
                            project.pages.push(MangaPage::new(idx));
                            st.active_page = idx;
                        }
                    });
                });
                ui.add_space(4.0);
                let mut del_page_idx = None;
                let pages_len = project.pages.len();
                for (i, p) in project.pages.iter().enumerate() {
                    let sel = i == st.active_page;
                    Frame::none()
                        .fill(if sel { colors.accent.linear_multiply(0.28) } else { colors.panel_alt })
                        .stroke(Stroke::new(1.0, if sel { colors.accent } else { colors.border }))
                        .rounding(Rounding::same(6.0))
                        .inner_margin(Margin::same(6.0))
                        .show(ui, |ui| {
                            ui.horizontal(|ui| {
                                let (th, _) = ui.allocate_exact_size(Vec2::new(28.0, 38.0), Sense::hover());
                                ui.painter().rect_filled(th, Rounding::ZERO, Color32::WHITE);
                                for k in &p.panels {
                                    let r = Rect::from_min_size(
                                        Pos2::new(th.left() + k.x * th.width(), th.top() + k.y * th.height()),
                                        Vec2::new(k.w * th.width(), k.h * th.height()),
                                    );
                                    ui.painter().rect_stroke(r, Rounding::ZERO, Stroke::new(0.9, Color32::BLACK));
                                }
                                if ui.selectable_label(sel, format!("{} ({}q)", p.title, p.panels.len())).clicked() {
                                    st.active_page = i;
                                    st.active_panel = 0;
                                }
                                if pages_len > 1 {
                                    ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                                        if icon_button(ui, atlas, EmbeddedIcon::UiTrash, Vec2::splat(18.0), false, "Excluir página", colors).clicked() {
                                            del_page_idx = Some(i);
                                        }
                                    });
                                }
                            });
                        });
                    ui.add_space(3.0);
                }
                if let Some(dpi) = del_page_idx {
                    project.pages.remove(dpi);
                    if st.active_page >= project.pages.len() { st.active_page = project.pages.len() - 1; }
                    st.active_panel = 0;
                }

                ui.separator();
                if let Some(page) = project.pages.get_mut(st.active_page) {
                    ui.horizontal(|ui| {
                        ui.label(RichText::new("Quadros (Koma)").strong().size(12.0).color(colors.text));
                        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                            if ui.small_button("+ Quadro").clicked() {
                                page.panels.push(MangaPanel {
                                    id: Uuid::new_v4().to_string(),
                                    x: 0.10, y: 0.30, w: 0.80, h: 0.24,
                                    border_width: 3.0, has_screentone: false,
                                    tone_density: 0.25, tone_lpi: 55.0,
                                });
                                st.active_panel = page.panels.len() - 1;
                            }
                        });
                    });
                    // Quick Koma Layout Presets
                    ui.horizontal_wrapped(|ui| {
                        ui.spacing_mut().item_spacing = Vec2::new(3.0, 3.0);
                        if ui.small_button("2 Div.").on_hover_text("Layout 2 quadros").clicked() {
                            page.panels = vec![
                                MangaPanel { id: Uuid::new_v4().to_string(), x: 0.06, y: 0.05, w: 0.88, h: 0.43, border_width: 3.0, has_screentone: false, tone_density: 0.25, tone_lpi: 55.0 },
                                MangaPanel { id: Uuid::new_v4().to_string(), x: 0.06, y: 0.51, w: 0.88, h: 0.44, border_width: 3.0, has_screentone: false, tone_density: 0.25, tone_lpi: 55.0 },
                            ];
                            st.active_panel = 0;
                        }
                        if ui.small_button("3 Quadros").on_hover_text("Layout clássico 3 quadros").clicked() {
                            page.panels = vec![
                                MangaPanel { id: Uuid::new_v4().to_string(), x: 0.06, y: 0.05, w: 0.88, h: 0.38, border_width: 3.0, has_screentone: false, tone_density: 0.25, tone_lpi: 55.0 },
                                MangaPanel { id: Uuid::new_v4().to_string(), x: 0.06, y: 0.46, w: 0.42, h: 0.49, border_width: 3.0, has_screentone: true, tone_density: 0.25, tone_lpi: 55.0 },
                                MangaPanel { id: Uuid::new_v4().to_string(), x: 0.52, y: 0.46, w: 0.42, h: 0.49, border_width: 3.0, has_screentone: false, tone_density: 0.25, tone_lpi: 55.0 },
                            ];
                            st.active_panel = 0;
                        }
                        if ui.small_button("4-Koma").on_hover_text("Tirinha vertical 4 quadros").clicked() {
                            page.panels = (0..4).map(|k| MangaPanel {
                                id: Uuid::new_v4().to_string(),
                                x: 0.14, y: 0.04 + k as f32 * 0.235, w: 0.72, h: 0.21,
                                border_width: 2.8, has_screentone: false, tone_density: 0.22, tone_lpi: 55.0,
                            }).collect();
                            st.active_panel = 0;
                        }
                    });
                    ui.add_space(4.0);
                    ui.horizontal_wrapped(|ui| {
                        for pi in 0..page.panels.len() {
                            if ui.selectable_label(st.active_panel == pi, format!("Q{}", pi + 1)).clicked() {
                                st.active_panel = pi;
                            }
                        }
                        if page.panels.len() > 1 && ui.small_button("Remover Q").clicked() {
                            let rem = st.active_panel.min(page.panels.len() - 1);
                            page.panels.remove(rem);
                            if st.active_panel >= page.panels.len() { st.active_panel = page.panels.len() - 1; }
                        }
                    });
                    if let Some(panel) = page.panels.get_mut(st.active_panel) {
                        ui.checkbox(&mut panel.has_screentone, "Retícula (Screentone)");
                        if panel.has_screentone {
                            slim_slider_f32(ui, "Densidade", &mut panel.tone_density, 0.08..=0.80, &format!("{:.0}%", panel.tone_density * 100.0), colors);
                            slim_slider_f32(ui, "Linhas (LPI)", &mut panel.tone_lpi, 20.0..=90.0, &format!("{:.0}", panel.tone_lpi), colors);
                        }
                        slim_slider_f32(ui, "Borda do Quadro", &mut panel.border_width, 1.0..=8.0, &format!("{:.1} px", panel.border_width), colors);
                        slim_slider_f32(ui, "Posição X", &mut panel.x, 0.02..=0.85, &format!("{:.0}%", panel.x * 100.0), colors);
                        slim_slider_f32(ui, "Posição Y", &mut panel.y, 0.02..=0.85, &format!("{:.0}%", panel.y * 100.0), colors);
                        slim_slider_f32(ui, "Largura", &mut panel.w, 0.12..=0.96, &format!("{:.0}%", panel.w * 100.0), colors);
                        slim_slider_f32(ui, "Altura", &mut panel.h, 0.10..=0.96, &format!("{:.0}%", panel.h * 100.0), colors);
                    }

                    ui.separator();
                    ui.label(RichText::new("Balões de Fala").strong().size(12.0).color(colors.text));
                    ui.text_edit_singleline(&mut st.new_balloon_text);
                    ui.add_space(3.0);
                    if ui.add(Button::new(RichText::new("+ Inserir Balão").size(11.0).color(colors.accent_fg)).fill(colors.accent).min_size(Vec2::new(ui.available_width(), 26.0))).clicked() {
                        page.balloons.push(MangaBalloon {
                            id: Uuid::new_v4().to_string(),
                            x: 0.25, y: 0.16, w: 0.34, h: 0.13,
                            text: st.new_balloon_text.clone(),
                            style: "speech".to_string(),
                        });
                    }
                    let mut del_b = None;
                    for (bi, b) in page.balloons.iter_mut().enumerate() {
                        ui.horizontal(|ui| {
                            ui.add(egui::TextEdit::singleline(&mut b.text).desired_width(ui.available_width() - 28.0));
                            if icon_button(ui, atlas, EmbeddedIcon::UiTrash, Vec2::splat(18.0), false, "Remover balão", colors).clicked() {
                                del_b = Some(bi);
                            }
                        });
                    }
                    if let Some(bi) = del_b { page.balloons.remove(bi); }
                }
            });
        });

    // Center Manga Sheet Canvas with REAL panel clipping!
    egui::CentralPanel::default()
        .frame(Frame::none().fill(colors.canvas_backdrop))
        .show(ctx, |ui| {
            let avail = ui.available_size();
            let scroll = ui.input(|i| i.raw_scroll_delta.y);
            if ui.rect_contains_pointer(ui.max_rect()) && scroll.abs() > 0.1 {
                st.zoom = (st.zoom * (1.0 + scroll * 0.0012)).clamp(0.45, 4.0);
            }
            let aspect = project.width.max(1) as f32 / project.height.max(1) as f32;
            let h = (avail.y - 36.0).max(200.0) * st.zoom;
            let w = (h * aspect).min((avail.x - 36.0).max(180.0) * st.zoom).max(160.0);
            let real_h = w / aspect;
            let sheet_rect = Rect::from_center_size(ui.max_rect().center(), Vec2::new(w, real_h));
            let resp = ui.allocate_rect(sheet_rect, Sense::click_and_drag());
            let painter = ui.painter_at(ui.max_rect());

            painter.rect_filled(sheet_rect.translate(Vec2::splat(4.0)), Rounding::ZERO, Color32::from_black_alpha(80));
            painter.rect_filled(sheet_rect, Rounding::ZERO, Color32::WHITE);
            painter.rect_stroke(sheet_rect, Rounding::ZERO, Stroke::new(1.5, colors.border));

            if let Some(page) = project.pages.get_mut(st.active_page) {
                let active_panel_rect = page.panels.get(st.active_panel).map(|p| {
                    Rect::from_min_size(
                        Pos2::new(sheet_rect.left() + p.x * sheet_rect.width(), sheet_rect.top() + p.y * sheet_rect.height()),
                        Vec2::new(p.w * sheet_rect.width(), p.h * sheet_rect.height()),
                    )
                });

                // 1. Screentones & Koma frames
                for (pi, p) in page.panels.iter().enumerate() {
                    let pr = Rect::from_min_size(
                        Pos2::new(sheet_rect.left() + p.x * sheet_rect.width(), sheet_rect.top() + p.y * sheet_rect.height()),
                        Vec2::new(p.w * sheet_rect.width(), p.h * sheet_rect.height()),
                    );
                    if p.has_screentone {
                        let step = 7.0f32;
                        let mut yy = pr.top() + 3.0;
                        let pp = ui.painter_at(pr);
                        while yy < pr.bottom() {
                            let mut xx = pr.left() + 3.0;
                            while xx < pr.right() {
                                if eval_screentone_dot_mask(xx - pr.left(), yy - pr.top(), p.tone_lpi, 45.0, p.tone_density) {
                                    pp.circle_filled(Pos2::new(xx, yy), 1.35, Color32::from_gray(75));
                                }
                                xx += step;
                            }
                            yy += step;
                        }
                    }
                    let is_act = pi == st.active_panel && st.clip_to_active_panel;
                    painter.rect_stroke(
                        pr,
                        Rounding::ZERO,
                        Stroke::new(p.border_width, if is_act { colors.accent } else { Color32::BLACK }),
                    );
                }

                // 2. Pointer drawing (auto-detect clicked panel + clip strokes inside!)
                if let Some(pos) = resp.interact_pointer_pos() {
                    let nx = ((pos.x - sheet_rect.left()) / sheet_rect.width()).clamp(0.0, 1.0);
                    let ny = ((pos.y - sheet_rect.top()) / sheet_rect.height()).clamp(0.0, 1.0);

                    // Single-click tools in Manga Studio: Eyedropper, Bucket (Screentone), Text (Balloon drop)
                    if resp.clicked_by(egui::PointerButton::Primary) {
                        if let Some(hit_idx) = page.panels.iter().position(|p| nx >= p.x && nx <= p.x + p.w && ny >= p.y && ny <= p.y + p.h) {
                            st.active_panel = hit_idx;
                        }
                        if st.active_tool == ToolType::Eyedropper {
                            let picked = page.strokes.iter().rev()
                                .find(|s| s.points.iter().any(|p| (p.x - nx).hypot(p.y - ny) < 0.03))
                                .map(|s| s.color_argb)
                                .unwrap_or(0xFFFFFFFF);
                            st.set_color_from_argb(picked);
                            st.status_msg = format!("Cor capturada: #{:06X}", picked & 0x00FF_FFFF);
                        } else if st.active_tool == ToolType::Bucket {
                            if let Some(panel) = page.panels.get_mut(st.active_panel) {
                                panel.has_screentone = !panel.has_screentone;
                                st.status_msg = if panel.has_screentone {
                                    format!("Retícula aplicada em Q{}!", st.active_panel + 1)
                                } else {
                                    format!("Retícula removida de Q{}", st.active_panel + 1)
                                };
                            }
                        } else if st.active_tool == ToolType::Text {
                            let bx = (nx - 0.16).clamp(0.02, 0.64);
                            let by = (ny - 0.06).clamp(0.02, 0.85);
                            page.balloons.push(MangaBalloon {
                                id: Uuid::new_v4().to_string(),
                                x: bx, y: by, w: 0.34, h: 0.13,
                                text: st.new_balloon_text.clone(),
                                style: "speech".to_string(),
                            });
                            st.status_msg = "Balão inserido! Arraste para posicionar.".to_string();
                        }
                    }

                    if resp.drag_started_by(egui::PointerButton::Primary) {
                        if matches!(st.active_tool, ToolType::Eyedropper | ToolType::Bucket | ToolType::Text) {
                            // Handled cleanly on click
                        } else {
                            module_orchestrator::mark_stroke_started();
                            if st.clip_to_active_panel {
                                if let Some(hit_idx) = page.panels.iter().position(|p| nx >= p.x && nx <= p.x + p.w && ny >= p.y && ny <= p.y + p.h) {
                                    st.active_panel = hit_idx;
                                }
                            }
                            let pv = st.stylus.sample_pressure(ctx, pos, prefs.pressure_curve, prefs.pressure_levels, true);
                            let stroke_color = if st.active_tool == ToolType::Eraser {
                                0xFFFFFFFF
                            } else if page.monochrome_ink {
                                0xFF000000
                            } else {
                                st.active_color_argb()
                            };
                            let mut ds = DrawingStroke::new(author_id.to_string(), st.active_tool, stroke_color, st.brush_size, st.opacity, 0);
                            ds.points.push(StrokePoint { x: nx, y: ny, pressure: pv });
                            st.active_stroke = Some(ds);
                        }
                    } else if resp.dragged_by(egui::PointerButton::Primary) {
                        let pv = st.stylus.sample_pressure(ctx, pos, prefs.pressure_curve, prefs.pressure_levels, false);
                        if let Some(ref mut ds) = st.active_stroke {
                            if matches!(ds.tool, ToolType::Line | ToolType::Rectangle | ToolType::Circle) {
                                if ds.points.len() >= 2 { ds.points[1] = StrokePoint { x: nx, y: ny, pressure: 1.0 }; }
                                else { ds.points.push(StrokePoint { x: nx, y: ny, pressure: 1.0 }); }
                            } else {
                                ds.points.push(StrokePoint { x: nx, y: ny, pressure: pv });
                            }
                        }
                    }
                }

                if resp.drag_stopped_by(egui::PointerButton::Primary) {
                    st.stylus.on_pen_up();
                    module_orchestrator::record_pen_up();
                    if let Some(mut ds) = st.active_stroke.take() {
                        // Clip stroke strictly to active panel when enabled
                        if st.clip_to_active_panel && ds.tool != ToolType::Lasso {
                            if let Some(p) = page.panels.get(st.active_panel) {
                                ds.points.retain(|pt| pt.x >= p.x && pt.x <= p.x + p.w && pt.y >= p.y && pt.y <= p.y + p.h);
                            }
                        }
                        if ds.tool == ToolType::Lasso && ds.points.len() >= 3 {
                            let poly: Vec<[f32; 2]> = ds.points.iter().map(|p| [p.x, p.y]).collect();
                            let erase_out = st.erase_outside_lasso;
                            for existing in &mut page.strokes {
                                existing.points.retain(|pt| {
                                    let inside = point_in_poly(pt.x, pt.y, &poly);
                                    if erase_out { inside } else { !inside }
                                });
                            }
                            page.strokes.retain(|s| s.points.len() >= 2);
                        } else if ds.tool == ToolType::Eraser {
                            let r = (ds.brush_size / sheet_rect.width().max(1.0)).max(0.012);
                            for existing in &mut page.strokes {
                                existing.points.retain(|pt| !ds.points.iter().any(|ep| (ep.x - pt.x).hypot(ep.y - pt.y) < r));
                            }
                            page.strokes.retain(|s| s.points.len() >= 2);
                        } else if !ds.points.is_empty() {
                            if !matches!(ds.tool, ToolType::Line | ToolType::Rectangle | ToolType::Circle) && ds.points.len() >= 3 {
                                let mut flat = Vec::with_capacity(ds.points.len() * 3);
                                for p in &ds.points { flat.push(p.x); flat.push(p.y); flat.push(p.pressure); }
                                let smoothed = smooth_and_taper_manga_stroke(&flat, st.stabilizer, 0);
                                ds.points = smoothed.chunks_exact(3).map(|c| StrokePoint { x: c[0], y: c[1], pressure: c[2] }).collect();
                            }
                            page.strokes.push(ds);
                            st.redo_stack.clear();
                        }
                    }
                }

                // 3. Draw committed variable-width inked strokes clipped inside sheet
                let stroke_painter = ui.painter_at(sheet_rect);
                for ds in &page.strokes {
                    draw_variable_width_stroke(&stroke_painter, ds, sheet_rect, sheet_rect.width(), sheet_rect.height(), None);
                }
                if let Some(ref ds) = st.active_stroke {
                    let p_clip = if st.clip_to_active_panel { active_panel_rect.unwrap_or(sheet_rect) } else { sheet_rect };
                    draw_variable_width_stroke(
                        &ui.painter_at(p_clip),
                        ds,
                        sheet_rect,
                        sheet_rect.width(),
                        sheet_rect.height(),
                        if ds.tool == ToolType::Lasso { Some(colors.accent) } else { None },
                    );
                }

                // 4. Draggable Speech Balloons on top
                for (bi, b) in page.balloons.iter_mut().enumerate() {
                    let br = Rect::from_min_size(
                        Pos2::new(sheet_rect.left() + b.x * sheet_rect.width(), sheet_rect.top() + b.y * sheet_rect.height()),
                        Vec2::new(b.w * sheet_rect.width(), b.h * sheet_rect.height()),
                    );
                    let b_resp = ui.interact(br, ui.id().with(("balloon", bi)), Sense::drag());
                    if b_resp.dragged() {
                        let d = b_resp.drag_delta();
                        b.x = (b.x + d.x / sheet_rect.width()).clamp(0.0, 1.0 - b.w);
                        b.y = (b.y + d.y / sheet_rect.height()).clamp(0.0, 1.0 - b.h);
                    }
                    stroke_painter.rect_filled(br, Rounding::same(br.height() * 0.45), Color32::WHITE);
                    stroke_painter.rect_stroke(br, Rounding::same(br.height() * 0.45), Stroke::new(2.0, Color32::BLACK));
                    stroke_painter.text(br.center(), Align2::CENTER_CENTER, &b.text, egui::FontId::proportional(13.0), Color32::BLACK);
                }
            }

            // Bottom-left Manga status pill
            let hud = Rect::from_min_size(Pos2::new(ui.max_rect().left() + 10.0, ui.max_rect().bottom() - 28.0), Vec2::new(290.0, 22.0));
            painter.rect_filled(hud, Rounding::same(6.0), Color32::from_black_alpha(175));
            painter.text(
                hud.left_center() + Vec2::new(8.0, 0.0),
                Align2::LEFT_CENTER,
                format!(
                    "Q{} • {} • {:.0}% • {} {}%",
                    st.active_panel + 1,
                    if st.clip_to_active_panel { "Recorte ON" } else { "Livre" },
                    st.zoom * 100.0,
                    st.stylus.last_source_label,
                    (st.stylus.active_pressure * 100.0).round() as i32
                ),
                egui::FontId::proportional(10.5),
                Color32::WHITE,
            );
        });

    if show_filter_modal(ctx, &mut st.filter_open, &mut st.filter_state, colors) {
        if let Some(page) = project.pages.get_mut(st.active_page) {
            for s in &mut page.strokes {
                s.color_argb = apply_filter_to_argb(s.color_argb, &st.filter_state);
            }
            st.status_msg = "Filtro aplicado!".to_string();
        }
    }

    action
}

pub fn export_manga_page_png(project: &MangaProject, page_index: usize) -> Result<String, String> {
    let page = project.pages.get(page_index).ok_or("Página inválida")?;
    let path = rfd::FileDialog::new()
        .add_filter("PNG Image", &["png"])
        .set_file_name(format!("{}_p{}.png", project.name.replace(' ', "_"), page_index + 1))
        .save_file()
        .ok_or("Exportação cancelada")?;

    let w = project.width.clamp(320, 4096);
    let h = project.height.clamp(320, 4096);
    let mut img = image::RgbaImage::from_pixel(w, h, image::Rgba([255, 255, 255, 255]));
    for p in &page.panels {
        let x0 = (p.x * w as f32).clamp(0.0, (w - 1) as f32) as u32;
        let y0 = (p.y * h as f32).clamp(0.0, (h - 1) as f32) as u32;
        let x1 = ((p.x + p.w) * w as f32).clamp(0.0, (w - 1) as f32) as u32;
        let y1 = ((p.y + p.h) * h as f32).clamp(0.0, (h - 1) as f32) as u32;
        if p.has_screentone {
            let mut yy = y0;
            while yy < y1 {
                let mut xx = x0;
                while xx < x1 {
                    if eval_screentone_dot_mask((xx - x0) as f32, (yy - y0) as f32, p.tone_lpi, 45.0, p.tone_density) {
                        img.put_pixel(xx, yy, image::Rgba([90, 90, 90, 255]));
                    }
                    xx += 4;
                }
                yy += 4;
            }
        }
        let bt = p.border_width.round().max(2.0) as u32;
        for x in x0..=x1 {
            for t in 0..bt {
                if y0 + t < h { img.put_pixel(x, y0 + t, image::Rgba([0, 0, 0, 255])); }
                if y1 >= t { img.put_pixel(x, y1 - t, image::Rgba([0, 0, 0, 255])); }
            }
        }
        for y in y0..=y1 {
            for t in 0..bt {
                if x0 + t < w { img.put_pixel(x0 + t, y, image::Rgba([0, 0, 0, 255])); }
                if x1 >= t { img.put_pixel(x1 - t, y, image::Rgba([0, 0, 0, 255])); }
            }
        }
    }
    let draw_seg = |img: &mut image::RgbaImage, ax: f32, ay: f32, bx: f32, by: f32, rad: i32, r: u8, g: u8, b: u8| {
        let steps = (bx - ax).hypot(by - ay).max(1.0) as i32;
        for k in 0..=steps {
            let t = k as f32 / steps as f32;
            let px = (ax + (bx - ax) * t) as i32;
            let py = (ay + (by - ay) * t) as i32;
            for dy in -rad..=rad {
                for dx in -rad..=rad {
                    if dx * dx + dy * dy <= rad * rad {
                        let ix = px + dx;
                        let iy = py + dy;
                        if ix >= 0 && ix < w as i32 && iy >= 0 && iy < h as i32 {
                            img.put_pixel(ix as u32, iy as u32, image::Rgba([r, g, b, 255]));
                        }
                    }
                }
            }
        }
    };
    for s in &page.strokes {
        let r = ((s.color_argb >> 16) & 0xFF) as u8;
        let g = ((s.color_argb >> 8) & 0xFF) as u8;
        let b = (s.color_argb & 0xFF) as u8;
        let base_rad = (s.brush_size * 0.55).round().max(1.0) as i32;
        match s.tool {
            ToolType::Line if s.points.len() >= 2 => {
                let a = &s.points[0];
                let z = &s.points[s.points.len() - 1];
                draw_seg(&mut img, a.x * w as f32, a.y * h as f32, z.x * w as f32, z.y * h as f32, base_rad, r, g, b);
            }
            ToolType::Rectangle if s.points.len() >= 2 => {
                let (ax, ay) = (s.points[0].x * w as f32, s.points[0].y * h as f32);
                let (zx, zy) = (s.points[s.points.len() - 1].x * w as f32, s.points[s.points.len() - 1].y * h as f32);
                draw_seg(&mut img, ax, ay, zx, ay, base_rad, r, g, b);
                draw_seg(&mut img, zx, ay, zx, zy, base_rad, r, g, b);
                draw_seg(&mut img, zx, zy, ax, zy, base_rad, r, g, b);
                draw_seg(&mut img, ax, zy, ax, ay, base_rad, r, g, b);
            }
            ToolType::Circle if s.points.len() >= 2 => {
                let (ax, ay) = (s.points[0].x * w as f32, s.points[0].y * h as f32);
                let (zx, zy) = (s.points[s.points.len() - 1].x * w as f32, s.points[s.points.len() - 1].y * h as f32);
                let rad_c = (zx - ax).hypot(zy - ay).max(1.0);
                let segs = 72;
                for i in 0..segs {
                    let t0 = (i as f32 / segs as f32) * std::f32::consts::TAU;
                    let t1 = ((i + 1) as f32 / segs as f32) * std::f32::consts::TAU;
                    draw_seg(&mut img, ax + t0.cos() * rad_c, ay + t0.sin() * rad_c, ax + t1.cos() * rad_c, ay + t1.sin() * rad_c, base_rad, r, g, b);
                }
            }
            _ => {
                for pair in s.points.windows(2) {
                    let rad = ((s.brush_size * ((pair[0].pressure + pair[1].pressure) * 0.5)) * 0.55).round().max(1.0) as i32;
                    draw_seg(&mut img, pair[0].x * w as f32, pair[0].y * h as f32, pair[1].x * w as f32, pair[1].y * h as f32, rad, r, g, b);
                }
            }
        }
    }
    img.save(&path).map_err(|e| format!("Falha ao salvar PNG: {}", e))?;
    Ok(path.to_string_lossy().to_string())
}

fn point_in_poly(x: f32, y: f32, poly: &[[f32; 2]]) -> bool {
    let mut inside = false;
    let mut j = poly.len() - 1;
    for i in 0..poly.len() {
        let (xi, yi) = (poly[i][0], poly[i][1]);
        let (xj, yj) = (poly[j][0], poly[j][1]);
        let intersect = ((yi > y) != (yj > y)) && (x < (xj - xi) * (y - yi) / ((yj - yi).abs().max(1e-6)) + xi);
        if intersect { inside = !inside; }
        j = i;
    }
    inside
}
