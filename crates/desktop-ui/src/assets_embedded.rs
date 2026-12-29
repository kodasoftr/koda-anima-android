//! 100% Embedded Assets via `include_bytes!()` (`desktop-ui::assets_embedded`).
//!
//! Eliminates relative disk lookups completely so Windows (`.exe`) and Linux Debian (`.deb`)
//! binaries ALWAYS render every font, logo PNG, and SVG vector icon reliably!

/// TrueType UI fonts embedded directly inside the compiled binary (Unicode + Portuguese UTF-8).
pub const FONT_UI_REGULAR: &[u8] = include_bytes!("../../../assets/fonts/DejaVuSans.ttf");
pub const FONT_UI_BOLD: &[u8] = include_bytes!("../../../assets/fonts/DejaVuSans-Bold.ttf");
pub const FONT_UI_MONO: &[u8] = include_bytes!("../../../assets/fonts/DejaVuSansMono.ttf");

/// Kodanima K logo PNG copied directly from Android `app/src/main/res/drawable/ic_kodanima_k.png`.
pub const LOGO_KODANIMA_PNG: &[u8] = include_bytes!("../../../assets/icons/ic_kodanima_k.png");

/// Explicit RGBA8Unorm UI font/icon atlas WGSL shader with straight alpha blending.
pub const UI_ATLAS_ALPHA_WGSL: &str = include_str!("../../../assets/shaders/ui_atlas_alpha.wgsl");

/// Single-source-of-truth JSON containing all 12 Kodanima themes and 5 workspace palettes.
pub const THEMES_CATALOG_JSON: &str = include_str!("../../../assets/themes/kodanima_themes.json");

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum EmbeddedIcon {
    NavHome,
    NavBack,
    NavSettings,
    NetLan,
    ThemeWheels,
    ActionCreatePaper,
    ActionImportPapers,
    ActionSave,
    EditUndo,
    EditRedo,
    LayerFolder,
    LayerItem,
    LayerEyeOn,
    LayerLock,
    TlPlay,
    TlPause,
    TlOnion,
    CanvasMirror,
    BrushImport,
    StudioCamera3d,
    ToolPen,
    ToolPencil,
    ToolBezier,
    ToolBrush,
    ToolEraser,
    ToolBucket,
    ToolWand,
    ToolLasso,
    ToolLine,
    ToolRect,
    ToolCircle,
    ToolEyedropper,
    ToolText,
    ToolRigBones,
    ToolSelect,
    UiPlus,
    UiClose,
    UiTrash,
    UiDuplicate,
}

