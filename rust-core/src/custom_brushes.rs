use std::f32::consts::PI;

#[derive(Debug, Clone)]
pub struct CustomBrushSpec<'a> {
    pub style: &'a str,
    pub primary_argb: u32,
    pub secondary_argb: u32,
    pub multi_colors: &'a [u32],
    pub multi_mix: f32,
    pub brush_size: f32,
    pub opacity: f32,
    pub hardness: f32,
    pub spacing: f32,
    pub bite_size: f32,
    pub wc_color_shift: f32,
    pub wc_blur_bleed: f32,
    pub wc_auto_dots: bool,
    pub wc_shape_idx: i32,
    pub wc_settled: bool,
    pub troinha_seed: u64,
    pub troinha_mechanics: &'a str,
    pub scenery_shape_idx: i32,
    pub scenery_blur: f32,
    pub scenery_particles: f32,
}

#[inline]
fn hash_u32(mut x: u32) -> u32 {
    x ^= x >> 16;
    x = x.wrapping_mul(0x7feb_352d);
    x ^= x >> 15;
    x = x.wrapping_mul(0x846c_a68b);
    x ^= x >> 16;
    x
}

#[inline]
fn hash_f32(a: i32, b: i32, seed: u32) -> f32 {
    let h = hash_u32(
        (a as u32)
            .wrapping_mul(374_761_393)
            .wrapping_add((b as u32).wrapping_mul(668_265_263))
            .wrapping_add(seed.wrapping_mul(1_442_695_041)),
    );
    (h & 0x00FF_FFFF) as f32 / 16_777_215.0
}

#[inline]
fn smoothstep(edge0: f32, edge1: f32, x: f32) -> f32 {
    let span = (edge1 - edge0).max(1e-5);
    let t = ((x - edge0) / span).clamp(0.0, 1.0);
    t * t * (3.0 - 2.0 * t)
}

#[inline]
fn unpack_argb(c: u32) -> (f32, f32, f32, f32) {
    let a = ((c >> 24) & 0xFF) as f32 / 255.0;
    let r = ((c >> 16) & 0xFF) as f32 / 255.0;
    let g = ((c >> 8) & 0xFF) as f32 / 255.0;
    let b = (c & 0xFF) as f32 / 255.0;
    (a, r, g, b)
}

#[inline]
fn pack_argb(a: f32, r: f32, g: f32, b: f32) -> u32 {
    let ai = (a.clamp(0.0, 1.0) * 255.0 + 0.5) as u32;
    let ri = (r.clamp(0.0, 1.0) * 255.0 + 0.5) as u32;
    let gi = (g.clamp(0.0, 1.0) * 255.0 + 0.5) as u32;
    let bi = (b.clamp(0.0, 1.0) * 255.0 + 0.5) as u32;
    (ai << 24) | (ri << 16) | (gi << 8) | bi
}

#[inline]
fn lerp_argb(c0: u32, c1: u32, t: f32) -> u32 {
    let k = t.clamp(0.0, 1.0);
    let (a0, r0, g0, b0) = unpack_argb(c0);
    let (a1, r1, g1, b1) = unpack_argb(c1);
    pack_argb(
        a0 + (a1 - a0) * k,
        r0 + (r1 - r0) * k,
        g0 + (g1 - g0) * k,
        b0 + (b1 - b0) * k,
    )
}

#[inline]
fn shift_hue_warm_cool(argb: u32, shift: f32, dab_idx: usize) -> u32 {
    let (a, r, g, b) = unpack_argb(argb);
    let s = shift.clamp(0.0, 1.0);
    let phase = ((dab_idx as f32 * 0.37).sin()) * 0.5 + 0.5;
    let warm_r = (r + 0.18 * s).min(1.0);
    let warm_g = (g + 0.07 * s).min(1.0);
    let cool_b = (b + 0.20 * s).min(1.0);
    let nr = r + (warm_r - r) * phase * s + (b * 0.14 * (1.0 - phase) * s);
    let ng = g + (warm_g - g) * s * 0.65;
    let nb = b + (cool_b - b) * (1.0 - phase) * s;
    pack_argb(a, nr, ng, nb)
}

