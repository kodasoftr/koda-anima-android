use std::io::Cursor;

pub struct DecodedTexture {
    pub argb_pixels: Vec<u32>,
    pub width: u32,
    pub height: u32,
    pub has_alpha: bool,
}

/// Decodes TIFF/TIF (including LZW, PackBits, Deflate & 16-bit), DDS, TGA, BMP, HDR, PNG, JPEG, and WEBP
/// into an Android-ready packed ARGB8888 pixel array.
pub fn decode_universal_to_argb8(bytes: &[u8], ext_hint: &str) -> Option<DecodedTexture> {
    if bytes.is_empty() {
        return None;
    }
    let lower = ext_hint.to_ascii_lowercase();
    if lower == "dds" || bytes.starts_with(b"DDS ") {
        if let Some(dds_res) = decode_dds_to_argb8(bytes) {
            return Some(dds_res);
        }
    }
    if lower == "tif"
        || lower == "tiff"
        || bytes.starts_with(b"II*\0")
        || bytes.starts_with(b"MM\0*")
    {
        if let Some(tif_res) = decode_tiff_to_argb8(bytes) {
            return Some(tif_res);
        }
    }
    let dyn_img = image::load_from_memory(bytes).ok()?;
    let rgba = dyn_img.to_rgba8();
    let (w, h) = rgba.dimensions();
    let raw = rgba.into_raw();
    let mut argb = Vec::with_capacity((w * h) as usize);
    let mut has_alpha = false;
    for px in raw.chunks_exact(4) {
        let a = px[3] as u32;
        if a < 255 {
            has_alpha = true;
        }
        argb.push((a << 24) | ((px[0] as u32) << 16) | ((px[1] as u32) << 8) | (px[2] as u32));
    }
    Some(DecodedTexture {
        argb_pixels: argb,
        width: w,
        height: h,
        has_alpha,
    })
}

fn decode_tiff_to_argb8(bytes: &[u8]) -> Option<DecodedTexture> {
    let mut dec = tiff::decoder::Decoder::new(Cursor::new(bytes)).ok()?;
    let (w, h) = dec.dimensions().ok()?;
    let img = dec.read_image().ok()?;
    let total = (w as usize) * (h as usize);
    let mut argb = Vec::with_capacity(total);
    let mut has_alpha = false;

    match img {
        tiff::decoder::DecodingResult::U8(v) => {
            if total == 0 || v.is_empty() {
                return None;
            }
            let channels = (v.len() / total).max(1);
            for chunk in v.chunks_exact(channels).take(total) {
                let (r, g, b, a) = match channels {
                    1 => (chunk[0], chunk[0], chunk[0], 255),
                    2 => (chunk[0], chunk[0], chunk[0], chunk[1]),
                    3 => (chunk[0], chunk[1], chunk[2], 255),
                    _ => (chunk[0], chunk[1], chunk[2], chunk[3]),
                };
                if a < 255 {
                    has_alpha = true;
                }
                argb.push(
                    ((a as u32) << 24) | ((r as u32) << 16) | ((g as u32) << 8) | (b as u32),
                );
            }
        }
        tiff::decoder::DecodingResult::U16(v) => {
            if total == 0 || v.is_empty() {
                return None;
            }
            let channels = (v.len() / total).max(1);
            for chunk in v.chunks_exact(channels).take(total) {
                let r = (chunk.first().copied().unwrap_or(0) >> 8) as u8;
                let g = (chunk.get(1 % channels).copied().unwrap_or(0) >> 8) as u8;
                let b = (chunk.get(2 % channels).copied().unwrap_or(0) >> 8) as u8;
                let a = if channels >= 4 {
                    (chunk.get(3).copied().unwrap_or(0xFFFF) >> 8) as u8
                } else if channels == 2 {
                    (chunk.get(1).copied().unwrap_or(0xFFFF) >> 8) as u8
                } else {
                    255
                };
                if a < 255 {
                    has_alpha = true;
                }
                argb.push(
                    ((a as u32) << 24) | ((r as u32) << 16) | ((g as u32) << 8) | (b as u32),
                );
            }
        }
        _ => return None,
    }
    Some(DecodedTexture {
        argb_pixels: argb,
        width: w,
        height: h,
        has_alpha,
    })
}

fn decode_dds_to_argb8(bytes: &[u8]) -> Option<DecodedTexture> {
    let dds = ddsfile::Dds::read(Cursor::new(bytes)).ok()?;
    let w = dds.get_width();
    let h = dds.get_height();
    let data = dds.get_data(0).ok()?;
    let total = (w * h) as usize;
    if data.len() < total * 4 {
        return None;
    }
    let mut argb = Vec::with_capacity(total);
    let mut has_alpha = false;
    for px in data.chunks_exact(4).take(total) {
        let a = px[3] as u32;
        if a < 255 {
            has_alpha = true;
        }
        argb.push((a << 24) | ((px[0] as u32) << 16) | ((px[1] as u32) << 8) | (px[2] as u32));
    }
    Some(DecodedTexture {
        argb_pixels: argb,
        width: w,
        height: h,
        has_alpha,
    })
}
