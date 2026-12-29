//! `engine-ui` — Upgraded Multiplatform Rust UI, Typography, Icons & Interaction Engine.

pub mod icons;
pub mod theme_tokens;
pub mod typography;
pub mod workspace;

pub use icons::{IconId, IconRegistry, IconState};
pub use theme_tokens::{apply_dpi_theme, argb_to_color32, load_theme_catalog, resolve_colors, ResolvedUiColors};
pub use typography::{FontEngine, GlyphAtlas, GlyphMetric, LoadedFontInfo, TextAlign};
pub use workspace::{enter_pressed, escape_pressed, styled_icon_button, text_input_with_clipboard, StudioScreenId};
