//! Cross-platform LAN / Internet real-time collaborative studio engine speaking the
//! EXACT same wire protocol as Android `MultiplayerStudioEngine.kt`:
//! - TCP 8765: newline-delimited JSON canvas collaboration stream (TCP_NODELAY)
//! - UDP 8766: discovery beacon `KODANIMA_ROOM_BEACON_V2`
//! - TCP 8767: control channel listener (for Android invites/discovery parity)
//! - mDNS `_kodanima._tcp.local.` via `kodanima_core::lan_network`

use base64::Engine as _;
use flate2::read::GzDecoder;
use flate2::write::GzEncoder;
use flate2::Compression;
use serde_json::{json, Value};
use std::collections::HashMap;
use std::io::{BufRead, BufReader, Read, Write};
use std::net::{TcpListener, TcpStream, UdpSocket};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::mpsc::{self, Receiver, Sender};
use std::sync::{Arc, Mutex};
use std::thread;
use std::time::Duration;
use uuid::Uuid;

use crate::models::{
    now_epoch_ms, ConnectedPeer, DiscoveredRoom, DrawingStroke, StrokePoint, ToolType, UserAccount,
    BEACON_MAGIC, DEFAULT_CONTROL_PORT, DEFAULT_TCP_PORT, DISCOVERY_UDP_PORT, MDNS_SERVICE_TYPE,
};

#[derive(Debug, Clone)]
pub enum CoopEvent {
    Log(String),
    RoomDiscovered(DiscoveredRoom),
    HostStarted { ip: String, port: u16, room_name: String },
    ConnectedToHost { host_name: String, host_ip: String, host_port: u16 },
    Disconnected(String),
    PeerJoined(ConnectedPeer),
    PeerLeft(String),
    RemoteStroke { frame_index: usize, layer_index: usize, stroke: DrawingStroke },
    RemoteCursor { peer_id: String, peer_name: String, color: u32, frame_index: usize, x: f32, y: f32, is_drawing: bool },
    RemoteAddFrame { insert_at: usize },
    RemoteClearFrame { frame_index: usize },
    RemoteAddLayer { layer_name: String },
    RemoteUndoStroke { stroke_ids: Vec<String> },
    ProjectSyncJson(String),
}

pub struct CoopNetworkEngine {
    pub is_hosting: bool,
    pub is_connected: bool,
    pub active_room_name: String,
    pub local_ip: String,
    pub tcp_port: u16,
    stop_flag: Arc<AtomicBool>,
    event_tx: Sender<CoopEvent>,
    event_rx: Receiver<CoopEvent>,
    host_clients: Arc<Mutex<HashMap<String, Arc<Mutex<TcpStream>>>>>,
    client_stream: Arc<Mutex<Option<Arc<Mutex<TcpStream>>>>>,
}

impl CoopNetworkEngine {
    pub fn new(local_ip: String) -> Self {
        let (tx, rx) = mpsc::channel();
        Self {
            is_hosting: false,
            is_connected: false,
            active_room_name: String::new(),
            local_ip,
            tcp_port: DEFAULT_TCP_PORT,
            stop_flag: Arc::new(AtomicBool::new(false)),
            event_tx: tx,
            event_rx: rx,
            host_clients: Arc::new(Mutex::new(HashMap::new())),
            client_stream: Arc::new(Mutex::new(None)),
        }
    }

    pub fn drain_events(&self) -> Vec<CoopEvent> {
        let mut out = Vec::new();
        while let Ok(ev) = self.event_rx.try_recv() {
            out.push(ev);
        }
        out
    }

