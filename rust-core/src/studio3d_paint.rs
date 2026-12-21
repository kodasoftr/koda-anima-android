use glam::{Vec3, Vec3A};
use std::collections::VecDeque;

#[derive(Debug, Clone, Copy)]
pub struct RaycastHit {
    pub tri_index: usize,
    pub distance: f32,
    pub bary: [f32; 3],
    pub hit_uv: [f32; 2],
    pub world_pos: [f32; 3],
    pub world_normal: [f32; 3],
}

#[derive(Debug, Clone, Copy)]
struct TriEntry {
    tri_idx: usize,
    min: Vec3A,
    max: Vec3A,
    centroid: Vec3A,
}

#[derive(Debug, Clone)]
enum BvhKind {
    Leaf { start: usize, count: usize },
    Interior { left: usize, right: usize },
}

#[derive(Debug, Clone)]
struct BvhNode {
    min: Vec3A,
    max: Vec3A,
    kind: BvhKind,
}

/// Flat iterative BVH for fast, zero-stack-overflow 3D triangle raycasting.
pub struct MeshBvh {
    nodes: Vec<BvhNode>,
    tri_order: Vec<usize>,
}

impl MeshBvh {
    pub fn build(vertices: &[f32], indices: &[u32]) -> Self {
        let tri_count = indices.len() / 3;
        let v_count = vertices.len() / 3;
        let mut entries = Vec::with_capacity(tri_count);

        for t in 0..tri_count {
            let base = t * 3;
            let (Some(&i0), Some(&i1), Some(&i2)) =
                (indices.get(base), indices.get(base + 1), indices.get(base + 2))
            else {
                continue;
            };
            let (i0, i1, i2) = (i0 as usize, i1 as usize, i2 as usize);
            if i0 >= v_count || i1 >= v_count || i2 >= v_count {
                continue;
            }
            let (Some(p0), Some(p1), Some(p2)) = (
                read_vec3a(vertices, i0),
                read_vec3a(vertices, i1),
                read_vec3a(vertices, i2),
            ) else {
                continue;
            };
            let min = p0.min(p1).min(p2);
            let max = p0.max(p1).max(p2);
            let centroid = (p0 + p1 + p2) * (1.0 / 3.0);
            entries.push(TriEntry {
                tri_idx: t,
                min,
                max,
                centroid,
            });
        }

        if entries.is_empty() {
            return Self {
                nodes: Vec::new(),
                tri_order: Vec::new(),
            };
        }

        let mut nodes = Vec::with_capacity(entries.len() * 2);
        Self::build_iterative(&mut entries, &mut nodes);
        let tri_order = entries.into_iter().map(|e| e.tri_idx).collect();
        Self { nodes, tri_order }
    }

    fn build_iterative(entries: &mut [TriEntry], nodes: &mut Vec<BvhNode>) {
        // Queue items: (parent_node_idx_opt, is_left, start, end)
        let root_bounds = compute_bounds(entries);
        nodes.push(BvhNode {
            min: root_bounds.0,
            max: root_bounds.1,
            kind: BvhKind::Leaf {
                start: 0,
                count: entries.len(),
            },
        });

        let mut stack: Vec<(usize, usize, usize)> = vec![(0, 0, entries.len())];
        while let Some((node_idx, start, end)) = stack.pop() {
            let count = end.saturating_sub(start);
            if count <= 4 {
                if let Some(n) = nodes.get_mut(node_idx) {
                    n.kind = BvhKind::Leaf { start, count };
                }
                continue;
            }
            let Some(sub) = entries.get_mut(start..end) else {
                continue;
            };
            let mut c_min = Vec3A::splat(f32::MAX);
            let mut c_max = Vec3A::splat(f32::MIN);
            for e in sub.iter() {
                c_min = c_min.min(e.centroid);
                c_max = c_max.max(e.centroid);
            }
            let extent = c_max - c_min;
            let axis = if extent.x >= extent.y && extent.x >= extent.z {
                0
            } else if extent.y >= extent.z {
                1
            } else {
                2
            };
            sub.sort_by(|a, b| {
                a.centroid[axis]
                    .partial_cmp(&b.centroid[axis])
                    .unwrap_or(std::cmp::Ordering::Equal)
            });

            let mid = start + count / 2;
            let left_bounds = compute_bounds(&entries[start..mid]);
            let right_bounds = compute_bounds(&entries[mid..end]);

            let left_idx = nodes.len();
            nodes.push(BvhNode {
                min: left_bounds.0,
                max: left_bounds.1,
                kind: BvhKind::Leaf {
                    start,
                    count: mid - start,
                },
            });
            let right_idx = nodes.len();
            nodes.push(BvhNode {
                min: right_bounds.0,
                max: right_bounds.1,
                kind: BvhKind::Leaf {
                    start: mid,
                    count: end - mid,
                },
            });

            if let Some(n) = nodes.get_mut(node_idx) {
                n.kind = BvhKind::Interior {
                    left: left_idx,
                    right: right_idx,
                };
            }
            stack.push((right_idx, mid, end));
            stack.push((left_idx, start, mid));
        }
    }

