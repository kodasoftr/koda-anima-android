use flate2::read::ZlibDecoder;
use quick_xml::events::Event;
use quick_xml::Reader;
use rayon::prelude::*;
use rayon::{ThreadPool, ThreadPoolBuilder};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::io::{Cursor, Read};
use std::sync::OnceLock;
use zip::ZipArchive;

/// Capped global worker pool (max 4 threads) to accelerate large dirty-rect compositing
/// without saturating all mobile big cores and causing thermal throttling.
fn bounded_brush_pool() -> Option<&'static ThreadPool> {
    static POOL: OnceLock<Option<ThreadPool>> = OnceLock::new();
    POOL.get_or_init(|| {
        let cpus = std::thread::available_parallelism()
            .map(|n| n.get())
            .unwrap_or(2)
            .clamp(1, 4);
        ThreadPoolBuilder::new().num_threads(cpus).build().ok()
    })
    .as_ref()
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct KritaDynamicsSpec {
    pub engine_kind: String,
    pub default_size: f32,
    pub default_opacity: f32,
    pub hardness: f32,
    pub spacing: f32,
    pub flow: f32,
    pub grain_amount: f32,
    pub taper_strength: f32,
    pub aspect_ratio: f32,
    pub angle_deg: f32,
    pub scatter: f32,
    pub angular_jitter: f32,
    pub follow_stroke_angle: bool,
    pub smudge_rate: f32,
    pub spikes: i32,
    pub shape_kind: String,
    pub pressure_size_enabled: bool,
    pub pressure_opacity_enabled: bool,
    pub tilt_angle_enabled: bool,
    pub dual_color_enabled: bool,
    pub inner_dots_enabled: bool,
    pub dual_shape_enabled: bool,
    pub secondary_shape_kind: String,
    pub dual_shape_scale: f32,
    pub dual_shape_blend_mode: String,
    #[serde(default)]
    pub hue_jitter: f32,
    #[serde(default)]
    pub sat_jitter: f32,
    #[serde(default)]
    pub val_jitter: f32,
}

