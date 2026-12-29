//! Full Kodanima Android-parity 2D Animation Studio Editor in Rust:
//! - ALL 5 workspace modes: Kodanima Mod, Tony Mode, Clip Mode EX, Clip Neo, Flax Neo
//! - Embedded `resvg` RGBA8 SVG icons (`EmbeddedUiAtlas`) — zero clipped labels or missing glyphs
//! - Animated collapsible docks & timeline (`ChromeOsUiAnimations`)
//! - Authentic circular HSV Color Wheel + inner SV square + FG/BG swatches + Swap (`X`)
//! - Draggable **Bandeja Flutuante** quick dock over the canvas + Brush Studio + Filters Modal
//! - Real stylus/tablet pressure (`StylusTracker`) + variable-width inked strokes + live pressure meter
//! - Professional Timeline with mini drawn-frame thumbnails, playhead bar, loop, F5/F6/F7 & typed FPS
//! - Live `module_orchestrator` pen-up/stroke tracking & live Android coop peer cursors

use desktop_ui::{ChromeOsUiAnimations, EmbeddedIcon, EmbeddedUiAtlas};
use egui::{
    Align, Align2, Button, Color32, Frame, Layout, Margin, Pos2, Rect, RichText, Rounding, Sense,
    Shape, Stroke, Vec2,
};
use kodanima_core::module_orchestrator;
use kodanima_core::workspace_studio::{
    argb_to_hsv, compute_navigator_viewport_rect, compute_stroke_waveform, hsv_to_argb,
    stabilize_and_correct_stroke_xyp,
};

use crate::models::{
    AnimationFrame, AnimationProject, AppPreferences, AppScreen, BlendModeKind, BrushPreset,
    ConnectedPeer, DrawingStroke, Layer, StrokePoint, TimelineLayoutMode, ToolType,
    WorkspaceUiTheme,
};
use crate::stylus::{draw_variable_width_stroke, StylusTracker};
use crate::theme::{argb_to_color32, WorkspaceColors};
use crate::ui_widgets::{
    apply_filter_to_argb, draw_hsv_color_wheel, icon_button, show_brush_studio_drawer,
    show_filter_modal, slim_slider_f32, slim_slider_i32, tool_to_embedded_icon, FilterDialogState,
    FloatingQuickDockState, PaletteTrayState,
};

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
    pub bg_color_argb: u32,
    pub zoom: f32,
    pub pan: Vec2,
    pub is_playing: bool,
    pub loop_playback: bool,
    pub play_accum_sec: f32,
    pub fps_edit_buf: String,
    pub tony_art_layer: usize,
    pub tony_show_nodes: bool,
    pub left_dock_open: bool,
    pub right_dock_open: bool,
    pub timeline_open: bool,
    pub quick_dock: FloatingQuickDockState,
    pub filter_state: FilterDialogState,
    pub stylus: StylusTracker,
    pub active_stroke: Option<DrawingStroke>,
    pub undo_stack: Vec<(usize, usize, DrawingStroke)>,
    pub redo_stack: Vec<(usize, usize, DrawingStroke)>,
    pub status_toast: String,
    pub toast_timer_sec: f32,
    pub last_cursor_send: f64,
    pub pending_move_stroke_idx: Option<usize>,
    pub last_drag_canvas_pos: Option<Pos2>,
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
            bg_color_argb: 0xFFFFFFFF,
            zoom: 1.0,
            pan: Vec2::ZERO,
            is_playing: false,
            loop_playback: true,
            play_accum_sec: 0.0,
            fps_edit_buf: "24".to_string(),
            tony_art_layer: 1,
            tony_show_nodes: false,
            left_dock_open: true,
            right_dock_open: true,
            timeline_open: true,
            quick_dock: FloatingQuickDockState::default(),
            filter_state: FilterDialogState::default(),
            stylus: StylusTracker::default(),
            active_stroke: None,
            undo_stack: Vec::new(),
            redo_stack: Vec::new(),
            status_toast: String::new(),
            toast_timer_sec: 0.0,
            last_cursor_send: 0.0,
            pending_move_stroke_idx: None,
            last_drag_canvas_pos: None,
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

    pub fn notify(&mut self, msg: impl Into<String>) {
        self.status_toast = msg.into();
        self.toast_timer_sec = 3.2;
    }
}

pub enum EditorAction {
    BackHome,
    OpenScreen(AppScreen),
    SaveProject,
    ImportBrushFile,
    ToggleRustModules,
    ExportFramePng,
    StrokeCommitted { frame_index: usize, layer_index: usize, stroke: DrawingStroke },
    CursorMoved { frame_index: usize, x: f32, y: f32, is_drawing: bool },
    UndoStrokeBroadcast { frame_index: usize, layer_index: usize, stroke_id: String },
    AddFrameBroadcast { insert_at: usize },
    ClearFrameBroadcast { frame_index: usize },
    AddLayerBroadcast { layer_name: String },
}

