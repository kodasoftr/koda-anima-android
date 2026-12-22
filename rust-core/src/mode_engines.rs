//! Per-mode semantic engines & Koda Anima semantic theme token resolver in Rust.
//!
//! Strictly isolates mode behaviors so no mode leaks layout/mechanics into another:
//! - `resolve_theme_tokens`: derives high-contrast UI tokens from the active Koda Anima theme
//! - `TonyMode`: 4 Art Layers (`Overlay`, `Line Art`, `Colour Art`, `Underlay`), linked `Colour`
//!   swatches, Peg/Deformer/Cutter/Effect node presets
//! - `ClipMode`: `Layer Property` (`Border Effect`, `Tone`, `Expression Color`), `Reference Layer`,
//!   `Close Gap`, `Vector Eraser`
//! - `ClipNeo`: `Frames Viewer`, minimal drawer, background paper/image/solid, rulers, simple onion skin
//! - `FlaxNeo`: `Stage`/`Pasteboard`, `Keyframe`/`Blank Keyframe`/`Span`, `Mask`/`Guide`/`Motion Guide`,
//!   symbols (`Graphic`/`Movie Clip`/`Button`), `Classic`/`Shape`/`Motion` Tweens, Color Effects & Filters

use serde::{Deserialize, Serialize};

// ----------------------------------------------------------------------------
// 1. KODA ANIMA SEMANTIC THEME TOKEN RESOLVER
// ----------------------------------------------------------------------------

#[derive(Debug, Clone, Copy, Serialize, Deserialize)]
pub struct ResolvedThemeTokens {
    pub bg: u32,
    pub panel: u32,
    pub panel_alt: u32,
    pub header: u32,
    pub border: u32,
    pub accent: u32,
    pub accent_fg: u32,
    pub timeline_selection: u32,
    pub pasteboard: u32,
    pub icon: u32,
    pub text: u32,
    pub text_dim: u32,
    pub canvas_backdrop: u32,
    pub playhead: u32,
    pub warning: u32,
    pub danger: u32,
}

fn rgb_unpack(argb: u32) -> (f32, f32, f32) {
    let r = ((argb >> 16) & 0xFF) as f32 / 255.0;
    let g = ((argb >> 8) & 0xFF) as f32 / 255.0;
    let b = (argb & 0xFF) as f32 / 255.0;
    (r, g, b)
}

fn rgb_pack(a: u8, r: f32, g: f32, b: f32) -> u32 {
    let rr = (r.clamp(0.0, 1.0) * 255.0).round() as u32;
    let gg = (g.clamp(0.0, 1.0) * 255.0).round() as u32;
    let bb = (b.clamp(0.0, 1.0) * 255.0).round() as u32;
    ((a as u32) << 24) | (rr << 16) | (gg << 8) | bb
}

fn lerp_rgb(a: u32, b: u32, t: f32, out_alpha: u8) -> u32 {
    let k = t.clamp(0.0, 1.0);
    let (ar, ag, ab) = rgb_unpack(a);
    let (br, bg, bb) = rgb_unpack(b);
    rgb_pack(
        out_alpha,
        ar + (br - ar) * k,
        ag + (bg - ag) * k,
        ab + (bb - ab) * k,
    )
}

fn rel_luminance(argb: u32) -> f32 {
    let (r, g, b) = rgb_unpack(argb);
    0.2126 * r + 0.7152 * g + 0.0722 * b
}