#[inline]
fn blend_pixel_src_over(dst: &mut u32, src_r: f32, src_g: f32, src_b: f32, src_alpha: f32) {
    let sa = src_alpha.clamp(0.0, 1.0);
    if sa <= 0.002 {
        return;
    }
    let (da, dr, dg, db) = unpack_argb(*dst);
    let inv = 1.0 - sa;
    let oa = (sa + da * inv).clamp(0.0, 1.0);
    if oa <= 1e-4 {
        return;
    }
    let inv_oa = 1.0 / oa;
    let or = ((src_r * sa + dr * da * inv) * inv_oa).clamp(0.0, 1.0);
    let og = ((src_g * sa + dg * da * inv) * inv_oa).clamp(0.0, 1.0);
    let ob = ((src_b * sa + db * da * inv) * inv_oa).clamp(0.0, 1.0);
    *dst = pack_argb(oa, or, og, ob);
}

#[inline]
fn blend_stamp_disk(
    target: &mut [u32],
    w: usize,
    h: usize,
    cx: f32,
    cy: f32,
    rx: f32,
    ry: f32,
    rot_rad: f32,
    rgb_argb: u32,
    alpha: f32,
    hardness: f32,
    dirty: &mut [i32; 4],
) {
    let r_max = rx.max(ry).max(1.0) + 1.5;
    let min_x = (cx - r_max).floor().max(0.0) as i32;
    let max_x = (cx + r_max).ceil().min((w as i32) - 1) as i32;
    let min_y = (cy - r_max).floor().max(0.0) as i32;
    let max_y = (cy + r_max).ceil().min((h as i32) - 1) as i32;
    if min_x > max_x || min_y > max_y {
        return;
    }
    let (_, sr, sg, sb) = unpack_argb(rgb_argb);
    let cos_r = rot_rad.cos();
    let sin_r = rot_rad.sin();
    let inv_rx = 1.0 / rx.max(0.75);
    let inv_ry = 1.0 / ry.max(0.75);
    let hard = hardness.clamp(0.05, 0.99);

    for py in min_y..=max_y {
        let row = py as usize * w;
        let dy = py as f32 + 0.5 - cy;
        for px in min_x..=max_x {
            let dx = px as f32 + 0.5 - cx;
            let lx = (dx * cos_r + dy * sin_r) * inv_rx;
            let ly = (-dx * sin_r + dy * cos_r) * inv_ry;
            let dist = (lx * lx + ly * ly).sqrt();
            if dist >= 1.0 {
                continue;
            }
            let falloff = if dist <= hard {
                1.0
            } else {
                1.0 - smoothstep(hard, 1.0, dist)
            };
            let cov = falloff * alpha;
            if cov > 0.002 {
                blend_pixel_src_over(&mut target[row + px as usize], sr, sg, sb, cov);
                dirty[0] = dirty[0].min(px);
                dirty[1] = dirty[1].min(py);
                dirty[2] = dirty[2].max(px);
                dirty[3] = dirty[3].max(py);
            }
        }
    }
}

fn stamp_lorico_dab(
    target: &mut [u32],
    w: usize,
    h: usize,
    cx: f32,
    cy: f32,
    rad: f32,
    rot_rad: f32,
    color_argb: u32,
    alpha: f32,
    hardness: f32,
    dab_idx: usize,
    dirty: &mut [i32; 4],
) {
    let hw = (rad * 1.15).max(1.5);
    let hh = (rad * 0.72).max(1.2);
    let pad = hw.max(hh) + 3.0;
    let min_x = (cx - pad).floor().max(0.0) as i32;
    let max_x = (cx + pad).ceil().min((w as i32) - 1) as i32;
    let min_y = (cy - pad).floor().max(0.0) as i32;
    let max_y = (cy + pad).ceil().min((h as i32) - 1) as i32;
    if min_x > max_x || min_y > max_y {
        return;
    }
    let (_, sr, sg, sb) = unpack_argb(color_argb);
    let cos_r = rot_rad.cos();
    let sin_r = rot_rad.sin();
    let hard = hardness.clamp(0.15, 0.98);

    for py in min_y..=max_y {
        let row = py as usize * w;
        let dy = py as f32 + 0.5 - cy;
        for px in min_x..=max_x {
            let dx = px as f32 + 0.5 - cx;
            let lx = dx * cos_r + dy * sin_r;
            let ly = -dx * sin_r + dy * cos_r;
            // Irregular serrated rectangle edge
            let n_x = (hash_f32((lx * 0.5) as i32, py, dab_idx as u32) - 0.5) * hw * 0.34;
            let n_y = (hash_f32(px, (ly * 0.5) as i32, (dab_idx + 7) as u32) - 0.5) * hh * 0.34;
            let nx = (lx.abs() / (hw + n_x).max(0.8)).max(ly.abs() / (hh + n_y).max(0.8));
            if nx > 1.0 {
                continue;
            }
            let edge_fade = if nx <= hard { 1.0 } else { 1.0 - smoothstep(hard, 1.0, nx) };
            // Stipple dots ("pontilhado") inside and along edges
            let dot_n = hash_f32(px / 2, py / 2, (dab_idx * 13 + 3) as u32);
            let stipple = if nx > 0.65 {
                if dot_n > 0.42 { 1.0 } else { 0.18 }
            } else if dot_n > 0.84 {
                1.0
            } else {
                0.76
            };
            let cov = alpha * edge_fade * stipple;
            if cov > 0.002 {
                blend_pixel_src_over(&mut target[row + px as usize], sr, sg, sb, cov);
                dirty[0] = dirty[0].min(px);
                dirty[1] = dirty[1].min(py);
                dirty[2] = dirty[2].max(px);
                dirty[3] = dirty[3].max(py);
            }
        }
    }
}

