//! Upgraded Vector / Raster Icon Engine (`engine-ui::icons`).
//! Covers 100% of Kodanima Android screens, tools, timeline, folders, 3D, camera,
//! manga, network, and settings icons with:
//! - Dynamic theme tinting & 5 visual states (`Normal`, `Hover`, `Pressed`, `Active`, `Disabled`)
//! - Optional external `.svg` rasterization via `usvg`/`resvg` (`svg-icons` feature)
//! - Zero missing icons: crisp procedural vector painter works out-of-the-box at any DPI!

use egui::{Color32, Painter, Pos2, Rect, Rounding, Stroke, Vec2};
use std::collections::HashMap;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum IconState {
    Normal,
    Hover,
    Pressed,
    Active,
    Disabled,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum IconId {
    LogoK,
    Home,
    Back,
    Settings,
    LanOnline,
    Friends,
    ThreeWheels,
    CreatePaper,
    ImportPapers,
    Export,
    Save,
    Undo,
    Redo,
    Duplicate,
    Trash,
    Check,
    Close,
    Plus,
    Folder,
    Layer,
    EyeOn,
    EyeOff,
    Lock,
    Unlock,
    Play,
    Pause,
    PrevFrame,
    NextFrame,
    OnionSkin,
    Mirror,
    Camera3d,
    ImportBrush,
    ColorWheel,
    // All 15 Drawing Tools
    ToolPen,
    ToolPencil,
    ToolBezierPen,
    ToolBrush,
    ToolEraser,
    ToolBucket,
    ToolMagicWand,
    ToolLasso,
    ToolLine,
    ToolRectangle,
    ToolCircle,
    ToolEyedropper,
    ToolText,
    ToolRigBones,
    ToolSelectionArrow,
}

impl IconId {
    pub fn all() -> &'static [Self] {
        &[
            Self::LogoK, Self::Home, Self::Back, Self::Settings, Self::LanOnline, Self::Friends,
            Self::ThreeWheels, Self::CreatePaper, Self::ImportPapers, Self::Export, Self::Save,
            Self::Undo, Self::Redo, Self::Duplicate, Self::Trash, Self::Check, Self::Close,
            Self::Plus, Self::Folder, Self::Layer, Self::EyeOn, Self::EyeOff, Self::Lock,
            Self::Unlock, Self::Play, Self::Pause, Self::PrevFrame, Self::NextFrame,
            Self::OnionSkin, Self::Mirror, Self::Camera3d, Self::ImportBrush, Self::ColorWheel,
            Self::ToolPen, Self::ToolPencil, Self::ToolBezierPen, Self::ToolBrush, Self::ToolEraser,
            Self::ToolBucket, Self::ToolMagicWand, Self::ToolLasso, Self::ToolLine,
            Self::ToolRectangle, Self::ToolCircle, Self::ToolEyedropper, Self::ToolText,
            Self::ToolRigBones, Self::ToolSelectionArrow,
        ]
    }

    pub fn asset_key(&self) -> &'static str {
        match self {
            Self::LogoK => "logo_k",
            Self::Home => "nav_home",
            Self::Back => "nav_back",
            Self::Settings => "nav_settings",
            Self::LanOnline => "net_lan",
            Self::Friends => "net_friends",
            Self::ThreeWheels => "theme_wheels",
            Self::CreatePaper => "action_create_paper",
            Self::ImportPapers => "action_import_papers",
            Self::Export => "action_export",
            Self::Save => "action_save",
            Self::Undo => "edit_undo",
            Self::Redo => "edit_redo",
            Self::Duplicate => "edit_duplicate",
            Self::Trash => "edit_trash",
            Self::Check => "ui_check",
            Self::Close => "ui_close",
            Self::Plus => "ui_plus",
            Self::Folder => "layer_folder",
            Self::Layer => "layer_item",
            Self::EyeOn => "layer_eye_on",
            Self::EyeOff => "layer_eye_off",
            Self::Lock => "layer_lock",
            Self::Unlock => "layer_unlock",
            Self::Play => "tl_play",
            Self::Pause => "tl_pause",
            Self::PrevFrame => "tl_prev",
            Self::NextFrame => "tl_next",
            Self::OnionSkin => "tl_onion",
            Self::Mirror => "canvas_mirror",
            Self::Camera3d => "studio_camera_3d",
            Self::ImportBrush => "brush_import",
            Self::ColorWheel => "color_wheel",
            Self::ToolPen => "tool_pen",
            Self::ToolPencil => "tool_pencil",
            Self::ToolBezierPen => "tool_bezier_pen",
            Self::ToolBrush => "tool_brush",
            Self::ToolEraser => "tool_eraser",
            Self::ToolBucket => "tool_bucket",
            Self::ToolMagicWand => "tool_magic_wand",
            Self::ToolLasso => "tool_lasso",
            Self::ToolLine => "tool_line",
            Self::ToolRectangle => "tool_rectangle",
            Self::ToolCircle => "tool_circle",
            Self::ToolEyedropper => "tool_eyedropper",
            Self::ToolText => "tool_text",
            Self::ToolRigBones => "tool_rig_bones",
            Self::ToolSelectionArrow => "tool_selection_arrow",
        }
    }
}