    pub fn raycast(
        &self,
        origin: [f32; 3],
        dir: [f32; 3],
        vertices: &[f32],
        uvs: &[f32],
        indices: &[u32],
    ) -> Option<RaycastHit> {
        if self.nodes.is_empty() {
            return None;
        }
        let orig = Vec3A::from_array(origin);
        let d_raw = Vec3A::from_array(dir);
        let len_sq = d_raw.length_squared();
        if len_sq < 1e-12 {
            return None;
        }
        let d = d_raw / len_sq.sqrt();
        let inv_dir = Vec3A::new(
            if d.x.abs() > 1e-8 { 1.0 / d.x } else { f32::MAX.copysign(d.x) },
            if d.y.abs() > 1e-8 { 1.0 / d.y } else { f32::MAX.copysign(d.y) },
            if d.z.abs() > 1e-8 { 1.0 / d.z } else { f32::MAX.copysign(d.z) },
        );

        let v_count = vertices.len() / 3;
        let uv_count = uvs.len() / 2;
        let mut best_t = f32::MAX;
        let mut best: Option<RaycastHit> = None;

        let mut stack = [0usize; 64];
        let mut sp = 0usize;
        stack[sp] = 0;
        sp += 1;

        while sp > 0 {
            sp -= 1;
            let node_idx = stack[sp];
            let Some(node) = self.nodes.get(node_idx) else {
                continue;
            };
            let Some(t_box) = intersect_aabb(orig, inv_dir, node.min, node.max, best_t) else {
                continue;
            };
            if t_box >= best_t {
                continue;
            }
            match node.kind {
                BvhKind::Leaf { start, count } => {
                    for order_i in start..start.saturating_add(count) {
                        let Some(&tri_idx) = self.tri_order.get(order_i) else {
                            continue;
                        };
                        let base = tri_idx * 3;
                        let (Some(&i0), Some(&i1), Some(&i2)) =
                            (indices.get(base), indices.get(base + 1), indices.get(base + 2))
                        else {
                            continue;
                        };
                        let (i0, i1, i2) = (i0 as usize, i1 as usize, i2 as usize);
                        if i0 >= v_count || i1 >= v_count || i2 >= v_count {
                            continue;
                        }
                        let (Some(p0), Some(p1), Some(p2)) = (
                            read_vec3a(vertices, i0),
                            read_vec3a(vertices, i1),
                            read_vec3a(vertices, i2),
                        ) else {
                            continue;
                        };
                        if let Some((t, bu, bv, bw, normal)) =
                            moller_trumbore(orig, d, p0, p1, p2)
                        {
                            if t > 1e-5 && t < best_t {
                                best_t = t;
                                let (u0, v0) = read_uv(uvs, i0, uv_count);
                                let (u1, v1) = read_uv(uvs, i1, uv_count);
                                let (u2, v2) = read_uv(uvs, i2, uv_count);
                                let hit_u = bu * u0 + bv * u1 + bw * u2;
                                let hit_v = bu * v0 + bv * v1 + bw * v2;
                                let wp = orig + d * t;
                                best = Some(RaycastHit {
                                    tri_index: tri_idx,
                                    distance: t,
                                    bary: [bu, bv, bw],
                                    hit_uv: [wrap_01(hit_u), wrap_01(hit_v)],
                                    world_pos: wp.to_array(),
                                    world_normal: normal.to_array(),
                                });
                            }
                        }
                    }
                }
                BvhKind::Interior { left, right } => {
                    let t_l = self
                        .nodes
                        .get(left)
                        .and_then(|n| intersect_aabb(orig, inv_dir, n.min, n.max, best_t));
                    let t_r = self
                        .nodes
                        .get(right)
                        .and_then(|n| intersect_aabb(orig, inv_dir, n.min, n.max, best_t));
                    match (t_l, t_r) {
                        (Some(tl), Some(tr)) => {
                            // Push farther first so closer is popped first
                            if tl < tr {
                                if sp < stack.len() { stack[sp] = right; sp += 1; }
                                if sp < stack.len() { stack[sp] = left; sp += 1; }
                            } else {
                                if sp < stack.len() { stack[sp] = left; sp += 1; }
                                if sp < stack.len() { stack[sp] = right; sp += 1; }
                            }
                        }
                        (Some(_), None) => {
                            if sp < stack.len() { stack[sp] = left; sp += 1; }
                        }
                        (None, Some(_)) => {
                            if sp < stack.len() { stack[sp] = right; sp += 1; }
                        }
                        (None, None) => {}
                    }
                }
            }
        }

        best
    }
}

