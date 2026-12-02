use serde::{Deserialize, Serialize};
use std::collections::HashSet;
use std::fs;
use std::io::{Cursor, Read};
use std::path::{Component, Path, PathBuf};
use zip::ZipArchive;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ExtractedSceneManifest {
    pub primary_mesh_rel_path: String,
    pub primary_mesh_abs_path: String,
    pub mesh_files: Vec<String>,
    pub material_files: Vec<String>,
    pub texture_files: Vec<String>,
    pub extracted_count: usize,
    pub warnings: Vec<String>,
}

#[derive(Debug, Clone)]
pub enum BatchArchiveError {
    EmptyInput,
    UnsupportedArchiveFormat(String),
    IoError(String),
    CorruptArchive(String),
    NoSupportedMeshFound,
}

impl std::fmt::Display for BatchArchiveError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            BatchArchiveError::EmptyInput => write!(f, "Archive byte stream is empty"),
            BatchArchiveError::UnsupportedArchiveFormat(ext) => write!(f, "Unsupported archive format: {}", ext),
            BatchArchiveError::IoError(msg) => write!(f, "I/O error: {}", msg),
            BatchArchiveError::CorruptArchive(msg) => write!(f, "Corrupt archive: {}", msg),
            BatchArchiveError::NoSupportedMeshFound => write!(f, "No 3D mesh (.glb/.gltf/.fbx/.obj/.3ds/.max/.ply/.stl) found in archive"),
        }
    }
}

impl std::error::Error for BatchArchiveError {}

const MESH_EXT_PRIORITY: &[&str] = &["glb", "gltf", "fbx", "obj", "3ds", "max", "ply", "stl"];
const TEXTURE_EXTS: &[&str] = &["png", "jpg", "jpeg", "webp", "tif", "tiff", "tga", "dds", "bmp", "hdr"];

/// Sanitizes an archive entry path against Zip-Slip directory traversal (`../`) and Windows separators.
pub fn sanitize_archive_rel_path(raw: &str) -> Option<PathBuf> {
    let replaced = raw.trim().replace('\\', "/");
    let mut clean = PathBuf::new();
    for comp in Path::new(&replaced).components() {
        match comp {
            Component::Normal(seg) => {
                let s = seg.to_string_lossy();
                if !s.starts_with('.') || s.len() > 2 {
                    clean.push(seg);
                }
            }
            Component::CurDir => {}
            Component::ParentDir | Component::RootDir | Component::Prefix(_) => return None,
        }
    }
    if clean.as_os_str().is_empty() {
        None
    } else {
        Some(clean)
    }
}

pub fn is_zip_magic(bytes: &[u8]) -> bool {
    bytes.len() >= 4 && bytes[0] == 0x50 && bytes[1] == 0x4B
}

pub fn is_rar_magic(bytes: &[u8]) -> bool {
    bytes.len() >= 7
        && bytes[0] == 0x52
        && bytes[1] == 0x61
        && bytes[2] == 0x72
        && bytes[3] == 0x21
        && bytes[4] == 0x1A
        && bytes[5] == 0x07
}

/// Extracts a `.zip` or `.rar` 3D bundle safely into `dest_dir`, scans subdirectories recursively,
/// rebuilds material/texture index lists, and selects the primary 3D scene mesh.
pub fn extract_archive_package_to_dir(
    archive_bytes: &[u8],
    ext_hint: &str,
    dest_dir: &Path,
) -> Result<ExtractedSceneManifest, BatchArchiveError> {
    if archive_bytes.is_empty() {
        return Err(BatchArchiveError::EmptyInput);
    }
    fs::create_dir_all(dest_dir).map_err(|e| BatchArchiveError::IoError(e.to_string()))?;

    let mut warnings = Vec::new();
    let lower_ext = ext_hint.trim().trim_start_matches('.').to_ascii_lowercase();

    if lower_ext == "zip" || is_zip_magic(archive_bytes) {
        extract_zip_entries(archive_bytes, dest_dir, &mut warnings)?;
    } else if lower_ext == "rar" || is_rar_magic(archive_bytes) {
        extract_rar_entries(archive_bytes, dest_dir, &mut warnings)?;
    } else {
        return Err(BatchArchiveError::UnsupportedArchiveFormat(lower_ext));
    }

    scan_extracted_directory(dest_dir, warnings)
}

