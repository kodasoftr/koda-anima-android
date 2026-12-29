//! Complete Rust transcription of Kodanima Studio Android models, enums,
//! project data structures, preferences, manga entities, and coop networking state.

use serde::{Deserialize, Serialize};
use uuid::Uuid;

pub const DEFAULT_TCP_PORT: u16 = 8765;
pub const DISCOVERY_UDP_PORT: u16 = 8766;
pub const DEFAULT_CONTROL_PORT: u16 = 8767;
pub const BEACON_MAGIC: &str = "KODANIMA_ROOM_BEACON_V2";
pub const MDNS_SERVICE_TYPE: &str = "_kodanima._tcp.local.";

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum AppScreen {
    Home,
    Editor,
    MangaEditor,
    Settings,
    NetworkStudio,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum AppUiMode {
    Mobile,
    Pc,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum DeviceProfileOverride {
    Auto,
    Desktop,
    Tablet,
    FoldableDual,
    Phone,
    AndroidTv,
}

impl DeviceProfileOverride {
    pub fn all() -> &'static [Self] {
        &[
            Self::Auto,
            Self::Desktop,
            Self::Tablet,
            Self::FoldableDual,
            Self::Phone,
            Self::AndroidTv,
        ]
    }

    pub fn label_pt(&self) -> &'static str {
        match self {
            Self::Auto => "Automático",
            Self::Desktop => "Desktop / PC",
            Self::Tablet => "Tablet",
            Self::FoldableDual => "Dual / Dobrável",
            Self::Phone => "Celular",
            Self::AndroidTv => "TV Compacta",
        }
    }

    pub fn label_en(&self) -> &'static str {
        match self {
            Self::Auto => "Auto",
            Self::Desktop => "Desktop / PC",
            Self::Tablet => "Tablet",
            Self::FoldableDual => "Dual / Foldable",
            Self::Phone => "Phone",
            Self::AndroidTv => "Compact TV",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum WorkspaceUiTheme {
    KodanimaMod,
    TonyMode,
    ClipMode,
    ClipNex,
    FlaxNeo,
}

impl WorkspaceUiTheme {
    pub fn all() -> &'static [Self] {
        &[
            Self::KodanimaMod,
            Self::TonyMode,
            Self::ClipMode,
            Self::ClipNex,
            Self::FlaxNeo,
        ]
    }

    pub fn display_name(&self) -> &'static str {
        match self {
            Self::KodanimaMod => "Kodanima Mod",
            Self::TonyMode => "Tony Mode",
            Self::ClipMode => "Clip Mode EX",
            Self::ClipNex => "Clip Neo",
            Self::FlaxNeo => "Flax Neo",
        }
    }

    pub fn subtitle(&self) -> &'static str {
        match self {
            Self::KodanimaMod => "Estúdio Nativo Kodanima",
            Self::TonyMode => "Art Layers • Node View • Xsheet",
            Self::ClipMode => "Sub-Tool • Layers/Pastas • Vector",
            Self::ClipNex => "Minimal • Frames Viewer",
            Self::FlaxNeo => "Stage/Pasteboard • F5/F6/F7",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum TimelineLayoutMode {
    Simple,
    Pro,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum PressureCurve {
    Linear,
    Soft,
    Hard,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum PowerProfile {
    Eco,
    Normal,
    Turbo,
}

impl PowerProfile {
    pub fn all() -> &'static [Self] {
        &[Self::Eco, Self::Normal, Self::Turbo]
    }

    pub fn label(&self) -> &'static str {
        match self {
            Self::Eco => "ECO (60Hz)",
            Self::Normal => "NORMAL",
            Self::Turbo => "TURBO (GPU+SIMD)",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum ToolType {
    Pen,
    Pencil,
    BezierPen,
    Brush,
    Eraser,
    Bucket,
    MagicWand,
    Lasso,
    Line,
    Rectangle,
    Circle,
    Eyedropper,
    Text,
    RigBones,
    SelectionArrow,
}

impl ToolType {
    pub fn all() -> &'static [Self] {
        &[
            Self::Pen,
            Self::Pencil,
            Self::BezierPen,
            Self::Brush,
            Self::Eraser,
            Self::Bucket,
            Self::MagicWand,
            Self::Lasso,
            Self::Line,
            Self::Rectangle,
            Self::Circle,
            Self::Eyedropper,
            Self::Text,
            Self::RigBones,
            Self::SelectionArrow,
        ]
    }

    pub fn android_name(&self) -> &'static str {
        match self {
            Self::Pen => "PEN",
            Self::Pencil => "PENCIL",
            Self::BezierPen => "BEZIER_PEN",
            Self::Brush => "BRUSH",
            Self::Eraser => "ERASER",
            Self::Bucket => "BUCKET",
            Self::MagicWand => "MAGIC_WAND",
            Self::Lasso => "LASSO",
            Self::Line => "LINE",
            Self::Rectangle => "RECTANGLE",
            Self::Circle => "CIRCLE",
            Self::Eyedropper => "EYEDROPPER",
            Self::Text => "TEXT",
            Self::RigBones => "RIG_BONES",
            Self::SelectionArrow => "SELECTION_ARROW",
        }
    }

    pub fn from_android_name(name: &str) -> Self {
        match name {
            "PEN" => Self::Pen,
            "PENCIL" => Self::Pencil,
            "BEZIER_PEN" => Self::BezierPen,
            "BRUSH" => Self::Brush,
            "ERASER" => Self::Eraser,
            "BUCKET" => Self::Bucket,
            "MAGIC_WAND" => Self::MagicWand,
            "LASSO" => Self::Lasso,
            "LINE" => Self::Line,
            "RECTANGLE" => Self::Rectangle,
            "CIRCLE" => Self::Circle,
            "EYEDROPPER" => Self::Eyedropper,
            "TEXT" => Self::Text,
            "RIG_BONES" => Self::RigBones,
            "SELECTION_ARROW" => Self::SelectionArrow,
            _ => Self::Pen,
        }
    }

    pub fn label_pt(&self) -> &'static str {
        match self {
            Self::Pen => "Caneta",
            Self::Pencil => "Lápis",
            Self::BezierPen => "Caneta Vetorial",
            Self::Brush => "Pincel",
            Self::Eraser => "Borracha",
            Self::Bucket => "Balde",
            Self::MagicWand => "Varinha Mágica",
            Self::Lasso => "Laço",
            Self::Line => "Linha",
            Self::Rectangle => "Retângulo",
            Self::Circle => "Círculo",
            Self::Eyedropper => "Conta-gotas",
            Self::Text => "Texto & Balão",
            Self::RigBones => "Ossos & Malha",
            Self::SelectionArrow => "Seleção",
        }
    }

    pub fn label_en(&self) -> &'static str {
        match self {
            Self::Pen => "Pen",
            Self::Pencil => "Pencil",
            Self::BezierPen => "Bezier Pen",
            Self::Brush => "Brush",
            Self::Eraser => "Eraser",
            Self::Bucket => "Bucket",
            Self::MagicWand => "Magic Wand",
            Self::Lasso => "Lasso",
            Self::Line => "Line",
            Self::Rectangle => "Rectangle",
            Self::Circle => "Circle",
            Self::Eyedropper => "Eyedropper",
            Self::Text => "Text & Balloon",
            Self::RigBones => "Bones & Mesh",
            Self::SelectionArrow => "Selection",
        }
    }

    pub fn shortcut_hint(&self) -> &'static str {
        match self {
            Self::Pen => "P",
            Self::Pencil => "N",
            Self::BezierPen => "V",
            Self::Brush => "B",
            Self::Eraser => "E",
            Self::Bucket => "G",
            Self::MagicWand => "W",
            Self::Lasso => "L",
            Self::Line => "U",
            Self::Rectangle => "R",
            Self::Circle => "O",
            Self::Eyedropper => "I",
            Self::Text => "T",
            Self::RigBones => "K",
            Self::SelectionArrow => "S",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum BlendModeKind {
    Normal,
    Multiply,
    Screen,
    Overlay,
    Add,
    Darken,
    Lighten,
}

impl BlendModeKind {
    pub fn all() -> &'static [Self] {
        &[
            Self::Normal,
            Self::Multiply,
            Self::Screen,
            Self::Overlay,
            Self::Add,
            Self::Darken,
            Self::Lighten,
        ]
    }

    pub fn label(&self) -> &'static str {
        match self {
            Self::Normal => "Normal",
            Self::Multiply => "Multiply",
            Self::Screen => "Screen",
            Self::Overlay => "Overlay",
            Self::Add => "Add (Glow)",
            Self::Darken => "Darken",
            Self::Lighten => "Lighten",
        }
    }

    pub fn id(&self) -> i32 {
        match self {
            Self::Normal => 0,
            Self::Multiply => 1,
            Self::Screen => 2,
            Self::Overlay => 3,
            Self::Add => 4,
            Self::Darken => 5,
            Self::Lighten => 6,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Serialize, Deserialize)]
pub struct StrokePoint {
    pub x: f32,
    pub y: f32,
    pub pressure: f32,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DrawingStroke {
    pub id: String,
    pub author_id: String,
    pub tool: ToolType,
    pub color_argb: u32,
    pub brush_size: f32,
    pub opacity: f32,
    pub brush_preset_id: i32,
    pub is_filled: bool,
    pub points: Vec<StrokePoint>,
    #[serde(default)]
    pub clip_polygon: Option<Vec<[f32; 2]>>,
    #[serde(default)]
    pub clip_inverted: bool,
}

impl DrawingStroke {
    pub fn new(
        author_id: String,
        tool: ToolType,
        color_argb: u32,
        brush_size: f32,
        opacity: f32,
        brush_preset_id: i32,
    ) -> Self {
        Self {
            id: Uuid::new_v4().to_string(),
            author_id,
            tool,
            color_argb,
            brush_size,
            opacity,
            brush_preset_id,
            is_filled: false,
            points: Vec::new(),
            clip_polygon: None,
            clip_inverted: false,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Layer {
    pub id: String,
    pub name: String,
    pub is_folder: bool,
    pub parent_folder_id: Option<String>,
    pub visible: bool,
    pub locked: bool,
    pub opacity: f32,
    pub blend_mode: BlendModeKind,
    pub is_reference: bool,
    pub expression_mode: i32, // 0=Color, 1=Gray, 2=Mono
    pub border_enabled: bool,
    pub tone_enabled: bool,
    pub expanded: bool,
    pub strokes: Vec<DrawingStroke>,
}

impl Layer {
    pub fn new_drawing(name: String) -> Self {
        Self {
            id: Uuid::new_v4().to_string(),
            name,
            is_folder: false,
            parent_folder_id: None,
            visible: true,
            locked: false,
            opacity: 1.0,
            blend_mode: BlendModeKind::Normal,
            is_reference: false,
            expression_mode: 0,
            border_enabled: false,
            tone_enabled: false,
            expanded: true,
            strokes: Vec::new(),
        }
    }

    pub fn new_folder(name: String) -> Self {
        let mut l = Self::new_drawing(name);
        l.is_folder = true;
        l
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AnimationFrame {
    pub id: String,
    pub label: String,
    pub is_keyframe: bool,
    pub is_blank_keyframe: bool,
    pub hold_count: u32,
    pub layers: Vec<Layer>,
}

impl AnimationFrame {
    pub fn new(index: usize) -> Self {
        Self {
            id: Uuid::new_v4().to_string(),
            label: format!("{}", index + 1),
            is_keyframe: true,
            is_blank_keyframe: false,
            hold_count: 1,
            layers: vec![
                Layer::new_folder("Animation Folder".to_string()),
                {
                    let mut l = Layer::new_drawing("Camada 1".to_string());
                    l.parent_folder_id = None;
                    l
                },
            ],
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AnimationProject {
    pub id: String,
    pub name: String,
    pub width: u32,
    pub height: u32,
    pub fps: u32,
    pub background_argb: u32,
    pub frames: Vec<AnimationFrame>,
    pub updated_epoch_sec: u64,
}

impl AnimationProject {
    pub fn new(name: String, width: u32, height: u32, fps: u32) -> Self {
        let mut f0 = AnimationFrame::new(0);
        if let Some(folder_id) = f0.layers.first().map(|l| l.id.clone()) {
            if let Some(l1) = f0.layers.get_mut(1) {
                l1.parent_folder_id = Some(folder_id);
            }
        }
        Self {
            id: Uuid::new_v4().to_string(),
            name,
            width,
            height,
            fps: fps.clamp(1, 120),
            background_argb: 0xFFFFFFFF,
            frames: vec![f0, AnimationFrame::new(1)],
            updated_epoch_sec: now_epoch_sec(),
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MangaPanel {
    pub id: String,
    pub x: f32,
    pub y: f32,
    pub w: f32,
    pub h: f32,
    pub border_width: f32,
    pub has_screentone: bool,
    pub tone_density: f32,
    pub tone_lpi: f32,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MangaBalloon {
    pub id: String,
    pub x: f32,
    pub y: f32,
    pub w: f32,
    pub h: f32,
    pub text: String,
    pub style: String, // "speech", "shout", "thought", "sfx"
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MangaPage {
    pub id: String,
    pub title: String,
    pub panels: Vec<MangaPanel>,
    pub balloons: Vec<MangaBalloon>,
    pub strokes: Vec<DrawingStroke>,
    pub monochrome_ink: bool,
}

impl MangaPage {
    pub fn new(index: usize) -> Self {
        Self {
            id: Uuid::new_v4().to_string(),
            title: format!("Página {}", index + 1),
            panels: vec![
                MangaPanel {
                    id: Uuid::new_v4().to_string(),
                    x: 0.06,
                    y: 0.05,
                    w: 0.88,
                    h: 0.36,
                    border_width: 3.0,
                    has_screentone: false,
                    tone_density: 0.25,
                    tone_lpi: 55.0,
                },
                MangaPanel {
                    id: Uuid::new_v4().to_string(),
                    x: 0.06,
                    y: 0.44,
                    w: 0.42,
                    h: 0.50,
                    border_width: 3.0,
                    has_screentone: true,
                    tone_density: 0.22,
                    tone_lpi: 60.0,
                },
                MangaPanel {
                    id: Uuid::new_v4().to_string(),
                    x: 0.52,
                    y: 0.44,
                    w: 0.42,
                    h: 0.50,
                    border_width: 3.0,
                    has_screentone: false,
                    tone_density: 0.30,
                    tone_lpi: 60.0,
                },
            ],
            balloons: vec![MangaBalloon {
                id: Uuid::new_v4().to_string(),
                x: 0.62,
                y: 0.14,
                w: 0.24,
                h: 0.14,
                text: "Kodanima!".to_string(),
                style: "speech".to_string(),
            }],
            strokes: Vec::new(),
            monochrome_ink: false,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MangaProject {
    pub id: String,
    pub name: String,
    pub width: u32,
    pub height: u32,
    pub dpi: u32,
    pub pages: Vec<MangaPage>,
    pub updated_epoch_sec: u64,
}

impl MangaProject {
    pub fn new(name: String) -> Self {
        Self {
            id: Uuid::new_v4().to_string(),
            name,
            width: 1240,
            height: 1754,
            dpi: 300,
            pages: vec![MangaPage::new(0)],
            updated_epoch_sec: now_epoch_sec(),
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BrushPreset {
    pub id: i32,
    pub name: String,
    pub category: String,
    pub size: f32,
    pub hardness: f32,
    pub stabilization: i32,
    pub anti_alias: i32,
    pub taper: f32,
    pub source_format: String, // "native", ".kpp", ".sut", ".abr"
}

impl BrushPreset {
    pub fn defaults() -> Vec<Self> {
        vec![
            Self { id: 0, name: "G-Pen".into(), category: "Pen".into(), size: 6.0, hardness: 0.95, stabilization: 18, anti_alias: 2, taper: 0.85, source_format: "native".into() },
            Self { id: 1, name: "Mapping Pen".into(), category: "Pen".into(), size: 3.5, hardness: 0.98, stabilization: 12, anti_alias: 2, taper: 0.90, source_format: "native".into() },
            Self { id: 2, name: "Ink Rough".into(), category: "Pen".into(), size: 8.0, hardness: 0.82, stabilization: 24, anti_alias: 1, taper: 0.65, source_format: "native".into() },
            Self { id: 3, name: "Pencil 2B".into(), category: "Marker".into(), size: 5.0, hardness: 0.55, stabilization: 8, anti_alias: 2, taper: 0.45, source_format: "native".into() },
            Self { id: 4, name: "Soft Airbrush".into(), category: "Brush".into(), size: 28.0, hardness: 0.15, stabilization: 6, anti_alias: 3, taper: 0.30, source_format: "native".into() },
            Self { id: 5, name: "Flat Marker".into(), category: "Marker".into(), size: 16.0, hardness: 0.72, stabilization: 14, anti_alias: 2, taper: 0.25, source_format: "native".into() },
            Self { id: 6, name: "Hard Eraser".into(), category: "Eraser".into(), size: 20.0, hardness: 0.95, stabilization: 6, anti_alias: 1, taper: 0.0, source_format: "native".into() },
            Self { id: 7, name: "Vector Eraser".into(), category: "Eraser".into(), size: 12.0, hardness: 1.0, stabilization: 0, anti_alias: 0, taper: 0.0, source_format: "native".into() },
        ]
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct UserAccount {
    pub id: String,
    pub name: String,
    pub avatar_color: u32,
}

impl Default for UserAccount {
    fn default() -> Self {
        Self {
            id: format!("desktop-{}", &Uuid::new_v4().to_string()[..8]),
            name: "Artista Desktop".to_string(),
            avatar_color: 0xFF4FA3FF,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DiscoveredRoom {
    pub room_id: String,
    pub room_name: String,
    pub host_id: String,
    pub host_name: String,
    pub host_ip: String,
    pub host_port: u16,
    pub control_port: u16,
    pub host_avatar_color: u32,
    pub frame_count: usize,
    pub fps: u32,
    pub peer_count: usize,
    pub last_seen_epoch_ms: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ConnectedPeer {
    pub id: String,
    pub name: String,
    pub avatar_color: u32,
    pub is_host: bool,
    pub ping_ms: u32,
    pub cursor_x: f32,
    pub cursor_y: f32,
    pub cursor_frame: usize,
    pub is_drawing: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AppPreferences {
    pub theme_index: usize,
    pub workspace_theme: WorkspaceUiTheme,
    pub ui_mode: AppUiMode,
    pub device_override: DeviceProfileOverride,
    pub auto_scale: bool,
    pub ui_scale: f32,
    pub timeline_layout: TimelineLayoutMode,
    pub language_code: String,
    pub pressure_curve: PressureCurve,
    pub pressure_levels: u32,
    pub power_profile: PowerProfile,
    pub preferred_backend: String, // "AUTO", "DX12", "DX11", "VULKAN", "GL"
    pub show_rulers: bool,
    pub onion_skin: bool,
    pub mirror_x: bool,
    pub custom_three_wheels: Option<[u32; 3]>, // [bg, panel, accent]
    pub user: UserAccount,
}

impl Default for AppPreferences {
    fn default() -> Self {
        Self {
            theme_index: 10, // Preto OLED (PC) or Grafite Estúdio Pro
            workspace_theme: WorkspaceUiTheme::ClipMode,
            ui_mode: AppUiMode::Pc,
            device_override: DeviceProfileOverride::Auto,
            auto_scale: true,
            ui_scale: 1.0,
            timeline_layout: TimelineLayoutMode::Pro,
            language_code: "pt".to_string(),
            pressure_curve: PressureCurve::Linear,
            pressure_levels: 8192,
            power_profile: PowerProfile::Normal,
            preferred_backend: "AUTO".to_string(),
            show_rulers: true,
            onion_skin: true,
            mirror_x: false,
            custom_three_wheels: None,
            user: UserAccount::default(),
        }
    }
}

pub fn now_epoch_sec() -> u64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
}

pub fn now_epoch_ms() -> u64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_millis() as u64)
        .unwrap_or(0)
}