/// Texture-Space 3D Spherical Projection Painting:
/// Evaluates triangles near 3D hit center (plus enabled X/Y/Z symmetry mirrors),
/// maps each overlapped UV texel back to its 3D surface point via barycentric coordinates,
/// and paints seamlessly across UV island cuts without distortion.
#[allow(clippy::too_many_arguments)]
pub fn paint_3d_spherical_argb(
    argb: &mut [u32],
    tex_w: usize,
    tex_h: usize,
    vertices: &[f32],
    uvs: &[f32],
    indices: &[u32],
    hit_pos: [f32; 3],
    brush_world_radius: f32,
    argb_color: u32,
    opacity: f32,
    hardness: f32,
    is_eraser: bool,
    sym_mask: u32, // bit0: X, bit1: Y, bit2: Z
) -> [i32; 4] {
    if tex_w == 0 || tex_h == 0 || argb.len() < tex_w.saturating_mul(tex_h) {
        return [0, 0, -1, -1];
    }
    let radius = brush_world_radius.clamp(0.002, 2.5);
    let radius_sq = radius * radius;
    let op = opacity.clamp(0.01, 1.0);
    let hard = hardness.clamp(0.05, 1.0);

    let mut targets: Vec<Vec3> = Vec::with_capacity(8);
    let sx_signs = if (sym_mask & 1) != 0 { [-1.0f32, 1.0] } else { [1.0, 1.0] };
    let sy_signs = if (sym_mask & 2) != 0 { [-1.0f32, 1.0] } else { [1.0, 1.0] };
    let sz_signs = if (sym_mask & 4) != 0 { [-1.0f32, 1.0] } else { [1.0, 1.0] };

    for &sx in &sx_signs {
        for &sy in &sy_signs {
            for &sz in &sz_signs {
                let p = Vec3::new(hit_pos[0] * sx, hit_pos[1] * sy, hit_pos[2] * sz);
                if !targets.iter().any(|&q| q.distance_squared(p) < 1e-8) {
                    targets.push(p);
                }
            }
        }
        if (sym_mask & 1) == 0 {
            break;
        }
    }
    // Filter exact duplicates properly when only Y or Z is disabled
    let mut unique_targets: Vec<Vec3> = Vec::with_capacity(8);
    for p in targets {
        if !unique_targets.iter().any(|&q| q.distance_squared(p) < 1e-8) {
            unique_targets.push(p);
        }
    }

    let v_count = vertices.len() / 3;
    let uv_count = uvs.len() / 2;
    let tri_count = indices.len() / 3;
    let wf = tex_w as f32;
    let hf = tex_h as f32;

    let mut dirty_min_x = i32::MAX;
    let mut dirty_min_y = i32::MAX;
    let mut dirty_max_x = -1i32;
    let mut dirty_max_y = -1i32;

    for t in 0..tri_count {
        let base = t * 3;
        let (Some(&i0), Some(&i1), Some(&i2)) =
            (indices.get(base), indices.get(base + 1), indices.get(base + 2))
        else {
            continue;
        };
        let (i0, i1, i2) = (i0 as usize, i1 as usize, i2 as usize);
        if i0 >= v_count || i1 >= v_count || i2 >= v_count {
            continue;
        }
        let (Some(p0), Some(p1), Some(p2)) = (
            read_vec3(vertices, i0),
            read_vec3(vertices, i1),
            read_vec3(vertices, i2),
        ) else {
            continue;
        };

        // Quick triangle AABB vs any target sphere
        let tri_min = p0.min(p1).min(p2) - Vec3::splat(radius);
        let tri_max = p0.max(p1).max(p2) + Vec3::splat(radius);
        let mut any_near = false;
        for &c in &unique_targets {
            if c.x >= tri_min.x
                && c.x <= tri_max.x
                && c.y >= tri_min.y
                && c.y <= tri_max.y
                && c.z >= tri_min.z
                && c.z <= tri_max.z
            {
                any_near = true;
                break;
            }
        }
        if !any_near {
            continue;
        }

        let (u0, v0) = read_uv(uvs, i0, uv_count);
        let (u1, v1) = read_uv(uvs, i1, uv_count);
        let (u2, v2) = read_uv(uvs, i2, uv_count);

        let px0 = wrap_01(u0) * wf;
        let py0 = wrap_01(v0) * hf;
        let px1 = wrap_01(u1) * wf;
        let py1 = wrap_01(v1) * hf;
        let px2 = wrap_01(u2) * wf;
        let py2 = wrap_01(v2) * hf;

        let area = edge_2d(px0, py0, px1, py1, px2, py2);
        if area.abs() < 1e-4 {
            continue;
        }

        // Expand UV triangle bbox by 1px for seam coverage
        let min_x = px0.min(px1).min(px2).floor().max(0.0) as i32 - 1;
        let max_x = px0.max(px1).max(px2).ceil().min(wf - 1.0) as i32 + 1;
        let min_y = py0.min(py1).min(py2).floor().max(0.0) as i32 - 1;
        let max_y = py0.max(py1).max(py2).ceil().min(hf - 1.0) as i32 + 1;

        let cx0 = min_x.clamp(0, tex_w as i32 - 1);
        let cx1 = max_x.clamp(0, tex_w as i32 - 1);
        let cy0 = min_y.clamp(0, tex_h as i32 - 1);
        let cy1 = max_y.clamp(0, tex_h as i32 - 1);

        let inv_area = 1.0 / area;
        for py in cy0..=cy1 {
            let fy = py as f32 + 0.5;
            for px in cx0..=cx1 {
                let fx = px as f32 + 0.5;
                let w0 = edge_2d(px1, py1, px2, py2, fx, fy) * inv_area;
                let w1 = edge_2d(px2, py2, px0, py0, fx, fy) * inv_area;
                let w2 = 1.0 - w0 - w1;
                if w0 < -0.04 || w1 < -0.04 || w2 < -0.04 {
                    continue;
                }
                let cw0 = w0.max(0.0);
                let cw1 = w1.max(0.0);
                let cw2 = w2.max(0.0);
                let w_sum = (cw0 + cw1 + cw2).max(1e-5);
                let world_pt = (p0 * cw0 + p1 * cw1 + p2 * cw2) / w_sum;

                let mut min_d_sq = f32::MAX;
                for &c in &unique_targets {
                    min_d_sq = min_d_sq.min(world_pt.distance_squared(c));
                }
                if min_d_sq > radius_sq {
                    continue;
                }

                let norm_dist = (min_d_sq.sqrt() / radius).clamp(0.0, 1.0);
                let falloff = if norm_dist <= hard {
                    1.0
                } else {
                    let t_soft = ((norm_dist - hard) / (1.0 - hard).max(1e-4)).clamp(0.0, 1.0);
                    1.0 - (t_soft * t_soft * (3.0 - 2.0 * t_soft))
                };
                let cov = (falloff * op).clamp(0.0, 1.0);
                if cov <= 0.002 {
                    continue;
                }

                let idx = (py as usize) * tex_w + (px as usize);
                if let Some(dst) = argb.get_mut(idx) {
                    if is_eraser {
                        let da = ((*dst >> 24) & 0xFF) as f32;
                        let new_a = (da * (1.0 - cov)).round().clamp(0.0, 255.0) as u32;
                        *dst = (new_a << 24) | (*dst & 0x00FF_FFFF);
                    } else {
                        *dst = blend_src_over(*dst, argb_color, cov);
                    }
                    dirty_min_x = dirty_min_x.min(px);
                    dirty_min_y = dirty_min_y.min(py);
                    dirty_max_x = dirty_max_x.max(px);
                    dirty_max_y = dirty_max_y.max(py);
                }
            }
        }
    }

    if dirty_max_x < 0 {
        [0, 0, -1, -1]
    } else {
        [dirty_min_x, dirty_min_y, dirty_max_x, dirty_max_y]
    }
}

