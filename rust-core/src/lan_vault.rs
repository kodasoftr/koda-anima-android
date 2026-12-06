use serde::{Deserialize, Serialize};
use std::io::{Cursor, Read, Write};
use zip::write::SimpleFileOptions;
use zip::{CompressionMethod, ZipArchive, ZipWriter};

#[derive(Debug, Clone, Serialize, Deserialize)]
struct VaultMeta {
    format: String,
    version: u32,
    payload_bytes: usize,
}

/// Compresses a LAN recovery vault JSON journal into an encrypted-extension/hidden ZIP archive
/// stored internally by Kodanima LAN so peer offline edits survive abrupt disconnects or app restarts.
pub fn compress_lan_vault_zip(json_str: &str) -> Result<Vec<u8>, String> {
    if json_str.is_empty() {
        return Err("Empty vault payload".to_string());
    }
    let meta = VaultMeta {
        format: "kodanima-lan-vault".to_string(),
        version: 1,
        payload_bytes: json_str.len(),
    };
    let meta_json = serde_json::to_string(&meta).map_err(|e| e.to_string())?;

    let mut out_buf: Vec<u8> = Vec::with_capacity((json_str.len() / 2).max(256));
    {
        let cursor = Cursor::new(&mut out_buf);
        let mut writer = ZipWriter::new(cursor);
        let options = SimpleFileOptions::default()
            .compression_method(CompressionMethod::Deflated)
            .compression_level(Some(9));

        writer
            .start_file("journal.json", options)
            .map_err(|e| e.to_string())?;
        writer
            .write_all(json_str.as_bytes())
            .map_err(|e| e.to_string())?;

        writer
            .start_file("meta.json", options)
            .map_err(|e| e.to_string())?;
        writer
            .write_all(meta_json.as_bytes())
            .map_err(|e| e.to_string())?;

        writer.finish().map_err(|e| e.to_string())?;
    }
    Ok(out_buf)
}

/// Decompresses a ZIP recovery vault produced by `compress_lan_vault_zip` back into the JSON journal string.
pub fn decompress_lan_vault_zip(zip_bytes: &[u8]) -> Result<String, String> {
    if zip_bytes.len() < 4 {
        return Err("Vault ZIP too short".to_string());
    }
    let cursor = Cursor::new(zip_bytes);
    let mut archive = ZipArchive::new(cursor).map_err(|e| e.to_string())?;
    let mut file = archive.by_name("journal.json").map_err(|e| e.to_string())?;
    let mut out = String::with_capacity(file.size().min(16 * 1024 * 1024) as usize);
    file.read_to_string(&mut out).map_err(|e| e.to_string())?;
    if out.trim().is_empty() {
        return Err("Empty journal in vault".to_string());
    }
    Ok(out)
}