fn extract_zip_entries(
    bytes: &[u8],
    dest_dir: &Path,
    warnings: &mut Vec<String>,
) -> Result<(), BatchArchiveError> {
    let cursor = Cursor::new(bytes);
    let mut archive = ZipArchive::new(cursor).map_err(|e| BatchArchiveError::CorruptArchive(e.to_string()))?;
    for i in 0..archive.len() {
        let mut file = match archive.by_index(i) {
            Ok(f) => f,
            Err(e) => {
                warnings.push(format!("Skipped unreadable zip entry #{}: {}", i, e));
                continue;
            }
        };
        if file.is_dir() {
            continue;
        }
        let Some(rel) = sanitize_archive_rel_path(file.name()) else {
            warnings.push(format!("Blocked unsafe path in archive: {}", file.name()));
            continue;
        };
        let out_path = dest_dir.join(&rel);
        if let Some(parent) = out_path.parent() {
            let _ = fs::create_dir_all(parent);
        }
        let mut buf = Vec::with_capacity(file.size().min(16 * 1024 * 1024) as usize);
        if let Err(e) = file.read_to_end(&mut buf) {
            warnings.push(format!("Failed reading {}: {}", file.name(), e));
            continue;
        }
        if let Err(e) = fs::write(&out_path, &buf) {
            warnings.push(format!("Failed writing {}: {}", out_path.display(), e));
        }
    }
    Ok(())
}

fn extract_rar_entries(
    bytes: &[u8],
    dest_dir: &Path,
    warnings: &mut Vec<String>,
) -> Result<(), BatchArchiveError> {
    let temp_rar = dest_dir.join(".tmp_source_pkg.rar");
    fs::write(&temp_rar, bytes).map_err(|e| BatchArchiveError::IoError(e.to_string()))?;

    let unrar_res = unrar::Archive::new(&temp_rar).open_for_processing();
    let mut extracted_any = false;
    match unrar_res {
        Ok(mut open_arch) => {
            while let Ok(Some(header)) = open_arch.read_header() {
                let raw_name = header.entry().filename.to_string_lossy().into_owned();
                let is_file = header.entry().is_file();
                if is_file {
                    if let Some(rel) = sanitize_archive_rel_path(&raw_name) {
                        match header.read() {
                            Ok((payload, next)) => {
                                let out_path = dest_dir.join(&rel);
                                if let Some(parent) = out_path.parent() {
                                    let _ = fs::create_dir_all(parent);
                                }
                                if fs::write(&out_path, &payload).is_ok() {
                                    extracted_any = true;
                                }
                                open_arch = next;
                            }
                            Err(e) => {
                                warnings.push(format!("RAR entry {} failed: {:?}", raw_name, e));
                                break;
                            }
                        }
                    } else if let Ok(next) = header.skip() {
                        open_arch = next;
                    } else {
                        break;
                    }
                } else if let Ok(next) = header.skip() {
                    open_arch = next;
                } else {
                    break;
                }
            }
        }
        Err(e) => {
            warnings.push(format!("unrar processing fallback activated: {:?}", e));
        }
    }
    let _ = fs::remove_file(&temp_rar);

    if !extracted_any {
        extract_rar4_stored_fallback(bytes, dest_dir)?;
    }
    Ok(())
}

fn read_u16_le(bytes: &[u8], off: usize) -> Option<u16> {
    let s = bytes.get(off..off.checked_add(2)?)?;
    Some(u16::from_le_bytes([s[0], s[1]]))
}

fn read_u32_le(bytes: &[u8], off: usize) -> Option<u32> {
    let s = bytes.get(off..off.checked_add(4)?)?;
    Some(u32::from_le_bytes([s[0], s[1], s[2], s[3]]))
}

