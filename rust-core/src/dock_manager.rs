//! Native Rust `DockManager` & `WorkspaceProfile` layout engine for Koda Anima 2D.
//!
//! Owns the full docking tree, panel collapse/minimize/resize/re-dock/float state,
//! responsive viewport clamping (phone / tablet / external display), and factory
//! layout restoration independently for each studio profile:
//! `KodanimaMod`, `TonyMode`, `ClipMode`, `ClipNeo`, `FlaxNeo`.
//!
//! Zero panics: all arithmetic is clamped/finite-checked and serialization falls
//! back gracefully across the JNI boundary.

use serde::{Deserialize, Serialize};
use std::sync::{OnceLock, RwLock};
use crate::mode_engines;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum WorkspaceProfile {
    KodanimaMod,
    TonyMode,
    ClipMode,
    ClipNeo,
    FlaxNeo,
}

impl WorkspaceProfile {
    pub fn from_id(raw: &str) -> Self {
        match raw.trim().to_ascii_uppercase().as_str() {
            "TONY_MODE" | "TONY" => Self::TonyMode,
            "CLIP_MODE" | "CLIP" => Self::ClipMode,
            "CLIP_NEO" | "CLIP_NEX" | "NEO" => Self::ClipNeo,
            "FLAX_NEO" | "FLAX" => Self::FlaxNeo,
            _ => Self::KodanimaMod,
        }
    }