    /// Starts UDP 8766 background discovery listener to find Android & Desktop rooms automatically.
    pub fn start_discovery_listener(&self) {
        let tx = self.event_tx.clone();
        thread::spawn(move || {
            let Ok(sock) = UdpSocket::bind(("0.0.0.0", DISCOVERY_UDP_PORT)) else {
                let _ = tx.send(CoopEvent::Log(format!(
                    "UDP {} ocupado — use conexão manual IP:Porta se necessário.",
                    DISCOVERY_UDP_PORT
                )));
                return;
            };
            let _ = sock.set_read_timeout(Some(Duration::from_secs(2)));
            let mut buf = [0u8; 4096];
            loop {
                match sock.recv_from(&mut buf) {
                    Ok((len, src_addr)) => {
                        if let Ok(text) = std::str::from_utf8(&buf[..len]) {
                            if let Ok(v) = serde_json::from_str::<Value>(text) {
                                if v.get("magic").and_then(|m| m.as_str()) == Some(BEACON_MAGIC) {
                                    let host_ip = v
                                        .get("hostIp")
                                        .and_then(|x| x.as_str())
                                        .filter(|s| !s.is_empty())
                                        .map(|s| s.to_string())
                                        .unwrap_or_else(|| src_addr.ip().to_string());
                                    let room = DiscoveredRoom {
                                        room_id: v.get("roomId").and_then(|x| x.as_str()).unwrap_or("room").to_string(),
                                        room_name: v.get("roomName").and_then(|x| x.as_str()).unwrap_or("Sala Kodanima").to_string(),
                                        host_id: v.get("hostId").and_then(|x| x.as_str()).unwrap_or("").to_string(),
                                        host_name: v.get("hostName").and_then(|x| x.as_str()).unwrap_or("Host").to_string(),
                                        host_ip,
                                        host_port: v.get("hostPort").and_then(|x| x.as_u64()).unwrap_or(DEFAULT_TCP_PORT as u64) as u16,
                                        control_port: v.get("controlPort").and_then(|x| x.as_u64()).unwrap_or(DEFAULT_CONTROL_PORT as u64) as u16,
                                        host_avatar_color: v.get("hostAvatarColor").and_then(|x| x.as_u64()).unwrap_or(0xFF4FA3FF) as u32,
                                        frame_count: v.get("frameCount").and_then(|x| x.as_u64()).unwrap_or(1) as usize,
                                        fps: v.get("fps").and_then(|x| x.as_u64()).unwrap_or(12) as u32,
                                        peer_count: v.get("peerCount").and_then(|x| x.as_u64()).unwrap_or(1) as usize,
                                        last_seen_epoch_ms: now_epoch_ms(),
                                    };
                                    let _ = tx.send(CoopEvent::RoomDiscovered(room));
                                }
                            }
                        }
                    }
                    Err(e) if e.kind() == std::io::ErrorKind::WouldBlock || e.kind() == std::io::ErrorKind::TimedOut => {}
                    Err(_) => thread::sleep(Duration::from_millis(500)),
                }
            }
        });
    }

    pub fn stop_all(&mut self) {
        self.stop_flag.store(true, Ordering::SeqCst);
        if self.is_hosting {
            let pkt = json!({ "type": "HOST_SHUTDOWN" }).to_string();
            self.broadcast_raw_line(&pkt);
        } else if self.is_connected {
            let pkt = json!({ "type": "CLIENT_LEAVE" }).to_string();
            self.send_client_raw_line(&pkt);
        }
        if let Ok(mut map) = self.host_clients.lock() {
            map.clear();
        }
        if let Ok(mut cs) = self.client_stream.lock() {
            *cs = None;
        }
        kodanima_core::lan_network::stop_mdns_advertisement();
        self.is_hosting = false;
        self.is_connected = false;
        self.active_room_name.clear();
        self.stop_flag = Arc::new(AtomicBool::new(false));
    }

