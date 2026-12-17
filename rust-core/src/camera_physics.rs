/// Pure Rust 3D orbital camera physics, axis-locked gizmo math, realtime stylus stabilizer,
/// and 2D layer keyframe tween evaluator.

#[inline]
fn clean_f32(v: f32, fallback: f32) -> f32 {
    if v.is_finite() { v } else { fallback }
}

/// Semi-implicit Euler + exponential damping for smooth 3D viewport orbit/pan/zoom inertia.
/// Returns `[yaw_deg, pitch_deg, zoom, pan_x, pan_y, vel_yaw, vel_pitch, vel_zoom, vel_pan_x, vel_pan_y]`.
pub fn step_orbit_camera_physics(
    yaw_deg: f32,
    pitch_deg: f32,
    zoom: f32,
    pan_x: f32,
    pan_y: f32,
    vel_yaw: f32,
    vel_pitch: f32,
    vel_zoom: f32,
    vel_pan_x: f32,
    vel_pan_y: f32,
    dt_sec: f32,
    damping: f32,
) -> [f32; 10] {
    let dt = clean_f32(dt_sec, 1.0 / 60.0).clamp(0.0005, 0.08);
    let damp = clean_f32(damping, 6.5).clamp(0.5, 30.0);
    let decay = (-damp * dt).exp();

    let mut vy = clean_f32(vel_yaw, 0.0).clamp(-720.0, 720.0) * decay;
    let mut vp = clean_f32(vel_pitch, 0.0).clamp(-540.0, 540.0) * decay;
    let mut vz = clean_f32(vel_zoom, 0.0).clamp(-12.0, 12.0) * decay;
    let mut vpx = clean_f32(vel_pan_x, 0.0).clamp(-4000.0, 4000.0) * decay;
    let mut vpy = clean_f32(vel_pan_y, 0.0).clamp(-4000.0, 4000.0) * decay;

    if vy.abs() < 0.005 { vy = 0.0; }
    if vp.abs() < 0.005 { vp = 0.0; }
    if vz.abs() < 0.0005 { vz = 0.0; }
    if vpx.abs() < 0.02 { vpx = 0.0; }
    if vpy.abs() < 0.02 { vpy = 0.0; }

    let mut next_yaw = (clean_f32(yaw_deg, 0.0) + vy * dt) % 360.0;
    if next_yaw > 180.0 { next_yaw -= 360.0; }
    if next_yaw < -180.0 { next_yaw += 360.0; }

    let next_pitch = (clean_f32(pitch_deg, 18.0) + vp * dt).clamp(-88.0, 88.0);
    let next_zoom = (clean_f32(zoom, 1.0) + vz * dt).clamp(0.15, 6.0);
    let next_pan_x = (clean_f32(pan_x, 0.0) + vpx * dt).clamp(-5000.0, 5000.0);
    let next_pan_y = (clean_f32(pan_y, 0.0) + vpy * dt).clamp(-5000.0, 5000.0);

    [
        next_yaw, next_pitch, next_zoom, next_pan_x, next_pan_y,
        vy, vp, vz, vpx, vpy,
    ]
}

