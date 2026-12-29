//! Shared cross-platform facade (`engine-core`) sitting between `rust-core` (kodanima_core),
//! `engine-ui`, and OS runners (`android`, `windows`, `debian`).

pub use kodanima_core::{
    archive_batch, audio_mixer, brush_tip_cache, camera_physics, canvas_tools, chunk_engine,
    continuous_canvas, coop_lan, custom_brushes, dock_manager, export_engine, frame_interp,
    hardware_backend, hybrid_renderer, i18n, keymap_manager, khq_format, krita_brush_engine,
    lan_network, manga_engine, mesh_parser, mode_engines, module_orchestrator, paper_textures,
    power_perf, render_engine, rig_skinning, selection_engine, simd_blend, studio3d_paint,
    texture_decoder, timeline_symbol, workspace_studio,
};

/// Unified WGSL shader embedded from `assets/shaders/canvas_composite.wgsl` ensuring
/// identical compositing, blend modes, and screentone dots on Vulkan, DX12, and OpenGL.
pub const CANVAS_COMPOSITE_WGSL: &str = include_str!("../../../assets/shaders/canvas_composite.wgsl");

/// Exact network collaboration protocol constants shared identically with Android `MultiplayerStudioEngine.kt`.
pub struct CoopProtocolConstants;

impl CoopProtocolConstants {
    pub const TCP_CANVAS_PORT: u16 = 8765;
    pub const UDP_BEACON_PORT: u16 = 8766;
    pub const TCP_CONTROL_PORT: u16 = 8767;
    pub const BEACON_MAGIC: &'static str = "KODANIMA_ROOM_BEACON_V2";
    pub const MDNS_SERVICE_TYPE: &'static str = "_kodanima._tcp.local.";
}

#[derive(Debug, Clone, serde::Serialize, serde::Deserialize)]
pub struct ProjectManifest {
    pub schema_version: u32,
    pub format: String, // "koda2d" | "khq"
    pub created_on: String,
    pub app_version: String,
}

impl ProjectManifest {
    pub fn current(format: &str, platform_tag: &str) -> Self {
        Self {
            schema_version: 2,
            format: format.to_string(),
            created_on: platform_tag.to_string(),
            app_version: env!("CARGO_PKG_VERSION").to_string(),
        }
    }

    pub fn is_compatible(&self) -> bool {
        self.schema_version <= 2 && (self.format == "koda2d" || self.format == "khq")
    }
}
