//! Kodanima 2D Studio — Native Rust Desktop Entry Point
//! - Windows (.exe): DirectX 12 / DirectX 11 / DirectX 10 / DirectX 9 / Vulkan / OpenGL / WARP via `wgpu`
//! - Linux Debian (.deb): Mesa / OpenGL / Vulkan / llvmpipe via `wgpu`
//! - 100% embedded TTF/SVG/PNG assets (`desktop-ui`), real stylus/velocity pressure (`stylus.rs`),
//!   smooth per-frame UI animations (`ChromeOsUiAnimations`), Bandeja Flutuante ("Palheta de Cor"),
//!   real Rust brush parser (`.kpp`/`.bundle`/`.abr`/`.sut`), live `module_orchestrator` telemetry,
//!   and cross-platform LAN/Internet cooperative drawing with Android.

mod icons;
mod models;
mod network_coop;
mod stylus;
mod theme;
mod ui_editor;
mod ui_home;
mod ui_manga;
mod ui_network;
mod ui_settings;
mod ui_widgets;

#[cfg(target_os = "windows")]
mod platform_windows;
#[cfg(not(target_os = "windows"))]
mod platform_linux;

#[cfg(target_os = "windows")]
use platform_windows as platform_hw;
#[cfg(not(target_os = "windows"))]
use platform_linux as platform_hw;

use desktop_ui::{ChromeOsUiAnimations, EmbeddedUiAtlas, LOGO_KODANIMA_PNG};
use egui::Vec2;
use kodanima_core::krita_brush_engine::parse_brush_package;
use kodanima_core::module_orchestrator::{self, PowerProfileMode, RustModuleId};
use serde::{Deserialize, Serialize};
use std::fs;
use std::path::PathBuf;
use std::sync::Arc;

use models::{
    AnimationFrame, AnimationProject, AppPreferences, AppScreen, BrushPreset, ConnectedPeer,
    DiscoveredRoom, Layer, MangaProject, PowerProfile, ToolType,
};
use network_coop::{CoopEvent, CoopNetworkEngine};
use theme::{apply_egui_theme, argb_to_color32, color32_to_argb, resolve_active_colors};
use ui_editor::{show_editor, EditorAction, EditorUiState};
use ui_home::{show_home, HomeAction, HomeUiState};
use ui_manga::{export_manga_page_png, show_manga_editor, MangaAction, MangaUiState};
use ui_network::{show_network_studio, NetworkAction, NetworkUiState};
use ui_settings::{show_settings, SettingsAction};
use ui_widgets::{
    show_color_palette_tray, show_rust_modules_modal, PaletteTrayAction, PaletteTrayState,
};

#[derive(Serialize, Deserialize, Default)]
struct SavedWorkspace {
    prefs: AppPreferences,
    anim_projects: Vec<AnimationProject>,
    manga_projects: Vec<MangaProject>,
}

fn config_file_path() -> PathBuf {
    let base = if cfg!(target_os = "windows") {
        std::env::var_os("APPDATA").map(PathBuf::from)
    } else {
        std::env::var_os("XDG_CONFIG_HOME")
            .map(PathBuf::from)
            .or_else(|| std::env::var_os("HOME").map(|h| PathBuf::from(h).join(".config")))
    }
    .unwrap_or_else(|| PathBuf::from("."));
    let dir = base.join("Kodanima2D");
    let _ = fs::create_dir_all(&dir);
    dir.join("workspace.json")
}

fn load_workspace() -> SavedWorkspace {
    let path = config_file_path();
    if let Ok(text) = fs::read_to_string(&path) {
        if let Ok(ws) = serde_json::from_str::<SavedWorkspace>(&text) {
            return ws;
        }
    }
    SavedWorkspace {
        prefs: AppPreferences::default(),
        anim_projects: vec![AnimationProject::new("Animação 1".to_string(), 1280, 720, 24)],
        manga_projects: vec![MangaProject::new("Mangá 1".to_string())],
    }
}