/// Projects 2D pointer delta `(screen_dx, screen_dy)` onto the locked 3D world axis
/// (`0 = Free, 1 = X, 2 = Y, 3 = Z`) using screen-space projections of unit X/Y/Z axes.
/// `mode`: `0 = Move, 1 = Rotate, 2 = Scale`. Returns `[dx, dy, dz]`.
pub fn solve_axis_locked_gizmo_delta(
    mode: i32,
    axis_lock: i32,
    screen_dx: f32,
    screen_dy: f32,
    axis_x_dx: f32,
    axis_x_dy: f32,
    axis_y_dx: f32,
    axis_y_dy: f32,
    axis_z_dx: f32,
    axis_z_dy: f32,
) -> [f32; 3] {
    let sdx = clean_f32(screen_dx, 0.0);
    let sdy = clean_f32(screen_dy, 0.0);

    let gain = match mode {
        1 => 0.45,   // rotate sensitivity
        2 => 0.005,  // scale sensitivity
        _ => 1.0,    // translate sensitivity
    };

    if axis_lock == 0 {
        return match mode {
            1 => [sdy * gain, sdx * gain, 0.0],
            2 => {
                let uniform = (sdx - sdy) * gain;
                [uniform, uniform, uniform]
            }
            _ => [sdx, sdy, 0.0],
        };
    }

    let (ax, ay) = match axis_lock {
        1 => (clean_f32(axis_x_dx, 1.0), clean_f32(axis_x_dy, 0.0)),
        2 => (clean_f32(axis_y_dx, 0.0), clean_f32(axis_y_dy, -1.0)),
        3 => (clean_f32(axis_z_dx, 0.6), clean_f32(axis_z_dy, 0.4)),
        _ => (1.0, 0.0),
    };

    let len2 = ax * ax + ay * ay;
    let proj = if len2 > 1e-4 {
        let len = len2.sqrt();
        ((sdx * ax + sdy * ay) / len) * gain
    } else {
        (sdx - sdy) * 0.5 * gain
    };

    match axis_lock {
        1 => [proj, 0.0, 0.0],
        2 => [0.0, proj, 0.0],
        3 => [0.0, 0.0, proj],
        _ => [sdx * gain, sdy * gain, 0.0],
    }
}

/// Adaptive Lazy-Mouse cord + velocity-attenuated realtime stylus stabilizer.
/// `stabilizer_level`: 0..10 (0 = off, 10 = ultra-heavy ink smoothing).
pub fn stabilize_realtime_stylus_point(
    prev_x: f32,
    prev_y: f32,
    raw_x: f32,
    raw_y: f32,
    velocity_px: f32,
    stabilizer_level: i32,
    lazy_radius_px: f32,
) -> [f32; 2] {
    let px = clean_f32(prev_x, raw_x);
    let py = clean_f32(prev_y, raw_y);
    let rx = clean_f32(raw_x, px);
    let ry = clean_f32(raw_y, py);
    let lvl = stabilizer_level.clamp(0, 10);
    if lvl <= 0 {
        return [rx, ry];
    }

    let dx = rx - px;
    let dy = ry - py;
    let dist = (dx * dx + dy * dy).sqrt();
    if dist < 1e-4 {
        return [px, py];
    }

    let lazy_r = clean_f32(lazy_radius_px, 0.0).clamp(0.0, 64.0);
    let mut target_x = rx;
    let mut target_y = ry;
    if lazy_r > 0.5 {
        if dist <= lazy_r {
            return [px, py];
        }
        // Pull tip smoothly at the edge of the lazy string
        let pull = (dist - lazy_r) / dist;
        target_x = px + dx * pull;
        target_y = py + dy * pull;
    }

    let vel = clean_f32(velocity_px, 0.0).max(0.0);
    // Higher stabilizer lowers alpha; faster strokes slightly increase responsiveness to avoid lag
    let base_alpha = (1.0 - (lvl as f32 * 0.082)).clamp(0.12, 0.96);
    let vel_boost = (vel / 48.0).clamp(0.0, 0.25);
    let alpha = (base_alpha + vel_boost * (1.0 - base_alpha)).clamp(0.12, 0.98);

    [
        px + (target_x - px) * alpha,
        py + (target_y - py) * alpha,
    ]
}

#[inline]
fn cubic_bezier_1d(t: f32, p1: f32, p2: f32) -> f32 {
    let u = 1.0 - t;
    3.0 * u * u * t * p1 + 3.0 * u * t * t * p2 + t * t * t
}

fn solve_cubic_bezier_y(x_target: f32, p1x: f32, p1y: f32, p2x: f32, p2y: f32) -> f32 {
    let x = x_target.clamp(0.0, 1.0);
    let x1 = p1x.clamp(0.0, 1.0);
    let x2 = p2x.clamp(0.0, 1.0);
    let mut lo = 0.0f32;
    let mut hi = 1.0f32;
    let mut mid = x;
    for _ in 0..10 {
        mid = 0.5 * (lo + hi);
        let bx = cubic_bezier_1d(mid, x1, x2);
        if bx < x {
            lo = mid;
        } else {
            hi = mid;
        }
    }
    cubic_bezier_1d(mid, p1y, p2y).clamp(-0.25, 1.25)
}