/// Optional RGBA8 raster cache entry (used when external SVGs are rasterized via `resvg`).
pub struct CachedIconRgba {
    pub width: u32,
    pub height: u32,
    pub rgba8: Vec<u8>,
}

#[derive(Default)]
pub struct IconRegistry {
    pub svg_cache: HashMap<(IconId, u32), CachedIconRgba>,
}

impl IconRegistry {
    pub fn count_registered() -> usize {
        IconId::all().len()
    }

    #[cfg(feature = "svg-icons")]
    pub fn rasterize_svg_bytes(&mut self, id: IconId, svg_bytes: &[u8], size_px: u32) -> Result<(), String> {
        let opt = usvg::Options::default();
        let tree = usvg::Tree::from_data(svg_bytes, &opt).map_err(|e| e.to_string())?;
        let mut pixmap = resvg::tiny_skia::Pixmap::new(size_px, size_px).ok_or("Pixmap alloc failed")?;
        let sx = size_px as f32 / tree.size().width().max(1.0);
        let sy = size_px as f32 / tree.size().height().max(1.0);
        let tr = resvg::tiny_skia::Transform::from_scale(sx, sy);
        resvg::render(&tree, tr, &mut pixmap.as_mut());
        self.svg_cache.insert(
            (id, size_px),
            CachedIconRgba {
                width: size_px,
                height: size_px,
                rgba8: pixmap.take(),
            },
        );
        Ok(())
    }

    /// Resolves exact tint color for an icon state from theme colors.
    pub fn tint_for_state(state: IconState, fg: Color32, accent: Color32, accent_fg: Color32) -> Color32 {
        match state {
            IconState::Normal => fg,
            IconState::Hover => accent,
            IconState::Pressed => accent,
            IconState::Active => accent_fg,
            IconState::Disabled => Color32::from_rgba_unmultiplied(fg.r(), fg.g(), fg.b(), 95),
        }
    }

