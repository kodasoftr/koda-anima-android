//! Pure-Rust vector icon painter transcribing Kodanima Android icons
//! (K logo, Create Paper, Import Papers, 3-Wheels, all 15 tools, transport & studio actions).

use egui::{Color32, Painter, Pos2, Rect, Rounding, Stroke, Vec2};

use crate::models::ToolType;

pub fn draw_k_logo(painter: &Painter, rect: Rect, accent: Color32, fg: Color32) {
    painter.rect_filled(rect, Rounding::same(rect.width() * 0.24), accent);
    let p = |fx: f32, fy: f32| Pos2::new(rect.left() + rect.width() * fx, rect.top() + rect.height() * fy);
    let sw = (rect.width() * 0.13).max(2.0);
    let st = Stroke::new(sw, fg);
    painter.line_segment([p(0.30, 0.22), p(0.30, 0.78)], st);
    painter.line_segment([p(0.72, 0.22), p(0.32, 0.52)], st);
    painter.line_segment([p(0.42, 0.44), p(0.74, 0.78)], st);
}

pub fn draw_paper_create_icon(painter: &Painter, rect: Rect, color: Color32, accent: Color32) {
    let s = Stroke::new((rect.width() * 0.055).max(1.5), color);
    let w = rect.width() * 0.58;
    let h = rect.height() * 0.74;
    let doc = Rect::from_center_size(rect.center(), Vec2::new(w, h));
    painter.rect_stroke(doc, Rounding::same(4.0), s);
    let c = doc.center();
    let r = w * 0.24;
    let plus = Stroke::new((rect.width() * 0.065).max(1.8), accent);
    painter.line_segment([Pos2::new(c.x - r, c.y), Pos2::new(c.x + r, c.y)], plus);
    painter.line_segment([Pos2::new(c.x, c.y - r), Pos2::new(c.x, c.y + r)], plus);
}

pub fn draw_papers_import_icon(painter: &Painter, rect: Rect, color: Color32, accent: Color32) {
    let s = Stroke::new((rect.width() * 0.055).max(1.5), color);
    let w = rect.width() * 0.50;
    let h = rect.height() * 0.64;
    let back = Rect::from_center_size(rect.center() + Vec2::new(-rect.width() * 0.08, -rect.height() * 0.06), Vec2::new(w, h));
    let front = Rect::from_center_size(rect.center() + Vec2::new(rect.width() * 0.07, rect.height() * 0.06), Vec2::new(w, h));
    painter.rect_stroke(back, Rounding::same(3.0), s);
    painter.rect_filled(front, Rounding::same(3.0), Color32::from_rgba_unmultiplied(color.r(), color.g(), color.b(), 20));
    painter.rect_stroke(front, Rounding::same(3.0), s);
    let a = Stroke::new((rect.width() * 0.06).max(1.6), accent);
    let cx = front.center().x;
    painter.line_segment([Pos2::new(cx, front.top() + h * 0.20), Pos2::new(cx, front.top() + h * 0.72)], a);
    painter.line_segment([Pos2::new(cx - w * 0.22, front.top() + h * 0.52), Pos2::new(cx, front.top() + h * 0.74)], a);
    painter.line_segment([Pos2::new(cx + w * 0.22, front.top() + h * 0.52), Pos2::new(cx, front.top() + h * 0.74)], a);
}

pub fn draw_three_wheels_icon(painter: &Painter, rect: Rect) {
    let r = rect.width().min(rect.height()) * 0.22;
    let c = rect.center();
    painter.circle_filled(c + Vec2::new(0.0, -r * 0.72), r, Color32::from_rgb(0x98, 0x7E, 0xDC));
    painter.circle_filled(c + Vec2::new(-r * 0.75, r * 0.55), r, Color32::from_rgb(0x00, 0xE5, 0xFF));
    painter.circle_filled(c + Vec2::new(r * 0.75, r * 0.55), r, Color32::from_rgb(0xFF, 0x5E, 0x7E));
}

