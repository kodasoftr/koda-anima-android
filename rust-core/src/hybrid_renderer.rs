use glam::{Mat4, Vec3, Vec4};
use tiny_skia::{Color, FillRule, LineCap, LineJoin, Paint, PathBuilder, Pixmap, Stroke, Transform};

#[derive(Debug, Clone, Copy, PartialEq)]
pub struct Vertex3DUv {
    pub x: f32,
    pub y: f32,
    pub z: f32,
    pub u: f32,
    pub v: f32,
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub struct ClippedScreenVertex {
    pub sx: f32,
    pub sy: f32,
    pub cam_z: f32,
    pub u: f32,
    pub v: f32,
}

#[derive(Debug, Clone)]
pub struct VectorStroke2D {
    pub argb_color: u32,
    pub brush_size: f32,
    pub opacity: f32,
    pub points: Vec<[f32; 3]>, // [x, y, pressure]
}

#[derive(Debug, Clone, PartialEq)]
pub enum HybridRenderError {
    InvalidViewportDimensions,
    BehindNearPlane,
    RasterAllocationFailed,
}

impl std::fmt::Display for HybridRenderError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            HybridRenderError::InvalidViewportDimensions => write!(f, "Invalid hybrid 2D/3D viewport dimensions"),
            HybridRenderError::BehindNearPlane => write!(f, "Layer plane completely behind camera near plane"),
            HybridRenderError::RasterAllocationFailed => write!(f, "Failed to allocate tiny-skia pixmap"),
        }
    }
}

impl std::error::Error for HybridRenderError {}

/// Unified 4x4 Model-View-Projection matrix synchronized between 2D layer planes and 3D stage meshes.
pub fn build_stage_mvp(
    yaw_deg: f32,
    pitch_deg: f32,
    roll_deg: f32,
    pan_x: f32,
    pan_y: f32,
    focal_px: f32,
    viewport_w: f32,
    viewport_h: f32,
) -> Mat4 {
    let yaw = yaw_deg.to_radians();
    let pitch = pitch_deg.to_radians();
    let roll = roll_deg.to_radians();

    let rot_y = Mat4::from_rotation_y(yaw);
    let rot_x = Mat4::from_rotation_x(pitch);
    let rot_z = Mat4::from_rotation_z(roll);
    let translate = Mat4::from_translation(Vec3::new(pan_x, pan_y, focal_px));
    let ortho_center = Mat4::from_translation(Vec3::new(viewport_w * 0.5, viewport_h * 0.5, 0.0));
    ortho_center * translate * rot_z * rot_x * rot_y
}

/// Transforms a 3D plane point into camera-relative view space (matching Stage3D orbit convention).
#[inline]
pub fn transform_to_camera_space(
    wx: f32,
    wy: f32,
    wz: f32,
    cos_y: f32,
    sin_y: f32,
    cos_p: f32,
    sin_p: f32,
    focal: f32,
) -> (f32, f32, f32) {
    let rx = wx * cos_y - wz * sin_y;
    let rz = wx * sin_y + wz * cos_y;
    let ry = wy * cos_p - rz * sin_p;
    let zz = wy * sin_p + rz * cos_p;
    (rx, ry, focal + zz)
}

/// Sutherland-Hodgman 3D near-plane polygon clipper (`cam_z >= near_z`).
/// Eliminates perspective sign-flips, bow-tie homographies, and duplicate out-of-bounds ghosting
/// when zooming the camera close to any 2D layer plane and orbiting in 3D space.
pub fn clip_quad_near_plane(
    quad: &[Vertex3DUv; 4],
    yaw_deg: f32,
    pitch_deg: f32,
    focal: f32,
    vp_cx: f32,
    vp_cy: f32,
    near_z: f32,
) -> Result<Vec<ClippedScreenVertex>, HybridRenderError> {
    if focal <= 1.0 || near_z <= 1.0 {
        return Err(HybridRenderError::InvalidViewportDimensions);
    }
    let yaw = (yaw_deg as f64).to_radians();
    let pitch = (pitch_deg as f64).to_radians();
    let cos_y = yaw.cos() as f32;
    let sin_y = yaw.sin() as f32;
    let cos_p = pitch.cos() as f32;
    let sin_p = pitch.sin() as f32;

    #[derive(Clone, Copy)]
    struct CamVert {
        cx: f32,
        cy: f32,
        cz: f32,
        u: f32,
        v: f32,
    }

    let mut poly: Vec<CamVert> = quad
        .iter()
        .map(|vt| {
            let (cx, cy, cz) = transform_to_camera_space(
                vt.x, vt.y, vt.z, cos_y, sin_y, cos_p, sin_p, focal,
            );
            CamVert { cx, cy, cz, u: vt.u, v: vt.v }
        })
        .collect();

    if poly.is_empty() {
        return Err(HybridRenderError::BehindNearPlane);
    }

    let mut clipped = Vec::with_capacity(8);
    let len = poly.len();
    for i in 0..len {
        let Some(&cur) = poly.get(i) else { continue };
        let Some(&prev) = poly.get((i + len - 1) % len) else { continue };
        let cur_in = cur.cz >= near_z;
        let prev_in = prev.cz >= near_z;

        if cur_in != prev_in {
            let denom = cur.cz - prev.cz;
            let t = if denom.abs() > 1e-5 {
                ((near_z - prev.cz) / denom).clamp(0.0, 1.0)
            } else {
                0.5
            };
            clipped.push(CamVert {
                cx: prev.cx + (cur.cx - prev.cx) * t,
                cy: prev.cy + (cur.cy - prev.cy) * t,
                cz: near_z,
                u: prev.u + (cur.u - prev.u) * t,
                v: prev.v + (cur.v - prev.v) * t,
            });
        }
        if cur_in {
            clipped.push(cur);
        }
    }
    poly = clipped;
    if poly.len() < 3 {
        return Err(HybridRenderError::BehindNearPlane);
    }

    Ok(poly
        .into_iter()
        .map(|cv| {
            let persp = focal / cv.cz.max(near_z);
            ClippedScreenVertex {
                sx: vp_cx + cv.cx * persp,
                sy: vp_cy + cv.cy * persp,
                cam_z: cv.cz,
                u: cv.u,
                v: cv.v,
            }
        })
        .collect())
}

