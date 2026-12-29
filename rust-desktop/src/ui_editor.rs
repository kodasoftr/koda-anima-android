//! Full Rust transcription of the Kodanima 2D Studio Editor supporting ALL 5 workspace modes
//! with authentic layout separation:
//! - Kodanima Mod: balanced modern studio
//! - Tony Mode: Art Layers (Overlay/Line/Colour/Underlay), Node View & Xsheet tabs
//! - Clip Mode EX: ultra-thin docked bars, Sub-Tool waveform preview, Tool Property, Color Wheel,
//!   Navigator, Layer Property (Border/Tone/Expr), Layers & Folders
//! - Clip Neo: minimal top/bottom dock + Frames Viewer
//! - Flax Neo: Stage/Pasteboard, RIGHT-side toolbar (Adobe Animate style), F5/F6/F7 timeline
//!
//! Includes unified 1-button brush import (.kpp / .sut / .abr), real mouse/stylus drawing,
//! eraser, lasso inside/outside erase, onion skin, mirror X, editable FPS, and live remote
//! Android peer cursors/strokes!

use egui::{Align, Button, Color32, Frame, Layout, Margin, Pos2, Rect, RichText, Rounding, Sense, Stroke, Vec2};
use kodanima_core::workspace_studio::{
    argb_to_hsv, compute_navigator_viewport_rect, compute_stroke_waveform, hsv_to_argb,
    stabilize_and_correct_stroke_xyp,
};

use crate::icons::{draw_play_icon, draw_tool_icon};
use crate::models::{
    AnimationFrame, AnimationProject, AppPreferences, AppScreen, BlendModeKind, BrushPreset,
    ConnectedPeer, DrawingStroke, Layer, StrokePoint, TimelineLayoutMode, ToolType,
    WorkspaceUiTheme,
};
use crate::theme::{argb_to_color32, color32_to_argb, WorkspaceColors};

pub struct EditorUiState {
    pub active_frame: usize,
    pub active_layer: usize,
    pub active_tool: ToolType,
    pub active_brush_idx: usize,
    pub brush_category: String,
    pub brushes: Vec<BrushPreset>,
    pub brush_size: f32,
    pub opacity: f32,
    pub stabilization: i32,
    pub post_correction: i32,
    pub anti_alias: i32,
    pub erase_outside_lasso: bool,
    pub color_hue: f32,
    pub color_sat: f32,
    pub color_val: f32,
    pub zoom: f32,
    pub pan: Vec2,
    pub is_playing: bool,
    pub play_accum_sec: f32,
    pub fps_edit_buf: String,
    pub tony_art_layer: usize, // 0=Overlay, 1=Line, 2=Colour, 3=Underlay
    pub tony_show_nodes: bool,
    pub clip_show_frames_strip: bool,
    pub active_stroke: Option<DrawingStroke>,
    pub undo_stack: Vec<(usize, usize, DrawingStroke)>,
    pub redo_stack: Vec<(usize, usize, DrawingStroke)>,
    pub status_toast: String,
    pub last_cursor_send: f64,
}

impl Default for EditorUiState {
    fn default() -> Self {
        Self {
            active_frame: 0,
            active_layer: 1,
            active_tool: ToolType::Pen,
            active_brush_idx: 0,
            brush_category: "Pen".to_string(),
            brushes: BrushPreset::defaults(),
            brush_size: 6.0,
            opacity: 1.0,
            stabilization: 18,
            post_correction: 2,
            anti_alias: 2,
            erase_outside_lasso: false,
            color_hue: 215.0,
            color_sat: 0.78,
            color_val: 0.14,
            zoom: 1.0,
            pan: Vec2::ZERO,
            is_playing: false,
            play_accum_sec: 0.0,
            fps_edit_buf: "12".to_string(),
            tony_art_layer: 1,
            tony_show_nodes: false,
            clip_show_frames_strip: true,
            active_stroke: None,
            undo_stack: Vec::new(),
            redo_stack: Vec::new(),
            status_toast: String::new(),
            last_cursor_send: 0.0,
        }
    }
}

impl EditorUiState {
    pub fn active_color_argb(&self) -> u32 {
        hsv_to_argb(self.color_hue, self.color_sat, self.color_val, 255)
    }

    pub fn set_color_from_argb(&mut self, argb: u32) {
        let [h, s, v] = argb_to_hsv(argb);
        self.color_hue = h;
        self.color_sat = s;
        self.color_val = v;
    }

    pub fn sync_fps_buf(&mut self, fps: u32) {
        self.fps_edit_buf = fps.to_string();
    }
}

pub enum EditorAction {
    BackHome,
    OpenScreen(AppScreen),
    SaveProject,
    ImportBrushFile,
    ExportFramePng,
    StrokeCommitted { frame_index: usize, layer_index: usize, stroke: DrawingStroke },
    CursorMoved { frame_index: usize, x: f32, y: f32, is_drawing: bool },
    UndoStrokeBroadcast { frame_index: usize, layer_index: usize, stroke_id: String },
    AddFrameBroadcast { insert_at: usize },
    ClearFrameBroadcast { frame_index: usize },
    AddLayerBroadcast { layer_name: String },
}

