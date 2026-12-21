use serde::{Deserialize, Serialize};
use std::collections::{HashMap, VecDeque};
use std::sync::{Mutex, OnceLock};

pub const COOP_WIRE_MAGIC: [u8; 2] = *b"KD";
pub const COOP_WIRE_VERSION: u8 = 2;
pub const COOP_HEADER_SIZE: usize = 14;

#[repr(u8)]
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum CoopMsgType {
    LiveStrokeQuantized = 1,
    SnapshotCompressed = 2,
    ChunkDiffSync = 3,
    LayerOp = 4,
    Cursor = 5,
    AckSeq = 6,
    Ping = 7,
    Pong = 8,
}

impl CoopMsgType {
    pub fn from_u8(v: u8) -> Option<Self> {
        match v {
            1 => Some(CoopMsgType::LiveStrokeQuantized),
            2 => Some(CoopMsgType::SnapshotCompressed),
            3 => Some(CoopMsgType::ChunkDiffSync),
            4 => Some(CoopMsgType::LayerOp),
            5 => Some(CoopMsgType::Cursor),
            6 => Some(CoopMsgType::AckSeq),
            7 => Some(CoopMsgType::Ping),
            8 => Some(CoopMsgType::Pong),
            _ => None,
        }
    }
}

/// Deterministic IEEE 802.3 CRC32 for binary LAN frame verification (zero allocations, zero panics).
pub fn crc32_ieee(bytes: &[u8]) -> u32 {
    let mut crc: u32 = 0xFFFF_FFFF;
    for &b in bytes {
        crc ^= b as u32;
        for _ in 0..8 {
            let mask = (crc & 1).wrapping_neg();
            crc = (crc >> 1) ^ (0xEDB8_8320 & mask);
        }
    }
    !crc
}

/// Encodes `[Magic 2B | Ver 1B | Type 1B | SeqID 4B BE | PayloadLen 2B BE | CRC32 4B BE | Payload]`.
pub fn encode_compact_wire_frame(
    msg_type: CoopMsgType,
    seq_id: u32,
    payload: &[u8],
) -> Option<Vec<u8>> {
    if payload.len() > u16::MAX as usize {
        return None;
    }
    let crc = crc32_ieee(payload);
    let len_u16 = payload.len() as u16;
    let mut out = Vec::with_capacity(COOP_HEADER_SIZE + payload.len());
    out.extend_from_slice(&COOP_WIRE_MAGIC);
    out.push(COOP_WIRE_VERSION);
    out.push(msg_type as u8);
    out.extend_from_slice(&seq_id.to_be_bytes());
    out.extend_from_slice(&len_u16.to_be_bytes());
    out.extend_from_slice(&crc.to_be_bytes());
    out.extend_from_slice(payload);
    Some(out)
}

#[derive(Debug, Clone)]
pub struct DecodedWireFrame<'a> {
    pub version: u8,
    pub msg_type: CoopMsgType,
    pub seq_id: u32,
    pub payload: &'a [u8],
}

pub fn decode_compact_wire_frame(frame: &[u8]) -> Option<DecodedWireFrame<'_>> {
    if frame.len() < COOP_HEADER_SIZE {
        return None;
    }
    if frame.get(..2) != Some(&COOP_WIRE_MAGIC) {
        return None;
    }
    let version = frame[2];
    if version != COOP_WIRE_VERSION {
        return None;
    }
    let msg_type = CoopMsgType::from_u8(frame[3])?;
    let seq_id = u32::from_be_bytes([frame[4], frame[5], frame[6], frame[7]]);
    let payload_len = u16::from_be_bytes([frame[8], frame[9]]) as usize;
    let expected_crc = u32::from_be_bytes([frame[10], frame[11], frame[12], frame[13]]);
    let payload = frame.get(COOP_HEADER_SIZE..COOP_HEADER_SIZE + payload_len)?;
    if crc32_ieee(payload) != expected_crc {
        return None;
    }
    Some(DecodedWireFrame {
        version,
        msg_type,
        seq_id,
        payload,
    })
}