fn stamp_goiaba_dab(
    target: &mut [u32],
    w: usize,
    h: usize,
    cx: f32,
    cy: f32,
    rad: f32,
    rot_rad: f32,
    top_argb: u32,
    bot_argb: u32,
    alpha: f32,
    hardness: f32,
    bite_size: f32,
    dirty: &mut [i32; 4],
) {
    let r = rad.max(1.8);
    let pad = r + 2.0;
    let min_x = (cx - pad).floor().max(0.0) as i32;
    let max_x = (cx + pad).ceil().min((w as i32) - 1) as i32;
    let min_y = (cy - pad).floor().max(0.0) as i32;
    let max_y = (cy + pad).ceil().min((h as i32) - 1) as i32;
    if min_x > max_x || min_y > max_y {
        return;
    }

    let cos_r = rot_rad.cos();
    let sin_r = rot_rad.sin();
    let bite_k = bite_size.clamp(0.15, 0.78);
    // Bite center offset on local +X/+Y rim
    let bx = r * 0.72;
    let by = -r * 0.28;
    let bite_r_top = r * bite_k;
    let bite_r_bot = r * (bite_k * 0.56);
    let hard = hardness.clamp(0.25, 0.99);

    let (_, tr, tg, tb) = unpack_argb(top_argb);
    let (_, br, bg, bb) = unpack_argb(bot_argb);

    for py in min_y..=max_y {
        let row = py as usize * w;
        let dy = py as f32 + 0.5 - cy;
        for px in min_x..=max_x {
            let dx = px as f32 + 0.5 - cx;
            let dist_main = (dx * dx + dy * dy).sqrt() / r;
            if dist_main >= 1.0 {
                continue;
            }
            let base_edge = if dist_main <= hard { 1.0 } else { 1.0 - smoothstep(hard, 1.0, dist_main) };
            let lx = dx * cos_r + dy * sin_r;
            let ly = -dx * sin_r + dy * cos_r;
            let db = ((lx - bx) * (lx - bx) + (ly - by) * (ly - by)).sqrt();

            // Layer 1 (Bottom): smaller circular bite cutout
            let cov_bot = if db < bite_r_bot - 0.8 {
                0.0
            } else if db < bite_r_bot + 0.8 {
                smoothstep(bite_r_bot - 0.8, bite_r_bot + 0.8, db) * base_edge * alpha
            } else {
                base_edge * alpha
            };

            // Layer 2 (Top): larger circular bite cutout
            let cov_top = if db < bite_r_top - 0.8 {
                0.0
            } else if db < bite_r_top + 0.8 {
                smoothstep(bite_r_top - 0.8, bite_r_top + 0.8, db) * base_edge * alpha
            } else {
                base_edge * alpha
            };

            let idx = row + px as usize;
            if cov_bot > 0.002 {
                blend_pixel_src_over(&mut target[idx], br, bg, bb, cov_bot);
                dirty[0] = dirty[0].min(px);
                dirty[1] = dirty[1].min(py);
                dirty[2] = dirty[2].max(px);
                dirty[3] = dirty[3].max(py);
            }
            if cov_top > 0.002 {
                blend_pixel_src_over(&mut target[idx], tr, tg, tb, cov_top);
                dirty[0] = dirty[0].min(px);
                dirty[1] = dirty[1].min(py);
                dirty[2] = dirty[2].max(px);
                dirty[3] = dirty[3].max(py);
            }
        }
    }
}

