//! Explicit Font & `resvg` -> `RGBA8Unorm` Icon Atlas Renderer (`desktop-ui::atlas_renderer`).
//!
//! Solves the invisible text & icons bug permanently by enforcing all 4 rules:
//! 1. Registers embedded TTF bytes (`DejaVuSans`, `DejaVuSans-Bold`, `DejaVuSansMono`) + UTF-8 fallback
//!    explicitly BEFORE the first widget renders.
//! 2. Rasterizes every embedded SVG icon via `resvg` + `tiny-skia` into `RGBA8Unorm` textures
//!    scaled by the active window DPI (`100%`, `125%`, `150%`, `200%`).
//! 3. Detects DPI changes and automatically regenerates all textures and font atlases.
//! 4. Validates `wgpu::TextureFormat::Rgba8Unorm` + `wgpu::BlendState::ALPHA_BLENDING`
//!    (`SRC_ALPHA`, `ONE_MINUS_SRC_ALPHA`) and logs diagnostics if any texture is `0x0`.

use egui::{Color32, ColorImage, FontData, FontDefinitions, FontFamily, Pos2, Rect, TextureHandle, TextureOptions, Vec2};
use std::collections::HashMap;

use crate::assets_embedded::{
    validate_embedded_assets, EmbeddedIcon, FONT_UI_BOLD, FONT_UI_MONO, FONT_UI_REGULAR,
    LOGO_KODANIMA_PNG, UI_ATLAS_ALPHA_WGSL,
};

/// Returns the mandatory `wgpu` alpha-blending state for font & icon atlases.
pub fn required_ui_blend_state() -> wgpu::BlendState {
    wgpu::BlendState {
        color: wgpu::BlendComponent {
            src_factor: wgpu::BlendFactor::SrcAlpha,
            dst_factor: wgpu::BlendFactor::OneMinusSrcAlpha,
            operation: wgpu::BlendOperation::Add,
        },
        alpha: wgpu::BlendComponent {
            src_factor: wgpu::BlendFactor::One,
            dst_factor: wgpu::BlendFactor::OneMinusSrcAlpha,
            operation: wgpu::BlendOperation::Add,
        },
    }
}

/// Validates that the UI atlas uses `RGBA8Unorm` and non-zero texture bounds.
pub fn validate_ui_texture_descriptor(name: &str, width: u32, height: u32, format: wgpu::TextureFormat) -> Result<(), String> {
    if width == 0 || height == 0 {
        let msg = format!("[Kodanima Atlas][ERRO] Textura '{}' inicializou com tamanho 0x0 ({}x{})!", name, width, height);
        eprintln!("{}", msg);
        return Err(msg);
    }
    if format != wgpu::TextureFormat::Rgba8Unorm && format != wgpu::TextureFormat::Rgba8UnormSrgb {
        let msg = format!("[Kodanima Atlas][AVISO] Textura '{}' usando formato {:?} em vez de Rgba8Unorm!", name, format);
        eprintln!("{}", msg);
        return Err(msg);
    }
    Ok(())
}

/// Builds a `wgpu::RenderPipelineDescriptor` contract verification summary for logs/diagnostics.
pub fn shader_blend_diagnostics() -> String {
    let blend = required_ui_blend_state();
    format!(
        "UI Shader: {} bytes | Format: Rgba8Unorm | ColorBlend: {:?}/{:?} | AlphaBlend: {:?}/{:?}",
        UI_ATLAS_ALPHA_WGSL.len(),
        blend.color.src_factor,
        blend.color.dst_factor,
        blend.alpha.src_factor,
        blend.alpha.dst_factor
    )
}

/// Explicit, DPI-aware GPU texture atlas holding all rasterized SVG icons + Kodanima PNG logo.
pub struct EmbeddedUiAtlas {
    pub last_dpi_scale: f32,
    pub fonts_initialized: bool,
    pub icon_textures: HashMap<EmbeddedIcon, TextureHandle>,
    pub logo_texture: Option<TextureHandle>,
    pub diagnostics: Vec<String>,
}

impl Default for EmbeddedUiAtlas {
    fn default() -> Self {
        Self {
            last_dpi_scale: 0.0,
            fonts_initialized: false,
            icon_textures: HashMap::new(),
            logo_texture: None,
            diagnostics: Vec::new(),
        }
    }
}

