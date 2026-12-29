//! Rust transcription of Android Network Studio & Cooperative Lobby:
//! - Host Room (TCP 8765 + UDP 8766 beacon + mDNS `_kodanima._tcp.local.`)
//! - Live auto-discovered Android & Desktop rooms on LAN
//! - Manual IP:Port connect (works over Internet / Tailscale / ZeroTier / port forwarding)
//! - Connected peers list & live event log

use desktop_ui::{EmbeddedIcon, EmbeddedUiAtlas};
use egui::{Align, Button, Frame, Layout, Margin, RichText, Rounding, Sense, Stroke, Vec2};

use crate::models::{ConnectedPeer, DiscoveredRoom, UserAccount, DEFAULT_TCP_PORT};
use crate::theme::{argb_to_color32, WorkspaceColors};
use crate::ui_widgets::icon_button;

pub struct NetworkUiState {
    pub room_name: String,
    pub manual_ip: String,
    pub manual_port: String,
}

impl Default for NetworkUiState {
    fn default() -> Self {
        Self {
            room_name: "Sala Kodanima Desktop".to_string(),
            manual_ip: "192.168.0.10".to_string(),
            manual_port: DEFAULT_TCP_PORT.to_string(),
        }
    }
}

pub enum NetworkAction {
    BackHome,
    OpenEditor,
    HostRoom(String),
    JoinRoom { ip: String, port: u16 },
    Disconnect,
}

