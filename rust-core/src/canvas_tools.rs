use glam::{Mat3, Vec2};
use std::sync::atomic::{AtomicBool, Ordering};

static FLOOD_FILL_CANCEL_FLAG: AtomicBool = AtomicBool::new(false);

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum CanvasToolsError {
    InvalidDimensions,
    OutOfCanvasBounds,
    Cancelled,
    InvalidGrid,
    UnboundedVoid,
}

pub fn request_cancel_flood_fill() {
    FLOOD_FILL_CANCEL_FLAG.store(true, Ordering::Release);
}

pub fn reset_cancel_flood_fill() {
    FLOOD_FILL_CANCEL_FLAG.store(false, Ordering::Release);
}

pub fn is_flood_fill_cancelled() -> bool {
    FLOOD_FILL_CANCEL_FLAG.load(Ordering::Acquire)
}

#[inline]
pub fn unpremultiply_argb_to_canonical_rgba8(argb: u32) -> [u8; 4] {
    let a = ((argb >> 24) & 0xFF) as u32;
    if a == 0 {
        return [0, 0, 0, 0];
    }
    let pr = ((argb >> 16) & 0xFF) as u32;
    let pg = ((argb >> 8) & 0xFF) as u32;
    let pb = (argb & 0xFF) as u32;
    if a == 255 {
        return [pr as u8, pg as u8, pb as u8, 255];
    }
    // Recover straight unpremultiplied sRGB channels cleanly when GPU/driver premultiplied pixels arrive
    let r = ((pr.saturating_mul(255) + (a >> 1)) / a).min(255) as u8;
    let g = ((pg.saturating_mul(255) + (a >> 1)) / a).min(255) as u8;
    let b = ((pb.saturating_mul(255) + (a >> 1)) / a).min(255) as u8;
    [r, g, b, a as u8]
}

#[inline]
pub fn argb_to_canonical_rgba8(argb: u32) -> [u8; 4] {
    let a = ((argb >> 24) & 0xFF) as u8;
    let r = ((argb >> 16) & 0xFF) as u8;
    let g = ((argb >> 8) & 0xFF) as u8;
    let b = (argb & 0xFF) as u8;
    [r, g, b, a]
}

#[inline]
fn canonical_rgba8_diff_ok(pa: [u8; 4], pb: [u8; 4], tol: i32) -> bool {
    let aa = pa[3] as i32;
    let ba = pb[3] as i32;
    if aa <= 12 && ba <= 12 {
        return true;
    }
    if (aa - ba).abs() > tol + 32 {
        return false;
    }
    let dr = (pa[0] as i32 - pb[0] as i32).abs();
    let dg = (pa[1] as i32 - pb[1] as i32).abs();
    let db = (pa[2] as i32 - pb[2] as i32).abs();
    dr.max(dg).max(db) <= tol
}

#[inline]
fn channel_diff_ok(a: u32, b: u32, tol: i32) -> bool {
    canonical_rgba8_diff_ok(argb_to_canonical_rgba8(a), argb_to_canonical_rgba8(b), tol)
}

/// Canonical RGBA8 flood fill (Mali-G52 / Adreno driver-independent, unpremultiplied-safe).
/// Returns filled ARGB pixel buffer with `(min_x, min_y, max_x, max_y)`.
#[allow(clippy::too_many_arguments)]
pub fn flood_fill_canonical_rgba8(
    target_argb: &mut [u32],
    width: usize,
    height: usize,
    seed_x: i32,
    seed_y: i32,
    fill_argb: u32,
    tolerance: i32,
    is_premultiplied_input: bool,
) -> Result<(usize, usize, usize, usize), CanvasToolsError> {
    if width == 0 || height == 0 {
        return Err(CanvasToolsError::InvalidDimensions);
    }
    let Some(total) = width.checked_mul(height) else {
        return Err(CanvasToolsError::InvalidDimensions);
    };
    if target_argb.len() < total {
        return Err(CanvasToolsError::InvalidDimensions);
    }
    if seed_x < 0 || seed_y < 0 || seed_x as usize >= width || seed_y as usize >= height {
        return Err(CanvasToolsError::OutOfCanvasBounds);
    }

    let mut mask = Vec::new();
    let bounds = if is_premultiplied_input {
        let mut normalized = Vec::with_capacity(total);
        for &px in target_argb.iter().take(total) {
            let [r, g, b, a] = unpremultiply_argb_to_canonical_rgba8(px);
            normalized.push(((a as u32) << 24) | ((r as u32) << 16) | ((g as u32) << 8) | (b as u32));
        }
        flood_fill_bounded(
            &normalized,
            width,
            height,
            seed_x,
            seed_y,
            tolerance,
            0,
            0,
            &mut mask,
        )?
    } else {
        flood_fill_bounded(
            target_argb,
            width,
            height,
            seed_x,
            seed_y,
            tolerance,
            0,
            0,
            &mut mask,
        )?
    };

    for (idx, &m) in mask.iter().enumerate().take(total) {
        if m != 0 {
            if let Some(slot) = target_argb.get_mut(idx) {
                *slot = fill_argb;
            }
        }
    }
    Ok(bounds)
}