    /// Crisp DPI-independent vector rendering for every Kodanima icon.
    pub fn paint(painter: &Painter, rect: Rect, id: IconId, color: Color32, accent: Color32) {
        let p = |fx: f32, fy: f32| Pos2::new(rect.left() + rect.width() * fx, rect.top() + rect.height() * fy);
        let sw = (rect.width().min(rect.height()) * 0.085).max(1.3);
        let st = Stroke::new(sw, color);
        let sa = Stroke::new(sw, accent);

        match id {
            IconId::LogoK => {
                painter.rect_filled(rect, Rounding::same(rect.width() * 0.24), accent);
                let ls = Stroke::new((rect.width() * 0.13).max(2.0), color);
                painter.line_segment([p(0.30, 0.22), p(0.30, 0.78)], ls);
                painter.line_segment([p(0.72, 0.22), p(0.32, 0.52)], ls);
                painter.line_segment([p(0.42, 0.44), p(0.74, 0.78)], ls);
            }
            IconId::Home => {
                painter.line_segment([p(0.18, 0.52), p(0.50, 0.22)], st);
                painter.line_segment([p(0.50, 0.22), p(0.82, 0.52)], st);
                painter.rect_stroke(Rect::from_min_max(p(0.28, 0.48), p(0.72, 0.82)), Rounding::same(1.0), st);
            }
            IconId::Back => {
                painter.line_segment([p(0.62, 0.22), p(0.32, 0.50)], st);
                painter.line_segment([p(0.32, 0.50), p(0.62, 0.78)], st);
                painter.line_segment([p(0.34, 0.50), p(0.78, 0.50)], st);
            }
            IconId::Settings => {
                painter.circle_stroke(rect.center(), rect.width() * 0.26, st);
                painter.circle_stroke(rect.center(), rect.width() * 0.10, st);
                for k in 0..8 {
                    let a = (k as f32) * std::f32::consts::FRAC_PI_4;
                    let c = rect.center();
                    let r0 = rect.width() * 0.28;
                    let r1 = rect.width() * 0.40;
                    painter.line_segment([c + Vec2::new(a.cos() * r0, a.sin() * r0), c + Vec2::new(a.cos() * r1, a.sin() * r1)], st);
                }
            }
            IconId::LanOnline => {
                painter.circle_stroke(rect.center(), rect.width() * 0.34, st);
                painter.line_segment([p(0.16, 0.50), p(0.84, 0.50)], st);
                painter.line_segment([p(0.50, 0.16), p(0.50, 0.84)], st);
            }
            IconId::Friends => {
                painter.circle_stroke(p(0.40, 0.36), rect.width() * 0.14, st);
                painter.circle_stroke(p(0.68, 0.40), rect.width() * 0.11, st);
                painter.line_segment([p(0.20, 0.78), p(0.60, 0.78)], st);
            }
            IconId::ThreeWheels => {
                let r = rect.width().min(rect.height()) * 0.22;
                let c = rect.center();
                painter.circle_filled(c + Vec2::new(0.0, -r * 0.72), r, Color32::from_rgb(0x98, 0x7E, 0xDC));
                painter.circle_filled(c + Vec2::new(-r * 0.75, r * 0.55), r, Color32::from_rgb(0x00, 0xE5, 0xFF));
                painter.circle_filled(c + Vec2::new(r * 0.75, r * 0.55), r, Color32::from_rgb(0xFF, 0x5E, 0x7E));
            }
            IconId::CreatePaper => {
                let doc = Rect::from_min_max(p(0.22, 0.14), p(0.78, 0.86));
                painter.rect_stroke(doc, Rounding::same(3.0), st);
                painter.line_segment([p(0.36, 0.50), p(0.64, 0.50)], sa);
                painter.line_segment([p(0.50, 0.36), p(0.50, 0.64)], sa);
            }
            IconId::ImportPapers => {
                painter.rect_stroke(Rect::from_min_max(p(0.16, 0.14), p(0.68, 0.74)), Rounding::same(2.0), st);
                painter.rect_stroke(Rect::from_min_max(p(0.30, 0.26), p(0.84, 0.86)), Rounding::same(2.0), st);
                painter.line_segment([p(0.57, 0.38), p(0.57, 0.72)], sa);
                painter.line_segment([p(0.45, 0.60), p(0.57, 0.73)], sa);
                painter.line_segment([p(0.69, 0.60), p(0.57, 0.73)], sa);
            }
            IconId::Export | IconId::Save => {
                painter.rect_stroke(Rect::from_min_max(p(0.20, 0.18), p(0.80, 0.82)), Rounding::same(2.0), st);
                painter.line_segment([p(0.50, 0.66), p(0.50, 0.30)], sa);
                painter.line_segment([p(0.36, 0.44), p(0.50, 0.30)], sa);
                painter.line_segment([p(0.64, 0.44), p(0.50, 0.30)], sa);
            }
            IconId::Undo => {
                painter.line_segment([p(0.24, 0.42), p(0.76, 0.42)], st);
                painter.line_segment([p(0.24, 0.42), p(0.40, 0.26)], st);
                painter.line_segment([p(0.24, 0.42), p(0.40, 0.58)], st);
                painter.line_segment([p(0.76, 0.42), p(0.76, 0.72)], st);
            }
            IconId::Redo => {
                painter.line_segment([p(0.76, 0.42), p(0.24, 0.42)], st);
                painter.line_segment([p(0.76, 0.42), p(0.60, 0.26)], st);
                painter.line_segment([p(0.76, 0.42), p(0.60, 0.58)], st);
                painter.line_segment([p(0.24, 0.42), p(0.24, 0.72)], st);
            }
            IconId::Duplicate => {
                painter.rect_stroke(Rect::from_min_max(p(0.18, 0.18), p(0.64, 0.68)), Rounding::same(2.0), st);
                painter.rect_stroke(Rect::from_min_max(p(0.36, 0.32), p(0.82, 0.82)), Rounding::same(2.0), st);
            }
            IconId::Trash => {
                painter.line_segment([p(0.22, 0.28), p(0.78, 0.28)], st);
                painter.rect_stroke(Rect::from_min_max(p(0.28, 0.32), p(0.72, 0.82)), Rounding::same(2.0), st);
                painter.line_segment([p(0.42, 0.44), p(0.42, 0.70)], st);
                painter.line_segment([p(0.58, 0.44), p(0.58, 0.70)], st);
            }
            IconId::Check => {
                painter.line_segment([p(0.22, 0.52), p(0.42, 0.74)], st);
                painter.line_segment([p(0.42, 0.74), p(0.80, 0.28)], st);
            }
            IconId::Close => {
                painter.line_segment([p(0.24, 0.24), p(0.76, 0.76)], st);
                painter.line_segment([p(0.76, 0.24), p(0.24, 0.76)], st);
            }
            IconId::Plus => {
                painter.line_segment([p(0.22, 0.50), p(0.78, 0.50)], st);
                painter.line_segment([p(0.50, 0.22), p(0.50, 0.78)], st);
            }
            IconId::Folder => {
                painter.rect_stroke(Rect::from_min_max(p(0.16, 0.30), p(0.84, 0.78)), Rounding::same(2.0), st);
                painter.line_segment([p(0.16, 0.30), p(0.38, 0.20)], st);
                painter.line_segment([p(0.38, 0.20), p(0.52, 0.30)], st);
            }
            IconId::Layer => {
                painter.line_segment([p(0.18, 0.38), p(0.50, 0.22)], st);
                painter.line_segment([p(0.50, 0.22), p(0.82, 0.38)], st);
                painter.line_segment([p(0.82, 0.38), p(0.50, 0.54)], st);
                painter.line_segment([p(0.50, 0.54), p(0.18, 0.38)], st);
                painter.line_segment([p(0.18, 0.62), p(0.50, 0.78)], st);
                painter.line_segment([p(0.50, 0.78), p(0.82, 0.62)], st);
            }
            IconId::EyeOn => {
                painter.circle_stroke(rect.center(), rect.width() * 0.14, st);
                painter.line_segment([p(0.16, 0.50), p(0.50, 0.26)], st);
                painter.line_segment([p(0.50, 0.26), p(0.84, 0.50)], st);
                painter.line_segment([p(0.84, 0.50), p(0.50, 0.74)], st);
                painter.line_segment([p(0.50, 0.74), p(0.16, 0.50)], st);
            }
            IconId::EyeOff => {
                painter.line_segment([p(0.18, 0.22), p(0.82, 0.78)], st);
                painter.line_segment([p(0.20, 0.52), p(0.80, 0.52)], st);
            }
            IconId::Lock => {
                painter.rect_stroke(Rect::from_min_max(p(0.26, 0.46), p(0.74, 0.82)), Rounding::same(2.0), st);
                painter.circle_stroke(p(0.50, 0.36), rect.width() * 0.15, st);
            }
            IconId::Unlock => {
                painter.rect_stroke(Rect::from_min_max(p(0.26, 0.46), p(0.74, 0.82)), Rounding::same(2.0), st);
                painter.line_segment([p(0.38, 0.46), p(0.38, 0.28)], st);
                painter.line_segment([p(0.38, 0.28), p(0.68, 0.28)], st);
            }
            IconId::Play => {
                let pts = vec![p(0.28, 0.20), p(0.80, 0.50), p(0.28, 0.80)];
                painter.add(egui::Shape::convex_polygon(pts, color, Stroke::NONE));
            }
            IconId::Pause => {
                painter.rect_filled(Rect::from_min_max(p(0.28, 0.22), p(0.44, 0.78)), Rounding::same(1.0), color);
                painter.rect_filled(Rect::from_min_max(p(0.56, 0.22), p(0.72, 0.78)), Rounding::same(1.0), color);
            }
            IconId::PrevFrame => {
                painter.line_segment([p(0.24, 0.22), p(0.24, 0.78)], st);
                let pts = vec![p(0.76, 0.24), p(0.34, 0.50), p(0.76, 0.76)];
                painter.add(egui::Shape::convex_polygon(pts, color, Stroke::NONE));
            }
            IconId::NextFrame => {
                painter.line_segment([p(0.76, 0.22), p(0.76, 0.78)], st);
                let pts = vec![p(0.24, 0.24), p(0.66, 0.50), p(0.24, 0.76)];
                painter.add(egui::Shape::convex_polygon(pts, color, Stroke::NONE));
            }
            IconId::OnionSkin => {
                painter.circle_stroke(p(0.40, 0.50), rect.width() * 0.24, Stroke::new(sw, Color32::from_rgb(235, 80, 80)));
                painter.circle_stroke(p(0.60, 0.50), rect.width() * 0.24, Stroke::new(sw, Color32::from_rgb(60, 190, 240)));
            }
            IconId::Mirror => {
                painter.line_segment([p(0.50, 0.16), p(0.50, 0.84)], sa);
                painter.rect_stroke(Rect::from_min_max(p(0.18, 0.30), p(0.42, 0.70)), Rounding::same(1.0), st);
                painter.rect_stroke(Rect::from_min_max(p(0.58, 0.30), p(0.82, 0.70)), Rounding::same(1.0), st);
            }
            IconId::Camera3d => {
                painter.rect_stroke(Rect::from_min_max(p(0.18, 0.32), p(0.66, 0.74)), Rounding::same(2.0), st);
                painter.line_segment([p(0.66, 0.44), p(0.84, 0.32)], st);
                painter.line_segment([p(0.84, 0.32), p(0.84, 0.74)], st);
                painter.line_segment([p(0.84, 0.74), p(0.66, 0.62)], st);
            }
            IconId::ImportBrush => {
                painter.line_segment([p(0.32, 0.68), p(0.76, 0.24)], st);
                painter.circle_filled(p(0.24, 0.76), sw * 1.4, accent);
                painter.line_segment([p(0.74, 0.54), p(0.74, 0.82)], sa);
                painter.line_segment([p(0.60, 0.68), p(0.88, 0.68)], sa);
            }
            IconId::ColorWheel => {
                painter.circle_stroke(rect.center(), rect.width() * 0.34, sa);
                painter.circle_filled(rect.center(), rect.width() * 0.14, color);
            }
            IconId::ToolPen => {
                painter.line_segment([p(0.22, 0.78), p(0.76, 0.24)], st);
                painter.circle_filled(p(0.20, 0.80), sw * 0.9, color);
                painter.line_segment([p(0.60, 0.20), p(0.80, 0.40)], st);
            }
            IconId::ToolPencil => {
                painter.line_segment([p(0.24, 0.76), p(0.72, 0.22)], st);
                painter.line_segment([p(0.30, 0.82), p(0.78, 0.28)], st);
            }
            IconId::ToolBezierPen => {
                painter.line_segment([p(0.18, 0.72), p(0.50, 0.26)], st);
                painter.line_segment([p(0.50, 0.26), p(0.82, 0.72)], st);
                painter.circle_filled(p(0.50, 0.26), sw * 1.4, color);
            }
            IconId::ToolBrush => {
                painter.line_segment([p(0.36, 0.62), p(0.78, 0.20)], st);
                painter.circle_filled(p(0.28, 0.70), rect.width() * 0.14, color);
            }
            IconId::ToolEraser => {
                let r = Rect::from_center_size(rect.center(), rect.size() * 0.56);
                painter.rect_stroke(r, Rounding::same(2.0), st);
                painter.line_segment([Pos2::new(r.left(), r.center().y), Pos2::new(r.right(), r.center().y)], st);
            }
            IconId::ToolBucket => {
                painter.line_segment([p(0.24, 0.48), p(0.56, 0.22)], st);
                painter.line_segment([p(0.56, 0.22), p(0.78, 0.54)], st);
                painter.line_segment([p(0.78, 0.54), p(0.42, 0.78)], st);
                painter.line_segment([p(0.42, 0.78), p(0.24, 0.48)], st);
                painter.circle_filled(p(0.80, 0.76), sw * 1.4, accent);
            }
            IconId::ToolMagicWand => {
                painter.line_segment([p(0.22, 0.78), p(0.72, 0.28)], st);
                painter.line_segment([p(0.72, 0.14), p(0.72, 0.42)], sa);
                painter.line_segment([p(0.58, 0.28), p(0.86, 0.28)], sa);
            }
            IconId::ToolLasso => {
                painter.circle_stroke(p(0.48, 0.46), rect.width() * 0.26, st);
                painter.line_segment([p(0.46, 0.72), p(0.72, 0.84)], st);
            }
            IconId::ToolLine => {
                painter.line_segment([p(0.20, 0.78), p(0.80, 0.22)], st);
            }
            IconId::ToolRectangle => {
                painter.rect_stroke(Rect::from_center_size(rect.center(), rect.size() * 0.60), Rounding::same(1.0), st);
            }
            IconId::ToolCircle => {
                painter.circle_stroke(rect.center(), rect.width().min(rect.height()) * 0.30, st);
            }
            IconId::ToolEyedropper => {
                painter.line_segment([p(0.26, 0.74), p(0.70, 0.30)], st);
                painter.circle_stroke(p(0.72, 0.26), sw * 1.5, st);
            }
            IconId::ToolText => {
                painter.line_segment([p(0.22, 0.24), p(0.78, 0.24)], st);
                painter.line_segment([p(0.50, 0.24), p(0.50, 0.78)], st);
            }
            IconId::ToolRigBones => {
                painter.line_segment([p(0.26, 0.74), p(0.74, 0.26)], st);
                painter.circle_stroke(p(0.24, 0.76), sw * 1.3, st);
                painter.circle_stroke(p(0.76, 0.24), sw * 1.3, st);
            }
            IconId::ToolSelectionArrow => {
                painter.line_segment([p(0.32, 0.18), p(0.32, 0.80)], st);
                painter.line_segment([p(0.32, 0.18), p(0.76, 0.58)], st);
                painter.line_segment([p(0.76, 0.58), p(0.50, 0.60)], st);
                painter.line_segment([p(0.50, 0.60), p(0.32, 0.80)], st);
            }
        }
    }
}