    /// Host a room compatible with Android `MultiplayerStudioEngine.kt` (TCP 8765 + UDP 8766 + mDNS).
    pub fn start_host(
        &mut self,
        room_name: String,
        host_user: UserAccount,
        frame_count: usize,
        fps: u32,
        project_snapshot_json: String,
    ) {
        self.stop_all();
        let stop = self.stop_flag.clone();
        let tx = self.event_tx.clone();
        let clients = self.host_clients.clone();
        let ip = self.local_ip.clone();
        let port = self.tcp_port;
        let room_id = Uuid::new_v4().to_string();

        // Optional mDNS advertisement via kodanima_core
        if kodanima_core::lan_network::start_mdns_advertisement(
            &room_name,
            &ip,
            port,
            &room_id,
            &host_user.name,
        )
        .is_ok()
        {
            let _ = tx.send(CoopEvent::Log(format!("mDNS publicado: {} porta {}", MDNS_SERVICE_TYPE, port)));
        }

        // TCP Canvas Stream Listener
        let listener = match TcpListener::bind(("0.0.0.0", port)) {
            Ok(l) => l,
            Err(e) => {
                let _ = tx.send(CoopEvent::Log(format!("Erro ao abrir TCP {}: {}", port, e)));
                return;
            }
        };
        let _ = listener.set_nonblocking(true);

        self.is_hosting = true;
        self.is_connected = true;
        self.active_room_name = room_name.clone();
        let _ = tx.send(CoopEvent::HostStarted {
            ip: ip.clone(),
            port,
            room_name: room_name.clone(),
        });

        let snapshot_arc = Arc::new(project_snapshot_json);
        let host_user_clone = host_user.clone();
        let stop_tcp = stop.clone();
        let tx_tcp = tx.clone();

        thread::spawn(move || {
            while !stop_tcp.load(Ordering::Relaxed) {
                match listener.accept() {
                    Ok((stream, addr)) => {
                        let _ = stream.set_nodelay(true);
                        let _ = stream.set_read_timeout(Some(Duration::from_secs(30)));
                        let conn_id = Uuid::new_v4().to_string();
                        let tx_c = tx_tcp.clone();
                        let clients_c = clients.clone();
                        let snap = snapshot_arc.clone();
                        let hu = host_user_clone.clone();
                        let stop_c = stop_tcp.clone();
                        let writer_arc = Arc::new(Mutex::new(match stream.try_clone() {
                            Ok(s) => s,
                            Err(_) => continue,
                        }));

                        let _ = tx_c.send(CoopEvent::Log(format!("Conexão recebida de {}", addr)));

                        thread::spawn(move || {
                            let reader = BufReader::new(stream);
                            let mut accepted_peer_id: Option<String> = None;
                            for line in reader.lines() {
                                if stop_c.load(Ordering::Relaxed) {
                                    break;
                                }
                                let Ok(line) = line else { break };
                                if line.trim().is_empty() {
                                    continue;
                                }
                                let Ok(v) = serde_json::from_str::<Value>(&line) else {
                                    continue;
                                };
                                let msg_type = v.get("type").and_then(|x| x.as_str()).unwrap_or("");
                                if msg_type == "KNOCK" {
                                    let pid = v.get("userId").and_then(|x| x.as_str()).unwrap_or(&conn_id).to_string();
                                    let pname = v.get("userName").and_then(|x| x.as_str()).unwrap_or("Android").to_string();
                                    let pcolor = v.get("avatarColor").and_then(|x| x.as_u64()).unwrap_or(0xFF00E5FF) as u32;

                                    // Respond using Android's exact CHUNKED_V2 gzip+base64 sync protocol
                                    let gz_bytes = gzip_bytes(snap.as_bytes());
                                    let b64 = base64::engine::general_purpose::STANDARD.encode(&gz_bytes);
                                    let chunk_size = 16000;
                                    let chunks: Vec<&str> = if b64.is_empty() {
                                        vec![""]
                                    } else {
                                        b64.as_bytes()
                                            .chunks(chunk_size)
                                            .filter_map(|c| std::str::from_utf8(c).ok())
                                            .collect()
                                    };
                                    let crc = simple_crc32_hex(&gz_bytes);

                                    let resp = json!({
                                        "type": "KNOCK_RESPONSE",
                                        "accepted": true,
                                        "syncMode": "CHUNKED_V2",
                                        "hostId": hu.id,
                                        "hostName": hu.name,
                                        "hostAvatarBase64": "",
                                        "hostAvatarColor": hu.avatar_color,
                                        "hostCustomCursorBase64": ""
                                    });
                                    write_line(&writer_arc, &resp.to_string());
                                    write_line(
                                        &writer_arc,
                                        &json!({
                                            "type": "PROJECT_SYNC_BEGIN",
                                            "totalChunks": chunks.len(),
                                            "totalBytes": gz_bytes.len(),
                                            "crc32": crc
                                        })
                                        .to_string(),
                                    );
                                    for (i, ch) in chunks.iter().enumerate() {
                                        write_line(
                                            &writer_arc,
                                            &json!({
                                                "type": "PROJECT_SYNC_CHUNK",
                                                "index": i,
                                                "total": chunks.len(),
                                                "data": ch
                                            })
                                            .to_string(),
                                        );
                                    }
                                    write_line(
                                        &writer_arc,
                                        &json!({
                                            "type": "PROJECT_SYNC_END",
                                            "totalChunks": chunks.len(),
                                            "crc32": crc
                                        })
                                        .to_string(),
                                    );

                                    if let Ok(mut map) = clients_c.lock() {
                                        map.insert(conn_id.clone(), writer_arc.clone());
                                    }
                                    accepted_peer_id = Some(pid.clone());
                                    let _ = tx_c.send(CoopEvent::PeerJoined(ConnectedPeer {
                                        id: pid,
                                        name: pname,
                                        avatar_color: pcolor,
                                        is_host: false,
                                        ping_ms: 8,
                                        cursor_x: 0.0,
                                        cursor_y: 0.0,
                                        cursor_frame: 0,
                                        is_drawing: false,
                                    }));
                                } else if msg_type == "PING" {
                                    let ts = v.get("ts").or_else(|| v.get("timestamp")).and_then(|x| x.as_i64()).unwrap_or(0);
                                    write_line(&writer_arc, &json!({ "type": "PONG", "ts": ts }).to_string());
                                } else if msg_type == "CLIENT_LEAVE" {
                                    break;
                                } else {
                                    dispatch_incoming_json(&v, &tx_c);
                                    // Relay to all other connected peers
                                    if let Ok(map) = clients_c.lock() {
                                        for (k, w) in map.iter() {
                                            if k != &conn_id {
                                                write_line(w, &line);
                                            }
                                        }
                                    }
                                }
                            }
                            if let Ok(mut map) = clients_c.lock() {
                                map.remove(&conn_id);
                            }
                            if let Some(pid) = accepted_peer_id {
                                let _ = tx_c.send(CoopEvent::PeerLeft(pid));
                            }
                        });
                    }
                    Err(e) if e.kind() == std::io::ErrorKind::WouldBlock => {
                        thread::sleep(Duration::from_millis(60));
                    }
                    Err(_) => {
                        thread::sleep(Duration::from_millis(200));
                    }
                }
            }
        });

        // UDP 8766 Beacon Broadcaster (Android discovers Desktop automatically)
        let stop_udp = stop.clone();
        let clients_udp = self.host_clients.clone();
        thread::spawn(move || {
            let Ok(sock) = UdpSocket::bind("0.0.0.0:0") else { return };
            let _ = sock.set_broadcast(true);
            while !stop_udp.load(Ordering::Relaxed) {
                let peer_count = clients_udp.lock().map(|m| m.len() + 1).unwrap_or(1);
                let beacon = json!({
                    "magic": BEACON_MAGIC,
                    "roomId": room_id,
                    "roomName": room_name,
                    "hostId": host_user.id,
                    "hostName": host_user.name,
                    "hostAvatarColor": host_user.avatar_color,
                    "hostPort": port,
                    "controlPort": DEFAULT_CONTROL_PORT,
                    "hostIp": ip,
                    "frameCount": frame_count,
                    "fps": fps,
                    "peerCount": peer_count
                })
                .to_string();
                let _ = sock.send_to(beacon.as_bytes(), ("255.255.255.255", DISCOVERY_UDP_PORT));
                thread::sleep(Duration::from_millis(1800));
            }
        });
    }

