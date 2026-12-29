//! Polished Rust transcription of Android `HomeScreen.kt`:
//! - Fixes the `egui::Grid` horizontal text-overlap bug completely (strict vertical card layout inside flex rows!)
//! - Crisp embedded `resvg` RGBA8 SVG icons (`EmbeddedUiAtlas`) — zero broken emojis
//! - Real Kodanima PNG logo, live Rust Modules badge, Bandeja Flutuante (3-Wheels Palette), LAN/Online active CTA
//! - Smooth animated hover borders & floating rounded-square Create/Import buttons

use desktop_ui::{EmbeddedIcon, EmbeddedUiAtlas};
use egui::{
    Align, Align2, Button, Color32, Frame, Layout, Margin, Pos2, Rect, RichText, Rounding, Sense,
    Shape, Stroke, Vec2,
};
use kodanima_core::i18n::{build_catalog_for, SupportedLang};
use kodanima_core::module_orchestrator;

use crate::icons::{draw_paper_create_icon, draw_papers_import_icon, draw_three_wheels_icon};
use crate::models::{AnimationProject, AppScreen, MangaProject};
use crate::theme::{argb_to_color32, WorkspaceColors};
use crate::ui_widgets::icon_button;

pub enum HomeAction {
    OpenAnimation(usize),
    OpenManga(usize),
    DuplicateAnimation(usize),
    DeleteAnimation(usize),
    DuplicateManga(usize),
    DeleteManga(usize),
    CreateAnimation { name: String, width: u32, height: u32, fps: u32 },
    CreateManga { name: String },
    ImportProjectFile,
    Navigate(AppScreen),
    ToggleThreeWheels,
    TogglePaletteTray,
    ToggleRustModules,
}

pub struct HomeUiState {
    pub active_tab: usize, // 0 = Animação 2D, 1 = Manga Studio
    pub show_new_modal: bool,
    pub show_about_modal: bool,
    pub new_name: String,
    pub new_width: u32,
    pub new_height: u32,
    pub new_fps_text: String,
    pub anim_t: f32,
}

impl Default for HomeUiState {
    fn default() -> Self {
        Self {
            active_tab: 0,
            show_new_modal: false,
            show_about_modal: false,
            new_name: "Animação 2".to_string(),
            new_width: 1280,
            new_height: 720,
            new_fps_text: "24".to_string(),
            anim_t: 0.0,
        }
    }
}

