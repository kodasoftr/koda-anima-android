pub struct NormalizedMeshBuffer {
    pub positions: Vec<f32>,
    pub normals: Vec<f32>,
    pub tangents: Vec<f32>,
    pub uvs: Vec<f32>,
    pub indices: Vec<u32>,
}

/// Centers vertices on bounding-box origin (0,0,0), normalizes radius,
/// flips DirectX bottom-up UV coordinates (`1.0 - v`) when needed,
/// and generates automatic Box-Projection UVs when UVs are absent or degenerate.
pub fn normalize_mesh_geometry(
    positions: &mut [f32],
    normals: &mut Vec<f32>,
    uvs: &mut Vec<f32>,
    indices: &[u32],
    flip_uv_v: bool,
) -> NormalizedMeshBuffer {
    let v_count = positions.len() / 3;
    if v_count == 0 {
        return NormalizedMeshBuffer {
            positions: Vec::new(),
            normals: Vec::new(),
            tangents: Vec::new(),
            uvs: Vec::new(),
            indices: Vec::new(),
        };
    }

    let mut min_v = [f32::MAX; 3];
    let mut max_v = [f32::MIN; 3];
    for chunk in positions.chunks_exact(3) {
        for c in 0..3 {
            min_v[c] = min_v[c].min(chunk[c]);
            max_v[c] = max_v[c].max(chunk[c]);
        }
    }
    let cx = 0.5 * (min_v[0] + max_v[0]);
    let cy = 0.5 * (min_v[1] + max_v[1]);
    let cz = 0.5 * (min_v[2] + max_v[2]);
    let max_span = (max_v[0] - min_v[0])
        .max(max_v[1] - min_v[1])
        .max(max_v[2] - min_v[2])
        .max(1e-5);
    let norm_scale = 2.0 / max_span;

    for chunk in positions.chunks_exact_mut(3) {
        chunk[0] = (chunk[0] - cx) * norm_scale;
        chunk[1] = (chunk[1] - cy) * norm_scale;
        chunk[2] = (chunk[2] - cz) * norm_scale;
    }

    if normals.len() != positions.len() {
        *normals = compute_smooth_normals(positions, indices);
    }

    let has_valid_uvs = uvs.len() == v_count * 2
        && uvs.chunks_exact(2).any(|uv| uv[0].abs() > 1e-4 || uv[1].abs() > 1e-4);

    if !has_valid_uvs {
        *uvs = generate_box_uvs(positions, normals);
    } else if flip_uv_v {
        for uv in uvs.chunks_exact_mut(2) {
            uv[1] = 1.0 - uv[1];
        }
    }

    let tangents = compute_tangents(positions, normals, uvs, indices);

    NormalizedMeshBuffer {
        positions: positions.to_vec(),
        normals: normals.clone(),
        tangents,
        uvs: uvs.clone(),
        indices: indices.to_vec(),
    }
}

fn read_vec3(slice: &[f32], idx: usize) -> Option<[f32; 3]> {
    let base = idx.checked_mul(3)?;
    Some([
        *slice.get(base)?,
        *slice.get(base + 1)?,
        *slice.get(base + 2)?,
    ])
}

fn read_vec2(slice: &[f32], idx: usize) -> Option<[f32; 2]> {
    let base = idx.checked_mul(2)?;
    Some([*slice.get(base)?, *slice.get(base + 1)?])
}

fn compute_smooth_normals(pos: &[f32], indices: &[u32]) -> Vec<f32> {
    let mut n = vec![0.0f32; pos.len()];
    for tri in indices.chunks_exact(3) {
        let (i0, i1, i2) = (tri[0] as usize, tri[1] as usize, tri[2] as usize);
        let (Some(p0), Some(p1), Some(p2)) = (read_vec3(pos, i0), read_vec3(pos, i1), read_vec3(pos, i2)) else {
            continue;
        };
        let e1 = [p1[0] - p0[0], p1[1] - p0[1], p1[2] - p0[2]];
        let e2 = [p2[0] - p0[0], p2[1] - p0[1], p2[2] - p0[2]];
        let cr = [
            e1[1] * e2[2] - e1[2] * e2[1],
            e1[2] * e2[0] - e1[0] * e2[2],
            e1[0] * e2[1] - e1[1] * e2[0],
        ];
        for idx in [i0, i1, i2] {
            if let Some(dst) = n.get_mut(idx * 3..idx * 3 + 3) {
                dst[0] += cr[0];
                dst[1] += cr[1];
                dst[2] += cr[2];
            }
        }
    }
    for v in n.chunks_exact_mut(3) {
        let len = (v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).sqrt();
        if len > 1e-6 {
            v[0] /= len;
            v[1] /= len;
            v[2] /= len;
        } else {
            v[1] = 1.0;
        }
    }
    n
}