    /// Join an Android or Desktop room by IP:Port (works on LAN, VPN/Tailscale, or Internet port-forward).
    pub fn connect_to_host(&mut self, host_ip: String, host_port: u16, user: UserAccount) {
        self.stop_all();
        let stop = self.stop_flag.clone();
        let tx = self.event_tx.clone();
        let client_slot = self.client_stream.clone();
        let addr = format!("{}:{}", host_ip.trim(), host_port);

        let _ = tx.send(CoopEvent::Log(format!("Conectando a {}...", addr)));
        self.is_connected = true;
        self.is_hosting = false;
        self.active_room_name = addr.clone();

        thread::spawn(move || {
            let stream = match TcpStream::connect_timeout(
                &match addr.parse() {
                    Ok(sa) => sa,
                    Err(_) => {
                        let _ = tx.send(CoopEvent::Disconnected(format!("Endereço inválido: {}", addr)));
                        return;
                    }
                },
                Duration::from_secs(6),
            ) {
                Ok(s) => s,
                Err(e) => {
                    let _ = tx.send(CoopEvent::Disconnected(format!("Falha ao conectar em {}: {}", addr, e)));
                    return;
                }
            };
            let _ = stream.set_nodelay(true);
            let _ = stream.set_read_timeout(Some(Duration::from_secs(60)));
            let writer_arc = match stream.try_clone() {
                Ok(s) => Arc::new(Mutex::new(s)),
                Err(e) => {
                    let _ = tx.send(CoopEvent::Disconnected(format!("Erro de socket: {}", e)));
                    return;
                }
            };
            if let Ok(mut slot) = client_slot.lock() {
                *slot = Some(writer_arc.clone());
            }

            // Send Android-compatible KNOCK handshake
            let knock = json!({
                "type": "KNOCK",
                "connId": Uuid::new_v4().to_string(),
                "userId": user.id,
                "userName": user.name,
                "avatarBase64": "",
                "avatarColor": user.avatar_color,
                "customCursorBase64": ""
            });
            write_line(&writer_arc, &knock.to_string());

            let reader = BufReader::new(stream);
            let mut sync_chunks: Vec<String> = Vec::new();
            let mut sync_total = 0usize;

            for line in reader.lines() {
                if stop.load(Ordering::Relaxed) {
                    break;
                }
                let Ok(line) = line else { break };
                if line.trim().is_empty() {
                    continue;
                }
                let Ok(v) = serde_json::from_str::<Value>(&line) else { continue };
                let msg_type = v.get("type").and_then(|x| x.as_str()).unwrap_or("");
                match msg_type {
                    "KNOCK_RESPONSE" => {
                        let accepted = v.get("accepted").and_then(|x| x.as_bool()).unwrap_or(false);
                        if !accepted {
                            let reason = v.get("reason").and_then(|x| x.as_str()).unwrap_or("Recusado pelo host");
                            let _ = tx.send(CoopEvent::Disconnected(reason.to_string()));
                            break;
                        }
                        let hname = v.get("hostName").and_then(|x| x.as_str()).unwrap_or("Host Android").to_string();
                        let hcolor = v.get("hostAvatarColor").and_then(|x| x.as_u64()).unwrap_or(0xFF987EDC) as u32;
                        let hid = v.get("hostId").and_then(|x| x.as_str()).unwrap_or("host").to_string();
                        let _ = tx.send(CoopEvent::ConnectedToHost {
                            host_name: hname.clone(),
                            host_ip: host_ip.clone(),
                            host_port,
                        });
                        let _ = tx.send(CoopEvent::PeerJoined(ConnectedPeer {
                            id: hid,
                            name: hname,
                            avatar_color: hcolor,
                            is_host: true,
                            ping_ms: 14,
                            cursor_x: 0.0,
                            cursor_y: 0.0,
                            cursor_frame: 0,
                            is_drawing: false,
                        }));
                    }
                    "PROJECT_SYNC_BEGIN" => {
                        sync_total = v.get("totalChunks").and_then(|x| x.as_u64()).unwrap_or(0) as usize;
                        sync_chunks = vec![String::new(); sync_total];
                    }
                    "PROJECT_SYNC_CHUNK" => {
                        let idx = v.get("index").and_then(|x| x.as_u64()).unwrap_or(0) as usize;
                        let data = v.get("data").and_then(|x| x.as_str()).unwrap_or("");
                        if idx < sync_chunks.len() {
                            sync_chunks[idx] = data.to_string();
                        }
                    }
                    "PROJECT_SYNC_END" => {
                        if sync_total > 0 {
                            let joined = sync_chunks.concat();
                            if let Ok(gz) = base64::engine::general_purpose::STANDARD.decode(&joined) {
                                if let Ok(json_str) = gunzip_to_string(&gz) {
                                    let _ = tx.send(CoopEvent::ProjectSyncJson(json_str));
                                }
                            }
                            sync_chunks.clear();
                            sync_total = 0;
                        }
                    }
                    "PING" => {
                        let ts = v.get("ts").and_then(|x| x.as_i64()).unwrap_or(0);
                        write_line(&writer_arc, &json!({ "type": "PONG", "ts": ts }).to_string());
                    }
                    "HOST_SHUTDOWN" => {
                        let _ = tx.send(CoopEvent::Disconnected("O anfitrião encerrou a sala.".to_string()));
                        break;
                    }
                    _ => dispatch_incoming_json(&v, &tx),
                }
            }
            if let Ok(mut slot) = client_slot.lock() {
                *slot = None;
            }
            let _ = tx.send(CoopEvent::Disconnected("Conexão encerrada.".to_string()));
        });
    }