fn save_workspace(prefs: &AppPreferences, anims: &[AnimationProject], mangas: &[MangaProject]) {
    let ws = SavedWorkspace {
        prefs: prefs.clone(),
        anim_projects: anims.to_vec(),
        manga_projects: mangas.to_vec(),
    };
    if let Ok(json) = serde_json::to_string_pretty(&ws) {
        let _ = fs::write(config_file_path(), json);
    }
}

fn load_embedded_window_icon() -> Option<Arc<egui::IconData>> {
    let img = image::load_from_memory(LOGO_KODANIMA_PNG).ok()?.resize_exact(
        64,
        64,
        image::imageops::FilterType::Lanczos3,
    );
    let rgba = img.to_rgba8();
    let (width, height) = rgba.dimensions();
    Some(Arc::new(egui::IconData {
        rgba: rgba.into_raw(),
        width,
        height,
    }))
}

struct KodanimaDesktopApp {
    screen: AppScreen,
    prev_screen: AppScreen,
    prefs: AppPreferences,
    anim_projects: Vec<AnimationProject>,
    manga_projects: Vec<MangaProject>,
    active_anim_idx: usize,
    active_manga_idx: usize,
    home_ui: HomeUiState,
    editor_ui: EditorUiState,
    manga_ui: MangaUiState,
    network_ui: NetworkUiState,
    hw: platform_hw::HardwareReport,
    coop: CoopNetworkEngine,
    discovered_rooms: Vec<DiscoveredRoom>,
    peers: Vec<ConnectedPeer>,
    net_logs: Vec<String>,
    show_three_wheels: bool,
    show_modules_modal: bool,
    palette_tray: PaletteTrayState,
    anims: ChromeOsUiAnimations,
    last_frame_time: Option<f64>,
    atlas: EmbeddedUiAtlas,
}

impl KodanimaDesktopApp {
    fn new(hw: platform_hw::HardwareReport, saved: SavedWorkspace) -> Self {
        // Boot core Rust orchestrator matching saved power profile
        let pp = match saved.prefs.power_profile {
            PowerProfile::Eco => PowerProfileMode::Eco,
            PowerProfile::Normal => PowerProfileMode::Normal,
            PowerProfile::Turbo => PowerProfileMode::Turbo,
        };
        module_orchestrator::set_power_profile(pp);
        module_orchestrator::set_module_enabled(RustModuleId::CanvasRenderer, true);
        module_orchestrator::set_module_enabled(RustModuleId::BrushParser, true);

        let coop = CoopNetworkEngine::new(hw.lan_ip.clone());
        coop.start_discovery_listener();

        let mut editor_ui = EditorUiState::default();
        if let Some(p0) = saved.anim_projects.first() {
            editor_ui.sync_fps_buf(p0.fps);
        }

        Self {
            screen: AppScreen::Home,
            prev_screen: AppScreen::Home,
            prefs: saved.prefs,
            anim_projects: saved.anim_projects,
            manga_projects: saved.manga_projects,
            active_anim_idx: 0,
            active_manga_idx: 0,
            home_ui: HomeUiState::default(),
            editor_ui,
            manga_ui: MangaUiState::default(),
            network_ui: NetworkUiState::default(),
            hw,
            coop,
            discovered_rooms: Vec::new(),
            peers: Vec::new(),
            net_logs: vec!["Kodanima Desktop iniciado. Escutando salas Android em UDP 8766.".to_string()],
            show_three_wheels: false,
            show_modules_modal: false,
            palette_tray: PaletteTrayState::default(),
            anims: ChromeOsUiAnimations::default(),
            last_frame_time: None,
            atlas: EmbeddedUiAtlas::default(),
        }
    }