/// Resolves 16 high-contrast ARGB semantic tokens from the active Koda Anima theme.
pub fn resolve_theme_tokens(bg: u32, panel: u32, accent: u32, text: u32, is_light: bool) -> [u32; 16] {
    let t = if is_light {
        ResolvedThemeTokens {
            bg,
            panel,
            panel_alt: lerp_rgb(panel, 0xFF000000, 0.06, 255),
            header: lerp_rgb(panel, 0xFF000000, 0.12, 255),
            border: lerp_rgb(panel, text, 0.22, 255),
            accent,
            accent_fg: if rel_luminance(accent) > 0.56 { 0xFF121418 } else { 0xFFFFFFFF },
            timeline_selection: (accent & 0x00FFFFFF) | (0x4D << 24),
            pasteboard: lerp_rgb(bg, 0xFF000000, 0.16, 255),
            icon: lerp_rgb(text, panel, 0.14, 255),
            text,
            text_dim: (text & 0x00FFFFFF) | (0xAD << 24),
            canvas_backdrop: lerp_rgb(bg, 0xFF000000, 0.14, 255),
            playhead: 0xFFD93838,
            warning: 0xFFE08A00,
            danger: 0xFFD32F2F,
        }
    } else {
        let is_oled = rel_luminance(bg) < 0.015 && rel_luminance(panel) < 0.06;
        ResolvedThemeTokens {
            bg,
            panel,
            panel_alt: lerp_rgb(panel, 0xFFFFFFFF, if is_oled { 0.08 } else { 0.07 }, 255),
            header: if is_oled {
                lerp_rgb(panel, 0xFFFFFFFF, 0.035, 255)
            } else {
                lerp_rgb(panel, 0xFF000000, 0.26, 255)
            },
            border: lerp_rgb(panel, text, if is_oled { 0.22 } else { 0.18 }, 255),
            accent,
            accent_fg: if rel_luminance(accent) > 0.58 { 0xFF101216 } else { 0xFFFFFFFF },
            timeline_selection: (accent & 0x00FFFFFF) | (0x55 << 24),
            pasteboard: if is_oled { 0xFF040406 } else { lerp_rgb(bg, 0xFF000000, 0.22, 255) },
            icon: lerp_rgb(text, panel, 0.10, 255),
            text,
            text_dim: (text & 0x00FFFFFF) | (0xA8 << 24),
            canvas_backdrop: if is_oled { 0xFF020203 } else { lerp_rgb(bg, 0xFF000000, 0.36, 255) },
            playhead: 0xFFE5484D,
            warning: 0xFFFFD166,
            danger: 0xFFFF6B6B,
        }
    };
    [
        t.bg,
        t.panel,
        t.panel_alt,
        t.header,
        t.border,
        t.accent,
        t.accent_fg,
        t.timeline_selection,
        t.pasteboard,
        t.icon,
        t.text,
        t.text_dim,
        t.canvas_backdrop,
        t.playhead,
        t.warning,
        t.danger,
    ]
}