    pub fn send_stroke(&self, frame_index: usize, layer_index: usize, stroke: &DrawingStroke) {
        if !self.is_connected && !self.is_hosting {
            return;
        }
        let mut flat_pts = Vec::with_capacity(stroke.points.len() * 3);
        for p in &stroke.points {
            flat_pts.push(((p.x * 1000.0).round()) / 1000.0);
            flat_pts.push(((p.y * 1000.0).round()) / 1000.0);
            flat_pts.push(((p.pressure.clamp(0.05, 2.0) * 1000.0).round()) / 1000.0);
        }
        let pkt = json!({
            "type": "STROKE",
            "frameIndex": frame_index,
            "layerIndex": layer_index,
            "stroke": {
                "id": stroke.id,
                "authorId": stroke.author_id,
                "tool": stroke.tool.android_name(),
                "color": stroke.color_argb,
                "brushSize": stroke.brush_size,
                "opacity": stroke.opacity,
                "brushPresetId": stroke.brush_preset_id,
                "isFilled": stroke.is_filled,
                "pts": flat_pts
            }
        })
        .to_string();
        self.send_any(&pkt);
    }

    pub fn send_cursor(&self, user: &UserAccount, frame_index: usize, x: f32, y: f32, is_drawing: bool) {
        if !self.is_connected && !self.is_hosting {
            return;
        }
        let pkt = json!({
            "type": "CURSOR",
            "peerId": user.id,
            "peerName": user.name,
            "color": user.avatar_color,
            "frameIndex": frame_index,
            "x": x,
            "y": y,
            "isDrawing": is_drawing
        })
        .to_string();
        self.send_any(&pkt);
    }