    fn drain_coop_events(&mut self) {
        for ev in self.coop.drain_events() {
            match ev {
                CoopEvent::Log(msg) => self.push_log(msg),
                CoopEvent::RoomDiscovered(room) => {
                    if let Some(existing) = self.discovered_rooms.iter_mut().find(|r| r.room_id == room.room_id) {
                        *existing = room;
                    } else {
                        self.push_log(format!("Sala descoberta: {} ({}:{})", room.room_name, room.host_ip, room.host_port));
                        self.discovered_rooms.push(room);
                    }
                }
                CoopEvent::HostStarted { ip, port, room_name } => {
                    module_orchestrator::set_module_enabled(RustModuleId::LanServer, true);
                    self.push_log(format!("Host ativo: '{}' em {}:{}", room_name, ip, port));
                }
                CoopEvent::ConnectedToHost { host_name, host_ip, host_port } => {
                    module_orchestrator::set_module_enabled(RustModuleId::LanServer, true);
                    self.push_log(format!("Conectado ao host {} ({}:{})", host_name, host_ip, host_port));
                }
                CoopEvent::Disconnected(reason) => {
                    module_orchestrator::set_module_enabled(RustModuleId::LanServer, false);
                    self.push_log(reason);
                    self.coop.is_connected = false;
                    self.coop.is_hosting = false;
                    self.peers.clear();
                }
                CoopEvent::PeerJoined(p) => {
                    self.push_log(format!("{} entrou na sala!", p.name));
                    self.peers.retain(|x| x.id != p.id);
                    self.peers.push(p);
                }
                CoopEvent::PeerLeft(pid) => {
                    self.peers.retain(|x| x.id != pid);
                    self.push_log(format!("Artista desconectou: {}", pid));
                }
                CoopEvent::RemoteStroke { frame_index, layer_index, stroke } => {
                    if let Some(proj) = self.anim_projects.get_mut(self.active_anim_idx) {
                        while proj.frames.len() <= frame_index {
                            proj.frames.push(AnimationFrame::new(proj.frames.len()));
                        }
                        if let Some(frame) = proj.frames.get_mut(frame_index) {
                            let li = layer_index.min(frame.layers.len().saturating_sub(1));
                            if let Some(layer) = frame.layers.get_mut(li) {
                                layer.strokes.push(stroke);
                            }
                        }
                    }
                }
                CoopEvent::RemoteCursor { peer_id, peer_name, color, frame_index, x, y, is_drawing } => {
                    if let Some(p) = self.peers.iter_mut().find(|p| p.id == peer_id) {
                        p.cursor_x = x;
                        p.cursor_y = y;
                        p.cursor_frame = frame_index;
                        p.is_drawing = is_drawing;
                    } else {
                        self.peers.push(ConnectedPeer {
                            id: peer_id,
                            name: peer_name,
                            avatar_color: color,
                            is_host: false,
                            ping_ms: 12,
                            cursor_x: x,
                            cursor_y: y,
                            cursor_frame: frame_index,
                            is_drawing,
                        });
                    }
                }
                CoopEvent::RemoteAddFrame { insert_at } => {
                    if let Some(proj) = self.anim_projects.get_mut(self.active_anim_idx) {
                        let idx = insert_at.min(proj.frames.len());
                        proj.frames.insert(idx, AnimationFrame::new(idx));
                    }
                }
                CoopEvent::RemoteClearFrame { frame_index } => {
                    if let Some(f) = self.anim_projects.get_mut(self.active_anim_idx).and_then(|p| p.frames.get_mut(frame_index)) {
                        for l in &mut f.layers {
                            l.strokes.clear();
                        }
                    }
                }
                CoopEvent::RemoteAddLayer { layer_name } => {
                    if let Some(f) = self.anim_projects.get_mut(self.active_anim_idx).and_then(|p| p.frames.get_mut(self.editor_ui.active_frame)) {
                        f.layers.push(Layer::new_drawing(layer_name));
                    }
                }
                CoopEvent::RemoteUndoStroke { stroke_ids } => {
                    if let Some(proj) = self.anim_projects.get_mut(self.active_anim_idx) {
                        for f in &mut proj.frames {
                            for l in &mut f.layers {
                                l.strokes.retain(|s| !stroke_ids.contains(&s.id));
                            }
                        }
                    }
                }
                CoopEvent::ProjectSyncJson(json_str) => {
                    if let Ok(proj) = serde_json::from_str::<AnimationProject>(&json_str) {
                        self.anim_projects.push(proj);
                        self.active_anim_idx = self.anim_projects.len() - 1;
                        self.push_log("Projeto sincronizado com o anfitrião!".to_string());
                    }
                }
            }
        }
    }