#[allow(clippy::too_many_arguments)]
pub fn show_editor(
    ctx: &egui::Context,
    st: &mut EditorUiState,
    project: &mut AnimationProject,
    prefs: &mut AppPreferences,
    palette_tray: &mut PaletteTrayState,
    anims: &mut ChromeOsUiAnimations,
    atlas: &EmbeddedUiAtlas,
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

    if st.toast_timer_sec > 0.0 {
        st.toast_timer_sec = (st.toast_timer_sec - dt_sec).max(0.0);
        if st.toast_timer_sec == 0.0 {
            st.status_toast.clear();
        } else {
            ctx.request_repaint();
        }
    }

    // Drive smooth animated dock & timeline widths
    anims.left_dock.set_target(if st.left_dock_open { 1.0 } else { 0.0 });
    anims.right_dock.set_target(if st.right_dock_open { 1.0 } else { 0.0 });
    anims.timeline_open.set_target(if st.timeline_open { 1.0 } else { 0.0 });

    // Playback loop
    if st.is_playing && project.frames.len() > 1 {
        st.play_accum_sec += dt_sec;
        let frame_dur = 1.0 / project.fps.max(1) as f32;
        if st.play_accum_sec >= frame_dur {
            st.play_accum_sec -= frame_dur;
            if st.active_frame + 1 < project.frames.len() {
                st.active_frame += 1;
            } else if st.loop_playback {
                st.active_frame = 0;
            } else {
                st.is_playing = false;
            }
        }
        ctx.request_repaint();
    }

    // Keyboard shortcuts
    if !ctx.wants_keyboard_input() {
        ctx.input(|i| {
            if i.key_pressed(egui::Key::Space) { st.is_playing = !st.is_playing; }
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
            if i.key_pressed(egui::Key::X) {
                let cur = st.active_color_argb();
                st.set_color_from_argb(st.bg_color_argb);
                st.bg_color_argb = cur;
            }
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
            if i.key_pressed(egui::Key::OpenBracket) {
                st.brush_size = (st.brush_size - 2.0).max(1.0);
            }
            if i.key_pressed(egui::Key::CloseBracket) {
                st.brush_size = (st.brush_size + 2.0).min(120.0);
            }
            if i.key_pressed(egui::Key::ArrowLeft) && st.active_frame > 0 {
                st.active_frame -= 1;
            }
            if i.key_pressed(egui::Key::ArrowRight) && st.active_frame + 1 < project.frames.len() {
                st.active_frame += 1;
            }
            if i.key_pressed(egui::Key::Home) {
                st.active_frame = 0;
            }
            if i.key_pressed(egui::Key::End) {
                st.active_frame = project.frames.len().saturating_sub(1);
            }
            if i.key_pressed(egui::Key::Num0) {
                st.zoom = 1.0;
                st.pan = Vec2::ZERO;
            }
            if i.key_pressed(egui::Key::V) { st.active_tool = ToolType::SelectionArrow; }
            if i.modifiers.ctrl && i.key_pressed(egui::Key::S) {
                actions.push(EditorAction::SaveProject);
            }
            if i.modifiers.ctrl && i.modifiers.shift && i.key_pressed(egui::Key::Z) {
                perform_redo(st, project);
            } else if i.modifiers.ctrl && i.key_pressed(egui::Key::Z) {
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

    // 1. Slim Studio Menu Bar (matches Clip Studio Paint EX / Kodanima PC)
    egui::TopBottomPanel::top("ed_menu_bar")
        .exact_height(24.0)
        .frame(
            Frame::none()
                .fill(colors.header)
                .inner_margin(Margin::symmetric(8.0, 2.0))
                .stroke(Stroke::new(1.0, colors.border)),
        )
        .show(ctx, |ui| {
            egui::menu::bar(ui, |ui| {
                ui.menu_button(RichText::new("Arquivo").size(11.0).color(colors.text), |ui| {
                    if ui.button("Salvar Projeto (Ctrl+S)").clicked() { actions.push(EditorAction::SaveProject); ui.close_menu(); }
                    if ui.button("Exportar Quadro PNG").clicked() { actions.push(EditorAction::ExportFramePng); ui.close_menu(); }
                    ui.separator();
                    if ui.button("Voltar para Home").clicked() { actions.push(EditorAction::BackHome); ui.close_menu(); }
                });
                ui.menu_button(RichText::new("Editar").size(11.0).color(colors.text), |ui| {
                    if ui.button("Desfazer (Ctrl+Z)").clicked() { perform_undo(st, project, &mut actions); ui.close_menu(); }
                    if ui.button("Refazer (Ctrl+Y)").clicked() { perform_redo(st, project); ui.close_menu(); }
                });
                ui.menu_button(RichText::new("Animação").size(11.0).color(colors.text), |ui| {
                    if ui.button("Novo Quadro Vazio (F7)").clicked() {
                        let pos = st.active_frame + 1;
                        project.frames.insert(pos, AnimationFrame::new(pos));
                        st.active_frame = pos;
                        actions.push(EditorAction::AddFrameBroadcast { insert_at: pos });
                        ui.close_menu();
                    }
                    if ui.button("Duplicar Quadro (F6)").clicked() {
                        let mut nf = project.frames[st.active_frame].clone();
                        nf.id = uuid::Uuid::new_v4().to_string();
                        let pos = st.active_frame + 1;
                        project.frames.insert(pos, nf);
                        st.active_frame = pos;
                        ui.close_menu();
                    }
                    if ui.checkbox(&mut prefs.onion_skin, "Onion Skin").changed() { ui.close_menu(); }
                });
                ui.menu_button(RichText::new("Filtro").size(11.0).color(colors.text), |ui| {
                    if ui.button("Ajustar Brilho / Saturação / Matiz / Sépia...").clicked() {
                        st.quick_dock.filter_modal_open = true;
                        ui.close_menu();
                    }
                });
                ui.menu_button(RichText::new("Janela").size(11.0).color(colors.text), |ui| {
                    ui.checkbox(&mut st.left_dock_open, "Painel Esquerdo (Pincéis & Cor)");
                    ui.checkbox(&mut st.right_dock_open, "Painel Direito (Navigator & Camadas)");
                    ui.checkbox(&mut st.timeline_open, "Linha do Tempo");
                    ui.checkbox(&mut st.quick_dock.visible, "Bandeja Flutuante");
                    if ui.button("Palheta de Cor (3 Rodas)").clicked() {
                        palette_tray.open = true;
                        ui.close_menu();
                    }
                    if ui.button("Brush Studio").clicked() {
                        st.quick_dock.brush_studio_open = true;
                        ui.close_menu();
                    }
                    ui.checkbox(&mut prefs.show_rulers, "Guias de Câmera & Regra dos Terços");
                    if ui.button("Resetar Câmera (0 / 100%)").clicked() {
                        st.zoom = 1.0;
                        st.pan = Vec2::ZERO;
                        ui.close_menu();
                    }
                });
                if ui.small_button(RichText::new("Módulos Rust").size(11.0).color(colors.accent)).clicked() {
                    actions.push(EditorAction::ToggleRustModules);
                }
            });
        });

    // 2. Slim Icon Command Toolbar
    egui::TopBottomPanel::top("ed_command_bar")
        .exact_height(if is_clip { 32.0 } else { 36.0 })
        .frame(
            Frame::none()
                .fill(colors.panel)
                .inner_margin(Margin::symmetric(8.0, 2.0))
                .stroke(Stroke::new(1.0, colors.border)),
        )
        .show(ctx, |ui| {
            ui.horizontal_centered(|ui| {
                ui.spacing_mut().item_spacing = Vec2::new(4.0, 0.0);
                if icon_button(ui, atlas, EmbeddedIcon::NavHome, Vec2::splat(28.0), false, "Home", colors).clicked() {
                    actions.push(EditorAction::BackHome);
                }
                if icon_button(ui, atlas, EmbeddedIcon::ActionSave, Vec2::splat(28.0), false, "Salvar", colors).clicked() {
                    actions.push(EditorAction::SaveProject);
                }
                if icon_button(ui, atlas, EmbeddedIcon::EditUndo, Vec2::splat(28.0), false, "Desfazer (Ctrl+Z)", colors).clicked() {
                    perform_undo(st, project, &mut actions);
                }
                if icon_button(ui, atlas, EmbeddedIcon::EditRedo, Vec2::splat(28.0), false, "Refazer (Ctrl+Y)", colors).clicked() {
                    perform_redo(st, project);
                }
                ui.separator();
                if icon_button(ui, atlas, EmbeddedIcon::TlOnion, Vec2::splat(28.0), prefs.onion_skin, "Onion Skin", colors).clicked() {
                    prefs.onion_skin = !prefs.onion_skin;
                }
                if icon_button(ui, atlas, EmbeddedIcon::CanvasMirror, Vec2::splat(28.0), prefs.mirror_x, "Espelho Horizontal", colors).clicked() {
                    prefs.mirror_x = !prefs.mirror_x;
                }
                if icon_button(ui, atlas, EmbeddedIcon::ThemeWheels, Vec2::splat(28.0), palette_tray.open, "Bandeja Flutuante — Palheta de Cor", colors).clicked() {
                    palette_tray.open = !palette_tray.open;
                }
                if icon_button(ui, atlas, EmbeddedIcon::BrushImport, Vec2::splat(28.0), false, "Importar Pincel (.kpp/.sut/.abr)", colors).clicked() {
                    actions.push(EditorAction::ImportBrushFile);
                }
                ui.separator();
                ui.label(RichText::new(&project.name).strong().size(12.0).color(colors.text));
                egui::ComboBox::from_id_salt("ws_mode_switch")
                    .selected_text(RichText::new(ws.display_name()).size(11.0))
                    .width(108.0)
                    .show_ui(ui, |ui| {
                        for m in WorkspaceUiTheme::all() {
                            ui.selectable_value(&mut prefs.workspace_theme, *m, m.display_name());
                        }
                    });

                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    ui.spacing_mut().item_spacing = Vec2::new(4.0, 0.0);
                    if icon_button(ui, atlas, EmbeddedIcon::NavSettings, Vec2::splat(28.0), false, "Configurações", colors).clicked() {
                        actions.push(EditorAction::OpenScreen(AppScreen::Settings));
                    }
                    if icon_button(ui, atlas, EmbeddedIcon::NetLan, Vec2::splat(28.0), coop_active, "Rede LAN / Online", colors).clicked() {
                        actions.push(EditorAction::OpenScreen(AppScreen::NetworkStudio));
                    }
                    if ui.add(Button::new(RichText::new("PNG").size(10.5).strong().color(colors.accent_fg)).fill(colors.accent).min_size(Vec2::new(40.0, 24.0))).clicked() {
                        actions.push(EditorAction::ExportFramePng);
                    }
                    if ui.small_button(if st.quick_dock.visible { "Bandeja ON" } else { "Bandeja" }).clicked() {
                        st.quick_dock.visible = !st.quick_dock.visible;
                    }
                    if ui.small_button("Filtros").clicked() {
                        st.quick_dock.filter_modal_open = true;
                    }
                    if ui.small_button("Brush Studio").clicked() {
                        st.quick_dock.brush_studio_open = !st.quick_dock.brush_studio_open;
                    }
                });
            });
        });

    // 3. Slim Tool Icon Strip (RIGHT side on Flax Neo — Adobe Animate style; LEFT on others!)
    if is_flax {
        egui::SidePanel::right("flax_tool_strip_right")
            .exact_width(40.0)
            .frame(Frame::none().fill(colors.panel).inner_margin(Margin::symmetric(3.0, 6.0)).stroke(Stroke::new(1.0, colors.border)))
            .show(ctx, |ui| render_thin_tool_strip(ui, st, atlas, colors));
    } else {
        egui::SidePanel::left("studio_tool_strip_left")
            .exact_width(40.0)
            .frame(Frame::none().fill(colors.panel).inner_margin(Margin::symmetric(3.0, 6.0)).stroke(Stroke::new(1.0, colors.border)))
            .show(ctx, |ui| render_thin_tool_strip(ui, st, atlas, colors));
    }

    // 4. Animated Docked Sub-Tool + Tool Property + REAL Circular HSV Color Wheel
    if !is_clip_neo && !is_flax && anims.left_dock.current > 0.04 {
        let target_w = if is_clip { 222.0 } else { 216.0 } * anims.left_dock.current;
        egui::SidePanel::left("studio_subtool_dock")
            .exact_width(target_w)
            .resizable(false)
            .frame(Frame::none().fill(colors.panel).inner_margin(Margin::same(8.0)).stroke(Stroke::new(1.0, colors.border)))
            .show(ctx, |ui| {
                egui::ScrollArea::vertical().show(ui, |ui| {
                    render_subtool_and_color_dock(ui, st, palette_tray, atlas, colors, &mut actions);
                });
            });
    }

    // 5. Animated Right Dock: Navigator + Layer Property + Layers & Folders
    if !is_clip_neo && anims.right_dock.current > 0.04 {
        let target_w = if is_clip { 232.0 } else { 224.0 } * anims.right_dock.current;
        egui::SidePanel::right("studio_layers_dock")
            .exact_width(target_w)
            .resizable(false)
            .frame(Frame::none().fill(colors.panel).inner_margin(Margin::same(8.0)).stroke(Stroke::new(1.0, colors.border)))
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
                render_layers_and_folders(ui, st, project, atlas, colors, &mut actions);
            });
    }

    // 6. Animated Bottom Timeline with mini drawn frame thumbnails & playhead bar
    if anims.timeline_open.current > 0.04 {
        let base_h = if is_clip_neo { 104.0 } else if prefs.timeline_layout == TimelineLayoutMode::Simple { 96.0 } else { 126.0 };
        egui::TopBottomPanel::bottom("studio_timeline")
            .exact_height((base_h * anims.timeline_open.current).max(10.0))
            .frame(Frame::none().fill(colors.panel).inner_margin(Margin::symmetric(10.0, 5.0)).stroke(Stroke::new(1.0, colors.border)))
            .show(ctx, |ui| {
                render_timeline(ui, st, project, atlas, colors, ws, &mut actions);
            });
    }

    // 7. Central Interactive Canvas + Draggable Bandeja Flutuante
    egui::CentralPanel::default()
        .frame(Frame::none().fill(if is_flax { colors.pasteboard } else { colors.canvas_backdrop }))
        .show(ctx, |ui| {
            let full_rect = ui.available_rect_before_wrap();
            let resp = ui.allocate_rect(full_rect, Sense::click_and_drag());

            // Wheel zoom
            let scroll = ui.input(|i| i.raw_scroll_delta.y);
            if resp.hovered() && scroll.abs() > 0.1 {
                st.zoom = (st.zoom * (1.0 + scroll * 0.0015)).clamp(0.25, 8.0);
            }
            if resp.dragged_by(egui::PointerButton::Middle) {
                st.pan += resp.drag_delta();
            }

            let aspect = project.width.max(1) as f32 / project.height.max(1) as f32;
            let fit_h = (full_rect.height() - 32.0).max(140.0);
            let fit_w = (fit_h * aspect).min(full_rect.width() - 32.0).max(140.0);
            let base_w = fit_w * st.zoom;
            let base_h = (base_w / aspect).max(100.0);
            let paper_rect = Rect::from_center_size(full_rect.center() + st.pan, Vec2::new(base_w, base_h));

            let painter = ui.painter_at(full_rect);
            painter.rect_filled(paper_rect.translate(Vec2::splat(4.0)), Rounding::ZERO, Color32::from_black_alpha(72));
            painter.rect_filled(paper_rect, Rounding::ZERO, argb_to_color32(project.background_argb));
            painter.rect_stroke(paper_rect, Rounding::ZERO, Stroke::new(1.0, colors.border));

            // Strict canvas clipping painter so strokes never bleed onto dark pasteboard
            let paper_painter = ui.painter_at(paper_rect);

            let sx = paper_rect.width() / project.width.max(1) as f32;
            let sy = paper_rect.height() / project.height.max(1) as f32;

            // Onion skin (prev red, next cyan)
            if prefs.onion_skin {
                if st.active_frame > 0 {
                    draw_frame_strokes(&paper_painter, &project.frames[st.active_frame - 1], paper_rect, sx, sy, Some(Color32::from_rgba_unmultiplied(235, 65, 65, 72)));
                }
                if st.active_frame + 1 < project.frames.len() {
                    draw_frame_strokes(&paper_painter, &project.frames[st.active_frame + 1], paper_rect, sx, sy, Some(Color32::from_rgba_unmultiplied(40, 175, 240, 68)));
                }
            }

            // Active frame
            if let Some(frame) = project.frames.get(st.active_frame) {
                draw_frame_strokes(&paper_painter, frame, paper_rect, sx, sy, None);
            }

            // Optional Camera Safe-Frame & Rule-of-Thirds Guides
            if prefs.show_rulers {
                let guide_col = Color32::from_rgba_unmultiplied(colors.accent.r(), colors.accent.g(), colors.accent.b(), 110);
                let safe = paper_rect.shrink2(Vec2::new(paper_rect.width() * 0.08, paper_rect.height() * 0.08));
                paper_painter.rect_stroke(safe, Rounding::ZERO, Stroke::new(1.0, guide_col));
                for k in [1.0 / 3.0, 2.0 / 3.0] {
                    let gx = paper_rect.left() + paper_rect.width() * k;
                    let gy = paper_rect.top() + paper_rect.height() * k;
                    paper_painter.line_segment([Pos2::new(gx, paper_rect.top()), Pos2::new(gx, paper_rect.bottom())], Stroke::new(0.8, guide_col));
                    paper_painter.line_segment([Pos2::new(paper_rect.left(), gy), Pos2::new(paper_rect.right(), gy)], Stroke::new(0.8, guide_col));
                }
            }

            // Stylus / Mouse Drawing & Tools
            let primary_down = ui.input(|i| i.pointer.primary_down());
            let active_layer_editable = project
                .frames
                .get(st.active_frame)
                .and_then(|f| f.layers.get(st.active_layer))
                .map(|l| l.visible && !l.locked && !l.is_folder)
                .unwrap_or(false);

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

                // Single-click tools (Eyedropper & Bucket)
                if resp.clicked_by(egui::PointerButton::Primary) {
                    if st.active_tool == ToolType::Eyedropper {
                        let mut found = None;
                        if let Some(frame) = project.frames.get(st.active_frame) {
                            for layer in frame.layers.iter().rev().filter(|l| l.visible && !l.is_folder) {
                                if let Some(hit) = layer.strokes.iter().rev().find(|s| s.points.iter().any(|p| (p.x - cx).hypot(p.y - cy) < 20.0)) {
                                    found = Some(hit.color_argb);
                                    break;
                                }
                            }
                        }
                        let picked = found.unwrap_or(project.background_argb);
                        st.set_color_from_argb(picked);
                        st.notify(format!("Cor capturada: #{:06X}", picked & 0x00FF_FFFF));
                    } else if st.active_tool == ToolType::Bucket {
                        project.background_argb = st.active_color_argb();
                        st.notify("Fundo preenchido com a cor ativa!");
                    }
                }

                if resp.drag_started_by(egui::PointerButton::Primary) {
                    if st.active_tool == ToolType::Eyedropper {
                        let mut found = None;
                        if let Some(frame) = project.frames.get(st.active_frame) {
                            for layer in frame.layers.iter().rev().filter(|l| l.visible && !l.is_folder) {
                                if let Some(hit) = layer.strokes.iter().rev().find(|s| s.points.iter().any(|p| (p.x - cx).hypot(p.y - cy) < 20.0)) {
                                    found = Some(hit.color_argb);
                                    break;
                                }
                            }
                        }
                        if let Some(picked) = found {
                            st.set_color_from_argb(picked);
                            st.notify(format!("Cor capturada: #{:06X}", picked & 0x00FF_FFFF));
                        }
                    } else if st.active_tool == ToolType::Bucket {
                        project.background_argb = st.active_color_argb();
                        st.notify("Fundo preenchido com a cor ativa!");
                    } else if st.active_tool == ToolType::SelectionArrow {
                        if active_layer_editable {
                            if let Some(layer) = project.frames.get(st.active_frame).and_then(|f| f.layers.get(st.active_layer)) {
                                st.pending_move_stroke_idx = layer.strokes.iter().rposition(|s| s.points.iter().any(|p| (p.x - cx).hypot(p.y - cy) < 24.0));
                                st.last_drag_canvas_pos = Some(Pos2::new(cx, cy));
                            }
                        }
                    } else if !active_layer_editable {
                        st.notify("Camada oculta, bloqueada ou pasta!");
                    } else {
                        module_orchestrator::mark_stroke_started();
                        let p_val = st.stylus.sample_pressure(ctx, pos, prefs.pressure_curve, prefs.pressure_levels, true);
                        let col = if st.active_tool == ToolType::Eraser { 0xFFFFFFFF } else { st.active_color_argb() };
                        let mut ds = DrawingStroke::new(
                            prefs.user.id.clone(),
                            st.active_tool,
                            col,
                            st.brush_size,
                            st.opacity,
                            st.active_brush_idx as i32,
                        );
                        ds.points.push(StrokePoint { x: cx, y: cy, pressure: p_val });
                        st.active_stroke = Some(ds);
                    }
                } else if resp.dragged_by(egui::PointerButton::Primary) {
                    if st.active_tool == ToolType::SelectionArrow {
                        if let (Some(si), Some(prev)) = (st.pending_move_stroke_idx, st.last_drag_canvas_pos) {
                            let dx = cx - prev.x;
                            let dy = cy - prev.y;
                            if let Some(layer) = project.frames.get_mut(st.active_frame).and_then(|f| f.layers.get_mut(st.active_layer)) {
                                if let Some(s) = layer.strokes.get_mut(si) {
                                    for p in &mut s.points {
                                        p.x += dx;
                                        p.y += dy;
                                    }
                                }
                            }
                            st.last_drag_canvas_pos = Some(Pos2::new(cx, cy));
                        } else {
                            st.pan += resp.drag_delta();
                        }
                    } else {
                        let p_val = st.stylus.sample_pressure(ctx, pos, prefs.pressure_curve, prefs.pressure_levels, false);
                        if let Some(ref mut ds) = st.active_stroke {
                            if matches!(ds.tool, ToolType::Line | ToolType::Rectangle | ToolType::Circle) {
                                if ds.points.len() >= 2 {
                                    ds.points[1] = StrokePoint { x: cx, y: cy, pressure: 1.0 };
                                } else {
                                    ds.points.push(StrokePoint { x: cx, y: cy, pressure: 1.0 });
                                }
                            } else {
                                ds.points.push(StrokePoint { x: cx, y: cy, pressure: p_val });
                            }
                        }
                    }
                }
            }

            if resp.drag_stopped_by(egui::PointerButton::Primary) {
                st.pending_move_stroke_idx = None;
                st.last_drag_canvas_pos = None;
                st.stylus.on_pen_up();
                module_orchestrator::record_pen_up();
                if let Some(mut ds) = st.active_stroke.take() {
                    if !active_layer_editable {
                        // Ignore edits on locked/hidden/folder layers
                    } else if ds.tool == ToolType::Lasso && ds.points.len() >= 3 {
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
                        let r = ds.brush_size.max(8.0) * 1.15;
                        if let Some(layer) = project.frames.get_mut(st.active_frame).and_then(|f| f.layers.get_mut(st.active_layer)) {
                            for s in &mut layer.strokes {
                                s.points.retain(|pt| !ds.points.iter().any(|ep| (ep.x - pt.x).hypot(ep.y - pt.y) < r));
                            }
                            layer.strokes.retain(|s| s.points.len() >= 2);
                        }
                    } else if !ds.points.is_empty() {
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
                            layer.strokes.push(ds.clone());
                            st.undo_stack.push((st.active_frame, st.active_layer, ds.clone()));
                            st.redo_stack.clear();
                            actions.push(EditorAction::StrokeCommitted {
                                frame_index: st.active_frame,
                                layer_index: st.active_layer,
                                stroke: ds.clone(),
                            });
                            if prefs.mirror_x {
                                let mut mirrored = ds;
                                mirrored.id = uuid::Uuid::new_v4().to_string();
                                let pw = project.width as f32;
                                for p in &mut mirrored.points { p.x = pw - p.x; }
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

            if prefs.mirror_x {
                let cx = paper_rect.center().x;
                paper_painter.line_segment(
                    [Pos2::new(cx, paper_rect.top()), Pos2::new(cx, paper_rect.bottom())],
                    Stroke::new(1.0, colors.accent.linear_multiply(0.55)),
                );
            }

            // Active stroke preview clipped inside canvas with variable pressure width
            if let Some(ref ds) = st.active_stroke {
                draw_variable_width_stroke(
                    &paper_painter,
                    ds,
                    paper_rect,
                    sx,
                    sy,
                    if ds.tool == ToolType::Lasso { Some(colors.accent) } else { None },
                );
            }

            // Remote coop peer cursors
            for p in peers {
                if p.cursor_frame == st.active_frame {
                    let pos = Pos2::new(paper_rect.left() + p.cursor_x * sx, paper_rect.top() + p.cursor_y * sy);
                    let pc = argb_to_color32(p.avatar_color);
                    painter.circle_stroke(pos, if p.is_drawing { 7.0 } else { 5.0 }, Stroke::new(2.0, pc));
                    painter.text(pos + Vec2::new(10.0, -10.0), Align2::LEFT_BOTTOM, &p.name, egui::FontId::proportional(11.0), pc);
                }
            }

            // Bottom-left HUD Pill with LIVE stylus pressure meter!
            let hud_bg = Rect::from_min_size(Pos2::new(full_rect.left() + 10.0, full_rect.bottom() - 28.0), Vec2::new(330.0, 22.0));
            painter.rect_filled(hud_bg, Rounding::same(6.0), Color32::from_black_alpha(175));
            painter.text(
                hud_bg.left_center() + Vec2::new(8.0, 0.0),
                Align2::LEFT_CENTER,
                format!(
                    "{:.0}% • {}×{} • {} FPS • {} {}%",
                    st.zoom * 100.0,
                    project.width,
                    project.height,
                    project.fps,
                    st.stylus.last_source_label,
                    (st.stylus.active_pressure * 100.0).round() as i32
                ),
                egui::FontId::proportional(10.5),
                Color32::WHITE,
            );
            // Pressure bar
            let bar_rect = Rect::from_min_size(Pos2::new(hud_bg.right() - 62.0, hud_bg.center().y - 3.0), Vec2::new(52.0, 6.0));
            painter.rect_filled(bar_rect, Rounding::same(3.0), Color32::from_gray(70));
            let fill_w = bar_rect.width() * st.stylus.active_pressure.clamp(0.05, 1.0);
            painter.rect_filled(Rect::from_min_size(bar_rect.min, Vec2::new(fill_w, bar_rect.height())), Rounding::same(3.0), colors.accent);

            // Live status toast pill (top-center of canvas)
            if !st.status_toast.is_empty() && st.toast_timer_sec > 0.0 {
                let alpha = (st.toast_timer_sec.min(0.6) / 0.6).clamp(0.0, 1.0);
                let tw = (st.status_toast.chars().count() as f32 * 6.8 + 26.0).clamp(120.0, 420.0);
                let toast_rect = Rect::from_center_size(Pos2::new(full_rect.center().x, full_rect.top() + 26.0), Vec2::new(tw, 28.0));
                painter.rect_filled(toast_rect, Rounding::same(14.0), colors.accent.linear_multiply(0.92 * alpha));
                painter.text(toast_rect.center(), Align2::CENTER_CENTER, &st.status_toast, egui::FontId::proportional(11.5), colors.accent_fg);
            }
        });

    // 8. Draggable Bandeja Flutuante ("Quick Floating Dock" — Android parity!)
    if st.quick_dock.visible {
        egui::Window::new("Bandeja Flutuante")
            .collapsible(true)
            .resizable(false)
            .default_pos(Pos2::new(280.0, 74.0))
            .frame(
                Frame::none()
                    .fill(colors.panel.linear_multiply(0.95))
                    .stroke(Stroke::new(1.2, colors.accent.linear_multiply(0.65)))
                    .rounding(Rounding::same(12.0))
                    .inner_margin(Margin::symmetric(8.0, 6.0)),
            )
            .show(ctx, |ui| {
                ui.horizontal(|ui| {
                    ui.spacing_mut().item_spacing = Vec2::new(4.0, 0.0);
                    for tool in [ToolType::Pen, ToolType::Brush, ToolType::Eraser, ToolType::Lasso, ToolType::Bucket, ToolType::Eyedropper] {
                        if icon_button(ui, atlas, tool_to_embedded_icon(tool), Vec2::splat(28.0), st.active_tool == tool, tool.label_pt(), colors).clicked() {
                            st.active_tool = tool;
                        }
                    }
                    ui.separator();
                    for &sw in palette_tray.swatches.iter().take(4) {
                        let (r, resp) = ui.allocate_exact_size(Vec2::splat(20.0), Sense::click());
                        ui.painter().rect_filled(r, Rounding::same(5.0), argb_to_color32(sw));
                        ui.painter().rect_stroke(r, Rounding::same(5.0), Stroke::new(1.0, colors.border));
                        if resp.clicked() { st.set_color_from_argb(sw); }
                    }
                    ui.separator();
                    if icon_button(ui, atlas, EmbeddedIcon::ThemeWheels, Vec2::splat(28.0), palette_tray.open, "Palheta Completa (3 Rodas)", colors).clicked() {
                        palette_tray.open = !palette_tray.open;
                    }
                    if icon_button(ui, atlas, EmbeddedIcon::TlOnion, Vec2::splat(28.0), prefs.onion_skin, "Onion Skin", colors).clicked() {
                        prefs.onion_skin = !prefs.onion_skin;
                    }
                    if icon_button(ui, atlas, EmbeddedIcon::CanvasMirror, Vec2::splat(28.0), prefs.mirror_x, "Espelho X", colors).clicked() {
                        prefs.mirror_x = !prefs.mirror_x;
                    }
                });
            });
    }

    // 9. Brush Studio Configurator Drawer
    if show_brush_studio_drawer(
        ctx,
        &mut st.quick_dock.brush_studio_open,
        &mut st.brushes,
        st.active_brush_idx,
        &mut st.brush_size,
        &mut st.opacity,
        &mut st.stabilization,
        &mut st.post_correction,
        &mut st.anti_alias,
        &mut prefs.pressure_curve,
        st.stylus.active_pressure,
        colors,
    ) {
        actions.push(EditorAction::ImportBrushFile);
    }

    // 10. Non-destructive Filter Dialog
    if show_filter_modal(ctx, &mut st.quick_dock.filter_modal_open, &mut st.filter_state, colors) {
        if let Some(layer) = project.frames.get_mut(st.active_frame).and_then(|f| f.layers.get_mut(st.active_layer)) {
            for s in &mut layer.strokes {
                s.color_argb = apply_filter_to_argb(s.color_argb, &st.filter_state);
            }
            st.notify("Filtro aplicado na camada ativa!");
        }
    }

    actions
}

fn render_thin_tool_strip(ui: &mut egui::Ui, st: &mut EditorUiState, atlas: &EmbeddedUiAtlas, colors: &WorkspaceColors) {
    egui::ScrollArea::vertical().show(ui, |ui| {
        ui.vertical_centered(|ui| {
            for tool in ToolType::all() {
                if icon_button(
                    ui,
                    atlas,
                    tool_to_embedded_icon(*tool),
                    Vec2::splat(30.0),
                    st.active_tool == *tool,
                    &format!("{} ({})", tool.label_pt(), tool.shortcut_hint()),
                    colors,
                )
                .clicked()
                {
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
    palette_tray: &mut PaletteTrayState,
    atlas: &EmbeddedUiAtlas,
    colors: &WorkspaceColors,
    actions: &mut Vec<EditorAction>,
) {
    ui.horizontal(|ui| {
        ui.label(RichText::new(format!("Sub Tool [{}]", st.active_tool.label_pt())).strong().size(11.5).color(colors.text));
    });
    ui.horizontal_wrapped(|ui| {
        ui.spacing_mut().item_spacing = Vec2::new(3.0, 3.0);
        for cat in ["Pen", "Marker", "Brush", "Eraser"] {
            if ui.selectable_label(st.brush_category == cat, RichText::new(cat).size(10.5)).clicked() {
                st.brush_category = cat.to_string();
            }
        }
    });

    ui.add_space(4.0);
    egui::ScrollArea::vertical().id_salt("subtool_list").max_height(132.0).show(ui, |ui| {
        let mut selected_idx = None;
        for (idx, br) in st.brushes.iter().enumerate() {
            if br.category != st.brush_category {
                continue;
            }
            let sel = st.active_brush_idx == idx;
            let (rect, resp) = ui.allocate_exact_size(Vec2::new(ui.available_width(), 26.0), Sense::click());
            ui.painter().rect_filled(rect, Rounding::same(5.0), if sel { colors.accent.linear_multiply(0.32) } else { colors.panel_alt });
            if sel {
                ui.painter().rect_stroke(rect, Rounding::same(5.0), Stroke::new(1.0, colors.accent));
            }
            let wf = compute_stroke_waveform(br.size, br.hardness, br.stabilization, br.anti_alias, br.taper, 1.0, 18);
            let pts: Vec<Pos2> = wf.chunks_exact(3).map(|c| Pos2::new(rect.left() + 6.0 + c[0] * 48.0, rect.top() + c[1] * rect.height())).collect();
            if pts.len() >= 2 {
                ui.painter().add(Shape::line(pts, Stroke::new((br.size * 0.22).clamp(1.2, 3.8), colors.text)));
            }
            ui.painter().text(Pos2::new(rect.left() + 62.0, rect.center().y), Align2::LEFT_CENTER, &br.name, egui::FontId::proportional(10.5), colors.text);
            if resp.clicked() { selected_idx = Some(idx); }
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

    ui.add_space(4.0);
    if ui.add(Button::new(RichText::new("+ Importar (.kpp/.sut/.abr)").size(10.5).color(colors.text)).fill(colors.panel_alt).min_size(Vec2::new(ui.available_width(), 24.0))).clicked() {
        actions.push(EditorAction::ImportBrushFile);
    }

    ui.separator();
    ui.label(RichText::new("Tool Property").strong().size(11.5).color(colors.text));
    slim_slider_f32(ui, "Tamanho", &mut st.brush_size, 1.0..=120.0, &format!("{:.1} px", st.brush_size), colors);
    slim_slider_f32(ui, "Opacidade", &mut st.opacity, 0.05..=1.0, &format!("{:.0}%", st.opacity * 100.0), colors);
    slim_slider_i32(ui, "Estabilização", &mut st.stabilization, 0..=100, colors);
    slim_slider_i32(ui, "Pós-correção", &mut st.post_correction, 0..=10, colors);
    if st.active_tool == ToolType::Lasso {
        ui.checkbox(&mut st.erase_outside_lasso, "Laço apaga FORA");
    }

    ui.separator();
    ui.horizontal(|ui| {
        ui.label(RichText::new("Color Wheel (HSV)").strong().size(11.5).color(colors.text));
        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
            if icon_button(ui, atlas, EmbeddedIcon::ThemeWheels, Vec2::splat(22.0), palette_tray.open, "Abrir Bandeja de Paleta", colors).clicked() {
                palette_tray.open = !palette_tray.open;
            }
        });
    });
    let wheel_d = (ui.available_width() - 6.0).clamp(132.0, 178.0);
    ui.vertical_centered(|ui| {
        draw_hsv_color_wheel(
            ui,
            &mut st.color_hue,
            &mut st.color_sat,
            &mut st.color_val,
            &mut st.bg_color_argb,
            wheel_d,
            colors,
        );
    });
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
    let nw = ui.available_width().max(120.0);
    let (nav_rect, nav_resp) = ui.allocate_exact_size(Vec2::new(nw, 74.0), Sense::click_and_drag());
    if nav_resp.dragged() {
        st.pan -= nav_resp.drag_delta() * (3.2 * st.zoom.max(0.5));
    }
    if nav_resp.double_clicked() {
        st.zoom = 1.0;
        st.pan = Vec2::ZERO;
    }
    ui.painter().rect_filled(nav_rect, Rounding::same(6.0), Color32::WHITE);
    ui.painter().rect_stroke(nav_rect, Rounding::same(6.0), Stroke::new(1.0, colors.border));
    if let Some(frame) = project.frames.get(st.active_frame) {
        let sx = nav_rect.width() / project.width.max(1) as f32;
        let sy = nav_rect.height() / project.height.max(1) as f32;
        draw_frame_strokes(&ui.painter_at(nav_rect), frame, nav_rect, sx, sy, None);
    }
    let [l, t, r, b] = compute_navigator_viewport_rect(st.zoom, st.pan.x, st.pan.y, project.width as f32, project.height as f32);
    let vp = Rect::from_min_max(
        Pos2::new(nav_rect.left() + l * nav_rect.width(), nav_rect.top() + t * nav_rect.height()),
        Pos2::new(nav_rect.left() + r * nav_rect.width(), nav_rect.top() + b * nav_rect.height()),
    );
    ui.painter().rect_stroke(vp, Rounding::ZERO, Stroke::new(1.5, colors.playhead));
    ui.add_space(4.0);
    slim_slider_f32(ui, "Zoom", &mut st.zoom, 0.25..=6.0, &format!("{:.0}%", st.zoom * 100.0), colors);
}

fn render_tony_art_layers(ui: &mut egui::Ui, st: &mut EditorUiState, colors: &WorkspaceColors) {
    ui.label(RichText::new("Art Layers (Tony Mode)").strong().size(11.0).color(colors.accent));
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
            if let Ok(fps) = st.fps_edit_buf.trim().parse::<u32>() { project.fps = fps.clamp(1, 120); }
            st.fps_edit_buf = project.fps.to_string();
        }
    });
    slim_slider_f32(ui, "Tamanho", &mut st.brush_size, 1.0..=120.0, &format!("{:.1} px", st.brush_size), colors);
    slim_slider_f32(ui, "Opacidade", &mut st.opacity, 0.05..=1.0, &format!("{:.0}%", st.opacity * 100.0), colors);
}

fn render_layers_and_folders(
    ui: &mut egui::Ui,
    st: &mut EditorUiState,
    project: &mut AnimationProject,
    atlas: &EmbeddedUiAtlas,
    colors: &WorkspaceColors,
    actions: &mut Vec<EditorAction>,
) {
    ui.horizontal(|ui| {
        ui.label(RichText::new("Camadas").strong().size(11.5).color(colors.text));
        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
            ui.spacing_mut().item_spacing = Vec2::new(3.0, 0.0);
            if icon_button(ui, atlas, EmbeddedIcon::LayerFolder, Vec2::splat(24.0), false, "Nova Pasta", colors).clicked() {
                if let Some(f) = project.frames.get_mut(st.active_frame) {
                    let name = format!("Pasta {}", f.layers.len() + 1);
                    f.layers.push(Layer::new_folder(name));
                }
            }
            if icon_button(ui, atlas, EmbeddedIcon::UiPlus, Vec2::splat(24.0), false, "Nova Camada", colors).clicked() {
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
            egui::ComboBox::from_id_salt("blend_cb")
                .selected_text(active.blend_mode.label())
                .width(ui.available_width())
                .show_ui(ui, |ui| {
                    for bm in BlendModeKind::all() {
                        ui.selectable_value(&mut active.blend_mode, *bm, bm.label());
                    }
                });
            slim_slider_f32(ui, "Opacidade da Camada", &mut active.opacity, 0.0..=1.0, &format!("{:.0}%", active.opacity * 100.0), colors);
            ui.horizontal(|ui| {
                ui.checkbox(&mut active.border_enabled, RichText::new("Borda").size(10.5));
                ui.checkbox(&mut active.tone_enabled, RichText::new("Tone").size(10.5));
                ui.checkbox(&mut active.is_reference, RichText::new("Ref").size(10.5));
            });
        }
        ui.separator();
        egui::ScrollArea::vertical().id_salt("layers_list").show(ui, |ui| {
            let mut del_idx = None;
            let mut dup_idx = None;
            let mut move_up = None;
            let mut move_dn = None;
            let len = frame.layers.len();
            for (i, layer) in frame.layers.iter_mut().enumerate().rev() {
                let sel = i == st.active_layer;
                Frame::none()
                    .fill(if sel { colors.accent.linear_multiply(0.28) } else { colors.panel_alt })
                    .stroke(Stroke::new(1.0, if sel { colors.accent } else { Color32::TRANSPARENT }))
                    .rounding(Rounding::same(6.0))
                    .inner_margin(Margin::symmetric(6.0, 4.0))
                    .show(ui, |ui| {
                        ui.horizontal(|ui| {
                            ui.spacing_mut().item_spacing = Vec2::new(2.0, 0.0);
                            if icon_button(ui, atlas, EmbeddedIcon::LayerEyeOn, Vec2::splat(20.0), layer.visible, "Visibilidade", colors).clicked() {
                                layer.visible = !layer.visible;
                            }
                            let ic = if layer.is_folder { EmbeddedIcon::LayerFolder } else { EmbeddedIcon::LayerItem };
                            atlas.draw_tinted_icon(ui, ui.allocate_exact_size(Vec2::splat(16.0), Sense::hover()).0, ic, colors.text_dim);
                            let short = if layer.name.chars().count() > 11 {
                                format!("{}…", layer.name.chars().take(10).collect::<String>())
                            } else {
                                layer.name.clone()
                            };
                            if ui.selectable_label(sel, RichText::new(short).size(10.5)).clicked() {
                                st.active_layer = i;
                            }
                            ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                                ui.spacing_mut().item_spacing = Vec2::new(1.5, 0.0);
                                if icon_button(ui, atlas, EmbeddedIcon::UiTrash, Vec2::splat(18.0), false, "Excluir camada", colors).clicked() {
                                    del_idx = Some(i);
                                }
                                if icon_button(ui, atlas, EmbeddedIcon::UiDuplicate, Vec2::splat(18.0), false, "Duplicar camada", colors).clicked() {
                                    dup_idx = Some(i);
                                }
                                if icon_button(ui, atlas, EmbeddedIcon::LayerLock, Vec2::splat(18.0), layer.locked, "Bloquear camada", colors).clicked() {
                                    layer.locked = !layer.locked;
                                }
                                if i > 0 && ui.small_button("↓").on_hover_text("Mover abaixo").clicked() { move_dn = Some(i); }
                                if i + 1 < len && ui.small_button("↑").on_hover_text("Mover acima").clicked() { move_up = Some(i); }
                            });
                        });
                    });
                ui.add_space(3.0);
            }
            if let Some(di) = del_idx {
                if frame.layers.len() > 1 {
                    frame.layers.remove(di);
                    if st.active_layer >= frame.layers.len() { st.active_layer = frame.layers.len() - 1; }
                }
            } else if let Some(ci) = dup_idx {
                let mut copy = frame.layers[ci].clone();
                copy.id = uuid::Uuid::new_v4().to_string();
                copy.name = format!("{} (Cópia)", copy.name);
                frame.layers.insert(ci + 1, copy);
                st.active_layer = ci + 1;
            } else if let Some(mi) = move_up {
                if mi + 1 < frame.layers.len() {
                    frame.layers.swap(mi, mi + 1);
                    if st.active_layer == mi { st.active_layer = mi + 1; }
                    else if st.active_layer == mi + 1 { st.active_layer = mi; }
                }
            } else if let Some(mi) = move_dn {
                if mi > 0 {
                    frame.layers.swap(mi, mi - 1);
                    if st.active_layer == mi { st.active_layer = mi - 1; }
                    else if st.active_layer == mi - 1 { st.active_layer = mi; }
                }
            }
        });
    }
}

fn render_timeline(
    ui: &mut egui::Ui,
    st: &mut EditorUiState,
    project: &mut AnimationProject,
    atlas: &EmbeddedUiAtlas,
    colors: &WorkspaceColors,
    ws: WorkspaceUiTheme,
    actions: &mut Vec<EditorAction>,
) {
    ui.horizontal(|ui| {
        ui.spacing_mut().item_spacing = Vec2::new(5.0, 0.0);
        if ui.small_button("|<").on_hover_text("Primeiro quadro").clicked() { st.active_frame = 0; }
        let play_ic = if st.is_playing { EmbeddedIcon::TlPause } else { EmbeddedIcon::TlPlay };
        if icon_button(ui, atlas, play_ic, Vec2::splat(28.0), st.is_playing, "Play / Pause (Espaço)", colors).clicked() {
            st.is_playing = !st.is_playing;
        }
        if ui.small_button(">|").on_hover_text("Último quadro").clicked() { st.active_frame = project.frames.len().saturating_sub(1); }
        ui.checkbox(&mut st.loop_playback, RichText::new("Loop").size(10.5));
        ui.separator();
        ui.label(RichText::new("FPS:").size(10.5).color(colors.text_dim));
        if ui.add(egui::TextEdit::singleline(&mut st.fps_edit_buf).desired_width(38.0)).lost_focus() {
            if let Ok(fps) = st.fps_edit_buf.trim().parse::<u32>() { project.fps = fps.clamp(1, 120); }
            st.fps_edit_buf = project.fps.to_string();
        }
        ui.separator();
        if ui.add(Button::new(RichText::new("+ Quadro (F6)").size(11.0).color(colors.accent_fg)).fill(colors.accent)).clicked() {
            let pos = st.active_frame + 1;
            project.frames.insert(pos, AnimationFrame::new(pos));
            st.active_frame = pos;
            actions.push(EditorAction::AddFrameBroadcast { insert_at: pos });
        }
        if ws == WorkspaceUiTheme::FlaxNeo && ui.small_button("F5 +Hold").clicked() {
            if let Some(f) = project.frames.get_mut(st.active_frame) { f.hold_count = (f.hold_count + 1).min(60); }
        }
        if icon_button(ui, atlas, EmbeddedIcon::UiDuplicate, Vec2::splat(24.0), false, "Duplicar Quadro", colors).clicked() {
            let mut copy = project.frames[st.active_frame].clone();
            copy.id = uuid::Uuid::new_v4().to_string();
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
        if project.frames.len() > 1 && icon_button(ui, atlas, EmbeddedIcon::UiTrash, Vec2::splat(24.0), false, "Excluir Quadro", colors).clicked() {
            project.frames.remove(st.active_frame);
            if st.active_frame >= project.frames.len() { st.active_frame = project.frames.len() - 1; }
        }
        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
            ui.label(RichText::new(format!("Quadro {} / {}", st.active_frame + 1, project.frames.len())).size(10.5).color(colors.text_dim));
        });
    });

    ui.add_space(6.0);
    egui::ScrollArea::horizontal().id_salt("timeline_strip").show(ui, |ui| {
        ui.horizontal(|ui| {
            ui.spacing_mut().item_spacing = Vec2::new(6.0, 0.0);
            for (i, frame) in project.frames.iter().enumerate() {
                let sel = i == st.active_frame;
                let (rect, resp) = ui.allocate_exact_size(Vec2::new(78.0, 56.0), Sense::click());
                // White mini frame preview thumbnail
                ui.painter().rect_filled(rect, Rounding::same(6.0), Color32::WHITE);
                let sx = rect.width() / project.width.max(1) as f32;
                let sy = rect.height() / project.height.max(1) as f32;
                draw_frame_strokes(&ui.painter_at(rect), frame, rect, sx, sy, None);
                ui.painter().rect_stroke(
                    rect,
                    Rounding::same(6.0),
                    Stroke::new(if sel { 2.4 } else { 1.0 }, if sel { colors.playhead } else { colors.border }),
                );
                // Frame number badge
                let nb = Rect::from_min_size(rect.left_top() + Vec2::splat(3.0), Vec2::new(18.0, 15.0));
                ui.painter().rect_filled(nb, Rounding::same(3.0), if sel { colors.playhead } else { Color32::from_black_alpha(180) });
                ui.painter().text(nb.center(), Align2::CENTER_CENTER, format!("{}", i + 1), egui::FontId::proportional(9.5), Color32::WHITE);
                if frame.hold_count > 1 {
                    ui.painter().text(rect.right_bottom() - Vec2::new(4.0, 2.0), Align2::RIGHT_BOTTOM, format!("{}x", frame.hold_count), egui::FontId::proportional(9.5), Color32::BLACK);
                }
                if resp.clicked() { st.active_frame = i; }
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
        if !layer.visible || layer.is_folder { continue; }
        let layer_alpha = layer.opacity.clamp(0.0, 1.0);
        if layer_alpha <= 0.01 { continue; }
        for ds in &layer.strokes {
            let effective_tint = tint.map(|t| t.linear_multiply(layer_alpha));
            if effective_tint.is_some() || layer_alpha >= 0.99 {
                draw_variable_width_stroke(painter, ds, paper_rect, sx, sy, effective_tint);
            } else {
                let mut faded = ds.clone();
                faded.opacity *= layer_alpha;
                draw_variable_width_stroke(painter, &faded, paper_rect, sx, sy, None);
            }
        }
    }
}

pub fn export_active_frame_png(project: &AnimationProject, frame_index: usize) -> Result<String, String> {
    let frame = project.frames.get(frame_index).ok_or("Quadro inválido")?;
    let path = rfd::FileDialog::new()
        .add_filter("PNG Image", &["png"])
        .set_file_name(format!("{}_f{:03}.png", project.name.replace(' ', "_"), frame_index + 1))
        .save_file()
        .ok_or("Exportação cancelada")?;

    let w = project.width.clamp(320, 4096);
    let h = project.height.clamp(320, 4096);
    let bg_r = ((project.background_argb >> 16) & 0xFF) as u8;
    let bg_g = ((project.background_argb >> 8) & 0xFF) as u8;
    let bg_b = (project.background_argb & 0xFF) as u8;
    let mut img = image::RgbaImage::from_pixel(w, h, image::Rgba([bg_r, bg_g, bg_b, 255]));
    let blend_px = |img: &mut image::RgbaImage, ix: i32, iy: i32, r: u8, g: u8, b: u8, a: f32| {
        if ix >= 0 && ix < w as i32 && iy >= 0 && iy < h as i32 {
            let p = img.get_pixel_mut(ix as u32, iy as u32);
            let inv = 1.0 - a;
            p[0] = (r as f32 * a + p[0] as f32 * inv).clamp(0.0, 255.0) as u8;
            p[1] = (g as f32 * a + p[1] as f32 * inv).clamp(0.0, 255.0) as u8;
            p[2] = (b as f32 * a + p[2] as f32 * inv).clamp(0.0, 255.0) as u8;
            p[3] = 255;
        }
    };
    let draw_seg = |img: &mut image::RgbaImage, x0: f32, y0: f32, x1: f32, y1: f32, rad: i32, r: u8, g: u8, b: u8, a: f32| {
        let steps = (x1 - x0).hypot(y1 - y0).max(1.0) as i32;
        for k in 0..=steps {
            let t = k as f32 / steps as f32;
            let px = (x0 + (x1 - x0) * t) as i32;
            let py = (y0 + (y1 - y0) * t) as i32;
            for dy in -rad..=rad {
                for dx in -rad..=rad {
                    if dx * dx + dy * dy <= rad * rad {
                        blend_px(img, px + dx, py + dy, r, g, b, a);
                    }
                }
            }
        }
    };
    for layer in frame.layers.iter().filter(|l| l.visible && !l.is_folder) {
        let la = layer.opacity.clamp(0.0, 1.0);
        if la <= 0.01 { continue; }
        for s in &layer.strokes {
            let r = ((s.color_argb >> 16) & 0xFF) as u8;
            let g = ((s.color_argb >> 8) & 0xFF) as u8;
            let b = (s.color_argb & 0xFF) as u8;
            let alpha = (s.opacity * la).clamp(0.02, 1.0);
            let base_rad = (s.brush_size * 0.45).round().max(1.0) as i32;
            match s.tool {
                ToolType::Line if s.points.len() >= 2 => {
                    let a = &s.points[0];
                    let z = &s.points[s.points.len() - 1];
                    draw_seg(&mut img, a.x, a.y, z.x, z.y, base_rad, r, g, b, alpha);
                }
                ToolType::Rectangle if s.points.len() >= 2 => {
                    let a = &s.points[0];
                    let z = &s.points[s.points.len() - 1];
                    draw_seg(&mut img, a.x, a.y, z.x, a.y, base_rad, r, g, b, alpha);
                    draw_seg(&mut img, z.x, a.y, z.x, z.y, base_rad, r, g, b, alpha);
                    draw_seg(&mut img, z.x, z.y, a.x, z.y, base_rad, r, g, b, alpha);
                    draw_seg(&mut img, a.x, z.y, a.x, a.y, base_rad, r, g, b, alpha);
                }
                ToolType::Circle if s.points.len() >= 2 => {
                    let a = &s.points[0];
                    let z = &s.points[s.points.len() - 1];
                    let radius = (z.x - a.x).hypot(z.y - a.y).max(1.0);
                    let segs = 72;
                    for i in 0..segs {
                        let t0 = (i as f32 / segs as f32) * std::f32::consts::TAU;
                        let t1 = ((i + 1) as f32 / segs as f32) * std::f32::consts::TAU;
                        draw_seg(
                            &mut img,
                            a.x + t0.cos() * radius,
                            a.y + t0.sin() * radius,
                            a.x + t1.cos() * radius,
                            a.y + t1.sin() * radius,
                            base_rad,
                            r, g, b, alpha,
                        );
                    }
                }
                _ => {
                    for pair in s.points.windows(2) {
                        let rad = ((s.brush_size * ((pair[0].pressure + pair[1].pressure) * 0.5)) * 0.45).round().max(1.0) as i32;
                        draw_seg(&mut img, pair[0].x, pair[0].y, pair[1].x, pair[1].y, rad, r, g, b, alpha);
                    }
                }
            }
        }
    }
    img.save(&path).map_err(|e| format!("Erro PNG: {}", e))?;
    Ok(path.to_string_lossy().to_string())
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
        if intersect { inside = !inside; }
        j = i;
    }
    inside
}