pub fn show_editor(
    ctx: &egui::Context,
    st: &mut EditorUiState,
    project: &mut AnimationProject,
    prefs: &mut AppPreferences,
    colors: &WorkspaceColors,
    peers: &[ConnectedPeer],
    coop_active: bool,
    dt_sec: f32,
) -> Vec<EditorAction> {
    let mut actions = Vec::new();
    if project.frames.is_empty() {
        project.frames.push(AnimationFrame::new(0));
    }
    if st.active_frame >= project.frames.len() {
        st.active_frame = project.frames.len() - 1;
    }
    if let Some(f) = project.frames.get(st.active_frame) {
        if st.active_layer >= f.layers.len() {
            st.active_layer = f.layers.len().saturating_sub(1);
        }
    }

    // Playback loop
    if st.is_playing && project.frames.len() > 1 {
        st.play_accum_sec += dt_sec;
        let frame_dur = 1.0 / project.fps.max(1) as f32;
        if st.play_accum_sec >= frame_dur {
            st.play_accum_sec -= frame_dur;
            st.active_frame = (st.active_frame + 1) % project.frames.len();
        }
        ctx.request_repaint();
    }

    // Keyboard shortcuts (non-conflicting when not typing)
    if !ctx.wants_keyboard_input() {
        ctx.input(|i| {
            if i.key_pressed(egui::Key::Space) {
                st.is_playing = !st.is_playing;
            }
            if i.key_pressed(egui::Key::P) { st.active_tool = ToolType::Pen; }
            if i.key_pressed(egui::Key::B) { st.active_tool = ToolType::Brush; }
            if i.key_pressed(egui::Key::E) { st.active_tool = ToolType::Eraser; }
            if i.key_pressed(egui::Key::L) { st.active_tool = ToolType::Lasso; }
            if i.key_pressed(egui::Key::G) { st.active_tool = ToolType::Bucket; }
            if i.key_pressed(egui::Key::I) { st.active_tool = ToolType::Eyedropper; }
            if i.key_pressed(egui::Key::U) { st.active_tool = ToolType::Line; }
            if i.key_pressed(egui::Key::R) { st.active_tool = ToolType::Rectangle; }
            if i.key_pressed(egui::Key::O) { st.active_tool = ToolType::Circle; }
            if i.key_pressed(egui::Key::T) { st.active_tool = ToolType::Text; }
            if i.key_pressed(egui::Key::F5) {
                if let Some(f) = project.frames.get_mut(st.active_frame) {
                    f.hold_count = (f.hold_count + 1).min(60);
                }
            }
            if i.key_pressed(egui::Key::F6) {
                let mut nf = project.frames[st.active_frame].clone();
                nf.id = uuid::Uuid::new_v4().to_string();
                nf.label = format!("{}", project.frames.len() + 1);
                let pos = st.active_frame + 1;
                project.frames.insert(pos, nf);
                st.active_frame = pos;
                actions.push(EditorAction::AddFrameBroadcast { insert_at: pos });
            }
            if i.key_pressed(egui::Key::F7) {
                let pos = st.active_frame + 1;
                project.frames.insert(pos, AnimationFrame::new(pos));
                st.active_frame = pos;
                actions.push(EditorAction::AddFrameBroadcast { insert_at: pos });
            }
            if i.modifiers.ctrl && i.key_pressed(egui::Key::Z) {
                perform_undo(st, project, &mut actions);
            }
            if i.modifiers.ctrl && i.key_pressed(egui::Key::Y) {
                perform_redo(st, project);
            }
        });
    }

    let ws = prefs.workspace_theme;
    let is_flax = ws == WorkspaceUiTheme::FlaxNeo;
    let is_clip = ws == WorkspaceUiTheme::ClipMode;
    let is_clip_neo = ws == WorkspaceUiTheme::ClipNex;
    let is_tony = ws == WorkspaceUiTheme::TonyMode;
    let thin_h = if is_clip { 26.0 } else { 32.0 };

    // 1. Top Slim Menu / Studio Header Bar
    egui::TopBottomPanel::top("ed_menu_bar")
        .exact_height(thin_h)
        .frame(Frame::none().fill(colors.header).inner_margin(Margin::symmetric(8.0, 2.0)).stroke(Stroke::new(1.0, colors.border)))
        .show(ctx, |ui| {
            ui.horizontal_centered(|ui| {
                if ui.small_button("←").on_hover_text("Home").clicked() {
                    actions.push(EditorAction::BackHome);
                }
                ui.label(RichText::new(format!("{} — {}", ws.display_name(), project.name)).strong().size(12.0).color(colors.text));
                ui.separator();
                if ui.small_button("Salvar").clicked() {
                    actions.push(EditorAction::SaveProject);
                }
                if ui.small_button("Desfazer").clicked() {
                    perform_undo(st, project, &mut actions);
                }
                if ui.small_button("Refazer").clicked() {
                    perform_redo(st, project);
                }
                if ui.small_button("Exportar PNG").clicked() {
                    actions.push(EditorAction::ExportFramePng);
                }
                // Quick studio mode switcher pill
                ui.separator();
                egui::ComboBox::from_id_salt("ws_mode_switch")
                    .selected_text(RichText::new(ws.display_name()).size(11.0))
                    .width(108.0)
                    .show_ui(ui, |ui| {
                        for m in WorkspaceUiTheme::all() {
                            ui.selectable_value(&mut prefs.workspace_theme, *m, m.display_name());
                        }
                    });
                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    if ui.small_button("⚙").clicked() {
                        actions.push(EditorAction::OpenScreen(AppScreen::Settings));
                    }
                    let net_lbl = if coop_active { format!("● {} online", peers.len() + 1) } else { "LAN".to_string() };
                    if ui.small_button(RichText::new(net_lbl).color(if coop_active { colors.accent } else { colors.text })).clicked() {
                        actions.push(EditorAction::OpenScreen(AppScreen::NetworkStudio));
                    }
                    if ui.small_button(if prefs.mirror_x { "Espelho ON" } else { "Espelho" }).clicked() {
                        prefs.mirror_x = !prefs.mirror_x;
                    }
                    if ui.small_button(if prefs.onion_skin { "Onion ON" } else { "Onion" }).clicked() {
                        prefs.onion_skin = !prefs.onion_skin;
                    }
                    // Unified single brush import button (.kpp / .sut / .abr)
                    if ui.small_button("Importar Pincel (.kpp/.sut/.abr)").clicked() {
                        actions.push(EditorAction::ImportBrushFile);
                    }
                });
            });
        });

    // 2. Flax Neo Authentic RIGHT-side Tool Strip vs Left Tool Strip (Clip/Tony/Kodanima/ClipNeo)
    if is_flax {
        egui::SidePanel::right("flax_tool_strip_right")
            .exact_width(38.0)
            .frame(Frame::none().fill(colors.panel).inner_margin(Margin::symmetric(3.0, 6.0)).stroke(Stroke::new(1.0, colors.border)))
            .show(ctx, |ui| render_thin_tool_strip(ui, st, colors));
    } else {
        egui::SidePanel::left("studio_tool_strip_left")
            .exact_width(if is_clip { 34.0 } else { 38.0 })
            .frame(Frame::none().fill(colors.panel).inner_margin(Margin::symmetric(2.0, 4.0)).stroke(Stroke::new(1.0, colors.border)))
            .show(ctx, |ui| render_thin_tool_strip(ui, st, colors));
    }

    // 3. Docked Panels per Mode
    if !is_clip_neo {
        // Sub-Tool + Tool Property + Color Wheel (Left on Clip/Tony/Kodanima)
        if !is_flax {
            let w = if is_clip { 196.0 } else { 184.0 };
            egui::SidePanel::left("studio_subtool_dock")
                .exact_width(w)
                .frame(Frame::none().fill(colors.panel).inner_margin(Margin::same(6.0)).stroke(Stroke::new(1.0, colors.border)))
                .show(ctx, |ui| {
                    render_subtool_and_color_dock(ui, st, colors, &mut actions);
                });
        }

        // Right Dock: Navigator + Layer Property + Layers/Folders (or Flax Properties)
        egui::SidePanel::right("studio_layers_dock")
            .exact_width(if is_clip { 206.0 } else { 198.0 })
            .frame(Frame::none().fill(colors.panel).inner_margin(Margin::same(6.0)).stroke(Stroke::new(1.0, colors.border)))
            .show(ctx, |ui| {
                if is_flax {
                    render_flax_properties(ui, st, project, colors);
                    ui.separator();
                } else {
                    render_navigator_panel(ui, st, project, colors);
                    ui.separator();
                }
                if is_tony {
                    render_tony_art_layers(ui, st, colors);
                    ui.separator();
                }
                render_layers_and_folders(ui, st, project, colors, &mut actions);
            });
    }

    // 4. Bottom Timeline (thin pro bar / Flax F5-F6-F7 / Clip Neo Frames Viewer)
    let tl_height = if is_clip_neo { 92.0 } else if prefs.timeline_layout == TimelineLayoutMode::Simple { 84.0 } else { 114.0 };
    egui::TopBottomPanel::bottom("studio_timeline")
        .exact_height(tl_height)
        .frame(Frame::none().fill(colors.panel).inner_margin(Margin::symmetric(8.0, 4.0)).stroke(Stroke::new(1.0, colors.border)))
        .show(ctx, |ui| {
            render_timeline(ui, st, project, colors, ws, &mut actions);
        });

    // 5. Central Interactive Canvas / Stage & Pasteboard
    egui::CentralPanel::default()
        .frame(Frame::none().fill(if is_flax { colors.pasteboard } else { colors.canvas_backdrop }))
        .show(ctx, |ui| {
            let full_rect = ui.available_rect_before_wrap();
            let resp = ui.allocate_rect(full_rect, Sense::click_and_drag());

            // Zoom with scroll wheel
            let scroll = ui.input(|i| i.raw_scroll_delta.y);
            if resp.hovered() && scroll.abs() > 0.1 {
                st.zoom = (st.zoom * (1.0 + scroll * 0.0015)).clamp(0.25, 8.0);
            }
            // Middle-button pan
            if resp.dragged_by(egui::PointerButton::Middle) {
                st.pan += resp.drag_delta();
            }

            let aspect = project.width.max(1) as f32 / project.height.max(1) as f32;
            let fit_h = (full_rect.height() - 28.0).max(120.0);
            let fit_w = (fit_h * aspect).min(full_rect.width() - 28.0).max(120.0);
            let base_w = fit_w * st.zoom;
            let base_h = (base_w / aspect).max(90.0);
            let paper_rect = Rect::from_center_size(full_rect.center() + st.pan, Vec2::new(base_w, base_h));

            let painter = ui.painter_at(full_rect);
            // Subtle drop shadow + paper fill
            painter.rect_filled(paper_rect.translate(Vec2::splat(3.0)), Rounding::ZERO, Color32::from_black_alpha(65));
            painter.rect_filled(paper_rect, Rounding::ZERO, argb_to_color32(project.background_argb));
            painter.rect_stroke(paper_rect, Rounding::ZERO, Stroke::new(1.0, colors.border));

            // Optional rulers (Clip Mode / Flax Neo)
            if prefs.show_rulers {
                painter.rect_filled(Rect::from_min_max(full_rect.min, Pos2::new(full_rect.right(), full_rect.top() + 14.0)), Rounding::ZERO, colors.header);
                painter.rect_filled(Rect::from_min_max(full_rect.min, Pos2::new(full_rect.left() + 14.0, full_rect.bottom())), Rounding::ZERO, colors.header);
            }

            let sx = paper_rect.width() / project.width.max(1) as f32;
            let sy = paper_rect.height() / project.height.max(1) as f32;

            // Onion skin (prev frame red tint, next frame cyan tint)
            if prefs.onion_skin {
                if st.active_frame > 0 {
                    draw_frame_strokes(&painter, &project.frames[st.active_frame - 1], paper_rect, sx, sy, Some(Color32::from_rgba_unmultiplied(235, 65, 65, 68)));
                }
                if st.active_frame + 1 < project.frames.len() {
                    draw_frame_strokes(&painter, &project.frames[st.active_frame + 1], paper_rect, sx, sy, Some(Color32::from_rgba_unmultiplied(40, 175, 240, 62)));
                }
            }

            // Active frame strokes
            if let Some(frame) = project.frames.get(st.active_frame) {
                draw_frame_strokes(&painter, frame, paper_rect, sx, sy, None);
            }

            // Pointer drawing on paper (primary button)
            let primary_down = ui.input(|i| i.pointer.primary_down());
            if let Some(pos) = resp.interact_pointer_pos() {
                let cx = (pos.x - paper_rect.left()) / sx;
                let cy = (pos.y - paper_rect.top()) / sy;
                let now_t = ctx.input(|i| i.time);
                if coop_active && now_t - st.last_cursor_send > 0.06 {
                    st.last_cursor_send = now_t;
                    actions.push(EditorAction::CursorMoved {
                        frame_index: st.active_frame,
                        x: cx,
                        y: cy,
                        is_drawing: primary_down,
                    });
                }

                if resp.drag_started_by(egui::PointerButton::Primary) {
                    if st.active_tool == ToolType::Eyedropper {
                        // Sample active stroke color nearest pointer
                        if let Some(layer) = project.frames.get(st.active_frame).and_then(|f| f.layers.get(st.active_layer)) {
                            if let Some(hit) = layer.strokes.iter().rev().find(|s| s.points.iter().any(|p| (p.x - cx).hypot(p.y - cy) < 16.0)) {
                                st.set_color_from_argb(hit.color_argb);
                                st.status_toast = "Cor capturada".to_string();
                            }
                        }
                    } else {
                        let col = if st.active_tool == ToolType::Eraser { 0xFFFFFFFF } else { st.active_color_argb() };
                        let mut ds = DrawingStroke::new(
                            prefs.user.id.clone(),
                            st.active_tool,
                            col,
                            st.brush_size,
                            st.opacity,
                            st.active_brush_idx as i32,
                        );
                        ds.points.push(StrokePoint { x: cx, y: cy, pressure: 1.0 });
                        st.active_stroke = Some(ds);
                    }
                } else if resp.dragged_by(egui::PointerButton::Primary) {
                    if let Some(ref mut ds) = st.active_stroke {
                        if matches!(ds.tool, ToolType::Line | ToolType::Rectangle | ToolType::Circle) {
                            if ds.points.len() >= 2 {
                                ds.points[1] = StrokePoint { x: cx, y: cy, pressure: 1.0 };
                            } else {
                                ds.points.push(StrokePoint { x: cx, y: cy, pressure: 1.0 });
                            }
                        } else {
                            ds.points.push(StrokePoint { x: cx, y: cy, pressure: 1.0 });
                        }
                    }
                }
            }

            if resp.drag_stopped_by(egui::PointerButton::Primary) {
                if let Some(mut ds) = st.active_stroke.take() {
                    if ds.tool == ToolType::Lasso && ds.points.len() >= 3 {
                        let poly: Vec<[f32; 2]> = ds.points.iter().map(|p| [p.x, p.y]).collect();
                        let erase_out = st.erase_outside_lasso;
                        if let Some(layer) = project.frames.get_mut(st.active_frame).and_then(|f| f.layers.get_mut(st.active_layer)) {
                            for s in &mut layer.strokes {
                                s.points.retain(|pt| {
                                    let inside = point_in_poly(pt.x, pt.y, &poly);
                                    if erase_out { inside } else { !inside }
                                });
                            }
                            layer.strokes.retain(|s| s.points.len() >= 2);
                        }
                    } else if ds.tool == ToolType::Eraser {
                        let r = ds.brush_size.max(8.0) * 1.1;
                        if let Some(layer) = project.frames.get_mut(st.active_frame).and_then(|f| f.layers.get_mut(st.active_layer)) {
                            for s in &mut layer.strokes {
                                s.points.retain(|pt| !ds.points.iter().any(|ep| (ep.x - pt.x).hypot(ep.y - pt.y) < r));
                            }
                            layer.strokes.retain(|s| s.points.len() >= 2);
                        }
                    } else if !ds.points.is_empty() {
                        // Apply Rust stabilizer from kodanima_core
                        if !matches!(ds.tool, ToolType::Line | ToolType::Rectangle | ToolType::Circle) && ds.points.len() >= 3 {
                            let mut flat = Vec::with_capacity(ds.points.len() * 3);
                            for p in &ds.points {
                                flat.push(p.x);
                                flat.push(p.y);
                                flat.push(p.pressure);
                            }
                            let smoothed = stabilize_and_correct_stroke_xyp(&flat, st.stabilization, st.post_correction, st.anti_alias);
                            ds.points = smoothed
                                .chunks_exact(3)
                                .map(|c| StrokePoint { x: c[0], y: c[1], pressure: c[2] })
                                .collect();
                        }
                        if let Some(layer) = project.frames.get_mut(st.active_frame).and_then(|f| f.layers.get_mut(st.active_layer)) {
                            if !layer.locked && !layer.is_folder {
                                layer.strokes.push(ds.clone());
                                st.undo_stack.push((st.active_frame, st.active_layer, ds.clone()));
                                st.redo_stack.clear();
                                actions.push(EditorAction::StrokeCommitted {
                                    frame_index: st.active_frame,
                                    layer_index: st.active_layer,
                                    stroke: ds.clone(),
                                });
                                // Mirror X optional twin stroke
                                if prefs.mirror_x {
                                    let mut mirrored = ds;
                                    mirrored.id = uuid::Uuid::new_v4().to_string();
                                    let pw = project.width as f32;
                                    for p in &mut mirrored.points {
                                        p.x = pw - p.x;
                                    }
                                    layer.strokes.push(mirrored.clone());
                                    actions.push(EditorAction::StrokeCommitted {
                                        frame_index: st.active_frame,
                                        layer_index: st.active_layer,
                                        stroke: mirrored,
                                    });
                                }
                            }
                        }
                    }
                }
            }

            // Mirror center guideline
            if prefs.mirror_x {
                let cx = paper_rect.center().x;
                painter.line_segment(
                    [Pos2::new(cx, paper_rect.top()), Pos2::new(cx, paper_rect.bottom())],
                    Stroke::new(1.0, colors.accent.linear_multiply(0.5)),
                );
            }

            // Active stroke preview
            if let Some(ref ds) = st.active_stroke {
                draw_single_stroke(&painter, ds, paper_rect, sx, sy, if ds.tool == ToolType::Lasso { Some(colors.accent) } else { None });
            }

            // Remote Android / Desktop live peer cursors!
            for p in peers {
                if p.cursor_frame == st.active_frame {
                    let pos = Pos2::new(paper_rect.left() + p.cursor_x * sx, paper_rect.top() + p.cursor_y * sy);
                    let pc = argb_to_color32(p.avatar_color);
                    painter.circle_stroke(pos, if p.is_drawing { 7.0 } else { 5.0 }, Stroke::new(2.0, pc));
                    painter.text(pos + Vec2::new(10.0, -10.0), egui::Align2::LEFT_BOTTOM, &p.name, egui::FontId::proportional(11.0), pc);
                }
            }

            // Bottom-left compact zoom/status pill
            let hud_pos = Pos2::new(full_rect.left() + 20.0, full_rect.bottom() - 8.0);
            painter.text(
                hud_pos,
                egui::Align2::LEFT_BOTTOM,
                format!(
                    "{:.0}% • {}x{} • {} FPS • Stab:{} {}",
                    st.zoom * 100.0,
                    project.width,
                    project.height,
                    project.fps,
                    st.stabilization,
                    st.status_toast
                ),
                egui::FontId::proportional(11.0),
                colors.text_dim,
            );
        });

    actions
}