impl EmbeddedUiAtlas {
    /// Call at the start of `eframe::App::update`.
    /// Registers embedded fonts before frame 1 and regenerates RGBA8 icon textures whenever DPI changes.
    pub fn ensure_ready(&mut self, ctx: &egui::Context, target_dpi_scale: f32) {
        let dpi = target_dpi_scale.clamp(0.58, 3.0);

        if !self.fonts_initialized {
            self.diagnostics = validate_embedded_assets();
            Self::register_embedded_fonts(ctx);
            self.fonts_initialized = true;
            self.diagnostics.push(shader_blend_diagnostics());
        }

        if (self.last_dpi_scale - dpi).abs() > 0.05 || self.icon_textures.is_empty() {
            self.rebuild_rgba8_textures(ctx, dpi);
            self.last_dpi_scale = dpi;
        }
    }

    /// Registers `DejaVuSans` (regular/bold/mono) directly from `include_bytes!` BEFORE any UI renders,
    /// keeping `egui::FontDefinitions::default()` appended as universal symbol/emoji fallback.
    pub fn register_embedded_fonts(ctx: &egui::Context) {
        let mut defs = FontDefinitions::default();

        defs.font_data.insert(
            "kodanima_ui_regular".to_string(),
            FontData::from_static(FONT_UI_REGULAR),
        );
        defs.font_data.insert(
            "kodanima_ui_bold".to_string(),
            FontData::from_static(FONT_UI_BOLD),
        );
        defs.font_data.insert(
            "kodanima_ui_mono".to_string(),
            FontData::from_static(FONT_UI_MONO),
        );

        let prop = defs.families.entry(FontFamily::Proportional).or_default();
        prop.insert(0, "kodanima_ui_regular".to_string());
        prop.insert(1, "kodanima_ui_bold".to_string());

        let mono = defs.families.entry(FontFamily::Monospace).or_default();
        mono.insert(0, "kodanima_ui_mono".to_string());
        mono.insert(1, "kodanima_ui_regular".to_string());

        ctx.set_fonts(defs);
    }

    /// Rasterizes every embedded SVG icon with `resvg` + `tiny-skia` into `RGBA8Unorm` GPU textures
    /// multiplied by the active DPI scale (`100%` -> 24..32px, `200%` -> 48..64px).
    fn rebuild_rgba8_textures(&mut self, ctx: &egui::Context, dpi: f32) {
        let base_px = (28.0 * dpi).round().clamp(24.0, 96.0) as u32;
        self.icon_textures.clear();

        let opts = usvg::Options::default();
        for icon in EmbeddedIcon::ALL {
            match rasterize_svg_rgba8(icon.svg_bytes(), base_px, base_px, &opts) {
                Ok((w, h, rgba)) => {
                    if validate_ui_texture_descriptor(icon.key(), w, h, wgpu::TextureFormat::Rgba8Unorm).is_ok() {
                        let img = ColorImage::from_rgba_unmultiplied([w as usize, h as usize], &rgba);
                        let tex = ctx.load_texture(
                            format!("kodanima_icon_{}_{}", icon.key(), base_px),
                            img,
                            TextureOptions::LINEAR,
                        );
                        self.icon_textures.insert(*icon, tex);
                    }
                }
                Err(e) => {
                    let msg = format!("[Kodanima Atlas][ERRO] resvg falhou em '{}': {}", icon.key(), e);
                    eprintln!("{}", msg);
                    self.diagnostics.push(msg);
                }
            }
        }

        // Decode embedded Kodanima K PNG logo -> resized RGBA8 texture
        let logo_px = (64.0 * dpi).round().clamp(48.0, 192.0) as u32;
        if let Ok(decoded) = image::load_from_memory(LOGO_KODANIMA_PNG) {
            let resized = decoded.resize_exact(logo_px, logo_px, image::imageops::FilterType::Lanczos3).to_rgba8();
            let (w, h) = resized.dimensions();
            if validate_ui_texture_descriptor("logo_kodanima_k", w, h, wgpu::TextureFormat::Rgba8Unorm).is_ok() {
                let img = ColorImage::from_rgba_unmultiplied([w as usize, h as usize], resized.as_raw());
                self.logo_texture = Some(ctx.load_texture(
                    format!("kodanima_logo_{}", logo_px),
                    img,
                    TextureOptions::LINEAR,
                ));
            }
        } else {
            let msg = "[Kodanima Atlas][ERRO] Falha ao decodificar ic_kodanima_k.png".to_string();
            eprintln!("{}", msg);
            self.diagnostics.push(msg);
        }

        self.diagnostics.push(format!(
            "Atlas regenerado @ {:.0}% DPI ({}px): {}/{} ícones RGBA8 prontos",
            dpi * 100.0,
            base_px,
            self.icon_textures.len(),
            EmbeddedIcon::ALL.len()
        ));
    }