/// UV Seam Padding dilation pass (edge bleed) to eliminate visible UV border seams
/// when textures are linearly sampled or mipmapped by the GPU.
pub fn apply_uv_seam_padding_argb(
    argb: &mut [u32],
    width: usize,
    height: usize,
    radius_px: usize,
) -> usize {
    let Some(total) = width.checked_mul(height) else {
        return 0;
    };
    if total == 0 || argb.len() < total || radius_px == 0 {
        return 0;
    }
    let rad = radius_px.min(16);
    let mut dist = vec![u8::MAX; total];
    let mut queue = VecDeque::new();

    for (idx, &px) in argb[..total].iter().enumerate() {
        if ((px >> 24) & 0xFF) >= 12 {
            dist[idx] = 0;
            queue.push_back(idx);
        }
    }

    let mut padded_count = 0usize;
    let offsets: [(isize, isize); 8] = [
        (-1, 0),
        (1, 0),
        (0, -1),
        (0, 1),
        (-1, -1),
        (1, -1),
        (-1, 1),
        (1, 1),
    ];

    while let Some(idx) = queue.pop_front() {
        let d = dist.get(idx).copied().unwrap_or(u8::MAX);
        if (d as usize) >= rad {
            continue;
        }
        let x = (idx % width) as isize;
        let y = (idx / width) as isize;
        let src_px = argb.get(idx).copied().unwrap_or(0);

        for (dx, dy) in offsets {
            let nx = x + dx;
            let ny = y + dy;
            if nx < 0 || ny < 0 || nx >= width as isize || ny >= height as isize {
                continue;
            }
            let nidx = (ny as usize) * width + (nx as usize);
            if dist.get(nidx).copied().unwrap_or(0) > d + 1 {
                if let Some(d_slot) = dist.get_mut(nidx) {
                    *d_slot = d + 1;
                }
                if let Some(dst) = argb.get_mut(nidx) {
                    if ((*dst >> 24) & 0xFF) < 12 {
                        // Preserve slightly softened alpha or full RGB color bleed
                        let a = ((src_px >> 24) & 0xFF).max(200);
                        *dst = (a << 24) | (src_px & 0x00FF_FFFF);
                        padded_count += 1;
                    }
                }
                queue.push_back(nidx);
            }
        }
    }
    padded_count
}