fn render_thin_tool_strip(ui: &mut egui::Ui, st: &mut EditorUiState, colors: &WorkspaceColors) {
    egui::ScrollArea::vertical().show(ui, |ui| {
        ui.vertical_centered(|ui| {
            for tool in ToolType::all() {
                let sel = st.active_tool == *tool;
                let (rect, resp) = ui.allocate_exact_size(Vec2::splat(28.0), Sense::click());
                if sel {
                    ui.painter().rect_filled(rect, Rounding::same(4.0), colors.accent);
                } else if resp.hovered() {
                    ui.painter().rect_filled(rect, Rounding::same(4.0), colors.panel_alt);
                }
                draw_tool_icon(ui.painter(), rect.shrink(4.0), *tool, if sel { colors.accent_fg } else { colors.text });
                if resp.on_hover_text(format!("{} ({})", tool.label_pt(), tool.shortcut_hint())).clicked() {
                    st.active_tool = *tool;
                }
                ui.add_space(2.0);
            }
        });
    });
}

fn render_subtool_and_color_dock(
    ui: &mut egui::Ui,
    st: &mut EditorUiState,
    colors: &WorkspaceColors,
    actions: &mut Vec<EditorAction>,
) {
    ui.label(RichText::new(format!("Sub Tool [{}]", st.active_tool.label_pt())).strong().size(11.5).color(colors.text));
    ui.horizontal_wrapped(|ui| {
        for cat in ["Pen", "Marker", "Brush", "Eraser"] {
            if ui.selectable_label(st.brush_category == cat, cat).clicked() {
                st.brush_category = cat.to_string();
            }
        }
    });

    // Sub-Tool list with live Rust stroke waveform previews
    egui::ScrollArea::vertical().max_height(140.0).show(ui, |ui| {
        let mut selected_idx = None;
        for (idx, br) in st.brushes.iter().enumerate() {
            if br.category != st.brush_category && st.brush_category != "All" {
                continue;
            }
            let sel = st.active_brush_idx == idx;
            let (rect, resp) = ui.allocate_exact_size(Vec2::new(ui.available_width(), 28.0), Sense::click());
            ui.painter().rect_filled(rect, Rounding::same(4.0), if sel { colors.accent.linear_multiply(0.32) } else { colors.panel_alt });
            // Draw stroke waveform from kodanima_core
            let wf = compute_stroke_waveform(br.size, br.hardness, br.stabilization, br.anti_alias, br.taper, 1.0, 20);
            let pts: Vec<Pos2> = wf.chunks_exact(3).map(|c| {
                Pos2::new(rect.left() + 6.0 + c[0] * 54.0, rect.top() + c[1] * rect.height())
            }).collect();
            if pts.len() >= 2 {
                ui.painter().add(egui::Shape::line(pts, Stroke::new((br.size * 0.22).clamp(1.2, 4.0), colors.text)));
            }
            ui.painter().text(
                Pos2::new(rect.left() + 68.0, rect.center().y),
                egui::Align2::LEFT_CENTER,
                &br.name,
                egui::FontId::proportional(11.0),
                colors.text,
            );
            if resp.clicked() {
                selected_idx = Some(idx);
            }
            ui.add_space(2.0);
        }
        if let Some(i) = selected_idx {
            st.active_brush_idx = i;
            let br = &st.brushes[i];
            st.brush_size = br.size;
            st.stabilization = br.stabilization;
            st.anti_alias = br.anti_alias;
        }
    });

    if ui.small_button("+ Importar (.kpp/.sut/.abr)").clicked() {
        actions.push(EditorAction::ImportBrushFile);
    }

    ui.separator();
    ui.label(RichText::new("Tool Property").strong().size(11.5).color(colors.text));
    ui.add(egui::Slider::new(&mut st.brush_size, 1.0..=120.0).text("Tam."));
    ui.add(egui::Slider::new(&mut st.opacity, 0.05..=1.0).text("Opac."));
    ui.add(egui::Slider::new(&mut st.stabilization, 0..=100).text("Stab."));
    ui.add(egui::Slider::new(&mut st.post_correction, 0..=10).text("Corr."));
    if st.active_tool == ToolType::Lasso {
        ui.checkbox(&mut st.erase_outside_lasso, "Laço apaga FORA");
    }

    ui.separator();
    ui.label(RichText::new("Color Wheel (HSV)").strong().size(11.5).color(colors.text));
    let mut c32 = argb_to_color32(st.active_color_argb());
    ui.horizontal(|ui| {
        if ui.color_edit_button_srgba(&mut c32).changed() {
            st.set_color_from_argb(color32_to_argb(c32));
        }
        ui.label(RichText::new(format!("H:{:.0} S:{:.0}% V:{:.0}%", st.color_hue, st.color_sat * 100.0, st.color_val * 100.0)).size(10.5).color(colors.text_dim));
    });
    ui.add(egui::Slider::new(&mut st.color_hue, 0.0..=360.0).text("H"));
    ui.add(egui::Slider::new(&mut st.color_sat, 0.0..=1.0).text("S"));
    ui.add(egui::Slider::new(&mut st.color_val, 0.0..=1.0).text("V"));
}