// ----------------------------------------------------------------------------
// 2. TONY MODE ENGINE (Art Layers, Linked Colour Palette, Node Effects)
// ----------------------------------------------------------------------------

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum TonyArtLayerKind {
    Overlay,
    LineArt,
    ColourArt,
    Underlay,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LinkedColourSwatch {
    pub id: String,
    pub name: String,
    pub argb: u32,
}

/// Propagates an edited linked swatch colour to every matching stroke colour entry.
/// Returns a new flat ARGB vector where slots matching `old_argb` are replaced with `new_argb`.
pub fn propagate_linked_swatch_argb(stroke_colors: &[u32], old_argb: u32, new_argb: u32) -> Vec<u32> {
    stroke_colors
        .iter()
        .map(|&c| {
            // Match RGB ignoring tiny alpha variance while preserving original stroke alpha
            if (c & 0x00FFFFFF) == (old_argb & 0x00FFFFFF) {
                (c & 0xFF000000) | (new_argb & 0x00FFFFFF)
            } else {
                c
            }
        })
        .collect()
}

// ----------------------------------------------------------------------------
// 3. CLIP MODE ENGINE (Border Effect, Tone Screentone, Close Gap, Vector Eraser)
// ----------------------------------------------------------------------------

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum ClipBorderMode {
    None,
    Edge,
    WatercolorEdge,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum ClipExpressionColor {
    Color,
    Gray,
    Monochrome,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum ClipVectorEraserMode {
    Touch,
    UpToIntersection,
    WholeLine,
}

/// Evaluates whether a pixel intensity falls inside a screentone dot matrix (`Tone` layer property).
/// Returns `true` when the dot is inked (matches manga/comic halftone screen).
pub fn eval_screentone_dot_mask(
    x: f32,
    y: f32,
    frequency_lpi: f32,
    angle_deg: f32,
    density_01: f32,
) -> bool {
    if !x.is_finite() || !y.is_finite() {
        return false;
    }
    let freq = if frequency_lpi.is_finite() { frequency_lpi.clamp(10.0, 120.0) } else { 60.0 };
    let angle = if angle_deg.is_finite() { angle_deg.to_radians() } else { 45.0f32.to_radians() };
    let density = if density_01.is_finite() { density_01.clamp(0.0, 1.0) } else { 0.3 };
    if density <= 0.001 {
        return false;
    }
    if density >= 0.999 {
        return true;
    }

    let cell_px = (300.0 / freq).max(2.5);
    let ca = angle.cos();
    let sa = angle.sin();
    let rx = x * ca - y * sa;
    let ry = x * sa + y * ca;
    let lx = ((rx / cell_px).rem_euclid(1.0)) - 0.5;
    let ly = ((ry / cell_px).rem_euclid(1.0)) - 0.5;
    let dist = (lx * lx + ly * ly).sqrt();
    let radius = (density / std::f32::consts::PI).sqrt() * 0.72;
    dist <= radius
}

/// Maps Clip Mode `Close Gap` level (0..5) to morphological barrier dilation radius in pixels.
pub fn close_gap_level_to_px(level: i32) -> i32 {
    match level.clamp(0, 5) {
        0 => 0,
        1 => 1,
        2 => 2,
        3 => 4,
        4 => 6,
        _ => 8,
    }
}

// ----------------------------------------------------------------------------
// 4. FLAX NEO ENGINE (Keyframes, Spans, Tweens, Color Effects & Filters)
// ----------------------------------------------------------------------------

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum FlaxColorEffectMode {
    None,
    Alpha,
    Tint,
    Brightness,
    Advanced,
}

/// Applies Flax Neo `Color Effect` (`0=None, 1=Alpha, 2=Tint, 3=Brightness, 4=Advanced`)
/// to an ARGB color value safely without panicking or overflowing channels.
pub fn apply_flax_color_effect_argb(
    src_argb: u32,
    effect_mode: i32,
    amount_01: f32,
    tint_argb: u32,
) -> u32 {
    let amt = if amount_01.is_finite() { amount_01.clamp(-1.0, 1.0) } else { 0.0 };
    let sa = ((src_argb >> 24) & 0xFF) as f32 / 255.0;
    let (sr, sg, sb) = rgb_unpack(src_argb);
    let (tr, tg, tb) = rgb_unpack(tint_argb);

    match effect_mode {
        1 => {
            // Alpha
            let na = (amt.clamp(0.0, 1.0) * sa * 255.0).round().clamp(0.0, 255.0) as u8;
            rgb_pack(na, sr, sg, sb)
        }
        2 => {
            // Tint
            let k = amt.clamp(0.0, 1.0);
            rgb_pack(
                (sa * 255.0).round() as u8,
                sr + (tr - sr) * k,
                sg + (tg - sg) * k,
                sb + (tb - sb) * k,
            )
        }
        3 => {
            // Brightness (-1 = black, 0 = unchanged, +1 = white)
            let b = amt;
            let (nr, ng, nb) = if b >= 0.0 {
                (sr + (1.0 - sr) * b, sg + (1.0 - sg) * b, sb + (1.0 - sb) * b)
            } else {
                let s = 1.0 + b;
                (sr * s, sg * s, sb * s)
            };
            rgb_pack((sa * 255.0).round() as u8, nr, ng, nb)
        }
        4 => {
            // Advanced: mix brightness & alpha fade
            let k = (amt * 0.5 + 0.5).clamp(0.0, 1.0);
            rgb_pack(
                (sa * k * 255.0).round() as u8,
                sr * 0.85 + tr * 0.15,
                sg * 0.85 + tg * 0.15,
                sb * 0.85 + tb * 0.15,
            )
        }
        _ => src_argb,
    }
}

/// Evaluates normalized tween interpolation progress (`t` in 0..1) for Flax Neo tweens:
/// `0=None (step), 1=Classic (linear/ease), 2=Shape (smoothstep), 3=Motion (cubic ease-in-out)`.
pub fn eval_flax_tween_progress(t_01: f32, tween_mode: i32, ease_neg1_to_1: f32) -> f32 {
    let t = if t_01.is_finite() { t_01.clamp(0.0, 1.0) } else { 0.0 };
    let ease = if ease_neg1_to_1.is_finite() { ease_neg1_to_1.clamp(-1.0, 1.0) } else { 0.0 };
    match tween_mode {
        0 => if t >= 0.999 { 1.0 } else { 0.0 },
        1 => {
            // Classic tween with Flash-style ease (-1 = ease-in, +1 = ease-out)
            if ease.abs() <= 1e-3 {
                t
            } else if ease > 0.0 {
                let p = 1.0 + ease * 1.5;
                1.0 - (1.0 - t).powf(p)
            } else {
                let p = 1.0 + ease.abs() * 1.5;
                t.powf(p)
            }
        }
        2 => t * t * (3.0 - 2.0 * t), // Shape smoothstep
        3 => {
            // Motion ease-in-out cubic
            if t < 0.5 { 4.0 * t * t * t } else { 1.0 - (-2.0 * t + 2.0).powi(3) * 0.5 }
        }
        _ => t,
    }
}

// ----------------------------------------------------------------------------
// 5. CANONICAL PER-PROFILE TOOL CATALOG (Zero duplicates / zero no-ops)
// ----------------------------------------------------------------------------

#[derive(Debug, Clone, Serialize)]
pub struct ToolDescriptor {
    pub id: &'static str,
    pub label: &'static str,
    pub base_tool: &'static str,
    pub category: &'static str,
}

fn norm_profile_key(profile_id: &str) -> &'static str {
    match profile_id.trim().to_ascii_uppercase().as_str() {
        "TONY_MODE" | "TONY" => "TONY_MODE",
        "CLIP_MODE" | "CLIP" => "CLIP_MODE",
        "CLIP_NEO" | "CLIP_NEX" | "NEO" => "CLIP_NEO",
        "FLAX_NEO" | "FLAX" => "FLAX_NEO",
        _ => "KODANIMA_MOD",
    }
}

pub fn tool_catalog(profile_id: &str) -> &'static [ToolDescriptor] {
    match norm_profile_key(profile_id) {
        "TONY_MODE" => &[
            ToolDescriptor { id: "select", label: "Select", base_tool: "SELECTION_ARROW", category: "select" },
            ToolDescriptor { id: "transform", label: "Transform", base_tool: "SELECTION_ARROW", category: "rig" },
            ToolDescriptor { id: "contour", label: "Contour Editor", base_tool: "BEZIER_PEN", category: "vector" },
            ToolDescriptor { id: "text", label: "Text", base_tool: "TEXT", category: "text" },
            ToolDescriptor { id: "brush", label: "Brush", base_tool: "BRUSH", category: "draw" },
            ToolDescriptor { id: "pencil", label: "Pencil", base_tool: "PENCIL", category: "draw" },
            ToolDescriptor { id: "paint", label: "Paint", base_tool: "BUCKET", category: "fill" },
            ToolDescriptor { id: "eraser", label: "Eraser", base_tool: "ERASER", category: "erase" },
            ToolDescriptor { id: "cutter", label: "Cutter", base_tool: "LASSO", category: "select" },
            ToolDescriptor { id: "dropper", label: "Dropper", base_tool: "EYEDROPPER", category: "color" },
            ToolDescriptor { id: "deform", label: "Deform", base_tool: "RIG_BONES", category: "rig" },
        ],
        "CLIP_MODE" => &[
            ToolDescriptor { id: "operation", label: "Operation", base_tool: "SELECTION_ARROW", category: "select" },
            ToolDescriptor { id: "lasso", label: "Selection Area", base_tool: "LASSO", category: "select" },
            ToolDescriptor { id: "wand", label: "Auto Select", base_tool: "MAGIC_WAND", category: "select" },
            ToolDescriptor { id: "eyedropper", label: "Eyedropper", base_tool: "EYEDROPPER", category: "color" },
            ToolDescriptor { id: "pen", label: "Pen", base_tool: "PEN", category: "draw" },
            ToolDescriptor { id: "pencil", label: "Pencil", base_tool: "PENCIL", category: "draw" },
            ToolDescriptor { id: "brush", label: "Brush", base_tool: "BRUSH", category: "draw" },
            ToolDescriptor { id: "eraser", label: "Eraser", base_tool: "ERASER", category: "erase" },
            ToolDescriptor { id: "fill", label: "Fill", base_tool: "BUCKET", category: "fill" },
            ToolDescriptor { id: "figure", label: "Figure", base_tool: "LINE", category: "vector" },
            ToolDescriptor { id: "bezier", label: "Curve", base_tool: "BEZIER_PEN", category: "vector" },
            ToolDescriptor { id: "mesh", label: "Mesh / Rig", base_tool: "RIG_BONES", category: "rig" },
            ToolDescriptor { id: "text", label: "Text", base_tool: "TEXT", category: "text" },
        ],
        "CLIP_NEO" => &[
            ToolDescriptor { id: "brush", label: "Pincel", base_tool: "BRUSH", category: "draw" },
            ToolDescriptor { id: "eraser", label: "Borracha", base_tool: "ERASER", category: "erase" },
            ToolDescriptor { id: "lasso", label: "Laço", base_tool: "LASSO", category: "select" },
            ToolDescriptor { id: "bucket", label: "Balde", base_tool: "BUCKET", category: "fill" },
            ToolDescriptor { id: "text", label: "Texto", base_tool: "TEXT", category: "text" },
        ],
        "FLAX_NEO" => &[
            ToolDescriptor { id: "selection", label: "Selection (V)", base_tool: "SELECTION_ARROW", category: "select" },
            ToolDescriptor { id: "subselection", label: "Subselection (A)", base_tool: "BEZIER_PEN", category: "vector" },
            ToolDescriptor { id: "lasso", label: "Lasso (L)", base_tool: "LASSO", category: "select" },
            ToolDescriptor { id: "free_transform", label: "Free Transform (Q)", base_tool: "SELECTION_ARROW", category: "transform" },
            ToolDescriptor { id: "pen", label: "Pen (P)", base_tool: "PEN", category: "vector" },
            ToolDescriptor { id: "brush", label: "Brush (B)", base_tool: "BRUSH", category: "draw" },
            ToolDescriptor { id: "rectangle", label: "Rectangle (R)", base_tool: "RECTANGLE", category: "shape" },
            ToolDescriptor { id: "oval", label: "Oval (O)", base_tool: "CIRCLE", category: "shape" },
            ToolDescriptor { id: "paint_bucket", label: "Paint Bucket (K)", base_tool: "BUCKET", category: "fill" },
            ToolDescriptor { id: "eyedropper", label: "Eyedropper (I)", base_tool: "EYEDROPPER", category: "color" },
            ToolDescriptor { id: "eraser", label: "Eraser (E)", base_tool: "ERASER", category: "erase" },
            ToolDescriptor { id: "text", label: "Text (T)", base_tool: "TEXT", category: "text" },
            ToolDescriptor { id: "bone", label: "Bone (M)", base_tool: "RIG_BONES", category: "rig" },
            ToolDescriptor { id: "line", label: "Line (N)", base_tool: "LINE", category: "shape" },
        ],
        _ => &[
            ToolDescriptor { id: "pen", label: "Caneta", base_tool: "PEN", category: "draw" },
            ToolDescriptor { id: "brush", label: "Pincel", base_tool: "BRUSH", category: "draw" },
            ToolDescriptor { id: "pencil", label: "Lápis", base_tool: "PENCIL", category: "draw" },
            ToolDescriptor { id: "eraser", label: "Borracha", base_tool: "ERASER", category: "erase" },
            ToolDescriptor { id: "bucket", label: "Balde", base_tool: "BUCKET", category: "fill" },
            ToolDescriptor { id: "lasso", label: "Laço", base_tool: "LASSO", category: "select" },
            ToolDescriptor { id: "select", label: "Seleção", base_tool: "SELECTION_ARROW", category: "select" },
            ToolDescriptor { id: "text", label: "Texto", base_tool: "TEXT", category: "text" },
            ToolDescriptor { id: "eyedropper", label: "Conta-gotas", base_tool: "EYEDROPPER", category: "color" },
            ToolDescriptor { id: "rig", label: "Bones", base_tool: "RIG_BONES", category: "rig" },
        ],
    }
}

pub fn default_tool_id(profile_id: &str) -> &'static str {
    match norm_profile_key(profile_id) {
        "TONY_MODE" => "brush",
        "CLIP_MODE" => "pen",
        "CLIP_NEO" => "brush",
        "FLAX_NEO" => "selection",
        _ => "pen",
    }
}