fn extract_rar4_stored_fallback(bytes: &[u8], dest_dir: &Path) -> Result<(), BatchArchiveError> {
    if bytes.len() < 14 || !is_rar_magic(bytes) {
        return Err(BatchArchiveError::CorruptArchive("Invalid RAR header".to_string()));
    }
    let mut pos = 7usize;
    let mut count = 0usize;
    while pos + 7 <= bytes.len() {
        let Some(&head_type) = bytes.get(pos + 2) else { break };
        let Some(flags_u16) = read_u16_le(bytes, pos + 3) else { break };
        let Some(head_u16) = read_u16_le(bytes, pos + 5) else { break };
        let flags = flags_u16 as usize;
        let head_size = (head_u16 as usize).max(7);
        if pos.saturating_add(head_size) > bytes.len() {
            break;
        }
        if head_type == 0x74 && pos + 32 <= bytes.len() {
            let pack_len = read_u32_le(bytes, pos + 7).unwrap_or(0) as usize;
            let method = bytes.get(pos + 25).copied().unwrap_or(0);
            let name_size = (read_u16_le(bytes, pos + 26).unwrap_or(0) as usize).min(512);
            let name_offset = pos + if (flags & 0x0100) != 0 { 40 } else { 32 };
            let data_start = pos + head_size;
            let safe_len = pack_len.min(bytes.len().saturating_sub(data_start));
            if method == 0x30 && safe_len > 0 {
                if let (Some(name_slice), Some(data_slice)) = (
                    bytes.get(name_offset..name_offset.saturating_add(name_size)),
                    bytes.get(data_start..data_start.saturating_add(safe_len)),
                ) {
                    if name_offset.saturating_add(name_size) <= data_start {
                        let raw_name = String::from_utf8_lossy(name_slice);
                        if let Some(rel) = sanitize_archive_rel_path(&raw_name) {
                            let out_path = dest_dir.join(rel);
                            if let Some(parent) = out_path.parent() {
                                let _ = fs::create_dir_all(parent);
                            }
                            let _ = fs::write(out_path, data_slice);
                            count += 1;
                        }
                    }
                }
            }
            pos = data_start.saturating_add(safe_len);
            continue;
        }
        let add_size = if (flags & 0x8000) != 0 {
            read_u32_le(bytes, pos + 7).unwrap_or(0) as usize
        } else {
            0
        };
        pos = pos.saturating_add(head_size).saturating_add(add_size);
    }
    if count == 0 {
        return Err(BatchArchiveError::CorruptArchive("No readable files extracted from RAR".to_string()));
    }
    Ok(())
}

pub fn scan_extracted_directory(
    root: &Path,
    warnings: Vec<String>,
) -> Result<ExtractedSceneManifest, BatchArchiveError> {
    let mut all_files = Vec::new();
    collect_files_recursive(root, root, &mut all_files);

    let mut mesh_files = Vec::new();
    let mut material_files = Vec::new();
    let mut texture_files = Vec::new();
    let mut seen = HashSet::new();

    for (rel, _) in &all_files {
        if !seen.insert(rel.clone()) {
            continue;
        }
        let ext = Path::new(rel)
            .extension()
            .and_then(|s| s.to_str())
            .unwrap_or("")
            .to_ascii_lowercase();
        if MESH_EXT_PRIORITY.contains(&ext.as_str()) {
            mesh_files.push(rel.clone());
        } else if ext == "mtl" {
            material_files.push(rel.clone());
        } else if TEXTURE_EXTS.contains(&ext.as_str()) {
            texture_files.push(rel.clone());
        }
    }

    let primary_rel = MESH_EXT_PRIORITY
        .iter()
        .find_map(|target_ext| {
            mesh_files.iter().find(|rel| {
                Path::new(rel)
                    .extension()
                    .and_then(|s| s.to_str())
                    .map(|e| e.eq_ignore_ascii_case(target_ext))
                    .unwrap_or(false)
            })
        })
        .cloned()
        .ok_or(BatchArchiveError::NoSupportedMeshFound)?;

    let primary_abs = root.join(&primary_rel).to_string_lossy().into_owned();
    Ok(ExtractedSceneManifest {
        primary_mesh_rel_path: primary_rel,
        primary_mesh_abs_path: primary_abs,
        mesh_files,
        material_files,
        texture_files,
        extracted_count: all_files.len(),
        warnings,
    })
}

fn collect_files_recursive(base: &Path, cur: &Path, out: &mut Vec<(String, PathBuf)>) {
    let Ok(rd) = fs::read_dir(cur) else {
        return;
    };
    for entry in rd.flatten() {
        let p = entry.path();
        if p.is_dir() {
            collect_files_recursive(base, &p, out);
        } else if p.is_file() {
            let fname = p.file_name().and_then(|s| s.to_str()).unwrap_or("");
            if fname.starts_with('.') {
                continue;
            }
            if let Ok(rel) = p.strip_prefix(base) {
                let rel_str = rel.to_string_lossy().replace('\\', "/");
                out.push((rel_str, p));
            }
        }
    }
}