pub fn show_network_studio(
    ctx: &egui::Context,
    st: &mut NetworkUiState,
    user: &mut UserAccount,
    atlas: &EmbeddedUiAtlas,
    colors: &WorkspaceColors,
    local_ip: &str,
    is_hosting: bool,
    is_connected: bool,
    active_room_name: &str,
    discovered: &[DiscoveredRoom],
    peers: &[ConnectedPeer],
    logs: &[String],
) -> Option<NetworkAction> {
    let mut action = None;

    egui::TopBottomPanel::top("net_topbar")
        .exact_height(46.0)
        .frame(Frame::none().fill(colors.header).inner_margin(Margin::symmetric(12.0, 6.0)).stroke(Stroke::new(1.0, colors.border)))
        .show(ctx, |ui| {
            ui.horizontal_centered(|ui| {
                if icon_button(ui, atlas, EmbeddedIcon::NavHome, Vec2::splat(30.0), false, "Voltar para Home", colors).clicked() {
                    action = Some(NetworkAction::BackHome);
                }
                ui.separator();
                let (ic_r, _) = ui.allocate_exact_size(Vec2::splat(20.0), Sense::hover());
                atlas.draw_tinted_icon(ui, ic_r, EmbeddedIcon::NetLan, colors.accent);
                ui.label(RichText::new("Rede LAN / Internet — Cooperação com Android").strong().color(colors.text));
                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    if is_connected || is_hosting {
                        if ui.add(Button::new(RichText::new("Desconectar").color(egui::Color32::WHITE)).fill(colors.danger)).clicked() {
                            action = Some(NetworkAction::Disconnect);
                        }
                        if ui.add(Button::new(RichText::new("Desenhar Juntos").color(colors.accent_fg)).fill(colors.accent)).clicked() {
                            action = Some(NetworkAction::OpenEditor);
                        }
                    }
                });
            });
        });

    egui::CentralPanel::default()
        .frame(Frame::none().fill(colors.bg).inner_margin(Margin::same(18.0)))
        .show(ctx, |ui| {
            ui.columns(2, |cols| {
                // Left: Profile + Host + Manual Internet/LAN Connect
                cols[0].group(|ui| {
                    ui.label(RichText::new("Seu Perfil de Artista").strong().color(colors.text));
                    ui.horizontal(|ui| {
                        ui.label("Nome:");
                        ui.text_edit_singleline(&mut user.name);
                    });
                    ui.label(RichText::new(format!("ID: {} • IP local: {}", user.id, local_ip)).size(11.0).color(colors.text_dim));
                });

                cols[0].add_space(10.0);
                cols[0].group(|ui| {
                    ui.label(RichText::new("Criar Sala (Host TCP 8765 + UDP 8766 + mDNS)").strong().color(colors.text));
                    ui.label(RichText::new("Android encontra automaticamente na mesma rede Wi-Fi.").size(11.5).color(colors.text_dim));
                    ui.horizontal(|ui| {
                        ui.label("Sala:");
                        ui.text_edit_singleline(&mut st.room_name);
                    });
                    if ui.add(Button::new(RichText::new(if is_hosting { "Sala Ativa (Reiniciar)" } else { "Hospedar Sala" }).color(colors.accent_fg)).fill(colors.accent).min_size(Vec2::new(160.0, 34.0))).clicked() {
                        action = Some(NetworkAction::HostRoom(st.room_name.clone()));
                    }
                    if is_hosting {
                        ui.label(RichText::new(format!("ATIVO — Compartilhe este IP com Android/PC: {}:{}", local_ip, DEFAULT_TCP_PORT)).color(colors.accent));
                    }
                });

                cols[0].add_space(10.0);
                cols[0].group(|ui| {
                    ui.label(RichText::new("Conectar por IP (LAN / Internet / Tailscale)").strong().color(colors.text));
                    ui.horizontal(|ui| {
                        ui.label("IP:");
                        ui.add(egui::TextEdit::singleline(&mut st.manual_ip).desired_width(150.0));
                        ui.label("Porta:");
                        ui.add(egui::TextEdit::singleline(&mut st.manual_port).desired_width(64.0));
                    });
                    if ui.button("Conectar ao Host").clicked() {
                        let port = st.manual_port.trim().parse::<u16>().unwrap_or(DEFAULT_TCP_PORT);
                        action = Some(NetworkAction::JoinRoom {
                            ip: st.manual_ip.trim().to_string(),
                            port,
                        });
                    }
                    if is_connected && !is_hosting {
                        ui.label(RichText::new(format!("Conectado em {}", active_room_name)).color(colors.accent));
                    }
                });

                // Right: Auto-discovered Rooms + Peers + Event Log
                cols[1].group(|ui| {
                    ui.label(RichText::new(format!("Salas Descobertas ({})", discovered.len())).strong().color(colors.text));
                    if discovered.is_empty() {
                        ui.label(RichText::new("Escutando beacons KODANIMA_ROOM_BEACON_V2 (UDP 8766)...").size(11.5).color(colors.text_dim));
                    } else {
                        for r in discovered {
                            Frame::none()
                                .fill(colors.panel_alt)
                                .rounding(Rounding::same(8.0))
                                .inner_margin(Margin::same(8.0))
                                .show(ui, |ui| {
                                    ui.horizontal(|ui| {
                                        ui.vertical(|ui| {
                                            ui.label(RichText::new(&r.room_name).strong().color(colors.text));
                                            ui.label(RichText::new(format!("{} • {}:{} • {} quadros • {} FPS", r.host_name, r.host_ip, r.host_port, r.frame_count, r.fps)).size(11.0).color(colors.text_dim));
                                        });
                                        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                                            if ui.button("Entrar").clicked() {
                                                action = Some(NetworkAction::JoinRoom {
                                                    ip: r.host_ip.clone(),
                                                    port: r.host_port,
                                                });
                                            }
                                        });
                                    });
                                });
                            ui.add_space(4.0);
                        }
                    }
                });

                cols[1].add_space(10.0);
                cols[1].group(|ui| {
                    ui.label(RichText::new(format!("Conectados na Sessão ({})", peers.len())).strong().color(colors.text));
                    if peers.is_empty() {
                        ui.label(RichText::new("Nenhum outro artista conectado ainda.").size(11.5).color(colors.text_dim));
                    } else {
                        for p in peers {
                            ui.horizontal(|ui| {
                                let (dot, _) = ui.allocate_exact_size(Vec2::splat(10.0), egui::Sense::hover());
                                ui.painter().circle_filled(dot.center(), 5.0, argb_to_color32(p.avatar_color));
                                ui.label(format!("{}{} • {}ms{}", p.name, if p.is_host { " (Host)" } else { "" }, p.ping_ms, if p.is_drawing { " • desenhando" } else { "" }));
                            });
                        }
                    }
                });

                cols[1].add_space(10.0);
                cols[1].group(|ui| {
                    ui.label(RichText::new("Log de Rede").strong().color(colors.text));
                    egui::ScrollArea::vertical().max_height(180.0).show(ui, |ui| {
                        for line in logs.iter().rev().take(40) {
                            ui.label(RichText::new(line).size(11.0).color(colors.text_dim));
                        }
                    });
                });
            });
        });

    action
}