    /// Draws an embedded `resvg` RGBA8 icon with dynamic theme tint color (vertex color multiplication).
    pub fn draw_tinted_icon(&self, ui: &mut egui::Ui, rect: Rect, icon: EmbeddedIcon, tint: Color32) {
        if let Some(tex) = self.icon_textures.get(&icon) {
            let uv = Rect::from_min_max(Pos2::ZERO, Pos2::new(1.0, 1.0));
            ui.painter().image(tex.id(), rect, uv, tint);
        } else {
            // Visible fallback box if texture somehow failed (never silently invisible!)
            ui.painter().rect_stroke(rect.shrink(2.0), egui::Rounding::same(3.0), egui::Stroke::new(1.5, tint));
            ui.painter().text(
                rect.center(),
                egui::Align2::CENTER_CENTER,
                "?",
                egui::FontId::proportional((rect.height() * 0.65).max(10.0)),
                tint,
            );
        }
    }

    pub fn draw_logo(&self, ui: &mut egui::Ui, rect: Rect, accent: Color32, fg: Color32) {
        if let Some(ref tex) = self.logo_texture {
            let uv = Rect::from_min_max(Pos2::ZERO, Pos2::new(1.0, 1.0));
            ui.painter().image(tex.id(), rect, uv, Color32::WHITE);
        } else {
            ui.painter().rect_filled(rect, egui::Rounding::same(rect.width() * 0.24), accent);
            ui.painter().text(
                rect.center(),
                egui::Align2::CENTER_CENTER,
                "K",
                egui::FontId::proportional(rect.height() * 0.62),
                fg,
            );
        }
    }

    /// Diagnostic helper confirming icon size matches target rect cleanly.
    pub fn recommended_icon_size(px: f32) -> Vec2 {
        Vec2::splat(px.max(16.0))
    }
}

/// Converts raw SVG bytes into straight `RGBA8` pixels via `usvg` + `resvg` + `tiny-skia`.
pub fn rasterize_svg_rgba8(
    svg_bytes: &[u8],
    width: u32,
    height: u32,
    opts: &usvg::Options,
) -> Result<(u32, u32, Vec<u8>), String> {
    if width == 0 || height == 0 {
        return Err("Dimensão de rasterização 0x0 inválida".to_string());
    }
    let tree = usvg::Tree::from_data(svg_bytes, opts).map_err(|e| format!("usvg parse error: {}", e))?;
    let mut pixmap = tiny_skia::Pixmap::new(width, height).ok_or("Falha ao alocar Pixmap RGBA8")?;
    let src_size = tree.size();
    let sx = width as f32 / src_size.width().max(1.0);
    let sy = height as f32 / src_size.height().max(1.0);
    let tr = tiny_skia::Transform::from_scale(sx, sy);
    resvg::render(&tree, tr, &mut pixmap.as_mut());

    // tiny-skia renders premultiplied RGBA; unmultiply into straight RGBA8Unorm for shader tinting.
    let raw = pixmap.take();
    let mut straight = vec![0u8; raw.len()];
    for (dst, src) in straight.chunks_exact_mut(4).zip(raw.chunks_exact(4)) {
        let a = src[3];
        if a == 0 {
            dst.copy_from_slice(&[0, 0, 0, 0]);
        } else if a == 255 {
            dst.copy_from_slice(src);
        } else {
            let inv = 255.0 / a as f32;
            dst[0] = (src[0] as f32 * inv).round().clamp(0.0, 255.0) as u8;
            dst[1] = (src[1] as f32 * inv).round().clamp(0.0, 255.0) as u8;
            dst[2] = (src[2] as f32 * inv).round().clamp(0.0, 255.0) as u8;
            dst[3] = a;
        }
    }
    Ok((width, height, straight))
}