pub fn show_home(
    ctx: &egui::Context,
    ui_state: &mut HomeUiState,
    atlas: &EmbeddedUiAtlas,
    colors: &WorkspaceColors,
    lang_code: &str,
    anim_projects: &[AnimationProject],
    manga_projects: &[MangaProject],
    backend_label: &str,
    lan_ip: &str,
    is_coop_active: bool,
    peer_count: usize,
    dt_sec: f32,
) -> Option<HomeAction> {
    let mut action = None;
    let cat = build_catalog_for(SupportedLang::from_locale_tag(lang_code));
    let is_pt = lang_code.starts_with("pt");

    if ui_state.anim_t < 1.0 {
        ui_state.anim_t = (ui_state.anim_t + dt_sec * 3.8).min(1.0);
        ctx.request_repaint();
    }
    let fade = 1.0 - (1.0 - ui_state.anim_t).powi(3);
    let mod_snap = module_orchestrator::get_snapshot();
    let active_mods = mod_snap.modules.iter().filter(|m| m.enabled).count();

    // Top Header
    egui::TopBottomPanel::top("home_header")
        .exact_height(64.0)
        .frame(
            Frame::none()
                .fill(colors.header)
                .inner_margin(Margin::symmetric(18.0, 10.0))
                .stroke(Stroke::new(1.0, colors.border)),
        )
        .show(ctx, |ui| {
            ui.horizontal_centered(|ui| {
                let (logo_rect, logo_resp) = ui.allocate_exact_size(Vec2::splat(42.0), Sense::click());
                atlas.draw_logo(ui, logo_rect, colors.accent, colors.accent_fg);
                if logo_resp.on_hover_text("Sobre o Kodanima 2D Studio").clicked() {
                    ui_state.show_about_modal = true;
                }
                ui.add_space(10.0);
                ui.vertical(|ui| {
                    ui.label(RichText::new("Kodanima").size(19.5).strong().color(colors.text));
                    ui.label(
                        RichText::new(format!("{} • {} • Rust Native", cat.app_subtitle, backend_label))
                            .size(11.0)
                            .color(colors.text_dim),
                    );
                });

                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    ui.spacing_mut().item_spacing = Vec2::new(8.0, 0.0);

                    if icon_button(
                        ui,
                        atlas,
                        EmbeddedIcon::NavSettings,
                        Vec2::splat(40.0),
                        false,
                        cat.settings,
                        colors,
                    )
                    .clicked()
                    {
                        action = Some(HomeAction::Navigate(AppScreen::Settings));
                    }

                    // Active LAN / Online pill with embedded icon
                    let lan_txt = if is_coop_active {
                        format!("{} ({})", lan_ip, peer_count)
                    } else {
                        "LAN / Online".to_string()
                    };
                    if ui
                        .add(
                            Button::new(
                                RichText::new(lan_txt)
                                    .size(12.0)
                                    .strong()
                                    .color(if is_coop_active { colors.accent_fg } else { colors.text }),
                            )
                            .fill(if is_coop_active { colors.accent } else { colors.panel_alt })
                            .stroke(Stroke::new(1.0, if is_coop_active { colors.accent } else { colors.border }))
                            .rounding(Rounding::same(9.0))
                            .min_size(Vec2::new(108.0, 38.0)),
                        )
                        .on_hover_text(cat.online_banner_title)
                        .clicked()
                    {
                        action = Some(HomeAction::Navigate(AppScreen::NetworkStudio));
                    }

                    // Live Rust Modules pill
                    if ui
                        .add(
                            Button::new(
                                RichText::new(format!("Rust {}/{}", active_mods, mod_snap.modules.len()))
                                    .size(11.5)
                                    .strong()
                                    .color(colors.text),
                            )
                            .fill(colors.panel_alt)
                            .stroke(Stroke::new(1.0, colors.accent.linear_multiply(0.55)))
                            .rounding(Rounding::same(9.0))
                            .min_size(Vec2::new(86.0, 38.0)),
                        )
                        .on_hover_text("Abrir Orquestrador de Módulos Rust")
                        .clicked()
                    {
                        action = Some(HomeAction::ToggleRustModules);
                    }

                    // Bandeja Flutuante — Palheta de Cor (3 Rodas)
                    let (w_rect, w_resp) = ui.allocate_exact_size(Vec2::splat(38.0), Sense::click());
                    ui.painter().rect_filled(
                        w_rect,
                        Rounding::same(9.0),
                        if w_resp.hovered() { colors.accent.linear_multiply(0.28) } else { colors.panel_alt },
                    );
                    ui.painter().rect_stroke(w_rect, Rounding::same(9.0), Stroke::new(1.0, colors.border));
                    draw_three_wheels_icon(ui.painter(), w_rect.shrink(4.0));
                    if w_resp.on_hover_text("Bandeja Flutuante: 3 Rodas / Palheta de Cor").clicked() {
                        action = Some(HomeAction::ToggleThreeWheels);
                    }
                    if w_resp.secondary_clicked() {
                        action = Some(HomeAction::TogglePaletteTray);
                    }
                });
            });
        });

    egui::CentralPanel::default()
        .frame(Frame::none().fill(colors.bg).inner_margin(Margin::same(20.0)))
        .show(ctx, |ui| {
            // Online quick banner matching Android Home (ACTIVE crisp button — never dimmed!)
            Frame::none()
                .fill(colors.panel)
                .stroke(Stroke::new(1.0, colors.border))
                .rounding(Rounding::same(14.0))
                .inner_margin(Margin::symmetric(16.0, 12.0))
                .show(ui, |ui| {
                    ui.horizontal(|ui| {
                        let (ic_r, _) = ui.allocate_exact_size(Vec2::splat(34.0), Sense::hover());
                        ui.painter().rect_filled(ic_r, Rounding::same(10.0), colors.accent.linear_multiply(0.18));
                        atlas.draw_tinted_icon(ui, ic_r.shrink(7.0), EmbeddedIcon::NetLan, colors.accent);
                        ui.add_space(6.0);
                        ui.vertical(|ui| {
                            ui.label(RichText::new(cat.online_banner_title).strong().color(colors.text).size(14.5));
                            ui.label(
                                RichText::new(format!("{} • IP: {} (TCP 8765 / UDP 8766)", cat.online_banner_subtitle, lan_ip))
                                    .size(11.5)
                                    .color(colors.text_dim),
                            );
                        });
                        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                            if ui
                                .add(
                                    Button::new(
                                        RichText::new(if is_coop_active { "Abrir Sala" } else { "Conectar" })
                                            .strong()
                                            .color(colors.accent_fg),
                                    )
                                    .fill(colors.accent)
                                    .rounding(Rounding::same(9.0))
                                    .min_size(Vec2::new(104.0, 34.0)),
                                )
                                .clicked()
                            {
                                action = Some(HomeAction::Navigate(AppScreen::NetworkStudio));
                            }
                        });
                    });
                });

            ui.add_space(14.0);

            // Studio Category Tabs + quick Bandeja trigger
            ui.horizontal(|ui| {
                let anim_sel = ui_state.active_tab == 0;
                if ui
                    .add(
                        Button::new(
                            RichText::new(format!("Animação 2D ({})", anim_projects.len()))
                                .strong()
                                .size(13.0)
                                .color(if anim_sel { colors.accent_fg } else { colors.text }),
                        )
                        .fill(if anim_sel { colors.accent } else { colors.panel_alt })
                        .stroke(Stroke::new(1.0, if anim_sel { colors.accent } else { colors.border }))
                        .rounding(Rounding::same(10.0))
                        .min_size(Vec2::new(178.0, 38.0)),
                    )
                    .clicked()
                {
                    ui_state.active_tab = 0;
                    ui_state.anim_t = 0.25;
                }

                let manga_sel = ui_state.active_tab == 1;
                if ui
                    .add(
                        Button::new(
                            RichText::new(format!("Manga Studio ({})", manga_projects.len()))
                                .strong()
                                .size(13.0)
                                .color(if manga_sel { colors.accent_fg } else { colors.text }),
                        )
                        .fill(if manga_sel { colors.accent } else { colors.panel_alt })
                        .stroke(Stroke::new(1.0, if manga_sel { colors.accent } else { colors.border }))
                        .rounding(Rounding::same(10.0))
                        .min_size(Vec2::new(178.0, 38.0)),
                    )
                    .clicked()
                {
                    ui_state.active_tab = 1;
                    ui_state.anim_t = 0.25;
                }

                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    if ui
                        .add(
                            Button::new(RichText::new("Palheta Flutuante").size(11.5).color(colors.text))
                                .fill(colors.panel_alt)
                                .rounding(Rounding::same(8.0))
                                .min_size(Vec2::new(118.0, 32.0)),
                        )
                        .clicked()
                    {
                        action = Some(HomeAction::TogglePaletteTray);
                    }
                    ui.label(RichText::new(cat.saved_projects).size(12.0).color(colors.text_dim));
                });
            });

            ui.add_space(14.0);

            // Scrollable responsive project cards — STRICT vertical layout per card (NO overlapping labels!)
            egui::ScrollArea::vertical().show(ui, |ui| {
                let avail_w = ui.available_width().max(260.0);
                let gap = 14.0f32;
                let cols = ((avail_w + gap) / 276.0).floor().max(1.0) as usize;
                let cols = cols.min(5);
                let card_outer_w = ((avail_w - gap * (cols.saturating_sub(1) as f32)) / cols as f32).max(220.0);
                let card_inner_w = (card_outer_w - 24.0).max(196.0);

                if ui_state.active_tab == 0 {
                    if anim_projects.is_empty() {
                        ui.add_space(56.0);
                        ui.vertical_centered(|ui| {
                            ui.label(RichText::new(cat.no_projects_title).size(18.0).strong().color(colors.text));
                            ui.add_space(4.0);
                            ui.label(RichText::new(cat.no_projects_hint).size(13.0).color(colors.text_dim));
                        });
                    } else {
                        for (chunk_idx, chunk) in anim_projects.chunks(cols).enumerate() {
                            let start_idx = chunk_idx * cols;
                            ui.horizontal(|ui| {
                                ui.spacing_mut().item_spacing = Vec2::new(gap, gap);
                                for (offset, proj) in chunk.iter().enumerate() {
                                    let i = start_idx + offset;
                                    let id = ui.id().with(("anim_card", i));
                                    let hovered_prev: bool = ui.data(|d| d.get_temp(id).unwrap_or(false));
                                    let border_col = if hovered_prev {
                                        colors.accent
                                    } else {
                                        colors.border
                                    };

                                    let resp = Frame::none()
                                        .fill(colors.panel.linear_multiply(0.88 + 0.12 * fade))
                                        .stroke(Stroke::new(if hovered_prev { 1.6 } else { 1.0 }, border_col))
                                        .rounding(Rounding::same(14.0))
                                        .inner_margin(Margin::same(12.0))
                                        .show(ui, |ui| {
                                            ui.set_width(card_inner_w);
                                            ui.vertical(|ui| {
                                                // Clean 16:9 thumbnail preview
                                                let thumb_h = (card_inner_w * 0.56).clamp(112.0, 152.0);
                                                let (thumb_rect, thumb_resp) =
                                                    ui.allocate_exact_size(Vec2::new(card_inner_w, thumb_h), Sense::click());
                                                ui.painter().rect_filled(thumb_rect, Rounding::same(9.0), Color32::WHITE);
                                                ui.painter().rect_stroke(thumb_rect, Rounding::same(9.0), Stroke::new(1.0, colors.border));
                                                if let Some(f0) = proj.frames.first() {
                                                    let sx = thumb_rect.width() / proj.width.max(1) as f32;
                                                    let sy = thumb_rect.height() / proj.height.max(1) as f32;
                                                    let tp = ui.painter_at(thumb_rect);
                                                    for layer in f0.layers.iter().filter(|l| l.visible && !l.is_folder) {
                                                        for st in &layer.strokes {
                                                            if st.points.len() >= 2 {
                                                                let c = argb_to_color32(st.color_argb);
                                                                let pts: Vec<Pos2> = st
                                                                    .points
                                                                    .iter()
                                                                    .map(|p| Pos2::new(thumb_rect.left() + p.x * sx, thumb_rect.top() + p.y * sy))
                                                                    .collect();
                                                                tp.add(Shape::line(pts, Stroke::new((st.brush_size * sx).max(1.2), c)));
                                                            }
                                                        }
                                                    }
                                                }
                                                // Corner FPS badge on thumbnail
                                                let badge = Rect::from_min_size(thumb_rect.left_top() + Vec2::splat(7.0), Vec2::new(56.0, 20.0));
                                                ui.painter().rect_filled(badge, Rounding::same(5.0), Color32::from_black_alpha(180));
                                                ui.painter().text(
                                                    badge.center(),
                                                    Align2::CENTER_CENTER,
                                                    format!("{} FPS", proj.fps),
                                                    egui::FontId::proportional(10.0),
                                                    Color32::WHITE,
                                                );
                                                if thumb_resp.clicked() {
                                                    action = Some(HomeAction::OpenAnimation(i));
                                                }

                                                ui.add_space(10.0);
                                                // Strictly stacked title & subtitle — ZERO overlap!
                                                ui.label(
                                                    RichText::new(&proj.name)
                                                        .strong()
                                                        .color(colors.text)
                                                        .size(14.5),
                                                );
                                                ui.add_space(2.0);
                                                ui.label(
                                                    RichText::new(format!("{}×{}  •  {} quadros", proj.width, proj.height, proj.frames.len()))
                                                        .size(11.5)
                                                        .color(colors.text_dim),
                                                );

                                                ui.add_space(10.0);
                                                ui.horizontal(|ui| {
                                                    if ui
                                                        .add(
                                                            Button::new(
                                                                RichText::new(if is_pt { "Abrir Estúdio" } else { "Open Studio" })
                                                                    .strong()
                                                                    .size(12.0)
                                                                    .color(colors.accent_fg),
                                                            )
                                                            .fill(colors.accent)
                                                            .rounding(Rounding::same(8.0))
                                                            .min_size(Vec2::new(108.0, 32.0)),
                                                        )
                                                        .clicked()
                                                    {
                                                        action = Some(HomeAction::OpenAnimation(i));
                                                    }
                                                    ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                                                        if icon_button(
                                                            ui,
                                                            atlas,
                                                            EmbeddedIcon::UiTrash,
                                                            Vec2::splat(30.0),
                                                            false,
                                                            "Excluir projeto",
                                                            colors,
                                                        )
                                                        .clicked()
                                                        {
                                                            action = Some(HomeAction::DeleteAnimation(i));
                                                        }
                                                        if icon_button(
                                                            ui,
                                                            atlas,
                                                            EmbeddedIcon::UiDuplicate,
                                                            Vec2::splat(30.0),
                                                            false,
                                                            "Duplicar projeto",
                                                            colors,
                                                        )
                                                        .clicked()
                                                        {
                                                            action = Some(HomeAction::DuplicateAnimation(i));
                                                        }
                                                    });
                                                });
                                            });
                                        })
                                        .response;
                                    ui.data_mut(|d| d.insert_temp(id, resp.hovered()));
                                }
                            });
                            ui.add_space(gap);
                        }
                    }
                } else if manga_projects.is_empty() {
                    ui.add_space(56.0);
                    ui.vertical_centered(|ui| {
                        ui.label(RichText::new("Nenhum mangá salvo ainda").size(18.0).strong().color(colors.text));
                        ui.add_space(4.0);
                        ui.label(RichText::new("Clique no quadrado '+' para criar sua primeira página .khq").size(13.0).color(colors.text_dim));
                    });
                } else {
                    for (chunk_idx, chunk) in manga_projects.chunks(cols).enumerate() {
                        let start_idx = chunk_idx * cols;
                        ui.horizontal(|ui| {
                            ui.spacing_mut().item_spacing = Vec2::new(gap, gap);
                            for (offset, mp) in chunk.iter().enumerate() {
                                let i = start_idx + offset;
                                Frame::none()
                                    .fill(colors.panel)
                                    .stroke(Stroke::new(1.0, colors.border))
                                    .rounding(Rounding::same(14.0))
                                    .inner_margin(Margin::same(12.0))
                                    .show(ui, |ui| {
                                        ui.set_width(card_inner_w);
                                        ui.vertical(|ui| {
                                            let thumb_h = (card_inner_w * 0.62).clamp(120.0, 164.0);
                                            let (thumb_rect, thumb_resp) =
                                                ui.allocate_exact_size(Vec2::new(card_inner_w, thumb_h), Sense::click());
                                            ui.painter().rect_filled(thumb_rect, Rounding::same(9.0), Color32::WHITE);
                                            if let Some(p0) = mp.pages.first() {
                                                for k in &p0.panels {
                                                    let r = Rect::from_min_size(
                                                        Pos2::new(thumb_rect.left() + k.x * thumb_rect.width(), thumb_rect.top() + k.y * thumb_rect.height()),
                                                        Vec2::new(k.w * thumb_rect.width(), k.h * thumb_rect.height()),
                                                    );
                                                    ui.painter().rect_stroke(r, Rounding::ZERO, Stroke::new(1.5, Color32::BLACK));
                                                }
                                            }
                                            if thumb_resp.clicked() {
                                                action = Some(HomeAction::OpenManga(i));
                                            }
                                            ui.add_space(10.0);
                                            ui.label(RichText::new(&mp.name).strong().color(colors.text).size(14.5));
                                            ui.add_space(2.0);
                                            ui.label(
                                                RichText::new(format!("{}×{}  •  {} DPI  •  {} págs", mp.width, mp.height, mp.dpi, mp.pages.len()))
                                                    .size(11.5)
                                                    .color(colors.text_dim),
                                            );
                                            ui.add_space(10.0);
                                            ui.horizontal(|ui| {
                                                if ui
                                                    .add(
                                                        Button::new(RichText::new("Abrir Mangá").strong().size(12.0).color(colors.accent_fg))
                                                            .fill(colors.accent)
                                                            .rounding(Rounding::same(8.0))
                                                            .min_size(Vec2::new(108.0, 32.0)),
                                                    )
                                                    .clicked()
                                                {
                                                    action = Some(HomeAction::OpenManga(i));
                                                }
                                                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                                                    if icon_button(ui, atlas, EmbeddedIcon::UiTrash, Vec2::splat(30.0), false, "Excluir mangá", colors).clicked() {
                                                        action = Some(HomeAction::DeleteManga(i));
                                                    }
                                                    if icon_button(ui, atlas, EmbeddedIcon::UiDuplicate, Vec2::splat(30.0), false, "Duplicar mangá", colors).clicked() {
                                                        action = Some(HomeAction::DuplicateManga(i));
                                                    }
                                                });
                                            });
                                        });
                                    });
                            }
                        });
                        ui.add_space(gap);
                    }
                }
            });

            // Floating Minimalist Rounded-Square Symbol Buttons (matching Android Home design!)
            egui::Area::new(egui::Id::new("home_fab_squares"))
                .anchor(Align2::RIGHT_BOTTOM, Vec2::new(-24.0, -24.0))
                .show(ctx, |ui| {
                    ui.horizontal(|ui| {
                        let (imp_rect, imp_resp) = ui.allocate_exact_size(Vec2::splat(60.0), Sense::click());
                        let imp_bg = if imp_resp.hovered() { colors.accent.linear_multiply(0.32) } else { colors.panel_alt };
                        ui.painter().rect_filled(imp_rect, Rounding::same(16.0), imp_bg);
                        ui.painter().rect_stroke(imp_rect, Rounding::same(16.0), Stroke::new(1.5, if imp_resp.hovered() { colors.accent } else { colors.border }));
                        draw_papers_import_icon(ui.painter(), imp_rect.shrink(11.0), colors.text, colors.accent);
                        if imp_resp.on_hover_text(cat.import_project).clicked() {
                            action = Some(HomeAction::ImportProjectFile);
                        }

                        ui.add_space(10.0);

                        let (cre_rect, cre_resp) = ui.allocate_exact_size(Vec2::splat(60.0), Sense::click());
                        let cre_bg = if cre_resp.hovered() { colors.accent.linear_multiply(0.88) } else { colors.accent };
                        ui.painter().rect_filled(cre_rect, Rounding::same(16.0), cre_bg);
                        draw_paper_create_icon(ui.painter(), cre_rect.shrink(11.0), colors.accent_fg, colors.accent_fg);
                        if cre_resp.on_hover_text(cat.new_project).clicked() {
                            ui_state.new_name = if ui_state.active_tab == 0 {
                                format!("Animação {}", anim_projects.len() + 1)
                            } else {
                                format!("Mangá {}", manga_projects.len() + 1)
                            };
                            ui_state.show_new_modal = true;
                        }
                    });
                });
        });

    // New Project Modal
    if ui_state.show_new_modal {
        egui::Window::new(if ui_state.active_tab == 0 { "Novo Projeto 2D" } else { "Novo Mangá (.khq)" })
            .collapsible(false)
            .resizable(false)
            .anchor(Align2::CENTER_CENTER, Vec2::ZERO)
            .frame(
                Frame::none()
                    .fill(colors.panel)
                    .stroke(Stroke::new(1.5, colors.accent))
                    .rounding(Rounding::same(14.0))
                    .inner_margin(Margin::same(16.0)),
            )
            .show(ctx, |ui| {
                ui.set_min_width(350.0);
                ui.label("Nome do projeto:");
                ui.text_edit_singleline(&mut ui_state.new_name);
                ui.add_space(8.0);
                if ui_state.active_tab == 0 {
                    ui.label("Resolução:");
                    ui.horizontal(|ui| {
                        for (lbl, w, h) in [
                            ("HD 1280×720", 1280, 720),
                            ("FHD 1920×1080", 1920, 1080),
                            ("1080×1080", 1080, 1080),
                        ] {
                            if ui.selectable_label(ui_state.new_width == w && ui_state.new_height == h, lbl).clicked() {
                                ui_state.new_width = w;
                                ui_state.new_height = h;
                            }
                        }
                    });
                    ui.add_space(8.0);
                    ui.horizontal(|ui| {
                        ui.label("FPS (digite de 1 a 120):");
                        ui.add(egui::TextEdit::singleline(&mut ui_state.new_fps_text).desired_width(64.0));
                    });
                }
                ui.add_space(12.0);
                ui.horizontal(|ui| {
                    if ui.button(cat.cancel).clicked() {
                        ui_state.show_new_modal = false;
                    }
                    ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                        if ui
                            .add(Button::new(RichText::new("Criar").strong().color(colors.accent_fg)).fill(colors.accent).min_size(Vec2::new(88.0, 32.0)))
                            .clicked()
                        {
                            let name = if ui_state.new_name.trim().is_empty() {
                                "Sem título".to_string()
                            } else {
                                ui_state.new_name.trim().to_string()
                            };
                            if ui_state.active_tab == 0 {
                                let fps = ui_state.new_fps_text.trim().parse::<u32>().unwrap_or(24).clamp(1, 120);
                                action = Some(HomeAction::CreateAnimation {
                                    name,
                                    width: ui_state.new_width,
                                    height: ui_state.new_height,
                                    fps,
                                });
                            } else {
                                action = Some(HomeAction::CreateManga { name });
                            }
                            ui_state.show_new_modal = false;
                        }
                    });
                });
            });
    }

    if ui_state.show_about_modal {
        egui::Window::new("Sobre o Kodanima 2D Studio")
            .collapsible(false)
            .resizable(false)
            .anchor(Align2::CENTER_CENTER, Vec2::ZERO)
            .frame(
                Frame::none()
                    .fill(colors.panel)
                    .stroke(Stroke::new(1.5, colors.accent))
                    .rounding(Rounding::same(14.0))
                    .inner_margin(Margin::same(16.0)),
            )
            .show(ctx, |ui| {
                ui.label(RichText::new("Kodanima 2D Studio — v4.7.0 (Rust Native)").strong().color(colors.accent));
                ui.label(format!("Backend gráfico: {}", backend_label));
                ui.label("Motor WGPU (DirectX 12/11/10/9 • Vulkan • OpenGL • Mesa).");
                ui.label("Compatível em tempo real com a versão Android (TCP 8765 / UDP 8766 / mDNS).");
                ui.label("5 modos: Kodanima Mod, Tony Mode, Clip Mode EX, Clip Neo e Flax Neo.");
                ui.add_space(8.0);
                if ui.button(cat.close).clicked() {
                    ui_state.show_about_modal = false;
                }
            });
    }

    action
}