impl EmbeddedIcon {
    pub const ALL: &'static [Self] = &[
        Self::NavHome,
        Self::NavBack,
        Self::NavSettings,
        Self::NetLan,
        Self::ThemeWheels,
        Self::ActionCreatePaper,
        Self::ActionImportPapers,
        Self::ActionSave,
        Self::EditUndo,
        Self::EditRedo,
        Self::LayerFolder,
        Self::LayerItem,
        Self::LayerEyeOn,
        Self::LayerLock,
        Self::TlPlay,
        Self::TlPause,
        Self::TlOnion,
        Self::CanvasMirror,
        Self::BrushImport,
        Self::StudioCamera3d,
        Self::ToolPen,
        Self::ToolPencil,
        Self::ToolBezier,
        Self::ToolBrush,
        Self::ToolEraser,
        Self::ToolBucket,
        Self::ToolWand,
        Self::ToolLasso,
        Self::ToolLine,
        Self::ToolRect,
        Self::ToolCircle,
        Self::ToolEyedropper,
        Self::ToolText,
        Self::ToolRigBones,
        Self::ToolSelect,
        Self::UiPlus,
        Self::UiClose,
        Self::UiTrash,
        Self::UiDuplicate,
    ];

    pub fn key(&self) -> &'static str {
        match self {
            Self::NavHome => "nav_home",
            Self::NavBack => "nav_back",
            Self::NavSettings => "nav_settings",
            Self::NetLan => "net_lan",
            Self::ThemeWheels => "theme_wheels",
            Self::ActionCreatePaper => "action_create_paper",
            Self::ActionImportPapers => "action_import_papers",
            Self::ActionSave => "action_save",
            Self::EditUndo => "edit_undo",
            Self::EditRedo => "edit_redo",
            Self::LayerFolder => "layer_folder",
            Self::LayerItem => "layer_item",
            Self::LayerEyeOn => "layer_eye_on",
            Self::LayerLock => "layer_lock",
            Self::TlPlay => "tl_play",
            Self::TlPause => "tl_pause",
            Self::TlOnion => "tl_onion",
            Self::CanvasMirror => "canvas_mirror",
            Self::BrushImport => "brush_import",
            Self::StudioCamera3d => "studio_camera_3d",
            Self::ToolPen => "tool_pen",
            Self::ToolPencil => "tool_pencil",
            Self::ToolBezier => "tool_bezier",
            Self::ToolBrush => "tool_brush",
            Self::ToolEraser => "tool_eraser",
            Self::ToolBucket => "tool_bucket",
            Self::ToolWand => "tool_wand",
            Self::ToolLasso => "tool_lasso",
            Self::ToolLine => "tool_line",
            Self::ToolRect => "tool_rect",
            Self::ToolCircle => "tool_circle",
            Self::ToolEyedropper => "tool_eyedropper",
            Self::ToolText => "tool_text",
            Self::ToolRigBones => "tool_rig_bones",
            Self::ToolSelect => "tool_select",
            Self::UiPlus => "ui_plus",
            Self::UiClose => "ui_close",
            Self::UiTrash => "ui_trash",
            Self::UiDuplicate => "ui_duplicate",
        }
    }

    pub fn svg_bytes(&self) -> &'static [u8] {
        match self {
            Self::NavHome => include_bytes!("../../../assets/icons/nav_home.svg"),
            Self::NavBack => include_bytes!("../../../assets/icons/nav_back.svg"),
            Self::NavSettings => include_bytes!("../../../assets/icons/nav_settings.svg"),
            Self::NetLan => include_bytes!("../../../assets/icons/net_lan.svg"),
            Self::ThemeWheels => include_bytes!("../../../assets/icons/theme_wheels.svg"),
            Self::ActionCreatePaper => include_bytes!("../../../assets/icons/action_create_paper.svg"),
            Self::ActionImportPapers => include_bytes!("../../../assets/icons/action_import_papers.svg"),
            Self::ActionSave => include_bytes!("../../../assets/icons/action_save.svg"),
            Self::EditUndo => include_bytes!("../../../assets/icons/edit_undo.svg"),
            Self::EditRedo => include_bytes!("../../../assets/icons/edit_redo.svg"),
            Self::LayerFolder => include_bytes!("../../../assets/icons/layer_folder.svg"),
            Self::LayerItem => include_bytes!("../../../assets/icons/layer_item.svg"),
            Self::LayerEyeOn => include_bytes!("../../../assets/icons/layer_eye_on.svg"),
            Self::LayerLock => include_bytes!("../../../assets/icons/layer_lock.svg"),
            Self::TlPlay => include_bytes!("../../../assets/icons/tl_play.svg"),
            Self::TlPause => include_bytes!("../../../assets/icons/tl_pause.svg"),
            Self::TlOnion => include_bytes!("../../../assets/icons/tl_onion.svg"),
            Self::CanvasMirror => include_bytes!("../../../assets/icons/canvas_mirror.svg"),
            Self::BrushImport => include_bytes!("../../../assets/icons/brush_import.svg"),
            Self::StudioCamera3d => include_bytes!("../../../assets/icons/studio_camera_3d.svg"),
            Self::ToolPen => include_bytes!("../../../assets/icons/tool_pen.svg"),
            Self::ToolPencil => include_bytes!("../../../assets/icons/tool_pencil.svg"),
            Self::ToolBezier => include_bytes!("../../../assets/icons/tool_bezier.svg"),
            Self::ToolBrush => include_bytes!("../../../assets/icons/tool_brush.svg"),
            Self::ToolEraser => include_bytes!("../../../assets/icons/tool_eraser.svg"),
            Self::ToolBucket => include_bytes!("../../../assets/icons/tool_bucket.svg"),
            Self::ToolWand => include_bytes!("../../../assets/icons/tool_wand.svg"),
            Self::ToolLasso => include_bytes!("../../../assets/icons/tool_lasso.svg"),
            Self::ToolLine => include_bytes!("../../../assets/icons/tool_line.svg"),
            Self::ToolRect => include_bytes!("../../../assets/icons/tool_rect.svg"),
            Self::ToolCircle => include_bytes!("../../../assets/icons/tool_circle.svg"),
            Self::ToolEyedropper => include_bytes!("../../../assets/icons/tool_eyedropper.svg"),
            Self::ToolText => include_bytes!("../../../assets/icons/tool_text.svg"),
            Self::ToolRigBones => include_bytes!("../../../assets/icons/tool_rig_bones.svg"),
            Self::ToolSelect => include_bytes!("../../../assets/icons/tool_select.svg"),
            Self::UiPlus => include_bytes!("../../../assets/icons/ui_plus.svg"),
            Self::UiClose => include_bytes!("../../../assets/icons/ui_close.svg"),
            Self::UiTrash => include_bytes!("../../../assets/icons/ui_trash.svg"),
            Self::UiDuplicate => include_bytes!("../../../assets/icons/ui_duplicate.svg"),
        }
    }
}

/// Validates embedded asset integrity immediately on startup so zero empty assets ever reach the GPU.
pub fn validate_embedded_assets() -> Vec<String> {
    let mut diagnostics = Vec::new();
    if FONT_UI_REGULAR.is_empty() {
        diagnostics.push("ERRO CRÍTICO: FONT_UI_REGULAR vazia!".to_string());
    }
    if FONT_UI_BOLD.is_empty() {
        diagnostics.push("ERRO CRÍTICO: FONT_UI_BOLD vazia!".to_string());
    }
    if FONT_UI_MONO.is_empty() {
        diagnostics.push("ERRO CRÍTICO: FONT_UI_MONO vazia!".to_string());
    }
    if LOGO_KODANIMA_PNG.is_empty() {
        diagnostics.push("ERRO CRÍTICO: LOGO_KODANIMA_PNG vazia!".to_string());
    }
    for icon in EmbeddedIcon::ALL {
        if icon.svg_bytes().is_empty() {
            diagnostics.push(format!("ERRO CRÍTICO: SVG '{}' vazio!", icon.key()));
        }
    }
    diagnostics
}