/// Strictly canvas-bounded, undo-cancellable scanline flood fill + clamped morphological gap/expand pass.
/// Returns bounding box `(min_x, min_y, max_x, max_y)` inclusive within `[0, width) x [0, height)`.
#[allow(clippy::too_many_arguments)]
pub fn flood_fill_bounded(
    ref_argb: &[u32],
    width: usize,
    height: usize,
    seed_x: i32,
    seed_y: i32,
    tolerance: i32,
    expand_px: i32,
    close_gaps_px: i32,
    out_mask: &mut Vec<u8>,
) -> Result<(usize, usize, usize, usize), CanvasToolsError> {
    flood_fill_bounded_ex(
        ref_argb,
        width,
        height,
        seed_x,
        seed_y,
        tolerance,
        expand_px,
        close_gaps_px,
        false,
        false,
        out_mask,
    )
}

/// Extended bounded scanline flood fill supporting:
/// - True morphological closing (`dilate` then `erode` by `close_gaps_px`) so micro-gaps seal without thickening linework.
/// - Anti-aliasing halo feathering (`aa_feather`): includes semi-transparent edge transition pixels adjacent to filled spans.
/// - `abort_on_outer_perimeter`: Anti-infinity safety lock; aborts with `UnboundedVoid` if the fill touches `x==0 | x==width-1 | y==0 | y==height-1`.
#[allow(clippy::too_many_arguments)]
pub fn flood_fill_bounded_ex(
    ref_argb: &[u32],
    width: usize,
    height: usize,
    seed_x: i32,
    seed_y: i32,
    tolerance: i32,
    expand_px: i32,
    close_gaps_px: i32,
    abort_on_outer_perimeter: bool,
    aa_feather: bool,
    out_mask: &mut Vec<u8>,
) -> Result<(usize, usize, usize, usize), CanvasToolsError> {
    if width == 0 || height == 0 {
        return Err(CanvasToolsError::InvalidDimensions);
    }
    let Some(total) = width.checked_mul(height) else {
        return Err(CanvasToolsError::InvalidDimensions);
    };
    if ref_argb.len() < total {
        return Err(CanvasToolsError::InvalidDimensions);
    }
    if seed_x < 0 || seed_y < 0 || seed_x as usize >= width || seed_y as usize >= height {
        return Err(CanvasToolsError::OutOfCanvasBounds);
    }

    reset_cancel_flood_fill();
    let sx = seed_x as usize;
    let sy = seed_y as usize;
    let tol = tolerance.clamp(0, 255);
    let seed_color = ref_argb.get(sy * width + sx).copied().unwrap_or(0);

    // Optional true morphological closing (dilate then erode) clamped strictly to [0..width, 0..height)
    // Check cancellation per row and cap effective radius on very large canvases to prevent ANR.
    let raw_gap_r = close_gaps_px.clamp(0, 8) as usize;
    let gap_r = if total > 4_194_304 { raw_gap_r.min(2) } else { raw_gap_r };
    let mut barrier: Vec<u8> = if gap_r > 0 {
        let mut cur = vec![0u8; total];
        for (i, &px) in ref_argb.iter().take(total).enumerate() {
            if !channel_diff_ok(px, seed_color, tol) {
                if let Some(slot) = cur.get_mut(i) {
                    *slot = 1;
                }
            }
        }
        let mut tmp = vec![0u8; total];
        for _ in 0..gap_r {
            if is_flood_fill_cancelled() {
                return Err(CanvasToolsError::Cancelled);
            }
            tmp.copy_from_slice(&cur);
            for y in 0..height {
                if (y & 31) == 0 && is_flood_fill_cancelled() {
                    return Err(CanvasToolsError::Cancelled);
                }
                let row = y * width;
                let y0 = y.saturating_sub(1);
                let y1 = (y + 1).min(height - 1);
                for x in 0..width {
                    if cur.get(row + x).copied().unwrap_or(0) != 0 {
                        continue;
                    }
                    let x0 = x.saturating_sub(1);
                    let x1 = (x + 1).min(width - 1);
                    let mut hit = false;
                    'dil: for yy in y0..=y1 {
                        let nrow = yy * width;
                        for xx in x0..=x1 {
                            if cur.get(nrow + xx).copied().unwrap_or(0) != 0 {
                                hit = true;
                                break 'dil;
                            }
                        }
                    }
                    if hit {
                        if let Some(slot) = tmp.get_mut(row + x) {
                            *slot = 1;
                        }
                    }
                }
            }
            cur.copy_from_slice(&tmp);
        }
        for _ in 0..gap_r {
            if is_flood_fill_cancelled() {
                return Err(CanvasToolsError::Cancelled);
            }
            tmp.copy_from_slice(&cur);
            for y in 0..height {
                if (y & 31) == 0 && is_flood_fill_cancelled() {
                    return Err(CanvasToolsError::Cancelled);
                }
                let row = y * width;
                for x in 0..width {
                    if cur.get(row + x).copied().unwrap_or(0) == 0 {
                        continue;
                    }
                    let mut open = false;
                    'ero: for ny in [y.saturating_sub(1), y, (y + 1).min(height - 1)] {
                        let nrow = ny * width;
                        for nx in [x.saturating_sub(1), x, (x + 1).min(width - 1)] {
                            if cur.get(nrow + nx).copied().unwrap_or(0) == 0 {
                                open = true;
                                break 'ero;
                            }
                        }
                    }
                    if open {
                        if let Some(slot) = tmp.get_mut(row + x) {
                            *slot = 0;
                        }
                    }
                }
            }
            cur.copy_from_slice(&tmp);
        }
        cur
    } else {
        Vec::new()
    };

    if is_flood_fill_cancelled() {
        return Err(CanvasToolsError::Cancelled);
    }

    if let Some(slot) = barrier.get_mut(sy * width + sx) {
        *slot = 0;
    }

    out_mask.clear();
    out_mask.resize(total, 0);

    let max_stack_len = (total / 2).clamp(4096, 524_288);
    let max_flood_ops = total.saturating_mul(2).max(65_536);
    let mut stack: Vec<(usize, usize)> = Vec::with_capacity(2048.min(max_stack_len));
    stack.push((sx, sy));

    let mut min_x = width - 1;
    let mut min_y = height - 1;
    let mut max_x = 0usize;
    let mut max_y = 0usize;
    let mut ops: usize = 0;

    while let Some((px, py)) = stack.pop() {
        ops = ops.saturating_add(1);
        if ops > max_flood_ops {
            break;
        }
        if (ops & 255) == 0 && is_flood_fill_cancelled() {
            out_mask.fill(0);
            return Err(CanvasToolsError::Cancelled);
        }
        if px >= width || py >= height {
            continue;
        }
        let row_off = py * width;
        if out_mask.get(row_off + px).copied().unwrap_or(1) != 0 {
            continue;
        }
        if !barrier.is_empty() && barrier.get(row_off + px).copied().unwrap_or(1) != 0 {
            continue;
        }
        let pix = ref_argb.get(row_off + px).copied().unwrap_or(0);
        if !channel_diff_ok(pix, seed_color, tol) {
            continue;
        }

        // Scan left strictly inside [0, width)
        let mut lx = px;
        while lx > 0 {
            let nl = lx - 1;
            if out_mask.get(row_off + nl).copied().unwrap_or(1) != 0 {
                break;
            }
            if !barrier.is_empty() && barrier.get(row_off + nl).copied().unwrap_or(1) != 0 {
                break;
            }
            let p_l = ref_argb.get(row_off + nl).copied().unwrap_or(0);
            if !channel_diff_ok(p_l, seed_color, tol) {
                break;
            }
            lx = nl;
        }

        // Scan right strictly inside [0, width)
        let mut rx = px;
        while rx + 1 < width {
            let nr = rx + 1;
            if out_mask.get(row_off + nr).copied().unwrap_or(1) != 0 {
                break;
            }
            if !barrier.is_empty() && barrier.get(row_off + nr).copied().unwrap_or(1) != 0 {
                break;
            }
            let p_r = ref_argb.get(row_off + nr).copied().unwrap_or(0);
            if !channel_diff_ok(p_r, seed_color, tol) {
                break;
            }
            rx = nr;
        }

        if let Some(slice) = out_mask.get_mut(row_off + lx..=row_off + rx) {
            slice.fill(1);
        }
        if abort_on_outer_perimeter && (lx == 0 || rx + 1 == width || py == 0 || py + 1 == height) {
            out_mask.fill(0);
            return Err(CanvasToolsError::UnboundedVoid);
        }
        min_x = min_x.min(lx);
        max_x = max_x.max(rx);
        min_y = min_y.min(py);
        max_y = max_y.max(py);

        for ny_opt in [py.checked_sub(1), if py + 1 < height { Some(py + 1) } else { None }] {
            if let Some(ny) = ny_opt {
                let n_row = ny * width;
                let mut in_span = false;
                for x in lx..=rx {
                    let filled = out_mask.get(n_row + x).copied().unwrap_or(1) != 0;
                    let blocked = !barrier.is_empty() && barrier.get(n_row + x).copied().unwrap_or(1) != 0;
                    let ok = !filled
                        && !blocked
                        && channel_diff_ok(ref_argb.get(n_row + x).copied().unwrap_or(0), seed_color, tol);
                    if ok && !in_span {
                        if stack.len() < max_stack_len {
                            stack.push((x, ny));
                        }
                        in_span = true;
                    } else if !ok {
                        in_span = false;
                    }
                }
            }
        }
    }

    if is_flood_fill_cancelled() {
        out_mask.fill(0);
        return Err(CanvasToolsError::Cancelled);
    }

    if min_x > max_x || min_y > max_y {
        return Ok((0, 0, 0, 0));
    }

    // Morphological expansion / erosion using a compact bounding-box snapshot instead of cloning the full canvas.
    let exp = expand_px.clamp(-8, 24);
    if exp > 0 {
        let r = exp as usize;
        let bx0 = min_x;
        let by0 = min_y;
        let bx1 = max_x;
        let by1 = max_y;
        let bw = bx1 - bx0 + 1;
        let bh = by1 - by0 + 1;
        let mut orig_bbox = vec![0u8; bw.saturating_mul(bh)];
        for (ry, y) in (by0..=by1).enumerate() {
            let src_off = y * width + bx0;
            let dst_off = ry * bw;
            if let (Some(src_row), Some(dst_row)) = (
                out_mask.get(src_off..src_off + bw),
                orig_bbox.get_mut(dst_off..dst_off + bw),
            ) {
                dst_row.copy_from_slice(src_row);
            }
        }
        for (ry, y) in (by0..=by1).enumerate() {
            if (ry & 63) == 0 && is_flood_fill_cancelled() {
                break;
            }
            for (rx, x) in (bx0..=bx1).enumerate() {
                if orig_bbox.get(ry * bw + rx).copied().unwrap_or(0) == 1 {
                    let x0 = x.saturating_sub(r);
                    let x1 = (x + r).min(width - 1);
                    let y0 = y.saturating_sub(r);
                    let y1 = (y + r).min(height - 1);
                    for yy in y0..=y1 {
                        let drow = yy * width;
                        if let Some(slice) = out_mask.get_mut(drow + x0..=drow + x1) {
                            slice.fill(1);
                        }
                    }
                }
            }
        }
        min_x = min_x.saturating_sub(r);
        min_y = min_y.saturating_sub(r);
        max_x = (max_x + r).min(width - 1);
        max_y = (max_y + r).min(height - 1);
    } else if exp < 0 {
        let r = (-exp) as usize;
        let bx0 = min_x;
        let by0 = min_y;
        let bx1 = max_x;
        let by1 = max_y;
        let bw = bx1 - bx0 + 1;
        let bh = by1 - by0 + 1;
        let mut orig_bbox = vec![0u8; bw.saturating_mul(bh)];
        for (ry, y) in (by0..=by1).enumerate() {
            let src_off = y * width + bx0;
            let dst_off = ry * bw;
            if let (Some(src_row), Some(dst_row)) = (
                out_mask.get(src_off..src_off + bw),
                orig_bbox.get_mut(dst_off..dst_off + bw),
            ) {
                dst_row.copy_from_slice(src_row);
            }
        }
        for (ry, y) in (by0..=by1).enumerate() {
            if (ry & 63) == 0 && is_flood_fill_cancelled() {
                break;
            }
            for (rx, x) in (bx0..=bx1).enumerate() {
                if orig_bbox.get(ry * bw + rx).copied().unwrap_or(0) == 0 {
                    continue;
                }
                let mut erode = false;
                let x0 = x.saturating_sub(r);
                let x1 = (x + r).min(width - 1);
                let y0 = y.saturating_sub(r);
                let y1 = (y + r).min(height - 1);
                'check: for yy in y0..=y1 {
                    for xx in x0..=x1 {
                        if yy < by0 || yy > by1 || xx < bx0 || xx > bx1 {
                            erode = true;
                            break 'check;
                        }
                        if orig_bbox.get((yy - by0) * bw + (xx - bx0)).copied().unwrap_or(0) == 0 {
                            erode = true;
                            break 'check;
                        }
                    }
                }
                if erode {
                    if let Some(slot) = out_mask.get_mut(y * width + x) {
                        *slot = 0;
                    }
                }
            }
        }
    }

    // Optional anti-aliasing edge feathering using a compact bounding-box snapshot
    if aa_feather && !is_flood_fill_cancelled() {
        let seed_alpha = ((seed_color >> 24) & 0xFF) as i32;
        let x0 = min_x.saturating_sub(1);
        let x1 = (max_x + 1).min(width - 1);
        let y0 = min_y.saturating_sub(1);
        let y1 = (max_y + 1).min(height - 1);
        let bw = x1 - x0 + 1;
        let bh = y1 - y0 + 1;
        let mut orig_bbox = vec![0u8; bw.saturating_mul(bh)];
        for (ry, y) in (y0..=y1).enumerate() {
            let src_off = y * width + x0;
            let dst_off = ry * bw;
            if let (Some(src_row), Some(dst_row)) = (
                out_mask.get(src_off..src_off + bw),
                orig_bbox.get_mut(dst_off..dst_off + bw),
            ) {
                dst_row.copy_from_slice(src_row);
            }
        }
        for (ry, y) in (y0..=y1).enumerate() {
            let row = y * width;
            for (rx, x) in (x0..=x1).enumerate() {
                let idx = row + x;
                if orig_bbox.get(ry * bw + rx).copied().unwrap_or(0) != 0 {
                    continue;
                }
                let has_neighbor = (rx > 0 && orig_bbox.get(ry * bw + rx - 1).copied().unwrap_or(0) == 1)
                    || (rx + 1 < bw && orig_bbox.get(ry * bw + rx + 1).copied().unwrap_or(0) == 1)
                    || (ry > 0 && orig_bbox.get((ry - 1) * bw + rx).copied().unwrap_or(0) == 1)
                    || (ry + 1 < bh && orig_bbox.get((ry + 1) * bw + rx).copied().unwrap_or(0) == 1);
                if !has_neighbor {
                    continue;
                }
                let px = ref_argb.get(idx).copied().unwrap_or(0);
                let pa = ((px >> 24) & 0xFF) as i32;
                // Only absorb translucent/AA fringe or close-tolerance border pixel (not full solid ink)
                if pa < 230 || channel_diff_ok(px, seed_color, (tol + 48).min(240)) || (seed_alpha == 0 && pa < 240) {
                    if let Some(slot) = out_mask.get_mut(idx) {
                        *slot = 1;
                    }
                    min_x = min_x.min(x);
                    max_x = max_x.max(x);
                    min_y = min_y.min(y);
                    max_y = max_y.max(y);
                }
            }
        }
    }

    Ok((min_x, min_y, max_x, max_y))
}