/// Evaluates 2D layer transform keyframe track at `tick_float`.
/// `kfs_flat`: stride-12 `[frameIndex, x, y, scaleX, scaleY, rotZ, opacity, easingId, p1x, p1y, p2x, p2y]`.
/// `easingId`: `0 = LINEAR, 1 = EASE_IN, 2 = EASE_OUT, 3 = EASE_IN_OUT, 4 = STEP, 5 = BEZIER`.
/// Returns `[x, y, scaleX, scaleY, rotZ, opacity, valid_flag (1.0 or 0.0)]`.
pub fn eval_layer_2d_tween(kfs_flat: &[f32], tick_float: f32, auto_interp: bool) -> [f32; 7] {
    let n = kfs_flat.len() / 12;
    if n == 0 {
        return [0.0, 0.0, 1.0, 1.0, 0.0, 1.0, 0.0];
    }

    // Assume mostly sorted, find bracketing keyframes safely
    let tf = clean_f32(tick_float, 0.0);
    let mut first_idx = 0usize;
    let mut last_idx = 0usize;
    for i in 0..n {
        if kfs_flat[i * 12] < kfs_flat[first_idx * 12] {
            first_idx = i;
        }
        if kfs_flat[i * 12] > kfs_flat[last_idx * 12] {
            last_idx = i;
        }
    }

    if tf <= kfs_flat[first_idx * 12] {
        let b = first_idx * 12;
        return [kfs_flat[b + 1], kfs_flat[b + 2], kfs_flat[b + 3], kfs_flat[b + 4], kfs_flat[b + 5], kfs_flat[b + 6], 1.0];
    }
    if tf >= kfs_flat[last_idx * 12] {
        let b = last_idx * 12;
        return [kfs_flat[b + 1], kfs_flat[b + 2], kfs_flat[b + 3], kfs_flat[b + 4], kfs_flat[b + 5], kfs_flat[b + 6], 1.0];
    }

    let mut left_idx = first_idx;
    let mut right_idx = last_idx;
    for i in 0..n {
        let f = kfs_flat[i * 12];
        if f <= tf && f >= kfs_flat[left_idx * 12] {
            left_idx = i;
        }
        if f >= tf && f <= kfs_flat[right_idx * 12] {
            right_idx = i;
        }
    }

    let lb = left_idx * 12;
    let rb = right_idx * 12;
    let lf = kfs_flat[lb];
    let rf = kfs_flat[rb];
    if left_idx == right_idx || (rf - lf).abs() < 1e-4 {
        return [kfs_flat[lb + 1], kfs_flat[lb + 2], kfs_flat[lb + 3], kfs_flat[lb + 4], kfs_flat[lb + 5], kfs_flat[lb + 6], 1.0];
    }

    let easing = kfs_flat[lb + 7].round() as i32;
    if !auto_interp || easing == 4 {
        return [kfs_flat[lb + 1], kfs_flat[lb + 2], kfs_flat[lb + 3], kfs_flat[lb + 4], kfs_flat[lb + 5], kfs_flat[lb + 6], 1.0];
    }

    let u = ((tf - lf) / (rf - lf)).clamp(0.0, 1.0);
    let t = match easing {
        1 => u * u,
        2 => 1.0 - (1.0 - u) * (1.0 - u),
        3 => u * u * (3.0 - 2.0 * u),
        5 => solve_cubic_bezier_y(u, kfs_flat[lb + 8], kfs_flat[lb + 9], kfs_flat[lb + 10], kfs_flat[lb + 11]),
        _ => u,
    };

    let lerp = |a: f32, b: f32| -> f32 { a + (b - a) * t };
    [
        lerp(kfs_flat[lb + 1], kfs_flat[rb + 1]),
        lerp(kfs_flat[lb + 2], kfs_flat[rb + 2]),
        lerp(kfs_flat[lb + 3], kfs_flat[rb + 3]),
        lerp(kfs_flat[lb + 4], kfs_flat[rb + 4]),
        lerp(kfs_flat[lb + 5], kfs_flat[rb + 5]),
        lerp(kfs_flat[lb + 6], kfs_flat[rb + 6]).clamp(0.0, 1.0),
        1.0,
    ]
}
