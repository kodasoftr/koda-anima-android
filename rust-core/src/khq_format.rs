use std::io::{Cursor, Read, Write};
use zip::write::SimpleFileOptions;
use zip::{CompressionMethod, ZipArchive, ZipWriter};

const MAX_MANIFEST_BYTES: usize = 16 * 1024 * 1024;
const MAX_PAGE_JSON_BYTES: usize = 32 * 1024 * 1024;
const MAX_FONT_BYTES: usize = 24 * 1024 * 1024;
const MAX_PAGES: usize = 2000;

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum KhqError {
    InvalidInput,
    ZipWriteFailed,
    ZipReadFailed,
    MissingManifest,
    SizeLimitExceeded,
}

#[inline]
fn sanitize_font_filename(raw: &str) -> String {
    let base = raw
        .rsplit(['/', '\\'])
        .next()
        .unwrap_or("font.ttf");
    let mut cleaned = String::with_capacity(base.len());
    for ch in base.chars() {
        if ch.is_ascii_alphanumeric() || ch == '.' || ch == '_' || ch == '-' {
            cleaned.push(ch);
        } else {
            cleaned.push('_');
        }
    }
    if cleaned.is_empty() || cleaned == "." || cleaned == ".." {
        "embedded_font.ttf".to_string()
    } else {
        cleaned
    }
}

/// Packs a Kodanima Manga/HQ project (`.khq` compressed ZIP container) containing:
/// - `manifest.json` (`projectType: "MANGA"`, metadata, presets, guides, font registry)
/// - `pages/page_0000/page.json` .. `pages/page_NNNN/page.json`
/// - `fonts/<font_file>` (optional embedded `.ttf`/`.otf`)
pub fn pack_khq_zip(
    manifest_json: &str,
    pages_json: &[String],
    fonts: &[(&str, &[u8])],
) -> Result<Vec<u8>, KhqError> {
    if manifest_json.is_empty() || manifest_json.len() > MAX_MANIFEST_BYTES {
        return Err(KhqError::InvalidInput);
    }
    if pages_json.len() > MAX_PAGES {
        return Err(KhqError::SizeLimitExceeded);
    }

    let cursor = Cursor::new(Vec::with_capacity(manifest_json.len() + 4096));
    let mut writer = ZipWriter::new(cursor);
    let options = SimpleFileOptions::default()
        .compression_method(CompressionMethod::Deflated)
        .compression_level(Some(6));

    writer
        .start_file("manifest.json", options)
        .map_err(|_| KhqError::ZipWriteFailed)?;
    writer
        .write_all(manifest_json.as_bytes())
        .map_err(|_| KhqError::ZipWriteFailed)?;

    for (idx, page_json) in pages_json.iter().enumerate() {
        if page_json.len() > MAX_PAGE_JSON_BYTES {
            return Err(KhqError::SizeLimitExceeded);
        }
        let path = format!("pages/page_{:04}/page.json", idx);
        writer
            .start_file(&path, options)
            .map_err(|_| KhqError::ZipWriteFailed)?;
        writer
            .write_all(page_json.as_bytes())
            .map_err(|_| KhqError::ZipWriteFailed)?;
    }

    for &(font_name, font_bytes) in fonts {
        if font_bytes.is_empty() || font_bytes.len() > MAX_FONT_BYTES {
            continue;
        }
        let safe_name = sanitize_font_filename(font_name);
        let path = format!("fonts/{}", safe_name);
        writer
            .start_file(&path, options)
            .map_err(|_| KhqError::ZipWriteFailed)?;
        writer
            .write_all(font_bytes)
            .map_err(|_| KhqError::ZipWriteFailed)?;
    }

    let finished = writer.finish().map_err(|_| KhqError::ZipWriteFailed)?;
    Ok(finished.into_inner())
}

#[derive(Debug, Clone)]
pub struct UnpackedKhqArchive {
    pub manifest_json: String,
    pub pages_json: Vec<String>,
    pub font_entries: Vec<(String, Vec<u8>)>,
}

/// Unpacks a `.khq` ZIP archive into `(manifest_json, sorted_pages_json)`.
pub fn unpack_khq_zip(zip_bytes: &[u8]) -> Result<(String, Vec<String>), KhqError> {
    let full = unpack_khq_zip_full(zip_bytes)?;
    Ok((full.manifest_json, full.pages_json))
}

/// Unpacks a `.khq` ZIP archive including optional embedded font binaries.
pub fn unpack_khq_zip_full(zip_bytes: &[u8]) -> Result<UnpackedKhqArchive, KhqError> {
    if zip_bytes.is_empty() {
        return Err(KhqError::InvalidInput);
    }
    let cursor = Cursor::new(zip_bytes);
    let mut archive = ZipArchive::new(cursor).map_err(|_| KhqError::ZipReadFailed)?;

    let mut manifest_json: Option<String> = None;
    let mut indexed_pages: Vec<(usize, String, String)> = Vec::new();
    let mut font_entries: Vec<(String, Vec<u8>)> = Vec::new();

    for i in 0..archive.len() {
        let mut entry = archive.by_index(i).map_err(|_| KhqError::ZipReadFailed)?;
        if entry.is_dir() {
            continue;
        }
        let name = entry.name().to_string();
        if name == "manifest.json" {
            let mut buf = Vec::new();
            let read_res = (&mut entry)
                .take((MAX_MANIFEST_BYTES + 1) as u64)
                .read_to_end(&mut buf);
            if read_res.is_err() || buf.len() > MAX_MANIFEST_BYTES {
                return Err(KhqError::SizeLimitExceeded);
            }
            manifest_json = String::from_utf8(buf).ok();
        } else if name.starts_with("pages/") && name.ends_with(".json") {
            let mut buf = Vec::new();
            let read_res = (&mut entry)
                .take((MAX_PAGE_JSON_BYTES + 1) as u64)
                .read_to_end(&mut buf);
            if read_res.is_err() || buf.len() > MAX_PAGE_JSON_BYTES {
                return Err(KhqError::SizeLimitExceeded);
            }
            if let Ok(page_str) = String::from_utf8(buf) {
                let order_idx = extract_page_order_hint(&name).unwrap_or(indexed_pages.len());
                indexed_pages.push((order_idx, name, page_str));
            }
        } else if name.starts_with("fonts/") {
            let mut buf = Vec::new();
            let read_res = (&mut entry)
                .take((MAX_FONT_BYTES + 1) as u64)
                .read_to_end(&mut buf);
            if read_res.is_ok() && !buf.is_empty() && buf.len() <= MAX_FONT_BYTES {
                let short_name = name.trim_start_matches("fonts/").to_string();
                font_entries.push((short_name, buf));
            }
        }
    }

    let manifest = manifest_json.ok_or(KhqError::MissingManifest)?;
    indexed_pages.sort_by(|a, b| a.0.cmp(&b.0).then_with(|| a.1.cmp(&b.1)));
    let pages_json = indexed_pages.into_iter().map(|(_, _, json)| json).collect();

    Ok(UnpackedKhqArchive {
        manifest_json: manifest,
        pages_json,
        font_entries,
    })
}

fn extract_page_order_hint(path: &str) -> Option<usize> {
    let seg = path.split('/').find(|s| s.starts_with("page_"))?;
    let digits = seg.trim_start_matches("page_");
    digits.parse::<usize>().ok()
}
