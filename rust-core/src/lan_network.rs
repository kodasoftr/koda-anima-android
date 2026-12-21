use mdns_sd::{ServiceDaemon, ServiceInfo};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::net::{IpAddr, SocketAddr};
use std::sync::{Arc, Mutex, OnceLock};

pub const BINARY_DELTA_MAGIC: [u8; 4] = *b"KDB1";
pub const MDNS_SERVICE_TYPE: &str = "_kodanima._tcp.local.";

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct CompactPoint {
    pub x: f32,
    pub y: f32,
    pub pressure: f32,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub enum LanWirePacket {
    Stroke {
        frame_index: i32,
        layer_index: i32,
        is_local_layer: bool,
        stroke_id: String,
        author_id: String,
        tool_name: String,
        argb_color: u64,
        brush_size: f32,
        opacity: f32,
        brush_preset_id: i32,
        custom_brush_params: Option<String>,
        is_filled: bool,
        points: Vec<CompactPoint>,
    },
    StrokePreview {
        peer_id: String,
        frame_index: i32,
        layer_index: i32,
        is_local_layer: bool,
        seq: u64,
        stroke_id: String,
        tool_name: String,
        argb_color: u64,
        brush_size: f32,
        opacity: f32,
        points: Vec<CompactPoint>,
    },
    Cursor {
        peer_id: String,
        peer_name: String,
        color: u64,
        frame_index: i32,
        x: f32,
        y: f32,
        is_drawing: bool,
    },
    UndoStroke {
        author_id: String,
        frame_index: i32,
        layer_index: i32,
        is_local_layer: bool,
        stroke_ids: Vec<String>,
    },
    LayerOp {
        op: String,
        frame_index: i32,
        from_index: i32,
        to_index: i32,
        layer_name: String,
    },
    Ping {
        timestamp_ms: i64,
    },
    Pong {
        timestamp_ms: i64,
    },
}

#[derive(Debug, Clone)]
pub enum LanEngineError {
    SerializationFailed(String),
    InvalidBinaryMagic,
    MdnsInitFailed(String),
    QuicTransportError(String),
}

impl std::fmt::Display for LanEngineError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            LanEngineError::SerializationFailed(m) => write!(f, "Binary serialization failed: {}", m),
            LanEngineError::InvalidBinaryMagic => write!(f, "Invalid KDB1 binary delta header"),
            LanEngineError::MdnsInitFailed(m) => write!(f, "mDNS init error: {}", m),
            LanEngineError::QuicTransportError(m) => write!(f, "QUIC transport error: {}", m),
        }
    }
}

impl std::error::Error for LanEngineError {}

/// Encodes any vector delta packet into compact `KDB1` binary wire framing via `bincode`.
/// Guarantees zero heavy bitmap payloads are serialized into real-time collaboration traffic.
pub fn encode_binary_delta(packet: &LanWirePacket) -> Result<Vec<u8>, LanEngineError> {
    let body = bincode::serialize(packet).map_err(|e| LanEngineError::SerializationFailed(e.to_string()))?;
    let mut out = Vec::with_capacity(4 + body.len());
    out.extend_from_slice(&BINARY_DELTA_MAGIC);
    out.extend_from_slice(&body);
    Ok(out)
}

/// Decodes a `KDB1`-prefixed binary delta frame back into a strongly-typed `LanWirePacket`.
pub fn decode_binary_delta(frame: &[u8]) -> Result<LanWirePacket, LanEngineError> {
    if frame.get(..4) != Some(&BINARY_DELTA_MAGIC) {
        return Err(LanEngineError::InvalidBinaryMagic);
    }
    let Some(body) = frame.get(4..) else {
        return Err(LanEngineError::InvalidBinaryMagic);
    };
    if body.is_empty() {
        return Err(LanEngineError::InvalidBinaryMagic);
    }
    bincode::deserialize(body).map_err(|e| LanEngineError::SerializationFailed(e.to_string()))
}

struct MdnsHandle {
    daemon: ServiceDaemon,
    fullname: Option<String>,
}

static MDNS_STATE: OnceLock<Arc<Mutex<Option<MdnsHandle>>>> = OnceLock::new();
static QUIC_STATE: OnceLock<Mutex<Option<quinn::Endpoint>>> = OnceLock::new();

fn mdns_mutex() -> &'static Arc<Mutex<Option<MdnsHandle>>> {
    MDNS_STATE.get_or_init(|| Arc::new(Mutex::new(None)))
}

fn quic_mutex() -> &'static Mutex<Option<quinn::Endpoint>> {
    QUIC_STATE.get_or_init(|| Mutex::new(None))
}