impl Default for KritaDynamicsSpec {
    fn default() -> Self {
        Self {
            engine_kind: "PIXEL_ROUND_SIZE".to_string(),
            default_size: 16.0,
            default_opacity: 1.0,
            hardness: 0.85,
            spacing: 0.12,
            flow: 1.0,
            grain_amount: 0.0,
            taper_strength: 0.0,
            aspect_ratio: 1.0,
            angle_deg: 0.0,
            scatter: 0.0,
            angular_jitter: 0.0,
            follow_stroke_angle: false,
            smudge_rate: 0.0,
            spikes: 2,
            shape_kind: "circle".to_string(),
            pressure_size_enabled: true,
            pressure_opacity_enabled: false,
            tilt_angle_enabled: false,
            dual_color_enabled: false,
            inner_dots_enabled: false,
            dual_shape_enabled: false,
            secondary_shape_kind: "circle".to_string(),
            dual_shape_scale: 0.68,
            dual_shape_blend_mode: "mask".to_string(),
            hue_jitter: 0.0,
            sat_jitter: 0.0,
            val_jitter: 0.0,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BrushTipFrame {
    pub width: u32,
    pub height: u32,
    pub alpha_bytes: Vec<u8>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ParsedKritaBrushDto {
    pub name: String,
    pub paintop_id: String,
    pub tool_type: String,
    pub tip_file_ref: Option<String>,
    pub tip_rgba_width: u32,
    pub tip_rgba_height: u32,
    pub tip_alpha_bytes: Vec<u8>,
    #[serde(default)]
    pub tip_frames: Vec<BrushTipFrame>,
    pub dynamics: KritaDynamicsSpec,
    #[serde(default)]
    pub is_bundle: bool,
    #[serde(default)]
    pub bundle_name: String,
}

#[derive(Debug, Clone)]
pub enum KritaEngineError {
    EmptyInput,
    UnsupportedFormat,
    InvalidChunk(String),
    CorruptedBinary(String),
    NoValidPresetsFound,
}

impl std::fmt::Display for KritaEngineError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            KritaEngineError::EmptyInput => write!(f, "Empty brush bytes"),
            KritaEngineError::UnsupportedFormat => write!(f, "Unsupported brush format"),
            KritaEngineError::InvalidChunk(m) => write!(f, "Invalid brush chunk: {}", m),
            KritaEngineError::CorruptedBinary(m) => write!(f, "Corrupted binary header: {}", m),
            KritaEngineError::NoValidPresetsFound => {
                write!(f, "No valid presets found inside archive")
            }
        }
    }
}

impl std::error::Error for KritaEngineError {}

/// Axis-aligned dirty region returned by `StrokeRenderer` so Kotlin / GPU layers
/// only upload and redraw the pixels actually modified by the brush stroke.
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct DirtyRect {
    pub min_x: usize,
    pub min_y: usize,
    pub max_x: usize,
    pub max_y: usize,
    pub is_empty: bool,
}

const PNG_SIG: [u8; 8] = [0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A];

/// Pure-Rust BrushParser namespace for `.kpp`, `.bundle`, `.gbr`, `.gih`, `.abr`, `.pat`, `.png`, `.xml`.
pub struct BrushParser;

impl BrushParser {
    pub fn parse_package(
        bytes: &[u8],
        file_name: &str,
    ) -> Result<Vec<ParsedKritaBrushDto>, KritaEngineError> {
        parse_brush_package(bytes, file_name)
    }
}

/// Entry point for parsing `.kpp`, `.bundle`, `.gbr`, `.gih`, `.abr`, `.pat`, or `.xml` brush data in Rust.
pub fn parse_brush_package(
    bytes: &[u8],
    file_name: &str,
) -> Result<Vec<ParsedKritaBrushDto>, KritaEngineError> {
    if bytes.is_empty() {
        return Err(KritaEngineError::EmptyInput);
    }
    let lower = file_name.to_ascii_lowercase();
    if bytes.len() >= 4 && bytes[0] == 0x50 && bytes[1] == 0x4B {
        return parse_bundle_zip(bytes, file_name);
    }
    if bytes.starts_with(&PNG_SIG) {
        if let Ok(preset) = parse_kpp_png(bytes, file_name, &HashMap::new()) {
            return Ok(vec![preset]);
        }
        // CRITICAL: Never treat a `.kpp` preview thumbnail PNG as a brush tip stamp if XML chunk was missing/invalid.
        if lower.ends_with(".kpp") {
            return Err(KritaEngineError::InvalidChunk(
                "KPP PNG missing valid preset XML chunk".to_string(),
            ));
        }
        return parse_png_tip_as_preset(bytes, file_name).map(|p| vec![p]);
    }
    if lower.ends_with(".abr") || is_abr_header(bytes) {
        return parse_abr_bytes(bytes, file_name);
    }
    if lower.ends_with(".gih") {
        return parse_gih_bytes(bytes, file_name).map(|p| vec![p]);
    }
    if lower.ends_with(".gbr") || is_gimp_gbr_header(bytes) {
        return parse_gbr_bytes(bytes, file_name).map(|p| vec![p]);
    }
    if lower.ends_with(".pat") || is_gimp_pat_header(bytes) {
        return parse_pat_bytes(bytes, file_name).map(|p| vec![p]);
    }
    if bytes.windows(7).any(|w| w.eq_ignore_ascii_case(b"<preset")) || lower.ends_with(".xml") {
        let xml = String::from_utf8_lossy(bytes);
        return parse_krita_preset_xml(&xml, file_name, &HashMap::new()).map(|p| vec![p]);
    }
    Err(KritaEngineError::UnsupportedFormat)
}

fn read_u16_be(b: &[u8], off: usize) -> Option<u16> {
    let slice = b.get(off..off.checked_add(2)?)?;
    Some(u16::from_be_bytes([slice[0], slice[1]]))
}

fn read_u32_be(b: &[u8], off: usize) -> Option<u32> {
    let slice = b.get(off..off.checked_add(4)?)?;
    Some(u32::from_be_bytes([slice[0], slice[1], slice[2], slice[3]]))
}

fn read_i32_be(b: &[u8], off: usize) -> Option<i32> {
    let slice = b.get(off..off.checked_add(4)?)?;
    Some(i32::from_be_bytes([slice[0], slice[1], slice[2], slice[3]]))
}

fn is_gimp_gbr_header(b: &[u8]) -> bool {
    b.len() >= 28 && b.get(20..24) == Some(b"GIMP")
}

fn is_gimp_pat_header(b: &[u8]) -> bool {
    b.len() >= 24 && b.get(20..24) == Some(b"GPAT")
}

fn is_abr_header(b: &[u8]) -> bool {
    if b.windows(8).any(|w| w == b"8BIMsamp") {
        return true;
    }
    if let (Some(ver), Some(cnt)) = (read_u16_be(b, 0), read_u16_be(b, 2)) {
        return (ver == 1 || ver == 2) && cnt > 0 && cnt < 4096 && b.len() > 24;
    }
    false
}

fn parse_bundle_zip(bytes: &[u8], archive_file_name: &str) -> Result<Vec<ParsedKritaBrushDto>, KritaEngineError> {
    let mut zip = ZipArchive::new(Cursor::new(bytes))
        .map_err(|e| KritaEngineError::InvalidChunk(e.to_string()))?;
    let clean_bundle_name = archive_file_name
        .replace('\\', "/")
        .rsplit('/')
        .next()
        .unwrap_or(archive_file_name)
        .trim()
        .to_string();
    let mut tips_index: HashMap<String, (u32, u32, Vec<u8>, Vec<BrushTipFrame>)> = HashMap::new();
    let mut preset_entries: Vec<(String, Vec<u8>)> = Vec::new();
    let mut fallback_tip_entries: Vec<(String, Vec<u8>)> = Vec::new();

    for i in 0..zip.len() {
        let Ok(mut entry) = zip.by_index(i) else { continue };
        if entry.is_dir() {
            continue;
        }
        let name = entry.name().replace('\\', "/");
        let lower = name.to_ascii_lowercase();
        let mut payload = Vec::new();
        if entry.read_to_end(&mut payload).is_err() {
            continue;
        }
        if lower.ends_with(".kpp") || (lower.ends_with(".xml") && !lower.ends_with("manifest.xml")) {
            preset_entries.push((name, payload));
        } else if lower.ends_with(".gbr")
            || lower.ends_with(".gih")
            || lower.ends_with(".pat")
            || lower.ends_with(".png")
            || lower.ends_with(".abr")
        {
            let base = name.rsplit('/').next().unwrap_or(&name).to_ascii_lowercase();
            let is_preview_png = lower.ends_with(".png")
                && (lower.contains("previews/")
                    || lower.contains("thumbnails/")
                    || lower.contains("meta-inf/"));
            if lower.contains("paintoppresets/") && payload.starts_with(&PNG_SIG) {
                preset_entries.push((name, payload));
            } else if !is_preview_png {
                if let Some((tw, th, alpha, frames)) = extract_alpha_tip_mask(&payload, &base) {
                    tips_index.insert(base.clone(), (tw, th, alpha, frames));
                }
                fallback_tip_entries.push((name, payload));
            }
        }
    }

    let mut out = Vec::new();
    for (name, data) in preset_entries {
        let fname = name.rsplit('/').next().unwrap_or(&name);
        if data.starts_with(&PNG_SIG) {
            if let Ok(mut p) = parse_kpp_png(&data, fname, &tips_index) {
                p.is_bundle = true;
                p.bundle_name = clean_bundle_name.clone();
                out.push(p);
            }
        } else if let Ok(mut p) =
            parse_krita_preset_xml(&String::from_utf8_lossy(&data), fname, &tips_index)
        {
            p.is_bundle = true;
            p.bundle_name = clean_bundle_name.clone();
            out.push(p);
        }
    }

    if out.is_empty() {
        for (name, data) in fallback_tip_entries {
            let fname = name.rsplit('/').next().unwrap_or(&name);
            if let Ok(abr_list) = parse_abr_bytes(&data, fname) {
                for mut p in abr_list {
                    p.is_bundle = true;
                    p.bundle_name = clean_bundle_name.clone();
                    out.push(p);
                }
            } else if let Ok(mut p) = parse_gbr_bytes(&data, fname)
                .or_else(|_| parse_gih_bytes(&data, fname))
                .or_else(|_| parse_pat_bytes(&data, fname))
                .or_else(|_| parse_png_tip_as_preset(&data, fname))
            {
                p.is_bundle = true;
                p.bundle_name = clean_bundle_name.clone();
                out.push(p);
            }
        }
    }

    if out.is_empty() {
        Err(KritaEngineError::NoValidPresetsFound)
    } else {
        Ok(out)
    }
}

fn parse_kpp_png(
    bytes: &[u8],
    file_name: &str,
    tips_index: &HashMap<String, (u32, u32, Vec<u8>, Vec<BrushTipFrame>)>,
) -> Result<ParsedKritaBrushDto, KritaEngineError> {
    if !bytes.starts_with(&PNG_SIG) {
        return Err(KritaEngineError::UnsupportedFormat);
    }
    let mut pos = 8usize;
    let mut preset_xml: Option<String> = None;

    while let (Some(len_u32), Some(chunk_type)) = (read_u32_be(bytes, pos), bytes.get(pos + 4..pos + 8)) {
        let chunk_len = len_u32 as usize;
        let data_start = pos + 8;
        let Some(data_end) = data_start.checked_add(chunk_len) else {
            break;
        };
        if data_end + 4 > bytes.len() {
            break;
        }
        let chunk_data = &bytes[data_start..data_end];
        if chunk_type == b"tEXt" || chunk_type == b"zTXt" || chunk_type == b"iTXt" {
            if let Some(nul) = chunk_data.iter().position(|&b| b == 0) {
                let keyword = String::from_utf8_lossy(&chunk_data[..nul]);
                let is_preset_kw = keyword.eq_ignore_ascii_case("preset")
                    || keyword.eq_ignore_ascii_case("krita_preset");
                if is_preset_kw {
                    if chunk_type == b"tEXt" {
                        preset_xml =
                            Some(String::from_utf8_lossy(&chunk_data[nul + 1..]).into_owned());
                    } else if chunk_type == b"zTXt" && nul + 2 < chunk_data.len() {
                        let mut dec = ZlibDecoder::new(&chunk_data[nul + 2..]);
                        let mut s = String::new();
                        if dec.read_to_string(&mut s).is_ok() && !s.trim().is_empty() {
                            preset_xml = Some(s);
                        }
                    } else if chunk_type == b"iTXt" && nul + 3 < chunk_data.len() {
                        let comp_flag = chunk_data[nul + 1];
                        let mut idx = nul + 3;
                        while idx < chunk_data.len() && chunk_data[idx] != 0 {
                            idx += 1;
                        }
                        idx = (idx + 1).min(chunk_data.len());
                        while idx < chunk_data.len() && chunk_data[idx] != 0 {
                            idx += 1;
                        }
                        idx = (idx + 1).min(chunk_data.len());
                        if idx < chunk_data.len() {
                            if comp_flag == 1 {
                                let mut dec = ZlibDecoder::new(&chunk_data[idx..]);
                                let mut s = String::new();
                                if dec.read_to_string(&mut s).is_ok() && !s.trim().is_empty() {
                                    preset_xml = Some(s);
                                }
                            } else {
                                preset_xml = Some(
                                    String::from_utf8_lossy(&chunk_data[idx..]).into_owned(),
                                );
                            }
                        }
                    }
                }
            }
        }
        if chunk_type == b"IEND" {
            break;
        }
        pos = data_end + 4;
    }

    let xml = preset_xml
        .ok_or_else(|| KritaEngineError::InvalidChunk("Missing preset XML chunk".to_string()))?;
    parse_krita_preset_xml(&xml, file_name, tips_index)
}

fn strip_cdata(xml: &str) -> String {
    let trimmed = xml.trim();
    if let Some(start) = trimmed.find("<![CDATA[") {
        let rest = &trimmed[start + 9..];
        if let Some(end) = rest.rfind("]]>") {
            return rest[..end].to_string();
        }
    }
    trimmed.to_string()
}

fn unescape_xml_basic(s: &str) -> String {
    s.replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&amp;", "&")
}

/// Parses an embedded `<Brush ...><MaskGenerator .../></Brush>` XML fragment inside
/// `<param name="brush_definition">`.
fn parse_brush_definition_fragment(
    fragment: &str,
    dyn_spec: &mut KritaDynamicsSpec,
    tip_ref: &mut Option<String>,
) {
    let clean = unescape_xml_basic(&strip_cdata(fragment));
    if !clean.contains('<') {
        return;
    }
    let mut reader = Reader::from_str(&clean);
    reader.config_mut().trim_text(true);
    let mut buf = Vec::new();
    loop {
        match reader.read_event_into(&mut buf) {
            Ok(Event::Start(e)) | Ok(Event::Empty(e)) => {
                let tag = String::from_utf8_lossy(e.name().as_ref()).to_ascii_lowercase();
                if tag == "brush" {
                    for attr in e.attributes().flatten() {
                        let k = String::from_utf8_lossy(attr.key.as_ref()).to_ascii_lowercase();
                        let v = attr.unescape_value().unwrap_or_default().into_owned();
                        match k.as_str() {
                            "filename" if !v.is_empty() => *tip_ref = Some(v),
                            "spacing" => {
                                if let Ok(s) = v.parse::<f32>() {
                                    dyn_spec.spacing = s.clamp(0.02, 1.0);
                                }
                            }
                            "angle" => {
                                if let Ok(a) = v.parse::<f32>() {
                                    dyn_spec.angle_deg = a.clamp(-180.0, 180.0);
                                }
                            }
                            _ => {}
                        }
                    }
                } else if tag == "maskgenerator" {
                    for attr in e.attributes().flatten() {
                        let k = String::from_utf8_lossy(attr.key.as_ref()).to_ascii_lowercase();
                        let v = attr.unescape_value().unwrap_or_default();
                        match k.as_str() {
                            "radius" => {
                                if let Ok(r) = v.parse::<f32>() {
                                    dyn_spec.default_size = (r * 2.0).clamp(2.0, 200.0);
                                }
                            }
                            "diameter" => {
                                if let Ok(d) = v.parse::<f32>() {
                                    dyn_spec.default_size = d.clamp(2.0, 200.0);
                                }
                            }
                            "ratio" => {
                                if let Ok(r) = v.parse::<f32>() {
                                    dyn_spec.aspect_ratio = r.clamp(0.08, 1.0);
                                }
                            }
                            "spikes" => {
                                if let Ok(s) = v.parse::<i32>() {
                                    dyn_spec.spikes = s.clamp(2, 12);
                                }
                            }
                            "softness" => {
                                if let Ok(s) = v.parse::<f32>() {
                                    dyn_spec.hardness = (1.0 - s).clamp(0.05, 1.0);
                                }
                            }
                            "vfade" | "hfade" => {
                                if let Ok(s) = v.parse::<f32>() {
                                    dyn_spec.hardness = s.clamp(0.05, 1.0);
                                }
                            }
                            "id" | "type" => {
                                let lv = v.to_ascii_lowercase();
                                dyn_spec.shape_kind = if lv.contains("rect") {
                                    "rect".into()
                                } else if lv.contains("gauss") {
                                    "gauss".into()
                                } else if lv.contains("soft") {
                                    "soft".into()
                                } else {
                                    "circle".into()
                                };
                            }
                            _ => {}
                        }
                    }
                }
            }
            Ok(Event::Eof) | Err(_) => break,
            _ => {}
        }
        buf.clear();
    }
}

fn parse_krita_preset_xml(
    raw_xml: &str,
    file_name: &str,
    tips_index: &HashMap<String, (u32, u32, Vec<u8>, Vec<BrushTipFrame>)>,
) -> Result<ParsedKritaBrushDto, KritaEngineError> {
    let clean_xml = strip_cdata(raw_xml);
    let mut reader = Reader::from_str(&clean_xml);
    reader.config_mut().trim_text(true);

    let fallback_name = file_name
        .rsplit('.')
        .nth(1)
        .unwrap_or(file_name)
        .replace('_', " ");
    let mut preset_name = fallback_name.clone();
    let mut paintop_id = "paintbrush".to_string();
    let mut dyn_spec = KritaDynamicsSpec::default();
    let mut tip_ref: Option<String> = None;
    let mut current_param_name: Option<String> = None;
    let mut current_param_buf = String::new();

    let mut buf = Vec::new();
    loop {
        match reader.read_event_into(&mut buf) {
            Ok(Event::Start(e)) => {
                let tag = String::from_utf8_lossy(e.name().as_ref()).to_ascii_lowercase();
                if tag == "preset" {
                    for attr in e.attributes().flatten() {
                        let k = String::from_utf8_lossy(attr.key.as_ref()).to_ascii_lowercase();
                        let v = attr.unescape_value().unwrap_or_default().into_owned();
                        match k.as_str() {
                            "name" if !v.is_empty() => preset_name = v,
                            "paintopid" if !v.is_empty() => paintop_id = v,
                            _ => {}
                        }
                    }
                } else if tag == "maskgenerator" || tag == "brush" {
                    // Direct tag form
                    let mut dummy_attr_str = String::from("<");
                    dummy_attr_str.push_str(&tag);
                    for attr in e.attributes().flatten() {
                        let k = String::from_utf8_lossy(attr.key.as_ref());
                        let v = attr.unescape_value().unwrap_or_default();
                        dummy_attr_str.push(' ');
                        dummy_attr_str.push_str(&k);
                        dummy_attr_str.push_str("=\"");
                        dummy_attr_str.push_str(&v.replace('"', "&quot;"));
                        dummy_attr_str.push('"');
                    }
                    dummy_attr_str.push_str("/>");
                    parse_brush_definition_fragment(&dummy_attr_str, &mut dyn_spec, &mut tip_ref);
                } else if tag == "param" {
                    let mut p_name = None;
                    let mut p_val = None;
                    for attr in e.attributes().flatten() {
                        let k = String::from_utf8_lossy(attr.key.as_ref()).to_ascii_lowercase();
                        let v = attr.unescape_value().unwrap_or_default().into_owned();
                        if k == "name" {
                            p_name = Some(v);
                        }
                        if k == "value" || k == "val" {
                            p_val = Some(v);
                        }
                    }
                    if let (Some(pn), Some(pv)) = (&p_name, &p_val) {
                        apply_krita_param(&mut dyn_spec, &mut tip_ref, pn, pv);
                    }
                    current_param_name = p_name;
                    current_param_buf.clear();
                }
            }
            Ok(Event::Empty(e)) => {
                let tag = String::from_utf8_lossy(e.name().as_ref()).to_ascii_lowercase();
                if tag == "preset" {
                    for attr in e.attributes().flatten() {
                        let k = String::from_utf8_lossy(attr.key.as_ref()).to_ascii_lowercase();
                        let v = attr.unescape_value().unwrap_or_default().into_owned();
                        match k.as_str() {
                            "name" if !v.is_empty() => preset_name = v,
                            "paintopid" if !v.is_empty() => paintop_id = v,
                            _ => {}
                        }
                    }
                } else if tag == "maskgenerator" || tag == "brush" {
                    let mut dummy_attr_str = String::from("<");
                    dummy_attr_str.push_str(&tag);
                    for attr in e.attributes().flatten() {
                        let k = String::from_utf8_lossy(attr.key.as_ref());
                        let v = attr.unescape_value().unwrap_or_default();
                        dummy_attr_str.push(' ');
                        dummy_attr_str.push_str(&k);
                        dummy_attr_str.push_str("=\"");
                        dummy_attr_str.push_str(&v.replace('"', "&quot;"));
                        dummy_attr_str.push('"');
                    }
                    dummy_attr_str.push_str("/>");
                    parse_brush_definition_fragment(&dummy_attr_str, &mut dyn_spec, &mut tip_ref);
                } else if tag == "param" {
                    let mut p_name = None;
                    let mut p_val = None;
                    for attr in e.attributes().flatten() {
                        let k = String::from_utf8_lossy(attr.key.as_ref()).to_ascii_lowercase();
                        let v = attr.unescape_value().unwrap_or_default().into_owned();
                        if k == "name" {
                            p_name = Some(v);
                        }
                        if k == "value" || k == "val" {
                            p_val = Some(v);
                        }
                    }
                    if let (Some(pn), Some(pv)) = (&p_name, &p_val) {
                        apply_krita_param(&mut dyn_spec, &mut tip_ref, pn, pv);
                    }
                }
            }
            Ok(Event::CData(c)) => {
                if current_param_name.is_some() {
                    current_param_buf.push_str(&String::from_utf8_lossy(c.as_ref()));
                }
            }
            Ok(Event::Text(t)) => {
                if current_param_name.is_some() {
                    current_param_buf.push_str(&t.unescape().unwrap_or_default());
                }
            }
            Ok(Event::End(e)) => {
                if e.name().as_ref().eq_ignore_ascii_case(b"param") {
                    if let Some(ref pn) = current_param_name {
                        let trimmed = current_param_buf.trim();
                        if !trimmed.is_empty() {
                            apply_krita_param(&mut dyn_spec, &mut tip_ref, pn, trimmed);
                        }
                    }
                    current_param_name = None;
                    current_param_buf.clear();
                }
            }
            Ok(Event::Eof) => break,
            Err(_) => break,
        }
        buf.clear();
    }

    let (engine_kind, tool_type) = map_paintop_to_engine(&paintop_id, &preset_name, &dyn_spec);
    dyn_spec.engine_kind = engine_kind;

    let (tw, th, tip_alpha, tip_frames) = tip_ref
        .as_ref()
        .and_then(|r| {
            let base = r
                .replace('\\', "/")
                .rsplit('/')
                .next()?
                .to_ascii_lowercase();
            tips_index.get(&base).cloned()
        })
        .unwrap_or((0, 0, Vec::new(), Vec::new()));

    Ok(ParsedKritaBrushDto {
        name: preset_name,
        paintop_id,
        tool_type,
        tip_file_ref: tip_ref,
        tip_rgba_width: tw,
        tip_rgba_height: th,
        tip_alpha_bytes: tip_alpha,
        tip_frames,
        dynamics: dyn_spec,
        is_bundle: false,
        bundle_name: String::new(),
    })
}

fn normalize_unit_or_percent(raw: f32) -> f32 {
    if raw > 1.5 {
        (raw / 100.0).clamp(0.01, 1.0)
    } else {
        raw.clamp(0.01, 1.0)
    }
}

fn apply_krita_param(
    spec: &mut KritaDynamicsSpec,
    tip_ref: &mut Option<String>,
    name: &str,
    val: &str,
) {
    let ln = name.to_ascii_lowercase();
    let lv = val.trim().to_ascii_lowercase();
    match ln.as_str() {
        "brush_definition" => {
            parse_brush_definition_fragment(val, spec, tip_ref);
        }
        "spacing" | "brush_spacing" => {
            if let Ok(v) = val.parse::<f32>() {
                spec.spacing = v.clamp(0.02, 1.0);
            }
        }
        "flowvalue" | "flow" => {
            if let Ok(v) = val.parse::<f32>() {
                spec.flow = normalize_unit_or_percent(v);
            }
        }
        "opacityvalue" | "opacity" => {
            if let Ok(v) = val.parse::<f32>() {
                spec.default_opacity = normalize_unit_or_percent(v);
            }
        }
        "scatter" | "scatteramount" => {
            if let Ok(v) = val.parse::<f32>() {
                spec.scatter = v.clamp(0.0, 2.0);
            }
        }
        "angle" => {
            if let Ok(v) = val.parse::<f32>() {
                spec.angle_deg = v.clamp(-180.0, 180.0);
            }
        }
        "rotation" => {
            if let Ok(v) = val.parse::<f32>() {
                if v.abs() <= 1.0 && spec.angular_jitter == 0.0 {
                    spec.angular_jitter = v.clamp(0.0, 1.0);
                } else if v.abs() > 1.0 {
                    spec.angle_deg = v.clamp(-180.0, 180.0);
                }
            }
        }
        "angularjitter" | "rotationjitter" => {
            if let Ok(v) = val.parse::<f32>() {
                spec.angular_jitter = v.clamp(0.0, 1.0);
            }
        }
        "smudgerate" | "smudgelength" => {
            if let Ok(v) = val.parse::<f32>() {
                spec.smudge_rate = v.clamp(0.0, 1.0);
            }
        }
        "brush_filename" | "predefinedbrush" | "tipfilename" if !val.is_empty() => {
            *tip_ref = Some(val.to_string());
        }
        "usesizesensor" | "pressuresize" => spec.pressure_size_enabled = lv != "false" && lv != "0",
        "useopacitysensor" | "pressureopacity" => {
            spec.pressure_opacity_enabled = lv == "true" || lv == "1"
        }
        "drawingangle" | "followangle" => spec.follow_stroke_angle = lv == "true" || lv == "1",
        "tiltelevation" | "tiltdirection" => spec.tilt_angle_enabled = lv == "true" || lv == "1",
        "maskingbrush/enabled" => spec.dual_shape_enabled = lv == "true" || lv == "1",
        "maskingbrush/compositeop" => {
            spec.dual_shape_blend_mode = if lv.contains("combine") || lv.contains("addition") || lv == "normal" || lv == "over" {
                "combine".to_string()
            } else {
                "mask".to_string()
            };
        }
        "maskingbrush/mastersize" => {
            if let Ok(v) = val.parse::<f32>() {
                spec.dual_shape_scale = v.clamp(0.2, 1.5);
            }
        }
        "maskingbrush/brush_definition" => {
            spec.secondary_shape_kind = if lv.contains("rect") {
                "rect".to_string()
            } else if lv.contains("gauss") {
                "gauss".to_string()
            } else if lv.contains("soft") {
                "soft".to_string()
            } else {
                "circle".to_string()
            };
        }
        "colorsource/type" => {
            if lv.contains("gradient") || lv.contains("pattern") || lv.contains("uniform_random") {
                spec.dual_color_enabled = true;
            }
        }
        "sprayarea/particlecount" | "spray/particlecount" | "particlecount" => {
            if let Ok(cnt) = val.trim().parse::<f32>() {
                if cnt > 0.0 {
                    spec.inner_dots_enabled = true;
                }
            }
        }
        "hue" | "huejitter" | "color/hue" => {
            if let Ok(v) = val.parse::<f32>() {
                spec.hue_jitter = normalize_unit_or_percent(v).clamp(0.0, 1.0);
            }
        }
        "saturation" | "satjitter" | "saturationjitter" | "color/saturation" => {
            if let Ok(v) = val.parse::<f32>() {
                spec.sat_jitter = normalize_unit_or_percent(v).clamp(0.0, 1.0);
            }
        }
        "value" | "valjitter" | "valuejitter" | "color/value" => {
            if let Ok(v) = val.parse::<f32>() {
                spec.val_jitter = normalize_unit_or_percent(v).clamp(0.0, 1.0);
            }
        }
        _ => {}
    }
}

fn map_paintop_to_engine(
    paintop: &str,
    name: &str,
    spec: &KritaDynamicsSpec,
) -> (String, String) {
    let op = paintop.to_ascii_lowercase();
    let nm = name.to_ascii_lowercase();
    if op.contains("eraser") || nm.contains("eraser") || nm.contains("borracha") {
        return ("PIXEL_ROUND_SIZE".to_string(), "ERASER".to_string());
    }
    if op.contains("smudge") || op.contains("deform") || spec.smudge_rate > 0.25 {
        return ("BLENDER_WET_SOFT".to_string(), "BRUSH".to_string());
    }
    if nm.contains("airbrush") || op.contains("spray") || spec.hardness < 0.35 {
        return ("AIRBRUSH_SOFT".to_string(), "BRUSH".to_string());
    }
    if nm.contains("pencil") || nm.contains("lapis") || op.contains("sketch") {
        return ("PENCIL_GRAPHITE".to_string(), "PENCIL".to_string());
    }
    if op.contains("ink") || nm.contains("g-pen") || nm.contains("gpen") || nm.contains("nanquim")
    {
        return ("INK_GPEN".to_string(), "PEN".to_string());
    }
    if nm.contains("charcoal") || nm.contains("carvao") {
        return ("CHARCOAL_SOFT".to_string(), "PENCIL".to_string());
    }
    ("PIXEL_ROUND_SIZE".to_string(), "BRUSH".to_string())
}

fn downscale_alpha_preserve_aspect(w: u32, h: u32, alpha: Vec<u8>, max_dim: u32) -> (u32, u32, Vec<u8>) {
    if w == 0 || h == 0 || alpha.len() < (w * h) as usize {
        return (w, h, alpha);
    }
    if w <= max_dim && h <= max_dim {
        return (w, h, alpha);
    }
    let scale = (max_dim as f32 / w.max(h) as f32).min(1.0);
    let nw = ((w as f32 * scale).round() as u32).clamp(1, max_dim);
    let nh = ((h as f32 * scale).round() as u32).clamp(1, max_dim);
    let mut out = vec![0u8; (nw * nh) as usize];
    for ny in 0..nh {
        let sy = ((ny as f32 + 0.5) * (h as f32 / nh as f32) - 0.5).clamp(0.0, (h - 1) as f32);
        let y0 = sy.floor() as u32;
        let y1 = (y0 + 1).min(h - 1);
        let fy = sy - y0 as f32;
        for nx in 0..nw {
            let sx = ((nx as f32 + 0.5) * (w as f32 / nw as f32) - 0.5).clamp(0.0, (w - 1) as f32);
            let x0 = sx.floor() as u32;
            let x1 = (x0 + 1).min(w - 1);
            let fx = sx - x0 as f32;

            let a00 = alpha.get((y0 * w + x0) as usize).copied().unwrap_or(0) as f32;
            let a10 = alpha.get((y0 * w + x1) as usize).copied().unwrap_or(0) as f32;
            let a01 = alpha.get((y1 * w + x0) as usize).copied().unwrap_or(0) as f32;
            let a11 = alpha.get((y1 * w + x1) as usize).copied().unwrap_or(0) as f32;
            let top = a00 + (a10 - a00) * fx;
            let bot = a01 + (a11 - a01) * fx;
            if let Some(dst) = out.get_mut((ny * nw + nx) as usize) {
                *dst = (top + (bot - top) * fy).round().clamp(0.0, 255.0) as u8;
            }
        }
    }
    (nw, nh, out)
}

fn extract_alpha_tip_mask(
    bytes: &[u8],
    lower_name: &str,
) -> Option<(u32, u32, Vec<u8>, Vec<BrushTipFrame>)> {
    if lower_name.ends_with(".gih") {
        let p = parse_gih_bytes(bytes, lower_name).ok()?;
        return Some((p.tip_rgba_width, p.tip_rgba_height, p.tip_alpha_bytes, p.tip_frames));
    }
    if lower_name.ends_with(".gbr") || is_gimp_gbr_header(bytes) {
        let p = parse_gbr_bytes(bytes, lower_name).ok()?;
        return Some((p.tip_rgba_width, p.tip_rgba_height, p.tip_alpha_bytes, p.tip_frames));
    }
    if bytes.starts_with(&PNG_SIG) {
        let img = image::load_from_memory(bytes).ok()?.to_rgba8();
        let w = img.width();
        let h = img.height();
        if w == 0 || h == 0 {
            return None;
        }
        let has_meaningful_alpha = img.pixels().any(|px| px[3] < 250);
        let raw_alpha: Vec<u8> = if has_meaningful_alpha {
            // Transparent PNG brush tip: preserve alpha channel directly (never invert white center!).
            img.pixels().map(|px| px[3]).collect()
        } else {
            // Opaque mask PNG: inspect corner pixels to detect white-paper vs black-background.
            let corners = [
                img.get_pixel(0, 0),
                img.get_pixel(w - 1, 0),
                img.get_pixel(0, h - 1),
                img.get_pixel(w - 1, h - 1),
            ];
            let avg_corner_lum: u32 = corners
                .iter()
                .map(|p| (p[0] as u32 * 77 + p[1] as u32 * 150 + p[2] as u32 * 29) >> 8)
                .sum::<u32>()
                / 4;
            let light_bg = avg_corner_lum > 127;
            img.pixels()
                .map(|px| {
                    let lum = ((px[0] as u32 * 77 + px[1] as u32 * 150 + px[2] as u32 * 29) >> 8) as u8;
                    if light_bg { 255u8.saturating_sub(lum) } else { lum }
                })
                .collect()
        };
        let (nw, nh, alpha) = downscale_alpha_preserve_aspect(w, h, raw_alpha, 64);
        let frames = vec![BrushTipFrame {
            width: nw,
            height: nh,
            alpha_bytes: alpha.clone(),
        }];
        return Some((nw, nh, alpha, frames));
    }
    None
}

/// Decodes a single GIMP `.gbr` v1/v2 brush cell, returning `(dto, consumed_bytes)`.
fn parse_gbr_cell(
    bytes: &[u8],
    file_name: &str,
) -> Result<(ParsedKritaBrushDto, usize), KritaEngineError> {
    if bytes.len() < 28 || bytes.get(20..24) != Some(b"GIMP") {
        return Err(KritaEngineError::UnsupportedFormat);
    }
    let hdr_size = read_u32_be(bytes, 0).unwrap_or(28) as usize;
    let width = read_u32_be(bytes, 8).unwrap_or(1).clamp(1, 512);
    let height = read_u32_be(bytes, 12).unwrap_or(1).clamp(1, 512);
    let declared_bpp = read_u32_be(bytes, 16).unwrap_or(1).clamp(1, 4);
    let spacing = read_u32_be(bytes, 24).unwrap_or(15) as f32 / 100.0;

    let name_end = hdr_size.clamp(28, bytes.len());
    let name_raw = String::from_utf8_lossy(&bytes[28..name_end]);
    let name = name_raw.trim_end_matches('\0').trim();
    let final_name = if name.is_empty() {
        file_name.to_string()
    } else {
        name.to_string()
    };

    let pix_start = hdr_size.min(bytes.len());
    let pix = &bytes[pix_start..];
    let count = (width as usize).saturating_mul(height as usize);
    if count == 0 {
        return Err(KritaEngineError::CorruptedBinary("Zero dimensions".into()));
    }

    // Bounds-safe bpp validation: prevent 3x stride wrap artifacts if header bpp > buffer capacity.
    let bpp = if pix.len() >= count.saturating_mul(declared_bpp as usize) {
        declared_bpp as usize
    } else if pix.len() >= count {
        1usize
    } else {
        return Err(KritaEngineError::CorruptedBinary(
            "Truncated GBR pixel buffer".into(),
        ));
    };

    let mut raw_alpha = Vec::with_capacity(count);
    match bpp {
        1 => {
            if let Some(slice) = pix.get(..count) {
                raw_alpha.extend_from_slice(slice);
            }
        }
        2 => {
            // 16-bit big-endian grayscale mask
            for i in 0..count {
                let hi = pix.get(i * 2).copied().unwrap_or(0) as u16;
                let lo = pix.get(i * 2 + 1).copied().unwrap_or(0) as u16;
                raw_alpha.push(((hi << 8 | lo) >> 8) as u8);
            }
        }
        3 => {
            // 24-bit RGB brush: convert luminance accurately without channel stride tearing.
            let corner_lums = [0usize, (width as usize).saturating_sub(1), count.saturating_sub(width as usize), count.saturating_sub(1)];
            let mut corner_sum = 0u32;
            for &ci in &corner_lums {
                let off = ci * 3;
                let r = pix.get(off).copied().unwrap_or(255) as u32;
                let g = pix.get(off + 1).copied().unwrap_or(255) as u32;
                let b = pix.get(off + 2).copied().unwrap_or(255) as u32;
                corner_sum += (r * 77 + g * 150 + b * 29) >> 8;
            }
            let light_bg = (corner_sum / 4) > 127;
            for i in 0..count {
                let off = i * 3;
                let r = pix.get(off).copied().unwrap_or(0) as u32;
                let g = pix.get(off + 1).copied().unwrap_or(0) as u32;
                let b = pix.get(off + 2).copied().unwrap_or(0) as u32;
                let lum = ((r * 77 + g * 150 + b * 29) >> 8) as u8;
                raw_alpha.push(if light_bg { 255u8.saturating_sub(lum) } else { lum });
            }
        }
        _ => {
            // 32-bit RGBA brush: use alpha channel when present, else corner-luminance mask.
            let has_alpha = (0..count).any(|i| pix.get(i * 4 + 3).copied().unwrap_or(255) < 250);
            if has_alpha {
                for i in 0..count {
                    raw_alpha.push(pix.get(i * 4 + 3).copied().unwrap_or(0));
                }
            } else {
                let corner_lums = [0usize, (width as usize).saturating_sub(1), count.saturating_sub(width as usize), count.saturating_sub(1)];
                let mut corner_sum = 0u32;
                for &ci in &corner_lums {
                    let off = ci * 4;
                    let r = pix.get(off).copied().unwrap_or(255) as u32;
                    let g = pix.get(off + 1).copied().unwrap_or(255) as u32;
                    let b = pix.get(off + 2).copied().unwrap_or(255) as u32;
                    corner_sum += (r * 77 + g * 150 + b * 29) >> 8;
                }
                let light_bg = (corner_sum / 4) > 127;
                for i in 0..count {
                    let off = i * 4;
                    let r = pix.get(off).copied().unwrap_or(0) as u32;
                    let g = pix.get(off + 1).copied().unwrap_or(0) as u32;
                    let b = pix.get(off + 2).copied().unwrap_or(0) as u32;
                    let lum = ((r * 77 + g * 150 + b * 29) >> 8) as u8;
                    raw_alpha.push(if light_bg { 255u8.saturating_sub(lum) } else { lum });
                }
            }
        }
    }

    let consumed = pix_start + count * bpp;
    let (nw, nh, alpha) = downscale_alpha_preserve_aspect(width, height, raw_alpha, 64);

    let dyn_spec = KritaDynamicsSpec {
        engine_kind: "BRISTLE_DRY".to_string(),
        default_size: (width.max(height) as f32).clamp(8.0, 96.0),
        spacing: spacing.clamp(0.04, 1.0),
        shape_kind: "predefined".to_string(),
        ..KritaDynamicsSpec::default()
    };

    let dto = ParsedKritaBrushDto {
        name: final_name,
        paintop_id: "gbr_tip".to_string(),
        tool_type: "BRUSH".to_string(),
        tip_file_ref: Some(file_name.to_string()),
        tip_rgba_width: nw,
        tip_rgba_height: nh,
        tip_alpha_bytes: alpha.clone(),
        tip_frames: vec![BrushTipFrame {
            width: nw,
            height: nh,
            alpha_bytes: alpha,
        }],
        dynamics: dyn_spec,
    };

    Ok((dto, consumed))
}

fn parse_gbr_bytes(bytes: &[u8], file_name: &str) -> Result<ParsedKritaBrushDto, KritaEngineError> {
    parse_gbr_cell(bytes, file_name).map(|(dto, _)| dto)
}

fn parse_gih_bytes(bytes: &[u8], file_name: &str) -> Result<ParsedKritaBrushDto, KritaEngineError> {
    let text = String::from_utf8_lossy(bytes);
    let mut search_from = 0usize;
    let mut start_cursor: Option<usize> = None;
    while let Some(slice) = bytes.get(search_from..) {
        let Some(rel) = slice.windows(4).position(|w| w == b"GIMP") else {
            break;
        };
        let gimp_off = search_from + rel;
        search_from = gimp_off.saturating_add(1);
        if gimp_off < 20 {
            continue;
        }
        let candidate = gimp_off - 20;
        let avail = bytes.len().saturating_sub(candidate);
        if avail < 28 {
            continue;
        }
        let cslice = &bytes[candidate..];
        let hdr_size = read_u32_be(cslice, 0).unwrap_or(0) as usize;
        let version = read_u32_be(cslice, 4).unwrap_or(0);
        let w = read_u32_be(cslice, 8).unwrap_or(0);
        let h = read_u32_be(cslice, 12).unwrap_or(0);
        let bpp = read_u32_be(cslice, 16).unwrap_or(0);
        if version == 2
            && (28..=avail).contains(&hdr_size)
            && (1..=4096).contains(&w)
            && (1..=4096).contains(&h)
            && (1..=4).contains(&bpp)
            && parse_gbr_cell(cslice, file_name).is_ok()
        {
            start_cursor = Some(candidate);
            break;
        }
    }

    let mut cursor = start_cursor.ok_or(KritaEngineError::UnsupportedFormat)?;
    let mut primary: Option<ParsedKritaBrushDto> = None;
    let mut frames = Vec::new();
    let max_cells = 32usize;

    while cursor + 28 <= bytes.len() && frames.len() < max_cells {
        if bytes.get(cursor + 20..cursor + 24) != Some(b"GIMP") {
            break;
        }
        let Ok((cell, consumed)) = parse_gbr_cell(&bytes[cursor..], file_name) else {
            break;
        };
        frames.push(BrushTipFrame {
            width: cell.tip_rgba_width,
            height: cell.tip_rgba_height,
            alpha_bytes: cell.tip_alpha_bytes.clone(),
        });
        if primary.is_none() {
            primary = Some(cell);
        }
        if consumed == 0 {
            break;
        }
        cursor = cursor.saturating_add(consumed);
    }

    let mut dto = primary.ok_or(KritaEngineError::UnsupportedFormat)?;
    if let Some(first_line) = text.lines().next() {
        let clean = first_line.trim();
        if !clean.is_empty() && clean.len() < 80 {
            dto.name = clean.to_string();
        }
    }
    dto.paintop_id = "gih_hose".to_string();
    dto.tip_frames = frames;
    dto.dynamics.angular_jitter = 0.25;
    Ok(dto)
}

/// Decodes PackBits (Apple/Photoshop RLE) scanlines into `out` up to `expected_len`.
fn decode_abr_image_data(
    src: &[u8],
    width: usize,
    height: usize,
    depth_bits: u16,
    compression: u8,
) -> Result<Vec<u8>, KritaEngineError> {
    let bytes_per_sample = if depth_bits == 16 { 2usize } else { 1usize };
    let row_bytes = width.saturating_mul(bytes_per_sample);
    let total_raw_bytes = row_bytes.saturating_mul(height);
    if width == 0 || height == 0 || total_raw_bytes == 0 {
        return Err(KritaEngineError::CorruptedBinary("Empty ABR mask".into()));
    }

    let mut raw = Vec::with_capacity(total_raw_bytes);
    if compression == 0 {
        if src.len() < total_raw_bytes {
            return Err(KritaEngineError::CorruptedBinary(
                "Truncated raw ABR data".into(),
            ));
        }
        raw.extend_from_slice(&src[..total_raw_bytes]);
    } else if compression == 1 {
        // Scanline byte-count table (height * 2 bytes, big-endian u16) followed by PackBits streams.
        let table_bytes = height.saturating_mul(2);
        if src.len() < table_bytes {
            return Err(KritaEngineError::CorruptedBinary(
                "Truncated ABR RLE row table".into(),
            ));
        }
        let mut pos = table_bytes;
        for row in 0..height {
            let row_len = read_u16_be(src, row * 2).unwrap_or(0) as usize;
            let row_end = pos.saturating_add(row_len).min(src.len());
            let mut rpos = pos;
            let row_target = raw.len() + row_bytes;
            while rpos < row_end && raw.len() < row_target {
                let Some(&n_byte) = src.get(rpos) else { break };
                let n = n_byte as i8;
                rpos += 1;
                if n >= 0 {
                    let lit_count = (n as usize) + 1;
                    let take = lit_count.min(row_end.saturating_sub(rpos)).min(row_target.saturating_sub(raw.len()));
                    if let Some(lit_slice) = src.get(rpos..rpos.saturating_add(take)) {
                        raw.extend_from_slice(lit_slice);
                    }
                    rpos = rpos.saturating_add(lit_count);
                } else if n != -128 {
                    let rep_count = ((-n as i32) + 1) as usize;
                    if let Some(&val) = src.get(rpos) {
                        rpos += 1;
                        let take = rep_count.min(row_target.saturating_sub(raw.len()));
                        raw.resize(raw.len() + take, val);
                    } else {
                        break;
                    }
                }
            }
            if raw.len() < row_target {
                raw.resize(row_target, 0);
            }
            pos = row_end;
        }
    } else {
        return Err(KritaEngineError::UnsupportedFormat);
    }

    if depth_bits == 16 {
        let mut out8 = Vec::with_capacity(width * height);
        for i in 0..(width * height) {
            let hi = raw.get(i * 2).copied().unwrap_or(0) as u16;
            let lo = raw.get(i * 2 + 1).copied().unwrap_or(0) as u16;
            out8.push(((hi << 8 | lo) >> 8) as u8);
        }
        Ok(out8)
    } else {
        Ok(raw)
    }
}

/// Parses Adobe Photoshop `.abr` brushes (v1/v2 and v6+ `8BIMsamp`) without panics.
fn parse_abr_bytes(bytes: &[u8], file_name: &str) -> Result<Vec<ParsedKritaBrushDto>, KritaEngineError> {
    if bytes.len() < 8 {
        return Err(KritaEngineError::UnsupportedFormat);
    }
    let version = read_u16_be(bytes, 0).ok_or(KritaEngineError::UnsupportedFormat)?;
    let base_name = file_name.rsplit('.').nth(1).unwrap_or(file_name).replace('_', " ");
    let mut out = Vec::new();

    if version == 1 || version == 2 {
        let count = read_u16_be(bytes, 2).unwrap_or(0) as usize;
        let mut pos = 4usize;
        for idx in 0..count.min(128) {
            let Some(brush_type) = read_u16_be(bytes, pos) else { break };
            let Some(brush_size) = read_u32_be(bytes, pos + 2) else { break };
            let block_start = pos + 6;
            let Some(block_end) = block_start.checked_add(brush_size as usize) else { break };
            if block_end > bytes.len() {
                break;
            }
            if brush_type == 2 {
                // Sampled brush
                let header_skip = if version == 1 { 16usize } else { 18usize };
                let meta_off = block_start + 4; // skip misc(4)
                let spacing_raw = read_u16_be(bytes, meta_off).unwrap_or(25);
                let name_off = if version == 2 {
                    // v2 has UTF-16BE Pascal string or length-prefixed name
                    let mut p = meta_off + 2 + 1; // +spacing(2) + antialias(1)
                    if let Some(nlen) = read_u32_be(bytes, p) {
                        p += 4 + (nlen as usize).saturating_mul(2).min(256);
                    }
                    p
                } else {
                    meta_off + 2 + 1
                };
                let rect_off = if version == 2 { name_off } else { block_start + header_skip - 10 };
                let top = read_i32_be(bytes, rect_off).unwrap_or(0);
                let left = read_i32_be(bytes, rect_off + 4).unwrap_or(0);
                let bottom = read_i32_be(bytes, rect_off + 8).unwrap_or(0);
                let right = read_i32_be(bytes, rect_off + 12).unwrap_or(0);
                let depth = read_u16_be(bytes, rect_off + 16).unwrap_or(8);
                let comp = bytes.get(rect_off + 18).copied().unwrap_or(0);
                let pix_off = rect_off + 19;
                let w = (right - left).clamp(0, 512) as usize;
                let h = (bottom - top).clamp(0, 512) as usize;
                if w > 0 && h > 0 && pix_off < block_end {
                    if let Ok(raw_alpha) = decode_abr_image_data(&bytes[pix_off..block_end], w, h, depth, comp) {
                        let (nw, nh, alpha) = downscale_alpha_preserve_aspect(w as u32, h as u32, raw_alpha, 64);
                        out.push(ParsedKritaBrushDto {
                            name: format!("{} #{}", base_name, idx + 1),
                            paintop_id: "abr_sampled".to_string(),
                            tool_type: "BRUSH".to_string(),
                            tip_file_ref: Some(file_name.to_string()),
                            tip_rgba_width: nw,
                            tip_rgba_height: nh,
                            tip_alpha_bytes: alpha.clone(),
                            tip_frames: vec![BrushTipFrame { width: nw, height: nh, alpha_bytes: alpha }],
                            dynamics: KritaDynamicsSpec {
                                engine_kind: "BRISTLE_DRY".to_string(),
                                default_size: (w.max(h) as f32).clamp(8.0, 96.0),
                                spacing: (spacing_raw as f32 / 100.0).clamp(0.04, 1.0),
                                shape_kind: "predefined".to_string(),
                                ..KritaDynamicsSpec::default()
                            },
                        });
                    }
                }
            }
            pos = block_end;
        }
    } else if version >= 6 {
        // ABR v6/v7/v10: 8BIM + samp sections
        let sub_ver = read_u16_be(bytes, 2).unwrap_or(1);
        let mut pos = 4usize;
        while pos + 12 <= bytes.len() {
            if bytes.get(pos..pos + 4) != Some(b"8BIM") {
                break;
            }
            let tag = &bytes[pos + 4..pos + 8];
            let Some(sec_len) = read_u32_be(bytes, pos + 8) else { break };
            let sec_start = pos + 12;
            let Some(sec_end) = sec_start.checked_add(sec_len as usize) else { break };
            if sec_end > bytes.len() {
                break;
            }
            if tag == b"samp" {
                let mut sp = sec_start;
                let mut idx = 0usize;
                while sp + 4 <= sec_end && out.len() < 128 {
                    let Some(rec_len) = read_u32_be(bytes, sp) else { break };
                    let rec_start = sp + 4;
                    let Some(rec_end) = rec_start.checked_add(rec_len as usize) else { break };
                    if rec_end > sec_end {
                        break;
                    }
                    // Header inside `samp` entry: Pascal/ID string + bounds
                    let id_len = bytes.get(rec_start).copied().unwrap_or(0) as usize;
                    let after_id = if sub_ver == 1 {
                        // sub_ver 1: 37-byte UUID Pascal + 10 bytes misc
                        rec_start + 1 + id_len + 10
                    } else {
                        // sub_ver 2: 37-byte Pascal + 264/fixed metadata
                        let mut probe = rec_start + 1 + id_len;
                        // Locate plausible bounds (top,left,bottom,right) within header
                        if probe + 47 <= rec_end {
                            probe += 10;
                        }
                        probe
                    };
                    let hdr_cand = if after_id + 19 <= rec_end { after_id } else { rec_start + 47 };
                    if hdr_cand + 19 <= rec_end {
                        let top = read_i32_be(bytes, hdr_cand).unwrap_or(0);
                        let left = read_i32_be(bytes, hdr_cand + 4).unwrap_or(0);
                        let bottom = read_i32_be(bytes, hdr_cand + 8).unwrap_or(0);
                        let right = read_i32_be(bytes, hdr_cand + 12).unwrap_or(0);
                        let depth = read_u16_be(bytes, hdr_cand + 16).unwrap_or(8);
                        let comp = bytes.get(hdr_cand + 18).copied().unwrap_or(0);
                        let pix_off = hdr_cand + 19;
                        let w = (right - left).clamp(0, 512) as usize;
                        let h = (bottom - top).clamp(0, 512) as usize;
                        if w > 0 && h > 0 && pix_off < rec_end {
                            if let Ok(raw_alpha) = decode_abr_image_data(&bytes[pix_off..rec_end], w, h, depth, comp) {
                                let (nw, nh, alpha) = downscale_alpha_preserve_aspect(w as u32, h as u32, raw_alpha, 64);
                                out.push(ParsedKritaBrushDto {
                                    name: format!("{} #{}", base_name, idx + 1),
                                    paintop_id: "abr_sampled".to_string(),
                                    tool_type: "BRUSH".to_string(),
                                    tip_file_ref: Some(file_name.to_string()),
                                    tip_rgba_width: nw,
                                    tip_rgba_height: nh,
                                    tip_alpha_bytes: alpha.clone(),
                                    tip_frames: vec![BrushTipFrame { width: nw, height: nh, alpha_bytes: alpha }],
                                    dynamics: KritaDynamicsSpec {
                                        engine_kind: "BRISTLE_DRY".to_string(),
                                        default_size: (w.max(h) as f32).clamp(8.0, 96.0),
                                        spacing: 0.12,
                                        shape_kind: "predefined".to_string(),
                                        ..KritaDynamicsSpec::default()
                                    },
                                });
                                idx += 1;
                            }
                        }
                    }
                    // 4-byte aligned advance
                    let padded = (rec_len as usize + 3) & !3;
                    sp = rec_start.saturating_add(padded);
                }
            }
            pos = sec_end;
        }
    }

    if out.is_empty() {
        Err(KritaEngineError::UnsupportedFormat)
    } else {
        Ok(out)
    }
}

fn parse_pat_bytes(bytes: &[u8], file_name: &str) -> Result<ParsedKritaBrushDto, KritaEngineError> {
    if bytes.len() < 24 || bytes.get(20..24) != Some(b"GPAT") {
        return Err(KritaEngineError::UnsupportedFormat);
    }
    let hdr_size = read_u32_be(bytes, 0).unwrap_or(24) as usize;
    let width = read_u32_be(bytes, 8).unwrap_or(1).clamp(1, 256);
    let height = read_u32_be(bytes, 12).unwrap_or(1).clamp(1, 256);
    let name_slice = &bytes[24..hdr_size.min(bytes.len())];
    let name = String::from_utf8_lossy(name_slice)
        .trim_end_matches('\0')
        .trim()
        .to_string();
    let final_name = if name.is_empty() {
        file_name.to_string()
    } else {
        name
    };
    let pix = &bytes[hdr_size.min(bytes.len())..];
    let count = (width * height) as usize;
    let mut alpha = Vec::with_capacity(count);
    for i in 0..count {
        alpha.push(pix.get(i).copied().unwrap_or(180));
    }
    let (nw, nh, scaled) = downscale_alpha_preserve_aspect(width, height, alpha, 64);
    Ok(ParsedKritaBrushDto {
        name: final_name,
        paintop_id: "pat_texture".to_string(),
        tool_type: "BRUSH".to_string(),
        tip_file_ref: Some(file_name.to_string()),
        tip_rgba_width: nw,
        tip_rgba_height: nh,
        tip_alpha_bytes: scaled.clone(),
        tip_frames: vec![BrushTipFrame {
            width: nw,
            height: nh,
            alpha_bytes: scaled,
        }],
        dynamics: KritaDynamicsSpec {
            engine_kind: "CHALK_GRAINY".to_string(),
            grain_amount: 0.65,
            shape_kind: "predefined".to_string(),
            ..KritaDynamicsSpec::default()
        },
    })
}

fn parse_png_tip_as_preset(
    bytes: &[u8],
    file_name: &str,
) -> Result<ParsedKritaBrushDto, KritaEngineError> {
    let (w, h, alpha, frames) =
        extract_alpha_tip_mask(bytes, "tip.png").ok_or(KritaEngineError::UnsupportedFormat)?;
    let name = file_name
        .rsplit('.')
        .nth(1)
        .unwrap_or(file_name)
        .replace('_', " ");
    Ok(ParsedKritaBrushDto {
        name,
        paintop_id: "png_tip".to_string(),
        tool_type: "BRUSH".to_string(),
        tip_file_ref: Some(file_name.to_string()),
        tip_rgba_width: w,
        tip_rgba_height: h,
        tip_alpha_bytes: alpha,
        tip_frames: frames,
        dynamics: KritaDynamicsSpec {
            shape_kind: "predefined".to_string(),
            ..KritaDynamicsSpec::default()
        },
    })
}

#[derive(Debug, Clone, Copy)]
struct DabSpec {
    cx: f32,
    cy: f32,
    radius: f32,
    pressure_alpha: f32,
    cos_a: f32,
    sin_a: f32,
}

/// Reusable, zero-allocation brush stroke renderer with stroke-level opacity ceiling,
/// per-dab flow accumulation, premultiplied alpha blending, and dirty-rectangle tracking.
pub struct StrokeRenderer {
    coverage_buf: Vec<f32>,
    dab_scratch: Vec<DabSpec>,
}

impl Default for StrokeRenderer {
    fn default() -> Self {
        Self::new()
    }
}

impl StrokeRenderer {
    pub fn new() -> Self {
        Self {
            coverage_buf: Vec::with_capacity(256 * 256),
            dab_scratch: Vec::with_capacity(512),
        }
    }