fn render_navigator_panel(ui: &mut egui::Ui, st: &mut EditorUiState, project: &AnimationProject, colors: &WorkspaceColors) {
    ui.horizontal(|ui| {
        ui.label(RichText::new("Navigator").strong().size(11.5).color(colors.text));
        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
            if ui.small_button("100%").clicked() {
                st.zoom = 1.0;
                st.pan = Vec2::ZERO;
            }
        });
    });
    let (nav_rect, _) = ui.allocate_exact_size(Vec2::new(ui.available_width(), 64.0), Sense::hover());
    ui.painter().rect_filled(nav_rect, Rounding::same(4.0), Color32::WHITE);
    ui.painter().rect_stroke(nav_rect, Rounding::same(4.0), Stroke::new(1.0, colors.border));
    let [l, t, r, b] = compute_navigator_viewport_rect(st.zoom, st.pan.x, st.pan.y, project.width as f32, project.height as f32);
    let vp = Rect::from_min_max(
        Pos2::new(nav_rect.left() + l * nav_rect.width(), nav_rect.top() + t * nav_rect.height()),
        Pos2::new(nav_rect.left() + r * nav_rect.width(), nav_rect.top() + b * nav_rect.height()),
    );
    ui.painter().rect_stroke(vp, Rounding::ZERO, Stroke::new(1.5, colors.playhead));
    ui.add(egui::Slider::new(&mut st.zoom, 0.25..=6.0).text("Zoom"));
}

