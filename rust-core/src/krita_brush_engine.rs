use flate2::read::ZlibDecoder;
use quick_xml::events::Event;
use quick_xml::Reader;
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::io::{Cursor, Read};
use zip::ZipArchive;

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
            dual_shape_blend_mode: "combine".to_string(),
        }
    }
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
    pub dynamics: KritaDynamicsSpec,
}

#[derive(Debug, Clone)]
pub enum KritaEngineError {
    EmptyInput,
    UnsupportedFormat,
    InvalidChunk(String),
    NoValidPresetsFound,
}

impl std::fmt::Display for KritaEngineError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            KritaEngineError::EmptyInput => write!(f, "Empty brush bytes"),
            KritaEngineError::UnsupportedFormat => write!(f, "Unsupported Krita brush format"),
            KritaEngineError::InvalidChunk(m) => write!(f, "Invalid brush chunk: {}", m),
            KritaEngineError::NoValidPresetsFound => write!(f, "No valid presets found inside archive"),
        }
    }
}

impl std::error::Error for KritaEngineError {}

const PNG_SIG: [u8; 8] = [0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A];

/// Entry point for parsing `.kpp`, `.bundle`, `.gbr`, `.gih`, `.pat`, or `.xml` brush data in Rust.
pub fn parse_brush_package(bytes: &[u8], file_name: &str) -> Result<Vec<ParsedKritaBrushDto>, KritaEngineError> {
    if bytes.is_empty() {
        return Err(KritaEngineError::EmptyInput);
    }
    let lower = file_name.to_ascii_lowercase();
    if bytes.len() >= 4 && bytes[0] == 0x50 && bytes[1] == 0x4B {
        return parse_bundle_zip(bytes);
    }
    if bytes.starts_with(&PNG_SIG) {
        if let Ok(preset) = parse_kpp_png(bytes, file_name, &HashMap::new()) {
            return Ok(vec![preset]);
        }
        return parse_png_tip_as_preset(bytes, file_name).map(|p| vec![p]);
    }
    if lower.ends_with(".gbr") || is_gimp_gbr_header(bytes) {
        return parse_gbr_bytes(bytes, file_name).map(|p| vec![p]);
    }
    if lower.ends_with(".gih") {
        return parse_gih_bytes(bytes, file_name).map(|p| vec![p]);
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

fn is_gimp_gbr_header(b: &[u8]) -> bool {
    b.len() >= 28 && &b[20..24] == b"GIMP"
}

fn is_gimp_pat_header(b: &[u8]) -> bool {
    b.len() >= 24 && &b[20..24] == b"GPAT"
}

fn parse_bundle_zip(bytes: &[u8]) -> Result<Vec<ParsedKritaBrushDto>, KritaEngineError> {
    let mut zip = ZipArchive::new(Cursor::new(bytes))
        .map_err(|e| KritaEngineError::InvalidChunk(e.to_string()))?;
    let mut tips_index: HashMap<String, (u32, u32, Vec<u8>)> = HashMap::new();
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
        } else if lower.ends_with(".gbr") || lower.ends_with(".gih") || lower.ends_with(".pat") || lower.ends_with(".png") {
            let base = name.rsplit('/').next().unwrap_or(&name).to_ascii_lowercase();
            if lower.contains("paintoppresets/") && payload.starts_with(&PNG_SIG) {
                preset_entries.push((name, payload));
            } else {
                if let Some((tw, th, alpha)) = extract_alpha_tip_mask(&payload, &base) {
                    tips_index.insert(base.clone(), (tw, th, alpha));
                }
                fallback_tip_entries.push((name, payload));
            }
        }
    }

    let mut out = Vec::new();
    for (name, data) in preset_entries {
        let fname = name.rsplit('/').next().unwrap_or(&name);
        if data.starts_with(&PNG_SIG) {
            if let Ok(p) = parse_kpp_png(&data, fname, &tips_index) {
                out.push(p);
            }
        } else if let Ok(p) = parse_krita_preset_xml(&String::from_utf8_lossy(&data), fname, &tips_index) {
            out.push(p);
        }
    }

    if out.is_empty() {
        for (name, data) in fallback_tip_entries {
            let fname = name.rsplit('/').next().unwrap_or(&name);
            if let Ok(p) = parse_gbr_bytes(&data, fname)
                .or_else(|_| parse_gih_bytes(&data, fname))
                .or_else(|_| parse_pat_bytes(&data, fname))
                .or_else(|_| parse_png_tip_as_preset(&data, fname))
            {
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
    tips_index: &HashMap<String, (u32, u32, Vec<u8>)>,
) -> Result<ParsedKritaBrushDto, KritaEngineError> {
    if !bytes.starts_with(&PNG_SIG) {
        return Err(KritaEngineError::UnsupportedFormat);
    }
    let mut pos = 8usize;
    let mut preset_xml: Option<String> = None;

    while pos + 12 <= bytes.len() {
        let chunk_len = u32::from_be_bytes([bytes[pos], bytes[pos + 1], bytes[pos + 2], bytes[pos + 3]]) as usize;
        let chunk_type = &bytes[pos + 4..pos + 8];
        let data_start = pos + 8;
        let data_end = data_start.saturating_add(chunk_len);
        if data_end + 4 > bytes.len() {
            break;
        }
        let chunk_data = &bytes[data_start..data_end];
        if chunk_type == b"tEXt" || chunk_type == b"zTXt" || chunk_type == b"iTXt" {
            if let Some(nul) = chunk_data.iter().position(|&b| b == 0) {
                let keyword = String::from_utf8_lossy(&chunk_data[..nul]);
                if keyword.eq_ignore_ascii_case("preset") {
                    if chunk_type == b"tEXt" {
                        preset_xml = Some(String::from_utf8_lossy(&chunk_data[nul + 1..]).into_owned());
                    } else if chunk_type == b"zTXt" && nul + 2 < chunk_data.len() {
                        let mut dec = ZlibDecoder::new(&chunk_data[nul + 2..]);
                        let mut s = String::new();
                        if dec.read_to_string(&mut s).is_ok() {
                            preset_xml = Some(s);
                        }
                    } else if chunk_type == b"iTXt" && nul + 3 < chunk_data.len() {
                        let comp_flag = chunk_data[nul + 1];
                        let mut idx = nul + 3;
                        while idx < chunk_data.len() && chunk_data[idx] != 0 { idx += 1; }
                        idx = (idx + 1).min(chunk_data.len());
                        while idx < chunk_data.len() && chunk_data[idx] != 0 { idx += 1; }
                        idx = (idx + 1).min(chunk_data.len());
                        if idx < chunk_data.len() {
                            if comp_flag == 1 {
                                let mut dec = ZlibDecoder::new(&chunk_data[idx..]);
                                let mut s = String::new();
                                if dec.read_to_string(&mut s).is_ok() {
                                    preset_xml = Some(s);
                                }
                            } else {
                                preset_xml = Some(String::from_utf8_lossy(&chunk_data[idx..]).into_owned());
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

    let xml = preset_xml.ok_or_else(|| KritaEngineError::InvalidChunk("Missing preset XML chunk".to_string()))?;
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

fn parse_krita_preset_xml(
    raw_xml: &str,
    file_name: &str,
    tips_index: &HashMap<String, (u32, u32, Vec<u8>)>,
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

    let mut buf = Vec::new();
    loop {
        match reader.read_event_into(&mut buf) {
            Ok(Event::Start(e)) | Ok(Event::Empty(e)) => {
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
                } else if tag == "maskgenerator" {
                    for attr in e.attributes().flatten() {
                        let k = String::from_utf8_lossy(attr.key.as_ref()).to_ascii_lowercase();
                        let v = attr.unescape_value().unwrap_or_default();
                        match k.as_str() {
                            "radius" => if let Ok(r) = v.parse::<f32>() { dyn_spec.default_size = (r * 2.0).clamp(2.0, 200.0); },
                            "diameter" => if let Ok(d) = v.parse::<f32>() { dyn_spec.default_size = d.clamp(2.0, 200.0); },
                            "ratio" => if let Ok(r) = v.parse::<f32>() { dyn_spec.aspect_ratio = r.clamp(0.08, 1.0); },
                            "spikes" => if let Ok(s) = v.parse::<i32>() { dyn_spec.spikes = s.clamp(2, 12); },
                            "softness" => if let Ok(s) = v.parse::<f32>() { dyn_spec.hardness = (1.0 - s).clamp(0.05, 1.0); },
                            "id" | "type" => {
                                let lv = v.to_ascii_lowercase();
                                dyn_spec.shape_kind = if lv.contains("rect") { "rect".into() } else if lv.contains("gauss") { "gauss".into() } else if lv.contains("soft") { "soft".into() } else { "circle".into() };
                            }
                            _ => {}
                        }
                    }
                } else if tag == "param" {
                    let mut p_name = None;
                    let mut p_val = None;
                    for attr in e.attributes().flatten() {
                        let k = String::from_utf8_lossy(attr.key.as_ref()).to_ascii_lowercase();
                        let v = attr.unescape_value().unwrap_or_default().into_owned();
                        if k == "name" { p_name = Some(v); }
                        if k == "value" || k == "val" { p_val = Some(v); }
                    }
                    if let (Some(pn), Some(pv)) = (&p_name, &p_val) {
                        apply_krita_param(&mut dyn_spec, &mut tip_ref, pn, pv);
                    }
                    current_param_name = p_name;
                }
            }
            Ok(Event::Text(t)) => {
                if let Some(ref pn) = current_param_name {
                    let txt = t.unescape().unwrap_or_default().into_owned();
                    if !txt.trim().is_empty() {
                        apply_krita_param(&mut dyn_spec, &mut tip_ref, pn, txt.trim());
                    }
                }
            }
            Ok(Event::End(e)) => {
                if e.name().as_ref().eq_ignore_ascii_case(b"param") {
                    current_param_name = None;
                }
            }
            Ok(Event::Eof) => break,
            Err(_) => break,
        }
        buf.clear();
    }

    let (engine_kind, tool_type) = map_paintop_to_engine(&paintop_id, &preset_name, &dyn_spec);
    dyn_spec.engine_kind = engine_kind;

    let (tw, th, tip_alpha) = tip_ref
        .as_ref()
        .and_then(|r| {
            let base = r.replace('\\', "/").rsplit('/').next()?.to_ascii_lowercase();
            tips_index.get(&base).cloned()
        })
        .unwrap_or((0, 0, Vec::new()));

    Ok(ParsedKritaBrushDto {
        name: preset_name,
        paintop_id,
        tool_type,
        tip_file_ref: tip_ref,
        tip_rgba_width: tw,
        tip_rgba_height: th,
        tip_alpha_bytes: tip_alpha,
        dynamics: dyn_spec,
    })
}

fn apply_krita_param(spec: &mut KritaDynamicsSpec, tip_ref: &mut Option<String>, name: &str, val: &str) {
    let ln = name.to_ascii_lowercase();
    let lv = val.trim().to_ascii_lowercase();
    match ln.as_str() {
        "spacing" | "brush_spacing" => if let Ok(v) = val.parse::<f32>() { spec.spacing = v.clamp(0.02, 1.0); },
        "flowvalue" | "flow" => if let Ok(v) = val.parse::<f32>() { spec.flow = v.clamp(0.05, 1.0); },
        "opacityvalue" | "opacity" => if let Ok(v) = val.parse::<f32>() { spec.default_opacity = v.clamp(0.05, 1.0); },
        "scatter" | "scatteramount" => if let Ok(v) = val.parse::<f32>() { spec.scatter = v.clamp(0.0, 2.0); },
        "angle" | "rotation" => if let Ok(v) = val.parse::<f32>() { spec.angle_deg = v.clamp(-180.0, 180.0); },
        "angularjitter" | "rotationjitter" => if let Ok(v) = val.parse::<f32>() { spec.angular_jitter = v.clamp(0.0, 1.0); },
        "smudgerate" | "smudgelength" => if let Ok(v) = val.parse::<f32>() { spec.smudge_rate = v.clamp(0.0, 1.0); },
        "brush_filename" | "predefinedbrush" | "tipfilename" if !val.is_empty() => *tip_ref = Some(val.to_string()),
        "usesizesensor" | "pressuresize" => spec.pressure_size_enabled = lv != "false" && lv != "0",
        "useopacitysensor" | "pressureopacity" => spec.pressure_opacity_enabled = lv == "true" || lv == "1",
        "drawingangle" | "followangle" => spec.follow_stroke_angle = lv == "true" || lv == "1",
        "tiltelevation" | "tiltdirection" => spec.tilt_angle_enabled = lv == "true" || lv == "1",
        "maskingbrush/enabled" => spec.dual_shape_enabled = lv == "true" || lv == "1",
        "maskingbrush/compositeop" => {
            spec.dual_shape_blend_mode = if lv.contains("multiply") || lv.contains("subtract") || lv.contains("mask") || lv.contains("alphadarken") {
                "mask".to_string()
            } else {
                "combine".to_string()
            };
        }
        "maskingbrush/mastersize" => if let Ok(v) = val.parse::<f32>() { spec.dual_shape_scale = v.clamp(0.2, 1.5); },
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
        _ => {}
    }
}

fn map_paintop_to_engine(paintop: &str, name: &str, spec: &KritaDynamicsSpec) -> (String, String) {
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
    if op.contains("ink") || nm.contains("g-pen") || nm.contains("gpen") || nm.contains("nanquim") {
        return ("INK_GPEN".to_string(), "PEN".to_string());
    }
    if nm.contains("charcoal") || nm.contains("carvao") {
        return ("CHARCOAL_SOFT".to_string(), "PENCIL".to_string());
    }
    ("PIXEL_ROUND_SIZE".to_string(), "BRUSH".to_string())
}

fn extract_alpha_tip_mask(bytes: &[u8], lower_name: &str) -> Option<(u32, u32, Vec<u8>)> {
    if lower_name.ends_with(".gbr") || is_gimp_gbr_header(bytes) {
        let p = parse_gbr_bytes(bytes, lower_name).ok()?;
        return Some((p.tip_rgba_width, p.tip_rgba_height, p.tip_alpha_bytes));
    }
    if bytes.starts_with(&PNG_SIG) {
        let img = image::load_from_memory(bytes).ok()?.to_rgba8();
        let w = img.width().min(64);
        let h = img.height().min(64);
        let resized = image::imageops::resize(&img, w, h, image::imageops::FilterType::Triangle);
        let alpha: Vec<u8> = resized
            .pixels()
            .map(|px| {
                let lum = ((px[0] as u32 * 77 + px[1] as u32 * 150 + px[2] as u32 * 29) >> 8) as u8;
                if px[3] < 245 { px[3] } else { 255u8.saturating_sub(lum) }
            })
            .collect();
        return Some((w, h, alpha));
    }
    None
}

fn parse_gbr_bytes(bytes: &[u8], file_name: &str) -> Result<ParsedKritaBrushDto, KritaEngineError> {
    if bytes.len() < 28 || &bytes[20..24] != b"GIMP" {
        return Err(KritaEngineError::UnsupportedFormat);
    }
    let hdr_size = u32::from_be_bytes([bytes[0], bytes[1], bytes[2], bytes[3]]) as usize;
    let width = u32::from_be_bytes([bytes[8], bytes[9], bytes[10], bytes[11]]).clamp(1, 512);
    let height = u32::from_be_bytes([bytes[12], bytes[13], bytes[14], bytes[15]]).clamp(1, 512);
    let bpp = u32::from_be_bytes([bytes[16], bytes[17], bytes[18], bytes[19]]).clamp(1, 4);
    let spacing = u32::from_be_bytes([bytes[24], bytes[25], bytes[26], bytes[27]]) as f32 / 100.0;
    let name_slice = &bytes[28..hdr_size.min(bytes.len())];
    let name_raw = String::from_utf8_lossy(name_slice);
    let name = name_raw.trim_end_matches('\0').trim();
    let final_name = if name.is_empty() { file_name.to_string() } else { name.to_string() };

    let pix_start = hdr_size.min(bytes.len());
    let pix = &bytes[pix_start..];
    let count = (width * height) as usize;
    let mut alpha = Vec::with_capacity(count);
    for i in 0..count {
        let a = match bpp {
            1 => pix.get(i).copied().unwrap_or(0),
            4 => pix.get(i * 4 + 3).copied().unwrap_or(0),
            _ => pix.get(i * bpp as usize).copied().unwrap_or(0),
        };
        alpha.push(a);
    }

    let dyn_spec = KritaDynamicsSpec {
        engine_kind: "BRISTLE_DRY".to_string(),
        default_size: (width.max(height) as f32).clamp(8.0, 96.0),
        spacing: spacing.clamp(0.04, 1.0),
        shape_kind: "predefined".to_string(),
        ..KritaDynamicsSpec::default()
    };

    Ok(ParsedKritaBrushDto {
        name: final_name,
        paintop_id: "gbr_tip".to_string(),
        tool_type: "BRUSH".to_string(),
        tip_file_ref: Some(file_name.to_string()),
        tip_rgba_width: width,
        tip_rgba_height: height,
        tip_alpha_bytes: alpha,
        dynamics: dyn_spec,
    })
}

fn parse_gih_bytes(bytes: &[u8], file_name: &str) -> Result<ParsedKritaBrushDto, KritaEngineError> {
    let text = String::from_utf8_lossy(bytes);
    let Some(gbr_pos) = bytes.windows(4).position(|w| w == b"GIMP") else {
        return Err(KritaEngineError::UnsupportedFormat);
    };
    if gbr_pos < 20 {
        return Err(KritaEngineError::UnsupportedFormat);
    }
    let mut dto = parse_gbr_bytes(&bytes[gbr_pos - 20..], file_name)?;
    if let Some(first_line) = text.lines().next() {
        let clean = first_line.trim();
        if !clean.is_empty() && clean.len() < 80 {
            dto.name = clean.to_string();
        }
    }
    dto.paintop_id = "gih_hose".to_string();
    dto.dynamics.angular_jitter = 0.25;
    Ok(dto)
}

fn parse_pat_bytes(bytes: &[u8], file_name: &str) -> Result<ParsedKritaBrushDto, KritaEngineError> {
    if bytes.len() < 24 || &bytes[20..24] != b"GPAT" {
        return Err(KritaEngineError::UnsupportedFormat);
    }
    let hdr_size = u32::from_be_bytes([bytes[0], bytes[1], bytes[2], bytes[3]]) as usize;
    let width = u32::from_be_bytes([bytes[8], bytes[9], bytes[10], bytes[11]]).clamp(1, 256);
    let height = u32::from_be_bytes([bytes[12], bytes[13], bytes[14], bytes[15]]).clamp(1, 256);
    let name_slice = &bytes[24..hdr_size.min(bytes.len())];
    let name = String::from_utf8_lossy(name_slice).trim_end_matches('\0').trim().to_string();
    let final_name = if name.is_empty() { file_name.to_string() } else { name };
    let pix = &bytes[hdr_size.min(bytes.len())..];
    let count = (width * height) as usize;
    let mut alpha = Vec::with_capacity(count);
    for i in 0..count {
        alpha.push(pix.get(i).copied().unwrap_or(180));
    }
    Ok(ParsedKritaBrushDto {
        name: final_name,
        paintop_id: "pat_texture".to_string(),
        tool_type: "BRUSH".to_string(),
        tip_file_ref: Some(file_name.to_string()),
        tip_rgba_width: width,
        tip_rgba_height: height,
        tip_alpha_bytes: alpha,
        dynamics: KritaDynamicsSpec {
            engine_kind: "CHALK_GRAINY".to_string(),
            grain_amount: 0.65,
            shape_kind: "predefined".to_string(),
            ..KritaDynamicsSpec::default()
        },
    })
}

fn parse_png_tip_as_preset(bytes: &[u8], file_name: &str) -> Result<ParsedKritaBrushDto, KritaEngineError> {
    let (w, h, alpha) = extract_alpha_tip_mask(bytes, "tip.png").ok_or(KritaEngineError::UnsupportedFormat)?;
    let name = file_name.rsplit('.').nth(1).unwrap_or(file_name).replace('_', " ");
    Ok(ParsedKritaBrushDto {
        name,
        paintop_id: "png_tip".to_string(),
        tool_type: "BRUSH".to_string(),
        tip_file_ref: Some(file_name.to_string()),
        tip_rgba_width: w,
        tip_rgba_height: h,
        tip_alpha_bytes: alpha,
        dynamics: KritaDynamicsSpec {
            shape_kind: "predefined".to_string(),
            ..KritaDynamicsSpec::default()
        },
    })
}

/// Stamps Krita brush dabs directly onto an ARGB8888 2D Canvas pixel buffer at 60/120 FPS.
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
) {
    if width == 0 || height == 0 || target_argb.len() != width * height || points_xyp.is_empty() {
        return;
    }
    let base_a = ((base_color_argb >> 24) & 0xFF) as f32 / 255.0 * flow.clamp(0.05, 1.0);
    let base_r = ((base_color_argb >> 16) & 0xFF) as f32;
    let base_g = ((base_color_argb >> 8) & 0xFF) as f32;
    let base_b = (base_color_argb & 0xFF) as f32;
    let step = (brush_size * spacing.clamp(0.04, 0.85) * 0.45).max(1.0);

    let stamp_dab = |buf: &mut [u32], cx: f32, cy: f32, radius: f32| {
        let min_x = (cx - radius - 1.0).floor().max(0.0) as usize;
        let max_x = (cx + radius + 1.0).ceil().min((width - 1) as f32) as usize;
        let min_y = (cy - radius - 1.0).floor().max(0.0) as usize;
        let max_y = (cy + radius + 1.0).ceil().min((height - 1) as f32) as usize;
        let inv_r = 1.0 / radius.max(0.5);

        for py in min_y..=max_y {
            let dy = (py as f32 + 0.5) - cy;
            let row = py * width;
            for px in min_x..=max_x {
                let dx = (px as f32 + 0.5) - cx;
                let norm_d = (dx * dx + dy * dy).sqrt() * inv_r;
                if norm_d > 1.0 {
                    continue;
                }
                let mask_cov = if let Some((mask, mw, mh)) = tip_mask {
                    let u = ((dx * inv_r * 0.5 + 0.5).clamp(0.0, 0.999) * mw as f32) as usize;
                    let v = ((dy * inv_r * 0.5 + 0.5).clamp(0.0, 0.999) * mh as f32) as usize;
                    mask.get(v * mw + u).copied().unwrap_or(0) as f32 / 255.0
                } else {
                    let falloff = ((1.0 - norm_d) / (1.0 - hardness.clamp(0.05, 0.99))).clamp(0.0, 1.0);
                    falloff * falloff * (3.0 - 2.0 * falloff)
                };
                let src_a = (base_a * mask_cov).clamp(0.0, 1.0);
                if src_a <= 0.002 {
                    continue;
                }
                let dst = buf[row + px];
                let dst_a = ((dst >> 24) & 0xFF) as f32 / 255.0;
                let dst_r = ((dst >> 16) & 0xFF) as f32;
                let dst_g = ((dst >> 8) & 0xFF) as f32;
                let dst_b = (dst & 0xFF) as f32;

                let out_a = (src_a + dst_a * (1.0 - src_a)).clamp(0.0, 1.0);
                let inv_out = if out_a > 1e-4 { 1.0 / out_a } else { 0.0 };
                let out_r = ((base_r * src_a + dst_r * dst_a * (1.0 - src_a)) * inv_out).clamp(0.0, 255.0) as u32;
                let out_g = ((base_g * src_a + dst_g * dst_a * (1.0 - src_a)) * inv_out).clamp(0.0, 255.0) as u32;
                let out_b = ((base_b * src_a + dst_b * dst_a * (1.0 - src_a)) * inv_out).clamp(0.0, 255.0) as u32;
                buf[row + px] = (((out_a * 255.0).round() as u32).min(255) << 24) | (out_r << 16) | (out_g << 8) | out_b;
            }
        }
    };

    if points_xyp.len() == 1 {
        let p = points_xyp[0];
        stamp_dab(target_argb, p[0], p[1], (brush_size * p[2] * 0.5).max(0.8));
        return;
    }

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
                let sp = p0 + (p1 - p0) * t;
                stamp_dab(target_argb, sx, sy, (brush_size * sp * 0.5).max(0.8));
                accum = 0.0;
            } else {
                accum += seg_len - walked;
                walked = seg_len;
            }
        }
    }
}
