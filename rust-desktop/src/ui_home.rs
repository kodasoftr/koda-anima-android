//! Rust transcription of Android `HomeScreen.kt`:
//! - Top header with K logo, title, About dialog trigger, 3-Wheels palette, LAN/Internet & Settings buttons
//! - Two tabs: "Animação 2D (.koda2d)" and "Manga Studio (.khq)"
//! - Project grid with preview card, FPS/resolution/frames, Duplicate/Delete/Open
//! - Two minimal rounded-square icon buttons at bottom-right: Import (papers) and Create (paper+)
//! - New Project modal with editable FPS input, resolution presets, and template creation

use egui::{Align, Button, Frame, Layout, Margin, RichText, Rounding, Sense, Stroke, Vec2};
use kodanima_core::i18n::{build_catalog_for, SupportedLang};

use crate::icons::{draw_k_logo, draw_paper_create_icon, draw_papers_import_icon, draw_three_wheels_icon};
use crate::models::{AnimationProject, AppScreen, MangaProject};
use crate::theme::WorkspaceColors;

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
}

pub struct HomeUiState {
    pub active_tab: usize, // 0 = Animação 2D, 1 = Manga Studio
    pub show_new_modal: bool,
    pub show_about_modal: bool,
    pub new_name: String,
    pub new_width: u32,
    pub new_height: u32,
    pub new_fps_text: String,
}

impl Default for HomeUiState {
    fn default() -> Self {
        Self {
            active_tab: 0,
            show_new_modal: false,
            show_about_modal: false,
            new_name: "Minha Animação 2D".to_string(),
            new_width: 1280,
            new_height: 720,
            new_fps_text: "12".to_string(),
        }
    }
}

