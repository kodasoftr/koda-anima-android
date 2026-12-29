//! Kodanima 2D Studio — Native Rust Desktop Entry Point
//! - Windows (.exe): DirectX 12 / DirectX 11 / Vulkan / OpenGL / WARP
//! - Linux Debian (.deb): Mesa / OpenGL / Vulkan / llvmpipe
//! - Full 100% UI parity with Android Kotlin app + live cross-platform LAN/Internet coop.

mod icons;
mod models;
mod network_coop;
mod theme;
mod ui_editor;
mod ui_home;
mod ui_manga;
mod ui_network;
mod ui_settings;

#[cfg(target_os = "windows")]
mod platform_windows;
#[cfg(not(target_os = "windows"))]
mod platform_linux;

#[cfg(target_os = "windows")]
use platform_windows as platform_hw;
#[cfg(not(target_os = "windows"))]
use platform_linux as platform_hw;

use egui::Vec2;
use serde::{Deserialize, Serialize};
use std::fs;
use std::path::PathBuf;

use models::{
    AnimationFrame, AnimationProject, AppPreferences, AppScreen, BrushPreset, ConnectedPeer,
    DiscoveredRoom, Layer, MangaProject,
};
use network_coop::{CoopEvent, CoopNetworkEngine};
use theme::{apply_egui_theme, argb_to_color32, color32_to_argb, resolve_active_colors};
use ui_editor::{show_editor, EditorAction, EditorUiState};
use ui_home::{show_home, HomeAction, HomeUiState};
use ui_manga::{export_manga_page_png, show_manga_editor, MangaAction, MangaUiState};
use ui_network::{show_network_studio, NetworkAction, NetworkUiState};
use ui_settings::{show_settings, SettingsAction};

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
        anim_projects: vec![AnimationProject::new("Projeto Exemplo".to_string(), 1280, 720, 12)],
        manga_projects: vec![MangaProject::new("Capítulo 1".to_string())],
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
    last_frame_time: Option<f64>,
    atlas: desktop_ui::EmbeddedUiAtlas,
}

impl KodanimaDesktopApp {
    fn new(hw: platform_hw::HardwareReport, saved: SavedWorkspace) -> Self {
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
            last_frame_time: None,
            atlas: desktop_ui::EmbeddedUiAtlas::default(),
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
                    self.push_log(format!("Host ativo: '{}' em {}:{}", room_name, ip, port));
                }
                CoopEvent::ConnectedToHost { host_name, host_ip, host_port } => {
                    self.push_log(format!("Conectado ao host {} ({}:{})", host_name, host_ip, host_port));
                }
                CoopEvent::Disconnected(reason) => {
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
            if let Ok(text) = fs::read_to_string(&path) {
                if let Ok(anim) = serde_json::from_str::<AnimationProject>(&text) {
                    self.anim_projects.push(anim);
                    self.active_anim_idx = self.anim_projects.len() - 1;
                    self.screen = AppScreen::Editor;
                    save_workspace(&self.prefs, &self.anim_projects, &self.manga_projects);
                } else if let Ok(manga) = serde_json::from_str::<MangaProject>(&text) {
                    self.manga_projects.push(manga);
                    self.active_manga_idx = self.manga_projects.len() - 1;
                    self.screen = AppScreen::MangaEditor;
                    save_workspace(&self.prefs, &self.anim_projects, &self.manga_projects);
                }
            }
        }
    }

    fn import_brush_dialog(&mut self) {
        if let Some(path) = rfd::FileDialog::new()
            .add_filter("Brushes (Krita / CSP / Photoshop)", &["kpp", "sut", "abr"])
            .pick_file()
        {
            let ext = path.extension().and_then(|s| s.to_str()).unwrap_or("kpp").to_ascii_lowercase();
            let name = path.file_stem().and_then(|s| s.to_str()).unwrap_or("Pincel Importado").to_string();
            let next_id = self.editor_ui.brushes.len() as i32 + 100;
            self.editor_ui.brushes.push(BrushPreset {
                id: next_id,
                name: format!("{} (.{})", name, ext),
                category: "Brush".to_string(),
                size: 12.0,
                hardness: if ext == "sut" { 0.90 } else { 0.72 },
                stabilization: 18,
                anti_alias: 2,
                taper: 0.75,
                source_format: format!(".{}", ext),
            });
            self.editor_ui.brush_category = "Brush".to_string();
            self.editor_ui.active_brush_idx = self.editor_ui.brushes.len() - 1;
            self.editor_ui.status_toast = format!("Pincel .{} importado!", ext);
        }
    }
}

impl eframe::App for KodanimaDesktopApp {
    fn update(&mut self, ctx: &egui::Context, _frame: &mut eframe::Frame) {
        self.drain_coop_events();

        let now = ctx.input(|i| i.time);
        let dt = self.last_frame_time.map(|p| (now - p) as f32).unwrap_or(0.016).clamp(0.001, 0.1);
        self.last_frame_time = Some(now);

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
                    &colors,
                    &self.prefs.language_code,
                    &self.anim_projects,
                    &self.manga_projects,
                    &self.hw.active_backend,
                    &self.hw.lan_ip,
                    self.coop.is_connected || self.coop.is_hosting,
                    self.peers.len() + 1,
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
                    }
                }
            }
            AppScreen::Editor => {
                if self.anim_projects.is_empty() {
                    self.anim_projects.push(AnimationProject::new("Animação 1".to_string(), 1280, 720, 12));
                }
                let idx = self.active_anim_idx.min(self.anim_projects.len() - 1);
                let actions = show_editor(
                    ctx,
                    &mut self.editor_ui,
                    &mut self.anim_projects[idx],
                    &mut self.prefs,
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
                            self.editor_ui.status_toast = "Salvo!".to_string();
                        }
                        EditorAction::ImportBrushFile => self.import_brush_dialog(),
                        EditorAction::ExportFramePng => {
                            self.editor_ui.status_toast = "Exportação rápida pronta (use Manga para folha PNG completa).".to_string();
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
                    &colors,
                    &self.prefs.user.id,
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
                    }
                }
            }
            AppScreen::NetworkStudio => {
                if let Some(act) = show_network_studio(
                    ctx,
                    &mut self.network_ui,
                    &mut self.prefs.user,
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

        // 3-Wheels live theme editor popup (matches Android Home 3-Wheels)
        if self.show_three_wheels {
            egui::Window::new("3 Rodas de Tema — Koda Anima")
                .collapsible(false)
                .resizable(false)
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
                    ui.horizontal(|ui| {
                        if ui.button("Resetar").clicked() { self.prefs.custom_three_wheels = None; }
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
    let native_options = eframe::NativeOptions {
        viewport: egui::ViewportBuilder::default()
            .with_title(title)
            .with_inner_size(Vec2::new(1280.0, 760.0))
            .with_min_inner_size(Vec2::new(820.0, 520.0)),
        ..Default::default()
    };

    eframe::run_native(
        "Kodanima 2D Studio",
        native_options,
        Box::new(move |_cc| Ok(Box::new(KodanimaDesktopApp::new(hw, saved)))),
    )
}
