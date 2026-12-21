//! Per-profile `KeymapManager` in Rust for Koda Anima 2D.
//!
//! Strictly isolates official reference shortcuts per studio mode:
//! - `TONY_MODE`: Alt+T Cutter, Alt+Q Contour, Alt+I Paint, Alt+R Repaint, Alt+U Unpaint, L Line/Colour Art, Shift+M Reset View
//! - `CLIP_MODE`: P Pen, B Brush, E Eraser, G Fill, I Eyedropper, M Marquee, W Auto Select, K Operation, Ctrl+D Deselect, Ctrl+Shift+I Invert
//! - `CLIP_NEO`: B Brush, E Eraser, L Lasso, G Bucket, T Text, Space Play/Pause
//! - `FLAX_NEO`: V/A/L/Q/P/B/R/O/K/I/E/T/M/N tools, F5/F6/F7 timeline keys, Ctrl+L Library, Enter Play

use serde::Serialize;

#[derive(Debug, Clone, Serialize)]
pub struct KeymapBinding {
    pub combo: &'static str,
    pub action_id: &'static str,
    pub kind: &'static str, // "tool" | "command" | "timeline" | "view"
    pub label: &'static str,
}

#[derive(Debug, Clone, Serialize)]
pub struct KeymapMatch {
    pub ok: bool,
    pub profile: &'static str,
    pub action_id: &'static str,
    pub kind: &'static str,
    pub label: &'static str,
}

fn norm_profile(profile_id: &str) -> &'static str {
    match profile_id.trim().to_ascii_uppercase().as_str() {
        "TONY_MODE" | "TONY" => "TONY_MODE",
        "CLIP_MODE" | "CLIP" => "CLIP_MODE",
        "CLIP_NEO" | "CLIP_NEX" | "NEO" => "CLIP_NEO",
        "FLAX_NEO" | "FLAX" => "FLAX_NEO",
        _ => "KODANIMA_MOD",
    }
}