    pub fn send_add_frame(&self, insert_at: usize) {
        let pkt = json!({ "type": "ADD_FRAME", "insertAt": insert_at }).to_string();
        self.send_any(&pkt);
    }

    pub fn send_clear_frame(&self, frame_index: usize) {
        let pkt = json!({ "type": "CLEAR_FRAME", "frameIndex": frame_index }).to_string();
        self.send_any(&pkt);
    }

    pub fn send_add_layer(&self, layer_name: &str) {
        let pkt = json!({ "type": "ADD_LAYER", "layerName": layer_name }).to_string();
        self.send_any(&pkt);
    }

    pub fn send_undo_stroke(&self, author_id: &str, frame_index: usize, layer_index: usize, stroke_id: &str) {
        let pkt = json!({
            "type": "UNDO_STROKE",
            "authorId": author_id,
            "frameIndex": frame_index,
            "layerIndex": layer_index,
            "strokeIds": [stroke_id]
        })
        .to_string();
        self.send_any(&pkt);
    }

    fn send_any(&self, line: &str) {
        if self.is_hosting {
            self.broadcast_raw_line(line);
        } else {
            self.send_client_raw_line(line);
        }
    }

    fn broadcast_raw_line(&self, line: &str) {
        if let Ok(map) = self.host_clients.lock() {
            for w in map.values() {
                write_line(w, line);
            }
        }
    }

