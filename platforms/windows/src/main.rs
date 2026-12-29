//! Kodanima 2D/3D Studio — Native Windows Runner (Win32 / DirectX 12 / Vulkan / Ink / Wintab32).

#[cfg(target_os = "windows")]
fn main() -> eframe::Result<()> {
    use engine_core::CoopProtocolConstants;
    use engine_ui::{apply_dpi_theme, resolve_colors, styled_icon_button, FontEngine, IconId, IconRegistry};
    use platform_hal::windows::WindowsHal;
    use platform_hal::{PlatformAudio, PlatformGpu, PlatformStorage, PlatformTabletInput, PlatformVideoExporter, PlatformWindow};

    let hal = WindowsHal::default();
    hal.apply_dpi_awareness();
    let caps = hal.probe_capabilities();
    hal.apply_backend_env("AUTO", &caps);
    let paths = hal.resolve_paths();
    let tablets = hal.active_backends();
    let font_engine = FontEngine::discover_and_init();
    let audio_name = hal.backend_name();
    let video_ok = hal.is_available();
    let video_name = hal.backend_name();

    // If the full studio binary `kodanima-2d.exe` sits alongside this runner, launch it directly.
    if let Ok(cur) = std::env::current_exe() {
        if let Some(dir) = cur.parent() {
            let full_bin = dir.join("kodanima-2d.exe");
            if full_bin.exists() {
                let _ = std::process::Command::new(full_bin).spawn();
                return Ok(());
            }
        }
    }

    struct WinShell {
        caps: platform_hal::GpuCapabilities,
        paths: platform_hal::StoragePaths,
        tablets: Vec<platform_hal::TabletBackendKind>,
        font_engine: FontEngine,
        audio_name: &'static str,
        video_name: &'static str,
        video_ok: bool,
        theme_idx: usize,
        dpi_scale: f32,
        fonts_installed: bool,
    }

    impl eframe::App for WinShell {
        fn update(&mut self, ctx: &egui::Context, _frame: &mut eframe::Frame) {
            if !self.fonts_installed {
                self.font_engine.install_egui_fonts(ctx, None);
                self.fonts_installed = true;
            }
            let c = resolve_colors(self.theme_idx, Some("CLIP_MODE"));
            apply_dpi_theme(ctx, &c, self.dpi_scale);

            egui::CentralPanel::default().show(ctx, |ui| {
                ui.heading("Kodanima 2D/3D Studio — Windows Native Runner");
                ui.label(format!("GPU: {} • Backend ativo: {}", self.caps.gpu_name, self.caps.selected_backend.as_str()));
                let avail_list = self.caps.available_backends
                    .iter()
                    .map(|b| b.as_str())
                    .collect::<Vec<_>>()
                    .join(" → ");
                ui.label(format!("APIs detectadas: {}", avail_list));
                for note in &self.caps.notes {
                    ui.label(egui::RichText::new(format!("• {}", note)).size(11.5).color(c.text_dim));
                }
                ui.label(format!("CPU: {} ({} threads) • RAM: {} MB", self.caps.cpu_name, self.caps.cpu_cores, self.caps.ram_mb));
                ui.label(format!("Mesa/Ink/Wintab32: {:?}", self.tablets));
                ui.label(format!("Áudio: {} • Vídeo: {} ({})", self.audio_name, self.video_name, if self.video_ok { "OK" } else { "instale ffmpeg" }));
                ui.label(format!("Projetos: {}", self.paths.projects_dir.display()));
                ui.label(format!("Coop LAN/Internet: TCP {} / {} • UDP {} • {}", CoopProtocolConstants::TCP_CANVAS_PORT, CoopProtocolConstants::TCP_CONTROL_PORT, CoopProtocolConstants::UDP_BEACON_PORT, CoopProtocolConstants::MDNS_SERVICE_TYPE));
                ui.label(format!("Shader WGSL unificado: {} bytes • Ícones: {}", engine_core::CANVAS_COMPOSITE_WGSL.len(), IconRegistry::count_registered()));
                ui.separator();
                ui.horizontal(|ui| {
                    ui.label("Escala DPI:");
                    for (lbl, v) in [("100%", 1.0), ("125%", 1.25), ("150%", 1.5), ("200%", 2.0)] {
                        if ui.selectable_label((self.dpi_scale - v).abs() < 0.05, lbl).clicked() {
                            self.dpi_scale = v;
                        }
                    }
                });
                ui.add_space(6.0);
                ui.horizontal_wrapped(|ui| {
                    for icon in IconId::all().iter().take(20) {
                        let _ = styled_icon_button(ui, egui::Vec2::splat(30.0), *icon, false, true, icon.asset_key(), &c);
                    }
                });
            });
        }
    }

    let opts = eframe::NativeOptions {
        viewport: egui::ViewportBuilder::default()
            .with_title(format!("Kodanima Windows — {}", caps.selected_backend.as_str()))
            .with_inner_size(egui::Vec2::new(980.0, 620.0)),
        ..Default::default()
    };
    eframe::run_native(
        "Kodanima Windows",
        opts,
        Box::new(move |_cc| {
            Ok(Box::new(WinShell {
                caps,
                paths,
                tablets,
                font_engine,
                audio_name,
                video_name,
                video_ok,
                theme_idx: 10,
                dpi_scale: 1.0,
                fonts_installed: false,
            }))
        }),
    )
}

#[cfg(not(target_os = "windows"))]
fn main() {
    eprintln!("kodanima-windows deve ser compilado no target x86_64-pc-windows-msvc.");
}