/// Resolves any raw tool id or base tool name to a guaranteed valid tool inside the given profile.
/// Never panics and never leaks a tool descriptor from another profile.
pub fn resolve_canonical_tool(profile_id: &str, raw_tool_id: &str) -> ToolDescriptor {
    let catalog = tool_catalog(profile_id);
    let needle = raw_tool_id.trim();
    if !needle.is_empty() {
        if let Some(hit) = catalog.iter().find(|t| t.id.eq_ignore_ascii_case(needle)) {
            return hit.clone();
        }
        if let Some(hit) = catalog.iter().find(|t| t.base_tool.eq_ignore_ascii_case(needle)) {
            return hit.clone();
        }
    }
    let def_id = default_tool_id(profile_id);
    catalog
        .iter()
        .find(|t| t.id == def_id)
        .or_else(|| catalog.first())
        .cloned()
        .unwrap_or(ToolDescriptor {
            id: "pen",
            label: "Pen",
            base_tool: "PEN",
            category: "draw",
        })
}

pub fn tool_catalog_json(profile_id: &str) -> String {
    serde_json::to_string(tool_catalog(profile_id)).unwrap_or_else(|_| "[]".to_string())
}

// ----------------------------------------------------------------------------
// 6. MODE-SPECIFIC MECHANICS (Paint/Repaint/Unpaint, Area Scaling, Flax Frames)
// ----------------------------------------------------------------------------

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum TonyPaintMode {
    Paint,
    Repaint,
    Unpaint,
}