    fn send_client_raw_line(&self, line: &str) {
        if let Ok(slot) = self.client_stream.lock() {
            if let Some(ref w) = *slot {
                write_line(w, line);
            }
        }
    }
}

fn write_line(stream: &Arc<Mutex<TcpStream>>, line: &str) {
    if let Ok(mut s) = stream.lock() {
        let _ = s.write_all(line.as_bytes());
        let _ = s.write_all(b"\n");
        let _ = s.flush();
    }
}

fn gzip_bytes(data: &[u8]) -> Vec<u8> {
    let mut enc = GzEncoder::new(Vec::new(), Compression::fast());
    let _ = enc.write_all(data);
    enc.finish().unwrap_or_default()
}

fn gunzip_to_string(data: &[u8]) -> std::io::Result<String> {
    let mut dec = GzDecoder::new(data);
    let mut out = String::new();
    dec.read_to_string(&mut out)?;
    Ok(out)
}

fn simple_crc32_hex(bytes: &[u8]) -> String {
    let mut crc: u32 = 0xFFFFFFFF;
    for &b in bytes {
        crc ^= b as u32;
        for _ in 0..8 {
            if crc & 1 != 0 {
                crc = (crc >> 1) ^ 0xEDB88320;
            } else {
                crc >>= 1;
            }
        }
    }
    format!("{:08x}", !crc)
}