/// Transforms flattened `[x0, y0, x1, y1, ...]` points smoothly using `glam::Mat3` 2D affine transformation
/// around pivot `(pivot_x, pivot_y)` with translation `(dx, dy)`, scale `(scale_x, scale_y)`, and rotation `rot_deg`.
#[allow(clippy::too_many_arguments)]
pub fn transform_points_affine_2d(
    points_xy: &mut [f32],
    pivot_x: f32,
    pivot_y: f32,
    dx: f32,
    dy: f32,
    scale_x: f32,
    scale_y: f32,
    rot_deg: f32,
) {
    let rad = rot_deg.to_radians();
    let mat = Mat3::from_translation(Vec2::new(pivot_x + dx, pivot_y + dy))
        * Mat3::from_angle(rad)
        * Mat3::from_scale(Vec2::new(scale_x, scale_y))
        * Mat3::from_translation(Vec2::new(-pivot_x, -pivot_y));

    for chunk in points_xy.chunks_exact_mut(2) {
        let out = mat.transform_point2(Vec2::new(chunk[0], chunk[1]));
        chunk[0] = out.x;
        chunk[1] = out.y;
    }
}

/// Premultiplied transparent eraser (`0x0000_0000`) clipped optionally to a selection mask.
/// Eliminates opaque black `(255,0,0,0)` artifacts after erasing inside a Lasso selection.
pub fn erase_argb_masked(
    target_argb: &mut [u32],
    mask_opt: Option<&[u8]>,
    width: usize,
    height: usize,
    cx: f32,
    cy: f32,
    radius: f32,
    inverted_mask: bool,
) {
    let Some(total) = width.checked_mul(height) else { return };
    if width == 0 || height == 0 || target_argb.len() < total {
        return;
    }
    let r = radius.max(0.5);
    let r2 = r * r;
    let x0 = ((cx - r).floor().max(0.0) as usize).min(width - 1);
    let x1 = ((cx + r).ceil().max(0.0) as usize).min(width - 1);
    let y0 = ((cy - r).floor().max(0.0) as usize).min(height - 1);
    let y1 = ((cy + r).ceil().max(0.0) as usize).min(height - 1);

    for py in y0..=y1 {
        let dy = (py as f32 + 0.5) - cy;
        let row = py * width;
        for px in x0..=x1 {
            let dx = (px as f32 + 0.5) - cx;
            let d2 = dx * dx + dy * dy;
            if d2 > r2 {
                continue;
            }
            let idx = row + px;
            if let Some(m) = mask_opt {
                let inside = m.get(idx).copied().unwrap_or(0) != 0;
                if inside == inverted_mask {
                    continue;
                }
            }
            // Clear to true premultiplied transparent ARGB (0,0,0,0) - never leave black RGB with opaque alpha
            if let Some(slot) = target_argb.get_mut(idx) {
                *slot = 0x0000_0000;
            }
        }
    }
}