impl TonyPaintMode {
    pub fn from_id(id: i32) -> Self {
        match id {
            1 => Self::Repaint,
            2 => Self::Unpaint,
            _ => Self::Paint,
        }
    }
}

/// Evaluates whether a Tony Mode Paint tool operation modifies a pixel with `dst_alpha` (`0..=255`).
/// - `Paint` (`0`): fills any zone
/// - `Repaint` (`1`): only repaints already-filled zones (`dst_alpha > 12`)
/// - `Unpaint` (`2`): only clears already-filled zones (`dst_alpha > 12`)
pub fn tony_paint_mode_applies(paint_mode_id: i32, dst_alpha: i32) -> bool {
    let a = dst_alpha.clamp(0, 255);
    match TonyPaintMode::from_id(paint_mode_id) {
        TonyPaintMode::Paint => true,
        TonyPaintMode::Repaint => a > 12,
        TonyPaintMode::Unpaint => a > 12,
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum TonyNodeEffectKind {
    Composite,
    Blur,
    Glow,
    Shadow,
    ColourScale,
    Transparency,
    Cutter,
}

/// Clamps Clip Mode `Area Scaling` (`-8..+12` px) safely for flood-fill boundary expansion.
pub fn clip_effective_fill_expand_px(area_scaling_px: i32) -> i32 {
    area_scaling_px.clamp(-8, 12)
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum FlaxFrameKind {
    Empty,
    Keyframe,
    BlankKeyframe,
    Span,
}

pub fn flax_classify_frame(has_frame: bool, is_start_key: bool, has_art: bool) -> FlaxFrameKind {
    if !has_frame {
        FlaxFrameKind::Empty
    } else if !is_start_key {
        FlaxFrameKind::Span
    } else if has_art {
        FlaxFrameKind::Keyframe
    } else {
        FlaxFrameKind::BlankKeyframe
    }
}

/// Resolves semantic UI tokens JSON from the **3 Rodas** (3 independent color wheels):
/// Wheel 1 (`bg_argb`): Background / Surfaces
/// Wheel 2 (`panel_argb`): Panels / Borders / Headers
/// Wheel 3 (`accent_argb`): Accent / Highlight / Text contrast
pub fn resolve_three_wheel_theme_tokens_json(bg_argb: u32, panel_argb: u32, accent_argb: u32) -> String {
    let is_light = rel_luminance(bg_argb) > 0.52;
    let text_argb = if is_light { 0xFF14171Eu32 } else { 0xFFF2F4F8u32 };
    let t = resolve_theme_tokens(bg_argb, panel_argb, accent_argb, text_argb, is_light);
    format!(
        "{{\"bg\":{},\"panel\":{},\"panel_alt\":{},\"header\":{},\"border\":{},\"accent\":{},\"accent_fg\":{},\"timeline_selection\":{},\"pasteboard\":{},\"icon\":{},\"text\":{},\"text_dim\":{},\"canvas_backdrop\":{},\"playhead\":{},\"warning\":{},\"danger\":{},\"is_light\":{}}}",
        t[0], t[1], t[2], t[3], t[4], t[5], t[6], t[7], t[8], t[9], t[10], t[11], t[12], t[13], t[14], t[15], is_light
    )
}

/// Evaluates effective Art Layer opacity in **Tony Mode**:
/// - In `Camera` view (`drawing_view_isolated == false`), all visible Art Layers render at `1.0`.
/// - In `Drawing` view (`drawing_view_isolated == true`), the active Art Layer renders at `1.0`
///   and inactive Art Layers attenuate to `0.18` (authentic Light Table dimming).
pub fn tony_eval_art_layer_alpha(
    active_layer_id: i32,
    target_layer_id: i32,
    drawing_view_isolated: bool,
) -> f32 {
    if !drawing_view_isolated || active_layer_id == target_layer_id {
        1.0
    } else {
        0.18
    }
}

/// Transforms an ARGB color according to **Clip Mode** `Expression Color`:
/// `0 = Color` (identity), `1 = Gray` (Rec.709 grayscale), `2 = Monochrome` (binary threshold).
pub fn clip_expression_color_argb(src_argb: u32, expr_mode_id: i32) -> u32 {
    let a = (src_argb >> 24) & 0xFF;
    match expr_mode_id {
        1 => {
            let l = rel_luminance(src_argb);
            rgb_pack(a as u8, l, l, l)
        }
        2 => {
            let l = if rel_luminance(src_argb) >= 0.50 { 1.0 } else { 0.0 };
            rgb_pack(a as u8, l, l, l)
        }
        _ => src_argb,
    }
}

/// Generates normalized curve Y samples (`steps + 1` floats in `0..=1`) for **Flax Neo**
/// Tween easing preview inside the `Properties` inspector.
pub fn flax_eval_ease_curve_points(tween_mode: i32, ease_neg1_to_1: f32, steps: i32) -> Vec<f32> {
    let n = steps.clamp(2, 64) as usize;
    let mut out = Vec::with_capacity(n + 1);
    for i in 0..=n {
        let t = i as f32 / n as f32;
        out.push(eval_flax_tween_progress(t, tween_mode, ease_neg1_to_1));
    }
    out
}


