/// 2D Dual Quaternion + Bendy-Bone Quadratic Spline Skinning engine.
/// Evaluates smooth volume-preserving "Rubber Hose" skeletal deformation over 2D triangle meshes.

#[derive(Debug, Clone, Copy)]
pub struct RigBonePose {
    pub rest_hx: f32,
    pub rest_hy: f32,
    pub rest_tx: f32,
    pub rest_ty: f32,
    pub pose_hx: f32,
    pub pose_hy: f32,
    pub pose_tx: f32,
    pub pose_ty: f32,
    pub curvature: f32,
}

#[inline]
fn dist_point_to_segment(px: f32, py: f32, ax: f32, ay: f32, bx: f32, by: f32) -> (f32, f32) {
    let abx = bx - ax;
    let aby = by - ay;
    let len2 = abx * abx + aby * aby;
    if len2 <= 1e-6 {
        let dx = px - ax;
        let dy = py - ay;
        return ((dx * dx + dy * dy).sqrt(), 0.0);
    }
    let t = (((px - ax) * abx + (py - ay) * aby) / len2).clamp(0.0, 1.0);
    let cx = ax + abx * t;
    let cy = ay + aby * t;
    let dx = px - cx;
    let dy = py - cy;
    ((dx * dx + dy * dy).sqrt(), t)
}

/// Evaluates a Bendy-Bone point & unit tangent at parameter `t` in `[0.0, 1.0]`
/// along the quadratic Bézier curve bent perpendicularly by `curvature`.
#[inline]
fn eval_bendy_spline(
    hx: f32,
    hy: f32,
    tx: f32,
    ty: f32,
    curvature: f32,
    t: f32,
) -> (f32, f32, f32, f32) {
    let dx = tx - hx;
    let dy = ty - hy;
    let len = (dx * dx + dy * dy).sqrt().max(1e-4);
    let nx = -dy / len;
    let ny = dx / len;
    let mx = 0.5 * (hx + tx) + nx * curvature;
    let my = 0.5 * (hy + ty) + ny * curvature;

    let omt = 1.0 - t;
    let px = omt * omt * hx + 2.0 * omt * t * mx + t * t * tx;
    let py = omt * omt * hy + 2.0 * omt * t * my + t * t * ty;

    let dpx = 2.0 * omt * (mx - hx) + 2.0 * t * (tx - mx);
    let dpy = 2.0 * omt * (my - hy) + 2.0 * t * (ty - my);
    let dlen = (dpx * dpx + dpy * dpy).sqrt().max(1e-4);
    (px, py, dpx / dlen, dpy / dlen)
}

/// 2D Dual-Quaternion skinning helper for planar Z-axis rotation `theta` and translation `(tx, ty)`.
/// `real = (cos(theta/2), sin(theta/2))`, `dual = 0.5 * (-ty*s + tx*c? ...)` represented cleanly
/// for planar transforms while ensuring shortest-arc hemisphere alignment between blended bones.
#[inline]
fn planar_dq_from_angle_trans(angle: f32, tx: f32, ty: f32) -> [f32; 4] {
    let half = angle * 0.5;
    let c = half.cos();
    let s = half.sin();
    // Dual part representing translation (tx, ty) on planar rotation around Z:
    let dw = -0.5 * 0.0;
    let _ = dw;
    let dx = 0.5 * (tx * c + ty * s);
    let dy = 0.5 * (ty * c - tx * s);
    [c, s, dx, dy]
}

#[inline]
fn apply_planar_dq(dq: [f32; 4], x: f32, y: f32) -> (f32, f32) {
    let c = dq[0];
    let s = dq[1];
    let dx = dq[2];
    let dy = dq[3];
    let norm = (c * c + s * s).sqrt().max(1e-6);
    let cn = c / norm;
    let sn = s / norm;
    let dxn = dx / norm;
    let dyn_ = dy / norm;

    // Reconstruct angle cos(theta)=cn^2 - sn^2, sin(theta)=2*cn*sn
    let rot_c = cn * cn - sn * sn;
    let rot_s = 2.0 * cn * sn;
    // Translation t = 2 * dual * conj(real)
    let tx = 2.0 * (dxn * cn - dyn_ * sn);
    let ty = 2.0 * (dxn * sn + dyn_ * cn);

    (x * rot_c - y * rot_s + tx, x * rot_s + y * rot_c + ty)
}

