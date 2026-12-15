/// Procedural paper and background texture generator (zero-panic, deterministic hash noise).
/// Matches the Kotlin `PaperTextureEngine` pixel-for-pixel across all paper types.

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum PaperPatternKind {
    None = 0,
    GrainyPaper = 1,
    FineGrid = 2,
    Dotted = 3,
    LinedNotebook = 4,
    Sulfite = 5,
    Watercolor = 6,
    CansonFineGrain = 7,
    Kraft = 8,
    AgedParchment = 9,
}

impl PaperPatternKind {
    pub fn from_id(id: i32) -> Self {
        match id {
            1 => Self::GrainyPaper,
            2 => Self::FineGrid,
            3 => Self::Dotted,
            4 => Self::LinedNotebook,
            5 => Self::Sulfite,
            6 => Self::Watercolor,
            7 => Self::CansonFineGrain,
            8 => Self::Kraft,
            9 => Self::AgedParchment,
            _ => Self::None,
        }
    }
}

#[inline]
fn hash2(x: i32, y: i32, seed: u32) -> f32 {
    let mut h = (x as u32)
        .wrapping_mul(374_761_393)
        .wrapping_add((y as u32).wrapping_mul(668_265_263))
        .wrapping_add(seed.wrapping_mul(2_246_822_519));
    h = (h ^ (h >> 13)).wrapping_mul(1_274_126_177);
    h ^= h >> 16;
    (h & 0x00FF_FFFF) as f32 / 16_777_215.0
}

#[inline]
fn value_noise(x: f32, y: f32, seed: u32) -> f32 {
    let xi = x.floor() as i32;
    let yi = y.floor() as i32;
    let xf = x - xi as f32;
    let yf = y - yi as f32;
    let u = xf * xf * (3.0 - 2.0 * xf);
    let v = yf * yf * (3.0 - 2.0 * yf);

    let n00 = hash2(xi, yi, seed);
    let n10 = hash2(xi + 1, yi, seed);
    let n01 = hash2(xi, yi + 1, seed);
    let n11 = hash2(xi + 1, yi + 1, seed);

    let nx0 = n00 + (n10 - n00) * u;
    let nx1 = n01 + (n11 - n01) * u;
    nx0 + (nx1 - nx0) * v
}

#[inline]
fn blend_channel(c: u8, delta: f32) -> u8 {
    (c as f32 + delta).round().clamp(0.0, 255.0) as u8
}

#[inline]
fn pack_argb(a: u8, r: u8, g: u8, b: u8) -> u32 {
    ((a as u32) << 24) | ((r as u32) << 16) | ((g as u32) << 8) | (b as u32)
}