/// Quantizes live `[x, y, pressure]` points into compact 5-byte `[i16, i16, u8]` (scaled at 4x subpixel)
/// for ultra-fast uncompressed live stroke streaming with zero CPU compression lag.
pub fn quantize_live_points(points_xyp: &[f32]) -> Vec<u8> {
    let count = points_xyp.len() / 3;
    let mut out = Vec::with_capacity(count * 5);
    for i in 0..count {
        let xq = (points_xyp[i * 3] * 4.0)
            .round()
            .clamp(i16::MIN as f32, i16::MAX as f32) as i16;
        let yq = (points_xyp[i * 3 + 1] * 4.0)
            .round()
            .clamp(i16::MIN as f32, i16::MAX as f32) as i16;
        let pu8 = (points_xyp[i * 3 + 2].clamp(0.05, 1.5) * 170.0)
            .round()
            .clamp(1.0, 255.0) as u8;
        out.extend_from_slice(&xq.to_le_bytes());
        out.extend_from_slice(&yq.to_le_bytes());
        out.push(pu8);
    }
    out
}

pub fn dequantize_live_points(bytes: &[u8]) -> Vec<f32> {
    let count = bytes.len() / 5;
    let mut out = Vec::with_capacity(count * 3);
    for i in 0..count {
        let off = i * 5;
        let xq = i16::from_le_bytes([bytes[off], bytes[off + 1]]);
        let yq = i16::from_le_bytes([bytes[off + 2], bytes[off + 3]]);
        let pu8 = bytes[off + 4];
        out.push(xq as f32 * 0.25);
        out.push(yq as f32 * 0.25);
        out.push((pu8 as f32) / 170.0);
    }
    out
}