/// Clip Studio Paint-style piecewise bilinear mesh warp (`2x2`, `3x3`, `4x4` grid).
/// `ctrl_xy` contains `grid_n * grid_n` normalized `(u_dst, v_dst)` coordinates in `[0..dst_w, 0..dst_h]`.
pub fn mesh_warp_argb(
    src_argb: &[u32],
    src_w: usize,
    src_h: usize,
    dst_argb: &mut [u32],
    dst_w: usize,
    dst_h: usize,
    grid_n: usize,
    ctrl_xy: &[f32],
) -> Result<(), CanvasToolsError> {
    if grid_n < 2 || grid_n > 6 || ctrl_xy.len() < grid_n * grid_n * 2 {
        return Err(CanvasToolsError::InvalidGrid);
    }
    let Some(src_tot) = src_w.checked_mul(src_h) else {
        return Err(CanvasToolsError::InvalidDimensions);
    };
    let Some(dst_tot) = dst_w.checked_mul(dst_h) else {
        return Err(CanvasToolsError::InvalidDimensions);
    };
    if src_tot == 0 || dst_tot == 0 || src_argb.len() < src_tot || dst_argb.len() < dst_tot {
        return Err(CanvasToolsError::InvalidDimensions);
    }
    dst_argb[..dst_tot].fill(0x0000_0000);

    let cells = grid_n - 1;
    let sub_steps = 16usize;

    let pt = |gx: usize, gy: usize| -> (f32, f32) {
        let i = (gy * grid_n + gx) * 2;
        (
            ctrl_xy.get(i).copied().unwrap_or(0.0),
            ctrl_xy.get(i + 1).copied().unwrap_or(0.0),
        )
    };

    for cy in 0..cells {
        let v0 = cy as f32 / cells as f32;
        let v1 = (cy + 1) as f32 / cells as f32;
        for cx in 0..cells {
            let u0 = cx as f32 / cells as f32;
            let u1 = (cx + 1) as f32 / cells as f32;
            let (p00x, p00y) = pt(cx, cy);
            let (p10x, p10y) = pt(cx + 1, cy);
            let (p01x, p01y) = pt(cx, cy + 1);
            let (p11x, p11y) = pt(cx + 1, cy + 1);

            for sv in 0..sub_steps {
                let tv0 = sv as f32 / sub_steps as f32;
                let tv1 = (sv + 1) as f32 / sub_steps as f32;
                let tv_m = 0.5 * (tv0 + tv1);
                let src_v = v0 + (v1 - v0) * tv_m;
                for su in 0..sub_steps {
                    let tu0 = su as f32 / sub_steps as f32;
                    let tu1 = (su + 1) as f32 / sub_steps as f32;
                    let tu_m = 0.5 * (tu0 + tu1);
                    let src_u = u0 + (u1 - u0) * tu_m;

                    let sample_x = (src_u * (src_w.saturating_sub(1) as f32)).clamp(0.0, (src_w - 1) as f32);
                    let sample_y = (src_v * (src_h.saturating_sub(1) as f32)).clamp(0.0, (src_h - 1) as f32);
                    let ix = (sample_x.round() as usize).min(src_w - 1);
                    let iy = (sample_y.round() as usize).min(src_h - 1);
                    let color = src_argb.get(iy * src_w + ix).copied().unwrap_or(0);
                    if (color >> 24) == 0 {
                        continue;
                    }

                    // Splat warped micro-quad corners into dst bounds
                    let corners = [(tu0, tv0), (tu1, tv0), (tu0, tv1), (tu1, tv1)];
                    let mut min_dx = dst_w as f32;
                    let mut max_dx = 0.0f32;
                    let mut min_dy = dst_h as f32;
                    let mut max_dy = 0.0f32;
                    for &(tu, tv) in &corners {
                        let omt_u = 1.0 - tu;
                        let omt_v = 1.0 - tv;
                        let dx = p00x * omt_u * omt_v
                            + p10x * tu * omt_v
                            + p01x * omt_u * tv
                            + p11x * tu * tv;
                        let dy = p00y * omt_u * omt_v
                            + p10y * tu * omt_v
                            + p01y * omt_u * tv
                            + p11y * tu * tv;
                        min_dx = min_dx.min(dx);
                        max_dx = max_dx.max(dx);
                        min_dy = min_dy.min(dy);
                        max_dy = max_dy.max(dy);
                    }
                    let ix0 = (min_dx.floor().max(0.0) as usize).min(dst_w - 1);
                    let ix1 = (max_dx.ceil().max(0.0) as usize).min(dst_w - 1);
                    let iy0 = (min_dy.floor().max(0.0) as usize).min(dst_h - 1);
                    let iy1 = (max_dy.ceil().max(0.0) as usize).min(dst_h - 1);
                    for py in iy0..=iy1 {
                        let row = py * dst_w;
                        for px in ix0..=ix1 {
                            if let Some(slot) = dst_argb.get_mut(row + px) {
                                *slot = color;
                            }
                        }
                    }
                }
            }
        }
    }
    Ok(())
}