fn render_tony_art_layers(ui: &mut egui::Ui, st: &mut EditorUiState, colors: &WorkspaceColors) {
    ui.label(RichText::new("Art Layers (Tony Mode)").strong().size(11.5).color(colors.accent));
    ui.horizontal(|ui| {
        for (id, lbl) in [(0, "OV"), (1, "LA"), (2, "CA"), (3, "UL")] {
            ui.selectable_value(&mut st.tony_art_layer, id, lbl);
        }
    });
    ui.checkbox(&mut st.tony_show_nodes, "Node View / Peg");
}

fn render_flax_properties(ui: &mut egui::Ui, st: &mut EditorUiState, project: &mut AnimationProject, colors: &WorkspaceColors) {
    ui.label(RichText::new("Properties (Flax Neo)").strong().size(11.5).color(colors.accent));
    ui.horizontal(|ui| {
        ui.label("FPS:");
        if ui.add(egui::TextEdit::singleline(&mut st.fps_edit_buf).desired_width(48.0)).lost_focus() {
            if let Ok(fps) = st.fps_edit_buf.trim().parse::<u32>() {
                project.fps = fps.clamp(1, 120);
            }
            st.fps_edit_buf = project.fps.to_string();
        }
    });
    ui.add(egui::Slider::new(&mut st.brush_size, 1.0..=120.0).text("Tam."));
    ui.add(egui::Slider::new(&mut st.opacity, 0.05..=1.0).text("Opac."));
}