/// Rasterizes a unified 2D canvas layer (spanning both interior and seamless off-canvas artwork)
/// into a single hardware-ready RGBA8888 pixel buffer using `tiny-skia`, preventing any dual-plane ghosting.
pub fn rasterize_unified_layer_rgba(
    strokes: &[VectorStroke2D],
    world_min_x: f32,
    world_min_y: f32,
    world_width: f32,
    world_height: f32,
    out_w: u32,
    out_h: u32,
) -> Result<Vec<u32>, HybridRenderError> {
    if out_w == 0 || out_h == 0 || world_width <= 0.0 || world_height <= 0.0 {
        return Err(HybridRenderError::InvalidViewportDimensions);
    }
    let mut pixmap = Pixmap::new(out_w, out_h).ok_or(HybridRenderError::RasterAllocationFailed)?;
    let sx = out_w as f32 / world_width;
    let sy = out_h as f32 / world_height;
    let transform = Transform::from_translate(-world_min_x, -world_min_y).post_scale(sx, sy);

    for st in strokes {
        let Some(&first) = st.points.first() else {
            continue;
        };
        let a = (((st.argb_color >> 24) & 0xFF) as f32 / 255.0 * st.opacity.clamp(0.0, 1.0))
            .clamp(0.0, 1.0);
        if a <= 0.002 {
            continue;
        }
        let r = ((st.argb_color >> 16) & 0xFF) as u8;
        let g = ((st.argb_color >> 8) & 0xFF) as u8;
        let b = (st.argb_color & 0xFF) as u8;
        let mut paint = Paint::default();
        paint.anti_alias = true;
        paint.set_color(Color::from_rgba8(r, g, b, (a * 255.0).round() as u8));

        if st.points.len() == 1 {
            let rad = (st.brush_size * first[2].clamp(0.1, 2.0) * 0.5).max(0.75);
            if let Some(circle) = PathBuilder::from_circle(first[0], first[1], rad) {
                pixmap.fill_path(&circle, &paint, FillRule::Winding, transform, None);
            }
            continue;
        }

        let mut pb = PathBuilder::new();
        pb.move_to(first[0], first[1]);
        if let Some(rest) = st.points.get(1..) {
            for pair in rest.windows(2) {
                let cur = pair[0];
                let nxt = pair[1];
                pb.quad_to(cur[0], cur[1], (cur[0] + nxt[0]) * 0.5, (cur[1] + nxt[1]) * 0.5);
            }
        }
        if let Some(&last) = st.points.last() {
            pb.line_to(last[0], last[1]);
        }
        if let Some(path) = pb.finish() {
            let stroke_cfg = Stroke {
                width: st.brush_size.max(0.8),
                line_cap: LineCap::Round,
                line_join: LineJoin::Round,
                ..Stroke::default()
            };
            pixmap.stroke_path(&path, &paint, &stroke_cfg, transform, None);
        }
    }

    let rgba = pixmap.data();
    let mut out_argb = Vec::with_capacity((out_w * out_h) as usize);
    for px in rgba.chunks_exact(4) {
        let a = px[3] as u32;
        let (r, g, b) = if a > 0 && a < 255 {
            // Un-premultiply tiny-skia RGBA to Android ARGB8888
            let inv = 255.0 / a as f32;
            (
                ((px[0] as f32 * inv).round() as u32).min(255),
                ((px[1] as f32 * inv).round() as u32).min(255),
                ((px[2] as f32 * inv).round() as u32).min(255),
            )
        } else {
            (px[0] as u32, px[1] as u32, px[2] as u32)
        };
        out_argb.push((a << 24) | (r << 16) | (g << 8) | b);
    }
    Ok(out_argb)
}

/// Projects a 4D point using a unified 4x4 MVP matrix with safe perspective divide.
#[inline]
pub fn project_vec3_mvp(mvp: &Mat4, pos: Vec3) -> Option<[f32; 3]> {
    let v = *mvp * Vec4::new(pos.x, pos.y, pos.z, 1.0);
    if v.w <= 1e-4 {
        None
    } else {
        Some([v.x / v.w, v.y / v.w, v.z])
    }
}