/// Registers this Kodanima Studio room/device automatically via mDNS (`_kodanima._tcp.local.`)
/// so Wi-Fi peers discover and join rooms zero-config without manual IP entry.
pub fn start_mdns_advertisement(
    service_instance: &str,
    host_ip: &str,
    tcp_port: u16,
    room_id: &str,
    host_name: &str,
) -> Result<(), LanEngineError> {
    let daemon = ServiceDaemon::new().map_err(|e| LanEngineError::MdnsInitFailed(e.to_string()))?;
    let mut props = HashMap::new();
    props.insert("room_id".to_string(), room_id.to_string());
    props.insert("host_name".to_string(), host_name.to_string());
    props.insert("proto".to_string(), "KDB1_QUIC".to_string());

    let host_label = format!("{}.local.", service_instance.replace(' ', "_"));
    let ip: IpAddr = host_ip.parse().unwrap_or(IpAddr::from([127, 0, 0, 1]));
    let svc_info = ServiceInfo::new(
        MDNS_SERVICE_TYPE,
        service_instance,
        &host_label,
        ip,
        tcp_port,
        Some(props),
    )
    .map_err(|e| LanEngineError::MdnsInitFailed(e.to_string()))?;

    let fullname = svc_info.get_fullname().to_string();
    daemon.register(svc_info).map_err(|e| LanEngineError::MdnsInitFailed(e.to_string()))?;

    if let Ok(mut guard) = mdns_mutex().lock() {
        if let Some(old) = guard.take() {
            if let Some(name) = old.fullname {
                let _ = old.daemon.unregister(&name);
            }
            let _ = old.daemon.shutdown();
        }
        *guard = Some(MdnsHandle {
            daemon,
            fullname: Some(fullname),
        });
    }
    Ok(())
}

pub fn stop_mdns_advertisement() {
    if let Ok(mut guard) = mdns_mutex().lock() {
        if let Some(handle) = guard.take() {
            if let Some(name) = handle.fullname {
                let _ = handle.daemon.unregister(&name);
            }
            let _ = handle.daemon.shutdown();
        }
    }
}

/// Completely tears down both mDNS advertisements and any active QUIC endpoint so zero
/// background threads, timers, or open UDP/TCP sockets remain alive when LAN is disabled.
pub fn shutdown_lan_completely() {
    stop_mdns_advertisement();
    if let Ok(mut guard) = quic_mutex().lock() {
        if let Some(ep) = guard.take() {
            ep.close(0u32.into(), b"lan_disabled");
        }
    }
}

pub fn is_lan_running() -> bool {
    let mdns_on = mdns_mutex().lock().map(|g| g.is_some()).unwrap_or(false);
    let quic_on = quic_mutex().lock().map(|g| g.is_some()).unwrap_or(false);
    mdns_on || quic_on
}

/// Builds a self-signed TLS 1.3 QUIC server config (`quinn`) for ultra-low-latency LAN delta streaming.
pub fn create_quic_server_endpoint(bind_addr: SocketAddr) -> Result<quinn::Endpoint, LanEngineError> {
    let cert = rcgen::generate_simple_self_signed(vec!["kodanima.local".to_string()])
        .map_err(|e| LanEngineError::QuicTransportError(e.to_string()))?;
    let cert_der = rustls::pki_types::CertificateDer::from(cert.cert);
    let priv_key = rustls::pki_types::PrivateKeyDer::Pkcs8(
        rustls::pki_types::PrivatePkcs8KeyDer::from(cert.key_pair.serialize_der()),
    );
    let server_cfg = quinn::ServerConfig::with_single_cert(vec![cert_der], priv_key)
        .map_err(|e| LanEngineError::QuicTransportError(e.to_string()))?;
    let endpoint = quinn::Endpoint::server(server_cfg, bind_addr)
        .map_err(|e| LanEngineError::QuicTransportError(e.to_string()))?;
    if let Ok(mut guard) = quic_mutex().lock() {
        if let Some(old_ep) = guard.take() {
            old_ep.close(0u32.into(), b"endpoint_replaced");
        }
        *guard = Some(endpoint.clone());
    }
    Ok(endpoint)
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CoopStrokeStageEntry {
    pub author_id: String,
    pub stroke_id: String,
    pub seq: u64,
    pub preview_visible: bool,
    pub committed_tile_ready: bool,
}

static COOP_STAGE_BUFFER: OnceLock<Mutex<HashMap<String, CoopStrokeStageEntry>>> = OnceLock::new();

fn coop_stage_mutex() -> &'static Mutex<HashMap<String, CoopStrokeStageEntry>> {
    COOP_STAGE_BUFFER.get_or_init(|| Mutex::new(HashMap::new()))
}

/// Stages an incoming live network preview packet in the optimistic double-buffer.
pub fn stage_coop_preview(author_id: &str, stroke_id: &str, seq: u64) -> CoopStrokeStageEntry {
    let entry = CoopStrokeStageEntry {
        author_id: author_id.to_string(),
        stroke_id: stroke_id.to_string(),
        seq,
        preview_visible: true,
        committed_tile_ready: false,
    };
    if let Ok(mut guard) = coop_stage_mutex().lock() {
        guard.insert(author_id.to_string(), entry.clone());
    }
    entry
}

/// Reconciles preview -> final stroke commit: preserves preview_visible = true until the committed
/// layer tiles finish rasterizing (`mark_coop_commit_rendered`), eliminating any blank flicker frame.
pub fn reconcile_coop_commit(author_id: &str, stroke_id: &str, tiles_ready: bool) -> bool {
    if let Ok(mut guard) = coop_stage_mutex().lock() {
        if tiles_ready {
            guard.remove(author_id);
            return false; // No longer needs live preview overlay
        }
        let existing = guard.entry(author_id.to_string()).or_insert(CoopStrokeStageEntry {
            author_id: author_id.to_string(),
            stroke_id: stroke_id.to_string(),
            seq: u64::MAX,
            preview_visible: true,
            committed_tile_ready: false,
        });
        existing.stroke_id = stroke_id.to_string();
        existing.preview_visible = true;
        existing.committed_tile_ready = false;
        return true; // Keep optimistic live overlay visible until tile buffer swaps cleanly
    }
    false
}