fn render_layers_and_folders(
    ui: &mut egui::Ui,
    st: &mut EditorUiState,
    project: &mut AnimationProject,
    colors: &WorkspaceColors,
    actions: &mut Vec<EditorAction>,
) {
    ui.horizontal(|ui| {
        ui.label(RichText::new("Camadas & Pastas").strong().size(11.5).color(colors.text));
        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
            if ui.small_button("📁").on_hover_text("Nova Pasta").clicked() {
                if let Some(f) = project.frames.get_mut(st.active_frame) {
                    let name = format!("Pasta {}", f.layers.len() + 1);
                    f.layers.push(Layer::new_folder(name));
                }
            }
            if ui.small_button("+").on_hover_text("Nova Camada").clicked() {
                if let Some(f) = project.frames.get_mut(st.active_frame) {
                    let name = format!("Camada {}", f.layers.len() + 1);
                    f.layers.push(Layer::new_drawing(name.clone()));
                    st.active_layer = f.layers.len() - 1;
                    actions.push(EditorAction::AddLayerBroadcast { layer_name: name });
                }
            }
        });
    });

    if let Some(frame) = project.frames.get_mut(st.active_frame) {
        if let Some(active) = frame.layers.get_mut(st.active_layer) {
            ui.horizontal(|ui| {
                egui::ComboBox::from_id_salt("blend_cb")
                    .selected_text(active.blend_mode.label())
                    .width(92.0)
                    .show_ui(ui, |ui| {
                        for bm in BlendModeKind::all() {
                            ui.selectable_value(&mut active.blend_mode, *bm, bm.label());
                        }
                    });
                ui.add(egui::Slider::new(&mut active.opacity, 0.0..=1.0).show_value(false));
            });
            ui.horizontal(|ui| {
                ui.checkbox(&mut active.border_enabled, "Borda");
                ui.checkbox(&mut active.tone_enabled, "Tone");
                ui.checkbox(&mut active.is_reference, "Ref");
            });
        }
        ui.separator();
        egui::ScrollArea::vertical().show(ui, |ui| {
            let mut del_idx = None;
            for (i, layer) in frame.layers.iter_mut().enumerate().rev() {
                let sel = i == st.active_layer;
                Frame::none()
                    .fill(if sel { colors.accent.linear_multiply(0.28) } else { colors.panel_alt })
                    .rounding(Rounding::same(4.0))
                    .inner_margin(Margin::symmetric(6.0, 3.0))
                    .show(ui, |ui| {
                        ui.horizontal(|ui| {
                            if ui.small_button(if layer.visible { "👁" } else { "—" }).clicked() {
                                layer.visible = !layer.visible;
                            }
                            let prefix = if layer.is_folder { "📁 " } else if layer.parent_folder_id.is_some() { "  ↳ " } else { "" };
                            if ui.selectable_label(sel, format!("{}{}", prefix, layer.name)).clicked() {
                                st.active_layer = i;
                            }
                            ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                                if ui.small_button("🗑").clicked() {
                                    del_idx = Some(i);
                                }
                                if ui.small_button(if layer.locked { "🔒" } else { "🔓" }).clicked() {
                                    layer.locked = !layer.locked;
                                }
                            });
                        });
                    });
                ui.add_space(2.0);
            }
            if let Some(di) = del_idx {
                if frame.layers.len() > 1 {
                    frame.layers.remove(di);
                    if st.active_layer >= frame.layers.len() {
                        st.active_layer = frame.layers.len() - 1;
                    }
                }
            }
        });
    }
}