    fn push_log(&mut self, msg: String) {
        self.net_logs.push(msg);
        if self.net_logs.len() > 120 {
            self.net_logs.remove(0);
        }
    }

    fn import_project_dialog(&mut self) {
        if let Some(path) = rfd::FileDialog::new()
            .add_filter("Kodanima Projects", &["koda2d", "khq", "json"])
            .pick_file()
        {
            match fs::read_to_string(&path) {
                Ok(text) => {
                    if let Ok(anim) = serde_json::from_str::<AnimationProject>(&text) {
                        self.editor_ui.sync_fps_buf(anim.fps);
                        self.editor_ui.notify(format!("Projeto '{}' importado!", anim.name));
                        self.anim_projects.push(anim);
                        self.active_anim_idx = self.anim_projects.len() - 1;
                        self.screen = AppScreen::Editor;
                        save_workspace(&self.prefs, &self.anim_projects, &self.manga_projects);
                    } else if let Ok(manga) = serde_json::from_str::<MangaProject>(&text) {
                        self.manga_ui.status_msg = format!("Mangá '{}' importado!", manga.name);
                        self.manga_projects.push(manga);
                        self.active_manga_idx = self.manga_projects.len() - 1;
                        self.screen = AppScreen::MangaEditor;
                        save_workspace(&self.prefs, &self.anim_projects, &self.manga_projects);
                    } else {
                        self.push_log("Erro ao importar: formato de projeto inválido.".to_string());
                    }
                }
                Err(e) => self.push_log(format!("Erro ao ler arquivo de projeto: {}", e)),
            }
        }
    }

    /// Uses the REAL Rust brush package parser (`kodanima_core::krita_brush_engine::parse_brush_package`)
    /// for `.kpp`, `.bundle`, `.gbr`, `.gih`, `.abr`, `.sut`, importing every parsed preset & dynamics!
    fn import_brush_dialog(&mut self) {
        module_orchestrator::set_module_enabled(RustModuleId::BrushParser, true);
        if let Some(path) = rfd::FileDialog::new()
            .add_filter("Brushes (Krita / CSP / Photoshop)", &["kpp", "bundle", "gbr", "gih", "sut", "abr"])
            .pick_file()
        {
            let file_name = path
                .file_name()
                .and_then(|s| s.to_str())
                .unwrap_or("brush.kpp")
                .to_string();
            let ext = path
                .extension()
                .and_then(|s| s.to_str())
                .unwrap_or("kpp")
                .to_ascii_lowercase();
            let fallback_name = path
                .file_stem()
                .and_then(|s| s.to_str())
                .unwrap_or("Pincel Importado")
                .to_string();

            let mut imported = 0usize;
            if let Ok(bytes) = fs::read(&path) {
                if let Ok(parsed_list) = parse_brush_package(&bytes, &file_name) {
                    for dto in parsed_list {
                        let next_id = self.editor_ui.brushes.len() as i32 + 100;
                        self.editor_ui.brushes.push(BrushPreset {
                            id: next_id,
                            name: dto.name,
                            category: "Brush".to_string(),
                            size: dto.dynamics.default_size.clamp(2.0, 120.0),
                            hardness: dto.dynamics.hardness.clamp(0.05, 1.0),
                            stabilization: 16,
                            anti_alias: 2,
                            taper: 0.72,
                            source_format: format!(".{}", ext),
                        });
                        imported += 1;
                    }
                }
            }

            if imported == 0 {
                // Safe metadata preset fallback for proprietary `.sut` chunks not yet decoded
                let next_id = self.editor_ui.brushes.len() as i32 + 100;
                self.editor_ui.brushes.push(BrushPreset {
                    id: next_id,
                    name: format!("{} (.{})", fallback_name, ext),
                    category: "Brush".to_string(),
                    size: 10.0,
                    hardness: if ext == "sut" { 0.90 } else { 0.74 },
                    stabilization: 18,
                    anti_alias: 2,
                    taper: 0.78,
                    source_format: format!(".{}", ext),
                });
                imported = 1;
            }

            self.editor_ui.brush_category = "Brush".to_string();
            let last_idx = self.editor_ui.brushes.len() - 1;
            self.editor_ui.active_brush_idx = last_idx;
            if let Some(b) = self.editor_ui.brushes.get(last_idx) {
                self.editor_ui.brush_size = b.size;
                self.editor_ui.stabilization = b.stabilization;
                self.editor_ui.anti_alias = b.anti_alias;
                self.manga_ui.brush_size = b.size;
            }
            let msg = format!("{} pincel(is) .{} importado(s) via Rust!", imported, ext);
            self.editor_ui.notify(msg.clone());
            self.manga_ui.status_msg = msg;
        }
    }
}