    pub fn id(&self) -> &'static str {
        match self {
            Self::KodanimaMod => "KODANIMA_MOD",
            Self::TonyMode => "TONY_MODE",
            Self::ClipMode => "CLIP_MODE",
            Self::ClipNeo => "CLIP_NEO",
            Self::FlaxNeo => "FLAX_NEO",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum DockRegion {
    Left,
    Right,
    Top,
    Bottom,
    Floating,
    CollapsedEdge,
}

impl DockRegion {
    pub fn from_id(raw: &str) -> Self {
        match raw.trim().to_ascii_uppercase().as_str() {
            "LEFT" => Self::Left,
            "RIGHT" => Self::Right,
            "TOP" => Self::Top,
            "BOTTOM" => Self::Bottom,
            "FLOATING" => Self::Floating,
            "COLLAPSED_EDGE" | "COLLAPSED" => Self::CollapsedEdge,
            _ => Self::Right,
        }
    }

    pub fn id(&self) -> &'static str {
        match self {
            Self::Left => "LEFT",
            Self::Right => "RIGHT",
            Self::Top => "TOP",
            Self::Bottom => "BOTTOM",
            Self::Floating => "FLOATING",
            Self::CollapsedEdge => "COLLAPSED_EDGE",
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PanelState {
    pub id: String,
    pub title: String,
    pub region: DockRegion,
    pub restore_region: DockRegion,
    pub size_dp: f32,
    pub min_size_dp: f32,
    pub max_size_dp: f32,
    pub collapsed: bool,
    pub visible: bool,
    pub tab_group: String,
    pub tab_order: i32,
    pub float_x: f32,
    pub float_y: f32,
    pub float_w: f32,
    pub float_h: f32,
}

impl PanelState {
    #[allow(clippy::too_many_arguments)]
    fn new(
        id: &str,
        title: &str,
        region: DockRegion,
        size_dp: f32,
        min_size_dp: f32,
        max_size_dp: f32,
        tab_group: &str,
        tab_order: i32,
    ) -> Self {
        Self {
            id: id.to_string(),
            title: title.to_string(),
            region,
            restore_region: if region == DockRegion::CollapsedEdge {
                DockRegion::Right
            } else {
                region
            },
            size_dp,
            min_size_dp,
            max_size_dp,
            collapsed: region == DockRegion::CollapsedEdge,
            visible: true,
            tab_group: tab_group.to_string(),
            tab_order,
            float_x: 48.0,
            float_y: 72.0,
            float_w: 220.0,
            float_h: 260.0,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DockLayoutState {
    pub profile: WorkspaceProfile,
    pub panels: Vec<PanelState>,
    pub left_dock_dp: f32,
    pub right_dock_dp: f32,
    pub top_dock_dp: f32,
    pub bottom_dock_dp: f32,
    pub chrome_hidden: bool,
    pub last_viewport_w_dp: f32,
    pub last_viewport_h_dp: f32,
}

fn sanitize_f32(v: f32, fallback: f32) -> f32 {
    if v.is_finite() { v } else { fallback }
}

impl DockLayoutState {
    /// Produces the exact factory docking layout matching each reference workspace.
    pub fn factory_default(profile: WorkspaceProfile) -> Self {
        match profile {
            WorkspaceProfile::TonyMode => Self {
                profile,
                panels: vec![
                    PanelState::new("tony_tools", "Tools", DockRegion::Left, 34.0, 28.0, 48.0, "rail", 0),
                    PanelState::new("tony_node_view", "Node View", DockRegion::Right, 196.0, 120.0, 340.0, "right_top", 0),
                    PanelState::new("tony_colour", "Colour", DockRegion::Right, 196.0, 120.0, 340.0, "right_bottom", 0),
                    PanelState::new("tony_tool_props", "Tool Properties", DockRegion::Right, 196.0, 120.0, 340.0, "right_bottom", 1),
                    PanelState::new("tony_pegs", "Pegs / Deform", DockRegion::Right, 196.0, 120.0, 340.0, "right_bottom", 2),
                    PanelState::new("tony_timeline", "Timeline / Xsheet", DockRegion::Bottom, 134.0, 88.0, 280.0, "bottom", 0),
                ],
                left_dock_dp: 34.0,
                right_dock_dp: 196.0,
                top_dock_dp: 0.0,
                bottom_dock_dp: 134.0,
                chrome_hidden: false,
                last_viewport_w_dp: 800.0,
                last_viewport_h_dp: 420.0,
            },
            WorkspaceProfile::ClipMode => Self {
                profile,
                panels: vec![
                    PanelState::new("clip_tool_rail", "Tool", DockRegion::Left, 28.0, 24.0, 44.0, "rail", 0),
                    PanelState::new("clip_sub_tool", "Sub Tool", DockRegion::Left, 152.0, 96.0, 280.0, "left_stack", 0),
                    PanelState::new("clip_tool_prop", "Tool Property", DockRegion::Left, 152.0, 96.0, 280.0, "left_stack", 1),
                    PanelState::new("clip_color_wheel", "Color Wheel", DockRegion::Left, 152.0, 96.0, 280.0, "left_stack", 2),
                    PanelState::new("clip_navigator", "Navigator", DockRegion::Right, 168.0, 108.0, 300.0, "right_stack", 0),
                    PanelState::new("clip_layer_prop", "Layer Property", DockRegion::Right, 168.0, 108.0, 300.0, "right_stack", 1),
                    PanelState::new("clip_layers", "Layer", DockRegion::Right, 168.0, 108.0, 300.0, "right_stack", 2),
                    PanelState::new("clip_timeline", "Timeline", DockRegion::Bottom, 128.0, 88.0, 260.0, "bottom", 0),
                ],
                left_dock_dp: 152.0,
                right_dock_dp: 168.0,
                top_dock_dp: 0.0,
                bottom_dock_dp: 128.0,
                chrome_hidden: false,
                last_viewport_w_dp: 800.0,
                last_viewport_h_dp: 420.0,
            },
            WorkspaceProfile::ClipNeo => {
                let mut layers_drawer = PanelState::new(
                    "neo_layers_drawer",
                    "Layers",
                    DockRegion::CollapsedEdge,
                    188.0,
                    140.0,
                    280.0,
                    "drawer",
                    0,
                );
                layers_drawer.restore_region = DockRegion::Right;
                layers_drawer.collapsed = true;
                Self {
                    profile,
                    panels: vec![
                        PanelState::new("neo_tool_pill", "Tools", DockRegion::Left, 48.0, 44.0, 64.0, "pill", 0),
                        layers_drawer,
                        PanelState::new("neo_frames_viewer", "Frames Viewer", DockRegion::Bottom, 68.0, 56.0, 130.0, "bottom", 0),
                    ],
                    left_dock_dp: 48.0,
                    right_dock_dp: 188.0,
                    top_dock_dp: 0.0,
                    bottom_dock_dp: 68.0,
                    chrome_hidden: false,
                    last_viewport_w_dp: 800.0,
                    last_viewport_h_dp: 420.0,
                }
            }
            WorkspaceProfile::FlaxNeo => Self {
                profile,
                panels: vec![
                    PanelState::new("flax_timeline", "Timeline", DockRegion::Bottom, 126.0, 86.0, 260.0, "timeline", 0),
                    PanelState::new("flax_properties", "Properties", DockRegion::Right, 186.0, 124.0, 320.0, "right_inspector", 0),
                    PanelState::new("flax_library", "Library", DockRegion::Right, 186.0, 124.0, 320.0, "right_inspector", 1),
                    PanelState::new("flax_tools", "Tools", DockRegion::Right, 52.0, 42.0, 72.0, "far_right_tools", 0),
                ],
                left_dock_dp: 0.0,
                right_dock_dp: 186.0,
                top_dock_dp: 118.0,
                bottom_dock_dp: 126.0,
                chrome_hidden: false,
                last_viewport_w_dp: 800.0,
                last_viewport_h_dp: 420.0,
            },
            WorkspaceProfile::KodanimaMod => Self {
                profile,
                panels: vec![
                    PanelState::new("koda_tools", "Tools", DockRegion::Left, 48.0, 40.0, 72.0, "left", 0),
                    PanelState::new("koda_layers", "Layers", DockRegion::Right, 180.0, 120.0, 320.0, "right", 0),
                    PanelState::new("koda_timeline", "Timeline", DockRegion::Bottom, 120.0, 84.0, 240.0, "bottom", 0),
                ],
                left_dock_dp: 48.0,
                right_dock_dp: 180.0,
                top_dock_dp: 0.0,
                bottom_dock_dp: 120.0,
                chrome_hidden: false,
                last_viewport_w_dp: 800.0,
                last_viewport_h_dp: 420.0,
            },
        }
    }

    /// Adapts dock dimensions so the center canvas/stage always retains usable area
    /// across phone portrait, foldable, tablet, and desktop monitor dimensions.
    pub fn clamp_to_viewport(&mut self, viewport_w_dp: f32, viewport_h_dp: f32) {
        let vw = if viewport_w_dp.is_finite() && viewport_w_dp > 0.0 {
            viewport_w_dp.max(280.0)
        } else {
            800.0
        };
        let vh = if viewport_h_dp.is_finite() && viewport_h_dp > 0.0 {
            viewport_h_dp.max(320.0)
        } else {
            420.0
        };
        self.last_viewport_w_dp = vw;
        self.last_viewport_h_dp = vh;

        let is_compact = vw < 600.0;
        let min_canvas_w = if is_compact { 84.0 } else { 180.0 };
        let max_side_single = (vw * if is_compact { 0.42 } else { 0.34 }).max(96.0);
        let max_side_dual = ((vw - min_canvas_w - 40.0) * 0.48).max(84.0);
        let max_vert = (vh * 0.44).max(76.0);

        let has_dual_side = self.profile == WorkspaceProfile::ClipMode;
        let side_cap = if has_dual_side { max_side_dual } else { max_side_single };

        self.left_dock_dp = sanitize_f32(self.left_dock_dp, if has_dual_side { 120.0 } else { 0.0 }).clamp(
            if has_dual_side { 84.0 } else { 0.0 },
            side_cap,
        );
        self.right_dock_dp = sanitize_f32(self.right_dock_dp, 160.0).clamp(96.0.min(side_cap), side_cap);

        // Enforce combined side-dock sum cap so the center canvas always keeps usable width.
        let rail_reserve = match self.profile {
            WorkspaceProfile::TonyMode => 34.0,
            WorkspaceProfile::ClipMode => 30.0,
            WorkspaceProfile::FlaxNeo => 54.0,
            _ => 0.0,
        };
        let max_combined_sides = (vw - min_canvas_w - rail_reserve).max(96.0);
        let combined = self.left_dock_dp + self.right_dock_dp;
        if combined > max_combined_sides && combined > 0.001 {
            let ratio = (max_combined_sides / combined).clamp(0.0, 1.0);
            self.left_dock_dp = (self.left_dock_dp * ratio).max(if has_dual_side { 68.0 } else { 0.0 });
            self.right_dock_dp = (max_combined_sides - self.left_dock_dp).max(72.0);
        }

        self.top_dock_dp = sanitize_f32(self.top_dock_dp, 110.0).clamp(0.0, max_vert);
        self.bottom_dock_dp = sanitize_f32(self.bottom_dock_dp, 120.0).clamp(56.0, max_vert);

        for p in &mut self.panels {
            let safe_min = sanitize_f32(p.min_size_dp, 64.0).clamp(20.0, 420.0);
            let safe_max = sanitize_f32(p.max_size_dp, 280.0).clamp(safe_min, 640.0);
            p.min_size_dp = safe_min;
            p.max_size_dp = safe_max;
            let max_s = match p.region {
                DockRegion::Left | DockRegion::Right => safe_max.min(side_cap).max(safe_min),
                DockRegion::Top | DockRegion::Bottom => safe_max.min(max_vert).max(safe_min),
                _ => safe_max,
            };
            p.size_dp = sanitize_f32(p.size_dp, safe_min).clamp(safe_min, max_s);
            p.float_w = sanitize_f32(p.float_w, 220.0).clamp(140.0, (vw - 24.0).max(160.0));
            p.float_h = sanitize_f32(p.float_h, 240.0).clamp(120.0, (vh - 64.0).max(140.0));
            p.float_x = sanitize_f32(p.float_x, 32.0).clamp(4.0, (vw - p.float_w - 4.0).max(4.0));
            p.float_y = sanitize_f32(p.float_y, 64.0).clamp(4.0, (vh - p.float_h - 4.0).max(4.0));
        }
    }

    pub fn apply_action(
        &mut self,
        action: &str,
        panel_id: &str,
        region_id: &str,
        delta_a: f32,
        delta_b: f32,
        viewport_w_dp: f32,
        viewport_h_dp: f32,
    ) {
        let da = sanitize_f32(delta_a, 0.0);
        let db = sanitize_f32(delta_b, 0.0);

        match action.trim().to_ascii_uppercase().as_str() {
            "TOGGLE_COLLAPSE" => {
                if let Some(p) = self.panels.iter_mut().find(|x| x.id == panel_id) {
                    if p.collapsed {
                        p.collapsed = false;
                        p.region = p.restore_region;
                    } else {
                        if p.region != DockRegion::CollapsedEdge {
                            p.restore_region = p.region;
                        }
                        p.collapsed = true;
                        p.region = DockRegion::CollapsedEdge;
                    }
                }
            }
            "SET_VISIBLE" => {
                if let Some(p) = self.panels.iter_mut().find(|x| x.id == panel_id) {
                    p.visible = da >= 0.5;
                    if p.visible && p.collapsed {
                        p.collapsed = false;
                        p.region = p.restore_region;
                    }
                }
            }
            "MOVE_REGION" => {
                let target = DockRegion::from_id(region_id);
                if let Some(p) = self.panels.iter_mut().find(|x| x.id == panel_id) {
                    if target == DockRegion::CollapsedEdge {
                        if p.region != DockRegion::CollapsedEdge {
                            p.restore_region = p.region;
                        }
                        p.collapsed = true;
                    } else {
                        p.collapsed = false;
                        p.restore_region = target;
                    }
                    p.region = target;
                    p.visible = true;
                }
            }
            "SNAP_DROP" => {
                let snap = compute_snap_zone(self.profile, panel_id, da, db, viewport_w_dp, viewport_h_dp);
                let target_region = match snap.zone.as_str() {
                    "LEFT" => DockRegion::Left,
                    "RIGHT" => DockRegion::Right,
                    "TOP" => DockRegion::Top,
                    "BOTTOM" => DockRegion::Bottom,
                    "CENTER_TAB" => DockRegion::Right,
                    _ => DockRegion::Floating,
                };
                if let Some(p) = self.panels.iter_mut().find(|x| x.id == panel_id) {
                    p.collapsed = false;
                    p.visible = true;
                    p.region = target_region;
                    if target_region != DockRegion::Floating {
                        p.restore_region = target_region;
                        if snap.zone == "CENTER_TAB" && !snap.target_panel_id.is_empty() {
                            p.tab_group = snap.target_panel_id.clone();
                        }
                    } else {
                        p.float_x = snap.preview_x_dp;
                        p.float_y = snap.preview_y_dp;
                    }
                }
            }
            "RESIZE_LEFT_DOCK" => {
                self.left_dock_dp = sanitize_f32(self.left_dock_dp + da, self.left_dock_dp);
            }
            "RESIZE_RIGHT_DOCK" => {
                self.right_dock_dp = sanitize_f32(self.right_dock_dp + da, self.right_dock_dp);
            }
            "RESIZE_TOP_DOCK" => {
                self.top_dock_dp = sanitize_f32(self.top_dock_dp + da, self.top_dock_dp);
            }
            "RESIZE_BOTTOM_DOCK" => {
                self.bottom_dock_dp = sanitize_f32(self.bottom_dock_dp + da, self.bottom_dock_dp);
            }
            "RESIZE_PANEL" => {
                if let Some(p) = self.panels.iter_mut().find(|x| x.id == panel_id) {
                    p.size_dp = sanitize_f32(p.size_dp + da, p.size_dp);
                }
            }
            "MOVE_FLOATING" => {
                if let Some(p) = self.panels.iter_mut().find(|x| x.id == panel_id) {
                    p.region = DockRegion::Floating;
                    p.collapsed = false;
                    p.float_x = sanitize_f32(p.float_x + da, p.float_x);
                    p.float_y = sanitize_f32(p.float_y + db, p.float_y);
                }
            }
            "RESIZE_FLOATING" => {
                if let Some(p) = self.panels.iter_mut().find(|x| x.id == panel_id) {
                    p.float_w = sanitize_f32(p.float_w + da, p.float_w);
                    p.float_h = sanitize_f32(p.float_h + db, p.float_h);
                }
            }
            "TOGGLE_CHROME_HIDDEN" => {
                self.chrome_hidden = !self.chrome_hidden;
            }
            "RESET_FACTORY" => {
                *self = Self::factory_default(self.profile);
            }
            _ => {}
        }

        self.clamp_to_viewport(viewport_w_dp, viewport_h_dp);
    }

    pub fn to_json(&self) -> String {
        serde_json::to_string(self).unwrap_or_else(|_| "{}".to_string())
    }

    /// Parses a persisted layout strictly for `profile`.
    /// Rejects empty/corrupt JSON, profile mismatches, or invalid/non-finite panel bounds,
    /// returning `(state, used_fallback)`.
    pub fn from_json_validated(profile: WorkspaceProfile, json: &str) -> (Self, bool) {
        let trimmed = json.trim();
        if trimmed.is_empty() {
            return (Self::factory_default(profile), true);
        }
        let parsed = serde_json::from_str::<Self>(trimmed).ok();
        let valid = parsed.filter(|s| {
            s.profile == profile
                && !s.panels.is_empty()
                && s.panels.iter().all(|p| {
                    !p.id.is_empty()
                        && p.size_dp.is_finite()
                        && p.min_size_dp.is_finite()
                        && p.max_size_dp.is_finite()
                        && p.min_size_dp > 0.0
                        && p.max_size_dp >= p.min_size_dp
                })
        });
        match valid {
            Some(mut s) => {
                s.profile = profile;
                s.clamp_to_viewport(s.last_viewport_w_dp, s.last_viewport_h_dp);
                (s, false)
            }
            None => (Self::factory_default(profile), true),
        }
    }

    pub fn from_json_or_default(profile: WorkspaceProfile, json: &str) -> Self {
        Self::from_json_validated(profile, json).0
    }
}

// ----------------------------------------------------------------------------
// ATOMIC GLOBAL WORKSPACE SESSION (Separated from Document / Canvas Buffers)
// ----------------------------------------------------------------------------

struct WorkspaceSession {
    active_profile: WorkspaceProfile,
    layouts: [DockLayoutState; 5],
    active_tools: [String; 5],
}

fn profile_slot(profile: WorkspaceProfile) -> usize {
    match profile {
        WorkspaceProfile::KodanimaMod => 0,
        WorkspaceProfile::TonyMode => 1,
        WorkspaceProfile::ClipMode => 2,
        WorkspaceProfile::ClipNeo => 3,
        WorkspaceProfile::FlaxNeo => 4,
    }
}

impl WorkspaceSession {
    fn new() -> Self {
        Self {
            active_profile: WorkspaceProfile::KodanimaMod,
            layouts: [
                DockLayoutState::factory_default(WorkspaceProfile::KodanimaMod),
                DockLayoutState::factory_default(WorkspaceProfile::TonyMode),
                DockLayoutState::factory_default(WorkspaceProfile::ClipMode),
                DockLayoutState::factory_default(WorkspaceProfile::ClipNeo),
                DockLayoutState::factory_default(WorkspaceProfile::FlaxNeo),
            ],
            active_tools: [
                mode_engines::default_tool_id("KODANIMA_MOD").to_string(),
                mode_engines::default_tool_id("TONY_MODE").to_string(),
                mode_engines::default_tool_id("CLIP_MODE").to_string(),
                mode_engines::default_tool_id("CLIP_NEO").to_string(),
                mode_engines::default_tool_id("FLAX_NEO").to_string(),
            ],
        }
    }
}

static WORKSPACE_SESSION: OnceLock<RwLock<WorkspaceSession>> = OnceLock::new();

fn session_lock() -> &'static RwLock<WorkspaceSession> {
    WORKSPACE_SESSION.get_or_init(|| RwLock::new(WorkspaceSession::new()))
}

#[derive(Serialize)]
struct ProfileSwitchResponse {
    ok: bool,
    profile: String,
    active_tool_id: String,
    active_tool_base: String,
    active_tool_label: String,
    used_fallback: bool,
    layout: DockLayoutState,
    error: String,
}

#[derive(Serialize)]
struct ActiveToolResponse {
    ok: bool,
    profile: String,
    id: String,
    base_tool: String,
    label: String,
    category: String,
}

/// Atomically switches only the UI/docking `WorkspaceProfile` and canonical active tool.
/// Never destroys document state, canvas buffers, or layer stacks.
/// Recovers cleanly from poisoned locks and invalid/corrupt layouts without panicking.
pub fn switch_workspace_profile_json(
    profile_id: &str,
    saved_json: &str,
    viewport_w_dp: f32,
    viewport_h_dp: f32,
) -> String {
    let profile = WorkspaceProfile::from_id(profile_id);
    let slot = profile_slot(profile);
    let (mut next_layout, used_fallback) = if saved_json.trim().is_empty() {
        let mut s = DockLayoutState::factory_default(profile);
        s.clamp_to_viewport(viewport_w_dp, viewport_h_dp);
        (s, false)
    } else {
        let (mut s, fb) = DockLayoutState::from_json_validated(profile, saved_json);
        s.clamp_to_viewport(viewport_w_dp, viewport_h_dp);
        (s, fb)
    };

    let mut guard = session_lock().write().unwrap_or_else(|e| e.into_inner());
    guard.active_profile = profile;
    guard.layouts[slot] = next_layout.clone();
    let canonical = mode_engines::resolve_canonical_tool(profile.id(), &guard.active_tools[slot]);
    guard.active_tools[slot] = canonical.id.to_string();
    drop(guard);

    next_layout.profile = profile;
    let resp = ProfileSwitchResponse {
        ok: true,
        profile: profile.id().to_string(),
        active_tool_id: canonical.id.to_string(),
        active_tool_base: canonical.base_tool.to_string(),
        active_tool_label: canonical.label.to_string(),
        used_fallback,
        layout: next_layout,
        error: String::new(),
    };
    serde_json::to_string(&resp).unwrap_or_else(|_| "{\"ok\":false,\"error\":\"serialize\"}".to_string())
}

pub fn set_active_tool_json(profile_id: &str, raw_tool_id: &str) -> String {
    let profile = WorkspaceProfile::from_id(profile_id);
    let slot = profile_slot(profile);
    let canonical = mode_engines::resolve_canonical_tool(profile.id(), raw_tool_id);
    let mut guard = session_lock().write().unwrap_or_else(|e| e.into_inner());
    guard.active_tools[slot] = canonical.id.to_string();
    drop(guard);
    serde_json::to_string(&ActiveToolResponse {
        ok: true,
        profile: profile.id().to_string(),
        id: canonical.id.to_string(),
        base_tool: canonical.base_tool.to_string(),
        label: canonical.label.to_string(),
        category: canonical.category.to_string(),
    })
    .unwrap_or_else(|_| "{\"ok\":false}".to_string())
}

pub fn get_active_tool_id(profile_id: &str) -> String {
    let profile = WorkspaceProfile::from_id(profile_id);
    let slot = profile_slot(profile);
    let guard = session_lock().read().unwrap_or_else(|e| e.into_inner());
    let raw = guard.active_tools[slot].clone();
    drop(guard);
    mode_engines::resolve_canonical_tool(profile.id(), &raw).id.to_string()
}

/// Applies a single JSON-roundtripped `DockManager` mutation cleanly across JNI.
pub fn dispatch_dock_action_json(
    profile_id: &str,
    current_json: &str,
    action: &str,
    panel_id: &str,
    region_id: &str,
    delta_a: f32,
    delta_b: f32,
    viewport_w_dp: f32,
    viewport_h_dp: f32,
) -> String {
    let profile = WorkspaceProfile::from_id(profile_id);
    let slot = profile_slot(profile);
    let mut state = DockLayoutState::from_json_or_default(profile, current_json);
    state.apply_action(action, panel_id, region_id, delta_a, delta_b, viewport_w_dp, viewport_h_dp);
    let mut guard = session_lock().write().unwrap_or_else(|e| e.into_inner());
    guard.layouts[slot] = state.clone();
    drop(guard);
    state.to_json()
}

pub fn default_dock_layout_json(profile_id: &str, viewport_w_dp: f32, viewport_h_dp: f32) -> String {
    let profile = WorkspaceProfile::from_id(profile_id);
    let mut state = DockLayoutState::factory_default(profile);
    state.clamp_to_viewport(viewport_w_dp, viewport_h_dp);
    state.to_json()
}

#[derive(Debug, Clone, Serialize)]
pub struct SnapZonePreview {
    pub zone: String,            // LEFT, RIGHT, TOP, BOTTOM, CENTER_TAB, FLOATING
    pub label: String,
    pub target_panel_id: String,
    pub preview_x_dp: f32,
    pub preview_y_dp: f32,
    pub preview_w_dp: f32,
    pub preview_h_dp: f32,
}

/// Computes the magnetic snap zone & preview rectangle in dp for any dragged panel header
/// across all 4 modes (`TonyMode`, `ClipMode`, `ClipNeo`, `FlaxNeo`).
pub fn compute_snap_zone(
    _profile: WorkspaceProfile,
    _panel_id: &str,
    cursor_x_dp: f32,
    cursor_y_dp: f32,
    viewport_w_dp: f32,
    viewport_h_dp: f32,
) -> SnapZonePreview {
    let vw = if viewport_w_dp.is_finite() && viewport_w_dp > 0.0 { viewport_w_dp.max(280.0) } else { 800.0 };
    let vh = if viewport_h_dp.is_finite() && viewport_h_dp > 0.0 { viewport_h_dp.max(320.0) } else { 420.0 };
    let cx = sanitize_f32(cursor_x_dp, vw * 0.5).clamp(0.0, vw);
    let cy = sanitize_f32(cursor_y_dp, vh * 0.5).clamp(0.0, vh);

    let edge_x = (vw * 0.16).clamp(48.0, 140.0);
    let edge_y = (vh * 0.17).clamp(56.0, 130.0);
    let side_w = (vw * 0.28).clamp(110.0, 220.0);
    let bar_h = (vh * 0.24).clamp(84.0, 160.0);

    if cx <= edge_x {
        SnapZonePreview {
            zone: "LEFT".to_string(),
            label: "Acoplar à Esquerda".to_string(),
            target_panel_id: String::new(),
            preview_x_dp: 4.0,
            preview_y_dp: 40.0,
            preview_w_dp: side_w,
            preview_h_dp: (vh - 56.0).max(120.0),
        }
    } else if cx >= vw - edge_x {
        SnapZonePreview {
            zone: "RIGHT".to_string(),
            label: "Acoplar à Direita".to_string(),
            target_panel_id: String::new(),
            preview_x_dp: (vw - side_w - 4.0).max(4.0),
            preview_y_dp: 40.0,
            preview_w_dp: side_w,
            preview_h_dp: (vh - 56.0).max(120.0),
        }
    } else if cy <= edge_y {
        SnapZonePreview {
            zone: "TOP".to_string(),
            label: "Acoplar no Topo".to_string(),
            target_panel_id: String::new(),
            preview_x_dp: 12.0,
            preview_y_dp: 44.0,
            preview_w_dp: (vw - 24.0).max(160.0),
            preview_h_dp: bar_h,
        }
    } else if cy >= vh - edge_y {
        SnapZonePreview {
            zone: "BOTTOM".to_string(),
            label: "Acoplar na Base".to_string(),
            target_panel_id: String::new(),
            preview_x_dp: 12.0,
            preview_y_dp: (vh - bar_h - 8.0).max(40.0),
            preview_w_dp: (vw - 24.0).max(160.0),
            preview_h_dp: bar_h,
        }
    } else {
        let fw = (vw * 0.42).clamp(180.0, 260.0);
        let fh = (vh * 0.40).clamp(140.0, 240.0);
        SnapZonePreview {
            zone: "FLOATING".to_string(),
            label: "Janela Flutuante".to_string(),
            target_panel_id: String::new(),
            preview_x_dp: (cx - fw * 0.5).clamp(8.0, (vw - fw - 8.0).max(8.0)),
            preview_y_dp: (cy - 18.0).clamp(40.0, (vh - fh - 8.0).max(40.0)),
            preview_w_dp: fw,
            preview_h_dp: fh,
        }
    }
}

pub fn compute_snap_zone_json(
    profile_id: &str,
    panel_id: &str,
    cursor_x_dp: f32,
    cursor_y_dp: f32,
    viewport_w_dp: f32,
    viewport_h_dp: f32,
) -> String {
    let preview = compute_snap_zone(
        WorkspaceProfile::from_id(profile_id),
        panel_id,
        cursor_x_dp,
        cursor_y_dp,
        viewport_w_dp,
        viewport_h_dp,
    );
    serde_json::to_string(&preview).unwrap_or_else(|_| "{\"zone\":\"FLOATING\"}".to_string())
}