pub fn keymap_catalog(profile_id: &str) -> &'static [KeymapBinding] {
    match norm_profile(profile_id) {
        "TONY_MODE" => &[
            KeymapBinding { combo: "ALT+T", action_id: "cutter", kind: "tool", label: "Cutter" },
            KeymapBinding { combo: "ALT+Q", action_id: "contour", kind: "tool", label: "Contour Editor" },
            KeymapBinding { combo: "ALT+I", action_id: "paint", kind: "tool", label: "Paint" },
            KeymapBinding { combo: "ALT+R", action_id: "paint_mode_repaint", kind: "command", label: "Repaint Mode" },
            KeymapBinding { combo: "ALT+U", action_id: "paint_mode_unpaint", kind: "command", label: "Unpaint Mode" },
            KeymapBinding { combo: "L", action_id: "toggle_art_layer", kind: "view", label: "Line/Colour Art" },
            KeymapBinding { combo: "SHIFT+M", action_id: "reset_view", kind: "view", label: "Reset View" },
            KeymapBinding { combo: "B", action_id: "brush", kind: "tool", label: "Brush" },
            KeymapBinding { combo: "E", action_id: "eraser", kind: "tool", label: "Eraser" },
            KeymapBinding { combo: "I", action_id: "dropper", kind: "tool", label: "Dropper" },
            KeymapBinding { combo: "SPACE", action_id: "play_pause", kind: "timeline", label: "Play/Pause" },
        ],
        "CLIP_MODE" => &[
            KeymapBinding { combo: "K", action_id: "operation", kind: "tool", label: "Operation" },
            KeymapBinding { combo: "M", action_id: "lasso", kind: "tool", label: "Selection Area" },
            KeymapBinding { combo: "W", action_id: "wand", kind: "tool", label: "Auto Select" },
            KeymapBinding { combo: "I", action_id: "eyedropper", kind: "tool", label: "Eyedropper" },
            KeymapBinding { combo: "P", action_id: "pen", kind: "tool", label: "Pen" },
            KeymapBinding { combo: "B", action_id: "brush", kind: "tool", label: "Brush" },
            KeymapBinding { combo: "E", action_id: "eraser", kind: "tool", label: "Eraser" },
            KeymapBinding { combo: "G", action_id: "fill", kind: "tool", label: "Fill" },
            KeymapBinding { combo: "T", action_id: "text", kind: "tool", label: "Text" },
            KeymapBinding { combo: "CTRL+D", action_id: "deselect", kind: "command", label: "Deselect" },
            KeymapBinding { combo: "CTRL+SHIFT+I", action_id: "invert_selection", kind: "command", label: "Invert Selection" },
            KeymapBinding { combo: "CTRL+Z", action_id: "undo", kind: "command", label: "Undo" },
            KeymapBinding { combo: "CTRL+Y", action_id: "redo", kind: "command", label: "Redo" },
        ],
        "CLIP_NEO" => &[
            KeymapBinding { combo: "B", action_id: "brush", kind: "tool", label: "Pincel" },
            KeymapBinding { combo: "E", action_id: "eraser", kind: "tool", label: "Borracha" },
            KeymapBinding { combo: "L", action_id: "lasso", kind: "tool", label: "Laço" },
            KeymapBinding { combo: "G", action_id: "bucket", kind: "tool", label: "Balde" },
            KeymapBinding { combo: "T", action_id: "text", kind: "tool", label: "Texto" },
            KeymapBinding { combo: "SPACE", action_id: "play_pause", kind: "timeline", label: "Play/Pause" },
            KeymapBinding { combo: "CTRL+Z", action_id: "undo", kind: "command", label: "Desfazer" },
            KeymapBinding { combo: "CTRL+Y", action_id: "redo", kind: "command", label: "Refazer" },
        ],
        "FLAX_NEO" => &[
            KeymapBinding { combo: "V", action_id: "selection", kind: "tool", label: "Selection (V)" },
            KeymapBinding { combo: "A", action_id: "subselection", kind: "tool", label: "Subselection (A)" },
            KeymapBinding { combo: "L", action_id: "lasso", kind: "tool", label: "Lasso (L)" },
            KeymapBinding { combo: "Q", action_id: "free_transform", kind: "tool", label: "Free Transform (Q)" },
            KeymapBinding { combo: "P", action_id: "pen", kind: "tool", label: "Pen (P)" },
            KeymapBinding { combo: "B", action_id: "brush", kind: "tool", label: "Brush (B)" },
            KeymapBinding { combo: "R", action_id: "rectangle", kind: "tool", label: "Rectangle (R)" },
            KeymapBinding { combo: "O", action_id: "oval", kind: "tool", label: "Oval (O)" },
            KeymapBinding { combo: "K", action_id: "paint_bucket", kind: "tool", label: "Paint Bucket (K)" },
            KeymapBinding { combo: "I", action_id: "eyedropper", kind: "tool", label: "Eyedropper (I)" },
            KeymapBinding { combo: "E", action_id: "eraser", kind: "tool", label: "Eraser (E)" },
            KeymapBinding { combo: "T", action_id: "text", kind: "tool", label: "Text (T)" },
            KeymapBinding { combo: "M", action_id: "bone", kind: "tool", label: "Bone (M)" },
            KeymapBinding { combo: "N", action_id: "line", kind: "tool", label: "Line (N)" },
            KeymapBinding { combo: "F5", action_id: "extend_frame", kind: "timeline", label: "Insert Frame (F5)" },
            KeymapBinding { combo: "F6", action_id: "insert_keyframe", kind: "timeline", label: "Insert Keyframe (F6)" },
            KeymapBinding { combo: "F7", action_id: "insert_blank_keyframe", kind: "timeline", label: "Insert Blank Keyframe (F7)" },
            KeymapBinding { combo: "CTRL+L", action_id: "toggle_library", kind: "view", label: "Library (Ctrl+L)" },
            KeymapBinding { combo: "ENTER", action_id: "play_pause", kind: "timeline", label: "Play/Pause" },
        ],
        _ => &[
            KeymapBinding { combo: "P", action_id: "pen", kind: "tool", label: "Caneta" },
            KeymapBinding { combo: "B", action_id: "brush", kind: "tool", label: "Pincel" },
            KeymapBinding { combo: "E", action_id: "eraser", kind: "tool", label: "Borracha" },
            KeymapBinding { combo: "G", action_id: "bucket", kind: "tool", label: "Balde" },
            KeymapBinding { combo: "L", action_id: "lasso", kind: "tool", label: "Laço" },
            KeymapBinding { combo: "CTRL+Z", action_id: "undo", kind: "command", label: "Desfazer" },
            KeymapBinding { combo: "CTRL+Y", action_id: "redo", kind: "command", label: "Refazer" },
        ],
    }
}

pub fn resolve_keymap_action_json(profile_id: &str, key_combo: &str) -> String {
    let profile = norm_profile(profile_id);
    let needle = key_combo.trim().to_ascii_uppercase().replace(' ', "");
    let matched = keymap_catalog(profile)
        .iter()
        .find(|b| b.combo == needle);
    let out = match matched {
        Some(b) => KeymapMatch {
            ok: true,
            profile,
            action_id: b.action_id,
            kind: b.kind,
            label: b.label,
        },
        None => KeymapMatch {
            ok: false,
            profile,
            action_id: "",
            kind: "",
            label: "",
        },
    };
    serde_json::to_string(&out).unwrap_or_else(|_| "{\"ok\":false}".to_string())
}

pub fn keymap_catalog_json(profile_id: &str) -> String {
    serde_json::to_string(keymap_catalog(profile_id)).unwrap_or_else(|_| "[]".to_string())
}