/// Fast iterative BFS flood fill in UV texture space with tolerance matching.
pub fn uv_bucket_fill_argb(
    argb: &mut [u32],
    width: usize,
    height: usize,
    seed_x: i32,
    seed_y: i32,
    fill_argb: u32,
    tolerance: i32,
) -> [i32; 4] {
    const MAX_UV_FLOOD_PIXELS: usize = 16_777_216;
    let Some(total) = width.checked_mul(height) else {
        return [0, 0, -1, -1];
    };
    if total == 0 || total > MAX_UV_FLOOD_PIXELS || argb.len() < total {
        return [0, 0, -1, -1];
    }
    if seed_x < 0 || seed_y < 0 || seed_x as usize >= width || seed_y as usize >= height {
        return [0, 0, -1, -1];
    }
    let sx = seed_x as usize;
    let sy = seed_y as usize;
    let start_idx = sy * width + sx;
    let Some(&target_px) = argb.get(start_idx) else {
        return [0, 0, -1, -1];
    };
    if target_px == fill_argb {
        return [0, 0, -1, -1];
    }
    let tol = tolerance.clamp(0, 255);
    let mut visited = vec![0u8; total];
    let max_queue = total.min(524_288);
    let max_ops = total.saturating_mul(2).max(65_536);
    let mut queue = VecDeque::with_capacity(1024.min(max_queue));
    if let Some(v) = visited.get_mut(start_idx) {
        *v = 1;
    }
    queue.push_back(start_idx);

    let mut min_x = sx as i32;
    let mut min_y = sy as i32;
    let mut max_x = sx as i32;
    let mut max_y = sy as i32;
    let mut ops = 0usize;

    while let Some(idx) = queue.pop_front() {
        ops = ops.saturating_add(1);
        if ops > max_ops {
            break;
        }
        let Some(&px_val) = argb.get(idx) else {
            continue;
        };
        if !color_within_tol(px_val, target_px, tol) {
            continue;
        }
        if let Some(slot) = argb.get_mut(idx) {
            *slot = fill_argb;
        }
        let x = idx % width;
        let y = idx / width;
        let xi = x as i32;
        let yi = y as i32;
        min_x = min_x.min(xi);
        min_y = min_y.min(yi);
        max_x = max_x.max(xi);
        max_y = max_y.max(yi);

        if queue.len() < max_queue {
            if x > 0 {
                let n = idx - 1;
                if let Some(v) = visited.get_mut(n) {
                    if *v == 0 {
                        *v = 1;
                        queue.push_back(n);
                    }
                }
            }
            if x + 1 < width {
                let n = idx + 1;
                if let Some(v) = visited.get_mut(n) {
                    if *v == 0 {
                        *v = 1;
                        queue.push_back(n);
                    }
                }
            }
            if y > 0 {
                let n = idx - width;
                if let Some(v) = visited.get_mut(n) {
                    if *v == 0 {
                        *v = 1;
                        queue.push_back(n);
                    }
                }
            }
            if y + 1 < height {
                let n = idx + width;
                if let Some(v) = visited.get_mut(n) {
                    if *v == 0 {
                        *v = 1;
                        queue.push_back(n);
                    }
                }
            }
        }
    }

    [min_x, min_y, max_x, max_y]
}

