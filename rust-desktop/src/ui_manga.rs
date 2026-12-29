//! Rust transcription of Android `MangaStudioEditorScreen.kt`:
//! Pages strip, Koma panels, real screentone dots (`eval_screentone_dot_mask`),
//! speech balloons & SFX text, 1-bit ink, lasso inside/outside erase, and PNG export.

use egui::{Align, Button, Color32, Frame, Layout, Margin, Pos2, Rect, RichText, Rounding, Sense, Stroke, Vec2};
use kodanima_core::mode_engines::eval_screentone_dot_mask;
use uuid::Uuid;

use crate::models::{AppScreen, DrawingStroke, MangaBalloon, MangaPage, MangaPanel, MangaProject, StrokePoint, ToolType};
use crate::theme::{argb_to_color32, color32_to_argb, WorkspaceColors};

pub struct MangaUiState {
    pub active_page: usize,
    pub active_tool: ToolType,
    pub brush_size: f32,
    pub color: Color32,
    pub new_balloon_text: String,
    pub erase_outside_lasso: bool,
    pub active_stroke: Option<DrawingStroke>,
    pub status_msg: String,
}

impl Default for MangaUiState {
    fn default() -> Self {
        Self {
            active_page: 0,
            active_tool: ToolType::Pen,
            brush_size: 4.5,
            color: Color32::BLACK,
            new_balloon_text: "Ola!".to_string(),
            erase_outside_lasso: false,
            active_stroke: None,
            status_msg: String::new(),
        }
    }
}

pub enum MangaAction {
    BackHome,
    OpenScreen(AppScreen),
    ExportPng,
}

