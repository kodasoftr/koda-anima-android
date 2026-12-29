//! `desktop-ui` — Native Rust 1:1 ChromeOS/Tablet UI replica with 100% embedded fonts,
//! `resvg` -> `RGBA8Unorm` icon atlas, DPI-change regeneration, alpha-blend validation,
//! and smooth per-frame easing animations.

pub mod assets_embedded;
pub mod atlas_renderer;
pub mod chromeos_layout;
pub mod easing;

pub use assets_embedded::{validate_embedded_assets, EmbeddedIcon, FONT_UI_BOLD, FONT_UI_MONO, FONT_UI_REGULAR, LOGO_KODANIMA_PNG, UI_ATLAS_ALPHA_WGSL};
pub use atlas_renderer::{rasterize_svg_rgba8, required_ui_blend_state, shader_blend_diagnostics, validate_ui_texture_descriptor, EmbeddedUiAtlas};
pub use chromeos_layout::{render_chromeos_shell, resolve_chromeos_theme, ChromeOsShellState, ChromeOsTheme};
pub use easing::{AnimatedValue, ChromeOsUiAnimations, EaseKind};