/// Renders procedural paper texture over `out_argb` sized `width * height`.
/// Uses base `primary_argb` and `secondary_argb` with normalized `intensity` in `[0.0, 1.0]`.
pub fn render_paper_texture_argb(
    out_argb: &mut [u32],
    width: usize,
    height: usize,
    kind: PaperPatternKind,
    primary_argb: u32,
    secondary_argb: u32,
    intensity: f32,
) -> bool {
    let Some(total) = width.checked_mul(height) else {
        return false;
    };
    if total == 0 || out_argb.len() < total {
        return false;
    }

    let inten = intensity.clamp(0.0, 1.0);
    let pr = ((primary_argb >> 16) & 0xFF) as u8;
    let pg = ((primary_argb >> 8) & 0xFF) as u8;
    let pb = (primary_argb & 0xFF) as u8;

    let sr = ((secondary_argb >> 16) & 0xFF) as u8;
    let sg = ((secondary_argb >> 8) & 0xFF) as u8;
    let sb = (secondary_argb & 0xFF) as u8;

    let min_dim = (width.min(height) as f32).max(16.0);
    let step = (min_dim / 22.0).max(14.0);

    for y in 0..height {
        let fy = y as f32;
        let row = y * width;
        for x in 0..width {
            let fx = x as f32;
            let (mut r, mut g, mut b) = match kind {
                PaperPatternKind::Sulfite => {
                    // Subtle matte cellulose sheen
                    let fine = (hash2(x as i32, y as i32, 17) - 0.5) * 9.0 * inten;
                    let broad = (value_noise(fx * 0.04, fy * 0.04, 53) - 0.5) * 5.0 * inten;
                    let d = fine + broad;
                    (blend_channel(pr, d), blend_channel(pg, d), blend_channel(pb, d))
                }
                PaperPatternKind::Watercolor => {
                    // Cold-pressed organic cotton valleys & soft granulation
                    let n1 = value_noise(fx * 0.09, fy * 0.09, 101);
                    let n2 = value_noise(fx * 0.27, fy * 0.27, 211);
                    let n3 = hash2(x as i32, y as i32, 307);
                    let ridge = (n1 * 0.55 + n2 * 0.30 + n3 * 0.15) - 0.5;
                    let d = ridge * 38.0 * inten;
                    (
                        blend_channel(pr, d),
                        blend_channel(pg, d * 0.96),
                        blend_channel(pb, d * 0.90),
                    )
                }
                PaperPatternKind::CansonFineGrain => {
                    // Fine woven tooth ridges (diagonal + vertical weave)
                    let tooth = value_noise(fx * 0.45, fy * 0.45, 409) - 0.5;
                    let weave = (((fx * 0.7).sin() * (fy * 0.7).cos()) * 0.5) * 0.35;
                    let d = (tooth * 28.0 + weave * 14.0) * inten;
                    (blend_channel(pr, d), blend_channel(pg, d), blend_channel(pb, d))
                }
                PaperPatternKind::Kraft => {
                    // Warm recycled kraft base blended with organic wood fibers
                    let base_r = pr.min(226).max(165);
                    let base_g = pg.min(198).max(132);
                    let base_b = pb.min(156).max(94);
                    let grain = (value_noise(fx * 0.18, fy * 0.06, 521) - 0.5) * 26.0 * inten;
                    let speck = hash2(x as i32, y as i32, 613);
                    let fiber = if speck > 0.985 {
                        -38.0 * inten
                    } else if speck < 0.015 {
                        22.0 * inten
                    } else {
                        0.0
                    };
                    let d = grain + fiber;
                    (
                        blend_channel(base_r, d),
                        blend_channel(base_g, d * 0.92),
                        blend_channel(base_b, d * 0.80),
                    )
                }
                PaperPatternKind::AgedParchment => {
                    // Warm aged tone with edge vignette & soft parchment clouding
                    let nx = (fx / width as f32) * 2.0 - 1.0;
                    let ny = (fy / height as f32) * 2.0 - 1.0;
                    let dist2 = (nx * nx + ny * ny).clamp(0.0, 2.0);
                    let vig = -dist2 * 26.0 * inten;
                    let cloud = (value_noise(fx * 0.035, fy * 0.035, 733) - 0.5) * 24.0 * inten;
                    let speck = if hash2(x as i32, y as i32, 811) > 0.994 {
                        -32.0 * inten
                    } else {
                        0.0
                    };
                    let d = vig + cloud + speck;
                    (
                        blend_channel(pr, d * 0.78),
                        blend_channel(pg, d * 0.95),
                        blend_channel(pb, d * 1.18),
                    )
                }
                PaperPatternKind::GrainyPaper => {
                    let g_val = (hash2(x as i32, y as i32, 919) - 0.5) * 24.0 * inten;
                    (blend_channel(pr, g_val), blend_channel(pg, g_val), blend_channel(pb, g_val))
                }
                PaperPatternKind::FineGrid => {
                    let mx = (fx % step) < 1.2;
                    let my = (fy % step) < 1.2;
                    if mx || my {
                        let mix = inten * 0.55;
                        (
                            (pr as f32 * (1.0 - mix) + sr as f32 * mix).round() as u8,
                            (pg as f32 * (1.0 - mix) + sg as f32 * mix).round() as u8,
                            (pb as f32 * (1.0 - mix) + sb as f32 * mix).round() as u8,
                        )
                    } else {
                        (pr, pg, pb)
                    }
                }
                PaperPatternKind::Dotted => {
                    let cell_x = (fx % step) - step * 0.5;
                    let cell_y = (fy % step) - step * 0.5;
                    let rad = (step * 0.085).max(1.2);
                    if cell_x * cell_x + cell_y * cell_y <= rad * rad {
                        let mix = inten * 0.65;
                        (
                            (pr as f32 * (1.0 - mix) + sr as f32 * mix).round() as u8,
                            (pg as f32 * (1.0 - mix) + sg as f32 * mix).round() as u8,
                            (pb as f32 * (1.0 - mix) + sb as f32 * mix).round() as u8,
                        )
                    } else {
                        (pr, pg, pb)
                    }
                }
                PaperPatternKind::LinedNotebook => {
                    let margin_x = width as f32 * 0.11;
                    let is_margin = (fx - margin_x).abs() < 1.3;
                    let is_line = (fy % step) < 1.2;
                    if is_margin {
                        let mix = inten * 0.65;
                        (
                            (pr as f32 * (1.0 - mix) + 229.0 * mix).round() as u8,
                            (pg as f32 * (1.0 - mix) + 115.0 * mix).round() as u8,
                            (pb as f32 * (1.0 - mix) + 115.0 * mix).round() as u8,
                        )
                    } else if is_line {
                        let mix = inten * 0.55;
                        (
                            (pr as f32 * (1.0 - mix) + sr as f32 * mix).round() as u8,
                            (pg as f32 * (1.0 - mix) + sg as f32 * mix).round() as u8,
                            (pb as f32 * (1.0 - mix) + sb as f32 * mix).round() as u8,
                        )
                    } else {
                        (pr, pg, pb)
                    }
                }
                PaperPatternKind::None => (pr, pg, pb),
            };
            r = r.min(255);
            g = g.min(255);
            b = b.min(255);
            if let Some(slot) = out_argb.get_mut(row + x) {
                *slot = pack_argb(255, r, g, b);
            }
        }
    }

    true
}