/// Computes automatic inverse-distance weights `out_weights` (sized `vertex_count * bone_count`)
/// whenever custom weight painting is absent or empty.
pub fn compute_auto_inverse_distance_weights(
    rest_xy: &[f32],
    bones: &[RigBonePose],
    out_weights: &mut Vec<f32>,
) -> bool {
    let v_count = rest_xy.len() / 2;
    let b_count = bones.len();
    if v_count == 0 || b_count == 0 {
        return false;
    }
    out_weights.clear();
    out_weights.resize(v_count * b_count, 0.0);

    for vi in 0..v_count {
        let vx = rest_xy[vi * 2];
        let vy = rest_xy[vi * 2 + 1];
        let mut sum = 0.0f32;
        for (bi, b) in bones.iter().enumerate() {
            let (dist, _) = dist_point_to_segment(vx, vy, b.rest_hx, b.rest_hy, b.rest_tx, b.rest_ty);
            let w = 1.0 / (dist + 6.0).powi(2);
            if let Some(slot) = out_weights.get_mut(vi * b_count + bi) {
                *slot = w;
            }
            sum += w;
        }
        if sum > 1e-6 {
            for bi in 0..b_count {
                if let Some(slot) = out_weights.get_mut(vi * b_count + bi) {
                    *slot /= sum;
                }
            }
        }
    }
    true
}

/// Deforms 2D mesh vertices using Bendy-Bone spline tangent frames + Dual Quaternion Blending.
/// `weights_opt`: if empty or mismatched length, automatic inverse-distance weights are computed.
pub fn deform_mesh_dual_quaternion(
    rest_xy: &[f32],
    bones: &[RigBonePose],
    weights_opt: &[f32],
    out_xy: &mut Vec<f32>,
) -> bool {
    let v_count = rest_xy.len() / 2;
    let b_count = bones.len();
    if v_count == 0 {
        return false;
    }
    out_xy.clear();
    out_xy.resize(v_count * 2, 0.0);
    if b_count == 0 {
        out_xy.copy_from_slice(&rest_xy[..v_count * 2]);
        return true;
    }

    let auto_weights;
    let weights: &[f32] = if weights_opt.len() >= v_count * b_count {
        weights_opt
    } else {
        let mut w_buf = Vec::new();
        if !compute_auto_inverse_distance_weights(rest_xy, bones, &mut w_buf) {
            return false;
        }
        auto_weights = w_buf;
        &auto_weights
    };

    for vi in 0..v_count {
        let vx = rest_xy[vi * 2];
        let vy = rest_xy[vi * 2 + 1];

        let mut blend_dq = [0.0f32; 4];
        let mut has_ref = false;
        let mut ref_c = 1.0f32;
        let mut ref_s = 0.0f32;
        let mut total_w = 0.0f32;

        for (bi, b) in bones.iter().enumerate() {
            let w = weights.get(vi * b_count + bi).copied().unwrap_or(0.0);
            if w <= 1e-5 {
                continue;
            }
            let (_, t) = dist_point_to_segment(vx, vy, b.rest_hx, b.rest_hy, b.rest_tx, b.rest_ty);

            // Rest frame along straight bone axis
            let rdx = b.rest_tx - b.rest_hx;
            let rdy = b.rest_ty - b.rest_hy;
            let r_len = (rdx * rdx + rdy * rdy).sqrt().max(1e-4);
            let r_ux = rdx / r_len;
            let r_uy = rdy / r_len;
            let rest_ang = r_uy.atan2(r_ux);
            let rest_px = b.rest_hx + rdx * t;
            let rest_py = b.rest_hy + rdy * t;

            // Posed Bendy-Bone frame along quadratic spline at parameter `t`
            let (pose_px, pose_py, p_ux, p_uy) = eval_bendy_spline(
                b.pose_hx,
                b.pose_hy,
                b.pose_tx,
                b.pose_ty,
                b.curvature,
                t,
            );
            let pose_ang = p_uy.atan2(p_ux);
            let delta_ang = pose_ang - rest_ang;

            // Translation so `rest_p` maps cleanly to `pose_p` under rotation `delta_ang`
            let dc = delta_ang.cos();
            let ds = delta_ang.sin();
            let rx_p = rest_px * dc - rest_py * ds;
            let ry_p = rest_px * ds + rest_py * dc;
            let tx = pose_px - rx_p;
            let ty = pose_py - ry_p;

            let mut dq = planar_dq_from_angle_trans(delta_ang, tx, ty);
            if !has_ref {
                has_ref = true;
                ref_c = dq[0];
                ref_s = dq[1];
            } else if dq[0] * ref_c + dq[1] * ref_s < 0.0 {
                // Shortest-path hemisphere flip
                dq[0] = -dq[0];
                dq[1] = -dq[1];
                dq[2] = -dq[2];
                dq[3] = -dq[3];
            }

            blend_dq[0] += dq[0] * w;
            blend_dq[1] += dq[1] * w;
            blend_dq[2] += dq[2] * w;
            blend_dq[3] += dq[3] * w;
            total_w += w;
        }

        let (ox, oy) = if total_w > 1e-5 {
            apply_planar_dq(blend_dq, vx, vy)
        } else {
            (vx, vy)
        };
        if let Some(sx) = out_xy.get_mut(vi * 2) {
            *sx = ox;
        }
        if let Some(sy) = out_xy.get_mut(vi * 2 + 1) {
            *sy = oy;
        }
    }

    true
}