#[inline]
fn color_within_tol(a: u32, b: u32, tol: i32) -> bool {
    let da = (((a >> 24) & 0xFF) as i32 - ((b >> 24) & 0xFF) as i32).abs();
    let dr = (((a >> 16) & 0xFF) as i32 - ((b >> 16) & 0xFF) as i32).abs();
    let dg = (((a >> 8) & 0xFF) as i32 - ((b >> 8) & 0xFF) as i32).abs();
    let db = ((a & 0xFF) as i32 - (b & 0xFF) as i32).abs();
    da.max(dr).max(dg).max(db) <= tol
}

#[inline]
fn blend_src_over(dst: u32, src: u32, cov: f32) -> u32 {
    let sa = ((((src >> 24) & 0xFF) as f32 / 255.0) * cov).clamp(0.0, 1.0);
    if sa <= 0.001 {
        return dst;
    }
    let sr = ((src >> 16) & 0xFF) as f32;
    let sg = ((src >> 8) & 0xFF) as f32;
    let sb = (src & 0xFF) as f32;

    let da = ((dst >> 24) & 0xFF) as f32 / 255.0;
    let dr = ((dst >> 16) & 0xFF) as f32;
    let dg = ((dst >> 8) & 0xFF) as f32;
    let db = (dst & 0xFF) as f32;

    let inv = 1.0 - sa;
    let oa = (sa + da * inv).clamp(0.0, 1.0);
    if oa <= 1e-4 {
        return 0;
    }
    let inv_oa = 1.0 / oa;
    let or = ((sr * sa + dr * da * inv) * inv_oa).round().clamp(0.0, 255.0) as u32;
    let og = ((sg * sa + dg * da * inv) * inv_oa).round().clamp(0.0, 255.0) as u32;
    let ob = ((sb * sa + db * da * inv) * inv_oa).round().clamp(0.0, 255.0) as u32;
    let oa_u8 = (oa * 255.0).round().clamp(0.0, 255.0) as u32;
    (oa_u8 << 24) | (or << 16) | (og << 8) | ob
}