fn render_timeline(
    ui: &mut egui::Ui,
    st: &mut EditorUiState,
    project: &mut AnimationProject,
    colors: &WorkspaceColors,
    ws: WorkspaceUiTheme,
    actions: &mut Vec<EditorAction>,
) {
    ui.horizontal(|ui| {
        if ui.small_button("⏮").clicked() { st.active_frame = 0; }
        let (play_rect, play_resp) = ui.allocate_exact_size(Vec2::splat(26.0), Sense::click());
        ui.painter().rect_filled(play_rect, Rounding::same(5.0), colors.accent);
        draw_play_icon(ui.painter(), play_rect.shrink(5.0), colors.accent_fg, st.is_playing);
        if play_resp.clicked() { st.is_playing = !st.is_playing; }
        if ui.small_button("⏭").clicked() { st.active_frame = project.frames.len().saturating_sub(1); }

        ui.separator();
        ui.label(RichText::new("FPS:").size(11.0).color(colors.text_dim));
        if ui.add(egui::TextEdit::singleline(&mut st.fps_edit_buf).desired_width(36.0)).lost_focus() {
            if let Ok(fps) = st.fps_edit_buf.trim().parse::<u32>() {
                project.fps = fps.clamp(1, 120);
            }
            st.fps_edit_buf = project.fps.to_string();
        }
        ui.separator();
        if ui.small_button("+ Quadro (F6)").clicked() {
            let pos = st.active_frame + 1;
            project.frames.insert(pos, AnimationFrame::new(pos));
            st.active_frame = pos;
            actions.push(EditorAction::AddFrameBroadcast { insert_at: pos });
        }
        if ws == WorkspaceUiTheme::FlaxNeo && ui.small_button("F5 +Hold").clicked() {
            if let Some(f) = project.frames.get_mut(st.active_frame) {
                f.hold_count = (f.hold_count + 1).min(60);
            }
        }
        if ui.small_button("Duplicar").clicked() {
            let mut copy = project.frames[st.active_frame].clone();
            copy.id = uuid::Uuid::new_v4().to_string();
            copy.label = format!("{}", project.frames.len() + 1);
            let pos = st.active_frame + 1;
            project.frames.insert(pos, copy);
            st.active_frame = pos;
        }
        if ui.small_button("Limpar").clicked() {
            if let Some(f) = project.frames.get_mut(st.active_frame) {
                for l in &mut f.layers { l.strokes.clear(); }
                actions.push(EditorAction::ClearFrameBroadcast { frame_index: st.active_frame });
            }
        }
        if project.frames.len() > 1 && ui.small_button("Excluir").clicked() {
            project.frames.remove(st.active_frame);
            if st.active_frame >= project.frames.len() { st.active_frame = project.frames.len() - 1; }
        }
    });
    ui.add_space(4.0);
    egui::ScrollArea::horizontal().show(ui, |ui| {
        ui.horizontal(|ui| {
            for (i, frame) in project.frames.iter().enumerate() {
                let sel = i == st.active_frame;
                let (rect, resp) = ui.allocate_exact_size(Vec2::new(56.0, 44.0), Sense::click());
                ui.painter().rect_filled(rect, Rounding::same(5.0), if sel { colors.timeline_sel } else { colors.panel_alt });
                ui.painter().rect_stroke(rect, Rounding::same(5.0), Stroke::new(if sel { 2.0 } else { 1.0 }, if sel { colors.playhead } else { colors.border }));
                ui.painter().text(rect.center(), egui::Align2::CENTER_CENTER, format!("{}", i + 1), egui::FontId::proportional(13.0), colors.text);
                if frame.hold_count > 1 {
                    ui.painter().text(rect.right_bottom() - Vec2::new(4.0, 2.0), egui::Align2::RIGHT_BOTTOM, format!("{}x", frame.hold_count), egui::FontId::proportional(9.5), colors.text_dim);
                }
                if resp.clicked() {
                    st.active_frame = i;
                }
                ui.add_space(4.0);
            }
        });
    });
}