fn stamp_araca_watercolor_dab(
    target: &mut [u32],
    w: usize,
    h: usize,
    cx: f32,
    cy: f32,
    rad: f32,
    rot_rad: f32,
    color_argb: u32,
    alpha: f32,
    spec: &CustomBrushSpec,
    dab_idx: usize,
    dirty: &mut [i32; 4],
) {
    let shift_color = if spec.wc_settled {
        shift_hue_warm_cool(color_argb, spec.wc_color_shift, dab_idx)
    } else {
        color_argb
    };
    let bleed_mult = if spec.wc_settled {
        1.0 + spec.wc_blur_bleed.clamp(0.0, 1.0) * 0.48
    } else {
        1.0
    };
    let hard = if spec.wc_settled {
        (spec.hardness * 0.42).clamp(0.05, 0.55)
    } else {
        spec.hardness.clamp(0.15, 0.85)
    };
    let r = rad.max(1.5) * bleed_mult;
    let fmt = spec.wc_shape_idx.rem_euclid(8);

    match fmt {
        0 => {
            // Round Mop
            blend_stamp_disk(target, w, h, cx, cy, r, r, rot_rad, shift_color, alpha * 0.85, hard, dirty);
        }
        1 => {
            // Flat Wash
            blend_stamp_disk(target, w, h, cx, cy, r * 1.28, r * 0.48, rot_rad, shift_color, alpha * 0.82, hard, dirty);
        }
        2 => {
            // Filbert (Lengua de Gato)
            blend_stamp_disk(target, w, h, cx, cy, r * 1.15, r * 0.72, rot_rad, shift_color, alpha * 0.84, hard, dirty);
        }
        3 => {
            // Fan (Leque)
            for k in -2..=2 {
                let ang = rot_rad + k as f32 * 0.34;
                let ox = cx + ang.cos() * r * 0.42;
                let oy = cy + ang.sin() * r * 0.42;
                blend_stamp_disk(target, w, h, ox, oy, r * 0.55, r * 0.24, ang, shift_color, alpha * 0.55, hard, dirty);
            }
        }
        4 => {
            // Rigger / Fine Tapered
            blend_stamp_disk(target, w, h, cx, cy, r * 0.52, r * 0.52, rot_rad, shift_color, alpha * 0.94, (hard + 0.2).min(0.95), dirty);
        }
        5 => {
            // Natural Sponge / Dab
            for k in 0..5 {
                let ox = cx + (hash_f32(dab_idx as i32, k, 11) - 0.5) * r * 0.95;
                let oy = cy + (hash_f32(k, dab_idx as i32, 23) - 0.5) * r * 0.95;
                let sr = r * (0.28 + 0.32 * hash_f32(k, k, dab_idx as u32));
                blend_stamp_disk(target, w, h, ox, oy, sr, sr * 0.88, rot_rad, shift_color, alpha * 0.58, hard, dirty);
            }
        }
        6 => {
            // Broad Quill
            blend_stamp_disk(target, w, h, cx, cy, r * 1.18, r * 0.92, rot_rad, shift_color, alpha * 0.78, hard, dirty);
        }
        _ => {
            // 7: Split Wash (Dual Wet Twin Lobe)
            let nx = -rot_rad.sin() * r * 0.38;
            let ny = rot_rad.cos() * r * 0.38;
            blend_stamp_disk(target, w, h, cx + nx, cy + ny, r * 0.68, r * 0.52, rot_rad, shift_color, alpha * 0.72, hard, dirty);
            blend_stamp_disk(target, w, h, cx - nx, cy - ny, r * 0.68, r * 0.52, rot_rad, shift_color, alpha * 0.72, hard, dirty);
        }
    }

    // Wet pigment dots ("borramento automático com pontinhos") when settled after 3s
    if spec.wc_settled && spec.wc_auto_dots {
        let dot_count = 4;
        for d in 0..dot_count {
            let ang = hash_f32(dab_idx as i32, d, 71) * 2.0 * PI;
            let dist = r * (0.35 + 0.78 * hash_f32(d, dab_idx as i32, 97));
            let dx = cx + ang.cos() * dist;
            let dy = cy + ang.sin() * dist;
            let dr = (r * (0.09 + 0.08 * hash_f32(d, d, 31))).max(0.85);
            let dot_col = shift_hue_warm_cool(color_argb, (spec.wc_color_shift * 1.25).min(1.0), dab_idx + d + 5);
            blend_stamp_disk(target, w, h, dx, dy, dr, dr, 0.0, dot_col, alpha * 0.52, 0.55, dirty);
        }
    }
}