/// Evaluates a smooth Catmull-Rom spline subdivision over `[x, y, pressure]` remote jitter-buffered samples.
pub fn catmull_rom_smooth_xyp(points_xyp: &[f32], subdivisions_per_seg: usize) -> Vec<f32> {
    let n = points_xyp.len() / 3;
    if n <= 2 || subdivisions_per_seg <= 1 {
        return points_xyp.to_vec();
    }
    let steps = subdivisions_per_seg.clamp(2, 8);
    let mut out = Vec::with_capacity(n * steps * 3);
    let get_pt = |idx: isize| -> [f32; 3] {
        let ci = idx.clamp(0, (n - 1) as isize) as usize * 3;
        [points_xyp[ci], points_xyp[ci + 1], points_xyp[ci + 2]]
    };

    for i in 0..(n - 1) {
        let p0 = get_pt(i as isize - 1);
        let p1 = get_pt(i as isize);
        let p2 = get_pt(i as isize + 1);
        let p3 = get_pt(i as isize + 2);
        for s in 0..steps {
            let t = s as f32 / steps as f32;
            let t2 = t * t;
            let t3 = t2 * t;
            for c in 0..3 {
                let v = 0.5
                    * ((2.0 * p1[c])
                        + (-p0[c] + p2[c]) * t
                        + (2.0 * p0[c] - 5.0 * p1[c] + 4.0 * p2[c] - p3[c]) * t2
                        + (-p0[c] + 3.0 * p1[c] - 3.0 * p2[c] + p3[c]) * t3);
                out.push(if c == 2 { v.clamp(0.05, 1.5) } else { v });
            }
        }
    }
    let last = get_pt((n - 1) as isize);
    out.extend_from_slice(&last);
    out
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct JitterPacket {
    pub seq_id: u32,
    pub stroke_id: String,
    pub points_xyp: Vec<f32>,
}

/// 1–2 frame adaptive jitter buffer smoothing out-of-order LAN micro-bursts for each peer.
pub struct PeerJitterBuffer {
    queue: VecDeque<JitterPacket>,
    last_emitted_seq: u32,
    target_depth: usize,
}

impl PeerJitterBuffer {
    pub fn new(target_depth: usize) -> Self {
        Self {
            queue: VecDeque::with_capacity(8),
            last_emitted_seq: 0,
            target_depth: target_depth.clamp(1, 2),
        }
    }

    pub fn push(&mut self, pkt: JitterPacket) {
        if pkt.seq_id != 0 && pkt.seq_id <= self.last_emitted_seq {
            return;
        }
        if self.queue.len() >= 16 {
            self.queue.pop_front();
        }
        self.queue.push_back(pkt);
        self.queue.make_contiguous().sort_by_key(|p| p.seq_id);
    }

    /// Pops and Catmull-Rom smooths the next packet once jitter window is satisfied (or flushed at end).
    pub fn pop_smoothed(&mut self, flush: bool) -> Option<JitterPacket> {
        if self.queue.is_empty() {
            return None;
        }
        if !flush && self.queue.len() < self.target_depth {
            return None;
        }
        let mut pkt = self.queue.pop_front()?;
        self.last_emitted_seq = self.last_emitted_seq.max(pkt.seq_id);
        pkt.points_xyp = catmull_rom_smooth_xyp(&pkt.points_xyp, 3);
        Some(pkt)
    }
}

/// Tracks confirmed sequences and dirty chunks for seamless auto-reconnect synchronization.
pub struct CoopReconnectTracker {
    confirmed_seq_by_peer: HashMap<String, u32>,
    dirty_chunks_since_seq: VecDeque<(u32, String)>,
    peer_jitters: HashMap<String, PeerJitterBuffer>,
}

impl CoopReconnectTracker {
    pub fn new() -> Self {
        Self {
            confirmed_seq_by_peer: HashMap::new(),
            dirty_chunks_since_seq: VecDeque::with_capacity(256),
            peer_jitters: HashMap::new(),
        }
    }

    pub fn record_seq_and_chunk(&mut self, peer_id: &str, seq_id: u32, chunk_key: Option<&str>) {
        self.confirmed_seq_by_peer.insert(peer_id.to_string(), seq_id);
        if let Some(ck) = chunk_key {
            if self.dirty_chunks_since_seq.len() >= 512 {
                self.dirty_chunks_since_seq.pop_front();
            }
            self.dirty_chunks_since_seq.push_back((seq_id, ck.to_string()));
        }
    }

    pub fn dirty_chunks_after_seq(&self, from_seq_id: u32) -> Vec<String> {
        let mut out = Vec::new();
        for (seq, ck) in &self.dirty_chunks_since_seq {
            if *seq > from_seq_id && !out.contains(ck) {
                out.push(ck.clone());
            }
        }
        out
    }

    pub fn push_jitter_sample(&mut self, peer_id: &str, seq_id: u32, stroke_id: &str, points_xyp: &[f32], flush: bool) -> Option<Vec<f32>> {
        const MAX_TRACKED_PEERS: usize = 64;
        if !self.peer_jitters.contains_key(peer_id) && self.peer_jitters.len() >= MAX_TRACKED_PEERS {
            self.peer_jitters.retain(|_, buf| !buf.queue.is_empty());
            if self.peer_jitters.len() >= MAX_TRACKED_PEERS {
                if let Some(evict_key) = self
                    .peer_jitters
                    .iter()
                    .min_by_key(|(_, buf)| buf.last_emitted_seq)
                    .map(|(k, _)| k.clone())
                {
                    self.peer_jitters.remove(&evict_key);
                }
            }
        }
        let jb = self
            .peer_jitters
            .entry(peer_id.to_string())
            .or_insert_with(|| PeerJitterBuffer::new(2));
        jb.push(JitterPacket {
            seq_id,
            stroke_id: stroke_id.to_string(),
            points_xyp: points_xyp.to_vec(),
        });
        jb.pop_smoothed(flush).map(|p| p.points_xyp)
    }
}

static GLOBAL_COOP_TRACKER: OnceLock<Mutex<CoopReconnectTracker>> = OnceLock::new();

pub fn global_coop_tracker() -> &'static Mutex<CoopReconnectTracker> {
    GLOBAL_COOP_TRACKER.get_or_init(|| Mutex::new(CoopReconnectTracker::new()))
}

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, Serialize, Deserialize)]
pub struct ConfirmedBaseKey {
    pub page_id: String,
    pub peer_id: String,
    pub op_seq: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CoopStrokeEntry {
    pub key: ConfirmedBaseKey,
    pub layer_index: i32,
    pub stroke_id: String,
    pub payload_json: String,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum CoopKhqOpType {
    Stroke,
    LayerOp,
    VectorPanelOp,
    BalloonOp,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CoopKhqDeltaPacket {
    pub key: ConfirmedBaseKey,
    pub op_type: CoopKhqOpType,
    pub payload_json: String,
}

/// Flicker-free Coop state coordinator maintaining:
/// 1) Confirmed base deterministically ordered by `(page_id, peer_id, op_seq)`
/// 2) Isolated per-peer in-flight live stroke buffer
/// 3) Atomic promotion on StrokeEnd + atomic snapshot swap on reconnect
pub struct CoopStateReconciler {
    confirmed: Vec<CoopStrokeEntry>,
    in_flight_by_peer: HashMap<String, CoopStrokeEntry>,
    committed_ids: HashMap<String, ConfirmedBaseKey>,
    snapshot_generation: u64,
}

impl CoopStateReconciler {
    pub fn new() -> Self {
        Self {
            confirmed: Vec::new(),
            in_flight_by_peer: HashMap::new(),
            committed_ids: HashMap::new(),
            snapshot_generation: 0,
        }
    }

    pub fn update_in_flight(&mut self, peer_id: &str, entry: CoopStrokeEntry) {
        if self.committed_ids.contains_key(&entry.stroke_id) {
            return;
        }
        if let Some(prev) = self.in_flight_by_peer.get(peer_id) {
            if entry.key.op_seq > 0 && entry.key.op_seq < prev.key.op_seq {
                return;
            }
        }
        self.in_flight_by_peer.insert(peer_id.to_string(), entry);
    }

    pub fn promote_in_flight_on_stroke_end(
        &mut self,
        peer_id: &str,
        confirmed_entry: CoopStrokeEntry,
    ) -> bool {
        if let Some(live) = self.in_flight_by_peer.get(peer_id) {
            if live.stroke_id == confirmed_entry.stroke_id
                || live.key.page_id == confirmed_entry.key.page_id
            {
                self.in_flight_by_peer.remove(peer_id);
            }
        }
        if self.committed_ids.contains_key(&confirmed_entry.stroke_id) {
            return false;
        }
        self.committed_ids
            .insert(confirmed_entry.stroke_id.clone(), confirmed_entry.key.clone());
        self.confirmed.push(confirmed_entry);
        self.confirmed.sort_by(|a, b| a.key.cmp(&b.key));
        true
    }

    /// Atomically swaps confirmed state on reconnect without exposing an intermediate empty canvas.
    pub fn atomic_reconnect_swap(&mut self, new_confirmed: Vec<CoopStrokeEntry>) -> u64 {
        let mut sorted = new_confirmed;
        sorted.sort_by(|a, b| a.key.cmp(&b.key));
        let mut new_ids = HashMap::with_capacity(sorted.len());
        for entry in &sorted {
            new_ids.insert(entry.stroke_id.clone(), entry.key.clone());
        }
        self.confirmed = sorted;
        self.committed_ids = new_ids;
        self.in_flight_by_peer.clear();
        self.snapshot_generation = self.snapshot_generation.wrapping_add(1);
        self.snapshot_generation
    }

    pub fn confirmed_slice(&self) -> &[CoopStrokeEntry] {
        &self.confirmed
    }

    pub fn in_flight_count(&self) -> usize {
        self.in_flight_by_peer.len()
    }
}