    #[allow(clippy::too_many_arguments)]
    pub fn render_stroke_argb(
        &mut self,
        target_argb: &mut [u32],
        width: usize,
        height: usize,
        points_xyp: &[[f32; 3]],
        base_color_argb: u32,
        brush_size: f32,
        spacing: f32,
        hardness: f32,
        stroke_opacity: f32,
        flow: f32,
        angle_deg: f32,
        aspect_ratio: f32,
        tip_mask: Option<(&[u8], usize, usize)>,
    ) -> DirtyRect {
        if width == 0
            || height == 0
            || target_argb.len() != width.saturating_mul(height)
            || points_xyp.is_empty()
        {
            return DirtyRect {
                is_empty: true,
                ..DirtyRect::default()
            };
        }

        let color_a = ((base_color_argb >> 24) & 0xFF) as f32 / 255.0;
        let max_stroke_opacity = (color_a * stroke_opacity.clamp(0.0, 1.0)).clamp(0.0, 1.0);
        if max_stroke_opacity <= 0.001 {
            return DirtyRect {
                is_empty: true,
                ..DirtyRect::default()
            };
        }
        let dab_flow = flow.clamp(0.01, 1.0);
        let safe_hardness = hardness.clamp(0.05, 0.99);
        let safe_aspect = aspect_ratio.clamp(0.08, 1.0);
        let base_rad = angle_deg.to_radians();
        let step = (brush_size * spacing.clamp(0.02, 1.0) * 0.45).max(1.0);

        self.dab_scratch.clear();

        if points_xyp.len() == 1 {
            let p = points_xyp[0];
            let r = (brush_size * p[2].clamp(0.1, 1.5) * 0.5).max(0.8);
            self.dab_scratch.push(DabSpec {
                cx: p[0],
                cy: p[1],
                radius: r,
                pressure_alpha: 1.0,
                cos_a: base_rad.cos(),
                sin_a: base_rad.sin(),
            });
        } else {
            let mut accum = step;
            for seg in points_xyp.windows(2) {
                let [x0, y0, p0] = seg[0];
                let [x1, y1, p1] = seg[1];
                let dx = x1 - x0;
                let dy = y1 - y0;
                let seg_len = (dx * dx + dy * dy).sqrt();
                if seg_len < 0.01 {
                    continue;
                }
                let mut walked = 0.0f32;
                while walked < seg_len {
                    let need = step - accum;
                    if walked + need <= seg_len {
                        walked += need;
                        let t = (walked / seg_len).clamp(0.0, 1.0);
                        let sx = x0 + dx * t;
                        let sy = y0 + dy * t;
                        let sp = (p0 + (p1 - p0) * t).clamp(0.1, 1.5);
                        let r = (brush_size * sp * 0.5).max(0.8);
                        self.dab_scratch.push(DabSpec {
                            cx: sx,
                            cy: sy,
                            radius: r,
                            pressure_alpha: 1.0,
                            cos_a: base_rad.cos(),
                            sin_a: base_rad.sin(),
                        });
                        accum = 0.0;
                    } else {
                        accum += seg_len - walked;
                        walked = seg_len;
                    }
                }
            }
        }

        if self.dab_scratch.is_empty() {
            return DirtyRect {
                is_empty: true,
                ..DirtyRect::default()
            };
        }

        // Compute tight dirty rectangle for the entire stroke.
        let mut d_min_x = usize::MAX;
        let mut d_min_y = usize::MAX;
        let mut d_max_x = 0usize;
        let mut d_max_y = 0usize;
        for d in &self.dab_scratch {
            let pad = d.radius + 2.0;
            let x0 = (d.cx - pad).floor().max(0.0) as usize;
            let y0 = (d.cy - pad).floor().max(0.0) as usize;
            let x1 = ((d.cx + pad).ceil().max(0.0) as usize).min(width - 1);
            let y1 = ((d.cy + pad).ceil().max(0.0) as usize).min(height - 1);
            if x0 <= x1 && y0 <= y1 {
                d_min_x = d_min_x.min(x0);
                d_min_y = d_min_y.min(y0);
                d_max_x = d_max_x.max(x1);
                d_max_y = d_max_y.max(y1);
            }
        }
        if d_min_x > d_max_x || d_min_y > d_max_y {
            return DirtyRect {
                is_empty: true,
                ..DirtyRect::default()
            };
        }

        let dirty_w = d_max_x - d_min_x + 1;
        let dirty_h = d_max_y - d_min_y + 1;
        let dirty_len = dirty_w.saturating_mul(dirty_h);

        if self.coverage_buf.len() < dirty_len {
            self.coverage_buf.resize(dirty_len, 0.0);
        } else if let Some(cov_target) = self.coverage_buf.get_mut(..dirty_len) {
            cov_target.fill(0.0);
        }

        // Step 1: Accumulate per-dab `flow * mask_cov` into reusable stroke coverage buffer.
        for d in &self.dab_scratch {
            let pad = d.radius + 1.5;
            let min_x = ((d.cx - pad).floor().max(d_min_x as f32) as usize).max(d_min_x);
            let max_x = ((d.cx + pad).ceil().min(d_max_x as f32) as usize).min(d_max_x);
            let min_y = ((d.cy - pad).floor().max(d_min_y as f32) as usize).max(d_min_y);
            let max_y = ((d.cy + pad).ceil().min(d_max_y as f32) as usize).min(d_max_y);
            let inv_r = 1.0 / d.radius.max(0.5);
            let inv_ry = inv_r / safe_aspect;
            let dab_a = (dab_flow * d.pressure_alpha).clamp(0.0, 1.0);

            for py in min_y..=max_y {
                let dy = (py as f32 + 0.5) - d.cy;
                let cov_row = (py - d_min_y) * dirty_w;
                for px in min_x..=max_x {
                    let dx = (px as f32 + 0.5) - d.cx;
                    // Rotate into brush-local space
                    let lx = dx * d.cos_a + dy * d.sin_a;
                    let ly = -dx * d.sin_a + dy * d.cos_a;

                    let nx = lx * inv_r;
                    let ny = ly * inv_ry;
                    let mask_cov = if let Some((mask, mw, mh)) = tip_mask {
                        if nx < -1.0
                            || nx > 1.0
                            || ny < -1.0
                            || ny > 1.0
                            || mw == 0
                            || mh == 0
                            || mask.len() < mw.saturating_mul(mh)
                        {
                            continue;
                        }
                        let u = (nx * 0.5 + 0.5) * (mw.saturating_sub(1)) as f32;
                        let v = (ny * 0.5 + 0.5) * (mh.saturating_sub(1)) as f32;
                        let x0 = (u.floor() as usize).min(mw - 1);
                        let y0 = (v.floor() as usize).min(mh - 1);
                        let x1 = (x0 + 1).min(mw - 1);
                        let y1 = (y0 + 1).min(mh - 1);
                        let fx = u - x0 as f32;
                        let fy = v - y0 as f32;
                        let m00 = mask.get(y0 * mw + x0).copied().unwrap_or(0) as f32;
                        let m10 = mask.get(y0 * mw + x1).copied().unwrap_or(0) as f32;
                        let m01 = mask.get(y1 * mw + x0).copied().unwrap_or(0) as f32;
                        let m11 = mask.get(y1 * mw + x1).copied().unwrap_or(0) as f32;
                        let top = m00 + (m10 - m00) * fx;
                        let bot = m01 + (m11 - m01) * fx;
                        ((top + (bot - top) * fy) / 255.0).clamp(0.0, 1.0)
                    } else {
                        let norm_d = (nx * nx + ny * ny).sqrt();
                        if norm_d > 1.0 {
                            continue;
                        }
                        let falloff = ((1.0 - norm_d) / (1.0 - safe_hardness)).clamp(0.0, 1.0);
                        falloff * falloff * (3.0 - 2.0 * falloff)
                    };

                    let contrib = dab_a * mask_cov;
                    if contrib <= 0.001 {
                        continue;
                    }
                    let idx = cov_row + (px - d_min_x);
                    if let Some(slot) = self.coverage_buf.get_mut(idx) {
                        let prev_cov = *slot;
                        *slot = (prev_cov + contrib * (1.0 - prev_cov)).min(1.0);
                    }
                }
            }
        }

        // Step 2: Composite stroke coverage * max_stroke_opacity onto target_argb via SIMD NEON / AVX2 / SSE4.1.
        let Some(cov_slice) = self.coverage_buf.get(..dirty_len) else {
            return DirtyRect {
                is_empty: true,
                ..DirtyRect::default()
            };
        };

        let composite_row = |rel_y: usize, row_pixels: &mut [u32]| {
            if let Some(cov_row) = cov_slice.get(rel_y * dirty_w..(rel_y + 1) * dirty_w) {
                crate::hardware_backend::composite_premultiplied_row_simd(
                    cov_row,
                    row_pixels,
                    base_color_argb,
                    max_stroke_opacity,
                );
            }
        };

        let worker_cap = crate::module_orchestrator::effective_worker_cap();
        if dirty_len >= 16_384 && worker_cap > 1 {
            if let Some(pool) = bounded_brush_pool() {
                if let Some(target_rows) = target_argb.get_mut(d_min_y * width..(d_max_y + 1) * width) {
                    pool.install(|| {
                        target_rows
                            .par_chunks_mut(width)
                            .enumerate()
                            .for_each(|(rel_y, full_row)| {
                                if let Some(row_slice) = full_row.get_mut(d_min_x..=d_max_x) {
                                    composite_row(rel_y, row_slice);
                                }
                            });
                    });
                    return DirtyRect {
                        min_x: d_min_x,
                        min_y: d_min_y,
                        max_x: d_max_x,
                        max_y: d_max_y,
                        is_empty: false,
                    };
                }
            }
        }

        for rel_y in 0..dirty_h {
            let row_start = (d_min_y + rel_y) * width + d_min_x;
            if let Some(row_slice) = target_argb.get_mut(row_start..row_start + dirty_w) {
                composite_row(rel_y, row_slice);
            }
        }

        DirtyRect {
            min_x: d_min_x,
            min_y: d_min_y,
            max_x: d_max_x,
            max_y: d_max_y,
            is_empty: false,
        }
    }
}

/// Convenience stateless wrapper (allocates a renderer once) used by legacy callers.
#[allow(clippy::too_many_arguments)]
pub fn stamp_krita_stroke_onto_argb(
    target_argb: &mut [u32],
    width: usize,
    height: usize,
    points_xyp: &[[f32; 3]],
    base_color_argb: u32,
    brush_size: f32,
    spacing: f32,
    hardness: f32,
    flow: f32,
    tip_mask: Option<(&[u8], usize, usize)>,
) -> DirtyRect {
    let mut renderer = StrokeRenderer::new();
    renderer.render_stroke_argb(
        target_argb,
        width,
        height,
        points_xyp,
        base_color_argb,
        brush_size,
        spacing,
        hardness,
        1.0,
        flow,
        0.0,
        1.0,
        tip_mask,
    )
}