fn stamp_bob_scenery_dab(
    target: &mut [u32],
    w: usize,
    h: usize,
    cx: f32,
    cy: f32,
    rad: f32,
    rot_rad: f32,
    color_argb: u32,
    alpha: f32,
    spec: &CustomBrushSpec,
    dab_idx: usize,
    dirty: &mut [i32; 4],
) {
    let r = rad.max(2.0);
    let mix_k = spec.multi_mix.clamp(0.0, 1.0);
    let tone = lerp_argb(
        color_argb,
        spec.secondary_argb,
        mix_k * (0.25 + 0.55 * hash_f32(dab_idx as i32, 3, 19)),
    );
    let blur = spec.scenery_blur.clamp(0.0, 1.0);
    let eff_hard = (spec.hardness * (1.0 - blur * 0.78)).clamp(0.06, 0.96);
    let shape_id = spec.scenery_shape_idx.rem_euclid(10);

    match shape_id {
        0 => {
            // Folhagem Orgânica (5-lobe leaf cluster)
            for k in 0..5 {
                let a = rot_rad + k as f32 * (2.0 * PI / 5.0);
                let ox = cx + a.cos() * r * 0.42;
                let oy = cy + a.sin() * r * 0.42;
                blend_stamp_disk(target, w, h, ox, oy, r * 0.54, r * 0.34, a, tone, alpha * 0.78, eff_hard, dirty);
            }
        }
        1 => {
            // Pinheiro / Cipreste
            for tier in 0..3 {
                let tf = tier as f32;
                let ty = cy - r * (0.45 - tf * 0.42);
                let tw = r * (0.45 + tf * 0.32);
                let th = r * 0.36;
                blend_stamp_disk(target, w, h, cx, ty, tw, th, 0.0, tone, alpha * 0.85, eff_hard, dirty);
            }
        }
        2 => {
            // Nuvem Fofa
            let puffs = [(-0.48, 0.12, 0.52), (0.0, -0.18, 0.68), (0.50, 0.10, 0.50)];
            for (pxo, pyo, ps) in puffs {
                blend_stamp_disk(target, w, h, cx + pxo * r, cy + pyo * r, r * ps, r * ps * 0.82, 0.0, tone, alpha * 0.68, (eff_hard * 0.65).max(0.08), dirty);
            }
        }
        3 => {
            // Arbusto em Camadas
            for k in 0..4 {
                let ox = cx + (hash_f32(dab_idx as i32, k, 41) - 0.5) * r * 0.9;
                let oy = cy + (hash_f32(k, dab_idx as i32, 43) - 0.5) * r * 0.55;
                blend_stamp_disk(target, w, h, ox, oy, r * 0.58, r * 0.48, rot_rad, tone, alpha * 0.82, eff_hard, dirty);
            }
        }
        4 => {
            // Montanha / Rocha
            for k in 0..3 {
                let ox = cx + (k as f32 - 1.0) * r * 0.36;
                let oy = cy + (k as f32 - 1.0).abs() * r * 0.28;
                blend_stamp_disk(target, w, h, ox, oy, r * 0.55, r * 0.72, 0.25 * (k as f32 - 1.0), tone, alpha * 0.88, eff_hard.max(0.45), dirty);
            }
        }
        5 => {
            // Tufo de Grama
            for k in -2..=2 {
                let tilt = -0.32 * k as f32;
                let ox = cx + k as f32 * r * 0.22;
                blend_stamp_disk(target, w, h, ox, cy, r * 0.16, r * 0.82, tilt, tone, alpha * 0.88, eff_hard, dirty);
            }
        }
        6 => {
            // Pedra Irregular
            stamp_lorico_dab(target, w, h, cx, cy, r * 0.88, rot_rad, tone, alpha * 0.90, eff_hard, dab_idx, dirty);
        }
        7 => {
            // Onda / Reflexo Água
            for k in -1..=1 {
                blend_stamp_disk(target, w, h, cx + k as f32 * r * 0.3, cy + k as f32 * r * 0.26, r * 1.35, r * 0.17, 0.0, tone, alpha * 0.58, (eff_hard * 0.7).max(0.1), dirty);
            }
        }
        8 => {
            // Estrelas / Brilho
            blend_stamp_disk(target, w, h, cx, cy, r * 1.15, r * 0.18, 0.0, tone, alpha * 0.92, eff_hard, dirty);
            blend_stamp_disk(target, w, h, cx, cy, r * 0.18, r * 1.15, 0.0, tone, alpha * 0.92, eff_hard, dirty);
            blend_stamp_disk(target, w, h, cx, cy, r * 0.42, r * 0.42, 0.0, tone, alpha * 0.45, 0.15, dirty);
        }
        _ => {
            // 9: Galhos / Tronco
            blend_stamp_disk(target, w, h, cx, cy, r * 0.22, r * 1.05, rot_rad, tone, alpha * 0.92, eff_hard, dirty);
            blend_stamp_disk(target, w, h, cx + r * 0.28, cy - r * 0.32, r * 0.14, r * 0.65, rot_rad + 0.58, tone, alpha * 0.86, eff_hard, dirty);
            blend_stamp_disk(target, w, h, cx - r * 0.26, cy - r * 0.22, r * 0.12, r * 0.55, rot_rad - 0.62, tone, alpha * 0.86, eff_hard, dirty);
        }
    }

    // Granular environmental particles
    if spec.scenery_particles > 0.03 {
        let count = (2.0 + spec.scenery_particles * 9.0) as usize;
        for p in 0..count {
            let ang = hash_f32(dab_idx as i32, p as i32, 131) * 2.0 * PI;
            let dist = r * (0.45 + 0.95 * hash_f32(p as i32, dab_idx as i32, 149));
            let px = cx + ang.cos() * dist;
            let py = cy + ang.sin() * dist;
            let pr = (r * 0.14 * (0.5 + hash_f32(p as i32, p as i32, 17))).max(0.8);
            blend_stamp_disk(target, w, h, px, py, pr, pr, 0.0, tone, alpha * 0.64, eff_hard, dirty);
        }
    }
}