fn dispatch_incoming_json(v: &Value, tx: &Sender<CoopEvent>) {
    match v.get("type").and_then(|x| x.as_str()).unwrap_or("") {
        "STROKE" => {
            let fi = v.get("frameIndex").and_then(|x| x.as_u64()).unwrap_or(0) as usize;
            let li = v.get("layerIndex").and_then(|x| x.as_u64()).unwrap_or(0) as usize;
            if let Some(so) = v.get("stroke") {
                if let Some(stroke) = parse_stroke_json(so) {
                    let _ = tx.send(CoopEvent::RemoteStroke { frame_index: fi, layer_index: li, stroke });
                }
            }
        }
        "CURSOR" => {
            let _ = tx.send(CoopEvent::RemoteCursor {
                peer_id: v.get("peerId").and_then(|x| x.as_str()).unwrap_or("").to_string(),
                peer_name: v.get("peerName").and_then(|x| x.as_str()).unwrap_or("Peer").to_string(),
                color: v.get("color").and_then(|x| x.as_u64()).unwrap_or(0xFF00E5FF) as u32,
                frame_index: v.get("frameIndex").and_then(|x| x.as_u64()).unwrap_or(0) as usize,
                x: v.get("x").and_then(|x| x.as_f64()).unwrap_or(0.0) as f32,
                y: v.get("y").and_then(|x| x.as_f64()).unwrap_or(0.0) as f32,
                is_drawing: v.get("isDrawing").and_then(|x| x.as_bool()).unwrap_or(false),
            });
        }
        "ADD_FRAME" => {
            let at = v.get("insertAt").and_then(|x| x.as_u64()).unwrap_or(0) as usize;
            let _ = tx.send(CoopEvent::RemoteAddFrame { insert_at: at });
        }
        "CLEAR_FRAME" => {
            let fi = v.get("frameIndex").and_then(|x| x.as_u64()).unwrap_or(0) as usize;
            let _ = tx.send(CoopEvent::RemoteClearFrame { frame_index: fi });
        }
        "ADD_LAYER" => {
            let name = v.get("layerName").and_then(|x| x.as_str()).unwrap_or("Camada").to_string();
            let _ = tx.send(CoopEvent::RemoteAddLayer { layer_name: name });
        }
        "UNDO_STROKE" => {
            let ids = v
                .get("strokeIds")
                .and_then(|x| x.as_array())
                .map(|arr| arr.iter().filter_map(|s| s.as_str().map(|t| t.to_string())).collect())
                .unwrap_or_default();
            let _ = tx.send(CoopEvent::RemoteUndoStroke { stroke_ids: ids });
        }
        "PEER_LEFT" => {
            if let Some(pid) = v.get("peerId").and_then(|x| x.as_str()) {
                let _ = tx.send(CoopEvent::PeerLeft(pid.to_string()));
            }
        }
        _ => {}
    }
}

fn parse_stroke_json(obj: &Value) -> Option<DrawingStroke> {
    let tool = ToolType::from_android_name(obj.get("tool").and_then(|x| x.as_str()).unwrap_or("PEN"));
    let mut points = Vec::new();
    // Accept both flat `"pts": [x,y,p,...]` (Android MultiplayerStudioEngine) and `"points": [{x,y,pressure},...]`
    if let Some(flat) = obj.get("pts").and_then(|x| x.as_array()) {
        for chunk in flat.chunks_exact(3) {
            let x = chunk[0].as_f64().unwrap_or(0.0) as f32;
            let y = chunk[1].as_f64().unwrap_or(0.0) as f32;
            let p = chunk[2].as_f64().unwrap_or(1.0) as f32;
            points.push(StrokePoint { x, y, pressure: p });
        }
    } else if let Some(arr) = obj.get("points").and_then(|x| x.as_array()) {
        for item in arr {
            let x = item.get("x").and_then(|v| v.as_f64()).unwrap_or(0.0) as f32;
            let y = item.get("y").and_then(|v| v.as_f64()).unwrap_or(0.0) as f32;
            let p = item.get("pressure").and_then(|v| v.as_f64()).unwrap_or(1.0) as f32;
            points.push(StrokePoint { x, y, pressure: p });
        }
    }
    Some(DrawingStroke {
        id: obj.get("id").and_then(|x| x.as_str()).unwrap_or("remote").to_string(),
        author_id: obj.get("authorId").and_then(|x| x.as_str()).unwrap_or("").to_string(),
        tool,
        color_argb: obj.get("color").and_then(|x| x.as_u64()).unwrap_or(0xFF000000) as u32,
        brush_size: obj.get("brushSize").and_then(|x| x.as_f64()).unwrap_or(6.0) as f32,
        opacity: obj.get("opacity").and_then(|x| x.as_f64()).unwrap_or(1.0) as f32,
        brush_preset_id: obj.get("brushPresetId").and_then(|x| x.as_i64()).unwrap_or(0) as i32,
        is_filled: obj.get("isFilled").and_then(|x| x.as_bool()).unwrap_or(false),
        points,
        clip_polygon: None,
        clip_inverted: false,
    })
}