pub fn show_manga_editor(
    ctx: &egui::Context,
    st: &mut MangaUiState,
    project: &mut MangaProject,
    colors: &WorkspaceColors,
    author_id: &str,
) -> Option<MangaAction> {
    let mut action = None;
    if st.active_page >= project.pages.len() {
        st.active_page = 0;
    }

    egui::TopBottomPanel::top("manga_topbar")
        .exact_height(42.0)
        .frame(Frame::none().fill(colors.header).inner_margin(Margin::symmetric(10.0, 4.0)).stroke(Stroke::new(1.0, colors.border)))
        .show(ctx, |ui| {
            ui.horizontal_centered(|ui| {
                if ui.small_button("← Home").clicked() {
                    action = Some(MangaAction::BackHome);
                }
                ui.separator();
                ui.label(RichText::new(format!("MANGA STUDIO — {}", project.name)).strong().color(colors.text));
                ui.label(RichText::new(format!("{}×{} • {} DPI", project.width, project.height, project.dpi)).size(11.0).color(colors.text_dim));
                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    if ui.add(Button::new(RichText::new("Exportar PNG").color(colors.accent_fg)).fill(colors.accent)).clicked() {
                        action = Some(MangaAction::ExportPng);
                    }
                    if ui.small_button("⚙").clicked() {
                        action = Some(MangaAction::OpenScreen(AppScreen::Settings));
                    }
                });
            });
        });

    // Left compact Manga Tool Palette
    egui::SidePanel::left("manga_tools")
        .exact_width(180.0)
        .frame(Frame::none().fill(colors.panel).inner_margin(Margin::same(10.0)).stroke(Stroke::new(1.0, colors.border)))
        .show(ctx, |ui| {
            ui.label(RichText::new("Ferramentas de Mangá").strong().color(colors.text));
            ui.add_space(4.0);
            for tool in [ToolType::Pen, ToolType::Brush, ToolType::Eraser, ToolType::Lasso, ToolType::Text] {
                let sel = st.active_tool == tool;
                if ui.selectable_label(sel, format!("{} ({})", tool.label_pt(), tool.shortcut_hint())).clicked() {
                    st.active_tool = tool;
                }
            }
            ui.separator();
            ui.label("Espessura:");
            ui.add(egui::Slider::new(&mut st.brush_size, 1.0..=40.0).suffix(" px"));
            ui.horizontal(|ui| {
                ui.label("Cor:");
                ui.color_edit_button_srgba(&mut st.color);
            });
            ui.checkbox(&mut st.erase_outside_lasso, "Laço apaga FORA");
            if let Some(page) = project.pages.get_mut(st.active_page) {
                ui.checkbox(&mut page.monochrome_ink, "Tinta 1-bit (Preto/Branco)");
                ui.separator();
                ui.label(RichText::new("Quadros (Koma) & Balões").strong().color(colors.text));
                if ui.button("+ Novo Quadro").clicked() {
                    page.panels.push(MangaPanel {
                        id: Uuid::new_v4().to_string(),
                        x: 0.12,
                        y: 0.30,
                        w: 0.76,
                        h: 0.25,
                        border_width: 3.0,
                        has_screentone: false,
                        tone_density: 0.22,
                        tone_lpi: 55.0,
                    });
                }
                if ui.button("+ Screentone no último quadro").clicked() {
                    if let Some(last) = page.panels.last_mut() {
                        last.has_screentone = !last.has_screentone;
                    }
                }
                ui.text_edit_singleline(&mut st.new_balloon_text);
                if ui.button("+ Inserir Balão de Fala").clicked() {
                    page.balloons.push(MangaBalloon {
                        id: Uuid::new_v4().to_string(),
                        x: 0.28,
                        y: 0.20,
                        w: 0.32,
                        h: 0.13,
                        text: st.new_balloon_text.clone(),
                        style: "speech".to_string(),
                    });
                }
                if ui.button("Desfazer último traço").clicked() {
                    page.strokes.pop();
                }
            }
            if !st.status_msg.is_empty() {
                ui.separator();
                ui.label(RichText::new(&st.status_msg).size(11.0).color(colors.accent));
            }
        });

    // Right Page Strip
    egui::SidePanel::right("manga_pages")
        .exact_width(148.0)
        .frame(Frame::none().fill(colors.panel).inner_margin(Margin::same(8.0)).stroke(Stroke::new(1.0, colors.border)))
        .show(ctx, |ui| {
            ui.horizontal(|ui| {
                ui.label(RichText::new("Páginas").strong().color(colors.text));
                if ui.small_button("+").clicked() {
                    let idx = project.pages.len();
                    project.pages.push(MangaPage::new(idx));
                    st.active_page = idx;
                }
            });
            ui.separator();
            egui::ScrollArea::vertical().show(ui, |ui| {
                for (i, p) in project.pages.iter().enumerate() {
                    let sel = i == st.active_page;
                    if ui.selectable_label(sel, format!("{} ({}q)", p.title, p.panels.len())).clicked() {
                        st.active_page = i;
                    }
                }
            });
        });

    // Center Manga Sheet Canvas
    egui::CentralPanel::default()
        .frame(Frame::none().fill(colors.canvas_backdrop))
        .show(ctx, |ui| {
            let avail = ui.available_size();
            let aspect = project.width.max(1) as f32 / project.height.max(1) as f32;
            let h = (avail.y - 28.0).max(200.0);
            let w = (h * aspect).min(avail.x - 28.0).max(160.0);
            let real_h = w / aspect;
            let sheet_rect = Rect::from_center_size(ui.max_rect().center(), Vec2::new(w, real_h));
            let resp = ui.allocate_rect(sheet_rect, Sense::click_and_drag());
            let painter = ui.painter_at(sheet_rect);

            painter.rect_filled(sheet_rect, Rounding::ZERO, Color32::WHITE);
            painter.rect_stroke(sheet_rect, Rounding::ZERO, Stroke::new(1.5, colors.border));

            if let Some(page) = project.pages.get_mut(st.active_page) {
                // Draw panels + authentic Rust screentone dots
                for p in &page.panels {
                    let pr = Rect::from_min_size(
                        Pos2::new(sheet_rect.left() + p.x * sheet_rect.width(), sheet_rect.top() + p.y * sheet_rect.height()),
                        Vec2::new(p.w * sheet_rect.width(), p.h * sheet_rect.height()),
                    );
                    if p.has_screentone {
                        let step = 8.0f32;
                        let mut yy = pr.top();
                        while yy < pr.bottom() {
                            let mut xx = pr.left();
                            while xx < pr.right() {
                                if eval_screentone_dot_mask(xx - pr.left(), yy - pr.top(), p.tone_lpi, 45.0, p.tone_density) {
                                    painter.circle_filled(Pos2::new(xx, yy), 1.4, Color32::from_gray(85));
                                }
                                xx += step;
                            }
                            yy += step;
                        }
                    }
                    painter.rect_stroke(pr, Rounding::ZERO, Stroke::new(p.border_width, Color32::BLACK));
                }

                // Handle pointer drawing & eraser & lasso erase
                if let Some(pos) = resp.interact_pointer_pos() {
                    let nx = ((pos.x - sheet_rect.left()) / sheet_rect.width()).clamp(0.0, 1.0);
                    let ny = ((pos.y - sheet_rect.top()) / sheet_rect.height()).clamp(0.0, 1.0);
                    if resp.drag_started() {
                        let stroke_color = if st.active_tool == ToolType::Eraser {
                            0xFFFFFFFF
                        } else if page.monochrome_ink {
                            0xFF000000
                        } else {
                            color32_to_argb(st.color)
                        };
                        let mut ds = DrawingStroke::new(author_id.to_string(), st.active_tool, stroke_color, st.brush_size, 1.0, 0);
                        ds.points.push(StrokePoint { x: nx, y: ny, pressure: 1.0 });
                        st.active_stroke = Some(ds);
                    } else if resp.dragged() {
                        if let Some(ref mut ds) = st.active_stroke {
                            ds.points.push(StrokePoint { x: nx, y: ny, pressure: 1.0 });
                        }
                    }
                }
                if resp.drag_stopped() {
                    if let Some(ds) = st.active_stroke.take() {
                        if ds.tool == ToolType::Lasso && ds.points.len() >= 3 {
                            let poly: Vec<[f32; 2]> = ds.points.iter().map(|p| [p.x, p.y]).collect();
                            let erase_outside = st.erase_outside_lasso;
                            for existing in &mut page.strokes {
                                existing.points.retain(|pt| {
                                    let inside = point_in_poly(pt.x, pt.y, &poly);
                                    if erase_outside { inside } else { !inside }
                                });
                            }
                            page.strokes.retain(|s| s.points.len() >= 2);
                        } else if ds.tool == ToolType::Eraser {
                            let r = (ds.brush_size / sheet_rect.width().max(1.0)).max(0.012);
                            for existing in &mut page.strokes {
                                existing.points.retain(|pt| {
                                    !ds.points.iter().any(|ep| (ep.x - pt.x).hypot(ep.y - pt.y) < r)
                                });
                            }
                            page.strokes.retain(|s| s.points.len() >= 2);
                        } else {
                            page.strokes.push(ds);
                        }
                    }
                }

                // Draw committed strokes
                for ds in &page.strokes {
                    if ds.points.len() >= 2 {
                        let pts: Vec<Pos2> = ds.points.iter().map(|p| {
                            Pos2::new(sheet_rect.left() + p.x * sheet_rect.width(), sheet_rect.top() + p.y * sheet_rect.height())
                        }).collect();
                        painter.add(egui::Shape::line(pts, Stroke::new(ds.brush_size.max(1.0), argb_to_color32(ds.color_argb))));
                    }
                }
                // Active stroke preview
                if let Some(ref ds) = st.active_stroke {
                    if ds.points.len() >= 2 {
                        let pts: Vec<Pos2> = ds.points.iter().map(|p| {
                            Pos2::new(sheet_rect.left() + p.x * sheet_rect.width(), sheet_rect.top() + p.y * sheet_rect.height())
                        }).collect();
                        let c = if ds.tool == ToolType::Lasso {
                            colors.accent
                        } else {
                            argb_to_color32(ds.color_argb)
                        };
                        painter.add(egui::Shape::line(pts, Stroke::new(ds.brush_size.max(1.5), c)));
                    }
                }

                // Draw balloons on top
                for b in &page.balloons {
                    let br = Rect::from_min_size(
                        Pos2::new(sheet_rect.left() + b.x * sheet_rect.width(), sheet_rect.top() + b.y * sheet_rect.height()),
                        Vec2::new(b.w * sheet_rect.width(), b.h * sheet_rect.height()),
                    );
                    painter.rect_filled(br, Rounding::same(br.height() * 0.45), Color32::WHITE);
                    painter.rect_stroke(br, Rounding::same(br.height() * 0.45), Stroke::new(2.0, Color32::BLACK));
                    painter.text(br.center(), egui::Align2::CENTER_CENTER, &b.text, egui::FontId::proportional(13.0), Color32::BLACK);
                }
            }
        });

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
        for x in x0..=x1 {
            for t in 0..3u32 {
                if y0 + t < h { img.put_pixel(x, y0 + t, image::Rgba([0, 0, 0, 255])); }
                if y1 >= t { img.put_pixel(x, y1 - t, image::Rgba([0, 0, 0, 255])); }
            }
        }
        for y in y0..=y1 {
            for t in 0..3u32 {
                if x0 + t < w { img.put_pixel(x0 + t, y, image::Rgba([0, 0, 0, 255])); }
                if x1 >= t { img.put_pixel(x1 - t, y, image::Rgba([0, 0, 0, 255])); }
            }
        }
    }
    for s in &page.strokes {
        let r = ((s.color_argb >> 16) & 0xFF) as u8;
        let g = ((s.color_argb >> 8) & 0xFF) as u8;
        let b = (s.color_argb & 0xFF) as u8;
        for pair in s.points.windows(2) {
            let ax = pair[0].x * w as f32;
            let ay = pair[0].y * h as f32;
            let bx = pair[1].x * w as f32;
            let by = pair[1].y * h as f32;
            let steps = (bx - ax).hypot(by - ay).max(1.0) as i32;
            for k in 0..=steps {
                let t = k as f32 / steps as f32;
                let px = (ax + (bx - ax) * t) as i32;
                let py = (ay + (by - ay) * t) as i32;
                if px >= 0 && px < w as i32 && py >= 0 && py < h as i32 {
                    img.put_pixel(px as u32, py as u32, image::Rgba([r, g, b, 255]));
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
        if intersect {
            inside = !inside;
        }
        j = i;
    }
    inside
}