pub const MAX_DABS_PER_FRAME: usize = 96;

/// Bounded <= 32x32 local pixel readback average for wet pigment / smudge mixing.
pub fn sample_local_mix_color_argb(
    target: &[u32],
    width: usize,
    height: usize,
    cx: f32,
    cy: f32,
    radius_px: f32,
) -> Option<u32> {
    if width == 0 || height == 0 || target.len() < width * height {
        return None;
    }
    let half = radius_px.clamp(1.0, 15.0) as i32; // <= 31x31 window (strictly <= 32x32)
    let x0 = (cx.round() as i32 - half).clamp(0, width as i32 - 1);
    let x1 = (cx.round() as i32 + half).clamp(0, width as i32 - 1);
    let y0 = (cy.round() as i32 - half).clamp(0, height as i32 - 1);
    let y1 = (cy.round() as i32 + half).clamp(0, height as i32 - 1);
    let mut sum_a = 0u64;
    let mut sum_r = 0u64;
    let mut sum_g = 0u64;
    let mut sum_b = 0u64;
    let mut cnt = 0u64;
    for py in y0..=y1 {
        let row = py as usize * width;
        for px in x0..=x1 {
            if let Some(&c) = target.get(row + px as usize) {
                let a = (c >> 24) & 0xFF;
                if a > 8 {
                    sum_a += a as u64;
                    sum_r += ((c >> 16) & 0xFF) as u64 * a as u64;
                    sum_g += ((c >> 8) & 0xFF) as u64 * a as u64;
                    sum_b += (c & 0xFF) as u64 * a as u64;
                    cnt += 1;
                }
            }
        }
    }
    if cnt == 0 || sum_a == 0 {
        return None;
    }
    let avg_a = (sum_a / cnt).min(255) as u32;
    let avg_r = (sum_r / sum_a).min(255) as u32;
    let avg_g = (sum_g / sum_a).min(255) as u32;
    let avg_b = (sum_b / sum_a).min(255) as u32;
    Some((avg_a << 24) | (avg_r << 16) | (avg_g << 8) | avg_b)
}