#[inline]
fn deterministic_jitter_unit(seed: u64, dab_index: u32, channel: u32) -> f32 {
    let mut x = seed
        .wrapping_add((dab_index as u64).wrapping_mul(0x9E37_79B9_7F4A_7C15))
        .wrapping_add((channel as u64).wrapping_mul(0xBF58_476D_1CE4_E5B9));
    x ^= x >> 30;
    x = x.wrapping_mul(0xBF58_476D_1CE4_E5B9);
    x ^= x >> 27;
    x = x.wrapping_mul(0x94D0_49BB_1331_11EB);
    x ^= x >> 31;
    // Maps to [-1.0, 1.0]
    let norm = ((x & 0xFFFF_FFFF) as f32) / (u32::MAX as f32);
    norm * 2.0 - 1.0
}

/// Peaches-inspired per-dab HSV color jitter (`hue_jitter`, `sat_jitter`, `val_jitter` in `0.0..=1.0`).
pub fn apply_hsv_jitter_argb(
    argb: u32,
    dab_index: u32,
    seed: u64,
    hue_jitter: f32,
    sat_jitter: f32,
    val_jitter: f32,
) -> u32 {
    if hue_jitter <= 0.001 && sat_jitter <= 0.001 && val_jitter <= 0.001 {
        return argb;
    }
    let a = (argb >> 24) & 0xFF;
    let r = ((argb >> 16) & 0xFF) as f32 / 255.0;
    let g = ((argb >> 8) & 0xFF) as f32 / 255.0;
    let b = (argb & 0xFF) as f32 / 255.0;

    let max_c = r.max(g).max(b);
    let min_c = r.min(g).min(b);
    let delta = max_c - min_c;

    let mut h = if delta <= 1e-6 {
        0.0
    } else if (max_c - r).abs() <= 1e-6 {
        60.0 * (((g - b) / delta).rem_euclid(6.0))
    } else if (max_c - g).abs() <= 1e-6 {
        60.0 * (((b - r) / delta) + 2.0)
    } else {
        60.0 * (((r - g) / delta) + 4.0)
    };
    let mut s = if max_c <= 1e-6 { 0.0 } else { delta / max_c };
    let mut v = max_c;

    let jh = deterministic_jitter_unit(seed, dab_index, 1) * hue_jitter.clamp(0.0, 1.0) * 180.0;
    let js = deterministic_jitter_unit(seed, dab_index, 2) * sat_jitter.clamp(0.0, 1.0) * 0.5;
    let jv = deterministic_jitter_unit(seed, dab_index, 3) * val_jitter.clamp(0.0, 1.0) * 0.5;

    h = (h + jh).rem_euclid(360.0);
    s = (s + js).clamp(0.0, 1.0);
    v = (v + jv).clamp(0.0, 1.0);

    let c = v * s;
    let x = c * (1.0 - ((h / 60.0).rem_euclid(2.0) - 1.0).abs());
    let m = v - c;
    let (rp, gp, bp) = if h < 60.0 {
        (c, x, 0.0)
    } else if h < 120.0 {
        (x, c, 0.0)
    } else if h < 180.0 {
        (0.0, c, x)
    } else if h < 240.0 {
        (0.0, x, c)
    } else if h < 300.0 {
        (x, 0.0, c)
    } else {
        (c, 0.0, x)
    };

    let nr = (((rp + m) * 255.0).round() as i32).clamp(0, 255) as u32;
    let ng = (((gp + m) * 255.0).round() as i32).clamp(0, 255) as u32;
    let nb = (((bp + m) * 255.0).round() as i32).clamp(0, 255) as u32;
    (a << 24) | (nr << 16) | (ng << 8) | nb
}