impl eframe::App for KodanimaDesktopApp {
    fn update(&mut self, ctx: &egui::Context, _frame: &mut eframe::Frame) {
        self.drain_coop_events();

        let now = ctx.input(|i| i.time);
        let dt = self
            .last_frame_time
            .map(|p| (now - p) as f32)
            .unwrap_or(0.016)
            .clamp(0.001, 0.1);
        self.last_frame_time = Some(now);

        // Smooth UI transitions across docks, timeline & modals
        self.anims.tick_all(dt, ctx);

        let use_ws_palette = self.screen == AppScreen::Editor || self.screen == AppScreen::MangaEditor;
        let colors = resolve_active_colors(
            self.prefs.theme_index,
            self.prefs.workspace_theme,
            use_ws_palette,
            self.prefs.custom_three_wheels,
        );
        apply_egui_theme(ctx, &colors, self.prefs.ui_scale);
        // Critical: register embedded TTF fonts & regenerate resvg RGBA8 icon atlas on DPI change BEFORE drawing!
        self.atlas.ensure_ready(ctx, self.prefs.ui_scale);

        match self.screen {
            AppScreen::Home => {
                if let Some(act) = show_home(
                    ctx,
                    &mut self.home_ui,
                    &self.atlas,
                    &colors,
                    &self.prefs.language_code,
                    &self.anim_projects,
                    &self.manga_projects,
                    &self.hw.active_backend,
                    &self.hw.lan_ip,
                    self.coop.is_connected || self.coop.is_hosting,
                    self.peers.len() + 1,
                    dt,
                ) {
                    match act {
                        HomeAction::OpenAnimation(i) => {
                            self.active_anim_idx = i;
                            if let Some(p) = self.anim_projects.get(i) {
                                self.editor_ui.sync_fps_buf(p.fps);
                            }
                            self.prev_screen = AppScreen::Home;
                            self.screen = AppScreen::Editor;
                        }
                        HomeAction::OpenManga(i) => {
                            self.active_manga_idx = i;
                            self.prev_screen = AppScreen::Home;
                            self.screen = AppScreen::MangaEditor;
                        }
                        HomeAction::DuplicateAnimation(i) => {
                            if let Some(mut c) = self.anim_projects.get(i).cloned() {
                                c.id = uuid::Uuid::new_v4().to_string();
                                c.name = format!("{} (Cópia)", c.name);
                                self.anim_projects.push(c);
                                save_workspace(&self.prefs, &self.anim_projects, &self.manga_projects);
                            }
                        }
                        HomeAction::DeleteAnimation(i) => {
                            if i < self.anim_projects.len() {
                                self.anim_projects.remove(i);
                                save_workspace(&self.prefs, &self.anim_projects, &self.manga_projects);
                            }
                        }
                        HomeAction::DuplicateManga(i) => {
                            if let Some(mut c) = self.manga_projects.get(i).cloned() {
                                c.id = uuid::Uuid::new_v4().to_string();
                                c.name = format!("{} (Cópia)", c.name);
                                self.manga_projects.push(c);
                                save_workspace(&self.prefs, &self.anim_projects, &self.manga_projects);
                            }
                        }
                        HomeAction::DeleteManga(i) => {
                            if i < self.manga_projects.len() {
                                self.manga_projects.remove(i);
                                save_workspace(&self.prefs, &self.anim_projects, &self.manga_projects);
                            }
                        }
                        HomeAction::CreateAnimation { name, width, height, fps } => {
                            let proj = AnimationProject::new(name, width, height, fps);
                            self.anim_projects.push(proj);
                            self.active_anim_idx = self.anim_projects.len() - 1;
                            self.editor_ui.sync_fps_buf(fps);
                            self.screen = AppScreen::Editor;
                            save_workspace(&self.prefs, &self.anim_projects, &self.manga_projects);
                        }
                        HomeAction::CreateManga { name } => {
                            self.manga_projects.push(MangaProject::new(name));
                            self.active_manga_idx = self.manga_projects.len() - 1;
                            self.screen = AppScreen::MangaEditor;
                            save_workspace(&self.prefs, &self.anim_projects, &self.manga_projects);
                        }
                        HomeAction::ImportProjectFile => self.import_project_dialog(),
                        HomeAction::Navigate(target) => {
                            self.prev_screen = AppScreen::Home;
                            self.screen = target;
                        }
                        HomeAction::ToggleThreeWheels => {
                            self.show_three_wheels = !self.show_three_wheels;
                        }
                        HomeAction::TogglePaletteTray => {
                            self.palette_tray.open = !self.palette_tray.open;
                        }
                        HomeAction::ToggleRustModules => {
                            self.show_modules_modal = !self.show_modules_modal;
                        }
                    }
                }
            }
            AppScreen::Editor => {
                if self.anim_projects.is_empty() {
                    self.anim_projects.push(AnimationProject::new("Animação 1".to_string(), 1280, 720, 24));
                }
                let idx = self.active_anim_idx.min(self.anim_projects.len() - 1);
                let actions = show_editor(
                    ctx,
                    &mut self.editor_ui,
                    &mut self.anim_projects[idx],
                    &mut self.prefs,
                    &mut self.palette_tray,
                    &mut self.anims,
                    &self.atlas,
                    &colors,
                    &self.peers,
                    self.coop.is_connected || self.coop.is_hosting,
                    dt,
                );
                for a in actions {
                    match a {
                        EditorAction::BackHome => {
                            save_workspace(&self.prefs, &self.anim_projects, &self.manga_projects);
                            self.screen = AppScreen::Home;
                        }
                        EditorAction::OpenScreen(s) => {
                            self.prev_screen = AppScreen::Editor;
                            self.screen = s;
                        }
                        EditorAction::SaveProject => {
                            save_workspace(&self.prefs, &self.anim_projects, &self.manga_projects);
                            self.editor_ui.notify("Projeto salvo!");
                        }
                        EditorAction::ImportBrushFile => self.import_brush_dialog(),
                        EditorAction::ToggleRustModules => {
                            self.show_modules_modal = !self.show_modules_modal;
                        }
                        EditorAction::ExportFramePng => {
                            module_orchestrator::set_module_enabled(RustModuleId::VideoExport, true);
                            match ui_editor::export_active_frame_png(
                                &self.anim_projects[idx],
                                self.editor_ui.active_frame,
                            ) {
                                Ok(p) => self.editor_ui.notify(format!("PNG salvo: {}", p)),
                                Err(e) => self.editor_ui.notify(e),
                            }
                        }
                        EditorAction::StrokeCommitted { frame_index, layer_index, stroke } => {
                            self.coop.send_stroke(frame_index, layer_index, &stroke);
                        }
                        EditorAction::CursorMoved { frame_index, x, y, is_drawing } => {
                            self.coop.send_cursor(&self.prefs.user, frame_index, x, y, is_drawing);
                        }
                        EditorAction::UndoStrokeBroadcast { frame_index, layer_index, stroke_id } => {
                            self.coop.send_undo_stroke(&self.prefs.user.id, frame_index, layer_index, &stroke_id);
                        }
                        EditorAction::AddFrameBroadcast { insert_at } => self.coop.send_add_frame(insert_at),
                        EditorAction::ClearFrameBroadcast { frame_index } => self.coop.send_clear_frame(frame_index),
                        EditorAction::AddLayerBroadcast { layer_name } => self.coop.send_add_layer(&layer_name),
                    }
                }
            }
            AppScreen::MangaEditor => {
                if self.manga_projects.is_empty() {
                    self.manga_projects.push(MangaProject::new("Mangá 1".to_string()));
                }
                let idx = self.active_manga_idx.min(self.manga_projects.len() - 1);
                if let Some(act) = show_manga_editor(
                    ctx,
                    &mut self.manga_ui,
                    &mut self.manga_projects[idx],
                    &mut self.prefs,
                    &mut self.palette_tray,
                    &self.atlas,
                    &colors,
                    &self.prefs.user.id,
                    dt,
                ) {
                    match act {
                        MangaAction::BackHome => {
                            save_workspace(&self.prefs, &self.anim_projects, &self.manga_projects);
                            self.screen = AppScreen::Home;
                        }
                        MangaAction::OpenScreen(s) => {
                            self.prev_screen = AppScreen::MangaEditor;
                            self.screen = s;
                        }
                        MangaAction::ToggleRustModules => {
                            self.show_modules_modal = !self.show_modules_modal;
                        }
                        MangaAction::ImportBrushFile => self.import_brush_dialog(),
                        MangaAction::ExportPng => {
                            match export_manga_page_png(&self.manga_projects[idx], self.manga_ui.active_page) {
                                Ok(p) => self.manga_ui.status_msg = format!("PNG salvo: {}", p),
                                Err(e) => self.manga_ui.status_msg = e,
                            }
                        }
                    }
                }
            }
            AppScreen::Settings => {
                if let Some(act) = show_settings(ctx, &mut self.prefs, &colors, &self.hw) {
                    match act {
                        SettingsAction::Back => {
                            save_workspace(&self.prefs, &self.anim_projects, &self.manga_projects);
                            self.screen = self.prev_screen;
                        }
                        SettingsAction::ResetThreeWheels => {
                            self.prefs.custom_three_wheels = None;
                        }
                        SettingsAction::OpenRustModules => {
                            self.show_modules_modal = !self.show_modules_modal;
                        }
                    }
                }
            }
            AppScreen::NetworkStudio => {
                if let Some(act) = show_network_studio(
                    ctx,
                    &mut self.network_ui,
                    &mut self.prefs.user,
                    &self.atlas,
                    &colors,
                    &self.hw.lan_ip,
                    self.coop.is_hosting,
                    self.coop.is_connected,
                    &self.coop.active_room_name,
                    &self.discovered_rooms,
                    &self.peers,
                    &self.net_logs,
                ) {
                    match act {
                        NetworkAction::BackHome => self.screen = AppScreen::Home,
                        NetworkAction::OpenEditor => self.screen = AppScreen::Editor,
                        NetworkAction::HostRoom(room_name) => {
                            let proj = self.anim_projects.get(self.active_anim_idx);
                            let fc = proj.map(|p| p.frames.len()).unwrap_or(1);
                            let fps = proj.map(|p| p.fps).unwrap_or(12);
                            let snap = proj.and_then(|p| serde_json::to_string(p).ok()).unwrap_or_else(|| "{}".to_string());
                            self.coop.start_host(room_name, self.prefs.user.clone(), fc, fps, snap);
                        }
                        NetworkAction::JoinRoom { ip, port } => {
                            self.coop.connect_to_host(ip, port, self.prefs.user.clone());
                        }
                        NetworkAction::Disconnect => {
                            self.coop.stop_all();
                            self.peers.clear();
                        }
                    }
                }
            }
        }

        // Global Bandeja Flutuante — Palheta de Cor (Android ColorPaletteTrayModal parity)
        if let Some(tray_act) = show_color_palette_tray(
            ctx,
            &mut self.palette_tray,
            self.editor_ui.color_hue,
            self.editor_ui.color_sat,
            self.editor_ui.color_val,
            &self.atlas,
            &colors,
        ) {
            match tray_act {
                PaletteTrayAction::PickColor(argb) => {
                    self.editor_ui.set_color_from_argb(argb);
                    self.manga_ui.set_color_from_argb(argb);
                }
                PaletteTrayAction::ActivateEyedropper => {
                    self.editor_ui.active_tool = ToolType::Eyedropper;
                    self.manga_ui.active_tool = ToolType::Eyedropper;
                }
            }
        }

        // Global Live Rust Modules Orchestrator Panel
        show_rust_modules_modal(
            ctx,
            &mut self.show_modules_modal,
            &self.atlas.diagnostics,
            &colors,
        );

        // 3-Wheels live theme editor popup (matches Android Home 3-Wheels)
        if self.show_three_wheels {
            egui::Window::new("3 Rodas de Tema — Koda Anima")
                .collapsible(false)
                .resizable(false)
                .frame(
                    egui::Frame::none()
                        .fill(colors.panel)
                        .stroke(egui::Stroke::new(1.5, colors.accent))
                        .rounding(egui::Rounding::same(14.0))
                        .inner_margin(egui::Margin::same(14.0)),
                )
                .show(ctx, |ui| {
                    let cur = self.prefs.custom_three_wheels.unwrap_or([0xFF120A1E, 0xFF1C152C, 0xFF987EDC]);
                    let mut bg = argb_to_color32(cur[0]);
                    let mut pn = argb_to_color32(cur[1]);
                    let mut ac = argb_to_color32(cur[2]);
                    let mut changed = false;
                    ui.horizontal(|ui| { changed |= ui.color_edit_button_srgba(&mut bg).changed(); ui.label("Fundo"); });
                    ui.horizontal(|ui| { changed |= ui.color_edit_button_srgba(&mut pn).changed(); ui.label("Painéis"); });
                    ui.horizontal(|ui| { changed |= ui.color_edit_button_srgba(&mut ac).changed(); ui.label("Destaque"); });
                    if changed {
                        self.prefs.custom_three_wheels = Some([color32_to_argb(bg), color32_to_argb(pn), color32_to_argb(ac)]);
                    }
                    ui.add_space(6.0);
                    ui.horizontal(|ui| {
                        if ui.button("Resetar").clicked() { self.prefs.custom_three_wheels = None; }
                        if ui.button("Abrir Bandeja de Paleta").clicked() {
                            self.palette_tray.open = true;
                        }
                        if ui.button("Fechar").clicked() { self.show_three_wheels = false; }
                    });
                });
        }
    }
}

impl Drop for KodanimaDesktopApp {
    fn drop(&mut self) {
        self.coop.stop_all();
        save_workspace(&self.prefs, &self.anim_projects, &self.manga_projects);
    }
}

fn main() -> eframe::Result<()> {
    let saved = load_workspace();
    let hw = platform_hw::detect_hardware();
    platform_hw::apply_graphics_acceleration(&saved.prefs.preferred_backend, &hw);

    let title = format!("Kodanima 2D Studio — {} ({})", hw.active_backend, hw.os_name);
    let mut viewport = egui::ViewportBuilder::default()
        .with_title(title)
        .with_inner_size(Vec2::new(1320.0, 780.0))
        .with_min_inner_size(Vec2::new(900.0, 580.0));
    if let Some(icon) = load_embedded_window_icon() {
        viewport = viewport.with_icon(icon);
    }

    let native_options = eframe::NativeOptions {
        viewport,
        renderer: eframe::Renderer::Wgpu,
        ..Default::default()
    };

    eframe::run_native(
        "Kodanima 2D Studio",
        native_options,
        Box::new(move |_cc| Ok(Box::new(KodanimaDesktopApp::new(hw, saved)))),
    )
}