/// Stamps one of the 6 Kodanima custom brushes (`lorico`, `tratico`, `goiaba`, `araca`, `troinha`, `bob`)
/// onto an ARGB/RGBA `u32` buffer using arc-length resampling capped at [MAX_DABS_PER_FRAME].
/// `points_5f` has 5 floats per point: `[x, y, pressure, tilt_x, orientation_rad]`.
/// Returns `[min_x, min_y, max_x, max_y, changed_flag(0|1)]`.
pub fn stamp_custom_brush_argb(
    target: &mut [u32],
    width: usize,
    height: usize,
    points_5f: &[f32],
    spec: &CustomBrushSpec,
) -> [i32; 5] {
    if width == 0 || height == 0 || target.len() < width * height || points_5f.len() < 5 {
        return [0, 0, 0, 0, 0];
    }

    let n_pts = points_5f.len() / 5;
    let mut dirty = [i32::MAX, i32::MAX, -1, -1];
    let base_step_px = (spec.brush_size * spec.spacing.clamp(0.03, 1.0)).max(1.25);
    let mut total_arc = 0.0f32;
    for i in 1..n_pts {
        let b0 = (i - 1) * 5;
        let b1 = i * 5;
        let dx = points_5f[b1] - points_5f[b0];
        let dy = points_5f[b1 + 1] - points_5f[b0 + 1];
        total_arc += (dx * dx + dy * dy).sqrt();
    }
    // Guarantee at most MAX_DABS_PER_FRAME dabs per batch by dynamically adjusting arc step
    let step_px = if total_arc > base_step_px * (MAX_DABS_PER_FRAME as f32) {
        total_arc / (MAX_DABS_PER_FRAME as f32)
    } else {
        base_step_px
    };

    let mut dab_idx: usize = 0;

    let mut stamp_at = |x: f32, y: f32, press: f32, tilt_x: f32, orient: f32, seg_ang: f32, vel_norm: f32, progress: f32| {
        let p_clamped = press.clamp(0.10, 1.4);
        let mut rad = (spec.brush_size * p_clamped * 0.5).max(0.9);
        let mut rot = seg_ang;
        let alpha = spec.opacity.clamp(0.03, 1.0);

        match spec.style {
            "lorico" => {
                stamp_lorico_dab(target, width, height, x, y, rad, rot, spec.primary_argb, alpha, spec.hardness, dab_idx, &mut dirty);
            }
            "tratico" => {
                // Stylus tilt, orientation & velocity-reactive calligraphic nib
                let vel_taper = (1.0 - vel_norm * 0.35).clamp(0.55, 1.15);
                let tilt_flat = (1.0 - tilt_x.abs().clamp(0.0, 1.0) * 0.52).clamp(0.38, 1.0);
                let taper_ends = if progress < 0.08 {
                    0.35 + (progress / 0.08) * 0.65
                } else if progress > 0.90 {
                    0.35 + ((1.0 - progress) / 0.10) * 0.65
                } else {
                    1.0
                };
                rad = (rad * vel_taper * taper_ends).max(0.8);
                rot = if orient.abs() > 0.02 { orient } else { seg_ang };
                blend_stamp_disk(target, width, height, x, y, rad * 1.18, rad * tilt_flat, rot, spec.primary_argb, alpha, spec.hardness.max(0.75), &mut dirty);
            }
            "goiaba" => {
                stamp_goiaba_dab(
                    target, width, height, x, y, rad, rot,
                    spec.primary_argb, spec.secondary_argb,
                    alpha, spec.hardness, spec.bite_size, &mut dirty,
                );
            }
            "araca" => {
                stamp_araca_watercolor_dab(target, width, height, x, y, rad, rot, spec.primary_argb, alpha, spec, dab_idx, &mut dirty);
            }
            "troinha" => {
                let palette = if spec.multi_colors.len() >= 2 {
                    spec.multi_colors
                } else {
                    &[spec.primary_argb, spec.secondary_argb]
                };
                let cnt = palette.len().clamp(2, 5);
                let mix_k = spec.multi_mix.clamp(0.0, 1.0);
                let pos = (progress * (cnt - 1) as f32 + dab_idx as f32 * 0.06 * mix_k) % ((cnt - 1) as f32).max(1.0);
                let i0 = (pos.floor() as usize).min(cnt - 1);
                let i1 = (i0 + 1).min(cnt - 1);
                let frac = ((pos - pos.floor()) * mix_k).clamp(0.0, 1.0);
                let mut col = lerp_argb(palette[i0], palette[i1], frac);
                if dab_idx % 4 == 0 && mix_k > 0.15 {
                    if let Some(local_bg) = sample_local_mix_color_argb(target, width, height, x, y, rad.min(12.0)) {
                        col = lerp_argb(col, local_bg, (mix_k * 0.25).clamp(0.0, 0.35));
                    }
                }

                let mechs = spec.troinha_mechanics;
                let mut sx = x;
                let mut sy = y;
                if mechs.contains("scatter") {
                    sx += (hash_f32(dab_idx as i32, 3, spec.troinha_seed as u32) - 0.5) * rad * 0.9;
                    sy += (hash_f32(3, dab_idx as i32, (spec.troinha_seed >> 8) as u32) - 0.5) * rad * 0.9;
                }
                if mechs.contains("lorico") {
                    stamp_lorico_dab(target, width, height, sx, sy, rad, rot, col, alpha, spec.hardness, dab_idx, &mut dirty);
                } else if mechs.contains("bristles") {
                    for b in -1..=1 {
                        let ox = sx - rot.sin() * (b as f32 * rad * 0.42);
                        let oy = sy + rot.cos() * (b as f32 * rad * 0.42);
                        blend_stamp_disk(target, width, height, ox, oy, rad * 0.42, rad * 0.42, rot, col, alpha * 0.85, spec.hardness, &mut dirty);
                    }
                } else {
                    let rx = if mechs.contains("chisel") { rad * 1.25 } else { rad };
                    let ry = if mechs.contains("chisel") { rad * 0.55 } else { rad };
                    blend_stamp_disk(target, width, height, sx, sy, rx, ry, rot, col, alpha, spec.hardness, &mut dirty);
                }
                if mechs.contains("dots") {
                    let dc = palette[(dab_idx + 1) % cnt];
                    let dx = sx + (hash_f32(dab_idx as i32, 11, 55) - 0.5) * rad * 1.1;
                    let dy = sy + (hash_f32(11, dab_idx as i32, 77) - 0.5) * rad * 1.1;
                    blend_stamp_disk(target, width, height, dx, dy, (rad * 0.22).max(1.0), (rad * 0.22).max(1.0), 0.0, dc, alpha * 0.9, 0.8, &mut dirty);
                }
            }
            "bob" => {
                stamp_bob_scenery_dab(target, width, height, x, y, rad, rot, spec.primary_argb, alpha, spec, dab_idx, &mut dirty);
            }
            _ => {
                blend_stamp_disk(target, width, height, x, y, rad, rad, rot, spec.primary_argb, alpha, spec.hardness, &mut dirty);
            }
        }
        dab_idx += 1;
    };

    if n_pts == 1 {
        stamp_at(points_5f[0], points_5f[1], points_5f[2], points_5f[3], points_5f[4], 0.0, 0.0, 0.5);
    } else {
        // Resample along true arc-length with persistent accumulator and MAX_DABS_PER_FRAME ceiling
        let mut accum_dist = 0.0f32;
        let mut walked_arc = 0.0f32;
        let safe_total_arc = total_arc.max(1.0);
        let init_ang = match (points_5f.get(5), points_5f.get(6)) {
            (Some(&nx), Some(&ny)) => (ny - points_5f[1]).atan2(nx - points_5f[0]),
            _ => 0.0,
        };
        stamp_at(
            points_5f[0], points_5f[1], points_5f[2], points_5f[3], points_5f[4],
            init_ang,
            0.0,
            0.0,
        );

        for i in 1..n_pts {
            if dab_idx >= MAX_DABS_PER_FRAME {
                break;
            }
            let b0 = (i - 1) * 5;
            let b1 = i * 5;
            let x0 = points_5f[b0];
            let y0 = points_5f[b0 + 1];
            let p0 = points_5f[b0 + 2];
            let t0 = points_5f[b0 + 3];
            let o0 = points_5f[b0 + 4];
            let x1 = points_5f[b1];
            let y1 = points_5f[b1 + 1];
            let p1 = points_5f[b1 + 2];
            let t1 = points_5f[b1 + 3];
            let o1 = points_5f[b1 + 4];

            let dx = x1 - x0;
            let dy = y1 - y0;
            let seg_len = (dx * dx + dy * dy).sqrt();
            if seg_len < 1e-4 {
                continue;
            }
            let seg_ang = dy.atan2(dx);
            let vel_norm = (seg_len / 45.0).clamp(0.0, 1.0);
            let mut cursor = step_px - accum_dist;
            while cursor <= seg_len && dab_idx < MAX_DABS_PER_FRAME {
                let u = (cursor / seg_len).clamp(0.0, 1.0);
                let prog = ((walked_arc + cursor) / safe_total_arc).clamp(0.0, 1.0);
                stamp_at(
                    x0 + dx * u,
                    y0 + dy * u,
                    p0 + (p1 - p0) * u,
                    t0 + (t1 - t0) * u,
                    o0 + (o1 - o0) * u,
                    seg_ang,
                    vel_norm,
                    prog,
                );
                cursor += step_px;
            }
            accum_dist = (seg_len - (cursor - step_px)).clamp(0.0, step_px);
            walked_arc += seg_len;
        }
    }

    if dirty[2] < 0 || dirty[3] < 0 {
        [0, 0, 0, 0, 0]
    } else {
        [dirty[0], dirty[1], dirty[2], dirty[3], 1]
    }
}
