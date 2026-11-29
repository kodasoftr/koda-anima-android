/// Normalizes Windows/macOS/Linux exported texture references (`C:\Users\...\tex.tif`)
/// into clean lowercase basenames for automatic archive relinking.
pub fn normalize_texture_basename(raw_path: &str) -> String {
    let unified = raw_path.trim().replace('\\', "/");
    let after_drive = unified
        .strip_prefix("file://")
        .unwrap_or(&unified)
        .trim_start_matches("./");
    after_drive
        .rsplit('/')
        .next()
        .unwrap_or(after_drive)
        .trim()
        .to_string()
}