pub fn show_home(
    ctx: &egui::Context,
    ui_state: &mut HomeUiState,
    colors: &WorkspaceColors,
    lang_code: &str,
    anim_projects: &[AnimationProject],
    manga_projects: &[MangaProject],
    backend_label: &str,
    lan_ip: &str,
    is_coop_active: bool,
    peer_count: usize,
) -> Option<HomeAction> {
    let mut action = None;
    let cat = build_catalog_for(SupportedLang::from_locale_tag(lang_code));
    let is_pt = lang_code.starts_with("pt");

    // Top Header
    egui::TopBottomPanel::top("home_header")
        .exact_height(60.0)
        .frame(Frame::none().fill(colors.header).inner_margin(Margin::symmetric(16.0, 8.0)).stroke(Stroke::new(1.0, colors.border)))
        .show(ctx, |ui| {
            ui.horizontal_centered(|ui| {
                let (logo_rect, logo_resp) = ui.allocate_exact_size(Vec2::splat(38.0), Sense::click());
                draw_k_logo(ui.painter(), logo_rect, colors.accent, colors.accent_fg);
                if logo_resp.on_hover_text("Kodanima 2D Studio").clicked() {
                    ui_state.show_about_modal = true;
                }
                ui.add_space(10.0);
                ui.vertical(|ui| {
                    ui.label(RichText::new("Kodanima").size(19.0).strong().color(colors.text));
                    ui.label(RichText::new(format!("{} • {} • Rust Native", cat.app_subtitle, backend_label)).size(11.0).color(colors.text_dim));
                });

                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    if ui.add(Button::new(RichText::new("⚙").size(18.0)).min_size(Vec2::splat(42.0))).on_hover_text(cat.settings).clicked() {
                        action = Some(HomeAction::Navigate(AppScreen::Settings));
                    }
                    let lan_txt = if is_coop_active {
                        format!("🌐 {} ({})", lan_ip, peer_count)
                    } else {
                        "🌐 LAN / Online".to_string()
                    };
                    if ui.add(Button::new(RichText::new(lan_txt).size(12.5).color(if is_coop_active { colors.accent_fg } else { colors.text }))
                        .fill(if is_coop_active { colors.accent } else { colors.panel_alt })
                        .min_size(Vec2::new(42.0, 38.0)))
                        .on_hover_text(cat.online_banner_title)
                        .clicked()
                    {
                        action = Some(HomeAction::Navigate(AppScreen::NetworkStudio));
                    }
                    let (w_rect, w_resp) = ui.allocate_exact_size(Vec2::splat(38.0), Sense::click());
                    ui.painter().rect_filled(w_rect, Rounding::same(8.0), colors.panel_alt);
                    draw_three_wheels_icon(ui.painter(), w_rect.shrink(4.0));
                    if w_resp.on_hover_text("3 Rodas de Tema").clicked() {
                        action = Some(HomeAction::ToggleThreeWheels);
                    }
                });
            });
        });

    egui::CentralPanel::default()
        .frame(Frame::none().fill(colors.bg).inner_margin(Margin::same(18.0)))
        .show(ctx, |ui| {
            // Online quick banner matching Android Home
            Frame::none()
                .fill(colors.panel)
                .stroke(Stroke::new(1.0, colors.border))
                .rounding(Rounding::same(12.0))
                .inner_margin(Margin::symmetric(14.0, 10.0))
                .show(ui, |ui| {
                    ui.horizontal(|ui| {
                        ui.vertical(|ui| {
                            ui.label(RichText::new(cat.online_banner_title).strong().color(colors.text).size(14.0));
                            ui.label(RichText::new(format!("{} • IP: {} (TCP 8765 / UDP 8766)", cat.online_banner_subtitle, lan_ip)).size(11.5).color(colors.text_dim));
                        });
                        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                            if ui.button(RichText::new(if is_coop_active { "Abrir Sala" } else { "Conectar" }).color(colors.accent_fg)).clicked() {
                                action = Some(HomeAction::Navigate(AppScreen::NetworkStudio));
                            }
                        });
                    });
                });

            ui.add_space(12.0);

            // Studio Category Tabs
            ui.horizontal(|ui| {
                let anim_sel = ui_state.active_tab == 0;
                if ui.add(
                    Button::new(RichText::new("Animação 2D (.koda2d)").strong().color(if anim_sel { colors.accent_fg } else { colors.text }))
                        .fill(if anim_sel { colors.accent } else { colors.panel_alt })
                        .rounding(Rounding::same(10.0))
                        .min_size(Vec2::new(170.0, 36.0)),
                ).clicked() {
                    ui_state.active_tab = 0;
                }
                let manga_sel = ui_state.active_tab == 1;
                if ui.add(
                    Button::new(RichText::new("Manga Studio (.khq)").strong().color(if manga_sel { colors.accent_fg } else { colors.text }))
                        .fill(if manga_sel { colors.accent } else { colors.panel_alt })
                        .rounding(Rounding::same(10.0))
                        .min_size(Vec2::new(170.0, 36.0)),
                ).clicked() {
                    ui_state.active_tab = 1;
                }
                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    ui.label(RichText::new(cat.saved_projects).size(12.5).color(colors.text_dim));
                });
            });

            ui.add_space(12.0);

            // Scrollable responsive project grid
            egui::ScrollArea::vertical().show(ui, |ui| {
                let avail_w = ui.available_width().max(260.0);
                let cols = ((avail_w / 245.0).floor() as usize).clamp(1, 5);
                let card_w = (avail_w - (cols.saturating_sub(1) as f32) * 12.0) / cols as f32;

                if ui_state.active_tab == 0 {
                    if anim_projects.is_empty() {
                        ui.add_space(40.0);
                        ui.vertical_centered(|ui| {
                            ui.label(RichText::new(cat.no_projects_title).size(17.0).strong().color(colors.text));
                            ui.label(RichText::new(cat.no_projects_hint).size(13.0).color(colors.text_dim));
                        });
                    } else {
                        egui::Grid::new("anim_grid").spacing(Vec2::splat(12.0)).show(ui, |ui| {
                            for (i, proj) in anim_projects.iter().enumerate() {
                                Frame::none()
                                    .fill(colors.panel)
                                    .stroke(Stroke::new(1.0, colors.border))
                                    .rounding(Rounding::same(12.0))
                                    .inner_margin(Margin::same(10.0))
                                    .show(ui, |ui| {
                                        ui.set_width((card_w - 22.0).max(180.0));
                                        let (thumb_rect, thumb_resp) = ui.allocate_exact_size(Vec2::new(ui.available_width(), 98.0), Sense::click());
                                        ui.painter().rect_filled(thumb_rect, Rounding::same(8.0), egui::Color32::WHITE);
                                        ui.painter().rect_stroke(thumb_rect, Rounding::same(8.0), Stroke::new(1.0, colors.border));
                                        // Mini stroke preview
                                        if let Some(f0) = proj.frames.first() {
                                            for layer in f0.layers.iter().filter(|l| l.visible && !l.is_folder) {
                                                for st in &layer.strokes {
                                                    if st.points.len() >= 2 {
                                                        let c = crate::theme::argb_to_color32(st.color_argb);
                                                        let sx = thumb_rect.width() / proj.width.max(1) as f32;
                                                        let sy = thumb_rect.height() / proj.height.max(1) as f32;
                                                        let pts: Vec<egui::Pos2> = st.points.iter().map(|p| {
                                                            egui::Pos2::new(thumb_rect.left() + p.x * sx, thumb_rect.top() + p.y * sy)
                                                        }).collect();
                                                        ui.painter().add(egui::Shape::line(pts, Stroke::new((st.brush_size * sx).max(1.0), c)));
                                                    }
                                                }
                                            }
                                        }
                                        if thumb_resp.clicked() {
                                            action = Some(HomeAction::OpenAnimation(i));
                                        }
                                        ui.add_space(6.0);
                                        ui.label(RichText::new(&proj.name).strong().color(colors.text).size(14.0));
                                        ui.label(RichText::new(format!("{}x{} • {} FPS • {} quadros", proj.width, proj.height, proj.fps, proj.frames.len())).size(11.0).color(colors.text_dim));
                                        ui.add_space(6.0);
                                        ui.horizontal(|ui| {
                                            if ui.add(Button::new(RichText::new(if is_pt { "Abrir" } else { "Open" }).color(colors.accent_fg)).fill(colors.accent)).clicked() {
                                                action = Some(HomeAction::OpenAnimation(i));
                                            }
                                            if ui.small_button("⧉").on_hover_text("Duplicar").clicked() {
                                                action = Some(HomeAction::DuplicateAnimation(i));
                                            }
                                            if ui.small_button("🗑").on_hover_text("Excluir").clicked() {
                                                action = Some(HomeAction::DeleteAnimation(i));
                                            }
                                        });
                                    });
                                if (i + 1) % cols == 0 {
                                    ui.end_row();
                                }
                            }
                        });
                    }
                } else if manga_projects.is_empty() {
                    ui.add_space(40.0);
                    ui.vertical_centered(|ui| {
                        ui.label(RichText::new("Nenhum mangá salvo ainda").size(17.0).strong().color(colors.text));
                        ui.label(RichText::new("Use o quadrado '+' para criar sua primeira página .khq").size(13.0).color(colors.text_dim));
                    });
                } else {
                    egui::Grid::new("manga_grid").spacing(Vec2::splat(12.0)).show(ui, |ui| {
                        for (i, mp) in manga_projects.iter().enumerate() {
                            Frame::none()
                                .fill(colors.panel)
                                .stroke(Stroke::new(1.0, colors.border))
                                .rounding(Rounding::same(12.0))
                                .inner_margin(Margin::same(10.0))
                                .show(ui, |ui| {
                                    ui.set_width((card_w - 22.0).max(180.0));
                                    let (thumb_rect, thumb_resp) = ui.allocate_exact_size(Vec2::new(ui.available_width(), 98.0), Sense::click());
                                    ui.painter().rect_filled(thumb_rect, Rounding::same(8.0), egui::Color32::WHITE);
                                    if let Some(p0) = mp.pages.first() {
                                        for k in &p0.panels {
                                            let r = egui::Rect::from_min_size(
                                                egui::Pos2::new(thumb_rect.left() + k.x * thumb_rect.width(), thumb_rect.top() + k.y * thumb_rect.height()),
                                                Vec2::new(k.w * thumb_rect.width(), k.h * thumb_rect.height()),
                                            );
                                            ui.painter().rect_stroke(r, Rounding::ZERO, Stroke::new(1.5, egui::Color32::BLACK));
                                        }
                                    }
                                    if thumb_resp.clicked() {
                                        action = Some(HomeAction::OpenManga(i));
                                    }
                                    ui.add_space(6.0);
                                    ui.label(RichText::new(&mp.name).strong().color(colors.text).size(14.0));
                                    ui.label(RichText::new(format!("{}x{} • {} DPI • {} págs", mp.width, mp.height, mp.dpi, mp.pages.len())).size(11.0).color(colors.text_dim));
                                    ui.add_space(6.0);
                                    ui.horizontal(|ui| {
                                        if ui.add(Button::new(RichText::new("Abrir").color(colors.accent_fg)).fill(colors.accent)).clicked() {
                                            action = Some(HomeAction::OpenManga(i));
                                        }
                                        if ui.small_button("⧉").clicked() {
                                            action = Some(HomeAction::DuplicateManga(i));
                                        }
                                        if ui.small_button("🗑").clicked() {
                                            action = Some(HomeAction::DeleteManga(i));
                                        }
                                    });
                                });
                            if (i + 1) % cols == 0 {
                                ui.end_row();
                            }
                        }
                    });
                }
            });

            // Floating Minimalist Rounded-Square Symbol Buttons (matching user's Android Home design!)
            egui::Area::new(egui::Id::new("home_fab_squares"))
                .anchor(egui::Align2::RIGHT_BOTTOM, Vec2::new(-22.0, -22.0))
                .show(ctx, |ui| {
                    ui.horizontal(|ui| {
                        // Import square (symbol only, rounded corners)
                        let (imp_rect, imp_resp) = ui.allocate_exact_size(Vec2::splat(60.0), Sense::click());
                        let imp_bg = if imp_resp.hovered() { colors.accent.linear_multiply(0.32) } else { colors.panel_alt };
                        ui.painter().rect_filled(imp_rect, Rounding::same(16.0), imp_bg);
                        ui.painter().rect_stroke(imp_rect, Rounding::same(16.0), Stroke::new(1.5, colors.border));
                        draw_papers_import_icon(ui.painter(), imp_rect.shrink(10.0), colors.text, colors.accent);
                        if imp_resp.on_hover_text(cat.import_project).clicked() {
                            action = Some(HomeAction::ImportProjectFile);
                        }

                        ui.add_space(10.0);

                        // Create square (symbol only, rounded corners)
                        let (cre_rect, cre_resp) = ui.allocate_exact_size(Vec2::splat(60.0), Sense::click());
                        let cre_bg = if cre_resp.hovered() { colors.accent.linear_multiply(0.9) } else { colors.accent };
                        ui.painter().rect_filled(cre_rect, Rounding::same(16.0), cre_bg);
                        draw_paper_create_icon(ui.painter(), cre_rect.shrink(10.0), colors.accent_fg, colors.accent_fg);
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

    // New Project Modal (editable FPS as user requested!)
    if ui_state.show_new_modal {
        egui::Window::new(if ui_state.active_tab == 0 { "Novo Projeto 2D" } else { "Novo Mangá (.khq)" })
            .collapsible(false)
            .resizable(false)
            .anchor(egui::Align2::CENTER_CENTER, Vec2::ZERO)
            .show(ctx, |ui| {
                ui.set_min_width(340.0);
                ui.label("Nome do projeto:");
                ui.text_edit_singleline(&mut ui_state.new_name);
                ui.add_space(8.0);
                if ui_state.active_tab == 0 {
                    ui.label("Resolução:");
                    ui.horizontal(|ui| {
                        for (lbl, w, h) in [("HD 1280×720", 1280, 720), ("FHD 1920×1080", 1920, 1080), ("Square 1080×1080", 1080, 1080)] {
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
                        if ui.add(Button::new(RichText::new("Criar").color(colors.accent_fg)).fill(colors.accent)).clicked() {
                            let name = if ui_state.new_name.trim().is_empty() { "Sem título".to_string() } else { ui_state.new_name.trim().to_string() };
                            if ui_state.active_tab == 0 {
                                let fps = ui_state.new_fps_text.trim().parse::<u32>().unwrap_or(12).clamp(1, 120);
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
            .anchor(egui::Align2::CENTER_CENTER, Vec2::ZERO)
            .show(ctx, |ui| {
                ui.label(RichText::new("Kodanima 2D Studio — v4.7.0 (Rust Native)").strong().color(colors.accent));
                ui.label(format!("Backend gráfico: {}", backend_label));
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