fn generate_box_uvs(pos: &[f32], normals: &[f32]) -> Vec<f32> {
    let v_count = pos.len() / 3;
    let mut out = Vec::with_capacity(v_count * 2);
    for (i, chunk) in pos.chunks_exact(3).enumerate() {
        let x = chunk[0];
        let y = chunk[1];
        let z = chunk[2];
        let nx = normals.get(i * 3).copied().unwrap_or(0.0).abs();
        let ny = normals.get(i * 3 + 1).copied().unwrap_or(1.0).abs();
        let nz = normals.get(i * 3 + 2).copied().unwrap_or(0.0).abs();
        let (u, v) = if nx >= ny && nx >= nz {
            ((z + 1.0) * 0.5, 1.0 - (y + 1.0) * 0.5)
        } else if ny >= nx && ny >= nz {
            ((x + 1.0) * 0.5, (z + 1.0) * 0.5)
        } else {
            ((x + 1.0) * 0.5, 1.0 - (y + 1.0) * 0.5)
        };
        out.push(u.clamp(0.0, 1.0));
        out.push(v.clamp(0.0, 1.0));
    }
    out
}

fn compute_tangents(pos: &[f32], norm: &[f32], uvs: &[f32], indices: &[u32]) -> Vec<f32> {
    let v_count = pos.len() / 3;
    let mut tan1 = vec![0.0f32; v_count * 3];
    for tri in indices.chunks_exact(3) {
        let (i0, i1, i2) = (tri[0] as usize, tri[1] as usize, tri[2] as usize);
        let (Some(p0), Some(p1), Some(p2)) = (read_vec3(pos, i0), read_vec3(pos, i1), read_vec3(pos, i2)) else {
            continue;
        };
        let (Some(uv0), Some(uv1), Some(uv2)) = (read_vec2(uvs, i0), read_vec2(uvs, i1), read_vec2(uvs, i2)) else {
            continue;
        };
        let x1 = p1[0] - p0[0];
        let x2 = p2[0] - p0[0];
        let y1 = p1[1] - p0[1];
        let y2 = p2[1] - p0[1];
        let z1 = p1[2] - p0[2];
        let z2 = p2[2] - p0[2];

        let s1 = uv1[0] - uv0[0];
        let s2 = uv2[0] - uv0[0];
        let t1 = uv1[1] - uv0[1];
        let t2 = uv2[1] - uv0[1];
        let denom = s1 * t2 - s2 * t1;
        if denom.abs() < 1e-8 {
            continue;
        }
        let r = 1.0 / denom;
        let sdir = [
            (t2 * x1 - t1 * x2) * r,
            (t2 * y1 - t1 * y2) * r,
            (t2 * z1 - t1 * z2) * r,
        ];
        for idx in [i0, i1, i2] {
            if let Some(dst) = tan1.get_mut(idx * 3..idx * 3 + 3) {
                dst[0] += sdir[0];
                dst[1] += sdir[1];
                dst[2] += sdir[2];
            }
        }
    }

    let mut out = vec![0.0f32; v_count * 4];
    for (i, dst) in out.chunks_exact_mut(4).enumerate() {
        let n = read_vec3(norm, i).unwrap_or([0.0, 1.0, 0.0]);
        let t = read_vec3(&tan1, i).unwrap_or([1.0, 0.0, 0.0]);
        let dot = n[0] * t[0] + n[1] * t[1] + n[2] * t[2];
        let ortho = [t[0] - n[0] * dot, t[1] - n[1] * dot, t[2] - n[2] * dot];
        let len = (ortho[0] * ortho[0] + ortho[1] * ortho[1] + ortho[2] * ortho[2]).sqrt();
        if len > 1e-6 {
            dst[0] = ortho[0] / len;
            dst[1] = ortho[1] / len;
            dst[2] = ortho[2] / len;
            dst[3] = 1.0;
        } else {
            dst[0] = 1.0;
            dst[3] = 1.0;
        }
    }
    out
}