pub fn draw_tool_icon(painter: &Painter, rect: Rect, tool: ToolType, color: Color32) {
    let p = |fx: f32, fy: f32| Pos2::new(rect.left() + rect.width() * fx, rect.top() + rect.height() * fy);
    let sw = (rect.width().min(rect.height()) * 0.085).max(1.3);
    let st = Stroke::new(sw, color);
    match tool {
        ToolType::Pen => {
            painter.line_segment([p(0.22, 0.78), p(0.76, 0.24)], st);
            painter.circle_filled(p(0.20, 0.80), sw * 0.9, color);
            painter.line_segment([p(0.60, 0.20), p(0.80, 0.40)], st);
        }
        ToolType::Pencil => {
            painter.line_segment([p(0.24, 0.76), p(0.72, 0.22)], st);
            painter.line_segment([p(0.30, 0.82), p(0.78, 0.28)], st);
            painter.line_segment([p(0.20, 0.82), p(0.28, 0.72)], st);
        }
        ToolType::BezierPen => {
            painter.line_segment([p(0.18, 0.72), p(0.50, 0.26)], st);
            painter.line_segment([p(0.50, 0.26), p(0.82, 0.72)], st);
            painter.circle_filled(p(0.50, 0.26), sw * 1.4, color);
            painter.rect_stroke(Rect::from_center_size(p(0.18, 0.72), Vec2::splat(sw * 2.5)), Rounding::ZERO, st);
            painter.rect_stroke(Rect::from_center_size(p(0.82, 0.72), Vec2::splat(sw * 2.5)), Rounding::ZERO, st);
        }
        ToolType::Brush => {
            painter.line_segment([p(0.36, 0.62), p(0.78, 0.20)], st);
            painter.circle_filled(p(0.28, 0.70), rect.width() * 0.14, color);
        }
        ToolType::Eraser => {
            let r = Rect::from_center_size(rect.center(), rect.size() * 0.56);
            painter.rect_stroke(r, Rounding::same(2.0), st);
            painter.line_segment([Pos2::new(r.left(), r.center().y), Pos2::new(r.right(), r.center().y)], st);
        }
        ToolType::Bucket => {
            painter.line_segment([p(0.24, 0.48), p(0.56, 0.22)], st);
            painter.line_segment([p(0.56, 0.22), p(0.78, 0.54)], st);
            painter.line_segment([p(0.78, 0.54), p(0.42, 0.78)], st);
            painter.line_segment([p(0.42, 0.78), p(0.24, 0.48)], st);
            painter.circle_filled(p(0.80, 0.76), sw * 1.4, color);
        }
        ToolType::MagicWand => {
            painter.line_segment([p(0.22, 0.78), p(0.72, 0.28)], st);
            painter.line_segment([p(0.72, 0.14), p(0.72, 0.42)], st);
            painter.line_segment([p(0.58, 0.28), p(0.86, 0.28)], st);
        }
        ToolType::Lasso => {
            painter.circle_stroke(p(0.48, 0.46), rect.width() * 0.26, st);
            painter.line_segment([p(0.46, 0.72), p(0.72, 0.84)], st);
        }
        ToolType::Line => {
            painter.line_segment([p(0.20, 0.78), p(0.80, 0.22)], st);
        }
        ToolType::Rectangle => {
            painter.rect_stroke(Rect::from_center_size(rect.center(), rect.size() * 0.60), Rounding::same(1.0), st);
        }
        ToolType::Circle => {
            painter.circle_stroke(rect.center(), rect.width().min(rect.height()) * 0.30, st);
        }
        ToolType::Eyedropper => {
            painter.line_segment([p(0.26, 0.74), p(0.70, 0.30)], st);
            painter.circle_stroke(p(0.72, 0.26), sw * 1.5, st);
        }
        ToolType::Text => {
            painter.line_segment([p(0.22, 0.24), p(0.78, 0.24)], st);
            painter.line_segment([p(0.50, 0.24), p(0.50, 0.78)], st);
        }
        ToolType::RigBones => {
            painter.line_segment([p(0.26, 0.74), p(0.74, 0.26)], st);
            painter.circle_stroke(p(0.24, 0.76), sw * 1.3, st);
            painter.circle_stroke(p(0.76, 0.24), sw * 1.3, st);
        }
        ToolType::SelectionArrow => {
            painter.line_segment([p(0.32, 0.18), p(0.32, 0.80)], st);
            painter.line_segment([p(0.32, 0.18), p(0.76, 0.58)], st);
            painter.line_segment([p(0.76, 0.58), p(0.50, 0.60)], st);
            painter.line_segment([p(0.50, 0.60), p(0.32, 0.80)], st);
        }
    }
}

pub fn draw_play_icon(painter: &Painter, rect: Rect, color: Color32, playing: bool) {
    if playing {
        let w = rect.width() * 0.18;
        let h = rect.height() * 0.58;
        painter.rect_filled(Rect::from_center_size(rect.center() + Vec2::new(-w * 0.9, 0.0), Vec2::new(w, h)), Rounding::same(1.0), color);
        painter.rect_filled(Rect::from_center_size(rect.center() + Vec2::new(w * 0.9, 0.0), Vec2::new(w, h)), Rounding::same(1.0), color);
    } else {
        let pts = vec![
            Pos2::new(rect.left() + rect.width() * 0.28, rect.top() + rect.height() * 0.20),
            Pos2::new(rect.right() - rect.width() * 0.20, rect.center().y),
            Pos2::new(rect.left() + rect.width() * 0.28, rect.bottom() - rect.height() * 0.20),
        ];
        painter.add(egui::Shape::convex_polygon(pts, color, Stroke::NONE));
    }
}