#[inline]
fn read_vec3a(verts: &[f32], idx: usize) -> Option<Vec3A> {
    let base = idx.checked_mul(3)?;
    Some(Vec3A::new(
        *verts.get(base)?,
        *verts.get(base + 1)?,
        *verts.get(base + 2)?,
    ))
}

#[inline]
fn read_vec3(verts: &[f32], idx: usize) -> Option<Vec3> {
    let base = idx.checked_mul(3)?;
    Some(Vec3::new(
        *verts.get(base)?,
        *verts.get(base + 1)?,
        *verts.get(base + 2)?,
    ))
}

#[inline]
fn read_uv(uvs: &[f32], idx: usize, uv_count: usize) -> (f32, f32) {
    if idx >= uv_count {
        return (0.0, 0.0);
    }
    let base = idx * 2;
    (
        uvs.get(base).copied().unwrap_or(0.0),
        uvs.get(base + 1).copied().unwrap_or(0.0),
    )
}

#[inline]
fn wrap_01(v: f32) -> f32 {
    if v >= 0.0 && v <= 1.0 {
        v
    } else {
        ((v % 1.0) + 1.0) % 1.0
    }
}

#[inline]
fn edge_2d(ax: f32, ay: f32, bx: f32, by: f32, cx: f32, cy: f32) -> f32 {
    (cx - ax) * (by - ay) - (cy - ay) * (bx - ax)
}

fn compute_bounds(entries: &[TriEntry]) -> (Vec3A, Vec3A) {
    let mut bmin = Vec3A::splat(f32::MAX);
    let mut bmax = Vec3A::splat(f32::MIN);
    for e in entries {
        bmin = bmin.min(e.min);
        bmax = bmax.max(e.max);
    }
    (bmin, bmax)
}

#[inline]
fn intersect_aabb(
    orig: Vec3A,
    inv_dir: Vec3A,
    bmin: Vec3A,
    bmax: Vec3A,
    t_max_limit: f32,
) -> Option<f32> {
    let t0 = (bmin - orig) * inv_dir;
    let t1 = (bmax - orig) * inv_dir;
    let tsmall = t0.min(t1);
    let tbig = t0.max(t1);
    let t_enter = tsmall.x.max(tsmall.y).max(tsmall.z).max(0.0);
    let t_exit = tbig.x.min(tbig.y).min(tbig.z).min(t_max_limit);
    if t_enter <= t_exit {
        Some(t_enter)
    } else {
        None
    }
}

#[inline]
fn moller_trumbore(
    orig: Vec3A,
    dir: Vec3A,
    v0: Vec3A,
    v1: Vec3A,
    v2: Vec3A,
) -> Option<(f32, f32, f32, f32, Vec3A)> {
    let e1 = v1 - v0;
    let e2 = v2 - v0;
    let pvec = dir.cross(e2);
    let det = e1.dot(pvec);
    if det.abs() < 1e-8 {
        return None;
    }
    let inv_det = 1.0 / det;
    let tvec = orig - v0;
    let bv = tvec.dot(pvec) * inv_det;
    if bv < -1e-4 || bv > 1.0001 {
        return None;
    }
    let qvec = tvec.cross(e1);
    let bw = dir.dot(qvec) * inv_det;
    if bw < -1e-4 || (bv + bw) > 1.0001 {
        return None;
    }
    let t = e2.dot(qvec) * inv_det;
    if t <= 1e-5 {
        return None;
    }
    let bu = (1.0 - bv - bw).max(0.0);
    let n_raw = e1.cross(e2);
    let n_len = n_raw.length();
    let n = if n_len > 1e-6 {
        n_raw / n_len
    } else {
        Vec3A::new(0.0, 1.0, 0.0)
    };
    Some((t, bu, bv.max(0.0), bw.max(0.0), n))
}