fn draw_frame_strokes(
    painter: &egui::Painter,
    frame: &AnimationFrame,
    paper_rect: Rect,
    sx: f32,
    sy: f32,
    tint: Option<Color32>,
) {
    for layer in &frame.layers {
        if !layer.visible || layer.is_folder {
            continue;
        }
        for ds in &layer.strokes {
            draw_single_stroke(painter, ds, paper_rect, sx, sy, tint);
        }
    }
}

fn draw_single_stroke(
    painter: &egui::Painter,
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
        Color32::from_rgba_unmultiplied(base.r(), base.g(), base.b(), ((base.a() as f32) * ds.opacity.clamp(0.05, 1.0)) as u8)
    });
    let width = (ds.brush_size * sx).max(1.0);
    let to_pos = |p: &StrokePoint| Pos2::new(paper_rect.left() + p.x * sx, paper_rect.top() + p.y * sy);
    match ds.tool {
        ToolType::Line if ds.points.len() >= 2 => {
            painter.line_segment([to_pos(&ds.points[0]), to_pos(&ds.points[ds.points.len() - 1])], Stroke::new(width, col));
        }
        ToolType::Rectangle if ds.points.len() >= 2 => {
            let r = Rect::from_two_pos(to_pos(&ds.points[0]), to_pos(&ds.points[ds.points.len() - 1]));
            painter.rect_stroke(r, Rounding::ZERO, Stroke::new(width, col));
        }
        ToolType::Circle if ds.points.len() >= 2 => {
            let a = to_pos(&ds.points[0]);
            let b = to_pos(&ds.points[ds.points.len() - 1]);
            painter.circle_stroke(a, a.distance(b), Stroke::new(width, col));
        }
        _ => {
            if ds.points.len() == 1 {
                painter.circle_filled(to_pos(&ds.points[0]), width * 0.5, col);
            } else {
                let pts: Vec<Pos2> = ds.points.iter().map(to_pos).collect();
                painter.add(egui::Shape::line(pts, Stroke::new(width, col)));
            }
        }
    }
}

fn perform_undo(st: &mut EditorUiState, project: &mut AnimationProject, actions: &mut Vec<EditorAction>) {
    if let Some((fi, li, ds)) = st.undo_stack.pop() {
        if let Some(layer) = project.frames.get_mut(fi).and_then(|f| f.layers.get_mut(li)) {
            layer.strokes.retain(|s| s.id != ds.id);
        }
        actions.push(EditorAction::UndoStrokeBroadcast {
            frame_index: fi,
            layer_index: li,
            stroke_id: ds.id.clone(),
        });
        st.redo_stack.push((fi, li, ds));
    }
}

fn perform_redo(st: &mut EditorUiState, project: &mut AnimationProject) {
    if let Some((fi, li, ds)) = st.redo_stack.pop() {
        if let Some(layer) = project.frames.get_mut(fi).and_then(|f| f.layers.get_mut(li)) {
            layer.strokes.push(ds.clone());
        }
        st.undo_stack.push((fi, li, ds));
    }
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
